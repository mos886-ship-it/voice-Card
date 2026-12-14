import SwiftUI
import TalkCore

/// 佈告欄（照 Android `V2Board.kt`）：軟木板、圖釘、四則貼文。
private var wood: Color { v2Tint(0xFF7C4A21) }
private var trim: Color { v2Tint(0xFFA9713A) }
private var brown: Color { v2Tint(0xFF3E2712) }
private var note: Color { v2Tint(0xFFFFFDF4) }

/// 軟木板底（木框、軟木點、內緣陰影、兩顆金色釘）。
private struct Cork: View {
    var body: some View {
        Canvas { ctx, size in
            let u: CGFloat = 1
            func rr(_ rect: CGRect, _ r: CGFloat) -> Path { Path(roundedRect: rect, cornerRadius: r) }
            ctx.fill(rr(CGRect(origin: .zero, size: size), 20), with: .color(wood))
            ctx.fill(rr(CGRect(x: 7, y: 7, width: size.width - 14, height: size.height - 14), 13), with: .color(v2Tint(0xFFE3B878)))
            func dots(_ fx: CGFloat, _ fy: CGFloat, _ step: CGFloat, _ r: CGFloat, _ color: Color) {
                var p = Path()
                var x = fx * u
                while x < size.width - 8 {
                    var y = fy * u
                    while y < size.height - 9 { p.addEllipse(in: CGRect(x: x - r, y: y - r, width: 2 * r, height: 2 * r)); y += step }
                    x += step
                }
                ctx.fill(p, with: .color(color))
            }
            dots(18, 18, 22, 1.6, wood.opacity(0.34))
            dots(23.5, 9.5, 17, 1.4, v2Tint(0xFFFFF4D6).opacity(0.55))
            for v in 1...7 {
                let d = CGFloat(9 + v)
                ctx.stroke(rr(CGRect(x: d, y: d, width: size.width - 2 * d, height: size.height - 2 * d), 10),
                           with: .color(wood.opacity(Double(8 - v) * 0.012)), lineWidth: 1)
            }
            ctx.stroke(rr(CGRect(x: 8.5, y: 8.5, width: size.width - 17, height: size.height - 17), 11.5), with: .color(trim), lineWidth: 3)
            for x in [6.5, size.width - 6.5] {
                ctx.fill(Path(ellipseIn: CGRect(x: x - 6, y: 2, width: 12, height: 12)), with: .color(brown.opacity(0.38)))
                ctx.fill(Path(ellipseIn: CGRect(x: x - 5.5, y: 1, width: 11, height: 11)),
                         with: .radialGradient(Gradient(colors: [v2Tint(0xFFFFF3D6), Paper.gold]),
                                               center: CGPoint(x: x - 1.6, y: 4.5), startRadius: 0, endRadius: 6))
            }
        }
        .shadow(color: .black.opacity(0.25), radius: 5, y: 3)
    }
}

/// 圖釘。
private struct Pin: View {
    let color: Color
    var pinned = false
    var body: some View {
        let d: CGFloat = pinned ? 17 : 14
        Circle().fill(RadialGradient(colors: [Paper.card.opacity(0.85), color], center: UnitPoint(x: 0.35, y: 0.3),
                                     startRadius: 0, endRadius: d * 0.47))
            .frame(width: d, height: d)
            .shadow(color: .black.opacity(0.3), radius: 1.5, y: 1)
            .offset(y: -6)
    }
}

private struct Zone: View {
    let title: String
    var body: some View {
        HStack(spacing: 9) {
            dash
            V2Label(title, 14.72, brown, 900, 24.29)
            dash
        }
        .padding(.top, 18).padding(.horizontal, 2)
    }
    private var dash: some View {
        Line().stroke(wood.opacity(0.6), style: StrokeStyle(lineWidth: 2, dash: [4, 2])).frame(height: 2)
    }
    private struct Line: Shape {
        func path(in r: CGRect) -> Path { var p = Path(); p.move(to: CGPoint(x: 0, y: r.midY)); p.addLine(to: CGPoint(x: r.maxX, y: r.midY)); return p }
    }
}

private struct Tag: View {
    let label: String
    let bg: Color
    let fg: Color
    var header = false
    var limit: CGFloat = 77
    var body: some View {
        V2Label(label, header ? 12 : 13.12, fg, 900, header ? 19.8 : 18.37)
            .frame(maxWidth: header ? nil : limit - 18)
            .padding(.horizontal, 9).padding(.vertical, 2)
            .background(Capsule().fill(bg))
    }
}

