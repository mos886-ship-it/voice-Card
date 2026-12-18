import SwiftUI
import TalkCore

/// 登山儀表（照 Android `V2Hike.kt`、`V2HikeTeam.kt`）：數字全由 talkcore `HikeSimulation` 算。

let hikeNames = ["阿哲", "小芬", "建宏", "你", "美玲", "小雯", "阿凱", "志明"]
private var hikeColors: [Color] { [Paper.blue, Paper.green, nightTint(0xFF7A5A06), Paper.gold, Paper.red, nightTint(0xFF2A9BC4), nightTint(0xFF5B4A8A), Paper.muted] }

private struct HikerAvatar: View {
    let id: Int
    let n: CGFloat
    var body: some View {
        Circle().fill(hikeColors[id]).frame(width: n, height: n).overlay(Ink(String(hikeNames[id].tr.suffix(1)), n == 38 ? 16 : 14, v2Snow, 900))
    }
}

private let H = HikeSimulation.companion

struct HikeBody: View {
    let group: Bool
    var still = false
    let open: (String) -> Void
    @State private var seconds: Int32 = 0
    @State private var paused = false
    @State private var solo = "登山中——海拔與距離即時更新。落隊超過 300 公尺，大D 私下提醒壓隊，不在群組點名。"
    @State private var team = "全組 8 人 GPS 共享中——誰快攻頂、誰落隊，一眼看完；下山全員按「平安」活動才結束。"
    private let tick = Timer.publish(every: 1, on: .main, in: .common).autoconnect()

