import Foundation
import Testing
@testable import DylanHostAdmin

struct DashboardTileTests {
    @Test func savedOrderKeepsValidTilesAndAppendsMissingOnes() {
        let order = DashboardTile.arrangement(from: "versions,invalid,users,versions")
        #expect(Array(order.prefix(2)) == [.versions, .users])
        #expect(order.count == DashboardTile.allCases.count)
        #expect(Set(order) == Set(DashboardTile.allCases))
        #expect(DashboardTile.arrangement(from: "") == DashboardTile.allCases)
    }

    @Test func snapsNearEdgesAndPreservesDistantPositions() {
        let neighbor = CGRect(x: 100, y: 125, width: 90, height: 75)
        let nearRight = CGRect(x: 201, y: 129, width: 95, height: 85)
        #expect(DashboardSnap.origin(for: nearRight, near: [neighbor]) == CGPoint(x: 198, y: 125))
        let nearTop = CGRect(x: 105, y: 30, width: 75, height: 85)
        #expect(DashboardSnap.origin(for: nearTop, near: [neighbor]) == CGPoint(x: 100, y: 32))
        let distant = CGRect(x: 600, y: 129, width: 95, height: 85)
        #expect(DashboardSnap.origin(for: distant, near: [neighbor]) == distant.origin)
    }

    @Test func draggedTileDisplacesNeighborsWithoutOverlap() {
        let top = CGRect(x: 20, y: 0, width: 100, height: 60)
        let next = CGRect(x: 20, y: 68, width: 100, height: 60)
        let dragged = CGRect(x: 25, y: 30, width: 85, height: 50)
        let distant = CGRect(x: 150, y: 40, width: 80, height: 50)
        let result = DashboardSnap.avoidingOverlaps([top, next, dragged, distant], prioritizing: 2)
        #expect(result[2] == dragged)
        #expect(result[0].minY == dragged.maxY + 8)
        #expect(result[1].minY == result[0].maxY + 8)
        #expect(result[3] == distant)
        #expect(DashboardSnap.avoidingOverlaps(result) == result)
        for i in result.indices {
            #expect(!result.dropFirst(i + 1).contains { $0.intersects(result[i]) })
        }
    }
}
