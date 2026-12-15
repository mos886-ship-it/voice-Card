import SwiftUI
import TalkCore

/// 分析（補齊 8 頁 data-screen="foodanalysis"，照 Android `V2FoodAnalysis.kt`）：本週／本月每日熱量長條（虛線＝每日目標）、
/// 營養素平均跟目標比、「大D 的觀察」（照資料組的句子，talkcore `FoodWeek`）、就醫週報匯出（沿用舊頁的 FoodReport）。
/// 沒有的資料（鈉、脂肪目標）顯示「--」；「晚餐提醒我」待補（灰）。
struct V2FoodAnalysisPage: View {
    let back: () -> Void
    let open: (String) -> Void
    @ObservedObject private var store = MeetingStore.shared
    @State private var month = false
    @State private var picked = -1
    @State private var hideAi = false
    @State private var aiNote: String?
    @State private var report = false

    private var cal: Calendar { var c = Calendar.current; c.firstWeekday = 2; return c }

    var body: some View {
        let today = cal.startOfDay(for: Date())
        let first = month ? cal.date(from: cal.dateComponents([.year, .month], from: today))!
            : cal.date(byAdding: .day, value: -((cal.component(.weekday, from: today) + 5) % 7), to: today)!
        let count = month ? cal.range(of: .day, in: .month, for: today)!.count : 7
        let goals = FoodWeek.Goals(kcal: Int32(FoodGoals.kcal), protein: Int32(FoodGoals.protein), carbCap: Int32(FoodGoals.carbCap))
        let meals: [FoodWeek.Meal] = store.meetings.compactMap { m in
            guard m.isFood, m.status == .done, let n = m.nutrition else { return nil }
            let d = cal.dateComponents([.day], from: first, to: cal.startOfDay(for: m.createdAt)).day ?? -1
            guard (0..<count).contains(d) else { return nil }
            return FoodWeek.Meal(day: Int32(d), kcal: Int32(n.kcal), protein: Int32(n.protein), carbs: Int32(n.carbs), fat: Int32(n.fat))
        }
        let todayIndex = cal.dateComponents([.day], from: first, to: today).day ?? -1
        let r = FoodWeek.shared.compute(meals: meals, count: Int32(count), today: Int32(todayIndex), g: goals)
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                DailyTitle(back: "‹ " + "飲食".tr, icon: "food", title: "分析".tr, tag: "營養・趨勢".tr, tagBg: Daily.goldSoft, tagFg: v2Tint(0xFF7A5A06), onBack: back)
                HStack(spacing: 8) {
                    DPill(label: "本週".tr, on: !month, minWidth: 60) { month = false; picked = -1 }.accessibilityIdentifier("fa:week")
                    DPill(label: "本月".tr, on: month, minWidth: 60) { month = true; picked = -1 }.accessibilityIdentifier("fa:month")
                }
                .padding(.top, 2).padding(.bottom, 12)
                overview(r, goals: goals, first: first)
                DCard {
                    DH4(text: "營養素平均（每天）".tr)
                    DP(text: "跟你的目標比：蛋白質 {0} g、碳水 {1}、脂肪 --、鈉 --。".trf(FoodGoals.protein, FoodGoals.carbCap > 0 ? "{0} g 以下".trf(FoodGoals.carbCap) : "--"))
                    VStack(spacing: 0) {
                        ForEach(Array(r.nutrients.enumerated()), id: \.offset) { i, n in
                            macroRow(n).accessibilityIdentifier("fa:macro:\(i)")
                            DRule(show: i < r.nutrients.count - 1)
                        }
                    }
                    .padding(.top, 4)
                }
                .padding(.top, 12)
                if !hideAi { ai(r).padding(.top, 14) }
                DCard {
                    DH4(text: "就醫週報".tr)
                    DP(text: "把熱量、營養、用餐時間整理成一頁，給醫師看；產生後在「記錄」時間軸留一列，送 LINE 給家人要你確認。".tr)
                    DCta(label: "匯出就醫週報".tr, bg: Daily.goldSoft, line: v2Tint(0xFFDEC98F), ink: v2Tint(0xFF6B4E08)) { report = true }
                        .accessibilityIdentifier("fa:export")
                }
                .padding(.top, 12)
                DCta(label: "回飲食記錄看逐餐明細 ›".tr, bg: Daily.card, line: Daily.line2) { open("foodlog") }.accessibilityIdentifier("fa:log")
                V2Label("分析依你的飲食記錄估算，僅供日常參考，不取代醫師與營養師建議；資料預設私人，不公開給任何群組。".tr,
                        14.08, Daily.muted, 400, 23.23, literal: true).padding(.top, 12)
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("foodanalysisBody")
        .confirmationDialog("匯出就醫週報".tr, isPresented: $report, titleVisibility: .visible) {
            let title = FoodReport.title(7)
            let md = FoodReport.markdown(store.meetings.filter { $0.isFood }, days: 7, g: FoodReport.currentGoals)
            ForEach(ReportExport.Format.allCases) { f in
                Button(f.label) {
                    if f == .text { ReportExport.share([title + "\n\n" + ReportExport.plain(md)]) }
                    else if let u = ReportExport.write(title: title, md: md, format: f, footer: "大D") { ReportExport.share([u]) }
                }
            }
            Button("取消".tr, role: .cancel) {}
        }
    }

