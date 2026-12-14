import PhotosUI
import SwiftUI
import TalkCore
import Combine
#if canImport(Translation)
import Translation
#endif

/// 遠距對話（兩地即時翻譯，照 Android `RemoteTalk.kt`、交接/HANDOFF.md「遠距對話」「遠距對話 v2」）：兩支手機透過大D的主機（local-ai/talk.py）轉送文字與原聲。
/// - 自己說的話：即時翻譯同一套辨識（`LiveCaptions`），每一句（含還在說的暫時句，最多每 0.6 秒）送原文＋辨識代碼；說完的一句剪原聲（`TalkClip`）先上傳再送定稿。
/// - 對方說的話：在自己手機上用 Apple 翻譯翻成自己的語言；先播對方原聲、再唸翻譯（`TalkPlayer`）。
/// - 通話對象：主機給一個長期身分（token 存鑰匙圈）；同房待過的人互相成為對象，可以看上線綠點、直接撥打；App 開著時每 20 秒回報上線、收來電。
/// - 對話記錄存在手機（`TalkStore`），可以回播。
@MainActor
final class RemoteTalk: ObservableObject {
    static let shared = RemoteTalk()

    struct Member: Equatable { let id: String, name: String, lang: String, owner: Bool, contact: String?; var p2p = false }
    /// 一句：mine = 自己說的；translated = 翻成自己語言的（自己那句顯示對方看到的語言）；system = 加入／離開
    struct Line: Identifiable, Equatable {
        let key: String
        var from: String, name: String, original: String, lang: String
        var translated: String?
        var mine: Bool, final: Bool
        var system: String?
        var audio: String?
        var id: String { key }
    }
    struct Call: Identifiable, Equatable {
        let base: String, room: String, code: String, from: String, name: String, lang: String, live: Bool, at: Date
        /// 群組通話：群組名稱
        var gname: String? = nil
        var id: String { room }
    }

    @Published private(set) var room: String?
    @Published private(set) var link: String?
    @Published private(set) var me: String?
    @Published private(set) var members: [Member] = []
    @Published private(set) var lines: [Line] = []
    @Published private(set) var connected = false
    @Published private(set) var ended = false
    @Published var error: String?
    @Published private(set) var busy = false
    /// 正在打給誰（對方還沒接）
    @Published private(set) var calling: String?
    /// 對方加入的時間（通話計時從這裡開始）
    @Published private(set) var joinedAt: Date?
    /// 通話縮小了（按返回或從左邊滑）：回到好友清單，通話繼續；上方綠條點了回到通話
    @Published var minimized = false
    /// 收到的邀請連結（dylan://talk）：對話頁看到就問要不要加入
    @Published var pendingInvite: String?
    /// 要翻成自己語言的句子（TalkTranslateHost 拿去翻）
    @Published private(set) var toTranslate: [(key: String, text: String, lang: String)] = []
    /// 通話對象誰在線上（key = id@base）、來電
    @Published private(set) var online: [String: Bool] = [:]
    @Published private(set) var calls: [Call] = []

    static let nameKey = "talk_name", readAloudKey = "talk_speak", playOriginalKey = "talk_play_original"
    static var myName: String {
        get { UserDefaults.standard.string(forKey: nameKey).flatMap { $0.isEmpty ? nil : $0 } ?? DeviceInfo.name }
        set { UserDefaults.standard.set(newValue, forKey: nameKey) }
    }
    static var speakTranslation: Bool { UserDefaults.standard.object(forKey: readAloudKey) as? Bool ?? true }
    static var playOriginal: Bool { UserDefaults.standard.object(forKey: playOriginalKey) as? Bool ?? true }

    /// 連上的位址、主機記住身分用的代表位址、家裡網路的位址
    private var base: String?
    private(set) var canon: String?
    private var lan: String?
    private var token: String?
    private var pollTask: Task<Void, Never>?
    private var presenceTask: Task<Void, Never>?
    private var captionSub: AnyCancellable?
    private var sent: [Int: (String, Bool)] = [:]
    private var sentAt: [Int: Date] = [:]
    private var lineStart: [Int: Int64] = [:]
    /// 每句第一次出字的時間（毫秒）：回音比對只算「對方那句比我這句先到」的（TalkEcho since，1.1.431）
    private var lineSeen: [Int: Int64] = [:]
    private var lastEnd: Int64 = 0
    private var talk: TalkStore.Talk?
    /// 對方定稿的句子：等翻譯好再播、存
    private var finals: [String: (seq: Int, audio: String?, data: Data?)] = [:]
    /// 點對點直連（`TalkP2P`）；主機的 STUN 連接埠（0 = 主機沒開 STUN）
    private var p2p: TalkP2P?
    private var stunPort = 0
    /// 跟對方直連了（文字、原聲不經過主機）
    @Published private(set) var direct = false
    /// 通話為什麼結束（對方拒接、對方已掛斷、對方未接聽）；對話頁上面顯示。
    @Published var note: String?
    /// 一般電話打進來，系統把這通保留了（停收音、先不播）；按「繼續」或發話鍵恢復。
    @Published private(set) var held = false
    /// 撥出去響多久沒人接就結束（跟主機的 RING_SECONDS 一樣 60 秒）。
    private static let ringSeconds: UInt64 = 60
    private var ringTimeout: Task<Void, Never>?

    /// 我說的（辨識代碼）與我看的（翻譯代碼）。
    /// 我說的語言；台語（經主機）在遠距對話暫時當國語（放開後要等主機，之後再做）。
    var mySource: String { HostTaigi.isHostLang(TranslateLangs.source) ? "zh-TW" : TranslateLangs.source }
    var myReading: String { TranslateLangs.translationId(source: mySource) }

    private func resetState() {
        room = nil; link = nil; me = nil; members = []; lines = []; connected = false; ended = false; error = nil
        calling = nil; joinedAt = nil; sent = [:]; sentAt = [:]; lineStart = [:]; lineSeen = [:]; toTranslate = []; finals = [:]
        note = nil; held = false; ringTimeout?.cancel(); ringTimeout = nil
    }

    private static func noteOf(_ reason: String?) -> String? {
        switch reason {
        case "declined": return "對方拒接".tr
        case "hangup": return "對方已掛斷".tr
        case "no_answer": return "對方未接聽".tr
        default: return nil
        }
    }

    /// 通話結束（掛斷、對方掛斷、拒接、未接聽）：撥出去沒接通（拒接、未接聽）就在通話記錄留一筆（可以回撥），顯示原因。
    private func noteEnd(_ reason: String?) {
        ringTimeout?.cancel(); ringTimeout = nil
        let neverConnected = calling != nil && !members.contains { $0.id != me }
        if neverConnected, let who = calling, reason == "declined" || reason == "no_answer" {
            let now = Date()
            TalkStore.shared.save(TalkStore.Talk(id: "call_\(Int(now.timeIntervalSince1970 * 1000))", startedAt: now, endedAt: now,
                                                 partners: [who], lines: [], outcome: reason))
        }
        note = Self.noteOf(reason)
        TalkCallKit.shared.ended(room: room, reason: reason)
        held = false
    }

    /// 系統保留／恢復（CallKit）。
    func setHeld(_ on: Bool) {
        held = on
        if on {
            pttRelease?.cancel(); pttRelease = nil
            if let p = press { finishPress(p) } else { stopMic() }   // 即時開著的話看門狗保留中不會重開
            TalkPlayer.shared.stopAll()
        }
    }

    /// 通話畫面按「繼續」（系統不會自己恢復）。
    func resumeFromHold() {
        guard held else { return }
        held = false
        TalkCallKit.shared.resume(room: room)
        if liveOn && !LiveCaptions.shared.running { toggleMic() }
    }

    func isOnline(_ k: TalkStore.Contact) -> Bool { online[k.key] == true }

    // MARK: HTTP

