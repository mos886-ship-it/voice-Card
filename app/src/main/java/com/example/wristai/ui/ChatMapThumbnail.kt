package com.example.wristai.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.wristai.ui.theme.Brand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/**
 * 聊天位置訊息的地圖縮圖（使用者 2026-12-07：位置改用縮圖，不要只有文字）。
 * 用 OpenStreetMap 的公開圖塊（免費；要標示 © OpenStreetMap、帶 User-Agent、圖塊存本機重複用）。
 * 地圖服務只會知道這支手機看了哪一帶的圖塊，看不到聊天內容。iOS 用 MKMapSnapshotter。
 */
@Composable
internal fun ChatMapThumbnail(lat: Double, lon: Double, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val key = "%.5f,%.5f".format(java.util.Locale.US, lat, lon)
    var image by remember(key) { mutableStateOf(MapThumbs.memory.get(key)) }
    val visible by com.example.wristai.MainActivity.visible.collectAsState()
    LaunchedEffect(key,visible) {
        if(!visible || com.example.wristai.BuildConfig.APPLICATION_ID.endsWith(".simulation")) return@LaunchedEffect
        if (image == null) image = withContext(Dispatchers.IO) { MapThumbs.render(context, lat, lon) }?.also { MapThumbs.memory.put(key, it) }
    }
    Box(modifier.fillMaxWidth().height(130.dp).clip(RoundedCornerShape(10.dp)).background(Brand.TextMuted.copy(alpha = 0.15f))) {
        image?.let { Image(it, "地圖".tr, Modifier.fillMaxWidth().height(130.dp), contentScale = ContentScale.Crop) }
            ?: Text("地圖".tr, Modifier.align(Alignment.Center), color = Brand.TextMuted)
        Text("© OpenStreetMap", Modifier.align(Alignment.BottomEnd).background(Color.White.copy(alpha = 0.7f)).padding(horizontal = 3.dp),
            style = MaterialTheme.typography.labelSmall, color = Color.DarkGray)
    }
}

internal object MapThumbs {
    private const val ZOOM = 16
    private const val TILE = 256
    private const val WIDTH = 420
    private const val HEIGHT = 230
    val memory = LruCache<String, ImageBitmap>(24)

    /** 拼 2×2 圖塊、裁成以位置為中心的長方形、畫上紅點。網路失敗回 null。 */
    fun render(context: Context, lat: Double, lon: Double): ImageBitmap? = runCatching {
        val n = 1 shl ZOOM
        val x = (lon + 180.0) / 360.0 * n
        val rad = Math.toRadians(lat.coerceIn(-85.0, 85.0))
        val y = (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n
        val tx0 = floor(x - 0.5).toInt()
        val ty0 = floor(y - 0.5).toInt()
        val canvasBitmap = Bitmap.createBitmap(TILE * 2, TILE * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBitmap)
        for (dx in 0..1) for (dy in 0..1) {
            val tile = tile(context, Math.floorMod(tx0 + dx, n), (ty0 + dy).coerceIn(0, n - 1)) ?: return null
            canvas.drawBitmap(tile, (dx * TILE).toFloat(), (dy * TILE).toFloat(), null)
        }
        val px = ((x - tx0) * TILE).toInt()
        val py = ((y - ty0) * TILE).toInt()
        val left = (px - WIDTH / 2).coerceIn(0, TILE * 2 - WIDTH)
        val top = (py - HEIGHT / 2).coerceIn(0, TILE * 2 - HEIGHT)
        val out = Bitmap.createBitmap(canvasBitmap, left, top, WIDTH, HEIGHT)
        val pin = Canvas(out)
        val cx = (px - left).toFloat()
        val cy = (py - top).toFloat()
        pin.drawCircle(cx, cy, 13f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
        pin.drawCircle(cx, cy, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(229, 57, 53) })
        out.asImageBitmap()
    }.getOrNull()

    internal fun tile(context: Context, x: Int, y: Int, zoom: Int = ZOOM): Bitmap? {
        val dir = File(context.cacheDir, "osm_tiles").apply { mkdirs() }
        val file = File(dir, "${zoom}_${x}_${y}.png")
        if (file.isFile && System.currentTimeMillis() - file.lastModified() < 30L * 24 * 3600 * 1000) {
            BitmapFactory.decodeFile(file.path)?.let { return it }
        }
        val conn = URL("https://tile.openstreetmap.org/$zoom/$x/$y.png").openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = 8_000
            conn.readTimeout = 8_000
            conn.setRequestProperty("User-Agent", "Dylan-chat-map/1.1 (Android)")
            if (conn.responseCode != 200) return null
            if (conn.contentLengthLong > 1024 * 1024) return null
            val bytes = conn.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
                while(true) { val read = input.read(buffer); if(read < 0) break
                    if(output.size() + read > 1024 * 1024) return null
                    output.write(buffer,0,read)
                }; output.toByteArray()
            }
            runCatching { file.writeBytes(bytes) }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            if(bounds.outWidth != TILE || bounds.outHeight != TILE) return null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } finally {
            conn.disconnect()
        }
    }
}
