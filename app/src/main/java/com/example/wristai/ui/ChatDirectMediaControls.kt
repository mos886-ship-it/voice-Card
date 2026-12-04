package com.example.wristai.ui

import android.Manifest
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.GeoFix
import com.example.voiceai.shared.I18n
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.DirectChatPacket
import com.example.wristai.ChatDirectMedia
import com.example.wristai.TalkMessageNotice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ChatDirectMediaControls(media: ChatDirectMedia, chatKey: String, names: Map<String, String>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photos by media.photos.collectAsState()
    val sending by media.sending.collectAsState()
    val positions by media.positions.collectAsState()
    val sharing by media.sharing.collectAsState()
    var showPhotos by remember { mutableStateOf(false) }
    var showPositions by remember { mutableStateOf(false) }
    var askShare by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<ChatDirectMedia.Photo?>(null) }
    val openPhotos = TalkMessageNotice.pendingPhotos.value
    LaunchedEffect(chatKey, openPhotos) {
        if (openPhotos == chatKey) {
            showPhotos = true
            TalkMessageNotice.pendingPhotos.value = null
        }
    }
    DisposableEffect(media, showPhotos) {
        media.setViewingPhotos(showPhotos)
        onDispose { media.setViewingPhotos(false) }
    }
    fun failed() = Toast.makeText(context, "失敗".tr, Toast.LENGTH_SHORT).show()
    val photosPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            if (media.addPhoto(uri)) showPhotos = true else failed()
        }
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (it.values.any { granted -> granted }) askShare = true
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        TextButton({ showPhotos = true }) { Text("照片".tr) }
        TextButton({
            if (sharing || positions.isNotEmpty()) showPositions = true
            else if (GeoFix.hasPermission(context)) askShare = true
            else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }) { Text((if (sharing) "分享位置中" else "即時位置").tr) }
        ChatDirectVideoControls(media.video, names)
    }
    if (askShare) AlertDialog(
        onDismissRequest = { askShare = false },
        title = { Text("即時位置".tr) },
        text = { Text("與聊天室成員分享位置 15 分鐘。離開聊天室或切到背景時會停止。".tr) },
        confirmButton = {
            TextButton({
                askShare = false
                scope.launch { if (media.startLocation()) showPositions = true else failed() }
            }) { Text("開始分享".tr) }
        },
        dismissButton = { TextButton({ askShare = false }) { Text("取消".tr) } },
    )
    if (showPositions) {
        var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
        LaunchedEffect(Unit) { while (true) { delay(1_000); now = SystemClock.elapsedRealtime() } }
        AlertDialog(
            onDismissRequest = { showPositions = false },
            title = { Text("即時位置".tr) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (positions.isEmpty()) Text("目前沒有收到即時位置".tr)
                    positions.forEach { (peer, position) ->
                        val time = DateFormat.getTimeInstance(DateFormat.SHORT, I18n.locale).format(Date(position.fix.at))
                        val stale = now - position.receivedAt > DirectChatPacket.STALE_MS
                        Text(
                            "${names[peer].orEmpty()} · $time" + if (stale) " · ${"已過時".tr}" else "",
                            Modifier.fillMaxWidth().clickable {
                                val geoUri = Uri.parse("geo:${position.fix.lat},${position.fix.lon}?q=${position.fix.lat},${position.fix.lon}")
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, geoUri)) }.onFailure { failed() }
                            }.padding(vertical = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            },
            confirmButton = { TextButton({ showPositions = false }) { Text("完成".tr) } },
            dismissButton = {
                TextButton({
                    showPositions = false
                    if (sharing) media.stopLocation()
                    else if (GeoFix.hasPermission(context)) askShare = true
                    else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }) { Text((if (sharing) "停止分享" else "開始分享").tr) }
            },
        )
    }
    if (showPhotos) AlertDialog(
        onDismissRequest = { showPhotos = false },
        title = { Text("傳照片".tr) },
        text = {
            LazyColumn(Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(photos.asReversed(), key = { it.file.name }) { photo ->
                    Column(Modifier.fillMaxWidth().clickable { preview = photo }.padding(vertical = 4.dp)) {
                        Text(photo.sender?.let { names[it] ?: it } ?: "我的照片".tr, style = MaterialTheme.typography.titleSmall)
                        if (photo.pending.isNotEmpty()) {
                            val status = if (photo.id in sending) "傳送中：{0}" else "無法送出：{0}"
                            Text(status.trf(photo.pending.joinToString { names[it] ?: it }))
                            if (photo.id !in sending) TextButton({ media.retryPhoto(photo.id) }) { Text("重試".tr) }
                        }
                        if (photo.delivered.isNotEmpty()) Text("已送出：{0}".trf(photo.delivered.joinToString { names[it] ?: it }))
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ photosPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Text("傳照片".tr)
            }
        },
        dismissButton = { TextButton({ showPhotos = false }) { Text("完成".tr) } },
    )
    preview?.let { photo ->
        var image by remember(photo.file) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
        LaunchedEffect(photo.file) {
            image = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(photo.file.path)?.asImageBitmap() }
        }
        AlertDialog(onDismissRequest = { preview = null }, title = { Text("照片".tr) },
            text = { image?.let { Image(it, "照片".tr, Modifier.fillMaxWidth()) } },
            confirmButton = { TextButton({ preview = null }) { Text("完成".tr) } })
    }
}
