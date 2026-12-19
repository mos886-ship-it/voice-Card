package com.example.wristai.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.AccountCall
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import com.example.wristai.Sounds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** S1 A26：帳號模式通話頁（語音／視訊）。樣式照 V2CallPage（山景紙本、低反差、同一組按鈕）。 */
@Composable internal fun AccountCallPage() {
    val active by AccountCall.active.collectAsState()
    val a = active ?: return
    val info = a.info
    val me by AccountCall.me.collectAsState()
    val muted by AccountCall.muted.collectAsState()
    val speaker by AccountCall.speaker.collectAsState()
    val video by AccountCall.video.collectAsState()
    val camera by AccountCall.camera.collectAsState()
    val local by AccountCall.local.collectAsState()
    val remote by AccountCall.remote.collectAsState()
    val connected by AccountCall.connected.collectAsState()
    val ptt by AccountCall.pttMode.collectAsState()
    val pttMine by AccountCall.pttTalking.collectAsState()
    val pttPeerId by AccountCall.pttPeer.collectAsState()
    val pttPeerName = pttPeerId?.let { id -> info.members.firstOrNull { it.contact == id }?.name?.ifBlank { id.take(6) } } ?: ""
    val context0 = LocalContext.current
    // 撥號中：回鈴音（嘟——嘟——）；接通或離開就停
    LaunchedEffect(info.state, a.outgoing) {
        if (a.outgoing && info.state == "ringing") Sounds.startRingback() else Sounds.stopRingback()
    }
    DisposableEffect(Unit) { onDispose { Sounds.stopRingback() } }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { tick++; delay(1000) } }
    val startedElapsed = remember(info.id) { SystemClock.elapsedRealtime() }
    val secs = ((SystemClock.elapsedRealtime() - startedElapsed) / 1000).coerceAtLeast(0)
    val elapsed = "%02d:%02d".format(secs / 60, secs % 60)
    val joined = info.members.filter { it.state == "joined" }
    val others = joined.filter { it.contact != me }
    val status = when {
        info.state == "ringing" -> if (a.outgoing) "撥號中…".tr else "響鈴中".tr
        info.state == "active" && connected.isNotEmpty() -> "通話中".tr
        info.state == "active" -> "連線中…".tr
        else -> "撥號中…".tr
    }
    Column(Modifier.fillMaxSize().testTag("accountCallPage").background(Paper.ground).themeArt()
        .padding(horizontal = 18.dp)) {
        H(12f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(info.title(me), 18f, weight = 900, modifier = Modifier.weight(1f), maxLines = 1, literal = true)
            PaperPill(if (video) "切換語音".tr else "切換視訊".tr, small = true) { AccountCall.setVideo(!video) }
        }
        H(5f)
        Label((if (video) "視訊通話".tr else "語音通話".tr) + " · " + status + " · " + elapsed + " · " +
            "{0} 人".trf(joined.size.coerceAtLeast(1)), 14f, Paper.second, 700, literal = true)
        H(12f)
        if (video) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // 自己
                val shape = Paper.round(18.dp)
                Box(Modifier.fillMaxWidth().height(220.dp).clip(shape).background(Paper.card)
                    .border(1.dp, Paper.line, shape).testTag("acctSelfTile")) {
                    if (!camera) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Label("鏡頭已關閉".tr, 14f, Paper.second) }
                    else if (local != null) DirectVideoSurface(local!!, mirror = true, overlay = false, fill = true,
                        modifier = Modifier.fillMaxSize().testTag("acctLocalVideo"))
                    Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Paper.card).height(30.dp).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Label(joined.firstOrNull { it.contact == me }?.name.orEmpty().ifBlank { "我".tr }, 14f,
                            modifier = Modifier.weight(1f), maxLines = 1, literal = true)
                        if (muted) Label("已靜音".tr, 12f, Paper.red)
                    }
                }
                // 對方
                others.forEach { m ->
                    val track = remote[m.contact]
                    Box(Modifier.fillMaxWidth().height(220.dp).clip(shape).background(Paper.card)
                        .border(1.dp, Paper.line, shape).testTag("acctRemoteTile")) {
                        if (track != null) DirectVideoSurface(track, mirror = false, overlay = false, fill = true,
                            modifier = Modifier.fillMaxSize().testTag("acctRemoteVideo"))
                        else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Label(m.name.ifBlank { m.contact.take(8) }, 22f, Paper.navy, 900, literal = true)
                            if (info.state == "active" && m.contact !in connected) {
                                Label("連線中…".tr, 13f, Paper.muted)
                            }
                        }
                        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Paper.card).height(30.dp).padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Label(m.name.ifBlank { m.contact.take(8) }, 14f, modifier = Modifier.weight(1f), maxLines = 1, literal = true)
                        }
                    }
                }
            }
        } else Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            val av = joined.firstOrNull { it.contact == me }
            if (joined.size == 1) {
                Box(Modifier.size(106.dp).background(Paper.navy, CircleShape), contentAlignment = Alignment.Center) {
                    Label(info.title(me).take(1).ifBlank { "?" }, 42f, Paper.card, 900, literal = true)
                }
                H(20f)
            }
            ContactsCard {
                joined.forEachIndexed { i, m ->
                    if (i > 0) Hairline()
                    Row(Modifier.fillMaxWidth().testTag("acctMember" + m.contact).padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(38.dp).background(listOf(Paper.navy, Paper.blue, Paper.green, Paper.red)[i % 4], CircleShape),
                            contentAlignment = Alignment.Center) {
                            Label(m.name.ifBlank { m.contact.take(1) }.take(1), 17f, Paper.card, 900, literal = true)
                        }
                        Label(m.name.ifBlank { m.contact.take(8) }, 16f, modifier = Modifier.weight(1f), literal = true)
                        val mine = m.contact == me
                        Label(if (mine && muted) "已靜音".tr else if (joined.size == 1) "沒有其他成員".tr else if (info.state == "active") "通話中".tr else "響鈴中".tr,
                            14f, if (mine && muted) Paper.red else if (info.state == "active") Paper.green else Paper.second)
                    }
                }
            }
            if (others.isEmpty() && info.state == "ringing") {
                H(14f)
                Label("等待對方接聽…".tr, 14f, Paper.second)
            }
        }
        H(8f)
        // 一般通話／對講機（兩畫面共用同一模式；切換不中斷通話計時）
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PttSeg("一般通話".tr, selected = !ptt, tag = "pttNormal") { AccountCall.setPttMode(false) }
            PttSeg("對講機".tr, selected = ptt, tag = "pttMode") { AccountCall.setPttMode(true) }
        }
        if (ptt) {
            H(8f)
            Column(Modifier.fillMaxWidth().testTag("pttPanel").clip(Paper.round(16.dp)).background(Paper.card, Paper.round(16.dp))
                .border(1.dp, Paper.line, Paper.round(16.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(if (pttMine || pttPeerId != null) Paper.red else Paper.green))
                    Label(when {
                        pttMine -> "你正在說話 · 對方聽得到，放開結束".tr
                        pttPeerId != null -> "{0} 正在說話…".trf(pttPeerName)
                        info.state == "active" -> "頻道空閒 · 按住下方按鈕說話".tr
                        else -> "等待接通…".tr
                    }, 13.5f, Paper.navy, 800, 20f, modifier = Modifier.testTag("pttStatus"))
                }
                val locked = pttPeerId != null || info.state != "active"
                Box(Modifier.fillMaxWidth().heightIn(min = 92.dp)
                    .clip(Paper.round(18.dp))
                    .background(if (pttMine) Paper.gold else if (locked) Paper.inset else Paper.action, Paper.round(18.dp))
                    .pointerInput(locked) {
                        if (!locked) detectTapGestures(onPress = {
                            AccountCall.pttDown()
                            try { tryAwaitRelease() } finally { AccountCall.pttUp() }
                        })
                    }
                    .testTag("pttBtn"), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Label("🎙", 24f, if (locked) Paper.muted else Paper.card, 700, literal = true)
                        Label(if (pttMine) "說話中…".tr else "按住說話".tr, 18f, if (locked) Paper.muted else Paper.card, 900)
                        Label("放開就換對方".tr, 12.5f, if (locked) Paper.muted else Paper.card.copy(alpha = .85f), 600)
                    }
                }
                Label("一次一人說話、不會互相蓋台，按下嗶一聲、放開嗶兩聲；翻譯字幕照常。登山騎乘隊伍、廚房喊家人、工地聯絡都適合，群組通話全隊都聽得到。".tr,
                    12.5f, Paper.muted, 500, 19f)
            }
        }
        H(10f)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            AcctKey("acctMute", if (muted) "解除靜音".tr else "靜音".tr, muted) { AccountCall.setMuted(!muted) }
            AcctKey("acctSpeaker", if (speaker) "關閉擴音".tr else "擴音".tr, speaker) { AccountCall.setSpeaker(!speaker) }
            if (video) AcctKey("acctCamera", if (camera) "關閉鏡頭".tr else "開啟鏡頭".tr, !camera) { AccountCall.setCamera(!camera) }
            AcctKey("hangup", "掛斷".tr, true) { AccountCall.hangUp() }
        }
        H(14f)
    }
}

