package com.example.voiceai.talkcore

/*
 * iOS 用的 V2 入口（Mac Claude，2026-12-14）。
 * Kotlin/Native 沒標 @Throws 的函式丟例外時，iOS App 會直接結束；Android 的畫面靠 try/catch 顯示「未儲存」。
 * 這裡只是轉呼叫原本的函式並標 @Throws，Swift 端就能用 do/try 接住。規則不寫在這裡，也不改其他檔案。
 * iOS 用到新的工作區動作時，在這裡加一行轉呼叫。
 */

@Throws(Exception::class)
fun V2Store.loadChecked(): V2Workspace = load()

@Throws(Exception::class)
fun V2Store.saveChecked(base: V2Workspace, next: V2Workspace): V2Workspace = save(base, next)

/* 工作區動作（iOS 畫面用；原函式不變）。 */
@Throws(Exception::class)
fun V2Workspace.likeChecked(actor: Int, index: Int): V2Workspace = like(actor, index)

@Throws(Exception::class)
fun V2Workspace.chooseSuggestionChecked(actor: Int, index: Int, option: Int): V2Workspace = chooseSuggestion(actor, index, option)

/** 我的騎乘符號（Android：copy(symbols=symbols+(actor to symbol))）。 */
fun V2Workspace.withSymbol(actor: Int, symbol: String): V2Workspace = copy(symbols = symbols + (actor to symbol))

/** AI 助理設定「允許佈告草稿」（Android V2Me "assistants" 同一段：關掉時一併撤回自己的草稿）。 */
fun V2Workspace.withBoardDrafts(actor: Int, allowed: Boolean): V2Workspace {
    val current = permissions[actor].orEmpty()
    val next = if (allowed) current + "board" else current - "board"
    return copy(permissions = permissions + (actor to next), proposals = proposals.filterNot { it.actor == actor && "board" !in next })
}

/* 手錶版大D（手機端套用錶上動作、手錶端讀摘要）。 */
@Throws(Exception::class)
fun V2Workspace.applyWatchChecked(current: Int, request: WatchRequest, now: Long): V2Workspace = applyWatch(current, request, now)

@Throws(Exception::class)
fun V2Watch.decodeRequestChecked(raw: String): WatchRequest = decodeRequest(raw)

@Throws(Exception::class)
fun V2Watch.decodeDigestChecked(raw: String): WatchDigest = decodeDigest(raw)

/* 聊天室（iOS）：V2ChatSession 的存檔是「在 Kotlin 裡算下一個工作區」，規則丟的例外要在 Kotlin 這邊接住
 * （Swift 接不住 Kotlin 例外，會讓 App 結束）；Swift 只收算好的結果去存。 */
fun iosChatSession(actor: Int, room: Int, spoken: String, current: () -> V2Workspace, commit: (V2Workspace) -> Boolean,
                   clock: () -> Long, translate: (String, String, (String?) -> Unit) -> Unit): V2ChatSession =
    V2ChatSession(actor, room, spoken, { block -> runCatching { current().block() }.getOrNull()?.let(commit) ?: false }, clock, translate)

@Throws(Exception::class)
suspend fun V2ChatSession.sendChecked(client: String, text: String, sticker: V2Sticker?, reply: Int?): Int =
    sendMessage(client, text, sticker, reply)

@Throws(Exception::class)
suspend fun V2ChatSession.recallChecked(seq: Int) { recallMessage(seq) }

@Throws(Exception::class)
fun V2ChatSession.receiveChecked(workspace: V2Workspace) = receive(workspace)

@Throws(Exception::class)
fun V2Workspace.readChatChecked(actor: Int, room: Int): V2Workspace = readChat(actor, room)

@Throws(Exception::class)
fun V2Workspace.directRoomChecked(actor: Int, peer: Int): Int = directRoom(actor, peer)

@Throws(Exception::class)
fun V2Workspace.answerSampleChecked(actor: Int, id: Int, accept: Boolean): V2Workspace = answerSample(actor, id, accept)

/* 聯絡人頁的範例狀態（Swift 沒有 data class 的 copy 預設參數）。 */
fun V2Workspace.withHikingConfirmed(actor: Int): V2Workspace = copy(hikingConfirmed = hikingConfirmed + actor)

