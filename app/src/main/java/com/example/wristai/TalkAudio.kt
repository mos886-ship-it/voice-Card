package com.example.wristai

import android.os.Build
import android.media.audiofx.NoiseSuppressor
import android.media.audiofx.AcousticEchoCanceler
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.util.Log
import com.example.voiceai.shared.AudioSpec
import com.example.voiceai.shared.WavFile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * 遠距對話的聲音：
 * - [Route]：通話中手機切成「通話」音訊模式（回音消除才有效），沒戴耳機就用喇叭，戴了（有線、藍牙、車上）就走耳機。
 * - [Mic]：自己開麥克風（通話用的收音＋回音消除＋降噪），同一份聲音一邊餵手機辨識（[LiveCaptions.feed]，Android 13+），
 *   一邊留最近 60 秒，說完一句就剪出那句的原聲（[clip]）。
 *   **雙方可以同時說話**：播對方的聲音時麥克風照樣聽（靠回音消除；漏網的回音由 [RemoteTalk] 比對文字丟掉）。
 *   只有手機沒有回音消除、又沒戴耳機時，才退回舊做法：播放時送靜音給辨識。
 * - [Player]：對方的一句：先播原聲片段，再唸翻譯（照順序排隊，走通話聲道）。我在說話時原聲片段降低音量；
 *   排著的超過 2 句就不播原聲、只唸翻譯，才跟得上。
 */
object TalkAudio {
    private const val TAG = "TalkAudio"
    private const val RATE = AudioSpec.SAMPLE_RATE
    private const val KEEP_SECONDS = 60
    /** 麥克風音量超過這個（16-bit RMS）算我在說話（回音消除後的殘響通常低很多）。 */
    private const val VOICE_RMS = 1800.0

    // ---------- 通話的音訊模式、喇叭／耳機 ----------
    object Route {
        private var app: Context? = null
        internal val context: Context? get() = app
        @Volatile var active = false
            private set

        private fun am(c: Context) = c.getSystemService(AudioManager::class.java)

        /** 有戴耳機（有線、USB、藍牙、車上）：不會有喇叭回音。 */
        fun headset(c: Context?): Boolean {
            val a = (c ?: app)?.let { am(it) } ?: return false
            return a.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                it.type in setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
        }

        /** 別的 App（例如一般電話打進來）暫時拿走聲音：這時不播對方的聲音，等還回來再播。 */
        @Volatile var focusLost = false
            private set
        /** 系統把通話保留了（一般電話打進來）：不播、不收音。 */
        @Volatile var held = false
        private var focusReq: android.media.AudioFocusRequest? = null
        /** 整通電話都在「播」的無聲音軌：Android 才不會在按鍵之間（沒錄音也沒播放）把通話模式改回一般。 */
        private var keepAlive: android.media.AudioTrack? = null

        /** 通話開始：要音訊焦點（別的 App 的音樂暫停）、通話模式＋選喇叭或耳機、無聲音軌撐住通話模式。 */
        fun begin(c: Context) {
            app = c.applicationContext
            active = true
            requestFocus(c.applicationContext)
            apply()
            startKeepAlive()
            AudioRoutes.listeners += reroute
            AudioRoutes.sceneChanged()
        }

        /** 聲音裝置面板換了裝置、或耳機插拔：重新設通話裝置，麥克風也重新指定。 */
        private val reroute: () -> Unit = { apply(force = true); Mic.reroute() }

        private val voiceAttrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

        private fun requestFocus(ctx: Context) {
            if (Build.VERSION.SDK_INT < 26 || focusReq != null) return
            runCatching {
                val req = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(voiceAttrs)
                    .setOnAudioFocusChangeListener { change ->
                        focusLost = change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                        if (focusLost) { runCatching { Player.pauseNow() } } else apply()
                        Log.i(TAG, "audio focus $change")
                    }.build()
                focusReq = req
                Log.i(TAG, "audio focus request: ${am(ctx).requestAudioFocus(req)}")
            }.onFailure { Log.w(TAG, "focus: ${it.message}") }
        }

        /** 0.5 秒的無聲片段一直循環播（通話聲道），整通電話都在：通話模式不會掉。 */
        private fun startKeepAlive() {
            if (keepAlive != null) return
            runCatching {
                val frames = RATE / 2
                val t = android.media.AudioTrack.Builder().setAudioAttributes(voiceAttrs)
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(android.media.AudioTrack.MODE_STATIC).setBufferSizeInBytes(frames * 2).build()
                t.write(ShortArray(frames), 0, frames)
                t.setLoopPoints(0, frames, -1)
                t.play()
                keepAlive = t
            }.onFailure { Log.w(TAG, "keepAlive: ${it.message}") }
        }

