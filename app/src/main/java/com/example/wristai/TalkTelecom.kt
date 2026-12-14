package com.example.wristai

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.CallAudioState
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.example.voiceai.shared.tr
import java.util.concurrent.ConcurrentHashMap

/**
 * 遠距對話走 Android 的通話架構（Telecom，自行管理的 ConnectionService）：系統把大D的通話當成真正的通話。
 * - 藍牙耳機、車上免持的接聽／掛斷鍵有用；一般電話打進來時大D的通話會被保留，講完再回來；鎖定畫面像一般來電。
 * - 撥出：主機開好房後 [outgoing]；對方加入 → [active]；結束 → [ended]。
 * - 來電：上線回報看到新的來電 → [incoming]（系統叫 [TalkConnection.onShowIncomingCallUi] 時，App 在背景就發全螢幕來電通知）；
 *   來電取消、響到時間 → [ringStopped]。接聽、拒接、掛斷不管從哪裡按（通知、藍牙、App 畫面）都走 RemoteTalk。
 * 手機不支援（或註冊失敗）就照舊，不影響通話。
 */
object TalkTelecom {
    private const val TAG = "TalkTelecom"
    private const val SCHEME = "dylan"
    private const val NOTIF_ID = 4820
    const val EXTRA_ROOM = "talk_room"
    const val EXTRA_NAME = "talk_name"
    const val ACTION_DECLINE = "com.example.wristai.TALK_DECLINE"
    const val ACTION_ANSWER = "com.example.wristai.TALK_ANSWER"

    @Volatile private var app: Context? = null
    @Volatile var enabled = false
        private set
    /** room → 系統裡的那通。 */
    internal val conns = ConcurrentHashMap<String, TalkConnection>()

    private fun tm(c: Context) = c.getSystemService(TelecomManager::class.java)
    fun handle(c: Context) = PhoneAccountHandle(ComponentName(c, TalkConnectionService::class.java), "dylan_talk")

    /** 註冊大D的通話帳號（自行管理；不會出現在撥號 App）。 */
    fun register(c: Context) {
        val ctx = c.applicationContext
        app = ctx
        if (enabled) return
        runCatching {
            tm(ctx).registerPhoneAccount(PhoneAccount.builder(handle(ctx), "大D".tr)
                .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
                .addSupportedUriScheme(SCHEME)
                .build())
            enabled = true
        }.onFailure { Log.w(TAG, "register failed: ${it.message}") }
    }

    private fun uri(room: String) = Uri.fromParts(SCHEME, room, null)

