package com.example.wristai

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.json.JSONObject

/**
 * 來電推播（App 關掉也響）：大D的主機在有人打來、而我的 App 不在前面時，送一則 FCM 高優先資料訊息
 * → [TalkPushService] 叫醒 App → [onRing] 交給系統通話（[TalkTelecom.incoming]，鎖定畫面、藍牙都能接）
 * → 開始上線回報（對方取消、響到時間 → 系統那通結束）。
 *
 * Firebase 專案設定在 repo 根目錄的 firebase.properties（不進 git）；沒有 → [enabled] 是 false，什麼都不做。
 * 主機要有 push/fcm.json（服務帳號）才會送。
 */
object TalkPush {
    private const val TAG = "TalkPush"
    @Volatile private var sentThisRun = ""

    val enabled get() = BuildConfig.FCM_APP_ID.isNotBlank() && BuildConfig.FCM_PROJECT_ID.isNotBlank()

    /**
     * 推播裡的傳送者。FCM 不接受 data 裡叫 "from" 的欄位（整則回 400），主機 2026-12-08 起改叫 "sender"；
     * 舊主機還是 "from"（那時 FCM 根本送不到，留著只是保險）。
     */
    fun sender(data: Map<String, String>): String? = data["sender"] ?: data["from"]

    /** App 一啟動就叫（[WristAiApp]）：被推播叫醒時 Firebase 也要先準備好。 */
    fun init(c: Context) {
        if (!enabled) return
        runCatching {
            if (FirebaseApp.getApps(c).isEmpty()) {
                FirebaseApp.initializeApp(c, FirebaseOptions.Builder()
                    .setApplicationId(BuildConfig.FCM_APP_ID)
                    .setApiKey(BuildConfig.FCM_API_KEY)
                    .setProjectId(BuildConfig.FCM_PROJECT_ID)
                    .setGcmSenderId(BuildConfig.FCM_SENDER_ID)
                    .build())
            }
        }.onFailure { Log.w(TAG, "init: ${it.message}") }
    }

    /** 拿推播 token 登記到每台有身分的主機（上線回報開始時叫；每次啟動一次）。 */
    fun register(c: Context, force: Boolean = false) {
        if (!enabled) return
        val ctx = c.applicationContext
        init(ctx)
        runCatching {
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { t -> Thread { upload(ctx, t, force) }.start() }
                .addOnFailureListener { Log.w(TAG, "token: ${it.message}") }
        }.onFailure { Log.w(TAG, "register: ${it.message}") }
    }

    /** 換了新 token（Firebase 叫）或第一次：送到主機。 */
    internal fun upload(ctx: Context, token: String, force: Boolean = false) {
        val bases = TalkStore.bases(ctx)
        val sig = token + "|" + bases.sorted().joinToString(",")
        if (!force && sig == sentThisRun) return
        var ok = true
        for (b in bases) {
            val id = TalkStore.identity(ctx, b) ?: continue
            val res = runCatching {
                RemoteTalk.http("POST", "$b/v1/talk/push", JSONObject().put("platform", "fcm").put("token", token).put("env", "prod")
                    .put("chat", true).put("photo", true),
                    contactToken = id.token, readMs = 10_000)
            }.getOrNull()
            Log.i(TAG, "register on host: ${res?.first}")
            if (res?.first != 200) ok = false   // 舊主機沒有這個功能（404）也算，下次啟動再試
        }
        if (ok) sentThisRun = sig
    }

    /**
     * 主機推來的來電（[data] 是 talk.py `_ring_push` 的內容）。我在通話中就不打擾（上線回報照舊會列在來電裡）。
     * 回傳 true = 交給系統了。
     */
    fun onRing(c: Context, data: Map<String, String>): Boolean {
        if (data["t"] != "ring") return false
        val ctx = c.applicationContext
        val me = data["me"].orEmpty()
        val base = TalkStore.bases(ctx).firstOrNull { TalkStore.identity(ctx, it)?.id == me }
        if (base == null) { Log.w(TAG, "ring for unknown identity"); return false }
        val room = data["room"].orEmpty()
        if (room.isBlank()) return false
        // 先開始上線回報（載入好友、聊天；之後對方取消、響到時間會把系統那通結束）
        RemoteTalk.startPresence(ctx)
        if (RemoteTalk.state.value.connected) return false
        val call = RemoteTalk.Call(base, room, data["code"].orEmpty(), sender(data).orEmpty(), data["name"].orEmpty(),
            data["lang"].orEmpty(), live = true, at = ((data["at"]?.toDoubleOrNull() ?: 0.0) * 1000).toLong(),
            gname = data["gname"]?.ifBlank { null })
        Log.i(TAG, "ring pushed: room=$room group=${call.gname != null}")
        TalkTelecom.incoming(ctx, call)
        return true
    }
}

/** FCM 的接收端（AndroidManifest 有登記）。 */
class TalkPushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        Thread { TalkPush.upload(applicationContext, token, force = true) }.start()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        when (message.data["t"]) {
            "ring" -> TalkPush.onRing(applicationContext, message.data)
            "chat" -> TalkMessageNotice.onPush(applicationContext, message.data)
            "group_invite" -> TalkMessageNotice.onGroupInvite(applicationContext, message.data)
            "photo_wake" -> {
                TalkMessageNotice.onPhotoOffer(applicationContext, message.data)
                TalkMessageNotice.onPhotoWake(applicationContext, message.data)
                if (TalkMessageNotice.autoReceive(applicationContext)) IncomingPhotoWorker.enqueue(applicationContext, message.data)
            }
            "photo_request" -> IncomingPhotoWorker.onPhotoRequest(applicationContext, message.data)
            // 直連不通時照片加密後放在主機：跟 photo_wake 一樣通知，允許自動接收就叫醒去取（取的是密文，手機自己解）
            "photo_relay" -> {
                TalkMessageNotice.onPhotoOffer(applicationContext, message.data)
                if (TalkMessageNotice.autoReceive(applicationContext)) IncomingPhotoWorker.enqueue(applicationContext, message.data)
            }
        }
    }
}
