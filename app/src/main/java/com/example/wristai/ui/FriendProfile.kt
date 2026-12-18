package com.example.wristai.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.tr
import com.example.wristai.AccountChats
import com.example.wristai.FriendRemark
import com.example.wristai.TalkGroups
import com.example.wristai.TalkProfile
import com.example.wristai.TalkStore

/**
 * 好友個人檔案（參考 LINE 的好友資料頁做法）：
 * 全寬封面 → 圓形頭像壓在封面下緣置中 → 名字置中 → 狀態消息（自我描述）置中
 * → 三顆圓形動作鈕（聊天／語音通話／視訊通話，圖示下小字）
 * → 一列列「標籤 值 ›」的設定列（顯示名稱可改成本機暱稱；ID、所在地、工作、也會說的語言、共同群組、最近聊天）。
 * 資料來源：主機名片（TalkProfile.fetch，若這台有 talk 主機身分）＋手機上的暱稱／最近訊息／群組。
 */
@Composable
internal fun FriendProfileScreen(peer: String, onChat: () -> Unit, onCall: () -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val chats = chatState()
    var remark by remember(peer) { mutableStateOf(FriendRemark.load(context)) }
    val saved = remember(peer) { AccountChats.load(context).firstOrNull { it.peer == peer } }
    var card by remember(peer) { mutableStateOf<TalkProfile.Card?>(null) }
    LaunchedEffect(peer) {
        card = TalkStore.bases(context).firstNotNullOfOrNull { b ->
            runCatching { TalkProfile.fetch(context, b, peer) }.getOrNull()
        }
    }
    var editing by remember { mutableStateOf(false) }
    var editText by remember { mutableStateOf("") }

    val name = remark[peer]?.takeIf { it.isNotBlank() }
        ?: card?.name?.takeIf { it.isNotBlank() }
        ?: saved?.name?.takeIf { it.isNotBlank() }
        ?: chats.groups.asSequence().flatMap { it.members.asSequence() }.firstOrNull { it.id == peer }?.name?.takeIf { it.isNotBlank() }
        ?: peer
    val prof = card?.profile ?: TalkProfile.Profile()
    val status = prof.bio.ifBlank { "還沒有狀態消息".tr }
    val groups = chats.groups.filter { g -> !g.dm && g.members.any { m -> m.id == peer } }
    val tint = listOf(Paper.blue, Paper.green, Paper.gold)[kotlin.math.abs(peer.hashCode()) % 3]

    Column(Modifier.fillMaxSize().background(Paper.ground).themeArt().verticalScroll(rememberScrollState())) {
        // 封面（全寬、山景紙本；沒照片時用紙本遠山）＋返回
        Box(Modifier.fillMaxWidth().height(150.dp).chatBackdrop()) {
            Box(Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 6.dp).size(44.dp).touch("profileBack", onBack),
                contentAlignment = Alignment.Center) { Label("‹", 24f, Paper.navy, 400, literal = true) }
            // 頭像 92dp 圓形、白/紙色邊 3dp、壓在封面下緣置中
            Box(Modifier.align(Alignment.BottomCenter).offset(y = 46.dp).size(92.dp).clip(CircleShape)
                .background(tint.copy(alpha = .55f), CircleShape).border(3.dp, Paper.card, CircleShape),
                contentAlignment = Alignment.Center) {
                Label(name.trim().take(1).ifBlank { "?" }, 36f, Paper.card, 900, literal = true)
            }
        }
        Spacer(Modifier.height(52.dp))
        // 名字（置中）＋狀態消息（置中）
        Label(name, 20f, Paper.navy, 900, 28f, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            align = TextAlign.Center, literal = true, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Label(status, 13.5f, if (prof.bio.isBlank()) Paper.muted else Paper.second, 500, 21f,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp), align = TextAlign.Center, maxLines = 2)
        Spacer(Modifier.height(14.dp))
        // 三顆動作鈕：聊天／語音通話／視訊通話（圖示在上、小字在下，均分）
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            LineAction("💬", "聊天".tr, "profileChat", onChat)
            LineAction("📞", "語音通話".tr, "profileCall", onCall)
            LineAction("🎥", "視訊通話".tr, "profileVideo", onCall)
        }
        Spacer(Modifier.height(16.dp))
        // 設定列（LINE 式：左標籤、右值、可點的 › ）
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            LineCard {
                LineRow("顯示名稱".tr, name, arrow = true, tag = "profileRename") { editText = remark[peer].orEmpty(); editing = true }
                Hairline()
                LineRow("狀態消息".tr, status, literalValue = prof.bio.isBlank())
                if (prof.place.isNotBlank()) { Hairline(); LineRow("所在地".tr, prof.place) }
                if (prof.work.isNotBlank()) { Hairline(); LineRow("工作".tr, prof.work) }
                if (prof.langs.isNotEmpty()) { Hairline(); LineRow("也會說的語言".tr, prof.langs.joinToString("・")) }
                Hairline()
                LineRow("ID", peer, literalValue = true)
            }
            Spacer(Modifier.height(14.dp))
            Label("個人資料".tr, 12.5f, Paper.muted, 700, 18f, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
            LineCard {
                LineRow("共同群組".tr, if (groups.isEmpty()) "—" else groups.joinToString("・") { chatFormat.title(it, TalkGroups.myId(context, it.base)) })
                Hairline()
                LineRow("最近聊天".tr, saved?.let { (if (it.mine) "我：" else "") + it.text } ?: "—", literalValue = saved != null)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    if (editing) {
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("顯示名稱".tr) },
            text = {
                BasicTextField(editText, { editText = it.take(24) }, Modifier.fillMaxWidth().testTag("profileRemark"),
                    singleLine = true,
                    textStyle = TextStyle(color = Paper.navy, fontSize = 16.sp, lineHeight = 23.sp),
                    cursorBrush = SolidColor(Paper.navy),
                    decorationBox = { f ->
                        if (editText.isEmpty()) Label("這台手機顯示的名字".tr, 16f, Paper.muted, 400, 23f)
                        f()
                    })
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("取消".tr) } },
            confirmButton = {
                TextButton(onClick = {
                    FriendRemark.set(context, peer, editText)
                    remark = FriendRemark.load(context)
                    editing = false
                }) { Text("儲存".tr) }
            },
        )
    }
}

/** LINE 式圓形動作鈕：白底圓、灰邊、圖示置中，下面 12sp 小字。 */
@Composable private fun LineAction(icon: String, label: String, tag: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(54.dp).clip(CircleShape).background(Paper.card, CircleShape)
            .border(1.dp, Paper.line, CircleShape).touch(tag, onClick), contentAlignment = Alignment.Center) {
            Label(icon, 21f, Paper.navy, 400, literal = true)
        }
        Spacer(Modifier.height(5.dp))
        Label(label, 12f, Paper.second, 500, 17f, align = TextAlign.Center)
    }
}

@Composable private fun LineCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = Paper.round(16.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Paper.card, shape).border(1.dp, Paper.line, shape), content = content)
}

/** LINE 式一列：左標籤、右值（靠右、單行省略）、可點時右邊 ›。 */
@Composable private fun LineRow(label: String, value: String, arrow: Boolean = false, literalValue: Boolean = false,
                               tag: String = "", onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp)
            .then(if (onClick != null) Modifier.touch(tag, onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Label(label, 15f, Paper.navy, 700, 22f)
        Label(value, 14f, Paper.muted, 500, 21f, modifier = Modifier.weight(1f), align = TextAlign.End, maxLines = 1,
            literal = literalValue)
        if (arrow) Label("›", 18f, Paper.muted, 400, 20f, literal = true)
    }
}
