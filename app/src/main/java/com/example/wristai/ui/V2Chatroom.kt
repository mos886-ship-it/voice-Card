package com.example.wristai.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.TalkMsg
import com.example.wristai.ChatMessageOutbox

/**
 * 專屬聊天室（chatroom-spec.md，2026-12-18）的零件：色票、山景紙本背景、尾羽斜切氣泡、字幕帶、
 * 頂欄、語言列、佈告條、貼圖／語音列。V2LiveChat 用它畫正式版聊天室。
 */
internal object RoomInk {
    val ground = Color(0xFFF8F1DF)
    val other = Color(0xFFFFFCF3)
    val otherLine = Color(0xFFE7DCC2)
    val otherInk = Color(0xFF2B2B26)          // 深墨
    val mine = Color(0xFFEAF1F3)
    val mineLine = Color(0xFFB9CED7)
    val mineInk = Color(0xFF22333B)           // 深藍墨
    val band = Color(0xFFF3F8FA)              // 字幕帶：自己氣泡色淡一階
    val boardFrame = Color(0xFFDCC7A8)
    val boardFill = Color(0xFFF3E8D2)
    val danger = Color(0xFFB94A52)            // 未讀點與失敗
    val gold = Color(0xFFB8860B)              // 送出、藍鵲眼（不作大面積底）
    val hillFar = Color(0xFFC3D8E1)
    val hillMid = Color(0xFFA9C6D4)
}

/** 山景紙本：遠山在頂部與底部淡出、中段素紙；固定不捲；霧面遮罩壓在主題背景上（換主題仍可讀）。 */
internal fun Modifier.chatBackdrop(): Modifier = drawBehind {
    drawRect(RoomInk.ground, alpha = .90f)                   // 紙本霧面遮罩
    val w = size.width
    val h = size.height
    // 頂部：遠山（18%）
    run {
        val p = Path()
        p.moveTo(0f, h * .085f)
        p.quadraticBezierTo(w * .16f, h * .028f, w * .36f, h * .070f)
        p.quadraticBezierTo(w * .55f, h * .015f, w * .74f, h * .062f)
        p.quadraticBezierTo(w * .90f, h * .030f, w, h * .078f)
        p.lineTo(w, 0f); p.lineTo(0f, 0f); p.close()
        drawPath(p, RoomInk.hillFar, alpha = .22f)
    }
    run {
        val p = Path()
        p.moveTo(0f, h * .105f)
        p.quadraticBezierTo(w * .22f, h * .060f, w * .46f, h * .098f)
        p.quadraticBezierTo(w * .70f, h * .050f, w, h * .100f)
        p.lineTo(w, h * .04f); p.lineTo(0f, h * .04f); p.close()
        drawPath(p, RoomInk.hillMid, alpha = .14f)
    }
    // 底部：近山霧面（淡出）
    run {
        val p = Path()
        p.moveTo(0f, h)
        p.lineTo(0f, h * .945f)
        p.quadraticBezierTo(w * .26f, h * .905f, w * .52f, h * .952f)
        p.quadraticBezierTo(w * .78f, h * .985f, w, h * .940f)
        p.lineTo(w, h); p.close()
        drawPath(p, RoomInk.hillFar, alpha = .18f)
    }
    run {
        val p = Path()
        p.moveTo(0f, h)
        p.lineTo(0f, h * .972f)
        p.quadraticBezierTo(w * .30f, h * .940f, w * .60f, h * .978f)
        p.quadraticBezierTo(w * .82f, h * .995f, w, h * .962f)
        p.lineTo(w, h); p.close()
        drawPath(p, RoomInk.hillMid, alpha = .12f)
    }
}

/** 尾羽斜切氣泡：圓角 16dp；自己右下、對方左下收成羽片斜切（約 10dp），不用尖三角。 */
internal fun featherShape(mine: Boolean, rPx: Float, cutPx: Float): Shape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    moveTo(rPx, 0f)
    lineTo(w - rPx, 0f)
    quadraticBezierTo(w, 0f, w, rPx)
    if (mine) {
        lineTo(w, h - cutPx)
        lineTo(w - cutPx, h)
        lineTo(rPx, h)
        quadraticBezierTo(0f, h, 0f, h - rPx)
    } else {
        lineTo(w, h - rPx)
        quadraticBezierTo(w, h, w - rPx, h)
        lineTo(cutPx, h)
        lineTo(0f, h - cutPx)
    }
    lineTo(0f, rPx)
    quadraticBezierTo(0f, 0f, rPx, 0f)
    close()
}

internal sealed interface RoomLine {
    val key: String
    data class Day(val label: String, override val key: String) : RoomLine
    data class Msg(val m: TalkMsg, val first: Boolean, val showTime: Boolean) : RoomLine {
        override val key get() = "m" + m.seq
    }
    data class Queued(val e: ChatMessageOutbox.Entry) : RoomLine {
        override val key get() = "q" + e.id
    }
    /** 通話紀錄小卡（未接／已接／撥出，照時間排在訊息之間）。 */
    data class Call(val e: com.example.wristai.CallLogEntry) : RoomLine {
        override val key get() = "c" + e.id
    }
}

