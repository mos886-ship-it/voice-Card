package com.example.wristai.ui
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn

import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/*
 * 補齊 8 頁（藍鵲大D-補齊8頁-Claude交接包 index.html，class="app-screen daily"）共用的元件。
 * 日常低反差：背景 #F8F1DF、卡片 #FFFCF3、邊框 #E7DCC2；選中＝淺底＋柔和細框＋深色粗字（不用深藍實心）。
 * 尺寸照原稿 376 寬的實際算出值（CSS px＝dp）。顏色經 tint()，換主題時跟著變。
 */
internal object Daily {
    val ground get() = tint(Color(0xFFF8F1DF))
    val card get() = tint(Color(0xFFFFFCF3))
    val line get() = tint(Color(0xFFE7DCC2))
    val line2 get() = tint(Color(0xFFD8C9A8))
    val navy get() = tint(Color(0xFF141C2D))
    val navy2 get() = tint(Color(0xFF22304A))
    val muted get() = tint(Color(0xFF525D6E))
    val green get() = tint(Color(0xFF2E7D5B))
    val gold get() = tint(Color(0xFFB8860B))
    val goldText get() = tint(Color(0xFF8A6508))
    val azure get() = tint(Color(0xFF17779E))
    val azureSoft get() = tint(Color(0xFFEAF1F3))
    val azureLine get() = tint(Color(0xFFB9CED7))
    val azureFrame get() = tint(Color(0xFFC3D8E1))
    val goldSoft get() = tint(Color(0xFFF7ECD2))
    val doneBg get() = tint(Color(0xFFECF3EE))
    val doneLine get() = tint(Color(0xFFBFD8C9))
    val doneInk get() = tint(Color(0xFF256A4C))
    val dangerInk get() = tint(Color(0xFFA94A52))
    val dangerLine get() = tint(Color(0xFFE0C6C9))
    /** CSS 1px 在原稿畫成 0.67 的細線。 */
    val hair = .67.dp
}

/** 頁首：‹ 返回鈕、大D 姿勢圖、標題（明體）、右側標籤。原稿 .app-title（margin 6/0/14）。 */
@Composable internal fun DailyTitle(back: String, @RawRes icon: Int, title: String, tag: String?, tagBg: Color = Daily.azureSoft,
                                    tagFg: Color = Daily.azure, onBack: () -> Unit, iconSlot: (@Composable () -> Unit)? = null, showBack: Boolean = true) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp).heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showBack) Box(Modifier.testTag("dailyBack").heightIn(min = 40.dp).clip(CircleShape).background(Daily.card, CircleShape)
            .border(Daily.hair, Daily.line, CircleShape).clickable(role = Role.Button, onClick = onBack)
            .padding(horizontal = 13.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
            Label(back, 14.08f, Daily.navy2, 900, 20f)
        }
        if (iconSlot != null) iconSlot() else Bird(icon, 46f)
        Label(title, 21.6f, Daily.navy, 700, 35.64f, serif = true)
        Spacer(Modifier.weight(1f))
        if (tag != null) Box(Modifier.background(tagBg, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp)) { Label(tag, 12f, tagFg, 900, 19.8f, maxLines = 1) }   // 2026-12-20 標籤不換行（大字模式會變兩行）
    }
}

/** 原稿 .card：卡片底、細框、圓角 18、內距 15、卡與卡間距 12。 */
@Composable internal fun DCard(frame: Color = Daily.line, top: Float = 15f, bottom: Float = 15f, tag: String? = null, inner: Float = 15f,
                               content: @Composable ColumnScope.() -> Unit) {
    val shape = Paper.round(18.dp)
    Column(Modifier.fillMaxWidth().then(if (tag != null) Modifier.testTag(tag) else Modifier).shadow(.5.dp, shape)
        .background(Daily.card, shape).border(Daily.hair, frame, shape)
        .padding(Daily.hair).padding(start = inner.dp, end = inner.dp, top = top.dp, bottom = bottom.dp), content = content)
}
@Composable internal fun DH4(text: String, modifier: Modifier = Modifier) = Label(text, 16f, Daily.navy, 700, 26.4f, modifier = modifier.padding(bottom = 6.dp))
@Composable internal fun DP(text: String, modifier: Modifier = Modifier, align: TextAlign? = null) = Label(text, 14.4f, Daily.muted, 400, 23.76f, modifier = modifier, align = align ?: TextAlign.Start)

