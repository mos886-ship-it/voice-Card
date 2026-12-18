import SwiftUI
import TalkCore

/// 群組首頁（照 Android `V2GroupHome.kt`）：group＝nil 是設計稿的範例家庭群。

struct GroupLink: View {
    let title: String
    let sub: String
    let launch: Bool
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            VStack(spacing: 0) {
                V2Label(title, 16.32, launch ? Paper.onAction : Paper.navy, 900, 23)
                V2Label(sub, 13.12, launch ? Paper.onAction.opacity(0.92) : Paper.muted, launch ? 700 : 500, 19.2, align: .center)
                    .padding(.horizontal, launch ? 5 : 0)
            }
            .frame(maxWidth: .infinity).padding(launch ? 16 : 14)
            .background(Paper.round(16).fill(launch ? Paper.action : Paper.card))
            .overlay(Paper.round(16).stroke(launch ? .clear : Paper.darkLine, lineWidth: 1.14))
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(title == "＋ 發起活動" ? "發起活動" : title)
    }
}

private struct GroupHistory: View {
    let title: String
    let sub: String
    let status: String
    var again: (() -> Void)? = nil
    var last = false
    var body: some View {
        VStack(alignment: .trailing, spacing: 0) {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 0) {
                    V2Label(title, 16, Paper.navy, 700, 21.6)
                    V2Label(sub, 13.6, Paper.muted, 400, 19.04)
                }
                .frame(maxWidth: .infinity, alignment: .leading).padding(.trailing, again == nil ? 12 : 0)
                if status == "1" { CountDot(count: 1, size: 24) } else {
                    let bg: Color = ["進行中系列", "完成"].contains(status) ? v2Tint(0xFFE2F0E8) : status == "報名中" ? v2Tint(0xFFF1E2BC) : .clear
                    let fg: Color = ["完成", "進行中系列"].contains(status) ? Paper.green : status == "報名中" ? v2Tint(0xFF7A5A06) : Paper.muted
                    V2Label(status, 13.6, fg, 900, 19.04).padding(.horizontal, 9).padding(.vertical, 2).background(Capsule().fill(bg))
                }
            }
            if let again {
                Button(action: again) {
                    V2Label("🔁 再發起一次", 14.4, v2Tint(0xFF7A5A06), 900, 20).padding(.horizontal, 16).frame(minHeight: 42)
                        .background(Capsule().fill(Paper.cream)).overlay(Capsule().stroke(Paper.gold, lineWidth: 1.14))
                }
                .buttonStyle(.plain).padding(.top, 7)
            }
        }
        .padding(.horizontal, 2).padding(.vertical, 11.75)
        if !last { HairLine() }
    }
}

