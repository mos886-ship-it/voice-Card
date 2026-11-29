package com.example.wristai

import android.content.Context
import android.util.Log
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import com.example.voiceai.talkcore.LangRules
import com.example.voiceai.talkcore.TalkProtocol
import com.example.voiceai.talkcore.TalkGroup as Group
import com.example.voiceai.talkcore.TalkInvite as Invite
import com.example.voiceai.talkcore.TalkMember as Member
import com.example.voiceai.talkcore.TalkMsg as Msg
import org.json.JSONObject
import java.io.File

/**
 * 遠距對話的群組（好友組成，最多 6 人）：打字、貼圖、位置、群組通話。主機暫存 7 天。
 * - 群組清單：`GET /v1/talk/groups`；上線回報帶 groups {gid:{seq,name}}，用來算未讀、發現新群組（[onPresence]）。
 * - 打開的那個群組：長輪詢 `GET /v1/talk/groups/<gid>?after=N&wait=25`（[open]／[close]）。
 * - 別人打的字用手機的翻譯（ML Kit）翻成我的語言；聊天記錄在手機留最後 2000 則。
 * 貼圖是內建的 emoji，只傳代號「e:👍」。
 * - 邀請：建群組、加人是「邀請」，對方接受（`/accept`）才加入；上線回報的 group_invites 是給我的邀請（[invites]）。
 * - 一對一聊天：`POST /v1/talk/groups/dm {to}`，同一對好友固定一間（dm = true，不列在群組清單、不能加人改名）。
 */
object TalkGroups {
    private const val TAG = "TalkGroups"
    private const val KEEP = 2000

    /** 內建貼圖（跟 iOS 同一套）。 */
    val STICKERS = listOf("👍", "🙏", "❤️", "😂", "😊", "😮", "😢", "😡", "🎉", "👋", "🙇", "💪",
        "👌", "🤔", "😴", "🍜", "☕️", "🍻", "🎂", "🌹", "⭐️", "✅", "❌", "🆗")

    // 資料（Member、Group、Msg、Invite）、JSON、聊天記錄的存檔格式在共用程式庫 talkcore（iOS 也用同一份）

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _groups = MutableStateFlow<List<Group>>(emptyList())
    val groups: StateFlow<List<Group>> = _groups.asStateFlow()
    /** 每個群組的訊息（key = base|gid）。 */
    private val _msgs = MutableStateFlow<Map<String, List<Msg>>>(emptyMap())
    val msgs: StateFlow<Map<String, List<Msg>>> = _msgs.asStateFlow()
    /** 主機上的最新序號（上線回報）；未讀 = latest > read。 */
    private val _latest = MutableStateFlow<Map<String, Int>>(emptyMap())
    val latest: StateFlow<Map<String, Int>> = _latest.asStateFlow()
    private val _read = MutableStateFlow<Map<String, Int>>(emptyMap())
    val read: StateFlow<Map<String, Int>> = _read.asStateFlow()
    private val _invites = MutableStateFlow<List<Invite>>(emptyList())
    val invites: StateFlow<List<Invite>> = _invites.asStateFlow()
    /** 正在看的聊天室（群組或一對一；key = base|gid）。對話頁整頁顯示它。 */
    val chat = MutableStateFlow<String?>(null)
    private var pollJob: Job? = null
    @Volatile private var openKey: String? = null

    fun key(base: String, gid: String) = "$base|$gid"
    fun key(g: Group) = g.key

    private fun prefs(c: Context) = c.getSharedPreferences("talk_groups", 0)
    private fun dir(c: Context) = File(c.filesDir, "talk_groups").apply { mkdirs() }
    private fun file(c: Context, k: String) = File(dir(c), k.hashCode().toUInt().toString(16) + ".json")

