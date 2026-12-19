import SwiftUI
import TalkCore

/// 活動模組的路由（照 Android `ActivityScreens`）。
enum V2Routes {
    /// 模組代號 → 單人儀表頁路由。
    static let byModule: [String: String] = ["dinner": "dinner", "hike": "hiking", "ride": "ride", "badminton": "ball",
                                             "golf": "golf", "care": "care"]
    /// 群組常駐模組：代號 → 路由（:id＝群組 ID）。
    static let groupRoutes: [String: String] = ["safety": "groups/:id/safety", "draw": "groups/:id/draw"]
    /// 今天頁沒有活動卡時，大卡樣本「陪媽媽回診」打開的頁面（回診儀表）。
    static let todaySample = byModule["care"] ?? "all"
}

/// 活動卡片的文字（照 Android `cardText`：talkcore CardText 給樣板與參數，這裡翻譯）。
func v2CardText(_ c: ModuleCard) -> String? {
    let clock = DateFormatter()
    clock.locale = I18n.locale
    clock.dateFormat = "HH:mm"
    guard let pair = CardText.shared.of(c: c, name: { id in
        let i = Int(id.int32Value)
        return i < v2People.count ? v2People[i] : "#\(i)"
    }, clock: { ms in clock.string(from: Date(timeIntervalSince1970: Double(ms.int64Value) / 1000)) }) else { return nil }
    let template = pair.first as String? ?? ""
    let args = (pair.second as? [String]) ?? []
    return I18n.format(I18n.tr(template), args)
}

/// 今天頁（照 Android `TodayBody`，使用者 2026-12-14 稿）：頭像＋問候一句、今天最重要的一件事（淺藍大卡）、
/// 其他收成一張安靜清單「有空再看就好」。內容裡沒有紅徽章。
struct TodayBody: View {
    let state: V2Workspace
    let actor: Int32
    let now: Date
    let open: (String) -> Void

    private struct Shown { let card: TodayCard; let text: String }

