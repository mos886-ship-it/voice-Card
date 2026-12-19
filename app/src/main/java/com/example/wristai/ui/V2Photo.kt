package com.example.wristai.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.MealPortion
import com.example.voiceai.shared.trf
import com.example.wristai.FoodPhotos
import com.example.wristai.FoodRepeat
import com.example.wristai.MeetingStatus
import com.example.wristai.MeetingStore
import com.example.wristai.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 拍（補齊 8 頁 data-screen="photo"，扇形選單「拍」）：拍照或從相簿選（最多 3 張）→「存進飲食並打卡」建一筆飲食記錄交給大D 辨識
 * （跟舊的拍照記錄同一條路：FoodPhotos.createPhotoOnly），辨識完在「辨識結果」卡顯示真的估算。
 * 原稿取景框裡的「牛肉麵 · 約 860 大卡」等框選標籤是示意，不畫（沒有即時辨識）。
 * 鏡頭方向由系統相機決定。藥袋及記分卡只在裝置上讀字並經使用者確認。
 */
@Composable internal fun PhotoPage(
    back: () -> Unit,
    targets: List<Pair<Int, String>> = emptyList(),
    post: suspend (Int, String, List<String>) -> Boolean = { _, _, _ -> false },
    open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val meetings by MeetingStore.meetings.collectAsState()
    val staged = remember { mutableStateListOf<File>() }
    var busy by remember { mutableStateOf(false) }
    var capture by remember { mutableStateOf<File?>(null) }
    var sharing by remember { mutableStateOf(false) }
    val remote = LocalV2Live.current
    var target by remember { mutableStateOf<Int?>(null) }
    var disclose by remember { mutableStateOf(false) }
    var checkinOnly by remember { mutableStateOf(false) }
    var savedId by rememberSaveable { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }

    fun addFrom(uris: List<Uri>, cleanup: File? = null) {
        if (uris.isEmpty()) { cleanup?.delete(); return }
        busy = true
        scope.launch {
            val files = withContext(Dispatchers.IO) { uris.mapNotNull { FoodPhotos.stage(context, it, fromGallery = cleanup == null) } }
            cleanup?.delete()
            staged.addAll(files.take(FoodPhotos.MAX - staged.size))
            savedId = null; note = null; sharing = false; disclose = false; target = null; checkinOnly = false; busy = false
        }
    }
    var front by rememberSaveable { mutableStateOf(false) }
    val lens = remember(front) {
        object : ActivityResultContracts.TakePicture() {
            override fun createIntent(context: android.content.Context, input: Uri): android.content.Intent =
                super.createIntent(context, input).apply {
                    putExtra("android.intent.extras.CAMERA_FACING", if (front) 1 else 0)
                    putExtra("android.intent.extra.USE_FRONT_CAMERA", front)
                }
        }
    }
    val camera = rememberLauncherForActivityResult(lens) { ok ->
        val f = capture; capture = null
        if (ok && f != null && f.length() > 0) addFrom(listOf(Uri.fromFile(f)), cleanup = f) else f?.delete()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(FoodPhotos.MAX)) { addFrom(it) }
    val openCamera = rememberCameraAccess {
        val (f, uri) = FoodPhotos.newCaptureUri(context); capture = f
        runCatching { camera.launch(uri) }
    }
    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { FoodPhotos.startGeo(context) }
    LaunchedEffect(Unit) {
        FoodPhotos.clearStaging(context)
        val prefs = context.getSharedPreferences("wristai_ui", android.content.Context.MODE_PRIVATE)
        if (!com.example.voiceai.shared.GeoFix.hasPermission(context) && !prefs.getBoolean("asked_location", false)) {
            prefs.edit().putBoolean("asked_location", true).apply()
            locPerm.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
        } else FoodPhotos.startGeo(context)
    }
    DisposableEffect(Unit) { onDispose { if (savedId == null) FoodPhotos.cancelGeo() } }
    var portion by rememberSaveable { mutableStateOf(100) }
    var selectedMeal by rememberSaveable { mutableStateOf<String?>(null) }
    val room = staged.size < FoodPhotos.MAX && !busy
    val saved = savedId?.let { id -> meetings.firstOrNull { it.id == id } }

    Column(Modifier.fillMaxSize().testTag("photoBody").verticalScroll(rememberScrollState())
        .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp)) {
        DailyTitle("‹ " + "返回".tr, R.raw.v2_photo, "拍照打卡".tr, "拍美食・拍打卡".tr, Daily.goldSoft, tint(Color(0xFF7A5A06)), back)
        Viewfinder(staged.toList(), busy) { f -> staged.remove(f); f.delete() }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(25.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            SideButton("🖼 " + "相簿".tr, "ph:album", dim = !room) {
                if (room) picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            Box(Modifier.size(72.dp).testTag("ph:shutter").semantics { contentDescription = "拍照".tr }.alpha(if (room) 1f else .45f)
                .clip(CircleShape).background(Daily.card, CircleShape).border(2.67.dp, tint(Color(0xFFDEC98F)), CircleShape)
                .clickable(role = Role.Button) { if (room) openCamera() }.padding(5.dp)) {
                Box(Modifier.fillMaxSize().border(2.dp, tint(Color(0xFFE4D3A3)), CircleShape))
            }
            SideButton("🔄 " + "鏡頭".tr, "ph:lens", dim = busy) {
                if (!busy) {
                    front = !front
                    note = (if (front) "前鏡頭".tr else "後鏡頭".tr) + " · " + "依相機支援情況切換".tr
                }
            }
        }
        Label(when {
            busy -> "處理照片中…".tr
            staged.isEmpty() -> "對準食物拍照，存進飲食後大D 辨識熱量與營養".tr
            else -> "已選 {0} 張（最多 {1} 張），可以再拍或存進飲食".trf(staged.size, FoodPhotos.MAX)
        }, 14.72f, Daily.green, 900, 23.55f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("ph:status"))
        Spacer(Modifier.height(14.dp))
        DCard(tag = "ph:result") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val dish = saved?.let { FoodRepeat.dish(it.title) }?.takeIf { it.isNotBlank() }
                Label(if (dish != null) "辨識結果 · {0}".trf(dish) else "辨識結果".tr, 16f, Daily.navy, 700, 26.4f, modifier = Modifier.weight(1f))
                Box(Modifier.background(Daily.goldSoft, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp)) { Label("AI 估算".tr, 12f, tint(Color(0xFF7A5A06)), 900, 19.8f) }
            }
            val n = saved?.nutrition
            when {
                saved == null -> DP(if (staged.isEmpty()) "拍好照片按「存進飲食並打卡」，大D 辨識完會在這裡列出估算熱量與營養。".tr
                                    else "按「存進飲食並打卡」，大D 開始辨識這 {0} 張照片。".trf(staged.size), Modifier.padding(top = 4.dp).testTag("ph:resultNote"))
                saved.status == MeetingStatus.FAILED -> DP("辨識失敗：{0}".trf(saved.error ?: "--"), Modifier.padding(top = 4.dp).testTag("ph:resultNote"))
                n == null -> DP("辨識中…完成後這裡會更新，也會出現在飲食記錄。".tr, Modifier.padding(top = 4.dp).testTag("ph:resultNote"))
                else -> {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp).padding(horizontal = 2.dp, vertical = 11.dp).testTag("ph:item")) {
                        Column(Modifier.weight(1f)) {
                            Label(FoodRepeat.dish(saved.title).ifBlank { "這一餐".tr }, 16f, Daily.navy, 700, 22.4f)
                            Label("蛋白質 {0} g · 碳水 {1} g · 脂肪 {2} g".trf(n.protein, n.carbs, n.fat), 13.6f, Daily.muted, 400, 19.72f)
                        }
                        Label("約 {0} 大卡".trf(n.kcal), 16f, Daily.navy, 700, 22.4f)
                    }
                    DRule(true)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 9.dp)) {
                        Label("這一餐".tr, 14.88f, Daily.muted, 400, 24.55f, modifier = Modifier.weight(1f))
                        Label("約 {0} 大卡（估算）".trf(n.kcal), 14.88f, Daily.navy, 700, 24.55f, modifier = Modifier.testTag("ph:kcal"))
                    }
                    DRule(true)
                }
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("小份", "正常份量", "大份").forEach { p ->
                    val percent=when(p){"小份"->70;"大份"->130;else->100}
                    DPill(p.tr, portion == percent, "ph:portion:$p", pending = saved!=null, minWidth = 60f) {
                        if(saved==null){portion=percent;note=p.tr+" · "+percent+"%"}
                        else note="到飲食記錄看 ›".tr
                    }
                }
            }
            val meal = selectedMeal ?: saved?.nutrition?.meal?.trim()?.takeIf { it.isNotBlank() } ?: FoodRepeat.mealNow()
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("早餐", "午餐", "晚餐", "點心").forEach { m ->
                    DPill(m.tr, m == meal, "ph:meal:$m", pending = saved!=null, minWidth = 60f) {
                        if(saved==null){selectedMeal=m;note=m.tr}else note="到飲食記錄看 ›".tr
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            DSwitchRow("貼上家庭群佈告欄".tr, "分享好吃，熱量預設不公開".tr, sharing, "ph:board") {
                if (targets.isEmpty()) note = "目前沒有可分享的群組。".tr
                else {
                    sharing = !sharing
                    target = null
                    disclose = false
                    checkinOnly = false
                }
            }
            if (sharing) targets.forEach { (id, name) ->
                DPill(name, target == id, "ph:group:$id") { target = id }
            }
            DRule(true)
            DSwitchRow("公開熱量營養".tr, "勾選才公開，預設只留給自己".tr, disclose, "ph:public", pending = !sharing || checkinOnly) {
                if (sharing && !checkinOnly) disclose = !disclose
                else note = "勾選才公開，預設只留給自己".tr
            }
            DRule(true)
            Box(Modifier.alpha(if (staged.isNotEmpty() && !busy) 1f else .45f)) {
                DCta("存進飲食並打卡".tr, "ph:save", Daily.goldSoft, tint(Color(0xFFDEC98F)), tint(Color(0xFF6B4E08))) {
                    if (staged.isEmpty() || busy) { note = "先拍照或從相簿選照片。".tr; return@DCta }
                    checkinOnly = false
                    savedId = FoodPhotos.createPhotoOnly(context, staged.toList(),portion,selectedMeal)
                    staged.clear()
                    note = "已存進飲食記錄，大D 辨識中。".tr
                }
            }
            if (saved == null) DCta("只打卡，不記熱量".tr, "ph:checkin", Daily.card, Daily.line2) {
                when {
                    staged.isEmpty() || busy -> note = "先拍照或從相簿選照片。".tr
                    targets.isEmpty() -> note = "目前沒有可分享的群組。".tr
                    else -> {
                        sharing = true
                        disclose = false
                        checkinOnly = true
                    }
                }
            }
            val destination = targets.firstOrNull { it.first == target }
            if (sharing && destination != null && !busy && (checkinOnly || saved != null) && (!disclose || n != null)) {
                val text = "分享打卡".tr + " · " + MealPortion.publicLabel(meal).tr +
                    if (disclose && n != null) " · " + "約 {0} 大卡".trf(n.kcal) + " · " +
                        "蛋白質 {0} g · 碳水 {1} g · 脂肪 {2} g".trf(n.protein, n.carbs, n.fat) else ""
                val images = if (checkinOnly) staged.toList() else saved?.let { FoodPhotos.files(context, it.id) }.orEmpty()
                DP(destination.second + " · " + text)
                BoardPhotoPreview(images)
                DPill("確認分享".tr, tag = "ph:confirm") {
                    if (images.isEmpty() || busy) return@DPill
                    busy = true
                    scope.launch {
                        val refs = withContext(Dispatchers.IO) { saveBoardPhotos(context, images) }
                        val published = refs != null && post(destination.first, text, refs)
                        busy = false
                        if (!published) {
                            note = if (remote) "照片未發布，請確認連線和群組成員的裝置金鑰後再試。".tr else "未儲存".tr
                            return@launch
                        }
                        sharing = false
                        disclose = false
                        target = null
                        checkinOnly = false
                        note = "已貼到佈告欄".tr
                    }
                }
            }
            DStatus(note, "ph:note")
            if (saved != null) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Label("到飲食記錄看 ›".tr, 14.4f, Daily.azure, 900, 23.76f, modifier = Modifier.testTag("ph:log")
                    .clickable(role = Role.Button) { open("foodlog") })
                Label("回飲食頁 ›".tr, 14.4f, Daily.azure, 900, 23.76f, modifier = Modifier.testTag("ph:backFood")
                    .clickable(role = Role.Button) { open("food") })
            }
        }
        Spacer(Modifier.height(12.dp))
        DCard(tag = "ph:more") {
            DH4("不只拍食物".tr)
            DP("拍藥袋整理用藥提醒、拍記分卡帶入球場 par 與碼數、拍活動照片貼佈告欄——大D 分得出來，存之前都會先讓你確認。".tr)
            if (staged.isNotEmpty() && !busy) key(staged.toList()) {
                PhotoExtras(staged.toList(), targets, post)
            }
        }
        Label("照片會縮小、去掉位置資訊後交給大D 辨識；照片和拍攝地點留在這支手機的記錄裡。".tr,
            14.08f, Daily.muted, 400, 23.23f, modifier = Modifier.padding(top = 12.dp))
    }
}

