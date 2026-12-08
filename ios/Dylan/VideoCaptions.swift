import AVFoundation
import Speech
import SwiftUI
import TalkCore

/// 視訊即時字幕（跟 Android 1.1.443 CallVideoCaptions 一樣）：通話的麥克風聲音（VideoAudioDevice）同時給手機上的語音辨識，
/// 講的人送原文 DirectChatPacket.Caption，收的人照自己選的字幕語言翻譯；最近 12 句（talkcore VideoCaptionHistory）。
/// 靜音或 App 在背景就不辨識。手機上辨識優先，辨識不了的語言在「允許線上辨識」開著時用 Apple 線上辨識；都不行＝「本機語音辨識目前無法使用」，仍可看別人的字幕。
@MainActor
final class VideoCaptions: ObservableObject {
    enum Status { case off, waiting, listening, unavailable }

    @Published private(set) var status = Status.off
    @Published private(set) var lines: [VideoCaptionHistory.Line] = []
    @Published var target: String {
        didSet { UserDefaults.standard.set(target, forKey: Self.targetKey) }
    }
    /// 翻好的字（speaker:id → 譯文）
    @Published private(set) var translated: [String: String] = [:]

    static let targetKey = "video_caption_target"
    private weak var direct: ChatDirect?
    private var recognizer: SFSpeechRecognizer?
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?
    private var lastText = ""
    private var lastChange = Date()
    private var startedAt = Date()
    private var watchdog: Task<Void, Never>?
    private let feed = CaptionFeed()

    init(direct: ChatDirect) {
        self.direct = direct
        let saved = UserDefaults.standard.string(forKey: Self.targetKey)
        target = saved?.isEmpty == false ? saved! : Self.code(TranslateLangs.source)
    }

    var enabled: Bool { status != .off }

    /// zh-TW → zh、en-US → en（翻譯用的語言碼）
    static func code(_ tag: String) -> String {
        let base = String(tag.split(whereSeparator: { $0 == "-" || $0 == "_" }).first ?? "").lowercased()
        return ["cmn", "yue", "nan", "hak"].contains(base) ? "zh" : base
    }

    func setEnabled(_ on: Bool) {
        if on { start() } else { stop() }
    }

    func stop() {
        watchdog?.cancel(); watchdog = nil
        endTask()
        VideoAudioDevice.shared.setTap(nil)
        status = .off
        lines = []
        translated = [:]
    }

    // MARK: 收

    func receive(_ peer: String, _ caption: DirectChatPacketCaption) {
        guard enabled else { return }
        add(peer, caption)
    }

    private func add(_ peer: String?, _ caption: DirectChatPacketCaption) {
        let line = VideoCaptionHistory.Line(speaker: peer, caption: caption, receivedAtMs: Int64(Date().timeIntervalSince1970 * 1000))
        lines = VideoCaptionHistory.shared.append(lines: lines, line: line)
        translate(line)
    }

    func key(_ line: VideoCaptionHistory.Line) -> String { (line.speaker ?? "me") + ":" + line.caption.id }

    /// 照字幕語言翻；一樣的語言就不翻
    private func translate(_ line: VideoCaptionHistory.Line) {
        let src = Self.code(line.caption.lang), to = target
        guard src != Self.code(to) else { return }
        let key = key(line)
        TalkGroups.shared.translate(text: line.caption.text, src: src, target: to) { [weak self] out in
            Task { @MainActor in if let out, !out.isEmpty { self?.translated[key] = out } }
        }
    }

    func retranslate() {
        translated = [:]
        lines.forEach(translate)
    }

    // MARK: 辨識（講的人）

    private func start() {
        guard let direct, direct.localVideo != nil, !enabled else { return }
        status = .waiting
        SFSpeechRecognizer.requestAuthorization { auth in
            Task { @MainActor [weak self] in
                guard let self, self.status == .waiting else { return }
                let locale = TranslateLangs.source
                let recognizer = SFSpeechRecognizer(locale: Locale(identifier: locale))
                // 手機上辨識優先；手機辨識不了的語言，設定「允許線上辨識」開著才送 Apple（Android 1.1.444 也會換線上）
                guard auth == .authorized, let recognizer, recognizer.isAvailable,
                      recognizer.supportsOnDeviceRecognition || LiveCaptions.allowOnline,
                      VideoCaptionHistory.shared.validLanguage(tag: locale) else {
                    DirectLog.log("captions unavailable (auth=\(auth.rawValue) locale=\(locale))")
                    self.status = .unavailable
                    return
                }
                self.recognizer = recognizer
                DirectLog.log("captions on (\(locale), \(recognizer.supportsOnDeviceRecognition ? "on-device" : "online"))")
                VideoAudioDevice.shared.setTap { [feed = self.feed] samples, count in feed.push(samples, count) }
                self.watchdog = Task { [weak self] in
                    while !Task.isCancelled {
                        self?.check()
                        try? await Task.sleep(nanoseconds: 300_000_000)
                    }
                }
            }
        }
    }