fun V2Workspace.withChatSuggestion(actor: Int, accept: Boolean): V2Workspace = copy(chatSuggestions = chatSuggestions + (actor to accept))

@Throws(Exception::class)
fun V2Workspace.friendChecked(a: Int, b: Int, accept: Boolean): V2Workspace = friend(a, b, accept)

/* 群組與活動（iOS）：工作區的每個動作都可能因規則丟例外（不是成員、已結束…），Swift 接不住，
 * 所以每個動作一個 @Throws 轉呼叫；規則還是在原函式。 */
@Throws(Exception::class) fun V2Workspace.groupChecked(actor: Int, id: Int): V2Group = group(actor, id)
@Throws(Exception::class) fun V2Workspace.createChecked(actor: Int, name: String, invited: Set<Int>, now: Long, anyone: Boolean, ai: Boolean, pins: Set<Int>): V2Workspace = create(actor, name, invited, now, anyone, ai, pins)
@Throws(Exception::class) fun V2Workspace.respondChecked(actor: Int, id: Int, now: Long, accept: Boolean): V2Workspace = respond(actor, id, now, accept)
@Throws(Exception::class) fun V2Workspace.inviteChecked(actor: Int, id: Int, targets: Set<Int>, now: Long): V2Workspace = invite(actor, id, targets, now)
@Throws(Exception::class) fun V2Workspace.removeChecked(actor: Int, id: Int, target: Int): V2Workspace = remove(actor, id, target)
@Throws(Exception::class) fun V2Workspace.leaveChecked(actor: Int, id: Int): V2Workspace = leave(actor, id)
@Throws(Exception::class) fun V2Workspace.transferOwnerChecked(actor: Int, id: Int, to: Int): V2Workspace = transferOwner(actor, id, to)
@Throws(Exception::class) fun V2Workspace.setAdminChecked(actor: Int, id: Int, target: Int, admin: Boolean): V2Workspace = setAdmin(actor, id, target, admin)
@Throws(Exception::class) fun V2Workspace.configureChecked(actor: Int, id: Int, anyoneHosts: Boolean, adminsInvite: Boolean, assistants: Boolean): V2Workspace = configure(actor, id, anyoneHosts, adminsInvite, assistants)
@Throws(Exception::class) fun V2Workspace.launchChecked(actor: Int, group: Int, module: String, title: String, day: Long, place: String, minimum: Int, limit: Int, audience: Set<Int>, weeks: Int, radius: Int): V2Workspace = launch(actor, group, module, title, day, place, minimum, limit, audience, weeks, radius)
@Throws(Exception::class) fun V2Workspace.attendChecked(actor: Int, id: Int, yes: Boolean): V2Workspace = attend(actor, id, yes)
@Throws(Exception::class) fun V2Workspace.voteChecked(actor: Int, id: Int, vote: V2Vote): V2Workspace = vote(actor, id, vote)
@Throws(Exception::class) fun V2Workspace.remindChecked(actor: Int, id: Int, now: Long, quiet: Boolean, cooldown: Long): V2Workspace = remind(actor, id, now, quiet, cooldown)
@Throws(Exception::class) fun V2Workspace.advanceChecked(actor: Int, id: Int): V2Workspace = advance(actor, id)
@Throws(Exception::class) fun V2Workspace.repeatChecked(actor: Int, id: Int, day: Long): V2Workspace = repeat(actor, id, day)
@Throws(Exception::class) fun V2Workspace.rescheduleChecked(actor: Int, id: Int, day: Long, series: Boolean): V2Workspace = reschedule(actor, id, day, series)
@Throws(Exception::class) fun V2Workspace.cancelChecked(actor: Int, id: Int, now: Long): V2Workspace = cancel(actor, id, now)
@Throws(Exception::class) fun V2Workspace.restoreChecked(actor: Int, id: Int, now: Long): V2Workspace = restore(actor, id, now)
@Throws(Exception::class) fun V2Workspace.transferHostChecked(actor: Int, id: Int, to: Int): V2Workspace = transferHost(actor, id, to)
@Throws(Exception::class) fun V2Workspace.addChecked(actor: Int, id: Int, text: String, task: Boolean): V2Workspace = add(actor, id, text, task)
@Throws(Exception::class) fun V2Workspace.checkChecked(actor: Int, id: Int, index: Int): V2Workspace = check(actor, id, index)
@Throws(Exception::class) fun V2Workspace.proposeChecked(actor: Int, id: Int, text: String, now: Long): V2Workspace = propose(actor, id, text, now)
@Throws(Exception::class) fun V2Workspace.decideChecked(actor: Int, p: V2Proposal, accept: Boolean, now: Long): V2Workspace = decide(actor, p, accept, now)
@Throws(Exception::class) fun V2Workspace.drawChecked(actor: Int, id: Int, action: DrawAction, now: Long, describe: (DrawRound) -> String): V2Workspace = draw(actor, id, action, now, describe)
@Throws(Exception::class) fun V2Workspace.actChecked(actor: Int, id: Int, solo: Boolean, action: ModuleAction, now: Long): V2Workspace = act(actor, id, solo, action, now)
@Throws(Exception::class) fun V2Workspace.activateChecked(actor: Int, draft: String): V2Workspace = activate(actor, draft)
@Throws(Exception::class) fun V2Workspace.updateSafetyChecked(group: Int, actor: Int, action: SafetyAction, now: Long): V2Workspace = updateSafety(group, actor, action, now)
@Throws(Exception::class) fun V2Workspace.groupDrawChecked(group: Int, actor: Int, action: DrawAction, now: Long, describe: (DrawRound) -> String): V2Workspace = groupDraw(group, actor, action, now, describe)
@Throws(Exception::class) fun V2Workspace.postToGroupChecked(group: Int, actor: Int, text: String, now: Long): V2Workspace = postToGroup(group, actor, text, now)
@Throws(Exception::class) fun V2Workspace.pinPostChecked(group: Int, actor: Int, id: Int, pinned: Boolean): V2Workspace = pinPost(group, actor, id, pinned)
@Throws(Exception::class) fun V2Workspace.deletePostChecked(group: Int, actor: Int, id: Int): V2Workspace = deletePost(group, actor, id)

