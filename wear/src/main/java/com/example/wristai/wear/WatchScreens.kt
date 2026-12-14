package com.example.wristai.wear

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.scrollBy
import com.caverock.androidsvg.SVG
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.GolfSimulation
import com.example.voiceai.talkcore.HikeSimulation
import com.example.voiceai.talkcore.RideSimulation
import com.example.voiceai.talkcore.V2Vote
import com.example.voiceai.talkcore.V2Watch
import com.example.voiceai.talkcore.WatchAction
import com.example.voiceai.talkcore.WatchDigest
import com.example.voiceai.talkcore.WatchItem
import com.example.voiceai.talkcore.WatchKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * 手錶版大D 八畫面（藍鵲大D 手錶與車機編程包 index.html 的 .wui-*，Wear OS 圓錶）。
 * 尺寸照原稿：字以錶面寬的 4.7%（長輩大字 5.7%）為 1em，其他用錶面寬的百分比（cqw）；顏色、文字照原稿。
 * 照原稿的實體按鈕分工：錶冠轉動＝換畫面，返回（Wear 的錶冠按下是系統鍵，App 收到的是返回）＝回大D 首頁，側邊鍵長按＝平安回報。
 */

internal object Wui {
    val Navy = Color(0xFF141C2D)
    val Navy2 = Color(0xFF22304A)
    val Case = Color(0xFF0D1422)
    val Gold = Color(0xFFE8B33C)
    val Cream = Color(0xFFE8D9AE)
    val Mute = Color(0xFF8FA0BC)
    val Sub = Color(0xFFC9D2E4)
    val Line = Color(0xFF3A4A68)
    val Green = Color(0xFF2E9E6B)
    val GreenText = Color(0xFF9FD8B4)
    val Red = Color(0xFFC62F3B)
    val Azure = Color(0xFF17779E)
    val Brown = Color(0xFF5C4703)
    val Glass = Color.White.copy(alpha = .1f)
    val Glass9 = Color.White.copy(alpha = .09f)
    val GoldLine = Gold.copy(alpha = .75f)
    val GoldLine8 = Gold.copy(alpha = .8f)
    /** 原稿數字用 Barlow Semi Condensed；手錶上沒有這個字型時用系統窄體粗字。 */
    val Num = FontFamily.SansSerif
    val Order = listOf("face", "home", "suggest", "voice", "safety", "activity", "meet", "call")
}

/** 尺寸：cqw＝錶面寬的 1%，em＝字級基準。 */
internal class WuiSize(val width: Dp, val big: Boolean) {
    val cqw = width / 100
    // 使用者 2026-12-14：字太小 → 一般 .047→.056、長輩大字 .057→.066（約大兩成）
    val base: Float = width.value * (if (big) .066f else .056f)
    fun em(x: Float): TextUnit = (base * x).sp
    fun emDp(x: Float): Dp = (base * x).dp
}
internal val LocalWui = staticCompositionLocalOf { WuiSize(240.dp, false) }

@Composable internal fun T(text: String, size: Float, color: Color = Color.White, weight: Int = 400, line: Float = 1.65f,   // 原稿 body line-height 1.65
                          spacing: Float = 0f, align: TextAlign = TextAlign.Start, num: Boolean = false, modifier: Modifier = Modifier) {
    val w = LocalWui.current
    BasicText(text, modifier, style = TextStyle(color = color, fontSize = w.em(size), fontWeight = FontWeight(weight),
        lineHeight = w.em(size * line), letterSpacing = spacing.em, textAlign = align,
        fontFamily = if (num) Wui.Num else FontFamily.Default))
}

/** 上方一列：圓錶置中，左（米金）右（灰藍）。 */
@Composable internal fun Top(left: String, right: String) {
    val w = LocalWui.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(w.cqw * 4, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        T(left, .8f, Wui.Cream, 900, spacing = .06f); T(right, .8f, Wui.Mute, 900)
    }
}
@Composable internal fun Kicker(text: String, tag: String = "") {
    val w = LocalWui.current
    T(text, .8f, Wui.Cream, 900, spacing = .1f, modifier = Modifier.padding(top = w.emDp(.8f * .9f)).then(if (tag.isEmpty()) Modifier else Modifier.testTag(tag)))
}
@Composable internal fun Title(text: String, center: Boolean = false, tag: String = "") {
    val w = LocalWui.current
    T(text, 1.32f, weight = 900, line = 1.35f, align = if (center) TextAlign.Center else TextAlign.Start,
        modifier = Modifier.fillMaxWidth().padding(top = w.emDp(1.32f * .15f)).then(if (tag.isEmpty()) Modifier else Modifier.testTag(tag)))
}
@Composable internal fun Sub(text: String, center: Boolean = false, opt: Boolean = false, tag: String = "") {
    val w = LocalWui.current
    if (opt && w.big) return                                                            // 長輩大字：藏次要資訊（.wui-opt）
    T(text, .84f, Wui.Sub, line = 1.5f, align = if (center) TextAlign.Center else TextAlign.Start,
        modifier = Modifier.fillMaxWidth().padding(top = w.emDp(.84f * .3f)).then(if (tag.isEmpty()) Modifier else Modifier.testTag(tag)))
}

