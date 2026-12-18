import SwiftUI
import TalkCore

/// 羽球記分板（照 Android `V2Ball.kt`、`V2BallStats.kt`）：記分、站位、輪替全由 talkcore `BallSimulation` 算。

private var ballColors: [Color] {
    [0xFF2E7D5B, 0xFF17779E, 0xFFB8860B, 0xFF525D6E, 0xFFC62F3B, 0xFFC62F3B, 0xFF5B4A8A, 0xFF2A9BC4, 0xFFE8A33D, 0xFF7A5A06, 0xFF33465F].map { nightTint(UInt32($0)) }
}
private var courtDark: Color { nightTint(0xFF0C1628) }
private var ballGold: LinearGradient { LinearGradient(colors: [v2Amber, nightTint(0xFFE8A33D)], startPoint: .top, endPoint: .bottom) }
private func ballName(_ id: Int) -> String { (BallSimulation.companion.names[id]).tr }
private func ballName(_ id: Int32) -> String { ballName(Int(id)) }
private func gameName(_ n: Int) -> String { "第 %d 局".tr.v2Format("\(n)") }

private extension BallSimulation {
    var pts: [Int] { v2Ints(points).map(Int.init) }
    var scores: [[Int]] { gameScores().map { v2Ints($0).map(Int.init) } }
    var poolIds: [Int] { v2Ints(pool).map(Int.init) }
    var scorerId: Int? { (scorer as NSNumber?)?.intValue }
    var w2: Int { Int(wins(id: 2)) }
    var l2: Int { Int(losses(id: 2)) }

    func report() -> String {
        let u = Int(us), t = Int(them), lead = max(u, t)
        if ended {
            let head = ourWins == 2 ? (theirWins == 0 ? "🏆 我方直落二獲勝！".tr : "🏆 我方直落三獲勝！".tr) : "對方拿下這場，".tr
            return head + "局數 %d : %d，戰績已貼上佈告欄；切「群組」看排行與下一輪輪替。".tr.v2Format("\(ourWins)", "\(theirWins)")
        }
        guard let s = scorerId else { return "第 2 局 17:15，我方領先 2 分；再拿 4 分就直落二結束。點上面的按鈕記分，站位跟著輪轉。".tr }
        if lead == 0, let last = scores.last {
            return "第 %d 局結束 %d : %d，局數 %d : %d；換邊進行第 %d 局，%s先發球。".tr.v2Format(
                "\(scores.count)", "\(last[0])", "\(last[1])", "\(ourWins)", "\(theirWins)", "\(game)", ballName(server))
        }
        if interval { return "11 分技術暫停——喝水擦汗 60 秒，大D 計時；目前 %d : %d，%s發球。".tr.v2Format("\(u)", "\(t)", ballName(server)) }
        return "第 %d 局 %d : %d，%s得分；%s發球".tr.v2Format("\(game)", "\(u)", "\(t)", ballName(s), ballName(server))
            + (lead >= 20 && abs(u - t) == 1 ? "，局點！".tr : "。")
    }
}

