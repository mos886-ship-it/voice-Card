package com.example.wristai

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.annotation.RequiresApi
import com.example.voiceai.talkcore.DirectChatPacket
import com.example.voiceai.talkcore.VideoCaptionHistory
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule

/** WebRTC owns the only app recording stream. The audio callback never waits for the recognizer. */
internal object VideoCaptionPcm {
    val listener = AtomicReference<Channel<JavaAudioDeviceModule.AudioSamples>?>(null)
    fun onSamples(samples: JavaAudioDeviceModule.AudioSamples) {
        listener.get()?.trySend(samples)
    }
}

internal class CallVideoCaptions(
    private val context: Context,
    private val scope: CoroutineScope,
    private val local: StateFlow<VideoTrack?>,
    private val muted: StateFlow<Boolean>,
    private val send: (DirectChatPacket.Caption) -> Unit,
) {
    enum class Status { OFF, WAITING, LISTENING, UNAVAILABLE }

    private val prefs = context.getSharedPreferences("wristai_settings", Context.MODE_PRIVATE)
    private val target = MutableStateFlow(
        prefs.getString("video_caption_target", null)?.takeIf { it in TranslateLangs.targets }
            ?: (TranslateLangs.mlkitOf(Settings.translateSource(context)) ?: TranslateScene.myLang())
    )
    val language = target.asStateFlow()
    private val state = MutableStateFlow(Status.OFF)
    val status = state.asStateFlow()
    private val history = MutableStateFlow<List<VideoCaptionHistory.Line>>(emptyList())
    val lines = history.asStateFlow()
    private var owner: VideoTrack? = null
    private var task: Job? = null
    private var generation = 0

    fun setLanguage(code: String) {
        if (code !in TranslateLangs.targets) return
        target.value = code
        prefs.edit().putString("video_caption_target", code).apply()
    }

    fun setEnabled(enabled: Boolean) {
        if (!enabled) {
            generation++
            owner = null
            task?.cancel()
            task = null
            state.value = Status.OFF
            history.value = emptyList()
            return
        }
        val track = local.value ?: return
        if (task?.isActive == true) return
        owner = track
        val run = ++generation
        state.value = Status.WAITING
        task = scope.launch {
            try {
                combine(local, muted, MainActivity.visible) { current, silent, visible ->
                    current to (!silent && visible)
                }.takeWhile { (current, _) -> current === track }.collectLatest { (_, capture) ->
                    if (capture) recognize(run)
                    else if (state.value != Status.UNAVAILABLE) state.value = Status.WAITING
                }
            } finally {
                if (run == generation) {
                    owner = null
                    state.value = Status.OFF
                    history.value = emptyList()
                }
            }
        }
    }

    fun receive(peer: String, packet: DirectChatPacket.Caption) {
        if (owner == null || owner !== local.value) return
        add(peer, packet)
    }

    private fun add(peer: String?, packet: DirectChatPacket.Caption) {
        history.value = VideoCaptionHistory.append(history.value,
            VideoCaptionHistory.Line(peer, packet, SystemClock.elapsedRealtime()))
    }

    private suspend fun recognize(run: Int) {
        val locale = Settings.translateSource(context).replace('_', '-')
        if (Build.VERSION.SDK_INT < 33 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context) ||
            HostTaigi.isHostLang(locale) || !VideoCaptionHistory.validLanguage(locale)) {
            state.value = Status.UNAVAILABLE
            return
        }
        coroutineScope {
            while (isActive) {
                state.value = Status.WAITING
                val retry = try {
                    captureSpeech(context, locale, onListening = { if (run == generation) state.value = Status.LISTENING }) { raw ->
                        if (run != generation || owner == null || local.value !== owner || muted.value || !MainActivity.isVisible) return@captureSpeech
                        for (text in VideoCaptionHistory.segments(raw)) {
                            val caption = DirectChatPacket.Caption(videoEventId(), locale, text)
                            add(null, caption)
                            send(caption)
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
                if (!retry) {
                    state.value = Status.UNAVAILABLE
                    break
                }
                delay(450)
            }
        }
    }
}

@RequiresApi(33)
private suspend fun captureSpeech(context: Context, lang: String, onListening: () -> Unit,
    publish: (String) -> Unit,
): Boolean = coroutineScope {
    val samples = Channel<JavaAudioDeviceModule.AudioSamples>(32, BufferOverflow.DROP_OLDEST)
    VideoCaptionPcm.listener.set(samples)
    try {
        val first = withTimeoutOrNull(4_000) { samples.receive() } ?: return@coroutineScope true
        if (first.audioFormat != AudioFormat.ENCODING_PCM_16BIT) return@coroutineScope false
        val service = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        try {
            val (read, write) = ParcelFileDescriptor.createPipe()
            try {
                val result = CompletableDeferred<Boolean>()
                var segmented = false
                fun firstText(bundle: Bundle?) = bundle
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                    ?.takeIf(String::isNotEmpty)
                service.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = onListening()
                    override fun onSegmentResults(segmentResults: Bundle) {
                        firstText(segmentResults)?.let {
                            segmented = true
                            publish(it)
                        }
                    }
                    override fun onEndOfSegmentedSession() { result.complete(true) }
                    override fun onResults(results: Bundle?) {
                        if (!segmented) firstText(results)?.let(publish)
                        result.complete(true)
                    }
                    override fun onError(error: Int) {
                        result.complete(error == SpeechRecognizer.ERROR_NO_MATCH ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    }
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                service.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, read)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, first.channelCount)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, first.audioFormat)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, first.sampleRate)
                    putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
                    putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_LATENCY)
                })
                val writer = launch(Dispatchers.IO) {
                    val fd = write.fileDescriptor
                    try {
                        Os.fcntlInt(fd, OsConstants.F_SETFL, OsConstants.O_NONBLOCK)
                        var next = first
                        var lastAccepted = SystemClock.elapsedRealtime()
                        while (isActive) {
                            if (next.sampleRate != first.sampleRate || next.channelCount != first.channelCount ||
                                next.audioFormat != first.audioFormat) {
                                result.complete(true)
                                break
                            }
                            val bytes = next.data
                            try {
                                Os.write(fd, bytes, 0, bytes.size)
                                lastAccepted = SystemClock.elapsedRealtime()
                            } catch (error: ErrnoException) {
                                if (error.errno != OsConstants.EAGAIN) throw error
                                if (SystemClock.elapsedRealtime() - lastAccepted >= 1_000) {
                                    result.complete(false)
                                    break
                                }
                            }
                            next = samples.receive()
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        result.complete(false)
                    }
                }
                try {
                    result.await()
                } finally {
                    withContext(NonCancellable) { writer.cancelAndJoin() }
                }
            } finally {
                runCatching { read.close() }
                runCatching { write.close() }
            }
        } finally {
            runCatching { service.destroy() }
        }
    } finally {
        VideoCaptionPcm.listener.compareAndSet(samples, null)
        samples.cancel()
    }
}
