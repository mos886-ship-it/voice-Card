import SwiftUI
import TalkCore
import Security

/// 爬梯子・骰子（照 Android `V2Draw.kt`）。規則全在 talkcore Draw／DrawModule；這裡只有畫面。

private var laneColors: [Color] { [Paper.blue, Paper.red, Paper.green, Paper.gold, Paper.navy, v2Tint(0xFF7A4FA0)] }
private func clock(_ t: Int64) -> String {
    let f = DateFormatter(); f.dateFormat = "HH:mm"
    return f.string(from: Date(timeIntervalSince1970: Double(t) / 1000))
}

/// DrawRound 的欄位經 NSNumber 讀（見 `v2Ints`）。
private extension DrawRound {
    var who: [Int32] { v2Nums(people).map(Int32.init) }
    var lanes: [Int32: Int] { v2Dict(picks).reduce(into: [:]) { $0[Int32($1.key)] = ($1.value as! NSNumber).intValue } }
    func rollsOf(_ p: Int32) -> [[Int]] { ((v2Dict(rolls)[Int(p)] as? NSArray) ?? []).map { v2Nums($0) } }
    var order: [Int32] { v2Nums(result).map(Int32.init) }
    var waiting: Set<Int32> { Set(v2Nums(waitingFor()).map(Int32.init)) }
    var tiers: [[Int32]] { (standing() as NSArray).map { v2Nums($0).map(Int32.init) } }
    var proxies: [Int32: Bool] { v2Dict(proxy).reduce(into: [:]) { $0[Int32($1.key)] = ($1.value as! NSNumber).boolValue } }
    var due: Int64 { deadline?.int64Value ?? .max }
    var rungs: [[Bool]] { (Draw.shared.ladder(seed: seed, n: Int32(who.count)) as NSArray).map { (($0 as! NSArray)).map { ($0 as! NSNumber).boolValue } } }
    func path(_ start: Int) -> [Int] { v2Nums(Draw.shared.path(rungs: Draw.shared.ladder(seed: seed, n: Int32(who.count)), lane: Int32(start))) }
}
private func typeName(_ r: DrawRound) -> String { r.type == DrawType.ladder ? "爬梯子".tr : "骰子比大小".tr }
private func sums(_ r: DrawRound, _ p: Int32, _ sep: String) -> String {
    r.rollsOf(p).map { "\($0.reduce(0, +))" }.joined(separator: sep)
}

/// 代選／代擲／排除的紀錄；沒有就是 nil。
private func drawNotes(_ r: DrawRound) -> String? {
    let proxy = r.proxies.filter { $0.value }.keys.sorted()
    let out = r.proxies.filter { !$0.value }.keys.sorted()
    var notes: [String] = []
    if !proxy.isEmpty { notes.append((r.type == DrawType.ladder ? "大D 代選" : "代擲").tr + "：" + proxy.map(v2Name).joined(separator: "、")) }
    if !out.isEmpty { notes.append("排除".tr + "：" + out.map(v2Name).joined(separator: "、")) }
    return notes.isEmpty ? nil : notes.joined(separator: "；")
}

/// 寫進佈告的揭曉結果（一則）。
func drawBoardText(_ r: DrawRound) -> String {
    let head = "第 {0} 次".trf(Int(r.no)) + " · " + typeName(r) + "："
    let notes = drawNotes(r).map { "（\($0)）" } ?? ""
    if r.type == DrawType.ladder {
        return "🪜 " + head + r.who.map { p in v2Name(p) + " → " + outcome(r, p) }.joined(separator: "、") + notes
    }
    let body = r.order.enumerated().map { "\($0 + 1). " + v2Name($1) + " " + sums(r, $1, "→") }.joined(separator: "、")
    return "🎲 " + head + (r.high ? "比大".tr : "比小".tr) + " · " + body + notes
}

private func outcome(_ r: DrawRound, _ p: Int32) -> String {
    guard let o = r.outcomeOf(person: p) else { return "" }
    return o.isEmpty ? "（空白）".tr : o
}

