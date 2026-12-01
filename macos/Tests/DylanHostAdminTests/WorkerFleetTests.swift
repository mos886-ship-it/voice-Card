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

    @Test func inventoryDoesNotCountUnreportedNodesAndHonorsASRSlots() {
        let missing = HostSnapshot.Health.Worker(name: "pending", online: false, busy: false, caps: [],
                                                reported: false, configuredCaps: ["quick_asr"])
        let active = HostSnapshot.Health.Worker(name: "live", online: true, busy: true,
                                               caps: ["quick_asr", "chat"], active: 2, slots: 24,
                                               asrActive: 1, asrSlots: 2, reported: true)
        let fleet = WorkerFleet(nodes: [missing, active])
        #expect(WorkerAvailability(missing) == .unreported)
        #expect(fleet.counts().online == 1)
        #expect(fleet.counts().offline == 0)
        #expect(fleet.onlineSlots(for: .chat)?.total == 24)
        #expect(fleet.onlineSlots(for: .asr)?.total == 2)
    }
}
