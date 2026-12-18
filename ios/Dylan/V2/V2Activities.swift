import SwiftUI
import TalkCore

/// 活動與群組的一般頁（照 Android `V2Activities.kt`、`V2ActivityScreens.kt` 與外殼 `when(page)` 的群組分支）。
/// 規則都在 talkcore（*Checked 轉呼叫）；這裡只畫畫面。

/// 存檔並回報成功與否（`V2Model.save`）。
typealias V2SaveOk = ((V2Workspace) throws -> V2Workspace?) -> Bool

let v2Phases = ["投票中", "已成團", "進行中", "已完成", "已取消"]

/// 本地日期的 epoch day（跟 Android `LocalDate.now().toEpochDay()` 一樣）。
func v2EpochDay(_ date: Date = Date()) -> Int64 {
    Int64(floor((date.timeIntervalSince1970 + Double(TimeZone.current.secondsFromGMT(for: date))) / 86400))
}

/// epoch day → yyyy-MM-dd（Android `LocalDate.ofEpochDay(day).toString()`）。
func v2DayText(_ day: Int64) -> String {
    let f = DateFormatter()
    f.calendar = Calendar(identifier: .iso8601); f.timeZone = TimeZone(identifier: "UTC"); f.dateFormat = "yyyy-MM-dd"
    return f.string(from: Date(timeIntervalSince1970: Double(day) * 86400))
}

/// talkcore 傳來的數字集合：元素可能是 KotlinInt，也可能是一般 NSNumber，所以一律經 NSNumber 讀（直接轉 KotlinInt 會當掉）。
func v2Ints(_ s: Set<KotlinInt>) -> [Int32] { (s as NSSet).allObjects.map { ($0 as! NSNumber).int32Value }.sorted() }
func v2Ints(_ s: [KotlinInt]) -> [Int32] { (s as NSArray).map { ($0 as! NSNumber).int32Value } }
func v2Has(_ s: Set<KotlinInt>, _ x: Int32) -> Bool { (s as NSSet).contains(NSNumber(value: x)) }
func v2Has(_ s: Set<KotlinInt>?, _ x: Int32) -> Bool { s.map { v2Has($0, x) } ?? false }
func v2Nums(_ a: Any?) -> [Int] {
    if let a = a as? NSArray { return a.map { ($0 as! NSNumber).intValue } }
    if let s = a as? NSSet { return s.allObjects.map { ($0 as! NSNumber).intValue }.sorted() }
    return []
}
/// talkcore 的 Map<Int, X>：鍵一律轉成 Int。
func v2Dict(_ d: Any?) -> [Int: Any] {
    guard let d = d as? NSDictionary else { return [:] }
    var out: [Int: Any] = [:]
    for (k, v) in d { out[(k as! NSNumber).intValue] = v }
    return out
}
func v2Set(_ s: [Int32]) -> Set<KotlinInt> { Set(s.map { KotlinInt(int: $0) }) }

/// iOS 活動畫面登記表（照 Android `ActivityScreens`）：路由規則一樣，畫面逐步補上。
enum V2ActivityScreens {
    /// 活動代號 → (單人儀表路由, 群組儀表路由)。
    static let byModule: [String: (String, String)?] = [
        "dinner": ("dinner", "dinnergroup"), "hike": ("hiking", "hikinggroup"), "ride": ("ride", "ridegroup"),
        "badminton": ("ball", "ballgroup"), "golf": ("golf", "golfgroup"), "custom": nil, "care": ("care", "caregroup"),
    ]
    static let groupRoutes = ["safety": "groups/:id/safety", "draw": "groups/:id/draw"]
    static let launchChoices = ["ride", "hike", "badminton", "golf", "custom", "dinner", "care"]
    static var routes: Set<String> { Set(byModule.values.compactMap { $0 }.flatMap { [$0.0, $0.1] }) }

    static func groupRoute(_ module: String, _ group: Int32) -> String { groupRoutes[module]!.replacingOccurrences(of: ":id", with: "\(group)") }
    static func safetyRoute(_ group: Int32) -> String { groupRoute("safety", group) }
    static func sampleGroup(_ actor: Int32) -> Int32 { -actor }
    static func label(_ module: String) -> String { ActivityModules.shared.activity(id: module)?.label ?? module }
    static func deepLink(_ module: String) -> String { byModule[module]??.0 ?? "all" }

