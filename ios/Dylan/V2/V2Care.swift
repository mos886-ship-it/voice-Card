import SwiftUI
import TalkCore

/// 回診照顧頁（照 Android `V2Care.kt`）：設計稿預覽（talkcore `CarePreview`），或已存活動的回診頁（`SavedCare`）。

private var sage: Color { v2Tint(0xFFE2F1E9) }
private var sky: Color { v2Tint(0xFFE1F0F5) }
private var wheat: Color { v2Tint(0xFFF4E3B9) }
private var ochre: Color { v2Tint(0xFF7A5A06) }

private struct CareButton: View {
    let label: String
    let sub: String
    let color: Color
    let action: () -> Void
    var body: some View {
        let ghost = color == v2Snow
        let text = ghost ? Paper.navy : v2Snow
        Button(action: action) {
            VStack(spacing: 0) {
                Ink(label, 16.8, text, 900, 22, center: true)
                Ink(sub, 12.32, text.opacity(0.9), 800, 17, center: true)
            }
            .padding(.horizontal, 6).frame(maxWidth: .infinity, minHeight: ghost || label == "🎙 語音記錄醫囑" ? 68 : 65)
            .background(Paper.round(15).fill(color))
            .overlay(Paper.round(15).stroke(ghost ? Paper.darkLine : .clear, lineWidth: 1))
        }
        .buttonStyle(.plain).accessibilityIdentifier(label)
    }
}

private struct CareStatus: View {
    let text: String
    var body: some View { Ink(text, 15, Paper.green, 800, 24.5).padding(.horizontal, 2).padding(.top, 11) }
}

private struct CareTag: View {
    let text: String
    let color: Color
    let bg: Color
    var body: some View { Ink(text, 13.12, color, 900, 22).padding(.horizontal, 11).padding(.vertical, 5).background(Capsule().fill(bg)).fixedSize() }
}

private struct CareLine: View {
    var body: some View { Rectangle().fill(Paper.line.opacity(0.65)).frame(height: 1) }
}

struct CareBody: View {
    let group: Bool
    let open: (String) -> Void
    @State private var d = V2AppleKt.carePreview()
    @State private var reminded = false

