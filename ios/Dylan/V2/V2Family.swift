import SwiftUI
import TalkCore

/// 家庭平安頁（照 Android `V2Family.kt`、`V2FamilyGroup.kt`）。
/// group＝nil 是示範家庭（設計稿畫面）；真群組走邀請、逐項同意、分享設定，規則全在 talkcore `SafetyModule`。

var v2Snow: Color { v2Tint(0xFFFFFFFF, night: true) }

private struct FamilyDate {
    let day, month, title, detail, remaining: String
    var soon = false
}

/// 示範家人（設計稿資料，照 Android `FamilySimulation`；健康欄位僅為樣本）。
private struct FamilyMember {
    let name: String
    let color: UInt32
    var safe, how: String
    let battery: Int
    var week: [Int]
    let food: [Int]
    let goal: Int
    let nutrition: [Int]
    let event: FamilyDate
    let call, voice: String
    var message: String
    var average: Int { Int((Double(food.reduce(0, +)) / Double(food.count)).rounded()) }
    func bar(_ day: Int) -> CGFloat { CGFloat((Double(food[day]) / (Double(goal) * 1.25) * 88).rounded()) }
    var dates: [FamilyDate] { [event] + familySharedDates }
}

private let familySelf = 5
private let familySharedDates = [
    FamilyDate(day: "14", month: "12月 · 週日", title: "週日晚餐 · 阿嬤家", detail: "18:30 · 6 人確認，弟弟還沒回", remaining: "明天"),
    FamilyDate(day: "21", month: "12月 · 週日", title: "阿嬤生日聚餐", detail: "大D 已訂餐廳，蛋糕妹妹負責", remaining: "剩 8 天"),
]
private let familyMembers = [
    FamilyMember(name: "媽媽", color: 0xFF17779E, safe: "今天 08:52 已平安回報", how: "手錶按一下平安 · 在家", battery: 78,
                 week: [1, 1, 1, 1, 1, 1, 1], food: [1480, 1520, 1410, 1580, 1490, 1620, 1380], goal: 1600, nutrition: [82, 74, 68, 90],
                 event: FamilyDate(day: "15", month: "12月 · 週一", title: "媽媽回診 · 心臟內科", detail: "下午 3 點 · 你陪診，提早 40 分鐘出門，藥袋照片在記錄裡", remaining: "剩 2 天", soon: true),
                 call: "台語 ↔ 國語即時翻譯", voice: "打給媽媽 · 講台語大D 即時翻", message: "媽媽講台語、孫子講國語，通話即時互譯；回診前一天大D 會提醒帶藥袋與健保卡。"),
    FamilyMember(name: "阿嬤", color: 0xFFC62F3B, safe: "今天 07:40 已平安回報", how: "手錶按一下平安 · 在阿嬤家", battery: 64,
                 week: [1, 1, 1, 1, 1, 1, 1], food: [1320, 1280, 1350, 1300, 1260, 1420, 1240], goal: 1400, nutrition: [71, 85, 77, 66],
                 event: FamilyDate(day: "18", month: "12月 · 週四", title: "阿嬤量血壓回報", detail: "早上量完手錶自動傳，異常大D 才通知家人", remaining: "剩 5 天"),
                 call: "台語 ↔ 國語即時翻譯", voice: "打給阿嬤 · 講台語大D 即時翻", message: "阿嬤每天手錶按一下平安，家人就安心；水喝得少，大D 已在建議欄提醒中午多喝一杯。"),
    FamilyMember(name: "爸爸", color: 0xFF2E7D5B, safe: "今天 09:05 已平安回報", how: "手機回報 · 在公司", battery: 52,
                 week: [1, 1, 1, 1, 1, 1, 1], food: [1980, 2050, 1890, 2120, 1960, 2240, 1780], goal: 2000, nutrition: [88, 58, 49, 72],
                 event: FamilyDate(day: "19", month: "12月 · 週五", title: "爸爸健康檢查", detail: "前一晚 12 點後禁食，大D 晚上 10 點提醒", remaining: "剩 6 天"),
                 call: "國語通話 · 字幕即時顯示", voice: "打給爸爸 · 重要事項大D 整理成摘要", message: "爸爸這週鹽分偏高，週日晚餐大D 建議阿嬤少放一點鹽；健檢前禁食提醒已排好。"),
    FamilyMember(name: "妹妹", color: 0xFFB8860B, safe: "今天 08:15 已平安回報", how: "手機回報 · 在學校", battery: 91,
                 week: [1, 1, 1, 1, 1, 1, 1], food: [1650, 1580, 1720, 1600, 1550, 1840, 1490], goal: 1700, nutrition: [79, 81, 73, 84],
                 event: FamilyDate(day: "16", month: "12月 · 週二", title: "妹妹交報告截止", detail: "大D 已提醒她週一晚上先備份", remaining: "剩 3 天"),
                 call: "國語通話 · 字幕即時顯示", voice: "打給妹妹 · 照片直接傳家庭群", message: "妹妹負責阿嬤生日蛋糕，大D 已把訂單照片貼上家庭群佈告欄。"),
    FamilyMember(name: "小芬", color: 0xFF5B4A8A, safe: "今天 09:20 已平安回報", how: "手機回報 · 在家", battery: 83,
                 week: [1, 1, 1, 1, 1, 1, 1], food: [1540, 1490, 1610, 1520, 1470, 1690, 1430], goal: 1600, nutrition: [84, 78, 70, 88],
                 event: FamilyDate(day: "17", month: "12月 · 週三", title: "小芬羽球團", detail: "19:00 市民運動中心，記得帶球拍", remaining: "剩 4 天"),
                 call: "國語通話 · 字幕即時顯示", voice: "打給小芬 · 羽球搭檔就是她", message: "小芬是週三羽球團你的搭檔，今晚記分板上跟你同一隊。"),
    FamilyMember(name: "你", color: 0xFF141C2D, safe: "今天還沒回報", how: "按下方「我平安回報」，家人馬上知道", battery: 67,
                 week: [1, 1, 1, 1, 1, 1, 0], food: [1760, 1820, 1690, 1900, 1740, 1980, 1200], goal: 1800, nutrition: [86, 69, 62, 75],
                 event: FamilyDate(day: "15", month: "12月 · 週一", title: "陪媽媽回診", detail: "下午 3 點 · 提早 40 分鐘出門，藥袋照片在記錄裡", remaining: "剩 2 天", soon: true),
                 call: "國語／台語／客語即時翻譯", voice: "打給家人 · 講什麼語言大D 都翻", message: "你今天還沒平安回報——按一下下方按鈕，家庭群佈告欄就知道你好好的。"),
]

