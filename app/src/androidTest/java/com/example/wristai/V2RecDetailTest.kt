package com.example.wristai

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.talkcore.RecDetail
import org.junit.*

/** 錄音明細（補齊 8 頁）：內容是那一筆的；播放、速度、點逐字稿跳播、勾待辦、待補項目、刪除要先確認。 */
class V2RecDetailTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var backs = 0

    @Before fun setUp() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation"))
        V2DailyFixtures.prepare(ctx, "recdetail")
        ActionItems.done(ctx).filter { it.startsWith(V2DailyFixtures.REC + "|") }
            .forEach { ActionItems.setDone(ctx, ActionItems.Item(V2DailyFixtures.REC, it.substringAfter('|'), null, null), false) }
        rule.setContent { com.example.wristai.ui.V2Today("recdetail", still = true, detail = { com.example.wristai.ui.RecDetailPage(V2DailyFixtures.REC) { backs++ } }) {} }
    }
    @After fun tearDown() { V2DailyFixtures.clear(ctx, V2DailyFixtures.REC) }

    private fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo()

    @Test fun showsThisRecordingsContent() {
        node("rd:title").assertTextEquals("會議錄音報告 · 專案週會")
        node("rd:meta").assertTextContains("42 分鐘", substring = true).assertTextContains("說話者 3 人", substring = true)
        rule.onNodeWithText("新版界面先上日常畫面，深度頁維持辨識對比。").assertExists()
        rule.onNodeWithText("決議：日常畫面全降反差").assertExists()
        rule.onNodeWithText("待辦：補齊八個新版頁面").assertExists()
        rule.onNodeWithText("工程 · 本週").assertExists()
        rule.onNodeWithText("好，決議就這樣，下週三前交接。").assertExists()
    }

    @Test fun renameSpeaker() {
        node("rd:speaker:0").performClick()
        node("rd:name").performTextReplacement("Mina")
        node("rd:saveName").performClick()
        node("rd:speaker:0").assertTextEquals("Mina")
        Assert.assertTrue(MeetingStore.get(ctx, V2DailyFixtures.REC)!!.speakerNames.containsValue("Mina"))
    }

    @Test fun playSpeedAndSeek() {
        node("rd:play").performClick()
        node("rd:status").assertTextEquals("▶ 播放中…")
        node("rd:speed:1.5").performClick()
        node("rd:play").performClick()
        node("rd:status").assertTextContains("已暫停在", substring = true)
        node("rd:line:1").performClick()   // 03:48：測試錄音只有 12 秒，跳到結尾
        node("rd:status").assertTextEquals("已跳到 03:48，按播放從這裡聽。")
    }

    @Test fun todoTicksAndPendingItemsSayPending() {
        node("rd:todo:1").performClick()
        Assert.assertTrue(ActionItems.Item(V2DailyFixtures.REC, "補齊八個新版頁面", null, null).key in ActionItems.done(ctx))
        node("rd:mark").performClick()
        node("rd:status").assertTextContains("⭐", substring = true)
        node("rd:shareGroup").performClick()
        node("rd:exportStatus").assertTextContains("沒有可分享", substring = true)
        node("rd:export").performClick()
        rule.onNodeWithText("錄音檔（m4a）").assertExists()
        rule.onNodeWithText("取消").performClick()
    }

    @Test fun deleteAsksFirst() {
        node("rd:delete").performClick()
        node("rd:deleteAsk").assertExists()
        node("rd:deleteNo").performClick()
        Assert.assertNotNull(MeetingStore.get(ctx, V2DailyFixtures.REC))
        node("rd:delete").performClick()
        node("rd:deleteYes").performClick()
        rule.waitForIdle()
        Assert.assertNull(MeetingStore.get(ctx, V2DailyFixtures.REC))
        Assert.assertTrue(backs > 0)
    }

    @Test fun parserIsShared() { Assert.assertEquals(4, RecDetail.lines(MeetingStore.transcriptFile(ctx, V2DailyFixtures.REC).readText()).size) }
}
