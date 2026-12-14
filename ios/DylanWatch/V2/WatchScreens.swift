import SwiftUI
import TalkCore
import WatchKit

/*
 * 手錶版大D 八畫面（照 Android `WatchScreens.kt`＝設計包 .wui-*）。
 * 尺寸：cqw＝錶面寬的 1%，字級基準 em＝錶寬 × .056（長輩大字 .066，使用者 2026-12-14 放大兩成）。
 * Apple Watch：錶冠在畫面內先捲內容、捲到底再換下一個畫面（watchOS 直向分頁）；側鍵是系統的，不能自訂成平安回報。
 */

enum Wui {
    static let navy = Color(argb: 0xFF141C2D), navy2 = Color(argb: 0xFF22304A)
    static let gold = Color(argb: 0xFFE8B33C), cream = Color(argb: 0xFFE8D9AE)
    static let mute = Color(argb: 0xFF8FA0BC), sub = Color(argb: 0xFFC9D2E4), line = Color(argb: 0xFF3A4A68)
    static let green = Color(argb: 0xFF2E9E6B), greenText = Color(argb: 0xFF9FD8B4), red = Color(argb: 0xFFC62F3B)
    static let azure = Color(argb: 0xFF17779E), brown = Color(argb: 0xFF5C4703)
    static let glass = Color.white.opacity(0.1), glass9 = Color.white.opacity(0.09)
    static let goldLine = gold.opacity(0.75), goldLine8 = gold.opacity(0.8)
    static let order = ["face", "home", "suggest", "voice", "safety", "activity", "meet", "call"]
}

extension Color {
    init(argb: UInt32) {
        self.init(.sRGB, red: Double((argb >> 16) & 0xFF) / 255, green: Double((argb >> 8) & 0xFF) / 255,
                  blue: Double(argb & 0xFF) / 255, opacity: Double((argb >> 24) & 0xFF) / 255)
    }
}

/// 尺寸：cqw＝錶面寬的 1%，em＝字級基準。
struct WuiSize {
    let width: CGFloat
    let big: Bool
    var cqw: CGFloat { width / 100 }
    var base: CGFloat { width * (big ? 0.066 : 0.056) }
    func em(_ x: CGFloat) -> CGFloat { base * x }
}

private struct WuiKey: EnvironmentKey { static let defaultValue = WuiSize(width: 198, big: false) }
extension EnvironmentValues {
    var wui: WuiSize { get { self[WuiKey.self] } set { self[WuiKey.self] = newValue } }
}

/// 文字（原稿 body line-height 1.65）。
struct T: View {
    @Environment(\.wui) private var w
    let text: String
    var size: CGFloat
    var color: Color = .white
    var weight: Font.Weight = .regular
    var line: CGFloat = 1.65
    var spacing: CGFloat = 0
    var align: TextAlignment = .leading
    var num = false
    init(_ text: String, _ size: CGFloat, _ color: Color = .white, _ weight: Font.Weight = .regular, line: CGFloat = 1.65,
         spacing: CGFloat = 0, align: TextAlignment = .leading, num: Bool = false) {
        self.text = text; self.size = size; self.color = color; self.weight = weight; self.line = line
        self.spacing = spacing; self.align = align; self.num = num
    }
    var body: some View {
        let px = w.em(size)
        Text(text)
            .font(.system(size: px, weight: weight, design: num ? .rounded : .default))
            .monospacedDigit()
            .tracking(spacing * px)
            .lineSpacing(max(0, px * line - px * 1.2))
            .foregroundStyle(color)
            .multilineTextAlignment(align)
            .fixedSize(horizontal: false, vertical: true)
    }
}

/// 上方一列：置中，左（米金）右（灰藍）。
struct Top: View {
    @Environment(\.wui) private var w
    let left, right: String
    var body: some View {
        HStack(spacing: w.cqw * 4) { T(left, 0.8, Wui.cream, .black, spacing: 0.06); T(right, 0.8, Wui.mute, .black) }
            .frame(maxWidth: .infinity)
    }
}

struct Kicker: View {
    @Environment(\.wui) private var w
    let text: String
    var body: some View { T(text, 0.8, Wui.cream, .black, spacing: 0.1).padding(.top, w.em(0.72)) }
}

struct WTitle: View {
    @Environment(\.wui) private var w
    let text: String
    var center = false
    var body: some View {
        T(text, 1.32, .white, .black, line: 1.35, align: center ? .center : .leading)
            .frame(maxWidth: .infinity, alignment: center ? .center : .leading)
            .padding(.top, w.em(1.32 * 0.15))
    }
}

