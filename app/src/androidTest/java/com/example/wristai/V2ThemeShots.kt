package com.example.wristai

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.example.wristai.ui.*
import java.io.File
import org.junit.*

/** 主題樣張：每個內建主題拍今天、群組首頁、外觀主題頁（存在 App 的 files/theme-*.png）。只在帶 -e themeShots 1 時跑。 */
class V2ThemeShots {
    @get:Rule val rule = createComposeRule()
    @Test fun shots() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().containsKey("themeShots"))
        val dir=InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        var screen by mutableStateOf("today")
        try {
            rule.setContent {
                Box(Modifier.width(376.dp).height(720.dp).testTag("viewport")) {
                    when(screen) {
                        "theme" -> MaterialTheme(colorScheme=V2Look.scheme()) {
                            Column(Modifier.fillMaxSize().background(V2Look.t.shellBg).themeArt().verticalScroll(rememberScrollState()).padding(16.dp),
                                verticalArrangement=Arrangement.spacedBy(12.dp)) { V2ThemePage() }
                        }
                        else -> V2Today(screen,still=true) {}
                    }
                }
            }
            V2Look.load(InstrumentationRegistry.getInstrumentation().targetContext)                     // 讀進已匯入的主題
            InstrumentationRegistry.getArguments().getString("importFile")?.let {                     // 先匯入 files/<檔名>（主題檔或套件）
                val c=InstrumentationRegistry.getInstrumentation().targetContext
                V2Look.importAny(c,File(c.filesDir,it).readBytes())
            }
            val keys=InstrumentationRegistry.getArguments().getString("themes")?.split(",") ?: V2Theme.entries.map {it.key}
            for(k in keys) for(s in (InstrumentationRegistry.getArguments().getString("screens") ?: "today,grouphome,theme").split(",")) {
                V2Look.key=k; screen=s
                rule.waitForIdle(); Thread.sleep(500)
                val b=rule.onNodeWithTag("viewport").captureToImage().asAndroidBitmap()
                File(dir,"theme-$k-$s.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
            }
        } finally { V2Look.key="paper" }
    }
}
