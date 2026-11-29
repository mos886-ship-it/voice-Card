import MapKit
import NaturalLanguage
import SwiftUI
import TalkCore
#if canImport(Translation)
import Translation
#endif

/// 遠距對話的群組（好友組成，最多 6 人）：打字、貼圖、傳位置、群組通話（不傳照片）。
/// 訊息放在大D的主機 7 天（沒開 App 的人上線再看）；手機也留一份聊天記錄。
/// 別人打的字在自己手機上用 Apple 翻譯翻成自己的語言（跟遠距對話一樣，主機不翻譯）。
@MainActor
final class TalkGroups: ObservableObject {
    static let shared = TalkGroups()

    // 資料型別、解析、存檔、合併都在共用的 TalkCore（Kotlin Multiplatform，跟 Android 同一份）
    typealias Member = TalkMember
    typealias Group = TalkGroup
    typealias Invite = TalkInvite
    typealias Msg = TalkMsg
    private var proto: TalkProtocol { TalkProtocol.shared }
    /// 聊天清單、聊天室的字（預覽、系統訊息、時間、日期分隔）：TalkCore 的 ChatFormat
    let fmt = ChatFormat(text: AppTalkText(), nickname: { base, id in MainActor.assumeIsolated { TalkProfile.shared.alias(base, id) } })

    /// 內建貼圖（只傳代號，主機與網路幾乎沒負擔）。
    static let stickers: [String] = ["👍", "🙏", "❤️", "😂", "😊", "😮", "😢", "😡", "🎉", "👋", "🙇", "💪",
                                     "👌", "🤔", "😴", "🍜", "☕️", "🍻", "🎂", "🌹", "⭐️", "✅", "❌", "🆗"]

    @Published private(set) var groups: [Group] = []
    @Published private(set) var invites: [Invite] = []
    /// 群組（不含一對一聊天）
    var realGroups: [Group] { groups.filter { !$0.isDM } }
    @Published private(set) var msgs: [String: [Msg]] = [:]
    @Published private(set) var serverSeq: [String: Int] = [:]
    @Published var error: String?
    /// 正在看的群組（長輪詢這一個）
    @Published private(set) var openKey: String?
    private var pollTask: Task<Void, Never>?
    @Published private(set) var toTranslate: [(key: String, seq: Int, text: String, lang: String)] = []

    private let d = UserDefaults.standard
    private static var dir: URL {
        let u = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("talk_groups", isDirectory: true)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }
    private static func file(_ key: String) -> URL {
        var h: UInt32 = 5381
        for b in key.utf8 { h = (h &* 33) ^ UInt32(b) }
        return dir.appendingPathComponent(String(h, radix: 16) + ".json")
    }

    init() {
        migrate()
        if let s = d.string(forKey: Self.groupsKey) { groups = proto.loadGroups(text: s) }
        for g in groups { msgs[g.key] = load(g.key); serverSeq[g.key] = Int(g.seq) }
    }

    private static let groupsKey = "talk_groups_v2"

    /// 1.1.265 以前：清單存 Swift 格式（Data）、鍵是 id@base → 換成 TalkCore 的格式與鍵（base|id），聊天記錄檔和已讀跟著搬（只做一次）。
    private func migrate() {
        guard d.string(forKey: Self.groupsKey) == nil else { return }
        let list = d.data(forKey: "talk_groups").flatMap { String(data: $0, encoding: .utf8) }.map { proto.loadGroups(text: $0) } ?? []
        for g in list {
            let old = "\(g.id)@\(g.base)"
            let of = Self.file(old), nf = Self.file(g.key)
            if FileManager.default.fileExists(atPath: of.path), !FileManager.default.fileExists(atPath: nf.path) {
                try? FileManager.default.moveItem(at: of, to: nf)   // 檔案內容 TalkCore 讀得懂（譯文欄位叫 translated 也行）
            }
            let r = d.integer(forKey: "talk_group_read:" + old)
            if r > 0 { d.set(r, forKey: "talk_group_read:" + g.key) }
        }
        d.set(proto.saveGroups(list: list), forKey: Self.groupsKey)
    }

    private func saveGroups() { d.set(proto.saveGroups(list: groups), forKey: Self.groupsKey) }
    private func load(_ key: String) -> [Msg] {
        (try? String(contentsOf: Self.file(key), encoding: .utf8)).map { proto.loadMsgs(text: $0) } ?? []
    }
    private func save(_ key: String) {
        try? proto.saveMsgs(list: Array((msgs[key] ?? []).suffix(2000))).write(to: Self.file(key), atomically: true, encoding: .utf8)
    }

    /// 主機回的 JSON（RemoteTalk.http 解成字典了）→ 文字，交給 TalkCore 解析。
    private static func json(_ o: Any) -> String {
        (try? JSONSerialization.data(withJSONObject: o)).flatMap { String(data: $0, encoding: .utf8) } ?? "{}"
    }

    func group(_ key: String) -> Group? { groups.first { $0.key == key } }
    func readSeq(_ key: String) -> Int { d.integer(forKey: "talk_group_read:" + key) }
    func unread(_ key: String) -> Int {
        guard let g = group(key) else { return 0 }
        return Int(ChatFormat.companion.unread(g: g, latest: serverSeq[key].map { KotlinInt(int: Int32($0)) }, read: KotlinInt(int: Int32(readSeq(key)))))
    }
    var totalUnread: Int { groups.reduce(0) { $0 + unread($1.key) } + invites.count }
    var groupUnread: Int { realGroups.reduce(0) { $0 + unread($1.key) } + invites.count }
    /// 跟這位好友的一對一聊天室
    func dm(with k: TalkStore.Contact) -> Group? { groups.first { $0.dm && $0.base == k.base && $0.members.contains { $0.id == k.id } } }
    private func markRead(_ key: String, _ seq: Int) {
        if seq > readSeq(key) { d.set(seq, forKey: "talk_group_read:" + key); objectWillChange.send() }
    }

    // MARK: 主機

