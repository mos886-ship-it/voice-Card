package com.example.wristai.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.widget.Toast
import com.example.voiceai.talkcore.InviteLink
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material.icons.filled.Email
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.LiveCaptions
import com.example.wristai.RemoteTalk
import com.example.wristai.Settings
import com.example.wristai.TalkFriends
import com.example.wristai.TalkGroups
import com.example.wristai.TalkAvatars
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import androidx.core.content.ContextCompat
import com.example.wristai.TalkStore
import com.example.wristai.TranslateLangs
import com.example.wristai.ui.theme.Brand
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 打開遠距對話頁（獨立的一頁：主頁的電話圖示、翻譯頁、邀請連結、來電）。 */
object TalkPage {
    var open by mutableStateOf(false)
}

private fun langName(code: String) = TranslateLangs.shortName(TranslateLangs.mlkitOf(code) ?: code)

/** 頭像顏色：照名字固定一個顏色。 */
@Composable
private fun avatarColor(name: String): Color {
    val palette = listOf(Brand.Cyan, Brand.Violet, Brand.Success, Brand.Warning, Brand.Recording)
    return palette[(name.hashCode() and 0x7fffffff) % palette.size]
}

@Composable
internal fun Avatar(name: String, size: Dp, online: Boolean? = null, photo: (() -> java.io.File?)? = null) {
    val c = avatarColor(name)
    // 頭貼照片（有的話）；換了頭貼 [TalkAvatars.version] 會變，重新讀
    val ver by TalkAvatars.version.collectAsState()
    val file = remember(ver, name) { photo?.invoke() }
    val bmp = remember(file?.path, file?.lastModified(), ver) {
        file?.takeIf { it.exists() }?.let { runCatching { android.graphics.BitmapFactory.decodeFile(it.path)?.asImageBitmap() }.getOrNull() }
    }
    Box {
        Box(Modifier.size(size).clip(CircleShape).background(c.copy(alpha = 0.18f)).border(1.dp, c.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center) {
            if (bmp != null) androidx.compose.foundation.Image(bmp, name, Modifier.size(size).clip(CircleShape),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            else Text(name.trim().take(1).uppercase().ifBlank { "?" }, color = c, fontWeight = FontWeight.SemiBold,
                fontSize = (size.value * 0.42f).sp)
        }
        if (online != null) Box(Modifier.align(Alignment.BottomEnd).size(size * 0.3f).clip(CircleShape).background(Brand.Bg).padding(2.dp)) {
            Box(Modifier.fillMaxSize().clip(CircleShape).background(if (online) Brand.Success else Brand.TextFaint))
        }
    }
}

private const val CALL = "call"
private const val HANG_UP = "hangup"
private const val CHAT = "chat"

/** 圓形按鈕（通話、接聽、掛斷、麥克風）。 */
@Composable
private fun RoundAction(glyph: String, label: String?, color: Color, size: Dp = 64.dp, filled: Boolean = true, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size).clip(CircleShape)
            .background(if (filled) color else color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = if (filled) 0f else 0.5f), CircleShape)
            .clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            val tint = if (filled) Brand.Bg else color
            when (glyph) {
                // 電話圖示（彩色 emoji 在深色底上看不清楚）：撥打 / 接聽；掛斷 / 拒接 = 轉 135°
                CALL -> androidx.compose.material3.Icon(Icons.Filled.Call, null, tint = tint, modifier = Modifier.size(size * 0.45f))
                HANG_UP -> androidx.compose.material3.Icon(Icons.Filled.Call, null, tint = tint,
                    modifier = Modifier.size(size * 0.45f).rotate(135f))
                CHAT -> androidx.compose.material3.Icon(Icons.Filled.Email, null, tint = tint, modifier = Modifier.size(size * 0.42f))
                else -> Text(glyph, fontSize = (size.value * 0.4f).sp, color = tint)
            }
        }
        if (label != null) {
            Spacer(Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = Brand.TextMuted)
        }
    }
}

/**
 * 遠距對話（獨立一頁）：兩個人在不同地方、用各自的手機、說各自的語言。
 * - 上面：我的 ID 與 QR 碼（點了放大或分享）。
 * - 分頁：好友（邀請、上線中、其他好友、加好友、邀請連結）｜最近（未接、以前的對話）｜我的（ID、名字、語言、播放設定）。
 * - 來電：整頁的來電畫面（接聽 / 拒接）。通話中：對方頭像、計時、對話泡泡、下方三顆圓鈕（原聲、麥克風、掛斷）。
 */
@Composable
fun TalkScreen(
    onBack: () -> Unit,
    asTab: Boolean = false,
    navigationOpen: Boolean = false,
    onHideNavigation: () -> Unit = {},
    navigation: @Composable BoxScope.() -> Unit = {},
) {
    val context = LocalContext.current
    val s by RemoteTalk.state.collectAsState()
    val calls by RemoteTalk.calls.collectAsState()
    // 通話中按返回：留在「對話」（回到好友清單，通話繼續，上面有「回到通話」）；不是離開這一頁
    var minimized by remember { mutableStateOf(false) }
    LaunchedEffect(s.connected, s.room) { if (!s.connected) minimized = false }
    BackHandler { if (s.connected && !minimized) minimized = true else onBack() }
    DisposableEffect(Unit) { RemoteTalk.startPresence(context); onDispose { } }
    var replaying by remember { mutableStateOf<TalkStore.Talk?>(null) }
    val ringing = calls.firstOrNull { it.live }
    val chatKey by TalkGroups.chat.collectAsState()
    val groups by TalkGroups.groups.collectAsState()
    val chatGroup = groups.firstOrNull { TalkGroups.key(it) == chatKey }
    val activeCall = s.connected && !minimized
    val incomingCall = ringing != null && !s.busy && !s.connected
    val replay = replaying
    val showNavigation = !activeCall && !incomingCall && chatGroup == null && replay == null
    LaunchedEffect(showNavigation, navigationOpen) {
        if (!showNavigation && navigationOpen) onHideNavigation()
    }
    when {
        replay != null -> TalkReplay(replay) { RemoteTalk.stopReplay(); replaying = null }
        activeCall -> {
            // 通話中開麥克風前景服務：App 退到後面、螢幕關了也能繼續講
            LaunchedEffect(s.room) { com.example.wristai.TalkCallService.start(context) }
            CallScreen(onMinimize = { minimized = true })
        }
        incomingCall && ringing != null -> IncomingCall(ringing)
        // 聊天室（群組或一對一）：整頁
        chatGroup != null -> GroupChat(chatGroup, Modifier.fillMaxSize()) { TalkGroups.chat.value = null }
        else -> Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().then(if (navigationOpen) Modifier.clearAndSetSemantics { } else Modifier)) {
                TalkHome(
                    onBack, showBack = !asTab,
                    onResumeCall = if (s.connected) ({ minimized = false }) else null,
                ) { replaying = it }
            }
            if (showNavigation) navigation()
        }
    }
}

