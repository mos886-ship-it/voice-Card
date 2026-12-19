package com.example.wristai.ui

import android.Manifest
import android.content.Intent
import com.example.voiceai.shared.GeoFix
import com.example.wristai.AccountLiveLocationService
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.wristai.CharacterStickers
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import com.example.voiceai.talkcore.PhotoAlbum
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.AccountIncomingInvite
import com.example.voiceai.talkcore.ChatStore
import com.example.voiceai.talkcore.AccountServiceError
import com.example.voiceai.talkcore.TalkMsg
import com.example.voiceai.talkcore.accountErrorText
import com.example.wristai.AccountCall
import com.example.wristai.AccountCallLog
import com.example.wristai.CallLogEntry
import com.example.wristai.AccountChats
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import com.example.wristai.FriendRemark
import com.example.wristai.RemoteTalk
import kotlinx.coroutines.*
import java.util.UUID

private fun accountFailure(e: Exception): String {
    if (e is CancellationException) throw e
    return accountErrorText((e as? AccountServiceError)?.code ?: 503, null)
}

/**
 * 好友名單（/v1/accounts/friends）。照預覽好友分頁：每列＝頭像、名字、第二行（共同群組／最近訊息／尚未聊天）、右側 💬 直接聊；
 * 下有「好友 ≠ 群組，資料不會自動分享」說明卡。名字來源：聊過的（AccountChats）→ 群組成員名字 → contact id。
 */
@Composable
internal fun AccountContacts(account: String, query: String, showInvite: Boolean, open: (String) -> Unit, openProfile: (String) -> Unit = {}) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var friends by remember(account) { mutableStateOf(emptyList<String>()) }
    var saved by remember(account) { mutableStateOf(AccountChats.load(context)) }
    var names by remember(account) { mutableStateOf(mapOf<String, String>()) }
    var remark by remember(account) { mutableStateOf(FriendRemark.load(context)) }
    var editing by remember { mutableStateOf<String?>(null) }
    var editText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var invite by remember { mutableStateOf(false) }
    var invites by remember(account) { mutableStateOf(emptyList<AccountIncomingInvite>()) }
    val scope = rememberCoroutineScope()
    val chats = chatState()
    LaunchedEffect(account, refresh) {
        try {
            val list = withContext(Dispatchers.IO) {
                AccountClient.friends(AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null))
            }
            check(list.contact == account)
            friends = list.friends
            names = list.profiles.mapValues { it.value.name }.filterValues { it.isNotBlank() }
            saved = AccountChats.load(context)
            remark = FriendRemark.load(context)
            // A8（S1 2026-12-19）：待我處理的好友邀請佇列（指定對象）
            invites = runCatching {
                withContext(Dispatchers.IO) { AccountClient.incomingInvites(AccountStore.deviceSecret(context) ?: "") }
            }.getOrDefault(emptyList())
            error = null
        } catch (e: Exception) {
            friends = emptyList()
            error = accountFailure(e)
        }
    }
    fun nameOf(id: String): String =
        remark[id]?.takeIf { it.isNotBlank() }
            ?: names[id]?.takeIf { it.isNotBlank() }
            ?: saved.firstOrNull { it.peer == id }?.name?.takeIf { it.isNotBlank() }
            ?: chats.groups.asSequence().flatMap { it.members.asSequence() }.firstOrNull { it.id == id }?.name?.takeIf { it.isNotBlank() }
            ?: id
    fun commonGroups(id: String) = chats.groups.filter { g -> !g.dm && g.members.any { m -> m.id == id } }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (showInvite) PaperPill("好友邀請".tr, small = true) { invite = !invite }
        PaperPill("重新整理".tr, small = true) { refresh++ }
    }
    if (invite && showInvite) AccountFriends { refresh++ }
    if (invites.isNotEmpty()) {
        ContactTitle("好友邀請".tr, "{0} 個".trf(invites.size))
        invites.forEach { inv ->
            val nm = inv.from.name.ifBlank { inv.from.contact }
            ContactsCard {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ContactAvatar(nm.trim().take(1).ifBlank { "?" }, Paper.gold)
                    Column(Modifier.weight(1f)) { ContactLine(nm, "想加你為好友".tr) }
                    PaperPill("接受".tr, small = true) {
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) { AccountClient.acceptIncoming(AccountStore.deviceSecret(context) ?: "", inv.id) }
                            }
                            invites = invites.filter { it.id != inv.id }; refresh++
                        }
                    }
                    PaperPill("婉拒".tr, small = true) {
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) { AccountClient.declineIncoming(AccountStore.deviceSecret(context) ?: "", inv.id) }
                            }
                            invites = invites.filter { it.id != inv.id }
                        }
                    }
                }
            }
        }
    }
    error?.let { DP(it.tr) }
    val shown = friends.filter { id -> id.contains(query, true) || nameOf(id).contains(query, true) }
    if (shown.isNotEmpty()) {
        ContactTitle("好友".tr, "{0} 人".trf(shown.size))
        Label("常用好友 · 點 💬 直接聊、📞 直接打".tr, 12.5f, Paper.muted, 400, 19f)
        Spacer(Modifier.height(6.dp))
    }
    shown.forEach { friend ->
        val nm = nameOf(friend)
        val gs = commonGroups(friend)
        val last = saved.firstOrNull { it.peer == friend }
        val sub = when {
            gs.isNotEmpty() -> "共同群組 · {0}".trf(gs.first().name) + if (gs.size > 1) " 等 ${gs.size} 個" else ""
            last != null -> "最近：{0}".trf(last.text.replace('\n', ' ').take(28))
            else -> "尚未聊天".tr
        }
        ContactsCard {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.touch("account:profile:$friend") { openProfile(friend) }) {
                    ContactAvatar(nm.trim().take(1).ifBlank { "?" },
                        listOf(Paper.blue, Paper.green, Paper.gold)[kotlin.math.abs(friend.hashCode()) % 3])
                }
                Column(Modifier.weight(1f).touch("account:rename:$friend") { editing = friend; editText = remark[friend].orEmpty() }) { ContactLine(nm, sub) }
                Box(Modifier.size(42.dp).background(Paper.gold, CircleShape).border(1.14.dp, Paper.gold, CircleShape)
                    .touch("account:dm:$friend") { open(friend) }, contentAlignment = Alignment.Center) {
                    Label("💬", 17f, Paper.card, 400, literal = true)
                }
                Box(Modifier.size(42.dp).background(Paper.ground, CircleShape).border(1.14.dp, Paper.darkLine, CircleShape)
                    .touch("account:call:$friend") { open("call") }, contentAlignment = Alignment.Center) {
                    Label("📞", 17f, Paper.navy, 400, literal = true)
                }
            }
        }
    }
    if (shown.isNotEmpty()) {
        Spacer(Modifier.height(14.dp))
        ContactsCard {
            Column(Modifier.padding(vertical = 11.dp)) {
                Label("好友 ≠ 群組，資料不會自動分享".tr, 15f, Paper.navy, 900, 22f)
                Spacer(Modifier.height(4.dp))
                Label("加好友只是能一對一對話、通話、邀請進群組；你的飲食、健康、記錄不會因此被看到。邀好友進群組後，他也只看得到該群組的佈告欄與活動。".tr,
                    13.5f, Paper.muted, 400, 20f)
            }
        }
    }
    editing?.let { id ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { editing = null },
            title = { androidx.compose.material3.Text("顯示名稱".tr) },
            text = {
                BasicTextField(editText, { editText = it.take(24) }, Modifier.fillMaxWidth().testTag("remarkInput"),
                    singleLine = true,
                    textStyle = TextStyle(color = Paper.navy, fontSize = 16.sp, lineHeight = 23.sp),
                    cursorBrush = SolidColor(Paper.navy),
                    decorationBox = { f ->
                        if (editText.isEmpty()) Label("這台手機顯示的名字".tr, 16f, Paper.muted, 400, 23f)
                        f()
                    })
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { editing = null }) { androidx.compose.material3.Text("取消".tr) } },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    FriendRemark.set(context, id, editText)
                    remark = FriendRemark.load(context)
                    editing = null
                }) { androidx.compose.material3.Text("儲存".tr) }
            },
        )
    }
}

/**
 * 帳號好友一對一聊天室（/v1/accounts 的 messages）。畫面照 chatroom-spec（V2Chatroom 元件）：
 * 山景紙本、尾羽氣泡、日期分隔、時間外置。最新一則記到 [AccountChats]，讓「對話」分頁列得出來。
 * 通話／視訊（2026-12-20 S1 A26）：頂欄按鈕走 AccountCall（WebRTC＋S1 calls/signaling），一對一與群組 2–4 人。
 */
