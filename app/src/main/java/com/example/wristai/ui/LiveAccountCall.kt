package com.example.wristai.ui

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.VideoReactions
import com.example.wristai.MainActivity
import androidx.activity.compose.BackHandler
import com.example.wristai.AccountCall
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import com.example.wristai.HostTaigi
import com.example.wristai.Settings
import com.example.wristai.Sounds
import com.example.wristai.TranslateLangs
import com.example.wristai.TranslateScene
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** 語言名稱（跟翻譯頁一致：國語／台語／其他）。 */
@Composable private fun acctLangName(tag: String): String = when {
    tag == "zh-TW" -> "國語".tr
    tag.startsWith("hak") -> "客語".tr
    HostTaigi.isHostLang(tag) -> "台語".tr
    else -> TranslateLangs.shortName(tag)
}

/** 通話畫面的語言對膠囊：「台語 ⇄ 國語・連網翻譯（大D）」（照翻譯設定的說的語言／我的語言）。 */
@Composable private fun AcctLangPill(compact: Boolean = false) {
    val context = LocalContext.current
    val other = AccountCall.otherSpeakTag(context)
    val mine = AccountCall.mySpeakTag()
    val shape = Paper.pill
    Box(Modifier.testTag("acctLangPill").background(Paper.card, shape).border(1.dp, Paper.line, shape)
        .padding(horizontal = 12.dp, vertical = 5.dp)) {
        Label("{0} ⇄ {1}・連網翻譯（大D）".trf(acctLangName(other), acctLangName(mine)),
            if (compact) 11.5f else 12.5f, Paper.second, 700, maxLines = 1)
    }
}

/** 標題列：‹ 聊天室｜語音通話／視訊通話｜即時翻譯／字幕即時翻譯。 */
@Composable private fun AcctHeader(title: String, tag: String, backText: String, captionsOn: Boolean, onToggleCaptions: () -> Unit, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.heightIn(min = 40.dp).touch("acctCallBack", onBack).padding(horizontal = 2.dp),
            contentAlignment = Alignment.Center) {
            Label(backText, 14.5f, Paper.navy, 800)
        }
        Label(title, 18.5f, Paper.navy, 900, serif = true, modifier = Modifier.weight(1f), maxLines = 1)
        // 右上「即時翻譯」＝翻譯字幕開關（點一下切換；圖示＋開／關＋顏色三重表示狀態）
        val shape = Paper.pill
        val fill = if (captionsOn) Paper.card else Paper.inset
        val line = if (captionsOn) Paper.blueFrame else Paper.line
        val ink = if (captionsOn) Paper.blue else Paper.muted
        Row(Modifier.touch("acctCaptionsTag", onToggleCaptions).background(fill, shape).border(1.dp, line, shape)
            .padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Label("💬", 13f, ink, 700, literal = true)
            Label(if (captionsOn) "✓" else "✕", 12f, ink, 900, literal = true)
        }
    }
}

/** 圓頭像＋名字（語音通話主場）。 */
@Composable private fun AcctAvatar(name: String, size: Float = 106f) {
    Box(Modifier.size(size.dp).background(Paper.navy, CircleShape), contentAlignment = Alignment.Center) {
        Label(name.take(1).ifBlank { "?" }, size * 0.4f, Paper.card, 900, literal = true)
    }
}

/** 翻譯字幕面板：顯示最後兩句（對方原文＋我的語言字幕；我的原文＋對方語言朗讀）。 */
@Composable private fun AcctSubsPanel(video: Boolean) {
    val subs by AccountCall.subs.collectAsState()
    val captionsOn by AccountCall.captionsOn.collectAsState()
    if (!captionsOn || subs.isEmpty()) return
    val shape = Paper.round(16.dp)
    val bg = if (video) Paper.navy.copy(alpha = .55f) else Paper.card
    val fg = if (video) Paper.card else Paper.navy
    val sub = if (video) Paper.cream else Paper.second
    Column(Modifier.fillMaxWidth().testTag("callSubs").clip(shape).background(bg, shape)
        .border(1.dp, if (video) Paper.navy else Paper.line, shape)
        .padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        subs.takeLast(2).forEach { l ->
            val who = if (l.mine) "你".tr else l.name
            val srcName = acctLangName(l.lang)
            Label("{0}（{1}）".trf(who, srcName), 12f, sub, 700, 17f, literal = true, maxLines = 1)
            Label("「{0}」".trf(l.text), 15f, fg, 700, 22f, literal = true, maxLines = 2)
            l.translated?.takeIf { it.isNotBlank() }?.let { t ->
                val line = if (l.mine) "→ {0}朗讀：{1}".trf(acctLangName(l.toLang), t) else "→ {0}字幕：{1}".trf(acctLangName(l.toLang), t)
                Label(line, 14f, if (video) Paper.cream else Paper.blue, 800, 21f, literal = true, maxLines = 2)
            }
        }
    }
}

/** 一般通話／對講機 切換（語音與視訊共用同一個模式；切換不中斷計時與字幕）。 */
@Composable private fun AcctPttSeg() {
    val ptt by AccountCall.pttMode.collectAsState()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PttSeg("一般通話".tr, icon = "📞 ", selected = !ptt, tag = "pttNormal") { AccountCall.setPttMode(false) }
        PttSeg("對講機".tr, icon = "📻 ", selected = ptt, tag = "pttMode") { AccountCall.setPttMode(true) }
    }
}

