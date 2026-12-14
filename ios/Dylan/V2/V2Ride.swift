import SwiftUI
import TalkCore

/// 騎乘儀表（照 Android `V2Ride.kt`、`V2RideSolo.kt`、`V2RideTeam.kt`）：數字全由 talkcore `RideSimulation` 算。

var riderColors: [Color] { [Paper.blue, Paper.green, Paper.gold, Paper.red, nightTint(0xFF6B5CA5), nightTint(0xFFE07B24)] }

struct RideAvatar: View {
    let id: Int
    let size: CGFloat
    var body: some View {
        Circle().fill(riderColors[id]).frame(width: size, height: size)
            .overlay(Bird(["wheel", "bolt", "magpie", "flame", "star", "cat"][id], size * 0.74))
    }
}

private let R = RideSimulation.companion

struct RideBody: View {
    let group: Bool
    var still = false
    let open: (String) -> Void
    @State private var seconds: Int32 = 0
    @State private var paused = false
    @State private var ended = false
    @State private var arm = false
    @State private var status = "騎乘中——數字每秒更新。手錶同步顯示速度與心率，落隊超過 500 公尺大D 私下提醒壓隊。"
    private let tick = Timer.publish(every: 1, on: .main, in: .common).autoconnect()

    var body: some View {
        let d = RideSimulation(seconds: seconds)
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                NightHead(title: "🚴 騎乘儀表", live: ended ? "已結束" : paused ? "暫停" : "LIVE") { open("back") }
                RideRoute(d: d).padding(.top, 13)
                if group { RideTeam(d: d).padding(.top, 13) } else {
                    RideSolo(d: d).padding(.top, 13)
                    NightActions(labels: [paused ? "▶ 繼續" : "⏸ 暫停", "🎙 語音回報", "⏹ 結束"], subs: ["停下來休息再繼續", "說給全組聽", "產生騎後摘要"], status: status) { i in
                        guard !ended else { return }
                        if i != 2 { arm = false }
                        switch i {
                        case 0:
                            paused.toggle()
                            status = paused ? "已暫停——里程與時間先停住，GPS 還在記錄休息點；全組看得到你停下來休息，不會誤判落隊。" : "繼續騎乘——數字接著跳，休息時間不計入移動均速。"
                        case 1: status = "🎙 大D 聽到了：「我狀態很好，補給點見。」已用語音播給全組耳機，不用低頭打字。"
                        default:
                            if arm { ended = true; status = "🏁 騎乘結束！本趟 ".tr + v2F(d.me.distance, 2) + " km · " + d.time }
                            else { arm = true; status = "確定結束這趟騎乘？再按一次「結束」，大D 就產生騎後摘要。" }
                        }
                    }
                }
                VStack(alignment: .leading, spacing: 7) {
                    HStack(spacing: 6) {
                        Ink("📡 感測器", 13, v2Slate, 800, 22)
                        ForEach(0..<4, id: \.self) { Circle().fill($0 == 3 ? v2Track : v2Mint).frame(width: 9, height: 9) }
                        Ink("3/4 已連", 13)
                    }
                    HStack(spacing: 6) {
                        ForEach(["📡 感測器設定 ›", "🧭 數據來源 ›"], id: \.self) { text in
                            Button { open("me") } label: {
                                Ink(text, 13.33, v2Ice).padding(.horizontal, 12).frame(minHeight: 38)
                                    .background(Capsule().fill(nightTint(0xFF16233C))).overlay(Capsule().stroke(v2Track, lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .trailing)
                }
                .padding(.horizontal, 13).padding(.vertical, 10).frame(maxWidth: .infinity, minHeight: 88, alignment: .leading)
                .background(Paper.round(16).fill(nightTint(0xFF0D1628))).overlay(Paper.round(16).stroke(v2Track, lineWidth: 1))
                .padding(.top, 13)
            }
            .padding(.horizontal, 16).padding(.top, 16).padding(.bottom, 22)
        }
        .background(LinearGradient(colors: [nightTint(0xFF0D1628), nightTint(0xFF0A1120), nightTint(0xFF0C1526)], startPoint: .top, endPoint: .bottom))
        .accessibilityIdentifier(group ? "ridegroupBody" : "rideBody")
        .onReceive(tick) { _ in
            guard !still && !paused && !ended else { return }
            seconds += 1
            if RideSimulation(seconds: seconds).me.distance >= 42 { ended = true }
        }
    }
}

private struct RideRoute: View {
    let d: RideSimulation
    var body: some View {
        let km = d.me.distance
        let supply = km < 21
        let left = (supply ? 21.0 : 42.0) - km
        let mins = max(1, Int((left * 60 / max(1, d.me.speed)).rounded()))
        NightCard(height: 129, pad: 15, top: 13) {
            HStack(spacing: 8) { Ink("河濱騎乘團 · 河濱 42K", 15.68, v2Snow, 800, 26); Ink("穩定組 · 6 人騎乘中", 12.8, v2Slate, 700) }
            Ink((supply ? "距補給點 ".tr : "距終點 ".tr) + v2F(left) + " km · " + "約 ".tr + "\(mins)" + " 分".tr, 13.76, v2Cyan, 900, 23)
                .frame(maxWidth: .infinity, alignment: .trailing).padding(.top, 8)
            GeometryReader { geo in
                let f = km / 42
                ZStack(alignment: .leading) {
                    Capsule().fill(v2Track)
                    Capsule().fill(LinearGradient(colors: [nightTint(0xFF2A9BC4), v2Cyan], startPoint: .leading, endPoint: .trailing)).frame(width: geo.size.width * f)
                    Rectangle().fill(v2Amber).frame(width: 3, height: 20).position(x: geo.size.width / 2, y: 5)
                    Circle().fill(v2Amber).frame(width: 31, height: 31)
                        .overlay(Circle().fill(nightTint(0xFF0A1120)).padding(2)).overlay(RideAvatar(id: 2, size: 22))
                        .position(x: geo.size.width * f, y: 17.5)
                }
            }
            .frame(height: 10).padding(.horizontal, 2).padding(.top, 14)
            HStack { Ink("大稻埕 0K", 11.52, v2Steel); Spacer(); Ink("🥤 補給 21K", 11.52, v2Amber); Spacer(); Ink("淡水 42K", 11.52, v2Steel) }.padding(.top, 6)
        }
    }
}

private struct SpeedDial: View {
    let d: RideSimulation
    var body: some View {
        NightCard(height: 399, pad: 11, top: 11) {
            ZStack(alignment: .bottom) {
                Canvas { ctx, size in
                    let u = size.width / 320
                    let center = CGPoint(x: 160 * u, y: 168 * u)
                    func point(_ speed: Double, _ r: CGFloat) -> CGPoint {
                        let a = Double.pi * (1 - speed / 50)
                        return CGPoint(x: center.x + CGFloat(cos(a)) * r * u, y: center.y - CGFloat(sin(a)) * r * u)
                    }
                    let style = StrokeStyle(lineWidth: 17 * u, lineCap: .round)
                    var arc = Path(); arc.addArc(center: center, radius: 130 * u, startAngle: .degrees(180), endAngle: .degrees(360), clockwise: false)
                    ctx.stroke(arc, with: .color(v2Track), style: style)
                    var live = Path(); live.addArc(center: center, radius: 130 * u, startAngle: .degrees(180), endAngle: .degrees(180 + d.me.speed * 3.6), clockwise: false)
                    ctx.stroke(live, with: .linearGradient(Gradient(stops: [.init(color: v2Mint, location: 0), .init(color: v2Cyan, location: 0.55), .init(color: v2Amber, location: 0.82), .init(color: v2Coral, location: 1)]),
                                                         startPoint: CGPoint(x: 30 * u, y: 0), endPoint: CGPoint(x: 290 * u, y: 0)), style: style)
                    for i in stride(from: 0, through: 50, by: 5) {
                        let v = Double(i), major = i % 10 == 0
                        var tick = Path(); tick.move(to: point(v, major ? 100 : 106)); tick.addLine(to: point(v, 115))
                        ctx.stroke(tick, with: .color(i >= 40 ? nightTint(0xFFFF9B9B) : nightTint(0xFF5B7199)), style: StrokeStyle(lineWidth: (major ? 3.5 : 2) * u, lineCap: .round))
                        if major {
                            ctx.draw(Text("\(i)").font(.system(size: 15 * u, weight: .bold)).foregroundColor(v2Slate), at: point(v, 84))
                        }
                    }
                    let avg = point(24.6, 130)
                    ctx.fill(Path(ellipseIn: CGRect(x: avg.x - 7.5 * u, y: avg.y - 7.5 * u, width: 15 * u, height: 15 * u)), with: .color(v2Snow))
                    ctx.fill(Path(ellipseIn: CGRect(x: avg.x - 4.5 * u, y: avg.y - 4.5 * u, width: 9 * u, height: 9 * u)), with: .color(nightTint(0xFF0A1120)))
                    var needle = Path()
                    needle.move(to: CGPoint(x: 160 * u, y: 50 * u)); needle.addLine(to: CGPoint(x: 156.8 * u, y: 168 * u)); needle.addLine(to: CGPoint(x: 163.2 * u, y: 168 * u)); needle.closeSubpath()
                    let turn = CGAffineTransform(translationX: center.x, y: center.y).rotated(by: CGFloat((d.me.speed * 3.6 - 90) * .pi / 180)).translatedBy(x: -center.x, y: -center.y)
                    ctx.fill(needle.applying(turn), with: .color(v2Snow))
                    ctx.fill(Path(ellipseIn: CGRect(x: center.x - 13 * u, y: center.y - 13 * u, width: 26 * u, height: 26 * u)), with: .color(nightTint(0xFF0A1120)))
                    ctx.fill(Path(ellipseIn: CGRect(x: center.x - 9 * u, y: center.y - 9 * u, width: 18 * u, height: 18 * u)), with: .color(v2Amber))
                }
                VStack(spacing: 0) {
                    Ink(v2F(d.me.speed), 59.2, v2Snow, 800, 62).offset(y: 12)
                    V2Label("KM/H 目前速度", 12.8, v2Cyan, 900, 15, spacing: 0.2).offset(y: 1.5)
                }
                .padding(.bottom, 6)
            }
            .frame(height: 265)
            HStack(spacing: 8) {
                ForEach(0..<3, id: \.self) { i in
                    VStack(spacing: 0) {
                        Ink(["平均速度", "最高速度", "配速組目標"][i], 12, v2Slate)
                        HStack(alignment: .lastTextBaseline, spacing: 3) { Ink(["24.6", "38.2", "25"][i], 23, v2Snow, 800, 26); Ink("km/h", 11, v2Steel) }
                    }
                    .frame(maxWidth: .infinity, minHeight: 63)
                    .background(Paper.round(13).fill(nightTint(0xFF0D1628))).overlay(Paper.round(13).stroke(v2Track, lineWidth: 1))
                }
            }
            .padding(.top, 2)
            Ink("速度／里程來源：手機 GPS · 連上速度感測器，隧道與樹蔭下更準", 12.48, v2Steel, 700, 19.34).padding(.horizontal, 2).padding(.top, 9)
        }
    }
}

private struct MetricTile: View {
    let i: Int
    let d: RideSimulation
    var body: some View {
        let percent = Int((100 * d.me.distance / 42).rounded())
        let title = ["🛣 里程", "⏱ 騎乘時間", "⛰ 累計爬升", "❤️ 心率", "🔄 踏頻", "⚡ 功率", "📐 目前坡度", "🔥 消耗熱量"][i]
        let source = ["\(percent)%", "", "GPS＋氣壓計校正", "Z3 有氧", "藍牙踏頻感測器", "功率計實測", "高度變化÷距離", "估算"][i]
        let value = [v2F(d.me.distance, 2), d.time, "\(186 + d.seconds / 9)", "\(d.me.hr)", "\(d.cadence)", "\(d.power)", "+" + v2F(d.grade), "\(d.calories)"][i]
        let unit = ["km", "", "m", "bpm", "rpm", "W", "%", "kcal"][i]
        let sub = ["全程 42 km · 還剩 ".tr + v2F(42 - d.me.distance, 2) + " km · " + "來源：手機 GPS".tr,
                   "移動中佔 92% · 06:30 出發 · 停等 3:48", "全程爬升 380 m · 海拔 42 m · GPS 高度以手機氣壓計校正",
                   "Z1  Z2  Z3  Z4  Z5 · 最高 168 · 來源：手錶心率", "綠色是建議區 80–90 · 平均 82",
                   "3 秒平均 · NP 181 W · FTP 220 · 功率計實測", "緩上坡 · 前方 600 m 後轉平路", "依功率與心率估算 · 騎完自動記進飲食與記錄"][i]
        let wrap = [2, 4, 6].contains(i)
        NightCard(height: [164, 214, 171, 196][i / 2], pad: 14, top: 13) {
            HStack {
                Ink(title, 13.6, v2Slate, 900, 21).frame(maxWidth: .infinity, alignment: .leading)
                if !wrap && !source.isEmpty { sourceTag(source) }
            }
            .frame(minHeight: 26)
            if wrap { sourceTag(source).frame(maxWidth: .infinity, alignment: .trailing).padding(.top, 4) }
            HStack(spacing: 7) {
                if i == 7 {
                    ZStack {
                        Circle().stroke(v2Track, lineWidth: 7).frame(width: 40, height: 40)
                        Circle().trim(from: 0, to: min(1, Double(d.calories) * 0.45 / 360)).stroke(v2Orange, style: StrokeStyle(lineWidth: 7, lineCap: .round))
                            .rotationEffect(.degrees(-90)).frame(width: 40, height: 40)
                    }
                    .frame(width: 54, height: 54)
                }
                VStack(alignment: .leading, spacing: 0) {
                    HStack(alignment: .lastTextBaseline, spacing: 3) {
                        Ink(value, i == 7 ? 28 : i == 1 ? 30 : 32, v2Snow, 800, 33)
                        if !unit.isEmpty { Ink(unit, 14.5, v2Steel, 800, 24) }
                    }
                    if i == 7 { Ink("目標 800 · ".tr + "\(Int((Double(d.calories) / 8).rounded()))%", 12, v2Steel, 700, 17.5) }
                }
            }
            .padding(.top, 5)
            Group {
                switch i {
                case 0: Meter(fraction: Double(percent) / 100, color: v2Cyan)
                case 1: Meter(fraction: 0.92, color: v2Mint)
                case 2, 6: spark(i)
                case 3:
                    HStack(spacing: 4) {
                        ForEach(Array([v2Cyan, v2Mint, v2Amber, v2Orange.opacity(0.3), v2Coral.opacity(0.3)].enumerated()), id: \.offset) { j, c in
                            Capsule().fill(c).frame(height: 9).overlay(j == 2 ? Ink("▼", 10).offset(y: -5) : nil)
                        }
                    }
                case 4:
                    ZStack(alignment: .leading) {
                        Capsule().fill(v2Track).frame(height: 9)
                        Rectangle().fill(v2Mint.opacity(0.55)).frame(width: 19, height: 9).offset(x: 79)
                        Circle().fill(v2Snow).frame(width: 16, height: 16).overlay(Circle().stroke(v2Night, lineWidth: 3)).offset(x: 79 - 8 + 9.5)
                    }
                default:
                    HStack(alignment: .bottom, spacing: 4) {
                        ForEach(0..<14, id: \.self) { j in
                            Paper.round(3).fill(LinearGradient(colors: [v2Amber, v2Orange], startPoint: .top, endPoint: .bottom))
                                .frame(height: 14 + 4 * cos(Double(j) * 0.33 + Double(d.seconds) * 0.12))
                        }
                    }
                    .frame(height: 34, alignment: .bottom)
                }
            }
            .padding(.top, i == 1 ? 6 : 7)
            Ink(sub, 12.48, v2Steel, 700, 17.63).padding(.trailing, 2).padding(.top, 3)
        }
    }

    private func sourceTag(_ s: String) -> some View {
        let col = i == 3 || i == 7 ? v2Amber : v2Cyan
        return Ink(s, 11, col, 900, 17).padding(.horizontal, 7).padding(.vertical, 1).background(Capsule().fill(col.opacity(0.16))).fixedSize()
    }

    private func spark(_ i: Int) -> some View {
        Canvas { ctx, size in
            let w = size.width, y = size.height
            let pts: [CGFloat] = i == 2 ? [0.25, 0.32, 0.28, 0.48, 0.42, 0.66, 0.58, 0.82, 0.7] : [0.24, 0.58]
            var path = Path()
            for (n, v) in pts.enumerated() {
                let p = CGPoint(x: w * CGFloat(n) / CGFloat(pts.count - 1), y: y * (1 - v))
                if n == 0 { path.move(to: p) } else { path.addLine(to: p) }
            }
            if i == 6 {
                var dash = Path(); dash.move(to: CGPoint(x: 0, y: y * 0.6)); dash.addLine(to: CGPoint(x: w, y: y * 0.6))
                ctx.stroke(dash, with: .color(v2Track), style: StrokeStyle(lineWidth: 2, dash: [4.5, 3.5]))
            }
            ctx.stroke(path, with: .color(i == 2 ? v2Mint : v2Orange), lineWidth: i == 2 ? 2.5 : 4)
            if i == 2 {
                var fill = path; fill.addLine(to: CGPoint(x: w, y: y)); fill.addLine(to: CGPoint(x: 0, y: y)); fill.closeSubpath()
                ctx.fill(fill, with: .color(v2Mint.opacity(0.24)))
            }
            let dot = CGPoint(x: w * (i == 2 ? 0.45 : 0.76), y: y * (i == 2 ? 0.56 : 0.31))
            ctx.fill(Path(ellipseIn: CGRect(x: dot.x - 6, y: dot.y - 6, width: 12, height: 12)), with: .color(v2Night))
            ctx.fill(Path(ellipseIn: CGRect(x: dot.x - 4, y: dot.y - 4, width: 8, height: 8)), with: .color(v2Amber))
        }
        .frame(height: 34)
    }
}

private struct RideSolo: View {
    let d: RideSimulation
    @State private var kind = 0
    var body: some View {
        SpeedDial(d: d)
        VStack(spacing: 10) {
            ForEach(0..<4, id: \.self) { r in
                HStack(alignment: .top, spacing: 10) { MetricTile(i: r * 2, d: d); MetricTile(i: r * 2 + 1, d: d) }
            }
        }
        .padding(.top, 11)
        NightCard(height: 256) {
            NightTitle(title: "📈 趨勢圖", sub: "最近 60 秒 · 即時")
            let color = [v2Cyan, v2Coral, v2Amber][kind]
            HStack(spacing: 8) {
                ForEach(Array(["速度", "心率", "功率"].enumerated()), id: \.offset) { i, text in
                    Button { kind = i } label: {
                        Ink(text, 14.4, i == kind ? Paper.navy : v2Slate).frame(maxWidth: .infinity, minHeight: 42)
                            .background(Capsule().fill(i == kind ? color : nightTint(0xFF0D1628))).overlay(Capsule().stroke(i == kind ? color : v2Track, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.top, 10)
            let points = d.trend(kind: Int32(kind)).map { ($0 as! NSNumber).doubleValue }
            let lo = Double([16, 110, 60][kind]), hi = Double([36, 175, 300][kind])
            ZStack(alignment: .topLeading) {
                Ink("\(Int(hi))", 11.5, v2Steel)
                Ink("\(Int(lo))", 11.5, v2Steel).frame(maxHeight: .infinity, alignment: .bottom)
                Canvas { ctx, size in
                    let w = size.width, y = size.height
                    for n in 0..<4 {
                        var l = Path(); l.move(to: CGPoint(x: 0, y: CGFloat(n) * y / 3)); l.addLine(to: CGPoint(x: w, y: CGFloat(n) * y / 3))
                        ctx.stroke(l, with: .color(v2Track), lineWidth: 1)
                    }
                    var path = Path(); var end = CGPoint.zero
                    for (i, v) in points.enumerated() {
                        end = CGPoint(x: w * CGFloat(i) / CGFloat(max(1, points.count - 1)), y: y * CGFloat((hi - v) / (hi - lo)))
                        if i == 0 { path.move(to: end) } else { path.addLine(to: end) }
                    }
                    ctx.stroke(path, with: .color(color), lineWidth: 2.5)
                    var fill = path; fill.addLine(to: CGPoint(x: w, y: y)); fill.addLine(to: CGPoint(x: 0, y: y)); fill.closeSubpath()
                    ctx.fill(fill, with: .color(color.opacity(0.18)))
                    ctx.fill(Path(ellipseIn: CGRect(x: end.x - 6, y: end.y - 6, width: 12, height: 12)), with: .color(v2Night))
                    ctx.fill(Path(ellipseIn: CGRect(x: end.x - 3.5, y: end.y - 3.5, width: 7, height: 7)), with: .color(v2Snow))
                }
                .padding(.leading, 25).padding(.top, 8).padding(.bottom, 15).padding(.trailing, 6)
            }
            .frame(height: 117).padding(.top, 10)
            HStack {
                Ink("60 秒前", 11.52, v2Steel); Spacer()
                Ink("現在 ".tr + v2F(points.last ?? 0, kind == 0 ? 1 : 0) + [" km/h", " bpm", " W"][kind], 11.52, v2Steel)
            }
        }
        .padding(.top, 11)
        NightCard(height: 175) {
            NightTitle(title: "🏁 分段均速", sub: "每 5 公里一段")
            HStack(alignment: .bottom, spacing: 9) {
                ForEach(Array([23.8, 25.6, 26.4, 26.3].enumerated()), id: \.offset) { i, v in
                    let color = i == 3 ? v2Amber : v2Cyan
                    VStack(spacing: 0) {
                        Spacer(minLength: 0)
                        Ink(v2F(v), 17)
                        UnevenRoundedRectangle(topLeadingRadius: 9, topTrailingRadius: 9)
                            .fill(LinearGradient(colors: [color, i == 3 ? nightTint(0xFFE5AB37) : Paper.blue], startPoint: .top, endPoint: .bottom))
                            .frame(width: 52, height: v * 1.94).padding(.top, 3)
                        Ink(["0–5K", "5–10K", "10–15K", "15K–現在"][i], 11, v2Slate).padding(.top, 5)
                    }
                    .frame(maxWidth: .infinity).frame(height: 104)
                }
            }
            .padding(.top, 11)
        }
        .padding(.top, 10)
    }
}

private struct RideTeam: View {
    let d: RideSimulation
    @State private var share = true
    @State private var status = "全組 6 人 GPS 共享中——誰落隊、誰快到補給點，一眼看完。"
    private let names = ["建宏", "阿凱", "你 · Dylan", "小雯", "志明", "美玲"]
    private var zones: [Color] { [v2Cyan, v2Mint, v2Amber, v2Orange, v2Coral] }

    private func gap(_ id: Int) -> Int { Int(((d.lead - d.riders[id].distance) * 1000).rounded()) }
    private func zone(_ hr: Int32) -> Int { hr < 110 ? 0 : hr < 130 ? 1 : hr < 155 ? 2 : hr < 170 ? 3 : 4 }

    var body: some View {
        let riders = d.riders.sorted { $0.distance > $1.distance }
        let shared = riders.filter { share || $0.id != 2 }
        let label = riders.map { gap(Int($0.id)) == 0 ? "領騎".tr : "落後".tr + "\(gap(Int($0.id)))m" }
        HStack(alignment: .top, spacing: 10) {
            ForEach(0..<3, id: \.self) { i in
                NightCard(height: 129, pad: 13, top: 13) {
                    Ink(["全組均速", "隊伍長度", "全組里程"][i], 13.6, v2Slate, 900, 22)
                    HStack(alignment: .lastTextBaseline, spacing: 3) {
                        Ink([v2F(d.average), v2F(d.gap, 2), v2F(d.total)][i], 23, v2Snow, 800, 28)
                        Ink(i == 0 ? "km/h" : "km", 11.8, v2Steel)
                    }
                    .padding(.top, 3)
                    Meter(fraction: [d.average / 40, d.gap / 1.5, d.total / 252][i], color: [v2Cyan, v2Amber, v2Mint][i]).padding(.top, 6)
                    Ink(["目標 25 · 快 ".tr + v2F(d.average - 25), "6 人全在線上", "6 人合計 · 完成 ".tr + "\(Int((100 * d.total / 252).rounded()))%"][i], 11.8, v2Steel, 800, 17).padding(.top, 4)
                }
            }
        }
        NightCard(height: 204) {
            NightTitle(title: "🧭 隊伍位置", sub: "領騎在最右 · 即時 GPS")
            GeometryReader { geo in
                let w = geo.size.width
                ZStack {
                    Capsule().fill(LinearGradient(colors: [nightTint(0xFF493615), v2Track, Paper.green], startPoint: .leading, endPoint: .trailing)).frame(height: 6).padding(.horizontal, 6)
                    ForEach(Array(riders.enumerated()), id: \.offset) { pos, r in
                        let id = Int(r.id), me = id == 2
                        let x = w * min(max(0.93 - Double(gap(id)) / 1000 * 0.86, 0.07), 0.93)
                        let tag = VStack(spacing: 0) { Ink(names[id], 11.2, me ? v2Amber : v2Ice, 800, 14); Ink(label[pos], 10.4, v2Steel, 800, 13) }.padding(.vertical, 7)
                        VStack(spacing: 0) {
                            if pos % 2 == 0 { tag } else { Spacer() }
                            RideAvatar(id: id, size: 33).padding(4).overlay(me ? Circle().stroke(v2Amber, lineWidth: 2) : nil).shadow(radius: 3)
                            if pos % 2 == 1 { tag } else { Spacer() }
                        }
                        .frame(width: 66, height: 118).position(x: x, y: 59)
                    }
                }
            }
            .frame(height: 118).padding(.top, 8)
            HStack { Ink("← 落後領騎 1 km", 11.52, v2Steel); Spacer(); Ink("行進方向 →", 11.52, v2Steel) }.padding(.top, 2)
        }
        .padding(.top, 10)
        NightCard(height: 637) {
            NightTitle(title: "🏆 即時排行", sub: "速度長條 · 心率")
            ForEach(Array(riders.enumerated()), id: \.offset) { i, r in
                let id = Int(r.id)
                let role = i == 0 ? "領騎" : i == 5 ? "壓隊" : ""
                VStack(alignment: .leading, spacing: 0) {
                    HStack(spacing: 9) {
                        Ink("\(i + 1)", 20, id == 2 ? v2Amber : v2Steel, 900, center: true).frame(width: 20)
                        RideAvatar(id: id, size: 38)
                        VStack(alignment: .leading, spacing: 0) {
                            Ink(names[id], 15.68, v2Snow, 800, 20)
                            if !role.isEmpty { Ink(" · " + role.tr, 11, v2Amber, 800, 15) }
                            Ink(v2F(r.distance, 2) + " km · " + (i == 0 ? "在最前面".tr : label[i]), 11.52, v2Steel, 800, 18)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        if id != 2 || share {
                            VStack(alignment: .trailing, spacing: 0) {
                                Ink("\(r.hr)", 21, zones[zone(r.hr)], 900, 24)
                                Ink("bpm · Z\(zone(r.hr) + 1)", 11.52, v2Steel)
                            }
                            .accessibilityIdentifier("rideHeart\(id)")
                        }
                    }
                    .frame(minHeight: role.isEmpty ? 45 : 55)
                    HStack(spacing: 0) {
                        Meter(fraction: r.speed / 40, color: riderColors[id])
                        Ink(v2F(r.speed), 20.5, v2Cyan, 900, 20).padding(.leading, 20)
                        Ink("km/h", 12.2, v2Steel).padding(.leading, 4)
                    }
                    .padding(.leading, 29).padding(.top, 6)
                    if i != 5 { Rectangle().fill(v2Track).frame(height: 1).padding(.top, 8.8) }
                }
                .padding(.top, 11)
            }
        }
        .padding(.top, 11)
        NightCard(height: 309) {
            NightTitle(title: "📏 落隊距離", sub: "距領騎多遠")
            ZStack(alignment: .top) {
                VStack(spacing: 10) {
                    ForEach(Array(riders.enumerated()), id: \.offset) { _, r in
                        let id = Int(r.id), meters = gap(id)
                        let delay = Int((Double(meters) * 3.6 / max(1, r.speed)).rounded())
                        HStack(spacing: 0) {
                            RideAvatar(id: id, size: 21).padding(.trailing, 6)
                            Ink(id == 2 ? "你" : names[id], 13.6, id == 2 ? v2Amber : v2Ice, 900).frame(width: 47, alignment: .leading)
                            GeometryReader { geo in
                                ZStack(alignment: .leading) {
                                    RoundedRectangle(cornerRadius: 5).fill(nightTint(0xFF0D1628)).overlay(RoundedRectangle(cornerRadius: 5).stroke(v2Track, lineWidth: 0.7))
                                    RoundedRectangle(cornerRadius: 5).fill(meters > 500 ? v2Coral : meters > 250 ? v2Amber : v2Mint)
                                        .frame(width: geo.size.width * min(max(Double(meters) / 1000, 0.012), 1))
                                }
                            }
                            .frame(height: 16)
                            V2Label(meters == 0 ? "領騎".tr : "\(meters) m · +\(delay / 60):" + String(format: "%02d", delay % 60), 13.9, v2Snow, 800, 20, align: .trailing, literal: true)
                                .frame(width: 107, alignment: .trailing)
                        }
                        .frame(minHeight: 23.3)
                    }
                }
                Ink("500m 私下提醒線", 11, nightTint(0xFFFF9B9B), 900).offset(x: 33, y: -5)
            }
            .padding(.top, 9)
            Ink("志明、美玲已超過 500 公尺，大D 已私下提醒壓隊美玲與領騎建宏放慢等候——不在群組公開點名。", 12.8, v2Steel, 500, 21).padding(.trailing, 12).padding(.top, 11)
        }
        .padding(.top, 11)
        NightCard(height: 257) {
            NightTitle(title: "❤️ 全組心率區間", sub: "\(shared.count)" + " 人分布".tr)
            GeometryReader { geo in
                let counts = zones.indices.map { z in shared.filter { zone($0.hr) == z }.count }
                let weights = counts.map { $0 == 0 ? 0 : $0 == 1 ? 1.4 : Double($0) }
                let total = max(0.1, weights.reduce(0, +))
                HStack(spacing: 1) {
                    ForEach(zones.indices, id: \.self) { z in
                        if counts[z] > 0 {
                            Rectangle().fill(zones[z]).frame(width: max(0, (geo.size.width - 4) * weights[z] / total)).overlay(Ink("\(counts[z])" + " 人".tr, 12, Paper.navy, 900))
                        }
                    }
                }
            }
            .frame(height: 26).clipShape(Paper.round(10)).padding(.top, 12)
            ChipFlow(spacing: 13) {
                ForEach(Array(["Z1 恢復", "Z2 耐力", "Z3 有氧", "Z4 乳酸", "Z5 極限"].enumerated()), id: \.offset) { i, t in
                    HStack(spacing: 5) { RoundedRectangle(cornerRadius: 3).fill(zones[i]).frame(width: 10, height: 10); Ink(t, 12, v2Slate) }.frame(minHeight: 21)
                }
            }
            .padding(.top, 9)
            Button {
                share.toggle()
                status = share ? "✓ 你的心率已分享給全組，排行與區間分布即時更新。" : "✓ 已關閉心率分享：全組只看得到你的速度與里程，心率只有你自己看得到。"
            } label: {
                HStack(spacing: 13) {
                    VStack(alignment: .leading, spacing: 0) {
                        Ink("分享我的心率給全組", 14.4)
                        Ink("關掉後排行只顯示你的速度與里程，心率只有你自己看得到", 12.48, v2Steel, 500, 19)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    Capsule().fill(share ? Paper.green : v2Track).frame(width: 50, height: 30)
                        .overlay(Circle().fill(v2Snow).frame(width: 24, height: 24).padding(3), alignment: share ? .trailing : .leading)
                }
                .padding(.horizontal, 15).padding(.vertical, 11).frame(minHeight: 85)
                .background(Paper.round(14).fill(nightTint(0xFF0D1628))).overlay(Paper.round(14).stroke(v2Track, lineWidth: 1))
            }
            .buttonStyle(.plain).padding(.top, 13).accessibilityIdentifier("分享我的心率給全組")
        }
        .padding(.top, 11)
        ShareNavCard(target: R.finish, rows: LocationShare.shared.rows(members: d.shareMembers(names: names.map(\.tr)), target: R.finish), totalKm: R.LENGTH_KM)
            .padding(.top, 11)
        NightActions(labels: ["🔔 私下提醒壓隊", "📣 語音廣播", "🥤 補給點集合"], subs: ["不公開點名", "全組耳機聽到", "21K 等齊再出發"], status: status, group: true) { i in
            status = ["✓ 已私下提醒壓隊美玲與領騎建宏放慢等候（志明、美玲 超過 500 公尺）；其他人完全不收到，群組裡不點名。",
                      "📣 已語音廣播全組：「前方 2 公里到補給點，到了等齊再出發。」大家耳機直接聽到，不用看手機。",
                      "🥤 已設定 21K 補給點集合：先到的人大D 會提醒在補給點等，全員到齊才一起出發；還沒到的人手錶輕震顯示剩餘距離。"][i]
        }
    }
}
