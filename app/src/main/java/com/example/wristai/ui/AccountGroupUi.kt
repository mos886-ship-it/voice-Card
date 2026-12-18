package com.example.wristai.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.GeoFix
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.ChatFormat
import com.example.voiceai.talkcore.TalkGroup
import com.example.voiceai.talkcore.TalkMsg
import com.example.wristai.AccountClient
import com.example.wristai.FriendRemark
import com.example.wristai.AccountLiveLocationService
import com.example.wristai.AccountStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

/** 帳號端群組（S1 /v1/talk/groups 吃 X-Account-Token）：建立群組／群組邀請／群組首頁／群組聊天。 */
internal object AccountGroupsStore {
    var items by mutableStateOf<List<TalkGroup>>(emptyList())
    var invites by mutableStateOf<List<com.example.voiceai.talkcore.TalkInvite>>(emptyList())
    var loaded by mutableStateOf(false)

    fun accepted(me: String) = items.filter { g -> !g.dm && g.invited.none { it.id == me } }
    fun find(id: String) = items.firstOrNull { it.id == id }

    suspend fun refresh(context: Context): List<TalkGroup> {
        val secret = AccountStore.deviceSecret(context) ?: return items
        val pair = withContext(Dispatchers.IO) { runCatching {
            AccountClient.talkGroups(secret) to AccountClient.talkInvites(secret)
        }.getOrNull() }
        if (pair != null) { items = pair.first; invites = pair.second; loaded = true }
        return items
    }
}

/** 第六個畫面：建立群組（名稱 → 邀請成員 → 確認誰能發起活動，三步）。 */
@Composable internal fun LiveGroupCreate(open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var friends by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }   // contact → 顯示名
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    var anyone by rememberSaveable { mutableStateOf(true) }
    var pins by rememberSaveable { mutableStateOf(listOf("聚會餐敘")) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching {
            val secret = AccountStore.deviceSecret(context) ?: error("no secret")
            val fr = withContext(Dispatchers.IO) { AccountClient.friends(secret) }
            val names = fr.profiles.mapValues { it.value.name }.filterValues { it.isNotBlank() }
            val remark = FriendRemark.load(context)
            friends = fr.friends.map { id -> id to (remark[id]?.takeIf { it.isNotBlank() } ?: names[id]?.takeIf { it.isNotBlank() } ?: id) }
        }
    }
    Column(Modifier.fillMaxSize().testTag("groupCreate").verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Head("建立群組".tr)
            Spacer(Modifier.weight(1f))
            Box(Modifier.clip(Paper.pill).background(Paper.gold.copy(alpha = .18f)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Label("不選類型".tr, 12.5f, Paper.gold, 800, 18f)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0..2) Box(Modifier.size(10.dp).clip(CircleShape)
                .background(if (i <= step) Paper.gold else Paper.line))
        }
        Panel {
            Note("群組只管人：成員、對話、佈告欄。建群不選家庭／登山／打球——要做什麼事，之後在群組裡發起活動時再選活動樣本，同一個群聚餐、登山、打球都能辦，不被類型綁住。".tr)
        }
        when (step) {
            0 -> Panel {
                Head("① 取名字".tr)
                Input("群組名稱（例：我們這一家）".tr, name) { name = it.take(40) }
            }
            1 -> {
                ContactTitle("② 邀請成員".tr, "{0} 人".trf(friends.size))
                Panel {
                    Note(if (friends.isEmpty()) "沒有可邀請的好友。".tr else "點好友加入邀請（對方接受才變成成員）。".tr)
                    friends.forEach { (id, nm) ->
                        val on = id in picked
                        Row(Modifier.fillMaxWidth().touch("groupPick:" + id) { picked = if (on) picked - id else picked + id }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(38.dp).background(Paper.inset, CircleShape).border(1.dp, Paper.line, CircleShape), contentAlignment = Alignment.Center) {
                                Label(nm.trim().take(1).ifBlank { "友" }, 15f, Paper.navy, 900, 20f, literal = true)
                            }
                            Spacer(Modifier.width(10.dp))
                            Label(nm, 15.5f, Paper.navy, 700, 22f, literal = true, modifier = Modifier.weight(1f), maxLines = 1)
                            Label(if (on) "✓ 已邀請".tr else "邀請".tr, 13.5f, if (on) Paper.gold else Paper.muted, 800, 20f)
                        }
                    }
                }
            }
            else -> {
                Panel {
                    Head("③ 確認誰能發起活動".tr)
                    Note("① 取名字（例：我們這一家、週末出遊群） ② 邀請成員（LINE／QR） ③ 確認誰能發起活動".tr)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaperPill("全員可發起（預設）".tr, on = anyone, small = true) { anyone = true }
                        PaperPill("需管理者核准".tr, on = !anyone, small = true) { anyone = false }
                    }
                    Note(if (anyone) "全員都能發起活動，發起者就是主辦人；發布只進建議欄、不推播全群，不怕洗版。".tr
                        else "成員發起先進管理者建議欄，管理者按確認才發布；適合人多的群組。".tr)
                }
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label("📌 " + "釘選常用活動樣本（可跳過）".tr, 16f, Paper.navy, 900, 22f, modifier = Modifier.weight(1f))
                        Label("只是快捷，不是限制".tr, 12f, Paper.blue, 700, 17f)
                    }
                    Note("常辦的活動先釘在群組首頁，發起時一按就好；沒釘的樣本一樣隨時能選，之後用過的會自動排前面。".tr)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("🍲" to "聚會餐敘", "🥾" to "登山健行", "🚴" to "騎乘", "🏸" to "羽球運動", "🏥" to "回診照顧", "✏️" to "自訂活動").forEach { (emoji, key) ->
                            PaperPill(emoji + " " + key.tr, on = key in pins, small = true) {
                                pins = if (key in pins) pins - key else pins + key
                            }
                        }
                    }
                    Note("已釘選：{0} · 之後在群組設定隨時增減".trf(pins.joinToString(" · ")))
                }
                Panel {
                    Label("建好後，群組首頁固定這四件事".tr, 16f, Paper.navy, 900, 22f)
                    Note("管理（活動與待確認）｜對話｜📌 佈告欄｜成員。天天要用的平安回報、飲食週報是常駐卡，自己開關——家人群開平安回報，登山團也可以開，不綁群組類型。".tr)
                }
            }
        }
        error?.let { Note(it) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (step > 0) PaperPill("上一步".tr, small = true) { step-- }
            Spacer(Modifier.weight(1f))
            when {
                step == 0 -> Act("下一步".tr, true) { if (name.isNotBlank()) step = 1 }
                step == 1 -> Act("下一步".tr, true) { if (picked.isNotEmpty()) step = 2 }
                else -> Act(if (busy) "建立中…".tr else "建立完成，看群組首頁".tr, true) {
                    if (busy) return@Act
                    busy = true; error = null
                    scope.launch {
                        try {
                            val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                            val g = withContext(Dispatchers.IO) { AccountClient.createTalkGroup(secret, name.trim(), picked) }
                            AccountGroupsStore.refresh(context)
                            open("accgroup/" + g.id)
                        } catch (e: Exception) { error = "建立群組失敗，請稍後再試。".tr } finally { busy = false }
                    }
                }
            }
        }
        if (step < 2 && (step == 0 || step == 1)) Note(if (step == 0) "先取名字再下一步。".tr else "至少選一位好友再下一步。".tr)
    }
}

