import MapKit
import NaturalLanguage
import PhotosUI
import SwiftUI
import TalkCore
#if canImport(Translation)
import Translation
#endif

/// 遠距對話的群組與一對一聊天（好友組成，最多 6 人）：打字、貼圖、傳位置、群組通話（不傳照片）。
/// 狀態、網路、存檔、未讀、翻譯流程都在共用的 TalkCore `ChatStore`（跟 Android 同一份）；
/// 這裡只是把它接到 SwiftUI（@Published）和 iOS 的平台功能（`IOSChat`：URLSession、檔案、NaturalLanguage、Apple 翻譯）。
@MainActor
final class TalkGroups: ObservableObject {
    static let shared = TalkGroups()

    typealias Member = TalkMember
    typealias Group = TalkGroup
    typealias Invite = TalkInvite
    typealias Msg = TalkMsg

    /// 內建貼圖（只傳代號）
    static let stickers: [String] = ChatStore.companion.STICKERS

    let store: ChatStore
    /// 聊天清單、聊天室的字（預覽、系統訊息、時間、日期分隔）：TalkCore 的 ChatFormat
    let fmt = ChatFormat(text: AppTalkText(), nickname: { base, id in MainActor.assumeIsolated { TalkProfile.shared.alias(base, id) } })
    private var st = ChatState(groups: [], msgs: [:], latest: [:], read: [:], invites: [])
    private var watchJob: Kotlinx_coroutines_coreJob?

    @Published private(set) var groups: [Group] = []
    @Published private(set) var invites: [Invite] = []
    @Published private(set) var msgs: [String: [Msg]] = [:]
    /// 主機上最新的序號（算未讀）
    @Published private(set) var serverSeq: [String: Int] = [:]
    @Published var error: String?
    /// 正在看的聊天室
    @Published private(set) var openKey: String?
    /// 等著用 Apple 翻譯翻的句子（GroupTranslateHost 拿去翻，翻好叫 done）
    @Published private(set) var toTranslate: [TranslateJob] = []

    /// target：nil＝翻成我的語言（myReading）；視訊字幕可以選別的字幕語言
    struct TranslateJob { let text: String; let src: String; var target: String? = nil; let done: (String?) -> Void }

    /// 群組（不含一對一聊天）
    var realGroups: [Group] { groups.filter { !$0.dm } }

    init() {
        IOSChat.migrate()
        store = ChatStore(p: IOSChat(), text: AppTalkText())
        store.load()
        store.loadAllLocal()
        if let s = store.state.value as? ChatState { apply(s) }
        // 狀態變了（背景執行緒）→ 切回主執行緒更新畫面
        watchJob = store.watch { [weak self] s in DispatchQueue.main.async { self?.apply(s) } }
    }

    private func apply(_ s: ChatState) {
        st = s
        if groups != s.groups { groups = s.groups }
        if invites != s.invites { invites = s.invites }
        if msgs != s.msgs { msgs = s.msgs }
        let latest = s.latest.mapValues { Int(truncating: $0) }
        if serverSeq != latest { serverSeq = latest }
        objectWillChange.send()   // 已讀變了也要重畫（未讀數）
    }

    func group(_ key: String) -> Group? { st.group(key: key) }
    func unread(_ key: String) -> Int { (group(key).map { Int(st.unread(g: $0)) } ?? 0) + ChatNotifications.shared.photoUnread(key) }
    var totalUnread: Int { Int(st.totalUnread()) + invites.count + groups.reduce(0) { $0 + ChatNotifications.shared.photoUnread($1.key) } }
    var groupUnread: Int { realGroups.reduce(0) { $0 + unread($1.key) } + invites.count }
    /// 跟這位好友的一對一聊天室
    func dm(with k: TalkStore.Contact) -> Group? { st.dmWith(base: k.base, friend: k.id) }
    /// 這個聊天室最後一則（清單的預覽、排序）。
    func lastMsg(_ g: Group) -> Msg? { st.lastMsg(g: g) }
    /// 聊天清單排序（最後一則新的在前）。
    var sortedChats: [Group] {
        // 置頂的排最上面（ChatPrefs，存在手機）
        ChatFormat.companion.sorted(groups: groups, pinned: ChatPrefs.shared.pinned) { [msgs] g in (msgs[g.key]?.last?.at).map { KotlinLong(value: $0) } }
    }
    /// 毫秒（TalkCore 的時間）。
    static var nowMs: Int64 { Int64(Date().timeIntervalSince1970 * 1000) }

    /// 主機回的 JSON（RemoteTalk.http 解成字典了）→ 文字。
    static func json(_ o: Any) -> String {
        (try? JSONSerialization.data(withJSONObject: o)).flatMap { String(data: $0, encoding: .utf8) } ?? "{}"
    }

    /// TalkCore 丟出來的錯誤 → 畫面上的字（ChatError 的訊息本來就是介面文字）。
    private func fail(_ e: Error) {
        let m = (e as NSError).userInfo[NSLocalizedDescriptionKey] as? String ?? e.localizedDescription
        error = m
    }

    // MARK: 清單、上線回報

    func refresh() async { do { try await store.refresh() } catch { fail(error) } }
    /// 清單畫面用：沒打開的聊天室有新的就拉下來（不算已讀；別人的字照樣翻）。
    func sync() async { do { try await store.sync() } catch { fail(error) } }
    /// 上線回報（邀請、最新序號；有新聊天室就重拿清單）。
    func onPresence(base: String, presence j: [String: Any]) { store.onPresence(base: base, presence: Self.json(j)) }

    // MARK: 建立、邀請、管理

    func create(name: String, members: [TalkStore.Contact]) async -> Group? {
        guard let base = members.first?.base else { return nil }
        do { return try await store.create(base: base, name: name, members: members.map(\.id)) } catch { fail(error); return nil }
    }

    /// 接受／拒絕群組邀請；接受了就打開聊天室。
    func answer(_ i: Invite, accept: Bool) async {
        do { if let g = try await store.answer(inv: i, accept: accept) { GroupPage.shared.openKey = g.key } } catch { fail(error) }
    }

