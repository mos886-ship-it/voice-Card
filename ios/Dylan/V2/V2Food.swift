import SwiftUI
import TalkCore

/// 飲食頁（照 Android `V2Personal.kt` 的 `V2Food`）：日／週／月熱量、V2 補記的餐點、舊版的飲食錄音；
/// 「飲食記錄」「分析」與單筆錄音開舊版畫面（iOS 用整頁彈出）。
struct V2Food: View {
    let state: V2Workspace
    let actor: Int32
    let save: V2SaveOk
    /// 補齊 8 頁：「飲食記錄」「分析」開新版頁。
    var go: (String) -> Void = { _ in }
    @EnvironmentObject private var store: MeetingStore
    @State private var day = v2EpochDay(Date())
    @State private var range = 0
    @State private var name = ""
    @State private var kcal = ""
    @State private var legacy: Legacy?
    @State private var toast: String?

    /// 日號是 UTC 午夜起算的天數。
    private static let utc: Calendar = { var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "UTC")!; return c }()

    private enum Legacy: Identifiable {
        case food, detail(String)
        var id: String { if case .detail(let s) = self { return "d:" + s }; return "food" }
    }

    var body: some View {
        let cal = Self.utc
        let date = Date(timeIntervalSince1970: TimeInterval(day) * 86400)
        let weekday = (cal.component(.weekday, from: date) + 5) % 7                       // 週一＝0
        let first: Int64 = range == 1 ? day - Int64(weekday) : range == 2 ? day - Int64(cal.component(.day, from: date) - 1) : day
        let count = range == 1 ? 7 : range == 2 ? (cal.range(of: .day, in: .month, for: date)?.count ?? 30) : 1
        let days = first..<(first + Int64(count))
        let entries = state.meals.filter { $0.owner == actor && days.contains($0.day) }.sorted { $0.day < $1.day }
        let records = store.meetings.filter { $0.isFood && days.contains(v2EpochDay($0.createdAt)) }
        let total = entries.reduce(0) { $0 + Int($1.kcal) } + records.reduce(0) { $0 + ($1.nutrition?.kcal ?? 0) }
        VStack(alignment: .leading, spacing: 12) {
            Head("飲食")
            Act("拍照美食", primary: true) { go("photo") }
            Panel {
                Days(day: day) { day = $0 }
                Choices(items: ["日", "週", "月"], selected: range) { range = $0 }
                Head("\(total) kcal")
                if count > 1 {
                    Choices(items: days.map { "\(cal.component(.day, from: Date(timeIntervalSince1970: TimeInterval($0) * 86400)))" },
                            selected: Int(day - first)) { day = first + Int64($0); range = 0 }
                }
                ForEach(Array(entries.enumerated()), id: \.offset) { _, m in
                    Note(v2DayText(m.day) + " · " + m.title + "  \(m.kcal) kcal", literal: true)
                }
                ForEach(records, id: \.id) { m in
                    Act(m.title + " · " + (m.nutrition.map { "\($0.kcal)" } ?? "—") + " kcal") { legacy = .detail(m.id) }
                }
            }
            Panel {
                V2Input(label: "餐點名稱", value: $name)
                V2Input(label: "熱量", value: Binding(get: { kcal }, set: { kcal = String($0.filter(\.isNumber).prefix(5)) }))
                if !name.trimmingCharacters(in: .whitespaces).isEmpty, let k = Int32(kcal) {
                    Act("補記餐點", primary: true) {
                        let d = day, t = name, me = actor
                        if save({ $0.withMeal(owner: me, day: d, title: t, kcal: k) }) { name = ""; kcal = "" }
                    }
                }
                Act("飲食記錄") { go("foodlog") }
                Act("分析") { go("foodanalysis") }
            }
        }
        .fullScreenCover(item: $legacy) { which in
            NavigationStack {
                Group {
                    switch which {
                    case .food: FoodView(toast: $toast)
                    case .detail(let id): DetailView(id: id) { legacy = nil }
                    }
                }
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button("關閉".tr) { legacy = nil } } }
            }
            .environmentObject(store)
        }
    }
}