@Composable
internal fun AccountConversation(account: String, peer: String, back: () -> Unit, gid: String? = null,
                                 openRoute: ((String) -> Unit)? = null) {
    // gid != null：帳號群組聊天室（/v1/talk/groups）；同一個畫面架構（泡泡、卡片、位置、多人地圖、輸入列）。
    val isGroup = gid != null
    val threadKey = gid ?: peer
    BackHandler(onBack = back)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    var messages by remember { mutableStateOf(emptyList<TalkMsg>()) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    // 底下輸入列與面板（照 LINE）：panel 0＝無、1＝貼圖、2＝「＋」選單。面板在輸入列下面展開（同 LINE）。
    var panel by remember(threadKey) { mutableStateOf(0) }
    // 頂欄 ⋮ 更多（預覽：聊天室右上 ⋮ 進「解除好友・封鎖」／群組首頁「群組管理」）
    var moreShown by remember(threadKey) { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var invalid by remember { mutableStateOf(false) }
    // 長按照片選單（Dylan 2026-12-19 照 LINE）：回覆對象、本機刪除（隱藏）的 seq
    var replyTo by remember { mutableStateOf<TalkMsg?>(null) }
    var hiddenSeqs by remember(threadKey) { mutableStateOf(setOf<Int>()) }
    // 相簿縮圖排列切換（Dylan 2026-12-19）：0＝LINE 式（2 欄、落單橫幅）、1＝單欄大圖（每張 0.66 寬高）、2＝水平可滑動縮圖列
    var albumLayout by remember(threadKey) { mutableStateOf(0) }
    // 表情回應：S1 reacts（群組 /react、一對一 /v1/accounts/dm/react）為準，本機只存一份快取
    var reacts by remember(threadKey) { mutableStateOf(loadReactMap(context, threadKey)) }
    var textMenu by remember { mutableStateOf<TalkMsg?>(null) }
    var peerRead by remember { mutableStateOf(0) }
    var uploading by remember { mutableStateOf<String?>(null) }
    var stickerTab by remember(threadKey) { mutableStateOf(0) }
    // 影片放大頁右上：子母畫面（縮小懸浮播放）＋九宮格（列出對話所有照片）；Dylan 2026-12-19
    var mediaGrid by remember { mutableStateOf(false) }
    var miniVideoId by remember(threadKey) { mutableStateOf<String?>(null) }
    var reopenVideoId by remember { mutableStateOf<String?>(null) }
    // GPS 位置對話框（舊 LocationShareDialog：當下位置預覽／手動座標＋連續分享 15分/60分/8小時/持續）＋連續分享狀態
    var locDialog by remember { mutableStateOf(false) }
    var groupInfo by remember(gid) { mutableStateOf(if (gid != null) AccountGroupsStore.find(gid) else null) }
    // 連續分享改走前景服務（AccountLiveLocationService），離開聊天室／切背景仍會送
    val liveActive by AccountLiveLocationService.running.collectAsState()
    val liveUntilMs by AccountLiveLocationService.untilMs.collectAsState()
    val myLang = when (com.example.voiceai.shared.I18n.lang) { "en" -> "en"; "ko" -> "ko"; "ja" -> "ja"; "vi" -> "vi"; else -> "zh-TW" }

    suspend fun exchange(text: String? = null, client: String? = null) {
        val after = messages.lastOrNull()?.seq ?: 0
        try {
            var freshReacts: Map<Int, String>? = null
            val received = withContext(Dispatchers.IO) {
                if (AccountStore.contact(context) != account) throw AccountServiceError(401, null)
                val secret = AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null)
                if (isGroup) {
                    if (text != null) {
                        val body = org.json.JSONObject().put("kind", "text").put("text", text)
                            .put("client", client ?: newClientId()).put("lang", myLang)
                        replyTo?.let { body.put("re", it.seq) }
                        AccountClient.groupPost(secret, gid!!, body)
                    }
                    val (g, fresh) = AccountClient.talkGroupPoll(secret, gid!!, after, 0)
                    groupInfo = g
                    freshReacts = reactsOf(g.reacts, account)
                    fresh
                } else {
                    val raw = AccountClient.dmPollRaw(secret, peer, after, text, client, if (text != null) myLang else null, re = if (text != null) replyTo?.seq else null)
                    freshReacts = reactsFromObject(raw.optJSONObject("reacts"), account)
                    com.example.voiceai.talkcore.TalkProtocol.msgs(raw.toString())
                }
            }
            if (invalid) return
            freshReacts?.let { m -> if (m != reacts) { reacts = m; saveReactMap(context, threadKey, m) } }
            if (received.isNotEmpty()) {
                messages = (messages + received).distinctBy { it.seq }.sortedBy { it.seq }.takeLast(300)
            }
            if (text != null) { draft = ""; replyTo = null }
            error = null
        } catch (e: Exception) {
            if (e is AccountServiceError && e.code in listOf(401, 403)) {
                invalid = true
                messages = emptyList()
            }
            error = accountFailure(e)
        }
    }

    fun send() {
        if (sending || draft.isBlank()) return
        sending = true
        val client = UUID.randomUUID().toString().replace("-", "")
        val body = draft.trim()
        scope.launch { try { exchange(body, client) } finally { sending = false } }
    }

    /** 回收（收回）自己的訊息：POST /v1/accounts/dm/recall，成功後重抓對話。 */
    fun recall(seqs: List<Int>) {
        if (seqs.isEmpty() || isGroup) return
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val secret = AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null)
                    seqs.forEach { AccountClient.recallDm(secret, peer, it) }
                }
                exchange()
            } catch (e: Exception) { error = accountFailure(e) }
        }
    }

    /** 表情回應：先更新畫面再送 S1（群組 /react、一對一 /dm/react；空字串＝取消），送完重抓讓大家的表情一致。 */
    fun applyReact(seq: Int, emoji: String) {
        reacts = if (emoji.isBlank()) reacts - seq else reacts + (seq to emoji)
        val snap = reacts
        scope.launch {
            try {
                val secret = AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null)
                withContext(Dispatchers.IO) {
                    if (isGroup) AccountClient.groupReact(secret, gid!!, seq, emoji)
                    else AccountClient.dmReact(secret, peer, seq, emoji)
                }
                saveReactMap(context, threadKey, snap)
                exchange()
            } catch (e: Exception) { error = accountFailure(e) }
        }
    }

    fun sendSticker(emoji: String) {
        if (sending) return
        sending = true
        val client = UUID.randomUUID().toString().replace("-", "")
        scope.launch { try { exchange(emoji, client) } finally { sending = false } }
    }

    fun sendPhotos(uris: List<Uri>) {
        if (uploading != null || sending || uris.isEmpty()) return
        uploading = "照片上傳中…".tr
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val secret = AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null)
                    val cr = context.contentResolver
                    uris.forEach { uri ->
                        // 先依 EXIF 轉正再壓成 JPEG 上傳（Dylan 2026-12-19：手機拍的照片有轉向，原本會倒著顯示）
                        val (bytes, thumb) = normalizePhoto(cr, uri)
                        if (bytes.size > 10 * 1024 * 1024) error("照片太大（上限 10MB）".tr)
                        val mid = if (isGroup) AccountClient.uploadGroupMediaBytes(secret, gid!!, "photo", "image/jpeg", "photo.jpg", bytes, thumb)
                                  else AccountClient.uploadDmMedia(secret, "photo", "image/jpeg", "photo.jpg", bytes, thumb)
                        val msg = org.json.JSONObject().put("kind", "photo").put("media_id", mid).put("client", newClientId())
                        if (isGroup) AccountClient.groupPost(secret, gid!!, msg) else AccountClient.dmRaw(secret, msg.put("peer", peer))
                    }
                }
                panel = 0
                exchange()
            } catch (e: Exception) { error = accountFailure(e) } finally { uploading = null }
        }
    }

    /** 點圖全螢幕「編輯」後發送（PhotoEditor 輸出 JPEG 檔＋說明文字）：上傳改好的照片，再送說明文字。 */
    fun sendEditedPhoto(file: java.io.File, caption: String) {
        if (uploading != null || sending) return
        uploading = "照片上傳中…".tr
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val secret = AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null)
                    val (bytes, thumb) = normalizePhotoBytes(file.readBytes())
                    if (bytes.size > 10 * 1024 * 1024) error("照片太大（上限 10MB）".tr)
                    val mid = if (isGroup) AccountClient.uploadGroupMediaBytes(secret, gid!!, "photo", "image/jpeg", "photo.jpg", bytes, thumb)
                              else AccountClient.uploadDmMedia(secret, "photo", "image/jpeg", "photo.jpg", bytes, thumb)
                    val msg = org.json.JSONObject().put("kind", "photo").put("media_id", mid).put("client", newClientId())
                    if (isGroup) AccountClient.groupPost(secret, gid!!, msg) else AccountClient.dmRaw(secret, msg.put("peer", peer))
                    if (caption.isNotBlank()) {
                        AccountClient.dmRaw(secret, org.json.JSONObject().put("peer", peer).put("text", caption)
                            .put("lang", myLang).put("client", newClientId()))
                    }
                }
                exchange()
            } catch (e: Exception) { error = accountFailure(e) } finally { uploading = null }
        }
    }

    fun sendVideo(uri: Uri) {
        if (uploading != null || sending) return
        uploading = "影片上傳中…".tr
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val secret = AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null)
                    val cr = context.contentResolver
                    val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: error("讀不到影片".tr)
                    if (bytes.size > 50 * 1024 * 1024) error("影片太大（上限 50MB）".tr)
                    val mime = cr.getType(uri) ?: "video/mp4"
                    if (!mime.startsWith("video/")) error("只支援 MP4 影片".tr)
                    val retr = MediaMetadataRetriever()
                    val (dur, frame) = try {
                        retr.setDataSource(context, uri)
                        val d = (retr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull() ?: 0) / 1000
                        d to retr.getFrameAtTime(0)
                    } finally { runCatching { retr.release() } }
                    val thumb = frame?.let { jpegThumb(it) } ?: error("影片讀不到畫面".tr)
                    val mid = if (isGroup) AccountClient.uploadGroupMediaBytes(secret, gid!!, "video", "video/mp4", "video", bytes, thumb, dur)
                              else AccountClient.uploadDmMedia(secret, "video", "video/mp4", "video", bytes, thumb, dur)
                    val msg = org.json.JSONObject().put("kind", "video").put("media_id", mid).put("dur", dur).put("client", newClientId())
                    if (isGroup) AccountClient.groupPost(secret, gid!!, msg) else AccountClient.dmRaw(secret, msg.put("peer", peer))
                }
                panel = 0
                exchange()
            } catch (e: Exception) { error = accountFailure(e) } finally { uploading = null }
        }
    }

    fun sendPackSticker(pack: CharacterStickers.Pack, item: CharacterStickers.Item) {
        if (sending || uploading != null) return
        sending = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val secret = AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null)
                    val packId = DmStickerPacks.packId(context, pack.pack) ?: run {
                        val triples = pack.stickers.map { st ->
                            Triple(st.id, st.label.ifBlank { st.id }, context.assets.open(st.file).use { it.readBytes() })
                        }
                        val created = AccountClient.stickerPackCreate(secret, pack.title.ifBlank { "大D 角色貼圖" }, triples)
                        runCatching { AccountClient.stickerPackShare(secret, created, true) }
                        DmStickerPacks.save(context, pack.pack, created)
                        created
                    }
                    val msg = org.json.JSONObject().put("kind", "sticker").put("pack", packId).put("sticker", item.id).put("client", newClientId())
                    if (isGroup) AccountClient.groupPost(secret, gid!!, msg) else AccountClient.dmRaw(secret, msg.put("peer", peer))
                }
                panel = 0
                exchange()
            } catch (e: Exception) { error = accountFailure(e) } finally { sending = false }
        }
    }

    // 相簿跟舊版聊天室同一條路：系統相片挑選器（PickMultipleVisualMedia，可多選、限照片）；
    // 影片也是系統挑選器限影片（舊 OpenDocument 在三星會被導到 Voice Recorder，Dylan 2026-12-19 回報）
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.isNotEmpty()) sendPhotos(uris)
    }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) sendVideo(uri)
    }

    // GPS 位置（移植舊聊天室）：當下位置送 kind=location；連續分享用同樣 kind=location、acc 存負值當「即時更新」標記
    // （S1 目前只認 kind=location，不支援 location_live；先由 App 每 20 秒送一次，離開聊天室即停）
    fun postLocation(fix: GeoFix, live: Boolean) {
        scope.launch {
            try {
                val place = fix.place?.takeIf { it.isNotBlank() }
                    ?: withContext(Dispatchers.IO) { reversePlace(context, fix.lat, fix.lon) }.orEmpty()
                val acc = if (live) -(fix.accuracy.toInt() + 1) else fix.accuracy.toInt()
                withContext(Dispatchers.IO) {
                    val secret = AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null)
                    val body = org.json.JSONObject().put("kind", "location")
                        .put("lat", fix.lat).put("lon", fix.lon).put("acc", acc)
                        .put("place", place).put("client", newClientId())
                    if (isGroup) AccountClient.groupPost(secret, gid!!, body) else AccountClient.dmRaw(secret, body.put("peer", peer))
                }
                exchange()
            } catch (e: Exception) { error = accountFailure(e) }
        }
    }
    fun sendLocationFix(fix: GeoFix) {
        if (uploading == null && !sending) {
            uploading = "傳送位置中…".tr
            scope.launch {
                try { postLocation(fix, live = false) } finally { uploading = null }
            }
        }
    }
    LaunchedEffect(account, threadKey) {
        while (isActive && !invalid) {
            if (!sending) exchange()
            delay(if (error == null) 3500 else 12000)
        }
    }
    val lastOther = messages.lastOrNull { it.from != account }?.seq ?: 0
    LaunchedEffect(lastOther) {
        if (lastOther > 0) runCatching {
            val secret = AccountStore.deviceSecret(context) ?: return@runCatching
            if (isGroup) AccountClient.groupRead(secret, gid!!, lastOther)
            else peerRead = AccountClient.markRead(secret, peer, lastOther).peerRead
        }
    }
    // 已讀狀態：群組不顯示（沒有單一對方已讀）；一對一照舊
    fun readState(seq: Int): String? = if (isGroup) null else if (peerRead >= seq) "已讀".tr else "未讀".tr
    val savedName = remember(account, threadKey) { AccountChats.load(context).firstOrNull { it.peer == peer }?.name.orEmpty() }
    val remarkName = remember(account, threadKey) { FriendRemark.load(context)[peer].orEmpty() }
    var srvName by remember(account, threadKey) { mutableStateOf("") }
    LaunchedEffect(account, peer) {
        if (!isGroup) srvName = withContext(Dispatchers.IO) {
            runCatching {
                val s = AccountStore.deviceSecret(context) ?: return@runCatching ""
                runCatching { AccountClient.profile(s) }
                AccountClient.profileOf(s, peer).name
            }.getOrNull().orEmpty()
        }
    }
    val peerName = if (isGroup) (groupInfo?.name?.ifBlank { "群組".tr } ?: "群組".tr) else remarkName.ifBlank {
        srvName.ifBlank {
            messages.lastOrNull { it.from != account && it.name.isNotBlank() }?.name?.takeIf { it.isNotBlank() }
                ?: savedName.ifBlank { peer }
        }
    }
    LaunchedEffect(messages.lastOrNull()?.seq) {
        messages.lastOrNull()?.let { m ->
            if (!isGroup) AccountChats.record(context, peer, if (m.from == account) peerName else m.name, m.text.orEmpty(), m.at, m.from == account)
        }
        if (messages.isNotEmpty()) list.scrollToItem(messages.lastIndex)
    }
    // 本機刪除（長按選單「刪除」）的訊息不顯示；同一人 60 秒內連續照片合成一格泡泡
    val visible = messages.filter { it.seq !in hiddenSeqs }
    // 多張照片合成一格方格泡泡（舊版規則 PhotoAlbum：同一人 60 秒內連續照片、>=2 張；排法 PhotoAlbum.rows）
    val albumData = remember(visible) {
        val albums = HashMap<Int, List<TalkMsg>>()
        val skip = HashSet<Int>()
        var i = 0
        while (i < visible.size) {
            val m = visible[i]
            if (m.kind == "photo" && !m.mediaId.isNullOrBlank()) {
                var j = i + 1
                while (j < visible.size) {
                    val n = visible[j]
                    val prev = visible[j - 1]
                    if (n.kind == "photo" && !n.mediaId.isNullOrBlank() && n.from == m.from && n.at - prev.at in 0..60_000L) j++ else break
                }
                if (j - i >= 2) {
                    albums[m.seq] = visible.subList(i, j).toList()
                    for (k in i + 1 until j) skip += visible[k].seq
                }
                i = j
            } else i++
        }
        albums to skip
    }
    val albumMap = albumData.first
    val albumSkip = albumData.second
    // 連續分享位置：同一個人連續送出、acc<0（即時更新標記）的位置訊息，間隔 60 秒內合成一張「連續分享位置」卡（最新位置）
    val liveData = remember(visible) {
        val groups = HashMap<Int, List<TalkMsg>>()
        val skip = HashSet<Int>()
        var i = 0
        while (i < visible.size) {
            val m = visible[i]
            if (m.kind == "location" && (m.acc ?: 0) < 0) {
                var j = i + 1
                while (j < visible.size) {
                    val n = visible[j]; val p = visible[j - 1]
                    if (n.kind == "location" && (n.acc ?: 0) < 0 && n.from == m.from && n.at - p.at in 0..60_000L) j++ else break
                }
                groups[m.seq] = visible.subList(i, j).toList()
                for (k in i + 1 until j) skip += visible[k].seq
                i = j
            } else i++
        }
        groups to skip
    }
    val liveMap = liveData.first
    val liveSkip = liveData.second
    // 目前同時在連續分享的人（我＋對方；一人以上時 1:1 也支援兩人一起分享 → 顯示共用地圖）
    val activeSharers = run {
        val now = System.currentTimeMillis()
        val out = mutableListOf<Pair<TalkMsg, String>>()
        // 每個分享者（我＋其他人；群組可多人）最後一則即時更新，60 秒內算分享中
        val lastBy = visible.filter { it.kind == "location" && (it.acc ?: 0) < -1 }.groupBy { it.from }
            .mapValues { (_, v) -> v.maxByOrNull { it.seq }!! }
        lastBy.forEach { (sender, msg) ->
            val fresh = now - msg.at < 60_000L
            if (sender == account) { if (liveActive && fresh) out += msg to "我".tr }
            else if (fresh) out += msg to msg.name.ifBlank { peerName }
        }
        out
    }
    val tintOf = { id: String -> listOf(Paper.blue, Paper.green, Paper.gold)[kotlin.math.abs(id.hashCode()) % 3] }
    val wk = listOf("週一", "週二", "週三", "週四", "週五", "週六", "週日")
    val nowMs = System.currentTimeMillis()
    val threadCalls = AccountCallLog.entries.collectAsState().value.filter { e ->
        if (isGroup) (gid != null && e.gid == gid) else (e.peer == peer)
    }
    val lines: List<RoomLine> = buildList {
        // 訊息與每一通電話照時間排在同一串（像 LINE）
        val merged = (visible.map { it.at to (it as Any) } + threadCalls.map { it.at to (it as Any) }).sortedBy { it.first }
        var lastDayKey = ""
        merged.forEachIndexed { idx, pair ->
            val obj = pair.second
            val at = if (obj is TalkMsg) obj.at else (obj as CallLogEntry).at
            val z = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            val dayKey = z.toEpochDay().toString()
            if (dayKey != lastDayKey) {
                lastDayKey = dayKey
                add(RoomLine.Day(chatFormat.dayLabel(at, nowMs) { d -> wk[d] }, "d$dayKey-$idx"))
            }
            if (obj is TalkMsg) {
                val vi = visible.indexOf(obj)
                val prev = visible.getOrNull(vi - 1)
                val next = visible.getOrNull(vi + 1)
                val first = prev == null || prev.from != obj.from || obj.at - prev.at > 180_000
                val lastOfRun = next == null || next.from != obj.from || next.at / 60_000 != obj.at / 60_000
                add(RoomLine.Msg(obj, first, lastOfRun))
            } else if (obj is CallLogEntry) add(RoomLine.Call(obj))
        }
    }
    CompositionLocalProvider(LocalMediaGid provides gid) {
    Column(Modifier.fillMaxSize().background(Paper.ground).themeArt().chatBackdrop().imePadding()) {
        RoomHeader(peerName, if (isGroup) "{0} 人".trf((groupInfo?.members?.size ?: 0) + (groupInfo?.invited?.size ?: 0)) else "",
            onBack = back,
            onCall = { AccountCall.start(context, to = if (isGroup) null else peer, gid = if (isGroup) gid else null, video = false) },
            onVideo = { AccountCall.start(context, to = if (isGroup) null else peer, gid = if (isGroup) gid else null, video = true) },
            onMore = { moreShown = !moreShown },
            showCall = true, showVideo = true, showMore = openRoute != null) {
            if (isGroup) Box(Modifier.size(40.dp).background(Paper.inset, CircleShape).border(1.dp, Paper.line, CircleShape), contentAlignment = Alignment.Center) {
                Label("👥", 17f, Paper.navy, 900, 22f, literal = true)
            } else RoomAvatar(peerName, tintOf(peer), 40)
        }
        if (moreShown && openRoute != null) Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isGroup) PaperPill("群組管理 ›".tr, small = true) {
                moreShown = false
                openRoute(if (groupInfo?.kind == "activity") "manage/team" else "manage/group")
            } else PaperPill("解除好友・封鎖 ›".tr, small = true) { moreShown = false; openRoute("manage") }
            PaperPill("關閉".tr, small = true) { moreShown = false }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize().testTag("liveThread").padding(horizontal = 1.dp),
            state = list, verticalArrangement = Arrangement.Top,
            contentPadding = PaddingValues(bottom = 64.dp)) {
            items(lines, key = { it.key }) { line ->
                when (line) {
                    is RoomLine.Day -> Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Label("── " + line.label + " ──", 12f, Paper.muted, 500, 18f, literal = true)
                    }
                    is RoomLine.Msg -> {
                        val m = line.m
                        val mine = m.from == account
                        // A4（S1 2026-12-19）：別人的訊息帶語言（m.lang）；跟我語言不同時標在名字後面
                        val langTag = if (!mine && m.lang.isNotBlank()) roomLangName(m.lang) else ""
                        val who = if (mine) "我" else m.name.ifBlank { peerName } + (if (langTag.isNotBlank() && langTag != "國語") " · " + langTag else "")
                        // 貼圖：kind=sticker，或只有 emoji 的文字（舊聊天室同一規則：RemoteTalk.isSticker）→ 不畫氣泡、放大 emoji
                        val txt = m.text
                        val album = albumMap[m.seq]
                        val liveGrp = liveMap[m.seq]
                        val senderName = if (mine) "我".tr else m.name.ifBlank { peerName }
                        // 群組系統事件（加入／婉拒／移出）：置中灰字，不畫空白泡泡
                        val sysWho = m.whoName?.takeIf { it.isNotBlank() } ?: m.name.ifBlank { m.who.orEmpty() }.ifBlank { "有人".tr }
                        val sys = when (m.kind) {
                            "created" -> "{0} 建立群組".trf(sysWho)
                            "join" -> "{0} 加入群組".trf(sysWho)
                            "decline" -> "{0} 婉拒加入".trf(sysWho)
                            "leave" -> "{0} 離開群組".trf(sysWho)
                            "remove" -> "{0} 已移出群組".trf(sysWho)
                            "rename" -> "{0} 把群組改名為「{1}」".trf(sysWho, m.text.orEmpty())
                            else -> null
                        }
                        if (m.seq in albumSkip || m.seq in liveSkip) { Box(Modifier.height(0.dp)) }
                        else if (sys != null) Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                            Label("── " + sys + " ──", 12f, Paper.muted, 500, 18f, literal = true)
                        }
                        else if (liveGrp != null) AccountLiveLocationCard(mine, liveGrp, senderName,
                            avatarTint = tintOf(m.from), showAvatar = line.first, showName = line.first,
                            state = if (mine) readState(liveGrp.last().seq) else null,
                            liveActive = if (mine) liveActive else null,
                            reaction = reacts[liveGrp.last().seq],
                            onStop = if (mine) ({ AccountLiveLocationService.stop(context) }) else null,
                            onLongClick = { textMenu = liveGrp.last() })
                        else if (m.kind == "location" && (m.acc ?: 0) < 0) AccountLiveLocationCard(mine, listOf(m), senderName,
                            avatarTint = tintOf(m.from), showAvatar = line.first, showName = line.first,
                            state = if (mine) readState(m.seq) else null,
                            liveActive = if (mine) liveActive else null,
                            onStop = if (mine) ({ AccountLiveLocationService.stop(context) }) else null,
                            onLongClick = { textMenu = m })
                        else if (album != null) PhotoAlbumBubble(mine, album, senderName, avatarTint = tintOf(m.from),
                            showAvatar = line.first, showName = line.first,
                            time = chatFormat.clock(album.last().at).takeIf { line.showTime },
                            state = if (mine) readState(album.last().seq) else null,
                            onEditSend = { f, cap -> sendEditedPhoto(f, cap) },
                            onReply = { replyTo = album.last() },
                            onDelete = { hiddenSeqs = hiddenSeqs + album.map { it.seq } },
                            onRecall = if (mine) ({ recall(album.map { it.seq }) }) else null,
                            layoutMode = albumLayout, onToggleLayout = { albumLayout = (albumLayout + 1) % 3 },
                            react = reacts[album.first().seq], onReact = { e -> applyReact(album.first().seq, e) },
                            onGrid = { mediaGrid = true })
                        else if (m.kind == "photo" && !m.mediaId.isNullOrBlank()) PhotoBubble(mine, m.mediaId!!, senderName, avatarTint = tintOf(m.from),
                            showAvatar = line.first, showName = line.first,
                            time = if (line.showTime) chatFormat.clock(m.at) else null,
                            state = if (mine) readState(m.seq) else null,
                            onEditSend = { f, cap -> sendEditedPhoto(f, cap) },
                            onReply = { replyTo = m },
                            onDelete = { hiddenSeqs = hiddenSeqs + m.seq },
                            onRecall = if (mine) ({ recall(listOf(m.seq)) }) else null,
                            react = reacts[m.seq], onReact = { e -> applyReact(m.seq, e) },
                            onGrid = { mediaGrid = true })
                        else if (m.kind == "video" && !m.mediaId.isNullOrBlank()) DmMediaBubble(mine, "video", m.mediaId!!, m.dur ?: 0,
                            who = senderName, avatarTint = tintOf(m.from), showAvatar = line.first, showName = line.first,
                            time = if (line.showTime) chatFormat.clock(m.at) else null,
                            state = if (mine) readState(m.seq) else null,
                            onReply = { replyTo = m }, onDelete = { hiddenSeqs = hiddenSeqs + m.seq },
                            onRecall = if (mine) ({ recall(listOf(m.seq)) }) else null,
                            react = reacts[m.seq], onReact = { e -> applyReact(m.seq, e) },
                            atMs = m.at.toLong(),   // m.at 已是毫秒（chatFormat.clock 同一單位）
                            onPip = { miniVideoId = m.mediaId }, onGrid = { mediaGrid = true },
                            reopenId = reopenVideoId, onReopened = { reopenVideoId = null })
                        else if (m.kind == "location" && m.lat != null && m.lon != null) AccountLocationCard(mine, m, senderName,
                            avatarTint = tintOf(m.from), showAvatar = line.first, showName = line.first,
                            time = if (line.showTime) chatFormat.clock(m.at) else null,
                            state = if (mine) readState(m.seq) else null,
                            reaction = reacts[m.seq],
                            onLongClick = { textMenu = m })
                        else if (m.kind == "sticker" && !m.pack.isNullOrBlank() && !m.sticker.isNullOrBlank()) PackStickerBubble(mine, m.pack!!, m.sticker!!,
                            who = senderName, avatarTint = tintOf(m.from), showAvatar = line.first, showName = line.first,
                            time = if (line.showTime) chatFormat.clock(m.at) else null,
                            state = if (mine) readState(m.seq) else null)
                        else if (m.kind == "sticker") StickerBubble(mine, m.sticker.orEmpty())
                        else if (!txt.isNullOrBlank() && RemoteTalk.isSticker(txt)) StickerBubble(mine, txt.trim())
                        else RoomBubble(mine = mine, name = who, showName = line.first, showAvatar = line.first && !mine,
                            avatarTint = tintOf(m.from), time = if (line.showTime) chatFormat.clock(m.at) else null,
                            onLongClick = { textMenu = m }, reaction = reacts[m.seq],
                            state = if (mine) readState(m.seq) else null, content = {
                                val ink = if (mine) RoomInk.mineInk else RoomInk.otherInk
                                Column {
                                    Label(m.text.orEmpty(), 16f, ink, 400, 23f, literal = true)
                                    // A4：對方訊息附的譯文（translated）顯示在原文下面
                                    val tr = m.translated
                                    if (!mine && !tr.isNullOrBlank() && tr != m.text) {
                                        Spacer(Modifier.height(4.dp))
                                        Label("譯文".tr, 11.5f, RoomInk.otherInk.copy(alpha = .65f), 700, 16f)
                                        Label(tr, 14f, RoomInk.otherInk.copy(alpha = .85f), 400, 20f, literal = true)
                                    }
                                }
                            })
                    }
                    is RoomLine.Call -> AccountThreadCallCard(line.e)
                    is RoomLine.Queued -> {}
                }
            }
        }
            // 輸入列懸浮在對話上、半透明：讓下面的訊息透出來（Dylan 2026-12-19「輸入信息那一排要穿透，能看見多對話內容」）
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color.Transparent,
                        Paper.ground.copy(alpha = 0.32f), Paper.ground.copy(alpha = 0.66f))))) {
          if (liveActive) {
              Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).clip(RoundedCornerShape(10.dp))
                      .background(Paper.card.copy(alpha = .88f)).padding(horizontal = 10.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically) {
                  Label("📍 " + "連續分享位置".tr + (if (liveUntilMs > 0) " " + chatFormat.clock(liveUntilMs) else ""),
                      11.5f, Paper.muted, 700, 16f, maxLines = 1, modifier = Modifier.weight(1f))
                  Box(Modifier.touch("dm:liveStop") { AccountLiveLocationService.stop(context) }.padding(4.dp)) {
                      Label("停止分享".tr, 11.5f, RoomInk.danger, 700, 16f)
                  }
              }
          }
          uploading?.let {
              Label(it, 13f, Paper.navy, 500, 19f, modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp))
          }
          error?.let {
              Label(it, 13f, RoomInk.danger, 500, 19f, modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp), literal = true)
          }
          // 回覆中的小條（照 LINE 回覆）：顯示對象與預覽，可取消
          replyTo?.let { r ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).clip(RoundedCornerShape(10.dp))
                    .background(Paper.card.copy(alpha = .85f)).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Label("回覆 {0}".trf(if (r.from == account) "我".tr else r.name.ifBlank { peerName }), 11.5f, Paper.muted, 700, 16f)
                Spacer(Modifier.width(8.dp))
                Label(r.text ?: when (r.kind) { "photo" -> "照片".tr; "video" -> "影片".tr; "sticker" -> "貼圖".tr; "location" -> "位置".tr; else -> r.kind }, 12f, Paper.navy, 400, 17f,
                    modifier = Modifier.weight(1f), maxLines = 1)
                Box(Modifier.size(26.dp).touch("dm:replyCancel") { replyTo = null }, contentAlignment = Alignment.Center) {
                    Label("✕", 13f, Paper.muted, 500, literal = true)
                }
            }
          }
          // 輸入列（照 LINE）：左「＋」選單｜中間圓角輸入框｜右「☺」貼圖（打字時變「傳送」）
          if (!invalid) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).heightIn(min = 64.dp),
              verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Box(Modifier.size(42.dp).clip(CircleShape)
                      .background(if (panel == 2) Paper.sel.copy(alpha = .92f) else Paper.card.copy(alpha = .70f), CircleShape)
                      .border(1.dp, if (panel == 2) Paper.gold else Paper.line, CircleShape)
                      .touch("account:plus") { panel = if (panel == 2) 0 else 2 },
                  contentAlignment = Alignment.Center) { Label("＋", 22f, Paper.navy, 500, literal = true) }
              Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(Paper.round(22.dp))
                      .background(Paper.card.copy(alpha = .70f), Paper.round(22.dp))
                      .border(1.dp, if (panel != 0) Paper.gold else Paper.line.copy(alpha = .50f), Paper.round(22.dp))
                      .padding(horizontal = 14.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically) {
                  BasicTextField(draft, { draft = it.take(2000); if (it.isNotEmpty() && panel != 0) panel = 0 },
                      Modifier.fillMaxWidth().testTag("account:message"), maxLines = 4,
                      textStyle = TextStyle(color = Paper.navy, fontSize = 16.sp, lineHeight = 23.sp),
                      cursorBrush = SolidColor(Paper.navy),
                      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                      keyboardActions = KeyboardActions(onSend = { send() }),
                      decorationBox = { field ->
                          if (draft.isEmpty()) Label("輸入訊息".tr, 16f, Paper.muted, 400, 23f)
                          field()
                      })
              }
              if (draft.isNotBlank()) {
                  Box(Modifier.heightIn(min = 48.dp).clip(Paper.round(22.dp)).background(Paper.navy, Paper.round(22.dp))
                          .touch("account:send") { send() }.padding(horizontal = 16.dp),
                      contentAlignment = Alignment.Center) { Label("傳送".tr, 15f, Paper.card, 900, 21f) }
              } else {
                  Box(Modifier.size(42.dp).clip(CircleShape)
                          .background(if (panel == 1) Paper.sel.copy(alpha = .92f) else Paper.card.copy(alpha = .70f), CircleShape)
                          .border(1.dp, if (panel == 1) Paper.gold else Paper.line, CircleShape)
                          .touch("account:stickers") { panel = if (panel == 1) 0 else 1 },
                      contentAlignment = Alignment.Center) { Label("☺", 24f, Paper.navy, 400, literal = true) }
              }
          }
            }
            if (activeSharers.size >= 2) {
                Box(Modifier.align(Alignment.TopCenter).padding(top = 8.dp)) { LiveSharingMapCard(activeSharers) }
            }
            // 子母畫面懸浮播放器（Dylan 2026-12-19「子母畫面＝畫面縮小懸浮」）：浮在對話右下、可關／可放大回全螢幕
            miniVideoId?.let { id ->
                MiniVideoPlayer(context, id, maxWidth, maxHeight,
                    onExpand = { miniVideoId = null; reopenVideoId = id },
                    onClose = { miniVideoId = null })
            }
        }
        // 文字訊息長按：表情／點讚列＋刪除、回覆、回收（自己的）
        textMenu?.let { tm ->
            val own = tm.from == account
            DmMessageMenu(
                showRecall = false, currentEmoji = reacts[tm.seq],
                onEmoji = { e ->
                    applyReact(tm.seq, if (reacts[tm.seq] == e) "" else e)
                    textMenu = null
                },
                onDismiss = { textMenu = null },
                items = buildList {
                    add("複製" to "⧉"); add("刪除" to "🗑"); add("回覆" to "↩")
                    if (own && !isGroup) add("回收" to "⟲")
                },
                onAction = { k ->
                    textMenu = null
                    when (k) {
                        "複製" -> {
                            runCatching {
                                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                cm.setPrimaryClip(android.content.ClipData.newPlainText("text", tm.text.orEmpty()))
                                android.widget.Toast.makeText(context, "已複製".tr, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                        "刪除" -> hiddenSeqs = hiddenSeqs + tm.seq
                        "回覆" -> replyTo = tm
                        "回收" -> recall(listOf(tm.seq))
                    }
                })
        }
        // 貼圖面板（LINE 式：在輸入列下面；ChatStore.STICKERS 跟舊聊天室同一套）
        if (!invalid && panel == 1) {
            val ps = Paper.round(18.dp)
            Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp)
                    .clip(ps).background(Paper.card, ps).border(1.dp, Paper.line, ps).padding(vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label("貼圖".tr, 13.5f, Paper.navy, 900, 19f, modifier = Modifier.weight(1f))
                    PaperPill("關閉".tr, small = true) { panel = 0 }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperPill("表情".tr, small = true) { stickerTab = 0 }
                    PaperPill("大D 角色".tr, small = true) { stickerTab = 1 }
                }
                Spacer(Modifier.height(6.dp))
                Column(Modifier.heightIn(max = 208.dp).verticalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
                    if (stickerTab == 0) {
                        ChatStore.STICKERS.chunked(4).forEach { row ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { emoji ->
                                    Box(Modifier.weight(1f).aspectRatio(1f).clip(Paper.round(14.dp)).background(Paper.inset)
                                        .border(1.dp, Paper.line, Paper.round(14.dp))
                                        .touch("account:sticker:" + emoji) { sendSticker(emoji); panel = 0 },
                                        contentAlignment = Alignment.Center) { Label(emoji, 30f, Paper.navy, 400, literal = true) }
                                }
                                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    } else {
                        // 大D 角色貼圖（15 包→3 包×8）：一排 4 個、跟著 LINE 大小（1/4 寬）
                        val packs = remember { CharacterStickers.packs(context) }
                        packs.forEach { pk ->
                            Label(pk.title, 12.5f, Paper.navy, 900, 18f)
                            pk.stickers.chunked(4).forEach { row ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    row.forEach { item ->
                                        val img = remember(item.file) { CharacterStickers.bitmap(context, item.file)?.asImageBitmap() }
                                        Box(Modifier.weight(1f).aspectRatio(1f).touch("account:pack:" + item.id) { sendPackSticker(pk, item) },
                                            contentAlignment = Alignment.Center) {
                                            if (img != null) Image(img, item.label, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                        }
                                    }
                                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
            }
        }
        // 「＋」選單：照舊版聊天室的 ChatPlusSheet（最新照片可多選＋相機＋查看全部 App 內相簿、下面一列列功能）
        if (!invalid && panel == 2) {
            ChatPlusSheet(
                camera = true,
                onSendPhotos = { uris -> sendPhotos(uris) },
                onSeeAll = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onDismiss = { panel = 0 },
            ) { seeAll ->
                // A19（S1 2026-12-19 已做）：群組與一對一都支援照片／影片（群組走 /v1/talk/groups/<gid>/media）
                PlusRow("🖼", PlusTint.photo, "照片".tr, seeAll)
                PlusRow("🎬", PlusTint.photo, "影片".tr) {
                    panel = 0
                    pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                }
                PlusRow("📍", PlusTint.place, "位置分享".tr) { panel = 0; locDialog = true }
                PlusDivider()
                PlusRow("☺", PlusTint.photo, "貼圖".tr) { panel = 1 }
            }
        }
        // 九宮格：列出這段對話所有照片（Dylan 2026-12-19），點一張開全螢幕檢視（可左右滑）
        if (locDialog) LocationShareDialog(onDismiss = { locDialog = false },
            onSend = { fix -> sendLocationFix(fix); true },
            onLive = { dur -> AccountLiveLocationService.start(context, peer, account, dur.durationMs ?: -1L, gid = gid ?: ""); locDialog = false },
            onSendNow = { fix -> sendLocationFix(fix) })
        if (mediaGrid) MediaGridOverlay(
            media = messages.filter { (it.kind == "photo" || it.kind == "video") && !it.mediaId.isNullOrBlank() },
            title = peerName, onClose = { mediaGrid = false })
        // 面板開著時多留一點底，避開底欄中央凸起的「大D」鈕
        Spacer(Modifier.height(if (panel != 0) 22.dp else 12.dp))
    }
    }
}


private fun newClientId() = UUID.randomUUID().toString().replace("-", "")

private fun durText(sec: Int) = "%d:%02d".format(sec / 60, sec % 60)

private fun jpegThumb(bmp: Bitmap, max: Int = 320): ByteArray {
    val s = minOf(max.toFloat() / bmp.width, max.toFloat() / bmp.height, 1f)
    val out = if (s < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1),
        (bmp.height * s).toInt().coerceAtLeast(1), true) else bmp
    val bos = java.io.ByteArrayOutputStream()
    out.compress(Bitmap.CompressFormat.JPEG, 82, bos)
    if (out !== bmp) out.recycle()
    return bos.toByteArray()
}

/** 讀相簿照片：依 EXIF 轉正、最長邊縮到 2560、壓 JPEG 88，回（原圖 bytes, 320px 縮圖）。 */
private fun normalizePhoto(cr: android.content.ContentResolver, uri: Uri): Pair<ByteArray, ByteArray> {
    val raw = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: error("讀不到照片".tr)
    val orient = runCatching {
        cr.openInputStream(uri)?.use { s ->
            android.media.ExifInterface(s).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)
        }
    }.getOrNull() ?: android.media.ExifInterface.ORIENTATION_NORMAL
    val m = android.graphics.Matrix()
    when (orient) {
        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
        android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
        android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
        android.media.ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
        android.media.ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
    }
    val turned = if (!m.isIdentity) Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true) else raw
    if (turned !== raw) raw.recycle()
    val big = maxOf(turned.width, turned.height)
    val out = if (big > 2560) Bitmap.createScaledBitmap(turned, (turned.width * 2560f / big).toInt().coerceAtLeast(1),
        (turned.height * 2560f / big).toInt().coerceAtLeast(1), true) else turned
    if (out !== turned) turned.recycle()
    val bos = java.io.ByteArrayOutputStream()
    out.compress(Bitmap.CompressFormat.JPEG, 88, bos)
    val th = jpegThumb(out)
    out.recycle()
    return bos.toByteArray() to th
}

/** 編輯後的照片檔（已轉正 JPEG）：最長邊縮 2560、壓 JPEG 88，回（原圖 bytes, 320px 縮圖）。 */
private fun normalizePhotoBytes(raw: ByteArray): Pair<ByteArray, ByteArray> {
    val turned = decodeWithExif(raw) ?: error("讀不到照片".tr)
    val big = maxOf(turned.width, turned.height)
    val out = if (big > 2560) Bitmap.createScaledBitmap(turned, (turned.width * 2560f / big).toInt().coerceAtLeast(1),
        (turned.height * 2560f / big).toInt().coerceAtLeast(1), true) else turned
    if (out !== turned) turned.recycle()
    val bos = java.io.ByteArrayOutputStream()
    out.compress(Bitmap.CompressFormat.JPEG, 88, bos)
    val th = jpegThumb(out)
    out.recycle()
    return bos.toByteArray() to th
}

/** 解照片 bytes：依 EXIF 轉正（別支手機傳來的照片也可能帶轉向）。 */
private fun decodeWithExif(bytes: ByteArray): Bitmap? {
    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val orient = runCatching {
        android.media.ExifInterface(java.io.ByteArrayInputStream(bytes))
            .getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)
    }.getOrNull() ?: android.media.ExifInterface.ORIENTATION_NORMAL
    val m = android.graphics.Matrix()
    when (orient) {
        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
        android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
        android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
    }
    if (m.isIdentity) return bmp
    val out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    bmp.recycle()
    return out
}

