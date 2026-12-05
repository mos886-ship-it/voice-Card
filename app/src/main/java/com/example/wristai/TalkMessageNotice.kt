package com.example.wristai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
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

    fun autoReceive(context: Context): Boolean = prefs(context).getBoolean("auto_receive_photo", true)

    fun setAutoReceive(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("auto_receive_photo", value).apply()
    }

    fun photoAllowed(context: Context, key: String, sender: String, photo: String): Boolean =
        autoReceive(context) || prefs(context).getBoolean("allow:$key|$sender|$photo", false)

    @Synchronized
    fun approvePhoto(context: Context, key: String, sender: String, photo: String, nonce: String?): Boolean {
        val settings = prefs(context)
        val offer = "offer:$key|$sender|$photo"
        if (nonce.isNullOrBlank() || settings.all[offer] != nonce) return false
        settings.edit().putString(offer, "").putBoolean("allow:$key|$sender|$photo", true).apply()
        return true
    }

    @Synchronized
    fun onPhotoOffer(context: Context, data: Map<String, String>) {
        val sender = data["from"]?.takeIf { it.isNotBlank() } ?: return
        val me = data["me"] ?: return
        val gid = data["gid"]?.takeIf { it.isNotBlank() && it.length <= 128 && '|' !in it } ?: return
        val photo = data["photo"]?.takeIf(com.example.voiceai.talkcore.DirectChatPacket::validPhotoId) ?: return
        val base = TalkStore.bases(context).firstOrNull { TalkStore.identity(context, it)?.id == me } ?: return
        val key = TalkGroups.key(base, gid)
        val issued = "offer:$key|$sender|$photo"
        if (prefs(context).contains(issued)) return
        val preview = data["preview"]?.takeIf { it.length <= com.example.voiceai.talkcore.DirectChatPacket.PREVIEW_BASE64_LIMIT }
            ?.let { encoded ->
                runCatching {
                    val bytes = Base64.decode(encoded, Base64.NO_WRAP)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    if (bounds.outWidth in 1..96 && bounds.outHeight in 1..96) BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    else null
                }.getOrNull()
            }
        val nonce = java.util.UUID.randomUUID().toString()
        prefs(context).edit().putString(issued, nonce).apply()
        if (!notify(context, key, photo = true, offer = sender to photo, preview = preview, nonce = nonce)) {
            prefs(context).edit().remove(issued).apply()
        }
    }

    @Synchronized
    fun onPhotoReceived(context: Context, key: String, sender: String, id: String) {
        if (!prefs(context).contains("offer:$key|$sender|$id")) notify(context, key, photo = true)
    }

    fun onPhotosRead(context: Context, key: String) {
        NotificationManagerCompat.from(context).cancel(key, PHOTO_NOTICE_ID)
    }

    private fun notify(context: Context, key: String, photo: Boolean, offer: Pair<String, String>? = null, preview: Bitmap? = null, nonce: String? = null): Boolean {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        val channelId = TalkNotificationSounds.channel(context, TalkSound.CHAT)
        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(channelId)
        if (channel?.importance == NotificationManager.IMPORTANCE_NONE) return false

        val route = android.net.Uri.Builder().scheme("dylan-notice").authority("chat").appendQueryParameter("key", key)
        if (photo) route.appendQueryParameter("open", "photos")
        offer?.let { (sender, id) -> route.appendQueryParameter("sender", sender).appendQueryParameter("photo", id).appendQueryParameter("approval", nonce) }
        val intent = Intent(context, MainActivity::class.java).setAction(ACTION_OPEN)
            .setData(route.build())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notice = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("聊天訊息通知".tr)
            .setContentText((if (offer != null) "有人傳了一張照片" else if (photo) "你有未讀照片" else "你有新的未讀訊息").tr)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(open)
            .apply { preview?.let { setLargeIcon(it); setStyle(NotificationCompat.BigPictureStyle().bigPicture(it)) } }
            .build()
        return try {
            manager.notify(if (offer == null) key else "$key|${offer.second}", if (photo) PHOTO_NOTICE_ID else NOTICE_ID, notice)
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
