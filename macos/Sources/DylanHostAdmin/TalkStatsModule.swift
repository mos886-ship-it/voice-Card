import SwiftUI

struct TalkStatsModule: View {
    let stats: HostSnapshot.TalkStats?
    let activity: HostSnapshot.TalkActivity?
    let admin: Bool?
    let canEndCall: Bool
    let endCall: (HostSnapshot.TalkActivity.Call) -> Void
    @State private var showingActivity = false

    var body: some View {
        DashboardModule(title: "遠距對話", icon: "bubble.left.and.bubble.right", tint: .indigo) {
            if let stats {
                HStack(spacing: 18) {
                    HStack(spacing: 8) {
                        metric("上線", activity?.onlineUsers.count ?? stats.online, live: true)
                        metric("通話中", activity.map { $0.calls.filter { $0.participants.count > 1 }.count }, live: true)
                        metric("文字聊天", activity?.groupChats.count, live: true)
                    }
                    .frame(maxWidth: .infinity)

                    Divider().frame(height: 35)
                    HStack(spacing: 8) {
                        metric("好友組合", stats.friendships)
                        metric("群組", stats.groups)
                        metric("訊息", stats.groupMessages)
                    }
                    .frame(maxWidth: .infinity)

                    Divider().frame(height: 35)
                    VStack(alignment: .trailing, spacing: 4) {
                        Label(stats.groupFileBytes.formatted(.byteCount(style: .file)), systemImage: "internaldrive")
                            .font(DashboardTypography.note).monospacedDigit()
                            .help("群組資料檔大小")
                            .accessibilityLabel("群組資料檔大小 \(stats.groupFileBytes.formatted(.byteCount(style: .file)))")
                        if activity != nil {
                            activityButton
                        }
                    }
                }
            } else {
                Text(unavailableTitle).font(DashboardTypography.note).foregroundStyle(.secondary)
            }
        }
    }

    private var unavailableTitle: LocalizedStringKey {
        switch admin {
        case nil: "等待主機連線"
        case true: "主機未提供統計"
        case false: "僅管理者可查看"
        }
    }

    private var activityButton: some View {
        Button("連線明細") { showingActivity = true }
            .controlSize(.small)
            .popover(isPresented: $showingActivity, arrowEdge: .bottom) {
                if let activity {
                    TalkActivityView(activity: activity, canEndCall: canEndCall) { room in
                        showingActivity = false
                        endCall(room)
                    }
                }
            }
    }

    private func metric(_ title: String, _ value: Int?, live: Bool = false) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(value?.formatted() ?? "—")
                .font(live ? DashboardTypography.key.bold() : DashboardTypography.card)
                .monospacedDigit()
            Text(title).font(DashboardTypography.note).foregroundStyle(.secondary)
        }
        .lineLimit(1)
        .minimumScaleFactor(0.8)
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}