    func http(_ method: String, _ url: String, body: [String: Any]? = nil, auth: String? = nil, talkToken: String? = nil,
                      contactToken: String? = nil, raw: Data? = nil, contentType: String = "audio/mp4",
                      timeout: TimeInterval = 15) async throws -> (Int, [String: Any]) {
        guard let u = URL(string: url) else { throw URLError(.badURL) }
        var r = URLRequest(url: u, timeoutInterval: timeout)
        r.httpMethod = method
        r.setValue(raw != nil ? contentType : "application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        if let auth { r.setValue("Bearer \(auth)", forHTTPHeaderField: "Authorization") }
        if let talkToken { r.setValue(talkToken, forHTTPHeaderField: "X-Talk-Token") }
        if let contactToken { r.setValue(contactToken, forHTTPHeaderField: "X-Contact-Token") }
        if let raw { r.httpBody = raw } else if let body { r.httpBody = try JSONSerialization.data(withJSONObject: body) }
        let (data, resp) = try await URLSession.shared.data(for: r)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        return (code, (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:])
    }

    /// 主機回的錯誤 → 給人看的文字。舊版主機沒有遠距對話（回 404「not found」）→ 請在 Mac 上更新。
    private func errorText(_ code: Int, _ j: [String: Any]) -> String {
        let e = j["error"] as? String ?? ""
        if code == 404 && (e.isEmpty || e.lowercased() == "not found") {
            return "大D的主機還沒有遠距對話功能：請在 Mac 上重新部署大D的主機（更新到最新版）".tr
        }
        return e.isEmpty ? "連線失敗（{0}）".trf(code) : e
    }

    nonisolated private static func trim(_ u: String) -> String { u.trimmingCharacters(in: CharacterSet(charactersIn: "/")) }

    /// 主機回的身分 → 存起來（token 只有第一次給）。
    private func keepIdentity(_ b: String, _ j: [String: Any]) {
        guard let ct = j["contact"] as? [String: Any], let id = ct["id"] as? String else { return }
        TalkStore.saveIdentity(b, id: id, token: ct["token"] as? String)
    }

    /// 進房：b 代表位址、connectedURL 實際連上的位址。
    private func enter(_ b: String, lan l: String?, _ j: [String: Any], link lk: String?, calling who: String? = nil, connectedURL: String? = nil) {
        resetState()
        minimized = false
        canon = b; base = connectedURL ?? b; lan = l; token = j["token"] as? String
        p2p?.close(); p2p = nil; direct = false
        stunPort = j["stun_port"] as? Int ?? 0
        keepIdentity(b, j)
        room = j["room"] as? String; link = lk; me = j["member"] as? String
        calling = who
        connected = true
        let now = Date()
        talk = TalkStore.Talk(id: "\(room ?? "talk")_\(Int(now.timeIntervalSince1970 * 1000))", startedAt: now, endedAt: now, partners: [], lines: [])
        TalkEcho.shared.clear()
        if let a = j["members"] as? [[String: Any]] { handle(["members": a]) }
        startLoops()
        startPresence()
    }

    // MARK: 開房 / 加入 / 打給對象 / 離開

    func create() {
        guard LocalAI.configured else {
            error = "開遠距對話要先跟大D的主機配對（設定 → 大D的主機）".tr
            return
        }
        resetState(); busy = true
        let url = Self.trim(LocalAI.url)
        Task {
            defer { busy = false }
            var body: [String: Any] = ["name": Self.myName, "lang": mySource, "p2p": true]
            if let id = TalkStore.identity(url) { body["contact"] = id.token }
            do {
                let (code, j) = try await http("POST", url + "/v1/talk", body: body, auth: LocalAI.token)
                guard code == 200 else { error = errorText(code, j); return }
                let lk = j["link"] as? String
                let l = lk.flatMap { URLComponents(string: $0)?.queryItems?.first { $0.name == "lan" }?.value }.map(Self.trim)
                enter(url, lan: l, j, link: lk)
            } catch {
                self.error = "連不到大D的主機：{0}".trf(error.localizedDescription)
            }
        }
    }

    /// 用邀請連結加入（先試家裡網路的位址，再試外面的）。
    func join(_ linkText: String) {
        let comps = URLComponents(string: linkText.trimmingCharacters(in: .whitespacesAndNewlines))
        func q(_ k: String) -> String? { comps?.queryItems?.first { $0.name == k }?.value.flatMap { $0.isEmpty ? nil : $0 } }
        guard let r = q("room"), let c = q("code") else { error = "邀請連結看不懂".tr; return }
        let url = q("url").flatMap { $0.hasPrefix("http") ? Self.trim($0) : nil }
        let l = q("lan").flatMap { $0.hasPrefix("http") ? Self.trim($0) : nil }
        guard let b = url ?? l else { error = "邀請連結看不懂".tr; return }
        pendingInvite = nil
        joinRoom(b, lan: l, room: r, code: c)
    }

    /// 群組通話：撥打的人（主機已經開好房）。
    func enterGroupCall(base b: String, _ j: [String: Any], name: String) {
        enter(b, lan: nil, j, link: nil, calling: name, connectedURL: b)
    }

    /// 群組通話：從聊天室或來電加入。
    func joinGroupCall(base b: String, room r: String, code c: String) {
        joinRoom(b, lan: nil, room: r, code: c)
    }

    private func joinRoom(_ b: String, lan l: String?, room r: String, code c: String) {
        resetState(); busy = true
        Task {
            defer { busy = false }
            var last: String?
            var urls: [String] = []
            for u in [l, b].compactMap({ $0 }) where !urls.contains(u) { urls.append(u) }
            for url in urls {
                var body: [String: Any] = ["room": r, "code": c, "name": Self.myName, "lang": mySource, "p2p": true]
                if let id = TalkStore.identity(b) { body["contact"] = id.token }
                do {
                    let (code, j) = try await http("POST", url + "/v1/talk/join", body: body, timeout: 6)
                    guard code == 200 else { error = errorText(code, j); return }
                    enter(b, lan: l, j, link: nil, connectedURL: url)
                    return
                } catch { last = error.localizedDescription }
            }
            error = "連不到對方的主機：{0}".trf(last ?? "")
        }
    }

    /// 接來電。
    func answer(_ call: Call) {
        TalkRing.stop()
        calls.removeAll { $0.room == call.room }
        let k = TalkStore.shared.contacts.first { $0.id == call.from && $0.base == call.base }
        joinRoom(call.base, lan: k?.lan, room: call.room, code: call.code)
    }

    /// 拒接／看過的未接來電拿掉。
    /// [decline] = 響著時按「拒接」（一對一的話撥的人會看到「對方拒接」）。
    func dismiss(_ call: Call, decline: Bool = false) {
        TalkRing.stop()
        calls.removeAll { $0.room == call.room }
        guard let id = TalkStore.identity(call.base) else { return }
        Task { _ = try? await http("POST", "\(call.base)/v1/talk/dismiss", body: ["room": call.room, "decline": decline], contactToken: id.token) }
    }

    /// 直接打給通話過的對象：開房並在對方那邊留來電。
    func call(_ k: TalkStore.Contact) {
        guard let id = TalkStore.identity(k.base) else {
            error = "這台主機上沒有你的通話身分，請先用邀請連結對話一次".tr
            return
        }
        resetState(); busy = true
        Task {
            defer { busy = false }
            var last: String?
            var urls: [String] = []
            for u in [k.lan, k.base].compactMap({ $0 }) where !urls.contains(u) { urls.append(u) }
            for url in urls {
                do {
                    let (code, j) = try await http("POST", url + "/v1/talk/call", body: ["to": k.id, "name": Self.myName, "lang": mySource, "p2p": true],
                                                   contactToken: id.token, timeout: 6)
                    guard code == 200 else { error = errorText(code, j); return }
                    enter(k.base, lan: k.lan, j, link: nil, calling: k.name, connectedURL: url)
                    if let r = room { TalkCallKit.shared.outgoing(room: r, name: k.name) }   // 系統「撥號中」
                    TalkRing.startRingback()   // 等對方接：回鈴音
                    // 響 60 秒沒人接：結束，顯示「對方未接聽」（主機那邊同時也不再響）
                    ringTimeout?.cancel()
                    ringTimeout = Task { [weak self] in
                        try? await Task.sleep(nanoseconds: Self.ringSeconds * 1_000_000_000)
                        guard let self, !Task.isCancelled, self.connected, !self.members.contains(where: { $0.id != self.me }) else { return }
                        self.leave(reason: "no_answer")
                    }
                    return
                } catch { last = error.localizedDescription }
            }
            error = "連不到主機：{0}".trf(last ?? "")
        }
    }

    func leave(reason: String? = nil) {
        liveOn = false; watchdog?.cancel(); watchdog = nil
        noteEnd(reason)
        let b = base, t = token, r = room
        pollTask?.cancel(); pollTask = nil
        captionSub = nil
        stopMic()
        TalkRing.stop()
        TalkPlayer.shared.stopAll()
        p2p?.close(); p2p = nil; direct = false
        if let b, let t, let r { Task { _ = try? await http("DELETE", "\(b)/v1/talk/\(r)", talkToken: t) } }
        base = nil; canon = nil; token = nil; talk = nil
        connected = false; ended = true; calling = nil
        error = nil   // 掛斷了：不要留著「重新連線中」
    }

    func reset() { if connected { leave() }; resetState() }

    // MARK: 說話（麥克風開關）

    /// 開始／暫停聽自己說話（翻成對方的語言，自己的畫面也看得到對方大概會看到什麼）。
    func toggleMic() {
        let lc = LiveCaptions.shared
        if lc.running { stopMic(); return }
        let other = members.first { $0.id != me }
        var target = other.map { TranslateLangs.translationId(source: $0.lang) } ?? ""
        if target.isEmpty || TranslateLangs.same(source: mySource, target: target) { target = myReading.hasPrefix("en") ? "zh-Hant" : "en" }
        TalkClip.enabled = true
        lastEnd = TalkClip.samples
        LiveCaptions.talkCall = true   // 通話模式：回音消除、播放時照樣聽（雙方可以同時說話）
        DirectLog.log("talk mic on src=\(mySource) target=\(target) mode=\(liveMode ? "live" : "ptt") p2p=\(p2p?.open == true)")
        lc.start(sourceId: mySource, targetId: target)
    }

    /// 換我說的語言（通話中上方「我說」、我的）：存成翻譯的「說的」，麥克風開著就用新語言重新聽。
    func changeLanguage(_ id: String) {
        TranslateLangs.source = id
        objectWillChange.send()
        if LiveCaptions.shared.running { stopMic(); toggleMic() }
    }

    // MARK: 按住發話（對講機模式，照 Android pttDown／pttUp）

    /// 一次按住發話＝一則訊息（照 Android `Press`）：[id] 是這則的編號，[afterLine] 之後辨識出來的段落都併進來，
    /// [startSample] = 按下前 0.2 秒的麥克風位置（原聲片段從這裡剪到放開）。
    private struct Press { let id: Int; let afterLine: Int; let startSample: Int64; let lang: String; let at: Int64 = Int64(Date().timeIntervalSince1970 * 1000) }
    private var press: Press?
    private var pressSeq = 2_000_000
    /// 併進發話的段落編號上限（之後一般的一句一句送要跳過）。
    private var pressLinesUpTo = 0
    private var pressSentAt = Date.distantPast
    private var pressSentText = ""
    /// 放開後正在送出（這時再按下是新的一次）。
    private var pttFinishing = false
    private var pttRelease: DispatchWorkItem?

    private func pressPieces(_ p: Press, _ ls: [LiveCaptions.Line]) -> [LiveCaptions.Line] { ls.filter { $0.id > p.afterLine } }

    /// 按住中：這次的段落接成一句（TalkCore 的 PttText），畫面一個泡泡；對方那邊每 0.6 秒更新同一則。
    private func pressUpdate(_ p: Press, _ ls: [LiveCaptions.Line]) {
        let pieces = pressPieces(p, ls)
        if let m = pieces.map(\.id).max(), m > pressLinesUpTo { pressLinesUpTo = m }
        let text = PttText.shared.join(pieces: pieces.map(\.original))
        guard !text.trimmingCharacters(in: .whitespaces).isEmpty, !TalkEcho.shared.isEcho(mine: text, now: TalkGroups.nowMs, since: p.at), let me else { return }
        upsert(Line(key: "\(me):m\(p.id)", from: me, name: "", original: text, lang: p.lang, translated: nil, mine: true, final: false))
        if text != pressSentText, Date().timeIntervalSince(pressSentAt) >= 0.6 {
            pressSentAt = Date(); pressSentText = text
            post(p.id, text, p.lang, false, nil)
        }
    }

    /// 按下：開始一次發話（每次都是新的一段辨識）。放開後 0.6 秒內又按下 → 接著同一次。
    func pttDown() {
        if held { resumeFromHold() }
        liveNote = nil
        if press != nil && !pttFinishing { pttRelease?.cancel(); pttRelease = nil; return }   // 還在同一次
        let after = LiveCaptions.shared.lines.map(\.id).max() ?? 0
        pressLinesUpTo = max(pressLinesUpTo, after)
        pressSentAt = .distantPast; pressSentText = ""
        pressSeq += 1
        press = Press(id: pressSeq, afterLine: after, startSample: max(0, TalkClip.samples - Int64(0.2 * TalkClip.sampleRate)), lang: mySource)
        if !LiveCaptions.shared.running { toggleMic() }
    }

    /// 放開：再聽 0.6 秒（最後一個字），這次說的全部接成一句送出一次（原聲從按下剪到放開），然後關麥克風。
    func pttUp() {
        guard let p = press else { return }
        let w = DispatchWorkItem { [weak self] in self?.finishPress(p) }
        pttRelease = w
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.6, execute: w)
    }

