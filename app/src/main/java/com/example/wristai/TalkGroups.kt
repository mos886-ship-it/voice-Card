package com.example.wristai

import android.content.Context
import android.util.Log
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.google.mlkit.common.model.DownloadConditions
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 遠距對話的群組（好友組成，最多 6 人）：打字、貼圖、位置、群組通話。主機暫存 7 天。
 * - 群組清單：`GET /v1/talk/groups`；上線回報帶 groups {gid:{seq,name}}，用來算未讀、發現新群組（[onPresence]）。
 * - 打開的那個群組：長輪詢 `GET /v1/talk/groups/<gid>?after=N&wait=25`（[open]／[close]）。
 * - 別人打的字用手機的翻譯（ML Kit）翻成我的語言；聊天記錄在手機留最後 2000 則。
 * 貼圖是內建的 emoji，只傳代號「e:👍」。
 */
object TalkGroups {
    private const val TAG = "TalkGroups"
    private const val KEEP = 2000

    /** 內建貼圖（跟 iOS 同一套）。 */
    val STICKERS = listOf("👍", "🙏", "❤️", "😂", "😊", "😮", "😢", "😡", "🎉", "👋", "🙇", "💪",
        "👌", "🤔", "😴", "🍜", "☕️", "🍻", "🎂", "🌹", "⭐️", "✅", "❌", "🆗")

    data class Member(val id: String, val name: String, val lang: String, val uid: String, val av: Long)
    data class Group(val base: String, val id: String, val name: String, val owner: String, val seq: Int, val members: List<Member>)
    data class Msg(
        val seq: Int, val from: String, val name: String, val lang: String, val kind: String, val at: Long,
        val text: String? = null, val sticker: String? = null,
        val lat: Double? = null, val lon: Double? = null, val acc: Int? = null, val place: String? = null,
        val room: String? = null, val code: String? = null, val who: String? = null, val whoName: String? = null,
        /** 翻成我的語言（別人的文字）。 */
        val translated: String? = null,
    )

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
    private var pollJob: Job? = null
    @Volatile private var openKey: String? = null

    fun key(base: String, gid: String) = "$base|$gid"
    fun key(g: Group) = key(g.base, g.id)

    private fun prefs(c: Context) = c.getSharedPreferences("talk_groups", 0)
    private fun dir(c: Context) = File(c.filesDir, "talk_groups").apply { mkdirs() }
    private fun file(c: Context, k: String) = File(dir(c), k.hashCode().toUInt().toString(16) + ".json")

    fun unread(g: Group): Int = ((_latest.value[key(g)] ?: g.seq) - (_read.value[key(g)] ?: 0)).coerceAtLeast(0)
    fun totalUnread(): Int = _groups.value.sumOf { unread(it) }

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

