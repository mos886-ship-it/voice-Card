package com.example.wristai.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.GeoFix
import com.example.voiceai.shared.I18n
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.DirectChatPacket
import com.example.wristai.ChatDirectMedia
import com.example.wristai.ChatPhotoGallery
import com.example.wristai.ui.theme.Brand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.io.File

@Composable
internal fun ChatDirectMediaControls(media: ChatDirectMedia, names: Map<String, String>, received: List<ChatDirectMedia.Photo>,
                                     onVoice: () -> Unit = {}, onDismiss: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var askLocation by remember { mutableStateOf(false) }
    var selectDownloads by remember { mutableStateOf(false) }
    val savePhotos = rememberSaveChatPhotos()
    fun failed() = Toast.makeText(context, "失敗".tr, Toast.LENGTH_SHORT).show()
    fun send(uris: List<Uri>) = media.sendPhotos(uris, ::failed)
    val pickPhotos = rememberPickPhotos { send(it); onDismiss() }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.values.any { it }) askLocation = true
    }
    // 在這裡開了視訊（或回到視訊）→ 收起選單
    val local by media.video.local.collectAsState()
    val hadVideo = remember { media.video.local.value != null }
    LaunchedEffect(local) { if (local != null && !hadVideo) onDismiss() }
    // 「＋」：使用者 2026-12-08 照 Kakao 的配置——上面最新照片（相機＋最近照片），下面照片／位置｜視訊｜語音訊息
    if (!askLocation && !selectDownloads) ChatPlusSheet(camera = true, onSendPhotos = { send(it) }, onSeeAll = pickPhotos, onDismiss = onDismiss) { seeAll ->
        PlusRow("🖼", PlusTint.photo, "照片".tr, seeAll)
        PlusRow("📍", PlusTint.place, "位置".tr) {
            if (GeoFix.hasPermission(context)) askLocation = true
            else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        PlusDivider()
        ChatDirectVideoControls(media.video, names, onStart = media::sendVideoInvite) { label, start ->
            PlusRow("📹", PlusTint.call, label) { if (media.video.local.value != null) { start(); onDismiss() } else start() }
        }
        PlusDivider()
        PlusRow("🎙", PlusTint.voice, "語音訊息".tr) { onDismiss(); onVoice() }
        if (received.size > 1) PlusRow("⬇", PlusTint.text, "存照片到相簿".tr) { selectDownloads = true }
    }
    if (selectDownloads) BatchPhotoDownload(received, onDismiss = { selectDownloads = false; onDismiss() }) { files ->
        selectDownloads = false
        savePhotos(files)
        onDismiss()
    }
    if (askLocation) AlertDialog(
        onDismissRequest = { askLocation = false; onDismiss() },
        title = { Text("分享位置".tr) },
        text = { Text("連續分享最多 15 分鐘，離開聊天室或切到背景時停止。".tr) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton({
                    askLocation = false; onDismiss()
                    if (!media.sendCurrentLocation()) failed()
                }) { Text("傳送當下位置".tr) }
                TextButton({
                    askLocation = false; onDismiss()
                    media.startLocation(::failed)
                }) { Text("連續分享".tr) }
            }
        },
        dismissButton = { TextButton({ askLocation = false; onDismiss() }) { Text("取消".tr) } },
    )
}