struct BallBody: View {
    let group: Bool
    var still = false
    let open: (String) -> Void
    @State private var d = V2AppleKt.ballSimulation()
    @State private var clock = 1450
    @State private var done = false
    @State private var closed = false
    @State private var solo = ""
    @State private var team = "3、4 號場同時進行；休息中的 3 人下一輪上場，搭檔自動重配、不重複。"
    private let tick = Timer.publish(every: 1, on: .main, in: .common).autoconnect()

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                NightHead(title: "🏸 羽球記分板", live: d.ended ? "比賽結束" : gameName(Int(d.game)), red: true) { open("back") }
                NightCard(height: 653) {
                    Ink("🏸 3 號場 · 雙打", 16, v2Snow, 800, 27)
                    Ink("21 分制 · 3 局 2 勝 · 計時 ".tr + "\(clock / 60):" + String(format: "%02d", clock % 60), 12.8, v2Steel, 800, 19)
                        .frame(maxWidth: .infinity, alignment: .trailing).padding(.top, 8)
                    Score(d: d).padding(.top, 13)
                    Court(d: d).padding(.top, 13)
                    Ink(d.ended ? "比賽結束，戰績已貼上週三羽球團佈告欄；下一輪搭檔大D 已排好，在「群組」看輪替。"
                        : "🏸 %s在%s發球，%s在斜對角接發；發球方得分換邊站位、失分換對方發球。".tr.v2Format(ballName(d.server), d.even ? "右區".tr : "左區".tr, ballName(d.receiver)),
                        13.12, v2Steel, 400, 21).padding(.horizontal, 2).padding(.top, 10)
                    HStack(spacing: 10) {
                        ForEach(0..<2, id: \.self) { i in
                            let label = ["＋1 我方得分", "＋1 對方得分"][i]
                            Button {
                                closed = d.ended
                                d = d.score(ours: i == 0)
                                if d.ended && !closed {
                                    solo = d.ourWins == 2 ? "🏆 贏了！今晚 %d 勝，個人得分 %d 分；下一輪搭檔大D 已排好。".tr.v2Format("\(d.w2)", "\(d.pts[2])")
                                        : "這場輸了，今晚 %d 勝 %d 敗；休息一輪，下一輪換搭檔再打。".tr.v2Format("\(d.w2)", "\(d.l2)")
                                }
                            } label: {
                                VStack(spacing: 0) {
                                    Ink(label, 16.32, i == 0 ? nightTint(0xFF261A02) : v2Snow, 900)
                                    Ink(i == 0 ? "你 ＋ 小芬" : "阿凱 ＋ 美玲", 11.52, i == 0 ? nightTint(0xFF493311) : v2Ice)
                                }
                                .frame(maxWidth: .infinity, minHeight: 65)
                                .background(Paper.round(16).fill(i == 0 ? AnyShapeStyle(ballGold) : AnyShapeStyle(nightTint(0xFF16233C))))
                                .overlay(Paper.round(16).stroke(i == 0 ? .clear : v2Track, lineWidth: 1))
                            }
                            .buttonStyle(.plain).accessibilityIdentifier(label)
                        }
                    }
                    .padding(.top, 12)
                    Ink(closed ? "這場已經結束——按「結束今晚」看戰績摘要，或在群組按下一輪輪替換搭檔再打。" : d.report(), 14.4, nightTint(0xFF9FD8B4), 800, 23)
                        .padding(.horizontal, 2).padding(.top, 12)
                }
                .padding(.top, 13)
                if group {
                    BallTeam(d: d).padding(.top, 13)
                    NightActions(labels: ["🔄 下一輪輪替", "📣 語音廣播", "🧾 場地費用"], subs: ["休息的人上場", "全組都聽到", "今晚分攤"], status: team, warning: false) { i in
                        switch i {
                        case 0:
                            d = d.rotate()
                            let p = d.poolIds.map(ballName)
                            team = "🔄 下一輪輪替完成：4 號場 %s＋%s vs %s＋%s；%s休息。3 號場比賽進行中不輪替，局結束才換搭檔。".tr.v2Format(
                                p[0], p[1], p[2], p[3], p.dropFirst(4).joined(separator: "、"))
                        case 1: team = "📣 已語音廣播全組：「21:00 場地到時，最後一局打完集合拍照。」休息的人也聽得到。"
                        default: team = "🧾 今晚場地＋球共 NT$1,980 ÷ 11 人，每人 NT$180；大D 只私下提醒還沒繳的人，不在群組催款點名。"
                        }
                    }
                } else {
                    BallSolo(d: d, hr: clock == 1450 ? 156 : 152 + Int((sin(Double(clock) / 7) * 5).rounded())).padding(.top, 13)
                    NightActions(labels: ["🎙 語音回報", "🔄 看輪替排行", done ? "↺ 重新示範" : "⏹ 結束今晚"],
                                 subs: ["說給全組聽", "切到群組數據", done ? "回到比賽中" : "產生戰績摘要"],
                                 status: solo.isEmpty ? "今晚 2 勝 1 敗，個人得分全組第 3；下一輪搭檔大D 會避開剛配過的人。" : solo,
                                 group: true, warning: true) { i in
                        switch i {
                        case 0: solo = "🎙 大D 聽到了：「我下一輪想跟小雯配。」已記下，輪替排搭檔時會優先考慮。"
                        case 1: open("ballgroup")
                        default:
                            if done { d = V2AppleKt.ballSimulation(); clock = 1450; closed = false; solo = "" }
                            else {
                                solo = "🏸 今晚結束：你 %d 勝 %d 敗、個人得分 %d 分、消耗 %d kcal。戰績貼上週三羽球團佈告欄，熱量同步到飲食，場地費每人 NT$180 大D 私下提醒。".tr.v2Format(
                                    "\(d.w2)", "\(d.l2)", "\(d.pts[2])", "\(d.kcal)")
                            }
                            done.toggle()
                        }
                    }
                }
            }
            .padding(.horizontal, 16).padding(.top, 16).padding(.bottom, 22)
        }
        .background(LinearGradient(colors: [nightTint(0xFF161408), nightTint(0xFF100E06)], startPoint: .top, endPoint: .bottom))
        .accessibilityIdentifier(group ? "ballgroupBody" : "ballBody")
        .onReceive(tick) { _ in if !still && !d.ended { clock += 1 } }
    }
}

