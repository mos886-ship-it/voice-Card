package com.example.wristai.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.ChatDirectVideo
import com.example.wristai.TalkP2P
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

@Composable
internal fun ChatDirectVideoControls(video: ChatDirectVideo, names: Map<String, String>) {
    if (!video.available) return
    val context = LocalContext.current
    val local by video.local.collectAsState()
    val remote by video.remote.collectAsState()
    val invites by video.invites.collectAsState()
    val required = remember { arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO) }
    fun join() {
        if (!video.join()) Toast.makeText(context, "無法開啟視訊".tr, Toast.LENGTH_SHORT).show()
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (required.all { grants[it] == true }) join()
    }
    TextButton({
        if (required.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) join()
        else permissions.launch(required)
    }) {
        Text(if (invites.isEmpty()) "視訊".tr else "加入視訊 · {0}".trf(invites.joinToString { names[it].orEmpty() }))
    }
    // 視訊畫面：整個螢幕，對方的影像放大（照比例），自己的小畫面放右上角（使用者 2026-12-07：原本框比例不對、對方很小）
    local?.let { preview ->
        Dialog(onDismissRequest = video::leave, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                if (remote.isEmpty()) {
                    Text("等待對方加入視訊".tr, Modifier.align(Alignment.Center), color = Color.White)
                } else {
                    Column(Modifier.fillMaxSize()) {
                        for ((peer, track) in remote) key(peer) {
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                DirectVideoSurface(track, mirror = false, overlay = false, modifier = Modifier.fillMaxSize())
                                Text(names[peer].orEmpty(), Modifier.align(Alignment.TopStart).padding(12.dp), color = Color.White)
                            }
                        }
                    }
                }
                DirectVideoSurface(preview, mirror = true, overlay = true,
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(width = 108.dp, height = 144.dp))
                TextButton(video::leave, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)) {
                    Text("離開視訊".tr, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun DirectVideoSurface(track: VideoTrack, mirror: Boolean, overlay: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val renderer = remember(context, track) {
        SurfaceViewRenderer(context).apply {
            init(TalkP2P.egl.eglBaseContext, null)
            setMirror(mirror)
            // 對方：照比例完整顯示；自己的小畫面：填滿裁切，並疊在對方畫面上面
            setScalingType(if (overlay) RendererCommon.ScalingType.SCALE_ASPECT_FILL else RendererCommon.ScalingType.SCALE_ASPECT_FIT)
            if (overlay) setZOrderMediaOverlay(true)
        }
    }
    DisposableEffect(track, renderer) {
        runCatching { track.addSink(renderer) }
        onDispose {
            runCatching { track.removeSink(renderer) }
            renderer.release()
        }
    }
    key(renderer) { AndroidView(factory = { renderer }, modifier = modifier) }
}
