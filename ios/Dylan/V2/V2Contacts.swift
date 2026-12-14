import SwiftUI
import TalkCore

/// 聯絡人共用元件與群組頁（照 Android `V2Contacts.kt`）。

/// 群組／好友／對話三個分頁。
struct EveryoneTabs: View {
    let active: Int
    let invitations: Int
    let unread: Int
    let open: (String) -> Void
    var body: some View {
        HStack(spacing: 5) {
            ForEach(0..<3, id: \.self) { i in
                Button { open(["groups", "friends", "chats"][i]) } label: {
                    HStack(spacing: 4) {
                        Bird(["groups", "friends", "chat"][i], 24)
                        V2Label(["群組", "好友", "對話"][i], 15.52, i == active ? Paper.card : Paper.second, 900)
                        if i == 1 && invitations > 0 { CountDot(count: invitations, size: 20) }
                        if i == 2 && unread > 0 { CountDot(count: unread, size: 20) }
                    }
                    .frame(maxWidth: .infinity, minHeight: 46)
                    .background(Capsule().fill(i == active ? Paper.navy : .clear).shadow(color: .black.opacity(i == active ? 0.2 : 0), radius: 3, y: 1.5))
                    .contentShape(Capsule())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(i == active ? .isSelected : [])
            }
        }
        .padding(6)
        .background(Capsule().fill(Paper.inset))
        .overlay(Capsule().stroke(Paper.darkLine, lineWidth: 1.14))
        .padding(.bottom, 16)
    }
}

struct ContactSearch: View {
    let label: String
    @Binding var query: String
    @FocusState private var focused: Bool
    var body: some View {
        TextField("", text: $query, prompt: Text(label.tr).foregroundColor(v2Tint(0xFF757575)))
            .focused($focused)
            .font(.system(size: 15.2)).foregroundStyle(v2Tint(0xFF1D2739))
            .padding(.horizontal, 19).frame(minHeight: 48)
            .background(Capsule().fill(Paper.card))
            .overlay(Capsule().stroke(v2Tint(0xFFF1E2BC), lineWidth: focused ? 3 : 0).padding(-1.5))
            .overlay(Capsule().stroke(focused ? Paper.gold : Paper.darkLine, lineWidth: 1.14))
            .accessibilityIdentifier("contactSearch")
    }
}

/// 兩顆大按鈕（深藍、金）。
struct ContactActions: View {
    let first, firstSmall, second, secondSmall: String
    var equalHeight = false
    let click: (Int) -> Void
    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            ForEach(0..<2, id: \.self) { i in
                Button { click(i) } label: {
                    VStack(spacing: 2) {
                        V2Label(i == 0 ? first : second, 16, Paper.card, 900, 23)
                        V2Label(i == 0 ? firstSmall : secondSmall, 12.48, Paper.card.opacity(0.85), 500, 18, align: .center)
                    }
                    .frame(maxWidth: .infinity, maxHeight: equalHeight ? .infinity : nil, alignment: .top)
                    .padding(12)
                    .background(Paper.round(16).fill(i == 0 ? Paper.navy : Paper.gold))
                }
                .buttonStyle(.plain)
            }
        }
        .fixedSize(horizontal: false, vertical: equalHeight)
        .padding(.top, 12)
    }
}

/// 聯絡人卡（pending＝待處理的淡金卡）。
struct ContactsCard<Content: View>: View {
    var pending = false
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, pending ? 16 : 15).padding(.vertical, pending ? 9 : 3)
            .background(Paper.round(18).fill(pending ? v2Tint(0xFFFFFBF0) : Paper.card).shadow(color: .black.opacity(0.12), radius: 1.5, y: 1))
            .overlay(Paper.round(18).stroke(pending ? Paper.goldFrame : Paper.line, lineWidth: 1.14))
    }
}