@Composable private fun RowScope.PttSeg(label: String, icon: String, selected: Boolean, tag: String, click: () -> Unit) {
    val shape = Paper.pill
    Box(Modifier.weight(1f).heightIn(min = 40.dp).clip(shape)
        .background(if (selected) Paper.navy else Paper.card, shape)
        .border(1.dp, if (selected) Paper.navy else Paper.line, shape)
        .touch(tag, click), contentAlignment = Alignment.Center) {
        Label(icon + label, 14f, if (selected) Paper.card else Paper.navy, 900, literal = true)
    }
}

/** 對講機面板（照預覽：狀態＋按住說話＋說明）。 */
@Composable private fun AcctPttPanel(state: String) {
    val pttMine by AccountCall.pttTalking.collectAsState()
    val pttPeerId by AccountCall.pttPeer.collectAsState()
    val pttPeerName = pttPeerId?.let { id ->
        AccountCall.active.value?.info?.members?.firstOrNull { it.contact == id }?.name?.ifBlank { id.take(6) }
    } ?: ""
    val shape = Paper.round(16.dp)
    Column(Modifier.fillMaxWidth().testTag("pttPanel").clip(shape).background(Paper.card, shape)
        .border(1.dp, Paper.line, shape).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(if (pttMine || pttPeerId != null) Paper.red else Paper.green))
            Label(when {
                pttMine -> "你正在說話 · 對方聽得到，放開結束".tr
                pttPeerId != null -> "{0} 正在說話…".trf(pttPeerName)
                state == "active" -> "頻道空閒 · 按住下方按鈕說話".tr
                else -> "等待接通…".tr
            }, 13.5f, Paper.navy, 800, 20f, modifier = Modifier.testTag("pttStatus"))
        }
        val locked = pttPeerId != null || state != "active"
        val btnShape = Paper.round(18.dp)
        Box(Modifier.fillMaxWidth().heightIn(min = 92.dp).clip(btnShape)
            .background(if (pttMine) Paper.gold else if (locked) Paper.inset else Paper.action, btnShape)
            .pointerInput(locked) {
                if (!locked) detectTapGestures(onPress = {
                    AccountCall.pttDown()
                    try { tryAwaitRelease() } finally { AccountCall.pttUp() }
                })
            }
            .testTag("pttBtn"), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Label("🎙", 24f, if (locked) Paper.muted else Paper.card, 700, literal = true)
                Label(if (pttMine) "說話中…".tr else "按住說話".tr, 18f, if (locked) Paper.muted else Paper.card, 900)
                Label("放開就換對方".tr, 12.5f, if (locked) Paper.muted else Paper.card.copy(alpha = .85f), 600)
            }
        }
        Label("一次一人說話、不會互相蓋台，按下嗶一聲、放開嗶兩聲；翻譯字幕照常。登山騎乘隊伍、廚房喊家人、工地聯絡都適合，群組通話全隊都聽得到。".tr,
            12.5f, Paper.muted, 500, 19f)
    }
}

/** 單顆通話控制鈕（圓圖示＋下方字；掛斷＝紅）。 */
@Composable private fun RowScope.CallCtl(tag: String, icon: String, label: String, on: Boolean = false,
                                       danger: Boolean = false, click: () -> Unit) {
    Column(Modifier.weight(1f).touch(tag, click), horizontalAlignment = Alignment.CenterHorizontally) {
        val fill = when { danger -> Paper.red; on -> Paper.navy; else -> Paper.card }
        Box(Modifier.size(46.dp).background(fill, CircleShape).border(1.dp, if (danger || on) fill else Paper.line, CircleShape),
            contentAlignment = Alignment.Center) {
            Label(icon, 19f, if (danger || on) Paper.card else Paper.navy, 700, literal = true)
        }
        Spacer(Modifier.height(4.dp))
        Label(label, 11.5f, if (danger) Paper.red else Paper.navy, 800, 16f, align = TextAlign.Center, maxLines = 1)
    }
}

/** 通話控制列（照預覽）：語音＝靜音／擴音／翻譯字幕／切視訊／掛斷；視訊＝靜音／關鏡頭／翻譯字幕／切語音／掛斷。 */
@Composable private fun AcctControls(video: Boolean) {
    val muted by AccountCall.muted.collectAsState()
    val speaker by AccountCall.speaker.collectAsState()
    val camera by AccountCall.camera.collectAsState()
    val captionsOn by AccountCall.captionsOn.collectAsState()
    Row(Modifier.fillMaxWidth().testTag("acctControls"), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        CallCtl("acctMute", "🎙", if (muted) "取消靜音".tr else "靜音".tr, on = muted) { AccountCall.setMuted(!muted) }
        if (video) {
            CallCtl("acctCamera", "🎥", if (camera) "關鏡頭".tr else "開鏡頭".tr, on = !camera) { AccountCall.setCamera(!camera) }
            CallCtl("acctFlipCamera", "🔄", "切換鏡頭".tr) { AccountCall.switchCamera() }
        } else {
            CallCtl("acctSpeaker", "🔊", if (speaker) "關擴音".tr else "擴音".tr, on = speaker) { AccountCall.setSpeaker(!speaker) }
        }
        CallCtl("acctCaptions", "💬", "翻譯字幕".tr, on = captionsOn) { AccountCall.setCaptions(!captionsOn) }
        if (video) {
            CallCtl("acctToVoice", "📞", "切語音".tr) { AccountCall.setVideo(false) }
        } else {
            CallCtl("acctToVideo", "🎥", "切視訊".tr) { AccountCall.setVideo(true) }
        }
        CallCtl("hangup", "📞", "掛斷".tr, danger = true) { AccountCall.hangUp() }
    }
}