struct GroupHomeBody: View {
    let group: V2Group?
    let actor: Int32
    let events: [V2Event]
    let open: (String) -> Void
    @State private var action = -1
    @State private var attendance = 0
    @State private var summary = true
    @State private var members = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                PaperTitle(title: group?.name ?? "我們這一家".tr, tag: group == nil ? "7 人 · 家人".tr : "成員".tr + " · \(group!.members.count)")
                GroupPills(items: ["管理", "對話", "📌 佈告欄", "成員"].map(\.tr), active: members ? 3 : 0) { i in
                    switch i {
                    case 0: members = false
                    case 1: open(group == nil ? "chats" : "room")
                    case 2: open(group == nil ? "board" : "groupBoard")
                    default: if group == nil { open("friends") } else { members = true }
                    }
                }
                if members, let g = group {
                    SheetCard {
                        V2Label("管理員".tr + " · " + v2Name(g.owner), 16, Paper.navy, 700, literal: true)
                        BodyNote(text: g.members.map { v2Name(($0 as! KotlinInt).int32Value) }.joined(separator: ", "))
                        PaperAction(text: g.manages(p: actor) ? "管理成員" : "成員與角色") { open("manage") }
                    }
                    .padding(.top, 12)
                } else {
                    main
                }
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("grouphomeBody")
    }

    @ViewBuilder private var main: some View {
        if group == nil || group!.canHost(p: actor) {
            GroupLink(title: "＋ 發起活動", sub: "選活動樣本：聚會、登山、騎乘、羽球…同一個群都能辦", launch: true) { open("launch") }.padding(.top, 12)
        }
        if let g = group {
            let mine = events.filter { $0.group == g.id }
            if g.owner != actor && !g.anyoneHosts && mine.isEmpty {
                SheetCard {
                    V2Label("管理員".tr + " · " + v2Name(g.owner), 16, Paper.navy, 700, literal: true)
                    BodyNote(text: g.members.map { v2Name(($0 as! KotlinInt).int32Value) }.joined(separator: ", "))
                }
                .padding(.top, 12)
            }
            ForEach(mine, id: \.id) { e in
                Button { open("event/\(e.id)") } label: {
                    SheetCard { V2Label(e.title, 16, Paper.navy, 700, literal: true); BodyNote(text: e.place) }
                }
                .buttonStyle(.plain).padding(.top, 12).accessibilityIdentifier("查看活動")
            }
            tile("🏠 家庭平安頁", "邀請家人、平安回報、分享設定") { open(V2ActivityScreens.safetyRoute(g.id)) }
            tile("🪜 爬梯子・骰子", "誰買單、分隊、順序，群組任何人都能發起") { open(V2ActivityScreens.groupRoute("draw", g.id)) }
        } else {
            sample
        }
    }

    private func tile(_ title: String, _ sub: String, _ click: @escaping () -> Void) -> some View {
        Button(action: click) { SheetCard { V2Label(title, 16, Paper.navy, 700); BodyNote(text: sub) } }
            .buttonStyle(.plain).padding(.top, 12)
    }

    @ViewBuilder private var sample: some View {
        if summary {
            VStack(alignment: .leading, spacing: 0) {
                V2Label("🤖 大D 整理好了", 15.68, Paper.card, 700, 25.87)
                V2Label("週日晚餐 6 人確認、1 人未回；媽媽回診改下午 3 點，已同步到大家的今天頁。", 14.4, v2Tint(0xFFC9D2E4), 400, 23.76)
                    .padding(.trailing, 9).padding(.top, 5)
                HStack(spacing: 9) {
                    ForEach(Array(["提醒未回覆的人", "先不用"].enumerated()), id: \.offset) { i, label in
                        Button { summary = false } label: {
                            V2Label(label, 13.33, i == 0 ? Paper.card : v2Tint(0xFFC9D2E4), 900).frame(maxWidth: .infinity, minHeight: 44)
                                .background(Paper.round(12).fill(i == 0 ? Paper.gold : .clear))
                                .overlay(Paper.round(12).stroke(i == 0 ? .clear : v2Tint(0xFF3A4A68), lineWidth: 1.14))
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.top, 12)
            }
            .padding(15).frame(maxWidth: .infinity, alignment: .leading)
            .background(Paper.round(18).fill(Paper.navy)).padding(.top, 14)
        }
        SheetCard {
            PaperTag(text: "下一個活動 · 點卡片看詳情", blue: true).padding(.top, 3)
            V2Label("週日晚餐 · 阿嬤家", 16, Paper.navy, 700, 26.4).padding(.top, 8)
            BodyNote(text: "週日 18:30 · 參加 6 · 請假 0 · 未回 1")
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Capsule().fill(Paper.inset)
                    Capsule().fill(v2Tint(0xFF2A9BC4)).frame(width: geo.size.width * 0.86)
                }
            }
            .frame(height: 9).padding(.top, 8)
            GroupPills(items: ["✓ 我參加", "請假", "📍 地點"].map(\.tr), active: attendance) { if $0 < 2 { attendance = $0 } else { open("activity") } }.padding(.top, 10)
            GroupLink(title: "查看活動詳情 ›", sub: "出席名單、攜帶清單、天氣、GPS、費用、照片都在活動專頁", launch: false) { open("activity") }.padding(.top, 12)
        }
        .padding(.top, 12)
        SheetCard {
            PaperTag(text: "🔁 每週日固定 · 不是一次性的").padding(.top, 3)
            V2Label("活動怎麼再約、改期、取消？", 16, Paper.navy, 700, 26.4).padding(.top, 8)
            BodyNote(text: "週日晚餐是固定週期：這週結束，下週自動產生新一場，出席重新確認，不用重建。不定期活動（登山、騎乘）按「再約一次」複製上次設定、只改日期。取消分「取消這一次」和「結束整個系列」，只有主辦人／管理者能按。")
            GroupPills(items: ["🔁 再約一次", "改期", "取消這一次"].map(\.tr), active: action) { action = $0 }.padding(.top, 10)
            ChoiceStatus(text: [
                "🔁 再約一次：複製週日晚餐的時間、地點（阿嬤家）與成員，只改日期；出席重置為未回，新活動卡進大家的建議欄。固定週期本來就會自動產生下一場，這顆是給臨時加開用的。",
                "🗓 改期：只改這一次（下週照常）。選新時間 → 確認卡 → 一次通知全群，舊時間劃線；已確認的 6 人變「待重新確認」，大D 私下提醒，不在群組點名。",
                "✕ 取消這一次：先選原因（例如阿嬤臨時有事）→ 二次確認 → 一次通知全群、提醒停止；下週日晚餐照常自動產生。取消整系列是另一顆按鈕，只有主辦人／管理者看得到。",
            ][safe: action] ?? "點上面試試：每一種都會先跳確認卡，不會按錯就取消。")
        }
        .padding(.top, 12)
        SheetCard {
            HStack {
                V2Label("這個群組發起過的活動", 16, Paper.navy, 700, 26.4).frame(maxWidth: .infinity, alignment: .leading)
                PaperTag(text: "不綁類型", blue: true)
            }
            GroupHistory(title: "🍲 週日晚餐", sub: "聚會餐敘樣本 · 媽媽發起 · 每週日固定", status: "進行中系列")
            GroupHistory(title: "🥾 七星山登山", sub: "登山健行樣本 · 妹妹發起 · 上週六已完成，照片在佈告欄", status: "已完成") { open("launch") }
            GroupHistory(title: "🍲 上個月全家聚餐", sub: "聚會餐敘樣本 · 媽媽發起 · 上個月已完成", status: "已完成") { open("launch") }
            GroupHistory(title: "🏸 週三羽球", sub: "羽球運動樣本 · 小芬發起 · 候補 2 人", status: "報名中")
            BodyNote(text: "同一個家人群，三種活動三個人發起——樣本跟著活動走，不跟著群組走。已完成的活動事後隨時能再發起，不必活動當下就決定：點「再發起一次」，設定複製成新的一場，換新日期、重新邀請；舊活動的照片、出席與費用紀錄原地不動。",
                     top: 9, strong: ["已完成的活動事後隨時能再發起"]).padding(.trailing, 6)
        }
        .padding(.top, 12)
        SheetCard {
            V2Label("待處理", 16, Paper.navy, 700, 26.4)
            GroupHistory(title: "確認週報分享範圍", sub: "飲食週報要送到 LINE 給誰？", status: "1").padding(.top, 6)
            Button { open(V2ActivityScreens.safetyRoute(V2ActivityScreens.sampleGroup(actor))) } label: {
                GroupHistory(title: "平安回報", sub: "今天全員已回報", status: "完成", last: true).contentShape(Rectangle())
            }
            .buttonStyle(.plain).accessibilityIdentifier("平安回報")
        }
        .padding(.top, 12)
    }
}

extension Array {
    subscript(safe i: Int) -> Element? { indices.contains(i) ? self[i] : nil }
}
