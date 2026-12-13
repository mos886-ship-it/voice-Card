package com.example.wristai.ui

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.CardText
import com.example.voiceai.talkcore.ModuleCard
import com.example.voiceai.talkcore.V2Workspace
import com.example.voiceai.talkcore.alerts
import com.example.wristai.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val clock = DateTimeFormatter.ofPattern("M/d HH:mm")

/** 模組卡片的文字（樣板與參數由 talkcore CardText 給，這裡翻譯後填參數）；不認得的卡回 null。 */
internal fun cardText(c: ModuleCard): String? =
    CardText.of(c,{ people.getOrElse(it) { "#$it" } },{ clock.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) })
        ?.let { (template,args) -> template.trf(*args.toTypedArray()) }

/** V2 活動急件卡的系統通知：同一張卡只發一次，處理完再出現才會再發（規則在 talkcore alerts）。 */
internal object V2Notify {
    const val CHANNEL = "v2-activity"

    /** 回傳這次發出的通知數。沒有通知權限時不記為已發，等拿到權限再發。 */
    fun post(context: Context, prefs: SharedPreferences, state: V2Workspace, actor: Int, now: Long): Int {
        val key = "alerts-$actor"
        val sent = prefs.getStringSet(key,emptySet())!!
        val (fresh,keep) = state.alerts(actor,now,sent)
        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (fresh.isNotEmpty() && !allowed) {
            val trimmed = sent.intersect(keep)                                              // 已處理的拿掉，新的不記
            if (trimmed != sent) prefs.edit().putStringSet(key,trimmed).apply()
            return 0
        }
        if (keep != sent) prefs.edit().putStringSet(key,keep).apply()
        if (fresh.isEmpty()) return 0
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26)
            manager.createNotificationChannel(NotificationChannel(CHANNEL,"活動提醒".tr,NotificationManager.IMPORTANCE_DEFAULT))
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val tap = open?.let { PendingIntent.getActivity(context,0,it,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        val compat = NotificationManagerCompat.from(context)
        var count = 0
        for (c in fresh) {
            val text = cardText(c.card) ?: continue
            val n = NotificationCompat.Builder(context,CHANNEL).setSmallIcon(R.drawable.ic_stat_wang)
                .setContentTitle(c.title).setContentText(text).setAutoCancel(true)
                .apply { if (tap != null) setContentIntent(tap) }.build()
            try { compat.notify(c.alertId,0,n); count++ } catch (_: SecurityException) {}
        }
        return count
    }
}
