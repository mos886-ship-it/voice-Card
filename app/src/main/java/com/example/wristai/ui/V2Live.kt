package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.ChatState
import com.example.voiceai.talkcore.TalkGroup
import com.example.wristai.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * 正式版的新版（V2 內測 200）：外框不讀模擬工作區，只放手機上真的資料。
 * 聯絡人＝真的聊天室（點了開現有聊天室）；今天＝真的未讀、錄音、飲食；群組活動（建議、投票）還沒接主機＝待補。
 */
internal val LocalV2Live = staticCompositionLocalOf { false }

/** 從新版開的聊天室：關掉聊天室就回新版首頁（不停在舊版聊天清單）。 */
internal object V2Return { var chat by mutableStateOf(false) }

/** 正式版首頁「今天最重要」卡，依優先序：新訊息＞今天的錄音＞空狀態提示。 */
internal enum class LiveTopCard { Messages, Recording, Quiet }

/** 決定正式版首頁「今天最重要」大卡要顯示哪一種（純邏輯，單元測試鎖住）。 */
internal fun liveTopCardKind(hasUnreadChat: Boolean, hasTodayRecording: Boolean): LiveTopCard =
    when {
        hasUnreadChat -> LiveTopCard.Messages
        hasTodayRecording -> LiveTopCard.Recording
        else -> LiveTopCard.Quiet
    }

/** 正式版首頁要不要開新版（我的 →「使用舊版首頁」可以改回去）。 */
internal object V2Home {
    private fun prefs(c: android.content.Context) = c.getSharedPreferences("wristai_settings", 0)
    fun on(c: android.content.Context) = prefs(c).getBoolean("v2_home", true)
    fun set(c: android.content.Context, on: Boolean) = prefs(c).edit().putBoolean("v2_home", on).apply()
    var state by mutableStateOf<Boolean?>(null)
}

private fun Meeting.day() = Instant.ofEpochMilli(createdAt).atZone(ZoneId.systemDefault()).toLocalDate()

/** 一般錄音（不含飲食、翻譯、通話、錄音中）。 */
private fun Meeting.plainRecording() = !FoodLog.isFood(id) && source != TranslationReport.SOURCE && source != "call" && status != MeetingStatus.RECORDING

@Composable internal fun chatState(): ChatState {
    val context = LocalContext.current
    val st = TalkGroups.state.collectAsState().value
    LaunchedEffect(Unit) { TalkGroups.load(context); runCatching { TalkGroups.sync(context) } }   // 讀本機存的訊息（最後一則、未讀）
    return st
}

/** 真的未讀總數（分頁列「聯絡人」的紅點）。 */
@Composable internal fun liveUnread(): Int = chatState().let { it.totalUnread() + it.invites.size } + AccountCallLog.missedCount()

