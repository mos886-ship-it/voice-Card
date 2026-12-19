package com.example.wristai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioDeviceInfo
import android.net.Uri
import android.util.Base64
import java.io.File
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.speech.SpeechRecognizer
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.VideoCaptionHistory
import com.example.voiceai.talkcore.VideoReactions
import com.example.wristai.ui.AccountGroupsStore
import kotlinx.coroutines.CancellationException
import com.example.voiceai.talkcore.AccountServiceError
import com.example.voiceai.talkcore.accountErrorText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.util.concurrent.ConcurrentHashMap

/**
 * S1 A26（2026-12-20）：帳號模式的語音／視訊通話（X-Account-Token）。
 *
 * - 撥打：POST /v1/accounts/calls；來電／狀態：POST /v1/accounts/calls/presence 長輪詢（20 秒）。
 * - 媒體：WebRTC（跟聊天視訊同一個 PeerConnectionFactory／EGL）；聲音＋影像各一條 transceiver，影像預設停用（語音通話不開鏡頭），
 *   「切換視訊」只是把影像 track 打開、開始收音，不需要重新協商。
 * - 訊號：雙方的 offer／answer／candidate 經 POST /v1/accounts/calls/<cid>/signal → 對方用 /signals 長輪詢收。
 *   誰送 offer：contact id 字串小的那方（一對一、群組 mesh 都一樣，避免兩邊同時 offer）。
 * - 一對一＋群組（2–4 人）mesh：每位 joined 成員互相一條 PeerConnection。
 * - 不持久化：通話結束就全部清掉（S1 也不存）。推播（App 背景響鈴）第二輪再接（S1 push 尚未設定）。
 */
internal object AccountCall {
    data class Member(val contact: String, val name: String, val state: String)
    data class Info(val id: String, val room: String, val kind: String, val to: String?, val gid: String?,
                    val from: String, val fromName: String, val video: Boolean, val state: String,
                    val members: List<Member>) {
        /** 跟我通話的對方稱呼（一對一：另一位成員；群組：所有其他成員名字用「、」接）。 */
        fun title(me: String?): String {
            val others = members.filter { it.contact != me && it.state != "left" && it.state != "declined" }
            return when {
                others.isEmpty() -> if (kind == "dm") (to ?: fromName).take(8) else "群組通話".tr
                kind == "dm" -> others.first().name.ifBlank { others.first().contact.take(8) }
                else -> "群組通話".tr + " · " + others.joinToString("、") { it.name.ifBlank { it.contact.take(6) } }
            }
        }
    }
    data class Active(val info: Info, val outgoing: Boolean, val createdAtMs: Long)
    /** 通話字幕一行：原文＋（另一邊語言的）譯文。 */
    data class SubLine(val id: Long, val mine: Boolean, val contact: String, val name: String, val lang: String,
                       val text: String, val translated: String?, val toLang: String)
    /** 通話結束畫面（照預覽）：掛斷有重點整理；拒絕／稍後回覆各自一句。 */
    sealed class Ended {
        abstract val info: Info
        data class Hangup(override val info: Info, val seconds: Long, val points: List<String>) : Ended()
        data class Declined(override val info: Info) : Ended()
        data class Later(override val info: Info) : Ended()
    }

    private val main = Dispatchers.Main.immediate
    private val scope = CoroutineScope(SupervisorJob() + main)

    private val _incoming = MutableStateFlow<Info?>(null)
    val incoming: StateFlow<Info?> = _incoming
    private val _active = MutableStateFlow<Active?>(null)
    val active: StateFlow<Active?> = _active
    private val _muted = MutableStateFlow(false)
    val muted: StateFlow<Boolean> = _muted
    private val _speaker = MutableStateFlow(false)
    val speaker: StateFlow<Boolean> = _speaker
    private val _video = MutableStateFlow(false)
    val video: StateFlow<Boolean> = _video
    private val _camera = MutableStateFlow(true)
    val camera: StateFlow<Boolean> = _camera
    /** 現在用前鏡頭（前鏡頭畫面要鏡像）。 */
    private val _front = MutableStateFlow(true)
    val front: StateFlow<Boolean> = _front
    private val _local = MutableStateFlow<VideoTrack?>(null)
    val local: StateFlow<VideoTrack?> = _local
    private val _remote = MutableStateFlow<Map<String, VideoTrack>>(emptyMap())
    val remote: StateFlow<Map<String, VideoTrack>> = _remote
    private val _connected = MutableStateFlow<Set<String>>(emptySet())
    val connected: StateFlow<Set<String>> = _connected
    /** 對講機模式（一般通話／對講機；語音與視訊共用同一個模式，切換不中斷通話、模式保留給下一通）。 */
    private val _pttMode = MutableStateFlow(false)
    val pttMode: StateFlow<Boolean> = _pttMode
    /** 我按住說話中。 */
    private val _pttTalking = MutableStateFlow(false)
    val pttTalking: StateFlow<Boolean> = _pttTalking
    /** 頻道上正在說話的對方（contact id；null＝頻道空閒）。一次一人，有人說話時按鈕不可按。 */
    private val _pttPeer = MutableStateFlow<String?>(null)
    val pttPeer: StateFlow<String?> = _pttPeer
    private val _me = MutableStateFlow<String?>(null)
    val me: StateFlow<String?> = _me
    /** 視訊縮成最小浮動視窗（App 內浮著、可拖；由 [ui.AccountCallOverlay] 畫在最上層）。 */
    private val _mini = MutableStateFlow(false)
    val mini: StateFlow<Boolean> = _mini
    fun setMini(on: Boolean) { _mini.value = on }
    data class Reaction(val id: String, val peer: String, val at: Long)
    data class BoardPoint(val x: Float, val y: Float)
    data class BoardMark(val page: String, val a: BoardPoint, val b: BoardPoint)
    /** 視訊畫布（一起看照片、圈選）：owner=null 表示自己開的分享；別人的分享 owner=對方 contact。 */
    data class BoardView(val id: String, val owner: String?, val page: String, val index: Int, val total: Int,
                         val image: Bitmap?, val marks: List<BoardMark>)
    /** 視訊裡的快捷反應（❤️😂🎉＋片語；本機立刻顯示，對方經訊號 reaction 收）。 */
    private val _reactions = MutableStateFlow<List<Reaction>>(emptyList())
    val reactions: StateFlow<List<Reaction>> = _reactions
    /** 這通從哪裡撥進來的（"calllog"→返回鈕顯示「‹ 通話紀錄」；"suggest"→「‹ 建議」；"chat"→「‹ 對話」；null→「‹ 聊天室」）。 */
    private val _origin = MutableStateFlow<String?>(null)
    val origin: StateFlow<String?> = _origin
    fun setOrigin(label: String?) { _origin.value = label }
    /** 視訊畫布狀態（null＝沒在分享）。 */
    private val _board = MutableStateFlow<BoardView?>(null)
    val board: StateFlow<BoardView?> = _board
    private var boardId = ""
    private var boardPageIds = emptyList<String>()
    private var boardImages = mutableMapOf<String, Bitmap>()
    private var boardB64 = mutableMapOf<String, String>()          // 自己的頁面（base64 JPEG），重傳用
    private var boardMarks = mutableMapOf<String, List<BoardMark>>()
    private val boardRx = ConcurrentHashMap<String, Array<String?>>()
    /** 通話結束畫面（掛斷／拒絕／稍後回覆）；按「回聊天室」或再撥時清掉。 */
    private val _ended = MutableStateFlow<Ended?>(null)
    val ended: StateFlow<Ended?> = _ended
    /** 翻譯字幕開關（照預覽：每次通話開始預設開）。 */
    private val _captionsOn = MutableStateFlow(true)
    val captionsOn: StateFlow<Boolean> = _captionsOn
    /** 這次通話的字幕（最新在後；畫面顯示最後兩行）。 */
    private val _subs = MutableStateFlow<List<SubLine>>(emptyList())
    val subs: StateFlow<List<SubLine>> = _subs
    /** 通話結束時顯示一次的字（對方掛斷、拒接、未接聽…）。 */
    val note = MutableStateFlow<String?>(null)
    /** 撥不出去／裝置問題，顯示一次。 */
    val problem = MutableStateFlow<String?>(null)

