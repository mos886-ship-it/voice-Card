package com.example.wristai.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.V2Car
import com.example.wristai.R

/**
 * 車機版大D 三個畫面（照設計包原稿 index.html 的 .car-mock：首頁、GPS 共享、對話），在手機上當示範看。
 * 原稿畫面寬 1120 css px、橫向，這裡把 1 dp 換成「螢幕寬／1120」，直接用原稿的 px 數字排版，並把手機轉成橫向。
 * 真的上車（Android Auto）只能用系統範本，見 CarMediaService 的「大D」分頁；這裡是照原稿的完整畫面。
 */
private object Car {
    val navy = Color(0xFF141C2D); val navy2 = Color(0xFF22304A); val dock = Color(0xFF0D1422); val edge = Color(0xFF3A4A68)
    val on = Color(0xFF2B3C5E); val cream = Color(0xFFE8D9AE); val soft = Color(0xFFC9D2E4); val note = Color(0xFF8FA0BC)
    val gold = Color(0xFFB8860B); val goldLine = Color(0xFFE8B33C); val mint = Color(0xFF9FD8B4)
    val green = Color(0xFF2E7D5B); val greenLine = Color(0xFF4E9A76); val red = Color(0xFFC62F3B); val redLine = Color(0xFFCE5B64)
    val azure = Color(0xFF17779E); val azure2 = Color(0xFF2A9BC4); val azureLine = Color(0xFF4E94B5)
    const val WIDTH = 1120f
}

/** 測試用：測試的 Activity 轉向會重建，測試時關掉轉橫向。 */
internal var carRotate = true

private fun V2Car.Say.text(): String =
    if (args.isEmpty()) key.tr else key.trf(*args.map { it.tr }.toTypedArray())

/** 原稿 px 排版：寬度固定 1120，換算到螢幕寬。 */
@Composable private fun CarFrame(content: @Composable () -> Unit) {
    val context = LocalContext.current
    DisposableEffect(Unit) {                                                              // 車機畫面是橫的
        val a = (context as? Activity)?.takeIf { carRotate }
        val old = a?.requestedOrientation
        a?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { if (old != null) a.requestedOrientation = old }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFFF6EFDC))) {
        val px = with(LocalDensity.current) { maxWidth.toPx() }
        CompositionLocalProvider(LocalDensity provides Density(px / Car.WIDTH, 1f)) {
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { content() }
        }
    }
}

@Composable private fun T(text: String, size: Float, color: Color = Color.White, weight: Int = 400, line: Float = size * 1.5f,
                          modifier: Modifier = Modifier, serif: Boolean = false, align: TextAlign = TextAlign.Start, maxLines: Int = Int.MAX_VALUE) =
    Label(text, size, color, weight, line, modifier, serif = serif, align = align, maxLines = maxLines, literal = true)

/** .car-mock：左邊深色側欄（藍鵲、時間、畫面名）＋右邊內容。 */
@Composable private fun Mock(label: String, tag: String, home: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    val now = remember { java.time.LocalTime.now() }
    Row(Modifier.fillMaxWidth().testTag(tag).clip(shape).background(Car.navy, shape)
        .drawBehind { drawRect(Car.dock, size = androidx.compose.ui.geometry.Size(84.dp.toPx(), size.height)) }      // 左側欄底色到底
        .border(3.dp, Car.dock, shape)) {
        Column(Modifier.width(84.dp).then(if (home != null) Modifier.touch("carDock", home) else Modifier)
            .padding(vertical = 20.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Bird(R.raw.v2_mine, 52f)
            T("%02d:%02d".format(now.hour, now.minute), 16f, Car.cream, 900, 24f)
            T("藍鵲大D".tr + "\n" + label.tr, 11.52f, Car.note, 700, 17.3f, align = TextAlign.Center)
        }
        Column(Modifier.weight(1f).padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 24.dp), content = content)
    }
}

