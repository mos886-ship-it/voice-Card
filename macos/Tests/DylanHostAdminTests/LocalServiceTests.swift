import Foundation
import Testing
@testable import DylanHostAdmin

struct LocalServiceTests {
    private let target = "gui/123/com.dylan.localai"

    @Test func splitServicesTrackGatewayAndTunnelIndependently() async throws {
        let home = try makeHome()
        let standalone = LocalService(home: home, domain: "gui/123") { _ in
            (113, "Could not find service")
        }
        #expect(await standalone.splitServices() == nil)
        let split = LocalService(home: home, domain: "gui/123") { args in
            if args.last == "gui/123/com.dylan.split-gateway" {
                return (0, "state = running")
            }
            #expect(args == ["print", "gui/123/com.dylan.s1-http-tunnel"])
            return (113, "Could not find service")
        }
        #expect(await split.splitServices() == .init(gateway: .running, tunnel: .unloaded))
    }

    @Test func runningHostChecksQueueAndApiBusyBeforeRestart() async throws {
        let home = try makeHome()
        defer { try? FileManager.default.removeItem(at: home) }
        let job = home.appending(path: "dylan-local/jobs/job-a")
        try FileManager.default.createDirectory(at: job, withIntermediateDirectories: true)
        let metadata = job.appending(path: "job.json")
        let service = LocalService(home: home, domain: "gui/123") { args in
            if args.first == "print" { return (0, "\tstate = running") }
            #expect(args == ["kickstart", "-k", target])
            return (0, "")
        }
        #expect(await service.state() == .running)
        #expect(try await !service.recover(allowRestart: false, hostBusy: false))

        await #expect(throws: LocalService.ServiceError.unreadableJobs) {
            _ = try await service.recover(allowRestart: true, hostBusy: false)
        }
        for state in ["queued", "running"] {
            try Data("{\"state\":\"\(state)\"}".utf8).write(to: metadata)
            await #expect(throws: LocalService.ServiceError.activeJobs) {
                _ = try await service.recover(allowRestart: true, hostBusy: false)
            }
        }
        try Data(#"{"state":"done"}"#.utf8).write(to: metadata)
        await #expect(throws: LocalService.ServiceError.activeJobs) {
            _ = try await service.recover(allowRestart: true, hostBusy: true)
        }
        #expect(try await service.recover(allowRestart: true, hostBusy: false))
    }

    @Test func startingAStoppedServiceDoesNotUseKillFlag() async throws {
        let service = LocalService(domain: "gui/123") { args in
            if args.first == "print" { return (0, "\tstate = waiting\n\t\tstate = running") }
            #expect(args == ["kickstart", target])
            return (0, "")
        }
        #expect(await service.state() == .loaded)
        #expect(try await service.recover(allowRestart: false, hostBusy: false))
    }

    @Test func missingServiceBootstrapsOnlyItsOwnAgent() async throws {
        let home = try makeHome()
        defer { try? FileManager.default.removeItem(at: home) }
        let agent = home.appending(path: "Library/LaunchAgents/com.dylan.localai.plist")
        let service = LocalService(home: home, domain: "gui/123") { args in
            if args.first == "print" { return (113, "Could not find service") }
            #expect(args == ["bootstrap", "gui/123", agent.path])
            return (0, "")
        }
        #expect(await service.state() == .unloaded)
        await #expect(throws: LocalService.ServiceError.missingAgent) {
            _ = try await service.recover(allowRestart: false, hostBusy: false)
        }
        try FileManager.default.createDirectory(at: agent.deletingLastPathComponent(), withIntermediateDirectories: true)
        try Data().write(to: agent)
        #expect(try await service.recover(allowRestart: false, hostBusy: false))
    }

    @Test func unavailableLaunchdNeverAttemptsRecovery() async throws {
        let service = LocalService(domain: "gui/123") { args in
            #expect(args == ["print", target])
            return (1, "Permission denied")
        }
        #expect(await service.state() == .unavailable)
        await #expect(throws: LocalService.ServiceError.statusUnavailable) {
            _ = try await service.recover(allowRestart: true, hostBusy: false)
        }
    }

    @Test func logsReturnOnlyTimesAndCategoriesFromRecentLines() async throws {
        let home = try makeHome()
        defer { try? FileManager.default.removeItem(at: home) }
        let output = home.appending(path: "dylan-local/server.log")
        let padding = String(repeating: "00:00:00 secret error detail\n", count: 6000)
            + String(repeating: "00:00:01 ordinary message\n", count: 251)
        try (padding + """
        12:32:01 listening on :8765
        12:32:02 upload failed: Bearer synthetic-secret-value
        synthetic-secret-value Traceback
        """).write(to: output, atomically: true, encoding: .utf8)

        let events = try await LocalService(home: home).recentEvents()
        #expect(events.count == 3)
        #expect(events.map(\.time) == ["", "12:32:02", "12:32:01"])
        #expect(events.map(\.kind) == [.error, .uploadFailure, .startup])
        #expect(!String(describing: events).contains("synthetic-secret-value"))
    }

    private func makeHome() throws -> URL {
        let home = FileManager.default.temporaryDirectory.appending(path: UUID().uuidString)
        try FileManager.default.createDirectory(at: home.appending(path: "dylan-local"), withIntermediateDirectories: true)
        return home
    }
}
