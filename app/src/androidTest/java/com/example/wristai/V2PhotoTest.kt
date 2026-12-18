package com.example.wristai

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*

/** 拍（補齊 8 頁）：沒照片不能存；待補項目點了說明待補；公開熱量預設關。 */
class V2PhotoTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var base: String

    @Before fun setUp() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation"))
        base = V2DailyFixtures.prepare(ctx, "photo")
        rule.setContent { com.example.wristai.ui.V2Today("photo", still = true, detail = { com.example.wristai.ui.PhotoPage({}) {} }) {} }
    }
    @After fun tearDown() { V2DailyFixtures.clear(ctx, base) }
    private fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo()

    @Test fun pendingAndSaveNeedsPhoto() {
        val before = MeetingStore.meetings.value.size
        node("ph:save").performClick()
        node("ph:note").assertTextContains("先拍照", substring = true)
        Assert.assertEquals(before, MeetingStore.meetings.value.size)
        node("ph:lens").performClick()
        node("ph:note").assertTextContains("待補", substring = true)
        node("ph:portion:大份").performClick()
        node("ph:note").assertTextContains("130%", substring = true)
        node("ph:meal:早餐").performClick()
        node("ph:note").assertTextContains("早餐", substring = true)
        node("ph:public").performClick()
        node("ph:note").assertTextContains("勾選才公開", substring = true)
        node("ph:checkin").performClick()
        node("ph:note").assertTextContains("先拍照", substring = true)
        node("ph:resultNote").assertTextContains("存進飲食並打卡", substring = true)
    }
}