struct WSub: View {
    @Environment(\.wui) private var w
    let text: String
    var center = false
    var opt = false
    var body: some View {
        if !(opt && w.big) {   // 長輩大字：藏次要資訊（.wui-opt）
            T(text, 0.84, Wui.sub, line: 1.5, align: center ? .center : .leading)
                .frame(maxWidth: .infinity, alignment: center ? .center : .leading)
                .padding(.top, w.em(0.84 * 0.3))
        }
    }
}

enum BtnKind { case plain, primary, green, red }

/// .wui-btn：膠囊、金框；primary 金底深藍字、green 平安綠、red 結束。
struct Btn: View {
    @Environment(\.wui) private var w
    let label: String
    var kind: BtnKind = .plain
    var enabled = true
    var small: String? = nil
    var icon: String? = nil
    var badge: Int? = nil
    var start = false
    let action: () -> Void

    var body: some View {
        let (bg, line, fg): (Color, Color, Color) = switch kind {
        case .primary: (Wui.gold, Wui.gold, Wui.navy)
        case .green: (Wui.green, Wui.green, .white)
        case .red: (Wui.red, Wui.red, .white)
        case .plain: (Wui.glass, Wui.goldLine, .white)
        }
        let alpha = enabled ? 1.0 : 0.55
        Button(action: action) {
            HStack(spacing: w.em(0.96 * 0.45)) {
                if let icon { T(icon, 0.96 * 1.15) }
                VStack(alignment: start ? .leading : .center, spacing: 0) {
                    T(label, 0.96, fg.opacity(alpha), .black, line: 1.3, align: start ? .leading : .center)
                    if let small { T(small, 0.96 * 0.74, (kind == .primary ? Wui.brown : Wui.sub).opacity(alpha), .bold, line: 1.3) }
                }
                .frame(maxWidth: start ? .infinity : nil, alignment: .leading)
                if let badge, badge > 0 { Count(n: badge, size: w.cqw * 7.5, font: 0.96 * 0.92) }
            }
            .padding(.horizontal, w.em(0.96 * 0.9)).padding(.vertical, w.em(0.96 * 0.62))
            .frame(maxWidth: .infinity, minHeight: w.em(0.96 * 2.9))
            .background(Capsule().fill(bg))
            .overlay(Capsule().stroke(line, lineWidth: 1.5))
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
    }
}

struct Count: View {
    @Environment(\.wui) private var w
    let n: Int
    let size: CGFloat
    let font: CGFloat
    var body: some View {
        T("\(n)", font, .white, .black, line: 1).padding(.horizontal, w.cqw * 2)
            .frame(minWidth: size, minHeight: size).background(Capsule().fill(Wui.red))
    }
}

struct BtnRow<Content: View>: View {
    @Environment(\.wui) private var w
    @ViewBuilder var content: Content
    var body: some View { HStack(spacing: w.cqw * 2.6) { content }.padding(.top, w.cqw * 3) }
}

struct BtnCol<Content: View>: View {
    @Environment(\.wui) private var w
    @ViewBuilder var content: Content
    var body: some View { VStack(spacing: w.cqw * 2.6) { content }.padding(.top, w.cqw * 3) }
}

/// 卡片框（.wui-focus／.wui-transcript／.wui-translate）。
struct WPanel<Content: View>: View {
    @Environment(\.wui) private var w
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, w.cqw * 4).padding(.vertical, w.cqw * 3.4)
            .background(RoundedRectangle(cornerRadius: w.cqw * 5).fill(Wui.glass9))
            .overlay(RoundedRectangle(cornerRadius: w.cqw * 5).stroke(Wui.line, lineWidth: 1.5))
            .padding(.top, w.cqw * 3.4)
    }
}

private let weekNames = ["週日", "週一", "週二", "週三", "週四", "週五", "週六"]
private func weekOf(_ d: Date) -> String { weekNames[Calendar.current.component(.weekday, from: d) - 1].tr }
private func dateOf(day: Int64) -> Date { Date(timeIntervalSince1970: Double(day) * 86400 + 12 * 3600) }
private func dayShort(_ day: Int64) -> String {
    let d = dateOf(day: day), c = Calendar.current
    return "\(c.component(.month, from: d))/\(c.component(.day, from: d)) \(weekOf(d))"
}
private func clock(_ d: Date = Date()) -> String {
    let f = DateFormatter(); f.dateFormat = "HH:mm"; return f.string(from: d)
}

/// 畫面狀態：目前哪一畫面、短暫的狀態字（原稿 .wui-status，錶上不畫，留給測試與無障礙）。
@MainActor
final class WuiState: ObservableObject {
    @Published var screen: String
    @Published var status: String?
    init(_ start: String = "face") { screen = start }
    func say(_ msg: String) {
        status = msg
        DispatchQueue.main.asyncAfter(deadline: .now() + 3.2) { [weak self] in if self?.status == msg { self?.status = nil } }
    }
    func go(_ id: String) { screen = id }
}

