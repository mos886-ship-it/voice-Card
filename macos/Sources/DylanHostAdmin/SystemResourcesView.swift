import SwiftUI

struct SystemResourcesView: View {
    @State private var resources = SystemResources.read()

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Mac 系統資源").font(.headline)
            Grid(alignment: .leading, horizontalSpacing: 20, verticalSpacing: 14) {
                GridRow {
                    Label("開機時間", systemImage: "clock")
                    if let boot = resources.bootTime {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(boot, format: .dateTime.year().month().day().hour().minute().second())
                            Text("已運作 \(uptime(since: boot))")
                                .font(.callout).foregroundStyle(.secondary)
                        }
                    } else {
                        Text("無法取得").foregroundStyle(.secondary)
                    }
                }
                resourceRow("儲存空間", icon: "internaldrive", resources.storage, storage: true)
                resourceRow("記憶體", icon: "memorychip", resources.memory)
            }
        }
        .padding(17)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 12))
        .task {
            resources = .read()
            while !Task.isCancelled {
                do {
                    try await Task.sleep(for: .seconds(5))
                } catch {
                    break
                }
                resources = .read()
            }
        }
    }

    private func resourceRow(
        _ title: String, icon: String, _ value: SystemResources.Capacity?, storage: Bool = false
    ) -> some View {
        GridRow {
            Label(title, systemImage: icon)
            if let value {
                VStack(alignment: .leading, spacing: 5) {
                    let percentage = value.fraction.formatted(.percent.precision(.fractionLength(0)))
                    let used = value.used.formatted(.byteCount(style: storage ? .file : .memory))
                    let total = value.total.formatted(.byteCount(style: storage ? .file : .memory))
                    ProgressView(value: value.fraction) {
                        Text("\(used)／\(total) · \(percentage)").monospacedDigit()
                    }
                    .accessibilityLabel(Text(title))
                    .accessibilityValue(Text(percentage))
                    if storage {
                        Text("家目錄所在磁碟 · 可用 \(value.available.formatted(.byteCount(style: .file)))")
                            .font(.caption).foregroundStyle(.secondary)
                    } else {
                        Text("實體記憶體 · 使用量估計")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                }
            } else {
                Text("無法取得").foregroundStyle(.secondary)
            }
        }
    }

    private func uptime(since boot: Date) -> String {
        let minutes = max(0, Int(Date.now.timeIntervalSince(boot)) / 60)
        return "\(minutes / 1440) 天 \(minutes % 1440 / 60) 小時 \(minutes % 60) 分"
    }
}