    var body: some View {
        let d = HikeSimulation(seconds: seconds)
        let summit = d.me.left == 0
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                NightHead(title: "🥾 登山儀表", live: paused ? "休息中" : summit ? "已攻頂" : "LIVE") { open("back") }
                NightCard(height: 129, pad: 15, top: 13) {
                    HStack(spacing: 8) { Ink("週六登山團 · 七星山主峰", 15.68, v2Snow, 800, 26); Ink("8 人登山中", 12.8, v2Slate, 700) }
                    Ink(summit ? "已攻頂 🚩" : "距主峰 ".tr + v2F(Double(d.me.left) / 1000, 2) + " km", 13.76, v2Cyan, 900, 23)
                        .frame(maxWidth: .infinity, alignment: .trailing).padding(.top, 8)
                    GeometryReader { geo in
                        ZStack(alignment: .leading) {
                            Capsule().fill(v2Track)
                            Capsule().fill(LinearGradient(colors: [Paper.green, v2Mint], startPoint: .leading, endPoint: .trailing)).frame(width: geo.size.width * CGFloat(d.percent) / 100)
                            Rectangle().fill(v2Amber).frame(width: 3, height: 20).position(x: geo.size.width / 2, y: 5)
                        }
                    }
                    .frame(height: 10).padding(.horizontal, 2).padding(.top, 14)
                    HStack { Ink("苗圃登山口 0K", 11.52, v2Steel); Spacer(); Ink("🛖 休息點 1.2K", 11.52, v2Amber); Spacer(); Ink("主峰 1,120m · 2.4K", 11.52, v2Steel) }.padding(.top, 6)
                }
                .padding(.top, 13)
                if group { teamPart(d) } else { soloPart(d) }
            }
            .padding(.horizontal, 16).padding(.top, 16).padding(.bottom, 22)
        }
        .background(LinearGradient(colors: [nightTint(0xFF132E25), nightTint(0xFF081210), nightTint(0xFF0C1A16)], startPoint: .top, endPoint: .bottom))
        .accessibilityIdentifier(group ? "hikinggroupBody" : "hikingBody")
        .onReceive(tick) { _ in if !paused && !still && seconds < 2400 { seconds += 1 } }
    }

    @ViewBuilder private func teamPart(_ d: HikeSimulation) -> some View {
        HikeTeam(d: d).padding(.top, 13)
        ShareNavCard(target: H.summit, rows: LocationShare.shared.rows(members: d.shareMembers(names: hikeNames.map(\.tr)), target: H.summit), totalKm: H.LENGTH_KM)
            .padding(.top, 11)
        NightActions(labels: ["🔔 私下提醒壓隊", "📣 語音廣播", "🛖 休息點集合"], subs: ["不公開點名", "全組耳機聽到", "等齊再攻頂"], status: team, group: true) { i in
            switch i {
            case 0:
                team = d.behind.isEmpty ? "✓ 全員都在 300 公尺內，不需要提醒任何人。"
                    : "✓ 已私下提醒壓隊志明與領隊阿哲放慢等候（".tr + d.behind.map { hikeNames[Int($0.id)].tr }.joined(separator: "、") + " 超過 300 公尺）；其他人完全不收到，群組裡不點名。".tr
            case 1: team = "📣 已語音廣播全組：「主峰風大，攻頂後先穿外套，集合拍照再下山。」大家耳機直接聽到。"
            default: team = "🛖 已設定休息點集合：先到的人大D 提醒在休息點等，全員到齊才一起攻頂；還沒到的人手錶輕震顯示剩餘距離。"
            }
        }
    }

    @ViewBuilder private func soloPart(_ d: HikeSimulation) -> some View {
        Summit(d: d).padding(.top, 13)
        VStack(spacing: 10) {
            ForEach(0..<3, id: \.self) { r in
                HStack(alignment: .top, spacing: 10) { HikeTile(i: r * 2, d: d); HikeTile(i: r * 2 + 1, d: d) }
            }
        }
        .padding(.top, 10)
        NightCard(height: 175) {
            NightTitle(title: "🏁 分段步速", sub: "每 0.4 公里一段 · 分/km")
            HStack(alignment: .bottom, spacing: 9) {
                ForEach(Array([17.5, 16.2, 15.4, 14.6, 14.1, 0.0].enumerated()), id: \.offset) { i, v in
                    VStack(spacing: 0) {
                        Spacer(minLength: 0)
                        Ink(v == 0 ? "—" : v2F(v), 17)
                        UnevenRoundedRectangle(topLeadingRadius: 8, topTrailingRadius: 8)
                            .fill(LinearGradient(colors: [v2Mint, Paper.green], startPoint: .top, endPoint: .bottom))
                            .frame(height: v == 0 ? 5 : CGFloat(Int(((20 - v) * 3.1).rounded()) + 8)).padding(.top, 3)
                        Ink(v2F(Double(i) * 0.4) + "–" + v2F(Double(i + 1) * 0.4) + "K", 11, v2Slate, 700, 14, center: true).padding(.top, 9)
                    }
                    .frame(maxWidth: .infinity).frame(height: 108)
                }
            }
            .padding(.top, 10)
        }
        .padding(.top, 11)
        NightActions(labels: [paused ? "▶ 繼續走" : "⏸ 休息一下", "🎙 語音回報", "🚩 攻頂打卡"],
                     subs: [paused ? "數據接著累計" : "全組看得到你休息", "說給全組聽", "到主峰再按"], status: solo, warning: false) { i in
            switch i {
            case 0:
                paused.toggle()
                solo = paused ? "休息中——全組看得到你停下來補水，不會誤判落隊；心率降下來大D 再提醒出發。" : "繼續登山——海拔與距離接著更新，休息時間不計入移動步速。"
            case 1: solo = "🎙 大D 聽到了：「我狀態很好，主峰見。」已用語音播給全組，不用低頭打字。"
            default:
                solo = d.canCheckIn ? "🚩 攻頂打卡完成！照片與軌跡已貼上登山團佈告欄，家人也看得到你平安攻頂。"
                    : "還沒到主峰——距主峰還有 ".tr + "\(d.me.left)" + " 公尺、爬升 ".tr + "\(1120 - d.me.altitude)" + " 公尺，到了大D 會自動跳出攻頂打卡。".tr
            }
        }
    }
}

