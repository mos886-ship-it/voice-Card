package com.example.wristai.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import com.example.wristai.Sounds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 35「鈴聲與提醒音」（2026-12-19 delta）：照 `blue-magpie-preview.html` ringtone 畫面。
 * 入口：我的 › 一般設定 › 鈴聲與提醒音。點一列就試聽並選定（立刻生效、存本機；同步等 S1 A27）。
 */
@Composable internal fun LiveSoundSettings(onBack: () -> Unit) {
    val context = LocalContext.current
    val st by Sounds.state.collectAsState()
    LaunchedEffect(Unit) { Sounds.init(context) }
    DisposableEffect(Unit) { onDispose { Sounds.stop() } }
    var remindOpen by remember { mutableStateOf<String?>(null) }
    var targetOpen by remember { mutableStateOf<String?>(null) }
    var remindStatus by remember { mutableStateOf("平安異常不能設靜音——那是家人出事時唯一會吵醒你的聲音。") }
    var ownStatus by remember { mutableStateOf<String?>(null) }
    var recStatus by remember { mutableStateOf<String?>(null) }
    var recording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recFile by remember { mutableStateOf<File?>(null) }
    fun stopRec() {
        val r = recorder ?: return
        recorder = null; recording = false
        runCatching { r.stop() }; runCatching { r.release() }
        val f = recFile
        if (f != null && f.exists() && f.length() > 0) {
            Sounds.addRecorded(context, f)
            ownStatus = "✓ 已加入來電鈴聲並設為預設：「我錄的聲音」。也可以在上面「專屬鈴聲」指給某個人。"
            recStatus = null
        } else { recStatus = "沒有錄到聲音，再試一次。"; runCatching { f?.delete() } }
    }
    fun startRec() {
        val f = File(context.filesDir, "own_rec_${System.currentTimeMillis()}.m4a")
        recFile = f
        runCatching {
            @Suppress("DEPRECATION")
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setOutputFile(f.absolutePath)
            r.prepare(); r.start()
            recorder = r; recording = true
            recStatus = "正在錄——說句話、哼一段，或讓家人講一句「接電話啦」。"
        }.onFailure { recording = false; recStatus = "麥克風沒有授權，錄不了；拒絕也不影響其他功能。" }
    }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startRec() else { recording = false; recStatus = "麥克風沒有授權，錄不了；拒絕也不影響其他功能。" }
    }
    LaunchedEffect(recording) { if (recording) { delay(30_000); stopRec() } }
    val upload = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: "鈴聲"
            val err = Sounds.importOwn(context, uri, name)
            ownStatus = if (err == null) "✓ 已加入來電鈴聲並設為預設：「${name.substringBeforeLast('.')}」。也可以在上面「專屬鈴聲」指給某個人。" else err
        }
    }
    AccountStore.contact(context)
    var friends by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var groups by remember { mutableStateOf<List<Triple<String, String, String>>>(emptyList()) }
    LaunchedEffect(Unit) {
        val acc = AccountStore.contact(context) ?: return@LaunchedEffect
        runCatching {
            val sec = AccountStore.deviceSecret(context) ?: error("no secret")
            val fr = withContext(Dispatchers.IO) { AccountClient.friends(sec) }
            friends = fr.friends.map { id -> id to (fr.profiles[id]?.name?.takeIf { it.isNotBlank() } ?: id.take(6)) }
        }
        runCatching {
            val gs = withContext(Dispatchers.IO) { AccountGroupsStore.refresh(context) }
            groups = gs.filter { !it.dm && it.invited.none { i -> i.id == acc } && !it.archived }
                .map { Triple(it.id, it.name.ifBlank { "群組" }, it.kind) }
        }
    }

    Column(Modifier.fillMaxSize().testTag("soundSettings").verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clip(Paper.round(10.dp)).clickable { Sounds.stop(); onBack() }.padding(horizontal = 6.dp, vertical = 4.dp)) {
                Label("‹ 我的".tr, 15f, Paper.navy, 800)
            }
            Spacer(Modifier.width(6.dp))
            Head("鈴聲與提醒音".tr)
            Spacer(Modifier.weight(1f))
            Box(Modifier.clip(Paper.pill).background(Paper.gold.copy(alpha = .18f)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Label("聽聲辨人".tr, 12.5f, Paper.gold, 800, 18f)
            }
        }
        Label("不用看螢幕，聽聲音就知道是誰找你、什麼事。點任一列就試聽並選定，選好立刻生效，不用按儲存。".tr, 13.5f, Paper.muted, 400, 21f)

        // 📞 來電鈴聲
        Panel {
            Label("📞 來電鈴聲".tr, 16f, Paper.navy, 900, 23f)
            Note("所有大D 通話的預設鈴聲；下面「專屬鈴聲」可以再幫家人和群組換各自的。".tr)
            Sounds.callTones(st).forEach { tone ->
                SoundRow(name = tone.name, sub = tone.sub, selected = st.call == tone.id, playing = false,
                    tag = "rtCall:" + tone.id,
                    onClick = {
                        Sounds.update { it.copy(call = tone.id) }
                        Sounds.preview(context, "call", tone.id)
                    }, onDelete = if (tone.wave == "file") ({ Sounds.deleteOwn(context, tone.id) }) else null)
            }
        }

        // 💬 訊息提示音
        Panel {
            Label("💬 訊息提示音".tr, 16f, Paper.navy, 900, 23f)
            Note("聊天訊息進來時的一聲；短、輕，不跟來電鈴聲搞混。".tr)
            Sounds.MSG.forEach { tone ->
                SoundRow(tone.name, tone.sub, st.msg == tone.id, false, "rtMsg:" + tone.id, {
                    Sounds.update { it.copy(msg = tone.id) }
                    Sounds.preview(context, "msg", tone.id)
                })
            }
        }

        // ⏰ 提醒音
        Panel {
            Label("⏰ 提醒音".tr, 16f, Paper.navy, 900, 23f)
            Note("大D 提醒你事情時的聲音，依事情輕重分開：平安異常最響、最急，一般建議最輕。點一列展開換聲音。".tr)
            Sounds.REMINDS.forEach { r ->
                val cur = st.remind[r.id] ?: r.def
                val tone = Sounds.toneOf("remind", if (r.noSilent && cur == "silent") "alarm" else cur, st)
                TargetRow(av = r.av, color = r.color, name = r.name, sub = r.sub, now = tone.name, tag = "rtRemind:" + r.id,
                    expanded = remindOpen == r.id, hasPicker = true,
                    onRow = {
                        if (remindOpen == r.id) { remindOpen = null; Sounds.stop() }
                        else { remindOpen = r.id; Sounds.preview(context, "remind", if (r.noSilent && cur == "silent") "alarm" else cur) }
                    })
                if (remindOpen == r.id) {
                    Picker {
                        Sounds.REMIND.filter { !(r.noSilent && it.id == "silent") }.forEach { t ->
                            PickerBtn((if (t.id == "silent") "🔇 " else "♪ ") + t.name, cur == t.id, "rtRemindPick:${r.id}:${t.id}") {
                                Sounds.update { s -> s.copy(remind = s.remind + (r.id to t.id)) }
                                Sounds.preview(context, "remind", t.id)
                                remindStatus = "✓「${r.name}」提醒音已設為「${t.name}」" +
                                    if (r.noSilent) "；平安異常不能設靜音，那是家人出事時唯一會吵醒你的聲音。" else "。"
                            }
                        }
                    }
                }
            }
            Label(remindStatus, 13f, Paper.muted, 600, 20f)
        }

        // 👨‍👩‍👧 專屬鈴聲
        Panel {
            Label("👨‍👩‍👧 專屬鈴聲".tr, 16f, Paper.navy, 900, 23f)
            Note("幫重要的人和群組各設一首：媽媽打來、家庭群來訊、登山團集合，聲音都不一樣。點一列展開換聲音。".tr)
            if (friends.isEmpty() && groups.isEmpty()) {
                Label("登入帳號並加好友、建群組後，這裡可以幫他們各設一首。".tr, 13.5f, Paper.muted, 400, 21f)
            }
            val rows = buildList {
                friends.forEach { (id, name) -> add(Triple("c:$id", name, "好友 · 來電")) }
                groups.forEach { (id, name, kind) ->
                    add(Triple("g:$id", name, if (kind == "activity") "活動團 · 集合與來電" else "好友群 · 來電與訊息"))
                }
            }
            rows.forEach { (key, name, sub) ->
                val cur = st.targets[key] ?: "default"
                val nowName = if (cur == "default") "跟隨預設".tr else Sounds.toneName("call", cur)
                TargetRow(av = name.trim().take(1).ifBlank { "?" },
                    color = listOf("#C62F3B", "#17779E", "#2E7D5B", "#B8860B")[kotlin.math.abs(key.hashCode()) % 4],
                    name = name, sub = sub, now = nowName, tag = "rtTarget:$key", expanded = targetOpen == key, hasPicker = true,
                    onRow = {
                        if (targetOpen == key) { targetOpen = null; Sounds.stop() }
                        else { targetOpen = key; Sounds.preview(context, "call", if (cur == "default") st.call else cur) }
                    })
                if (targetOpen == key) {
                    Picker {
                        PickerBtn("♪ " + "跟隨預設".tr, cur == "default", "rtTargetPick:$key:default") {
                            Sounds.update { s -> s.copy(targets = s.targets + (key to "default"), targetLabels = s.targetLabels + (key to name)) }
                            Sounds.preview(context, "call", st.call)
                        }
                        Sounds.callTones(st).forEach { t ->
                            PickerBtn((if (t.id == "silent") "🔇 " else "♪ ") + t.name, cur == t.id, "rtTargetPick:$key:${t.id}") {
                                Sounds.update { s -> s.copy(targets = s.targets + (key to t.id), targetLabels = s.targetLabels + (key to name)) }
                                Sounds.preview(context, "call", t.id)
                            }
                        }
                    }
                }
            }
        }

        // 🎙 用自己的聲音
        Panel {
            Label("🎙 用自己的聲音".tr, 16f, Paper.navy, 900, 23f)
            Note("上傳一段音檔（mp3／m4a／wav，建議 30 秒內），或直接錄一段——阿嬤的笑聲、孫子的聲音都可以當鈴聲。只存在你的手機，不上傳、不分享。".tr)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f).heightIn(min = 50.dp).clip(Paper.round(14.dp)).background(Paper.card, Paper.round(14.dp))
                    .border(1.dp, Paper.line, Paper.round(14.dp)).touch("rtUpload") { upload.launch(arrayOf("audio/*")) }
                    .padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                    Label("📁 上傳音檔".tr, 14.5f, Paper.navy, 800)
                }
                Box(Modifier.weight(1f).heightIn(min = 50.dp).clip(Paper.round(14.dp))
                    .background(if (recording) Paper.red.copy(alpha = .14f) else Paper.card, Paper.round(14.dp))
                    .border(1.dp, Paper.line, Paper.round(14.dp)).touch("rtRecord") {
                        if (recording) stopRec() else {
                            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRec()
                            else micPerm.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                    Label(if (recording) "■ 錄音中…按一下停止".tr else "● 錄一段".tr, 14.5f, if (recording) Paper.red else Paper.navy, 800)
                }
            }
            recStatus?.let { Label(it, 13f, Paper.muted, 600, 20f) }
            ownStatus?.let { Label(it, 13f, Paper.second, 700, 20f) }
        }

        // 📳 震動與夜間
        Panel {
            Label("📳 震動與夜間".tr, 16f, Paper.navy, 900, 23f)
            Note("震動模式（手錶跟著同一個節奏震）：".tr)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Sounds.VIB.forEach { (id, label) ->
                    Box(Modifier.clip(Paper.pill).background(if (st.vib == id) Paper.navy else Paper.card, Paper.pill)
                        .border(1.dp, if (st.vib == id) Paper.navy else Paper.line, Paper.pill)
                        .touch("rtVib:" + id) {
                            Sounds.update { it.copy(vib = id) }
                            Sounds.preview(context, "msg", "chirp")
                        }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Label(label, 13.5f, if (st.vib == id) Paper.card else Paper.navy, 800)
                    }
                }
            }
            SwitchRow("🌙 夜間靜音 22:00–08:00".tr, "非緊急的訊息與提醒延到早上；家人來電與平安異常照響".tr,
                checked = st.night, tag = "rtNight") { Sounds.update { it.copy(night = !it.night) } }
            SwitchRow("🔊 鈴聲由小漸大".tr, "來電先小聲、慢慢變大，長輩不被突然的鈴聲嚇一跳".tr,
                checked = st.fade, tag = "rtFade") { Sounds.update { it.copy(fade = !it.fade) } }
            val vibName = Sounds.VIB_SUB.firstOrNull { it.first == st.vib }?.second ?: ""
            Label(vibName + "；" + (if (st.night) "夜間 22:00 後非緊急靜音，家人來電照響" else "夜間不靜音，所有聲音照響") +
                "；" + (if (st.fade) "來電鈴聲由小漸大。" else "來電鈴聲直接全音量。"), 13f, Paper.muted, 600, 20f)
        }

        // 📱 系統限制
        Panel {
            Label("📱 手機系統的限制，先講清楚".tr, 16f, Paper.navy, 900, 23f)
            Note("大D 自己的通話與提醒，鈴聲完全照這裡的設定。iPhone 的一般電話鈴聲由 iOS 管，App 不能直接換，要換請到 iOS「設定 › 聲音與觸覺回饋」；Android 可以在這裡一併設定。手錶跟著震同一個節奏；車機不放鈴聲，直接唸出是誰打來，開車不用猜。".tr)
        }
    }
}

