package com.example.voiceai.talkcore

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** 群組／一對一聊天室的成員（主機的 _brief）。 */
data class TalkMember(val id: String, val name: String, val lang: String, val uid: String, val av: Long)

/** 聊天室（群組或一對一；[base] = 哪台主機）。 */
/** 群組活動（A7，S1 2026-12-19）：at＝毫秒。 */
data class TalkEvent(val id: String = "", val title: String = "", val at: Long = 0L, val confirmed: Int = 0, val total: Int = 0)

/** 群組「對觀看者本人」的待處理（A7）：kind＝confirm（還沒回是否參加）；eventId 是哪個活動。 */
data class TalkPending(val kind: String = "", val text: String = "", val eventId: String = "")

/** 群組活動摘要（A20／A22，S1 2026-12-19）：at＝毫秒（沒有或時間待定＝0）；status＝open／confirmed／draft／done／cancelled／archived。 */
data class GroupEvent(
    val id: String = "", val title: String = "", val sample: String = "", val status: String = "open",
    val at: Long = 0L, val poll: Boolean = false, val placeName: String = "",
    val lat: Double = 0.0, val lon: Double = 0.0,
    val going: Int = 0, val maybe: Int = 0, val declined: Int = 0, val notReplied: Int = 0,
    val host: String = "", val seriesId: String = "", val weekly: Boolean = false,
    val archivedAt: Long = 0L, val capacity: Int = 0, val fee: Double = 0.0,
) {
    val archived get() = status == "archived"
    /** 還開著、可以回覆出席的活動。 */
    val open get() = status == "open" || status == "confirmed"
}

data class TalkGroup(
    val base: String, val id: String, val name: String, val owner: String, val seq: Int, val members: List<TalkMember>,
    val dm: Boolean = false, val invited: List<TalkMember> = emptyList(),
    /** 每個成員看到第幾則（已讀）：成員 id → seq。 */
    val reads: Map<String, Int> = emptyMap(),
    /** 表情回應：訊息 seq → (成員 id → 表情)。 */
    val reacts: Map<Int, Map<String, String>> = emptyMap(),
    /** A6（S1 2026-12-19）：family／activity／friend（沒指定或舊群組＝friend）。 */
    val kind: String = "friend",
    /** A7：下一個活動（沒有＝null）。 */
    val nextEvent: TalkEvent? = null,
    /** A7：對觀看者本人待處理（尚未 yes/no 的未來活動）。 */
    val pending: List<TalkPending> = emptyList(),
    /** A17（S1 2026-12-19）：誰能發起活動（all＝全員、admin＝需管理者核准）。 */
    val canHost: String = "all",
    /** A17：好友群釘選的活動樣本快捷（dinner／hiking／cycling／badminton／golf／care／custom）。 */
    val pinnedSamples: List<String> = emptyList(),
    /** A17：活動團日期（原字串：毫秒或 YYYY-MM-DD；沒有＝空字串）。 */
    val eventDate: String = "",
    /** A17：活動團封存狀態。 */
    val archived: Boolean = false,
    val archivedAt: Long = 0L,
) {
    val key get() = "$base|$id"
    /** 活動團（Dylan 2026-12-19：兩種資料種類之一；好友群＝false）。舊 family 已正規化成 friend。 */
    val isTeam get() = kind == "activity"
    /** 好友群（長期關係、常駐）。 */
    val isFriendGroup get() = !isTeam
}