    fun unread(g: Group): Int = ((_latest.value[key(g)] ?: g.seq) - (_read.value[key(g)] ?: 0)).coerceAtLeast(0)
    fun totalUnread(): Int = _groups.value.sumOf { unread(it) }
    /** 群組（不含一對一聊天）的未讀。 */
    fun groupUnread(): Int = _groups.value.filter { !it.dm }.sumOf { unread(it) }
    /** 跟這位好友的一對一聊天室（開過才有）。 */
    fun dmWith(k: TalkStore.Contact): Group? = _groups.value.firstOrNull { it.dm && it.base == k.base && it.members.any { m -> m.id == k.id } }

    // ---------- HTTP ----------
    private fun token(c: Context, base: String) = TalkStore.identity(c, base)?.token

    private fun call(c: Context, base: String, method: String, path: String, body: JSONObject? = null, readMs: Int = 15_000): JSONObject {
        val t = token(c, base) ?: throw IllegalStateException("沒有通話身分".tr)
        val (code, j) = RemoteTalk.http(method, base + path, body, contactToken = t, readMs = readMs)
        if (code == 404 && j.optString("error").let { it.isBlank() || it.equals("not found", true) })
            throw IllegalStateException("大D的主機還沒有群組功能：請在 Mac 上重新部署大D的主機".tr)
        if (code != 200) throw IllegalStateException(j.optString("error").ifBlank { "連線失敗（{0}）".trf(code) })
        return j
    }

    private fun parseGroup(base: String, o: JSONObject) = TalkProtocol.group(base, o.toString())

    private fun upsertGroup(g: Group) {
        _groups.value = if (_groups.value.any { key(it) == key(g) }) _groups.value.map { if (key(it) == key(g)) g else it } else listOf(g) + _groups.value
    }

    private fun parseMsgs(o: JSONObject) = TalkProtocol.msgs(o.toString())

    // ---------- 清單、未讀 ----------
    fun load(c: Context) {
        _read.value = prefs(c).all.filterKeys { it.startsWith("read:") }.mapNotNull { (k, v) -> (v as? Int)?.let { k.removePrefix("read:") to it } }.toMap()
    }

    /** 重新拿所有主機上的群組清單。 */
    suspend fun refresh(c: Context) = withContext(Dispatchers.IO) {
        val all = mutableListOf<Group>()
        for (b in TalkStore.bases(c)) {
            runCatching { call(c, b, "GET", "/v1/talk/groups") }.onSuccess { j ->
                all += TalkProtocol.groups(b, j.toString())
            }.onFailure { Log.d(TAG, "groups $b: ${it.message}") }
        }
        _groups.value = all.sortedByDescending { _latest.value[key(it)] ?: it.seq }
        _latest.value = _latest.value + all.associate { key(it) to maxOf(it.seq, _latest.value[key(it)] ?: 0) }
    }

    /** 上線回報的 groups：更新最新序號；有沒看過的群組就重拿清單。 */
    internal fun onPresence(c: Context, base: String, j: JSONObject) {
        // 給我的群組邀請（舊主機沒有這欄就不動）
        TalkProtocol.invites(base, TalkProtocol.obj(j.toString()))?.let { mine ->
            val next = _invites.value.filter { it.base != base } + mine
            if (next != _invites.value) _invites.value = next
        }
        val o = j.optJSONObject("groups") ?: return
        val seqs = o.keys().asSequence().associate { gid -> key(base, gid) to o.getJSONObject(gid).optInt("seq") }
        _latest.value = _latest.value.filterKeys { !it.startsWith("$base|") } + seqs
        val known = _groups.value.filter { it.base == base }.map { key(it) }.toSet()
        if (seqs.keys != known) scope.launch { refresh(c) }
    }

    private fun markRead(c: Context, k: String, seq: Int) {
        if ((_read.value[k] ?: 0) >= seq) return
        _read.value = _read.value + (k to seq)
        prefs(c).edit().putInt("read:$k", seq).apply()
    }

    // ---------- 打開一個群組 ----------
    private fun loadLocal(c: Context, k: String): List<Msg> =
        runCatching { TalkProtocol.loadMsgs(file(c, k).readText()) }.getOrDefault(emptyList())