    private func finishPress(_ p: Press) {
        pttRelease = nil
        pttFinishing = true
        if LiveCaptions.shared.running { LiveCaptions.shared.stop() }   // 還在說的那段變成定稿（麥克風停，原聲緩衝還在）
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.15) { [weak self] in
            guard let self else { return }
            let pieces = self.pressPieces(p, LiveCaptions.shared.lines)
            if let m = pieces.map(\.id).max(), m > self.pressLinesUpTo { self.pressLinesUpTo = m }
            if self.press?.id == p.id { self.press = nil }
            let text = PttText.shared.join(pieces: pieces.map(\.original))
            Task { @MainActor in
                if !text.trimmingCharacters(in: .whitespaces).isEmpty, !TalkEcho.shared.isEcho(mine: text, now: TalkGroups.nowMs, since: p.at), let me = self.me {
                    let tr = PttText.shared.joinTranslations(pieces: pieces.map(\.translated))
                    self.upsert(Line(key: "\(me):m\(p.id)", from: me, name: "", original: text, lang: p.lang, translated: tr, mine: true, final: true))
                    self.lineStart[p.id] = p.startSample
                    await self.finishMine(p.id, text, p.lang, tr).value   // 剪原聲要緩衝還在
                } else if let me = self.me {
                    self.lines.removeAll { $0.key == "\(me):m\(p.id)" }
                }
                self.pttFinishing = false
                if self.press == nil { self.stopMic() }   // 送出時又按了新的一次：麥克風留著
            }
        }
    }

    /// 對方發話中：對方那句還沒說完，或正在播對方的話。
    var otherTalking: Bool { lines.contains { !$0.mine && !$0.final } || TalkPlayer.shared.playing }

    // MARK: 對講｜即時（測試版）（照 Android：talk_input = ptt／live）

    static let inputKey = "talk_input"
    /// 即時對話模式（一直聽，停頓就送出一句）；預設對講（按住發話）
    @Published var liveMode = UserDefaults.standard.string(forKey: RemoteTalk.inputKey) == "live"
    /// 即時對話開著（按了「開始即時」）
    @Published private(set) var liveOn = false
    /// 即時對話自動切回對講時的說明（狀態列最優先顯示；換模式或再開始就清掉）
    @Published var liveNote: String?
    private var watchdog: Task<Void, Never>?
    private var restarts: [Date] = []
    private var lastTextAt = Date()

    /// 換模式：先停掉正在收的。
    func setLiveMode(_ on: Bool) {
        guard on != liveMode else { return }
        liveNote = nil
        if liveOn { stopLive() }
        if press != nil { pttRelease?.cancel(); pttRelease = nil; if let p = press { finishPress(p) } }
        else if LiveCaptions.shared.running { stopMic() }
        liveMode = on
        UserDefaults.standard.set(on ? "live" : "ptt", forKey: Self.inputKey)
    }

    /// 即時：點一下開始（一直聽，停頓就送出；走原本逐句送的流程），再點停止。
    func toggleLive() {
        if liveOn { stopLive(); return }
        if held { resumeFromHold() }
        liveNote = nil
        liveOn = true
        restarts = []
        lastTextAt = Date()
        if !LiveCaptions.shared.running { toggleMic() }
        watchdog?.cancel()
        // 看門狗（以前會卡住）：每 3 秒看一次；辨識停了、出錯、或我一直在說但 12 秒沒新字 → 重開；2 分鐘內 3 次 → 切回對講
        watchdog = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 3_000_000_000)
                guard let self, self.liveOn, self.connected else { return }
                if self.held { continue }
                let lc = LiveCaptions.shared
                let stuck = Date().timeIntervalSince(LiveCaptions.lastVoice) < 10 && Date().timeIntervalSince(self.lastTextAt) > 12
                guard !lc.running || lc.error != nil || stuck else { continue }
                self.restarts = self.restarts.filter { Date().timeIntervalSince($0) < 120 } + [Date()]
                NSLog("[TalkLive] restart (running=\(lc.running) error=\(lc.error ?? "-") stuck=\(stuck)) #\(self.restarts.count)")
                DirectLog.log("talk live restart running=\(lc.running) error=\(lc.error ?? "-") stuck=\(stuck) #\(self.restarts.count)")
                if self.restarts.count >= 3 {
                    self.stopLive()
                    self.setLiveMode(false)
                    self.liveNote = "即時對話不太穩定，已切回對講模式（按住發話）".tr
                    return
                }
                self.stopMic()
                self.lastTextAt = Date()
                try? await Task.sleep(nanoseconds: 300_000_000)
                if self.liveOn, self.connected { self.toggleMic() }
            }
        }
    }

    func stopLive() {
        liveOn = false
        watchdog?.cancel(); watchdog = nil
        stopMic()
    }

    private func stopMic() {
        if LiveCaptions.shared.running {
            DirectLog.log("talk mic off\(LiveCaptions.shared.error.map { " error=\($0)" } ?? "")")
            LiveCaptions.shared.stop()
        }
        LiveCaptions.talkCall = false
        TalkClip.enabled = false
    }

    // MARK: 上線回報（App 開著時每 20 秒；回這些對象誰在線上、誰打給我）

    /// 不顯示我的上線狀態（使用者 2026-12-08，跟 Android talk_hide_presence 一樣）。每次回報都帶給主機。
    static let hidePresenceKey = "talk_hide_presence"
    static var hidePresence: Bool { UserDefaults.standard.bool(forKey: hidePresenceKey) }

    /// 改了馬上告訴每台主機
    func pushHidePresence() {
        let hidden = Self.hidePresence
        Task {
            for b in TalkStore.bases {
                guard let id = TalkStore.identity(b) else { continue }
                _ = try? await http("POST", b + "/v1/talk/presence", body: ["watch": [String](), "hidden": hidden], contactToken: id.token, timeout: 8)
            }
        }
    }

    func startPresence() {
        guard presenceTask == nil, !TalkStore.bases.isEmpty else { return }
        TalkPushKit.shared.upload()   // 來電推播 token 登記到主機（同樣的不重送）
        PhotoSeal.register()          // 照片中繼用的裝置公鑰登記到主機
        presenceTask = Task { [weak self] in
            while !Task.isCancelled {
                guard let self else { return }
                ChatNotifications.shared.upload()
                let started = Date()
                let known = Set(self.calls.filter(\.live).map(\.room))
                await self.presenceOnce(known: known)
                // 來電有變（新來電、取消、響到時間）→ 馬上再問；主機有等的話已經過了快 20 秒；舊主機馬上回 → 照舊每 20 秒
                if Set(self.calls.filter(\.live).map(\.room)) == known {
                    let left = 20 - Date().timeIntervalSince(started)
                    if left > 0 { try? await Task.sleep(nanoseconds: UInt64(left * 1_000_000_000)) }
                }
            }
        }
    }

    func stopPresence() { presenceTask?.cancel(); presenceTask = nil }

    /// App 到背景了：告訴主機，之後的來電要推播（不然主機以為我還在前面長輪詢，不送推播）。
    func reportBackground() {
        let bases = TalkStore.bases
        guard !bases.isEmpty else { return }
        var bg = UIBackgroundTaskIdentifier.invalid
        bg = UIApplication.shared.beginBackgroundTask { UIApplication.shared.endBackgroundTask(bg) }
        Task {
            for b in bases {
                guard let id = TalkStore.identity(b) else { continue }
                _ = try? await http("POST", b + "/v1/talk/presence", body: ["watch": [String](), "fg": false, "hidden": Self.hidePresence], contactToken: id.token, timeout: 8)
            }
            UIApplication.shared.endBackgroundTask(bg)
        }
    }

    private func presenceOnce(known: Set<String> = []) async {
        var on: [String: Bool] = [:]
        var found: [Call] = []
        let store = TalkStore.shared
        for (bi, b) in TalkStore.bases.enumerated() {
            guard let id = TalkStore.identity(b) else { continue }
            let watch = store.contacts.filter { $0.base == b }
            // 第一台主機：沒變就讓主機等（最多 20 秒），有來電、來電取消馬上回 → 鈴聲不會晚 20 秒才響
            var pbody: [String: Any] = ["watch": watch.map(\.id), "name": Self.myName, "lang": mySource,
                                        "fg": UIApplication.shared.applicationState == .active,   // App 在前面：主機直接從這裡給來電，不推播
                                        "hidden": Self.hidePresence]   // 不顯示我的上線狀態（主機照常收回報，朋友看到不在線上）
            if bi == 0 { pbody["wait"] = 20; pbody["live"] = calls.filter { $0.live && $0.base == b && known.contains($0.room) }.map(\.room) }
            var urls: [String] = []
            for u in [watch.compactMap(\.lan).first, b].compactMap({ $0 }) where !urls.contains(u) { urls.append(u) }
            for url in urls {
                guard let (code, j) = try? await http("POST", url + "/v1/talk/presence", body: pbody,
                                                      contactToken: id.token, timeout: bi == 0 ? 30 : 8) else { continue }
                if code != 200 { break }
                var pendingIds = Set<String>()
                let avatars = TalkAvatars.shared
                avatars.pushIfMissing(base: b, serverAv: (j["av"] as? NSNumber)?.int64Value ?? -1)
                TalkProfile.shared.pushIfNeeded(b)   // 主機還沒有我的資料（至少時區）就補傳
                TalkGroups.shared.onPresence(base: b, presence: j)   // 群組未讀、群組邀請
                for (k, v) in (j["peers"] as? [String: [String: Any]]) ?? [:] {
                    on["\(k)@\(b)"] = v["online"] as? Bool ?? false
                    avatars.sync(base: b, id: k, av: (v["av"] as? NSNumber)?.int64Value ?? 0)
                    if v["pending"] as? Bool == true { pendingIds.insert(k) }
                    if let old = watch.first(where: { $0.id == k }) {
                        let n = v["name"] as? String ?? "", uid = (v["uid"] as? String).flatMap { $0.isEmpty ? nil : $0 }
                        if (!n.isEmpty && n != old.name) || (uid != nil && uid != old.uid) {
                            var c = old
                            if !n.isEmpty { c.name = n }
                            if let l = v["lang"] as? String, !l.isEmpty { c.lang = l }
                            if let uid { c.uid = uid }
                            store.upsert(c)
                        }
                    }
                }
                for r in (j["requests"] as? [[String: Any]]) ?? [] {
                    avatars.sync(base: b, id: r["id"] as? String ?? "", av: (r["av"] as? NSNumber)?.int64Value ?? 0)
                }
                for c in (j["calls"] as? [[String: Any]]) ?? [] {
                    avatars.sync(base: b, id: c["from"] as? String ?? "", av: (c["av"] as? NSNumber)?.int64Value ?? 0)
                }
                let reqs = ((j["requests"] as? [[String: Any]]) ?? []).map {
                    TalkFriends.Request(base: b, id: $0["id"] as? String ?? "", name: $0["name"] as? String ?? "",
                                        lang: $0["lang"] as? String ?? "", uid: $0["uid"] as? String ?? "")
                }
                TalkFriends.shared.onPresence(base: b, uid: j["uid"] as? String, pending: pendingIds, requests: reqs)
                for o in (j["calls"] as? [[String: Any]]) ?? [] {
                    found.append(Call(base: b, room: o["room"] as? String ?? "", code: o["code"] as? String ?? "",
                                      from: o["from"] as? String ?? "", name: o["name"] as? String ?? "", lang: o["lang"] as? String ?? "",
                                      live: o["live"] as? Bool ?? false, at: Date(timeIntervalSince1970: o["at"] as? Double ?? 0),
                                      gname: o["gname"] as? String))
                }
                break
            }
        }
        online = on
        // 正在通話中的那通不算來電
        calls = found.filter { $0.room != room }
        TalkCallKit.shared.syncIncoming(calls, inCall: connected)
    }

    // MARK: 背景迴圈

    private func startLoops() {
        pollTask?.cancel()
        // 收：長輪詢（最多等 25 秒），斷線就過幾秒再連
        pollTask = Task { [weak self] in
            var after = 0, fails = 0
            while !Task.isCancelled {
                guard let self, let b = self.base, let t = self.token, let r = self.room else { break }
                do {
                    let (code, j) = try await self.http("GET", "\(b)/v1/talk/\(r)?after=\(after)&wait=25", talkToken: t, timeout: 35)
                    if code != 200 {
                        self.error = self.errorText(code, j)
                        if code == 404 || code == 401 { self.noteEnd(nil); self.connected = false; self.ended = true; self.error = nil; self.stopMic(); self.p2p?.close(); self.p2p = nil; self.direct = false; break }   // 房間沒了＝對話結束
                        try? await Task.sleep(nanoseconds: 3_000_000_000); continue
                    }
                    fails = 0
                    after = (j["seq"] as? Int) ?? after
                    self.handle(j)
                    if j["ended"] as? Bool == true {
                        self.noteEnd(j["reason"] as? String)
                        TalkRing.stop(); TalkPlayer.shared.stopAll()
                        self.ended = true; self.connected = false; self.calling = nil; self.error = nil; self.stopMic(); break
                    }
                } catch {
                    if Task.isCancelled { break }
                    fails += 1
                    if fails >= 2 { self.error = "連線中斷，重新連線中…".tr }
                    try? await Task.sleep(nanoseconds: UInt64(min(10.0, 1.5 * Double(fails)) * 1_000_000_000))
                }
            }
        }
        // 送：看 LiveCaptions 的句子，有新的或變了就送（暫時句最多每 0.6 秒一次）
        captionSub = LiveCaptions.shared.$lines.sink { [weak self] ls in
            Task { @MainActor in self?.sendMine(ls) }
        }
    }

    private var lastSeenText = ""
    private func sendMine(_ ls: [LiveCaptions.Line]) {
        let snap = ls.last.map { "\($0.id):\($0.original)" } ?? ""
        if snap != lastSeenText { lastSeenText = snap; lastTextAt = Date() }
        // 對講機：按住發話的這一次整個當成一則（不照辨識器的分段一句一句送）
        if let p = press { if connected { pressUpdate(p, ls) }; return }
        guard connected, LiveCaptions.shared.running else { return }
        let lang = LiveCaptions.shared.source
        for l in ls.suffix(6) {
            if l.id <= pressLinesUpTo { continue }   // 已經併進某次發話的段落
            if lineSeen[l.id] == nil { lineSeen[l.id] = TalkGroups.nowMs }
            if lineStart[l.id] == nil {
                // 辨識器出字比開口晚：往前抓 1.2 秒，但不早於上一句結束
                lineStart[l.id] = max(lastEnd, TalkClip.samples - Int64(1.2 * TalkClip.sampleRate))
            }
            let final = !l.partial
            if let prev = sent[l.id], prev.0 == l.original, prev.1 == final {
                // 自己那句的翻譯晚到：更新畫面
                if final, let me, let i = lines.firstIndex(where: { $0.key == "\(me):m\(l.id)" }), lines[i].translated != l.translated {
                    lines[i].translated = l.translated
                    if let t = l.translated { fillRecordTranslation(l.original, t) }   // 記錄裡那句補上譯文
                }
                continue
            }
            // 回音：麥克風聽到的其實是剛播出來的對方原聲／翻譯（喇叭漏進來）→ 不送、不顯示（照 Android TalkEcho）
            if TalkEcho.shared.isEcho(mine: l.original, now: TalkGroups.nowMs, since: lineSeen[l.id] ?? TalkGroups.nowMs) {
                sent[l.id] = (l.original, final)
                if let me { lines.removeAll { $0.key == "\(me):m\(l.id)" } }
                NSLog("[RemoteTalk] echo dropped: \(l.original)")
                DirectLog.log("talk echo dropped #\(l.id) final=\(final) len=\(l.original.count)")   // 不記內容
                continue
            }
            if l.partial, let at = sentAt[l.id], Date().timeIntervalSince(at) < 0.6 { continue }
            sentAt[l.id] = Date()
            sent[l.id] = (l.original, final)
            if let me { upsert(Line(key: "\(me):m\(l.id)", from: me, name: "", original: l.original, lang: lang,
                                    translated: l.translated ?? l.draft, mine: true, final: final)) }
            if final {
                DirectLog.log("talk my line #\(l.id) final len=\(l.original.count)")
                finishMine(l.id, l.original, lang, l.translated)
            } else { post(l.id, l.original, lang, false, nil) }
        }
    }

    /// 自己說完一句：剪原聲 → 上傳 → 送定稿（帶原聲）→ 存進記錄。
    @discardableResult
    private func finishMine(_ id: Int, _ text: String, _ lang: String, _ translated: String?) -> Task<Void, Never> {
        let start = lineStart[id] ?? lastEnd
        let end = TalkClip.samples
        lastEnd = end
        let b = base, t = token, r = room, tk = talk
        return Task {
            var aid: String?
            var file: URL?
            if let tk {
                let out = TalkStore.dir(tk.id).appendingPathComponent("m\(id).m4a")
                file = await Task.detached { TalkClip.clip(from: start, to: end, out: out) }.value
                // 直連：原聲片段跟這句一起直接送給對方
                if members.count == 2, let d = p2p, d.open, d.sendLine("m\(id)", text: text, lang: lang, final: true, clip: file.flatMap { try? Data(contentsOf: $0) }) {
                    DirectLog.log("talk sent #\(id) via p2p clip=\(file != nil)")
                    record(.init(mine: true, name: Self.myName, text: text, lang: lang, translated: translated, audio: file?.lastPathComponent, at: Date()))
                    return
                }
                if let file, let b, let t, let r, let data = try? Data(contentsOf: file),
                   let (code, j) = try? await http("POST", "\(b)/v1/talk/\(r)/audio", talkToken: t, raw: data), code == 200 {
                    aid = j["audio"] as? String
                }
            }
            DirectLog.log("talk sent #\(id) via host audio=\(aid != nil) members=\(members.count) p2p=\(p2p?.open == true)")
            post(id, text, lang, true, aid)
            record(.init(mine: true, name: Self.myName, text: text, lang: lang, translated: translated, audio: file?.lastPathComponent, at: Date()))
        }
    }

    private var typedId = 900_000

    /// 通話中打字／傳貼圖：跟說的話一樣當成一句送（對方照常翻譯；貼圖就是 emoji，翻不翻都一樣）。
    func sendTyped(_ raw: String) {
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard connected, !text.isEmpty, let me else { return }
        typedId += 1
        // 打的字帶偵測到的語言（照 Android）；貼圖用設定的語言
        let id = typedId, lang = Self.isSticker(text) ? mySource : TalkGroups.sendLang(text, mine: mySource)
        upsert(Line(key: "\(me):m\(id)", from: me, name: "", original: text, lang: lang, translated: nil, mine: true, final: true))
        post(id, text, lang, true, nil)
        record(.init(mine: true, name: Self.myName, text: text, lang: lang, translated: nil, audio: nil, at: Date()))
    }

    /// 只有 emoji（貼圖）的一句：畫面放大顯示。
    nonisolated static func isSticker(_ t: String) -> Bool {
        let s = t.trimmingCharacters(in: .whitespaces)
        return !s.isEmpty && s.count <= 3 && s.unicodeScalars.allSatisfy { $0.properties.isEmojiPresentation || $0.properties.isEmoji && $0.value > 0x238C || $0.value == 0xFE0F || $0.value == 0x200D }
    }

    private func post(_ id: Int, _ text: String, _ lang: String, _ final: Bool, _ audio: String?) {
        // 直連打通了：直接送給對方，不經過主機
        if audio == nil, members.count == 2, let d = p2p, d.open, d.sendLine("m\(id)", text: text, lang: lang, final: final) { return }
        guard let b = base, let t = token, let r = room else { return }
        var body: [String: Any] = ["line": "m\(id)", "text": text, "lang": lang, "final": final]
        if let audio { body["audio"] = audio }
        Task {
            let res = try? await http("POST", "\(b)/v1/talk/\(r)/msg", body: body, talkToken: t)
            if final || res?.0 != 200 { DirectLog.log("talk msg #\(id) final=\(final) → \(res.map { String($0.0) } ?? "error")") }
        }
    }

    private func upsert(_ line: Line) {
        if let i = lines.firstIndex(where: { $0.key == line.key }) { lines[i] = line } else { lines.append(line) }
        if lines.count > 300 { lines.removeFirst(lines.count - 300) }
    }

    /// 自己那句存進記錄時譯文還沒好：好了再補上。
    private func fillRecordTranslation(_ text: String, _ translated: String) {
        guard var tk = talk, let i = tk.lines.lastIndex(where: { $0.mine && $0.text == text && ($0.translated ?? "").isEmpty }) else { return }
        tk.lines[i].translated = translated
        talk = tk
        TalkStore.shared.save(tk)
    }

    /// 存進這次對話的記錄（定稿的句子）。
    private func record(_ line: TalkStore.TalkLine) {
        guard var tk = talk else { return }
        let partners = members.filter { $0.id != me }.map(\.name)
        tk.partners = partners.isEmpty ? tk.partners : partners
        tk.endedAt = Date()
        tk.lines.append(line)
        talk = tk
        TalkStore.shared.save(tk)
    }

    private func handle(_ j: [String: Any]) {
        if let a = j["members"] as? [[String: Any]] {
            members = a.map { Member(id: $0["id"] as? String ?? "", name: $0["name"] as? String ?? "",
                                     lang: $0["lang"] as? String ?? "", owner: $0["owner"] as? Bool ?? false,
                                     contact: ($0["contact"] as? String).flatMap { $0.isEmpty ? nil : $0 },
                                     p2p: $0["p2p"] as? Bool ?? false) }
            if members.count > 1 {
                if calling != nil { TalkRing.stop() }
                ringTimeout?.cancel(); ringTimeout = nil
                if joinedAt == nil, let r = room {   // 剛接通：系統「通話中」（在 App 裡接的來電也報上去，系統才會保留／藍牙掛斷）
                    TalkCallKit.shared.connected(room: r, name: members.first { $0.id != me }?.name ?? calling ?? "")
                }
                calling = nil
                if joinedAt == nil { joinedAt = Date() }
            }
            // 記住通話對象（記在這台主機的代表位址下）
            if let host = canon {
                for m in members where m.id != me {
                    if let c = m.contact { TalkStore.shared.upsert(.init(id: c, name: m.name, lang: m.lang, base: host, lan: lan, lastTalk: Date(), uid: nil)) }
                }
            }
        }
        if let m = j["me"] as? String, !m.isEmpty { me = m }
        connected = true; error = nil
        if j["members"] != nil {
            // 點對點：對方離開了就關掉；我是開房／撥打的人、對方也會直連 → 我發起
            // 3 人以上（群組）一律經主機：直連只到一個人，其他人會漏掉
            if let cur = p2p, !members.contains(where: { $0.id == cur.peer }) || members.count > 2 { cur.close(); p2p = nil; direct = false }
            if p2p == nil, members.count == 2, members.first(where: { $0.id == me })?.owner == true,
               let other = members.first(where: { $0.id != me && $0.p2p }) { startP2P(other.id, offerer: true) }
        }
        for m in (j["msgs"] as? [[String: Any]]) ?? [] {
            let from = m["from"] as? String ?? "", name = m["name"] as? String ?? ""
            if let sys = m["sys"] as? String {
                if from != me {
                    upsert(Line(key: "sys\(m["seq"] as? Int ?? 0)", from: from, name: name, original: "", lang: "", translated: nil,
                                mine: false, final: true,
                                system: sys == "join" ? "{0} 加入了對話".trf(name) : "{0} 離開了對話".trf(name)))
                }
                continue
            }
            if let sigText = m["sig"] as? String {
                // 直連的信令（只會收到給自己的）
                if from != me, let sig = (try? JSONSerialization.jsonObject(with: Data(sigText.utf8))) as? [String: Any] {
                    if p2p == nil, members.count <= 2, sig["type"] as? String == "offer" { startP2P(from, offerer: false) }
                    if let cur = p2p, cur.peer == from { cur.onSignal(sig) }
                }
                continue
            }
            if from == me { continue }
            receiveLine(from: from, name: name, line: m["line"] as? String ?? "", text: m["text"] as? String ?? "",
                        lang: m["lang"] as? String ?? "", final: m["final"] as? Bool ?? false,
                        seq: m["seq"] as? Int ?? 0, audio: m["audio"] as? String, data: nil)
        }
    }

    /// 收到對方一句（經主機或直連都一樣）。同一句已經定稿（兩條路都收到）就不再處理。
    private func receiveLine(from: String, name name0: String, line: String, text: String, lang: String, final: Bool,
                             seq: Int, audio: String?, data: Data?) {
        let key = "\(from):\(line)"
        if lines.first(where: { $0.key == key })?.final == true { return }
        let name = name0.isEmpty ? (members.first { $0.id == from }?.name ?? "") : name0
        let old = lines.first { $0.key == key }?.translated
        upsert(Line(key: key, from: from, name: name, original: text, lang: lang, translated: old, mine: false, final: final,
                    audio: audio ?? (data != nil ? "p2p" : nil)))
        if final { finals[key] = (seq, audio, data) }
        if TranslateLangs.same(source: lang, target: myReading) || text.isEmpty {
            setTranslated(key, text)
        } else {
            toTranslate.append((key, text, lang))
        }
    }

    /// 開始點對點直連（offerer = 我發起）。信令經主機送給 peer；WebRTC 的回呼切回主執行緒。
    private func startP2P(_ peer: String, offerer: Bool) {
        guard let b = base, let t = token, let r = room else { return }
        let stun = TalkP2P.stunURL(canon ?? b, port: stunPort)
        p2p = TalkP2P(peer: peer, offerer: offerer, stun: stun,
            sendSig: { [weak self] sig in
                guard let data = try? JSONSerialization.data(withJSONObject: sig), let str = String(data: data, encoding: .utf8) else { return }
                Task { @MainActor in _ = try? await self?.http("POST", "\(b)/v1/talk/\(r)/sig", body: ["to": peer, "data": str], talkToken: t) }
            },
            onLine: { [weak self] m, clip in
                Task { @MainActor in
                    self?.receiveLine(from: peer, name: "", line: m["line"] as? String ?? "", text: m["text"] as? String ?? "",
                                      lang: m["lang"] as? String ?? "", final: m["final"] as? Bool ?? false,
                                      seq: Int(Date().timeIntervalSince1970 * 1000) % 1_000_000_000, audio: nil, data: clip)
                }
            },
            onState: { [weak self] open in Task { @MainActor in self?.direct = open } })
        if p2p == nil { NSLog("[RemoteTalk] p2p unavailable") }
    }

    /// 拿走要翻的句子（空的時候不要再設一次，免得 onReceive 一直被叫）。
    func takeTranslations() -> [(key: String, text: String, lang: String)] {
        guard !toTranslate.isEmpty else { return [] }
        defer { toTranslate = [] }
        return toTranslate
    }

    func translationFailed(_ key: String, _ original: String, _ why: String) {
        if let i = lines.firstIndex(where: { $0.key == key }), lines[i].translated == nil { setTranslated(key, original, apply: false) }
        error = "這支手機翻不了對方的語言（{0}）。可以到「翻譯」分頁用同樣的語言翻一次，系統會問要不要下載。".trf(why)
    }

    func setTranslated(_ key: String, _ raw: String, apply: Bool = true) {
        guard let i = lines.firstIndex(where: { $0.key == key }) else { return }
        let text = apply ? TranslateFixes.apply(raw, lang: myReading) : raw
        lines[i].translated = text
        let l = lines[i]
        guard l.final, !l.mine, let f = finals.removeValue(forKey: key) else { return }
        if LiveCaptions.watchCaptions { PhoneLink.shared.sendCaption(text, original: l.original) }
        // 說完的一句：下載原聲 → 先播原聲、再唸翻譯；存進記錄
        let b = base, t = token, r = room, tk = talk, reading = myReading
        Task {
            var clip: URL?
            if let d = f.data, let tk {   // 直連：原聲片段已經一起收到
                let out = TalkStore.dir(tk.id).appendingPathComponent("d\(f.seq).m4a")
                if (try? d.write(to: out)) != nil { clip = out }
            } else if let aid = f.audio, let tk, let b, let t, let r, let u = URL(string: "\(b)/v1/talk/\(r)/audio/\(aid)") {
                var req = URLRequest(url: u, timeoutInterval: 20)
                req.setValue(t, forHTTPHeaderField: "X-Talk-Token")
                if let (data, resp) = try? await URLSession.shared.data(for: req), (resp as? HTTPURLResponse)?.statusCode == 200 {
                    let out = TalkStore.dir(tk.id).appendingPathComponent("r\(f.seq).m4a")
                    if (try? data.write(to: out)) != nil { clip = out }
                }
            }
            TalkEcho.shared.remember(text: l.original, now: TalkGroups.nowMs); TalkEcho.shared.remember(text: text, now: TalkGroups.nowMs)   // 要播出來的：回音比對用（TalkCore）
            TalkPlayer.shared.enqueue(clip: Self.playOriginal ? clip : nil,
                                      text: Self.speakTranslation && text != l.original ? text : nil, lang: reading, live: true)
            record(.init(mine: false, name: l.name, text: l.original, lang: l.lang, translated: text, audio: clip?.lastPathComponent, at: Date()))
        }
    }

    // MARK: 回播

    /// 回播一次對話：照順序播每句的原聲，對方的句子再唸翻譯。
    func replay(_ t: TalkStore.Talk, from: Int = 0) {
        TalkPlayer.shared.stopAll()
        let dir = TalkStore.dir(t.id)
        for l in t.lines.dropFirst(from) {
            TalkPlayer.shared.enqueue(clip: l.audio.map { dir.appendingPathComponent($0) },
                                      text: !l.mine && l.translated != l.text ? l.translated : nil, lang: myReading)
        }
    }

    func replayLine(_ t: TalkStore.Talk, _ l: TalkStore.TalkLine) {
        TalkPlayer.shared.stopAll()
        TalkPlayer.shared.enqueue(clip: l.audio.map { TalkStore.dir(t.id).appendingPathComponent($0) },
                                  text: !l.mine && l.translated != l.text ? l.translated : nil, lang: myReading)
    }
}