    /// 路由 → (代號, 群組 ID)；:id 還沒填時群組 ID 為 nil。
    static func parseGroupRoute(_ page: String) -> (String, Int32?)? {
        for (module, template) in groupRoutes {
            let parts = template.components(separatedBy: ":id")
            let head = parts[0], tail = parts[1]
            guard page.hasPrefix(head), page.hasSuffix(tail), page.count >= head.count + tail.count else { continue }
            let id = String(page.dropFirst(head.count).dropLast(tail.count))
            if id == ":id" { return (module, nil) }
            guard let n = Int32(id) else { continue }
            return (module, n)
        }
        return nil
    }

    static func canOpenGroup(_ state: V2Workspace, _ actor: Int32, _ group: Int32, _ module: String = "safety") -> Bool {
        (group == sampleGroup(actor) && module == "safety") || state.groups.contains { $0.id == group && v2Has($0.members, actor) }
    }

    static func defaultGroup(_ state: V2Workspace, _ actor: Int32, _ current: Int32?) -> Int32 {
        let mine = state.groups.filter { v2Has($0.members, actor) }
        if let current, mine.contains(where: { $0.id == current }) { return current }
        return mine.first?.id ?? sampleGroup(actor)
    }
}

/// 前一天／後一天（Android `Days`）。
struct Days: View {
    let day: Int64
    let set: (Int64) -> Void
    var body: some View {
        HStack {
            Button { set(day - 1) } label: { Image(systemName: "chevron.left").foregroundStyle(Paper.navy).frame(width: 44, height: 44) }
                .accessibilityLabel("前一天".tr)
            Spacer()
            V2Label(v2DayText(day), 16, Paper.navy, 700, literal: true)
            Spacer()
            Button { set(day + 1) } label: { Image(systemName: "chevron.right").foregroundStyle(Paper.navy).frame(width: 44, height: 44) }
                .accessibilityLabel("後一天".tr)
        }
    }
}

/// 活動卡清單（Android 外殼裡的 `Cards`）。
struct EventCards: View {
    let state: V2Workspace
    let actor: Int32
    let items: [V2Event]
    var posts = false
    let open: (V2Event) -> Void
    var body: some View {
        if items.isEmpty { Note("目前沒有活動") }
        ForEach(items, id: \.id) { e in
            Panel {
                Note(V2ActivityScreens.label(e.module).tr + "  ·  " + v2DayText(e.day) + "  ·  " + v2Phases[Int(e.phase.ordinal)].tr, literal: true)
                Head(e.title)
                Note(((try? state.groupChecked(actor: actor, id: e.group))?.name ?? "") + "  ·  " + e.place, literal: true)
                if posts { ForEach(Array(e.board.enumerated()), id: \.offset) { Note($1, literal: true) } }
                Act("查看活動") { open(e) }
            }
        }
    }
}

/// 發起活動第二段：表單（Android `V2Launch`）。
struct V2Launch: View {
    let groups: [V2Group]
    let gid: Int32
    let actor: Int32
    let today: Int64
    let draft: V2LaunchDraft?
    let submit: ((V2Workspace) throws -> V2Workspace) -> Void
    @State private var selected = -1
    @State private var kind = -1
    @State private var title = ""
    @State private var place = ""
    @State private var day: Int64?
    @State private var min = "1"
    @State private var cap = "6"
    @State private var week = 0
    @State private var radius = 1
    @State private var invited: [Int32]?

