package com.example.voiceai.talkcore

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 高爾夫模組（代號 golf）。資料從 V2Detail.holes 拆出；規則照 V2Detail.stroke，不改玩法。
 * 球員以位置編號 0–15（A1…D4，每組 4 人）記分，不是成員 ID。
 * 畫面上的月例賽樣本（GolfSimulation）是展示用的固定資料，不屬於模組資料。
 */
@Serializable
data class GolfDetail(val holes: Map<Int,List<Int>> = emptyMap()) {
    /** 某位球員已打的洞數（桿數大於 0 的洞）。 */
    fun played(player: Int) = holes[player]?.count { it > 0 } ?: 0
    fun total(player: Int) = holes[player]?.sum() ?: 0
    /** 有成績的球員，依總桿少到多（同桿依位置）。 */
    fun leaders(): List<Int> = holes.keys.filter { played(it) > 0 }.sortedWith(compareBy({ total(it) },{ it }))
}

@Serializable
sealed class GolfAction : ModuleAction {
    /** 記某位球員某一洞（0–17）的桿數（1–99），可以改。 */
    @Serializable data class Stroke(val player: Int, val hole: Int, val strokes: Int) : GolfAction()
}

/** 卡片鍵：golf.card.leader(位置, 總桿, 洞數)；golf.record(球員數, 領先位置, 總桿)。位置參數為 0–15，畫面轉成 A1…D4。 */
object GolfModule : ActivityModule<GolfDetail>, LegacyBridge<GolfDetail> {
    override val id = "golf"
    override val detailVersion = 1
    override val needs = emptySet<Capability>()
    override val maxParticipants = 16
    override fun empty() = GolfDetail()
    override fun encode(d: GolfDetail) = Json.encodeToString(GolfDetail.serializer(),d)
    override fun decode(raw: String, version: Int): GolfDetail {
        require(version in 1..detailVersion)
        return Json.decodeFromString(GolfDetail.serializer(),raw)
    }

    override fun apply(d: GolfDetail, action: ModuleAction, ctx: ActionContext): GolfDetail {
        require(action is GolfAction) { "not a golf action" }
        ctx.requireEditor()
        return when (action) {
            is GolfAction.Stroke -> {
                require(action.player in 0..15 && action.hole in 0..17 && action.strokes in 1..99)
                val scores = d.holes[action.player]?.toMutableList() ?: MutableList(18) { 0 }
                scores[action.hole] = action.strokes
                d.copy(holes = d.holes + (action.player to scores))
            }
        }
    }

    override fun cards(e: EventView, d: GolfDetail, viewer: Int): List<ModuleCard> {
        if (viewer !in e.audience) return emptyList()
        val p = d.leaders().firstOrNull() ?: return emptyList()
        return listOf(ModuleCard(id,"golf.card.leader",listOf("$p","${d.total(p)}","${d.played(p)}")))
    }

    override fun summary(e: EventView, d: GolfDetail): RecordSummary {
        val l = d.leaders()
        val best = l.firstOrNull()
        return RecordSummary(id,"golf.record",listOf("${l.size}",best?.toString() ?: "",best?.let { "${d.total(it)}" } ?: ""),
            e.going.toSet())
    }

    override fun fromLegacy(v: V2Detail) = GolfDetail(v.holes)
    override fun toLegacy(d: GolfDetail, base: V2Detail) = base.copy(holes = d.holes)
}
