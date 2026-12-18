package com.example.wristai

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*

/** 分析（補齊 8 頁）：真實飲食記錄算平均與長條；點長條看那天；鈉待補；晚餐提醒待補；不用就收起；匯出就醫週報開匯出視窗。 */
class V2FoodAnalysisTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val opened = mutableListOf<String>()
    private lateinit var base: String

    @Before fun setUp() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation"))
        base = V2DailyFixtures.prepare(ctx, "foodanalysis")
        rule.setContent { com.example.wristai.ui.V2Today("foodanalysis", still = true, detail = { com.example.wristai.ui.FoodAnalysisPage({}) { opened += it } }) {} }
    }
    @After fun tearDown() { V2DailyFixtures.clear(ctx, base) }
    private fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo()

    @Test fun monthBarsNutrientsAndActions() {
        node("fa:month").performClick()
        val today = java.time.LocalDate.now()
        val i = today.dayOfMonth - 2
        Assume.assumeTrue(i >= 0)
        node("fa:bar:$i").performClick()
        node("fa:pickNote").assertTextContains("1,880", substring = true)
        node("fa:macro:3").assert(hasAnyDescendant(hasText("待補", substring = true)))
        node("fa:remind").performClick()
        node("fa:aiNote").assertTextContains("已加入", substring = true)
        node("fa:dismiss").performClick()
        rule.onNodeWithTag("fa:ai").assertDoesNotExist()
        node("fa:export").performClick()
        rule.onNodeWithText("PDF").assertExists()
        rule.onNodeWithText("取消").performClick()
        node("fa:log").performClick()
        Assert.assertEquals("foodlog", opened.last())
    }
}