private fun thumbJpeg(bytes: ByteArray): ByteArray? = runCatching {
    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    try { jpegThumb(bmp) } finally { bmp.recycle() }
}.getOrNull()

/** 貼圖包上傳到主機後記住 pack_id（同一個內建包只上傳一次）。 */
object DmStickerPacks {
    fun packId(c: Context, key: String): String? =
        c.getSharedPreferences("dm_sticker_packs", 0).getString(key, null)?.takeIf { it.isNotBlank() }
    fun save(c: Context, key: String, id: String) {
        c.getSharedPreferences("dm_sticker_packs", 0).edit().putString(key, id).apply()
    }
}

/** A14／A12 的媒體與貼圖快取（記憶體＋cacheDir/dm_media）。 */
object DmMediaCache {
    private val mem = HashMap<String, Bitmap>()
    private fun file(c: Context, key: String) = java.io.File(c.cacheDir, "dm_media/" + key.replace('/', '_'))
    fun get(c: Context, key: String): Bitmap? = mem[key] ?: runCatching {
        val f = file(c, key)
        if (!f.isFile) return@runCatching null
        decodeWithExif(f.readBytes())?.also { mem[key] = it }
    }.getOrNull()
    fun put(c: Context, key: String, bytes: ByteArray): Bitmap? = runCatching {
        val bmp = decodeWithExif(bytes) ?: return@runCatching null
        file(c, key).apply { parentFile?.mkdirs(); writeBytes(bytes) }
        mem[key] = bmp
        bmp
    }.getOrNull()
}

