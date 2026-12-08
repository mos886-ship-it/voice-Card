package com.example.wristai.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.VideoBoardEvent.Mark
import com.example.voiceai.talkcore.VideoBoardEvent.Point
import com.example.wristai.CallVideoBoard
import com.example.wristai.ChatDirectVideo

@Composable
internal fun VideoBoardScreen(video: ChatDirectVideo, board: CallVideoBoard.View) {
    var drawing by remember(board.id) { mutableStateOf(false) }
    BackHandler { video.minimized.value = true }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VideoButton("縮小".tr, compact = true) { video.minimized.value = true }
            Text("${board.page.index + 1} / ${board.page.total}", color = Color.White)
            VideoButton("結束分享".tr, compact = true, onClick = video.board::end)
        }
        val bitmap = board.image
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds(), contentAlignment = Alignment.Center) {
            if (bitmap == null) Text("正在接收照片".tr, color = Color.White)
            else {
                val aspect = bitmap.width.toFloat() / bitmap.height
                val w = minOf(maxWidth, maxHeight * aspect)
                val h = w / aspect
                var scale by remember(board.page.page) { mutableStateOf(1f) }
                var translation by remember(board.page.page) { mutableStateOf(Offset.Zero) }
                val transforms = rememberTransformableState { zoom, pan, _ ->
                    scale = (scale * zoom).coerceIn(1f, 5f)
                    translation = if (scale == 1f) Offset.Zero else translation + pan
                }
                Box(Modifier.size(w, h).graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = translation.x.coerceIn(-size.width * (scale - 1) / 2, size.width * (scale - 1) / 2)
                    translationY = translation.y.coerceIn(-size.height * (scale - 1) / 2, size.height * (scale - 1) / 2)
                }.then(if (drawing) Modifier else Modifier.transformable(transforms))) {
                    val image = remember(bitmap) { bitmap.asImageBitmap() }
                    Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    val drawingInput = if (drawing) Modifier
                        .pointerInput(board.page.page) {
                            fun Offset.point() = Point((x / size.width).coerceIn(0f, 1f), (y / size.height).coerceIn(0f, 1f))
                            detectTapGestures { offset ->
                                val p = offset.point()
                                video.board.mark(Mark(board.page.page, p, p))
                            }
                        }
                        .pointerInput(board.page.page) {
                            fun Offset.point() = Point((x / size.width).coerceIn(0f, 1f), (y / size.height).coerceIn(0f, 1f))
                            var last: Offset? = null
                            detectDragGestures(onDragStart = { last = it }, onDragEnd = {
                                last = null
                            }) { change, _ ->
                                change.consume()
                                val prev = last ?: change.position
                                if ((change.position - prev).getDistance() >= 3f) {
                                    video.board.mark(Mark(board.page.page, prev.point(), change.position.point()))
                                    last = change.position
                                }
                            }
                        } else Modifier
                    Canvas(Modifier.fillMaxSize().then(drawingInput)) {
                        fun Point.offset() = Offset(x * size.width, y * size.height)
                        val width = size.width * 0.012f
                        for (mark in board.marks) {
                            if (mark.start == mark.end) drawCircle(Color.Red, width / 2, mark.start.offset())
                            else drawLine(Color.Red, mark.start.offset(), mark.end.offset(), width, StrokeCap.Round)
                        }
                    }
                }
            }
        }
        if (board.owner == null && board.page.total > 1) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton({ video.board.select(board.page.index - 1) }, enabled = board.page.index > 0) { Text("上一張".tr) }
                TextButton({ video.board.select(board.page.index + 1) }, enabled = board.page.index < board.page.total - 1) { Text("下一張".tr) }
            }
        }
        VideoCaptionPanel(video)
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            VideoButton((if (drawing) "縮放" else "圈選").tr, compact = true) { drawing = !drawing }
            VideoButton("清除標記".tr, compact = true, onClick = video.board::clear)
            VideoButton("離開視訊".tr, background = Color(0xFFE53935), compact = true, onClick = video::leave)
        }
    }
}
