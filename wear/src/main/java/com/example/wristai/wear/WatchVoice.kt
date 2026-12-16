package com.example.wristai.wear

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.voiceai.shared.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 語音記錄（手錶八畫面第 4 個）：按住開始聽、放開停止，辨識好的字給使用者確認再存。
 * 用手錶系統的語音辨識（SpeechRecognizer）；手錶沒有辨識服務時顯示錯誤，不默默略過。
 */
internal class WatchVoice(private val context: Context) {
    enum class Phase { IDLE, LISTENING, CONFIRM, ERROR }
    private val _phase = MutableStateFlow(Phase.IDLE)
    val phase: StateFlow<Phase> = _phase.asStateFlow()
    private val _text = MutableStateFlow("")
    val text: StateFlow<String> = _text.asStateFlow()
    var error: String? = null
        private set
    private var recognizer: SpeechRecognizer? = null

    /** 測試用：直接給辨識結果（模擬器沒有麥克風聲音）。 */
    fun heard(text: String) { _text.value = text; _phase.value = if (text.isBlank()) Phase.ERROR else Phase.CONFIRM }

    fun start() {
        if (testHeard != null) { _phase.value = Phase.LISTENING; return }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) { error = "手錶沒有語音辨識服務".tr; _phase.value = Phase.ERROR; return }
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also { recognizer = it }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle) {
                heard(results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
            }
            override fun onError(code: Int) { error = "沒聽清楚，再說一次".tr; _phase.value = Phase.ERROR }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(p: Bundle?) {}
            override fun onEvent(t: Int, p: Bundle?) {}
        })
        _phase.value = Phase.LISTENING
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-TW"))
    }

    fun stop() {
        testHeard?.let { heard(it); return }
        if (_phase.value == Phase.LISTENING) recognizer?.stopListening()
    }
    fun reset() { _text.value = ""; error = null; _phase.value = Phase.IDLE }
    fun release() { recognizer?.destroy(); recognizer = null }

    companion object {
        /** 測試：放開時當作聽到這句。 */
        internal var testHeard: String? = null
    }
}