/** 視訊小畫面（PIP）：自己＝「你・國語」／「你・鏡頭已關」；對方＝對方名字。點一下＝大小畫面互換。 */
@Composable private fun AcctPip(track: org.webrtc.VideoTrack?, local: Boolean, camera: Boolean, front: Boolean,
                               label: String, tag: String = "acctPip", onTap: (() -> Unit)? = null) {
    val shape = Paper.round(12.dp)
    val base = Modifier.width(92.dp).height(122.dp).clip(shape).background(Paper.navy, shape)
        .border(1.5.dp, Paper.card, shape)
    Box((if (onTap != null) base.touch(tag, onTap) else base.testTag(tag))) {
        if (local) {
            if (camera && track != null) DirectVideoSurface(track, mirror = front, overlay = false, fill = true, modifier = Modifier.fillMaxSize())
            else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Label("你".tr, 22f, Paper.card, 900) }
        } else if (track != null) {
            DirectVideoSurface(track, mirror = false, overlay = false, fill = true, modifier = Modifier.fillMaxSize())
        } else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Label(label.take(1).ifBlank { "?" }, 22f, Paper.card, 900, literal = true)
        }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Paper.navy.copy(alpha = .72f))
            .padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Label(label, 10.5f, Paper.card, 800, maxLines = 1, literal = true)
        }
    }
}

/** 視訊主畫面換成自己：本機鏡頭畫面（前鏡頭鏡像、後鏡頭不鏡像）；鏡頭關了顯示頭像。 */
@Composable private fun AcctLocalMain(local: org.webrtc.VideoTrack?, camera: Boolean, front: Boolean, modifier: Modifier = Modifier) {
    val shape = Paper.round(20.dp)
    Box(modifier.clip(shape).background(Paper.navy, shape).testTag("acctLocalMain")) {
        if (camera && local != null) DirectVideoSurface(local, mirror = front, overlay = false, fill = true, modifier = Modifier.fillMaxSize())
        else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AcctAvatar("你".tr, 96f)
                if (!camera) Label("鏡頭已關閉".tr, 14f, Paper.cream, 700)
            }
        }
    }
}

/** 視訊主畫面：對方的影像；沒有影像就頭像／名字／狀態。 */
@Composable private fun AcctVideoMain(name: String, status: String, others: List<AccountCall.Member>,
                                     remote: Map<String, org.webrtc.VideoTrack>, connected: Set<String>,
                                     modifier: Modifier = Modifier) {
    val shape = Paper.round(20.dp)
    val track = others.firstNotNullOfOrNull { remote[it.contact] }
    Box(modifier.clip(shape).background(Paper.navy, shape).testTag("acctVideoMain")) {
        if (track != null) DirectVideoSurface(track, mirror = false, overlay = false, fill = true, modifier = Modifier.fillMaxSize())
        else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AcctAvatar(name, 104f)
                Label(name, 24f, Paper.card, 900, serif = true, literal = true, maxLines = 1)
                Label(status, 14f, Paper.cream, 700, literal = true)
                if (others.isEmpty()) Label("等待對方接聽…".tr, 13f, Paper.cream, 600)
                else if (others.any { it.contact !in connected }) Label("連線中…".tr, 13f, Paper.cream, 600)
            }
        }
    }
}

