package com.example.wristai.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.TalkGroup
import com.example.voiceai.talkcore.TalkMsg
import com.example.wristai.RemoteTalk
import com.example.wristai.ui.theme.Brand
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 聊天室的尺寸都在這裡（泡泡寬度、圓角、間距），不要散在各處。 */
internal object ChatTokens {
    val BubbleMax = 260.dp
    val MediaMax = 230.dp
    val Avatar = 36.dp
    val AvatarGap = 8.dp
    val Corner = 18.dp
    val Tail = 4.dp
    val RunGap = 8.dp
    val InRunGap = 2.dp
    val MetaGap = 4.dp
    val MediaCorner = 14.dp
    /** 聊天室底色要蓋住首頁的裝飾背景（台灣點陣、梅花），字才清楚。 */
    const val BackdropAlpha = 0.94f
}

internal fun chatTime(at: Long): String = SimpleDateFormat("HH:mm", Locale.US).format(Date(at))

/**
 * 一列訊息的外框（文字、語音、貼圖、照片、位置共用）：
 * 別人的在左邊（一串的第一則才有頭貼、群組名字），自己的在右邊；
 * 時間＋已讀緊貼內容底邊（自己的在左、別人的在右）；表情膠囊、傳送狀態在內容下面。
 * 要不要頭貼、要不要時間由 talkcore 的 ChatFormat.layout 決定。
 */
@Composable
internal fun MessageRow(
    mine: Boolean,
    first: Boolean,
    name: String? = null,
    avatar: (@Composable () -> Unit)? = null,
    time: String? = null,
    readLabel: String? = null,
    below: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(top = if (first) ChatTokens.RunGap else ChatTokens.InRunGap),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        if (!mine) {
            if (first && avatar != null) avatar() else Spacer(Modifier.width(ChatTokens.Avatar))
            Spacer(Modifier.width(ChatTokens.AvatarGap))
        }
        Column(Modifier.weight(1f, fill = false), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            if (!mine && first && name != null) Text(name, style = MaterialTheme.typography.labelSmall, color = Brand.TextMuted,
                modifier = Modifier.padding(start = 2.dp, bottom = 2.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                if (mine) MessageMeta(time, readLabel, mine = true)
                Box(Modifier.weight(1f, fill = false)) { content() }
                if (!mine) MessageMeta(time, readLabel, mine = false)
            }
            below?.invoke()
        }
    }
}

/** 時間（和已讀）：小字、貼著泡泡底邊。 */
@Composable
private fun MessageMeta(time: String?, readLabel: String?, mine: Boolean) {
    if (time == null && readLabel == null) return
    Column(Modifier.padding(horizontal = ChatTokens.MetaGap), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        readLabel?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Brand.Cyan) }
        time?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint) }
    }
}

/** 系統訊息（加入、改名、移出…）：置中小字。 */
@Composable
internal fun SystemLine(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
}

/** 泡泡形狀：一串的第一則有尖角（自己的在右上、別人的在左上），其他四角都圓。 */
internal fun bubbleShape(mine: Boolean, first: Boolean): RoundedCornerShape {
    val c = ChatTokens.Corner
    val tail = if (first) ChatTokens.Tail else c
    return if (mine) RoundedCornerShape(c, tail, c, c) else RoundedCornerShape(tail, c, c, c)
}

