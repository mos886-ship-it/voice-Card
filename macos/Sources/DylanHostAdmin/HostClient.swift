import Foundation

struct HostSnapshot: Sendable {
    let health: Health
    let models: Models
    let jobs: [Job]
    let devices: Devices

    struct Health: Decodable, Sendable {
        let state: String
        let busy: Bool
        let admin: Bool
        let queue: Int
        let waitSec: Int
        let serviceStartedAt: Date?
        let modelsReadyAt: Date?
    }

    struct Models: Decodable, Sendable {
        let asr: String
        let llm: String
        let asrOptions: [Model]
        let llmOptions: [Model]
    }

    struct Model: Decodable, Identifiable, Sendable {
        let id: String
        let label: String
    }

    struct Jobs: Decodable, Sendable {
        let jobs: [Job]
    }

    struct Job: Decodable, Identifiable, Sendable {
        let id: String
        let state: String
        let created: Date
        let ahead: Int?
        let waitSec: Int?
    }

    struct Devices: Decodable, Sendable {
        let devices: [Device]
        let passwordSet: Bool
    }

    struct Device: Decodable, Identifiable, Sendable {
        let id: String
        let name: String
        let admin: Bool
        let lastSeen: Date?
    }
}

private final class LocalSessionDelegate: NSObject, URLSessionTaskDelegate {
    func urlSession(
        _ session: URLSession,
        task: URLSessionTask,
        willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest,
        completionHandler: @escaping @Sendable (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }
}

struct HostClient: Sendable {
    let port: Int
    let token: String

    private static let session: URLSession = {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.timeoutIntervalForRequest = 8
        configuration.timeoutIntervalForResource = 12
        configuration.connectionProxyDictionary = [
            "HTTPEnable": 0, "HTTPSEnable": 0, "SOCKSEnable": 0,
            "ProxyAutoConfigEnable": 0, "ProxyAutoDiscoveryEnable": 0
        ]
        return URLSession(configuration: configuration, delegate: LocalSessionDelegate(), delegateQueue: nil)
    }()

    func snapshot() async throws -> HostSnapshot {
        // Check credentials first so an authentication error is reported consistently.
        let health: HostSnapshot.Health = try await get("health")
        async let models: HostSnapshot.Models = get("models")
        async let jobs: HostSnapshot.Jobs = get("jobs")
        async let devices: HostSnapshot.Devices = get("devices")
        return try await HostSnapshot(health: health, models: models, jobs: jobs.jobs, devices: devices)
    }

    private func get<Response: Decodable & Sendable>(_ endpoint: String) async throws -> Response {
        guard (1...65535).contains(port),
              let url = URL(string: "http://127.0.0.1:\(port)/v1/\(endpoint)") else {
            throw HostError.invalidPort
        }
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData)
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        let (data, response) = try await Self.session.data(for: request)
        guard let response = response as? HTTPURLResponse else { throw HostError.invalidResponse }
        switch response.statusCode {
        case 200: break
        case 401, 403: throw HostError.accessDenied
        default: throw HostError.http(response.statusCode)
        }
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        decoder.dateDecodingStrategy = .secondsSince1970
        return try decoder.decode(Response.self, from: data)
    }
}

enum HostError: LocalizedError {
    case invalidPort
    case invalidResponse
    case accessDenied
    case http(Int)

    var errorDescription: String? {
        switch self {
        case .invalidPort: "請輸入 1 至 65535 的連接埠。"
        case .invalidResponse: "主機回傳的格式無法辨識。"
        case .accessDenied: "主機拒絕存取，請確認存取碼及權限。"
        case .http(let status): "主機回傳 HTTP \(status)。"
        }
    }
}
