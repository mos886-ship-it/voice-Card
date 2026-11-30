import SwiftUI

struct SoftwareVersionsView: View {
    @Environment(\.openWindow) private var openWindow
    @Environment(ReleaseLedger.self) private var ledger

    var body: some View {
        DashboardModule(title: "軟體版本", icon: "app.badge.checkmark", tint: .blue, fillsHeight: true) {
            VStack(alignment: .leading, spacing: 7) {
                versionGroup("測試版", apple: ledger.latestTestingRelease(isApple: true),
                             android: ledger.latestTestingRelease(isApple: false))
                Divider()
                versionGroup("登錄版", apple: ledger.publishedRelease(in: .appStore),
                             android: ledger.publishedRelease(in: .playProduction))
                    .help("App Store 與 Google Play 的正式上架紀錄")
                Divider()
                HStack {
                    Text("macOS · 本機")
                    Spacer()
                    Text(Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString")
                         as? String ?? "未知")
                        .monospacedDigit()
                }
                .font(DashboardTypography.note)
                .foregroundStyle(.secondary)

                Button("版本發布管理", systemImage: "arrow.up.right.square") {
                    openWindow(id: "release-tracker")
                }
                .buttonStyle(.link)
                .font(DashboardTypography.note)
            }
        }
    }

    private func versionGroup(_ title: String, apple: ReleaseRecord?, android: ReleaseRecord?) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(DashboardTypography.card).accessibilityAddTraits(.isHeader)
            versionRow("iOS", release: apple)
            versionRow("Android", release: android)
        }
    }

    private func versionRow(_ platform: String, release: ReleaseRecord?) -> some View {
        HStack {
            Text(platform).foregroundStyle(.secondary)
            Spacer(minLength: 6)
            Text(release?.label ?? (ledger.readError ? "讀取失敗" : "尚未登錄"))
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.75)
                .help(release.map { "\($0.channel.title) · \($0.label)" } ?? "版本發布紀錄")
        }
        .font(DashboardTypography.body)
        .accessibilityElement(children: .combine)
    }
}