@Composable private fun RowScope.PttSeg(label: String, selected: Boolean, tag: String, click: () -> Unit) {
    Box(Modifier.weight(1f).heightIn(min = 42.dp).clip(Paper.pill)
        .background(if (selected) Paper.navy else Paper.card, Paper.pill)
        .border(1.dp, if (selected) Paper.navy else Paper.line, Paper.pill)
        .touch(tag, click), contentAlignment = Alignment.Center) {
        Label((if (tag == "pttNormal") "📞 " else "📻 ") + label, 14f, if (selected) Paper.card else Paper.navy, 900, literal = true)
    }
}

@Composable private fun RowScope.AcctKey(tag: String, label: String, on: Boolean, action: () -> Unit) {
    val shape = Paper.round(18.dp)
    val fill = if (tag == "hangup") Paper.red else if (on) Paper.navy else Paper.card
    Box(Modifier.weight(1f).heightIn(min = 52.dp).background(fill, shape).border(1.dp, if (on) fill else Paper.line, shape)
        .touch(tag, action).padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Label(label, 14f, if (on) Paper.card else Paper.navy, 900, align = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** 帳號模式來電（響鈴中、還沒接）：全螢幕，接聽／拒接。 */
@Composable internal fun AccountIncomingPage() {
    val inc by AccountCall.incoming.collectAsState()
    val i = inc ?: return
    val context = LocalContext.current
    val groupKind = i.gid?.let { gid -> AccountGroupsStore.find(gid)?.kind }
    val (toneId, custom, _) = Sounds.incomingChoice(i.from, i.gid, groupKind)
    val toneName = Sounds.toneOf("call", toneId).name
    // 來電鈴聲＋震動（自訂鈴聲／專屬鈴聲／夜間靜音規則都在 Sounds.startIncoming）
    LaunchedEffect(i.id) { Sounds.startIncoming(context, i.from, i.gid, groupKind) }
    DisposableEffect(i.id) { onDispose { Sounds.stop() } }
    Column(Modifier.fillMaxSize().testTag("accountIncoming").background(Paper.ground).themeArt().padding(24.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(106.dp).background(Paper.navy, CircleShape), contentAlignment = Alignment.Center) {
            Label(i.fromName.ifBlank { i.from }.take(1), 42f, Paper.card, 900, literal = true)
        }
        H(20f)
        Label(i.fromName.ifBlank { i.from.take(8) }, 26f, Paper.navy, 900, serif = true, literal = true)
        H(6f)
        Label((if (i.video) "視訊通話".tr else "語音通話".tr) + " · " + "來電".tr, 15f, Paper.second, 700)
        if (custom) Label("♪ " + "專屬鈴聲：{0}".trf(toneName), 13.5f, Paper.second, 700, literal = true)
        H(36f)
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Box(Modifier.heightIn(min = 52.dp).background(Paper.red, Paper.pill).touch("acctDecline") { AccountCall.decline() }
                .padding(horizontal = 28.dp), contentAlignment = Alignment.Center) {
                Label("拒接".tr, 17f, Paper.card, 900)
            }
            Box(Modifier.heightIn(min = 52.dp).background(Paper.green, Paper.pill).touch("acctAnswer") { AccountCall.answer(context) }
                .padding(horizontal = 28.dp), contentAlignment = Alignment.Center) {
                Label("接聽".tr, 17f, Paper.card, 900)
            }
        }
    }
}

/** 對話分頁「📞 通話翻譯」：帳號模式選好友直接撥（語音或視訊）。 */
@Composable internal fun LiveAccountCallPicker() {
    val context = LocalContext.current
    var friends by remember { mutableStateOf<Map<String, com.example.voiceai.talkcore.AccountFriendProfile>>(emptyMap()) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching {
            val sec = AccountStore.deviceSecret(context) ?: error("no secret")
            friends = withContext(Dispatchers.IO) { AccountClient.friends(sec).profiles }
        }.onFailure { err = "載入好友失敗".tr }
    }
    Column(Modifier.fillMaxSize().testTag("accountCallPicker").verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ContactTitle("通話翻譯".tr, "{0} 位好友".trf(friends.size))
        Label("選好友直接撥：📞 語音通話、📹 視訊通話（走帳號服務的 WebRTC；雙方都要在線上）。".tr, 13.5f, Paper.muted, 400, 20f)
        err?.let { Label(it, 14f, Paper.red) }
        if (friends.isEmpty() && err == null) Label("還沒有好友。".tr, 14f, Paper.muted)
        friends.entries.sortedBy { it.value.name }.forEach { (contact, prof) ->
            val name = prof.name.ifBlank { contact.take(8) }
            Row(Modifier.fillMaxWidth().clip(Paper.round(16.dp)).background(Paper.card, Paper.round(16.dp))
                .border(1.dp, Paper.line, Paper.round(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).background(Paper.inset, CircleShape).border(1.dp, Paper.line, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Label(name.trim().take(1), 17f, Paper.navy, 900, literal = true)
                }
                Spacer(Modifier.width(12.dp))
                Label(name, 16f, Paper.navy, 900, 22f, modifier = Modifier.weight(1f), literal = true, maxLines = 1)
                Box(Modifier.size(44.dp).touch("acctCallVoice:" + contact) { AccountCall.start(context, to = contact, video = false) },
                    contentAlignment = Alignment.Center) { Label("📞", 18f, Paper.navy, 400, literal = true) }
                Box(Modifier.size(44.dp).touch("acctCallVideo:" + contact) { AccountCall.start(context, to = contact, video = true) },
                    contentAlignment = Alignment.Center) { Label("📹", 18f, Paper.navy, 400, literal = true) }
            }
        }
    }
}
