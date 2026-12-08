package com.example.wristai.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.ChatDirectVideo
import com.example.wristai.TalkP2P
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

/**
 * 聊天視訊：按鈕＋全螢幕視訊畫面。
 * [onStart]：我先開視訊（不是加入別人的）時叫，用來在對話裡放一則「邀請視訊」並推播給對方（使用者 2026-12-07）。
 */
@Composable
internal fun ChatDirectVideoControls(video: ChatDirectVideo, names: Map<String, String>, onStart: () -> Unit = {}) {
    if (!video.available) return
    val context = LocalContext.current
    val local by video.local.collectAsState()
    val remote by video.remote.collectAsState()
    val invites by video.invites.collectAsState()
    val requests by video.joinRequests.collectAsState()
    val muted by video.muted.collectAsState()
    val front by video.front.collectAsState()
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
    TextButton(::start) {
        Text(if (invites.isEmpty()) "視訊".tr else "加入視訊 · {0}".trf(invites.joinToString { names[it].orEmpty() }))
    }
    // 點自己的畫面＝換前後鏡頭。視訊畫面：整個螢幕。版面可選「大小框」（一個大、一個右上角小）或「上下框」，兩邊可以對調（使用者 2026-12-07）
    local?.let { preview ->
        var split by rememberSaveable { mutableStateOf(false) }
        var swapped by rememberSaveable { mutableStateOf(false) }
        Dialog(onDismissRequest = video::leave, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                val others = remote.entries.toList()
                val me = "我".tr
                when {
                    others.isEmpty() -> {
                        DirectVideoSurface(preview, mirror = front, overlay = false, fill = true, modifier = Modifier.fillMaxSize(), onTap = video::switchCamera)
                        Text("等待對方加入視訊".tr, Modifier.align(Alignment.Center), color = Color.White)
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
                                }
                            }
                        }
                        key("small-${smallFirst.first}") {
                            DirectVideoSurface(smallFirst.second, mirror = smallFirst.first == "me" && front, overlay = true, fill = true,
                                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(width = 108.dp, height = 144.dp),
                                onTap = if (smallFirst.first == "me") video::switchCamera else null)
                        }
                    }
                }
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 20.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    if (others.isNotEmpty()) {
                        TextButton({ split = !split }) { Text((if (split) "大小框" else "上下框").tr, color = Color.White) }
                        TextButton({ swapped = !swapped }) { Text("對調".tr, color = Color.White) }
                    }
                    TextButton(video::toggleMute) {
                        Text(if (muted) "🔇 " + "取消靜音".tr else "🎤 " + "靜音".tr, color = if (muted) Color(0xFFFF8A80) else Color.White)
                    }
                    TextButton(video::leave) { Text("離開視訊".tr, color = Color.White) }
                }
            }
        }
    }
}

@Composable
private fun DirectVideoSurface(track: VideoTrack, mirror: Boolean, overlay: Boolean, fill: Boolean, modifier: Modifier, onTap: (() -> Unit)? = null) {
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
