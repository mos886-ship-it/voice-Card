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
    @StateObject private var model = V2Model()
    @ObservedObject private var look = V2Look.shared
    @State private var page = UserDefaults.standard.string(forKey: "v2page") ?? "today"  // 測試截圖：啟動參數 -v2page <路由>
    @State private var stack: [String] = []
    @State private var fan = UserDefaults.standard.bool(forKey: "v2fan")  // 測試截圖：-v2fan YES
    @State private var now = Date()
    /// 底欄「聯絡人」回到上次看的分頁（群組／好友／對話）。
    @State private var contacts = "groups"
    @State private var gid: Int32 = 0
    @State private var eid: Int32 = 0
    private let tick = Timer.publish(every: 5, on: .main, in: .common).autoconnect()

    private var actor: Int32 { model.actor }

    /// 有藍鵲 Logo 行的頁（Android `V2Today` 那一套）；其他頁用一般頁面的上方列（Android Material 外殼）。
    private static let paperPages: Set<String> = ["today", "suggestions", "board", "groups", "friends", "chats"]
    private static let contactRoutes: Set<String> = ["groups", "friends", "chats"]
    private static let meRoutes: Set<String> = ["me", "theme", "symbol", "watch", "car", "languages", "assistants", "account"]

    var body: some View {
        VStack(spacing: 0) {
            if Self.paperPages.contains(page) || chatRoom != nil || model.loadFailed {
                LogoRow(selected: ["today": 0, "suggestions": 1, "board": 2][page] ?? -1,
                        remaining: Int(model.state.remaining(actor: actor))) { go($0, root: true) }
            }
            ZStack {
                content.frame(maxWidth: .infinity, maxHeight: .infinity)
                if fan { V2Fan(close: { fan = false }) { fan = false; go($0) } }
            }
            PaperTabs(fan: fan, active: Self.contactRoutes.contains(page) || chatRoom != nil ? 0 : page == "food" ? 3 : Self.meRoutes.contains(page) ? 4 : -1) { route in
                if route == "actions" { fan.toggle() } else { fan = false; go(route, root: true) }
            }
        }
        .background(Paper.ground.ignoresSafeArea())
        .v2ThemeArt()
        .id(look.theme)
        .onReceive(tick) { now = $0 }
        // 手錶版大D：摘要有變才推（每分鐘重算一次，跟 Android 一樣）
        .task(id: "\(model.state.hashValue)|\(actor)|\(Int(now.timeIntervalSince1970 / 60))") {
            V2WatchLink.push(storage: model.storage, state: model.state, actor: actor, now: now)
        }
        .alert("未儲存".tr, isPresented: $model.saveFailed) {
            Button("知道了".tr) {}
        } message: { Text("請檢查欄位、權限或最新狀態".tr) }
    }

    @ViewBuilder private var content: some View {
        if model.loadFailed {
            VStack(spacing: 12) { Note("資料版本無法讀取，已保留原檔") }.padding(16)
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
        } else if let room = chatRoom {
            let launch: (() -> Void)? = model.state.groups.first { $0.id == room }?.canHost(p: actor) == true ? { go("launch") } : nil
            V2Chat(model: model, room: room, title: v2ChatTitle(model.state, actor, room), launch: launch) { target in
                switch target {
                case "call": go("video/\(room)")
                case "contacts": go(contacts, root: true)
                default: go(target)
                }
            }
            .id("\(actor)/\(room)")
        } else {
            PlainPage(actor: actor, back: back, home: { go("today", root: true) }, account: { go("account") }) {
                if page == "account" {
                    V2Account(actor: actor) { model.actor = $0; go("today", root: true) }
                } else if Self.meRoutes.contains(page) {
                    V2Me(page: page, state: model.state, actor: actor, save: { model.save($0) }) { go($0) }
                } else {
                    V2NotPorted(page: page) { back() }
                }
            }
            .id(page)
        }
    }

    /// 聊天室路由 chat/<id>（或 room＝目前群組）；不能聊的就不開。
    private var chatRoom: Int32? {
        let id: Int32? = page == "room" ? gid : page.hasPrefix("chat/") ? Int32(page.dropFirst(5)) : nil
        guard let id, model.state.canChat(actor: actor, room: id) else { return nil }
        return id
    }

    private func go(_ to: String, root: Bool = false) {
        if to == "back" { back(); return }
        if to == "contacts" { go(contacts, root: true); return }
        if to.hasPrefix("chat/"), let room = Int32(to.dropFirst(5)) {
            guard model.state.canChat(actor: actor, room: room) else { return }
            if room > 0 { gid = room }
        }
        if to.hasPrefix("group/"), let id = Int32(to.dropFirst(6)) { gid = id; go("group"); return }
        if Self.contactRoutes.contains(to) { contacts = to }
        stack = root ? [] : (to == page ? stack : stack + [page])
        page = to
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
                .padding(4)
                .background(Paper.pill.fill(Paper.inset))
                .overlay(Capsule().stroke(Paper.darkLine, lineWidth: 1.5))
            }
            .padding(.leading, 11).padding(.trailing, 11).padding(.top, 6).padding(.bottom, 8)
            HairLine()
        }
    }

    private func segment(_ i: Int) -> some View {
        let labels = ["今天", "建議", "佈告"]
        let routes = ["today", "suggestions", "board"]
        let active = selected == i
        return Button { open(routes[i]) } label: {
            HStack(spacing: 4) {
                if i == 2 { Bird("bulletin_board", 17) }
                V2Label((i == 0 ? "☀︎ " : i == 1 ? "💡 " : "") + labels[i].tr, 13.12, active ? Paper.onSel : Paper.second, 900, 18, literal: true)
                if i == 2 || (i == 1 && remaining > 0) { CountDot(count: i == 1 ? remaining : 3) }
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
    let fan: Bool
    let active: Int
    let open: (String) -> Void
    private let icons = ["contacts", "records", "center", "food", "mine"]
    private let routes = ["contacts", "records", "actions", "food", "me"]
    private let labels = ["聯絡人", "記錄", "大D", "飲食", "我的"]

    var body: some View {
        VStack(spacing: 0) {
            Rectangle().fill(Paper.line).frame(height: 1)
            HStack(alignment: .top, spacing: 0) {
                ForEach(0..<5, id: \.self) { i in
                    if i == 2 { center } else { tab(i) }
                }
            }
            .padding(.horizontal, 10).padding(.top, 8).padding(.bottom, 10)
            .background(Paper.card.ignoresSafeArea(edges: .bottom))
        }
    }

    private var center: some View {
        Button { open("actions") } label: {
            VStack(spacing: 0) {
                ZStack {
                    if fan { Circle().stroke(Paper.gold, lineWidth: 3).frame(width: 68, height: 68) }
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
                Bird(icons[i], 38, dim: !on).scaleEffect(on ? 1.16 : 1).offset(y: on ? -3 : 0)
                V2Label(labels[i], 15.2, on ? Paper.navy : Paper.second, 900, 22)
            }
            .padding(.top, 5)
            .frame(maxWidth: .infinity, minHeight: 71, alignment: .top)
            .overlay(alignment: .top) { if i == 0 { CountDot(count: 5, size: 20).offset(x: 16) } }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}
