import SwiftUI

/// V2 畫面的主題（照 Android `V2Look.kt`）：顏色、圓角、選擇鈕、功能鈕、字體、背景畫。
/// 預設「藍鵲紙本」＝設計交接包的 design-tokens，數值不能改（視覺比對靠它）。
struct V2Tokens {
    var ground, inset, navy, second, muted, gold, cream, blue, red, green, line, darkLine: Color
    var goldFrame, blueFrame, redFrame, greenFrame: Color
    /// 卡片底色，也是選中鈕、功能鈕上的字色。
    var card: Color
    var sel, onSel: Color
    var action, onAction: Color
    var shellInk, shellAccent, shellSoft, shellBg, shellNote: Color
    var tagGold, tagGoldText, tagBlue: Color
    var dark = false
    var serif = false
    var radiusScale: CGFloat = 1
    var radiusMax: CGFloat? = nil
    /// 選擇鈕的圓角（nil＝膠囊）。
    var pillRadius: CGFloat? = nil
    /// 背景畫（iOS 已有的 InkBG 資料夾檔名，不含副檔名）。
    var art: String? = nil
    var check: Color? = nil
    var onCheck: Color? = nil
}

extension Color {
    /// 0xAARRGGBB
    init(argb: UInt32) {
        self.init(.sRGB, red: Double((argb >> 16) & 0xFF) / 255, green: Double((argb >> 8) & 0xFF) / 255,
                  blue: Double(argb & 0xFF) / 255, opacity: Double((argb >> 24) & 0xFF) / 255)
    }
}

private func c(_ v: UInt32) -> Color { Color(argb: v) }

enum V2Theme: String, CaseIterable, Identifiable {
    case paper, clear, taiwan, ukiyoe, ink
    var id: String { rawValue }

    var label: String {
        switch self {
        case .paper: "藍鵲紙本"
        case .clear: "清晰"
        case .taiwan: "台灣"
        case .ukiyoe: "浮世繪"
        case .ink: "水墨"
        }
    }

    var note: String {
        switch self {
        case .paper: "米黃紙底、深藍字、金色主要按鈕，設計稿原樣。"
        case .clear: "淺灰底、白卡片、藍色重點，方正好讀。"
        case .taiwan: "夜藍深色、晶片青重點、梅花紅，配島嶼電路背景畫。"
        case .ukiyoe: "和紙底、普魯士藍與朱紅，方角木刻版畫造型，配藝伎武士背景畫。"
        case .ink: "宣紙底、墨黑字、朱紅印章按鈕，圓潤筆意，配孤舟背景畫。"
        }
    }