    var body: some View {
        let cards = state.todayCards(actor: actor, now: Int64(now.timeIntervalSince1970 * 1000))
        let shown = cards.compactMap { c in v2CardText(c.card).map { Shown(card: c, text: $0) } }
        let top = shown.first { $0.card.card.urgent }
        let rest = grouped(shown.filter { $0.card !== top?.card })
        let remaining = Int(state.remaining(actor: actor))
        let confirm = Int(state.confirmations(actor: actor))
        let voted = state.resolved(actor: actor, index: 1)
        let hour = Calendar.current.component(.hour, from: now)
        let name = Int(actor) < v2People.count ? v2People[Int(actor)] : ""

        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 16) {
                    Image("V2/v2_c1").resizable().frame(width: 56, height: 56).clipShape(Paper.round(16))
                        .overlay(Paper.round(16).stroke(Paper.line, lineWidth: 1))
                    VStack(alignment: .leading, spacing: 0) {
                        V2Label((hour < 11 ? "早安，{0}" : hour < 18 ? "午安，{0}" : "晚安，{0}").trf(name.isEmpty ? "Dylan" : name),
                                30, Paper.navy, 700, 40, serif: true, literal: true)
                        V2Label("今天只有一件事要留意，\n其他大D都幫你收好了。", 17, Paper.second, 400, 30)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                Spacer().frame(height: 18)
                topCard(top)
                Spacer().frame(height: 30)
                V2Label("有空再看就好", 14.08, Paper.muted, 700, 20).padding(.leading, 4)
                Spacer().frame(height: 4)
                VStack(spacing: 0) {
                    HairLine()
                    QuietRow(kicker: "🔔 別忘了", title: remaining == 0 ? "都處理完了" : "{0} 個等你確認".trf(remaining),
                             summary: remaining == 0 ? "今天很清爽" : confirm == 0 ? "生活與群組提醒，有空再看"
                                : "{0} 個要你確認，其餘是生活與群組提醒".trf(confirm)) { open("suggestions") }
                    HairLine()
                    QuietRow(kicker: "佈告", title: "3 則新貼文", summary: "媽媽的牛肉麵、登山團活動照片", board: true) { open("board") }
                    HairLine()
                    QuietRow(kicker: "🍱 飲食", title: "已記 2 餐 · 約 1,200 大卡", summary: "晚餐還沒記，拍一張就好") { open("food") }
                    if !rest.isEmpty {
                        ForEach(Array(rest.prefix(4).enumerated()), id: \.offset) { _, row in
                            let c = row.card
                            HairLine()
                            QuietRow(kicker: c.event != nil ? "🗳 活動" : "👥 " + groupName(c.group),
                                     title: c.title, summary: row.text, literal: true) { open(target(c)) }
                        }
                    } else if shown.isEmpty {
                        HairLine()
                        QuietRow(kicker: "🗳 投票", title: "老朋友聚餐 · 投票中",
                                 summary: voted ? "你已回覆，結果週五公布後貼佈告欄" : "週五 18:00 截止，還差你一票") { open("vote") }
                    }
                }
            }
            .padding(.horizontal, 20).padding(.top, 22).padding(.bottom, 24)
        }
    }

    @ViewBuilder private func topCard(_ top: Shown?) -> some View {
        let go = { open(top.map { target($0.card) } ?? V2Routes.todaySample) }
        Button(action: go) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 0) {
                    V2Label("今天最重要", 16.5, Paper.blue, 900, 24, spacing: 0.04)
                    if top == nil { V2Label("  ·  " + "下午 3:00".tr, 16.5, Paper.blue, 900, 24, literal: true) }
                }
                Spacer().frame(height: 10)
                V2Label(top?.card.title ?? "陪媽媽回診", 30, Paper.navy, 700, 40, serif: true, literal: top != nil)
                Spacer().frame(height: 8)
                V2Label(top?.text ?? "2:20 出門就好。藥袋照片已備好，家庭群也同步了，不用再確認。", 16.5, Paper.second, 400, 31,
                        literal: top != nil)
                Spacer().frame(height: 18)
                V2Label(top == nil ? "看回診準備" : "看詳情", 18, Paper.navy, 900, 24)
                    .padding(.horizontal, 28).frame(minHeight: 56)
                    .background(Paper.pill.fill(Paper.card))
                    .overlay(Paper.pill.stroke(Paper.blueFrame.opacity(0.45), lineWidth: 1.5))
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 24).padding(.vertical, 26)
            .background(Paper.round(22).fill(V2Look.t.tagBlue))
            .overlay(Paper.round(22).stroke(Paper.blueFrame.opacity(0.35), lineWidth: 1))
            .contentShape(Paper.round(22))
        }
        .buttonStyle(.plain)
    }

    /// 同一場活動（或群組）的卡只列一次，大卡那張不再列。
    private func grouped(_ items: [Shown]) -> [Shown] {
        var seen = Set<String>()
        return items.filter { s in
            let key = "\(s.card.event?.int32Value ?? -1)/\(s.card.group)"
            return seen.insert(key).inserted
        }
    }

    private func target(_ c: TodayCard) -> String {
        if let e = c.event { return "event/\(e.int32Value)" }
        if let r = V2Routes.groupRoutes[c.card.module] { return r.replacingOccurrences(of: ":id", with: String(c.group)) }
        return "group/\(c.group)"
    }

    private func groupName(_ id: Int32) -> String { state.groups.first { $0.id == id }?.name ?? "" }
}

/// 安靜清單的一列：小標＋一句話＋淡淡的說明。
struct QuietRow: View {
    let kicker: String
    let title: String
    let summary: String
    var board = false
    var literal = false
    let click: () -> Void

    var body: some View {
        Button(action: click) {
            HStack(spacing: 0) {
                VStack(alignment: .leading, spacing: 0) {
                    HStack(spacing: 0) {
                        if board { Bird("bulletin_board", 17); Spacer().frame(width: 3) }
                        V2Label(kicker, 12.48, Paper.muted, 900, 18, spacing: 0.04, literal: literal && kicker.hasPrefix("👥"))
                        Spacer().frame(width: 8)
                        V2Label(title, 15.04, Paper.navy, 700, 21, literal: literal)
                    }
                    V2Label(summary, 13.12, Paper.muted, 400, 19, literal: literal)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                V2Label("›", 20, Paper.muted, 400, 22, literal: true)
            }
            .padding(.horizontal, 4).padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
