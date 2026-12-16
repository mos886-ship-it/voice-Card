package com.example.wristai

import android.content.Context
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.TalkGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * V2 通話接上真的通話引擎（使用者 2026-12-14「把沒接上的接上」）。
 *
 * - 身分：V2 的人（Kai、Mina…）＝大D主機上同名的通話身分；這台手機有通話身分（跟主機配對過）才走真的，沒有就照舊模擬。
 * - 聊天室：V2 一對一 ↔ 跟那位好友的私訊（dm）；V2 群組 ↔ 主機群組「V2#<聊天室 id>」（第一次通話時建，成員＝同名好友；
 *   被邀請進「V2#…」的群組自動接受）。
 * - 語音：[RemoteTalk] 群組通話（主機開房、其他成員響鈴；說的話辨識成句子＋原聲經主機、各自翻譯）；接聽、拒接、掛斷、
 *   對方未接聽／拒接／掛斷都照舊版。字幕就是通話裡雙方的句子（兩邊同步）。
 * - 視訊：[ChatDirectVideo]（WebRTC，經 ChatMediaSessions）；響鈴一樣走群組通話，接聽後雙方加入同一個聊天室的視訊。
 */
internal object V2RealCall {
    const val TAG = "V2#"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** 正在打或接的這通：對應的 V2 聊天室、真群組、是不是視訊。 */
    data class Live(val room: Int, val group: TalkGroup, val video: Boolean)
    private val _live = MutableStateFlow<Live?>(null)
    val live: StateFlow<Live?> = _live

    /** 撥不出去的原因（沒有同名好友、主機連不到…），畫面顯示一次。 */
    val problem = MutableStateFlow<String?>(null)

    /** 這台手機能打真的通話：有通話身分（跟大D的主機配對、註冊過）。 */
    fun ready(c: Context) = !simulatedOnly && TalkStore.bases(c).isNotEmpty()

    /** 測試用：只走模擬通話（模擬器跟測試主機配對過時，原本的模擬通話測試照舊）。 */
    @androidx.annotation.VisibleForTesting
    internal var simulatedOnly = false

    private fun base(c: Context) = TalkFriends.base(c)

    /** 群組名字「V2#12」→ 12；不是 V2 的群組 → null。 */
    fun roomOf(name: String?): Int? = name?.takeIf { it.startsWith(TAG) }?.removePrefix(TAG)?.toIntOrNull()

    /** V2 聊天室要用的真群組：一對一用私訊，群組用「V2#id」（沒有就建）。[names] 是其他成員的名字。 */
    suspend fun group(c: Context, room: Int, names: List<String>): TalkGroup? {
        val b = base(c) ?: return null
        runCatching { TalkGroups.refresh(c) }
        val friends = TalkStore.contacts.value.filter { it.base == b && it.name in names }
        if (room < 0) {                                                                       // V2 一對一
            val k = friends.firstOrNull() ?: return null
            TalkGroups.dmWith(k)?.let { return it }
            runCatching { TalkGroups.openDm(c, k) }
            TalkGroups.chat.value = null                                                       // 只是要聊天室，不換頁
            return TalkGroups.dmWith(k)
        }
        TalkGroups.groups.value.firstOrNull { it.base == b && it.name == TAG + room }?.let { return it }
        if (friends.isEmpty()) return null
        return runCatching { TalkGroups.create(c, b, TAG + room, friends.map { it.id }) }.getOrNull()
    }

    /**
     * 麥克風只有一個人能用：語音時給通話房（即時模式一直聽、停頓就送一句，對方看到字幕、聽到原聲）；
     * 視訊時給 WebRTC（聲音走直連；字幕由視訊自己的辨識從同一路聲音做，經直連送給對方）。
     */
    private fun talkMic(c: Context, on: Boolean) {
        val running = LiveCaptions.isRunningFor(LiveCaptions.Input.REMOTE_TALK)
        if (on != running && RemoteTalk.state.value.connected) RemoteTalk.toggleLive(c)
    }

    /** 視訊開了：通話房放掉麥克風、開視訊字幕；視訊關了：麥克風還給通話房。 */
    private fun watchVideo(c: Context, g: TalkGroup, media: ChatDirectMedia) {
        jobs += scope.launch {
            media.video.local.collect { track ->
                val l = _live.value?.takeIf { it.group.key == g.key } ?: return@collect
                if (track != null) {
                    if (!l.video) _live.value = l.copy(video = true)
                    media.video.captions.setEnabled(true)
                } else if (l.video) {
                    _live.value = l.copy(video = false)
                    if (!_muted.value) talkMic(c, true)
                }
            }
        }
        // 已經在通話中：對方在這個聊天室開了視訊，邀請一到就加入（直連常常比舊版等邀請的 20 秒還晚通）
        jobs += scope.launch {
            media.video.invites.collect { from ->
                if (from.isNotEmpty() && _live.value?.group?.key == g.key && media.video.local.value == null) joinVideo(c, media)
            }
        }
    }

