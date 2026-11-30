import Foundation
import Testing
@testable import DylanHostAdmin

struct HostWorkerHealthTests {
    @Test func olderHostKeepsWorkerModuleHidden() throws {
        let health = try decode(admin: true)
        #expect(health.workers == nil)
        #expect(health.workerDispatch == nil)
        #expect(!health.showsWorkers)
        #expect(health.llmId == nil)
    }

    @Test func decodesWorkerStatesAndDispatchFlags() throws {
        let health = try decode(admin: true, extra: [
            "workers": [
                ["name": "windows", "online": true, "busy": true, "caps": ["quick", "chat"], "active": 1, "slots": 3],
                ["name": "backup", "online": false, "busy": false, "caps": []]
            ],
            "asr": "Breeze", "asr_id": "breeze",
            "llm": "Qwen3 8B", "llm_id": "mlx:fixture",
            "coordinator_only": true,
            "worker_dispatch": ["asr": true, "chat": false, "reports": true]
        ])
        #expect(health.showsWorkers)
        #expect(health.coordinatorOnly == true)
        #expect(health.workers?.first?.active == 1)
        #expect(health.workers?.first?.slots == 3)
        #expect(WorkerFleet(nodes: health.workers ?? []).onlineSlots(for: .chat)?.total == 3)
        #expect(health.asr == "Breeze")
        #expect(health.asrId == "breeze")
        #expect(health.llm == "Qwen3 8B")
        #expect(health.llmId == "mlx:fixture")
        #expect(health.workers?.map(\.name) == ["windows", "backup"])
        #expect(health.workers?.first?.busy == true)
        #expect(health.workers?.first?.caps == ["quick", "chat"])
        #expect(health.workers?.last?.online == false)
        #expect(health.workerDispatch?.asr == true)
        #expect(health.workerDispatch?.chat == false)
        #expect(health.workerDispatch?.reports == true)
    }

    @Test func supportsEmptyWorkerListAndRequiresAdmin() throws {
        let extra: [String: Any] = ["workers": []]
        #expect(try decode(admin: true, extra: extra).showsWorkers)
        #expect(try !decode(admin: false, extra: extra).showsWorkers)
    }

    private func decode(admin: Bool, extra: [String: Any] = [:]) throws -> HostSnapshot.Health {
        let body: [String: Any] = [
            "state": "ready", "busy": false, "admin": admin, "queue": 0, "wait_sec": 0
        ]
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        return try decoder.decode(HostSnapshot.Health.self, from: JSONSerialization.data(
            withJSONObject: body.merging(extra) { _, value in value }
        ))
    }
}
