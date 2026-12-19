package com.example.wristai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.RecDetail
import com.example.wristai.ActionItems
import com.example.wristai.Meeting
import com.example.wristai.MeetingStatus
import com.example.wristai.MeetingStore
import com.example.wristai.ProcessMeetingWorker
import com.example.wristai.R
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 錄音明細（補齊 8 頁 data-screen="recdetail"）：點一筆錄音進來，內容是那一筆的——
 * 播放（進度、1×／1.5×／2×）、重點摘要、決議與待辦、逐字稿（點一句跳播）、分享與匯出（先確認）、刪除（先確認）。
 * 分享給群組先預覽摘要及選擇目的地。內容從報告整理（talkcore [RecDetail]），沒有的顯示待補，不編。
 */
@Composable internal fun RecDetailPage(
    id: String,
    targets: List<Pair<Int, String>> = emptyList(),
    post: (Int, String) -> Boolean = { _, _ -> false },
    back: () -> Unit,
    open: (String) -> Unit = {}) {
    val context = LocalContext.current
    val meetings by MeetingStore.meetings.collectAsState()
    val m = meetings.firstOrNull { it.id == id }
    if (m == null) { LaunchedEffect(Unit) { back() }; return }
    val report = remember(m) { MeetingStore.reportFile(context, id).takeIf { it.exists() }?.readText() }
    val text = remember(m) { MeetingStore.transcriptFile(context, id).takeIf { it.exists() }?.readText()?.ifBlank { null } }
    val content = remember(report, text) { RecDetail.parse(report, text) }
    val audio = remember(m.status) { MeetingStore.audioFile(context, id).takeIf { it.exists() && it.length() > 1024 && m.status != MeetingStatus.RECORDING } }
    val player = audio?.let { rememberPlayerState(it) }
    var marks by remember(id) { mutableStateOf(recordingMarks(context,id)) }
    var status by remember(id) { mutableStateOf<String?>(null) }
    var editing by remember(id) { mutableIntStateOf(-1) }
    var name by remember(id) { mutableStateOf("") }
    var askDelete by remember(id) { mutableStateOf(false) }
    var sharing by remember(id) { mutableStateOf(false) }
    var destination by remember(id) { mutableStateOf<Int?>(null) }
    var exportNote by remember(id) { mutableStateOf<String?>(null) }   // 原稿 .export-status
    var exporting by remember(id) { mutableStateOf(false) }
    // 重新產生（2026-12-20 Dylan）：同一段錄音重跑一次，可先換辨識語言；舊報告與逐字稿會被新的取代
    var regenOpen by remember(id) { mutableStateOf(false) }
    var regenLang by remember(id) { mutableStateOf(com.example.wristai.SpeechLang.of(m.lang)) }
    var regenNote by remember(id) { mutableStateOf<String?>(null) }
    fun regenerate(lang: com.example.wristai.SpeechLang) {
        MeetingStore.geminiDir(context, id).deleteRecursively()
        MeetingStore.update(context, id) {
            it.copy(lang = lang.code,
                dialect = if (lang == com.example.wristai.SpeechLang.HAK) it.dialect ?: com.example.wristai.HakkaDialect.currentCode(context) else null,
                status = MeetingStatus.RECEIVED, error = null, chunkDone = 0, chunkTotal = 0,
                steps = emptyList(), step = -1, stepDetail = null, processStartedAt = 0, processEndedAt = 0)
        }
        ProcessMeetingWorker.enqueue(context, id)
        regenOpen = false
        regenNote = "✓ 已重新排入產生：逐字稿與報告會換成新的。".tr
    }
    if (exporting) ExportDialog(meetingTitle(m), markdown = {   // 匯出：選格式、存檔或分享都在這一步由你確認
        buildString {
            report?.let { append(withRecordingTime(com.example.wristai.Speakers.apply(it, m.speakerNames), m, MeetingStore.geo(context, id))) }
            if (text != null) append("\n\n## ").append("逐字稿".tr).append("\n").append(if (m.showSpeakers) com.example.wristai.Speakers.apply(text, m.speakerNames)
                else content.transcript.joinToString("\n") { listOfNotNull(it.time, it.text).joinToString(" ") })
        }
    }, onDismiss = { exporting = false }, footer = "大D", audio = m.takeIf { audio != null })
    var done by remember(id) { mutableStateOf(ActionItems.done(context)) }
    val durationSec = m.durationSec.toInt().takeIf { it > 0 } ?: ((player?.durationMs ?: 0) / 1000)   // 錄音本身的長度（記錄裡的），沒有才用檔案的
    val posSec = (player?.positionMs ?: 0) / 1000
    LaunchedEffect(player?.playing) {   // 播完自己停：狀態列說播完了
        if (player != null && !player.playing && player.durationMs > 0 && player.positionMs >= player.durationMs - 600) status = "✓ 播完了。".tr
    }
    Column(Modifier.fillMaxSize().testTag("recdetailBody").verticalScroll(rememberScrollState())
        .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            DailyTitle("‹ " + "記錄".tr, R.raw.v2_recording_report, "錄音明細".tr, "錄音報告".tr, onBack = back)
            DCard(frame = Daily.azureFrame, tag = "rd:head") {
                DH4(meetingTitle(m), Modifier.testTag("rd:title"))
                DP(recMeta(m, content, text != null), Modifier.testTag("rd:meta"))
                Row(Modifier.padding(top = 14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.padding(vertical = 2.dp).size(58.dp).testTag("rd:play").clip(CircleShape).background(Daily.azureSoft, CircleShape)
                        .border(Daily.hair, Daily.azureLine, CircleShape).alpha(if (player == null) .45f else 1f)
                        .clickable(role = Role.Button) {
                            if (player == null) { status = "這筆沒有錄音檔，只能看文字。".tr; return@clickable }
                            player.toggle()
                            status = if (player.playing) "▶ 播放中…".tr else "⏸ 已暫停在 {0}。".trf(RecDetail.clock(player.positionMs / 1000))
                        }, contentAlignment = Alignment.Center) {
                        Label(if (player?.playing == true) "⏸" else "▶", 20f, Daily.navy, 400, 24f, literal = true)
                    }
                    Column(Modifier.weight(1f)) {
                        Wave(audio, if (durationSec > 0) posSec.toFloat() / durationSec else 0f)
                        Row(Modifier.fillMaxWidth()) {
                            Label(RecDetail.clock(posSec), 12.8f, Daily.muted, 400, 21.12f, literal = true, modifier = Modifier.testTag("rd:cur"))
                            Spacer(Modifier.weight(1f))
                            Label(if (durationSec > 0) RecDetail.clock(durationSec) else "--", 12.8f, Daily.muted, 400, 21.12f, literal = true)
                        }
                    }
                }
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(Modifier.padding(top = 10.dp), maxItemsInEachRow = 3, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1f, 1.5f, 2f).forEach { s ->
                        // 原稿的 × 是全形寬（思源黑體），系統字的 × 窄：用原稿算出的鈕寬
                        DPill(if (s == 1.5f) "1.5×" else "${s.toInt()}×", on = (player?.speed ?: 1f) == s, tag = "rd:speed:$s",
                            minWidth = if (s == 1.5f) 67f else 53.5f) { player?.useSpeed(s) }
                    }
                    DPill("⭐ " + "標記這裡".tr, tag = "rd:mark", pending = player == null) {
                        if(player!=null){
                            status=saveRecordingMark(context,id,posSec)
                            marks=recordingMarks(context,id)
                        }else status="這筆沒有錄音檔，只能看文字。".tr
                    }
                }
                marks.chunked(3).forEach { row ->
                    Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){
                        row.forEach { seconds ->
                            DPill("⭐ "+RecDetail.clock(seconds),tag="rd:jump:$seconds"){
                                player?.seekTo(seconds*1000)
                            }
                        }
                    }
                }
                DStatus(status ?: if (player == null) recState(m) ?: "這筆沒有錄音檔，只能看文字。".tr else recState(m) ?: "點逐字稿任一句，從那裡開始播（示意）。".tr, "rd:status")
            }
        }
        // 重新產生：語音記錄（錄音報告）也能重跑；翻譯記錄不用
        if (!com.example.wristai.TranslationReport.isTranslation(m)) DCard(tag = "rd:regenCard") {
            DH4("重新產生".tr)
            DP("用同一段錄音重跑一次：逐字稿與報告會重新產生，目前的會被新的取代。可以先換辨識語言再產生。".tr)
            val can = com.example.wristai.ai.AiConfig.canReport(context)
            val running = busy(m) || m.status == MeetingStatus.RECORDING
            if (running) DP("這筆還在整理，整理完才能重新產生。".tr, Modifier.testTag("rd:regenBusy"))
            else if (!can) {
                DP("要重新產生，先到「我的 › AI 模型」設定 Gemini 或大D的主機（免費）。".tr, Modifier.testTag("rd:regenNoAi"))
                DActionButton("⚙ " + "去「我的 › AI 模型」".tr, "rd:regenGoAi", tone = 1, Modifier.padding(top = 6.dp)) { open("models") }
            } else {
                Label("辨識語言".tr, 13.2f, Daily.navy, 800, 19f, modifier = Modifier.padding(top = 4.dp))
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.example.wristai.SpeechLang.entries.forEach { l ->
                        DTog(l.label, on = regenLang == l, tag = "rd:regenLang:${l.code}", minWidth = 0f) { regenLang = l; regenNote = null }
                    }
                }
                DP(when (regenLang) {
                    com.example.wristai.SpeechLang.NAN -> "台語・國台語辨識比較慢（50 秒的錄音約 1 分鐘）。".tr
                    com.example.wristai.SpeechLang.HAK -> "客語辨識比較慢；大D的主機還沒裝客語模型時會改用 Gemini。".tr
                    else -> if (regenLang.other) "逐字稿照{0}原文寫，報告用報告語言；大D的主機辨識不了時會改用其他引擎。".trf(regenLang.label) else "一般的國語辨識（夾雜英文照原文寫）。".tr
                }, Modifier.padding(top = 4.dp))
                if (regenOpen) {
                    Label("確定用「{0}」重新產生？目前的報告和逐字稿會被新的取代。".trf(regenLang.label), 13.2f, Daily.goldText, 800, 19.5f, modifier = Modifier.padding(top = 6.dp).testTag("rd:regenAsk"))
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { DActionButton("取消".tr, "rd:regenNo", tone = 1) { regenOpen = false } }
                        Box(Modifier.weight(1f)) { DActionButton("🔄 " + "重新產生".tr, "rd:regenYes", tone = 0) { regenerate(regenLang) } }
                    }
                } else {
                    DActionButton("🔄 " + "重新產生".tr, "rd:regen", tone = 1, Modifier.padding(top = 6.dp)) { regenOpen = true; regenNote = null }
                }
            }
            DStatus(regenNote, "rd:regenNote")
        }
        m.spokenNotes?.let{raw->
            val notes=remember(raw){runCatching{org.json.JSONArray(raw)}.getOrNull()}
            if(notes!=null)DCard(tag="rd:notes"){
                for(i in 0 until notes.length()){
                    val item=notes.optJSONArray(i) ?: continue
                    Label(item.optString(0).tr+" · "+item.optString(1),15f,Daily.navy,700,literal=true)
                }
            }
        }
        DCard(tag = "rd:summary") {
            DH4("重點摘要".tr)
            if (content.summary.isEmpty()) DP(if (busy(m)) "整理好就會出現在這裡。".tr else "待補：這筆還沒有重點摘要。".tr)
            content.summary.forEachIndexed { i, s ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Label("•", 13.6f, Daily.muted, 400, 19.72f, literal = true, align = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.width(14.dp))
                    Label(s, 16f, Daily.navy, 700, 22.4f, literal = true)
                }
                DRule(i < content.summary.lastIndex)
            }
        }
        DCard(tag = "rd:todos") {
            DH4("決議與待辦".tr)
            if (content.todos.isEmpty()) DP(if (busy(m)) "整理好就會出現在這裡。".tr else "待補：這筆沒有整理出決議或待辦。".tr)
            content.todos.forEachIndexed { i, t ->
                val item = ActionItems.Item(id, t.text, null, null)
                val checked = t.decision || item.key in done
                Row(Modifier.fillMaxWidth().testTag("rd:todo:$i").then(if (t.decision) Modifier else Modifier.clickable(role = Role.Checkbox) {
                    ActionItems.setDone(context, item, !checked); done = ActionItems.done(context)
                }).padding(horizontal = 2.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.padding(top = 2.dp)) { DBox(checked) }
                    Column(Modifier.weight(1f, fill = false)) {
                        Label((if (t.decision) "決議：{0}" else "待辦：{0}").trf(t.text), 16f, Daily.navy, 700, 23.2f)
                        t.sub?.let { Label(it, 13.6f, Daily.muted, 400, 19.72f, literal = true) }
                    }
                }
                DRule(i < content.todos.lastIndex)
            }
            DP("待辦可一鍵進建議欄提醒負責人；傳到群組前先讓你確認。".tr, Modifier.padding(top = 8.dp))
        }
        DCard(top = 6f, bottom = 6f, tag = "rd:transcript") {
            DH4("逐字稿".tr, Modifier.padding(top = 9.dp))
            if (content.transcript.isEmpty()) DP(if (busy(m)) "整理好就會出現在這裡。".tr else "待補：這筆沒有逐字稿。".tr, Modifier.padding(bottom = 9.dp))
            val active = RecDetail.activeLine(content.transcript, posSec).takeIf { player != null && (player.playing || player.positionMs > 0) } ?: -1
            content.transcript.forEachIndexed { i, l ->
                val shape = Paper.round(10.dp)
                Row(Modifier.fillMaxWidth().testTag("rd:line:$i").clip(shape).then(if (i == active) Modifier.background(Daily.goldSoft, shape) else Modifier)
                    .clickable(role = Role.Button) {
                        val s = l.seconds ?: return@clickable
                        if (player == null) { status = "這筆沒有錄音檔，只能看文字。".tr; return@clickable }
                        player.seekTo(s * 1000)
                        status = "已跳到 {0}，按播放從這裡聽。".trf(l.time ?: RecDetail.clock(s))
                    }.padding(horizontal = 2.dp, vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    Label(l.time ?: "", 13.12f, Daily.goldText, 900, 20.99f, literal = true, modifier = Modifier.width(37.dp).padding(top = 2.dp))
                    Column(Modifier.weight(1f)) {
                        l.speaker?.takeIf { m.showSpeakers }?.let { speaker ->
                            if (editing == i) {
                                DSearch(name, speaker, "rd:name") { name = it.take(48) }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    DPill("取消".tr) { editing = -1 }
                                    DPill("儲存".tr, tag = "rd:saveName") {
                                        MeetingStore.update(context, id) { row ->
                                            row.copy(speakerNames = if (name.isBlank() || name.trim() == speaker)
                                                row.speakerNames - speaker else row.speakerNames + (speaker to name.trim()))
                                        }
                                        editing = -1
                                    }
                                }
                            } else Label(m.speakerNames[speaker] ?: speaker, 14.08f, Daily.navy, 700, 22.53f, literal = true,
                                modifier = Modifier.testTag("rd:speaker:$i").clickable {
                                    name = m.speakerNames[speaker].orEmpty()
                                    editing = i
                                })
                        }
                        Label(l.text, 14.88f, Daily.navy2, 400, 23.81f, literal = true)
                    }
                }
                DRule(i < content.transcript.lastIndex)
            }
        }
        DCard(tag = "rd:share") {
            DH4("分享與匯出".tr)
            DP("預設只在你的記錄裡。分享摘要或逐字稿到群組、LINE，都要你逐次確認。".tr)
            DExportRow(listOf(Triple("分享給群組".tr, "先確認再貼佈告欄".tr, targets.isEmpty()), Triple("匯出逐字稿".tr, "PDF＋錄音檔".tr, report == null && text == null)),
                listOf("rd:shareGroup", "rd:export")) { i ->
                askDelete = false
                sharing = false
                destination = null
                if (i == 0) {
                    exportNote = when {
                        targets.isEmpty() -> "目前沒有可分享的群組。".tr
                        content.summary.isEmpty() -> "待補：這筆還沒有重點摘要。".tr
                        else -> null
                    }
                    sharing = exportNote == null
                }
                else if (report == null && text == null) exportNote = "這筆還沒有報告或逐字稿可以匯出。".tr
                else { exportNote = null; exporting = true }
            }
            if (sharing) {
                val preview = content.summary.joinToString("\n").take(2000)
                DP(preview, Modifier.testTag("rd:preview"))
                targets.forEach { (groupId, name) ->
                    DPill(name, destination == groupId, "rd:group:$groupId") { destination = groupId }
                }
                targets.firstOrNull { it.first == destination }?.let { group ->
                    DPill("確認分享".tr, tag = "rd:confirm") {
                        if (post(group.first, preview)) {
                            sharing = false
                            exportNote = "已貼到佈告欄".tr
                        }
                    }
                }
                DPill("取消".tr, tag = "rd:cancelShare") { sharing = false }
            }
            DStatus(exportNote, "rd:exportStatus")
            if (askDelete) {
                DStatus("確定要刪除嗎？錄音、逐字稿與摘要一起刪，刪了不能復原。".tr, "rd:deleteAsk", Daily.dangerInk)
                DExportRow(listOf(Triple("取消".tr, "留著這筆".tr, false), Triple("刪除".tr, "不能復原".tr, false)), listOf("rd:deleteNo", "rd:deleteYes")) { i ->
                    if (i == 0) askDelete = false else { player?.release(); MeetingStore.delete(context, id); back() }
                }
            } else DWide("刪除這筆錄音".tr, "rd:delete", danger = true) { sharing = false; exportNote = null; askDelete = true }
        }
    }
}

