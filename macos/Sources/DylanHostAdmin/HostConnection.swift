import Foundation

struct HostConnection: Equatable, Sendable {
    let port: Int
    let s1Port: Int?
    private let token: String

    init?(port: Int, token: String, s1Port: Int? = nil) {
        guard (1...65535).contains(port),
              !token.isEmpty, token.utf8.count <= 1024,
              token.utf8.allSatisfy({ (33...126).contains($0) }) else { return nil }
        guard s1Port.map({ (1...65535).contains($0) && $0 != port }) ?? true else { return nil }
        self.s1Port = s1Port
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
        let routesFile = home.appending(path: "dylan-local/admin-local-routes.json")
        let routes: LocalRoutes?
        if FileManager.default.fileExists(atPath: routesFile.path) {
            routes = try JSONDecoder().decode(LocalRoutes.self, from: Data(contentsOf: routesFile))
        } else {
            routes = nil
        }
        guard let connection = Self(port: routes?.aiPort ?? config.port ?? 8765,
                                    token: config.token, s1Port: routes?.s1Port) else {
            throw ConfigurationError.invalid
        }
        return connection
    }

    var client: HostClient { HostClient(port: port, token: token, s1Port: s1Port) }

    func s1Client(port: Int) -> HostClient { HostClient(port: port, token: token) }

    private struct LocalRoutes: Decodable {
        let aiPort: Int
        let s1Port: Int
    }

    private struct Configuration: Decodable {
        let port: Int?
        let token: String
    }

    private enum ConfigurationError: Error { case invalid }
}
