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
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 帳號端群組（S1 /v1/talk/groups 吃 X-Account-Token）：建立群組／群組邀請／群組首頁／群組聊天。 */
internal object AccountGroupsStore {
    var items by mutableStateOf<List<TalkGroup>>(emptyList())
    var invites by mutableStateOf<List<com.example.voiceai.talkcore.TalkInvite>>(emptyList())
    var loaded by mutableStateOf(false)

    fun accepted(me: String) = items.filter { g -> !g.dm && g.invited.none { it.id == me } }
    /** A22：好友頁只列未封存的群（封存的活動團挪到「記錄」頁）。 */
    fun active(me: String) = accepted(me).filter { !it.archived }
    /** A22：已封存的活動團（記錄頁用；資料不刪）。 */
    fun archived(me: String) = accepted(me).filter { it.archived }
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

/**
 * 第六個畫面：建立群組（Dylan 2026-12-20 定案流程）：
 * 好友群＝取名字 → 邀成員；活動團＝命名 → 選種類（活動樣本）→ 選友。
 * （先分好友群／活動團兩種；誰能發起活動預設全員、不佔步驟，之後在群組設定改。）
 */
@Composable internal fun LiveGroupCreate(open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var kind by rememberSaveable { mutableStateOf("friend") }   // friend＝好友群、activity＝活動團
    var name by rememberSaveable { mutableStateOf("") }
    var dateText by rememberSaveable { mutableStateOf("") }
    var sampleKey by rememberSaveable { mutableStateOf("dinner") }   // 活動團選種類（活動樣本）
    var friends by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }   // contact → 顯示名
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    val account = AccountStore.contact(context).orEmpty()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val sampleList = listOf(
        Triple("dinner", "🍲", "聚會餐敘"), Triple("hiking", "🥾", "登山健行"), Triple("cycling", "🚴", "騎乘"),
        Triple("badminton", "🏸", "羽球運動"), Triple("golf", "⛳", "高爾夫球"), Triple("care", "🏥", "回診照顧"),
        Triple("custom", "✏️", "自訂活動"),
    )
    val totalSteps = if (kind == "activity") 3 else 2
    LaunchedEffect(Unit) {
        runCatching {
            val secret = AccountStore.deviceSecret(context) ?: error("no secret")
            val fr = withContext(Dispatchers.IO) { AccountClient.friends(secret) }
            val names = fr.profiles.mapValues { it.value.name }.filterValues { it.isNotBlank() }
            val remark = FriendRemark.load(context)
            friends = fr.friends.map { id -> id to (remark[id]?.takeIf { it.isNotBlank() } ?: names[id]?.takeIf { it.isNotBlank() } ?: id) }
        }
        runCatching { AccountGroupsStore.refresh(context) }   // 選友可以整群加入好友群
    }
    val friendIds = remember(friends) { friends.map { it.first }.toSet() }
    val friendGroups = AccountGroupsStore.active(account)   // 好友群（不含活動團、封存）
    val stepLabel = when {
        kind == "friend" && step == 0 -> "① " + "取名字".tr
        kind == "friend" && step == 1 -> "② " + "邀成員".tr
        kind == "activity" && step == 0 -> "① " + "命名".tr
        kind == "activity" && step == 1 -> "② " + "選種類".tr
        else -> "③ " + "選友".tr
    }
    Column(Modifier.fillMaxSize().testTag("groupCreate").verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackFriend { open("friends") }
            Spacer(Modifier.width(8.dp))
            Head("建立好友群／活動團".tr)
            Spacer(Modifier.weight(1f))
            Box(Modifier.clip(Paper.pill).background(Paper.gold.copy(alpha = .18f)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Label(if (kind == "friend") "好友群".tr else "活動團".tr, 12.5f, Paper.gold, 800, 18f)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until totalSteps) Box(Modifier.size(10.dp).clip(CircleShape)
                .background(if (i <= step) Paper.gold else Paper.line))
            Spacer(Modifier.width(4.dp))
            Label(stepLabel, 13.5f, Paper.navy, 800, 20f, literal = true)
        }
        // 先分兩種：👥 好友群（預設）／🎯 活動團
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                Triple("friend", "👥 " + "好友群".tr, "長期關係 · 常駐不消失\n例：我們這一家、老朋友聚餐".tr),
                Triple("activity", "🎯 " + "活動團".tr, "以活動命名 · 標日期、結束封存\n例：週六登山團、週三羽球夜".tr)
            ).forEach { (k, title, sub) ->
                val on = kind == k
                val shape = Paper.round(16.dp)
                Column(Modifier.weight(1f).clip(shape).background(if (on) Paper.sel.copy(alpha = .45f) else Paper.card)
                    .border(if (on) 2.5.dp else 1.14.dp, if (on) Paper.gold else Paper.line, shape)
                    .touch("createKind:" + k) { if (kind != k) { kind = k; step = 0 } }.padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Label(title, 16.5f, Paper.navy, 900, 22f)
                    Label(sub, 12.5f, Paper.muted, 500, 18f)
                }
            }
        }
        Note(if (kind == "friend") "好友群：取名字 → 邀成員，兩步就好。建好常駐在好友頁；之後要辦事，在群裡按「＋ 發起活動」選樣本，聚餐、登山、打球都能辦。".tr
            else "活動團：命名 → 選種類（帶入那場活動的模組）→ 選友。以活動命名、標日期，建立完成直接進活動團首頁；團員只看這一團、不自動變好友，辦完整團封存進記錄。".tr)
        when (step) {
            0 -> Panel {
                Head(if (kind == "friend") "① " + "取名字".tr else "① " + "命名".tr)
                Input((if (kind == "friend") "好友群名稱（關係名，例：我們這一家）".tr else "活動團名稱（活動名，例：週六登山團）".tr), name) { name = it.take(40) }
                if (kind == "activity") Input("日期（例：12/20 週六；留空＝時間待定，之後投票）".tr, dateText) { dateText = it.take(20) }
            }
            1 -> if (kind == "activity") {
                Panel {
                    Head("② " + "選種類".tr)
                    Note("選這場活動的樣本，建好直接帶入那場活動（出席、集合點、清單、費用、投票、照片…）。聚會餐敘會先帶入 出席確認／訂位／點餐投票／忌口彙整／費用分帳／美食打卡。".tr)
                    sampleList.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { (k, emoji, label) ->
                                val on = sampleKey == k
                                val shape = Paper.round(14.dp)
                                Column(Modifier.weight(1f).heightIn(min = 64.dp).clip(shape).background(if (on) Paper.sel.copy(alpha = .45f) else Paper.card)
                                    .border(if (on) 2.dp else 1.14.dp, if (on) Paper.gold else Paper.line, shape)
                                    .touch("createSample:" + k) { sampleKey = k },
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Label(emoji + " " + label.tr, 13.5f, Paper.navy, 800, 20f, literal = true, maxLines = 1)
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            } else {
                ContactTitle("② " + "邀成員".tr, "{0} 人".trf(friends.size))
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
                GroupPickSection(friendGroups, friendIds, account, picked) { picked = it }
            }
            else -> {
                ContactTitle("③ " + "選友".tr, "{0} 人".trf(friends.size))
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
                // 選友包括群：從好友群整群加入（只加你的好友、不含自己）
                GroupPickSection(friendGroups, friendIds, account, picked) { picked = it }
            }
        }
        error?.let { Note(it) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (step > 0) PaperPill("上一步".tr, small = true) { step-- }
            Spacer(Modifier.weight(1f))
            if (step < totalSteps - 1) {
                Act("下一步".tr, true) {
                    if (step == 0 && name.isNotBlank()) step = 1
                    else if (step == 1 && kind == "activity") step = 2
                }
            } else {
                Act(if (busy) "建立中…".tr else if (kind == "friend") "建立完成，看好友群首頁".tr else "建立完成，看活動團首頁".tr, true) {
                    if (busy) return@Act
                    busy = true; error = null
                    scope.launch {
                        try {
                            val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                            val eventDate = if (kind == "activity") parseDateTime(dateText)?.let { ms ->
                                java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(ms))
                            }.orEmpty() else ""
                            val g = withContext(Dispatchers.IO) {
                                AccountClient.createTalkGroup(secret, name.trim(), picked, kind, canHost = "all", pinned = emptyList(), eventDate = eventDate)
                            }
                            // 活動團本身就是一場活動（A22）：建團時一併建立第一場活動（標題＝團名、種類＝選的樣本、日期有填就帶、沒填時間待定）
                            if (kind == "activity") {
                                runCatching {
                                    val body = JSONObject().put("title", name.trim()).put("sample", sampleKey)
                                        .put("invite_scope", "all").put("publish", true)
                                        .put("modules", JSONArray(if (sampleKey == "dinner") listOf("出席確認", "訂位", "點餐投票", "忌口彙整", "費用分帳", "美食打卡") else emptyList<String>()))
                                    val at = parseDateTime(dateText)
                                    if (at != null) body.put("at", at) else body.put("poll", true)
                                    withContext(Dispatchers.IO) { AccountClient.createGroupEvent(secret, g.id, body) }
                                }
                            }
                            AccountGroupsStore.refresh(context)
                            open((if (kind == "friend") "accgroup/" else "accteam/") + g.id)
                        } catch (e: Exception) { error = "建立群組失敗，請稍後再試。".tr } finally { busy = false }
                    }
                }
            }
        }
        if (step == 0) Note("先取名字再下一步。".tr)
        else if (step == totalSteps - 1 && picked.isEmpty()) Note("至少選一位好友再下一步。".tr)
    }
}

