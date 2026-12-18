import SwiftUI
import TalkCore

/// 車機版大D 三個畫面（照 Android `V2CarScreens.kt`，設計包原稿 .car-mock：首頁、GPS 共享、對話），在手機上當示範看。
/// 原稿畫面寬 1120 px、橫向：iPhone App 只開直向（正式版也是），所以整個畫面轉 90° 鋪滿螢幕、用原稿的 px 數字排版再縮放。
/// 文字、狀態都來自 talkcore `V2Car`。

private enum Car {
    static let navy = Color(argb: 0xFF141C2D), navy2 = Color(argb: 0xFF22304A), dock = Color(argb: 0xFF0D1422), edge = Color(argb: 0xFF3A4A68)
    static let on = Color(argb: 0xFF2B3C5E), cream = Color(argb: 0xFFE8D9AE), soft = Color(argb: 0xFFC9D2E4), note = Color(argb: 0xFF8FA0BC)
    static let gold = Color(argb: 0xFFB8860B), goldLine = Color(argb: 0xFFE8B33C), mint = Color(argb: 0xFF9FD8B4)
    static let green = Color(argb: 0xFF2E7D5B), greenLine = Color(argb: 0xFF4E9A76), red = Color(argb: 0xFFC62F3B), redLine = Color(argb: 0xFFCE5B64)
    static let azure = Color(argb: 0xFF17779E), azure2 = Color(argb: 0xFF2A9BC4), azureLine = Color(argb: 0xFF4E94B5)
    static let width: CGFloat = 1120
}

private extension V2Car.Say {
    var text: String { args.isEmpty ? key.tr : I18n.format(I18n.tr(key), args.map { $0.tr }) }
}

private struct T: View {
    let text: String
    let size: CGFloat
    var color: Color = .white
    var weight = 400
    var line: CGFloat? = nil
    var serif = false
    var align: TextAlignment = .leading
    var lines: Int? = nil
    init(_ text: String, _ size: CGFloat, _ color: Color = .white, _ weight: Int = 400, _ line: CGFloat? = nil, serif: Bool = false, align: TextAlignment = .leading, lines: Int? = nil) {
        self.text = text; self.size = size; self.color = color; self.weight = weight; self.line = line; self.serif = serif; self.align = align; self.lines = lines
    }
    var body: some View {
        Text(text).font(serif ? .custom("Songti TC", size: size).weight(V2Label.fontWeight(weight)) : .system(size: size, weight: V2Label.fontWeight(weight)))
            .foregroundStyle(color).lineSpacing(max(0, (line ?? size * 1.5) - size * 1.2)).multilineTextAlignment(align).lineLimit(lines)
            .fixedSize(horizontal: false, vertical: true)
    }
}

/// 路由：carscreen/home、carscreen/gps、carscreen/chat。轉 90° 鋪滿直向螢幕。
struct V2CarScreen: View {
    let which: String
    let me: String
    let open: (String) -> Void
    let close: () -> Void
    @State private var height: CGFloat = 800

    var body: some View {
        GeometryReader { geo in
            let w = geo.size.height, h = geo.size.width              // 轉過來後的寬、高
            let scale = w / Car.width
            ZStack(alignment: .topLeading) {
                ScrollView {
                    screen
                        .padding(8).frame(width: Car.width)
                        .background(GeometryReader { g in Color.clear.preference(key: CarHeight.self, value: g.size.height) })
                        .scaleEffect(scale, anchor: .topLeading)
                        .frame(width: w, height: height * scale, alignment: .topLeading)
                }
                .onPreferenceChange(CarHeight.self) { height = $0 }
                .modifier(NoEdgeBlur())
                Button(action: close) {
                    T("‹ " + "返回".tr, 15, Car.cream, 900).padding(.horizontal, 12).padding(.vertical, 6).background(Capsule().fill(Car.dock.opacity(0.88)))
                }
                .buttonStyle(.plain).padding(.leading, w - 96).padding(.top, h - 48).accessibilityIdentifier("carClose")
            }
            .frame(width: w, height: h)
            .background(Color(argb: 0xFFF6EFDC))
            .rotationEffect(.degrees(90))
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .ignoresSafeArea()
    }

    @ViewBuilder private var screen: some View {
        switch which {
        case "gps": CarGps(me: me) { open("carscreen/home") }
        case "chat": CarChat { open("carscreen/home") }
        default: CarHome { open("carscreen/" + $0) }
        }
    }
}

/// 轉過的捲動區：系統的捲動邊緣模糊會照轉前的安全區算，蓋掉半個畫面，關掉。
private struct NoEdgeBlur: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) { content.scrollEdgeEffectHidden(true, for: .all) } else { content }
    }
}

