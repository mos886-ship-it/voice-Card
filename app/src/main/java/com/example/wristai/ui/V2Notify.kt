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
import com.example.voiceai.talkcore.V2Vote
import com.example.voiceai.talkcore.V2Watch
import com.example.voiceai.talkcore.WatchAction
import com.example.voiceai.talkcore.WatchLevel
import com.example.voiceai.talkcore.WatchRequest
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
    /** 一般活動提醒：只進通知中心、不震動（手錶上同樣安靜）。 */
    const val CHANNEL = "v2-quiet"
    /** 家人平安、活動集合、輪到你：會震動（手機推播自動同步到手錶，錶上也震）。分級規則在 talkcore V2Watch.level。 */
    const val CHANNEL_BUZZ = "v2-buzz"

    /** 回傳這次發出的通知數。沒有通知權限時不記為已發，等拿到權限再發。 */
    /** 兩個頻道（震動／不震動）：先建好，使用者可在系統設定裡各自調整。 */
    fun channels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"活動提醒（不震動）".tr,NotificationManager.IMPORTANCE_LOW)
            .apply { enableVibration(false) })
        manager.createNotificationChannel(NotificationChannel(CHANNEL_BUZZ,"家人平安與集合（震動）".tr,NotificationManager.IMPORTANCE_HIGH)
            .apply { enableVibration(true) })
    }

    fun post(context: Context, prefs: SharedPreferences, state: V2Workspace, actor: Int, now: Long): Int {
        channels(context)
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
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val tap = open?.let { PendingIntent.getActivity(context,0,it,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        val compat = NotificationManagerCompat.from(context)
        var count = 0
        val todo = V2WatchLink.digest(state,actor,now).items.filter { !it.done }.associateBy { it.id }   // 通知上可直接按的（跟手錶同一份）
        for (c in fresh) {
            val text = cardText(c.card) ?: continue
            val buzz = V2Watch.level(c.card) == WatchLevel.BUZZ
            val n = NotificationCompat.Builder(context,if (buzz) CHANNEL_BUZZ else CHANNEL).setSmallIcon(R.drawable.ic_stat_d)
                .setContentTitle(c.title).setContentText(text).setAutoCancel(true)
                .setPriority(if (buzz) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW)
                .apply {
                    if (tap != null) setContentIntent(tap)
                    // 家人平安：通知上直接「報平安」（同步到手錶的通知也有這個鈕）
                    if (c.card.module == "safety" && c.event == null)
                        addAction(0,"報平安".tr,V2WatchActionReceiver.intent(context,WatchRequest(actor,WatchAction.Safe(c.group)),c.alertId))
                    // 活動：還沒投 →「參加／不參加」；已成團還沒確認 →「出席」
                    c.event?.let { e ->
                        if (todo.containsKey("vote:$e")) {
                            addAction(0,"參加".tr,V2WatchActionReceiver.intent(context,WatchRequest(actor,WatchAction.Vote(e,V2Vote.YES)),c.alertId,"yes"))
                            addAction(0,"不參加".tr,V2WatchActionReceiver.intent(context,WatchRequest(actor,WatchAction.Vote(e,V2Vote.NO)),c.alertId,"no"))
                        } else if (todo.containsKey("attend:$e"))
                            addAction(0,"出席".tr,V2WatchActionReceiver.intent(context,WatchRequest(actor,WatchAction.Attend(e,true)),c.alertId))
                    }
                }.build()
            try { compat.notify(c.alertId,0,n); count++ } catch (_: SecurityException) {}
        }
        return count
    }
}

/** 通知上的「報平安」等按鈕：在背景套用（規則同手錶動作），處理完收掉那則通知。 */
class V2WatchActionReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: android.content.Intent) {
        val payload = intent.getStringExtra(EXTRA) ?: return
        val pending = goAsync()
        Thread {
            try {
                V2WatchLink.handle(context,payload)
                intent.getStringExtra(TAG)?.let { NotificationManagerCompat.from(context).cancel(it,0) }
            } finally { pending.finish() }
        }.start()
    }
    companion object {
        private const val EXTRA = "request"
        private const val TAG = "tag"
        fun intent(context: Context, request: WatchRequest, tag: String, which: String = ""): PendingIntent =
            PendingIntent.getBroadcast(context,(tag+which).hashCode(),
                android.content.Intent(context,V2WatchActionReceiver::class.java).putExtra(EXTRA,V2Watch.encode(request)).putExtra(TAG,tag),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