/// 建議卡：要你按的（投票、確認出席）與重要提醒；平安另有畫面。
func wuiCards(_ d: WatchDigest?, dismissed: Set<String>) -> [WatchItem] {
    (d?.items ?? []).filter { $0.kind != .safety && !$0.done && !dismissed.contains($0.id) }
}
func wuiPending(_ d: WatchDigest?, sent: Set<String>, dismissed: Set<String>) -> Int {
    wuiCards(d, dismissed: dismissed).filter { !sent.contains($0.id) }.count
}

/// 八畫面：錶冠／上下滑換畫面（watchOS 直向分頁：畫面內容超出時錶冠先捲內容）。
struct WatchScreens: View {
    @ObservedObject var v2 = WatchV2.shared
    @StateObject var state = WuiState(UserDefaults.standard.string(forKey: "wuiScreen") ?? "face")
    private let width = WKInterfaceDevice.current().screenBounds.width

    var body: some View {
        let d = v2.digest
        let order = Wui.order.filter { ($0 != "meet" || d?.next != nil) && ($0 != "call" || !(d?.family.isEmpty ?? true)) }
        let size = WuiSize(width: width, big: d?.big ?? false)
        TabView(selection: $state.screen) {
            ForEach(order, id: \.self) { id in
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) { screen(id, d) }
                        .padding(.horizontal, size.cqw * 6)
                        .padding(.bottom, size.cqw * 10)
                }
                .tag(id)
                .accessibilityIdentifier("scr:" + id)
            }
        }
        .tabViewStyle(.verticalPage)
        .environment(\.wui, size)
        .background(RadialGradient(stops: [.init(color: Wui.navy2, location: 0), .init(color: Wui.navy, location: 0.72)],
                                   center: .top, startRadius: 0, endRadius: width * 1.1).ignoresSafeArea())
        .onAppear { WatchV2.shared.ask() }
        .onOpenURL { url in if url.host == "suggest" { state.go("suggest") } }
    }

    @ViewBuilder private func screen(_ id: String, _ d: WatchDigest?) -> some View {
        switch id {
        case "face": FaceScreen(d: d, sent: v2.sent, dismissed: v2.dismissed) { state.go("suggest") }
        case "home": HomeScreen(d: d, sent: v2.sent, dismissed: v2.dismissed, go: state.go)
        case "suggest": SuggestScreen(d: d, sent: v2.sent, dismissed: v2.dismissed, act: act) { id in v2.dismiss(id); state.say("✓ 知道了".tr) }
        case "voice": VoiceScreen(state: state)
        case "safety": SafetyScreen(d: d, sent: v2.sent, act: act)
        case "activity": ActivityScreen(state: state)
        case "meet": MeetScreen(d: d, state: state)
        default: CallScreen(d: d, state: state)
        }
    }

    private func act(_ item: WatchItem?, _ action: WatchAction, _ done: String) {
        state.say(done)
        WatchV2.shared.act(item?.id ?? "\(action)", action)
    }
}