private struct Summit: View {
    let d: HikeSimulation
    var body: some View {
        NightCard(height: 353) {
            NightTitle(title: "🏔 攻頂進度", sub: "海拔剖面 · 苗圃步道")
            HStack(alignment: .bottom) {
                ForEach(0..<3, id: \.self) { i in
                    VStack(alignment: i == 2 ? .trailing : .leading, spacing: 0) {
                        Ink(["目前海拔", "距主峰還差", "攻頂進度"][i], 12.8, v2Slate, 900, 19)
                        HStack(alignment: .lastTextBaseline, spacing: 4) {
                            Ink(["\(d.me.altitude)", "\(1120 - d.me.altitude)", "\(d.percent)%"][i], [43, 28, 32][i], [v2Snow, v2Amber, v2Mint][i], 900, i == 0 ? 47 : 34)
                            if i < 2 { Ink(i == 0 ? "m" : "m 爬升", 15, v2Steel, 900, 24) }
                        }
                    }
                    if i < 2 { Spacer(minLength: 0) }
                }
            }
            .frame(height: 67).padding(.top, 9)
            GeometryReader { geo in
                let w = geo.size.width, h = geo.size.height
                let point = { (km: Double) -> CGPoint in
                    CGPoint(x: w * km / 2.4, y: h * (108 - (H.elevation(km: km) - 520) * 98 / 640) / 118)
                }
                let pts = (0..<H.profile.count).map { point(Double($0) * 0.4) }
                ZStack(alignment: .topTrailing) {
                    Path { p in p.addLines(pts); p.addLine(to: CGPoint(x: w, y: h)); p.addLine(to: CGPoint(x: 0, y: h)); p.closeSubpath() }.fill(v2Mint.opacity(0.2))
                    Path { p in p.addLines(pts) }.stroke(v2Mint, lineWidth: 2.8)
                    let me = point(d.me.distance)
                    Circle().fill(nightTint(0xFF0A1120)).frame(width: 12, height: 12).position(me)
                    Circle().fill(v2Amber).frame(width: 8, height: 8).position(me)
                    Ink("🚩", 14).offset(x: -5)
                }
            }
            .frame(height: 115).padding(.top, 8)
            HStack { Ink("登山口 560m", 11.52, v2Steel, 800, 19); Spacer(); Ink("休息點 820m", 11.52, v2Steel, 800, 19); Spacer(); Ink("主峰 1,120m", 11.52, v2Steel, 800, 19) }.padding(.top, 5)
            Meter(fraction: Double(d.percent) / 100, color: v2Mint).padding(.top, 10)
            Ink(d.me.left == 0 ? "🚩 已攻頂七星山主峰 1,120m！攻頂照已貼上登山團佈告欄，下山前先穿外套、補水再出發。"
                : "照你這趟的平均速度，約 ".tr + "\(d.minutes)" + " 分鐘攻頂；主峰風大，大D 已提醒大家攻頂後穿外套再拍照。".tr, 12.8, v2Steel, 500, 21).padding(.top, 10)
        }
    }
}

private struct HikeTile: View {
    let i: Int
    let d: HikeSimulation
    var body: some View {
        let steps = 8432 + Int(d.seconds) * 2
        let title = ["🥾 距離", "⛰ 累計爬升", "👣 步速", "❤️ 心率", "⏱ 登山時間", "🔥 步數／熱量"][i]
        let value = [v2F(d.me.distance, 2), "\(d.me.altitude - 560)", String(H.clock(s: d.pace).dropFirst(2)), "\(d.me.heart)",
                     H.clock(s: H.START_SEC + d.seconds), v2Grouped(steps)][i]
        let unit = ["km", "m", "/km", "bpm", "", "步"][i]
        let note = ["攻頂全程 2.4 km · 還剩 ".tr + v2F(Double(d.me.left) / 1000, 2) + " km",
                    "全程爬升 560 m · 還剩 ".tr + "\(1120 - d.me.altitude)" + " m", "綠色是建議區 12–16 分/km · 平均 15:05",
                    "Z1  Z2  Z3  Z4  Z5 · 最高 152 · 手錶心率", "移動中佔 88% · 07:45 出發 · 休息 10 分",
                    "目標 12,000 步 · 已消耗 ".tr + "\(Int((512 + Double(d.seconds) * 0.14).rounded()))" + " kcal " + "（估算）".tr][i]
        NightCard(height: 147, pad: 14, top: 13) {
            HStack {
                Ink(title, 13.6, v2Slate, 900, 21).frame(maxWidth: .infinity, alignment: .leading)
                if i == 0 || i == 3 {
                    let col = i == 0 ? v2Mint : v2Amber
                    Ink(i == 0 ? "\(d.percent)%" : "Z3 有氧", 11, col, 900, 17).padding(.horizontal, 7).padding(.vertical, 1).background(Capsule().fill(col.opacity(0.16)))
                }
            }
            .frame(minHeight: 26)
            HStack(alignment: .lastTextBaseline, spacing: 3) { Ink(value, 32.6, v2Snow, 800, 33); Ink(unit, 14, v2Steel, 800, 24) }.padding(.top, 5)
            Group {
                switch i {
                case 0: Meter(fraction: Double(d.percent) / 100, color: v2Cyan)
                case 1: Meter(fraction: Double(d.me.altitude - 560) / 560, color: v2Mint)
                case 2:
                    ZStack(alignment: .leading) {
                        Capsule().fill(v2Track).frame(height: 9)
                        Rectangle().fill(v2Mint.opacity(0.45)).frame(width: 47, height: 9).offset(x: 23)
                        Circle().fill(v2Snow).frame(width: 16, height: 16).overlay(Circle().stroke(v2Night, lineWidth: 3)).offset(x: CGFloat((Int(d.pace) - 600) * 139 / 720 - 8))
                    }
                case 3:
                    HStack(spacing: 4) {
                        ForEach(Array([v2Cyan, v2Mint, v2Amber, v2Orange.opacity(0.3), v2Coral.opacity(0.3)].enumerated()), id: \.offset) { j, c in
                            Capsule().fill(c).frame(height: 9).overlay(j == 2 ? Ink("▼", 10).offset(y: -5) : nil)
                        }
                    }
                case 4: Meter(fraction: 0.88, color: v2Mint)
                default: Meter(fraction: Double(steps) / 12000, color: v2Orange)
                }
            }
            .padding(.top, 8)
            Ink(note, 12.48, v2Steel, 700, 17.63).padding(.top, 3)
        }
    }
}

