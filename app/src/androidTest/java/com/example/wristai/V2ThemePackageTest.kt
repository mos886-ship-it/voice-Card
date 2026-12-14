package com.example.wristai

import androidx.test.platform.app.InstrumentationRegistry
import com.example.wristai.ui.V2Look
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.*

/** 主題套件：匯入（圖示、背景、色調）、擋壞套件、匯出再匯入；最後還原藍鵲紙本並清掉匯入的檔。 */
class V2ThemePackageTest {
    private val ctx get()=InstrumentationRegistry.getInstrumentation().targetContext
    private fun zip(vararg files:Pair<String,ByteArray>):ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> files.forEach { (n,b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()
    private val svg="""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 10 10"><rect width="10" height="10" fill="#C2185B"/></svg>""".encodeToByteArray()
    private val png:ByteArray get() = ByteArrayOutputStream().also {
        android.graphics.Bitmap.createBitmap(4,4,android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
    }.toByteArray()

    @Before @After fun reset() {
        ctx.getSharedPreferences("v2-look",0).edit().clear().commit()
        File(ctx.filesDir,"v2-themes").deleteRecursively()
        V2Look.load(ctx)
    }

    @Test fun importPackageWithIconsBackgroundAndTone() {
        val spec="""{"id":"sakura","name":"櫻花","base":"ink","iconTone":"warm","background":"bg.png",
            "icons":{"contacts":"icons/contacts.svg","food":"icons/food.png"},"colors":{"sel":"#C2185B"}}"""
        V2Look.importAny(ctx,zip("theme.json" to spec.encodeToByteArray(),"bg.png" to png,
            "icons/contacts.svg" to svg,"icons/food.png" to png,"icons/unused.svg" to svg))
        Assert.assertEquals("sakura",V2Look.key)
        val t=V2Look.t
        Assert.assertEquals("warm",t.iconTone)
        Assert.assertEquals(setOf("contacts","food"),t.iconFiles.keys)
        Assert.assertNotNull(t.backgroundFile)
        Assert.assertFalse(File(V2Look.dir("sakura"),"icons/unused.svg").exists())            // 用不到的不留
        V2Look.key="paper"; V2Look.load(ctx)                                                      // 重開還在
        Assert.assertEquals(setOf("contacts","food"),V2Look.t.iconFiles.keys)
        V2Look.remove(ctx,"sakura")
        Assert.assertFalse(V2Look.dir("sakura")!!.exists())                                      // 移除連檔一起刪
        Assert.assertEquals("paper",V2Look.key)
    }

    @Test fun rejectsBadPackages() {
        val ok="""{"id":"evil","name":"E","icons":{"contacts":"icons/contacts.svg"}}""".encodeToByteArray()
        fun bad(bytes:ByteArray) { try { V2Look.importAny(ctx,bytes); Assert.fail() } catch(_:IllegalArgumentException) {} }
        bad(zip("theme.json" to ok,"icons/contacts.svg" to svg,"../escape.svg" to svg))           // 跳出資料夾
        bad(zip("theme.json" to ok))                                                              // 少圖示
        bad(zip("icons/contacts.svg" to svg))                                                     // 沒有 theme.json
        bad(zip("theme.json" to ok,"icons/contacts.svg" to ByteArray(3*1024*1024)))               // 解壓後太大
        Assert.assertTrue(V2Look.custom.isEmpty())
        Assert.assertFalse(File(ctx.filesDir,"../escape.svg").exists())
        Assert.assertEquals("paper",V2Look.key)
    }

    @Test fun exportThenImportRoundTrip() {
        V2Look.choose(ctx,"ukiyoe")
        val out=ByteArrayOutputStream(); V2Look.exportPackage(ctx,out)
        val spec=V2Look.importAny(ctx,out.toByteArray())
        Assert.assertEquals("my-theme",spec.id)
        Assert.assertEquals("ukiyoe",spec.base)
        Assert.assertEquals(21,V2Look.t.iconFiles.size)                                            // 全部圖示都在範本裡
        Assert.assertEquals("warm",V2Look.t.iconTone)
        Assert.assertEquals(com.example.wristai.ui.V2Theme.UKIYOE.tokens.sel,V2Look.t.sel)
        Assert.assertEquals(com.example.wristai.ui.V2Theme.UKIYOE.tokens.scene,V2Look.t.scene)        // 插畫顏色也匯出
    }

    /** 套件自訂插畫顏色：scene 一寫，插畫的紅變成主題的色調；不寫就跟底稿。 */
    @Test fun importedSceneRetintsIllustrations() {
        val red=androidx.compose.ui.graphics.Color(0xFFD32F2F)
        V2Look.importAny(ctx,"""{"format":1,"id":"teal","name":"青","base":"paper",
            "scene":{"darkL":0.2,"lightL":0.8,"satKeep":0,"tintHue":180,"tintSat":0.6,"tintMix":1}}""".encodeToByteArray())
        val c=V2Look.tint(red)
        val hsl=FloatArray(3); androidx.core.graphics.ColorUtils.colorToHSL(c.toArgbCompat(),hsl)
        Assert.assertEquals(180f,hsl[0],2f)                                                        // 紅變青
        Assert.assertNotEquals(red,c)
        V2Look.importAny(ctx,"""{"format":1,"id":"plain","name":"原","base":"paper"}""".encodeToByteArray())
        Assert.assertEquals(red,V2Look.tint(red))                                                  // 藍鵲紙本底稿：原色
    }
    private fun androidx.compose.ui.graphics.Color.toArgbCompat()=android.graphics.Color.argb((alpha*255).toInt(),(red*255).toInt(),(green*255).toInt(),(blue*255).toInt())

    /** 產生範本（只在帶 -e exportTemplate <主題> 時跑）：files/theme-template.zip。 */
    @Test fun exportTemplate() {
        val base=InstrumentationRegistry.getArguments().getString("exportTemplate")
        Assume.assumeTrue(base!=null)
        V2Look.choose(ctx,base!!)
        File(ctx.filesDir,"theme-template.zip").outputStream().use { V2Look.exportPackage(ctx,it) }
        V2Look.importAny(ctx,File(ctx.filesDir,"theme-template.zip").readBytes())                 // 範本本身要能匯入
        Assert.assertEquals(21,V2Look.t.iconFiles.size)
    }
}