// ---------------- 首頁：我的 ID＋好友｜最近｜我的 ----------------
@Composable
private fun TalkHome(
    onBack: () -> Unit,
    showBack: Boolean,
    onResumeCall: (() -> Unit)? = null,
    onReplay: (TalkStore.Talk) -> Unit,
) {
    val context = LocalContext.current
    val s by RemoteTalk.state.collectAsState()
    val myUid by TalkFriends.myUid.collectAsState()
    val tab = Hubs.talk
    var showIdQr by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { TalkFriends.loadCached(context) }
    if (tab == Hubs.SETTINGS) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Hubs.title(Tab.TALK, "遠距對話".tr), style = MaterialTheme.typography.headlineSmall, color = Brand.Text)
            }
            MeTab(Modifier.weight(1f))
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        // ---------- 通話還在進行：綠色橫條，點了回到通話 ----------
        if (onResumeCall != null) {
            val who = s.members.filter { it.id != s.me }.joinToString("、") { it.name }.ifBlank { s.calling.orEmpty() }
            Row(Modifier.fillMaxWidth().background(Brand.Success.copy(alpha = 0.18f)).clickable(onClick = onResumeCall)
                .padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Brand.Success))
                Spacer(Modifier.width(10.dp))
                Text(("通話中".tr + (if (who.isNotBlank()) "：$who" else "")), style = MaterialTheme.typography.labelLarge, color = Brand.Text,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("回到通話".tr + " →", style = MaterialTheme.typography.labelLarge, color = Brand.Success)
            }
        }
        // ---------- 頁首 ----------
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            // 底部分頁的「對話」：不用返回鍵
            if (showBack) { IconCircle(Icons.AutoMirrored.Filled.ArrowBack, "返回".tr, onBack); Spacer(Modifier.width(14.dp)) }
            Column(Modifier.weight(1f)) {
                Text("遠距對話".tr, style = MaterialTheme.typography.headlineSmall, color = Brand.Text)
                Text(if (tab == 0) "各說各的語言，即時翻譯".tr else Hubs.sections(Tab.TALK)[tab].label, style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
            }
            myUid?.let { uid ->
                Row(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(Brand.SurfaceHigh)
                        .border(1.dp, Brand.Outline, RoundedCornerShape(12.dp))
                        .clickable { showIdQr = true }.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text("我的 ID".tr, style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint)
                        Text(uid, style = MaterialTheme.typography.labelLarge, color = Brand.Cyan, fontFamily = FontFamily.Monospace)
                    }
                    FriendQrThumbnail(uid)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        s.error?.let { err ->
            Text(err, style = MaterialTheme.typography.bodySmall, color = Brand.Warning,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
        // 剛結束的通話為什麼結束（對方拒接／已掛斷…）不再顯示在這裡：通話記錄那一列已經寫了（2026-12-08 使用者：多餘）
        when (tab) {
            0 -> FriendsTab(Modifier.weight(1f))
            1 -> ChatsTab(Modifier.weight(1f))
            else -> RecentTab(Modifier.weight(1f), onReplay)
        }
    }
    if (showIdQr) myUid?.let { uid -> FriendQrDialog(uid) { showIdQr = false } }
}

private fun friendIdShareText(uid: String) =
    "我在大D的遠距對話 ID：{0}（在大D →「對話」→「加好友」輸入）".trf(uid)

private fun shareId(context: android.content.Context, uid: String) {
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, friendIdShareText(uid)), "分享我的 ID".tr)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** 邀請連結（一次性、24 小時）用分享選單傳出去。 */
private fun shareInvite(context: android.content.Context, link: String) {
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, "一起來用大D：點這個連結安裝並加入（24 小時內有效、只能用一次）\n{0}".trf(link)), "邀請新朋友加入大D".tr)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun myName(context: android.content.Context) =
    context.getSharedPreferences("wristai_settings", 0).getString("talk_name", null) ?: android.os.Build.MODEL.take(20)

// ---------------- 好友 ----------------
@Composable
private fun FriendsTab(modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val contacts by TalkStore.contacts.collectAsState()
    val online by RemoteTalk.online.collectAsState()
    val pending by TalkFriends.pending.collectAsState()
    val requests by TalkFriends.requests.collectAsState()
    val invite by RemoteTalk.pendingInvite.collectAsState()
    var adding by remember { mutableStateOf(false) }
    var editingName by rememberSaveable { mutableStateOf(false) }
    var displayName by rememberSaveable { mutableStateOf(myName(context)) }
    var linkMenu by remember { mutableStateOf(false) }
    fun toast(m: String) = Toast.makeText(context, m, Toast.LENGTH_LONG).show()
    fun key(k: TalkStore.Contact) = "${k.id}@${k.base}"
    // 搜尋：名字、暱稱、ID
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val searchFocus = remember { FocusRequester() }
    fun closeSearch() {
        query = ""
        searchOpen = false
    }
    BackHandler(searchOpen, onBack = ::closeSearch)
    val aliases by com.example.wristai.TalkProfile.aliases.collectAsState()
    val shownContacts = remember(contacts, query, aliases) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) contacts else contacts.filter { k ->
            listOfNotNull(k.name, com.example.wristai.TalkProfile.display(k), k.uid).any { it.lowercase().contains(q) || it.replace("-", "").lowercase().contains(q.replace("-", "")) }
        }
    }
    val groups by TalkGroups.groups.collectAsState()
    val shownGroups = remember(groups, query) { groups.filter { !it.dm && (query.isBlank() || it.name.lowercase().contains(query.trim().lowercase())) } }
    var groupsOpen by rememberSaveable { mutableStateOf(false) }
    var matchedGroupsOpen by rememberSaveable { mutableStateOf(true) }
    val groupsExpanded = if (query.isBlank()) groupsOpen else matchedGroupsOpen
    var friendsOpen by rememberSaveable { mutableStateOf(true) }
    val (on, off) = shownContacts.partition { online[key(it)] == true }

    Box(modifier) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "friend-actions") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (searchOpen) {
                        OutlinedTextField(query, { query = it.take(40) }, Modifier.weight(1f).focusRequester(searchFocus),
                            singleLine = true, textStyle = MaterialTheme.typography.bodyMedium,
                            placeholder = { Text("搜尋好友、群組、ID".tr, color = Brand.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            shape = RoundedCornerShape(14.dp), colors = brandFieldColors())
                        IconCircle(Icons.Filled.Close, "關閉搜尋".tr, ::closeSearch)
                        LaunchedEffect(Unit) { searchFocus.requestFocus() }
                    } else {
                        Avatar(displayName, 32.dp, photo = { TalkAvatars.mine(context) })
                        Row(
                            Modifier.weight(1f).heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button, onClickLabel = "編輯名稱".tr) { editingName = true },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(displayName, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall,
                                color = Brand.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.Filled.Edit, "編輯名稱".tr, tint = Brand.TextMuted, modifier = Modifier.size(15.dp))
                        }
                        IconCircle(Icons.Filled.Search, "搜尋".tr, {
                            matchedGroupsOpen = true
                            searchOpen = true
                        })
                    }
                    IconCircle(Icons.Filled.Add, "加好友".tr, { adding = true }, tint = Brand.Cyan)
                }
            }
            // 收到的邀請連結
            invite?.let { link ->
                item(key = "invite") {
                    GlassCard(highlight = true) {
                        Text("收到遠距對話的邀請".tr, style = MaterialTheme.typography.titleSmall, color = Brand.Text)
                        Spacer(Modifier.height(8.dp))
                        GhostButton("加入對話".tr, { RemoteTalk.pendingInvite.value = null; RemoteTalk.join(context, link) },
                            Modifier.fillMaxWidth(), tint = Brand.Cyan)
                    }
                }
            }
            // 好友邀請
            items(requests, key = { "req" + it.id + it.base }) { r ->
                GlassCard(highlight = true, contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(r.name, 44.dp, photo = { TalkAvatars.file(context, r.base, r.id) })
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("{0} 想加你為好友".trf(r.name), style = MaterialTheme.typography.titleSmall, color = Brand.Text)
                            Text(listOf(langName(r.lang), r.uid).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall, color = Brand.TextMuted)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GhostButton("接受".tr, { scope.launch { runCatching { TalkFriends.answer(context, r, true) }.onFailure { toast(it.message ?: "") } } },
                            Modifier.weight(1f), tint = Brand.Success)
                        GhostButton("拒絕".tr, { scope.launch { runCatching { TalkFriends.answer(context, r, false) }.onFailure { toast(it.message ?: "") } } },
                            Modifier.weight(1f), tint = Brand.Warning)
                    }
                }
            }
            if (contacts.isEmpty()) item(key = "empty") {
                GlassCard {
                    Text("還沒有好友".tr, style = MaterialTheme.typography.titleMedium, color = Brand.Text)
                    Spacer(Modifier.height(4.dp))
                    Text("把你的 ID 給對方，或輸入對方的 ID 加好友。對方接受後，就能像打電話一樣直接撥打，各說各的語言。".tr,
                        style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
                }
            }
            // 群組（點了打開聊天室）
            if (shownGroups.isNotEmpty()) {
                item(key = "gLabel") {
                    SectionLabel("群組 · {0}".trf(shownGroups.size),
                        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button) {
                                if (query.isBlank()) groupsOpen = !groupsOpen
                                else matchedGroupsOpen = !matchedGroupsOpen
                            }.semantics {
                                stateDescription = (if (groupsExpanded) "已展開" else "已收合").tr
                            }) {
                        Icon(if (groupsExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                            null, tint = Brand.TextMuted, modifier = Modifier.size(20.dp))
                    }
                }
                if (groupsExpanded) items(shownGroups, key = { "g" + TalkGroups.key(it) }) { g ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { TalkGroups.chat.value = TalkGroups.key(g) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        val c = listOf(Brand.Cyan, Brand.Violet, Brand.Success, Brand.Warning)[(g.id.hashCode() and 0x7fffffff) % 4]
                        Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(c.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                            Text(g.name.trim().take(1).ifBlank { "#" }, color = c, fontSize = 19.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(g.name + " (${g.members.size})", style = MaterialTheme.typography.titleMedium, color = Brand.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (on.isNotEmpty() || off.isNotEmpty()) item(key = "fLabel") {
                Row(Modifier.fillMaxWidth().clickable { friendsOpen = !friendsOpen }, verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("好友 · {0}".trf(on.size + off.size)); Spacer(Modifier.weight(1f))
                    Text(if (friendsOpen) "▾" else "▸", color = Brand.TextFaint)
                }
            }
            if (friendsOpen && on.isNotEmpty()) {
                item(key = "onLabel") { SectionLabel("上線中 · {0}".trf(on.size)) }
                items(on, key = { "on" + key(it) }) { k ->
                    FriendRow(k, online = true, pending = false, onCall = { RemoteTalk.call(context, k) },
                        onRemove = { scope.launch { TalkFriends.remove(context, k) } })
                }
            }
            if (friendsOpen && off.isNotEmpty()) {
                if (on.isNotEmpty()) item(key = "offLabel") { SectionLabel("其他好友 · {0}".trf(off.size)) }
                items(off, key = { "off" + key(it) }) { k ->
                    val waiting = key(k) in pending
                    FriendRow(k, online = false, pending = waiting,
                        onCall = { if (waiting) toast("{0} 還沒接受好友邀請".trf(k.name)) else RemoteTalk.call(context, k) },
                        onRemove = { scope.launch { TalkFriends.remove(context, k) } })
                }
            }
            item(key = "linkHint") {
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("對方還沒有 ID？".tr + " ", style = MaterialTheme.typography.bodySmall, color = Brand.TextFaint)
                    Text("用邀請連結開一場對話 →".tr, style = MaterialTheme.typography.bodySmall, color = Brand.Cyan,
                        modifier = Modifier.clickable { linkMenu = true }.padding(vertical = 4.dp))
                }
            }
            item { Spacer(Modifier.height(96.dp)) }   // 最後一列可捲到浮動選單上方
        }
    }
    if (adding) AddFriendDialog { adding = false }
    if (editingName) EditTalkNameDialog(displayName, onDismiss = { editingName = false }) { name ->
        context.getSharedPreferences("wristai_settings", 0).edit().putString("talk_name", name).apply()
        displayName = name
        editingName = false
    }
    if (linkMenu) InviteLinkDialog { linkMenu = false }
}

@Composable
private fun EditTalkNameDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable(current) { mutableStateOf(current) }
    val validName = name.trim().takeIf { it.isNotEmpty() && it != current }
    fun save() { validName?.let(onSave) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("編輯名稱".tr) },
        text = {
            OutlinedTextField(name, { name = it.take(30) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("你的名字（對方會看到）".tr) },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { save() }),
                colors = brandFieldColors())
        },
        confirmButton = { TextButton(::save, enabled = validName != null) { Text("儲存".tr) } },
        dismissButton = { TextButton(onDismiss) { Text("取消".tr) } },
    )
}

