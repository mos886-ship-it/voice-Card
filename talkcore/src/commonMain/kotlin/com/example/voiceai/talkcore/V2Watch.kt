package com.example.voiceai.talkcore

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 手錶版大D（新界面建議書第 11 節）：手機把「要你處理的事」整理成摘要推給手錶，手錶回傳動作、手機套用後再推一次。
 * 手錶八畫面（手錶與車機編程包 index.html）：錶面小元件、大D 首頁、建議卡、語音記錄、平安回報、活動深度、集合提醒、家人來電。
 * 這裡給畫面要的資料（建議卡、今天焦點、下一件事、平安）與錶上動作（投票、出席、平安、出發了／我到了、語音記錄）。
 * 兩平台共用：摘要內容、排序、通知分級、動作規則都在這裡；平台只負責傳送（Wear Data Layer／WatchConnectivity）與畫面。
 */
@Serializable enum class WatchKind { VOTE, ATTEND, SAFETY, INFO }

/** 通知分級：BUZZ＝錶上震動（家人平安、活動集合、輪到你）；QUIET＝只進通知中心（一般資訊、佈告）。 */
@Serializable enum class WatchLevel { BUZZ, QUIET }

/**
 * 摘要裡的一件事。id 穩定（同一件事每次一樣），手錶用來記「已按過、等手機回」。
 * text 是手機已翻譯好的字（手錶不認識模組）；day 是活動日（epoch day，沒有＝null）。
 */
@Serializable
data class WatchItem(
    val id: String, val kind: WatchKind, val group: Int, val title: String,
    val text: String = "", val event: Int? = null, val day: Long? = null,
    val level: WatchLevel = WatchLevel.QUIET, val done: Boolean = false,
    /** 建議卡第二行：群組名、已確認（投參加）人數、地點。 */
    val groupName: String = "", val yes: Int = 0, val place: String = "",
    /** 平安回報：上次報的時間。 */
    val at: Long? = null,
)

/** 下一個你會去的活動。 */
@Serializable
data class WatchNext(val event: Int, val title: String, val day: Long, val place: String = "", val groupName: String = "",
                     val members: Int = 0, val module: String = "", val people: List<String> = emptyList())

/** 推給手錶的整份摘要。pending＝錶面小元件的待處理數（建議卡張數）；next＝下一個你會去的活動（錶面小元件第二行）。 */
@Serializable
data class WatchDigest(val actor: Int, val name: String, val revision: Long, val at: Long, val items: List<WatchItem> = emptyList(),
                       val next: WatchNext? = null,
                       /** 今天焦點：今天的活動裡最早的一件（首頁那張卡）；沒有＝null。 */
                       val focus: WatchNext? = null,
                       /** 長輩大字（手機「手錶版大D」頁設定）。 */
                       val big: Boolean = false,
                       /** 家庭平安群組裡的家人（家人來電畫面用）。 */
                       val family: List<String> = emptyList()) {
    /** 待處理＝建議卡張數（投票、確認出席、重要提醒；平安另有畫面不算），錶面小元件與首頁徽章同一個數。 */
    val pending get() = items.count { it.kind != WatchKind.SAFETY && !it.done }
}

/** 手錶 → 手機的動作。 */
@Serializable
sealed class WatchAction {
    @Serializable data class Vote(val event: Int, val vote: V2Vote) : WatchAction()
    @Serializable data class Attend(val event: Int, val yes: Boolean) : WatchAction()
    /** 報平安；status＝null 是「我平安」，另有 [V2Watch.DEPART]「出發了」、[V2Watch.ARRIVE]「我到了」。 */
    @Serializable data class Safe(val group: Int, val status: String? = null) : WatchAction()
    /** 語音記錄：手錶辨識好、使用者確認過的一句話，kind＝[V2Watch.noteKind]。 */
    @Serializable data class Note(val text: String, val kind: String, val at: Long) : WatchAction()
}

/** 動作送到手機時附上「是誰、根據哪一版摘要」：身分換了就不套用（不能替別人按）。 */
@Serializable
data class WatchRequest(val actor: Int, val action: WatchAction)