    /// 打開跟好友的一對一聊天（主機上同一對好友固定一間）。
    func openDM(_ k: TalkStore.Contact) async {
        if let g = dm(with: k) { GroupPage.shared.openKey = g.key; return }
        do { GroupPage.shared.openKey = try await store.openDm(base: k.base, friend: k.id).key }
        catch { fail(error); RemoteTalk.shared.error = self.error }
    }

    func add(_ g: Group, _ members: [TalkStore.Contact]) async { do { try await store.add(g: g, members: members.map(\.id)) } catch { fail(error) } }
    func rename(_ g: Group, _ name: String) async { do { try await store.rename(g: g, name: name) } catch { fail(error) } }
    /// 建立者移出成員，或收回還沒被接受的邀請。
    func remove(_ g: Group, member: String) async { do { try await store.remove(g: g, member: member) } catch { fail(error) } }
    /// 退出（手機上的記錄也刪掉）。
    func leave(_ g: Group) async { do { try await store.leave(g: g); if openKey == g.key { openKey = nil } } catch { fail(error) } }

    // MARK: 送出

    /// 打字（TalkCore 會帶上打的字的語言）。
    func sendText(_ g: Group, _ t: String) async { do { try await store.sendText(g: g, t: t) } catch { fail(error) } }
    func recall(_ group: Group, seq: Int32? = nil, photo: String? = nil) async {
        do {
            try await store.recall(g: group, seq: seq.map { KotlinInt(int: $0) }, photo: photo)
        } catch { fail(error) }
    }
    /// 長按訊息按表情（emoji 空字串 = 取消）。
    func react(_ g: Group, seq: Int32, emoji: String) async { do { try await store.react(g: g, seq: seq, emoji: emoji) } catch { fail(error) } }
    func sendSticker(_ g: Group, _ emoji: String) async { do { try await store.sendSticker(g: g, emoji: emoji) } catch { fail(error) } }
    /// 視訊邀請：對方的對話裡出現一則「邀請視訊」並收到通知（我先開視訊時送）。
    func sendVideoInvite(_ g: Group) async { do { try await store.sendVideoInvite(g: g) } catch { fail(error) } }
    /// 視訊結束：邀請卡改「已結束」（有人加入過）或「已取消」（1.1.423）。主機只收第一則；舊主機失敗只記 log，不打擾使用者。
    func sendVideoEnd(_ g: Group, connected: Bool) async {
        do { try await store.sendVideoEnd(g: g, connected: connected) }
        catch { DirectLog.log("video end failed: \(error.localizedDescription)") }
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
        do {
            try await store.sendLocation(g: g, lat: loc.coordinate.latitude, lon: loc.coordinate.longitude,
                                         acc: Int32(max(0, loc.horizontalAccuracy)), place: place)
        } catch { fail(error) }
    }

    /// 聊天直連送不出的「當下位置」改經主機送（1.1.424）；回成功與否，失敗不跳錯誤（那一列照舊顯示送不出、可重試）
    func sendLocationViaHost(_ g: Group, lat: Double, lon: Double, acc: Double, place: String?) async -> Bool {
        do {
            try await store.sendLocation(g: g, lat: lat, lon: lon, acc: Int32(max(0, min(acc, Double(Int32.max)))), place: place)
            return true
        } catch { DirectLog.log("location via host failed: \(error.localizedDescription)"); return false }
    }

    /// 群組通話：開房、讓其他人都響，自己進通話畫面。
    func call(_ g: Group) async {
        do {
            let s = try await store.startCall(g: g)
            let j = (try? JSONSerialization.jsonObject(with: Data(s.utf8))) as? [String: Any] ?? [:]
            RemoteTalk.shared.enterGroupCall(base: g.base, j, name: g.name)
            TalkPage.shared.presented = true
        } catch { fail(error) }
    }

    // MARK: 聊天室

    /// 打開（長輪詢、打開＝已讀、補翻譯）：TalkCore 的 open。
    func open(_ key: String) {
        guard let g = group(key) else { return }
        openKey = key
        store.open(g: g)
        ChatNotifications.shared.clearDelivered(chatKey: key)
    }

    func close() { store.close(); openKey = nil }

    // MARK: 翻譯佇列（Apple 翻譯要在 SwiftUI 的 .translationTask 裡做）

    func enqueueTranslation(_ job: TranslateJob) {
        var j = job
        if j.target == nil { j.target = RemoteTalk.shared.myReading }
        toTranslate.append(j)
    }

    /// 視訊字幕：翻成指定的字幕語言（iOS 18 以上 Apple 翻譯；以下或模擬器 → nil，顯示原文）
    nonisolated func translate(text: String, src: String, target: String, done: @escaping (String?) -> Void) {
        guard #available(iOS 18.0, *) else { done(nil); return }
        #if targetEnvironment(simulator)
        done(nil); return
        #endif
        let from = src == "zh" ? "zh-Hant" : src
        let to = target == "zh" ? "zh-Hant" : target
        DispatchQueue.main.async {
            TalkGroups.shared.enqueueTranslation(.init(text: text, src: from, target: to, done: done))
        }
    }

    func takeTranslations() -> [TranslateJob] {
        guard !toTranslate.isEmpty else { return [] }
        defer { toTranslate = [] }
        return toTranslate
    }

    /// 打的字可能跟對方設定的「說的」語言不一樣：先偵測這段字的語言（NaturalLanguage），偵測不出來回 fallback。
    nonisolated static func textLanguage(_ text: String, fallback: String) -> String {
        let r = NLLanguageRecognizer()
        r.processString(text)
        guard let (lang, p) = r.languageHypotheses(withMaximum: 1).first, p >= 0.6 || text.count >= 12 else { return fallback }
        switch lang {
        case .traditionalChinese: return "zh-Hant"
        case .simplifiedChinese: return "zh-Hans"
        default: return lang.rawValue
        }
    }