    var body: some View {
        let left = Int(d.ahead)
        let done = left == 0, near = left <= 3
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 9) {
                    Button { open("back") } label: {
                        Ink("‹ 活動詳情", 14.08, Paper.second, 900).padding(.horizontal, 14).frame(minHeight: 40)
                            .background(Capsule().fill(v2Snow)).overlay(Capsule().stroke(Paper.darkLine, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                    V2Label("🏥 回診照顧頁", 20.8, Paper.navy, 700, spacing: 0.04, serif: true).frame(maxWidth: .infinity, alignment: .leading)
                    Ink(done ? "輪到媽媽了" : near ? "快輪到了" : "候診中", 13.44, done ? Paper.green : near ? ochre : Paper.blue, 900, 23)
                        .padding(.horizontal, 13).padding(.vertical, 5.5)
                        .background(Capsule().fill(done ? sage : near ? wheat : sky))
                        .overlay(Capsule().stroke(done ? Paper.greenFrame : near ? Paper.goldFrame : Paper.blueFrame, lineWidth: 1)).fixedSize()
                }
                WarmCard(min: 393) {
                    WarmTitle(title: "🪑 候診進度", sub: "媽媽 · 心臟內科 陳醫師")
                    if let q = d.detail.queue {
                        HStack(alignment: .center) {
                            number("目前叫號", Int(q.current), Paper.navy)
                            Ink("→", 24, Paper.darkLine, 900, center: true).frame(width: 40)
                            number("媽媽的號碼", Int(q.number), Paper.blue)
                        }
                        .frame(minHeight: 75).padding(.top, 13)
                    }
                    GeometryReader { geo in
                        ZStack(alignment: .leading) {
                            Capsule().fill(Paper.inset)
                            Capsule().fill(LinearGradient(colors: [v2Tint(0xFF2A9BC4), Paper.green], startPoint: .leading, endPoint: .trailing))
                                .frame(width: geo.size.width * CGFloat(28 - left) / 28)
                        }
                    }
                    .frame(height: 12).padding(.top, 8)
                    V2Label(done ? "輪到媽媽了 · 請進 3 樓 12 診 · 健保卡與藥袋帶著" : "前面還有 %d 位 · 預估約 %d 分鐘 · 3 樓 12 診 · 14:42 已報到".tr.v2Format("\(left)", "\(d.waitMinutes)"),
                            16.3, Paper.second, 900, 28, align: .center, literal: true,
                            strong: done ? ["輪到媽媽了"] : ["\(left) 位", "\(d.waitMinutes) 分鐘"], strongColor: Paper.blue)
                        .frame(maxWidth: .infinity).padding(.top, 10)
                    CareButton(label: "🔄 更新叫號", sub: "大D 每 5 分鐘自動查，剩 3 位就提醒你們準備", color: Paper.blue) {
                        d = d.advance()
                        if left <= 3 { reminded = false }
                    }
                    .padding(.top, 28)
                    CareStatus(text: done ? "🔔 輪到媽媽了——大D 已震動提醒你和媽媽，妹妹也收到準備領藥的通知。"
                               : near ? "🔔 只剩 %d 位——大D 已提醒媽媽準備，健保卡與藥袋拿在手上。".tr.v2Format("\(left)")
                               : "不用一直盯號碼牌：快輪到時大D 會震動提醒你和媽媽，手錶也會輕震。")
                    Spacer().frame(height: 15)
                }
                if group { CareTeam(d: d, reminded: reminded) { reminded = true } }
                else { CareSolo(d: d) { d = $0 } }
            }
            .padding(.horizontal, 16).padding(.top, 16).padding(.bottom, 22)
        }
        .background(LinearGradient(colors: [v2Tint(0xFFE3F3F5), v2Tint(0xFFEAF3F0), v2Tint(0xFFE2EFE9)], startPoint: .top, endPoint: .bottom))
        .accessibilityIdentifier(group ? "caregroupBody" : "careBody")
    }

    private func number(_ title: String, _ n: Int, _ color: Color) -> some View {
        VStack(spacing: 0) {
            Ink(title, 13.12, Paper.muted, 900, 22)
            HStack(alignment: .lastTextBaseline, spacing: 5) {
                Ink("\(n)", 49.6, color, 900, 52)
                Ink("號", 16.8, Paper.muted, 900, 28)
            }
        }
        .frame(maxWidth: .infinity)
    }
}

