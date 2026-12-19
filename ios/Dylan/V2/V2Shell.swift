import SwiftUI
import TalkCore

/// 畫面存檔：算下一個工作區（可丟錯），存不進去回 false（照 Android `V2Save`）。
typealias V2Save = ((V2Workspace) throws -> V2Workspace?) -> Void

/// 模擬身分（跟 Android `people` 一樣：0 空著，1–4 是模擬的四個人）。
let v2People = ["", "Kai", "Mina", "Jo", "Lea"]

/// V2 工作區（talkcore `V2Workspace`）的存取：存在 UserDefaults，一份模擬資料。
@MainActor
final class V2Model: ObservableObject {
    let storage: String
    private let store: V2Store
    @Published private(set) var state: V2Workspace
    @Published var actor: Int32 {
        didSet { UserDefaults.standard.set(Int(actor), forKey: storage + ".actor") }
    }
    @Published var saveFailed = false
    @Published var loadFailed = false

    init(storage: String = "v2-simulation-1") {
        self.storage = storage
        let key = storage + ".workspace"
        store = V2Store(read: { UserDefaults.standard.string(forKey: key) },
                        write: { UserDefaults.standard.set($0, forKey: key); return KotlinBoolean(bool: true) })
        let saved = UserDefaults.standard.integer(forKey: storage + ".actor")
        actor = Int32(saved == 0 ? 1 : saved)
        do { state = try Self.load(store) } catch { state = V2Workspace.companion.decode(raw: "{}"); loadFailed = true }
        // 手錶版大D 的動作（投票、報平安…）改了同一份工作區：重讀
        NotificationCenter.default.addObserver(forName: V2WatchLink.changed, object: nil, queue: .main) { [weak self] n in
            MainActor.assumeIsolated {
                guard let self, n.object as? String == self.storage, let latest = try? Self.load(self.store) else { return }
                self.state = latest
            }
        }
    }

    private static func load(_ store: V2Store) throws -> V2Workspace { try store.loadChecked() }

    /// 跟 Android `save { … }` 一樣：用最新狀態算下一個，存不進去就重讀並提示。
    @discardableResult
    func save(_ block: (V2Workspace) throws -> V2Workspace?) -> Bool {
        guard let next = try? block(state) else { saveFailed = true; return false }
        do {
            state = try store.saveChecked(base: state, next: next)
            return true
        } catch {
            if let latest = try? Self.load(store) { state = latest }
            saveFailed = true
            return false
        }
    }
}

/// 外殼（照 Android `V2Shell.kt`）：今天／建議／佈告＋底下五個分頁。iOS 這一輪先移植外殼與今天頁，
/// 其他頁面顯示「iOS 還沒移植」，之後逐頁補上。
struct V2Shell: View {
    private var connected: Bool { !V2AccountService.origin.isEmpty }
    @StateObject private var model = V2Model()
    @ObservedObject private var look = V2Look.shared
    @State private var page = UserDefaults.standard.string(forKey: "v2page") ?? "today"  // 測試截圖：啟動參數 -v2page <路由>
    @State private var stack: [String] = []
    @State private var pageTurnForward = true
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var fan = UserDefaults.standard.bool(forKey: "v2fan")  // 測試截圖：-v2fan YES
    @State private var now = Date()
    /// 底欄「聯絡人」回到上次看的分頁（群組／好友／對話）。
    @State private var contacts = "groups"
    @State private var gid: Int32 = 0
    @State private var eid: Int32 = 0
    /// 錄音明細看哪一筆（Android `recId`）；測試截圖：-v2rec <錄音編號>
    @State private var recId = UserDefaults.standard.string(forKey: "v2rec") ?? ""
    /// 建群第一步的選擇（Android `anyoneHosts`、`selectedPins`）。
    @State private var anyoneHosts = true
    @State private var selectedPins = [0]
    /// 進行中的模擬通話（Android `call`、`mini`）：縮小時上方一條「返回通話」。
    @State private var call: V2SimCall?
    @State private var mini = false
    /// 扇形「說／拍／記錄／翻譯」跟 Android 一樣開舊版頁（記錄、飲食、翻譯），iOS 用整頁彈出。
    @State private var legacy: V2LegacyHub?
    /// 舊版頁直接開哪一筆明細（飲食記錄：Android `legacy("detail:"+id)`）。
    @State private var legacyDetail: String?
    private let tick = Timer.publish(every: 5, on: .main, in: .common).autoconnect()