struct ContactTitle: View {
    let title: String
    let count: String
    var body: some View {
        HStack(spacing: 8) {
            V2Label(title, 16, Paper.navy, 900)
            if !count.isEmpty { V2Label(count, 13.44, Paper.muted, 700) }
        }
        .padding(.top, 26).padding(.bottom, 8.7).padding(.horizontal, 2)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct ContactAvatar: View {
    let symbol: String
    let color: Color
    var badge = 0
    var body: some View {
        Paper.round(14).fill(color).frame(width: 44, height: 44)
            .overlay(V2Label(symbol, 16.8, Paper.card, 900, literal: true))
            .overlay(alignment: .topTrailing) {
                if badge > 0 {
                    CountDot(count: badge, size: 24).overlay(Circle().stroke(Paper.card, lineWidth: 2)).offset(x: 7, y: -7)
                }
            }
    }
}

struct ContactLine: View {
    let title: String
    let sub: String
    var wrap = false
    var literal = false
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            V2Label(title, 16.32, Paper.navy, 700, 22.85, maxLines: 1, literal: literal)
            V2Label(sub, 13.6, Paper.muted, 400, 19.72, maxLines: wrap ? nil : 1, literal: literal)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct ContactButtons: View {
    let first, second: String
    let action: (Int) -> Void
    var body: some View {
        HStack(spacing: 8) {
            Spacer(minLength: 0)
            ForEach(0..<2, id: \.self) { i in
                Button { action(i) } label: {
                    V2Label(i == 0 ? first : second, 14.08, i == 0 ? Paper.card : Paper.second, 900, 20)
                        .padding(.horizontal, 16).padding(.vertical, 10).frame(minHeight: 42)
                        .background(Capsule().fill(i == 0 ? Paper.gold : Paper.card))
                        .overlay(Capsule().stroke(i == 0 ? Paper.gold : Paper.darkLine, lineWidth: 1.14))
                }
                .buttonStyle(.plain)
            }
        }
    }
}

struct ContactIcons: View {
    let first, second: String
    let action: (Int) -> Void
    var body: some View {
        VStack(spacing: 6) {
            ForEach(0..<2, id: \.self) { i in
                Button { action(i) } label: {
                    Circle().fill(Paper.ground).frame(width: 40, height: 40)
                        .overlay(Circle().stroke(Paper.darkLine, lineWidth: 1.14))
                        .overlay(V2Label(i == 0 ? first : second, 15.2, Paper.navy, 400, literal: true))
                }
                .buttonStyle(.plain)
                .accessibilityLabel(i == 0 ? "對話".tr : first == "💬" && second == "📞" ? "通話".tr : "佈告".tr)
            }
        }
    }
}

/// 群組頁。
struct GroupsBody: View {
    let state: V2Workspace
    let actor: Int32
    let save: V2Save
    let open: (String) -> Void
    @State private var query = ""

    private let names = ["我們這一家", "週六登山團", "週三羽球夜", "老朋友聚餐"]
    private let colors = [Paper.blue, Paper.green, Paper.gold, Paper.red]
    private let avatars = ["家", "山", "球", "友"]

    var body: some View {
        let hiking = state.hikingConfirmed.contains(KotlinInt(int: actor))
        let voted = state.resolved(actor: actor, index: 1)
        let count = [hiking, voted].filter { !$0 }.count
        let lines = ["7 人 · 週日晚餐 6/7 已確認", "12 人 · 陽明山集合待確認", "10 人 · 週三 20:00 已確認",
                     voted ? "8 人 · 投票還差 2 人 · 週五截止" : "8 人 · 投票還差 3 人 · 週五截止"]
        let q = query.trimmingCharacters(in: .whitespaces)
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                EveryoneTabs(active: 0, invitations: Int(state.pendingFriends(actor: actor)), unread: v2UnreadChats(state, actor), open: open)
                ContactSearch(label: "🔍 搜尋群組", query: $query)
                ContactActions(first: "＋ 建立群組", firstSmall: "不選類型，三步完成", second: "⛓ 加入群組", secondSmall: "LINE／QR／邀請碼") {
                    open($0 == 0 ? "create" : "join")
                }
                ContactsCard(pending: true) {
                    HStack(spacing: 4) {
                        V2Label("待你處理", 16, Paper.navy, 700, 26.4)
                        if count > 0 { CountDot(count: count, size: 24, muted: false) }
                    }
                    .padding(.top, 8).padding(.bottom, 6)
                    ForEach([1, 3], id: \.self) { i in
                        if i == 3 { HairLine() }
                        VStack(alignment: .leading, spacing: 10) {
                            HStack(spacing: 12) {
                                ContactAvatar(symbol: avatars[i], color: colors[i])
                                ContactLine(title: names[i], sub: i == 1 ? "集合改 7:30 · 你還沒確認出席" : "三家餐廳投票中 · 週五 18:00 截止", wrap: true)
                            }
                            if i == 1 && hiking { done("✓ 已確認出席") }
                            else if i == 3 && voted { done("✓ 已投票") }
                            else if i == 1 {
                                ContactButtons(first: "確認出席", second: "看對話") {
                                    if $0 == 0 {
                                        save { $0.withHikingConfirmed(actor: actor) }
                                    } else { open("chat/\(V2ConversationsKt.previewRoom(actor: actor, index: 1))") }
                                }
                            } else {
                                ContactButtons(first: "去投票", second: "看佈告") { open($0 == 0 ? "vote" : "board") }
                            }
                        }
                        .padding(.horizontal, 2).padding(.vertical, 13)
                    }
                }
                .padding(.top, 12)
                ForEach(state.groups.filter { $0.members.contains(KotlinInt(int: actor)) && (q.isEmpty || $0.name.localizedCaseInsensitiveContains(q)) }, id: \.id) { g in
                    ContactsCard {
                        Button { open("group/\(g.id)") } label: {
                            HStack(spacing: 12) {
                                ContactAvatar(symbol: String(g.name.prefix(1)), color: Paper.blue)
                                ContactLine(title: g.name, sub: g.members.map { v2Name(($0 as! KotlinInt).int32Value) }.joined(separator: ", "), literal: true)
                            }
                            .padding(12).contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.top, 12)
                }
                ForEach(0..<3, id: \.self) { section in
                    let indices = [[0], [1, 2], [3]][section]
                    let visible = indices.filter { q.isEmpty || (names[$0].tr + lines[$0].tr).localizedCaseInsensitiveContains(q) }
                    if !visible.isEmpty {
                        ContactTitle(title: ["家庭", "興趣活動", "好友群"][section].tr,
                                     count: ["1 個 · 平安與聚餐優先", "2 個 · 出席與集合在這確認", "1 個 · 聚餐投票與美食打卡"][section].tr)
                        ContactsCard {
                            ForEach(Array(visible.enumerated()), id: \.offset) { pos, i in
                                if pos > 0 { HairLine() }
                                HStack(spacing: 12) {
                                    ContactAvatar(symbol: avatars[i], color: colors[i], badge: [1, hiking ? 1 : 2, 0, voted ? 0 : 1][i])
                                    ContactLine(title: names[i], sub: lines[i]).padding(.trailing, 6)
                                        .contentShape(Rectangle())
                                        .onTapGesture { if i == 0 { open("grouphome") } }
                                    ContactIcons(first: "💬", second: "📌") {
                                        open($0 == 0 ? "chat/\(V2ConversationsKt.previewRoom(actor: actor, index: Int32(i)))" : "board")
                                    }
                                }
                                .padding(.horizontal, 2).padding(.vertical, 13)
                            }
                        }
                    }
                }
                SheetCard {
                    V2Label("每個群組，只看得到自己的事", 16, Paper.navy, 700, 26.4)
                    V2Label("佈告、活動、投票只給該群組成員看；你的飲食、健康、記錄不會因為加入群組就被看到，想分享時逐項選要給哪個群組。看的是下一個活動與待處理，不只是未讀訊息。",
                            14.4, Paper.muted, 400, 23.76).padding(.top, 6)
                }
                .padding(.top, 12)
                WideLink(label: "邀請好友加入群組 ›") { open("friends") }.padding(.top, 14)
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("groupsBody")
    }

    private func done(_ s: String) -> some View {
        V2Label(s, 13.6, Paper.green, 900).frame(maxWidth: .infinity, alignment: .trailing)
    }
}

/// 頁尾的整寬連結鈕。
struct WideLink: View {
    let label: String
    let click: () -> Void
    var body: some View {
        Button(action: click) {
            V2Label(label, 16.32, Paper.second, 900)
                .frame(maxWidth: .infinity, minHeight: 56)
                .background(Paper.round(16).fill(Paper.card))
                .overlay(Paper.round(16).stroke(Paper.darkLine, lineWidth: 1.14))
        }
        .buttonStyle(.plain)
    }
}

/// 模擬身分的名字（照 Android `people`）。
func v2Name(_ id: Int32) -> String { Int(id) >= 0 && Int(id) < v2People.count ? v2People[Int(id)] : "#\(id)" }