/// 活動頁上的抽籤卡。
struct V2DrawCard: View {
    let e: V2Event
    let actor: Int32
    let open: () -> Void
    var body: some View {
        let d = e.draw
        Panel {
            Head("爬梯子・骰子")
            if let cur = d.current {
                let total = cur.who.count
                let done = cur.type == DrawType.ladder ? cur.lanes.count : total - cur.waiting.count
                Note(typeName(cur) + " · " + (cur.type == DrawType.ladder ? "已選 {0} / {1} 人" : "已擲 {0} / {1} 人").trf(done, total)
                     + " · " + "期限 {0}".trf(clock(cur.deadline?.int64Value ?? 0)), literal: true)
                if cur.waiting.contains(actor) { Note("輪到你了") }
            } else if let last = d.rounds.last {
                Note(drawBoardText(last), literal: true)
            } else {
                Note("用爬梯子或擲骰子，公平決定誰買單、分隊或順序。")
            }
            Act("打開爬梯子・骰子", click: open)
        }
    }
}

/// 活動抽籤頁。
struct V2DrawPage: View {
    let state: V2Workspace
    let actor: Int32
    let e: V2Event
    let now: Int64
    let save: V2SaveOk
    var body: some View {
        if let g = try? state.groupChecked(actor: actor, id: e.group) {
            let open = e.phase != V2Phase.done && e.phase != V2Phase.cancelled
            let id = e.id
            DrawScreen(d: e.draw, scope: v2Ints(e.audience).filter { v2Has(g.members, $0) }, defaults: v2Ints(e.going),
                       actor: actor, now: now,
                       canStart: open && Draw.shared.canStart(actor: actor, host: e.host, owner: g.owner, anyoneHosts: g.anyoneHosts, going: e.going, admins: g.admins),
                       open: open, cannot: "主辦或群組管理者可以發起抽籤。") { a in
                save { try $0.drawChecked(actor: actor, id: id, action: a, now: v2NowMs(), describe: drawBoardText) }
            }
        }
    }
}

/// 群組頁抽籤：群組任何成員都能發起，揭曉寫進群組佈告。
struct GroupDrawPage: View {
    let state: V2Workspace
    let actor: Int32
    let save: V2SaveOk
    let group: Int32
    let open: (String) -> Void
    var body: some View {
        if let g = state.groups.first(where: { $0.id == group && v2Has($0.members, actor) }) {
            Note(g.name, literal: true)
            DrawScreen(d: state.groupDraw(group: group, actor: actor), scope: v2Ints(g.members), defaults: v2Ints(g.members), actor: actor,
                       now: v2NowMs(), canStart: true, open: true, cannot: "") { a in
                save { try $0.groupDrawChecked(group: group, actor: actor, action: a, now: v2NowMs(), describe: drawBoardText) }
            }
            .accessibilityIdentifier("groupDrawPage")
        }
    }
}

func v2NowMs() -> Int64 { Int64(Date().timeIntervalSince1970 * 1000) }

private struct DrawScreen: View {
    let d: DrawDetail
    let scope: [Int32]
    let defaults: [Int32]
    let actor: Int32
    let now: Int64
    let canStart: Bool
    let open: Bool
    let cannot: String
    let act: (DrawAction) -> Bool
    var body: some View {
        Head("爬梯子・骰子")
        Note("結果由開始時產生的隨機種子決定，揭曉前誰都看不到；揭曉後鎖定，重抽會留下紀錄。")
        if let cur = d.current {
            if cur.type == DrawType.ladder { LadderLive(r: cur, actor: actor, now: now, act: act) }
            else { DiceLive(r: cur, actor: actor, now: now, act: act) }
        } else if canStart {
            DrawSetup(defaults: defaults.filter { scope.contains($0) }, scope: scope, no: d.rounds.count + 1, act: act).id(d.rounds.count)
        } else if open && !cannot.isEmpty {
            Note(cannot)
        }
        let done = d.rounds.filter(\.revealed).reversed()
        ForEach(Array(done.enumerated()), id: \.element.no) { i, r in RoundResult(r: r, latest: i == 0) }
    }
}

private func secureSeed() -> Int64 {
    var v: Int64 = 0
    _ = withUnsafeMutableBytes(of: &v) { SecRandomCopyBytes(kSecRandomDefault, 8, $0.baseAddress!) }
    return v
}

private struct DrawSetup: View {
    let defaults: [Int32]
    let scope: [Int32]
    let no: Int
    let act: (DrawAction) -> Bool
    @State private var type = -1
    @State private var picked: [Int32]?
    @State private var minutes = 1
    @State private var outcomes = ["買單".tr]
    @State private var dice = 0
    @State private var high = 0
    var body: some View {
        Panel {
            if no > 1 { Note("再抽一次會成為第 {0} 次，之前的結果都會保留。".trf(no), literal: true) }
            if type < 0 {
                Act("爬梯子", primary: true) { type = 0 }
                Act("骰子比大小") { type = 1 }
            } else {
                setup
            }
        }
    }

