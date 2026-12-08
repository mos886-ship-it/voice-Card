package com.example.wristai

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 聊天直連（照片、位置、視訊）的診斷記錄，格式跟 iOS `Documents/direct_log.txt` 一樣，兩邊可以逐行對照。
 * 檔案：`Android/data/<套件>/files/direct_log.txt`（`adb pull` 拿得到），最多 1500 行、時間到毫秒。
 * 不記 IP、token、照片內容；sid、照片 id 只記前 8 碼（[short]）。也同時寫 logcat（tag DirectDiag）。
 */
object DirectDiag {
    private const val TAG = "DirectDiag"
    private const val MAX_LINES = 1500
    @Volatile private var file: File? = null
    private val lines = ArrayDeque<String>()
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private val throttle = mutableMapOf<String, Long>()

    fun init(c: Context) {
        if (file != null) return
        val f = File(c.getExternalFilesDir(null) ?: c.filesDir, "direct_log.txt")
        synchronized(lines) {
            runCatching { if (f.exists()) f.readLines().takeLast(MAX_LINES).forEach { lines.addLast(it) } }
            file = f
        }
    }

    fun short(id: String?) = id.orEmpty().take(8)

    fun log(msg: String) {
        Log.d(TAG, msg)
        val f = file ?: return
        val line = fmt.format(Date()) + " " + msg
        synchronized(lines) {
            lines.addLast(line)
            while (lines.size > MAX_LINES) lines.removeFirst()
            runCatching { if (lines.size % 100 == 0) f.writeText(lines.joinToString("\n", postfix = "\n")) else f.appendText(line + "\n") }
        }
    }

    /** 同一件事 [ms] 內只記一次（例如「照片在等連線」）。 */
    fun once(key: String, ms: Long = 10_000, msg: String) {
        val now = System.currentTimeMillis()
        synchronized(throttle) {
            if (now - (throttle[key] ?: 0L) < ms) return
            throttle[key] = now
        }
        log(msg)
    }

    /** ICE 候選字串 → 「srflx udp ipv4」這種，不含位址。 */
    fun candidate(sdp: String): String {
        val parts = sdp.removePrefix("a=").split(' ')
        val proto = parts.getOrNull(2)?.lowercase() ?: "?"
        val address = parts.getOrNull(4).orEmpty()
        val type = parts.indexOf("typ").takeIf { it >= 0 }?.let { parts.getOrNull(it + 1) } ?: "?"
        val family = when {
            address.endsWith(".local") -> "mdns"
            address.contains(':') -> "ipv6"
            address.isNotEmpty() -> "ipv4"
            else -> "?"
        }
        val tcp = if (proto == "tcp") parts.indexOf("tcptype").takeIf { it >= 0 }?.let { " " + parts.getOrNull(it + 1) } ?: "" else ""
        return "$type $proto$tcp $family"
    }
}
