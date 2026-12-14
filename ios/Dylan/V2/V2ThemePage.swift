import SwiftUI

/// 「我的 → 外觀主題」（照 Android `V2ThemePage`）：內建主題。
/// Android 還有匯入主題套件／貼上 JSON／匯出；iOS 這一輪先做內建主題（見 交接/iOS_V2/README.md）。
struct V2ThemePage: View {
    @ObservedObject private var look = V2Look.shared
    var body: some View {
        Panel {
            Head("內建主題")
            ForEach(V2Theme.allCases) { th in
                ThemeRow(key: th.rawValue, name: th.label.tr, note: th.note.tr, k: th.tokens, on: look.theme == th) { look.theme = th }
            }
        }
    }
}

/// 一列主題：用那個主題自己的顏色、圓角、選擇鈕、功能鈕畫預覽。
private struct ThemeRow: View {
    let key, name, note: String
    let k: V2Tokens
    let on: Bool
    let choose: () -> Void
    var body: some View {
        let pill = AnyShape(k.pillRadius.map { RoundedRectangle(cornerRadius: $0, style: .continuous) } ?? RoundedRectangle(cornerRadius: 999, style: .continuous))
        let r = k.radiusMax.map { min(16 * k.radiusScale, $0) } ?? 16 * k.radiusScale
        let card = RoundedRectangle(cornerRadius: r, style: .continuous)
        let design: Font.Design = k.serif ? .serif : .default
        Button(action: choose) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 6) {
                    Text((on ? "✓ " : "") + name).font(.system(size: 16, weight: .black, design: design)).foregroundStyle(k.navy)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Text("選中".tr).font(.system(size: 12, weight: .heavy, design: design)).foregroundStyle(k.onSel)
                        .padding(.horizontal, 12).padding(.vertical, 4).background(pill.fill(k.sel))
                    Text("選項".tr).font(.system(size: 12, weight: .bold, design: design)).foregroundStyle(k.second)
                        .padding(.horizontal, 12).padding(.vertical, 4).background(pill.fill(k.card)).overlay(pill.stroke(k.darkLine, lineWidth: 1))
                }
                Text(note).font(.system(size: 12.5, weight: .medium, design: design)).foregroundStyle(k.muted)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Text("功能按鈕".tr).font(.system(size: 13, weight: .black, design: design)).foregroundStyle(k.onAction)
                    .frame(maxWidth: .infinity).padding(8).background(card.fill(k.action))
            }
            .padding(12)
            .background(card.fill(k.ground))
            .overlay(card.stroke(on ? k.sel : k.darkLine, lineWidth: on ? 3 : 1))
            .contentShape(card)
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("theme_" + key)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}