@Composable
private fun FriendRow(k: TalkStore.Contact, online: Boolean, pending: Boolean, onCall: () -> Unit, onRemove: () -> Unit) {
    var card by remember { mutableStateOf(false) }
    val aliases by com.example.wristai.TalkProfile.aliases.collectAsState()
    val shown = aliases.let { com.example.wristai.TalkProfile.display(k) }
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.Surface).border(1.dp, Brand.Outline, RoundedCornerShape(16.dp))
        .clickable { card = true }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(shown, 46.dp, online, photo = { TalkAvatars.file(ctx, k.base, k.id) })
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(shown, style = MaterialTheme.typography.titleMedium, color = Brand.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(when {
                pending -> "等待對方接受".tr
                online -> "上線中".tr + " · " + langName(k.lang)
                else -> langName(k.lang) + (k.uid?.let { " · $it" } ?: "")
            }, style = MaterialTheme.typography.labelMedium, color = when { pending -> Brand.Warning; online -> Brand.Success; else -> Brand.TextFaint })
        }
        if (!pending) {
            // 一對一聊天（打字、貼圖、位置），有未讀顯示紅點
            val latest by TalkGroups.latest.collectAsState()
            val read by TalkGroups.read.collectAsState()
            val groups by TalkGroups.groups.collectAsState()
            val dmUnread = remember(latest, read, groups) { TalkGroups.dmWith(k)?.let { TalkGroups.unread(it) } ?: 0 }
            Box {
                RoundAction(CHAT, null, Brand.Cyan, size = 44.dp, filled = false) { openChat(ctx, k) }
                if (dmUnread > 0) Box(Modifier.align(Alignment.TopEnd).size(12.dp).clip(CircleShape).background(Brand.Error))
            }
            Spacer(Modifier.width(8.dp))
            RoundAction(CALL, null, if (online) Brand.Success else Brand.Cyan, size = 44.dp, filled = online, onClick = onCall)
        }
    }
    // 點了打開名片：資料、暱稱、撥打、聊天、移除
    if (card) FriendProfileSheet(k, online, pending,
        avatar = { size -> Avatar(shown, size.dp, online, photo = { TalkAvatars.file(ctx, k.base, k.id) }) },
        onCall = onCall, onRemove = onRemove, onDismiss = { card = false }, onChat = { openChat(ctx, k) })
}

/** 打開跟好友的一對一聊天室（主機給固定的一間）。 */
private fun openChat(c: android.content.Context, k: TalkStore.Contact) {
    TalkGroups.dmWith(k)?.let { TalkGroups.chat.value = TalkGroups.key(it); return }
    kotlinx.coroutines.MainScope().launch {
        runCatching { TalkGroups.openDm(c, k) }.onFailure { Toast.makeText(c, it.message ?: "失敗".tr, Toast.LENGTH_LONG).show() }
    }
}