    var body: some View {
        let sel = selected >= 0 ? selected : max(0, groups.firstIndex { $0.id == gid } ?? 0)
        let g = groups[Swift.min(sel, groups.count - 1)]
        let choices = V2ActivityScreens.launchChoices
        let k = kind >= 0 ? kind : (choices.firstIndex(of: draft?.module ?? "dinner") ?? 5)
        let who = invited ?? (draft?.scope == 1 ? [actor] : v2Ints(g.members))
        let d = day ?? today
        Head("發起活動")
        Panel {
            Choices(items: groups.map(\.name), selected: sel) { selected = $0; invited = nil }
            Choices(items: choices.map { V2ActivityScreens.label($0).tr }, selected: k) { kind = $0 }
            V2Input(label: "活動名稱", value: Binding(get: { title }, set: { title = String($0.prefix(100)) }))
            Days(day: d) { day = $0 }
            V2Input(label: "集合點", value: Binding(get: { place }, set: { place = String($0.prefix(160)) }))
            Note("到達半徑")
            Choices(items: ["50 m", "100 m", "200 m"], selected: radius) { radius = $0 }
        }
        Panel {
            Note("活動只對指定成員開放")
            ForEach(v2Ints(g.members).filter { $0 != actor }, id: \.self) { p in
                V2Toggle(label: v2Name(p), value: who.contains(p)) { invited = who.contains(p) ? who.filter { $0 != p } : who + [p] }
            }
            V2Input(label: "最少成團人數", value: Binding(get: { min }, set: { min = String($0.filter(\.isNumber).prefix(2)) }))
            V2Input(label: "人數上限", value: Binding(get: { cap }, set: { cap = String($0.filter(\.isNumber).prefix(2)) }))
            Choices(items: ["單次", "每週，共四次"].map(\.tr), selected: week) { week = $0 }
            Act("建立活動", primary: true) {
                let module = choices[k]
                let name = title.trimmingCharacters(in: .whitespaces).isEmpty ? V2ActivityScreens.label(module).tr : title
                let lo = Int32(min) ?? 0, hi = Int32(cap) ?? 0, people = v2Set(who), weeks: Int32 = week == 0 ? 1 : 4
                let r = Int32([50, 100, 200][radius])
                submit { try $0.launchChecked(actor: actor, group: g.id, module: module, title: name, day: d, place: place,
                                              minimum: lo, limit: hi, audience: people, weeks: weeks, radius: r) }
            }
        }
    }
}

/// 活動頁、投票、深度頁（Android `V2EventPage`）。
struct V2EventPage: View {
    let page: String
    let state: V2Workspace
    let actor: Int32
    let e: V2Event
    let now: Int64
    let today: Int64
    let save: V2SaveOk
    let go: (String) -> Void
    let root: (String) -> Void
    @State private var text = ""
    @State private var date: Int64?
    @State private var confirm = false

    private var host: Bool { actor == e.host }
    private var closed: Bool { e.phase == V2Phase.done || e.phase == V2Phase.cancelled }
    private var group: V2Group? { try? state.groupChecked(actor: actor, id: e.group) }
    private var undo: Bool { e.cancelledAt.map { now - $0.int64Value >= 0 && now - $0.int64Value < 86_400_000 } ?? false }

    var body: some View {
        Head(e.title)
        Note((group?.name ?? "") + " · " + v2Name(e.host) + " · " + v2Phases[Int(e.phase.ordinal)].tr, literal: true)
        switch page {
        case "detail": V2Deep(state: state, actor: actor, e: e, now: now, save: save)
        case "draw":
            V2DrawPage(state: state, actor: actor, e: e, now: now, save: save)
            Act("查看活動") { root("event") }
        case "vote": vote
        default: main
        }
    }

    @ViewBuilder private var vote: some View {
        let id = e.id
        Panel {
            Head("群組投票")
            Note(v2DayText(e.day) + " · " + e.place, literal: true)
            let labels = ["贊成", "反對", "棄權"]
            ForEach(Array(V2Vote.entries.enumerated()), id: \.offset) { i, v in
                Note(labels[i].tr + "  \(e.votes.values.filter { $0 == v }.count)", literal: true)
            }
            if e.phase == V2Phase.open {
                Choices(items: labels.map(\.tr), selected: e.votes[KotlinInt(int: actor)].map { Int($0.ordinal) } ?? -1) { i in
                    _ = save { try $0.voteChecked(actor: actor, id: id, vote: V2Vote.entries[i]) }
                }
                if host {
                    let hour = Calendar.current.component(.hour, from: Date())
                    let quiet = !(8...21).contains(hour)
                    let cooldown: Int64 = 14_400_000
                    if quiet { Note("安靜時段") }
                    else if v2Ints(e.audience).contains(where: { $0 != actor && e.canRemind(person: $0, now: now, cooldown: cooldown) }) {
                        Act("提醒未投票者") { _ = save { try $0.remindChecked(actor: actor, id: id, now: now, quiet: quiet, cooldown: cooldown) } }
                    }
                    if e.approved && e.going.count >= Int(e.minimum) {
                        Act("確認成團", primary: true) { if save({ try $0.advanceChecked(actor: actor, id: id) }) { root("event") } }
                    } else { Note("需達最低報名與贊成人數，且贊成多於反對") }
                }
            }
        }
        Act("查看活動") { root("event") }
    }