/** 加入群組頁「週六登山團」範例（Swift 沒有 copy 預設參數）。 */
fun V2Workspace.withHikingJoined(actor: Int): V2Workspace = copy(hikingJoined = hikingJoined + actor)

/** 發起活動頁存草稿：launchDrafts[key]＝draft。 */
fun V2Workspace.withLaunchDraft(key: String, draft: V2LaunchDraft): V2Workspace = copy(launchDrafts = launchDrafts + (key to draft))

/* 示範家庭群（家庭平安頁設計稿）：Android 目前寫在 app 模組 FamilySimulation.kt，iOS 共用這份；
 * 已在 NOTICE 請 Windows 把 Android 改用這裡、刪掉 app 那份。示範群不寫回工作區（回報後還原 groups）。 */
private fun V2Workspace.withFamilySampleGroup(actor: Int): V2Workspace {
    require(actor in 1..99)
    val sample = V2Group(-actor, "我們這一家", actor, setOf(actor, 101, 102, 103, 104, 105), expires = Long.MAX_VALUE)
    require(groups.none { it.id == sample.id })
    return copy(groups = groups + sample)
}

@Throws(Exception::class)
fun V2Workspace.reportFamilySampleChecked(actor: Int, now: Long): V2Workspace {
    val ws = withFamilySampleGroup(actor)
    val relatives = ws.groups.last().members - actor
    return ws.updateSafety(-actor, actor, SafetyAction.Invite(relatives), now)
        .updateSafety(-actor, actor, SafetyAction.Report, now).copy(groups = groups)
}

/** 示範家庭裡自己上次平安回報的時間（沒有回 null）。 */
fun V2Workspace.familySampleReportTime(actor: Int): Long? =
    runCatching { withFamilySampleGroup(actor).safety(-actor, actor).reports[actor] }.getOrNull()

/** 家庭平安頁（真群組）：Swift 用的查詢（Kotlin 的 Set/Map 直接給 Swift 會遇到數字型別問題，這裡先排好）。 */
fun V2Workspace.safetyInvitations(group: Int, actor: Int): List<Int> =
    runCatching { SafetyModule.invitations(GroupView.of(groups.first { it.id == group }), safety(group, actor), actor) }.getOrDefault(emptyList())