@Composable internal fun LiveTodayBody(open: (String) -> Unit) {
    val context = LocalContext.current
    val chats = chatState()
    val meetings by MeetingStore.meetings.collectAsState()
    val today = LocalDate.now()
    val name = remember { context.getSharedPreferences("wristai_settings", 0).getString("talk_name", null).orEmpty() }
    val me = { g: TalkGroup -> TalkGroups.myId(context, g.base) }
    val unreadGroups = chats.groups.filter { chats.unread(it) > 0 }.sortedByDescending { chats.lastMsg(it)?.at ?: 0L }
    val unread = unreadGroups.sumOf { chats.unread(it) }
    val meals = meetings.filter { FoodLog.isFood(it.id) && it.day() == today }
    val kcal = meals.sumOf { it.nutrition?.kcal ?: 0 }
    val lastRec = meetings.filter { it.plainRecording() }.maxByOrNull { it.createdAt }
    val todayRec = lastRec?.takeIf { it.day() == today }
    val h = java.time.LocalTime.now().hour
    Column(Modifier.fillMaxSize().testTag("liveToday").verticalScroll(rememberScrollState())
        .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(com.example.wristai.R.drawable.v2_c1), null, Modifier.size(56.dp).clip(Paper.round(16.dp))
                .border(1.dp, Paper.line, Paper.round(16.dp)))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Label((if (h < 11) "早安，{0}" else if (h < 18) "午安，{0}" else "晚安，{0}").trf(name.ifBlank { "Dylan" }), 30f, Paper.navy, 700, 40f,
                    serif = true, modifier = Modifier.testTag("todayGreeting"))
                Label(if (unread > 0) "有新訊息，其他的大D都幫你收好了。".tr else "今天很清爽，有事說給大D聽就好。".tr, 17f, Paper.second, 400, 30f)
            }
        }
        Spacer(Modifier.height(18.dp))
        val shape = Paper.round(22.dp)
        val top = unreadGroups.firstOrNull()
        val (title, body, button, go) = when (liveTopCardKind(unreadGroups.isNotEmpty(), todayRec != null)) {
            LiveTopCard.Messages -> {
                val t = top!!
                Quad("{0} 則新訊息".trf(unread),
                    chatFormat.title(t, me(t)) + "：" + (chats.lastMsg(t)?.let { chatFormat.preview(t, it, me(t)) } ?: ""),
                    "看訊息") { open("chatreal/" + TalkGroups.key(t)) }
            }
            LiveTopCard.Recording -> {
                val rec = todayRec!!
                Quad(rec.title ?: "今天的錄音".tr,
                    if (rec.status == MeetingStatus.DONE) "大D 已經整理好重點與待辦。".tr
                    else if (rec.status == MeetingStatus.FAILED) "整理失敗，可以在明細重新整理。".tr
                    else "大D 正在整理：{0}".trf(rec.status.label),
                    "看明細") { open("recdetail/" + rec.id) }
            }
            LiveTopCard.Quiet -> Quad("今天還沒有要留意的事".tr, "有想法、待辦，按「說」告訴大D就好。".tr, "說給大D聽") { open("say") }
        }
        Column(Modifier.fillMaxWidth().clip(shape).background(V2Look.t.tagBlue, shape)
            .border(1.dp, Paper.blueFrame.copy(alpha = .35f), shape).touch("todayTop", go)
            .padding(horizontal = 24.dp, vertical = 26.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Label("今天最重要", 16.5f, Paper.blue, 900, 24f, spacing = .04f, modifier = Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaperPill("🔔 " + "別忘了".tr, small = true) { open("suggestions") }
                    EmaPlaque("EMA".tr, Modifier.testTag("todayEma")) { open("board") }
                }
            }
            Spacer(Modifier.height(10.dp))
            Label(title, 26f, Paper.navy, 700, 36f, serif = true, literal = true, maxLines = 2)
            Spacer(Modifier.height(8.dp))
            Label(body, 16.5f, Paper.second, 400, 31f, literal = true, maxLines = 3, modifier = Modifier.testTag("todayTopBody"))
            Spacer(Modifier.height(18.dp))
            Box(Modifier.heightIn(min = 56.dp).clip(Paper.pill).background(Paper.card, Paper.pill)
                .border(1.5.dp, Paper.blueFrame.copy(alpha = .45f), Paper.pill).touch("todayOpen", go)
                .padding(horizontal = 28.dp), contentAlignment = Alignment.Center) {
                Label(button, 18f, Paper.navy, 900, 24f)
            }
        }
        Spacer(Modifier.height(22.dp))
        FavTodaySection(open)
        Spacer(Modifier.height(22.dp))
        Label("有空再看就好", 14.08f, Paper.muted, 700, 20f, modifier = Modifier.padding(start = 4.dp).testTag("todayQuiet"))
        Spacer(Modifier.height(4.dp))
        val rule = @Composable { Spacer(Modifier.fillMaxWidth().height(.76.dp).background(Paper.line)) }
        rule()
        QuietRow("💬 " + "聊天".tr, if (unread > 0) "{0} 則未讀".trf(unread) else "都看過了".tr,
            "{0} 個聊天室".trf(chats.groups.size), "todayChats") { open("contacts") }
        rule()
        QuietRow("🎙 " + "錄音".tr, lastRec?.let { it.title ?: "未命名錄音".tr } ?: "還沒有錄音".tr,
            lastRec?.let { if (it.day() == today) "今天".tr else it.day().toString() } ?: "按「說」或「錄音」開始".tr, "todayRec") {
            if (lastRec != null) open("recdetail/" + lastRec.id) else open("record")
        }
        rule()
        QuietRow("🍱 " + "飲食".tr, if (meals.isEmpty()) "今天還沒記".tr else "已記 {0} 餐 · 約 {1} 大卡".trf(meals.size, kcal),
            if (meals.isEmpty()) "拍一張就好".tr else "熱量是 AI 估算".tr, "todayFood") { open("foodlog") }
        rule()
        QuietRow("EMA".tr, "拍照打卡".tr, "照片佈告保留 48 小時".tr, "todayBoard", board = true) { open("board") }
    }
}

