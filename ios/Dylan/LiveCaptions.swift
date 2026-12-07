import AVFoundation
import Speech
import SwiftUI
import TalkCore
#if canImport(Translation)
import Translation
#endif

/// 即時翻譯（字幕，照 Android `LiveCaptions.kt`）：手機錄音的聲音同時送進 Apple 語音辨識（能在手機上辨識就在手機上），
/// 一句辨識完就用 Apple「翻譯」框架翻好（裝置端，第一次用某個語言系統會問要不要下載）。只是輔助，完整報告照舊。
///
/// - `feed`：PhoneRecorder 的音訊 tap 每來一段就丟進來；沒開字幕時什麼都不做。
/// - 辨識一段結束或出錯 → 自動接新的一段，錄音不中斷。錄音停止時字幕一起停。
/// - 每句翻好推給手錶（PhoneLink.sendCaption）。
@MainActor
final class LiveCaptions: ObservableObject {
    static let shared = LiveCaptions()
    private static let maxLines = 200

    /// 一句：原文、譯文（nil = 翻譯中）、是不是還在說（辨識中的暫時結果）。
    struct Line: Identifiable, Equatable {
        let id: Int
        var original: String
        var translated: String?
        var partial = false
        /// 還在說的那行的暫時譯文（邊說邊翻）
        var draft: String?
    }

    /// 翻譯成：名稱用該語言自己的寫法。
    enum Target: String, CaseIterable, Identifiable {
        case zh, en, ko, ja, vi
        var id: String { rawValue }
        var label: String {
            switch self { case .zh: "繁體中文"; case .en: "English"; case .ko: "한국어"; case .ja: "日本語"; case .vi: "Tiếng Việt" }
        }
        /// 翻譯框架用的語言
        var language: Locale.Language {
            switch self {
            case .zh: Locale.Language(identifier: "zh-Hant")
            case .en: Locale.Language(identifier: "en")
            case .ko: Locale.Language(identifier: "ko")
            case .ja: Locale.Language(identifier: "ja")
            case .vi: Locale.Language(identifier: "vi")
            }
        }
    }

    /// 翻譯框架認得的來源語言；台語、客語、粵語沒有（手機也辨識不了）。
    static func source(_ l: SpeechLang) -> Locale.Language? {
        switch l {
        case .zh: Locale.Language(identifier: "zh-Hant")
        case .en: Locale.Language(identifier: "en")
        case .ja: Locale.Language(identifier: "ja")
        case .ko: Locale.Language(identifier: "ko")
        case .vi: Locale.Language(identifier: "vi")
        case .th: Locale.Language(identifier: "th")
        case .id: Locale.Language(identifier: "id")
        default: nil
        }
    }

    static func supported(_ l: SpeechLang) -> Bool { source(l) != nil }

    /// 預設翻成什麼：介面語言；跟來源一樣就換一個（中文 ↔ 英文）。
    /// 翻譯設定：預設翻成（空 = 跟介面）、字幕大小（0～3）、手錶字幕
    static let targetKey = "translate_target", textSizeKey = "translate_text_size", watchKey = "translate_watch"
    static var watchCaptions: Bool { UserDefaults.standard.object(forKey: watchKey) as? Bool ?? true }

    static func defaultTarget(_ source: SpeechLang, uiLang: String) -> Target {
        let saved = UserDefaults.standard.string(forKey: targetKey).flatMap(Target.init(rawValue:))
        let ui = saved ?? Target(rawValue: uiLang) ?? .en
        let same = (source == .zh && ui == .zh) || source.rawValue == ui.rawValue
        return !same ? ui : (ui == .zh ? .en : .zh)
    }

    @Published private(set) var running = false
    @Published private(set) var lines: [Line] = []
    @Published private(set) var status: String?
    @Published private(set) var error: String?
    /// 說的（辨識代碼，例如 zh-TW）、翻成（翻譯代碼，例如 en、zh-Hant）
    @Published private(set) var source: String = "zh-TW"
    @Published private(set) var target: String = "en"
    /// 只翻譯（自己開麥克風，沒有錄音）
    @Published private(set) var micMode = false
    /// 換一次語言就加一，讓翻譯工作（LiveTranslateHost）重新開一個 session
    @Published private(set) var generation = 0