/** 帳號模式通話頁（語音／視訊）：照預覽 voicecall／videocall 畫面。 */
@Composable internal fun AccountCallPage(onMinimize: () -> Unit = {}) {
    val active by AccountCall.active.collectAsState()
    val a = active ?: return
    val info = a.info
    val me by AccountCall.me.collectAsState()
    val video by AccountCall.video.collectAsState()
    val camera by AccountCall.camera.collectAsState()
    val local by AccountCall.local.collectAsState()
    val remote by AccountCall.remote.collectAsState()
    val connected by AccountCall.connected.collectAsState()
    val front by AccountCall.front.collectAsState()
    val ptt by AccountCall.pttMode.collectAsState()
    val captionsOn by AccountCall.captionsOn.collectAsState()
    val reactions by AccountCall.reactions.collectAsState()
    val origin by AccountCall.origin.collectAsState()
    val backText = when (origin) {
        "calllog" -> "‹ " + "通話紀錄".tr
        "suggest" -> "‹ " + "建議".tr
        "chat" -> "‹ " + "對話".tr
        else -> "‹ " + "聊天室".tr
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 畫布（照舊版「一起看照片」）：選照片分享給雙方一起看、一起圈選
    val boardPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.isNotEmpty()) scope.launch { AccountCall.openBoard(context, uris) }
    }
    val openBoard = { boardPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)); Unit }
    var full by remember(info.id) { mutableStateOf(false) }
    var showReactions by remember(info.id) { mutableStateOf(false) }
    // 舊版視訊的「大小框／上下框」版面（上下框＝兩個人上下各一格）
    var split by remember(info.id) { mutableStateOf(false) }
    // 大小畫面互換：自己變大（照預覽「大小框可以對調」）；點 PIP 或「⇄ 互換」切換
    var swapped by remember(info.id) { mutableStateOf(false) }
    LaunchedEffect(video) { if (!video) full = false }
    // 撥號中：回鈴音（嘟——嘟——）；接通或離開就停
    LaunchedEffect(info.state, a.outgoing) {
        if (a.outgoing && info.state == "ringing") Sounds.startRingback() else Sounds.stopRingback()
    }
    DisposableEffect(Unit) { onDispose { Sounds.stopRingback() } }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { tick++; delay(1000) } }
    val startedElapsed = remember(info.id) { SystemClock.elapsedRealtime() }
    val secs = remember(info.id, tick) { ((SystemClock.elapsedRealtime() - startedElapsed) / 1000).coerceAtLeast(0) }
    val elapsed = "%02d:%02d".format(secs / 60, secs % 60)
    val name = info.title(me)
    val joined = info.members.filter { it.state == "joined" }
    val others = joined.filter { it.contact != me }
    val other = others.firstOrNull()
    val otherTrack = other?.let { remote[it.contact] }
    val otherName = other?.name?.ifBlank { other.contact.take(8) } ?: ""
    val title = (if (video) "視訊通話" else "語音通話").tr
    val tag = (if (video) "字幕即時翻譯" else "即時翻譯").tr
    val status = when {
        info.state == "ringing" -> if (a.outgoing) "正在接通…".tr else "響鈴中".tr
        info.state == "active" && connected.isNotEmpty() ->
            (if (video) "視訊通話中" else "語音通話中").tr + "・" + elapsed
        info.state == "active" -> "連線中…".tr + "・" + elapsed
        else -> "正在接通…".tr
    }

    // 全屏（只視訊）：整個畫面只剩對方、自己小畫面、字幕與控制列；控制列不藏（長輩找得到掛斷）
    if (video && full) {
        CallFullscreen()
        Box(Modifier.fillMaxSize().background(Paper.navy).testTag("acctVideoFull")) {
            if (swapped) AcctLocalMain(local, camera, front, Modifier.fillMaxSize())
            else AcctVideoMain(name, status, others, remote, connected, Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                if (swapped) AcctPip(otherTrack, local = false, camera = true, front = false,
                    label = otherName.ifBlank { "對方".tr }, tag = "acctPipSwap") { swapped = false }
                else AcctPip(local, local = true, camera = camera, front = front,
                    label = if (!camera) "你・鏡頭已關".tr else "你・國語".tr, tag = "acctPipSwap") { swapped = true }
            }
            Row(Modifier.align(Alignment.TopStart).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.background(Paper.card, Paper.pill).touch("acctFullscreen", { full = false })
                    .padding(horizontal = 12.dp, vertical = 8.dp)) { Label("縮小".tr, 14f, Paper.navy, 900) }
                Box(Modifier.background(Paper.card, Paper.pill).touch("acctSwap", { swapped = !swapped })
                    .padding(horizontal = 12.dp, vertical = 8.dp)) { Label("⇄ " + "互換畫面".tr, 14f, Paper.navy, 900) }
                Box(Modifier.background(Paper.card, Paper.pill).touch("acctReactions", { showReactions = !showReactions })
                    .padding(horizontal = 12.dp, vertical = 8.dp)) { Label("😊", 14f, Paper.navy, 900, literal = true) }
                Box(Modifier.background(Paper.card, Paper.pill).touch("acctBoard", { openBoard() })
                    .padding(horizontal = 12.dp, vertical = 8.dp)) { Label("🖼 " + "畫布".tr, 14f, Paper.navy, 900) }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AcctReactionRow(showReactions)
                AcctSubsPanel(video = true)
                // 全屏也有「一般通話／對講機」切換與按住說話（預覽：全屏時按住說話鈕也在）
                AcctPttSeg()
                if (ptt) AcctPttPanel(info.state)
                AcctControls(video = true)
            }
            AcctReactionOverlay(reactions, info, me, Modifier.align(Alignment.TopCenter).padding(top = 64.dp))
        }
        return
    }

    Column(Modifier.fillMaxSize().testTag("accountCallPage").background(Paper.ground).themeArt()
        .padding(horizontal = 16.dp)) {
        AcctHeader(title, tag, backText, captionsOn, onToggleCaptions = { AccountCall.setCaptions(!captionsOn) }, onBack = onMinimize)
        if (video) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(top = 10.dp)
                .pointerInput(info.id) {
                    detectTapGestures(onDoubleTap = { full = !full })
                }) {
                val selfTile = @Composable { m: Modifier ->
                    if (swapped) AcctLocalMain(local, camera, front, m)
                    else AcctVideoMain(name, status, others, remote, connected, m)
                }
                if (split) {
                    // 上下框（照舊版）：自己一格、對方一格；「⇄ 互換畫面」＝自己換到上面
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val firstOther = !swapped
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            if (firstOther) AcctVideoMain(name, status, others, remote, connected, Modifier.fillMaxSize())
                            else AcctLocalMain(local, camera, front, Modifier.fillMaxSize())
                            Box(Modifier.align(Alignment.BottomStart).padding(10.dp).background(Paper.navy.copy(alpha = .6f), Paper.pill)
                                .padding(horizontal = 10.dp, vertical = 4.dp)) {
                                Label(if (firstOther) name else "你".tr, 12f, Paper.card, 800, literal = true)
                            }
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            if (firstOther) AcctLocalMain(local, camera, front, Modifier.fillMaxSize())
                            else AcctVideoMain(name, status, others, remote, connected, Modifier.fillMaxSize())
                            Box(Modifier.align(Alignment.BottomStart).padding(10.dp).background(Paper.navy.copy(alpha = .6f), Paper.pill)
                                .padding(horizontal = 10.dp, vertical = 4.dp)) {
                                Label(if (firstOther) "你".tr else name, 12f, Paper.card, 800, literal = true)
                            }
                        }
                    }
                } else {
                    selfTile(Modifier.fillMaxSize())
                    Box(Modifier.align(Alignment.TopEnd).padding(10.dp)) {
                        if (swapped) AcctPip(otherTrack, local = false, camera = true, front = false,
                            label = otherName.ifBlank { "對方".tr }, tag = "acctPipSwap") { swapped = false }
                        else AcctPip(local, local = true, camera = camera, front = front,
                            label = if (!camera) "你・鏡頭已關".tr else "你・國語".tr, tag = "acctPipSwap") { swapped = true }
                    }
                }
                Row(Modifier.align(Alignment.TopStart).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.background(Paper.card.copy(alpha = .9f), Paper.pill)
                        .touch("acctFullscreen", { full = true }).padding(horizontal = 11.dp, vertical = 7.dp)) {
                        Label("⛶ " + "全屏".tr, 13f, Paper.navy, 900)
                    }
                    Box(Modifier.background(Paper.card.copy(alpha = .9f), Paper.pill)
                        .touch("acctSwap", { swapped = !swapped }).padding(horizontal = 11.dp, vertical = 7.dp)) {
                        Label("⇄ " + "互換畫面".tr, 13f, Paper.navy, 900)
                    }
                    Box(Modifier.background(Paper.card.copy(alpha = .9f), Paper.pill)
                        .touch("acctSplit", { split = !split }).padding(horizontal = 11.dp, vertical = 7.dp)) {
                        Label((if (split) "大小框" else "上下框").tr, 13f, Paper.navy, 900)
                    }
                    Box(Modifier.background(Paper.card.copy(alpha = .9f), Paper.pill)
                        .touch("acctReactions", { showReactions = !showReactions }).padding(horizontal = 11.dp, vertical = 7.dp)) {
                        Label("😊", 13f, Paper.navy, 900, literal = true)
                    }
                    Box(Modifier.background(Paper.card.copy(alpha = .9f), Paper.pill)
                        .touch("acctBoard", { openBoard() }).padding(horizontal = 11.dp, vertical = 7.dp)) {
                        Label("🖼 " + "畫布".tr, 13f, Paper.navy, 900)
                    }
                }
                AcctReactionOverlay(reactions, info, me, Modifier.align(Alignment.TopCenter).padding(top = 56.dp))
            }
        } else {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                AcctAvatar(name, if (joined.size <= 2) 106f else 84f)
                H(14f)
                Label(name, 24f, Paper.navy, 900, serif = true, literal = true, maxLines = 2, align = TextAlign.Center)
                H(6f)
                Label(status, 14f, Paper.second, 700, literal = true)
                H(10f)
                AcctLangPill()
                if (ptt) { H(10f); AcctPttPanel(info.state) }
            }
        }
        if (video) {
            if (ptt) { H(8f); AcctPttPanel(info.state) }
            H(8f)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { AcctLangPill() }
        }
        if (video) { AcctReactionRow(showReactions) }
        if (video) { H(8f); AcctSubsPanel(video = true) }
        else { H(8f); AcctSubsPanel(video = false) }
        H(8f)
        AcctPttSeg()
        H(10f)
        AcctControls(video = video)
        H(12f)
    }
}

