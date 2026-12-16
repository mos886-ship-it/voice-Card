package com.example.wristai

import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.talkcore.V2Workspace
import com.example.wristai.ui.V2Shell
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.*

/**
 * V2 通話接上真的通話引擎：兩台模擬器＋本機測試用的大D主機（不碰正式主機）。
 * 用 -e step 分段跑（見 交接/HANDOFF.md「V2 真通話」）：
 * pair（-e pw -e name）→ friend（-e uid）→ accept → callee ／ caller（兩台同時跑）。
 * 沒有 -e step 就跳過（一般測試不會跑到）。
 */
class V2RealCallTest {
    @get:Rule val rule=createComposeRule()
    private val ctx get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val args get()=InstrumentationRegistry.getArguments()
    private val storage="v2-real-call"
    private val dm=-V2Workspace.pair(1,2)                                             // Kai(1) ↔ Mina(2) 的一對一

    private fun step(name:String)=Assume.assumeTrue(args.getString("step")==name)
    private fun say(m:String){ Log.i("V2REAL",m) }

    @Test fun pair() { step("pair")
        // 模擬器用 10.0.2.2；實機用 adb reverse 後的 127.0.0.1（-e host）
        val host=args.getString("host") ?: "http://10.0.2.2:8765"
        runCatching { (java.net.URL("$host/v1/health").openConnection() as java.net.HttpURLConnection).responseCode }
            .onSuccess{ say("health $it") }.onFailure{ say("health failed: $it") }
        V2RealCall.setName(ctx,args.getString("name")!!)
        com.example.wristai.ai.LocalHost.pair(ctx,host,args.getString("pw"))
        val uid=runBlocking{ TalkFriends.register(ctx,args.getString("name")!!,"zh-TW") }
        File(ctx.filesDir,"v2real-uid.txt").writeText(uid)
        say("paired")
    }

    @Test fun friend() { step("friend")
        say(runBlocking{ TalkFriends.add(ctx,args.getString("uid")!!,args.getString("name")!!,"zh-TW") })
    }

    @Test fun accept() { step("accept")
        RemoteTalk.startPresence(ctx)
        val until=System.currentTimeMillis()+60_000
        while(TalkFriends.requests.value.isEmpty() && System.currentTimeMillis()<until) Thread.sleep(500)
        val r=TalkFriends.requests.value.first()
        runBlocking{ TalkFriends.answer(ctx,r,true) }
        say("accepted ${r.name}")
    }