    private var nextId = 1
    /// 這次翻譯（開始到停止）：存翻譯記錄用
    private var session: (id: String, start: Date, firstLine: Int, meetingId: String?)?
    private var recognizer: SFSpeechRecognizer?
    private var task: SFSpeechRecognitionTask?
    /// 這一段辨識已經變成整句（送去翻譯）的字數
    /// 這段辨識結果裡已經切出去翻的前段（TalkCore CaptionChunker 比對用）；一段結束時清掉。
    private var cut = ""
    /// 最近一次的辨識結果（整段原文）；停頓計時、一段結束時用。
    private var lastText = ""
    /// 停頓送出的那一行：定稿只是多了句尾標點時改這行，不重送翻譯、不重唸。
    private var quietLineId: Int?
    /// 停頓多久算一句說完：文字和有聲都穩定 1.1 秒（跟 Android PAUSE_MS 一樣）。
    private static let pauseSeconds = 1.1
    /// 連續出錯、而且什麼都沒聽到的次數（3 次就停，照 Android）
    private var failures = 0
    /// 手機上辨識失敗過 → 這次改用 Apple 線上辨識（照 Android：先裝置端，不行再換）
    private var online = false
    /// 第幾段辨識（舊的一段結束後還會回呼，用這個忽略）
    private var segment = 0
    private var partialText = ""
    private var silence: Task<Void, Never>?
    /// 等著翻譯的句子（行 id, 原文）
    private(set) var queue: [(Int, String)] = []
    /// 還在說的那行要暫時翻的字（行 id, 原文）；新的蓋掉舊的
    private(set) var draftQueue: (Int, String)?
    private var lastDraftAt = Date.distantPast
    /// 只翻譯模式自己的麥克風
    private let micEngine = AVAudioEngine()
    private var micRunning = false
    var queueChanged: (() -> Void)?

    /// 音訊 tap（錄音執行緒）→ 目前的辨識請求。用鎖保護，tap 不能等主執行緒。
    nonisolated private static let lock = NSLock()
    nonisolated(unsafe) private static var request: SFSpeechAudioBufferRecognitionRequest?

    /// PhoneRecorder 的音訊 tap 呼叫：開著字幕才送。
    /// 台語（經大D的主機）：聲音交給切句器，不用手機的辨識器
    nonisolated(unsafe) static var hostSegmenter: HostTaigi.Segmenter?

    nonisolated static func feed(_ buffer: AVAudioPCMBuffer) {
        lock.lock(); let hs = hostSegmenter; lock.unlock()
        if let hs { hs.push(buffer); return }
        // 遠距對話雙向（有回音消除）：播放時照樣聽；記下我有沒有在說話（對方原聲降低音量用）
        let duplex = talkDuplex
        if talkCall, let ch = buffer.floatChannelData, buffer.frameLength > 0 {
            let n = Int(buffer.frameLength)
            var sum: Float = 0
            for i in 0..<n { sum += ch[0][i] * ch[0][i] }
            let rms = (sum / Float(n)).squareRoot()
            // 音量條：-60 dBFS → 0、0 dBFS → 1（照 Android TalkAudio.Mic.level）
            let db = 20 * log10(max(rms, 1e-6))
            lock.lock()
            micLevelValue = min(1, max(0, (db + 60) / 60))
            if duplex && rms > 0.05 { lastLoud = Date() }
            if rms > 0.02 { lastVoiceAt = Date() }   // 即時對話的看門狗：我最近有沒有在說
            lock.unlock()
        }
        TalkClip.append(buffer, silent: Speaker.busy && !duplex)   // 遠距對話的原聲（沒開時只記樣本數）
        if Speaker.busy && !duplex { return }   // 正在念譯文：聽到的是自己的聲音（沒有回音消除時）
        lock.lock(); let r = request; lock.unlock()
        r?.append(buffer)
    }

