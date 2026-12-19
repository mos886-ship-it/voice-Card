package com.example.wristai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.RecDetail
import com.example.wristai.AccountCallLog
import com.example.wristai.AccountStore
import com.example.wristai.CallLogEntry
import com.example.wristai.FoodLog
import com.example.wristai.Meeting
import com.example.wristai.MeetingStatus
import com.example.wristai.MeetingStore
import com.example.wristai.R
import com.example.wristai.TranslationReport
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 記錄（預覽 data-screen="records" 真資料版）：時間軸總庫。
 * 真的資料：飲食（FoodLog，每天一列摘要→點進飲食頁）、錄音報告（MeetingStore 報告／逐字稿，點進錄音明細）、
 * 通話（AccountCallLog 本機通話紀錄，含即時翻譯標記）、已完成活動（AccountGroupsStore 封存的活動團）。
 * 可搜尋、篩選（全部／飲食／錄音報告／通話／已完成活動）；「匯出全部記錄」沿用舊備份頁、「備份」到備份/還原。
 * 新手指南卡前 3 次進頁顯示（v2-records），「我的 › 重新顯示新手說明」會重設。
 */
@Composable internal fun RecordsPage(back: () -> Unit, open: (String) -> Unit, export: () -> Unit) {
    val context = LocalContext.current
    val meetings by MeetingStore.meetings.collectAsState()
    val calls by AccountCallLog.entries.collectAsState()
    val account = AccountStore.contact(context).orEmpty()
    val prefs = remember { context.getSharedPreferences("v2-records", 0) }
    var tick by remember { mutableIntStateOf(0) }
    var archived by remember { mutableStateOf(listOf<com.example.voiceai.talkcore.TalkGroup>()) }
    var tipShow by remember { mutableStateOf((prefs.getInt("tip", 0) ?: 0) < 3) }
    var filter by rememberSaveable { mutableIntStateOf(0) }      // 0 全部、1 飲食、2 錄音報告、3 通話、4 已完成活動
    var query by rememberSaveable { mutableStateOf("") }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val weekStart = today.minusDays((today.dayOfWeek.value - 1).toLong())

    LaunchedEffect(tick) {
        if (account.isNotBlank()) {
            runCatching { AccountGroupsStore.refresh(context) }
            archived = AccountGroupsStore.archived(account)
        }
    }
    fun currentDay(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    val foods = meetings.filter { FoodLog.isFood(it.id) && it.status == MeetingStatus.DONE && it.nutrition != null }
    val recs = meetings.filter { !FoodLog.isFood(it.id) && it.source != TranslationReport.SOURCE && it.status != MeetingStatus.RECORDING && it.status != MeetingStatus.FAILED }
    val q = query.trim()

    // 每一列：時間、分類、圖示、標題、副標、右側小字、點擊
    data class Row(val at: Long, val cat: Int, val icon: String, val title: String, val sub: String, val tag: String, val tagColor: Color, val go: () -> Unit)
    val rows = mutableListOf<Row>()
    // 飲食：每天一列摘要（營養分析只在飲食頁）
    foods.groupBy { currentDay(it.createdAt) }.forEach { (d, list) ->
        val last = list.maxByOrNull { it.createdAt } ?: return@forEach
        val kcal = list.sumOf { it.nutrition?.kcal ?: 0 }
        rows += Row(last.createdAt, 1, "🍱", "飲食摘要 · " + "已記 {0} 餐".trf(list.size),
            "約 {0} 大卡（估算）· {1} 更新 · 營養分析在飲食頁".trf("%,d".format(kcal), hhmm2(last.createdAt)), "飲食詳情 ›", Daily.azure) { open("food") }
    }
    // 錄音報告：一筆一列（副標：重點數或待補）
    recs.forEach { m ->
        val report = runCatching { MeetingStore.reportFile(context, m.id).takeIf { it.exists() }?.readText() }.getOrNull()
        val text = runCatching { MeetingStore.transcriptFile(context, m.id).takeIf { it.exists() }?.readText() }.getOrNull()
        val content = runCatching { RecDetail.parse(report, text) }.getOrNull()
        val n = content?.summary?.size ?: 0
        val sub = when {
            n > 0 -> "報告已整理成 {0} 個重點 · {1}".trf(n, hhmm2(m.createdAt))
            m.status == MeetingStatus.DONE -> if (!text.isNullOrBlank()) "逐字稿已整理 · {0}".trf(hhmm2(m.createdAt)) else "報告待補 · {0}".trf(hhmm2(m.createdAt))
            else -> "整理中 · {0}".trf(hhmm2(m.createdAt))
        }
        rows += Row(m.createdAt, 2, "🎙", "錄音報告 · " + meetingTitle(m), sub, "錄音報告", Daily.goldText) { open("recdetail/" + m.id) }
    }
    // 通話（本機通話紀錄；有即時翻譯的在副標寫出來）
    calls.forEach { c ->
        val dirText = when (c.dir) { "missed" -> "未接".tr; "out_missed" -> "撥出未接".tr; "declined" -> "已拒接".tr; "out" -> "撥出".tr; else -> "已接".tr }
        val sub = c.kindLabel + " · " + dirText + (if (c.durSec > 0) " · " + "%d:%02d".format(c.durSec / 60, c.durSec % 60) else "") + (if (c.translated) " · " + "有用即時翻譯".tr else "") + " · " + hhmm2(c.at)
        rows += Row(c.at, 3, if (c.video) "🎥" else "📞", "通話 · " + (c.name.ifBlank { if (c.isGroup) "群組".tr else "朋友".tr }), sub, "通話", Daily.navy2) { open("calllog") }
    }
    // 已完成活動（封存的活動團）
    archived.forEach { g ->
        val at = g.archivedAt.takeIf { it > 0 } ?: 0L
        rows += Row(at, 4, "🥾", "已完成活動 · " + g.name.ifBlank { "活動團".tr },
            "{0} 人 · {1} · 照片與出席紀錄保留".trf(g.members.size, if (at > 0) dLabel(at, today) else "已封存".tr), "已完成", Daily.green) { open("accteam/" + g.id) }
    }
    val filtered = rows.filter { r ->
        (filter == 0 || r.cat == filter) &&
            (q.isBlank() || r.title.contains(q, true) || r.sub.contains(q, true))
    }.sortedByDescending { it.at }
    val grouped = filtered.groupBy { currentDay(it.at) }

    Column(Modifier.fillMaxWidth().testTag("recordsPage"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DailyTitle("‹ " + "返回".tr, R.raw.v2_recording_report, "記錄".tr, "時間軸總庫".tr, onBack = back, showBack = false)
        if (!tipShow) {
            DTog("? " + "新手提示".tr, tag = "rec:tipHelp", minWidth = 0f) { tipShow = true }
        }
        if (tipShow) {
            DCard(frame = Daily.azureFrame, tag = "rec:tip") {
                Label("大D 新手提示 · 第 {0}／3 次".trf((prefs.getInt("tip", 0) ?: 0) + 1), 12.8f, Daily.azure, 900, 18.56f)
                Label("記錄＝找以前記過什麼。".tr, 17.28f, Daily.navy, 700, 28.51f, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
                DP("飲食、錄音報告、通話翻譯、打卡、投票結果、週報、已完成活動全在這條時間軸；已完成活動在這裡也能「再發起一次」，可搜尋、篩選、匯出。飲食在這裡只留一列摘要，點進去看飲食詳情——營養分析只做一份，在「飲食」頁。".tr)
                Label("只在前 3 次進這頁時顯示；按「知道了」就不再出現，之後點標題旁的「?」可再看。".tr, 12.4f, Daily.muted, 500, 18f, modifier = Modifier.padding(top = 6.dp))
                DActionButton("知道了".tr, "rec:tipOk", tone = 2, Modifier.padding(top = 10.dp)) {
                    prefs.edit().putInt("tip", (prefs.getInt("tip", 0) ?: 0) + 1).apply(); tipShow = false
                }
            }
        }
        DSearch(query, "搜尋標題、內容、人名…".tr, "rec:search") { query = it }
        // 篩選（可橫向滑）
        val cats = listOf("全部".tr, "飲食".tr, "錄音報告".tr, "通話".tr, "已完成活動".tr)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            cats.forEachIndexed { i, l -> DTog(l, on = filter == i, tag = "rec:filter:$i", minWidth = 0f) { filter = i } }
        }
        if (filtered.isEmpty()) {
            DCard(tag = "rec:empty") {
                DH4("找不到符合的記錄".tr)
                DP("換個關鍵字，或切回「全部」再找一次。".tr)
                if (filter != 0) DActionButton("切回「全部」".tr, "rec:all", tone = 1, Modifier.padding(top = 8.dp)) { filter = 0; query = "" }
            }
        }
        grouped.forEach { (d, list) ->
            // 日期分隔（今天／昨天／本週稍早／日期）
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(if (d == today) "今天".tr else if (d == today.minusDays(1)) "昨天".tr else if (d >= weekStart) "本週稍早".tr else "${d.monthValue}/${d.dayOfMonth} " + "週".tr + listOf("一", "二", "三", "四", "五", "六", "日")[d.dayOfWeek.value - 1].tr, 13.2f, Daily.navy, 900, 19f)
                Label("{0} 筆".trf(list.size), 12f, Daily.muted, 600, 17f)
            }
            DCard(tag = "rec:day:$d", top = 8f, bottom = 8f) {
                list.forEachIndexed { i, r ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp).clickable(role = Role.Button, onClick = r.go).testTag("rec:row:${r.cat}:${r.at}"),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(38.dp).clip(Paper.round(11.dp)).background(Daily.azureSoft, Paper.round(11.dp)).border(Daily.hair, Daily.azureLine, Paper.round(11.dp)), contentAlignment = Alignment.Center) {
                            Label(r.icon, 17f, Daily.navy, 700, 21f, literal = true)
                        }
                        Column(Modifier.weight(1f)) {
                            Label(r.title, 14.8f, Daily.navy, 900, 21f, maxLines = 1)
                            Label(r.sub, 12.4f, Daily.muted, 500, 18f, maxLines = 2)
                        }
                        Label(r.tag, 11.8f, r.tagColor, 800, 16.5f, align = androidx.compose.ui.text.style.TextAlign.End)
                    }
                    if (i < list.lastIndex) DRule(true)
                }
            }
        }
        // 匯出與備份
        DCard(tag = "rec:export") {
            DH4("匯出與備份".tr)
            DP("全部記錄都在這裡，一次匯出或備份；飲食就醫週報在「飲食」頁產生，產生後也會在這條時間軸留一列。".tr)
            DActionRow("⬇ " + "匯出全部記錄".tr, "PDF / CSV · " + "沿用舊版匯出與備份頁".tr, "rec:exportAll", tone = 0, chevron = true, Modifier.padding(top = 8.dp)) { export() }
            DActionRow("☁ " + "備份".tr, "雲端 / 換機還原".tr, "rec:backup", tone = 1, chevron = true, Modifier.padding(top = 8.dp)) { open("accountdata") }
        }
        Spacer(Modifier.height(4.dp))
    }
}

private fun hhmm2(ms: Long): String = if (ms <= 0) "--:--" else Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
private fun dLabel(ms: Long, today: LocalDate): String {
    val d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    return when (d) { today -> "今天".tr; today.minusDays(1) -> "昨天".tr; else -> "${d.monthValue}/${d.dayOfMonth}" }
}
