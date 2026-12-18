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

/// 車機版開關（照 Android `CarSwitches`，UserDefaults「v2-car.*」）。
enum CarSwitches {
    static let keys = ["speak", "board", "map", "chat", "confirm"]
    private static var d: UserDefaults { .standard }
    static func on(_ k: String) -> Bool { d.object(forKey: "v2-car." + k) as? Bool ?? true }
    static func set(_ k: String, _ v: Bool) { d.set(v, forKey: "v2-car." + k) }
    static var enabled: Bool { d.bool(forKey: "v2-car.enabled") }
    static func enable(_ v: Bool) { d.set(v, forKey: "v2-car.enabled") }
}

/// 每 5 秒重查一次手錶狀態（照 Android `rememberWatchStatus`）。
final class WatchWatcher: ObservableObject {
    @Published var status = WatchStatus.current
    private var timer: Timer?
    init() {
        timer = Timer.scheduledTimer(withTimeInterval: 5, repeats: true) { [weak self] _ in
            let s = WatchStatus.current
            if self?.status != s { self?.status = s }
        }
    }
    deinit { timer?.invalidate() }
}

/// 我的 → 個人卡正下方「我的裝置」：左手錶版、右車機版。
struct MyDevices: View {
    let go: (String) -> Void
    @StateObject private var watch = WatchWatcher()
    var body: some View {
        let w = watch.status
        let car = CarSwitches.enabled
        V2Label("我的裝置", 14.4, Paper.second, 900)
        HStack(spacing: 10) {
            card("watch", "手錶版大D", w.installed ? "✓ 已安裝" : w.paired ? "已配對 · 尚未安裝" : "尚未安裝", ready: w.installed, tag: "device:watch")
            card("car", "車機版大D", car ? "✓ 已啟用" : "尚未啟用", ready: car, tag: "device:car")
        }
    }
    private func card(_ icon: String, _ title: String, _ status: String, ready: Bool, tag: String) -> some View {
        Button { go(icon) } label: {
            VStack(alignment: .leading, spacing: 6) {
                Bird(icon, 40)
                V2Label(title, 15.2, Paper.navy, 900)
                V2Label(status, 12.5, ready ? Paper.green : Paper.gold, 700, 18).accessibilityIdentifier(tag + ":status")
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .background(Paper.round(18).fill(Paper.card))
            .overlay(Paper.round(18).stroke(ready ? Paper.line : Paper.goldFrame, lineWidth: ready ? 1.14 : 2))
            .contentShape(Paper.round(18))
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(tag)
    }
}

/* ---------- 手錶版大D／車機版大D 手機頁的原稿元件 ---------- */

private struct PageTitle: View {
    let icon, title, tag: String
    let tagBg, tagFg: Color
    let testTag: String
    var body: some View {
        HStack(spacing: 10) {
            Bird(icon, 46)
            V2Label(title, 21.6, Paper.navy, 900, 28, serif: true).frame(maxWidth: .infinity, alignment: .leading)
            V2Label(tag, 12, tagFg, 900, 19).padding(.horizontal, 9).padding(.vertical, 2).background(Capsule().fill(tagBg))
                .accessibilityIdentifier(testTag)
        }
        .padding(.top, 6).padding(.bottom, 2)
    }
}

private struct H4: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View { V2Label(text, 16, Paper.navy, 700, 26.4).padding(.bottom, 6) }
}

private struct P: View {
    let text: String
    var top: CGFloat = 0
    var strong: [String] = []
    init(_ text: String, _ top: CGFloat = 0, strong: [String] = []) { self.text = text; self.top = top; self.strong = strong }
    var body: some View { V2Label(text, 14.4, Paper.muted, 400, 23.8, strong: strong).padding(.top, top) }
}

private struct Step { let when, title, text: String; var color: Color? = nil }

private struct Steps: View {
    let steps: [Step]
    var width: CGFloat = 86
    var body: some View {
        VStack(spacing: 0) {
            ForEach(Array(steps.enumerated()), id: \.offset) { i, s in
                HStack(alignment: .top, spacing: 11) {
                    V2Label(s.when, 13.76, s.color ?? Paper.gold, 900, 20).frame(width: width, alignment: .leading).padding(.top, 1)
                    VStack(alignment: .leading, spacing: 0) {
                        V2Label(s.title, 16, Paper.navy, 700, 23.2)
                        V2Label(s.text, 14.08, Paper.muted, 400, 21.8)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(.vertical, 10)
                if i < steps.count - 1 { Rectangle().fill(Paper.line).frame(height: 1) }
            }
        }
        .padding(.top, 10)
    }
}

private struct Feats: View {
    let feats: [(String, String)]
    var body: some View {
        let rows = stride(from: 0, to: feats.count, by: 2).map { Array(feats[$0..<min($0 + 2, feats.count)]) }
        VStack(spacing: 9) {
            ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                HStack(alignment: .top, spacing: 9) {
                    ForEach(Array(row.enumerated()), id: \.offset) { _, f in
                        VStack(alignment: .leading, spacing: 0) {
                            V2Label(f.0, 15.04, Paper.navy, 700, 24.8)
                            V2Label(f.1, 13.28, Paper.muted, 400, 19.9)
                        }
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                        .padding(.horizontal, 12).padding(.vertical, 11)
                        .background(Paper.round(14).fill(Paper.ground))
                        .overlay(Paper.round(14).stroke(Paper.line, lineWidth: 1.5))
                    }
                    if row.count == 1 { Color.clear.frame(maxWidth: .infinity) }
                }
                .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(.top, 12)
    }
}

private struct Cta: View {
    let label, tag: String
    var enabled = true
    let click: () -> Void
    var body: some View {
        Button(action: click) {
            V2Label(label, 16.32, .white, 900, 22, align: .center)
                .padding(16).frame(maxWidth: .infinity, minHeight: 56)
                .background(Paper.round(16).fill(Paper.gold.opacity(enabled ? 1 : 0.7)))
        }
        .buttonStyle(.plain).disabled(!enabled)
        .padding(.top, 14)
        .accessibilityIdentifier(tag)
    }
}

private struct StatusLine: View {
    let text: String?
    let tag: String
    var body: some View {
        if let text { V2Label(text, 14.72, Paper.green, 900, 23.6, literal: true).padding(.top, 12).accessibilityIdentifier(tag) }
    }
}

private struct DevPill: View {
    let label: String
    let on: Bool
    let click: () -> Void
    var body: some View {
        Button(action: click) {
            V2Label(label, 13.12, on ? .white : Paper.second, 700, 20)
                .padding(.horizontal, 11).padding(.vertical, 7).frame(minHeight: 40)
                .background(Capsule().fill(on ? Paper.navy : Paper.card))
                .overlay(Capsule().stroke(on ? Paper.navy : Paper.darkLine, lineWidth: 1.5))
        }
        .buttonStyle(.plain)
    }
}

/// 原稿 .watch-case 小手錶：還沒有大D／大D 來了…／早安，我是大D。
private struct MiniWatch: View {
    let state: Int
    let progress: CGFloat
    private let strap = LinearGradient(colors: [Color(argb: 0xFF2A9BC4), Color(argb: 0xFF17779E)], startPoint: .top, endPoint: .bottom)
    var body: some View {
        VStack(spacing: 0) {
            UnevenRoundedRectangle(topLeadingRadius: 16, bottomLeadingRadius: 4, bottomTrailingRadius: 4, topTrailingRadius: 16)
                .fill(strap).frame(width: 54, height: 28)
            ZStack(alignment: .topTrailing) {
                RoundedRectangle(cornerRadius: 3).fill(Color(argb: 0xFFB8860B)).frame(width: 6, height: 30).offset(x: 5, y: 52)
                RoundedRectangle(cornerRadius: 42, style: .continuous).fill(Color(argb: 0xFF141C2D))
                    .overlay(RoundedRectangle(cornerRadius: 42, style: .continuous).stroke(Color(argb: 0xFF3A4A68), lineWidth: 2))
                    .shadow(color: .black.opacity(0.35), radius: 8, y: 4)
                    .overlay(face.clipShape(RoundedRectangle(cornerRadius: 34, style: .continuous)).padding(9))
            }
            .frame(width: 132, height: 162)
            .offset(y: -4)
            UnevenRoundedRectangle(topLeadingRadius: 4, bottomLeadingRadius: 16, bottomTrailingRadius: 16, topTrailingRadius: 4)
                .fill(strap).frame(width: 54, height: 28).offset(y: -8)
        }
    }
    private var face: some View {
        VStack(spacing: 1) {
            V2Label("09:41", 13.12, Color(argb: 0xFFE8D9AE), 900, 20, spacing: 0.08, literal: true)
            Bird("mine", 38, dim: state == 0)
            V2Label(["還沒有大D", "大D 來了…", "早安，我是大D"][state], 13.76, .white, 900, 19.3, align: .center)
                .accessibilityIdentifier("watchFaceStatus")
            V2Label(["安裝後，大D 住進手錶", "正在安裝到手錶", "抬手說一聲就好"][state], 11.52, Color(argb: 0xFFC9D2E4), 400, 16.7, align: .center)
            if state == 1 {
                GeometryReader { g in
                    Capsule().fill(Color(argb: 0xFF3A4A68))
                        .overlay(alignment: .leading) { Capsule().fill(Color(argb: 0xFFB8860B)).frame(width: g.size.width * progress) }
                }
                .frame(height: 7).padding(.horizontal, 7).padding(.top, 5)
            }
            if state == 2 {
                HStack(spacing: 6) {
                    ForEach(["🎙 說話記錄", "✓ 回覆"], id: \.self) { t in
                        V2Label(t, 10.88, .white, 900, 15).padding(.horizontal, 7).padding(.vertical, 2)
                            .background(Capsule().fill(Color.white.opacity(0.14)))
                            .overlay(Capsule().stroke(Color(argb: 0x8CE8B33C), lineWidth: 1))
                    }
                }
                .padding(.top, 6)
            }
        }
        .padding(.horizontal, 8).padding(.vertical, 6)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(RadialGradient(stops: [.init(color: Color(argb: 0xFF22304A), location: 0), .init(color: Color(argb: 0xFF141C2D), location: 0.7)],
                                   center: .top, startRadius: 0, endRadius: 150))
    }
}

/// 原稿 .wface 小錶面（四張可以實際點）。
private struct MiniFace: View {
    let kicker, title, sub: String
    let buttons: [(String, String)]
    let tag: String
    let done: String?
    let press: (String) -> Void
    var body: some View {
        VStack(spacing: 5) {
            V2Label(kicker, 11.52, Color(argb: 0xFFE8D9AE), 900, 19, spacing: 0.08, align: .center)
            V2Label(title, 15.36, .white, 700, 21.5, align: .center)
            V2Label(sub, 12.48, Color(argb: 0xFFC9D2E4), 400, 18.1, align: .center)
            ChipFlow(spacing: 6) {
                ForEach(Array(buttons.enumerated()), id: \.offset) { i, b in
                    let enabled = done == nil
                    Button { press(b.1) } label: {
                        V2Label(b.0, 13.6, Color.white.opacity(enabled ? 1 : 0.55), 900, 19)
                            .padding(.horizontal, 13).padding(.vertical, 7).frame(minHeight: 38)
                            .background(Capsule().fill(i == 0 ? Paper.gold.opacity(enabled ? 1 : 0.55) : Color.white.opacity(enabled ? 0.12 : 0.07)))
                            .overlay(Capsule().stroke(i == 0 ? Paper.gold : Color(argb: 0xB3E8B33C), lineWidth: 1.5))
                    }
                    .buttonStyle(.plain).disabled(!enabled)
                }
            }
            .padding(.top, 4)
            V2Label(done ?? "", 13.12, Color(argb: 0xFF9FD8B4), 900, 19.7, align: .center, literal: true)
        }
        .padding(.horizontal, 12).padding(.vertical, 14)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(RadialGradient(stops: [.init(color: Color(argb: 0xFF22304A), location: 0), .init(color: Color(argb: 0xFF141C2D), location: 0.75)],
                                   center: .top, startRadius: 0, endRadius: 260))
        .clipShape(RoundedRectangle(cornerRadius: 26, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 26, style: .continuous).stroke(Color(argb: 0xFF3A4A68), lineWidth: 2))
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier(tag)
    }
}

/// 原稿 .first-open：大D 圖示＋一句問話＋「裝到手錶／先不用」。
private struct FirstOpenBox: View {
    let status: String?
    let yes: () -> Void
    let no: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .top, spacing: 11) {
                Bird("mine", 46)
                VStack(alignment: .leading, spacing: 2) {
                    V2Label("我看到你有手錶，要把大D 也裝到手錶嗎？", 16, Paper.navy, 700, 23.2)
                    V2Label("重要提醒輕震手腕，抬手就能說話記錄、回覆家人，不用掏手機。", 14.4, Paper.muted, 400, 23.8)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            SuggestActions(items: [("裝到手錶", "askInstall", true), ("先不用", "askLater", false)]) { $0 == "askInstall" ? yes() : no() }
            StatusLine(text: status, tag: "firstOpenStatus")
        }
        .padding(14)
        .background(Paper.round(16).fill(Paper.ground))
        .overlay(Paper.round(16).stroke(Paper.goldFrame, lineWidth: 1.5))
        .padding(.top, 12)
    }
}

/// 第一次開啟（有配對的手錶、還沒裝大D）大D 先問一次（照 Android `WatchInstallAsk`）。
struct WatchInstallAsk: ViewModifier {
    let go: (String) -> Void
    @State private var show = false
    func body(content: Content) -> some View {
        content
            .onAppear {
                let w = WatchStatus.current
                show = !UserDefaults.standard.bool(forKey: "v2-watch.asked") && w.paired && !w.installed
                #if DEBUG
                if UserDefaults.standard.bool(forKey: "v2watchAskTest") { show = true }   // 測試截圖：不管手錶狀態直接問
                #endif
            }
            .sheet(isPresented: $show, onDismiss: done) {
                FirstOpenBox(status: nil, yes: { done(); show = false; go("watch") }, no: { done(); show = false })
                    .padding(16).frame(maxHeight: .infinity, alignment: .top).padding(.top, 8)
                    .background(Paper.ground.ignoresSafeArea())
                    .presentationDetents([.height(250)]).presentationDragIndicator(.visible)
                    .accessibilityIdentifier("firstOpen")
            }
    }
    private func done() { UserDefaults.standard.set(true, forKey: "v2-watch.asked") }
}

/// 打開 iPhone 的 Watch App（使用者在「可用 App」按安裝；App 不能自己把程式送進手錶）。
private func openWatchApp() -> Bool {
    guard let url = URL(string: "itms-watchs://"), UIApplication.shared.canOpenURL(url) else { return false }
    UIApplication.shared.open(url)
    return true
}

/// 手錶版大D 頁（照 Android `V2WatchPage`，原稿 data-screen="watch"）。
struct V2WatchPage: View {
    @StateObject private var watch = WatchWatcher()
    @State private var platform = "apple"
    @State private var installing = false
    @State private var progress: CGFloat = 0
    @State private var status: String?
    @State private var firstStatus: String?
    @State private var faces: [String: String] = [:]
    @State private var voice: String?
    private let tick = Timer.publish(every: 0.11, on: .main, in: .common).autoconnect()

    var body: some View {
        let w = watch.status
        let installed = w.installed
        let stateTag = installed ? "已安裝" : installing ? "安裝中" : "尚未安裝"
        VStack(alignment: .leading, spacing: 12) {
            PageTitle(icon: "watch", title: "手錶版大D", tag: stateTag, tagBg: V2Look.t.tagBlue, tagFg: Paper.blue, testTag: "watchStateTag")
            DeviceCard(frame: Paper.blueFrame) {
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 16) { MiniWatch(state: installed ? 2 : installing ? 1 : 0, progress: progress); side(w).frame(idealWidth: 148) }
                    VStack(spacing: 16) { MiniWatch(state: installed ? 2 : installing ? 1 : 0, progress: progress); side(w) }
                }
                Cta(label: installed ? "✓ 已安裝到手錶" : installing ? "已帶你去系統商店確認…" : "安裝到手錶", tag: "watchInstall",
                    enabled: !installing && !installed && w.paired) {
                    if openWatchApp() { installing = true; progress = 0; status = nil }
                    else { status = "請打開 iPhone 的 Watch App，在「可用 App」找到藍鵲大D 按安裝。".tr }
                }
                if !installed {
                    SuggestActions(items: [("稍後提醒", "watchLater", false), ("不要再提醒", "watchNever", false)]) { tag in
                        if tag == "watchLater" {
                            WatchRemind.later()
                            status = "✓ 好，7 天後在建議欄再提醒你一次（最多 2 次）；不推播、手錶也不會跳窗。想裝時到「我的 › 我的裝置 › 手錶版大D」就好。".tr
                        } else {
                            WatchRemind.never()
                            status = "✓ 知道了，不再提醒手錶安裝；入口留在「我的 › 我的裝置 › 手錶版大D」，想裝隨時自己來。".tr
                        }
                    }
                }
                StatusLine(text: status, tag: "watchStatus")
            }
            DeviceCard {
                H4("通知安裝，四步走")
                Steps(steps: [
                    Step(when: "第 1 步\n偵測", title: "手機先確認手錶在不在", text: "已配對、但手錶版未安裝，才需要通知；沒配對手錶的人，完全不會收到。"),
                    Step(when: "第 2 步\n通知", title: "只進建議欄，不推播、不在手錶跳窗", text: "建議欄出現一張「你的手錶還沒裝大D」卡片。按稍後，7 天後再提醒一次，最多 2 次；按不要再提醒就停，入口留在「我的」。"),
                    platform == "apple"
                        ? Step(when: "第 3 步\n安裝", title: "點「安裝到手錶」，大D 帶你去 Watch App", text: "iPhone 會開啟 Watch App 到「我的手錶 › 可用 App」，找到藍鵲大D 按「安裝」；若已開啟自動安裝，大D 會自己裝好、只通知你一聲。安裝一定要你親自確認，App 不能自己把程式塞進手錶。")
                        : Step(when: "第 3 步\n安裝", title: "點「安裝到手錶」，大D 帶你去 Play 商店", text: "Android 會開啟 Play 商店的藍鵲大D 頁面，在裝置選單改選你的手錶再按「安裝」，或直接在手錶的 Play 商店搜尋藍鵲大D。安裝一定要你親自確認，App 不能自己把程式塞進手錶。"),
                    Step(when: "第 4 步\n打招呼", title: "裝好，手錶輕震一下", text: "大D 在錶面跟你打招呼，手機建議欄那張卡自動消失，「我的」改顯示已安裝。之後重要提醒才震手腕，一般訊息不震。")])
            }
            DeviceCard {
                H4("手錶上能做什麼")
                Feats(feats: [("🎙 抬手說話記錄", "說一句就記飲食／待辦，同步回手機"), ("⌚ 重要提醒輕震", "回診、出門、投票截止；一般訊息不震"),
                              ("✓ 一鍵回覆", "家人邀約、投票，錶面按一下就好"), ("📞 家人來電", "看到是誰，點一下用手機接聽翻譯")])
                P("長輩的手錶裝不裝，家人可以在家庭群傳一張安裝引導卡給他，點開就是一步一步的大字說明，不用遠端操作他的手機。", 12)
            }
            DeviceCard {
                H4("原理：手錶版包在手機版裡")
                P("手錶版不是另一個 App：watchOS 版包在 iPhone 版裡、Wear OS 版包在 Android 版裡，同一個商店頁面一起上架、一起更新，使用者不用另外搜尋下載。手機點「安裝到手錶」，跳的是系統安裝畫面——iPhone 去 Watch App「可用 App」按安裝，Android 在 Play 商店改選手錶、由系統遠端推送安裝到手錶；使用者親自確認後，系統把手錶版送進手錶。大D 只負責偵測（手錶已配對？手錶版已安裝？）和引導，不能繞過系統自己安裝，也不能在手錶上跳安裝窗。",
                  strong: ["watchOS 版包在 iPhone 版裡、Wear OS 版包在 Android 版裡"])
            }
            DeviceCard {
                H4("首次開啟，大D 先問一次")
                P("第一次開啟 App、又偵測到已配對手錶還沒裝大D 時，大D 直接問，不用使用者自己找設定：")
                FirstOpenBox(status: firstStatus,
                             yes: { firstStatus = "✓ 好，跳到上方「安裝到手錶」——手機點一下，系統把手錶版送進手錶。".tr },
                             no: { firstStatus = "✓ 好，先不用。建議欄會留一張卡，7 天後再提醒一次（最多 2 次）；入口一直在「我的 › 我的裝置 › 手錶版大D」。".tr })
                P("只問這一次。按「先不用」就退回建議欄那張卡，7 天後再提醒一次、最多 2 次；沒配對手錶的人完全不會被問。之後想裝，入口一直在「我的 › 我的裝置 › 手錶版大D」。", 12)
            }
            DeviceCard {
                H4("手錶版畫面長這樣")
                P("錶面小元件只秀待處理件數，點進去是建議卡列表；通知都帶按鈕，在錶上按一下就處理完，不用掏手機。下面四張都可以實際點：")
                HStack(spacing: 10) {
                    Bird("mine", 34)
                    VStack(alignment: .leading, spacing: 0) {
                        V2Label("大D 待處理", 15.2, .white, 700, 22)
                        V2Label("錶面小元件 · 點進建議卡", 13.12, Color(argb: 0xFFC9D2E4), 400, 19)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    V2Label("\(3 - faces.count)", 13.6, .white, 900, 18, literal: true)
                        .padding(.horizontal, 8).frame(minWidth: 26, minHeight: 26).background(Capsule().fill(Paper.red))
                        .accessibilityIdentifier("complicationCount")
                }
                .padding(.leading, 10).padding(.trailing, 16).padding(.vertical, 8)
                .background(Capsule().fill(Paper.navy))
                .padding(.top, 12)
                VStack(spacing: 10) {
                    HStack(spacing: 10) {
                        MiniFace(kicker: "💡 建議卡", title: "週日晚餐還差你一個", sub: "家庭群 6 人已確認",
                                 buttons: [("我參加", "✓ 已確認參加，家庭群收到回覆"), ("請假", "✓ 已請假，家庭群收到回覆")], tag: "wface:1", done: faces["1"]) { faces["1"] = $0.tr }
                        MiniFace(kicker: "🗳 投票通知", title: "老朋友聚餐吃哪家？", sub: "週五 18:00 截止 · 還差你一票",
                                 buttons: [("老地方熱炒", "✓ 已投「老地方熱炒」，結果公布再通知"), ("阿婆麵店", "✓ 已投「阿婆麵店」，結果公布再通知")], tag: "wface:2", done: faces["2"]) { faces["2"] = $0.tr }
                    }
                    .fixedSize(horizontal: false, vertical: true)
                    HStack(spacing: 10) {
                        MiniFace(kicker: "🎙 語音記錄", title: "按住說話", sub: "飲食／待辦，說一句就記",
                                 buttons: [("🎙 按住說", "✓「午餐吃了牛肉麵」已記到飲食，同步回手機")], tag: "wface:3", done: voice) { voice = $0.tr }
                        MiniFace(kicker: "❤️ 平安回報", title: "今天平安嗎？", sub: "每天早上大D 問一次",
                                 buttons: [("我平安", "✓ 已回報平安，家庭群 09:41 收到")], tag: "wface:4", done: faces["4"]) { faces["4"] = $0.tr }
                    }
                    .fixedSize(horizontal: false, vertical: true)
                }
                .padding(.top, 12)
                P("處理完一件，小元件的待處理件數就少一件；手機建議欄同步更新，兩邊不會重複提醒同一件事。", 12)
            }
            DeviceCard {
                H4("通知分級：震不震，先分清楚")
                Steps(steps: [
                    Step(when: "緊急\n連震", title: "家人平安異常、家人來電、求助", text: "連續震動＋錶面全屏顯示，按一下接聽或回報；夜間也照震。", color: Paper.red),
                    Step(when: "重要\n輕震一次", title: "回診出門、投票截止前、集合時間改了", text: "輕震一下，通知帶按鈕（確認出席／投票），錶上處理完就結束。", color: Paper.gold),
                    Step(when: "一般\n不震", title: "建議卡、佈告新貼文、飲食週報", text: "不震手腕，只進建議欄和小元件待處理件數，有空抬手再看。", color: Paper.blue),
                    Step(when: "夜間\n22:00–08:00", title: "非緊急全部靜音", text: "延到早上合併成一則摘要；分級可在「我的 › 通知」逐級調整。", color: Paper.muted)], width: 96)
            }
        }
        .onReceive(tick) { _ in if installing && progress < 0.9 { progress = min(0.9, progress + 0.07) } }
        .onChange(of: installed) { now in
            if now && installing {
                installing = false; progress = 1
                status = "✓ 安裝完成：手錶輕震一下打招呼，建議欄的安裝卡自動消失，「我的」改顯示已安裝。".tr
            }
            if now { WatchRemind.greeted() }
        }
    }

    @ViewBuilder private func side(_ w: WatchStatus) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            V2Label(w.installed ? "裝好了，手錶輕震打招呼" : (w.paired || installing) ? "偵測到你的手錶" : "還沒偵測到手錶", 16, Paper.navy, 700, 26.4)
                .padding(.bottom, 4).accessibilityIdentifier("watchSideTitle")
            P(w.installed ? "大D 已住進手錶：重要提醒輕震手腕，抬手就能說話記錄、一鍵回覆家人。建議欄那張安裝卡自動消失，不會再提醒。"
              : (w.paired || installing) ? "手錶已跟手機配對，但還沒安裝大D。通知不會跳在手錶上，也不會推播吵你——它只進「建議」欄一張卡，你有空再處理。"
              : "已配對、但手錶版未安裝，才需要通知；沒配對手錶的人，完全不會收到。")
            ChipFlow(spacing: 8) {
                DevPill(label: "iPhone＋Apple Watch", on: platform == "apple") { platform = "apple" }
                DevPill(label: "Android＋Wear OS", on: platform == "wear") { platform = "wear" }
            }
            .padding(.top, 10)
        }
        .frame(minWidth: 148, maxWidth: .infinity, alignment: .leading)
    }
}

