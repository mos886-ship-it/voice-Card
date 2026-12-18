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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.AccountChats
import com.example.wristai.FriendRemark
import com.example.wristai.TalkGroups
import com.example.wristai.TalkProfile
import com.example.wristai.TalkStore

/**
 * 好友個人檔案：山景封面、頭像、名字（可改這台手機的顯示名稱）、自我描述（心情）、所在地／工作／也會說的語言、
 * 共同群組、最近聊天；下方「💬 直接聊」「📞 直接打」。資料來源：主機名片（TalkProfile.fetch，若這台有主機身分）
 * ＋手機上的暱稱／最近訊息／群組；主機沒有資料時顯示「還沒有自我描述」。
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

    fun nameOf(): String =
        remark[peer]?.takeIf { it.isNotBlank() }
            ?: card?.name?.takeIf { it.isNotBlank() }
            ?: saved?.name?.takeIf { it.isNotBlank() }
            ?: chats.groups.asSequence().flatMap { it.members.asSequence() }.firstOrNull { it.id == peer }?.name?.takeIf { it.isNotBlank() }
            ?: peer
    val name = nameOf()
    val prof = card?.profile ?: TalkProfile.Profile()
    val groups = chats.groups.filter { g -> !g.dm && g.members.any { m -> m.id == peer } }
    val tint = listOf(Paper.blue, Paper.green, Paper.gold)[kotlin.math.abs(peer.hashCode()) % 3]

    Column(Modifier.fillMaxSize().background(Paper.ground).themeArt().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().height(60.dp).chatBackdrop()) {
            Box(Modifier.align(Alignment.CenterStart).padding(start = 10.dp).size(44.dp).touch("profileBack", onBack), contentAlignment = Alignment.Center) {
                Label("‹", 24f, Paper.navy, 400, literal = true)
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(64.dp).clip(CircleShape).background(tint.copy(alpha = .55f), CircleShape)
                    .border(2.dp, Paper.ground, CircleShape), contentAlignment = Alignment.Center) {
                    Label(name.trim().take(1).ifBlank { "?" }, 26f, Paper.card, 900, literal = true)
                }
                Column(Modifier.weight(1f)) {
                    Label(name, 19f, Paper.navy, 900, 26f, literal = true, maxLines = 1)
                    Spacer(Modifier.height(4.dp))
                    PaperPill("改名".tr, small = true) { editText = remark[peer].orEmpty(); editing = true }
                }
            }
            Column {
                Spacer(Modifier.height(10.dp))
                Card2 {
                    Label("自我描述".tr, 12.5f, Paper.muted, 700, 18f)
                    Spacer(Modifier.height(2.dp))
                    Label(prof.bio.ifBlank { "還沒有自我描述".tr }, 15.5f, if (prof.bio.isBlank()) Paper.muted else Paper.navy, 500, 23f)
                }
                if (prof.place.isNotBlank() || prof.work.isNotBlank() || prof.langs.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Card2 {
                        if (prof.place.isNotBlank()) Row2("所在地".tr, prof.place)
                        if (prof.work.isNotBlank()) Row2("工作".tr, prof.work)
                        if (prof.langs.isNotEmpty()) Row2("也會說的語言".tr, prof.langs.joinToString("・"))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Card2 {
                    Label("共同群組".tr, 12.5f, Paper.muted, 700, 18f)
                    Spacer(Modifier.height(2.dp))
                    Label(if (groups.isEmpty()) "—" else groups.joinToString("・") { chatFormat.title(it, TalkGroups.myId(context, it.base)) },
                        15f, Paper.navy, 500, 22f)
                }
                Spacer(Modifier.height(8.dp))
                Card2 {
                    Label("最近聊天".tr, 12.5f, Paper.muted, 700, 18f)
                    Spacer(Modifier.height(2.dp))
                    Label(saved?.let { (if (it.mine) "我：" else "") + it.text } ?: "—", 15f, Paper.navy, 500, 22f, literal = true)
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PaperPill("💬 直接聊", true) { onChat() }
                    PaperPill("📞 直接打") { onCall() }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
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

@Composable private fun Card2(content: @Composable ColumnScope.() -> Unit) {
    val shape = Paper.round(16.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Paper.card, shape).border(1.dp, Paper.line, shape)
        .padding(horizontal = 14.dp, vertical = 11.dp), content = content)
}

@Composable private fun Row2(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Label(k, 12.5f, Paper.muted, 700, 20f, modifier = Modifier.width(86.dp))
        Label(v, 15f, Paper.navy, 500, 22f, literal = true, modifier = Modifier.weight(1f))
    }
}
