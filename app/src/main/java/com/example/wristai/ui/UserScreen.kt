package com.example.wristai.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.StickerPackRules
import com.example.wristai.StickerDrafts
import com.example.wristai.ui.theme.Brand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun UserScreen(activation: (@Composable (String)->Unit)? = null, onBack: () -> Unit) {
    var stickers by rememberSaveable { mutableStateOf(false) }
    BackHandler { if (stickers) stickers = false else onBack() }
    if (stickers) { MyStickersScreen(activation) { stickers = false }; return }
    Column(Modifier.fillMaxSize()) {
        TopBar("使用者".tr, onBack)
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("我的帳號與裝置".tr, style = MaterialTheme.typography.titleLarge, color = Brand.Text)
            Text("帳號、登入與裝置在「設定 → 帳號與裝置」。".tr, color = Brand.TextMuted)
            GhostButton("我的貼圖".tr, { stickers = true }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun MyStickersScreen(activation: (@Composable (String)->Unit)? = null, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var packs by remember { mutableStateOf(StickerDrafts.list(context)) }
    var title by rememberSaveable { mutableStateOf("我的貼圖".tr) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<StickerDrafts.Draft?>(null) }
    var editing by remember { mutableStateOf<StickerDrafts.Draft?>(null) }
    fun import(work: () -> StickerDrafts.Draft) {
        busy = true; error = null
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { work() } }
                .onSuccess { packs = StickerDrafts.list(context) }
                .onFailure { error = "匯入失敗，請檢查圖片格式、大小或貼圖包內容。".tr }
            busy = false
        }
    }
    fun exportDraft(pack: StickerDrafts.Draft) {
        busy = true; error = null
        scope.launch {
            runCatching {
                val file = withContext(Dispatchers.IO) { StickerDrafts.export(context, pack.id) }
                val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
                context.startActivity(android.content.Intent.createChooser(
                    android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/zip")
                        .putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION), "匯出草稿".tr))
            }.onFailure { error = "無法匯出草稿，請稍後重試。".tr }
            busy = false
        }
    }
    deleting?.let { pack -> AlertDialog(onDismissRequest = { deleting = null },
        title = { Text("刪除此裝置草稿？".tr) }, text = { Text(pack.title) },
        confirmButton = { TextButton({
            deleting = null
            import { StickerDrafts.remove(context, pack.id); pack }
        }) { Text("刪除".tr) } }, dismissButton = { TextButton({ deleting = null }) { Text("取消".tr) } }) }
    editing?.let { pack -> StickerDraftEditor(pack, { editing = null }) { name, rows ->
        editing = null; import { StickerDrafts.edit(context, pack.id, name, rows) }
    } }
    val images = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) import { StickerDrafts.importImages(context, uris, title) }
    }
    val zip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) import { StickerDrafts.importZip(context, uri) }
    }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize()) {
        TopBar("我的貼圖".tr, onBack)
        LazyColumn(Modifier.weight(1f).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
            item {
                Text(if(activation!=null) "僅供本機模擬群組使用，未上傳".tr else "草稿僅存此裝置，尚未上傳或啟用，聊天室不能傳送。".tr, color = Brand.TextMuted)
                Text("PNG／JPEG，每包 8／16／24／32 張（8 的倍數，一排 4 個）；JPEG 不會自動去背。".tr, color = Brand.TextMuted)
                OutlinedTextField(title, { title = it.take(40) }, label = { Text("貼圖包名稱".tr) }, modifier = Modifier.fillMaxWidth(), enabled = !busy)
                TextButton({ images.launch("image/*") }, enabled = !busy && title.isNotBlank()) { Text("選取貼圖圖片".tr) }
                TextButton({ zip.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = !busy) { Text("匯入貼圖包 ZIP".tr) }
                TextButton({
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("AI", StickerPackRules.aiPrompt(com.example.voiceai.shared.I18n.lang)))
                }) { Text("複製給我的 AI 的指令".tr) }
                if (busy) Text("處理中…".tr, color = Brand.TextMuted)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Text("本機貼圖使用 {0} KiB".trf(packs.sumOf { it.bytes } / 1024), color = Brand.TextMuted)
                Text("跨端下載（其他裝置取用貼圖包）要 S1 貼圖包 API，尚未做。".tr, color = Brand.TextMuted)
            }
            items(packs, key = { it.id }) { pack ->
                GlassCard {
                    Text(pack.title, style = MaterialTheme.typography.titleMedium, color = Brand.Text)
                    Text("草稿，僅此裝置・{0} 張".trf(pack.images.size), color = Brand.TextMuted)
                    androidx.compose.foundation.lazy.LazyRow {
                        items(pack.images, key = { it.name }) { file ->
                            val bitmap = remember(file.path) { android.graphics.BitmapFactory.decodeFile(java.io.File(file.parentFile, file.nameWithoutExtension + "-thumb.png").path) }
                            DisposableEffect(bitmap) { onDispose { bitmap?.recycle() } }
                            val image = bitmap?.asImageBitmap()
                            if (image != null)
                            Column {
                                Image(image, pack.title, Modifier.size(64.dp).background(Color.White))
                                Image(image, pack.title, Modifier.size(64.dp).background(Color(0xff202020)))
                            }
                        }
                    }
                    Text("淺色／深色預覽".tr, color = Brand.TextMuted)
                    TextButton({ editing = pack }, enabled = !busy) { Text("編輯草稿".tr) }
                    activation?.invoke(pack.id)
                    val livePrefs = context.getSharedPreferences("sticker_live", 0)
                    var shared by remember(pack.id) {
                        mutableStateOf(pack.id in (livePrefs.getStringSet("enabled", emptySet()) ?: emptySet()))
                    }
                    TextButton({
                        val cur = (livePrefs.getStringSet("enabled", emptySet()) ?: emptySet()).toMutableSet()
                        if (shared) cur.remove(pack.id) else cur.add(pack.id)
                        livePrefs.edit().putStringSet("enabled", cur).apply()
                        shared = !shared
                    }, enabled = !busy) { Text((if (shared) "收回（停用於聊天）" else "發布：可用於聊天").tr) }
                    if (shared) Text("已授權在聊天使用這個貼圖包（本機）。".tr, color = Brand.TextMuted)
                    TextButton({ exportDraft(pack) }, enabled = !busy) { Text("匯出草稿".tr) }
                    TextButton({ deleting = pack }, enabled = !busy) { Text("刪除草稿".tr) }
                }
            }
        }
    }
}

