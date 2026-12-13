package com.example.voiceai.talkcore

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * V2 模組登記表。新增一種活動或服務卡：寫一個 [ActivityModule]，加進 [ActivityModules.activities] 或 [ActivityModules.features]。
 * 外殼（V2Shell／V2Today）只透過這裡找模組。
 */
object ActivityModules {
    /**
     * 七種活動（順序＝發起頁樣本順序，與 V2LaunchDraft.sample 一致）。kind＝舊存檔的種類名稱（W3 後只供升級用）。
     * parts＝發起頁該樣本的模組勾選項代號，順序與 app 的 V2Templates.activitySamples[i].modules 一一對應（改那邊要一起改這裡）；
     * 服務卡（features，例如 draw）接在 parts 後面。
     */
    val activities: List<ActivityInfo> = listOf(
        ActivityInfo("DINNER","聚餐",DinnerModule,listOf(FeatureSlot(DrawModule.id,false)),
            listOf("attendance","booking","menu_vote","diet","split","photo_wall","meet_gps")),
        ActivityInfo("HIKE","登山",HikeModule,emptyList(),
            listOf("attendance_carpool","meet_gps_straggler","gear","weather_vote","summit_checkin","safe_return","split")),
        ActivityInfo("RIDE","騎乘",RideModule,listOf(FeatureSlot(DrawModule.id,false)),
            listOf("attendance","pace_groups","meet_supply","gear_check","gps_straggler","ride_dashboard","photo_wall","split")),
        ActivityInfo("BADMINTON","羽球",BadmintonModule,listOf(FeatureSlot(DrawModule.id,true)),
            listOf("attendance_waitlist","court","teams","scoreboard","split","gear_shuttles","photos")),
        ActivityInfo("GOLF","高爾夫",GolfModule,listOf(FeatureSlot(DrawModule.id,false)),
            listOf("attendance_waitlist","flights_tee","scorecard","net_ranking","special_awards","split","after_meal","photos")),
        // 第 6 張＝自訂活動（V2_MODULE_ARCHITECTURE 4b）。舊存檔種類名稱是 FAMILY，W3 存檔升級時改成 custom。
        ActivityInfo("FAMILY","自訂活動",CustomModule,listOf(FeatureSlot(DrawModule.id,false)),
            listOf("attendance","meet_gps","checklist","vote","split","photos","safety_report")),
        ActivityInfo("CARE","回診照顧",CareModule,emptyList(),
            listOf("escort_duties","queue","meds","orders","leave_reminder","translate_call","split")),
    )

    /** 可以掛在活動上的共用服務卡。 */
    val features: List<ActivityModule<*>> = listOf(DrawModule)

    /** 群組常駐模組（掛在群組、由群組設定開關）。 */
    val groupFeatures: List<GroupModule<*>> = listOf(SafetyModule)

    val all: List<ActivityModule<*>> get() = activities.map { it.module } + features
    /** 三類模組的全部代號（活動、服務卡、群組常駐），互不重複。 */
    val ids: List<String> get() = all.map { it.id } + groupFeatures.map { it.id }

    fun byId(id: String): ActivityModule<*>? = all.firstOrNull { it.id == id }
    fun groupById(id: String): GroupModule<*>? = groupFeatures.firstOrNull { it.id == id }
    fun activity(id: String): ActivityInfo? = activities.firstOrNull { it.module.id == id }
    /** 舊存檔（schema 1）的種類名稱 → 活動；只給 V2Migration 用。 */
    fun byLegacyKind(name: String): ActivityInfo? = activities.firstOrNull { it.legacyKind == name }
    fun forSample(sample: Int): ActivityInfo = activities[sample]
    fun sampleOf(id: String): Int = activities.indexOfFirst { it.module.id == id }

    /** 平台畫面登記表少了哪些代號（Android／iOS 測試用：回傳空才算齊）。 */
    fun missingScreens(screens: Set<String>): List<String> = ids.filter { it !in screens }

