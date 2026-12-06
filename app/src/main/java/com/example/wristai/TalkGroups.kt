package com.example.wristai

import android.content.Context
import android.util.Log
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.ChatPlatform
import com.example.voiceai.talkcore.ChatState
import com.example.voiceai.talkcore.ChatStore
import com.example.voiceai.talkcore.LangRules
import com.example.voiceai.talkcore.TalkText
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import com.example.voiceai.talkcore.TalkGroup as Group
import com.example.voiceai.talkcore.TalkInvite as Invite

/**
 * 遠距對話的群組與一對一聊天（Android 這邊）。
 * **邏輯都在共用程式庫 talkcore 的 [ChatStore]**（清單、未讀、邀請、長輪詢、同步、送訊息、管理；iOS 用同一份）。
 * 這裡只有 Android 的部分（[AndroidChat]）：通話身分、HTTP、檔案、已讀記號、ML Kit 偵測與翻譯；
 * 加上畫面用的 StateFlow 和「正在看哪個聊天室」（[chat]）。
 */
object TalkGroups {
    private const val TAG = "TalkGroups"

    /** 內建貼圖（跟 iOS 同一套，在 talkcore）。 */
    val STICKERS = ChatStore.STICKERS

    @Volatile private var app: Context? = null
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Android 提供給共用程式的東西。 */
    private object AndroidChat : ChatPlatform {
        private fun c() = app ?: error("TalkGroups.load not called")
        private fun prefs() = c().getSharedPreferences("talk_groups", 0)
        private fun file(k: String) = File(File(c().filesDir, "talk_groups").apply { mkdirs() }, k.hashCode().toUInt().toString(16) + ".json")

        override fun bases() = TalkStore.bases(c())
        override fun token(base: String) = TalkStore.identity(c(), base)?.token
        override fun myId(base: String) = TalkStore.identity(c(), base)?.id
        override fun myName() = c().getSharedPreferences("wristai_settings", 0).getString("talk_name", null) ?: android.os.Build.MODEL.take(20)
        override fun mySpeak() = Settings.translateSource(c())
        override fun codeOf(lang: String) = TranslateLangs.mlkitOf(lang)

        override fun http(method: String, url: String, body: String?, token: String, readMs: Int, done: (Int, String) -> Unit) {
            io.launch {
                runCatching { RemoteTalk.http(method, url, body?.let { JSONObject(it) }, contactToken = token, readMs = readMs) }
                    .onSuccess { (code, j) -> done(code, j.toString()) }
                    .onFailure { done(-1, it.message ?: "連線失敗".tr) }
            }
        }

        override fun readMsgs(key: String) = runCatching { file(key).takeIf { it.exists() }?.readText() }.getOrNull()
        override fun writeMsgs(key: String, text: String) { runCatching { file(key).writeText(text) } }
        override fun deleteMsgs(key: String) { file(key).delete() }
        // 聊天室清單也存在手機（沒網路、主機一時連不上也看得到聊天室）
        private fun listFile() = File(File(c().filesDir, "talk_groups").apply { mkdirs() }, "groups.json")
        override fun readGroups() = runCatching { listFile().takeIf { it.exists() }?.readText() }.getOrNull()
        override fun writeGroups(text: String) { runCatching { listFile().writeText(text) } }
        override fun readMarks() = prefs().all.filterKeys { it.startsWith("read:") }.mapNotNull { (k, v) -> (v as? Int)?.let { k.removePrefix("read:") to it } }.toMap()
        override fun saveReadMark(key: String, seq: Int) { prefs().edit().putInt("read:$key", seq).apply() }

        override fun detect(text: String, done: (String?) -> Unit) {
            io.launch {
                val tag = runCatching {
                    val id = LanguageIdentification.getClient()
                    try { id.identifyLanguage(text).await() } finally { id.close() }
                }.getOrNull()
                done(LangRules.cleanDetected(tag)?.let { TranslateLanguage.fromLanguageTag(it) })
            }
        }

        override fun translate(text: String, src: String, done: (String?) -> Unit) {
            io.launch {
                val c = c()
                val dst = TranslateLangs.mlkitOf(Settings.translateSource(c)) ?: "zh"
                val out = runCatching {
                    val t = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(dst).build())
                    try {
                        t.downloadModelIfNeeded(DownloadConditions.Builder().apply { if (Settings.translateModelsWifiOnly(c)) requireWifi() }.build()).await()
                        val r = t.translate(text).await()
                        TranslateFixes.apply(c, if (dst == "zh") TraditionalChinese.convert(r) else r, dst)
                    } finally { t.close() }
                }.getOrNull()
                done(out)
            }
        }

