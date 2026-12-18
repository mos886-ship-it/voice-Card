import SwiftUI
import TalkCore

/// 高爾夫記分卡（照 Android `V2Golf.kt`、`V2GolfSolo.kt`、`V2GolfTeam.kt`）：桿數、排行、團體賽全由 talkcore `GolfSimulation` 算。

private var grass: Color { nightTint(0xFF0D1F14) }
private var turf: Color { nightTint(0xFF24513A) }
private var leaf: Color { nightTint(0xFF8FB79E) }
private var deepGrass: Color { nightTint(0xFF14301F) }
private var courtDark: Color { nightTint(0xFF0C1628) }
private var flights: [Color] { [v2Cyan, v2Amber, v2Mint, nightTint(0xFFFF9B9B)] }
private var shades: [Color] {
    let all: [UInt32] = [0xFF2E7D5B, 0xFF17779E, 0xFFB8860B, 0xFF525D6E, 0xFFC62F3B, 0xFFC62F3B, 0xFF5B4A8A, 0xFF2A9BC4, 0xFFE8A33D, 0xFF7A5A06, 0xFF33465F]
    return [1, 7, 3, 6, 0, 2, 1, 4, 4, 6, 8, 9, 3, 7, 1, 4].map { nightTint(all[$0]) }
}
private let G = GolfSimulation.companion
private func holeName(_ n: Int) -> String { "第 %d 洞".tr.v2Format("\(n)") }
private func fmt(_ n: Int32) -> String { G.format(n: n) }
private func groupName(_ i: Int) -> String { String(Array("ABCD")[i]) + " 組".tr }
private func tee(_ i: Int) -> String { G.tees[i] + " 開球".tr }
private var pars: [Int] { v2Ints(G.pars).map(Int.init) }

private extension GolfSimulation {
    var sc: [Int] { v2Ints(scores).map(Int.init) }
    func lastHole() -> String {
        let s = sc, n = s.last ?? 0
        let diff = n - pars[s.count - 1]
        let label = diff <= -2 ? "老鷹！" : diff == -1 ? "博蒂！" : diff == 0 ? "標準桿" : diff == 1 ? "柏忌" : diff == 2 ? "雙柏忌" : fmt(Int32(diff))
        return finished
            ? "🏁 第 18 洞 %d 桿（%s），18 洞完成！總桿 %s、淨桿 %s，記分卡已送組長小芬互核，戰績貼上球隊佈告欄。".tr.v2Format("\(n)", label.tr, fmt(relative), fmt(net))
            : "✓ 第 %d 洞 %d 桿（%s）已記錄，小組與總排行即時更新；下一洞第 %d 洞 Par %d。".tr.v2Format("\(s.count)", "\(n)", label.tr, "\(hole)", "\(par)")
    }
}

private struct GolfNote: View {
    let text: String
    var body: some View { Ink(text, 12.62, v2Steel, 400, 21).padding(.horizontal, 2) }
}