    private func http(_ method: String, _ base: String, _ path: String, body: [String: Any]? = nil, timeout: TimeInterval = 15) async throws -> [String: Any] {
        guard let id = TalkStore.identity(base) else { throw TalkFriends.Failure(message: "沒有通話身分".tr) }
        let (code, j) = try await RemoteTalk.shared.http(method, base + path, body: body, contactToken: id.token, timeout: timeout)
        guard code == 200 else {
            let e = j["error"] as? String ?? ""
            throw TalkFriends.Failure(message: code == 404 && (e.isEmpty || e == "not found")
                                      ? "大D的主機還沒有群組功能：請在 Mac 上重新部署大D的主機".tr : (e.isEmpty ? "連線失敗（{0}）".trf(code) : e))
        }
        return j
    }

    private func parseGroup(_ base: String, _ o: [String: Any]) -> Group { proto.group(base: base, text: Self.json(o)) }

    private func upsert(_ g: Group) {
        if let i = groups.firstIndex(where: { $0.key == g.key }) { groups[i] = g } else { groups.append(g) }
        serverSeq[g.key] = max(serverSeq[g.key] ?? 0, Int(g.seq))
        saveGroups()
    }

    /// 重新拿我的群組清單（每台有身分的主機）。
    func refresh() async {
        var seen = Set<String>()
        for b in TalkStore.bases {
            guard let j = try? await http("GET", b, "/v1/talk/groups", timeout: 8) else { continue }
            for g in proto.groups(base: b, text: Self.json(j)) { upsert(g); seen.insert(g.key) }
            // 這台主機上已經沒有的（退出了、被解散）就拿掉
            groups.removeAll { $0.base == b && !seen.contains($0.key) }
        }
        saveGroups()
    }

    /// 上線回報帶回每個群組最新的序號（算未讀用）與群組邀請；有不認得的群組就重拿清單。舊主機沒有這些欄位 → 不動。
    func onPresence(base: String, presence j: [String: Any]) {
        let p = proto.obj(text: Self.json(j))
        if let inv = proto.invites(base: base, presence: p) { invites = invites.filter { $0.base != base } + inv }
        guard let seqs = proto.groupSeqs(presence: p) else { return }
        // 被移出（或群組沒了）：上線回報裡已經沒有 → 手機上也拿掉
        let gone = groups.filter { $0.base == base && seqs[$0.id] == nil }.map(\.key)
        if !gone.isEmpty {
            groups.removeAll { gone.contains($0.key) }
            for k in gone { msgs[k] = nil; if openKey == k { close() } }
            saveGroups()
        }
        var unknown = false
        for (gid, v) in seqs {
            if let g = groups.first(where: { $0.base == base && $0.id == gid }) { serverSeq[g.key] = Int(v.int32Value) } else { unknown = true }
        }
        if unknown { Task { await refresh() } }
    }

    func create(name: String, members: [TalkStore.Contact]) async -> Group? {
        guard let base = members.first?.base else { return nil }
        do {
            let j = try await http("POST", base, "/v1/talk/groups", body: ["name": name, "members": members.map(\.id)])
            let g = parseGroup(base, j); upsert(g); return g
        } catch { self.error = error.localizedDescription; return nil }
    }

    /// 接受／拒絕群組邀請。
    func answer(_ i: Invite, accept: Bool) async {
        do {
            let j = try await http("POST", i.base, "/v1/talk/groups/\(i.id)/\(accept ? "accept" : "decline")", body: [:])
            invites.removeAll { $0.key == i.key }
            if accept { let g = parseGroup(i.base, j); upsert(g); GroupPage.shared.openKey = g.key }
        } catch { self.error = error.localizedDescription }
    }

    /// 打開跟好友的一對一聊天（主機上同一對好友固定一間）。
    func openDM(_ k: TalkStore.Contact) async {
        if let g = dm(with: k) { GroupPage.shared.openKey = g.key; return }
        do {
            let g = parseGroup(k.base, try await http("POST", k.base, "/v1/talk/groups/dm", body: ["to": k.id]))
            upsert(g)
            GroupPage.shared.openKey = g.key
        } catch { self.error = error.localizedDescription; RemoteTalk.shared.error = error.localizedDescription }
    }

    func add(_ g: Group, _ members: [TalkStore.Contact]) async {
        do { upsert(parseGroup(g.base, try await http("POST", g.base, "/v1/talk/groups/\(g.id)/add", body: ["members": members.map(\.id)]))) }
        catch { self.error = error.localizedDescription }
    }

    func rename(_ g: Group, _ name: String) async {
        do { upsert(parseGroup(g.base, try await http("POST", g.base, "/v1/talk/groups/\(g.id)/rename", body: ["name": name]))) }
        catch { self.error = error.localizedDescription }
    }

    /// 建立者移出成員，或收回還沒被接受的邀請。
    func remove(_ g: Group, member: String) async {
        do { upsert(parseGroup(g.base, try await http("POST", g.base, "/v1/talk/groups/\(g.id)/remove", body: ["member": member]))) }
        catch { self.error = error.localizedDescription }
    }

    func leave(_ g: Group) async {
        do {
            _ = try await http("POST", g.base, "/v1/talk/groups/\(g.id)/leave", body: [:])
            groups.removeAll { $0.key == g.key }; msgs[g.key] = nil; saveGroups()
            try? FileManager.default.removeItem(at: Self.file(g.key))
        } catch { self.error = error.localizedDescription }
    }

    func send(_ g: Group, _ body: [String: Any]) async {
        var body = body
        // 打的字帶語言簡碼（照 Android `sendLang`）：對方翻譯時先偵測、偵測不出來就用這個
        if body["kind"] as? String == "text", body["lang"] == nil, let t = body["text"] as? String { body["lang"] = Self.sendLang(t, mine: TranslateLangs.source) }
        do { _ = try await http("POST", g.base, "/v1/talk/groups/\(g.id)/msg", body: body) }
        catch { self.error = error.localizedDescription }
    }