/** 群組首頁（管理／對話／佈告欄／成員）。 */
@Composable internal fun LiveGroupHome(gid: String, open: (String) -> Unit) {
    val context = LocalContext.current
    val account = AccountStore.contact(context).orEmpty()
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(gid, tick) { AccountGroupsStore.refresh(context) }
    LaunchedEffect(gid) { while (true) { delay(8_000); tick++ } }
    val g = AccountGroupsStore.find(gid)
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().testTag("groupHome").verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (g == null) { Note("找不到這個群組。".tr); return@Column }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Head(g.name.ifBlank { "群組".tr })
            Spacer(Modifier.weight(1f))
            Label("{0} 人".trf(g.members.size + g.invited.size), 14f, Paper.muted, 700, 20f)
        }
        Choices(listOf("管理".tr, "對話".tr, "佈告欄".tr, "成員".tr), tab) { tab = it }
        when (tab) {
            0 -> {
                Panel {
                    Label("成員".tr, 16f, Paper.navy, 900, 22f)
                    g.members.forEach { m ->
                        Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(34.dp).background(Paper.inset, CircleShape).border(1.dp, Paper.line, CircleShape), contentAlignment = Alignment.Center) {
                                Label(m.name.trim().take(1).ifBlank { "友" }, 14f, Paper.navy, 900, 18f, literal = true)
                            }
                            Spacer(Modifier.width(10.dp))
                            Label(m.name.ifBlank { m.id } + (if (m.id == g.owner) " · 群主".tr else if (m.id == account) " · 我".tr else ""), 15f, Paper.navy, 700, 21f, literal = true, maxLines = 1)
                        }
                    }
                    if (g.invited.isNotEmpty()) {
                        Note("邀請中：{0}".trf(g.invited.joinToString("、") { it.name.ifBlank { it.id } }))
                    }
                }
                Act("💬 " + "對話".tr, true) { open("accgroupchat/" + g.id) }
                if (g.nextEvent != null || g.pending.isNotEmpty()) {
                    Panel {
                        Label("活動".tr, 16f, Paper.navy, 900, 22f)
                        g.nextEvent?.let { Note("{0} · {1}／{2} 人已確認".trf(it.title, it.confirmed, it.total)) }
                        g.pending.firstOrNull()?.let { pend ->
                            Note("要確認：{0}".trf(pend.text.ifBlank { pend.kind }))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PaperPill("參加".tr, small = true) { scope.launch {
                                    runCatching { withContext(Dispatchers.IO) { AccountClient.groupRsvp(AccountStore.deviceSecret(context) ?: error("no secret"), AccountClient.baseUrl(), g.id, pend.eventId, true) } }
                                    tick++
                                } }
                                PaperPill("無法參加".tr, small = true) { scope.launch {
                                    runCatching { withContext(Dispatchers.IO) { AccountClient.groupRsvp(AccountStore.deviceSecret(context) ?: error("no secret"), AccountClient.baseUrl(), g.id, pend.eventId, false) } }
                                    tick++
                                } }
                            }
                        }
                    }
                }
            }
            1 -> { Act("💬 " + "進入對話".tr, true) { open("accgroupchat/" + g.id) } }
            2 -> { Panel { Note("佈告欄：照片與文字只給這個群的成員看（48 小時）。".tr) }
                Act("看佈告欄".tr, true) { open("board") } }
            else -> Panel {
                Label("成員".tr, 16f, Paper.navy, 900, 22f)
                g.members.forEach { m ->
                    Label(m.name.ifBlank { m.id } + (if (m.id == g.owner) " · 群主".tr else ""), 15f, Paper.navy, 700, 22f, literal = true)
                }
                if (g.invited.isNotEmpty()) Note("邀請中：{0}".trf(g.invited.joinToString("、") { it.name.ifBlank { it.id } }))
            }
        }
    }
}

