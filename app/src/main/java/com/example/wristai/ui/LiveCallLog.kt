package com.example.wristai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.AccountCall
import com.example.wristai.AccountCallLog
import com.example.wristai.CallLogEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 通話時長字：3 分 24 秒／45 秒／0 秒。 */
internal fun callDurText(sec: Int): String = when {
    sec <= 0 -> "0 秒".tr
    sec < 60 -> "{0} 秒".trf(sec)
    else -> "{0} 分 {1} 秒".trf(sec / 60, sec % 60)
}

/** 回撥（設定來源標籤讓通話頁的返回鈕顯示來源）。 */
internal fun redialCallLog(context: android.content.Context, e: CallLogEntry, origin: String? = null) {
    AccountCall.setOrigin(origin)
    if (e.isGroup) AccountCall.start(context, gid = e.gid, video = e.video)
    else AccountCall.start(context, to = e.peer, video = e.video)
}

/** 一筆通話紀錄的一行字（通話紀錄頁／對話列表）。 */
@Composable internal fun callDirLine(e: CallLogEntry): String {
    val kind = if (e.ptt) "對講機".tr else if (e.video) "視訊".tr else "語音".tr
    val kindGroup = if (e.isGroup) ("群組" + kind) else kind
    return when (e.dir) {
        "missed" -> "↙ " + "未接來電".tr + " · " + kind + " · " +
            (if (e.returned) "之後已回撥".tr else "響了 {0} 秒".trf(e.ringSec))
        "out_missed" -> "↗ " + "你撥出".tr + " · " + "對方未接".tr + " · " + kind
        "out" -> "↗ " + "你撥出".tr + " · " + kindGroup + " · " + "通話 {0}".trf(callDurText(e.durSec)) +
            (if (e.translated) " · " + "即時翻譯".tr else "")
        "declined" -> "↙ " + "已拒絕來電".tr + " · " + kind
        else -> "↙ " + "已接來電".tr + " · " + kindGroup + " · " + "通話 {0}".trf(callDurText(e.durSec)) +
            (if (e.translated) " · " + "即時翻譯".tr else "")
    }
}

@Composable private fun CallLogTag(e: CallLogEntry) {
    val label = when {
        e.isGroup && e.groupKind == "activity" -> "活動團".tr
        e.isGroup -> "好友群".tr
        else -> "一對一".tr
    }
    val shape = Paper.pill
    val line = if (e.isGroup && e.groupKind == "activity") Paper.greenFrame else if (e.isGroup) Paper.blueFrame else Paper.goldFrame
    val ink = if (e.isGroup && e.groupKind == "activity") Paper.green else if (e.isGroup) Paper.blue else Paper.gold
    Box(Modifier.background(Paper.card, shape).border(1.dp, line, shape).padding(horizontal = 7.dp, vertical = 2.dp)) {
        Label(label, 10.5f, ink, 900, maxLines = 1)
    }
}

internal fun dayLabelOf(at: Long, now: Long = System.currentTimeMillis()): String {
    val z = ZoneId.systemDefault()
    val d = Instant.ofEpochMilli(at).atZone(z).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(z).toLocalDate()
    val md = "${d.monthValue}/${d.dayOfMonth}"
    return when {
        d == today -> "今天".tr + " " + md
        d == today.minusDays(1) -> "昨天".tr + " " + md
        else -> {
            val wd = listOf("週一", "週二", "週三", "週四", "週五", "週六", "週日")[(d.dayOfWeek.value - 1).coerceIn(0, 6)]
            wd.tr + " " + md
        }
    }
}

internal fun clockOf(at: Long): String =
    Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))

