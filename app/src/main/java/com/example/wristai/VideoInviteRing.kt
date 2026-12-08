package com.example.wristai

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.example.voiceai.shared.tr
import com.example.wristai.ui.chatFormat
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 視訊邀請像來電一樣響（使用者 2026-12-07：「視訊通知無法像語音一樣不開 App 也能通知」）。
 * 主機推來的聊天推播帶 k=video → 這裡用來電鈴聲的頻道、全螢幕、接聽／拒絕（跟 [TalkTelecom.showIncomingNotice] 同一種樣子）。
 * 接聽 → 開那個聊天室並自動加入視訊（[pending]）；拒絕或 [RING_MS] 沒接 → 收起來（聊天室裡的邀請卡還在）。
 * 太舊的邀請（推播晚到，例如手機剛開機）不響，改成一般聊天通知。
 */
object VideoInviteRing {
    private const val TAG = "VideoInviteRing"
    private const val NOTIF_ID = 4830
    const val RING_MS = 45_000L
    private const val STALE_MS = 60_000L
    const val ACTION_DECLINE = "com.example.wristai.VIDEO_DECLINE"
    private const val EXTRA_KEY = "chat_key"

    /** 接聽後要自動加入視訊的聊天室（聊天室畫面看到就 requestJoin 並清掉）。 */
    val pending = MutableStateFlow<String?>(null)

    /** 推播的 at（秒）太舊就不響。沒帶 at（舊主機）照響。 */
    fun fresh(atSeconds: String?, now: Long = System.currentTimeMillis()): Boolean {
        val at = atSeconds?.toDoubleOrNull() ?: return true
        return now - (at * 1000).toLong() < STALE_MS
    }

    /** 回傳 true = 響了。 */
    fun ring(context: Context, key: String): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (!nm.areNotificationsEnabled()) return false
        val g = TalkGroups.groups.value.firstOrNull { it.key == key }
        val name = g?.let { chatFormat.title(it, TalkGroups.myId(context, it.base)) }?.ifBlank { null } ?: "大D".tr
        val channel = TalkNotificationSounds.channel(context, TalkSound.CALL)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        fun open(join: Boolean, code: Int) = PendingIntent.getActivity(context, code,
            Intent(context, MainActivity::class.java).setAction(TalkMessageNotice.ACTION_OPEN)
                .setData(android.net.Uri.Builder().scheme("dylan-notice").authority("chat").appendQueryParameter("key", key)
                    .apply { if (join) appendQueryParameter("open", "video") }.build())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)
        val decline = PendingIntent.getBroadcast(context, 31,
            Intent(context, VideoInviteReceiver::class.java).setAction(ACTION_DECLINE).putExtra(EXTRA_KEY, key), flags)
        val person = Person.Builder().setName(name).setImportant(true).build()
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentTitle(name).setContentText("邀請你視訊".tr)
            .setCategory(NotificationCompat.CATEGORY_CALL).setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true).setAutoCancel(true).setTimeoutAfter(RING_MS)
            .setFullScreenIntent(open(join = false, code = 30), true).setContentIntent(open(join = false, code = 30))
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(person, decline, open(join = true, code = 32)).setIsVideo(true))
            .build()
        return runCatching { nm.notify(key, NOTIF_ID, n); true }.onFailure { Log.w(TAG, "notify: ${it.message}") }.getOrDefault(false)
    }

    fun cancel(context: Context, key: String) {
        runCatching { context.getSystemService(NotificationManager::class.java).cancel(key, NOTIF_ID) }
    }
}

/** 視訊來電通知的「拒絕」。 */
class VideoInviteReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == VideoInviteRing.ACTION_DECLINE) i.getStringExtra("chat_key")?.let { VideoInviteRing.cancel(c, it) }
    }
}