private func familyCurrent(_ selected: Int, _ reported: Bool) -> FamilyMember {
    var m = familyMembers[selected]
    if selected == familySelf && reported {
        m.safe = "剛剛已平安回報"; m.how = "手機回報 · 家人已收到"; m.week = Array(repeating: 1, count: 7)
        m.message = "✓ 平安回報完成，家庭群佈告欄已更新，全家 6/6 平安。"
    }
    return m
}

private let weekDays = ["一", "二", "三", "四", "五", "六", "日"]
private func number(_ n: Int) -> String { let f = NumberFormatter(); f.numberStyle = .decimal; f.locale = Locale(identifier: "en_US"); return f.string(from: NSNumber(value: n)) ?? "\(n)" }

/// Android `Ink`：預設白字（夜景色）。
struct Ink: View {
    let text: String
    var size: CGFloat = 14
    var color: Color = v2Snow
    var weight = 800
    var line: CGFloat? = nil
    var center = false
    init(_ text: String, _ size: CGFloat = 14, _ color: Color = v2Snow, _ weight: Int = 800, _ line: CGFloat? = nil, center: Bool = false) {
        self.text = text; self.size = size; self.color = color; self.weight = weight; self.line = line; self.center = center
    }
    var body: some View { V2Label(text, size, color, weight, line ?? size * 1.4, align: center ? .center : .leading) }
}

struct WarmCard<Content: View>: View {
    var min: CGFloat = 0
    @ViewBuilder let content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .padding(.horizontal, 16).padding(.top, 16)
            .frame(maxWidth: .infinity, minHeight: min, alignment: .topLeading)
            .background(Paper.round(18).fill(v2Snow).shadow(color: Paper.navy.opacity(0.27), radius: 6, y: 2))
            .overlay(Paper.round(18).stroke(Paper.line, lineWidth: 1.14))
            .padding(.top, 12)
    }
}

struct WarmTitle: View {
    let title: String
    let sub: String
    var body: some View {
        HStack {
            Ink(title, 16.8, Paper.navy, 900, 28).frame(maxWidth: .infinity, alignment: .leading)
            Ink(sub, 12.48, Paper.muted, 800, 21)
        }
    }
}

