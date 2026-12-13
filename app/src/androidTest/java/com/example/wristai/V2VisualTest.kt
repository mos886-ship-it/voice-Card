package com.example.wristai

import android.graphics.Bitmap
import android.webkit.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import org.junit.*
import androidx.compose.ui.graphics.asAndroidBitmap

/** Render the unmodified supplied preview locally, exposing just its phone content.
 * No network, remote navigation, filesystem access or native JS interface. */
class V2VisualTest {
    @get:Rule val rule = createComposeRule()
    private val inst get()=InstrumentationRegistry.getInstrumentation()
    private val ctx get()=inst.targetContext
    private val dir get()=ctx.filesDir
    @Test fun compare() {
        val source=File(dir,"f94b-index.html")
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") &&
            android.os.Build.MODEL.contains("sdk") && source.isFile && InstrumentationRegistry.getArguments().containsKey("screen"))
        val hash=MessageDigest.getInstance("SHA-256").digest(source.readBytes()).joinToString("") {"%02x".format(it)}
        Assert.assertEquals("38f60e744891cfcbacf3e18a03fb2752158585c9397512d4955fddc8e43b1ec4",hash)
        val screen=InstrumentationRegistry.getArguments().getString("screen")!!
        require(screen=="today")
        var ready by mutableStateOf(false)
        var web: WebView?=null
        var native by mutableStateOf(false)
        rule.setContent {
            Box(Modifier.width(376.dp).height(640.dp).testTag("viewport")) {
                if(native) com.example.wristai.ui.V2Today {} else AndroidView(factory={ context ->
                    WebView(context).apply {
                        web=this
                        settings.allowFileAccess=false
                        settings.allowContentAccess=false
                        settings.blockNetworkLoads=false // Every request is intercepted by the allowlist below.
                        settings.javaScriptEnabled=true
                        webViewClient=object:WebViewClient() {
                            override fun shouldOverrideUrlLoading(view:WebView, request:WebResourceRequest)=true
                            override fun shouldInterceptRequest(view:WebView,r:WebResourceRequest):WebResourceResponse {
                                if(r.url.toString()=="https://preview.invalid/")
                                    return WebResourceResponse("text/html","utf-8",source.inputStream())
                                if(r.url.toString()=="https://preview.invalid/assets/logo-c1.png")
                                    return WebResourceResponse("image/png",null,File(dir,"f94b-logo-c1.png").inputStream())
                                return WebResourceResponse("text/plain","utf-8",null)
                            }
                            override fun onPageFinished(view:WebView,url:String) {
                                view.evaluateJavascript("""
                                    document.querySelector('[data-screen-btn="$screen"]').click();
                                    const phone=document.querySelector('.phone-screen');
                                    document.body.append(phone);
                                    const css=document.createElement('style');
                                    css.textContent='body > :not(.phone-screen):not(svg), .statusbar{display:none!important} .phone-screen{position:fixed;inset:0;height:100%;border-radius:0} html,body{height:100%;padding:0;overflow:hidden} .tabbar{padding-bottom:10px} .fan{bottom:90px} *{transition:none!important;animation:none!important}';
                                    document.head.append(css);
                                    document.querySelector('.app-screen.on').dataset.screen
                                """.trimIndent()) { result -> ready=result=="\"$screen\"" }
                            }
                        }
                        loadUrl("https://preview.invalid/")
                    }
                },modifier=Modifier.fillMaxSize())
            }
        }
        rule.waitUntil(15000) {ready}
        Thread.sleep(1200)
        fun shot(mode:String) {
            val b=rule.onNodeWithTag("viewport").captureToImage().asAndroidBitmap()
            File(dir,"$screen-$mode.png").outputStream().use {b.compress(Bitmap.CompressFormat.PNG,100,it)}
        }
        rule.runOnUiThread {
            web!!.evaluateJavascript("""
                JSON.stringify([...document.querySelectorAll('.app-topbar *, .app-screen.on *, .tabbar *')].filter(e=>e.offsetWidth).map(e=>{
                  const r=e.getBoundingClientRect(),s=getComputedStyle(e);
                  return [e.className||e.innerText.slice(0,8),...[r.x,r.y,r.width,r.height].map(Math.round),s.fontSize,s.lineHeight,s.fontWeight];
                }))
            """.trimIndent()) { data->File(dir,"$screen-layout.json").writeText(data) }
        }
        shot("reference")
        rule.runOnUiThread { web!!.evaluateJavascript("document.getElementById('centerD').click()",null) }
        Thread.sleep(500)
        shot("reference-fan")
        rule.runOnUiThread { web!!.evaluateJavascript("document.getElementById('centerD').click()",null) }
        rule.runOnUiThread {
            web!!.evaluateJavascript("document.getElementById('appBody').scrollTop=99999",null)
        }
        Thread.sleep(350)
        shot("reference-end")
        rule.runOnUiThread {native=true}
        rule.waitForIdle()
        shot("native")
        rule.onNodeWithTag("nav2").performClick()
        rule.waitForIdle()
        shot("native-fan")
        rule.onNodeWithTag("nav2").performClick()
        rule.onNodeWithTag("todayBody").performTouchInput { swipeUp() }
        rule.waitForIdle()
        shot("native-end")
        rule.runOnUiThread { web!!.destroy() }
    }
}
