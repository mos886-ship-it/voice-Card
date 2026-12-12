package com.example.wristai.ui

import kotlinx.coroutines.flow.first
import com.example.voiceai.talkcore.ChatFormat
import com.example.voiceai.talkcore.TalkGroup
import com.example.voiceai.talkcore.TalkText
import com.example.voiceai.talkcore.TalkMember
import com.example.voiceai.talkcore.TalkMsg

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.ChatMessageOutbox
import com.example.wristai.RemoteTalk
import com.example.wristai.TalkGroups
import com.example.wristai.TalkMessageNotice
import com.example.wristai.TalkProfile
import com.example.wristai.TalkStore
import com.example.wristai.ui.theme.Brand
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 「聊天」分頁（像通訊軟體的聊天清單）：一對一和群組都在這裡，照最後一則的時間排；每列頭貼、名字、最後一則（翻好的）、時間、未讀數。
 * 上面是群組邀請卡；下面「＋ 建立群組」。點了打開聊天室（[TalkGroups.chat]，對話頁整頁顯示）。
 */
@Composable
fun ChatsTab(modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val groups by TalkGroups.groups.collectAsState()
    val all by TalkGroups.msgs.collectAsState()
    val invites by TalkGroups.invites.collectAsState()
    val latest by TalkGroups.latest.collectAsState()
    val read by TalkGroups.read.collectAsState()
    val contacts by TalkStore.contacts.collectAsState()
    var creating by remember { mutableStateOf(false) }
    val inviteListState = rememberLazyListState()
    val focusInvite = TalkMessageNotice.focusGroupInvite.value
    LaunchedEffect(invites, focusInvite) {
        if (focusInvite != null) {
            val index = invites.indexOfFirst { "${it.base}|${it.id}" == focusInvite }
            if (index >= 0) {
                inviteListState.scrollToItem(index)
                TalkMessageNotice.focusGroupInvite.value = null
            }
        }
    }
    // 進來先重拿清單、讀手機上的記錄；之後主機有新的就把沒打開的聊天室也拉下來（清單才看得到最後一則）
    LaunchedEffect(Unit) { TalkGroups.refresh(context); TalkGroups.sync(context) }
    LaunchedEffect(latest) { TalkGroups.sync(context) }
    fun open(k: String) { TalkGroups.chat.value = k }
    // 置頂、關閉通知（長按聊天；只存在這支手機）
    val pinned by TalkGroups.pinned(context).collectAsState()
    val muted by TalkGroups.muted(context).collectAsState()
    val sorted = remember(groups, all, pinned) {
        ChatFormat.sorted(groups, pinned.orEmpty()) { g -> all[TalkGroups.key(g)]?.lastOrNull()?.at }
    }

    Box(modifier) {
        LazyColumn(Modifier.fillMaxSize(), state = inviteListState, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 96.dp)) {
            // 給我的群組邀請：接受才加入
            items(invites, key = { "inv" + it.base + it.id }) { inv ->
                var busy by remember { mutableStateOf(false) }
                Box(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                    GlassCard(highlight = true, contentPadding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val from = TalkStore.contacts.value.firstOrNull { it.id == inv.from && it.base == inv.base }?.let { TalkProfile.display(it) } ?: inv.fromName
                            Avatar(from, 44.dp, photo = { com.example.wristai.TalkAvatars.file(context, inv.base, inv.from) })
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("{0} 邀請你加入「{1}」".trf(from, inv.name), style = MaterialTheme.typography.titleSmall, color = Brand.Text)
                                if (inv.members.isNotEmpty()) Text("成員：".tr + inv.members.joinToString("、"),
                                    style = MaterialTheme.typography.labelSmall, color = Brand.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            fun answer(ok: Boolean) {
                                busy = true
                                scope.launch {
                                    runCatching { TalkGroups.answer(context, inv, ok) }
                                        .onFailure { Toast.makeText(context, it.message ?: "失敗".tr, Toast.LENGTH_LONG).show() }
                                    busy = false
                                }
                            }
                            GhostButton("加入".tr, { if (!busy) answer(true) }, Modifier.weight(1f), tint = Brand.Success)
                            GhostButton("拒絕".tr, { if (!busy) answer(false) }, Modifier.weight(1f), tint = Brand.Warning)
                        }
                    }
                }
            }
            if (sorted.isEmpty() && invites.isEmpty()) item {
                Box(Modifier.padding(20.dp)) {
                    GlassCard {
                        Text("還沒有聊天".tr, style = MaterialTheme.typography.titleMedium, color = Brand.Text)
                        Spacer(Modifier.height(4.dp))
                        Text("在「好友」點好友的聊天鈕開始一對一聊天，或建立群組（最多 6 人）。別人打的字會翻成你的語言。".tr,
                            style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
                    }
                }
            }
            items(sorted, key = { TalkGroups.key(it) }) { g ->
                val k = TalkGroups.key(g)
                val me = remember(g.base) { TalkGroups.myId(context, g.base) }
                val unread = ChatFormat.unread(g, latest[k], read[k])
                val hidden = ChatMessageOutbox.hidden(context, k, me)
                val last = all[k]?.lastOrNull { "text:${it.seq}" !in hidden }
                val peer = if (g.dm) g.members.firstOrNull { it.id != me } else null
                val peerContact = peer?.let { m -> contacts.firstOrNull { it.id == m.id && it.base == g.base } }
                val title = if (g.dm) peerContact?.let { TalkProfile.display(it) } ?: peer?.name.orEmpty() else g.name
                var rowMenu by remember { mutableStateOf(false) }
                val isPinned = k in pinned.orEmpty()
                val isMuted = k in muted.orEmpty()
                Box {
                DropdownMenu(rowMenu, { rowMenu = false }) {
                    DropdownMenuItem({ Text((if (isPinned) "取消置頂" else "置頂").tr) }, { rowMenu = false; TalkGroups.togglePin(context, k) })
                    DropdownMenuItem({ Text((if (isMuted) "開啟通知" else "關閉通知").tr) }, { rowMenu = false; TalkGroups.toggleMute(context, k) })
                }
                Row(Modifier.fillMaxWidth().combinedClickable(onClick = { open(k) }, onLongClick = { rowMenu = true }, onLongClickLabel = "置頂、關閉通知".tr)
                    .background(if (isPinned) Brand.SurfaceHigh.copy(alpha = 0.5f) else Color.Transparent)
                    .padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (g.dm) Avatar(title, 52.dp, photo = { peer?.let { com.example.wristai.TalkAvatars.file(context, g.base, it.id) } })
                    else GroupAvatar(g, 52)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(title, style = MaterialTheme.typography.titleMedium, color = Brand.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false))
                            if (!g.dm) Text(" (${g.members.size})", style = MaterialTheme.typography.titleSmall, color = Brand.TextFaint)
                            if (isPinned) Text(" 📌", fontSize = 13.sp, modifier = Modifier.semantics { contentDescription = "已置頂".tr })
                            if (isMuted) Text(" 🔕", fontSize = 13.sp, modifier = Modifier.semantics { contentDescription = "已關閉通知".tr })
                        }
                        Text(last?.let { chatFormat.preview(g, it, me) } ?: if (g.dm) "開始聊天".tr else "{0} 人".trf(g.members.size),
                            style = MaterialTheme.typography.bodyMedium, color = if (unread > 0) Brand.Text else Brand.TextMuted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        last?.let { Text(chatFormat.listTime(it.at, System.currentTimeMillis()), style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint) }
                        Spacer(Modifier.height(4.dp))
                        if (unread > 0) Box(Modifier.heightIn(min = 22.dp).widthIn(min = 22.dp).clip(RoundedCornerShape(11.dp))
                            .background(if (isMuted) Brand.TextFaint else Brand.Error)
                            .padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                            Text(if (unread > 99) "99+" else "$unread", color = Color.White, fontSize = 11.sp)
                        } else Spacer(Modifier.height(22.dp))
                    }
                }
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brand.Bg.copy(alpha = 0.92f)).padding(horizontal = 20.dp, vertical = 14.dp)) {
            GradientButton("＋ " + "建立群組".tr, { creating = true }, Modifier.fillMaxWidth())
        }
    }
    if (creating) PickFriendsDialog(title = "建立群組".tr, base = null, exclude = emptySet(), withName = true, onDismiss = { creating = false }) { base, name, ids ->
        val gr = TalkGroups.create(context, base, name.ifBlank { "群組".tr }, ids)
        creating = false; open(TalkGroups.key(gr))
    }
}