    private fun joinVideo(c: Context, media: ChatDirectMedia): Boolean {
        talkMic(c, false)
        val ok = media.video.join()
        if (!ok && !_muted.value && _live.value?.video != true) talkMic(c, true)
        return ok
    }

    /** 打出去：響對方、進房（語音辨識用連續模式，不用按住）；視訊再開鏡頭。 */
    fun start(c: Context, room: Int, names: List<String>, video: Boolean) {
        val ctx = c.applicationContext
        problem.value = null
        scope.launch {
            val g = group(ctx, room, names) ?: run { problem.value = "主機上找不到同名的好友，改用模擬通話".tr; return@launch }
            _live.value = Live(room, g, video)
            RemoteTalk.setLiveMode(ctx, true)
            _muted.value = false
            RemoteTalk.callGroup(ctx, g)
            follow(ctx)
            val media = ChatMediaSessions.acquire(ctx, g)
            media.setForeground(true)                                                          // 直連先通，之後切視訊就快（前景才會連、才收邀請）
            watchVideo(ctx, g, media)
            if (video) startVideo(ctx, g)
        }
    }

    /** 模擬版（首頁是 V2）有通話身分：系統來電通知、藍牙、系統的接聽都交給 V2。 */
    fun claimsAnswers(c: Context) = c.packageName.endsWith(".simulation") && ready(c)

    /** 系統接聽的那通：已經接起來了，等 V2 畫面對回是哪個聊天室（[bind]）再開通話頁。 */
    val answered = MutableStateFlow<RemoteTalk.Call?>(null)
    private const val UNBOUND = Int.MIN_VALUE
    @Volatile private var boundRoom: Int? = null

    /** 從系統來電通知、藍牙按接聽（App 可能還沒開到 V2 畫面）：先接起來，房間號等畫面對回。 */
    fun answerFromSystem(c: Context, call: RemoteTalk.Call) {
        boundRoom = null
        answer(c, call, UNBOUND)
        answered.value = call
    }

    /** V2 畫面對回系統接聽的那通是哪個聊天室。 */
    fun bind(room: Int) {
        boundRoom = room
        _live.value?.let { if (it.room == UNBOUND) _live.value = it.copy(room = room) }
        answered.value = null
    }

    /** 接來電：進同一間房；對方在這個聊天室開了視訊，直連一通就自動加入。 */
    fun answer(c: Context, call: RemoteTalk.Call, room: Int) {
        val ctx = c.applicationContext
        RemoteTalk.setLiveMode(ctx, true)
        _muted.value = false
        RemoteTalk.answer(ctx, call)
        follow(ctx)
        scope.launch {
            fun find() = TalkGroups.groups.value.firstOrNull { it.id == call.group && it.base == call.base }
            // 對方剛建的私訊：聊天室清單還沒有，先更新
            val g = find() ?: run { runCatching { TalkGroups.refresh(ctx) }; find() } ?: return@launch
            val media = ChatMediaSessions.acquire(ctx, g)
            media.setForeground(true)
            _live.value = Live(if (room == UNBOUND) boundRoom ?: UNBOUND else room, g, false)
            watchVideo(ctx, g, media)
        }
    }

    fun decline(c: Context, call: RemoteTalk.Call) = RemoteTalk.dismiss(c, call, decline = true)

    /** 掛斷：離開通話房、關視訊。 */
    fun hangUp() {
        val l = _live.value
        if (l == null && watcher == null) return                                           // 模擬通話：沒有真的房間
        _live.value = null
        watcher?.cancel(); watcher = null
        jobs.forEach { it.cancel() }; jobs.clear()
        RemoteTalk.leave()
        l?.let { stopVideo(it.group) }
    }

    private val _muted = MutableStateFlow(false)
    val muted: StateFlow<Boolean> = _muted

    /** 靜音：語音時停止收音（解除＝再開始）；視訊時關掉送出去的麥克風。 */
    fun setMuted(c: Context, on: Boolean) {
        _muted.value = on
        val video = _live.value?.let { ChatMediaSessions.peek(it.group.key)?.video }
        if (video?.local?.value != null) { if (video.muted.value != on) video.toggleMute() }
        else talkMic(c.applicationContext, !on)
    }

    /** 接通後自動開始收音（不用按住；視訊中不搶麥克風）；房間結束就收掉這通。 */
    private var watcher: kotlinx.coroutines.Job? = null
    /** 這通的其他監看（視訊開關、接聽後自動加入視訊），掛斷時一起收。 */
    private val jobs = mutableListOf<kotlinx.coroutines.Job>()
    private fun follow(c: Context) {
        watcher?.cancel()
        watcher = scope.launch {
            var joined = false
            RemoteTalk.state.collect { s ->
                val l = _live.value
                if (s.connected) {
                    joined = true
                    if (l != null && !l.video && !_muted.value) talkMic(c, true)
                } else if (joined && (s.room == null || s.ended || s.note != null)) { end.value += 1; hangUp() }   // 對方掛斷
                else if (s.note != null && s.room == null && !s.busy) { end.value += 1; hangUp() }            // 拒接、未接聽
            }
        }
    }

