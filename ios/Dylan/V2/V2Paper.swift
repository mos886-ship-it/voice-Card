import SwiftUI

/// V2 的基本元件（照 Android `V2Paper.kt`、`V2Shell.kt` 開頭、`V2Suggestions.kt` 的 PaperPill）。
/// 尺寸都照 Android 的 sp／dp 數字（iOS pt 約等於 dp）。

private func v2Weight(_ w: Int) -> Font.Weight {
    switch w {
    case ..<350: .light
    case ..<450: .regular
    case ..<550: .medium
    case ..<650: .semibold
    case ..<750: .bold
    case ..<850: .heavy
    default: .black
    }
}

/// 文字：預設會翻譯（`.tr`）；`line` 是行高（跟 Android 一樣，預設字級 × 1.4）。
struct V2Label: View {
    let text: String
    var size: CGFloat = 16
    var color: Color = Paper.navy
    var weight: Int = 700
    var line: CGFloat? = nil
    var spacing: CGFloat = 0
    var serif = false
    var align: TextAlignment = .leading
    var maxLines: Int? = nil
    var literal = false
    /// 中文時加粗的字詞（照 Android `strong`），顏色 strongColor。
    var strong: [String] = []
    var strongColor: Color = Paper.navy

    init(_ text: String, _ size: CGFloat = 16, _ color: Color = Paper.navy, _ weight: Int = 700, _ line: CGFloat? = nil,
         spacing: CGFloat = 0, serif: Bool = false, align: TextAlignment = .leading, maxLines: Int? = nil, literal: Bool = false,
         strong: [String] = [], strongColor: Color = Paper.navy) {
        self.text = text; self.size = size; self.color = color; self.weight = weight; self.line = line
        self.spacing = spacing; self.serif = serif; self.align = align; self.maxLines = maxLines; self.literal = literal
        self.strong = strong; self.strongColor = strongColor
    }

    private var content: Text {
        let shown = literal ? text : text.tr
        guard !strong.isEmpty, I18n.lang == "zh" else { return Text(shown) }   // 只有中文（沒翻譯）才加粗，跟 Android 一樣
        var a = AttributedString(shown)
        for word in strong {
            if let r = a.range(of: word) { a[r].font = .system(size: size, weight: .bold); a[r].foregroundColor = strongColor }
        }
        return Text(a)
    }

    var body: some View {
        let lineHeight = line ?? size * 1.4
        let natural = size * 1.2
        content
            .font(.system(size: size, weight: Self.fontWeight(weight), design: serif || V2Look.t.serif ? .serif : .default))
            .tracking(spacing * size)
            .lineSpacing(max(0, lineHeight - natural))
            .padding(.vertical, max(0, lineHeight - natural) / 2)
            .foregroundStyle(color)
            .multilineTextAlignment(align)
            .lineLimit(maxLines)
            .fixedSize(horizontal: false, vertical: true)
    }

    static func fontWeight(_ w: Int) -> Font.Weight { v2Weight(w) }
}

/// 設計稿的向量圖示（Assets「V2/v2_*」）；dim＝未選中（淡一點）。
struct Bird: View {
    let name: String
    var size: CGFloat
    var dim = false
    init(_ name: String, _ size: CGFloat, dim: Bool = false) { self.name = name; self.size = size; self.dim = dim }
    /// 匯入主題套件裡的圖示，沒有就用內建藍鵲圖。
    private var icon: Image {
        if let url = V2Look.t.iconFiles[name], let image = UIImage(contentsOfFile: url.path) { return Image(uiImage: image) }
        return Image("V2/v2_" + name)
    }
    var body: some View {
        icon.resizable().interpolation(.high).scaledToFit()
            .frame(width: size, height: size)
            .saturation(dim ? 0.7 : 1).opacity(dim ? 0.72 : 1)
            .accessibilityHidden(true)
    }
}

struct CountDot: View {
    let count: Int
    var size: CGFloat = 17
    var muted = true
    var body: some View {
        let font: CGFloat = size == 17 ? 10.56 : size == 20 ? 11.52 : 13.6
        Circle().fill(Paper.red).frame(width: size, height: size)
            .overlay(V2Label(String(count), font, size == 24 && muted ? Paper.muted : Paper.card, 900, font * 1.2, literal: true))
            .accessibilityLabel("{0} 件".trf(count))
    }
}