    private fun open(actor:Int) {
        // 通話頁在測試的畫面裡，不是 MainActivity：視訊只在 App 前景才開鏡頭，這裡當成前景
        MainActivity::class.java.getDeclaredField("_visible").apply{isAccessible=true}
            .let{ @Suppress("UNCHECKED_CAST") (it.get(null) as kotlinx.coroutines.flow.MutableStateFlow<Boolean>).value=true }
        V2RealCall.setName(ctx,if(actor==1)"Kai" else "Mina")
        RemoteTalk.startPresence(ctx)
        val prefs=ctx.getSharedPreferences(storage,0)
        prefs.edit().putString("workspace",V2Workspace(friends=setOf(V2Workspace.pair(1,2))).encode()).putInt("actor",actor).commit()
        rule.setContent { Box(Modifier.safeDrawingPadding()){ V2Shell(storage,startPage="chat/$dm"){_,_->error("legacy")} } }
    }
    /** 失敗時存畫面（files/v2real-<步驟>.png）並記下狀態，方便看卡在哪。 */
    private fun snap(name:String){
        runCatching { InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?.let{ b-> File(ctx.filesDir,"v2real-$name.png").outputStream().use{ b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) } } }
        val s=RemoteTalk.state.value
        say("state room=${s.room!=null} connected=${s.connected} members=${s.members.size} calling=${s.calling} note=${s.note} live=${V2RealCall.live.value?.room}")
    }
    private fun waitText(text:String,ms:Long=60_000)=try{
        rule.waitUntil(ms){ rule.onAllNodesWithText(text,substring=true).fetchSemanticsNodes().isNotEmpty() }
    }catch(e:Throwable){ snap(args.getString("step")!!); throw e }
    private fun waitTag(tag:String,ms:Long=60_000)=rule.waitUntil(ms){ rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun videoSay(text:String,lang:String)=
        ChatMediaSessions.peek(V2RealCall.live.value!!.group.key)!!.video.captions.sayForTest(text,lang)
    private fun waitFor(name:String,ms:Long,ok:()->Boolean){
        try{ rule.waitUntil(ms,ok) }catch(e:Throwable){ snap(args.getString("step")!!); throw e }
        say(name)
    }

    /**
     * Kai 打視訊給 Mina：撥號 → 對方接聽 → 雙方看到對方畫面 → 視訊字幕來回各一句 → 切語音（對方也跟著回語音）
     * → 語音字幕來回各一句 → 掛斷。
     */
    @Test fun caller() { step("caller")
        open(1)
        waitFor("sees Mina",90_000){ TalkStore.contacts.value.any{it.name=="Mina"} }
        rule.onNodeWithTag("視訊通話").performClick()
        waitTag("fullscreenCall",10_000)
        waitFor("answered",90_000){ RemoteTalk.state.value.members.size>1 }
        waitFor("remote video",60_000){ rule.onAllNodesWithTag("video2").fetchSemanticsNodes().isNotEmpty() }
        val video=ChatMediaSessions.peek(V2RealCall.live.value!!.group.key)!!.video
        val am=ctx.getSystemService(android.media.AudioManager::class.java)
        // 實際出聲的地方：有系統通話連線就看它的路由（它會蓋過視訊自己選的），沒有就看通話用的輸出
        fun out():Int?{
            val r=TalkTelecom.conns[RemoteTalk.state.value.room]?.callAudioState?.route
            return when(r){ null->am.communicationDevice?.type
                android.telecom.CallAudioState.ROUTE_SPEAKER->android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                else->android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
        }
        rule.onNodeWithText("關閉鏡頭").performClick()
        waitFor("camera off",5_000){ !video.cameraOn.value && video.local.value?.enabled()==false }
        rule.onNodeWithText("開啟鏡頭").performClick()
        waitFor("camera on",5_000){ video.cameraOn.value }
        waitFor("video speaker on",5_000){ out()==android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        // 有聽筒或耳機：關擴音就換過去；沒有（模擬器沒有聽筒）：維持擴音、按鈕還是「關閉擴音」
        val other=am.availableCommunicationDevices.any{it.type!=android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER}
        rule.onNodeWithText("關閉擴音").performClick()
        if(other) waitFor("video speaker off",5_000){ out()!=android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        else waitFor("video speaker kept (no earpiece)",5_000){ out()==android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER &&
            rule.onAllNodesWithText("關閉擴音").fetchSemanticsNodes().isNotEmpty() }
        videoSay("下午三點見。","zh-TW")
        waitText("See you at three",40_000); say("video caption back")
        shotCall("v2real-video-kai.png")
        rule.onNodeWithText("切換語音").performClick()
        waitFor("voice again",20_000){ V2RealCall.live.value?.video==false && rule.onAllNodesWithTag("video2").fetchSemanticsNodes().isEmpty() }
        waitFor("peer voice",40_000){ RemoteTalk.state.value.members.size>1 }
        Thread.sleep(3_000)
        fun route()=TalkTelecom.conns[RemoteTalk.state.value.room]?.callAudioState?.route
        say("voice route ${route()}")
        if(rule.onAllNodesWithText("關閉擴音").fetchSemanticsNodes().isEmpty()) rule.onNodeWithText("擴音").performClick()
        waitFor("voice speaker on",8_000){ route()==android.telecom.CallAudioState.ROUTE_SPEAKER }
        rule.onNodeWithText("關閉擴音").performClick()
        if(other) waitFor("voice speaker off",8_000){ route()!=android.telecom.CallAudioState.ROUTE_SPEAKER }
        else waitFor("voice speaker kept (no earpiece)",8_000){ route()==android.telecom.CallAudioState.ROUTE_SPEAKER &&
            rule.onAllNodesWithText("關閉擴音").fetchSemanticsNodes().isNotEmpty() }
        RemoteTalk.sayForTest("明天見。","zh-TW")
        waitText("OK, tomorrow",40_000); say("voice caption back")
        rule.onNodeWithTag("hangup").performClick()
        waitFor("hung up",10_000){ rule.onAllNodesWithTag("fullscreenCall").fetchSemanticsNodes().isEmpty() }
    }

    /** Mina：來電 → 接聽 → 自動加入視訊 → 看到 Kai 的字幕、回一句 → Kai 切語音後跟著回語音 → 語音字幕 → Kai 掛斷後通話頁收起。 */
    @Test fun callee() { step("callee")
        open(2)
        waitTag("incomingCall",120_000); say("ringing")
        if(args.getString("system")=="1"){
            // 當作在系統來電通知（或藍牙）按接聽：要開 V2 的通話頁
            val room=RemoteTalk.calls.value.first{it.live}.room
            rule.runOnUiThread{ Assert.assertTrue(TalkTelecom.answer(ctx,room)) }
            say("answered from system")
        } else rule.onNodeWithTag("answerCall").performClick()
        waitTag("fullscreenCall",10_000)
        waitFor("in call",30_000){ RemoteTalk.state.value.members.size>1 && V2RealCall.live.value?.room==dm }
        waitFor("remote video",60_000){ rule.onAllNodesWithTag("video1").fetchSemanticsNodes().isNotEmpty() }
        waitText("下午三點見",60_000); say("video caption synced")
        videoSay("See you at three.","en")
        shotCall("v2real-video-mina.png")
        waitFor("back to voice",60_000){ V2RealCall.live.value?.video==false }
        waitText("明天見",60_000); say("voice caption synced")
        RemoteTalk.sayForTest("OK, tomorrow.","en")
        waitFor("call ended by peer",90_000){ rule.onAllNodesWithTag("fullscreenCall").fetchSemanticsNodes().isEmpty() }
    }

    private fun shotCall(name:String)=runCatching {
        InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?.let{ b-> File(ctx.filesDir,name).outputStream().use{ b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) } }
    }
}
