package com.example.wristai

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*

/** 翻譯設定（補齊 8 頁）：語言存給翻譯頁、語速與字幕是真設定、客語與通話翻譯待補、清除記錄要確認（測試只按取消）、兩個出口。 */
class V2TranslateSettingsTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val opened = mutableListOf<String>()
    private lateinit var base: String
    private var rate = 1f
    private var size = 1

    @Before fun setUp() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation"))
        base = V2DailyFixtures.prepare(ctx, "translatesettings")
        rate = Settings.speakRate(ctx); size = Settings.captionSize(ctx)
        rule.setContent { com.example.wristai.ui.V2Today("translatesettings", still = true, detail = { com.example.wristai.ui.TranslateSettingsPage({}) { opened += it } }) {} }
    }
    @After fun tearDown() {
        Settings.setSpeakRate(ctx, rate); Settings.setCaptionSize(ctx, size)
        ctx.getSharedPreferences("v2-translate", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        V2DailyFixtures.clear(ctx, base)
    }
    private fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo()

    @Test fun customCorrectionIsSavedAndApplied() {
        val wrong = "f94bWord"
        val right = "Dylan"
        try {
            node("ts:addWord").performClick()
            node("ts:wrong").performTextInput(wrong)
            node("ts:right").performTextInput(right)
            node("ts:commit").performClick()
            rule.runOnIdle {
                val fix = TranslateFixes.all(ctx).single { it.wrong == wrong }
                Assert.assertEquals(right, TranslateFixes.apply(ctx, wrong, fix.lang))
            }
        } finally {
            TranslateFixes.all(ctx).filter { it.wrong == wrong }.forEach { TranslateFixes.remove(ctx, it) }
        }
    }

    @Test fun settingsAreRealOrPending() {
        node("ts:them:英語").performClick()
        node("ts:themValue").assertTextEquals("英文")
        rule.runOnIdle { Assert.assertEquals("en-US", ctx.getSharedPreferences("v2-translate", 0).getString("them", null)) }
        node("ts:me:客語").performClick()
        node("ts:note").assertTextContains("大D的主機", substring = true)
        node("ts:rate:快一點").performClick()
        rule.runOnIdle { Assert.assertEquals(1.25f, Settings.speakRate(ctx)) }
        node("ts:size:特大").performClick()
        rule.runOnIdle { Assert.assertEquals(3, Settings.captionSize(ctx)) }
        node("ts:callBoth").performClick()
        node("ts:callSplit").performClick()
        node("ts:callAuto").performClick()
        rule.runOnIdle {
            val settings = ctx.getSharedPreferences("v2-translate", 0)
            Assert.assertTrue(settings.getBoolean("callBoth", false))
            Assert.assertTrue(settings.getBoolean("callSplit", false))
        }
        rule.runOnIdle { Assert.assertFalse(ctx.getSharedPreferences("v2-translate", 0).getBoolean("callAuto", true)) }
        node("ts:packs").performClick()
        node("ts:start").performClick()
        Assert.assertEquals(listOf("languages", "translate"), opened)
    }
}
