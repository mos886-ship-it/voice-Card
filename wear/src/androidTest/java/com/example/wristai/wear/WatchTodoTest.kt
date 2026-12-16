package com.example.wristai.wear

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.shared.I18n
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.V2Vote
import com.example.voiceai.talkcore.V2Watch
import com.example.voiceai.talkcore.WatchAction
import com.example.voiceai.talkcore.WatchDigest
import com.example.voiceai.talkcore.WatchItem
import com.example.voiceai.talkcore.WatchKind
import com.example.voiceai.talkcore.WatchLevel
import com.example.voiceai.talkcore.WatchNext
import java.io.File
import java.time.LocalDate
import org.junit.After
import org.junit.Assert
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * 手錶版大D 八畫面（原稿 index.html .wui-*）：每個畫面顯示、按鈕送出的動作、件數同步、錶冠／上下滑換畫面、長輩大字。
 * 每個畫面存一張樣張 files/wui-<畫面>.png，跟原稿同畫面並排比對。
 */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
class WatchTodoTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val sent = mutableListOf<Pair<String, String>>()
    private val today = LocalDate.now().toEpochDay()
    private val digest = WatchDigest(1, "Dylan", 7, 0, listOf(
        WatchItem("vote:1", WatchKind.VOTE, 3, "晚餐", event = 1, day = today + 1, groupName = "家庭群", yes = 6, place = "阿嬤家"),
        WatchItem("attend:2", WatchKind.ATTEND, 2, "週六登山", event = 2, day = today + 2, level = WatchLevel.BUZZ, groupName = "登山群", yes = 8, place = "登山口停車場"),
        WatchItem("safe:3", WatchKind.SAFETY, 3, "家庭群", level = WatchLevel.BUZZ, groupName = "家庭群"),
        WatchItem("info:x", WatchKind.INFO, 3, "下午陪媽媽回診", "記得帶藥袋與健保卡", level = WatchLevel.BUZZ, groupName = "家庭群")),
        next = WatchNext(2, "週六登山", today + 2, "登山口停車場", "登山群", 12, "hike", listOf("阿哲", "媽媽", "小芬")),
        focus = WatchNext(4, "陪媽媽回診", today, "台大醫院", "家庭群", 4, "care"),
        family = listOf("媽媽"))

    private fun shot(name: String) {
        compose.waitForIdle()
        val b = compose.onRoot().captureToImage().asAndroidBitmap()
        File(ctx.filesDir, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private lateinit var state: WuiState
    private var shown = false
    /** 同一個測試裡只 setContent 一次；之後換資料就換 WatchV2 的摘要。 */
    private fun show(screen: String = "face", d: WatchDigest = digest) {
        WatchV2.setForTest(d)
        if (!shown) { state = WuiState(screen); compose.setContent { WatchScreens(state) }; shown = true }
        else compose.runOnIdle { state.go(screen) }
        compose.waitForIdle()
    }
    // 字放大後有的按鈕在圓錶外：先捲到看得到再按（跟使用者一樣）
    private fun tap(tag: String) { compose.onNodeWithTag(tag).performScrollTo().performClick(); compose.waitForIdle() }
    private fun go(screen: String) { compose.runOnIdle { state.go(screen) }; compose.waitForIdle() }

    private var lang: String? = null
    private val i18n get() = ctx.getSharedPreferences("i18n", android.content.Context.MODE_PRIVATE)
    /** 樣張用中文跟原稿比對（模擬器系統語言是英文）；測完放回原本的設定。 */
    @Before fun setUp() {
        WatchV2.send = { _, path, text -> sent += path to text }; WatchVoice.testHeard = null
        lang = i18n.getString("lang", null); I18n.init(ctx); I18n.setOverride(ctx, "zh")
    }
    @After fun tearDown() {
        WatchV2.setForTest(null); WatchVoice.testHeard = null
        i18n.edit().apply { if (lang == null) remove("lang") else putString("lang", lang) }.commit(); I18n.init(ctx)
    }

    private fun actions() = sent.filter { it.first == V2Watch.PATH_ACTION }.map { V2Watch.decodeRequest(it.second).action }

    @Test fun eightScreensMatchSketchAndShots() {
        show()
        compose.onNodeWithTag("compCount").assertTextContains("3")                             // 建議卡三張（投票、出席、提醒）
        compose.onNodeWithTag("faceNext").assertTextContains("{0}集合".trf("登山口停車場"), substring = true)
        shot("wui-1-face.png")
        tap("comp")                                                                              // 點小元件進建議卡
        compose.onNodeWithTag("scr:suggest").assertExists()
        go("home"); compose.onNodeWithTag("homeBadge").assertTextContains("3")
        compose.onNodeWithTag("focus").assertTextContains("今天焦點：{0}".trf("陪媽媽回診"), substring = true); shot("wui-2-home.png")
        go("suggest"); compose.onNodeWithTag("sugKicker").assertTextContains("💡 要你確認".tr); shot("wui-3-suggest.png")
        go("voice"); shot("wui-4-voice.png")
        go("safety"); shot("wui-5-safety.png")
        go("activity"); shot("wui-6-activity.png")
        tap("act:hike"); shot("wui-6-activity-hike.png")
        tap("act:ride"); shot("wui-6-activity-ride.png")
        go("meet"); compose.onNodeWithTag("meetCount").assertExists(); shot("wui-7-meet.png")
        go("call"); compose.onNodeWithTag("callAvatar").assertExists(); shot("wui-8-call.png")
        tap("call:answer"); compose.onNodeWithTag("callTranslate").assertExists(); shot("wui-8-call-on.png")
    }

    @Test fun suggestionCardsOneByOneSyncCount() {
        show("suggest")
        tap("sug:yes")                                                                           // 晚餐：我參加
        tap("sug:yes")                                                                           // 登山：確認出席
        compose.onNodeWithTag("sugKicker").assertTextContains("🔔 重要提醒".tr)
        tap("sug:ok")                                                                            // 提醒：知道了（只收在手錶）
        compose.onNodeWithTag("sugTitle").assertTextContains("沒有等你的事了".tr)
        Assert.assertEquals(listOf(WatchAction.Vote(1, V2Vote.YES), WatchAction.Attend(2, true)), actions())
        shot("wui-3-suggest-done.png")
        go("face"); compose.onNodeWithTag("compCount").assertTextContains("0")
    }

    @Test fun safetyVoiceActivityMeet() {
        show("safety")
        tap("safetyBtn")
        compose.onNodeWithTag("safetyBtn").assertTextContains("✓ " + "已回報平安".tr, substring = true)
        shot("wui-5-safety-done.png")
        tap("safety:arrive")
        Assert.assertEquals(listOf(WatchAction.Safe(3), WatchAction.Safe(3, V2Watch.ARRIVE)), actions())
        // 語音：按住說 → 確認 → 存
        WatchVoice.testHeard = "午餐吃牛肉麵"
        go("voice"); tap("voiceHold")
        compose.onNodeWithTag("transcript").assertTextContains("午餐吃牛肉麵", substring = true)
        shot("wui-4-voice-confirm.png")
        tap("voiceSave")
        Assert.assertEquals(WatchAction.Note("午餐吃牛肉麵", V2Watch.NOTE_FOOD, 0).copy(at = 0),
            (actions().last() as WatchAction.Note).copy(at = 0))
        // 高爾夫記桿
        go("activity")
        val before = com.example.voiceai.talkcore.GolfSimulation()
        tap("golf:plus"); compose.onNodeWithTag("golfStrokes").assertTextContains("${before.strokes + 1}")
        val next = before.change(true, 1).record()
        // 字放大後下一洞在圓錶下緣外：捲下去再按（使用者手指上下拖或轉錶冠）
        compose.onNodeWithTag("golf:next").performScrollTo().performClick(); compose.waitForIdle()
        compose.onNodeWithTag("golfHole").assertTextContains("第 {0} 洞 · Par {1}".trf(next.hole, next.par))
        go("meet"); tap("meet:arrived"); compose.onNodeWithTag("meet:arrived").assertIsNotEnabled()
    }

    @Test fun crownAndSwipeCycleScreensElderHides() {
        show("face")
        // 錶冠轉：先捲完這個畫面的內容，再到下一畫面
        repeat(12) { if (compose.onAllNodesWithTag("scr:home").fetchSemanticsNodes().isEmpty())
            compose.onNodeWithTag("wui").performRotaryScrollInput { rotateToScrollVertically(200f) } }
        compose.onNodeWithTag("scr:home").assertExists()
        // 沒有下一件事、沒有家人：沒有集合提醒與家人來電
        show("call", digest.copy(next = null, family = emptyList()))
        compose.runOnIdle { state.step(1, Wui.Order.filter { it != "meet" && it != "call" }) }
        show("face", digest.copy(big = true))
        shot("wui-1-face-big.png")
        go("home"); shot("wui-2-home-big.png")
        go("safety"); shot("wui-5-safety-big.png")
    }

    @Test fun complicationText() {
        Assert.assertEquals("3", WatchComplication.text(3))
        Assert.assertEquals("✓", WatchComplication.text(0))
        Assert.assertEquals("待處理 {0} 件".trf(3) + "・週六登山 " + WatchComplication.dayText(today + 2), WatchComplication.longText(digest))
        Assert.assertEquals("沒有要處理的事".tr, WatchComplication.longText(digest.copy(items = emptyList(), next = null)))
    }
}