/** 帳號群組聊天室：文字＋位置（當下位置／連續分享位置），S1 /v1/talk/groups 吃 X-Account-Token。 */
@Composable internal fun LiveGroupChat(gid: String, open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val account = AccountStore.contact(context).orEmpty()
    var group by remember(gid) { mutableStateOf<TalkGroup?>(AccountGroupsStore.find(gid)) }
    var msgs by remember(gid) { mutableStateOf<List<TalkMsg>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var locDialog by remember { mutableStateOf(false) }
    val liveActive by AccountLiveLocationService.running.collectAsState()
    val liveUntilMs by AccountLiveLocationService.untilMs.collectAsState()
    val scroll = rememberScrollState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(5_000); now = System.currentTimeMillis() } }
    LaunchedEffect(gid) {
        while (true) {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                val after = msgs.maxOfOrNull { it.seq } ?: 0
                val (g, fresh) = withContext(Dispatchers.IO) { AccountClient.talkGroupPoll(secret, gid, after, 0) }
                if (g.id.isNotBlank()) group = g
                if (fresh.isNotEmpty()) {
                    msgs = (msgs + fresh).distinctBy { it.seq }.sortedBy { it.seq }
                    runCatching { withContext(Dispatchers.IO) { AccountClient.groupRead(secret, gid, msgs.last().seq) } }
                }
                error = null
            }.onFailure { error = "連線失敗，稍後自動重試。".tr }
            delay(3_000)
        }
    }
    LaunchedEffect(msgs.size) { runCatching { scroll.animateScrollTo(scroll.maxValue) } }
    fun post(body: JSONObject, done: () -> Unit = {}) {
        scope.launch {
            try {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                body.put("client", UUID.randomUUID().toString().replace("-", ""))
                withContext(Dispatchers.IO) { AccountClient.groupPost(secret, gid, body) }
                done()
            } catch (e: Exception) { error = "訊息傳不出去，請稍後再試。".tr }
        }
    }
    fun sendText() {
        val t = draft.trim(); if (t.isEmpty() || sending) return
        sending = true; draft = ""
        post(JSONObject().put("kind", "text").put("text", t)) { sending = false }
    }
    fun sendLocation(fix: GeoFix) {
        val body = JSONObject().put("kind", "location").put("lat", fix.lat).put("lon", fix.lon)
            .put("acc", fix.accuracy.toInt()).put("place", fix.place.orEmpty())
        post(body)
    }
    Column(Modifier.fillMaxSize().testTag("groupChat")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).touch("groupChatBack") { open("back") }, contentAlignment = Alignment.Center) {
                Label("‹", 30f, Paper.navy, 400, 34f, literal = true)
            }
            Column(Modifier.weight(1f)) {
                Label(group?.name?.ifBlank { "群組對話".tr } ?: "群組對話".tr, 17f, Paper.navy, 900, 24f, literal = true, maxLines = 1)
                Label("{0} 人 · 帳號群組".trf(group?.members?.size ?: 0), 12f, Paper.muted, 500, 17f)
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            msgs.forEach { m ->
                val mine = m.from == account
                GroupMsg(m, mine, liveActive, now) { AccountLiveLocationService.stop(context) }
            }
            if (msgs.isEmpty()) Note("還沒有訊息，打一句話開始。".tr)
        }
        if (liveActive) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(14.dp)).background(Paper.card)
                .border(1.dp, Paper.line, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Label("📍 " + "連續分享位置".tr + (if (liveUntilMs > 0) " " + chatFormat.clock(liveUntilMs) else ""), 14f, Paper.navy, 700, 20f, literal = true, modifier = Modifier.weight(1f), maxLines = 1)
                PaperPill("停止分享".tr, small = true) { AccountLiveLocationService.stop(context) }
            }
        }
        error?.let { Label(it, 12.5f, Paper.red, 600, 18f, modifier = Modifier.padding(horizontal = 14.dp)) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(Paper.card).border(1.dp, Paper.line, CircleShape)
                .touch("groupPlus") { locDialog = true }, contentAlignment = Alignment.Center) {
                Label("＋", 24f, Paper.navy, 500, 28f, literal = true)
            }
            Spacer(Modifier.width(6.dp))
            OutlinedTextField(draft, { draft = it.take(2000) }, Modifier.weight(1f).testTag("groupInput"),
                placeholder = { Text("輸入訊息".tr) }, maxLines = 4, shape = RoundedCornerShape(18.dp))
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(44.dp).clip(CircleShape).background(Paper.navy)
                .touch("groupSend") { sendText() }, contentAlignment = Alignment.Center) {
                Label("送出".tr, 12.5f, Paper.card, 900, 17f)
            }
        }
    }
    if (locDialog) LocationShareDialog(
        onDismiss = { locDialog = false },
        onSend = { fix -> sendLocation(fix); true },
        onLive = { dur -> AccountLiveLocationService.start(context, peer = "", account = account, durationMs = dur.durationMs ?: -1L, gid = gid); locDialog = false },
        onSendNow = { fix -> sendLocation(fix) })
}