/** 語言代碼 → 畫面用的語言名（不顯示模型名）。 */
internal fun roomLangName(tag: String?): String = when (tag?.substringBefore('-')?.substringBefore('_')?.lowercase()) {
    "zh", "cmn" -> "國語"
    "nan" -> "台語"
    "hak" -> "客語"
    "yue" -> "廣東話"
    "en" -> "English"
    "ko" -> "한국어"
    "ja" -> "日本語"
    "vi" -> "Tiếng Việt"
    else -> tag.orEmpty()
}

/** 台語／客語／廣東話 → 連網翻譯（大D）；其他 → 離線翻譯。 */
internal fun roomOnline(tag: String?): Boolean =
    tag?.substringBefore('-')?.substringBefore('_')?.lowercase() in setOf("nan", "hak", "yue")

/** 對方頭像（32dp，圓形，成員專屬色降飽和）。 */
@Composable internal fun RoomAvatar(name: String, tint: Color, size: Int = 32) {
    Box(Modifier.size(size.dp).background(tint.copy(alpha = .55f), CircleShape).border(1.dp, Paper.line, CircleShape),
        contentAlignment = Alignment.Center) {
        Label(name.trim().take(1).ifBlank { "?" }, 13f, Paper.card, 900, literal = true)
    }
}

/** 頂欄：返回＋頭像 40dp＋名稱 17sp＋副列 12sp＋（通話／視訊／更多）；下緣一條淡山線。 */
@Composable internal fun RoomHeader(
    title: String, sub: String, onBack: () -> Unit, onCall: () -> Unit, onVideo: () -> Unit, onMore: () -> Unit,
    showCall: Boolean = true, showVideo: Boolean = true, showMore: Boolean = true,
    avatar: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(44.dp).touch("liveChatBack", onBack), contentAlignment = Alignment.Center) {
                Label("‹", 22f, Paper.navy, 400, literal = true)
            }
            if (avatar != null) avatar() else Box(Modifier.size(40.dp).background(Paper.inset, CircleShape)
                .border(1.dp, Paper.line, CircleShape), contentAlignment = Alignment.Center) {
                Label(title.trim().take(1).ifBlank { "?" }, 16f, Paper.navy, 900, literal = true)
            }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Label(title, 17f, Paper.navy, 900, 24f, literal = true, maxLines = 1)
                if (sub.isNotBlank()) Label(sub, 12f, Paper.muted, 400, 18f, literal = true, maxLines = 1)
            }
            if (showCall) Box(Modifier.size(44.dp).touch("roomCall", onCall), contentAlignment = Alignment.Center) {
                Label("📞", 17f, Paper.navy, 400, literal = true)
            }
            if (showVideo) Box(Modifier.size(44.dp).touch("roomVideo", onVideo), contentAlignment = Alignment.Center) {
                Label("🎥", 17f, Paper.navy, 400, literal = true)
            }
            if (showMore) Box(Modifier.size(44.dp).touch("roomMore", onMore), contentAlignment = Alignment.Center) {
                Label("⋮", 20f, Paper.navy, 400, literal = true)
            }
        }
        // 頂欄下緣淡山線（遠山剪影 7dp、#C3D8E1；唯一裝飾）
        Canvas(Modifier.fillMaxWidth().height(7.dp)) {
            val p = Path()
            p.moveTo(0f, size.height)
            p.lineTo(size.width * .16f, size.height * .22f)
            p.lineTo(size.width * .30f, size.height * .72f)
            p.lineTo(size.width * .48f, 0f)
            p.lineTo(size.width * .66f, size.height * .66f)
            p.lineTo(size.width * .84f, size.height * .26f)
            p.lineTo(size.width, size.height)
            p.close()
            drawPath(p, RoomInk.hillFar)
        }
    }
}

/** 語言列：只在雙方語言不同時出現（我的語言 ⇄ 對方語言＋翻譯來源狀態）。 */
@Composable internal fun LangBar(my: String?, other: String?, online: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(roomLangName(my) + " ⇄ " + roomLangName(other) + " · " + if (online) "連網翻譯（大D）".tr else "離線翻譯".tr,
            12f, Paper.muted, 500, 18f, literal = true)
    }
}

/** 群組佈告入口條（木框紙條；可收合）。 */
@Composable internal fun BoardStrip(text: String, onOpen: () -> Unit, onCollapse: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(Paper.round(10.dp))
        .background(RoomInk.boardFill, Paper.round(10.dp)).border(1.dp, RoomInk.boardFrame, Paper.round(10.dp))
        .touch("roomBoard", onOpen).padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Label("📌 " + "佈告".tr + "：" + text, 14f, Paper.navy, 700, 20f, modifier = Modifier.weight(1f), maxLines = 1, literal = true)
        Box(Modifier.size(32.dp).touch("roomBoardClose", onCollapse), contentAlignment = Alignment.Center) {
            Label("×", 16f, Paper.muted, 400, literal = true)
        }
    }
}