@Composable
internal fun ChatPhotoMessage(photo: ChatDirectMedia.Photo, names: Map<String, String>, sending: Boolean, retry: () -> Unit, cancel: () -> Unit,
    openActions: () -> Unit, actions: @Composable () -> Unit, onDelete: (() -> Unit)? = null,
    onEditSend: ((File, String) -> Unit)? = null) {
    var preview by remember { mutableStateOf(false) }
    var thumbnail by remember(photo.file) { mutableStateOf<ImageBitmap?>(null) }
    val savePhotos = rememberSaveChatPhotos()
    LaunchedEffect(photo.file) {
        thumbnail = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(photo.file.path, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap()
        }
    }
    // 照片本身就是泡泡（像 LINE）：圓角圖片、不加外框；名字、時間由外面的 MessageRow 放
    Column(Modifier.widthIn(max = ChatTokens.MediaMax), horizontalAlignment = if (photo.sender == null) Alignment.End else Alignment.Start) {
        val photoActions = Modifier.combinedClickable(
            onClick = { preview = true },
            onLongClickLabel = "訊息操作".tr,
            onLongClick = openActions,
        )
        val image = thumbnail
        if (image != null) {
            Image(
                image, "照片".tr,
                // 固定寬度、照原本比例（太細長的裁一點），小圖也不會縮成一小塊
                Modifier.width(ChatTokens.MediaMax)
                    .aspectRatio((image.width.toFloat() / image.height.coerceAtLeast(1)).coerceIn(0.66f, 1.8f))
                    .clip(RoundedCornerShape(ChatTokens.MediaCorner)).then(photoActions),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        } else {
            Text("照片".tr, Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(ChatTokens.MediaCorner)).background(Brand.SurfaceHigh)
                .then(photoActions).padding(horizontal = 16.dp, vertical = 12.dp))
        }
        val pending = photo.eligiblePeers
        val pendingStatus = when {
            photo.sender != null || pending.isEmpty() -> null
            photo.cancelled -> "已取消傳送".tr
            pending.all { it in photo.previewsReceived && photo.decisions[it] != "requested" } -> "等待對方下載完整照片".tr
            else -> (if (sending) "傳送中：{0}" else "無法送出：{0}").trf(pending.joinToString { names[it] ?: it })
        }
        val deliveryRows = if (photo.sender != null) emptyList() else listOfNotNull(
            (photo.offersSent - photo.previewsReceived - photo.delivered - photo.decisions.keys).takeIf { it.isNotEmpty() }
                ?.let { "已發出照片邀請：{0}".trf(it.joinToString { id -> names[id] ?: id }) },
            photo.previewsReceived.minus(photo.delivered).takeIf { it.isNotEmpty() }
                ?.let { "縮圖已送達：{0}".trf(it.joinToString { id -> names[id] ?: id }) },
            photo.delivered.takeIf { it.isNotEmpty() && photo.eligiblePeers.any { p -> p !in photo.delivered } }
                ?.let { "完整照片已送達：{0}".trf(it.joinToString { id -> names[id] ?: id }) },
            photo.decisions.filterValues { it == "declined" }.keys.takeIf { it.isNotEmpty() }
                ?.let { "對方已拒絕：{0}".trf(it.joinToString { id -> names[id] ?: id }) },
            photo.decisions.filterValues { it == "paused" }.keys.minus(photo.delivered).takeIf { it.isNotEmpty() }
                ?.let { "對方已取消下載：{0}".trf(it.joinToString { id -> names[id] ?: id }) },
        )
        Box { actions() }
        if (pendingStatus != null || deliveryRows.isNotEmpty()) Column(Modifier.padding(top = 3.dp)) {
            pendingStatus?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Brand.TextMuted) }
            deliveryRows.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = Brand.TextMuted) }
        }
        if (photo.sender == null && pending.isNotEmpty() && !photo.cancelled) {
            Row {
                if (!sending) TextButton(retry) { Text("重傳".tr) }
                TextButton(cancel) { Text("取消傳送".tr) }
            }
        }
        // 單張也用同一個全螢幕（存到相簿、分享、刪除）
        if (preview) ChatPhotoViewer(listOf(photo.file), 0, photo.sender?.let { names[it] ?: it } ?: "我".tr,
            onDismiss = { preview = false }, onDelete = onDelete?.let { del -> { _: Int -> preview = false; del() } }, onEditSend = onEditSend)
    }
}

@Composable
internal fun RecalledChatPhoto(openActions: () -> Unit, actions: @Composable () -> Unit) {
    Box {
        Text("已收回".tr, style = MaterialTheme.typography.bodyLarge, color = Brand.TextMuted,
            modifier = Modifier.clip(RoundedCornerShape(ChatTokens.Corner)).background(Brand.SurfaceHigh)
                .combinedClickable(onClick = {}, onLongClick = openActions, onLongClickLabel = "訊息操作".tr)
                .padding(horizontal = 12.dp, vertical = 9.dp))
        actions()
    }
}