/// 對方說的話翻成自己的語言（iOS 18 以上 Apple 翻譯；以下只顯示原文）。依來源語言換翻譯 session。
struct TalkTranslateHost: View {
    @ObservedObject private var talk = RemoteTalk.shared

    var body: some View {
        if #available(iOS 18.0, *) {
            Worker(talk: talk)
        } else {
            Color.clear.onReceive(talk.$toTranslate) { q in
                guard !q.isEmpty else { return }
                DispatchQueue.main.async { for t in talk.takeTranslations() { talk.setTranslated(t.key, t.text) } }
            }
        }
    }

    @available(iOS 18.0, *)
    private struct Worker: View {
        @ObservedObject var talk: RemoteTalk
        @State private var config: TranslationSession.Configuration?
        @State private var waiting: [(key: String, text: String, lang: String)] = []
        @State private var currentSource = ""

        var body: some View {
            Color.clear
                .onReceive(talk.$toTranslate) { q in
                    guard !q.isEmpty else { return }
                    // @Published 在值寫入「之前」就通知：等這一輪跑完再拿，不然要等下一句才翻
                    DispatchQueue.main.async {
                        waiting += talk.takeTranslations()
                        if config == nil { pick() }
                    }
                }
                // 一個 session 一直用（同一個來源語言），有新句子就翻；換語言才換 session。
                // （以前每批翻完把 config 設回 nil 又馬上設同一個值，SwiftUI 看不出變化，第二句以後就不翻了）
                .translationTask(config) { session in
                    let src = currentSource
                    var idle = 0
                    while !Task.isCancelled {
                        let batch = waiting.filter { TranslateLangs.translationId(source: $0.lang) == src }
                        waiting.removeAll { TranslateLangs.translationId(source: $0.lang) == src }
                        for item in batch {
                            do {
                                talk.setTranslated(item.key, try await session.translate(item.text).targetText)
                            } catch {
                                NSLog("[RemoteTalk] translate failed: \(error)")
                                talk.translationFailed(item.key, item.text, error.localizedDescription)
                            }
                        }
                        if waiting.contains(where: { TranslateLangs.translationId(source: $0.lang) != src }) { pick(force: true); return }
                        idle = batch.isEmpty ? idle + 1 : 0
                        if !talk.connected && idle > 20 { config = nil; return }
                        try? await Task.sleep(nanoseconds: 250_000_000)
                    }
                }
        }

        private func pick(force: Bool = false) {
            guard force || config == nil, let first = waiting.first else { return }
            currentSource = TranslateLangs.translationId(source: first.lang)
            config = TranslationSession.Configuration(source: Locale.Language(identifier: currentSource),
                                                      target: Locale.Language(identifier: talk.myReading))
        }
    }
}

/// 遠距對話頁（獨立一頁，照 Android `ui/TalkScreen.kt`）：還沒通話 → 好友｜最近｜我的；通話中 → 通話畫面。
/// 入口：主頁右上電話鈕、翻譯頁「遠距對話」、邀請連結、時間軸（都設 `TalkPage.shared.presented = true`）。
struct TalkView: View {
    /// 放在「對話」分頁：沒有返回鍵、背景由 RootView 畫（重複的背景會蓋住上面的按鈕）
    var asTab = false
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var talk = RemoteTalk.shared

    var body: some View {
        // 好友清單的返回：分頁裡回到「今天」，推進來的頁面關掉
        let back: () -> Void = asTab ? { NotificationCenter.default.post(name: WidgetBridge.showHome, object: nil) } : { dismiss() }
        Group {
            if talk.connected && !talk.minimized {
                // 通話中返回（或從左邊滑）＝縮小：回到好友清單，通話繼續
                InCallView(back: { withAnimation { talk.minimized = true } })
                    .gesture(DragGesture(minimumDistance: 20).onEnded { g in
                        if g.startLocation.x < 30 && g.translation.width > 80 && abs(g.translation.height) < 80 {
                            withAnimation { talk.minimized = true }
                        }
                    })
            } else {
                TalkHome(back: asTab ? nil : back, radial: asTab)
            }
        }
        .background { if !asTab { AppBackdrop() } }
        .background(TalkTranslateHost())
        .onAppear { talk.startPresence() }
    }
}

/// 頭像：有頭貼就用頭貼，沒有就是名字第一個字（顏色依名字固定）。me = 自己的頭貼。
struct TalkAvatar: View {
    let name: String
    var size: CGFloat = 40
    var base: String? = nil
    var id: String? = nil
    var me = false
    @ObservedObject private var avatars = TalkAvatars.shared
    static func color(_ name: String) -> Color {
        let colors = [Brand.cyan, Brand.violet, Brand.pink, Brand.success, Brand.warning, Brand.blue]
        let h = name.unicodeScalars.reduce(0) { ($0 &* 31 &+ Int($1.value)) & 0xFFFF }
        return colors[h % colors.count]
    }
    var body: some View {
        let c = Self.color(name)
        if let img = me ? avatars.mine() : avatars.image(base: base, id: id) {
            Image(uiImage: img).resizable().scaledToFill()
                .frame(width: size, height: size).clipShape(Circle())
                .overlay(Circle().stroke(c.opacity(0.5), lineWidth: 1))
        } else {
            Text(name.first.map { String($0) } ?? "?")
                .font(.system(size: size * 0.42, weight: .semibold)).foregroundStyle(c)
                .frame(width: size, height: size)
                .background(Circle().fill(c.opacity(0.16)))
                .overlay(Circle().stroke(c.opacity(0.5), lineWidth: 1))
        }
    }
}

