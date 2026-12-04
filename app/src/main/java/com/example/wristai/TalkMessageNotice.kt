package com.example.wristai

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.voiceai.shared.tr

internal object TalkMessageNotice {
    const val ACTION_OPEN = "com.example.wristai.OPEN_TALK_CHAT"
    private const val NOTICE_ID = 64
    private const val PHOTO_NOTICE_ID = 65
    val pendingChat = mutableStateOf<String?>(null)
    val pendingPhotos = mutableStateOf<String?>(null)

    private fun prefs(context: Context) = context.getSharedPreferences("talk_message_notices", Context.MODE_PRIVATE)

    @Synchronized
    fun onPush(context: Context, data: Map<String, String>) {
        val me = data["me"]?.takeIf { it.isNotBlank() } ?: return
        val gid = data["gid"]?.takeIf { it.isNotBlank() && it.length <= 128 } ?: return
        val seq = data["seq"]?.toIntOrNull()?.takeIf { it > 0 } ?: return
        val base = TalkStore.bases(context).firstOrNull { TalkStore.identity(context, it)?.id == me } ?: return
        TalkGroups.load(context)
        val key = TalkGroups.key(base, gid)
        if ((TalkGroups.state.value.read[key] ?: 0) >= seq) return
        if (MainActivity.isVisible && TalkGroups.chat.value == key) return
        val delivered = prefs(context)
        if (delivered.getInt(key, 0) >= seq) return
        if (notify(context, key, photo = false)) delivered.edit().putInt(key, seq).apply()
    }

    fun onPhotoReceived(context: Context, key: String) {
        notify(context, key, photo = true)
    }

    fun onPhotosRead(context: Context, key: String) {
        NotificationManagerCompat.from(context).cancel(key, PHOTO_NOTICE_ID)
    }

    private fun notify(context: Context, key: String, photo: Boolean): Boolean {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        val channelId = TalkNotificationSounds.channel(context, TalkSound.CHAT)
        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(channelId)
        if (channel?.importance == NotificationManager.IMPORTANCE_NONE) return false

        val route = android.net.Uri.Builder().scheme("dylan-notice").authority("chat").appendQueryParameter("key", key)
        if (photo) route.appendQueryParameter("open", "photos")
        val intent = Intent(context, MainActivity::class.java).setAction(ACTION_OPEN)
            .setData(route.build())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notice = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("聊天訊息通知".tr)
            .setContentText((if (photo) "你有未讀照片" else "你有新的未讀訊息").tr)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        return try {
            manager.notify(key, if (photo) PHOTO_NOTICE_ID else NOTICE_ID, notice)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    @Synchronized
    fun onRead(context: Context, key: String, seq: Int) {
        val notified = prefs(context).getInt(key, 0)
        if (notified in 1..seq) NotificationManagerCompat.from(context).cancel(key, NOTICE_ID)
    }
}