    private var actor: Int32 { model.actor }

    /// 有藍鵲 Logo 行的頁（Android `V2Today` 那一套）；其他頁用一般頁面的上方列（Android Material 外殼）。
    private static let paperPages: Set<String> = ["suggestions", "board", "grouphome", "join", "create", "launch"]
    private static let contactRoutes: Set<String> = ["groups", "friends", "chats"]
    private static let meRoutes: Set<String> = ["me", "theme", "symbol", "watch", "car", "languages", "assistants", "account", "uilang", "favorites"]

    var body: some View {
        if let active = call, !mini {
            V2CallPage(state: model.state, actor: actor, call: active, change: { call = $0 }, end: { call = nil }) { mini = true }
        } else if page.hasPrefix("carscreen/") {
            // 車機版三個畫面（照原稿，橫的；轉 90° 鋪滿直向螢幕）
            V2CarScreen(which: String(page.dropFirst(10)), me: Int(actor) < v2People.count ? v2People[Int(actor)] : "Dylan", open: { go($0) }) { back() }
                .id(page)
        } else {
            shell
        }
    }

    private var shell: some View {
        VStack(spacing: 0) {
            if let active = call {
                Button { mini = false } label: {
                    HStack {
                        V2Label("📞 " + v2ChatTitle(model.state, actor, active.room), 15, Paper.card, 800, literal: true).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
                        V2Label("返回通話", 15, Paper.card, 800)
                    }
                    .padding(12).background(Paper.navy)
                }
                .buttonStyle(.plain).accessibilityIdentifier("resumeCall")
            }
            if Self.paperPages.contains(page) || v2DailyTab[page] != nil || (page == "group" && group != nil) || groupRoute != nil || V2ActivityScreens.routes.contains(page) || page == "activity" || chatRoom != nil || model.loadFailed {
                LogoRow(selected: ["today": 0, "suggestions": 1, "board": 2][page] ?? -1,
                        remaining: connected ? 0 : Int(model.state.remaining(actor: actor)), soft: v2DailyTab[page] != nil) { go($0, root: true) }
            }
            if connected && (["suggestions", "board", "activity", "launch", "account"].contains(page) || groupRoute != nil || chatRoom != nil || V2ActivityScreens.routes.contains(page)) {
                V2Label("模擬", 14, Paper.muted, 700)
            }
            ZStack {
                GeometryReader { geometry in
                    content
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .contentShape(Rectangle())
                        .id(page)
                        .transition(rootTransition(width: geometry.size.width))
                }
                .clipped()
                .simultaneousGesture(
                    DragGesture(minimumDistance: 20).onEnded { value in
                        let dx = value.translation.width
                        guard !fan, abs(dx) >= 64, abs(dx) > abs(value.translation.height) * 1.5,
                              let current = rootPageIndex(page) else { return }
                        let direction = dx < 0 ? 1 : -1
                        let order = Self.rootPages
                        go(order[(current + direction + order.count) % order.count], root: true)
                    },
                    including: !fan && rootPageIndex(page) != nil ? .all : .subviews
                )
                if fan { V2Fan(close: { fan = false }) { fan = false; go($0) } }
            }
            PaperTabs(fan: fan, active: activeTab, soft: v2DailyTab[page] != nil) { route in
                if route == "actions" { fan.toggle() } else { fan = false; go(route, root: true) }
            }
        }
        .background(Paper.ground.ignoresSafeArea())
        .fullScreenCover(item: $legacy) { V2LegacyCover(hub: $0, start: legacyDetail) { legacy = nil; legacyDetail = nil } }
        .v2ThemeArt()
        .id(look.key)
        .modifier(WatchInstallAsk { go($0) })                                       // 第一次：要不要裝到手錶
        .onAppear {
            // 測試截圖：-v2page video/<聊天室>、voice/<聊天室> 直接開通話；say／photo／record／translate 開舊版頁
            if page.hasPrefix("video/") || page.hasPrefix("voice/") || V2LegacyHub(route: page) != nil { let p = page; page = "today"; go(p) }
        }
        .onReceive(tick) { now = $0 }
        // 手錶版大D：摘要有變才推（每分鐘重算一次，跟 Android 一樣）
        .task(id: "\(model.state.hashValue)|\(actor)|\(Int(now.timeIntervalSince1970 / 60))") {
            V2WatchLink.push(storage: model.storage, state: model.state, actor: actor, now: now)
            V2Notify.post(state: model.state, actor: actor, now: now)        // 活動急件卡 → 系統通知（同一張只發一次）
        }
        #if DEBUG
        // 測試截圖：-v2seed YES 建一個群組＋一場活動，直接開活動頁（-v2page 可指定 event/vote/detail/manage…）
        .onAppear {
            guard UserDefaults.standard.bool(forKey: "v2seed") else { return }
            if let g = groups.first {
                gid = g.id; eid = visible.first { $0.group == g.id }?.id ?? 0
                return
            }
            let gidNew = model.state.next, ms = nowMs, day = today, me = actor
            guard model.save({ try $0.createChecked(actor: me, name: "測試群", invited: v2Set([2, 3]), now: ms, anyone: true, ai: true, pins: v2Set([0])) }) else { return }
            for p: Int32 in [2, 3] { model.save { try $0.respondChecked(actor: p, id: gidNew, now: ms, accept: true) } }
            if UserDefaults.standard.bool(forKey: "v2draw") {   // 一輪爬梯子：三人選線後揭曉
                let people = [me, 2, 3].map { KotlinInt(int: $0) }
                model.save { try $0.groupDrawChecked(group: gidNew, actor: me, action: DrawAction.Ladder(people: people, outcomes: ["買單", "", "洗碗"], seed: 42, minutes: 5), now: ms, describe: drawBoardText) }
                for (i, p) in [me, 2, 3].enumerated() { model.save { try $0.groupDrawChecked(group: gidNew, actor: p, action: DrawAction.Pick(lane: Int32(i)), now: ms, describe: drawBoardText) } }
                model.save { try $0.groupDrawChecked(group: gidNew, actor: me, action: DrawAction.Reveal(), now: ms, describe: drawBoardText) }
                gid = gidNew; page = V2ActivityScreens.groupRoute("draw", gidNew)
                return
            }
            let eidNew = model.state.next
            guard model.save({ try $0.launchChecked(actor: me, group: gidNew, module: "dinner", title: "週日晚餐", day: day, place: "阿嬤家",
                                                   minimum: 1, limit: 6, audience: v2Set([me]), weeks: 1, radius: 100) }) else { return }
            gid = gidNew; eid = eidNew
            if !["event", "vote", "detail", "manage", "groupBoard", "group", "all"].contains(page) { page = "event" }
        }
        #endif
        .alert("未儲存".tr, isPresented: $model.saveFailed) {
            Button("知道了".tr) {}
        } message: { Text("請檢查欄位、權限或最新狀態".tr) }
    }