@Composable private fun SoundRow(name: String, sub: String, selected: Boolean, playing: Boolean, tag: String,
                                onClick: () -> Unit, onDelete: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clip(Paper.round(12.dp)).touch(tag, onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).background(Paper.inset, CircleShape).border(1.dp, Paper.line, CircleShape), contentAlignment = Alignment.Center) {
            Label("▶", 12f, Paper.navy, 700, literal = true)
        }
        Column(Modifier.weight(1f).padding(start = 10.dp, end = 6.dp)) {
            Label(name, 15f, Paper.navy, 800, 21f)
            Label(sub, 12.8f, Paper.muted, 500, 18f)
        }
        if (onDelete != null) {
            Box(Modifier.clip(Paper.pill).clickable(onClick = onDelete).padding(horizontal = 8.dp, vertical = 4.dp)) {
                Label("刪除".tr, 12.5f, Paper.red, 700)
            }
        }
        if (selected) Label("✓ 使用中".tr, 12.8f, Paper.green, 800)
    }
}

@Composable private fun TargetRow(av: String, color: String, name: String, sub: String, now: String, tag: String,
                                 expanded: Boolean, hasPicker: Boolean, onRow: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(Paper.round(12.dp)).touch(tag, onRow).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(parseColor(color)), contentAlignment = Alignment.Center) {
            Label(av, 15f, Paper.card, 900, literal = true)
        }
        Column(Modifier.weight(1f).padding(start = 10.dp, end = 6.dp)) {
            Label(name, 15f, Paper.navy, 800, 21f)
            Label(sub, 12.8f, Paper.muted, 500, 18f)
        }
        if (hasPicker) Label("♪ $now ›", 12.8f, Paper.second, 700, literal = true)
    }
    if (expanded) Spacer(Modifier.height(0.dp))
}

private fun parseColor(hex: String): androidx.compose.ui.graphics.Color =
    runCatching { androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(hex)) }.getOrElse { androidx.compose.ui.graphics.Color.Gray }

@Composable private fun Picker(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 44.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

@Composable private fun PickerBtn(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(Paper.round(10.dp)).background(if (selected) Paper.navy else Paper.inset, Paper.round(10.dp))
        .touch(tag, onClick).padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(label, 14.5f, if (selected) Paper.card else Paper.navy, if (selected) 900 else 700)
        if (selected) { Spacer(Modifier.weight(1f)); Label("✓", 14f, Paper.card, 900) }
    }
}

@Composable private fun SwitchRow(title: String, sub: String, checked: Boolean, tag: String, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().touch(tag, onToggle).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label(title, 15f, Paper.navy, 800, 21f)
            Label(sub, 12.8f, Paper.muted, 500, 18f)
        }
        Box(Modifier.size(width = 46.dp, height = 26.dp).clip(Paper.pill).background(if (checked) Paper.check else Paper.line, Paper.pill)
            .padding(3.dp), contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(Paper.card))
        }
    }
}