private struct FamilyMeter: View {
    let n: Int
    let color: Color
    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                Capsule().fill(Paper.inset)
                Capsule().fill(color).frame(width: geo.size.width * CGFloat(n) / 100)
            }
        }
    }
}

private var warmGradient: LinearGradient {
    LinearGradient(colors: [v2Tint(0xFFFBF0D4), Paper.ground, v2Tint(0xFFF3E8CC)], startPoint: .top, endPoint: .bottom)
}

/// 家庭平安頁：group 是自己的真群組就走 FamilyGroupBody，否則是示範家庭。
struct FamilyPage: View {
    let state: V2Workspace
    let actor: Int32
    let save: V2SaveOk
    let group: Int32?
    let open: (String) -> Void
    var body: some View {
        if let group, group != V2ActivityScreens.sampleGroup(actor) {
            FamilyGroupBody(state: state, actor: actor, save: save, group: group, open: open)
        } else {
            FamilySample(state: state, actor: actor, save: save, open: open)
        }
    }
}

private struct FamilySample: View {
    let state: V2Workspace
    let actor: Int32
    let save: V2SaveOk
    let open: (String) -> Void
    @State private var member = 0
    @State private var message: String?

    var body: some View {
        let time = state.familySampleReportTime(actor: actor)?.int64Value
        let reported = time.map { Calendar.current.isDateInToday(Date(timeIntervalSince1970: Double($0) / 1000)) } ?? false
        let m = familyCurrent(member, reported)
        let pending = member == familySelf && !reported
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 9) {
                    Button { open("back") } label: {
                        Ink("‹ 活動詳情", 14.08, Paper.second, 900).padding(.horizontal, 14).frame(minHeight: 40)
                            .background(Capsule().fill(v2Snow)).overlay(Capsule().stroke(Paper.darkLine, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                    V2Label("🏠 家庭平安頁", 20.8, Paper.navy, 700, spacing: 0.04, serif: true)
                    Ink(reported ? "✓ 全家平安" : "平安 5/6 · 差你", 13.44, Paper.green, 900, 23)
                        .padding(.horizontal, 13).padding(.vertical, 5.5)
                        .background(Capsule().fill(v2Tint(0xFFE4F2E8))).overlay(Capsule().stroke(Paper.greenFrame, lineWidth: 1))
                        .fixedSize()
                }
                members(m, pending: pending, reported: reported)
                foodReport(m)
                dates(m)
                call(m, reported: reported)
            }
            .padding(.horizontal, 16).padding(.top, 16).padding(.bottom, 22)
        }
        .background(warmGradient)
        .accessibilityIdentifier("familyBody")
        .onChange(of: member) { _ in message = nil }
    }