private fun busy(m: Meeting) = m.status != MeetingStatus.DONE && m.status != MeetingStatus.FAILED && m.status != MeetingStatus.EXPORTED

/** 還沒整理好、錄音中、失敗：放在狀態列（原稿沒有另外的處理中畫面）。 */
private fun recState(m: Meeting): String? = when {
    m.status == MeetingStatus.RECORDING -> "還在錄音，錄完大D 會自動整理。".tr
    m.status == MeetingStatus.FAILED -> "整理失敗：{0}".trf(m.error ?: "未知錯誤".tr)
    busy(m) -> (m.steps.getOrNull(m.step)?.let { "大D 正在整理：{0}".trf(it.tr) } ?: "大D 正在整理這段錄音…".tr)
    else -> null
}

/** 原稿：「昨天 16:00 · 42 分鐘 · 說話者 4 人 · 國語逐字稿」。 */
private fun recMeta(m: Meeting, c: RecDetail.Content, hasText: Boolean): String {
    val day = java.time.Instant.ofEpochMilli(m.createdAt).atZone(java.time.ZoneId.systemDefault())
    val today = java.time.LocalDate.now()
    val d = day.toLocalDate()
    val label = when {
        d == today -> "今天".tr
        d == today.minusDays(1) -> "昨天".tr
        d.isAfter(today.minusDays(7)) -> listOf("週一", "週二", "週三", "週四", "週五", "週六", "週日")[d.dayOfWeek.value - 1].tr
        else -> "{0}月{1}日".trf(d.monthValue, d.dayOfMonth)
    }
    val min = Math.round(m.durationSec / 60.0).toInt()
    return listOfNotNull(
        label + " " + "%02d:%02d".format(day.hour, day.minute),
        if (m.durationSec > 0) (if (min < 1) "不到 1 分鐘".tr else "{0} 分鐘".trf(min)) else null,
        c.speakers.takeIf { it > 0 && m.showSpeakers }?.let { "說話者 {0} 人".trf(it) },
        if (hasText) "{0}逐字稿".trf(com.example.wristai.SpeechLang.display(m.lang, m.dialect)) else null,
    ).joinToString(" · ")
}

