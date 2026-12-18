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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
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
                            retry: () -> Unit, cancel: () -> Unit, openActions: () -> Unit, actions: @Composable () -> Unit,
                            onDelete: ((ChatDirectMedia.Photo) -> Unit)? = null, onEditSend: ((File, String) -> Unit)? = null) {
    var open by remember { mutableStateOf<Int?>(null) }
    val mine = photos.first().sender == null
    val gap = 2.dp
    Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        // 每格都是正方形：一行 2 張的格子比較大（原本跟 3 張同高，直的照片只剩上半，使用者 2026-12-08「下方照片會被截斷」）
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.widthIn(max = ChatTokens.MediaMax + 40.dp)) {
            val width = maxWidth
            Column(Modifier.width(width).clip(RoundedCornerShape(ChatTokens.MediaCorner)), verticalArrangement = Arrangement.spacedBy(gap)) {
                var index = 0
                for (n in PhotoAlbum.rows(photos.size)) {
                    val cell = (width - gap * (n - 1)) / n
                    Row(Modifier.fillMaxWidth().height(cell), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        repeat(n) {
                            val i = index++
                            AlbumCell(photos[i].file, Modifier.weight(1f).height(cell).combinedClickable(
                                onClick = { open = i }, onLongClickLabel = "訊息操作".tr, onLongClick = openActions))
                        }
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
        ChatPhotoViewer(photos.map { it.file }, start, who, onDismiss = { open = null },
            onDelete = onDelete?.let { del -> { i: Int -> photos.getOrNull(i)?.let(del); if (photos.size <= 1) open = null } }, onEditSend = onEditSend)
    }
}

/**
 * 全螢幕看照片（照 Kakao／三星相簿）：左右滑、上面送件人與時間、下面縮圖列與「第 N 張，共 M 張」，
 * 最下面一排：存到相簿、分享、刪除（使用者 2026-12-08）。
 */
@Composable
internal fun ChatPhotoViewer(files: List<File>, start: Int, who: String, onDismiss: () -> Unit, onDelete: ((Int) -> Unit)? = null,
                             onEditSend: ((File, String) -> Unit)? = null, onGrid: (() -> Unit)? = null) {
    if (files.isEmpty()) { onDismiss(); return }
    val context = androidx.compose.ui.platform.LocalContext.current
    val pager = rememberPagerState(initialPage = start.coerceIn(0, files.size - 1)) { files.size }
    val strip = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val save = rememberSaveChatPhotos()
    var confirmDelete by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<File?>(null) }
    val page = pager.currentPage.coerceIn(0, files.size - 1)
    LaunchedEffect(page) { strip.animateScrollToItem((page - 2).coerceAtLeast(0)) }
    val time = files[page].lastModified()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("←", Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onDismiss).padding(12.dp), color = Color.White, fontSize = 24.sp)
                Column(Modifier.weight(1f)) {
                    Text(who, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(SimpleDateFormat("yyyy/MM/dd HH:mm", com.example.voiceai.shared.I18n.locale).format(Date(time)),
                        color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
                }
                // 圖片放大頁也放九宮格（Dylan 2026-12-19「圖片跟影片一樣,要放九宮格」）：照影片放大頁右上 ▦
                if (onGrid != null) {
                    Box(Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onGrid).padding(12.dp),
                        contentAlignment = Alignment.Center) {
                        Text("▦", color = Color.White, fontSize = 22.sp)
                    }
                }
            }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = 1, key = { files[it].path }) { p ->
                val image = rememberPhotoBitmap(files[p], 1)
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    image?.let { Image(it, "照片".tr, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                }
            }
            if (files.size > 1) {
                LazyRow(state = strip, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    itemsIndexed(files, key = { _, f -> f.path }) { i, f ->
                        AlbumCell(f, Modifier.size(56.dp).clip(RoundedCornerShape(6.dp))
                            .then(if (i == page) Modifier.border(BorderStroke(2.dp, Color(0xFFFFD43B)), RoundedCornerShape(6.dp)) else Modifier)
                            .clickable { scope.launch { pager.animateScrollToPage(i) } })
                    }
                }
                Text("第 {0} 張，共 {1} 張".trf(page + 1, files.size), Modifier.fillMaxWidth().padding(top = 8.dp),
                    color = Color.White, style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                ViewerAction({ Text("⤓", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold) }, "存到相簿".tr) { save(listOf(files[page])) }
                ViewerAction({ androidx.compose.material3.Icon(Icons.Filled.Share, null, tint = Color.White, modifier = Modifier.size(26.dp)) },
                    "分享".tr) { sharePhoto(context, files[page]) }
                // 編輯後發送（使用者 2026-12-08，照三星相簿的編輯）
                if (onEditSend != null) ViewerAction({ Text("✎", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold) },
                    "編輯".tr) { editing = files[page] }
                if (onDelete != null) ViewerAction({ androidx.compose.material3.Icon(Icons.Filled.Delete, null, tint = Color.White, modifier = Modifier.size(26.dp)) },
                    "刪除".tr) { confirmDelete = true }
            }
        }
        editing?.let { f ->
            PhotoEditor(f, onDismiss = { editing = null }, onSend = { out, caption -> editing = null; onDismiss(); onEditSend?.invoke(out, caption) })
        }
        if (confirmDelete) androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("刪除訊息".tr) },
            text = { Text("只從這台裝置的聊天室刪除。".tr) },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("取消".tr) } },
            confirmButton = { TextButton({ confirmDelete = false; onDelete?.invoke(page) }) { Text("刪除".tr) } },
        )
    }
}

@Composable
private fun ViewerAction(icon: @Composable () -> Unit, label: String, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { icon() }
        Text(label, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
    }
}

/** 分享一張聊天照片：複製到 cache/share（FileProvider 只開這個資料夾）再開系統分享。 */
private fun sharePhoto(context: android.content.Context, file: File) {
    runCatching {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val out = File(dir, "dylan-photo-${file.nameWithoutExtension.takeLast(12)}.jpg")
        file.copyTo(out, overwrite = true)
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", out)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(send, "分享".tr).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { android.widget.Toast.makeText(context, "失敗".tr, android.widget.Toast.LENGTH_SHORT).show() }
}