internal enum class BtnKind { PLAIN, PRIMARY, GREEN, RED }

/** .wui-btn：膠囊、金框；primary 金底深藍字、green 平安綠、red 結束。 */
@Composable internal fun Btn(label: String, kind: BtnKind = BtnKind.PLAIN, tag: String = label, modifier: Modifier = Modifier,
                            enabled: Boolean = true, small: String? = null, icon: String? = null, badge: Int? = null,
                            start: Boolean = false, onClick: () -> Unit) {
    val w = LocalWui.current
    val (bg, line, fg) = when (kind) {
        BtnKind.PRIMARY -> Triple(Wui.Gold, Wui.Gold, Wui.Navy)
        BtnKind.GREEN -> Triple(Wui.Green, Wui.Green, Color.White)
        BtnKind.RED -> Triple(Wui.Red, Wui.Red, Color.White)
        BtnKind.PLAIN -> Triple(Wui.Glass, Wui.GoldLine, Color.White)
    }
    Row(modifier.testTag(tag).heightIn(min = w.emDp(.96f * 2.9f)).clip(CircleShape).background(bg, CircleShape)
        .border(1.5.dp, line, CircleShape).then(if (enabled) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.semantics { disabled(); role = Role.Button })
        .padding(horizontal = w.emDp(.96f * .9f), vertical = w.emDp(.96f * .62f)),
        horizontalArrangement = Arrangement.spacedBy(w.emDp(.96f * .45f), if (start) Alignment.Start else Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        val alpha = if (enabled) 1f else .55f
        icon?.let { T(it, .96f * 1.15f) }
        Column(Modifier.then(if (start) Modifier.weight(1f) else Modifier)) {
            T(label, .96f, fg.copy(alpha = alpha), 900, line = 1.3f, align = if (start) TextAlign.Start else TextAlign.Center,
                modifier = if (start) Modifier else Modifier.fillMaxWidth())
            small?.let { T(it, .96f * .74f, (if (kind == BtnKind.PRIMARY) Wui.Brown else Wui.Sub).copy(alpha = alpha), 700, line = 1.3f) }
        }
        badge?.takeIf { it > 0 }?.let { Count(it, w.cqw * 7.5f, .96f * .92f, "homeBadge") }
    }
}
@Composable internal fun Count(n: Int, size: Dp, font: Float, tag: String) {
    val w = LocalWui.current
    Box(Modifier.testTag(tag).semantics(mergeDescendants = true) {}.heightIn(min = size).widthIn(min = size).background(Wui.Red, CircleShape).padding(horizontal = w.cqw * 2),
        contentAlignment = Alignment.Center) { T("$n", font, weight = 900, line = 1f) }
}
@Composable internal fun BtnRow(content: @Composable RowScope.() -> Unit) {
    val w = LocalWui.current
    Row(Modifier.fillMaxWidth().padding(top = w.cqw * 3), horizontalArrangement = Arrangement.spacedBy(w.cqw * 2.6f), content = content)
}
@Composable internal fun BtnCol(content: @Composable ColumnScope.() -> Unit) {
    val w = LocalWui.current
    Column(Modifier.fillMaxWidth().padding(top = w.cqw * 3), verticalArrangement = Arrangement.spacedBy(w.cqw * 2.6f), content = content)
}
/** 卡片框（.wui-focus／.wui-transcript／.wui-translate）。 */
@Composable internal fun Panel(tag: String = "", content: @Composable ColumnScope.() -> Unit) {
    val w = LocalWui.current
    val shape = RoundedCornerShape(w.cqw * 5)
    Column(Modifier.fillMaxWidth().padding(top = w.cqw * 3.4f).then(if (tag.isEmpty()) Modifier else Modifier.testTag(tag).semantics(mergeDescendants = true) {})
        .background(Wui.Glass9, shape).border(1.5.dp, Wui.Line, shape).padding(horizontal = w.cqw * 4, vertical = w.cqw * 3.4f), content = content)
}

/** 原稿 dd-mine 藍鵲圖示（錶面小元件）。 */
@Composable private fun Mine(size: Dp) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bmp = remember(px) {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        context.resources.openRawResource(R.raw.wui_mine).use { SVG.getFromInputStream(it) }.apply {
            documentWidth = px.toFloat(); documentHeight = px.toFloat()
        }.renderToCanvas(android.graphics.Canvas(out))
        out.asImageBitmap()
    }
    Image(bmp, null, Modifier.size(size))
}

private val week = listOf("週一", "週二", "週三", "週四", "週五", "週六", "週日")
private fun weekOf(d: LocalDate) = week[d.dayOfWeek.value - 1].tr
private fun dayShort(day: Long) = LocalDate.ofEpochDay(day).let { "${it.monthValue}/${it.dayOfMonth} ${weekOf(it)}" }
private fun clock(now: LocalTime) = now.format(DateTimeFormatter.ofPattern("HH:mm"))

/** 畫面狀態：目前哪一畫面、短暫的狀態字（原稿 .wui-status）。 */
internal class WuiState(start: String) {
    var screen by mutableStateOf(start)
    var status by mutableStateOf<String?>(null)
    var statusAt by mutableLongStateOf(0L)
    fun say(msg: String) { status = msg; statusAt = System.currentTimeMillis() }
    fun go(id: String) { screen = id }
    fun step(delta: Int, order: List<String>) {
        val i = order.indexOf(screen).coerceAtLeast(0)
        screen = order[(i + delta + order.size) % order.size]
    }
}