@Composable
private fun AddFriendDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val myUid by TalkFriends.myUid.collectAsState()
    var uid by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var showQr by rememberSaveable { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    // 邀請 QR 碼（一次性連結只放記憶體，不存、不寫 log）
    var inviteLink by remember { mutableStateOf<String?>(null) }
    // 掃到別台大D的主機的邀請 → 先問要不要換主機
    var switchTo by remember { mutableStateOf<InviteLink.Invite?>(null) }
    val ownId = myUid
    if (showQr && ownId != null) {
        FriendQrDialog(ownId) { showQr = false }
        return
    }
    inviteLink?.let { link ->
        InviteQrDialog(link) { inviteLink = null }
        return
    }
    switchTo?.let { inv ->
        AlertDialog(onDismissRequest = { switchTo = null },
            title = { Text("換到另一台大D的主機？".tr) },
            text = { Text("這個邀請來自另一台大D的主機。換過去之後，原本主機上的好友和對話要換回原本的主機才看得到。".tr) },
            confirmButton = { TextButton({ PendingPair.link = inv.pairLink; switchTo = null; onDismiss() }) { Text("換過去".tr) } },
            dismissButton = { TextButton({ switchTo = null }) { Text("取消".tr) } })
        return
    }

    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("加好友".tr) },
        text = {
            Column {
                Text("輸入對方的 ID（對方在遠距對話頁最上面看得到）。".tr, style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
                Spacer(Modifier.height(8.dp))
                // 英文鍵盤、全大寫（注音、倉頡鍵盤打不出 ID）
                OutlinedTextField(uid, { uid = it.uppercase().take(12) }, Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Characters,
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii, autoCorrectEnabled = false),
                    textStyle = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace),
                    placeholder = { Text("K7MX-29QP", color = Brand.TextFaint, fontFamily = FontFamily.Monospace) },
                    shape = RoundedCornerShape(14.dp), colors = brandFieldColors())
                TextButton(enabled = !scanning && !busy, onClick = {
                    scanning = true
                    scanError = null
                    val options = GmsBarcodeScannerOptions.Builder()
                        .setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
                    GmsBarcodeScanning.getClient(context, options).startScan()
                        .addOnSuccessListener { code ->
                            val raw = code.rawValue.orEmpty()
                            val id = raw.trim().uppercase()
                            val invite = InviteLink.parse(raw)
                            when {
                                friendQrId.matches(id) -> uid = id
                                // 朋友的「邀請 QR 碼」或主機配對 QR：走配對（配對後自動跟邀請人成為好友）
                                invite != null -> {
                                    val current = com.example.wristai.ai.LocalHost.url(context)
                                    when {
                                        !com.example.wristai.ai.LocalHost.configured(context) -> {
                                            PendingPair.link = invite.pairLink
                                            onDismiss()
                                        }
                                        current.equals(com.example.wristai.ai.LocalHost.normalize(invite.base), ignoreCase = true) ->
                                            scanError = "你已經連上這台大D的主機了。邀請 QR 碼是給還沒用大D的朋友；請朋友打開「我的 QR 碼」讓你掃。".tr
                                        else -> switchTo = invite
                                    }
                                }
                                else -> scanError = "這個 QR 碼沒有大D好友 ID".tr
                            }
                        }
                        .addOnFailureListener {
                            scanError = "沒辦法開啟掃描：{0}".trf("請確認手機有 Google Play 服務".tr)
                        }
                        .addOnCompleteListener { scanning = false }
                }) { Text("掃描 QR 碼".tr) }
                if (ownId != null) {
                    TextButton(enabled = !scanning && !busy, onClick = { showQr = true }) {
                        Text("我的 QR 碼".tr)
                    }
                }
                scanError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.height(8.dp))
                Text("朋友還沒用大D？請他用手機相機掃邀請 QR 碼，或把連結傳給他：照步驟裝好 App 就能用，你們也會自動成為好友。".tr,
                    style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
                TextButton(enabled = !scanning && !busy, onClick = {
                    busy = true
                    scope.launch {
                        runCatching { TalkFriends.invite(context, myName(context), Settings.translateSource(context)) }
                            .onSuccess { link -> inviteLink = link }
                            .onFailure { Toast.makeText(context, it.message ?: "失敗".tr, Toast.LENGTH_LONG).show() }
                        busy = false
                    }
                }) { Text("邀請新朋友加入大D".tr) }
            }
        },
        confirmButton = {
            TextButton({
                busy = true
                scope.launch {
                    runCatching { TalkFriends.add(context, uid, myName(context), Settings.translateSource(context)) }
                        .onSuccess { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); onDismiss() }
                        .onFailure { Toast.makeText(context, it.message ?: "失敗".tr, Toast.LENGTH_LONG).show() }
                    busy = false
                }
            }, enabled = !busy && !scanning && uid.count { it.isLetterOrDigit() } >= 8) { Text(if (busy) "…" else "加好友".tr) }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消".tr) } })
}

private val friendQrId = Regex("[A-Z0-9]{4}-?[A-Z0-9]{4}")

@Composable
private fun rememberFriendQr(uid: String): Bitmap = rememberBrandQr(uid, 232)

/** 大D風格的 QR 碼：容錯 H，中間放大D標誌（好友 ID、邀請連結共用）。只在記憶體，不存相簿。 */
@Composable
private fun rememberBrandQr(content: String, size: Int): Bitmap {
    val context = LocalContext.current
    return remember(content, size, context) {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size,
            mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H))
        val pixels = IntArray(size * size) { index ->
            if (matrix[index % size, index / size]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
        val qr = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        qr.setPixels(pixels, 0, size, 0, 0, size, size)
        ContextCompat.getDrawable(context, com.example.wristai.R.drawable.ic_logo)?.let { logo ->
            // A five-module backing clears only the QR center.
            val canvas = Canvas(qr)
            val center = size / 2f
            val k = size / 232f
            canvas.drawCircle(center, center, 20f * k, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
            })
            val half = (18f * k).toInt()
            logo.setBounds(center.toInt() - half, center.toInt() - half, center.toInt() + half, center.toInt() + half)
            logo.draw(canvas)
        }
        qr
    }
}

@Composable
private fun FriendQrThumbnail(uid: String, modifier: Modifier = Modifier) {
    Image(rememberFriendQr(uid).asImageBitmap(), "我的 QR 碼".tr,
        modifier = modifier.size(32.dp), filterQuality = FilterQuality.None)
}

@Composable
private fun FriendQrDialog(uid: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val qr = rememberFriendQr(uid)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("我的 QR 碼".tr) },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(qr.asImageBitmap(), "我的 QR 碼".tr, modifier = Modifier.size(216.dp), filterQuality = FilterQuality.None)
                Text(uid, fontFamily = FontFamily.Monospace)
            }
        },
        confirmButton = { TextButton({ shareFriendQr(context, uid, qr) }) { Text("分享".tr) } },
        dismissButton = { TextButton(onDismiss) { Text("返回".tr) } },
    )
}

/**
 * 邀請 QR 碼（2026-12-10）：朋友用手機相機掃 → 開 /join 頁照步驟安裝 → 開啟大D就配好主機、自動成為好友。
 * 畫面開著時螢幕不變暗；主機沒有對外網址時提醒朋友連同一個 Wi‑Fi。
 */
@Composable
private fun InviteQrDialog(link: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val qr = rememberBrandQr(link, 360)
    val view = LocalView.current
    DisposableEffect(view) {
        val before = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = before }
    }
    val lanOnly = remember(link) { InviteLink.lanOnly(link) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("邀請 QR 碼".tr) },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Image(qr.asImageBitmap(), "邀請 QR 碼".tr,
                    modifier = Modifier.size(260.dp).clip(RoundedCornerShape(12.dp)), filterQuality = FilterQuality.None)
                Text("請朋友用手機相機掃描。24 小時內有效、只能用一次。".tr,
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                if (lanOnly) Text("朋友要連到同一個 Wi‑Fi 才能用。".tr,
                    style = MaterialTheme.typography.bodySmall, color = Brand.Warning, textAlign = TextAlign.Center)
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("完成".tr) } },
        dismissButton = { TextButton({ shareInvite(context, link) }) { Text("分享連結".tr) } },
    )
}

private fun shareFriendQr(context: android.content.Context, uid: String, qr: Bitmap) {
    runCatching {
        val folder = File(context.cacheDir, "share").apply { mkdirs() }
        val file = File.createTempFile("dylan-qr-", ".png", folder)
        file.outputStream().use { check(qr.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND).setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, friendIdShareText(uid))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "分享我的 ID".tr).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        Toast.makeText(context, "失敗".tr, Toast.LENGTH_SHORT).show()
    }
}

