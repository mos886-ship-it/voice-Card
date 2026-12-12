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
    val pendingGroupInvite = mutableStateOf<String?>(null)
    val focusGroupInvite = mutableStateOf<String?>(null)

    @Synchronized
    fun onGroupInvite(context: Context, data: Map<String, String>) {
        val me = data["me"]?.takeIf { it.isNotBlank() } ?: return
        val gid = data["gid"]?.takeIf { it.isNotBlank() && it.length <= 128 && '|' !in it } ?: return
        val seq = data["seq"]?.toIntOrNull()?.takeIf { it > 0 } ?: return
        val base = TalkStore.bases(context).firstOrNull { TalkStore.identity(context, it)?.id == me } ?: return
        val key = TalkGroups.key(base, gid)
        val dedup = "group-invite:$key"
        if (prefs(context).getInt(dedup, 0) >= seq) return
        if (notify(context, key, photo = false, groupInvite = true)) prefs(context).edit().putInt(dedup, seq).apply()
    }

    data class PhotoChoice(val key: String, val sender: String, val photo: String, val nonce: String)
    val photoChoicesVersion = mutableStateOf(0)
    val pendingPhotoChoice = mutableStateOf<PhotoChoice?>(null)
    private fun offerKey(key: String, sender: String, photo: String) = "offer:$key|$sender|$photo"
    private fun stateKey(key: String, sender: String, photo: String) = "photo-state:$key|$sender|$photo"

    fun photoState(context: Context, choice: PhotoChoice): String? =
        prefs(context).getString(stateKey(choice.key, choice.sender, choice.photo), null)

    fun preview(context: Context, choice: PhotoChoice): Bitmap? =
        decodePreview(prefs(context).getString("preview:${offerKey(choice.key, choice.sender, choice.photo)}", null))

    @Synchronized
    fun openChoice(context: Context, choice: PhotoChoice): Boolean {
        if (prefs(context).all[offerKey(choice.key, choice.sender, choice.photo)] != choice.nonce) return false
        if (photoState(context, choice) == "declined") return false
        pendingPhotoChoice.value = choice
        return true
    }

    @Synchronized
    fun updateChoice(context: Context, choice: PhotoChoice, status: String): Boolean {
        if (prefs(context).all[offerKey(choice.key, choice.sender, choice.photo)] != choice.nonce) return false
        if (photoState(context, choice) == "declined") return false
        prefs(context).edit().putString(stateKey(choice.key, choice.sender, choice.photo), status).apply()
        photoChoicesVersion.value += 1
        IncomingPhotoWorker.enqueueStatus(context, choice.key, choice.sender, choice.photo, status)
        if (status == "requested") IncomingPhotoWorker.requestPhoto(context, choice.key, choice.sender, choice.photo)
        else IncomingPhotoWorker.cancelReceive(context, choice.key, choice.photo)
        return true
    }

    fun manualChoices(context: Context, key: String): List<PhotoChoice> {
        val prefix = "offer:$key|"
        return prefs(context).all.mapNotNull { (entry, nonce) ->
            val value = (nonce as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (!entry.startsWith(prefix)) return@mapNotNull null
            val identity = entry.removePrefix(prefix)
            val id = identity.substringAfterLast('|')
            val sender = identity.substringBeforeLast('|')
            PhotoChoice(key, sender, id, value).takeIf { photoState(context, it) != "declined" }
        }
    }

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
        // 視訊邀請：像來電一樣響（不管聊天室有沒有關通知，跟語音來電一樣）；太舊的推播改成一般通知
        if (data["k"] == "video" && VideoInviteRing.fresh(data["at"]) && VideoInviteRing.ring(context, key)) {
            delivered.edit().putInt(key, seq).apply(); return
        }
        if (notify(context, key, photo = false, video = data["k"] == "video")) delivered.edit().putInt(key, seq).apply()
    }

    fun autoReceive(context: Context): Boolean = prefs(context).getBoolean("auto_receive_photo", true)

    fun setAutoReceive(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("auto_receive_photo", value).apply()
    }

    fun photoAllowed(context: Context, key: String, sender: String, photo: String): Boolean =
        when (prefs(context).getString(stateKey(key, sender, photo), null)) {
            "declined", "paused" -> false
            "requested" -> true
            else -> autoReceive(context) || prefs(context).getBoolean("allow:$key|$sender|$photo", false)
        }

    private fun decodePreview(encoded: String?): Bitmap? = encoded
        ?.takeIf { it.length <= com.example.voiceai.talkcore.DirectChatPacket.PREVIEW_BASE64_LIMIT }
        ?.let {
            runCatching {
                val bytes = Base64.decode(it, Base64.NO_WRAP)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth in 1..96 && bounds.outHeight in 1..96) BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                else null
            }.getOrNull()
        }

    @Synchronized
    fun onPhotoOffer(context: Context, data: Map<String, String>) {
        val sender = TalkPush.sender(data)?.takeIf { it.isNotBlank() } ?: return
        val me = data["me"] ?: return
        val gid = data["gid"]?.takeIf { it.isNotBlank() && it.length <= 128 && '|' !in it } ?: return
        val photo = data["photo"]?.takeIf(com.example.voiceai.talkcore.DirectChatPacket::validPhotoId) ?: return
        val base = TalkStore.bases(context).firstOrNull { TalkStore.identity(context, it)?.id == me } ?: return
        val key = TalkGroups.key(base, gid)
        val issued = offerKey(key, sender, photo)
        val existing = prefs(context).getString(issued, null)
        val encoded = data["preview"]
        val preview = decodePreview(encoded)
        val previewKey = "preview:$issued"
        if (preview != null && !prefs(context).contains(previewKey)) {
            prefs(context).edit().putString(previewKey, encoded).apply()
            IncomingPhotoWorker.enqueueStatus(context, key, sender, photo, "preview")
        }
        if (existing != null) return
        val nonce = java.util.UUID.randomUUID().toString()
        prefs(context).edit().putString(issued, nonce).apply()
        photoChoicesVersion.value += 1
        notify(context, key, photo = true, offer = sender to photo, preview = preview, nonce = nonce)
    }

    /**
     * 一般的照片接收訊號（不是邀請、不帶傳送者）：先通知「你有未讀照片」，不等照片抓到
     * （對方離線時背景抓不到，以前就完全沒通知；使用者 2026-12-08：Fold5 不開對話窗不會知道 iPad 傳照片）。
     */
    @Synchronized
    fun onPhotoWake(context: Context, data: Map<String, String>) {
        if (!TalkPush.sender(data).isNullOrBlank()) return   // 帶傳送者的是邀請，onPhotoOffer 處理
        val me = data["me"] ?: return
        val gid = data["gid"]?.takeIf { it.isNotBlank() && it.length <= 128 && '|' !in it } ?: return
        val base = TalkStore.bases(context).firstOrNull { TalkStore.identity(context, it)?.id == me } ?: return
        val key = TalkGroups.key(base, gid)
        if (MainActivity.isVisible && TalkGroups.chat.value == key) return
        notify(context, key, photo = true)
    }

    @Synchronized
    fun onPhotoReceived(context: Context, key: String, sender: String, id: String) {
        if (!prefs(context).contains("offer:$key|$sender|$id")) notify(context, key, photo = true)
    }

    fun onPhotosRead(context: Context, key: String) {
        NotificationManagerCompat.from(context).cancel(key, PHOTO_NOTICE_ID)
    }

    private fun notify(context: Context, key: String, photo: Boolean, offer: Pair<String, String>? = null, preview: Bitmap? = null, nonce: String? = null, video: Boolean = false, groupInvite: Boolean = false): Boolean {
        // 聊天清單長按「關閉通知」的聊天室：照片邀請（要使用者決定）仍然通知，其他不響
        if (!groupInvite && offer == null && TalkGroups.isMuted(context, key)) return false
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        val channelId = TalkNotificationSounds.channel(context, TalkSound.CHAT)
        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(channelId)
        if (channel?.importance == NotificationManager.IMPORTANCE_NONE) return false

        val route = android.net.Uri.Builder().scheme("dylan-notice").authority("chat").appendQueryParameter("key", key)
        if (photo) route.appendQueryParameter("open", "photos")
        if (groupInvite) route.appendQueryParameter("open", "invite")
        offer?.let { (sender, id) -> route.appendQueryParameter("sender", sender).appendQueryParameter("photo", id).appendQueryParameter("approval", nonce) }
        val intent = Intent(context, MainActivity::class.java).setAction(ACTION_OPEN)
            .setData(route.build())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notice = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_wang)   // 王王（2026-12-08）
            .setContentTitle("聊天訊息通知".tr)
            .setContentText((if (groupInvite) "你有新的群組邀請" else if (offer != null) "有人傳了一張照片" else if (photo) "你有未讀照片" else if (video) "有人邀請你視訊" else "你有新的未讀訊息").tr)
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
