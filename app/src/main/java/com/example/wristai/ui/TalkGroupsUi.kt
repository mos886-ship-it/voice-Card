package com.example.wristai.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.GeoFix
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.RemoteTalk
import com.example.wristai.TalkGroups
import com.example.wristai.TalkProfile
import com.example.wristai.TalkStore
import com.example.wristai.ui.theme.Brand
import kotlinx.coroutines.launch
import org.json.JSONObject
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
    // 進來先重拿清單、讀手機上的記錄；之後主機有新的就把沒打開的聊天室也拉下來（清單才看得到最後一則）
    LaunchedEffect(Unit) { TalkGroups.refresh(context); TalkGroups.sync(context) }
    LaunchedEffect(latest) { TalkGroups.sync(context) }
    fun open(k: String) { TalkGroups.chat.value = k }
    val sorted = remember(groups, all) {
        groups.sortedByDescending { g -> all[TalkGroups.key(g)]?.lastOrNull()?.at ?: 0L }
    }

    Box(modifier) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 96.dp)) {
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
                val unread = ((latest[k] ?: g.seq) - (read[k] ?: 0)).coerceAtLeast(0)
                val last = all[k]?.lastOrNull()
                val peer = if (g.dm) g.members.firstOrNull { it.id != me } else null
                val peerContact = peer?.let { m -> contacts.firstOrNull { it.id == m.id && it.base == g.base } }
                val title = if (g.dm) peerContact?.let { TalkProfile.display(it) } ?: peer?.name.orEmpty() else g.name
                Row(Modifier.fillMaxWidth().clickable { open(k) }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (g.dm) Avatar(title, 52.dp, photo = { peer?.let { com.example.wristai.TalkAvatars.file(context, g.base, it.id) } })
                    else GroupAvatar(g, 52)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(title, style = MaterialTheme.typography.titleMedium, color = Brand.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false))
                            if (!g.dm) Text(" (${g.members.size})", style = MaterialTheme.typography.titleSmall, color = Brand.TextFaint)
                        }
                        Text(last?.let { previewOf(g, it, me) } ?: if (g.dm) "開始聊天".tr else "{0} 人".trf(g.members.size),
                            style = MaterialTheme.typography.bodyMedium, color = if (unread > 0) Brand.Text else Brand.TextMuted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        last?.let { Text(listTime(it.at), style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint) }
                        Spacer(Modifier.height(4.dp))
                        if (unread > 0) Box(Modifier.heightIn(min = 22.dp).widthIn(min = 22.dp).clip(RoundedCornerShape(11.dp)).background(Brand.Error)
                            .padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                            Text(if (unread > 99) "99+" else "$unread", color = Color.White, fontSize = 11.sp)
                        } else Spacer(Modifier.height(22.dp))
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

/** 清單上的時間：今天 → 14:05、昨天 →「昨天」、今年 → 11/28、更早 → 2025/11/28。 */
internal fun listTime(at: Long): String {
    val now = java.util.Calendar.getInstance()
    val t = java.util.Calendar.getInstance().apply { timeInMillis = at }
    val sameYear = now.get(java.util.Calendar.YEAR) == t.get(java.util.Calendar.YEAR)
    val days = now.get(java.util.Calendar.DAY_OF_YEAR) - t.get(java.util.Calendar.DAY_OF_YEAR)
    return when {
        sameYear && days == 0 -> SimpleDateFormat("HH:mm", Locale.US).format(Date(at))
        sameYear && days == 1 -> "昨天".tr
        sameYear -> SimpleDateFormat("M/d", Locale.US).format(Date(at))
        else -> SimpleDateFormat("yyyy/M/d", Locale.US).format(Date(at))
    }
}

/** 聊天清單的最後一則：文字（翻好的）、[貼圖]、[位置]、系統訊息。 */
internal fun previewOf(g: TalkGroups.Group, m: TalkGroups.Msg, me: String?): String = when (m.kind) {
    "text" -> (m.translated ?: m.text).orEmpty().replace('\n', ' ')
    "sticker" -> "[" + "貼圖".tr + "]"
    "location" -> "[" + "位置".tr + "]" + (m.place?.let { " $it" } ?: "")
    "call" -> "[" + "群組通話".tr + "]"
    else -> systemText(g, m, me).orEmpty()
}.let { body -> if (!g.dm && m.from != me && m.kind in setOf("text", "sticker", "location")) memberShort(g, m) + "：" + body else body }

private fun memberShort(g: TalkGroups.Group, m: TalkGroups.Msg) =
    g.members.firstOrNull { it.id == m.from }?.let { memberName(g, it) } ?: m.name

/** 群組成員的名字（自己的好友有暱稱就用暱稱）。 */
private fun memberName(g: TalkGroups.Group, m: TalkGroups.Member, me: String? = null): String =
    if (m.id == me) "我".tr
    else TalkStore.contacts.value.firstOrNull { it.id == m.id && it.base == g.base }?.let { TalkProfile.display(it) } ?: m.name

@Composable
private fun GroupAvatar(g: TalkGroups.Group, size: Int) {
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
@Composable
internal fun GroupChat(g: TalkGroups.Group, modifier: Modifier, onBack: () -> Unit) {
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
    var askLocation by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var showMembers by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    DisposableEffect(TalkGroups.key(g)) { TalkGroups.open(context, g); onDispose { TalkGroups.close() } }
    fun toast(m: String) = Toast.makeText(context, m, Toast.LENGTH_LONG).show()
    fun send(body: JSONObject) = scope.launch { runCatching { TalkGroups.send(context, g, body) }.onFailure { toast(it.message ?: "失敗".tr) } }

    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) askLocation = true else toast("拿不到位置：請到手機設定 → 大D 打開「位置」".tr)
    }

    Column(modifier) {
        // ---------- 頁首 ----------
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconCircle(Icons.AutoMirrored.Filled.ArrowBack, "返回".tr, onBack)
            Spacer(Modifier.width(10.dp))
            if (g.dm) Avatar(title, 40.dp, photo = { peer?.let { com.example.wristai.TalkAvatars.file(context, it.base, it.id) } })
            else GroupAvatar(g, 40)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(enabled = !g.dm) { showMembers = true }) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Brand.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!g.dm) Text("{0} 人".trf(g.members.size) + (if (g.invited.isNotEmpty()) " · " + "邀請中：".tr + g.invited.joinToString("、") { memberName(g, it) } else ""),
                    style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // 一對一：直接撥給對方；群組：群組通話
            Box(Modifier.size(42.dp).clip(CircleShape).background(Brand.Success).clickable {
                if (g.dm) peer?.let { RemoteTalk.call(context, it) } else RemoteTalk.callGroup(context, g)
            }, contentAlignment = Alignment.Center) { Icon(Icons.Filled.Call, if (g.dm) "撥打".tr else "群組通話".tr, tint = Brand.Bg, modifier = Modifier.size(20.dp)) }
            if (!g.dm) Spacer(Modifier.width(6.dp))
            if (!g.dm) Box {
                IconCircle(Icons.Filled.MoreVert, "更多".tr, { menu = true })
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("成員".tr) }, { menu = false; showMembers = true })
                    DropdownMenuItem({ Text("改群組名稱".tr) }, { menu = false; renaming = true })
                    if (g.members.size + g.invited.size < 6) DropdownMenuItem({ Text("加人".tr) }, { menu = false; adding = true })
                    DropdownMenuItem({ Text("退出群組".tr, color = Brand.Warning) }, { menu = false; leaving = true })
                }
            }
        }
        // ---------- 訊息 ----------
        val ls = rememberLazyListState()
        LaunchedEffect(list.size, list.lastOrNull()?.translated) { if (list.isNotEmpty()) ls.animateScrollToItem(list.size - 1) }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), state = ls) {
            item { Spacer(Modifier.height(6.dp)) }
            items(list.size, key = { list[it].seq }) { i ->
                val m = list[i]
                val prev = list.getOrNull(i - 1)
                // 換日：日期分隔
                if (prev == null || listTime(prev.at).let { a -> a != listTime(m.at) && !(a.contains(':') && listTime(m.at).contains(':')) }) DayDivider(m.at)
                // 同一個人 3 分鐘內連續的：只在第一則顯示頭貼、名字
                val first = prev == null || prev.from != m.from || systemText(g, prev, me) != null || m.at - prev.at > 180_000
                GroupMsgRow(g, m, mine = m.from == me, me = me, first = first)
            }
            item { Spacer(Modifier.height(6.dp)) }
        }
        // ---------- 貼圖 ----------
        if (stickers) LazyVerticalGrid(GridCells.Fixed(6), Modifier.fillMaxWidth().heightIn(max = 220.dp).padding(horizontal = 12.dp)) {
            items(TalkGroups.STICKERS.size) { i ->
                val s = TalkGroups.STICKERS[i]
                Text(s, fontSize = 34.sp, textAlign = TextAlign.Center, modifier = Modifier.clip(RoundedCornerShape(12.dp))
                    .clickable { stickers = false; send(JSONObject().put("kind", "sticker").put("sticker", "e:$s")) }.padding(8.dp))
            }
        }
        // ---------- 輸入列 ----------
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("☺", fontSize = 24.sp, color = if (stickers) Brand.Cyan else Brand.TextMuted,
                modifier = Modifier.clip(CircleShape).clickable { stickers = !stickers }.padding(8.dp))
            Icon(Icons.Filled.LocationOn, "傳位置".tr, tint = Brand.TextMuted, modifier = Modifier.clip(CircleShape).clickable {
                if (GeoFix.hasPermission(context)) askLocation = true
                else locPerm.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
            }.padding(8.dp).size(24.dp))
            OutlinedTextField(text, { text = it.take(1000) }, Modifier.weight(1f), placeholder = { Text("打字…".tr, color = Brand.TextFaint) },
                maxLines = 4, shape = RoundedCornerShape(20.dp), colors = brandFieldColors())
            Spacer(Modifier.width(6.dp))
            Text("送出".tr, color = if (text.isNotBlank()) Brand.Cyan else Brand.TextFaint, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable(enabled = text.isNotBlank()) {
                    val t = text.trim(); text = ""; send(JSONObject().put("kind", "text").put("text", t))
                }.padding(horizontal = 12.dp, vertical = 10.dp))
        }
    }
    if (askLocation) AlertDialog(onDismissRequest = { askLocation = false },
        title = { Text(if (g.dm) "傳送你目前的位置給 {0}？".trf(title) else "傳送你目前的位置給群組？".tr) },
        text = { Text("只傳這一次的位置（不會持續分享）。".tr, color = Brand.TextMuted) },
        confirmButton = {
            TextButton({
                askLocation = false
                scope.launch {
                    val fix = GeoFix.current(context, 20_000)
                    if (fix == null) { toast("拿不到位置：請到手機設定 → 大D 打開「位置」".tr); return@launch }
                    send(JSONObject().put("kind", "location").put("lat", fix.lat).put("lon", fix.lon).put("acc", fix.accuracy.toInt())
                        .apply { fix.place?.let { put("place", it) } })
                }
            }) { Text("傳送位置".tr) }
        },
        dismissButton = { TextButton({ askLocation = false }) { Text("取消".tr) } })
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
private fun whoName(g: TalkGroups.Group, m: TalkGroups.Msg, me: String?): String = when {
    m.who == null -> m.whoName ?: ""
    m.who == me -> "我".tr
    else -> TalkStore.contacts.value.firstOrNull { it.id == m.who && it.base == g.base }?.let { TalkProfile.display(it) } ?: m.whoName ?: ""
}