/** A19（S1 2026-12-19）：群組聊天室的媒體走 /v1/talk/groups/<gid>/media；一對一走 /v1/accounts/dm/media。
 *  用 CompositionLocal 把目前聊天室的 gid 傳給底下媒體元件（照片泡泡、影片、九宮格、全螢幕檢視），不用改一堆簽章；
 *  快取 key／檔名前綴 g<gid>_，避免不同群組的 media_id 撞在一起。 */
internal val LocalMediaGid = staticCompositionLocalOf<String?> { null }
private fun mediaKey(id: String, gid: String?, suffix: String): String =
    "dm_" + (if (gid.isNullOrBlank()) "" else "g" + gid + "_") + id + "_" + suffix
private fun mediaFile(context: Context, gid: String?, name: String): java.io.File =
    java.io.File(context.cacheDir, "dm_media/" + (if (gid.isNullOrBlank()) "" else "g" + gid + "_") + name)
private suspend fun accountMediaBytes(secret: String, id: String, thumb: Boolean, gid: String?): ByteArray =
    if (gid.isNullOrBlank()) AccountClient.dmMediaBytes(secret, id, thumb) else AccountClient.groupMediaBytes(secret, gid, id, thumb)

/** 下載主機影片原檔到 cache（播放／分享／下載共用）。 */
private suspend fun ensureVideoFile(context: Context, mediaId: String, gid: String? = null): java.io.File? = withContext(Dispatchers.IO) {
    runCatching {
        val f = mediaFile(context, gid, "play_" + mediaId + ".mp4")
        if (f.isFile && f.length() > 0) return@runCatching f
        val secret = AccountStore.deviceSecret(context) ?: return@runCatching null
        f.parentFile?.mkdirs()
        f.writeBytes(accountMediaBytes(secret, mediaId, false, gid))
        f
    }.getOrNull()
}

/** 分享一支影片檔（複製到 cache/share 再開系統分享）。 */
private fun shareVideoFile(context: android.content.Context, file: java.io.File) {
    runCatching {
        val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
        val out = java.io.File(dir, "dylan-video-" + file.nameWithoutExtension.takeLast(10) + ".mp4")
        file.copyTo(out, overwrite = true)
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", out)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(send, "分享".tr).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { android.widget.Toast.makeText(context, "失敗".tr, android.widget.Toast.LENGTH_SHORT).show() }
}

/** 把影片存到手機 Movies/Dylan（Android 10+ 走 MediaStore，不用權限）。 */
private fun saveVideoToDevice(context: android.content.Context, src: java.io.File): Boolean = runCatching {
    val name = "dylan-video-" + System.currentTimeMillis() + ".mp4"
    if (android.os.Build.VERSION.SDK_INT >= 29) {
        val cv = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, name)
            put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(android.provider.MediaStore.Video.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_MOVIES + "/Dylan")
            put(android.provider.MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv)
            ?: return@runCatching false
        context.contentResolver.openOutputStream(uri)?.use { src.inputStream().copyTo(it) }
        cv.clear()
        cv.put(android.provider.MediaStore.Video.Media.IS_PENDING, 0)
        context.contentResolver.update(uri, cv, null, null)
        true
    } else {
        @Suppress("DEPRECATION")
        val dir = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES), "Dylan").apply { mkdirs() }
        src.copyTo(java.io.File(dir, name), overwrite = true)
        true
    }
}.getOrDefault(false)

/** 分享照片檔（1 張 ACTION_SEND、多張 ACTION_SEND_MULTIPLE）：複製到 cache/share（FileProvider 只開這個資料夾）。 */
private fun shareFiles(context: android.content.Context, files: List<java.io.File>) {
    if (files.isEmpty()) return
    runCatching {
        val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
        val uris = files.mapIndexed { i, f ->
            val out = java.io.File(dir, "dylan-photo-" + i + "-" + f.nameWithoutExtension.takeLast(10) + ".jpg")
            f.copyTo(out, overwrite = true)
            androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", out)
        }
        val send = if (uris.size == 1) android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(android.content.Intent.EXTRA_STREAM, uris[0])
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"
            putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, ArrayList(uris))
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(send, "分享".tr).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { android.widget.Toast.makeText(context, "失敗".tr, android.widget.Toast.LENGTH_SHORT).show() }
}

/**
 * 長按照片的選單（Dylan 2026-12-19）：依我們自己的功能——刪除、回覆、分享、存相簿、回收（收回，只有自己的訊息）。
 * 深色圓角一格，白色圖示＋字。
 */
@Composable private fun DmMessageMenu(showRecall: Boolean, currentEmoji: String?, onEmoji: (String) -> Unit,
                                      onDismiss: () -> Unit, items: List<Pair<String, String>>? = null,
                                      onAction: (String) -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().touch("dm:menuDim") { onDismiss() }, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // 照片表情／點讚列（Dylan 2026-12-19：照片的表情功能要保留；目前本機保存，後端見 A15）
                Row(Modifier.clip(Paper.pill).background(Paper.card).padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("❤️", "👍", "😍", "😂", "😮", "😢").forEach { e ->
                        val on = currentEmoji == e
                        Box(Modifier.size(40.dp).clip(CircleShape)
                                .background(if (on) Paper.sel else Paper.card)
                                .then(if (on) Modifier.border(1.5.dp, Paper.gold, CircleShape) else Modifier)
                                .touch("dm:emoji:" + e) { onEmoji(e) },
                            contentAlignment = Alignment.Center) { Label(e, 22f, Paper.navy, 400, 26f, literal = true) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                val rows = items ?: buildList {
                    add("複製" to "⧉"); add("刪除" to "🗑"); add("回覆" to "↩"); add("分享" to "⇪"); add("存相簿" to "⤓")
                    if (showRecall) add("回收" to "⟲")
                }
                Row(Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFF2B2B2B)).padding(vertical = 10.dp, horizontal = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    rows.forEach { (k, g) ->
                        Column(Modifier.width(66.dp).clip(RoundedCornerShape(10.dp)).touch("dm:menu:" + k) { onAction(k) }
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Label(g, 20f, Color.White, 500, 24f, literal = true)
                            Label(k, 11.5f, Color.White.copy(alpha = .92f), 500, 15f)
                        }
                    }
                }
            }
        }
    }
}

/** 子母畫面：懸浮在對話上的小播放器（Dylan 2026-12-19「畫面縮小懸浮」；「懸浮畫面要倒角且能隨意移動」）：
 *  16dp 圓角、可拖曳到對話區域任意位置（限制不超出）、點畫面播放/暫停、✕ 關、⤢ 放大回全螢幕。 */
