package com.example.wristai.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.voiceai.shared.tr
import com.example.wristai.ui.theme.Brand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * 照片編輯（使用者 2026-12-08，照三星相簿／Kakao 的「編輯後發送」）：
 * 濾鏡、旋轉＋裁切比例、文字、貼圖、畫筆、復原，下面可打一句描述，右上「發送」。
 * 文字、貼圖、筆畫都用相對圖片的比例座標存，最後畫到原尺寸的圖上。
 */
private class EditStroke(val color: Color, val points: List<Offset>)
private class EditItem(val text: String, val color: Color, val emoji: Boolean, x: Float, y: Float) {
    var x by androidx.compose.runtime.mutableFloatStateOf(x)
    var y by androidx.compose.runtime.mutableFloatStateOf(y)
}

private val FILTERS: List<Pair<String, FloatArray>> = listOf(
    "原圖" to floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f),
    "黑白" to floatArrayOf(.299f, .587f, .114f, 0f, 0f, .299f, .587f, .114f, 0f, 0f, .299f, .587f, .114f, 0f, 0f, 0f, 0f, 0f, 1f, 0f),
    "鮮豔" to saturation(1.5f),
    "暖色" to floatArrayOf(1.1f, 0f, 0f, 0f, 10f, 0f, 1.02f, 0f, 0f, 0f, 0f, 0f, .88f, 0f, 0f, 0f, 0f, 0f, 1f, 0f),
    "冷色" to floatArrayOf(.9f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1.12f, 0f, 10f, 0f, 0f, 0f, 1f, 0f),
    "復古" to floatArrayOf(.393f, .769f, .189f, 0f, 0f, .349f, .686f, .168f, 0f, 0f, .272f, .534f, .131f, 0f, 0f, 0f, 0f, 0f, 1f, 0f),
)

private fun saturation(s: Float): FloatArray {
    val m = android.graphics.ColorMatrix().apply { setSaturation(s) }
    return m.array.copyOf()
}

/** 裁切比例：null＝原始。 */
private val ASPECTS: List<Pair<String, Float?>> = listOf("原始" to null, "1:1" to 1f, "4:3" to 4f / 3f, "3:4" to 3f / 4f, "16:9" to 16f / 9f)
private val PEN_COLORS = listOf(Color.White, Color.Black, Color(0xFFFF4D4F), Color(0xFFFFD43B), Color(0xFF51CF66), Color(0xFF339AF0), Color(0xFFCC5DE8))
private val EMOJIS = listOf("😀", "😂", "😍", "🥰", "😎", "🤩", "😭", "😡", "👍", "👏", "🙏", "💪", "❤️", "🔥", "🎉", "⛳", "🍺", "🍜", "📍", "⭐", "🌸", "🐶", "✌️", "💯")

private enum class EditMode { None, Filter, Crop, Draw, Sticker }

private fun decodeForEdit(file: File): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2048) sample *= 2
    BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

/** 旋轉後置中裁成 [aspect]（寬/高）。 */
private fun transform(src: Bitmap, rotation: Int, aspect: Float?): Bitmap {
    val rotated = if (rotation % 360 == 0) src else Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
    if (aspect == null) return rotated
    val w = rotated.width; val h = rotated.height
    val (cw, ch) = if (w.toFloat() / h > aspect) ((h * aspect).roundToInt() to h) else (w to (w / aspect).roundToInt())
    return Bitmap.createBitmap(rotated, (w - cw) / 2, (h - ch) / 2, cw.coerceAtLeast(1), ch.coerceAtLeast(1))
}

private fun render(base: Bitmap, filter: FloatArray, strokes: List<EditStroke>, items: List<EditItem>, out: File): File? = runCatching {
    val w = base.width; val h = base.height
    val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(result)
    c.drawBitmap(base, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = android.graphics.ColorMatrixColorFilter(filter) })
    val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = w * PEN_WIDTH
    }
    for (s in strokes) {
        pen.color = s.color.toArgb()
        val path = android.graphics.Path()
        s.points.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x * w, p.y * h) else path.lineTo(p.x * w, p.y * h) }
        if (s.points.size == 1) c.drawPoint(s.points[0].x * w, s.points[0].y * h, pen) else c.drawPath(path, pen)
    }
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    for (it in items) {
        text.textSize = w * (if (it.emoji) EMOJI_SIZE else TEXT_SIZE)
        text.color = it.color.toArgb()
        text.setShadowLayer(w * 0.004f, 0f, 0f, if (it.color == Color.Black) android.graphics.Color.WHITE else android.graphics.Color.BLACK)
        val fm = text.fontMetrics
        c.drawText(it.text, it.x * w, it.y * h - (fm.ascent + fm.descent) / 2, text)
    }
    out.parentFile?.mkdirs()
    out.outputStream().use { result.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    out
}.getOrNull()