struct GolfBody: View {
    let group: Bool
    var still = false
    let open: (String) -> Void
    @State private var d = V2AppleKt.golfSimulation()
    @State private var elapsed = 5904
    @State private var dist: Int32?
    @State private var status = "你在 B 組，前面 7 洞 +4；這一洞 Par 4，記完自動跳下一洞，不用翻紙卡。"
    @State private var solo = "淨桿暫居全體第 7，B 組團體賽第 2；後九洞守住柏忌以內就有機會上頒獎台。"
    @State private var team = "A 組領先團體賽，B 組差 4 桿；全體預計 11:30 前打完，12:00 會館餐敘頒獎。"
    private let tick = Timer.publish(every: 1, on: .main, in: .common).autoconnect()

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                NightHead(title: "⛳ 高爾夫記分卡", live: d.finished ? "已完成" : holeName(Int(d.hole)), red: true, compact: true) { open("back") }
                if group {
                    GolfTeam(d: d, elapsed: elapsed) { d = d.withSelected(team: Int32($0)) }.padding(.top, 13)
                    NightActions(labels: ["🔔 私下提醒慢組", "📣 語音廣播", "🧾 費用分攤"], subs: ["只找組長", "全體 16 人", "果嶺費＋餐敘"], status: team, group: true) { i in
                        team = ["✓ 已私下提醒 D 組組長大維加快節奏（落後 14 分鐘），並建議第 7 洞讓後組先開球；其他 15 人完全不收到，大群組不點名。",
                                "📣 已語音廣播全體 16 人：「12:00 會館餐敘頒獎，打完先到會館淋浴更衣，記分卡交組長互核。」",
                                "🧾 每人 NT$3,200（果嶺費＋球車 NT$2,600＋餐敘 NT$600），11／16 人已繳；一桿進洞池 NT$16,000 另計，沒進洞滾入下個月。未繳的大D 私下提醒。"][i]
                    }
                } else {
                    HoleCard(d: d, dist: dist ?? d.distance, status: status, update: { d = $0 }) {
                        if d.finished { status = "✓ 戰績已貼上同學高爾夫球隊佈告欄；12:00 會館餐敘頒獎，差點今晚更新。"; return }
                        d = d.record(); dist = nil
                        status = d.lastHole()
                        if d.finished { solo = "本場完成：淨桿 %s，等其他小組打完一起頒獎；大D 已把記分卡與照片整理進記錄。".tr.v2Format(fmt(d.net)) }
                    }
                    .padding(.top, 13)
                    GolfSolo(d: d)
                    NightActions(labels: ["🎙 語音記桿", "👥 看小組排行", "⏹ 結束本場"], subs: ["說「這洞 5 桿 2 推」", "切到群組數據", "產生戰績摘要"], status: solo, group: true, warning: true) { i in
                        switch i {
                        case 0:
                            solo = d.finished ? "🎙 大D 聽到了：「今天打完了，餐敘見。」已播給 B 組同組球友。"
                                : "🎙 大D 聽到了：「第 %d 洞 %d 桿 %d 推。」已先填好，按「記錄這一洞」確認就好，不用脫手套打字。".tr.v2Format("\(d.hole)", "\(d.strokes)", "\(d.putts)")
                        case 1: open("golfgroup")
                        default:
                            solo = d.finished ? "✓ 戰績摘要已產生：總桿 %s、淨桿 %s、推桿 %d，已貼上球隊佈告欄並同步進記錄。".tr.v2Format(fmt(d.relative), fmt(d.net), "\(d.puttsTotal)")
                                : "還剩 %d 洞沒打完；中途結束會標記未完賽、團體賽改取同組其他 3 人，要結束先跟組長小芬說一聲。".tr.v2Format("\(18 - d.sc.count)")
                        }
                    }
                }
            }
            .padding(.horizontal, 16).padding(.top, 16).padding(.bottom, 22)
        }
        .background(
            ZStack {
                LinearGradient(colors: [nightTint(0xFF0B1D12), nightTint(0xFF07130C), nightTint(0xFF0A1A10)], startPoint: .top, endPoint: .bottom)
                RadialGradient(colors: [nightTint(0xFF1E4A2E), .clear], center: UnitPoint(x: 0.5, y: -0.1), startRadius: 0, endRadius: 320)
            }
            .ignoresSafeArea()
        )
        .accessibilityIdentifier(group ? "golfgroupBody" : "golfBody")
        .onReceive(tick) { _ in
            guard !still else { return }
            elapsed += 1
            if !d.finished && elapsed % 4 == 0 { dist = min(max((dist ?? d.distance) + Int32.random(in: -3...3), 40), d.yards) }
        }
    }
}

