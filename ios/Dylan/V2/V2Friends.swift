import SwiftUI
import TalkCore

/// 好友頁（照 Android `V2Friends.kt`）。
struct FriendsBody: View {
    let state: V2Workspace
    let actor: Int32
    let save: V2Save
    let open: (String) -> Void
    @State private var query = ""

    private let names = ["秀蘭阿姨", "建宏", "媽媽", "弟弟", "阿嬤", "阿哲", "小芬", "阿凱", "美玲"]
    private let avatars = ["蘭", "宏", "媽", "弟", "嬤", "哲", "芬", "凱", "玲"]
    private var colors: [Color] { [Paper.green, Paper.blue, Paper.blue, Paper.green, Paper.gold, Paper.green, Paper.red, Paper.navy, Paper.blue] }
    private let lines = ["在「週六登山團」認識你", "從 LINE 邀請卡加入", "已平安回報 · 家庭群", "週日晚餐已確認", "台語通話 · 即時翻譯",
                         "共同群組 · 登山團", "老朋友聚餐 · 未投票", "羽球夜、老朋友聚餐", "可邀請加入群組"]

    var body: some View {
        let count = Int(state.pendingFriends(actor: actor))
        let q = query.trimmingCharacters(in: .whitespaces)
        let answers = state.sampleFriends[KotlinInt(int: actor)] as? [KotlinInt: KotlinBoolean] ?? [:]
        let friends = state.chatFriends(actor: actor).map { $0.int32Value }.filter { q.isEmpty || v2Name($0).localizedCaseInsensitiveContains(q) }
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                EveryoneTabs(active: 1, invitations: count, unread: v2UnreadChats(state, actor), open: open)
                ContactSearch(label: "🔍 搜尋好友", query: $query)
                ContactActions(first: "＋ 加好友", firstSmall: "LINE／QR／邀請連結", second: "▦ 我的 QR", secondSmall: "讓朋友掃我加入") {
                    open($0 == 0 ? "friendRequests" : "myQr")
                }
                ContactsCard(pending: true) {
                    HStack(spacing: 4) {
                        V2Label("好友邀請", 16, Paper.navy, 700, 26.4)
                        if count > 0 { CountDot(count: count, size: 24, muted: false) }
                    }
                    .padding(.top, 8).padding(.bottom, 5.5)
                    ForEach(0..<2, id: \.self) { i in
                        if i > 0 { HairLine() }
                        VStack(alignment: .leading, spacing: 10) {
                            HStack(spacing: 12) {
                                ContactAvatar(symbol: avatars[i], color: colors[i])
                                ContactLine(title: names[i], sub: lines[i], wrap: true)
                            }
                            switch answers[KotlinInt(int: Int32(i))]?.boolValue {
                            case true?: V2Label("✓ 已成為好友", 13.6, Paper.green, 900).frame(maxWidth: .infinity, alignment: .trailing)
                            case false?: V2Label("已婉拒", 13.6, Paper.muted, 900).frame(maxWidth: .infinity, alignment: .trailing)
                            case nil:
                                ContactButtons(first: "接受", second: "婉拒") { a in
                                    save { try $0.answerSampleChecked(actor: actor, id: Int32(i), accept: a == 0) }
                                }
                            }
                        }
                        .padding(.horizontal, 2).padding(.vertical, 13)
                    }
                }
                .padding(.top, 12)
                if !friends.isEmpty {
                    ContactTitle(title: "好友".tr, count: "")
                    ContactsCard {
                        ForEach(friends, id: \.self) { peer in
                            let room = (try? state.directRoomChecked(actor: actor, peer: peer)) ?? 0
                            HStack(spacing: 12) {
                                ContactAvatar(symbol: String(v2Name(peer).prefix(1)), color: Paper.blue)
                                V2Label(v2Name(peer), 16, Paper.navy, 700, literal: true).frame(maxWidth: .infinity, alignment: .leading)
                                    .contentShape(Rectangle()).onTapGesture { open("chat/\(room)") }
                                ContactIcons(first: "💬", second: "📞") { open($0 == 0 ? "chat/\(room)" : "voice/\(room)") }
                            }
                            .padding(.vertical, 12)
                            .accessibilityIdentifier("direct\(peer)")
                        }
                    }
                }
                ForEach(0..<2, id: \.self) { section in
                    let rows = Array(section == 0 ? 2...4 : 5...8).filter { q.isEmpty || (names[$0].tr + lines[$0].tr).localizedCaseInsensitiveContains(q) }
                    if !rows.isEmpty {
                        ContactTitle(title: (section == 0 ? "家人" : "好友").tr,
                                     count: (section == 0 ? "3 人 · 平安回報優先" : "常用好友 · 點 💬 直接聊、📞 直接打").tr)
                        ContactsCard {
                            ForEach(Array(rows.enumerated()), id: \.offset) { pos, i in
                                if pos > 0 { HairLine() }
                                HStack(spacing: 12) {
                                    ContactAvatar(symbol: avatars[i], color: colors[i])
                                    VStack(alignment: .leading, spacing: 2) {
                                        V2Label(names[i], 16.32, Paper.navy, 700, 22.85, maxLines: 1)
                                        HStack(spacing: 5) {
                                            if i == 2 { Circle().fill(Paper.green).frame(width: 9, height: 9) }
                                            V2Label(lines[i], 13.6, Paper.muted, 400, 19.72, maxLines: 1)
                                        }
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    let room = V2ConversationsKt.previewRoom(actor: actor, index: Int32(10 + i))
                                    ContactIcons(first: "💬", second: "📞") { open($0 == 0 ? "chat/\(room)" : "voice/\(room)") }
                                }
                                .padding(.horizontal, 2).padding(.vertical, 13)
                            }
                        }
                    }
                }
                SheetCard {
                    V2Label("好友 ≠ 群組，資料不會自動分享", 16, Paper.navy, 700, 26.4)
                    V2Label("加好友只是能一對一對話、通話、邀請進群組；你的飲食、健康、記錄不會因此被看到。邀好友進群組後，他也只看得到該群組的佈告欄與活動。封鎖、隱藏、刪除好友在好友頁長按或「我的」裡處理。",
                            14.4, Paper.muted, 400, 23.76).padding(.top, 6)
                }
                .padding(.top, 12)
                WideLink(label: "從好友邀請進群組 ›") { open("groups") }.padding(.top, 14.5)
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("friendsBody")
    }
}