/* 1 · 錶面小元件 */
private struct FaceScreen: View {
    @Environment(\.wui) private var w
    let d: WatchDigest?
    let sent: Set<String>
    let dismissed: Set<String>
    let open: () -> Void
    var body: some View {
        let now = Date(), c = Calendar.current
        Top(left: weekOf(now), right: "藍鵲大D".tr)
        T(clock(now), 3.5, .white, .heavy, line: 1, num: true).frame(maxWidth: .infinity).padding(.top, w.em(3.5 * 0.12))
        T("{0} 月 {1} 日".trf(c.component(.month, from: now), c.component(.day, from: now)), 0.9, Wui.sub, .bold).frame(maxWidth: .infinity)
        Button(action: open) {
            HStack(spacing: w.cqw * 3) {
                Image("V2/v2_mine").resizable().scaledToFit().frame(width: w.cqw * 11, height: w.cqw * 11)
                VStack(alignment: .leading, spacing: 0) {
                    T("大D 待處理".tr, 0.78 * 0.98, .white, .black, line: 1.3)
                    T("點進建議卡，一張一張來".tr, 0.78 * 0.78, Wui.sub)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Count(n: wuiPending(d, sent: sent, dismissed: dismissed), size: w.cqw * 8.5, font: 1)
            }
            .padding(.horizontal, w.cqw * 4).padding(.vertical, w.cqw * 2.6)
            .background(Capsule().fill(Wui.gold.opacity(0.14)))
            .overlay(Capsule().stroke(Wui.goldLine8, lineWidth: 1.5))
        }
        .buttonStyle(.plain).padding(.top, w.cqw * 4)
        .accessibilityIdentifier("comp")
        if let x = d?.next {
            VStack(alignment: .leading, spacing: 0) {
                T("下一件事".tr, 0.86, Wui.sub, line: 1.5)
                T(dayShort(x.day) + " " + (x.place.isEmpty ? x.title : "{0}集合".trf(x.place)), 0.86, .white, .bold, line: 1.5)
                if !w.big {
                    T([x.groupName.isEmpty ? nil : "{0} {1} 人".trf(x.groupName, x.members), "集合前 30 分輕震".tr].compactMap { $0 }.joined(separator: " · "),
                      0.86, Wui.sub, line: 1.5)
                }
            }
            .padding(.top, w.cqw * 3.4)
            .accessibilityElement(children: .combine).accessibilityIdentifier("faceNext")
        }
    }
}

/* 2 · 大D 首頁 */
private struct HomeScreen: View {
    @Environment(\.wui) private var w
    let d: WatchDigest?
    let sent: Set<String>
    let dismissed: Set<String>
    let go: (String) -> Void
    var body: some View {
        let hour = Calendar.current.component(.hour, from: Date())
        Top(left: clock(), right: "大D 首頁".tr)
        Kicker(text: (hour < 11 ? "早安，{0}" : hour < 18 ? "午安，{0}" : "晚安，{0}").trf(d?.name ?? "Dylan"))
        if let f = d?.focus {
            WPanel {
                T("☀ " + "今天焦點：{0}".trf(f.title), 1.02, .white, .bold, line: 1.4)
                T([f.place, f.groupName].filter { !$0.isEmpty }.joined(separator: " · "), 0.8, Wui.sub, line: 1.5)
            }
            .accessibilityIdentifier("focus")
        }
        BtnCol {
            Btn(label: "說話記錄".tr, kind: .primary, small: "飲食／待辦，說一句就記".tr, icon: "🎙", start: true) { go("voice") }
                .accessibilityIdentifier("home:voice")
            Btn(label: "平安回報".tr, small: "出發／到了／我平安".tr, icon: "❤️", start: true) { go("safety") }
                .accessibilityIdentifier("home:safety")
            Btn(label: "待處理".tr, small: "建議卡，錶上按完".tr, icon: "💡", badge: wuiPending(d, sent: sent, dismissed: dismissed), start: true) { go("suggest") }
                .accessibilityIdentifier("home:suggest")
        }
    }
}

/* 3 · 建議卡：一張一張，最多兩顆按鈕 */
private struct SuggestScreen: View {
    @Environment(\.wui) private var w
    let d: WatchDigest?
    let sent: Set<String>
    let dismissed: Set<String>
    let act: (WatchItem?, WatchAction, String) -> Void
    let dismiss: (String) -> Void
    var body: some View {
        let all = wuiCards(d, dismissed: [])
        let left = all.filter { !sent.contains($0.id) && !dismissed.contains($0.id) }
        let pos = all.count - left.count + 1
        if let c = left.first {
            Top(left: clock(), right: "建議卡 {0}／{1}".trf(pos, all.count))
            let sub = [c.groupName.isEmpty ? nil : (c.kind == .info ? c.groupName : "{0} {1} 人已確認".trf(c.groupName, c.yes)),
                       c.place.isEmpty ? nil : c.place].compactMap { $0 }.joined(separator: " · ")
            switch c.kind {
            case .vote, .attend:
                Kicker(text: "💡 要你確認".tr)
                WTitle(text: c.kind == .vote ? "{0}{1}還差你一個".trf(c.day.map { weekOf(dateOf(day: $0.int64Value)) } ?? "", c.title)
                                             : "{0}已成團，確認出席".trf(c.title))
                WSub(text: sub)
                BtnRow {
                    Btn(label: "我參加".tr, kind: .primary) {
                        let e = c.event?.int32Value ?? 0
                        act(c, c.kind == .vote ? WatchAction.Vote(event: e, vote: .yes) : WatchAction.Attend(event: e, yes: true),
                            "✓ 已確認參加{0}，{1}收到回覆，手機建議欄同步消失。".trf(c.title, c.groupName))
                    }
                    .accessibilityIdentifier("sug:yes")
                    Btn(label: "請假".tr) {
                        let e = c.event?.int32Value ?? 0
                        act(c, c.kind == .vote ? WatchAction.Vote(event: e, vote: .no) : WatchAction.Attend(event: e, yes: false),
                            "✓ 已請假，{0}收到回覆。".trf(c.groupName))
                    }
                    .accessibilityIdentifier("sug:no")
                }
            default:
                Kicker(text: "🔔 重要提醒".tr)
                WTitle(text: c.title)
                WSub(text: c.text)
                BtnRow { Btn(label: "知道了".tr, kind: .primary) { dismiss(c.id) }.accessibilityIdentifier("sug:ok") }
            }
            Dots(n: all.count, on: pos - 1)
        } else {
            Top(left: clock(), right: "建議卡 · 全部處理完".tr)
            Kicker(text: "✓ 全部處理完".tr)
            WTitle(text: "沒有等你的事了".tr)
            WSub(text: "小元件件數歸零，手機建議欄同步清空".tr)
            Dots(n: all.count, on: -1)
        }
    }
}

/// .wui-dots：建議卡第幾張（處理完全灰）。
private struct Dots: View {
    @Environment(\.wui) private var w
    let n: Int
    let on: Int
    var body: some View {
        HStack(spacing: w.cqw * 1.6) {
            ForEach(0..<n, id: \.self) { i in Circle().fill(i == on ? Wui.gold : Wui.line).frame(width: w.cqw * 2, height: w.cqw * 2) }
        }
        .frame(maxWidth: .infinity).padding(.top, w.cqw * 3.4)
    }
}

/* 4 · 語音記錄：說一句 → 逐字稿確認 → 存（Apple Watch 用系統聽寫，沒有「按住說」） */
private struct VoiceScreen: View {
    @Environment(\.wui) private var w
    @ObservedObject var state: WuiState
    @State private var text = ""
    @State private var confirm = false
    var body: some View {
        Top(left: clock(), right: "🎙 " + "語音記錄".tr)
        WTitle(text: confirm ? "這樣記對嗎？".tr : "說一句話".tr, center: true)
        WSub(text: "國語／台語／客語都聽得懂".tr, center: true, opt: true)
        if confirm {
            let kind = V2Watch.shared.noteKind(text: text)
            let minute = Calendar.current.component(.hour, from: Date()) * 60 + Calendar.current.component(.minute, from: Date())
            let where_ = kind == V2Watch.shared.NOTE_FOOD ? "記到飲食 · 今天{0}".trf(V2Watch.shared.meal(minuteOfDay: Int32(minute)).tr)
                : kind == V2Watch.shared.NOTE_TODO ? "記到待辦".tr : "記到記錄".tr
            WPanel {
                T("「\(text)」", 1, .white, .bold, line: 1.55)
                T("→ " + where_, 1, Wui.cream, .bold, line: 1.55)
            }
            .accessibilityIdentifier("transcript")
            BtnRow {
                Btn(label: "✓ " + "就這樣記".tr, kind: .primary) {
                    let saved = text
                    text = ""; confirm = false
                    state.say("✓「{0}」已{1}，同步回手機。".trf(saved, where_))
                    let now = Int64(Date().timeIntervalSince1970 * 1000)
                    WatchV2.shared.act("note:\(now)", WatchAction.Note(text: saved, kind: kind, at: now))
                }
                .accessibilityIdentifier("voiceSave")
                Btn(label: "重說".tr) { text = ""; confirm = false }.accessibilityIdentifier("voiceRedo")
            }
        } else {
            // 系統的輸入（聽寫、塗寫、鍵盤）：說完按完成就到確認
            TextField("🎙 " + "按一下說".tr, text: $text)
                .onSubmit { if !text.trimmingCharacters(in: .whitespaces).isEmpty { confirm = true } }
                .padding(.top, w.cqw * 3)
                .accessibilityIdentifier("voiceHold")
            WSub(text: "例：「午餐吃牛肉麵」「提醒我帶藥袋」".tr, center: true)
        }
    }
}

/* 5 · 平安回報：全屏一顆大按鈕 */
private struct SafetyScreen: View {
    @Environment(\.wui) private var w
    let d: WatchDigest?
    let sent: Set<String>
    let act: (WatchItem?, WatchAction, String) -> Void
    var body: some View {
        let item = d?.items.first { $0.kind == .safety }
        let done = item.map { $0.done || sent.contains($0.id) } ?? false
        let at = item.flatMap { $0.done ? $0.at : nil }.map { Date(timeIntervalSince1970: Double($0.int64Value) / 1000) } ?? Date()
        Top(left: clock(), right: "❤️ " + "平安回報".tr)
        WTitle(text: "今天平安嗎？".tr)
        WSub(text: "按一下，家人就知道，不用打字".tr, opt: true)
        Button {
            if let item, !done { act(item, WatchAction.Safe(group: item.group, status: nil), "❤️ 已回報平安，{0}收到；今天不會再問第二次。".trf(item.groupName)) }
        } label: {
            VStack(spacing: 0) {
                T(done ? "✓ " + "已回報平安".tr : "我平安".tr, 1.7, done ? Wui.greenText : .white, .black, line: 1.25, align: .center)
                T(done ? "{0} {1} 收到".trf(item?.groupName ?? "", clock(at)) : item == nil ? "還沒有家庭平安群組".tr : "按一下回報給{0}".trf(item!.groupName),
                  1.7 * 0.48, (done ? Wui.greenText : .white).opacity(0.92), .bold, line: 1.25, align: .center)
            }
            .frame(maxWidth: .infinity, minHeight: w.cqw * 34)
            .padding(w.cqw * 4)
            .background(RoundedRectangle(cornerRadius: w.cqw * 7).fill(done ? Wui.navy2 : Wui.green))
            .overlay(RoundedRectangle(cornerRadius: w.cqw * 7).stroke(done ? Wui.green : .clear, lineWidth: 2))
        }
        .buttonStyle(.plain).disabled(item == nil || done)
        .padding(.top, w.cqw * 4)
        .accessibilityIdentifier("safetyBtn")
        BtnRow {
            Btn(label: "出發了".tr, enabled: item != nil) {
                if let item { act(nil, WatchAction.Safe(group: item.group, status: V2Watch.shared.DEPART), "🚶 已回報「出發了」，{0}收到，不用在對話裡打字。".trf(item.groupName)) }
            }
            .accessibilityIdentifier("safety:depart")
            Btn(label: "我到了".tr, enabled: item != nil) {
                if let item { act(nil, WatchAction.Safe(group: item.group, status: V2Watch.shared.ARRIVE), "🏠 已回報「我到了」，{0}收到，不用在對話裡打字。".trf(item.groupName)) }
            }
            .accessibilityIdentifier("safety:arrive")
        }
    }
}

/* 6 · 活動深度：高爾夫記桿／登山／騎乘數據磚（talkcore 的活動樣本，跟手機同一份） */
private struct ActivityScreen: View {
    @Environment(\.wui) private var w
    @ObservedObject var state: WuiState
    @State private var kind = "golf"
    @State private var golf = GolfSimulation(scores: [5, 5, 3, 5, 4, 4, 6].map { KotlinInt(int: $0) }, strokes: 4, putts: 2, fairway: false, gir: false, puttsTotal: 13, hits: 3, greens: 2, selected: 1)   // 照 talkcore 預設（Swift 看不到 Kotlin 預設值）
    @State private var seconds: Int32 = 0
    private let tick = Timer.publish(every: 1, on: .main, in: .common).autoconnect()

