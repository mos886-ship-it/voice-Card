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
        ActivityInfo("HIKE","登山",HikeModule,listOf(FeatureSlot(DrawModule.id,false)),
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
        ActivityInfo("CARE","回診照顧",CareModule,listOf(FeatureSlot(DrawModule.id,false)),
            listOf("escort_duties","queue","meds","orders","leave_reminder","translate_call","split")),
    )

    /** 可以掛在活動上的共用服務卡。 */
    val features: List<ActivityModule<*>> = listOf(DrawModule)

    /** 群組常駐模組（掛在群組、由群組設定開關）。draw 跟活動服務卡同一個代號、同一套規則（Draw.kt）。 */
    val groupFeatures: List<GroupModule<*>> = listOf(SafetyModule,GroupDrawModule)

    val all: List<ActivityModule<*>> get() = activities.map { it.module } + features
    /** 三類模組的全部代號（活動、服務卡、群組常駐），互不重複。 */
    val ids: List<String> get() = (all.map { it.id } + groupFeatures.map { it.id }).distinct()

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
        (all.map { it.id } + groupFeatures.map { it.id }).groupBy { it }.filter { it.value.size > 1 }.keys
            .filter { id -> !(features.any { it.id == id } && groupFeatures.any { it.id == id }) }   // 服務卡可同時是群組常駐（draw）
            .forEach { out += "duplicate id $it" }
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
        fun starts() = require(Draw.canStart(ctx.actor,e.host,ctx.owner,ctx.anyoneHosts,e.going,ctx.admins)) { "cannot start" }
        return when (action) {
            is DrawAction.Ladder -> { starts(); d.ladder(ctx.actor,action.people,action.outcomes,ctx.scope,ctx.now,action.seed,action.minutes) }
            is DrawAction.Dice -> { starts(); d.dice(ctx.actor,action.people,action.dice,action.high,ctx.scope,ctx.now,action.seed,action.minutes) }
            is DrawAction.Pick -> d.pick(ctx.actor,action.lane,ctx.scope)
            DrawAction.Reveal -> d.reveal(ctx.actor,ctx.scope,ctx.now)
            DrawAction.Roll -> d.roll(ctx.actor,ctx.scope)
            is DrawAction.Settle -> d.settle(ctx.actor,action.person,action.proxy,ctx.now)
        }
    }

    override fun cards(e: EventView, d: DrawDetail, viewer: Int): List<ModuleCard> =
        if (viewer !in e.audience) emptyList() else cardsFor(d,viewer)

    /** 活動與群組共用的卡片（呼叫前已確認 viewer 在範圍內）。 */
    internal fun cardsFor(d: DrawDetail, viewer: Int): List<ModuleCard> {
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

/**
 * 群組頁的爬梯子・骰子（V2_LADDER_DICE.md 第 2b 節）：代號同活動服務卡 draw，存 groupModules[群組]["draw"]，
 * 規則直接用 DrawDetail（Draw.kt）。群組任何成員都能發起；參加者必須是群組目前成員；被移出群組就看不到也不能動。
 */
object GroupDrawModule : GroupModule<DrawDetail> {
    override val id = DrawModule.id
    override val detailVersion = DrawModule.detailVersion
    override val needs = emptySet<Capability>()
    override fun empty() = DrawModule.empty()
    override fun encode(d: DrawDetail) = DrawModule.encode(d)
    override fun decode(raw: String, version: Int) = DrawModule.decode(raw,version)

    override fun apply(d: DrawDetail, action: ModuleAction, ctx: GroupContext): DrawDetail {
        require(action is DrawAction) { "not a draw action" }
        require(ctx.actor in ctx.scope)
        return when (action) {
            is DrawAction.Ladder -> d.ladder(ctx.actor,action.people,action.outcomes,ctx.scope,ctx.now,action.seed,action.minutes)
            is DrawAction.Dice -> d.dice(ctx.actor,action.people,action.dice,action.high,ctx.scope,ctx.now,action.seed,action.minutes)
            is DrawAction.Pick -> d.pick(ctx.actor,action.lane,ctx.scope)
            DrawAction.Reveal -> d.reveal(ctx.actor,ctx.scope,ctx.now)
            DrawAction.Roll -> d.roll(ctx.actor,ctx.scope)
            is DrawAction.Settle -> d.settle(ctx.actor,action.person,action.proxy,ctx.now)
        }
    }

    override fun cards(g: GroupView, d: DrawDetail, viewer: Int): List<ModuleCard> =
        if (viewer !in g.members) emptyList() else DrawModule.cardsFor(d,viewer).filter { it.key != "draw.card.idle" }
}

/** 家庭平安可以分享的項目（第 4c 節）。平安回報同意時預設勾，其他預設不勾。 */
@Serializable
enum class ShareKind { SAFETY, LOCATION, HEALTH_DIET, HEALTH_VITALS, HEALTH_MEDS;
    companion object { val HEALTH = setOf(HEALTH_DIET,HEALTH_VITALS,HEALTH_MEDS); val DEFAULT = setOf(SAFETY) }
}

/**
 * 家庭平安的資料（v2，第 4c 節）：邀請不等於分享，受邀者自己同意並逐項勾選。
 * invites：邀請人 → 還沒回覆的受邀者；shares：分享者 → 觀看者 → 分享項目；reports：回報的人 → 最後回報時間。
 */
@Serializable
data class SafetyDetail(
    val invites: Map<Int,Set<Int>> = emptyMap(),
    val shares: Map<Int,Map<Int,Set<ShareKind>>> = emptyMap(),
    val reports: Map<Int,Long> = emptyMap()
) {
    /** sharer 分享給 viewer 的項目（不檢查群組成員，要檢查用 SafetyModule.visible）。 */
    fun shared(sharer: Int, viewer: Int): Set<ShareKind> = shares[sharer]?.get(viewer).orEmpty()
    /** 邀請 viewer 而還沒回覆的人。 */
    fun invitesFor(viewer: Int): List<Int> = invites.filter { viewer in it.value }.keys.sorted()
    /** 只留下 members 裡的人：任一方離開群組，雙方的邀請與分享一起失效。 */
    fun prune(members: Set<Int>): SafetyDetail = SafetyDetail(
        invites.filterKeys { it in members }.mapValues { it.value intersect members }.filterValues { it.isNotEmpty() },
        shares.filterKeys { it in members }.mapValues { (_,m) -> m.filterKeys { it in members }.filterValues { it.isNotEmpty() } }.filterValues { it.isNotEmpty() },
        reports.filterKeys { it in members })
    private fun withShare(sharer: Int, viewer: Int, kinds: Set<ShareKind>): SafetyDetail {
        val mine = shares[sharer].orEmpty().let { if (kinds.isEmpty()) it - viewer else it + (viewer to kinds) }
        return copy(shares = if (mine.isEmpty()) shares - sharer else shares + (sharer to mine))
    }
    private fun withoutInvite(inviter: Int, invitee: Int): SafetyDetail {
        val left = invites[inviter].orEmpty() - invitee
        return copy(invites = if (left.isEmpty()) invites - inviter else invites + (inviter to left))
    }
    internal fun invite(actor: Int, family: Set<Int>): SafetyDetail {
        var d = copy(invites = invites + (actor to (invites[actor].orEmpty() + family)))
        for (f in family) d = d.withShare(actor,f,d.shared(actor,f) + ShareKind.SAFETY)   // 規則 3：邀請人分享自己的平安回報
        return d
    }
    internal fun accept(actor: Int, inviter: Int, kinds: Set<ShareKind>): SafetyDetail =
        withoutInvite(inviter,actor).withShare(actor,inviter,kinds)
    internal fun decline(actor: Int, inviter: Int): SafetyDetail =
        withoutInvite(inviter,actor).let { it.withShare(inviter,actor,it.shared(inviter,actor) - ShareKind.SAFETY) }
    internal fun setShare(actor: Int, viewer: Int, kinds: Set<ShareKind>) = withShare(actor,viewer,kinds)
}

/** v1 存檔：回報的人自己選的家人。升級成 shares[回報的人][家人] = {SAFETY}。 */
@Serializable
private data class SafetyDetailV1(val family: Map<Int,Set<Int>> = emptyMap(), val reports: Map<Int,Long> = emptyMap()) {
    fun upgrade() = SafetyDetail(shares = family.mapValues { (_,f) -> f.associateWith { ShareKind.DEFAULT } }.filterValues { it.isNotEmpty() },reports = reports)
}

@Serializable
sealed class SafetyAction : ModuleAction {
    /** 邀請同群組的人當家人（不含自己）；送出即分享自己的平安回報給對方，不讓自己看到對方任何資料。 */
    @Serializable data class Invite(val family: Set<Int>) : SafetyAction()
    /** 受邀者同意 inviter 的邀請，逐項勾選要分享給他的項目（空集合等於拒絕）。 */
    @Serializable data class Accept(val inviter: Int, val kinds: Set<ShareKind> = ShareKind.DEFAULT) : SafetyAction()
    /** 受邀者拒絕；不通知理由，邀請人那邊只顯示「未分享」。 */
    @Serializable data class Decline(val inviter: Int) : SafetyAction()
    /** 改自己分享給 viewer 的項目；空集合＝撤回，對方立刻看不到（含過去紀錄）。 */
    @Serializable data class SetShare(val viewer: Int, val kinds: Set<ShareKind>) : SafetyAction()
    /** 報平安（記下現在時間）。 */
    @Serializable data object Report : SafetyAction()
}

/**
 * 第一個群組常駐模組：家庭平安（代號 safety，路由 groups/:id/safety）。規則見架構文件第 4c 節：
 * 邀請不等於分享、受邀者自己同意並逐項勾選、只有分享者本人能改自己的分享（群主、管理者、家長都不能代為同意）、
 * 任一方離開群組雙方的邀請與分享一起失效。未成年人同樣自己決定，程式不分年齡。
 * 卡片鍵：safety.card.self(最後回報時間或空)、safety.card.report(分享者, 時間)、safety.card.missing(分享者)、
 * safety.card.invite(邀請人)。沒有同意的項目不出現在卡片。
 */
object SafetyModule : GroupModule<SafetyDetail> {
    override val id = "safety"
    override val detailVersion = 2
    override val needs = setOf(Capability.LOCATION)
    override fun empty() = SafetyDetail()
    override fun encode(d: SafetyDetail) = moduleJson.encodeToString(SafetyDetail.serializer(),d)
    override fun decode(raw: String, version: Int): SafetyDetail {
        require(version in 1..detailVersion)
        return if (version == 1) moduleJson.decodeFromString(SafetyDetailV1.serializer(),raw).upgrade()
               else moduleJson.decodeFromString(SafetyDetail.serializer(),raw)
    }

    override fun apply(d: SafetyDetail, action: ModuleAction, ctx: GroupContext): SafetyDetail {
        require(action is SafetyAction) { "not a safety action" }
        require(ctx.actor in ctx.scope)
        val cur = d.prune(ctx.scope)
        val me = ctx.actor
        return when (action) {
            is SafetyAction.Invite -> {
                require(action.family.isNotEmpty() && me !in action.family && ctx.scope.containsAll(action.family))
                cur.invite(me,action.family)
            }
            is SafetyAction.Accept -> {
                require(me in cur.invites[action.inviter].orEmpty()) { "no invitation" }
                cur.accept(me,action.inviter,action.kinds)
            }
            is SafetyAction.Decline -> {
                require(me in cur.invites[action.inviter].orEmpty()) { "no invitation" }
                cur.decline(me,action.inviter)
            }
            is SafetyAction.SetShare -> {
                require(action.viewer != me && action.viewer in ctx.scope)
                cur.setShare(me,action.viewer,action.kinds)
            }
            SafetyAction.Report -> cur.copy(reports = cur.reports + (me to ctx.now))
        }
    }

    /** viewer 看得到 sharer 的哪些項目：兩人都還在群組，且 sharer 本人勾了。 */
    fun visible(g: GroupView, d: SafetyDetail, sharer: Int, viewer: Int): Set<ShareKind> =
        if (sharer == viewer || sharer !in g.members || viewer !in g.members) emptySet() else d.shared(sharer,viewer)

    /** 分享平安回報給 viewer 的人（兩人都還在群組）。 */
    fun watching(g: GroupView, d: SafetyDetail, viewer: Int): List<Int> =
        if (viewer !in g.members) emptyList()
        else d.shares.keys.filter { ShareKind.SAFETY in visible(g,d,it,viewer) }.sorted()

    /** 還在群組裡、邀請 viewer 而還沒回覆的人。 */
    fun invitations(g: GroupView, d: SafetyDetail, viewer: Int): List<Int> =
        if (viewer !in g.members) emptyList() else d.invitesFor(viewer).filter { it in g.members }

    /** 順序：收到的邀請 → 家人的平安 → 自己（今天頁每個群組只列前兩張，先給家人的）。 */
    override fun cards(g: GroupView, d: SafetyDetail, viewer: Int): List<ModuleCard> {
        if (viewer !in g.members) return emptyList()
        val self = ModuleCard(id,"safety.card.self",listOf(d.reports[viewer]?.toString() ?: ""),listOf(viewer))
        return invitations(g,d,viewer).map { ModuleCard(id,"safety.card.invite",listOf("$it"),listOf(it)) } +
            watching(g,d,viewer).map { p ->
                d.reports[p]?.let { ModuleCard(id,"safety.card.report",listOf("$p","$it"),listOf(p)) }
                    ?: ModuleCard(id,"safety.card.missing",listOf("$p"),listOf(p))
            } + self
    }
}