    /** 對方掛斷、拒接、未接聽：畫面收到就關掉通話頁（說明在 RemoteTalk.state.note）。 */
    val end = MutableStateFlow(0)

    /** 語音／視訊互切：開或關這個聊天室的視訊（通話房照舊）。 */
    fun setVideo(c: Context, on: Boolean) {
        val l = _live.value ?: return
        if (on == l.video) return
        if (on) startVideo(c.applicationContext, l.group)
        else ChatMediaSessions.peek(l.group.key)?.video?.let { it.accepting.value = false; it.leave() }   // 關掉後 watchVideo 把麥克風還給通話房
    }

    private fun startVideo(c: Context, g: TalkGroup) {
        val media = ChatMediaSessions.peek(g.key) ?: return
        scope.launch { runCatching { TalkGroups.sendVideoInvite(c, g) } }
        joinVideo(c, media)
    }

    /** 關視訊並放掉這個聊天室的直連（[ChatMediaSessions] 用參照計數；V2 這邊只拿一份）。 */
    private fun stopVideo(g: TalkGroup) {
        val media = ChatMediaSessions.peek(g.key) ?: return
        media.video.accepting.value = false
        media.video.leave()
        media.setForeground(false)
        ChatMediaSessions.release(g.key)
    }

    /** 關／開自己的鏡頭（停止拍、對方看到黑畫面；連線和聲音照舊）。 */
    fun setCamera(on: Boolean) {
        val l = _live.value ?: return
        ChatMediaSessions.peek(l.group.key)?.video?.setCameraOn(on)
    }

    /** 擴音：視訊時換視訊的聲音輸出（擴音／耳機或聽筒），語音時請系統通話換。 */
    fun setSpeaker(c: Context, on: Boolean): Boolean {
        val l = _live.value ?: return true
        // 關擴音要有地方換（聽筒或耳機）；沒有就維持擴音（例如沒有聽筒的平板）
        if (!on && !hasNonSpeaker(c)) return false
        // 系統通話連線在的話，聲音走哪裡由它決定（視訊時也是；實機上視訊自己選擴音會被它蓋回聽筒）→ 一定也請它換
        val telecom = TalkTelecom.speaker(c.applicationContext, RemoteTalk.state.value.room, on)
        val video = ChatMediaSessions.peek(l.group.key)?.video
        if (video?.local?.value != null) {
            val outs = VideoAudioRoute.outs.value
            val pick = if (on) outs.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                else outs.firstOrNull { it.type != android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            pick?.let { VideoAudioRoute.select(c.applicationContext, it.key) }
            return telecom || pick != null
        }
        return telecom
    }

    private fun hasNonSpeaker(c: Context): Boolean {
        val am = c.getSystemService(android.media.AudioManager::class.java) ?: return false
        if (android.os.Build.VERSION.SDK_INT < 31) return true
        return am.availableCommunicationDevices.any { it.type != android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
    }

    /** 被邀請進「V2#…」群組：自動接受（V2 那邊已經是同一個群組的成員）。 */
    fun acceptInvites(c: Context) {
        val ctx = c.applicationContext
        TalkGroups.invites.value.filter { roomOf(it.name) != null }.forEach { inv ->
            scope.launch { runCatching { TalkGroups.answer(ctx, inv, true) } }
        }
    }

    /**
     * 來電是 V2 的哪個聊天室：群組「V2#id」→ id；私訊 → 跟同名好友的一對一。[friendName] 給 V2 的好友 id 查名字。
     */
    fun roomFor(call: RemoteTalk.Call, friends: List<Int>, friendName: (Int) -> String, directRoom: (Int) -> Int): Int? {
        roomOf(call.gname)?.let { return it }
        val g = TalkGroups.groups.value.firstOrNull { it.id == call.group && it.base == call.base }
        roomOf(g?.name)?.let { return it }
        if (g != null && !g.dm) return null                                                  // 別的（非 V2）群組
        // 私訊、或聊天室清單還沒更新（對方剛建的私訊）：用打來的人的名字對回 V2 的好友
        return friends.firstOrNull { friendName(it) == call.name }?.let(directRoom)
    }

    /** 通話用的名字＝V2 裡的「我」（對方的清單、字幕用名字對回 V2 的人；主機上下一次上線回報就更新）。 */
    fun setName(c: Context, name: String) {
        if (name.isBlank()) return
        c.getSharedPreferences("wristai_settings", 0).edit().putString("talk_name", name).apply()
    }

    /** 有通話身分就開始看上線與來電（MainActivity 一開始沒身分時不會開）。 */
    fun watch(c: Context) { if (ready(c)) RemoteTalk.startPresence(c.applicationContext) }
}
