package com.example.voiceai.talkcore

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 發起頁草稿（schema 2）：活動代號＋勾選項代號（ActivityInfo.options），不再存樣本與勾選索引。
 * legacyModules：舊檔索引超出範圍時原樣保留（升級時才會有）。畫面仍用樣本序號與索引操作，經 [of]／[sample]／[modules] 轉換。
 * Synthetic identities only. Never accept this object or its actor as a network credential.
 */
@Serializable
data class V2LaunchDraft(val module:String,val parts:List<String>,val time:Int,val scope:Int,val legacyModules:List<Int>? = null) {
    private val info get() = requireNotNull(ActivityModules.activity(module)) { "unknown module $module" }
    val sample get() = ActivityModules.sampleOf(module)
    val modules get() = legacyModules ?: parts.map { info.options.indexOf(it) }.filter { it >= 0 }
    companion object {
        /** 畫面用：樣本序號＋勾選索引 → 代號。 */
        fun of(sample:Int,modules:List<Int>,time:Int,scope:Int): V2LaunchDraft {
            val info = ActivityModules.forSample(sample)
            val ok = modules.all { it in info.options.indices }
            return V2LaunchDraft(info.module.id,modules.filter { it in info.options.indices }.map { info.options[it] },time,scope,
                if (ok) null else modules)
        }
    }
}

@Serializable
data class V2Group(
    val id: Int, val name: String, val owner: Int, val members: Set<Int> = setOf(owner),
    val invited: Set<Int> = emptySet(), val expires: Long, val anyoneHosts: Boolean = true,
    val assistants: Boolean = false, val friendsOnly: Boolean = false, val pinnedTemplates:Set<Int> = emptySet(),
    /** 管理者（V2_ROLES.md，W8）；順序＝指派順序（群主退出時交給最早被指派的）。舊存檔讀進來為空。 */
    val admins: Set<Int> = emptySet(),
    /** 開啟時只有群主與管理者能邀請新成員。 */
    val adminsInvite: Boolean = false
) {
    /** 群主或管理者。 */
    fun manages(p: Int) = p == owner || p in admins
    /** 能不能邀請新成員。 */
    fun canInvite(p: Int) = p in members && (manages(p) || !adminsInvite)
    /** 能不能發起活動。 */
    fun canHost(p: Int) = p in members && (manages(p) || anyoneHosts)
}

enum class V2Phase { OPEN, CONFIRMED, RUNNING, DONE, CANCELLED }
enum class V2Vote { YES, NO, SKIP }

@Serializable
data class V2Event(
    val id: Int, val group: Int, val host: Int,
    /** 活動模組代號（dinner、hike、ride、badminton、golf、custom、care）。 */
    val module: String,
    val title: String, val day: Long, val place: String, val minimum: Int, val limit: Int,
    val audience: Set<Int>, val series: Int = id, val phase: V2Phase = V2Phase.OPEN,
    val previous: V2Phase = phase, val cancelledAt: Long? = null,
    val queue: List<Int> = emptyList(), val votes: Map<Int,V2Vote> = emptyMap(),
    val reminders: Map<Int,Long> = emptyMap(), val version: Int = 0,
    val checklist: List<String> = emptyList(), val checked: Set<Int> = emptySet(),
    val board: List<String> = emptyList(),
    /** 活動模組的群組資料；null＝還沒有資料（模組的 empty()）。 */
    val data: StoredModule? = null,
    /** 舊檔的 V2Detail 混到別的活動欄位時原樣保留（只在升級時出現，降級還原）。 */
    val legacyDetail: V2Detail? = null,
    val radius: Int = 100,
    /** 掛在活動上的服務卡資料（代號 → StoredModule），例如 draw。 */
    val features: Map<String,StoredModule> = emptyMap()
) {
    val info: ActivityInfo get() = requireNotNull(ActivityModules.activity(module)) { "unknown module $module" }
    /** 這種活動能不能掛爬梯子・骰子（依登記表 ActivityInfo.features）。 */
    val drawEnabled get() = info.features.any { it.module == DrawModule.id }
    val draw: DrawDetail get() = features[DrawModule.id]?.let { DrawModule.decode(it.detail,it.version) } ?: DrawDetail()
    val going get() = queue.take(limit)
    val waiting get() = queue.drop(limit)
    val active get() = phase == V2Phase.OPEN || phase == V2Phase.CONFIRMED
    val approved get() = votes.values.count { it == V2Vote.YES } >= minimum &&
        votes.values.count { it == V2Vote.YES } > votes.values.count { it == V2Vote.NO }
    fun canRemind(person: Int, now: Long, cooldown: Long) =
        phase == V2Phase.OPEN && person in audience && person !in votes &&
            (reminders[person]?.let { now - it >= cooldown } ?: true)
}