    /// 傳目前位置（一次）：定位 → 地名 → 送出。
    func sendLocation(_ g: Group) async {
        await GeoLocator.shared.askOnce()
        guard let loc = await GeoLocator.shared.current() else { error = "拿不到位置：請到 iPhone 設定 → 大D 打開「位置」".tr; return }
        var place: String?
        if let p = try? await CLGeocoder().reverseGeocodeLocation(loc).first {
            let n = GeoStore.placeName([p.administrativeArea, p.locality, p.subLocality, p.thoroughfare].compactMap { $0 })
            place = n.isEmpty ? p.name : n
        }
        var body: [String: Any] = ["kind": "location", "lat": loc.coordinate.latitude, "lon": loc.coordinate.longitude,
                                   "acc": Int(max(0, loc.horizontalAccuracy))]
        if let place { body["place"] = place }
        await send(g, body)
    }

    /// 群組通話：開房、讓其他人都響，自己進通話畫面。
    func call(_ g: Group) async {
        do {
            let j = try await http("POST", g.base, "/v1/talk/groups/\(g.id)/call",
                                   body: ["name": RemoteTalk.myName, "lang": RemoteTalk.shared.mySource])
            RemoteTalk.shared.enterGroupCall(base: g.base, j, name: g.name)
            TalkPage.shared.presented = true
        } catch { self.error = error.localizedDescription }
    }

    // MARK: 聊天室

    func open(_ key: String) {
        guard let g = group(key) else { return }
        openKey = key
        if msgs[key] == nil { msgs[key] = load(key) }
        // 打開＝看過了（清單已經先把新訊息拉下來的話，長輪詢不會再有新的，要在這裡算已讀）
        if let last = msgs[key]?.last?.seq { markRead(key, Int(last)) }
        // 以前沒翻好的（例如當時語言還沒下載）再排一次
        let me = TalkStore.identity(g.base)?.id, reading = RemoteTalk.shared.myReading
        for m in (msgs[key] ?? []).suffix(100) where m.kind == "text" && m.from != me && m.translated == nil {
            if let t = m.text { queueTranslation(key, Int(m.seq), t, m.lang, reading) }
        }
        pollTask?.cancel()
        pollTask = Task { [weak self] in
            var fails = 0
            while !Task.isCancelled {
                guard let self else { return }
                let after = self.msgs[key]?.last?.seq ?? 0
                do {
                    let j = try await self.http("GET", g.base, "/v1/talk/groups/\(g.id)?after=\(after)&wait=25", timeout: 35)
                    fails = 0
                    let ng = self.parseGroup(g.base, j)
                    self.upsert(ng)
                    self.receive(key, j)
                    if self.openKey == key { self.markRead(key, Int(max(ng.seq, self.msgs[key]?.last?.seq ?? 0))) }   // 打開中：主機上最新的都算看過
                } catch {
                    if Task.isCancelled { return }
                    fails += 1
                    if fails >= 2 { self.error = error.localizedDescription }
                    try? await Task.sleep(nanoseconds: UInt64(min(10.0, 2.0 * Double(fails)) * 1_000_000_000))
                }
            }
        }
    }

    func close() { pollTask?.cancel(); pollTask = nil; openKey = nil }

    // MARK: 聊天清單（像通訊軟體：每個聊天室最後一則、未讀）

    /// 這個聊天室最後一則（清單的預覽、排序）。
    func lastMsg(_ g: Group) -> Msg? { msgs[g.key]?.last }

    /// 清單畫面用：主機上有新訊息、但沒打開的聊天室，把新的拿下來（不算已讀）；別人的字照樣翻成我的語言。打開中的那個由長輪詢處理。
    func sync() async {
        for g in groups where g.key != openKey {
            if msgs[g.key] == nil { msgs[g.key] = load(g.key) }
            let have = msgs[g.key]?.last?.seq ?? 0
            guard (serverSeq[g.key] ?? Int(g.seq)) > Int(have),
                  let j = try? await http("GET", g.base, "/v1/talk/groups/\(g.id)?after=\(have)&wait=0", timeout: 10) else { continue }
            receive(g.key, j)
        }
    }

    /// 聊天清單排序（最後一則新的在前）。
    var sortedChats: [Group] {
        ChatFormat.companion.sorted(groups: groups) { [msgs] g in (msgs[g.key]?.last?.at).map { KotlinLong(value: $0) } }
    }

    /// 毫秒（TalkCore 的時間）。
    static var nowMs: Int64 { Int64(Date().timeIntervalSince1970 * 1000) }

    /// 主機回來的新訊息併進來（TalkCore 的 merge：照 seq、留住譯文），別人的字排去翻譯。
    private func receive(_ key: String, _ j: [String: Any]) {
        let got = proto.msgs(text: Self.json(j))
        guard !got.isEmpty else { return }
        let old = msgs[key] ?? []
        let have = Set(old.map(\.seq))
        let me = group(key).flatMap { TalkStore.identity($0.base)?.id }
        let reading = RemoteTalk.shared.myReading
        let list = proto.merge(old: old, got: got, keep: 2000)
        for m in got where !have.contains(m.seq) && m.kind == "text" && m.from != me {
            if let t = m.text { queueTranslation(key, Int(m.seq), t, m.lang, reading) }
        }
        msgs[key] = list
        save(key)
        if openKey == key, let last = list.last?.seq { markRead(key, Int(last)) }
        error = nil
    }

    /// 送出打的字時帶的語言（照 Android `TalkGroups.sendLang`）：偵測到的跟我設定的說話語言一樣 → 送完整設定（zh-TW）；
    /// 不一樣 → 送偵測到的（en、es…）。偵測不出來（太短）：韓文 ko、假名 ja、漢字 zh；只有拉丁字母而我說的是非拉丁文字的語言 → en；其他 → 我的設定。
    /// 偵測用 iOS 的 NaturalLanguage；偵測結果怎麼用、偵測不出來怎麼猜，是 TalkCore 的 LangRules（跟 Android 同一份）。
    nonisolated static func sendLang(_ text: String, mine: String) -> String {
        let r = NLLanguageRecognizer()
        r.processString(text)
        var detected: String?
        if let (lang, p) = r.languageHypotheses(withMaximum: 1).first, p >= 0.6 || text.count >= 12 {
            detected = LangRules.shared.cleanDetected(tag: lang.rawValue)
        }
        return LangRules.shared.sendLang(text: text, detected: detected, mine: mine, mineCode: LangRules.shared.cleanDetected(tag: mine))
    }