    var tokens: V2Tokens {
        switch self {
        case .paper:
            V2Tokens(ground: c(0xFFF6EFDC), inset: c(0xFFEFE4C8), navy: c(0xFF141C2D), second: c(0xFF22304A),
                     muted: c(0xFF525D6E), gold: c(0xFFB8860B), cream: c(0xFFFFF6DB), blue: c(0xFF17779E),
                     red: c(0xFFC62F3B), green: c(0xFF2E7D5B), line: c(0xFFC4B48C), darkLine: c(0xFFA38F5F),
                     goldFrame: c(0xFFC79A1E), blueFrame: c(0xFF4E94B5), redFrame: c(0xFFCE5B64), greenFrame: c(0xFF4E9A76),
                     card: .white, sel: c(0xFF141C2D), onSel: .white, action: c(0xFFB8860B), onAction: .white,
                     shellInk: c(0xFF123353), shellAccent: c(0xFF006966), shellSoft: c(0xFFE2F3F0), shellBg: c(0xFFF2F6FA),
                     shellNote: c(0xFF405A71), tagGold: c(0xFFF1E2BC), tagGoldText: c(0xFF7A5A06), tagBlue: c(0xFFE1F0F5),
                     check: c(0xFF2E7D5B), onCheck: .white)
        case .clear:
            V2Tokens(ground: c(0xFFF5F6F8), inset: c(0xFFEDEFF3), navy: c(0xFF101828), second: c(0xFF344054),
                     muted: c(0xFF5D6675), gold: c(0xFF1F5BD8), cream: c(0xFFF8FAFF), blue: c(0xFF1F5BD8),
                     red: c(0xFFC4221F), green: c(0xFF1E7A4C), line: c(0xFFE3E6EB), darkLine: c(0xFFC3C9D2),
                     goldFrame: c(0xFF7FA3EC), blueFrame: c(0xFF7FA3EC), redFrame: c(0xFFE48C8A), greenFrame: c(0xFF7FBF9C),
                     card: .white, sel: c(0xFF1F5BD8), onSel: .white, action: c(0xFF1F5BD8), onAction: .white,
                     shellInk: c(0xFF101828), shellAccent: c(0xFF1F5BD8), shellSoft: c(0xFFE8EFFC), shellBg: c(0xFFF5F6F8),
                     shellNote: c(0xFF5D6675), tagGold: c(0xFFE8EFFC), tagGoldText: c(0xFF1F5BD8), tagBlue: c(0xFFE6F4EC),
                     radiusScale: 0.6, pillRadius: 8)
        case .taiwan:
            V2Tokens(ground: c(0xFF08121D), inset: c(0xFF12212F), navy: c(0xFFE6F1F5), second: c(0xFFB5C8D3),
                     muted: c(0xFF8FA8B6), gold: c(0xFFE9B949), cream: c(0xFF1A2D3E), blue: c(0xFF4F9BE0),
                     red: c(0xFFE0475B), green: c(0xFF3DD6A0), line: c(0xFF24435A), darkLine: c(0xFF2E5570),
                     goldFrame: c(0xFFE9B949), blueFrame: c(0xFF2CC8D8), redFrame: c(0xFFE0475B), greenFrame: c(0xFF3DD6A0),
                     card: c(0xFF12212F), sel: c(0xFF2CC8D8), onSel: c(0xFF08121D), action: c(0xFF178C9C), onAction: .white,
                     shellInk: c(0xFFE6F1F5), shellAccent: c(0xFF2CC8D8), shellSoft: c(0xFF1A2D3E), shellBg: c(0xFF08121D),
                     shellNote: c(0xFF8FA8B6), tagGold: c(0xFF3A3218), tagGoldText: c(0xFFE9B949), tagBlue: c(0xFF12313D),
                     dark: true, art: "taiwan_bg_island")
        case .ukiyoe:
            V2Tokens(ground: c(0xFFF0E4C8), inset: c(0xFFEADCBC), navy: c(0xFF2A2522), second: c(0xFF3D342C),
                     muted: c(0xFF5E5245), gold: c(0xFFC8402B), cream: c(0xFFF8F2E4), blue: c(0xFF1E3A6E),
                     red: c(0xFFC8402B), green: c(0xFF2F5E4C), line: c(0xFFB9A57F), darkLine: c(0xFF6E5F4A),
                     goldFrame: c(0xFFC8402B), blueFrame: c(0xFF1E3A6E), redFrame: c(0xFFC8402B), greenFrame: c(0xFF2F5E4C),
                     card: c(0xFFF8F2E4), sel: c(0xFF1E3A6E), onSel: c(0xFFF8F2E4), action: c(0xFFC8402B), onAction: c(0xFFF8F2E4),
                     shellInk: c(0xFF2A2522), shellAccent: c(0xFF1E3A6E), shellSoft: c(0xFFE0D2B0), shellBg: c(0xFFF0E4C8),
                     shellNote: c(0xFF5E5245), tagGold: c(0xFFE6CFA0), tagGoldText: c(0xFF7A2A1C), tagBlue: c(0xFFD5DAE3),
                     serif: true, radiusMax: 3, pillRadius: 2, art: "ukiyoe_bg_geisha")
        case .ink:
            V2Tokens(ground: c(0xFFF2EADB), inset: c(0xFFEFE6D4), navy: c(0xFF1A1A1A), second: c(0xFF3A342C),
                     muted: c(0xFF5A5246), gold: c(0xFFA8322D), cream: c(0xFFFAF5EA), blue: c(0xFF3B4A6B),
                     red: c(0xFFA8322D), green: c(0xFF4A7C59), line: c(0xFFD3C6AE), darkLine: c(0xFF9A8F7E),
                     goldFrame: c(0xFFA8322D), blueFrame: c(0xFF3B4A6B), redFrame: c(0xFFA8322D), greenFrame: c(0xFF4A7C59),
                     card: c(0xFFFAF5EA), sel: c(0xFF1A1A1A), onSel: c(0xFFFAF5EA), action: c(0xFFA8322D), onAction: c(0xFFFAF5EA),
                     shellInk: c(0xFF1A1A1A), shellAccent: c(0xFFA8322D), shellSoft: c(0xFFE9DFCB), shellBg: c(0xFFF2EADB),
                     shellNote: c(0xFF5A5246), tagGold: c(0xFFEAD9C0), tagGoldText: c(0xFFA8322D), tagBlue: c(0xFFDCDDE0),
                     serif: true, radiusScale: 1.3, art: "ink_bg_boat")
        }
    }
}