private struct Score: View {
    let d: BallSimulation
    var body: some View {
        HStack(spacing: 0) {
            side(true)
            Text("\(d.us)").font(.system(size: 73, weight: .black)).foregroundStyle(v2Snow).lineLimit(1).minimumScaleFactor(0.6).frame(height: 92).frame(width: 86).offset(y: 3).padding(.leading, 8)
            Ink(":", 41, nightTint(0xFF556D95), 900, 65, center: true).frame(width: 21).offset(y: 13)
            Text("\(d.them)").font(.system(size: 73, weight: .black)).foregroundStyle(v2Snow).lineLimit(1).minimumScaleFactor(0.6).frame(height: 92).frame(width: 86).offset(y: 3).padding(.trailing, 8)
            side(false)
        }
        .frame(minHeight: 129)
        HStack(spacing: 8) {
            ForEach(0..<3, id: \.self) { i in
                let scores = d.scores
                let active = i == scores.count && !d.ended
                let score: [Int]? = active ? [Int(d.us), Int(d.them)] : scores[safe: i]
                VStack(spacing: 0) {
                    Ink(gameName(i + 1) + (active ? " · 進行中".tr : ""), 11.52, v2Steel)
                    Ink(score.map { "\($0[0]) : \($0[1])" } ?? "— : —", 21,
                        active || score == nil ? v2Snow : score![0] > score![1] ? v2Mint : v2Coral, 900, 26)
                }
                .frame(maxWidth: .infinity, minHeight: 63)
                .background(Paper.round(13).fill(courtDark)).overlay(Paper.round(13).stroke(active ? v2Amber : v2Track, lineWidth: 1.14))
            }
        }
        .padding(.top, 9.5)
    }

    private func side(_ ours: Bool) -> some View {
        VStack(spacing: 0) {
            Ink(ours ? "你 ＋ 小芬" : "阿凱 ＋ 美玲", 16, v2Snow, 800, 21.5, center: true)
            Ink(ours ? "我方" : "對方", 13, v2Slate, 800, 21.5)
            if d.servingLeft == ours && !d.ended {
                Ink("🏸 " + ballName(d.server) + "發球 · ".tr + (d.even ? "右區".tr : "左區".tr), 13, v2Amber, 900, 21.5, center: true)
            }
        }
        .frame(maxWidth: .infinity)
    }
}

private struct Court: View {
    let d: BallSimulation
    var body: some View {
        GeometryReader { geo in
            let w = geo.size.width
            ZStack(alignment: .topLeading) {
                Canvas { ctx, size in
                    for x in [0.18, 0.5, 0.82] {
                        var l = Path(); l.move(to: CGPoint(x: size.width * x, y: 0)); l.addLine(to: CGPoint(x: size.width * x, y: size.height))
                        ctx.stroke(l, with: .color(v2Snow.opacity(0.68)), lineWidth: x == 0.5 ? 3 : 1.5)
                    }
                    var m = Path(); m.move(to: CGPoint(x: 0, y: size.height / 2)); m.addLine(to: CGPoint(x: size.width, y: size.height / 2))
                    ctx.stroke(m, with: .color(v2Snow.opacity(0.68)), lineWidth: 1.5)
                }
                ForEach(Array((v2Ints(d.left) + v2Ints(d.right)).enumerated()), id: \.offset) { i, id32 in
                    let id = Int(id32)
                    let server = id32 == d.server && !d.ended
                    let y: CGFloat = i % 2 == 0 ? 33 : 99
                    ZStack(alignment: .top) {
                        if server { Ink("🏸", 13) }
                        VStack(spacing: 0) {
                            Circle().fill(ballColors[id]).overlay(Circle().stroke(courtDark, lineWidth: 2))
                                .overlay(Ink(String(ballName(id).suffix(1)), 14, v2Snow, 900))
                                .padding(3).frame(width: 44, height: 44)
                                .overlay(server || id == 2 ? Circle().stroke(v2Amber, lineWidth: 3) : nil)
                            Ink(ballName(id), 11.52)
                        }
                        .offset(y: server ? 13 : 5)
                    }
                    .frame(width: 64, height: 79, alignment: .top)
                    .offset(x: w * (i < 2 ? 0.274 : 0.726) - 32, y: y - 30)
                }
            }
        }
        .frame(height: 150)
        .background(Paper.round(8).fill(LinearGradient(colors: [nightTint(0xFF1D593B), nightTint(0xFF16432D)], startPoint: .top, endPoint: .bottom)))
        .overlay(Paper.round(8).stroke(v2Snow.opacity(0.75), lineWidth: 2.3))
        .clipped()
    }
}

