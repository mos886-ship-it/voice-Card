package com.example.wristai

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.example.wristai.ui.V2Look
import com.example.wristai.ui.V2Today
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.*

/** 主題套件換集合點地圖：匯入洋紅色 meet_map.svg，活動頁「集合點與 GPS 共享」的地圖要變成它；沒套件時沒有洋紅色。樣張 files/meetmap-<主題>.png。 */
class V2ThemeMeetMapTest {
    @get:Rule val rule=createComposeRule()
    private val ctx get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val magenta=0xFFFF00FF.toInt()

    @Before @After fun reset() {
        ctx.getSharedPreferences("v2-look",0).edit().clear().commit()
        File(ctx.filesDir,"v2-themes").deleteRecursively()
        V2Look.load(ctx)
    }

    private fun zip(vararg files:Pair<String,ByteArray>):ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> files.forEach { (n,b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    /** 捲到地圖，數洋紅色像素，存樣張。 */
    private fun magentaOnMap(name:String):Int {
        rule.onNode(hasText("開始 GPS 共享",substring=true),useUnmergedTree=true).performScrollTo()                  // 地圖下面的按鈕，捲到它地圖才整個出來
        rule.waitForIdle(); Thread.sleep(300)
        val b=rule.onNodeWithTag("viewport").captureToImage().asAndroidBitmap()
        File(ctx.filesDir,"meetmap-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
        val px=IntArray(b.width*b.height); b.getPixels(px,0,b.width,0,0,b.width,b.height)
        return px.count { it==magenta }
    }

    @Test fun packageReplacesMeetMap() {
        rule.setContent { Box(Modifier.width(376.dp).height(720.dp).testTag("viewport")) { V2Today("activity",still=true) {} } }
        Assert.assertEquals("內建地圖不該有洋紅色",0,magentaOnMap("paper"))
        val map="""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" fill="#FF00FF"/></svg>"""
        val spec="""{"format":1,"id":"maptest","name":"地圖測試","base":"paper","icons":{"meet_map":"icons/meet_map.svg"}}"""
        V2Look.importAny(ctx,zip("theme.json" to spec.encodeToByteArray(),"icons/meet_map.svg" to map.encodeToByteArray()))
        Assert.assertEquals("maptest",V2Look.key)
        val n=magentaOnMap("maptest")
        Assert.assertTrue("套件的地圖要畫出來（洋紅色 $n 點）",n>20000)
    }
}