private data class Quad(val title: String, val body: String, val button: String, val go: () -> Unit)

/** 聊天分頁（2026-12-18 定案）：兩個分頁「對話｜好友」。對話只列聊過的一對一＋群組（照最近訊息排）；好友放全部好友＋群組、加好友／我的 QR／建立／加入群組、邀請與待處理。 */
@Composable internal fun LiveChatsBody(page: String, open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val account = AccountStore.contact(context)
    val callLog by AccountCallLog.entries.collectAsState()
    val tab = if (page == "friends" || page == "groups") 1 else 0
    var query by remember(tab) { mutableStateOf("") }
    var peer by remember(account, tab) { mutableStateOf<String?>(null) }
    var profilePeer by remember(account, tab) { mutableStateOf<String?>(null) }
    if (account != null && profilePeer != null && peer == null) {
        val p = requireNotNull(profilePeer)
        FriendProfileScreen(p, onChat = { profilePeer = null; peer = p },
            onCall = { profilePeer = null; AccountCall.start(context, to = p, video = false) }, onBack = { profilePeer = null })
        return
    }
    if (account != null && peer != null) {
        AccountConversation(account, requireNotNull(peer), back = { peer = null })
        return
    }
    val chats = chatState()
    LaunchedEffect(Unit) { runCatching { TalkGroups.refresh(context); TalkGroups.sync(context) } }
    LaunchedEffect(chats.latest) { runCatching { TalkGroups.sync(context) } }
    val pinned by TalkGroups.pinned(context).collectAsState()
    val sorted = com.example.voiceai.talkcore.ChatFormat.sorted(chats.groups, pinned.orEmpty()) { chats.lastMsg(it)?.at }
    val list = sorted.filter { g ->
        val me = TalkGroups.myId(context, g.base)
        chatFormat.title(g, me).contains(query, true) || chats.lastMsg(g)?.text?.contains(query, true) == true
    }
    val groupList = sorted.filter { g -> !g.dm && chatFormat.title(g, TalkGroups.myId(context, g.base)).contains(query, true) }
    val now = System.currentTimeMillis()
    var acctChats by remember { mutableStateOf(if (account != null) AccountChats.load(context) else emptyList()) }
    var srvChats by remember(account) { mutableStateOf<List<com.example.voiceai.talkcore.AccountChat>>(emptyList()) }
    var srvTick by remember(account) { mutableIntStateOf(0) }
    LaunchedEffect(account, tab) {
        // 帳號一對一對話清單每 5 秒更新（新訊息／未讀）
        if (account != null) while (true) { delay(5_000); srvTick++ }
    }
    var remarks by remember(account) { mutableStateOf(if (account != null) FriendRemark.load(context) else emptyMap()) }
    var acctNames by remember(account) { mutableStateOf(mapOf<String, String>()) }
    LaunchedEffect(tab, chats.latest, account, srvTick) {
        acctChats = if (account != null) AccountChats.load(context) else emptyList()
        remarks = if (account != null) FriendRemark.load(context) else emptyMap()
        // A3（S1 2026-12-19）：帳號一對一對話清單（主機的為準；連不到才用本機 AccountChats）。
        // 注意：要切到 Dispatchers.IO 才不會在主執行緒連網（Android 會丟 NetworkOnMainThreadException，整個 runCatching 靜默失敗）
        if (account != null) {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                acctNames = withContext(Dispatchers.IO) {
                    AccountClient.friends(secret).profiles.mapValues { it.value.name }.filterValues { it.isNotBlank() }
                }
            }
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                srvChats = withContext(Dispatchers.IO) { AccountClient.chats(secret).chats }
            }
            // 帳號群組（S1 /v1/talk/groups 吃 X-Account-Token）：清單＋邀請
            runCatching { AccountGroupsStore.refresh(context) }
        }
    }
    Column(Modifier.fillMaxSize().testTag("liveChats").verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        EveryoneTabs(tab, chats.invites.size, open, chats.totalUnread())
        if (tab == 0) {
            ContactSearch("🔍 搜尋對話", query) { query = it }
            ContactActions("＋ 新對話", "選好友或群組開始聊", "📞 通話翻譯", "選好友直接打，國台客互譯", true, true) {
                open(if (it == 0) "friends" else if (account != null) "acctCallPicker" else "call")
            }
        } else {
            ContactSearch("🔍 " + "搜尋好友／好友群／活動團".tr, query) { query = it }
            ContactActions("＋ 加好友", "LINE／QR／邀請連結", "▦ 我的 QR", "讓朋友掃我加入", true, true) {
                open(if (it == 0) "addFriendLive" else "myQrLive")
            }
            ContactActions("＋ 建立群組", "先選好友群或活動團", "⛓ 加入群組", "先看清楚是哪一種", true, true) {
                open(if (it == 0) { if (account != null) "groupcreate" else "legacyContacts" } else { if (account != null) "joinGroup" else "legacyInvites" })
            }
        }
        if (tab == 0) {
            if (chats.invites.isNotEmpty()) Row(Modifier.fillMaxWidth().clip(Paper.round(16.dp)).background(Paper.card, Paper.round(16.dp))
                .border(1.dp, Paper.line, Paper.round(16.dp)).touch("liveInvites") { open("legacyInvites") }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Label("✉️  " + "{0} 個群組邀請".trf(chats.invites.size), 16f, Paper.navy, 900, 22f, modifier = Modifier.weight(1f), literal = true)
                Label("›", 20f, Paper.muted, 400, 22f, literal = true)
            }
        } else if (account == null && chats.invites.isNotEmpty()) {
            // 好友分頁：群組邀請逐列 接受／婉拒（預覽「好友邀請」卡）
            ContactTitle("群組邀請".tr, "{0} 個".trf(chats.invites.size))
            chats.invites.forEach { inv ->
                Row(Modifier.fillMaxWidth().clip(Paper.round(16.dp)).background(Paper.card, Paper.round(16.dp))
                    .border(1.dp, Paper.line, Paper.round(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Label(inv.name, 16f, Paper.navy, 900, 22f, literal = true, maxLines = 1)
                        Label("{0} 邀請你加入".trf(inv.fromName.ifBlank { inv.from }), 13.5f, Paper.muted, 400, 20f)
                    }
                    PaperPill("接受".tr, small = true) { scope.launch { runCatching { TalkGroups.answer(context, inv, true) } } }
                    Spacer(Modifier.width(6.dp))
                    PaperPill("婉拒".tr, small = true) { scope.launch { runCatching { TalkGroups.answer(context, inv, false) } } }
                }
            }
        }
        if (tab == 0) {
            // 未接來電列在對話頁最上面（照預覽：名字、今天 09:41 · 語音來電 · 響了 32 秒、回撥直接打；可進通話紀錄）
            val missedNow = callLog.filter { it.isMissed && !it.returned }
            if (missedNow.isNotEmpty() && query.isBlank()) {
                val cardShape = Paper.round(16.dp)
                Column(Modifier.fillMaxWidth().clip(cardShape).background(Paper.card, cardShape).border(1.dp, Paper.line, cardShape)
                    .padding(horizontal = 14.dp, vertical = 12.dp).testTag("missedCard"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Label("📞 " + "未接來電".tr, 16f, Paper.navy, 900)
                        CountDot(missedNow.size, 20)
                    }
                    missedNow.take(2).forEach { e ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(40.dp).background(Paper.inset, CircleShape).border(1.dp, Paper.line, CircleShape), contentAlignment = Alignment.Center) {
                                Label(e.name.trim().take(1).ifBlank { "#" }, 16f, Paper.navy, 900, literal = true)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Label(e.name, 15.5f, Paper.navy, 900, 21f, literal = true, maxLines = 1)
                                Label(dayLabelOf(e.at) + " " + clockOf(e.at) + " · " + (if (e.video) "視訊來電".tr else "語音來電".tr) + " · " + "響了 {0} 秒".trf(e.ringSec),
                                    12.5f, Paper.muted, 500, 18f, literal = true, maxLines = 1)
                            }
                            Box(Modifier.background(Paper.red, Paper.pill).touch("missedCallBack:" + e.id) {
                                AccountCallLog.markReturned(peer = e.peer, gid = e.gid)
                                redialCallLog(context, e, "chat")
                            }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Label((if (e.video) "🎥 " else "📞 ") + "回撥".tr, 13.5f, Paper.card, 900, literal = true)
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().heightIn(min = 40.dp).touch("openCallLog", { open("calllog") }), contentAlignment = Alignment.Center) {
                        Label("查看全部通話紀錄 ›".tr, 14.5f, Paper.blue, 900)
                    }
                    Label("像 LINE 一樣：未接、已接、撥出的每一通，都照時間留在跟對方（或群組）的對話串裡，點下方對話進去就看得到，不會消失；建議欄也會提醒你回電。".tr,
                        12.5f, Paper.muted, 500, 19f)
                }
            }
            if (list.isEmpty() && acctChats.isEmpty() && query.isEmpty()) Column(Modifier.fillMaxWidth().clip(Paper.round(18.dp)).background(Paper.card, Paper.round(18.dp))
                .border(1.dp, Paper.line, Paper.round(18.dp)).padding(18.dp)) {
                Label("還沒有聊天", 17f, Paper.navy, 900, 24f)
                Label(if (account != null) "到「好友」分頁選好友開始聊；聊過的會出現在這裡。" else if (TalkStore.bases(context).isEmpty()) "先在「我的 → 設定」連上大D的主機，才能跟家人朋友聊天。" else "加好友或建群組後，聊天會出現在這裡。",
                    14f, Paper.muted, 400, 21f)
            }
            // 對話清單＝帳號一對一（聊過的，記在本機）＋主機對話，照最近訊息時間排
            val convs: List<ConvRow> = (
                list.map { g ->
                    val me = TalkGroups.myId(context, g.base)
                    val last = chats.lastMsg(g)
                    ConvRow(last?.at ?: 0L,
                        chatFormat.title(g, me) + if (g.dm) "" else " (${g.members.size})" + " · " + when (g.kind) { "activity" -> "活動團".tr; "family" -> "家人".tr; else -> "好友群".tr },
                        last?.let { chatFormat.preview(g, it, me) } ?: "還沒有訊息".tr,
                        chats.unread(g), g, null)
                } + (if (srvChats.isNotEmpty()) srvChats.map { c ->
                        val nm = remarks[c.peer]?.takeIf { it.isNotBlank() } ?: c.name.ifBlank { acctNames[c.peer] ?: c.peer }
                        val call = callLog.firstOrNull { it.peer == c.peer }
                        val missedRows = callLog.count { it.isMissed && !it.returned && it.peer == c.peer }
                        val callNewer = call != null && call.at > c.last.at
                        val missed = callNewer && call!!.isMissed
                        ConvRow(
                            at = maxOf(c.last.at, call?.at ?: 0L), title = nm,
                            preview = if (missed) (if (call!!.video) "🎥 未接來電 · 視訊" else "📞 未接來電 · 語音")
                                      else (if (c.last.from == account) "我：" else "") + (c.last.text.orEmpty()),
                            unread = c.unread + missedRows, g = null, peer = c.peer, missed = missed)
                    } else acctChats.map { a ->
                        val call = callLog.firstOrNull { it.peer == a.peer }
                        val missedRows = callLog.count { it.isMissed && !it.returned && it.peer == a.peer }
                        val callNewer = call != null && call.at > a.at
                        val missed = callNewer && call!!.isMissed
                        ConvRow(maxOf(a.at, call?.at ?: 0L),
                            remarks[a.peer]?.takeIf { it.isNotBlank() } ?: a.name.ifBlank { acctNames[a.peer] ?: a.peer },
                            if (missed) (if (call!!.video) "🎥 未接來電 · 視訊" else "📞 未接來電 · 語音") else (if (a.mine) "我：" else "") + a.text,
                            missedRows, null, a.peer, missed)
                    }).filter { c -> query.isBlank() || c.title.contains(query, true) || c.preview.contains(query, true) || (c.peer?.contains(query, true) == true) }
                ).sortedByDescending { it.at }
            convs.forEach { c ->
                val g = c.g
                val dot = if (g != null) Modifier.touch("liveChat:" + TalkGroups.key(g)) { open("chatreal/" + TalkGroups.key(g)) }
                          else Modifier.touch("liveChatA:" + c.peer) { peer = c.peer }
                Row(Modifier.fillMaxWidth().clip(Paper.round(16.dp)).background(Paper.card, Paper.round(16.dp))
                    .border(1.dp, Paper.line, Paper.round(16.dp)).then(dot)
                    .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp).background(Paper.inset, CircleShape).border(1.dp, Paper.line, CircleShape), contentAlignment = Alignment.Center) {
                        Label(if (g != null && !g.dm) "👥" else c.title.trim().take(1).ifBlank { "#" }, 19f, Paper.navy, 900, 24f, literal = true)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Label(c.title, 16f, Paper.navy, 900, 22f, literal = true, maxLines = 1)
                        Label(c.preview, 13.5f, if (c.missed) Paper.red else Paper.muted, if (c.missed) 800 else 400, 20f, literal = true, maxLines = 1)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        if (c.at > 0) Label(chatFormat.listTime(c.at, now), 12f, if (c.missed) Paper.red else Paper.muted, if (c.missed) 900 else 400, 18f, literal = true)
                        if (c.unread > 0) { Spacer(Modifier.height(4.dp)); CountDot(c.unread, 20) }
                    }
                }
            }
        } else {
            if (account != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { ContactTitle("家人／好友名單".tr, "") }
                    PaperPill("管理 ›".tr, small = true) { open("manage") }
                }
                AccountContacts(account, query, true, { peer = it }, { profilePeer = it })
            }
            else PaperPill("加好友・建群組", small = true) { open("legacyContacts") }
            if (account != null) {
                val myInvites = AccountGroupsStore.invites.filter { query.isBlank() || it.name.contains(query, true) }
                if (myInvites.isNotEmpty()) {
                    ContactTitle("群組邀請".tr, "{0} 個".trf(myInvites.size))
                    myInvites.forEach { inv ->
                        Row(Modifier.fillMaxWidth().clip(Paper.round(16.dp)).background(Paper.card, Paper.round(16.dp))
                            .border(1.dp, Paper.line, Paper.round(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Label((if (inv.kind == "activity") "🎯 " else "👥 ") + inv.name.ifBlank { "群組".tr } + " · " + (if (inv.kind == "activity") "活動團" else "好友群").tr, 16f, Paper.navy, 900, 22f, literal = true, maxLines = 1)
                                Label("{0} 邀請你加入{1}".trf(inv.fromName.ifBlank { inv.from }, if (inv.membersCount > 0) " · {0} 人".trf(inv.membersCount) else ""), 13.5f, Paper.muted, 400, 20f)
                            }
                            PaperPill("接受".tr, small = true) { scope.launch {
                                runCatching { val sec = AccountStore.deviceSecret(context) ?: error("no secret")
                                    withContext(Dispatchers.IO) { AccountClient.answerTalkGroup(sec, inv.id, true) } }
                                runCatching { AccountGroupsStore.refresh(context) }
                            } }
                            Spacer(Modifier.width(6.dp))
                            PaperPill("婉拒".tr, small = true) { scope.launch {
                                runCatching { val sec = AccountStore.deviceSecret(context) ?: error("no secret")
                                    withContext(Dispatchers.IO) { AccountClient.answerTalkGroup(sec, inv.id, false) } }
                                runCatching { AccountGroupsStore.refresh(context) }
                            } }
                        }
                    }
                }
                // A22：封存的活動團不占好友頁版面（移到「記錄」頁），好友頁只列未封存。
                val allGroups = AccountGroupsStore.active(account).filter { query.isBlank() || it.name.contains(query, true) }
                // 好友群（friend）與活動團（activity）分開列、不混（Dylan 2026-12-19）
                // 分區：家人／好友名單（上面）、好友群區、活動團區（Dylan 2026-12-19 差異說明）。
                listOf("friend" to "好友群區".tr, "activity" to "活動團區".tr).forEach { (gk, gtitle) ->
                    val myGroups = allGroups.filter { g -> (if (g.kind == "activity") "activity" else "friend") == gk }
                    if (myGroups.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { ContactTitle(gtitle, "{0} 個".trf(myGroups.size)) }
                            PaperPill("管理 ›".tr, small = true) { open(if (gk == "activity") "manage/team" else "manage/group") }
                        }
                        myGroups.forEach { g ->
                            Row(Modifier.fillMaxWidth().clip(Paper.round(16.dp)).background(Paper.card, Paper.round(16.dp))
                                .border(1.dp, Paper.line, Paper.round(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(46.dp).background(Paper.inset, CircleShape).border(1.dp, Paper.line, CircleShape), contentAlignment = Alignment.Center) {
                                    Label(if (gk == "activity") "🎯" else "👥", 19f, Paper.navy, 900, 24f, literal = true)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f).touch("liveAccGroup:" + g.id) { open((if (gk == "activity") "accteam/" else "accgroup/") + g.id) }) {
                                    Label(g.name.ifBlank { gtitle }, 16f, Paper.navy, 900, 22f, literal = true, maxLines = 1)
                                    Label("({0} 人)".trf(g.members.size + g.invited.size) + if (gk == "activity") " · 活動團" else "", 13.5f, Paper.muted, 400, 20f)
                                }
                                Box(Modifier.size(44.dp).touch("liveAccGroupChat:" + g.id) { open("accgroupchat/" + g.id) }, contentAlignment = Alignment.Center) {
                                    Label("💬", 18f, Paper.navy, 900, 22f, literal = true)
                                }
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(Paper.round(14.dp)).background(Paper.card, Paper.round(14.dp))
                    .border(1.dp, Paper.line, Paper.round(14.dp)).touch("openManage", { open("manage") }).padding(12.dp), contentAlignment = Alignment.Center) {
                    Label("解除好友・封鎖・退群刪群 ›".tr, 14.5f, Paper.navy, 800, 21f)
                }
            }
            if (account == null && groupList.isNotEmpty()) {
                // 舊本機主機群組（沒有 S1 kind 欄位時的相容顯示；A22 後帳號路徑不用關鍵字猜種類）。
                ContactTitle("群組".tr, "{0} 個".trf(groupList.size))
                listOf("家庭", "興趣活動", "好友群").forEachIndexed { ci, cat ->
                    val items = groupList.filter { g -> groupCategory(chatFormat.title(g, TalkGroups.myId(context, g.base)), g.kind) == ci }
                    if (items.isEmpty()) return@forEachIndexed
                    ContactTitle(cat.tr, "{0} 個 · {1}".trf(items.size, listOf("平安與聚餐優先", "出席與集合在這確認", "聚餐投票與美食打卡")[ci].tr))
                    items.forEach { g ->
                        val me = TalkGroups.myId(context, g.base)
                        val title = chatFormat.title(g, me)
                        Row(Modifier.fillMaxWidth().clip(Paper.round(16.dp)).background(Paper.card, Paper.round(16.dp))
                            .border(1.dp, Paper.line, Paper.round(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(46.dp).background(Paper.inset, CircleShape).border(1.dp, Paper.line, CircleShape), contentAlignment = Alignment.Center) {
                                Label("👥", 19f, Paper.navy, 900, 24f, literal = true)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f).touch("liveGroupHome:" + TalkGroups.key(g)) { open("chatreal/" + TalkGroups.key(g)) }) {
                                Label(title, 16f, Paper.navy, 900, 22f, literal = true, maxLines = 1)
                                Label("(" + "{0} 人".trf(g.members.size) + ")", 13.5f, Paper.muted, 400, 20f)
                                // A7（S1 2026-12-19）：下一個活動／對我還在待確認的活動（可回覆 參加／無法參加）
                                g.nextEvent?.let { ev ->
                                    Label("{0} · {1}／{2} 人已確認".trf(ev.title, ev.confirmed, ev.total), 13f, Paper.muted, 400, 19f, literal = true, maxLines = 1)
                                }
                                g.pending.firstOrNull()?.let { pend ->
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Label("要確認：{0}".trf(pend.text.ifBlank { pend.kind }), 13f, Paper.navy, 700, 19f, literal = true, modifier = Modifier.weight(1f), maxLines = 1)
                                        PaperPill("參加".tr, small = true) {
                                            scope.launch {
                                                runCatching {
                                                    val sec = AccountStore.deviceSecret(context) ?: error("no secret")
                                                    AccountClient.groupRsvp(sec, g.base, g.id, pend.eventId, true)
                                                }
                                                runCatching { TalkGroups.refresh(context) }
                                            }
                                        }
                                        PaperPill("無法參加".tr, small = true) {
                                            scope.launch {
                                                runCatching {
                                                    val sec = AccountStore.deviceSecret(context) ?: error("no secret")
                                                    AccountClient.groupRsvp(sec, g.base, g.id, pend.eventId, false)
                                                }
                                                runCatching { TalkGroups.refresh(context) }
                                            }
                                        }
                                    }
                                }
                            }
                            Box(Modifier.size(44.dp).touch("liveGroupChat:" + TalkGroups.key(g)) { open("chatreal/" + TalkGroups.key(g)) }, contentAlignment = Alignment.Center) {
                                Label("💬", 18f, Paper.navy, 900, 22f, literal = true)
                            }
                            Box(Modifier.size(44.dp).touch("liveGroupBoard:" + TalkGroups.key(g)) { open("board") }, contentAlignment = Alignment.Center) {
                                Label("📌", 18f, Paper.navy, 900, 22f, literal = true)
                            }
                        }
                    }
                }
            }
        }
        if (tab == 0 && account != null) {
            val accG = AccountGroupsStore.active(account).filter { query.isBlank() || it.name.contains(query, true) }
            if (accG.isNotEmpty()) {
                ContactTitle("好友群／活動團對話".tr, "{0} 個".trf(accG.size))
                accG.forEach { g ->
                    Row(Modifier.fillMaxWidth().clip(Paper.round(16.dp)).background(Paper.card, Paper.round(16.dp))
                        .border(1.dp, Paper.line, Paper.round(16.dp)).touch("liveAccGroupRow:" + g.id) { open("accgroupchat/" + g.id) }
                        .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(46.dp).background(Paper.inset, CircleShape).border(1.dp, Paper.line, CircleShape), contentAlignment = Alignment.Center) {
                            Label("👥", 19f, Paper.navy, 900, 24f, literal = true)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Label((if (g.kind == "activity") "🎯 " else "👥 ") + g.name.ifBlank { if (g.kind == "activity") "活動團".tr else "好友群".tr }, 16f, Paper.navy, 900, 22f, literal = true, maxLines = 1)
                            Label("{0} 人".trf(g.members.size) + " · " + (if (g.kind == "activity") "活動團".tr else "好友群".tr), 13.5f, Paper.muted, 400, 20f)
                        }
                        Label("›", 20f, Paper.muted, 400, 22f, literal = true)
                    }
                }
            }
        }
        Label("V2 聊天室：文字、貼圖、回覆、收回、已讀、翻譯。", 12.5f, Paper.muted, 400, 19f)
    }
}

