package com.example.wristai.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.ChatFormat
import com.example.voiceai.talkcore.TalkMsg
import com.example.wristai.ChatDirectMedia
import com.example.wristai.ui.theme.Brand
import kotlinx.coroutines.delay

/*
 * 聊天室的加強功能（使用者 2026-12-07：要比 LINE、Kakao 好用，三批一次做）：
 * 長按訊息選單（表情回應、回覆、複製、看原文、收回、刪除）、回覆引用、表情、已讀、語音訊息（說話轉文字＋翻譯＋朗讀）、
 * 搜尋聊天記錄、照片與位置牆、AI 整理重點。規則（排序、已讀、引用、搜尋）在 talkcore 的 ChatFormat，iOS 共用。
 */

/** 長按訊息的選單：上面一排表情，下面是動作。 */
@Composable
internal fun MessageMenuDialog(
    myReaction: String?,
    hasOriginal: Boolean,
    showOriginal: Boolean,
    onReact: ((String) -> Unit)?,
    onReply: (() -> Unit)?,
    onCopy: (() -> Unit)?,
    onToggleOriginal: (() -> Unit)?,
    onSpeak: (() -> Unit)?,
    onRecall: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("取消".tr) } },
        text = {
            Column {
                if (onReact != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    ChatFormat.REACTIONS.forEach { e ->
                        val on = e == myReaction
                        Text(e, fontSize = 26.sp, textAlign = TextAlign.Center,
                            modifier = Modifier.size(44.dp).clip(CircleShape)
                                .background(if (on) Brand.Cyan.copy(alpha = 0.3f) else Brand.SurfaceHigh)
                                .clickable { onDismiss(); onReact(if (on) "" else e) }.padding(top = 4.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                @Composable
                fun item(label: String, color: androidx.compose.ui.graphics.Color = Brand.Text, action: () -> Unit) =
                    Text(label, color = color, style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .clickable { onDismiss(); action() }.padding(horizontal = 8.dp, vertical = 12.dp))
                onReply?.let { item("回覆".tr, action = it) }
                onCopy?.let { item("複製".tr, action = it) }
                if (hasOriginal) onToggleOriginal?.let { item((if (showOriginal) "隱藏原文" else "看原文").tr, action = it) }
                onSpeak?.let { item("唸出來".tr, action = it) }
                onRecall?.let { item("收回".tr, action = it) }
                onDelete?.let { item("刪除".tr, Brand.Error, it) }
            }
        },
    )
}

/** 泡泡下面的表情回應（👍2 ❤️1）；點了換成／取消我的。 */
@Composable
internal fun ReactionChips(list: List<Pair<String, Int>>, mine: String?, onToggle: (String) -> Unit) {
    if (list.isEmpty()) return
    Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        list.forEach { (e, n) ->
            val on = e == mine
            Text("$e $n", style = MaterialTheme.typography.labelMedium, color = Brand.Text,
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
                    .background(if (on) Brand.Cyan.copy(alpha = 0.28f) else Brand.SurfaceHigh)
                    .border(1.dp, if (on) Brand.Cyan else Brand.SurfaceHigh, RoundedCornerShape(12.dp))
                    .clickable { onToggle(if (on) "" else e) }.padding(horizontal = 8.dp, vertical = 2.dp))
        }
    }
}

/** 回覆的泡泡上面引用的那一則（點了跳過去）。 */
@Composable
internal fun ReplyQuote(text: String, onClick: () -> Unit) {
    Row(Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(8.dp)).background(Brand.Bg.copy(alpha = 0.35f)).clickable(onClick = onClick)
        .padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(3.dp).height(32.dp).background(Brand.Cyan))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** 輸入列上面「回覆 ○○：…」，✕ 取消。 */
@Composable
internal fun ReplyBar(text: String, onCancel: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(12.dp)).background(Brand.SurfaceHigh)
        .padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(3.dp).height(30.dp).background(Brand.Cyan))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text("回覆".tr, style = MaterialTheme.typography.labelSmall, color = Brand.Cyan)
            Text(text, style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconCircleSmall(Icons.Filled.Close, "取消回覆".tr, onCancel)
    }
}

@Composable
private fun IconCircleSmall(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = Brand.TextMuted, modifier = Modifier.size(20.dp))
    }
}

/** 搜尋聊天記錄：輸入框＋「2/5」＋上一個／下一個。 */
@Composable
internal fun ChatSearchBar(query: String, onQuery: (String) -> Unit, count: Int, index: Int, onPrev: () -> Unit, onNext: () -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(query, onQuery, Modifier.weight(1f).focusRequester(focus), singleLine = true, placeholder = { Text("搜尋聊天記錄".tr, color = Brand.TextFaint) },
            shape = RoundedCornerShape(20.dp), colors = brandFieldColors())
        Text(if (query.isBlank()) "" else if (count == 0) "0" else "${index + 1}/$count", style = MaterialTheme.typography.labelMedium,
            color = Brand.TextMuted, modifier = Modifier.padding(horizontal = 6.dp))
        IconCircleSmall(Icons.Filled.KeyboardArrowUp, "上一個".tr, onPrev)
        IconCircleSmall(Icons.Filled.KeyboardArrowDown, "下一個".tr, onNext)
        IconCircleSmall(Icons.Filled.Close, "關閉搜尋".tr, onClose)
    }
}

/**
 * 語音訊息：按麥克風 → 說話（系統語音辨識，用我說的語言）→ 說完自動停（或按「完成」）→ 送出聽寫的字＋秒數。
 * 對方看到文字＋翻成他的語言，可以按「唸出來」。台語、客語系統辨識不了 → 用國語辨識。
 */