/** 原稿 .viewfinder：230 高、圓角 18、金色漸層、四角白框；有照片就顯示照片（可刪），沒有就放「拍」的鳥。 */
@Composable private fun Viewfinder(files: List<File>, busy: Boolean, remove: (File) -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(Modifier.fillMaxWidth().height(230.dp).testTag("ph:viewfinder").clip(shape)
        .background(Brush.linearGradient(listOf(tint(Color(0xFFF3E3BC)), tint(Color(0xFFE8C98F)), tint(Color(0xFFD9A85C)))), shape)
        .border(Daily.hair, tint(Color(0xFFDEC98F)), shape), contentAlignment = Alignment.Center) {
        val first = files.firstOrNull()
        if (first != null) {
            val bmp = remember(first) { BitmapFactory.decodeFile(first.path)?.asImageBitmap() }
            bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                files.forEachIndexed { i, f ->
                    Box(Modifier.testTag("ph:photo:$i").background(tint(Color(0xF0FFFCF3)), CircleShape).border(Daily.hair, tint(Color(0xFFDEC98F)), CircleShape)
                        .clickable(role = Role.Button) { remove(f) }.padding(horizontal = 11.dp, vertical = 3.dp)) {
                        Label("第 {0} 張 ✕".trf(i + 1), 12.8f, Daily.navy, 900, 21.12f)
                    }
                }
            }
        } else Box(Modifier.alpha(if (busy) .5f else 1f)) { Bird(R.raw.v2_photo, 96f) }
        val c = tint(Color(0xE6FFFCF3))
        Box(Modifier.fillMaxSize().padding(13.dp).drawBehind {
            val s = 30.dp.toPx(); val w = 2.67.dp.toPx()
            listOf(Offset(0f, 0f) to Offset(1f, 1f), Offset(size.width, 0f) to Offset(-1f, 1f),
                Offset(0f, size.height) to Offset(1f, -1f), Offset(size.width, size.height) to Offset(-1f, -1f)).forEach { (o, d) ->
                drawLine(c, o, Offset(o.x + d.x * s, o.y), w); drawLine(c, o, Offset(o.x, o.y + d.y * s), w)
            }
        })
    }
}