/// 車機版大D 頁（照 Android `V2CarPage`，原稿 data-screen="car"）。
struct V2CarPage: View {
    let go: (String) -> Void
    @State private var on = CarSwitches.enabled
    @State private var status: String?
    @State private var switches: [String: Bool] = Dictionary(uniqueKeysWithValues: CarSwitches.keys.map { ($0, CarSwitches.on($0)) })

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            PageTitle(icon: "car", title: "車機版大D", tag: on ? "已啟用" : "尚未啟用", tagBg: V2Look.t.tagGold, tagFg: V2Look.t.tagGoldText, testTag: "carStateTag")
            DeviceCard(frame: Paper.goldFrame) {
                H4("上車就出現，不用另外裝")
                P("車機版（CarPlay／Android Auto）跟手錶版一樣包在手機版裡：手機連上車機，大D 圖示就出現在車機桌面。第一次連上，手機會跳一張確認卡，你按啟用就好，之後上車自動在。")
                Steps(steps: [
                    Step(when: "第 1 步\n連上車機", title: "手機連 CarPlay／Android Auto", text: "大D 偵測到車機，建議欄出現一張「要在車上用大D 嗎」卡片，不在開車時跳窗打擾。"),
                    Step(when: "第 2 步\n手機確認", title: "停好車，在手機按啟用", text: "或直接在這裡先啟用：我的 › 我的裝置 › 車機版大D，位置就在個人卡正下方。"),
                    Step(when: "第 3 步\n開車用說的", title: "大按鈕＋語音，不看手機", text: "說話記錄、唸建議、確認出席、平安回報、翻譯通話、GPS 共享地圖、對話訊息，只做這七件事。")])
                Cta(label: on ? "✓ 車機版大D 已啟用" : "啟用車機版大D", tag: "carEnable") {
                    on.toggle(); CarSwitches.enable(on)
                    status = (on ? "✓ 啟用完成：下次連上車機，大D 圖示會出現在車機桌面；「我的 › 我的裝置」車機卡同步改已啟用。"
                              : "已回到尚未啟用；連上車機時建議欄會出現一張卡，入口一直在「我的 › 我的裝置 › 車機版大D」。").tr
                }
                StatusLine(text: status, tag: "carEnableStatus")
            }
            DeviceCard {
                H4("車上能做什麼")
                Feats(feats: [("🎙 說話記錄", "「提醒我週六帶媽媽回診」說完進記錄、同步家庭群"), ("🔊 唸建議給我聽", "等你確認的事一條一條唸，你回「好」就處理"),
                              ("❤️ 平安回報", "出發／到了按一下，家人同時知道"), ("📞 翻譯通話", "國語／台語／客語即時翻譯，專心開車"),
                              ("📍 GPS 共享地圖", "對話開共享，車機看大家位置、集合點與抵達時間"), ("🧭 導航到集合點", "一按開始，大D 只唸轉彎、不唸訊息"),
                              ("💬 對話訊息", "大字秀誰說的、重點一句，大D 唸訊息；語音回覆確認才送出，或快速回覆「好／快到了／開車中晚點回」"),
                              ("📞 通話／視訊接聽", "說「接聽」或按大按鈕；行駛中視訊只通話不顯示畫面，停車才開鏡頭")])
                P("與手機對話連動：你在對話（家庭群、登山群或一對一）開啟位置共享、選好對象與時限，上車後車機自動切到大螢幕地圖；車機按「停止共享」，手機對話同步結束。開車時不能改共享對象、不能打字，語音回報「我快到了」會送回群組對話。",
                  11, strong: ["與手機對話連動："])
                P("對話在車機上怎麼顯示：最近訊息大字只秀重點一句，行駛中不顯示長文、不打字；停車後才展開完整對話。CarPlay／Android Auto 訊息類 App 必須用系統範本與語音（唸訊息、聽寫回覆、清單受限），所以車機對話是「最近 3 則重點＋語音」，不是完整聊天室。",
                  11, strong: ["對話在車機上怎麼顯示："])
                ChipFlow(spacing: 4) {
                    ForEach([("看車機 GPS 共享畫面 ↓", "carscreen/gps"), ("看車機對話畫面 ↓", "carscreen/chat")], id: \.1) { item in
                        Button { go(item.1) } label: {
                            V2Label(item.0, 14.08, Paper.navy, 900, 20)
                                .padding(.horizontal, 18).padding(.vertical, 10).frame(minHeight: 46)
                                .overlay(Capsule().stroke(Paper.navy, lineWidth: 2))
                        }
                        .buttonStyle(.plain).padding(.top, 12)
                        .accessibilityIdentifier(item.1)
                    }
                }
            }
            DeviceCard(top: 6, bottom: 6) {
                let rows: [(String, String, String)] = [
                    ("speak", "只唸重要的", "平安、集合、回診才開口"), ("board", "一般佈告等停車再看", "行進中不顯示長文字、不跳一般通知"),
                    ("map", "對話 GPS 共享切車機地圖", "對話開啟位置共享，上車自動顯示大螢幕地圖"),
                    ("chat", "車機對話只秀重點", "大字重點一句＋唸訊息，行駛中不顯示長文、不打字，停車才展開完整對話"),
                    ("confirm", "語音回覆先確認再送出", "說完大D 唸回給你聽，你說「送出」才送進對話")]
                ForEach(Array(rows.enumerated()), id: \.offset) { i, r in
                    let v = switches[r.0] ?? true
                    HStack(spacing: 10) {
                        VStack(alignment: .leading, spacing: 0) {
                            V2Label(r.1, 14.88, Paper.navy, 700, 24.5)
                            V2Label(r.2, 12.8, Paper.muted, 500, 18.6)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        Button { switches[r.0] = !v; CarSwitches.set(r.0, !v) } label: {
                            Capsule().fill(v ? Paper.green : Paper.darkLine).frame(width: 50, height: 30)
                                .overlay(alignment: v ? .trailing : .leading) { Circle().fill(.white).frame(width: 24, height: 24).padding(3) }
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("car:" + r.0)
                        .accessibilityLabel(r.1.tr).accessibilityValue(v ? "1" : "0")
                    }
                    .padding(.horizontal, 2).padding(.vertical, 9)
                    if i < 4 { Rectangle().fill(Paper.line).frame(height: 1) }
                }
            }
        }
    }
}