    /// 打的字可能跟對方設定的「說的」語言不一樣（例如設中文、打英文）：先偵測這段字的語言，偵測不出來才用對方的設定。
    static func textLanguage(_ text: String, fallback: String) -> String {
        let r = NLLanguageRecognizer()
        r.processString(text)
        guard let (lang, p) = r.languageHypotheses(withMaximum: 1).first, p >= 0.6 || text.count >= 12 else { return fallback }
        switch lang {
        case .traditionalChinese: return "zh-Hant"
        case .simplifiedChinese: return "zh-Hans"
        default: return lang.rawValue
        }
    }

    private func queueTranslation(_ key: String, _ seq: Int, _ text: String, _ lang: String, _ reading: String) {
        let src = Self.textLanguage(text, fallback: lang)
        if !TranslateLangs.same(source: src, target: reading) { toTranslate.append((key, seq, text, src)) }
    }

    func takeTranslations() -> [(key: String, seq: Int, text: String, lang: String)] {
        guard !toTranslate.isEmpty else { return [] }
        defer { toTranslate = [] }
        return toTranslate
    }

    func setTranslated(_ key: String, _ seq: Int, _ text: String) {
        guard let i = msgs[key]?.firstIndex(where: { Int($0.seq) == seq }), let m = msgs[key]?[i] else { return }
        msgs[key]?[i] = proto.withTranslation(m: m, translated: TranslateFixes.apply(text, lang: RemoteTalk.shared.myReading), src: m.src)
        save(key)
    }
}

/// 群組訊息翻成自己的語言（iOS 18 以上 Apple 翻譯；同一個來源語言一起翻）。
struct GroupTranslateHost: View {
    @ObservedObject private var groups = TalkGroups.shared
    var body: some View {
        if #available(iOS 18.0, *) { Worker(groups: groups) } else { Color.clear }
    }

    @available(iOS 18.0, *)
    private struct Worker: View {
        @ObservedObject var groups: TalkGroups
        @State private var config: TranslationSession.Configuration?
        @State private var waiting: [(key: String, seq: Int, text: String, lang: String)] = []
        @State private var source = ""
        var body: some View {
            Color.clear
                .onReceive(groups.$toTranslate) { q in
                    guard !q.isEmpty else { return }
                    // @Published 在值寫入「之前」就通知：等這一輪跑完再拿，不然拿到的是舊的（空的），要等下一則訊息才翻
                    DispatchQueue.main.async {
                        waiting += groups.takeTranslations()
                        if config == nil { pick() }
                    }
                }
                // 同一個來源語言的 session 一直用；換語言才換（不要設回 nil 再設同一個值，SwiftUI 看不出變化）
                .translationTask(config) { session in
                    let src = source
                    while !Task.isCancelled {
                        let batch = waiting.filter { TranslateLangs.translationId(source: $0.lang) == src }
                        waiting.removeAll { TranslateLangs.translationId(source: $0.lang) == src }
                        for it in batch { if let r = try? await session.translate(it.text) { groups.setTranslated(it.key, it.seq, r.targetText) } }
                        if waiting.contains(where: { TranslateLangs.translationId(source: $0.lang) != src }) { pick(force: true); return }
                        try? await Task.sleep(nanoseconds: 300_000_000)
                    }
                }
        }
        private func pick(force: Bool = false) {
            guard force || config == nil, let f = waiting.first else { return }
            source = TranslateLangs.translationId(source: f.lang)
            config = TranslationSession.Configuration(source: Locale.Language(identifier: source),
                                                      target: Locale.Language(identifier: RemoteTalk.shared.myReading))
        }
    }
}

/// 打開群組聊天室（RootView 推一頁）。
@MainActor
final class GroupPage: ObservableObject {
    static let shared = GroupPage()
    @Published var openKey: String?
    static let prefix = "__group__:"
}

// MARK: - 聊天清單（遠距對話 → 聊天）

/// 「聊天」分頁（像通訊軟體的聊天清單，照 Android `ChatsTab`）：一對一和群組都在這裡，照最後一則的時間排；
/// 每列頭貼、名字、最後一則（翻好的）、時間、未讀數。上面是群組邀請卡；「＋ 建立群組」在頁面下面。
struct ChatsTab: View {
    @ObservedObject private var groups = TalkGroups.shared
    @ObservedObject private var store = TalkStore.shared
    @ObservedObject private var profiles = TalkProfile.shared