/** p 同意分享給 viewer 的項目（ShareKind 名稱）。 */
fun V2Workspace.safetyVisible(group: Int, actor: Int, p: Int): List<String> =
    runCatching { SafetyModule.visible(GroupView.of(groups.first { it.id == group }), safety(group, actor), p, actor).map { it.name } }.getOrDefault(emptyList())

fun V2Workspace.safetyReportTime(group: Int, actor: Int, p: Int): Long? = runCatching { safety(group, actor).reports[p] }.getOrNull()
fun V2Workspace.safetyInvited(group: Int, actor: Int): List<Int> = runCatching { safety(group, actor).invites[actor].orEmpty().sorted() }.getOrDefault(emptyList())
/** 我分享給誰（viewer → ShareKind 名稱）。 */
fun V2Workspace.safetyMyShares(group: Int, actor: Int): Map<Int, List<String>> = runCatching {
    val g = groups.first { it.id == group }
    safety(group, actor).shares[actor].orEmpty().filterKeys { it in g.members }.mapValues { (_, v) -> v.map { it.name } }
}.getOrDefault(emptyMap())
/** ShareKind 名稱 → 動作（Swift 不必碰 Kotlin enum set）。 */
fun safetyAccept(inviter: Int, kinds: List<String>): SafetyAction = SafetyAction.Accept(inviter, kinds.map { ShareKind.valueOf(it) }.toSet())
fun safetySetShare(viewer: Int, kinds: List<String>): SafetyAction = SafetyAction.SetShare(viewer, kinds.map { ShareKind.valueOf(it) }.toSet())
fun safetyInvite(p: Int): SafetyAction = SafetyAction.Invite(setOf(p))
fun safetyDefaultKinds(): List<String> = ShareKind.DEFAULT.map { it.name }

/* 聚餐、回診深度頁的設計稿預覽（八人聚餐、媽媽回診）。Android 目前寫在 app 模組 DinnerSimulation.kt／CareSimulation.kt，
 * iOS 共用這份；已在 NOTICE 請 Windows 把 Android 改用這裡。預覽不改任何已存的活動。 */
data class DinnerPreview(val state: V2Workspace = sample()) {
    val detail get() = state.data(ME, 1, false, DinnerModule)
    val mine: List<Int> get() = detail.votes[ME].orEmpty().sorted()
    val restrictions: List<String> get() = detail.diet[ME]?.split("、").orEmpty().filter { it.isNotEmpty() }
    val paid get() = ME in detail.paid
    val paidCount get() = detail.paid.size
    val logged get() = state.meals.any { it.owner == ME }
    val unpaid: List<String> get() = names.indices.filter { it + 1 != ME && it + 1 !in detail.paid }.map { names[it] }
    // 預覽：其他人的票只給總數，不給個別選票。
    private val tallyPairs get() = detail.tally().map { (i, n) -> i to n + initialVotes[i] }.sortedByDescending { it.second }
    val tallyDishes: List<Int> get() = tallyPairs.map { it.first }
    val tallyCounts: List<Int> get() = tallyPairs.map { it.second }
    fun dietOf(person: Int): String? = detail.diet[person]
    fun isPaid(person: Int) = person in detail.paid
    fun vote(i: Int): DinnerPreview {
        require(i in detail.dishes.indices)
        if (i !in mine && mine.size >= detail.picks) return this
        return applyAction(DinnerAction.Vote((if (i in mine) mine - i else mine + i).toSet()))
    }
    fun toggle(i: Int): DinnerPreview {
        val key = options[i]
        val selected = if (key in restrictions) restrictions - key else restrictions + key
        return applyAction(DinnerAction.Diet(options.filter { it in selected }.joinToString("、")))
    }
    fun pay() = copy(state = state.act(1, 1, false, DinnerAction.Paid(ME, true), 0))
    fun photo(): DinnerPreview {
        if (detail.photos.size >= 100) return this
        val caption = listOf("清蒸鱸魚", "蒜泥白肉", "包廂合照", "生日蛋糕")[minOf(3, detail.photos.size - 2)]
        return applyAction(DinnerAction.Photo(caption))
    }
    fun log() = if (logged) this else copy(state = state.copy(meals = state.meals + V2Meal(ME, 0, "老朋友聚餐", 850)))
    private fun applyAction(a: DinnerAction) = copy(state = state.act(ME, 1, false, a, 0))
    companion object {
        const val ME = 6
        val names = listOf("小芬", "阿凱", "美玲", "建宏", "志明", "你", "佩珊", "俊傑")
        val options = listOf("不吃辣", "花生過敏", "不吃香菜", "吃素", "少鹽", "不吃海鮮")
        private val initialVotes = listOf(4, 4, 3, 2)
        private fun sample(): V2Workspace {
            val members = (1..8).toSet()
            val d = DinnerDetail(
                booking = MealBooking("老地方熱炒 包廂 A", 8, 1125, 1000),
                dishes = listOf("三杯雞", "清蒸鱸魚", "蒜泥白肉", "炒水蓮（素）"), picks = 2, votes = mapOf(ME to setOf(0)),
                diet = mapOf(1 to "主辦人 · 無忌口", 2 to "花生過敏（已傳餐廳）", 3 to "吃素（炒水蓮不加蝦醬）",
                    4 to "不吃辣", 5 to "開車不喝酒", 6 to "不吃辣", 7 to "少鹽"),
                expense = 4960, paid = (1..5).toSet(), photos = listOf(MealPhoto(ME, "三杯雞", 0), MealPhoto(ME, "炒水蓮", 0)))
            val event = V2Event(1, 1, 1, "dinner", "老朋友聚餐", 0, requireNotNull(d.booking).place, 2, 8, members,
                data = StoredModule.of(DinnerModule, d))
            return V2Workspace(next = 2, groups = listOf(V2Group(1, "老朋友", 1, members, expires = Long.MAX_VALUE)), events = listOf(event))
        }
    }
}