/** 原稿 .wave：36 根、寬 4 間距 3、高 38；播過的變淺藍。音量從錄音檔算，沒有錄音檔就不畫。 */
@Composable private fun Wave(audio: File?, played: Float) {
    var bars by remember(audio) { mutableStateOf<List<Float>>(emptyList()) }
    LaunchedEffect(audio) { bars = audio?.let { f -> withContext(Dispatchers.IO) { RecDetail.bars(wavLevels(f, 144), 36) } }.orEmpty() }
    Row(Modifier.fillMaxWidth().height(38.dp).testTag("rd:wave"), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        val done = (played * bars.size).toInt()
        bars.forEachIndexed { i, v ->
            Box(Modifier.width(4.dp).height((8 + 22 * v).dp).background(if (i < done) tint(androidx.compose.ui.graphics.Color(0xFF7FAEC2)) else Daily.line2, CircleShape))
        }
        if (bars.isEmpty()) Box(Modifier.fillMaxWidth().height(2.dp).background(Daily.line2, CircleShape))
    }
}

/** 16-bit PCM WAV 的音量包絡：平均取 n 個點，每點讀一小段算 RMS（長錄音也不用整檔讀進來）。 */
internal fun wavLevels(f: File, n: Int): List<Float> = runCatching {
    RandomAccessFile(f, "r").use { r ->
        val head = ByteArray(minOf(4096L, r.length()).toInt()).also { r.readFully(it) }
        var data = 44
        for (i in 12 until head.size - 8) if (head[i] == 'd'.code.toByte() && head[i + 1] == 'a'.code.toByte() && head[i + 2] == 't'.code.toByte() && head[i + 3] == 'a'.code.toByte()) { data = i + 8; break }
        val len = r.length() - data
        if (len < 4096) return emptyList()
        val win = ByteArray(2048)
        List(n) { i ->
            r.seek(data + (len - win.size) * i / n / 2 * 2)
            val got = r.read(win)
            var sum = 0.0; var k = 0
            while (k + 1 < got) { val s = ((win[k + 1].toInt() shl 8) or (win[k].toInt() and 0xFF)).toShort().toDouble(); sum += s * s; k += 2 }
            Math.sqrt(sum / maxOf(1, got / 2)).toFloat()
        }
    }
}.getOrDefault(emptyList())

private fun markFile(context:android.content.Context,id:String)=java.io.File(MeetingStore.dir(context,id),"marks.txt")

private fun recordingMarks(context:android.content.Context,id:String):List<Int> {
    val file=markFile(context,id)
    return if(!file.isFile)emptyList() else file.readLines().mapNotNull{it.toIntOrNull()}
        .filter{it>=0}.distinct().sorted()
}

internal fun saveRecordingMark(context:android.content.Context,id:String,seconds:Int):String {
    return try {
        if(seconds !in recordingMarks(context,id))markFile(context,id).appendText(seconds.toString()+"\n")
        "⭐ "+RecDetail.clock(seconds)
    }catch(_:java.io.IOException){"未儲存".tr}
}