/// 圓形按鈕（撥打、掛斷、原聲）。
private struct RoundButton: View {
    let systemImage: String
    var fill: Color = Brand.success
    var size: CGFloat = 44
    var outline = false
    var rotate: Double = 0
    let label: String
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Image(systemName: systemImage).font(.system(size: size * 0.4, weight: .semibold))
                .rotationEffect(.degrees(rotate))
                .foregroundStyle(outline ? fill : Color.white)
                .frame(width: size, height: size)
                .background(Circle().fill(outline ? Color.clear : fill))
                .overlay(Circle().stroke(fill, lineWidth: outline ? 2 : 0))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

// MARK: - 還沒通話：好友｜最近｜我的

private struct TalkHome: View {
    let back: (() -> Void)?
    let radial: Bool
    @ObservedObject private var talk = RemoteTalk.shared
    @ObservedObject private var friends = TalkFriends.shared
    @ObservedObject private var store = TalkStore.shared
    @AppStorage("talk_tab") private var tab = 0
    enum Sheet: Identifiable {
        case editName, qr(String), add, invite, newGroup, record(TalkStore.Talk), card(TalkStore.Contact)
        var id: String {
            switch self {
            case .editName: "editName"; case .qr(let id): "qr" + id; case .add: "add"; case .invite: "invite"; case .newGroup: "group"
            case .record(let t): "r" + t.id; case .card(let k): "c" + k.key
            }
        }
    }
    @State private var sheet: Sheet?
    @AppStorage(RemoteTalk.nameKey) private var savedName = ""
    @ObservedObject private var groupStore = TalkGroups.shared
    @ObservedObject private var profiles = TalkProfile.shared
    @State private var removing: TalkStore.Contact?
    @State private var note: String?
    /// 「我的」（名字、頭貼、個人資料、語言、播放設定）：右上齒輪或好友頁最上面的自己打開，整頁、有返回
    @State private var showMe = false
    @State private var query = ""
    @State private var searching = false
    @State private var searchGroupsOpen = true
    @AppStorage("talk_groups_open") private var groupsOpen = false
    @AppStorage("talk_friends_open") private var friendsOpen = true

    var body: some View {
        if showMe || radial && tab == 3 {
            VStack(spacing: 0) {
                TopBar(title: "我的".tr, onBack: { showMe = false; if tab == 3 { tab = 0 } }) { EmptyView() }.pageColumn().padding(.top, 8)
                ScrollView { TalkMeTab().pageColumn().padding(.vertical, 8) }
            }
        } else {
            home
        }
    }

