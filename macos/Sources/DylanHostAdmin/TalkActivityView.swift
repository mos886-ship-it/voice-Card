import SwiftUI

struct TalkActivityView: View {
    let activity: HostSnapshot.TalkActivity
    let canEndCall: Bool
    let endCall: (HostSnapshot.TalkActivity.Call) -> Void
    @State private var section: Section = .calls

    private enum Section {
        case calls, chats, users
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 9) {
            Picker("連線類型", selection: $section) {
                Text("通話 \(activity.calls.count)").tag(Section.calls)
                Text("文字聊天 \(activity.groupChats.count)").tag(Section.chats)
                Text("上線 \(activity.onlineUsers.count)").tag(Section.users)
            }
            .pickerStyle(.segmented)
            .labelsHidden()

            ScrollView {
                LazyVStack(alignment: .leading, spacing: 7) {
                    switch section {
                    case .calls: calls
                    case .chats: chats
                    case .users: users
                    }
                }
            }
        }
        .padding(12)
        .frame(width: 410, height: 305)
    }

    private var calls: some View {
        Group {
            if activity.calls.isEmpty {
                Text("目前沒有通話房間").foregroundStyle(.secondary)
            }
            ForEach(activity.calls) { call in
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Label(call.groupName ?? "一對一通話", systemImage: "phone")
                            .font(DashboardTypography.section)
                        Label(call.participants.count > 1 ? "通話中" : "單人連線", systemImage: "circle.fill")
                            .font(DashboardTypography.note).foregroundStyle(.secondary)
                        Text(call.participants.joined(separator: "、")).font(DashboardTypography.note)
                    }
                    Spacer()
                    Button("結束通話", role: .destructive) { endCall(call) }
                        .disabled(!canEndCall)
                }
                .padding(8)
                .background(.primary.opacity(0.06), in: RoundedRectangle(cornerRadius: 7))
            }
        }
    }

    private var chats: some View {
        Group {
            if activity.groupChats.isEmpty {
                Text("目前沒有開啟的文字聊天室").foregroundStyle(.secondary)
            }
            ForEach(activity.groupChats) { chat in
                VStack(alignment: .leading, spacing: 4) {
                    Label(chat.direct ? "一對一聊天" : chat.name, systemImage: "text.bubble")
                        .font(DashboardTypography.section)
                    Text(chat.participants.joined(separator: "、")).font(DashboardTypography.note)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(8)
                .background(.primary.opacity(0.06), in: RoundedRectangle(cornerRadius: 7))
            }
        }
    }

    private var users: some View {
        Group {
            if activity.onlineUsers.isEmpty {
                Text("目前無人上線").foregroundStyle(.secondary)
            }
            ForEach(activity.onlineUsers) { user in
                HStack {
                    Label(user.name, systemImage: "circle.fill").foregroundStyle(.green)
                    Spacer()
                    Text(user.lastSeen, format: .dateTime.hour().minute().second())
                        .foregroundStyle(.secondary)
                        .help("最後活動時間")
                }
                .padding(6)
            }
        }
    }
}