    var body: some View {
        let sorted = groups.sortedChats
        VStack(alignment: .leading, spacing: 10) {
            ForEach(groups.invites) { inv in
                GlassCard {
                    HStack(spacing: 12) {
                        let from = store.contacts.first { $0.id == inv.from && $0.base == inv.base }.map { profiles.display($0) } ?? inv.fromName
                        TalkAvatar(name: from, size: 44, base: inv.base, id: inv.from)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("{0} 邀請你加入「{1}」".trf(from, inv.name)).font(.titleSmall).foregroundStyle(Brand.text)
                            if !inv.members.isEmpty {
                                Text("成員：".tr + inv.members.joined(separator: "、")).font(.labelMedium).foregroundStyle(Brand.textMuted).lineLimit(2)
                            }
                        }
                    }
                    HStack(spacing: 8) {
                        GradientButton(text: "加入".tr) { Task { await groups.answer(inv, accept: true) } }
                        GhostButton(text: "拒絕".tr, tint: Brand.warning) { Task { await groups.answer(inv, accept: false) } }
                    }
                    .padding(.top, 8)
                }
            }
            if sorted.isEmpty && groups.invites.isEmpty {
                GlassCard {
                    Text("還沒有聊天".tr).font(.titleSmall).foregroundStyle(Brand.text)
                    Text("在「好友」點好友的聊天鈕開始一對一聊天，或建立群組（最多 6 人）。別人打的字會翻成你的語言。".tr)
                        .font(.bodySmall).foregroundStyle(Brand.textMuted).padding(.top, 4)
                }
            }
            VStack(spacing: 0) {
                ForEach(sorted, id: \.key) { g in chatRow(g) }
            }
        }
        // 進來先重拿清單；之後主機有新的就把沒打開的聊天室也拉下來（清單才看得到最後一則）
        .task { await groups.refresh(); await groups.sync() }
        .onChange(of: groups.serverSeq) { _ in Task { await groups.sync() } }
    }

    private func chatRow(_ g: TalkGroups.Group) -> some View {
        let me = TalkStore.identity(g.base)?.id
        let unread = groups.unread(g.key)
        let last = groups.lastMsg(g)
        let peer = g.isDM ? g.members.first { $0.id != me } : nil
        let title = g.isDM ? (peer.map { profiles.display(base: g.base, id: $0.id, name: $0.name) } ?? "") : g.name
        return Button { GroupPage.shared.openKey = g.key } label: {
            HStack(spacing: 14) {
                if g.isDM { TalkAvatar(name: title, size: 52, base: g.base, id: peer?.id) } else { GroupBadge(group: g, size: 52) }
                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 0) {
                        Text(title).font(.titleSmall).foregroundStyle(Brand.text).lineLimit(1)
                        if !g.isDM { Text(" (\(g.members.count))").font(.labelLarge).foregroundStyle(Brand.textFaint) }
                    }
                    Text(last.map { groups.fmt.preview(g: g, m: $0, me: me) } ?? (g.isDM ? "開始聊天".tr : "{0} 人".trf(g.members.count)))
                        .font(.bodyMedium).foregroundStyle(unread > 0 ? Brand.text : Brand.textMuted).lineLimit(1)
                }
                Spacer(minLength: 8)
                VStack(alignment: .trailing, spacing: 4) {
                    Text(last.map { groups.fmt.listTime(at: $0.at, now: TalkGroups.nowMs) } ?? " ").font(.labelSmall).foregroundStyle(Brand.textFaint)
                    if unread > 0 {
                        Text(unread > 99 ? "99+" : "\(unread)").font(.system(size: 11, weight: .bold)).foregroundStyle(.white)
                            .padding(.horizontal, 6).frame(minWidth: 22, minHeight: 22).background(Capsule().fill(Brand.error))
                    } else { Color.clear.frame(width: 1, height: 22) }
                }
            }
            .padding(.vertical, 10).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// 群組頭貼：色塊＋群組名稱第一個字。
struct GroupBadge: View {
    let group: TalkGroups.Group
    var size: CGFloat = 46
    var body: some View {
        let colors = [Brand.cyan, Brand.violet, Brand.success, Brand.warning]
        let h = group.id.unicodeScalars.reduce(0) { ($0 &* 31 &+ Int($1.value)) & 0xFFFF }
        let c = colors[h % colors.count]
        Text(String(group.name.trimmingCharacters(in: .whitespaces).prefix(1)).isEmpty ? "#" : String(group.name.trimmingCharacters(in: .whitespaces).prefix(1)))
            .font(.system(size: size * 0.38, weight: .semibold)).foregroundStyle(c)
            .frame(width: size, height: size)
            .background(RoundedRectangle(cornerRadius: size * 0.32, style: .continuous).fill(c.opacity(0.18)))
    }
}

/// 建立群組／加人：選好友（同一台主機上的、已經是好友的）。
struct PickFriendsSheet: View {
    var group: TalkGroups.Group? = nil
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var store = TalkStore.shared
    @ObservedObject private var friends = TalkFriends.shared
    @State private var name = ""
    @State private var picked = Set<String>()
    @State private var busy = false

    var body: some View {
        let inGroup = Set((group?.members ?? []).map(\.id) + (group?.invited ?? []).map(\.id))
        let base = group?.base ?? store.contacts.first(where: { picked.contains($0.key) })?.base
        let list = store.contacts.filter { !friends.isPending($0) && !inGroup.contains($0.id) && (base == nil || $0.base == base) }
        let room = 6 - (group.map { $0.members.count + $0.invited.count } ?? 1)
        NavigationStack {
            Form {
                if group == nil {
                    Section("群組名稱".tr) { TextField("例如：家人、專案小組".tr, text: $name) }
                }
                Section {
                    ForEach(list) { k in
                        Button {
                            if picked.contains(k.key) { picked.remove(k.key) } else if picked.count < room { picked.insert(k.key) }
                        } label: {
                            HStack {
                                TalkAvatar(name: k.name, size: 32, base: k.base, id: k.id)
                                Text(TalkProfile.shared.display(k)).foregroundStyle(.primary)
                                Spacer()
                                if picked.contains(k.key) { Image(systemName: "checkmark.circle.fill").foregroundStyle(Color.accentColor) }
                            }
                        }
                    }
                } header: { Text("選好友（最多 {0} 位）".trf(room)) }
                  footer: { Text(list.isEmpty ? "還沒有可以加的好友：先在「好友」加好友，對方接受後才能拉進群組。".tr : "") }
            }
            .navigationTitle(group == nil ? "建立群組".tr : "加人".tr).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消".tr) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(group == nil ? "建立".tr : "加入".tr) {
                        let chosen = list.filter { picked.contains($0.key) }
                        busy = true
                        Task {
                            if let g = group { await TalkGroups.shared.add(g, chosen) }
                            else if let g = await TalkGroups.shared.create(name: name.trimmingCharacters(in: .whitespaces), members: chosen) {
                                GroupPage.shared.openKey = g.key
                            }
                            busy = false
                            dismiss()
                        }
                    }
                    .disabled(picked.isEmpty || busy)
                }
            }
        }
    }
}

// MARK: - 群組聊天室

struct GroupChatView: View {
    let key: String
    let onBack: () -> Void
    @ObservedObject private var groups = TalkGroups.shared
    @ObservedObject private var talk = RemoteTalk.shared
    @State private var text = ""
    @State private var stickers = false
    @State private var askLocation = false
    @State private var renaming = false
    @State private var newName = ""
    enum ChatSheet: String, Identifiable { case add, members; var id: String { rawValue } }
    @State private var chatSheet: ChatSheet?
    @State private var leaving = false
    @State private var sendingLocation = false

