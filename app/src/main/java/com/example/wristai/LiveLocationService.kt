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

/** Started by a visible, explicit share action; never restarts location after process death. */
class LiveLocationService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        current = this
        if (intent?.action == STOP) { ChatMediaSessions.stopAllLocations(); stopSelf(); return START_NOT_STICKY }
        if (!GeoFix.hasPermission(this) || ChatMediaSessions.sharingCount() == 0) { stopSelf(); return START_NOT_STICKY }
        try { update() } catch (_: SecurityException) { ChatMediaSessions.stopAllLocations(); stopSelf() }
        return START_NOT_STICKY
    }
    private fun update() {
        if (ChatMediaSessions.sharingCount() == 0) { stopSelf(); return }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "連續位置分享".tr, NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0, Intent(this, LiveLocationService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).apply { action = ACTION_OPEN }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_wang)
            .setContentTitle("分享位置中".tr).setContentText("連續位置分享進行中，可隨時停止。".tr)
            .setContentIntent(open).setOngoing(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(0,"停止所有位置分享".tr,stop).build()
        if(Build.VERSION.SDK_INT >= 29) startForeground(ID,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        else startForeground(ID,notification)
    }
    override fun onDestroy() {
        current = null
        ChatMediaSessions.stopAllLocations()
        super.onDestroy()
    }
    companion object {
        const val ACTION_OPEN = "com.example.wristai.OPEN_LIVE_LOCATION"
        private const val STOP = "com.example.wristai.STOP_LIVE_LOCATION"
        private const val CHANNEL = "live_location"
        private const val ID = 68
        private var current: LiveLocationService? = null
        fun begin(context: Context): Boolean = runCatching {
            ContextCompat.startForegroundService(context,Intent(context,LiveLocationService::class.java)); true
        }.getOrDefault(false)
        fun refresh() { runCatching { current?.update() }.onFailure { current?.stopSelf() } }
    }
}
