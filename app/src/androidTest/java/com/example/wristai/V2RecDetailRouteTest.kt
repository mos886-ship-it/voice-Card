package com.example.wristai

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*

/** 新版「記錄」點一筆錄音，開的是新版錄音明細（不是舊頁）；返回回到記錄。 */
class V2RecDetailRouteTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun recordingOpensNewDetail() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation"))
        V2DailyFixtures.prepare(ctx, "recdetail")
        try {
            val legacy = mutableListOf<String>()
            rule.setContent { com.example.wristai.ui.V2Shell("v2-recdetail-route", startPage = "records") { r, _ -> legacy += r } }
            rule.onNodeWithText("會議錄音報告 · 專案週會").performScrollTo().performClick()
            rule.onNodeWithTag("recdetailBody").assertExists()
            Assert.assertTrue(legacy.none { it.startsWith("detail:") })
            rule.onNodeWithTag("dailyBack", useUnmergedTree = true).performClick()
            rule.onNodeWithTag("recdetailBody").assertDoesNotExist()
        } finally { V2DailyFixtures.clear(ctx, V2DailyFixtures.REC); ctx.getSharedPreferences("v2-recdetail-route", 0).edit().clear().commit() }
    }
}