    var body: some View {
        Top(left: clock(), right: "活動進行中".tr)
        HStack(spacing: w.cqw * 1.8) {
            ForEach([("golf", "⛳ " + "高爾夫".tr), ("hike", "⛰ " + "登山".tr), ("ride", "🚴 " + "騎乘".tr)], id: \.0) { k, label in
                let on = k == kind
                Button { kind = k } label: {
                    T(label, 0.86, on ? Wui.navy : Wui.sub, .black, line: 1.2, align: .center)
                        .padding(.vertical, w.em(0.86 * 0.45)).padding(.horizontal, w.em(0.86 * 0.2))
                        .frame(maxWidth: .infinity, minHeight: w.em(0.86 * 2.5))
                        .background(Capsule().fill(on ? Wui.gold : Color.white.opacity(0.07)))
                        .overlay(Capsule().stroke(on ? Wui.gold : Wui.line, lineWidth: 1.5))
                }
                .buttonStyle(.plain).accessibilityIdentifier("act:" + k)
            }
        }
        .padding(.top, w.cqw * 3)
        .onReceive(tick) { _ in seconds += 1 }
        switch kind {
        case "golf": golfView
        case "hike": hikeView
        default: rideView
        }
    }

    @ViewBuilder private var golfView: some View {
        T("第 {0} 洞 · Par {1}".trf(golf.hole, golf.par), 1.32, .white, .black, line: 1.35).padding(.top, w.em(0.5))
        HStack(spacing: w.cqw * 4) {
            StepBtn(label: "−") { golf = golf.change(stroke: true, delta: -1) }
            VStack(spacing: 0) {
                T("\(golf.strokes)", 2.6, .white, .heavy, line: 1, num: true)
                T("本洞桿數".tr, 0.76, Wui.mute, .bold)
            }
            StepBtn(label: "＋") { golf = golf.change(stroke: true, delta: 1) }
        }
        .frame(maxWidth: .infinity).padding(.top, w.cqw * 3.4)
        let ranked = (4...7).sorted { a, b in
            let pa = golf.players[a].toPar, pb = golf.players[b].toPar
            return pa == pb ? a < b : pa < pb
        }
        let b = (ranked.firstIndex(of: 5) ?? 0) + 1
        Tiles(tiles: [Tile(value: "\(golf.distance)", unit: " " + "碼".tr, label: "距果嶺（GPS）".tr, gold: true),
                      Tile(value: GolfSimulation.companion.format(n: golf.relative), unit: "", label: "總成績 · B 組第 {0}".trf(b))])
        BtnRow {
            Btn(label: "下一洞 ›".tr, kind: .primary) {
                state.say("⛳ 第 {0} 洞 {1} 桿已同步 B 組記分卡，團體賽與淨桿排行即時更新。".trf(golf.hole, golf.strokes))
                golf = golf.record()
            }
        }
    }

