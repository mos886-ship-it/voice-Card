import Foundation
import Testing
@testable import DylanHostAdmin

struct S1SummaryTests {
    @Test func decodesS1MixedStatusFixture() throws {
        let json = """
        {
          "schema_version": 1,
          "generated_at": "2026-12-10T06:00:00+00:00",
          "services": {
            "non_ai": {
              "status": "ok"
            },
            "postgresql": {
              "status": "ok",
              "storage": "relational"
            },
            "turn": {
              "status": "unknown",
              "reason": "timeout"
            },
            "push": {
              "status": "degraded",
              "reason": "not_configured",
              "apns": true,
              "fcm": false
            },
            "backup": {
              "status": "ok",
              "finished_at": "2026-12-10T04:00:00+00:00"
            }
          }
        }
        """
        let result = try JSONDecoder().decode(S1Summary.self, from: Data(json.utf8))
        #expect(result[.nonAI]?.status == .ok)
        #expect(result[.postgresql]?.status == .ok)
        #expect(result[.turn]?.status == .unknown)
        #expect(result[.push]?.status == .degraded)
        #expect(result[.push]?.apns == true)
        #expect(result[.push]?.fcm == false)
        #expect(result[.backup]?.finishedAt != nil)
    }

    @Test func toleratesMalformedSectionsAndRejectsUnknownVersion() throws {
        let json = #"{"schema_version":1,"services":{"turn":false,"backup":{"status":"ok","finished_at":false},"future":true}}"#
        let result = try JSONDecoder().decode(S1Summary.self, from: Data(json.utf8))
        #expect(result[.turn] == nil)
        #expect(result[.nonAI] == nil)
        #expect(result[.backup]?.status == .ok)
        #expect(result[.backup]?.finishedAt == nil)

        let future = #"{"schema_version":2,"services":{}}"#
        #expect(throws: S1Summary.DecodeError.unsupportedVersion) {
            try JSONDecoder().decode(S1Summary.self, from: Data(future.utf8))
        }
    }
}