/**
 * 八畫面的外框：圓形錶面背景（原稿 .wui-screen 的放射漸層）、圓錶內距、錶冠／上下滑換畫面。
 * [order] 只放有資料的畫面（沒有下一件事就沒有集合提醒、沒有家人就沒有家人來電）。
 */
@Composable
internal fun WatchScreens(state: WuiState = remember { WuiState("face") }, onRecordFood: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val digest by WatchV2.digest.collectAsState()
    val sent by WatchV2.sent.collectAsState()
    val dismissed by WatchV2.dismissed.collectAsState()
    val width = LocalConfiguration.current.screenWidthDp.dp
    val size = remember(width, digest?.big) { WuiSize(width, digest?.big == true) }
    val order = remember(digest) {
        Wui.Order.filter { it != "meet" || digest?.next != null }.filter { it != "call" || digest?.family?.isNotEmpty() == true }
    }
    val focus = remember { FocusRequester() }
    var spin by remember { mutableFloatStateOf(0f) }
    // 字放大後內容會超出圓錶：手指上下拖捲動；錶冠先捲內容，捲到底（頂）再換畫面（使用者 2026-12-14：字太小）
    val scroll = androidx.compose.foundation.rememberScrollState()
    LaunchedEffect(state.screen) { scroll.scrollTo(0) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    androidx.activity.compose.BackHandler(enabled = state.screen != "home" && state.screen != "face") { state.go("home") }
    LaunchedEffect(state.statusAt) { if (state.status != null) { delay(3200); state.status = null } }
    fun act(item: WatchItem?, action: WatchAction, done: String) {
        state.say(done)
        scope.launch { WatchV2.act(context, item?.id ?: action.toString(), action) }
    }
    CompositionLocalProvider(LocalWui provides size) {
        val w = size
        Box(Modifier.fillMaxSize().testTag("wui").clip(CircleShape)
            .drawBehind {
                // radial-gradient(125% 90% at 50% 0%, #22304A 0%, #141C2D 72%)：橢圓用縮放畫
                scale(1f, .9f / 1.25f, pivot = Offset(this.size.width / 2, 0f)) {
                    drawRect(Brush.radialGradient(0f to Wui.Navy2, .72f to Wui.Navy, center = Offset(this.size.width / 2, 0f),
                        radius = this.size.width * 1.25f), size = this.size.copy(height = this.size.height * 1.25f / .9f))
                }
            }
            .onRotaryScrollEvent { e ->
                val dy = e.verticalScrollPixels
                if ((dy > 0 && scroll.canScrollForward) || (dy < 0 && scroll.canScrollBackward)) { scope.launch { scroll.scrollBy(dy) }; spin = 0f }
                else { spin += dy; if (abs(spin) > 60) { state.step(if (spin > 0) 1 else -1, order); spin = 0f } }
                true
            }
            .onKeyEvent { e ->                                                                       // 側邊鍵（stem）長按：平安回報
                val stem = e.nativeKeyEvent.keyCode in listOf(android.view.KeyEvent.KEYCODE_STEM_1, android.view.KeyEvent.KEYCODE_STEM_2, android.view.KeyEvent.KEYCODE_STEM_3)
                if (stem && e.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN && e.nativeKeyEvent.isLongPress) { state.go("safety"); true } else false
            }
            .focusRequester(focus).focusable()
            .padding(top = w.cqw * 14.5f, start = w.cqw * 12.5f, end = w.cqw * 12.5f, bottom = w.cqw * 12f)) {
            // 原稿 .wui-scr：內容超出就被圓形螢幕切掉（overflow:hidden 在錶面圓，不在內距），露出的部分照樣按得到
            BoxWithConstraints(Modifier.fillMaxSize()) {
            val full = maxHeight
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Column(Modifier.fillMaxWidth().heightIn(min = full).testTag("scr:" + state.screen)) {
                val d = digest
                when (state.screen) {
                    "face" -> Face(d, sent, dismissed) { state.go("suggest") }
                    "home" -> Home(d, sent, dismissed, state::go)
                    "suggest" -> Suggest(d, sent, dismissed, ::act) { id -> WatchV2.dismiss(context, id); state.say("✓ 知道了".tr) }
                    "voice" -> Voice(state, onRecordFood)
                    "safety" -> Safety(d, sent, ::act)
                    "activity" -> Activity(state)
                    "meet" -> Meet(d, state)
                    "call" -> Call(d, state)
                }
            }
            Spacer(Modifier.height(w.cqw * 14))                                                      // 捲到底時最後一顆按鈕能移到圓錶看得到的地方
            }
            }
        }
        // 原稿的 .wui-status 是示範頁錶下方的說明字，不在錶面上；錶上只看畫面狀態（已回報、已到…）。
        // 這裡留給測試讀「按了之後發生什麼」（testTag wuiStatus，不畫出來）。
        state.status?.let { msg -> Box(Modifier.size(0.dp).testTag("wuiStatus").semantics(mergeDescendants = true) {}) { T(msg, .1f) } }
    }
}