    /// 送出的 lang（RemoteTalk 通話中打字用）：偵測用 NaturalLanguage，規則是 TalkCore 的 LangRules。
    nonisolated static func sendLang(_ text: String, mine: String) -> String {
        LangRules.shared.sendLang(text: text, detected: IOSChat.detectCode(text), mine: mine, mineCode: LangRules.shared.cleanDetected(tag: mine))
    }
}

/// TalkCore 的 ChatPlatform（iOS）：通話身分、網路、聊天記錄檔、已讀、語言偵測、Apple 翻譯。
/// TalkCore 可能在背景執行緒叫這些；碰到主執行緒的東西就切過去。
final class IOSChat: NSObject, ChatPlatform {
    private static func onMain<T>(_ f: @MainActor () -> T) -> T {
        if Thread.isMainThread { return MainActor.assumeIsolated { f() } }
        return DispatchQueue.main.sync { MainActor.assumeIsolated { f() } }
    }
    private let d = UserDefaults.standard
    private static let groupsKey = "talk_groups_v2", readPrefix = "talk_group_read:"

    private static var dir: URL {
        let u = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("talk_groups", isDirectory: true)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }
    static func file(_ key: String) -> URL {
        var h: UInt32 = 5381
        for b in key.utf8 { h = (h &* 33) ^ UInt32(b) }
        return dir.appendingPathComponent(String(h, radix: 16) + ".json")
    }

    /// 1.1.265 以前：清單存 Swift 格式（Data）、鍵是 id@base → TalkCore 的格式與鍵（base|id），聊天記錄檔和已讀跟著搬（只做一次）。
    static func migrate() {
        let d = UserDefaults.standard
        guard d.string(forKey: groupsKey) == nil else { return }
        let proto = TalkProtocol.shared
        let list = d.data(forKey: "talk_groups").flatMap { String(data: $0, encoding: .utf8) }.map { proto.loadGroups(text: $0) } ?? []
        for g in list {
            let old = "\(g.id)@\(g.base)"
            let of = file(old), nf = file(g.key)
            if FileManager.default.fileExists(atPath: of.path), !FileManager.default.fileExists(atPath: nf.path) { try? FileManager.default.moveItem(at: of, to: nf) }
            let r = d.integer(forKey: readPrefix + old)
            if r > 0 { d.set(r, forKey: readPrefix + g.key) }
        }
        d.set(proto.saveGroups(list: list), forKey: groupsKey)
    }

    /// NaturalLanguage 偵測 → 語言代碼（先過 LangRules.cleanDetected）；太短、不確定 → nil。
    static func detectCode(_ text: String) -> String? {
        let r = NLLanguageRecognizer()
        r.processString(text)
        guard let (lang, p) = r.languageHypotheses(withMaximum: 1).first, p >= 0.6 || text.count >= 12 else { return nil }
        return LangRules.shared.cleanDetected(tag: lang.rawValue)
    }

    func bases() -> [String] { Self.onMain { TalkStore.bases } }
    func token(base: String) -> String? { Self.onMain { TalkStore.identity(base)?.token } }
    func myId(base: String) -> String? { Self.onMain { TalkStore.identity(base)?.id } }
    func myName() -> String { Self.onMain { RemoteTalk.myName } }
    func mySpeak() -> String { Self.onMain { TranslateLangs.source } }
    func codeOf(lang: String) -> String? { LangRules.shared.cleanDetected(tag: lang) }

    func http(method: String, url: String, body: String?, token: String, readMs: Int32, done: @escaping (KotlinInt, String) -> Void) {
        guard let u = URL(string: url) else { done(-1, "連線失敗".tr); return }
        var r = URLRequest(url: u, timeoutInterval: Double(readMs) / 1000 + 5)
        r.httpMethod = method
        r.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        r.setValue(token, forHTTPHeaderField: "X-Contact-Token")
        if let body { r.httpBody = Data(body.utf8) }
        URLSession.shared.dataTask(with: r) { data, resp, err in
            if let err { done(-1, err.localizedDescription); return }
            done(KotlinInt(int: Int32((resp as? HTTPURLResponse)?.statusCode ?? -1)), data.flatMap { String(data: $0, encoding: .utf8) } ?? "")
        }.resume()
    }

    func readMsgs(key: String) -> String? { try? String(contentsOf: Self.file(key), encoding: .utf8) }
    func writeMsgs(key: String, text: String) { try? text.write(to: Self.file(key), atomically: true, encoding: .utf8) }
    func deleteMsgs(key: String) { try? FileManager.default.removeItem(at: Self.file(key)) }

    func readMarks() -> [String: KotlinInt] {
        var out: [String: KotlinInt] = [:]
        for (k, v) in d.dictionaryRepresentation() where k.hasPrefix(Self.readPrefix) {
            if let n = v as? Int { out[String(k.dropFirst(Self.readPrefix.count))] = KotlinInt(int: Int32(n)) }
        }
        return out
    }
    func saveReadMark(key: String, seq: Int32) { d.set(Int(seq), forKey: Self.readPrefix + key) }
    func readGroups() -> String? { d.string(forKey: Self.groupsKey) }
    func writeGroups(text: String) { d.set(text, forKey: Self.groupsKey) }

    func detect(text: String, done: @escaping (String?) -> Void) { done(Self.detectCode(text)) }

    /// Apple 翻譯（iOS 18 以上）要在 SwiftUI 的 .translationTask 裡做：排進 TalkGroups 的佇列，GroupTranslateHost 翻好叫 done。
    func translate(text: String, src: String, done: @escaping (String?) -> Void) {
        guard #available(iOS 18.0, *) else { done(nil); return }
        #if targetEnvironment(simulator)
        done(nil); return   // 模擬器沒有 Apple 翻譯，每次都會跳「不支援」的系統視窗擋住畫面
        #endif
        let from = src == "zh" ? "zh-Hant" : src
        DispatchQueue.main.async {
            let reading = RemoteTalk.shared.myReading
            let prepared = ChatSlang.shared.forTranslation(text: text, sourceLanguage: src)
            TalkGroups.shared.enqueueTranslation(.init(text: prepared, src: from) { out in
                done(out.map { TranslateFixes.apply($0, lang: reading) })
            })
        }
    }

