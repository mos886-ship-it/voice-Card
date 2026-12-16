package com.example.voiceai.talkcore

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.concurrent.Volatile
import kotlin.coroutines.resume

/**
 * 平台要提供的東西（Android、iOS 各寫一份，都很薄）：通話身分、網路、檔案、語言偵測與翻譯、我的設定。
 * 用回呼（callback）而不是 suspend，Swift 才好實作。
 */
interface ChatPlatform {
    /** 有通話身分的主機（base URL）。 */
    fun bases(): List<String>
    fun token(base: String): String?
    fun myId(base: String): String?
    /** 我在通話裡的名字、我說的語言（設定，例如 zh-TW）。 */
    fun myName(): String
    fun mySpeak(): String
    /** 說的語言設定 → 翻譯用的語言代碼（zh-TW → zh）；不支援 → null。 */
    fun codeOf(lang: String): String?
    /**
     * HTTP：[body] 是 JSON 字串（GET 是 null），帶 X-Contact-Token。完成時 done(狀態碼, 回應內容)；
     * 連不上（沒有狀態碼）→ done(-1, 錯誤說明)。
     */
    fun http(method: String, url: String, body: String?, token: String, readMs: Int, done: (Int, String) -> Unit)
    /** 這個聊天室（key = base|gid）存在手機上的聊天記錄（JSON 字串，[TalkProtocol.saveMsgs] 的格式）。 */
    fun readMsgs(key: String): String?
    fun writeMsgs(key: String, text: String)
    fun deleteMsgs(key: String)
    /** 已讀到第幾則（每個聊天室）。 */
    fun readMarks(): Map<String, Int>
    fun saveReadMark(key: String, seq: Int)
    /** 平台的語言偵測（Android ML Kit、iOS NaturalLanguage），結果要先過 [LangRules.cleanDetected]；不知道 → null。 */
    fun detect(text: String, done: (String?) -> Unit)
    /** 翻成我的語言（[src] = 原文代碼）；翻不了 → null。 */
    fun translate(text: String, src: String, done: (String?) -> Unit)
    fun log(message: String) {}
    /** 手機上存的聊天室清單（[TalkProtocol.saveGroups] 的格式），沒網路時清單也看得到；不存 → null（預設）。 */
    fun readGroups(): String? = null
    fun writeGroups(text: String) {}
}

/** 聊天的全部狀態（給畫面看）。key = base|gid。 */
data class ChatState(
    val groups: List<TalkGroup> = emptyList(),
    val msgs: Map<String, List<TalkMsg>> = emptyMap(),
    /** 主機上最新的序號（上線回報、清單）。 */
    val latest: Map<String, Int> = emptyMap(),
    /** 我看到哪一則。 */
    val read: Map<String, Int> = emptyMap(),
    val invites: List<TalkInvite> = emptyList(),
) {
    fun unread(g: TalkGroup) = ChatFormat.unread(g, latest[g.key], read[g.key])
    fun totalUnread() = groups.sumOf { unread(it) }
    fun lastMsg(g: TalkGroup) = msgs[g.key]?.lastOrNull()
    /** 跟這位好友的一對一聊天室（開過才有）。 */
    fun dmWith(base: String, friend: String) = groups.firstOrNull { it.dm && it.base == base && it.members.any { m -> m.id == friend } }
    fun group(key: String) = groups.firstOrNull { it.key == key }
}

/** 主機回錯誤（訊息已經是介面文字）。 */
open class ChatError(message: String) : Exception(message)
class ChatTransportError(message: String) : ChatError(message)

/**
 * 群組與一對一聊天（Android、iOS 共用）：清單、未讀、邀請、打開的聊天室長輪詢、沒打開的同步、送訊息、建立／邀請／移出／改名／退出、群組通話。
 * 別人的字用平台翻成我的語言；我的字記下偵測到的語言。狀態都在 [state]。
 */
