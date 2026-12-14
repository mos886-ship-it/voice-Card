import SwiftUI
import TalkCore

/// 對話頁（照 Android `V2Conversations.kt`）：一對一與群組合併，照最近訊息排；沒有群組也沒有好友時放範例對話。

let v2DemoNames: [Int: String] = [0: "我們這一家", 1: "週六登山團", 2: "週三羽球夜", 3: "老朋友聚餐",
                                  10: "秀蘭阿姨", 11: "建宏", 12: "媽媽", 13: "弟弟", 14: "阿嬤", 15: "阿哲", 16: "小芬", 17: "阿凱", 18: "美玲"]
private let demoLines: [Int: String] = [0: "媽媽：禮拜日來食飯，毋通袂記得喔！", 12: "藥袋照片我傳給你了", 1: "阿哲：集合改 7:30，記得確認",
                                        15: "裝備清單我整理好了", 3: "投票中：週五 18:00 截止"]
private let demoTimes: [Int: String] = [0: "09:32", 12: "09:05", 1: "昨天", 15: "昨天", 3: "週二"]

func v2Inbox(_ state: V2Workspace, _ actor: Int32) -> [V2Conversation] {
    let noGroups = !state.groups.contains { $0.members.contains(KotlinInt(int: actor)) }
    var samples: [KotlinInt: KotlinInt] = [:]
    if noGroups && state.chatFriends(actor: actor).isEmpty {
        for k in demoLines.keys {
            samples[KotlinInt(int: V2ConversationsKt.previewRoom(actor: actor, index: Int32(k)))] = KotlinInt(int: k == 0 ? 2 : k == 12 ? 1 : 0)
        }
    }
    return state.conversations(actor: actor, previews: samples)
}

func v2UnreadChats(_ state: V2Workspace, _ actor: Int32) -> Int { v2Inbox(state, actor).reduce(0) { $0 + Int($1.unread) } }

func v2PreviewIndex(_ room: Int32) -> Int { room <= -10000 ? Int(-room % 100) : -1 }

/// 聊天室標題：群組名、範例對話名、一對一的好友名。
func v2ChatTitle(_ state: V2Workspace, _ actor: Int32, _ id: Int32) -> String {
    if id > 0 { return state.groups.first { $0.id == id && $0.members.contains(KotlinInt(int: actor)) }?.name ?? "" }
    if id <= -10000 { return (v2DemoNames[v2PreviewIndex(id)] ?? "").tr }
    let peer = state.chatFriends(actor: actor).first { (try? state.directRoomChecked(actor: actor, peer: $0.int32Value)) == id }
    return peer.map { v2Name($0.int32Value) } ?? ""
}

/// 範例對話的歷史（照 Android `PreviewHistory`）。
struct PreviewHistory: View {
    let room: Int32
    var body: some View {
        let index = v2PreviewIndex(room)
        let rows: [(String, String)] = index == 0
            ? [("媽媽", "禮拜日來食飯，毋通袂記得喔！"), ("弟弟", "我帶水果，六點半到。")]
            : demoLines[index].map { [(v2DemoNames[index] ?? "", $0)] } ?? []
        ForEach(Array(rows.enumerated()), id: \.offset) { i, row in
            ChatBubble(name: row.0.tr, mine: false, color: i == 0 ? Paper.blue : Paper.green) {
                V2Label(row.1, 14.88, Paper.navy, 400, 24.5)
                if index == 0 && i == 0 {
                    TranslationDivider()
                    V2Label("台語 → 國語：星期天來吃飯，不要忘記喔！", 12.8, Paper.muted, 400, 21)
                }
            }
        }
    }
}

struct ChatsBody: View {
    let state: V2Workspace
    let actor: Int32
    let save: V2Save
    let open: (String) -> Void
    @State private var query = ""

    private func preview(_ c: V2Conversation) -> String {
        guard let msg = c.last else { return (demoLines[v2PreviewIndex(c.room)] ?? "").tr }
        if msg.recalled { return "已收回".tr }
        return (c.room > 0 ? v2Name(msg.author) + "：" : "") + msg.text
    }

