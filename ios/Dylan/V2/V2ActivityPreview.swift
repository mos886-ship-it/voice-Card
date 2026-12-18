import SwiftUI
import TalkCore

/// 活動詳情樣本頁（照 Android `V2ActivityPreview.kt`）：七種活動樣本，資料來自 `v2_activities.json`（設計稿文字）。

private struct ActivitySampleData {
    let raw: [String: Any]
    func str(_ k: String) -> String { raw[k] as? String ?? "" }
    func names(_ k: String) -> [String] { raw[k] as? [String] ?? [] }
    func rows(_ k: String) -> [[Any]] { raw[k] as? [[Any]] ?? [] }
    func int(_ k: String) -> Int { (raw[k] as? NSNumber)?.intValue ?? 0 }
    func bool(_ k: String) -> Bool { (raw[k] as? NSNumber)?.boolValue ?? false }

    static let all: [ActivitySampleData] = {
        guard let url = Bundle.main.url(forResource: "v2_activities", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let list = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else { return [] }
        return list.map(ActivitySampleData.init)
    }()
}

private func smallTagColors(_ color: Color) -> (Color, Color) {
    switch color {
    case Paper.green: return (v2Tint(0xFFE2F0E8), Paper.green)
    case Paper.red: return (v2Tint(0xFFFFE6E6), Paper.red)
    case Paper.gold: return (v2Tint(0xFFF1E2BC), v2Tint(0xFF7A5A06))
    case Paper.navy: return (Paper.navy, Paper.card)
    default: return (v2Tint(0xFFE1F0F5), color)
    }
}

private struct SmallTag: View {
    let text: String
    var color: Color = Paper.blue
    var body: some View {
        let (bg, fg) = smallTagColors(color)
        V2Label(text, 12, fg, 900, 19.8).padding(.horizontal, 9).padding(.vertical, 2).background(Capsule().fill(bg)).fixedSize()
    }
}

private struct ActivityHeader: View {
    let text: String
    let tag: String
    var color: Color = Paper.blue
    var body: some View {
        HStack { V2Label(text, 16, Paper.navy, 800, 26.4).frame(maxWidth: .infinity, alignment: .leading); SmallTag(text: tag, color: color) }
    }
}

private struct Hairline: View {
    var body: some View { Rectangle().fill(Paper.line).frame(height: 1) }
}

private struct PreviewActions: View {
    let labels: [String]
    var dark = false
    var neutral = false
    let click: (Int) -> Void
    var body: some View {
        HStack(spacing: 9) {
            ForEach(Array(labels.enumerated()), id: \.offset) { i, text in
                let gold = i == 0 && !neutral, red = neutral && i == 2
                let bg = gold ? Paper.gold : dark ? Paper.navy : Paper.ground
                let line = gold ? Paper.gold : red ? Paper.red : dark ? v2Tint(0xFF3A4A68) : Paper.darkLine
                Button { click(i) } label: {
                    V2Label(text, 13.33, gold ? Paper.card : red ? Paper.red : dark ? v2Tint(0xFFC9D2E4) : Paper.second, 900, 20, align: .center)
                        .padding(11).frame(maxWidth: .infinity, maxHeight: .infinity).frame(minHeight: dark ? 44 : 46)
                        .background(Paper.round(12).fill(bg)).overlay(Paper.round(12).stroke(line, lineWidth: 1.14))
                }
                .buttonStyle(.plain).accessibilityIdentifier(text)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(.top, 12)
    }
}

struct ActivityBody: View {
    let back: () -> Void
    let open: (String) -> Void
    @State private var index = 0

    var body: some View {
        let data = ActivitySampleData.all
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                if let a = data[safe: index] {
                    HStack(spacing: 10) {
                        BackPill(label: "‹ 群組首頁", back: back)
                        V2Label("活動詳情", 21.6, Paper.navy, 800, 35.64, serif: true).frame(maxWidth: .infinity, alignment: .leading)
                        SmallTag(text: a.str("group"), color: Paper.gold)
                    }
                    .padding(.top, 6).padding(.bottom, 14)
                    V2Label("切換活動樣本範例——注意每場的發起群組都不同：樣本跟著活動走，任何群都能發起。", 14.08, Paper.muted, 400, 23.23, strong: ["活動樣本"])
                    let tabs = ["🍲 聚會", "🥾 登山", "🚴 騎乘", "🏸 羽球", "⛳ 高爾夫", "🍲 聚餐", "🏥 回診"]
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 5), count: 4), spacing: 5) {
                        ForEach(Array(tabs.enumerated()), id: \.offset) { i, text in
                            Button { index = i } label: {
                                V2Label(text, 14.72, index == i ? Paper.card : Paper.second, 900, 20).frame(maxWidth: .infinity, minHeight: 44)
                                    .background(Capsule().fill(index == i ? Paper.navy : .clear).shadow(radius: index == i ? 3 : 0))
                            }
                            .buttonStyle(.plain).accessibilityIdentifier(text)
                        }
                    }
                    .padding(6).background(Paper.round(22).fill(Paper.inset)).overlay(Paper.round(22).stroke(Paper.darkLine, lineWidth: 1.14))
                    .padding(.top, 8)
                    ActivityCards(a: a, index: index, open: open).id(index)
                }
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("activityBody")
    }
}