/** 帳號模式來電（響鈴中、還沒接）：全螢幕，照預覽——語音：📞 接聽／稍後回覆／拒絕；視訊：🎥 視訊接聽／只用語音接聽／拒絕。 */
@Composable internal fun AccountIncomingPage() {
    val inc by AccountCall.incoming.collectAsState()
    val i = inc ?: return
    val context = LocalContext.current
    val groupKind = i.gid?.let { gid -> AccountGroupsStore.find(gid)?.kind }
    val (toneId, custom, _) = Sounds.incomingChoice(i.from, i.gid, groupKind)
    val toneName = Sounds.toneOf("call", toneId).name
    val name = i.fromName.ifBlank { i.from.take(8) }
    // 來電鈴聲＋震動（自訂鈴聲／專屬鈴聲／夜間靜音規則都在 Sounds.startIncoming）
    LaunchedEffect(i.id) { Sounds.startIncoming(context, i.from, i.gid, groupKind) }
    DisposableEffect(i.id) { onDispose { Sounds.stop() } }
    val status = ((if (i.video) "視訊來電中…" else "來電中…").tr) + "・" + "翻譯已備好，接起來就聽得懂".tr
    Column(Modifier.fillMaxSize().testTag("accountIncoming").background(Paper.ground).themeArt().padding(22.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        AcctAvatar(name, 106f)
        H(18f)
        Label(name, 26f, Paper.navy, 900, serif = true, literal = true, maxLines = 2, align = TextAlign.Center)
        H(6f)
        Label(status, 14f, Paper.second, 700, 21f, align = TextAlign.Center)
        H(10f)
        AcctLangPill()
        if (custom) {
            H(8f)
            Label("♪ {0} 專屬鈴聲：{1}".trf(name, toneName), 13.5f, Paper.second, 700, literal = true)
        }
        H(28f)
        if (i.video) {
            IncomingBtn("acctAnswer", "🎥 ", "視訊接聽".tr, primary = true, fill = Paper.green) { AccountCall.answer(context) }
            H(10f)
            IncomingBtn("acctAudioOnly", "", "只用語音接聽".tr, primary = false, fill = Paper.card) { AccountCall.answer(context, audioOnly = true) }
        } else {
            IncomingBtn("acctAnswer", "📞 ", "接聽".tr, primary = true, fill = Paper.green) { AccountCall.answer(context) }
        }
        H(10f)
        IncomingBtn("acctLater", "", "稍後回覆".tr, primary = false, fill = Paper.card) { AccountCall.later() }
        H(10f)
        IncomingBtn("acctDecline", "", "拒絕".tr, primary = false, fill = Paper.red, danger = true) { AccountCall.decline() }
    }
}

@Composable private fun IncomingBtn(tag: String, icon: String, label: String, primary: Boolean, fill: androidx.compose.ui.graphics.Color,
                                   danger: Boolean = false, click: () -> Unit) {
    val shape = Paper.pill
    val ink = if (primary || danger) Paper.card else Paper.navy
    Box(Modifier.fillMaxWidth().heightIn(min = 54.dp).touch(tag, click).clip(shape).background(fill, shape)
        .then(if (primary || danger) Modifier else Modifier.border(1.dp, Paper.line, shape)),
        contentAlignment = Alignment.Center) {
        Label(icon + label, 17f, ink, 900, literal = true, align = TextAlign.Center)
    }
}

/** 通話結束畫面（照預覽）：掛斷＝通話結束・mm:ss＋重點＋再打一次／回聊天室；拒絕／稍後回覆＝各自一句。 */
@Composable internal fun AccountCallEnded(open: (String) -> Unit) {
    val ended by AccountCall.ended.collectAsState()
    val e = ended ?: return
    val context = LocalContext.current
    val me = AccountStore.contact(context)
    val info = e.info
    val name = info.title(me)
    val title = when (e) {
        is AccountCall.Ended.Hangup -> "通話結束".tr + "・" + "%02d:%02d".format(e.seconds / 60, e.seconds % 60)
        is AccountCall.Ended.Declined -> "已拒絕來電".tr
        is AccountCall.Ended.Later -> "已回覆「開會中，晚點回」".tr
    }
    fun target(): Pair<String?, String?> =
        if (info.kind == "group") null to info.gid
        else (info.members.firstOrNull { it.contact != me }?.contact ?: info.from.takeIf { it != me } ?: info.to) to null
    Column(Modifier.fillMaxSize().testTag("accountCallEnded").background(Paper.ground).themeArt().padding(18.dp)
        .verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
        ContactsCard {
            Label(title, 20f, Paper.navy, 900, serif = true, modifier = Modifier.testTag("acctEndedTitle"))
            when (e) {
                is AccountCall.Ended.Hangup -> {
                    Label("大D 已整理這通的重點：".tr, 14f, Paper.second, 700)
                    e.points.forEach { Label("• " + it, 15f, Paper.navy, 600, 24f, literal = true) }
                }
                is AccountCall.Ended.Declined ->
                    Label("已傳訊息給{0}：「現在不方便，晚點回你。」".trf(name), 15f, Paper.second, 600, 24f, literal = true)
                is AccountCall.Ended.Later ->
                    Label("{0}收到訊息了".trf(name), 15f, Paper.second, 600, 24f, literal = true)
            }
            Spacer(Modifier.height(6.dp))
            Act("再打一次".tr) {
                val (to, gid) = target()
                AccountCall.start(context, to = to, gid = gid, video = info.video)
            }
            Act("回聊天室".tr, primary = true) {
                AccountCall.clearEnded()
                if (info.kind == "group" && info.gid != null) open("accgroupchat/" + info.gid) else open("chats")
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


/** 帳號通話的最上層覆蓋（放在 MainActivity 最上層，跟舊版 DirectVideoOverlay 同一個位置）：
 *  - 系統子母畫面（Android 子母畫面）：只畫影像，維持通話；
 *  - 視訊最小浮動視窗：可拖、點一下回正常視窗、✕ 掛斷、顯示快捷反應；
 *  - 平常（非最小）由 V2Shell 的通話頁畫，不重複畫。 */
@Composable internal fun AccountCallOverlay() {
    val active by AccountCall.active.collectAsState()
    val a = active ?: return
    val info = a.info
    val video by AccountCall.video.collectAsState()
    val mini by AccountCall.mini.collectAsState()
    val pip by MainActivity.pip.collectAsState()
    val local by AccountCall.local.collectAsState()
    val remote by AccountCall.remote.collectAsState()
    val front by AccountCall.front.collectAsState()
    val camera by AccountCall.camera.collectAsState()
    val me by AccountCall.me.collectAsState()
    val reactions by AccountCall.reactions.collectAsState()
    if (!video) return
    val others = info.members.filter { it.state == "joined" && it.contact != me }
    val remoteTrack = others.firstNotNullOfOrNull { remote[it.contact] }
    if (pip) {
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
            val track = remoteTrack ?: local
            if (track != null) DirectVideoSurface(track, mirror = remoteTrack == null && front, overlay = false, fill = true,
                modifier = Modifier.fillMaxSize())
        }
        return
    }
    if (!mini) return
    AcctFloatingWindow(
        info = info, me = me, local = local, remoteTrack = remoteTrack, camera = camera, front = front,
        reactions = reactions, onRestore = { AccountCall.setMini(false) }, onLeave = { AccountCall.hangUp() },
    )
}

/** 最小浮動視窗（照舊版 FloatingVideo：可拖、點一下回全螢幕、右上 ✕ 掛斷）。 */
@Composable private fun AcctFloatingWindow(
    info: AccountCall.Info, me: String?, local: org.webrtc.VideoTrack?, remoteTrack: org.webrtc.VideoTrack?,
    camera: Boolean, front: Boolean, reactions: List<AccountCall.Reaction>, onRestore: () -> Unit, onLeave: () -> Unit,
) {
    val density = LocalDensity.current
    val shape = Paper.round(14.dp)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = 124.dp; val h = 172.dp
        val maxX = with(density) { (maxWidth - w - 12.dp).coerceAtLeast(0.dp).toPx() }
        val maxY = with(density) { (maxHeight - h - 12.dp).coerceAtLeast(0.dp).toPx() }
        var pos by remember { mutableStateOf(Offset(maxX, with(density) { 72.dp.toPx() })) }
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }
            .size(w, h).shadow(8.dp, shape).clip(shape).background(Paper.navy, shape).border(2.dp, Paper.card, shape)
            .testTag("acctFloatWindow")) {
            if (remoteTrack != null) DirectVideoSurface(remoteTrack, mirror = false, overlay = false, fill = true, modifier = Modifier.fillMaxSize())
            else if (camera && local != null) DirectVideoSurface(local!!, mirror = front, overlay = false, fill = true, modifier = Modifier.fillMaxSize())
            else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Label(info.title(me).take(1).ifBlank { "?" }, 34f, Paper.card, 900, literal = true)
            }
            // 拖動、點一下回正常視窗（透明蓋在影像上，跟舊版一樣）
            Box(Modifier.fillMaxSize().pointerInput(maxX, maxY) {
                detectDragGestures { change, drag ->
                    change.consume()
                    pos = Offset((pos.x + drag.x).coerceIn(0f, maxX.coerceAtLeast(0f)),
                        (pos.y + drag.y).coerceIn(0f, maxY.coerceAtLeast(0f)))
                }
            }.pointerInput(Unit) { detectTapGestures { onRestore() } })
            // 快捷反應：emoji 閃一下（跟舊版一樣 0.75 秒）
            val emoji = reactions.lastOrNull { VideoReactions.isEmoji(it.id) }
            var flash by remember(emoji) { mutableStateOf(false) }
            LaunchedEffect(emoji) {
                val remaining = 750L - (SystemClock.elapsedRealtime() - (emoji?.at ?: return@LaunchedEffect))
                if (remaining > 0) { flash = true; delay(remaining); flash = false }
            }
            if (flash && emoji != null) Label(VideoReactions.label(emoji.id, "zh"), 32f, Paper.card, 400,
                modifier = Modifier.align(Alignment.Center), literal = true)
            Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(26.dp).clip(CircleShape)
                .background(Paper.red).touch("acctFloatLeave", onLeave), contentAlignment = Alignment.Center) {
                Label("✕", 12f, Paper.card, 900, literal = true)
            }
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Paper.navy.copy(alpha = .78f))
                .padding(horizontal = 8.dp, vertical = 4.dp)) {
                Label(info.title(me), 11f, Paper.card, 800, maxLines = 1, literal = true)
            }
        }
    }
}


