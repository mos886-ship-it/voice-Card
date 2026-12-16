package com.example.wristai.ui

import android.content.Context
import android.util.Log
import com.example.voiceai.talkcore.V2Store
import com.example.voiceai.talkcore.V2Watch
import com.example.voiceai.talkcore.V2Workspace
import com.example.voiceai.talkcore.WatchDigest
import com.example.voiceai.talkcore.applyWatch
import com.example.voiceai.talkcore.watchDigest
import com.example.wristai.BuildConfig
import com.example.wristai.WatchNotifier

/**
 * 手錶版大D（手機端，V2 模擬版）：工作區一變就把摘要推給手錶；收到手錶的動作（投票、出席、報平安）套到同一個模擬工作區，
 * 存檔後再推一次。規則都在 talkcore（V2Watch.kt），這裡只做存取與傳送。
 * 記在 SharedPreferences「v2-watch」：storage＝摘要來自哪個模擬工作區（動作套回這裡），last＝上次推的內容（同樣的不重送），
 * pending＝待處理數（「我的裝置」卡顯示）。
 */
internal object V2WatchLink {
    private const val TAG = "V2WatchLink"
    private const val PREFS = "v2-watch"
    private val simulation get() = BuildConfig.APPLICATION_ID.endsWith(".simulation")

    fun digest(state: V2Workspace, actor: Int, now: Long): WatchDigest =
        state.watchDigest(actor, people.getOrElse(actor) { "#$actor" }, now, ::cardText,
            java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay())

    fun pending(context: Context) = context.getSharedPreferences(PREFS, 0).getInt("pending", 0)

    /** 摘要有變才推。回傳這次有沒有推（測試用）。 */
    fun push(context: Context, storage: String, state: V2Workspace, actor: Int, now: Long, force: Boolean = false): Boolean {
        if (!simulation) return false
        val d = digest(state, actor, now)
        val p = context.getSharedPreferences(PREFS, 0)
        val key = storage + "|" + V2Watch.encode(d.copy(at = 0))                                 // 時間不算變化
        if (!force && p.getString("last", null) == key) return false
        p.edit().putString("last", key).putString("storage", storage).putInt("pending", d.pending).apply()
        WatchNotifier.broadcastV2(context, V2Watch.PATH_DIGEST, V2Watch.encode(d))
        return true
    }

    private fun store(context: Context): Pair<String, V2Store>? {
        val storage = context.getSharedPreferences(PREFS, 0).getString("storage", null) ?: return null
        val prefs = context.getSharedPreferences(storage, 0)
        return storage to V2Store({ prefs.getString("workspace", null) }, { prefs.edit().putString("workspace", it).commit() })
    }
    private fun actor(context: Context, storage: String) = context.getSharedPreferences(storage, 0).getInt("actor", 1)

    /** 手錶（或手機通知上的按鈕）送來的動作：套用、存檔、再推。不合規則（例如已經結束、身分換了）只重推最新摘要。 */
    fun handle(context: Context, payload: String): Boolean {
        if (!simulation) return false
        val (storage, store) = store(context) ?: return false
        val actor = actor(context, storage)
        val now = System.currentTimeMillis()
        val ok = runCatching {
            val request = V2Watch.decodeRequest(payload)
            val base = store.load()
            store.save(base, base.applyWatch(actor, request, now))
        }.onFailure { Log.w(TAG, "watch action refused: ${it.message}") }.isSuccess
        runCatching { push(context, storage, store.load(), actor, now, force = true) }
        return ok
    }

    /** 手錶打開時要摘要。 */
    fun ask(context: Context) {
        if (!simulation) return
        val (storage, store) = store(context) ?: return
        runCatching { push(context, storage, store.load(), actor(context, storage), System.currentTimeMillis(), force = true) }
    }
}
