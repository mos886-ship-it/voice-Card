package com.example.wristai.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.wristai.R
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.voiceai.shared.trf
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
    var acct by remember(peer) { mutableStateOf<com.example.voiceai.talkcore.AccountProfile?>(null) }
    LaunchedEffect(peer) {
        // A2（S1 2026-12-19）：帳號制個人檔案（狀態消息／所在地／工作／語言／名稱）；好友才可讀
        acct = withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val secret = com.example.wristai.AccountStore.deviceSecret(context) ?: return@runCatching null
                // 先讀自己一次（讓 S1 補建/同步我的好友 peers；否則全新帳號讀好友檔案會 404）
                runCatching { com.example.wristai.AccountClient.profile(secret) }
                com.example.wristai.AccountClient.profileOf(secret, peer)
            }.getOrNull()
        }
        card = TalkStore.bases(context).firstNotNullOfOrNull { b ->
            runCatching { TalkProfile.fetch(context, b, peer) }.getOrNull()
        }
    }
    var editing by remember { mutableStateOf(false) }
    var editText by remember { mutableStateOf("") }
    var showGroups by remember { mutableStateOf(false) }
    // 訊息欄可收：預設收起（只有「顯示名稱」＋「更多」），點「更多」才展開其餘資料列；展開時封面縮小，仍維持一頁不捲動
    var details by remember(peer) { mutableStateOf(false) }

    val name = remark[peer]?.takeIf { it.isNotBlank() }
        ?: acct?.name?.takeIf { it.isNotBlank() }
        ?: card?.name?.takeIf { it.isNotBlank() }
        ?: saved?.name?.takeIf { it.isNotBlank() }
        ?: chats.groups.asSequence().flatMap { it.members.asSequence() }.firstOrNull { it.id == peer }?.name?.takeIf { it.isNotBlank() }
        ?: peer
    val prof = card?.profile ?: TalkProfile.Profile()
    val bio = acct?.bio?.takeIf { it.isNotBlank() } ?: prof.bio
    val place = acct?.place?.takeIf { it.isNotBlank() } ?: prof.place
    val work = acct?.work?.takeIf { it.isNotBlank() } ?: prof.work
    val langs = acct?.langs?.takeIf { it.isNotEmpty() } ?: prof.langs
    val status = bio.ifBlank { "還沒有狀態消息".tr }
    val groups = chats.groups.filter { g -> !g.dm && g.members.any { m -> m.id == peer } }
    val tint = listOf(Paper.blue, Paper.green, Paper.gold)[kotlin.math.abs(peer.hashCode()) % 3]

    Column(Modifier.fillMaxSize().background(Paper.ground).themeArt()) {
        // 封面照片（全寬；先用 App 內建的鶴圖，等 S1 給 cover_url 再換對方的照片）＋底緣淡出＋返回
        Box(Modifier.fillMaxWidth().height(if (details) 72.dp else 140.dp)) {
            Image(painterResource(R.drawable.ukiyoe_bg_crane), contentDescription = null,
                contentScale = ContentScale.Crop, alignment = Alignment.Center,
                modifier = Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(if (details) 40.dp else 70.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Paper.ground))))
            Box(Modifier.align(Alignment.TopStart).padding(start = 10.dp, top = 8.dp).size(40.dp).clip(CircleShape)
                .background(Paper.card.copy(alpha = .82f), CircleShape).touch("profileBack", onBack),
                contentAlignment = Alignment.Center) { Label("‹", 22f, Paper.navy, 400, literal = true) }
            // 頭像 86dp 圓形、壓在封面下緣置中
            Box(Modifier.align(Alignment.BottomCenter).offset(y = if (details) 26.dp else 52.dp).size(if (details) 52.dp else 104.dp).clip(CircleShape)
                .background(tint.copy(alpha = .55f), CircleShape).border(3.dp, Paper.ground, CircleShape),
                contentAlignment = Alignment.Center) {
                Label(name.trim().take(1).ifBlank { "?" }, if (details) 22f else 40f, Paper.card, 900, literal = true)
            }
        }
        Spacer(Modifier.height(if (details) 29.dp else 57.dp))
        // 名字（置中）＋狀態消息（置中）
        Label(name, if (details) 18f else 20f, Paper.navy, 900, if (details) 25f else 27f,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            align = TextAlign.Center, literal = true, maxLines = 1)
        if (!details) {
            Spacer(Modifier.height(4.dp))
            Label(status, 13.5f, if (bio.isBlank()) Paper.muted else Paper.second, 500, 20f,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp), align = TextAlign.Center, maxLines = 1)
        }
        Spacer(Modifier.height(if (details) 6.dp else 10.dp))
        // 一頁式的設定列（單一卡片：顯示名稱／狀態消息／所在地／工作／語言／ID／共同群組／最近聊天）
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            LineCard {
                if (details) {
                    LineRow("狀態消息".tr, status, literalValue = bio.isBlank())
                    if (place.isNotBlank()) { Hairline(); LineRow("所在地".tr, place) }
                    if (work.isNotBlank()) { Hairline(); LineRow("工作".tr, work) }
                    if (langs.isNotEmpty()) { Hairline(); LineRow("也會說的語言".tr, langs.joinToString("・") { roomLangName(it) }) }
                    Hairline()
                    LineRow("ID", peer, literalValue = true)
                    Hairline()
                    LineRow("共同群組".tr,
                        when {
                            groups.isEmpty() -> "—"
                            groups.size == 1 -> chatFormat.title(groups[0], TalkGroups.myId(context, groups[0].base))
                            else -> "{0} 個".trf(groups.size) + " · " + chatFormat.title(groups[0], TalkGroups.myId(context, groups[0].base))
                        },
                        arrow = groups.size > 1, tag = "profileGroups", onClick = if (groups.size > 1) ({ showGroups = true }) else null)
                    Hairline()
                    LineRow("最近聊天".tr, saved?.let { (if (it.mine) "我：" else "") + it.text } ?: "—", literalValue = saved != null)
                    Hairline()
                    LineRow("這台手機顯示的名字".tr, remark[peer]?.takeIf { it.isNotBlank() } ?: "—", arrow = true, tag = "profileRename") { editText = remark[peer].orEmpty(); editing = true }
                    Hairline()
                }
                // 名稱一欄固定在卡片最下方；點它向上展開／收起
                LineRow("顯示名稱".tr, name, arrow = true, arrowChar = if (details) "▴" else "▾",
                    tag = "profileMore") { details = !details }
            }
        }
        Spacer(Modifier.weight(1f))
        // 單手好按：主要動作放畫面下緣（拇指區）——語音通話／聊天（中間放大）／視訊通話，高 54dp
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            DockButton("語音通話".tr, "profileCall", 1f, false, onCall)
            DockButton("聊天".tr, "profileChat", 1.5f, true, onChat)
            DockButton("視訊通話".tr, "profileVideo", 1f, false, onCall)
        }
    }
    if (showGroups) {
        AlertDialog(
            onDismissRequest = { showGroups = false },
            title = { Text("共同群組".tr + " · " + "{0} 個".trf(groups.size)) },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    groups.forEach { g ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Label(chatFormat.title(g, TalkGroups.myId(context, g.base)), 15f, Paper.navy, 700, 21f, literal = true, maxLines = 1)
                                Label("(" + "{0} 人".trf(g.members.size) + ")", 12.5f, Paper.muted, 400, 18f)
                            }
                        }
                        Hairline()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showGroups = false }) { Text("關閉".tr) } },
        )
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