/** 建議卡：要你按的（投票、確認出席）與重要提醒；平安另有畫面，不放這裡。 */
internal fun cards(d: WatchDigest?, sent: Set<String>, dismissed: Set<String>) =
    d?.items.orEmpty().filter { it.kind != WatchKind.SAFETY && !it.done && it.id !in dismissed }
internal fun pendingCards(d: WatchDigest?, sent: Set<String>, dismissed: Set<String>) =
    cards(d, sent, dismissed).count { it.id !in sent }

/* 1 · 錶面小元件 */
@Composable private fun ColumnScope.Face(d: WatchDigest?, sent: Set<String>, dismissed: Set<String>, open: () -> Unit) {
    val w = LocalWui.current
    val today = LocalDate.now()
    Top(weekOf(today), "藍鵲大D".tr)
    T(clock(LocalTime.now()), 3.5f, weight = 800, line = 1f, num = true, modifier = Modifier.padding(top = w.emDp(3.5f * .12f)).testTag("faceTime"))
    T("{0} 月 {1} 日".trf(today.monthValue, today.dayOfMonth), .9f, Wui.Sub, 700)
    val n = pendingCards(d, sent, dismissed)
    Row(Modifier.padding(top = w.cqw * 4).fillMaxWidth().testTag("comp").clip(CircleShape)
        .background(Wui.Gold.copy(alpha = .14f), CircleShape).border(1.5.dp, Wui.GoldLine8, CircleShape)
        .clickable(role = Role.Button, onClick = open).padding(horizontal = w.cqw * 4, vertical = w.cqw * 2.6f),
        horizontalArrangement = Arrangement.spacedBy(w.cqw * 3), verticalAlignment = Alignment.CenterVertically) {
        Mine(w.cqw * 11)
        Column(Modifier.weight(1f)) {
            // 原稿 .wui-comp span{.78em} 也套在包住標題的外層 span：標題 .78×.98、說明 .78×.78
            T("大D 待處理".tr, .78f * .98f, weight = 900, line = 1.3f)
            T("點進建議卡，一張一張來".tr, .78f * .78f, Wui.Sub, line = 1.65f)
        }
        Count(n, w.cqw * 8.5f, 1f, "compCount")
    }
    Spacer(Modifier.weight(1f))
    d?.next?.let { x ->
        Column(Modifier.padding(top = w.cqw * 3.4f).testTag("faceNext").semantics(mergeDescendants = true) {}) {
            T("下一件事".tr, .86f, Wui.Sub, line = 1.5f)
            // 原稿：「10:00 登山口停車場集合」「登山群 12 人 · 集合前 30 分輕震」；活動沒有幾點，先用日期
            T(dayShort(x.day) + " " + (if (x.place.isNotBlank()) "{0}集合".trf(x.place) else x.title), .86f, weight = 700, line = 1.5f)
            if (!w.big) T(listOfNotNull(x.groupName.takeIf { it.isNotBlank() }?.let { "{0} {1} 人".trf(it, x.members) }, "集合前 30 分輕震".tr)
                .joinToString(" · "), .86f, Wui.Sub, line = 1.5f)
        }
    }
}

/* 2 · 大D 首頁 */
@Composable private fun ColumnScope.Home(d: WatchDigest?, sent: Set<String>, dismissed: Set<String>, go: (String) -> Unit) {
    val w = LocalWui.current
    val now = LocalTime.now()
    Top(clock(now), "大D 首頁".tr)
    Kicker((if (now.hour < 11) "早安，{0}" else if (now.hour < 18) "午安，{0}" else "晚安，{0}").trf(d?.name ?: "Dylan"))
    d?.focus?.let { f ->
        val shape = RoundedCornerShape(w.cqw * 5)
        Column(Modifier.fillMaxWidth().padding(top = w.cqw * 3.4f).testTag("focus").semantics(mergeDescendants = true) {}.background(Wui.Glass9, shape)
            .border(1.5.dp, Wui.Line, shape).padding(horizontal = w.cqw * 4, vertical = w.cqw * 3.4f)) {
            T("☀ " + "今天焦點：{0}".trf(f.title), 1.02f, weight = 700, line = 1.4f)
            T(listOf(f.place, f.groupName).filter { it.isNotBlank() }.joinToString(" · "), .8f, Wui.Sub, line = 1.5f)
        }
    }
    BtnCol {
        Btn("說話記錄".tr, BtnKind.PRIMARY, "home:voice", Modifier.fillMaxWidth(), small = "飲食／待辦，說一句就記".tr, icon = "🎙", start = true) { go("voice") }
        Btn("平安回報".tr, tag = "home:safety", modifier = Modifier.fillMaxWidth(), small = "出發／到了／我平安".tr, icon = "❤️", start = true) { go("safety") }
        Btn("待處理".tr, tag = "home:suggest", modifier = Modifier.fillMaxWidth(), small = "建議卡，錶上按完".tr, icon = "💡",
            badge = pendingCards(d, sent, dismissed), start = true) { go("suggest") }
    }
}

