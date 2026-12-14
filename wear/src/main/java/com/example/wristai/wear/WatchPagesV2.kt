package com.example.wristai.wear

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.input.pointer.pointerInput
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

/* ---------- 記錄內容、選辨識語言、錄音中（使用者 2026-12-14：「一起換」） ---------- */

/** 記錄內容：跟手機要完整報告，先顯示存檔；左右滑或返回鍵回到清單。 */
@Composable
internal fun WuiDetailPage(id: String, summary: com.example.voiceai.shared.MeetingSummary?, entry: WatchState.Entry?, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val details by WatchState.details.collectAsState()
    val d = details[id]
    var waiting by androidx.compose.runtime.remember(id) { androidx.compose.runtime.mutableStateOf(true) }
    var error by androidx.compose.runtime.remember(id) { androidx.compose.runtime.mutableStateOf<String?>(null) }
    var attempt by androidx.compose.runtime.remember(id) { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(id, attempt) {
        WatchState.loadDetail(context, id)
        waiting = true; error = null
        val before = WatchState.details.value[id]
        runCatching { PhoneLink.requestDetail(context, id) }.onFailure { error = "找不到手機，先顯示存下來的內容".tr }
        for (i in 0 until 40) { if (error != null || WatchState.details.value[id] !== before) break; kotlinx.coroutines.delay(200) }   // 最多等 8 秒
        waiting = false
    }
    androidx.activity.compose.BackHandler(onBack = onBack)
    val blocks = remember(d?.markdown) { d?.markdown?.let(::reportBlocks) ?: emptyList() }
    val swipe = with(androidx.compose.ui.platform.LocalDensity.current) { 56.dp.toPx() }
    var dragX by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxSize().pointerInputHorizontalBack(swipe, { dragX = 0f }, { dragX += it }) { if (kotlin.math.abs(dragX) > swipe) onBack() }) {
        WuiPage("page:detail", true) {
            Top(now(), "📋 " + "記錄內容".tr)
            Title(d?.title?.takeIf { it.isNotBlank() } ?: summary?.title ?: entry?.title ?: "錄音明細".tr, center = true, tag = "detail:title")
            val recAt = d?.createdAt?.takeIf { it > 0 } ?: summary?.recordedAt?.takeIf { it > 0 } ?: entry?.recordedAt
            val dur = d?.durationSec?.takeIf { it > 0 } ?: summary?.durationSec?.takeIf { it > 0 } ?: entry?.durationSec ?: 0.0
            if (recAt != null) {
                val end = recAt + (dur * 1000).toLong()
                val sameDay = stamp(recAt).substringBefore(' ') == stamp(end).substringBefore(' ')
                Sub("錄音 ".tr + stamp(recAt, seconds = true) + " –" + (if (sameDay) "" else " " + stamp(end).substringBefore(' ')) +
                    " " + java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.TAIWAN).format(java.util.Date(end)), center = true)
            }
            listOfNotNull(durationText(dur).removePrefix(" · ").takeIf { it.isNotEmpty() }?.let { "長度 {0}".trf(it) },
                summary?.createdAt?.let { "報告 ".tr + stamp(it) }).joinToString(" · ").takeIf { it.isNotEmpty() }?.let { Sub(it, center = true, opt = true) }
            d?.lang?.takeIf { it.isNotEmpty() }?.let { Sub("語言 {0}".trf(it), center = true) }
            d?.geo?.let { g -> Sub("📍 " + (g.place ?: "%.4f, %.4f".format(g.lat, g.lon)), center = true) }
            when {
                d == null || d.status == "找不到" -> {
                    val (msg, color) = when {
                        d?.status == "找不到" -> "手機上已經沒有這筆錄音".tr to Wui.Cream
                        waiting && error == null -> "正在從手機取得明細…".tr to Wui.Sub
                        else -> (error ?: "手機沒有回應".tr) to Wui.Cream
                    }
                    T(msg, .84f, color, line = 1.5f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = w().cqw * 3).testTag("detail:status"))
                    summary?.let { s -> Panel { T(s.summary, .9f, line = 1.55f) } }
                }
                d.status != "DONE" -> T(if (d.status.contains("錄音機")) "已存到手機的三星錄音機，\n可在手機用 Galaxy AI 整理".tr else "手機還在整理：{0}".trf(d.status),
                    .84f, Wui.Cream, line = 1.5f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = w().cqw * 3).testTag("detail:status"))
                else -> {
                    if (d.ai.isNotEmpty()) Sub("AI：".tr + d.ai, center = true, opt = true)
                    if (d.note.isNotEmpty()) T(d.note, .8f, Wui.Cream, line = 1.45f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    for (b in blocks) when (b) {
                        is Block.Header -> Kicker(b.text)
                        is Block.Para -> T(b.text, .9f, line = 1.55f, modifier = Modifier.fillMaxWidth().padding(top = w().cqw * 1.6f))
                        is Block.Bullet -> T("• " + b.text, .9f, line = 1.55f, modifier = Modifier.fillMaxWidth().padding(top = w().cqw * 1.2f))
                        is Block.Row -> Panel {
                            T(b.head, .9f, weight = 900, line = 1.4f)
                            for (r in b.rest) T(r, .8f, Wui.Sub, line = 1.45f)
                        }
                    }
                }
            }
            if (!waiting && (d == null || error != null)) BtnCol {
                Btn("重新取得".tr, tag = "detail:retry", modifier = Modifier.fillMaxWidth(), icon = "🔄") { attempt++ }
            }
        }
    }
}