@Composable private fun MiniVideoPlayer(context: Context, mediaId: String, containerW: Dp, containerH: Dp,
                                       onExpand: () -> Unit, onClose: () -> Unit) {
    val mgid = LocalMediaGid.current
    var file by remember(mediaId) { mutableStateOf<java.io.File?>(null) }
    val mpRef = remember { mutableStateOf<android.media.MediaPlayer?>(null) }
    val density = LocalDensity.current
    val wDp = 140.dp
    val hDp = 140.dp * 16f / 9f
    val shape = RoundedCornerShape(16.dp)
    val maxX = (with(density) { containerW.toPx() } - with(density) { wDp.toPx() }).coerceAtLeast(0f)
    val maxY = (with(density) { containerH.toPx() } - with(density) { hDp.toPx() }).coerceAtLeast(0f)
    var pos by remember(mediaId) {
        mutableStateOf(Offset(maxX, (maxY - with(density) { 70.dp.toPx() }).coerceAtLeast(0f)))
    }
    LaunchedEffect(mediaId) {
        val cached = mediaFile(context, mgid, "video_" + mediaId + ".mp4")
        file = if (cached.isFile && cached.length() > 0) cached else ensureVideoFile(context, mediaId, mgid)
    }
    DisposableEffect(Unit) { onDispose { runCatching { mpRef.value?.release() }; mpRef.value = null } }
    Box(Modifier.offset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }
        .size(wDp, hDp)
        .clip(shape)
        .background(Color.Black)
        .pointerInput(mediaId, maxX, maxY) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = true)
                var last = down.position
                var moved = false
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                    val d = ch.position - last
                    last = ch.position
                    if (!moved && (ch.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                    if (moved) {
                        ch.consume()
                        pos = Offset((pos.x + d.x).coerceIn(0f, maxX), (pos.y + d.y).coerceIn(0f, maxY))
                    }
                }
                if (!moved) {
                    val mp = mpRef.value ?: return@awaitEachGesture
                    runCatching { if (mp.isPlaying) mp.pause() else mp.start() }
                }
            }
        }, contentAlignment = Alignment.Center) {
        val f = file
        if (f != null) {
            // 用 TextureView＋MediaPlayer（不用 VideoView/SurfaceView）：SurfaceView 圓角裁不出來，TextureView 可以
            key(f.path) {
                AndroidView(factory = { ctx ->
                    android.view.TextureView(ctx).apply {
                        clipToOutline = true
                        outlineProvider = object : android.view.ViewOutlineProvider() {
                            override fun getOutline(view: android.view.View, outline: android.graphics.Outline) {
                                outline.setRoundRect(0, 0, view.width, view.height, 16f * ctx.resources.displayMetrics.density)
                            }
                        }
                        surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(st: android.graphics.SurfaceTexture, w: Int, h: Int) {
                                runCatching {
                                    val mp = android.media.MediaPlayer()
                                    mp.setDataSource(f.path)
                                    mp.setSurface(android.view.Surface(st))
                                    mp.isLooping = true
                                    mp.setVideoScalingMode(android.media.MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                                    mp.setOnPreparedListener { it.start() }
                                    mp.prepareAsync()
                                    mpRef.value = mp
                                }
                            }
                            override fun onSurfaceTextureSizeChanged(st: android.graphics.SurfaceTexture, w: Int, h: Int) {}
                            override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture): Boolean {
                                runCatching { mpRef.value?.release() }; mpRef.value = null; return true
                            }
                            override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) {}
                        }
                    }
                }, modifier = Modifier.fillMaxSize().clip(shape))
            }
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Label("載入中…".tr, 11f, Paper.card, 500, 15f) }
        }
        Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(34.dp).clip(CircleShape)
                .background(Color.Black.copy(alpha = .55f)).touch("dm:miniClose") { onClose() },
            contentAlignment = Alignment.Center) { Label("✕", 15f, Color.White, 600, 18f, literal = true) }
        // 回復（放大回全螢幕）鈕加大，改用 Canvas 畫雙向斜箭頭（字型 ⤢ 太小，Dylan 2026-12-19「懸浮回復鈕 icon 太小」）
        Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).size(46.dp).clip(CircleShape)
                .background(Color.Black.copy(alpha = .60f)).touch("dm:miniExpand") { onExpand() },
            contentAlignment = Alignment.Center) { ExpandGlyph(26.dp) }
    }
}

/** 九宮格（Dylan 2026-12-19 貼的參考截圖）：白底；頂部 ←＋聊天名稱＋「選擇」；分頁「照片・影片／連結／檔案」；
 *  照片與影片依「yyyy年MM月」分組、3 欄正方形縮圖（1px 間距）、影片左下 ▶＋右下 mm:ss；點照片開全螢幕檢視、點影片播放；
 *  「選擇」可多選後分享。 */
@Composable private fun MediaGridOverlay(media: List<TalkMsg>, title: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val mgid = LocalMediaGid.current
    val scope = rememberCoroutineScope()
    val sorted = remember(media) { media.sortedByDescending { it.at } }
    val thumbs = remember(sorted) { mutableStateMapOf<String, Bitmap>() }
    var viewer by remember { mutableStateOf<Pair<List<java.io.File>, Int>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    // 剛打開的 400ms 內不吃點擊（影片頁 ▦ 與這裡「選擇」座標重疊，同一個點擊會誤觸選取模式）
    val gridOpenedAt = remember { android.os.SystemClock.uptimeMillis() }
    val selected = remember { mutableStateListOf<String>() }
    var videoOpen by remember { mutableStateOf<String?>(null) }
    var videoFile by remember { mutableStateOf<java.io.File?>(null) }
    val monthFmt = remember { java.text.SimpleDateFormat("yyyy年MM月", java.util.Locale.getDefault()) }
    val groups = remember(sorted) { sorted.groupBy { monthFmt.format(java.util.Date(it.at.toLong())) } }
    val photoIds = remember(sorted) { sorted.filter { it.kind == "photo" }.mapNotNull { it.mediaId } }
    LaunchedEffect(sorted) {
        sorted.forEach { m ->
            val id = m.mediaId ?: return@forEach
            if (thumbs.containsKey(id)) return@forEach
            val key = mediaKey(id, mgid, "thumb")
            val bmp = DmMediaCache.get(context, key) ?: withContext(Dispatchers.IO) {
                runCatching {
                    val secret = AccountStore.deviceSecret(context) ?: return@runCatching null
                    DmMediaCache.put(context, key, accountMediaBytes(secret, id, true, mgid))
                }.getOrNull()
            }
            if (bmp != null) thumbs[id] = bmp
        }
    }
    LaunchedEffect(videoOpen) {
        videoFile = null
        videoOpen?.let { videoFile = ensureVideoFile(context, it, mgid) }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.White)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(52.dp).touch("dm:gridClose") {
                        if (selecting) { selecting = false; selected.clear() } else onClose()
                    }, contentAlignment = Alignment.Center) { Label("←", 28f, Color(0xFF111111), 500, 32f, literal = true) }
                    Label(title, 17f, Color(0xFF111111), 700, 22f, modifier = Modifier.weight(1f), maxLines = 1)
                    Box(Modifier.touch("dm:gridSelect") {
                        if (android.os.SystemClock.uptimeMillis() - gridOpenedAt < 400) return@touch
                        if (selecting) { selecting = false; selected.clear() } else selecting = true
                    }.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Label(if (selecting) "取消".tr else "選擇".tr, 15f, Color(0xFF111111), 500, 20f)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Column {
                        Label("照片・影片".tr, 14f, Color(0xFF111111), 700, 20f)
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.width(64.dp).height(2.dp).background(Color(0xFF111111)))
                    }
                    Label("連結".tr, 14f, Color(0xFF9AA0A6), 400, 20f)
                    Label("檔案".tr, 14f, Color(0xFF9AA0A6), 400, 20f)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFEAEAEA)))
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (sorted.isEmpty()) {
                        Label("還沒有照片".tr, 14f, Color(0xFF888888), 500, 20f, modifier = Modifier.align(Alignment.Center))
                    } else {
                        LazyColumn(Modifier.fillMaxSize()) {
                            groups.forEach { (month, items) ->
                                item(key = "h" + month) {
                                    Box(Modifier.fillMaxWidth().padding(start = 8.dp, top = 12.dp, bottom = 6.dp)) {
                                        Label(month, 13f, Color(0xFF555555), 500, 18f, literal = true)
                                    }
                                }
                                items(items.chunked(3)) { row ->
                                    Row(Modifier.fillMaxWidth()) {
                                        row.forEach { m ->
                                            val id = m.mediaId.orEmpty()
                                            Box(Modifier.weight(1f).aspectRatio(1f).padding(0.5.dp).background(Color(0xFFF2F2F2)).touch("dm:grid:" + id) {
                                                if (selecting) {
                                                    if (selected.contains(id)) selected.remove(id) else selected.add(id)
                                                    return@touch
                                                }
                                                if (m.kind == "video") { videoOpen = id; return@touch }
                                                if (loading) return@touch
                                                loading = true
                                                scope.launch {
                                                    val fs = photoIds.mapNotNull { ensureFullFile(context, it, mgid) }
                                                    loading = false
                                                    if (fs.isNotEmpty()) {
                                                        val start = photoIds.indexOf(id).coerceAtLeast(0).coerceAtMost(fs.size - 1)
                                                        viewer = fs to start
                                                    }
                                                }
                                            }) {
                                                val bmp = thumbs[id]
                                                if (bmp != null) Image(bmp.asImageBitmap(), "照片".tr, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                                if (m.kind == "video") {
                                                    val sec = m.dur ?: 0
                                                    Box(Modifier.align(Alignment.BottomStart).padding(start = 4.dp, bottom = 4.dp).clip(CircleShape)
                                                        .background(Color.Black.copy(alpha = .35f)).padding(horizontal = 4.dp, vertical = 1.dp)) {
                                                        Label("▶", 11f, Color.White, 700, 14f, literal = true)
                                                    }
                                                    Label("%02d:%02d".format(sec / 60, sec % 60), 12f, Color.White, 600, 15f, literal = true,
                                                        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 5.dp, bottom = 5.dp))
                                                }
                                                if (selecting) {
                                                    val on = selected.contains(id)
                                                    Box(Modifier.align(Alignment.TopStart).padding(5.dp).size(22.dp).clip(CircleShape)
                                                        .background(if (on) Color(0xFF1A73E8) else Color.Black.copy(alpha = .25f))
                                                        .border(1.5.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
                                                        if (on) Label("✓", 13f, Color.White, 700, 16f, literal = true)
                                                    }
                                                }
                                            }
                                        }
                                        repeat(3 - row.size) { Spacer(Modifier.weight(1f).aspectRatio(1f)) }
                                    }
                                }
                            }
                        }
                    }
                    if (loading) Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = .6f))
                        .padding(horizontal = 16.dp, vertical = 10.dp)) { Label("載入中…".tr, 13f, Color.White, 500, 18f) }
                }
                if (selecting) {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Label("已選取 {0}".trf(selected.size.toString()), 14f, Color(0xFF333333), 500, 20f, modifier = Modifier.weight(1f))
                        Box(Modifier.clip(RoundedCornerShape(20.dp)).background(if (selected.isEmpty()) Color(0xFFDDDDDD) else Color(0xFF1A73E8)).touch("dm:gridShare") {
                            if (selected.isEmpty()) return@touch
                            val ids = selected.toList()
                            scope.launch {
                                val fs = ids.mapNotNull { id ->
                                    val m = sorted.firstOrNull { it.mediaId == id }
                                    if (m?.kind == "video") ensureVideoFile(context, id, mgid) else ensureFullFile(context, id, mgid)
                                }
                                if (fs.isNotEmpty()) shareFiles(context, fs)
                            }
                        }.padding(horizontal = 18.dp, vertical = 8.dp)) { Label("分享".tr, 14f, Color.White, 700, 19f) }
                    }
                } else if (sorted.isNotEmpty()) { Spacer(Modifier.navigationBarsPadding()) }
            }
            // 點九宮格裡的影片 → 全螢幕播放（← 返回）
            videoOpen?.let { id ->
                Dialog(onDismissRequest = { videoOpen = null }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
                    Box(Modifier.fillMaxSize().background(Color.Black)) {
                        val vf = videoFile
                        if (vf != null) AndroidView(factory = { ctx -> VideoView(ctx).apply { setVideoPath(vf.path); setOnPreparedListener { it.start() } } }, modifier = Modifier.fillMaxSize())
                        else Label("載入中…".tr, 13f, Paper.card, 500, 19f, modifier = Modifier.align(Alignment.Center))
                        Row(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(56.dp).touch("dm:gridVideoBack") { videoOpen = null }, contentAlignment = Alignment.Center) {
                                Label("←", 30f, Color.White, 500, 34f, literal = true)
                            }
                        }
                    }
                }
            }
        }
    }
    viewer?.let { (fs, start) -> ChatPhotoViewer(fs, start, title, onDismiss = { viewer = null }, onGrid = { viewer = null }) }
}

/** 雙向斜箭頭（放大回全螢幕）圖示：Canvas 自畫，粗線比字型 ⤢ 清楚。 */
@Composable private fun ExpandGlyph(size: Dp, color: Color = Color.White) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.14f
        // 右上箭頭
        drawLine(color, Offset(s * 0.26f, s * 0.74f), Offset(s * 0.74f, s * 0.26f), sw, StrokeCap.Round)
        drawLine(color, Offset(s * 0.74f, s * 0.26f), Offset(s * 0.42f, s * 0.26f), sw, StrokeCap.Round)
        drawLine(color, Offset(s * 0.74f, s * 0.26f), Offset(s * 0.74f, s * 0.58f), sw, StrokeCap.Round)
        // 左下箭頭
        drawLine(color, Offset(s * 0.26f, s * 0.74f), Offset(s * 0.58f, s * 0.74f), sw, StrokeCap.Round)
        drawLine(color, Offset(s * 0.26f, s * 0.74f), Offset(s * 0.26f, s * 0.42f), sw, StrokeCap.Round)
    }
}

/** 放大影片頁底部白色圖示按鈕（刪除／分享／下載）。 */
@Composable private fun VidBottomBtn(glyph: String, tag: String, onClick: () -> Unit) {
    Box(Modifier.size(52.dp).clip(CircleShape).touch(tag) { onClick() }, contentAlignment = Alignment.Center) {
        Label(glyph, 24f, Color.White, 500, 28f, literal = true)
    }
}

/** 毫秒 → m:ss（播放進度條用）。 */
private fun mmss(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0)
    return (t / 60).toString() + ":" + (t % 60).toString().padStart(2, '0')
}

/** 照片表情回應（本機保存，SharedPreferences `dm_reacts_<peer>`）。 */
private fun loadReactMap(c: Context, peer: String): Map<Int, String> = runCatching {
    c.getSharedPreferences("dm_reacts_" + peer, Context.MODE_PRIVATE).all.mapNotNull { (k, v) ->
        val seq = k.toIntOrNull() ?: return@mapNotNull null
        val e = v as? String ?: return@mapNotNull null
        if (e.isBlank()) null else seq to e
    }.toMap()
}.getOrDefault(emptyMap())

private fun putReact(c: Context, peer: String, seq: Int, emoji: String): Map<Int, String> {
    val p = c.getSharedPreferences("dm_reacts_" + peer, Context.MODE_PRIVATE)
    p.edit().apply { if (emoji.isBlank()) remove(seq.toString()) else putString(seq.toString(), emoji) }.apply()
    return loadReactMap(c, peer)
}

/** 把主機的一整份 reacts 寫回本機快取（離線時先顯示上次的）。 */
private fun saveReactMap(c: Context, key: String, map: Map<Int, String>) {
    val p = c.getSharedPreferences("dm_reacts_" + key, Context.MODE_PRIVATE)
    val ed = p.edit().clear()
    map.forEach { (seq, e) -> if (e.isNotBlank()) ed.putString(seq.toString(), e) }
    ed.apply()
}

/** 主機 reacts：{seq: {contact: emoji}} → 這則顯示的表情（我先、沒有就取別人的）。 */
private fun reactsFromObject(o: org.json.JSONObject?, me: String): Map<Int, String> = runCatching {
    val out = HashMap<Int, String>()
    if (o != null) for (k in o.keys()) {
        val seq = k.toIntOrNull() ?: continue
        val m = o.optJSONObject(k) ?: continue
        val pick = m.optString(me).ifBlank { m.keys().asSequence().map { m.optString(it) }.firstOrNull().orEmpty() }
        if (pick.isNotBlank()) out[seq] = pick
    }
    out
}.getOrDefault(emptyMap())

