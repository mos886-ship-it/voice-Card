package com.example.wristai

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.media.MediaBrowserServiceCompat
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.car.line
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 车机画面（Android Auto，媒体类）：开车时用车上的萤幕和喇叭。
 *
 * - 「今天」分页：念今天待办、念最新报告、开始 / 停止录音、记录饮食。
 * - 「報告」分页：最近 15 份报告，点了念标题＋摘要＋待办。
 * - 「對話」分頁（遠距對話）：通話中＝掛斷、麥克風開關；來電＝接聽；好友（上線中在前）、未接來電，點了撥打。
 *   來電時響鈴、播放器顯示「來電：○○」，按播放接聽、按暫停拒接；通話中按暫停＝掛斷。
 *   撥打／接聽經過透明跳板 [TalkCarActivity]（Android 不讓背景開麥克風），接上後自動開麥克風。
 * - 「大D」分頁（V2 車機版，照設計包原稿的七件事，邏輯在 talkcore [com.example.voiceai.talkcore.V2Car]）：
 *   說話記錄（＝開始／停止錄音）、唸建議、確認出席、平安回報、翻譯通話；「GPS 共享」「對話訊息」是子清單。
 *   Android Auto 只能用系統清單＋語音，沒辦法畫原稿的地圖和大按鈕畫面（手機「我的 › 車機版大D」有照原稿的示範畫面）：
 *   GPS 共享＝跟車機地圖（car/CarGps.kt）同一份：有對話在即時共享就用真資料，沒有用範例；成員與預計抵達、停止／開始共享、語音回報（導航在車機地圖）；對話＝最近 3 則（點了唸）＋快速回覆。點了大D 唸出結果。
 * - 播放器上的按钮：录音 / 停止（自订动作）。
 * - 「Hey Google，播放大D」（[MediaSessionCompat.Callback.onPlayFromSearch]）：念今天待办＋最新报告。
 * 念的部分用手机内建 TTS（[Speaker]），经媒体声道从车上喇叭出来。
 * 只让 Android Auto、系统、自己浏览（报告标题、摘要是私人资料）。
 * 不是 Play 商店装的：Android Auto 要开发者模式 →「未知來源」才看得到（设定 → 車用 有说明）。
 */
class CarMediaService : MediaBrowserServiceCompat() {
    companion object {
        private const val ROOT = "root"
        private const val TAB_TODAY = "today"
        private const val TAB_REPORTS = "reports"
        private const val TAB_TALK = "talk"
        private const val TAB_V2 = "v2"
        private const val V2_GPS = "v2:gps"
        private const val V2_CHAT = "v2:chat"
        const val V2_PREFIX = "v2:act:"
        const val ID_HANGUP = "talk_hangup"
        const val ID_MIC = "talk_mic"
        const val CALL_PREFIX = "talk_call:"
        const val ANSWER_PREFIX = "talk_answer:"
        private const val ACTION_HANGUP = "talk_hangup"
        private const val ACTION_MIC = "talk_mic"
        const val ID_TODOS = "todos"
        const val ID_LATEST = "latest"
        const val ID_RECORD = "record"
        const val ID_FOOD = "food"
        const val REPORT_PREFIX = "report:"
        private const val ACTION_RECORD = "record_toggle"

        /** 可以浏览的套件（Android Auto、它的模拟器 / 车机端、系统、自己）。 */
        private val TRUSTED = setOf(
            "com.google.android.projection.gearhead", "com.google.android.autosimulator",
            "com.google.android.carassistant", "com.google.android.googlequicksearchbox",
            "android", "com.android.systemui", "com.android.car.media",
        )

        @Volatile private var instance: CarMediaService? = null

        /** 录音开始 / 停止时更新车机画面的按钮（[PhoneRecordingService.broadcastState]）。 */
        fun recordingChanged() {
            instance?.let { s -> Handler(Looper.getMainLooper()).post { s.refreshState(); s.notifyChildrenChanged(TAB_TODAY) } }
        }
    }

