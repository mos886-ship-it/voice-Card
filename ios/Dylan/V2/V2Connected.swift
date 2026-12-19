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
    @AppStorage(RemoteTalk.nameKey) private var name = ""

    var body: some View {
        let calendar = Calendar.current
        let hour = calendar.component(.hour, from: Date())
        let last = store.meetings.filter { !$0.isFood }.max { $0.createdAt < $1.createdAt }
        let meals = store.meetings.filter { $0.isFood && calendar.isDateInToday($0.createdAt) }
        let kcal = meals.reduce(0) { $0 + ($1.nutrition?.kcal ?? 0) }
        let unread = groups.totalUnread
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 16) {
                    Image("V2/v2_c1").resizable().frame(width: 56, height: 56).clipShape(Paper.round(16))
                        .overlay(Paper.round(16).stroke(Paper.line, lineWidth: 1))
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 0) {
                        V2Label((hour < 11 ? "早安，{0}" : hour < 18 ? "午安，{0}" : "晚安，{0}").trf(name.isEmpty ? "Dylan" : name),
                                30, Paper.navy, 700, 40, serif: true, literal: true)
                        V2Label(unread > 0 ? "有新訊息，其他的大D都幫你收好了。" : "今天很清爽，有事說給大D聽就好。",
                                17, Paper.second, 400, 30)
                    }
                }
                .padding(.bottom, 18)
                if unread > 0 {
                    priority("{0} 則新訊息".trf(unread), summary: "查看未讀訊息與邀請".tr, action: "看訊息", route: "groups")
                } else if let last, calendar.isDateInToday(last.createdAt) {
                    priority(last.title.isEmpty ? "今天的錄音".tr : last.title, summary: recordingSummary(last), action: "看明細", route: "recdetail/" + last.id)
                } else {
                    priority("今天還沒有要留意的事".tr, summary: "有想法、待辦，按「說」告訴大D就好。".tr, action: "說給大D聽", route: "say")
                }
                V2FavoriteActivities(editing: false, open: open).padding(.top, 22)
                V2Label("有空再看就好", 14.08, Paper.muted, 700, 20).padding(.leading, 4)
                    .padding(.top, 22).padding(.bottom, 4)
                HairLine()
                QuietRow(kicker: "💬 " + "聊天".tr, title: unread > 0 ? "{0} 則未讀".trf(unread) : "都看過了".tr,
                         summary: "{0} 個聊天室".trf(groups.sortedChats.count)) { open("contacts") }
                HairLine()
                QuietRow(kicker: "🎙 " + "錄音".tr, title: last.flatMap { $0.title.isEmpty ? nil : $0.title } ?? (last == nil ? "還沒有錄音" : "未命名錄音").tr,
                         summary: last.map { calendar.isDateInToday($0.createdAt) ? "今天".tr : $0.createdAt.formatted(date: .abbreviated, time: .omitted) }
                             ?? "按「說」或「錄音」開始".tr, literal: true) { open(last.map { "recdetail/" + $0.id } ?? "record") }
                HairLine()
                QuietRow(kicker: "🍱 飲食", title: meals.isEmpty ? "今天還沒記".tr : "已記 {0} 餐 · 約 {1} 大卡".trf(meals.count, kcal),
                         summary: meals.isEmpty ? "拍一張就好".tr : "熱量是 AI 估算".tr) { open("foodlog") }
                HairLine()
                QuietRow(kicker: "EMA", title: "拍照打卡", summary: "預覽", board: true) { open("board") }
            }
            .padding(.horizontal, 20).padding(.top, 22).padding(.bottom, 24)
        }
        .accessibilityIdentifier("liveToday")
    }

    private func recordingSummary(_ recording: Meeting) -> String {
        switch recording.status {
        case .done: return "大D 已經整理好重點與待辦。".tr
        case .failed: return "整理失敗，可以在明細重新整理。".tr
        case .recording: return "錄音中".tr
        case .received: return "錄音已收到".tr
        case .summarizing: return "大D 正在整理".tr
        }
    }

    private func priority(_ title: String, summary: String, action: String, route: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            ViewThatFits(in: .horizontal) {
                HStack {
                    priorityLabel
                    Spacer(minLength: 8)
                    shortcuts
                }
                VStack(alignment: .leading, spacing: 8) {
                    priorityLabel
                    shortcuts
                }
            }
            Button { open(route) } label: {
                VStack(alignment: .leading, spacing: 8) {
                    V2Label(title, 26, Paper.navy, 700, 36, serif: true, literal: true).lineLimit(2)
                    V2Label(summary, 16.5, Paper.second, 400, 31, literal: true).lineLimit(3)
                    V2Label(action, 18, Paper.navy, 900, 24)
                        .padding(.horizontal, 28).frame(minHeight: 56)
                        .background(Paper.pill.fill(Paper.card))
                        .overlay(Paper.pill.stroke(Paper.blueFrame.opacity(0.45), lineWidth: 1.5))
                        .padding(.top, 10)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 24).padding(.vertical, 26)
        .background(Paper.round(22).fill(V2Look.t.tagBlue))
        .overlay(Paper.round(22).stroke(Paper.blueFrame.opacity(0.35), lineWidth: 1))
    }

    private var priorityLabel: some View {
        V2Label("今天最重要", 16.5, Paper.blue, 900, 24, spacing: 0.04).fixedSize()
    }

    private var shortcuts: some View {
        HStack(spacing: 6) {
            PaperPill(label: "🔔 " + "別忘了".tr, small: true, click: { open("suggestions") })
            Button { open("board") } label: {
                V2Label("EMA", 13, Paper.navy, 900).padding(.horizontal, 12)
                    .frame(minHeight: 44)
                    .background(Paper.round(7).fill(Paper.card))
                    .overlay(Paper.round(7).stroke(Paper.blueFrame.opacity(0.45), lineWidth: 1))
            }
            .buttonStyle(.plain)
        }
        .fixedSize()
    }
}

