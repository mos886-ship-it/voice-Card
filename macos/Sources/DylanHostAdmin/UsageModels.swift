import Foundation

struct UsageFilter: Equatable {
    let end: Date
    let days: Int
    let subject: String
    let feature: String
    let page: Int

    var query: [URLQueryItem] {
        let calendar = Calendar.current
        let day = calendar.startOfDay(for: end)
        let start = calendar.date(byAdding: .day, value: 1 - days, to: day) ?? day
        let nextDay = calendar.date(byAdding: .day, value: 1, to: day) ?? day.addingTimeInterval(86400)
        return [
            URLQueryItem(name: "start", value: String(Int(start.timeIntervalSince1970))),
            URLQueryItem(name: "end", value: String(Int(nextDay.timeIntervalSince1970))),
            URLQueryItem(name: "subject", value: subject),
            URLQueryItem(name: "feature", value: feature),
            URLQueryItem(name: "page", value: String(page))
        ]
    }
}

struct UsageTotals: Decodable, Sendable {
    let calls: Int
    let inputTokens: Int
    let outputTokens: Int
    let estimated: Int
    let unknown: Int
    let failed: Int
}

struct UsageSummary: Decodable, Sendable {
    struct Operation: Decodable, Identifiable, Sendable {
        let id: String
        let feature: String
        let subject: String
        let at: Date
        let calls: Int
        let inputTokens: Int
        let outputTokens: Int
        let unknown: Int
    }

    let total: UsageTotals
    let subjects: [String]
    let operations: [Operation]
    let hasMore: Bool
}

struct UsageDetail: Decodable, Sendable {
    struct Event: Decodable, Identifiable, Sendable {
        let id: Int
        let at: Date
        let model: String
        let inputTokens: Int?
        let outputTokens: Int?
        let quality: String
        let status: String
    }

    let events: [Event]
}

struct UsageDirectory: Decodable, Sendable {
    struct Person: Decodable, Identifiable, Sendable {
        let id: String
        let name: String
    }

    let people: [Person]
    let assignments: [String: String]

    func name(for subject: String, devices: [HostSnapshot.Device]) -> String {
        if subject == "shared" { return "共用／未歸屬" }
        if let person = people.first(where: { $0.id == subject }) { return person.name }
        if subject.hasPrefix("device:") {
            let id = String(subject.dropFirst("device:".count))
            return devices.first(where: { $0.id == id })?.name ?? "未歸屬裝置 \(id)"
        }
        return "未歸屬"
    }
}

enum UsageFeature: String, CaseIterable, Identifiable {
    case report, nutrition, aiAPI = "ai_api"
    var id: String { rawValue }
    var title: String {
        switch self {
        case .report: "報告"
        case .nutrition: "飲食分析"
        case .aiAPI: "AI API"
        }
    }
}

struct UsageUsers: Decodable, Sendable {
    struct User: Decodable, Identifiable, Sendable {
        struct Device: Decodable, Identifiable, Sendable {
            let id: String
            let name: String
        }

        enum Availability: String, Decodable, Sendable {
            case online, offline, untracked
        }

        let id: String
        let name: String
        let tracksUsage: Bool
        let devices: [Device]
        let availability: Availability
        let lastSeen: Date?
        let calls: Int
        let chats: Int
        let usage: UsageTotals?
    }

    let users: [User]
}