@Composable
internal fun VoiceMessageDialog(lang: String, onSend: (text: String, seconds: Int) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> granted = ok; if (!ok) onDismiss() }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.RECORD_AUDIO) }
    var partial by remember { mutableStateOf("") }
    var final by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var listening by remember { mutableStateOf(false) }
    var seconds by remember { mutableStateOf(0) }
    val started = remember { System.currentTimeMillis() }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    LaunchedEffect(listening) { while (listening) { delay(250); seconds = ((System.currentTimeMillis() - started) / 1000).toInt() } }
    if (granted) DisposableEffect(Unit) {
        val tag = when {
            lang.startsWith("nan") || lang.startsWith("hak") -> "zh-TW"
            lang == "zh" -> "zh-TW"
            else -> lang
        }
        val r = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        recognizer = r
        if (r == null || !SpeechRecognizer.isRecognitionAvailable(context)) {
            error = "這支手機沒有可用的語音辨識服務（請安裝 / 啟用 Google 語音服務）".tr
        } else {
            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { listening = true }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { listening = false }
                override fun onError(code: Int) {
                    listening = false
                    if (final == null) error = if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                        "沒聽到說話，再試一次".tr else "語音辨識失敗（{0}）".trf(code.toString())
                }
                override fun onResults(results: Bundle?) {
                    listening = false
                    final = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty().ifBlank { partial }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { partial = it }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true))
        }
        onDispose { runCatching { r?.destroy() } }
    }
    val text = final ?: partial
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { MicGlyph(if (listening) Brand.Error else Brand.Cyan) },
        title = { Text((if (final != null) "要送出這段語音嗎？" else if (listening) "說話中…" else "語音訊息").tr) },
        text = {
            Column {
                Text(error ?: text.ifBlank { "請說話，說完會自動停".tr }, style = MaterialTheme.typography.bodyLarge,
                    color = if (error != null) Brand.Error else if (text.isBlank()) Brand.TextFaint else Brand.Text)
                Spacer(Modifier.height(6.dp))
                Text(chatFormat.duration(seconds) + " · " + "對方會看到文字和翻譯，也可以唸出來".tr,
                    style = MaterialTheme.typography.labelSmall, color = Brand.TextMuted)
            }
        },
        confirmButton = {
            when {
                final != null -> TextButton({ onSend(final!!, seconds.coerceAtLeast(1)); onDismiss() }, enabled = final!!.isNotBlank()) { Text("送出".tr) }
                listening -> TextButton({ recognizer?.stopListening() }) { Text("完成".tr) }
                else -> {}
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消".tr) } },
    )
}

/** 照片與位置：這個聊天傳過的照片（格子）和位置（清單）。 */
@Composable
internal fun MediaWallDialog(photos: List<ChatDirectMedia.Photo>, locations: List<TalkMsg>, onPhoto: (ChatDirectMedia.Photo) -> Unit,
    onLocation: (TalkMsg) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("照片與位置".tr) },
        confirmButton = { TextButton(onDismiss) { Text("關閉".tr) } },
        text = {
            Column(Modifier.heightIn(max = 520.dp)) {
                if (photos.isEmpty() && locations.isEmpty()) Text("這個聊天還沒有照片或位置".tr, color = Brand.TextMuted)
                if (photos.isNotEmpty()) {
                    Text("照片 · {0}".trf(photos.size), style = MaterialTheme.typography.labelLarge, color = Brand.TextMuted)
                    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxWidth().heightIn(max = 320.dp).padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(photos, key = { it.id }) { p ->
                            val bmp = remember(p.file) { decodeThumb(p.file) }
                            Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(6.dp)).background(Brand.SurfaceHigh).clickable { onPhoto(p) }) {
                                bmp?.let { Image(it.asImageBitmap(), "照片".tr, Modifier.matchParentSizeCompat(), contentScale = ContentScale.Crop) }
                            }
                        }
                    }
                }
                if (locations.isNotEmpty()) {
                    Text("位置 · {0}".trf(locations.size), style = MaterialTheme.typography.labelLarge, color = Brand.TextMuted)
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        locations.asReversed().forEach { m ->
                            Text("📍 " + (m.place ?: "%.4f, %.4f".format(java.util.Locale.US, m.lat ?: 0.0, m.lon ?: 0.0)) + " · " + chatFormat.listTime(m.at, System.currentTimeMillis()),
                                color = Brand.Text, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onLocation(m) }.padding(vertical = 10.dp))
                        }
                    }
                }
            }
        },
    )
}

private fun Modifier.matchParentSizeCompat() = this.then(Modifier.fillMaxWidth().aspectRatio(1f))

private fun decodeThumb(f: java.io.File): android.graphics.Bitmap? = runCatching {
    val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeFile(f.path, o)
    var s = 1
    while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= 240) s *= 2
    android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = s })
}.getOrNull()

/** AI 整理重點的結果（整理中／結果／錯誤），可以複製。 */
@Composable
internal fun SummaryDialog(result: String?, error: String?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("AI 整理重點".tr) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text(error ?: result ?: "整理中…".tr, color = if (error != null) Brand.Error else Brand.Text, style = MaterialTheme.typography.bodyMedium)
                if (result != null) {
                    Spacer(Modifier.height(8.dp))
                    Text("AI 整理的內容可能有誤，請以原訊息為準。".tr, style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint)
                }
            }
        },
        confirmButton = {
            if (result != null) TextButton({ copyText(context, result) }) { Text("複製".tr) }
        },
        dismissButton = { TextButton(onDismiss) { Text("關閉".tr) } },
    )
}

internal fun copyText(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("chat", text))
    android.widget.Toast.makeText(context, "已複製".tr, android.widget.Toast.LENGTH_SHORT).show()
}
