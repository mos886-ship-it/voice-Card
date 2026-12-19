package com.example.wristai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.RecDetail
import com.example.wristai.AccountStore
import com.example.wristai.FoodLog
import com.example.wristai.Meeting
import com.example.wristai.MeetingStatus
import com.example.wristai.MeetingStore
import com.example.wristai.PhoneRecorder
import com.example.wristai.PhoneRecordingService
import com.example.wristai.R
import com.example.wristai.TranslationReport
import kotlinx.coroutines.delay
import androidx.compose.animation.core.animateFloat

/**
 * 錄音（補齊 8 頁 data-screen="record"，扇形選單「記錄」）：用手機錄音，錄完大D 整理成報告。
 * 開始錄音、計時、結束整理是真的（PhoneRecordingService，跟舊錄音頁同一條）；暫停時保留麥克風，停止寫入音訊及傳入字幕。
 * 錄完出現「整理中／整理好了」卡，點進新版錄音明細。最近的錄音報告列真實的錄音。
 */
@Composable internal fun RecordPage(back: () -> Unit, open: (String) -> Unit) {
    val context = LocalContext.current
    val active by PhoneRecorder.active.collectAsState()
    val error by PhoneRecorder.error.collectAsState()
    val meetings by MeetingStore.meetings.collectAsState()
    val starter = rememberRecordStarter()
    val prefs = remember { context.getSharedPreferences("v2-record", 0) }
    var speakers by remember { mutableStateOf(prefs.getBoolean("speakers", true)) }
    var hint by remember { mutableStateOf(prefs.getBoolean("hint", true)) }
    var status by remember { mutableStateOf<String?>(null) }
    var lastId by remember { mutableStateOf(prefs.getString("last", "").orEmpty()) }    // 最近在這頁錄的那一筆（整理卡）
    LaunchedEffect(lastId) { prefs.edit().putString("last", lastId).apply() }
    var sec by remember(active?.meetingId) { mutableIntStateOf(0) }
    LaunchedEffect(active) {
        val recording = active ?: return@LaunchedEffect
        do {
            sec = recording.audioSeconds
            delay(250)
        } while (!recording.paused)
    }
    var wasActive by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(active?.meetingId) {          // 錄音停了（這頁按的或通知列按的）：記下這一筆，出現整理卡
        val id = active?.meetingId
        if (id == null && wasActive != null) { lastId = wasActive!!; status = null }
        wasActive = id
    }
    val view = LocalView.current
    DisposableEffect(active != null && hint) { view.keepScreenOn = active != null && hint; onDispose { view.keepScreenOn = false } }
    val paused = active?.paused == true
    val recent = meetings.filter { !FoodLog.isFood(it.id) && it.source != TranslationReport.SOURCE && it.status != MeetingStatus.RECORDING }
        .sortedByDescending { it.createdAt }.take(3)
    val last = meetings.firstOrNull { it.id == lastId }
    Column(Modifier.fillMaxSize().testTag("recordBody").verticalScroll(rememberScrollState())
        .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            DailyTitle("‹ " + "返回".tr, R.raw.v2_recording_report, "錄音報告".tr, "會議・回診".tr, tint(Color(0xFFF7ECEA)), tint(Color(0xFFC62F3B)), back)
            DCard(frame = tint(Color(0xFFE0C6C9)), top = 20f, bottom = 16f, tag = "rec:stage", inner = 16f) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Bird(R.raw.v2_recording_report, 64f)
                    Label("錄下來，大D 整理成重點".tr, 17.28f, Daily.navy, 700, 28.51f, align = TextAlign.Center, modifier = Modifier.padding(top = 15.dp, bottom = 6.dp))   // 原稿圖示是行內 svg，下面多 7 的行距
                    DP("決議、待辦、誰說了什麼，錄完自動整理；逐字稿國台客都轉得出來。".tr, align = TextAlign.Center)
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.padding(end = 7.dp, top = 3.dp).size(11.dp).background(if (active != null) tint(Color(0xFFB94A52)) else Daily.line2, CircleShape))
                        Label(RecDetail.clock(sec), 36.8f, Daily.navy, 900, 42.32f, literal = true, modifier = Modifier.testTag("rec:timer"))
                    }
                    LiveWave(active != null && !paused)
                    DStatus(error?.takeIf { active == null && status == null } ?: status ?: when {
                        paused -> "已暫停，麥克風仍使用中，不會儲存這段聲音。".tr
                        active != null -> "🔴 錄音中：說完按「結束整理」，大D 會自動整理成報告。".tr
                        else -> "還沒開始。手錶、手機都能錄，不用另外買錄音卡。".tr
                    }, "rec:status", if (error != null && active == null && status == null) Daily.dangerInk else Daily.green, center = true)
                    DExportRow(listOf(
                        Triple(if (paused) "▶ 繼續錄音".tr else if (active != null) "⏸ 暫停".tr else "🔴 開始錄音".tr, "", active != null),
                        Triple("⭐ 標記重點".tr, "", active == null),
                        Triple("⏹ 結束整理".tr, "", active == null)), listOf("rec:start", "rec:mark", "rec:stop"), dim = listOf(false, false, false)) { i ->
                        when (i) {
                            0 -> if (active == null) { status = null; starter(false) } else active?.let { if (PhoneRecorder.togglePause(it)) status = null }
                            1 -> active?.let { rec ->
                                val stamp = rec.audioSeconds
                                status=saveRecordingMark(context,rec.meetingId,stamp)
                            }
                            else -> active?.let { a -> PhoneRecordingService.stop(context); lastId = a.meetingId; wasActive = null
                                status = "✓ 錄音結束，共 {0}，大D 正在整理。".trf(RecDetail.clock(sec)) }
                        }
                    }
                }
            }
        }
        if (last != null) DCard(tag = "rec:summary") {
            val done = last.status == MeetingStatus.DONE || last.status == MeetingStatus.EXPORTED
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(if (done) "整理好了".tr else if (last.status == MeetingStatus.FAILED) "整理失敗".tr else "整理中…".tr, 16f, Daily.navy, 700, 26.4f)
                Spacer(Modifier.weight(1f))
                Box(Modifier.background(Daily.azureSoft, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp)) { Label("AI 整理".tr, 12f, Daily.azure, 900, 19.8f) }
            }
            DP(recSummary(context, last, done), Modifier.padding(top = 6.dp))
            DCta("看這筆錄音明細 ›".tr, "rec:open") { open("recdetail/" + last.id) }
        }
        DCard(tag = "rec:consent") {
            DH4("錄音前先說一聲".tr)
            DP("開會、上課、回診錄音前，請先告知在場的人。錄音與逐字稿預設只在你的記錄裡，分享到群組或 LINE 都要你逐次確認。".tr)
            Column(Modifier.padding(top = 6.dp)) {
                DSwitchRow("錄音時顯示提示".tr, "螢幕常亮小紅點，在場的人看得到".tr, hint, "rec:hint") {
                    hint = !hint; prefs.edit().putBoolean("hint", hint).apply()
                }
                DRule(true)
                DSwitchRow("自動分辨說話者".tr, "逐字稿標誰說的，認錯可在明細裡改".tr, speakers, "rec:speakers") {
                    speakers = !speakers
                    prefs.edit().putBoolean("speakers", speakers).apply()
                    active?.let { rec -> MeetingStore.update(context, rec.meetingId) { it.copy(showSpeakers = speakers) } }
                    status = if (!speakers) "逐字稿將隱藏說話者標籤，辨識引擎仍可能分辨聲音。".tr else null
                }
            }
        }
        // A22：已封存的活動團（記錄頁；不占好友頁版面，出席／費用／照片都保留）
        val acc = AccountStore.contact(context)
        var archTick by remember { mutableIntStateOf(0) }
        LaunchedEffect(archTick) { if (acc != null) AccountGroupsStore.refresh(context) }
        val sealed = if (acc != null) AccountGroupsStore.archived(acc) else emptyList()
        DCard(top = 6f, bottom = 6f, tag = "rec:archivedTeams") {
            DH4("已封存的活動團".tr, Modifier.padding(top = 9.dp))
            if (acc == null) DP("連上大D 主機後，封存的活動團會出現在這裡。".tr, Modifier.padding(bottom = 9.dp))
            else if (sealed.isEmpty()) DP("還沒有封存的活動團。".tr, Modifier.padding(bottom = 9.dp))
            sealed.forEachIndexed { i, g ->
                RecordRow("🎯", g.name.ifBlank { "活動團".tr }, "已封存 · {0} 人 · 出席／費用／照片都保留".trf(g.members.size), "rec:team:" + g.id) { open("accteam/" + g.id) }
                DRule(i < sealed.lastIndex)
            }
        }
        DCard(top = 6f, bottom = 6f, tag = "rec:recent") {
            DH4("最近的錄音報告".tr, Modifier.padding(top = 9.dp))
            if (recent.isEmpty()) DP("還沒有錄音報告。".tr, Modifier.padding(bottom = 9.dp))
            recent.forEachIndexed { i, m ->
                RecordRow(if (m.source == "call") "📞" else "🎙", meetingTitle(m), recLine(context, m), "rec:row:$i") { open("recdetail/" + m.id) }
                DRule(i < recent.lastIndex)
            }
        }
    }
}