    private func members(_ m: FamilyMember, pending: Bool, reported: Bool) -> some View {
        WarmCard(min: 367) {
            WarmTitle(title: "🕊 家人平安狀態", sub: "點家人看詳情 · Logo 行也可切")
            HStack(spacing: 8) {
                ForEach(familyMembers.indices, id: \.self) { i in
                    let p = familyMembers[i]
                    let active = member == i
                    let wait = i == familySelf && !reported
                    Button { member = i } label: {
                        VStack(spacing: 0) {
                            ZStack(alignment: .bottomTrailing) {
                                Circle().fill(Color(argb: p.color)).frame(width: 42, height: 42)
                                    .overlay(Ink(String(p.name.tr.suffix(1)), 16, v2Snow, 900))
                                Circle().fill(wait ? Paper.gold : Paper.green).frame(width: 17, height: 17)
                                    .overlay(Circle().stroke(Paper.ground, lineWidth: 1.5))
                            }
                            Ink(p.name, 14, Paper.navy, 900, 20).padding(.top, 4)
                            Ink(wait ? "待回報" : "✓ 平安", 11.52, Paper.muted, 800, 16)
                        }
                        .frame(maxWidth: .infinity, minHeight: 103)
                        .background(Paper.round(14).fill(active ? Paper.cream : Paper.ground))
                        .overlay(Paper.round(14).stroke(active ? Paper.gold : Paper.line, lineWidth: active ? 2 : 1))
                    }
                    .buttonStyle(.plain).accessibilityIdentifier("familyMember\(i)")
                }
            }
            .padding(.top, 12)
            HStack(spacing: 14) {
                Circle().fill(Color(argb: m.color)).frame(width: 74, height: 74).shadow(radius: 5)
                    .overlay(Ink(String(m.name.tr.suffix(1)), 30, v2Snow, 900))
                VStack(alignment: .leading, spacing: 0) {
                    Ink(m.name, 19, Paper.navy, 900, 26)
                    Ink((pending ? "○ " : "✓ ") + m.safe.tr, 16, Paper.green, 900, 24)
                    Ink(m.how, 13.12, Paper.muted, 400, 20)
                }
            }
            .padding(.top, 16)
            HStack(spacing: 7) {
                Ink("本週平安", 13, Paper.muted, 900, 22)
                ForEach(0..<7, id: \.self) { i in
                    Circle().fill(m.week[i] == 0 ? v2Tint(0xFFC9C2AE) : i == 6 ? Paper.gold : Paper.green).frame(width: 26, height: 26)
                        .overlay(Ink(weekDays[i], 11.52, v2Snow, 900))
                        .overlay(i == 6 ? Circle().stroke(Paper.gold, lineWidth: 2).frame(width: 34, height: 34) : nil)
                }
            }
            .padding(.top, 13)
            Ink("%d/7 天".tr.replacingOccurrences(of: "%d", with: "\(m.week.reduce(0, +))"), 13, Paper.muted, 900, 22).padding(.top, 7)
            HStack(spacing: 10) {
                Ink("⌚ 手錶電量", 13.76, Paper.muted, 900, 23).frame(minWidth: 75, alignment: .leading)
                FamilyMeter(n: m.battery, color: m.battery < 60 ? Paper.gold : Paper.green).frame(height: 10)
                Ink("\(m.battery)%", 13.76, Paper.muted, 900, 23)
            }
            .padding(.top, 12).padding(.bottom, 16)
        }
    }

