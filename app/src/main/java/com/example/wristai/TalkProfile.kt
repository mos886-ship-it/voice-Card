package com.example.wristai

import android.content.Context
import com.example.voiceai.shared.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.util.TimeZone

/**
 * 遠距對話的個人資料與暱稱：
 * - 自己的資料（簡介、所在地、工作、也會說的語言；時區自動）存在手機，傳到大D的主機（只有好友看得到）。
 * - 好友的資料：打開對方的名片時跟主機拿（[fetch]），手機留一份。
 * - 暱稱：只存在這支手機（[setAlias]），整個 App 都顯示暱稱；名片上看得到原名。
 */
object TalkProfile {
    data class Profile(val bio: String = "", val place: String = "", val work: String = "",
                       val langs: List<String> = emptyList(), val tz: String = "") {
        fun toJson(): JSONObject = JSONObject().put("bio", bio).put("place", place).put("work", work)
            .put("langs", JSONArray(langs)).put("tz", tz)
        val isEmpty get() = bio.isBlank() && place.isBlank() && work.isBlank() && langs.isEmpty()

        companion object {
            fun from(o: JSONObject?): Profile = if (o == null) Profile() else Profile(
                o.optString("bio"), o.optString("place"), o.optString("work"),
                (o.optJSONArray("langs") ?: JSONArray()).let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } },
                o.optString("tz"))
        }
    }

    /** 對方的名片：主機給的名字、語言、ID ＋ 個人資料。 */
    data class Card(val name: String, val lang: String, val uid: String, val profile: Profile)

    private fun p(c: Context) = c.getSharedPreferences("talk_store", 0)
    private fun key(base: String, id: String) = base.hashCode().toUInt().toString(16) + "_" + id

    // ---------- 自己的 ----------
    fun mine(c: Context): Profile = runCatching { Profile.from(JSONObject(p(c).getString("my_profile", "{}")!!)) }.getOrDefault(Profile())

    /** 存自己的資料並傳到每台有身分的主機；回錯誤訊息或 null。 */
    suspend fun setMine(c: Context, prof: Profile): String? = withContext(Dispatchers.IO) {
        val withTz = prof.copy(tz = TimeZone.getDefault().id)
        p(c).edit().putString("my_profile", withTz.toJson().toString()).apply()
        var ok = false; var err: String? = null
        for (b in TalkStore.bases(c)) {
            val id = TalkStore.identity(c, b) ?: continue
            val (code, j) = runCatching { RemoteTalk.http("POST", "$b/v1/talk/profile", withTz.toJson(), contactToken = id.token) }
                .getOrElse { err = "連不到大D的主機，之後再同步".tr; continue }
            when {
                code == 200 -> ok = true
                code == 404 && j.optString("error").isBlank() -> err = "大D的主機還沒有個人資料功能：請在 Mac 上重新部署大D的主機".tr
                else -> err = j.optString("error").ifBlank { "儲存失敗".tr }
            }
        }
        if (ok || TalkStore.bases(c).isEmpty()) null else err
    }

    /** 換主機或剛拿到身分：主機上沒有自己的資料就補傳（只有時區也傳，好友才看得到當地時間）。 */
    suspend fun pushIfNeeded(c: Context, base: String) = withContext(Dispatchers.IO) {
        if (p(c).getBoolean("prof_pushed:$base", false)) return@withContext
        val id = TalkStore.identity(c, base) ?: return@withContext
        val prof = mine(c).copy(tz = TimeZone.getDefault().id)
        val ok = runCatching { RemoteTalk.http("POST", "$base/v1/talk/profile", prof.toJson(), contactToken = id.token).first == 200 }.getOrDefault(false)
        if (ok) p(c).edit().putBoolean("prof_pushed:$base", true).apply()
    }

    // ---------- 好友的 ----------
    fun cached(c: Context, base: String, id: String): Card? = runCatching {
        val o = JSONObject(p(c).getString("card:" + key(base, id), null) ?: return null)
        Card(o.optString("name"), o.optString("lang"), o.optString("uid"), Profile.from(o.optJSONObject("profile")))
    }.getOrNull()

    /** 跟主機拿對方的名片（拿不到就回手機上留的那份）。 */
    suspend fun fetch(c: Context, base: String, id: String): Card? = withContext(Dispatchers.IO) {
        val me = TalkStore.identity(c, base) ?: return@withContext cached(c, base, id)
        val res = runCatching {
            val conn = (java.net.URL("$base/v1/talk/profile/$id").openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 6_000; readTimeout = 10_000; setRequestProperty("X-Contact-Token", me.token)
            }
            try { if (conn.responseCode == 200) conn.inputStream.bufferedReader().use { it.readText() } else null } finally { conn.disconnect() }
        }.getOrNull() ?: return@withContext cached(c, base, id)
        val o = JSONObject(res)
        p(c).edit().putString("card:" + key(base, id), o.toString()).apply()
        Card(o.optString("name"), o.optString("lang"), o.optString("uid"), Profile.from(o.optJSONObject("profile")))
    }

    // ---------- 暱稱（只在這支手機） ----------
    private val _aliases = MutableStateFlow<Map<String, String>>(emptyMap())
    val aliases: StateFlow<Map<String, String>> = _aliases.asStateFlow()

    fun load(c: Context) {
        _aliases.value = p(c).all.filterKeys { it.startsWith("alias:") }.mapNotNull { (k, v) -> (v as? String)?.let { k.removePrefix("alias:") to it } }.toMap()
    }

    fun alias(base: String, id: String): String? = _aliases.value[key(base, id)]

    fun setAlias(c: Context, base: String, id: String, alias: String) {
        val k = key(base, id); val a = alias.trim().take(30)
        p(c).edit().apply { if (a.isEmpty()) remove("alias:$k") else putString("alias:$k", a) }.apply()
        _aliases.value = if (a.isEmpty()) _aliases.value - k else _aliases.value + (k to a)
    }

    /** 顯示用的名字：有暱稱用暱稱。 */
    fun display(k: TalkStore.Contact): String = alias(k.base, k.id) ?: k.name

    /** 對方的當地時間（HH:mm）和跟我差幾小時；時區不認得回 null。 */
    fun localTime(tz: String, now: Long = System.currentTimeMillis(), mine: ZoneId = ZoneId.systemDefault()): Pair<String, Int>? {
        val zone = runCatching { ZoneId.of(tz) }.getOrNull() ?: return null
        val t = Instant.ofEpochMilli(now)
        val hhmm = t.atZone(zone).let { "%02d:%02d".format(it.hour, it.minute) }
        val diff = (zone.rules.getOffset(t).totalSeconds - mine.rules.getOffset(t).totalSeconds) / 3600
        return hhmm to diff
    }
}
