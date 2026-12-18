package com.example.wristai

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*

/** 翻譯（補齊 8 頁）：⇄ 對調、常用組合、客語與翻成台語待補、自動朗讀是真的設定、設定與語言包開翻譯設定。 */
class V2TranslateTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val opened = mutableListOf<String>()
    private lateinit var base: String
    private var speak = false

    @Before fun setUp() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation"))
        base = V2DailyFixtures.prepare(ctx, "translate")
        speak = Settings.autoSpeak(ctx)
        ctx.getSharedPreferences("v2-translate", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        rule.setContent { com.example.wristai.ui.V2Today("translate", still = true, detail = { com.example.wristai.ui.TranslatePage({}) { opened += it } }) {} }
    }
    @After fun tearDown() { Settings.setAutoSpeak(ctx, speak); ctx.getSharedPreferences("v2-translate", android.content.Context.MODE_PRIVATE).edit().clear().commit(); V2DailyFixtures.clear(ctx, base) }
    private fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo()

    @Test fun hakkaReadinessRequiresItsOwnModel() {
        val reply = org.json.JSONObject().put("ready", true).put("langs", org.json.JSONArray().put("nan"))
        Assert.assertEquals(HostTaigi.Status.NOT_READY, HostTaigi.readiness(reply, "hak"))
        Assert.assertEquals(HostTaigi.Status.READY, HostTaigi.readiness(reply, "nan-TW"))
        reply.put("ready", false).getJSONArray("langs").put("hak")
        Assert.assertEquals(HostTaigi.Status.READY, HostTaigi.readiness(reply, "hak"))
        Assert.assertEquals(HostTaigi.Status.NOT_READY, HostTaigi.readiness(reply, "nan-TW"))
    }

    @Test fun pairsSwapPendingAndSettings() {
        node("tr:me").assert(hasAnyDescendant(hasText("國語")))
        node("tr:them").assert(hasAnyDescendant(hasText("台語")))
        node("tr:micMe").performClick()
        node("tr:disclosure").assertTextContains("大D的主機", substring = true)
        node("tr:cancelHost").performClick()
        node("tr:pair:客語").performClick()
        node("tr:them").assert(hasAnyDescendant(hasText("客語")))
        node("tr:input").performTextInput("Hello")
        node("tr:go").performClick()
        node("tr:cancelText").performClick()
        node("tr:pair:英語").performClick()
        node("tr:them").assert(hasAnyDescendant(hasText("台語")).not())
        node("tr:swap").performClick()
        node("tr:me").assert(hasAnyDescendant(hasText("國語")).not())
        node("tr:speak").performClick()
        rule.runOnIdle { Assert.assertEquals(!speak, Settings.autoSpeak(ctx)) }
        node("tr:call").performClick()
        rule.runOnIdle { Assert.assertFalse(ctx.getSharedPreferences("v2-translate", 0).getBoolean("callAuto", true)) }
        node("tr:packs").performClick()
        Assert.assertEquals("translatesettings", opened.last())
    }
}