@Composable
private fun StickerDraftEditor(pack: StickerDrafts.Draft, onDismiss: () -> Unit, onSave: (String, List<Pair<String, String>>) -> Unit) {
    var name by remember(pack.id) { mutableStateOf(pack.title) }
    var rows by remember(pack.id) { mutableStateOf(pack.images.mapIndexed { i, file -> file.name to pack.labels[i] }) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("編輯草稿".tr) },
        text = { Column {
            OutlinedTextField(name, { name = it.take(40) }, label = { Text("貼圖包名稱".tr) }, singleLine = true)
            Text("第一張為封面，可調整順序與每張說明。".tr)
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                items(rows, key = { it.first }) { row ->
                    val index = rows.indexOf(row)
                    Column {
                        Text("${index+1}")
                        OutlinedTextField(row.second, { value -> rows = rows.toMutableList().apply { this[index] = row.first to value.take(40) } }, singleLine = true)
                        TextButton({
                            rows = rows.toMutableList().apply { val moved = removeAt(index); add(index-1, moved) }
                        }, enabled = index > 0) { Text("上移".tr) }
                    }
                }
            }
        } }, confirmButton = { TextButton({ onSave(name, rows) }, enabled = name.isNotBlank() && rows.all { it.second.isNotBlank() }) { Text("儲存".tr) } },
        dismissButton = { TextButton(onDismiss) { Text("取消".tr) } })
}
