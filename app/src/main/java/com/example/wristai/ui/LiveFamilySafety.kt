package com.example.wristai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.AccountClient
import com.example.wristai.AccountCall
import com.example.wristai.AccountStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 畫面「家庭平安頁」（預覽 data-screen="family"）真資料版（S1 群組層 deep/safety）：
 * GET  /v1/talk/groups/<gid>/deep/safety → {safety:{statuses:[{contact,name,state:"ok"|"help"|"unknown",at}], week:["YYYY-MM-DD N 次"], next_appointments:[…]}}
 * POST /v1/talk/groups/<gid>/deep/safety/report {state:"ok"|"help"}
 * S1 目前沒有：手錶電量、飲食週報、家人自訂回診（next_appointments 現為空）→ 標示「還沒有資料」不造假。
 * 家人列可點選看那位家人的平安／本週 dots；通話鈕走 AccountCall（S1 A26 帳號通話）。
 */
@Composable internal fun LiveFamilySafety(gidIn: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val account = AccountStore.contact(context).orEmpty()
    val groups = AccountGroupsStore.active(account)
    // 沒帶 gid：先挑家人群（kind=family，S1 舊資料）→ 沒有就第一個非 DM 群組；上方可再切換要看哪個群的平安
    var pickGid by remember { mutableStateOf<String?>(null) }
    val gid = gidIn?.takeIf { it.isNotBlank() } ?: pickGid
        ?: groups.firstOrNull { it.kind == "family" }?.id
        ?: groups.firstOrNull()?.id
    var tick by remember { mutableIntStateOf(0) }
    var safety by remember { mutableStateOf<JSONObject?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var sel by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(gid, tick) {
        runCatching { AccountGroupsStore.refresh(context) }
        if (gid == null) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                safety = AccountClient.groupSafety(secret, gid)
            }.onFailure { err = "讀不到平安資料，請稍後再試。".tr }
        }
    }
    LaunchedEffect(gid) { while (gid != null) { delay(8_000); tick++ } }

    fun report(state: String) {
        if (busy || gid == null) return
        busy = true; err = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                    val r = AccountClient.groupSafetyReport(secret, gid, state)
                    if (r.length() > 0) safety = r
                }
                note = if (state == "ok") "✓ 已回報平安，家人這邊會看到。".tr else "✓ 已送出需要幫忙，家人會看到。".tr
                tick++
            } catch (e: Exception) { err = "回報失敗，請稍後再試。".tr } finally { busy = false }
        }
    }

    val gname = groups.firstOrNull { it.id == gid }?.name ?: ""
    val statuses = safety?.optJSONArray("statuses") ?: JSONArray()
    val members = (0 until statuses.length()).mapNotNull { statuses.optJSONObject(it) }
    val weekArr = safety?.optJSONArray("week") ?: JSONArray()
    val appts = safety?.optJSONArray("next_appointments") ?: JSONArray()
    val nOk = members.count { it.optString("state") == "ok" }
    val myState = members.firstOrNull { it.optString("contact") == account }?.optString("state") ?: "unknown"
    val cur = members.firstOrNull { it.optString("contact") == sel } ?: members.firstOrNull { it.optString("contact") == account } ?: members.firstOrNull()
    val isMe = cur?.optString("contact") == account
    val today = LocalDate.now()

    Column(Modifier.fillMaxSize().testTag("familySafety").verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PaperPill("‹ " + "返回".tr, small = true) { onBack() }
            Spacer(Modifier.width(8.dp))
            Head("🏠 " + "家庭平安頁".tr)
            Spacer(Modifier.weight(1f))
            Box(Modifier.background(if (myState == "ok") Paper.green.copy(alpha = .14f) else Paper.gold.copy(alpha = .16f), CircleShape)
                .border(1.dp, if (myState == "ok") Paper.greenFrame else Paper.goldFrame, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Label(if (members.isEmpty()) "平安 --".tr else "平安 {0}/{1}".trf(nOk, members.size) + (if (myState == "ok") " · " + "都平安".tr else " · " + "差你".tr),
                    12.5f, if (myState == "ok") Paper.green else Paper.gold, 900, 18f)
            }
        }
        if (gname.isNotBlank()) Label("{0} · {1}".trf(gname, "家庭平安".tr), 13f, Paper.muted, 600, 19f)
        if (gidIn.isNullOrBlank() && groups.size > 1) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Label("看哪個群的平安".tr, 12.5f, Paper.muted, 700, 20f, Modifier.padding(top = 6.dp, end = 2.dp))
                groups.forEach { g -> PaperPill(g.name.ifBlank { "群組".tr }, on = g.id == gid, small = true) { pickGid = g.id } }
            }
        }

        if (gid == null) {
            Note("還沒有群組可以放平安回報；先建立或加入一個好友群（家人群）。".tr)
            return@Column
        }

        // 🕊 家人平安狀態（點家人看詳情）
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("🕊 " + "家人平安狀態".tr, 16f, Paper.navy, 900, 22f)
                Spacer(Modifier.weight(1f))
                Label("點家人看詳情".tr, 12.5f, Paper.muted, 600, 18f)
            }
            if (members.isEmpty()) { Note(if (safety == null) "讀取中…".tr else "S1 還沒有平安狀態。".tr) }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                members.forEach { m ->
                    val cid = m.optString("contact")
                    val st = m.optString("state").ifBlank { "unknown" }
                    val on = cur?.optString("contact") == cid
                    val shape = Paper.round(14.dp)
                    Column(Modifier.width(84.dp).then(if (on) Modifier.background(Paper.sel.copy(alpha = .18f), shape).border(2.dp, Paper.sel, shape)
                        else Modifier.background(Paper.card, shape).border(1.dp, Paper.line, shape)).touch("fmMember:" + cid) { sel = cid }
                        .padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(40.dp).background(memberTint(cid), CircleShape), contentAlignment = Alignment.Center) {
                            Label((if (cid == account) "你".tr else m.optString("name").ifBlank { cid }).take(1), 16f, Paper.card, 900, literal = true)
                        }
                        Spacer(Modifier.height(4.dp))
                        Label(if (cid == account) "你".tr else m.optString("name").ifBlank { cid }, 13.5f, Paper.navy, 900, 19f, maxLines = 1)
                        Label(stateShort(st), 11.8f, stateColor(st), 800, 17f, maxLines = 1)
                    }
                }
            }
            // 選中家人的平安卡
            cur?.let { m ->
                val st = m.optString("state").ifBlank { "unknown" }
                val at = m.optLong("at", 0L)
                Box(Modifier.fillMaxWidth().clip(Paper.round(14.dp)).background(Paper.inset, Paper.round(14.dp)).padding(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(38.dp).background(memberTint(m.optString("contact")), CircleShape), contentAlignment = Alignment.Center) {
                                Label((if (isMe) "你".tr else m.optString("name").ifBlank { "?" }).take(1), 15f, Paper.card, 900, literal = true)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Label(if (isMe) "你".tr else m.optString("name").ifBlank { m.optString("contact") }, 15.5f, Paper.navy, 900, 22f)
                                Label(stateLong(st, at, today), 13.2f, stateColor(st), 800, 20f)
                            }
                        }
                        // 本週平安 dots（S1 week：每天次數）
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Label("本週平安".tr, 12f, Paper.muted, 700, 18f)
                            val wk = parseWeek(weekArr)
                            val labels = listOf("一".tr, "二".tr, "三".tr, "四".tr, "五".tr, "六".tr, "日".tr)
                            wk.forEach { (d, n) ->
                                val isToday = d == today
                                Box(Modifier.size(24.dp).background(if (n > 0) Paper.green.copy(alpha = .85f) else Paper.card, CircleShape)
                                    .border(if (isToday) 2.dp else 1.dp, if (isToday) Paper.navy else Paper.line, CircleShape), contentAlignment = Alignment.Center) {
                                    Label(labels[d.dayOfWeek.value - 1], 11f, if (n > 0) Paper.card else Paper.muted, 800, 14f)
                                }
                            }
                            Label("{0}/7 天".trf(wk.count { it.second > 0 }), 12f, Paper.muted, 700, 18f)
                        }
                        Label("⌚ " + "手錶電量".tr + "：" + "S1 還沒回報（不顯示假數字）".tr, 12f, Paper.muted, 600, 18f)
                    }
                }
            }
        }

        // 我平安回報 + 需要幫忙（只在自己被選中時）
        if (isMe) {
            Panel {
                Label("🕊 " + "我平安回報".tr, 16f, Paper.navy, 900, 22f)
                Note("按一下，家庭群佈告欄就知道你好好的。".tr)
                Act(if (busy) "送出中…".tr else "🕊 " + "我平安回報".tr, primary = true) { report("ok") }
                Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(Paper.round(14.dp)).background(Paper.red.copy(alpha = .10f), Paper.round(14.dp))
                    .border(1.dp, Paper.redFrame, Paper.round(14.dp)).touch("fmNeedHelp") { report("help") }, contentAlignment = Alignment.Center) {
                    Label((if (busy) "送出中…" else "🆘 " + "我需要幫忙").tr, 14.5f, Paper.red, 900, 20f)
                }
                note?.let { Label(it, 13f, Paper.green, 800, 19f) }
                err?.let { Label(it, 13f, Paper.red, 800, 19f) }
            }
        } else if (cur != null) {
            // 打給選中的家人（語音／視訊，走帳號通話 A26）
            Panel {
                Label("📞 " + "通話".tr + " · " + (cur.optString("name").ifBlank { cur.optString("contact") }), 16f, Paper.navy, 900, 22f)
                Note("講台語、客語大D 通話可即時翻譯（看通話頁的翻譯開關）。".tr)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { Act("🎙 " + "語音通話".tr, primary = true) {
                        AccountCall.start(context, to = cur.optString("contact"), gid = null, video = false)
                    } }
                    Box(Modifier.weight(1f)) { Act("🎥 " + "視訊通話".tr) {
                        AccountCall.start(context, to = cur.optString("contact"), gid = null, video = true)
                    } }
                }
            }
        }

        // 🍱 飲食週報（S1 還沒有）
        Panel {
            Label("🍱 " + "{0}的飲食週報".trf(if (isMe || cur == null) "你".tr else cur.optString("name").ifBlank { "家人".tr }).tr, 16f, Paper.navy, 900, 22f)
            Note("S1 還沒有家庭飲食週報資料（一週七天的熱量與營養素）；接上後這裡會畫長條圖。".tr)
            Label("週報只給家庭群成員看，不送 LINE、不公開；熱量是 AI 估算，僅供日常參考。".tr, 12.5f, Paper.muted, 500, 19f)
        }

        // 🗓 回診與重要日期
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("🗓 " + "回診與重要日期".tr, 16f, Paper.navy, 900, 22f)
                Spacer(Modifier.weight(1f))
                Label("大D 提早提醒".tr, 12.5f, Paper.muted, 600, 18f)
            }
            val list = (0 until appts.length()).mapNotNull { appts.optJSONObject(it) }
            if (list.isEmpty()) Note("S1 還沒有回診與重要日期（next_appointments 目前是空的）。".tr)
            else list.forEach { a ->
                val title = a.optString("title").ifBlank { a.optString("what").ifBlank { a.optString("name") } }
                val whenMs = a.optLong("at", 0L).takeIf { it > 0 } ?: a.optLong("date", 0L)
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label(fmtDay(whenMs), 13f, Paper.gold, 900, 20f, Modifier.width(64.dp))
                    Label(title.ifBlank { "重要日期".tr }, 14f, Paper.navy, 800, 21f, Modifier.weight(1f))
                    a.optString("note").takeIf { it.isNotBlank() }?.let { Label(it, 12f, Paper.muted, 500, 18f) }
                }
            }
        }
        err?.takeIf { !isMe }?.let { Label(it, 13f, Paper.red, 800, 19f) }
        Spacer(Modifier.heightIn(min = 8.dp))
    }
}

