package com.example.wristai

import android.content.Context
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * 朗读译文：手机内建的文字转语音（TextToSpeech），用手机已有的语音包，不上传。
 * [speaking] = 正在念（即时翻译这时听到的声音是自己念的，不当成一句）。
 */
object Speaker {
    internal data class Playback(val active: Boolean, val generation: Long)
    private val _playback = MutableStateFlow(Playback(false, 0))
    internal val playback = _playback.asStateFlow()
    private val utterances = mutableSetOf<String>()
    @Volatile private var endedAt = -1_000L
    val speaking: Boolean get() = playback.value.active
    internal val blocksRecognition: Boolean
        get() = speaking || SystemClock.elapsedRealtime() - endedAt < RECOGNITION_TAIL_MS
    internal const val RECOGNITION_TAIL_MS = 300L
    /** 念完（没有排着的句子了）时呼叫；车机播放状态用（[CarMediaService]）。 */
    @Volatile var onIdle: (() -> Unit)? = null
    private var tts: TextToSpeech? = null
    private var ready = false
    private val pending = mutableListOf<Triple<String, String, Float?>>()

    private fun ensure(c: Context) {
        if (tts != null) return
        tts = TextToSpeech(c.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) = finish(id)
                    @Deprecated("old API") override fun onError(id: String?) = finish(id)
                    override fun onStop(id: String?, interrupted: Boolean) = finish(id)
                })
                val copy = pending.toList(); pending.clear()
                for ((t, l, r) in copy) speak(c, t, l, r)
            }
        }
    }

    /** 念一句（[lang] = ML Kit 代码，例如 en、ja；[rate] 没给就用翻译设定的速度）。手机没有那个语言的语音就不念，回 false。 */
    fun speak(c: Context, text: String, lang: String, rate: Float? = null, usage: Int? = null): Boolean {
        ensure(c)
        val t = tts ?: return false
        if (!ready) { pending += Triple(text, lang, rate); return true }   // （還沒準備好的先排著，用預設聲道）
        val locale = if (lang == "zh") Locale.TAIWAN else Locale.forLanguageTag(lang)
        if (t.isLanguageAvailable(locale) < TextToSpeech.LANG_AVAILABLE) return false
        t.language = locale
        // 翻译中媒体声音静音了（不要辨识的「叮」）：朗读改走闹钟声道才听得到
        t.setAudioAttributes(android.media.AudioAttributes.Builder()
            .setUsage(usage ?: if (QuietMode.active(c)) android.media.AudioAttributes.USAGE_ALARM else android.media.AudioAttributes.USAGE_MEDIA)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
        t.setSpeechRate(rate ?: Settings.speakRate(c))
        val id = "cap-${System.nanoTime()}"
        synchronized(utterances) {
            utterances.add(id)
            if (!speaking) _playback.value = Playback(true, playback.value.generation + 1)
        }
        val queued = runCatching { t.speak(text, TextToSpeech.QUEUE_ADD, null, id) }.getOrNull() == TextToSpeech.SUCCESS
        if (!queued) finish(id)
        return queued
    }

    /** 这个语言手机能不能念（设定页显示用）；还没准备好回 null。 */
    fun canSpeak(c: Context, lang: String): Boolean? {
        ensure(c)
        val t = tts ?: return null
        if (!ready) return null
        val locale = if (lang == "zh") Locale.TAIWAN else Locale.forLanguageTag(lang)
        return t.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE
    }

    private fun finish(id: String?) {
        val idle = synchronized(utterances) {
            if (!utterances.remove(id) || utterances.isNotEmpty()) false
            else {
                endedAt = SystemClock.elapsedRealtime()
                _playback.value = playback.value.copy(active = false)
                true
            }
        }
        if (idle) onIdle?.invoke()
    }

    fun stop() {
        pending.clear()
        synchronized(utterances) {
            utterances.clear()
            if (speaking) {
                endedAt = SystemClock.elapsedRealtime()
                _playback.value = playback.value.copy(active = false)
            }
        }
        runCatching { tts?.stop() }
    }
}
