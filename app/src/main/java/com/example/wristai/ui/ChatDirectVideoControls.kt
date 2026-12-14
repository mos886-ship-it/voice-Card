package com.example.wristai.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.alpha
import android.os.SystemClock
import kotlinx.coroutines.delay
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import com.example.voiceai.talkcore.VideoReactions
import com.example.wristai.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import com.example.wristai.MainActivity
import kotlin.math.roundToInt
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.ChatDirectVideo
import com.example.wristai.TalkP2P
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

/**
 * 聊天視訊：聊天室裡的按鈕、邀請的詢問。
 * 視訊畫面本身在 App 最上層（[DirectVideoOverlay]），離開聊天室、按返回、回主畫面都不會掛斷（使用者 2026-12-08）。
 * [onStart]：我先開視訊（不是加入別人的）時叫，用來在對話裡放一則「邀請視訊」並推播給對方（使用者 2026-12-07）。
 */
@Composable
internal fun ChatDirectVideoControls(
    video: ChatDirectVideo, names: Map<String, String>, onStart: () -> Unit = {},
    /** 按鈕長怎樣（「＋」選單裡是一列）；預設是文字按鈕。 */
    button: @Composable (label: String, start: () -> Unit) -> Unit = { label, start -> TextButton(start) { Text(label) } },
) {
    if (!video.available) return
    video.names = names
    val context = LocalContext.current
    val local by video.local.collectAsState()
    val invites by video.invites.collectAsState()
    val requests by video.joinRequests.collectAsState()
    val required = remember { arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO) }
    fun join() {
        val starting = video.invites.value.isEmpty() && video.local.value == null
        if (!video.join()) Toast.makeText(context, "無法開啟視訊".tr, Toast.LENGTH_SHORT).show()
        else if (starting) onStart()
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (required.all { grants[it] == true }) join()
    }
    fun start() {
        if (video.local.value != null) { video.minimized.value = false; return }
        if (required.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) join()
        else permissions.launch(required)
    }
    val accepting by video.accepting.collectAsState()
    // 已經接聽（來電通知、對話裡的「加入視訊」）：ChatDirectVideo 自己在邀請到時加入；這裡只補「還沒給權限」的情況
    LaunchedEffect(requests, accepting, invites) {
        if (!accepting || video.local.value != null || invites.isEmpty()) return@LaunchedEffect
        if (required.any { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) permissions.launch(required)
    }
    val expired by video.acceptExpired.collectAsState()
    LaunchedEffect(expired) {
        if (expired > 0) Toast.makeText(context, "對方已取消視訊".tr, Toast.LENGTH_SHORT).show()
    }
    // App 開著、在這個聊天室時收到邀請：跳出來問（像來電），有「加入視訊」和「拒絕」（使用者 2026-12-07：沒有拒絕按鈕）
    if (invites.isNotEmpty() && local == null && !accepting) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {},
            title = { Text("{0} 邀請視訊".trf(invites.joinToString { names[it].orEmpty() })) },
            confirmButton = { TextButton(::start) { Text("加入視訊".tr) } },
            dismissButton = { TextButton(video::decline) { Text("拒絕".tr) } },
        )
    }
    button(when {
        local != null -> "回到視訊".tr
        invites.isEmpty() -> "視訊".tr
        else -> "加入視訊 · {0}".trf(invites.joinToString { names[it].orEmpty() })
    }, ::start)
}

/**
 * 視訊畫面，放在 App 最上層：
 * - 平常整個螢幕；按返回或「縮小」→ 變成可以拖的小視窗，App 照常用（聊天、換頁都不掛斷）；點小視窗回到全螢幕。
 * - 回主畫面／切到別的 App → 系統的子母畫面（[MainActivity] 處理），只顯示影像。
 * 只有按「離開視訊」、對方離開或自動結束才掛斷（使用者 2026-12-08：跳離視訊視窗會被當成結束）。
 */