private struct HoleCard: View {
    let d: GolfSimulation
    let dist: Int32
    let status: String
    let update: (GolfSimulation) -> Void
    let record: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .lastTextBaseline, spacing: 10) {
                Ink(d.finished ? "18 洞完成" : holeName(Int(d.hole)), 32, v2Snow, 900, 36)
                Ink(d.finished ? "記分卡已送出 · 組長互核中" : "Par %d · %d 碼 · 差點指數 %d".tr.v2Format("\(d.par)", "\(d.yards)", "\(d.index)"), 13.6, leaf, 900, 23)
            }
            .frame(minHeight: 36)
            VStack(alignment: .trailing, spacing: 0) {
                Ink(d.finished ? "—" : "%d 碼".tr.v2Format("\(dist)"), 24, v2Mint, 900, 30)
                Ink("距果嶺中心 · GPS", 11.52, leaf, 900, 23)
            }
            .frame(maxWidth: .infinity, alignment: .trailing)
            HStack(spacing: 10) {
                ForEach(0..<2, id: \.self) { i in
                    let title = ["這一洞桿數", "推桿數"][i]
                    VStack(spacing: 4) {
                        Ink(title, 13, leaf, 900, 22)
                        HStack(spacing: 0) {
                            step(title, "−", i, -1)
                            Ink("\(i == 0 ? d.strokes : d.putts)", 36, v2Snow, 900, 46, center: true).frame(maxWidth: .infinity)
                            step(title, "＋", i, 1)
                        }
                    }
                    .padding(.horizontal, 9).frame(maxWidth: .infinity, minHeight: 97)
                    .background(Paper.round(15).fill(grass)).overlay(Paper.round(15).stroke(turf, lineWidth: 1.14))
                }
            }
            .padding(.top, 3)
            HStack(spacing: 10) {
                ForEach(0..<2, id: \.self) { i in
                    let label = ["開球上球道", "標準桿上果嶺"][i]
                    let on = i == 0 ? d.fairway : d.gir
                    Button {
                        if !d.finished { update(i == 0 ? d.withFairway(on: !on) : d.withGir(on: !on)) }
                    } label: {
                        VStack(spacing: 0) {
                            Ink(label, 15, on ? v2Snow : leaf, 900)
                            Ink(i == 0 ? "Fairway Hit" : "GIR", 11.52, on ? v2Snow : leaf.opacity(0.85))
                        }
                        .frame(maxWidth: .infinity, minHeight: 59)
                        .background(Paper.round(13).fill(on ? nightTint(0xFF1E5B3A) : grass)).overlay(Paper.round(13).stroke(on ? v2Mint : nightTint(0xFF2E6B4A), lineWidth: 1))
                    }
                    .buttonStyle(.plain).accessibilityIdentifier(label)
                }
            }
            .padding(.top, 10)
            let label = d.finished ? "✓ 本場已記錄完成" : "✓ 記錄這一洞"
            Button(action: record) {
                VStack(spacing: 0) {
                    Ink(label, 17, nightTint(0xFF06281A), 900)
                    Ink(d.finished ? "戰績貼上球隊佈告欄，餐敘頒獎" : "同組組長互核，成績即時進小組與總排行", 11.52, nightTint(0xFF06281A))
                }
                .frame(maxWidth: .infinity, minHeight: 68)
                .background(Paper.round(16).fill(LinearGradient(colors: [v2Mint, nightTint(0xFF2E9E6B)], startPoint: .top, endPoint: .bottom)))
            }
            .buttonStyle(.plain).padding(.top, 11.5).accessibilityIdentifier(label)
            Ink(status, 14.4, nightTint(0xFF9FD8B4), 800, 23).padding(.horizontal, 2).padding(.top, 12)
        }
        .padding(.horizontal, 14.86).padding(.top, 14.86).padding(.bottom, 14)
        .frame(maxWidth: .infinity, minHeight: 440, alignment: .topLeading)
        .background(Paper.round(18).fill(v2Night)).overlay(Paper.round(18).stroke(nightTint(0xFF24365A), lineWidth: 1.14))
    }

    private func step(_ title: String, _ sign: String, _ i: Int, _ n: Int32) -> some View {
        Button { update(d.change(stroke: i == 0, delta: n)) } label: {
            Ink(sign, 21.6, v2Snow, 900).frame(width: 44, height: 44).background(Circle().fill(deepGrass)).overlay(Circle().stroke(nightTint(0xFF2E6B4A), lineWidth: 1))
        }
        .buttonStyle(.plain).accessibilityIdentifier(title + sign)
    }
}