    private var callStartedAtMs = 0L
    private var connectedAtMs: Long? = null
    private var answeredIncoming = false
    private var pttUsed = false
    private var callTranslated = false
    private var ringStartMs = 0L
    private var ctx: Context? = null
    private var secret: String? = null
    private var myContact: String? = null
    private var watchJob: Job? = null
    private var signalJob: Job? = null
    private var iceJob: Job? = null
    /** 已拒接／已接／已取消的通話 id → 時間：舊的 presence 回應（按之前送出的）晚到時不能再把同一通當成新來電重響。 */
    private val dismissed = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private fun markDismissed(id: String?) {
        if (id == null) return
        val now = SystemClock.elapsedRealtime()
        dismissed[id] = now
        if (dismissed.size > 32) dismissed.entries.removeIf { now - it.value > 180_000 }
    }
    private fun isDismissed(id: String): Boolean {
        val t = dismissed[id] ?: return false
        return SystemClock.elapsedRealtime() - t <= 180_000
    }
    /** 叫 presence 長輪詢立刻回來重抓（撥打／接聽／掛斷後不等最多 20 秒）。 */
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private data class Polled(val raw: JSONObject?, val err: Int)
    @Volatile private var ice: List<PeerConnection.IceServer> = emptyList()

    private val pcs = ConcurrentHashMap<String, PeerConnection>()
    private val pendingC = ConcurrentHashMap<String, MutableList<IceCandidate>>()
    private val remoteSet = ConcurrentHashMap<String, Boolean>()

    private var audioSrc: AudioSource? = null
    private var audioTrk: AudioTrack? = null
    private var videoSrc: VideoSource? = null
    private var videoTrk: VideoTrack? = null
    private var capturer: CameraVideoCapturer? = null
    private var frontName: String? = null
    private var backName: String? = null
    private var texture: SurfaceTextureHelper? = null
    private var lease: MicrophoneControl.Lease? = null
    private var prevAudioMode: Int? = null

    /** 已登入帳號時開始看來電（V2Shell LaunchedEffect 呼叫；登出或關掉畫面就 [stopWatch]）。 */
    fun watch(c: Context) {
        val app = c.applicationContext
        val sec = AccountStore.deviceSecret(app)
        val ct = AccountStore.contact(app)
        if (sec == null || ct == null) { stopWatch(); return }
        if (watchJob?.isActive == true && sec == secret && ct == myContact) return
        stopWatch()
        AccountCallLog.init(app)
        ctx = app; secret = sec; myContact = ct; _me.value = ct
        iceJob = scope.launch {
            runCatching {
                val raw = withContext(Dispatchers.IO) { AccountClient.callsIce(sec) }
                ice = parseIce(raw)
            }
        }
        watchJob = scope.launch { presenceLoop(app, sec, ct) }
    }

    /** 停止看來電（登出）；進行中的通話也一起收掉。 */
    fun stopWatch() {
        watchJob?.cancel(); watchJob = null
        iceJob?.cancel(); iceJob = null
        if (_active.value != null || _incoming.value != null) finishNow(null)
        _incoming.value = null
        _me.value = null
        ctx?.let { AccountCallNotice.cancel(it) }
        secret = null; myContact = null; ctx = null
    }

    // ---------------- 對外動作 ----------------

