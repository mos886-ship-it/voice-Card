package com.example.wristai

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import com.example.voiceai.talkcore.DirectChatPacket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import java.util.UUID
import com.example.voiceai.talkcore.VideoReactions
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.MediaConstraints
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

/** Foreground camera and microphone for two or three members in the same chat. */
internal class ChatDirectVideo(
    private val context: Context, private val links: ChatDirectLinks, private val scope: CoroutineScope,
    val media: ChatDirectMedia,
    /** 我這邊的視訊結束了（connected＝有人加入過）：讓對話裡的邀請卡改成「已結束／已取消」。 */
    private val onEnded: (connected: Boolean) -> Unit = {},
) {
    private val mutableLocal = MutableStateFlow<VideoTrack?>(null)
    val local: StateFlow<VideoTrack?> = mutableLocal
    private val mutableRemote = MutableStateFlow<Map<String, VideoTrack>>(emptyMap())
    val remote: StateFlow<Map<String, VideoTrack>> = mutableRemote
    private val mutableInvites = MutableStateFlow<Set<String>>(emptySet())
    val invites: StateFlow<Set<String>> = mutableInvites
    val available get() = links.peers.size in 1..2
    /** 對話裡的「加入視訊」按鈕按了：視訊按鈕那邊收到後照一般流程（含要權限）加入。 */
    val joinRequests = MutableStateFlow(0)
    /**
     * 已經接聽了（來電通知按接聽、對話裡按加入），等對方的邀請到（直連接通、收到 JoinVideo）就自動加入，
     * 不再跳「邀請視訊」問一次（使用者 2026-12-08：通知上按接聽，又跳出一份接聽與拒絕）。
     * 也不會在邀請還沒到時當成「我先開視訊」而反過來邀請對方。
     */
    val accepting = MutableStateFlow(false)
    private val mutableMuted = MutableStateFlow(false)
    /** 視訊中把自己的麥克風關掉（對方聽不到，畫面照常；使用者 2026-12-07 回報沒有靜音）。 */
    val muted: StateFlow<Boolean> = mutableMuted
    fun toggleMute() {
        val now = !mutableMuted.value
        mutableMuted.value = now
        runCatching { audio?.setEnabled(!now) }
    }
    private val mutableFront = MutableStateFlow(true)
    /** 自己現在用前鏡頭（畫面要鏡像）；後鏡頭不鏡像。 */
    val front: StateFlow<Boolean> = mutableFront
    private var frontName: String? = null
    private var backName: String? = null
    /** 視訊中點自己的畫面：前後鏡頭互換（使用者 2026-12-08）。只有一顆鏡頭就不動。 */
    fun switchCamera() {
        val capturer = camera ?: return
        // 指定前／後鏡頭的名字切換（摺疊機有好幾顆鏡頭，照順序輪會輪到別顆）
        val target = (if (mutableFront.value) backName else frontName) ?: return
        capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFront: Boolean) {
                mutableFront.value = isFront
                DirectDiag.log("video camera switched (front=$isFront)")
            }
            override fun onCameraSwitchError(error: String?) { DirectDiag.log("video camera switch failed: $error") }
        }, target)
    }
    /** 視訊畫面縮成小視窗（按返回、「縮小」）；不掛斷。 */
    val minimized = MutableStateFlow(false)
    /** 成員 id → 名字，給視訊畫面標名字（聊天室畫面更新）。 */
    @Volatile var names: Map<String, String> = emptyMap()
    fun requestJoin() {
        DirectDiag.log("video accept requested")
        accepting.value = true
        acceptingSince = SystemClock.elapsedRealtime()
        joinRequests.value += 1
        autoJoin("request")
    }
    private var acceptingSince = 0L
    /** 接聽了但 20 秒都沒等到對方的邀請：對方已取消（畫面那邊跳提示）。 */
    val acceptExpired = MutableStateFlow(0)
    private var joinedAt = 0L
    private var endedAt = -ENDED_QUIET_MS
    private var lastPeerJoin = 0L
    private var peerSeen = false
    private val tracks = mutableMapOf<String, VideoTrack>()
    private val signaledAt = mutableMapOf<String, Long>()
    val captions by lazy {
        CallVideoCaptions(context, scope, local, muted) { packet ->
            for (peer in signaledAt.keys) links.send(peer, packet)
        }
    }

    fun receiveCaption(peer: String, packet: DirectChatPacket.Caption) {
        if (local.value != null && peer in signaledAt) captions.receive(peer, packet)
    }

    val board by lazy {
        CallVideoBoard(context, scope, local, { signaledAt.keys.toSet() }, links::openConnectionId, { peer, event ->
            links.send(peer, DirectChatPacket.Board(event))
        }, { front.value })
    }

    data class ReactionNotice(val peer: String, val id: String, val nonce: String, val receivedAt: Long)
    private val mutableReactions = MutableStateFlow<List<ReactionNotice>>(emptyList())
    val reactions = mutableReactions.asStateFlow()
    private val reactionNonces = mutableSetOf<String>()
    private var reactionTrack: VideoTrack? = null

    private fun resetReactionsFor(track: VideoTrack?) {
        if (reactionTrack === track) return
        reactionTrack = track
        reactionNonces.clear()
        mutableReactions.value = emptyList()
    }

    fun sendReaction(id: String) {
        if (local.value == null || id !in VideoReactions.ids) return
        val packet = DirectChatPacket.Reaction(id, UUID.randomUUID().toString().replace("-", ""))
        for (peer in signaledAt.keys) links.send(peer, packet)
    }

    fun receiveReaction(peer: String, packet: DirectChatPacket.Reaction) {
        val track = local.value ?: return
        if (peer !in signaledAt) return
        if (reactionTrack !== track) {
            resetReactionsFor(track)
            scope.launch {
                local.first { it !== track }
                if (reactionTrack === track) resetReactionsFor(null)
            }
        }
        if (!reactionNonces.add(packet.nonce)) return
        val notice = ReactionNotice(peer, packet.id, packet.nonce, SystemClock.elapsedRealtime())
        mutableReactions.value = (mutableReactions.value + notice).takeLast(3)
        scope.launch {
            delay(3_000)
            if (reactionTrack === track) mutableReactions.value = mutableReactions.value - notice
        }
    }

    private var timer: Job? = null
    private var camera: CameraVideoCapturer? = null
    private var texture: SurfaceTextureHelper? = null
    private var source: VideoSource? = null
    private var audioSource: AudioSource? = null
    private var audio: AudioTrack? = null
    private var previousAudioMode: Int? = null
    private var lease: MicrophoneControl.Lease? = null

    fun start() {
        if (!available || timer?.isActive == true) return
        timer = scope.launch {
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                signaledAt.entries.removeAll { now - it.value >= 7_000 }
                declined.retainAll(signaledAt.keys)
                if (accepting.value && local.value == null && mutableInvites.value.isEmpty() && now - acceptingSince >= 20_000) {
                    accepting.value = false
                    DirectDiag.log("video accept expired (no invite)")
                    acceptExpired.value += 1
                }
                autoEnd(now)
                if (local.value != null) for (peer in links.peers) {
                    links.connect(peer)
                    links.send(peer, DirectChatPacket.JoinVideo)
                }
                publish()
                autoJoin("tick")
                delay(2_000)
            }
        }
    }

    /**
     * 已經接聽（accepting）而且對方的邀請到了：直接在這裡加入，不靠畫面（2026-12-08 實測：通知按接聽後，
     * 對方的 JoinVideo 一直來，Fold5 卻沒開視訊，iPad 停在呼叫中）。權限還沒給的，交給畫面那邊問。
     */
    private fun autoJoin(why: String) {
        if (!accepting.value || local.value != null || mutableInvites.value.isEmpty()) return
        val granted = listOf(android.Manifest.permission.CAMERA, android.Manifest.permission.RECORD_AUDIO)
            .all { context.checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (!granted) { DirectDiag.once("vauto-perm", 10_000, "video auto join waits for permission"); return }
        val ok = join()
        DirectDiag.log("video auto join ($why) ${if (ok) "ok" else "failed"}")
    }

    /**
     * 視訊中自動結束（和 iOS 一樣，2026-12-08）：有人加入過、但 15 秒沒再收到任何人的 JoinVideo → 結束；
     * 開了 60 秒都沒人加入 → 結束。避免一方當掉、斷線後另一方一直停在視訊畫面。
     */
    private fun autoEnd(now: Long) {
        if (local.value == null) return
        val reason = when {
            peerSeen && now - lastPeerJoin >= 15_000 -> "no JoinVideo for 15s"
            !peerSeen && now - joinedAt >= 60_000 -> "nobody joined in 60s"
            else -> return
        }
        DirectDiag.log("video auto end: $reason")
        leave()
    }

    fun join(): Boolean {
        if (!available) { DirectDiag.log("video join refused: not available"); return false }
        if (!MainActivity.isVisible) { DirectDiag.log("video join refused: app not visible"); return false }
        if (local.value != null) return true
        lease = MicrophoneControl.app.acquire(MicrophoneControl.Owner.DIRECT_VIDEO) ?: run {
            DirectDiag.log("video join refused: microphone held by ${MicrophoneControl.app.holder}")
            return false
        }
        return runCatching {
            val enumerator = if (Camera2Enumerator.isSupported(context)) Camera2Enumerator(context) else Camera1Enumerator()
            val cameraName = enumerator.deviceNames.firstOrNull(enumerator::isFrontFacing)
                ?: enumerator.deviceNames.firstOrNull() ?: error("Camera unavailable")
            val capturer = enumerator.createCapturer(cameraName, null) ?: error("Camera unavailable")
            frontName = enumerator.deviceNames.firstOrNull(enumerator::isFrontFacing)
            backName = enumerator.deviceNames.firstOrNull(enumerator::isBackFacing)
            mutableFront.value = enumerator.isFrontFacing(cameraName)
            camera = capturer
            val helper = SurfaceTextureHelper.create("DylanDirectCamera", TalkP2P.egl.eglBaseContext)
                ?: error("Camera texture unavailable")
            texture = helper
            val factory = TalkP2P.factory(context, video = true)
            val videoSource = factory.createVideoSource(false)
            source = videoSource
            capturer.initialize(helper, context, videoSource.capturerObserver)
            capturer.startCapture(640, 480, 15)
            val mic = factory.createAudioSource(MediaConstraints())
            audioSource = mic
            audio = factory.createAudioTrack("dylan-chat-mic", mic).also { it.setEnabled(!mutableMuted.value) }
            context.getSystemService(AudioManager::class.java)?.let { manager ->
                previousAudioMode = manager.mode
                manager.mode = AudioManager.MODE_IN_COMMUNICATION
            }
            // 聲音輸出：有耳機用耳機，不然擴音；視訊中可以換（使用者 2026-12-08）
            VideoAudioRoute.start(context)
            mutableLocal.value = factory.createVideoTrack("dylan-chat-camera", videoSource)
            accepting.value = false
            minimized.value = false
            active.value?.takeIf { it !== this }?.leave()
            active.value = this
            joinedAt = SystemClock.elapsedRealtime()
            peerSeen = signaledAt.isNotEmpty()
            lastPeerJoin = joinedAt
            DirectDiag.log("video joined (invited=${peerSeen})")
            publish()
        }.onFailure { DirectDiag.log("video join failed: ${it.message}"); leave() }.isSuccess
    }

    private val mutableCameraOn = MutableStateFlow(true)
    /** 自己的鏡頭開著（關了＝停止拍、對方看到黑畫面；連線和聲音照舊）。 */
    val cameraOn: StateFlow<Boolean> = mutableCameraOn

    fun setCameraOn(on: Boolean) {
        if (mutableCameraOn.value == on) return
        mutableCameraOn.value = on
        local.value?.setEnabled(on)
        val cam = camera ?: return
        Thread { runCatching { if (on) cam.startCapture(640, 480, 15) else cam.stopCapture() }
            .onFailure { DirectDiag.log("camera ${if (on) "start" else "stop"} failed: ${it.message}") } }.start()
    }

    fun leave() {
        if (local.value != null) {
            DirectDiag.log("video leave (connected=$peerSeen)")
            endedAt = SystemClock.elapsedRealtime()
            // 對方「在視訊中」的記錄一起清掉，不然掛斷後馬上被當成對方在邀請（iOS 同一個問題，2026-12-08）
            signaledAt.clear()
            mutableInvites.value = emptySet()
            onEnded(peerSeen)
        }
        for (peer in links.peers) {
            if (local.value != null) links.send(peer, DirectChatPacket.LeaveVideo)
            links.setVideoMedia(peer, null, null)
        }
        val video = local.value
        mutableLocal.value = null
        if (active.value === this) active.value = null
        minimized.value = false
        mutableRemote.value = emptyMap()
        runCatching { camera?.stopCapture() }
        runCatching { camera?.dispose() }
        runCatching { video?.dispose() }
        runCatching { source?.dispose() }
        runCatching { texture?.dispose() }
        runCatching { audio?.dispose() }
        runCatching { audioSource?.dispose() }
        camera = null
        mutableCameraOn.value = true
        source = null
        texture = null
        audio = null
        audioSource = null
        if (video != null) VideoAudioRoute.stop(context)
        previousAudioMode?.let { previous ->
            runCatching {
                val manager = context.getSystemService(AudioManager::class.java)
                if (manager.mode == AudioManager.MODE_IN_COMMUNICATION) manager.mode = previous
            }
        }
        previousAudioMode = null
        mutableMuted.value = false
        accepting.value = false
        MicrophoneControl.app.release(lease)
        lease = null
    }

    /**
     * 拒絕邀請（還沒加入）：告訴邀請的人我不加入（LeaveVideo；一對一時對方那邊會結束），邀請先收起來。
     * 對方再邀請（重新收到 JoinVideo）會再出現。
     */
    fun decline() {
        if (local.value != null) return
        accepting.value = false
        for (peer in mutableInvites.value) links.send(peer, DirectChatPacket.LeaveVideo)
        declined.addAll(mutableInvites.value)
        mutableInvites.value = emptySet()
    }
    private val declined = mutableSetOf<String>()

    fun stop() {
        leave()
        timer?.cancel()
        timer = null
        tracks.clear()
        signaledAt.clear()
        declined.clear()
        mutableInvites.value = emptySet()
    }

    fun packet(peer: String, joined: Boolean) {
        if (!available) return
        // 剛掛斷 5 秒內：對方掛斷前送出、晚到的 JoinVideo 不算新邀請，不然會又跳「邀請視訊」
        // （使用者 2026-12-08：iPad 打給 Fold5，掛斷後又跳出對方打來）
        if (joined && local.value == null && SystemClock.elapsedRealtime() - endedAt < ENDED_QUIET_MS) {
            DirectDiag.once("vj-quiet-$peer", 10_000, "video join from ${DirectDiag.short(peer)} ignored (just ended)")
            return
        }
        if (joined) {
            signaledAt[peer] = SystemClock.elapsedRealtime()
            if (local.value != null) { peerSeen = true; lastPeerJoin = signaledAt.getValue(peer) }
        } else signaledAt.remove(peer)
        DirectDiag.once("vj-$peer-$joined", 10_000, "video ${if (joined) "join" else "leave"} from ${DirectDiag.short(peer)} (local=${local.value != null})")
        // 一對一：對方按了離開，我這邊也結束（使用者 2026-12-07：一方掛斷另一方還停在視訊）；三人時留著等其他人
        if (!joined && local.value != null && links.peers.size == 1) { leave(); return }
        publish()
        if (joined) autoJoin("invite")
    }

    fun remoteTrack(peer: String, track: VideoTrack?) {
        if (track == null) tracks.remove(peer) else tracks[peer] = track
        DirectDiag.log("video remote track ${if (track == null) "gone" else "arrived"} from ${DirectDiag.short(peer)}")
        publish()
    }

    private fun publish() {
        val video = local.value
        val joined = signaledAt.keys
        mutableInvites.value = if (video == null) joined.toSet() - declined else emptySet()
        for (peer in links.peers) {
            if (peer in joined && video != null) links.setVideoMedia(peer, audio, video)
            else links.setVideoMedia(peer, null, null)
        }
        mutableRemote.value = if (video == null) emptyMap() else tracks.filterKeys { it in joined }
    }

    companion object {
        private const val ENDED_QUIET_MS = 5_000L
        /** 正在視訊中的那一個（App 最上層的視訊畫面、子母畫面看這個）。同時只有一通。 */
        val active = MutableStateFlow<ChatDirectVideo?>(null)
    }
}