class ChatStore(private val p: ChatPlatform, private val text: TalkText) {
    companion object {
        const val KEEP = 2000
        /** 有字、要翻譯的訊息種類（打字、語音轉文字）。 */
        private val TEXTY = setOf("text", "voice")
        val STICKERS = listOf("👍", "🙏", "❤️", "😂", "😊", "😮", "😢", "😡", "🎉", "👋", "🙇", "💪",
            "👌", "🤔", "😴", "🍜", "☕️", "🍻", "🎂", "🌹", "⭐️", "✅", "❌", "🆗")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(ChatState())
    val state: StateFlow<ChatState> = _state.asStateFlow()
    @Volatile private var openKey: String? = null
    private var pollJob: Job? = null

    /** Swift 用：狀態變了就叫 [onChange]（在背景執行緒；畫面要自己切回主執行緒）。回傳的東西 cancel() 就不再通知。 */
    fun watch(onChange: (ChatState) -> Unit): Job = scope.launch { state.collect { onChange(it) } }

    // ---------- HTTP ----------
    private suspend fun raw(method: String, url: String, body: String?, token: String, readMs: Int): Pair<Int, String> =
        suspendCancellableCoroutine { c: CancellableContinuation<Pair<Int, String>> ->
            p.http(method, url, body, token, readMs) { code, resp -> if (c.isActive) c.resume(code to resp) }
        }

    private fun errorOf(resp: String): String? =
        runCatching { (TalkProtocol.obj(resp)["error"] as? kotlinx.serialization.json.JsonPrimitive)?.content }.getOrNull()?.ifBlank { null }

    private suspend fun call(base: String, method: String, path: String, body: JsonObject? = null, readMs: Int = 15_000): String {
        val t = p.token(base) ?: throw ChatError(text.t("沒有通話身分"))
        val (code, resp) = raw(method, base + path, body?.toString(), t, readMs)
        if (code < 0) throw ChatTransportError(resp)
        val err = errorOf(resp)
        if (code == 404 && (err == null || err.equals("not found", true))) throw ChatError(text.t("大D的主機還沒有群組功能：請在 Mac 上重新部署大D的主機"))
        if (code != 200) throw ChatError(err ?: text.t("連線失敗（{0}）", code.toString()))
        return resp
    }

    private fun upsert(g: TalkGroup) {
        _state.update { s -> s.copy(groups = if (s.groups.any { it.key == g.key }) s.groups.map { if (it.key == g.key) g else it } else listOf(g) + s.groups) }
        saveGroups()
    }

    // ---------- 清單、未讀 ----------
    /** App 啟動：讀已讀記號、手機上存的聊天室清單。 */
    fun load() {
        val saved = p.readGroups()?.let { TalkProtocol.loadGroups(it) }.orEmpty()
        _state.update { s -> s.copy(read = p.readMarks(), groups = s.groups.ifEmpty { saved },
            latest = if (s.groups.isEmpty()) s.latest + saved.associate { it.key to maxOf(it.seq, s.latest[it.key] ?: 0) } else s.latest) }
    }

    private fun saveGroups() = p.writeGroups(TalkProtocol.saveGroups(_state.value.groups))

    /** 重新拿所有主機上的群組清單。 */
    @Throws(Exception::class)
    suspend fun refresh() {
        val all = mutableListOf<TalkGroup>()
        val failed = mutableSetOf<String>()
        for (b in p.bases()) {
            runCatching { call(b, "GET", "/v1/talk/groups") }.onSuccess { all += TalkProtocol.groups(b, it) }
                .onFailure { failed += b; p.log("groups $b: ${it.message}") }
        }
        _state.update { s ->
            // 連不上的主機：它的聊天室先留著（不要因為一時斷線整個不見）
            val keep = s.groups.filter { it.base in failed }
            s.copy(groups = (all + keep).sortedByDescending { s.latest[it.key] ?: it.seq },
                latest = s.latest + all.associate { it.key to maxOf(it.seq, s.latest[it.key] ?: 0) })
        }
        saveGroups()
    }

    /** 上線回報（[presence] = 主機回應的 JSON 字串）：邀請、最新序號；有沒看過的聊天室就重拿清單。 */
    fun onPresence(base: String, presence: String) {
        val o = runCatching { TalkProtocol.obj(presence) }.getOrNull() ?: return
        TalkProtocol.invites(base, o)?.let { mine ->
            _state.update { s -> (s.invites.filter { it.base != base } + mine).let { if (it == s.invites) s else s.copy(invites = it) } }
        }
        val seqs = TalkProtocol.groupSeqs(o)?.mapKeys { (gid, _) -> "$base|$gid" } ?: return
        var known: Set<String> = emptySet()
        _state.update { s ->
            known = s.groups.filter { it.base == base }.map { it.key }.toSet()
            s.copy(latest = s.latest.filterKeys { !it.startsWith("$base|") } + seqs)
        }
        if (seqs.keys != known) scope.launch { refresh() }
    }

    private fun markRead(k: String, seq: Int) {
        var changed = false
        _state.update { s -> if ((s.read[k] ?: 0) >= seq) s else { changed = true; s.copy(read = s.read + (k to seq)) } }
        if (changed) p.saveReadMark(k, seq)
    }

    // ---------- 聊天記錄 ----------
    private fun loadLocal(k: String) = p.readMsgs(k)?.let { TalkProtocol.loadMsgs(it) }.orEmpty()

    private fun save(k: String) { _state.value.msgs[k]?.let { p.writeMsgs(k, TalkProtocol.saveMsgs(it.takeLast(KEEP))) } }

    /** 手機上存的聊天記錄全部讀進來（清單要顯示最後一則）。 */
    fun loadAllLocal() {
        val missing = _state.value.groups.map { it.key }.filter { _state.value.msgs[it] == null }
        if (missing.isEmpty()) return
        val loaded = missing.associateWith { loadLocal(it) }
        _state.update { s -> s.copy(msgs = s.msgs + loaded.filterKeys { s.msgs[it] == null }) }
    }

    private fun merge(k: String, got: List<TalkMsg>): List<TalkMsg> {
        var merged: List<TalkMsg> = emptyList()
        _state.update { s -> merged = TalkProtocol.merge(s.msgs[k].orEmpty(), got, KEEP); s.copy(msgs = s.msgs + (k to merged)) }
        save(k)
        return merged
    }

    private fun setMsg(k: String, seq: Int, f: (TalkMsg) -> TalkMsg) {
        _state.update { s -> val l = s.msgs[k] ?: return@update s; s.copy(msgs = s.msgs + (k to l.map { if (it.seq == seq && it.kind in TEXTY) f(it) else it })) }
        save(k)
    }

    // ---------- 語言、翻譯 ----------
    private suspend fun detect(t: String): String? = suspendCancellableCoroutine { c -> p.detect(t) { if (c.isActive) c.resume(it) } }
    private suspend fun translateText(t: String, src: String): String? = suspendCancellableCoroutine { c -> p.translate(VietnameseTeencode.forTranslation(t, src), src) { if (c.isActive) c.resume(it) } }

    /** 這段字是什麼語言（平台偵測，偵測不出來看文字猜）。 */
    @Throws(Exception::class)
    suspend fun detectCode(t: String): String? = detect(t) ?: LangRules.scriptGuess(t)

    /** 送出去的這則標什麼語言（規則 [LangRules.sendLang]）。 */
    @Throws(Exception::class)
    suspend fun sendLang(t: String): String {
        if (TaigiChat.mandarinPivot(t) != null) return "nan-TW"
        val mine = p.mySpeak()
        return LangRules.sendLang(t, detect(t), mine, p.codeOf(mine))
    }

    /** 別人的字翻成我的語言（先記下原文語言）；我的字只記語言。 */
    private fun process(g: TalkGroup, k: String, m: TalkMsg) {
        val t = m.text ?: return
        if (m.kind !in TEXTY) return
        scope.launch {
            val mine = p.mySpeak()
            val isOwn = m.from == p.myId(g.base)
            val declaredTaigi = TaigiChat.isTaigi(m.lang)
            val pivot = TaigiChat.mandarinPivot(t)
            val src = if (declaredTaigi || pivot != null) "nan" else detectCode(t) ?: if (!isOwn) p.codeOf(m.lang) else null
            if (src == null) return@launch
            if (m.src != src) setMsg(k, m.seq) { it.copy(src = src) }
            if (isOwn || src == p.codeOf(mine) || (src == "nan" && TaigiChat.isTaigi(mine))) return@launch
            val tr = if (src == "nan") {
                val mandarin = pivot ?: return@launch
                if (p.codeOf(mine) == "zh") mandarin else translateText(mandarin, "zh")
            } else translateText(t, src)
            if (tr == null) return@launch
            if (tr.trim() != t.trim()) setMsg(k, m.seq) { it.copy(translated = tr, src = src) }
        }
    }

    /** Push-based local transport: reuse the normal merge and language pipeline without a polling job. */
    internal fun receiveLocal(g: TalkGroup, batch: List<TalkMsg>) {
        val known = _state.value.msgs[g.key].orEmpty().associateBy { it.seq }
        val changed = batch.takeLast(KEEP).filter { known[it.seq]?.kind != it.kind }
        if (changed.isEmpty()) return
        merge(g.key, changed)
        // Match open(): restoring a long room must not launch one translation per archived row.
        changed.takeLast(200).forEach { process(g, g.key, it) }
    }

    internal fun disposeLocal() { close(); scope.cancel() }

    // ---------- 打開一個聊天室（長輪詢） ----------
    fun open(g: TalkGroup) {
        val k = g.key
        openKey = k
        pollJob?.cancel()
        if (_state.value.msgs[k] == null) { val l = loadLocal(k); _state.update { it.copy(msgs = it.msgs + (k to l)) } }
        // 打開＝看過了
        _state.value.msgs[k]?.lastOrNull()?.seq?.let { markRead(k, it); hostRead(g, it) }
        // 以前沒翻好、沒標語言的：重新處理
        val me = p.myId(g.base)
        _state.value.msgs[k].orEmpty().takeLast(200)
            .filter { it.kind in TEXTY && it.text != null && (it.src == null || (it.translated == null && it.from != me)) }
            .forEach { process(g, k, it) }
        pollJob = scope.launch {
            var fails = 0
            while (isActive && openKey == k) {
                val after = _state.value.msgs[k]?.lastOrNull()?.seq ?: 0
                val resp = runCatching { call(g.base, "GET", "/v1/talk/groups/${g.id}?after=$after&wait=25", readMs = 35_000) }
                    .getOrElse { fails++; delay(minOf(10_000L, 1_500L * fails)); null } ?: continue
                if (!isActive || openKey != k) break
                fails = 0
                val ng = TalkProtocol.group(g.base, resp)
                _state.update { s -> s.copy(groups = s.groups.map { if (it.key == k) ng else it }) }
                val got = TalkProtocol.msgs(resp)
                if (got.isNotEmpty()) {
                    val merged = merge(k, got)
                    _state.update { s -> s.copy(latest = s.latest + (k to maxOf(merged.last().seq, s.latest[k] ?: 0))) }
                    got.forEach { process(g, k, it) }
                }
                _state.value.msgs[k]?.lastOrNull()?.seq?.let { seq ->
                    markRead(k, seq)
                    hostRead(g, seq)
                }
            }
        }
    }

    fun close() { openKey = null; pollJob?.cancel(); pollJob = null }

    private val hostReads = mutableMapOf<String, Int>()

    /** 告訴主機我看到第幾則（對方看得到「已讀」）；同一則不重送。 */
    private fun hostRead(g: TalkGroup, seq: Int) {
        if (seq <= 0 || (hostReads[g.key] ?: 0) >= seq) return
        hostReads[g.key] = seq
        scope.launch {
            runCatching { call(g.base, "POST", "/v1/talk/groups/${g.id}/read", buildJsonObject { put("seq", seq) }) }
                .onFailure { if (hostReads[g.key] == seq) hostReads.remove(g.key) }
        }
    }

    /** 清單畫面用：主機上有新的、但沒打開的聊天室，拉下來（不算已讀）。 */
    @Throws(Exception::class)
    suspend fun sync() {
        loadAllLocal()
        for (g in _state.value.groups) {
            val k = g.key
            if (k == openKey) continue
            val have = _state.value.msgs[k]?.lastOrNull()?.seq ?: 0
            if ((_state.value.latest[k] ?: g.seq) <= have) continue
            val resp = runCatching { call(g.base, "GET", "/v1/talk/groups/${g.id}?after=$have&wait=0") }.getOrNull() ?: continue
            val got = TalkProtocol.msgs(resp)
            if (got.isEmpty()) continue
            merge(k, got)
            got.forEach { process(g, k, it) }
        }
    }

    // ---------- 送、管理 ----------
    private suspend fun post(g: TalkGroup, body: JsonObject) { call(g.base, "POST", "/v1/talk/groups/${g.id}/msg", body) }

    /** 打字（帶上打的字的語言）。 */
    @Throws(Exception::class)
    suspend fun sendText(g: TalkGroup, t: String) = post(g, buildJsonObject {
        put("kind", "text"); put("text", t); put("lang", sendLang(t))
    })

    /** 視訊邀請（開始聊天視訊時送；對方的對話裡出現「邀請視訊」並收到通知）。 */
    @Throws(Exception::class)
    suspend fun sendVideoInvite(g: TalkGroup) = post(g, buildJsonObject { put("kind", "video") })

    /**
     * 視訊結束了：[connected]＝有人加入過 → 「已結束」，不然「已取消」。主機標到這個聊天最後一則還沒結果的視訊邀請，
     * 雙方的邀請卡都改狀態，不推播（使用者 2026-12-08）。
     */
    @Throws(Exception::class)
    suspend fun sendVideoEnd(g: TalkGroup, connected: Boolean) = post(g, buildJsonObject {
        put("kind", "videoend"); put("state", if (connected) "ended" else "cancelled")
    })

    /** 貼圖（[emoji] 不含「e:」）。 */
    @Throws(Exception::class)
    suspend fun sendSticker(g: TalkGroup, emoji: String) = post(g, buildJsonObject {
        put("kind", "sticker"); put("sticker", "e:$emoji")
    })

    @Throws(Exception::class)
    suspend fun sendQueued(g: TalkGroup, kind: String, content: String, client: String): Int = sendQueued(g, kind, content, client, null, null)

    /** 排隊送出：[re] = 回覆哪一則，[dur] = 語音秒數（kind = voice，content = 聽寫的字）。 */
    @Throws(Exception::class)
    suspend fun sendQueued(g: TalkGroup, kind: String, content: String, client: String, re: Int?, dur: Int?): Int {
        val body = buildJsonObject {
            put("kind", kind)
            put("client", client)
            when (kind) {
                "text", "voice" -> { put("text", content); put("lang", sendLang(content)) }
                "sticker" -> put("sticker", content)
                else -> error("Unknown queued message kind")
            }
            re?.let { put("re", it) }
            if (kind == "voice") dur?.let { put("dur", it) }
        }
        val response = call(g.base, "POST", "/v1/talk/groups/${g.id}/msg", body)
        return Json.parseToJsonElement(response).jsonObject.getValue("seq").jsonPrimitive.int
    }

    /** 長按訊息按表情（[emoji] 空字串 = 取消）；主機回來的群組（含 reacts）直接更新畫面。 */
    @Throws(Exception::class)
    suspend fun react(g: TalkGroup, seq: Int, emoji: String) {
        val resp = call(g.base, "POST", "/v1/talk/groups/${g.id}/react", buildJsonObject { put("seq", seq); put("emoji", emoji) })
        val who = (TalkProtocol.obj(resp)["reacts"] as? JsonObject)?.mapValues { (_, v) -> (v as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty() }
            ?.filterValues { it.isNotEmpty() }.orEmpty()
        _state.update { s -> s.copy(groups = s.groups.map { x ->
            if (x.key != g.key) x else x.copy(reacts = if (who.isEmpty()) x.reacts - seq else x.reacts + (seq to who))
        }) }
    }

    @Throws(Exception::class)
    suspend fun recall(g: TalkGroup, seq: Int?, photo: String?) {
        val body = buildJsonObject {
            seq?.let { put("seq", it) }
            photo?.let { put("photo", it) }
        }
        call(g.base, "POST", "/v1/talk/groups/${g.id}/recall", body)
        val after = _state.value.msgs[g.key]?.lastOrNull()?.seq ?: 0
        val got = TalkProtocol.msgs(call(g.base, "GET", "/v1/talk/groups/${g.id}?after=$after&wait=0"))
        if (got.isNotEmpty()) {
            merge(g.key, got)
            got.forEach { process(g, g.key, it) }
        }
    }

    @Throws(Exception::class)
    suspend fun sendLocation(g: TalkGroup, lat: Double, lon: Double, acc: Int, place: String?) =
        post(g, buildJsonObject { put("kind", "location"); put("lat", lat); put("lon", lon); put("acc", acc); place?.let { put("place", it) } })

    @Throws(Exception::class)
    suspend fun create(base: String, name: String, members: List<String>): TalkGroup {
        val g = TalkProtocol.group(base, call(base, "POST", "/v1/talk/groups", buildJsonObject { put("name", name); putJsonArray("members") { members.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } } }))
        upsert(g); return g
    }

    /** 接受（回傳加入的群組）／拒絕（null）群組邀請。 */
    @Throws(Exception::class)
    suspend fun answer(inv: TalkInvite, accept: Boolean): TalkGroup? {
        val resp = call(inv.base, "POST", "/v1/talk/groups/${inv.id}/" + (if (accept) "accept" else "decline"), JsonObject(emptyMap()))
        _state.update { s -> s.copy(invites = s.invites.filterNot { it.base == inv.base && it.id == inv.id }) }
        if (!accept) return null
        return TalkProtocol.group(inv.base, resp).also { upsert(it) }
    }

    /** 跟好友一對一聊天：主機給同一對好友固定一間。 */
    @Throws(Exception::class)
    suspend fun openDm(base: String, friend: String): TalkGroup =
        TalkProtocol.group(base, call(base, "POST", "/v1/talk/groups/dm", buildJsonObject { put("to", friend) })).also { upsert(it) }

    @Throws(Exception::class)
    suspend fun add(g: TalkGroup, members: List<String>) =
        upsert(TalkProtocol.group(g.base, call(g.base, "POST", "/v1/talk/groups/${g.id}/add", buildJsonObject { putJsonArray("members") { members.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } } })))