/**
 * 聊天清單、聊天室的字（預覽、系統訊息、時間、日期分隔、暱稱）：共用程式庫 talkcore 的 [ChatFormat]，iOS 也用同一份。
 * 這裡只接上 Android 的翻譯表、好友暱稱。
 */
internal val chatFormat = ChatFormat(
    text = TalkText { key, args -> if (args.isEmpty()) key.tr else key.trf(*args) },
    nickname = { base, id -> TalkProfile.alias(base, id) ?: TalkStore.contacts.value.firstOrNull { it.id == id && it.base == base }?.name },
)

private fun memberName(g: TalkGroup, m: TalkMember, me: String? = null): String = chatFormat.memberName(g, m, me)

@Composable
private fun GroupAvatar(g: TalkGroup, size: Int) {
    val c = listOf(Brand.Cyan, Brand.Violet, Brand.Success, Brand.Warning)[(g.id.hashCode() and 0x7fffffff) % 4]
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size / 3).dp)).background(c.copy(alpha = 0.18f)).border(1.dp, c.copy(alpha = 0.5f), RoundedCornerShape((size / 3).dp)),
        contentAlignment = Alignment.Center) {
        Text(g.name.trim().take(1).ifBlank { "#" }, color = c, fontSize = (size * 0.42f).sp)
    }
}

