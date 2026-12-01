import Foundation

struct HostSnapshot: Sendable {
    let health: Health
    let models: Models
    let jobs: [Job]
    let devices: Devices
    let talk: TalkStats?
    let activity: TalkActivity?
    let usageToday: UsageTotals?
    let usageUsers: UsageUsers?

    struct Health: Decodable, Sendable {
        struct Worker: Decodable, Identifiable, Sendable {
            struct Profile: Decodable, Sendable {
                let alias: String?
                let location: String?
                let asr: String?
                let chat: String?
                let report: String?
            }

            let name: String
            let online: Bool
            let busy: Bool
            let caps: [String]
            var active: Int? = nil
            var slots: Int? = nil
            var asrActive: Int? = nil
            var asrSlots: Int? = nil
            var reported: Bool? = nil
            var configuredCaps: [String]? = nil
            var profile: Profile? = nil

            var id: String { name }
        }

        struct WorkerDispatch: Decodable, Sendable {
            let asr: Bool
            let chat: Bool
            let reports: Bool
        }

        let state: String
        let busy: Bool
        let admin: Bool
        let queue: Int
        let waitSec: Int
        let serviceStartedAt: Date?
        let modelsReadyAt: Date?
        let talkStats: Bool?
        let talkActivity: Bool?
        let aiUsage: Bool?
        let usageUsers: Bool?
        let asr: String?
        let llm: String?
        let asrId: String?
        let llmId: String?
        let workers: [Worker]?
        let workerDispatch: WorkerDispatch?
        let coordinatorOnly: Bool?

        var showsWorkers: Bool {
            admin && (workers != nil || workerDispatch != nil)
        }
    }

    struct TalkStats: Decodable, Sendable {
        let online: Int
        let friendships: Int
        let groups: Int
        let groupMessages: Int
        let groupFileBytes: Int64
        let stunRunning: Bool
    }

    struct TalkActivity: Decodable, Sendable {
        struct Call: Decodable, Identifiable, Sendable {
            let id: String
            let groupName: String?
            let participants: [String]
        }

        struct Chat: Decodable, Identifiable, Sendable {
            let id: String
            let name: String
            let direct: Bool
            let participants: [String]
        }

        struct User: Decodable, Identifiable, Sendable {
            let id: String
            let name: String
            let lastSeen: Date
        }

        let calls: [Call]
        let groupChats: [Chat]
        let onlineUsers: [User]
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
        case asr(String), llm(String), deviceRole(String, Bool), revokeDevice(String), deleteJob(String), endCall(String)
    }

    func apply(_ change: Change) async throws {
        switch change {
        case .asr(let id): try await post("config", body: ["asr": id])
        case .llm(let id): try await post("config", body: ["llm": id])
        case .deviceRole(let id, let admin): try await post("devices/admin", body: ["id": id, "admin": admin])
        case .revokeDevice(let id): try await post("devices/revoke", body: ["id": id])
        case .endCall(let id): try await post("talk/activity/end", body: ["room": id])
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

    func usage(filter: UsageFilter) async throws -> UsageSummary {
        try await get("usage", query: filter.query)
    }

    func usageEvents(operation: String) async throws -> UsageDetail {
        try await get("usage/detail", query: [URLQueryItem(name: "operation", value: operation)])
    }

    func usageDirectory() async throws -> UsageDirectory {
        try await get("usage/directory")
    }

    func assignUsage(device: String, person: String?, name: String?) async throws {
        var body = ["device": device]
        if let person { body["person"] = person }
        if let name { body["name"] = name }
        try await post("usage/assign", body: body)
    }

    private func todayUsage(available: Bool) async -> UsageTotals? {
        guard available else { return nil }
        let filter = UsageFilter(end: .now, days: 1, subject: "", feature: "", page: 0)
        return try? await get("usage", query: filter.query + [URLQueryItem(name: "totals", value: "1")])
    }

    private func todayUsers(available: Bool) async -> UsageUsers? {
        guard available else { return nil }
        let filter = UsageFilter(end: .now, days: 1, subject: "", feature: "", page: 0)
        return try? await get("usage/users", query: filter.query)
    }

    func health() async throws -> HostSnapshot.Health {
        try await get("health")
    }

    func snapshot() async throws -> HostSnapshot {
        // Check credentials first so an authentication error is reported consistently.
        let health = try await health()
        async let models: HostSnapshot.Models = get("models")
        async let jobs: HostSnapshot.Jobs = get("jobs")
        async let devices: HostSnapshot.Devices = get("devices")
        async let talk: HostSnapshot.TalkStats? = optionalAdminData("talk/stats", available: health.admin && health.talkStats == true)
        async let activity: HostSnapshot.TalkActivity? = optionalAdminData(
            "talk/activity", available: health.admin && health.talkActivity == true
        )
        async let usage = todayUsage(available: health.admin && health.aiUsage == true)
        async let users = todayUsers(available: health.admin && health.usageUsers == true)
        return try await HostSnapshot(health: health, models: models, jobs: jobs.jobs, devices: devices,
                                      talk: talk, activity: activity, usageToday: usage, usageUsers: users)
    }

    private func optionalAdminData<Response: Decodable & Sendable>(
        _ endpoint: String, available: Bool
    ) async throws -> Response? {
        guard available else { return nil }
        do {
            return try await get(endpoint)
        } catch HostError.http(404) {
            return nil
        } catch HostError.accessDenied {
            return nil
        }
    }

    private func get<Response: Decodable & Sendable>(
        _ endpoint: String, query: [URLQueryItem] = []
    ) async throws -> Response {
        let data = try await send(endpoint, query: query)
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        decoder.dateDecodingStrategy = .secondsSince1970
        return try decoder.decode(Response.self, from: data)
    }

    private func send(
        _ endpoint: String, method: String = "GET", body: Data? = nil, query: [URLQueryItem] = []
    ) async throws -> Data {
        guard (1...65535).contains(port) else { throw HostError.invalidPort }
        var address = URLComponents()
        address.scheme = "http"
        address.host = "127.0.0.1"
        address.port = port
        address.path = "/v1/\(endpoint)"
        if !query.isEmpty { address.queryItems = query }
        guard let url = address.url else { throw HostError.invalidResponse }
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