/** 快捷反應列（照舊版：❤️😂🎉 ＋ 我懂了／請再說一次／請說慢一點）。 */
@Composable private fun AcctReactionRow(show: Boolean) {
    if (!show) return
    val context = LocalContext.current
    val lang = Settings.translateSource(context)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("acctReactionRow"),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        VideoReactions.ids.forEach { id ->
            val shape = Paper.pill
            Box(Modifier.background(Paper.card, shape).border(1.dp, Paper.blueFrame, shape)
                .touch("acctReaction:" + id) { AccountCall.sendReaction(id) }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Label(VideoReactions.label(id, lang), 14f, Paper.navy, 800, maxLines = 1, literal = true)
            }
        }
    }
}

/** 畫面上方的快捷反應（照舊版：emoji 放大 3 秒淡出；片語「名字：片語」）。 */
@Composable private fun AcctReactionOverlay(reactions: List<AccountCall.Reaction>, info: AccountCall.Info,
                                           me: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lang = Settings.translateSource(context)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        reactions.forEach { r ->
            val emoji = VideoReactions.isEmoji(r.id)
            val label = VideoReactions.label(r.id, lang)
            val who = if (r.peer == me) "你".tr else info.members.firstOrNull { it.contact == r.peer }?.name?.ifBlank { null } ?: "對方".tr
            val opacity = androidx.compose.animation.core.Animatable(1f)
            LaunchedEffect(r) {
                val elapsed = SystemClock.elapsedRealtime() - r.at
                delay((2_650L - elapsed).coerceAtLeast(0))
                opacity.animateTo(0f, androidx.compose.animation.core.tween(
                    (3_000L - (SystemClock.elapsedRealtime() - r.at)).coerceIn(0L, 350L).toInt()))
            }
            val shape = Paper.pill
            Box(Modifier.testTag("acctReactionShow").alpha(opacity.value).clip(shape).background(Paper.navy.copy(alpha = .85f), shape)
                .padding(horizontal = 12.dp, vertical = 4.dp)) {
                Label(if (emoji) label else "{0}：{1}".trf(who, label), if (emoji) 28f else 14f, Paper.card, 800, literal = true)
            }
        }
    }
}