    /// 遠距對話通話中（RemoteTalk 開麥克風前設 true）：麥克風用 .voiceChat（回音消除），開成功才算雙向。
    nonisolated(unsafe) static var talkCall = false
    /// 雙向：有回音消除（或戴耳機）→ 播對方的聲音時照樣聽我說話
    nonisolated(unsafe) static var talkDuplex = false
    nonisolated(unsafe) private static var lastLoud = Date.distantPast
    nonisolated(unsafe) private static var micLevelValue: Float = 0
    /// 遠距對話麥克風的音量（0～1）；畫面約每 50 毫秒讀一次畫音量條。
    nonisolated static var micLevel: Float { lock.lock(); defer { lock.unlock() }; return micLevelValue }
    /// 我 0.7 秒內有在說話（麥克風夠大聲）
    nonisolated(unsafe) private static var lastVoiceAt = Date.distantPast
    /// 遠距對話：最後一次聽到我在說話（麥克風夠大聲）的時間
    nonisolated static var lastVoice: Date { lock.lock(); defer { lock.unlock() }; return lastVoiceAt }
    nonisolated static var speakingNow: Bool { lock.lock(); defer { lock.unlock() }; return Date().timeIntervalSince(lastLoud) < 0.7 }

    // MARK: - 開始 / 停止

    /// 舊的入口（錄音語言、5 種翻成）：debug 餵音檔用
    func start(source: SpeechLang, target: Target) {
        start(sourceId: TranslateLangs.sourceId(source), targetId: target == .zh ? "zh-Hant" : target.rawValue)
    }

    /// 開始翻譯。錄音中：用錄音的聲音；沒在錄音：自己開麥克風（只翻譯）。keepLines：對調方向時字幕保留。
    func start(sourceId: String, targetId: String) {
        if running { stop() }
        source = sourceId
        target = targetId
        error = nil
        status = nil
        running = true
        failures = 0
        var mid: String?
        if case let .recording(id, _) = PhoneRecorder.shared.state, !id.hasPrefix(Meeting.foodPrefix) { mid = id }
        micMode = !PhoneRecorder.shared.isRecording
        session = (TranslationStore.newId(), Date(), nextId, mid)
        online = false
        generation += 1
        if HostTaigi.isHostLang(sourceId) { startHost(); return }
        SFSpeechRecognizer.requestAuthorization { auth in
            Task { @MainActor in
                guard self.running else { return }
                guard auth == .authorized else {
                    self.error = "沒有語音辨識權限：到 iPhone 設定 → 大D 打開「語音辨識」".tr
                    self.running = false
                    return
                }
                guard let r = SFSpeechRecognizer(locale: Locale(identifier: sourceId)), r.isAvailable else {
                    self.error = "這支 iPhone 沒有這個語言的語音辨識".tr
                    self.running = false
                    return
                }
                if !r.supportsOnDeviceRecognition && !Self.allowOnline {
                    self.error = "這個語言沒有手機上的語音辨識；要用的話在翻譯設定打開「允許線上辨識」".tr
                    self.running = false
                    return
                }
                self.recognizer = r
                self.status = r.supportsOnDeviceRecognition ? nil
                    : "這個語言沒有手機上的語音辨識，聲音會傳到 Apple 辨識".tr
                if self.micMode && !self.startMic() { return }
                UIApplication.shared.isIdleTimerDisabled = true   // 翻譯中螢幕保持亮著
                WidgetBridge.translateStarted(pair: TranslateLangs.name(sourceId) + " → " + TranslateLangs.name(targetId))
                self.startSegment()
            }
        }
        if #unavailable(iOS 18.0) { status = "翻譯需要 iOS 18 以上；這支 iPhone 只顯示原文".tr }
    }

    // MARK: - 台語（經大D的主機）

    private func startHost() {
        status = "台語經大D的主機辨識：每句說完約 2～5 秒才出現".tr
        let seg = HostTaigi.Segmenter { [weak self] pcm in
            DispatchQueue.main.async { self?.hostSentence(pcm) }
        }
        Self.lock.lock(); Self.hostSegmenter = seg; Self.lock.unlock()
        if micMode && !startMic() {
            #if targetEnvironment(simulator)
            running = true; error = nil   // 模擬器（Mac mini 沒有麥克風）：讓 debug 音檔照樣能餵進切句器
            #else
            Self.lock.lock(); Self.hostSegmenter = nil; Self.lock.unlock(); return
            #endif
        }
        UIApplication.shared.isIdleTimerDisabled = true
        WidgetBridge.translateStarted(pair: TranslateLangs.name(source) + " → " + TranslateLangs.name(target))
        Task { await HostTaigi.shared.refresh() }
    }

