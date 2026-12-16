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
        require(screen in listOf("directvideo","directvoice","videocall","voicecall","chatroom","chat","today","suggest","bulletin","groups","friends","create","join","grouphome","initiate","activity","ride","ridegroup","hiking","hikinggroup","ball","ballgroup","golf","golfgroup","dinner","dinnergroup","care","caregroup","family","familyme"))
        val target=if(screen in listOf("directvideo","directvoice","videocall","voicecall","chatroom"))"chat" else if(screen=="familyme")"family" else screen.removeSuffix("group")
        var ready by mutableStateOf(false)
        var web: WebView?=null
        var native by mutableStateOf(false)
        rule.setContent {
            Box(Modifier.width(376.dp).height(640.dp).testTag("viewport")) {
                if(native && screen in listOf("directvideo","directvoice","videocall","voicecall"))com.example.wristai.ui.V2CallPage(
                    com.example.voiceai.talkcore.V2Workspace(),1,com.example.voiceai.talkcore.V2SimCall(
                        com.example.voiceai.talkcore.previewRoom(1,if(screen.startsWith("direct"))12 else 0),
                        android.os.SystemClock.elapsedRealtime(),video=screen.contains("video"),speaker=screen.contains("video")),{},{}){}
                else if(native && screen=="chatroom")com.example.wristai.ui.V2Chat(
                    com.example.voiceai.talkcore.V2Workspace(),1,com.example.voiceai.talkcore.previewRoom(1,0),"我們這一家",{false}){}
                else if(native && target=="family") com.example.wristai.ui.FamilyPage(com.example.voiceai.talkcore.V2Workspace(),1,{false},screen){}
                else if(native) com.example.wristai.ui.V2Today(screen,still=true) {} else AndroidView(factory={ context ->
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
                                    document.querySelector('[data-screen-btn="$target"]').click();
                                    if("$target"==="ride") window.__rideLeave();
                                    if("$screen"==="familyme")document.querySelector('[data-fm-switch="你"]').click();
                                    if("$target"==="golf") window.__golfLeave();
                                    if("$target"==="ball") window.__ballLeave();
                                    if("$target"==="hiking") window.__hikeLeave();
                                    if("$screen".endsWith("group")) document.querySelector('[data-ride-view="group"]').click();
                                    const phone=document.querySelector('.phone-screen');
                                    document.body.append(phone);
                                    const css=document.createElement('style');
                                    css.textContent='body > :not(.phone-screen):not(svg), .statusbar{display:none!important} .phone-screen{position:fixed;inset:0;height:100%;border-radius:0} html,body{height:100%;padding:0;overflow:hidden} .tabbar{padding-bottom:10px} .fan{bottom:90px} *{transition:none!important;animation:none!important}';
                                    document.head.append(css);
                                    document.querySelector('.app-screen.on').dataset.screen
                                """.trimIndent()) { result -> ready=result=="\"$target\"" }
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
                  return [e.className||(e.innerText||"").slice(0,8),...[r.x,r.y,r.width,r.height].map(Math.round),s.fontSize,s.lineHeight,s.fontWeight];
                }))
            """.trimIndent()) { data->File(dir,"$screen-layout.json").writeText(data) }
        }
        val offsets=when(screen) {
            "care","caregroup" -> listOf(400,800)
            "dinner" -> listOf(400,800)
            "dinnergroup" -> (400..2000 step 400).toList()
            "family","familyme" -> listOf(400,800)
            "golf" -> listOf(400,800)
            "golfgroup" -> (400..3200 step 400).toList()
            "ball" -> listOf(400,800)
            "ballgroup" -> listOf(400,800,1200,1600)
            "hiking" -> listOf(350,700)
            "hikinggroup","ride","ridegroup" -> (400..1600 step 400).toList()
            "activity" -> (400..3200 step 400).toList()
            "initiate" -> listOf(350,700,1000,1200)
            "grouphome" -> listOf(400,800,1200,1450)
            "join" -> listOf(120)
            "create" -> listOf(380)
            "chat" -> listOf(380,760)
            "friends" -> listOf(380,760,1140)
            "groups" -> listOf(380,760)
            "bulletin" -> listOf(380,770,1150)
            "suggest" -> listOf(358,730,1080,1410,1740,2020)
            else -> emptyList()
        }
        if(screen in listOf("directvideo","directvoice","videocall","voicecall","chatroom")){
            rule.runOnUiThread{web!!.evaluateJavascript("document.getElementById('appBody').scrollTop=99999",null)}
            Thread.sleep(350)
        }
        shot("reference")
        for(offset in offsets) {
            rule.runOnUiThread { web!!.evaluateJavascript("document.getElementById('appBody').scrollTop=$offset",null) }
            Thread.sleep(250)
            shot("reference-$offset")
        }
        if(screen=="today") {
            rule.runOnUiThread { web!!.evaluateJavascript("document.getElementById('centerD').click()",null) }
            Thread.sleep(500)
            shot("reference-fan")
            rule.runOnUiThread { web!!.evaluateJavascript("document.getElementById('centerD').click()",null) }
        }
        rule.runOnUiThread {
            web!!.evaluateJavascript("document.getElementById('appBody').scrollTop=99999",null)
        }
        Thread.sleep(350)
        shot("reference-end")
        if(InstrumentationRegistry.getArguments().getString("referenceOnly")=="true") {
            rule.runOnUiThread { web!!.destroy() }
            return
        }
        rule.runOnUiThread {native=true}
        rule.waitForIdle()
        if(screen in listOf("directvideo","directvoice","videocall","voicecall")){
            rule.waitUntil(4500){
                rule.onAllNodes(hasTestTag("translated") and hasText("你有空嗎？")).fetchSemanticsNodes().isNotEmpty()
            }
        }else Thread.sleep(750)
        shot("native")
        if(screen in listOf("directvideo","directvoice","videocall","voicecall","chatroom")){rule.runOnUiThread{web!!.destroy()};return}
        var previous=0
        val density=ctx.resources.displayMetrics.density
        for(offset in offsets) {
            rule.onNodeWithTag(screen+"Body").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) {
                it(0f,(offset-previous)*density)
            }
            rule.waitForIdle()
            shot("native-$offset")
            previous=offset
        }
        if(screen=="today") {
            rule.onNodeWithTag("nav2").performClick()
            rule.waitForIdle()
            shot("native-fan")
            rule.onNodeWithTag("nav2").performClick()
        }
        rule.onNodeWithTag(screen+"Body").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) {it(0f,50000f)}
        rule.waitForIdle()
        shot("native-end")
        rule.runOnUiThread { web!!.destroy() }
    }
}