    func log(message: String) { NSLog("[TalkCore] \(message)") }
}

/// 聊天訊息翻成自己的語言（iOS 18 以上 Apple 翻譯；同一個來源語言一起翻）。只掛一個，在 App 最外層（DylanApp）：
/// 掛兩個的話兩個都會開翻譯 session，被蓋住的那個跳出的系統視窗看不到卻會吃掉點擊。
struct GroupTranslateHost: View {
    @ObservedObject private var groups = TalkGroups.shared
    var body: some View {
        if #available(iOS 18.0, *) { Worker(groups: groups) } else { Color.clear }
    }

    @available(iOS 18.0, *)
    private struct Worker: View {
        @ObservedObject var groups: TalkGroups
        @State private var config: TranslationSession.Configuration?
        @State private var waiting: [TalkGroups.TranslateJob] = []
        @State private var source = ""
        @State private var target = ""
        var body: some View {
            Color.clear
                .onReceive(groups.$toTranslate) { q in
                    guard !q.isEmpty else { return }
                    // @Published 在值寫入「之前」就通知：等這一輪跑完再拿
                    DispatchQueue.main.async {
                        waiting += groups.takeTranslations()
                        if config == nil { pick() }
                    }
                }
                // 同一個來源語言的 session 一直用；換語言才換
                .translationTask(config) { session in
                    let src = source, to = target
                    func mine(_ j: TalkGroups.TranslateJob) -> Bool { j.src == src && j.target == to }
                    while !Task.isCancelled {
                        let batch = waiting.filter(mine)
                        waiting.removeAll(where: mine)
                        for it in batch { it.done((try? await session.translate(it.text))?.targetText) }
                        if waiting.contains(where: { !mine($0) }) { pick(force: true); return }
                        try? await Task.sleep(nanoseconds: 300_000_000)
                    }
                }
        }
        private func pick(force: Bool = false) {
            guard force || config == nil, let f = waiting.first else { return }
            source = f.src
            target = f.target ?? ""
            config = TranslationSession.Configuration(source: Locale.Language(identifier: source),
                                                      target: Locale.Language(identifier: target))
        }
    }
}

/// 打開群組聊天室（RootView 推一頁）。
@MainActor
final class GroupPage: ObservableObject {
    static let shared = GroupPage()
    @Published var openKey: String?
    /// 點通知要開的聊天室。iPad 可以開好幾個視窗（每個視窗一個 RootView）：不清成 nil，
    /// 用流水號讓每個視窗各自開一次（原本第一個視窗開完就清掉，前面那個視窗收不到 → 點了沒反應）。
    @Published var notification: (serial: Int, key: String)?
    private var notificationSerial = 0
    func openFromNotification(_ key: String) {
        notificationSerial += 1
        notification = (notificationSerial, key)
    }
    @Published var photoGroup: String?
    /// CallKit 接了視訊邀請：這個聊天室一開、直連通了就自動加入視訊
    @Published var autoJoinVideo: String?
    @Published var photoID: String?
    static let prefix = "__group__:"
}

// MARK: - 聊天清單（遠距對話 → 聊天）