    var body: some View {
        let g = groups.group(key)
        let me = g.flatMap { TalkStore.identity($0.base)?.id }
        VStack(spacing: 0) {
            TopBar(title: g.map { title($0, me) } ?? "群組".tr, onBack: onBack) {
                if let g, g.isDM {
                    // 一對一：直接打給對方
                    if let k = friend(g, me) {
                        IconCircle(systemImage: "phone.fill", label: "撥打".tr, tint: Brand.success) { talk.call(k); TalkPage.shared.presented = true }
                            .disabled(talk.connected || talk.busy)
                    }
                } else if let g {
                    IconCircle(systemImage: "phone.fill", label: "群組通話".tr, tint: Brand.success) { Task { await groups.call(g) } }
                        .disabled(talk.connected || talk.busy)
                    Menu {
                        Button { chatSheet = .members } label: { Label("成員".tr, systemImage: "person.2") }
                        Button { newName = g.name; renaming = true } label: { Label("改群組名稱".tr, systemImage: "pencil") }
                        if g.members.count + g.invited.count < 6 { Button { chatSheet = .add } label: { Label("加人".tr, systemImage: "person.badge.plus") } }
                        Button(role: .destructive) { leaving = true } label: { Label("退出群組".tr, systemImage: "rectangle.portrait.and.arrow.right") }
                    } label: {
                        Image(systemName: "ellipsis").font(.system(size: 17, weight: .medium)).foregroundStyle(Brand.text)
                            .frame(width: 40, height: 40).background(Circle().fill(Brand.surfaceHigh))
                    }
                }
            }
            .pageColumn().padding(.top, 8)
            if let g, !g.isDM {
                // 點一下看成員名單
                Button { chatSheet = .members } label: {
                    HStack(spacing: 4) {
                        Text(memberLine(g)).font(.labelMedium).foregroundStyle(Brand.textMuted).lineLimit(1)
                        Image(systemName: "chevron.right").font(.system(size: 10, weight: .semibold)).foregroundStyle(Brand.cyan)
                    }
                }
                .buttonStyle(.plain).pageColumn()
            }
            if let e = groups.error {
                Text(e).font(.bodySmall).foregroundStyle(Brand.warning).pageColumn().onTapGesture { groups.error = nil }
            }
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 0) {
                        let list: [TalkGroups.Msg] = groups.msgs[key] ?? []
                        ForEach(list.indices, id: \.self) { i in
                            msgCell(list, i, me: me, base: g?.base).id(list[i].seq)
                        }
                    }
                    .pageColumn().padding(.vertical, 10)
                }
                .onChange(of: groups.msgs[key]?.count ?? 0) { _ in
                    if let s = groups.msgs[key]?.last?.seq { withAnimation { proxy.scrollTo(s, anchor: .bottom) } }
                }
                .onAppear { if let s = groups.msgs[key]?.last?.seq { proxy.scrollTo(s, anchor: .bottom) } }
            }
            composer(g)
        }
        .background(AppBackdrop())
        .background(GroupTranslateHost())
        .onAppear { groups.open(key) }
        .onDisappear { groups.close() }
        .alert("改群組名稱".tr, isPresented: $renaming) {
            TextField("群組名稱".tr, text: $newName)
            Button("儲存".tr) { if let g { Task { await groups.rename(g, newName) } } }
            Button("取消".tr, role: .cancel) {}
        }
        .confirmationDialog("退出群組？".tr, isPresented: $leaving, titleVisibility: .visible) {
            Button("退出群組".tr, role: .destructive) { if let g { Task { await groups.leave(g); onBack() } } }
            Button("取消".tr, role: .cancel) {}
        } message: { Text("退出後就看不到這個群組的新訊息；手機上的聊天記錄會刪掉。".tr) }
        .confirmationDialog("傳送你目前的位置給群組？".tr, isPresented: $askLocation, titleVisibility: .visible) {
            Button("傳送位置".tr) {
                guard let g else { return }
                sendingLocation = true
                Task { await groups.sendLocation(g); sendingLocation = false }
            }
            Button("取消".tr, role: .cancel) {}
        } message: { Text("只傳這一次的位置（不會持續分享）。".tr) }
        // 被移出或群組沒了：先收掉打開的表單（不然會剩一張空白頁），再離開聊天
        .onChange(of: g != nil) { exists in
            if !exists { chatSheet = nil; renaming = false; DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { onBack() } }
        }
        .sheet(item: $chatSheet) { sh in
            if let g {
                switch sh {
                case .add: PickFriendsSheet(group: g)
                case .members: GroupMembersSheet(key: g.key) { chatSheet = nil; DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { chatSheet = .add } }
                }
            }
        }
    }

    /// 一則（前面可能有日期分隔）；同一個人 3 分鐘內連續的只在第一則顯示頭貼、名字（TalkCore 的 newDay、firstInRun）。
    @ViewBuilder private func msgCell(_ list: [TalkGroups.Msg], _ i: Int, me: String?, base: String?) -> some View {
        let m = list[i]
        let prev: TalkGroups.Msg? = i > 0 ? list[i - 1] : nil
        VStack(spacing: 0) {
            if groups.fmt.doNewDay(prev: prev, m: m) { dayDivider(m.at) }
            row(m, mine: m.from == me, base: base, first: ChatFormat.companion.firstInRun(prev: prev, m: m), me: me)
        }
    }

    /// 日期分隔：今天、昨天、11/28（週五）（TalkCore 的 dayLabel；星期幾照介面語言）。
    private func dayDivider(_ at: Int64) -> some View {
        let label = groups.fmt.dayLabel(at: at, now: TalkGroups.nowMs) { i in
            // TalkCore：0 = 週一 … 6 = 週日；Calendar 的 shortWeekdaySymbols 從週日開始
            let f = DateFormatter(); f.locale = Fmt.locale
            return f.shortWeekdaySymbols[(Int(truncating: i) + 1) % 7]
        }
        return Text(label).font(.labelSmall).foregroundStyle(Brand.textMuted)
            .padding(.horizontal, 10).padding(.vertical, 3)
            .background(Capsule().fill(Brand.surfaceHigh))
            .frame(maxWidth: .infinity).padding(.vertical, 6)
    }

    /// 一則訊息（像通訊軟體）：別人的在左邊，頭貼＋名字（群組才有名字）＋泡泡，時間在泡泡右下；
    /// 自己的在右邊，時間在泡泡左下。同一個人連續的只在第一則顯示頭貼、名字。
    @ViewBuilder private func row(_ m: TalkGroups.Msg, mine: Bool, base: String?, first: Bool, me: String?) -> some View {
        let g = groups.group(key)
        let who = g.map { groups.fmt.sender(g: $0, m: m, me: me) } ?? m.name
        let time = Text(groups.fmt.clock(at: m.at)).font(.labelSmall).foregroundStyle(Brand.textFaint)
        switch m.kind {
        case "text", "sticker", "location":
            if mine {
                HStack(alignment: .bottom, spacing: 6) {
                    Spacer(minLength: 64)
                    time
                    content(m, mine: true)
                }
                .padding(.top, first ? 6 : 2)
            } else {
                HStack(alignment: .top, spacing: 8) {
                    if first { TalkAvatar(name: m.name, size: 36, base: base, id: m.from) } else { Color.clear.frame(width: 36, height: 1) }
                    VStack(alignment: .leading, spacing: 2) {
                        if first && g?.isDM != true { Text(who).font(.labelSmall).foregroundStyle(Brand.textMuted).padding(.leading, 2) }
                        HStack(alignment: .bottom, spacing: 6) {
                            content(m, mine: false)
                            time
                        }
                    }
                    Spacer(minLength: 24)
                }
                .padding(.top, first ? 6 : 2)
            }
        case "call":
            VStack(spacing: 6) {
                Label("{0} 開了群組通話".trf(mine ? "我".tr : who), systemImage: "phone.fill").font(.labelMedium).foregroundStyle(Brand.textMuted)
                if !talk.connected, let room = m.room, let code = m.code, let base,
                   TalkGroups.nowMs - m.at < 3 * 3600 * 1000 {
                    Button("加入通話".tr) { RemoteTalk.shared.joinGroupCall(base: base, room: room, code: code); TalkPage.shared.presented = true }
                        .font(.labelLarge).tint(Brand.success)
                }
            }
            .frame(maxWidth: .infinity).padding(.vertical, 4)
        default:
            Text(g.flatMap { groups.fmt.systemText(g: $0, m: m, me: me) } ?? "").font(.labelMedium).foregroundStyle(Brand.textFaint)
                .multilineTextAlignment(.center).frame(maxWidth: .infinity).padding(.vertical, 2)
        }
    }

    private func memberLine(_ g: TalkGroups.Group) -> String {
        let me = TalkStore.identity(g.base)?.id
        let names = g.members.map { groups.fmt.memberName(g: g, m: $0, me: me) }.joined(separator: "、")
        let inv = g.invited.map(\.name)
        return inv.isEmpty ? names : names + "　" + "邀請中：".tr + inv.joined(separator: "、")
    }

    /// 一對一：標題是對方的名字（有暱稱用暱稱）；TalkCore 的 title。
    private func title(_ g: TalkGroups.Group, _ me: String?) -> String { groups.fmt.title(g: g, me: me) }

    private func friend(_ g: TalkGroups.Group, _ me: String?) -> TalkStore.Contact? {
        guard let o = g.members.first(where: { $0.id != me }) else { return nil }
        return TalkStore.shared.contacts.first { $0.id == o.id && $0.base == g.base }
    }

    @ViewBuilder private func content(_ m: TalkGroups.Msg, mine: Bool) -> some View {
        switch m.kind {
        case "sticker":
            Text(m.sticker?.replacingOccurrences(of: "e:", with: "") ?? "").font(.system(size: 64))
        case "location":
            if let lat = m.lat?.doubleValue, let lon = m.lon?.doubleValue {
                Button {
                    let item = MKMapItem(placemark: MKPlacemark(coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lon)))
                    item.name = m.place
                    item.openInMaps()
                } label: {
                    VStack(alignment: .leading, spacing: 0) {
                        Map(coordinateRegion: .constant(MKCoordinateRegion(center: CLLocationCoordinate2D(latitude: lat, longitude: lon),
                                                                           latitudinalMeters: 600, longitudinalMeters: 600)),
                            annotationItems: [Pin(lat: lat, lon: lon)]) { p in MapMarker(coordinate: p.coord) }
                            .frame(width: 220, height: 130).allowsHitTesting(false)
                        Label(m.place ?? String(format: "%.5f, %.5f", lat, lon), systemImage: "mappin.and.ellipse")
                            .font(.labelMedium).foregroundStyle(Brand.text).lineLimit(2).padding(8)
                    }
                    .background(Brand.surface).clipShape(RoundedRectangle(cornerRadius: 14))
                    .overlay(RoundedRectangle(cornerRadius: 14).stroke(Brand.outline, lineWidth: 1))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("位置：{0}".trf(m.place ?? ""))
            }
        default:
            VStack(alignment: mine ? .trailing : .leading, spacing: 2) {
                Text(mine ? (m.text ?? "") : (m.translated ?? m.text ?? "")).font(.bodyLarge).foregroundStyle(Brand.text)
                if !mine, let t = m.translated, t != m.text { Text(m.text ?? "").font(.bodySmall).foregroundStyle(Brand.textMuted) }
            }
            .padding(.horizontal, 12).padding(.vertical, 9)
            .background(RoundedRectangle(cornerRadius: 16).fill(mine ? AnyShapeStyle(Brand.accentSoft) : AnyShapeStyle(Brand.surface)))
            .contextMenu {
                Button { UIPasteboard.general.string = [m.text ?? "", m.translated ?? ""].filter { !$0.isEmpty }.joined(separator: "\n") } label: {
                    Label("複製".tr, systemImage: "doc.on.doc")
                }
            }
        }
    }

    private struct Pin: Identifiable {
        let lat: Double, lon: Double
        var id: String { "\(lat),\(lon)" }
        var coord: CLLocationCoordinate2D { CLLocationCoordinate2D(latitude: lat, longitude: lon) }
    }

    @ViewBuilder private func composer(_ g: TalkGroups.Group?) -> some View {
        VStack(spacing: 6) {
            if stickers, let g {
                LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 6), spacing: 8) {
                    ForEach(TalkGroups.stickers, id: \.self) { s in
                        Button { Task { await groups.send(g, ["kind": "sticker", "sticker": "e:" + s]) }; stickers = false } label: {
                            Text(s).font(.system(size: 34))
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.vertical, 6)
            }
            HStack(spacing: 8) {
                Button { stickers.toggle() } label: {
                    Image(systemName: "face.smiling").font(.system(size: 22)).foregroundStyle(stickers ? Brand.cyan : Brand.textMuted)
                }
                .buttonStyle(.plain).accessibilityLabel("貼圖".tr)
                Button { askLocation = true } label: {
                    Image(systemName: sendingLocation ? "location.circle" : "location.fill").font(.system(size: 20)).foregroundStyle(Brand.textMuted)
                }
                .buttonStyle(.plain).disabled(sendingLocation).accessibilityLabel("傳位置".tr)
                TextField("打字…".tr, text: $text, axis: .vertical).lineLimit(1...4).textFieldStyle(.roundedBorder)
                Button {
                    let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
                    guard let g, !t.isEmpty else { return }
                    text = ""
                    Task { await groups.send(g, ["kind": "text", "text": t]) }
                } label: {
                    Image(systemName: "arrow.up.circle.fill").font(.system(size: 30)).foregroundStyle(text.isEmpty ? Brand.textFaint : Brand.cyan)
                }
                .buttonStyle(.plain).disabled(text.trimmingCharacters(in: .whitespaces).isEmpty).accessibilityLabel("送出".tr)
            }
        }
        .pageColumn()
        .padding(.vertical, 8)
        .background(Brand.surface.opacity(0.95))
    }
}