/** 沒有 ID 的人：開一場對話傳邀請連結，或貼上別人傳來的連結。 */
@Composable
private fun InviteLinkDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var paste by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("用邀請連結".tr) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("開一場對話，把連結傳給對方（LINE、簡訊…）；對方裝了大D，點連結就會加入。對話過一次，之後就能用 ID 加好友。".tr,
                    style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
                GhostButton("開新對話，傳邀請連結".tr, { onDismiss(); RemoteTalk.create(context) }, Modifier.fillMaxWidth(), tint = Brand.Cyan)
                OutlinedTextField(paste, { paste = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("或貼上對方傳來的邀請連結".tr) }, shape = RoundedCornerShape(14.dp), colors = brandFieldColors())
            }
        },
        confirmButton = { TextButton({ onDismiss(); RemoteTalk.join(context, paste) }, enabled = paste.trim().startsWith("dylan://talk")) { Text("加入".tr) } },
        dismissButton = { TextButton(onDismiss) { Text("取消".tr) } })
}

// ---------------- 最近：未接來電＋以前的對話 ----------------
@Composable
private fun RecentTab(modifier: Modifier, onReplay: (TalkStore.Talk) -> Unit) {
    val context = LocalContext.current
    val calls by RemoteTalk.calls.collectAsState()
    val contacts by TalkStore.contacts.collectAsState()
    val talks by TalkStore.talks.collectAsState()
    val missed = calls.filter { !it.live }
    val dayFmt = remember { SimpleDateFormat("M/d EEEE", com.example.voiceai.shared.I18n.locale) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.US) }
    LazyColumn(
        modifier.padding(horizontal = 20.dp),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Spacer(Modifier.height(4.dp)) }
        if (missed.isEmpty() && talks.isEmpty()) item {
            EmptyNote("還沒有通話記錄。每次通話的文字和雙方的原聲都存在這支手機，可以回播。".tr)
        }
        if (missed.isNotEmpty()) {
            item { SectionLabel("未接來電".tr) }
            items(missed, key = { "m" + it.room }) { call ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.Surface).border(1.dp, Brand.Outline, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(call.name, 42.dp, photo = { TalkAvatars.file(context, call.base, call.from) })
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(contacts.firstOrNull { it.id == call.from && it.base == call.base }?.let { com.example.wristai.TalkProfile.display(it) } ?: call.name,
                            style = MaterialTheme.typography.titleSmall, color = Brand.Warning)
                        Text("未接 · ".tr + timeFmt.format(Date(call.at)), style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint)
                    }
                    contacts.firstOrNull { it.id == call.from && it.base == call.base }?.let { k ->
                        RoundAction(CALL, null, Brand.Cyan, size = 40.dp, filled = false) { RemoteTalk.dismiss(context, call); RemoteTalk.call(context, k) }
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("✕", color = Brand.TextFaint, modifier = Modifier.clickable { RemoteTalk.dismiss(context, call) }.padding(8.dp))
                }
            }
        }
        val byDay = talks.groupBy { dayFmt.format(Date(it.startedAt)) }
        for ((day, list) in byDay) {
            item(key = "d$day") { SectionLabel(day) }
            items(list, key = { "t" + it.id }) { t ->
                val who = t.partners.joinToString("、") { n -> contacts.firstOrNull { it.name == n }?.let { com.example.wristai.TalkProfile.display(it) } ?: n }
                    .ifBlank { "對話".tr }
                val mins = ((t.endedAt.takeIf { it > 0 } ?: t.lines.lastOrNull()?.at ?: t.startedAt) - t.startedAt).coerceAtLeast(0) / 60_000
                // 撥出去沒接通：紅字「未接通／對方拒接」，點了回撥
                val failed = t.outcome != null && t.lines.isEmpty()
                val callBack = contacts.firstOrNull { it.name == t.partners.firstOrNull() }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.Surface).border(1.dp, Brand.Outline, RoundedCornerShape(16.dp))
                    .clickable { if (failed) callBack?.let { RemoteTalk.call(context, it) } else onReplay(t) }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    // 以前的對話：照名字找好友的頭貼
                    val k = contacts.firstOrNull { it.name == t.partners.firstOrNull() }
                    Avatar(who, 42.dp, photo = { k?.let { TalkAvatars.file(context, it.base, it.id) } })
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(who, style = MaterialTheme.typography.titleSmall, color = Brand.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (failed) Text(timeFmt.format(Date(t.startedAt)) + " · " + (if (t.outcome == "declined") "對方拒接".tr else "未接通".tr),
                            style = MaterialTheme.typography.labelSmall, color = Brand.Warning)
                        else Text(timeFmt.format(Date(t.startedAt)) + " · " + "{0} 句".trf(t.lines.size) + (if (mins > 0) " · " + "{0} 分鐘".trf(mins) else ""),
                            style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint)
                        t.lines.lastOrNull { !it.mine }?.let { l ->
                            Text(l.translated ?: l.text, style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (failed) RoundAction(CALL, null, Brand.Cyan, size = 40.dp, filled = false) { callBack?.let { RemoteTalk.call(context, it) } }
                    else Text("▶", fontSize = 18.sp, color = Brand.Cyan)
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// ---------------- 我的：ID、名字、語言、播放 ----------------
@Composable
private fun MeTab(modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val myUid by TalkFriends.myUid.collectAsState()
    var showIdQr by rememberSaveable { mutableStateOf(false) }
    if (showIdQr) myUid?.let { uid -> FriendQrDialog(uid) { showIdQr = false } }
    val prefs = remember { context.getSharedPreferences("wristai_settings", 0) }
    var name by remember { mutableStateOf(myName(context)) }
    var busy by remember { mutableStateOf(false) }
    var orig by remember { mutableStateOf(RemoteTalk.playOriginal(context)) }
    var speak by remember { mutableStateOf(RemoteTalk.speakTranslation(context)) }
    var avatarMenu by remember { mutableStateOf(false) }
    fun saveAvatar(bytes: ByteArray?) {
        scope.launch {
            val err = TalkAvatars.setMine(context, bytes)
            Toast.makeText(context, err ?: (if (bytes == null) "已移除頭貼".tr else "頭貼已更新".tr), Toast.LENGTH_SHORT).show()
        }
    }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { TalkAvatars.square(context, uri) }
            if (bytes == null) Toast.makeText(context, "讀不到照片".tr, Toast.LENGTH_SHORT).show() else saveAvatar(bytes)
        }
    }
    if (avatarMenu) AlertDialog(onDismissRequest = { avatarMenu = false },
        title = { Text("頭貼".tr) },
        text = { Text("選一張照片，會裁成圓形；好友的清單和來電畫面都看得到。".tr, color = Brand.TextMuted) },
        confirmButton = {
            TextButton({
                avatarMenu = false
                picker.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { Text("選照片".tr) }
        },
        dismissButton = { if (TalkAvatars.mine(context) != null) TextButton({ avatarMenu = false; saveAvatar(null) }) { Text("移除頭貼".tr, color = Brand.Warning) } })
    LazyColumn(
        modifier.padding(horizontal = 20.dp),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Spacer(Modifier.height(4.dp)) }
        item {
            GlassCard(highlight = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 頭貼：點了換照片 / 移除（朋友的好友清單、來電畫面都看得到）
                    Box(Modifier.clickable { avatarMenu = true }) {
                        Avatar(name, 64.dp, photo = { TalkAvatars.mine(context) })
                        Box(Modifier.align(Alignment.BottomEnd).size(22.dp).clip(CircleShape).background(Brand.Cyan), contentAlignment = Alignment.Center) {
                            Text("✎", fontSize = 12.sp, color = Brand.Bg)
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.titleLarge, color = Brand.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("說 {0}".trf(langName(Settings.translateSource(context))), style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("我的 ID".tr, style = MaterialTheme.typography.labelMedium, color = Brand.TextMuted)
                val uid = myUid
                Row(
                    modifier = if (uid == null) Modifier else Modifier.clickable { showIdQr = true },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(uid ?: "—", style = MaterialTheme.typography.displaySmall, color = Brand.Text,
                        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                    if (uid != null) FriendQrThumbnail(uid)
                }
                Spacer(Modifier.height(10.dp))
                if (uid != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("分享".tr, { shareId(context, uid) }, Modifier.weight(1f), tint = Brand.Cyan)
                    GhostButton("複製".tr, {
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("id", uid))
                        Toast.makeText(context, "已複製".tr, Toast.LENGTH_SHORT).show()
                    }, Modifier.weight(1f))
                } else GhostButton(if (busy) "…" else "取得我的 ID".tr, {
                    if (!busy) {
                        busy = true
                        scope.launch {
                            runCatching { TalkFriends.register(context, name.trim(), Settings.translateSource(context)) }
                                .onFailure { Toast.makeText(context, it.message ?: "失敗".tr, Toast.LENGTH_LONG).show() }
                            busy = false
                        }
                    }
                }, Modifier.fillMaxWidth(), tint = Brand.Cyan)
                Text("朋友輸入這個 ID 就能加你；你接受後才能互相撥打。".tr, style = MaterialTheme.typography.bodySmall, color = Brand.TextFaint,
                    modifier = Modifier.padding(top = 8.dp))
            }
        }
        item {
            GlassCard {
                OutlinedTextField(name, { name = it.take(30); prefs.edit().putString("talk_name", it.trim().take(30).ifBlank { android.os.Build.MODEL.take(20) }).apply() },
                    Modifier.fillMaxWidth(), singleLine = true, label = { Text("你的名字（對方會看到）".tr) },
                    shape = RoundedCornerShape(14.dp), colors = brandFieldColors())
                Spacer(Modifier.height(8.dp))
                // 我說的語言：點了換（跟「翻譯 → 說的」是同一個設定）
                var lang by remember { mutableStateOf(Settings.translateSource(context)) }
                var picking by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.SurfaceHigh).clickable { picking = true }
                    .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("我說的語言".tr, style = MaterialTheme.typography.labelMedium, color = Brand.TextMuted)
                        Text(TranslateLangs.name(lang) + "（" + TranslateLangs.regionName(lang) + "）", style = MaterialTheme.typography.titleMedium, color = Brand.Text)
                    }
                    Text("更改 ▾".tr, style = MaterialTheme.typography.labelLarge, color = Brand.Cyan)
                }
                Text("對方說的話也會翻成這個語言；通話中點上方的語言也可以換。".tr, style = MaterialTheme.typography.bodySmall, color = Brand.TextFaint,
                    modifier = Modifier.padding(top = 6.dp))
                if (picking) TranslateLangSheet(source = true, current = lang, onDismiss = { picking = false }) { code ->
                    picking = false; lang = code; RemoteTalk.setMyLanguage(context, code)
                }
            }
        }
        item { MyProfileCard() }
        item {
            GlassCard {
                TalkSoundPicker(com.example.wristai.TalkSound.CALL, "來電鈴聲".tr)
                TalkSoundPicker(com.example.wristai.TalkSound.CHAT, "訊息通知音".tr)
                var autoReceive by remember { mutableStateOf(com.example.wristai.TalkMessageNotice.autoReceive(context)) }
                ToggleRow("自動接收完整照片".tr, "兩種模式都會通知。關閉時先看縮圖，由你決定是否下載。".tr, autoReceive) {
                    autoReceive = it
                    com.example.wristai.TalkMessageNotice.setAutoReceive(context, it)
                }
                // 使用者 2026-12-08：上線狀態可以選擇不顯示
                var hidden by remember { mutableStateOf(RemoteTalk.hidePresence(context)) }
                ToggleRow("不顯示我的上線狀態".tr, "朋友看到你一律「不在線上」，也看不到最後上線時間；來電、訊息照常收得到。".tr, hidden) {
                    hidden = it
                    RemoteTalk.setHidePresence(context, it)
                }
            }
        }
        item {
            GlassCard {
                Text("通話時".tr, style = MaterialTheme.typography.titleSmall, color = Brand.Text)
                Spacer(Modifier.height(6.dp))
                ToggleRow("先播對方的原聲".tr, "聽得到語氣，再聽翻譯".tr, orig) { orig = it; RemoteTalk.setPlayOriginal(context, it) }
                ToggleRow("唸出翻譯".tr, "關掉就只看字幕".tr, speak) { speak = it; RemoteTalk.setSpeakTranslation(context, it) }
            }
        }
        item {
            Text("文字和原聲經過你的大D的主機轉送，主機不存對話內容；對話記錄只存在你的手機。建議戴有麥克風的耳機。".tr,
                style = MaterialTheme.typography.bodySmall, color = Brand.TextFaint)
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ToggleRow(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Brand.Text)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint)
        }
        Switch(on, onChange, colors = SwitchDefaults.colors(checkedThumbColor = Brand.Bg, checkedTrackColor = Brand.Cyan, uncheckedTrackColor = Brand.SurfaceHigh))
    }
}

// ---------------- 來電 ----------------
@Composable
private fun IncomingCall(call: RemoteTalk.Call) {
    val context = LocalContext.current
    // 來電鈴聲＋震動（照系統的靜音 / 震動模式）；畫面離開就停
    DisposableEffect(call.room) { com.example.wristai.TalkRing.startRinging(context); onDispose { com.example.wristai.TalkRing.stop() } }
    val t = rememberInfiniteTransition(label = "ring")
    val pulse by t.animateFloat(1f, 1.15f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "pulse")
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(0.6f))
        Text(call.gname?.let { "群組：{0}".trf(it) } ?: "遠距對話來電".tr, style = MaterialTheme.typography.labelLarge, color = Brand.Cyan)
        Spacer(Modifier.height(28.dp))
        Box(Modifier.scale(pulse)) { Avatar(call.name, 120.dp, photo = { TalkAvatars.file(context, call.base, call.from) }) }
        Spacer(Modifier.height(24.dp))
        Text(TalkStore.contacts.value.firstOrNull { it.id == call.from && it.base == call.base }?.let { com.example.wristai.TalkProfile.display(it) } ?: call.name,
            style = MaterialTheme.typography.headlineMedium, color = Brand.Text)
        Spacer(Modifier.height(6.dp))
        Text(langName(call.lang) + "  ⇄  " + langName(Settings.translateSource(context)), style = MaterialTheme.typography.bodyLarge, color = Brand.TextMuted)
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RoundAction(HANG_UP, "拒接".tr, Brand.Error, size = 72.dp) { RemoteTalk.dismiss(context, call, decline = true) }
            RoundAction(CALL, "接聽".tr, Brand.Success, size = 72.dp) { RemoteTalk.answer(context, call) }
        }
        Spacer(Modifier.height(32.dp))
    }
}