    /// 每 0.3 秒：該不該聽（靜音、背景就停）、停頓 1.2 秒就把這句送出、一段 50 秒換新的
    private func check() {
        guard let direct, direct.localVideo != nil else { stop(); return }
        guard status != .unavailable, status != .off else { return }
        let capture = !direct.micMuted && UIApplication.shared.applicationState == .active
        if !capture {
            if task != nil { finishSentence(); endTask() }
            feed.request = nil
            status = .waiting
            return
        }
        if task == nil { beginTask() }
        let quiet = Date().timeIntervalSince(lastChange)
        if !lastText.isEmpty, quiet > 1.2 { finishSentence(); endTask(); beginTask() }
        else if Date().timeIntervalSince(startedAt) > 50 { finishSentence(); endTask(); beginTask() }
    }

    private func beginTask() {
        guard let recognizer else { return }
        let request = SFSpeechAudioBufferRecognitionRequest()
        request.requiresOnDeviceRecognition = recognizer.supportsOnDeviceRecognition
        request.shouldReportPartialResults = true
        if #available(iOS 16, *) { request.addsPunctuation = true }
        self.request = request
        feed.request = request
        lastText = ""
        lastChange = Date()
        startedAt = Date()
        _ = VideoAudioDevice.shared.takeEchoStats()
        task = recognizer.recognitionTask(with: request) { [weak self] result, error in
            let text = result?.bestTranscription.formattedString ?? ""
            let final = result?.isFinal ?? false
            Task { @MainActor in
                guard let self, self.request === request else { return }
                if !text.isEmpty, text != self.lastText { self.lastText = text; self.lastChange = Date() }
                if final || error != nil { self.finishSentence(); self.endTask() }
            }
        }
        status = .listening
    }

    private func endTask() {
        feed.request = nil
        request?.endAudio()
        task?.cancel()
        task = nil
        request = nil
    }

    private func finishSentence() {
        let raw = lastText.trimmingCharacters(in: .whitespacesAndNewlines)
        lastText = ""
        let echo = VideoAudioDevice.shared.takeEchoStats()
        guard !raw.isEmpty, let direct, direct.localVideo != nil, !direct.micMuted else { return }
        // 防回音（Android 1.1.444）：對方正在播、而麥克風沒有明顯比喇叭大＝聽到的是對方的聲音，不送也不顯示
        let mine = echo.voiced > 0 && (echo.far == 0 || Double(echo.clear) >= Double(echo.voiced) * 0.3)
        guard mine else {
            DirectLog.log("caption dropped as echo (\(raw.count) chars, voiced=\(echo.voiced) clear=\(echo.clear) far=\(echo.far))")
            return
        }
        DirectLog.log("caption sent (\(raw.count) chars, voiced=\(echo.voiced) clear=\(echo.clear) far=\(echo.far))")
        let lang = TranslateLangs.source
        for text in VideoCaptionHistory.shared.segments(text: raw) {
            let caption = DirectChatPacketCaption(id: VideoBoard.eventID(), lang: lang, text: text)
            add(nil, caption)
            direct.sendCaption(caption)
        }
    }
}

/// 音訊執行緒 → 語音辨識：把通話麥克風的 16-bit PCM 包成 AVAudioPCMBuffer 交給辨識
private final class CaptionFeed: @unchecked Sendable {
    private let lock = NSLock()
    private var _request: SFSpeechAudioBufferRecognitionRequest?
    private let format = AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: VideoAudioDevice.rate, channels: 1, interleaved: true)!

    var request: SFSpeechAudioBufferRecognitionRequest? {
        get { lock.lock(); defer { lock.unlock() }; return _request }
        set { lock.lock(); _request = newValue; lock.unlock() }
    }

    func push(_ samples: UnsafePointer<Int16>, _ count: Int) {
        guard let request, count > 0,
              let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(count)),
              let dest = buffer.int16ChannelData?[0] else { return }
        dest.update(from: samples, count: count)
        buffer.frameLength = AVAudioFrameCount(count)
        request.append(buffer)
    }
}

/// 字幕按鈕＋最近兩句（每個人最新一句，7 秒後收起）；選單：開／關、字幕語言、最近字幕
struct VideoCaptionPanel: View {
    @ObservedObject var captions: VideoCaptions
    let direct: ChatDirect
    /// 視訊畫面＝false：字幕改放在各自的視訊框裡（VideoTileCaption），這裡只留按鈕；一起看照片沒有視訊框，仍顯示「名字：字幕」
    var showLines = true
    @State private var history = false
    @State private var now = Date()