private struct CarHeight: PreferenceKey {
    static var defaultValue: CGFloat = 800
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) { value = nextValue() }
}

/// .car-mock：左邊深色側欄（藍鵲、時間、畫面名）＋右邊內容。
private struct Mock<Content: View>: View {
    let label: String
    let tag: String
    let home: (() -> Void)?
    @ViewBuilder let content: Content
    var body: some View {
        let clock = { let c = Calendar.current.dateComponents([.hour, .minute], from: Date()); return String(format: "%02d:%02d", c.hour ?? 0, c.minute ?? 0) }()
        HStack(alignment: .top, spacing: 0) {
            Button { home?() } label: {
                VStack(spacing: 14) {
                    Bird("mine", 52)
                    T(clock, 16, Car.cream, 900, 24)
                    T("藍鵲大D".tr + "\n" + label.tr, 11.52, Car.note, 700, 17.3, align: .center)
                }
                .padding(.vertical, 20).padding(.horizontal, 8).frame(width: 84)
            }
            .buttonStyle(.plain).disabled(home == nil).accessibilityIdentifier("carDock")
            .frame(maxHeight: .infinity, alignment: .top).background(Car.dock)
            VStack(alignment: .leading, spacing: 0) { content }
                .padding(.leading, 24).padding(.trailing, 24).padding(.top, 22).padding(.bottom, 24)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(Car.navy).clipShape(RoundedRectangle(cornerRadius: 26)).overlay(RoundedRectangle(cornerRadius: 26).stroke(Car.dock, lineWidth: 3))
        .accessibilityIdentifier(tag)
    }
}

private struct Top: View {
    let title: String
    let tag: String
    let bg: Color
    let fg: Color
    var body: some View {
        HStack(spacing: 12) {
            T(title, 23.2, .white, 700, 30, serif: true).frame(maxWidth: .infinity, alignment: .leading)
            T(tag, 12, fg, 900, 18).padding(.horizontal, 9).padding(.vertical, 2).background(Capsule().fill(bg)).fixedSize()
        }
    }
}

private struct Alert: View {
    let bold: String
    let text: String
    var strong: String? = nil
    var body: some View {
        let whole = bold.tr + text.tr
        V2Label(whole, 16, .white, 400, 24.8, literal: true, strong: [bold.tr] + (strong.map { [$0.tr] } ?? []), strongColor: Car.cream)
            .padding(.horizontal, 16).padding(.vertical, 13).frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 16).fill(Car.goldLine.opacity(0.14)))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(Car.goldLine.opacity(0.75), lineWidth: 1.5))
            .padding(.top, 16)
    }
}

/// .car-btn：深色大按鈕，標題＋一行說明。
private struct CarBtn: View {
    let title: String
    let sub: String
    let tag: String
    var selected = false
    var border: Color = Car.edge
    var bg: Color = Car.navy2
    var titleColor: Color = .white
    let click: () -> Void
    var body: some View {
        Button(action: click) {
            VStack(alignment: .leading, spacing: 3) { T(title, 19.52, titleColor, 700, 26.4); T(sub, 14.4, Car.soft, 400, 21.6) }
                .padding(.horizontal, 16).padding(.vertical, 18)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading).frame(minHeight: 92)
                .background(RoundedRectangle(cornerRadius: 18).fill(selected ? Car.on : bg))
                .overlay(RoundedRectangle(cornerRadius: 18).stroke(selected ? Car.gold : border, lineWidth: selected ? 2 : 1.5))
        }
        .buttonStyle(.plain).accessibilityIdentifier(tag)
    }
}

