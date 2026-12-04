package com.example.wristai.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
    local?.let { preview ->
        AlertDialog(
            onDismissRequest = video::leave,
            title = { Text("視訊".tr) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (remote.isEmpty()) Text("等待對方加入視訊".tr)
                    DirectVideoSurface(preview, true, Modifier.fillMaxWidth().height(108.dp))
                    if (remote.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for ((peer, track) in remote) key(peer) {
                            Column(Modifier.weight(1f)) {
                                Text(names[peer].orEmpty())
                                DirectVideoSurface(track, false, Modifier.fillMaxWidth().height(116.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(video::leave) { Text("離開視訊".tr) } },
        )
    }
}

@Composable
private fun DirectVideoSurface(track: VideoTrack, mirror: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val renderer = remember(context, track) {
        SurfaceViewRenderer(context).apply {
            init(TalkP2P.egl.eglBaseContext, null)
            setMirror(mirror)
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