    @ViewBuilder private var content: some View {
        if model.loadFailed {
            VStack(spacing: 12) { Note("資料版本無法讀取，已保留原檔") }.padding(16)
        } else if connected && Self.contactRoutes.contains(page) {
            V2ConnectedContacts(page: page) { go($0) }
        } else if connected && page == "today" {
            V2ConnectedToday { openDaily($0) }
        } else if page == "today" {
            TodayBody(state: model.state, actor: actor, now: now) { go($0) }
        } else if page == "suggestions" {
            SuggestionsBody(state: model.state, actor: actor, save: { model.save($0) }) { go($0) }
        } else if page == "board" {
            BulletinBody(state: model.state, actor: actor, save: { model.save($0) }) { go($0) }
        } else if page == "groups" {
            GroupsBody(state: model.state, actor: actor, save: { model.save($0) }) { go($0) }
        } else if page == "friends" {
            FriendsBody(state: model.state, actor: actor, save: { model.save($0) }) { go($0) }
        } else if page == "chats" {
            ChatsBody(state: model.state, actor: actor, save: { model.save($0) }) { go($0) }
        } else if page == "recdetail" {
            V2RecDetail(id: recId, back: back).id(recId)
        } else if page == "record" {
            V2RecordPage(back: back) { openDaily($0) }
        } else if page == "say" {
            V2SayPage(back: back) { openDaily($0) }
        } else if page == "foodlog" {
            V2FoodLogPage(back: back) { r in r == "say" ? go("legacy/food") : go(r) }   // 語音記餐：「說」不記飲食，開舊飲食頁的口述記餐
        } else if page == "foodanalysis" {
            V2FoodAnalysisPage(back: back) { go($0) }
        } else if page == "photo" {
            V2PhotoPage(back: back) { go($0) }
        } else if page == "translate" {
            V2TranslatePage(back: back) { go($0) }
        } else if page == "translatesettings" {
            V2TranslateSettingsPage(back: back) { go($0) }
        } else if page == "launch" {
            let launchGroup = group.flatMap { $0.canHost(p: actor) ? $0 : nil }
            let key = "\(actor)/\(launchGroup?.id ?? 0)"
            InitiateBody(group: launchGroup, draft: model.state.launchDrafts[key], back: back) { draft, publish in
                let ok = model.save { $0.withLaunchDraft(key: key, draft: draft) }
                if ok && publish { go("launchDetails") }
                return ok && !publish
            }
        } else if page == "grouphome" || (page == "group" && group != nil) {
            GroupHomeBody(group: page == "group" ? group : nil, actor: actor, events: visible) { target in
                if target.hasPrefix("event/") { go(target) }
                else { if page == "grouphome" && target == "launch" { gid = 0 }; go(target) }
            }
            .id("\(page)/\(gid)")
        } else if page == "join" {
            JoinBody(invites: model.state.activeInvites(actor: actor, now: nowMs), joined: v2Has(model.state.hikingJoined, actor)) { id, accept in
                if let id {
                    if model.save({ try $0.respondChecked(actor: actor, id: id, now: nowMs, accept: accept) }) && accept { gid = id; go("group", root: true) }
                } else if model.save({ $0.withHikingJoined(actor: actor) }) { go("groups", root: true) }
            }
        } else if page == "create" {
            CreateBody(anyone: anyoneHosts, permission: { anyoneHosts = $0 }, pins: selectedPins,
                       pin: { i in selectedPins = selectedPins.contains(i) ? selectedPins.filter { $0 != i } : selectedPins + [i] }) { go("createDetails") }
        } else if page == "activity" {
            ActivityBody(back: { go("back") }, open: { go($0) })
        } else if V2ActivityScreens.routes.contains(page) {
            // 活動深度儀表頁（設計稿預覽），依登記表
            V2Dashboard(route: page) { go($0) }.id(page)
        } else if let (module, id) = groupRoute {
            // 群組常駐頁（家庭平安、群組抽籤），依登記表；跟 Android 一樣是整頁，不在一般頁框裡
            if module == "draw" {
                ScrollView {
                    VStack(spacing: 12) {
                        Act("返回") { back() }
                        GroupDrawPage(state: model.state, actor: actor, save: { model.save($0) }, group: id) { go($0) }
                    }
                    .padding(16)
                }
            } else {
                FamilyPage(state: model.state, actor: actor, save: { model.save($0) }, group: id) { go($0) }
            }
        } else if let room = chatRoom {
            let launch: (() -> Void)? = model.state.groups.first { $0.id == room }?.canHost(p: actor) == true ? { go("launch") } : nil
            V2Chat(model: model, room: room, title: v2ChatTitle(model.state, actor, room), launch: launch) { target in
                switch target {
                case "call": startCall(room, video: true)
                case "contacts": go(contacts, root: true)
                default: go(target)
                }
            }
            .id("\(actor)/\(room)")
        } else if page == "records" {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) { groupPage }
                    .padding(16)
            }
        } else if page == "me" {
            ScrollView {
                V2Me(page: page, state: model.state, actor: actor, save: { model.save($0) }) { go($0) }
                    .frame(maxWidth: 680).padding(16)
                    .frame(maxWidth: .infinity)
            }
        } else {
            PlainPage(actor: actor, back: back, home: { go("today", root: true) }, account: { go("account") }) {
                if page == "account" {
                    V2Account(actor: actor) { model.actor = $0; go("today", root: true) }
                } else if Self.groupPages.contains(page) || ["event", "vote", "detail", "draw"].contains(page) {
                    groupPage
                } else if page == "food" {
                    V2Food(state: model.state, actor: actor, save: { model.save($0) }) { go($0) }
                } else if Self.meRoutes.contains(page) {
                    V2Me(page: page, state: model.state, actor: actor, save: { model.save($0) }) { go($0) }
                } else {
                    V2NotPorted(page: page) { back() }
                }
            }
            .id(page)
        }
    }

    private var activeTab: Int {
        if chatRoom != nil || Self.contactRoutes.contains(page) { return 1 }
        if ["today", "suggestions", "board"].contains(page) { return 0 }
        if page == "food" { return 2 }
        if page == "records" { return 3 }
        if let tab = v2DailyTab[page] { return tab }
        return Self.meRoutes.contains(page) ? 4 : -1
    }

    private static let groupPages: Set<String> = ["manage", "groupBoard", "all", "launchDetails", "createDetails", "friendRequests"]

    private var nowMs: Int64 { Int64(now.timeIntervalSince1970 * 1000) }
    private var today: Int64 { v2EpochDay(now) }
    private var groups: [V2Group] { model.state.groups.filter { v2Has($0.members, actor) } }
    private var group: V2Group? { groups.first { $0.id == gid } }
    private var visible: [V2Event] { model.state.visible(actor: actor) }
    private func open(_ e: V2Event) { gid = e.group; eid = e.id; go("event") }

    /// 一般頁面框裡的群組、活動頁（Android 外殼 `when(page)`）。
    @ViewBuilder private var groupPage: some View {
        let save: V2SaveOk = { model.save($0) }
        switch page {
        case "manage":
            if let g = group { V2Manage(state: model.state, actor: actor, g: g, now: nowMs, save: save) { go($0, root: $1) } }
        case "groupBoard":
            V2GroupBoard(state: model.state, actor: actor, group: group, visible: visible, save: save, open: open)
        case "all":
            Head("群組活動")
            EventCards(state: model.state, actor: actor, items: visible.sorted { $0.day < $1.day }, open: open)
        case "records":
            V2Records(state: model.state, actor: actor, visible: visible, open: open) { target in
                if target.hasPrefix("rec/") { recId = String(target.dropFirst(4)); go("recdetail") } else { go(target) }
            }
        case "friendRequests":
            V2FriendRequests(state: model.state, actor: actor, save: save) { go($0) }
        case "createDetails":
            V2Create(targets: (1..<Int32(v2People.count)).filter { $0 != actor }, initialAnyone: anyoneHosts) { name, invited, anyone, ai in
                let id = model.state.next
                let pins = v2Set(selectedPins.map(Int32.init))
                if model.save({ try $0.createChecked(actor: actor, name: name, invited: v2Set(Array(invited)), now: nowMs, anyone: anyone, ai: ai, pins: pins) }) {
                    anyoneHosts = true; selectedPins = [0]; gid = id; go("group", root: true)
                }
            }
        case "launchDetails":
            let allowed = groups.filter { $0.canHost(p: actor) }
            if allowed.isEmpty {
                Act("建立群組") { go("create") }
                Act("加入群組") { go("join") }
            } else {
                V2Launch(groups: allowed, gid: gid, actor: actor, today: today, draft: model.state.launchDrafts["\(actor)/\(group.flatMap { $0.canHost(p: actor) ? $0.id : nil } ?? 0)"]) { action in
                    let id = model.state.next
                    if model.save(action), let e = model.state.events.first(where: { $0.id == id }) { gid = e.group; eid = id; go("event", root: true) }
                }
            }
        default:
            if let e = visible.first(where: { $0.id == eid }) {
                V2EventPage(page: page, state: model.state, actor: actor, e: e, now: nowMs, today: today, save: save,
                            go: { go($0) }, root: { go($0, root: true) })
                .id("\(e.id)")
            }
        }
    }

    /// 群組常駐頁路由 groups/<id>/<代號>（自己能開的才算）。
    private var groupRoute: (String, Int32)? {
        guard let (module, id) = V2ActivityScreens.parseGroupRoute(page), let id, V2ActivityScreens.canOpenGroup(model.state, actor, id, module) else { return nil }
        return (module, id)
    }

    /// 聊天室路由 chat/<id>（或 room＝目前群組）；不能聊的就不開。
    private var chatRoom: Int32? {
        let id: Int32? = page == "room" ? gid : page.hasPrefix("chat/") ? Int32(page.dropFirst(5)) : nil
        guard let id, model.state.canChat(actor: actor, room: id) else { return nil }
        return id
    }

    /// 補齊 8 頁的出口：recdetail/<錄音> 開新版明細，其他照路由走。
    private func openDaily(_ r: String) {
        if r.hasPrefix("recdetail/") { recId = String(r.dropFirst(10)); go("recdetail") } else { go(r) }
    }

    private func startCall(_ room: Int32, video: Bool) {
        guard call == nil, model.state.canChat(actor: actor, room: room) else { mini = false; return }
        call = V2SimCall.start(room: room, video: video); mini = false
    }

    private static let rootPages = ["today", "chats", "records", "me"]

    private func rootPageIndex(_ route: String) -> Int? {
        Self.rootPages.firstIndex(of: Self.contactRoutes.contains(route) ? "chats" : route)
    }

    private func rootTransition(width: CGFloat) -> AnyTransition {
        if reduceMotion { return .opacity }
        let direction: CGFloat = pageTurnForward ? 1 : -1
        return .asymmetric(
            insertion: .offset(x: width * direction).combined(with: .opacity),
            removal: .offset(x: -width * direction / 4).combined(with: .opacity)
        )
    }

    private func go(_ to: String, root: Bool = false) {
        if to == "back" { back(); return }
        if let hub = V2LegacyHub(route: to) { legacy = hub; return }
        if to.hasPrefix("detail:") { legacyDetail = String(to.dropFirst(7)); legacy = .food; return }
        if to.hasPrefix("video/"), let room = Int32(to.dropFirst(6)) { startCall(room, video: true); return }
        if to.hasPrefix("voice/"), let room = Int32(to.dropFirst(6)) { startCall(room, video: false); return }
        if to == "contacts" { go(contacts, root: true); return }
        if to.hasPrefix("chat/"), let room = Int32(to.dropFirst(5)) {
            guard model.state.canChat(actor: actor, room: room) else { return }
            if room > 0 { gid = room }
        }
        if to.hasPrefix("group/"), let id = Int32(to.dropFirst(6)) { gid = id; go("group"); return }
        if to.hasPrefix("event/") {
            if let id = Int32(to.dropFirst(6)), let e = visible.first(where: { $0.id == id }) { open(e) }
            return
        }
        if let (module, id) = V2ActivityScreens.parseGroupRoute(to), id == nil {
            let target = V2ActivityScreens.defaultGroup(model.state, actor, group?.id)
            if V2ActivityScreens.canOpenGroup(model.state, actor, target, module) { go(V2ActivityScreens.groupRoute(module, target), root: root) }
            return
        }
        if to == "group" && group == nil { go("groups", root: true); return }
        if to == "vote" && page != "event" {
            if let item = visible.first(where: { $0.phase == V2Phase.open }) { gid = item.group; eid = item.id; go("vote") }
            else { go(page == "groups" ? "suggestions" : "all") }
            return
        }
        if Self.contactRoutes.contains(to) { contacts = to }
        stack = root ? [] : (to == page ? stack : stack + [page])
        if root, let from = rootPageIndex(page), let next = rootPageIndex(to), from != next {
            pageTurnForward = from == 3 && next == 0 || !(from == 0 && next == 3) && next > from
            withAnimation(.easeOut(duration: reduceMotion ? 0.15 : 0.32)) { page = to }
        } else {
            page = to
        }
    }

    private func back() {
        page = stack.last ?? "today"
        if !stack.isEmpty { stack.removeLast() }
    }
}

