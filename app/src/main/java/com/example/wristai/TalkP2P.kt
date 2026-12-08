package com.example.wristai

import android.content.Context
import android.util.Base64
import android.util.Log
import org.json.JSONObject
import org.webrtc.CandidatePairChangeEvent
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.audio.JavaAudioDeviceModule
import org.webrtc.SessionDescription
import java.nio.ByteBuffer

/**
 * 遠距對話的點對點直連（WebRTC 資料通道）：
 * - 主機只做「介紹」：信令（SDP、ICE 候選）走 /v1/talk/<room>/sig，STUN 在主機的 UDP 3478。
 * - 打通後，文字和每句的原聲片段直接在兩支手機之間傳（DTLS 加密），主機看不到。
 * - 打不通（有些行動網路、公司網路）或中途斷了：[open] 是 false，[RemoteTalk] 照舊走主機轉送。
 *
 * 通道上的訊息（文字框，JSON）：
 *   {"t":"line","line":"m12","text":"…","lang":"zh-TW","final":true,"clip":"c12"}
 *   {"t":"clip","id":"c12","i":0,"n":3,"d":"<base64>"}   原聲片段分塊（每塊 12 KB），一定在那句 line 之前送完
 */
class TalkP2P(
    private val context: Context,
    /** 對方（房間成員 id）。 */
    val peer: String,
    private val offerer: Boolean,
    stun: String?,
    /** 送信令給對方（經主機）。 */
    private val sendSig: (JSONObject) -> Unit,
    /** 收到對方一句（clip = 原聲片段的位元組，沒有就 null）。在 WebRTC 的執行緒呼叫。 */
    private val onLine: (JSONObject, ByteArray?) -> Unit,
    /** 直連打通 / 斷了。 */
    private val onState: (Boolean) -> Unit,
    private val onPacket: (JSONObject) -> Unit = {},
    private val videoChat: Boolean = false,
    private val relay: com.example.voiceai.talkcore.DirectChatRelay? = null,
    private val onVideo: (org.webrtc.VideoTrack) -> Unit = {},
) {
    companion object {
        private const val TAG = "TalkP2P"
        private const val CHUNK = 12_000
        @Volatile private var factory: PeerConnectionFactory? = null
        @Volatile private var videoFactory: PeerConnectionFactory? = null

        internal val egl: EglBase by lazy { EglBase.create() }

        internal fun factory(c: Context, video: Boolean = false): PeerConnectionFactory = synchronized(this) {
            val existing = if (video) videoFactory else factory
            existing ?: run {
                if (factory == null && videoFactory == null) {
                PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(c.applicationContext)
                    .createInitializationOptions())
                }
                val builder = PeerConnectionFactory.builder()
                if (video) {
                    builder.setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
                        .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
                }
                if (video && android.os.Build.VERSION.SDK_INT >= 33) {
                    val audio = JavaAudioDeviceModule.builder(c.applicationContext)
                        .setSamplesReadyCallback(VideoCaptionPcm::onSamples).createAudioDeviceModule()
                    try {
                        builder.setAudioDeviceModule(audio)
                        builder.createPeerConnectionFactory().also { videoFactory = it }
                    } finally {
                        audio.release()
                    }
                } else builder.createPeerConnectionFactory().also { if (video) videoFactory = it else factory = it }
            }
        }

        /** 主機位址＋連接埠 → stun:主機:3478（主機是 IP 或網域都可以）。 */
        fun stunUrl(base: String?, port: Int): String? {
            if (base == null || port <= 0) return null
            val host = runCatching { java.net.URL(base).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
            return "stun:$host:$port"
        }
    }

    @Volatile var open = false
        private set
    @Volatile var iceFailed = false
        private set
    private var pc: PeerConnection? = null
    private var dc: DataChannel? = null
    private val pendingCandidates = mutableListOf<IceCandidate>()
    private var remoteSet = false
    private val clips = mutableMapOf<String, Array<ByteArray?>>()
    @Volatile private var closed = false
    @Volatile private var videoAuthorized = false
    private var lastVideoLogged: Boolean? = false

    /** 診斷記錄用的標籤（聊天直連才設，遠距通話不記）。 */
    @Volatile var diag: String? = null

    private fun d(msg: String) { diag?.let { DirectDiag.log("$it $msg") } }

    init {
        val servers = buildList {
            stun?.let { add(PeerConnection.IceServer.builder(it).createIceServer()) }
            relay?.let {
                add(PeerConnection.IceServer.builder(it.url).setUsername(it.username).setPassword(it.password).createIceServer())
            }
        }
        val config = PeerConnection.RTCConfiguration(servers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE   // 聲音／影像／資料共用一組候選（不然每路各收一份，候選變三倍）
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        pc = factory(context, videoChat).createPeerConnection(config, object : PeerConnection.Observer {
            override fun onIceCandidate(c: IceCandidate) {
                d("local cand " + DirectDiag.candidate(c.sdp))
                sendSig(JSONObject().put("type", "cand").put("c", c.sdp).put("mid", c.sdpMid).put("idx", c.sdpMLineIndex))
            }
            override fun onSelectedCandidatePairChanged(event: CandidatePairChangeEvent) {
                d("selected local=" + DirectDiag.candidate(event.local.sdp) + " remote=" + DirectDiag.candidate(event.remote.sdp))
            }
            override fun onDataChannel(ch: DataChannel) { if (!offerer) attach(ch) }
            override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {
                Log.d(TAG, "ice $s")
                d("ice " + s.name.lowercase())
                if (s == PeerConnection.IceConnectionState.FAILED || s == PeerConnection.IceConnectionState.CLOSED) {
                    iceFailed = true
                    setOpen(false)
                }
                if (s == PeerConnection.IceConnectionState.DISCONNECTED) setOpen(false)
                if (s == PeerConnection.IceConnectionState.CONNECTED || s == PeerConnection.IceConnectionState.COMPLETED) {
                    iceFailed = false
                    if (dc?.state() == DataChannel.State.OPEN) setOpen(true)
                }
            }
            override fun onSignalingChange(s: PeerConnection.SignalingState) {}
            override fun onIceConnectionReceivingChange(b: Boolean) {}
            override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) { d("gathering " + s.name.lowercase()) }
            override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
            override fun onAddStream(s: MediaStream) {}
            override fun onRemoveStream(s: MediaStream) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(r: RtpReceiver, s: Array<out MediaStream>) {}
            override fun onTrack(transceiver: RtpTransceiver) {
                if (!videoChat || closed) return
                val track = transceiver.receiver.track() ?: return
                track.setEnabled(videoAuthorized)
                if (track is org.webrtc.VideoTrack) onVideo(track)
            }
        })
        // 聊天直連先不開麥克風／喇叭（傳照片、位置不需要）；按了視訊（setVideoMedia）才開
        if (videoChat) runCatching { pc?.setAudioRecording(false); pc?.setAudioPlayout(false) }
        if (offerer) {
            if (videoChat) {
                pc!!.addTransceiver(MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO)
                pc!!.addTransceiver(MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO)
            }
            attach(pc!!.createDataChannel("talk", DataChannel.Init().apply { ordered = true }))
            pc!!.createOffer(object : Sdp() {
                override fun onCreateSuccess(d: SessionDescription) {
                    pc?.setLocalDescription(object : Sdp() {
                        override fun onSetSuccess() {
                            d("offer sent")
                            sendSig(JSONObject().put("type", "offer").put("sdp", d.description))
                        }
                        override fun onSetFailure(e: String?) { d("setLocal failed $e") }
                    }, d)
                }
            }, MediaConstraints())
        }
    }

    private open class Sdp : SdpObserver {
        override fun onCreateSuccess(d: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(e: String?) { Log.w(TAG, "sdp create: $e") }
        override fun onSetFailure(e: String?) { Log.w(TAG, "sdp set: $e") }
    }

    private fun setOpen(v: Boolean) {
        if (open == v) return
        open = v
        onState(v)
    }

    private fun attach(ch: DataChannel) {
        dc = ch
        ch.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previous: Long) {}
            override fun onStateChange() {
                d("channel " + ch.state().name.lowercase())
                setOpen(ch.state() == DataChannel.State.OPEN)
            }
            override fun onMessage(b: DataChannel.Buffer) {
                val bytes = ByteArray(b.data.remaining()).also { b.data.get(it) }
                runCatching { receive(JSONObject(String(bytes, Charsets.UTF_8))) }.onFailure { Log.w(TAG, "bad message", it) }
            }
        })
    }

    private fun receive(m: JSONObject) {
        when (m.optString("t")) {
            "clip" -> {
                val n = m.optInt("n").coerceIn(1, 64)
                val parts = clips.getOrPut(m.optString("id")) { arrayOfNulls(n) }
                val i = m.optInt("i")
                if (i in parts.indices) parts[i] = Base64.decode(m.optString("d"), Base64.NO_WRAP)
                if (clips.size > 8) clips.keys.firstOrNull()?.let { clips.remove(it) }
            }
            "line" -> {
                val clip = m.optString("clip").ifBlank { null }?.let { id ->
                    clips.remove(id)?.takeIf { p -> p.all { it != null } }?.let { p ->
                        val out = java.io.ByteArrayOutputStream(); p.forEach { out.write(it!!) }; out.toByteArray()
                    }
                }
                onLine(m, clip)
            }
            else -> onPacket(m)
        }
    }

    /** 對方傳來的信令。 */
    fun onSignal(s: JSONObject) {
        val p = pc ?: return
        when (s.optString("type")) {
            "offer" -> if (!offerer) {
                d("offer received")
                p.setRemoteDescription(object : Sdp() {
                    override fun onSetFailure(e: String?) { d("setRemote failed $e") }
                    override fun onSetSuccess() {
                        drainCandidates()
                        if (videoChat) p.transceivers.forEach {
                            it.direction = RtpTransceiver.RtpTransceiverDirection.SEND_RECV
                        }
                        p.createAnswer(object : Sdp() {
                            override fun onCreateSuccess(d: SessionDescription) {
                                p.setLocalDescription(object : Sdp() {
                                    override fun onSetSuccess() {
                                        d("answer sent")
                                        sendSig(JSONObject().put("type", "answer").put("sdp", d.description))
                                    }
                                }, d)
                            }
                        }, MediaConstraints())
                    }
                }, SessionDescription(SessionDescription.Type.OFFER, s.optString("sdp")))
            }
            "answer" -> if (offerer) p.setRemoteDescription(object : Sdp() {
                init { d("answer received") }
                override fun onSetFailure(e: String?) { d("setRemote failed $e") }
                override fun onSetSuccess() { drainCandidates() }
            }, SessionDescription(SessionDescription.Type.ANSWER, s.optString("sdp")))
            "cand" -> {
                val c = IceCandidate(s.optString("mid"), s.optInt("idx"), s.optString("c"))
                // 鎖只保護清單：addIceCandidate 會等 WebRTC 的 signaling 執行緒，拿著鎖去等會跟
                // onSetSuccess（在 signaling 執行緒上要同一把鎖）互等 → 主執行緒卡死（Fold5 視訊 ANR）。
                val now = synchronized(pendingCandidates) {
                    d("remote cand " + DirectDiag.candidate(c.sdp) + if (remoteSet) "" else " (queued)")
                    if (!remoteSet) pendingCandidates += c
                    remoteSet
                }
                if (now) p.addIceCandidate(c)
            }
        }
    }

    /** 遠端描述設好了：之後的候選直接加；先到的排隊候選在鎖外面加（理由見上）。 */
    private fun drainCandidates() {
        val queued = synchronized(pendingCandidates) {
            remoteSet = true
            pendingCandidates.toList().also { pendingCandidates.clear() }
        }
        queued.forEach { pc?.addIceCandidate(it) }
    }

    private fun sendText(o: JSONObject): Boolean {
        val ch = dc ?: return false
        if (!open) return false
        return runCatching { ch.send(DataChannel.Buffer(ByteBuffer.wrap(o.toString().toByteArray(Charsets.UTF_8)), false)) }.getOrDefault(false)
    }

    fun sendPacket(packet: JSONObject): Boolean = sendPacketText(packet.toString())

    /** 送已經編好的 JSON 字串（聊天直連的 talkcore 封包）。 */
    fun sendPacketText(text: String): Boolean {
        val ch = dc ?: return false
        if (!open || ch.bufferedAmount() >= 512_000) return false
        return runCatching { ch.send(DataChannel.Buffer(ByteBuffer.wrap(text.toByteArray(Charsets.UTF_8)), false)) }.getOrDefault(false)
    }

    internal fun setVideoMedia(audio: org.webrtc.AudioTrack?, video: org.webrtc.VideoTrack?) {
        if (!videoChat || closed) return
        videoAuthorized = audio != null || video != null
        runCatching { pc?.setAudioRecording(videoAuthorized); pc?.setAudioPlayout(videoAuthorized) }
        if (videoAuthorized != lastVideoLogged) { lastVideoLogged = videoAuthorized; d("video media " + if (videoAuthorized) "on" else "off") }
        pc?.transceivers?.forEach { item ->
            item.receiver.track()?.setEnabled(videoAuthorized)
            val track = if (item.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO) video else audio
            item.sender.setTrack(track, false)
        }
    }

    /** 送一句（定稿的話可以帶原聲片段）。送不出去回 false（呼叫的人改走主機）。 */
    fun sendLine(line: String, text: String, lang: String, final: Boolean, clip: ByteArray? = null): Boolean {
        if (!open) return false
        var clipId: String? = null
        if (clip != null && clip.isNotEmpty()) {
            clipId = "c$line"
            val n = (clip.size + CHUNK - 1) / CHUNK
            for (i in 0 until n) {
                val part = clip.copyOfRange(i * CHUNK, minOf(clip.size, (i + 1) * CHUNK))
                if (!sendText(JSONObject().put("t", "clip").put("id", clipId).put("i", i).put("n", n)
                        .put("d", Base64.encodeToString(part, Base64.NO_WRAP)))) return false
            }
        }
        return sendText(JSONObject().put("t", "line").put("line", line).put("text", text).put("lang", lang).put("final", final)
            .apply { clipId?.let { put("clip", it) } })
    }

    fun close() {
        if (closed) return
        closed = true
        open = false
        runCatching { dc?.unregisterObserver(); dc?.close() }
        runCatching { pc?.close() }
        dc = null; pc = null
    }
}