private struct Status: View {
    let say: V2Car.Say
    let note: String
    let tag: String
    var body: some View {
        T(say.text, 16, Car.mint, 900, 25.6).frame(minHeight: 25.6).padding(.top, 14).padding(.horizontal, 2).accessibilityIdentifier(tag)
        T(note.tr, 14.08, Car.note, 400, 21).padding(.top, 4).padding(.horizontal, 2)
    }
}

private struct CarHome: View {
    let go: (String) -> Void
    @State private var say = V2Car.Say(key: V2Car.shared.HOME_TIP, args: [])
    @State private var picked: String?
    var body: some View {
        let home = V2Car.shared.home
        Mock(label: "車機版", tag: "carHome", home: nil) {
            Top(title: V2Car.shared.HOME_TITLE.tr, tag: "CarPlay／Android Auto", bg: Color(argb: 0xFFF1E2BC), fg: Color(argb: 0xFF7A5A06))
            Alert(bold: "只唸重要的：", text: V2Car.shared.HOME_ALERT)
            let voice = home[0]
            Button { picked = voice.id; if let s = voice.say { say = s } } label: {
                HStack(spacing: 12) {
                    Circle().fill(Color.white.opacity(0.22)).frame(width: 46, height: 46).overlay(T("🎙", 21.6, .white, 400, 26))
                    VStack(spacing: 0) { T(voice.title.tr, 20.8, .white, 900, 27); T(voice.sub.tr, 13.76, .white.opacity(0.92), 700, 19) }
                }
                .padding(14).frame(maxWidth: .infinity, minHeight: 72)
                .background(RoundedRectangle(cornerRadius: 18).fill(Car.gold))
                .overlay(picked == voice.id ? RoundedRectangle(cornerRadius: 18).stroke(Car.cream, lineWidth: 3) : nil)
            }
            .buttonStyle(.plain).padding(.top, 14).accessibilityIdentifier("car:voice")
            ForEach(0..<2, id: \.self) { r in
                HStack(spacing: 12) {
                    ForEach(Array(home[(1 + r * 2)..<(3 + r * 2)]), id: \.id) { a in
                        CarBtn(title: a.title.tr, sub: a.sub.tr, tag: "car:\(a.id)", selected: picked == a.id) { picked = a.id; if let s = a.say { say = s } }
                    }
                }
                .fixedSize(horizontal: false, vertical: true).padding(.top, 12)
            }
            ForEach(Array(home.dropFirst(5)), id: \.id) { a in
                CarBtn(title: a.title.tr, sub: a.sub.tr, tag: "car:\(a.id)") { if let to = a.to { go(to) } }.padding(.top, 12)
            }
            Status(say: say, note: V2Car.shared.HOME_NOTE, tag: "carStatus")
        }
    }
}

/// 原稿地圖 SVG（viewBox 640×360，preserveAspectRatio none）：只用到 M、C。
private func mapPath(_ d: String, _ sx: CGFloat, _ sy: CGFloat) -> Path {
    var p = Path()
    let n = d.matches(of: /[MC]|-?\d+(?:\.\d+)?/).map { String(d[$0.range]) }
    var i = 0
    func v(_ k: Int) -> CGFloat { CGFloat(Double(n[k]) ?? 0) }
    while i < n.count {
        switch n[i] {
        case "M": p.move(to: CGPoint(x: v(i + 1) * sx, y: v(i + 2) * sy)); i += 3
        case "C":
            i += 1
            while i + 5 < n.count + 0 + 1 && i + 5 <= n.count - 1 && n[i] != "M" && n[i] != "C" {
                p.addCurve(to: CGPoint(x: v(i + 4) * sx, y: v(i + 5) * sy), control1: CGPoint(x: v(i) * sx, y: v(i + 1) * sy), control2: CGPoint(x: v(i + 2) * sx, y: v(i + 3) * sy))
                i += 6
            }
        default: i += 1
        }
    }
    return p
}