/** 「決議 2 項、待辦 4 項 · 昨天 16:00」（還在整理就寫整理中）。 */
internal fun recLine(context: android.content.Context, m: Meeting): String {
    val time = dayLabel(m.createdAt)
    if (m.status == MeetingStatus.FAILED) return "整理失敗".tr + " · " + time
    if (m.status != MeetingStatus.DONE && m.status != MeetingStatus.EXPORTED) return "整理中…".tr + " · " + time
    val c = RecDetail.parse(MeetingStore.reportFile(context, m.id).takeIf { it.exists() }?.readText(), null)
    val d = c.todos.count { it.decision }; val t = c.todos.size - d
    return (if (d + t > 0) "決議 {0} 項、待辦 {1} 項".trf(d, t) else "已整理".tr) + " · " + time
}

private fun recSummary(context: android.content.Context, m: Meeting, done: Boolean): String {
    if (m.status == MeetingStatus.FAILED) return "整理失敗：{0}".trf(m.error ?: "未知錯誤".tr)
    if (!done) return "大D 正在整理這段錄音…".tr + " " + "整理好會通知你。".tr
    val c = RecDetail.parse(MeetingStore.reportFile(context, m.id).takeIf { it.exists() }?.readText(), null)
    val d = c.todos.count { it.decision }; val t = c.todos.size - d
    return "決議 {0} 項、待辦 {1} 項已擷取，逐字稿都在明細裡；分享給群組前先讓你確認。".trf(d, t)
}