@Composable private fun Top(title: String, tag: String, tagBg: Color, tagFg: Color, tagTest: String = "") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        T(title, 23.2f, Color.White, 700, 30f, Modifier.weight(1f), serif = true)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.testTag(tagTest).semantics(mergeDescendants = true) {}.background(tagBg, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp)) {
            T(tag, 12f, tagFg, 900, 18f)
        }
    }
}

@Composable private fun Alert(bold: String, text: String, strong: String? = null) {
    Box(Modifier.padding(top = 16.dp).fillMaxWidth().background(Car.goldLine.copy(alpha = .14f), RoundedCornerShape(16.dp))
        .border(1.5.dp, Car.goldLine.copy(alpha = .75f), RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 13.dp)) {
        val whole = bold.tr + text.tr
        Label(whole, 16f, Color.White, 400, 24.8f, literal = true, strong = listOfNotNull(bold.tr, strong?.tr), strongColor = Car.cream)
    }
}

/** .car-btn：深色大按鈕，標題＋一行說明。 */
@Composable private fun CarBtn(title: String, sub: String, tag: String, modifier: Modifier = Modifier, selected: Boolean = false,
                               border: Color = Car.edge, bg: Color = Car.navy2, titleColor: Color = Color.White, click: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(modifier.heightIn(min = 92.dp).clip(shape).background(if (selected) Car.on else bg, shape)
        .border(if (selected) 2.dp else 1.5.dp, if (selected) Car.gold else border, shape).touch(tag, click)
        .padding(horizontal = 16.dp, vertical = 18.dp)) {
        T(title, 19.52f, titleColor, 700, 26.4f)
        Spacer(Modifier.height(3.dp))
        T(sub, 14.4f, Car.soft, 400, 21.6f)
    }
}

@Composable private fun Status(say: V2Car.Say, note: String, tag: String) {
    T(say.text(), 16f, Car.mint, 900, 25.6f, Modifier.padding(top = 14.dp, start = 2.dp, end = 2.dp).heightIn(min = 25.6.dp).testTag(tag))
    T(note.tr, 14.08f, Car.note, 400, 21f, Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp))
}

/** 路由：carscreen/home、carscreen/gps、carscreen/chat。 */
@Composable internal fun V2CarScreen(which: String, me: String, open: (String) -> Unit) {
    CarFrame {
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
            when (which) {
                "gps" -> CarGps(me) { open("carscreen/home") }
                "chat" -> CarChat { open("carscreen/home") }
                else -> CarHome { open("carscreen/$it") }
            }
        }
    }
}

@Composable private fun CarHome(go: (String) -> Unit) {
    var say by remember { mutableStateOf(V2Car.Say(V2Car.HOME_TIP)) }
    var picked by remember { mutableStateOf<String?>(null) }
    Mock("車機版", "carHome", null) {
        Top(V2Car.HOME_TITLE.tr, "CarPlay／Android Auto", Color(0xFFF1E2BC), Color(0xFF7A5A06))
        Alert("只唸重要的：", V2Car.HOME_ALERT)
        val voice = V2Car.home.first()
        val shape = RoundedCornerShape(18.dp)
        Row(Modifier.padding(top = 14.dp).fillMaxWidth().heightIn(min = 72.dp).clip(shape).background(Car.gold, shape)
            .then(if (picked == voice.id) Modifier.border(3.dp, Car.cream, shape) else Modifier)
            .touch("car:voice") { picked = voice.id; say = voice.say!! }.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).background(Color.White.copy(alpha = .22f), CircleShape), contentAlignment = Alignment.Center) { T("🎙", 21.6f, Color.White, 400, 26f) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                T(voice.title.tr, 20.8f, Color.White, 900, 27f)
                T(voice.sub.tr, 13.76f, Color.White.copy(alpha = .92f), 700, 19f)
            }
        }
        V2Car.home.subList(1, 5).chunked(2).forEach { row ->
            Row(Modifier.padding(top = 12.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { a -> CarBtn(a.title.tr, a.sub.tr, "car:${a.id}", Modifier.weight(1f).fillMaxHeight(), picked == a.id) { picked = a.id; say = a.say!! } }
            }
        }
        V2Car.home.drop(5).forEach { a -> CarBtn(a.title.tr, a.sub.tr, "car:${a.id}", Modifier.padding(top = 12.dp).fillMaxWidth()) { go(a.to!!) } }
        Status(say, V2Car.HOME_NOTE, "carStatus")
    }
}

