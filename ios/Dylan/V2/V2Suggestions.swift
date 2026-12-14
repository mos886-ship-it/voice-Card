import SwiftUI
import TalkCore

/// 建議卡的內容（`Data/v2_suggestions.json`，跟 Android `res/raw/v2_suggestions.json` 同一份）。
struct V2Suggestion: Decodable {
    struct Option: Decodable { let label: String; let result: String }
    let kind, tag, time, title, body, why: String
    let options: [Option]

    static let all: [V2Suggestion] = {
        guard let url = Bundle.main.url(forResource: "v2_suggestions", withExtension: "json"),
              let data = try? Data(contentsOf: url) else { return [] }
        return (try? JSONDecoder().decode([V2Suggestion].self, from: data)) ?? []
    }()
}

/// 紙卡（照 Android `SheetCard`）：可指定外框與底色。
struct SheetCard<Content: View>: View {
    var border: Color = Paper.line
    var bg: Color = Paper.card
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 16).padding(.vertical, 15.6)
            .background(Paper.round(18).fill(bg).shadow(color: .black.opacity(0.12), radius: 1.5, y: 1))
            .overlay(Paper.round(18).stroke(border, lineWidth: 1.14))
    }
}

/// 「為什麼建議」虛線框。
private struct Reason: View {
    let text: String
    var body: some View {
        V2Label(text, 13.44, Paper.muted, 400, 22)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 12).padding(.vertical, 9.9)
            .background(Paper.round(12).fill(Paper.ground))
            .overlay(Paper.round(12).stroke(Paper.darkLine, style: StrokeStyle(lineWidth: 1, dash: [2, 1.5])))
    }
}

/// 建議欄（照 Android `SuggestionsBody`）。
struct SuggestionsBody: View {
    let state: V2Workspace
    let actor: Int32
    let save: ((V2Workspace) -> V2Workspace?) -> Void
    let open: (String) -> Void
    @State private var filter = 0
    private let types = ["all", "confirm", "life", "group"]

    var body: some View {
        let remaining = Int(state.remaining(actor: actor))
        let choices = (state.suggestions[KotlinInt(int: actor)] as? [KotlinInt: KotlinInt]) ?? [:]
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 10) {
                    V2Label("💡 大D建議", 21.6, Paper.navy, 700, 35.64, serif: true).frame(maxWidth: .infinity, alignment: .leading)
                    PaperPill(label: "☀︎ 今天", small: true) { open("today") }
                    if remaining > 0 { CountDot(count: remaining, size: 24, muted: false) }
                }
                Spacer().frame(height: 14)
                V2Label("大D 主動整理好、等你點頭的事都在這一欄。每則都寫明從哪裡來、為什麼建議；你不確認，大D 不會自己對外發送或公開。",
                        14.72, Paper.muted, 400, 24.29)
                Spacer().frame(height: 10)
                ChipFlow(spacing: 8) {
                    ForEach(Array(["全部", "要你確認", "生活建議", "群組秘書"].enumerated()), id: \.offset) { i, label in
                        PaperPill(label: label, on: filter == i) { filter = i }
                    }
                }
                Spacer().frame(height: 12)
                WatchSuggestCard(go: open)
                ForEach(Array(V2Suggestion.all.enumerated()), id: \.offset) { index, c in
                    let type = types.firstIndex(of: c.kind) ?? 1
                    if filter == 0 || filter == type {
                        card(index, c, type: type, choice: choices[KotlinInt(int: Int32(index))].map { Int($0.int32Value) })
                    }
                }
                if remaining == 0 {
                    Spacer().frame(height: 12)
                    SheetCard {
                        V2Label("都處理完了 🎉")
                        V2Label("新的建議會先進這一欄；重要的才即時提醒，一般的等每日摘要，不吵你。", 14.4, Paper.muted, 400, 23.76)
                    }
                }
                Spacer().frame(height: 12)
                SheetCard {
                    V2Label("建議怎麼來、怎麼關", 16, Paper.navy, 700, 26.4)
                    Spacer().frame(height: 6)
                    V2Label("大D 只用你授權的資料：你的記錄、你加入的群組。生活建議、群組秘書、佈告欄編輯三類都能在「我的」逐類關閉；對外發送、提醒全群、公開資料，永遠要你確認。",
                            14.4, Paper.muted, 400, 23.76)
                }
            }
            .padding(.horizontal, 18).padding(.top, 16).padding(.bottom, 18)
        }
        .accessibilityIdentifier("suggestBody")
    }

    private func card(_ index: Int, _ c: V2Suggestion, type: Int, choice: Int?) -> some View {
        let t = max(1, type) - 1
        let border = [Paper.redFrame, Paper.blueFrame, Paper.greenFrame][t]
        let bg = [v2Tint(0xFFFFFBF7), v2Tint(0xFFF8FCFE), v2Tint(0xFFF8FCF9)][t]
        let accent = index == 6 ? v2Tint(0xFF7A5A06) : [Paper.red, Paper.blue, Paper.green][t]
        let pale = index == 6 ? v2Tint(0xFFF1E2BC) : [v2Tint(0xFFF9E4E2), v2Tint(0xFFE1F0F5), v2Tint(0xFFE2F0E8)][t]
        let done = state.resolved(actor: actor, index: Int32(index))
        return SheetCard(border: border, bg: bg) {
            HStack {
                V2Label(c.tag, 12, accent, 900, 19.8)
                    .padding(.horizontal, 9).padding(.vertical, 2).background(Capsule().fill(pale))
                Spacer()
                V2Label(c.time, 12.8, Paper.muted, 400, 21.12)
            }
            Spacer().frame(height: 8)
            V2Label(c.title, 16, Paper.navy, 700, 26.4)
            Spacer().frame(height: 6)
            V2Label(c.body, 14.4, Paper.muted, 400, 23.76, spacing: index == 4 ? 0.023 : 0.012)
            Spacer().frame(height: 8)
            Reason(text: c.why)
            Spacer().frame(height: 12)
            if done, let choice, choice < c.options.count {
                V2Label(c.options[choice].result, 14.72, Paper.green, 900, 24.29)
            } else {
                let rows = stride(from: 0, to: c.options.count, by: 2).map { Array($0..<min($0 + 2, c.options.count)) }
                VStack(spacing: 9) {
                    ForEach(rows, id: \.self) { row in
                        HStack(spacing: 9) {
                            ForEach(row, id: \.self) { i in option(index, i, c.options[i], choice: choice) }
                        }
                    }
                }
            }
        }
        .opacity(done ? 0.72 : 1)
        .padding(.top, 11.65)
        .accessibilityIdentifier("suggestCard\(index)")
    }

    private func option(_ index: Int, _ i: Int, _ o: V2Suggestion.Option, choice: Int?) -> some View {
        let later = index == 1 && i == 3 && choice == 3
        let label = later ? "✓ 好，截止前 3 小時再提醒你一次" : o.label
        return Button {
            if o.result == "watch" { open("watch") }
            else if !later { save { $0.chooseSuggestion(actor: actor, index: Int32(index), option: Int32(i)) } }
        } label: {
            V2Label(label, 13.33, i == 0 ? Paper.card : Paper.second, 900, 19, align: .center)
                .padding(12).frame(maxWidth: .infinity, minHeight: 46)
                .background(Paper.round(12).fill(i == 0 ? Paper.gold : Paper.ground))
                .overlay(Paper.round(12).stroke(i == 0 ? Paper.gold : Paper.darkLine, lineWidth: 1.14))
                .contentShape(Paper.round(12))
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("suggest-\(index)-\(i)")
    }
}
