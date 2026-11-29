import Foundation

struct HostSnapshot: Sendable {
    let health: Health
    let models: Models
    let jobs: [Job]
    let devices: Devices
    let talk: TalkStats?

    struct Health: Decodable, Sendable {
        let state: String
        let busy: Bool
        let admin: Bool
        let queue: Int
        let waitSec: Int
        let serviceStartedAt: Date?
        let modelsReadyAt: Date?
        let talkStats: Bool?
    }

    struct TalkStats: Decodable, Sendable {
        let online: Int
        let friendships: Int
        let groups: Int
        let groupMessages: Int
        let groupFileBytes: Int64
        let stunRunning: Bool
    }

    struct Models: Decodable, Sendable {
        let asr: String
        let llm: String
        let asrId: String?
        let llmId: String?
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

    enum Change: Sendable {
        case asr(String), llm(String), deviceRole(String, Bool), revokeDevice(String), deleteJob(String)
    }

    func apply(_ change: Change) async throws {
        switch change {
        case .asr(let id): try await post("config", body: ["asr": id])
        case .llm(let id): try await post("config", body: ["llm": id])
        case .deviceRole(let id, let admin): try await post("devices/admin", body: ["id": id, "admin": admin])
        case .revokeDevice(let id): try await post("devices/revoke", body: ["id": id])
        case .deleteJob(let id):
            guard id.range(of: #"^[A-Za-z0-9-]+$"#, options: .regularExpression) != nil else {
                throw HostError.invalidResponse
            }
            _ = try await send("jobs/\(id)", method: "DELETE")
        }
    }

    private func post(_ endpoint: String, body: [String: Any]) async throws {
        let data = try JSONSerialization.data(withJSONObject: body)
        _ = try await send(endpoint, method: "POST", body: data)
    }

    func snapshot() async throws -> HostSnapshot {
        // Check credentials first so an authentication error is reported consistently.
        let health: HostSnapshot.Health = try await get("health")
        async let models: HostSnapshot.Models = get("models")
        async let jobs: HostSnapshot.Jobs = get("jobs")
        async let devices: HostSnapshot.Devices = get("devices")
        async let talk = talkStats(available: health.admin && health.talkStats == true)
        return try await HostSnapshot(health: health, models: models, jobs: jobs.jobs, devices: devices, talk: talk)
    }

    private func talkStats(available: Bool) async throws -> HostSnapshot.TalkStats? {
        guard available else { return nil }
        do {
            return try await get("talk/stats")
        } catch HostError.http(404) {
            return nil   // Older Dylan Hosts used the generic talk route.
        } catch HostError.accessDenied {
            return nil
        }
    }

    private func get<Response: Decodable & Sendable>(_ endpoint: String) async throws -> Response {
        let data = try await send(endpoint)
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        decoder.dateDecodingStrategy = .secondsSince1970
        return try decoder.decode(Response.self, from: data)
    }

    private func send(_ endpoint: String, method: String = "GET", body: Data? = nil) async throws -> Data {
        guard (1...65535).contains(port),
              let url = URL(string: "http://127.0.0.1:\(port)/v1/\(endpoint)") else {
            throw HostError.invalidPort
        }
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData)
        request.httpMethod = method
        request.httpBody = body
        if body != nil { request.setValue("application/json", forHTTPHeaderField: "Content-Type") }
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        let (data, response) = try await Self.session.data(for: request)
        guard let response = response as? HTTPURLResponse else { throw HostError.invalidResponse }
        switch response.statusCode {
        case 200...299: break
        case 401, 403: throw HostError.accessDenied
        default: throw HostError.http(response.statusCode)
        }
        return data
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
