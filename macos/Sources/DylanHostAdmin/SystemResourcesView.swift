import SwiftUI

struct SystemResourcesView: View {
    @State private var resources = SystemResources.read()

    var body: some View {
        PrimaryModuleRow {
            DashboardModule(title: "Mac 開機至今", icon: "clock", tint: .teal, fillsHeight: true) {
                if let boot = resources.bootTime {
                    uptime(since: boot)
                } else {
                    unavailable
                }
            }
            capacityCard("儲存空間", icon: "internaldrive", tint: .blue, resources.storage, storage: true)
            capacityCard("記憶體", icon: "memorychip", tint: .purple, resources.memory)
            TestingVersionModule(isApple: false)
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
        return VStack(alignment: .leading, spacing: 5) {
            HStack(spacing: 10) {
                timeUnit(minutes / 1440, "天")
                timeUnit(minutes % 1440 / 60, "小時")
                timeUnit(minutes % 60, "分")
            }
            .accessibilityElement(children: .combine)
            Text("開機 \(boot.formatted(date: .abbreviated, time: .shortened))")
                .font(DashboardTypography.note)
                .foregroundStyle(.secondary)
                .lineLimit(1)
        }
    }

    private func timeUnit(_ value: Int, _ unit: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(value, format: .number)
                .font(.system(size: 22, weight: .bold, design: .rounded))
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.6)
            Text(unit).font(DashboardTypography.note).foregroundStyle(.secondary)
        }
    }

    private func capacityCard(
        _ title: String, icon: String, tint: Color,
        _ value: SystemResources.Capacity?, storage: Bool = false
    ) -> some View {
        DashboardModule(title: title, icon: icon, tint: tint, fillsHeight: true) {
            if let value {
                let percentage = value.fraction.formatted(.percent.precision(.fractionLength(0)))
                let used = value.used.formatted(.byteCount(style: storage ? .file : .memory))
                let total = value.total.formatted(.byteCount(style: storage ? .file : .memory))
                HStack(spacing: 10) {
                    ZStack {
                        Circle().strokeBorder(tint.opacity(0.17), lineWidth: 5)
                        if value.fraction > 0 {
                            Circle()
                                .trim(from: 0, to: value.fraction)
                                .stroke(tint.gradient, style: StrokeStyle(lineWidth: 5, lineCap: .round))
                                .padding(2.5)
                                .rotationEffect(.degrees(-90))
                        }
                        Text(percentage)
                            .font(.system(size: 15, weight: .bold, design: .rounded))
                            .monospacedDigit()
                    }
                    .frame(width: 47, height: 47)
                    .accessibilityHidden(true)

                    VStack(alignment: .leading, spacing: 3) {
                        Text("\(used) / \(total)")
                            .font(DashboardTypography.body.weight(.semibold))
                            .monospacedDigit()
                        if storage {
                            Text("可用 \(value.available.formatted(.byteCount(style: .file)))")
                                .font(DashboardTypography.note).foregroundStyle(.secondary)
                                .help("家目錄所在磁碟")
                        } else {
                            Text("實體記憶體用量估計")
                                .font(DashboardTypography.note).foregroundStyle(.secondary)
                        }
                    }
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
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
