package com.example.wristai

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.voiceai.shared.AudioSpec
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.AudioChoice
import com.example.voiceai.talkcore.AudioDev
import com.example.voiceai.talkcore.AudioKind
import com.example.voiceai.talkcore.AudioPick
import com.example.voiceai.talkcore.AudioReaction
import com.example.voiceai.talkcore.AudioRoute
import com.example.voiceai.talkcore.AudioScene
import com.example.voiceai.talkcore.TalkText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 收音、聲音用哪個裝置（Android 這邊）：列出現在連著的裝置、記住使用者點的、真的去切換。
 * 要用哪一個的判斷在 talkcore（[AudioRoute]），iOS 用同一套。
 *
 * - 錄音、只翻譯：AudioRecord 指定裝置；藍牙麥克風要走通話通道（setCommunicationDevice），聲音也跟著到那副耳機。
 * - 通話：通話裝置（[TalkAudio.Route]）照選的設。
 * - 朗讀：選了聲音裝置（或接著 USB 音訊，常會把聲音搶走）就先轉成音檔，再指定裝置播（[Speaker]）。
 * 用到一半換裝置：[select] 之後呼叫各功能登記的 [listeners]，各自重新套用。
 */
object AudioRoutes {
    private const val TAG = "AudioRoutes"
    private const val PREFS = "wristai_settings"
    private const val K_IN = "audio_in"
    private const val K_OUT = "audio_out"
    private const val K_MIGRATED = "audio_route_migrated"

    val text = TalkText { key, args -> key.trf(*args) }

    data class State(
        val scene: AudioScene = AudioScene.READ,
        val choice: AudioChoice = AudioChoice(null, null),
        val inputs: List<AudioDev> = emptyList(),
        val outputs: List<AudioDev> = emptyList(),
        /** 一次性的提示（已切到…、選的沒連著…）。 */
        val notice: String? = null,
        /** 剛連上、要問「改用…嗎？」的麥克風。 */
        val ask: AudioDev? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var app: Context? = null
    private var lastNoticeKey: String? = null

    /** 換了裝置要重新套用的功能（錄音、通話、翻譯的收音、朗讀）。 */
    val listeners = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()

    // ---------- 選擇（存在手機裡） ----------
    fun pick(c: Context): AudioPick {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.getBoolean(K_MIGRATED, false)) {
            // 舊版設定「車上／藍牙」→ 任何藍牙麥克風
            val e = p.edit().putBoolean(K_MIGRATED, true)
            if (p.getString("mic_source", null) == "car") e.putString(K_IN, AudioRoute.ANY_BLUETOOTH)
            e.apply()
            return AudioPick(if (p.getString("mic_source", null) == "car") AudioRoute.ANY_BLUETOOTH else null, null)
        }
        return AudioPick(p.getString(K_IN, null), p.getString(K_OUT, null))
    }