/** 選好友（建立群組、加人）：同一台主機上的好友；[withName] 時多一格群組名稱。 */
@Composable
private fun PickFriendsDialog(title: String, base: String?, exclude: Set<String>, withName: Boolean, onDismiss: () -> Unit,
                              onDone: suspend (base: String, name: String, ids: List<String>) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val contacts by TalkStore.contacts.collectAsState()
    val pending by com.example.wristai.TalkFriends.pending.collectAsState()
    val pickable = contacts.filter { (base == null || it.base == base) && it.id !in exclude && "${it.id}@${it.base}" !in pending }
    val picked = remember { mutableStateListOf<TalkStore.Contact>() }
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    // 群組最多 6 人：建立時可以選 5 位；加人時是 6 減掉現有人數
    val max = if (base == null) 5 else (6 - exclude.size).coerceAtLeast(0)
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 460.dp)) {
                if (withName) {
                    OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("群組名稱".tr) },
                        placeholder = { Text("例如：家人、專案小組".tr, color = Brand.TextFaint) }, shape = RoundedCornerShape(14.dp), colors = brandFieldColors())
                    Spacer(Modifier.height(10.dp))
                }
                if (pickable.isEmpty()) Text("還沒有可以加的好友：先在「好友」加好友，對方接受後才能拉進群組。".tr,
                    style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
                else {
                    Text("選好友（最多 {0} 位）".trf(max.coerceAtLeast(1)), style = MaterialTheme.typography.labelMedium, color = Brand.TextMuted)
                    LazyColumn {
                        items(pickable, key = { it.id + it.base }) { k ->
                            val on = k in picked
                            // 群組只能在同一台主機：選了第一位之後，別台主機的好友不能選
                            val ok = on || (picked.size < max && (picked.isEmpty() || picked.first().base == k.base))
                            Row(Modifier.fillMaxWidth().clickable(enabled = ok) { if (on) picked.remove(k) else picked.add(k) }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(on, { if (ok) { if (on) picked.remove(k) else picked.add(k) } }, enabled = ok,
                                    colors = CheckboxDefaults.colors(checkedColor = Brand.Cyan))
                                Text(TalkProfile.display(k), color = if (ok) Brand.Text else Brand.TextFaint)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({
                busy = true
                scope.launch {
                    runCatching { onDone(picked.first().base, name.trim(), picked.map { it.id }) }
                        .onFailure { Toast.makeText(context, it.message ?: "失敗".tr, Toast.LENGTH_LONG).show() }
                    busy = false
                }
            }, enabled = !busy && picked.isNotEmpty()) { Text(if (busy) "…" else if (withName) "建立".tr else "加入".tr) }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消".tr) } })
}

/** 群組聊天室：訊息（別人的字翻成我的語言）、打字、貼圖、位置、群組通話、⋯（改名、加人、退出）。 */
private sealed class ChatTimelineRow(val stableKey: String, val at: Long) {
    class Message(val message: TalkMsg) : ChatTimelineRow("text:${message.seq}", message.at)
    class Pending(val entry: ChatMessageOutbox.Entry) : ChatTimelineRow("pending:${entry.id}", entry.at)
    class Photo(val photo: com.example.wristai.ChatDirectMedia.Photo) : ChatTimelineRow("photo:${photo.file.name}", photo.file.lastModified())
    /** 同一個人一次送好幾張 → 一個相簿泡泡（talkcore PhotoAlbum）。 */
    class Album(val photos: List<com.example.wristai.ChatDirectMedia.Photo>) :
        ChatTimelineRow("album:${photos.first().file.name}", photos.last().file.lastModified())
    class Location(val location: com.example.wristai.ChatDirectMedia.LocationMessage) :
        ChatTimelineRow("location:${location.sender}:${location.id}", location.at)
}

@Composable
internal fun GroupChat(g: TalkGroup, modifier: Modifier, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val all by TalkGroups.msgs.collectAsState()
    val list = all[TalkGroups.key(g)].orEmpty()
    val me = remember(g.base) { TalkGroups.myId(context, g.base) }
    // 一對一聊天：對方是我的好友
    val contacts by TalkStore.contacts.collectAsState()
    val peer = if (g.dm) g.members.firstOrNull { it.id != me }?.let { m -> contacts.firstOrNull { it.id == m.id && it.base == g.base } } else null
    val title = if (g.dm) peer?.let { TalkProfile.display(it) } ?: g.members.firstOrNull { it.id != me }?.name.orEmpty() else g.name
    var text by remember { mutableStateOf("") }
    var stickers by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var showMembers by remember { mutableStateOf(false) }
    var properties by remember { mutableStateOf(false) }
    val permissions = com.example.voiceai.talkcore.GroupPermissions.of(g, me)
    // 加強功能（2026-12-07）：回覆、長按選單、搜尋、語音訊息、照片牆、AI 整理
    var replyTo by remember(g.key) { mutableStateOf<TalkMsg?>(null) }
    var menuFor by remember(g.key) { mutableStateOf<ChatTimelineRow.Message?>(null) }
    var searching by remember(g.key) { mutableStateOf(false) }
    var query by remember(g.key) { mutableStateOf("") }
    var hit by remember(g.key) { mutableStateOf(0) }
    var voiceOpen by remember { mutableStateOf(false) }
    var plusOpen by remember { mutableStateOf(false) }
    var wallOpen by remember { mutableStateOf(false) }
    var wallPhoto by remember { mutableStateOf<com.example.wristai.ChatDirectMedia.Photo?>(null) }
    var summaryOpen by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf<String?>(null) }
    var summaryError by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = searching) { searching = false; query = "" }
    BackHandler(enabled = !searching, onBack = onBack)
    val visible by com.example.wristai.MainActivity.visible.collectAsState()
    val chatKey = TalkGroups.key(g)
    val reads by TalkGroups.read.collectAsState()
    var directMedia by remember(chatKey) { mutableStateOf<com.example.wristai.ChatDirectMedia?>(null) }
    DisposableEffect(chatKey, visible) {
        if (visible) TalkGroups.open(context, g)
        onDispose { if (visible) TalkGroups.close() }
    }
    DisposableEffect(chatKey, visible) {
        val media = if (visible) com.example.wristai.ChatMediaSessions.acquire(context, g) else null
        if (media != null) directMedia = media
        media?.setForeground(true)
        media?.setViewingPhotos(true)
        onDispose {
            if (media != null) {
                media.setForeground(false)
                com.example.wristai.ChatMediaSessions.release(chatKey)
            }
        }
    }
    LaunchedEffect(directMedia, g.members.map { it.id }) {
        directMedia?.updatePeers(g)
    }
    LaunchedEffect(chatKey, reads[chatKey]) {
        reads[chatKey]?.let { com.example.wristai.TalkMessageNotice.onRead(context, chatKey, it) }
    }
    fun toast(m: String) = Toast.makeText(context, m, Toast.LENGTH_LONG).show()
    val outbox = remember(chatKey, me) { me?.let { ChatMessageOutbox.forChat(context, g, it) } }
    val outgoing = outbox?.entries?.collectAsState()?.value.orEmpty()
    val queued = outbox?.queued?.collectAsState()?.value.orEmpty()
    val sending = outbox?.sending?.collectAsState()?.value
    LaunchedEffect(outbox, list) { if (me != null) outbox?.reconcile(list, me) }
    var hidden by remember(chatKey, me) { mutableStateOf(ChatMessageOutbox.hidden(context, chatKey, me)) }
    var confirmation by remember(chatKey) { mutableStateOf<Pair<ChatTimelineRow, Boolean>?>(null) }
    var recalling by remember(chatKey) { mutableStateOf(false) }
    fun send(kind: String, content: String, dur: Int? = null) {
        val re = replyTo?.seq
        replyTo = null
        if (outbox != null) outbox.enqueue(kind, content, re, dur) else toast("傳送失敗".tr)
    }
    fun react(seq: Int, emoji: String) {
        scope.launch { runCatching { TalkGroups.react(context, g, seq, emoji) }.onFailure { toast(it.message ?: "失敗".tr) } }
    }
    fun summarize() {
        summaryOpen = true; summary = null; summaryError = null
        scope.launch {
            runCatching { TalkGroups.summarize(context, g, list, me) }
                .onSuccess { summary = it }.onFailure { summaryError = it.message ?: "失敗".tr }
        }
    }
    val media = directMedia
    val photos = media?.photos?.collectAsState()?.value.orEmpty()
    val locations = media?.locations?.collectAsState()?.value.orEmpty()
    val liveSharing = media?.sharing?.collectAsState()?.value == true
    var showLiveMap by remember(g.key) { mutableStateOf(false) }
    var openedMultiMap by remember(g.key) { mutableStateOf(false) }
    val participantIds = locations.filter { it.live && it.activeUntil > System.currentTimeMillis() }.map { it.sender ?: "self" }.toSet()
    LaunchedEffect(participantIds) {
        if (participantIds.size >= 2 && !openedMultiMap) { openedMultiMap = true; showLiveMap = true }
    }
    val sendingPhotos = media?.sending?.collectAsState()?.value.orEmpty()
    val sendingSpots = media?.sendingSpots?.collectAsState()?.value.orEmpty()
    // 對方正在邀請視訊的人（7 秒內收過 JoinVideo）：對話裡的邀請卡只在邀請還有效時給「加入視訊」
    val videoInvites = media?.video?.invites?.collectAsState()?.value.orEmpty()
    // 從視訊來電通知按「接聽」進來：自動加入（權限照一般流程問）
    val ringJoin by com.example.wristai.VideoInviteRing.pending.collectAsState()
    LaunchedEffect(ringJoin, media?.video) {
        val v = media?.video ?: return@LaunchedEffect
        if (ringJoin != g.key) return@LaunchedEffect
        v.requestJoin()
        // 留到真的加入（最多 25 秒）才清：App 從背景被叫起來時聊天室的直連會重建一次，舊的那個接聽會跟著不見，
        // 新的要再接聽一次（使用者 2026-12-08：按接聽後還要在大D裡再按一次）
        kotlinx.coroutines.withTimeoutOrNull(25_000) { v.local.first { it != null } }
        if (com.example.wristai.VideoInviteRing.pending.value == g.key) com.example.wristai.VideoInviteRing.pending.value = null
    }
    val names = g.members.associate { it.id to it.name }
    val incomingPhotoRecalls = remember(list) {
        list.mapNotNull { event -> event.recalledPhoto?.let { "${event.from}|$it" } }.toSet()
    }
    var rememberedPhotoRecalls by remember(chatKey, me) {
        mutableStateOf(ChatMessageOutbox.photoRecalls(context, chatKey, me))
    }
    LaunchedEffect(chatKey, me, incomingPhotoRecalls) {
        rememberedPhotoRecalls = ChatMessageOutbox.rememberPhotoRecalls(context, chatKey, me, incomingPhotoRecalls)
    }
    fun recalled(photo: com.example.wristai.ChatDirectMedia.Photo): Boolean {
        val key = "${photo.sender ?: me}|${photo.id}"
        return key in incomingPhotoRecalls || key in rememberedPhotoRecalls
    }
    val choiceVersion = TalkMessageNotice.photoChoicesVersion.value
    val pendingOffers = remember(chatKey, photos, choiceVersion, incomingPhotoRecalls, rememberedPhotoRecalls) {
        if (TalkMessageNotice.autoReceive(context)) emptyList() else TalkMessageNotice.manualChoices(context, chatKey)
            .filter { offer -> photos.none { it.sender == offer.sender && it.id == offer.photo } }
            .filter { offer -> "${offer.sender}|${offer.photo}" !in incomingPhotoRecalls &&
                "${offer.sender}|${offer.photo}" !in rememberedPhotoRecalls }
    }
    val openOffer = TalkMessageNotice.pendingPhotoChoice.value?.takeIf { it.key == chatKey }
    if (openOffer != null && !TalkMessageNotice.autoReceive(context)) {
        val offer = pendingOffers.firstOrNull { it == openOffer }
        if (offer == null) {
            LaunchedEffect(openOffer) { TalkMessageNotice.pendingPhotoChoice.value = null }
        } else {
            val downloading = TalkMessageNotice.photoState(context, offer) == "requested"
            val preview = remember(offer, choiceVersion) { TalkMessageNotice.preview(context, offer)?.asImageBitmap() }
            AlertDialog(
                onDismissRequest = { TalkMessageNotice.pendingPhotoChoice.value = null },
                title = { Text("照片".tr) },
                text = {
                    if (preview != null) Image(preview, "照片縮圖".tr, Modifier.fillMaxWidth().heightIn(max = 160.dp))
                    else Text("完整照片尚未接收".tr)
                },
                confirmButton = {
                    TextButton({
                        TalkMessageNotice.updateChoice(context, offer, if (downloading) "paused" else "requested")
                        TalkMessageNotice.pendingPhotoChoice.value = null
                    }) { Text((if (downloading) "取消下載" else "下載完整照片").tr) }
                },
                dismissButton = {
                    Row {
                        if (!downloading) TextButton({
                            TalkMessageNotice.updateChoice(context, offer, "declined")
                            TalkMessageNotice.pendingPhotoChoice.value = null
                        }) { Text("拒絕接收".tr) }
                        TextButton({ TalkMessageNotice.pendingPhotoChoice.value = null }) { Text("稍後".tr) }
                    }
                },
            )
        }
    }
    val timeline = remember(list, photos, locations, outgoing, hidden, me, incomingPhotoRecalls, rememberedPhotoRecalls) {
        val own = list.filter { it.from == me }
        val synced = own.mapNotNull { it.client }.toSet()
        val seqs = own.map { it.seq }.toSet()
        val rows = (list.filterNot { it.kind == "recall" || it.kind == "videoend" }.map(ChatTimelineRow::Message) +
            photos.map(ChatTimelineRow::Photo) + locations.map(ChatTimelineRow::Location) +
            outgoing.filterNot { it.id in synced || it.seq in seqs }.map(ChatTimelineRow::Pending))
            .filterNot { it.stableKey in hidden }.sortedBy { it.at }
        // 連續的照片併成相簿（使用者 2026-12-08，照 Kakao）
        val groups = com.example.voiceai.talkcore.PhotoAlbum.groups(rows.map { r ->
            if (r is ChatTimelineRow.Photo) com.example.voiceai.talkcore.PhotoAlbum.Spot(r.photo.sender ?: me.orEmpty(), r.at, true, recalled(r.photo))
            else com.example.voiceai.talkcore.PhotoAlbum.Spot("", r.at, false)
        })
        if (groups.isEmpty()) rows else buildList {
            var i = 0
            for (range in groups) {
                while (i < range.first) add(rows[i++])
                add(ChatTimelineRow.Album(rows.subList(range.first, range.last + 1).map { (it as ChatTimelineRow.Photo).photo }))
                i = range.last + 1
            }
            while (i < rows.size) add(rows[i++])
        }
    }
    confirmation?.let { (row, recall) ->
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text((if (recall) "收回訊息" else "刪除訊息").tr) },
            text = { Text((if (recall) "這則訊息會從雙方的聊天室收回。" else "只從這台裝置的聊天室刪除。").tr) },
            dismissButton = { TextButton({ confirmation = null }) { Text("取消".tr) } },
            confirmButton = {
                TextButton({
                    confirmation = null
                    if (row is ChatTimelineRow.Album) {
                        val own = row.photos.filter { it.sender == null }
                        if (!recall) {
                            own.filter { it.pending.isNotEmpty() && !it.cancelled }.forEach { media?.cancelPhoto(it.id) }
                            row.photos.forEach { hidden = ChatMessageOutbox.hide(context, chatKey, me, ChatTimelineRow.Photo(it).stableKey) }
                        } else if (!recalling) {
                            recalling = true
                            scope.launch {
                                try {
                                    for (p in own) { media?.cancelPhoto(p.id); TalkGroups.recall(context, g, photo = p.id) }
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    toast("無法收回訊息".tr)
                                } finally {
                                    recalling = false
                                }
                            }
                        }
                    } else if (!recall) {
                        if (row is ChatTimelineRow.Photo && row.photo.sender == null && row.photo.pending.isNotEmpty() &&
                            !row.photo.cancelled && media?.cancelPhoto(row.photo.id) != true
                        ) {
                            toast("無法取消傳送".tr)
                            return@TextButton
                        }
                        hidden = ChatMessageOutbox.hide(context, chatKey, me, row.stableKey)
                    } else if (!recalling) {
                        recalling = true
                        scope.launch {
                            try {
                                when (row) {
                                    is ChatTimelineRow.Message -> TalkGroups.recall(context, g, seq = row.message.seq)
                                    is ChatTimelineRow.Photo -> {
                                        media?.cancelPhoto(row.photo.id)
                                        TalkGroups.recall(context, g, photo = row.photo.id)
                                    }
                                    else -> Unit
                                }
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                toast("無法收回訊息".tr)
                            } finally {
                                recalling = false
                            }
                        }
                    }
                }) { Text((if (recall) "收回" else "刪除").tr) }
            },
        )
    }
    /** 全螢幕看照片時按「刪除」：只從這台刪一張（還在送的先取消）。 */
    fun deletePhotoHere(p: com.example.wristai.ChatDirectMedia.Photo) {
        if (p.sender == null && p.pending.isNotEmpty() && !p.cancelled) media?.cancelPhoto(p.id)
        hidden = ChatMessageOutbox.hide(context, chatKey, me, ChatTimelineRow.Photo(p).stableKey)
    }
    /** 全螢幕「編輯」後發送：照片送出，有打描述就接著送一則文字。 */
    fun sendEdited(file: java.io.File, caption: String) {
        val m = media ?: return toast("傳送失敗".tr)
        m.sendPhotos(listOf(Uri.fromFile(file))) { toast("傳送失敗".tr) }
        if (caption.isNotBlank()) send("text", caption)
    }
    val dateKey = remember { SimpleDateFormat("yyyy-MM-dd", com.example.voiceai.shared.I18n.locale) }
    // 每列要不要頭貼、時間：共用規則（talkcore ChatFormat.layout），iOS 用同一份
    val layouts = remember(timeline, me) {
        ChatFormat.layout(timeline.map { r ->
            when (r) {
                is ChatTimelineRow.Message -> ChatFormat.RowSpot(r.message.from, r.at, chatFormat.systemText(g, r.message, me) != null)
                is ChatTimelineRow.Pending -> ChatFormat.RowSpot(me.orEmpty(), r.at)
                is ChatTimelineRow.Photo -> ChatFormat.RowSpot(r.photo.sender ?: me.orEmpty(), r.at)
                is ChatTimelineRow.Album -> ChatFormat.RowSpot(r.photos.first().sender ?: me.orEmpty(), r.at)
                is ChatTimelineRow.Location -> ChatFormat.RowSpot(r.location.sender ?: me.orEmpty(), r.at)
            }
        })
    }
    @Composable
    fun avatarOf(id: String, name: String) {
        Avatar(name, ChatTokens.Avatar, photo = { com.example.wristai.TalkAvatars.file(context, g.base, id) })
    }

    Column(modifier.background(Brand.Bg.copy(alpha = ChatTokens.BackdropAlpha))) {
        // ---------- 頁首 ----------
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconCircle(Icons.AutoMirrored.Filled.ArrowBack, "返回".tr, onBack)
            Spacer(Modifier.width(10.dp))
            if (g.dm) Avatar(title, 40.dp, photo = { peer?.let { com.example.wristai.TalkAvatars.file(context, it.base, it.id) } })
            else GroupAvatar(g, 40)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(enabled = !g.dm) { properties = true }) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Brand.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!g.dm) Text("{0} 人".trf(g.members.size) + (if (g.invited.isNotEmpty()) " · " + "邀請中：".tr + g.invited.joinToString("、") { memberName(g, it) } else ""),
                    style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // 一對一：直接撥給對方；群組：群組通話
            Box(Modifier.size(42.dp).clip(CircleShape).background(Brand.Success).clickable {
                if (g.dm) peer?.let { RemoteTalk.call(context, it) } else RemoteTalk.callGroup(context, g)
            }, contentAlignment = Alignment.Center) { Icon(Icons.Filled.Call, if (g.dm) "撥打".tr else "群組通話".tr, tint = Brand.Bg, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(42.dp).clip(CircleShape).clickable { searching = !searching; if (!searching) query = "" },
                contentAlignment = Alignment.Center) { Icon(Icons.Filled.Search, "搜尋聊天記錄".tr, tint = Brand.TextMuted, modifier = Modifier.size(22.dp)) }
            Box {
                MoreActionsButton("更多".tr) { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("照片與位置".tr) }, { menu = false; wallOpen = true })
                    DropdownMenuItem({ Text("AI 整理重點".tr) }, { menu = false; summarize() })
                    if (!g.dm) {
                        DropdownMenuItem({ Text("群組屬性".tr) }, { menu = false; properties = true })
                        DropdownMenuItem({ Text("成員".tr) }, { menu = false; showMembers = true })
                        if (permissions.editName) DropdownMenuItem({ Text("改群組名稱".tr) }, { menu = false; renaming = true })
                        if (permissions.invite) DropdownMenuItem({ Text("加人".tr) }, { menu = false; adding = true })
                        DropdownMenuItem({ Text("退出群組".tr, color = Brand.Warning) }, { menu = false; leaving = true })
                    }
                }
            }
        }
        // ---------- 搜尋 ----------
        if (liveSharing || participantIds.isNotEmpty()) GhostButton("多人位置地圖".tr, { showLiveMap = true }, Modifier.fillMaxWidth().padding(horizontal=16.dp))
        val matches = remember(list, query) { ChatFormat.search(list, query) }
        if (searching) ChatSearchBar(query, { query = it; hit = 0 }, matches.size, hit.coerceAtMost((matches.size - 1).coerceAtLeast(0)),
            onPrev = { if (matches.isNotEmpty()) hit = (hit - 1 + matches.size) % matches.size },
            onNext = { if (matches.isNotEmpty()) hit = (hit + 1) % matches.size },
            onClose = { searching = false; query = "" })
        val target = if (searching) matches.getOrNull(matches.size - 1 - hit.coerceAtMost((matches.size - 1).coerceAtLeast(0))) else null
        // ---------- 訊息 ----------
        val ls = rememberLazyListState()
        val bySeq = remember(list) { list.associateBy { it.seq } }
        fun jumpTo(seq: Int) {
            val i = timeline.indexOfFirst { it is ChatTimelineRow.Message && it.message.seq == seq }
            if (i >= 0) scope.launch { ls.animateScrollToItem(i + 1) }
        }
        LaunchedEffect(target) { target?.let { jumpTo(it) } }
        val openPhoto = com.example.wristai.TalkMessageNotice.pendingPhotos.value
        val videoJump = VideoMessageNotice.pendingJump?.takeIf { it.chatKey == chatKey }
        LaunchedEffect(videoJump, timeline.takeIf { videoJump != null }, pendingOffers.takeIf { videoJump != null }) {
            if (videoJump != null) {
                val index = timeline.indexOfFirst { row ->
                    when (row) {
                        is ChatTimelineRow.Message -> videoJump.kind in setOf("text", "location") &&
                            row.message.seq.toString() == videoJump.id && row.message.from == videoJump.sender
                        is ChatTimelineRow.Photo -> videoJump.kind == "photo" &&
                            row.photo.id == videoJump.id && row.photo.sender == videoJump.sender
                        is ChatTimelineRow.Album -> videoJump.kind == "photo" &&
                            row.photos.any { it.id == videoJump.id && it.sender == videoJump.sender }
                        is ChatTimelineRow.Location -> videoJump.kind == "spot" &&
                            row.location.id == videoJump.id && row.location.sender == videoJump.sender
                        is ChatTimelineRow.Pending -> false
                    }
                }
                val offerIndex = if (videoJump.kind == "photo") pendingOffers.indexOfFirst {
                    it.photo == videoJump.id && it.sender == videoJump.sender
                } else -1
                val targetIndex = when {
                    index >= 0 -> index + 1
                    offerIndex >= 0 -> timeline.size + offerIndex + 1
                    else -> return@LaunchedEffect
                }
                ls.scrollToItem(targetIndex)
                if (VideoMessageNotice.pendingJump == videoJump) VideoMessageNotice.pendingJump = null
            }
        }
        LaunchedEffect(timeline.lastOrNull()?.stableKey, openPhoto) {
            if (videoJump != null || timeline.isEmpty()) return@LaunchedEffect
            val photoIndex = if (openPhoto == chatKey) timeline.indexOfLast { it is ChatTimelineRow.Photo || it is ChatTimelineRow.Album } else -1
            if (photoIndex >= 0) {
                ls.scrollToItem(photoIndex + 1)
                com.example.wristai.TalkMessageNotice.pendingPhotos.value = null
            } else ls.animateScrollToItem(timeline.size)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), state = ls) {
            item { Spacer(Modifier.height(6.dp)) }
            items(timeline.size, key = { timeline[it].stableKey }) { i ->
                val row = timeline[i]
                val prev = timeline.getOrNull(i - 1)
                if (prev == null || dateKey.format(Date(prev.at)) != dateKey.format(Date(row.at))) DayDivider(row.at)
                val lay = layouts.getOrNull(i) ?: ChatFormat.RowLayout(first = true, showTime = true)
                val time = if (lay.showTime) chatTime(row.at) else null
                when (row) {
                    is ChatTimelineRow.Message -> {
                        val m = row.message
                        val sys = chatFormat.systemText(g, m, me)
                        if (sys != null) SystemLine(sys) else {
                            val mine = m.from == me
                            val who = chatFormat.sender(g, m, me)
                            MessageRow(mine, lay.first, name = if (g.dm) null else who, avatar = { avatarOf(m.from, who) },
                                time = time, readLabel = if (lay.showTime) chatFormat.readLabel(g, m, me) else null,
                                below = if (m.seq > 0) ({ ReactionChips(ChatFormat.reactions(g, m.seq), ChatFormat.myReaction(g, m.seq, me)) { e -> react(m.seq, e) } }) else null) {
                                // 長按＝唯一的操作入口（表情、回覆、複製、唸、收回、刪除），像 LINE；不再每則放 ⋮
                                MessageContent(g, m, mine, lay.first, who,
                                    quote = m.re?.let { chatFormat.quote(g, bySeq[it], me) }, onQuote = { m.re?.let(::jumpTo) },
                                    onLongPress = if (m.content || m.kind == "recalled") ({ menuFor = row }) else null,
                                    highlight = target == m.seq || (searching && m.seq in matches),
                                    onJoinVideo = media?.video?.takeIf {
                                        // 剛收到（直連還沒通）的前 20 秒也先給；對方取消或逾時就收起來（使用者 2026-12-07 #6）；已結束／已取消就不給
                                        m.state == null && (m.from in videoInvites || System.currentTimeMillis() - m.at < 20_000L)
                                    }?.let { v -> { v.requestJoin() } })
                            }
                        }
                    }
                    is ChatTimelineRow.Pending -> {
                        val entry = row.entry
                        val busy = entry.id in queued || entry.id == sending
                        val failed = entry.seq == null && !busy
                        MessageRow(mine = true, first = lay.first, time = if (entry.seq != null) time else null,
                            readLabel = if (entry.seq == null) (if (busy) "傳送中" else "傳送失敗").tr else null,
                            below = if (failed || (entry.seq == null && entry.id != sending)) ({
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (failed) TextButton({ outbox?.retry(entry.id) }) { Text("重傳".tr) }
                                    if (entry.seq == null && entry.id != sending) TextButton({ outbox?.cancel(entry.id) }) { Text("取消傳送".tr) }
                                }
                            }) else null) {
                            MessageContent(g, TalkMsg(0, me.orEmpty(), "", "", entry.kind, entry.at,
                                text = entry.content.takeIf { entry.kind == "text" || entry.kind == "voice" },
                                sticker = entry.content.takeIf { entry.kind == "sticker" }, re = entry.re, dur = entry.dur),
                                mine = true, first = lay.first, who = "", quote = entry.re?.let { chatFormat.quote(g, bySeq[it], me) })
                        }
                    }
                    is ChatTimelineRow.Photo -> {
                        val photo = row.photo
                        val wasRecalled = recalled(photo)
                        val menuOpen = remember { mutableStateOf(false) }
                        val actions: @Composable () -> Unit = {
                            MessageActions(
                                delete = { confirmation = row to false },
                                recall = if (photo.sender == null && photo.delivered.isNotEmpty() && !wasRecalled)
                                    ({ confirmation = row to true }) else null,
                                openState = menuOpen,
                                showButton = false,
                            )
                        }
                        val who = photo.sender?.let { names[it] }.orEmpty()
                        MessageRow(photo.sender == null, lay.first, name = if (g.dm) null else who,
                            avatar = photo.sender?.let { s -> { avatarOf(s, who) } }, time = time) {
                            if (wasRecalled) RecalledChatPhoto(openActions = { menuOpen.value = true }, actions = actions)
                            else ChatPhotoMessage(photo, names, photo.id in sendingPhotos,
                                retry = { media?.retryPhoto(photo.id) },
                                cancel = { if (media?.cancelPhoto(photo.id) != true) toast("無法取消傳送".tr) },
                                openActions = { menuOpen.value = true }, actions = actions,
                                onDelete = { deletePhotoHere(photo) }, onEditSend = ::sendEdited)
                        }
                    }
                    is ChatTimelineRow.Album -> {
                        val album = row.photos
                        val mine = album.first().sender == null
                        val menuOpen = remember { mutableStateOf(false) }
                        val actions: @Composable () -> Unit = {
                            MessageActions(
                                delete = { confirmation = row to false },
                                recall = if (mine && album.any { it.delivered.isNotEmpty() }) ({ confirmation = row to true }) else null,
                                openState = menuOpen,
                                showButton = false,
                            )
                        }
                        val who = album.first().sender?.let { names[it] }.orEmpty()
                        MessageRow(mine, lay.first, name = if (g.dm) null else who,
                            avatar = album.first().sender?.let { s -> { avatarOf(s, who) } }, time = time) {
                            ChatPhotoAlbum(album, names, sendingPhotos,
                                retry = { album.filter { it.eligiblePeers.isNotEmpty() && !it.cancelled }.forEach { media?.retryPhoto(it.id) } },
                                cancel = { album.filter { it.eligiblePeers.isNotEmpty() && !it.cancelled }.forEach { media?.cancelPhoto(it.id) } },
                                openActions = { menuOpen.value = true }, actions = actions,
                                onDelete = { p -> deletePhotoHere(p) }, onEditSend = ::sendEdited)
                        }
                    }
                    is ChatTimelineRow.Location -> {
                        val loc = row.location
                        val who = loc.sender?.let { names[it] }.orEmpty()
                        MessageRow(loc.sender == null, lay.first, name = if (g.dm) null else who,
                            avatar = loc.sender?.let { s -> { avatarOf(s, who) } }, time = time) {
                            ChatLocationMessage(loc, names, loc.id in sendingSpots,
                                retry = { media?.retrySpot(loc.id) },
                                cancel = { if (media?.cancelSpot(loc.id) != true) toast("無法取消傳送".tr) }, stop = { media?.stopLocation() })
                        }
                    }
                }
            }
            items(pendingOffers, key = { "offer:${it.sender}:${it.photo}" }) { offer ->
                val preview = remember(offer, choiceVersion) { TalkMessageNotice.preview(context, offer)?.asImageBitmap() }
                val downloading = TalkMessageNotice.photoState(context, offer) == "requested"
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.Start) {
                    GlassCard(Modifier.widthIn(max = 245.dp), contentPadding = 10.dp) {
                        preview?.let { Image(it, "照片縮圖".tr, Modifier.heightIn(max = 88.dp)) }
                        Text((if (downloading) "正在接收完整照片" else "完整照片尚未接收").tr,
                            style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
                        TextButton({
                            if (downloading) TalkMessageNotice.updateChoice(context, offer, "paused")
                            else TalkMessageNotice.pendingPhotoChoice.value = offer
                        }) { Text((if (downloading) "取消下載" else "查看縮圖").tr) }
                    }
                }
            }
            item { Spacer(Modifier.height(6.dp)) }
        }
        // ---------- 貼圖 ----------
        if (stickers) LazyVerticalGrid(GridCells.Fixed(6), Modifier.fillMaxWidth().heightIn(max = 220.dp).padding(horizontal = 12.dp)) {
            items(TalkGroups.STICKERS.size) { i ->
                val s = TalkGroups.STICKERS[i]
                Text(s, fontSize = 34.sp, textAlign = TextAlign.Center, modifier = Modifier.clip(RoundedCornerShape(12.dp))
                    .clickable { stickers = false; send("sticker", "e:$s") }.padding(8.dp))
            }
        }
        // ＋：照片、位置、視訊（像 LINE／Kakao 收在一顆鈕裡）
        if (plusOpen) media?.let { ChatDirectMediaControls(it, names, photos.filter { photo -> photo.sender != null && !recalled(photo) && ChatTimelineRow.Photo(photo).stableKey !in hidden },
            onVoice = { voiceOpen = true }, onDismiss = { plusOpen = false }) }
        replyTo?.let { r -> ReplyBar(chatFormat.quote(g, r, me)) { replyTo = null } }
        // ---------- 輸入列：＋｜打字｜貼圖｜麥克風（打了字變送出） ----------
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(if (plusOpen) Brand.Cyan.copy(alpha = 0.22f) else Color.Transparent)
                .clickable(enabled = media != null) { plusOpen = !plusOpen; stickers = false }, contentAlignment = Alignment.Center) {
                Icon(if (plusOpen) Icons.Filled.Close else Icons.Filled.Add, "照片、位置、視訊".tr,
                    tint = if (media != null) Brand.Cyan else Brand.TextFaint, modifier = Modifier.size(24.dp))
            }
            OutlinedTextField(text, { text = it.take(1000) }, Modifier.weight(1f), placeholder = { Text("打字…".tr, color = Brand.TextFaint) },
                maxLines = 4, shape = RoundedCornerShape(20.dp), colors = brandFieldColors())
            Text("☺", fontSize = 24.sp, color = if (stickers) Brand.Cyan else Brand.TextMuted,
                modifier = Modifier.clip(CircleShape).clickable { stickers = !stickers; plusOpen = false }.padding(8.dp)
                    .semantics { contentDescription = "貼圖".tr })
            if (text.isNotBlank()) Box(Modifier.size(44.dp).clip(CircleShape).background(Brand.Cyan).clickable {
                val t = text.trim(); text = ""; send("text", t)
            }, contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.Send, "送出".tr, tint = Brand.Bg, modifier = Modifier.size(20.dp))
            } else Box(Modifier.size(44.dp).clip(CircleShape).clickable { voiceOpen = true }, contentAlignment = Alignment.Center) {
                Box(Modifier.semantics { contentDescription = "語音訊息".tr }) { MicGlyph(Brand.Cyan) }
            }
        }
    }
    menuFor?.let { row ->
        val m = row.message
        val mine = m.from == me
        MessageMenuDialog(
            myReaction = ChatFormat.myReaction(g, m.seq, me), hasOriginal = false, showOriginal = false,
            onReact = if (m.kind != "recalled") ({ e -> react(m.seq, e) }) else null,
            onReply = if (m.kind != "recalled") ({ replyTo = m }) else null,
            onCopy = (m.translated ?: m.text)?.takeIf { m.kind in setOf("text", "voice") }?.let { t -> { copyText(context, t) } },
            onToggleOriginal = null,
            onSpeak = (m.translated ?: m.text)?.takeIf { m.kind in setOf("text", "voice") }?.let { t -> {
                val lang = if (m.translated != null) com.example.wristai.Settings.translateSource(context) else (m.src ?: m.lang.ifBlank { com.example.wristai.Settings.translateSource(context) })
                if (!com.example.wristai.Speaker.speak(context, t, lang)) toast("這支手機不能唸這個語言".tr)
            } },
            onRecall = if (mine && m.kind in setOf("text", "sticker", "voice")) ({ confirmation = row to true }) else null,
            onDelete = { confirmation = row to false },
            onDismiss = { menuFor = null },
        )
    }
    if (voiceOpen) VoiceMessageDialog(com.example.wristai.Settings.translateSource(context),
        onSend = { t, sec -> send("voice", t, sec) }, onDismiss = { voiceOpen = false })
    if (wallOpen) MediaWallDialog(
        photos = photos.filter { !recalled(it) && it.file.exists() },
        locations = list.filter { it.kind == "location" } + locations.mapNotNull { l -> l.fix?.let { f ->
            TalkMsg(0, l.sender ?: me.orEmpty(), "", "", "location", l.at, lat = f.lat, lon = f.lon, place = f.place) } },
        onPhoto = { wallPhoto = it },
        onLocation = { m ->
            val lat = m.lat ?: 0.0; val lon = m.lon ?: 0.0
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon"))) }
        },
        onDismiss = { wallOpen = false })
    wallPhoto?.let { p -> ChatPhotoDialog(Uri.fromFile(p.file), onDismiss = { wallPhoto = null }) }
    if (summaryOpen) SummaryDialog(summary, summaryError) { summaryOpen = false }
    if(showLiveMap && visible) androidx.compose.ui.window.Dialog({ showLiveMap = false }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize().systemBarsPadding()) {
            GroupLiveMap(liveMapPoints(locations,names),liveSharing,{ media?.stopLocation() },{ showLiveMap = false })
        }
    }
    if (properties) {
        val pinned by TalkGroups.pinned(context).collectAsState()
        val muted by TalkGroups.muted(context).collectAsState()
        AlertDialog(onDismissRequest = { properties = false }, title = { Text("群組屬性".tr) },
            text = { Column {
                Text(g.name, style = MaterialTheme.typography.titleMedium)
                Text("成員可改名與邀請；只有建立者能移出成員或收回邀請。".tr)
                Text("以下偏好只影響此裝置。".tr)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(g.key in pinned.orEmpty(), { TalkGroups.togglePin(context, g.key) }); Text("置頂".tr)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(g.key in muted.orEmpty(), { TalkGroups.toggleMute(context, g.key) }); Text("關閉通知".tr)
                }
                TextButton({ properties = false; showMembers = true }) { Text("成員".tr) }
                if (permissions.editName) TextButton({ properties = false; renaming = true }) { Text("改群組名稱".tr) }
            } }, confirmButton = { TextButton({ properties = false }) { Text("關閉".tr) } })
    }
    if (renaming) {
        var n by remember { mutableStateOf(g.name) }
        AlertDialog(onDismissRequest = { renaming = false }, title = { Text("改群組名稱".tr) },
            text = { OutlinedTextField(n, { n = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp), colors = brandFieldColors()) },
            confirmButton = { TextButton({ renaming = false; scope.launch { runCatching { TalkGroups.rename(context, g, n.trim()) }.onFailure { toast(it.message ?: "") } } },
                enabled = n.isNotBlank()) { Text("儲存".tr) } },
            dismissButton = { TextButton({ renaming = false }) { Text("取消".tr) } })
    }
    if (adding) PickFriendsDialog(title = "加人".tr, base = g.base, exclude = (g.members + g.invited).map { it.id }.toSet(), withName = false,
        onDismiss = { adding = false }) { _, _, ids -> TalkGroups.add(context, g, ids); adding = false }
    if (showMembers) MembersDialog(g, me, onAdd = { showMembers = false; adding = true }, onDismiss = { showMembers = false })
    if (leaving) AlertDialog(onDismissRequest = { leaving = false }, title = { Text("退出群組？".tr) },
        text = { Text("退出後就看不到這個群組的新訊息；手機上的聊天記錄會刪掉。".tr) },
        confirmButton = { TextButton({ leaving = false; scope.launch { runCatching { TalkGroups.leave(context, g); onBack() }.onFailure { toast(it.message ?: "") } } }) {
            Text("退出群組".tr, color = Brand.Warning) } },
        dismissButton = { TextButton({ leaving = false }) { Text("取消".tr) } })
}

