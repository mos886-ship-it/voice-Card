import SwiftUI
import TalkCore

/// 聚餐深度頁（照 Android `V2Dinner.kt`）：設計稿預覽（talkcore `DinnerPreview`），或已存活動的聚餐頁（`SavedDinner`）。

private func night(_ argb: UInt32) -> Color { v2Tint(argb, night: true) }
private var cocoa: Color { night(0xFF2A1A10) }
private var coffee: Color { night(0xFF1E1209) }
private var toastBrown: Color { night(0xFF4A2E1B) }
private var chestnut: Color { night(0xFF5A3A22) }
private var tan: Color { night(0xFFC4A58C) }
private var sand: Color { night(0xFFF0DCC4) }
private var biscuit: Color { night(0xFFA9825F) }
var v2Amber: Color { night(0xFFF2C94C) }
var v2Mint: Color { night(0xFF3ED598) }
var v2Coral: Color { night(0xFFFF6B6B) }
var v2Steel: Color { night(0xFF7E93B8) }
var v2Ice: Color { night(0xFFC9D8F2) }
var v2BallGold: LinearGradient { LinearGradient(colors: [v2Amber, night(0xFFE8A33D)], startPoint: .top, endPoint: .bottom) }
private let dishNotes = ["招牌 · 可做不辣版", "清淡 · 長輩友善", "蒜泥另外放", "素食可吃 · 不加蝦醬"]

private struct DinnerCard<Content: View>: View {
    var min: CGFloat = 0
    var pad: CGFloat = 16
    @ViewBuilder let content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .padding(.horizontal, pad).padding(.top, pad)
            .frame(maxWidth: .infinity, minHeight: min, alignment: .topLeading)
            .background(RoundedRectangle(cornerRadius: pad == 14 ? 16 : 18).fill(cocoa))
            .overlay(RoundedRectangle(cornerRadius: pad == 14 ? 16 : 18).stroke(toastBrown, lineWidth: 1.14))
    }
}

private struct DinnerTitle: View {
    let title: String
    let sub: String
    var body: some View {
        HStack {
            Ink(title, 16, v2Snow, 800, 27).frame(maxWidth: .infinity, alignment: .leading)
            Ink(sub, 12, biscuit, 800, 20)
        }
    }
}

private struct DinnerNote: View {
    let text: String
    var status = false
    var body: some View {
        Ink(text, status ? 14.4 : 12.9, status ? night(0xFF9FD8B4) : tan, status ? 800 : 400, status ? 23 : 21).padding(.horizontal, 2)
    }
}

private struct DinnerButton: View {
    let label: String
    var sub = ""
    var gold = true
    let action: () -> Void
    var body: some View {
        let color = gold ? night(0xFF291703) : sand
        Button(action: action) {
            VStack(spacing: 0) {
                Ink(label, 16, color, 900, 21, center: true)
                if !sub.isEmpty { Ink(sub, 12.16, color.opacity(0.85), 800, 16, center: true) }
            }
            .padding(.horizontal, 6).frame(maxWidth: .infinity, minHeight: sub.isEmpty ? 48 : 66)
            .background(Group { if gold { Paper.round(15).fill(v2BallGold) } else { Paper.round(15).fill(coffee) } })
            .overlay(Paper.round(15).stroke(gold ? .clear : chestnut, lineWidth: 1))
        }
        .buttonStyle(.plain).accessibilityIdentifier(label)
    }
}

/// 深色頁首（‹ 活動詳情＋標題＋狀態）；聚餐、登山、騎乘、球類共用。
struct NightHeader: View {
    let title: String
    let tag: String
    var tagColor: Color = night(0xFF86E7C0)
    var tagFill: Color = v2Mint
    let back: () -> Void
    var body: some View {
        HStack(spacing: 9) {
            Button(action: back) {
                Ink("‹ 活動詳情", 14.08, v2Ice, 900).padding(.horizontal, 14).frame(minHeight: 40)
                    .background(Capsule().fill(night(0xFF16233C))).overlay(Capsule().stroke(night(0xFF2A3C5E), lineWidth: 1))
            }
            .buttonStyle(.plain)
            V2Label(title, 20.8, v2Snow, 700, spacing: 0.04, serif: true).frame(maxWidth: .infinity, alignment: .leading)
            if !tag.isEmpty {
                Ink(tag, 12.48, tagColor, 900, 21).padding(.horizontal, 12).padding(.vertical, 5)
                    .background(Capsule().fill(tagFill.opacity(0.14))).overlay(Capsule().stroke(tagFill.opacity(0.55), lineWidth: 1)).fixedSize()
            }
        }
    }
}