/** 回診照顧預覽（腳本化的掛號資料，不傳任何醫療資訊）。 */
data class CarePreview(val state: V2Workspace = sample()) {
    val event get() = state.events.single()
    val detail get() = state.data(1, 1, false, CareModule)
    val ahead: Int get() = requireNotNull(detail.ahead)
    val waitMinutes get() = ahead * 4
    val checked: List<Int> get() = event.checked.sorted()
    fun duty(person: Int): String = detail.duties[person].orEmpty()
    fun advance(): CarePreview {
        if (ahead == 0) return this
        val q = requireNotNull(detail.queue)
        return withAction(CareAction.Queue(q.number, minOf(q.current + 3, q.number)))
    }
    fun voice(): CarePreview =
        if (detail.orders.isNotEmpty()) this else withAction(CareAction.AddOrder("醫囑整理先給你確認，確認後才同步家庭群；健康資料不自動公開。", OrderSource.AI))
    fun ask(): CarePreview {
        val n = detail.notes.size
        return if (n >= questions.size) this else withAction(CareAction.Note(questions[n]))
    }
    private fun withAction(action: CareAction) = copy(state = state.act(1, 1, false, action, 0))
    fun check(item: Int) = copy(state = state.check(1, 1, item))
    companion object {
        private val questions = listOf("晚上偶爾腳踝腫，是藥的副作用嗎？", "血壓藥可以改早上一次吃完嗎？",
            "最近睡眠比較淺，跟藥有關嗎？", "下次回診可以順便抽血檢查嗎？")
        private fun sample(): V2Workspace {
            val users = (1..4).toSet()
            val detail = CareDetail(companions = setOf(1), queue = CareQueue(28, 19, 0), notes = questions.take(2),
                duties = mapOf(1 to "你 · 陪診＋記錄醫囑", 2 to "妹妹 · 領藥", 3 to "爸爸 · 開車接送", 4 to "小芬 · 在家顧阿嬤"),
                meds = listOf(CareMed("Amlodipine 5mg", "降血壓 · 每天 1 顆", "早餐後"),
                    CareMed("Aspirin 100mg", "抗血小板 · 每天 1 顆", "早餐後"),
                    CareMed("Atorvastatin 10mg", "降膽固醇 · 每天 1 顆", "睡前")))
            val event = V2Event(1, 1, 1, "care", "媽媽回診", 0, "3 樓 12 診", 1, 4, users,
                checklist = listOf("健保卡", "藥袋（目前用藥）", "血壓紀錄本", "回診單"), checked = setOf(0, 1),
                data = StoredModule.of(CareModule, detail))
            return V2Workspace(next = 2, groups = listOf(V2Group(1, "我們這一家", 1, users, expires = Long.MAX_VALUE)), events = listOf(event))
        }
    }
}

