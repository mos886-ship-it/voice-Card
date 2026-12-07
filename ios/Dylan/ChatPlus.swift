import MapKit
import AVFoundation
import Speech
import SwiftUI
import TalkCore

// 聊天加強（照 Android `ui/ChatPlusUi.kt`、交接/HANDOFF.md「聊天加強」）：回覆、表情回應、已讀、語音訊息、搜尋、
// 照片與位置、AI 整理重點、置頂／靜音。規則（排序、已讀、引用、搜尋、排版）在 talkcore 的 ChatFormat，這裡只畫畫面。

/// 聊天清單的置頂、靜音：存在手機裡，不上主機（Android prefs `chat_list_prefs`）。
@MainActor
final class ChatPrefs: ObservableObject {
    static let shared = ChatPrefs()
    @Published private(set) var pinned: Set<String>
    @Published private(set) var muted: Set<String>
    private let d = UserDefaults.standard

    private init() {
        pinned = Set(d.stringArray(forKey: "chat_pinned") ?? [])
        muted = Set(d.stringArray(forKey: "chat_muted") ?? [])
    }

    func togglePin(_ key: String) {
        if pinned.contains(key) { pinned.remove(key) } else { pinned.insert(key) }
        d.set(Array(pinned), forKey: "chat_pinned")
    }

    func toggleMute(_ key: String) {
        if muted.contains(key) { muted.remove(key) } else { muted.insert(key) }
        d.set(Array(muted), forKey: "chat_muted")
    }
}

/// 聊天室裡要跳到哪一則（點引用、搜尋 ↑↓）；highlight = 目前那則（黃框）。
@MainActor
final class ChatJump: ObservableObject {
    static let shared = ChatJump()
    @Published var target: String?
    @Published var highlight: String?
    func go(_ seq: Int32, highlight on: Bool = false) {
        target = "m:\(seq)"
        highlight = on ? "m:\(seq)" : nil
    }
}

enum ChatSummary {
    /// 最近的聊天（翻好的字）交給 AI 整理重點＋待辦：先用大D的主機（免費、資料不出家門），沒有再用 Gemini 金鑰。
    static func summarize(_ g: TalkGroups.Group, _ msgs: [TalkGroups.Msg], me: String?) async throws -> String {
        let fmt = TalkGroups.shared.fmt
        let chat = ChatFormat.companion.transcript(msgs: msgs, name: { fmt.sender(g: g, m: $0, me: me) }, limit: 150)
        guard !chat.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            throw GeminiClient.Failure(message: "這個聊天還沒有可以整理的文字".tr)
        }
        let language = Fmt.locale.localizedString(forIdentifier: Fmt.locale.identifier) ?? "English"
        let system = "You summarize a chat for the user. Write in \(language). Give 3-7 short bullet points of what matters, " +
            "then a line \"\("待辦".tr):\" listing who needs to do what (or say there is none). Use only what the chat says; do not invent."
        let text = String(chat.suffix(30_000))
        if LocalAI.configured {
            var r = URLRequest(url: URL(string: LocalAI.url.trimmingCharacters(in: CharacterSet(charactersIn: "/")) + "/v1/chat/completions")!,
                               timeoutInterval: 180)
            r.httpMethod = "POST"
            r.setValue("Bearer \(LocalAI.token)", forHTTPHeaderField: "Authorization")
            r.setValue("application/json", forHTTPHeaderField: "Content-Type")
            r.httpBody = try JSONSerialization.data(withJSONObject: [
                "messages": [["role": "system", "content": system], ["role": "user", "content": text]],
                "max_tokens": 1024, "temperature": 0.2,
            ])
            let (data, resp) = try await URLSession.shared.data(for: r)
            let status = (resp as? HTTPURLResponse)?.statusCode ?? 0
            guard status == 200 else { throw GeminiClient.Failure(message: LocalAI.error(data, status: status)) }
            let j = try JSONSerialization.jsonObject(with: data) as? [String: Any]
            let msg = ((j?["choices"] as? [[String: Any]])?.first?["message"] as? [String: Any])?["content"] as? String
            guard let out = msg?.trimmingCharacters(in: .whitespacesAndNewlines), !out.isEmpty else {
                throw GeminiClient.Failure(message: "大D的主機沒有回傳內容".tr)
            }
            return out
        }
        let key = Keychain.get(Keychain.geminiKey) ?? ""
        guard !key.isEmpty else { throw GeminiClient.Failure(message: "沒有可用的 AI：請連上大D的主機，或在設定填 AI 金鑰".tr) }
        let client = GeminiClient(apiKey: key)
        var r = client.request("\(GeminiClient.base)/v1beta/models/\(GeminiClient.models[0]):generateContent", "POST", timeout: 120)
        r.setValue("application/json", forHTTPHeaderField: "Content-Type")
        r.httpBody = try JSONSerialization.data(withJSONObject: [
            "systemInstruction": ["parts": [["text": system]]],
            "contents": [["role": "user", "parts": [["text": text]]]],
            "generationConfig": ["temperature": 0.2],
        ])
        let (data, resp) = try await client.send(r)
        try GeminiClient.check(resp, data)
        return try GeminiClient.parseGenerated(data).text
    }
}

