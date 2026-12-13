package com.example.voiceai.talkcore

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 登山（hike）與騎乘（ride）模組：兩者共用定位軌跡資料，代號與能力各自獨立。
 * 資料從 V2Detail.track 拆出；reading／arrived／ascent 照 V2Detail 現有規則，不改玩法。
 * 畫面上的登山、騎乘儀表樣本（HikeSimulation、RideSimulation）是展示用的合成資料，不屬於模組資料。
 */
@Serializable
data class TrackDetail(val track: List<V2Sample> = emptyList()) {
    /** 一分鐘內的最新一筆，否則 null。 */
    fun reading(now: Long) = track.lastOrNull()?.takeIf { now-it.at in 0L..60000L }
    /** 抵達判斷：最近 3 筆精度 ≤ 30 m、剩餘距離＋精度 ≤ 半徑、彼此間隔 3–30 秒，且最新一筆在一分鐘內。 */
    fun arrived(radius: Int,now: Long): Boolean {
        val recent = track.takeLast(3)
        return recent.size == 3 && reading(now) != null && recent.all { it.accuracy <= 30 && it.remaining+it.accuracy <= radius } &&
            recent.zipWithNext().all { (a,b) -> b.at-a.at in 3000L..30000L }
    }
    val ascent get() = track.zipWithNext().sumOf { (a,b) -> (b.altitude-a.altitude).coerceAtLeast(0) }
}

@Serializable
sealed class TrackAction : ModuleAction {
    /** 加一筆定位（模擬階段由畫面產生合成定位）。 */
    @Serializable data class Add(val sample: V2Sample) : TrackAction()
}

/**
 * 卡片鍵（type 參數為 hike／ride）：track.card.arrived(type)；track.card.reading(type, 公尺, 時速, 剩餘公尺)；
 * track.record(type, 爬升公尺, 筆數)。
 */
class TrackModule(override val id: String, override val needs: Set<Capability>) :
    ActivityModule<TrackDetail>, LegacyBridge<TrackDetail> {
    override val detailVersion = 1
    override val maxParticipants = 100
    override fun empty() = TrackDetail()
    override fun encode(d: TrackDetail) = Json.encodeToString(TrackDetail.serializer(),d)
    override fun decode(raw: String, version: Int): TrackDetail {
        require(version in 1..detailVersion)
        return Json.decodeFromString(TrackDetail.serializer(),raw)
    }

    override fun apply(d: TrackDetail, action: ModuleAction, ctx: ActionContext): TrackDetail {
        require(action is TrackAction) { "not a track action" }
        ctx.requireEditor()
        return when (action) {
            is TrackAction.Add -> d.copy(track = d.track + action.sample)
        }
    }

    /** 卡片要用現在時間判斷「一分鐘內」，所以另給 now；契約版的 cards 以最後一筆時間當作現在。 */
    override fun cards(e: EventView, d: TrackDetail, viewer: Int, now: Long): List<ModuleCard> {
        if (viewer !in e.audience) return emptyList()
        if (d.arrived(e.radius,now)) return listOf(ModuleCard(id,"track.card.arrived",listOf(id)))
        val s = d.reading(now) ?: return emptyList()
        return listOf(ModuleCard(id,"track.card.reading",listOf(id,"${s.metres}","${s.speed}","${s.remaining}")))
    }
    override fun cards(e: EventView, d: TrackDetail, viewer: Int) = cards(e,d,viewer,d.track.lastOrNull()?.at ?: 0L)

    override fun summary(e: EventView, d: TrackDetail) =
        RecordSummary(id,"track.record",listOf(id,"${d.ascent}","${d.track.size}"),e.going.toSet())

    override fun fromLegacy(v: V2Detail) = TrackDetail(v.track)
    override fun toLegacy(d: TrackDetail, base: V2Detail) = base.copy(track = d.track)
}

val HikeModule = TrackModule("hike",setOf(Capability.LOCATION))
val RideModule = TrackModule("ride",setOf(Capability.LOCATION,Capability.BLE_SENSOR,Capability.HEALTH))