/* 3 · 建議卡：一張一張，最多兩顆按鈕 */
@Composable private fun ColumnScope.Suggest(d: WatchDigest?, sent: Set<String>, dismissed: Set<String>,
                                act: (WatchItem?, WatchAction, String) -> Unit, dismiss: (String) -> Unit) {
    val w = LocalWui.current
    val all = cards(d, sent, emptySet())                                             // 按「知道了」的也算一張（點點照原數）
    val left = all.filter { it.id !in sent && it.id !in dismissed }
    val c = left.firstOrNull()
    val pos = all.size - left.size + 1
    Top(clock(LocalTime.now()), if (c == null) "建議卡 · 全部處理完".tr else "建議卡 {0}／{1}".trf(pos, all.size))
    if (c == null) {
        Kicker("✓ 全部處理完".tr, "sugKicker"); Title("沒有等你的事了".tr, tag = "sugTitle"); Sub("小元件件數歸零，手機建議欄同步清空".tr)
        Spacer(Modifier.weight(1f))
        Dots(all.size, -1)
        return
    }
    val sub = listOf(c.groupName.takeIf { it.isNotBlank() }?.let { if (c.kind == WatchKind.INFO) it else "{0} {1} 人已確認".trf(it, c.yes) },
        c.place.ifBlank { null }).filterNotNull().joinToString(" · ")
    when (c.kind) {
        WatchKind.VOTE -> {
            Kicker("💡 要你確認".tr, "sugKicker"); Title("{0}{1}還差你一個".trf(c.day?.let { weekOf(LocalDate.ofEpochDay(it)) } ?: "", c.title), tag = "sugTitle"); Sub(sub)
            Spacer(Modifier.weight(1f))
            BtnRow {
                Btn("我參加".tr, BtnKind.PRIMARY, "sug:yes", Modifier.weight(1f)) {
                    act(c, WatchAction.Vote(c.event!!, V2Vote.YES), "✓ 已確認參加{0}，{1}收到回覆，手機建議欄同步消失。".trf(c.title, c.groupName)) }
                Btn("請假".tr, tag = "sug:no", modifier = Modifier.weight(1f)) {
                    act(c, WatchAction.Vote(c.event!!, V2Vote.NO), "✓ 已請假，{0}收到回覆。".trf(c.groupName)) }
            }
        }
        WatchKind.ATTEND -> {
            Kicker("💡 要你確認".tr, "sugKicker"); Title("{0}已成團，確認出席".trf(c.title), tag = "sugTitle"); Sub(sub)
            Spacer(Modifier.weight(1f))
            BtnRow {
                Btn("我參加".tr, BtnKind.PRIMARY, "sug:yes", Modifier.weight(1f)) {
                    act(c, WatchAction.Attend(c.event!!, true), "✓ 已確認參加{0}，{1}收到回覆，手機建議欄同步消失。".trf(c.title, c.groupName)) }
                Btn("請假".tr, tag = "sug:no", modifier = Modifier.weight(1f)) {
                    act(c, WatchAction.Attend(c.event!!, false), "✓ 已請假，{0}收到回覆。".trf(c.groupName)) }
            }
        }
        else -> {
            Kicker("🔔 重要提醒".tr, "sugKicker"); Title(c.title, tag = "sugTitle"); Sub(c.text)
            Spacer(Modifier.weight(1f))
            BtnRow { Btn("知道了".tr, BtnKind.PRIMARY, "sug:ok", Modifier.weight(1f)) { dismiss(c.id) } }
        }
    }
    Dots(all.size, pos - 1)
}
/** .wui-dots：建議卡第幾張（處理完全灰）。 */
@Composable private fun Dots(n: Int, on: Int) {
    val w = LocalWui.current
    Row(Modifier.fillMaxWidth().padding(top = w.cqw * 3.4f), horizontalArrangement = Arrangement.spacedBy(w.cqw * 1.6f, Alignment.CenterHorizontally)) {
        repeat(n) { i -> Box(Modifier.size(w.cqw * 2).background(if (i == on) Wui.Gold else Wui.Line, CircleShape)) }
    }
}

