package com.example.wristai.wear

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/*
 * 手錶左右滑的另外兩頁（錄音、記錄）改成跟手錶版大D 八畫面同一套樣子（使用者 2026-12-14：「右邊兩頁是舊的」）：
 * 深藍底、金框膠囊鈕、同一套字級（長輩大字一起變大），內容超出圓錶就上下捲（手指拖或轉錶冠）。功能照舊。
 */

/** 一頁的外框：跟八畫面一樣的底色、字級、內距；[active]＝現在在這頁（錶冠才轉得到）。 */
@Composable
internal fun WuiPage(tag: String, active: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val digest by WatchV2.digest.collectAsState()
    val width = LocalConfiguration.current.screenWidthDp.dp
    val size = remember(width, digest?.big) { WuiSize(width, digest?.big == true) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(active) { if (active) runCatching { focus.requestFocus() } }
    CompositionLocalProvider(LocalWui provides size) {
        val w = size
        Box(Modifier.fillMaxSize().testTag(tag).clip(CircleShape)
            .drawBehind {
                scale(1f, .9f / 1.25f, pivot = Offset(this.size.width / 2, 0f)) {
                    drawRect(Brush.radialGradient(0f to Wui.Navy2, .72f to Wui.Navy, center = Offset(this.size.width / 2, 0f),
                        radius = this.size.width * 1.25f), size = this.size.copy(height = this.size.height * 1.25f / .9f))
                }
            }
            .onRotaryScrollEvent { e -> scope.launch { scroll.scrollBy(e.verticalScrollPixels) }; true }
            .focusRequester(focus).focusable()
            .padding(top = w.cqw * 14.5f, start = w.cqw * 12.5f, end = w.cqw * 12.5f)) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                content()
                Spacer(Modifier.height(w.cqw * 26))                                                    // 捲到底時最後一顆按鈕能移到圓錶看得到的地方
            }
        }
    }
}

private fun now() = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))

/** 錄音頁：辨識語言、手錶錄音、說飲食、手機錄音；下面一行狀態。 */
@Composable
internal fun WuiRecordPage(
    active: Boolean, recorder: RecorderStatus, phoneStatus: String?, sending: Boolean, food: WatchState.FoodToday?,
    lang: WatchState.Lang, onLang: () -> Unit, onRecord: () -> Unit, onFood: () -> Unit, onPhone: () -> Unit,
) = WuiPage("page:record", active) {
    val today = food?.takeIf { it.day == WatchState.todayStart() }
    val goal = (food?.goal ?: 2000).coerceAtLeast(1)
    Top(now(), "🎙 " + "錄音".tr)
    Title("錄音與飲食".tr, center = true)
    BtnCol {
        Btn("開始錄音".tr, BtnKind.PRIMARY, "rec:watch", Modifier.fillMaxWidth(), enabled = !sending,
            small = "手錶收音，錄完傳到手機整理".tr, icon = "⏺", start = true, onClick = onRecord)
        Btn("記飲食".tr, BtnKind.GREEN, "rec:food", Modifier.fillMaxWidth(), enabled = !sending,
            small = if (today != null) "今天 {0}／{1} 大卡".trf(today.kcal, goal) else "說吃了什麼就記".tr, icon = "🍜", start = true, onClick = onFood)
        Btn("手機錄音".tr, tag = "rec:phone", modifier = Modifier.fillMaxWidth(), enabled = !sending,
            small = "開會、長時間用手機收音".tr, icon = "📱", start = true, onClick = onPhone)
        Btn("辨識語言：{0}".trf(lang.label), tag = "rec:lang", modifier = Modifier.fillMaxWidth(), enabled = !sending,
            small = "點一下換".tr, icon = "🌐", start = true, onClick = onLang)
    }
    val (msg, color) = when (recorder) {
        is RecorderStatus.Sending -> "正在傳送到手機…".tr to Wui.Cream
        is RecorderStatus.Sent -> (phoneStatus ?: "✓ 已傳送到手機".tr) to Wui.GreenText
        is RecorderStatus.Failed -> recorder.message to Wui.Cream
        else -> (phoneStatus ?: "點「開始錄音」，說完再點一次".tr) to Wui.Sub
    }
    T(msg, .84f, color, line = 1.5f, align = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = w().cqw * 3.4f).testTag("rec:status"))
}

@Composable private fun w() = LocalWui.current