/// 群組成員名單：頭貼、名字（暱稱／我）、語言、ID、建立者；邀請中的人。建立者可以移出成員、收回邀請。
struct GroupMembersSheet: View {
    let key: String
    let onAdd: () -> Void
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var groups = TalkGroups.shared
    @State private var confirm: (id: String, name: String, invited: Bool)?

    var body: some View {
        let g = groups.group(key)
        let me = g.flatMap { TalkStore.identity($0.base)?.id }
        let owner = g?.owner == me
        NavigationStack {
            List {
                if let g {
                    Section("成員（{0}/6）".trf(g.members.count + g.invited.count)) {
                        ForEach(g.members) { m in row(g, m, me: me, owner: owner, invited: false) }
                    }
                    if case let inv = g.invited, !inv.isEmpty {
                        Section("邀請中：".tr.trimmingCharacters(in: CharacterSet(charactersIn: "：: "))) {
                            ForEach(inv) { m in row(g, m, me: me, owner: owner, invited: true) }
                        }
                    }
                    Section {
                        if !owner { Text("只有建立群組的人可以移出成員。".tr).font(.footnote).foregroundStyle(.secondary) }
                        if g.members.count + g.invited.count < 6 {
                            Button { onAdd() } label: { Label("加人".tr, systemImage: "person.badge.plus") }
                        }
                    }
                }
            }
            .navigationTitle("成員".tr).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成".tr) { dismiss() } } }
            .confirmationDialog(confirm.map { $0.invited ? "收回給 {0} 的邀請？".trf($0.name) : "把 {0} 移出群組？".trf($0.name) } ?? "",
                                isPresented: Binding(get: { confirm != nil }, set: { if !$0 { confirm = nil } }), titleVisibility: .visible) {
                Button(confirm?.invited == true ? "收回邀請".tr : "移出".tr, role: .destructive) {
                    if let c = confirm, let g { Task { await groups.remove(g, member: c.id) } }
                    confirm = nil
                }
                Button("取消".tr, role: .cancel) { confirm = nil }
            }
        }
    }