private fun memberTint(c: String): Color = listOf(Paper.blue, Paper.green, Paper.gold, Paper.red)[kotlin.math.abs(c.hashCode()) % 4]
private fun stateShort(s: String): String = when (s) { "ok" -> "✓ " + "平安".tr; "help" -> "🆘 " + "需要幫忙".tr; else -> "○ " + "待回報".tr }
private fun stateColor(s: String): Color = when (s) { "ok" -> Paper.green; "help" -> Paper.red; else -> Paper.muted }
private fun stateLong(s: String, at: Long, today: LocalDate): String {
    val t = fmtClock(at)
    return when (s) {
        "ok" -> if (isToday(at, today)) "✓ " + "今天 {0} 已平安回報".trf(t) else "✓ " + "已平安回報 {0}".trf(fmtDateTime(at))
        "help" -> "🆘 " + (if (isToday(at, today)) "今天 {0} 說需要幫忙".trf(t) else "{0} 說需要幫忙".trf(fmtDateTime(at)))
        else -> "○ " + "今天還沒回報".tr
    }
}
private fun isToday(ms: Long, today: LocalDate): Boolean {
    if (ms <= 0) return false
    return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate() == today
}
private fun fmtClock(ms: Long): String {
    if (ms <= 0) return "--:--"
    return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
}
private fun fmtDate(ms: Long): String = if (ms <= 0) "" else Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MM/dd"))
private fun fmtDateTime(ms: Long): String = if (ms <= 0) "--" else Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MM/dd HH:mm"))
private fun fmtDay(ms: Long): String = if (ms <= 0) "--" else Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("M/d"))
/** S1 week: ["2026-12-13 0 次", …] → [LocalDate to 次數]（最多 7 天）。 */
private fun parseWeek(arr: JSONArray): List<Pair<LocalDate, Int>> {
    val out = mutableListOf<Pair<LocalDate, Int>>()
    for (i in 0 until arr.length()) {
        val s = arr.optString(i)
        val m = Regex("^(\\d{4}-\\d{2}-\\d{2})\\s+(\\d+)").find(s) ?: continue
        runCatching { LocalDate.parse(m.groupValues[1]) to m.groupValues[2].toInt() }.getOrNull()?.let { out.add(it) }
    }
    return out
}
