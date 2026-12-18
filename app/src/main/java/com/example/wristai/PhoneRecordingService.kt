package com.example.wristai

import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf

import com.example.voiceai.shared.AudioLevel
import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioDeviceInfo
import android.media.AudioRecord
import android.media.AudioRouting
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.voiceai.shared.AacWriter
import com.example.voiceai.shared.AudioSpec
import com.example.voiceai.shared.WavFile
import com.example.voiceai.shared.WristAiProtocol
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 手机录音状态（Service 写、UI 读）。 */
object PhoneRecorder {
    /** 录音中 = 开始时间与会议 id；null = 没在录。 */
    data class Active(
        val meetingId: String,
        val startedAt: Long,
        val paused: Boolean = false,
        private val acceptedBytes: java.util.concurrent.atomic.AtomicLong = java.util.concurrent.atomic.AtomicLong()
    ) {
        internal fun accepted(count: Int) { acceptedBytes.addAndGet(count.toLong()) }
        val audioSeconds: Int get() = (acceptedBytes.get() / AudioSpec.BYTES_PER_SECOND).toInt()
    }

    internal fun togglePause(current: Active) =
        _active.compareAndSet(current, current.copy(paused = !current.paused))

    private val _active = MutableStateFlow<Active?>(null)
    val active: StateFlow<Active?> = _active.asStateFlow()
    internal fun set(v: Active?) {
        _active.value = v
        if (v == null) _inputDevice.value = null
    }

    private val _inputDevice = MutableStateFlow<AudioDeviceInfo?>(null)
    val inputDevice: StateFlow<AudioDeviceInfo?> = _inputDevice.asStateFlow()
    internal fun setInputDevice(device: AudioDeviceInfo?) { _inputDevice.value = device }

    /** 最近一次启动失败的原因（给 UI 显示）。 */
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    internal fun setError(v: String?) { _error.value = v }
}

/**
 * 手机麦克风录音（前台服务）。可以在手机 App 按，也可以从手表遥控。
 *
 * 跟手表长会议同一套格式：
 * - PCM 直接写进 meetings/<id>/audio.wav（后面的报告流程不用改）；
 * - 同时每 5 分钟写一段 AAC 到 segments/，录完直接接成 m4a 存进三星录音机（6 小时也只要几秒）；
 * - 录音中就让 Gemini 先分析录满 30 分钟的段，录完很快就有报告。
 */
class PhoneRecordingService : Service() {

    companion object {
        private const val TAG = "PhoneRecording"
        private const val ACTION_START = "com.example.wristai.PHONE_REC_START"
        private const val ACTION_STOP = "com.example.wristai.PHONE_REC_STOP"
        private const val EXTRA_NODE = "watch_node"
        private const val EXTRA_FOOD = "food"
        private const val CHANNEL_ID = "phone_recording"
        private const val NOTIFICATION_ID = 3
        private const val MB = 1024L * 1024
        private const val MIN_FREE_TO_START = 500 * MB
        /** 短于这个秒数 = 一按就停（误触），不送辨识。 */
        const val MIN_RECORDING_SEC = 1.0
        private const val MIN_FREE_WHILE_RECORDING = 200 * MB
        private const val MAX_RECORDING_MS = 12 * 60 * 60 * 1000L

        /** [watchNode] = 从手表遥控时的手表节点（报告摘要会推回那只手表）。 */
        fun start(context: Context, watchNode: String? = null, food: Boolean = false, detectLanguage: Boolean = false) {
            ContextCompat.startForegroundService(
                context, Intent(context, PhoneRecordingService::class.java).setAction(ACTION_START)
                    .putExtra(EXTRA_NODE, watchNode).putExtra(EXTRA_FOOD, food).putExtra("detectLanguage", detectLanguage)
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, PhoneRecordingService::class.java).setAction(ACTION_STOP))
        }