/** 相對圖片寬度的大小（畫面和輸出共用，所以看到的就是送出的）。 */
private const val PEN_WIDTH = 0.012f
private const val TEXT_SIZE = 0.075f
private const val EMOJI_SIZE = 0.14f

private class FilterStep(val before: Int)
private class CropStep(val rotation: Int, val aspect: Float?)

@Composable
internal fun PhotoEditor(file: File, onDismiss: () -> Unit, onSend: (File, String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember(file) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file) { source = withContext(Dispatchers.IO) { decodeForEdit(file) } }
    var rotation by remember { mutableStateOf(0) }
    var aspect by remember { mutableStateOf<Float?>(null) }
    var filter by remember { mutableStateOf(0) }
    var mode by remember { mutableStateOf(EditMode.None) }
    var penColor by remember { mutableStateOf(Color.White) }
    val strokes = remember { mutableStateListOf<EditStroke>() }
    val items = remember { mutableStateListOf<EditItem>() }
    /** 做過的動作（復原用）：筆畫、文字／貼圖、濾鏡、裁切／旋轉。 */
    val history = remember { mutableStateListOf<Any>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var askText by remember { mutableStateOf(false) }
    var caption by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val base: Bitmap? = remember(source, rotation, aspect) { source?.let { transform(it, rotation, aspect) } }
    val shown: ImageBitmap? = remember(base) { base?.asImageBitmap() }
    val matrix = FILTERS[filter].second

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("←", Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onDismiss).padding(12.dp), color = Color.White, fontSize = 24.sp)
                Box(Modifier.weight(1f))
                if (history.isNotEmpty()) TextButton({
                    when (val last = history.removeAt(history.size - 1)) {
                        is EditStroke -> strokes.remove(last)
                        is EditItem -> items.remove(last)
                        is FilterStep -> filter = last.before
                        is CropStep -> { rotation = last.rotation; aspect = last.aspect }
                    }
                }) { Text("復原".tr, color = Color.White) }
                TextButton(enabled = base != null && !sending, onClick = {
                    val b = base ?: return@TextButton
                    sending = true
                    scope.launch {
                        val out = File(context.cacheDir, "edit/edit-${System.currentTimeMillis()}.jpg")
                        val done = withContext(Dispatchers.Default) { render(b, matrix, strokes.toList(), items.toList(), out) }
                        sending = false
                        if (done != null) onSend(done, caption.trim())
                        else android.widget.Toast.makeText(context, "失敗".tr, android.widget.Toast.LENGTH_SHORT).show()
                    }
                }) { Text("發送".tr, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
            }
            // ---------- 圖 ----------
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val img = shown
                if (img != null) {
                    val ratio = img.width.toFloat() / img.height
                    val boxRatio = maxWidth / maxHeight
                    val fit = if (ratio > boxRatio) Modifier.fillMaxWidth().aspectRatio(ratio) else Modifier.height(maxHeight).aspectRatio(ratio)
                    BoxWithConstraints(fit) {
                        val wPx = constraints.maxWidth.toFloat(); val hPx = constraints.maxHeight.toFloat()
                        val density = LocalDensity.current
                        Image(img, "照片".tr, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds,
                            colorFilter = ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(matrix)))
                        Canvas(Modifier.fillMaxSize().then(if (mode == EditMode.Draw) Modifier.pointerInput(penColor) {
                            detectDragGestures(
                                onDragStart = { current = listOf(Offset(it.x / size.width, it.y / size.height)) },
                                onDrag = { change, _ -> current = current + Offset(change.position.x / size.width, change.position.y / size.height) },
                                onDragEnd = { if (current.isNotEmpty()) EditStroke(penColor, current).also { strokes += it; history += it }; current = emptyList() },
                                onDragCancel = { current = emptyList() },
                            )
                        } else Modifier)) {
                            fun draw(color: Color, pts: List<Offset>) {
                                if (pts.isEmpty()) return
                                val path = Path().apply { pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x * size.width, p.y * size.height) else lineTo(p.x * size.width, p.y * size.height) } }
                                drawPath(path, color, style = Stroke(width = size.width * PEN_WIDTH, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                            strokes.forEach { draw(it.color, it.points) }
                            draw(penColor, current)
                        }
                        run {
                            items.forEach { item ->
                                val sizePx = wPx * (if (item.emoji) EMOJI_SIZE else TEXT_SIZE)
                                val fontSp = with(density) { sizePx.toSp() }
                                var sz by remember(item) { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
                                Text(item.text, color = item.color, fontSize = fontSp, fontWeight = FontWeight.Bold, softWrap = false, maxLines = 1,
                                    style = MaterialTheme.typography.bodyLarge.copy(shadow = androidx.compose.ui.graphics.Shadow(
                                        if (item.color == Color.Black) Color.White else Color.Black, blurRadius = 6f)),
                                    modifier = Modifier
                                        .offset { IntOffset((item.x * wPx).roundToInt() - sz.width / 2, (item.y * hPx).roundToInt() - sz.height / 2) }
                                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                                        .onSizeChanged { sz = it }
                                        .pointerInput(item) {
                                            detectDragGestures { change, drag ->
                                                change.consume()
                                                item.x = (item.x + drag.x / wPx).coerceIn(0f, 1f)
                                                item.y = (item.y + drag.y / hPx).coerceIn(0f, 1f)
                                            }
                                        })
                            }
                        }
                    }
                }
            }
            // ---------- 各模式的選項 ----------
            when (mode) {
                EditMode.Filter -> LazyRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)) {
                    items(FILTERS.indices.toList()) { i ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { if (i != filter) { history += FilterStep(filter); filter = i } }) {
                            Box(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                                .then(if (i == filter) Modifier.border(2.dp, Color(0xFFFFD43B), RoundedCornerShape(8.dp)) else Modifier)) {
                                shown?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                                    colorFilter = ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(FILTERS[i].second))) }
                            }
                            Text(FILTERS[i].first.tr, color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                EditMode.Crop -> Row(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically) {
                    Chip("↻ 90°", false) { history += CropStep(rotation, aspect); rotation = (rotation + 90) % 360 }
                    ASPECTS.forEach { (label, a) -> Chip(label.tr, aspect == a) { if (aspect != a) { history += CropStep(rotation, aspect); aspect = a } } }
                }
                EditMode.Draw -> Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    PEN_COLORS.forEach { c ->
                        Box(Modifier.size(30.dp).clip(CircleShape).background(c)
                            .border(if (c == penColor) 3.dp else 1.dp, if (c == penColor) Color(0xFFFFD43B) else Color.Gray, CircleShape)
                            .clickable { penColor = c })
                    }
                }
                EditMode.Sticker -> LazyRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)) {
                    items(EMOJIS) { e ->
                        Text(e, fontSize = 30.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                            EditItem(e, Color.White, emoji = true, x = 0.5f, y = 0.5f).also { items += it; history += it }
                        }.padding(6.dp))
                    }
                }
                EditMode.None -> Unit
            }
            // ---------- 描述 ----------
            TextField(caption, { caption = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("輸入簡短描述。".tr, color = Color.White.copy(alpha = 0.6f)) },
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Black, unfocusedContainerColor = Color.Black,
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Color.White,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
            // ---------- 工具列 ----------
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Tool("◐", "濾鏡".tr, mode == EditMode.Filter) { mode = if (mode == EditMode.Filter) EditMode.None else EditMode.Filter }
                Tool("⟲", "裁切".tr, mode == EditMode.Crop) { mode = if (mode == EditMode.Crop) EditMode.None else EditMode.Crop }
                Tool("T", "文字".tr, false) { mode = EditMode.None; askText = true }
                Tool("☺", "貼圖".tr, mode == EditMode.Sticker) { mode = if (mode == EditMode.Sticker) EditMode.None else EditMode.Sticker }
                Tool("✎", "畫筆".tr, mode == EditMode.Draw) { mode = if (mode == EditMode.Draw) EditMode.None else EditMode.Draw }
            }
        }
        if (askText) {
            var text by remember { mutableStateOf("") }
            var color by remember { mutableStateOf(Color.White) }
            AlertDialog(onDismissRequest = { askText = false },
                title = { Text("文字".tr) },
                text = {
                    Column {
                        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            PEN_COLORS.forEach { c ->
                                Box(Modifier.size(26.dp).clip(CircleShape).background(c)
                                    .border(if (c == color) 3.dp else 1.dp, if (c == color) Brand.Cyan else Color.Gray, CircleShape)
                                    .clickable { color = c })
                            }
                        }
                    }
                },
                dismissButton = { TextButton({ askText = false }) { Text("取消".tr) } },
                confirmButton = { TextButton({
                    askText = false
                    if (text.isNotBlank()) EditItem(text.trim(), color, emoji = false, x = 0.5f, y = 0.5f).also { items += it; history += it }
                }) { Text("完成".tr) } })
        }
    }
}

@Composable
private fun Tool(glyph: String, label: String, active: Boolean, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(glyph, color = if (active) Color(0xFFFFD43B) else Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(label, color = if (active) Color(0xFFFFD43B) else Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(label, color = if (selected) Color.Black else Color.White, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(if (selected) Color(0xFFFFD43B) else Color.White.copy(alpha = 0.15f))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp))
}