/// 膠囊選項。
struct PaperPill: View {
    let label: String
    var on = false
    var small = false
    let click: () -> Void
    var body: some View {
        Button(action: click) {
            V2Label(label, 14.4, on ? Paper.onSel : Paper.second, 700, 20)
                .padding(.horizontal, small ? 13 : 16).padding(.vertical, small ? 7 : 9)
                .frame(minHeight: small ? 36 : 40)
                .background(Paper.pill.fill(on ? Paper.sel : Paper.card))
                .overlay(Paper.pill.stroke(on ? Paper.sel : Paper.darkLine, lineWidth: 1.14))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}

/// 標題（襯線、深藍）。
struct Head: View {
    let label: String
    init(_ label: String) { self.label = label }
    var body: some View { V2Label(label, 19.2, Paper.navy, 900, serif: true).frame(maxWidth: .infinity, alignment: .leading) }
}

/// 說明字。
struct Note: View {
    let label: String
    var literal = false
    init(_ label: String, literal: Bool = false) { self.label = label; self.literal = literal }
    var body: some View { V2Label(label, 14.4, Paper.muted, 500, 22, literal: literal).frame(maxWidth: .infinity, alignment: .leading) }
}

/// 紙卡。
struct Panel<Content: View>: View {
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 10) { content }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 16).padding(.vertical, 15.6)
            .background(Paper.round(18).fill(Paper.card).shadow(color: .black.opacity(0.12), radius: 1.5, y: 1))
            .overlay(Paper.round(18).stroke(Paper.line, lineWidth: 1.14))
    }
}

/// 功能按鈕：主要（primary）＝主題的功能鈕色；其他＝紙卡底加外框。
struct Act: View {
    let label: String
    var primary = false
    let click: () -> Void
    init(_ label: String, primary: Bool = false, click: @escaping () -> Void) {
        self.label = label; self.primary = primary; self.click = click
    }
    var body: some View {
        Button(action: click) {
            V2Label(label, primary ? 16.32 : 15.2, primary ? Paper.onAction : Paper.navy, 900, 22, align: .center)
                .frame(maxWidth: .infinity, minHeight: primary ? 54 : 48)
                .padding(.horizontal, 16)
                .background(Paper.round(16).fill(primary ? Paper.action : Paper.card)
                    .shadow(color: .black.opacity(primary ? 0.18 : 0), radius: 2, y: 1.5))
                .overlay(Paper.round(16).stroke(primary ? .clear : Paper.darkLine, lineWidth: 1.14))
                .contentShape(Paper.round(16))
        }
        .buttonStyle(.plain)
    }
}

/// 橫向膠囊選項列。
struct Choices: View {
    let items: [String]
    let selected: Int
    let select: (Int) -> Void
    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(Array(items.enumerated()), id: \.offset) { i, item in
                    PaperPill(label: item, on: i == selected, small: true) { select(i) }
                }
            }
        }
    }
}

/// 勾選：主題的多選勾選鈕。
struct V2Toggle: View {
    let label: String
    let value: Bool
    let click: () -> Void
    var body: some View {
        Button(action: click) {
            HStack {
                V2Label(label, 15.2, Paper.navy, 700).frame(maxWidth: .infinity, alignment: .leading)
                Paper.round(7).fill(value ? Paper.check : Paper.card).frame(width: 26, height: 26)
                    .overlay(Paper.round(7).stroke(value ? Paper.check : Paper.darkLine, lineWidth: 1.5))
                    .overlay { if value { V2Label("✓", 15, Paper.onCheck, 900, literal: true) } }
            }
            .padding(.vertical, 6).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(value ? .isSelected : [])
    }
}

/// 一行輸入框。
struct V2Input: View {
    let label: String
    @Binding var value: String
    var body: some View {
        TextField(label.tr, text: Binding(get: { value }, set: { value = String($0.prefix(300)) }))
            .font(.system(size: 16)).foregroundStyle(Paper.navy)
            .padding(.horizontal, 14).padding(.vertical, 13)
            .background(Paper.round(14).fill(Paper.card))
            .overlay(Paper.round(14).stroke(Paper.darkLine, lineWidth: 1))
    }
}

/// 細分隔線。
struct HairLine: View {
    var height: CGFloat = 0.76
    var body: some View { Rectangle().fill(Paper.line).frame(height: height) }
}

extension View {
    /// 主題的背景畫（淡淡鋪在頁底）。
    @ViewBuilder func v2ThemeArt() -> some View {
        if let image = V2Look.t.backgroundFile.flatMap({ UIImage(contentsOfFile: $0.path) })
            ?? V2Look.t.art.flatMap({ UIImage(named: $0) ?? Self.bundledArt($0) }) {
            background(Image(uiImage: image).resizable().scaledToFill().opacity(V2Look.t.dark ? 0.45 : 0.3)
                .ignoresSafeArea().allowsHitTesting(false))
        } else { self }
    }

    private static func bundledArt(_ name: String) -> UIImage? {
        Bundle.main.url(forResource: name, withExtension: "webp").flatMap { try? Data(contentsOf: $0) }.flatMap(UIImage.init(data:))
    }
}