// ---------------- 通話中 ----------------
@Composable
private fun CallScreen(onMinimize: () -> Unit) {
    val context = LocalContext.current
    val s by RemoteTalk.state.collectAsState()
    val live by LiveCaptions.state.collectAsState()
    val others = s.members.filter { it.id != s.me }
    val allContacts by TalkStore.contacts.collectAsState()
    val aliases by com.example.wristai.TalkProfile.aliases.collectAsState()
    val partner = others.joinToString("、") { m ->
        aliases.let { allContacts.firstOrNull { it.id == m.contact }?.let { com.example.wristai.TalkProfile.display(it) } } ?: m.name
    }.ifBlank { s.calling.orEmpty() }
    var showCard by remember { mutableStateOf(false) }
    // 計時：對方進來才開始
    var since by remember { mutableLongStateOf(0L) }
    LaunchedEffect(others.isNotEmpty()) { if (others.isNotEmpty() && since == 0L) since = System.currentTimeMillis() }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val sec = if (since == 0L) 0 else ((now - since) / 1000).toInt()
    var orig by remember { mutableStateOf(RemoteTalk.playOriginal(context)) }
    var myLang by remember { mutableStateOf(Settings.translateSource(context)) }
    var picking by remember { mutableStateOf(false) }
    // 撥出去、對方還沒接：回鈴音
    val dialing = others.isEmpty() && s.calling != null
    DisposableEffect(dialing) {
        if (dialing) com.example.wristai.TalkRing.startRingback()
        onDispose { com.example.wristai.TalkRing.stop() }
    }
    if (picking) TranslateLangSheet(source = true, current = myLang, onDismiss = { picking = false }) { code ->
        picking = false; myLang = code; RemoteTalk.setMyLanguage(context, code)
    }

    Column(Modifier.fillMaxSize()) {
        // ---------- 上方：對方 ----------
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconCircle(Icons.AutoMirrored.Filled.ArrowBack, "返回".tr, onMinimize)
            Spacer(Modifier.width(12.dp))
            val contacts by TalkStore.contacts.collectAsState()
            val pk = others.firstOrNull()?.contact?.let { id -> contacts.firstOrNull { it.id == id } }
                ?: contacts.firstOrNull { it.name == partner }
            Box(Modifier.clickable(enabled = pk != null) { showCard = true }) {
                Avatar(partner.ifBlank { "?" }, 44.dp, online = others.isNotEmpty(), photo = { pk?.let { TalkAvatars.file(context, it.base, it.id) } })
            }
            // 通話中點對方頭貼：看名片、改暱稱（不能撥打 / 移除）
            if (showCard && pk != null) FriendProfileSheet(pk, online = true, pending = false,
                avatar = { size -> Avatar(partner, size.dp, true, photo = { TalkAvatars.file(context, pk.base, pk.id) }) },
                onCall = null, onRemove = null, onDismiss = { showCard = false })
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(partner.ifBlank { "等對方加入…".tr }, style = MaterialTheme.typography.titleMedium, color = Brand.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(when {
                    others.isEmpty() && s.calling != null -> "呼叫中…".tr
                    others.isEmpty() -> "等對方加入…".tr
                    else -> "%02d:%02d".format(sec / 60, sec % 60) + " · " + (others.firstOrNull()?.let { langName(it.lang) } ?: "") +
                        " · " + (if (s.direct) "直連".tr else "經主機".tr)
                }, style = MaterialTheme.typography.labelMedium, color = if (others.isEmpty()) Brand.Warning else Brand.Success)
            }
            // 我說的語言：點了換（通話中也可以）
            Column(Modifier.clip(RoundedCornerShape(12.dp)).background(Brand.SurfaceHigh).border(1.dp, Brand.Outline, RoundedCornerShape(12.dp))
                .clickable { picking = true }.padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.End) {
                Text("我說".tr, style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint)
                Text(langName(myLang) + " ▾", style = MaterialTheme.typography.labelLarge, color = Brand.Cyan)
            }
        }
        s.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Brand.Warning, modifier = Modifier.padding(horizontal = 20.dp)) }
        // 邀請連結（自己開的房、還沒人進來）
        val link = s.link
        if (link != null && others.isEmpty()) {
            GlassCard(Modifier.padding(horizontal = 20.dp)) {
                Text("把邀請連結傳給對方（LINE、簡訊…）。對方要先裝大D，點連結就會加入。".tr, style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("傳送邀請".tr, {
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, "大D 遠距對話邀請：".tr + link), "傳送邀請".tr).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }, Modifier.weight(1f), tint = Brand.Cyan)
                    GhostButton("複製".tr, {
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("talk", link))
                        Toast.makeText(context, "已複製".tr, Toast.LENGTH_SHORT).show()
                    }, Modifier.weight(1f))
                }
            }
        }
        // 一般電話打進來，這通被保留了：點一下繼續
        if (s.held) Row(Modifier.fillMaxWidth().background(Brand.Warning.copy(alpha = 0.18f)).clickable { RemoteTalk.resume() }
            .padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("通話保留中（一般電話）".tr, style = MaterialTheme.typography.labelLarge, color = Brand.Text, modifier = Modifier.weight(1f))
            Text("點這裡繼續".tr + " →", style = MaterialTheme.typography.labelLarge, color = Brand.Warning)
        }
        // ---------- 中間：對話 ----------
        val list = rememberLazyListState()
        LaunchedEffect(s.lines.size, s.lines.lastOrNull()?.translated, s.lines.lastOrNull()?.original) {
            if (s.lines.isNotEmpty()) list.animateScrollToItem(s.lines.size)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (s.lines.none { it.system == null }) Text(
                if (others.isEmpty()) "對方接聽後就可以開始對講。".tr else "對講模式：按住下面的按鈕發話，放開換對方；對方的話會翻成你的語言。".tr,
                style = MaterialTheme.typography.bodyMedium, color = Brand.TextFaint, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(32.dp))
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), state = list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Spacer(Modifier.height(8.dp)) }
                items(s.lines, key = { it.key }) { l -> TalkBubble(l.mine, l.name, l.original, l.translated, l.final, l.system) }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }
        // ---------- 打字、貼圖（也可以不用說話） ----------
        var typed by remember { mutableStateOf("") }
        var showStickers by remember { mutableStateOf(false) }
        if (showStickers) androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Fixed(8),
            Modifier.fillMaxWidth().heightIn(max = 160.dp).padding(horizontal = 12.dp)) {
            items(TalkGroups.STICKERS.size) { i ->
                val e = TalkGroups.STICKERS[i]
                Text(e, fontSize = 28.sp, textAlign = TextAlign.Center, modifier = Modifier.clip(RoundedCornerShape(10.dp))
                    .clickable { RemoteTalk.sendTyped(context, e); showStickers = false }.padding(6.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("☺", fontSize = 24.sp, color = if (showStickers) Brand.Cyan else Brand.TextMuted,
                modifier = Modifier.clip(CircleShape).clickable { showStickers = !showStickers }.padding(8.dp))
            androidx.compose.material3.OutlinedTextField(typed, { typed = it.take(500) }, Modifier.weight(1f),
                placeholder = { Text("打字…".tr, color = Brand.TextFaint) }, maxLines = 3, shape = RoundedCornerShape(20.dp), colors = brandFieldColors())
            Spacer(Modifier.width(6.dp))
            Text("送出".tr, color = if (typed.isNotBlank()) Brand.Cyan else Brand.TextFaint, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable(enabled = typed.isNotBlank()) {
                    RemoteTalk.sendTyped(context, typed); typed = ""
                }.padding(horizontal = 12.dp, vertical = 10.dp))
        }
        // ---------- 收音模式：對講（按住發話）｜即時（一直聽，測試版） ----------
        var liveMode by remember { mutableStateOf(RemoteTalk.liveMode(context)) }
        val fallback by RemoteTalk.liveFallback.collectAsState()
        LaunchedEffect(fallback) { if (fallback != null) liveMode = false }
        Row(Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 4.dp)) {
            Segmented(listOf("對講".tr, "即時（測試版）".tr), if (liveMode) 1 else 0) { i ->
                val live = i == 1
                if (live != liveMode) { liveMode = live; RemoteTalk.setLiveMode(context, live) }
            }
        }
        fallback?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Brand.Warning, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) }
        if (LiveCaptions.usesInput(LiveCaptions.Input.REMOTE_TALK)) {
            (live.error ?: live.status)?.let {
                Text(it, style = MaterialTheme.typography.labelMedium,
                    color = if (live.error != null) Brand.Warning else Brand.TextMuted,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
            }
        }
        // ---------- 下方：原聲｜麥克風｜掛斷 ----------
        // 音量條：按住時看得到收音大小（太小聲、太遠、被遮住一看就知道）
        val level by com.example.wristai.TalkAudio.Mic.level.collectAsState()
        val shown by androidx.compose.animation.core.animateFloatAsState(if (live.running) level else 0f, label = "micLevel")
        Box(Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 6.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Brand.SurfaceHigh)) {
            Box(Modifier.fillMaxWidth(shown).fillMaxHeight().clip(RoundedCornerShape(4.dp))
                .background(when { shown > 0.85f -> Brand.Warning; shown > 0.25f -> Brand.Success; else -> Brand.Cyan }))
        }
        // 對講機的狀態：我發話中／對方發話中（還在說或正在播）／待命
        val incoming = !live.running && (com.example.wristai.TalkAudio.Player.busy || s.lines.lastOrNull()?.let { !it.mine && !it.final && it.system == null } == true)
        Text(when {
                liveMode && live.running -> "即時對話中：直接說，停頓就送出".tr
                liveMode -> if (incoming) "對方發話中…".tr else "點下面的按鈕開始即時對話".tr
                live.running -> "發話中…放開結束".tr; incoming -> "對方發話中…".tr; else -> "按住按鈕發話".tr },
            style = MaterialTheme.typography.labelMedium,
            color = when { live.running -> Brand.Success; incoming -> Brand.Cyan; else -> Brand.TextFaint }, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { AudioRouteButton() }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
            // 原聲：外框樣式的開關（不要跟紅色的掛斷混在一起）
            RoundAction("♪", if (orig) "原聲 開".tr else "原聲 關".tr, if (orig) Brand.Cyan else Brand.TextFaint, size = 56.dp, filled = false) {
                orig = !orig; RemoteTalk.setPlayOriginal(context, orig)
            }
            // 對講：按住發話、放開結束（PTT）；即時：點一下開始、再點一下停
            if (liveMode) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(84.dp).clip(CircleShape).background(if (live.running) Brand.Success else Brand.Cyan)
                    .clickable { RemoteTalk.toggleLive(context) }, contentAlignment = Alignment.Center) {
                    if (live.running) Text("■", fontSize = 30.sp, color = Brand.Bg) else MicGlyph(Brand.Bg, 40.dp)
                }
                Spacer(Modifier.height(6.dp))
                Text(if (live.running) "停止".tr else "開始即時".tr, style = MaterialTheme.typography.labelMedium,
                    color = if (live.running) Brand.Success else Brand.TextMuted)
            }
            else PushToTalk(live.running, onDown = { RemoteTalk.pttDown(context) }, onUp = { RemoteTalk.pttUp(context) })
            RoundAction(HANG_UP, "掛斷".tr, Brand.Error, size = 56.dp) { RemoteTalk.leave() }
        }
    }
}