private struct GpsMap: View {
    let gps: V2Car.Gps
    let members: [V2Car.Member]
    var body: some View {
        GeometryReader { geo in
            let w = geo.size.width, h = geo.size.height
            ZStack(alignment: .topLeading) {
                Canvas { ctx, size in
                    let sx = size.width / 640, sy = size.height / 360
                    ctx.fill(Path(ellipseIn: CGRect(x: (110 - 150) * sx, y: (70 - 72) * sy, width: 300 * sx, height: 144 * sy)), with: .color(Color(argb: 0xFF1E3A2E)))
                    ctx.fill(Path(ellipseIn: CGRect(x: (560 - 170) * sx, y: (310 - 80) * sy, width: 340 * sx, height: 160 * sy)), with: .color(Color(argb: 0xFF1E3A2E)))
                    ctx.stroke(mapPath("M0 250 C160 215 300 285 640 190", sx, sy), with: .color(Color(argb: 0xFF17779E).opacity(0.55)), lineWidth: 17 * sy)
                    let roads = ["M40 360 C150 250 210 190 330 165 C450 140 540 105 640 60", "M0 120 C180 135 360 120 640 150",
                                 "M180 360 C230 260 260 150 250 0", "M470 360 C460 250 480 130 540 0"]
                    for r in roads { ctx.stroke(mapPath(r, sx, sy), with: .color(Color(argb: 0xFF33465F)), style: StrokeStyle(lineWidth: 15 * sy, lineCap: .round)) }
                    for r in roads.prefix(2) { ctx.stroke(mapPath(r, sx, sy), with: .color(Color(argb: 0xFF4A6488)), style: StrokeStyle(lineWidth: 2.5 * sy, dash: [12 * sx, 10 * sx])) }
                    func dots(_ d: String, _ c: Color, _ wd: CGFloat, _ gap: CGFloat) {
                        ctx.stroke(mapPath(d, sx, sy), with: .color(c), style: StrokeStyle(lineWidth: wd * sy, lineCap: .round, dash: [2 * sx, gap * sx]))
                    }
                    if gps.sharing { dots("M150 300 C220 235 285 195 395 158", Color(argb: 0xFFE8B33C), 6, 13) }
                    dots("M105 118 C220 128 320 140 395 158", Color(argb: 0xFFF0767F), 5, 12)
                    dots("M520 285 C490 235 445 195 395 158", Color(argb: 0xFF5FC0E4), 5, 12)
                }
                T(gps.mapTag.text, 13.44, gps.sharing ? Car.mint : Color(argb: 0xFFF0B4B8), 900, 19)
                    .padding(.horizontal, 12).padding(.vertical, 6).background(Capsule().fill(Car.dock.opacity(0.88))).padding(12)
                    .accessibilityIdentifier("gpsMapTag")
                Pin(mark: "旗", name: "集合點".tr, sub: V2Car.shared.MEET_PLACE.tr, color: Car.green, square: true)
                    .position(x: CGFloat(V2Car.shared.MEET_X) * w, y: CGFloat(V2Car.shared.MEET_Y) * h - 48)
                ForEach(members, id: \.id) { m in
                    let me = m.id == "me"
                    Pin(mark: me ? "" : m.mark.tr, name: me ? "你 · {0}".trf(m.name) : m.name.tr,
                        sub: me ? gps.mePin.text : "約 {0} 分到".trf(m.eta), color: me ? Car.navy : m.id == "mom" ? Car.red : Car.azure2,
                        me: me, off: me && !gps.sharing)
                        .position(x: CGFloat(m.x) * w, y: CGFloat(m.y) * h - (me ? 52 : 48))
                }
            }
        }
        .frame(minHeight: 320)
        .background(RoundedRectangle(cornerRadius: 18).fill(Color(argb: 0xFF16233C)))
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .overlay(RoundedRectangle(cornerRadius: 18).stroke(Car.edge, lineWidth: 1.5))
    }
}

