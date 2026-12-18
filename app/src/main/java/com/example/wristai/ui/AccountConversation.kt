package com.example.wristai.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.AccountServiceError
import com.example.voiceai.talkcore.TalkMsg
import com.example.voiceai.talkcore.accountErrorText
import com.example.wristai.AccountChats
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import kotlinx.coroutines.*
import java.util.UUID

private fun accountFailure(e: Exception): String {
    if (e is CancellationException) throw e
    return accountErrorText((e as? AccountServiceError)?.code ?: 503, null)
}

@Composable
internal fun AccountContacts(account: String, query: String, showInvite: Boolean, open: (String) -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var friends by remember(account) { mutableStateOf(emptyList<String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var invite by remember { mutableStateOf(false) }
    LaunchedEffect(account, refresh) {
        try {
            val list = withContext(Dispatchers.IO) {
                AccountClient.friends(AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null))
            }
            check(list.contact == account)
            friends = list.friends
            error = null
        } catch (e: Exception) {
            friends = emptyList()
            error = accountFailure(e)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (showInvite) PaperPill("好友邀請".tr, small = true) { invite = !invite }
        PaperPill("重新整理".tr, small = true) { refresh++ }
    }
    if (invite && showInvite) AccountFriends { refresh++ }
    error?.let { DP(it.tr) }
    friends.filter { it.contains(query, true) }.forEach { friend ->
        DPill(friend, tag = "account:dm:$friend") { open(friend) }
    }
}

/**
 * 帳號好友一對一聊天室（/v1/accounts 的 messages）。畫面照 chatroom-spec（V2Chatroom 元件）：
 * 山景紙本、尾羽氣泡、日期分隔、時間外置。最新一則記到 [AccountChats]，讓「對話」分頁列得出來。
 * 帳號一對一目前沒有通話／視訊引擎（P0-3），頂欄先不顯示那兩顆。
 */
@Composable
internal fun AccountConversation(account: String, peer: String, back: () -> Unit) {
    BackHandler(onBack = back)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    var messages by remember { mutableStateOf(emptyList<TalkMsg>()) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var invalid by remember { mutableStateOf(false) }

    suspend fun exchange(text: String? = null, client: String? = null) {
        val after = messages.lastOrNull()?.seq ?: 0
        try {
            val received = withContext(Dispatchers.IO) {
                if (AccountStore.contact(context) != account) throw AccountServiceError(401, null)
                val secret = AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null)
                AccountClient.messages(secret, peer, after, text, client)
            }
            if (invalid) return
            if (received.isNotEmpty()) {
                messages = (messages + received).distinctBy { it.seq }.sortedBy { it.seq }.takeLast(300)
            }
            if (text != null) draft = ""
            error = null
        } catch (e: Exception) {
            if (e is AccountServiceError && e.code in listOf(401, 403)) {
                invalid = true
                messages = emptyList()
            }
            error = accountFailure(e)
        }
    }

    fun send() {
        if (sending || draft.isBlank()) return
        sending = true
        val client = UUID.randomUUID().toString().replace("-", "")
        val body = draft.trim()
        scope.launch { try { exchange(body, client) } finally { sending = false } }
    }

    LaunchedEffect(account, peer) {
        while (isActive && !invalid) {
            if (!sending) exchange()
            delay(if (error == null) 3500 else 12000)
        }
    }
    val savedName = remember(account, peer) { AccountChats.load(context).firstOrNull { it.peer == peer }?.name.orEmpty() }
    val peerName = messages.lastOrNull { it.from != account && it.name.isNotBlank() }?.name
        ?: savedName.ifBlank { peer }
    LaunchedEffect(messages.lastOrNull()?.seq) {
        messages.lastOrNull()?.let { m ->
            AccountChats.record(context, peer, if (m.from == account) peerName else m.name, m.text.orEmpty(), m.at, m.from == account)
        }
        if (messages.isNotEmpty()) list.scrollToItem(messages.lastIndex)
    }
    val tintOf = { id: String -> listOf(Paper.blue, Paper.green, Paper.gold)[kotlin.math.abs(id.hashCode()) % 3] }
    val wk = listOf("週一", "週二", "週三", "週四", "週五", "週六", "週日")
    val nowMs = System.currentTimeMillis()
    val lines: List<RoomLine> = buildList {
        messages.forEachIndexed { i, m ->
            val prev = messages.getOrNull(i - 1)
            val next = messages.getOrNull(i + 1)
            if (chatFormat.newDay(prev, m)) add(RoomLine.Day(chatFormat.dayLabel(m.at, nowMs) { d -> wk[d] }, "d" + m.seq))
            val first = prev == null || prev.from != m.from || m.at - prev.at > 180_000
            val lastOfRun = next == null || next.from != m.from || next.at / 60_000 != m.at / 60_000
            add(RoomLine.Msg(m, first, lastOfRun))
        }
    }
    Column(Modifier.fillMaxSize().background(Paper.ground).themeArt().chatBackdrop().imePadding()) {
        RoomHeader(peerName, "", onBack = back, onCall = {}, onVideo = {}, onMore = {},
            showCall = false, showVideo = false, showMore = false) {
            RoomAvatar(peerName, tintOf(peer), 40)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("liveThread").padding(horizontal = 18.dp),
            state = list, verticalArrangement = Arrangement.Top) {
            items(lines, key = { it.key }) { line ->
                when (line) {
                    is RoomLine.Day -> Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Label("── " + line.label + " ──", 12f, Paper.muted, 500, 18f, literal = true)
                    }
                    is RoomLine.Msg -> {
                        val m = line.m
                        val mine = m.from == account
                        val who = if (mine) "我" else m.name.ifBlank { peerName }
                        if (m.kind == "sticker") StickerBubble(mine, m.sticker.orEmpty())
                        else RoomBubble(mine = mine, name = who, showName = line.first, showAvatar = line.first,
                            avatarTint = tintOf(m.from), time = if (line.showTime) chatFormat.clock(m.at) else null,
                            state = null, content = {
                                val ink = if (mine) RoomInk.mineInk else RoomInk.otherInk
                                Label(m.text.orEmpty(), 16f, ink, 400, 23f, literal = true)
                            })
                    }
                    is RoomLine.Queued -> {}
                }
            }
        }
        error?.let {
            Label(it, 13f, RoomInk.danger, 500, 19f, modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp), literal = true)
        }
        if (!invalid) Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp).heightIn(min = 72.dp)
            .shadow(2.dp, Paper.round(18.dp)).background(Paper.card, Paper.round(18.dp))
            .border(1.dp, Paper.line, Paper.round(18.dp)).padding(horizontal = 15.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            BasicTextField(draft, { draft = it.take(2000) }, Modifier.weight(1f).testTag("account:message"), maxLines = 3,
                textStyle = TextStyle(color = Paper.navy, fontSize = 16.sp, lineHeight = 23.sp),
                cursorBrush = SolidColor(Paper.navy),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                decorationBox = { field ->
                    if (draft.isEmpty()) Label("輸入訊息".tr, 16f, Paper.muted, 400, 23f)
                    field()
                })
            if (draft.isNotBlank()) PaperPill("傳送".tr, true) { send() }
        }
        Spacer(Modifier.height(12.dp))
    }
}
