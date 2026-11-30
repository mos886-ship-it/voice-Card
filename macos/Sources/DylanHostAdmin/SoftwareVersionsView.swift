import SwiftUI

struct SoftwareVersionsView: View {
    @Environment(\.openWindow) private var openWindow
    @Environment(ReleaseLedger.self) private var ledger

    var body: some View {
        DashboardModule(title: "軟體版本", icon: "app.badge.checkmark", tint: .blue) {
            Grid(alignment: .leading, horizontalSpacing: 8, verticalSpacing: 5) {
                GridRow {
                    versionCell("iOS · App Store", publishedVersion(.appStore))
                    versionCell("Android · Google Play", publishedVersion(.playProduction))
                }
                GridRow {
                    versionCell("macOS · 本機", Bundle.main.object(
                        forInfoDictionaryKey: "CFBundleShortVersionString"
                    ) as? String ?? "未知")
                }
            }
            Text("商店版本以發行紀錄為準")
                .font(DashboardTypography.note)
                .foregroundStyle(.secondary)
            Button("版本發布管理", systemImage: "arrow.up.right.square") {
                openWindow(id: "release-tracker")
            }
            .buttonStyle(.link)
        }
    }

    private func publishedVersion(_ channel: ReleaseChannel) -> String {
        if ledger.readError { return "紀錄讀取失敗" }
        return ledger.publishedRelease(in: channel)?.version ?? "尚未登錄"
    }

    private func versionCell(_ platform: String, _ version: String) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            Text(platform)
                .font(DashboardTypography.note)
                .foregroundStyle(.secondary)
            Text(version)
                .font(DashboardTypography.body)
                .monospacedDigit()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}


struct TestingVersionModule: View {
    @Environment(ReleaseLedger.self) private var ledger
    @Environment(\.openWindow) private var openWindow
    let isApple: Bool

    var body: some View {
        DashboardModule(title: isApple ? "iOS 最新測試版" : "Android 最新測試版",
                        icon: "testtube.2", tint: isApple ? .blue : .green, fillsHeight: true) {
            let release = ledger.latestTestingRelease(isApple: isApple)
            VStack(alignment: .leading, spacing: 4) {
                Text(release?.label ?? (ledger.readError ? "紀錄讀取失敗" : "尚未登錄"))
                    .font(DashboardTypography.key)
                    .monospacedDigit()
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
                Button(release?.channel.title ?? (isApple ? "TestFlight" : "Google Play 測試通路")) {
                    openWindow(id: "release-tracker")
                }
                .buttonStyle(.link)
                .font(DashboardTypography.note)
            }
        }
    }
}