    @ViewBuilder private var main: some View {
        let id = e.id
        let going = v2Ints(e.going), queue = v2Ints(e.queue), waiting = v2Ints(e.waiting)
        Panel {
            Note(v2DayText(e.day) + " · " + e.place + " · \(e.radius) m", literal: true)
            Head("已報名".tr + "  \(going.count) / \(e.limit)")
            Note(going.isEmpty ? "—" : going.map(v2Name).joined(separator: ", "), literal: true)
            if !waiting.isEmpty { Note("候補".tr + " · " + waiting.map(v2Name).joined(separator: ", "), literal: true) }
            if e.active { Act(queue.contains(actor) ? "取消報名" : "報名", primary: true) { _ = save { try $0.attendChecked(actor: actor, id: id, yes: !queue.contains(actor)) } } }
            if e.phase == V2Phase.open && e.reminders[KotlinInt(int: actor)] != nil && e.votes[KotlinInt(int: actor)] == nil { Note("請投票") }
            Act("群組投票") { go("vote") }
            Act(V2ActivityScreens.label(e.module)) { go("detail") }
            if host && e.phase == V2Phase.confirmed && going.count >= Int(e.minimum) { Act("開始活動", primary: true) { _ = save { try $0.advanceChecked(actor: actor, id: id) } } }
            if host && e.phase == V2Phase.running { Act("結束活動", primary: true) { _ = save { try $0.advanceChecked(actor: actor, id: id) } } }
        }
        if e.drawEnabled { V2DrawCard(e: e, actor: actor) { go("draw") } }
        Panel {
            Head("佈告")
            ForEach(Array(e.board.enumerated()), id: \.offset) { Note($1, literal: true) }
            ForEach(Array(e.checklist.enumerated()), id: \.offset) { i, item in
                let on = v2Has(e.checked, Int32(i))
                if closed { Note((on ? "✓ " : "○ ") + item, literal: true) }
                else { V2Toggle(label: item, value: on) { _ = save { try $0.checkChecked(actor: actor, id: id, index: Int32(i)) } } }
            }
            if host && !closed {
                V2Input(label: "佈告或清單內容", value: $text)
                if !text.trimmingCharacters(in: .whitespaces).isEmpty {
                    Act("發布佈告", primary: true) { if save({ try $0.addChecked(actor: actor, id: id, text: text, task: false) }) { text = "" } }
                    Act("加入清單") { if save({ try $0.addChecked(actor: actor, id: id, text: text, task: true) }) { text = "" } }
                    if group?.assistants == true && e.active && (state.permissions[KotlinInt(int: actor)]?.contains("board") ?? false) {
                        Act("送到建議待確認") { if save({ try $0.proposeChecked(actor: actor, id: id, text: text, now: now) }) { root("suggestions") } }
                    }
                }
            }
            Act("查看佈告") { root("board") }
        }
        if host { hostPanel }
        if !host && (!closed || undo) && group?.manages(p: actor) == true {
            Panel {
                if !closed { cancelButtons }
                if undo { Act("復原活動") { _ = save { try $0.restoreChecked(actor: actor, id: id, now: Int64(Date().timeIntervalSince1970 * 1000)) } } }
            }
        }
    }

    @ViewBuilder private var cancelButtons: some View {
        if confirm { Act("確認取消活動") { _ = save { try $0.cancelChecked(actor: actor, id: e.id, now: now) } } }
        else { Act("取消活動") { confirm = true } }
    }