private fun reactsOf(m: Map<Int, Map<String, String>>, me: String): Map<Int, String> =
    m.mapNotNull { (seq, who) ->
        val pick = who[me]?.takeIf { it.isNotBlank() } ?: who.values.firstOrNull { it.isNotBlank() } ?: return@mapNotNull null
        seq to pick
    }.toMap()

/** 複製照片到剪貼簿（ClipData 帶 content URI，其他 App 可直接貼上）。 */
private fun copyFilesToClipboard(context: android.content.Context, files: List<java.io.File>) {
    if (files.isEmpty()) return
    runCatching {
        val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
        val uris = files.mapIndexed { i, f ->
            val out = java.io.File(dir, "dylan-clip-" + i + "-" + f.nameWithoutExtension.takeLast(10) + ".jpg")
            f.copyTo(out, overwrite = true)
            androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", out)
        }
        val clip = android.content.ClipData.newUri(context.contentResolver, "photo", uris[0])
        for (i in 1 until uris.size) clip.addItem(android.content.ClipData.Item(uris[i]))
        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(clip)
        android.widget.Toast.makeText(context, "已複製".tr, android.widget.Toast.LENGTH_SHORT).show()
    }.onFailure { android.widget.Toast.makeText(context, "失敗".tr, android.widget.Toast.LENGTH_SHORT).show() }
}

/** 聊天室顯示用的清晰縮圖：優先用主機下載的原檔（快取），縮到最長邊 1080 再存一份（Dylan 2026-12-19：原本顯示 320px 伺服器縮圖會糊）。 */
private suspend fun ensureDisplayBitmap(context: Context, mediaId: String, gid: String? = null): Bitmap? {
    val key = mediaKey(mediaId, gid, "mid")
    DmMediaCache.get(context, key)?.let { return it }
    return withContext(Dispatchers.IO) {
        runCatching {
            val f = ensureFullFile(context, mediaId, gid) ?: return@runCatching null
            val b = decodeWithExif(f.readBytes()) ?: return@runCatching null
            val big = maxOf(b.width, b.height)
            val out = if (big > 1080) Bitmap.createScaledBitmap(b, (b.width * 1080f / big).toInt().coerceAtLeast(1),
                (b.height * 1080f / big).toInt().coerceAtLeast(1), true).also { if (it !== b) b.recycle() } else b
            val bos = java.io.ByteArrayOutputStream()
            out.compress(Bitmap.CompressFormat.JPEG, 86, bos)
            if (out !== b) out.recycle() else b.recycle()
            DmMediaCache.put(context, key, bos.toByteArray())
        }.getOrNull()
    }
}

/** 連續分享位置卡片（照 LINE 截圖）：標題「連續分享位置」＋地圖（最新座標）＋「時間 分享中／已停止分享」。
 *  收到的是 kind=location、acc<0 的連續更新（每 20 秒一則），60 秒沒更新視為已停止。 */
@Composable private fun AccountLiveLocationCard(mine: Boolean, msgs: List<TalkMsg>, who: String, avatarTint: Color,
                                                showAvatar: Boolean, showName: Boolean, state: String? = null,
                                                liveActive: Boolean? = null, onStop: (() -> Unit)? = null,
                                                reaction: String? = null,
                                                onLongClick: (() -> Unit)? = null) {
    val context = LocalContext.current
    val latest = msgs.last()
    val lat = latest.lat ?: 0.0
    val lon = latest.lon ?: 0.0
    var now by remember(latest.seq) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(latest.seq) { while (true) { delay(5_000); now = System.currentTimeMillis() } }
    val fresh = now - latest.at < 60_000L && (latest.acc ?: 0) != -1
    val active = (liveActive ?: fresh) && fresh
    val timeStr = chatFormat.clock(latest.at)
    SenderRow(mine, who, avatarTint, showAvatar, showName, timeStr, state, reaction = reaction) {
        Column(Modifier.width(238.dp).clip(RoundedCornerShape(ChatTokens.MediaCorner))
            .background(Paper.card.copy(alpha = .94f))
            .border(1.dp, Paper.line, RoundedCornerShape(ChatTokens.MediaCorner))
            .hold("dm:loclive:" + latest.seq, { openMap(context, lat, lon) }, { onLongClick?.invoke() })
            .padding(10.dp)) {
            // 地點名稱（如果有）附在標頭（Dylan 2026-12-19）
            val livePlace = latest.place.orEmpty().trim().take(30)
            Label("連續分享位置".tr + if (livePlace.isNotBlank()) "　·　$livePlace" else "", 15f, Paper.navy, 800, 20f, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            OsmMapPreview(lat, lon, Modifier.fillMaxWidth(), 150.dp)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Label(timeStr, 11.5f, Paper.muted, 500, 16f, literal = true)
                Label(if (active) "分享中".tr else "已停止分享".tr, 11.5f, if (active) Paper.blue else Paper.navy, 500, 16f,
                    modifier = Modifier.weight(1f, fill = active && onStop != null))
                // 分享中可隨時中斷（Dylan 2026-12-19）：自己的連續分享卡片底部有「停止分享」按鈕
                if (active && onStop != null) {
                    Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Paper.card)
                        .border(1.dp, RoomInk.danger, RoundedCornerShape(12.dp))
                        .touch("dm:liveCardStop") { onStop() }.padding(horizontal = 8.dp, vertical = 3.dp)) {
                        Label("停止分享".tr, 11f, RoomInk.danger, 700, 15f)
                    }
                }
            }
        }
    }
}

/** 位置卡片（照 Dylan 2026-12-19 貼的 LINE 截圖）：標題「當下位置」＋ OpenStreetMap 地圖縮圖（紅點在座標上）＋「時間 已送出：發送者」；點開 Google 地圖、長按選單。 */
@Composable private fun AccountLocationCard(mine: Boolean, m: TalkMsg, who: String, avatarTint: Color,
                                            showAvatar: Boolean, showName: Boolean, time: String? = null, state: String? = null,
                                            reaction: String? = null, onLongClick: (() -> Unit)? = null) {
    val context = LocalContext.current
    val lat = m.lat ?: 0.0
    val lon = m.lon ?: 0.0
    val live = m.kind == "location_live"
    SenderRow(mine, who, avatarTint, showAvatar, showName, time, state, reaction = reaction) {
        Column(Modifier.width(238.dp).clip(RoundedCornerShape(ChatTokens.MediaCorner))
            .background(Paper.card.copy(alpha = .94f))
            .border(1.dp, Paper.line, RoundedCornerShape(ChatTokens.MediaCorner))
            .hold("dm:loc:" + m.seq, { openMap(context, lat, lon) }, { onLongClick?.invoke() })
            .padding(10.dp)) {
            val placeName = m.place.orEmpty().trim().take(30)
            Label((if (live) "連續分享位置".tr else "當下位置".tr) + if (placeName.isNotBlank()) "　·　$placeName" else "", 15f, Paper.navy, 800, 20f, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            OsmMapPreview(lat, lon, Modifier.fillMaxWidth(), 150.dp)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Label(chatFormat.clock(m.at), 11.5f, Paper.muted, 500, 16f, literal = true)
                Label("已送出：{0}".trf(who), 11.5f, Paper.navy, 500, 16f, maxLines = 1)
            }
        }
    }
}

/** OpenStreetMap 地圖縮圖：抓 z16 的 OSM 圖磚拼成一張，第一點固定在正中央；可畫多個紅點（多人一同分享時的地圖）。 */
@Composable internal fun OsmMapPreview(lat: Double, lon: Double, modifier: Modifier = Modifier, height: Dp = 150.dp) =
    OsmMapPreview(listOf(lat to lon), modifier, height)

@Composable internal fun OsmMapPreview(points: List<Pair<Double, Double>>, modifier: Modifier = Modifier, height: Dp = 150.dp) {
    val context = LocalContext.current
    val center = points.firstOrNull() ?: (0.0 to 0.0)
    var bmp by remember(center) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(center) {
        bmp = withContext(Dispatchers.IO) { runCatching { osmMapBitmap(context, center.first, center.second) }.getOrNull() }
    }
    val density = LocalDensity.current
    val dotPx = with(density) { 14.dp.toPx() }
    BoxWithConstraints(modifier.height(height).clip(RoundedCornerShape(8.dp)).background(Color(0xFFE9EEF1))) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), "地圖".tr, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val z = 16; val n = (1 shl z).toDouble()
        val cx0 = (center.second + 180.0) / 360.0 * n
        val rad0 = Math.toRadians(center.first)
        val cy0 = (1.0 - kotlin.math.ln(kotlin.math.tan(rad0) + 1.0 / kotlin.math.cos(rad0)) / Math.PI) / 2.0 * n
        points.forEach { (la, lo) ->
            val cx = (lo + 180.0) / 360.0 * n
            val rad = Math.toRadians(la)
            val cy = (1.0 - kotlin.math.ln(kotlin.math.tan(rad) + 1.0 / kotlin.math.cos(rad)) / Math.PI) / 2.0 * n
            val x = (wPx / 2 + ((cx - cx0) * 256.0)).toFloat().coerceIn(dotPx / 2 + 2f, wPx - dotPx / 2 - 2f)
            val y = (hPx / 2 + ((cy - cy0) * 256.0)).toFloat().coerceIn(dotPx / 2 + 2f, hPx - dotPx / 2 - 2f)
            Box(Modifier.offset { IntOffset((x - dotPx / 2).toInt(), (y - dotPx / 2).toInt()) }.size(14.dp).clip(CircleShape)
                .background(Color(0xFFE53935)).border(2.dp, Color.White, CircleShape))
        }
        Label("© OpenStreetMap", 9.5f, Color(0xFF333333), 500, 12f, literal = true,
            modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp))
    }
}

/** 多人位置地圖（連續分享有兩人以上同時分享時顯示同一張地圖，舊規格：同一聊天室至少兩個分享者就開共用地圖）。 */
@Composable private fun LiveSharingMapCard(sharers: List<Pair<TalkMsg, String>>) {
    Column(Modifier.width(300.dp).clip(RoundedCornerShape(14.dp)).background(Paper.card.copy(alpha = .96f))
        .border(1.dp, Paper.line, RoundedCornerShape(14.dp)).padding(10.dp)) {
        Label("多人位置地圖".tr, 13.5f, Paper.navy, 800, 18f)
        Spacer(Modifier.height(6.dp))
        OsmMapPreview(sharers.map { (m, _) -> (m.lat ?: 0.0) to (m.lon ?: 0.0) }, Modifier.fillMaxWidth(), 150.dp)
        Spacer(Modifier.height(4.dp))
        Label(sharers.joinToString("、") { it.second }, 11.5f, Paper.muted, 500, 16f, maxLines = 1)
    }
}

private val osmTileMem = HashMap<String, Bitmap?>()

/** 取一張 OSM 圖磚（先記憶體、再磁碟快取、最後抓 https://tile.openstreetmap.org/{z}/{x}/{y}.png）。 */
private fun osmTile(context: Context, z: Int, x: Int, y: Int): Bitmap? {
    val key = "osm_${z}_${x}_${y}"
    if (osmTileMem.containsKey(key)) return osmTileMem[key]
    val f = java.io.File(context.cacheDir, "$key.png")
    val bytes: ByteArray? = if (f.isFile && f.length() > 0) runCatching { f.readBytes() }.getOrNull() else runCatching {
        val c = (java.net.URL("https://tile.openstreetmap.org/$z/$x/$y.png").openConnection() as java.net.HttpURLConnection)
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "DylanApp/1.0 (Android; chat location preview)")
        c.inputStream.use { it.readBytes() }.also { b -> if (b.isNotEmpty()) runCatching { f.writeBytes(b) } }
    }.getOrNull()
    val bmp = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    osmTileMem[key] = bmp
    return bmp
}

/** 拼地圖：z16、768×512 畫布（3×2 圖磚），(lat,lon) 對準畫布正中央 (384,256)。 */
private fun osmMapBitmap(context: Context, lat: Double, lon: Double): Bitmap {
    val z = 16
    val n = 1 shl z
    val xf = (lon + 180.0) / 360.0 * n
    val latRad = Math.toRadians(lat)
    val yf = (1.0 - kotlin.math.ln(kotlin.math.tan(latRad) + 1.0 / kotlin.math.cos(latRad)) / Math.PI) / 2.0 * n
    val px = xf * 256.0
    val py = yf * 256.0
    val w = 768; val h = 512
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    canvas.drawColor(android.graphics.Color.rgb(233, 238, 241))
    val tx0 = kotlin.math.floor(px / 256.0).toInt() - 1
    val ty0 = kotlin.math.floor(py / 256.0).toInt() - 1
    // 讓座標點落在畫布正中央：整體平移
    val dx = (px - tx0 * 256.0 - w / 2.0).toFloat()
    val dy = (py - ty0 * 256.0 - h / 2.0).toFloat()
    for (i in -1..3) for (j in -1..2) {
        val tx = ((tx0 + i) % n + n) % n
        val ty = ty0 + j
        if (ty < 0 || ty >= n) continue
        val t = osmTile(context, z, tx, ty) ?: continue
        canvas.drawBitmap(t, i * 256f - dx, j * 256f - dy, null)
    }
    return out
}

internal fun openMap(context: Context, lat: Double, lon: Double) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon"))) }
        .onFailure { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=$lat,$lon"))) } }
}

/** 座標反查地名（舊聊天室同一套 Geocoder；查不到就空字串，卡片只顯示座標）。 */
@Suppress("DEPRECATION")
private fun reversePlace(context: Context, lat: Double, lon: Double): String? = runCatching {
    val g = android.location.Geocoder(context, java.util.Locale.getDefault())
    val a = g.getFromLocation(lat, lon, 1)?.firstOrNull() ?: return@runCatching null
    val name = listOfNotNull(a.thoroughfare, a.locality).joinToString(" ").ifBlank { a.featureName.orEmpty() }
    name.takeIf { it.isNotBlank() }
}.getOrNull()

/** 下載主機照片原檔到 cacheDir（轉正後存 JPEG）；全螢幕檢視用。 */
private suspend fun ensureFullFile(context: Context, mediaId: String, gid: String? = null): java.io.File? = withContext(Dispatchers.IO) {
    runCatching {
        val f = mediaFile(context, gid, "full_" + mediaId + ".jpg")
        if (f.isFile && f.length() > 0) return@runCatching f
        val secret = AccountStore.deviceSecret(context) ?: return@runCatching null
        val bytes = accountMediaBytes(secret, mediaId, false, gid)
        f.parentFile?.mkdirs()
        val bmp = decodeWithExif(bytes)
        if (bmp != null) {
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            bmp.recycle()
        } else f.writeBytes(bytes)
        f
    }.getOrNull()
}

