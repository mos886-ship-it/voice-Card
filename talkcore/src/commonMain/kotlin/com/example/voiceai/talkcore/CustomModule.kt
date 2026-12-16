package com.example.voiceai.talkcore

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 自訂活動模組（代號 custom，第 6 張樣本）。舊存檔種類名稱是 FAMILY。
 * 共通的出席、清單、投票、佈告都在活動核心；模組本身只有活動內的「平安回報」（照 V2Workspace.report：受邀者自己回報，活動進行中才可以）。
 * 群組長期的家庭平安是另一個群組常駐模組 safety，不是這個。
 */
@Serializable
data class CustomDetail(val reports: Map<Int,Long> = emptyMap()) {
    /** 跟 V2Detail.fresh 相同：一小時內回報過。 */
    fun fresh(person: Int, now: Long) = reports[person]?.let { now-it in 0L until 3600000L } == true
}

@Serializable
sealed class CustomAction : ModuleAction {
    @Serializable data object Report : CustomAction()
}

/** 卡片鍵：custom.card.reported(一小時內回報人數, 受邀人數)；custom.card.report_me＝你還沒回報；custom.record(回報人數)。 */
object CustomModule : ActivityModule<CustomDetail>, LegacyBridge<CustomDetail> {
    override val id = "custom"
    override val detailVersion = 1
    override val needs = setOf(Capability.LOCATION)
    override val maxParticipants = 100
    override fun empty() = CustomDetail()
    override fun encode(d: CustomDetail) = Json.encodeToString(CustomDetail.serializer(),d)
    override fun decode(raw: String, version: Int): CustomDetail {
        require(version in 1..detailVersion)
        return Json.decodeFromString(CustomDetail.serializer(),raw)
    }

    override fun apply(d: CustomDetail, action: ModuleAction, ctx: ActionContext): CustomDetail {
        require(action is CustomAction) { "not a custom action" }
        require(ctx.event.phase != V2Phase.DONE) { "event done" }
        return when (action) {
            CustomAction.Report -> d.copy(reports = d.reports + (ctx.actor to ctx.now))
        }
    }

    override fun cards(e: EventView, d: CustomDetail, viewer: Int, now: Long): List<ModuleCard> {
        if (viewer !in e.audience || d.reports.isEmpty()) return emptyList()
        val fresh = e.audience.count { d.fresh(it,now) }
        val out = mutableListOf<ModuleCard>()
        if (!d.fresh(viewer,now)) out += ModuleCard(id,"custom.card.report_me")
        out += ModuleCard(id,"custom.card.reported",listOf("$fresh","${e.audience.size}"))
        return out
    }
    override fun cards(e: EventView, d: CustomDetail, viewer: Int) = cards(e,d,viewer,d.reports.values.maxOrNull() ?: 0L)

    override fun summary(e: EventView, d: CustomDetail) =
        RecordSummary(id,"custom.record",listOf("${d.reports.size}"),e.going.toSet())

    override fun fromLegacy(v: V2Detail) = CustomDetail(v.reports)
    override fun toLegacy(d: CustomDetail, base: V2Detail) = base.copy(reports = d.reports)
}