    private fun save(c: Context, pick: AudioPick) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(K_IN, pick.input).putString(K_OUT, pick.output).apply()
    }

    /** 使用者在面板點了裝置（[dev] = null → 那一邊改回自動）。 */
    fun select(c: Context, isInput: Boolean, dev: AudioDev?) {
        val scene = activeScene()
        save(c, AudioRoute.select(scene, pick(c), isInput, dev))
        _state.value = _state.value.copy(ask = null)
        refresh(c, announce = false)
        notifyListeners()
        if (isInput) LiveCaptions.micPickChanged(c)
    }

    fun dismissAsk() { _state.value = _state.value.copy(ask = null) }
    fun clearNotice() { _state.value = _state.value.copy(notice = null) }

    // ---------- 裝置清單 ----------
    class Snapshot(val inputs: List<AudioDev>, val outputs: List<AudioDev>,
                   val infoIn: Map<String, AudioDeviceInfo>, val infoOut: Map<String, AudioDeviceInfo>)

    private fun kindOf(type: Int): AudioKind? = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_MIC, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioKind.PHONE
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> AudioKind.EARPIECE
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_LINE_ANALOG -> AudioKind.WIRED
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> AudioKind.USB
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> AudioKind.BLUETOOTH
        AudioDeviceInfo.TYPE_HEARING_AID -> AudioKind.HEARING_AID
        else -> if (Build.VERSION.SDK_INT >= 31 && (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
            AudioKind.BLUETOOTH else null
    }

    private fun devName(d: AudioDeviceInfo, kind: AudioKind): String =
        if (kind == AudioKind.PHONE || kind == AudioKind.EARPIECE) "" else d.productName?.toString().orEmpty().trim()
            .let { if (it == Build.MODEL) "" else it }

    /** 輸出的偏好：同一副藍牙耳機有 A2DP 和 SCO 兩個，播放用 A2DP（音質好）；通話用 SCO。 */
    private fun outRank(type: Int): Int = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> 0
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> 0
        else -> 1
    }

    fun snapshot(c: Context): Snapshot {
        val am = c.getSystemService(AudioManager::class.java)
        val ins = linkedMapOf<String, AudioDeviceInfo>()
        val outs = linkedMapOf<String, AudioDeviceInfo>()
        val inDevs = mutableListOf<AudioDev>(); val outDevs = mutableListOf<AudioDev>()
        am?.getDevices(AudioManager.GET_DEVICES_INPUTS)?.forEach { d ->
            val k = kindOf(d.type) ?: return@forEach
            if (k == AudioKind.BLUETOOTH && d.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return@forEach
            val dev = AudioDev(k, devName(d, k))
            if (dev.key !in ins) { ins[dev.key] = d; inDevs += dev }
        }
        am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.sortedBy { outRank(it.type) }?.forEach { d ->
            val k = kindOf(d.type) ?: return@forEach
            val dev = AudioDev(k, devName(d, k))
            if (dev.key !in outs) { outs[dev.key] = d; outDevs += dev }
        }
        watchName?.let { inDevs += AudioDev(AudioKind.WATCH, it) }
        return Snapshot(inDevs, outDevs, ins, outs)
    }

    /** 現在在用聲音的是哪個功能（面板要照它的規則）。 */
    fun activeScene(): AudioScene = when {
        TalkAudio.Route.active -> AudioScene.CALL
        PhoneRecorder.active.value != null -> AudioScene.RECORD
        LiveCaptions.state.value.running -> AudioScene.TRANSLATE
        else -> AudioScene.READ
    }

    fun choose(c: Context, scene: AudioScene = activeScene()): Pair<AudioChoice, Snapshot> {
        val s = snapshot(c)
        return AudioRoute.choose(scene, s.inputs, s.outputs, pick(c)) to s
    }

    // ---------- 手錶（收音的一個選項：錄音改由手錶錄） ----------
    @Volatile private var watchName: String? = null

    private fun watchListen(ctx: Context) {
        val cap = com.google.android.gms.wearable.Wearable.getCapabilityClient(ctx)
        fun set(nodes: Set<com.google.android.gms.wearable.Node>) {
            val name = nodes.firstOrNull()?.displayName?.ifBlank { null } ?: nodes.firstOrNull()?.let { "" }
            if (name != watchName) { watchName = name; Handler(Looper.getMainLooper()).post { refresh(ctx) } }
        }
        runCatching {
            cap.getCapability(com.example.voiceai.shared.WristAiProtocol.CAPABILITY_WATCH,
                com.google.android.gms.wearable.CapabilityClient.FILTER_REACHABLE).addOnSuccessListener { set(it.nodes) }
            cap.addListener({ info -> set(info.nodes) }, com.example.voiceai.shared.WristAiProtocol.CAPABILITY_WATCH)
        }.onFailure { Log.w(TAG, "watch capability: ${it.message}") }
    }

    /** 請手錶開始錄音（手錶會跳通知，點一下才開始）。回 false = 沒連著手錶。 */
    fun startOnWatch(c: Context, food: Boolean): Boolean {
        if (watchName == null) return false
        val ctx = c.applicationContext
        val cmd = if (food) com.example.voiceai.shared.WristAiProtocol.CMD_START_FOOD else com.example.voiceai.shared.WristAiProtocol.CMD_START
        val cap = com.google.android.gms.wearable.Wearable.getCapabilityClient(ctx)
        cap.getCapability(com.example.voiceai.shared.WristAiProtocol.CAPABILITY_WATCH,
            com.google.android.gms.wearable.CapabilityClient.FILTER_REACHABLE).addOnSuccessListener { info ->
            for (n in info.nodes) com.google.android.gms.wearable.Wearable.getMessageClient(ctx)
                .sendMessage(n.id, com.example.voiceai.shared.WristAiProtocol.PATH_WATCH_REC_CMD, cmd.toByteArray())
        }.addOnFailureListener { Log.w(TAG, "start on watch: ${it.message}") }
        return true
    }

    // ---------- 裝置插拔 ----------
    fun init(c: Context) {
        if (app != null) return
        val ctx = c.applicationContext
        app = ctx
        watchListen(ctx)
        val am = ctx.getSystemService(AudioManager::class.java) ?: return
        am.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = changed(ctx, added.toList())
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = changed(ctx, emptyList())
        }, Handler(Looper.getMainLooper()))
        refresh(ctx, announce = false)
    }

    private fun changed(c: Context, added: List<AudioDeviceInfo>) {
        val before = _state.value
        refresh(c, announce = true)
        val after = _state.value
        if (before.inputs.isNotEmpty() || before.outputs.isNotEmpty()) {
            val scene = after.scene
            if (scene != AudioScene.READ) {
                val newIn = after.inputs.filter { d -> before.inputs.none { it.key == d.key } }
                val newOut = after.outputs.filter { d -> before.outputs.none { it.key == d.key } }
                var notice: String? = after.notice
                var ask: AudioDev? = after.ask
                for (d in newIn) when (AudioRoute.reactToNew(scene, d, true, before.choice, after.choice)) {
                    AudioReaction.SWITCHED -> notice = "收音已切換至 {0}".trf(AudioRoute.label(d, true, text))
                    AudioReaction.ASK -> ask = d
                    AudioReaction.NONE -> {}
                }
                for (d in newOut) if (AudioRoute.reactToNew(scene, d, false, before.choice, after.choice) == AudioReaction.SWITCHED)
                    notice = "聲音已切換至 {0}".trf(AudioRoute.label(d, false, text))
                _state.value = after.copy(notice = notice, ask = ask?.takeIf { a -> after.inputs.any { it.key == a.key } })
            }
        }
        if (before.choice != _state.value.choice) notifyListeners()
        if (added.isNotEmpty() || before.choice != _state.value.choice) Log.i(TAG, "devices changed: ${_state.value.choice}")
    }

    /** 重新看一次（開面板、開始錄音或翻譯時也叫）。 */
    fun refresh(context: Context? = app, announce: Boolean = false) {
        val c = context ?: return
        val scene = activeScene()
        val (choice, snap) = choose(c, scene)
        val outs = AudioRoute.outputsFor(scene, snap.outputs, snap.inputs)
        val ins = AudioRoute.inputsFor(scene, snap.inputs)
        var notice = _state.value.notice
        if (announce || scene != _state.value.scene) {
            val note = AudioRoute.fallbackNote(choice, text)
            val key = note?.let { it + scene }
            if (note != null && key != lastNoticeKey) notice = note
            lastNoticeKey = key
        }
        _state.value = _state.value.copy(scene = scene, choice = choice, inputs = ins, outputs = outs, notice = notice)
    }

    private fun notifyListeners() {
        for (l in listeners) runCatching { l() }.onFailure { Log.w(TAG, "listener", it) }
    }

    /** 錄音、通話、翻譯開始或結束時呼叫：面板換成那個功能的規則。 */
    fun sceneChanged() { app?.let { refresh(it, announce = true) } }

    // ---------- 收音 ----------
    @Volatile private var commRouted = false

    /** 這個選擇要用的錄音來源：藍牙麥克風走通話來源。 */
    fun audioSource(choice: AudioChoice): Int =
        if (choice.btCall) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.MIC

    /** 把錄音接到選的麥克風（開始時、用到一半換裝置時都叫）。回傳這次的選擇。 */
    fun routeInput(c: Context, record: AudioRecord, scene: AudioScene): AudioChoice {
        val (choice, snap) = choose(c, scene)
        val am = c.getSystemService(AudioManager::class.java)
        runCatching {
            if (choice.btCall && am != null) {
                if (Build.VERSION.SDK_INT >= 31) {
                    val name = choice.input?.name.orEmpty()
                    val list = am.availableCommunicationDevices.filter { kindOf(it.type) == AudioKind.BLUETOOTH }
                    (list.firstOrNull { it.productName?.toString()?.trim() == name } ?: list.firstOrNull())
                        ?.let { am.setCommunicationDevice(it) }
                } else {
                    @Suppress("DEPRECATION") am.startBluetoothSco()
                    @Suppress("DEPRECATION") run { am.isBluetoothScoOn = true }
                }
                commRouted = true
            } else if (commRouted) releaseInput(c)
            record.setPreferredDevice(choice.input?.let { snap.infoIn[it.key] })
        }.onFailure { Log.w(TAG, "route input failed", it) }
        return choice
    }

    /** 錄音結束：藍牙通話通道還原（音樂恢復）。 */
    fun releaseInput(c: Context) {
        if (!commRouted) return
        commRouted = false
        val am = c.getSystemService(AudioManager::class.java) ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
            else { @Suppress("DEPRECATION") am.stopBluetoothSco(); @Suppress("DEPRECATION") run { am.isBluetoothScoOn = false } }
        }
    }

    /** 只翻譯（沒錄音）時要不要自己開麥克風餵給辨識器：使用者指定了麥克風才需要（辨識器自己開只會用系統預設）。 */
    fun wantsOwnMic(c: Context): Boolean = pick(c).input.let { it != null && !it.startsWith("watch:") }

    /** 只翻譯時自己開的麥克風：照選的裝置收音，一段一段交給 [onPcm]。 */
    class InputFeed(private val c: Context, private val onPcm: (ByteArray, Int) -> Unit) {
        @Volatile private var record: AudioRecord? = null
        private var thread: Thread? = null
        private val listener: () -> Unit = { record?.let { routeInput(c, it, AudioScene.TRANSLATE) } }

        @SuppressLint("MissingPermission")
        fun start(): Boolean {
            val (choice, _) = choose(c, AudioScene.TRANSLATE)
            val min = AudioRecord.getMinBufferSize(AudioSpec.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val r = runCatching {
                AudioRecord(audioSource(choice), AudioSpec.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(min * 2, 8192))
            }.getOrNull()
            if (r == null || r.state != AudioRecord.STATE_INITIALIZED) { r?.release(); return false }
            routeInput(c, r, AudioScene.TRANSLATE)
            if (runCatching { r.startRecording() }.isFailure) { r.release(); releaseInput(c); return false }
            record = r
            listeners += listener
            thread = Thread({
                val buf = ByteArray(4096)
                while (record === r && r.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    val n = r.read(buf, 0, buf.size)
                    if (n < 0) break
                    if (n > 0) onPcm(buf, n)
                }
            }, "translate-mic").apply { isDaemon = true; start() }
            return true
        }

        fun stop() {
            listeners -= listener
            val r = record ?: return
            record = null
            runCatching { r.stop() }
            thread?.join(500); thread = null
            r.release()
            releaseInput(c)
        }
    }

    // ---------- 聲音 ----------
    /**
     * 朗讀要不要指定裝置播：使用者選了聲音裝置，或接著 USB 音訊（收音麥克風的接收器常會把聲音搶走）。
     * 回 null = 照系統預設（文字轉語音直接念）。
     */
    fun speakDevice(c: Context): AudioDeviceInfo? {
        val scene = activeScene().let { if (it == AudioScene.CALL) return null else it }
        val (choice, snap) = choose(c, scene)
        if (choice.btCall) return null   // 藍牙通話通道：聲音本來就在那副耳機
        val usbPresent = snap.outputs.any { it.kind == AudioKind.USB }
        if (pick(c).output == null && !usbPresent) return null
        return choice.output?.let { snap.infoOut[it.key] }
    }

    /** 通話要用的通話裝置（Android 12+）：照選的聲音裝置；找不到 → null（用原本的自動）。 */
    fun callDevice(c: Context): AudioDeviceInfo? {
        if (Build.VERSION.SDK_INT < 31) return null
        val am = c.getSystemService(AudioManager::class.java) ?: return null
        val out = choose(c, AudioScene.CALL).first.output ?: return null
        val list = am.availableCommunicationDevices
        return when (out.kind) {
            AudioKind.PHONE -> list.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            AudioKind.EARPIECE -> list.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
            else -> list.filter { kindOf(it.type) == out.kind }.let { l ->
                l.firstOrNull { devName(it, out.kind) == out.name } ?: l.firstOrNull()
            }
        }
    }

    /** 通話的麥克風（非藍牙時指定，例如收音麥克風＋手機喇叭）。 */
    fun callInput(c: Context): AudioDeviceInfo? {
        val (choice, snap) = choose(c, AudioScene.CALL)
        if (choice.btCall) return null
        return choice.input?.let { snap.infoIn[it.key] }
    }

    /** 錄音報告記的麥克風代碼（[MicRoute.label] 看得懂）。 */
    fun micCode(record: AudioRecord): String {
        val d = record.routedDevice ?: return MicRoute.PHONE
        val k = kindOf(d.type) ?: return MicRoute.PHONE
        val name = devName(d, k).replace(":", " ").replace(";", " ").take(40)
        val rate = d.sampleRates.maxOrNull() ?: 0
        return when (k) {
            AudioKind.BLUETOOTH -> "${MicRoute.CAR}:$name:$rate"
            AudioKind.USB -> "usb:$name"
            AudioKind.WIRED -> "wired:$name"
            else -> MicRoute.PHONE
        }
    }
}