/** 訊息內容：依種類畫（文字、語音、貼圖、位置、群組通話、視訊邀請、已收回）。外框由 [MessageRow] 負責。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MessageContent(
    g: TalkGroup,
    m: TalkMsg,
    mine: Boolean,
    first: Boolean,
    who: String,
    quote: String? = null,
    onQuote: () -> Unit = {},
    onLongPress: (() -> Unit)? = null,
    highlight: Boolean = false,
    onJoinVideo: (() -> Unit)? = null,
) {
    val press = if (onLongPress != null) Modifier.combinedClickable(onClick = {}, onLongClick = onLongPress, onLongClickLabel = "訊息選單".tr) else Modifier
    val shape = bubbleShape(mine, first)
    val ring = if (highlight) Modifier.border(2.dp, Brand.Warning, shape) else Modifier
    when (m.kind) {
        "sticker" -> Column(ring.then(press)) {
            quote?.let { ReplyQuote(it, onQuote) }
            Text(m.sticker?.removePrefix("e:").orEmpty(), fontSize = 56.sp)
        }
        "location" -> LocationCard(m, ring.then(press))
        "call" -> NoticeCard(Brand.Success) {
            Text("{0} 開始了群組通話".trf(if (mine) "我".tr else who), style = MaterialTheme.typography.titleSmall, color = Brand.Text)
            val context = LocalContext.current
            val room = m.room; val code = m.code
            if (!mine && System.currentTimeMillis() - m.at < 3 * 3_600_000L && room != null && code != null) {
                Spacer(Modifier.height(6.dp))
                GhostButton("加入通話".tr, { RemoteTalk.joinGroupCall(context, g, room, code) }, tint = Brand.Success)
            }
        }
        // 視訊邀請：邀請還有效時（呼叫端判斷，onJoinVideo 非 null）可以直接按「加入視訊」
        "video" -> NoticeCard(Brand.Cyan) {
            // 結束或取消後在後面加「・已結束／・已取消」，不再一直像還在邀請（使用者 2026-12-08）
            val status = chatFormat.videoStatus(m)
            Text("{0} 邀請視訊".trf(if (mine) "我".tr else who) + (status?.let { "・$it" } ?: ""),
                style = MaterialTheme.typography.titleSmall, color = if (status != null) Brand.TextMuted else Brand.Text)
            if (!mine && onJoinVideo != null && status == null) {
                Spacer(Modifier.height(6.dp))
                GhostButton("加入視訊".tr, onJoinVideo, tint = Brand.Cyan)
            }
        }
        else -> Column(Modifier.widthIn(max = ChatTokens.BubbleMax).then(ring).clip(shape)
            .background(if (mine) Brand.Cyan.copy(alpha = 0.22f) else Brand.SurfaceHigh)
            .then(press).padding(horizontal = 12.dp, vertical = 9.dp)) {
            quote?.let { ReplyQuote(it, onQuote) }
            if (m.kind == "voice") VoiceHeader(m)
            Text(if (m.kind == "recalled") "已收回".tr else m.translated ?: m.text.orEmpty(),
                style = MaterialTheme.typography.bodyLarge, color = if (m.kind == "recalled") Brand.TextMuted else Brand.Text)
            if (m.translated != null) Text(m.text.orEmpty(), style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
        }
    }
}

/** 語音訊息上面那行：🎤 語音 0:07　▶ 唸出來。 */
@Composable
private fun VoiceHeader(m: TalkMsg) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(18.dp)) { MicGlyph(Brand.Cyan, 18.dp) }
        Text(" " + "語音".tr + " " + chatFormat.duration(m.dur), style = MaterialTheme.typography.labelMedium, color = Brand.Cyan,
            modifier = Modifier.weight(1f, fill = false))
        val say = m.translated ?: m.text
        if (say != null) Text("  ▶ " + "唸出來".tr, style = MaterialTheme.typography.labelMedium, color = Brand.Cyan,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                val src = com.example.wristai.Settings.translateSource(context)
                com.example.wristai.Speaker.speak(context, say, if (m.translated != null) src else (m.src ?: m.lang.ifBlank { src }))
            }.padding(4.dp))
    }
}

@Composable
private fun LocationCard(m: TalkMsg, modifier: Modifier) {
    val context = LocalContext.current
    Column(Modifier.widthIn(max = ChatTokens.BubbleMax).then(modifier).clip(RoundedCornerShape(ChatTokens.MediaCorner)).background(Brand.SurfaceHigh)
        .clickable {
            val lat = m.lat ?: return@clickable; val lon = m.lon ?: return@clickable
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon"))) }
                .onFailure { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=$lat,$lon"))) }
        }.padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.LocationOn, null, tint = Brand.Error, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(6.dp))
            Text(m.place ?: "位置".tr, style = MaterialTheme.typography.titleSmall, color = Brand.Text)
        }
        Text("%.5f, %.5f".format(Locale.US, m.lat ?: 0.0, m.lon ?: 0.0) + (m.acc?.let { " · ±${it} m" } ?: ""),
            style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint)
        Text("點了開地圖".tr, style = MaterialTheme.typography.labelSmall, color = Brand.Cyan)
    }
}

/** 群組通話、視訊邀請這類卡片：淡色底＋框。 */
@Composable
private fun NoticeCard(tint: androidx.compose.ui.graphics.Color, content: @Composable () -> Unit) {
    Column(Modifier.widthIn(max = ChatTokens.BubbleMax).clip(RoundedCornerShape(16.dp)).background(tint.copy(alpha = 0.14f))
        .border(1.dp, tint.copy(alpha = 0.5f), RoundedCornerShape(16.dp)).padding(14.dp)) { content() }
}
