package com.example.voiceai.talkcore

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 聚餐模組（代號 dinner，第 16 頁 activities/:id/meal）：訂位、點餐投票、忌口彙整、分帳、美食打卡。
 * 依 res/raw/v2_activities.json 聚餐樣本與 V2_WORK_SPLIT W5。
 * 舊資料：V2Detail.expense→expense、menu（每人菜單偏好）→diet、notes（過敏與餐廳備註）→notes。
 *
 * 權限：訂位、菜色候選、投票截止、費用、繳費標記、備註＝可編輯者（群組資料主辦、個人資料自己）；
 * 投票、自己的忌口、美食打卡＝受邀者都可以。活動結束後都不能改（取消已由閘門擋下）。
 */
@Serializable
data class MealBooking(val place: String, val seats: Int, val holdUntil: Long, val deposit: Int = 0)

@Serializable
data class MealPhoto(val by: Int, val caption: String, val at: Long)

@Serializable
data class DinnerDetail(
    val booking: MealBooking? = null,
    val dishes: List<String> = emptyList(),
    val picks: Int = 3,                              // 每人最多投幾道
    val voteUntil: Long? = null,
    val votes: Map<Int,Set<Int>> = emptyMap(),       // 人 → 投的菜色索引
    val diet: Map<Int,String> = emptyMap(),          // 人 → 忌口／過敏／偏好
    val expense: Int = 0,
    val paid: Set<Int> = emptySet(),
    val photos: List<MealPhoto> = emptyList(),
    val notes: List<String> = emptyList()
) {
    /** 菜色得票：依票數多到少（同票依候選順序）。 */
    fun tally(): List<Pair<Int,Int>> = dishes.indices.map { i -> i to votes.values.count { i in it } }
        .sortedWith(compareBy({ -it.second },{ it.first }))
    fun voteOpen(now: Long) = dishes.isNotEmpty() && (voteUntil == null || now < voteUntil)
    /** 跟 V2Detail.split 相同：餘數由前面的人多付 1 元。 */
    fun split(count: Int): List<Int> {
        require(count in 1..100 && expense >= 0)
        return List(count) { expense/count + if (it < expense%count) 1 else 0 }
    }
}

@Serializable
sealed class DinnerAction : ModuleAction {
    @Serializable data class Book(val place: String, val seats: Int, val holdUntil: Long, val deposit: Int = 0) : DinnerAction()
    @Serializable data object Unbook : DinnerAction()
    /** 設定點餐投票：候選菜色（1–20 道）、每人最多投幾道（超過菜色數就以菜色數為準）、截止時間；會清掉舊票。 */
    @Serializable data class Menu(val dishes: List<String>, val picks: Int = 3, val until: Long? = null) : DinnerAction()
    /** 投票（整組換掉）；空集合＝收回。 */
    @Serializable data class Vote(val dishes: Set<Int>) : DinnerAction()
    /** 自己的忌口／過敏；空字串＝刪除。 */
    @Serializable data class Diet(val text: String) : DinnerAction()
    @Serializable data class Expense(val total: Int) : DinnerAction()
    @Serializable data class Paid(val person: Int, val paid: Boolean) : DinnerAction()
    @Serializable data class Photo(val caption: String) : DinnerAction()
    @Serializable data class Note(val text: String) : DinnerAction()
}

/**
 * 卡片鍵：dinner.card.vote(已投人數, 受邀人數, 截止)、dinner.card.vote_me(還能投幾道)＝你還沒投；
 * dinner.card.booking(地點, 人數, 保留到)；dinner.card.split(總額, 每人, 已繳, 應繳人數)；dinner.card.unpaid＝你還沒繳；
 * dinner.record(總額, 最高票菜色, 照片數)。
 */
object DinnerModule : ActivityModule<DinnerDetail>, LegacyBridge<DinnerDetail> {
    override val id = "dinner"
    override val detailVersion = 1
    override val needs = setOf(Capability.LOCATION)
    override val maxParticipants = 100
    override fun empty() = DinnerDetail()
    override fun encode(d: DinnerDetail) = Json.encodeToString(DinnerDetail.serializer(),d)
    override fun decode(raw: String, version: Int): DinnerDetail {
        require(version in 1..detailVersion)
        return Json.decodeFromString(DinnerDetail.serializer(),raw)
    }

