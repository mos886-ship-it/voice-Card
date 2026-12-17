package com.example.wristai

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.shared.I18n
import com.example.wristai.ui.*
import org.junit.*

class V2SettingsSimulationTest {
    @get:Rule val compose = createComposeRule()
    private fun open(small: Boolean = false, pillar: (Tab) -> Unit = {}, back: () -> Unit = {}) {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, if (small) 1.4f else 1f)) {
                Box(if (small) Modifier.width(320.dp) else Modifier) { SettingsScreen(false, {}, back, pillar) }
            }
        }
    }
    private fun tap(text: String) = compose.onNodeWithTag(text).performScrollTo().performClick()
    @Test fun themeAndLanguagesReplaceLegacyLayoutControls() {
        open()
        compose.onNodeWithTag("v2-settings").assertExists()
        tap("外觀主題")
        compose.onNodeWithText(I18n.tr("內建主題")).assertExists()
        compose.onNodeWithText(I18n.tr("圓形選單位置")).assertDoesNotExist()
        compose.onNodeWithTag("v2-settings-back").performClick()
        tap("介面語言")
        compose.onNodeWithText(I18n.tr("報告語言")).assertExists()
        compose.onNodeWithText(I18n.tr("排布")).assertDoesNotExist()
        compose.onNodeWithText(I18n.tr("圓形選單位置")).assertDoesNotExist()
    }
    @Test fun allSettingsRemainReachableAndBackReturnsToMy() {
        var returned = false
        var selected: Tab? = null
        open(small = true, pillar = { selected = it }, back = { returned = true })
        tap("錄音報告")
        compose.runOnIdle { Assert.assertEquals(Tab.RECORDS, selected) }
        tap("飲食記錄")
        compose.runOnIdle { Assert.assertEquals(Tab.FOOD, selected) }
        tap("即時翻譯")
        compose.runOnIdle { Assert.assertEquals(Tab.TRANSLATE, selected) }
        for (name in listOf("隱私與安全", "Google 雲端硬碟備份", "AI 引擎")) {
            tap(name)
            compose.onNodeWithTag("v2-settings-back").performClick()
        }
        compose.onNodeWithTag("v2-settings-back").performClick()
        compose.runOnIdle { Assert.assertTrue(returned) }
    }
    @Test fun settingsUsePaperAndDarkThemeWithoutLosingNavigation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val previous = V2Look.key
        try {
            open()
            for (key in listOf("paper", "taiwan")) {
                compose.runOnIdle { V2Look.choose(context, key) }
                compose.waitForIdle()
                val picture = compose.onNodeWithTag("v2-settings").captureToImage().asAndroidBitmap()
                java.io.File(context.getExternalFilesDir(null), "settings-$key.png").outputStream().use {
                    picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
                tap("介面語言")
                compose.onNodeWithText(I18n.tr("報告語言")).assertExists()
                compose.onNodeWithTag("v2-settings-back").performClick()
            }
        } finally { compose.runOnIdle { V2Look.choose(context, previous) } }
    }
}