    private fun saveLocal(c: Context, k: String, list: List<Msg>) = runCatching {
        file(c, k).writeText(TalkProtocol.saveMsgs(list.takeLast(KEEP)))
    }

    fun open(c: Context, g: Group) {
        val ctx = c.applicationContext
        val k = key(g)
        openKey = k
        pollJob?.cancel()
        if (_msgs.value[k] == null) _msgs.value = _msgs.value + (k to loadLocal(ctx, k))
        // 打開＝看過了（清單已經先把新訊息拉下來的話，長輪詢不會再有新的，要在這裡算已讀）
        (_msgs.value[k]?.lastOrNull()?.seq)?.let { markRead(ctx, k, it) }
        // 以前沒翻好的（例如當時還沒下載翻譯模型）：打開時重新翻
        val me = myId(ctx, g.base)
        // 還沒標語言的（這版以前的訊息）：偵測一次，標籤才不會顯示成對方設定的語言
        _msgs.value[k].orEmpty().takeLast(200).filter { it.kind == "text" && it.text != null && (it.src == null || (it.translated == null && it.from != me)) }
            .forEach { if (it.from == me) tagOnly(ctx, k, it) else translate(ctx, k, it) }
        pollJob = scope.launch {
            var fails = 0
            while (isActive && openKey == k) {
                val after = _msgs.value[k]?.lastOrNull()?.seq ?: 0
                val res = runCatching { call(ctx, g.base, "GET", "/v1/talk/groups/${g.id}?after=$after&wait=25", readMs = 35_000) }
                val j = res.getOrElse { fails++; delay(minOf(10_000L, 1_500L * fails)); null } ?: continue
                fails = 0
                val ng = parseGroup(g.base, j)
                _groups.value = _groups.value.map { if (key(it) == k) ng else it }
                markRead(ctx, k, ng.seq)   // 打開中：主機上最新的都算看過
                val got = parseMsgs(j)
                if (got.isEmpty()) continue
                // 原子更新：翻譯同時寫回時不會互相蓋掉（舊的那則已經翻好就保留譯文）
                var merged: List<Msg> = emptyList()
                _msgs.update { all ->
                    merged = TalkProtocol.merge(all[k].orEmpty(), got, KEEP)
                    all + (k to merged)
                }
                _latest.value = _latest.value + (k to maxOf(merged.last().seq, _latest.value[k] ?: 0))
                markRead(ctx, k, merged.last().seq)
                saveLocal(ctx, k, merged)
                // 別人的字翻成我的語言
                for (m in got) if (m.kind == "text" && m.text != null) { if (m.from != myId(ctx, g.base)) translate(ctx, k, m) else tagOnly(ctx, k, m) }
            }
        }
    }

    fun close() { openKey = null; pollJob?.cancel(); pollJob = null }

    // ---------- 聊天清單（像通訊軟體：每個聊天室最後一則、未讀） ----------
    /** 手機上存的聊天記錄全部讀進來（清單要顯示最後一則）。 */
    fun loadAllLocal(c: Context) {
        val missing = _groups.value.map { key(it) }.filter { _msgs.value[it] == null }
        if (missing.isEmpty()) return
        val loaded = missing.associateWith { loadLocal(c, it) }
        _msgs.update { all -> all + loaded.filterKeys { all[it] == null } }
    }

    /** 這個聊天室最後一則（清單的預覽、排序）。 */
    fun lastMsg(g: Group): Msg? = _msgs.value[key(g)]?.lastOrNull()