    private fun parseGroup(base: String, o: JSONObject) = Group(base, o.optString("id"), o.optString("name"), o.optString("owner"), o.optInt("seq"),
        (o.optJSONArray("members") ?: JSONArray()).let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                Member(it.optString("id"), it.optString("name"), it.optString("lang"), it.optString("uid"), it.optLong("av"))
            }
        })

    private fun parseMsg(o: JSONObject) = Msg(
        o.optInt("seq"), o.optString("from"), o.optString("name"), o.optString("lang"), o.optString("kind"), (o.optDouble("at") * 1000).toLong(),
        o.optString("text").ifBlank { null }, o.optString("sticker").ifBlank { null },
        if (o.has("lat")) o.optDouble("lat") else null, if (o.has("lon")) o.optDouble("lon") else null,
        if (o.has("acc")) o.optInt("acc") else null, o.optString("place").ifBlank { null },
        o.optString("room").ifBlank { null }, o.optString("code").ifBlank { null },
        o.optString("who").ifBlank { null }, o.optString("who_name").ifBlank { null })

    private fun msgJson(m: Msg) = JSONObject().put("seq", m.seq).put("from", m.from).put("name", m.name).put("lang", m.lang).put("kind", m.kind)
        .put("at", m.at / 1000.0).put("text", m.text).put("sticker", m.sticker).put("lat", m.lat).put("lon", m.lon).put("acc", m.acc)
        .put("place", m.place).put("room", m.room).put("code", m.code).put("who", m.who).put("who_name", m.whoName).put("tr", m.translated)

    // ---------- 清單、未讀 ----------
    fun load(c: Context) {
        _read.value = prefs(c).all.filterKeys { it.startsWith("read:") }.mapNotNull { (k, v) -> (v as? Int)?.let { k.removePrefix("read:") to it } }.toMap()
    }

    /** 重新拿所有主機上的群組清單。 */
    suspend fun refresh(c: Context) = withContext(Dispatchers.IO) {
        val all = mutableListOf<Group>()
        for (b in TalkStore.bases(c)) {
            runCatching { call(c, b, "GET", "/v1/talk/groups") }.onSuccess { j ->
                val a = j.optJSONArray("groups") ?: JSONArray()
                for (i in 0 until a.length()) all += parseGroup(b, a.getJSONObject(i))
            }.onFailure { Log.d(TAG, "groups $b: ${it.message}") }
        }
        _groups.value = all.sortedByDescending { _latest.value[key(it)] ?: it.seq }
        _latest.value = _latest.value + all.associate { key(it) to maxOf(it.seq, _latest.value[key(it)] ?: 0) }
    }

    /** 上線回報的 groups：更新最新序號；有沒看過的群組就重拿清單。 */
    internal fun onPresence(c: Context, base: String, j: JSONObject) {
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
    private fun loadLocal(c: Context, k: String): List<Msg> = runCatching {
        val a = JSONArray(file(c, k).readText())
        (0 until a.length()).map { a.getJSONObject(it) }.map { parseMsg(it).copy(translated = it.optString("tr").ifBlank { null }) }
    }.getOrDefault(emptyList())

    private fun saveLocal(c: Context, k: String, list: List<Msg>) = runCatching {
        file(c, k).writeText(JSONArray(list.takeLast(KEEP).map { msgJson(it) }).toString())
    }

    fun open(c: Context, g: Group) {
        val ctx = c.applicationContext
        val k = key(g)
        openKey = k
        pollJob?.cancel()
        if (_msgs.value[k] == null) _msgs.value = _msgs.value + (k to loadLocal(ctx, k))
        pollJob = scope.launch {
            var fails = 0
            while (isActive && openKey == k) {
                val after = _msgs.value[k]?.lastOrNull()?.seq ?: 0
                val res = runCatching { call(ctx, g.base, "GET", "/v1/talk/groups/${g.id}?after=$after&wait=25", readMs = 35_000) }
                val j = res.getOrElse { fails++; delay(minOf(10_000L, 1_500L * fails)); null } ?: continue
                fails = 0
                val ng = parseGroup(g.base, j)
                _groups.value = _groups.value.map { if (key(it) == k) ng else it }
                val a = j.optJSONArray("msgs") ?: JSONArray()
                val got = (0 until a.length()).map { parseMsg(a.getJSONObject(it)) }
                if (got.isEmpty()) continue
                val merged = ((_msgs.value[k] ?: emptyList()) + got).associateBy { it.seq }.values.sortedBy { it.seq }.takeLast(KEEP)
                _msgs.value = _msgs.value + (k to merged)
                _latest.value = _latest.value + (k to maxOf(merged.last().seq, _latest.value[k] ?: 0))
                markRead(ctx, k, merged.last().seq)
                saveLocal(ctx, k, merged)
                // 別人的字翻成我的語言
                for (m in got) if (m.kind == "text" && m.text != null && m.from != myId(ctx, g.base)) translate(ctx, k, m)
            }
        }
    }

    fun close() { openKey = null; pollJob?.cancel(); pollJob = null }

    fun myId(c: Context, base: String) = TalkStore.identity(c, base)?.id

    private fun myLang(c: Context) = TranslateLangs.mlkitOf(Settings.translateSource(c)) ?: "zh"

    private fun translate(c: Context, k: String, m: Msg) = scope.launch {
        val src = TranslateLangs.mlkitOf(m.lang) ?: return@launch
        val dst = myLang(c)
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
        val list = (_msgs.value[k] ?: return@launch).map { if (it.seq == m.seq) it.copy(translated = tr) else it }
        _msgs.value = _msgs.value + (k to list)
        saveLocal(c, k, list)
    }

    // ---------- 送、管理 ----------
    suspend fun send(c: Context, g: Group, body: JSONObject) = withContext(Dispatchers.IO) { call(c, g.base, "POST", "/v1/talk/groups/${g.id}/msg", body) }

    suspend fun create(c: Context, base: String, name: String, members: List<String>): Group = withContext(Dispatchers.IO) {
        val g = parseGroup(base, call(c, base, "POST", "/v1/talk/groups", JSONObject().put("name", name).put("members", JSONArray(members))))
        _groups.value = listOf(g) + _groups.value
        g
    }

    suspend fun add(c: Context, g: Group, members: List<String>) = withContext(Dispatchers.IO) {
        val ng = parseGroup(g.base, call(c, g.base, "POST", "/v1/talk/groups/${g.id}/add", JSONObject().put("members", JSONArray(members))))
        _groups.value = _groups.value.map { if (key(it) == key(ng)) ng else it }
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