/// .gps-pin：水滴形（集合點是方形），底部對準位置點。
private struct Pin: View {
    let mark: String
    let name: String
    let sub: String
    let color: Color
    var square = false
    var me = false
    var off = false
    var body: some View {
        let size: CGFloat = me ? 50 : 42
        let fill = off ? Color(argb: 0xFF555B66) : color
        VStack(spacing: 5) {
            ZStack {
                if me && !off { Circle().stroke(Car.goldLine.opacity(0.75), lineWidth: 3).frame(width: 64, height: 64).opacity(0.5) }
                if square {
                    RoundedRectangle(cornerRadius: 14).fill(fill).overlay(RoundedRectangle(cornerRadius: 14).stroke(.white, lineWidth: 3)).frame(width: size, height: size)
                } else {
                    UnevenRoundedRectangle(topLeadingRadius: size / 2, bottomLeadingRadius: size * 0.15, bottomTrailingRadius: size / 2, topTrailingRadius: size / 2)
                        .fill(fill).overlay(UnevenRoundedRectangle(topLeadingRadius: size / 2, bottomLeadingRadius: size * 0.15, bottomTrailingRadius: size / 2, topTrailingRadius: size / 2).stroke(.white, lineWidth: 3))
                        .frame(width: size, height: size).rotationEffect(.degrees(-45))
                }
                T(mark, me ? 18.4 : 16, .white, 900, 20)
            }
            .frame(width: 64, height: size)
            VStack(spacing: 0) { T(name, 12.8, .white, 900, 17.3, lines: 1); T(sub, 11.52, Car.cream, 900, 15.5, lines: 1) }
                .padding(.horizontal, 9).padding(.vertical, 3).background(Capsule().fill(Car.dock.opacity(0.88))).fixedSize()
        }
        .opacity(off ? 0.45 : 1)
    }
}