/* 4 · 語音記錄：按住說 → 逐字稿確認 → 存 */
@Composable private fun ColumnScope.Voice(state: WuiState, onFallback: () -> Unit) {
    val w = LocalWui.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val voice = remember { WatchVoice(context) }
    DisposableEffect(Unit) { onDispose { voice.release() } }
    val phase by voice.phase.collectAsState()
    val text by voice.text.collectAsState()
    Top(clock(LocalTime.now()), "🎙 " + "語音記錄".tr)
    Title(when (phase) { WatchVoice.Phase.LISTENING -> "聆聽中…".tr; WatchVoice.Phase.CONFIRM -> "這樣記對嗎？".tr; else -> "按住說話".tr },
        center = true, tag = "voiceTitle")
    Sub("國語／台語／客語都聽得懂".tr, center = true, opt = true)
    // 波形：五條，聆聽中變金色
    Row(Modifier.fillMaxWidth().height(w.cqw * 16).padding(top = w.cqw * 2), horizontalArrangement = Arrangement.spacedBy(w.cqw * 1.8f, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        repeat(5) { Box(Modifier.size(w.cqw * 2.4f, if (phase == WatchVoice.Phase.LISTENING) w.cqw * 9 else w.cqw * 5)
            .background(if (phase == WatchVoice.Phase.LISTENING) Wui.Gold else Wui.Line, CircleShape)) }
    }
    when (phase) {
        WatchVoice.Phase.IDLE, WatchVoice.Phase.ERROR -> {
            val shape = CircleShape
            Box(Modifier.fillMaxWidth().testTag("voiceHold").heightIn(min = w.emDp(.96f * 2.9f)).clip(shape).background(Wui.Gold, shape)
                .pointerInput(Unit) { detectTapGestures(onPress = { voice.start(); tryAwaitRelease(); voice.stop() }) },
                contentAlignment = Alignment.Center) { T("🎙 " + "按住說".tr, .96f, Wui.Navy, 900, line = 1.3f) }
            Sub(if (phase == WatchVoice.Phase.ERROR) (voice.error ?: "沒聽清楚，再說一次".tr) else "例：「午餐吃牛肉麵」「提醒我帶藥袋」".tr, center = true, tag = "voiceHint")
        }
        WatchVoice.Phase.LISTENING -> Sub("說完放開就好".tr, center = true)
        WatchVoice.Phase.CONFIRM -> {
            val kind = V2Watch.noteKind(text)
            val where = when (kind) {
                V2Watch.NOTE_FOOD -> "記到飲食 · 今天{0}".trf(V2Watch.meal(LocalTime.now().let { it.hour * 60 + it.minute }).tr)
                V2Watch.NOTE_TODO -> "記到待辦".tr
                else -> "記到記錄".tr
            }
            Panel("transcript") {
                T("「$text」", 1f, weight = 700, line = 1.55f)
                T("→ $where", 1f, Wui.Cream, 700, line = 1.55f)
            }
            BtnRow {
                Btn("✓ " + "就這樣記".tr, BtnKind.PRIMARY, "voiceSave", Modifier.weight(1f)) {
                    val saved = text
                    voice.reset()
                    state.say("✓「{0}」已{1}，同步回手機。".trf(saved, where))
                    scope.launch { WatchV2.act(context, "note:" + System.currentTimeMillis(), WatchAction.Note(saved, kind, System.currentTimeMillis())) }
                }
                Btn("重說".tr, tag = "voiceRedo", modifier = Modifier.weight(1f)) { voice.reset() }
            }
        }
    }
}

/* 5 · 平安回報：全屏一顆大按鈕 */
@Composable private fun ColumnScope.Safety(d: WatchDigest?, sent: Set<String>, act: (WatchItem?, WatchAction, String) -> Unit) {
    val w = LocalWui.current
    val item = d?.items?.firstOrNull { it.kind == WatchKind.SAFETY }
    Top(clock(LocalTime.now()), "❤️ " + "平安回報".tr)
    Title("今天平安嗎？".tr)
    Sub("按一下，家人就知道，不用打字".tr, opt = true)
    val done = item != null && (item.done || item.id in sent)
    val shape = RoundedCornerShape(w.cqw * 7)
    val at = item?.at?.takeIf { item.done }?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalTime() } ?: LocalTime.now()
    Column(Modifier.weight(1f).fillMaxWidth().padding(top = w.cqw * 4).testTag("safetyBtn").clip(shape)
        .background(if (done) Wui.Navy2 else Wui.Green, shape).then(if (done) Modifier.border(2.dp, Wui.Green, shape) else Modifier)
        .clickable(enabled = item != null && !done, role = Role.Button) {
            act(item, WatchAction.Safe(item!!.group), "❤️ 已回報平安，{0}收到；今天不會再問第二次。".trf(item.groupName)) }
        .padding(w.cqw * 4), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        T(if (done) "✓ " + "已回報平安".tr else "我平安".tr, 1.7f, if (done) Wui.GreenText else Color.White, 900, line = 1.25f, align = TextAlign.Center)
        T(if (done) "{0} {1} 收到".trf(item!!.groupName, clock(at)) else if (item == null) "還沒有家庭平安群組".tr else "按一下回報給{0}".trf(item.groupName),
            1.7f * .48f, (if (done) Wui.GreenText else Color.White).copy(alpha = .92f), 700, line = 1.25f, align = TextAlign.Center)
    }
    BtnRow {
        Btn("出發了".tr, tag = "safety:depart", modifier = Modifier.weight(1f), enabled = item != null) {
            act(null, WatchAction.Safe(item!!.group, V2Watch.DEPART), "🚶 已回報「出發了」，{0}收到，不用在對話裡打字。".trf(item.groupName)) }
        Btn("我到了".tr, tag = "safety:arrive", modifier = Modifier.weight(1f), enabled = item != null) {
            act(null, WatchAction.Safe(item!!.group, V2Watch.ARRIVE), "🏠 已回報「我到了」，{0}收到，不用在對話裡打字。".trf(item.groupName)) }
    }
}