@Composable private fun GroupMsg(m: TalkMsg, mine: Boolean, liveActive: Boolean, now: Long, onStop: () -> Unit) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(16.dp)
    val bg = if (mine) Paper.blue.copy(alpha = .14f) else Paper.card
    val liveMsg = m.kind == "location" && (m.acc ?: 0) < 0
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        if (!mine) Label(m.name.ifBlank { m.from }, 12f, Paper.muted, 700, 17f, literal = true, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
        when {
            m.kind == "location" -> {
                val lat = m.lat ?: 0.0
                val lon = m.lon ?: 0.0
                val place = m.place.orEmpty().trim().take(30)
                val stoppedMarker = (m.acc ?: 0) == -1
                val fresh = now - m.at < 60_000L && !stoppedMarker
                val active = if (mine) liveActive && fresh else fresh
                Column(Modifier.width(250.dp).clip(shape).background(Paper.card)
                    .border(1.dp, Paper.line, shape)
                    .touch("groupLoc:" + m.seq) { openMap(context, lat, lon) }
                    .padding(10.dp)) {
                    val title = if (liveMsg) "連續分享位置".tr else "當下位置".tr
                    Label(title + if (place.isNotBlank()) "　·　$place" else "", 15f, Paper.navy, 800, 20f, maxLines = 1)
                    Spacer(Modifier.height(6.dp))
                    OsmMapPreview(lat, lon, Modifier.fillMaxWidth(), 140.dp)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Label(chatFormat.clock(m.at), 11.5f, Paper.muted, 500, 16f, literal = true)
                        if (liveMsg) {
                            Label(if (active) "分享中".tr else "已停止分享".tr, 11.5f, if (active) Paper.blue else Paper.navy, 500, 16f,
                                modifier = Modifier.weight(1f, fill = active && mine))
                            if (active && mine) PaperPill("停止分享".tr, small = true) { onStop() }
                        } else {
                            Label("已送出：{0}".trf(m.name.ifBlank { m.from }), 11.5f, Paper.navy, 500, 16f, maxLines = 1)
                        }
                    }
                }
            }
            else -> {
                Box(Modifier.clip(shape).background(bg).border(1.dp, Paper.line.copy(alpha = .5f), shape).padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Label(m.text.orEmpty(), 15.5f, Paper.navy, 500, 23f, literal = true)
                }
            }
        }
        Label(chatFormat.clock(m.at), 10.5f, Paper.muted, 400, 14f, literal = true, modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp))
    }
}