/** 原稿 .pill（選中＝淺藍底細框深字）；disabled＝待補（變灰、還是按得到，按了說明待補）。 */
@Composable internal fun DPill(label: String, on: Boolean = false, tag: String? = null, pending: Boolean = false, minWidth: Float = 0f, click: () -> Unit) {
    Box(Modifier.then(if (tag != null) Modifier.testTag(tag) else Modifier).heightIn(min = 40.dp).widthIn(min = minWidth.dp).alpha(if (pending) .45f else 1f)
        .clip(CircleShape).background(if (on) Daily.azureSoft else Daily.card, CircleShape)
        .border(Daily.hair, if (on) Daily.azureLine else Daily.line2, CircleShape).clickable(role = Role.Button, onClick = click)
        .padding(horizontal = 15.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Label(label, 14.4f, if (on) Daily.navy else Daily.navy2, 700, 20f)
    }
}

/** 原稿 .watch-status：綠色粗字的一行狀態（role=status）。 */
@Composable internal fun DStatus(text: String?, tag: String, color: Color = Daily.green, center: Boolean = false) {
    text ?: return
    Label(text, 14.72f, color, 900, 23.55f, modifier = Modifier.padding(top = 12.dp).testTag(tag), align = if (center) TextAlign.Center else TextAlign.Start)
}

/** 原稿 .export-row：兩格大按鈕（粗字＋小字說明）。 */
@Composable internal fun DExportRow(items: List<Triple<String, String, Boolean>>, tags: List<String>, dim: List<Boolean>? = null, click: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        items.forEachIndexed { i, (title, small, pending) ->
            val shape = Paper.round(14.dp)
            // pending＝待補或現在按不了：原稿 disabled 的鈕外觀不變，所以只有 dim 的才變灰
            Column(Modifier.weight(1f).fillMaxHeight().heightIn(min = 52.dp).testTag(tags[i]).alpha(if (dim?.getOrNull(i) ?: pending) .45f else 1f).clip(shape)
                .background(Daily.card, shape).border(Daily.hair, Daily.line2, shape).clickable(role = Role.Button) { click(i) }
                .padding(horizontal = 8.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Label(title, 15.2f, Daily.navy2, 900, 18f, align = TextAlign.Center)
                if (small.isNotEmpty()) Label(small, 12.48f, Daily.muted, 500, 15f, align = TextAlign.Center)
            }
        }
    }
}

/** 原稿 .assist-more：整列寬的次要按鈕（刪除用紅字紅框）。 */
@Composable internal fun DWide(label: String, tag: String, danger: Boolean = false, click: () -> Unit) {
    val shape = Paper.round(12.dp)
    Box(Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(min = 44.dp).testTag(tag).clip(shape).background(Daily.card, shape)
        .border(Daily.hair, if (danger) Daily.dangerLine else Daily.line2, shape).clickable(role = Role.Button, onClick = click).padding(10.dp),
        contentAlignment = Alignment.Center) {
        Label(label, 13.33f, if (danger) Daily.dangerInk else Daily.navy2, 900, 18f)
    }
}

/** 清單列之間的細分隔線（最後一列不畫）。 */
@Composable internal fun DRule(show: Boolean) { if (show) Box(Modifier.fillMaxWidth().height(Daily.hair).background(Daily.line)) }

/** 原稿 .todo-item 的勾選框（22×22、圓角 7）。 */
@Composable internal fun DBox(done: Boolean, shape: Shape = RoundedCornerShape(7.dp)) {
    Box(Modifier.size(22.dp).background(if (done) Daily.doneBg else Daily.card, shape).border(1.33.dp, if (done) Daily.doneLine else Daily.line2, shape),
        contentAlignment = Alignment.Center) { if (done) Label("✓", 12.8f, Daily.doneInk, 900, 18.56f, literal = true) }
}

/** 原稿 .cta-full（日常版）：整列淺藍底細框深字，圓角 16、內距 16、上距 14。 */
@Composable internal fun DCta(label: String, tag: String, bg: Color = Daily.azureSoft, line: Color = Daily.azureLine, ink: Color = Daily.navy, click: () -> Unit) {
    val shape = Paper.round(16.dp)
    Box(Modifier.padding(top = 14.dp).fillMaxWidth().testTag(tag).clip(shape).background(bg, shape).border(Daily.hair, line, shape)
        .clickable(role = Role.Button, onClick = click).padding(16.dp), contentAlignment = Alignment.Center) { Label(label, 16.32f, ink, 900, 24f) }
}

/** 原稿 .kv＋.switch：左邊粗字＋小字說明，右邊 50×30 開關（開＝綠）。pending＝待補（灰）。 */
@Composable internal fun DSwitchRow(title: String, sub: String, on: Boolean, tag: String, pending: Boolean = false, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().testTag(tag).clickable(role = Role.Switch, onClick = click).padding(horizontal = 2.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label(title, 14.88f, Daily.navy, 700, 22f)
            Label(sub, 12.8f, Daily.muted, 500, 18.56f)
        }
        Box(Modifier.alpha(if (pending) .45f else 1f).size(50.dp, 30.dp).background(if (on) tint(Color(0xFF6FA287)) else Daily.line2, CircleShape).padding(3.dp),
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.size(24.dp).shadow(1.dp, CircleShape).background(Color.White, CircleShape))
        }
    }
}

