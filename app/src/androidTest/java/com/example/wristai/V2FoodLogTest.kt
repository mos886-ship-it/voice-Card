package com.example.wristai

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*

/** 飲食記錄（補齊 8 頁）：真實飲食記錄依日期分組、加總、篩選、搜尋；今天沒記的餐顯示還沒記；點一餐開明細。 */
class V2FoodLogTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val posts = mutableListOf<String>()
    private val opened = mutableListOf<String>()
    private lateinit var base: String

    @Before fun setUp() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation"))
        base = V2DailyFixtures.prepare(ctx, "foodlog")
        rule.setContent { com.example.wristai.ui.V2Today("foodlog", still = true, detail = { com.example.wristai.ui.FoodLogPage({}, listOf(7 to "家庭"), { id, text -> posts.add("$id:$text") }) { opened += it } }) {} }
    }
    @After fun tearDown() { V2DailyFixtures.clear(ctx, base) }
    private fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo()

    @Test fun groupsTotalsAndMissingMeal() {
        val today = java.time.LocalDate.now()
        node("fl:day:$today").assertTextContains("今日", substring = true).assertTextContains("約 1,200 大卡", substring = true)
        node("fl:day:${today.minusDays(1)}").assertTextContains("約 1,880 大卡", substring = true)
        rule.onNodeWithText("早餐 · 蛋餅＋無糖豆漿").assertExists()
        rule.onNodeWithText("約 780 大卡 · 蛋白質 40 g · 12:20").assertExists()
        node("fl:missing:3").assertExists()
        rule.onNodeWithTag("fl:missing:1", useUnmergedTree = true).assertDoesNotExist()
        node("fl:row:${base}1").performClick()
        val before = MeetingStore.get(ctx, "${base}1")!!.nutrition!!
        node("fl:portion:130").performClick()
        Assert.assertEquals(Math.round(before.kcal * 1.3f), MeetingStore.get(ctx, "${base}1")!!.nutrition!!.kcal)
        node("fl:portion:100").performClick()
        Assert.assertEquals(before, MeetingStore.get(ctx, "${base}1")!!.nutrition)
        node("fl:share").performClick()
        node("fl:group:7").performClick()
        node("fl:kcal").performClick()
        node("fl:cancel").performClick()
        Assert.assertTrue(posts.isEmpty())
        node("fl:share").performClick()
        node("fl:group:7").performClick()
        node("fl:confirm").performClick()
        Assert.assertTrue(posts.single().startsWith("7:"))
        Assert.assertFalse(posts.single().contains("大卡"))
        node("fl:detail").performClick()
        Assert.assertEquals("detail:${base}1", opened.last())
        node("fl:missing:3").performClick(); Assert.assertEquals("photo", opened.last())
        node("fl:say").performClick(); Assert.assertEquals("say", opened.last())
        node("fl:analysis").performClick(); Assert.assertEquals("foodanalysis", opened.last())
    }

    @Test fun filterAndSearch() {
        node("fl:filter:2").performClick()
        rule.onNodeWithText("午餐 · 阿嬤的牛肉麵").assertExists()
        rule.onNodeWithText("早餐 · 蛋餅＋無糖豆漿").assertDoesNotExist()
        node("fl:filter:0").performClick()
        node("fl:search").performTextInput("沙拉")
        rule.onNodeWithText("晚餐 · 雞胸沙拉＋地瓜").assertExists()
        rule.onNodeWithText("午餐 · 雞腿便當").assertDoesNotExist()
    }
}