/// 假照片：135° 漸層＋白字。
private struct BoardPhoto: View {
    let text: String
    let colors: [Color]
    var large = false
    var body: some View {
        let stops: [Gradient.Stop] = large
            ? [.init(color: colors[0], location: 0), .init(color: colors[1], location: 0.55), .init(color: colors[2], location: 1)]
            : colors.enumerated().map { .init(color: $1, location: CGFloat($0) / CGFloat(max(1, colors.count - 1))) }
        LinearGradient(stops: stops, startPoint: .topLeading, endPoint: .bottomTrailing)
            .frame(height: large ? 140 : 96)
            .overlay(alignment: .bottomLeading) {
                V2Label(text, large ? 16 : 13.6, Paper.card, 900, large ? 26.4 : 22.44).padding(large ? 12 : 9)
            }
            .clipShape(RoundedRectangle(cornerRadius: large ? 14 : 12, style: .continuous))
    }
}

private struct BoardPost: View {
    let i: Int
    let liked: Bool
    let toggle: () -> Void
    let open: (String) -> Void

    var body: some View {
        let edge = [Paper.goldFrame, Paper.blueFrame, Paper.greenFrame, Paper.redFrame][i]
        let color = [Paper.blue, Paper.gold, Paper.green, Paper.navy][i]
        let pin = [Paper.red, Paper.blue, Paper.green, Paper.red][i]
        let labels = ["📌 置頂公告", "🍜 美食打卡", "⛰ 活動照片", "投票結果"]
        let text = ["禮拜日晚上六點半來家裡吃飯，已經 6 個人確認了，還沒回的記得按一下喔。",
                    "湯頭熬了一下午，麵條是手工的。熱量沒公開，好吃就好。",
                    "上週六的照片整理好了，大D 已自動歸到這次活動。下週集合改 7:30，記得確認。",
                    "上一輪三家餐廳投票結束：「老地方熱炒」勝出，已加到大家的今天頁，管理者確認後才貼上來。這一輪投票進行中，結果一樣會貼在這裡。"]
        let scope = ["🔒 只有家庭群成員看得到", "🔒 只有家庭群成員看得到 · 地點有公開", "🔒 只有登山團成員看得到", "🔒 只有好友群成員看得到"]
        let n = [6, 12, 9, 7][i]
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 10) {
                Paper.round(14).fill(color).frame(width: 44, height: 44)
                    .overlay(V2Label(["媽", "D", "山", "🤖"][i], 16.8, Paper.card, 900, literal: i == 1 || i == 3))
                VStack(alignment: .leading, spacing: 0) {
                    V2Label(["媽媽", "Dylan", "阿哲", "大D 整理"][i], 16, Paper.navy, 700, 21.6)
                    V2Label(["我們這一家 · 10 分鐘前", "我們這一家 · 1 小時前", "週六登山團 · 昨天", "老朋友聚餐 · 上個月"][i], 13.12, Paper.muted, 400, 18.25)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.trailing, 10)
                Tag(label: labels[i], bg: [v2Tint(0xFFF1E2BC), v2Tint(0xFFF9E4E2), v2Tint(0xFFE2F0E8), Paper.navy][i],
                    fg: [v2Tint(0xFF7A5A06), Paper.red, Paper.green, Paper.card][i], limit: [77, 80, 86, 71][i])
            }
            if i == 1 {
                Spacer().frame(height: 9.55)
                BoardPhoto(text: "🍜 阿嬤的牛肉麵", colors: [v2Tint(0xFFE8A33D), Paper.red, v2Tint(0xFF7A3B2E)], large: true)
            }
            if i == 2 {
                Spacer().frame(height: 10)
                GeometryReader { g in
                    HStack(spacing: 8) {
                        BoardPhoto(text: "擎天崗草原", colors: [Paper.green, Paper.blue]).frame(width: (g.size.width - 8) * 1.4 / 2.4)
                        BoardPhoto(text: "全員合照", colors: [v2Tint(0xFF2A9BC4), v2Tint(0xFF7FB069)])
                    }
                }
                .frame(height: 96)
            }
            Spacer().frame(height: 10)
            V2Label(text[i], 14.4, Paper.second, 400, 23.6, spacing: 0.012)
            Spacer().frame(height: 11.6)
            ChipFlow(spacing: 8) {
                ForEach(0..<3, id: \.self) { j in
                    let on = j == 0 && liked
                    let title = j == 0 ? (liked ? "♥ \(n + 1)" : "♡ \(n)") : j == 1 ? "💬 留言 ".tr + String([3, 5, 4, 2][i]) : "進群組 ›".tr
                    Button {
                        switch j {
                        case 0: toggle()
                        case 1: open("chats")
                        default: open(i < 2 ? "group" : "groups")
                        }
                    } label: {
                        V2Label(title, 14.4, on ? Paper.red : Paper.second, 800, 20, literal: true)
                            .padding(.horizontal, 15).padding(.vertical, 8.5).frame(minHeight: 40)
                            .background(Capsule().fill(on ? v2Tint(0xFFF9E4E2) : Paper.ground))
                            .overlay(Capsule().stroke(on ? Paper.red : Paper.line, lineWidth: 1.14))
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("post-\(i)-\(j)")
                }
            }
            Spacer().frame(height: 8.6)
            V2Label(scope[i], 12.8, Paper.muted, 400, 21.12)
        }
        .padding(i == 0 ? 17.3 : 16.7)
        .background(Paper.round(18).fill(i == 0 ? v2Tint(0xFFFFF9E8) : Paper.card).shadow(color: .black.opacity(0.2), radius: 4, y: 2))
        .overlay(Paper.round(18).stroke(edge, lineWidth: i == 0 ? 2.3 : 1.9))
        .overlay(alignment: .top) { Pin(color: pin, pinned: i == 0) }
        .rotationEffect(.degrees([0, -0.35, 0.35, -0.35][i]))
        .padding(.top, i == 0 ? 13 : 16)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("post\(i)")
    }
}