/**
 * 氣泡（對方：暖白紙片；自己：淡藍紙片；尾羽斜切）。已讀／送達小字在「自己氣泡左下外側」，
 * 不在氣泡內。時間在氣泡外側下方（11sp）。群組才顯示名字（12sp）＋頭像 32dp。
 */
@Composable internal fun RoomBubble(
    mine: Boolean, name: String = "", showName: Boolean = false, showAvatar: Boolean = false, avatarTint: Color = Paper.blue,
    time: String? = null, state: String? = null, danger: Boolean = false,
    maxFrac: Float = .76f, onStateClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null, reaction: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = featherShape(mine, with(LocalDensity.current) { 16.dp.toPx() }, with(LocalDensity.current) { 10.dp.toPx() })
    val maxW = (LocalConfiguration.current.screenWidthDp * maxFrac).dp
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, if (mine) Alignment.End else Alignment.Start),
        verticalAlignment = Alignment.Top) {
        if (!mine && showAvatar) RoomAvatar(name, avatarTint)
        Column(Modifier.widthIn(max = maxW), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            if (!mine && showName) {
                Label(name, 12f, Paper.muted, 700, 18f, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp), literal = true)
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (mine && (state != null || time != null)) {
                    Column(horizontalAlignment = Alignment.End, modifier = if (onStateClick != null) Modifier.touch("bubbleState", onStateClick) else Modifier) {
                        if (state != null) Label(state, 11f, if (danger) RoomInk.danger else Paper.muted, 400, 16f, literal = true)
                        if (time != null) Label(time, 11f, Paper.muted, 400, 16f, literal = true)
                    }
                }
                Box(Modifier.clip(shape).background(if (mine) RoomInk.mine else RoomInk.other, shape)
                    .border(1.dp, if (mine) RoomInk.mineLine else RoomInk.otherLine, shape)
                    .then(if (onLongClick != null) Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { onLongClick() }) } else Modifier)
                    .padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Column(content = content)
                }
                if (!mine && time != null) {
                    Label(time, 11f, Paper.muted, 400, 16f, modifier = Modifier.padding(bottom = 2.dp), literal = true)
                }
            }
            if (!reaction.isNullOrBlank()) {
                Box(Modifier.padding(top = 2.dp).clip(Paper.pill).background(Paper.card).border(1.dp, Paper.line, Paper.pill)
                        .padding(horizontal = 8.dp, vertical = 2.dp)) {
                    Label(reaction, 14f, Paper.navy, 400, 18f, literal = true)
                }
            }
        }
        if (mine && showAvatar) RoomAvatar(name, avatarTint)
    }
}

/** 翻譯字幕帶：原文在上、淡藍字幕帶在下（同一氣泡內以 1px 淡線分隔）；譯文 15sp。 */
@Composable internal fun SubtitleBand(text: String, online: Boolean) {
    Spacer(Modifier.height(6.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(RoomInk.mineLine.copy(alpha = .45f)))
    Spacer(Modifier.height(5.dp))
    Box(Modifier.fillMaxWidth().clip(Paper.round(8.dp)).background(RoomInk.band, Paper.round(8.dp)).padding(horizontal = 8.dp, vertical = 6.dp)) {
        Column {
            Label(text, 15f, RoomInk.mineInk, 500, 22f, literal = true)
            if (online) Label("連網翻譯（大D）".tr, 11f, Paper.muted, 400, 16f, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** 貼圖：無氣泡底、透明底、最大 160dp。 */
@Composable internal fun StickerBubble(mine: Boolean, sticker: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(0.dp, if (mine) Alignment.End else Alignment.Start)) {
        Label(sticker.removePrefix("e:"), 56f, Paper.navy, 400, modifier = Modifier.widthIn(max = 160.dp), literal = true)
    }
}

/** 語音訊息：波形＋時長＋逐字稿＋譯文（預設只展開譯文；點「原文」展開）。 */
@Composable internal fun VoiceBody(dur: Int?, transcript: String?, shown: Boolean, onToggle: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // 波形（無原始波形資料 → 固定示意柱）
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf(8, 14, 20, 12, 18, 10, 16, 9).forEach { h ->
                Box(Modifier.width(2.dp).height(h.dp).background(Paper.muted.copy(alpha = .55f), Paper.round(1.dp)))
            }
        }
        Label(chatFormatDuration(dur), 12f, Paper.muted, 500, 18f, literal = true)
        Box(Modifier.size(36.dp).touch("voiceToggle", onToggle), contentAlignment = Alignment.Center) {
            Label(if (shown) "原文 ▲" else "原文 ▼", 11f, Paper.muted, 500, 16f, literal = true)
        }
    }
    if (shown && !transcript.isNullOrBlank()) {
        Label(transcript, 16f, RoomInk.otherInk, 400, 23f, literal = true)
    }
}

private fun chatFormatDuration(sec: Int?): String = (sec ?: 0).let { "${it / 60}:" + (it % 60).toString().padStart(2, '0') }