/** 對講機的發話鍵（PTT）：按住發話（收音），放開結束（送出）。 */
@Composable
private fun PushToTalk(listening: Boolean, onDown: () -> Unit, onUp: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val on = pressed || listening
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(if (on) Brand.Success else Brand.Cyan)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    pressed = true; onDown()
                    tryAwaitRelease()
                    pressed = false; onUp()
                })
            }, contentAlignment = Alignment.Center) {
            MicGlyph(Brand.Bg, 40.dp)
        }
        Spacer(Modifier.height(6.dp))
        Text(if (on) "放開結束".tr else "按住發話".tr, style = MaterialTheme.typography.labelMedium, color = if (on) Brand.Success else Brand.TextMuted)
    }
}

@Composable
private fun TalkBubble(mine: Boolean, name: String, original: String, translated: String?, final: Boolean, system: String? = null, onPlay: (() -> Unit)? = null) {
    if (system != null) {
        Text(system, style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        return
    }
    // 只有 emoji 的一句（貼圖）：放大、不要泡泡
    if (RemoteTalk.isSticker(original)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            if (!mine && name.isNotBlank()) Text(name, style = MaterialTheme.typography.labelSmall, color = avatarColor(name))
            Text(original.trim(), fontSize = 52.sp)
        }
        return
    }
    val shape = if (mine) RoundedCornerShape(18.dp, 4.dp, 18.dp, 18.dp) else RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp)
    // 留出另一側的空間，窄螢幕上的長字幕也看得出是哪一方發話。
    val gutter = 48.dp
    Box(
        Modifier.fillMaxWidth().padding(start = if (mine) gutter else 0.dp, end = if (mine) 0.dp else gutter),
        contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Column(Modifier.widthIn(max = 320.dp).clip(shape).background(if (mine) Brand.Cyan.copy(alpha = 0.16f) else Brand.SurfaceHigh)
            .then(if (onPlay != null) Modifier.clickable(onClick = onPlay) else Modifier).padding(12.dp)) {
            if (!mine && name.isNotBlank()) Text(name, style = MaterialTheme.typography.labelSmall, color = avatarColor(name))
            // 兩邊說同一種語言：翻譯跟原文一樣，只顯示一次
            val same = translated != null && translated.trim().equals(original.trim(), ignoreCase = true)
            if (mine) {
                Text(original, style = MaterialTheme.typography.bodyLarge, color = Brand.Text, fontStyle = if (final) FontStyle.Normal else FontStyle.Italic)
                if (!same) translated?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted) }
            } else {
                Text(translated ?: "…", style = MaterialTheme.typography.titleMedium, color = Brand.Text, fontStyle = if (final) FontStyle.Normal else FontStyle.Italic)
                if (!same) Text(original, style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
            }
            if (onPlay != null) Text("▶ " + "播放這句".tr, style = MaterialTheme.typography.labelSmall, color = Brand.Cyan)
        }
    }
}

