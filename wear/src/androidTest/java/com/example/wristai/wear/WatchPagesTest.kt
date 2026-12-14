package com.example.wristai.wear

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.shared.I18n
import java.io.File
import org.junit.After
import org.junit.Assert
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** 手錶左右滑的錄音頁、記錄頁（V2 樣子）：按鈕送對動作、清單顯示；樣張 files/wui-page-*.png。 */
class WatchPagesTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val did = mutableListOf<String>()
    private var lang: String? = null
    private val i18n get() = ctx.getSharedPreferences("i18n", android.content.Context.MODE_PRIVATE)

    @Before fun setUp() { lang = i18n.getString("lang", null); I18n.init(ctx); I18n.setOverride(ctx, "zh") }
    @After fun tearDown() { i18n.edit().apply { if (lang == null) remove("lang") else putString("lang", lang) }.commit(); I18n.init(ctx) }

    private fun shot(name: String) {
        compose.waitForIdle()
        val b = compose.onRoot().captureToImage().asAndroidBitmap()
        File(ctx.filesDir, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun tap(tag: String) { compose.onNodeWithTag(tag).performScrollTo().performClick(); compose.waitForIdle() }

    @Test fun recordPage() {
        val food = WatchState.FoodToday(820, 2000, 2, WatchState.todayStart())
        compose.setContent {
            WuiRecordPage(true, RecorderStatus.Idle, null, false, food, WatchState.Lang(),
                onLang = { did += "lang" }, onRecord = { did += "rec" }, onFood = { did += "food" }, onPhone = { did += "phone" })
        }
        shot("wui-page-record.png")
        compose.onNodeWithTag("rec:food").assertTextContains("820", substring = true)
        tap("rec:watch"); tap("rec:food"); tap("rec:phone"); tap("rec:lang")
        Assert.assertEquals(listOf("rec", "food", "phone", "lang"), did)
    }

    @Test fun reportsPage() {
        val now = System.currentTimeMillis()
        val items = listOf(
            WatchState.Entry("a", "週會：下季預算與分工", now - 3_600_000, 1834.0, "phone", "DONE"),
            WatchState.Entry("b", "午餐：牛肉麵", now - 7_200_000, 0.0, "food", "DONE"),
            WatchState.Entry("c", "和媽媽講電話", now - 90_000_000, 412.0, "call", "整理中", "國台語"))
        val result = WatchState.ListResult("", 5, listOf("2026-12" to 5), items)
        compose.setContent {
            WuiReportsPage(true, 1, ListQuery(), result, false, false,
                onSearch = { did += "search" }, onToggleMonths = { did += "months" }, onKind = { did += "kind:$it" }, onPickMonth = { did += "m:$it" },
                onClear = { did += "clear" }, onMore = { did += "more" }, onOpen = { did += "open:$it" }, onResend = { did += "resend" })
        }
        shot("wui-page-reports.png")
        compose.onNodeWithTag("rep:item:a").assertTextContains("週會", substring = true)
        tap("rep:search"); tap("rep:months"); tap("rep:kind:food"); tap("rep:resend"); tap("rep:item:c"); tap("rep:more")
        Assert.assertEquals(listOf("search", "months", "kind:food", "resend", "open:c", "more"), did)
    }
}