/** 一則訊息（文字、貼圖、位置、通話，或系統事件）。[at] = 毫秒。 */
data class TalkMsg(
    val seq: Int, val from: String, val name: String, val lang: String, val kind: String, val at: Long,
    val text: String? = null, val sticker: String? = null,
    val lat: Double? = null, val lon: Double? = null, val acc: Int? = null, val place: String? = null,
    val room: String? = null, val code: String? = null, val who: String? = null, val whoName: String? = null,
    /** 翻成我的語言（別人的文字；存在手機上）。 */
    val translated: String? = null,
    /** 翻譯時偵測到的原文語言（存在手機上）。 */
    val src: String? = null,
    val client: String? = null,
    /** 回覆哪一則（那則的 seq）。 */
    val re: Int? = null,
    /** 語音訊息的秒數。 */
    val dur: Int? = null,
    /**
     * 視訊邀請後來怎樣了：ended（有人加入過、已結束）／cancelled（沒人加入就關了）；null＝還在邀請或不知道。
     * 主機收到 videoend 時寫在原本那則上，手機也會從 videoend 事件補上（使用者 2026-12-08：結束或取消後邀請卡要改狀態）。
     */
    val state: String? = null,
    /** A14（S1 2026-12-19）：帳號一對一照片／影片的媒體編號（kind=photo／video）。 */
    val mediaId: String? = null,
    /** A12：貼圖包貼圖的包代號（kind=sticker；舊純代號如 e:😀 沒有）。 */
    val pack: String? = null,
    /** 這則照片／影片有縮圖。 */
    val thumb: Boolean = false,
) {
    /** 建立、邀請、加入…這種系統事件（不是有人傳的東西）。 */
    val system get() = kind !in setOf("text", "sticker", "location", "call", "video", "voice")

    /** 能回覆、按表情、搜尋的訊息（有內容的）。 */
    val content get() = kind in setOf("text", "sticker", "location", "voice") ||
        (kind in setOf("photo", "video") && mediaId != null)

    val recalledPhoto: String?
        get() = who?.takeIf { kind == "recall" && it.startsWith("photo:") }
            ?.substringAfter(':')?.takeIf(DirectChatPacket::validPhotoId)
}

/** 別人邀請我加入的群組（上線回報的 group_invites）。 */
data class TalkInvite(val base: String, val id: String, val name: String, val from: String, val fromName: String, val av: Long,
                      val members: List<String>, val kind: String = "friend", val membersCount: Int = 0)

/** 主機回應、手機存檔的 JSON ↔ 資料（兩個平台用同一份格式）。 */
object TalkProtocol {
    private val json = Json { ignoreUnknownKeys = true }