private fun kindIcon(kind: String) = when (kind) { "food" -> "🍜"; "phone" -> "📱"; "call" -> "📞"; "import" -> "📥"; else -> "⌚" }

/** 記錄頁：搜尋、月份、類別，最近的錄音與飲食記錄（手機整理好的報告），點進去看內容。 */
@Composable
internal fun WuiReportsPage(
    active: Boolean, pending: Int, query: ListQuery, result: WatchState.ListResult?, loading: Boolean, monthMode: Boolean,
    onSearch: () -> Unit, onToggleMonths: () -> Unit, onKind: (String) -> Unit, onPickMonth: (String) -> Unit,
    onClear: () -> Unit, onMore: () -> Unit, onOpen: (String) -> Unit, onResend: () -> Unit,
) = WuiPage("page:reports", active) {
    val items = result?.items ?: emptyList()
    val groups = remember(items) { items.groupBy { dayLabel(it.recordedAt) }.toList() }
    Top(now(), "📋 " + "記錄".tr)
    Title("最近記錄".tr, center = true)
    BtnRow {
        Btn("🔍 " + "搜尋".tr, if (query.q.isNotEmpty()) BtnKind.PRIMARY else BtnKind.PLAIN, "rep:search", Modifier.weight(1f), onClick = onSearch)
        Btn("📅 " + "月份".tr, if (monthMode || query.month.isNotEmpty()) BtnKind.PRIMARY else BtnKind.PLAIN, "rep:months", Modifier.weight(1f), onClick = onToggleMonths)
    }
    BtnRow {
        for ((k, label) in listOf("all" to "全部".tr, "rec" to "錄音".tr, "food" to "飲食".tr))
            Btn(label, if (query.kind == k) BtnKind.PRIMARY else BtnKind.PLAIN, "rep:kind:$k", Modifier.weight(1f)) { onKind(k) }
    }
    if (query.filtered) BtnCol {
        Btn(listOfNotNull(query.q.takeIf { it.isNotEmpty() }?.let { "「{0}」".trf(it) }, query.month.takeIf { it.isNotEmpty() }?.let(::monthLabel)).joinToString(" · "),
            tag = "rep:clear", modifier = Modifier.fillMaxWidth(), icon = "✕", start = true,
            small = if (result != null) "共 {0} 筆 · 點此清除".trf(result.total) else "點此清除".tr, onClick = onClear)
    }
    if (pending > 0 && !query.filtered && !monthMode) BtnCol {
        Btn("重送 {0} 段".trf(pending), tag = "rep:resend", modifier = Modifier.fillMaxWidth(), icon = "🔄", start = true,
            small = "手機連上後送出".tr, onClick = onResend)
    }
    if (monthMode) {
        val months = result?.months ?: emptyList()
        if (months.isEmpty()) Sub(if (loading) "正在從手機取得…".tr else "沒有資料".tr, center = true)
        BtnCol {
            for ((ym, count) in months)
                Btn(monthLabel(ym), tag = "rep:m:$ym", modifier = Modifier.fillMaxWidth(), icon = "📅", start = true, small = "{0} 筆".trf(count)) { onPickMonth(ym) }
        }
    } else {
        if (items.isEmpty()) Sub(when {
            loading -> "正在從手機取得…".tr
            query.filtered || query.kind != "all" -> "找不到符合的報告".tr
            else -> "還沒有錄音。\n錄完後，手機整理好的報告會列在這裡。".tr
        }, center = true, tag = "rep:empty")
        for ((day, list) in groups) {
            Kicker(day)
            BtnCol {
                for (e in list) {
                    val ready = e.status == "DONE"
                    val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.TAIWAN).format(java.util.Date(e.recordedAt))
                    Btn(e.title, tag = "rep:item:${e.id}", modifier = Modifier.fillMaxWidth(), icon = kindIcon(e.kind), start = true,
                        small = time + durationText(e.durationSec) + (if (e.lang.isNotEmpty()) " · ${e.lang}" else "") + if (ready) "" else " · ${e.status}") { onOpen(e.id) }
                }
            }
        }
        if (result != null && items.size < result.total) BtnCol {
            Btn(if (loading) "載入中…".tr else "顯示更多（還有 {0} 筆）".trf(result.total - items.size), tag = "rep:more",
                modifier = Modifier.fillMaxWidth(), enabled = !loading, onClick = onMore)
        }
    }
}