    private func overview(_ r: FoodWeek.Result, goals: FoodWeek.Goals, first: Date) -> some View {
        DCard(frame: v2Tint(0xFFE4D3A3)) {
            HStack {
                V2Label(month ? "本月總覽".tr : "本週總覽".tr, 16, Daily.navy, 700, 26.4, literal: true)
                Spacer()
                V2Label("記錄 {0} 天".trf(Int(r.logged)), 12, Daily.green, 900, 19.8, literal: true)
                    .padding(.horizontal, 9).padding(.vertical, 2).background(Capsule().fill(Daily.doneBg))
            }
            let fmtGoal = FoodWeek.shared.fmt(n: goals.kcal)
            V2Label(r.withinGoal == nil ? "--" : "約 {0}".trf(FoodWeek.shared.fmt(n: r.avgKcal)), 30.4, Daily.navy, 900, 33.44, literal: true)
                .padding(.top, 8).accessibilityIdentifier("fa:avg")
            DP(text: "大卡／天（估算）".tr + " · " + (r.withinGoal == nil ? "目標 {0}".trf(fmtGoal)
                : r.withinGoal!.boolValue ? "目標 {0}，平均在目標內".trf(fmtGoal) : "目標 {0}，平均超過目標".trf(fmtGoal)))
            chart(r, goal: Int(goals.kcal), first: first)
            DP(text: pickNote(r, first: first)).padding(.top, 8).accessibilityIdentifier("fa:pickNote")
        }
    }

    private func dayName(_ d: Date) -> String {
        let week = ["週日", "週一", "週二", "週三", "週四", "週五", "週六"]
        return week[cal.component(.weekday, from: d) - 1].tr + " " + "{0}月{1}日".trf(cal.component(.month, from: d), cal.component(.day, from: d))
    }

    private func pickNote(_ r: FoodWeek.Result, first: Date) -> String {
        guard picked >= 0, picked < r.days.count else { return "點任一根長條，看那一天的餐次；虛線是每日目標。".tr }
        let d = r.days[picked], date = cal.date(byAdding: .day, value: picked, to: first)!
        return d.meals == 0 ? "{0}：沒有記錄。".trf(dayName(date)) : "{0}：{1} 餐、約 {2} 大卡。".trf(dayName(date), Int(d.meals), FoodWeek.shared.fmt(n: d.kcal))
    }