    @ViewBuilder private var hostPanel: some View {
        let id = e.id
        let d = date ?? e.day
        Panel {
            Days(day: d) { date = $0 }
            if e.active && d != e.day {
                Act("改期並重新報名") { _ = save { try $0.rescheduleChecked(actor: actor, id: id, day: d, series: false) } }
                if state.events.contains(where: { $0.series == e.series && $0.id != id && $0.active }) {
                    Act("整系列改期") { _ = save { try $0.rescheduleChecked(actor: actor, id: id, day: d, series: true) } }
                }
            }
            Act("再發起") { if save({ try $0.repeatChecked(actor: actor, id: id, day: Swift.max(d, today)) }) { root("all") } }
            if !closed { cancelButtons }
            if undo { Act("復原活動") { _ = save { try $0.restoreChecked(actor: actor, id: id, now: Int64(Date().timeIntervalSince1970 * 1000)) } } }
            if !closed, let g = group {
                let heirs = v2Ints(e.audience).filter { v2Has(g.members, $0) && $0 != actor }
                if !heirs.isEmpty {
                    Note("轉移主辦")
                    ForEach(heirs, id: \.self) { p in
                        Act("轉移主辦給 {0}".trf(v2Name(p))) { _ = save { try $0.transferHostChecked(actor: actor, id: id, to: p) } }
                    }
                }
            }
        }
    }
}

/// 活動深度頁（Android `V2Deep`）：資料都經 talkcore 模組動作改。
struct V2Deep: View {
    let state: V2Workspace
    let actor: Int32
    let e: V2Event
    let now: Int64
    let save: V2SaveOk
    @State private var solo = false
    @State private var who = -1
    @State private var text = ""
    @State private var note = ""
    @State private var cost: String?
    @State private var player = 0
    @State private var hole = 0

    private var members: [Int32] { v2Ints(e.audience) }
    private var family: Bool { e.module == "custom" }

    private func data() -> Any? { state.data(actor: actor, id: e.id, solo: solo, module: e.info.module) }
    private var canEdit: Bool { (solo || actor == e.host) && e.phase != V2Phase.cancelled && e.phase != V2Phase.done }
    private func act(_ action: ModuleAction, personal: Bool? = nil) {
        let id = e.id, p = personal ?? solo
        _ = save { try $0.actChecked(actor: actor, id: id, solo: p, action: action, now: now) }
    }

    var body: some View {
        let w = who >= 0 ? who : Swift.max(0, members.firstIndex(of: actor) ?? 0)
        Head(V2ActivityScreens.label(e.module).tr)
        if family { Choices(items: members.map(v2Name), selected: w) { who = $0 } }
        else { Choices(items: ["群組", "個人"].map(\.tr), selected: solo ? 1 : 0) { solo = $0 == 1; text = ""; cost = nil } }
        if !canEdit && !family { Note("群組資料由發起人管理") }
        Panel { module(w) }
        if e.module == "dinner" { SavedDinner(state: state, e: e, actor: actor, solo: solo, save: save, now: now).id("\(solo)") }
        if e.module == "care" { SavedCare(state: state, e: e, actor: actor, solo: solo, save: save, now: now).id("\(solo)") }
        if e.module == "dinner" || e.module == "care" { notes }
    }

