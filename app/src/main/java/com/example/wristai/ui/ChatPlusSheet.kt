package com.example.wristai.ui

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.tr
import com.example.wristai.FoodPhotos
import com.example.wristai.ui.theme.Brand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 「＋」選單裡清單的一列（圖示＋字）。 */
@Composable
internal fun PlusRow(glyph: String, tint: Color, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(tint), contentAlignment = Alignment.Center) {
            Text(glyph, fontSize = 17.sp)
        }
        Spacer(Modifier.width(18.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = Brand.Text)
    }
}

@Composable
internal fun PlusDivider() = HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Brand.Outline)

internal object PlusTint {
    val photo = Color(0xFF22B573); val place = Color(0xFF3D8BFD); val call = Color(0xFF22B573)
    val text = Color(0xFF8A94A6); val voice = Color(0xFFF0506E)
}

/**
 * 聊天室／視訊中的「＋」（照使用者 2026-12-08 給的 Kakao 配置）：
 * 上面「最新照片」（可左右拖）：相機格（camera＝true 才有）＋最近 10 張照片＋「查看全部」，點了選（右上角號碼）、可多選，右上「發送」一次送出；角落放大鈕先看大圖。
 * 下面一列一列（[PlusRow]、[PlusDivider]）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatPlusSheet(
    camera: Boolean,
    onSendPhotos: (List<Uri>) -> Unit,
    /** 「查看全部」沒拿到照片權限時的退路：開系統相片挑選器。 */
    onSeeAll: () -> Unit,
    onDismiss: () -> Unit,
    /** rows 收到 seeAll：「照片」列也開 App 內全部照片頁（2026-12-08 使用者）。 */
    rows: @Composable androidx.compose.foundation.layout.ColumnScope.(seeAll: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val selected = remember { mutableStateListOf<Uri>() }
    var preview by remember { mutableStateOf<Uri?>(null) }
    var showAll by remember { mutableStateOf(false) }
    fun toggle(uri: Uri) { if (uri in selected) selected.remove(uri) else if (selected.size < 10) selected.add(uri) }
    fun sendSelected() { onSendPhotos(selected.toList()); showAll = false; onDismiss() }
    var granted by remember { mutableStateOf(RecentPhotos.allowed(context)) }
    var capture by remember { mutableStateOf<java.io.File?>(null) }
    // 按「查看全部」時還沒權限：先要權限，給了就開 App 內頁面，不給才用系統挑選器（使用者 2026-12-08「沒看到發送」）
    var seeAllAfterAccess by remember { mutableStateOf(false) }
    val access = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = RecentPhotos.allowed(context)
        if (seeAllAfterAccess) { seeAllAfterAccess = false; if (granted) showAll = true else onSeeAll() }
    }
    fun seeAll() { if (granted) showAll = true else { seeAllAfterAccess = true; access.launch(RecentPhotos.permissions) } }
    val recent by produceState(emptyList<Uri>(), granted) { value = if (granted) RecentPhotos.list(context, limit = 10) else emptyList() }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = capture; capture = null
        if (ok && f != null && f.length() > 0) { onSendPhotos(listOf(Uri.fromFile(f))); onDismiss() } else f?.delete()
    }
    val openCamera = rememberCameraAccess {
        val (f, uri) = FoodPhotos.newCaptureUri(context)
        capture = f
        runCatching { takePicture.launch(uri) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Brand.Surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("最新照片".tr, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Brand.Text)
                SendPill(selected.size, ::sendSelected)
            }
            Spacer(Modifier.size(10.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (camera) item {
                    Tile(Modifier.background(Brand.SurfaceHigh).clickable { openCamera() }) {
                        Text("📷", fontSize = 34.sp, modifier = Modifier.align(Alignment.Center))
                    }
                }
                if (!granted) item {
                    Tile(Modifier.background(Brand.SurfaceHigh).clickable { access.launch(RecentPhotos.permissions) }) {
                        Text("允許顯示最近的照片".tr, Modifier.align(Alignment.Center).padding(10.dp),
                            style = MaterialTheme.typography.labelMedium, color = Brand.TextMuted)
                    }
                }
                items(recent, key = { it.toString() }) { uri ->
                    PhotoCell(uri, selected.indexOf(uri), Modifier.size(116.dp), { toggle(uri) }) { preview = uri }
                }
                // 最近 10 張之後：查看全部（使用者 2026-12-08，照 Kakao）
                item {
                    Column(Modifier.size(width = 116.dp, height = 116.dp).clip(RoundedCornerShape(16.dp)).clickable { seeAll() },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Box(Modifier.size(46.dp).clip(CircleShape).background(Brand.SurfaceHigh), contentAlignment = Alignment.Center) {
                            Text("→", fontSize = 22.sp, color = Brand.Text)
                        }
                        Spacer(Modifier.size(8.dp))
                        Text("查看全部".tr, style = MaterialTheme.typography.bodyMedium, color = Brand.TextMuted)
                    }
                }
            }
            PlusDivider()
            rows(::seeAll)
        }
    }
    // 查看全部：App 內的全部照片（使用者 2026-12-08「缺了發送這個動作」，照 Kakao；沒權限才用系統挑選器）
    if (showAll) AllPhotosDialog(camera, selected, ::toggle, onPreview = { preview = it }, onCamera = { showAll = false; openCamera() },
        onSend = ::sendSelected, onClose = { showAll = false })
    preview?.let { uri ->
        ChatPhotoDialog(uri, onDismiss = { preview = null }, onSend = { preview = null; onSendPhotos(listOf(uri)); onDismiss() })
    }
}

