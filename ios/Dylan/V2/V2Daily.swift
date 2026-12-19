import SwiftUI

/// 補齊 8 頁（藍鵲大D-補齊8頁-Claude交接包 index.html，class="app-screen daily"）共用的元件（照 Android `V2Daily.kt`）。
/// 日常低反差：背景 #F8F1DF、卡片 #FFFCF3、邊框 #E7DCC2；選中＝淺底＋柔和細框＋深色粗字。顏色經 v2Tint，換主題時跟著變。
enum Daily {
    static var ground: Color { v2Tint(0xFFF8F1DF) }
    static var card: Color { v2Tint(0xFFFFFCF3) }
    static var line: Color { v2Tint(0xFFE7DCC2) }
    static var line2: Color { v2Tint(0xFFD8C9A8) }
    static var navy: Color { v2Tint(0xFF141C2D) }
    static var navy2: Color { v2Tint(0xFF22304A) }
    static var muted: Color { v2Tint(0xFF525D6E) }
    static var green: Color { v2Tint(0xFF2E7D5B) }
    static var goldText: Color { v2Tint(0xFF8A6508) }
    static var azure: Color { v2Tint(0xFF17779E) }
    static var azureSoft: Color { v2Tint(0xFFEAF1F3) }
    static var azureLine: Color { v2Tint(0xFFB9CED7) }
    static var azureFrame: Color { v2Tint(0xFFC3D8E1) }
    static var played: Color { v2Tint(0xFF7FAEC2) }
    static var goldSoft: Color { v2Tint(0xFFF7ECD2) }
    static var doneBg: Color { v2Tint(0xFFECF3EE) }
    static var doneLine: Color { v2Tint(0xFFBFD8C9) }
    static var doneInk: Color { v2Tint(0xFF256A4C) }
    static var dangerInk: Color { v2Tint(0xFFA94A52) }
    static var dangerLine: Color { v2Tint(0xFFE0C6C9) }
    static var softInset: Color { v2Tint(0xFFF6EEDB) }
    /// CSS 1px 在原稿畫成 0.67 的細線。
    static let hair: CGFloat = 0.67
}

/// 頁首：‹ 返回鈕、大D 姿勢圖、標題（明體）、右側標籤。
struct DailyTitle: View {
    let back: String, icon: String, title: String, tag: String?
    var tagBg: Color = Daily.azureSoft, tagFg: Color = Daily.azure
    let onBack: () -> Void
    var body: some View {
        HStack(spacing: 10) {
            Button(action: onBack) {
                V2Label(back, 14.08, Daily.navy2, 900, 20, literal: true)
                    .padding(.horizontal, 13).padding(.vertical, 7).frame(minHeight: 40)
                    .background(Capsule().fill(Daily.card)).overlay(Capsule().stroke(Daily.line, lineWidth: Daily.hair))
            }
            .buttonStyle(.plain).accessibilityIdentifier("dailyBack")
            Bird(icon, 46)
            V2Label(title, 21.6, Daily.navy, 700, 35.64, serif: true, literal: true)
            Spacer(minLength: 0)
            if let tag {
                V2Label(tag, 12, tagFg, 900, 19.8, literal: true)
                    .padding(.horizontal, 9).padding(.vertical, 2).background(Capsule().fill(tagBg))
            }
        }
        .frame(minHeight: 46).padding(.top, 6).padding(.bottom, 14)
    }
}

/// 原稿 .card：卡片底、細框、圓角 18、內距 15。
struct DCard<Content: View>: View {
    var frame: Color = Daily.line
    var top: CGFloat = 15, bottom: CGFloat = 15, inner: CGFloat = 15
    @ViewBuilder let content: () -> Content
    var body: some View {
        VStack(alignment: .leading, spacing: 0, content: content)
            .padding(.horizontal, inner).padding(.top, top).padding(.bottom, bottom)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Paper.round(18).fill(Daily.card).shadow(color: .black.opacity(0.06), radius: 0.5, y: 0.5))
            .overlay(Paper.round(18).stroke(frame, lineWidth: Daily.hair))
    }
}

struct DH4: View {
    let text: String
    var body: some View { V2Label(text, 16, Daily.navy, 700, 26.4, literal: true).padding(.bottom, 6) }
}

struct DP: View {
    let text: String
    var align: TextAlignment = .leading
    var body: some View { V2Label(text, 14.4, Daily.muted, 400, 23.76, align: align, literal: true) }
}

