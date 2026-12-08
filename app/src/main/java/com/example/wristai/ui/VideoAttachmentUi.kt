package com.example.wristai.ui

import android.Manifest
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.GeoFix
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.ChatDirectVideo
import com.example.wristai.TalkGroups
import com.example.wristai.TalkMessageNotice
import com.example.wristai.ui.theme.Brand
import kotlinx.coroutines.launch
import org.webrtc.VideoTrack

internal class VideoAttachmentActionsState(
    val pickPhoto: () -> Unit,
    val sharePhotos: () -> Unit,
    val freeze: () -> Unit,
    val sendPhotos: (List<Uri>) -> Unit,
    val sendLocation: () -> Unit,
    val sendText: (String) -> Boolean,
) {
    var typing by mutableStateOf(false)
}

@Composable
internal fun VideoAttachmentActions(
    video: ChatDirectVideo,
    track: VideoTrack,
    visible: Boolean,
    content: @Composable (VideoAttachmentActionsState) -> Unit,
) = key(video, track) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val media = video.media
    var selectedPhoto by remember { mutableStateOf<Uri?>(null) }
    fun callIsActive() = video.local.value === track
    fun failed() = Toast.makeText(context, "傳送失敗".tr, Toast.LENGTH_SHORT).show()
    fun sendLocation() {
        if (callIsActive() && !media.sendCurrentLocation(duringVideo = true)) failed()
    }
    fun sendPhotos(uris: List<Uri>) {
        if (callIsActive()) media.sendPhotos(uris, ::failed)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.size == 1) { if (callIsActive()) selectedPhoto = uris[0] } else sendPhotos(uris)
    }
    val sharePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (callIsActive() && uris.isNotEmpty()) scope.launch { if (!video.board.share(uris)) failed() }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.values.any { it }) sendLocation()
    }
    val actions = remember {
        VideoAttachmentActionsState(
            pickPhoto = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            sharePhotos = { sharePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            freeze = {
                scope.launch {
                    if (video.front.value) Toast.makeText(context, "請先切換到後鏡頭".tr, Toast.LENGTH_SHORT).show()
                    else if (!video.board.freeze()) failed()
                }
            },
            sendPhotos = { sendPhotos(it) },
            sendLocation = {
                if (GeoFix.hasPermission(context)) sendLocation()
                else permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            },
            sendText = { text ->
                val sent = callIsActive() && media.queueVideoText(text)
                if (!sent) failed()
                sent
            },
        )
    }
    content(actions)
    if (visible) selectedPhoto?.let { uri ->
        ChatPhotoDialog(uri, onDismiss = { selectedPhoto = null }, onSend = {
            selectedPhoto = null
            if (callIsActive()) scope.launch { if (!media.addPhoto(uri)) failed() }
        })
    }
}

@Composable
internal fun VideoAttachmentMenu(actions: VideoAttachmentActionsState, onOpen: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    VideoButton("＋", compact = true, description = "傳送到聊天室".tr) {
        onOpen()
        open = true
    }
    // 跟聊天室的「＋」同一個配置（最新照片＋清單）；視訊中相機被佔著，沒有拍照格
    if (open) ChatPlusSheet(camera = false, onSendPhotos = actions.sendPhotos, onSeeAll = { open = false; actions.pickPhoto() }, onDismiss = { open = false }) { seeAll ->
        PlusRow("🖼", PlusTint.photo, "照片".tr, seeAll)
        PlusRow("📍", PlusTint.place, "目前位置".tr) { open = false; actions.sendLocation() }
        PlusRow("✎", PlusTint.photo, "定格圈選".tr) { open = false; actions.freeze() }
        PlusRow("▣", PlusTint.photo, "一起看照片".tr) { open = false; actions.sharePhotos() }
        PlusDivider()
        PlusRow("💬", PlusTint.text, "文字".tr) { open = false; actions.typing = true }
    }
}

@Composable
internal fun VideoTextEntry(actions: VideoAttachmentActionsState) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp)).background(Brand.Bg).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(text, { text = it.take(1000) }, Modifier.weight(1f).focusRequester(focus),
            placeholder = { Text("打字…".tr) }, maxLines = 3, colors = brandFieldColors())
        TextButton(onClick = {
            if (actions.sendText(text.trim())) {
                keyboard?.hide()
                actions.typing = false
            }
        }, enabled = text.isNotBlank()) { Text("送出".tr) }
        TextButton(onClick = { keyboard?.hide(); actions.typing = false }) { Text("取消".tr) }
    }
}

internal data class VideoMessageNotice(
    val chatKey: String,
    val sender: String,
    val kind: String,
    val id: String,
) {
    companion object {
        var pendingJump by mutableStateOf<VideoMessageNotice?>(null)
    }
}

@Composable
internal fun rememberVideoMessageNotice(video: ChatDirectVideo, track: VideoTrack): VideoMessageNotice? {
    val context = LocalContext.current
    val media = video.media
    val group = media.group
    val chatKey = group.key
    val me = remember(chatKey) { TalkGroups.myId(context, group.base) }
    val all by TalkGroups.msgs.collectAsState()
    val latest by TalkGroups.latest.collectAsState()
    val photos by media.photos.collectAsState()
    val locations by media.locations.collectAsState()
    val choiceVersion = TalkMessageNotice.photoChoicesVersion.value
    val choices = remember(chatKey, choiceVersion) { TalkMessageNotice.manualChoices(context, chatKey) }
    val candidates = remember(chatKey, me, all[chatKey], photos, locations, choices) {
        buildList {
            all[chatKey].orEmpty().forEach { msg ->
                if (msg.from.isNotBlank() && msg.from != me && msg.kind in setOf("text", "location")) {
                    add(VideoMessageNotice(chatKey, msg.from, msg.kind, msg.seq.toString()))
                }
            }
            locations.forEach { location ->
                if (location.sender != null && !location.live) {
                    add(VideoMessageNotice(chatKey, location.sender, "spot", location.id))
                }
            }
            choices.forEach { add(VideoMessageNotice(chatKey, it.sender, "photo", it.photo)) }
            photos.forEach { photo ->
                photo.sender?.let { add(VideoMessageNotice(chatKey, it, "photo", photo.id)) }
            }
        }
    }
    val seen = remember(track) { candidates.toMutableSet() }
    var notice by remember(track) { mutableStateOf<VideoMessageNotice?>(null) }
    LaunchedEffect(track, latest[chatKey]) { TalkGroups.sync(context) }
    LaunchedEffect(track, candidates) {
        candidates.lastOrNull { it !in seen }?.let { notice = it }
        seen.addAll(candidates)
        if (notice !in candidates) notice = null
    }
    return notice
}

@Composable
internal fun VideoMessageBanner(video: ChatDirectVideo, notice: VideoMessageNotice, onOpen: () -> Unit) {
    val sender = video.media.group.members.firstOrNull { it.id == notice.sender }?.name
        ?.takeIf { it.isNotBlank() } ?: "對方".tr
    val label = when (notice.kind) {
        "photo" -> "{0} 傳了照片".trf(sender)
        "location", "spot" -> "{0} 傳了位置".trf(sender)
        else -> "{0} 傳了訊息".trf(sender)
    }
    VideoButton(label, background = androidx.compose.ui.graphics.Color(0xDD000000)) {
        onOpen()
        VideoMessageNotice.pendingJump = notice
        TalkMessageNotice.pendingChat.value = notice.chatKey
        video.minimized.value = true
    }
}
