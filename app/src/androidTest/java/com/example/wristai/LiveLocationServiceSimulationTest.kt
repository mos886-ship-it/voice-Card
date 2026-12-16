package com.example.wristai

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.shared.GeoFix
import com.example.voiceai.talkcore.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Loopback-only lease fixture; injected null fixes never access sensors or connect a WebRTC peer. */
class LiveLocationServiceSimulationTest {
    @Test fun backgroundServiceRenewsLeaseAndNotificationStopEndsSession() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation"))
        assumeTrue(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
        assertTrue(GeoFix.hasPermission(context))
        val socket=ServerSocket(0,16,java.net.InetAddress.getByName("127.0.0.1"))
        val running=AtomicBoolean(true)
        val activeCalls=AtomicInteger()
        val server=Thread {
            while(running.get()) try {
                socket.accept().use { client ->
                    client.soTimeout=2000
                    val input=client.getInputStream().bufferedReader()
                    val request=input.readLine().orEmpty()
                    var length=0
                    while(true) {
                        val line=input.readLine() ?: break
                        if(line.isEmpty()) break
                        if(line.startsWith("Content-Length:",true)) length=line.substringAfter(':').trim().toInt()
                    }
                    val body=CharArray(length)
                    var count=0
                    while(count<length) { val n=input.read(body,count,length-count); if(n<0) break; count+=n }
                    val active = request.contains("location-slot") && String(body).contains("true")
                    if(active) activeCalls.incrementAndGet()
                    val json="""{"ok":true,"active":$active,"signals":[],"group_invites":[],"groups":{}}""".toByteArray()
                    client.getOutputStream().apply {
                        write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${json.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(json); flush()
                    }
                }
            } catch(_: SocketException) { if(!running.get()) break } catch(_: Exception) { /* cancelled fixture request */ }
        }.apply { isDaemon=true; start() }
        val base="http://127.0.0.1:${socket.localPort}"
        val group=TalkGroup(base,"synthetic-live-group","synthetic","self",0,listOf(
            TalkMember("self","self","en","AAAA-1111",0),TalkMember("peer","peer","en","BBBB-2222",0)))
        TalkStore.saveIdentity(context,base,"self","synthetic-only-session")
        val activity=instrumentation.startActivitySync(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        var media: ChatDirectMedia?=null
        var released=false
        val notices=context.getSystemService(NotificationManager::class.java)
        fun waitFor(timeout:Long=15000,predicate:()->Boolean) {
            val end=android.os.SystemClock.uptimeMillis()+timeout
            while(!predicate() && android.os.SystemClock.uptimeMillis()<end) Thread.sleep(100)
            assertTrue(predicate())
        }
        try {
            waitFor { MainActivity.isVisible }
            media=runBlocking(Dispatchers.Main) { ChatMediaSessions.acquire(context,group) { null }.also { it.setForeground(true) } }
            assertTrue(runBlocking { withTimeout(15000) { withContext(Dispatchers.Main) { media!!.startLocation(LocationDuration.EIGHT_HOURS) } } })
            waitFor { notices.activeNotifications.any { it.id==68 } }
            runBlocking(Dispatchers.Main) { media!!.setForeground(false); ChatMediaSessions.release(group.key); released=true }
            assertTrue(instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME))
            waitFor { !MainActivity.isVisible }
            waitFor { activeCalls.get()>=3 } // renewed after entering background, not merely an initial flag
            assertTrue(media!!.sharing.value)
            val notification=notices.activeNotifications.single { it.id==68 }
            notification.notification.actions.single().actionIntent.send()
            waitFor { !media!!.sharing.value && notices.activeNotifications.none { it.id==68 } }
            assertTrue(media!!.locations.value.filter { it.sender==null && it.live }.all { it.activeUntil==0L })
        } finally {
            runBlocking(Dispatchers.Main) { media?.stopLocation(); if(!released && media!=null) ChatMediaSessions.release(group.key) }
            instrumentation.runOnMainSync { activity.finish() }
            context.getSharedPreferences("talk_store",0).edit().remove("id:$base").commit()
            running.set(false); socket.close(); server.join(2000)
        }
    }
}