/// 還沒移植到 iOS 的頁面（模擬版專用的說明，不是給一般使用者的畫面）。
struct V2NotPorted: View {
    let page: String
    let back: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Head("iOS 還沒移植這頁")
            Note(page, literal: true)
            Act("返回", click: back)
        }
        .padding(16)
        .frame(maxHeight: .infinity, alignment: .top)
    }
}

/// Logo 行：C1 標誌＋「藍鵲大D」＋今天／建議／佈告三格（照 Android `LogoRow`）。
struct LogoRow: View {
    let selected: Int
    let remaining: Int
    /// 補齊 8 頁：淺底細框（日常低反差）。
    var soft = false
    let open: (String) -> Void

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                Image("V2/v2_c1").resizable().frame(width: 25, height: 25).clipShape(Paper.round(8))
                Spacer().frame(width: 6)
                V2Label("藍鵲", 13.76, Paper.navy, 900)
                V2Label("大D", 13.76, Paper.gold, 900)
                Spacer(minLength: 6)
                HStack(spacing: 2) {
                    ForEach(0..<3, id: \.self) { i in segment(i) }
                }
                .padding(soft ? 3 : 4)
                .background(Paper.pill.fill(soft ? Daily.softInset : Paper.inset))
                .overlay(Capsule().stroke(soft ? Daily.line : Paper.darkLine, lineWidth: soft ? Daily.hair : 1.5))
            }
            .padding(.leading, 11).padding(.trailing, 11).padding(.top, 6).padding(.bottom, soft ? 9 : 8)
            Rectangle().fill(soft ? Daily.line : Paper.line).frame(height: 0.76)
        }
    }

    private func segment(_ i: Int) -> some View {
        let labels = ["今天", "別忘了", "佈告"]
        let routes = ["today", "suggestions", "board"]
        let active = selected == i
        return Button { open(routes[i]) } label: {
            HStack(spacing: 4) {
                if i == 2 { Bird("bulletin_board", 17) }
                V2Label((i == 0 ? "☀︎ " : i == 1 ? "💡 " : "") + labels[i].tr, 13.12, active ? Paper.onSel : Paper.second, 900, 18, literal: true)
                if (i == 2 && V2AccountService.origin.isEmpty) || (i == 1 && remaining > 0) { CountDot(count: i == 1 ? remaining : 3) }
            }
            .padding(.horizontal, 7.1).padding(.vertical, 4)
            .frame(minHeight: 36)
            .background { if active { Paper.pill.fill(Paper.sel).shadow(color: .black.opacity(0.18), radius: 3, y: 2) } }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(active ? .isSelected : [])
    }
}