@Composable
internal fun DirectVideoOverlay() {
    val video = ChatDirectVideo.active.collectAsState().value ?: return
    val preview = video.local.collectAsState().value ?: return
    val remote by video.remote.collectAsState()
    val minimized by video.minimized.collectAsState()
    val pip by MainActivity.pip.collectAsState()
    val front by video.front.collectAsState()
    val others = remote.entries.toList()
    val board by video.board.state.collectAsState()
    val notice = rememberVideoMessageNotice(video, preview)
    var openedNotice by remember(preview) { mutableStateOf<VideoMessageNotice?>(null) }
    VideoAttachmentActions(video, preview, visible = !pip && !minimized) { attachments ->
        when {
            pip -> Box(Modifier.fillMaxSize().background(Color.Black)) {
                val (id, track) = others.firstOrNull()?.let { it.key to it.value } ?: ("me" to preview)
                key("pip-$id") { DirectVideoSurface(track, mirror = id == "me" && front, overlay = false, fill = true, modifier = Modifier.fillMaxSize()) }
            }
            minimized -> FloatingVideo(video, preview, others.firstOrNull()?.value, front)
            board != null -> VideoBoardScreen(video, checkNotNull(board))
            else -> FullVideo(video, preview, others, front, attachments, notice?.takeUnless { it == openedNotice }) {
                openedNotice = notice
            }
        }
    }
}