/** 分享圖示（重畫，Dylan 2026-12-19）：左一中、右上下兩個節點，圓頭細線相連（照 LINE 那顆）。 */
@Composable private fun ShareGlyph(tint: Color = Color.White) {
    Canvas(Modifier.size(17.dp)) {
        val w = size.width
        val r = w * 0.135f
        val sw = w * 0.085f
        val a = Offset(w * 0.24f, w * 0.52f)
        val b = Offset(w * 0.76f, w * 0.24f)
        val c = Offset(w * 0.76f, w * 0.80f)
        drawLine(tint, a, b, sw, StrokeCap.Round)
        drawLine(tint, a, c, sw, StrokeCap.Round)
        drawCircle(tint, r, a); drawCircle(tint, r, b); drawCircle(tint, r, c)
    }
}

/** 排列圖示（重畫）：會跟著排列模式變——0 LINE 式（上兩格、下橫幅）、1 單欄大圖（一整塊）、2 水平可滑動（三格橫條）。 */
@Composable private fun LayoutGlyph(mode: Int, tint: Color = Color.White) {
    Canvas(Modifier.size(17.dp)) {
        val w = size.width
        val sw = w * 0.085f
        val l = w * 0.10f; val t = w * 0.18f; val r = w * 0.90f; val b = w * 0.82f
        val stroke = Stroke(sw)
        drawRoundRect(tint, topLeft = Offset(l, t), size = Size(r - l, b - t),
            cornerRadius = CornerRadius(w * 0.18f, w * 0.18f), style = stroke)
        val pad = sw * 1.1f
        when (mode) {
            0 -> {
                // 上方兩格（垂直分隔）＋下方一橫幅（水平分隔）
                val midY = t + (b - t) * 0.50f
                drawLine(tint, Offset(l + pad, midY), Offset(r - pad, midY), sw, StrokeCap.Round)
                drawLine(tint, Offset((l + r) / 2f, t + pad), Offset((l + r) / 2f, midY), sw, StrokeCap.Round)
            }
            1 -> {
                // 單欄大圖：裡面只加一條淡淡內部框？保持單塊（不畫分隔）
            }
            else -> {
                // 水平可滑動：縱向分成三格（橫條）
                val w3 = (r - l) / 3f
                drawLine(tint, Offset(l + w3, t + pad), Offset(l + w3, b - pad), sw, StrokeCap.Round)
                drawLine(tint, Offset(l + w3 * 2f, t + pad), Offset(l + w3 * 2f, b - pad), sw, StrokeCap.Round)
            }
        }
    }
}

/** 訊息列外框：頭像（靠邊）＋（名字）＋內容＋右側按鈕（分享／排列，垂直置中對齊圖片）＋時間／已讀；一對一與多人對話共用。 */
@Composable private fun SenderRow(
    mine: Boolean, who: String, avatarTint: Color, showAvatar: Boolean, showName: Boolean,
    time: String? = null, state: String? = null, onShare: (() -> Unit)? = null, onOpen: (() -> Unit)? = null,
    layoutMode: Int = 0, reaction: String? = null,
    content: @Composable () -> Unit,
) {
    // 照 LINE（Dylan 2026-12-19）：頭像靠邊在上、名字在頭像右側同一行（上方）、內容在名字下面
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, if (mine) Alignment.End else Alignment.Start),
        verticalAlignment = Alignment.Top) {
        if (!mine && showAvatar) RoomAvatar(who, avatarTint, 32)
        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            if (!mine && showName) Label(who, 12f, Paper.muted, 700, 18f, modifier = Modifier.padding(top = 2.dp, bottom = 2.dp), literal = true)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (mine && (state != null || time != null)) Column(Modifier.align(Alignment.Bottom), horizontalAlignment = Alignment.End) {
                    if (state != null) Label(state, 11f, Paper.muted, 400, 16f, literal = true)
                    if (time != null) Label(time, 11f, Paper.muted, 400, 16f, literal = true)
                }
                content()
                // 照片／相簿右側的兩顆半透明圓鈕（Dylan 2026-12-19 照 LINE）：分享、排列（開全螢幕看全部），垂直對齊圖片中間
                if (!mine && (onShare != null || onOpen != null)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (onShare != null) {
                            Box(Modifier.size(32.dp).clip(CircleShape).background(Paper.navy.copy(alpha = .58f))
                                    .touch("dm:share") { onShare() },
                                contentAlignment = Alignment.Center) { ShareGlyph() }
                        }
                        if (onOpen != null) {
                            Box(Modifier.size(32.dp).clip(CircleShape).background(Paper.navy.copy(alpha = .58f))
                                    .touch("dm:layout") { onOpen() },
                                contentAlignment = Alignment.Center) { LayoutGlyph(layoutMode) }
                        }
                    }
                }
            }
            if (!reaction.isNullOrBlank()) {
                Box(Modifier.padding(top = 2.dp).clip(Paper.pill).background(Paper.card).border(1.dp, Paper.line, Paper.pill)
                        .padding(horizontal = 8.dp, vertical = 2.dp)) {
                    Label(reaction, 14f, Paper.navy, 400, 18f, literal = true)
                }
            }
            if (!mine && time != null) Label(time, 11f, Paper.muted, 400, 16f, modifier = Modifier.padding(top = 2.dp), literal = true, maxLines = 1)
        }
    }
}

/** 單張照片：縮圖泡泡（寬度 MediaMax、照原本比例、太細長裁一點）＋點開全螢幕（存到相簿／分享）。 */
@Composable private fun PhotoBubble(mine: Boolean, mediaId: String, who: String, avatarTint: Color = Paper.blue,
                                    showAvatar: Boolean = false, showName: Boolean = false, time: String? = null, state: String? = null,
                                    onEditSend: ((java.io.File, String) -> Unit)? = null,
                                    onReply: (() -> Unit)? = null, onDelete: (() -> Unit)? = null, onRecall: (() -> Unit)? = null,
                                    react: String? = null, onReact: ((String) -> Unit)? = null,
                                    onGrid: (() -> Unit)? = null) {
    val mgid = LocalMediaGid.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bmp by remember(mediaId) { mutableStateOf<Bitmap?>(null) }
    var files by remember { mutableStateOf<List<java.io.File>?>(null) }
    var open by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val savePhotos = rememberSaveChatPhotos()
    LaunchedEffect(mediaId) {
        val key = mediaKey(mediaId, mgid, "thumb")
        bmp = DmMediaCache.get(context, key) ?: withContext(Dispatchers.IO) {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: return@runCatching null
                DmMediaCache.put(context, key, accountMediaBytes(secret, mediaId, true, mgid))
            }.getOrNull()
        }
        // 320px 伺服器縮圖先頂著，接著換清晰版（最長邊 1080）
        ensureDisplayBitmap(context, mediaId, mgid)?.let { bmp = it }
    }
    val openViewer: () -> Unit = { scope.launch { ensureFullFile(context, mediaId, mgid)?.let { files = listOf(it); open = true } }; Unit }
    SenderRow(mine, who, avatarTint, showAvatar, showName, time, state,
        onShare = if (!mine) ({ scope.launch { ensureFullFile(context, mediaId, mgid)?.let { shareFiles(context, listOf(it)) } } }) else null,
        reaction = react) {
        val b = bmp
        if (b != null) {
            Image(b.asImageBitmap(), "照片".tr,
                Modifier.width(ChatTokens.MediaMax)
                    .aspectRatio((b.width.toFloat() / b.height.coerceAtLeast(1)).coerceIn(0.66f, 1.8f))
                    .clip(RoundedCornerShape(ChatTokens.MediaCorner))
                    .hold("dm:photo:" + mediaId, { openViewer() }, { menu = true }),
                contentScale = ContentScale.Crop)
        } else {
            Box(Modifier.width(ChatTokens.MediaMax).height(180.dp).clip(RoundedCornerShape(ChatTokens.MediaCorner))
                .background(Paper.inset), contentAlignment = Alignment.Center) { Label("載入中…".tr, 12f, Paper.muted, 500, 18f) }
        }
    }
    if (open) files?.let { ChatPhotoViewer(it, 0, who, onDismiss = { open = false }, onEditSend = onEditSend,
        onGrid = onGrid?.let { g -> { open = false; g() } }) }
    if (menu) DmMessageMenu(
        showRecall = onRecall != null, currentEmoji = react,
        onEmoji = { e -> menu = false; onReact?.invoke(if (react == e) "" else e) },
        onDismiss = { menu = false },
        onAction = { k ->
            menu = false
            when (k) {
                "複製" -> scope.launch { ensureFullFile(context, mediaId, mgid)?.let { copyFilesToClipboard(context, listOf(it)) }; Unit }
                "分享" -> scope.launch { ensureFullFile(context, mediaId, mgid)?.let { shareFiles(context, listOf(it)) }; Unit }
                "存相簿" -> scope.launch { val f = ensureFullFile(context, mediaId, mgid); if (f != null) savePhotos(listOf(f)); Unit }
                "回覆" -> onReply?.invoke()
                "刪除" -> onDelete?.invoke()
                "回收" -> onRecall?.invoke()
            }
        })
}