    @ViewBuilder private func module(_ w: Int) -> some View {
        switch e.module {
        case "ride", "hike":
            if let d = data() as? TrackDetail {
                let s = d.reading(now: now)
                let hike = e.module == "hike"
                Note("合成定位".tr + " · " + e.place, literal: true)
                Head((s.map { "\($0.metres)" } ?? "--") + " m   ·   " + (s.map { "\($0.speed)" } ?? "--") + " km/h")
                if hike {
                    Note("海拔".tr + " " + (s.map { "\($0.altitude)" } ?? "--") + " m  ·  " + "爬升".tr + " \(d.ascent) m", literal: true)
                    Note("步數".tr + " " + (s.map { "\($0.steps)" } ?? "--"), literal: true)
                    Note("離線時無法保證送出求救訊息")
                }
                Note(d.arrived(radius: e.radius, now: now) ? "已到達" : "尚未確認到達")
                if canEdit {
                    Act("新增模擬定位", primary: true) {
                        let i = Int32(d.track.count + 1)
                        act(TrackAction.Add(sample: V2Sample(at: Int64(Date().timeIntervalSince1970 * 1000), altitude: 100 + i * 3,
                                                             remaining: Swift.max(0, 160 - i * 40), accuracy: 8, speed: hike ? 4 : 18,
                                                             metres: i * 40, steps: i * 55)))
                    }
                }
            }
        case "badminton":
            if let d = data() as? BadmintonDetail {
                if canEdit && d.games.isEmpty && d.left + d.right == 0 {
                    V2Toggle(label: "雙打", value: d.doubles) { act(BadmintonAction.Doubles(on: !d.doubles)) }
                }
                Head("A   \(d.left)  :  \(d.right)   B")
                Note("發球".tr + " · " + (d.serveLeft ? "A" : "B"), literal: true)
                ForEach(Array(d.games.enumerated()), id: \.offset) { Note($1, literal: true) }
                if canEdit && Swift.max(d.leftWins, d.rightWins) < 2 {
                    Act("A +1", primary: true) { act(BadmintonAction.Point(a: true)) }
                    Act("B +1") { act(BadmintonAction.Point(a: false)) }
                }
            }
        case "golf":
            if let d = data() as? GolfDetail {
                let count = solo ? 1 : Swift.min(Int(e.limit), 16)
                Choices(items: (0..<count).map { "\(Character(UnicodeScalar(65 + $0 / 4)!))\($0 % 4 + 1)" }, selected: player) { player = $0 }
                Choices(items: (1...18).map(String.init), selected: hole) { hole = $0 }
                let scores = d.holes[KotlinInt(int: Int32(player))].map(v2Ints)
                Head("總桿".tr + " \(scores?.reduce(0, +) ?? 0)")
                Note("本洞".tr + " " + (scores.flatMap { $0[safe: hole] }.map { "\($0)" } ?? "—"), literal: true)
                if canEdit {
                    V2Input(label: "桿數", value: Binding(get: { text }, set: { text = String($0.filter(\.isNumber).prefix(2)) }))
                    if (Int32(text) ?? 0) > 0 {
                        Act("儲存", primary: true) { act(GolfAction.Stroke(player: Int32(player), hole: Int32(hole), strokes: Int32(text)!)); text = "" }
                    }
                }
            }
        case "custom":
            if let d = data() as? CustomDetail, let person = members[safe: w] {
                Head(v2Name(person))
                Note(d.fresh(person: person, now: now) ? "一小時內已回報" : "尚無近期回報")
                if person == actor && (e.active || e.phase == V2Phase.running) {
                    Act("回報平安", primary: true) { act(CustomAction.Report(), personal: false) }
                }
            }
        case "dinner":
            if let d = data() as? DinnerDetail {
                let count = solo ? 1 : e.going.count
                Head("分帳".tr + " · \(count)")
                if count > 0 { Note(v2Ints(d.split(count: Int32(count))).map(String.init).joined(separator: "  /  "), literal: true) }
                if canEdit {
                    let c = cost ?? "\(d.expense)"
                    V2Input(label: "總費用", value: Binding(get: { c }, set: { cost = String($0.filter(\.isNumber).prefix(8)) }))
                    if !c.isEmpty { Act("更新分帳") { act(DinnerAction.Expense(total: Int32(c) ?? 0)) } }
                }
                ForEach(d.diet.keys.map(\.int32Value).sorted(), id: \.self) { p in
                    Note(v2Name(p) + " · " + (d.diet[KotlinInt(int: p)] ?? ""), literal: true)
                }
                if e.active || e.phase == V2Phase.running {
                    V2Input(label: "菜單偏好", value: $text)
                    if !text.trimmingCharacters(in: .whitespaces).isEmpty {
                        Act(solo ? "儲存" : "分享給受邀者") { act(DinnerAction.Diet(text: text)); text = "" }
                    }
                }
            }
        case "care":
            if let d = data() as? CareDetail {
                Note("人工輸入")
                Note("陪診".tr + " · " + v2Ints(d.companions).map(v2Name).joined(separator: ", "), literal: true)
                if canEdit {
                    ForEach(members.filter { !solo || $0 == actor }, id: \.self) { p in
                        let on = v2Has(d.companions, p)
                        V2Toggle(label: v2Name(p), value: on) { act(CareAction.Escort(person: p, on: !on)) }
                    }
                }
            }
        default:
            EmptyView()
        }
    }

