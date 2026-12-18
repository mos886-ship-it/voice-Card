package com.example.wristai.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.AccountIncomingInvite
import com.example.voiceai.talkcore.ChatStore
import com.example.voiceai.talkcore.AccountServiceError
import com.example.voiceai.talkcore.TalkMsg
import com.example.voiceai.talkcore.accountErrorText
import com.example.wristai.AccountChats
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import com.example.wristai.FriendRemark
import com.example.wristai.RemoteTalk
import kotlinx.coroutines.*
import java.util.UUID

private fun accountFailure(e: Exception): String {
    if (e is CancellationException) throw e
    return accountErrorText((e as? AccountServiceError)?.code ?: 503, null)
}

/**
 * 好友名單（/v1/accounts/friends）。照預覽好友分頁：每列＝頭像、名字、第二行（共同群組／最近訊息／尚未聊天）、右側 💬 直接聊；
 * 下有「好友 ≠ 群組，資料不會自動分享」說明卡。名字來源：聊過的（AccountChats）→ 群組成員名字 → contact id。
 */
@Composable
internal fun AccountContacts(account: String, query: String, showInvite: Boolean, open: (String) -> Unit, openProfile: (String) -> Unit = {}) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var friends by remember(account) { mutableStateOf(emptyList<String>()) }
    var saved by remember(account) { mutableStateOf(AccountChats.load(context)) }
    var names by remember(account) { mutableStateOf(mapOf<String, String>()) }
    var remark by remember(account) { mutableStateOf(FriendRemark.load(context)) }
    var editing by remember { mutableStateOf<String?>(null) }
    var editText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var invite by remember { mutableStateOf(false) }
    var invites by remember(account) { mutableStateOf(emptyList<AccountIncomingInvite>()) }
    val scope = rememberCoroutineScope()
    val chats = chatState()
    LaunchedEffect(account, refresh) {
        try {
            val list = withContext(Dispatchers.IO) {
                AccountClient.friends(AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null))
            }
            check(list.contact == account)
            friends = list.friends
            names = list.profiles.mapValues { it.value.name }.filterValues { it.isNotBlank() }
            saved = AccountChats.load(context)
            remark = FriendRemark.load(context)
            // A8（S1 2026-12-19）：待我處理的好友邀請佇列（指定對象）
            invites = runCatching {
                withContext(Dispatchers.IO) { AccountClient.incomingInvites(AccountStore.deviceSecret(context) ?: "") }
            }.getOrDefault(emptyList())
            error = null
        } catch (e: Exception) {
            friends = emptyList()
            error = accountFailure(e)
        }
    }
    fun nameOf(id: String): String =
        remark[id]?.takeIf { it.isNotBlank() }
            ?: names[id]?.takeIf { it.isNotBlank() }
            ?: saved.firstOrNull { it.peer == id }?.name?.takeIf { it.isNotBlank() }
            ?: chats.groups.asSequence().flatMap { it.members.asSequence() }.firstOrNull { it.id == id }?.name?.takeIf { it.isNotBlank() }
            ?: id
    fun commonGroups(id: String) = chats.groups.filter { g -> !g.dm && g.members.any { m -> m.id == id } }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (showInvite) PaperPill("好友邀請".tr, small = true) { invite = !invite }
        PaperPill("重新整理".tr, small = true) { refresh++ }
    }
    if (invite && showInvite) AccountFriends { refresh++ }
    if (invites.isNotEmpty()) {
        ContactTitle("好友邀請".tr, "{0} 個".trf(invites.size))
        invites.forEach { inv ->
            val nm = inv.from.name.ifBlank { inv.from.contact }
            ContactsCard {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ContactAvatar(nm.trim().take(1).ifBlank { "?" }, Paper.gold)
                    Column(Modifier.weight(1f)) { ContactLine(nm, "想加你為好友".tr) }
                    PaperPill("接受".tr, small = true) {
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) { AccountClient.acceptIncoming(AccountStore.deviceSecret(context) ?: "", inv.id) }
                            }
                            invites = invites.filter { it.id != inv.id }; refresh++
                        }
                    }
                    PaperPill("婉拒".tr, small = true) {
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) { AccountClient.declineIncoming(AccountStore.deviceSecret(context) ?: "", inv.id) }
                            }
                            invites = invites.filter { it.id != inv.id }
                        }
                    }
                }
            }
        }
    }
    error?.let { DP(it.tr) }
    val shown = friends.filter { id -> id.contains(query, true) || nameOf(id).contains(query, true) }
    if (shown.isNotEmpty()) {
        ContactTitle("好友".tr, "{0} 人".trf(shown.size))
        Label("常用好友 · 點 💬 直接聊、📞 直接打".tr, 12.5f, Paper.muted, 400, 19f)
        Spacer(Modifier.height(6.dp))
    }
    shown.forEach { friend ->
        val nm = nameOf(friend)
        val gs = commonGroups(friend)
        val last = saved.firstOrNull { it.peer == friend }
        val sub = when {
            gs.isNotEmpty() -> "共同群組 · {0}".trf(gs.first().name) + if (gs.size > 1) " 等 ${gs.size} 個" else ""
            last != null -> "最近：{0}".trf(last.text.replace('\n', ' ').take(28))
            else -> "尚未聊天".tr
        }
        ContactsCard {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.touch("account:profile:$friend") { openProfile(friend) }) {
                    ContactAvatar(nm.trim().take(1).ifBlank { "?" },
                        listOf(Paper.blue, Paper.green, Paper.gold)[kotlin.math.abs(friend.hashCode()) % 3])
                }
                Column(Modifier.weight(1f).touch("account:rename:$friend") { editing = friend; editText = remark[friend].orEmpty() }) { ContactLine(nm, sub) }
                Box(Modifier.size(42.dp).background(Paper.gold, CircleShape).border(1.14.dp, Paper.gold, CircleShape)
                    .touch("account:dm:$friend") { open(friend) }, contentAlignment = Alignment.Center) {
                    Label("💬", 17f, Paper.card, 400, literal = true)
                }
                Box(Modifier.size(42.dp).background(Paper.ground, CircleShape).border(1.14.dp, Paper.darkLine, CircleShape)
                    .touch("account:call:$friend") { open("call") }, contentAlignment = Alignment.Center) {
                    Label("📞", 17f, Paper.navy, 400, literal = true)
                }
            }
        }
    }
    if (shown.isNotEmpty()) {
        Spacer(Modifier.height(14.dp))
        ContactsCard {
            Column(Modifier.padding(vertical = 11.dp)) {
                Label("好友 ≠ 群組，資料不會自動分享".tr, 15f, Paper.navy, 900, 22f)
                Spacer(Modifier.height(4.dp))
                Label("加好友只是能一對一對話、通話、邀請進群組；你的飲食、健康、記錄不會因此被看到。邀好友進群組後，他也只看得到該群組的佈告欄與活動。".tr,
                    13.5f, Paper.muted, 400, 20f)
            }
        }
    }
    editing?.let { id ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { editing = null },
            title = { androidx.compose.material3.Text("顯示名稱".tr) },
            text = {
                BasicTextField(editText, { editText = it.take(24) }, Modifier.fillMaxWidth().testTag("remarkInput"),
                    singleLine = true,
                    textStyle = TextStyle(color = Paper.navy, fontSize = 16.sp, lineHeight = 23.sp),
                    cursorBrush = SolidColor(Paper.navy),
                    decorationBox = { f ->
                        if (editText.isEmpty()) Label("這台手機顯示的名字".tr, 16f, Paper.muted, 400, 23f)
                        f()
                    })
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { editing = null }) { androidx.compose.material3.Text("取消".tr) } },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    FriendRemark.set(context, id, editText)
                    remark = FriendRemark.load(context)
                    editing = null
                }) { androidx.compose.material3.Text("儲存".tr) }
            },
        )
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
    // 底下輸入列與面板（照 LINE）：panel 0＝無、1＝貼圖、2＝「＋」選單。面板在輸入列下面展開（同 LINE）。
    var panel by remember(peer) { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var invalid by remember { mutableStateOf(false) }
    var peerRead by remember { mutableStateOf(0) }
    val myLang = when (com.example.voiceai.shared.I18n.lang) { "en" -> "en"; "ko" -> "ko"; else -> "zh-TW" }

    suspend fun exchange(text: String? = null, client: String? = null) {
        val after = messages.lastOrNull()?.seq ?: 0
        try {
            val received = withContext(Dispatchers.IO) {
                if (AccountStore.contact(context) != account) throw AccountServiceError(401, null)
                val secret = AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null)
                AccountClient.messages(secret, peer, after, text, client, if (text != null) myLang else null)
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

    fun sendSticker(emoji: String) {
        if (sending) return
        sending = true
        val client = UUID.randomUUID().toString().replace("-", "")
        scope.launch { try { exchange(emoji, client) } finally { sending = false } }
    }

    LaunchedEffect(account, peer) {
        while (isActive && !invalid) {
            if (!sending) exchange()
            delay(if (error == null) 3500 else 12000)
        }
    }
    val lastOther = messages.lastOrNull { it.from != account }?.seq ?: 0
    LaunchedEffect(lastOther) {
        if (lastOther > 0) runCatching {
            val secret = AccountStore.deviceSecret(context) ?: return@runCatching
            peerRead = AccountClient.markRead(secret, peer, lastOther).peerRead
        }
    }
    val savedName = remember(account, peer) { AccountChats.load(context).firstOrNull { it.peer == peer }?.name.orEmpty() }
    val remarkName = remember(account, peer) { FriendRemark.load(context)[peer].orEmpty() }
    var srvName by remember(account, peer) { mutableStateOf("") }
    LaunchedEffect(account, peer) {
        srvName = withContext(Dispatchers.IO) {
            runCatching {
                val s = AccountStore.deviceSecret(context) ?: return@runCatching ""
                runCatching { AccountClient.profile(s) }
                AccountClient.profileOf(s, peer).name
            }.getOrNull().orEmpty()
        }
    }
    val peerName = remarkName.ifBlank {
        srvName.ifBlank {
            messages.lastOrNull { it.from != account && it.name.isNotBlank() }?.name?.takeIf { it.isNotBlank() }
                ?: savedName.ifBlank { peer }
        }
    }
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
                        // A4（S1 2026-12-19）：別人的訊息帶語言（m.lang）；跟我語言不同時標在名字後面
                        val langTag = if (!mine && m.lang.isNotBlank()) roomLangName(m.lang) else ""
                        val who = if (mine) "我" else m.name.ifBlank { peerName } + (if (langTag.isNotBlank() && langTag != "國語") " · " + langTag else "")
                        // 貼圖：kind=sticker，或只有 emoji 的文字（舊聊天室同一規則：RemoteTalk.isSticker）→ 不畫氣泡、放大 emoji
                        val txt = m.text
                        if (m.kind == "sticker") StickerBubble(mine, m.sticker.orEmpty())
                        else if (!txt.isNullOrBlank() && RemoteTalk.isSticker(txt)) StickerBubble(mine, txt.trim())
                        else RoomBubble(mine = mine, name = who, showName = line.first, showAvatar = line.first,
                            avatarTint = tintOf(m.from), time = if (line.showTime) chatFormat.clock(m.at) else null,
                            state = if (mine && peerRead >= m.seq) "已讀".tr else null, content = {
                                val ink = if (mine) RoomInk.mineInk else RoomInk.otherInk
                                Column {
                                    Label(m.text.orEmpty(), 16f, ink, 400, 23f, literal = true)
                                    // A4：對方訊息附的譯文（translated）顯示在原文下面
                                    val tr = m.translated
                                    if (!mine && !tr.isNullOrBlank() && tr != m.text) {
                                        Spacer(Modifier.height(4.dp))
                                        Label("譯文".tr, 11.5f, RoomInk.otherInk.copy(alpha = .65f), 700, 16f)
                                        Label(tr, 14f, RoomInk.otherInk.copy(alpha = .85f), 400, 20f, literal = true)
                                    }
                                }
                            })
                    }
                    is RoomLine.Queued -> {}
                }
            }
        }
        error?.let {
            Label(it, 13f, RoomInk.danger, 500, 19f, modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp), literal = true)
        }
        // 輸入列（照 LINE）：左「＋」選單｜中間圓角輸入框｜右「☺」貼圖（打字時變「傳送」）
        if (!invalid) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).heightIn(min = 64.dp),
            verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(42.dp).clip(CircleShape)
                    .background(if (panel == 2) Paper.sel else Paper.card, CircleShape)
                    .border(1.dp, if (panel == 2) Paper.gold else Paper.line, CircleShape)
                    .touch("account:plus") { panel = if (panel == 2) 0 else 2 },
                contentAlignment = Alignment.Center) { Label("＋", 22f, Paper.navy, 500, literal = true) }
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(Paper.round(22.dp))
                    .background(Paper.card, Paper.round(22.dp))
                    .border(1.dp, if (panel != 0) Paper.gold else Paper.line, Paper.round(22.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(draft, { draft = it.take(2000); if (it.isNotEmpty() && panel != 0) panel = 0 },
                    Modifier.fillMaxWidth().testTag("account:message"), maxLines = 4,
                    textStyle = TextStyle(color = Paper.navy, fontSize = 16.sp, lineHeight = 23.sp),
                    cursorBrush = SolidColor(Paper.navy),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    decorationBox = { field ->
                        if (draft.isEmpty()) Label("輸入訊息".tr, 16f, Paper.muted, 400, 23f)
                        field()
                    })
            }
            if (draft.isNotBlank()) {
                Box(Modifier.heightIn(min = 48.dp).clip(Paper.round(22.dp)).background(Paper.navy, Paper.round(22.dp))
                        .touch("account:send") { send() }.padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center) { Label("傳送".tr, 15f, Paper.card, 900, 21f) }
            } else {
                Box(Modifier.size(42.dp).clip(CircleShape)
                        .background(if (panel == 1) Paper.sel else Paper.card, CircleShape)
                        .border(1.dp, if (panel == 1) Paper.gold else Paper.line, CircleShape)
                        .touch("account:stickers") { panel = if (panel == 1) 0 else 1 },
                    contentAlignment = Alignment.Center) { Label("☺", 24f, Paper.navy, 400, literal = true) }
            }
        }
        // 貼圖面板（LINE 式：在輸入列下面；ChatStore.STICKERS 跟舊聊天室同一套）
        if (!invalid && panel == 1) {
            val ps = Paper.round(18.dp)
            Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp)
                    .clip(ps).background(Paper.card, ps).border(1.dp, Paper.line, ps).padding(vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label("貼圖".tr, 13.5f, Paper.navy, 900, 19f, modifier = Modifier.weight(1f))
                    PaperPill("關閉".tr, small = true) { panel = 0 }
                }
                Spacer(Modifier.height(6.dp))
                Column(Modifier.heightIn(max = 208.dp).verticalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
                    ChatStore.STICKERS.chunked(6).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { emoji ->
                                Box(Modifier.size(44.dp).clip(CircleShape).background(Paper.inset)
                                    .border(1.dp, Paper.line, CircleShape)
                                    .touch("account:sticker:" + emoji) { sendSticker(emoji); panel = 0 },
                                    contentAlignment = Alignment.Center) { Label(emoji, 22f, Paper.navy, 400, literal = true) }
                            }
                        }
                    }
                }
            }
        }
        // 「＋」選單（LINE 式：一排圖示＋字；還不能送的顯示「尚未支援」）
        if (!invalid && panel == 2) {
            val ps = Paper.round(18.dp)
            Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp)
                    .clip(ps).background(Paper.card, ps).border(1.dp, Paper.line, ps).padding(vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    val items = listOf("🖼" to "相簿".tr, "📷" to "拍照".tr, "📍" to "位置".tr, "☺" to "貼圖".tr)
                    items.forEachIndexed { i, (icon, label) ->
                        Column(Modifier.weight(1f).touch("account:plus:" + i) { if (i == 3) panel = 1 },
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(52.dp).clip(Paper.round(16.dp))
                                    .background(if (i == 3) Paper.card else Paper.inset, Paper.round(16.dp))
                                    .border(1.dp, Paper.line, Paper.round(16.dp)),
                                contentAlignment = Alignment.Center) {
                                Label(icon, 24f, if (i == 3) Paper.navy else Paper.navy.copy(alpha = .45f), 400, literal = true)
                            }
                            Spacer(Modifier.height(4.dp))
                            Label(label, 12.5f, if (i == 3) Paper.navy else Paper.muted, 700, 18f)
                            if (i != 3) Label("尚未支援".tr, 10.5f, Paper.muted, 400, 15f)
                        }
                    }
                }
            }
        }
        // 面板開著時多留一點底，避開底欄中央凸起的「大D」鈕
        Spacer(Modifier.height(if (panel != 0) 22.dp else 12.dp))
    }
}