    private lateinit var session: MediaSessionCompat
    private var playing: String? = null
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    /** 已經響過的來電（同一通不重複響）。 */
    private val rung = mutableSetOf<String>()
    private var ringingRoom: String? = null
    /** V2 車機版（原稿七件事）的 GPS 共享、對話狀態：共用邏輯在 talkcore。 */
    private var gps: com.example.voiceai.talkcore.V2Car.Gps
        get() = com.example.wristai.car.CarV2State.gps                                       // 跟車機地圖畫面共用
        set(v) { com.example.wristai.car.CarV2State.gps = v }
    private var chat = com.example.voiceai.talkcore.V2Car.Chat()

    override fun onCreate() {
        super.onCreate()
        instance = this
        session = MediaSessionCompat(this, "DylanCar").apply {
            setCallback(callback)
            isActive = true
        }
        sessionToken = session.sessionToken
        Speaker.onIdle = { Handler(Looper.getMainLooper()).post { playing = null; refreshState() } }
        refreshState()
        // 遠距對話：車機開著就要收得到來電（上線回報）；通話、來電、好友上線有變就更新畫面
        if (TalkStore.bases(this).isNotEmpty()) RemoteTalk.startPresence(this)
        scope.launch {
            kotlinx.coroutines.flow.combine(RemoteTalk.state, RemoteTalk.calls, RemoteTalk.online, LiveCaptions.state) { s, calls, on, live ->
                listOf(s.connected, s.room, s.members.map { it.id }, s.calling, calls.map { it.room to it.live }, on, live.running)
            }.collect { onTalkChanged() }
        }
    }

    /** 來電：響鈴＋播放器顯示「來電：○○」；接了、掛了、不響了就停。 */
    private fun onTalkChanged() {
        val s = RemoteTalk.state.value
        val live = RemoteTalk.calls.value.firstOrNull { it.live }.takeIf { !s.connected && !s.busy }
        if (live != null && live.room !in rung) {
            rung += live.room
            ringingRoom = live.room
            TalkRing.startRinging(this)
        } else if (ringingRoom != null && live?.room != ringingRoom) {
            ringingRoom = null
            TalkRing.stop()
        }
        refreshState()
        notifyChildrenChanged(TAB_TALK)
    }

    private fun ringing(): RemoteTalk.Call? = ringingRoom?.let { r -> RemoteTalk.calls.value.firstOrNull { it.room == r && it.live } }

    private fun partner(s: RemoteTalk.State) = s.members.filter { it.id != s.me }.joinToString("、") { m ->
        TalkStore.contacts.value.firstOrNull { it.id == m.contact }?.let { TalkProfile.display(it) } ?: m.name
    }.ifBlank { s.calling.orEmpty() }

    private fun hangUp() {
        RemoteTalk.leave()
        refreshState()
    }

    private fun toggleTalkMic() {
        if (LiveCaptions.state.value.running || TalkCallServiceRunning()) RemoteTalk.toggleMic(this)
        else TalkCarActivity.mic(this)   // 還沒有前景服務：經過跳板開
    }

    @Suppress("DEPRECATION")
    private fun TalkCallServiceRunning(): Boolean = runCatching {
        getSystemService(android.app.ActivityManager::class.java).getRunningServices(50).any { it.service.className == TalkCallService::class.java.name && it.foreground }
    }.getOrDefault(false)