private struct HikeTeam: View {
    let d: HikeSimulation
    var body: some View {
        let team = d.team
        let last = team.last!
        HStack(alignment: .top, spacing: 10) {
            ForEach(0..<3, id: \.self) { i in
                let atTop = team.filter { $0.left == 0 }.count
                NightCard(height: 129, pad: 13, top: 13) {
                    Ink(["全組步速", "隊伍長度", "攻頂進度"][i], 13.6, v2Slate, 900, 22)
                    HStack(alignment: .lastTextBaseline, spacing: 3) {
                        Ink(["15:10", "\(Int(d.gap(h: last).rounded()))", "\(atTop)"][i], 22, v2Snow, 800, 28)
                        Ink(["/km", "m", "/8 人"][i], 11.8, v2Steel)
                    }
                    .padding(.top, 3)
                    Meter(fraction: [0.56, d.gap(h: last) / 800, Double(atTop) / 8][i], color: [v2Mint, v2Amber, v2Mint][i]).padding(.top, 6)
                    Ink(["領隊配速 15 分/km", "8 人全在線上", "最快距主峰 ".tr + v2F(Double(team.first!.left) / 1000, 2) + " km"][i], 11.8, v2Steel, 800, 17).padding(.top, 4)
                }
            }
        }
        NightCard(height: 204) {
            NightTitle(title: "🧭 隊伍位置", sub: "沿步道 · 領隊在最右")
            GeometryReader { geo in
                let w = geo.size.width
                ZStack {
                    Capsule().fill(LinearGradient(colors: [nightTint(0xFF493615), v2Track, Paper.green], startPoint: .leading, endPoint: .trailing))
                        .frame(height: 6).padding(.horizontal, 6)
                    ForEach(Array(team.enumerated()), id: \.offset) { _, r in
                        let id = Int(r.id)
                        let x = w * min(max(0.96 - d.gap(h: r) / 800 * 0.92, 0.04), 0.96)
                        VStack(spacing: 0) {
                            if id % 2 == 0 { label(r, id) } else { Spacer() }
                            HikerAvatar(id: id, n: 33).padding(4).overlay(id == 3 ? Circle().stroke(v2Amber, lineWidth: 2) : nil).shadow(radius: 3)
                            if id % 2 == 1 { label(r, id) } else { Spacer() }
                        }
                        .frame(width: 76, height: 118).position(x: x, y: 59).zIndex(id == 3 ? 10 : Double(id))
                    }
                }
            }
            .frame(height: 118).padding(.top, 8)
            HStack { Ink("← 落後領隊 800m", 11.52, v2Steel); Spacer(); Ink("攻頂方向 →", 11.52, v2Steel) }.padding(.top, 2)
        }
        .padding(.top, 10)
        NightCard(height: 825) {
            NightTitle(title: "🏆 即時排行", sub: "距主峰距離 · 海拔 · 心率")
            ForEach(Array(team.enumerated()), id: \.offset) { i, r in
                VStack(alignment: .leading, spacing: 0) {
                    HStack(spacing: 9) {
                        Ink("\(i + 1)", 20, i == 3 ? v2Amber : v2Steel, 900, center: true).frame(width: 20)
                        HikerAvatar(id: i, n: 38)
                        VStack(alignment: .leading, spacing: 0) {
                            Ink(hikeNames[i], 15.68, v2Snow, 800, 20)
                            if i == 0 || i == 7 { Ink(i == 0 ? " · 領隊" : " · 壓隊", 11, v2Amber, 800, 15) }
                            Ink("海拔 ".tr + "\(r.altitude)m · " + "已走 ".tr + v2F(r.distance, 2) + " km", 11.52, v2Steel, 800, 18)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        VStack(alignment: .trailing, spacing: 0) { Ink("\(r.heart)", 21, v2Snow, 900, 24); Ink("bpm 心率", 11.52, v2Steel) }
                    }
                    .frame(minHeight: i == 0 || i == 7 ? 55 : 45)
                    HStack(spacing: 9) {
                        Meter(fraction: r.distance / 2.4, color: hikeColors[i])
                        Ink(r.left == 0 ? "🚩 已攻頂" : "\(r.left)", 20, v2Cyan, 900, 20)
                        if r.left > 0 { Ink("m 到主峰", 11.52, v2Steel) }
                    }
                    .padding(.leading, 29).padding(.top, 6)
                    if i != 7 { Rectangle().fill(v2Track).frame(height: 1).padding(.top, 8) }
                }
                .padding(.top, 11)
            }
        }
        .padding(.top, 11)
        NightCard(height: 397) {
            NightTitle(title: "📏 落隊距離", sub: "距領隊多遠")
            ZStack(alignment: .top) {
                VStack(spacing: 10) {
                    ForEach(Array(team.enumerated()), id: \.offset) { _, r in
                        let meters = Int(d.gap(h: r).rounded())
                        HStack(spacing: 0) {
                            Ink(hikeNames[Int(r.id)], 13.6, r.id == 3 ? v2Amber : v2Ice, 900).frame(width: 74, alignment: .leading)
                            GeometryReader { geo in
                                ZStack(alignment: .leading) {
                                    RoundedRectangle(cornerRadius: 5).fill(nightTint(0xFF0D1628)).overlay(RoundedRectangle(cornerRadius: 5).stroke(v2Track, lineWidth: 0.7))
                                    RoundedRectangle(cornerRadius: 5).fill(meters > 300 ? v2Coral : meters > 180 ? v2Amber : v2Mint)
                                        .frame(width: geo.size.width * min(max(Double(meters) / 600, 0), 1))
                                }
                            }
                            .frame(height: 16)
                            V2Label(meters == 0 ? "領隊".tr : "落後 ".tr + "\(meters) m", 13.9, v2Snow, 800, 20, align: .trailing, literal: true).frame(width: 107, alignment: .trailing)
                        }
                        .frame(minHeight: 23.3)
                    }
                }
                Ink("300m 私下提醒線", 11, nightTint(0xFFFF9B9B), 800).offset(x: 24, y: -5)
            }
            .padding(.top, 9)
            Ink(d.behind.isEmpty ? "全員都在 300 公尺內，隊形很整齊，不需要提醒任何人。"
                : d.behind.map { hikeNames[Int($0.id)].tr }.joined(separator: "、") + " 已超過 300 公尺，大D 已私下提醒壓隊與領隊阿哲在休息點等候——不在群組公開點名。".tr, 12.8, v2Steel, 500, 21)
                .padding(.top, 11)
        }
        .padding(.top, 11)
        NightCard(height: 158) {
            NightTitle(title: "❤️ 全組心率區間", sub: "8 人分布")
            let zones = [v2Cyan, v2Mint, v2Amber, v2Orange, v2Coral]
            GeometryReader { geo in
                let counts = zones.indices.map { z in team.filter { Int(H.zone(hr: $0.heart)) == z }.count }
                let weights = counts.map { $0 > 0 ? Double($0) + 0.3 : 0 }
                let total = weights.reduce(0, +)
                HStack(spacing: 1) {
                    ForEach(zones.indices, id: \.self) { z in
                        if counts[z] > 0 {
                            Rectangle().fill(zones[z]).frame(width: max(0, (geo.size.width - 4) * weights[z] / total))
                                .overlay(Ink("\(counts[z])" + " 人".tr, 12, Paper.navy, 900))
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
        }
        .padding(.top, 11)
    }

    private func label(_ r: HikeSimulation.Hiker, _ id: Int) -> some View {
        VStack(spacing: 0) {
            Ink(hikeNames[id], 11.2, id == 3 ? v2Amber : v2Ice, 800, 14)
            Ink(r.left == 0 ? "已攻頂" : "距主峰 ".tr + "\(r.left)m", 10.4, v2Steel, 800, 13)
        }
        .padding(.vertical, 7)
    }
}