@Serializable
data class V2Proposal(val event: Int, val version: Int, val actor: Int, val text: String, val expires: Long)

@Serializable
data class V2Sticker(val draft: String,val file: String,val label: String)
/** 群組佈告欄的一則貼文。author＝0 表示大D（系統，例如抽籤揭曉）。 */
@Serializable
data class V2Post(val id: Int, val author: Int, val text: String, val at: Long, val pinned: Boolean = false, val photos: List<String> = emptyList())

@Serializable
data class V2Message(val id:Int,val group:Int,val author:Int,val text:String,
                     val sticker:V2Sticker?=null,val reply:Int?=null,val recalled:Boolean=false,val sentAt:Long=0,
                     val language:String="",val client:String?=null,val imageId:String?=null)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class V2Workspace(
    /** 一律寫出：舊檔（schema 1）沒有這個欄位。 */
    @EncodeDefault val schema: Int = V2Migration.CURRENT, val revision: Long = 0, val next: Int = 1,
    val groups: List<V2Group> = emptyList(), val events: List<V2Event> = emptyList(),
    val proposals: List<V2Proposal> = emptyList(),
    /** 個人資料："人:活動" → 該活動模組的資料。 */
    val personal: Map<String,StoredModule> = emptyMap(),
    /** 舊檔裡找不到活動的個人資料，原樣保留（升級時才會有）。 */
    val personalLegacy: Map<String,V2Detail> = emptyMap(),
    val friends: Set<Int> = emptySet(), val friendRequests: Set<Int> = emptySet(),
    val meals: List<V2Meal> = emptyList(), val symbols: Map<Int,String> = emptyMap(),
    val sampleFriends:Map<Int,Map<Int,Boolean>> = emptyMap(),
    val launchDrafts:Map<String,V2LaunchDraft> = emptyMap(),
    val hikingJoined:Set<Int> = emptySet(),
    val hikingConfirmed:Set<Int> = emptySet(),
    val likes: Map<Int,Set<Int>> = emptyMap(),
    val suggestions: Map<Int,Map<Int,Int>> = emptyMap(),
    val messages: List<V2Message> = emptyList(),
    val chatReads: Map<Int,Map<Int,Int>> = emptyMap(),
    val chatSuggestions: Map<Int,Boolean> = emptyMap(),
    val enabled: Map<Int,Set<String>> = emptyMap(),
    val permissions: Map<Int,Set<String>> = emptyMap(),
    /** 群組常駐模組資料：群組 ID → 代號 → 資料（例如 safety，C1 起用）。 */
    val groupModules: Map<Int,Map<String,StoredModule>> = emptyMap(),
    /** 群組佈告欄：群組 ID → 貼文（W7 抽籤揭曉、W8 置頂與刪文）。舊檔沒有這欄，讀進來為空。 */
    val groupPosts: Map<Int,List<V2Post>> = emptyMap()
) {
    fun encode() = Json.encodeToString(serializer(), this)
    companion object {
        /** 讀檔：舊檔（schema 1）先經 V2Migration 升級；格式不對丟 IllegalArgumentException。 */
        fun decode(raw: String) = Json.decodeFromString(serializer(), V2Migration.upgrade(raw)).also { require(it.schema == V2Migration.CURRENT) }
        fun pair(a: Int, b: Int): Int {
            require(a in 1..99 && b in 1..99 && a != b)
            return a * 100 + b
        }
    }
    // Stable order of the seven bundled simulation cards. Snoozing a vote keeps it open.
    fun like(actor:Int,index:Int):V2Workspace {
        require(index in 0..3)
        val current=likes[actor].orEmpty()
        return copy(likes=likes+(actor to if(index in current) current-index else current+index))
    }
    fun chooseSuggestion(actor:Int,index:Int,option:Int):V2Workspace {
        val choices=suggestions[actor].orEmpty()
        require(index in 0..6 && option in 0 until listOf(3,4,3,2,2,2,2)[index])
        require(index!=0 || option!=0)
        if(index in choices && !(index==1 && choices[index]==3)) return this
        return copy(suggestions=suggestions+(actor to (choices+(index to option))))
    }
    fun resolved(actor:Int,index:Int) = suggestions[actor]?.get(index)?.let {index!=1 || it!=3} ?: false
    fun remaining(actor:Int) = (0..6).count { !resolved(actor,it) }
    fun confirmations(actor:Int) = listOf(1,2,6).count { !resolved(actor,it) }
    fun activate(actor:Int,draft:String):V2Workspace {
        val ids=enabled[actor].orEmpty()
        return copy(enabled=enabled+(actor to if(draft in ids) ids-draft else ids+draft))
    }
    fun chat(actor:Int,id:Int):List<V2Message> {
        require(canChat(actor,id))
        return messages.filter { it.group==id }
    }
    fun send(actor:Int,id:Int,text:String,sticker:V2Sticker?=null,reply:Int?=null,sentAt:Long=0,
             language:String="",client:String?=null,imageId:String?=null):V2Workspace {
        val history=chat(actor,id)
        if(client!=null){
            require(client.length in 1..128)
            if(history.any{it.author==actor && it.client==client})return this
        }
        require(reply==null || history.any {it.id==reply && !it.recalled})
        if(imageId!=null){
            require(sticker==null && imageId.matches(Regex("[a-f0-9]{32}")))
            require(text.isEmpty())
        } else if(sticker!=null) {
            require(sticker.draft in enabled[actor].orEmpty() && sticker.label.length in 1..40)
            require(sticker.file.matches(Regex("[0-9]{1,2}[.]png")))
        } else require(text.isNotBlank() && text.length<=300)
        val item=V2Message(next,id,actor,if(imageId!=null)"📷" else sticker?.let {"["+it.label+"]"} ?: text.trim(),
            sticker,reply,sentAt=sentAt,language=language,client=client,imageId=imageId)
        return copy(next=next+1,messages=messages+item)
    }
    fun recall(actor:Int,id:Int,message:Int):V2Workspace {
        val item=chat(actor,id).single {it.id==message}
        require(item.author==actor)
        return copy(messages=messages.map {if(it.id==message) it.copy(text="",sticker=null,imageId=null,recalled=true) else it})
    }
    fun pendingFriends(actor:Int) = 2 - sampleFriends[actor].orEmpty().size
    fun answerSample(actor:Int,id:Int,accept:Boolean):V2Workspace {
        val answers=sampleFriends[actor].orEmpty()
        if(id !in 0..1 || id in answers) return this
        return copy(sampleFriends=sampleFriends+(actor to (answers+(id to accept))))
    }
    fun linked(a: Int,b: Int) = pair(a,b) in friends || pair(b,a) in friends
    fun friend(a: Int,b: Int, accept: Boolean): V2Workspace {
        require(!linked(a,b))
        if (!accept) return copy(friendRequests = friendRequests + pair(a,b))
        require(pair(b,a) in friendRequests)
        return copy(friends = friends + pair(b,a), friendRequests = friendRequests - pair(b,a) - pair(a,b))
    }
    fun create(actor: Int, name: String, invited: Set<Int>, now: Long, anyone: Boolean, ai: Boolean, pins:Set<Int> = emptySet()): V2Workspace {
        require(pins.all {it in 0..5})
        require(name.isNotBlank() && name.length <= 80 && actor !in invited)
        return copy(next = next+1, groups = groups + V2Group(next,name.trim(),actor,
            invited = invited, expires = now+86400000, anyoneHosts = anyone, assistants = ai, pinnedTemplates = pins))
    }
    fun group(actor: Int,id: Int) = groups.single { it.id == id && actor in it.members }
    fun visible(actor: Int) = events.filter { e -> actor in e.audience && groups.any { it.id == e.group && actor in it.members } }
    fun activeInvites(actor:Int,now:Long) = groups.filter { actor in it.invited && now<it.expires }
    fun respond(actor: Int,id: Int,now: Long,accept: Boolean): V2Workspace {
        val g = groups.single { it.id == id }
        if (actor in g.members && accept) return this
        require(actor in g.invited && now < g.expires)
        return replace(g.copy(invited = g.invited - actor, members = if (accept) g.members + actor else g.members))
    }
    private fun replace(g: V2Group) = copy(groups = groups.map { if (it.id == g.id) g else it })
    /** 邀請：群主、管理者、成員都能邀（設定「只有管理者能邀請」時只有群主與管理者）。 */
    fun invite(actor: Int,id: Int,targets: Set<Int>,now: Long): V2Workspace {
        val g = group(actor,id)
        require(g.canInvite(actor) && targets.none { it in g.members })
        return replace(g.copy(invited = targets, expires = now+86400000))
    }
    /** 移除成員：群主可移除任何人；管理者只能移除一般成員（不能動群主與其他管理者）。 */
    fun remove(actor: Int,id: Int,target: Int): V2Workspace {
        val g = group(actor,id)
        require(target != actor && target in g.members && target != g.owner)
        require(actor == g.owner || (actor in g.admins && target !in g.admins)) { "cannot remove" }
        return drop(g,target,g.owner)                                          // V2_ROLES 第 5 節第 5 點：主辦的活動交給群主
    }
    /** 有人離開群組：他主辦的活動交給 heir（現有行為），heir 不在受邀名單的活動取消；他的管理者身分一併拿掉。 */
    private fun drop(g: V2Group,target: Int,heir: Int): V2Workspace =
        replace(g.copy(members = g.members-target,admins = g.admins-target)).copy(events = events.map { e ->
            if (e.group != g.id || target !in e.audience) e else e.copy(
                host = if (e.host == target) heir else e.host, audience = e.audience-target,
                queue = e.queue-target, votes = e.votes-target, version = e.version+1)
        }.map { e -> if (e.group == g.id && e.host == heir && heir !in e.audience && e.phase != V2Phase.CANCELLED)
            e.copy(phase = V2Phase.CANCELLED) else e })

    /**
     * 退出群組。群主退出：交給最早被指派的管理者；沒有管理者交給最早加入的成員；群組沒有其他人時解散（V2_ROLES 第 5 節第 4 點）。
     */
    fun leave(actor: Int,id: Int): V2Workspace {
        val g = group(actor,id)
        if (actor != g.owner) return drop(g,actor,g.owner)
        val heir = g.admins.firstOrNull { it in g.members && it != actor } ?: g.members.firstOrNull { it != actor }
            ?: return dissolved(id)
        val handed = replace(g.copy(owner = heir,admins = g.admins-heir))
        return handed.drop(handed.groups.single { it.id == id },actor,heir)
    }
    /** 轉移群主（只有群主）。原群主變一般成員。 */
    fun transferOwner(actor: Int,id: Int,to: Int): V2Workspace {
        val g = group(actor,id)
        require(actor == g.owner && to != actor && to in g.members)
        return replace(g.copy(owner = to,admins = g.admins-to))
    }
    /** 指派或撤銷管理者（只有群主）。 */
    fun setAdmin(actor: Int,id: Int,target: Int,admin: Boolean): V2Workspace {
        val g = group(actor,id)
        require(actor == g.owner && target != g.owner && target in g.members)
        return replace(g.copy(admins = if (admin) g.admins+target else g.admins-target))
    }
    /** 改群組名稱（群主、管理者）。 */
    fun rename(actor: Int,id: Int,name: String): V2Workspace {
        val g = group(actor,id)
        require(g.manages(actor) && name.isNotBlank() && name.length <= 80)
        return replace(g.copy(name = name.trim()))
    }
    /** 群組設定：誰能發起活動、誰能邀請、AI 助理（群主、管理者）。 */
    fun configure(actor: Int,id: Int,anyoneHosts: Boolean,adminsInvite: Boolean,assistants: Boolean): V2Workspace {
        val g = group(actor,id)
        require(g.manages(actor))
        return replace(g.copy(anyoneHosts = anyoneHosts,adminsInvite = adminsInvite,assistants = assistants))
    }
    /** 解散群組（只有群主）：群組、群組常駐資料與佈告一起拿掉，活動跟著看不到。 */
    fun dissolve(actor: Int,id: Int): V2Workspace {
        val g = group(actor,id)
        require(actor == g.owner)
        return dissolved(id)
    }
    private fun dissolved(id: Int) = copy(groups = groups.filter { it.id != id },
        groupModules = groupModules - id,groupPosts = groupPosts - id,
        events = events.map { if (it.group == id && it.phase != V2Phase.DONE) it.copy(phase = V2Phase.CANCELLED) else it })
    /** 發起活動：module＝活動代號（ActivityModules.activities）。人數上限依模組（高爾夫 16，其他 100）。 */
    fun launch(actor: Int,group: Int,module: String,title: String,day: Long,place: String,
               minimum: Int,limit: Int,audience: Set<Int>,weeks: Int = 1,radius: Int = 100): V2Workspace {
        val g = group(actor,group)
        val info = requireNotNull(ActivityModules.activity(module)) { "unknown module $module" }
        require(g.canHost(actor))
        require(actor in audience && g.members.containsAll(audience))
        require(title.isNotBlank() && title.length <= 100 && place.length <= 160)
        require(minimum in 1..limit && minimum <= audience.size && limit in 1..info.module.maxParticipants)
        require(weeks in 1..12 && radius in listOf(50,100,200))
        return copy(next = next+weeks, events = events + (0 until weeks).map { i ->
            V2Event(next+i,group,actor,module,title.trim(),day+7*i,place.trim(),minimum,limit,audience,
                series = next,radius = radius)
        })
    }
    fun repeat(actor: Int,id: Int,day: Long): V2Workspace {
        val e = visible(actor).single { it.id == id }
        require(e.host == actor)
        return launch(actor,e.group,e.module,e.title,day,e.place,e.minimum,e.limit,e.audience,radius=e.radius)
    }
    private fun change(actor: Int,id: Int,hostOnly: Boolean = false, edit: (V2Event)->V2Event): V2Workspace {
        val e = visible(actor).single { it.id == id }
        require(!hostOnly || actor == e.host)
        val updated = edit(e)
        if (updated == e) return this
        return copy(events = events.map { if (it.id == id) updated.copy(version = e.version+1) else it })
    }
    fun attend(actor: Int,id: Int,yes: Boolean) = change(actor,id) {
        require(it.active)
        it.copy(queue = if (yes) (it.queue+actor).distinct() else it.queue-actor)
    }
    fun vote(actor: Int,id: Int,vote: V2Vote) = change(actor,id) {
        require(it.phase == V2Phase.OPEN)
        it.copy(votes = it.votes + (actor to vote))
    }
    fun remind(actor: Int,id: Int,now: Long,quiet: Boolean,cooldown: Long) = change(actor,id,true) { e ->
        require(!quiet && cooldown > 0 && e.phase == V2Phase.OPEN)
        e.copy(reminders = e.reminders + e.audience.filter { it != actor && e.canRemind(it,now,cooldown) }.associateWith { now })
    }
    fun advance(actor: Int,id: Int) = change(actor,id,true) { e ->
        val phase = when(e.phase) {
            V2Phase.OPEN -> { require(e.approved && e.going.size >= e.minimum); V2Phase.CONFIRMED }
            V2Phase.CONFIRMED -> { require(e.going.size >= e.minimum); V2Phase.RUNNING }
            V2Phase.RUNNING -> V2Phase.DONE
            else -> error("closed")
        }
        e.copy(phase = phase)
    }
    fun reschedule(actor: Int,id: Int,day: Long,series: Boolean): V2Workspace {
        val e = visible(actor).single { it.id == id }
        require(actor == e.host && e.active)
        return events.filter { it.id == id || (series && it.series == e.series && it.active) }.fold(this) { state,item ->
            state.change(actor,item.id,true) { it.copy(day = it.day + day-e.day, votes = emptyMap(),
                phase = V2Phase.OPEN, queue = emptyList(), reminders = emptyMap()) }
        }
    }
    /** 取消活動：主辦、群主、管理者。 */
    fun cancel(actor: Int,id: Int,now: Long) = change(actor,id) {
        require(actor == it.host || group(actor,it.group).manages(actor)) { "cannot cancel" }
        require(it.active || it.phase == V2Phase.RUNNING)
        it.copy(previous = it.phase, phase = V2Phase.CANCELLED, cancelledAt = now)
    }
    /** 轉移主辦（只有主辦）：交給同活動、仍在群組的受邀者。 */
    fun transferHost(actor: Int,id: Int,to: Int) = change(actor,id,true) {
        require(to != actor && to in it.audience && to in group(actor,it.group).members)
        require(it.active || it.phase == V2Phase.RUNNING)
        it.copy(host = to)
    }
    /** 能取消的人（主辦、群主、管理者）24 小時內都能復原。 */
    fun restore(actor: Int,id: Int,now: Long) = change(actor,id) {
        require(actor == it.host || group(actor,it.group).manages(actor)) { "cannot restore" }
        require(it.phase == V2Phase.CANCELLED && now - requireNotNull(it.cancelledAt) in 0L until 86400000L)
        it.copy(phase = it.previous, cancelledAt = null)
    }
    fun add(actor: Int,id: Int,text: String,task: Boolean) = change(actor,id,true) {
        require(it.phase !in listOf(V2Phase.CANCELLED,V2Phase.DONE) && text.isNotBlank() && text.length <= 300)
        if (task) it.copy(checklist = it.checklist + text.trim()) else it.copy(board = it.board + text.trim())
    }
    fun check(actor: Int,id: Int,index: Int) = change(actor,id) {
        require(index in it.checklist.indices && (it.active || it.phase == V2Phase.RUNNING))
        it.copy(checked = if (index in it.checked) it.checked-index else it.checked+index)
    }
    fun propose(actor: Int,id: Int,text: String,now: Long): V2Workspace {
        val e = visible(actor).single { it.id == id }
        require(e.host == actor && group(actor,e.group).assistants && text.isNotBlank() && text.length <= 300)
        require(e.active && "board" in permissions[actor].orEmpty())
        val proposal = V2Proposal(id,e.version,actor,text.trim(),now+3600000)
        return copy(proposals = proposals.filterNot { it.event == id } + proposal)
    }
    fun decide(actor: Int,p: V2Proposal,accept: Boolean,now: Long): V2Workspace {
        require(p in proposals && p.actor == actor)
        val state = copy(proposals = proposals-p)
        if (!accept) return state
        val e = visible(actor).single { it.id == p.event }
        require(e.version == p.version && now < p.expires && group(actor,e.group).assistants)
        require("board" in permissions[actor].orEmpty())
        return state.add(actor,e.id,p.text,false)
    }
    /**
     * 爬梯子・骰子：經權限閘門與 DrawModule 規則；這一步讓某一筆揭曉時，用 describe 產生的文字加一則活動佈告
     * （任何參加者觸發的揭曉都會寫，不限主辦）。seed 請用 SecureRandom。
     */
    fun draw(actor: Int,id: Int,action: DrawAction,now: Long,describe: (DrawRound) -> String): V2Workspace {
        val ctx = ActionContext.of(this,id,actor,now)
        return change(actor,id) {
            require(it.drawEnabled) { "draw not available" }
            val before = it.draw
            val after = DrawModule.apply(before,action,ctx)
            val revealed = after.rounds.count { r -> r.revealed } > before.rounds.count { r -> r.revealed }
            it.copy(features = it.features + (DrawModule.id to StoredModule.of(DrawModule,after)),
                board = if (revealed) it.board + describe(after.rounds.last()) else it.board)
        }
    }
    /**
     * 活動資料一律經模組改——權限閘門 `ActionContext.of` → 該活動模組的 `apply` → 存成 [StoredModule]。
     * 誰能做由模組判斷（主辦改群組資料、本人改個人資料、受邀者如回報平安與忌口）。沒變就不升版本。
     */
    fun act(actor: Int,id: Int,solo: Boolean,action: ModuleAction,now: Long): V2Workspace {
        val e = visible(actor).single { it.id == id }
        val ctx = ActionContext.of(this,id,actor,now,solo)
        val stored = (if (solo) personal["$actor:$id"] else e.data)
        val next = e.info.module.applyStored(stored,action,ctx).takeIf { it != V2Migration.emptyOf(e.info.module) }
        if (next == stored) return this
        if (solo) return copy(personal = if (next == null) personal - "$actor:$id" else personal + ("$actor:$id" to next))
        return change(actor,id) { it.copy(data = next) }
    }
    /** 畫面讀活動資料（模組的資料型別）。module 必須是這個活動的模組。 */
    fun <D> data(actor: Int,id: Int,solo: Boolean,module: ActivityModule<D>): D {
        val e = visible(actor).single { it.id == id }
        require(e.info.module === module) { "${module.id} is not this event's module" }
        val stored = if (solo) personal["$actor:$id"] else e.data
        return stored?.let { V2Migration.read(module,it) } ?: module.empty()
    }
}

@Serializable
data class V2Meal(val owner: Int,val day: Long,val title: String,val kcal: Int) {
    init { require(title.isNotBlank() && kcal in 0..99999) }
}

private fun <D> ActivityModule<D>.applyStored(stored: StoredModule?,action: ModuleAction,ctx: ActionContext): StoredModule {
    val d = stored?.let { V2Migration.read(this,it) } ?: empty()
    return StoredModule.of(this,apply(d,action,ctx))
}