        fun stopIntent(context: Context): PendingIntent = PendingIntent.getService(
            context, 1, Intent(context, PhoneRecordingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )

        /** 把手机录音状态告诉所有连着的手表。 */
        fun broadcastState(context: Context) {
            HomeWidget.refresh(context)   // 桌面小工具：录音键、计时
            CarMediaService.recordingChanged()   // 车机画面：录音 / 停止
            val payload = (PhoneRecorder.active.value?.startedAt ?: 0L).toString().toByteArray()
            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    val nodes = Wearable.getCapabilityClient(context)
                        .getCapability(WristAiProtocol.CAPABILITY_WATCH, CapabilityClient.FILTER_REACHABLE).await().nodes
                    for (n in nodes) Wearable.getMessageClient(context).sendMessage(n.id, WristAiProtocol.PATH_PHONE_REC_STATE, payload).await()
                }.onFailure { Log.w(TAG, "broadcast state failed: ${it.message}") }
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recordJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private val routingListener = AudioRouting.OnRoutingChangedListener { router ->
        if (router === audioRecord) {
            PhoneRecorder.setInputDevice(router.routedDevice)
            logMicSwitch(router as AudioRecord)
        }
    }
    /** 用到一半換麥克風（聲音裝置面板、裝置插拔）：重新接到選的麥克風。 */
    private val routeChanged: () -> Unit = { audioRecord?.let { AudioRoutes.routeInput(this, it, com.example.voiceai.talkcore.AudioScene.RECORD) } }
    @Volatile private var micLog: Triple<String, Long, String>? = null   // 錄音編號、開始時間、上一次記的麥克風

    /** 實際用的麥克風變了 → 報告「基本資料」接一段「幾分幾秒換成…」。 */
    private fun logMicSwitch(record: AudioRecord) {
        val (id, startedAt, last) = micLog ?: return
        val code = AudioRoutes.micCode(record)
        if (code == last) return
        micLog = Triple(id, startedAt, code)
        val sec = ((System.currentTimeMillis() - startedAt) / 1000).toInt()
        MeetingStore.update(this, id) { m -> m.copy(mic = (m.mic ?: last) + ";$sec=$code") }
    }
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startRecording(intent.getStringExtra(EXTRA_NODE), intent.getBooleanExtra(EXTRA_FOOD, false), intent.getBooleanExtra("detectLanguage", false))
            ACTION_STOP -> stopRecording()
        }
        return START_NOT_STICKY
    }

    private var micLease: MicrophoneControl.Lease? = null

    private fun startRecording(watchNode: String?, food: Boolean, detectLanguage: Boolean) {
        if (recordJob != null) { broadcastState(this); return }
        try {
            startInForeground()
        } catch (e: Exception) {
            // Android 14+：App 在后台时不能启动麦克风前台服务
            fail("手機在背景，無法開始錄音：{0}".trf(e.message))
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            fail("沒有麥克風權限，請先打開 大D 允許麥克風".tr)
            return
        }
        if (filesDir.usableSpace < MIN_FREE_TO_START) {
            fail("手機空間不足（剩 {0} MB）".trf(filesDir.usableSpace / MB))
            return
        }

        micLease = MicrophoneControl.app.acquire(MicrophoneControl.Owner.PHONE_RECORDING)
        if (micLease == null) {
            fail("麥克風正在被大D的其他功能使用，請先停止該功能。".tr)
            return
        }
        // 编号带这台手机的装置代码：多台装置共用云端备份也不会撞（RecordingIds）
        val id = com.example.voiceai.shared.RecordingIds.newId(this, if (food) FoodLog.ID_PREFIX else "")
        val record = try { createAudioRecord() } catch (e: Exception) {
            fail("無法啟動麥克風：{0}".trf(e.message))
            return
        }
        audioRecord = record
        val routeHandler = Handler(Looper.getMainLooper())
        record.addOnRoutingChangedListener(routingListener, routeHandler)
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WristAI:phoneRecording")
            .apply { acquire(MAX_RECORDING_MS) }

        val startedAt = System.currentTimeMillis()
        MeetingStore.save(this, Meeting(
            id = id, status = MeetingStatus.RECORDING, createdAt = startedAt, durationSec = 0.0,
            watchNodeId = watchNode, title = null, error = null, source = "phone",
            showSpeakers = getSharedPreferences("v2-record", 0).getBoolean("speakers", true),
            lang = if (detectLanguage) "auto" else SpeechLang.currentCode(this),
            dialect = if (detectLanguage) null else SpeechLang.currentDialect(this),
        ))
        // 「拍照＋口述」：先拍好的照片接进这笔饮食记录
        if (food) FoodPhotos.pendingForVoice?.let { FoodPhotos.attach(this, id, it); FoodPhotos.pendingForVoice = null }
        // GPS 戳记：开始录音时手机的位置（背景定位，最多等 30 秒）
        scope.launch {
            com.example.voiceai.shared.GeoFix.current(this@PhoneRecordingService)?.let { MeetingStore.saveGeo(this@PhoneRecordingService, id, it.copy(source = "phone")) }
        }
        PhoneRecorder.setError(null)
        PhoneRecorder.set(PhoneRecorder.Active(id, startedAt))
        AudioRoutes.sceneChanged()
        broadcastState(this)
        updateNotification(startedAt)

        val wav = MeetingStore.audioFile(this, id)
        val segDir = MeetingStore.segmentsDir(this, id).apply { mkdirs() }
        val segmentSamples = AudioSpec.SEGMENT_SECONDS.toLong() * AudioSpec.SAMPLE_RATE

        recordJob = scope.launch {
            val buffer = ByteArray(4096)
            var seq = 0
            var part = File(segDir, "${seq}.part")
            var writer = AacWriter(part)
            var stopReason: String? = null
            FileOutputStream(wav).buffered(64 * 1024).use { out ->
                WavFile.writePlaceholderHeader(out)
                try {
                    AudioLevel.reset()
                    record.startRecording()
                    routeHandler.post { routingListener.onRoutingChanged(record) }
                    // 实际用的麦克风（手机 / USB / 车上蓝牙＋取样率）记进这笔，报告「基本資料」显示、方便比较辨识率
                    val code = AudioRoutes.micCode(record)
                    val mic = if (code == MicRoute.PHONE && AudioRoutes.state.value.choice.inputMissing) "${MicRoute.PHONE}:fallback" else code
                    MeetingStore.update(this@PhoneRecordingService, id) { it.copy(mic = mic) }
                    micLog = Triple(id, startedAt, code)
                    AudioRoutes.listeners += routeChanged
                    while (isActive && record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        val beforeRead = PhoneRecorder.active.value
                        val n = record.read(buffer, 0, buffer.size)
                        if (n < 0) {
                            stopReason = "錄音中斷：{0}".trf(n)
                            break
                        }
                        // Keep the input route, but discard buffers spanning either pause boundary.
                        // No paused audio enters the level meter, captions, WAV or AAC.
                        if (n == 0 || beforeRead == null || beforeRead.meetingId != id ||
                            beforeRead.paused || beforeRead !== PhoneRecorder.active.value) continue
                        AudioLevel.feed(buffer, n, AudioSpec.SAMPLE_RATE)   // 录音卡的音量条
                        LiveCaptions.feed(buffer, n, LiveCaptions.Input.PHONE_RECORDING)
                        out.write(buffer, 0, n)
                        writer.write(buffer, n)
                        beforeRead.accepted(n)
                        if (writer.samples >= segmentSamples) {
                            out.flush()
                            finishSegment(writer, part, seq, id, wav)
                            seq++
                            part = File(segDir, "${seq}.part")
                            writer = AacWriter(part)
                            if (filesDir.usableSpace < MIN_FREE_WHILE_RECORDING) { stopReason = "手機空間不足，已自動停止".tr; break }
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Recording error", e)
                    stopReason = "錄音中斷：{0}".trf(e.message)
                }
            }
            if (writer.samples < AudioSpec.SAMPLE_RATE / 10) {
                val silence = ByteArray(AudioSpec.SAMPLE_RATE / 10 * 2)
                runCatching { writer.write(silence, silence.size) }
                runCatching { FileOutputStream(wav, true).use { it.write(silence) } }
            }
            runCatching { finishSegment(writer, part, seq, id, wav) }.onFailure { Log.e(TAG, "finish last segment", it) }
            WavFile.finalizeHeader(wav)

            val total = seq + 1
            // 一按就停（不到 1 秒）：多半是误触，不送辨识、整笔丢掉；有照片的饮食记录照样只用照片处理
            val seconds = WavFile.durationSeconds(wav)
            if (seconds < MIN_RECORDING_SEC && stopReason == null && (!food || FoodPhotos.files(this@PhoneRecordingService, id).isEmpty())) {
                MeetingStore.delete(this@PhoneRecordingService, id)
                Log.d(TAG, "${id}: stopped after ${"%.1f".format(seconds)}s, discarded")
                PhoneRecorder.setError("錄音不到 1 秒，沒有送出辨識".tr)
                WatchNotifier.sendStatus(this@PhoneRecordingService, watchNode, "錄音不到 1 秒，已取消".tr)
                return@launch
            }
            if (seconds < MIN_RECORDING_SEC) {
                val failure = stopReason
                if (failure != null && (!food || FoodPhotos.files(this@PhoneRecordingService, id).isEmpty())) {
                    MeetingStore.update(this@PhoneRecordingService, id) {
                        it.copy(status = MeetingStatus.FAILED, durationSec = seconds, error = failure)
                    }
                    PhoneRecorder.setError(failure)
                    WatchNotifier.sendStatus(this@PhoneRecordingService, watchNode, failure)
                    scope.launch(Dispatchers.Main) { stopRecording() }
                    return@launch
                }
                // 有照片的「拍＋說」：口述太短就当成只有照片
                runCatching { wav.delete() }
                MeetingStore.update(this@PhoneRecordingService, id) {
                    it.copy(status = MeetingStatus.RECEIVED, durationSec = 0.0, source = FoodPhotos.SOURCE, error = null)
                }
                ProcessMeetingWorker.enqueue(this@PhoneRecordingService, id)
                if (stopReason != null) scope.launch(Dispatchers.Main) { stopRecording() }
                return@launch
            }
            MeetingStore.update(this@PhoneRecordingService, id) {
                it.copy(status = MeetingStatus.RECEIVED, segmentsAppended = total, segmentsTotal = total,
                    durationSec = WavFile.durationSeconds(wav), error = null)
            }
            Log.d(TAG, "${id}: stopped, ${total} segments, ${"%.0f".format(WavFile.durationSeconds(wav))}s")
            ProcessMeetingWorker.enqueue(this@PhoneRecordingService, id)
            stopReason?.let { PhoneRecorder.setError(it) }
            WatchNotifier.sendStatus(this@PhoneRecordingService, watchNode, stopReason ?: "手機錄音已結束，開始處理…".tr)
            if (stopReason != null) scope.launch(Dispatchers.Main) { stopRecording() }
        }
    }

    /** 写完一段：改成正式档名、更新会议长度，让 Gemini 先分析录满的部分。 */
    private fun finishSegment(writer: AacWriter, part: File, seq: Int, id: String, wav: File) {
        writer.close()
        val target = File(part.parentFile, "%05d_%d.m4a".format(seq, writer.samples))
        if (!part.renameTo(target)) error("無法儲存錄音分段".tr)
        val seconds = (wav.length() - WavFile.HEADER_SIZE).coerceAtLeast(0) / AudioSpec.BYTES_PER_SECOND.toDouble()
        MeetingStore.update(this, id) { it.copy(segmentsAppended = seq + 1, durationSec = seconds) }
        if (Settings.geminiKey(this).isNotBlank()) ProcessMeetingWorker.enqueue(this, id)
    }

    @SuppressLint("MissingPermission") // 调用前已检查 RECORD_AUDIO
    private fun createAudioRecord(): AudioRecord {
        val minBuf = AudioRecord.getMinBufferSize(AudioSpec.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        // 手机多半放在桌上收整个会议室的声音：用 MIC（有自动增益），离得远的人声音也收得到；
        // 声音装置面板选了蓝牙麦克风就用通话来源走蓝牙（AudioRoutes）
        val choice = AudioRoutes.choose(this, com.example.voiceai.talkcore.AudioScene.RECORD).first
        val record = AudioRecord(
            AudioRoutes.audioSource(choice), AudioSpec.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf * 2, 8192),
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            error("AudioRecord 初始化失敗".tr)
        }
        AudioRoutes.routeInput(this, record, com.example.voiceai.talkcore.AudioScene.RECORD)
        return record
    }

    private fun stopRecording() {
        val record = audioRecord
        val job = recordJob
        if (record == null || job == null) {
            if (PhoneRecorder.active.value == null) stopSelfCompletely()
            return
        }
        audioRecord = null
        AudioRoutes.listeners -= routeChanged
        micLog = null
        record.removeOnRoutingChangedListener(routingListener)
        scope.launch {
            runCatching { record.stop() }
            job.join()
            record.release()
            AudioRoutes.releaseInput(this@PhoneRecordingService)   // 蓝牙通话通道还原（音乐恢复）
            recordJob = null
            wakeLock?.let { if (it.isHeld) it.release() }
            wakeLock = null
            LiveCaptions.lastMeetingId = PhoneRecorder.active.value?.meetingId   // 翻译记录连到这段录音
            PhoneRecorder.set(null)
            kotlinx.coroutines.withContext(Dispatchers.Main) { LiveCaptions.stopInput(LiveCaptions.Input.PHONE_RECORDING); AudioRoutes.sceneChanged() }
            broadcastState(this@PhoneRecordingService)
            stopSelfCompletely()
        }
    }

    private fun fail(message: String) {
        Log.w(TAG, message)
        PhoneRecorder.setError(message)
        PhoneRecorder.set(null)
        broadcastState(this)
        stopSelfCompletely()
    }

    private fun stopSelfCompletely() {
        AudioRoutes.listeners -= routeChanged
        AudioRoutes.releaseInput(this)   // 不管怎么结束都把蓝牙通话通道还原
        MicrophoneControl.app.release(micLease); micLease = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(startedAt: Long?) = run {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "手機錄音".tr, NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("大D 手機錄音中".tr)
            .setContentText("錄完會自動產生重點報告".tr)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .setContentIntent(open)
            .apply { if (startedAt != null) setWhen(startedAt).setUsesChronometer(true).setShowWhen(true) }
            .addAction(0, "停止錄音".tr, stopIntent(this@PhoneRecordingService))
            .build()
    }

    private fun startInForeground() {
        // 有定位权限才加 location 类型（萤幕关了也能完成 GPS 定位）
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
            (if (com.example.voiceai.shared.GeoFix.hasPermission(this)) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0) else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(null), type)
    }

    private fun updateNotification(startedAt: Long) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(startedAt))
    }

    override fun onDestroy() {
        audioRecord?.let {
            it.removeOnRoutingChangedListener(routingListener)
            runCatching { it.stop() }
            it.release()
        }
        PhoneRecorder.setInputDevice(null)
        MicrophoneControl.app.release(micLease); micLease = null
        wakeLock?.let { if (it.isHeld) it.release() }
        scope.cancel()
        super.onDestroy()
    }
}