/** 原稿地圖 SVG（viewBox 640×360，preserveAspectRatio none）。 */
private fun mapPath(d: String, sx: Float, sy: Float): Path {
    val p = Path()
    val n = Regex("[MC]|-?\\d+(?:\\.\\d+)?").findAll(d).map { it.value }.toList()
    var i = 0
    while (i < n.size) {
        when (n[i]) {
            "M" -> { p.moveTo(n[i + 1].toFloat() * sx, n[i + 2].toFloat() * sy); i += 3 }
            "C" -> { i++; while (i + 5 < n.size + 0 && n[i] != "M" && n[i] != "C") {
                p.cubicTo(n[i].toFloat() * sx, n[i + 1].toFloat() * sy, n[i + 2].toFloat() * sx, n[i + 3].toFloat() * sy, n[i + 4].toFloat() * sx, n[i + 5].toFloat() * sy); i += 6 } }
            else -> i++
        }
    }
    return p
}

@Composable private fun GpsMap(gps: V2Car.Gps, members: List<V2Car.Member>, modifier: Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Box(modifier.heightIn(min = 320.dp).clip(shape).background(Color(0xFF16233C), shape).border(1.5.dp, Car.edge, shape)) {
        Canvas(Modifier.matchParentSize()) {
            val sx = size.width / 640f; val sy = size.height / 360f
            drawOval(Color(0xFF1E3A2E), Offset((110 - 150) * sx, (70 - 72) * sy), androidx.compose.ui.geometry.Size(300 * sx, 144 * sy))
            drawOval(Color(0xFF1E3A2E), Offset((560 - 170) * sx, (310 - 80) * sy), androidx.compose.ui.geometry.Size(340 * sx, 160 * sy))
            drawPath(mapPath("M0 250 C160 215 300 285 640 190", sx, sy), Color(0xFF17779E).copy(alpha = .55f), style = Stroke(17 * sy))
            val roads = listOf("M40 360 C150 250 210 190 330 165 C450 140 540 105 640 60", "M0 120 C180 135 360 120 640 150",
                "M180 360 C230 260 260 150 250 0", "M470 360 C460 250 480 130 540 0")
            roads.forEach { drawPath(mapPath(it, sx, sy), Color(0xFF33465F), style = Stroke(15 * sy, cap = StrokeCap.Round)) }
            roads.take(2).forEach { drawPath(mapPath(it, sx, sy), Color(0xFF4A6488), style = Stroke(2.5f * sy, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12 * sx, 10 * sx)))) }
            fun dots(d: String, c: Color, wd: Float, gap: Float) = drawPath(mapPath(d, sx, sy), c,
                style = Stroke(wd * sy, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2 * sx, gap * sx))))
            if (gps.sharing) dots("M150 300 C220 235 285 195 395 158", Color(0xFFE8B33C), 6f, 13f)
            dots("M105 118 C220 128 320 140 395 158", Color(0xFFF0767F), 5f, 12f)
            dots("M520 285 C490 235 445 195 395 158", Color(0xFF5FC0E4), 5f, 12f)
        }
        Box(Modifier.padding(12.dp).background(Car.dock.copy(alpha = .88f), CircleShape).padding(horizontal = 12.dp, vertical = 6.dp).testTag("gpsMapTag")
            .semantics(mergeDescendants = true) {}) { T(gps.mapTag.text(), 13.44f, if (gps.sharing) Car.mint else Color(0xFFF0B4B8), 900, 19f) }
        Pin("旗", "集合點".tr, V2Car.MEET_PLACE.tr, Car.green, V2Car.MEET_X, V2Car.MEET_Y, square = true)
        members.forEach { m ->
            val me = m.id == "me"
            Pin(if (me) "" else m.mark.tr, if (me) "你 · {0}".trf(m.name) else m.name.tr,
                if (me) gps.mePin.text() else "約 {0} 分到".trf(m.eta), when (m.id) { "me" -> Car.navy; "mom" -> Car.red; else -> Car.azure2 },
                m.x, m.y, me = me, off = me && !gps.sharing)
        }
    }
}

