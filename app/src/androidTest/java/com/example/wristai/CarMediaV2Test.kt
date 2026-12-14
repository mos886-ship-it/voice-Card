package com.example.wristai

import android.content.ComponentName
import android.os.Handler
import android.os.Looper
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.session.MediaControllerCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.shared.I18n
import com.example.voiceai.shared.tr
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** 真的 Android Auto（媒體清單）：「大D」分頁有原稿七件事，GPS 共享、對話是子清單，點了會改狀態。 */
@RunWith(AndroidJUnit4::class)
class CarMediaV2Test {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val main = Handler(Looper.getMainLooper())
    private lateinit var browser: MediaBrowserCompat
    private var lang: String? = null
    private val i18n get() = context.getSharedPreferences("i18n", 0)

    @Before fun connect() {
        lang = i18n.getString("lang", null); I18n.setOverride(context, "zh")
        val ok = CountDownLatch(1)
        main.post {
            browser = MediaBrowserCompat(context, ComponentName(context, CarMediaService::class.java),
                object : MediaBrowserCompat.ConnectionCallback() { override fun onConnected() { ok.countDown() } }, null)
            browser.connect()
        }
        assertTrue("連不上 CarMediaService", ok.await(10, TimeUnit.SECONDS))
    }

    @After fun close() { main.post { browser.disconnect() }
        i18n.edit().apply { if (lang == null) remove("lang") else putString("lang", lang) }.commit(); I18n.init(context)
    }

    private fun children(id: String): List<MediaBrowserCompat.MediaItem> {
        var out = emptyList<MediaBrowserCompat.MediaItem>()
        val done = CountDownLatch(1)
        main.post {
            browser.subscribe(id, object : MediaBrowserCompat.SubscriptionCallback() {
                override fun onChildrenLoaded(parentId: String, children: MutableList<MediaBrowserCompat.MediaItem>) {
                    out = children.toList(); browser.unsubscribe(id); done.countDown()
                }
            })
        }
        assertTrue(done.await(10, TimeUnit.SECONDS))
        return out
    }

    @Test fun dylanTabHasTheSevenThingsAndSubLists() {
        val root = children(browser.root)
        assertEquals("大D".tr, root.first().description.title)
        val home = children("v2")
        assertEquals(listOf("說話記錄", "唸建議給我聽", "確認出席", "平安回報", "翻譯通話", "📍 GPS 共享", "💬 對話訊息").map { it.tr },
            home.map { it.description.title.toString() })
        assertEquals(listOf(true, true, true, true, true, false, false), home.map { it.isPlayable })
        val gps = children("v2:gps")
        assertTrue(gps.any { it.description.title == "■ 停止共享".tr })
        assertEquals(3, gps.count { it.mediaId == "v2:act:who" })                              // 你、媽媽、阿哲
        val chat = children("v2:chat")
        assertEquals(6, chat.size)                                                                // 最近 3 則＋快速回覆 3 個
        // 點「停止共享」→ 清單換成「開始共享」
        val controller = MediaControllerCompat(context, browser.sessionToken)
        controller.transportControls.playFromMediaId("v2:act:share", null)
        var title: CharSequence? = null
        repeat(20) { title = children("v2:gps").first { it.mediaId == "v2:act:share" }.description.title; if (title == "▶ 開始共享".tr) return@repeat; Thread.sleep(200) }
        assertEquals("▶ 開始共享".tr, title)
        controller.transportControls.playFromMediaId("v2:act:share", null)                      // 改回來
        controller.transportControls.stop()
    }
}
