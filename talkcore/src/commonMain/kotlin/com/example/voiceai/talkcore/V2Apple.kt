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