private struct ActivityCards: View {
    let a: ActivitySampleData
    let index: Int
    let open: (String) -> Void
    @State private var rsvp: Int
    @State private var done: [Int]
    @State private var paid: Bool
    @State private var reminder = false
    @State private var vote = -1
    @State private var details = false
    @State private var photoCount = 0
    @State private var host = -1

    init(a: ActivitySampleData, index: Int, open: @escaping (String) -> Void) {
        self.a = a; self.index = index; self.open = open
        let roster = ["going", "leave", "unreplied", "wait"].map { a.names($0) }
        _rsvp = State(initialValue: roster.firstIndex { $0.contains("你") } ?? -1)
        let checks = a.rows("check")
        _done = State(initialValue: checks.indices.filter { (checks[$0][2] as? NSNumber)?.boolValue ?? false })
        _paid = State(initialValue: a.bool("minePaid"))
    }

    var body: some View {
        let roster = ["going", "leave", "unreplied", "wait"].map { a.names($0) }
        let names = roster.enumerated().map { i, list in i == rsvp ? ["你"] + list.filter { $0 != "你" } : list.filter { $0 != "你" } }
        let checks = a.rows("check")
        let mine = checks.indices.filter { !done.contains($0) && (checks[$0][1] as? String ?? "").hasPrefix("你") }
        let other = checks.count - done.count - mine.count
        let price = a.int("costPer")
        var parts = [names[2].isEmpty ? "全員都回覆了".tr : "還沒回覆：".tr + names[2].joined(separator: "、") + "（我只會私下提醒，不公開點名）".tr,
                     mine.isEmpty ? "你要帶的都勾好了".tr : "你要帶的還沒勾：".tr + mine.map { checks[$0][0] as? String ?? "" }.joined(separator: "、")]
        if other > 0 { parts.append("清單還有 ".tr + "\(other)" + " 項等負責人確認".tr) }
        parts.append(paid ? "你的費用繳好了".tr : "費用你還沒繳（NT$".tr + "\(price)）")
        let summary = parts.joined(separator: "；") + "。"
        let frame = [Paper.blueFrame, Paper.greenFrame, Paper.goldFrame, Paper.redFrame, Paper.greenFrame, Paper.redFrame, Paper.blueFrame][index]

        return VStack(alignment: .leading, spacing: 0) {
            SheetCard(border: frame) {
                HStack(spacing: 3.5) { SmallTag(text: a.str("tplTag")); SmallTag(text: a.str("recur"), color: Paper.gold); SmallTag(text: "報名中", color: Paper.green) }.padding(.top, 4)
                V2Label(a.str("title"), 21.12, Paper.navy, 800, 28.51, serif: true).padding(.top, 9)
                V2Label("🕐 " + a.str("time") + "\n📍 " + a.str("meet") + " · " + a.str("meetNote") + "\n" + a.str("host") + " · " + a.str("desc"),
                        15.04, Paper.second, 400, 24.5, strong: [a.str("time"), a.str("meet")]).padding(.top, 4)
                HStack(spacing: 9) {
                    ForEach(Array(["✓ 我參加", "請假", "候補"].enumerated()), id: \.offset) { i, text in
                        let id = [0, 1, 3][i]
                        Button { rsvp = id } label: {
                            V2Label(text, 14, id == rsvp ? Paper.card : Paper.second, 900).frame(maxWidth: .infinity).frame(height: 50)
                                .background(Paper.round(12).fill(id == rsvp ? Paper.navy : Paper.ground)).overlay(Paper.round(12).stroke(id == rsvp ? Paper.navy : Paper.darkLine, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.top, 12)
                ChoiceStatus(text: rsvp == 0 ? "✓ 你已回覆參加，出發前大D 會提醒你集合時間與要帶的東西。"
                             : rsvp == 1 ? "你已請假；候補會依序遞補，大D 私下通知遞補者。"
                             : rsvp == 3 ? "你在候補名單，有人請假大D 會私下問你要不要遞補。" : "你還沒回覆，按上面任一顆就好。")
            }
            .overlay(Paper.round(18).stroke(frame, lineWidth: 1.9))
            .padding(.top, 12)

            VStack(alignment: .leading, spacing: 0) {
                V2Label("🤖 大D 秘書摘要", 15.68, Paper.card, 700, 25.87)
                V2Label(summary, 14.4, v2Tint(0xFFC9D2E4), 400, 23.76, literal: true).padding(.top, 5)
                let remind = names[2].isEmpty ? "全員已回覆，不用提醒".tr : "私下提醒未回的 ".tr + "\(names[2].count)" + " 人".tr
                PreviewActions(labels: [remind, "去群組對話"], dark: true) { if $0 == 0 { reminder = true } else { open("chats") } }
                if reminder { V2Label(remind, 13, Paper.card, 800, literal: true) }
            }
            .padding(15).frame(maxWidth: .infinity, alignment: .leading).background(Paper.round(18).fill(Paper.navy)).padding(.top, 14)

            let deep = a.names("deep")
            GroupLink(title: deep[safe: 0] ?? "", sub: deep[safe: 1] ?? "", launch: true) {
                open(V2ActivityScreens.groupRoutes[a.str("groupFeature")] ?? V2ActivityScreens.deepLink(a.str("module")))
            }
            .padding(.top, 12)
            ActivityMap(a: a).padding(.top, 12)

            SheetCard {
                ActivityHeader(text: "👥 出席名單", tag: a.str("cap"))
                let keys = ["參加", "請假", "未回", "候補"]
                let colors = [Paper.green, Paper.red, Paper.gold, Paper.blue]
                HStack(spacing: 8) {
                    ForEach(0..<4, id: \.self) { i in
                        VStack(spacing: 0) { V2Label("\(names[i].count)", 20.8, Paper.navy, 900); V2Label(keys[i], 13, Paper.muted) }
                            .frame(maxWidth: .infinity).frame(height: 72)
                            .background(Paper.round(12).fill(colors[i].opacity(0.12))).overlay(Paper.round(12).stroke(colors[i], lineWidth: 1))
                    }
                }
                .padding(.top, 12)
                ForEach(0..<4, id: \.self) { i in
                    HStack(alignment: .top, spacing: 0) {
                        V2Label(keys[i], 13.76, Paper.navy, 800, 26).frame(width: 52, alignment: .leading)
                        ChipFlow(spacing: 6) {
                            ForEach(names[i].isEmpty ? ["目前沒有"] : names[i], id: \.self) { n in
                                V2Label(n, 13.6, n == "你" ? Paper.card : n == "目前沒有" ? Paper.muted : Paper.second, 900, 18.8)
                                    .padding(.horizontal, 12).padding(.vertical, 5)
                                    .background(Capsule().fill(n == "你" ? Paper.navy : Paper.ground)).overlay(Capsule().stroke(Paper.line, lineWidth: 0.8))
                            }
                        }
                    }
                    .padding(.top, 8)
                }
                BodyNote(text: "有人請假，候補依序遞補、大D 私下通知遞補者；未回名單只有主辦人／管理者看得到，群組裡只顯示人數，不公開點名。", top: 12)
            }
            .padding(.top, 12)

            SheetCard {
                ActivityHeader(text: a.str("checkTitle"), tag: "已確認 ".tr + "\(done.count)／\(checks.count)", color: Paper.gold)
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Capsule().fill(Paper.inset)
                        Capsule().fill(v2Tint(0xFF2A9BC4)).frame(width: geo.size.width * CGFloat(done.count) / CGFloat(max(1, checks.count)))
                    }
                }
                .frame(height: 9).padding(.top, 8)
                ForEach(checks.indices, id: \.self) { i in
                    let c = checks[i]
                    let item = c[0] as? String ?? "", who = c[1] as? String ?? ""
                    let on = done.contains(i)
                    if i > 0 { Hairline() }
                    Button { if on { done.removeAll { $0 == i } } else { done.append(i) } } label: {
                        HStack(spacing: 10) {
                            Paper.round(8).fill(on ? Paper.green : Paper.card).frame(width: 26, height: 26)
                                .overlay(Paper.round(8).stroke(on ? Paper.green : Paper.darkLine, lineWidth: 1.4))
                                .overlay(on ? V2Label("✓", 13.6, Paper.muted) : nil)
                            VStack(alignment: .leading, spacing: 0) {
                                V2Label(item, 16, on ? Paper.muted : Paper.navy, 800).strikethrough(on, color: Paper.muted)
                                V2Label(on ? "已確認" : "點一下勾選確認", 13.6, Paper.muted, 400)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            SmallTag(text: who, color: who.hasPrefix("你") ? Paper.gold : Paper.blue)
                        }
                        .frame(minHeight: 62.6).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain).accessibilityIdentifier(item)
                }
                .padding(.top, 6)
                BodyNote(text: a.str("checkNote"), top: 9)
            }
            .padding(.top, 12)

            SheetCard {
                V2Label("🌤 天氣", 16, Paper.navy, 800, 26.4)
                HStack(spacing: 12) {
                    V2Label(a.str("weatherIc"), 36.8, Paper.navy, 800, 37)
                    VStack(alignment: .leading, spacing: 0) {
                        V2Label(a.str("weatherMain"), 17.6, Paper.navy, 800, 26)
                        V2Label(a.str("weatherSub"), 13.6, Paper.muted, 400, 21)
                    }
                }
                .padding(.top, 6)
                BodyNote(text: a.str("weatherTip"), top: 10)
            }
            .padding(.top, 12)

            voteCard(price: price).padding(.top, 12)
            photoCard.padding(.top, 12)
            hostCard.padding(.top, 12)
        }
    }

    private func voteCard(price: Int) -> some View {
        let opts = a.rows("vote")
        let counts = opts.enumerated().map { i, o in ((o[1] as? NSNumber)?.intValue ?? 0) + (vote == i ? 1 : 0) }
        let total = max(1, counts.reduce(0, +))
        let paidCount = a.int("paid") + (paid == a.bool("minePaid") ? 0 : paid ? 1 : -1)
        return SheetCard {
            ActivityHeader(text: a.str("voteTitle"), tag: a.str("voteTag"), color: Paper.red)
            ForEach(Array(opts.enumerated()), id: \.offset) { i, o in
                let label = o[0] as? String ?? ""
                Button { vote = i } label: {
                    ZStack(alignment: .leading) {
                        GeometryReader { geo in Rectangle().fill(v2Tint(0xFFE1F0F5)).frame(width: geo.size.width * CGFloat(counts[i]) / CGFloat(total)) }
                        HStack {
                            V2Label(label, 14.4, Paper.navy, 800).frame(maxWidth: .infinity, alignment: .leading)
                            V2Label("\(counts[i])" + " 票".tr, 14.4, Paper.blue, 900, literal: true)
                        }
                        .padding(.horizontal, 14)
                    }
                    .frame(height: 50).clipShape(Paper.round(12)).overlay(Paper.round(12).stroke(Paper.darkLine, lineWidth: 1))
                }
                .buttonStyle(.plain).padding(.top, 10).accessibilityIdentifier(label)
            }
            ChoiceStatus(text: vote < 0 ? "點選項就投好；提醒只私下找未投者，結果貼佈告欄。" : "✓ 你投了「".tr + (opts[vote][0] as? String ?? "") + "」，截止前可以改投。".tr)
            Hairline().padding(.top, 14).padding(.bottom, 6)
            let pairs = [(a.str("costLabel"), a.str("costMain")),
                         ("已繳進度", "\(paidCount)／\(a.int("payers"))" + " 人已繳".tr + (paid ? "（含你）".tr : "（你還沒繳）".tr))]
            ForEach(Array(pairs.enumerated()), id: \.offset) { i, p in
                if i == 1 { Hairline() }
                HStack {
                    V2Label(p.0, 14.88, Paper.navy, 800, 24.55)
                    Spacer()
                    V2Label(p.1, 14.88, Paper.muted, 400, 24.55, literal: true)
                }
                .padding(.horizontal, 2).padding(.vertical, 9)
            }
            PreviewActions(labels: [paid ? "✓ 你已繳 NT$".tr + "\(price)" + "（點了取消）".tr : "我已繳 NT$".tr + "\(price)", "看分攤明細"]) {
                if $0 == 0 { paid.toggle() } else { details.toggle() }
            }
            if details { ChoiceStatus(text: a.str("costDetail")) }
        }
    }

    private var photoCard: some View {
        SheetCard {
            ActivityHeader(text: "📸 照片打卡", tag: a.str("photoTag") + (photoCount > 0 ? " +\(photoCount)" : ""))
            HStack(spacing: 9) {
                ForEach(Array(a.rows("photos").enumerated()), id: \.offset) { _, p in
                    let css = p[1] as? String ?? ""
                    let colors = css.matches(of: /#[A-Fa-f0-9]{6}/).map { Color(argb: 0xFF000000 | UInt32(css[$0.range].dropFirst(), radix: 16)!) }
                    V2Label(p[0] as? String ?? "", 12, Paper.card, 900).padding(7)
                        .frame(maxWidth: .infinity).frame(height: 82, alignment: .bottom)
                        .background(Paper.round(14).fill(LinearGradient(colors: colors.isEmpty ? [Paper.blue] : colors, startPoint: .topLeading, endPoint: .bottomTrailing)))
                }
            }
            .padding(.top, 10)
            PreviewActions(labels: ["📷 拍照打卡", "看佈告欄"]) { if $0 == 0 { photoCount += 1 } else { open("board") } }
            ChoiceStatus(text: "打卡照片先貼這場活動，活動結束整組貼上群組佈告欄、進記錄時間軸。")
        }
    }

    private var hostCard: some View {
        SheetCard {
            ActivityHeader(text: "主辦人操作", tag: "只有主辦人／管理者看得到", color: Paper.navy)
            BodyNote(text: "活動不是一次性的：固定週期自動產生下一場，不定期按「再約一次」複製；改期與取消都要先確認、才一次通知全群。這場完成之後，這一頁會留在群組歷史與記錄裡，隔幾週、幾個月想再辦，回來按下方「已完成活動再發起一次」就好，不必當下決定。",
                     top: 9, strong: ["這場完成之後，這一頁會留在群組歷史與記錄裡"])
            PreviewActions(labels: ["🔁 再約一次", "🗓 改期", "✕ 取消這一次"], neutral: true) { host = $0 }
            GroupLink(title: "🔁 已完成活動再發起一次", sub: "事後從歷史活動複製：換新日期、重新邀請，舊紀錄保留", launch: false) { open("launch") }.padding(.top, 12)
            if host >= 0 {
                ForEach(a.names(["againOpts", "reschedOpts", "cancelReasons"][host]), id: \.self) { BodyNote(text: $0) }
                PreviewActions(labels: ["確認", "先不要"]) { if $0 == 0 && host == 0 { open("launch") }; host = -1 }
            }
        }
    }
}

private struct ActivityMap: View {
    let a: ActivitySampleData
    @State private var share = false
    @State private var nav = false
    var body: some View {
        let other = a.names("gpsOther")
        SheetCard {
            ActivityHeader(text: "📍 集合點與 GPS 共享", tag: share ? "共享中" : "未開啟", color: Paper.gold)
            ZStack(alignment: .topLeading) {
                let pins: [(String, String, String)] = [(other[safe: 0] ?? "", other[safe: 1] ?? "", other[safe: 2] ?? ""),
                                                        ("旗", "集合點", String(a.str("meet").split(separator: "（").first ?? "")),
                                                        ("", "你 · Dylan", share ? a.str("gpsEta") : "開啟共享後顯示")]
                ForEach(0..<3, id: \.self) { i in
                    let p = pins[i]
                    VStack(spacing: 4) {
                        ZStack {
                            if i == 2 {
                                Circle().fill(Paper.gold).frame(width: 36, height: 36).overlay(Bird("magpie", 27)).saturation(share ? 1 : 0.15)
                                    .overlay(Circle().stroke(Paper.card, lineWidth: 2.5).frame(width: 42, height: 42))
                            } else if i == 1 {
                                Paper.round(12).fill(Paper.green).frame(width: 36, height: 36).overlay(Paper.round(12).stroke(Paper.card, lineWidth: 2.5))
                                    .overlay(V2Label(p.0, 14.4, Paper.card, 900))
                            } else {
                                UnevenRoundedRectangle(topLeadingRadius: 18, bottomLeadingRadius: 18, bottomTrailingRadius: 5, topTrailingRadius: 18)
                                    .fill(Paper.red).overlay(UnevenRoundedRectangle(topLeadingRadius: 18, bottomLeadingRadius: 18, bottomTrailingRadius: 5, topTrailingRadius: 18).stroke(Paper.card, lineWidth: 2.5))
                                    .frame(width: 36, height: 36).rotationEffect(.degrees(45))
                                    .overlay(V2Label(p.0, 14.4, Paper.card, 900))
                            }
                        }
                        .frame(width: i == 2 ? 42 : 36, height: i == 2 ? 42 : 36)
                        VStack(spacing: 0) {
                            V2Label(p.1, 12, Paper.card, 900, 16, literal: true)
                            V2Label(p.2, 11.7, Paper.cream, 900, 16, literal: true)
                        }
                        .padding(.horizontal, 8).padding(.vertical, 2).background(Paper.round(8).fill(v2Tint(0xCC141C2D)))
                    }
                    .opacity(i == 2 && !share ? 0.45 : 1)
                    .offset(x: [15, 165, 23][i], y: [36, 68, 158][i])
                }
                V2Label(share ? "共享中" : "○ 尚未共享你的位置", 13.44, v2Tint(0xFFF0B4B8), 800).padding(.horizontal, 12).padding(.vertical, 8)
                    .background(Capsule().fill(v2Tint(0xCC090F1A))).padding(12)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading).frame(height: 270)
            .background(Image("V2/v2_meet_map").resizable().scaledToFill().frame(maxWidth: .infinity, maxHeight: .infinity).clipped())
            .background(v2Tint(0xFF17243D)).clipShape(Paper.round(18))
            .overlay(Paper.round(18).stroke(v2Tint(0xFF3A4A68), lineWidth: 1)).padding(.top, 10)
            BodyNote(text: "集合點：".tr + a.str("meet") + " · " + a.str("meetNote") + "\n" + a.str("gpsNote"), top: 10, strong: ["集合點："])
            PreviewActions(labels: [share ? "停止共享" : "▶ 開始 GPS 共享", "🧭 導航到集合點"]) { if $0 == 0 { share.toggle() } else { nav.toggle() } }
            ChoiceStatus(text: nav ? a.str("meet") : "共享只給這場活動的參加者，時限到自動停；上車自動切車機大螢幕地圖。")
        }
    }
}