    private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.ifBlank { null }
    private fun JsonObject.str(k: String) = s(k).orEmpty()
    private fun JsonObject.int(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt() ?: 0
    private fun JsonObject.long(k: String) = (this[k] as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() } ?: 0L
    private fun JsonObject.dbl(k: String): Double? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull
    private fun JsonObject.bool(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull ?: false
    private fun JsonObject.arr(k: String): JsonArray = (this[k] as? JsonArray) ?: JsonArray(emptyList())
    /** A22：新建立只收 friend／activity；舊資料 family 一律正規化成 friend（好友群）。 */
    internal fun normKind(kind: String): String = if (kind == "family") "friend" else kind.ifBlank { "friend" }

    fun obj(text: String): JsonObject = json.parseToJsonElement(text).jsonObject

    fun member(o: JsonObject) = TalkMember(o.str("id"), o.str("name"), o.str("lang"), o.str("uid"), o.long("av"))

    /** 主機的群組 JSON（/v1/talk/groups 的一項、/accept、/dm、長輪詢的回應）。 */
    fun group(base: String, o: JsonObject) = TalkGroup(base, o.str("id"), o.str("name"), o.str("owner"), o.int("seq"),
        o.arr("members").map { member(it.jsonObject) }, o.bool("dm"), o.arr("invited").map { member(it.jsonObject) },
        (o["reads"] as? JsonObject)?.mapValues { (_, v) -> (v as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt() ?: 0 }.orEmpty(),
        (o["reacts"] as? JsonObject)?.entries?.mapNotNull { (k, v) ->
            val seq = k.toIntOrNull() ?: return@mapNotNull null
            seq to ((v as? JsonObject)?.mapValues { (_, e) -> (e as? JsonPrimitive)?.contentOrNull.orEmpty() }?.filterValues { it.isNotEmpty() }.orEmpty())
        }?.filter { it.second.isNotEmpty() }?.toMap().orEmpty(),
        normKind(o.str("kind")),
        (o["next_event"] as? JsonObject)?.let { e ->
            TalkEvent(e.str("id"), e.str("title"), e.long("at"), e.int("confirmed"), e.int("total"))
        },
        o.arr("pending").mapNotNull { p ->
            val jo = p as? JsonObject ?: return@mapNotNull null
            TalkPending(jo.str("kind"), jo.str("text"), jo.str("event_id"))
        },
        o.str("can_host").ifBlank { "all" },
        o.arr("pinned_samples").mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { v -> v.isNotBlank() } },
        o.s("event_date") ?: ((o["event_date"] as? JsonPrimitive)?.let { p -> if (p.contentOrNull == "null") null else p.contentOrNull } ?: ""),
        o.bool("archived"),
        o.long("archived_at"))

    fun group(base: String, text: String) = group(base, obj(text))

    /** /v1/talk/groups 的回應 → 清單。 */
    fun groups(base: String, text: String) = obj(text).arr("groups").map { group(base, it.jsonObject) }

    /** 一則訊息（主機的格式；手機存檔多 tr、src）。主機的 at 是秒。 */
    fun msg(o: JsonObject) = TalkMsg(
        o.int("seq"), o.str("from"), o.str("name"), o.str("lang"), o.str("kind"), ((o.dbl("at") ?: 0.0) * 1000).toLong(),
        o.s("text"), o.s("sticker"), o.dbl("lat"), o.dbl("lon"), o.dbl("acc")?.toInt(), o.s("place"),
        o.s("room"), o.s("code"), o.s("who"), o.s("who_name"), o.s("tr") ?: o.s("translated"), o.s("src"), o.s("client"),
        (o["re"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt(), (o["dur"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt(),
        o.s("state")?.takeIf { it in VIDEO_STATES },   // iOS 1.1.265 以前存的是 translated
        o.s("media_id"), o.s("pack"), o.bool("thumb"))

    /** A20／A22：單一活動摘要（events 的一項、duplicate 回包的 event）。at 主機回毫秒。 */
    fun eventSummary(o: JsonObject): GroupEvent {
        val pl = o["place"] as? JsonObject
        val rec = (o["recurrence"] as? JsonObject)?.let { it.str("freq") == "weekly" } ?: false
        val at = o.long("at")
        return GroupEvent(
            o.str("id"), o.str("title"), o.str("sample"), o.str("status").ifBlank { "open" },
            if (at > 0) at else 0L, o.bool("poll"),
            pl?.str("name").orEmpty(), pl?.dbl("lat") ?: 0.0, pl?.dbl("lon") ?: 0.0,
            o.int("going"), o.int("maybe"), o.int("declined"), o.int("not_replied"),
            o.str("host"), o.str("series_id"), rec, o.long("archived_at"), o.int("capacity"), o.dbl("fee") ?: 0.0)
    }

    /** A20：GET /v1/talk/groups/<gid>/events → 清單（依主機順序）。 */
    fun eventList(text: String) = obj(text).arr("events").map { eventSummary(it.jsonObject) }

    /** 長輪詢回應裡的 msgs。 */
    fun msgs(text: String) = obj(text).arr("msgs").map { msg(it.jsonObject) }

    fun msgs(o: JsonObject) = o.arr("msgs").map { msg(it.jsonObject) }

    /** 上線回報的 group_invites（舊主機沒有這欄 → null，呼叫的人就不動）。 */
    fun invites(base: String, presence: JsonObject): List<TalkInvite>? = (presence["group_invites"] as? JsonArray)?.map {
        val o = it.jsonObject
        TalkInvite(base, o.str("id"), o.str("name"), o.str("from"), o.str("from_name"), o.long("av"),
            o.arr("members").mapNotNull { m -> (m as? JsonPrimitive)?.contentOrNull }, normKind(o.str("kind")), o.int("members_count"))
    }

    /** 上線回報的 groups：{gid: {seq}} → {gid: seq}（沒有這欄 → null）。 */
    fun groupSeqs(presence: JsonObject): Map<String, Int>? = (presence["groups"] as? JsonObject)?.mapValues { (_, v) ->
        (v as? JsonObject)?.int("seq") ?: 0
    }

    // ---------- 手機存檔（聊天記錄） ----------
    private fun msgJson(m: TalkMsg): JsonObject = buildJsonObject {
        put("seq", m.seq); put("from", m.from); put("name", m.name); put("lang", m.lang); put("kind", m.kind); put("at", m.at / 1000.0)
        m.text?.let { put("text", it) }; m.sticker?.let { put("sticker", it) }
        m.lat?.let { put("lat", it) }; m.lon?.let { put("lon", it) }; m.acc?.let { put("acc", it) }; m.place?.let { put("place", it) }
        m.room?.let { put("room", it) }; m.code?.let { put("code", it) }; m.who?.let { put("who", it) }; m.whoName?.let { put("who_name", it) }
        m.translated?.let { put("tr", it) }; m.src?.let { put("src", it) }; m.client?.let { put("client", it) }
        m.re?.let { put("re", it) }; m.dur?.let { put("dur", it) }; m.state?.let { put("state", it) }
        m.mediaId?.let { put("media_id", it) }; m.pack?.let { put("pack", it) }; if (m.thumb) put("thumb", true)
    }

    /** 視訊邀請的結果（videoend 的 state）。 */
    val VIDEO_STATES = setOf("ended", "cancelled")

    /** 存到手機的聊天記錄（JSON 陣列）。 */
    fun saveMsgs(list: List<TalkMsg>): String = buildJsonArray { list.forEach { add(msgJson(it)) } }.toString()

    /** 讀手機存的聊天記錄；壞掉的檔案 → 空清單。 */
    fun loadMsgs(text: String): List<TalkMsg> = runCatching {
        json.parseToJsonElement(text).jsonArray.map { msg(it.jsonObject) }
    }.getOrDefault(emptyList())

    /** 換上譯文（和偵測到的語言）；Swift 用不到 Kotlin 的 copy，用這個。 */
    fun withTranslation(m: TalkMsg, translated: String?, src: String? = m.src): TalkMsg = m.copy(translated = translated, src = src)

    // ---------- 手機存檔（聊天室清單） ----------
    private fun memberJson(m: TalkMember): JsonObject = buildJsonObject {
        put("id", m.id); put("name", m.name); put("lang", m.lang); put("uid", m.uid); put("av", m.av)
    }

    /** 存到手機的聊天室清單（JSON 陣列；每項多一個 base）。 */
    fun saveGroups(list: List<TalkGroup>): String = buildJsonArray {
        list.forEach { g ->
            add(buildJsonObject {
                put("base", g.base); put("id", g.id); put("name", g.name); put("owner", g.owner); put("seq", g.seq); put("dm", g.dm)
                put("members", buildJsonArray { g.members.forEach { add(memberJson(it)) } })
                put("invited", buildJsonArray { g.invited.forEach { add(memberJson(it)) } })
                put("reads", buildJsonObject { g.reads.forEach { (k, v) -> put(k, v) } })
                put("reacts", buildJsonObject { g.reacts.forEach { (seq, who) -> put(seq.toString(), buildJsonObject { who.forEach { (k, v) -> put(k, v) } }) } })
                put("kind", g.kind)
                g.nextEvent?.let { e -> put("next_event", buildJsonObject { put("id", e.id); put("title", e.title); put("at", e.at); put("confirmed", e.confirmed); put("total", e.total) }) }
                put("pending", buildJsonArray { g.pending.forEach { p -> add(buildJsonObject { put("kind", p.kind); put("text", p.text); put("event_id", p.eventId) }) } })
            })
        }
    }.toString()

    /** 讀手機存的聊天室清單（iOS 1.1.265 以前存的格式也讀得到：欄位一樣）；壞掉的 → 空清單。 */
    fun loadGroups(text: String): List<TalkGroup> = runCatching {
        json.parseToJsonElement(text).jsonArray.map { val o = it.jsonObject; group(o.str("base"), o) }
    }.getOrDefault(emptyList())

    /** 把新拿到的訊息併進原本的（照 seq；舊的已經翻好的譯文、偵測到的語言留著），留最後 [keep] 則。 */
    fun merge(old: List<TalkMsg>, got: List<TalkMsg>, keep: Int = 2000): List<TalkMsg> {
        val bySeq = old.associateBy { it.seq }
        val merged = (old + got.map { m ->
            val prior = bySeq[m.seq]
            when {
                prior?.kind == "recalled" -> prior
                m.kind == "recalled" -> m
                prior != null -> m.copy(translated = prior.translated ?: m.translated, src = prior.src ?: m.src, state = m.state ?: prior.state)
                else -> m
            }
        }).associateBy { it.seq }
        val recalls = merged.values.filter { it.kind == "recall" }.mapNotNull { event ->
            val target = event.who?.takeIf { it.startsWith("msg:") }?.substringAfter(':')?.toIntOrNull()
            target?.let { event.from to it }
        }.toSet()
        // videoend 事件（re＝哪一則視訊邀請）：把結果標到那則邀請上；先到的算數
        val videoEnds = merged.values.filter { it.kind == "videoend" && it.re != null && it.state != null }
            .sortedBy { it.seq }.reversed().associate { it.re!! to it.state!! }
        return merged.values.sortedBy { it.seq }.takeLast(keep).map {
            if (it.kind == "video" && it.state == null && videoEnds[it.seq] != null) it.copy(state = videoEnds[it.seq])
            else if (it.kind in setOf("text", "sticker", "voice") && (it.from to it.seq) in recalls)
                it.copy(kind = "recalled", text = null, sticker = null, translated = null, src = null)
            else it
        }
    }

    @Suppress("unused") private fun JsonElement?.asObj() = this as? JsonObject
}