        /**
         * 確認還在通話模式（開麥克風、要播放時叫）：Android 會在通話模式的 App 幾秒沒錄音也沒播放時，自己把模式改回一般。
         */
        fun apply(force: Boolean = false) {
            if (!active) return
            val ctx = app ?: return
            runCatching {
                val a = am(ctx)
                if (a.mode == AudioManager.MODE_IN_COMMUNICATION && !force) return
                a.mode = AudioManager.MODE_IN_COMMUNICATION
                // 聲音裝置面板選的（喇叭、聽筒、耳機）；找不到才用下面的自動
                val picked = AudioRoutes.callDevice(ctx)
                if (picked != null && Build.VERSION.SDK_INT >= 31) { a.setCommunicationDevice(picked); return }
                if (Build.VERSION.SDK_INT >= 31) {
                    val devs = a.availableCommunicationDevices
                    val head = devs.firstOrNull { it.type in setOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET,
                        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET) }
                    (head ?: devs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER })?.let { a.setCommunicationDevice(it) }
                } else {
                    @Suppress("DEPRECATION") run { a.isSpeakerphoneOn = !headset(ctx) }
                }
            }.onFailure { Log.w(TAG, "route apply: ${it.message}") }
        }

        /** 通話結束：停無聲音軌、還音訊焦點、回到一般模式。 */
        fun end() {
            if (!active) return
            active = false
            AudioRoutes.listeners -= reroute
            AudioRoutes.sceneChanged()
            runCatching { keepAlive?.stop(); keepAlive?.release() }; keepAlive = null
            focusLost = false; held = false
            val ctx = app ?: return
            if (Build.VERSION.SDK_INT >= 26) focusReq?.let { r -> runCatching { am(ctx).abandonAudioFocusRequest(r) } }
            focusReq = null
            runCatching {
                val a = am(ctx)
                if (Build.VERSION.SDK_INT >= 31) a.clearCommunicationDevice()
                else @Suppress("DEPRECATION") run { a.isSpeakerphoneOn = false }
                a.mode = AudioManager.MODE_NORMAL
            }.onFailure { Log.w(TAG, "route end: ${it.message}") }
        }
    }

    // ---------- 麥克風 ----------
    object Mic {
        @Volatile
        private var record: AudioRecord? = null
        private var micLease: MicrophoneControl.Lease? = null
        private var thread: Thread? = null
        private val ring = ShortArray(RATE * KEEP_SECONDS)
        /** 從開始收音到現在的總樣本數（剪片段用的時間軸）。 */
        @Volatile var samples = 0L
            private set
        @Volatile var running = false
            private set
        /** 回音消除有開成功（有的話播放時不用把麥克風靜音）。 */
        @Volatile var echoCancel = false
            private set
        private var aec: AcousticEchoCanceler? = null
        private var ns: NoiseSuppressor? = null
        /** 最近一次聽到我在說話（音量夠大）的時間；播放時用來降低對方原聲的音量。 */
        @Volatile private var lastVoiceAt = 0L
        val talking get() = System.currentTimeMillis() - lastVoiceAt < 700
        /** 麥克風音量 0～1（-60 dBFS → 0、0 dBFS → 1），畫面的音量條用；約每 50 毫秒更新。 */
        private val _level = kotlinx.coroutines.flow.MutableStateFlow(0f)
        val level: kotlinx.coroutines.flow.StateFlow<Float> = _level
        @Volatile private var levelAt = 0L

        @SuppressLint("MissingPermission")
        @Synchronized
        fun start(): Boolean {
            if (running) return true
            val lease = MicrophoneControl.app.acquire(MicrophoneControl.Owner.REMOTE_TALK) ?: return false
            Route.apply()
            val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val r = runCatching {
                AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(min * 2, 8192))
            }.getOrNull()
            if (r == null || r.state != AudioRecord.STATE_INITIALIZED) {
                r?.release()
                MicrophoneControl.app.release(lease)
                return false
            }
            micLease = lease
            record = r
            Route.context?.let { c -> runCatching { r.setPreferredDevice(AudioRoutes.callInput(c)) } }
            // 回音消除、降噪（大部分手機在 VOICE_COMMUNICATION 本來就有，明確打開比較保險）
            echoCancel = runCatching {
                if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(r.audioSessionId)?.also { it.enabled = true; aec = it }?.enabled == true else false
            }.getOrDefault(false)
            runCatching { if (NoiseSuppressor.isAvailable()) ns = NoiseSuppressor.create(r.audioSessionId)?.also { it.enabled = true } }
            Log.i(TAG, "mic start: echoCancel=$echoCancel")
            samples = 0L
            running = true
            if (runCatching { r.startRecording() }.isFailure) {
                stop()
                return false
            }
            thread = Thread {
                val buf = ShortArray(1024)
                val bytes = ByteArray(2048)
                val silence = ByteArray(2048)
                var reportAt = android.os.SystemClock.elapsedRealtime()
                var lastReadAt = reportAt
                var captured = 0
                var captionMuted = 0
                var playback = 0
                var voiced = 0
                var maxReadGap = 0L
                while (record === r && running) {
                    val n = r.read(buf, 0, buf.size)
                    if (n < 0) {
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            if (record === r) {
                                stop()
                                LiveCaptions.captureFailed(LiveCaptions.Input.REMOTE_TALK, n)
                            }
                        }
                        break
                    }
                    if (n == 0) continue
                    if (record !== r) break
                    synchronized(ring) {
                        for (i in 0 until n) ring[((samples + i) % ring.size).toInt()] = buf[i]
                        samples += n
                    }
                    var sum = 0.0
                    for (i in 0 until n) {
                        val v = buf[i].toInt()
                        sum += v.toDouble() * v
                        bytes[2 * i] = (v and 0xff).toByte(); bytes[2 * i + 1] = (v shr 8).toByte()
                    }
                    val rms = kotlin.math.sqrt(sum / n)
                    if (rms > VOICE_RMS) lastVoiceAt = System.currentTimeMillis()
                    val now = System.currentTimeMillis()
                    if (now - levelAt >= 50) {
                        levelAt = now
                        val db = 20 * kotlin.math.log10(maxOf(rms, 1.0) / 32768.0)
                        _level.value = ((db + 60) / 60).toFloat().coerceIn(0f, 1f)
                    }
                    // 雙方可以同時說話：有回音消除或戴耳機就一直聽；兩個都沒有才在播放時送靜音（不然會把對方的話當成自己說的）
                    val gate = Player.busy && !echoCancel && !Route.headset(null)
                    if (BuildConfig.DEBUG) {
                        val readAt = android.os.SystemClock.elapsedRealtime()
                        maxReadGap = maxOf(maxReadGap, readAt - lastReadAt)
                        lastReadAt = readAt
                        captured += n
                        if (rms > VOICE_RMS) voiced += n
                        if (Player.busy) playback += n
                        if (gate) captionMuted += n
                        if (readAt - reportAt >= 2_000) {
                            Log.d(TAG, "call capture elapsedMs=${readAt - reportAt} samples=$captured " +
                                "voiced=$voiced playback=$playback captionMuted=$captionMuted maxReadGapMs=$maxReadGap")
                            reportAt = readAt
                            captured = 0; voiced = 0; playback = 0; captionMuted = 0; maxReadGap = 0
                        }
                    }
                    if (!LiveCaptions.debugFeeding) {
                        LiveCaptions.feed(if (gate) silence else bytes, n * 2, LiveCaptions.Input.REMOTE_TALK)
                    }
                }
            }.apply { isDaemon = true; name = "talk-mic"; start() }
            return true
        }

        /** 換了麥克風（收音麥克風＋手機喇叭這種非藍牙的組合）：錄音指定到選的那支。 */
        fun reroute() {
            val r = record ?: return
            val c = Route.context ?: return
            runCatching { r.setPreferredDevice(AudioRoutes.callInput(c)) }
        }

        @Synchronized
        fun stop() {
            running = false
            runCatching { record?.stop() }
            runCatching { aec?.release() }; aec = null
            runCatching { ns?.release() }; ns = null
            echoCancel = false
            _level.value = 0f
            runCatching { record?.release() }
            if (BuildConfig.DEBUG && record != null) Log.d(TAG, "call capture stopped samples=$samples")
            record = null
            thread = null
            MicrophoneControl.app.release(micLease); micLease = null
        }

        /** 剪一段 [from, to)（樣本位置）存成 m4a；太短（< 0.4 秒）或已經不在緩衝裡 → null。 */
        fun clip(c: Context, from: Long, to: Long, out: File): File? {
            val start = maxOf(from, samples - ring.size + 1, 0L)
            val end = minOf(to, samples)
            if (end - start < RATE * 4 / 10) return null
            val pcm = ShortArray((end - start).toInt())
            synchronized(ring) { for (i in pcm.indices) pcm[i] = ring[((start + i) % ring.size).toInt()] }
            val wav = File(c.cacheDir, "talk_${System.nanoTime()}.wav")
            return try {
                FileOutputStream(wav).buffered().use { o ->
                    WavFile.writePlaceholderHeader(o)
                    val b = ByteArray(pcm.size * 2)
                    for (i in pcm.indices) { b[2 * i] = (pcm[i].toInt() and 0xff).toByte(); b[2 * i + 1] = (pcm[i].toInt() shr 8).toByte() }
                    o.write(b)
                }
                WavFile.finalizeHeader(wav)
                out.parentFile?.mkdirs()
                VoiceRecorderExporter.encodeM4a(wav, out, outRate = RATE, bitRate = 32_000)
                out.takeIf { it.exists() && it.length() > 0 }
            } catch (e: Exception) {
                Log.w(TAG, "clip failed", e); null
            } finally { wav.delete() }
        }
    }

    // ---------- 播放：原聲 → 翻譯 ----------
    object Player {
        private data class Item(val audio: File?, val text: String?, val lang: String)
        private val queue = Channel<Item>(Channel.UNLIMITED)
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        /** 正在播或還有排著的（麥克風這時送靜音給辨識）。 */
        val busy get() = pending.get() > 0
        private val pending = java.util.concurrent.atomic.AtomicInteger(0)
        private var started = false
        private var current: MediaPlayer? = null

        fun enqueue(c: Context, audio: File?, text: String?, lang: String) {
            ensure(c.applicationContext)
            pending.incrementAndGet()
            queue.trySend(Item(audio, text, lang))
        }

        /** 音訊焦點被拿走：停掉正在播的（這句不重播）。 */
        fun pauseNow() {
            runCatching { current?.stop() }
            Speaker.stop()
        }

        fun stopAll() {
            while (queue.tryReceive().isSuccess) pending.decrementAndGet()
            runCatching { current?.stop() }
            Speaker.stop()
        }

        private fun ensure(c: Context) {
            if (started) return
            started = true
            scope.launch {
                for (item in queue) {
                    // 一般電話打進來之類（音訊焦點被拿走）：先不播，還回來再播
                    while ((Route.focusLost || Route.held) && Route.active) delay(200)
                    Route.apply()
                    // 排著的超過 2 句（對方連續說、我們也在說）：不播原聲、只唸翻譯，才跟得上
                    val audio = item.audio?.takeIf { it.exists() }
                    if (pending.get() <= 3) audio?.let { play(it) }
                    else if (BuildConfig.DEBUG && audio != null) Log.d(TAG, "call playback skipped original: backlog")
                    item.text?.takeIf { it.isNotBlank() }?.let { t ->
                        // 通話中走通話聲道（回音消除才消得掉）
                        if (Speaker.speak(c, t, item.lang, usage = if (Route.active) AudioAttributes.USAGE_VOICE_COMMUNICATION else null)) {
                            delay(300)
                            while (Speaker.speaking) delay(150)
                        }
                    }
                    delay(200)
                    pending.updateAndGet { maxOf(0, it - 1) }
                }
            }
        }

        private suspend fun play(f: File) {
            val done = CompletableDeferred<Unit>()
            val mp = withContext(Dispatchers.Main) {
                runCatching {
                    MediaPlayer().apply {
                        setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        setDataSource(f.absolutePath)
                        setOnCompletionListener { done.complete(Unit) }
                        setOnErrorListener { _, _, _ -> done.complete(Unit); true }
                        prepare()
                        start()
                    }
                }.getOrNull()
            } ?: return
            current = mp
            if (BuildConfig.DEBUG) Log.d(TAG, "call playback started")
            // 我在說話時把對方的原聲轉小聲（字還在畫面上）
            kotlinx.coroutines.withTimeoutOrNull(40_000) {
                var ducked = false
                while (!done.isCompleted) {
                    val want = Mic.talking
                    if (want != ducked) { ducked = want; runCatching { if (want) mp.setVolume(0.3f, 0.3f) else mp.setVolume(1f, 1f) } }
                    delay(120)
                }
            }
            runCatching { mp.release() }
            if (BuildConfig.DEBUG) Log.d(TAG, "call playback ended callback=${done.isCompleted}")
            current = null
        }
    }
}