    var body: some View {
        VStack(spacing: 4) {
            if captions.status == .unavailable {
                Text("本機語音辨識目前無法使用，仍可看其他人的字幕。".tr).font(.bodySmall).foregroundStyle(.white).lineLimit(2)
                    .padding(8).background(RoundedRectangle(cornerRadius: 12).fill(Color.black.opacity(0.86)))
            }
            if captions.enabled && showLines {
                let latest = Array(captions.lines.reversed().reduce(into: [VideoCaptionHistory.Line]()) { out, line in
                    if !out.contains(where: { $0.speaker == line.speaker }) { out.append(line) }
                }.prefix(2).reversed())
                ForEach(latest, id: \.caption.id) { line in
                    if now.timeIntervalSince1970 * 1000 - Double(line.receivedAtMs) < 7_000 {
                        Text(text(line)).font(.bodyMedium).foregroundStyle(.white).lineLimit(3)
                            .padding(8).background(RoundedRectangle(cornerRadius: 12).fill(Color.black.opacity(0.86)))
                    }
                }
            }
            Menu {
                Button((captions.enabled ? "關閉字幕" : "開啟字幕").tr) { captions.setEnabled(!captions.enabled) }
                Menu("字幕語言：{0}".trf(TranslateLangs.name(captions.target))) {
                    ForEach(Self.targets(captions.target), id: \.self) { code in
                        Button(TranslateLangs.name(code)) { captions.target = code; captions.retranslate() }
                    }
                }
                Button("最近字幕".tr) { history = true }.disabled(captions.lines.isEmpty)
                if captions.status == .unavailable {
                    Text("本機語音辨識目前無法使用，仍可看其他人的字幕。".tr)
                } else if !captions.enabled || captions.lines.isEmpty {
                    Text("請參與者各自開啟字幕，即可分享辨識文字。".tr)
                }
            } label: {
                Text("字幕".tr).lineLimit(1).padding(.horizontal, 12).frame(minHeight: 44)
                    .videoButton(captions.enabled ? Color(red: 0x31 / 255, green: 0x5F / 255, blue: 0x5C / 255).opacity(0.93) : VideoPill.fill)
            }
            .foregroundStyle(.white)
        }
        .onReceive(Timer.publish(every: 1, on: .main, in: .common).autoconnect()) { now = $0 }
        .sheet(isPresented: $history) {
            NavigationStack {
                List(captions.lines.reversed(), id: \.caption.id) { line in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(text(line))
                        if let t = captions.translated[captions.key(line)], t != line.caption.text {
                            Text(line.caption.text).font(.bodySmall).foregroundStyle(Brand.textMuted)
                        }
                    }
                }
                .navigationTitle("最近字幕".tr).navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .confirmationAction) { Button("關閉".tr) { history = false } } }
            }
        }
    }

    private func text(_ line: VideoCaptionHistory.Line) -> String {
        let speaker = line.speaker.map { s in
            let name = direct.photoRecipientNames([s])
            return name.isEmpty ? "對方".tr : name
        } ?? "我".tr
        return "{0}：{1}".trf(speaker, captions.translated[captions.key(line)] ?? line.caption.text)
    }

    /// 字幕語言：常用的幾種＋目前選的
    private static func targets(_ current: String) -> [String] {
        var list = ["zh", "en", "ja", "ko", "vi", "th", "id", "fr", "de", "es"]
        if !list.contains(current) { list.insert(current, at: 0) }
        return list
    }
}

/// 視訊框裡的字幕（Android 1.1.445，使用者：「自己字幕要放在自己的視頻框裡」）：這個人最新一句、7 秒後消失、不加名字。
/// speaker＝nil 是我；小框（右上 108×144）用小字；最下面一格要讓開按鈕（bottomInset）。
struct VideoTileCaption: View {
    @ObservedObject var captions: VideoCaptions
    let speaker: String?
    var small = false
    var bottomInset: CGFloat = 0
    @State private var now = Date()

    var body: some View {
        VStack {
            Spacer()
            if captions.enabled, let line = captions.lines.last(where: { $0.speaker == speaker }),
               now.timeIntervalSince1970 * 1000 - Double(line.receivedAtMs) < 7_000 {
                Text(captions.translated[captions.key(line)] ?? line.caption.text)
                    .font(small ? .system(size: 11) : .bodyMedium).foregroundStyle(.white)
                    .lineLimit(small ? 4 : 3).multilineTextAlignment(.center)
                    .padding(small ? 4 : 8)
                    .background(RoundedRectangle(cornerRadius: small ? 6 : 12).fill(Color.black.opacity(0.86)))
                    .padding(.horizontal, small ? 4 : 16)
            }
        }
        .padding(.bottom, (small ? 4 : 12) + bottomInset)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .allowsHitTesting(false)
        .onReceive(Timer.publish(every: 1, on: .main, in: .common).autoconnect()) { now = $0 }
    }
}