    /// 原稿 .trend-chart：上方留 20，長條區 118 高，目標虛線（淡紅），長條上圓角 7 下 3；綠＝沒超過、金＝超過、藍＝今天。
    private func chart(_ r: FoodWeek.Result, goal: Int, first: Date) -> some View {
        let gap: CGFloat = month ? 2 : 5
        let goalY = 118 * (1 - CGFloat(r.goalLine))
        return VStack(spacing: 6) {
            ZStack(alignment: .topTrailing) {
                HStack(alignment: .bottom, spacing: gap) {
                    ForEach(Array(r.days.enumerated()), id: \.offset) { i, d in
                        let color: Color = d.bar == FoodWeek.Bar.over ? v2Tint(0xFFC9A44E) : d.bar == FoodWeek.Bar.today ? v2Tint(0xFF7FAEC2)
                            : d.bar == FoodWeek.Bar.ok ? v2Tint(0xFF8FB8A2) : .clear
                        let h = CGFloat(max(d.height, d.meals > 0 ? 0.04 : 0)) * 118
                        Button { picked = i } label: {
                            BarShape()
                                .fill(color).frame(height: h)
                                .padding(.horizontal, month ? 0 : 3)
                                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
                                .background(RoundedRectangle(cornerRadius: 4).fill(picked == i ? Daily.goldSoft : .clear))
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain).accessibilityIdentifier("fa:bar:\(i)")
                    }
                }
                Path { p in p.move(to: CGPoint(x: 0, y: goalY)); p.addLine(to: CGPoint(x: 2000, y: goalY)) }
                    .stroke(v2Tint(0xFFD89AA0), style: StrokeStyle(lineWidth: Daily.hair, dash: [3, 2])).clipped().allowsHitTesting(false)
                V2Label("目標 {0}".trf(FoodWeek.shared.fmt(n: Int32(goal))), 11.2, v2Tint(0xFFA94A52), 900, 18.48, literal: true)
                    .padding(.horizontal, 4).background(Daily.card).offset(y: goalY - 18).allowsHitTesting(false)
            }
            .frame(height: 118).padding(.top, 32)
            HStack(spacing: gap) {
                ForEach(0..<r.days.count, id: \.self) { i in
                    let date = cal.date(byAdding: .day, value: i, to: first)!
                    let dom = cal.component(.day, from: date)
                    let label = month ? (dom == 1 || dom % 5 == 0 ? "\(dom)" : "") : ["週日", "週一", "週二", "週三", "週四", "週五", "週六"][cal.component(.weekday, from: date) - 1].tr
                    V2Label(label, 11.2, Daily.muted, 800, 18.48, align: .center, maxLines: 1, literal: true).frame(maxWidth: .infinity)
                }
            }
        }
        .accessibilityIdentifier("fa:chart")
    }

