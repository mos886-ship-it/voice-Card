import Foundation

struct HostConnection: Equatable, Sendable {
    let port: Int
    private let token: String
    /// 主機設定的對外位址（config.json 的 public_url），配對 QR 用；手動連線時沒有。
    let publicURL: String?

    init?(port: Int, token: String, publicURL: String? = nil) {
        guard (1...65535).contains(port),
              !token.isEmpty, token.utf8.count <= 1024,
              token.utf8.allSatisfy({ (33...126).contains($0) }) else { return nil }
        self.port = port
        self.token = token
        self.publicURL = publicURL.flatMap { URL(string: $0)?.host != nil ? $0 : nil }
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
        guard let connection = Self(port: config.port ?? 8765, token: config.token, publicURL: config.publicUrl) else {
            throw ConfigurationError.invalid
        }
        return connection
    }

    var client: HostClient { HostClient(port: port, token: token) }

    private struct Configuration: Decodable {
        let port: Int?
        let token: String
        let publicUrl: String?

        enum CodingKeys: String, CodingKey { case port, token, publicUrl = "public_url" }
    }

    private enum ConfigurationError: Error { case invalid }
}
