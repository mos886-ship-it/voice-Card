import SwiftUI

/// 中央「大D」扇形選單（照 Android `V2Fan.kt`：原稿 .fan／.fan-item 的極座標位置與環形分隔線）。
struct V2Fan: View {
    let close: () -> Void
    let open: (String) -> Void

    private let titles = ["說話記錄", "飲食／拍照美食", "錄音報告", "即時翻譯"]
    private let subs = ["說給大D聽", "拍美食", "整理成重點", "國台客互譯"]
    private let icons = ["say", "photo", "recording_report", "translate"]
    private let routes = ["say", "food", "record", "translate"]
    private let xs: [CGFloat] = [0.3125, 0.426, 0.574, 0.6875]
    private let dxs: [CGFloat] = [-0.161, -0.064, 0.064, 0.161]

    var body: some View {
        GeometryReader { geo in
            let w = min(360, geo.size.width * 0.97)
            let scale = w / 360
            ZStack(alignment: .bottom) {
                Paper.navy.opacity(0.45).ignoresSafeArea().onTapGesture(perform: close)
                    .accessibilityLabel("關閉".tr).accessibilityAddTraits(.isButton)
                ZStack(alignment: .topLeading) {
                    Canvas { ctx, size in draw(ctx, size) }
                    ForEach(0..<4, id: \.self) { i in item(i, w: w, scale: scale) }
                }
                .frame(width: w, height: 214 * scale)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
        }
    }

    private func item(_ i: Int, w: CGFloat, scale: CGFloat) -> some View {
        let x = xs[i] * w
        let y = (i == 0 || i == 3 ? 0.818 : 0.657) * 214 * scale
        let dx = dxs[i] * w
        let dy = (i == 0 || i == 3 ? -0.093 : -0.175) * w
        let border = [Paper.blueFrame, Paper.goldFrame, Paper.redFrame, Paper.greenFrame][i]
        let click = { open(routes[i]) }
        return ZStack(alignment: .topLeading) {
            Button(action: click) {
                Circle().fill(Paper.card)
                    .overlay(Circle().stroke(border, lineWidth: w * 0.0085))
                    .shadow(color: .black.opacity(0.25), radius: 4, y: 2)
                    .overlay(Bird(icons[i], w * 0.118))
                    .frame(width: w * 0.15, height: w * 0.15)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(titles[i].tr)
            .offset(x: x - 0.075 * w, y: y - 0.075 * w)
            Button(action: click) {
                VStack(spacing: 0) {
                    V2Label(titles[i], 0.043 * w, Paper.card, 700, 0.0559 * w, align: .center)
                    V2Label(subs[i], 0.033 * w, v2Tint(0xFFE8D9AE), 400, 0.0429 * w, align: .center)
                }
                .frame(width: 0.21 * w)
            }
            .buttonStyle(.plain)
            .accessibilityHidden(true)
            .offset(x: x + dx - 0.105 * w, y: y + dy - 0.05 * w)
        }
    }

    private func draw(_ ctx: GraphicsContext, _ size: CGSize) {
        let u = size.width / 360
        let gold = v2Tint(0xFFE8B33C)
        func half(_ r: CGFloat) -> Path {
            var p = Path()
            p.addArc(center: CGPoint(x: 180 * u, y: 214 * u), radius: r * u, startAngle: .degrees(180), endAngle: .degrees(360), clockwise: false)
            return p
        }
        func disc(_ r: CGFloat, _ fill: Color, _ stroke: Color, _ thickness: CGFloat) {
            var wedge = half(r)
            wedge.closeSubpath()
            ctx.fill(wedge, with: .color(fill))
            ctx.stroke(half(r), with: .color(stroke), lineWidth: thickness * u)
        }
        func line(_ a: CGPoint, _ b: CGPoint) {
            var p = Path(); p.move(to: CGPoint(x: a.x * u, y: a.y * u)); p.addLine(to: CGPoint(x: b.x * u, y: b.y * u))
            ctx.stroke(p, with: .color(gold.opacity(0.4)), lineWidth: 1.6 * u)
        }
        disc(178.5, Paper.second, Paper.gold, 3)
        line(CGPoint(x: 109, y: 130), CGPoint(x: 64, y: 76))
        line(CGPoint(x: 251, y: 130), CGPoint(x: 296, y: 76))
        line(CGPoint(x: 180, y: 104), CGPoint(x: 180, y: 34))
        disc(109, Paper.navy, gold.opacity(0.65), 2)
        var dots = Path()
        dots.addArc(center: CGPoint(x: 180 * u, y: 214 * u), radius: 78 * u, startAngle: .degrees(180), endAngle: .degrees(360), clockwise: false)
        ctx.stroke(dots, with: .color(gold), style: StrokeStyle(lineWidth: 2 * u, lineCap: .round, dash: [u, 7 * u]))
    }
}