/** 選友包括群：好友群整群加入邀請（只加入你好友名單裡的成員、不含自己；再點一次取消這群）。 */
@Composable private fun GroupPickSection(groups: List<TalkGroup>, friendIds: Set<String>, account: String,
                                        picked: List<String>, onChange: (List<String>) -> Unit) {
    if (groups.isEmpty()) return
    Panel {
        Label("👥 " + "從好友群加入".tr, 15.5f, Paper.navy, 900, 21f)
        Note("點一個好友群＝把它裡面是你的好友一次加入（不是好友的成員不會被邀請、你自己不算）；再點一次就取消這群。".tr)
        groups.forEach { g ->
            val ids = g.members.map { it.id }.filter { it in friendIds && it != account }.distinct()
            if (ids.isNotEmpty()) {
                val all = ids.all { it in picked }
                val names = g.members.filter { it.id in ids }.map { it.name.ifBlank { it.id } }
                Row(Modifier.fillMaxWidth().touch("groupPickGroup:" + g.id) {
                    onChange(if (all) picked - ids.toSet() else (picked + ids).distinct())
                }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).background(Paper.inset, CircleShape).border(1.dp, Paper.line, CircleShape), contentAlignment = Alignment.Center) {
                        Label("👥", 16f, Paper.navy, 800, 20f, literal = true)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Label(g.name, 15.5f, Paper.navy, 700, 22f, literal = true, maxLines = 1)
                        Label("{0} 位好友：{1}".trf(ids.size, names.joinToString("、")), 12.5f, Paper.muted, 500, 18f, literal = true, maxLines = 2)
                    }
                    Label(if (all) "✓ 已加入".tr else "加入整群".tr, 13.5f, if (all) Paper.gold else Paper.muted, 800, 20f)
                }
            }
        }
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
    var events by remember { mutableStateOf<JSONArray?>(null) }
    var evTick by remember { mutableIntStateOf(0) }
    val isTeam = g?.kind == "activity"
    LaunchedEffect(gid, evTick) { events = fetchEvents(context, gid) }
    LaunchedEffect(gid) { while (true) { delay(6_000); evTick++ } }
    fun rsvp(eid: String, answer: String) {
        scope.launch {
            runCatching {
                val sec = AccountStore.deviceSecret(context) ?: error("no secret")
                withContext(Dispatchers.IO) { AccountClient.groupEventAction(sec, gid, eid, "rsvp", JSONObject().put("answer", answer)) }
            }
            evTick++
        }
    }
    fun duplicate(eid: String) {
        scope.launch {
            runCatching {
                val sec = AccountStore.deviceSecret(context) ?: error("no secret")
                withContext(Dispatchers.IO) { AccountClient.groupEventAction(sec, gid, eid, "duplicate") }
            }
            evTick++
        }
    }
    Column(Modifier.fillMaxSize().testTag("groupHome").verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (g == null) { Note("找不到這個群組。".tr); return@Column }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Head((if (isTeam) "🎯 " else "👥 ") + g.name.ifBlank { "群組".tr })
            Spacer(Modifier.weight(1f))
            Label((if (isTeam) "活動團" else "好友群").tr + " · " + "{0} 人".trf(g.members.size + g.invited.size), 13f, Paper.muted, 700, 20f)
            Spacer(Modifier.width(6.dp))
            PaperPill("群組管理 ›".tr, small = true) { open(if (isTeam) "manage/team" else "manage/group") }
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
                val canHost = g.canHost == "all" || g.owner == account
                if (!isTeam) {
                    if (canHost) Act("＋ " + "發起活動".tr, true) { open("accgroup/" + g.id + "/eventcreate") }
                    if (g.pinnedSamples.isNotEmpty()) {
                        Note("📌 " + "常用活動樣本".tr)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            g.pinnedSamples.forEach { k -> PaperPill(eventSampleLabel(k), small = true) { open("accgroup/" + g.id + "/eventcreate") } }
                        }
                    }
                    val list = events?.let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it) } }
                        ?.filter { it.optString("status") != "draft" && it.optString("status") != "cancelled" } ?: emptyList()
                    val next = list.firstOrNull { it.optString("status") == "open" || it.optString("status") == "confirmed" }
                    if (next != null) {
                        Label("下一個活動 · 點卡片看詳情".tr, 14f, Paper.muted, 700, 20f)
                        EventCard(g.id, next, onRsvp = { ans -> rsvp(next.optString("id"), ans) },
                            onOpen = { open("accgroup/" + g.id + "/event/" + next.optString("id")) })
                    }
                    val history = list.filter { it !== next }
                    if (history.isNotEmpty()) {
                        Label("這個群組發起過的活動".tr, 14f, Paper.muted, 700, 20f)
                        history.forEach { ev ->
                            EventCard(g.id, ev, onRsvp = { ans -> rsvp(ev.optString("id"), ans) },
                                onOpen = { open("accgroup/" + g.id + "/event/" + ev.optString("id")) },
                                onDuplicate = if (canHost) ({ duplicate(ev.optString("id")) }) else null)
                        }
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

/** 活動團首頁（Dylan 2026-12-19 定義：人 > 群 > 團；預覽第九個畫面）：以這場活動為主，用 S1 events 真實資料。 */
@Composable internal fun LiveTeamHome(gid: String, open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val account = AccountStore.contact(context).orEmpty()
    var tick by remember { mutableIntStateOf(0) }
    var events by remember { mutableStateOf<JSONArray?>(null) }
    var detail by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(gid, tick) {
        AccountGroupsStore.refresh(context)
        val arr = fetchEvents(context, gid)
        events = arr
        val list = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .filter { it.optString("status") != "draft" && it.optString("status") != "cancelled" }
        val top = list.lastOrNull()
        detail = top?.optString("id")?.let { fetchEvent(context, gid, it) }
    }
    LaunchedEffect(gid) { while (true) { delay(8_000); tick++ } }
    val g = AccountGroupsStore.find(gid)
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().testTag("teamHome").verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (g == null) { Note("找不到這個群組。".tr); return@Column }
        val ev = detail
        Row(verticalAlignment = Alignment.CenterVertically) {
            Head("🎯 " + g.name.ifBlank { "活動團".tr })
            Spacer(Modifier.weight(1f))
            Box(Modifier.clip(Paper.pill).background(Paper.gold.copy(alpha = .18f)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Label("活動團".tr + " · " + "{0} 人".trf(g.members.size + g.invited.size), 12.5f, Paper.gold, 800, 18f)
            }
            Spacer(Modifier.width(6.dp))
            PaperPill("群組管理 ›".tr, small = true) { open("manage/team") }
        }
        if (g.archived) Note("已封存 · 只能查看；出席、費用、照片紀錄都保留。".tr)
        if (ev == null) {
            Note("這個活動團還沒有活動資料。".tr)
        } else {
            val eid = ev.optString("id")
            val status = ev.optString("status", "open")
            val host = ev.optString("host"); val manager = host == account || g.owner == account
            fun act(action: String, body: JSONObject = JSONObject()) {
                scope.launch {
                    runCatching {
                        val sec = AccountStore.deviceSecret(context) ?: error("no secret")
                        withContext(Dispatchers.IO) { AccountClient.groupEventAction(sec, gid, eid, action, body) }
                    }
                    tick++
                }
            }
            val at = ev.optLong("at").takeIf { it > 0 }
            val place = evPlaceName(ev)
            Note(listOfNotNull(
                at?.let { fmtAt(it) + " " + "集合".tr },
                place.takeIf { it.isNotBlank() }?.let { "📍 " + it }.takeIf { false },
                if (status == "archived") "已封存".tr else "結束自動封存進記錄".tr
            ).joinToString(" · "))
            Choices(listOf("出席".tr, "對話".tr, "📌 " + "佈告欄".tr, "成員".tr, "集合點".tr, "清單".tr, "費用".tr), tab) { tab = it }
            when (tab) {
                0 -> {
                    EventCard(gid, ev, onRsvp = { ans -> act("rsvp", JSONObject().put("answer", ans)) },
                        onOpen = { open("accgroup/" + gid + "/event/" + eid) })
                    Panel {
                        val att = ev.optJSONObject("attendees")
                        fun names(k: String): List<String> = att?.optJSONArray(k)?.let { arr ->
                            (0 until arr.length()).map { i -> arr.optJSONObject(i)?.optString("name").orEmpty().ifBlank { arr.optJSONObject(i)?.optString("contact").orEmpty() } }
                        } ?: emptyList()
                        Label("出席".tr, 16f, Paper.navy, 900, 22f)
                        Label("參加（{0}）：{1}".trf(names("going").size, names("going").joinToString("、")), 14f, Paper.navy, 600, 21f, literal = true)
                        Label("請假（{0}）：{1}".trf(names("declined").size, names("declined").joinToString("、")), 14f, Paper.muted, 500, 21f, literal = true)
                        val nr = names("not_replied")
                        Label(if (nr.isNotEmpty()) "未回（{0}）：{1}".trf(nr.size, nr.joinToString("、")) else "未回：{0} 人".trf(ev.optInt("not_replied")), 14f, Paper.muted, 500, 21f, literal = true)
                        Note("大D 只私下提醒未回的人。".tr)
                    }
                }
                1 -> Act("💬 " + "進入對話".tr, true) { open("accgroupchat/" + gid) }
                2 -> { Panel { Note("佈告欄：照片與文字只給這個團的成員看。".tr) }; Act("看佈告欄".tr, true) { open("board") } }
                3 -> Panel {
                    Label("成員".tr, 16f, Paper.navy, 900, 22f)
                    g.members.forEach { m -> Label(m.name.ifBlank { m.id } + (if (m.id == g.owner) " · 主辦人".tr else if (m.id == account) " · 我".tr else ""), 15f, Paper.navy, 700, 22f, literal = true) }
                    if (g.invited.isNotEmpty()) Note("邀請中：{0}".trf(g.invited.joinToString("、") { it.name.ifBlank { it.id } }))
                    Note("活動團不是好友群：團員只看這一團，不會自動變成你的好友。".tr)
                }
                4 -> Panel {
                    Label("📍 " + "集合點".tr, 16f, Paper.navy, 900, 22f)
                    val pl = ev.optJSONObject("place")
                    if (pl != null && pl.optString("name").isNotBlank()) {
                        Label(pl.optString("name") + (ev.optLong("meeting_at").takeIf { it > 0 }?.let { " · " + fmtAt(it) } ?: ""), 14.5f, Paper.navy, 600, 21f, literal = true)
                        val lat = pl.optDouble("lat", 0.0); val lon = pl.optDouble("lon", 0.0)
                        if (lat != 0.0 || lon != 0.0) Act("🧭 " + "導航到集合點".tr) { openMap(context, lat, lon) }
                    } else Note("尚未設定集合點。".tr)
                }
                5 -> Panel {
                    Label("🎒 " + "攜帶清單".tr, 16f, Paper.navy, 900, 22f)
                    val arr = ev.optJSONArray("packing")
                    if (arr == null || arr.length() == 0) Note("沒有攜帶清單。".tr)
                    else (0 until arr.length()).forEach { i -> Label("・" + ev.optJSONArray("packing")!!.optString(i), 14.5f, Paper.navy, 500, 21f, literal = true) }
                }
                else -> Panel {
                    Label("💰 " + "費用".tr, 16f, Paper.navy, 900, 22f)
                    if (!ev.has("fee") || ev.isNull("fee")) Note("尚未設定費用。".tr)
                    else Label("每人 {0} · 已繳 {1}".trf(ev.opt("fee").toString(), ev.optInt("fee_paid")), 14.5f, Paper.navy, 600, 21f, literal = true)
                }
            }
            // A22（S1 2026-12-19）：整團封存後唯讀；「再發起一次」＝新活動團（duplicate {new_team:true}），原團保持封存。
            fun startNewTeam() {
                scope.launch {
                    runCatching {
                        val sec = AccountStore.deviceSecret(context) ?: error("no secret")
                        val r = withContext(Dispatchers.IO) { AccountClient.duplicateNewTeam(sec, gid, eid) }
                        val ng = r.optJSONObject("group")
                        AccountGroupsStore.refresh(context)
                        ng?.optString("id")?.takeIf { it.isNotBlank() }?.let { open("accteam/" + it) }
                    }
                    tick++
                }
            }
            fun archiveTeam() {
                scope.launch {
                    runCatching {
                        val sec = AccountStore.deviceSecret(context) ?: error("no secret")
                        withContext(Dispatchers.IO) { AccountClient.archiveTalkGroup(sec, gid) }
                        AccountGroupsStore.refresh(context)
                    }
                    tick++
                }
            }
            val teamArchived = g.archived || status == "archived" || status == "done" || status == "cancelled"
            if (teamArchived) {
                // A22：只有原團 owner／主辦人可以再發起（S1 duplicate {new_team:true} 會檢查）；其他成員唯讀看紀錄。
                if (manager) Act("🔁 " + "再發起一次".tr, true) { startNewTeam() }
                Note(if (manager) "辦完整團封存進記錄；想再辦按「再發起一次」，會開一個新的活動團，原團紀錄保留。".tr
                    else "這個活動團已封存；出席、費用、照片紀錄都保留，主辦人可按「再發起一次」開新團。".tr)
            } else if (manager) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperPill("🔁 " + "再發起一次".tr, small = true) { startNewTeam() }
                    PaperPill("封存".tr, small = true) { archiveTeam() }
                }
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