/* 已存活動的聚餐、回診頁（Swift 用；集合先排成 List，避免數字型別問題）。 */
fun DinnerDetail.tallyDishes(): List<Int> = tally().map { it.first }
fun DinnerDetail.tallyCounts(): List<Int> = tally().map { it.second }
fun DinnerDetail.votesOf(person: Int): List<Int> = votes[person].orEmpty().sorted()
fun DinnerDetail.votersCount(): Int = votes.size
fun DinnerDetail.dietOf(person: Int): String? = diet[person]
fun DinnerDetail.isPaid(person: Int): Boolean = person in paid
fun dinnerVote(dishes: List<Int>): DinnerAction = DinnerAction.Vote(dishes.toSet())
fun dinnerMenu(dishes: List<String>): DinnerAction = DinnerAction.Menu(dishes)
fun dinnerBook(place: String, seats: Int, holdUntil: Long): DinnerAction = DinnerAction.Book(place, seats, holdUntil)
fun CareDetail.dutyOf(person: Int): String = duties[person].orEmpty()
fun CareDetail.isCompanion(person: Int): Boolean = person in companions
fun careAddMed(name: String): CareAction = CareAction.AddMed(name)
fun careAddOrder(text: String): CareAction = CareAction.AddOrder(text, OrderSource.MANUAL)
/** Swift 沒有預設參數：預覽的起始狀態。 */
fun dinnerPreview(): DinnerPreview = DinnerPreview()
fun carePreview(): CarePreview = CarePreview()
fun ballSimulation(): BallSimulation = BallSimulation()
/** 局分：Swift 讀 Pair<Int,Int> 會拿到 NSNumber，給成兩個 Int 的清單。 */
fun BallSimulation.gameScores(): List<List<Int>> = games.map { listOf(it.first, it.second) }
fun golfSimulation(): GolfSimulation = GolfSimulation()
fun GolfSimulation.withSelected(team: Int): GolfSimulation = copy(selected = team)
fun GolfSimulation.withFairway(on: Boolean): GolfSimulation = copy(fairway = on)
fun GolfSimulation.withGir(on: Boolean): GolfSimulation = copy(gir = on)
/** 飲食頁「補記餐點」。 */
fun V2Workspace.withMeal(owner: Int, day: Long, title: String, kcal: Int): V2Workspace = copy(meals = meals + V2Meal(owner, day, title, kcal))

/** iOS 匯入主題檔：格式不對把訊息丟給 Swift（沒有 @Throws 的 Kotlin 例外在 iOS 會直接當掉）。 */
@Throws(IllegalArgumentException::class)
fun themeParseChecked(text: String): ThemeSpec = ThemeFiles.parse(text)

/** iOS 匯入主題套件：解壓前檢查檔名與大小，回傳要留下的檔。 */
@Throws(IllegalArgumentException::class)
fun themePlanChecked(spec: ThemeSpec, entries: Map<String, Long>): Set<String> = ThemePackage.plan(spec, entries)

/** iOS 匯出：目前主題寫成主題檔（Swift 不必填 ThemeSpec 每個欄位）。pillRadius -1＝膠囊。 */
fun themeExportSpec(name: String, base: String, colors: Map<String, String>, dark: Boolean, serif: Boolean, radiusScale: Float,
                    radiusMax: Float?, pillRadius: Float, art: String, scene: SceneSpec?, icons: Map<String, String>,
                    background: String?): ThemeSpec =
    ThemeSpec(id = "my-theme", name = name, base = base, colors = colors, dark = dark, serif = serif, radiusScale = radiusScale,
        radiusMax = radiusMax, pillRadius = pillRadius, art = art, scene = scene, icons = icons, background = background)