/** 左右滑回上一頁（直向捲動不受影響：橫向位移超過門檻才算）。 */
private fun Modifier.pointerInputHorizontalBack(threshold: Float, start: () -> Unit, drag: (Float) -> Unit, end: () -> Unit) =
    pointerInput(Unit) {
        detectHorizontalDragGestures(onDragStart = { start() }, onDragEnd = end) { change, amount -> drag(amount); change.consume() }
    }

/** 選辨識語言（跟手機同一個設定）：國語／台語選了就回去；客語留在這頁再選腔調。 */
@Composable
internal fun WuiLangPage(cur: WatchState.Lang, onPick: (WatchState.Lang, Boolean) -> Unit, onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    val hints = mapOf("zh" to "最快".tr, "nan" to "有台語就選這個，比較慢".tr, "hak" to "數位部 Taiwan Tongues".tr)
    WuiPage("page:lang", true) {
        Top(now(), "🌐 " + "辨識語言".tr)
        Title("用哪種語言錄？".tr, center = true)
        BtnCol {
            for ((code, name) in com.example.voiceai.shared.SpeechLangs.LANGS) {
                val on = cur.lang == code
                Btn((if (on) "✓ " else "") + name, if (on) BtnKind.PRIMARY else BtnKind.PLAIN, "lang:$code", Modifier.fillMaxWidth(),
                    small = hints[code], start = true) { onPick(WatchState.Lang(code, if (code == "hak") cur.dialect ?: "sixian" else null), code != "hak") }
            }
        }
        if (cur.lang == "hak") {
            Kicker("客語腔調".tr)
            BtnCol {
                for ((code, name) in com.example.voiceai.shared.SpeechLangs.DIALECTS) {
                    val on = (cur.dialect ?: "sixian") == code
                    Btn((if (on) "✓ " else "") + name + "腔".tr, if (on) BtnKind.PRIMARY else BtnKind.PLAIN, "dialect:$code", Modifier.fillMaxWidth(), start = true) {
                        onPick(WatchState.Lang("hak", code), true)
                    }
                }
            }
        }
        Sub("手機的語言也會一起改".tr, center = true)
    }
}

