package com.example.wristai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.voiceai.shared.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 遠距對話通話中的前景服務（麥克風）：App 退到後面、螢幕關了、在車機上講，麥克風照樣能用。
 * Android 規定麥克風前景服務要在 App 畫面在前面時開：通話畫面（[com.example.wristai.ui.TalkScreen]）
 * 或車機用的透明跳板（[TalkCarActivity]）會叫 [start]。通話結束自己關。通知上有「掛斷」。
 */
class TalkCallService : Service() {
    companion object {
        private const val TAG = "TalkCallService"
        private const val CHANNEL = "talk_call"
        private const val NOTIF_ID = 4812
        private const val ACTION_HANGUP = "com.example.wristai.TALK_HANGUP"

        /** 開（要在 App 畫面在前面時叫；在背景叫會被系統擋，這裡吞掉）。 */
        fun start(c: Context) {
            if (!RemoteTalk.state.value.connected) return
            runCatching { ContextCompat.startForegroundService(c, Intent(c, TalkCallService::class.java)) }
                .onFailure { Log.w(TAG, "can't start: ${it.message}") }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watch: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_HANGUP) { RemoteTalk.leave(); stopSelf(); return START_NOT_STICKY }
        val ok = runCatching { startInForeground(RemoteTalk.state.value.let { s ->
            s.members.filter { it.id != s.me }.joinToString("、") { it.name }.ifBlank { s.calling.orEmpty() } }) }
        if (ok.isFailure) { Log.w(TAG, "foreground failed: ${ok.exceptionOrNull()?.message}"); stopSelf(); return START_NOT_STICKY }
        if (watch == null) watch = scope.launch {
            RemoteTalk.state.collect { s -> if (!s.connected) stopSelf() }
        }
        return START_NOT_STICKY
    }

    private fun startInForeground(who: String) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "遠距對話通話中".tr, NotificationManager.IMPORTANCE_LOW))
        val hang = PendingIntent.getService(this, 1, Intent(this, TalkCallService::class.java).setAction(ACTION_HANGUP), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java).putExtra("route", "tab:talk")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setContentTitle("遠距對話通話中".tr)
            .setContentText(who)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, "掛斷".tr, hang)
            .build()
        // 麥克風＋通話（有系統的通話時，Android 14 起從背景也能開）
        if (Build.VERSION.SDK_INT >= 30) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
        else if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(NOTIF_ID, n)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