    /// 一句說完：先顯示「…」，主機辨識回來換成文字，再照中文翻成目標語言（翻成中文就直接顯示）。
    private func hostSentence(_ pcm: [Int16]) {
        let id = nextId
        nextId += 1
        lines.append(Line(id: id, original: "…", translated: nil))
        if lines.count > Self.maxLines { lines.removeFirst(lines.count - Self.maxLines) }
        let gen = generation
        Task { [weak self] in
            do {
                let text = try await HostTaigi.shared.recognize(pcm)
                guard let self, self.generation == gen, let i = self.lines.firstIndex(where: { $0.id == id }) else { return }
                if text.isEmpty { self.lines.remove(at: i); return }
                self.lines[i].original = text
                if TranslateLangs.same(source: self.source, target: self.target) { self.translated(id, text) }
                else { self.queue.append((id, text)); self.queueChanged?() }
                if self.status != nil, self.error == nil { self.status = "台語經大D的主機辨識：每句說完約 2～5 秒才出現".tr }
            } catch {
                guard let self, let i = self.lines.firstIndex(where: { $0.id == id }) else { return }
                self.lines.remove(at: i)
                self.status = error.localizedDescription
            }
        }
    }

    /// 對調方向（翻譯中也可以）：字幕保留，記錄各自分開存。
    func swap() {
        guard let newSource = TranslateLangs.speechLocale(for: target) else {
            status = "手機辨識不了「{0}」，沒辦法對調".trf(TranslateLangs.name(target))
            return
        }
        let newTarget = TranslateLangs.translationId(source: source)
        TranslateLangs.source = newSource
        UserDefaults.standard.set(newTarget, forKey: Self.targetKey)
        if running { start(sourceId: newSource, targetId: newTarget) }
        else { source = newSource; target = newTarget }
    }

    func clear() { lines.removeAll() }

    /// 設定：允許線上辨識（手機上辨識不了的語言送 Apple）、自動朗讀
    static let onlineKey = "translate_online", readAloudKey = "translate_read_aloud", showOriginalKey = "translate_show_original"
    /// 對話模式（⇄ 自動換邊）：一句說完、譯文念完、安靜 1.6 秒就自動對調方向；還在說就不換。
    static let conversationKey = "translate_conversation"
    static var conversationMode: Bool { UserDefaults.standard.bool(forKey: conversationKey) }
    static let turnSeconds = 1.6
    static var allowOnline: Bool { UserDefaults.standard.object(forKey: onlineKey) as? Bool ?? true }
    static var readAloud: Bool { UserDefaults.standard.bool(forKey: readAloudKey) }

    // MARK: - 只翻譯：自己開麥克風