    /**
     * 清單畫面用：主機上有新訊息、但沒打開的聊天室，把新的拿下來（不算已讀）；別人的字照樣翻成我的語言。
     * 打開中的那個由 [open] 的長輪詢處理。
     */
    suspend fun sync(c: Context) = withContext(Dispatchers.IO) {
        loadAllLocal(c)
        for (g in _groups.value) {
            val k = key(g)
            if (k == openKey) continue
            val have = _msgs.value[k]?.lastOrNull()?.seq ?: 0
            if ((_latest.value[k] ?: g.seq) <= have) continue
            val j = runCatching { call(c, g.base, "GET", "/v1/talk/groups/${g.id}?after=$have&wait=0") }.getOrNull() ?: continue
            val got = parseMsgs(j)
            if (got.isEmpty()) continue
            var merged: List<Msg> = emptyList()
            _msgs.update { all ->
                merged = TalkProtocol.merge(all[k].orEmpty(), got, KEEP)
                all + (k to merged)
            }
            saveLocal(c, k, merged)
            val me = myId(c, g.base)
            for (m in got) if (m.kind == "text" && m.text != null) { if (m.from != me) translate(c, k, m) else tagOnly(c, k, m) }
        }
    }

    fun myId(c: Context, base: String) = TalkStore.identity(c, base)?.id

    private fun myLang(c: Context) = TranslateLangs.mlkitOf(Settings.translateSource(c)) ?: "zh"

    /** 打的字是什麼語言：先用 ML Kit 偵測（設中文、打英文也會翻），偵測不出來才用對方設定的說話語言。 */
    private suspend fun detect(text: String, fallback: String): String? = detectCode(text) ?: TranslateLangs.mlkitOf(fallback)

    /** ML Kit 偵測（規則在共用的 [LangRules]：不算 und、ar-Latn 這種羅馬拼音猜測），換成翻譯支援的代碼；偵測不出來 → null。 */
    private suspend fun mlkitDetect(text: String): String? {
        val tag = runCatching {
            val id = LanguageIdentification.getClient()
            try { id.identifyLanguage(text).await() } finally { id.close() }
        }.getOrNull()
        return LangRules.cleanDetected(tag)?.let { TranslateLanguage.fromLanguageTag(it) }
    }

    /** 這段字是什麼語言（ML Kit，偵測不出來看文字猜）；完全不知道 → null。 */
    suspend fun detectCode(text: String): String? = mlkitDetect(text) ?: LangRules.scriptGuess(text)

    /** 送出去的這則標什麼語言（規則在共用的 [LangRules.sendLang]）。 */
    suspend fun sendLang(c: Context, text: String): String {
        val mine = Settings.translateSource(c)
        return LangRules.sendLang(text, mlkitDetect(text), mine, TranslateLangs.mlkitOf(mine))
    }

    /** 自己的訊息只記下偵測到的語言（標籤用），不翻。 */
    private fun tagOnly(c: Context, k: String, m: Msg) = scope.launch {
        val src = detectCode(m.text ?: return@launch) ?: return@launch
        var list: List<Msg> = emptyList()
        _msgs.update { all -> list = (all[k] ?: return@update all).map { if (it.seq == m.seq) it.copy(src = src) else it }; all + (k to list) }
        if (list.isNotEmpty()) saveLocal(c, k, list)
    }

