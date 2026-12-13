package com.example.wristai.ui

import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import com.example.voiceai.talkcore.MapCamera
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.LiveLocationMap
import com.example.voiceai.talkcore.LiveMapPoint
import com.example.wristai.ChatDirectMedia
import com.example.wristai.BuildConfig
import com.example.wristai.ui.theme.Brand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.floor

internal fun liveMapPoints(locations: List<ChatDirectMedia.LocationMessage>, names: Map<String,String>): List<LiveMapPoint> = locations.filter { it.live }.mapNotNull { row ->
    row.fix?.let { fix ->
        val id = row.sender ?: "self"
        LiveMapPoint(id, if(row.sender == null) "我".tr else names[id] ?: id.take(12),fix.lat,fix.lon,maxOf(row.at,fix.at),row.activeUntil)
    }
}

@Composable
internal fun GroupLiveMap(points: List<LiveMapPoint>, sharing: Boolean, stop: () -> Unit, onClose: (() -> Unit)? = null) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while(true) { now = System.currentTimeMillis(); delay(1000) } }
    val active = LiveLocationMap.active(points,now)
    var expanded by remember { mutableStateOf(false) }
    if (expanded) Dialog({ expanded = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface { Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp).verticalScroll(rememberScrollState())) {
            MapBody(active,now,sharing,stop,full = true)
            TextButton({ expanded = false }) { Text("返回".tr) }
        } }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) {
        MapBody(active,now,sharing,stop,full = onClose != null)
        Row {
            if(onClose == null) TextButton({ expanded = true },enabled = active.isNotEmpty()) { Text("放大共同地圖".tr) }
            onClose?.let { TextButton(it) { Text("關閉".tr) } }
        }
    }
}

@Composable
private fun MapBody(points: List<LiveMapPoint>, now: Long, sharing: Boolean, stop: () -> Unit, full: Boolean) {
    val context = LocalContext.current
    // Redraw markers independently from fetching the visible base-map viewport.
    val automatic = LiveLocationMap.viewport(points,600,if(full) 500 else 320)
    var camera by remember { mutableStateOf<MapCamera?>(null) }
    val viewport = automatic?.let { camera?.applyTo(it) ?: it }
    val current by rememberUpdatedState(viewport)
    fun move(dx:Double,dy:Double,levels:Int) {
        val v=current ?: return
        camera=(camera ?: MapCamera(v.zoom,v.centerX,v.centerY)).move(dx,dy,levels)
    }
    val key = viewport?.let { "${it.zoom}:${(it.centerX*100000).toInt()}:${(it.centerY*100000).toInt()}:$full" }
    var base by remember(full) { mutableStateOf<Bitmap?>(null) }
    val simulated = BuildConfig.APPLICATION_ID.endsWith(".simulation")
    LaunchedEffect(key) {
        val v = viewport ?: run { base=null; return@LaunchedEffect }
        if(!simulated && camera!=null) delay(180)
        base = withContext(Dispatchers.IO) {
            val bitmap = Bitmap.createBitmap(600,if(full)500 else 320,Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(android.graphics.Color.rgb(232,237,229))
            if(!simulated) {
                val n = 1 shl v.zoom; val world = 256.0*n
                val left = v.centerX*world-300; val top = v.centerY*world-bitmap.height/2
                for(x in floor(left/256).toInt()..floor((left+600)/256).toInt())
                    for(y in floor(top/256).toInt()..floor((top+bitmap.height)/256).toInt()) {
                        if(y !in 0 until n) continue
                        MapThumbs.tile(context,Math.floorMod(x,n),y,v.zoom)?.let { tile ->
                            canvas.drawBitmap(tile,(x*256-left).toFloat(),(y*256-top).toFloat(),null)
                            tile.recycle()
                        }
                    }
            } else {
                val line = Paint().apply { color = android.graphics.Color.LTGRAY; strokeWidth=2f }
                for(x in 0..600 step 60) canvas.drawLine(x.toFloat(),0f,x.toFloat(),bitmap.height.toFloat(),line)
                for(y in 0..bitmap.height step 60) canvas.drawLine(0f,y.toFloat(),600f,y.toFloat(),line)
            }
            bitmap
        }
    }
    val image = remember(base,points,key,now/1000) {
        base?.copy(Bitmap.Config.ARGB_8888,true)?.apply {
            val canvas = Canvas(this)
            viewport?.let { v ->
                val world = 256.0*(1 shl v.zoom)
                v.points.forEach { p ->
                    val x = (300+(p.x-v.centerX)*world).toFloat(); val y = (height/2+(p.y-v.centerY)*world).toFloat()
                    val color = if(p.point.stale(now)) android.graphics.Color.GRAY else intArrayOf(0xff1565c0.toInt(),0xffc62828.toInt(),0xff2e7d32.toInt(),0xff6a1b9a.toInt(),0xffef6c00.toInt(),0xff00838f.toInt())[(p.point.id.hashCode() and Int.MAX_VALUE)%6]
                    canvas.drawCircle(x,y,13f,Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color=android.graphics.Color.WHITE })
                    canvas.drawCircle(x,y,10f,Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color=color })
                    canvas.drawText(p.point.name,x+15,y-10,Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize=18f; this.color=android.graphics.Color.BLACK })
                }
            }
        }
    }
    DisposableEffect(image) { onDispose { image?.recycle() } }
    // Base images are bounded to a single viewport; the coroutine owns their allocation.
    val baseImage = base
    DisposableEffect(baseImage) { onDispose { baseImage?.recycle() } }
    Text("多人位置地圖".tr,style=MaterialTheme.typography.titleMedium,color=Brand.Text)
    if(image != null && viewport != null) {
        Image(image.asImageBitmap(),"多人位置地圖".tr,Modifier.fillMaxWidth().height(if(full)340.dp else 190.dp)
            .testTag("mapCanvas").pointerInput(full) {
                var scale=1f
                detectTransformGestures { _,pan,factor,_ ->
                    scale*=factor
                    val levels=when { scale>=1.5f -> 1; scale<=0.67f -> -1; else -> 0 }
                    if(levels!=0) scale=1f
                    val fit=minOf(size.width/600.0,size.height/(if(full)500.0 else 320.0))
                    if(fit>0) move(pan.x/fit,pan.y/fit,levels)
                }
            })
        Row {
            TextButton({move(0.0,0.0,-1)},Modifier.testTag("zoomOut")) {Text("−")}
            TextButton({move(0.0,0.0,1)},Modifier.testTag("zoomIn")) {Text("+")}
            TextButton({camera=null},Modifier.testTag("fitMap")) {Text("全部位置".tr+" · "+viewport.zoom)}
        }
    }
    else Text("等待位置更新".tr,color=Brand.TextMuted)
    Text(if(simulated) "模擬底圖，未連線地圖服務".tr else "© OpenStreetMap contributors",style=MaterialTheme.typography.labelSmall)
    points.forEach { point -> Text(point.name + " · " + (if(point.stale(now)) "位置已過時" else "即時位置").tr,color=Brand.TextMuted) }
    if(sharing) TextButton(stop) { Text("停止分享".tr) }
}