/// iPad 上的常用活動依選取順序保存。
struct V2FavoriteActivities: View {
    let editing: Bool
    let open: (String) -> Void
    @AppStorage("v2.favoriteActivities") private var stored = "ride,hike,badminton"
    private let options = [
        "ride": "🚴 騎乘儀表", "hike": "🥾 登山儀表", "badminton": "🏸 羽球記分板",
        "golf": "⛳ 高爾夫記分卡", "dinner": "🍲 聚餐深度頁", "care": "🏥 回診照顧頁"
    ]
    private let order = ["ride", "hike", "badminton", "golf", "dinner", "care"]

    var body: some View {
        let selected = stored.split(separator: ",").map(String.init).filter { options[$0] != nil }
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                V2Label("我的常用活動", 14.08, Paper.muted, 700, 20).accessibilityAddTraits(.isHeader)
                Spacer()
                if editing {
                    Note("最多 4 個")
                } else {
                    Button("編輯常用".tr) { open("favorites") }
                }
            }
            .padding(.leading, 4)
            Panel {
                if editing {
                    ForEach(order, id: \.self) { key in
                        let enabled = selected.contains(key)
                        Button {
                            let next = enabled ? selected.filter { $0 != key } : selected + [key]
                            stored = next.joined(separator: ",")
                        } label: {
                            HStack {
                                Label((options[key] ?? key).tr, systemImage: enabled ? "star.fill" : "star")
                                Spacer()
                            }
                            .frame(minHeight: 44).contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .disabled(!enabled && selected.count >= 4)
                        .accessibilityAddTraits(enabled ? .isSelected : [])
                    }
                } else if selected.isEmpty {
                    Act("還沒有常用活動，點這裡去設定") { open("favorites") }
                } else {
                    ForEach(selected, id: \.self) { key in
                        Act(options[key] ?? key) { open(V2ActivityScreens.deepLink(key)) }
                    }
                }
            }
        }
    }
}