    @ViewBuilder private var setup: some View {
        let pick = picked ?? defaults
        Head(type == 0 ? "爬梯子" : "骰子比大小")
        Note("參加的人")
        ForEach(scope.sorted(), id: \.self) { p in
            V2Toggle(label: v2Name(p), value: pick.contains(p)) { picked = pick.contains(p) ? pick.filter { $0 != p } : pick + [p] }
        }
        if type == 0 {
            Note("結果（數量跟人數一樣，空白＝沒事）")
            ForEach(0..<pick.count, id: \.self) { i in
                V2Input(label: "結果".tr + " \(i + 1)", value: Binding(get: { outcomes[safe: i] ?? "" }, set: { text in
                    var list = outcomes
                    while list.count <= i { list.append("") }
                    list[i] = String(text.prefix(40)); outcomes = list
                }))
            }
        } else {
            Choices(items: ["1 顆", "2 顆", "3 顆"].map(\.tr), selected: dice) { dice = $0 }
            Choices(items: ["比大", "比小"].map(\.tr), selected: high) { high = $0 }
        }
        Note("每人作答期限")
        Choices(items: ["5 分鐘", "10 分鐘", "30 分鐘"].map(\.tr), selected: minutes) { minutes = $0 }
        let mins = Int32([5, 10, 30][minutes])
        let max = Int(type == 0 ? Draw.shared.LADDER_MAX : Draw.shared.DICE_MAX)
        if pick.count < 2 || pick.count > max { Note("至少 2 人，最多 {0} 人".trf(max), literal: true) }
        else {
            Act(type == 0 ? "開始爬梯子" : "開始擲骰子", primary: true) {
                let people = pick.map { KotlinInt(int: $0) }
                let action: DrawAction = type == 0
                    ? DrawAction.Ladder(people: people, outcomes: (0..<pick.count).map { outcomes[safe: $0] ?? "" }, seed: secureSeed(), minutes: mins)
                    : DrawAction.Dice(people: people, dice: Int32(dice + 1), high: high == 0, seed: secureSeed(), minutes: mins)
                if act(action) { type = -1 }
            }
        }
        Act("返回") { type = -1 }
    }
}

private struct LadderLive: View {
    let r: DrawRound
    let actor: Int32
    let now: Int64
    let act: (DrawAction) -> Bool
    var body: some View {
        let left = r.waiting.sorted()
        Panel {
            Head("第 {0} 次".trf(Int(r.no)) + " · " + "爬梯子".tr)
            Note("已選 {0} / {1} 人".trf(r.lanes.count, r.who.count) + " · " + "期限 {0}".trf(clock(r.deadline?.int64Value ?? 0)), literal: true)
            LadderView(r: r, progress: 1, revealed: false)
            if r.who.contains(actor) && r.lanes[actor] == nil {
                Note("選一條起點（選了不能改）")
                let taken = Set(r.lanes.values)
                let free = (0..<r.who.count).filter { !taken.contains($0) }
                Choices(items: free.map { "第 {0} 條".trf($0 + 1) }, selected: -1) { i in _ = act(DrawAction.Pick(lane: Int32(free[i]))) }
            }
            if !left.isEmpty { Note("還沒選：".tr + left.map(v2Name).joined(separator: "、"), literal: true) }
            if left.isEmpty && (r.who.contains(actor) || actor == r.starter) { Act("揭曉", primary: true) { _ = act(DrawAction.Reveal()) } }
            else if actor == r.starter && now >= r.due { Act("期限到，大D 代選並揭曉", primary: true) { _ = act(DrawAction.Reveal()) } }
        }
    }
}