    private func foodReport(_ m: FamilyMember) -> some View {
        WarmCard(min: 400) {
            Ink("🍱 %s的飲食週報".tr.replacingOccurrences(of: "%s", with: m.name.tr), 16.8, Paper.navy, 900, 28)
            Ink("本週平均 %s 大卡 · 目標 %s".tr.v2Format(number(m.average), number(m.goal)), 12.48, Paper.muted, 800, 21)
                .frame(maxWidth: .infinity, alignment: .trailing).padding(.top, 5)
            HStack(alignment: .bottom, spacing: 6) {
                ForEach(0..<7, id: \.self) { i in
                    VStack(spacing: 4) {
                        Ink(number(m.food[i]), 11.52, Paper.muted, 900, 19)
                        UnevenRoundedRectangle(topLeadingRadius: 7, bottomLeadingRadius: 3, bottomTrailingRadius: 3, topTrailingRadius: 7)
                            .fill(m.food[i] > m.goal ? Paper.gold : Paper.green).frame(height: m.bar(i))
                            .overlay(i == 6 ? UnevenRoundedRectangle(topLeadingRadius: 7, bottomLeadingRadius: 3, bottomTrailingRadius: 3, topTrailingRadius: 7).stroke(Paper.navy, lineWidth: 2) : nil)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            .frame(minHeight: 118, alignment: .bottom).padding(.top, 18)
            HStack(spacing: 6) { ForEach(weekDays, id: \.self) { Ink($0, 12, Paper.muted, 900, 20, center: true).frame(maxWidth: .infinity) } }.padding(.top, 6)
            VStack(spacing: 11) {
                ForEach(0..<2, id: \.self) { r in
                    HStack(spacing: 16) {
                        ForEach(0..<2, id: \.self) { c in
                            let i = r * 2 + c
                            VStack(alignment: .leading, spacing: 4.5) {
                                HStack(spacing: 3) {
                                    Ink(["蛋白質", "蔬菜水果", "減鹽", "水分"][i], 14, Paper.muted, 400, 23)
                                    Ink("\(m.nutrition[i])%", 14, Paper.navy, 800, 23)
                                }
                                FamilyMeter(n: m.nutrition[i], color: v2Tint(0xFF2A9BC4)).frame(height: 9)
                            }
                            .frame(maxWidth: .infinity)
                        }
                    }
                }
            }
            .padding(.top, 13)
            Ink("週報只給家庭群成員看，不送 LINE、不公開；熱量是 AI 估算，僅供日常參考。", 13.44, Paper.muted, 400, 22).padding(.horizontal, 2).padding(.top, 11).padding(.bottom, 15)
        }
    }

    private func dates(_ m: FamilyMember) -> some View {
        WarmCard {
            WarmTitle(title: "🗓 回診與重要日期", sub: "大D 提早提醒")
            ForEach(Array(m.dates.enumerated()), id: \.offset) { i, event in
                if i != 0 { Rectangle().fill(Paper.line.opacity(0.65)).frame(height: 1) }
                HStack(spacing: 12) {
                    VStack(spacing: 0) {
                        Ink(event.month, 10.24, Paper.gold, 900, 17).fixedSize()
                        Ink(event.day, 20, Paper.navy, 900, 25)
                    }
                    .frame(width: 54).frame(minHeight: 61)
                    .background(Paper.round(12).fill(Paper.ground)).overlay(Paper.round(12).stroke(Paper.darkLine, lineWidth: 1))
                    VStack(alignment: .leading, spacing: 0) {
                        Ink(event.title, 16, Paper.navy, 900, 23)
                        Ink(event.detail, i == 1 ? 13.1 : 13.44, Paper.muted, 400, 19.5)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    Ink(event.remaining, 13.12, event.soon ? Paper.red : v2Tint(0xFF7A5A06), 900, 21)
                        .padding(.horizontal, 11.5).padding(.vertical, 4)
                        .background(Capsule().fill(event.soon ? v2Tint(0xFFFAE4E1) : v2Tint(0xFFF4E3B9))).fixedSize()
                }
                .padding(.top, 10.5).padding(.bottom, i == 2 ? 0 : 10.5)
            }
            .padding(.top, 5)
            Spacer().frame(height: 16)
        }
    }

    private func call(_ m: FamilyMember, reported: Bool) -> some View {
        WarmCard(min: member == familySelf ? 298 : 220) {
            WarmTitle(title: "📞 語音翻譯通話", sub: m.call)
            HStack(spacing: 10) {
                action("🎙 語音通話", m.voice, Paper.navy, 87) {
                    message = "📞 正在打給%s（示意）——%s已開啟，講完大D 整理重點貼上家庭群佈告欄。".tr.v2Format(m.name.tr, m.call.tr)
                }
                action("🎥 視訊通話", "看得到人 · 字幕即時翻譯", Paper.gold, 87) {
                    message = "🎥 正在視訊%s（示意）——看得到人，字幕即時翻譯；長輩不用學操作，接起來就好。".tr.v2Format(m.name.tr)
                }
            }
            .padding(.top, 12)
            if member == familySelf {
                action("🕊 我平安回報", "按一下，家庭群佈告欄就知道你好好的", Paper.green, 70) {
                    let me = actor, now = v2NowMs()
                    if save({ try $0.reportFamilySampleChecked(actor: me, now: now) }) { message = familyCurrent(familySelf, true).message }
                }
                .padding(.top, 10)
            }
            Ink(message ?? m.message.tr, 15, Paper.green, 800, 24.5).padding(.horizontal, 2).padding(.top, 11).padding(.bottom, 15)
        }
    }

    private func action(_ label: String, _ sub: String, _ color: Color, _ min: CGFloat, click: @escaping () -> Void) -> some View {
        Button(action: click) {
            VStack(spacing: 0) {
                Ink(label, 17, v2Snow, 900, 23, center: true)
                Ink(sub, 12.48, v2Snow.opacity(0.9), 700, 17, center: true).padding(.horizontal, 2)
            }
            .padding(.horizontal, 6).frame(maxWidth: .infinity, minHeight: min)
            .background(Paper.round(17).fill(color))
        }
        .buttonStyle(.plain).accessibilityIdentifier(label)
    }
}

extension String {
    /// Android `String.format`：依序換掉 %s / %d。
    func v2Format(_ args: String...) -> String {
        // 依出現順序填 %s／%d；%% 是百分號
        var out = "", rest = Substring(self), i = 0
        while let r = rest.range(of: "%") {
            out += rest[..<r.lowerBound]
            let next = rest[r.upperBound...].first
            if next == "%" { out += "%" } else if (next == "s" || next == "d"), i < args.count { out += args[i]; i += 1 } else { out += "%" + (next.map(String.init) ?? "") }
            rest = rest[(next == nil ? r.upperBound : rest.index(after: r.upperBound))...]
        }
        return out + rest
    }
}

/// 家庭平安可分享項目（照 Android `shareLabels`，順序＝畫面順序）。
private let shareLabels: [(String, String)] = [("SAFETY", "平安回報"), ("LOCATION", "位置"), ("HEALTH_DIET", "飲食"), ("HEALTH_VITALS", "血壓"), ("HEALTH_MEDS", "用藥")]

private func stamp(_ t: Int64) -> String {
    let f = DateFormatter(); f.dateFormat = "M/d HH:mm"
    return f.string(from: Date(timeIntervalSince1970: Double(t) / 1000))
}

/// 真群組的家庭平安頁：邀請家人、受邀時逐項同意、我的分享設定；只顯示對方同意分享給我的項目。
struct FamilyGroupBody: View {
    let state: V2Workspace
    let actor: Int32
    let save: V2SaveOk
    let group: Int32
    let open: (String) -> Void
    @State private var picks: [Int32: [String]] = [:]

    private func act(_ a: SafetyAction) {
        let g = group, me = actor
        _ = save { try $0.updateSafetyChecked(group: g, actor: me, action: a, now: v2NowMs()) }
    }

    var body: some View {
        if let g = state.groups.first(where: { $0.id == group && v2Has($0.members, actor) }) {
            let others = v2Ints(g.members).filter { $0 != actor }
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    HStack(spacing: 9) {
                        Button { open("back") } label: {
                            Ink("‹ 群組", 14.08, Paper.second, 900).padding(.horizontal, 14).frame(minHeight: 40)
                                .background(Capsule().fill(v2Snow)).overlay(Capsule().stroke(Paper.darkLine, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                        V2Label("🏠 家庭平安頁", 20.8, Paper.navy, 700, spacing: 0.04, serif: true)
                        V2Label(g.name, 13.44, Paper.muted, 900, 23, literal: true)
                    }
                    WarmCard {
                        let mine = state.safetyReportTime(group: group, actor: actor, p: actor)?.int64Value
                        V2Label(mine == nil ? "你還沒回報平安" : "你上次回報平安：{0}".trf(stamp(mine!)), 16, Paper.navy, 900, 24, literal: mine != nil)
                            .accessibilityIdentifier("safetySelf")
                        Button { act(SafetyAction.Report()) } label: {
                            Ink("🕊 我平安回報", 17, v2Snow, 900).frame(maxWidth: .infinity, minHeight: 56).background(Paper.round(17).fill(Paper.green))
                        }
                        .buttonStyle(.plain).padding(.top, 10).padding(.bottom, 15).accessibilityIdentifier("safetyReport")
                    }
                    ForEach(v2Ints(state.safetyInvitations(group: group, actor: actor)), id: \.self) { inviter in
                        let kinds = picks[inviter] ?? V2AppleKt.safetyDefaultKinds()
                        WarmCard {
                            WarmTitle(title: "{0} 邀請你當家人".trf(v2Name(inviter)), sub: "")
                            V2Label("要分享哪些給 {0}？".trf(v2Name(inviter)), 13.44, Paper.muted, 800, 22, literal: true)
                            kindsRow(kinds, tag: "safetyKind\(inviter)_") { k in picks[inviter] = kinds.contains(k) ? kinds.filter { $0 != k } : kinds + [k] }
                                .padding(.top, 8)
                            HStack(spacing: 10) {
                                pill("同意分享", Paper.navy, "safetyAccept\(inviter)") { act(V2AppleKt.safetyAccept(inviter: inviter, kinds: kinds)) }
                                pill("拒絕", Paper.muted, "safetyDecline\(inviter)") { act(SafetyAction.Decline(inviter: inviter)) }
                            }
                            .padding(.top, 10).padding(.bottom, 15)
                        }
                    }
                    WarmCard {
                        WarmTitle(title: "🕊 家人平安狀態", sub: "")
                        if others.isEmpty { Ink("群組裡還沒有其他人", 14, Paper.muted, 800, 22) }
                        ForEach(others, id: \.self) { p in
                            let seen = state.safetyVisible(group: group, actor: actor, p: p)
                            VStack(alignment: .leading, spacing: 0) {
                                V2Label(v2Name(p), 15, Paper.navy, 900, 22, literal: true)
                                let line: String = seen.isEmpty ? "未分享".tr : !seen.contains("SAFETY") ? ""
                                    : state.safetyReportTime(group: group, actor: actor, p: p).map { "{0} 已回報平安：{1}".trf(v2Name(p), stamp($0.int64Value)) } ?? "{0} 還沒回報平安".trf(v2Name(p))
                                if !line.isEmpty {
                                    V2Label(line, 13.44, seen.isEmpty ? Paper.muted : Paper.green, 800, 21, literal: true).accessibilityIdentifier("safetyStatus\(p)")
                                }
                                let extra = shareLabels.filter { $0.0 != "SAFETY" && seen.contains($0.0) }.map { $0.1.tr }
                                if !extra.isEmpty { V2Label("已分享：{0}".trf(extra.joined(separator: "、")), 13, Paper.muted, 800, 20, literal: true) }
                            }
                            .padding(.vertical, 6).frame(maxWidth: .infinity, alignment: .leading)
                        }
                        Spacer().frame(height: 10)
                    }
                    WarmCard {
                        WarmTitle(title: "邀請家人", sub: "")
                        Ink("邀請不會讓你看到對方的資料，對方同意後才看得到。", 13, Paper.muted, 800, 20)
                        let invited = v2Ints(state.safetyInvited(group: group, actor: actor))
                        ForEach(others, id: \.self) { p in
                            HStack {
                                V2Label(v2Name(p), 15, Paper.navy, 900, 22, literal: true).frame(maxWidth: .infinity, alignment: .leading)
                                if invited.contains(p) { Ink("已邀請，等對方回覆", 13, Paper.muted, 800, 20) }
                                else if !state.safetyVisible(group: group, actor: actor, p: p).isEmpty { Ink("已是家人", 13, Paper.green, 800, 20) }
                                else { pill("邀請", Paper.gold, "safetyInvite\(p)", fill: false) { act(V2AppleKt.safetyInvite(p: p)) } }
                            }
                            .padding(.vertical, 5)
                        }
                        Spacer().frame(height: 12)
                    }
                    .padding(.top, 6)
                    WarmCard {
                        WarmTitle(title: "我的分享設定", sub: "")
                        Ink("只有你能改自己的分享，群主也不能代為同意。", 13, Paper.muted, 800, 20)
                        let mine = state.safetyMyShares(group: group, actor: actor)
                        let viewers = mine.keys.map { ($0 as NSNumber).int32Value }.sorted()
                        if viewers.isEmpty { Ink("還沒分享給任何人", 14, Paper.muted, 800, 22) }
                        ForEach(viewers, id: \.self) { viewer in
                            let kinds = (mine as NSDictionary)[NSNumber(value: viewer)] as? [String] ?? []
                            V2Label(v2Name(viewer), 15, Paper.navy, 900, 22, literal: true)
                            kindsRow(kinds, tag: "safetyShare\(viewer)_") { k in
                                act(V2AppleKt.safetySetShare(viewer: viewer, kinds: kinds.contains(k) ? kinds.filter { $0 != k } : kinds + [k]))
                            }
                            .padding(.top, 4)
                            pill("全部撤回", Paper.red, "safetyRevoke\(viewer)") { act(V2AppleKt.safetySetShare(viewer: viewer, kinds: [])) }.padding(.top, 6).padding(.bottom, 10)
                        }
                        Spacer().frame(height: 6)
                    }
                }
                .padding(.horizontal, 16).padding(.top, 16).padding(.bottom, 22)
            }
            .background(warmGradient)
            .accessibilityIdentifier("familyGroupBody")
        }
    }

    private func kindsRow(_ on: [String], tag: String, toggle: @escaping (String) -> Void) -> some View {
        ChipFlow(spacing: 8) {
            ForEach(shareLabels, id: \.0) { k, label in
                let active = on.contains(k)
                Button { toggle(k) } label: {
                    Ink((active ? "✓ " : "") + label.tr, 14, active ? Paper.onSel : Paper.second, 900).padding(.horizontal, 14).frame(minHeight: 38)
                        .background(Paper.pill.fill(active ? Paper.sel : Paper.inset)).overlay(Paper.pill.stroke(Paper.darkLine, lineWidth: 1))
                }
                .buttonStyle(.plain).accessibilityIdentifier(tag + k)
            }
        }
    }

    private func pill(_ label: String, _ color: Color, _ tag: String, fill: Bool = true, click: @escaping () -> Void) -> some View {
        Button(action: click) {
            Ink(label, 15, v2Snow, 900).padding(.horizontal, 16).frame(maxWidth: fill ? .infinity : nil, minHeight: 44)
                .background(Paper.round(14).fill(color))
        }
        .buttonStyle(.plain).accessibilityIdentifier(tag)
    }
}