    private func row(_ g: TalkGroups.Group, _ m: TalkGroups.Member, me: String?, owner: Bool, invited: Bool) -> some View {
        let name = m.id == me ? "我".tr : TalkProfile.shared.display(base: g.base, id: m.id, name: m.name)
        return HStack(spacing: 10) {
            TalkAvatar(name: m.name, size: 36, base: g.base, id: m.id, me: m.id == me)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(name).font(.body)
                    if m.id == g.owner {
                        Text("建立者".tr).font(.caption2).padding(.horizontal, 6).padding(.vertical, 1)
                            .background(Capsule().fill(Color.accentColor.opacity(0.15)))
                    }
                }
                Text(invited ? "等待對方接受".tr : [TranslateLangs.name(m.lang), m.uid].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.caption).foregroundStyle(.secondary)
            }
            Spacer()
            if owner && m.id != me {
                Button(invited ? "收回邀請".tr : "移出".tr) { confirm = (m.id, name, invited) }
                    .font(.caption).tint(.red).buttonStyle(.bordered)
            }
        }
    }
}

// MARK: - TalkCore 接到 Swift

/// TalkCore 的介面文字：key 是中文，查 App 的翻譯表。
final class AppTalkText: NSObject, TalkText {
    func t(key: String, args: KotlinArray<NSString>) -> String {
        var list: [String] = []
        for i in 0..<args.size { list.append((args.get(index: i) as String?) ?? "") }
        return I18n.format(I18n.tr(key), list)
    }
}

extension TalkGroup: @retroactive Identifiable {
    var isDM: Bool { dm }
}
extension TalkMember: @retroactive Identifiable {}
extension TalkInvite: @retroactive Identifiable {
    var key: String { base + "|" + id }
}
extension TalkMsg: @retroactive Identifiable {
    public var id: Int32 { seq }
    /// at 是毫秒
    var date: Date { Date(timeIntervalSince1970: Double(at) / 1000) }
}
