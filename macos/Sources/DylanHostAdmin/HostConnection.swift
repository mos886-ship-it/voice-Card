import Foundation

struct HostConnection: Equatable, Sendable {
    let port: Int
    private let token: String

    init?(port: Int, token: String) {
        guard (1...65535).contains(port),
              !token.isEmpty, token.utf8.count <= 1024,
              token.utf8.allSatisfy({ (33...126).contains($0) }) else { return nil }
        self.port = port
        self.token = token
    }

    static func local(home: URL = FileManager.default.homeDirectoryForCurrentUser) throws -> Self {
        let url = home.appending(path: "dylan-local/config.json")
        let file = try FileHandle(forReadingFrom: url)
        defer { try? file.close() }
        let limit = 1024 * 1024
        guard let data = try file.read(upToCount: limit + 1), data.count <= limit else {
            throw ConfigurationError.invalid
        }
        let config = try JSONDecoder().decode(Configuration.self, from: data)
        guard let connection = Self(port: config.port ?? 8765, token: config.token) else {
            throw ConfigurationError.invalid
        }
        return connection
    }

    var client: HostClient { HostClient(port: port, token: token) }

    func s1Client(port: Int) -> HostClient { HostClient(port: port, token: token) }

    private struct Configuration: Decodable {
        let port: Int?
        let token: String
    }

    private enum ConfigurationError: Error { case invalid }
}