/** 錄音中的波形：原稿 .wave.red（36 根、錄音中上下起伏）。只是「正在錄」的提示，不是音量。 */
@Composable internal fun LiveWave(live: Boolean, color: Color = tint(Color(0xFFE0B7BC)), tag: String = "rec:wave") {
    val base = remember { listOf(8, 30, 14, 28, 19, 26, 23, 22, 27, 17, 29, 11, 30, 10, 29, 16, 27, 21, 24, 25, 20, 28, 14, 30, 9, 30, 13, 29, 18, 26, 23, 22, 26, 18, 29, 12) }
    val t = if (live) androidx.compose.animation.core.rememberInfiniteTransition(label = "wave")
        .animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1000, easing = androidx.compose.animation.core.LinearEasing)), label = "t").value else 0f
    Box(Modifier.padding(top = 8.dp).width(249.dp).height(44.dp).testTag(tag), contentAlignment = Alignment.CenterStart) {
        base.forEachIndexed { i, h ->
            val k = if (live) (9 + 27 * (0.5 - 0.5 * Math.cos(2 * Math.PI * (t - i * .045)))).toFloat() else h.toFloat()
            Box(Modifier.offset(x = (7 * i).dp).width(4.dp).height(k.dp).background(color, CircleShape))
        }
    }
}

/** 原稿 .record-row：44 圓角方塊 emoji、標題＋小字、右邊金色「明細 ›」。 */
@Composable internal fun RecordRow(emoji: String, title: String, sub: String, tag: String, go: String = "明細 ›".tr, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().testTag(tag).clip(Paper.round(10.dp)).clickable(role = Role.Button, onClick = click).padding(horizontal = 2.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).background(tint(Color(0xFF8FA0B5)), Paper.round(14.dp)), contentAlignment = Alignment.Center) { Label(emoji, 16.8f, Daily.navy, 900, 27.72f, literal = true) }
        Column(Modifier.weight(1f).padding(end = 11.dp)) {
            Label(title, 16f, Daily.navy, 700, 21.6f, literal = true)
            Label(sub, 13.6f, Daily.muted, 400, 19.04f, literal = true)
        }
        Label(go, 13.6f, Daily.goldText, 900, 19.04f, literal = true)
    }
}

private fun dayLabel(ms: Long): String {
    val z = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()); val d = z.toLocalDate(); val today = java.time.LocalDate.now()
    val l = when {
        d == today -> "今天".tr
        d == today.minusDays(1) -> "昨天".tr
        d.isAfter(today.minusDays(7)) -> listOf("週一", "週二", "週三", "週四", "週五", "週六", "週日")[d.dayOfWeek.value - 1].tr
        else -> "{0}月{1}日".trf(d.monthValue, d.dayOfMonth)
    }
    return l + " " + "%02d:%02d".format(z.hour, z.minute)
}