    override fun apply(d: DinnerDetail, action: ModuleAction, ctx: ActionContext): DinnerDetail {
        require(action is DinnerAction) { "not a dinner action" }
        require(ctx.event.phase != V2Phase.DONE) { "event done" }
        val me = ctx.actor
        return when (action) {
            is DinnerAction.Book -> {
                ctx.requireEditor()
                require(action.place.isNotBlank() && action.place.length <= 160 && action.seats in 1..100 && action.deposit in 0..9_999_999)
                d.copy(booking = MealBooking(action.place.trim(),action.seats,action.holdUntil,action.deposit))
            }
            DinnerAction.Unbook -> { ctx.requireEditor(); d.copy(booking = null) }
            is DinnerAction.Menu -> {
                ctx.requireEditor()
                require(action.dishes.size in 1..20 && action.dishes.all { it.isNotBlank() && it.length <= 40 })
                require(action.dishes.map { it.trim() }.toSet().size == action.dishes.size && action.picks in 1..20)
                d.copy(dishes = action.dishes.map { it.trim() },picks = minOf(action.picks,action.dishes.size),
                    voteUntil = action.until,votes = emptyMap())
            }
            is DinnerAction.Vote -> {
                require(d.voteOpen(ctx.now)) { "vote closed" }
                require(action.dishes.size <= d.picks && action.dishes.all { it in d.dishes.indices })
                d.copy(votes = if (action.dishes.isEmpty()) d.votes - me else d.votes + (me to action.dishes))
            }
            is DinnerAction.Diet -> {
                require(action.text.length <= 300)
                d.copy(diet = if (action.text.isBlank()) d.diet - me else d.diet + (me to action.text.trim()))
            }
            is DinnerAction.Expense -> { ctx.requireEditor(); require(action.total in 0..99_999_999); d.copy(expense = action.total) }
            is DinnerAction.Paid -> {
                ctx.requireEditor()
                require(ctx.solo || action.person in ctx.scope)
                d.copy(paid = if (action.paid) d.paid + action.person else d.paid - action.person)
            }
            is DinnerAction.Photo -> {
                require(action.caption.isNotBlank() && action.caption.length <= 60 && d.photos.size < 100)
                d.copy(photos = d.photos + MealPhoto(me,action.caption.trim(),ctx.now))
            }
            is DinnerAction.Note -> {
                ctx.requireEditor()
                require(action.text.isNotBlank() && action.text.length <= 300 && d.notes.size < 50)
                d.copy(notes = d.notes + action.text.trim())
            }
        }
    }

    /** 卡片用現在時間判斷投票是否截止；契約版以 0 代入（只看有沒有截止時間）。 */
    override fun cards(e: EventView, d: DinnerDetail, viewer: Int, now: Long): List<ModuleCard> {
        if (viewer !in e.audience) return emptyList()
        val out = mutableListOf<ModuleCard>()
        if (d.voteOpen(now)) {
            if (viewer !in d.votes) out += ModuleCard(id,"dinner.card.vote_me",listOf("${d.picks}"),urgent = true)
            out += ModuleCard(id,"dinner.card.vote",listOf("${d.votes.size}","${e.audience.size}",d.voteUntil?.toString() ?: ""))
        }
        d.booking?.let { out += ModuleCard(id,"dinner.card.booking",listOf(it.place,"${it.seats}","${it.holdUntil}")) }
        if (d.expense > 0 && e.going.isNotEmpty()) {
            val per = d.split(e.going.size).first()
            if (viewer in e.going && viewer !in d.paid) out += ModuleCard(id,"dinner.card.unpaid",listOf("$per"),urgent = true)
            out += ModuleCard(id,"dinner.card.split",listOf("${d.expense}","$per","${d.paid.count { it in e.going }}","${e.going.size}"))
        }
        return out
    }
    override fun cards(e: EventView, d: DinnerDetail, viewer: Int) = cards(e,d,viewer,0L)

    override fun summary(e: EventView, d: DinnerDetail): RecordSummary {
        val top = d.tally().firstOrNull()?.takeIf { it.second > 0 }?.let { d.dishes[it.first] } ?: ""
        return RecordSummary(id,"dinner.record",listOf("${d.expense}",top,"${d.photos.size}"),e.going.toSet())
    }

    override fun fromLegacy(v: V2Detail) = DinnerDetail(diet = v.menu,expense = v.expense,notes = v.notes)
    override fun toLegacy(d: DinnerDetail, base: V2Detail) = base.copy(menu = d.diet,expense = d.expense,notes = d.notes)
}
