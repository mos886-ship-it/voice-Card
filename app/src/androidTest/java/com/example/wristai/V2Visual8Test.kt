package com.example.wristai

import android.graphics.Bitmap
import android.webkit.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import org.junit.*

/**
 * 補齊 8 頁的原稿對照（藍鵲大D-補齊8頁-Claude交接包 index.html）：同一個 376×640 視窗，先拍原稿那一頁，再拍原生頁。
 * 原稿只在本機 WebView 顯示：不連網、不讀檔、沒有 JS 介面。原生頁用跟原稿範例一樣的測試資料（只在模擬版）。
 */
class V2Visual8Test {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val dir get() = ctx.filesDir

    /** 原稿怎麼開到那一頁（原稿的 show() 在閉包裡，照使用者會按的入口按）。 */
    private val openJs = mapOf(
        "recdetail" to "document.querySelector('[data-rec-open=\"meeting\"]').click();",
        "say" to "document.querySelector('#centerD').click();document.querySelector('[data-fan-action=\"say\"]').click();",
        "translatesettings" to "document.querySelector('#centerD').click();document.querySelector('[data-fan-action=\"translate\"]').click();[...document.querySelectorAll('.app-screen.on button')].find(b=>b.textContent.includes('翻譯設定')).click();",
        "translate" to "document.querySelector('#centerD').click();document.querySelector('[data-fan-action=\"translate\"]').click();",
        "photo" to "document.querySelector('#centerD').click();document.querySelector('[data-fan-action=\"photo\"]').click();",
        "foodanalysis" to "document.querySelector('[data-goto=\"foodanalysis\"]').click();",
        "foodlog" to "document.querySelector('[data-goto=\"foodlog\"]').click();",
        "record" to "document.querySelector('#centerD').click();document.querySelector('[data-fan-action=\"record\"]').click();",
    )
    private val offsets = mapOf("recdetail" to listOf(400, 800, 1200), "record" to listOf(400), "foodlog" to listOf(450, 900), "foodanalysis" to listOf(450, 900), "photo" to listOf(450, 800), "translate" to listOf(400, 750), "translatesettings" to listOf(500, 1000, 1400), "say" to listOf(450, 800))

    @Test fun compare() {
        val source = File(dir, "pack8-index.html")
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk") &&
            source.isFile && InstrumentationRegistry.getArguments().containsKey("screen"))
        val hash = MessageDigest.getInstance("SHA-256").digest(source.readBytes()).joinToString("") { "%02x".format(it) }
        Assert.assertEquals("0daa312311ad9dd627f5386a45bfd9c0753a5d8891af2922abdda65015c5b4e4", hash)
        val screen = InstrumentationRegistry.getArguments().getString("screen")!!
        require(screen in openJs)
        val fixture = V2DailyFixtures.prepare(ctx, screen)
        var ready by mutableStateOf(false)
        var web: WebView? = null
        var native by mutableStateOf(false)
        rule.runOnUiThread {
            val window = rule.activity.window
            androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                .hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        }
        rule.setContent {
            Box(Modifier.width(376.dp).height(640.dp).testTag("viewport")) {
                if (native) com.example.wristai.ui.V2Today(screen, still = true, detail = { V2DailyFixtures.Page(screen, fixture) }) {}
                else AndroidView(factory = { context ->
                    WebView(context).apply {
                        web = this
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.javaScriptEnabled = true
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                            override fun shouldInterceptRequest(view: WebView, r: WebResourceRequest): WebResourceResponse =
                                if (r.url.toString() == "https://preview.invalid/") WebResourceResponse("text/html", "utf-8", source.inputStream())
                                else WebResourceResponse("text/plain", "utf-8", null)
                            override fun onPageFinished(view: WebView, url: String) {
                                view.evaluateJavascript("""
                                    ${openJs.getValue(screen)}
                                    const phone=document.querySelector('.phone-screen');
                                    document.body.append(phone);
                                    const css=document.createElement('style');
                                    css.textContent='body > :not(.phone-screen):not(svg), .statusbar{display:none!important} .phone-screen{position:fixed;inset:0;height:100%;border-radius:0} html,body{height:100%;padding:0;overflow:hidden} .tabbar{padding-bottom:10px} .fan{bottom:90px} *{transition:none!important;animation:none!important}';
                                    document.head.append(css);
                                    document.querySelector('.app-screen.on').dataset.screen
                                """.trimIndent()) { result -> ready = result == "\"$screen\"" }
                            }
                        }
                        loadUrl("https://preview.invalid/")
                    }
                }, modifier = Modifier.fillMaxSize())
            }
        }
        rule.waitUntil(15000) { ready }
        Thread.sleep(1200)
        fun shot(mode: String) {
            fun capture() = rule.onNodeWithTag("viewport").captureToImage().asAndroidBitmap()
            val b = try {
                capture()
            } catch (timeout: androidx.compose.ui.test.ComposeTimeoutException) {
                rule.waitForIdle()
                val bounds = rule.onNodeWithTag("viewport").fetchSemanticsNode().boundsInWindow
                val location = IntArray(2)
                rule.runOnUiThread { rule.activity.window.decorView.getLocationOnScreen(location) }
                val screenShot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: throw timeout
                Bitmap.createBitmap(screenShot, location[0] + bounds.left.toInt(), location[1] + bounds.top.toInt(),
                    bounds.width.toInt(), bounds.height.toInt())
            }
            File(dir, "$screen-$mode.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val steps = offsets[screen].orEmpty()
        shot("reference")
        for (o in steps) {
            rule.runOnUiThread { web!!.evaluateJavascript("document.getElementById('appBody').scrollTop=$o", null) }
            Thread.sleep(250); shot("reference-$o")
        }
        rule.runOnUiThread { web!!.evaluateJavascript("document.getElementById('appBody').scrollTop=99999", null) }
        Thread.sleep(350); shot("reference-end")
        rule.runOnUiThread { web!!.destroy(); native = true }
        rule.waitForIdle(); Thread.sleep(900)
        shot("native")
        val density = ctx.resources.displayMetrics.density
        var previous = 0
        for (o in steps) {
            rule.onNodeWithTag(screen + "Body").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, (o - previous) * density) }
            rule.waitForIdle(); shot("native-$o"); previous = o
        }
        rule.onNodeWithTag(screen + "Body").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, 50000f) }
        rule.waitForIdle(); shot("native-end")
        V2DailyFixtures.clear(ctx, fixture)
    }
}