/** 群組成員：頭貼、名字（暱稱）、語言；建立者可以移出成員、收回邀請；還有空位可以加人。 */
@Composable
private fun MembersDialog(g: TalkGroups.Group, me: String?, onAdd: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val owner = g.owner == me
    var confirm by remember { mutableStateOf<TalkGroups.Member?>(null) }
    var busy by remember { mutableStateOf(false) }
    @Composable
    fun row(m: TalkGroups.Member, invited: Boolean) {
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
        confirmButton = { if (g.members.size + g.invited.size < 6) TextButton(onAdd) { Text("加人".tr) } },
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

/** 系統訊息（建立、邀請、加入、婉拒、移出、退出、改名）的一句話；不是系統訊息回 null。 */
internal fun systemText(g: TalkGroups.Group, m: TalkGroups.Msg, me: String?): String? {
    val who = if (m.from == me) "我".tr else g.members.firstOrNull { it.id == m.from }?.let { memberName(g, it) } ?: m.name
    return when (m.kind) {
        "created" -> "{0} 建立了群組".trf(who)
        "add" -> "{0} 把 {1} 加進群組".trf(who, m.whoName ?: "")
        "invite" -> "{0} 邀請了 {1}".trf(who, whoName(g, m, me))
        "join" -> "{0} 加入了群組".trf(who)
        "decline" -> "{0} 婉拒了邀請".trf(who)
        "remove" -> "{0} 把 {1} 移出群組".trf(who, whoName(g, m, me))
        "leave" -> "{0} 退出了群組".trf(who)
        "rename" -> "{0} 把群組改名為「{1}」".trf(who, m.text ?: "")
        else -> null
    }
}

/** 日期分隔：今天、昨天、11/28（週五）。 */
@Composable
private fun DayDivider(at: Long) {
    val label = remember(at) {
        val t = listTime(at)
        if (t.contains(':')) "今天".tr else if (t == "昨天".tr) t else t + SimpleDateFormat("（EEE）", com.example.voiceai.shared.I18n.locale).format(Date(at))
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Brand.TextMuted,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Brand.SurfaceHigh).padding(horizontal = 10.dp, vertical = 3.dp))
    }
}