private struct CarGps: View {
    let me: String
    let home: () -> Void
    @State private var gps: V2Car.Gps
    init(me: String, home: @escaping () -> Void) {
        self.me = me; self.home = home
        _gps = State(initialValue: V2Car.Gps(sharing: true, me: me, status: V2Car.Say(key: V2Car.shared.GPS_TIP, args: [])))
    }
    var body: some View {
        let members = V2Car.shared.members(me: me)
        Mock(label: "GPS 共享", tag: "carGps", home: home) {
            Top(title: "📍 " + "{0} · 位置共享中".trf(V2Car.shared.GPS_GROUP.tr), tag: gps.tag.text,
                bg: gps.sharing ? Color(argb: 0xFFE2F0E8) : Color(argb: 0xFFF9E4E2), fg: gps.sharing ? Car.green : Car.red)
                .accessibilityIdentifier("gpsShareTag")
            Alert(bold: "開車安全：", text: V2Car.shared.GPS_ALERT)
            HStack(alignment: .top, spacing: 14) {
                // 原稿 1.45 : 1（內容寬 1120−16−84−48＝972，中間 14）
                GpsMap(gps: gps, members: members).frame(width: 567).frame(maxHeight: .infinity)
                VStack(spacing: 10) {
                    VStack(alignment: .leading, spacing: 0) {
                        T("🏁 " + "集合點：{0}".trf(V2Car.shared.MEET_PLACE.tr), 17.28, .white, 700, 24.2)
                        T("約定 {0} 集合 · {1} 人共享中 · 怎麼設的看下方 ↓".trf(V2Car.shared.MEET_TIME, members.count), 14.08, Color(argb: 0xFFC9E8D6), 400, 21)
                    }
                    .padding(.horizontal, 15).padding(.vertical, 13).frame(maxWidth: .infinity, alignment: .leading)
                    .background(RoundedRectangle(cornerRadius: 16).fill(Car.green.opacity(0.28))).overlay(RoundedRectangle(cornerRadius: 16).stroke(Car.greenLine, lineWidth: 1.5))
                    ForEach(members, id: \.id) { m in
                        let isMe = m.id == "me"
                        HStack(spacing: 11) {
                            Circle().fill(isMe ? Car.gold : m.id == "mom" ? Car.red : Car.azure2).frame(width: 42, height: 42)
                                .overlay(Circle().stroke(.white, lineWidth: 2.5)).overlay(T(m.mark.tr, 16, .white, 900, 20))
                            VStack(alignment: .leading, spacing: 0) {
                                T(isMe ? "你 · {0}（開車）".trf(m.name) : m.name.tr, 16, .white, 700, 21.6)
                                T(isMe ? gps.meSub.text : "{0} · 距集合點 {1} 公里".trf(m.how.tr, m.km), 13.28, Car.soft, 400, 18.6)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            VStack(alignment: .trailing, spacing: 0) {
                                T(isMe ? (gps.meEta.map { "{0} 分".trf($0) } ?? "—") : "{0} 分".trf(m.eta), 17.92, Car.cream, 700, 24)
                                T(m.etaNote.tr, 12.16, Car.soft, 400, 17)
                            }
                        }
                        .padding(.horizontal, 14).padding(.vertical, 11)
                        .background(RoundedRectangle(cornerRadius: 16).fill(Car.navy2)).overlay(RoundedRectangle(cornerRadius: 16).stroke(Car.edge, lineWidth: 1.5))
                        .opacity(isMe && !gps.sharing ? 0.55 : 1).accessibilityIdentifier("gps:\(m.id)")
                    }
                }
                .frame(width: 391)
            }
            .fixedSize(horizontal: false, vertical: true).padding(.top, 14)
            HStack(spacing: 12) {
                CarBtn(title: gps.shareTitle.text, sub: gps.shareSub.text, tag: "gps:share", border: gps.sharing ? Car.redLine : Car.greenLine,
                       bg: gps.sharing ? Car.red.opacity(0.24) : Car.green.opacity(0.3), titleColor: gps.sharing ? Color(argb: 0xFFF6C6CA) : Car.mint) { gps = gps.toggle() }
                CarBtn(title: "🧭 " + "導航到集合點".tr, sub: "{0} · 大D 只唸轉彎".trf(V2Car.shared.MEET_PLACE.tr), tag: "gps:nav", border: Car.gold, bg: Car.gold.opacity(0.26)) { gps = gps.navigate() }
            }
            .fixedSize(horizontal: false, vertical: true).padding(.top, 12)
            HStack(spacing: 12) {
                CarBtn(title: "🎙 " + "語音回報位置".tr, sub: "說「我快到了」，大D 送進群組對話".tr, tag: "gps:voice") { gps = gps.voice() }
                CarBtn(title: "🔊 " + "唸誰快到了".tr, sub: "不用看地圖，大D 唸給你聽".tr, tag: "gps:who") { gps = gps.who() }
            }
            .fixedSize(horizontal: false, vertical: true).padding(.top, 12)
            Status(say: gps.status, note: V2Car.shared.GPS_NOTE, tag: "gpsStatus")
        }
    }
}

private struct Pill: View {
    let text: String
    let tag: String
    let bg: Color
    let border: Color
    var color: Color = .white
    var size: CGFloat = 16.32
    let click: () -> Void
    var body: some View {
        Button(action: click) {
            T(text, size, color, 900, size * 1.35, align: .center).padding(.horizontal, 10).padding(.vertical, 14)
                .frame(maxWidth: .infinity, minHeight: 58)
                .background(RoundedRectangle(cornerRadius: 14).fill(bg)).overlay(RoundedRectangle(cornerRadius: 14).stroke(border, lineWidth: 1.5))
        }
        .buttonStyle(.plain).accessibilityIdentifier(tag)
    }
}

private struct CarChat: View {
    let home: () -> Void
    @State private var chat = V2Car.Chat(key: "mom", parked: false, draft: nil, call: .ringing, sent: [:], status: V2Car.Say(key: V2Car.shared.CHAT_TIP, args: []))
    var body: some View {
        let c = chat.conv
        Mock(label: "對話", tag: "carChat", home: home) {
            Top(title: "💬 " + "對話 · {0}".trf(c.title.tr), tag: chat.modeTag.text, bg: Color(argb: 0xFFF1E2BC), fg: Color(argb: 0xFF7A5A06))
                .accessibilityIdentifier("carModeTag")
            Alert(bold: "開車安全：", text: V2Car.shared.CHAT_ALERT.tr + "停車後".tr + "才展開完整對話。先切切看兩種模式 ↓".tr, strong: "停車後")
            HStack(spacing: 8) {
                ForEach([(false, "🚗 " + "行駛中".tr), (true, "🅿️ " + "已停車".tr)], id: \.0) { park, label in
                    let sel = chat.parked == park
                    Pill(text: label, tag: park ? "carPark" : "carDrive", bg: sel ? Car.on : Car.navy2, border: sel ? Car.gold : Car.edge,
                         color: sel ? .white : Car.soft, size: 16.8) { chat = chat.mode(park: park) }
                }
            }
            .padding(.top, 14)
            T("最近訊息（只秀 3 則重點，點一則切換）".tr, 15.2, Car.cream, 900, 22).padding(.top, 16).padding(.bottom, 8).padding(.leading, 2)
            VStack(spacing: 8) {
                ForEach(V2Car.shared.convs, id: \.key) { v in
                    let sel = v.key == chat.key
                    Button { chat = chat.pick(k: v.key) } label: {
                        HStack(spacing: 12) {
                            Circle().fill(v.key == "mom" ? Car.red : v.key == "azhe" ? Car.azure2 : Car.green).frame(width: 44, height: 44)
                                .overlay(Circle().stroke(.white, lineWidth: 2.5)).overlay(T(v.mark.tr, 16, .white, 900, 20))
                            VStack(alignment: .leading, spacing: 0) {
                                T(v.name.tr + " · " + v.group.tr, 16.8, .white, 700, 22.7, lines: 1)
                                T(v.text.tr, 14.4, Car.soft, 400, 20.9, lines: 1)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            T(v.time, 12.8, Car.note, 700, 18)
                            if v.unread > 0 { Circle().fill(Car.red).frame(width: 22, height: 22).overlay(T("\(v.unread)", 12.8, .white, 900, 16)) }
                        }
                        .padding(.horizontal, 14).padding(.vertical, 12).frame(minHeight: 64)
                        .background(RoundedRectangle(cornerRadius: 16).fill(sel ? Car.on : Car.navy2))
                        .overlay(RoundedRectangle(cornerRadius: 16).stroke(sel ? Car.gold : Car.edge, lineWidth: sel ? 2 : 1.5))
                    }
                    .buttonStyle(.plain).accessibilityIdentifier("conv:\(v.key)")
                }
            }
            VStack(alignment: .leading, spacing: 0) {
                T(c.name.tr + " · " + c.group.tr + " · " + c.time, 14.72, Car.gold, 900, 21)
                T("「" + c.text.tr + "」", 27.2, Car.navy, 900, 39.4).padding(.top, 4)
                T(chat.bigMeta.text, 14.08, Color(argb: 0xFF525D6E), 700, 21).padding(.top, 8)
            }
            .padding(18).frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 18).fill(Color(argb: 0xFFFFF6DB))).overlay(RoundedRectangle(cornerRadius: 18).stroke(Car.gold, lineWidth: 2))
            .padding(.top, 14).accessibilityIdentifier("carBig")
            HStack(spacing: 12) {
                CarBtn(title: "🔊 " + "大D 唸訊息".tr, sub: "唸誰說的＋重點，不用看螢幕".tr, tag: "chat:read") { chat = chat.read() }
                CarBtn(title: "🎙 " + "語音回覆".tr, sub: "說完先唸回給你確認，再送出".tr, tag: "chat:voice") { chat = chat.listen() }
            }
            .fixedSize(horizontal: false, vertical: true).padding(.top, 12)
            T("快速回覆（一按送出，不用說話）".tr, 15.2, Car.cream, 900, 22).padding(.top, 16).padding(.bottom, 8).padding(.leading, 2)
            HStack(spacing: 10) {
                ForEach(Array(V2Car.shared.quick.enumerated()), id: \.offset) { i, q in
                    Button { chat = chat.quickReply(text: q) } label: {
                        T(["👍", "🚗", "🙏"][i] + " " + q.tr, 17.92, .white, 900, 24.2, align: .center).padding(.horizontal, 8).padding(.vertical, 15)
                            .frame(maxWidth: .infinity, minHeight: 66)
                            .background(RoundedRectangle(cornerRadius: 16).fill(Car.green.opacity(0.3))).overlay(RoundedRectangle(cornerRadius: 16).stroke(Car.greenLine, lineWidth: 1.5))
                    }
                    .buttonStyle(.plain).accessibilityIdentifier("quick:\(i)")
                }
            }
            if let d = chat.draftText {
                VStack(alignment: .leading, spacing: 0) {
                    T("🎙 " + "大D 聽到的回覆（還沒送出）".tr, 14.4, Car.cream, 900, 20)
                    T("「" + d.tr + "」", 22.4, .white, 900, 32.5).padding(.top, 4)
                    HStack(spacing: 9) {
                        Pill(text: "✓ " + "確認送出".tr, tag: "draft:send", bg: Car.gold, border: Car.gold) { chat = chat.confirm() }
                        Pill(text: "🎙 " + "重說一次".tr, tag: "draft:redo", bg: Car.navy2, border: Car.edge) { chat = chat.redo() }
                        Pill(text: "取消".tr, tag: "draft:cancel", bg: Car.navy2, border: Car.edge) { chat = chat.cancel() }
                    }
                    .padding(.top, 13)
                }
                .padding(16).frame(maxWidth: .infinity, alignment: .leading)
                .background(RoundedRectangle(cornerRadius: 18).fill(Car.goldLine.opacity(0.14)))
                .overlay(RoundedRectangle(cornerRadius: 18).stroke(Car.gold, style: StrokeStyle(lineWidth: 2, dash: [6, 4])))
                .padding(.top, 14).accessibilityIdentifier("carDraft")
            }
            VStack(alignment: .leading, spacing: 0) {
                T(chat.callTitle.text, 18.88, .white, 700, 25).accessibilityIdentifier("carCallTitle")
                T(chat.callSub.text, 14.72, Car.soft, 400, 22).padding(.top, 3)
                if chat.call == .ringing {
                    HStack(spacing: 9) {
                        Pill(text: "📞 " + "語音接聽".tr, tag: "call:voice", bg: Car.green, border: Car.green) { chat = chat.answer(video: false) }
                        Pill(text: "📹 " + "視訊接聽".tr, tag: "call:video", bg: Car.azure, border: Car.azure) { chat = chat.answer(video: true) }
                        Pill(text: "稍後回覆".tr, tag: "call:later", bg: Car.navy2, border: Car.edge) { chat = chat.later() }
                    }
                    .padding(.top, 13)
                } else if chat.call == .voice || chat.call == .video {
                    Pill(text: "■ " + "掛斷".tr, tag: "call:hangup", bg: Car.red, border: Car.red) { chat = chat.hangUp() }.padding(.top, 13)
                }
            }
            .padding(16).frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 18).fill(Car.azure.opacity(0.26))).overlay(RoundedRectangle(cornerRadius: 18).stroke(Car.azureLine, lineWidth: 1.5))
            .padding(.top, 14)
            if chat.parked {
                VStack(alignment: .leading, spacing: 0) {
                    T("完整對話 · {0}".trf(c.title.tr), 17.28, .white, 700, 23)
                    T("已停車才展開：長文、照片、連結都在這裡看；要打長回覆，用手機打字或繼續語音回覆。".tr, 14.08, Car.note, 400, 21).padding(.top, 4).padding(.bottom, 8)
                    ForEach(Array(chat.thread.enumerated()), id: \.offset) { _, pair in
                        let who = pair.first as? String ?? "", text = pair.second as? String ?? ""
                        let mine = who == "你"
                        VStack(alignment: mine ? .trailing : .leading, spacing: 0) {
                            if !mine { T(who.tr, 12.8, Car.cream, 900, 18) }
                            T(text.tr, 15.2, .white, mine ? 700 : 400, 22.8).padding(.horizontal, 13).padding(.vertical, 10)
                                .background(UnevenRoundedRectangle(topLeadingRadius: mine ? 16 : 4, bottomLeadingRadius: 16, bottomTrailingRadius: 16, topTrailingRadius: mine ? 4 : 16).fill(mine ? Car.gold : Car.on))
                        }
                        .frame(maxWidth: .infinity, alignment: mine ? .trailing : .leading).padding(.top, 10)
                    }
                }
                .padding(16).frame(maxWidth: .infinity, alignment: .leading)
                .background(RoundedRectangle(cornerRadius: 18).fill(Car.navy2)).overlay(RoundedRectangle(cornerRadius: 18).stroke(Car.edge, lineWidth: 1.5))
                .padding(.top, 14).accessibilityIdentifier("carThread")
            }
            Status(say: chat.status, note: V2Car.shared.CHAT_NOTE, tag: "carChatStatus")
        }
    }
}