/* 6 · 活動深度：高爾夫記桿／登山／騎乘數據磚（模擬版用 talkcore 的活動樣本，跟手機同一份） */
@Composable private fun ColumnScope.Activity(state: WuiState) {
    val w = LocalWui.current
    var kind by remember { mutableStateOf("golf") }
    var golf by remember { mutableStateOf(GolfSimulation()) }
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); seconds++ } }
    Top(clock(LocalTime.now()), "活動進行中".tr)
    Row(Modifier.fillMaxWidth().padding(top = w.cqw * 3), horizontalArrangement = Arrangement.spacedBy(w.cqw * 1.8f)) {
        listOf("golf" to "⛳ " + "高爾夫".tr, "hike" to "⛰ " + "登山".tr, "ride" to "🚴 " + "騎乘".tr).forEach { (k, label) ->
            val on = k == kind
            Box(Modifier.weight(1f).testTag("act:$k").heightIn(min = w.emDp(.86f * 2.5f)).clip(CircleShape)
                .background(if (on) Wui.Gold else Color.White.copy(alpha = .07f), CircleShape).border(1.5.dp, if (on) Wui.Gold else Wui.Line, CircleShape)
                .clickable(role = Role.Tab) { kind = k }.padding(vertical = w.emDp(.86f * .45f), horizontal = w.emDp(.86f * .2f)),
                contentAlignment = Alignment.Center) { T(label, .86f, if (on) Wui.Navy else Wui.Sub, 900, line = 1.2f, align = TextAlign.Center) }
        }
    }
    when (kind) {
        "golf" -> {
            T("第 {0} 洞 · Par {1}".trf(golf.hole, golf.par), 1.32f, weight = 900, line = 1.35f, modifier = Modifier.padding(top = w.emDp(.5f)).testTag("golfHole"))
            Row(Modifier.fillMaxWidth().padding(top = w.cqw * 3.4f), horizontalArrangement = Arrangement.spacedBy(w.cqw * 4, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically) {
                Step("−", "golf:minus") { golf = golf.change(true, -1) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    T("${golf.strokes}", 2.6f, weight = 800, line = 1f, num = true, modifier = Modifier.testTag("golfStrokes")); T("本洞桿數".tr, .76f, Wui.Mute, 700)
                }
                Step("＋", "golf:plus") { golf = golf.change(true, 1) }
            }
            val b = (4..7).sortedWith(compareBy({ golf.players[it].toPar }, { it })).indexOf(5) + 1
            Tiles(listOf(Tile("${golf.distance}", " " + "碼".tr, "距果嶺（GPS）".tr, true),
                Tile(GolfSimulation.format(golf.relative), "", "總成績 · B 組第 {0}".trf(b))))
            BtnRow { Btn("下一洞 ›".tr, BtnKind.PRIMARY, "golf:next", Modifier.weight(1f)) {
                state.say("⛳ 第 {0} 洞 {1} 桿已同步 B 組記分卡，團體賽與淨桿排行即時更新。".trf(golf.hole, golf.strokes)); golf = golf.record() } }
        }
        "hike" -> {
            val h = HikeSimulation(seconds)
            val gap = h.gap(h.me).roundToInt()
            Tiles(listOf(Tile("${h.me.altitude}", " m", "海拔 · 攻頂 {0}%".trf(h.percent), true),
                Tile("%.1f".format(h.me.distance), " km", "距離 · 爬升 {0} m".trf(h.me.altitude - HikeSimulation.profile.first())),
                Tile("${h.me.heart}", "", "心率 bpm".tr),
                Tile("-$gap", " m", if (gap > 300) "落隊距離 · 落後".tr else "落隊距離 · 安全".tr)))
            BtnRow {
                Btn("回報位置".tr, modifier = Modifier.weight(1f)) { state.say("⛰ 已回報位置給登山群：海拔 {0} m".trf(h.me.altitude)) }
                Btn("暫停".tr, modifier = Modifier.weight(1f)) { state.say("⏸ 登山記錄暫停，休息完再按繼續".tr) }
            }
        }
        else -> {
            val r = RideSimulation(seconds)
            val rank = r.riders.sortedByDescending { it.distance }.indexOf(r.me) + 1
            Tiles(listOf(Tile("%.1f".format(r.me.speed), "", "速度 km/h".tr, true),
                Tile("%.1f".format(r.me.distance), " km", "里程 · {0}".trf(r.time)),
                Tile("${r.me.hr}", "", "心率 bpm".tr),
                Tile("$rank", " /${r.riders.size}", "全組位置 · 落隊 {0} m".trf(((r.lead - r.me.distance) * 1000).roundToInt()))))
            BtnRow {
                Btn("補給點等我".tr, modifier = Modifier.weight(1f)) { state.say("🚴 已在群組標記「補給點等我」，全組手錶輕震".tr) }
                Btn("暫停".tr, modifier = Modifier.weight(1f)) { state.say("⏸ 騎乘記錄暫停，數據先存手錶、同步回手機".tr) }
            }
        }
    }
}
@Composable private fun Step(label: String, tag: String, onClick: () -> Unit) {
    val w = LocalWui.current
    Box(Modifier.size(w.cqw * 13).testTag(tag).clip(CircleShape).background(Wui.Glass, CircleShape).border(1.5.dp, Wui.GoldLine8, CircleShape)
        .clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) { T(label, 1.5f, weight = 900, line = 1f) }
}
private data class Tile(val value: String, val unit: String, val label: String, val gold: Boolean = false)
@Composable private fun Tiles(tiles: List<Tile>) {
    val w = LocalWui.current
    Column(Modifier.fillMaxWidth().padding(top = w.cqw * 3.4f), verticalArrangement = Arrangement.spacedBy(w.cqw * 2.6f)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(w.cqw * 2.6f)) {
                row.forEach { t ->
                    val shape = RoundedCornerShape(w.cqw * 4.5f)
                    Column(Modifier.weight(1f).background(if (t.gold) Wui.Gold.copy(alpha = .13f) else Wui.Glass9, shape)
                        .border(1.5.dp, if (t.gold) Wui.GoldLine8 else Wui.Line, shape).padding(horizontal = w.cqw * 3.4f, vertical = w.cqw * 2.8f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            T(t.value, 1.42f, weight = 800, line = 1.15f, num = true)
                            if (t.unit.isNotEmpty()) T(t.unit, 1.42f * .55f, Wui.Sub, 700, line = 1.6f)
                        }
                        T(t.label, .74f, Wui.Mute, 700, modifier = Modifier.padding(top = w.emDp(.74f * .15f)))
                    }
                }
            }
        }
    }
}

