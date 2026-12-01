import Testing
@testable import DylanHostAdmin

struct WorkerFleetTests {
    @Test func countsOnlyCompatibleWorkersAndIgnoresStaleBusyFlag() {
        let fleet = WorkerFleet(nodes: [
            .init(name: "worker-a", online: true, busy: false, caps: ["chat", "quick_asr"]),
            .init(name: "worker-b", online: true, busy: true, caps: ["chat", "report"]),
            .init(name: "worker-c", online: false, busy: true, caps: ["chat"]),
            .init(name: "worker-d", online: false, busy: false, caps: ["quick_asr"])
        ])
        #expect(fleet.counts() == .init(idle: 1, busy: 1, offline: 2))
        #expect(fleet.counts(for: .chat) == .init(idle: 1, busy: 1, offline: 1))
        #expect(fleet.counts(for: .report) == .init(idle: 0, busy: 1, offline: 0))
        #expect(fleet.counts(for: .asr) == .init(idle: 1, busy: 0, offline: 1))
    }

    @Test func knownUbuntuUsesItsLiveEntryOnceReported() {
        let node = HostSnapshot.Health.Worker(name: "ubuntu-3080", online: true, busy: false,
                                              caps: ["quick_asr"])
        #expect(WorkerFleet(nodes: []).unreportedNames.contains(node.name))
        let fleet = WorkerFleet(nodes: [node])
        #expect(!fleet.unreportedNames.contains(node.name))
        #expect(fleet.counts().online == 1)
    }
}
