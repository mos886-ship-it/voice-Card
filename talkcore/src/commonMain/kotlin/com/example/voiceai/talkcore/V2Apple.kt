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