/** 錄音中：紅點＋在錄什麼、大計時、音量條、停止鈕、下面一行同步／即時翻譯。不能滑走。 */
@Composable
internal fun WuiRecordingPage(recorder: RecorderStatus, phoneRec: Long?, phoneStatus: String?, lang: WatchState.Lang, onStop: () -> Unit) {
    val r = recorder as? RecorderStatus.Recording
    val since = phoneRec ?: r?.startedAt ?: System.currentTimeMillis()
    var nowMs by androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) { while (true) { nowMs = System.currentTimeMillis(); kotlinx.coroutines.delay(250) } }
    val sec = ((nowMs - since) / 1000).coerceAtLeast(0)
    val blink = (nowMs / 700) % 2 == 0L
    WuiPage("page:recording", true) {
        Top(now(), "● " + when { phoneRec != null -> "手機錄音中".tr; r?.food == true -> "飲食記錄中".tr; else -> "錄音中 · ".tr + lang.label })
        T(if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) else "%02d:%02d".format(sec / 60, sec % 60),
            if (sec >= 3600) 2.8f else 3.4f, weight = 800, line = 1.1f, align = TextAlign.Center, num = true,
            modifier = Modifier.fillMaxWidth().padding(top = w().cqw * 2).testTag("rec:timer"))
        Box(Modifier.fillMaxWidth().padding(top = w().cqw * 1), contentAlignment = androidx.compose.ui.Alignment.Center) {
            Box(Modifier.size(w().cqw * 3).background(Wui.Red.copy(alpha = if (blink) 1f else .35f), CircleShape))
        }
        val level by com.example.voiceai.shared.AudioLevel.state.collectAsState()
        if (phoneRec == null) Box(Modifier.fillMaxWidth().padding(top = w().cqw * 2), contentAlignment = androidx.compose.ui.Alignment.Center) { WatchLevel(level) }
        BtnCol { Btn("停止".tr, BtnKind.RED, "rec:stop", Modifier.fillMaxWidth(), icon = "■", onClick = onStop) }
        val caption by WatchState.caption.collectAsState()
        val hint = when {
            phoneRec != null && caption != null -> caption!!
            phoneRec != null -> phoneStatus ?: "點「停止」結束手機錄音".tr
            level.loud -> "聲音太大，離遠一點".tr
            level.quiet -> "幾乎沒聲音，靠近一點".tr
            r?.food == true -> "說完按停止".tr
            r != null && r.waiting > 0 -> "{0} 段待傳".trf(r.waiting)
            r != null && r.synced > 0 -> "已同步 {0} 段".trf(r.synced)
            else -> "每 5 分鐘同步到手機".tr
        }
        val warn = (phoneRec == null && level.loud) || (r != null && r.waiting > 0 && !r.food)
        T(hint, .84f, if (warn) Wui.Cream else Wui.Sub, line = 1.5f, align = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = w().cqw * 3).testTag("rec:hint"))
    }
}

/**
 * 手機即時翻譯時的上下分割雙語（使用者 2026-12-14：「也換」）：上半原文倒過來（手腕轉向對面，對方看到正的），
 * 下半譯文給自己看；中間一條金線。點一下關掉，下一句翻好會再出現。
 */
@Composable
internal fun WuiSplitCaption(original: String, translated: String, onClose: () -> Unit) {
    val digest by WatchV2.digest.collectAsState()
    val width = LocalConfiguration.current.screenWidthDp.dp
    val size = remember(width, digest?.big) { WuiSize(width, digest?.big == true) }
    CompositionLocalProvider(LocalWui provides size) {
        val w = size
        Column(Modifier.fillMaxSize().testTag("page:split").clip(CircleShape)
            .drawBehind {
                scale(1f, .9f / 1.25f, pivot = Offset(this.size.width / 2, 0f)) {
                    drawRect(Brush.radialGradient(0f to Wui.Navy2, .72f to Wui.Navy, center = Offset(this.size.width / 2, 0f),
                        radius = this.size.width * 1.25f), size = this.size.copy(height = this.size.height * 1.25f / .9f))
                }
            }
            .clickableNoRipple(onClose)
            .padding(horizontal = w.cqw * 13, vertical = w.cqw * 10)) {
            Box(Modifier.weight(1f).fillMaxWidth().graphicsLayer { rotationZ = 180f }, contentAlignment = androidx.compose.ui.Alignment.Center) {
                T(original, 1.05f, Wui.Sub, 700, line = 1.4f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().testTag("split:original"))
            }
            Box(Modifier.fillMaxWidth().padding(vertical = w.cqw * 2).height(1.5.dp).background(Wui.GoldLine))
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                T(translated, 1.15f, weight = 900, line = 1.4f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().testTag("split:translated"))
            }
        }
    }
}