/** 系統訊息裡被邀請／被移出的人：我、好友暱稱、主機上的名字。 */
/** 群組成員：頭貼、名字（暱稱）、語言；建立者可以移出成員、收回邀請；還有空位可以加人。 */
@Composable
private fun MembersDialog(g: TalkGroup, me: String?, onAdd: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val owner = com.example.voiceai.talkcore.GroupPermissions.of(g, me).removeOthers
    var confirm by remember { mutableStateOf<TalkMember?>(null) }
    var busy by remember { mutableStateOf(false) }
    @Composable
    fun row(m: TalkMember, invited: Boolean) {
        val name = memberName(g, m, me)
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(name, 40.dp, photo = { com.example.wristai.TalkAvatars.file(context, g.base, m.id) })
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = MaterialTheme.typography.titleSmall, color = if (invited) Brand.TextMuted else Brand.Text,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (m.id == g.owner) {
                        Spacer(Modifier.width(6.dp))
                        Text("建立者".tr, style = MaterialTheme.typography.labelSmall, color = Brand.Cyan,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Brand.Cyan.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                }
                val lang = com.example.wristai.TranslateLangs.shortName(com.example.wristai.TranslateLangs.mlkitOf(m.lang) ?: m.lang)
                Text(listOf(if (invited) "等待對方接受".tr else lang, m.uid).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = if (invited) Brand.Warning else Brand.TextFaint)
            }
            if (owner && m.id != me) Text(if (invited) "收回邀請".tr else "移出".tr, color = Brand.Warning, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable(enabled = !busy) { confirm = m }.padding(horizontal = 10.dp, vertical = 8.dp))
        }
    }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("成員（{0}/6）".trf(g.members.size + g.invited.size)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                items(g.members.sortedBy { it.id != g.owner }, key = { "m" + it.id }) { row(it, false) }
                if (g.invited.isNotEmpty()) {
                    item { Text("邀請中：".tr, style = MaterialTheme.typography.labelMedium, color = Brand.TextMuted, modifier = Modifier.padding(top = 10.dp)) }
                    items(g.invited, key = { "i" + it.id }) { row(it, true) }
                }
                if (!owner) item {
                    Text("只有建立群組的人可以移出成員。".tr, style = MaterialTheme.typography.bodySmall, color = Brand.TextFaint, modifier = Modifier.padding(top = 10.dp))
                }
            }
        },
        confirmButton = { if (com.example.voiceai.talkcore.GroupPermissions.of(g, me).invite) TextButton(onAdd) { Text("加人".tr) } },
        dismissButton = { TextButton(onDismiss) { Text("關閉".tr) } })
    confirm?.let { m ->
        val invited = g.invited.any { it.id == m.id }
        val name = memberName(g, m, me)
        AlertDialog(onDismissRequest = { confirm = null },
            title = { Text(if (invited) "收回給 {0} 的邀請？".trf(name) else "把 {0} 移出群組？".trf(name)) },
            text = { if (!invited) Text("對方就看不到這個群組的新訊息，群組通話也不會響。".tr, color = Brand.TextMuted) },
            confirmButton = {
                TextButton({
                    confirm = null; busy = true
                    scope.launch {
                        runCatching { TalkGroups.remove(context, g, m.id) }
                            .onFailure { Toast.makeText(context, it.message ?: "失敗".tr, Toast.LENGTH_LONG).show() }
                        busy = false
                    }
                }) { Text(if (invited) "收回邀請".tr else "移出".tr, color = Brand.Warning) }
            },
            dismissButton = { TextButton({ confirm = null }) { Text("取消".tr) } })
    }
}