private struct GolfSolo: View {
    let d: GolfSimulation
    var body: some View {
        let s = d.sc
        let colors = [v2Mint, v2Amber, v2Cyan, v2Orange]
        let values = ["\(d.gross)", fmt(d.net), "\(d.hitRate)", "\(d.puttsTotal)"]
        let bars = [Double(s.count) / 18, 0.62, Double(d.hitRate) / 100, Double(d.puttsTotal) / 36]
        let rank = (v2Ints(d.ranking).firstIndex(of: 5) ?? 0) + 1
        let info = ["%s · 已打 %d 洞 · 差點 18".tr.v2Format(fmt(d.relative), "\(s.count)"),
                    "全體 16 人暫居 第 %d · Stableford %d 分".tr.v2Format("\(rank)", "\(d.stable)"),
                    "%d 個 Par 4／5 開球中 %d 次上球道".tr.v2Format("\(d.chances)", "\(d.hits)"),
                    "平均 %s 推／洞 · GIR %d／%d".tr.v2Format(v2F(Double(d.puttsTotal) / Double(max(1, s.count)), 2), "\(d.greens)", "\(s.count)")]
        ForEach(0..<2, id: \.self) { r in
            HStack(alignment: .top, spacing: 10) {
                ForEach(0..<2, id: \.self) { c in
                    let i = r * 2 + c
                    NightCard(height: 146, pad: 14, top: 15) {
                        Ink(["⛳ 我的總桿", "🏆 淨桿成績", "🎯 上球道率", "🕳 推桿"][i], 14, v2Slate, 900, 21)
                        HStack(alignment: .lastTextBaseline, spacing: 3) { Ink(values[i], 33, v2Snow, 900, 43); Ink(["桿", "淨桿", "%", "推"][i], 16, v2Steel, 800, 32) }.padding(.top, 4)
                        Meter(fraction: bars[i], color: colors[i]).padding(.top, 4)
                        Ink(info[i], 12.32, v2Steel, 700, 17.6).padding(.top, 4)
                    }
                }
            }
            .padding(.top, r == 0 ? 10.5 : 9.5)
        }
        NightCard(height: 282) {
            NightTitle(title: "📋 我的記分卡", sub: "藍底標準桿 · 綠框博蒂 · 黃字柏忌")
            ForEach(0..<2, id: \.self) { r in
                let part = Array(s.dropFirst(r * 9).prefix(9))
                HStack {
                    Ink(r == 0 ? "前九洞 OUT" : "後九洞 IN", 12, leaf, 900, 20).frame(maxWidth: .infinity, alignment: .leading)
                    Ink(part.isEmpty ? "尚未開始" : "%d 桿 · %d 洞".tr.v2Format("\(part.reduce(0, +))", "\(part.count)"), 12, v2Snow, 800, 20)
                }
                .padding(.top, 11.5)
                HStack(spacing: 4) {
                    ForEach(0..<9, id: \.self) { c in
                        let i = r * 9 + c, par = pars[i]
                        let n = part[safe: c]
                        let active = i == s.count
                        let color: Color = active ? v2Amber : n == nil ? turf : n! < par ? v2Mint : n! == par ? v2Snow : n! == par + 1 ? v2Amber : nightTint(0xFFFF9B9B)
                        VStack(spacing: 0) {
                            Ink("%d 洞".tr.v2Format("\(i + 1)"), 9.4, leaf, 900, 13)
                            Ink("Par \(par)", 9, leaf.opacity(0.66), 800, 12)
                            Ink(n.map(String.init) ?? (active ? "▶" : "—"), 16, color, 900, 20)
                        }
                        .frame(maxWidth: .infinity, minHeight: 56)
                        .background(Paper.round(8).fill(grass)).overlay(Paper.round(8).stroke(active || (n != nil && n! < par) ? color : turf, lineWidth: active ? 2 : 1))
                    }
                }
                .padding(.top, 8)
            }
            HStack(spacing: 0) {
                ForEach(Array(["博蒂以下", "標準桿", "柏忌", "雙柏忌以上"].enumerated()), id: \.offset) { i, label in
                    RoundedRectangle(cornerRadius: 3).fill([v2Mint, v2Snow, v2Amber, nightTint(0xFFFF9B9B)][i]).frame(width: 10, height: 10).padding(.leading, i > 0 ? 13 : 0)
                    Ink(label, 11.52, leaf, 800, 20).padding(.leading, 5)
                }
            }
            .padding(.top, 11)
        }
        .padding(.top, 11)
        NightCard(height: 228) {
            NightTitle(title: "📈 近五場總桿", sub: "月例賽 · 18 洞")
            HStack(alignment: .bottom, spacing: 9) {
                ForEach(Array([94, 92, 95, 90, 91].enumerated()), id: \.offset) { i, n in
                    VStack(spacing: 0) {
                        Ink("\(n)", 16, v2Snow, 900)
                        UnevenRoundedRectangle(topLeadingRadius: 9, bottomLeadingRadius: 3, bottomTrailingRadius: 3, topTrailingRadius: 9)
                            .fill(LinearGradient(colors: [v2Mint, nightTint(0xFF2E7D5B)], startPoint: .top, endPoint: .bottom)).frame(height: CGFloat((104 - n) * 5))
                        Ink("%d月".tr.v2Format("\(7 + i)"), 12, v2Steel).padding(.top, 6)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            .frame(height: 117)
            GolfNote(text: "差點依近五場自動調整；這場打完，大D 把記分卡貼上球隊佈告欄並更新差點。").padding(.top, 12)
        }
        .padding(.top, 11)
    }
}

private struct GolfTeam: View {
    let d: GolfSimulation
    let elapsed: Int
    let choose: (Int) -> Void
    var body: some View {
        flightsCard
        ranks(team: true).padding(.top, 11)
        ranks(team: false).padding(.top, 11)
        NightCard(height: 243) {
            NightTitle(title: "⏱ 各組節奏", sub: "目標每洞 13 分鐘")
            ForEach(Array(v2Ints(G.pace).enumerated()), id: \.offset) { i, n in
                HStack(spacing: 0) {
                    Ink(groupName(i), 13.12, i == 1 ? v2Amber : v2Ice, 800, 23).frame(width: 74, alignment: .leading)
                    GeometryReader { geo in
                        ZStack(alignment: .leading) {
                            Paper.round(6).fill(courtDark)
                            Paper.round(6).fill(n >= 12 ? v2Coral : n >= 8 ? v2Amber : v2Mint).frame(width: geo.size.width * CGFloat(n) / 16)
                        }
                    }
                    .frame(height: 17)
                    Ink("第 %d 洞 · 慢 %d 分".tr.v2Format("\(d.current(team: Int32(i)))", "\(n)"), 13.12, v2Snow, 900, center: true).frame(width: 116).padding(.leading, 10)
                }
                .padding(.top, 10)
            }
            GolfNote(text: "D 組落後節奏 14 分鐘，大D 已私下提醒 D 組組長加快——不在大群組公開點名。").padding(.top, 12)
        }
        .padding(.top, 11)
        NightCard(height: 260) {
            NightTitle(title: "🎁 特別獎", sub: "賽後餐敘頒獎")
            award("🎯", "最近洞獎 · 第 6 洞 Par 3", "目前領先：小芬（B 組）", "1.8 m", "距洞口")
            award("🚀", "最遠開球獎 · 第 9 洞", "A 組已開球，B、C、D 組待挑戰", "268 碼", "建宏（A 組）")
            award("💰", "一桿進洞獎金池", "每人 NT$1,000 · 沒人進洞滾入下個月", "NT$16,000", "累積中", 73)
        }
        .padding(.top, 11)
        NightCard(height: 237) {
            NightTitle(title: "🧾 費用分攤", sub: "果嶺費＋球車＋餐敘")
            award("💳", "每人 NT$3,200", "已繳 11／16 人 · 建宏先墊", "NT$51,200", "全體總額")
            award("🏆", "一桿進洞獎金池另計", "每人 NT$1,000 · 沒人進洞滾入下個月", "NT$16,000", "累積中", 82)
            Ink("未繳的 5 人大D 只私下提醒，不在球隊群組公開點名。", 12.32, v2Steel, 400, 21).padding(.horizontal, 2).padding(.top, 12)
        }
        .padding(.top, 11)
    }

    private var flightsCard: some View {
        NightCard(height: 645, pad: 15, top: 13) {
            Ink("同學高爾夫球隊 · 月例賽", 15.68, v2Snow, 800, 26)
            HStack {
                Ink("青山球場 18 洞 · Par 72", 12.8, v2Slate, 700, 23).frame(maxWidth: .infinity, alignment: .leading)
                Ink("已打 %d:%02d:%02d".tr.replacingOccurrences(of: "%02d", with: "%s").v2Format("\(elapsed / 3600)", String(format: "%02d", elapsed / 60 % 60), String(format: "%02d", elapsed % 60)), 13.76, v2Cyan, 900, 23)
            }
            .padding(.top, 8)
            GolfNote(text: "大群組 16 人分 4 小組，每組 4 人、每 8 分鐘一組開球；團體賽每組取最佳 3 人成績。點任一小組看它的成員與進度。").padding(.top, 7.5)
            ForEach(0..<2, id: \.self) { r in
                HStack(alignment: .top, spacing: 10) {
                    ForEach(0..<2, id: \.self) { c in flight(r * 2 + c, tall: r == 0) }
                }
                .padding(.top, r == 0 ? 9 : 10)
            }
            let team = Int(d.selected)
            HStack(spacing: 7) { chip(team, -1); chip(team, 0) }.padding(.top, 10)
            HStack(spacing: 7) { chip(team, 1); chip(team, 2) }.padding(.top, 7)
            chip(team, 3).padding(.top, 7)
        }
    }

    private func flight(_ i: Int, tall: Bool) -> some View {
        let active = Int(d.selected) == i
        let t = Int32(i)
        return Button { choose(i) } label: {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 6) {
                    Circle().fill(flights[i]).frame(width: 11, height: 11)
                    Ink(groupName(i) + (i == 1 ? " · 你這組".tr : ""), 16, v2Snow, 900, 24).frame(maxWidth: .infinity, alignment: .leading)
                    if i != 1 { Ink(tee(i), 11.52, leaf).fixedSize() }
                }
                if i == 1 { Ink(tee(i), 11.52, leaf, 800, 22).frame(maxWidth: .infinity, alignment: .trailing) }
                HStack(alignment: .top, spacing: 6) {
                    Ink(fmt(d.teamScore(team: t)), 24, v2Snow, 900, 31)
                    Ink("團體（最佳 3 人）", 11.2, leaf, 800, 19).padding(.top, 9)
                }
                .padding(.top, 5)
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Capsule().fill(deepGrass)
                        Capsule().fill(flights[i]).frame(width: geo.size.width * CGFloat(d.thru(team: t)) / 18)
                    }
                }
                .frame(height: 7).padding(.top, 7)
                Ink("打到第 %d 洞 · 已完成 %d 洞 · 組長 %s".tr.v2Format("\(d.current(team: t))", "\(d.thru(team: t))", d.players[i * 4].name), 11.52, leaf, 800, 17.6).padding(.top, 6)
            }
            .padding(.horizontal, 13).frame(maxWidth: .infinity, minHeight: tall ? 179 : 158)
            .background(Paper.round(15).fill(active ? deepGrass : grass)).overlay(Paper.round(15).stroke(active ? flights[i] : turf, lineWidth: active ? 2 : 1))
        }
        .buttonStyle(.plain).accessibilityIdentifier("golfFlight\(i)")
    }

    private func chip(_ team: Int, _ n: Int) -> some View {
        let id = team * 4 + n
        let color: Color = n < 0 ? flights[team] : id == 5 ? v2Amber : turf
        return HStack(spacing: 6) {
            if n < 0 { Ink(groupName(team) + "成員".tr, 13.5, nightTint(0xFFDCEFE2)) } else {
                let p = d.players[id]
                Circle().fill(shades[id]).frame(width: 9, height: 9)
                Ink(p.name, 13.5, id == 5 ? v2Amber : nightTint(0xFFDCEFE2))
                Ink("%s · 差點 %d".tr.v2Format(fmt(p.toPar), "\(p.handicap)"), 11.2, leaf)
            }
        }
        .padding(.horizontal, 13).frame(minHeight: 37).background(Capsule().fill(grass)).overlay(Capsule().stroke(color, lineWidth: 1))
    }

    private func ranks(team: Bool) -> some View {
        let ids = v2Ints(team ? d.teams : d.ranking).map(Int.init)
        let first = Int32(ids.first ?? 0)
        return NightCard(height: team ? 492 : 1714) {
            if team { NightTitle(title: "👥 小組團體賽", sub: "每組取最佳 3 人 · 相對標準桿") } else { NightTitle(title: "🏆 個人淨桿總排行", sub: "大群組 16 人 · 含差點") }
            ForEach(Array(ids.enumerated()), id: \.offset) { i, id in
                let g = team ? id : id / 4
                let me = team ? id == 1 : id == 5
                let p = d.players[id]
                let score = team ? d.teamScore(team: Int32(id)) : p.net
                let tall = me || !team
                VStack(alignment: .leading, spacing: 0) {
                    if i != 0 { Rectangle().fill(v2Track).frame(height: 1) }
                    HStack(spacing: 0) {
                        Ink("\(i + 1)", 20, me ? v2Amber : v2Steel, 900, center: true).frame(width: 26).offset(x: -3)
                        Circle().fill(team ? flights[g] : shades[id]).frame(width: 38, height: 38)
                            .overlay(Ink(team ? String(Array("ABCD")[g]) : String(p.name.suffix(1)), 16, team ? courtDark : v2Snow)).padding(.leading, 3)
                        VStack(alignment: .leading, spacing: 0) {
                            Ink(team ? groupName(g) : p.name, 16, v2Snow, 800, 21)
                            if tall { Ink(team ? "· 你這組" : "· " + groupName(g), 11.52, v2Amber, 800, 16) }
                            Ink(team ? d.players[(g * 4)..<(g * 4 + 4)].map { $0.name.tr }.joined(separator: "、")
                                : "總桿 %s · 差點 %d · 已打 %d 洞".tr.v2Format(fmt(p.toPar), "\(p.handicap)", "\(d.thru(team: Int32(g)))"), 11.52, v2Steel, 700, 17)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading).padding(.leading, 9)
                        VStack(alignment: .trailing, spacing: 0) { Ink(fmt(score), 21, v2Snow, 900); Ink(team ? "團體成績" : "淨桿", 11.52, v2Steel) }
                    }
                    .padding(.top, team ? 8 : 10)
                    HStack(spacing: 0) {
                        let ratio = team ? 1 - Double(score - d.teamScore(team: first)) * 0.06 : 1 - Double(score + 5) * 0.09
                        Meter(fraction: max(0.06, ratio), color: flights[g])
                        Ink(team ? holeName(Int(d.current(team: Int32(g)))) : groupName(g), 19, v2Cyan, 900).padding(.leading, 9)
                        Ink(team ? "進行中" : tee(g), 11.52, v2Steel).padding(.leading, 4)
                    }
                    .padding(.leading, 29).padding(.top, 6)
                }
                .frame(minHeight: (tall ? 103.8 : 94) - (i == ids.count - 1 ? 9 : 0), alignment: .top)
            }
            .padding(.top, 5)
            if team {
                Ink("各組開球時間不同、已打洞數不同，用相對標準桿比較才公平；第 4 人的成績不計團體，但個人淨桿照算。", 12.85, v2Steel, 400, 21).padding(.horizontal, 2).padding(.top, 8)
            }
        }
    }

    @ViewBuilder private func award(_ icon: String, _ title: String, _ detail: String, _ amount: String, _ sub: String, _ height: CGFloat = 65) -> some View {
        HStack(spacing: 0) {
            Ink(icon, 21).frame(width: 37, alignment: .leading)
            VStack(alignment: .leading, spacing: 0) { Ink(title, 15.36, v2Snow, 800, 22); Ink(detail, 12.32, leaf, 700, 18) }.frame(maxWidth: .infinity, alignment: .leading)
            VStack(alignment: .trailing, spacing: 0) { Ink(amount, 17.6, v2Amber, 900); Ink(sub, 12.32, leaf) }.padding(.leading, 7)
        }
        .frame(minHeight: height)
        if height != 73 { Rectangle().fill(v2Track).frame(height: 1) }
    }
}