    private var home: some View {
        VStack(spacing: 0) {
            header
            if talk.connected {
                // 通話縮小中：點了回到通話
                Button { withAnimation { talk.minimized = false } } label: {
                    HStack(spacing: 8) {
                        Image(systemName: "phone.fill")
                        Text("通話中".tr + "：" + (talk.members.first { $0.id != talk.me }?.name ?? talk.calling ?? "")).lineLimit(1)
                        Spacer()
                        Text("回到通話".tr + " →").fontWeight(.semibold)
                    }
                    .font(.labelLarge).foregroundStyle(.white)
                    .padding(.horizontal, 14).padding(.vertical, 10)
                    .background(RoundedRectangle(cornerRadius: 12).fill(Brand.success))
                }
                .buttonStyle(.plain)
                .pageColumn().padding(.top, 8)
            }
            // 像通訊軟體：好友｜聊天（一對一＋群組，未讀數）｜通話（未接、記錄）
            let chatUnread = groupStore.totalUnread
            let missed = talk.calls.filter { !$0.live }.count
            if !radial { SegmentTabs(selection: Binding(get: { min(tab, 2) }, set: { tab = $0 }),
                        labels: ["好友".tr,
                                 "聊天".tr + (chatUnread > 0 ? " · " + (chatUnread > 99 ? "99+" : "\(chatUnread)") : ""),
                                 "通話".tr + (missed > 0 ? " · \(missed)" : "")]).pageColumn().padding(.vertical, 8) }
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    if let e = talk.error ?? note {
                        Text(e).font(.bodyMedium).foregroundStyle(Color.white)
                            .frame(maxWidth: .infinity, alignment: .leading).padding(12)
                            .background(RoundedRectangle(cornerRadius: 12).fill(talk.error != nil ? Brand.warning : Brand.cyan))
                            .onTapGesture { talk.error = nil; note = nil }
                    }
                    // 結束原因（對方拒接／已掛斷／未接聽）不另外顯示：通話記錄那列已經有（使用者 2026-12-08，Android 1.1.432）
                    switch min(tab, 2) {
                    case 1: ChatsTab()
                    case 2: recent
                    default: friendsTab
                    }
                }
                .pageColumn()
                .padding(.vertical, 8)
            }
            if tab == 1 {
                GradientButton(text: "＋ " + "建立群組".tr) { sheet = .newGroup }
                    .pageColumn().padding(.top, 10).padding(.bottom, radial ? 82 : 10)
            }
        }
        // 邀請連結：等頁面出現好、或先關掉別的視窗，再開「用邀請連結」（同時開會被吃掉）
        .onAppear { if let p = talk.pendingInvite, !p.isEmpty { showInvite() } }
        .onChange(of: talk.pendingInvite) { p in if p != nil { showInvite() } }
        // 一個 view 只掛一個 sheet（掛好幾個會有的打不開）
        .sheet(item: $sheet) { sh in
            switch sh {
            case .editName: TalkNameEditor()
            case .qr(let id): FriendQRSheet(id: id)
            case .add: AddFriendSheet { note = $0 }
            case .invite: InviteSheet()
            case .newGroup: PickFriendsSheet()
            case .record(let t): TalkRecordView(talk: t)
            case .card(let k): FriendCardSheet(base: k.base, id: k.id, fallbackName: k.name, contact: k)
            }
        }
        .confirmationDialog("移除好友".tr, isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }),
                            titleVisibility: .visible) {
            Button("移除好友".tr, role: .destructive) { if let k = removing { Task { await friends.remove(k) } }; removing = nil }
            Button("取消".tr, role: .cancel) { removing = nil }
        } message: { Text("移除後雙方都不能再互相撥打（要再加好友）；以前的對話記錄會留著。".tr) }
    }

    private func showInvite() {
        let wait = sheet == nil ? 0.4 : 0.7
        sheet = nil
        DispatchQueue.main.asyncAfter(deadline: .now() + wait) { sheet = .invite }
    }

    private var header: some View {
        HStack(spacing: 12) {
            if let back { IconCircle(systemImage: "chevron.left", label: "返回".tr, action: back) }
            VStack(alignment: .leading, spacing: 0) {
                Text("遠距對話".tr).font(.titleMedium).foregroundStyle(Brand.text)
                Text("各說各的語言，即時翻譯".tr).font(.labelMedium).foregroundStyle(Brand.textMuted)
            }
            Spacer()
            if let uid = friends.myUid, !uid.isEmpty {
                Button { sheet = .qr(uid) } label: { FriendQRThumbnail(id: uid) }.buttonStyle(.plain)
            }
            if !radial { IconCircle(systemImage: "gearshape.fill", label: "我的".tr) { showMe = true } }
        }
        .pageColumn()
        .padding(.top, 8)
    }

    // MARK: 好友

    @ViewBuilder private var friendsTab: some View {
        HStack(spacing: 8) {
            let name = savedName.isEmpty ? RemoteTalk.myName : savedName
            TalkAvatar(name: name, size: 38, me: true)
            if searching {
                TextField("搜尋好友、群組、ID".tr, text: $query)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                    .onChange(of: query) { _ in searchGroupsOpen = true }
            } else {
                Button { sheet = .editName } label: {
                    HStack(spacing: 5) {
                        Text(name).font(.titleSmall).foregroundStyle(Brand.text).lineLimit(1)
                        Image(systemName: "pencil").foregroundStyle(Brand.textMuted)
                    }
                }.buttonStyle(.plain).accessibilityLabel("編輯名稱".tr + "，" + name)
                Spacer(minLength: 0)
            }
            IconCircle(systemImage: searching ? "xmark" : "magnifyingglass", label: searching ? "關閉".tr : "搜尋好友、群組、ID".tr) {
                searching.toggle()
                if !searching { query = "" }
            }
            IconCircle(systemImage: "person.badge.plus", label: "加好友".tr) { sheet = .add }
        }
        ForEach(friends.requests) { r in
            GlassCard {
                HStack(spacing: 10) {
                    TalkAvatar(name: r.name, base: r.base, id: r.id)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("{0} 想加你為好友".trf(r.name)).font(.titleSmall).foregroundStyle(Brand.text)
                        Text(r.uid + " · " + TranslateLangs.name(r.lang)).font(.labelMedium).foregroundStyle(Brand.textMuted)
                    }
                }
                HStack(spacing: 8) {
                    GradientButton(text: "接受".tr) { answer(r, true) }
                    GhostButton(text: "拒絕".tr, tint: Brand.warning) { answer(r, false) }
                }
                .padding(.top, 8)
            }
        }
        let q = query.trimmingCharacters(in: .whitespaces).lowercased()
        let shown = q.isEmpty ? store.contacts : store.contacts.filter { k in
            [k.name, profiles.display(k), k.uid ?? ""].contains { $0.lowercased().contains(q) || $0.replacingOccurrences(of: "-", with: "").lowercased().contains(q.replacingOccurrences(of: "-", with: "")) }
        }
        let shownGroups = groupStore.realGroups.filter { q.isEmpty || $0.name.lowercased().contains(q) }
        let online = shown.filter { talk.isOnline($0) }
        let others = shown.filter { !talk.isOnline($0) }
        // 群組（點了打開聊天室）
        if !shownGroups.isEmpty {
            foldLabel("群組 · {0}".trf(shownGroups.count), open: q.isEmpty ? $groupsOpen : $searchGroupsOpen)
            if (q.isEmpty ? groupsOpen : searchGroupsOpen) {
                VStack(spacing: 0) {
                    ForEach(shownGroups, id: \.key) { g in
                        Button { GroupPage.shared.openKey = g.key } label: {
                            HStack(spacing: 12) {
                                GroupBadge(group: g, size: 46)
                                Text(g.name + " (\(g.members.count))").font(.titleSmall).foregroundStyle(Brand.text).lineLimit(1)
                                Spacer()
                            }
                            .padding(.vertical, 4).contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        if !shown.isEmpty { foldLabel("好友 · {0}".trf(shown.count), open: $friendsOpen) }
        if store.contacts.isEmpty {
            GlassCard {
                Text("還沒有好友".tr).font(.titleSmall).foregroundStyle(Brand.text)
                Text("把你的 ID 給對方，或輸入對方的 ID 加好友。對方接受後，就能像打電話一樣直接撥打，各說各的語言。".tr)
                    .font(.bodySmall).foregroundStyle(Brand.textMuted).padding(.top, 4)
            }
        }
        if friendsOpen && !online.isEmpty {
            PlainLabel(text: "上線中 · {0}".trf(online.count))
            friendList(online)
        }
        if friendsOpen && !others.isEmpty {
            if !online.isEmpty { PlainLabel(text: "其他好友 · {0}".trf(others.count)) }
            friendList(others)
        }
        Button { sheet = .invite } label: {
            Text("用邀請連結開一場對話 →".tr).font(.labelLarge).foregroundStyle(Brand.cyan).frame(minHeight: 44)
        }
        .buttonStyle(.plain)
    }

    /// 可收合的小標題（群組 · n、好友 · n）。
    private func foldLabel(_ text: String, open: Binding<Bool>) -> some View {
        Button { withAnimation(.easeOut(duration: 0.15)) { open.wrappedValue.toggle() } } label: {
            HStack {
                PlainLabel(text: text)
                Spacer()
                Image(systemName: open.wrappedValue ? "chevron.down" : "chevron.right").font(.system(size: 12, weight: .semibold)).foregroundStyle(Brand.textFaint)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func friendList(_ list: [TalkStore.Contact]) -> some View {
        VStack(spacing: 0) {
            ForEach(Array(list.enumerated()), id: \.element.key) { i, k in
                let pending = friends.isPending(k)
                HStack(spacing: 12) {
                    ZStack(alignment: .bottomTrailing) {
                        TalkAvatar(name: k.name, base: k.base, id: k.id)
                        if talk.isOnline(k) {
                            Circle().fill(Brand.success).frame(width: 11, height: 11).overlay(Circle().stroke(Brand.surface, lineWidth: 2))
                        }
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        Text(profiles.display(k).isEmpty ? "?" : profiles.display(k)).font(.titleSmall).foregroundStyle(Brand.text)
                        Text(pending ? "等待對方接受".tr : [k.uid, TranslateLangs.name(k.lang)].compactMap { $0 }.joined(separator: " · "))
                            .font(.labelMedium).foregroundStyle(pending ? Brand.warning : Brand.textMuted)
                    }
                    Spacer()
                    // 一對一聊天（打字、貼圖、位置），有未讀顯示紅點
                    RoundButton(systemImage: "bubble.left.fill", fill: pending ? Brand.textFaint : Brand.cyan, size: 40, label: "聊天".tr) {
                        if pending { note = "{0} 還沒接受好友邀請".trf(k.name) } else { Task { await groupStore.openDM(k) } }
                    }
                    .overlay(alignment: .topTrailing) {
                        if let d = groupStore.dm(with: k), groupStore.unread(d.key) > 0 {
                            Circle().fill(Brand.error).frame(width: 10, height: 10)
                        }
                    }
                    RoundButton(systemImage: "phone.fill", fill: pending ? Brand.textFaint : Brand.success, size: 40, label: "撥打".tr) {
                        if pending { note = "{0} 還沒接受好友邀請".trf(k.name) } else { talk.call(k) }
                    }
                    .disabled(talk.busy)
                }
                .padding(.horizontal, 14).padding(.vertical, 10)
                .contentShape(Rectangle())
                .onTapGesture { sheet = .card(k) }
                if i < list.count - 1 { Rectangle().fill(Brand.outline).frame(height: 1).padding(.leading, 66) }
            }
        }
        .background(RoundedRectangle(cornerRadius: Brand.cardRadius, style: .continuous).fill(Brand.surface))
        .overlay(RoundedRectangle(cornerRadius: Brand.cardRadius, style: .continuous).stroke(Brand.outline, lineWidth: 1))
    }

    /// 撥出去沒接通：紅字「未接通／對方拒接」，右邊回撥。
    private func failedRow(_ t: TalkStore.Talk) -> some View {
        let name = t.partners.first ?? "?"
        let k = store.contacts.first { $0.name == name }
        return HStack(spacing: 12) {
            TalkAvatar(name: name, base: k?.base, id: k?.id)
            VStack(alignment: .leading, spacing: 2) {
                Text(k.map { profiles.display($0) } ?? name).font(.titleSmall).foregroundStyle(Brand.text).lineLimit(1)
                Text(Fmt.stamp(t.startedAt, "HH:mm") + " · " + (t.outcome == "declined" ? "對方拒接".tr : "未接通".tr))
                    .font(.labelMedium).foregroundStyle(Brand.warning)
            }
            Spacer()
            if let k { RoundButton(systemImage: "phone.fill", size: 40, label: "回撥".tr) { talk.call(k) }.disabled(talk.busy) }
        }
        .padding(.horizontal, 14).padding(.vertical, 10)
        .contextMenu { Button(role: .destructive) { store.delete(t.id) } label: { Label("刪除".tr, systemImage: "trash") } }
    }

    private func answer(_ r: TalkFriends.Request, _ accept: Bool) {
        Task {
            do { try await friends.answer(r, accept: accept) } catch { talk.error = error.localizedDescription }
        }
    }

    // MARK: 最近

    @ViewBuilder private var recent: some View {
        let missed = talk.calls.filter { !$0.live }
        ForEach(missed) { c in
            HStack(spacing: 12) {
                TalkAvatar(name: c.name, base: c.base, id: c.from)
                VStack(alignment: .leading, spacing: 2) {
                    Text("未接 · ".tr + profiles.display(base: c.base, id: c.from, name: c.name)).font(.titleSmall).foregroundStyle(Brand.warning)
                    Text(Fmt.stamp(c.at, "M/d HH:mm")).font(.labelMedium).foregroundStyle(Brand.textMuted)
                }
                Spacer()
                if let k = store.contacts.first(where: { $0.id == c.from && $0.base == c.base }) {
                    RoundButton(systemImage: "phone.fill", size: 40, label: "回撥".tr) { talk.dismiss(c); talk.call(k) }
                }
                Button { talk.dismiss(c) } label: { Image(systemName: "xmark").foregroundStyle(Brand.textFaint) }
                    .buttonStyle(.plain).accessibilityLabel("移除".tr)
            }
            .padding(12)
            .background(RoundedRectangle(cornerRadius: 14).fill(Brand.surface))
        }
        if store.talks.isEmpty && missed.isEmpty {
            GlassCard {
                Text("還沒有通話記錄。每次通話的文字和雙方的原聲都存在這支手機，可以回播。".tr)
                    .font(.bodySmall).foregroundStyle(Brand.textMuted)
            }
        }
        let days = Dictionary(grouping: store.talks) { Calendar.current.startOfDay(for: $0.startedAt) }.sorted { $0.key > $1.key }
        ForEach(days, id: \.key) { day, list in
            PlainLabel(text: Fmt.stamp(day, "M 月 d 日 EEEE".tr))
            VStack(spacing: 0) {
                ForEach(Array(list.enumerated()), id: \.element.id) { i, t in
                    if t.outcome != nil && t.lines.isEmpty { failedRow(t) } else {
                    Button { sheet = .record(t) } label: {
                        HStack(spacing: 12) {
                            let k = store.contacts.first { $0.name == t.partners.first }   // 依名字對到好友（有頭貼就顯示）
                            TalkAvatar(name: t.partners.first ?? "?", base: k?.base, id: k?.id)
                            VStack(alignment: .leading, spacing: 2) {
                                HStack {
                                    Text(t.partners.isEmpty ? "遠距對話".tr : t.partners.map { n in
                                        store.contacts.first { $0.name == n }.map { profiles.display($0) } ?? n }.joined(separator: "、"))
                                        .font(.titleSmall).foregroundStyle(Brand.text).lineLimit(1)
                                    Spacer()
                                    Text(Fmt.stamp(t.startedAt, "HH:mm")).font(.labelMedium).foregroundStyle(Brand.textMuted)
                                }
                                Text("{0} 句".trf(t.lines.count) + " · " + "{0} 分鐘".trf(max(1, Int(t.endedAt.timeIntervalSince(t.startedAt) / 60))))
                                    .font(.labelMedium).foregroundStyle(Brand.textFaint)
                                if let last = t.lines.last(where: { !$0.mine }) {
                                    Text(last.translated ?? last.text).font(.bodySmall).foregroundStyle(Brand.textMuted).lineLimit(1)
                                }
                            }
                        }
                        .padding(.horizontal, 14).padding(.vertical, 10)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .contextMenu { Button(role: .destructive) { store.delete(t.id) } label: { Label("刪除".tr, systemImage: "trash") } }
                    }
                    if i < list.count - 1 { Rectangle().fill(Brand.outline).frame(height: 1).padding(.leading, 66) }
                }
            }
            .background(RoundedRectangle(cornerRadius: Brand.cardRadius, style: .continuous).fill(Brand.surface))
            .overlay(RoundedRectangle(cornerRadius: Brand.cardRadius, style: .continuous).stroke(Brand.outline, lineWidth: 1))
        }
    }
}

/// 我的：大字 ID、名字、說的語言、通話時的開關。
private struct TalkMeTab: View {
    @State private var qrID: String?
    @ObservedObject private var avatars = TalkAvatars.shared
    @State private var photo: PhotosPickerItem?
    @State private var pickingLang = false
    @State private var avatarNote: String?
    @ObservedObject private var friends = TalkFriends.shared
    @ObservedObject private var talk = RemoteTalk.shared
    @AppStorage(RemoteTalk.readAloudKey) private var speak = true
    @AppStorage(RemoteTalk.playOriginalKey) private var playOriginal = true
    @State private var name = RemoteTalk.myName
    @State private var busy = false
    @State private var copied = false

    // 編排跟 Android「遠距對話 · 設定」一樣（使用者 2026-12-08）：我的卡 → 名字與語言 → 個人資料 → 通知 → 通話時
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            // 1. 我的卡（強調色底）：頭貼、名字、語言、我的 ID
            GlassCard(highlight: true) {
                HStack(spacing: 14) {
                    Menu {
                        PhotosPicker(selection: $photo, matching: .images) { Label("選照片".tr, systemImage: "photo") }
                        if avatars.hasMine {
                            Button(role: .destructive) { Task { avatarNote = await avatars.setMine(nil) ?? "已移除頭貼".tr } } label: {
                                Label("移除頭貼".tr, systemImage: "trash")
                            }
                        }
                    } label: {
                        TalkAvatar(name: name, size: 64, me: true)
                            .overlay(alignment: .bottomTrailing) {
                                Image(systemName: "pencil").font(.system(size: 11, weight: .bold)).foregroundStyle(.white)
                                    .frame(width: 22, height: 22).background(Circle().fill(Brand.cyan))
                            }
                    }
                    .accessibilityLabel("頭貼".tr)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(name.isEmpty ? "你的名字（對方會看到）".tr : name).font(.titleLarge).foregroundStyle(Brand.text).lineLimit(1)
                        Text("說 {0}".trf(TranslateLangs.name(talk.mySource))).font(.bodySmall).foregroundStyle(Brand.textMuted)
                        if let n = avatarNote { Text(n).font(.labelMedium).foregroundStyle(Brand.cyan) }
                    }
                    Spacer(minLength: 0)
                }
                if let uid = friends.myUid, !uid.isEmpty {
                    Text("我的 ID".tr).font(.labelMedium).foregroundStyle(Brand.textMuted).padding(.top, 14)
                    HStack {
                        Text(uid).font(.system(size: 26, weight: .bold, design: .monospaced)).foregroundStyle(Brand.text)
                            .lineLimit(1).minimumScaleFactor(0.6).textSelection(.enabled)
                        Spacer()
                        Button { qrID = uid } label: {
                            if let image = FriendQR.image(uid) {
                                Image(uiImage: image).interpolation(.none).resizable().frame(width: 48, height: 48)
                                    .padding(4).background(RoundedRectangle(cornerRadius: 6).fill(.white))
                            }
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("QR")
                    }
                    .sheet(isPresented: Binding(get: { qrID != nil }, set: { if !$0 { qrID = nil } })) {
                        if let qrID { FriendQRSheet(id: qrID) }
                    }
                    HStack(spacing: 10) {
                        ShareLink(item: "我在大D的遠距對話 ID：{0}（在大D →「對話」→「加好友」輸入）".trf(uid)) {
                            Label("分享".tr, systemImage: "square.and.arrow.up").font(.labelLarge)
                                .frame(maxWidth: .infinity, minHeight: 40)
                                .background(Capsule().stroke(Brand.cyan, lineWidth: 1))
                        }
                        .tint(Brand.cyan)
                        Button { UIPasteboard.general.string = uid; copied = true } label: {
                            Label(copied ? "已複製".tr : "複製".tr, systemImage: "doc.on.doc").font(.labelLarge)
                                .frame(maxWidth: .infinity, minHeight: 40)
                                .background(Capsule().stroke(Brand.cyan, lineWidth: 1))
                        }
                        .tint(Brand.cyan)
                    }
                    .padding(.top, 10)
                    Text("朋友輸入這個 ID 就能加你；你接受後才能互相撥打。".tr).font(.bodySmall).foregroundStyle(Brand.textMuted).padding(.top, 8)
                } else {
                    GradientButton(text: busy ? "連線中…".tr : "取得我的 ID".tr, enabled: !busy) {
                        busy = true
                        Task {
                            do { try await friends.register() } catch { talk.error = error.localizedDescription }
                            busy = false
                        }
                    }
                    .padding(.top, 14)
                }
            }
            // 2. 名字與語言
            GlassCard {
                TextField("你的名字（對方會看到）".tr, text: $name).textFieldStyle(.roundedBorder)
                    .submitLabel(.done)
                    .onChange(of: name) { RemoteTalk.myName = $0 }
                Button { pickingLang = true } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("我說的語言".tr).font(.labelMedium).foregroundStyle(Brand.textMuted)
                            Text(TranslateLangs.name(talk.mySource)).font(.titleSmall).foregroundStyle(Brand.text)
                        }
                        Spacer()
                        Text("更改 ▾".tr).font(.labelLarge).foregroundStyle(Brand.cyan)
                    }
                    .padding(12)
                    .background(RoundedRectangle(cornerRadius: 12).fill(Brand.surfaceHigh))
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .padding(.top, 10)
                Text("對方說的話也會翻成這個語言；通話中點上方的語言也可以換。".tr)
                    .font(.bodySmall).foregroundStyle(Brand.textMuted).padding(.top, 6)
            }
            .sheet(isPresented: $pickingLang) {
                LangSheet(side: .source, current: talk.mySource) { talk.changeLanguage($0) }
            }
            // 3. 個人資料
            MyProfileCard()
            // 4. 通知：鈴聲、通知音、自動接收照片、不顯示上線狀態（iOS 另有：開啟聊天通知權限、試聽）
            GlassCard {
                TalkSoundSettings(card: false)
                Button { ChatNotifications.shared.request() } label: {
                    Label("聊天通知".tr, systemImage: "bell").font(.bodyMedium)
                }
                .padding(.top, 8)
                Divider().padding(.vertical, 8)
                PhotoAutoReceiveSetting()
                Divider().padding(.vertical, 8)
                HidePresenceSetting()
            }
            // 5. 通話時
            GlassCard {
                Text("通話時".tr).font(.titleSmall).foregroundStyle(Brand.text)
                Toggle(isOn: $playOriginal) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("先播對方的原聲".tr).font(.bodyMedium).foregroundStyle(Brand.text)
                        Text("聽得到語氣，再聽翻譯".tr).font(.bodySmall).foregroundStyle(Brand.textMuted)
                    }
                }
                .tint(Brand.cyan)
                Toggle(isOn: $speak) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("唸出翻譯".tr).font(.bodyMedium).foregroundStyle(Brand.text)
                        Text("關掉就只看字幕".tr).font(.bodySmall).foregroundStyle(Brand.textMuted)
                    }
                }
                .tint(Brand.cyan)
            }
            Text("文字和原聲經過你的大D的主機轉送，主機不存對話內容；對話記錄只存在你的手機。建議戴有麥克風的耳機。".tr)
                .font(.bodySmall).foregroundStyle(Brand.textFaint)
        }
        .onChange(of: photo) { item in
                guard let item else { return }
                Task {
                    defer { photo = nil }
                    guard let d = try? await item.loadTransferable(type: Data.self), let img = UIImage(data: d),
                          let jpg = TalkAvatars.square(img) else { avatarNote = "讀不到照片".tr; return }
                    avatarNote = await avatars.setMine(jpg) ?? "頭貼已更新".tr
                }
            }
    }
}

/// 加好友：輸入對方 ID（英文全大寫鍵盤）。
private struct TalkNameEditor: View {
    @Environment(\.dismiss) private var dismiss
    @FocusState private var focused: Bool
    @State private var name = RemoteTalk.myName

    var body: some View {
        NavigationStack {
            Form {
                TextField("名稱".tr, text: $name)
                    .textContentType(.nickname)
                    .submitLabel(.done)
                    .focused($focused)
                    .onSubmit(save)
            }
            .navigationTitle("編輯名稱".tr)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消".tr) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("儲存".tr, action: save) }
            }
        }
        .task { focused = true }
        .presentationDetents([.medium])
    }

    private func save() {
        let cleaned = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleaned.isEmpty else { return }
        RemoteTalk.myName = String(cleaned.prefix(60))
        focused = false
        dismiss()
    }
}