private struct BallValue: View {
    let n: Int
    let suffix: String
    var size: CGFloat = 32
    var body: some View {
        HStack(alignment: .lastTextBaseline, spacing: 3) { Ink("\(n)", size, v2Snow, 900, 43); Ink(suffix, 16, v2Steel, 800, 32) }
    }
}

private struct BallSolo: View {
    let d: BallSimulation
    let hr: Int
    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            ForEach(0..<2, id: \.self) { i in
                NightCard(height: 147, pad: 14, top: 15) {
                    Ink(i == 0 ? "🏸 我的得分" : "🏆 今晚勝場", 14, v2Slate, 900, 21)
                    BallValue(n: i == 0 ? d.pts[2] : d.w2, suffix: i == 0 ? "分" : "勝").padding(.top, 4)
                    Meter(fraction: i == 0 ? Double(d.pts[2]) / 25 : Double(d.w2) / 4, color: i == 0 ? v2Amber : v2Mint).padding(.top, 4)
                    Ink(i == 0 ? "今晚共打 3 局 · 殺球得分 5" : "2 勝 1 敗 · 連勝 1 場", 12.32, v2Steel, 700, 17.6).padding(.top, 4)
                }
            }
        }
        HStack(alignment: .top, spacing: 10) {
            ForEach(0..<2, id: \.self) { i in
                NightCard(height: 151, pad: 14, top: 15) {
                    HStack {
                        Ink(i == 0 ? "❤️ 心率" : "🔥 消耗熱量", 14, v2Slate, 900, 22).frame(maxWidth: .infinity, alignment: .leading)
                        let color = i == 0 ? v2Orange : v2Amber
                        Ink(i == 0 ? "Z4 乳酸" : "估算", 11.52, color, 900, 20).padding(.horizontal, 8).background(Capsule().fill(color.opacity(0.2))).fixedSize()
                    }
                    if i == 0 {
                        BallValue(n: hr, suffix: "bpm").padding(.top, 3)
                        ZStack(alignment: .topLeading) {
                            HStack(spacing: 3) { ForEach(Array([v2Cyan, v2Mint, v2Amber, v2Orange, v2Coral].enumerated()), id: \.offset) { Capsule().fill($1.opacity(0.32)).frame(height: 9) } }.padding(.top, 4)
                            Ink("▼", 12, v2Snow, 800, 14).offset(x: 96, y: -4)
                        }
                        Ink("最高 171 · 手錶心率 · 局間休息降到 118", 12.32, v2Steel, 700, 17.6).padding(.top, 4)
                    } else {
                        HStack(spacing: 10) {
                            ZStack {
                                Circle().stroke(v2Track, lineWidth: 7).frame(width: 42, height: 42)
                                Circle().trim(from: 0, to: 0.65).stroke(v2Orange, style: StrokeStyle(lineWidth: 7, lineCap: .round)).rotationEffect(.degrees(-90)).frame(width: 42, height: 42)
                            }
                            .frame(width: 52, height: 52)
                            VStack(alignment: .leading, spacing: 0) {
                                BallValue(n: Int(d.kcal), suffix: "kcal", size: 30).fixedSize()
                                Ink("目標 750 · 65%", 12.32, v2Steel, 700, 17.6)
                            }
                        }
                        .padding(.top, 3)
                        Ink("打完自動記進飲食與記錄", 12.32, v2Steel, 700).padding(.top, 2)
                    }
                }
            }
        }
        .padding(.top, 10)
        NightCard(height: 175) {
            NightTitle(title: "📈 近六週勝場", sub: "每週三羽球團")
            HStack(alignment: .bottom, spacing: 9) {
                ForEach(Array([2, 3, 1, 3, 2, 2].enumerated()), id: \.offset) { i, n in
                    VStack(spacing: 0) {
                        Ink("\(n) " + "勝".tr, 16, v2Snow, 900)
                        UnevenRoundedRectangle(topLeadingRadius: 9, bottomLeadingRadius: 3, bottomTrailingRadius: 3, topTrailingRadius: 9).fill(ballGold).frame(height: CGFloat(n * 18 + 6))
                        Ink(["11/12", "11/19", "11/26", "12/03", "12/10", "今晚"][i], 12, v2Steel).padding(.top, 6)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            .frame(height: 117)
        }
        .padding(.top, 11)
    }
}

private struct BallTeam: View {
    let d: BallSimulation
    var body: some View {
        let pts = d.pts
        NightCard(height: 1087) {
            NightTitle(title: "🏆 全組排行", sub: "今晚勝場 · 個人得分")
            ForEach(Array(v2Ints(d.ranking).enumerated()), id: \.offset) { i, id32 in
                let id = Int(id32), wins = Int(d.wins(id: id32)), losses = Int(d.losses(id: id32))
                VStack(alignment: .leading, spacing: 0) {
                    if i != 0 { Rectangle().fill(v2Track).frame(height: 1) }
                    HStack(spacing: 0) {
                        Ink("\(i + 1)", 20, id == 2 ? v2Amber : v2Steel, 900, center: true).frame(width: 26).offset(x: -3)
                        Circle().fill(ballColors[id]).frame(width: 38, height: 38).overlay(Ink(String(ballName(id).suffix(1)), 16)).padding(.leading, 3)
                        VStack(alignment: .leading, spacing: 0) {
                            Ink(ballName(id), 16)
                            Ink("%d 勝 %d 敗 · 勝率 %d%%".tr.v2Format("\(wins)", "\(losses)", "\(Int((100.0 * Double(wins) / Double(max(1, wins + losses))).rounded()))"), 11.52, v2Steel, 700)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading).padding(.leading, 9)
                        VStack(alignment: .trailing, spacing: 0) { Ink("\(pts[id])", 21, v2Snow, 900); Ink("個人得分", 11.52, v2Steel) }
                    }
                    .padding(.top, 10.5)
                    HStack(spacing: 0) {
                        Meter(fraction: Double(pts[id]) / 20, color: ballColors[id])
                        Ink("\(wins)", 19, v2Cyan, 900).padding(.leading, 57)
                        Ink("勝場", 11.52, v2Steel).padding(.leading, 4)
                    }
                    .padding(.leading, 29).padding(.top, 6)
                }
                .frame(minHeight: i == 10 ? 85 : 94, alignment: .top)
            }
            .padding(.top, 5)
        }
        let p = d.poolIds.map(ballName)
        NightCard(height: 429) {
            NightTitle(title: "🔄 雙打搭檔輪替", sub: "11 人出席 · 2 面場地")
            ForEach(0..<2, id: \.self) { i in
                if i == 1 { Rectangle().fill(v2Track).frame(height: 1).padding(.vertical, 11) }
                HStack(spacing: 10) {
                    VStack(spacing: 0) { Ink("\(3 + i)", 19, v2Amber, 900); Ink("號場", 11.52, v2Steel) }
                        .frame(width: 52, height: 62).background(Paper.round(12).fill(courtDark)).overlay(Paper.round(12).stroke(v2Track, lineWidth: 1))
                    VStack(alignment: .leading, spacing: 0) {
                        Ink(i == 0 ? "你 ＋ 小芬　vs　阿凱 ＋ 美玲" : p[0] + " ＋ " + p[1] + "　vs　" + p[2] + " ＋ " + p[3], 16)
                        Ink(i == 0 ? gameName(Int(d.game)) + " \(d.us) : \(d.them) · " + (d.ended ? "已結束".tr : ballName(d.server) + "發球".tr)
                            : "第 1 局 19 : 16 · ".tr + p[0] + "發球".tr, 13.12, v2Steel)
                    }
                }
            }
            .padding(.top, 12)
            Ink("出席輪替：8 人上場、3 人休息，休息的人下一輪優先上場；搭檔重配時大D 避開剛配過的組合，大家都配得到。", 13.12, v2Steel, 400, 21).padding(.horizontal, 2).padding(.top, 15)
            HStack(spacing: 8) { chip(p[4] + " · 休息中".tr); chip(p[5] + " · 休息中".tr) }.padding(.top, 11)
            chip(p[6] + " · 休息中".tr).padding(.top, 7)
            chip("下一輪：%s、%s上場".tr.v2Format(p[4], p[5]), rest: false).padding(.top, 7)
        }
        .padding(.top, 11)
    }

    private func chip(_ label: String, rest: Bool = true) -> some View {
        HStack(spacing: 6) { Circle().fill(rest ? v2Amber : v2Mint).frame(width: 9, height: 9); Ink(label, 14, v2Ice, 900) }
            .padding(.horizontal, 13).frame(minHeight: 37).background(Capsule().fill(courtDark)).overlay(Capsule().stroke(v2Track, lineWidth: 1))
    }
}
