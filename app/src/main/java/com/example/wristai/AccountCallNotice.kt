package com.example.wristai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.example.voiceai.shared.tr

/**
 * 帳號模式來電通知（S1 A26）：通知列／鎖定畫面都要看得到「誰打來、語音或視訊」，可接聽／拒接。
 * 鈴聲仍由 [Sounds] 播（自訂／專屬鈴聲）；這裡的頻道不帶聲音，避免雙重鈴聲。
 */
internal object AccountCallNotice {
    const val ACTION_ANSWER = "com.example.wristai.ACCT_CALL_ANSWER"
    const val ACTION_DECLINE = "com.example.wristai.ACCT_CALL_DECLINE"
    const val EXTRA_CID = "cid"
    private const val CHANNEL = "account_calls"
    private const val NOTIF_ID = 209

    fun showIncoming(ctx: Context, cid: String, fromName: String, video: Boolean) {
        val c = ctx.applicationContext
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) runCatching {
            val ch = NotificationChannel(CHANNEL, "帳號通話來電".tr, NotificationManager.IMPORTANCE_HIGH).apply {
                description = "大D 帳號模式的語音／視訊來電"
                setSound(null, null)          // 鈴聲由 Sounds 自己播（支援自訂／專屬鈴聲）
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(ch)
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(c, 20, Intent(c, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)
        val answer = PendingIntent.getActivity(c, 21, Intent(c, MainActivity::class.java).setAction(ACTION_ANSWER).putExtra(EXTRA_CID, cid)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)
        val decline = PendingIntent.getBroadcast(c, 22, Intent(c, AccountCallReceiver::class.java).setAction(ACTION_DECLINE).putExtra(EXTRA_CID, cid), flags)
        val name = fromName.ifBlank { "來電".tr }
        val person = Person.Builder().setName(name).setImportant(true).build()
        val kind = (if (video) "視訊通話" else "語音通話").tr + " · " + "來電".tr
        val b = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_d)
            .setContentTitle(name)
            .setContentText(kind)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true).setAutoCancel(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(open, true).setContentIntent(open)
        val styled = runCatching { b.setStyle(NotificationCompat.CallStyle.forIncomingCall(person, decline, answer)) }.isSuccess
        if (!styled) b.setStyle(NotificationCompat.BigTextStyle().bigText(kind))
        runCatching { nm.notify(NOTIF_ID, b.build()) }
    }

    fun cancel(ctx: Context) {
        runCatching { ctx.applicationContext.getSystemService(NotificationManager::class.java)?.cancel(NOTIF_ID) }
    }
}

/** 來電通知按「拒接」（不需開 App 畫面）。 */
class AccountCallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == AccountCallNotice.ACTION_DECLINE) {
            AccountCall.declineFromNotice(context, intent.getStringExtra(AccountCallNotice.EXTRA_CID))
        }
    }
}