    var body: some View {
        let rooms = v2Inbox(state, actor)
        let unread = rooms.reduce(0) { $0 + Int($1.unread) }
        let q = query.trimmingCharacters(in: .whitespaces)
        let filtered = rooms.filter { q.isEmpty || (v2ChatTitle(state, actor, $0.room) + " " + preview($0)).localizedCaseInsensitiveContains(q) }
        let suggestRoom = V2ConversationsKt.previewRoom(actor: actor, index: 0)
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                EveryoneTabs(active: 2, invitations: Int(state.pendingFriends(actor: actor)), unread: unread, open: open)
                ContactSearch(label: "🔍 搜尋對話", query: $query)
                ContactActions(first: "＋ 新對話", firstSmall: "選好友或群組開始聊", second: "📞 通話翻譯", secondSmall: "選好友直接打，國台客互譯",
                               equalHeight: true) { _ in open("friends") }
                if state.chatSuggestions[KotlinInt(int: actor)] == nil && rooms.contains(where: { $0.room == suggestRoom }) {
                    ContactsCard(pending: true) {
                        HStack(spacing: 5) { V2Label("大D 待你確認", 16, Paper.navy, 700, 27); CountDot(count: 1, size: 24, muted: false) }
                            .padding(.top, 8).padding(.bottom, 6)
                        VStack(alignment: .leading, spacing: 10) {
                            HStack(spacing: 12) {
                                Paper.round(14).fill(Paper.navy).frame(width: 44, height: 44).overlay(V2Label("D", 17, Paper.gold, 900, literal: true))
                                ContactLine(title: "從「我們這一家」擷取到活動", sub: "週日晚餐 18:30 阿嬤家 · 加入群組活動嗎？重要訊息送出前先經管理者確認", wrap: true)
                            }
                            ContactButtons(first: "加入活動", second: "忽略") { i in
                                save { $0.withChatSuggestion(actor: actor, accept: i == 0) }
                                if i == 0 { open("activity") }
                            }
                        }
                        .padding(.horizontal, 2).padding(.vertical, 13)
                    }
                    .padding(.top, 12)
                }
                VStack(alignment: .leading, spacing: 0) {
                    V2Label("最近對話", 16, Paper.navy, 700, 23)
                    V2Label("未讀 {0} 則 · 一對一與群組合併，照最近訊息排".trf(String(unread)), 13.44, Paper.muted, 700, 20, literal: true)
                }
                .padding(.leading, 2).padding(.top, 26).padding(.bottom, 9)
                if !filtered.isEmpty {
                    ContactsCard {
                        ForEach(Array(filtered.enumerated()), id: \.offset) { pos, c in
                            if pos > 0 { HairLine() }
                            row(c, first: pos == 0)
                        }
                    }
                }
                if let c = filtered.first {
                    let name = v2ChatTitle(state, actor, c.room)
                    HStack {
                        V2Label("正在看：".tr + name, 17, Paper.navy, 700, maxLines: 1, literal: true).frame(maxWidth: .infinity, alignment: .leading)
                        RoomIcon(icon: "📹", label: "視訊通話") { open("video/\(c.room)") }
                    }
                    .frame(minHeight: 40).padding(.top, 16)
                    if c.room <= -10000 { PreviewHistory(room: c.room) }
                    if c.last != nil { V2Label(preview(c), 16, Paper.navy, 700, maxLines: 3, literal: true).padding(.top, 8) }
                    Button { open("chat/\(c.room)") } label: {
                        HStack(spacing: 9) {
                            V2Label("說話或打字，大D 即時翻譯…", 16, Paper.muted, 400, 23).frame(maxWidth: .infinity, alignment: .leading)
                            ForEach(["🎙", "📷"], id: \.self) { icon in
                                Circle().fill(Paper.card).frame(width: 40, height: 40).overlay(Circle().stroke(Paper.line, lineWidth: 1))
                                    .overlay(V2Label(icon, 16, Paper.navy, 700, literal: true))
                            }
                        }
                        .padding(.horizontal, 15).frame(minHeight: 72)
                        .background(Paper.round(18).fill(Paper.card)).overlay(Paper.round(18).stroke(Paper.line, lineWidth: 1))
                    }
                    .buttonStyle(.plain).padding(.top, 14)
                    .accessibilityIdentifier("訊息")
                }
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("chatBody")
    }

    private func row(_ c: V2Conversation, first: Bool) -> some View {
        let name = v2ChatTitle(state, actor, c.room)
        let idx = v2PreviewIndex(c.room)
        let group = c.room > 0 || (0...3).contains(idx)
        let color: Color = [1, 15].contains(idx) ? Paper.green : idx == 3 ? Paper.red : Paper.blue
        let time: String = c.last.map { m in
            if m.sentAt == 0 { return "" }
            let f = DateFormatter(); f.dateFormat = "HH:mm"; return f.string(from: Date(timeIntervalSince1970: Double(m.sentAt) / 1000))
        } ?? (demoTimes[idx] ?? "").tr
        let tag = group ? color : v2Tint(0xFF7A5A06)
        let symbol = [0: "家", 1: "山", 3: "友", 15: "哲"][idx] ?? String(name.prefix(1))
        return Button { open("chat/\(c.room)") } label: {
            HStack(spacing: 12) {
                ContactAvatar(symbol: symbol, color: color)
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 7) {
                        V2Label(name, 13.6, Paper.muted, 800, 19, maxLines: 1, literal: true)
                        V2Label(group ? "群組" : "一對一", 13.6, tag, 800, 19)
                            .padding(.horizontal, 9).padding(.vertical, 2)
                            .background(Capsule().fill(group ? tag.opacity(0.12) : v2Tint(0xFFF1E2BC)))
                    }
                    V2Label(preview(c), 13.6, Paper.muted, 400, 20, maxLines: 1, literal: true)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                VStack(alignment: .trailing, spacing: 0) {
                    V2Label(time, 13.6, Paper.muted, 400, 20, literal: true)
                    if c.unread > 0 {
                        Capsule().fill(Paper.red).frame(minWidth: 34).frame(height: 24)
                            .overlay(V2Label(String(c.unread), 13.6, Paper.muted, 900, literal: true))
                            .fixedSize().padding(.top, 31)
                    }
                }
            }
            .padding(.horizontal, 2)
            .frame(minHeight: c.unread > 0 ? 102.5 : 71)
            .background(Paper.round(12).fill(first ? Paper.cream : .clear))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(name)
    }
}