private struct DiceLive: View {
    let r: DrawRound
    let actor: Int32
    let now: Int64
    let act: (DrawAction) -> Bool
    var body: some View {
        let waiting = r.waiting
        Panel {
            Head("第 {0} 次".trf(Int(r.no)) + " · " + "骰子比大小".tr)
            Note((r.high ? "比大".tr : "比小".tr) + " · " + "{0} 顆".trf(Int(r.dice)) + " · " + "期限 {0}".trf(clock(r.deadline?.int64Value ?? 0)), literal: true)
            if let last = r.rollsOf(actor).last { DiceFaces(faces: last) }
            if waiting.contains(actor) { Act(r.rollsOf(actor).isEmpty ? "擲骰子" : "同點加擲", primary: true) { _ = act(DrawAction.Roll()) } }
            Standing(r: r, waiting: waiting)
            if actor == r.starter && now >= r.due {
                ForEach(waiting.sorted(), id: \.self) { p in
                    Act("代擲".tr + " " + v2Name(p)) { _ = act(DrawAction.Settle(person: p, proxy: true)) }
                    Act("排除".tr + " " + v2Name(p)) { _ = act(DrawAction.Settle(person: p, proxy: false)) }
                }
            }
        }
    }
}

private struct Standing: View {
    let r: DrawRound
    let waiting: Set<Int32>
    var body: some View {
        let tiers = r.tiers
        let ranks = tiers.indices.map { i in 1 + tiers.prefix(i).map(\.count).reduce(0, +) }
        ForEach(Array(tiers.enumerated()), id: \.offset) { i, tier in
            if tier.allSatisfy({ waiting.contains($0) && r.rollsOf($0).isEmpty }) {
                Note("還沒擲：".tr + tier.map(v2Name).joined(separator: "、"), literal: true)
            } else if tier.count > 1 {
                Note("同點加擲中：".tr + tier.map { v2Name($0) + " " + sums(r, $0, " → ") }.joined(separator: "、"), literal: true)
            } else {
                Note("\(ranks[i]). " + v2Name(tier[0]) + "  " + sums(r, tier[0], " → "), literal: true)
            }
        }
    }
}

private struct RoundResult: View {
    let r: DrawRound
    let latest: Bool
    @State private var progress: CGFloat = -1
    var body: some View {
        let p = progress < 0 ? (latest ? 0 : 1) : progress
        Panel {
            Head("第 {0} 次".trf(Int(r.no)) + " · " + typeName(r) + " · " + "已揭曉".tr)
            if r.type == DrawType.ladder {
                if p < 1 { Act("略過動畫") { var t = Transaction(); t.disablesAnimations = true; withTransaction(t) { progress = 1 } } }
                LadderView(r: r, progress: p, revealed: true)
                if p >= 1 { ForEach(r.who, id: \.self) { person in Note(v2Name(person) + " → " + outcome(r, person), literal: true) } }
            } else {
                if let win = r.order.first, let last = r.rollsOf(win).last { DiceFaces(faces: last) }
                ForEach(Array(r.order.enumerated()), id: \.offset) { i, person in
                    Note("\(i + 1). " + v2Name(person) + "  " + sums(r, person, " → "), literal: true)
                }
            }
            if let n = drawNotes(r) { Note(n, literal: true) }
        }
        .onAppear {
            guard progress < 0 else { return }
            progress = latest ? 0 : 1
            if latest {
                withAnimation(.linear(duration: 2.4)) { progress = 1 }
                DispatchQueue.main.asyncAfter(deadline: .now() + 2.45) { progress = 1 }
            }
        }
    }
}

/// 一個人從起點走到終點的折線。
private struct LadderTrail: Shape {
    let points: [CGPoint]   // 0…1 座標
    func path(in rect: CGRect) -> Path {
        var p = Path()
        guard let first = points.first else { return p }
        p.move(to: CGPoint(x: first.x * rect.width, y: first.y * rect.height))
        for pt in points.dropFirst() { p.addLine(to: CGPoint(x: pt.x * rect.width, y: pt.y * rect.height)) }
        return p
    }
}