object V2Watch {
    /** 手機 → 手錶：摘要（手錶的訊息路徑都在 /wristai 底下）。 */
    const val PATH_DIGEST = "/wristai/v2/digest"
    /** 手錶 → 手機：動作；要摘要（手機的訊息路徑都在 /wristai/phone_rec 底下）。 */
    const val PATH_ACTION = "/wristai/phone_rec/v2/action"
    const val PATH_ASK = "/wristai/phone_rec/v2/ask"
    /** 手機偵測到手錶版剛裝好：手錶輕震一下打招呼（原稿通知安裝第 4 步）。 */
    const val PATH_HELLO = "/wristai/v2/hello"
    const val DEPART = "depart"
    const val ARRIVE = "arrive"
    const val NOTE_FOOD = "food"
    const val NOTE_TODO = "todo"
    const val NOTE_RECORD = "record"
    private val foodWords = listOf("吃", "喝", "早餐", "午餐", "晚餐", "宵夜", "點心", "飯", "麵", "便當", "咖啡", "茶")
    private val todoWords = listOf("提醒", "記得", "要帶", "待辦", "別忘")
    /** 語音記錄記到哪：提醒類→待辦、吃喝→飲食，其他→記錄。 */
    fun noteKind(text: String) = when {
        todoWords.any { it in text } -> NOTE_TODO
        foodWords.any { it in text } -> NOTE_FOOD
        else -> NOTE_RECORD
    }
    /** 依時間算餐別（飲食記錄的「今天午餐」）：10:30 前早餐、14:00 前午餐、17:00 前點心，其餘晚餐。 */
    fun meal(minuteOfDay: Int) = when {
        minuteOfDay < 10 * 60 + 30 -> "早餐"
        minuteOfDay < 14 * 60 -> "午餐"
        minuteOfDay < 17 * 60 -> "點心"
        else -> "晚餐"
    }
    /** 家人來電畫面的模擬句（台語原文、國語翻譯）：模擬版沒有真的通話，跟手機通話字幕同一套台語轉國語。 */
    fun callSample(): Pair<String, String> {
        val taigi = "下晡回診，我家己坐車去就好。"
        return taigi to (TaigiChat.mandarinPivot(taigi) ?: "下午回診，我自己搭車去就好。")
    }
    /** 報過平安多久內算「已回報」。 */
    const val SAFE_WINDOW_MS = 60 * 60 * 1000L

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; classDiscriminator = "type" }
    fun encode(d: WatchDigest) = json.encodeToString(WatchDigest.serializer(), d)
    fun decodeDigest(raw: String) = json.decodeFromString(WatchDigest.serializer(), raw)
    fun encode(r: WatchRequest) = json.encodeToString(WatchRequest.serializer(), r)
    fun decodeRequest(raw: String) = json.decodeFromString(WatchRequest.serializer(), raw)

    /** 模組卡片的通知分級：家人平安、活動集合（抵達集合點）、輪到你，會震動；其他安靜。 */
    fun level(card: ModuleCard): WatchLevel = when {
        card.module == SafetyModule.id -> WatchLevel.BUZZ
        card.key == "track.card.arrived" || card.key == "draw.card.your_turn" -> WatchLevel.BUZZ
        card.key == "custom.card.report_me" -> WatchLevel.BUZZ
        else -> WatchLevel.QUIET
    }
}

/**
 * 這個人的手錶摘要，排序：要按的（投票、出席、平安）在前、震動的在前、再依日期；資訊（其他急件卡、家人沒報平安）在後。
 * - 投票：開放中、你在受邀名單、你還沒投。
 * - 確認出席：已成團、你沒投反對、你還不在名單（含候補）。
 * - 平安回報：你所在、有家庭平安資料的群組各一件；一小時內報過算 done（還是列出，錶上可再報）。
 * - 資訊：今天卡片裡的急件，以及家人平安卡（誰報了、誰還沒報、誰邀你）；你自己的平安卡已由平安回報代表，不重複。
 * text：卡片文字由平台翻譯（[cardText]）；認不得的卡略過。
 */
