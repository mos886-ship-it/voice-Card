import Testing
@testable import DylanHostAdmin

struct LocalTestingVersionsTests {
    @Test func readsOnlyLocalVersionsFromLatestSummary() {
        let versions = LocalTestingVersions(markdown: """
            ## 最近確認
            | iOS／iPadOS | 1.1.327，已確認安裝 | 2.0.7 | 待登錄 |
            | Android | 待核對 | 1.1.325 | 1.1.300 |
            ## 歷史
            | Android | 1.1.323，已確認安裝 |
            """)
        #expect(versions.iOS == "1.1.327")
        #expect(versions.android == nil)
    }
}