/// 目前的 V2 主題；一換，所有 V2 畫面重畫。存在 UserDefaults「v2_theme」。
@MainActor
final class V2Look: ObservableObject {
    static let shared = V2Look()
    private static let key = "v2_theme"
    @Published var theme: V2Theme {
        didSet { UserDefaults.standard.set(theme.rawValue, forKey: Self.key); Self.t = theme.tokens }
    }
    /// 畫面直接讀這個（跟 Android `V2Look.t` 一樣）；改主題時 `theme` 會通知重畫。
    nonisolated(unsafe) static var t: V2Tokens = (V2Theme(rawValue: UserDefaults.standard.string(forKey: key) ?? "") ?? .paper).tokens

    private init() {
        theme = V2Theme(rawValue: UserDefaults.standard.string(forKey: Self.key) ?? "") ?? .paper
    }

    /// 設計稿圓角 × radiusScale，最多 radiusMax。
    nonisolated static func round(_ r: CGFloat) -> CGFloat {
        let v = r * t.radiusScale
        return t.radiusMax.map { min(v, $0) } ?? v
    }
}

/// 設計稿的顏色（照 Android `Paper`）。
enum Paper {
    static var ground: Color { V2Look.t.ground }
    static var inset: Color { V2Look.t.inset }
    static var navy: Color { V2Look.t.navy }
    static var second: Color { V2Look.t.second }
    static var muted: Color { V2Look.t.muted }
    static var gold: Color { V2Look.t.gold }
    static var cream: Color { V2Look.t.cream }
    static var blue: Color { V2Look.t.blue }
    static var red: Color { V2Look.t.red }
    static var green: Color { V2Look.t.green }
    static var line: Color { V2Look.t.line }
    static var darkLine: Color { V2Look.t.darkLine }
    static var goldFrame: Color { V2Look.t.goldFrame }
    static var blueFrame: Color { V2Look.t.blueFrame }
    static var redFrame: Color { V2Look.t.redFrame }
    static var greenFrame: Color { V2Look.t.greenFrame }
    static var card: Color { V2Look.t.card }
    static var sel: Color { V2Look.t.sel }
    static var onSel: Color { V2Look.t.onSel }
    static var check: Color { V2Look.t.check ?? V2Look.t.sel }
    static var onCheck: Color { V2Look.t.onCheck ?? V2Look.t.onSel }
    static var action: Color { V2Look.t.action }
    static var onAction: Color { V2Look.t.onAction }

    static func round(_ r: CGFloat) -> RoundedRectangle { RoundedRectangle(cornerRadius: V2Look.round(r), style: .continuous) }
    /// 選擇鈕形狀：膠囊，或主題指定的圓角。
    static var pill: AnyShape {
        if let r = V2Look.t.pillRadius { return AnyShape(RoundedRectangle(cornerRadius: r, style: .continuous)) }
        return AnyShape(Capsule())
    }
}