    /** 建立者把成員移出群組，或收回邀請。 */
    @Throws(Exception::class)
    suspend fun remove(g: TalkGroup, member: String) =
        upsert(TalkProtocol.group(g.base, call(g.base, "POST", "/v1/talk/groups/${g.id}/remove", buildJsonObject { put("member", member) })))

    @Throws(Exception::class)
    suspend fun rename(g: TalkGroup, name: String) =
        upsert(TalkProtocol.group(g.base, call(g.base, "POST", "/v1/talk/groups/${g.id}/rename", buildJsonObject { put("name", name) })))

    /** 退出：手機上的記錄也刪掉。 */
    @Throws(Exception::class)
    suspend fun leave(g: TalkGroup) {
        call(g.base, "POST", "/v1/talk/groups/${g.id}/leave", JsonObject(emptyMap()))
        val k = g.key
        if (openKey == k) close()
        _state.update { s -> s.copy(groups = s.groups.filterNot { it.key == k }, msgs = s.msgs - k) }
        saveGroups()
        p.deleteMsgs(k)
    }

    /** 群組通話：開房並讓其他成員都響；回傳主機的回應（JSON 字串，進房用）。 */
    @Throws(Exception::class)
    suspend fun startCall(g: TalkGroup): String =
        call(g.base, "POST", "/v1/talk/groups/${g.id}/call", buildJsonObject { put("name", p.myName()); put("lang", p.mySpeak()) })
}