/// 上方人名、下方結果；揭曉前不畫橫槓、結果遮住。
private struct LadderView: View {
    let r: DrawRound
    let progress: CGFloat
    let revealed: Bool
    var body: some View {
        let people = r.who
        let n = people.count
        var byLane: [Int: Int32] = [:]
        for (p, lane) in r.lanes { byLane[lane] = p }
        let rungs = r.rungs
        let x = { (lane: Int) -> CGFloat in (CGFloat(lane) + 0.5) / CGFloat(n) }
        let rowY = { (i: Int) -> CGFloat in CGFloat(i + 1) / CGFloat(rungs.count + 1) }
        return VStack(spacing: 0) {
            HStack(spacing: 0) {
                ForEach(0..<n, id: \.self) { lane in
                    let who = byLane[lane]
                    let color = who.map { w in laneColors[(people.firstIndex(of: w) ?? 0) % laneColors.count] } ?? Paper.muted
                    V2Label(who.map(v2Name) ?? "？", 13, color, 900, align: .center, maxLines: 1, literal: true).frame(maxWidth: .infinity)
                }
            }
            ZStack {
                Canvas { ctx, size in
                    for lane in 0..<n {
                        var p = Path(); p.move(to: CGPoint(x: x(lane) * size.width, y: 0)); p.addLine(to: CGPoint(x: x(lane) * size.width, y: size.height))
                        ctx.stroke(p, with: .color(Paper.darkLine), style: StrokeStyle(lineWidth: 3, lineCap: .round))
                    }
                    guard revealed else { return }
                    for (i, row) in rungs.enumerated() {
                        for (gap, on) in row.enumerated() where on {
                            var p = Path()
                            p.move(to: CGPoint(x: x(gap) * size.width, y: rowY(i) * size.height))
                            p.addLine(to: CGPoint(x: x(gap + 1) * size.width, y: rowY(i) * size.height))
                            ctx.stroke(p, with: .color(Paper.darkLine), style: StrokeStyle(lineWidth: 3, lineCap: .round))
                        }
                    }
                }
                if revealed {
                    ForEach(Array(people.enumerated()), id: \.offset) { pi, person in
                        if let start = r.lanes[person] {
                            let lanes = r.path(start)
                            let pts = [CGPoint(x: x(start), y: 0)] + rungs.indices.flatMap { i in
                                [CGPoint(x: x(lanes[i]), y: rowY(i)), CGPoint(x: x(lanes[i + 1]), y: rowY(i))]
                            } + [CGPoint(x: x(lanes.last ?? start), y: 1)]
                            LadderTrail(points: pts).trim(from: 0, to: progress)
                                .stroke(laneColors[pi % laneColors.count], style: StrokeStyle(lineWidth: 4, lineCap: .round, lineJoin: .round))
                        }
                    }
                }
            }
            .frame(height: 220).padding(.vertical, 6)
            HStack(spacing: 0) {
                ForEach(0..<n, id: \.self) { lane in
                    let o = r.outcomes[safe: lane] ?? ""
                    V2Label(revealed && progress >= 1 ? (o.isEmpty ? "（空白）".tr : o) : "？", 13, Paper.second, 700, align: .center, maxLines: 2, literal: true)
                        .frame(maxWidth: .infinity)
                }
            }
        }
        .padding(10)
        .background(Paper.round(16).fill(Paper.ground))
        .overlay(Paper.round(16).stroke(Paper.darkLine, lineWidth: 1))
        .accessibilityIdentifier("ladder")
    }
}

/// 大顆骰子。
private struct DiceFaces: View {
    let faces: [Int]
    var body: some View {
        HStack(spacing: 12) {
            ForEach(Array(faces.enumerated()), id: \.offset) { _, f in
                Canvas { ctx, size in
                    let c = size.width
                    let at = { (a: CGFloat, b: CGFloat) in CGPoint(x: c * a, y: c * b) }
                    let pips: [CGPoint]
                    switch f {
                    case 1: pips = [at(0.5, 0.5)]
                    case 2: pips = [at(0.27, 0.27), at(0.73, 0.73)]
                    case 3: pips = [at(0.27, 0.27), at(0.5, 0.5), at(0.73, 0.73)]
                    case 4: pips = [at(0.27, 0.27), at(0.73, 0.27), at(0.27, 0.73), at(0.73, 0.73)]
                    case 5: pips = [at(0.27, 0.27), at(0.73, 0.27), at(0.5, 0.5), at(0.27, 0.73), at(0.73, 0.73)]
                    default: pips = [at(0.27, 0.25), at(0.73, 0.25), at(0.27, 0.5), at(0.73, 0.5), at(0.27, 0.75), at(0.73, 0.75)]
                    }
                    let r = c * 0.09
                    for p in pips { ctx.fill(Path(ellipseIn: CGRect(x: p.x - r, y: p.y - r, width: r * 2, height: r * 2)), with: .color(f == 1 ? Paper.red : Paper.navy)) }
                }
                .frame(width: 72, height: 72)
                .background(Paper.round(14).fill(Paper.card))
                .overlay(Paper.round(14).stroke(Paper.navy, lineWidth: 2))
            }
        }
        .frame(maxWidth: .infinity)
        .accessibilityIdentifier("dice")
    }
}