    /// 原稿 .macro-row：名稱、「平均 74 / 75 g」、狀態標籤、進度條。
    private func macroRow(_ n: FoodWeek.Nutrient) -> some View {
        let avg = n.avg?.intValue, goal = n.goal?.intValue
        let value: String = avg == nil ? "平均 -- {0}".trf(n.unit)
            : goal == nil ? "平均 {0} {1} · 目標 --".trf(FoodWeek.shared.fmt(n: Int32(avg!)), n.unit)
            : "平均 {0} / {1} {2}".trf(FoodWeek.shared.fmt(n: Int32(avg!)), FoodWeek.shared.fmt(n: Int32(goal!)), n.unit)
        let (tag, bg, ink): (String, Color, Color) =
            n.level == FoodWeek.Level.near ? ("接近目標".tr, Daily.doneBg, Daily.green)
            : n.level == FoodWeek.Level.low ? ("還可補一點".tr, Daily.goldSoft, v2Tint(0xFF7A5A06))
            : n.level == FoodWeek.Level.over ? ("超過目標".tr, v2Tint(0xFFF7ECEA), v2Tint(0xFFC62F3B))
            : (avg == nil ? "待補".tr : "沒有目標".tr, Daily.line, Daily.muted)
        return VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                V2Label(n.key.tr, 16, Daily.navy, 700, 26.4, literal: true)
                V2Label(value, 14.08, Daily.muted, 400, 23.23, literal: true).frame(maxWidth: .infinity, alignment: .leading)
                V2Label(tag, 12, ink, 900, 19.8, literal: true).padding(.horizontal, 9).padding(.vertical, 2).background(Capsule().fill(bg))
            }
            GeometryReader { g in
                ZStack(alignment: .leading) {
                    Capsule().fill(v2Tint(0xFFF1E7D0))
                    Capsule().fill(v2Tint(0xFF7FAEC2)).frame(width: g.size.width * CGFloat(n.fill))
                }
            }
            .frame(height: 9)
        }
        .padding(.horizontal, 2).padding(.vertical, 10)
    }

    private func ai(_ r: FoodWeek.Result) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            V2Label("大D 的觀察".tr, 15.68, Daily.navy, 700, 25.87, literal: true).padding(.bottom, 5)
            V2Label(r.observation.map { l in I18n.format(I18n.tr(l.key), l.args.map { $0 as Any }) }.joined(), 14.4, Daily.navy2, 400, 23.76, literal: true)
                .accessibilityIdentifier("fa:obs")
            HStack(spacing: 9) {
                aiButton("好，晚餐提醒我".tr, bg: Daily.card, line: v2Tint(0xFFDEC98F), ink: v2Tint(0xFF6B4E08), pending: true) {
                    aiNote = "晚餐提醒待補：之後會在建議欄提醒你。".tr
                }
                .accessibilityIdentifier("fa:remind")
                aiButton("不用".tr, bg: .clear, line: Daily.azureLine, ink: Daily.navy2) { hideAi = true }.accessibilityIdentifier("fa:dismiss")
            }
            .padding(.top, 12)
            DStatus(text: aiNote)
        }
        .padding(15.67)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Paper.round(18).fill(Daily.azureSoft)).overlay(Paper.round(18).stroke(v2Tint(0xFFD7E3E7), lineWidth: Daily.hair))
        .accessibilityIdentifier("fa:ai")
    }

    private func aiButton(_ label: String, bg: Color, line: Color, ink: Color, pending: Bool = false, click: @escaping () -> Void) -> some View {
        Button(action: click) {
            V2Label(label, 13.33, ink, 900, 18, align: .center, literal: true)
                .padding(.horizontal, 18).padding(.vertical, 10).frame(maxWidth: .infinity, minHeight: 44)
                .background(Capsule().fill(bg)).overlay(Capsule().stroke(line, lineWidth: Daily.hair)).opacity(pending ? 0.45 : 1)
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}

/// 長條：上圓角 7、下圓角 3。
private struct BarShape: Shape {
    func path(in r: CGRect) -> Path {
        let t = min(7, r.height / 2, r.width / 2), b = min(3, r.height / 2, r.width / 2)
        var p = Path()
        p.move(to: CGPoint(x: r.minX, y: r.minY + t))
        p.addArc(center: CGPoint(x: r.minX + t, y: r.minY + t), radius: t, startAngle: .degrees(180), endAngle: .degrees(270), clockwise: false)
        p.addArc(center: CGPoint(x: r.maxX - t, y: r.minY + t), radius: t, startAngle: .degrees(270), endAngle: .degrees(0), clockwise: false)
        p.addArc(center: CGPoint(x: r.maxX - b, y: r.maxY - b), radius: b, startAngle: .degrees(0), endAngle: .degrees(90), clockwise: false)
        p.addArc(center: CGPoint(x: r.minX + b, y: r.maxY - b), radius: b, startAngle: .degrees(90), endAngle: .degrees(180), clockwise: false)
        p.closeSubpath()
        return p
    }
}