/* 7 · 集合提醒：倒數、距離、誰快到了、我到了（距離與到達時間用 talkcore 登山樣本） */
@Composable private fun ColumnScope.Meet(d: WatchDigest?, state: WuiState) {
    val w = LocalWui.current
    val x = d?.next ?: return
    var seconds by remember { mutableIntStateOf(0) }
    var arrived by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { delay(1000); seconds++ } }
    val h = HikeSimulation(seconds)
    Top(clock(LocalTime.now()), "🏁 " + "集合提醒".tr)
    Kicker("{0} 集合 · {1}".trf(dayShort(x.day), x.groupName))
    T("還 {0} 分".trf(h.minutes), 2.5f, weight = 800, line = 1.1f, num = true, modifier = Modifier.testTag("meetCount"))
    Sub(x.place + "\n" + "你距集合點 {0} 公里，約 {1} 分到".trf("%.1f".format(h.me.left / 1000.0), h.minutes))
    if (!w.big) Column(Modifier.fillMaxWidth().padding(top = w.cqw * 3.4f), verticalArrangement = Arrangement.spacedBy(w.cqw * 2)) {
        x.people.take(3).forEachIndexed { i, name ->
            val p = h.team[(i * 3) % h.team.size]
            val status = when { p.left <= 50 -> "已到 ✓".tr; p.distance > 1.3 -> "約 {0} 分到".trf(maxOf(1, p.left * h.pace / 60000)); else -> "還沒出發".tr }
            Row(Modifier.fillMaxWidth()) { T(name, .9f, weight = 700, modifier = Modifier.weight(1f)); T(status, .9f, Wui.Sub) }
        }
    }
    Spacer(Modifier.weight(1f))
    BtnRow {
        Btn(if (arrived) "✓ " + "已到集合點".tr else "我到了".tr, BtnKind.PRIMARY, "meet:arrived", Modifier.weight(1f), enabled = !arrived) {
            arrived = true; state.say("🏁 已回報「我到了」，{0}全員手錶輕震一次，不用在對話裡打字。".trf(x.groupName)) }
        Btn("🔊 " + "誰快到了".tr, tag = "meet:who", modifier = Modifier.weight(1f)) {
            state.say("🔊 " + x.people.take(3).joinToString("、"))
        }
    }
}

/* 8 · 家人來電：看是誰、翻譯接聽、快速回覆（模擬版：台語樣本句，跟手機通話字幕同一份） */
@Composable private fun ColumnScope.Call(d: WatchDigest?, state: WuiState) {
    val w = LocalWui.current
    val who = d?.family?.firstOrNull() ?: return
    var on by remember { mutableStateOf(false) }
    Top(clock(LocalTime.now()), "📞 " + "家人來電".tr)
    if (!on) {
        Box(Modifier.padding(top = w.cqw * 3.4f).size(w.cqw * 20).align(Alignment.CenterHorizontally).testTag("callAvatar").background(Wui.Azure, CircleShape)
            .border(2.dp, Wui.GoldLine8, CircleShape), contentAlignment = Alignment.Center) { T(who.take(1), 1.9f, weight = 900, line = 1f) }
        Title(who, center = true)
        Sub("家庭群 · 說台語".tr, center = true)
        BtnCol {
            Btn("📞 " + "接聽（台語⇄國語翻譯）".tr, BtnKind.GREEN, "call:answer", Modifier.fillMaxWidth()) {
                on = true; state.say("📞 翻譯接聽中：你說國語、{0}聽台語".trf(who)) }
            Btn("稍後回覆「開會中」".tr, tag = "call:later", modifier = Modifier.fillMaxWidth()) {
                state.say("✓ 已快速回覆{0}「開會中，晚點回電」".trf(who)) }
        }
    } else {
        val (taigi, mandarin) = remember { V2Watch.callSample() }
        Title("通話中 · {0}".trf(who))
        Sub("即時翻譯開著，你說國語、{0}聽台語".trf(who))
        Panel("callTranslate") {
            T("{0}（台語）：".trf(who) + "「$taigi」", .92f, line = 1.6f)
            T("翻譯：".tr + "「$mandarin」", .92f, line = 1.6f)
        }
        Spacer(Modifier.weight(1f))
        BtnRow { Btn("結束通話".tr, BtnKind.RED, "call:end", Modifier.weight(1f)) { on = false; state.say("✓ 通話結束".tr) } }
    }
}