/// 語音訊息：系統語音辨識、即時顯示，說完按送出（不傳聲音檔，對方看字＋翻譯，可以唸出來）。
/// 台語、客語用國語辨識（跟 Android 一樣）。
@MainActor
final class VoiceNote: ObservableObject {
    @Published private(set) var on = false
    @Published private(set) var text = ""
    @Published private(set) var started: Date?
    @Published var error: String?
    private let engine = AVAudioEngine()
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?

    var seconds: Int { started.map { max(1, min(300, Int(Date().timeIntervalSince($0).rounded()))) } ?? 0 }

    private static var locale: Locale {
        let src = TranslateLangs.source
        if src.hasPrefix("nan") || src.hasPrefix("hak") { return Locale(identifier: "zh-TW") }
        return Locale(identifier: src)
    }

    func start() {
        guard !on else { return }
        error = nil
        SFSpeechRecognizer.requestAuthorization { st in
            Task { @MainActor in
                guard st == .authorized else { self.error = "需要語音辨識權限".tr; return }
                self.begin()
            }
        }
    }

    private func begin() {
        guard let rec = SFSpeechRecognizer(locale: Self.locale) ?? SFSpeechRecognizer(), rec.isAvailable else {
            error = "這支手機現在不能語音辨識".tr; return
        }
        do {
            try AudioRoutes.shared.apply(.translate)
            let req = SFSpeechAudioBufferRecognitionRequest()
            req.shouldReportPartialResults = true
            request = req
            let input = engine.inputNode
            let fmt = input.outputFormat(forBus: 0)
            guard fmt.channelCount > 0, fmt.sampleRate > 0 else { throw NSError(domain: "Dylan", code: 1) }
            input.removeTap(onBus: 0)
            input.installTap(onBus: 0, bufferSize: 2048, format: fmt) { buf, _ in req.append(buf) }
            engine.prepare()
            try engine.start()
            text = ""
            started = Date()
            on = true
            task = rec.recognitionTask(with: req) { [weak self] result, err in
                Task { @MainActor in
                    guard let self else { return }
                    if let r = result { self.text = r.bestTranscription.formattedString }
                    if err != nil, self.on, self.text.isEmpty { self.error = "沒有聽到聲音".tr }
                }
            }
        } catch {
            self.error = "麥克風打不開：{0}".trf(error.localizedDescription)
            cleanup()
        }
    }

    /// 停止：回傳（文字、秒數）；沒聽到字回 nil。
    func finish() -> (String, Int)? {
        let out = text.trimmingCharacters(in: .whitespacesAndNewlines)
        let dur = seconds
        cleanup()
        return out.isEmpty ? nil : (out, dur)
    }

    func cancel() { cleanup() }

    private func cleanup() {
        request?.endAudio()
        task?.cancel()
        task = nil
        request = nil
        if engine.isRunning { engine.stop() }
        engine.inputNode.removeTap(onBus: 0)
        on = false
        started = nil
        if !PhoneRecorder.shared.isRecording && !LiveCaptions.shared.running {
            try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        }
    }
}

// MARK: - 小元件

/// 泡泡下方的表情膠囊：emoji＋人數，我按過的有框；點了切換。
struct ReactionCapsules: View {
    let reactions: [(String, Int)]
    let mine: String?
    let toggle: (String) -> Void

    var body: some View {
        HStack(spacing: 4) {
            ForEach(reactions, id: \.0) { r in
                Button { toggle(r.0) } label: {
                    Text(r.1 > 1 ? "\(r.0) \(r.1)" : r.0).font(.labelMedium).foregroundStyle(Brand.text)
                        .padding(.horizontal, 7).padding(.vertical, 2)
                        .background(Capsule().fill(Brand.surfaceHigh))
                        .overlay(Capsule().stroke(r.0 == mine ? Brand.cyan : Brand.outline, lineWidth: r.0 == mine ? 1.5 : 1))
                }
                .buttonStyle(.plain)
            }
        }
    }
}