/** 視訊畫布（照舊版 VideoBoardScreen）：一起看照片、點一下／拖一下畫紅線、換頁、清除、結束分享。 */
@Composable internal fun AcctBoardPage() {
    val board by AccountCall.board.collectAsState()
    val b = board ?: return
    var drawing by remember(b.id) { mutableStateOf(true) }
    BackHandler { AccountCall.setMini(true) }
    Column(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).themeArt()
        .statusBarsPadding().navigationBarsPadding().testTag("acctBoardPage")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.background(Paper.card, Paper.pill).touch("acctBoardMin", { AccountCall.setMini(true) })
                .padding(horizontal = 12.dp, vertical = 8.dp)) { Label("縮小".tr, 13f, Paper.navy, 900) }
            Label("${b.index + 1} / ${b.total}", 14f, Paper.card, 800, literal = true)
            Box(Modifier.background(Paper.card, Paper.pill).touch("acctBoardEnd", { AccountCall.boardEnd() })
                .padding(horizontal = 12.dp, vertical = 8.dp)) { Label("結束分享".tr, 13f, Paper.navy, 900) }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds(), contentAlignment = Alignment.Center) {
            val bitmap: Bitmap? = b.image
            if (bitmap == null) Label("正在接收照片".tr, 16f, Paper.card, 700)
            else {
                val aspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
                val w = minOf(maxWidth, maxHeight * aspect)
                val h = w / aspect
                Box(Modifier.size(w, h)) {
                    val image = remember(bitmap) { bitmap.asImageBitmap() }
                    androidx.compose.foundation.Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    val input = if (drawing) Modifier
                        .pointerInput(b.page) {
                            fun Offset.pt() = AccountCall.BoardPoint((x / size.width).coerceIn(0f, 1f), (y / size.height).coerceIn(0f, 1f))
                            detectTapGestures { off -> val p = off.pt(); AccountCall.boardMark(b.page, p, p) }
                        }
                        .pointerInput(b.page) {
                            fun Offset.pt() = AccountCall.BoardPoint((x / size.width).coerceIn(0f, 1f), (y / size.height).coerceIn(0f, 1f))
                            var last: Offset? = null
                            detectDragGestures(onDragStart = { last = it }, onDragEnd = { last = null }) { change, _ ->
                                change.consume()
                                val prev = last ?: change.position
                                if ((change.position - prev).getDistance() >= 3f) {
                                    AccountCall.boardMark(b.page, prev.pt(), change.position.pt())
                                    last = change.position
                                }
                            }
                        } else Modifier
                    Canvas(Modifier.fillMaxSize().then(input)) {
                        fun AccountCall.BoardPoint.off() = Offset(x * size.width, y * size.height)
                        val lw = size.width * 0.012f
                        for (m in b.marks) {
                            if (m.a == m.b) drawCircle(Color.Red, lw / 2, m.a.off())
                            else drawLine(Color.Red, m.a.off(), m.b.off(), lw, StrokeCap.Round)
                        }
                    }
                }
            }
        }
        if (b.owner == null && b.total > 1) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Box(Modifier.touch("acctBoardPrev", { AccountCall.boardSelect(b.index - 1) }).padding(10.dp)) {
                    Label("上一張".tr, 14f, if (b.index > 0) Paper.card else Paper.muted, 800)
                }
                Box(Modifier.touch("acctBoardNext", { AccountCall.boardSelect(b.index + 1) }).padding(10.dp)) {
                    Label("下一張".tr, 14f, if (b.index < b.total - 1) Paper.card else Paper.muted, 800)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.background(Paper.card, Paper.pill).touch("acctBoardMode", { drawing = !drawing })
                .padding(horizontal = 14.dp, vertical = 8.dp)) { Label((if (drawing) "縮放" else "圈選").tr, 13f, Paper.navy, 900) }
            Box(Modifier.background(Paper.card, Paper.pill).touch("acctBoardClear", { AccountCall.boardClear() })
                .padding(horizontal = 14.dp, vertical = 8.dp)) { Label("清除標記".tr, 13f, Paper.navy, 900) }
            Box(Modifier.background(Paper.red, Paper.pill).touch("acctBoardLeave", { AccountCall.hangUp() })
                .padding(horizontal = 14.dp, vertical = 8.dp)) { Label("離開視訊".tr, 13f, Paper.card, 900) }
        }
    }
}
