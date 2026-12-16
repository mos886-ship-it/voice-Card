package com.example.voiceai.talkcore

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 回診照顧模組（代號 care，第 17 頁 activities/:id/care）：陪診分工、候診進度、用藥清單、醫囑整理。
 * 依 res/raw/v2_activities.json 回診樣本與 V2_WORK_SPLIT W5。
 * 舊資料：V2Detail.companions→companions、notes（藥單與醫囑來源）→notes。
 *
 * 權限：
 * - 陪診名單、分工、備註＝可編輯者（群組資料主辦、個人資料自己）。
 * - 候診進度、用藥清單、新增醫囑＝主辦或陪診者。
 * - 醫囑要「陪診者」確認後才同步給其他家人；陪診者自己手寫的醫囑直接算確認。AI 整理的一律要陪診者確認（人工與 AI 清楚區隔）。
 * - 健康資料只給受邀的指定家人看（閘門已限受邀範圍）；未確認的醫囑只有主辦與陪診者看得到。
 */
@Serializable enum class OrderSource { MANUAL, AI }

@Serializable
data class CareOrder(val text: String, val by: Int, val source: OrderSource, val at: Long, val confirmedBy: Int? = null) {
    val confirmed get() = confirmedBy != null
}

@Serializable
data class CareMed(val name: String, val dose: String = "", val note: String = "")

@Serializable
data class CareQueue(val number: Int, val current: Int, val at: Long)

@Serializable
data class CareDetail(
    val companions: Set<Int> = emptySet(),
    val duties: Map<Int,String> = emptyMap(),        // 人 → 分工（領藥、接送、在家顧…）
    val queue: CareQueue? = null,
    val meds: List<CareMed> = emptyList(),
    val orders: List<CareOrder> = emptyList(),
    val notes: List<String> = emptyList()
) {
    /** viewer 看得到的醫囑：主辦與陪診者看全部，其他家人只看已確認的。 */
    fun ordersFor(viewer: Int, host: Int) =
        if (viewer == host || viewer in companions) orders else orders.filter { it.confirmed }
    /** 前面還有幾號。 */
    val ahead get() = queue?.let { (it.number-it.current).coerceAtLeast(0) }
}

@Serializable
sealed class CareAction : ModuleAction {
    @Serializable data class Escort(val person: Int, val on: Boolean) : CareAction()
    /** 分工；空字串＝取消。 */
    @Serializable data class Duty(val person: Int, val task: String) : CareAction()
    @Serializable data class Queue(val number: Int, val current: Int) : CareAction()
    @Serializable data class AddMed(val name: String, val dose: String = "", val note: String = "") : CareAction()
    @Serializable data class RemoveMed(val index: Int) : CareAction()
    @Serializable data class AddOrder(val text: String, val source: OrderSource = OrderSource.MANUAL) : CareAction()
    @Serializable data class ConfirmOrder(val index: Int) : CareAction()
    @Serializable data class Note(val text: String) : CareAction()
}

/**
 * 卡片鍵：care.card.queue(看診號, 目前號, 前面幾號)；care.card.confirm(待確認醫囑數)＝陪診者要確認；
 * care.card.orders(已確認醫囑數)；care.card.duty(分工)＝你的分工；care.record(陪診人數, 醫囑數, 用藥數)。
 */
object CareModule : ActivityModule<CareDetail>, LegacyBridge<CareDetail> {
    override val id = "care"
    override val detailVersion = 1
    override val needs = emptySet<Capability>()
    override val maxParticipants = 100
    override fun empty() = CareDetail()
    override fun encode(d: CareDetail) = Json.encodeToString(CareDetail.serializer(),d)
    override fun decode(raw: String, version: Int): CareDetail {
        require(version in 1..detailVersion)
        return Json.decodeFromString(CareDetail.serializer(),raw)
    }

    override fun apply(d: CareDetail, action: ModuleAction, ctx: ActionContext): CareDetail {
        require(action is CareAction) { "not a care action" }
        require(ctx.event.phase != V2Phase.DONE) { "event done" }
        val me = ctx.actor
        fun helper() = require(ctx.solo || me == ctx.event.host || me in d.companions) { "host or companion only" }
        fun member(p: Int) = require(if (ctx.solo) p == me else p in ctx.scope) { "not invited" }
        return when (action) {
            is CareAction.Escort -> {
                ctx.requireEditor(); member(action.person)
                d.copy(companions = if (action.on) d.companions + action.person else d.companions - action.person)
            }
            is CareAction.Duty -> {
                ctx.requireEditor(); member(action.person); require(action.task.length <= 40)
                d.copy(duties = if (action.task.isBlank()) d.duties - action.person else d.duties + (action.person to action.task.trim()))
            }
            is CareAction.Queue -> {
                helper(); require(action.number in 1..9999 && action.current in 0..9999)
                d.copy(queue = CareQueue(action.number,action.current,ctx.now))
            }
            is CareAction.AddMed -> {
                helper()
                require(action.name.isNotBlank() && action.name.length <= 60 && action.dose.length <= 60 && action.note.length <= 200 && d.meds.size < 50)
                d.copy(meds = d.meds + CareMed(action.name.trim(),action.dose.trim(),action.note.trim()))
            }
            is CareAction.RemoveMed -> { helper(); require(action.index in d.meds.indices); d.copy(meds = d.meds.filterIndexed { i,_ -> i != action.index }) }
            is CareAction.AddOrder -> {
                helper(); require(action.text.isNotBlank() && action.text.length <= 500 && d.orders.size < 100)
                val auto = action.source == OrderSource.MANUAL && me in d.companions
                d.copy(orders = d.orders + CareOrder(action.text.trim(),me,action.source,ctx.now,if (auto) me else null))
            }
            is CareAction.ConfirmOrder -> {
                require(me in d.companions) { "companion only" }
                val o = d.orders.getOrNull(action.index)
                require(o != null && !o.confirmed)
                d.copy(orders = d.orders.mapIndexed { i,it -> if (i == action.index) it.copy(confirmedBy = me) else it })
            }
            is CareAction.Note -> {
                ctx.requireEditor(); require(action.text.isNotBlank() && action.text.length <= 300 && d.notes.size < 50)
                d.copy(notes = d.notes + action.text.trim())
            }
        }
    }

    override fun cards(e: EventView, d: CareDetail, viewer: Int): List<ModuleCard> {
        if (viewer !in e.audience) return emptyList()
        val out = mutableListOf<ModuleCard>()
        val pending = d.orders.count { !it.confirmed }
        if (viewer in d.companions && pending > 0) out += ModuleCard(id,"care.card.confirm",listOf("$pending"),urgent = true)
        d.duties[viewer]?.let { out += ModuleCard(id,"care.card.duty",listOf(it),listOf(viewer)) }
        d.queue?.let { out += ModuleCard(id,"care.card.queue",listOf("${it.number}","${it.current}","${d.ahead}")) }
        val ok = d.orders.count { it.confirmed }
        if (ok > 0) out += ModuleCard(id,"care.card.orders",listOf("$ok"))
        return out
    }

    override fun summary(e: EventView, d: CareDetail) = RecordSummary(id,"care.record",
        listOf("${d.companions.size}","${d.orders.count { it.confirmed }}","${d.meds.size}"),d.companions + d.duties.keys)

    override fun fromLegacy(v: V2Detail) = CareDetail(companions = v.companions,notes = v.notes)
    override fun toLegacy(d: CareDetail, base: V2Detail) = base.copy(companions = d.companions,notes = d.notes)
}