        override fun log(message: String) { Log.d(TAG, message) }
    }

    private val store = ChatStore(AndroidChat, TalkText { key, args -> if (args.isEmpty()) key.tr else key.trf(*args) })

    // ---------- 畫面用的狀態 ----------
    val state: StateFlow<ChatState> = store.state
    private fun <T> part(f: (ChatState) -> T): StateFlow<T> = store.state.map(f).stateIn(io, SharingStarted.Eagerly, f(store.state.value))
    val groups = part { it.groups }
    val msgs = part { it.msgs }
    val latest = part { it.latest }
    val read = part { it.read }
    val invites = part { it.invites }
    /** 正在看的聊天室（群組或一對一；key = base|gid）。對話頁整頁顯示它。 */
    val chat = MutableStateFlow<String?>(null)

    fun key(base: String, gid: String) = "$base|$gid"
    fun key(g: Group) = g.key
    fun unread(g: Group) = store.state.value.unread(g)
    fun totalUnread() = store.state.value.totalUnread()
    fun dmWith(k: TalkStore.Contact) = store.state.value.dmWith(k.base, k.id)
    fun myId(c: Context, base: String) = TalkStore.identity(c, base)?.id

    // ---------- 交給共用程式 ----------
    fun load(c: Context) { app = c.applicationContext; store.load() }
    suspend fun refresh(c: Context) { load(c); store.refresh() }
    suspend fun sync(c: Context) { load(c); store.sync() }
    internal fun onPresence(c: Context, base: String, j: JSONObject) { load(c); store.onPresence(base, j.toString()) }
    fun open(c: Context, g: Group) { load(c); store.open(g) }
    fun close() = store.close()

    /** 送出（kind = text／sticker／location，跟主機的格式一樣）。 */
    suspend fun send(c: Context, g: Group, body: JSONObject) {
        load(c)
        when (body.optString("kind")) {
            "text" -> store.sendText(g, body.optString("text"))
            "sticker" -> store.sendSticker(g, body.optString("sticker").removePrefix("e:"))
            "location" -> store.sendLocation(g, body.optDouble("lat"), body.optDouble("lon"), body.optInt("acc"), body.optString("place").ifBlank { null })
        }
    }

    /** 視訊邀請：對方的對話裡出現一則「邀請視訊」並跳通知。 */
    suspend fun sendVideoInvite(c: Context, g: Group) { load(c); store.sendVideoInvite(g) }

    internal suspend fun sendQueued(c: Context, g: Group, item: ChatMessageOutbox.Entry): Int {
        load(c)
        return store.sendQueued(g, item.kind, item.content, item.id)
    }

    internal suspend fun recall(c: Context, g: Group, seq: Int? = null, photo: String? = null) {
        load(c)
        store.recall(g, seq, photo)
    }

    /** 通話中打字的那句標什麼語言（共用的規則）。 */
    suspend fun sendLang(c: Context, text: String): String { load(c); return store.sendLang(text) }

    suspend fun create(c: Context, base: String, name: String, members: List<String>): Group { load(c); return store.create(base, name, members) }

    /** 接受／拒絕群組邀請；接受了就打開聊天室。 */
    suspend fun answer(c: Context, inv: Invite, accept: Boolean) { load(c); store.answer(inv, accept)?.let { chat.value = it.key } }

    /** 跟好友一對一聊天：主機給同一對好友固定一間，打開它。 */
    suspend fun openDm(c: Context, k: TalkStore.Contact) { load(c); chat.value = store.openDm(k.base, k.id).key }

    suspend fun add(c: Context, g: Group, members: List<String>) { load(c); store.add(g, members) }
    suspend fun remove(c: Context, g: Group, member: String) { load(c); store.remove(g, member) }
    suspend fun rename(c: Context, g: Group, name: String) { load(c); store.rename(g, name) }

    suspend fun leave(c: Context, g: Group) {
        load(c); store.leave(g)
        if (chat.value == g.key) chat.value = null
    }

    /** 群組通話：開房並讓其他人都響（回傳主機的回應，進房用）。 */
    suspend fun startCall(c: Context, g: Group): JSONObject = withContext(Dispatchers.IO) { load(c); JSONObject(store.startCall(g)) }
}