@Composable private fun SideButton(label: String, tag: String, dim: Boolean, click: () -> Unit) {
    Box(Modifier.heightIn(min = 44.dp).testTag(tag).alpha(if (dim) .45f else 1f).clip(CircleShape).background(Daily.card, CircleShape)
        .border(Daily.hair, Daily.line2, CircleShape).clickable(role = Role.Button, onClick = click).padding(horizontal = 15.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center) { Label(label, 14.08f, Daily.navy2, 900, 20f) }
}

internal fun boardDirectory(context: android.content.Context) = File(context.filesDir, "v2-board-photos")

// Publish only freshly encoded pixels. Do not copy EXIF, location sidecars or source filenames.
internal fun saveBoardPhotos(context: android.content.Context, files: List<File>): List<String>? = runCatching {
    require(files.size in 1..3)
    val directory = boardDirectory(context).apply { mkdirs() }
    files.map { file ->
        val image = requireNotNull(BitmapFactory.decodeFile(file.path))
        val key = java.util.UUID.randomUUID().toString().replace("-", "")
        try {
            File(directory, key).outputStream().use {
                check(image.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it))
            }
        } finally { image.recycle() }
        key
    }
}.getOrNull()

@Composable internal fun LocalBoardPhotos(keys: List<String>) {
    val context = LocalContext.current
    BoardPhotoPreview(keys.take(3).filter { it.matches(Regex("[a-f0-9]{32}")) }
        .map { File(boardDirectory(context), it) })
}

@Composable internal fun BoardPhotoPreview(files: List<File>) {
    if (files.isEmpty()) return
    Row(Modifier.fillMaxWidth().testTag("boardPhotos"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        files.forEach { file ->
            val photo by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, file) {
                value = withContext(Dispatchers.IO) {
                    BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap()
                }
            }
            photo?.let {
                androidx.compose.foundation.Image(it, "拍照打卡".tr, Modifier.weight(1f).height(130.dp))
            }
        }
    }
}