// ---------------- 回播 ----------------
@Composable
private fun TalkReplay(t: TalkStore.Talk, onBack: () -> Unit) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TopBar(t.partners.joinToString("、").ifBlank { "對話".tr }, onBack)
        Text(SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()).format(Date(t.startedAt)) + " · " + "{0} 句".trf(t.lines.size),
            style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint, modifier = Modifier.padding(horizontal = 20.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("▶ " + "全部播放".tr, { RemoteTalk.replay(context, t) }, Modifier.weight(1f), tint = Brand.Cyan)
            GhostButton("■ " + "停止".tr, { RemoteTalk.stopReplay() }, Modifier.weight(1f))
            GhostButton("刪除".tr, { confirm = true }, tint = Brand.Warning)
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(t.lines) { l ->
                TalkBubble(l.mine, l.name, l.text, l.translated, true, onPlay = if (l.audio != null || (!l.mine && l.translated != null)) ({ RemoteTalk.replayLine(context, t, l) }) else null)
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("刪除這次對話？".tr) },
        text = { Text("文字和雙方的原聲都會從這支手機刪除。".tr) },
        confirmButton = { TextButton({ confirm = false; RemoteTalk.stopReplay(); TalkStore.delete(context, t.id); onBack() }) { Text("刪除".tr, color = Brand.Warning) } },
        dismissButton = { TextButton({ confirm = false }) { Text("取消".tr) } })
}

/** 主頁右上的電話圖示：有來電、未接或好友邀請時加紅色數字。 */
@Composable
fun TalkEntryButton(onClick: () -> Unit) {
    val calls by RemoteTalk.calls.collectAsState()
    val requests by TalkFriends.requests.collectAsState()
    val badge = calls.size + requests.size
    Box {
        Box(Modifier.size(44.dp).clip(CircleShape).background(Brand.Surface).border(1.dp, Brand.Outline, CircleShape).clickable(onClick = onClick),
            contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(Icons.Filled.Call, "遠距對話".tr, tint = Brand.Cyan, modifier = Modifier.size(20.dp))
        }
        if (badge > 0) Box(Modifier.align(Alignment.TopEnd).size(18.dp).clip(CircleShape).background(Brand.Error), contentAlignment = Alignment.Center) {
            Text("$badge", color = Color.White, fontSize = 10.sp)
        }
    }
}