/** 「N 發送」：沒選灰色；選了主色、數字在前（照 Kakao）。 */
@Composable
private fun SendPill(n: Int, onSend: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(20.dp)).background(if (n > 0) Brand.Cyan else Brand.SurfaceHigh)
        .clickable(enabled = n > 0, onClick = onSend).padding(horizontal = 18.dp, vertical = 8.dp)) {
        Text(if (n > 0) "$n " + "發送".tr else "發送".tr, color = if (n > 0) Brand.Bg else Brand.TextFaint,
            style = MaterialTheme.typography.labelLarge)
    }
}

/** 一格照片：點了選／取消（右上圈＋號碼，選了加主色框），左下 ⤢ 看大圖。 */
@Composable
private fun PhotoCell(uri: Uri, index: Int, modifier: Modifier, onToggle: () -> Unit, onPreview: () -> Unit) {
    val context = LocalContext.current
    Box(modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onToggle)
        .then(if (index >= 0) Modifier.border(3.dp, Brand.Cyan, RoundedCornerShape(12.dp)) else Modifier)) {
        val thumb by produceState<Bitmap?>(null, uri) { value = RecentPhotos.thumbnail(context, uri) }
        thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp).clip(CircleShape)
            .background(if (index >= 0) Brand.Cyan else Color.Black.copy(alpha = 0.18f))
            .border(2.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
            if (index >= 0) Text("${index + 1}", color = Brand.Bg, style = MaterialTheme.typography.labelMedium)
        }
        Box(Modifier.align(Alignment.BottomStart).padding(6.dp).size(26.dp).clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = onPreview), contentAlignment = Alignment.Center) {
            Text("⤢", color = Color.White, fontSize = 15.sp)
        }
    }
}

/**
 * 查看全部：上「✕｜查看全部 總數｜N 發送」，已選的小縮圖一排（右上 ✕ 取消），下面三欄全部照片（新到舊）；
 * 聊天室第一格是相機。選取跟「最新照片」共用。
 */
@Composable
private fun AllPhotosDialog(camera: Boolean, selected: List<Uri>, onToggle: (Uri) -> Unit, onPreview: (Uri) -> Unit,
                            onCamera: () -> Unit, onSend: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val all by produceState<List<Uri>?>(null) { value = RecentPhotos.list(context, limit = Int.MAX_VALUE) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Brand.Surface).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("✕", fontSize = 22.sp, color = Brand.Text, modifier = Modifier.clip(CircleShape).clickable(onClick = onClose).padding(12.dp))
                Text("查看全部".tr + (all?.let { " ${it.size}" } ?: ""), Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Brand.Text)
                SendPill(selected.size, onSend)
            }
            if (selected.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(selected, key = { "s$it" }) { uri ->
                    Box(Modifier.size(64.dp)) {
                        val thumb by produceState<Bitmap?>(null, uri) { value = RecentPhotos.thumbnail(context, uri) }
                        thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop) }
                        Box(Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))
                            .clickable { onToggle(uri) }, contentAlignment = Alignment.Center) { Text("✕", color = Color.White, fontSize = 12.sp) }
                    }
                }
            }
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Fixed(3),
                Modifier.fillMaxSize(), contentPadding = PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (camera) item {
                    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(Brand.SurfaceHigh).clickable(onClick = onCamera),
                        contentAlignment = Alignment.Center) { Text("📷", fontSize = 34.sp) }
                }
                val list = all.orEmpty()
                items(list.size, key = { list[it].toString() }) { i ->
                    val uri = list[i]
                    PhotoCell(uri, selected.indexOf(uri), Modifier.aspectRatio(1f), { onToggle(uri) }) { onPreview(uri) }
                }
            }
        }
    }
}

@Composable
private fun Tile(modifier: Modifier, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(Modifier.size(116.dp).clip(RoundedCornerShape(16.dp)).then(modifier), content = content)
}

/** 相簿「照片」：系統的相片挑選器，一次最多 10 張。 */
@Composable
internal fun rememberPickPhotos(onPicked: (List<Uri>) -> Unit): () -> Unit {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { if (it.isNotEmpty()) onPicked(it) }
    return { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

/** 手機相簿最近的照片（要相片讀取權限；Android 14 只給部分照片時也算，只列得到給的那些）。 */
internal object RecentPhotos {
    val permissions: Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun allowed(context: Context) = permissions.any { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    suspend fun list(context: Context, limit: Int = 30): List<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val out = mutableListOf<Uri>()
            context.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Images.Media._ID),
                null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
                while (c.moveToNext() && out.size < limit) out += ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0))
            }
            out
        }.getOrDefault(emptyList())
    }

    suspend fun thumbnail(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(uri, Size(320, 320), null)
            else context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 8 }) }
        }.getOrNull()
    }
}