private struct CareSolo: View {
    let d: CarePreview
    let update: (CarePreview) -> Void
    @State private var status = "醫囑整理先給你確認，確認後才同步家庭群；健康資料不自動公開。"
    var body: some View {
        let checked = v2Ints(d.checked)
        WarmCard(min: 496) {
            WarmTitle(title: "💊 用藥清單", sub: "藥袋照片辨識 · 待醫師確認")
            ForEach(Array(d.detail.meds.enumerated()), id: \.offset) { i, med in
                HStack(spacing: 11) {
                    Paper.round(13).fill(sky).frame(width: 42, height: 42).overlay(Ink(i == 2 ? "🌙" : "💊", 20))
                    VStack(alignment: .leading, spacing: 0) {
                        Ink(med.name, 16, Paper.navy, 700, 23)
                        Ink(med.dose, 13.44, Paper.muted, 400, 21)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    CareTag(text: med.note, color: Paper.green, bg: sage)
                }
                .frame(minHeight: 64.5)
                CareLine()
            }
            V2Label("用藥清單由藥袋照片 AI 辨識整理，僅供陪診參考；劑量調整以醫師醫囑為準，大D 不自行改藥。", 13.44, Paper.muted, 400, 22,
                    strong: ["僅供陪診參考"], strongColor: Paper.muted).padding(.horizontal, 2).padding(.top, 10)
            WarmTitle(title: "🎒 出門攜帶清單", sub: "已勾 %d／4".tr.v2Format("\(checked.count)") + (checked.count == 4 ? " · 都帶齊了".tr : "")).padding(.top, 15)
            VStack(spacing: 9) {
                ForEach(0..<2, id: \.self) { r in
                    HStack(spacing: 10) {
                        ForEach(0..<2, id: \.self) { c in
                            let i = r * 2 + c
                            let on = checked.contains(Int32(i))
                            let label = d.event.checklist[i]
                            Button { update(d.check(item: Int32(i))) } label: {
                                HStack(spacing: 9) {
                                    Paper.round(7).fill(on ? Paper.green : v2Snow).frame(width: 26, height: 26)
                                        .overlay(Paper.round(7).stroke(on ? Paper.green : Paper.darkLine, lineWidth: 1))
                                        .overlay(on ? Ink("✓", 16, v2Snow, 900) : nil)
                                    Ink(label, 15.3, Paper.navy, 900, 20)
                                    Spacer(minLength: 0)
                                }
                                .padding(.horizontal, 13).frame(maxWidth: .infinity, minHeight: r == 0 ? 65 : 54)
                                .background(Paper.round(13).fill(on ? sage : Paper.ground))
                                .overlay(Paper.round(13).stroke(on ? Paper.greenFrame : Paper.line, lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            .padding(.top, 12).padding(.bottom, 16)
        }
        WarmCard(min: 446) {
            WarmTitle(title: "📋 醫囑整理", sub: "AI 整理 · 待醫師確認")
            heading("上次醫囑（11/17）")
            bullet("血壓目標 130／80 以下，早晚各量一次記錄", "130／80 以下")
            bullet("減鹽：湯少喝、醬料另外放", "減鹽")
            bullet("散步每天 30 分鐘，胸悶立刻休息並回報", "30 分鐘")
            heading("這次想問醫師")
            ForEach(Array(d.detail.notes.enumerated()), id: \.offset) { bullet($1, "") }
            HStack(spacing: 10) {
                CareButton(label: "🎙 語音記錄醫囑", sub: "醫師講、大D 整理成條列", color: Paper.navy) {
                    update(d.voice())
                    status = "🎙 大D 在聽——醫師講完，醫囑會整理成條列先給你確認，確認後才同步家庭群。"
                }
                CareButton(label: "＋ 加一個問題", sub: "說一句就記下來", color: v2Snow) {
                    let next = d.ask()
                    status = next == d ? "想問醫師的問題都記好了；進診間大D 會逐條提醒你問，不怕忘記。" : "✓ 已加入想問醫師的問題；進診間大D 會逐條提醒你。"
                    update(next)
                }
            }
            .padding(.top, 12)
            CareStatus(text: status)
            Spacer().frame(height: 16)
        }
    }

    private func heading(_ text: String) -> some View { Ink(text, 13.44, Paper.navy, 900, 22).padding(.horizontal, 2).padding(.top, 11).padding(.bottom, 7) }
    private func bullet(_ text: String, _ strong: String) -> some View {
        HStack(alignment: .top, spacing: 0) {
            Ink("•", 16, Paper.second, 800, 27).frame(width: 17, alignment: .leading)
            V2Label(text, 15.36, Paper.second, 400, 27, strong: strong.isEmpty ? [] : [strong])
        }
        .padding(.horizontal, 2)
    }
}

private struct CareTeam: View {
    let d: CarePreview
    let reminded: Bool
    let remind: () -> Void
    @State private var status = "分工都排好了；回診結束大D 會把醫囑、下次日期與新藥袋整理成一張卡，先給你看。"
    private let notes = ["已在診間外陪媽媽候診", "看完診到 1 樓藥局領藥，藥袋拍照回傳", "16:30 到醫院門口，車機大D 會唸抵達時間", "回診這段時間陪阿嬤，平安回報照常"]
    var body: some View {
        WarmCard(min: 463) {
            WarmTitle(title: "👨‍👩‍👧 陪診家人分工", sub: "每個人只收到自己的任務")
            ForEach(0..<4, id: \.self) { i in
                HStack(spacing: 11) {
                    Circle().fill([Paper.gold, Paper.red, Paper.green, Paper.blue][i]).frame(width: 42, height: 42)
                        .overlay(Ink(["你", "妹", "爸", "芬"][i], 16, v2Snow, 900))
                    VStack(alignment: .leading, spacing: 0) {
                        Ink(d.duty(person: Int32(i + 1)), 16, Paper.navy, 900, 23)
                        Ink(notes[i], 13.44, Paper.muted, 400, 21)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    switch i {
                    case 0: CareTag(text: "進行中", color: Paper.blue, bg: sky)
                    case 1:
                        if d.ahead == 0 { CareTag(text: reminded ? "已提醒" : "準備領藥", color: Paper.blue, bg: sky) }
                        else { CareTag(text: reminded ? "已提醒" : "待通知", color: ochre, bg: wheat) }
                    default: CareTag(text: "已確認", color: Paper.green, bg: sage)
                    }
                }
                .frame(minHeight: i == 0 ? 64.5 : 85.25)
                CareLine()
            }
            CareButton(label: "🔔 私下提醒妹妹準備領藥", sub: "只找妹妹，不吵整個家庭群", color: Paper.navy) {
                remind()
                status = "✓ 已私下提醒妹妹：看完診到 1 樓藥局領藥、藥袋拍照回傳；其他家人不收到這則。"
            }
            .padding(.top, 12).padding(.bottom, 16)
        }
        WarmCard(min: 553) {
            WarmTitle(title: "⏰ 提醒節奏", sub: "大D 自動排好")
            let steps = [("前一天", "確認陪診與分工", "誰陪、誰領藥、誰接送，未回只私下提醒"),
                         ("出門前 40 分", "攜帶清單＋提早出門", "健保卡、藥袋、血壓紀錄本，勾完才出發"),
                         ("候診中", "叫號剩 3 位提醒準備", "不用盯號碼牌，手錶輕震＋手機震動"),
                         ("看診後", "領藥、預約下次、同步醫囑", "醫囑先給陪診者確認，再同步家庭群與下次回診日期")]
            ForEach(Array(steps.enumerated()), id: \.offset) { i, s in
                if i != 0 { CareLine() }
                HStack(alignment: .top, spacing: 0) {
                    Ink(s.0, 14, Paper.blue, 900, 23).frame(width: 98, alignment: .leading)
                    VStack(alignment: .leading, spacing: 0) {
                        Ink(s.1, 16, Paper.navy, 900, 23)
                        Ink(s.2, 13.76, Paper.muted, 400, 22)
                    }
                    Spacer(minLength: 0)
                }
                .padding(.top, 10).frame(minHeight: i == 3 ? 80 : 88.5, alignment: .top)
            }
            .padding(.top, 6)
            CareButton(label: "📋 醫囑同步家庭群", sub: "看診結束、你確認後才送出", color: Paper.blue) {
                status = "看診還沒結束——醫囑整理好會先給你確認，你按確認才同步家庭群，健康資料不自動公開。"
            }
            .padding(.top, 12)
            CareStatus(text: status)
            Spacer().frame(height: 16)
        }
    }
}

/// 已存活動的回診頁（Android `SavedCare`）。
struct SavedCare: View {
    let state: V2Workspace
    let e: V2Event
    let actor: Int32
    let solo: Bool
    let save: V2SaveOk
    let now: Int64
    @State private var fields: [String: String] = [:]
    @State private var number: String?
    @State private var current: String?

    private func send(_ a: ModuleAction) -> Bool {
        let me = actor, id = e.id, s = solo, t = now
        return save { try $0.actChecked(actor: me, id: id, solo: s, action: a, now: t) }
    }

    var body: some View {
        if let d = state.data(actor: actor, id: e.id, solo: solo, module: e.info.module) as? CareDetail {
            let active = e.phase != V2Phase.cancelled && e.phase != V2Phase.done
            let editor = active && (solo || actor == e.host)
            let helper = active && (editor || d.isCompanion(person: actor))
            let groupMembers = state.groups.first { $0.id == e.group }.map { v2Ints($0.members) } ?? []
            let members = solo ? [actor] : v2Ints(e.audience).filter { groupMembers.contains($0) }
            WarmCard {
                WarmTitle(title: "🪑 候診進度", sub: e.place)
                if let q = d.queue { CareStatus(text: "\(q.current) → \(q.number)") }
                if helper {
                    let n = number ?? d.queue.map { "\($0.number)" } ?? ""
                    let c = current ?? d.queue.map { "\($0.current)" } ?? ""
                    ForEach(0..<2, id: \.self) { i in
                        Ink(["你的號碼", "目前叫號"][i], 14, Paper.navy)
                        TextField("", text: Binding(get: { i == 0 ? n : c }, set: { v in
                            let s = String(v.filter(\.isNumber).prefix(4)); if i == 0 { number = s } else { current = s }
                        }))
                        .keyboardType(.numberPad).padding(.vertical, 10).accessibilityIdentifier("queue\(i)")
                    }
                    if (Int(n) ?? 0) > 0, let cur = Int32(c) {
                        CareButton(label: "🔄 更新叫號", sub: "人工輸入", color: Paper.blue) { _ = send(CareAction.Queue(number: Int32(n) ?? 0, current: cur)) }
                    }
                }
                Spacer().frame(height: 11)
            }
            WarmCard {
                WarmTitle(title: "💊 用藥清單", sub: "人工輸入")
                ForEach(Array(d.meds.enumerated()), id: \.offset) { i, m in
                    Ink([m.name, m.dose, m.note].joined(separator: " "), 14, Paper.navy)
                    if helper { CareButton(label: "移除", sub: m.name, color: v2Snow) { _ = send(CareAction.RemoveMed(index: Int32(i))) } }
                }
                if helper && d.meds.count < 50 { entry("med", "💊 用藥清單", 60) { send(V2AppleKt.careAddMed(name: $0)) } }
                Spacer().frame(height: 11)
            }
            WarmCard {
                WarmTitle(title: "📋 醫囑整理", sub: "")
                // 只有陪診者拿到含原始索引的完整清單
                ForEach(Array(d.ordersFor(viewer: actor, host: e.host).enumerated()), id: \.offset) { i, order in
                    Ink(order.text, 14, Paper.navy)
                    if order.confirmed { CareStatus(text: "✓") }
                    else if active && d.isCompanion(person: actor) {
                        CareButton(label: "📋 醫囑同步家庭群", sub: "看診結束、你確認後才送出", color: Paper.blue) { _ = send(CareAction.ConfirmOrder(index: Int32(i))) }
                            .accessibilityIdentifier("confirm\(i)")
                    }
                }
                if helper && d.orders.count < 100 { entry("order", "人工輸入", 500) { send(V2AppleKt.careAddOrder(text: $0)) } }
                Spacer().frame(height: 11)
            }
            WarmCard {
                WarmTitle(title: "👨‍👩‍👧 陪診家人分工", sub: "")
                ForEach(members, id: \.self) { person in
                    Ink(v2Name(person) + " · " + d.dutyOf(person: person), 14, Paper.navy)
                    if editor { entry("duty\(person)", v2Name(person), 40) { send(CareAction.Duty(person: person, task: $0)) } }
                }
                Spacer().frame(height: 11)
            }
        }
    }

    @ViewBuilder private func entry(_ tag: String, _ label: String, _ max: Int, submit: @escaping (String) -> Bool) -> some View {
        let value = fields[tag] ?? ""
        TextField("", text: Binding(get: { value }, set: { fields[tag] = String($0.prefix(max)) }), prompt: Text(label.tr).foregroundColor(Paper.muted))
            .foregroundStyle(Paper.navy).padding(.vertical, 12).accessibilityIdentifier(tag)
        if !value.trimmingCharacters(in: .whitespaces).isEmpty {
            CareButton(label: "儲存", sub: label, color: Paper.blue) { if submit(value.trimmingCharacters(in: .whitespaces)) { fields[tag] = "" } }
        }
    }
}
