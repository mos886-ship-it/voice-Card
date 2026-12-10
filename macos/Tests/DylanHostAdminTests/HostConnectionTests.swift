import Foundation
import Testing
@testable import DylanHostAdmin

struct HostConnectionTests {
    @Test func directRoutesSendCommunicationToS1Only() throws {
        let client = try #require(HostConnection(port: 10001, token: "test", s1Port: 10002)).client
        #expect(client.port(for: "health") == 10001)
        #expect(client.port(for: "usage/users") == 10001)
        #expect(client.port(for: "devices/admin") == 10002)
        #expect(client.port(for: "talk/activity") == 10002)
        #expect(HostConnection(port: 10001, token: "test", s1Port: 10001) == nil)
    }

    @Test(arguments: [
        (#"{"token":"local-fixture-token"}"#, 8765),
        (#"{"port":48766,"token":"local-fixture-token","devices":[]}"#, 48766)
    ])
    func readsLocalSettingsWithDefaultOrCustomPort(fixture: (String, Int)) throws {
        let home = try makeHome()
        defer { try? FileManager.default.removeItem(at: home) }
        try write(fixture.0, home: home)

        let connection = try HostConnection.local(home: home)
        #expect(connection == HostConnection(port: fixture.1, token: "local-fixture-token"))
    }

    @Test(arguments: [
        #"{"port":65536,"token":"valid-shape"}"#,
        #"{"token":""}"#,
        #"{"token":"contains\r\nheader"}"#,
        #"{"port":8765}"#,
        "not json"
    ])
    func rejectsInvalidConfiguration(contents: String) throws {
        let home = try makeHome()
        defer { try? FileManager.default.removeItem(at: home) }
        try write(contents, home: home)
        #expect(throws: (any Error).self) { try HostConnection.local(home: home) }
    }

    @Test func missingConfigurationFallsBackToManualConnection() throws {
        let home = try makeHome()
        defer { try? FileManager.default.removeItem(at: home) }
        #expect(throws: (any Error).self) { try HostConnection.local(home: home) }
    }

    private func makeHome() throws -> URL {
        let home = FileManager.default.temporaryDirectory.appending(path: UUID().uuidString)
        try FileManager.default.createDirectory(at: home.appending(path: "dylan-local"), withIntermediateDirectories: true)
        return home
    }

    private func write(_ contents: String, home: URL) throws {
        try contents.write(to: home.appending(path: "dylan-local/config.json"), atomically: true, encoding: .utf8)
    }
}
