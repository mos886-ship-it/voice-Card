import SwiftUI

struct LocalTestingVersions {
    let iOS: String?
    let iPadOS: String?
    let android: String?
    let watchOS: String?
    let wearOS: String?

    init(markdown: String) {
        let summary = markdown.components(separatedBy: "## 最近確認").dropFirst().first?
            .components(separatedBy: "\n## ").first ?? ""
        func version(for platform: String) -> String? {
            for row in summary.split(separator: "\n") where row.hasPrefix("|") {
                let cells = row.dropFirst().split(separator: "|", omittingEmptySubsequences: false)
                    .map { $0.trimmingCharacters(in: .whitespaces) }
                guard cells.count >= 2, cells[0] == platform else { continue }
                guard let value = cells[1].split(whereSeparator: {
                    $0 == "，" || $0.isWhitespace
                }).first, value.first?.isNumber == true else { return nil }
                return String(value)
            }
            return nil
        }
        iOS = version(for: "iOS")
        iPadOS = version(for: "iPadOS")
        android = version(for: "Android")
        watchOS = version(for: "watchOS")
        wearOS = version(for: "Wear OS")
    }

    static let bundled: Self = {
        let markdown = Bundle.main.url(forResource: "VERSIONS", withExtension: "md").flatMap {
            try? String(contentsOf: $0, encoding: .utf8)
        }
        return Self(markdown: markdown ?? "")
    }()
}

struct SoftwareVersionsView: View {
    @Environment(\.openWindow) private var openWindow
    @Environment(ReleaseLedger.self) private var ledger
    private let local = LocalTestingVersions.bundled

    var body: some View {
        DashboardModule(title: "軟體版本", icon: "app.badge.checkmark", tint: .blue, fillsHeight: true) {
            VStack(alignment: .leading, spacing: 6) {
                Text("測試版").font(DashboardTypography.card).accessibilityAddTraits(.isHeader)
                Grid(alignment: .leading, horizontalSpacing: 6, verticalSpacing: 4) {
                    GridRow {
                        Color.clear.frame(width: 1, height: 1)
                        columnHeader("本機")
                        columnHeader("商店")
                    }
                    GridRow {
                        platform("iOS")
                        version(local.iOS ?? "待核對")
                        releaseVersion(ledger.latestTestingRelease(isApple: true))
                    }
                    GridRow {
                        platform("iPadOS")
                        version(local.iPadOS ?? "待核對")
                        platform("同 iOS").help("iPhone 與 iPad 共用 TestFlight 發行")
                    }
                    GridRow {
                        platform("Android")
                        version(local.android ?? "待核對")
                        releaseVersion(ledger.latestTestingRelease(isApple: false))
                    }
                    GridRow {
                        platform("watchOS")
                        version(local.watchOS ?? "待核對")
                        platform("待核對")
                    }
                    GridRow {
                        platform("Wear OS")
                        version(local.wearOS ?? "待核對")
                        platform("待核對")
                    }
                }
                Divider()
                Text("登錄版").font(DashboardTypography.card).accessibilityAddTraits(.isHeader)
                HStack(alignment: .top, spacing: 6) {
                    registered("iOS／iPadOS", ledger.publishedRelease(in: .appStore))
                    registered("Android", ledger.publishedRelease(in: .playProduction))
                }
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

    private func platform(_ name: String) -> some View {
        Text(name).font(DashboardTypography.note).foregroundStyle(.secondary)
    }

    private func columnHeader(_ name: String) -> some View {
        platform(name).accessibilityAddTraits(.isHeader)
    }

    private func registered(_ name: String, _ release: ReleaseRecord?) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            platform(name)
            releaseVersion(release)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }

    private func releaseVersion(_ release: ReleaseRecord?) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            version(release?.version ?? (ledger.readError ? "讀取失敗" : "未登錄"))
            if let release {
                Text("Build \(release.build)")
                    .font(DashboardTypography.note)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
            }
        }
        .help(release.map { "\($0.channel.title) · \($0.label)" } ?? "版本發布紀錄")
    }

    private func version(_ value: String) -> some View {
        Text(value)
            .font(DashboardTypography.body.weight(.semibold))
            .monospacedDigit()
            .lineLimit(1)
            .minimumScaleFactor(0.75)
            .help(value)
    }
}
