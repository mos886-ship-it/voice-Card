package com.example.wristai

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*

/** 錄音頁（補齊 8 頁）：真的用手機錄音機錄、計時、結束後出現整理卡並能開新版明細；檢查暫停、繼續及標記重點。 */
class V2RecordTest {
    @get:Rule val rule = createComposeRule()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val opened = mutableListOf<String>()

    @Before fun setUp() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        inst.uiAutomation.grantRuntimePermission(ctx.packageName, android.Manifest.permission.RECORD_AUDIO)
        V2DailyFixtures.prepare(ctx, "record")
        rule.setContent { com.example.wristai.ui.V2Today("record", still = true, detail = { com.example.wristai.ui.RecordPage({}) { opened += it } }) {} }
    }
    @After fun tearDown() {
        PhoneRecorder.active.value?.let { a -> PhoneRecordingService.stop(ctx); Thread.sleep(1500); MeetingStore.delete(ctx, a.meetingId) }
        ctx.getSharedPreferences("v2-record", 0).getString("last", null)?.takeIf { it.isNotEmpty() && !it.startsWith(V2DailyFixtures.REC) }?.let { MeetingStore.delete(ctx, it) }
        V2DailyFixtures.clear(ctx, V2DailyFixtures.REC)
        ctx.getSharedPreferences("v2-record", 0).edit().clear().commit()
    }
    private fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo()

    @Test fun recentListOpensNewDetail() {
        node("rec:row:0").performClick()
        Assert.assertEquals("recdetail/" + V2DailyFixtures.REC, opened.single())
        node("rec:status").assertTextContains("還沒開始", substring = true)
    }

    @Test fun recordTimerPendingAndFinish() {
        node("rec:start").performClick()
        rule.waitUntil(10000) { PhoneRecorder.active.value != null }
        val id = PhoneRecorder.active.value!!.meetingId
        rule.waitUntil(6000) { rule.onAllNodesWithText("00:02", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        node("rec:mark").performClick()
        rule.waitForIdle()
        check(java.io.File(MeetingStore.dir(ctx,id),"marks.txt").readText().trim().toInt() >= 1)
        node("rec:status").assertTextContains("⭐", substring = true)
        node("rec:start").performClick()
        node("rec:status").assertTextContains("已暫停", substring = true)
        val paused = PhoneRecorder.active.value!!
        Assert.assertTrue(paused.paused)
        val seconds = paused.audioSeconds
        Thread.sleep(1300)
        Assert.assertEquals(seconds, paused.audioSeconds)
        node("rec:start").performClick()
        rule.waitUntil(6000) { (PhoneRecorder.active.value?.audioSeconds ?: 0) > seconds }
        node("rec:stop").performClick()
        rule.waitUntil(10000) { PhoneRecorder.active.value == null }
        node("rec:status").assertTextContains("錄音結束", substring = true)
        node("rec:open").performClick()
        Assert.assertEquals("recdetail/$id", opened.last())
        node("rec:speakers").performClick()
        node("rec:status").assertTextContains("隱藏說話者", substring = true)
        node("rec:speakers").performClick()
        node("rec:hint").performClick()
        Assert.assertFalse(ctx.getSharedPreferences("v2-record", 0).getBoolean("hint", true))
    }
}
