import Foundation
import Observation

enum ReleaseChannel: String, Codable, CaseIterable, Identifiable {
    case appStore, testFlight, playProduction, playOpen, playClosed, playInternal

    var id: Self { self }
    var title: String {
        switch self {
        case .appStore: "App Store"
        case .testFlight: "TestFlight"
        case .playProduction: "Google Play 正式版"
        case .playOpen: "Google Play 公開測試"
        case .playClosed: "Google Play 封閉測試"
        case .playInternal: "Google Play 內部測試"
        }
    }
    var isTesting: Bool { self != .appStore && self != .playProduction }
    var isApple: Bool { self == .appStore || self == .testFlight }
    var console: URL {
        // Fixed HTTPS destinations. Store authentication stays in the browser.
        URL(string: isApple ? "https://appstoreconnect.apple.com/" : "https://play.google.com/console/")!
    }
}

enum ReleaseStatus: String, Codable, CaseIterable, Identifiable {
    case preparing, uploaded, inReview, approved, rejected, rollingOut, available, halted

    var id: Self { self }
    var title: String {
        switch self {
        case .preparing: "準備中"
        case .uploaded: "已上傳"
        case .inReview: "審查中"
        case .approved: "已核准"
        case .rejected: "遭退回"
        case .rollingOut: "分階段發布"
        case .available: "已上架／可測試"
        case .halted: "已暫停"
        }
    }
    var actionable: Bool { self != .available }
}

struct ReleaseUpdate: Codable, Identifiable, Equatable {
    var id = UUID()
    var date = Date()
    var status: ReleaseStatus = .preparing
    var owner = ""
    var nextAction = ""
    var notes = ""
    var followUp: Date?
    var rollout: Int?
}

struct ReleaseRecord: Codable, Identifiable, Equatable {
    var id = UUID()
    var channel: ReleaseChannel
    var version: String
    var build: String
    var updates: [ReleaseUpdate]

    var current: ReleaseUpdate? { updates.last }
    var publishedAt: Date? {
        updates.first { $0.status == .available }?.date
    }
    var label: String { "\(version) (\(build))" }
}

enum ReleaseLedgerError: LocalizedError {
    case missingVersion, duplicate, missingRecord, invalidRollout, unreadable

    var errorDescription: String? {
        switch self {
        case .missingVersion: "請填寫版本與建置號。"
        case .duplicate: "這個通路已有相同版本與建置號。"
        case .missingRecord: "找不到這筆發行紀錄。"
        case .invalidRollout: "分階段發布比例須為 1–99%。"
        case .unreadable: "無法讀取本機紀錄，請先檢查資料檔。"
        }
    }
}

@MainActor @Observable
final class ReleaseLedger {
    private(set) var records: [ReleaseRecord] = []
    private(set) var readError = false
    private let file: URL

    init(file: URL = URL.applicationSupportDirectory
        .appending(path: "Dylan Host Admin", directoryHint: .isDirectory)
        .appending(path: "releases.json")) {
        self.file = file
        do {
            records = try JSONDecoder().decode([ReleaseRecord].self, from: Data(contentsOf: file))
        } catch let error as CocoaError where error.code == .fileReadNoSuchFile {
            return
        } catch {
            readError = true
        }
    }

    func publishedRelease(in channel: ReleaseChannel) -> ReleaseRecord? {
        latestAvailable { $0 == channel }
    }

    func latestTestingRelease(isApple: Bool) -> ReleaseRecord? {
        latestAvailable { $0.isTesting && $0.isApple == isApple }
    }

    private func latestAvailable(includes: (ReleaseChannel) -> Bool) -> ReleaseRecord? {
        records.filter { includes($0.channel) && $0.current?.status == .available }
            .max { ($0.publishedAt ?? .distantPast) < ($1.publishedAt ?? .distantPast) }
    }

    func save(id: UUID?, channel: ReleaseChannel, version: String, build: String,
              update: ReleaseUpdate) throws -> UUID {
        guard !readError else { throw ReleaseLedgerError.unreadable }
        let version = version.trimmingCharacters(in: .whitespacesAndNewlines)
        let build = build.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !version.isEmpty, !build.isEmpty else { throw ReleaseLedgerError.missingVersion }
        guard !records.contains(where: {
            $0.id != id && $0.channel == channel && $0.version == version && $0.build == build
        }) else { throw ReleaseLedgerError.duplicate }
        if update.status == .rollingOut, !(1...99).contains(update.rollout ?? 0) {
            throw ReleaseLedgerError.invalidRollout
        }

        var snapshot = update
        snapshot.id = UUID()
        snapshot.date = .now
        if snapshot.status != .rollingOut { snapshot.rollout = nil }
        var next = records
        let recordID: UUID
        if let id {
            guard let index = next.firstIndex(where: { $0.id == id }) else {
                throw ReleaseLedgerError.missingRecord
            }
            next[index].updates.append(snapshot)
            recordID = id
        } else {
            let record = ReleaseRecord(channel: channel, version: version, build: build, updates: [snapshot])
            next.append(record)
            recordID = record.id
        }
        try FileManager.default.createDirectory(at: file.deletingLastPathComponent(),
                                                withIntermediateDirectories: true)
        try Self.encode(next).write(to: file, options: .atomic)
        records = next
        return recordID
    }

    func export(to destination: URL) throws {
        guard !readError else { throw ReleaseLedgerError.unreadable }
        try Self.encode(records).write(to: destination, options: .atomic)
    }

    private static func encode(_ records: [ReleaseRecord]) throws -> Data {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        return try encoder.encode(records)
    }
}
