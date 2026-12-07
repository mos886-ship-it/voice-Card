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
internal class ChatDirectVideo(private val context: Context, private val links: ChatDirectLinks, private val scope: CoroutineScope) {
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
    fun requestJoin() { accepting.value = true; joinRequests.value += 1 }
    private val tracks = mutableMapOf<String, VideoTrack>()
    private val signaledAt = mutableMapOf<String, Long>()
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
                if (local.value != null) for (peer in links.peers) {
                    links.connect(peer)
                    links.send(peer, DirectChatPacket.JoinVideo)
                }
                publish()
                delay(2_000)
            }
        }
    }

    fun join(): Boolean {
        if (!available || !MainActivity.isVisible) return false
        if (local.value != null) return true
        lease = MicrophoneControl.app.acquire(MicrophoneControl.Owner.DIRECT_VIDEO) ?: return false
        return runCatching {
            val enumerator = if (Camera2Enumerator.isSupported(context)) Camera2Enumerator(context) else Camera1Enumerator()
            val cameraName = enumerator.deviceNames.firstOrNull(enumerator::isFrontFacing)
                ?: enumerator.deviceNames.firstOrNull() ?: error("Camera unavailable")
            val capturer = enumerator.createCapturer(cameraName, null) ?: error("Camera unavailable")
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
            mutableLocal.value = factory.createVideoTrack("dylan-chat-camera", videoSource)
            accepting.value = false
            publish()
        }.onFailure { leave() }.isSuccess
    }

    fun leave() {
        for (peer in links.peers) {
            if (local.value != null) links.send(peer, DirectChatPacket.LeaveVideo)
            links.setVideoMedia(peer, null, null)
        }
        val video = local.value
        mutableLocal.value = null
        mutableRemote.value = emptyMap()
        runCatching { camera?.stopCapture() }
        runCatching { camera?.dispose() }
        runCatching { video?.dispose() }
        runCatching { source?.dispose() }
        runCatching { texture?.dispose() }
        runCatching { audio?.dispose() }
        runCatching { audioSource?.dispose() }
        camera = null
        source = null
        texture = null
        audio = null
        audioSource = null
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
        if (joined) signaledAt[peer] = SystemClock.elapsedRealtime() else signaledAt.remove(peer)
        DirectDiag.once("vj-$peer-$joined", 10_000, "video ${if (joined) "join" else "leave"} from ${DirectDiag.short(peer)} (local=${local.value != null})")
        // 一對一：對方按了離開，我這邊也結束（使用者 2026-12-07：一方掛斷另一方還停在視訊）；三人時留著等其他人
        if (!joined && local.value != null && links.peers.size == 1) { leave(); return }
        publish()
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
}