    /** 登記一致性：回傳所有問題，空清單表示正常。 */
    fun problems(): List<String> {
        val out = mutableListOf<String>()
        val ids = this.ids
        ids.groupBy { it }.filter { it.value.size > 1 }.keys.forEach { out += "duplicate id $it" }
        ids.filterNot { ID.matches(it) }.forEach { out += "bad id $it" }
        all.filter { it.detailVersion < 1 }.forEach { out += "bad version ${it.id}" }
        all.filter { it.maxParticipants !in 1..100 }.forEach { out += "bad max ${it.id}" }
        all.forEach { m ->
            @Suppress("UNCHECKED_CAST") val mm = m as ActivityModule<Any?>
            val back = runCatching { mm.decode(mm.encode(mm.empty()),mm.detailVersion) }.getOrNull()
            if (back != mm.empty()) out += "round trip ${m.id}"
            if (runCatching { mm.decode(mm.encode(mm.empty()),mm.detailVersion+1) }.isSuccess) out += "accepts future ${m.id}"
        }
        groupFeatures.forEach { m ->
            @Suppress("UNCHECKED_CAST") val mm = m as GroupModule<Any?>
            if (mm.detailVersion < 1) out += "bad version ${m.id}"
            val back = runCatching { mm.decode(mm.encode(mm.empty()),mm.detailVersion) }.getOrNull()
            if (back != mm.empty()) out += "round trip ${m.id}"
            if (runCatching { mm.decode(mm.encode(mm.empty()),mm.detailVersion+1) }.isSuccess) out += "accepts future ${m.id}"
        }
        val kinds = activities.map { it.legacyKind }
        if (kinds.toSet() != LEGACY_KINDS || kinds.size != LEGACY_KINDS.size) out += "kinds not one-to-one"
        activities.filter { it.module !is LegacyBridge<*> }.forEach { out += "no legacy bridge ${it.module.id}" }
        activities.forEach { a ->
            if (a.parts.isEmpty() || a.options.toSet().size != a.options.size) out += "bad parts ${a.module.id}"
            a.parts.filterNot { ID.matches(it) }.forEach { out += "bad part $it in ${a.module.id}" }
        }
        activities.forEach { a ->
            a.features.forEach { f -> if (features.none { it.id == f.module }) out += "unknown feature ${f.module} in ${a.module.id}" }
            if (a.features.map { it.module }.toSet().size != a.features.size) out += "repeated feature in ${a.module.id}"
        }
        return out
    }

    private val ID = Regex("[a-z][a-z0-9_]{1,23}")
    /** schema 1 存檔裡出現過的全部種類名稱（舊 V2Kind），每個都要對到一種活動。 */
    private val LEGACY_KINDS = setOf("RIDE","HIKE","BADMINTON","GOLF","FAMILY","DINNER","CARE")
}

/** 一種活動：規則模組，加上預設可掛的服務卡（defaultOn＝發起時預設勾選）。 */
data class ActivityInfo(
    /** schema 1 存檔的種類名稱（舊 V2Kind 的名字，只供升級對照）。 */
    val legacyKind: String,
    /** 活動名稱（繁中原文，畫面再翻譯）；畫面一律從這裡取，不另寫一份。 */
    val label: String,
    val module: ActivityModule<*>, val features: List<FeatureSlot> = emptyList(),
    val parts: List<String> = emptyList()
) {
    /** 發起頁勾選項的完整代號清單（parts 後接服務卡）。 */
    val options get() = parts + features.map { it.module }
}
data class FeatureSlot(val module: String, val defaultOn: Boolean)

private val moduleJson = Json { encodeDefaults = false }

