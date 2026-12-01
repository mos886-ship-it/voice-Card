import Foundation

enum WorkerAvailability: String, CaseIterable, Identifiable {
    case idle, busy, offline, unreported

    var id: Self { self }

    var title: String {
        switch self {
        case .idle: "可接工作"
        case .busy: "忙碌"
        case .offline: "離線"
        case .unreported: "已登記・未回報"
        }
    }

    init(_ node: HostSnapshot.Health.Worker) {
        self = node.reported == false ? .unreported : node.online ? (node.busy ? .busy : .idle) : .offline
    }
}

enum WorkerCapability: String, CaseIterable, Identifiable {
    case asr = "quick_asr"
    case chat
    case report

    var id: Self { self }

    var title: String {
        switch self {
        case .asr: "台語辨識"
        case .chat: "AI 翻譯"
        case .report: "報告生成"
        }
    }

    var icon: String {
        switch self {
        case .asr: "waveform"
        case .chat: "character.bubble"
        case .report: "doc.text"
        }
    }

    func enabled(in settings: HostSnapshot.Health.WorkerDispatch) -> Bool {
        switch self {
        case .asr: settings.asr
        case .chat: settings.chat
        case .report: settings.reports
        }
    }
}

struct WorkerFleet {
    struct Counts: Equatable {
        let idle: Int
        let busy: Int
        let offline: Int

        var online: Int { idle + busy }
    }

    let nodes: [HostSnapshot.Health.Worker]

    func onlineSlots(for capability: WorkerCapability) -> (active: Int, total: Int)? {
        let compatible = nodes.filter { $0.online && $0.caps.contains(capability.rawValue) }
        var active = 0
        var total = 0
        guard !compatible.isEmpty else { return nil }
        for node in compatible {
            guard let used = node.active, let slots = node.slots, (1...32).contains(slots),
                  (0...slots).contains(used), !node.busy || used > 0 else { return nil }
            if capability == .asr {
                guard let asrUsed = node.asrActive, let asrSlots = node.asrSlots,
                      (1...slots).contains(asrSlots), (0...asrSlots).contains(asrUsed) else { return nil }
                active += asrUsed
                total += asrUsed + min(asrSlots - asrUsed, slots - used)
            } else {
                active += used
                total += slots
            }
        }
        return (active, total)
    }

    func counts(for capability: WorkerCapability? = nil) -> Counts {
        let relevant = capability.map { capability in
            nodes.filter { $0.caps.contains(capability.rawValue) }
        } ?? nodes
        let groups = Dictionary(grouping: relevant, by: WorkerAvailability.init)
        return Counts(idle: groups[.idle]?.count ?? 0,
                      busy: groups[.busy]?.count ?? 0,
                      offline: groups[.offline]?.count ?? 0)
    }
}