    @ViewBuilder private var notes: some View {
        let dinner = e.module == "dinner"
        let list = dinner ? (data() as? DinnerDetail)?.notes ?? [] : (data() as? CareDetail)?.notes ?? []
        Panel {
            Head(dinner ? "過敏與餐廳備註" : "藥單與醫囑來源")
            ForEach(Array(list.enumerated()), id: \.offset) { Note($1, literal: true) }
            if canEdit {
                V2Input(label: "備註", value: $note)
                if !note.trimmingCharacters(in: .whitespaces).isEmpty {
                    Act(solo ? "儲存" : "分享給受邀者") {
                        act(dinner ? DinnerAction.Note(text: note) : CareAction.Note(text: note)); note = ""
                    }
                }
            }
        }
    }
}

/// 成員與角色（Android 外殼 "manage"）。
struct V2Manage: View {
    let state: V2Workspace
    let actor: Int32
    let g: V2Group
    let now: Int64
    let save: V2SaveOk
    let go: (String, Bool) -> Void
    var body: some View {
        let gid = g.id
        let people = (1..<Int32(v2People.count)).map { $0 }
        Head(g.name)
        if g.manages(p: actor) {
            Panel {
                Head("群組設定")
                V2Toggle(label: "所有成員可發起活動", value: g.anyoneHosts) { _ = save { try $0.configureChecked(actor: actor, id: gid, anyoneHosts: !g.anyoneHosts, adminsInvite: g.adminsInvite, assistants: g.assistants) } }
                V2Toggle(label: "只有管理者能邀請", value: g.adminsInvite) { _ = save { try $0.configureChecked(actor: actor, id: gid, anyoneHosts: g.anyoneHosts, adminsInvite: !g.adminsInvite, assistants: g.assistants) } }
            }
        }
        ForEach(people, id: \.self) { who in
            let k = KotlinInt(int: who)
            let member = g.members.contains(k), admin = g.admins.contains(k)
            let role = who == g.owner ? "群主" : admin ? "管理者" : member ? "成員" : ""
            Panel {
                Head(v2Name(who) + (role.isEmpty ? "" : " · " + role.tr))
                if who == actor {
                    if member { Act("退出群組") { if save({ try $0.leaveChecked(actor: actor, id: gid) }) { go("groups", true) } } }
                } else if member {
                    if actor == g.owner {
                        Act(admin ? "撤銷管理者" : "設為管理者") { _ = save { try $0.setAdminChecked(actor: actor, id: gid, target: who, admin: !admin) } }
                        Act("轉移群主") { _ = save { try $0.transferOwnerChecked(actor: actor, id: gid, to: who) } }
                    }
                    if who != g.owner && (actor == g.owner || (v2Has(g.admins, actor) && !admin)) {
                        Act("移出群組") { _ = save { try $0.removeChecked(actor: actor, id: gid, target: who) } }
                    }
                } else if !g.canInvite(p: actor) {
                    Note("只有管理者能邀請")
                } else if g.invited.contains(k) {
                    Act("撤回邀請") { _ = save { try $0.inviteChecked(actor: actor, id: gid, targets: g.invited.subtracting([k]), now: now) } }
                } else {
                    Act("邀請") { _ = save { try $0.inviteChecked(actor: actor, id: gid, targets: g.invited.union([k]), now: now) } }
                }
            }
        }
    }
}

/// 群組佈告欄（Android 外殼 "groupBoard"）：群組貼文＋這個群組的活動佈告。
struct V2GroupBoard: View {
    let state: V2Workspace
    let actor: Int32
    let group: V2Group?
    let visible: [V2Event]
    let save: V2SaveOk
    let open: (V2Event) -> Void
    @State private var text = ""
    var body: some View {
        if let g = group {
            ForEach(state.posts(group: g.id, actor: actor), id: \.id) { p in
                Panel {
                    Note((p.author == 0 ? "大D".tr : v2Name(p.author)) + (p.pinned ? " · " + "置頂".tr : ""), literal: true)
                    V2Label(p.text, 16, Paper.navy, 500, literal: true).accessibilityIdentifier("groupPost\(p.id)")
                    if g.manages(p: actor) { Act(p.pinned ? "取消置頂" : "置頂") { _ = save { try $0.pinPostChecked(group: g.id, actor: actor, id: p.id, pinned: !p.pinned) } } }
                    if p.author == actor || g.manages(p: actor) { Act("刪除") { _ = save { try $0.deletePostChecked(group: g.id, actor: actor, id: p.id) } } }
                }
            }
            V2Input(label: "佈告內容", value: $text)
            if !text.trimmingCharacters(in: .whitespaces).isEmpty {
                Act("發布佈告", primary: true) {
                    if save({ try $0.postToGroupChecked(group: g.id, actor: actor, text: text, now: Int64(Date().timeIntervalSince1970 * 1000)) }) { text = "" }
                }
            }
        }
        EventCards(state: state, actor: actor,
                   items: visible.filter { $0.group == group?.id && (!$0.board.isEmpty || $0.phase == V2Phase.confirmed) }.sorted { $0.id > $1.id },
                   posts: true, open: open)
    }
}