/** 多張照片：一格方格泡泡（PhotoAlbum.rows 排法、每格正方形）＋點開全螢幕可左右滑、有存到相簿／分享。 */
@Composable private fun PhotoAlbumBubble(mine: Boolean, msgs: List<TalkMsg>, who: String, avatarTint: Color = Paper.blue,
                                         showAvatar: Boolean = false, showName: Boolean = false, time: String? = null, state: String? = null,
                                         onEditSend: ((java.io.File, String) -> Unit)? = null,
                                         onReply: (() -> Unit)? = null, onDelete: (() -> Unit)? = null, onRecall: (() -> Unit)? = null,
                                         layoutMode: Int = 0, onToggleLayout: (() -> Unit)? = null,
                                         react: String? = null, onReact: ((String) -> Unit)? = null,
                                         onGrid: (() -> Unit)? = null) {
    val mgid = LocalMediaGid.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ids = remember(msgs) { msgs.mapNotNull { it.mediaId } }
    val thumbs = remember(ids) { mutableStateMapOf<String, Bitmap>() }
    var open by remember { mutableStateOf<Pair<List<java.io.File>, Int>?>(null) }
    var menu by remember { mutableStateOf(false) }
    val savePhotos = rememberSaveChatPhotos()
    LaunchedEffect(ids) {
        ids.forEach { id ->
            if (thumbs.containsKey(id)) return@forEach
            val key = mediaKey(id, mgid, "thumb")
            val bmp = DmMediaCache.get(context, key) ?: withContext(Dispatchers.IO) {
                runCatching {
                    val secret = AccountStore.deviceSecret(context) ?: return@runCatching null
                    DmMediaCache.put(context, key, accountMediaBytes(secret, id, true, mgid))
                }.getOrNull()
            }
            if (bmp != null) thumbs[id] = bmp
            ensureDisplayBitmap(context, id, mgid)?.let { thumbs[id] = it }
        }
    }
    SenderRow(mine, who, avatarTint, showAvatar, showName, time, state,
        onShare = if (!mine) ({ scope.launch { val fs = ids.mapNotNull { ensureFullFile(context, it, mgid) }; shareFiles(context, fs) } }) else null,
        onOpen = if (!mine) onToggleLayout else null, layoutMode = layoutMode, reaction = react) {
      if (layoutMode == 2) {
        // 模式 2：水平可滑動的縮圖列（每張 150dp 正方形；點開全螢幕、長按選單、排列鈕切回其他模式）
        LazyRow(Modifier.width(ChatTokens.MediaMax + 40.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            items(ids.size) { i ->
                val id = ids[i]
                val bmp = thumbs[id]
                Box(Modifier.size(150.dp).clip(RoundedCornerShape(10.dp)).background(Paper.inset).hold("dm:photo:" + id, {
                    scope.launch {
                        val fs = ids.mapNotNull { ensureFullFile(context, it, mgid) }
                        if (fs.isNotEmpty()) open = fs to i
                    }; Unit
                }, { menu = true })) {
                    if (bmp != null) Image(bmp.asImageBitmap(), "照片".tr, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
        }
      } else BoxWithConstraints(Modifier.widthIn(max = ChatTokens.MediaMax + 40.dp)) {
            val width = maxWidth
            val gap = 2.dp
            // 排法照 LINE（PhotoAlbum.lineRows）：一次最多 2 欄；剩 1 張時最後一列是橫跨全寬的單張橫幅（高 0.66 倍寬）
            Column(Modifier.width(width).clip(RoundedCornerShape(ChatTokens.MediaCorner)), verticalArrangement = Arrangement.spacedBy(gap)) {
                var index = 0
                val rowPlan = if (layoutMode == 1) List(ids.size) { 1 } else PhotoAlbum.lineRows(ids.size)
                for (n in rowPlan) {
                    val cellW = (width - gap * (n - 1)) / n
                    val cellH = if (n == 1) width * 0.66f else cellW
                    Row(Modifier.fillMaxWidth().height(cellH), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        repeat(n) {
                            val i = index++
                            val id = ids.getOrNull(i).orEmpty()
                            val bmp = thumbs[id]
                            Box(Modifier.weight(1f).fillMaxHeight().background(Paper.inset).hold("dm:photo:" + id, {
                                scope.launch {
                                    val fs = ids.mapNotNull { ensureFullFile(context, it, mgid) }
                                    if (fs.isNotEmpty()) {
                                        val start = fs.indexOfFirst { it.name.contains(id) }.let { if (it < 0) 0 else it }
                                        open = fs to start
                                    }
                                }; Unit
                            }, { menu = true })) {
                                if (bmp != null) Image(bmp.asImageBitmap(), "照片".tr, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            }
                        }
                    }
                }
            }
        }
    }
    open?.let { (fs, start) -> ChatPhotoViewer(fs, start, who, onDismiss = { open = null }, onEditSend = onEditSend,
        onGrid = onGrid?.let { g -> { open = null; g() } }) }
    if (menu) DmMessageMenu(
        showRecall = onRecall != null, currentEmoji = react,
        onEmoji = { e -> menu = false; onReact?.invoke(if (react == e) "" else e) },
        onDismiss = { menu = false },
        onAction = { k ->
            menu = false
            when (k) {
                "複製" -> scope.launch { copyFilesToClipboard(context, ids.mapNotNull { ensureFullFile(context, it, mgid) }); Unit }
                "分享" -> scope.launch { shareFiles(context, ids.mapNotNull { ensureFullFile(context, it, mgid) }); Unit }
                "存相簿" -> scope.launch { val fs = ids.mapNotNull { ensureFullFile(context, it, mgid) }; if (fs.isNotEmpty()) savePhotos(fs); Unit }
                "回覆" -> onReply?.invoke()
                "刪除" -> onDelete?.invoke()
                "回收" -> onRecall?.invoke()
            }
        })
}

/** A14：聊天室照片／影片（縮圖；影片點開播放）。 */
@Composable private fun DmMediaBubble(mine: Boolean, kind: String, mediaId: String, dur: Int,
                                      who: String = "", avatarTint: Color = Paper.blue, showAvatar: Boolean = false, showName: Boolean = false,
                                      time: String? = null, state: String? = null,
                                      onReply: (() -> Unit)? = null, onDelete: (() -> Unit)? = null, onRecall: (() -> Unit)? = null,
                                      react: String? = null, onReact: ((String) -> Unit)? = null, atMs: Long = 0L,
                                      onPip: (() -> Unit)? = null, onGrid: (() -> Unit)? = null,
                                      reopenId: String? = null, onReopened: (() -> Unit)? = null) {
    val context = LocalContext.current
    val mgid = LocalMediaGid.current
    var bitmap by remember(mediaId) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(reopenId, mediaId) { if (reopenId != null && reopenId == mediaId) { open = true; onReopened?.invoke() } }
    var menu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // 縮圖內預覽播放（Dylan 2026-12-19「縮圖的預覽撥放」「撥放與暫停」）：下載影片檔後直接放在泡泡裡，點一下播放／暫停
    var playing by remember(mediaId) { mutableStateOf(false) }
    var vv by remember(mediaId) { mutableStateOf<VideoView?>(null) }
    var videoFile by remember(mediaId) { mutableStateOf<java.io.File?>(null) }
    if (kind == "video") LaunchedEffect(mediaId) { videoFile = ensureVideoFile(context, mediaId, mgid) }
    LaunchedEffect(mediaId) {
        val key = mediaKey(mediaId, mgid, "thumb")
        val bmp = DmMediaCache.get(context, key) ?: withContext(Dispatchers.IO) {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: return@runCatching null
                DmMediaCache.put(context, key, accountMediaBytes(secret, mediaId, true, mgid))
            }.getOrNull()
        }
        bitmap = bmp?.asImageBitmap()
    }
    SenderRow(mine, who.ifBlank { if (mine) "我".tr else "" }, avatarTint, showAvatar, showName, time, state, reaction = react) {
        // 影片預覽放大（Dylan 2026-12-19「影片預覽太小了」）：跟照片同寬 230dp、高 170dp（約 4:3）、圓角 14dp
        // 影片預覽尺寸跟影片比例（Dylan 2026-12-19：直式影片放橫框會出現很寬的外框）：寬最多 230dp、高最多 300dp
        val asp = bitmap?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: 0.5625f
        val rawH = ChatTokens.MediaMax / asp
        val boxH = if (rawH > 300.dp) 300.dp else rawH
        val boxW = if (rawH > 300.dp) 300.dp * asp else ChatTokens.MediaMax
        val shape = RoundedCornerShape(ChatTokens.MediaCorner)
        Box(Modifier.width(if (kind == "video") boxW else ChatTokens.MediaMax)
                .height(if (kind == "video") boxH else 170.dp)
                .clip(shape).background(Paper.inset, shape).border(1.dp, Paper.line, shape)
                .hold(if (kind == "video") "dm:video:" + mediaId else "dm:photo:" + mediaId, { open = true }, { menu = true }),
            contentAlignment = Alignment.Center) {
            if (kind == "video" && videoFile != null) {
                AndroidView(factory = { ctx ->
                    VideoView(ctx).apply {
                        setVideoPath(videoFile!!.path)
                        setOnPreparedListener { mp -> mp.isLooping = true; seekTo(1) }
                        setOnCompletionListener { playing = false }
                    }.also { vv = it }
                }, modifier = Modifier.fillMaxSize())
            } else {
                bitmap?.let { Image(it, kind, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                if (bitmap == null) Label("載入中…".tr, 12f, Paper.muted, 500, 18f)
            }
            if (kind == "video") {
                // 中間圓鈕：縮圖內預覽的播放／暫停（點泡泡其他位置＝放大播放，長按＝選單）
                Box(Modifier.size(42.dp).clip(CircleShape).background(Paper.navy.copy(alpha = if (playing) .25f else .55f))
                        .touch("dm:videoInline") {
                            val v = vv
                            if (v != null) { if (v.isPlaying) { v.pause(); playing = false } else { v.start(); playing = true } }
                        }, contentAlignment = Alignment.Center) {
                    Label(if (playing) "❚❚" else "▶", 18f, Paper.card, 400, literal = true)
                }
                if (dur > 0) Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(Paper.round(8.dp)).background(Paper.navy.copy(alpha = .6f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Label(durText(dur), 11.5f, Paper.card, 700, 16f, literal = true)
                }
            }
        }
    }
    // 放大播放（Dylan 2026-12-19「放大不能撥了」）：點影片泡泡開大播放器，可播放／暫停，右上 ✕ 關閉
    if (open && kind == "video") {
        var vvBig by remember { mutableStateOf<VideoView?>(null) }
        var playingBig by remember { mutableStateOf(true) }
        // 播放進度條（Dylan 2026-12-19）：每 200ms 更新，可拖曳跳段
        var posMs by remember { mutableStateOf(0L) }
        var durMs by remember { mutableStateOf(0L) }
        var dragging by remember { mutableStateOf(false) }
        var dragMs by remember { mutableStateOf(0L) }
        LaunchedEffect(open) {
            while (open) {
                kotlinx.coroutines.delay(200)
                vvBig?.let { v ->
                    val d = v.duration
                    if (d > 0) durMs = d.toLong()
                    if (!dragging) posMs = v.currentPosition.toLong().coerceAtLeast(0)
                }
            }
        }
        // 全螢幕放大播放（Dylan 2026-12-19「放大時到全螢幕」）
        Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                val f = videoFile
                if (f != null) {
                    AndroidView(factory = { ctx ->
                        VideoView(ctx).apply {
                            setVideoPath(f.path)
                            setOnPreparedListener { mp -> mp.isLooping = false; start() }
                            setOnCompletionListener { playingBig = false }
                        }.also { vvBig = it }
                    }, modifier = Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().touch("dm:videoToggle") {
                        val v = vvBig ?: return@touch
                        if (v.isPlaying) { v.pause(); playingBig = false } else { v.start(); playingBig = true }
                    })
                    if (!playingBig) Box(Modifier.align(Alignment.Center).size(58.dp).clip(CircleShape)
                            .background(Paper.navy.copy(alpha = 0.7f))
                            .touch("dm:videoState") {
                                val v = vvBig ?: return@touch
                                if (v.isPlaying) { v.pause(); playingBig = false } else { v.start(); playingBig = true }
                            }, contentAlignment = Alignment.Center) {
                        Label("▶", 22f, Paper.card, 500, 26f, literal = true)
                    }
                } else Label("載入中…".tr, 13f, Paper.card, 500, 19f)

                // 頂部（Dylan 2026-12-19 照截圖）：← 返回、發送者名稱＋日期時間
                val dateStr = remember(atMs) {
                    if (atMs > 0) java.text.SimpleDateFormat("yyyy.MM.dd   HH:mm", java.util.Locale.getDefault()).format(java.util.Date(atMs)) else ""
                }
                Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    // 返回鍵做大好按（Dylan 2026-12-19）：56dp 觸控區＋淡圓底
                    Box(Modifier.size(56.dp).clip(CircleShape).touch("dm:videoBack") { open = false }, contentAlignment = Alignment.Center) {
                        Label("←", 30f, Color.White, 500, 34f, literal = true)
                    }
                    Column(Modifier.weight(1f)) {
                        Label(who.ifBlank { "影片".tr }, 16f, Color.White, 700, 20f, literal = true)
                        if (dateStr.isNotBlank()) Label(dateStr, 12f, Color.White.copy(alpha = .72f), 400, 16f, literal = true)
                    }
                    // 照參考截圖右上兩顆：左＝子母畫面（縮小懸浮）、右＝九宮格（列出所有照片）
                    onPip?.let {
                        Box(Modifier.size(44.dp).touch("dm:videoPip") { open = false; it() }, contentAlignment = Alignment.Center) {
                            Label("◱", 24f, Color.White, 500, 28f, literal = true)
                        }
                    }
                    onGrid?.let {
                        Box(Modifier.size(44.dp).touch("dm:videoGrid") { open = false; it() }, contentAlignment = Alignment.Center) {
                            Label("▦", 24f, Color.White, 500, 28f, literal = true)
                        }
                    }
                }

                // 底部（照截圖）：第一列＝播放／暫停、目前時間、進度條、總長；第二列＝刪除、分享、下載（平均分佈）
                // 底部要閃開系統導覽鍵（Dylan 2026-12-19：三顆功能鈕跟安卓功能鍵重疊了）
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp, vertical = 14.dp)) {
                    val shown = if (dragging) dragMs else posMs
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()) {
                        Box(Modifier.size(36.dp).touch("dm:videoPlayPause") {
                            val v = vvBig ?: return@touch
                            if (v.isPlaying) { v.pause(); playingBig = false } else { v.start(); playingBig = true }
                        }, contentAlignment = Alignment.Center) {
                            Label(if (playingBig) "❚❚" else "▶", 20f, Color.White, 500, 24f, literal = true)
                        }
                        Label(mmss(shown), 12f, Color.White, 500, 16f, literal = true)
                        Slider(
                            value = if (durMs > 0) (shown.toFloat() / durMs).coerceIn(0f, 1f) else 0f,
                            onValueChange = { v -> if (durMs > 0) { dragging = true; dragMs = (v * durMs).toLong() } },
                            onValueChangeFinished = {
                                if (durMs > 0) { vvBig?.seekTo(dragMs.toInt()); posMs = dragMs }
                                dragging = false
                            },
                            modifier = Modifier.weight(1f))
                        Label(mmss(durMs), 12f, Color.White, 500, 16f, literal = true)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically) {
                        VidBottomBtn("🗑", "dm:videoDelete") { open = false; onDelete?.invoke() }
                        VidBottomBtn("⇪", "dm:videoShare") {
                            scope.launch { (videoFile ?: ensureVideoFile(context, mediaId, mgid))?.let { shareVideoFile(context, it) }; Unit }
                        }
                        VidBottomBtn("⤓", "dm:videoDownload") {
                            scope.launch {
                                val vf = videoFile ?: ensureVideoFile(context, mediaId, mgid)
                                val ok = if (vf != null) withContext(Dispatchers.IO) { saveVideoToDevice(context, vf) } else false
                                android.widget.Toast.makeText(context, if (ok) "已下載".tr else "失敗".tr, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }
        }
    }
    // 影片長按選單（Dylan 2026-12-19「分享下載刪除的選項也沒放」）：表情列＋分享／下載／刪除／回覆／回收（自己的）
    if (menu) DmMessageMenu(
        showRecall = onRecall != null, currentEmoji = react,
        onEmoji = { e -> menu = false; onReact?.invoke(if (react == e) "" else e) },
        onDismiss = { menu = false },
        items = buildList {
            add("分享" to "⇪"); add("下載" to "⤓"); add("刪除" to "🗑"); add("回覆" to "↩")
            if (onRecall != null) add("回收" to "⟲")
        },
        onAction = { k ->
            menu = false
            when (k) {
                "分享" -> scope.launch { ensureVideoFile(context, mediaId, mgid)?.let { shareVideoFile(context, it) }; Unit }
                "下載" -> scope.launch {
                    val f = ensureVideoFile(context, mediaId, mgid)
                    val ok = if (f != null) withContext(Dispatchers.IO) { saveVideoToDevice(context, f) } else false
                    android.widget.Toast.makeText(context, if (ok) "已下載".tr else "失敗".tr, android.widget.Toast.LENGTH_SHORT).show()
                }
                "刪除" -> onDelete?.invoke()
                "回覆" -> onReply?.invoke()
                "回收" -> onRecall?.invoke()
            }
        })
}

/** A12：主機貼圖包的貼圖（kind=sticker 帶 pack/sticker）；下載後快取顯示，大小跟 LINE（132dp）。 */
@Composable private fun PackStickerBubble(mine: Boolean, pack: String, sticker: String,
                                               who: String = "", avatarTint: Color = Paper.blue, showAvatar: Boolean = false, showName: Boolean = false,
                                               time: String? = null, state: String? = null) {
    val context = LocalContext.current
    var bitmap by remember(pack, sticker) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(pack, sticker) {
        val key = "pack_" + pack + "_" + sticker
        val bmp = DmMediaCache.get(context, key) ?: withContext(Dispatchers.IO) {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: return@runCatching null
                DmMediaCache.put(context, key, AccountClient.stickerFileBytes(secret, pack, sticker))
            }.getOrNull()
        }
        bitmap = bmp?.asImageBitmap()
    }
    SenderRow(mine, who.ifBlank { if (mine) "我".tr else "" }, avatarTint, showAvatar, showName, time, state) {
        if (bitmap != null) Image(bitmap!!, "貼圖", Modifier.size(132.dp), contentScale = ContentScale.Fit)
        else Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) { Label("載入中…".tr, 12f, Paper.muted, 500, 18f) }
    }
}


/** 對話串裡的通話小卡（照預覽 cr-call：置中一張小卡；未接紅字＋回撥鈕，已接／撥出寫通話多久）。 */
@Composable private fun AccountThreadCallCard(e: CallLogEntry) {
    val context = LocalContext.current
    val shape = Paper.round(16.dp)
    val missed = e.isMissed
    val bg = if (missed) androidx.compose.ui.graphics.Color(0xFFFFF6F4) else Paper.card
    val line = if (missed) Paper.redFrame else Paper.line
    val icon = if (e.video) "🎥" else "📞"
    val kindShort = if (e.ptt) "對講機".tr else if (e.video) "視訊".tr else "語音".tr
    val kindLong = if (e.ptt) "對講機通話".tr else if (e.video) "視訊通話".tr else "語音通話".tr
    val title = when {
        missed -> icon + " " + "未接來電".tr
        e.dir == "out_missed" -> icon + " " + "你撥出".tr + " · " + "對方未接".tr
        e.dir == "declined" -> icon + " " + "已拒絕來電".tr
        e.isGroup -> icon + " " + "群組".tr + kindLong + "已結束".tr
        else -> icon + " " + kindLong
    }
    val day = dayLabelOf(e.at) + " " + clockOf(e.at)
    val span = when {
        missed -> "{0}打來 · {1} · {2} · 響了 {3} 秒".trf(e.name, day, kindShort, e.ringSec)
        e.dir == "out_missed" -> "{0} · {1} · 響了 {2} 秒".trf(day, kindShort, e.ringSec)
        e.dir == "declined" -> "{0}打來 · {1} · {2}".trf(e.name, day, kindShort)
        e.isGroup -> "{0} · {1} 人參加 · 通話 {2}".trf(day, e.participants, callDurText(e.durSec))
        e.isOut -> "你撥出".tr + " · " + clockOf(e.at) + " · " + "通話 {0}".trf(callDurText(e.durSec)) +
            (if (e.translated) " · " + "即時翻譯".tr else "")
        else -> "{0}打來".trf(e.name) + " · " + clockOf(e.at) + " · " + "通話 {0}".trf(callDurText(e.durSec)) +
            (if (e.translated) " · " + "即時翻譯".tr else "")
    }
    Column(Modifier.fillMaxWidth().padding(top = 15.dp).testTag("callCard"), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.clip(shape).background(bg, shape).border(1.5.dp, line, shape)
            .padding(horizontal = 16.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Label(title, 14.5f, if (missed) Paper.red else Paper.navy, 900, 21f, literal = true)
            Label(span, 12.5f, Paper.muted, 600, 19f, literal = true)
            if (missed) {
                Spacer(Modifier.height(8.dp))
                Box(Modifier.background(Paper.red, Paper.pill).touch("callCardBack:" + e.id) {
                    AccountCallLog.markReturned(peer = e.peer, gid = e.gid)
                    redialCallLog(context, e, "chat")
                }.padding(horizontal = 18.dp, vertical = 9.dp)) {
                    Label(icon + " " + "回撥{0}".trf(e.name), 14f, Paper.card, 900, literal = true)
                }
            }
        }
    }
}