/** .gps-pin：水滴形（集合點是方形），底部對準位置點（translate(-50%,-100%)）。 */
@Composable private fun BoxScope.Pin(mark: String, name: String, sub: String, color: Color, x: Float, y: Float, square: Boolean = false, me: Boolean = false, off: Boolean = false) {
    Column(Modifier.matchParentSize().layout { m, c ->                                    // x、y 是地圖寬高的比例
        val p = m.measure(c.copy(minWidth = 0, minHeight = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
        val w = if (c.hasBoundedWidth) c.maxWidth else 0; val h = if (c.hasBoundedHeight) c.maxHeight else 0   // 量固有高度時不算圖釘
        layout(w, h) { p.place((x * w - p.width / 2f).toInt(), (y * h - p.height).toInt()) }
    }.alpha(if (off) .45f else 1f), horizontalAlignment = Alignment.CenterHorizontally) {
        val size = if (me) 50.dp else 42.dp
        Box(contentAlignment = Alignment.Center) {
            if (me && !off) Box(Modifier.size(64.dp).alpha(.5f).border(3.dp, Car.goldLine.copy(alpha = .75f), CircleShape))
            Box(Modifier.size(size).then(if (square) Modifier else Modifier.rotate(-45f))
                .background(if (off) Color(0xFF555B66) else color, if (square) RoundedCornerShape(14.dp) else RoundedCornerShape(50, 50, 50, 15))
                .border(3.dp, Color.White, if (square) RoundedCornerShape(14.dp) else RoundedCornerShape(50, 50, 50, 15)),
                contentAlignment = Alignment.Center) {
                Box(Modifier.then(if (square) Modifier else Modifier.rotate(45f))) { T(mark, if (me) 18.4f else 16f, Color.White, 900, 20f) }
            }
        }
        Column(Modifier.padding(top = 5.dp).background(Car.dock.copy(alpha = .88f), CircleShape).padding(horizontal = 9.dp, vertical = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            T(name, 12.8f, Color.White, 900, 17.3f, maxLines = 1)
            T(sub, 11.52f, Car.cream, 900, 15.5f, maxLines = 1)
        }
    }
}

@Composable private fun CarGps(me: String, home: () -> Unit) {
    var gps by remember { mutableStateOf(V2Car.Gps(me = me)) }
    val members = remember(me) { V2Car.members(me) }
    Mock("GPS 共享", "carGps", home) {
        Top("📍 " + "{0} · 位置共享中".trf(V2Car.GPS_GROUP.tr), gps.tag.text(), if (gps.sharing) Color(0xFFE2F0E8) else Color(0xFFF9E4E2),
            if (gps.sharing) Car.green else Car.red, "gpsShareTag")
        Alert("開車安全：", V2Car.GPS_ALERT)
        Row(Modifier.padding(top = 14.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GpsMap(gps, members, Modifier.weight(1.45f).fillMaxHeight())
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.fillMaxWidth().background(Car.green.copy(alpha = .28f), RoundedCornerShape(16.dp))
                    .border(1.5.dp, Car.greenLine, RoundedCornerShape(16.dp)).padding(horizontal = 15.dp, vertical = 13.dp)) {
                    T("🏁 " + "集合點：{0}".trf(V2Car.MEET_PLACE.tr), 17.28f, Color.White, 700, 24.2f)
                    T("約定 {0} 集合 · {1} 人共享中 · 怎麼設的看下方 ↓".trf(V2Car.MEET_TIME, members.size), 14.08f, Color(0xFFC9E8D6), 400, 21f)
                }
                members.forEach { m ->
                    val off = m.id == "me" && !gps.sharing
                    Row(Modifier.fillMaxWidth().alpha(if (off) .55f else 1f).background(Car.navy2, RoundedCornerShape(16.dp))
                        .border(1.5.dp, Car.edge, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 11.dp).testTag("gps:${m.id}")
                        .semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        Box(Modifier.size(42.dp).background(when (m.id) { "me" -> Car.gold; "mom" -> Car.red; else -> Car.azure2 }, CircleShape)
                            .border(2.5.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) { T(m.mark.tr, 16f, Color.White, 900, 20f) }
                        Column(Modifier.weight(1f)) {
                            T(if (m.id == "me") "你 · {0}（開車）".trf(m.name) else m.name.tr, 16f, Color.White, 700, 21.6f)
                            T(if (m.id == "me") gps.meSub.text() else "{0} · 距集合點 {1} 公里".trf(m.how.tr, m.km), 13.28f, Car.soft, 400, 18.6f)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            T(if (m.id == "me") gps.meEta?.let { "{0} 分".trf(it) } ?: "—" else "{0} 分".trf(m.eta), 17.92f, Car.cream, 700, 24f)
                            T(m.etaNote.tr, 12.16f, Car.soft, 400, 17f)
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(top = 12.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CarBtn(gps.shareTitle.text(), gps.shareSub.text(), "gps:share", Modifier.weight(1f).fillMaxHeight(),
                border = if (gps.sharing) Car.redLine else Car.greenLine,
                bg = if (gps.sharing) Car.red.copy(alpha = .24f) else Car.green.copy(alpha = .3f),
                titleColor = if (gps.sharing) Color(0xFFF6C6CA) else Car.mint) { gps = gps.toggle() }
            CarBtn("🧭 " + "導航到集合點".tr, "{0} · 大D 只唸轉彎".trf(V2Car.MEET_PLACE.tr), "gps:nav", Modifier.weight(1f).fillMaxHeight(),
                border = Car.gold, bg = Car.gold.copy(alpha = .26f)) { gps = gps.navigate() }
        }
        Row(Modifier.padding(top = 12.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CarBtn("🎙 " + "語音回報位置".tr, "說「我快到了」，大D 送進群組對話".tr, "gps:voice", Modifier.weight(1f).fillMaxHeight()) { gps = gps.voice() }
            CarBtn("🔊 " + "唸誰快到了".tr, "不用看地圖，大D 唸給你聽".tr, "gps:who", Modifier.weight(1f).fillMaxHeight()) { gps = gps.who() }
        }
        Status(gps.status, V2Car.GPS_NOTE, "gpsStatus")
    }
}

@Composable private fun Pill(text: String, tag: String, bg: Color, border: Color, modifier: Modifier, color: Color = Color.White, size: Float = 16.32f,
                             minH: Int = 58, click: () -> Unit) {
    Box(modifier.heightIn(min = minH.dp).clip(RoundedCornerShape(14.dp)).background(bg, RoundedCornerShape(14.dp))
        .border(1.5.dp, border, RoundedCornerShape(14.dp)).touch(tag, click).padding(horizontal = 10.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center) { T(text, size, color, 900, size * 1.35f, align = TextAlign.Center) }
}

@Composable private fun CarChat(home: () -> Unit) {
    var chat by remember { mutableStateOf(V2Car.Chat()) }
    val c = chat.conv
    Mock("對話", "carChat", home) {
        Top("💬 " + "對話 · {0}".trf(c.title.tr), chat.modeTag.text(), Color(0xFFF1E2BC), Color(0xFF7A5A06), "carModeTag")
        Alert("開車安全：", V2Car.CHAT_ALERT.tr + "停車後".tr + "才展開完整對話。先切切看兩種模式 ↓".tr, strong = "停車後")
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false to "🚗 " + "行駛中".tr, true to "🅿️ " + "已停車".tr).forEach { (park, label) ->
                val sel = chat.parked == park
                Pill(label, if (park) "carPark" else "carDrive", if (sel) Car.on else Car.navy2, if (sel) Car.gold else Car.edge,
                    Modifier.weight(1f), if (sel) Color.White else Car.soft, 16.8f) { chat = chat.mode(park) }
            }
        }
        T("最近訊息（只秀 3 則重點，點一則切換）".tr, 15.2f, Car.cream, 900, 22f, Modifier.padding(top = 16.dp, bottom = 8.dp, start = 2.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            V2Car.convs.forEach { v ->
                val sel = v.key == chat.key
                val shape = RoundedCornerShape(16.dp)
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(shape).background(if (sel) Car.on else Car.navy2, shape)
                    .border(if (sel) 2.dp else 1.5.dp, if (sel) Car.gold else Car.edge, shape).touch("conv:${v.key}") { chat = chat.pick(v.key) }
                    .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(44.dp).background(when (v.key) { "mom" -> Car.red; "azhe" -> Car.azure2; else -> Car.green }, CircleShape)
                        .border(2.5.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) { T(v.mark.tr, 16f, Color.White, 900, 20f) }
                    Column(Modifier.weight(1f)) {
                        T(v.name.tr + " · " + v.group.tr, 16.8f, Color.White, 700, 22.7f, maxLines = 1)
                        T(v.text.tr, 14.4f, Car.soft, 400, 20.9f, maxLines = 1)
                    }
                    T(v.time, 12.8f, Car.note, 700, 18f)
                    if (v.unread > 0) Box(Modifier.size(22.dp).background(Car.red, CircleShape), contentAlignment = Alignment.Center) { T("${v.unread}", 12.8f, Color.White, 900, 16f) }
                }
            }
        }
        Column(Modifier.padding(top = 14.dp).fillMaxWidth().background(Color(0xFFFFF6DB), RoundedCornerShape(18.dp))
            .border(2.dp, Car.gold, RoundedCornerShape(18.dp)).padding(18.dp).testTag("carBig").semantics(mergeDescendants = true) {}) {
            T(c.name.tr + " · " + c.group.tr + " · " + c.time, 14.72f, Car.gold, 900, 21f)
            T("「" + c.text.tr + "」", 27.2f, Car.navy, 900, 39.4f, Modifier.padding(top = 4.dp))
            T(chat.bigMeta.text(), 14.08f, Color(0xFF525D6E), 700, 21f, Modifier.padding(top = 8.dp))
        }
        Row(Modifier.padding(top = 12.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CarBtn("🔊 " + "大D 唸訊息".tr, "唸誰說的＋重點，不用看螢幕".tr, "chat:read", Modifier.weight(1f).fillMaxHeight()) { chat = chat.read() }
            CarBtn("🎙 " + "語音回覆".tr, "說完先唸回給你確認，再送出".tr, "chat:voice", Modifier.weight(1f).fillMaxHeight()) { chat = chat.listen() }
        }
        T("快速回覆（一按送出，不用說話）".tr, 15.2f, Car.cream, 900, 22f, Modifier.padding(top = 16.dp, bottom = 8.dp, start = 2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            V2Car.quick.forEachIndexed { i, q ->
                val shape = RoundedCornerShape(16.dp)
                Box(Modifier.weight(1f).heightIn(min = 66.dp).clip(shape).background(Car.green.copy(alpha = .3f), shape).border(1.5.dp, Car.greenLine, shape)
                    .touch("quick:$i") { chat = chat.quickReply(q) }.padding(horizontal = 8.dp, vertical = 15.dp), contentAlignment = Alignment.Center) {
                    T(listOf("👍", "🚗", "🙏")[i] + " " + q.tr, 17.92f, Color.White, 900, 24.2f, align = TextAlign.Center)
                }
            }
        }
        chat.draftText?.let { d ->
            val shape = RoundedCornerShape(18.dp)
            Column(Modifier.padding(top = 14.dp).fillMaxWidth().background(Car.goldLine.copy(alpha = .14f), shape)
                .drawBehind {                                                                      // 金色虛線框
                    drawRoundRect(Car.gold, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(18.dp.toPx())) }
                .padding(16.dp).testTag("carDraft")) {
                T("🎙 " + "大D 聽到的回覆（還沒送出）".tr, 14.4f, Car.cream, 900, 20f)
                T("「" + d.tr + "」", 22.4f, Color.White, 900, 32.5f, Modifier.padding(top = 4.dp))
                Row(Modifier.padding(top = 13.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Pill("✓ " + "確認送出".tr, "draft:send", Car.gold, Car.gold, Modifier.weight(1f)) { chat = chat.confirm() }
                    Pill("🎙 " + "重說一次".tr, "draft:redo", Car.navy2, Car.edge, Modifier.weight(1f)) { chat = chat.redo() }
                    Pill("取消".tr, "draft:cancel", Car.navy2, Car.edge, Modifier.weight(1f)) { chat = chat.cancel() }
                }
            }
        }
        Column(Modifier.padding(top = 14.dp).fillMaxWidth().background(Car.azure.copy(alpha = .26f), RoundedCornerShape(18.dp))
            .border(1.5.dp, Car.azureLine, RoundedCornerShape(18.dp)).padding(16.dp)) {
            T(chat.callTitle.text(), 18.88f, Color.White, 700, 25f, Modifier.testTag("carCallTitle"))
            T(chat.callSub.text(), 14.72f, Car.soft, 400, 22f, Modifier.padding(top = 3.dp))
            when (chat.call) {
                V2Car.Call.RINGING -> Row(Modifier.padding(top = 13.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Pill("📞 " + "語音接聽".tr, "call:voice", Car.green, Car.green, Modifier.weight(1f)) { chat = chat.answer(false) }
                    Pill("📹 " + "視訊接聽".tr, "call:video", Car.azure, Car.azure, Modifier.weight(1f)) { chat = chat.answer(true) }
                    Pill("稍後回覆".tr, "call:later", Car.navy2, Car.edge, Modifier.weight(1f)) { chat = chat.later() }
                }
                V2Car.Call.VOICE, V2Car.Call.VIDEO -> Row(Modifier.padding(top = 13.dp)) {
                    Pill("■ " + "掛斷".tr, "call:hangup", Car.red, Car.red, Modifier.weight(1f)) { chat = chat.hangUp() }
                }
                else -> {}
            }
        }
        if (chat.parked) Column(Modifier.padding(top = 14.dp).fillMaxWidth().background(Car.navy2, RoundedCornerShape(18.dp))
            .border(1.5.dp, Car.edge, RoundedCornerShape(18.dp)).padding(16.dp).testTag("carThread")) {
            T("完整對話 · {0}".trf(c.title.tr), 17.28f, Color.White, 700, 23f)
            T("已停車才展開：長文、照片、連結都在這裡看；要打長回覆，用手機打字或繼續語音回覆。".tr, 14.08f, Car.note, 400, 21f, Modifier.padding(top = 4.dp, bottom = 8.dp))
            chat.thread.forEach { (who, text) ->
                val mine = who == "你"
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                    Column(Modifier.fillMaxWidth(.8f).wrapContentWidth(if (mine) Alignment.End else Alignment.Start), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                        if (!mine) T(who.tr, 12.8f, Car.cream, 900, 18f)
                        val shape = if (mine) RoundedCornerShape(16.dp, 4.dp, 16.dp, 16.dp) else RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp)
                        Box(Modifier.background(if (mine) Car.gold else Car.on, shape).border(1.5.dp, if (mine) Car.gold else Car.edge, shape)
                            .padding(horizontal = 13.dp, vertical = 10.dp)) { T(text.tr, 15.2f, Color.White, if (mine) 700 else 400, 22.8f) }
                    }
                }
            }
        }
        Status(chat.status, V2Car.CHAT_NOTE, "carChatStatus")
    }
}