    /** 撥打：to（好友）或 gid（群組）二選一。 */
    fun start(c: Context, to: String? = null, gid: String? = null, video: Boolean = false) {
        val app = c.applicationContext
        watch(app)
        val sec = secret ?: run { problem.value = "請先登入帳號".tr; return }
        problem.value = null
        // 回撥了：這個對象／群組的未接都算已回撥（未接列、徽章、建議提醒一起清）
        AccountCallLog.markReturned(peer = to, gid = gid)
        callStartedAtMs = System.currentTimeMillis(); ringStartMs = callStartedAtMs
        connectedAtMs = null; answeredIncoming = false; pttUsed = false; callTranslated = false
        scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) { AccountClient.callCreate(sec, to = to, gid = gid, video = video) }
                val info = parseCall(raw.optJSONObject("call") ?: return@launch)
                resetForCall()
                _video.value = video; _speaker.value = video; _muted.value = false; _camera.value = true
                _active.value = Active(info, outgoing = true, createdAtMs = System.currentTimeMillis())
                wake.trySend(Unit)
            } catch (e: Exception) {
                problem.value = acctFailure(e)
            }
        }
    }

    /** 接聽來電。[audioOnly] = 視訊來電但選「只用語音接聽」。 */
    fun answer(c: Context, audioOnly: Boolean = false) {
        val app = c.applicationContext
        watch(app)
        val inc = _incoming.value ?: return
        val sec = secret ?: return
        markDismissed(inc.id)
        AccountCallNotice.cancel(c)
        connectedAtMs = System.currentTimeMillis()
        callStartedAtMs = connectedAtMs!!
        answeredIncoming = true; pttUsed = false; callTranslated = false
        scope.launch {
            ctx?.let { Sounds.stop() }
            try {
                val raw = withContext(Dispatchers.IO) { AccountClient.callAction(sec, inc.id, "answer") }
                val info = parseCall(raw.optJSONObject("call") ?: return@launch)
                _incoming.value = null
                resetForCall()
                _video.value = info.video && !audioOnly; _speaker.value = info.video && !audioOnly; _muted.value = false; _camera.value = true
                _active.value = Active(info, outgoing = false, createdAtMs = System.currentTimeMillis())
                wake.trySend(Unit)
                onActive(info)
            } catch (e: Exception) {
                problem.value = acctFailure(e)
                _incoming.value = null
            }
        }
    }

    /** 通知列按「拒接」：不用等 App 畫面（[cid] 給了就只拒那一通）。 */
    fun declineFromNotice(c: Context, cid: String?) {
        val app = c.applicationContext
        watch(app)
        val inc = _incoming.value
        if (inc != null && (cid == null || inc.id == cid)) { decline(); return }
        // 畫面／狀態還沒對到那一通（App 在背景、剛被叫起來）：直接對 S1 拒接，鈴聲與震動先停
        app.let { Sounds.stop(); AccountCallNotice.cancel(it) }
        markDismissed(cid)
        val sec = secret ?: return
        if (cid == null) return
        scope.launch { runCatching { withContext(Dispatchers.IO) { AccountClient.callAction(sec, cid, "decline") } } }
    }

    /** 拒接來電：對 S1 拒接、停鈴聲震動、傳「現在不方便」給對方，顯示「已拒絕來電」。 */
    fun decline() {
        val inc = _incoming.value ?: return
        val sec = secret ?: return
        markDismissed(inc.id)
        logDeclined(inc)
        _incoming.value = null
        ctx?.let { Sounds.stop(); AccountCallNotice.cancel(it) }
        _ended.value = Ended.Declined(inc)
        wake.trySend(Unit)
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { AccountClient.callAction(sec, inc.id, "decline") } }
            sendQuickMessage(inc, "現在不方便，晚點回你。".tr)
        }
    }

    /** 稍後回覆：拒接並回一句「開會中，晚點回」，顯示「已回覆」。 */
    fun later() {
        val inc = _incoming.value ?: return
        val sec = secret ?: return
        markDismissed(inc.id)
        logDeclined(inc)
        _incoming.value = null
        ctx?.let { Sounds.stop(); AccountCallNotice.cancel(it) }
        _ended.value = Ended.Later(inc)
        wake.trySend(Unit)
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { AccountClient.callAction(sec, inc.id, "decline") } }
            sendQuickMessage(inc, "開會中，晚點回".tr)
        }
    }

    /** 收到對方拒接通知（拒接鈕）：已讀的拒接顯示結束畫面。 */
    private fun quickReplyCallEnded(info: Info) { /* 佔位：S1 目前沒有「稍後回覆」狀態，接到用 decline */ }

    /** 拒接／稍後回覆時傳一句到一對一或群組聊天室（讓對方知道）。 */
    private fun sendQuickMessage(info: Info, text: String) {
        val sec = secret ?: return
        val app = ctx ?: return
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val body = JSONObject().put("kind", "text").put("text", text)
                        .put("client", java.util.UUID.randomUUID().toString().replace("-", ""))
                        .put("lang", TranslateScene.myLang())
                    if (info.kind == "group" && info.gid != null) AccountClient.groupPost(sec, info.gid, body)
                    else {
                        val peer = info.members.firstOrNull { it.contact != myContact }?.contact ?: info.from
                        if (peer != myContact) AccountClient.dmRaw(sec, body.put("peer", peer))
                    }
                }
            }
        }
    }

    /** 新的通話開始前清掉上一通的結束畫面、字幕與開關（照預覽：字幕預設開）。 */
    private fun resetForCall() {
        callStartedAtMs = System.currentTimeMillis(); ringStartMs = callStartedAtMs
        connectedAtMs = null; answeredIncoming = false; pttUsed = false; callTranslated = false
        _origin.value = null
        _ended.value = null
        _subs.value = emptyList()
        _captionsOn.value = true
        _mini.value = false
        _reactions.value = emptyList()
        clearBoardLocal()
        problem.value = null
    }

    private fun clearBoardLocal() {
        _board.value = null; boardId = ""; boardPageIds = emptyList()
        boardImages.clear(); boardB64.clear(); boardMarks.clear(); boardRx.clear()
    }

    /** 開畫布：把選好的照片（最多 10 張）分享給通話成員一起看、一起畫紅線。 */
    suspend fun openBoard(c: Context, uris: List<Uri>): Boolean {
        val a = _active.value ?: return false
        if (uris.isEmpty()) return false
        val app = c.applicationContext
        val enc = withContext(Dispatchers.IO) {
            uris.take(10).mapNotNull { uri ->
                val tmp = File.createTempFile("acct-board-", ".jpg", app.cacheDir)
                try {
                    runCatching { FoodPhotos.encode(app, uri, tmp) }.getOrNull()?.takeIf { it.length() > 0 }?.readBytes()
                } finally { runCatching { tmp.delete() } }
            }
        }
        if (enc.isEmpty()) return false
        clearBoardLocal()
        val id = java.util.UUID.randomUUID().toString().replace("-", "").take(16)
        boardId = id
        boardPageIds = enc.indices.map { "p$it" }
        enc.forEachIndexed { i, bytes ->
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            boardB64["p$i"] = b64
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()?.let { boardImages["p$i"] = it }
        }
        val first = boardPageIds.first()
        _board.value = BoardView(id, null, first, 0, enc.size, boardImages[first], emptyList())
        val peers = boardPeers(a)
        // Show → Image 分段
        val show = JSONObject().put("type", "board").put("op", "show").put("board", id)
            .put("page", first).put("i", 0).put("n", enc.size)
        val chunks = enc[0].let { Base64.encodeToString(it, Base64.NO_WRAP) }.chunked(4000)
        peers.forEach { peer ->
            sendSignal(peer, JSONObject(show.toString()))
            chunks.forEachIndexed { k, part ->
                sendSignal(peer, JSONObject().put("type", "board").put("op", "image").put("board", id)
                    .put("page", first).put("i", k).put("n", chunks.size).put("d", part))
            }
        }
        return true
    }

    private fun boardPeers(a: Active): List<String> {
        val my = myContact ?: return emptyList()
        return if (a.info.kind == "group") listOf("*")
        else a.info.members.filter { it.contact != my && it.state == "joined" }.map { it.contact }
    }

    /** 換頁（只有分享者可以換）。 */
    fun boardSelect(index: Int) {
        val b = _board.value ?: return
        if (b.owner != null || index !in boardPageIds.indices || index == b.index) return
        val a = _active.value ?: return
        val page = boardPageIds[index]
        _board.value = b.copy(page = page, index = index, image = boardImages[page], marks = boardMarks[page].orEmpty())
        val show = JSONObject().put("type", "board").put("op", "show").put("board", boardId).put("page", page).put("i", index).put("n", boardPageIds.size)
        val peers = boardPeers(a)
        peers.forEach { sendSignal(it, JSONObject(show.toString())) }
        val b64 = boardB64[page] ?: return
        val chunks = b64.chunked(4000)
        peers.forEach { peer ->
            chunks.forEachIndexed { k, part ->
                sendSignal(peer, JSONObject().put("type", "board").put("op", "image").put("board", boardId)
                    .put("page", page).put("i", k).put("n", chunks.size).put("d", part))
            }
        }
    }

    fun boardMark(page: String, a: BoardPoint, b: BoardPoint) {
        val cur = _board.value ?: return
        if (cur.page != page) return
        val m = BoardMark(page, a, b)
        val list = (boardMarks[page].orEmpty() + m).takeLast(2048)
        boardMarks[page] = list
        _board.value = cur.copy(marks = list)
        val sig = JSONObject().put("type", "board").put("op", "mark").put("board", cur.id).put("page", page)
            .put("x", a.x).put("y", a.y).put("u", b.x).put("v", b.y)
        forwardBoard(sig, cur)
    }

    fun boardClear() {
        val cur = _board.value ?: return
        boardMarks[cur.page] = emptyList()
        _board.value = cur.copy(marks = emptyList())
        forwardBoard(JSONObject().put("type", "board").put("op", "clear").put("board", cur.id).put("page", cur.page), cur)
    }

    fun boardEnd() {
        val cur = _board.value ?: return
        val sig = JSONObject().put("type", "board").put("op", "end").put("board", cur.id)
        forwardBoard(sig, cur)
        clearBoardLocal()
    }

    /** 自己開的分享 → 送所有成員；別人分享的 → 只送回分享者（他再轉給其他人）。 */
    private fun forwardBoard(sig: JSONObject, cur: BoardView) {
        val a = _active.value ?: return
        if (cur.owner == null) boardPeers(a).forEach { sendSignal(it, JSONObject(sig.toString())) }
        else sendSignal(cur.owner, JSONObject(sig.toString()))
    }

    private fun onBoardSignal(from: String, s: JSONObject) {
        val op = s.optString("op")
        val bid = s.optString("board")
        val my = myContact
        if (op == "show") {
            val cur = _board.value
            if (cur != null && cur.owner == my && cur.id != bid) return          // 我自己是分享者：忽略舊的
            val id = bid.ifBlank { return }
            if (cur?.id != id) {
                clearBoardLocal(); boardId = id
            }
            val page = s.optString("page"); val i = s.optInt("i"); val n = s.optInt("n").coerceIn(1, 10)
            if (page.isBlank()) return
            boardRx.remove(page)
            _board.value = BoardView(id, from, page, i, n, boardImages[page], boardMarks[page].orEmpty())
            return
        }
        val cur = _board.value ?: return
        if (cur.id != bid) return
        when (op) {
            "image" -> {
                val page = s.optString("page").ifBlank { return }
                val part = s.optInt("i"); val count = s.optInt("n").coerceIn(1, 999)
                val data = s.optString("d").ifBlank { return }
                val arr = boardRx.getOrPut(page) { arrayOfNulls(count) }
                if (part !in arr.indices) return
                arr[part] = data
                if (arr.all { it != null }) {
                    val b64 = arr.filterNotNull().joinToString("")
                    val bytes = runCatching { Base64.decode(b64, Base64.NO_WRAP) }.getOrNull() ?: return
                    val bmp = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() ?: return
                    boardImages[page] = bmp
                    boardRx.remove(page)
                    val c = _board.value
                    if (c != null && c.page == page) _board.value = c.copy(image = bmp)
                }
            }
            "mark" -> {
                val page = s.optString("page"); if (page.isBlank()) return
                val m = BoardMark(page, BoardPoint(s.optDouble("x").toFloat(), s.optDouble("y").toFloat()),
                    BoardPoint(s.optDouble("u").toFloat(), s.optDouble("v").toFloat()))
                val list = (boardMarks[page].orEmpty() + m).takeLast(2048)
                boardMarks[page] = list
                if (cur.page == page) _board.value = cur.copy(marks = list)
                // 分享者收到參加者的線 → 轉給其他成員
                if (cur.owner == null) {
                    _active.value?.let { a -> boardPeers(a).filter { it != from }.forEach { sendSignal(it, JSONObject(s.toString())) } }
                }
            }
            "clear" -> {
                val page = s.optString("page").ifBlank { return }
                boardMarks[page] = emptyList()
                if (cur.page == page) _board.value = cur.copy(marks = emptyList())
                if (cur.owner == null) {
                    _active.value?.let { a -> boardPeers(a).filter { it != from }.forEach { sendSignal(it, JSONObject(s.toString()).put("type", "board").put("op", "clear")) } }
                }
            }
            "end" -> clearBoardLocal()
        }
    }

    /** 送快捷反應（❤️😂🎉／我懂了·請再說一次·請說慢一點）。 */
    fun sendReaction(id: String) {
        if (id !in VideoReactions.ids) return
        val a = _active.value ?: return
        val my = myContact ?: return
        _reactions.value = (_reactions.value + Reaction(id, my, SystemClock.elapsedRealtime())).takeLast(3)
        val sig = JSONObject().put("type", "reaction").put("id", id)
        if (a.info.kind == "group") sendSignal("*", sig)
        else a.info.members.filter { it.contact != my && it.state == "joined" }.forEach { sendSignal(it.contact, sig) }
    }

    fun clearEnded() { _ended.value = null }

    /** 掛斷／取消（撥號中＝cancel，已接通＝hangup）。已接通的掛斷顯示「通話結束」卡（時間＋字幕重點）。 */
    fun hangUp() {
        ctx?.let { Sounds.stop(); Sounds.stopRingback() }
        val a = _active.value ?: run { finishNow(null); return }
        markDismissed(a.info.id)
        val sec = secret
        val wasConnected = a.info.state == "active"
        val action = if (a.outgoing && a.info.state == "ringing") "cancel" else "hangup"
        val end = if (wasConnected) Ended.Hangup(a.info, elapsedSec(a), summaryPoints()) else null
        finishNow(null, end)
        wake.trySend(Unit)
        if (sec != null) scope.launch { runCatching { withContext(Dispatchers.IO) { AccountClient.callAction(sec, a.info.id, action) } } }
    }

    private fun elapsedSec(a: Active): Long = ((System.currentTimeMillis() - a.createdAtMs) / 1000).coerceAtLeast(0)

    /** 這通的重點：字幕（譯文優先）最後幾句，當「大D 已整理這通的重點」。 */
    private fun summaryPoints(): List<String> =
        _subs.value.mapNotNull { it.translated?.takeIf(String::isNotBlank) ?: it.text.takeIf(String::isNotBlank) }
            .distinct().takeLast(3)

    /** 翻譯字幕開關。 */
    fun setCaptions(on: Boolean) {
        if (_captionsOn.value == on) return
        _captionsOn.value = on
        if (on) startCaptions() else stopCaptions()
    }

    /** 我說的語言（辨識用）：介面語言 → 辨識語言。 */
    fun mySpeakTag(): String = when (TranslateScene.myLang()) { "en" -> "en-US"; "ko" -> "ko-KR"; else -> "zh-TW" }

    /** 對方說的語言（翻譯設定「說的語言」）。 */
    fun otherSpeakTag(c: Context): String = Settings.translateSource(c)

    fun setMuted(on: Boolean) {
        _muted.value = on
        applyMic()
    }

    /** 麥克風開關：一般通話＝看靜音；對講機＝只有按住說話中才開。 */
    private fun applyMic() {
        runCatching { audioTrk?.setEnabled(!_muted.value && (!_pttMode.value || _pttTalking.value)) }
    }

    fun setPttMode(on: Boolean) {
        if (_pttMode.value == on) return
        _pttMode.value = on
        if (on) pttUsed = true
        _pttTalking.value = false
        _pttPeer.value = null
        applyMic()
        ctx?.let { Sounds.pttBeep(it, release = false) }
    }

    /** 按住說話（只有對講機模式、已接通、頻道空閒）。 */
    fun pttDown() {
        if (!_pttMode.value || _pttTalking.value || _pttPeer.value != null) return
        if (_active.value?.info?.state != "active") return
        _pttTalking.value = true
        pttUpAt = 0L
        applyMic()
        ctx?.let { Sounds.pttBeep(it, release = false) }
        sendPtt("start")
    }

    /** 放開：關麥克風、嗶兩聲、讓出頻道。 */
    fun pttUp() {
        if (!_pttTalking.value) return
        _pttTalking.value = false
        pttUpAt = SystemClock.elapsedRealtime()
        applyMic()
        ctx?.let { Sounds.pttBeep(it, release = true) }
        sendPtt("stop")
    }

    private fun sendPtt(state: String) {
        val a = _active.value ?: return
        val my = myContact ?: return
        val sig = JSONObject().put("type", "ptt").put("state", state)
        if (a.info.kind == "group") sendSignal("*", sig)
        else a.info.members.firstOrNull { it.contact != my && it.state == "joined" }?.let { sendSignal(it.contact, sig) }
    }

    /** 語音／視訊互切：影像 track 早就協商好，這裡只開關 + 開始／停止收音；擴音跟著切。 */
    fun setVideo(on: Boolean) {
        if (_video.value == on) return
        _video.value = on
        _speaker.value = on
        applySpeaker(on)
        applyVideoEnabled()
        if (on) startCapture() else stopCapture()
    }

    fun setCamera(on: Boolean) {
        _camera.value = on
        applyVideoEnabled()
        if (_video.value) { if (on) startCapture() else stopCapture() }
    }

    /** 視訊中切換前／後鏡頭（照鏡頭名字換；摺疊機多顆鏡頭不會輪到別顆）。只有一顆鏡頭就不動。 */
    fun switchCamera() {
        val cap = capturer ?: return
        val target = (if (_front.value) backName else frontName) ?: return
        runCatching {
            cap.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                override fun onCameraSwitchDone(isFrontCamera: Boolean) { _front.value = isFrontCamera }
                override fun onCameraSwitchError(error: String?) {}
            }, target)
        }
    }

    fun setSpeaker(on: Boolean) {
        _speaker.value = on
        applySpeaker(on)
    }

    // ---------------- 來電／狀態長輪詢 ----------------

    private suspend fun presenceLoop(app: Context, sec: String, ct: String) {
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            // live 除了進行中的通話，也帶「正在響的來電」：群組通話別人先接走後狀態變 active，
            // S1 的 presence 只有帶 live 才會回這通（不帶 live 只回 state=ringing）→ 後面的人收不到來電可接
            val live = mutableListOf<String>()
            _active.value?.info?.id?.let { live += it }
            _incoming.value?.id?.let { if (it !in live) live += it }
            val poll = scope.async(Dispatchers.IO) {
                try { Polled(AccountClient.callsPresence(sec, live, 20), 0) }
                catch (e: Exception) {
                    Polled(null, if (e is AccountServiceError && e.code == 401) 401 else -1)
                }
            }
            // 撥打／接聽／掛斷會送 wake：立刻取消這次長輪詢、用新的 live 清單重抓
            val res = select<Polled?> {
                poll.onAwait { it }
                wake.onReceive { poll.cancel(); null }
            } ?: continue
            if (res.err == 401) { stopWatch(); return }
            val raw = res.raw
            if (raw == null) { delay(1500); continue }
            val arr = raw.optJSONArray("calls") ?: JSONArray()
            var ringing: Info? = null
            var mine: Info? = null
            val ids = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val info = runCatching { parseCall(arr.getJSONObject(i)) }.getOrNull() ?: continue
                ids += info.id
                if (_active.value?.info?.id == info.id) mine = info
                else if ((info.state == "ringing" || info.state == "active") && info.from != ct) {
                    // active 也收：群組通話別人先接聽後，我還是 ringing，要能接
                    val m = info.members.firstOrNull { it.contact == ct }
                    if (m != null && m.state == "ringing") ringing = info
                }
            }
            // 來電：新的就亮；原本那通不再回（取消／已接／已過期）就收
            val curIn = _incoming.value
            val staleRing = ringing != null && (isDismissed(ringing.id) || _active.value != null)
            if (ringing != null && !staleRing) {
                if (curIn?.id != ringing.id) {
                    _incoming.value = ringing
                    ringStartMs = System.currentTimeMillis()
                    val nm = ringing.fromName.ifBlank { ringing.members.firstOrNull { it.contact == ringing.from }?.name.orEmpty() }
                    AccountCallNotice.showIncoming(app, ringing.id, nm, ringing.video)
                } else if (curIn?.state != ringing.state) {
                    _incoming.value = ringing          // 別人先接了：來電頁換成 active（成員狀態更新），仍可按接聽
                }
            } else if (staleRing) {
                if (curIn != null && curIn.id == ringing?.id) { _incoming.value = null }
            } else if (curIn != null && curIn.id !in ids) {
                _incoming.value = null
                AccountCallNotice.cancel(app)
                // 響完沒接：記一筆未接來電（拒接的已在 decline() 記過，dismissed 不會重記）
                if (!isDismissed(curIn.id)) logMissed(curIn)
            }
            // 進行中的通話（只採信「這次真的有問 live 裡那通」的回應，避免舊的 live=[] 回應把剛撥出的通話收掉）
            val cur = _active.value
            if (cur != null && live.firstOrNull() == cur.info.id) {
                if (mine == null) finishNow("通話結束".tr)
                else onActive(mine)
            }
        }
    }

    /** 通話狀態更新：狀態字、成員進出、新成員的 PeerConnection / offer。 */
    private fun onActive(info: Info) {
        val a = _active.value ?: return
        if (a.info.id != info.id) return
        when (info.state) {
            "ended" -> {
                finishNow(endNote(info), if (a.info.state == "active") Ended.Hangup(info, elapsedSec(a), summaryPoints()) else null)
                return
            }
            "cancelled" -> { finishNow(if (a.outgoing) "已取消".tr else "對方已取消".tr); return }
            "missed" -> { finishNow("未接聽".tr); return }
            "declined" -> { finishNow("對方已拒接".tr); return }
        }
        _active.value = a.copy(info = info)
        if (info.state != "active") return
        if (connectedAtMs == null) connectedAtMs = System.currentTimeMillis()
        if (_captionsOn.value) startCaptions()
        val my = myContact ?: return
        if (audioTrk == null) ensureMedia()
        val joined = info.members.filter { it.state == "joined" && it.contact != my }.map { it.contact }
        // 有人離開了：收掉他的連線
        pcs.keys.filter { it !in joined }.forEach { dropPeer(it) }
        if (signalJob?.isActive != true) startSignals(info.id)
        joined.forEach { peer -> scope.launch { ensurePeer(peer, info.id, offer = my < peer) } }
    }

    private fun endNote(info: Info): String {
        val my = myContact
        val other = info.members.firstOrNull { it.contact != my }
        return when (other?.state) {
            "declined" -> "對方已拒接".tr
            "missed" -> "未接聽".tr
            "left" -> if (info.kind == "dm") "對方已掛斷".tr else "通話結束".tr
            else -> "通話結束".tr
        }
    }

    // ---------------- 訊號 ----------------

    private fun startSignals(cid: String) {
        val sec = secret ?: return
        signalJob?.cancel()
        signalJob = scope.launch {
            var after = 0
            while (isActive) {
                val raw = try {
                    withContext(Dispatchers.IO) { AccountClient.callSignals(sec, cid, after, 20) }
                } catch (e: Exception) {
                    if (e is AccountServiceError && (e.code == 401 || e.code == 404 || e.code == 409)) break
                    delay(1500); continue
                }
                val arr = raw.optJSONArray("signals") ?: continue
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    after = maxOf(after, o.optInt("seq"))
                    val from = o.optString("from")
                    val s = o.optJSONObject("signal") ?: continue
                    runCatching { onSignal(cid, from, s) }
                }
            }
        }
    }

    private fun sendSignal(peer: String, sig: JSONObject) {
        val sec = secret ?: return
        val cid = _active.value?.info?.id ?: return
        scope.launch { runCatching { withContext(Dispatchers.IO) { AccountClient.callSignal(sec, cid, peer, sig) } } }
    }

    private suspend fun ensurePeer(peer: String, cid: String, offer: Boolean) {
        if (pcs.containsKey(peer)) return
        val c = ctx ?: return
        val f = TalkP2P.factory(c, video = true)
        var servers = ice
        if (servers.isEmpty() && iceJob?.isActive == true) {
            withContext(Dispatchers.IO) { iceJob?.join() }
            servers = ice
        }
        val config = PeerConnection.RTCConfiguration(servers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        val pc = f.createPeerConnection(config, observer(peer)) ?: return
        pcs[peer] = pc
        pendingC[peer] = mutableListOf()
        remoteSet[peer] = false
        val stream = "acct-call"
        audioTrk?.let { runCatching { pc.addTrack(it, listOf(stream)) } }
        videoTrk?.let { runCatching { pc.addTrack(it, listOf(stream)) } }
        if (offer) sendOffer(pc, peer)
    }

    private fun observer(peer: String) = object : PeerConnection.Observer {
        override fun onIceCandidate(c: IceCandidate) {
            sendSignal(peer, JSONObject().put("type", "candidate").put("c", c.sdp).put("mid", c.sdpMid).put("idx", c.sdpMLineIndex))
        }
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
        override fun onSignalingChange(s: PeerConnection.SignalingState) {}
        override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {
            scope.launch {
                _connected.value = when (s) {
                    PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED ->
                        _connected.value + peer
                    PeerConnection.IceConnectionState.FAILED, PeerConnection.IceConnectionState.CLOSED ->
                        _connected.value - peer
                    else -> _connected.value
                }
            }
        }
        override fun onIceConnectionReceivingChange(b: Boolean) {}
        override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) {}
        override fun onAddStream(s: MediaStream) {}
        override fun onRemoveStream(s: MediaStream) {}
        override fun onDataChannel(dc: org.webrtc.DataChannel) {}
        override fun onRenegotiationNeeded() {}
        override fun onAddTrack(r: RtpReceiver, streams: Array<out MediaStream>) {
            val t = r.track()
            if (t is VideoTrack) {
                scope.launch { _remote.value = _remote.value + (peer to t) }
            }
        }
    }

    private fun sendOffer(pc: PeerConnection, peer: String) {
        pc.createOffer(object : Sdp() {
            override fun onCreateSuccess(d: SessionDescription) {
                pc.setLocalDescription(object : Sdp() {
                    override fun onSetSuccess() { sendSignal(peer, JSONObject().put("type", "offer").put("sdp", d.description)) }
                }, d)
            }
        }, MediaConstraints())
    }

    private fun onSignal(cid: String, from: String, s: JSONObject) {
        when (s.optString("type")) {
            "offer" -> scope.launch {
                ensurePeer(from, cid, offer = false)
                val pc = pcs[from] ?: return@launch
                pc.setRemoteDescription(object : Sdp() {
                    override fun onSetSuccess() {
                        drain(from)
                        pc.createAnswer(object : Sdp() {
                            override fun onCreateSuccess(d: SessionDescription) {
                                pc.setLocalDescription(object : Sdp() {
                                    override fun onSetSuccess() { sendSignal(from, JSONObject().put("type", "answer").put("sdp", d.description)) }
                                }, d)
                            }
                        }, MediaConstraints())
                    }
                }, SessionDescription(SessionDescription.Type.OFFER, s.optString("sdp")))
            }
            "answer" -> scope.launch {
                val pc = pcs[from] ?: return@launch
                pc.setRemoteDescription(object : Sdp() {
                    override fun onSetSuccess() { drain(from) }
                }, SessionDescription(SessionDescription.Type.ANSWER, s.optString("sdp")))
            }
            "ptt" -> {
                val state = s.optString("state")
                if (state == "start") {
                    // 不蓋台：對方開始說話，我這邊自動放開並鎖住按鈕
                    if (_pttTalking.value) { _pttTalking.value = false; applyMic() }
                    _pttPeer.value = from
                    ctx?.let { Sounds.pttBeep(it, release = false) }
                } else if (state == "stop") {
                    if (_pttPeer.value == from) _pttPeer.value = null
                    ctx?.let { Sounds.pttBeep(it, release = true) }
                }
            }
            "caption" -> runCatching { onCaptionSignal(from, s) }
            "board" -> runCatching { onBoardSignal(from, s) }
            "reaction" -> {
                val id = s.optString("id")
                if (id in VideoReactions.ids) _reactions.value = (_reactions.value + Reaction(id, from, SystemClock.elapsedRealtime())).takeLast(3)
            }
            "candidate" -> {
                val cand = IceCandidate(s.optString("mid"), s.optInt("idx"), s.optString("c"))
                val pc = pcs[from]
                if (pc == null) {
                    scope.launch {
                        ensurePeer(from, cid, offer = false)
                        val p = pcs[from] ?: return@launch
                        val now = synchronized(pendingC) { if (remoteSet[from] == true) true else { pendingC.getOrPut(from) { mutableListOf() } += cand; false } }
                        if (now) p.addIceCandidate(cand)
                    }
                } else {
                    val now = synchronized(pendingC) { if (remoteSet[from] == true) true else { pendingC.getOrPut(from) { mutableListOf() } += cand; false } }
                    if (now) pc.addIceCandidate(cand)
                }
            }
        }
    }

    /** 遠端描述設好：先到的候選在鎖外加入（避免與 signaling 執行緒互等）。 */
    private fun drain(peer: String) {
        val queued = synchronized(pendingC) {
            remoteSet[peer] = true
            pendingC[peer]?.toList().also { pendingC[peer]?.clear() } ?: emptyList()
        }
        val pc = pcs[peer]
        queued.forEach { runCatching { pc?.addIceCandidate(it) } }
    }

    private open class Sdp : SdpObserver {
        override fun onCreateSuccess(d: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(e: String?) {}
        override fun onSetFailure(e: String?) {}
    }

    // ---------------- 媒體 ----------------

    /** 第一次需要麥克風／鏡頭時才建（響鈴中不佔麥克風）。 */
    private fun ensureMedia() {
        if (audioTrk != null) return
        val c = ctx ?: return
        val l = MicrophoneControl.app.acquire(MicrophoneControl.Owner.REMOTE_TALK)
        if (l == null) { problem.value = "麥克風被其他功能佔用".tr; return }
        lease = l
        runCatching {
            val f = TalkP2P.factory(c, video = true)
            val asrc = f.createAudioSource(MediaConstraints())
            audioSrc = asrc
            audioTrk = f.createAudioTrack("acct-call-audio", asrc).also { it.setEnabled(!_muted.value) }
            val en = if (Camera2Enumerator.isSupported(c)) Camera2Enumerator(c) else Camera1Enumerator()
            val camName = en.deviceNames.firstOrNull(en::isFrontFacing) ?: en.deviceNames.firstOrNull() ?: error("no camera")
            val cap = en.createCapturer(camName, null) ?: error("no camera")
            frontName = en.deviceNames.firstOrNull(en::isFrontFacing)
            backName = en.deviceNames.firstOrNull(en::isBackFacing)
            _front.value = runCatching { en.isFrontFacing(camName) }.getOrDefault(true)
            capturer = cap
            val h = SurfaceTextureHelper.create("AccountCallCamera", TalkP2P.egl.eglBaseContext) ?: error("no texture")
            texture = h
            val vsrc = f.createVideoSource(false)
            videoSrc = vsrc
            cap.initialize(h, c, vsrc.capturerObserver)
            val vt = f.createVideoTrack("acct-call-video", vsrc)
            vt.setEnabled(_video.value && _camera.value)
            videoTrk = vt
            _local.value = vt
            if (_video.value && _camera.value) startCapture()
            val am = c.getSystemService(AudioManager::class.java)
            prevAudioMode = am?.mode
            runCatching { am?.mode = AudioManager.MODE_IN_COMMUNICATION }
            VideoAudioRoute.start(c)
            applySpeaker(_speaker.value)
        }.onFailure { problem.value = "無法開啟麥克風或鏡頭".tr }
    }

    private fun applyVideoEnabled() { runCatching { videoTrk?.setEnabled(_video.value && _camera.value) } }

    private fun startCapture() {
        val cap = capturer ?: return
        Thread { runCatching { cap.startCapture(640, 480, 15) } }.start()
    }

    private fun stopCapture() {
        val cap = capturer ?: return
        Thread { runCatching { cap.stopCapture() } }.start()
    }

    private fun applySpeaker(on: Boolean) {
        val c = ctx ?: return
        val outs = VideoAudioRoute.outs.value
        if (outs.isNotEmpty()) {
            val pick = if (on) outs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                       else outs.firstOrNull { it.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            if (pick != null) { VideoAudioRoute.select(c, pick.key); return }
        }
        runCatching { c.getSystemService(AudioManager::class.java)?.isSpeakerphoneOn = on }
    }

    private fun dropPeer(peer: String) {
        pcs.remove(peer)?.let { pc -> runCatching { pc.close() }; runCatching { pc.dispose() } }
        pendingC.remove(peer); remoteSet.remove(peer)
        _remote.value = _remote.value - peer
        _connected.value = _connected.value - peer
    }

    /** 收掉這一通（本機）：訊號、PeerConnection、媒體、音訊模式。 */
    private fun cleanup() {
        signalJob?.cancel(); signalJob = null
        stopCaptions()
        pcs.keys.toList().forEach { dropPeer(it) }
        _remote.value = emptyMap(); _connected.value = emptySet()
        runCatching { capturer?.stopCapture() }
        runCatching { capturer?.dispose() }
        runCatching { videoTrk?.dispose() }
        runCatching { videoSrc?.dispose() }
        runCatching { texture?.dispose() }
        runCatching { audioTrk?.dispose() }
        runCatching { audioSrc?.dispose() }
        capturer = null; videoTrk = null; videoSrc = null; texture = null; audioTrk = null; audioSrc = null
        frontName = null; backName = null; _front.value = true
        _local.value = null
        val c = ctx
        if (c != null) {
            runCatching { VideoAudioRoute.stop(c) }
            prevAudioMode?.let { m -> runCatching {
                val am = c.getSystemService(AudioManager::class.java)
                if (am != null && am.mode == AudioManager.MODE_IN_COMMUNICATION) am.mode = m
            } }
        }
        prevAudioMode = null
        runCatching { MicrophoneControl.app.release(lease) }
        lease = null
    }

    private fun finishNow(noteText: String?, ended: Ended? = null) {
        ctx?.let { AccountCallNotice.cancel(it) }
        _active.value?.let { a -> runCatching { logActive(a) } }
        cleanup()
        _active.value = null
        _mini.value = false
        _reactions.value = emptyList()
        clearBoardLocal()
        if (ended != null) _ended.value = ended
        _pttTalking.value = false
        _pttPeer.value = null
        _muted.value = false
        _speaker.value = false
        _video.value = false
        _camera.value = true
        if (noteText != null) note.value = noteText
    }

    private fun acctFailure(e: Exception): String {
        if (e is kotlinx.coroutines.CancellationException) throw e
        val se = e as? AccountServiceError
        return se?.serverMessage?.takeIf { it.isNotBlank() } ?: accountErrorText(se?.code ?: 503, null)
    }

    // ---------------- 通話字幕（翻譯） ----------------

    private var capJob: Job? = null
    /** 對講機剛放開的時間：辨識結果比放開晚到（約 1 秒），這段時間內照樣收成字幕。 */
    private var pttUpAt = 0L

    private fun stopCaptions() { capJob?.cancel(); capJob = null }

    private fun addSub(line: SubLine) {
        val list = _subs.value
        val last = list.lastOrNull()
        // 同一邊連續同一句（辨識器重複吐同段）就不重複加
        if (last != null && last.mine == line.mine && last.contact == line.contact && last.text == line.text) return
        _subs.value = (list + line).takeLast(8)
    }

    private fun updateSub(id: Long, change: (SubLine) -> SubLine) {
        _subs.value = _subs.value.map { if (it.id == id) change(it) else it }
    }

    /** 自己的聲音（WebRTC 麥克風 PCM）→ 辨識 → 顯示我的字幕、送給對方、翻成對方的語言。 */
    private fun publishMine(text: String, locale: String) {
        val a = _active.value ?: return
        val c = ctx ?: return
        if (!_captionsOn.value || _muted.value) return
        // 對講機：只有按住時有收音，但辨識結果會晚到；放開 4 秒內拿到的照樣當字幕
        if (_pttMode.value && !_pttTalking.value && SystemClock.elapsedRealtime() - pttUpAt > 4_000) return
        val my = myContact ?: return
        val myMl = TranslateLangs.mlkitOf(locale) ?: "zh"
        val otherTag = otherSpeakTag(c)
        callTranslated = true
        val id = System.nanoTime()
        addSub(SubLine(id, true, my, "", locale, text, null, otherTag))
        val sig = JSONObject().put("type", "caption").put("lang", locale).put("text", text.take(200))
        if (a.info.kind == "group") sendSignal("*", sig)
        else a.info.members.filter { it.contact != my && it.state == "joined" }.forEach { sendSignal(it.contact, sig) }
        val otherMl = TranslateLangs.mlkitOf(otherTag)
        if (otherMl != null && otherMl != myMl) scope.launch {
            val app = ctx ?: return@launch
            val out = TranslateScene.translate(app, text, myMl, otherMl) ?: return@launch
            updateSub(id) { it.copy(translated = out) }
            if (Settings.autoSpeak(app) && !HostTaigi.isHostLang(otherTag)) Speaker.speak(app, out, otherMl)
        }
    }

    /** 對方的字幕（訊號 type=caption）→ 翻成我的語言顯示。 */
    private fun onCaptionSignal(from: String, s: JSONObject) {
        val text = s.optString("text").trim()
        if (text.isEmpty()) return
        val a = _active.value ?: return
        val c = ctx ?: return
        val lang = s.optString("lang").ifBlank { "zh-TW" }
        val name = a.info.members.firstOrNull { it.contact == from }?.name?.ifBlank { null } ?: from.take(6)
        val id = System.nanoTime()
        addSub(SubLine(id, false, from, name, lang, text, null, mySpeakTag()))
        val myTag = mySpeakTag()
        val srcMl = TranslateLangs.mlkitOf(lang)
        val myMl = TranslateLangs.mlkitOf(myTag) ?: "zh"
        if (srcMl != null && srcMl != myMl) scope.launch {
            val app = ctx ?: return@launch
            val out = TranslateScene.translate(app, text, srcMl, myMl) ?: return@launch
            updateSub(id) { it.copy(translated = out) }
        }
    }

    /** 開始抓自己的聲音做字幕（Android 13+ 手機辨識；跟視訊通話字幕同一套 captureSpeech）。 */
    private fun startCaptions() {
        if (capJob?.isActive == true) return
        val c = ctx ?: return
        if (!_captionsOn.value || Build.VERSION.SDK_INT < 33) return
        if (_active.value?.info?.state != "active") return
        val locale = mySpeakTag()
        capJob = scope.launch {
            val engines = buildList {
                if (SpeechRecognizer.isOnDeviceRecognitionAvailable(c)) add(null)
                if (Settings.allowOnlineRecognition(c)) addAll(TranslateLangs.services(c))
            }
            var eng = 0
            var fails = 0
            while (isActive && _captionsOn.value && _active.value != null && eng < engines.size) {
                var got = false
                val outcome = try {
                    captureSpeech(c, engines[eng], locale, onListening = {}) { raw ->
                        got = true; fails = 0
                        for (text in VideoCaptionHistory.segments(raw)) publishMine(text, locale)
                    }
                } catch (ce: CancellationException) { throw ce } catch (e: Exception) { CaptureOutcome.FAILED }
                when (outcome) {
                    CaptureOutcome.RETRY -> if (got) fails = 0
                    CaptureOutcome.NEXT -> { eng++; fails = 0 }
                    CaptureOutcome.FAILED -> if (++fails >= 3) { eng++; fails = 0 }
                }
                delay(450)
            }
        }
    }

    // ---------------- 通話紀錄（畫面 42；本機保存，S1 A30 後同步） ----------------

    private fun logEntry(info: Info, dir: String, durSec: Int, ringSec: Int) {
        val me = myContact
        val outgoing = dir.startsWith("out")
        val other = if (info.kind == "dm") info.members.firstOrNull { it.contact != me } else null
        val peer = if (info.kind == "dm") (other?.contact ?: (if (outgoing) info.to else info.from).takeIf { it != me }) else null
        val gid = if (info.kind == "group") info.gid else null
        val name = if (info.kind == "group") {
            gid?.let { runCatching { AccountGroupsStore.find(it)?.name }.getOrNull() }?.takeIf { it.isNotBlank() } ?: "群組通話".tr
        } else {
            other?.name?.takeIf { it.isNotBlank() } ?: info.fromName.takeIf { it.isNotBlank() && !outgoing }
                ?: peer ?: "未知".tr
        }
        val groupKind = if (gid != null) runCatching { AccountGroupsStore.find(gid)?.kind }.getOrNull() else null
        val participants = if (info.kind == "group") info.members.count { it.state == "joined" }.coerceAtLeast(1) else 1
        AccountCallLog.add(CallLogEntry(
            id = info.id + "-" + System.currentTimeMillis(), peer = peer, gid = gid, name = name,
            kind = if (info.video) "video" else "voice", ptt = pttUsed, groupKind = groupKind, dir = dir,
            at = (callStartedAtMs.takeIf { it > 0 } ?: System.currentTimeMillis()),
            durSec = durSec, ringSec = ringSec, returned = false, translated = callTranslated,
            participants = participants,
        ))
    }

    private fun logActive(a: Active) {
        val now = System.currentTimeMillis()
        val connected = connectedAtMs != null
        val dir = when {
            connected && a.outgoing -> "out"
            connected && !a.outgoing -> "in"
            a.outgoing -> "out_missed"
            else -> "in"
        }
        val dur = if (connected) ((now - (connectedAtMs ?: now)) / 1000).toInt().coerceAtLeast(0) else 0
        val ring = if (connected) 0 else ((now - (ringStartMs.takeIf { it > 0 } ?: now)) / 1000).toInt().coerceAtLeast(0)
        logEntry(a.info, dir, dur, ring)
    }

    private fun logDeclined(inc: Info) {
        val now = System.currentTimeMillis()
        val ring = ((now - (ringStartMs.takeIf { it > 0 } ?: now)) / 1000).toInt().coerceAtLeast(0)
        logEntry(inc, "declined", 0, ring)
    }

    private fun logMissed(inc: Info) {
        val now = System.currentTimeMillis()
        val ring = ((now - (ringStartMs.takeIf { it > 0 } ?: now)) / 1000).toInt().coerceAtLeast(0)
        logEntry(inc, "missed", 0, ring)
    }

    // ---------------- 解析 ----------------

    private fun parseIce(raw: JSONObject): List<PeerConnection.IceServer> {
        val out = mutableListOf<PeerConnection.IceServer>()
        val arr = raw.optJSONArray("ice_servers") ?: return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val urls = o.optJSONArray("urls")
            val first = urls?.let { u -> (0 until u.length()).map { u.optString(it) }.filter { it.isNotBlank() } } ?: continue
            val user = o.optString("username").ifBlank { null }
            val cred = o.optString("credential").ifBlank { null }
            first.forEach { url ->
                runCatching {
                    val b = PeerConnection.IceServer.builder(url)
                    if (user != null && cred != null) b.setUsername(user).setPassword(cred)
                    out += b.createIceServer()
                }
            }
        }
        return out
    }

    private fun parseCall(o: JSONObject): Info {
        val members = mutableListOf<Member>()
        o.optJSONArray("members")?.let { arr ->
            for (i in 0 until arr.length()) {
                val m = arr.optJSONObject(i) ?: continue
                members += Member(m.optString("contact"), m.optString("name"), m.optString("state"))
            }
        }
        return Info(
            id = o.optString("id"), room = o.optString("room"), kind = o.optString("kind", "dm"),
            to = o.optString("to").ifBlank { null }, gid = o.optString("gid").ifBlank { null },
            from = o.optString("from"), fromName = o.optString("from_name"),
            video = o.optBoolean("video"), state = o.optString("state"), members = members,
        )
    }
}