/** 群組三分區（暫用規則）：S1 群組目前沒有分類欄位，先用名稱關鍵字（家庭／興趣活動／好友群）。之後改讀伺服器欄位。 */
internal fun groupCategory(name: String, kind: String = ""): Int {
    // A6（S1 2026-12-19）：主機給的分類欄位 family／activity／friend 優先；沒有才用名稱關鍵字
    if (kind == "family") return 0
    if (kind == "activity") return 1
    if (kind == "friend") return 2
    if (listOf("家", "爸", "媽", "阿嬤", "阿公", "家族").any { name.contains(it) }) return 0
    if (listOf("登山", "山", "羽球", "球", "騎", "車", "高爾夫", "跑", "健", "游泳", "運動").any { name.contains(it) }) return 1
    return 2
}

/** 建議：群組活動還沒接主機。 */
@Composable internal fun LivePendingBody(which: String) {
    Column(Modifier.fillMaxSize().testTag("livePending").padding(20.dp)) {
        Column(Modifier.fillMaxWidth().clip(Paper.round(18.dp)).background(Paper.card, Paper.round(18.dp))
            .border(1.dp, Paper.line, Paper.round(18.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Label(which + " · " + "待補".tr, 18f, Paper.navy, 900, 26f, literal = true)
            Label("群組活動待補".tr, 15f, Paper.second, 400, 23f)
        }
    }
}

/** 對話分頁一列：主機對話（[g] 有值）或帳號一對一（[peer] 有值）。 */
private data class ConvRow(val at: Long, val title: String, val preview: String, val unread: Int, val g: TalkGroup?, val peer: String?, val missed: Boolean = false)