/// 佈告頁（照 Android `BulletinBody`）。
struct BulletinBody: View {
    let state: V2Workspace
    let actor: Int32
    let save: ((V2Workspace) -> V2Workspace?) -> Void
    let open: (String) -> Void
    @State private var filter = 0

    var body: some View {
        let likes = (state.likes[KotlinInt(int: actor)] as? Set<KotlinInt>) ?? []
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 10) {
                    Bird("bulletin_board", 46)
                    V2Label("佈告欄", 22.08, brown, 700, 36.43, serif: true).frame(maxWidth: .infinity, alignment: .leading)
                    Tag(label: "群組成員可見", bg: v2Tint(0xFFE1F0F5), fg: Paper.blue, header: true)
                }
                Spacer().frame(height: 14)
                V2Label("大家分享都貼在這裡。不是公開牆——每個群組有自己的佈告欄，只有成員看得到；這一頁彙整你加入的群組。",
                        14.4, Paper.second, 400, 23.04, spacing: 0.016)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 14).padding(.vertical, 12)
                    .background(Paper.round(6).fill(note).shadow(color: .black.opacity(0.2), radius: 3, y: 2))
                    .overlay(Paper.round(6).stroke(Paper.line, lineWidth: 1.14))
                    .overlay(alignment: .top) { Pin(color: Paper.red) }
                    .rotationEffect(.degrees(-0.4))
                    .padding(.horizontal, 2)
                Spacer().frame(height: 14)
                ChipFlow(spacing: 8) {
                    ForEach(Array(["全部群組", "我們這一家", "登山團", "老朋友", "👥 我的群組 ›"].enumerated()), id: \.offset) { i, title in
                        let on = filter == i
                        Button { if i == 4 { open("groups") } else { filter = i } } label: {
                            V2Label(title, 14.4, on ? Paper.card : v2Tint(0xFF4A2F14), 700, 20)
                                .padding(.horizontal, 16).padding(.vertical, 9).frame(minHeight: 40)
                                .background(Capsule().fill(on ? Paper.navy : note))
                                .overlay(Capsule().stroke(on ? Paper.navy : trim, lineWidth: 1.14))
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(on ? .isSelected : [])
                    }
                }
                Zone(title: "📌 置頂公告區")
                ForEach(0..<4, id: \.self) { i in
                    if i == 1 { Zone(title: "大家的貼文") }
                    if filter == 0 || filter == max(1, i) {
                        BoardPost(i: i, liked: likes.contains(KotlinInt(int: Int32(i))),
                                  toggle: { save { $0.like(actor: actor, index: Int32(i)) } }, open: open)
                    }
                }
                Spacer().frame(height: 14)
                Button { open("food") } label: {
                    V2Label("＋ 貼上佈告欄", 16.32, Paper.card, 900)
                        .frame(maxWidth: .infinity, minHeight: 56)
                        .background(Paper.round(16).fill(Paper.gold))
                }
                .buttonStyle(.plain)
                Spacer().frame(height: 12)
                V2Label("貼之前先選群組與公開範圍；想讓群外朋友看，再送 LINE。", 14.08, v2Tint(0xFF4A2F14), 700, 23.23, align: .center)
                    .frame(maxWidth: .infinity).padding(.horizontal, 4)
            }
            .padding(.horizontal, 19).padding(.vertical, 23)
            .background(Cork())
            .padding(.horizontal, 18).padding(.top, 12).padding(.bottom, 18)
        }
        .accessibilityIdentifier("bulletinBody")
    }
}
