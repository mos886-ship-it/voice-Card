package com.example.wristai

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*

/** 說（補齊 8 頁）：上一段的整理結果（重點、決議、待辦）照實列出、可開明細；語言切換與分類儲存；大麥克風真的錄一段、再按結束。 */
class V2SayTest {
    @get:Rule val rule = createComposeRule()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val opened = mutableListOf<String>()

    @Before fun setUp() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        inst.uiAutomation.grantRuntimePermission(ctx.packageName, android.Manifest.permission.RECORD_AUDIO)
        V2DailyFixtures.prepare(ctx, "say")
        rule.setContent { com.example.wristai.ui.V2Today("say", still = true, detail = { com.example.wristai.ui.SayPage({}) { opened += it } }) {} }
    }
    @After fun tearDown() {
        PhoneRecorder.active.value?.let { a -> PhoneRecordingService.stop(ctx); Thread.sleep(1500); MeetingStore.delete(ctx, a.meetingId) }
        ctx.getSharedPreferences("v2-say", 0).getString("last", null)?.takeIf { it.isNotEmpty() && !it.startsWith(V2DailyFixtures.REC) }?.let { MeetingStore.delete(ctx, it) }
        V2DailyFixtures.clear(ctx, V2DailyFixtures.REC)
        ctx.getSharedPreferences("v2-say", 0).edit().clear().commit()
    }
    private fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo()

    @Test fun lastResultPendingLangAndRecord() {
        node("say:transcript").assertExists()
        node("say:item:0").assert(hasAnyDescendant(hasText("重點")))
        rule.onAllNodesWithText("待辦", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty().let(Assert::assertTrue)
        node("say:text:0").performTextReplacement("測試提醒")
        node("say:category:0").performClick()
        node("say:keep").performClick()
        rule.runOnIdle {
            val saved = MeetingStore.get(ctx, V2DailyFixtures.REC)!!.spokenNotes!!
            Assert.assertEquals("測試提醒", org.json.JSONArray(saved).getJSONArray(0).getString(1))
        }
        Assert.assertEquals("recdetail/" + V2DailyFixtures.REC, opened.last())
        node("say:lang:台語").performClick()
        node("say:status").assertTextContains("台語", substring = true)
        node("say:lang:國語").performClick()
        node("say:mic").performClick()
        rule.waitUntil(10000) { PhoneRecorder.active.value != null }
        val id = PhoneRecorder.active.value!!.meetingId
        Thread.sleep(2000)
        node("say:mic").performClick()
        rule.waitUntil(10000) { PhoneRecorder.active.value == null }
        node("say:status").assertTextContains("收到了", substring = true)
        rule.runOnIdle { Assert.assertEquals(id, ctx.getSharedPreferences("v2-say", 0).getString("last", null)) }
    }
}