    @ViewBuilder private var hikeView: some View {
        let h = HikeSimulation(seconds: seconds)
        let gap = Int(h.gap(h: h.me).rounded())
        let first = (HikeSimulation.companion.profile.first as? KotlinInt)?.intValue ?? 0
        Tiles(tiles: [Tile(value: "\(h.me.altitude)", unit: " m", label: "海拔 · 攻頂 {0}%".trf(h.percent), gold: true),
                      Tile(value: String(format: "%.1f", h.me.distance), unit: " km", label: "距離 · 爬升 {0} m".trf(Int(h.me.altitude) - first)),
                      Tile(value: "\(h.me.heart)", unit: "", label: "心率 bpm".tr),
                      Tile(value: "-\(gap)", unit: " m", label: gap > 300 ? "落隊距離 · 落後".tr : "落隊距離 · 安全".tr)])
        BtnRow {
            Btn(label: "回報位置".tr) { state.say("⛰ 已回報位置給登山群：海拔 {0} m".trf(h.me.altitude)) }
            Btn(label: "暫停".tr) { state.say("⏸ 登山記錄暫停，休息完再按繼續".tr) }
        }
    }

    @ViewBuilder private var rideView: some View {
        let r = RideSimulation(seconds: seconds)
        let riders = r.riders
        let rank = (riders.sorted { $0.distance > $1.distance }.firstIndex { $0 === r.me } ?? 0) + 1
        Tiles(tiles: [Tile(value: String(format: "%.1f", r.me.speed), unit: "", label: "速度 km/h".tr, gold: true),
                      Tile(value: String(format: "%.1f", r.me.distance), unit: " km", label: "里程 · {0}".trf(r.time)),
                      Tile(value: "\(r.me.hr)", unit: "", label: "心率 bpm".tr),
                      Tile(value: "\(rank)", unit: " /\(riders.count)", label: "全組位置 · 落隊 {0} m".trf(Int(((r.lead - r.me.distance) * 1000).rounded())))])
        BtnRow {
            Btn(label: "補給點等我".tr) { state.say("🚴 已在群組標記「補給點等我」，全組手錶輕震".tr) }
            Btn(label: "暫停".tr) { state.say("⏸ 騎乘記錄暫停，數據先存手錶、同步回手機".tr) }
        }
    }
}

private struct StepBtn: View {
    @Environment(\.wui) private var w
    let label: String
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            T(label, 1.5, .white, .black, line: 1)
                .frame(width: w.cqw * 13, height: w.cqw * 13)
                .background(Circle().fill(Wui.glass)).overlay(Circle().stroke(Wui.goldLine8, lineWidth: 1.5))
        }
        .buttonStyle(.plain)
    }
}