/**
 * 一則訊息（像通訊軟體）：別人的在左邊，頭貼＋名字（群組才有名字）＋泡泡，時間在泡泡右下；
 * 自己的在右邊，時間在泡泡左下。同一個人連續的只在第一則顯示頭貼、名字。
 */
@Composable
private fun GroupMsgRow(g: TalkGroups.Group, m: TalkGroups.Msg, mine: Boolean, me: String?, first: Boolean = true) {
    val context = LocalContext.current
    val time = remember(m.at) { SimpleDateFormat("HH:mm", Locale.US).format(Date(m.at)) }
    val who = g.members.firstOrNull { it.id == m.from }?.let { memberName(g, it) } ?: m.name
    systemText(g, m, me)?.let { sys ->
        Text(sys, style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp))
        return
    }
    @Composable
    fun timeText() = Text(time, style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint, modifier = Modifier.padding(horizontal = 6.dp))
    @Composable
    fun body() {
        val shape = if (mine) RoundedCornerShape(18.dp, 4.dp, 18.dp, 18.dp) else RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp)
        when (m.kind) {
            "sticker" -> Text(m.sticker?.removePrefix("e:").orEmpty(), fontSize = 56.sp)
            "location" -> Column(Modifier.widthIn(max = 260.dp).clip(RoundedCornerShape(16.dp)).background(Brand.SurfaceHigh)
                .clickable {
                    val lat = m.lat ?: return@clickable; val lon = m.lon ?: return@clickable
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon"))) }
                        .onFailure { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=$lat,$lon"))) }
                }.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocationOn, null, tint = Brand.Error, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(m.place ?: "位置".tr, style = MaterialTheme.typography.titleSmall, color = Brand.Text)
                }
                Text("%.5f, %.5f".format(Locale.US, m.lat ?: 0.0, m.lon ?: 0.0) + (m.acc?.let { " · ±${it} m" } ?: ""),
                    style = MaterialTheme.typography.labelSmall, color = Brand.TextFaint)
                Text("點了開地圖".tr, style = MaterialTheme.typography.labelSmall, color = Brand.Cyan)
            }
            "call" -> Column(Modifier.widthIn(max = 260.dp).clip(RoundedCornerShape(16.dp)).background(Brand.Success.copy(alpha = 0.14f))
                .border(1.dp, Brand.Success.copy(alpha = 0.5f), RoundedCornerShape(16.dp)).padding(14.dp)) {
                Text("{0} 開始了群組通話".trf(if (mine) "我".tr else who), style = MaterialTheme.typography.titleSmall, color = Brand.Text)
                val fresh = System.currentTimeMillis() - m.at < 3 * 3_600_000L
                if (!mine && fresh && m.room != null && m.code != null) {
                    Spacer(Modifier.height(6.dp))
                    GhostButton("加入通話".tr, { RemoteTalk.joinGroupCall(context, g, m.room, m.code) }, tint = Brand.Success)
                }
            }
            else -> Column(Modifier.widthIn(max = 260.dp).clip(shape).background(if (mine) Brand.Cyan.copy(alpha = 0.22f) else Brand.SurfaceHigh)
                .padding(horizontal = 12.dp, vertical = 9.dp)) {
                Text(m.translated ?: m.text.orEmpty(), style = MaterialTheme.typography.bodyLarge, color = Brand.Text)
                if (m.translated != null) Text(m.text.orEmpty(), style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
            }
        }
    }
    if (mine) {
        Row(Modifier.fillMaxWidth().padding(top = if (first) 6.dp else 2.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.Bottom) {
            timeText(); body()
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(top = if (first) 6.dp else 2.dp), verticalAlignment = Alignment.Top) {
            if (first) Avatar(who, 36.dp, photo = { com.example.wristai.TalkAvatars.file(context, g.base, m.from) }) else Spacer(Modifier.width(36.dp))
            Spacer(Modifier.width(8.dp))
            Column {
                if (first && !g.dm) Text(who, style = MaterialTheme.typography.labelSmall, color = Brand.TextMuted, modifier = Modifier.padding(start = 2.dp, bottom = 2.dp))
                Row(verticalAlignment = Alignment.Bottom) { body(); timeText() }
            }
        }
    }
}