/// 底部分頁列（照 Android `PaperTabs`）：中間是凸起的「大D」圓鈕。
struct PaperTabs: View {
    @ObservedObject private var groups = TalkGroups.shared
    private var badge: Int { V2AccountService.origin.isEmpty ? 5 : groups.totalUnread }
    let fan: Bool
    let active: Int
    /// 補齊 8 頁的低反差。
    var soft = false
    let open: (String) -> Void
    private let icons = ["home", "contacts", "center", "records", "mine"]
    private let routes = ["today", "contacts", "actions", "records", "me"]
    private let labels = ["首頁", "聊天", "大D", "記錄", "我的"]

    var body: some View {
        VStack(spacing: 0) {
            Rectangle().fill(soft ? Daily.line : Paper.line).frame(height: soft ? Daily.hair : 1)
            HStack(alignment: .top, spacing: 0) {
                ForEach(0..<5, id: \.self) { i in
                    if i == 2 { center } else { tab(i) }
                }
            }
            .padding(.horizontal, 10).padding(.top, 8).padding(.bottom, 10)
            .background((soft ? Daily.card : Paper.card).ignoresSafeArea(edges: .bottom))
        }
    }

    private var center: some View {
        Button { open("actions") } label: {
            VStack(spacing: 0) {
                ZStack {
                    if fan || active == 2 { Circle().stroke(Paper.gold, lineWidth: 3).frame(width: 68, height: 68) }
                    Circle().fill(Paper.sel).frame(width: 62, height: 62)
                        .overlay(Circle().stroke(Paper.card, lineWidth: 4))
                        .shadow(color: .black.opacity(0.25), radius: 8, y: 4)
                        .overlay(Bird("center", 56))
                    if fan {
                        Circle().fill(Paper.red).frame(width: 27, height: 27)
                            .overlay(Circle().stroke(Paper.card, lineWidth: 2))
                            .overlay(V2Label("✕", 11.52, Paper.card, 900, literal: true))
                            .offset(x: 18, y: -18)
                    }
                }
                .frame(width: 62, height: 62)
                .offset(y: -15)
                V2Label(labels[2], 12.48, Paper.navy, 900, 20.59).offset(y: -12)
            }
            .frame(width: 72, height: 71)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("大D".tr)
    }

    private func tab(_ i: Int) -> some View {
        let on = i == active
        return Button { open(routes[i]) } label: {
            VStack(spacing: 1.5) {
                Bird(icons[i], 38, dim: !on)
                .scaleEffect(on ? 1.16 : 1).offset(y: on ? -3 : 0)
                V2Label(labels[i], 15.2, on ? Paper.navy : Paper.second, 900, 22)
            }
            .padding(.top, 5)
            .frame(maxWidth: .infinity, minHeight: 71, alignment: .top)
            .overlay(alignment: .top) { if i == 1 && badge > 0 { CountDot(count: badge, size: 20).offset(x: 16) } }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}

/// 扇形四項（照 Android：說、記錄 → 記錄頁；拍 → 飲食；翻譯 → 翻譯）。
enum V2LegacyHub: String, Identifiable {
    case records, food, translate
    var id: String { rawValue }
    init?(route: String) {
        switch route {
        case "legacy/records": self = .records
        case "legacy/food": self = .food
        case "legacy/translate": self = .translate
        default: return nil
        }
    }
}

/// 舊版頁整頁彈出：上面一列「關閉」，點一筆記錄推進明細。
struct V2LegacyCover: View {
    let hub: V2LegacyHub
    var start: String? = nil
    let close: () -> Void
    @State private var toast: String?
    @State private var detail: String?
    var body: some View {
        NavigationStack {
            Group {
                if let id = detail {
                    DetailView(id: id) { detail = nil }
                } else {
                    switch hub {
                    case .records: RecordsHub(open: { detail = $0 }, toast: $toast)
                    case .food: FoodHub(open: { detail = $0 }, toast: $toast)
                    case .translate: TranslateHub(open: { detail = $0 }, toast: $toast)
                    }
                }
            }
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("關閉".tr, action: close).accessibilityIdentifier("legacyClose") } }
            .onAppear { if detail == nil { detail = start } }
        }
        .environmentObject(MeetingStore.shared)
        .environmentObject(PhoneLink.shared)
    }
}