/// 原稿 .pill（選中＝淺藍底細框深字）；pending＝待補（變灰、還是按得到，按了說明待補）。
struct DPill: View {
    let label: String
    var on = false, pending = false
    var minWidth: CGFloat = 0
    let click: () -> Void
    var body: some View {
        Button(action: click) {
            V2Label(label, 14.4, on ? Daily.navy : Daily.navy2, 700, 20, literal: true)
                .padding(.horizontal, 15).padding(.vertical, 8).frame(minWidth: minWidth, minHeight: 40)
                .background(Capsule().fill(on ? Daily.azureSoft : Daily.card))
                .overlay(Capsule().stroke(on ? Daily.azureLine : Daily.line2, lineWidth: Daily.hair))
                .opacity(pending ? 0.45 : 1)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}

/// 原稿 .watch-status：綠色粗字的一行狀態。
struct DStatus: View {
    let text: String?
    var color: Color = Daily.green
    var center = false
    var body: some View {
        if let text { V2Label(text, 14.72, color, 900, 23.55, align: center ? .center : .leading, literal: true).padding(.top, 12).accessibilityAddTraits(.updatesFrequently) }
    }
}

/// 原稿 .export-row：兩格大按鈕（粗字＋小字說明）。
struct DExportRow: View {
    let items: [(title: String, small: String, pending: Bool)]
    var ids: [String] = []
    /// pending＝待補或現在按不了：原稿 disabled 的鈕外觀不變，給了 dim 就只有 dim 的變灰。
    var dim: [Bool]? = nil
    let click: (Int) -> Void
    var body: some View {
        HStack(spacing: 9) {
            ForEach(items.indices, id: \.self) { i in
                Button { click(i) } label: {
                    VStack(spacing: 0) {
                        V2Label(items[i].title, 15.2, Daily.navy2, 900, 18, align: .center, literal: true)
                        if !items[i].small.isEmpty { V2Label(items[i].small, 12.48, Daily.muted, 500, 15, align: .center, literal: true) }
                    }
                    .padding(.horizontal, 8).padding(.vertical, 12)
                    .frame(maxWidth: .infinity, minHeight: 52, maxHeight: .infinity)
                    .background(Paper.round(14).fill(Daily.card)).overlay(Paper.round(14).stroke(Daily.line2, lineWidth: Daily.hair))
                    .opacity((dim.map { i < $0.count && $0[i] } ?? items[i].pending) ? 0.45 : 1)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain).accessibilityIdentifier(i < ids.count ? ids[i] : "")
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(.top, 12)
    }
}

/// 原稿 .assist-more：整列寬的次要按鈕（刪除用紅字紅框）。
struct DWide: View {
    let label: String
    var danger = false
    let click: () -> Void
    var body: some View {
        Button(action: click) {
            V2Label(label, 13.33, danger ? Daily.dangerInk : Daily.navy2, 900, 18, literal: true)
                .padding(10).frame(maxWidth: .infinity, minHeight: 44)
                .background(Paper.round(12).fill(Daily.card))
                .overlay(Paper.round(12).stroke(danger ? Daily.dangerLine : Daily.line2, lineWidth: Daily.hair))
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain).padding(.top, 12)
    }
}

/// 清單列之間的細分隔線（最後一列不畫）。
struct DRule: View {
    let show: Bool
    var body: some View { if show { Rectangle().fill(Daily.line).frame(height: Daily.hair) } }
}

/// 原稿 .todo-item 的勾選框（22×22、圓角 7）。
struct DBox: View {
    let done: Bool
    var body: some View {
        RoundedRectangle(cornerRadius: 7).fill(done ? Daily.doneBg : Daily.card)
            .overlay(RoundedRectangle(cornerRadius: 7).stroke(done ? Daily.doneLine : Daily.line2, lineWidth: 1.33))
            .overlay { if done { V2Label("✓", 12.8, Daily.doneInk, 900, 18.56, literal: true) } }
            .frame(width: 22, height: 22)
    }
}

/// 補齊 8 頁的路由，與各頁在分頁列亮哪一格（1＝記錄、3＝飲食、-1＝都不亮）。
let v2DailyTab: [String: Int] = ["recdetail": 3, "record": 3, "foodlog": 2, "foodanalysis": 2, "photo": 2, "translate": 1, "translatesettings": 4, "say": 3]

/// 原稿 .cta-full（日常版）：整列淺藍底細框深字，圓角 16、內距 16、上距 14。
struct DCta: View {
    let label: String
    var bg: Color = Daily.azureSoft, line: Color = Daily.azureLine, ink: Color = Daily.navy
    let click: () -> Void
    var body: some View {
        Button(action: click) {
            V2Label(label, 16.32, ink, 900, 24, literal: true).padding(16).frame(maxWidth: .infinity)
                .background(Paper.round(16).fill(bg)).overlay(Paper.round(16).stroke(line, lineWidth: Daily.hair)).contentShape(Rectangle())
        }
        .buttonStyle(.plain).padding(.top, 14)
    }
}

/// 原稿 .kv＋.switch：左邊粗字＋小字說明，右邊 50×30 開關（開＝綠）。pending＝待補（灰）。
struct DSwitchRow: View {
    let title: String, sub: String
    let on: Bool
    var pending = false
    let click: () -> Void
    var body: some View {
        Button(action: click) {
            HStack {
                VStack(alignment: .leading, spacing: 0) {
                    V2Label(title, 14.88, Daily.navy, 700, 22, literal: true)
                    V2Label(sub, 12.8, Daily.muted, 500, 18.56, literal: true)
                }
                Spacer(minLength: 8)
                Capsule().fill(on ? v2Tint(0xFF6FA287) : Daily.line2).frame(width: 50, height: 30)
                    .overlay(alignment: on ? .trailing : .leading) { Circle().fill(.white).frame(width: 24, height: 24).shadow(radius: 1).padding(3) }
                    .opacity(pending ? 0.45 : 1)
            }
            .padding(.horizontal, 2).padding(.vertical, 9).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}

/// 「今天／昨天／週X／M月D日」（明細、錄音、說共用）。
func v2DayWord(_ date: Date) -> String {
    let cal = Calendar.current
    let diff = cal.dateComponents([.day], from: cal.startOfDay(for: date), to: cal.startOfDay(for: Date())).day ?? 99
    let week = ["週日", "週一", "週二", "週三", "週四", "週五", "週六"]
    if diff == 0 { return "今天".tr }
    if diff == 1 { return "昨天".tr }
    if (0..<7).contains(diff) { return week[cal.component(.weekday, from: date) - 1].tr }
    return "{0}月{1}日".trf(cal.component(.month, from: date), cal.component(.day, from: date))
}
