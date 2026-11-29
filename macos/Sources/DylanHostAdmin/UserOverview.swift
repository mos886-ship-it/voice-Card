import SwiftUI

struct UserOverview: View {
    let users: [UsageUsers.User]?
    let total: UsageTotals?
    let client: HostClient
    let devices: [HostSnapshot.Device]

    @State private var onlineOnly = false
    @State private var page = 0
    @State private var showingDetails = false
    @State private var selectedID: String?
    @State private var showingUsage = false

    private let pageSize = 2
    private var filtered: [UsageUsers.User] {
        let list = users ?? []
        return onlineOnly ? list.filter { $0.availability == .online } : list
    }

    var body: some View {
        DashboardModule(title: "使用者", icon: "person.2", tint: .teal) {
            VStack(alignment: .leading, spacing: 5) {
                HStack {
                    if let users {
                        Label("\(users.filter { $0.availability == .online }.count) 位上線", systemImage: "circle.fill")
                            .foregroundStyle(.green)
                        Text("共 \(users.count) 筆").foregroundStyle(.secondary)
                    }
                    Spacer(minLength: 4)
                    Button("用量與歸屬") {
                        selectedID = nil
                        showingUsage = true
                        showingDetails = true
                    }
                    .controlSize(.small)
                }
                .font(.caption)

                if users != nil {
                    HStack(spacing: 6) {
                        Text("姓名").frame(maxWidth: .infinity, alignment: .leading)
                        Text("遠距狀態").frame(width: 105, alignment: .leading)
                        Text("今日 token").frame(width: 82, alignment: .trailing)
                        Color.clear.frame(width: 10, height: 1)
                    }
                    .font(.caption2).foregroundStyle(.secondary)
                    .padding(.horizontal, 6)
                    let last = max(0, (filtered.count - 1) / pageSize)
                    let current = min(page, last)
                    if filtered.isEmpty {
                        Text(onlineOnly ? "目前無人上線" : "目前沒有使用者資料")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                    ForEach(filtered.dropFirst(current * pageSize).prefix(pageSize)) { user in
                        userRow(user)
                    }
                    HStack {
                        Toggle("只看上線", isOn: $onlineOnly)
                            .onChange(of: onlineOnly) { page = 0 }
                        Spacer()
                        if let total {
                            Text("全主機今日 \(tokenLabel(total)) token")
                                .foregroundStyle(.secondary)
                        }
                        if last > 0 {
                            Button { page = current - 1 } label: { Image(systemName: "chevron.left") }
                                .accessibilityLabel("上一頁").disabled(current == 0)
                            Text("\(current + 1)/\(last + 1)").monospacedDigit()
                            Button { page = current + 1 } label: { Image(systemName: "chevron.right") }
                                .accessibilityLabel("下一頁").disabled(current == last)
                        }
                    }
                    .font(.caption).controlSize(.mini)
                } else {
                    Text("主機尚未提供整合使用者狀態")
                        .font(.caption).foregroundStyle(.secondary)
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
                    Text(user.name).fontWeight(.semibold)
                    if !user.devices.isEmpty {
                        Text("\(user.devices.count) 台裝置")
                            .font(.caption2).foregroundStyle(.secondary)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                HStack(spacing: 4) {
                    Label(statusTitle(user.availability), systemImage: "circle.fill")
                        .foregroundStyle(user.availability == .online ? Color.green : Color.secondary)
                    if user.calls > 0 {
                        Image(systemName: "phone.fill").help("有通話連線").accessibilityLabel("有通話連線")
                    }
                    if user.chats > 0 {
                        Image(systemName: "text.bubble.fill").help("有文字聊天連線").accessibilityLabel("有文字聊天連線")
                    }
                }
                .frame(width: 105, alignment: .leading)
                Text(tokenLabel(user.usage))
                    .monospacedDigit()
                    .frame(width: 82, alignment: .trailing)
                Image(systemName: "chevron.right")
                    .foregroundStyle(.secondary)
                    .frame(width: 10)
            }
            .font(.caption)
            .lineLimit(1)
            .padding(6)
            .background(.primary.opacity(0.05), in: RoundedRectangle(cornerRadius: 5))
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
                    .font(.caption).foregroundStyle(.secondary)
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
                        .font(.caption).foregroundStyle(.secondary)
                }
            }
            if user.tracksUsage {
                Button("查看這位使用者的用量") { showingUsage = true }
                    .buttonStyle(.borderedProminent)
            }
        }
        .font(.callout)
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
