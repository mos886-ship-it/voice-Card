package com.example.wristai

import com.example.voiceai.talkcore.TalkEcho
import com.example.voiceai.talkcore.TalkCaptionGate
import com.example.voiceai.talkcore.TalkGroup

import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.voiceai.shared.AudioSpec
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 遠距對話（兩地即時翻譯）：兩支手機透過大D的主機（local-ai/talk.py）轉送文字與每句的原聲。
 *
 * - 自己說的話：[TalkAudio.Mic] 收音，餵手機辨識（[LiveCaptions]，照停頓切句、不要提示聲）；
 *   每句（含還在說的暫時句）送原文＋語言，說完的那句連同原聲片段一起送。
 * - 對方的話：在自己手機上翻成自己的語言（ML Kit），先播對方的原聲、再唸翻譯（[TalkAudio.Player]），像有口譯在旁邊。
 * - 通話對象：開房、加入後記住對方（[TalkStore]），之後直接打給他；App 開著時每 20 秒回報上線、看誰在線上、誰打來。
 * - 每次對話存在手機上（文字＋雙方原聲），可以回播。
 */
object RemoteTalk {
    private const val TAG = "RemoteTalk"
    private const val PRESENCE_MS = 20_000L

    data class Member(val id: String, val name: String, val lang: String, val owner: Boolean, val contact: String?, val p2p: Boolean = false)

    /** 對話的一句：[mine] = 自己說的；[translated] = 翻成自己語言的（自己說的那句顯示對方看到的語言）。 */
    data class Line(val key: String, val from: String, val name: String, val original: String, val lang: String,
                    val translated: String?, val mine: Boolean, val final: Boolean, val system: String? = null, val audio: String? = null)

    data class State(
        val room: String? = null,
        val link: String? = null,
        val me: String? = null,
        val members: List<Member> = emptyList(),
        val lines: List<Line> = emptyList(),
        val connected: Boolean = false,
        val ended: Boolean = false,
        val error: String? = null,
        val busy: Boolean = false,
        /** 打出去、等對方接（對方加入前顯示「撥號中」）。 */
        val calling: String? = null,
        /** 跟對方點對點直連了（文字、原聲不經過主機）。 */
        val direct: Boolean = false,
        /** 通話為什麼結束（對方拒接、對方已掛斷、對方未接聽）；對話頁上面顯示。 */
        val note: String? = null,
        /** 系統把這通保留了（一般電話打進來）；要按「繼續」才回來。 */
        val held: Boolean = false,
    )

    /** 來電 / 未接：[live] = 還可以接（2 分鐘內、房間還在）。 */
    data class Call(val base: String, val room: String, val code: String, val from: String, val name: String, val lang: String,
                    val live: Boolean, val at: Long,
                    /** 群組通話：群組 id、名稱（一般通話是 null）。 */
                    val group: String? = null, val gname: String? = null)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** 上線中的通話對象：「id@主機」→ 在線上。 */
    private val _online = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val online: StateFlow<Map<String, Boolean>> = _online.asStateFlow()
    private val _calls = MutableStateFlow<List<Call>>(emptyList())
    val calls: StateFlow<List<Call>> = _calls.asStateFlow()

