import SwiftUI

struct SystemResourcesView: View {
    @State private var resources = SystemResources.read()

    var body: some View {
        Grid(horizontalSpacing: 12, verticalSpacing: 12) {
            GridRow {
                DashboardModule(title: "運作時間", icon: "clock", tint: .teal, minHeight: 206) {
                    if let boot = resources.bootTime {
                        uptime(since: boot)
                    } else {
                        unavailable
                    }
                }
                capacityCard("儲存空間", icon: "internaldrive", tint: .blue, resources.storage, storage: true)
                capacityCard("記憶體", icon: "memorychip", tint: .purple, resources.memory)
            }
        }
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

    private func uptime(since boot: Date) -> some View {
        let minutes = max(0, Int(Date.now.timeIntervalSince(boot)) / 60)
        return VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 10) {
                timeUnit(minutes / 1440, "天")
                timeUnit(minutes % 1440 / 60, "小時")
                timeUnit(minutes % 60, "分")
            }
            .accessibilityElement(children: .combine)
            VStack(alignment: .leading, spacing: 4) {
                Text("開機時間").foregroundStyle(.secondary)
                Text(boot, format: .dateTime.month().day().hour().minute())
                    .monospacedDigit()
                    .help(boot.formatted(date: .complete, time: .standard))
            }
            .font(.caption)
        }
    }

    private func timeUnit(_ value: Int, _ unit: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(value, format: .number)
                .font(.system(size: 29, weight: .bold, design: .rounded))
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.6)
            Text(unit).font(.caption).foregroundStyle(.secondary)
        }
    }

    private func capacityCard(
        _ title: String, icon: String, tint: Color,
        _ value: SystemResources.Capacity?, storage: Bool = false
    ) -> some View {
        DashboardModule(title: title, icon: icon, tint: tint, minHeight: 206) {
            if let value {
                let percentage = value.fraction.formatted(.percent.precision(.fractionLength(0)))
                let used = value.used.formatted(.byteCount(style: storage ? .file : .memory))
                let total = value.total.formatted(.byteCount(style: storage ? .file : .memory))
                VStack(spacing: 8) {
                    ZStack {
                        Circle().strokeBorder(tint.opacity(0.17), lineWidth: 8)
                        if value.fraction > 0 {
                            Circle()
                                .trim(from: 0, to: value.fraction)
                                .stroke(tint.gradient, style: StrokeStyle(lineWidth: 8, lineCap: .round))
                                .padding(4)
                                .rotationEffect(.degrees(-90))
                        }
                        Text(percentage)
                            .font(.system(size: 23, weight: .bold, design: .rounded))
                            .monospacedDigit()
                    }
                    .frame(width: 82, height: 82)
                    .accessibilityHidden(true)

                    Text("\(used) / \(total)")
                        .font(.callout.weight(.semibold))
                        .monospacedDigit()
                    if storage {
                        Text("可用 \(value.available.formatted(.byteCount(style: .file)))")
                            .font(.caption).foregroundStyle(.secondary)
                            .help("家目錄所在磁碟")
                    } else {
                        Text("實體記憶體用量估計")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                }
                .frame(maxWidth: .infinity)
                .accessibilityElement(children: .combine)
                .accessibilityValue(Text(percentage))
            } else {
                unavailable
            }
        }
    }

    private var unavailable: some View {
        Image(systemName: "minus.circle")
            .font(.title)
            .foregroundStyle(.secondary)
            .frame(maxWidth: .infinity)
            .accessibilityLabel("無法取得")
            .help("無法取得")
    }
}
