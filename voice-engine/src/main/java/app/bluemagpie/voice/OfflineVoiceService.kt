package app.bluemagpie.voice

import android.media.AudioFormat
import android.os.SystemClock
import android.speech.tts.*
import android.util.Log
import com.qwen.tts.studio.engine.QwenEngine
import java.io.File
import java.util.Locale

/** Research engine. Model loading is lazy, synthesis is serialized by TextToSpeechService. */
class OfflineVoiceService : TextToSpeechService() {
    private var engine: QwenEngine? = null
    @Volatile private var stopped = false
    @Volatile private var stopAtMs = 0L
    private val locales = listOf(Locale.TAIWAN, Locale.US, Locale.KOREA)
    private var loadedLocale = Locale.US
    private fun ready() = File(filesDir, "voices/synthetic.bin").isFile &&
        listOf("qwen-tokenizer-12hz-Q4_K_M.gguf", "qwen-talker-0.6b-base-Q4_K_M.gguf")
            .all { File(filesDir, "models/$it").isFile }
    private fun locale(language: String) = locales.find { language == it.language || language == it.isO3Language || language == "chi" && it.language == "zh" }
    override fun onIsLanguageAvailable(language: String, country: String, variant: String): Int =
        if (locale(language) == null) TextToSpeech.LANG_NOT_SUPPORTED else if (!ready()) TextToSpeech.LANG_MISSING_DATA else TextToSpeech.LANG_AVAILABLE
    override fun onLoadLanguage(language: String, country: String, variant: String): Int {
        val available = onIsLanguageAvailable(language, country, variant)
        if (available >= TextToSpeech.LANG_AVAILABLE) loadedLocale = locale(language)!!
        return available
    }
    override fun onGetLanguage() = arrayOf(loadedLocale.isO3Language, loadedLocale.isO3Country, "")
    override fun onGetVoices(): List<Voice> = if (!ready()) emptyList() else locales.map {
        Voice("dylan.synthetic.${it.language}", it, Voice.QUALITY_NORMAL, Voice.LATENCY_VERY_HIGH, false, emptySet())
    }
    override fun onGetDefaultVoiceNameFor(language: String, country: String, variant: String): String? =
        locale(language)?.let { "dylan.synthetic.${it.language}" }?.takeIf { ready() }
    override fun onIsValidVoiceName(voiceName: String) = if (onGetVoices().any { it.name == voiceName }) TextToSpeech.SUCCESS else TextToSpeech.ERROR
    override fun onLoadVoice(voiceName: String): Int {
        val voice = onGetVoices().find { it.name == voiceName } ?: return TextToSpeech.ERROR
        loadedLocale = voice.locale
        return TextToSpeech.SUCCESS
    }
    override fun onStop() {
        stopAtMs = SystemClock.elapsedRealtime()
        stopped = true
        Log.i("DylanOfflineVoice", "STOP_REQUEST")
    }
    override fun onSynthesizeText(request: SynthesisRequest, callback: SynthesisCallback) {
        stopped = false
        stopAtMs = 0
        val start = SystemClock.elapsedRealtime()
        try {
            if (!ready()) { callback.error(TextToSpeech.ERROR_NOT_INSTALLED_YET); return }
            val language = locale(request.language)?.language ?: run { callback.error(TextToSpeech.ERROR_INVALID_REQUEST); return }
            val native = engine ?: QwenEngine().also {
                it.setBackendPreference(QwenEngine.BACKEND_CPU)
                it.setCpuThreads(4)
                it.setProgressCallback { tokens, maximum ->
                    if (tokens % 16 == 0) Log.i("DylanOfflineVoice", "TOKENS generated=$tokens limit=$maximum")
                }
                check(it.loadModels(File(filesDir, "models").path, "qwen-talker-0.6b-base-Q4_K_M.gguf")) { it.getLastError().orEmpty() }
                engine = it
            }
            if (stopped) {
                Log.i("DylanOfflineVoice", "CANCELLED phase=model-load afterStopMs=${SystemClock.elapsedRealtime()-stopAtMs}")
                return
            }
            var firstAudioMs = -1L
            var sampleCount = 0L
            var sampleRate = 0
            var previousChunkMs = 0L
            var maxChunkGapMs = 0L
            val streaming = request.params.getBoolean("dylan.streaming", false)
            Log.i("DylanOfflineVoice", "SYNTH_MODE language=$language streaming=$streaming")
            val sink = QwenEngine.AudioChunkCallback audio@{ pcm, rate, from, to, _, _, _, _, _, _ ->
                if (stopped) return@audio false
                check(from == sampleCount && to - from == pcm.size.toLong()) { "Non-contiguous streaming audio" }
                val now = SystemClock.elapsedRealtime() - start
                if (firstAudioMs < 0) {
                    firstAudioMs = now
                    sampleRate = rate
                    if (callback.start(rate, AudioFormat.ENCODING_PCM_16BIT, 1) != TextToSpeech.SUCCESS) return@audio false
                } else {
                    check(rate == sampleRate)
                    maxChunkGapMs = maxOf(maxChunkGapMs, now - previousChunkMs)
                }
                previousChunkMs = now
                Log.i("DylanOfflineVoice", "CHUNK language=$language ms=$now from=$from samples=${pcm.size} rate=$rate")
                val chunk = ByteArray(callback.maxBufferSize.coerceAtLeast(2).let { it - it % 2 })
                var index = 0
                while (index < pcm.size && !stopped) {
                    val count = minOf(chunk.size / 2, pcm.size - index)
                    repeat(count) { offset ->
                        val value = (pcm[index + offset].coerceIn(-1f, 1f) * 32767).toInt()
                        chunk[offset * 2] = value.toByte()
                        chunk[offset * 2 + 1] = (value shr 8).toByte()
                    }
                    if (callback.audioAvailable(chunk, 0, count * 2) != TextToSpeech.SUCCESS) return@audio false
                    index += count
                }
                sampleCount += pcm.size
                !stopped
            }
            val params = QwenEngine.NativeParams(languageId = when(language) { "zh" -> 2055; "ko" -> 2064; else -> 2050 }, maxAudioTokens = 256)
            val embedding = File(filesDir, "voices/synthetic.bin").path
            val result = if (streaming) {
                native.synthesizeStreaming(request.charSequenceText.toString(), embedding, params, sink)
            } else {
                native.synthesize(request.charSequenceText.toString(), speakerEmbeddingPath = embedding, params = params).also {
                    if (it.success && it.audio != null) sink.onAudioChunk(it.audio, it.sampleRate, 0, it.audio.size.toLong(), 0, 0, 0, 0, 0, 0f)
                }
            }
            if (stopped) {
                Log.i("DylanOfflineVoice", "CANCELLED nativeReturnedMs=${SystemClock.elapsedRealtime()-start} afterStopMs=${SystemClock.elapsedRealtime()-stopAtMs}")
                return
            }
            check(result.success && sampleCount > 0) { result.errorMsg.orEmpty() }
            callback.done()
            Log.i("DylanOfflineVoice", "language=$language firstPcmMs=$firstAudioMs completeMs=${SystemClock.elapsedRealtime()-start} audioSamples=$sampleCount sampleRate=$sampleRate maxChunkGapMs=$maxChunkGapMs")
        } catch (failure: Exception) {
            Log.e("DylanOfflineVoice", "synthesis failed", failure)
            callback.error(TextToSpeech.ERROR_SYNTHESIS)
        }
    }
    override fun onDestroy() { engine?.close(); engine = null; super.onDestroy() }
}
