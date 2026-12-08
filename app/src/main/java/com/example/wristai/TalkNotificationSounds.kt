package com.example.wristai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import com.example.voiceai.shared.tr

internal enum class TalkSound(val type: Int, val usage: Int, val channel: String, val label: String) {
    CALL(RingtoneManager.TYPE_RINGTONE, AudioAttributes.USAGE_NOTIFICATION_RINGTONE, "talk_incoming", "遠距對話來電"),
    CHAT(RingtoneManager.TYPE_NOTIFICATION, AudioAttributes.USAGE_NOTIFICATION, "talk_messages", "聊天訊息通知"),
}

internal object TalkNotificationSounds {
    private fun prefs(context: Context) = context.getSharedPreferences("talk_notification_sounds", Context.MODE_PRIVATE)

    /** 大D「汪」訊息通知音（使用者 2026-12-08 選定，跟 iOS DylanChatChime 同一個聲音）。 */
    fun wang(context: Context): Uri = Uri.parse("android.resource://${context.packageName}/raw/wang_notify")

    /** 沒選過時的聲音：訊息＝汪，來電＝系統鈴聲。選過「系統預設」的照舊。 */
    fun fallback(context: Context, sound: TalkSound): Uri =
        if (sound == TalkSound.CHAT) wang(context) else RingtoneManager.getDefaultUri(sound.type)

    fun choice(context: Context, sound: TalkSound): Uri =
        prefs(context).getString(sound.channel, null)?.let(Uri::parse) ?: fallback(context, sound)

    fun save(context: Context, sound: TalkSound, uri: Uri) {
        prefs(context).edit().putString(sound.channel, uri.toString()).apply()
    }

    fun channel(context: Context, sound: TalkSound): String {
        val uri = choice(context, sound)
        // 頻道聲音建立後就改不了：不是系統預設的聲音（含汪）各用自己的頻道 ID
        val id = if (uri == RingtoneManager.getDefaultUri(sound.type)) sound.channel else "${sound.channel}_${uri.toString().hashCode().toUInt().toString(16)}"
        val manager = context.getSystemService(NotificationManager::class.java)
        val initial = manager.getNotificationChannel(sound.channel)
        val importance = initial?.importance ?: if (sound == TalkSound.CALL) {
            NotificationManager.IMPORTANCE_HIGH
        } else {
            NotificationManager.IMPORTANCE_DEFAULT
        }
        manager.createNotificationChannel(NotificationChannel(id, sound.label.tr, importance).apply {
            setSound(uri, AudioAttributes.Builder().setUsage(sound.usage).build())
            enableVibration(initial?.shouldVibrate() ?: (sound == TalkSound.CALL))
        })
        return id
    }
}
