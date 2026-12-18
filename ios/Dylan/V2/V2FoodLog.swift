import SwiftUI

/// 飲食記錄（補齊 8 頁 data-screen="foodlog"，照 Android `V2FoodLog.kt`）：逐餐明細，依日期分組，每天加總大卡。
/// 資料是真的飲食記錄：餐別、AI 估算熱量與蛋白質、時間、拍照或語音記錄。今天還沒記的早／午／晚餐顯示「還沒記」。
/// 點一餐開舊的飲食明細（改份量、刪除）。
struct V2FoodLogPage: View {
    let back: () -> Void
    let open: (String) -> Void
    @ObservedObject private var store = MeetingStore.shared
    @State private var query = ""
    @State private var filter = 0          // 0 全部、1 早餐、2 午餐、3 晚餐

    var body: some View {
        let cal = Calendar.current
        let today = cal.startOfDay(for: Date())
        let meals = store.meetings.filter { $0.isFood && $0.status != .recording }
        let byDay = Dictionary(grouping: meals) { cal.startOfDay(for: $0.createdAt) }
        let days = Array(Set(byDay.keys).union([today]).sorted(by: >).prefix(14))
        let q = query.trimmingCharacters(in: .whitespaces)
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                DailyTitle(back: "‹ " + "飲食".tr, icon: "food", title: "飲食記錄".tr, tag: "逐餐明細".tr, tagBg: Daily.goldSoft, tagFg: v2Tint(0xFF7A5A06), onBack: back)
                DSearch(value: $query, hint: "搜尋餐次：牛肉麵、便當、沙拉…".tr).accessibilityIdentifier("fl:search")
                HStack(spacing: 8) {
                    ForEach(0..<4, id: \.self) { i in
                        DPill(label: ["全部", "早餐", "午餐", "晚餐"][i].tr, on: filter == i, minWidth: 60) { filter = i }.accessibilityIdentifier("fl:filter:\(i)")
                    }
                }
                .padding(.top, 10)
                ForEach(days, id: \.self) { d in
                    let all = (byDay[d] ?? []).sorted { $0.createdAt < $1.createdAt }
                    let list = all.filter { m in (filter == 0 || v2MealSlot(m) == filter) && (q.isEmpty || rowTitle(m).localizedCaseInsensitiveContains(q)) }
                    let missing = d == today && q.isEmpty ? (1...3).filter { s in (filter == 0 || filter == s) && !all.contains { v2MealSlot($0) == s } } : []
                    if !list.isEmpty || !missing.isEmpty {
                        dayHead(d, today: today, kcal: all.reduce(0) { $0 + ($1.nutrition?.kcal ?? 0) })
                        DCard(top: 2, bottom: 2) {
                            let count = list.count + missing.count
                            ForEach(Array(list.enumerated()), id: \.element.id) { i, m in
                                MealRow(emoji: emoji(m), slot: v2MealSlot(m), title: rowTitle(m), sub: mealLine(m),
                                        tag: FoodPhotos.has(m.id) ? "拍照記錄".tr : "語音記錄".tr) { open("detail:" + m.id) }
                                    .accessibilityIdentifier("fl:row:\(m.id)")
                                DRule(show: i < count - 1)
                            }
                            ForEach(Array(missing.enumerated()), id: \.element) { i, s in
                                MealRow(emoji: "🍽", slot: 0, title: "{0} · 還沒記".trf(["早餐", "午餐", "晚餐"][s - 1].tr), sub: "拍一張或說一聲，大D 幫你算".tr,
                                        tag: "待記錄".tr, red: true) { open("photo") }
                                    .accessibilityIdentifier("fl:missing:\(s)")
                                DRule(show: list.count + i < count - 1)
                            }
                        }
                    }
                }
                HStack(spacing: 10) {
                    DBigAction(title: "📷 " + "拍照補記".tr, small: "漏記的餐拍一張補回來".tr, bg: Daily.goldSoft, line: v2Tint(0xFFDEC98F), ink: v2Tint(0xFF6B4E08)) { open("photo") }
                        .accessibilityIdentifier("fl:photo")
                    DBigAction(title: "🎙 " + "語音補記".tr, small: "說那天吃了什麼就好".tr, bg: Daily.azureSoft, line: Daily.azureLine, ink: Daily.navy) { open("say") }
                        .accessibilityIdentifier("fl:say")
                }
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 12)
                DCta(label: "看營養分析 ›".tr, bg: Daily.card, line: Daily.line2) { open("foodanalysis") }.accessibilityIdentifier("fl:analysis")
                V2Label("點任一餐看明細、改份量或刪除；改了之後，飲食總覽、趨勢與「記錄」時間軸的摘要一列會一起更新。熱量為 AI 估算，預設不公開。".tr,
                        14.08, Daily.muted, 400, 23.23, literal: true).padding(.top, 12)
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("foodlogBody")
    }

    /// 原稿 .timeline-day：日期＋右邊虛線。
    private func dayHead(_ d: Date, today: Date, kcal: Int) -> some View {
        let cal = Calendar.current
        let word: String? = d == today ? "今日".tr : d == cal.date(byAdding: .day, value: -1, to: today) ? "昨日".tr : nil
        let head = [word, "{0}月{1}日".trf(cal.component(.month, from: d), cal.component(.day, from: d)),
                    kcal > 0 ? "約 {0} 大卡".trf(kcal.formatted(.number.grouping(.automatic))) : nil].compactMap { $0 }.joined(separator: " · ")
        return HStack(spacing: 9) {
            V2Label(head, 14.72, Daily.navy, 900, 24.29, literal: true)
            Line().stroke(Daily.line2, style: StrokeStyle(lineWidth: Daily.hair, dash: [3, 2])).frame(height: 1)
        }
        .padding(.top, 18).padding(.horizontal, 2).padding(.bottom, 12)
    }

    private struct Line: Shape {
        func path(in r: CGRect) -> Path { Path { p in p.move(to: CGPoint(x: 0, y: r.midY)); p.addLine(to: CGPoint(x: r.maxX, y: r.midY)) } }
    }

    private func mealName(_ m: Meeting) -> String {
        if let meal = m.nutrition?.meal.trimmingCharacters(in: .whitespaces), !meal.isEmpty { return meal.tr }
        return ["點心", "早餐", "午餐", "晚餐"][v2MealSlot(m)].tr
    }

    /// 「午餐 · 雞腿便當」（標題本來就是餐別開頭就不重複）。
    private func rowTitle(_ m: Meeting) -> String {
        let meal = mealName(m)
        guard !m.title.trimmingCharacters(in: .whitespaces).isEmpty else { return meal }
        return m.title.hasPrefix(meal) ? m.title : meal + " · " + m.title
    }

    private func mealLine(_ m: Meeting) -> String {
        let time = Fmt.stamp(m.createdAt, "HH:mm")
        if m.status == .failed { return "整理失敗".tr + " · " + time }
        guard let n = m.nutrition, n.kcal > 0 else { return (m.status == .done ? "熱量 --".tr : "整理中…".tr) + " · " + time }
        return ["約 {0} 大卡".trf(n.kcal), n.protein > 0 ? "蛋白質 {0} g".trf(n.protein) : nil, time].compactMap { $0 }.joined(separator: " · ")
    }

    private func emoji(_ m: Meeting) -> String {
        switch m.nutrition?.meal.trimmingCharacters(in: .whitespaces) {
        case "點心": return "🍪"
        case "宵夜": return "🍜"
        case "飲料": return "🥤"
        default: return ["🍽", "🍳", "🍱", "🍲"][v2MealSlot(m)]
        }
    }

    /// 原稿：早餐藍、午餐金、晚餐綠（圓角方塊與右邊標籤同色系），沒記的紅標籤。
    private struct MealRow: View {
        let emoji: String, slot: Int, title: String, sub: String, tag: String
        var red = false
        let click: () -> Void
        var body: some View {
            let colors: [(Color, Color, Color, Color)] = [
                (Daily.line2, Daily.navy, Daily.azureSoft, Daily.azure),
                (v2Tint(0xFF7FAEC2), v2Tint(0xFF14384A), Daily.azureSoft, Daily.azure),
                (v2Tint(0xFFD8B96A), v2Tint(0xFF4A3605), Daily.goldSoft, v2Tint(0xFF7A5A06)),
                (v2Tint(0xFF8FB8A2), v2Tint(0xFF173D2A), Daily.doneBg, Daily.green)]
            let (bg, ink, tBg, tInk) = colors[slot]
            Button(action: click) {
                HStack(spacing: 12) {
                    V2Label(emoji, 16.8, ink, 900, 27.72, literal: true).frame(width: 44, height: 44).background(Paper.round(14).fill(bg))
                    VStack(alignment: .leading, spacing: 0) {
                        V2Label(title, 16, Daily.navy, 700, 21.6, literal: true)
                        V2Label(sub, 13.6, Daily.muted, 400, 19.04, literal: true)
                    }
                    .padding(.trailing, 12)
                    Spacer(minLength: 0)
                    V2Label(tag, 13.6, red ? v2Tint(0xFFC62F3B) : tInk, 900, 19.04, literal: true)
                        .padding(.horizontal, 9).padding(.vertical, 2).background(Capsule().fill(red ? v2Tint(0xFFF7ECEA) : tBg))
                }
                .padding(.horizontal, 2).padding(.vertical, 12).contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
    }
}

/// 1 早餐、2 午餐、3 晚餐、0 其他（點心、宵夜、飲料）。AI 沒判斷餐別就看時間。
func v2MealSlot(_ m: Meeting) -> Int {
    switch m.nutrition?.meal.trimmingCharacters(in: .whitespaces) {
    case "早餐": return 1
    case "午餐": return 2
    case "晚餐": return 3
    case "點心", "宵夜", "飲料": return 0
    default:
        let h = Calendar.current.component(.hour, from: m.createdAt)
        return h < 4 ? 0 : h < 11 ? 1 : h < 16 ? 2 : 3
    }
}

/// 原稿 .friend-search：整列圓角搜尋框（卡片底、細框）。
struct DSearch: View {
    @Binding var value: String
    let hint: String
    var body: some View {
        TextField("", text: $value, prompt: Text(hint).foregroundColor(Daily.muted))
            .font(.system(size: 15.2)).foregroundStyle(Daily.navy)
            .padding(.horizontal, 18).padding(.vertical, 12).frame(minHeight: 50)
            .background(Capsule().fill(Daily.card)).overlay(Capsule().stroke(Daily.line2, lineWidth: Daily.hair))
            .padding(.top, 2)
    }
}

/// 原稿 .big-action（日常）：兩格大按鈕，淺金／淺藍底細框，粗字＋小字。
struct DBigAction: View {
    let title: String, small: String
    let bg: Color, line: Color, ink: Color
    let click: () -> Void
    var body: some View {
        Button(action: click) {
            VStack(spacing: 0) {
                V2Label(title, 16, ink, 900, 24, align: .center, literal: true)
                V2Label(small, 12.48, Daily.muted, 500, 18, align: .center, literal: true)
            }
            .padding(12).frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Paper.round(16).fill(bg)).overlay(Paper.round(16).stroke(line, lineWidth: Daily.hair)).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