    /** 收到的邀請連結（[MainActivity] 收到 dylan://talk 時設；對話頁看到就問要不要加入）。 */
    val pendingInvite = MutableStateFlow<String?>(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    /** 這次連上的位址（家裡網路或外面）。 */
    private var base: String? = null
    /** 這台主機的代表位址（身分、通話對象都記在這個名下）。 */
    private var canon: String? = null
    private var lan: String? = null
    private var token: String? = null
    private var pollJob: Job? = null
    private var sendJob: Job? = null
    private var presenceJob: Job? = null
    private val translators = mutableMapOf<Pair<String, String>, Translator>()
    /** 已經送過的自己那幾句：LiveCaptions 的行號 → 最後送出的文字與是否定稿。 */
    private val captionGate = TalkCaptionGate()
    /** 自己每一句開始的樣本位置（剪原聲用）。 */
    private val lineStart = mutableMapOf<Long, Long>()
    /** 每句第一次出字的時間（回音比對：對方那句比這句晚到＝同房，不算回音）。 */
    private val lineSeen = mutableMapOf<Long, Long>()
    private var lastEnd = 0L
    /** 這次對話的記錄（存檔用）。 */
    private var talk: TalkStore.Talk? = null
    /** 點對點直連（[TalkP2P]）；主機的 STUN 連接埠（0 = 主機沒開 STUN）。 */
    @Volatile private var p2p: TalkP2P? = null
    /** 直連只在房間剛好兩個人時用（第三個人只收得到經主機的）。 */
    private fun directLink(): TalkP2P? = p2p?.takeIf { it.open && _state.value.members.size == 2 }
    private var stunPort = 0

    private fun update(f: (State) -> State) { _state.value = f(_state.value) }
    private fun keyOf(id: String, b: String) = "$id@$b"
    fun isOnline(k: TalkStore.Contact) = _online.value[keyOf(k.id, k.base)] == true

    /** 我說的語言（辨識代碼）與我看的語言（ML Kit 代碼）。 */
    /** 我說的語言；台語（經大D的主機）對講機還不能用（放開後要等主機），先當國語。 */
    private fun mySource(c: Context) = Settings.translateSource(c).let { if (HostTaigi.isHostLang(it)) "zh-TW" else it }
    private fun myReading(c: Context) = TranslateLangs.mlkitOf(mySource(c)) ?: "zh"
    private fun myName(c: Context) = c.getSharedPreferences("wristai_settings", 0).getString("talk_name", null) ?: Build.MODEL.take(20)

    /** 播對方的原聲 / 唸翻譯（設定）。 */
    fun playOriginal(c: Context) = c.getSharedPreferences("wristai_settings", 0).getBoolean("talk_play_original", true)
    fun setPlayOriginal(c: Context, v: Boolean) = c.getSharedPreferences("wristai_settings", 0).edit().putBoolean("talk_play_original", v).apply()
    fun speakTranslation(c: Context) = c.getSharedPreferences("wristai_settings", 0).getBoolean("talk_speak", true)
    fun setSpeakTranslation(c: Context, v: Boolean) = c.getSharedPreferences("wristai_settings", 0).edit().putBoolean("talk_speak", v).apply()

    // ---------- HTTP ----------
    internal fun http(method: String, url: String, body: JSONObject? = null, auth: String? = null, talkToken: String? = null,
                     contactToken: String? = null, readMs: Int = 15_000, raw: ByteArray? = null,
                     contentType: String = "audio/mp4"): Pair<Int, JSONObject> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 6_000
            readTimeout = readMs
            setRequestProperty("Content-Type", if (raw != null) contentType else "application/json; charset=utf-8")
            auth?.let { setRequestProperty("Authorization", "Bearer $it") }
            talkToken?.let { setRequestProperty("X-Talk-Token", it) }
            contactToken?.let { setRequestProperty("X-Contact-Token", it) }
            val bytes = raw ?: body?.toString()?.toByteArray(Charsets.UTF_8)
            if (bytes != null) { doOutput = true; setFixedLengthStreamingMode(bytes.size); outputStream.use { it.write(bytes) } }
        }
        try {
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return code to (runCatching { JSONObject(text) }.getOrNull() ?: JSONObject())
        } finally { conn.disconnect() }
    }

    private fun download(url: String, talkToken: String, out: File): Boolean = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000; readTimeout = 20_000; setRequestProperty("X-Talk-Token", talkToken)
        }
        try {
            if (conn.responseCode != 200) return false
            out.parentFile?.mkdirs()
            conn.inputStream.use { i -> out.outputStream().use { i.copyTo(it) } }
            true
        } finally { conn.disconnect() }
    }.getOrDefault(false)

    /** 主機回的錯誤 → 給人看的文字。舊版主機沒有遠距對話（回 404「not found」）→ 請在 Mac 上更新。 */
    private fun errorText(code: Int, j: JSONObject): String {
        val e = j.optString("error")
        if (code == 404 && (e.isBlank() || e.equals("not found", true))) return "大D的主機還沒有遠距對話功能：請在 Mac 上重新部署大D的主機（更新到最新版）".tr
        return e.ifBlank { "連線失敗（{0}）".trf(code) }
    }

    /** 主機回的身分 → 存起來（token 只有第一次給）。 */
    private fun keepIdentity(c: Context, b: String, j: JSONObject) {
        val ct = j.optJSONObject("contact") ?: return
        TalkStore.saveIdentity(c, b, ct.optString("id"), ct.optString("token").ifBlank { null })
    }

    /** 進房：[b] 代表位址、[connected] 實際連上的位址。 */
    private fun enter(c: Context, b: String, l: String?, j: JSONObject, link: String?, calling: String? = null, connected: String = b) {
        canon = b; base = connected; lan = l; token = j.optString("token")
        stunPort = j.optInt("stun_port"); p2p?.close(); p2p = null
        keepIdentity(c, b, j)
        val room = j.optString("room")
        talk = TalkStore.Talk(room + "_" + System.currentTimeMillis(), System.currentTimeMillis(), 0, emptyList(), emptyList())
        update { State(room = room, link = link, me = j.optString("member"), connected = true, calling = calling) }
        TalkEcho.clear()
        TalkAudio.Route.begin(c)   // 通話音訊模式（回音消除）、喇叭或耳機
        // 系統的通話架構：撥出的告訴系統；接聽的（系統裡已經有那通來電）設成接通
        if (calling != null) TalkTelecom.outgoing(c, room, calling) else TalkTelecom.active(room)
        startLoops(c)
    }

    // ---------- 開房 / 加入 / 打給對象 / 離開 ----------
    /** 開一間房（要配對過大D的主機）。 */
    fun create(c: Context) {
        val ctx = c.applicationContext
        if (!com.example.wristai.ai.LocalHost.configured(ctx)) {
            update { State(error = "開遠距對話要先跟大D的主機配對（設定 → 大D的主機）".tr) }; return
        }
        update { State(busy = true) }
        scope.launch {
            val url = com.example.wristai.ai.LocalHost.url(ctx).trimEnd('/')
            val body = JSONObject().put("name", myName(ctx)).put("lang", mySource(ctx)).put("p2p", true)
            TalkStore.identity(ctx, url)?.let { body.put("contact", it.token) }
            val res = withContext(Dispatchers.IO) {
                runCatching { http("POST", "$url/v1/talk", body, auth = com.example.wristai.ai.LocalHost.token(ctx)) }
            }
            res.onSuccess { (code, j) ->
                if (code != 200) { update { State(error = errorText(code, j)) }; return@onSuccess }
                val link = j.optString("link")
                enter(ctx, url, Uri.parse(link).getQueryParameter("lan"), j, link)
            }.onFailure { e -> update { State(error = "連不到大D的主機：{0}".trf(e.message)) } }
        }
    }

    /** 用邀請連結加入（先試家裡網路的位址，再試外面的）。 */
    fun join(c: Context, link: String) {
        val u = runCatching { Uri.parse(link.trim()) }.getOrNull()
        val room = u?.getQueryParameter("room"); val code = u?.getQueryParameter("code")
        val url = u?.getQueryParameter("url")?.trimEnd('/'); val l = u?.getQueryParameter("lan")?.trimEnd('/')
        if (room.isNullOrBlank() || code.isNullOrBlank() || (url == null && l == null)) { update { State(error = "邀請連結看不懂".tr) }; return }
        joinRoom(c, url ?: l!!, l, room, code)
    }

    /** 加入某台主機上的房間（[b] 是主機記住身分用的位址，[l] 是家裡網路的位址，先試）。 */
    private fun joinRoom(c: Context, b: String, l: String?, room: String, code: String) {
        val ctx = c.applicationContext
        update { State(busy = true) }
        scope.launch {
            var last: String? = null
            for (url in listOfNotNull(l, b).distinct()) {
                val body = JSONObject().put("room", room).put("code", code).put("name", myName(ctx)).put("lang", mySource(ctx)).put("p2p", true)
                TalkStore.identity(ctx, b)?.let { body.put("contact", it.token) }
                val res = withContext(Dispatchers.IO) { runCatching { http("POST", "$url/v1/talk/join", body) } }
                val (status, j) = res.getOrElse { last = it.message; continue }
                if (status != 200) { update { State(error = errorText(status, j)) }; return@launch }
                enter(ctx, b, l, j, null, connected = url)
                return@launch
            }
            update { State(error = "連不到對方的主機：{0}".trf(last)) }
        }
    }

    /** 接來電。 */
    fun answer(c: Context, call: Call) {
        _calls.value = _calls.value.filterNot { it.room == call.room }
        val k = TalkStore.contacts.value.firstOrNull { it.id == call.from && it.base == call.base }
        joinRoom(c, call.base, k?.lan, call.room, call.code)
    }

    /** 群組通話：主機開好房、其他人都在響（[TalkGroups.startCall]）；我直接進房等人加入。 */
    fun callGroup(c: Context, g: TalkGroup) {
        val ctx = c.applicationContext
        update { State(busy = true) }
        scope.launch {
            runCatching { TalkGroups.startCall(ctx, g) }
                .onSuccess { j -> enter(ctx, g.base, TalkStore.contacts.value.firstOrNull { it.base == g.base }?.lan, j, null, calling = g.name) }
                .onFailure { e -> update { State(error = e.message) } }
        }
    }

    /** 加入群組聊天室裡的通話（3 小時內；一般的加入）。 */
    fun joinGroupCall(c: Context, g: TalkGroup, room: String, code: String) {
        joinRoom(c, g.base, TalkStore.contacts.value.firstOrNull { it.base == g.base }?.lan, room, code)
    }

    /** 看過的未接來電拿掉。 */
    /** 未接來電拿掉；[decline] = 響著時按「拒接」（一對一的話撥的人會看到「對方拒接」）。 */
    fun dismiss(c: Context, call: Call, decline: Boolean = false) {
        _calls.value = _calls.value.filterNot { it.room == call.room }
        if (decline) TalkTelecom.ended(call.room, "declined") else TalkTelecom.ringStopped(call.room)
        val id = TalkStore.identity(c, call.base) ?: return
        scope.launch(Dispatchers.IO) {
            runCatching { http("POST", "${call.base}/v1/talk/dismiss", JSONObject().put("room", call.room).put("decline", decline), contactToken = id.token) }
        }
    }

    /** 直接打給通話過的對象：開房並在對方那邊留來電。 */
    fun call(c: Context, k: TalkStore.Contact) {
        val ctx = c.applicationContext
        val id = TalkStore.identity(ctx, k.base) ?: run { update { State(error = "這台主機上沒有你的通話身分，請先用邀請連結對話一次".tr) }; return }
        update { State(busy = true) }
        scope.launch {
            var last: String? = null
            for (url in listOfNotNull(k.lan, k.base).distinct()) {
                val res = withContext(Dispatchers.IO) {
                    runCatching { http("POST", "$url/v1/talk/call", JSONObject().put("to", k.id).put("name", myName(ctx)).put("lang", mySource(ctx)).put("p2p", true), contactToken = id.token) }
                }
                val (code, j) = res.getOrElse { last = it.message; continue }
                if (code != 200) { update { State(error = errorText(code, j)) }; return@launch }
                enter(ctx, k.base, k.lan, j, null, calling = k.name, connected = url)
                // 響 60 秒沒人接：結束，顯示「對方未接聽」（主機那邊同時也不再響）
                ringTimeout?.cancel()
                ringTimeout = scope.launch {
                    delay(RING_MS)
                    val s = _state.value
                    if (s.connected && s.members.none { it.id != s.me }) leave("no_answer")
                }
                return@launch
            }
            update { State(error = "連不到主機：{0}".trf(last)) }
        }
    }

    fun leave(reason: String? = null) {
        val b = base; val t = token; val r = _state.value.room
        pollJob?.cancel(); sendJob?.cancel()
        stopMic()
        TalkAudio.Player.stopAll()
        if (b != null && t != null && r != null) scope.launch(Dispatchers.IO) { runCatching { http("DELETE", "$b/v1/talk/$r", talkToken = t) } }
        base = null; canon = null; token = null; captionGate.clear(); lineStart.clear(); lineSeen.clear()
        talk = null
        endCall(reason)
    }

    /** 通話結束（自己掛、對方掛、房間不在了）：停麥克風、關直連、清掉「重新連線中」之類的錯誤。 */
    /** 撥出去響多久沒人接就結束（跟主機的 RING_SECONDS 一樣 60 秒）。 */
    private const val RING_MS = 60_000L
    private var ringTimeout: Job? = null

    private fun noteOf(reason: String?) = when (reason) {
        "declined" -> "對方拒接".tr
        "hangup" -> "對方已掛斷".tr
        "no_answer" -> "對方未接聽".tr
        else -> null
    }

    private fun endCall(reason: String? = null) {
        ringTimeout?.cancel(); ringTimeout = null
        stopLive()
        val s0 = _state.value
        TalkTelecom.ended(s0.room, reason)
        // 撥出去沒接通（對方拒接、未接聽）：通話記錄留一筆，可以回撥
        val neverConnected = s0.calling != null && s0.members.none { it.id != s0.me }
        if (neverConnected && reason in setOf("declined", "no_answer")) {
            val ctx = appCtx
            val now = System.currentTimeMillis()
            if (ctx != null) scope.launch(Dispatchers.IO) {
                runCatching { TalkStore.save(ctx, TalkStore.Talk("call_$now", now, now, listOf(s0.calling!!), emptyList(), outcome = reason)) }
            }
        }
        press = null; pttJob?.cancel(); pttJob = null
        stopMic()
        TalkAudio.Route.end()
        p2p?.close(); p2p = null
        update { it.copy(connected = false, ended = true, calling = null, direct = false, error = null, note = noteOf(reason)) }
    }

    fun reset() { if (_state.value.connected) leave(); _state.value = State() }

    // ---------- 說話（麥克風開關） ----------
    /** 開始 / 暫停聽自己說話。Android 13+ 用自己的收音（可以剪原聲）；舊手機用辨識器自己的麥克風（只送文字）。 */
    fun toggleMic(c: Context) {
        if (LiveCaptions.isRunningFor(LiveCaptions.Input.REMOTE_TALK)) { stopMic(); return }
        val other = _state.value.members.firstOrNull { it.id != _state.value.me }
        val target = other?.let { TranslateLangs.mlkitOf(it.lang) }?.takeIf { it != myReading(c) }
            ?: if (myReading(c) == "en") "zh" else "en"
        val own = LiveCaptions.canUseRecording && TalkAudio.Mic.start()
        lastEnd = TalkAudio.Mic.samples
        LiveCaptions.start(c, mySource(c), target, fromRecording = own, save = false, input = LiveCaptions.Input.REMOTE_TALK)
    }

    // ---------- 即時模式（測試版）：麥克風一直開著，停頓就送出一句 ----------
    /** 通話的收音模式：對講（按住發話，預設）或即時（一直聽，測試版）。 */
    fun liveMode(c: Context) = c.getSharedPreferences("wristai_settings", 0).getString("talk_input", "ptt") == "live"

    fun setLiveMode(c: Context, live: Boolean) {
        c.getSharedPreferences("wristai_settings", 0).edit().putString("talk_input", if (live) "live" else "ptt").apply()
        // 換模式：先把正在收的停掉（對講的那次、即時的麥克風）
        press = null; pttJob?.cancel(); pttJob = null
        stopLive(); stopMic()
        _liveFallback.value = null
    }

    private var liveWatch: Job? = null
    /** 即時模式撐不住、自動切回對講時的說明（畫面顯示一次）。 */
    private val _liveFallback = MutableStateFlow<String?>(null)
    val liveFallback: StateFlow<String?> = _liveFallback.asStateFlow()

    /** 即時模式：點一下開始（一直聽、停頓就送出），再點一下停。 */
    fun toggleLive(c: Context) {
        if (!_state.value.connected) return
        if (_state.value.held) resume()
        if (LiveCaptions.isRunningFor(LiveCaptions.Input.REMOTE_TALK)) { stopLive(); stopMic(); return }
        toggleMic(c)
        startLiveWatch(c)
    }

    private fun stopLive() { liveWatch?.cancel(); liveWatch = null }

    /** 辨識重試由 LiveCaptions 負責；通話只處理重試耗盡後的降級。 */
    private fun startLiveWatch(c: Context) {
        stopLive()
        liveWatch = scope.launch {
            while (isActive && _state.value.connected) {
                delay(1_000)
                if (_state.value.held) continue
                if (LiveCaptions.isRunningFor(LiveCaptions.Input.REMOTE_TALK)) continue
                setLiveMode(c, false)
                _liveFallback.value = "已切回對講，按住即可發話。".tr
                break
            }
        }
    }

    // ---------- 對講機（這一版：按住發話、放開結束；一直開著的即時對話之後另外做） ----------
    /**
     * 一次按住發話＝一則訊息：[id] 是這則的編號，[afterLine] 之後辨識出來的段落都併進來，
     * [startSample] = 按下時的麥克風位置（原聲片段從這裡剪到放開）。
     */
    private class Press(val id: Long, val afterLine: Long, val startSample: Long, val lang: String)
    @Volatile private var press: Press? = null
    /** 併進發話的段落編號上限（之後一般的一句一句送要跳過）。 */
    @Volatile private var pressLinesUpTo = 0L
    private var pressSentAt = 0L
    private var pressSentText = ""
    private var pttJob: Job? = null
    /** 放開後正在送出（這時再按下是新的一次，不能取消送出）。 */
    @Volatile private var pttFinishing = false

    private fun pressPieces(p: Press, s: LiveCaptions.State) = s.lines.filter { it.id > p.afterLine }

    /** 按住中：這次的段落接成一句，畫面上一個泡泡；對方那邊每 0.6 秒更新一次（同一則）。 */
    private fun pressUpdate(p: Press, s: LiveCaptions.State) {
        val pieces = pressPieces(p, s)
        pieces.maxOfOrNull { it.id }?.let { if (it > pressLinesUpTo) pressLinesUpTo = it }
        val text = com.example.voiceai.talkcore.PttText.join(pieces.map { it.original })
        if (text.isBlank() || TalkEcho.isEcho(text, System.currentTimeMillis(), p.id)) return
        showMine(p.id, text, p.lang, null, false)
        val now = System.currentTimeMillis()
        if (text != pressSentText && now - pressSentAt >= 600) {
            pressSentAt = now; pressSentText = text
            post(p.id, text, p.lang, false, null)
        }
    }

    /** 按下：開始一次發話（每次都是新的一段辨識，比一直開著穩定）。放開後 0.6 秒內又按下 → 接著同一次。 */
    fun pttDown(c: Context) {
        if (!_state.value.connected) return
        if (_state.value.held) resume()   // 保留中按發話鍵＝繼續
        if (press != null && !pttFinishing) { pttJob?.cancel(); pttJob = null; return }   // 還在同一次
        if (!LiveCaptions.isRunningFor(LiveCaptions.Input.REMOTE_TALK)) toggleMic(c)
        val after = LiveCaptions.state.value.lines.maxOfOrNull { it.id } ?: 0L
        pressLinesUpTo = maxOf(pressLinesUpTo, after)
        pressSentAt = 0L; pressSentText = ""
        press = Press(System.currentTimeMillis(), after, maxOf(0L, TalkAudio.Mic.samples - AudioSpec.SAMPLE_RATE / 5), mySource(c))
    }

    /** 放開：再聽 0.6 秒（最後一個字），這次說的全部接成一句送出一次（原聲從按下剪到放開），然後關麥克風。 */
    fun pttUp(c: Context) {
        val p = press ?: return
        pttJob?.cancel()
        pttJob = scope.launch {
            delay(600)
            pttFinishing = true
            try {
                withContext(kotlinx.coroutines.NonCancellable) {
                    LiveCaptions.stopInput(LiveCaptions.Input.REMOTE_TALK)   // 還在說的那段變成定稿
                    delay(150)
                    val pieces = pressPieces(p, LiveCaptions.state.value)
                    pieces.maxOfOrNull { it.id }?.let { if (it > pressLinesUpTo) pressLinesUpTo = it }
                    if (press === p) press = null
                    val text = com.example.voiceai.talkcore.PttText.join(pieces.map { it.original })
                    if (text.isNotBlank() && !TalkEcho.isEcho(text, System.currentTimeMillis(), p.id)) {
                        val tr = com.example.voiceai.talkcore.PttText.joinTranslations(pieces.map { it.translated })
                        showMine(p.id, text, p.lang, tr, true)
                        lineStart[p.id] = p.startSample
                        finishMine(c, p.id, text, p.lang, tr).join()   // 剪原聲要麥克風還開著
                    }
                    if (press == null) TalkAudio.Mic.stop()            // 送出時又按了新的一次：麥克風留著
                }
            } finally { pttFinishing = false }
        }
    }

    /** 系統把這通保留了（一般電話打進來）：停收音、先不播；回來再繼續。 */
    fun setHeld(held: Boolean) {
        TalkAudio.Route.held = held
        update { it.copy(held = held) }
        if (held) { press = null; pttJob?.cancel(); pttJob = null; stopMic(); TalkAudio.Player.pauseNow() }
    }

    /** 保留後繼續（使用者按「繼續」或按發話鍵）：系統裡這通改回接通。 */
    fun resume() {
        _state.value.room?.let { TalkTelecom.unhold(it) }
        setHeld(false)
        TalkAudio.Route.apply()
    }

    /** 換自己說的語言（通話中也可以）：存成「翻譯 → 說的」；麥克風開著就用新語言重新聽。對方的話也改翻成這個語言。 */
    fun setMyLanguage(c: Context, tag: String) {
        Settings.setTranslateSource(c, tag)
        Settings.addRecentTranslateLang(c, tag)
        if (LiveCaptions.isRunningFor(LiveCaptions.Input.REMOTE_TALK)) { stopMic(); toggleMic(c) }
    }

    private fun stopMic() {
        LiveCaptions.stopInput(LiveCaptions.Input.REMOTE_TALK)
        TalkAudio.Mic.stop()
    }

    // ---------- 上線回報（App 開著時；對話頁、首頁都會叫） ----------
    /** 不顯示我的上線狀態（使用者 2026-12-08）。每次回報都帶給主機，改了馬上回報一次。 */
    fun hidePresence(c: Context): Boolean =
        c.getSharedPreferences("wristai_settings", 0).getBoolean("talk_hide_presence", false)

    fun setHidePresence(c: Context, value: Boolean) {
        c.getSharedPreferences("wristai_settings", 0).edit().putBoolean("talk_hide_presence", value).apply()
        val ctx = c.applicationContext
        scope.launch(Dispatchers.IO) {
            for (b in TalkStore.bases(ctx)) {
                val id = TalkStore.identity(ctx, b) ?: continue
                runCatching {
                    http("POST", "$b/v1/talk/presence", JSONObject().put("watch", JSONArray()).put("hidden", value),
                        contactToken = id.token, readMs = 8_000)
                }
            }
        }
    }

    @Volatile private var appCtx: Context? = null

    fun startPresence(c: Context) {
        appCtx = c.applicationContext
        TalkTelecom.register(c)
        TalkPush.register(c)   // 來電推播 token 登記到主機（每次啟動一次）
        PhotoSeal.register(c)  // 照片中繼用的裝置公鑰登記到主機
        if (presenceJob?.isActive == true) return
        val ctx = c.applicationContext
        TalkStore.load(ctx)
        TalkProfile.load(ctx)
        TalkGroups.load(ctx)
        scope.launch(Dispatchers.IO) { TalkGroups.refresh(ctx) }
        presenceJob = scope.launch {
            while (isActive) {
                val online = mutableMapOf<String, Boolean>()
                val calls = mutableListOf<Call>()
                val startedAt = System.currentTimeMillis()
                val knownLive = _calls.value.filter { it.live }.map { it.room }.toSet()
                for ((bi, b) in TalkStore.bases(ctx).withIndex()) {
                    val id = TalkStore.identity(ctx, b) ?: continue
                    val watch = TalkStore.contacts.value.filter { it.base == b }
                    val lanUrl = watch.firstNotNullOfOrNull { it.lan }
                    for (url in listOfNotNull(lanUrl, b).distinct()) {
                        val res = withContext(Dispatchers.IO) {
                            runCatching {
                                // 第一台主機：沒變就讓主機等（最多 20 秒），有來電、來電取消馬上回 → 鈴聲不會晚 20 秒才響
                                val body = JSONObject().put("watch", JSONArray(watch.map { it.id })).put("name", myName(ctx)).put("lang", mySource(ctx))
                                    .put("fg", MainActivity.isVisible)   // App 在前面：主機直接從這裡給來電，不推播
                                    .put("hidden", hidePresence(ctx))    // 不顯示我的上線狀態（主機照常收回報，朋友看到不在線上）
                                if (bi == 0) body.put("wait", 20).put("live", JSONArray(knownLive.filter { r -> _calls.value.any { it.room == r && it.base == b } }))
                                http("POST", "$url/v1/talk/presence", body, contactToken = id.token, readMs = if (bi == 0) 30_000 else 8_000)
                            }
                        }
                        val (code, j) = res.getOrNull() ?: continue
                        if (code != 200) break
                        val pendingIds = mutableSetOf<String>()
                        j.optJSONObject("peers")?.let { p ->
                            for (k in p.keys()) {
                                val o = p.getJSONObject(k)
                                online[keyOf(k, b)] = o.optBoolean("online")
                                if (o.optBoolean("pending")) pendingIds += k
                                TalkAvatars.sync(ctx, b, k, o.optLong("av"))
                                watch.firstOrNull { it.id == k }?.let { old ->
                                    val nm = o.optString("name"); val uid = o.optString("uid").ifBlank { null }
                                    if ((nm.isNotBlank() && nm != old.name) || (uid != null && uid != old.uid))
                                        TalkStore.upsertContact(ctx, old.copy(name = nm.ifBlank { old.name }, lang = o.optString("lang").ifBlank { old.lang }, uid = uid ?: old.uid))
                                }
                            }
                        }
                        // 使用者 ID、好友邀請
                        val reqs = j.optJSONArray("requests")?.let { a ->
                            (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
                                TalkFriends.Request(b, o.optString("id"), o.optString("name"), o.optString("lang"), o.optString("uid"), o.optLong("av"))
                            }
                        }.orEmpty()
                        TalkFriends.onPresence(ctx, b, j, pendingIds, reqs)
                        TalkGroups.onPresence(ctx, b, j)   // 群組：未讀、新群組
                        for (r in reqs) TalkAvatars.sync(ctx, b, r.id, r.av)
                        TalkAvatars.pushIfMissing(ctx, b, j.optLong("av"))
                        TalkProfile.pushIfNeeded(ctx, b)   // 主機上還沒有自己的資料（至少時區）就補傳
                        j.optJSONArray("calls")?.let { a ->
                            for (i in 0 until a.length()) {
                                val o = a.getJSONObject(i)
                                calls += Call(b, o.optString("room"), o.optString("code"), o.optString("from"), o.optString("name"),
                                    o.optString("lang"), o.optBoolean("live"), (o.optDouble("at") * 1000).toLong(),
                                    o.optString("group").ifBlank { null }, o.optString("gname").ifBlank { null })
                                TalkAvatars.sync(ctx, b, o.optString("from"), o.optLong("av"))
                            }
                        }
                        break
                    }
                }
                _online.value = online
                // 正在通話中的那通不算來電
                _calls.value = calls.filterNot { it.room == _state.value.room }
                // 來電有變（新來電、取消、響到時間）→ 馬上再問；主機有等的話已經過了快 20 秒；舊主機馬上回 → 照舊每 20 秒
                val nowLive = _calls.value.filter { it.live }.map { it.room }.toSet()
                // 系統的通話架構：新的來電交給系統（藍牙、鎖定畫面）；不響了（取消、響到時間）就結束
                if (!_state.value.connected) _calls.value.filter { it.live && it.room !in knownLive }.forEach { TalkTelecom.incoming(ctx, it) }
                (knownLive - nowLive).forEach { TalkTelecom.ringStopped(it) }
                if (nowLive == knownLive) delay((PRESENCE_MS - (System.currentTimeMillis() - startedAt)).coerceAtLeast(0))
            }
        }
    }

    fun stopPresence() { presenceJob?.cancel(); presenceJob = null }

    /** App 到背景了（[MainActivity.onStop]）：告訴主機，之後的來電要推播（不然主機以為我還在前面長輪詢）。 */
    fun reportBackground(c: Context) {
        val ctx = c.applicationContext
        if (!TalkPush.enabled) return
        scope.launch(Dispatchers.IO) {
            for (b in TalkStore.bases(ctx)) {
                val id = TalkStore.identity(ctx, b) ?: continue
                runCatching {
                    http("POST", "$b/v1/talk/presence", JSONObject().put("watch", JSONArray()).put("fg", false).put("hidden", hidePresence(ctx)),
                        contactToken = id.token, readMs = 8_000)
                }
            }
        }
    }

    // ---------- 背景回圈 ----------
    private fun startLoops(c: Context) {
        pollJob?.cancel(); sendJob?.cancel()
        // 收：長輪詢（最多等 25 秒），斷線就過幾秒再連
        pollJob = scope.launch {
            var after = 0
            var fails = 0
            while (isActive) {
                val b = base ?: break; val t = token ?: break; val r = _state.value.room ?: break
                val res = withContext(Dispatchers.IO) { runCatching { http("GET", "$b/v1/talk/$r?after=$after&wait=25", talkToken = t, readMs = 35_000) } }
                val (code, j) = res.getOrElse {
                    fails++; update { s -> s.copy(error = if (fails >= 2) "連線中斷，重新連線中…".tr else s.error) }
                    delay(minOf(10_000L, 1_500L * fails)); null
                } ?: continue
                // 房間不在了（對方掛斷很久、主機重開）：當成通話結束，不要一直顯示「重新連線中」
                if (code == 404 || code == 401) { endCall(); break }
                if (code != 200) {
                    update { s -> s.copy(error = errorText(code, j)) }
                    delay(3_000); continue
                }
                fails = 0
                after = j.optInt("seq", after)
                handle(c, j)
                if (j.optBoolean("ended")) { endCall(j.optString("reason").ifBlank { null }); break }
            }
        }
        // 送：看 LiveCaptions 的句子，有新的或變了就送（暫時句最多每 0.6 秒一次）；說完的那句連同原聲
        sendJob = scope.launch {
            LiveCaptions.state.collect { s ->
                // 對講機：按住發話的這一次整個當成一則（不照辨識器的分段一句一句送）
                press?.let { p -> pressUpdate(p, s); return@collect }
                for (l in s.lines.takeLast(6)) {
                    if (l.id <= pressLinesUpTo) continue   // 已經併進某次發話的段落
                    if (!lineStart.containsKey(l.id)) {
                        // 辨識器出字比開口晚：往前抓 1.2 秒，但不早於上一句結束
                        lineStart[l.id] = maxOf(lastEnd, TalkAudio.Mic.samples - AudioSpec.SAMPLE_RATE * 12 / 10)
                    }
                    val now = System.currentTimeMillis()
                    if (!captionGate.accept(l.id,l.original,l.partial,now) {
                        TalkEcho.isEcho(l.original, now, lineSeen.getOrPut(l.id) { now })
                    }) continue
                    showMine(l.id, l.original, s.source, l.translated, !l.partial)
                    if (l.partial) post(l.id, l.original, s.source, false, null)
                    else finishMine(c, l.id, l.original, s.source, l.translated)
                }
            }
        }
    }

    /** 自己說完一句：剪原聲 → 上傳 → 送定稿（帶原聲）→ 存進記錄。 */
    private fun finishMine(c: Context, id: Long, text: String, lang: String, translated: String?): Job {
        val start = lineStart[id] ?: lastEnd
        val end = TalkAudio.Mic.samples
        lastEnd = end
        val b = base; val t = token; val r = _state.value.room; val tk = talk
        return scope.launch {
            var aid: String? = null
            var file: File? = null
            if (TalkAudio.Mic.running && tk != null) {
                file = withContext(Dispatchers.IO) { TalkAudio.Mic.clip(c, start, end, File(TalkStore.dir(c, tk.id), "m$id.m4a")) }
                // 直連：原聲片段跟這句一起直接送給對方
                val direct = directLink()
                if (direct != null && withContext(Dispatchers.IO) { direct.sendLine("m$id", text, lang, true, file?.readBytes()) }) {
                    record(c, TalkStore.TalkLine(true, myName(c), text, lang, translated, file?.name, System.currentTimeMillis()))
                    return@launch
                }
                if (file != null && b != null && t != null && r != null) {
                    aid = withContext(Dispatchers.IO) {
                        runCatching { http("POST", "$b/v1/talk/$r/audio", talkToken = t, raw = file.readBytes()) }.getOrNull()
                            ?.takeIf { it.first == 200 }?.second?.optString("audio")
                    }
                }
            }
            post(id, text, lang, true, aid)
            record(c, TalkStore.TalkLine(true, myName(c), text, lang, translated, file?.name, System.currentTimeMillis()))
        }
    }

    /** 測試用：當作我講完一句（模擬器沒有麥克風聲音；V2 雙模擬器通話測字幕同步）。 */
    @androidx.annotation.VisibleForTesting
    internal fun sayForTest(text: String, lang: String) {
        val id = System.currentTimeMillis()
        showMine(id, text, lang, null, true)
        post(id, text, lang, true, null)
    }

    private fun post(id: Long, text: String, lang: String, final: Boolean, audio: String?) {
        // 直連打通了：直接送給對方，不經過主機
        if (audio == null && directLink()?.sendLine("m$id", text, lang, final) == true) return
        val b = base ?: return; val t = token ?: return; val r = _state.value.room ?: return
        scope.launch(Dispatchers.IO) {
            val body = JSONObject().put("line", "m$id").put("text", text).put("lang", lang).put("final", final)
            audio?.let { body.put("audio", it) }
            runCatching { http("POST", "$b/v1/talk/$r/msg", body, talkToken = t) }.onFailure { Log.w(TAG, "send failed: ${it.message}") }
        }
    }

    private fun showMine(id: Long, text: String, lang: String, translated: String?, final: Boolean) {
        val me = _state.value.me ?: return
        upsert(Line("$me:m$id", me, "", text, lang, translated, mine = true, final = final))
    }

    private fun upsert(line: Line) = update { s ->
        val i = s.lines.indexOfFirst { it.key == line.key }
        val lines = if (i >= 0) s.lines.toMutableList().also { it[i] = line } else s.lines + line
        s.copy(lines = lines.takeLast(300))
    }

    /** 存進這次對話的記錄（定稿的句子）。 */
    private fun record(c: Context, line: TalkStore.TalkLine) {
        val tk = talk ?: return
        val partners = _state.value.members.filter { it.id != _state.value.me }.map { it.name }.ifEmpty { tk.partners }
        val updated = tk.copy(endedAt = System.currentTimeMillis(), partners = partners, lines = tk.lines + line)
        talk = updated
        scope.launch(Dispatchers.IO) { runCatching { TalkStore.save(c, updated) } }
    }

    private suspend fun handle(c: Context, j: JSONObject) {
        val members = j.optJSONArray("members")?.let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map { m ->
                Member(m.optString("id"), m.optString("name"), m.optString("lang"), m.optBoolean("owner"), m.optString("contact").ifBlank { null },
                    m.optBoolean("p2p"))
            }
        } ?: _state.value.members
        val me = j.optString("me").ifBlank { _state.value.me }
        update { it.copy(members = members, me = me, connected = true, error = null,
            calling = if (members.size > 1) null else it.calling) }
        if (members.size > 1) _state.value.room?.let { TalkTelecom.active(it) }   // 對方接了：系統裡這通變成接通
        // 記住通話對象（記在這台主機的代表位址下）
        val b = base
        canon?.let { host ->
            members.filter { it.id != me && it.contact != null }.forEach { m ->
                TalkStore.upsertContact(c, TalkStore.Contact(m.contact!!, m.name, m.lang, host, lan, System.currentTimeMillis()))
            }
        }
        // 點對點：我是開房 / 撥打的人，對方也會直連 → 我發起；對方離開了就關掉
        val other = members.firstOrNull { it.id != me && it.p2p }
        val cur = p2p
        // 對方離開，或第三個人加入（直連只給兩個人用）→ 關掉直連，全部經主機
        if (cur != null && (members.none { it.id == cur.peer } || members.size > 2)) { cur.close(); p2p = null; update { it.copy(direct = false) } }
        if (p2p == null && other != null && members.size == 2 && members.firstOrNull { it.id == me }?.owner == true) startP2P(c, other.id, offerer = true)

        val msgs = j.optJSONArray("msgs") ?: return
        for (i in 0 until msgs.length()) {
            val m = msgs.getJSONObject(i)
            val from = m.optString("from")
            if (m.has("sig")) {
                // 直連的信令（只會收到給自己的）
                if (from != me) {
                    val sig = runCatching { JSONObject(m.optString("sig")) }.getOrNull() ?: continue
                    if (p2p == null && sig.optString("type") == "offer" && members.size == 2) startP2P(c, from, offerer = false)
                    p2p?.takeIf { it.peer == from }?.onSignal(sig)
                }
                continue
            }
            if (m.has("sys")) {
                if (from != me) upsert(Line("sys${m.optInt("seq")}", from, m.optString("name"), "", "", null, false, true,
                    system = if (m.optString("sys") == "join") "{0} 加入了對話".trf(m.optString("name")) else "{0} 離開了對話".trf(m.optString("name"))))
                continue
            }
            if (from == me) continue
            val aid = m.optString("audio").ifBlank { null }
            val seq = m.optInt("seq")
            receiveLine(c, from, m.optString("name"), m.optString("line"), m.optString("text"), m.optString("lang"), m.optBoolean("final")) { tk ->
                // 經主機：下載原聲
                if (aid == null || b == null) null
                else File(TalkStore.dir(c, tk.id), "r$seq.m4a").takeIf { out ->
                    withContext(Dispatchers.IO) { download("$b/v1/talk/${_state.value.room}/audio/$aid", token ?: "", out) }
                }
            }
        }
    }

    /** 測試用（只有測試版的 intent 會叫）：送一句定稿，走跟說話一樣的路（直連優先，不行就經主機）。 */
    /** 通話中打字／傳貼圖：跟說的話一樣當成一句送（對方照常翻譯；貼圖就是 emoji）。 */
    fun sendTyped(c: Context, raw: String) {
        val text = raw.trim()
        if (text.isEmpty() || !_state.value.connected) return
        val id = System.currentTimeMillis()
        scope.launch {
            // 打的字是什麼語言就標什麼（對方看到簡碼、照這個翻）；貼圖用設定的語言
            val lang = if (isSticker(text)) mySource(c) else TalkGroups.sendLang(c, text)
            showMine(id, text, lang, null, true)
            post(id, text, lang, true, null)
            record(c, TalkStore.TalkLine(true, myName(c), text, lang, null, null, System.currentTimeMillis()))
        }
    }

    /** 只有 emoji（貼圖）的一句：畫面放大顯示。 */
    fun isSticker(t: String): Boolean {
        val s = t.trim()
        if (s.isEmpty() || s.codePointCount(0, s.length) > 4) return false
        return s.codePoints().allMatch { cp ->
            cp == 0xFE0F || cp == 0x200D || Character.getType(cp) == Character.OTHER_SYMBOL.toInt() || cp in 0x1F000..0x1FAFF
        } && s.codePoints().anyMatch { it > 0x2000 && it != 0xFE0F && it != 0x200D }
    }

    fun debugSay(c: Context, text: String, clip: File?) {
        val id = System.currentTimeMillis()
        val lang = mySource(c)
        showMine(id, text, lang, null, true)
        val direct = directLink()
        scope.launch {
            val ok = direct != null && withContext(Dispatchers.IO) { direct.sendLine("m$id", text, lang, true, clip?.readBytes()) }
            Log.d(TAG, "debugSay direct=$ok clip=${clip?.length()}")
            if (!ok) post(id, text, lang, true, null)
        }
    }

    /** 收到對方一句（經主機或直連都一樣）：翻成我的語言；說完的那句先播原聲、再唸翻譯，存進記錄。 */
    private val lineMutex = kotlinx.coroutines.sync.Mutex()
    private suspend fun receiveLine(c: Context, from: String, name0: String, line: String, text: String, lang: String, final: Boolean,
                                    clipOf: suspend (TalkStore.Talk) -> File?) = lineMutex.withLock {
        val name = name0.ifBlank { _state.value.members.firstOrNull { it.id == from }?.name.orEmpty() }
        val key = "$from:$line"
        // 同一句已經定稿（直連跟主機都收到）：不再處理
        if (_state.value.lines.firstOrNull { it.key == key }?.final == true) return@withLock
        upsert(Line(key, from, name, text, lang, _state.value.lines.firstOrNull { it.key == key }?.translated, false, final))
        val tr = translate(c, text, lang)
        upsert(Line(key, from, name, text, lang, tr, false, final))
        if (!final) return@withLock
        System.currentTimeMillis().let { now -> TalkEcho.remember(text, now); TalkEcho.remember(tr, now) }   // 要播出來的：回音比對用
        val tk = talk
        val clip = if (tk != null) clipOf(tk) else null
        TalkAudio.Player.enqueue(c, clip.takeIf { playOriginal(c) }, tr.takeIf { speakTranslation(c) && it != text }, myReading(c))
        if (tr != null && Settings.captionToWatch(c)) WatchNotifier.sendCaption(c, tr, text)
        record(c, TalkStore.TalkLine(false, name, text, lang, tr, clip?.name, System.currentTimeMillis()))
    }

    /** 開始點對點直連（[offerer] = 我發起）。信令經主機送給 [peer]。 */
    private fun startP2P(c: Context, peer: String, offerer: Boolean) {
        val b = base ?: return; val t = token ?: return; val r = _state.value.room ?: return
        val stun = TalkP2P.stunUrl(canon ?: b, stunPort)
        p2p = runCatching {
            TalkP2P(c, peer, offerer, stun,
                sendSig = { s ->
                    scope.launch(Dispatchers.IO) {
                        runCatching { http("POST", "$b/v1/talk/$r/sig", JSONObject().put("to", peer).put("data", s.toString()), talkToken = t) }
                    }
                },
                onLine = { m, clip ->
                    scope.launch {
                        receiveLine(c, peer, "", m.optString("line"), m.optString("text"), m.optString("lang"), m.optBoolean("final")) { tk ->
                            clip?.let { bytes ->
                                withContext(Dispatchers.IO) { File(TalkStore.dir(c, tk.id), "d${System.nanoTime()}.m4a").apply { writeBytes(bytes) } }
                            }
                        }
                    }
                },
                onState = { open -> scope.launch { update { it.copy(direct = open) } } },
            )
        }.onFailure { Log.w(TAG, "p2p unavailable", it) }.getOrNull()
    }

    /** 對方的語言 → 我的語言（同語言就不翻）。第一次用到某個語言組合時下載 ML Kit 模型。 */
    private suspend fun translate(c: Context, text: String, lang: String): String? {
        val src = TranslateLangs.mlkitOf(lang) ?: return null
        val dst = myReading(c)
        if (src == dst || text.isBlank()) return text
        val t = translators.getOrPut(src to dst) {
            Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(dst).build())
        }
        return runCatching {
            val cond = DownloadConditions.Builder().apply { if (Settings.translateModelsWifiOnly(c)) requireWifi() }.build()
            t.downloadModelIfNeeded(cond).await()
            translateInstalledCaption(c,t,text,dst)
        }.getOrNull()
    }

    // ---------- 回播 ----------
    /** 回播一次對話：照順序播每句的原聲，對方的句子再唸翻譯。 */
    fun replay(c: Context, t: TalkStore.Talk, from: Int = 0) {
        TalkAudio.Player.stopAll()
        val dir = TalkStore.dir(c, t.id)
        for (l in t.lines.drop(from)) {
            TalkAudio.Player.enqueue(c, l.audio?.let { File(dir, it) }, if (!l.mine) l.translated?.takeIf { it != l.text } else null, myReading(c))
        }
    }

    fun replayLine(c: Context, t: TalkStore.Talk, l: TalkStore.TalkLine) {
        TalkAudio.Player.stopAll()
        TalkAudio.Player.enqueue(c, l.audio?.let { File(TalkStore.dir(c, t.id), it) }, if (!l.mine) l.translated?.takeIf { it != l.text } else null, myReading(c))
    }

    fun stopReplay() = TalkAudio.Player.stopAll()
}


// No model download here. The legacy caller handles downloads before invoking this step.
internal suspend fun translateInstalledCaption(c:Context,t:Translator,text:String,dst:String):String {
    val out=t.translate(text).await()
    return TranslateFixes.apply(c,if(dst=="zh")TraditionalChinese.convert(out) else out,dst)
}