struct DinnerBody: View {
    let group: Bool
    let open: (String) -> Void
    @State private var d = V2AppleKt.dinnerPreview()
    @State private var vote = "你投了三杯雞；還可以再投一道，結果週四傳給餐廳備料。"
    @State private var diet = "你目前標記：不吃辣。忌口只給這場聚餐的主辦人與餐廳看，不公開到群組。"
    @State private var solo = "打卡照片只貼這個群組的佈告欄；想讓群外朋友看，再一鍵送 LINE。"
    @State private var team = "訂位、忌口、菜單都齊了；週五 18:00 大D 會提醒還沒出門的人，訂位保留到 18:45。"

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                NightHeader(title: "🍲 聚餐深度頁", tag: "訂位已確認") { open("back") }
                DinnerCard(min: 180, pad: 15) {
                    Ink("老朋友聚餐 · 8 人", 15.68, v2Snow, 800, 24)
                    Ink("週五 12/19 18:30 · 老地方熱炒 包廂 A", 12.8, tan, 700, 22).padding(.top, 8)
                    Ink("保留至 18:45", 13.76, v2Amber, 900, 23).frame(maxWidth: .infinity, alignment: .trailing).padding(.top, 6)
                    V2Label("訂金 NT$1,000 小芬先付、抵消費；忌口已先傳餐廳：2 人不吃辣、1 人花生過敏、1 人吃素，上菜前店家會再確認。", 13.12, tan, 400, 21,
                            strong: ["2 人不吃辣、1 人花生過敏、1 人吃素"], strongColor: v2Snow).padding(.horizontal, 2).padding(.top, 8).padding(.bottom, 12)
                }
                .padding(.top, 13)
                if group { groupCards } else { soloCards }
            }
            .padding(.horizontal, 16).padding(.top, 16).padding(.bottom, 22)
        }
        .background(LinearGradient(colors: [night(0xFF3A1D0F), night(0xFF170D07), night(0xFF1E110A)], startPoint: .top, endPoint: .bottom))
        .accessibilityIdentifier(group ? "dinnergroupBody" : "dinnerBody")
    }

    private var dishes: [String] { d.detail.dishes }

    @ViewBuilder private var soloCards: some View {
        let counts = v2Ints(d.tallyCounts), order = v2Ints(d.tallyDishes)
        let mine = v2Ints(d.mine)
        let top = counts.first ?? 1
        DinnerCard(min: 417) {
            DinnerTitle(title: "🗳 我的點餐投票", sub: "每人可投 2 道 · 週四截止")
            ForEach(Array(dishes.enumerated()), id: \.offset) { i, dish in
                let selected = mine.contains(Int32(i))
                let n = order.firstIndex(of: Int32(i)).map { counts[$0] } ?? 0
                Button {
                    let next = d.vote(i: Int32(i))
                    let picked = v2Ints(next.mine)
                    if next == d { vote = "每人最多投 2 道——先取消一道，再投「%s」。".tr.v2Format(dish.tr) }
                    else if picked.isEmpty { vote = "你還沒投——點上面任一道就好，週四截止前大D 只私下提醒你一次。" }
                    else { vote = "你投了：%s（%d／2 道）；結果週四傳給餐廳備料。".tr.v2Format(picked.map { dishes[Int($0)].tr }.joined(separator: "、"), "\(picked.count)") }
                    d = next
                } label: {
                    ZStack(alignment: .leading) {
                        GeometryReader { geo in Rectangle().fill(night(0xFFE8A33D).opacity(0.22)).frame(width: geo.size.width * CGFloat(n) / CGFloat(max(top, 1))) }
                        HStack {
                            VStack(alignment: .leading, spacing: 0) {
                                Ink((selected ? "✓ " : "") + dish.tr, 15.68, night(0xFFF6E8D8), 900)
                                Ink(dishNotes[safe: i] ?? "", 12.16, tan)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            Ink("%d 票".tr.v2Format("\(n)"), 16.8, v2Amber, 900)
                        }
                        .padding(.horizontal, 15)
                    }
                    .frame(minHeight: 66.5).background(coffee).clipShape(Paper.round(14))
                    .overlay(Paper.round(14).stroke(selected ? v2Amber : toastBrown, lineWidth: selected ? 2 : 1))
                }
                .buttonStyle(.plain).padding(.top, 9)
            }
            DinnerNote(text: vote, status: true).padding(.top, 12).padding(.bottom, 14)
        }
        .padding(.top, 13)
        DinnerCard(min: 217) {
            DinnerTitle(title: "🚫 我的忌口", sub: "點了就同步給主辦人與餐廳")
            ChipFlow(spacing: 8) {
                ForEach(Array(DinnerPreview.companion.options.enumerated()), id: \.offset) { i, opt in
                    let on = d.restrictions.contains(opt)
                    Button {
                        let next = d.toggle(i: Int32(i))
                        d = next
                        diet = next.restrictions.isEmpty ? "你目前沒有標記忌口；有需要隨時點上面就好。"
                            : "你目前標記：%s。已同步給主辦人小芬與餐廳備註，不公開到群組。".tr.v2Format(next.restrictions.map(\.tr).joined(separator: "、"))
                    } label: {
                        Ink((on ? "✓ " : "") + opt.tr, 14.72, on ? v2Snow : tan, 900).padding(.horizontal, 16).frame(minHeight: 44)
                            .background(Capsule().fill(on ? Paper.red : coffee)).overlay(Capsule().stroke(on ? night(0xFFE86A73) : chestnut, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.top, 11)
            DinnerNote(text: diet).padding(.top, 10).padding(.bottom, 12)
        }
        .padding(.top, 11)
        HStack(alignment: .top, spacing: 10) {
            ForEach(0..<2, id: \.self) { i in
                DinnerCard(min: 180, pad: 14) {
                    Ink(i == 0 ? "🧾 我的分帳" : "🔥 這餐熱量估算", 14, tan, 900, 23)
                    HStack(alignment: .bottom, spacing: 3) {
                        Ink(i == 0 ? "NT$" + (v2Nums(d.detail.split(count: 8))[safe: 5].map(String.init) ?? "") : "850", 27.52, v2Snow, 900, 36)
                        if i == 1 { Ink("大卡", 16, v2Steel, 800, 30) }
                    }
                    .padding(.top, 4)
                    V2Label(i == 1 ? "依你投的菜估算，AI 估算僅供參考" : d.paid ? "總額 NT$4,960 ÷ 8 人 · 你已付清" : "總額 NT$4,960 ÷ 8 人 · 你還沒付",
                            12.32, tan, 700, 17.6, strong: ["AI 估算", "還沒付", "已付清"], strongColor: sand).frame(minHeight: 35, alignment: .top)
                    if i == 0 {
                        DinnerButton(label: d.paid ? "✓ 已付 NT$620" : "我已付給小芬") {
                            d = d.pay(); solo = "✓ 分帳完成：NT$620 已付給小芬，群組分帳總表同步更新；還沒付的人大D 私下提醒。"
                        }
                        .padding(.top, 5.5).padding(.bottom, 14)
                    } else {
                        DinnerButton(label: d.logged ? "✓ 已記入飲食" : "記入我的飲食", gold: false) {
                            d = d.log(); solo = "✓ 這餐約 850 大卡已記入你的飲食（AI 估算）；只進你自己的飲食記錄，不分享到群組。"
                        }
                        .padding(.top, 5.5).padding(.bottom, 14)
                    }
                }
            }
        }
        .padding(.top, 11)
        DinnerCard(min: 289) {
            DinnerTitle(title: "📸 我的美食打卡", sub: "貼上老朋友佈告欄")
            ChipFlow(spacing: 9) {
                ForEach(Array(d.detail.photos.enumerated()), id: \.offset) { i, p in
                    let from: [UInt32] = [0xFFE8A33D, 0xFF2E7D5B, 0xFF2A9BC4, 0xFFC62F3B, 0xFFB8860B, 0xFFE86A73]
                    let to: [UInt32] = [0xFFC62F3B, 0xFF7DAA63, 0xFF17779E, 0xFF7A3B2E, 0xFF5B4A8A, 0xFFB8860B]
                    let k = min(5, i)
                    VStack(alignment: .leading, spacing: 0) {
                        Spacer(minLength: 0)
                        Ink(p.caption, 14, v2Snow, 900)
                        Ink(i == 0 ? "你拍的 · 18:52" : i == 1 ? "你拍的 · 19:05" : "你拍的 · 剛剛", 11.52, v2Snow, 800, 16)
                    }
                    .padding(9).frame(width: 98, height: 86, alignment: .leading)
                    .background(Paper.round(14).fill(LinearGradient(colors: [Color(argb: from[k]), Color(argb: to[k])], startPoint: .topLeading, endPoint: .bottomTrailing)))
                }
            }
            .padding(.top, 12)
            DinnerButton(label: "📸 拍照打卡", sub: "大D 自動辨識菜名與熱量，確認後才貼佈告欄") {
                let next = d.photo()
                if next != d {
                    d = next
                    solo = "📸 「%s」打卡完成，已貼上老朋友佈告欄；共 %d 張。".tr.v2Format((next.detail.photos.last?.caption ?? "").tr, "\(next.detail.photos.count)")
                }
            }
            .padding(.top, 12)
            DinnerNote(text: solo, status: true).padding(.top, 12).padding(.bottom, 12)
        }
        .padding(.top, 11)
    }

    @ViewBuilder private var groupCards: some View {
        let colors: [UInt32] = [0xFF2E7D5B, 0xFF17779E, 0xFFC62F3B, 0xFF7A5A06, 0xFF5B4A8A, 0xFFB8860B, 0xFF2A9BC4, 0xFF8A5A2B]
        let arrivals = ["已到店 · 18:12", "已到店 · 18:20", "已到店 · 18:24", "已到店 · 18:26", "已到店 · 18:28", "約 10 分鐘到", "約 15 分鐘到", "還沒回覆"]
        let counts = v2Ints(d.tallyCounts), order = v2Ints(d.tallyDishes)
        let names = DinnerPreview.companion.names
        let me = Int(DinnerPreview.companion.ME)
        ForEach(0..<4, id: \.self) { k in
            DinnerCard(min: [346, 538, 591, 566][k]) {
                switch k {
                case 0: DinnerTitle(title: "🗳 點餐投票結果", sub: "7／8 人已投 · 前兩名進菜單")
                case 1: DinnerTitle(title: "🚫 全員忌口彙整", sub: "已傳餐廳備註")
                case 2: DinnerTitle(title: "📍 到店狀態", sub: "5／8 人已到")
                default:
                    Ink("🧾 分帳總表", 16, v2Snow, 800, 27)
                    Ink("總額 NT$4,960 · 每人 NT$620 · 已付 %d／8 人".tr.v2Format("\(d.paidCount)"), 12, biscuit, 800, 22)
                        .frame(maxWidth: .infinity, alignment: .trailing).padding(.top, 6)
                }
                let count = k == 0 ? 4 : 8
                ForEach(0..<count, id: \.self) { i in
                    let id = i + 1
                    let onMenu = i < 2
                    let paid = d.isPaid(person: Int32(id))
                    let dish = Int(order[safe: i] ?? 0)
                    let main = k == 0 ? dishes[dish].tr + (onMenu ? " · 進菜單".tr : "") : id == me ? "你（你）".tr : names[i].tr
                    let sub: String = k == 0 ? dishNotes[safe: dish] ?? "" : k == 1 ? (d.dietOf(person: Int32(id)) ?? (id == me ? "無忌口" : "還沒填忌口"))
                        : k == 2 ? arrivals[i] : (i == 0 ? "NT$620 · 先墊訂金與餐費" : "NT$620")
                    let badge: String = k == 0 ? "%d 票".tr.v2Format("\(counts[safe: i] ?? 0)") : k == 1 ? (i == 7 ? "待填" : "已彙整")
                        : k == 2 ? (i < 5 ? "已到" : i == 7 ? "未回" : "路上") : (paid ? "已付" : "未付")
                    let shade: Color = (1...2).contains(k) && i == 7 ? v2Coral : (k == 0 && !onMenu) || (k == 2 && i >= 5) || (k == 3 && !paid) ? v2Amber : v2Mint
                    let text: Color = shade == v2Mint ? night(0xFF86E7C0) : shade == v2Coral ? night(0xFFFF9B9B) : v2Amber
                    if i > 0 { Rectangle().fill(night(0xFF3A2415)).frame(height: 1) }
                    HStack(spacing: 10) {
                        Circle().fill(k == 0 ? (onMenu ? Paper.red : chestnut) : Color(argb: colors[i])).frame(width: 36, height: 36)
                            .overlay(Ink(k == 0 ? "\(id)" : String(names[i].tr.prefix(1)), 14, v2Snow, 900))
                        VStack(alignment: .leading, spacing: 0) {
                            Ink(main, 16, v2Snow, 900, 22)
                            Ink(sub, 12.32, tan, 700, 18)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        Ink(badge, 13.12, text, 900, 21).padding(.horizontal, 11).padding(.vertical, 5).background(Capsule().fill(shade.opacity(0.15)))
                    }
                    .frame(minHeight: i == count - 1 ? 51 : 60.3).padding(.top, i == count - 1 ? 9 : 0)
                }
                if k == 0 || k == 2 {
                    DinnerNote(text: k == 0 ? "前兩名直接進菜單；平手大D 請主辦人決定，不自己拍板。" : "位置只在聚餐前後共享，到店自動停止；遲到的人大D 私下問，不在群組催。").padding(.top, 12)
                }
                Spacer().frame(height: 14)
            }
            .padding(.top, k == 0 ? 13 : 11)
        }
        HStack(spacing: 9) {
            DinnerButton(label: "🔔 私下提醒未投票", sub: "只找還沒投的人") {
                team = "✓ 已私下提醒俊傑投點餐票（還沒投的人只有他）；其他 7 人完全不收到，群組不點名。"
            }
            DinnerButton(label: "🧾 私下提醒未繳費", sub: "不在群組點名", gold: false) {
                team = d.unpaid.isEmpty ? "✓ 全員都繳清了，不用提醒。"
                    : "✓ 已私下提醒未繳費的 %s（每人 NT$620 給小芬）；不在群組公開點名。".tr.v2Format(d.unpaid.map(\.tr).joined(separator: "、"))
            }
        }
        .padding(.top, 12)
        Ink(team, 14.5, night(0xFF9FD8B4), 800, 23).padding(.horizontal, 2).padding(.top, 12)
    }
}

/// 已存活動的聚餐頁（Android `SavedDinner`）：資料都經 talkcore DinnerModule 動作改。
struct SavedDinner: View {
    let state: V2Workspace
    let e: V2Event
    let actor: Int32
    let solo: Bool
    let save: V2SaveOk
    let now: Int64
    @State private var fields: [String: String] = [:]

    private var d: DinnerDetail? { state.data(actor: actor, id: e.id, solo: solo, module: e.info.module) as? DinnerDetail }

    private func send(_ a: ModuleAction) -> Bool {
        let me = actor, id = e.id, s = solo, t = now
        return save { try $0.actChecked(actor: me, id: id, solo: s, action: a, now: t) }
    }

    var body: some View {
        if let d {
            let active = e.phase != V2Phase.cancelled && e.phase != V2Phase.done
            let editor = active && (solo || actor == e.host)
            let members = state.groups.first { $0.id == e.group }.map { v2Ints($0.members) } ?? []
            let going = v2Ints(e.going)
            let diners = solo ? [actor] : (going.isEmpty ? v2Ints(e.audience) : going).filter { members.contains($0) }
            VStack(spacing: 12) {
                DinnerCard {
                    DinnerTitle(title: e.title, sub: d.booking != nil ? "訂位已確認" : "")
                    DinnerNote(text: d.booking?.place ?? e.place)
                    if editor && d.booking == nil && !e.place.isEmpty && e.place.count <= 160 && (1...100).contains(diners.count) {
                        field("booking", "HH:mm", 5) { value in
                            let parts = value.split(separator: ":").compactMap { Int($0) }
                            guard parts.count == 2, (0..<24).contains(parts[0]), (0..<60).contains(parts[1]) else { return false }
                            var c = Calendar.current.dateComponents([.year, .month, .day], from: Date(timeIntervalSince1970: Double(e.day) * 86400 - Double(TimeZone.current.secondsFromGMT())))
                            c.hour = parts[0]; c.minute = parts[1]
                            let ms = Int64((Calendar.current.date(from: c) ?? Date()).timeIntervalSince1970 * 1000)
                            return send(V2AppleKt.dinnerBook(place: e.place, seats: Int32(diners.count), holdUntil: ms))
                        }
                    }
                    if let b = d.booking {
                        let f = DateFormatter()
                        let _ = f.dateFormat = "HH:mm"
                        DinnerNote(text: f.string(from: Date(timeIntervalSince1970: Double(b.holdUntil) / 1000)))
                    }
                    Spacer().frame(height: 11)
                }
                DinnerCard {
                    DinnerTitle(title: "🗳 我的點餐投票", sub: "\(d.votersCount())／\(diners.count)")
                    if editor && d.dishes.isEmpty {
                        field("menu", "菜單偏好", 819) { value in
                            let dishes = value.split(whereSeparator: { "、,，".contains($0) }).map { $0.trimmingCharacters(in: .whitespaces) }
                            guard (1...20).contains(dishes.count), Set(dishes).count == dishes.count, dishes.allSatisfy({ !$0.isEmpty && $0.count <= 40 }) else { return false }
                            return send(V2AppleKt.dinnerMenu(dishes: dishes))
                        }
                    }
                    let mine = v2Ints(d.votesOf(person: actor)).map(Int.init)
                    let order = v2Ints(d.tallyDishes()).map(Int.init), counts = v2Ints(d.tallyCounts())
                    ForEach(Array(order.enumerated()), id: \.offset) { k, i in
                        let label = (mine.contains(i) ? "✓ " : "") + d.dishes[i] + " · \(counts[k])"
                        if active && d.voteOpen(now: now) && (mine.contains(i) || mine.count < Int(d.picks)) {
                            DinnerButton(label: label, gold: mine.contains(i)) {
                                let next = mine.contains(i) ? mine.filter { $0 != i } : mine + [i]
                                _ = send(V2AppleKt.dinnerVote(dishes: next.map { KotlinInt(int: Int32($0)) }))
                            }
                            .padding(.top, 6)
                        } else { DinnerNote(text: label) }
                    }
                    Spacer().frame(height: 11)
                }
                DinnerCard {
                    DinnerTitle(title: "🚫 我的忌口", sub: "")
                    let items = (d.dietOf(person: actor) ?? "").split(separator: "、").map(String.init)
                    if let mine = d.dietOf(person: actor) { DinnerNote(text: mine) }
                    if active {
                        ForEach(DinnerPreview.companion.options, id: \.self) { opt in
                            DinnerButton(label: opt, gold: items.contains(opt)) {
                                let value = (items.contains(opt) ? items.filter { $0 != opt } : items + [opt]).joined(separator: "、")
                                if value.count <= 300 { _ = send(DinnerAction.Diet(text: value)) }
                            }
                            .padding(.top, 6)
                        }
                    }
                    Spacer().frame(height: 11)
                }
                DinnerCard {
                    DinnerTitle(title: "分帳", sub: "NT$\(d.expense)")
                    ForEach(diners, id: \.self) { person in
                        let paid = d.isPaid(person: person)
                        let label = (paid ? "✓ " : "") + v2Name(person)
                        if editor { DinnerButton(label: label, gold: paid) { _ = send(DinnerAction.Paid(person: person, paid: !paid)) }.padding(.top, 6) }
                        else { DinnerNote(text: label) }
                    }
                    Spacer().frame(height: 11)
                }
                DinnerCard {
                    DinnerTitle(title: "📸 我的美食打卡", sub: "\(d.photos.count)")
                    ForEach(Array(d.photos.enumerated()), id: \.offset) { DinnerNote(text: $1.caption) }
                    if active && d.photos.count < 100 { field("photo", "📸 拍照打卡", 60) { send(DinnerAction.Photo(caption: $0)) } }
                    Spacer().frame(height: 11)
                }
            }
            .padding(12).background(coffee)
        }
    }

    @ViewBuilder private func field(_ tag: String, _ placeholder: String, _ max: Int, submit: @escaping (String) -> Bool) -> some View {
        let value = fields[tag] ?? ""
        TextField("", text: Binding(get: { value }, set: { fields[tag] = String($0.prefix(max)) }),
                  prompt: Text(placeholder.tr).foregroundColor(tan))
            .foregroundStyle(v2Snow).padding(.vertical, 12).accessibilityIdentifier(tag)
        if !value.trimmingCharacters(in: .whitespaces).isEmpty {
            DinnerButton(label: "儲存") { if submit(value.trimmingCharacters(in: .whitespaces)) { fields[tag] = "" } }
        }
    }
}
