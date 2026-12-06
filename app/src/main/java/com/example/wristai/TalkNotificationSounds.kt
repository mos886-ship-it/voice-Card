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

    fun choice(context: Context, sound: TalkSound): Uri =
        prefs(context).getString(sound.channel, null)?.let(Uri::parse) ?: RingtoneManager.getDefaultUri(sound.type)

    fun save(context: Context, sound: TalkSound, uri: Uri) {
        prefs(context).edit().putString(sound.channel, uri.toString()).apply()
    }

    fun channel(context: Context, sound: TalkSound): String {
        val uri = choice(context, sound)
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