/// 「聊天」分頁（像通訊軟體的聊天清單，照 Android `ChatsTab`）：一對一和群組都在這裡，照最後一則的時間排；
/// 每列頭貼、名字、最後一則（翻好的）、時間、未讀數。上面是群組邀請卡；「＋ 建立群組」在頁面下面。
struct ChatsTab: View {
    @ObservedObject private var groups = TalkGroups.shared
    @ObservedObject private var store = TalkStore.shared
    @ObservedObject private var profiles = TalkProfile.shared
    @ObservedObject private var prefs = ChatPrefs.shared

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
                        if prefs.pinned.contains(g.key) { Text(" 📌").font(.labelMedium) }
                        if prefs.muted.contains(g.key) { Text(" 🔕").font(.labelMedium) }
                    }
                    Text(last.map { groups.fmt.preview(g: g, m: $0, me: me) } ?? (g.isDM ? "開始聊天".tr : "{0} 人".trf(g.members.count)))
                        .font(.bodyMedium).foregroundStyle(unread > 0 ? Brand.text : Brand.textMuted).lineLimit(1)
                }
                Spacer(minLength: 8)
                VStack(alignment: .trailing, spacing: 4) {
                    Text(last.map { groups.fmt.listTime(at: $0.at, now: TalkGroups.nowMs) } ?? " ").font(.labelSmall).foregroundStyle(Brand.textFaint)
                    if unread > 0 {
                        Text(unread > 99 ? "99+" : "\(unread)").font(.system(size: 11, weight: .bold)).foregroundStyle(.white)
                            .padding(.horizontal, 6).frame(minWidth: 22, minHeight: 22)
                            .background(Capsule().fill(prefs.muted.contains(g.key) ? Brand.textFaint : Brand.error))   // 靜音的未讀數變灰
                    } else { Color.clear.frame(width: 1, height: 22) }
                }
            }
            .padding(.vertical, 10).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        // 長按：置頂／取消置頂、關閉通知／開啟通知（存在手機，不上主機）
        .contextMenu {
            Button { prefs.togglePin(g.key) } label: {
                Label(prefs.pinned.contains(g.key) ? "取消置頂".tr : "置頂".tr, systemImage: prefs.pinned.contains(g.key) ? "pin.slash" : "pin")
            }
            Button { prefs.toggleMute(g.key) } label: {
                Label(prefs.muted.contains(g.key) ? "開啟通知".tr : "關閉通知".tr, systemImage: prefs.muted.contains(g.key) ? "bell" : "bell.slash")
            }
        }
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
    @ObservedObject private var outbox = ChatOutbox.shared
    @ObservedObject private var notificationPage = GroupPage.shared
    @State private var text = ""
    @State private var stickers = false
    @State private var plusOpen = false
    @State private var exporting = false
    @State private var direct: ChatDirect?
    @Environment(\.scenePhase) private var scenePhase
    @State private var renaming = false
    @State private var newName = ""
    enum ChatSheet: String, Identifiable { case add, members; var id: String { rawValue } }
    @State private var chatSheet: ChatSheet?
    @State private var leaving = false
    // 聊天加強：回覆、搜尋、照片與位置、AI 整理、語音訊息
    @State private var replyTo: TalkGroups.Msg?
    @State private var searching = false
    @State private var query = ""
    @State private var hit = 0
    @State private var wall = false
    @State private var summaryOpen = false
    @State private var summary: String?
    @State private var summaryError: String?
    @StateObject private var voice = VoiceNote()
    @ObservedObject private var jump = ChatJump.shared
    @ObservedObject private var prefs = ChatPrefs.shared

    var body: some View {
        let g = groups.group(key)
        let me = g.flatMap { TalkStore.identity($0.base)?.id }
        VStack(spacing: 0) {
            TopBar(title: g.map { title($0, me) } ?? "群組".tr, onBack: onBack) {
                if let g {
                    HStack(spacing: 10) {
                        if g.isDM {
                            // 一對一：直接打給對方
                            if let k = friend(g, me) {
                                IconCircle(systemImage: "phone.fill", label: "撥打".tr, tint: Brand.success) { talk.call(k); TalkPage.shared.presented = true }
                                    .disabled(talk.connected || talk.busy)
                            }
                        } else {
                            IconCircle(systemImage: "phone.fill", label: "群組通話".tr, tint: Brand.success) { Task { await groups.call(g) } }
                                .disabled(talk.connected || talk.busy)
                        }
                        IconCircle(systemImage: "magnifyingglass", label: "搜尋".tr, tint: Brand.cyan) {
                            searching.toggle(); if !searching { query = ""; jump.highlight = nil }
                        }
                        Menu {
                            Button { wall = true } label: { Label("照片與位置".tr, systemImage: "photo.on.rectangle") }
                            Button { runSummary(g, me) } label: { Label("AI 整理重點".tr, systemImage: "sparkles") }
                            if !g.isDM {
                                Button { chatSheet = .members } label: { Label("成員".tr, systemImage: "person.2") }
                                Button { newName = g.name; renaming = true } label: { Label("改群組名稱".tr, systemImage: "pencil") }
                                if g.members.count + g.invited.count < 6 { Button { chatSheet = .add } label: { Label("加人".tr, systemImage: "person.badge.plus") } }
                                Button(role: .destructive) { leaving = true } label: { Label("退出群組".tr, systemImage: "rectangle.portrait.and.arrow.right") }
                            }
                        } label: { MoreActionsIcon() }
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
            if searching { searchBar(groups.msgs[key] ?? []) }
            let all = groups.msgs[key] ?? []
            let hidden = outbox.hidden[key] ?? []
            let list = all.filter { msg in
                msg.kind != "recall" && msg.kind != "videoend" && !hidden.contains("m:\(msg.seq)") &&
                    !(msg.from == me && msg.client.map { hidden.contains("q:" + $0) } == true)
            }
            if let direct {
                ChatTimelineRows(direct: direct, messages: list, group: g, key: key,
                    message: { i, l in AnyView(msgCell(list, i, me: me, base: g?.base, layout: l)) }, me: me,
                    targetPhoto: notificationPage.photoGroup == key ? notificationPage.photoID : nil)
            } else {
                let layout = ChatFormat.companion.layout(rows: list.map { ChatFormat.RowSpot(from: $0.from, at: $0.at, system: $0.system) })
                ScrollViewReader { proxy in
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 0) {
                            ForEach(list.indices, id: \.self) { msgCell(list, $0, me: me, base: g?.base, layout: layout[$0]).id("m:\(list[$0].seq)") }
                        }.pageColumn()
                    }
                    .onChange(of: jump.target) { id in if let id { withAnimation { proxy.scrollTo(id, anchor: .center) }; jump.target = nil } }
                }
            }
            if let direct { ChatDirectControls(direct: direct) }
            composer(g)
        }
        // 聊天室底色蓋住首頁的裝飾背景（台灣點陣、梅花），字比較好讀（Android ChatTokens 不透明度 0.94）
        .background(ZStack { AppBackdrop(); Brand.backdrop.opacity(0.94) }.ignoresSafeArea())
        .onChange(of: groups.msgs[key] ?? []) { messages in
            direct?.syncPhotoRecalls(messages)
            outbox.compact(messages, group: key)
        }
        .onAppear { groups.open(key) }
        .onDisappear { direct?.stopWhenIdle(); groups.close() }
        .task(id: g?.key) {
            if direct?.localVideo != nil { direct?.stopWhenIdle() } else { direct?.stop() }
            ChatNotifications.shared.stopBackgroundPhoto(groupKey: key)
            direct = g.flatMap { ChatDirect.reclaim($0.key) ?? ChatDirect(group: $0) }
            direct?.syncPhotoRecalls(groups.msgs[key] ?? [])
            if scenePhase == .active { direct?.start() }
            if groups.openKey != key { groups.open(key) }
        }
        .onChange(of: talk.connected) { connected in if connected { direct?.leaveVideo("talk call connected") } }
        .onChange(of: talk.busy) { busy in if busy { direct?.leaveVideo("talk call starting") } }
        .onChange(of: scenePhase) { phase in
            if phase == .active {
                ChatNotifications.shared.stopBackgroundPhoto(groupKey: key)
                if let g, direct?.supported != true { direct = ChatDirect(group: g) }
                direct?.syncPhotoRecalls(groups.msgs[key] ?? [])
                direct?.start()
                if groups.openKey != key { groups.open(key) }
            } else if phase == .background {
                direct?.stopWhenIdle()
                if groups.openKey == key { groups.close() }
            }
        }
        .alert("改群組名稱".tr, isPresented: $renaming) {
            TextField("群組名稱".tr, text: $newName)
            Button("儲存".tr) { if let g { Task { await groups.rename(g, newName) } } }
            Button("取消".tr, role: .cancel) {}
        }
        .confirmationDialog("退出群組？".tr, isPresented: $leaving, titleVisibility: .visible) {
            Button("退出群組".tr, role: .destructive) { if let g { Task { await groups.leave(g); onBack() } } }
            Button("取消".tr, role: .cancel) {}
        } message: { Text("退出後就看不到這個群組的新訊息；手機上的聊天記錄會刪掉。".tr) }
        // 被移出或群組沒了：先收掉打開的表單（不然會剩一張空白頁），再離開聊天
        .onChange(of: g != nil) { exists in
            if !exists { chatSheet = nil; renaming = false; DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { onBack() } }
        }
        .sheet(isPresented: $wall) {
            if let direct { ChatMediaWall(direct: direct, messages: groups.msgs[key] ?? []) }
        }
        .sheet(isPresented: $summaryOpen) { ChatSummarySheet(result: summary, error: summaryError) }
        .sheet(isPresented: $plusOpen) {
            if let direct {
                ChatRoomPlus(direct: direct, dismiss: { plusOpen = false }, onVoice: { if !voice.on { voice.start() } },
                             onExport: { DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { exporting = true } })
            }
        }
        .sheet(isPresented: $exporting) {
            if let direct {
                ChatPhotoExport(direct: direct, photos: direct.photos.filter {
                    $0.sender != direct.id && $0.recalled != true && !(outbox.hidden[key]?.contains("p:" + $0.id) ?? false)
                })
            }
        }
        .onDisappear { voice.cancel(); jump.highlight = nil }
        .sheet(item: $chatSheet) { sh in
            if let g {
                switch sh {
                case .add: PickFriendsSheet(group: g)
                case .members: GroupMembersSheet(key: g.key) { chatSheet = nil; DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { chatSheet = .add } }
                }
            }
        }
    }

    /// 一則（前面可能有日期分隔）；排版（頭貼、名字、時間）照 TalkCore 的 ChatFormat.layout。
    /// 沒有 ⋮：長按是唯一的操作入口（表情、回覆、複製、唸出來、收回、刪除）。
    @ViewBuilder private func msgCell(_ list: [TalkGroups.Msg], _ i: Int, me: String?, base: String?, layout: ChatFormat.RowLayout) -> some View {
        let m = list[i]
        let prev: TalkGroups.Msg? = i > 0 ? list[i - 1] : nil
        VStack(spacing: 0) {
            if groups.fmt.doNewDay(prev: prev, m: m) { dayDivider(m.at) }
            row(m, mine: m.from == me, base: base, first: layout.first, showTime: layout.showTime, me: me,
                lastMine: list.last(where: { $0.from == me && $0.seq > 0 && $0.content })?.seq == m.seq)
        }
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(Color.yellow, lineWidth: 2)
            .opacity(jump.highlight == "m:\(m.seq)" ? 1 : 0).allowsHitTesting(false))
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
    @ViewBuilder private func row(_ m: TalkGroups.Msg, mine: Bool, base: String?, first: Bool, showTime: Bool, me: String?, lastMine: Bool) -> some View {
        let g = groups.group(key)
        let who = g.map { groups.fmt.sender(g: $0, m: m, me: me) } ?? m.name
        // 時間（＋自己最後一則的「已讀／N 人已讀」）貼著泡泡底邊；同一人同一分鐘連續的只在最後一則顯示
        let read = (mine && lastMine) ? g.flatMap { groups.fmt.readLabel(g: $0, m: m, me: me) } : nil
        let time = VStack(alignment: mine ? .trailing : .leading, spacing: 0) {
            if let read { Text(read).font(.labelSmall).foregroundStyle(Brand.cyan) }
            if showTime || read != nil { Text(groups.fmt.clock(at: m.at)).font(.labelSmall).foregroundStyle(Brand.textFaint) }
        }
        let reacts = g.map { ChatFormat.companion.reactions(g: $0, seq: m.seq).map { ($0.first as String? ?? "", Int(truncating: $0.second ?? 0)) } } ?? []
        let myReact = g.flatMap { ChatFormat.companion.myReaction(g: $0, seq: m.seq, me: me) }
        switch m.kind {
        case "text", "sticker", "location", "recalled", "voice":
            VStack(alignment: mine ? .trailing : .leading, spacing: 3) {
                if mine {
                    HStack(alignment: .bottom, spacing: 6) {
                        Spacer(minLength: 64)
                        time
                        bubble(m, mine: true, g: g, me: me)
                    }
                } else {
                    HStack(alignment: .top, spacing: 8) {
                        if first { TalkAvatar(name: m.name, size: 36, base: base, id: m.from) } else { Color.clear.frame(width: 36, height: 1) }
                        VStack(alignment: .leading, spacing: 2) {
                            if first && g?.isDM != true { Text(who).font(.labelSmall).foregroundStyle(Brand.textMuted).padding(.leading, 2) }
                            HStack(alignment: .bottom, spacing: 6) {
                                bubble(m, mine: false, g: g, me: me)
                                time
                            }
                        }
                        Spacer(minLength: 24)
                    }
                }
                if !reacts.isEmpty, let g {
                    ReactionCapsules(reactions: reacts, mine: myReact) { e in
                        Task { await groups.react(g, seq: m.seq, emoji: e == myReact ? "" : e) }
                    }
                    .padding(mine ? .trailing : .leading, mine ? 0 : 44)
                }
            }
            .frame(maxWidth: .infinity, alignment: mine ? .trailing : .leading)
            .padding(.top, first ? 8 : 2)
        case "video":
            // 視訊邀請（使用者 2026-12-07：視訊要求放進對話裡）：2 分鐘內對方的邀請可以直接按「加入視訊」
            HStack {
                if mine { Spacer(minLength: 64) }
                VStack(alignment: .leading, spacing: 6) {
                    // 結束或取消後標題後面加「・已結束／・已取消」，字變淡，不給加入（1.1.423，跟 Android 一樣）
                    let status = TalkGroups.shared.fmt.videoStatus(m: m)   // 已翻好
                    (Text("{0} 邀請視訊".trf(mine ? "我".tr : who)) + Text(status.map { "・" + $0 } ?? ""))
                        .font(.titleSmall).foregroundStyle(status == nil ? Brand.text : Brand.textMuted)
                    // 只在對方還開著視訊時給按鈕：7 秒內有收到 JoinVideo（對方取消、離開就收起來，跟 Android 一樣）；
                    // 剛收到邀請、連線還沒通的前 20 秒也先給
                    if !mine, status == nil, let direct, direct.localVideo == nil,
                       direct.invitedToVideo || (TalkGroups.nowMs - m.at < 20_000 && !direct.videoLinkOpen) {
                        Button("加入視訊".tr) { Task { await direct.joinVideo() } }
                            .font(.labelLarge).tint(Brand.cyan)
                    }
                }
                .padding(14)
                .background(RoundedRectangle(cornerRadius: 16).fill(Brand.cyan.opacity(0.14)))
                .overlay(RoundedRectangle(cornerRadius: 16).stroke(Brand.cyan.opacity(0.5), lineWidth: 1))
                .frame(maxWidth: 260, alignment: .leading)
                if !mine { Spacer(minLength: 24) }
            }
            .padding(.top, first ? 6 : 2)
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
        case "recalled":
            Text("已收回".tr).font(.bodySmall).foregroundStyle(Brand.textMuted)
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
        case "voice":
            // 語音訊息：🎤 語音 0:07 ▶ 唸出來＋文字＋翻譯
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Text("🎤 " + "語音".tr + " " + groups.fmt.duration(sec: m.dur)).font(.labelMedium).foregroundStyle(Brand.textMuted)
                    Button { speak(m, mine: mine) } label: {
                        Label("唸出來".tr, systemImage: "play.fill").font(.labelMedium)
                    }
                    .buttonStyle(.plain).foregroundStyle(Brand.cyan)
                }
                Text(mine ? (m.text ?? "") : (m.translated ?? m.text ?? "")).font(.bodyLarge).foregroundStyle(Brand.text)
                if !mine, let t = m.translated, t != m.text { Text(m.text ?? "").font(.bodySmall).foregroundStyle(Brand.textMuted) }
            }
            .padding(.horizontal, 12).padding(.vertical, 9)
            .background(RoundedRectangle(cornerRadius: 18).fill(mine ? AnyShapeStyle(Brand.accentSoft) : AnyShapeStyle(Brand.surface)))
        default:
            VStack(alignment: mine ? .trailing : .leading, spacing: 2) {
                Text(mine ? (m.text ?? "") : (m.translated ?? m.text ?? "")).font(.bodyLarge).foregroundStyle(Brand.text)
                if !mine, let t = m.translated, t != m.text { Text(m.text ?? "").font(.bodySmall).foregroundStyle(Brand.textMuted) }
            }
            .padding(.horizontal, 12).padding(.vertical, 9)
            .background(RoundedRectangle(cornerRadius: 18).fill(mine ? AnyShapeStyle(Brand.accentSoft) : AnyShapeStyle(Brand.surface)))
        }
    }

    /// 泡泡：上面引用框（回覆的）、內容；長按開選單（6 個表情、回覆、複製、唸出來、收回、刪除）。
    @ViewBuilder private func bubble(_ m: TalkGroups.Msg, mine: Bool, g: TalkGroups.Group?, me: String?) -> some View {
        CappedWidth(max: 260) {   // 跟 Android ChatTokens 泡泡最寬 260；短訊息照樣貼著內容
            VStack(alignment: mine ? .trailing : .leading, spacing: 3) {
                if let re = m.re?.int32Value, let g {
                    let target = (groups.msgs[key] ?? []).first { $0.seq == re }
                    QuoteBox(text: groups.fmt.quote(g: g, target: target, me: me)) { jump.go(re) }
                }
                content(m, mine: mine)
            }
        }
        .contextMenu { if let g { menu(m, mine: mine, g: g, me: me) } }
    }

    @ViewBuilder private func menu(_ m: TalkGroups.Msg, mine: Bool, g: TalkGroups.Group, me: String?) -> some View {
        let live = m.kind != "recalled"
        if live {
            let my = ChatFormat.companion.myReaction(g: g, seq: m.seq, me: me)
            ControlGroup {
                ForEach(ChatFormat.companion.REACTIONS, id: \.self) { e in
                    Button(e == my ? "✓" + e : e) { Task { await groups.react(g, seq: m.seq, emoji: e == my ? "" : e) } }
                }
            }
            Button { replyTo = m } label: { Label("回覆".tr, systemImage: "arrowshape.turn.up.left") }
            if m.kind == "text" || m.kind == "voice" {
                Button { UIPasteboard.general.string = [m.text ?? "", m.translated ?? ""].filter { !$0.isEmpty }.joined(separator: "\n") } label: {
                    Label("複製".tr, systemImage: "doc.on.doc")
                }
                Button { speak(m, mine: mine) } label: { Label("唸出來".tr, systemImage: "speaker.wave.2") }
            }
            if mine { Button(role: .destructive) { Task { await groups.recall(g, seq: m.seq) } } label: { Label("收回".tr, systemImage: "arrow.uturn.backward") } }
        }
        Button(role: .destructive) { outbox.hide("m:\(m.seq)", group: key) } label: { Label("刪除".tr, systemImage: "trash") }
    }

    /// 唸出來：別人的唸翻好的（我的語言），自己的唸原文。
    private func speak(_ m: TalkGroups.Msg, mine: Bool) {
        let mySpeak = TranslateLangs.source
        let myTag = (mySpeak.hasPrefix("nan") || mySpeak.hasPrefix("hak")) ? "zh-TW" : mySpeak
        if !mine, let t = m.translated, !t.isEmpty { Speaker.shared.speak(t, lang: myTag, queue: false) }
        else { Speaker.shared.speak(m.text ?? "", lang: m.lang.isEmpty ? myTag : m.lang, queue: false) }
    }

    /// 搜尋：原文與翻譯，↑↓ 跳，目前那則黃框，顯示 1/3。
    @ViewBuilder private func searchBar(_ all: [TalkGroups.Msg]) -> some View {
        let hits = ChatFormat.companion.search(msgs: all, q: query).map { $0.int32Value }
        HStack(spacing: 8) {
            TextField("搜尋聊天記錄".tr, text: $query).textFieldStyle(.roundedBorder)
                .onChange(of: query) { _ in
                    hit = max(0, hits.count - 1)
                    if let s = hits.last { jump.go(s, highlight: true) } else { jump.highlight = nil }
                }
            Text(hits.isEmpty ? "0/0" : "\(hit + 1)/\(hits.count)").font(.labelMedium).foregroundStyle(Brand.textMuted).monospacedDigit()
            Button { if hit > 0 { hit -= 1; jump.go(hits[hit], highlight: true) } } label: { Image(systemName: "chevron.up") }
                .disabled(hits.isEmpty || hit == 0)
            Button { if hit < hits.count - 1 { hit += 1; jump.go(hits[hit], highlight: true) } } label: { Image(systemName: "chevron.down") }
                .disabled(hits.isEmpty || hit >= hits.count - 1)
            Button { searching = false; query = ""; jump.highlight = nil } label: { Image(systemName: "xmark") }
        }
        .font(.system(size: 16, weight: .semibold)).tint(Brand.cyan)
        .pageColumn().padding(.vertical, 4)
    }

    private func runSummary(_ g: TalkGroups.Group, _ me: String?) {
        summary = nil; summaryError = nil; summaryOpen = true
        let list = groups.msgs[key] ?? []
        Task {
            do { summary = try await ChatSummary.summarize(g, list, me: me) }
            catch { summaryError = error.localizedDescription }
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
                        Button { outbox.enqueue(g, kind: "sticker", content: "e:" + s, re: replyTo?.seq); stickers = false; replyTo = nil } label: {
                            Text(s).font(.system(size: 34))
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.vertical, 6)
            }
            if let r = replyTo, let g {
                // 回覆：輸入框上方「回覆 名字：內容」＋✕
                HStack(spacing: 8) {
                    Text("回覆".tr + " " + groups.fmt.quote(g: g, target: r, me: TalkStore.identity(g.base)?.id))
                        .font(.labelMedium).foregroundStyle(Brand.textMuted).lineLimit(1)
                    Spacer(minLength: 4)
                    Button { replyTo = nil } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(Brand.textFaint) }
                        .buttonStyle(.plain).accessibilityLabel("取消回覆".tr)
                }
            }
            if voice.on {
                // 語音訊息：即時顯示聽到的字，說完按送出
                VStack(alignment: .leading, spacing: 6) {
                    TimelineView(.periodic(from: .now, by: 1)) { _ in
                        Text("🎤 " + "正在聽…".tr + " " + groups.fmt.duration(sec: KotlinInt(int: Int32(voice.seconds))))
                            .font(.labelMedium).foregroundStyle(Brand.recording)
                    }
                    Text(voice.text.isEmpty ? "開始說話，字會出現在這裡…".tr : voice.text).font(.bodyMedium)
                        .foregroundStyle(voice.text.isEmpty ? Brand.textMuted : Brand.text)
                    HStack {
                        GhostButton(text: "取消".tr, tint: Brand.warning) { voice.cancel() }
                        GradientButton(text: "送出".tr) {
                            guard let g, let (t, d) = voice.finish() else { voice.cancel(); return }
                            outbox.enqueue(g, kind: "voice", content: t, re: replyTo?.seq, dur: Int32(d))
                            replyTo = nil
                        }
                    }
                }
            }
            if let e = voice.error { Text(e).font(.bodySmall).foregroundStyle(Brand.warning).onTapGesture { voice.error = nil } }
            HStack(spacing: 8) {
                // 「＋」：最新照片＋照片／位置｜視訊｜語音訊息（Kakao 配置，Android 1.1.435）
                if direct != nil {
                    Button { stickers = false; plusOpen = true } label: {
                        Image(systemName: "plus").font(.system(size: 22, weight: .medium)).foregroundStyle(Brand.textMuted)
                    }
                    .buttonStyle(.plain).accessibilityLabel("更多".tr)
                }
                Button { stickers.toggle() } label: {
                    Image(systemName: "face.smiling").font(.system(size: 22)).foregroundStyle(stickers ? Brand.cyan : Brand.textMuted)
                }
                .buttonStyle(.plain).accessibilityLabel("貼圖".tr)
                TextField("打字…".tr, text: $text, axis: .vertical).lineLimit(1...4).textFieldStyle(.roundedBorder)
                if text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    // 沒字＝麥克風（語音訊息）
                    Button { voice.on ? voice.cancel() : voice.start() } label: {
                        Image(systemName: voice.on ? "mic.fill" : "mic").font(.system(size: 24)).foregroundStyle(voice.on ? Brand.recording : Brand.cyan)
                            .frame(width: 30, height: 30)
                    }
                    .buttonStyle(.plain).accessibilityLabel("語音訊息".tr)
                } else {
                    Button {
                        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard let g, !t.isEmpty else { return }
                        text = ""
                        outbox.enqueue(g, kind: "text", content: t, re: replyTo?.seq)
                        replyTo = nil
                    } label: {
                        Image(systemName: "arrow.up.circle.fill").font(.system(size: 30)).foregroundStyle(Brand.cyan)
                    }
                    .buttonStyle(.plain).accessibilityLabel("送出".tr)
                }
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

/// 最寬 max，但不比內容寬（.frame(maxWidth:) 會把短訊息也撐到 max，時間就離泡泡很遠）。
struct CappedWidth: Layout {
    let max: CGFloat
    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        subviews.first?.sizeThatFits(ProposedViewSize(width: Swift.min(proposal.width ?? max, max), height: proposal.height)) ?? .zero
    }
    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        subviews.first?.place(at: bounds.origin, proposal: ProposedViewSize(bounds.size))
    }
}