private struct AddFriendSheet: View {
    @State private var scanning = false
    let done: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var uid = ""
    @State private var busy = false
    @State private var error: String?
    /// 邀請 QR 碼的連結（一次性，只放記憶體）
    @State private var inviteLink: String?
    /// 掃到別台大D的主機的邀請 → 先問要不要換主機
    @State private var switchTo: InviteLink.Invite?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("K7MX-29QP", text: $uid)
                        .font(.system(size: 24, weight: .semibold, design: .monospaced))
                        .keyboardType(.asciiCapable)
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                        .onChange(of: uid) { v in let f = TalkFriends.format(v); if f != v { uid = f } }
                } footer: { Text("輸入對方的 ID（對方在遠距對話頁最上面看得到）。".tr) }
                Button { scanning = true } label: { Label("掃描 QR 碼".tr, systemImage: "qrcode.viewfinder") }
                Section {
                    Button {
                        busy = true; error = nil
                        Task {
                            do {
                                inviteLink = try await TalkFriends.shared.invite()
                            } catch { self.error = error.localizedDescription }
                            busy = false
                        }
                    } label: { Label("邀請新朋友加入大D".tr, systemImage: "person.badge.plus") }
                    .disabled(busy)
                } footer: { Text("朋友還沒用大D？請他用手機相機掃邀請 QR 碼，或把連結傳給他：照步驟裝好 App 就能用，你們也會自動成為好友。".tr) }
                if let error { Text(error).foregroundStyle(.orange) }
            }
            .sheet(isPresented: $scanning) {
                NavigationStack {
                    Group {
                        #if targetEnvironment(simulator)
                        Text("相機無法使用".tr)
                        #else
                        QRScanner { raw in
                            scanning = false
                            let value = raw.trimmingCharacters(in: .whitespacesAndNewlines)
                            if value.range(of: "^[A-Za-z0-9]{4}-?[A-Za-z0-9]{4}$", options: .regularExpression) != nil {
                                uid = TalkFriends.format(value)
                                error = nil
                            } else if let invite = InviteScan.parse(value) {
                                // 朋友的「邀請 QR 碼」或主機配對 QR：走配對（配對後自動跟邀請人成為好友）
                                if !LocalAI.configured {
                                    pair(invite)
                                } else if LocalAI.url.caseInsensitiveCompare(LocalAI.normalize(invite.base)) == .orderedSame {
                                    error = "你已經連上這台大D的主機了。邀請 QR 碼是給還沒用大D的朋友；請朋友打開「我的 QR 碼」讓你掃。".tr
                                } else {
                                    switchTo = invite
                                }
                            } else {
                                error = "這個 QR 碼沒有大D好友 ID".tr
                            }
                        }
                        #endif
                    }
                    .navigationTitle("掃描 QR 碼".tr)
                    .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消".tr) { scanning = false } } }
                }
            }
            .sheet(isPresented: Binding(get: { inviteLink != nil }, set: { if !$0 { inviteLink = nil } })) {
                if let inviteLink { InviteQRSheet(link: inviteLink) }
            }
            .alert("換到另一台大D的主機？".tr, isPresented: Binding(get: { switchTo != nil }, set: { if !$0 { switchTo = nil } })) {
                Button("換過去".tr) { if let invite = switchTo { pair(invite) }; switchTo = nil }
                Button("取消".tr, role: .cancel) { switchTo = nil }
            } message: { Text("這個邀請來自另一台大D的主機。換過去之後，原本主機上的好友和對話要換回原本的主機才看得到。".tr) }
            .navigationTitle("加好友".tr).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消".tr) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(busy ? "連線中…".tr : "加好友".tr) {
                        busy = true; error = nil
                        Task {
                            do { done(try await TalkFriends.shared.add(uid)); dismiss() } catch { self.error = error.localizedDescription }
                            busy = false
                        }
                    }
                    .disabled(busy || uid.filter { $0 != "-" }.count != 8)
                }
            }
        }
        .presentationDetents([.medium])
    }

    /// 用邀請／配對連結配對大D的主機（跟設定頁掃配對 QR 同一個流程）。
    private func pair(_ invite: InviteLink.Invite) {
        guard let link = URL(string: InviteScan.pairLink(invite)) else { return }
        busy = true; error = nil
        Task {
            do {
                try await LocalAI.pair(link: link)
                done("已和大D的主機配對".tr)
                dismiss()
            } catch { self.error = error.localizedDescription }
            busy = false
        }
    }
}

/// 用邀請連結：開新對話、或貼上對方的連結加入（對方還沒有 ID 時）。
private struct InviteSheet: View {
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var talk = RemoteTalk.shared
    @State private var invite = ""

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Text("對方還沒有 ID？".tr).font(.titleSmall).foregroundStyle(Brand.text)
                    Text("開一場對話，把連結傳給對方（LINE、簡訊…）；對方裝了大D，點連結就會加入。對話過一次，之後就能用 ID 加好友。".tr)
                        .font(.bodySmall).foregroundStyle(Brand.textMuted)
                    GradientButton(text: talk.busy ? "連線中…".tr : "開新對話，傳邀請連結".tr, enabled: !talk.busy) { talk.create(); dismiss() }
                    Text("或貼上對方傳來的邀請連結".tr).font(.bodySmall).foregroundStyle(Brand.textMuted).padding(.top, 8)
                    TextField("dylan://talk?…", text: $invite, axis: .vertical).textFieldStyle(.roundedBorder)
                        .autocorrectionDisabled().textInputAutocapitalization(.never)
                    HStack(spacing: 8) {
                        GhostButton(text: "貼上".tr, systemImage: "doc.on.clipboard", tint: Brand.cyan) { invite = UIPasteboard.general.string ?? invite }
                        GradientButton(text: "加入對話".tr, enabled: !talk.busy && !invite.isEmpty) { talk.join(invite); dismiss() }
                    }
                }
                .padding(20)
            }
            .navigationTitle("用邀請連結".tr).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消".tr) { talk.pendingInvite = nil; dismiss() } } }
        }
        .onAppear { if let p = talk.pendingInvite { invite = p; talk.pendingInvite = nil } }   // 用過就清掉，回到頁面不會再跳出來
    }
}

// MARK: - 通話中

private struct InCallView: View {
    let back: (() -> Void)?
    /// 通話中的面板：換語言、對方名片（同一個 view 掛兩個 sheet 會打不開，合成一個）
    enum Panel: String, Identifiable { case lang, card; var id: String { rawValue } }
    @State private var panel: Panel?
    @State private var typed = ""
    @State private var showStickers = false
    @ObservedObject private var profiles = TalkProfile.shared
    @ObservedObject private var talk = RemoteTalk.shared
    @ObservedObject private var captions = LiveCaptions.shared
    @AppStorage(RemoteTalk.playOriginalKey) private var playOriginal = true

    private var other: RemoteTalk.Member? { talk.members.first { $0.id != talk.me } }

    private var statusLine: String {
        if talk.liveMode {
            return talk.liveOn ? (talk.otherTalking && !captions.running ? "對方發話中…".tr : "即時對話中：直接說，停頓就送出".tr)
                : talk.otherTalking ? "對方發話中…".tr : "點下面的按鈕開始即時對話".tr
        }
        return captions.running ? "發話中…放開結束".tr : talk.otherTalking ? "對方發話中…".tr : "按住按鈕發話".tr
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                if let back { IconCircle(systemImage: "chevron.left", label: "返回".tr, action: back) }
                // 點對方頭像：好友名片（通話中沒有撥打／移除）
                Button { if other?.contact != nil { panel = .card } } label: {
                    TalkAvatar(name: other?.name ?? talk.calling ?? "?", size: 44, base: talk.canon, id: other?.contact)
                }
                .buttonStyle(.plain)
                // 比照 Fold5（Android TalkScreen）：名字一行截尾；狀態「mm:ss · 對方語言 · 直連」不限行、放不下就換行（時間不會被切）；
                // 右邊「我說」框不限寬（使用者 2026-12-08）
                VStack(alignment: .leading, spacing: 1) {
                    Text(other.map { profiles.display(base: talk.canon, id: $0.contact, name: $0.name) } ?? talk.calling ?? "等對方加入…".tr)
                        .font(.titleMedium).foregroundStyle(Brand.text).lineLimit(1).truncationMode(.tail)
                    if let o = other, let t = talk.joinedAt {
                        TimelineView(.periodic(from: t, by: 1)) { ctx in
                            let sec = max(0, Int(ctx.date.timeIntervalSince(t)))
                            Text(String(format: "%02d:%02d", sec / 60, sec % 60) + " · " + TranslateLangs.name(o.lang) + " · " + (talk.direct ? "直連".tr : "經主機".tr))
                                .monospacedDigit().fixedSize(horizontal: false, vertical: true)
                        }
                        .font(.labelMedium).foregroundStyle(Brand.success)
                    } else {
                        Text(talk.calling != nil ? "呼叫中…".tr : "等對方加入…".tr)
                            .font(.labelMedium).foregroundStyle(Brand.warning).fixedSize(horizontal: false, vertical: true)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                // 我說的語言：點了換（通話中也可以）
                Button { panel = .lang } label: {
                    VStack(alignment: .trailing, spacing: 0) {
                        Text("我說".tr).font(.labelSmall).foregroundStyle(Brand.textFaint)
                        Text(TranslateLangs.name(talk.mySource) + " ▾").font(.labelLarge).foregroundStyle(Brand.cyan)
                    }
                    .padding(.horizontal, 10).padding(.vertical, 6)
                    .background(RoundedRectangle(cornerRadius: 12).fill(Brand.surfaceHigh))
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(Brand.outline, lineWidth: 1))
                    .fixedSize()
                }
                .buttonStyle(.plain)
            }
            .pageColumn().padding(.top, 8)

            ScrollViewReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: 10) {
                        if let link = talk.link {
                            GlassCard {
                                Text("把邀請連結傳給對方（LINE、簡訊…）。對方要先裝大D，點連結就會加入。".tr)
                                    .font(.bodySmall).foregroundStyle(Brand.textMuted)
                                Text("從外面連線是一般 http，請只在需要時開房，用完離開。".tr).font(.bodySmall).foregroundStyle(Brand.textFaint)
                                HStack(spacing: 8) {
                                    ShareLink(item: "大D 遠距對話邀請：".tr + link) { Label("傳送邀請".tr, systemImage: "square.and.arrow.up") }.tint(Brand.cyan)
                                    Spacer()
                                    GhostButton(text: "複製".tr, systemImage: "doc.on.doc", tint: Brand.cyan) { UIPasteboard.general.string = link }
                                }
                                .padding(.top, 6)
                            }
                        }
                        if let e = talk.error {
                            Text(e).font(.bodySmall).foregroundStyle(Brand.warning)
                        }
                        ForEach(talk.lines) { l in bubble(l).id(l.id) }
                        if talk.lines.isEmpty {
                            Text(talk.members.count < 2 ? "對方接聽後就可以開始對講。".tr : "對講模式：按住下面的按鈕發話，放開換對方；對方的話會翻成你的語言。".tr)
                                .font(.bodyMedium).foregroundStyle(Brand.textFaint).frame(maxWidth: .infinity).padding(.top, 30)
                        }
                    }
                    .pageColumn().padding(.vertical, 12)
                }
                .onChange(of: talk.lines) { ls in if let l = ls.last { withAnimation { proxy.scrollTo(l.id, anchor: .bottom) } } }
            }

            VStack(spacing: 6) {
                // 打字、貼圖（也可以不用說話）
                if showStickers {
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 8), spacing: 6) {
                        ForEach(TalkGroups.stickers, id: \.self) { e in
                            Button { talk.sendTyped(e); showStickers = false } label: { Text(e).font(.system(size: 28)) }.buttonStyle(.plain)
                        }
                    }
                    .pageColumn()
                }
                HStack(spacing: 8) {
                    Button { showStickers.toggle() } label: {
                        Image(systemName: "face.smiling").font(.system(size: 22)).foregroundStyle(showStickers ? Brand.cyan : Brand.textMuted)
                    }
                    .buttonStyle(.plain).accessibilityLabel("貼圖".tr)
                    TextField("打字…".tr, text: $typed, axis: .vertical).lineLimit(1...3).textFieldStyle(.roundedBorder)
                        .onSubmit { talk.sendTyped(typed); typed = "" }
                    Button { talk.sendTyped(typed); typed = "" } label: {
                        Image(systemName: "arrow.up.circle.fill").font(.system(size: 28))
                            .foregroundStyle(typed.trimmingCharacters(in: .whitespaces).isEmpty ? Brand.textFaint : Brand.cyan)
                    }
                    .buttonStyle(.plain).disabled(typed.trimmingCharacters(in: .whitespaces).isEmpty).accessibilityLabel("送出".tr)
                }
                .pageColumn()
                if talk.held {
                    Button { talk.resumeFromHold() } label: {
                        Text("通話保留中（一般電話）".tr + "・" + "點這裡繼續".tr).font(.labelLarge).foregroundStyle(.white)
                            .frame(maxWidth: .infinity).padding(.vertical, 10)
                            .background(RoundedRectangle(cornerRadius: 12).fill(Brand.warning))
                    }
                    .buttonStyle(.plain).pageColumn()
                }
                // 對講｜即時（測試版）
                Picker("", selection: Binding(get: { talk.liveMode }, set: { talk.setLiveMode($0) })) {
                    Text("對講".tr).tag(false)
                    Text("即時（測試版）".tr).tag(true)
                }
                .pickerStyle(.segmented).pageColumn()
                Text(talk.liveNote ?? captions.error ?? captions.status ?? statusLine)
                    .font(.labelMedium).foregroundStyle(talk.liveNote != nil ? Brand.warning : captions.running ? Brand.success : Brand.textMuted).lineLimit(2)
                MicLevelBar(active: captions.running).pageColumn()
                AudioRouteButton().pageColumn()
                HStack(spacing: 34) {
                    VStack(spacing: 4) {
                        RoundButton(systemImage: "waveform", fill: Brand.cyan, size: 52, outline: !playOriginal,
                                    label: playOriginal ? "原聲 開".tr : "原聲 關".tr) { playOriginal.toggle() }
                        Text("原聲".tr).font(.labelSmall).foregroundStyle(Brand.textMuted)
                    }
                    VStack(spacing: 4) {
                        if talk.liveMode {
                            RoundButton(systemImage: talk.liveOn ? "stop.fill" : "mic.fill", fill: talk.liveOn ? Brand.recording : Brand.blue, size: 84,
                                        label: talk.liveOn ? "停止".tr : "開始即時".tr) { talk.toggleLive() }
                            Text(talk.liveOn ? "停止".tr : "開始即時".tr).font(.labelSmall)
                                .foregroundStyle(talk.liveOn ? Brand.success : Brand.textMuted)
                        } else {
                            PushToTalkKey(held: captions.running, down: { talk.pttDown() }, up: { talk.pttUp() })
                            Text(captions.running ? "放開結束".tr : "按住發話".tr).font(.labelSmall)
                                .foregroundStyle(captions.running ? Brand.success : Brand.textMuted)
                        }
                    }
                    VStack(spacing: 4) {
                        RoundButton(systemImage: "phone.down.fill", fill: Brand.error, size: 52, label: "掛斷".tr) { talk.leave() }
                        Text("掛斷".tr).font(.labelSmall).foregroundStyle(Brand.textMuted)
                    }
                }
            }
            .padding(.vertical, 12)
            .frame(maxWidth: .infinity)
            .background(Brand.surface.opacity(0.95))
        }
        .sheet(item: $panel) { p in
            if p == .lang {
                LangSheet(side: .source, current: talk.mySource) { talk.changeLanguage($0) }
            } else if let o = other, let cid = o.contact, let b = talk.canon {
                FriendCardSheet(base: b, id: cid, fallbackName: o.name, inCall: true)
            }
        }
    }

    @ViewBuilder private func bubble(_ l: RemoteTalk.Line) -> some View {
        if let s = l.system {
            Text(s).font(.labelMedium).foregroundStyle(Brand.textFaint).frame(maxWidth: .infinity)
        } else {
            VStack(alignment: l.mine ? .trailing : .leading, spacing: 3) {
                Text(l.mine ? l.original : (l.translated ?? "…"))
                    .font(.system(size: RemoteTalk.isSticker(l.original) ? 56 : 20, weight: l.final ? .medium : .regular))
                    .foregroundStyle(l.final ? Brand.text : Brand.textMuted)
                // 同語言（翻譯＝原文）就不重複顯示第二行
                let second = l.mine ? (l.translated ?? "") : l.original
                let first = l.mine ? l.original : (l.translated ?? "…")
                if !second.isEmpty && second != first {
                    HStack(spacing: 4) {
                        if !l.mine && l.audio != nil { Image(systemName: "waveform") }
                        Text(second)
                    }
                    .font(.bodySmall).foregroundStyle(Brand.textMuted)
                }
            }
            .padding(12)
            .background(RoundedRectangle(cornerRadius: 16).fill(l.mine ? AnyShapeStyle(Brand.accentSoft) : AnyShapeStyle(Brand.surface)))
            .frame(maxWidth: .infinity, alignment: l.mine ? .trailing : .leading)
            .padding(l.mine ? .leading : .trailing, 40)
            .contextMenu {
                Button { UIPasteboard.general.string = [l.original, l.translated ?? ""].filter { !$0.isEmpty }.joined(separator: "\n") } label: {
                    Label("複製".tr, systemImage: "doc.on.doc")
                }
            }
        }
    }
}