/// 好友邀請（Android 外殼 "friendRequests"）。
struct V2FriendRequests: View {
    let state: V2Workspace
    let actor: Int32
    let save: V2SaveOk
    let go: (String) -> Void
    var body: some View {
        ForEach((1..<Int32(v2People.count)).filter { $0 != actor }, id: \.self) { who in
            Panel {
                Head(v2Name(who))
                if state.linked(a: actor, b: who) {
                    Act("對話") { if let room = try? state.directRoomChecked(actor: actor, peer: who) { go("chat/\(room)") } }
                } else if v2Has(state.friendRequests, V2Workspace.companion.pair(a: who, b: actor)) {
                    Act("接受邀請") { _ = save { try $0.friendChecked(a: actor, b: who, accept: true) } }
                } else if v2Has(state.friendRequests, V2Workspace.companion.pair(a: actor, b: who)) {
                    Note("已邀請")
                } else {
                    Act("邀請好友") { _ = save { try $0.friendChecked(a: actor, b: who, accept: false) } }
                }
            }
        }
    }
}

/// 記錄（Android 外殼 "records"）：活動與飲食的搜尋。錄音紀錄在 iOS 的「錄音」分頁。
struct V2Records: View {
    let state: V2Workspace
    let actor: Int32
    let visible: [V2Event]
    let open: (V2Event) -> Void
    let go: (String) -> Void
    @State private var q = ""
    @ObservedObject private var store = MeetingStore.shared
    var body: some View {
        let query = q.trimmingCharacters(in: .whitespaces)
        Head("記錄")
        V2Input(label: "搜尋活動、群組、人物或日期", value: $q)
        Act("錄音") { go("record") }
        EventCards(state: state, actor: actor, items: visible.filter { e in
            query.isEmpty || [e.title, e.place, (try? state.groupChecked(actor: actor, id: e.group))?.name ?? "", v2DayText(e.day),
                              v2Ints(e.going).map(v2Name).joined(separator: ", ")].contains { $0.localizedCaseInsensitiveContains(query) }
        }, open: open)
        ForEach(state.meals.filter { $0.owner == actor && (query.isEmpty || $0.title.localizedCaseInsensitiveContains(query)) }, id: \.self) { meal in
            Act(meal.title + " · " + v2DayText(meal.day)) { go("food") }
        }
        // 錄音（Android：飲食記錄開舊頁，其他開新版錄音明細）
        ForEach(store.meetings.filter { query.isEmpty || $0.title.localizedCaseInsensitiveContains(query) }) { m in
            Act(m.title) { go((m.isFood ? "detail:" : "rec/") + m.id) }
        }
    }
}

/// 活動深度儀表頁（Android `ActivityScreens.forRoute`）：路由 → 單人／群組版。
struct V2Dashboard: View {
    let route: String
    let open: (String) -> Void
    var body: some View {
        let entry = V2ActivityScreens.byModule.first { $0.value?.0 == route || $0.value?.1 == route }
        let team = entry?.value?.1 == route
        switch entry?.key {
        case "dinner": DinnerBody(group: team, open: open)
        case "care": CareBody(group: team, open: open)
        case "hike": HikeBody(group: team, open: open)
        case "ride": RideBody(group: team, open: open)
        case "badminton": BallBody(group: team, open: open)
        case "golf": GolfBody(group: team, open: open)
        default: ScrollView { V2NotPorted(page: route) { open("back") }.padding(16) }
        }
    }
}
