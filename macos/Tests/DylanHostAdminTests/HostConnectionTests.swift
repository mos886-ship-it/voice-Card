import Foundation
import Testing
@testable import DylanHostAdmin

struct HostConnectionTests {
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

struct PairingLinkTests {
    @Test func buildsAppPairLink() throws {
        let link = try #require(PairingLink.make(publicURL: "http://example.test:8765", code: "ab-12"))
        let parts = try #require(URLComponents(string: link))
        #expect(parts.scheme == "dylan" && parts.host == "pair")
        #expect(parts.queryItems?.first { $0.name == "url" }?.value == "http://example.test:8765")
        #expect(parts.queryItems?.first { $0.name == "code" }?.value == "ab-12")
        #expect(PairingLink.image(link) != nil)
    }

    @Test func rejectsMissingParts() {
        #expect(PairingLink.make(publicURL: "not a url", code: "x") == nil)
        #expect(PairingLink.make(publicURL: "https://example.test", code: "") == nil)
    }

    @Test func readsPublicURLFromLocalSettings() throws {
        let home = FileManager.default.temporaryDirectory.appending(path: UUID().uuidString)
        try FileManager.default.createDirectory(at: home.appending(path: "dylan-local"), withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: home) }
        try Data(#"{"token":"local-fixture-token","public_url":"https://example.test"}"#.utf8)
            .write(to: home.appending(path: "dylan-local/config.json"))
        #expect(try HostConnection.local(home: home).publicURL == "https://example.test")
    }
}
