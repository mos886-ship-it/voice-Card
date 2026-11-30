import Foundation
import Testing
@testable import DylanHostAdmin

@MainActor
struct ReleaseLedgerTests {
    @Test func recordsAndExportsStatusHistory() throws {
        let folder = FileManager.default.temporaryDirectory.appending(path: UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: folder) }
        let file = folder.appending(path: "releases.json")
        let ledger = ReleaseLedger(file: file)
        let id = try ledger.save(id: nil, channel: .appStore, version: "1.2", build: "45",
                                 update: ReleaseUpdate(status: .inReview))
        _ = try ledger.save(id: id, channel: .appStore, version: "1.2", build: "45",
                            update: ReleaseUpdate(status: .available, owner: "QA"))
        #expect(throws: ReleaseLedgerError.duplicate) {
            try ledger.save(id: nil, channel: .appStore, version: " 1.2 ", build: "45",
                            update: ReleaseUpdate())
        }
        #expect(throws: ReleaseLedgerError.invalidRollout) {
            try ledger.save(id: nil, channel: .playProduction, version: "1.2", build: "45",
                            update: ReleaseUpdate(status: .rollingOut, rollout: 100))
        }
        let reopened = ReleaseLedger(file: file)
        #expect(reopened.records.first?.updates.map(\.status) == [.inReview, .available])
        #expect(reopened.records.first?.current?.owner == "QA")
        _ = try reopened.save(id: nil, channel: .testFlight, version: "1.3", build: "46",
                              update: ReleaseUpdate(status: .available))
        _ = try reopened.save(id: nil, channel: .appStore, version: "1.4", build: "47",
                              update: ReleaseUpdate(status: .inReview))
        #expect(reopened.publishedRelease(in: .appStore)?.version == "1.2")
        #expect(reopened.publishedRelease(in: .testFlight)?.version == "1.3")
        #expect(reopened.publishedRelease(in: .playProduction) == nil)
        _ = try reopened.save(id: nil, channel: .playClosed, version: "2.1", build: "50",
                              update: ReleaseUpdate(status: .available))
        _ = try reopened.save(id: nil, channel: .playInternal, version: "2.2", build: "51",
                              update: ReleaseUpdate(status: .uploaded))
        #expect(reopened.latestTestingRelease(isApple: true)?.version == "1.3")
        #expect(reopened.latestTestingRelease(isApple: false)?.version == "2.1")
        let export = folder.appending(path: "export.json")
        try reopened.export(to: export)
        #expect(try Data(contentsOf: export) == Data(contentsOf: file))
    }

    @Test func preservesAnUnreadableLedger() throws {
        let file = FileManager.default.temporaryDirectory.appending(path: UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: file) }
        let original = Data("invalid JSON".utf8)
        try original.write(to: file)
        let ledger = ReleaseLedger(file: file)
        #expect(ledger.readError)
        #expect(throws: ReleaseLedgerError.unreadable) {
            try ledger.save(id: nil, channel: .testFlight, version: "1.2", build: "45",
                            update: ReleaseUpdate())
        }
        #expect(try Data(contentsOf: file) == original)
    }
}
