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
                V2Label(tag, 12, Daily.azure, 900, 19.8, literal: true)
                    .padding(.horizontal, 9).padding(.vertical, 2).background(Capsule().fill(Daily.azureSoft))
            }
        }
        .frame(minHeight: 46).padding(.top, 6).padding(.bottom, 14)
    }
}

/// 原稿 .card：卡片底、細框、圓角 18、內距 15。
struct DCard<Content: View>: View {
    var frame: Color = Daily.line
    var top: CGFloat = 15, bottom: CGFloat = 15
    @ViewBuilder let content: () -> Content
    var body: some View {
        VStack(alignment: .leading, spacing: 0, content: content)
            .padding(.horizontal, 15).padding(.top, top).padding(.bottom, bottom)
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
    var body: some View { V2Label(text, 14.4, Daily.muted, 400, 23.76, literal: true) }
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
    var body: some View {
        if let text { V2Label(text, 14.72, color, 900, 23.55, literal: true).padding(.top, 12).accessibilityAddTraits(.updatesFrequently) }
    }
}

/// 原稿 .export-row：兩格大按鈕（粗字＋小字說明）。
struct DExportRow: View {
    let items: [(title: String, small: String, pending: Bool)]
    var ids: [String] = []
    let click: (Int) -> Void
    var body: some View {
        HStack(spacing: 9) {
            ForEach(items.indices, id: \.self) { i in
                Button { click(i) } label: {
                    VStack(spacing: 0) {
                        V2Label(items[i].title, 15.2, Daily.navy2, 900, 18, align: .center, literal: true)
                        V2Label(items[i].small, 12.48, Daily.muted, 500, 15, align: .center, literal: true)
                    }
                    .padding(.horizontal, 8).padding(.vertical, 12)
                    .frame(maxWidth: .infinity, minHeight: 52, maxHeight: .infinity)
                    .background(Paper.round(14).fill(Daily.card)).overlay(Paper.round(14).stroke(Daily.line2, lineWidth: Daily.hair))
                    .opacity(items[i].pending ? 0.45 : 1)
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
let v2DailyTab: [String: Int] = ["recdetail": 1]
