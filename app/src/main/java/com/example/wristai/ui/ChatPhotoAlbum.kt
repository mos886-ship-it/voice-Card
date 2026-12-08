package com.example.wristai.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.PhotoAlbum
import com.example.wristai.ChatDirectMedia
import com.example.wristai.ui.theme.Brand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

/** 讀照片縮圖（聊天照片本來就不大；[sample] 越大越省記憶體）。 */
@Composable
private fun rememberPhotoBitmap(file: File, sample: Int): ImageBitmap? {
    var image by remember(file, sample) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(file, sample) {
        image = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap() }.getOrNull()
        }
    }
    return image
}

@Composable
private fun AlbumCell(file: File, modifier: Modifier) {
    val image = rememberPhotoBitmap(file, 4)
    Box(modifier.background(Brand.SurfaceHigh)) {
        image?.let { Image(it, "照片".tr, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/**
 * 一次送好幾張照片：聊天室只放一個方格泡泡（使用者 2026-12-08，照 Kakao），排法照 talkcore [PhotoAlbum.rows]。
 * 點一張 → 全螢幕從那張開始左右滑；長按 → 訊息操作（刪除／收回整組）。
 */
@Composable
internal fun ChatPhotoAlbum(photos: List<ChatDirectMedia.Photo>, names: Map<String, String>, sending: Set<String>,
                            retry: () -> Unit, cancel: () -> Unit, openActions: () -> Unit, actions: @Composable () -> Unit) {
    var open by remember { mutableStateOf<Int?>(null) }
    val mine = photos.first().sender == null
    val gap = 2.dp
    val width = ChatTokens.MediaMax + 40.dp
    val cell = (width - gap * 2) / 3
    Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        Column(Modifier.width(width).clip(RoundedCornerShape(ChatTokens.MediaCorner)), verticalArrangement = Arrangement.spacedBy(gap)) {
            var index = 0
            for (n in PhotoAlbum.rows(photos.size)) {
                Row(Modifier.fillMaxWidth().height(cell), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    repeat(n) {
                        val i = index++
                        AlbumCell(photos[i].file, Modifier.weight(1f).height(cell).combinedClickable(
                            onClick = { open = i }, onLongClickLabel = "訊息操作".tr, onLongClick = openActions))
                    }
                }
            }
        }
        Box { actions() }
        // 自己送的：整組的傳送狀態寫一行，重傳／取消一起
        if (mine) {
            val waiting = photos.filter { it.eligiblePeers.isNotEmpty() && !it.cancelled }
            if (waiting.isNotEmpty()) {
                val busy = waiting.any { it.id in sending }
                Text((if (busy) "傳送中 {0}／{1}" else "無法送出 {0}／{1} 張").trf(photos.size - waiting.size, photos.size),
                    Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelSmall, color = Brand.TextMuted)
                Row {
                    if (!busy) TextButton(retry) { Text("重傳".tr) }
                    TextButton(cancel) { Text("取消傳送".tr) }
                }
            }
        }
    }
    open?.let { start ->
        val who = photos.first().sender?.let { names[it] ?: it } ?: "我".tr
        ChatPhotoViewer(photos.map { it.file }, start, who, saveable = !mine, onDismiss = { open = null })
    }
}

/** 全螢幕看照片：左右滑、下面縮圖列與「第 N 張，共 M 張」、存到相簿（照 Kakao）。 */
@Composable
internal fun ChatPhotoViewer(files: List<File>, start: Int, who: String, saveable: Boolean, onDismiss: () -> Unit) {
    val pager = rememberPagerState(initialPage = start.coerceIn(0, (files.size - 1).coerceAtLeast(0))) { files.size }
    val strip = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val save = rememberSaveChatPhotos()
    LaunchedEffect(pager.currentPage) { strip.animateScrollToItem((pager.currentPage - 2).coerceAtLeast(0)) }
    val time = remember(files) { files.maxOfOrNull { it.lastModified() } ?: 0L }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("←", Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onDismiss).padding(12.dp), color = Color.White, fontSize = 24.sp)
                Column(Modifier.weight(1f)) {
                    Text(who, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(SimpleDateFormat("yyyy/MM/dd HH:mm", com.example.voiceai.shared.I18n.locale).format(Date(time)),
                        color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
                }
            }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
                val image = rememberPhotoBitmap(files[page], 1)
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    image?.let { Image(it, "照片".tr, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                }
            }
            if (files.size > 1) {
                LazyRow(state = strip, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    itemsIndexed(files, key = { _, f -> f.path }) { i, f ->
                        val selected = i == pager.currentPage
                        AlbumCell(f, Modifier.size(52.dp).clip(RoundedCornerShape(6.dp))
                            .then(if (selected) Modifier.border(BorderStroke(2.dp, Brand.Accent), RoundedCornerShape(6.dp)) else Modifier)
                            .clickable { scope.launch { pager.animateScrollToPage(i) } })
                    }
                }
                Text("第 {0} 張，共 {1} 張".trf(pager.currentPage + 1, files.size), Modifier.fillMaxWidth().padding(top = 8.dp),
                    color = Color.White, style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.End) {
                if (saveable) {
                    if (files.size > 1) TextButton({ save(files) }) { Text("全部存到相簿".tr, color = Color.White) }
                    TextButton({ save(listOf(files[pager.currentPage])) }) { Text("存到相簿".tr, color = Color.White) }
                }
                TextButton(onDismiss) { Text("完成".tr, color = Color.White) }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
