package com.example.wristai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.AccountServiceError
import com.example.voiceai.talkcore.TalkGroup
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 畫面 12「解除好友・退群刪群」（預覽 data-screen="manage"）的動作。 */
internal enum class MgAct { UNFRIEND, BLOCK, UNBLOCK, LEAVE_GROUP, LEAVE_TEAM, TRANSFER_GROUP, TRANSFER_TEAM, DISSOLVE_GROUP, DISSOLVE_TEAM }

internal data class MgPending(val act: MgAct, val id: String, val name: String, val note: String = "")

private fun mgDanger(a: MgAct) = a == MgAct.UNFRIEND || a == MgAct.BLOCK || a == MgAct.LEAVE_GROUP || a == MgAct.LEAVE_TEAM || a == MgAct.DISSOLVE_GROUP || a == MgAct.DISSOLVE_TEAM
private fun mgIsGroup(a: MgAct) = a != MgAct.UNFRIEND && a != MgAct.BLOCK && a != MgAct.UNBLOCK && a != MgAct.TRANSFER_GROUP && a != MgAct.TRANSFER_TEAM

/**
 * 解除好友・封鎖・退群刪群（delta「解除好友・退群刪群」2026-12-19 下午）。
 * 入口：好友頁各區「管理」、好友群／活動團首頁「群組管理」、聊天室 ⋮、「我的」。
 * 每個動作先跳確認卡（通知誰、紀錄留不留、能不能復原）；危險動作用淡紅色，不用深紅大按鈕。
 * 真實權限交給 S1（A31：/v1/accounts/friends/remove、/v1/accounts/blocks、/v1/talk/groups/<gid>/leave|transfer|dissolve）；
 * S1 尚未上線時誠實顯示「後端還沒開放」，不假裝成功。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LiveManage(open: (String) -> Unit, initialTab: Int = 0) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val account = AccountStore.contact(context).orEmpty()
    var tab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    var friends by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var blocks by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var blocksUnsupported by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf<MgPending?>(null) }
    var reason by remember { mutableStateOf("") }
    var heir by remember { mutableStateOf("") }
    var deleteHistory by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var doneMsg by remember { mutableStateOf<String?>(null) }
    var aaUnpaid by remember { mutableStateOf<Double?>(null) }
    var aaPayer by remember { mutableStateOf("") }

    LaunchedEffect(tick) {
        runCatching { AccountGroupsStore.refresh(context) }
        withContext(Dispatchers.IO) {
            runCatching {
                val sec = AccountStore.deviceSecret(context) ?: error("no secret")
                val list = AccountClient.friends(sec)
                friends = list.friends.map { c -> c to (list.profiles[c]?.name?.takeIf { it.isNotBlank() } ?: c) }
            }
            runCatching {
                val sec = AccountStore.deviceSecret(context) ?: error("no secret")
                val arr = AccountClient.blocks(sec)
                blocks = (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val c = o.optString("contact"); if (c.isBlank()) null else c to (o.optString("name").takeIf { it.isNotBlank() }?.let { it } ?: c)
                }
                blocksUnsupported = false
            }.onFailure { e -> if (e is AccountServiceError && (e.code == 404 || e.code == 405)) blocksUnsupported = true }
        }
        loaded = true
    }

    val activeGroups = AccountGroupsStore.active(account)
    val friendGroups = activeGroups.filter { it.kind != "activity" }
    val teams = activeGroups.filter { it.kind == "activity" }

    fun isOwner(g: TalkGroup) = g.owner == account || (g.owner.isBlank() && g.members.firstOrNull()?.id == account)
    fun ownerName(g: TalkGroup): String = g.members.firstOrNull { it.id == g.owner }?.name?.takeIf { it.isNotBlank() } ?: "群主".tr
    fun sharedWith(c: String): String {
        val shared = activeGroups.filter { g -> g.members.any { it.id == c } }.map { it.name.ifBlank { "群組".tr } }
        return if (shared.isEmpty()) "可邀請進好友群／活動團".tr else "共同群組".tr + " · " + shared.take(2).joinToString("、")
    }

    fun openConfirm(p: MgPending) {
        pending = p; reason = ""; heir = ""; deleteHistory = false; error = null; aaUnpaid = null; aaPayer = ""
        if (p.act == MgAct.DISSOLVE_GROUP || p.act == MgAct.DISSOLVE_TEAM) {
            // 解散前先查未結清 AA（聚餐深度頁的分帳：total − 已付）——只當警告，不擋解散
            val gid = p.id
            scope.launch {
                val r = withContext(Dispatchers.IO) {
                    runCatching {
                        val sec = AccountStore.deviceSecret(context) ?: error("no secret")
                        val arr = fetchEvents(context, gid)
                        var unpaid = 0.0; var payer = ""
                        (0 until arr.length()).forEach { i ->
                            val e = arr.optJSONObject(i) ?: return@forEach
                            if (e.optString("sample") != "dinner") return@forEach
                            val eid = e.optString("id")
                            val dm = AccountClient.groupEventDeep(sec, gid, eid).optJSONObject("deep")?.optJSONObject("dinner") ?: return@forEach
                            val bill = dm.optJSONObject("bill") ?: return@forEach
                            val total = bill.optDouble("total", 0.0)
                            val payers = bill.optJSONArray("payers") ?: return@forEach
                            val paid = (0 until payers.length()).sumOf { payers.optJSONObject(it)?.optDouble("amount", 0.0) ?: 0.0 }
                            if (total - paid > 0.5) { unpaid += total - paid }
                            if (payer.isBlank()) payer = (0 until payers.length()).mapNotNull { payers.optJSONObject(it)?.optString("by") }?.firstOrNull { it.isNotBlank() }.orEmpty()
                        }
                        unpaid to payer
                    }.getOrNull()
                }
                if (r != null && pending?.id == gid && r.first > 0.5) { aaUnpaid = r.first; aaPayer = r.second }
            }
        }
    }

    fun runAction() {
        val p = pending ?: return
        if (busy) return
        busy = true; error = null
        scope.launch {
            try {
                val sec = AccountStore.deviceSecret(context) ?: error("no secret")
                withContext(Dispatchers.IO) {
                    when (p.act) {
                        MgAct.UNFRIEND -> AccountClient.removeFriend(sec, p.id, deleteHistory)
                        MgAct.BLOCK -> AccountClient.blockUser(sec, p.id)
                        MgAct.UNBLOCK -> AccountClient.unblockUser(sec, p.id)
                        MgAct.LEAVE_GROUP, MgAct.LEAVE_TEAM -> AccountClient.leaveGroup(sec, p.id, reason, deleteHistory)
                        MgAct.TRANSFER_GROUP, MgAct.TRANSFER_TEAM -> AccountClient.transferGroup(sec, p.id, heir)
                        MgAct.DISSOLVE_GROUP, MgAct.DISSOLVE_TEAM -> AccountClient.dissolveGroup(sec, p.id, reason, deleteHistory)
                    }
                }
                doneMsg = when (p.act) {
                    MgAct.UNFRIEND -> "✓ 已解除與「{0}」的好友關係，對方不會收到通知。共同群組照常，歷史對話留在你的記錄。".trf(p.name)
                    MgAct.BLOCK -> "✓ 已封鎖「{0}」，對方聯絡不到你、也不會知道。封鎖名單在下方，隨時可解除。".trf(p.name)
                    MgAct.UNBLOCK -> "✓ 已解除封鎖「{0}」。對方還不會自動變回好友，要重新加好友、等對方接受。".trf(p.name)
                    MgAct.LEAVE_GROUP, MgAct.LEAVE_TEAM -> "✓ 已退出「{0}」。新佈告與活動不再出現，想回來要再受邀。".trf(p.name)
                    MgAct.TRANSFER_GROUP, MgAct.TRANSFER_TEAM -> "✓ 「{0}」已轉讓給{1}，你現在是一般成員，可以退出了。".trf(p.name, heir.ifBlank { "新接手的人".tr })
                    MgAct.DISSOLVE_GROUP, MgAct.DISSOLVE_TEAM -> "✓ 已解散「{0}」，全員已收到通知，歷史封存進記錄。未結清的 AA 帳目還在收錢紀錄裡，不會消失。".trf(p.name)
                }
                pending = null
                runCatching { AccountGroupsStore.refresh(context) }
                tick++
            } catch (e: Exception) {
                error = if (e is AccountServiceError && (e.code == 404 || e.code == 405)) "S1 後端還沒開放這個動作（已列在 A31 後端需求）；小福上線後就能用，這次沒有變更任何資料。".tr
                        else "操作失敗：".tr + (e.message ?: "請稍後再試".tr)
            } finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize().testTag("liveManage").verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PaperPill("‹ " + "好友".tr, small = true) { open("friends") }
            Spacer(Modifier.width(8.dp))
            Head("解除好友・退群刪群".tr)
            Spacer(Modifier.weight(1f))
            Box(Modifier.background(Paper.gold.copy(alpha = .14f), CircleShape).border(1.dp, Paper.goldFrame, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Label("先確認再動手".tr, 12.5f, Paper.gold, 900, 18f)
            }
        }
        Label("四種不一樣：解除好友是互刪、對方不會收到通知；封鎖是對方再也聯絡不到你；退群是你自己離開；解散是群主把全群刪掉。選好對象按下去，會先跳確認卡講清後果。".tr,
            13.6f, Paper.muted, 500, 21f)
        Choices(listOf("好友".tr, "好友群".tr, "活動團".tr), tab) { tab = it; error = null }

        doneMsg?.let { m ->
            Column(Modifier.fillMaxWidth().clip(Paper.round(14.dp)).background(Paper.green.copy(alpha = .12f), Paper.round(14.dp))
                .border(1.dp, Paper.greenFrame, Paper.round(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
                Label(m, 13.8f, Paper.navy, 800, 21f)
            }
        }

        when (tab) {
            0 -> {
                if (!loaded) Note("讀取中…".tr)
                friends.forEach { (c, nm) ->
                    MgRow(nm, sharedWith(c)) {
                        MgButton("解除好友".tr, danger = true) { openConfirm(MgPending(MgAct.UNFRIEND, c, nm)) }
                        Spacer(Modifier.width(6.dp))
                        MgButton("封鎖".tr, danger = true) { openConfirm(MgPending(MgAct.BLOCK, c, nm)) }
                    }
                }
                Panel {
                    Label("🚫 " + "封鎖名單".tr, 16f, Paper.navy, 900, 22f)
                    if (blocksUnsupported) Note("S1 後端還沒開放封鎖名單（A31 後端需求）；小福上線後這裡會列出被封鎖的人。".tr)
                    else if (blocks.isEmpty()) Note("目前沒有封鎖任何人。封鎖後對方傳訊、通話、好友邀請都進不來，也搜不到你；對方不會知道被封鎖，隨時可解除封鎖。".tr)
                    else blocks.forEach { (c, nm) ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Label(nm, 15f, Paper.navy, 800, 22f, Modifier.weight(1f))
                            MgButton("解除封鎖".tr, danger = false) { openConfirm(MgPending(MgAct.UNBLOCK, c, nm)) }
                        }
                    }
                }
            }
            1 -> {
                if (friendGroups.isEmpty()) Note("目前沒有加入好友群。".tr)
                friendGroups.forEach { g -> MgGroupRow(g, isOwner(g), ownerName(g), team = false, account = account) { openConfirm(it) } }
                Panel {
                    Label("群主不能直接退，要先交棒".tr, 16f, Paper.navy, 900, 22f)
                    Note("你是群主時沒有「退出」按鈕：先轉讓群主給一位成員、你變一般成員就能退；或解散全群。成員退群不用群主同意，群裡會顯示「{0} 已退出」，想回來要再受邀。".trf(if (account == "") "你" else "我"))
                }
            }
            else -> {
                if (teams.isEmpty()) Note("目前沒有加入活動團。".tr)
                teams.forEach { g -> MgGroupRow(g, isOwner(g), ownerName(g), team = true, account = account) { openConfirm(it) } }
                Panel {
                    Label("活動團退了就封存，不占版面".tr, 16f, Paper.navy, 900, 22f)
                    Note("退出活動團，你的出席自動取消、主辦人會收到通知；團員不會因為同團就變好友，退團也不影響你的好友名單。主辦人解散全團時，照片、出席與費用紀錄封存進「記錄」唯讀保留。".tr)
                }
            }
        }

        // 誰能做什麼，一次看清
        Panel {
            Label("誰能做什麼，一次看清".tr, 16f, Paper.navy, 900, 22f)
            listOf(
                "解除好友".tr to "任一方可做 · 對方不通知 · 共同群組不受影響".tr,
                "封鎖".tr to "你自己決定 · 對方不知道 · 可解除封鎖".tr,
                "退出群組".tr to "成員自己退 · 不用同意 · 群裡顯示已退出".tr,
                "解散群組".tr to "只有群主／主辦人 · 全員通知 · 不能復原".tr,
                "歷史紀錄".tr to "預設留在你的「記錄」唯讀 · 可選同時刪除".tr,
                "想回來".tr to "重新加好友要對方接受 · 回群要再受邀".tr,
            ).forEach { (k, v) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Label(k, 13.8f, Paper.navy, 900, 21f, Modifier.width(78.dp))
                    Label(v, 13.4f, Paper.muted, 500, 21f, Modifier.weight(1f))
                }
            }
            Note("你的飲食、健康、記錄不會因為解除、封鎖、退群被對方看到，也不會被刪掉；未結清的 AA 費用不會跟著群組消失，解散前確認卡會先提醒結清。".tr)
        }
        error?.takeIf { pending == null }?.let { Note(it) }
        Spacer(Modifier.heightIn(min = 8.dp))
    }

    // ---------------- 確認卡 ----------------
    val p = pending
    if (p != null) {
        val danger = mgDanger(p.act)
        val bullets = mgBullets(p, aaUnpaid, aaPayer)
        val reasons = mgReasons(p.act)
        val heirs = mgHeirsFor(p.act, activeGroups, account, p.id)
        Dialog(onDismissRequest = { if (!busy) pending = null }) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Paper.card).border(1.dp, if (danger) Paper.redFrame else Paper.line, RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Label(mgTitle(p), 17f, Paper.navy, 900, 24f)
                bullets.forEach { b ->
                    val warn = b.startsWith("⚠")
                    Row(Modifier.fillMaxWidth().then(if (warn) Modifier.clip(Paper.round(10.dp)).background(Paper.red.copy(alpha = .10f), Paper.round(10.dp)).padding(8.dp) else Modifier),
                        verticalAlignment = Alignment.Top) {
                        Label("・", 13.8f, if (warn) Paper.red else Paper.muted, 900, 22f)
                        Label(b, 14f, if (warn) Paper.red else Paper.navy, if (warn) 800 else 500, 22f, Modifier.weight(1f))
                    }
                }
                if ((p.act == MgAct.DISSOLVE_GROUP || p.act == MgAct.DISSOLVE_TEAM) && aaUnpaid != null) {
                    MgButton("🧾 " + "先去 AA 收錢紀錄結清 ›".tr, danger = false, full = true) { pending = null; open("split") }
                }
                if (heirs.isNotEmpty()) {
                    Label("交給誰接手".tr, 14f, Paper.navy, 900, 21f)
                    Label("選一位成員，全群會收到轉讓通知".tr, 12.5f, Paper.muted, 500, 18f)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        heirs.forEach { (cid, nm) ->
                            val on = heir == cid
                            Box(Modifier.heightIn(min = 40.dp).background(if (on) Paper.inset else Paper.card, CircleShape)
                                .border(if (on) 2.dp else 1.dp, if (on) Paper.navy else Paper.darkLine, CircleShape)
                                .touch("mgHeir:" + cid) { heir = cid }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                Label((if (on) "✓ " else "") + nm, 14f, Paper.navy, if (on) 900 else 600, 20f, literal = true)
                            }
                        }
                    }
                }
                if (reasons.isNotEmpty()) {
                    Label("原因（可不選）".tr, 14f, Paper.navy, 900, 21f)
                    Label(mgReasonSub(p.act).tr, 12.5f, Paper.muted, 500, 18f)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        reasons.forEach { r ->
                            val on = reason == r
                            Box(Modifier.heightIn(min = 40.dp).background(if (on) Paper.inset else Paper.card, CircleShape)
                                .border(if (on) 2.dp else 1.dp, if (on) Paper.navy else Paper.darkLine, CircleShape)
                                .touch("mgReason:$r") { reason = if (on) "" else r }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                Label(r, 14f, Paper.navy, if (on) 900 else 600, 20f)
                            }
                        }
                    }
                }
                if (mgIsGroup(p.act)) {
                    Toggle("同時刪除我這邊的紀錄".tr, deleteHistory) { deleteHistory = !deleteHistory }
                    Label("對話與佈告從我的手機刪掉；不開的話，歷史留在「記錄」唯讀查得到".tr, 12.5f, Paper.muted, 500, 18f)
                }
                error?.let { Label(it, 13.5f, Paper.red, 800, 20f) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { MgButton("先不要".tr, danger = false, full = true) { if (!busy) pending = null } }
                    Box(Modifier.weight(1f)) { MgButton(if (busy) "處理中…".tr else mgGo(p), danger = danger, full = true) { runAction() } }
                }
            }
        }
    }
}

@Composable private fun MgRow(name: String, sub: String, actions: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(Paper.round(16.dp)).background(Paper.card, Paper.round(16.dp))
        .border(1.dp, Paper.line, Paper.round(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(Paper.inset, CircleShape).border(1.dp, Paper.line, CircleShape), contentAlignment = Alignment.Center) {
                Label(name.trim().take(1).ifBlank { "友" }, 16f, Paper.navy, 900, literal = true)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Label(name, 15.5f, Paper.navy, 900, 22f, literal = true, maxLines = 1)
                if (sub.isNotBlank()) Label(sub, 12.5f, Paper.muted, 500, 18f, maxLines = 1)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) { actions() }
    }
}

@Composable private fun MgGroupRow(g: TalkGroup, owner: Boolean, ownerNm: String, team: Boolean, account: String, ask: (MgPending) -> Unit) {
    val kindName = if (team) "活動團".tr else (if (g.kind == "family") "家人".tr else "好友群".tr)
    val n = g.members.size + g.invited.size
    val role = if (owner) (if (team) "你是主辦人".tr else "你是群主".tr) else "你是成員（{0} 是{1}）".trf(ownerNm, if (team) "主辦人".tr else "群主".tr)
    MgRow(g.name.ifBlank { kindName }, "{0} · {1} 人 · {2}".trf(kindName, n, role)) {
        if (owner) {
            MgButton(if (team) "轉讓主辦人".tr else "轉讓群主".tr, danger = false) {
                ask(MgPending(if (team) MgAct.TRANSFER_TEAM else MgAct.TRANSFER_GROUP, g.id, g.name.ifBlank { kindName }, note = g.kind))
            }
            Spacer(Modifier.width(6.dp))
            MgButton(if (team) "解散活動團".tr else "解散好友群".tr, danger = true) {
                ask(MgPending(if (team) MgAct.DISSOLVE_TEAM else MgAct.DISSOLVE_GROUP, g.id, g.name.ifBlank { kindName }, note = g.kind))
            }
        } else {
            MgButton(if (team) "退出活動團".tr else "退出好友群".tr, danger = true) {
                ask(MgPending(if (team) MgAct.LEAVE_TEAM else MgAct.LEAVE_GROUP, g.id, g.name.ifBlank { kindName }, note = g.kind))
            }
        }
    }
}

/** 按鈕：danger＝淡紅色（淡紅底＋紅框／紅字，不用深紅大按鈕，低反差規則）；一般＝紙卡底＋框。 */
@Composable private fun MgButton(label: String, danger: Boolean, full: Boolean = false, click: () -> Unit) {
    val shape = CircleShape
    Box(Modifier.then(if (full) Modifier.fillMaxWidth() else Modifier).heightIn(min = 44.dp).testTag("mgBtn:" + label)
        .clip(shape).background(if (danger) Paper.red.copy(alpha = .10f) else Paper.card, shape)
        .border(1.dp, if (danger) Paper.redFrame else Paper.darkLine, shape)
        .touch("mgBtn:" + label) { click() }.padding(horizontal = 14.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Label(label, 13.8f, if (danger) Paper.red else Paper.navy, 900, 20f, align = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

private fun mgTitle(p: MgPending): String = when (p.act) {
    MgAct.UNFRIEND -> "解除與「{0}」的好友關係？".trf(p.name)
    MgAct.BLOCK -> "封鎖「{0}」？".trf(p.name)
    MgAct.UNBLOCK -> "解除封鎖「{0}」？".trf(p.name)
    MgAct.LEAVE_GROUP -> "退出好友群「{0}」？".trf(p.name)
    MgAct.LEAVE_TEAM -> "退出活動團「{0}」？".trf(p.name)
    MgAct.TRANSFER_GROUP -> "轉讓「{0}」的群主？".trf(p.name)
    MgAct.TRANSFER_TEAM -> "轉讓「{0}」的主辦人？".trf(p.name)
    MgAct.DISSOLVE_GROUP -> "解散好友群「{0}」？".trf(p.name)
    MgAct.DISSOLVE_TEAM -> "解散活動團「{0}」？".trf(p.name)
}

private fun mgGo(p: MgPending): String = when (p.act) {
    MgAct.UNFRIEND -> "確定解除好友".tr
    MgAct.BLOCK -> "確定封鎖".tr
    MgAct.UNBLOCK -> "確定解除封鎖".tr
    MgAct.LEAVE_GROUP, MgAct.LEAVE_TEAM -> "確定退出".tr
    MgAct.TRANSFER_GROUP, MgAct.TRANSFER_TEAM -> "確定轉讓".tr
    MgAct.DISSOLVE_GROUP -> "確定解散全群".tr
    MgAct.DISSOLVE_TEAM -> "確定解散全團".tr
}

private fun mgBullets(p: MgPending, aaUnpaid: Double?, aaPayer: String): List<String> {
    val n = p.name
    return when (p.act) {
        MgAct.UNFRIEND -> listOf(
            "{0}不會收到通知，你們互相從好友名單消失".trf(n),
            "不能再一對一傳訊、通話；共同的好友群／活動團不受影響，在群裡還是看得到彼此".tr,
            "你們的對話紀錄留在你的「記錄」，不會被刪".tr,
            "想恢復要重新加好友、等對方接受".tr,
        )
        MgAct.BLOCK -> listOf(
            "{0}的訊息、通話、好友邀請都進不來，也搜不到你、掃不到你的 QR".trf(n),
            "對方不會知道被封鎖，只會覺得聯絡不上".tr,
            "共同群組裡還是看得到彼此的發言；要完全避開，可再退出共同群組".tr,
            "隨時可在下方封鎖名單解除封鎖，解除後不會自動變回好友".tr,
        )
        MgAct.UNBLOCK -> listOf(
            "{0}可以再傳訊息與撥電話給你".trf(n),
            "解除封鎖不會自動加回好友；要對方接受重新加好友".tr,
        )
        MgAct.LEAVE_GROUP -> {
            val b = mutableListOf(
                "退出後看不到這個群的新佈告、活動與投票，群裡會顯示「{0} 已退出」".trf("你".tr),
                "不用群主同意；想回來要再受邀加入".tr,
            )
            if (p.note == "family") b.add(1, "這是家人群：退出後平安回報與飲食週報不再同步給家人，{0}那邊會看到你已退出".trf("家人".tr))
            b
        }
        MgAct.LEAVE_TEAM -> listOf(
            "你的出席自動取消，主辦人會收到通知，不用在團裡解釋".tr,
            "團員不會因為同團變好友，你的好友名單不受影響".tr,
            "想再加入要主辦人重新邀請".tr,
        )
        MgAct.TRANSFER_GROUP, MgAct.TRANSFER_TEAM -> listOf(
            if (p.act == MgAct.TRANSFER_GROUP) "接手的人變群主（能解散全群、核准發起活動），你變一般成員".tr
            else "接手的人變主辦人（改集合、解散全團都歸他），你變一般成員".tr,
            "轉讓後你就能自己退出這個群，不用解散全群".tr,
            "全群會收到「{0}已轉讓」的通知".trf(if (p.act == MgAct.TRANSFER_GROUP) "群主".tr else "主辦人".tr),
        )
        MgAct.DISSOLVE_GROUP, MgAct.DISSOLVE_TEAM -> {
            val b = mutableListOf<String>()
            if (aaUnpaid != null && aaUnpaid > 0.5)
                b.add("⚠ 這個群還有 AA 未結清 {0}（收錢者{1}）：帳不會跟著群消失，建議先結清再解散".trf("NT$" + fmtMoney(aaUnpaid), aaPayer.ifBlank { "主辦人".tr }))
            if (p.act == MgAct.DISSOLVE_GROUP) {
                b.add("全員收到解散通知，這個群從大家的好友頁消失".tr)
                b.add("佈告、活動、投票封存進各自的「記錄」唯讀保留，不能再發新內容".tr)
                b.add("解散不能復原；想再聚要重新建群、重新邀請".tr)
            } else {
                b.add("全員收到解散通知，這個團從大家的好友頁消失".tr)
                b.add("照片、出席與費用紀錄封存進各自的「記錄」唯讀保留".tr)
                b.add("解散不能復原；想再辦按「再發起一次」複製設定開新團".tr)
            }
            b
        }
    }
}

private fun mgReasons(a: MgAct): List<String> = when (a) {
    MgAct.LEAVE_GROUP -> listOf("太忙了".tr, "訊息太多".tr, "用不到了".tr, "其他".tr)
    MgAct.LEAVE_TEAM -> listOf("時間配合不上".tr, "太忙了".tr, "活動取消了".tr, "其他".tr)
    MgAct.DISSOLVE_GROUP -> listOf("活動結束了".tr, "重複的群組".tr, "大家改用別的群".tr, "其他".tr)
    MgAct.DISSOLVE_TEAM -> listOf("活動取消了".tr, "人數不足".tr, "改期重開一團".tr, "其他".tr)
    else -> emptyList()
}

private fun mgReasonSub(a: MgAct): String = when (a) {
    MgAct.LEAVE_GROUP -> "只給大D 參考，不會公開給群裡的人".tr
    MgAct.LEAVE_TEAM -> "只給大D 參考，主辦人只會看到你退出".tr
    MgAct.DISSOLVE_GROUP, MgAct.DISSOLVE_TEAM -> "原因會跟解散通知一起送給全員".tr
    else -> ""
}

private fun mgHeirsFor(a: MgAct, groups: List<TalkGroup>, me: String, gid: String): List<Pair<String, String>> {
    if (a != MgAct.TRANSFER_GROUP && a != MgAct.TRANSFER_TEAM) return emptyList()
    val g = groups.firstOrNull { it.id == gid } ?: return emptyList()
    return g.members.filter { it.id != me }.map { it.id to it.name.ifBlank { "成員".tr } }
}

private fun fmtMoney(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else "%.1f".format(v)