@Composable
private fun FloatingVideo(video: ChatDirectVideo, preview: VideoTrack, remote: VideoTrack?, front: Boolean) {
    val reactions by video.reactions.collectAsState()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        val w = 120.dp; val h = 160.dp
        val maxX = with(density) { (maxWidth - w - 12.dp).toPx() }
        val maxY = with(density) { (maxHeight - h - 12.dp).toPx() }
        var pos by remember { mutableStateOf(androidx.compose.ui.geometry.Offset(maxX, with(density) { 72.dp.toPx() })) }
        Box(
            Modifier.offset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }.size(w, h)
                .clip(RoundedCornerShape(12.dp)).background(Color.Black),
        ) {
            val (id, track) = if (remote != null) "remote" to remote else "me" to preview
            key("float-$id") { DirectVideoSurface(track, mirror = id == "me" && front, overlay = false, fill = true, modifier = Modifier.fillMaxSize()) }
            // 拖動、點一下回到全螢幕（蓋在影像上、透明）
            Box(Modifier.fillMaxSize().pointerInput(maxX, maxY) {
                detectDragGestures { change, drag ->
                    change.consume()
                    pos = androidx.compose.ui.geometry.Offset(
                        (pos.x + drag.x).coerceIn(0f, maxX.coerceAtLeast(0f)), (pos.y + drag.y).coerceIn(0f, maxY.coerceAtLeast(0f)))
                }
            }.pointerInput(Unit) { detectTapGestures { video.minimized.value = false } })
            val emoji = reactions.lastOrNull { VideoReactions.isEmoji(it.id) }
            var flash by remember(emoji) { mutableStateOf(false) }
            LaunchedEffect(emoji) {
                val remaining = 750L - (SystemClock.elapsedRealtime() - (emoji?.receivedAt ?: return@LaunchedEffect))
                if (remaining > 0) {
                    flash = true
                    delay(remaining)
                    flash = false
                }
            }
            if (flash && emoji != null) Text(VideoReactions.label(emoji.id, "en"), Modifier.align(Alignment.Center), fontSize = 32.sp)
            Text("✕", Modifier.align(Alignment.TopEnd).padding(4.dp).size(26.dp).clip(CircleShape)
                .background(Color(0xCCE53935)).clickable(onClickLabel = "離開視訊".tr) { video.leave() }
                .padding(top = 2.dp), color = Color.White, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun FullVideo(video: ChatDirectVideo, preview: VideoTrack, others: List<Map.Entry<String, VideoTrack>>, front: Boolean,
    attachments: VideoAttachmentActionsState, notice: VideoMessageNotice?, onNoticeOpened: () -> Unit,
) {
    val names = video.names
    val muted by video.muted.collectAsState()
    val reactions by video.reactions.collectAsState()
    val language = Settings.translateSource(LocalContext.current)
    var showReactions by remember { mutableStateOf(false) }
    // 版面可選「大小框」（一個大、一個右上角小）或「上下框」，兩邊可以對調（使用者 2026-12-07）；點自己的畫面＝換前後鏡頭
    var split by rememberSaveable { mutableStateOf(false) }
    var swapped by rememberSaveable { mutableStateOf(false) }
    BackHandler {
        if (attachments.typing) attachments.typing = false
        else if (showReactions) showReactions = false
        else video.minimized.value = true
    }
    Box(Modifier.fillMaxSize().background(Color.Black)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}) {
        val me = "我".tr
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            when {
                others.isEmpty() -> {
                    DirectVideoSurface(preview, mirror = front, overlay = false, fill = true, modifier = Modifier.fillMaxSize(), onTap = video::switchCamera)
                    Text("等待對方加入視訊".tr, Modifier.align(Alignment.Center), color = Color.White)
                    VideoTileCaption(video, null, Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = 190.dp))
                }
                split -> Column(Modifier.fillMaxSize()) {
                    // 上下框：每個人一格；對調＝自己換到最上面
                    val tiles = others.map { Triple(it.key, it.value, names[it.key].orEmpty()) }
                    val mine = Triple("me", preview, me)
                    for ((id, track, label) in if (swapped) listOf(mine) + tiles else tiles + mine) key(id) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            DirectVideoSurface(track, mirror = id == "me" && front, overlay = false, fill = true, modifier = Modifier.fillMaxSize(),
                                onTap = if (id == "me") video::switchCamera else null)
                            Text(label, Modifier.align(Alignment.TopStart).padding(12.dp), color = Color.White)
                            // 最下面那格會被按鈕蓋住，字幕往上留空
                            val last = id == (if (swapped) tiles.lastOrNull()?.first ?: "me" else "me")
                            VideoTileCaption(video, if (id == "me") null else id,
                                Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = if (last) 190.dp else 10.dp))
                        }
                    }
                }
                else -> {
                    // 大小框：大的佔滿、照比例；小的在右上角。對調＝自己變大的（三人時只對調第一位）
                    val (bigId, bigTrack) = if (swapped) "me" to preview else others.first().key to others.first().value
                    val smallFirst = if (swapped) others.first().key to others.first().value else "me" to preview
                    Column(Modifier.fillMaxSize()) {
                        val bigs = listOf(bigId to bigTrack) + others.drop(1).map { it.key to it.value }
                        for ((id, track) in bigs) key("big-$id") {
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                DirectVideoSurface(track, mirror = id == "me" && front, overlay = false, fill = false, modifier = Modifier.fillMaxSize(),
                                    onTap = if (id == "me") video::switchCamera else null)
                                Text(if (id == "me") me else names[id].orEmpty(), Modifier.align(Alignment.TopStart).padding(12.dp), color = Color.White)
                                val last = id == bigs.last().first
                                VideoTileCaption(video, if (id == "me") null else id,
                                    Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = if (last) 190.dp else 10.dp))
                            }
                        }
                    }
                    key("small-${smallFirst.first}") {
                        DirectVideoSurface(smallFirst.second, mirror = smallFirst.first == "me" && front, overlay = true, fill = true,
                            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(width = 108.dp, height = 144.dp),
                            onTap = if (smallFirst.first == "me") video::switchCamera else null)
                        VideoTileCaption(video, if (smallFirst.first == "me") null else smallFirst.first,
                            Modifier.align(Alignment.TopEnd).padding(12.dp).size(width = 108.dp, height = 144.dp).padding(3.dp), small = true)
                    }
                }
            }
        }
        Column(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 42.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (notice != null) VideoMessageBanner(video, notice, onNoticeOpened)
            for (reaction in reactions) key(reaction.nonce) {
                val label = VideoReactions.label(reaction.id, language)
                val emoji = VideoReactions.isEmoji(reaction.id)
                val opacity = remember { Animatable(1f) }
                LaunchedEffect(reaction) {
                    val elapsed = SystemClock.elapsedRealtime() - reaction.receivedAt
                    delay((2_650L - elapsed).coerceAtLeast(0))
                    opacity.animateTo(0f, tween((3_000L - (SystemClock.elapsedRealtime() - reaction.receivedAt)).coerceIn(0L, 350L).toInt()))
                }
                Text(
                    if (emoji) label else "{0}：{1}".trf(names[reaction.peer]?.takeIf { it.isNotBlank() } ?: "對方".tr, label),
                    modifier = Modifier.alpha(opacity.value).clip(RoundedCornerShape(16.dp)).background(Color(0xCC000000)).padding(horizontal = 10.dp, vertical = 3.dp),
                    color = Color.White,
                    fontSize = if (emoji) 32.sp else 14.sp,
                    maxLines = 1,
                )
            }
        }
        // 按鈕分兩排（使用者 2026-12-08：Fold5 摺起來時一排五個擠到「離開視訊」跑掉）：
        // 上排畫面調整（縮小、版面、對調），下排通話（靜音、離開視訊）
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().imePadding().padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            VideoCaptionPanel(video, showLines = false)
            if (attachments.typing) VideoTextEntry(attachments)
            AnimatedVisibility(visible = showReactions, exit = fadeOut()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (id in VideoReactions.ids) VideoButton(VideoReactions.label(id, language), compact = true) {
                        video.sendReaction(id)
                        showReactions = false
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                VideoAttachmentMenu(attachments) { showReactions = false }
                VideoButton("😊", compact = true, description = "快捷反應".tr) { showReactions = !showReactions }
                VideoButton("縮小".tr, compact = true) { video.minimized.value = true }
                if (others.isNotEmpty()) {
                    VideoButton((if (split) "大小框" else "上下框").tr, compact = true) { split = !split }
                    VideoButton("對調".tr, compact = true) { swapped = !swapped }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                VideoButton(if (muted) "🔇 " + "取消靜音".tr else "🎤 " + "靜音".tr,
                    background = if (muted) Color(0xCCC62828) else VideoButtonBg, onClick = video::toggleMute)
                VideoAudioButton()
                VideoButton("離開視訊".tr, background = Color(0xFFE53935), onClick = video::leave)
            }
        }
    }
}