    private func startMic() -> Bool {
        let s = AVAudioSession.sharedInstance()
        do {
            let input = micEngine.inputNode
            if Self.talkCall {
                // 遠距對話：通話模式（回音消除、降噪）、沒戴耳機用喇叭；播放時不停辨識（照 Android TalkAudio.Route）
                // 收音、聲音照「聲音裝置」的選擇（AudioRoutes）
                #if targetEnvironment(simulator)
                try AudioRoutes.shared.apply(.call, mode: .default)   // 模擬器的通話模式麥克風是 0 聲道
                #else
                try AudioRoutes.shared.apply(.call, mode: .voiceChat)
                #endif
                #if targetEnvironment(simulator)
                // 模擬器開回音消除會卡住音訊服務、逾時後整個 App 被終止（真機沒事）：不開，照舊（播放時不聽）
                let aec = false
                #else
                let aec = (try? input.setVoiceProcessingEnabled(true)) != nil && input.isVoiceProcessingEnabled
                if aec, #available(iOS 17.0, *) {
                    // 不要把我們自己播的對方原聲／翻譯壓得很小聲
                    input.voiceProcessingOtherAudioDuckingConfiguration = .init(enableAdvancedDucking: false, duckingLevel: .min)
                }
                #endif
                let headset = s.currentRoute.outputs.contains { [.headphones, .bluetoothA2DP, .bluetoothHFP, .bluetoothLE, .carAudio, .usbAudio].contains($0.portType) }
                Self.talkDuplex = aec || headset
            } else {
                if input.isVoiceProcessingEnabled { try? input.setVoiceProcessingEnabled(false) }
                // 收音、聲音照「聲音裝置」的選擇；沒選藍牙麥克風時藍牙只放聲音（A2DP），不搶麥克風
                try AudioRoutes.shared.apply(.translate)
                Self.talkDuplex = false
            }
            let fmt = input.outputFormat(forBus: 0)
            // 沒有收音（0 聲道／0 Hz）：installTap 會丟 Objective-C 例外讓整個 App 閃退 → 先擋下來，顯示錯誤
            guard fmt.channelCount > 0, fmt.sampleRate > 0 else {
                throw NSError(domain: "Dylan", code: 1, userInfo: [NSLocalizedDescriptionKey: "\(Int(fmt.sampleRate)) Hz / \(fmt.channelCount) ch"])
            }
            input.removeTap(onBus: 0)
            input.installTap(onBus: 0, bufferSize: 4096, format: fmt) { buf, _ in LiveCaptions.feed(buf) }
            micEngine.prepare()
            try micEngine.start()
            micRunning = true
            // 用到一半在面板換了裝置：重開麥克風（同樣的語言，辨識不中斷）
            AudioRoutes.shared.listen("captions") { [weak self] in
                guard let self, self.micRunning else { return }
                self.stopMic()
                _ = self.startMic()
            }
            return true
        } catch {
            self.error = "麥克風打不開：{0}".trf(error.localizedDescription)
            running = false
            return false
        }
    }

    private func stopMic() {
        guard micRunning else { return }
        micRunning = false
        AudioRoutes.shared.unlisten("captions")
        micEngine.inputNode.removeTap(onBus: 0)
        micEngine.stop()
        Self.talkDuplex = false
        Self.lock.lock(); Self.micLevelValue = 0; Self.lock.unlock()
        if !PhoneRecorder.shared.isRecording {
            try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        }
    }

    func stop() {
        guard running else { return }
        running = false
        Self.lock.lock(); let hs = Self.hostSegmenter; Self.hostSegmenter = nil; Self.lock.unlock()
        hs?.flush()   // 還在說的那句也送出
        stopMic()
        UIApplication.shared.isIdleTimerDisabled = false
        WidgetBridge.translateStopped()
        silence?.cancel()
        finishLine(lastText)
        endSegment()
        lines.removeAll { $0.partial }
        PhoneLink.shared.sendCaption("")
        saveSession()
    }

    /// 存翻譯記錄：停止時存一次，3 秒後補存晚到的翻譯（同一個 id 覆寫）。
    private func saveSession() {
        // 遠距對話（按住發話）每次放開都會停一次：不要存成翻譯記錄（通話記錄另外存）
        guard let s = session, TranslationStore.autoSave, !Self.talkCall else { session = nil; return }
        session = nil
        let src = source, tgt = target
        func snapshot() -> TranslationRecord {
            TranslationRecord(id: s.id, start: s.start, end: Date(), source: src, target: tgt,
                              lines: lines.filter { $0.id >= s.firstLine && !$0.partial }
                                  .map { .init(original: $0.original, translated: $0.translated) },
                              meetingId: s.meetingId, reportId: nil)
        }
        let first = snapshot()
        TranslationStore.shared.save(first)
        DispatchQueue.main.asyncAfter(deadline: .now() + 3) {
            var later = snapshot()
            later.end = first.end
            if later != first { TranslationStore.shared.save(later) }
        }
    }

    /// 錄音停止：字幕一起停。
    func recordingStopped() { if running && !micMode { stop() } }

    // MARK: - 辨識

    private func startSegment() {
        guard running, let recognizer else { return }
        let req = SFSpeechAudioBufferRecognitionRequest()
        req.shouldReportPartialResults = true
        req.addsPunctuation = true
        if recognizer.supportsOnDeviceRecognition && !online { req.requiresOnDeviceRecognition = true }
        let onDevice = req.requiresOnDeviceRecognition
        Self.lock.lock(); Self.request = req; Self.lock.unlock()
        cut = ""
        lastText = ""
        quietLineId = nil
        partialText = ""
        segment += 1
        let seg = segment
        task = recognizer.recognitionTask(with: req) { [weak self] result, err in
            let text = result?.bestTranscription.formattedString
            let final = result?.isFinal ?? false
            Task { @MainActor in
                guard let self, self.running, seg == self.segment else { return }
                if let text {
                    self.failures = 0
                    if final { self.finishLine(text) } else { self.update(text) }
                }
                // 1110 = 一段時間沒人說話、216 / 301 = 我們自己取消：都不算失敗
                if let err { NSLog("[LiveCaptions] onDevice=\(onDevice) error \((err as NSError).domain) \((err as NSError).code): \(err.localizedDescription)") }
                if let err, text == nil, ![1110, 216, 301].contains((err as NSError).code) {
                    if onDevice && !self.online {
                        // 手機上的辨識起不來：改用 Apple 線上辨識再試，不算一次失敗
                        self.online = true
                        self.status = "這個語言沒有手機上的語音辨識，聲音會傳到 Apple 辨識".tr
                        self.endSegment()
                        self.startSegment()
                        return
                    }
                    self.failures += 1
                    if self.failures >= 3 {
                        // 錄音不受影響，只是沒有字幕
                        self.error = "手機的語音辨識沒辦法邊錄邊辨識（錯誤 {0}）。錄音照常，錄完的報告不受影響。".trf((err as NSError).code)
                        self.stop()
                        return
                    }
                }
                if final || err != nil {
                    // 一段結束（系統一段大約 1 分鐘）或出錯：收尾，接新的一段
                    if !final || text == nil { self.finishLine(self.lastText) }
                    self.endSegment()
                    try? await Task.sleep(nanoseconds: 300_000_000)
                    self.startSegment()
                }
            }
        }
    }

    private func endSegment() {
        segment += 1
        Self.lock.lock(); let r = Self.request; Self.request = nil; Self.lock.unlock()
        r?.endAudio()
        task?.cancel()
        task = nil
    }

    /// 這一段到目前為止的辨識結果：切句用 TalkCore 的 CaptionChunker（跟 Android 同一份：句尾標點、
    /// 保護小數與 Mr./Dr./U.S. 等縮寫、太長時在逗號切）；切出的句子送翻譯，剩下的顯示成「還在說」。
    private func update(_ text: String) {
        let chunker = CaptionChunker.shared
        var rest = chunker.remainder(t: text, cut: cut)
        partialText = ""   // 切句時不要把舊的「還在說」補回去
        while let pair = chunker.split(rest: rest), let piece = pair.first as String?, let after = pair.second as String? {
            commit(piece)
            quietLineId = nil
            cut = chunker.doNewCut(t: text, cut: cut, piece: piece, after: after)
            rest = after
        }
        lastText = text
        partialText = rest
        setPartial(rest)
        silence?.cancel()
        guard !rest.trimmingCharacters(in: .whitespaces).isEmpty else { return }
        turnTask?.cancel()   // 還在說：不換邊
        requestDraft()
        // 主要靠停頓切句：文字沒變、而且麥克風安靜都滿 1.1 秒，才把這段定下來翻
        silence = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(Self.pauseSeconds * 1_000_000_000))
            while !Task.isCancelled {
                let wait = Self.pauseSeconds - Date().timeIntervalSince(LiveCaptions.lastVoice)
                if wait <= 0 { break }
                try? await Task.sleep(nanoseconds: UInt64(wait * 1_000_000_000))
            }
            guard !Task.isCancelled, let self, self.running, self.lastText == text else { return }
            let t = self.partialText.trimmingCharacters(in: .whitespaces)
            guard !t.isEmpty else { return }
            self.partialText = ""
            self.quietLineId = self.commit(t)
            self.cut = text.trimmingCharacters(in: .whitespaces)
        }
    }

    /// 一段的定稿（或一段結束）：剩下的定下來翻；停頓已送出的那行只差句尾標點 → 補在原行，不重送。
    private func finishLine(_ text: String) {
        silence?.cancel()
        partialText = ""   // commit() 會把 partialText 補回「還在說」那行，先清掉
        defer { cut = ""; lastText = ""; quietLineId = nil }
        if let id = quietLineId, let ending = CaptionChunker.shared.lateEnding(finalText: text, committed: cut) {
            if let i = lines.firstIndex(where: { $0.id == id }) { lines[i].original += ending }
            setPartial("")
            return
        }
        let t = CaptionChunker.shared.remainder(t: text, cut: cut)
        setPartial("")
        if !t.isEmpty { commit(t) }
    }

    /// 還在說的那行：最多每 0.8 秒送一次暫時翻譯。
    private func requestDraft() {
        guard let l = lines.last(where: { $0.partial }), l.original.count >= 4,
              Date().timeIntervalSince(lastDraftAt) > 0.8 else { return }
        lastDraftAt = Date()
        draftQueue = (l.id, l.original)
        queueChanged?()
    }

    func takeDraft() -> (Int, String)? { defer { draftQueue = nil }; return draftQueue }

    func drafted(_ id: Int, _ text: String) {
        guard let i = lines.firstIndex(where: { $0.id == id && $0.partial }) else { return }
        lines[i].draft = TranslateFixes.apply(text, lang: target)
    }

    private func setPartial(_ text: String) {
        let t = text.trimmingCharacters(in: .whitespaces)
        if let i = lines.lastIndex(where: { $0.partial }) {
            if t.isEmpty { lines.remove(at: i) } else { lines[i].original = t }
        } else if !t.isEmpty {
            lines.append(Line(id: nextId, original: t, translated: nil, partial: true))
            nextId += 1
        }
    }

    @discardableResult
    private func commit(_ sentence: String) -> Int {
        lines.removeAll { $0.partial }
        let id = nextId
        nextId += 1
        lines.append(Line(id: id, original: sentence, translated: nil))
        if lines.count > Self.maxLines { lines.removeFirst(lines.count - Self.maxLines) }
        if !partialText.isEmpty { setPartial(partialText) }
        queue.append((id, sentence))
        queueChanged?()
        #if DEBUG
        debugCommits += 1
        #endif
        return id
    }

    #if DEBUG
    private var debugCommits = 0
    /// 測試斷句用（模擬器音訊不能用時）：照順序餵辨識器的部分結果／定稿（t、final、ms = 下一步前等幾毫秒），
    /// 不開麥克風、不辨識；最後把定下來的字幕行和送譯次數寫進 log（[CaptionTest]）。
    func debugScript(_ steps: [[String: Any]]) async {
        if running { stop() }
        running = true
        micMode = true
        cut = ""; lastText = ""; quietLineId = nil; partialText = ""
        debugCommits = 0
        let before = queue.count
        for st in steps {
            let t = st["t"] as? String ?? ""
            if st["final"] as? Bool == true { finishLine(t) } else { update(t) }
            let ms = st["ms"] as? Int ?? 150
            try? await Task.sleep(nanoseconds: UInt64(ms) * 1_000_000)
        }
        for l in lines where !l.partial { NSLog("[CaptionTest] line \(l.id): \(l.original)") }
        NSLog("[CaptionTest] commits=\(debugCommits) queued=\(queue.count - before) partial=\(lines.contains { $0.partial })")
        silence?.cancel()
        running = false
    }

    /// 測試用（模擬器沒辦法說話）：把一個音檔照實際速度餵進辨識。
    /// 放 Documents/debug_caption.json（見 DylanApp）再開 App。
    func debugFeed(_ url: URL) async {
        guard let file = try? AVAudioFile(forReading: url) else { status = "debug: 讀不到 \(url.lastPathComponent)"; return }
        for _ in 0..<50 where Self.request == nil { try? await Task.sleep(nanoseconds: 100_000_000) }
        let frames: AVAudioFrameCount = 4096
        while running, let buf = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: frames) {
            guard (try? file.read(into: buf, frameCount: frames)) != nil, buf.frameLength > 0 else { break }
            Self.feed(buf)
            try? await Task.sleep(nanoseconds: UInt64(Double(buf.frameLength) / file.processingFormat.sampleRate * 1_000_000_000))
        }
        // 尾巴留一點靜音，讓最後一句收尾
        try? await Task.sleep(nanoseconds: 2_000_000_000)
        finishLine(lastText)
    }
    #endif

    // MARK: - 翻譯（LiveTranslateHost 拿 session 來翻）

    func takeQueue() -> [(Int, String)] { defer { queue = [] }; return queue }

    func translated(_ id: Int, _ raw: String) {
        guard let i = lines.firstIndex(where: { $0.id == id }) else { return }
        let text = TranslateFixes.apply(raw, lang: target)   // 使用者存過的「翻錯的 → 正確的」
        lines[i].translated = text
        scheduleTurn()
        if Self.watchCaptions { PhoneLink.shared.sendCaption(text, original: lines[i].original) }
        if Self.readAloud { Speaker.shared.speak(text, lang: target) }
        WidgetBridge.translated(text, original: lines[i].original)
    }

    private var turnTask: Task<Void, Never>?

    /// 對話模式：等譯文念完、再安靜 1.6 秒，沒人在說就對調方向（不是遠距對話時才做）。
    private func scheduleTurn() {
        guard Self.conversationMode, running, !RemoteTalk.shared.connected else { return }
        turnTask?.cancel()
        turnTask = Task { [weak self] in
            while Speaker.shared.speaking { try? await Task.sleep(nanoseconds: 200_000_000) }
            try? await Task.sleep(nanoseconds: UInt64(Self.turnSeconds * 1_000_000_000))
            guard !Task.isCancelled, let self, self.running, !self.lines.contains(where: \.partial), self.queue.isEmpty else { return }
            self.swap()
        }
    }

    func translationFailed(_ message: String) {
        status = "翻譯失敗：{0}".trf(message)
    }

    /// 不能翻譯（iOS 18 以下）：只顯示原文
    func showOriginalOnly(_ id: Int) {
        guard let i = lines.firstIndex(where: { $0.id == id }) else { return }
        lines[i].translated = ""
    }
}

