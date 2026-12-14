import SwiftUI
import WatchConnectivity

/// 「你的手錶還沒裝大D」提醒的次數（照 Android `WatchRemind`）：稍後＝7 天後再一次，延過 2 次就不再出現。
enum WatchRemind {
    private static let p = "v2-watch."
    static let week: TimeInterval = 7 * 24 * 3600
    private static var d: UserDefaults { .standard }

    static func showCard(_ now: Date = Date()) -> Bool {
        !d.bool(forKey: p + "never") && !d.bool(forKey: p + "greeted") && now.timeIntervalSince1970 >= d.double(forKey: p + "next")
    }
    static func later(_ now: Date = Date()) {
        let n = d.integer(forKey: p + "later") + 1
        d.set(n, forKey: p + "later")
        d.set(now.timeIntervalSince1970 + week, forKey: p + "next")
        if n > 2 { d.set(true, forKey: p + "never") }
    }
    static func never() { d.set(true, forKey: p + "never") }
    static func greeted() { d.set(true, forKey: p + "greeted") }
}

/// 手錶狀態：已配對、手錶版大D 有沒有裝（WatchConnectivity；模擬器上沒有配對手錶時兩者都是 false）。
struct WatchStatus: Equatable {
    var paired = false
    var installed = false

    static var current: WatchStatus {
        guard WCSession.isSupported() else { return WatchStatus() }
        let s = WCSession.default
        guard s.activationState == .activated else { return WatchStatus() }
        return WatchStatus(paired: s.isPaired, installed: s.isWatchAppInstalled)
    }
}

/// 卡片（照 Android V2Devices `Card`）。
struct DeviceCard<Content: View>: View {
    var frame: Color? = nil
    var top: CGFloat = 15
    var bottom: CGFloat = 15
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.leading, 15).padding(.trailing, 15).padding(.top, top).padding(.bottom, bottom)
            .background(Paper.round(18).fill(Paper.card).shadow(color: .black.opacity(0.12), radius: 1.5, y: 1))
            .overlay(Paper.round(18).stroke(frame ?? Paper.line, lineWidth: 1.5))
    }
}

/// 建議卡下方一排按鈕（照 Android `SuggestActions`）：(文字, 代號, 主要)。
struct SuggestActions: View {
    let items: [(String, String, Bool)]
    let click: (String) -> Void
    var body: some View {
        HStack(spacing: 9) {
            ForEach(Array(items.enumerated()), id: \.offset) { _, item in
                Button { click(item.1) } label: {
                    V2Label(item.0, 16, item.2 ? .white : Paper.second, 900, 22, align: .center)
                        .padding(11).frame(maxWidth: .infinity, minHeight: 46)
                        .background(Paper.round(12).fill(item.2 ? Paper.gold : Paper.ground))
                        .overlay(Paper.round(12).stroke(item.2 ? Paper.gold : Paper.darkLine, lineWidth: 1.5))
                        .contentShape(Paper.round(12))
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier(item.1)
            }
        }
        .padding(.top, 12)
    }
}

/// 建議欄的「你的手錶還沒裝大D」卡（照 Android `WatchSuggestCard`）：只在手錶已配對、還沒裝時出現。
struct WatchSuggestCard: View {
    let go: (String) -> Void
    @State private var tick = 0
    @State private var watch = WatchStatus.current

    var body: some View {
        let _ = tick
        if watch.paired && !watch.installed && WatchRemind.showCard() {
            DeviceCard(frame: Paper.blueFrame) {
                HStack(spacing: 10) {
                    Bird("watch", 40)
                    VStack(alignment: .leading, spacing: 0) {
                        V2Label("你的手錶還沒裝大D", 16, Paper.navy, 700, 23.2).accessibilityIdentifier("suggestWatch")
                        V2Label("手錶已跟手機配對，但還沒安裝大D。通知不會跳在手錶上，也不會推播吵你——它只進「建議」欄一張卡，你有空再處理。",
                                14.4, Paper.muted, 400, 21)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                SuggestActions(items: [("安裝到手錶", "suggestWatch:install", true), ("稍後提醒", "suggestWatch:later", false),
                                       ("不要再提醒", "suggestWatch:never", false)]) { tag in
                    switch tag {
                    case "suggestWatch:install": go("watch")
                    case "suggestWatch:later": WatchRemind.later()
                    default: WatchRemind.never()
                    }
                    tick += 1
                }
            }
            .padding(.top, 11.65)
            .onAppear { watch = WatchStatus.current }
        }
    }
}