/** 畫面 42「通話紀錄」（照預覽 calllog）：全部通話總覽，可搜尋、篩選未接／已接／撥出，點 📞／🎥 回撥、點 💬 回對話串。 */
@Composable internal fun LiveCallLog(open: (String) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val entries by AccountCallLog.entries.collectAsState()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }        // all / missed / in / out
    val missed = entries.count { it.isMissed && !it.returned }
    val shown = entries.filter { e ->
        val okFilter = when (filter) {
            "missed" -> e.isMissed || e.dir == "out_missed"
            "in" -> e.isIn
            "out" -> e.isOut
            else -> true
        }
        val okQuery = query.isBlank() || e.name.contains(query.trim(), true)
        okFilter && okQuery
    }
    Column(Modifier.fillMaxSize().testTag("liveCallLog").verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.heightIn(min = 40.dp).touch("callLogBack", back).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                Label("‹ " + "對話".tr, 15f, Paper.navy, 800)
            }
            Label("通話紀錄".tr, 19f, Paper.navy, 900, serif = true, modifier = Modifier.weight(1f))
            if (missed > 0) {
                val shape = Paper.pill
                Box(Modifier.background(Paper.card, shape).border(1.dp, Paper.redFrame, shape).padding(horizontal = 9.dp, vertical = 4.dp)) {
                    Label("未接 {0} 通待回撥".trf(missed), 11.5f, Paper.red, 900, maxLines = 1)
                }
            }
        }
        Label("像 LINE 一樣，每一通都留在跟對方（或群組）的對話串裡；這頁是全部通話總覽——紅色未接、綠色已接、藍色你撥出，點 📞／🎥 回撥、💬 回對話串。".tr,
            13f, Paper.muted, 500, 21f)
        Input("🔍 搜尋通話紀錄（人名、群組）".tr, query) { query = it }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperPill("全部".tr, filter == "all", small = true) { filter = "all" }
            PaperPill("📞 " + "未接".tr, filter == "missed", small = true) { filter = "missed" }
            PaperPill("已接".tr, filter == "in", small = true) { filter = "in" }
            PaperPill("撥出".tr, filter == "out", small = true) { filter = "out" }
        }
        if (shown.isEmpty()) {
            Column(Modifier.fillMaxWidth().clip(Paper.round(16.dp)).background(Paper.card, Paper.round(16.dp))
                .border(1.dp, Paper.line, Paper.round(16.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label(if (entries.isEmpty()) "還沒有通話紀錄".tr else "沒有符合的通話紀錄".tr, 15.5f, Paper.navy, 800)
                Label("換個名字搜尋，或切回「全部」看看。".tr, 13.5f, Paper.muted, 500)
            }
        }
        shown.groupBy { Instant.ofEpochMilli(it.at).atZone(ZoneId.systemDefault()).toLocalDate() }
            .entries.sortedByDescending { it.key }.forEach { (_, list) ->
                Label(dayLabelOf(list.first().at), 13f, Paper.navy, 900, modifier = Modifier.padding(top = 4.dp))
                Column(Modifier.fillMaxWidth().clip(Paper.round(18.dp)).background(Paper.card, Paper.round(18.dp))
                    .border(1.dp, Paper.line, Paper.round(18.dp))) {
                    list.forEachIndexed { i, e ->
                        if (i > 0) Hairline()
                        Row(Modifier.fillMaxWidth().testTag("callLogRow").padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(40.dp).background(Paper.inset, CircleShape).border(1.dp, Paper.line, CircleShape),
                                contentAlignment = Alignment.Center) {
                                Label(e.name.trim().take(1).ifBlank { "#" }, 16f, Paper.navy, 900, literal = true)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f).touch("callLogOpen:" + e.id) {
                                open(if (e.isGroup && e.gid != null) "accgroupchat/" + e.gid else "acctdm/" + (e.peer ?: ""))
                            }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Label(e.name, 15.5f, Paper.navy, 900, 21f, literal = true, maxLines = 1)
                                    CallLogTag(e)
                                }
                                Label(callDirLine(e), 12.5f,
                                    if (e.isMissed) Paper.red else if (e.isOut) Paper.blue else Paper.green, 700, 18f, literal = true, maxLines = 2)
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Label(clockOf(e.at), 11.5f, if (e.isMissed) Paper.red else Paper.muted, 700, 16f, literal = true)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.size(34.dp).clip(CircleShape).background(Paper.card, CircleShape)
                                        .border(1.dp, Paper.line, CircleShape)
                                        .touch("callLogCall:" + e.id) { redialCallLog(context, e, "calllog"); if (e.isMissed) AccountCallLog.markReturned(peer = e.peer, gid = e.gid) },
                                        contentAlignment = Alignment.Center) {
                                        Label(if (e.video) "🎥" else "📞", 14f, Paper.navy, 700, literal = true)
                                    }
                                    Box(Modifier.size(34.dp).clip(CircleShape).background(Paper.card, CircleShape)
                                        .border(1.dp, Paper.line, CircleShape)
                                        .touch("callLogThread:" + e.id) {
                                            open(if (e.isGroup && e.gid != null) "accgroupchat/" + e.gid else "acctdm/" + (e.peer ?: ""))
                                        }, contentAlignment = Alignment.Center) {
                                        Label("💬", 14f, Paper.navy, 700, literal = true)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        Column(Modifier.fillMaxWidth().clip(Paper.round(16.dp)).background(Paper.inset, Paper.round(16.dp))
            .padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Label("紀錄留多久、誰看得到".tr, 14f, Paper.navy, 900)
            Label("通話紀錄跟對話一起保存，捲回去查得到每一通的時間與通話多久；群組通話只顯示誰發起、幾人參加，不公開誰沒接。通話重點整理存進「記錄 › 通話翻譯」，逐字稿要不要保存，在翻譯設定裡自己決定。".tr,
                12.5f, Paper.muted, 500, 20f)
        }
        H(8f)
    }
}


/** 建議欄的「未接來電，要回撥嗎？」卡（照預覽 suggestMissedCard）：只提醒一次、不連環催；
 *  回撥或按稍後提醒，這張卡就處理完。 */
@Composable internal fun MissedCallSuggestCard(open: (String) -> Unit) {
    val context = LocalContext.current
    val entries by AccountCallLog.entries.collectAsState()
    var tick by remember { mutableStateOf(0) }
    val reminded = remember(tick, entries) { AccountCallLog.remindedIds(context) }
    val e = entries.firstOrNull { it.isMissed && !it.returned && it.id !in reminded } ?: return
    val shape = Paper.round(18.dp)
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag("missedSuggestCard").clip(shape)
        .background(Paper.card, shape).border(1.5.dp, Paper.redFrame, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            val tagShape = Paper.pill
            Box(Modifier.background(Paper.card, tagShape).border(1.dp, Paper.redFrame, tagShape).padding(horizontal = 9.dp, vertical = 2.dp)) {
                Label("要你確認 · 📞 未接來電".tr, 12f, Paper.red, 900)
            }
            Label(dayLabelOf(e.at) + " " + clockOf(e.at), 12.5f, Paper.muted, 500, literal = true)
        }
        Label("{0}打給你沒接到，要回撥嗎？".trf(e.name), 18f, Paper.navy, 900, 26f)
        Label("{0}來電響了 {1} 秒。未接來電顯示在對話頁最上面，也留在你跟{2}的對話串裡。".trf(
            if (e.video) "視訊".tr else "語音".tr, e.ringSec, e.name), 14f, Paper.second, 500, 23f)
        Label("為什麼提醒你：家人來電沒接到，大D 只提醒一次，不連環催；回撥或按稍後，這張卡就處理完。來源：通話紀錄。".tr,
            13f, Paper.muted, 500, 21f)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f).heightIn(min = 46.dp).background(Paper.red, Paper.round(12.dp))
                .touch("missedSuggestCall") {
                    AccountCallLog.markReturned(peer = e.peer, gid = e.gid)
                    AccountCallLog.markReminded(context, e.id)
                    redialCallLog(context, e, "suggest")
                }.padding(12.dp), contentAlignment = Alignment.Center) {
                Label((if (e.video) "🎥 " else "📞 ") + "回撥{0}".trf(e.name), 14f, Paper.card, 900, literal = true)
            }
            Box(Modifier.weight(1f).heightIn(min = 46.dp).background(Paper.ground, Paper.round(12.dp))
                .border(1.dp, Paper.darkLine, Paper.round(12.dp)).touch("missedSuggestLog") { open("calllog") }
                .padding(12.dp), contentAlignment = Alignment.Center) {
                Label("看通話紀錄".tr, 14f, Paper.navy, 900)
            }
            Box(Modifier.weight(1f).heightIn(min = 46.dp).background(Paper.ground, Paper.round(12.dp))
                .border(1.dp, Paper.darkLine, Paper.round(12.dp)).touch("missedSuggestLater") {
                    AccountCallLog.markReminded(context, e.id); tick++
                }.padding(12.dp), contentAlignment = Alignment.Center) {
                Label("稍後提醒".tr, 14f, Paper.navy, 900)
            }
        }
    }
}
