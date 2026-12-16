package com.example.wristai.ai

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.net.URI
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Android 17（API 37）起，App 要連家裡網路上的機器（大D的主機用區網位址、.local 名字）得先有「區域網路」權限，
 * 沒有的話連線直接被擋，看起來像「連不到大D的主機」（2026-12-14 模擬器實測）。
 * 配對前、以及已經配對區網主機的人開 App 時，先跟使用者要這個權限。
 */
object LocalNetworkAccess {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

    fun applies() = Build.VERSION.SDK_INT >= 37

    /** 這個位址是不是在家裡的網路（私有 IP、連結本機、.local／.lan／.home、沒有點的主機名）。公開網址不用權限。 */
    fun isLocal(url: String): Boolean {
        val host = runCatching { URI(LocalHost.normalize(url)).host }.getOrNull()?.trim('[', ']')?.lowercase() ?: return false
        val v4 = host.split('.').map { it.toIntOrNull() }
        if (v4.size == 4 && v4.all { it != null && it in 0..255 }) {
            val a = v4[0]!!; val b = v4[1]!!
            return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254)
        }
        if (':' in host) return host.startsWith("fe8") || host.startsWith("fe9") || host.startsWith("fea") ||
            host.startsWith("feb") || host.startsWith("fc") || host.startsWith("fd")
        return '.' !in host || listOf(".local", ".lan", ".home", ".internal", ".home.arpa").any { host.endsWith(it) }
    }

    fun granted(c: Context) = c.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    fun needed(c: Context, url: String) = applies() && isLocal(url) && !granted(c)

    /** MainActivity 開著時設定：跳系統的權限視窗，結果回呼。 */
    @Volatile var asker: ((done: (Boolean) -> Unit) -> Unit)? = null

    /**
     * 要用 [url] 之前呼叫（在背景執行緒）：需要權限就跳系統視窗等使用者回答，回傳有沒有權限。
     * App 不在前景（沒有視窗可跳）就回傳現在的狀態。
     */
    fun request(c: Context, url: String): Boolean {
        if (!needed(c, url)) return true
        check(Looper.myLooper() != Looper.getMainLooper()) { "request() blocks; call it off the main thread" }
        val ask = asker ?: return false
        var ok = false
        val latch = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post { ask { ok = it; latch.countDown() } }
        latch.await(3, TimeUnit.MINUTES)
        return ok || granted(c)
    }
}
