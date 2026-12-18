package com.example.wristai.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.StickerGenRules
import com.example.voiceai.talkcore.StickerPackRules
import com.example.wristai.CharacterStickers
import com.example.wristai.PlaceholderStickerEngine
import com.example.wristai.StickerDrafts
import com.example.wristai.StickerGenQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 我的 → 我的貼圖（2026-12-19 Dylan 貼圖整合）。
 * 含：用一句話做貼圖（四步：說一句話 → AI 畫一組 → 挑選、加字 → 匯入我的貼圖／生成路線未定案先用測試引擎）、
 * 匯入圖片／ZIP、我的貼圖包（發布給聊天用／收回、匯出、刪除要確認）。
 * 注意：我的頁外層已是可捲動 Column，這裡不可再 verticalScroll／LazyColumn。
 */
@Composable
internal fun V2StickerStudio(back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var packs by remember { mutableStateOf(StickerDrafts.list(context)) }
    var title by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<StickerDrafts.Draft?>(null) }
    var liveVersion by remember { mutableIntStateOf(0) }
    fun refreshPacks() { packs = StickerDrafts.list(context) }
    fun runImport(work: () -> StickerDrafts.Draft) {
        busy = true; error = null
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { work() } }
                .onSuccess { refreshPacks() }
                .onFailure { error = "匯入失敗，請檢查圖片格式、大小或貼圖包內容。".tr }
            busy = false
        }
    }
    val images = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            if (!StickerPackRules.validCount(uris.size)) {
                error = "貼圖數量要 8 的倍數（8／16／24／32），一排 4 個".tr
            } else {
                val t = title.trim().ifBlank { "我的貼圖".tr }
                runImport { StickerDrafts.importImages(context, uris, t) }
            }
        }
    }
    val zip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runImport { StickerDrafts.importZip(context, uri) }
    }
    deleting?.let { pack ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("刪除此裝置草稿？".tr) }, text = { Text(pack.title) },
            confirmButton = { TextButton({ deleting = null; runImport { StickerDrafts.remove(context, pack.id); pack } }) { Text("刪除".tr) } },
            dismissButton = { TextButton({ deleting = null }) { Text("取消".tr) } })
    }

    Head("我的貼圖".tr)
    Panel {
        Note("貼圖不翻譯、不辨識（Dylan 2026-12-16 定案）；聊天室裡不加泡泡底。".tr)
        Note("PNG／JPEG，每包 8／16／24／32 張（8 的倍數，一排 4 個）、單張 512×512、≤2MB；JPEG 不會自動去背。".tr)
        Input("貼圖包名稱".tr, title) { title = it.take(40) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PaperPill("選取貼圖圖片".tr, small = true) { images.launch("image/*") }
            PaperPill("匯入貼圖包 ZIP".tr, small = true) { zip.launch(arrayOf("application/zip", "application/octet-stream")) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PaperPill("複製給我的 AI 的指令".tr, small = true) {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(
                    ClipData.newPlainText("AI", StickerPackRules.aiPrompt(com.example.voiceai.shared.I18n.lang)))
            }
        }
        if (busy) Note("處理中…".tr)
        error?.let { Note(it) }
        Note("本機貼圖使用 {0} KiB".trf(packs.sumOf { it.bytes } / 1024))
        Note("跨端下載（別支手機取用貼圖包）要 S1 貼圖服務（A12 已提出）。".tr)
    }

    // ---------- 用一句話做貼圖（四步）----------
    // Dylan 2026-12-19：「大D生圖 先不提供」「沒有模型」→ 還沒有任何可用的生成路線，這段先不顯示（程式保留，之後接上路線再開）。
    val generationOffered = false
    if (generationOffered) run {
    var jobs by remember { mutableStateOf(StickerGenQueue.list(context)) }
    var prompt by remember { mutableStateOf("") }
    var countText by remember { mutableStateOf("4") }
    var genBusy by remember { mutableStateOf(false) }
    var genError by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(mapOf<String, Set<String>>()) }
    var labels by remember { mutableStateOf(mapOf<String, String>()) }
    fun refreshJobs() { jobs = StickerGenQueue.list(context) }
    fun runJob(job: com.example.voiceai.talkcore.StickerGenJob, test: Boolean) {
        genBusy = true
        scope.launch {
            withContext(Dispatchers.IO) {
                StickerGenQueue.clearImages(context, job.id)
                if (test) StickerGenQueue.run(context, job, PlaceholderStickerEngine)
                else StickerGenQueue.runAuto(context, job)
            }
            refreshJobs(); genBusy = false
        }
    }
    Panel {
        Head("用一句話做貼圖".tr)
        Note("四步：說一句話 → AI 畫一組 → 挑選、加字 → 匯入我的貼圖".tr)
        Note("生成路線：大D 伺服器生圖先不提供，目前用自備金鑰（到我的 → 模型選擇設定）。".tr)
        Note("每筆生成記錄都寫引擎與模型；測試引擎（佔位）只給開發驗介面用。".tr)
        Input("說一句話（例：生日快樂）".tr, prompt) { prompt = it.take(StickerGenRules.MAX_PROMPT) }
        Input("張數".tr, countText) { countText = it.filter(Char::isDigit).take(2) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PaperPill(if (genBusy) "生成中…".tr else "生成一組".tr, small = true) {
                val n = countText.toIntOrNull() ?: 0
                if (genBusy) return@PaperPill
                if (!StickerGenRules.validPrompt(prompt)) { genError = "請先說一句話".tr; return@PaperPill }
                if (!StickerGenRules.validCount(n)) { genError = "張數要 8 的倍數（8～{0}）".trf(StickerGenRules.MAX_COUNT); return@PaperPill }
                genError = null
                genBusy = true
                scope.launch {
                    val job = withContext(Dispatchers.IO) { StickerGenQueue.add(context, prompt, n) }
                    withContext(Dispatchers.IO) { StickerGenQueue.runAuto(context, job) }
                    refreshJobs(); genBusy = false
                }
            }
        }
        genError?.let { Note(it) }
        jobs.sortedByDescending { it.createdAt }.forEach { job ->
            val files = remember(job.id, job.status) { StickerGenQueue.images(context, job.id) }
            val picked = selected[job.id].orEmpty()
            Spacer(Modifier.height(6.dp))
            Note("「{0}」・{1} 張・{2}".trf(job.prompt, job.count,
                when (job.status) { "queued" -> "排隊中".tr; "running" -> "生成中…".tr; "done" -> "完成".tr; else -> "失敗".tr }))
            Note("引擎：{0}・模型：{1}".trf(job.engine.ifBlank { "—" }, job.model.ifBlank { "—" }))
            if (job.error.isNotBlank()) Note(job.error)
            if (job.status == "done" && files.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    files.forEach { f ->
                        val on = f.name in picked
                        val img = remember(f.path) { BitmapFactory.decodeFile(f.path)?.asImageBitmap() }
                        Column(horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable {
                                val cur = selected[job.id].orEmpty()
                                selected = selected + (job.id to if (on) cur - f.name else cur + f.name)
                            }) {
                            if (img != null) Image(img, job.prompt, Modifier.size(72.dp).background(Color(0xFF202020))
                                .border(if (on) 3.dp else 1.dp, if (on) Paper.gold else Paper.line, RoundedCornerShape(12.dp)))
                            Label(if (on) "已選".tr else "選這張".tr, 11f, Paper.muted, 500, 15f)
                        }
                    }
                }
                files.filter { it.name in picked }.forEach { f ->
                    val key = job.id + "/" + f.name
                    Input(f.nameWithoutExtension + " " + "加字（可略）".tr, labels[key].orEmpty()) { labels = labels + (key to it.take(40)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PaperPill("匯入我的貼圖（{0} 張）".trf(picked.size), small = true) {
                        if (busy) return@PaperPill
                        if (!StickerPackRules.validCount(picked.size)) { error = "貼圖數量要 8 的倍數（8／16／24／32），一排 4 個".tr; return@PaperPill }
                        busy = true; error = null
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    val uris = files.filter { it.name in picked }.map { Uri.fromFile(it) }
                                    val t = job.prompt.take(40).ifBlank { "我的貼圖".tr }
                                    val draft = StickerDrafts.importImages(context, uris, t)
                                    val ordered = draft.images.map { f ->
                                        val lab = labels[job.id + "/" + f.name]?.trim().orEmpty()
                                        f.name to lab.ifEmpty { f.nameWithoutExtension }
                                    }
                                    StickerDrafts.edit(context, draft.id, draft.title, ordered)
                                }
                                refreshPacks(); selected = selected - job.id
                            }.onFailure { error = "匯入失敗，請檢查圖片格式、大小或貼圖包內容。".tr }
                            busy = false
                        }
                    }
                    PaperPill("刪除這筆".tr, small = true) { StickerGenQueue.remove(context, job.id); refreshJobs() }
                }
            } else if (job.status == "failed" || job.status == "queued") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PaperPill("重跑（正式路線）".tr, small = true) { if (!genBusy) runJob(job, test = false) }
                    PaperPill("測試引擎（佔位）".tr, small = true) { if (!genBusy) runJob(job, test = true) }
                    PaperPill("刪除這筆".tr, small = true) { StickerGenQueue.remove(context, job.id); refreshJobs() }
                }
            }
        }
    }

    }

    // ---------- 大D 角色貼圖（內建；Dylan 2026-12-19 範例圖拆圖，tools/build_character_stickers.py）----------
    val charPacks = remember { CharacterStickers.packs(context) }
    fun importPack(pack: CharacterStickers.Pack) {
        if (pack.stickers.isEmpty() || busy) return
        if (!StickerPackRules.validCount(pack.stickers.size)) { error = "貼圖數量要 8 的倍數（8／16／24／32），一排 4 個".tr; return }
        busy = true; error = null
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val dir = java.io.File(context.cacheDir, "char-stickers/" + pack.pack).apply { mkdirs() }
                    val uris = pack.stickers.map { item ->
                        val f = java.io.File(dir, item.id + ".png")
                        context.assets.open(item.file).use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                        Uri.fromFile(f)
                    }
                    val draft = StickerDrafts.importImages(context, uris, pack.title.ifBlank { "大D 角色貼圖".tr })
                    val ordered: List<Pair<String, String>> = draft.images.mapIndexed { i, f ->
                        val lab = pack.stickers.getOrNull(i)?.label?.takeIf { it.isNotBlank() } ?: f.nameWithoutExtension
                        f.name to lab
                    }
                    StickerDrafts.edit(context, draft.id, draft.title, ordered)
                }
                refreshPacks()
            }.onFailure { error = "匯入失敗，請檢查圖片格式、大小或貼圖包內容。".tr }
            busy = false
        }
    }
    Panel {
        Head("大D 角色貼圖".tr)
        Note("C1 資產不重畫：黑頭黑胸、金眼、紅嘴紅腳、藍灰腹、黑白相長尾。內建 {0} 包・{1} 張。".trf(charPacks.size, charPacks.sumOf { it.stickers.size }))
        charPacks.forEach { pack ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Label("{0}（{1}）".trf(pack.title, pack.stickers.size), 13.5f, Paper.navy, 900, 20f)
                PaperPill("匯入我的貼圖".tr, small = true) { importPack(pack) }
            }
            // 一排 4 個、四欄等寬（Dylan 2026-12-19：貼圖 8 的倍數、一排 4 個；大小跟 LINE：貼圖格約 1/4 寬）
            pack.stickers.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { item ->
                        val img = remember(item.file) { CharacterStickers.bitmap(context, item.file)?.asImageBitmap() }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                                if (img != null) Image(img, item.label, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                            }
                            Label(item.label, 11f, Paper.muted, 500, 15f, maxLines = 1, align = TextAlign.Center)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }

    // ---------- 我的貼圖包（本機草稿；發布＝授權在聊天使用）----------
    val livePrefs = context.getSharedPreferences("sticker_live", 0)
    val lv = liveVersion
    packs.forEach { pack ->
        Panel {
            Head(pack.title)
            Note("草稿，僅此裝置・{0} 張".trf(pack.images.size))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pack.images.forEach { file ->
                    val img = remember(file.path) {
                        BitmapFactory.decodeFile(java.io.File(file.parentFile, file.nameWithoutExtension + "-thumb.png").path)?.asImageBitmap()
                            ?: BitmapFactory.decodeFile(file.path)?.asImageBitmap()
                    }
                    Column {
                        if (img != null) Image(img, pack.title, Modifier.size(64.dp).background(Color.White))
                        if (img != null) Image(img, pack.title, Modifier.size(64.dp).background(Color(0xFF202020)))
                    }
                }
            }
            Note("淺色／深色預覽".tr)
            val enabled = pack.id in (livePrefs.getStringSet("enabled", emptySet()) ?: emptySet())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PaperPill((if (enabled) "收回（停用於聊天）".tr else "發布：可用於聊天".tr), small = true) {
                    val cur = (livePrefs.getStringSet("enabled", emptySet()) ?: emptySet()).toMutableSet()
                    if (enabled) cur.remove(pack.id) else cur.add(pack.id)
                    livePrefs.edit().putStringSet("enabled", cur).apply(); liveVersion++
                }
                PaperPill("匯出草稿".tr, small = true) {
                    busy = true
                    scope.launch {
                        runCatching {
                            val file = withContext(Dispatchers.IO) { StickerDrafts.export(context, pack.id) }
                            val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/zip")
                                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "匯出草稿".tr))
                        }.onFailure { error = "無法匯出草稿，請稍後重試。".tr }
                        busy = false
                    }
                }
                PaperPill("刪除草稿".tr, small = true) { deleting = pack }
            }
            if (lv >= 0 && enabled) Note("已授權在聊天使用這個貼圖包（本機）。".tr)
        }
    }
}