fun V2Workspace.watchDigest(actor: Int, name: String, now: Long, cardText: (ModuleCard) -> String?, today: Long? = null,
                            names: (Int) -> String = { "#$it" }, big: Boolean = false): WatchDigest {
    val acts = mutableListOf<WatchItem>()
    fun groupName(id: Int) = groups.firstOrNull { it.id == id }?.name.orEmpty()
    for (e in visible(actor)) {
        val yes = e.votes.count { it.value == V2Vote.YES }
        when {
            e.phase == V2Phase.OPEN && actor !in e.votes ->
                acts += WatchItem("vote:${e.id}", WatchKind.VOTE, e.group, e.title, event = e.id, day = e.day,
                    groupName = groupName(e.group), yes = yes, place = e.place)
            e.phase == V2Phase.CONFIRMED && e.votes[actor] != V2Vote.NO && actor !in e.queue ->
                acts += WatchItem("attend:${e.id}", WatchKind.ATTEND, e.group, e.title, event = e.id, day = e.day, level = WatchLevel.BUZZ,
                    groupName = groupName(e.group), yes = yes, place = e.place)
        }
    }
    val info = mutableListOf<WatchItem>()
    for (g in groups) {
        if (actor !in g.members || groupModules[g.id]?.get(SafetyModule.id) == null) continue
        val last = safety(g.id, actor).reports[actor]
        acts += WatchItem("safe:${g.id}", WatchKind.SAFETY, g.id, g.name, text = "",
            level = WatchLevel.BUZZ, done = last != null && now - last < V2Watch.SAFE_WINDOW_MS, groupName = g.name, at = last)
    }
    for ((i, c) in todayCards(actor, now).withIndex()) {
        if (c.card.key == "safety.card.self") continue
        if (!c.card.urgent && c.card.module != SafetyModule.id) continue
        val text = cardText(c.card) ?: continue
        info += WatchItem("info:${c.alertId}:$i", WatchKind.INFO, c.group, c.title, text, event = c.event,
            day = c.day.takeIf { c.event != null }, level = V2Watch.level(c.card))
    }
    val order = compareBy<WatchItem>({ it.done }, { it.level != WatchLevel.BUZZ }, { it.day ?: Long.MAX_VALUE })
    // 下一個會去的：還沒結束、自己是主辦或投了參加或已在出席名單；[today]（本地日期）之前的不算
    fun view(e: V2Event): WatchNext {
        val members = groups.firstOrNull { it.id == e.group }?.members.orEmpty()
        val going = (e.queue + e.votes.filter { it.value == V2Vote.YES }.keys + e.host).distinct().filter { it != actor }
        return WatchNext(e.id, e.title, e.day, e.place, groupName(e.group), members.size, e.module, going.map(names))
    }
    val mine = visible(actor).filter { e ->
        e.phase in setOf(V2Phase.OPEN, V2Phase.CONFIRMED, V2Phase.RUNNING) && (today == null || e.day >= today) &&
            (e.host == actor || e.votes[actor] == V2Vote.YES || actor in e.queue)
    }
    val next = mine.minByOrNull { it.day }?.let(::view)
    val focus = today?.let { t -> mine.filter { it.day == t }.minByOrNull { it.id }?.let(::view) }
    val family = groups.filter { actor in it.members && groupModules[it.id]?.get(SafetyModule.id) != null }
        .flatMap { it.members }.distinct().filter { it != actor }.map(names)
    return WatchDigest(actor, name, revision, now, acts.sortedWith(order) + info.sortedWith(order), next, focus, big, family)
}

/**
 * 套用手錶送來的動作（規則跟手機畫面一樣，走同一組 V2Workspace 方法；不合規則丟 IllegalArgumentException）。
 * actor 對不上目前身分：不套用（手錶的摘要是別人的，或手機換了模擬身分）。
 */
fun V2Workspace.applyWatch(current: Int, request: WatchRequest, now: Long): V2Workspace {
    require(request.actor == current) { "watch actor mismatch" }
    return when (val a = request.action) {
        is WatchAction.Vote -> vote(current, a.event, a.vote)
        is WatchAction.Attend -> attend(current, a.event, a.yes)
        is WatchAction.Safe -> updateSafety(a.group, current, SafetyAction.Report, now)
        is WatchAction.Note -> this                                                    // 記錄由平台存（飲食、待辦、記錄），工作區不變
    }
}
