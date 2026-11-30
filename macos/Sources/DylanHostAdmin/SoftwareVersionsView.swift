import SwiftUI

struct SoftwareVersionsView: View {
    @Environment(\.openWindow) private var openWindow
    private let versions: [String: String] = {
        guard let url = Bundle.main.url(forResource: "software-versions", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let versions = try? JSONDecoder().decode([String: String].self, from: data) else {
            return [:]
        }
        return versions
    }()

    var body: some View {
        DashboardModule(title: "軟體版本", icon: "app.badge.checkmark", tint: .blue) {
            Grid(alignment: .leading, horizontalSpacing: 8, verticalSpacing: 5) {
                GridRow {
                    versionCell("iOS", versions["ios"])
                    versionCell("iPadOS", versions["ipados"])
                }
                GridRow {
                    versionCell("Android", versions["android"])
                    versionCell("macOS · 本機", Bundle.main.object(
                        forInfoDictionaryKey: "CFBundleShortVersionString"
                    ) as? String)
                }
                GridRow {
                    versionCell("watchOS", versions["watchos"])
                    versionCell("Wear OS", versions["wearos"])
                }
            }
            Button("版本發布管理", systemImage: "arrow.up.right.square") {
                openWindow(id: "release-tracker")
            }
            .buttonStyle(.link)
        }
    }

    private func versionCell(_ platform: String, _ version: String?) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            Text(platform)
                .font(DashboardTypography.note)
                .foregroundStyle(.secondary)
            Text(version ?? "未回報")
                .font(DashboardTypography.body)
                .monospacedDigit()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}