    /** 撥出去了（主機開好房）：告訴系統有一通撥出的通話。 */
    fun outgoing(c: Context, room: String, name: String) {
        register(c)
        if (!enabled || conns.containsKey(room)) return
        val ctx = c.applicationContext
        runCatching {
            if (!tm(ctx).isOutgoingCallPermitted(handle(ctx))) { Log.i(TAG, "outgoing not permitted now"); return }
            tm(ctx).placeCall(uri(room), Bundle().apply {
                putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle(ctx))
                putBundle(TelecomManager.EXTRA_OUTGOING_CALL_EXTRAS, Bundle().apply { putString(EXTRA_ROOM, room); putString(EXTRA_NAME, name) })
            })
        }.onFailure { Log.w(TAG, "placeCall: ${it.message}") }
    }

    /** 新的來電：交給系統（系統決定能不能響，例如正在講一般電話時）。 */
    fun incoming(c: Context, call: RemoteTalk.Call) {
        register(c)
        if (!enabled || conns.containsKey(call.room)) return
        val ctx = c.applicationContext
        runCatching {
            if (!tm(ctx).isIncomingCallPermitted(handle(ctx))) { Log.i(TAG, "incoming not permitted now"); return }
            conns[call.room] = TalkConnection(ctx, call.room, call.gname ?: call.name, incoming = true).also { it.pendingCall = call }
            tm(ctx).addNewIncomingCall(handle(ctx), Bundle().apply {
                putBundle(TelecomManager.EXTRA_INCOMING_CALL_EXTRAS, Bundle().apply { putString(EXTRA_ROOM, call.room); putString(EXTRA_NAME, call.gname ?: call.name) })
            })
        }.onFailure { conns.remove(call.room); Log.w(TAG, "addNewIncomingCall: ${it.message}") }
    }

    /** 接通了（對方加入、或我接聽了）。 */
    fun active(room: String) { conns[room]?.let { if (it.state != Connection.STATE_ACTIVE) it.setActive() }; cancelNotice() }

    /** 保留後繼續（App 裡按的）。 */
    /**
     * 擴音開關（V2 通話頁）：系統通話連線在就請系統換（擴音／聽筒或耳機），不然直接設通話用的輸出。
     * 回傳有沒有換成。
     */
    fun speaker(ctx: Context, room: String?, on: Boolean): Boolean {
        val conn = room?.let { conns[it] }
        if (conn != null) {
            // 剛離開視訊時，系統會把聲音還原回聽筒、蓋掉這次的設定（Fold5 實測）→ 沒換成就再設，最多 3 次
            val want = if (on) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE
            fun ok() = conn.callAudioState?.route?.let { if (on) it == CallAudioState.ROUTE_SPEAKER else it != CallAudioState.ROUTE_SPEAKER } ?: false
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            fun attempt(n: Int) {
                if (conns[room] !== conn || n > 3) return
                if (n > 0 && ok()) return
                @Suppress("DEPRECATION") conn.setAudioRoute(want)
                main.postDelayed({ attempt(n + 1) }, 700)
            }
            main.post { attempt(0) }
            return true
        }
        val am = ctx.getSystemService(android.media.AudioManager::class.java) ?: return false
        return runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                val want = am.availableCommunicationDevices.firstOrNull {
                    if (on) it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    else it.type != android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                } ?: return@runCatching false
                am.setCommunicationDevice(want)
            } else { @Suppress("DEPRECATION") run { am.isSpeakerphoneOn = on }; true }
        }.getOrDefault(false)
    }

    fun unhold(room: String) { conns[room]?.let { if (it.state == Connection.STATE_HOLDING) it.setActive() } }

    /** 響著的來電沒了（對方取消、響到時間）。 */
    fun ringStopped(room: String) {
        val conn = conns[room] ?: return
        if (conn.state == Connection.STATE_RINGING) conn.finish(DisconnectCause(DisconnectCause.MISSED))
        cancelNotice()
    }

    /** 通話結束（[reason] 是主機給的：declined／hangup／cancel／no_answer）。 */
    fun ended(room: String?, reason: String?) {
        cancelNotice()
        val conn = room?.let { conns[it] } ?: return
        conn.finish(DisconnectCause(when (reason) {
            "declined" -> DisconnectCause.REJECTED
            "hangup" -> DisconnectCause.REMOTE
            "no_answer" -> DisconnectCause.MISSED
            "cancel" -> DisconnectCause.CANCELED
            else -> DisconnectCause.LOCAL
        }))
    }

    // ---------- 來電通知（App 在背景、鎖定畫面） ----------
    internal fun showIncomingNotice(ctx: Context, room: String, name: String) {
        if (MainActivity.isVisible) return   // App 開著：對話頁有來電畫面
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val channel = TalkNotificationSounds.channel(ctx, TalkSound.CALL)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val full = PendingIntent.getActivity(ctx, 10, Intent(ctx, MainActivity::class.java).putExtra("route", "tab:talk")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)
        val answer = PendingIntent.getActivity(ctx, 11, Intent(ctx, MainActivity::class.java).setAction(ACTION_ANSWER).putExtra(EXTRA_ROOM, room)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)
        val decline = PendingIntent.getBroadcast(ctx, 12, Intent(ctx, TalkCallReceiver::class.java).setAction(ACTION_DECLINE).putExtra(EXTRA_ROOM, room), flags)
        val person = Person.Builder().setName(name).setImportant(true).build()
        val n: Notification = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setContentTitle(name).setContentText("遠距對話來電".tr)
            .setCategory(NotificationCompat.CATEGORY_CALL).setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true).setAutoCancel(false)
            .setFullScreenIntent(full, true).setContentIntent(full)
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(person, decline, answer))
            .build()
        runCatching { nm.notify(NOTIF_ID, n) }.onFailure { Log.w(TAG, "notify: ${it.message}") }
    }

    fun cancelNotice() { app?.let { runCatching { it.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID) } } }

    /** 接聽（來電通知、藍牙鍵、系統）：找到那通來電交給 RemoteTalk。 */
    internal fun answer(ctx: Context, room: String): Boolean {
        cancelNotice()
        val call = RemoteTalk.calls.value.firstOrNull { it.room == room } ?: conns[room]?.pendingCall ?: return false
        // V2（模擬版首頁就是 V2）：接起來後開 V2 的通話頁，不是舊版通話頁
        if (V2RealCall.claimsAnswers(ctx)) { V2RealCall.answerFromSystem(ctx, call); return true }
        RemoteTalk.answer(ctx, call)
        return false
    }

    /** 拒接（來電通知、藍牙、系統）。 */
    internal fun decline(ctx: Context, room: String) {
        cancelNotice()
        val call = RemoteTalk.calls.value.firstOrNull { it.room == room } ?: conns[room]?.pendingCall
        if (call != null) RemoteTalk.dismiss(ctx, call, decline = true)
        conns[room]?.finish(DisconnectCause(DisconnectCause.REJECTED))
    }
}