    override fun onDestroy() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        if (ringingRoom != null) TalkRing.stop()
        instance = null
        Speaker.onIdle = null
        session.release()
        super.onDestroy()
    }

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot? {
        val ok = clientPackageName == packageName || clientPackageName in TRUSTED || clientUid == android.os.Process.SYSTEM_UID
        if (!ok) return null
        val extras = Bundle().apply {
            // 车机显示方式：可浏览的是格子、可播的是清单
            putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 2)
            putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 1)
            putBoolean("android.media.browse.SEARCH_SUPPORTED", false)
        }
        return BrowserRoot(ROOT, extras)
    }

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaBrowserCompat.MediaItem>>) {
        result.sendResult(children(this, parentId).toMutableList())
    }

    /** 播放列的圖：車機讀不了向量圖示，給畫好的 PNG（CarIconProvider），不然顯示預設音符 */
    private fun meta(icon: Int) = com.example.wristai.car.CarIconProvider.uri(this, icon).toString().let { u ->
        MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON_URI, u)
            .putString(MediaMetadataCompat.METADATA_KEY_ART_URI, u)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI, u)
    }

    private fun item(id: String, title: String, subtitle: String?, playable: Boolean, icon: Int? = null) =
        MediaBrowserCompat.MediaItem(
            MediaDescriptionCompat.Builder().setMediaId(id).setTitle(title).setSubtitle(subtitle)
                .apply { icon?.let { setIconUri(com.example.wristai.car.CarIconProvider.uri(this@CarMediaService, it)) } }.build(),
            if (playable) MediaBrowserCompat.MediaItem.FLAG_PLAYABLE else MediaBrowserCompat.MediaItem.FLAG_BROWSABLE)

    private fun children(c: Context, parent: String): List<MediaBrowserCompat.MediaItem> = when (parent) {
        ROOT -> listOf(item(TAB_V2, "大D".tr, null, false), item(TAB_TODAY, "今天".tr, null, false), item(TAB_TALK, "通話".tr, null, false), item(TAB_REPORTS, "報告".tr, null, false))
        TAB_TALK -> talkItems(c)
        TAB_V2 -> com.example.voiceai.talkcore.V2Car.home.map { a ->
            val browse = a.to != null                                                     // GPS 共享、對話訊息是子清單
            item(if (browse) "v2:" + a.to else V2_PREFIX + a.id, a.title.tr, a.sub.tr, !browse,
                when (a.id) { "voice" -> R.drawable.ic_sc_record; "call" -> R.drawable.ic_sc_call; else -> R.drawable.ic_sc_speak })
        }
        V2_GPS -> {                                                                       // 跟車機地圖同一份（共用模組 LocationShare）
            val share = com.example.wristai.car.CarShare.current()
            share.rows.map { r ->
                item(V2_PREFIX + "who", if (r.member.me) "你 · {0}".trf(r.member.name.tr) else r.member.name.tr,
                    r.line(share.target), true, R.drawable.ic_sc_speak)
            } + listOfNotNull(
                item(V2_PREFIX + "share", if (share.sharing) "■ 停止共享".tr else "▶ 開始共享".tr,
                    if (share.sharing) "按一下就停，手機對話同步結束".tr else "照手機對話的對象與時限重新共享".tr, true, R.drawable.ic_sc_stop),
                if (share.real) null else item(V2_PREFIX + "report", "🎙 " + "語音回報位置".tr, "說「我快到了」，大D 送進群組對話".tr, true, R.drawable.ic_sc_mic),
            )
        }
        V2_CHAT -> com.example.voiceai.talkcore.V2Car.convs.map { v ->
            item(V2_PREFIX + "conv:" + v.key, v.name.tr + " · " + v.group.tr, v.text.tr + " · " + v.time, true, R.drawable.ic_sc_speak)
        } + com.example.voiceai.talkcore.V2Car.quick.mapIndexed { i, q ->
            item(V2_PREFIX + "quick:" + i, listOf("👍", "🚗", "🙏")[i] + " " + q.tr, "快速回覆（一按送出，不用說話）".tr + " · " + chat.conv.name.tr, true, R.drawable.ic_sc_call)
        }
        TAB_TODAY -> {
            val rec = PhoneRecorder.active.value
            val todos = runCatching { CarMode.todayTodos(c).size }.getOrDefault(0)
            listOf(
                item(ID_RECORD, if (rec == null) "開始錄音".tr else "停止錄音".tr,
                    if (rec == null) "用設定的麥克風錄（設定 → 車用）".tr else "錄音中".tr, true,
                    if (rec == null) R.drawable.ic_sc_record else R.drawable.ic_sc_stop),
                item(ID_TODOS, "唸今天待辦".tr, if (todos == 0) "今天沒有待辦事項".tr else "{0} 項".trf(todos), true, R.drawable.ic_sc_todo),
                item(ID_LATEST, "唸最新報告".tr, CarMode.latestText(c)?.substringBefore("。")?.take(40), true, R.drawable.ic_sc_speak),
                item(ID_FOOD, "記錄飲食".tr, "說出吃了什麼，再按一次停止".tr, true, R.drawable.ic_sc_food),
            )
        }
        TAB_REPORTS -> {
            MeetingStore.reload(c)
            val fmt = SimpleDateFormat("M/d HH:mm", Locale.getDefault())
            MeetingStore.meetings.value
                .filter { it.status == MeetingStatus.DONE && !FoodLog.isFood(it.id) }
                .sortedByDescending { it.createdAt }.take(15)
                .map { m -> item(REPORT_PREFIX + m.id, m.title ?: "錄音".tr, fmt.format(Date(m.createdAt)), true, R.drawable.ic_sc_speak) }
        }
        else -> emptyList()
    }

    /** 「對話」分頁：通話中（掛斷、麥克風）、來電（接聽）、好友（上線中在前）、未接來電。 */
    private fun talkItems(c: Context): List<MediaBrowserCompat.MediaItem> {
        val s = RemoteTalk.state.value
        val out = mutableListOf<MediaBrowserCompat.MediaItem>()
        if (s.connected) {
            val mic = LiveCaptions.state.value.running
            out += item(ID_HANGUP, "掛斷".tr, "通話中：{0}".trf(partner(s)), true, R.drawable.ic_sc_hangup)
            out += item(ID_MIC, if (mic) "關麥克風".tr else "開麥克風".tr, if (mic) "正在聽你說話".tr else "麥克風關著".tr, true,
                if (mic) R.drawable.ic_sc_mic else R.drawable.ic_sc_mic_off)
        }
        val calls = RemoteTalk.calls.value
        for (call in calls.filter { it.live && !s.connected })
            out += item(ANSWER_PREFIX + call.room, "接聽：{0}".trf(call.name), call.gname?.let { "群組：{0}".trf(it) } ?: "遠距對話來電".tr, true, R.drawable.ic_sc_call)
        val contacts = TalkStore.contacts.value
        val pending = TalkFriends.pending.value
        val online = RemoteTalk.online.value
        // 未接來電（一對一、對方是好友）：點了回撥
        calls.filter { !it.live && it.group == null }.mapNotNull { call -> contacts.firstOrNull { it.id == call.from && it.base == call.base } }
            .distinctBy { it.id + it.base }.take(5).forEach { k ->
                out += item(CALL_PREFIX + k.id + "@" + k.base, "未接：{0}".trf(TalkProfile.display(k)), "點了回撥".tr, true, R.drawable.ic_sc_call)
            }
        if (!s.connected) contacts.filter { "${it.id}@${it.base}" !in pending }
            .sortedByDescending { online["${it.id}@${it.base}"] == true }.take(20).forEach { k ->
                val on = online["${k.id}@${k.base}"] == true
                out += item(CALL_PREFIX + k.id + "@" + k.base, TalkProfile.display(k), if (on) "上線中 · 點了撥打".tr else "離線".tr, true, R.drawable.ic_sc_call)
            }
        if (out.isEmpty()) out += item("talk_none", "還沒有好友".tr, "在手機的「對話」加好友".tr, false)
        return out
    }

    private fun com.example.voiceai.talkcore.V2Car.Say.say(): String =
        if (args.isEmpty()) key.tr else key.trf(*args.map { it.tr }.toTypedArray())

    /** 「大D」分頁（原稿七件事）：點了大D 唸出結果；說話記錄＝開始／停止錄音。 */
    private fun v2(id: String) {
        val car = com.example.voiceai.talkcore.V2Car
        val said: com.example.voiceai.talkcore.V2Car.Say = when {
            id == "voice" -> { toggleRecording(); return }
            id == "who" -> { say("大D".tr, com.example.wristai.car.CarShare.current().who()); return }
            id == "share" -> { val said = com.example.wristai.car.CarShare.current().toggle() ?: "要開始共享，請停車後在手機對話裡設定對象與時限。".tr
                notifyChildrenChanged(V2_GPS); say("大D".tr, said); return }
            id == "report" -> { gps = gps.voice(); gps.status }
            id.startsWith("conv:") -> { chat = chat.pick(id.removePrefix("conv:")).read(); notifyChildrenChanged(V2_CHAT); chat.status }
            id.startsWith("quick:") -> { chat = chat.quickReply(car.quick[id.removePrefix("quick:").toInt()]); chat.status }
            else -> car.home.firstOrNull { it.id == id }?.say ?: return
        }
        say("大D".tr, said.say())
    }

    /** 念一份报告：标题＋摘要＋待办。 */
    private fun reportText(id: String): String? {
        val m = MeetingStore.get(this, id) ?: return null
        val md = MeetingStore.reportFile(this, id).takeIf { it.exists() }?.readText()
        val summary = com.example.wristai.ui.summaryOf(md)?.let { Speakers.apply(it, m.speakerNames) }
        val todos = md?.let { ActionItems.parse(id, it).map { i -> Speakers.apply(i.task, m.speakerNames) } }.orEmpty()
        return listOfNotNull(m.title, summary).joinToString("。") + "。" +
            (if (todos.isNotEmpty()) "待辦：".tr + todos.joinToString("；") + "。" else "")
    }

    private fun say(title: String, text: String) {
        Speaker.stop()
        Speaker.speak(this, text, ReportLang.current(this).code, CarMode.rate(this))
        playing = title
        session.setMetadata(meta(R.drawable.ic_sc_speak)
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "大D".tr)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, text.take(80))
            .build())
        refreshState()
    }

    /**
     * 开始 / 停止录音。App 在背景时 Android 不让直接开麦克风：跟手表遥控一样，先把录音画面叫到前面一下
     * （有「显示在其他应用程式上层」就直接开；没有就跳通知，在手机上点一下）。
     */
    private fun answer(call: RemoteTalk.Call) {
        ringingRoom = null
        TalkRing.stop()
        if (!TalkCarActivity.answer(this, call)) showError("請在手機點通知接聽。到 設定 → 車用 允許「顯示在其他應用程式上層」，之後在車機上就能直接接聽。".tr)
    }

    private fun toggleRecording(food: Boolean = false) {
        if (PhoneRecorder.active.value != null) { PhoneRecordingService.stop(this); return }
        PhoneRecorder.setError(null)
        runCatching { RemoteRecordActivity.requestFromWatch(this, null, food) }
        Handler(Looper.getMainLooper()).postDelayed({
            if (PhoneRecorder.active.value == null)
                showError(if (android.provider.Settings.canDrawOverlays(this)) "沒有開始錄音：{0}".trf(PhoneRecorder.error.value ?: "請看手機".tr)
                    else "請在手機點通知開始錄音。到 設定 → 車用 允許「顯示在其他應用程式上層」，之後在車機上就能直接開始。".tr)
            else refreshState()
            notifyChildrenChanged(TAB_TODAY)
        }, 3000)
    }

    private fun showError(msg: String) {
        session.setPlaybackState(PlaybackStateCompat.Builder()
            .setState(PlaybackStateCompat.STATE_ERROR, 0, 0f)
            .setErrorMessage(PlaybackStateCompat.ERROR_CODE_APP_ERROR, msg)
            .addCustomAction(recordAction())
            .build())
    }

    private fun recordAction(): PlaybackStateCompat.CustomAction {
        val rec = PhoneRecorder.active.value != null
        return PlaybackStateCompat.CustomAction.Builder(ACTION_RECORD,
            if (rec) "停止錄音".tr else "開始錄音".tr,
            if (rec) R.drawable.widget_rec_stop else R.drawable.widget_rec_dot).build()
    }

    internal fun refreshState() {
        // 遠距對話：通話中、來電時播放器顯示通話（按鈕：掛斷、麥克風；播放＝接聽、暫停＝拒接／掛斷）
        val s = RemoteTalk.state.value
        val ring = ringing()
        if (s.connected || ring != null) {
            val mic = LiveCaptions.state.value.running
            session.setMetadata(meta(if (ring != null) R.drawable.ic_sc_call else R.drawable.ic_sc_hangup)
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, if (ring != null) "來電：{0}".trf(ring.name) else "通話中：{0}".trf(partner(s)))
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "大D".tr)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE,
                    if (ring != null) "按播放接聽，按暫停拒接".tr else if (mic) "正在聽你說話".tr else "麥克風關著".tr)
                .build())
            val b = PlaybackStateCompat.Builder()
                .setState(if (ring != null) PlaybackStateCompat.STATE_PAUSED else PlaybackStateCompat.STATE_PLAYING, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 0f)
                .setActions(PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or PlaybackStateCompat.ACTION_STOP or
                    PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID)
            if (s.connected) {
                b.addCustomAction(PlaybackStateCompat.CustomAction.Builder(ACTION_HANGUP, "掛斷".tr, R.drawable.ic_sc_hangup).build())
                b.addCustomAction(PlaybackStateCompat.CustomAction.Builder(ACTION_MIC, if (mic) "關麥克風".tr else "開麥克風".tr,
                    if (mic) R.drawable.ic_sc_mic else R.drawable.ic_sc_mic_off).build())
            }
            session.setPlaybackState(b.build())
            return
        }
        val rec = PhoneRecorder.active.value
        val state = when {
            playing != null -> PlaybackStateCompat.STATE_PLAYING
            rec != null -> PlaybackStateCompat.STATE_PLAYING
            else -> PlaybackStateCompat.STATE_PAUSED
        }
        // 沒在念、沒在錄（例如剛掛斷）：播放器不要留著上一個標題
        if (playing == null && rec == null) session.setMetadata(meta(R.drawable.ic_sc_speak)
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, "大D".tr).build())
        if (playing == null && rec != null) {
            session.setMetadata(meta(R.drawable.ic_sc_record)
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, "錄音中".tr)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "大D".tr).build())
        }
        session.setPlaybackState(PlaybackStateCompat.Builder()
            .setState(state, if (rec != null) System.currentTimeMillis() - rec.startedAt else PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, if (rec != null) 1f else 0f)
            .setActions(PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or PlaybackStateCompat.ACTION_STOP or
                PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID or PlaybackStateCompat.ACTION_PLAY_FROM_SEARCH)
            .addCustomAction(recordAction())
            .build())
    }

    private val callback = object : MediaSessionCompat.Callback() {
        override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
            when {
                mediaId?.startsWith(V2_PREFIX) == true -> v2(mediaId.removePrefix(V2_PREFIX))
                mediaId == ID_HANGUP -> hangUp()
                mediaId == ID_MIC -> toggleTalkMic()
                mediaId?.startsWith(ANSWER_PREFIX) == true ->
                    RemoteTalk.calls.value.firstOrNull { it.room == mediaId.removePrefix(ANSWER_PREFIX) }?.let { answer(it) }
                mediaId?.startsWith(CALL_PREFIX) == true -> {
                    val key = mediaId.removePrefix(CALL_PREFIX)
                    TalkStore.contacts.value.firstOrNull { "${it.id}@${it.base}" == key }?.let { k ->
                        if (RemoteTalk.state.value.connected) return
                        if (!TalkCarActivity.call(this@CarMediaService, k)) showError("請在手機點通知開始通話。到 設定 → 車用 允許「顯示在其他應用程式上層」，之後在車機上就能直接撥打。".tr)
                    }
                }
                mediaId == ID_RECORD -> toggleRecording()
                mediaId == ID_FOOD -> toggleRecording(food = true)
                mediaId == ID_TODOS -> say("今天的待辦".tr, CarMode.todosText(this@CarMediaService))
                mediaId == ID_LATEST -> say("最新報告".tr, CarMode.latestText(this@CarMediaService) ?: "還沒有做好的報告。".tr)
                mediaId?.startsWith(REPORT_PREFIX) == true -> {
                    val id = mediaId.removePrefix(REPORT_PREFIX)
                    reportText(id)?.let { say(MeetingStore.get(this@CarMediaService, id)?.title ?: "報告".tr, it) }
                }
            }
        }

        /** 「Hey Google，播放大D」：今天待办＋最新报告。 */
        override fun onPlayFromSearch(query: String?, extras: Bundle?) = onPlay()

        override fun onPlay() {
            val c = this@CarMediaService
            ringing()?.let { answer(it); return }
            if (RemoteTalk.state.value.connected) { refreshState(); return }
            say("今天".tr, CarMode.todosText(c) + (CarMode.latestText(c)?.let { "最新報告：".tr + it } ?: ""))
        }

        override fun onPause() {
            val c = this@CarMediaService
            ringing()?.let { r -> ringingRoom = null; TalkRing.stop(); RemoteTalk.dismiss(c, r, decline = true); refreshState(); return }   // 拒接
            if (RemoteTalk.state.value.connected) { hangUp(); return }
            Speaker.stop(); playing = null; refreshState()
        }
        override fun onStop() = onPause()

        override fun onCustomAction(action: String?, extras: Bundle?) {
            when (action) {
                ACTION_RECORD -> toggleRecording()
                ACTION_HANGUP -> hangUp()
                ACTION_MIC -> toggleTalkMic()
            }
        }
    }
}