/** 日期分隔：今天、昨天、11/28（週五）（字由共用的 [ChatFormat.dayLabel] 決定）。 */
@Composable
private fun DayDivider(at: Long) {
    val label = remember(at) {
        chatFormat.dayLabel(at, System.currentTimeMillis()) { i ->
            java.time.DayOfWeek.of(i + 1).getDisplayName(java.time.format.TextStyle.SHORT, com.example.voiceai.shared.I18n.locale)
        }
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Brand.TextMuted,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Brand.SurfaceHigh).padding(horizontal = 10.dp, vertical = 3.dp))
    }
}

/** 照片的刪除／收回選單（長按照片打開）。 */
@Composable
private fun MessageActions(
    delete: () -> Unit,
    recall: (() -> Unit)?,
    openState: androidx.compose.runtime.MutableState<Boolean> = remember { mutableStateOf(false) },
    showButton: Boolean = true,
) {
    var open by openState
    Box {
        // showButton=false：只有長按打開的選單（照片用），不放 ⋮
        if (showButton) MoreActionsButton("訊息操作".tr) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("刪除".tr, color = Brand.Error) }, onClick = { open = false; delete() })
            recall?.let { action ->
                DropdownMenuItem(text = { Text("收回".tr) }, onClick = { open = false; action() })
            }
        }
    }
}
