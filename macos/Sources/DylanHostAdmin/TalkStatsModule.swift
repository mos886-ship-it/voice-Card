import SwiftUI

struct TalkStatsModule: View {
    let stats: HostSnapshot.TalkStats?
    let admin: Bool

    var body: some View {
        DashboardModule(title: "遠距對話", icon: "bubble.left.and.bubble.right", tint: .indigo) {
            if let stats {
                Grid(alignment: .leading, horizontalSpacing: 8, verticalSpacing: 4) {
                    GridRow {
                        metric("上線", stats.online)
                        metric("好友組合", stats.friendships)
                    }
                    GridRow {
                        metric("群組", stats.groups)
                        metric("訊息", stats.groupMessages)
                    }
                    GridRow {
                        Label(stats.stunRunning ? "STUN 執行中" : "STUN 未啟動", systemImage: "circle.fill")
                            .foregroundStyle(stats.stunRunning ? Color.green : Color.secondary)
                        Text(stats.groupFileBytes.formatted(.byteCount(style: .file)))
                            .monospacedDigit()
                            .help("群組資料檔大小")
                    }
                }
                .font(.caption2)
            } else {
                Text(admin ? "主機未提供統計" : "僅管理者可查看")
                    .font(.caption).foregroundStyle(.secondary)
            }
        }
    }

    private func metric(_ title: String, _ value: Int) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            Text(value, format: .number).font(.callout.bold().monospacedDigit())
            Text(title).foregroundStyle(.secondary)
        }
        .accessibilityElement(children: .combine)
    }
}