/// 掛在 App 最外層（不會跟著換頁消失）：iOS 18 以上用 `.translationTask` 拿翻譯 session，把佇列裡的句子一句句翻。
struct LiveTranslateHost: View {
    @ObservedObject private var captions = LiveCaptions.shared

    var body: some View {
        if #available(iOS 18.0, *) {
            Translator(captions: captions)
        } else {
            Color.clear.onReceive(captions.$lines) { _ in
                for (id, _) in captions.takeQueue() { captions.showOriginalOnly(id) }
            }
        }
    }

    @available(iOS 18.0, *)
    private struct Translator: View {
        @ObservedObject var captions: LiveCaptions
        @State private var config: TranslationSession.Configuration?

        var body: some View {
            Color.clear
                .translationTask(config) { session in
                    // 這個 session 一直用到換語言或停止；有新句子就翻
                    while captions.running {
                        let items = captions.takeQueue()
                        if items.isEmpty, let (id, text) = captions.takeDraft(),
                           let r = try? await session.translate(text) {
                            captions.drafted(id, r.targetText)
                        }
                        for (id, text) in items {
                            do {
                                let r = try await session.translate(text)
                                captions.translated(id, r.targetText)
                            } catch {
                                captions.translationFailed(error.localizedDescription)
                            }
                        }
                        try? await Task.sleep(nanoseconds: 250_000_000)
                    }
                }
                .onChange(of: captions.generation) { _ in reconfigure() }
                .onChange(of: captions.running) { _ in reconfigure() }
        }

        private func reconfigure() {
            guard captions.running else { config = nil; return }
            config = TranslationSession.Configuration(
                source: Locale.Language(identifier: TranslateLangs.translationId(source: captions.source)),
                target: Locale.Language(identifier: captions.target))
        }
    }
}