private struct Tile { let value, unit, label: String; var gold = false }

private struct Tiles: View {
    @Environment(\.wui) private var w
    let tiles: [Tile]
    var body: some View {
        let rows = stride(from: 0, to: tiles.count, by: 2).map { Array(tiles[$0..<min($0 + 2, tiles.count)]) }
        VStack(spacing: w.cqw * 2.6) {
            ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                HStack(spacing: w.cqw * 2.6) {
                    ForEach(Array(row.enumerated()), id: \.offset) { _, t in
                        VStack(alignment: .leading, spacing: 0) {
                            HStack(alignment: .lastTextBaseline, spacing: 0) {
                                T(t.value, 1.42, .white, .heavy, line: 1.15, num: true)
                                if !t.unit.isEmpty { T(t.unit, 1.42 * 0.55, Wui.sub, .bold, line: 1.6) }
                            }
                            T(t.label, 0.74, Wui.mute, .bold).padding(.top, w.em(0.74 * 0.15))
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, w.cqw * 3.4).padding(.vertical, w.cqw * 2.8)
                        .background(RoundedRectangle(cornerRadius: w.cqw * 4.5).fill(t.gold ? Wui.gold.opacity(0.13) : Wui.glass9))
                        .overlay(RoundedRectangle(cornerRadius: w.cqw * 4.5).stroke(t.gold ? Wui.goldLine8 : Wui.line, lineWidth: 1.5))
                    }
                }
            }
        }
        .padding(.top, w.cqw * 3.4)
    }
}

