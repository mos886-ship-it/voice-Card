package com.example.wristai

import android.content.Context
import com.example.voiceai.shared.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * 通話紀錄（Dylan 2026-12-19 上午定案「未接來電與通話紀錄」，畫面 42）：
 * 每一通未接／已接／撥出（含群組通話）都留下來（本機），
 * 對話串、對話列表、未接來電列、建議欄提醒、通話紀錄頁都從這一份算。
 *
 * 欄位照 delta：對方／群組、種類（語音／視訊／對講機）、方向（未接／已接／撥出…）、時間、時長、是否已回撥。
 * S1 目前還沒有通話紀錄端點（A30）；先本機保存（prefs JSON），之後接 S1 同步。
 */
internal data class CallLogEntry(
    val id: String,
    val peer: String? = null,
    val gid: String? = null,
    val name: String = "",
    /** voice / video */
    val kind: String = "voice",
    /** 這次通話有用到對講機模式 */
    val ptt: Boolean = false,
    /** 群組種類：friend（好友群）／activity（活動團）；一對一＝null */
    val groupKind: String? = null,
    /** missed＝未接來電／in＝已接來電／out＝你撥出已接／out_missed＝你撥出對方未接／declined＝已拒接 */
    val dir: String = "in",
    /** 開始時間（epoch ms） */
    val at: Long = 0L,
    /** 已接通時長（秒） */
    val durSec: Int = 0,
    /** 響鈴秒數（未接／撥出未接） */
    val ringSec: Int = 0,
    /** 未接已回撥／已處理 */
    val returned: Boolean = false,
    /** 這通有用即時翻譯字幕 */
    val translated: Boolean = false,
    /** 群組通話參加人數 */
    val participants: Int = 1,
) {
    val isGroup get() = gid != null
    val isMissed get() = dir == "missed"
    val isOut get() = dir == "out" || dir == "out_missed"
    val isIn get() = dir == "in" || dir == "declined"
    val video get() = kind == "video"
    val kindLabel: String
        get() = when {
            ptt -> "對講機".tr
            video -> "視訊".tr
            else -> "語音".tr
        }
    fun key(): String = id
}

internal object AccountCallLog {
    private const val PREFS = "acct_call_log"
    private const val KEY = "log"
    private const val MAX = 400

    private val _entries = MutableStateFlow<List<CallLogEntry>>(emptyList())
    val entries: StateFlow<List<CallLogEntry>> = _entries
    private var app: Context? = null

    fun init(c: Context) {
        app = c.applicationContext
        load()
    }

    private fun load() {
        val c = app ?: return
        val raw = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        val list = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> parse(arr.optJSONObject(i) ?: return@mapNotNull null) }
        }.getOrDefault(emptyList())
        _entries.value = list.sortedByDescending { it.at }
    }

    private fun save() {
        val c = app ?: return
        val arr = JSONArray()
        _entries.value.forEach { e ->
            arr.put(JSONObject().put("id", e.id).put("peer", e.peer ?: "").put("gid", e.gid ?: "")
                .put("name", e.name).put("kind", e.kind).put("ptt", e.ptt).put("groupKind", e.groupKind ?: "")
                .put("dir", e.dir).put("at", e.at).put("dur", e.durSec).put("ring", e.ringSec)
                .put("returned", e.returned).put("translated", e.translated).put("participants", e.participants))
        }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    private fun parse(o: JSONObject) = CallLogEntry(
        id = o.optString("id"), peer = o.optString("peer").ifBlank { null }, gid = o.optString("gid").ifBlank { null },
        name = o.optString("name"), kind = o.optString("kind", "voice"), ptt = o.optBoolean("ptt"),
        groupKind = o.optString("groupKind").ifBlank { null }, dir = o.optString("dir", "in"),
        at = o.optLong("at"), durSec = o.optInt("dur"), ringSec = o.optInt("ring"),
        returned = o.optBoolean("returned"), translated = o.optBoolean("translated"),
        participants = o.optInt("participants", 1),
    )

    fun add(e: CallLogEntry): CallLogEntry {
        val list = (_entries.value + e).sortedByDescending { it.at }.take(MAX)
        _entries.value = list
        save()
        return e
    }

    /** 回撥了：這個對象（一對一）／群組的未接都算已回撥（未接列、徽章、提醒一起清）。 */
    fun markReturned(peer: String?, gid: String?) {
        if (peer == null && gid == null) return
        var changed = false
        _entries.value = _entries.value.map { e ->
            if (e.isMissed && !e.returned && ((peer != null && e.peer == peer) || (gid != null && e.gid == gid))) {
                changed = true; e.copy(returned = true)
            } else e
        }
        if (changed) save()
    }

    fun missedUnreturned(peer: String? = null, gid: String? = null): List<CallLogEntry> =
        _entries.value.filter { e ->
            e.isMissed && !e.returned && (peer == null || e.peer == peer) && (gid == null || e.gid == gid)
        }

    fun missedCount(): Int = _entries.value.count { it.isMissed && !it.returned }

    /** 最近一次通話（任何方向）對這個對話的紀錄（對話列表預覽用）。 */
    fun lastFor(peer: String? = null, gid: String? = null): CallLogEntry? =
        _entries.value.firstOrNull { e -> (peer != null && e.peer == peer) || (gid != null && e.gid == gid) }

    /** 跟這個對象有關的全部（對話串用）。 */
    fun forThread(peer: String? = null, gid: String? = null): List<CallLogEntry> =
        _entries.value.filter { e -> (peer != null && e.peer == peer) || (gid != null && e.gid == gid) }

    /**
     * 建議欄「回電提醒」只提醒一次：這裡記已被提醒（或按稍後提醒）的未接 id；
     * 回撥（returned）或已提醒過就不再出現。
     */
    private const val KEY_REMINDED = "reminded"
    fun remindedIds(c: Context): Set<String> {
        val raw = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_REMINDED, "") ?: ""
        return raw.split(',').filter { it.isNotBlank() }.toSet()
    }
    fun markReminded(c: Context, id: String) {
        val old = remindedIds(c)
        if (id in old) return
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_REMINDED, (old + id).toList().takeLast(60).joinToString(",")).apply()
    }

    /** 最新的、還沒回撥且還沒提醒過的未接（建議欄卡片：一次一張，不連環催）。 */
    fun pendingReminder(c: Context): CallLogEntry? {
        val seen = remindedIds(c)
        return _entries.value.firstOrNull { it.isMissed && !it.returned && it.id !in seen }
    }
}