/* ---------- 按鈕卡片 vs 資料卡片（2026-12-20 Dylan：「按鈕卡片與資料卡片要有點反差」）----------
 * 資料卡（DCard）：白紙底 Daily.card＋0.67 細框 Daily.line，不加陰影。
 * 按鈕卡（DActionRow／DActionButton／DActionTile）：有色淺底＋1.33 同色框＋1.5 微陰影＋粗字；
 * 選項（DTog）：未選＝白紙細框；選中＝淺藍底＋1.6 藍框＋藍粗字；步進鈕（DStepBtn）同樣用淺藍底＋藍框。 */
private data class ActionTone(val bg: Color, val line: Color, val ink: Color)
@Composable private fun actionTone(tone: Int): ActionTone = when (tone) {
    0 -> ActionTone(Daily.goldSoft, tint(Color(0xFFD9B15A)), Daily.goldText)
    2 -> ActionTone(Daily.doneBg, Daily.doneLine, Daily.doneInk)
    3 -> ActionTone(tint(Color(0xFFFBECEC)), Daily.dangerLine, Daily.dangerInk)
    else -> ActionTone(Daily.azureSoft, tint(Color(0xFF8FB8C9)), Daily.azure)
}

/** 整列按鈕卡：左邊標題＋小字、右邊可帶 ›。 */
@Composable internal fun DActionRow(title: String, sub: String = "", tag: String, tone: Int = 1, chevron: Boolean = false, modifier: Modifier = Modifier, click: () -> Unit) {
    val t = actionTone(tone); val shape = Paper.round(16.dp)
    Row(modifier.fillMaxWidth().testTag(tag).shadow(1.5.dp, shape).clip(shape).background(t.bg, shape).border(1.33.dp, t.line, shape)
        .clickable(role = Role.Button, onClick = click).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label(title, 15.2f, t.ink, 900, 21f)
            if (sub.isNotEmpty()) Label(sub, 12f, Daily.muted, 500, 17f)
        }
        if (chevron) Label("›", 17f, t.ink, 900, 21f, literal = true)
    }
}

