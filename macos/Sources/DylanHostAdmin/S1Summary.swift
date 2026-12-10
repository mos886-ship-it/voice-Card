import Foundation
import SwiftUI

struct S1Summary: Decodable {
    enum Service: String, CaseIterable, Identifiable, CodingKey {
        case nonAI = "non_ai"
        case postgresql, turn, push, backup

        var id: String { rawValue }
        var title: String {
            switch self {
            case .nonAI: "通訊服務"
            case .postgresql: "PostgreSQL"
            case .turn: "TURN"
            case .push: "推播設定"
            case .backup: "最近備份"
            }
        }
    }

    enum Status: String, Decodable {
        case ok, degraded, unknown
    }

    enum DecodeError: Error { case unsupportedVersion }

    struct Entry: Decodable {
        let status: Status
        let apns: Bool?
        let fcm: Bool?
        let finishedAt: Date?

        private enum CodingKeys: String, CodingKey {
            case status, apns, fcm
            case finishedAt = "finished_at"
        }

        init(from decoder: Decoder) throws {
            let fields = try decoder.container(keyedBy: CodingKeys.self)
            status = (try? fields.decode(Status.self, forKey: .status)) ?? .unknown
            apns = try? fields.decode(Bool.self, forKey: .apns)
            fcm = try? fields.decode(Bool.self, forKey: .fcm)
            let timestamp = try? fields.decode(String.self, forKey: .finishedAt)
            finishedAt = timestamp.flatMap { try? Date($0, strategy: .iso8601) }
        }
    }

    private enum CodingKeys: String, CodingKey {
        case version = "schema_version"
        case services
    }

    private let entries: [String: Entry]

    init(from decoder: Decoder) throws {
        let fields = try decoder.container(keyedBy: CodingKeys.self)
        guard try fields.decode(Int.self, forKey: .version) == 1 else {
            throw DecodeError.unsupportedVersion
        }
        guard let services = try? fields.nestedContainer(keyedBy: Service.self, forKey: .services) else {
            entries = [:]
            return
        }
        entries = Dictionary(uniqueKeysWithValues: Service.allCases.compactMap { service in
            (try? services.decode(Entry.self, forKey: service)).map { (service.rawValue, $0) }
        })
    }

    subscript(service: Service) -> Entry? { entries[service.rawValue] }
}

struct S1SummaryModule: View {
    let connection: HostConnection
    let port: Int?

    private struct Target: Equatable {
        let connection: HostConnection
        let port: Int?
    }

    @Environment(\.scenePhase) private var scenePhase
    @State private var summary: S1Summary?
    @State private var message = "尚未設定 S1 管理轉送埠"

    var body: some View {
        DashboardModule(title: "S1 後台", icon: "server.rack", tint: .blue) {
            if let summary {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 170), spacing: 8)], spacing: 8) {
                    ForEach(S1Summary.Service.allCases) { service in
                        serviceCard(service, entry: summary[service])
                    }
                }
            } else {
                Text(message).font(DashboardTypography.note).foregroundStyle(.secondary)
            }
        }
        .task(id: scenePhase == .active ? Target(connection: connection, port: port) : nil) {
            guard scenePhase == .active else { return }
            summary = nil
            guard let port, (1...65535).contains(port), port != connection.port else {
                message = port == nil ? "請在連線設定填入 S1 管理轉送埠" : "請填入有效且獨立的 S1 管理轉送埠"
                return
            }
            message = "讀取 S1 管理摘要中"
            let client = connection.s1Client(port: port)
            while !Task.isCancelled {
                do {
                    let result = try await client.s1Summary()
                    guard !Task.isCancelled else { return }
                    summary = result
                } catch {
                    guard !Task.isCancelled else { return }
                    summary = nil
                    switch error {
                    case S1Summary.DecodeError.unsupportedVersion: message = "S1 摘要版本不支援"
                    case HostError.accessDenied: message = "S1 拒絕存取，請確認管理者權限"
                    default: message = "無法取得 S1 管理摘要"
                    }
                }
                try? await Task.sleep(for: .seconds(8))
            }
        }
    }

    private func serviceCard(_ service: S1Summary.Service, entry: S1Summary.Entry?) -> some View {
        let status = entry?.status ?? .unknown
        return VStack(alignment: .leading, spacing: 6) {
            Text(service.title)
                .font(DashboardTypography.body.weight(.semibold))
            statusLabel(status)
            if service == .push, let entry {
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 8) {
                        Text("APNs \(configured(entry.apns))").fixedSize()
                        Text("FCM \(configured(entry.fcm))").fixedSize()
                    }
                    VStack(alignment: .leading, spacing: 3) {
                        Text("APNs \(configured(entry.apns))")
                        Text("FCM \(configured(entry.fcm))")
                    }
                }
                .font(DashboardTypography.note)
                .foregroundStyle(.secondary)
            } else if service == .backup {
                Text(entry?.finishedAt?.formatted(date: .abbreviated, time: .shortened) ?? "尚無備份時間")
                    .font(DashboardTypography.note)
                    .foregroundStyle(.secondary)
            }
        }
        .padding(10)
        .frame(maxWidth: .infinity, minHeight: 84, alignment: .topLeading)
        .background(.primary.opacity(0.045), in: RoundedRectangle(cornerRadius: 9))
        .accessibilityElement(children: .combine)
    }

    private func statusLabel(_ status: S1Summary.Status) -> some View {
        let label: String
        let level: ServiceSignal.Level
        switch status {
        case .ok: (label, level) = ("正常", .normal)
        case .degraded: (label, level) = ("異常", .stopped)
        case .unknown: (label, level) = ("未知", .pending)
        }
        return Label(label, systemImage: level.symbol + ".circle.fill")
            .font(DashboardTypography.note.weight(.semibold))
            .foregroundStyle(.primary)
            .labelStyle(.titleAndIcon)
            .padding(.horizontal, 7)
            .padding(.vertical, 3)
            .background(level.color.opacity(0.18), in: Capsule())
    }

    private func configured(_ value: Bool?) -> String {
        switch value {
        case true?: "已設定"
        case false?: "未設定"
        case nil: "未知"
        }
    }
}