/* 7 · 集合提醒：倒數、距離、誰快到了、我到了（距離與到達時間用 talkcore 登山樣本） */
private struct MeetScreen: View {
    @Environment(\.wui) private var w
    let d: WatchDigest?
    @ObservedObject var state: WuiState
    @State private var seconds: Int32 = 0
    @State private var arrived = false
    private let tick = Timer.publish(every: 1, on: .main, in: .common).autoconnect()
    var body: some View {
        if let x = d?.next {
            let h = HikeSimulation(seconds: seconds)
            Top(left: clock(), right: "🏁 " + "集合提醒".tr)
            Kicker(text: "{0} 集合 · {1}".trf(dayShort(x.day), x.groupName))
            T("還 {0} 分".trf(h.minutes), 2.5, .white, .heavy, line: 1.1, num: true).onReceive(tick) { _ in seconds += 1 }
            WSub(text: x.place + "\n" + "你距集合點 {0} 公里，約 {1} 分到".trf(String(format: "%.1f", Double(h.me.left) / 1000), h.minutes))
            if !w.big {
                VStack(spacing: w.cqw * 2) {
                    ForEach(Array(x.people.prefix(3).enumerated()), id: \.offset) { i, name in
                        let p = h.team[(i * 3) % h.team.count]
                        let status = p.left <= 50 ? "已到 ✓".tr : p.distance > 1.3 ? "約 {0} 分到".trf(max(1, Int(p.left) * Int(h.pace) / 60000)) : "還沒出發".tr
                        HStack { T(name, 0.9, .white, .bold).frame(maxWidth: .infinity, alignment: .leading); T(status, 0.9, Wui.sub) }
                    }
                }
                .padding(.top, w.cqw * 3.4)
            }
            BtnRow {
                Btn(label: arrived ? "✓ " + "已到集合點".tr : "我到了".tr, kind: .primary, enabled: !arrived) {
                    arrived = true
                    state.say("🏁 已回報「我到了」，{0}全員手錶輕震一次，不用在對話裡打字。".trf(x.groupName))
                }
                .accessibilityIdentifier("meet:arrived")
                Btn(label: "🔊 " + "誰快到了".tr) { state.say("🔊 " + x.people.prefix(3).joined(separator: "、")) }
                    .accessibilityIdentifier("meet:who")
            }
        }
    }
}

/* 8 · 家人來電：看是誰、翻譯接聽、快速回覆（模擬版：台語樣本句，跟手機通話字幕同一份） */
private struct CallScreen: View {
    @Environment(\.wui) private var w
    let d: WatchDigest?
    @ObservedObject var state: WuiState
    @State private var on = false
    var body: some View {
        if let who = d?.family.first {
            Top(left: clock(), right: "📞 " + "家人來電".tr)
            if !on {
                T(String(who.prefix(1)), 1.9, .white, .black, line: 1)
                    .frame(width: w.cqw * 20, height: w.cqw * 20)
                    .background(Circle().fill(Wui.azure)).overlay(Circle().stroke(Wui.goldLine8, lineWidth: 2))
                    .frame(maxWidth: .infinity).padding(.top, w.cqw * 3.4)
                    .accessibilityIdentifier("callAvatar")
                WTitle(text: who, center: true)
                WSub(text: "家庭群 · 說台語".tr, center: true)
                BtnCol {
                    Btn(label: "📞 " + "接聽（台語⇄國語翻譯）".tr, kind: .green) {
                        on = true; state.say("📞 翻譯接聽中：你說國語、{0}聽台語".trf(who))
                    }
                    .accessibilityIdentifier("call:answer")
                    Btn(label: "稍後回覆「開會中」".tr) { state.say("✓ 已快速回覆{0}「開會中，晚點回電」".trf(who)) }
                        .accessibilityIdentifier("call:later")
                }
            } else {
                let pair = V2Watch.shared.callSample()
                WTitle(text: "通話中 · {0}".trf(who))
                WSub(text: "即時翻譯開著，你說國語、{0}聽台語".trf(who))
                WPanel {
                    T("{0}（台語）：".trf(who) + "「\(pair.first ?? "")」", 0.92, line: 1.6)
                    T("翻譯：".tr + "「\(pair.second ?? "")」", 0.92, line: 1.6)
                }
                .accessibilityIdentifier("callTranslate")
                BtnRow { Btn(label: "結束通話".tr, kind: .red) { on = false; state.say("✓ 通話結束".tr) }.accessibilityIdentifier("call:end") }
            }
        }
    }
}
