package com.example.wristai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.voiceai.shared.GeoFix
import com.example.voiceai.shared.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

/**
 * 帳號一對一聊天室的「連續分享位置」前景服務（Dylan 2026-12-19「多人連續分享,為何只有前景有效」）：
 * 跟舊群組的 LiveLocationService 同一個做法——由使用者明確按「連續分享」才啟動、帶 location 型別的通知、
 * 離開聊天室／切背景仍每 20 秒送一次 kind=location（acc 負值＝即時標記），到期、按通知或聊天室小條「停止分享」停止。
 * START_NOT_STICKY：程序被系統殺掉不自動重開定位。
 */
class AccountLiveLocationService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    @Volatile private var lastPeer: String = ""
    @Volatile private var lastGid: String = ""
    @Volatile private var lastFix: GeoFix? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { finish(); return START_NOT_STICKY }
        val peer = intent?.getStringExtra(EXTRA_PEER).orEmpty()
        val gid = intent?.getStringExtra(EXTRA_GID).orEmpty()
        lastPeer = peer
        lastGid = gid
        val account = intent?.getStringExtra(EXTRA_ACCOUNT).orEmpty()
        val durationMs = intent?.getLongExtra(EXTRA_DURATION_MS, -1L) ?: -1L
        if (peer.isBlank() && gid.isBlank()) { finish(); return START_NOT_STICKY }
        if (!GeoFix.hasPermission(this)) { finish(); return START_NOT_STICKY }
        if (!startForegroundOk()) { finish(); return START_NOT_STICKY }
        startLoop(peer, gid, durationMs)
        return START_NOT_STICKY
    }

    private fun startForegroundOk(): Boolean = try {
        ensureChannel()
        val stop = PendingIntent.getService(this, 0, Intent(this, AccountLiveLocationService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).apply { action = LiveLocationService.ACTION_OPEN },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_d)
            .setContentTitle("分享位置中".tr).setContentText("連續位置分享進行中，可隨時停止。".tr)
            .setContentIntent(open).setOngoing(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(0, "停止分享".tr, stop).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        else startForeground(ID, n)
        true
    } catch (e: SecurityException) { false } catch (e: Exception) { false }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "連續位置分享".tr, NotificationManager.IMPORTANCE_LOW))
    }

    private fun startLoop(peer: String, gid: String, durationMs: Long) {
        job?.cancel()
        val startElapsed = android.os.SystemClock.elapsedRealtime()
        val deadline = if (durationMs > 0) startElapsed + durationMs else Long.MAX_VALUE
        val untilWall = if (durationMs > 0) System.currentTimeMillis() + durationMs else 0L
        running.value = true
        untilMs.value = untilWall
        job = scope.launch {
            try {
                while (isActive && android.os.SystemClock.elapsedRealtime() < deadline) {
                    if (!GeoFix.hasPermission(this@AccountLiveLocationService)) { finish(); return@launch }
                    val fix = runCatching { GeoFix.current(applicationContext, 8_000) }.getOrNull()
                    if (fix != null) {
                        lastFix = fix
                        val place = reversePlace(applicationContext, fix.lat, fix.lon).orEmpty()
                        runCatching {
                            val secret = AccountStore.deviceSecret(applicationContext) ?: return@runCatching
                            val body = JSONObject().put("kind", "location")
                                .put("lat", fix.lat).put("lon", fix.lon).put("acc", -(fix.accuracy.toInt() + 1))
                                .put("place", place).put("client", java.util.UUID.randomUUID().toString().replace("-", ""))
                            if (gid.isNotBlank()) AccountClient.groupPost(secret, gid, body)
                            else AccountClient.dmRaw(secret, body.put("peer", peer))
                        }
                        // 更新通知（顯示剩餘／停止時間）
                        runCatching { startForegroundOk() }
                    }
                    delay(20_000)
                }
            } finally {
                running.value = false
                untilMs.value = 0L
                stopSelf()
            }
        }
    }

    private fun finish() {
        job?.cancel(); job = null
        // 停止時送一則 acc=-1 的停止標記（同一人 60 秒內會併入連續分享卡），對方卡片立刻變「已停止分享」
        val peer = lastPeer
        val gid = lastGid
        val last = lastFix
        if (peer.isNotBlank() || gid.isNotBlank()) {
            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    val secret = AccountStore.deviceSecret(applicationContext) ?: return@runCatching
                    val body = JSONObject().put("kind", "location")
                        .put("lat", last?.lat ?: 0.0).put("lon", last?.lon ?: 0.0).put("acc", -1)
                        .put("place", "").put("client", java.util.UUID.randomUUID().toString().replace("-", ""))
                    if (gid.isNotBlank()) AccountClient.groupPost(secret, gid, body)
                    else AccountClient.dmRaw(secret, body.put("peer", peer))
                }
            }
        }
        running.value = false
        untilMs.value = 0L
        stopSelf()
    }

    override fun onDestroy() {
        running.value = false
        untilMs.value = 0L
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val STOP = "com.example.wristai.STOP_ACCOUNT_LIVE_LOCATION"
        private const val CHANNEL = "live_location"
        private const val ID = 69
        private const val EXTRA_PEER = "peer"
        private const val EXTRA_GID = "gid"
        private const val EXTRA_ACCOUNT = "account"
        private const val EXTRA_DURATION_MS = "duration_ms"
        val running = MutableStateFlow(false)
        val untilMs = MutableStateFlow(0L)

        /** durationMs <= 0 表示「持續分享」。[gid] 非空＝群組連續分享（／msg），否則一對一（accounts/dm）。 */
        fun start(context: Context, peer: String, account: String, durationMs: Long, gid: String = "") {
            val i = Intent(context, AccountLiveLocationService::class.java)
                .putExtra(EXTRA_PEER, peer).putExtra(EXTRA_ACCOUNT, account).putExtra(EXTRA_DURATION_MS, durationMs)
                .putExtra(EXTRA_GID, gid)
            runCatching { ContextCompat.startForegroundService(context, i) }
                .onFailure { running.value = false; untilMs.value = 0L }
        }

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, AccountLiveLocationService::class.java).setAction(STOP)) }
            running.value = false
            untilMs.value = 0L
        }
    }
}

@Suppress("DEPRECATION")
private fun reversePlace(context: Context, lat: Double, lon: Double): String? = runCatching {
    val g = android.location.Geocoder(context, Locale.getDefault())
    val a = g.getFromLocation(lat, lon, 1)?.firstOrNull() ?: return@runCatching null
    val name = listOfNotNull(a.thoroughfare, a.locality).joinToString(" ").ifBlank { a.featureName.orEmpty() }
    name.takeIf { it.isNotBlank() }
}.getOrNull()
