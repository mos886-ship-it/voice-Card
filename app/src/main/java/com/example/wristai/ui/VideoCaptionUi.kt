package com.example.wristai.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.VideoCaptionHistory
import com.example.wristai.CallVideoCaptions
import com.example.wristai.ChatDirectVideo
import com.example.wristai.TranslateLangs
import com.example.wristai.TranslateScene
import kotlinx.coroutines.delay

@Composable
internal fun VideoCaptionPanel(video: ChatDirectVideo, showLines: Boolean = true) {
    val captions = video.captions
    val status by captions.status.collectAsState()
    val target by captions.language.collectAsState()
    val lines by captions.lines.collectAsState()
    val enabled = status != CallVideoCaptions.Status.OFF
    var menu by remember { mutableStateOf(false) }
    var languages by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    val latest = lines.asReversed().distinctBy { it.speaker }.take(2).asReversed()

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (enabled && showLines) for (line in latest) key(line.speaker, line.caption.id) {
            var visible by remember { mutableStateOf(SystemClock.elapsedRealtime() - line.receivedAtMs < 7_000L) }
            LaunchedEffect(line) {
                delay((7_000L - (SystemClock.elapsedRealtime() - line.receivedAtMs)).coerceAtLeast(0L))
                visible = false
            }
            if (visible) CaptionLine(video, line, target, live = true)
        }
        if (status == CallVideoCaptions.Status.UNAVAILABLE) {
            Text("本機語音辨識目前無法使用，仍可看其他人的字幕。".tr,
                Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xDB000000)).padding(8.dp), color = Color.White)
        }
        Box {
            VideoButton("字幕".tr, background = if (enabled) Color(0xEE315F5C) else VideoButtonBg, compact = true) {
                menu = true
            }
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text((if (enabled) "關閉字幕" else "開啟字幕").tr) }, onClick = {
                    captions.setEnabled(!enabled)
                    menu = false
                })
                DropdownMenuItem(text = { Text("字幕語言：{0}".trf(TranslateLangs.name(target, target = true))) }, onClick = {
                    languages = true
                    menu = false
                })
                DropdownMenuItem(text = { Text("最近字幕".tr) }, enabled = lines.isNotEmpty(), onClick = {
                    history = true
                    menu = false
                })
                if (status == CallVideoCaptions.Status.UNAVAILABLE) {
                    Text("本機語音辨識目前無法使用，仍可看其他人的字幕。".tr, Modifier.padding(12.dp))
                } else if (!enabled || lines.isEmpty()) {
                    Text("請參與者各自開啟字幕，即可分享辨識文字。".tr, Modifier.padding(12.dp))
                }
            }
        }
    }
    if (languages) TranslateLangSheet(source = false, current = target, onDismiss = { languages = false }) {
        captions.setLanguage(it)
        languages = false
    }
    if (history) AlertDialog(
        onDismissRequest = { history = false },
        title = { Text("最近字幕".tr) },
        text = {
            LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(lines.asReversed(), key = { "${it.speaker}:${it.caption.id}" }) { line ->
                    CaptionLine(video, line, target, live = false)
                }
            }
        },
        confirmButton = { TextButton({ history = false }) { Text("關閉".tr) } },
    )
}

@Composable
private fun CaptionLine(video: ChatDirectVideo, line: VideoCaptionHistory.Line, target: String, live: Boolean,
    showSpeaker: Boolean = true, small: Boolean = false) {
    val context = LocalContext.current
    val caption = line.caption
    val source = TranslateLangs.mlkitOf(caption.lang)
    val shown by produceState<String?>(null, caption, target) {
        value = null
        if (source != null && source != target) value = TranslateScene.translate(context, caption.text, source, target)
    }
    val speaker = if (line.speaker == null) "我".tr else
        video.media.group.members.firstOrNull { it.id == line.speaker }?.name?.takeIf(String::isNotBlank) ?: "對方".tr
    val text = if (showSpeaker) "{0}：{1}".trf(speaker, shown ?: caption.text) else shown ?: caption.text
    if (live) {
        Text(text, Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xDB000000)).padding(if (small) 4.dp else 8.dp),
            color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis,
            fontSize = if (small) 11.sp else androidx.compose.ui.unit.TextUnit.Unspecified, lineHeight = if (small) 14.sp else androidx.compose.ui.unit.TextUnit.Unspecified)
    } else {
        Column {
            Text(text)
            if (shown != null && shown != caption.text) Text(caption.text, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * 字幕放在說話的人自己的視訊框底部（使用者 2026-12-08：視訊有兩個框，自己的字幕要放在自己的框裡）。
 * speaker：null＝我，其他是對方的 id（跟 remote 的 key 一樣）。小框用小字。
 */
@Composable
internal fun VideoTileCaption(video: ChatDirectVideo, speaker: String?, modifier: Modifier, small: Boolean = false) {
    val captions = video.captions
    val status by captions.status.collectAsState()
    if (status == CallVideoCaptions.Status.OFF) return
    val target by captions.language.collectAsState()
    val lines by captions.lines.collectAsState()
    val line = lines.lastOrNull { it.speaker == speaker } ?: return
    key(line.speaker, line.caption.id) {
        var visible by remember { mutableStateOf(SystemClock.elapsedRealtime() - line.receivedAtMs < 7_000L) }
        LaunchedEffect(line) {
            delay((7_000L - (SystemClock.elapsedRealtime() - line.receivedAtMs)).coerceAtLeast(0L))
            visible = false
        }
        if (visible) Box(modifier, contentAlignment = Alignment.BottomCenter) {
            CaptionLine(video, line, target, live = true, showSpeaker = false, small = small)
        }
    }
}