/** 爬梯子・骰子的動作。seed 由平台用安全亂數產生（Android：SecureRandom().nextLong()）。 */
@Serializable
sealed class DrawAction : ModuleAction {
    @Serializable data class Ladder(val people: List<Int>, val outcomes: List<String>, val seed: Long, val minutes: Int = 10) : DrawAction()
    @Serializable data class Dice(val people: List<Int>, val dice: Int, val high: Boolean, val seed: Long, val minutes: Int = 10) : DrawAction()
    @Serializable data class Pick(val lane: Int) : DrawAction()
    @Serializable data object Reveal : DrawAction()
    @Serializable data object Roll : DrawAction()
    @Serializable data class Settle(val person: Int, val proxy: Boolean) : DrawAction()
}

/**
 * 第一個共用服務卡：爬梯子・骰子（規則在 Draw.kt）。
 * 卡片鍵（strings.json 要補，C2）：
 * draw.card.idle、draw.card.waiting(type, done, total, deadline)、draw.card.your_turn(type)、
 * draw.card.result(type, no, 結果)、draw.record(次數)；type 為 ladder／dice。
 * 爬梯子結果參數為「人:結果」以逗號串起；骰子為名次順序的人。
 */
object DrawModule : ActivityModule<DrawDetail> {
    override val id = "draw"
    override val detailVersion = 1
    override val needs = emptySet<Capability>()
    override val maxParticipants = Draw.DICE_MAX
    override fun empty() = DrawDetail()
    override fun encode(d: DrawDetail) = moduleJson.encodeToString(DrawDetail.serializer(),d)
    override fun decode(raw: String, version: Int): DrawDetail {
        require(version in 1..detailVersion)
        return moduleJson.decodeFromString(DrawDetail.serializer(),raw)
    }

    override fun apply(d: DrawDetail, action: ModuleAction, ctx: ActionContext): DrawDetail {
        require(action is DrawAction) { "not a draw action" }
        require(ctx.actor in ctx.scope)
        val e = ctx.event
        fun starts() = require(Draw.canStart(ctx.actor,e.host,ctx.owner,ctx.anyoneHosts,e.going)) { "cannot start" }
        return when (action) {
            is DrawAction.Ladder -> { starts(); d.ladder(ctx.actor,action.people,action.outcomes,ctx.scope,ctx.now,action.seed,action.minutes) }
            is DrawAction.Dice -> { starts(); d.dice(ctx.actor,action.people,action.dice,action.high,ctx.scope,ctx.now,action.seed,action.minutes) }
            is DrawAction.Pick -> d.pick(ctx.actor,action.lane,ctx.scope)
            DrawAction.Reveal -> d.reveal(ctx.actor,ctx.scope,ctx.now)
            DrawAction.Roll -> d.roll(ctx.actor,ctx.scope)
            is DrawAction.Settle -> d.settle(ctx.actor,action.person,action.proxy,ctx.now)
        }
    }

    override fun cards(e: EventView, d: DrawDetail, viewer: Int): List<ModuleCard> {
        if (viewer !in e.audience) return emptyList()
        val cur = d.current
        if (cur != null) {
            val type = typeKey(cur)
            val waiting = cur.waitingFor()
            val total = if (cur.type == DrawType.LADDER) cur.people.size else cur.people.size - cur.proxy.count { !it.value }
            val done = if (cur.type == DrawType.LADDER) cur.picks.size else total - waiting.size
            val out = mutableListOf(ModuleCard(id,"draw.card.waiting",listOf(type,"$done","$total","${cur.deadline}"),cur.people))
            if (viewer in waiting) out.add(0,ModuleCard(id,"draw.card.your_turn",listOf(type),listOf(viewer),urgent = true))
            return out
        }
        val last = d.rounds.lastOrNull() ?: return listOf(ModuleCard(id,"draw.card.idle"))
        return listOf(resultCard(last))
    }

    override fun summary(e: EventView, d: DrawDetail): RecordSummary {
        val done = d.rounds.filter { it.revealed }
        return RecordSummary(id,"draw.record",listOf("${done.size}"),done.flatMap { it.people }.toSet(),done.map { resultCard(it) })
    }