/** 底部動作鈕（單手拇指區）：主按鈕深藍實底放大，次要白底；最小高 54dp。 */
/**
 * 底部動作鈕（單手拇指區）：**透明底、只看到圖與字**（無底色、無邊框、無圓角塊）。
 * 圖示都是透明底 SVG：聊天＝藍鵲講話圖（原色），語音通話／視訊通話＝線圖上色深藍（[TintIcon]）。
 * 文字深藍／紙白按鈕底；放在紙本底上對比 ≥ 4.5:1（換主題底色時圖字跟著主題墨色走）。
 */
@Composable private fun RowScope.DockButton(label: String, tag: String, weight: Float, primary: Boolean, onClick: () -> Unit) {
    val dial = if (primary) 46.dp else 38.dp
    Column(Modifier.weight(weight).heightIn(min = 60.dp).touch(tag, onClick).padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(dial).clip(CircleShape)
                .background(Paper.card, CircleShape)
                .border(if (primary) 2.dp else 1.2.dp, if (primary) Paper.navy else Paper.navy.copy(alpha = .45f), CircleShape),
            contentAlignment = Alignment.Center) {
            if (primary) {
                Bird(R.raw.v2_chat, 28f, keep = true)
            } else {
                TintIcon(if (tag == "profileCall") R.raw.v2_call else R.raw.v2_video, 22f, Paper.navy)
            }
        }
        Spacer(Modifier.height(3.dp))
        Label(label, if (primary) 15f else 13f, Paper.navy, if (primary) 900 else 700, if (primary) 21f else 18f,
            maxLines = 1, align = TextAlign.Center)
    }
}

@Composable private fun LineCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = Paper.round(16.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Paper.card, shape).border(1.dp, Paper.line, shape), content = content)
}

/** LINE 式一列：左標籤、右值（靠右、單行省略）、可點時右邊 ›。 */
@Composable private fun LineRow(label: String, value: String, arrow: Boolean = false, literalValue: Boolean = false,
                               tag: String = "", arrowChar: String = "›", onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp)
            .then(if (onClick != null) Modifier.touch(tag, onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Label(label, 14.5f, Paper.navy, 700, 21f)
        Label(value, 13.5f, Paper.muted, 500, 20f, modifier = Modifier.weight(1f), align = TextAlign.End, maxLines = 1,
            literal = literalValue)
        if (arrow) Label(arrowChar, 18f, Paper.muted, 400, 20f, literal = true)
    }
}
