import SwiftUI

struct UserOverview: View {
    let users: [UsageUsers.User]?
    let total: UsageTotals?
    let client: HostClient
    let devices: [HostSnapshot.Device]

    let expanded: Bool
    let openDirectory: () -> Void

    @State private var onlineOnly = false
    @State private var showingDetails = false
    @State private var selectedID: String?
    @State private var showingUsage = false

    private var filtered: [UsageUsers.User] {
        let list = users ?? []
        return onlineOnly ? list.filter { $0.availability == .online } : list
    }

    var body: some View {
        DashboardModule(title: "上線與用量", icon: "person.2", tint: .teal) {
            VStack(alignment: .leading, spacing: 5) {
                HStack {
                    if let users {
                        Label {
                            Text("\(users.filter { $0.availability == .online }.count) 位上線")
                                .font(DashboardTypography.body.weight(.semibold))
                        } icon: {
                            Image(systemName: "circle.fill").foregroundStyle(.green)
                        }
                        Text("共 \(users.count) 筆").foregroundStyle(.secondary)
                    }
                    Spacer(minLength: 4)
                    if users != nil && !expanded {
                        Button("開啟名錄", action: openDirectory).controlSize(.small)
                    }
                    Button("用量與歸屬") {
                        selectedID = nil
                        showingUsage = true
                        showingDetails = true
                    }
                    .controlSize(.small)
                }
                .font(DashboardTypography.note)

                if users != nil && expanded {
                    HStack {
                        Toggle("只看上線", isOn: $onlineOnly)
                        Spacer()
                        if let total {
                            Text("全主機今日 \(tokenLabel(total)) token")
                                .foregroundStyle(.secondary)
                        }
                    }
                    .font(DashboardTypography.note).controlSize(.small)

                    DirectoryList(
                        items: filtered,
                        searchPrompt: "搜尋姓名、使用者 ID 或裝置",
                        headings: {
                            HStack(spacing: 6) {
                                Text("姓名").frame(maxWidth: .infinity, alignment: .leading)
                                Text("遠距狀態").frame(width: 120, alignment: .leading)
                                Text("今日 token").frame(width: 96, alignment: .trailing)
                                Color.clear.frame(width: 10, height: 1)
                            }
                        },
                        matches: { user, query in
                            user.name.localizedStandardContains(query) ||
                            user.id.localizedStandardContains(query) ||
                            user.devices.contains { $0.name.localizedStandardContains(query) }
                        },
                        row: userRow
                    )
                    .id(onlineOnly)
                } else if users == nil {
                    Text("主機尚未提供整合使用者狀態")
                        .font(DashboardTypography.note).foregroundStyle(.secondary)
                }
            }
        }
        .popover(isPresented: $showingDetails, arrowEdge: .bottom) {
            if showingUsage {
                UsagePanel(client: client, devices: devices, subject: selectedID ?? "")
                    .id(selectedID)
            } else if let user = users?.first(where: { $0.id == selectedID }) {
                detail(user)
            }
        }
    }

    private func userRow(_ user: UsageUsers.User) -> some View {
        Button {
            selectedID = user.id
            showingUsage = false
            showingDetails = true
        } label: {
            HStack(spacing: 6) {
                VStack(alignment: .leading, spacing: 1) {
                    Text(user.name).font(DashboardTypography.key)
                    if !user.devices.isEmpty {
                        Text("\(user.devices.count) 台裝置")
                            .font(DashboardTypography.note).foregroundStyle(.secondary)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                HStack(spacing: 4) {
                    Label {
                        Text(statusTitle(user.availability)).font(DashboardTypography.body.weight(.semibold))
                    } icon: {
                        Circle()
                            .fill(user.availability == .online ? Color.green : Color.secondary)
                            .frame(width: 8, height: 8)
                            .accessibilityHidden(true)
                    }
                    if user.calls > 0 {
                        Image(systemName: "phone.fill").help("有通話連線").accessibilityLabel("有通話連線")
                    }
                    if user.chats > 0 {
                        Image(systemName: "text.bubble.fill").help("有文字聊天連線").accessibilityLabel("有文字聊天連線")
                    }
                }
                .frame(width: 120, alignment: .leading)
                Text(tokenLabel(user.usage))
                    .font(DashboardTypography.key.monospacedDigit())
                    .minimumScaleFactor(0.8)
                    .frame(width: 96, alignment: .trailing)
                Image(systemName: "chevron.right")
                    .foregroundStyle(.secondary)
                    .frame(width: 10)
            }
            .font(DashboardTypography.note)
            .lineLimit(1)
            .padding(.horizontal, 7)
            .frame(height: 48)
            .background(.primary.opacity(0.07), in: RoundedRectangle(cornerRadius: 5))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func detail(_ user: UsageUsers.User) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text(user.name).font(.title3.bold())
                Spacer()
                Label(statusTitle(user.availability), systemImage: "circle.fill")
                    .foregroundStyle(user.availability == .online ? Color.green : Color.secondary)
            }
            if let seen = user.lastSeen {
                Text("最後活動 \(seen.formatted(date: .abbreviated, time: .shortened))")
                    .font(DashboardTypography.note).foregroundStyle(.secondary)
            }
            Divider()
            HStack {
                Label("\(user.calls) 間通話房", systemImage: "phone")
                Spacer()
                Label("\(user.chats) 間文字聊天室", systemImage: "text.bubble")
            }
            Text(user.devices.isEmpty ? "未連結配對裝置" : user.devices.map(\.name).joined(separator: "、"))
                .foregroundStyle(.secondary)
            if let usage = user.usage {
                LabeledContent("今日輸入 token", value: countLabel(usage.inputTokens, usage: usage))
                LabeledContent("今日輸出 token", value: countLabel(usage.outputTokens, usage: usage))
                LabeledContent("本機 AI 呼叫", value: "\(usage.calls) 次")
                if usage.estimated > 0 || usage.unknown > 0 {
                    Text("\(usage.estimated) 次估算 · \(usage.unknown) 次未取得")
                        .font(DashboardTypography.note).foregroundStyle(.secondary)
                }
            }
            if user.tracksUsage {
                Button("查看這位使用者的用量") { showingUsage = true }
                    .buttonStyle(.borderedProminent)
            }
        }
        .font(DashboardTypography.body)
        .padding(14)
        .frame(width: 360, alignment: .leading)
    }

    private func statusTitle(_ value: UsageUsers.User.Availability) -> String {
        switch value {
        case .online: "上線中"
        case .offline: "離線"
        case .untracked: "未連結狀態"
        }
    }

    private func tokenLabel(_ usage: UsageTotals?) -> String {
        guard let usage else { return "—" }
        return countLabel(usage.inputTokens + usage.outputTokens, usage: usage)
    }

    private func countLabel(_ count: Int, usage: UsageTotals) -> String {
        if usage.calls > 0 && usage.calls == usage.unknown { return "未取得" }
        return (usage.estimated > 0 || usage.unknown > 0 ? "約 " : "") + count.formatted()
    }
}
