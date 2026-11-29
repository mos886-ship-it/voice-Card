package com.example.wristai

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 透明的「跳板」畫面：車機上撥打、接聽、開麥克風時用（跟 [RemoteRecordActivity] 同一招）。
 * App 在背景時 Android 不讓開麥克風；這個畫面在前面的一下子：撥打／接聽、開通話前景服務（[TalkCallService]）、
 * 打開麥克風（開車不用按），然後自己關掉。之後通話、麥克風都在背景繼續。
 * 要先允許「顯示在其他應用程式上層」才能從車機直接開；沒有就跳通知，在手機點一下。
 */
class TalkCarActivity : ComponentActivity() {
    companion object {
        private const val EXTRA_ACTION = "action"
        private const val EXTRA_ID = "id"
        private const val EXTRA_BASE = "base"
        private const val EXTRA_ROOM = "room"
        const val CALL = "call"
        const val ANSWER = "answer"
        const val MIC = "mic"
        private const val CHANNEL_ID = "talk_car"
        private const val NOTIFICATION_ID = 4813

        fun call(c: Context, k: TalkStore.Contact) = request(c, intent(c, CALL).putExtra(EXTRA_ID, k.id).putExtra(EXTRA_BASE, k.base), "車機要撥給 {0}".trf(TalkProfile.display(k)))
        fun answer(c: Context, call: RemoteTalk.Call) = request(c, intent(c, ANSWER).putExtra(EXTRA_ROOM, call.room), "車機要接聽 {0}".trf(call.name))
        fun mic(c: Context) = request(c, intent(c, MIC), "車機要打開麥克風".tr)

        private fun intent(c: Context, action: String) = Intent(c, TalkCarActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION).putExtra(EXTRA_ACTION, action)

        /** 有「顯示在其他應用程式上層」（或 App 正開著）就直接開跳板；沒有就發通知（鎖屏時像來電一樣直接開）。 */
        private fun request(c: Context, i: Intent, title: String): Boolean {
            if (ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
            if (android.provider.Settings.canDrawOverlays(c) || MainActivity.isVisible) {
                if (runCatching { c.startActivity(i) }.isSuccess) return true
            }
            val nm = c.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "車機通話".tr, NotificationManager.IMPORTANCE_HIGH))
            val pi = PendingIntent.getActivity(c, 3, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(NOTIFICATION_ID, NotificationCompat.Builder(c, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.sym_action_call)
                .setContentTitle(title)
                .setContentText("點一下開始（到 設定 → 車用 允許「顯示在其他應用程式上層」就不用點）".tr)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setFullScreenIntent(pi, true)
                .build())
            return false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) { setShowWhenLocked(true); setTurnScreenOn(true) }
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        val ctx = applicationContext
        when (intent.getStringExtra(EXTRA_ACTION)) {
            CALL -> TalkStore.contacts.value.firstOrNull { it.id == intent.getStringExtra(EXTRA_ID) && it.base == intent.getStringExtra(EXTRA_BASE) }
                ?.let { RemoteTalk.call(ctx, it) }
            ANSWER -> RemoteTalk.calls.value.firstOrNull { it.room == intent.getStringExtra(EXTRA_ROOM) }?.let { RemoteTalk.answer(ctx, it) }
        }
        lifecycleScope.launch {
            // 等通話接上，在畫面還在前面時開前景服務和麥克風（開車不用另外按）
            val ok = withTimeoutOrNull(15_000) { RemoteTalk.state.first { it.connected } } != null
            if (ok) {
                TalkCallService.start(ctx)
                delay(400)
                if (!LiveCaptions.state.value.running) RemoteTalk.toggleMic(ctx)
                delay(600)
            }
            finish()
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
        }
    }
}