    private fun translate(c: Context, k: String, m: Msg) = scope.launch {
        val src = detect(m.text ?: return@launch, m.lang) ?: return@launch
        val dst = myLang(c)
        // 先記下偵測到的語言（標籤馬上對；翻譯模型第一次下載要等一下）
        if (m.src != src) _msgs.update { all -> all + (k to (all[k] ?: return@update all).map { if (it.seq == m.seq) it.copy(src = src) else it }) }
        if (src == dst) return@launch
        val tr = runCatching {
            val t = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(dst).build())
            try {
                t.downloadModelIfNeeded(DownloadConditions.Builder().apply { if (Settings.translateModelsWifiOnly(c)) requireWifi() }.build()).await()
                val out = t.translate(m.text!!).await()
                TranslateFixes.apply(c, if (dst == "zh") TraditionalChinese.convert(out) else out, dst)
            } finally { t.close() }
        }.getOrNull() ?: return@launch
        if (tr.trim() == m.text!!.trim()) return@launch
        // 原子更新：好幾則同時翻好時不會互相蓋掉（以前會有一則一直沒譯文）
        var list: List<Msg> = emptyList()
        _msgs.update { all ->
            list = (all[k] ?: return@update all).map { if (it.seq == m.seq) it.copy(translated = tr, src = src) else it }
            all + (k to list)
        }
        if (list.isNotEmpty()) saveLocal(c, k, list)
    }

    // ---------- 送、管理 ----------
    suspend fun send(c: Context, g: Group, body: JSONObject) = withContext(Dispatchers.IO) {
        // 文字訊息帶上打的字的語言（主機舊版會忽略、改用設定的說話語言）
        if (body.optString("kind") == "text" && !body.has("lang")) body.put("lang", sendLang(c, body.optString("text")))
        call(c, g.base, "POST", "/v1/talk/groups/${g.id}/msg", body)
    }

    suspend fun create(c: Context, base: String, name: String, members: List<String>): Group = withContext(Dispatchers.IO) {
        val g = parseGroup(base, call(c, base, "POST", "/v1/talk/groups", JSONObject().put("name", name).put("members", JSONArray(members))))
        upsertGroup(g)
        g
    }

    /** 接受／拒絕群組邀請；接受了就打開聊天室。 */
    suspend fun answer(c: Context, inv: Invite, accept: Boolean) = withContext(Dispatchers.IO) {
        val j = call(c, inv.base, "POST", "/v1/talk/groups/${inv.id}/" + (if (accept) "accept" else "decline"), JSONObject())
        _invites.value = _invites.value.filterNot { it.base == inv.base && it.id == inv.id }
        if (accept) { val g = parseGroup(inv.base, j); upsertGroup(g); chat.value = key(g) }
    }

    /** 跟好友一對一聊天：主機給同一對好友固定一間，打開它。 */
    suspend fun openDm(c: Context, k: TalkStore.Contact) = withContext(Dispatchers.IO) {
        val g = parseGroup(k.base, call(c, k.base, "POST", "/v1/talk/groups/dm", JSONObject().put("to", k.id)))
        upsertGroup(g)
        chat.value = key(g)
    }

    suspend fun add(c: Context, g: Group, members: List<String>) = withContext(Dispatchers.IO) {
        val ng = parseGroup(g.base, call(c, g.base, "POST", "/v1/talk/groups/${g.id}/add", JSONObject().put("members", JSONArray(members))))
        _groups.value = _groups.value.map { if (key(it) == key(ng)) ng else it }
    }

    /** 建立者把成員移出群組，或收回還沒接受的邀請。 */
    suspend fun remove(c: Context, g: Group, member: String) = withContext(Dispatchers.IO) {
        val j = call(c, g.base, "POST", "/v1/talk/groups/${g.id}/remove", JSONObject().put("member", member))
        upsertGroup(parseGroup(g.base, j))
    }

    suspend fun rename(c: Context, g: Group, name: String) = withContext(Dispatchers.IO) {
        val ng = parseGroup(g.base, call(c, g.base, "POST", "/v1/talk/groups/${g.id}/rename", JSONObject().put("name", name)))
        _groups.value = _groups.value.map { if (key(it) == key(ng)) ng else it }
    }

    suspend fun leave(c: Context, g: Group) = withContext(Dispatchers.IO) {
        call(c, g.base, "POST", "/v1/talk/groups/${g.id}/leave", JSONObject())
        val k = key(g)
        if (openKey == k) close()
        _groups.value = _groups.value.filterNot { key(it) == k }
        if (chat.value == k) chat.value = null
        _msgs.value = _msgs.value - k
        file(c, k).delete()
    }

    /** 群組通話：開房並讓其他人都響（回傳主機的回應，給 [RemoteTalk.enterGroupCall]）。 */
    suspend fun startCall(c: Context, g: Group): JSONObject = withContext(Dispatchers.IO) {
        call(c, g.base, "POST", "/v1/talk/groups/${g.id}/call",
            JSONObject().put("name", c.getSharedPreferences("wristai_settings", 0).getString("talk_name", null) ?: android.os.Build.MODEL.take(20))
                .put("lang", Settings.translateSource(c)))
    }
}
