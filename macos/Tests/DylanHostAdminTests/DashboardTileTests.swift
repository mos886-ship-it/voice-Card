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

    @Test func dropPayloadOnlyAcceptsDashboardTiles() {
        #expect(DashboardTile(dragValue: DashboardTile.versions.dragValue) == .versions)
        #expect(DashboardTile(dragValue: "versions") == nil)
    }
}