/// 回覆的引用框（泡泡上方；點了跳到原訊息）。
struct QuoteBox: View {
    let text: String
    let tap: () -> Void
    var body: some View {
        Button(action: tap) {
            HStack(spacing: 6) {
                RoundedRectangle(cornerRadius: 1.5).fill(Brand.cyan).frame(width: 3)
                Text(text).font(.labelMedium).foregroundStyle(Brand.textMuted).lineLimit(2).multilineTextAlignment(.leading)
            }
            .fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal, 8).padding(.vertical, 5)
            .background(RoundedRectangle(cornerRadius: 10).fill(Brand.surfaceHigh.opacity(0.8)))
        }
        .buttonStyle(.plain)
    }
}

/// 照片與位置（⋮ 選單）：照片格子＋位置清單，點了看大圖／開地圖。
struct ChatMediaWall: View {
    @ObservedObject var direct: ChatDirect
    let messages: [TalkGroups.Msg]
    @Environment(\.dismiss) private var dismiss
    @State private var big: UIImage?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    let photos = direct.photos.filter { $0.recalled != true }.reversed().compactMap { p in direct.image(p).map { (p.id, $0) } }
                    Text("照片".tr).font(.titleSmall).foregroundStyle(Brand.text)
                    if photos.isEmpty { Text("還沒有照片".tr).font(.bodySmall).foregroundStyle(Brand.textMuted) }
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 4), count: 3), spacing: 4) {
                        ForEach(photos, id: \.0) { p in
                            Button { big = p.1 } label: {
                                Color.clear.aspectRatio(1, contentMode: .fit)
                                    .overlay(Image(uiImage: p.1).resizable().scaledToFill())
                                    .clipShape(RoundedRectangle(cornerRadius: 6))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    let spots = messages.filter { $0.kind == "location" }.reversed()
                    Text("位置".tr).font(.titleSmall).foregroundStyle(Brand.text).padding(.top, 6)
                    if spots.isEmpty { Text("還沒有位置".tr).font(.bodySmall).foregroundStyle(Brand.textMuted) }
                    ForEach(Array(spots), id: \.seq) { m in
                        if let lat = m.lat?.doubleValue, let lon = m.lon?.doubleValue {
                            Button {
                                let item = MKMapItem(placemark: MKPlacemark(coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lon)))
                                item.name = m.place
                                item.openInMaps()
                            } label: {
                                HStack {
                                    Image(systemName: "mappin.and.ellipse").foregroundStyle(Brand.cyan)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(m.place ?? String(format: "%.5f, %.5f", lat, lon)).font(.bodyMedium).foregroundStyle(Brand.text)
                                        Text(m.name + " · " + TalkGroups.shared.fmt.listTime(at: m.at, now: TalkGroups.nowMs))
                                            .font(.labelSmall).foregroundStyle(Brand.textMuted)
                                    }
                                    Spacer()
                                }
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .padding(16)
            }
            .navigationTitle("照片與位置".tr)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成".tr) { dismiss() } } }
        }
        .fullScreenCover(isPresented: Binding(get: { big != nil }, set: { if !$0 { big = nil } })) {
            if let big { FullScreenPhoto(image: big, dismiss: { self.big = nil }) { Button("關閉".tr) { self.big = nil } } }
        }
    }
}

/// AI 整理重點的結果（整理中／結果／錯誤），可以複製。
struct ChatSummarySheet: View {
    let result: String?
    let error: String?
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    if let error {
                        Text(error).font(.bodyMedium).foregroundStyle(Brand.warning)
                    } else if let result {
                        Text(result).font(.bodyLarge).foregroundStyle(Brand.text).textSelection(.enabled)
                        Text("AI 整理的內容可能有誤，請以原訊息為準。".tr).font(.labelSmall).foregroundStyle(Brand.textFaint)
                    } else {
                        HStack(spacing: 8) { ProgressView(); Text("整理中…".tr).font(.bodyMedium).foregroundStyle(Brand.textMuted) }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
            }
            .navigationTitle("AI 整理重點".tr)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                if let result {
                    ToolbarItem(placement: .cancellationAction) { Button("複製".tr) { UIPasteboard.general.string = result } }
                }
                ToolbarItem(placement: .confirmationAction) { Button("完成".tr) { dismiss() } }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