    private fun typeKey(r: DrawRound) = if (r.type == DrawType.LADDER) "ladder" else "dice"
    private fun resultCard(r: DrawRound): ModuleCard {
        val text = if (r.type == DrawType.LADDER) r.people.joinToString(",") { "$it:${r.outcomeOf(it)}" }
                   else r.result!!.joinToString(",")
        val order = if (r.type == DrawType.LADDER) r.people else r.result!!
        return ModuleCard(id,"draw.card.result",listOf(typeKey(r),"${r.no}",text),order)
    }
}

/** 家庭平安的資料：每位成員自己選要回報給哪些家人，加上最後回報時間。 */
@Serializable
data class SafetyDetail(
    val family: Map<Int,Set<Int>> = emptyMap(),   // 回報的人 → 看得到他回報的家人
    val reports: Map<Int,Long> = emptyMap()       // 回報的人 → 最後回報時間
)

@Serializable
sealed class SafetyAction : ModuleAction {
    /** 選要回報給哪些家人（群組成員、不含自己）；空集合＝不分享。 */
    @Serializable data class Choose(val family: Set<Int>) : SafetyAction()
    /** 報平安（記下現在時間）。 */
    @Serializable data object Report : SafetyAction()
}

/**
 * 第一個群組常駐模組：家庭平安（代號 safety，路由 groups/:id/safety）。目前只有空殼規則：選家人、報平安、卡片。
 * 卡片鍵（C1 要補 strings.json）：safety.card.self(最後回報時間或空)、safety.card.report(回報的人, 時間)、
 * safety.card.missing(回報的人)＝選了你但還沒報過。被移出群組的人，他的回報與他被選的關係都不再顯示。
 * 「家人」由誰選、對方要不要同意仍待產品負責人決定（架構文件第 9 節）。
 */
object SafetyModule : GroupModule<SafetyDetail> {
    override val id = "safety"
    override val detailVersion = 1
    override val needs = setOf(Capability.LOCATION)
    override fun empty() = SafetyDetail()
    override fun encode(d: SafetyDetail) = moduleJson.encodeToString(SafetyDetail.serializer(),d)
    override fun decode(raw: String, version: Int): SafetyDetail {
        require(version in 1..detailVersion)
        return moduleJson.decodeFromString(SafetyDetail.serializer(),raw)
    }

    override fun apply(d: SafetyDetail, action: ModuleAction, ctx: GroupContext): SafetyDetail {
        require(action is SafetyAction) { "not a safety action" }
        require(ctx.actor in ctx.scope)
        return when (action) {
            is SafetyAction.Choose -> {
                require(ctx.actor !in action.family && ctx.scope.containsAll(action.family))
                d.copy(family = if (action.family.isEmpty()) d.family - ctx.actor else d.family + (ctx.actor to action.family))
            }
            SafetyAction.Report -> d.copy(reports = d.reports + (ctx.actor to ctx.now))
        }
    }

    /** 看得到某人回報的條件：兩人都還在群組，且回報的人選了 viewer。 */
    fun watching(g: GroupView, d: SafetyDetail, viewer: Int): List<Int> =
        if (viewer !in g.members) emptyList()
        else d.family.filter { (p,f) -> p in g.members && viewer in f }.keys.sorted()

    override fun cards(g: GroupView, d: SafetyDetail, viewer: Int): List<ModuleCard> {
        if (viewer !in g.members) return emptyList()
        val self = ModuleCard(id,"safety.card.self",listOf(d.reports[viewer]?.toString() ?: ""),listOf(viewer))
        return listOf(self) + watching(g,d,viewer).map { p ->
            d.reports[p]?.let { ModuleCard(id,"safety.card.report",listOf("$p","$it"),listOf(p)) }
                ?: ModuleCard(id,"safety.card.missing",listOf("$p"),listOf(p))
        }
    }
}
