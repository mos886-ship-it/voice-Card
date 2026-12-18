package com.example.wristai.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.CourseRow
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import java.io.File

private suspend fun readLabels(files: List<File>): String = withContext(Dispatchers.IO) {
    val engine = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    try {
        files.map { file ->
            val picture = requireNotNull(android.graphics.BitmapFactory.decodeFile(file.path))
            try { engine.process(InputImage.fromBitmap(picture, 0)).await().text }
            finally { picture.recycle() }
        }.joinToString("\n")
    } finally { engine.close() }
}

@Composable internal fun PhotoExtras(files: List<File>, targets: List<Pair<Int, String>>,
    post: suspend (Int, String, List<String>) -> Boolean) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("v2-daily", 0) }
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var kind by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf("") }
    val remote = LocalV2Live.current
    var target by remember { mutableStateOf<Int?>(null) }
    var publishing by remember { mutableStateOf(false) }
    LaunchedEffect(files) {
        val text = try { readLabels(files) } catch (e: CancellationException) { throw e }
            catch (_: Exception) { "" }
        result = text
        kind = when {
            CourseRow.parse(text).isNotEmpty() -> "記分卡"
            Regex("藥袋|用藥|藥局|服用|處方|藥品").containsMatchIn(text) -> "藥袋"
            else -> ""
        }
    }
    if (result == null) { DP("辨識中…".tr); return }
    val raw = result.orEmpty()
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("藥袋", "記分卡", "活動照片").forEach { label ->
            DPill(label.tr, kind == label, "ph:kind:$label") {
                if (!publishing) { kind = label; draft = ""; status = null; target = null }
            }
        }
    }
    when (kind) {
        "藥袋" -> {
            DP("請核對藥袋原文，手動填入提醒內容。".tr)
            if (raw.isNotBlank()) DP(raw)
            DSearch(draft, "用藥提醒".tr, "ph:medicine") { draft = it }
            if (draft.isNotBlank()) DPill("確認儲存".tr, tag = "ph:saveMedicine") {
                val saved = prefs.getStringSet("medicine", emptySet()).orEmpty()
                prefs.edit().putStringSet("medicine", saved + draft.trim()).apply()
                status = "已加入建議欄".tr
                draft = ""
                kind = ""
            }
        }
        "記分卡" -> {
            val rows = CourseRow.parse(raw)
            val edited = remember(rows) { mutableStateListOf<String>().also {
                it.addAll(rows.map(CourseRow::toString).ifEmpty { listOf("") })
            } }
            DP("請核對洞號、Par、碼數".tr)
            edited.forEachIndexed { i, line ->
                DSearch(line, "8 4 385", "ph:hole:$i") { edited[i] = it }
            }
            val parsed = CourseRow.parse(edited.joinToString("\n"))
            if (parsed.size == edited.size) DPill("確認儲存".tr, tag = "ph:saveCourse") {
                val existing = CourseRow.parse(prefs.getString("course", "").orEmpty())
                val merged = (existing + parsed).associateBy { it.hole }.values
                prefs.edit().putString("course", merged.joinToString("\n")).apply()
                status = "已儲存".tr
                kind = ""
            }
        }
        "活動照片" -> {
            if (targets.isEmpty()) DP("目前沒有可分享的群組。".tr)
            targets.forEach { (id, name) ->
                DPill(name, target == id, "ph:event:$id") { if (!publishing) target = id }
            }
            targets.firstOrNull { it.first == target }?.let { selected ->
                val text = "活動照片".tr
                DP(selected.second + " · " + text)
                BoardPhotoPreview(files)
                DPill("確認分享".tr, tag = "ph:shareEvent") {
                    if (!publishing) {
                        publishing = true
                        scope.launch {
                            val refs = withContext(Dispatchers.IO) { saveBoardPhotos(context, files) }
                            val published = refs != null && post(selected.first, text, refs)
                            publishing = false
                            if (published) {
                                status = "已貼到佈告欄".tr
                                kind = ""
                                target = null
                            } else status = if (remote) "照片未發布，請確認連線和群組成員的裝置金鑰後再試。".tr else "未儲存".tr
                        }
                    }
                }
            }
        }
    }
    if (kind.isNotBlank() && !publishing) DPill("取消".tr, tag = "ph:cancelExtra") {
        kind = ""; draft = ""; target = null
    }
    DStatus(status, "ph:extraStatus")
}