/** 整列置中按鈕（單顆動作）。 */
@Composable internal fun DActionButton(label: String, tag: String, tone: Int = 1, modifier: Modifier = Modifier, click: () -> Unit) {
    val t = actionTone(tone); val shape = Paper.round(14.dp)
    Box(modifier.fillMaxWidth().testTag(tag).heightIn(min = 46.dp).shadow(1.5.dp, shape).clip(shape).background(t.bg, shape)
        .border(1.33.dp, t.line, shape).clickable(role = Role.Button, onClick = click).padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center) { Label(label, 14.4f, t.ink, 900, 20f) }
}

/** 半寬大按鈕卡（兩顆並排；上面粗標題、下面小字）。 */
@Composable internal fun DActionTile(title: String, sub: String, tag: String, tone: Int = 1, modifier: Modifier = Modifier, click: () -> Unit) {
    val t = actionTone(tone); val shape = Paper.round(16.dp)
    Column(modifier.testTag(tag).heightIn(min = 86.dp).shadow(1.5.dp, shape).clip(shape).background(t.bg, shape).border(1.33.dp, t.line, shape)
        .clickable(role = Role.Button, onClick = click).padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Label(title, 15.6f, t.ink, 900, 21f)
        if (sub.isNotEmpty()) Label(sub, 11.8f, Daily.muted, 500, 16.5f, align = TextAlign.Center, modifier = Modifier.padding(top = 3.dp))
    }
}

/** 選項／開關膠囊：未選＝白紙細框；選中＝淺藍底＋較粗藍框＋藍粗字（跟 DPill 的原稿樣式分開，用在新的飲食／家庭頁做反差）。 */
@Composable internal fun DTog(label: String, on: Boolean = false, tag: String? = null, pending: Boolean = false, minWidth: Float = 0f, modifier: Modifier = Modifier, click: () -> Unit) {
    Box(modifier.then(if (tag != null) Modifier.testTag(tag) else Modifier).heightIn(min = 40.dp).widthIn(min = minWidth.dp).alpha(if (pending) .45f else 1f)
        .clip(CircleShape).background(if (on) Daily.azureSoft else Daily.card, CircleShape)
        .border(if (on) 1.6.dp else Daily.hair, if (on) Daily.azure else Daily.line2, CircleShape).clickable(role = Role.Button, onClick = click)
        .padding(horizontal = 15.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Label(label, 14.4f, if (on) Daily.azure else Daily.navy2, if (on) 900 else 700, 20f)
    }
}

/** 步進鈕（－／＋、‹／› 箭頭）：淺藍底＋藍框＋藍字，跟資料卡分得出來。 */
@Composable internal fun DStepBtn(s: String, tag: String, size: Int = 40, click: () -> Unit) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(Daily.azureSoft, CircleShape).border(1.2.dp, Daily.azureLine, CircleShape)
        .clickable(role = Role.Button, onClick = click).testTag(tag), contentAlignment = Alignment.Center) {
        Label(s, 17f, Daily.azure, 900, 20f, literal = true)
    }
}

/** 主頁切換「翻頁」動畫（2026-12-20 Dylan）：往右的分頁從右邊滑入、往左從左邊滑入，舊頁往反方向退一點並淡出。 */
internal fun pageTurnSpec(initial: String, target: String): ContentTransform {
    val order = listOf("today", "chats", "records", "me")
    val a = order.indexOf(initial); val b = order.indexOf(target)
    val forward = when { a == 3 && b == 0 -> true; a == 0 && b == 3 -> false; else -> b >= a || a < 0 }
    // 2026-12-20 Dylan：slide + fade——新頁從右（或左）滑入並淡入，舊頁往反方向退一點並淡出。
    val enter = slideInHorizontally(animationSpec = tween(320, easing = FastOutSlowInEasing)) { if (forward) it else -it } +
        fadeIn(animationSpec = tween(240))
    val exit = slideOutHorizontally(animationSpec = tween(320, easing = FastOutSlowInEasing)) { if (forward) -it / 4 else it / 4 } +
        fadeOut(animationSpec = tween(220))
    return ContentTransform(enter, exit)
}