/** 系統裡的一通大D通話。 */
class TalkConnection(private val ctx: Context, val room: String, name: String, val incoming: Boolean) : Connection() {
    /** 來電：還沒接的那通（接聽要用）。 */
    @Volatile var pendingCall: RemoteTalk.Call? = null

    init {
        connectionProperties = PROPERTY_SELF_MANAGED
        connectionCapabilities = CAPABILITY_HOLD or CAPABILITY_SUPPORT_HOLD or CAPABILITY_MUTE
        audioModeIsVoip = true
        setAddress(Uri.fromParts("dylan", room, null), TelecomManager.PRESENTATION_ALLOWED)
        setCallerDisplayName(name, TelecomManager.PRESENTATION_ALLOWED)
    }

    fun finish(cause: DisconnectCause) {
        if (state == STATE_DISCONNECTED) return
        setDisconnected(cause)
        destroy()
        TalkTelecom.conns.remove(room)
    }

    override fun onShowIncomingCallUi() { TalkTelecom.showIncomingNotice(ctx, room, callerDisplayName?.toString() ?: "") }
    override fun onAnswer() { TalkTelecom.answer(ctx, room) }
    override fun onAnswer(videoState: Int) = onAnswer()
    override fun onReject() { TalkTelecom.decline(ctx, room) }
    override fun onDisconnect() {
        // 從系統掛斷（藍牙鍵、車上、通知）
        if (RemoteTalk.state.value.room == room && RemoteTalk.state.value.connected) RemoteTalk.leave()
        finish(DisconnectCause(DisconnectCause.LOCAL))
    }
    override fun onAbort() = onDisconnect()
    /** 一般電話打進來，系統把大D這通保留：停麥克風、先不播；回來再繼續。 */
    override fun onHold() { setOnHold(); RemoteTalk.setHeld(true) }
    override fun onUnhold() { setActive(); RemoteTalk.setHeld(false) }
    @Deprecated("API 34 改用 CallEndpoint；這裡只記錄")
    override fun onCallAudioStateChanged(state: CallAudioState?) { Log.d("TalkTelecom", "audio route ${state?.route}") }
}

/** Telecom 用的服務：系統要建立撥出、來電的那通時叫這裡。 */
class TalkConnectionService : ConnectionService() {
    override fun onCreateOutgoingConnection(account: PhoneAccountHandle?, request: ConnectionRequest): Connection {
        val ex = request.extras
        val room = ex?.getString(TalkTelecom.EXTRA_ROOM) ?: request.address?.schemeSpecificPart ?: ""
        val c = TalkConnection(applicationContext, room, ex?.getString(TalkTelecom.EXTRA_NAME) ?: "", incoming = false)
        c.setDialing()
        TalkTelecom.conns[room] = c
        // 對方在系統建好這通之前就接了
        if (RemoteTalk.state.value.room == room && RemoteTalk.state.value.members.size > 1) c.setActive()
        return c
    }

    override fun onCreateIncomingConnection(account: PhoneAccountHandle?, request: ConnectionRequest): Connection {
        val ex = request.extras?.getBundle(TelecomManager.EXTRA_INCOMING_CALL_EXTRAS) ?: request.extras
        val room = ex?.getString(TalkTelecom.EXTRA_ROOM) ?: ""
        val c = TalkTelecom.conns[room] ?: TalkConnection(applicationContext, room, ex?.getString(TalkTelecom.EXTRA_NAME) ?: "", incoming = true)
        c.setRinging()
        TalkTelecom.conns[room] = c
        return c
    }

    override fun onCreateOutgoingConnectionFailed(account: PhoneAccountHandle?, request: ConnectionRequest?) {
        Log.w("TalkTelecom", "outgoing connection failed (system busy?)")
    }

    override fun onCreateIncomingConnectionFailed(account: PhoneAccountHandle?, request: ConnectionRequest?) {
        val room = request?.extras?.getBundle(TelecomManager.EXTRA_INCOMING_CALL_EXTRAS)?.getString(TalkTelecom.EXTRA_ROOM)
        room?.let { TalkTelecom.conns.remove(it) }
        Log.w("TalkTelecom", "incoming connection failed (e.g. in a phone call)")
    }
}

/** 來電通知的「拒接」。 */
class TalkCallReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == TalkTelecom.ACTION_DECLINE) i.getStringExtra(TalkTelecom.EXTRA_ROOM)?.let { TalkTelecom.decline(c.applicationContext, it) }
    }
}