/// 以前的一次對話：每句可以播（原聲＋翻譯），也可以全部播放。
struct TalkRecordView: View {
    @Environment(\.dismiss) private var dismiss
    let talk: TalkStore.Talk
    @ObservedObject private var player = TalkPlayer.shared
    @ObservedObject private var store = TalkStore.shared
    @State private var deleting = false

    /// 存檔裡最新的版本（譯文晚到會補上）
    private var current: TalkStore.Talk { store.talks.first { $0.id == talk.id } ?? talk }

    var body: some View {
        let t = current
        VStack(alignment: .leading, spacing: 0) {
            // 頁首（照 Android）：返回＋對方、日期 · 句數、全部播放／停止／刪除
            HStack(spacing: 12) {
                IconCircle(systemImage: "chevron.left", label: "返回".tr) { player.stopAll(); dismiss() }
                Text(t.partners.isEmpty ? "記錄".tr : t.partners.joined(separator: "、")).font(.titleMedium).foregroundStyle(Brand.text).lineLimit(1)
                Spacer()
            }
            .pageColumn().padding(.top, 12)
            Text(Fmt.stamp(t.startedAt, "yyyy/MM/dd HH:mm") + " · " + "{0} 句".trf(t.lines.count))
                .font(.labelMedium).foregroundStyle(Brand.textMuted).pageColumn().padding(.top, 8)
            HStack(spacing: 8) {
                GhostButton(text: "全部播放".tr, systemImage: "play.fill", tint: Brand.cyan) { RemoteTalk.shared.replay(t) }
                GhostButton(text: "停止".tr, systemImage: "stop.fill", tint: Brand.text) { player.stopAll() }
                GhostButton(text: "刪除".tr, tint: Brand.warning) { deleting = true }
            }
            .pageColumn().padding(.vertical, 10)
            ScrollView {
                LazyVStack(spacing: 10) {
                    ForEach(t.lines) { l in bubble(l, t) }
                }
                .pageColumn().padding(.bottom, 16)
            }
        }
        .background(AppBackdrop())
        .onDisappear { player.stopAll() }
        .confirmationDialog("刪除這次對話？".tr, isPresented: $deleting, titleVisibility: .visible) {
            Button("刪除".tr, role: .destructive) { player.stopAll(); store.delete(t.id); dismiss() }
            Button("取消".tr, role: .cancel) {}
        } message: { Text("文字和雙方的原聲都會從這支手機刪除。".tr) }
    }

    /// 一句：自己的靠右（原文大、譯文小），對方的靠左（名字、譯文大、原文小）；點整個泡泡播這句。
    private func bubble(_ l: TalkStore.TalkLine, _ t: TalkStore.Talk) -> some View {
        let big = l.mine ? l.text : (l.translated ?? l.text)
        let small = l.mine ? (l.translated ?? "") : l.text
        return HStack {
            if l.mine { Spacer(minLength: 40) }
            Button { RemoteTalk.shared.replayLine(t, l) } label: {
                VStack(alignment: .leading, spacing: 4) {
                    if !l.mine { Text(l.name).font(.labelMedium).foregroundStyle(TalkAvatar.color(l.name)) }
                    Text(big).font(l.mine ? .bodyLarge : .titleMedium).foregroundStyle(Brand.text)
                    if !small.isEmpty && small != big { Text(small).font(.bodySmall).foregroundStyle(Brand.textMuted) }
                    Text("▶ " + "播放這句".tr).font(.labelMedium).foregroundStyle(Brand.cyan)
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: 320, alignment: .leading)
                .padding(12)
                .background(UnevenRoundedCorners(mine: l.mine).fill(l.mine ? AnyShapeStyle(Brand.cyan.opacity(0.16)) : AnyShapeStyle(Brand.surfaceHigh)))
            }
            .buttonStyle(.plain)
            if !l.mine { Spacer(minLength: 40) }
        }
    }
}

/// 對話泡泡：說話的那一側上角小一點。
private struct UnevenRoundedCorners: Shape {
    let mine: Bool
    func path(in r: CGRect) -> Path {
        let big: CGFloat = 18, small: CGFloat = 4
        let tl = mine ? big : small, tr = mine ? small : big
        var p = Path()
        p.move(to: CGPoint(x: r.minX + tl, y: r.minY))
        p.addLine(to: CGPoint(x: r.maxX - tr, y: r.minY))
        p.addArc(tangent1End: CGPoint(x: r.maxX, y: r.minY), tangent2End: CGPoint(x: r.maxX, y: r.minY + tr), radius: tr)
        p.addLine(to: CGPoint(x: r.maxX, y: r.maxY - big))
        p.addArc(tangent1End: CGPoint(x: r.maxX, y: r.maxY), tangent2End: CGPoint(x: r.maxX - big, y: r.maxY), radius: big)
        p.addLine(to: CGPoint(x: r.minX + big, y: r.maxY))
        p.addArc(tangent1End: CGPoint(x: r.minX, y: r.maxY), tangent2End: CGPoint(x: r.minX, y: r.maxY - big), radius: big)
        p.addLine(to: CGPoint(x: r.minX, y: r.minY + tl))
        p.addArc(tangent1End: CGPoint(x: r.minX, y: r.minY), tangent2End: CGPoint(x: r.minX + tl, y: r.minY), radius: tl)
        return p
    }
}

/// 來電（整頁，App 開著時任何畫面都會跳出來）：頭像呼吸動畫、語言、紅色拒接、綠色接聽。
struct IncomingCallView: View {
    @ObservedObject private var talk = RemoteTalk.shared
    @State private var pulse = false

    var body: some View {
        if let c = talk.calls.first(where: { $0.live }), !talk.connected, !talk.busy {
            VStack(spacing: 18) {
                Spacer()
                Text("遠距對話來電".tr).font(.labelLarge).foregroundStyle(Brand.textMuted)
                ZStack {
                    Circle().fill(TalkAvatar.color(c.name).opacity(0.18)).frame(width: 170, height: 170)
                        .scaleEffect(pulse ? 1.15 : 0.9).opacity(pulse ? 0.3 : 0.9)
                    TalkAvatar(name: c.name, size: 110, base: c.base, id: c.from)
                }
                .onAppear { withAnimation(.easeInOut(duration: 1.2).repeatForever(autoreverses: true)) { pulse = true } }
                Text(TalkProfile.shared.display(base: c.base, id: c.from, name: c.name)).font(.system(size: 30, weight: .bold)).foregroundStyle(Brand.text)
                if let gn = c.gname { Label("群組：{0}".trf(gn), systemImage: "person.3.fill").font(.bodyMedium).foregroundStyle(Brand.cyan) }
                Text(TranslateLangs.name(c.lang) + " ⇄ " + TranslateLangs.name(talk.mySource))
                    .font(.bodyMedium).foregroundStyle(Brand.textMuted)
                Spacer()
                HStack(spacing: 80) {
                    VStack(spacing: 8) {
                        Button { talk.dismiss(c, decline: true) } label: {
                            Image(systemName: "phone.down.fill").font(.system(size: 28, weight: .semibold)).foregroundStyle(.white)
                                .frame(width: 72, height: 72).background(Circle().fill(Brand.error))
                        }
                        .buttonStyle(.plain).accessibilityLabel("拒接".tr)
                        Text("拒接".tr).font(.labelLarge).foregroundStyle(Brand.text)
                    }
                    VStack(spacing: 8) {
                        Button { talk.answer(c); TalkPage.shared.presented = true } label: {
                            Image(systemName: "phone.fill").font(.system(size: 28, weight: .semibold)).foregroundStyle(.white)
                                .frame(width: 72, height: 72).background(Circle().fill(Brand.success))
                        }
                        .buttonStyle(.plain).accessibilityLabel("接聽".tr)
                        Text("接聽".tr).font(.labelLarge).foregroundStyle(Brand.text)
                    }
                }
                .padding(.bottom, 60)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(AppBackdrop())
            .transition(.opacity)
            .onAppear { TalkRing.startRinging() }   // 鈴聲＋震動（靜音開關照系統）
            .onDisappear { TalkRing.stop() }
            .id(c.room)   // 新的來電（新房間）重新響
        }
    }
}

/// 打開遠距對話（「對話」分頁）：邀請連結、時間軸、來電接聽。
@MainActor
final class TalkPage: ObservableObject {
    static let shared = TalkPage()
    /// 設成 true：RootView 切到「對話」分頁（然後改回 false）
    @Published var presented = false
    static let route = "__talk__"
}

private extension View {
    @ViewBuilder func italic(_ on: Bool) -> some View { if on { self.italic() } else { self } }
}

/// 發話鍵（對講機）：按住開麥克風、放開送出。用跟錄音鍵一樣的麥克風圖示。
private struct PushToTalkKey: View {
    let held: Bool
    let down: () -> Void
    let up: () -> Void
    @State private var pressing = false
    var body: some View {
        Image(systemName: "mic.fill")
            .font(.system(size: 30, weight: .semibold)).foregroundStyle(.white)
            .frame(width: 84, height: 84)
            .background(Circle().fill(held || pressing ? Brand.success : Brand.blue))
            .overlay(Circle().stroke(Brand.success.opacity(held ? 0.45 : 0), lineWidth: 8).scaleEffect(1.18))
            .scaleEffect(pressing ? 1.06 : 1)
            .animation(.easeOut(duration: 0.12), value: pressing)
            .contentShape(Circle())
            .gesture(DragGesture(minimumDistance: 0)
                .onChanged { _ in if !pressing { pressing = true; UIImpactFeedbackGenerator(style: .medium).impactOccurred(); down() } }
                .onEnded { _ in pressing = false; up() })
            .accessibilityLabel(held ? "放開結束".tr : "按住發話".tr)
            .accessibilityAddTraits(.isButton)
    }
}

/// 麥克風音量條（照 Android）：青＝小聲、綠＝正常、橘＝太大聲；約每 50 毫秒更新。
private struct MicLevelBar: View {
    let active: Bool
    var body: some View {
        TimelineView(.periodic(from: .now, by: 0.05)) { _ in
            let v = active ? CGFloat(LiveCaptions.micLevel) : 0
            let c = v > 0.9 ? Brand.warning : v > 0.45 ? Brand.success : Brand.cyan
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Capsule().fill(Brand.outline.opacity(0.5))
                    Capsule().fill(c).frame(width: max(0, geo.size.width * v))
                }
            }
            .frame(height: 6)
        }
        .accessibilityHidden(true)
    }
}


@MainActor
/// 不顯示我的上線狀態：朋友看到一律不在線上、沒有最後上線時間；來電、訊息照常
private struct HidePresenceSetting: View {
    @AppStorage(RemoteTalk.hidePresenceKey) private var hidden = false

    var body: some View {
        Toggle(isOn: $hidden) {
            VStack(alignment: .leading, spacing: 2) {
                Text("不顯示我的上線狀態".tr).font(.bodyMedium).foregroundStyle(Brand.text)
                Text("朋友看到你一律「不在線上」，也看不到最後上線時間；來電、訊息照常收得到。".tr).font(.bodySmall).foregroundStyle(Brand.textMuted)
            }
        }
        .tint(Brand.cyan)
        .onChange(of: hidden) { _ in RemoteTalk.shared.pushHidePresence() }
    }
}

private struct PhotoAutoReceiveSetting: View {
    @AppStorage(ChatNotifications.autoPhotoKey) private var automatic = true

    var body: some View {
        Toggle(isOn: $automatic) {
            VStack(alignment: .leading, spacing: 2) {
                Text("自動接收完整照片".tr).font(.bodyMedium).foregroundStyle(Brand.text)
                Text("兩種模式都會通知。關閉時先看縮圖，由你決定是否下載。".tr).font(.bodySmall).foregroundStyle(Brand.textMuted)
            }
        }
        .tint(Brand.cyan)
        .onChange(of: automatic) { _ in ChatNotifications.shared.upload() }
    }
}