@Composable
internal fun ChatLocationMessage(location: ChatDirectMedia.LocationMessage, names: Map<String, String>, sending: Boolean, retry: () -> Unit, cancel: () -> Unit, stop: () -> Unit) {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(location.activeUntil) {
        now = System.currentTimeMillis()
        while (location.live && now < location.activeUntil) {
            delay(2_000)
            now = System.currentTimeMillis()
        }
    }
    val active = location.live && now < location.activeUntil
    DirectMediaBubble {
        Text((if (location.live) "連續分享位置" else "當下位置").tr, style = MaterialTheme.typography.titleSmall)
        location.fix?.let { fix ->
            val time = DateFormat.getTimeInstance(DateFormat.SHORT, I18n.locale).format(Date(fix.at))
            // 地圖縮圖，點了開地圖 App（使用者 2026-12-07：位置也用縮圖）
            ChatMapThumbnail(fix.lat, fix.lon, Modifier.padding(vertical = 4.dp).clickable {
                val uri = Uri.parse("geo:${fix.lat},${fix.lon}?q=${fix.lat},${fix.lon}")
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    .onFailure { Toast.makeText(context, "失敗".tr, Toast.LENGTH_SHORT).show() }
            })
            Text(time, style = MaterialTheme.typography.labelSmall, color = Brand.TextMuted)
            if (active && now - fix.at > DirectChatPacket.STALE_MS) Text("已過時".tr)
        }
        if (location.live) {
            Text((if (active) "分享位置中" else "已停止分享").tr, style = MaterialTheme.typography.labelSmall)
            if (active && location.sender == null) TextButton(stop) { Text("停止分享".tr) }
        } else if (location.sender == null && location.cancelled && location.pending.isNotEmpty()) {
            Text("已取消傳送".tr, style = MaterialTheme.typography.labelSmall)
        } else if (location.sender == null && location.pending.isNotEmpty()) {
            Text((if (sending) "傳送中：{0}" else "無法送出：{0}").trf(location.pending.joinToString { names[it] ?: it }),
                style = MaterialTheme.typography.labelSmall)
            Row {
                if (!sending) TextButton(retry) { Text("重傳".tr) }
                TextButton(cancel) { Text("取消傳送".tr) }
            }
        }
        if (location.sender == null && location.delivered.isNotEmpty()) {
            Text("已送出：{0}".trf(location.delivered.joinToString { names[it] ?: it }),
                style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun DirectMediaBubble(content: @Composable () -> Unit) {
    GlassCard(Modifier.widthIn(max = ChatTokens.MediaMax), contentPadding = 10.dp) { content() }
}

/** 點縮圖看全圖：整個螢幕、黑底、照片照比例放到最大（使用者 2026-12-07：原本對話框太小）。送出草稿、存到相簿共用。 */
@Composable
internal fun ChatPhotoDialog(uri: Uri, onDismiss: () -> Unit, onSend: (() -> Unit)? = null, onDownload: (() -> Unit)? = null) {
    val context = LocalContext.current
    var image by remember(uri) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(uri) {
        image = withContext(Dispatchers.IO) {
            runCatching {
                // 先量尺寸，長邊縮到 2048 以內（相簿原圖很大；聊天照片本來就小，不縮）
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2048) sample *= 2
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                }?.asImageBitmap()
            }.getOrNull()
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            image?.let {
                Image(it, "照片".tr, Modifier.fillMaxSize().padding(bottom = 64.dp), contentScale = ContentScale.Fit)
            }
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                if (onSend != null || onDownload != null) TextButton(onDismiss) {
                    Text((if (onSend != null) "取消" else "完成").tr, color = Color.White)
                }
                TextButton(onSend ?: onDownload ?: onDismiss) {
                    Text((if (onSend != null) "送出" else if (onDownload != null) "存到相簿" else "完成").tr, color = Color.White)
                }
            }
        }
    }
}

@Composable
internal fun rememberSaveChatPhotos(): (List<File>) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var requested by remember { mutableStateOf(emptyList<File>()) }
    fun save(files: List<File>) {
        scope.launch {
            val saved = ChatPhotoGallery.save(context, files)
            val feedback = when (saved) {
                0 -> "無法儲存照片".tr
                files.size -> "已存到相簿".tr
                else -> "已儲存 {0}／{1} 張".trf(saved, files.size)
            }
            Toast.makeText(context, feedback, Toast.LENGTH_SHORT).show()
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val files = requested
        requested = emptyList()
        if (granted && files.isNotEmpty()) save(files)
        else if (files.isNotEmpty()) Toast.makeText(context, "無法儲存照片".tr, Toast.LENGTH_SHORT).show()
    }
    return { files ->
        if (Build.VERSION.SDK_INT >= 29 ||
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) save(files)
        else {
            requested = files
            permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
}

@Composable
private fun BatchPhotoDownload(photos: List<ChatDirectMedia.Photo>, onDismiss: () -> Unit, onSave: (List<File>) -> Unit) {
    var selected by remember { mutableStateOf(emptySet<File>()) }
    val available = photos.asReversed()
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("選擇要存到相簿的照片".tr) },
        text = {
            LazyColumn(Modifier.heightIn(max = 330.dp)) {
                items(available, key = { it.file.name }) { photo ->
                    val picked = photo.file in selected
                    var thumb by remember(photo.file) { mutableStateOf<ImageBitmap?>(null) }
                    LaunchedEffect(photo.file) {
                        thumb = withContext(Dispatchers.IO) {
                            BitmapFactory.decodeFile(photo.file.path, BitmapFactory.Options().apply { inSampleSize = 8 })?.asImageBitmap()
                        }
                    }
                    Row(Modifier.fillMaxWidth().toggleable(picked) {
                        selected = if (it) selected + photo.file else selected - photo.file
                    }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(picked, onCheckedChange = null, modifier = Modifier.padding(end = 8.dp))
                        thumb?.let { Image(it, "照片".tr, Modifier.widthIn(max = 92.dp).heightIn(max = 74.dp)) }
                    }
                }
            }
        },
        confirmButton = { TextButton({ onSave(available.map { it.file }.filter { it in selected }) }, enabled = selected.isNotEmpty()) {
            Text("存到相簿".tr)
        } },
        dismissButton = { TextButton(onDismiss) { Text("取消".tr) } },
    )
}