/** 聲音從哪裡出來（擴音、聽筒、耳機）：點了選（使用者 2026-12-08）。 */
@Composable
private fun VideoAudioButton() {
    val context = LocalContext.current
    val outs by com.example.wristai.VideoAudioRoute.outs.collectAsState()
    val current by com.example.wristai.VideoAudioRoute.current.collectAsState()
    if (outs.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val now = outs.firstOrNull { it.key == current }
    Box {
        VideoButton("🔊 " + (now?.label ?: "聲音".tr).take(10) + " ▾") { open = true }
        androidx.compose.material3.DropdownMenu(open, { open = false }) {
            for (o in outs) androidx.compose.material3.DropdownMenuItem(
                text = { Text((if (o.key == current) "✓ " else "    ") + o.label) },
                onClick = { open = false; com.example.wristai.VideoAudioRoute.select(context, o.key) },
            )
        }
    }
}

internal val VideoButtonBg = Color(0xB3141414)

@Composable
internal fun VideoButton(label: String, background: Color = VideoButtonBg, compact: Boolean = false, description: String? = null, onClick: () -> Unit) {
    // 深色半透明底＋淡白框：亮的畫面上也看得清楚（使用者 2026-12-08：選項跟背景太接近）
    Text(label, Modifier.clip(RoundedCornerShape(20.dp)).background(background)
        .border(1.dp, Color(0x59FFFFFF), RoundedCornerShape(20.dp)).clickable(onClick = onClick)
        .then(if (description == null) Modifier else Modifier.semantics { contentDescription = description })
        .padding(horizontal = if (compact) 6.dp else 16.dp, vertical = 10.dp), color = Color.White, maxLines = 1, softWrap = false)
}

@Composable
internal fun DirectVideoSurface(track: VideoTrack, mirror: Boolean, overlay: Boolean, fill: Boolean, modifier: Modifier, onTap: (() -> Unit)? = null) {
    val context = LocalContext.current
    // 疊在上面（小框）要在建立時設定，所以 overlay 變了就重建
    val renderer = remember(context, track, overlay) {
        SurfaceViewRenderer(context).apply {
            init(TalkP2P.egl.eglBaseContext, null)
            setMirror(mirror)
            if (overlay) setZOrderMediaOverlay(true)
        }
    }
    renderer.setScalingType(if (fill) RendererCommon.ScalingType.SCALE_ASPECT_FILL else RendererCommon.ScalingType.SCALE_ASPECT_FIT)
    renderer.setMirror(mirror)
    // 點自己的畫面換前後鏡頭（使用者 2026-12-08）
    renderer.setOnClickListener(onTap?.let { tap -> android.view.View.OnClickListener { tap() } })
    if (onTap == null) renderer.isClickable = false
    DisposableEffect(track, renderer) {
        runCatching { track.addSink(renderer) }
        onDispose {
            runCatching { track.removeSink(renderer) }
            renderer.release()
        }
    }
    key(renderer) { AndroidView(factory = { renderer }, modifier = modifier) }
}
