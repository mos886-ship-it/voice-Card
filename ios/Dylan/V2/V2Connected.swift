import SwiftUI

/// A connected build never substitutes demo contacts for an empty or expired session.
struct V2ConnectedContacts: View {
    let page: String
    let open: (String) -> Void
    @ObservedObject private var groups = TalkGroups.shared
    @ObservedObject private var account = V2AccountService.shared
    @State private var talk = false

    var body: some View {
        VStack(spacing: 0) {
            EveryoneTabs(active: page == "groups" ? 0 : page == "friends" ? 1 : 2,
                         invitations: groups.invites.count, unread: groups.totalUnread, open: open)
            if page == "groups" {
                ScrollView {
                    Act("遠距對話", primary: true) { talk = true }
                    ChatsTab()
                }.padding(.horizontal)
            } else {
                NavigationStack { AccountContacts(showInvite: page == "friends") }
                    .id(page + (account.session?.device ?? ""))
                Act("遠距對話") { talk = true }.padding(.horizontal)
            }
        }
        .fullScreenCover(isPresented: $talk) { NavigationStack { TalkView() } }
    }
}

struct V2ConnectedToday: View {
    let open: (String) -> Void
    @ObservedObject private var groups = TalkGroups.shared
    @ObservedObject private var store = MeetingStore.shared

    var body: some View {
        let calendar = Calendar.current
        let hour = calendar.component(.hour, from: Date())
        let last = store.meetings.filter { !$0.isFood }.max { $0.createdAt < $1.createdAt }
        let meals = store.meetings.filter { $0.isFood && calendar.isDateInToday($0.createdAt) }
        let kcal = meals.reduce(0) { $0 + ($1.nutrition?.kcal ?? 0) }
        let unread = groups.totalUnread
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HStack(spacing: 16) {
                    Image("V2/v2_c1").resizable().frame(width: 56, height: 56).clipShape(Paper.round(16))
                    Head((hour < 11 ? "早安，{0}" : hour < 18 ? "午安，{0}" : "晚安，{0}").trf("Dylan"))
                }
                Panel {
                    V2Label("今天最重要", 16, Paper.navy, 800)
                    if unread > 0 {
                        Head("{0} 則未讀".trf(unread))
                        Act("聊天", primary: true) { open("groups") }
                    } else if let last, calendar.isDateInToday(last.createdAt) {
                        Head(last.title.isEmpty ? "今天的錄音".tr : last.title)
                        Act("看明細", primary: true) { open("recdetail/" + last.id) }
                    } else {
                        Head("今天還沒有要留意的事")
                        Act("說給大D聽", primary: true) { open("say") }
                    }
                }
                V2Label("有空再看就好", 15, Paper.muted, 700)
                QuietRow(kicker: "聊天", title: unread > 0 ? "{0} 則未讀".trf(unread) : "都看過了".tr,
                         summary: "{0} 個聊天室".trf(groups.sortedChats.count)) { open("chats") }
                Divider()
                QuietRow(kicker: "錄音", title: last?.title ?? "還沒有錄音".tr,
                         summary: last?.createdAt.formatted(date: .abbreviated, time: .shortened) ?? "按「說」或「錄音」開始".tr,
                         literal: true) { open(last.map { "recdetail/" + $0.id } ?? "record") }
                Divider()
                QuietRow(kicker: "飲食", title: meals.isEmpty ? "今天還沒記".tr : "已記 {0} 餐 · 約 {1} 大卡".trf(meals.count, kcal),
                         summary: "熱量是 AI 估算".tr) { open("foodlog") }
            }.padding(20)
        }
    }
}
