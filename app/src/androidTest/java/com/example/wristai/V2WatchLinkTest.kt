package com.example.wristai

import android.app.NotificationManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.SafetyAction
import com.example.voiceai.talkcore.safety
import com.example.voiceai.talkcore.updateSafety
import com.example.voiceai.talkcore.V2Event
import com.example.voiceai.talkcore.V2Group
import com.example.voiceai.talkcore.V2Phase
import com.example.voiceai.talkcore.V2Vote
import com.example.voiceai.talkcore.V2Watch
import com.example.voiceai.talkcore.V2Workspace
import com.example.voiceai.talkcore.WatchAction
import com.example.voiceai.talkcore.WatchRequest
import com.example.wristai.ui.V2Notify
import com.example.wristai.ui.V2Shell
import com.example.wristai.ui.V2WatchLink
import com.example.wristai.ui.WatchStatus
import com.example.wristai.ui.watchStatusSource
import org.junit.After
import org.junit.Assert
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * 手錶版大D（手機端）：錶上按的動作套回模擬工作區並存檔、摘要推送去重、「我的裝置」卡的兩種狀態、
 * 手錶版大D 頁顯示手錶會看到的待辦、通知分兩個頻道（震動／不震動）。
 */
class V2WatchLinkTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val storage = "v2-test-" + java.util.UUID.randomUUID()
    private val prefs get() = ctx.getSharedPreferences(storage, 0)
    private fun state() = V2Workspace.decode(prefs.getString("workspace", null)!!)
    private val today = java.time.LocalDate.now().toEpochDay()
    private val base = V2Workspace(
        groups = listOf(V2Group(1, "Club", owner = 1, members = setOf(1, 2, 3), expires = 0),
            V2Group(2, "我們這一家", owner = 1, members = setOf(1, 2), expires = 0)),
        events = listOf(
            V2Event(1, 1, host = 1, module = "dinner", title = "老朋友聚餐", day = today + 5, place = "P", minimum = 1, limit = 10,
                audience = setOf(1, 2, 3)),
            V2Event(2, 1, host = 1, module = "hike", title = "週末登山", day = today + 2, place = "P", minimum = 1, limit = 10,
                audience = setOf(1, 2), phase = V2Phase.CONFIRMED, votes = mapOf(1 to V2Vote.YES, 2 to V2Vote.YES), queue = listOf(1))))
        .updateSafety(2, 1, SafetyAction.Invite(setOf(2)), 1).updateSafety(2, 2, SafetyAction.Accept(1), 2)

    @Before fun setUp() {
        prefs.edit().putString("workspace", base.encode()).putInt("actor", 2).commit()
        ctx.getSharedPreferences("v2-watch", 0).edit().clear().putBoolean("asked", true).commit()   // 安裝詢問另外測
    }
    @After fun tearDown() {
        watchStatusSource = { WatchStatus() }
        com.example.wristai.ui.watchStoreAvailable = { BuildConfig.STORE_BUILD }
        ctx.deleteSharedPreferences(storage)
        ctx.getSharedPreferences("v2-watch", 0).edit().clear().commit()
    }

    @Test fun watchActionsLandInWorkspace() {
        val now = System.currentTimeMillis()
        Assert.assertTrue(V2WatchLink.push(ctx, storage, base, 2, now))
        Assert.assertFalse(V2WatchLink.push(ctx, storage, base, 2, now + 1_000))                 // 沒變不重推
        Assert.assertEquals(3, V2WatchLink.pending(ctx))                                          // 建議卡：投票、出席、提醒；平安另有畫面
        Assert.assertTrue(V2WatchLink.handle(ctx, V2Watch.encode(WatchRequest(2, WatchAction.Vote(1, V2Vote.NO)))))
        Assert.assertTrue(V2WatchLink.handle(ctx, V2Watch.encode(WatchRequest(2, WatchAction.Attend(2, true)))))
        Assert.assertTrue(V2WatchLink.handle(ctx, V2Watch.encode(WatchRequest(2, WatchAction.Safe(2)))))
        val s = state()
        Assert.assertEquals(V2Vote.NO, s.events.first { it.id == 1 }.votes[2])
        Assert.assertEquals(listOf(1, 2), s.events.first { it.id == 2 }.queue)
        Assert.assertNotNull(s.safety(2, 2).reports[2])
        Assert.assertEquals(1, V2WatchLink.pending(ctx))                                          // 投票、出席都處理了；剩提醒卡（錶上按「知道了」才收）
        // 手機換了身分：錶上舊身分的動作不套用
        Assert.assertFalse(V2WatchLink.handle(ctx, V2Watch.encode(WatchRequest(3, WatchAction.Safe(2)))))
        Assert.assertFalse(V2WatchLink.handle(ctx, "壞掉的"))
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        val b = compose.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(ctx.filesDir, name).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private var lang: String? = null
    private val i18n get() = ctx.getSharedPreferences("i18n", 0)
    /** 畫面樣張用中文跟原稿比對；測完放回原本的語言設定。 */
    private fun chinese() { lang = i18n.getString("lang", null); com.example.voiceai.shared.I18n.setOverride(ctx, "zh") }
    private fun restoreLang() {
        i18n.edit().apply { if (lang == null) remove("lang") else putString("lang", lang) }.commit(); com.example.voiceai.shared.I18n.init(ctx)
    }

    private fun openMe(page: String? = null) {
        compose.setContent { V2Shell(storage, null) { _, _ -> error("Unexpected legacy route") } }
        compose.waitForIdle()
        compose.onNodeWithTag("nav4").performClick()
        compose.waitForIdle()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("device:watch").fetchSemanticsNodes().isNotEmpty() }
        page?.let { compose.onNodeWithTag(it).performScrollTo().performClick(); compose.waitForIdle() }
    }
    private fun find(tag: String) = compose.onNodeWithTag(tag).performScrollTo()

    @Test fun deviceCardsAndWatchPage() {
        chinese()
        try {
            watchStatusSource = { WatchStatus(paired = true, installed = false, node = "n1", name = "Galaxy Watch") }
            openMe()
            compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("device:watch").assertTextContains("已配對 · 尚未安裝".tr, substring = true); true }.getOrDefault(false) }
            compose.onNodeWithTag("device:car").assertTextContains("尚未啟用".tr, substring = true)
            shot("v2-devices.png")
            compose.onNodeWithTag("device:watch").performClick(); compose.waitForIdle()
            compose.onNodeWithTag("watchStateTag").assertTextContains("尚未安裝".tr)
            compose.onNodeWithTag("watchSideTitle").assertTextContains("偵測到你的手錶".tr)
            compose.onNodeWithTag("watchFaceStatus").assertTextContains("還沒有大D".tr)
            shot("v2-watch-page.png")
            find("watchLater").performClick()                                                     // 稍後：7 天後再一次
            find("watchStatus").assertTextContains("✓ 好，7 天後", substring = true)
            Assert.assertEquals(1, ctx.getSharedPreferences("v2-watch", 0).getInt("later", 0))
            find("wface:1"); find("complicationCount").assertTextContains("3")
            shot("v2-watch-page-2.png")
            // 測試版：手錶版不在 Play 商店 → 不開商店（不然手錶跳「找不到項目」），改說明
            com.example.wristai.ui.watchStoreAvailable = { false }
            find("watchInstall").performClick()
            find("watchStatus").assertTextContains("這是測試版".tr, substring = true)
            compose.onNodeWithTag("watchStateTag").assertTextContains("尚未安裝".tr)
            com.example.wristai.ui.watchStoreAvailable = { true }                               // 商店版
            find("watchInstall").performClick()                                                   // 去商店確認 → 安裝中
            compose.onNodeWithTag("watchStateTag").assertTextContains("安裝中".tr)
            watchStatusSource = { WatchStatus(paired = true, installed = true, node = "n1", name = "Galaxy Watch") }
            compose.waitUntil(8_000) { runCatching { compose.onNodeWithTag("watchStateTag").assertTextContains("已安裝".tr); true }.getOrDefault(false) }
            compose.onNodeWithTag("watchFaceStatus").assertTextContains("早安，我是大D".tr)
            Assert.assertTrue(ctx.getSharedPreferences("v2-watch", 0).getBoolean("greeted", false))      // 打過招呼，建議卡不再出
            shot("v2-watch-installed.png")
        } finally { restoreLang() }
    }

    @Test fun carPageEnables() {
        chinese()
        try {
            ctx.getSharedPreferences("v2-car", 0).edit().clear().commit()
            openMe("device:car")
            compose.onNodeWithTag("carStateTag").assertTextContains("尚未啟用".tr)
            shot("v2-car-page.png")
            find("carEnable").performClick()
            compose.onNodeWithTag("carStateTag").assertTextContains("已啟用".tr)
            Assert.assertTrue(ctx.getSharedPreferences("v2-car", 0).getBoolean("enabled", false))
            find("car:speak").performClick()
            Assert.assertFalse(ctx.getSharedPreferences("v2-car", 0).getBoolean("speak", true))
            shot("v2-car-page-2.png")
        } finally { ctx.getSharedPreferences("v2-car", 0).edit().clear().commit(); restoreLang() }
    }

    /** 車機版三個畫面（照原稿）：車機頁兩個連結 → GPS 共享（停止共享）→ 側欄回首頁（七件事）→ 對話（語音回覆確認才送、停車展開、來電）。 */
    @Test fun carScreensFollowTheOriginal() {
        chinese()
        com.example.wristai.ui.carRotate = false
        try {
            openMe("device:car")
            find("carscreen/gps").performClick(); compose.waitForIdle()
            compose.onNodeWithTag("gpsShareTag").assertTextContains("共享中 · 剩 1 小時 42 分".tr)
            shot("car-gps.png")
            compose.onNodeWithTag("gps:share").performScrollTo().performClick()
            compose.onNodeWithTag("gpsShareTag").assertTextContains("已停止共享".tr)
            compose.onNodeWithTag("gps:who").performScrollTo().performClick()
            compose.onNodeWithTag("gpsStatus").assertTextContains("—", substring = true)                 // 停了就沒有你的抵達時間
            compose.onNodeWithTag("carDock").performClick(); compose.waitForIdle()
            compose.onNodeWithTag("carHome").assertExists()
            compose.onNodeWithTag("car:attend").performScrollTo().performClick()
            compose.onNodeWithTag("carStatus").assertTextContains("✓ 已確認出席", substring = true)
            compose.onNodeWithTag("carHome").performScrollTo()
            shot("car-home.png")
            compose.onNodeWithTag("car:chat").performScrollTo().performClick(); compose.waitForIdle()
            compose.onNodeWithTag("chat:voice").performScrollTo().performClick()
            compose.onNodeWithTag("carDraft").assertExists()                                            // 唸回確認，還沒送
            compose.onNodeWithTag("draft:send").performScrollTo().performClick()
            compose.onNodeWithTag("carChatStatus").assertTextContains("✓ 已送出到", substring = true)
            compose.onAllNodesWithTag("carDraft").assertCountEquals(0)
            compose.onNodeWithTag("carPark").performScrollTo().performClick()
            compose.onNodeWithTag("carThread").assertExists()
            compose.onNodeWithTag("call:video").performScrollTo().performClick()
            compose.onNodeWithTag("carCallTitle").assertTextEquals("📹 與媽媽視訊中".tr)                 // 停車才有畫面
            compose.onNodeWithTag("carChat").performScrollTo()
            shot("car-chat.png")
        } finally { com.example.wristai.ui.carRotate = true; restoreLang() }
    }

    @Test fun suggestionCardRemindsTwiceAtMost() {
        watchStatusSource = { WatchStatus(paired = true, installed = false, node = "n1", name = "Galaxy Watch") }
        val now = System.currentTimeMillis()
        Assert.assertTrue(com.example.wristai.ui.WatchRemind.showCard(ctx, now))
        com.example.wristai.ui.WatchRemind.later(ctx, now)
        Assert.assertFalse(com.example.wristai.ui.WatchRemind.showCard(ctx, now + 1_000))
        Assert.assertTrue(com.example.wristai.ui.WatchRemind.showCard(ctx, now + com.example.wristai.ui.WatchRemind.WEEK))   // 7 天後再一次
        com.example.wristai.ui.WatchRemind.later(ctx, now + com.example.wristai.ui.WatchRemind.WEEK)
        com.example.wristai.ui.WatchRemind.later(ctx, now + 2 * com.example.wristai.ui.WatchRemind.WEEK)
        Assert.assertFalse(com.example.wristai.ui.WatchRemind.showCard(ctx, now + 9 * com.example.wristai.ui.WatchRemind.WEEK))  // 最多 2 次
    }

    @Test fun asksOnceToInstallOnWatch() {
        chinese()
        try {
            ctx.getSharedPreferences("v2-watch", 0).edit().putBoolean("asked", false).commit()
            watchStatusSource = { WatchStatus(paired = true, installed = false, node = "n1", name = "Galaxy Watch") }
            compose.setContent { V2Shell(storage, null) { _, _ -> error("Unexpected legacy route") } }
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("firstOpen").fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
            val b = compose.onNodeWithTag("firstOpen").captureToImage().asAndroidBitmap()
            java.io.File(ctx.filesDir, "v2-watch-ask.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            compose.onNodeWithTag("askLater").performClick()
            compose.waitForIdle()
            Assert.assertTrue(compose.onAllNodesWithTag("firstOpen").fetchSemanticsNodes().isEmpty())
            Assert.assertTrue(ctx.getSharedPreferences("v2-watch", 0).getBoolean("asked", false))      // 只問這一次
        } finally { restoreLang() }
    }

    @Test fun notificationChannelsSplitByLevel() {
        if (android.os.Build.VERSION.SDK_INT >= 33) InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(ctx.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        V2Notify.channels(ctx)
        val m = ctx.getSystemService(NotificationManager::class.java)
        val quiet = m.getNotificationChannel(V2Notify.CHANNEL)
        val buzz = m.getNotificationChannel(V2Notify.CHANNEL_BUZZ)
        Assert.assertNotNull(quiet); Assert.assertNotNull(buzz)
        Assert.assertEquals(NotificationManager.IMPORTANCE_LOW, quiet.importance)
        Assert.assertEquals(NotificationManager.IMPORTANCE_HIGH, buzz.importance)
        Assert.assertTrue(buzz.shouldVibrate())
        Assert.assertFalse(quiet.shouldVibrate())
    }
}
