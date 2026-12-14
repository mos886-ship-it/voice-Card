package com.example.wristai.wear

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.voiceai.shared.WristAiProtocol
import com.example.voiceai.shared.tr

/**
 * 手機請手錶錄音（手機「聲音裝置」的收音選了手錶，按了錄音）。
 * 手錶在背景不能直接開麥克風（系統限制）→ 震動＋通知「點一下開始錄音」，使用者點了才由 [RecordingService] 開始；
 * 已經在錄就不理。停止：直接停（已經在錄的服務可以收到）。
 */
object WatchRecRequest {
    private const val CHANNEL = "phone_request"
    private const val ID = 7

    fun handle(c: Context, cmd: String) {
        when (cmd) {
            WristAiProtocol.CMD_START, WristAiProtocol.CMD_START_FOOD -> {
                if (WatchState.recorder.value is RecorderStatus.Recording) return
                ask(c, cmd == WristAiProtocol.CMD_START_FOOD)
            }
            WristAiProtocol.CMD_STOP -> { clear(c); RecordingService.stop(c) }
        }
    }

    private fun ask(c: Context, food: Boolean) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "手機請手錶錄音".tr, NotificationManager.IMPORTANCE_HIGH))
        val start = PendingIntent.getForegroundService(c, ID, RecordingService.startIntent(c, food),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(com.example.wristai.wear.R.drawable.ic_stat_d)
            .setContentTitle(if (food) "手機請手錶記錄飲食".tr else "手機請手錶錄音".tr)
            .setContentText("點一下開始錄音".tr)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(start)
            .addAction(com.example.wristai.wear.R.drawable.ic_stat_d, "開始錄音".tr, start)
            .setTimeoutAfter(60_000)
            .build()
        runCatching { nm.notify(ID, n) }
    }

    fun clear(c: Context) { c.getSystemService(NotificationManager::class.java)?.cancel(ID) }
}
