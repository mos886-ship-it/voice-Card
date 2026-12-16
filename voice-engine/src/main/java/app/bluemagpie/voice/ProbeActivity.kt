package app.bluemagpie.voice

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.*
import android.util.Log
import android.widget.TextView
import android.widget.Button
import android.widget.LinearLayout
import com.qwen.tts.studio.engine.QwenEngine
import java.io.File
import java.util.Locale
import org.json.JSONObject

/** Debug-only APK controlled by adb on an emulator. No reference audio ships in the APK. */
class ProbeActivity : Activity() {
    private var tts: TextToSpeech? = null
    private lateinit var status: TextView
    private val translations by lazy { JSONObject(assets.open("i18n/strings.json").bufferedReader().use { it.readText() }) }
    private fun ui(text: String): String = translations.optJSONObject(text)?.optString(Locale.getDefault().language)?.takeIf { it.isNotEmpty() } ?: text
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        status = TextView(this).apply { text = ui("大D 離線聲線實驗") + "\n" + ui("模型與合成參考樣本須由測試工具放入。") }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(status)
            addView(Button(this@ProbeActivity).apply {
                text = ui("刪除本機合成參考錄音")
                setOnClickListener { confirmDelete(false) }
            })
            addView(Button(this@ProbeActivity).apply {
                text = ui("移除本機測試聲線與系統音色")
                setOnClickListener { confirmDelete(true) }
            })
        })
        if (intent.getStringExtra("operation") == "prepare") {
            Thread {
                try {
                    val ok = QwenEngine().use { engine ->
                        engine.setBackendPreference(QwenEngine.BACKEND_CPU)
                        engine.setCpuThreads(4)
                        check(engine.loadModels(File(filesDir, "models").path, "qwen-talker-0.6b-base-Q4_K_M.gguf")) { engine.getLastError().orEmpty() }
                        File(filesDir, "voices").mkdirs()
                        engine.extractSpeakerEmbedding(File(filesDir, "synthetic.wav").path, File(filesDir, "voices/synthetic.bin").path)
                    }
                    check(ok)
                    Log.i("DylanOfflineVoice", "PREPARE_OK bytes=${File(filesDir, "voices/synthetic.bin").length()}")
                } catch (failure: Exception) { Log.e("DylanOfflineVoice", "PREPARE_FAILED", failure) }
            }.start()
        } else {
            tts = TextToSpeech(this, { result ->
                if (result == TextToSpeech.SUCCESS) status.post { runProbe() }
                else Log.e("DylanOfflineVoice", "TTS_INIT_FAILED result=$result")
            }, packageName)
        }
    }
    private fun confirmDelete(voice: Boolean) {
        AlertDialog.Builder(this).setTitle(ui(if (voice) "移除測試聲線？" else "刪除參考錄音？"))
            .setMessage(ui(if (voice) "移除後不再列出這個測試音色，共用模型會保留。" else "只刪除合成參考錄音，已抽取的測試聲線會保留。"))
            .setNegativeButton(ui("取消"), null).setPositiveButton(ui("刪除")) { _, _ ->
                tts?.stop()
                val target = File(filesDir, if (voice) "voices/synthetic.bin" else "synthetic.wav")
                status.text = ui(if (!target.exists() || target.delete()) "已刪除" else "刪除失敗")
                if (voice) sendBroadcast(Intent(TextToSpeech.Engine.ACTION_TTS_DATA_INSTALLED))
            }.show()
    }
    private fun runProbe() {
        if (!intent.hasExtra("operation")) return
        if (intent.getStringExtra("operation") == "list") {
            val nativeTts = tts ?: return
            val voices = nativeTts.voices?.filter { it.name.startsWith("dylan.") }.orEmpty()
            for (voice in voices) {
                val result = nativeTts.setLanguage(voice.locale)
                Log.i("DylanOfflineVoice", "REGISTRY voice=${voice.name} available=$result selected=${nativeTts.voice?.name} language=${nativeTts.language} offline=${!voice.isNetworkConnectionRequired}")
            }
            Log.i("DylanOfflineVoice", "REGISTRY_COUNT=${voices.size}")
            status.text = voices.joinToString("\n") { it.name }
            return
        }
        val language = intent.getStringExtra("language") ?: "en"
        val text = intent.getStringExtra("text") ?: when (language) {
            "zh" -> "明天下午三點，請帶七本藍色筆記本。"
            "ko" -> "내일 오후 세 시에 파란 공책 일곱 권을 가져오세요."
            else -> "Tomorrow at three, bring seven blue notebooks."
        }
        val nativeTts = tts ?: return
        val voice = nativeTts.voices?.find { it.name == "dylan.synthetic.$language" }
        Log.i("DylanOfflineVoice", "OWN_VOICES=${nativeTts.voices?.filter { it.name.startsWith("dylan.") }?.map { it.name }} selected=${voice?.name}")
        if (voice == null) return
        nativeTts.voice = voice
        val start = SystemClock.elapsedRealtime()
        val operation = intent.getStringExtra("operation")
        nativeTts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            private var firstPcm = true
            override fun onStart(id: String) { Log.i("DylanOfflineVoice", "CLIENT_START language=$language ms=${SystemClock.elapsedRealtime()-start}") }
            override fun onAudioAvailable(id: String, audio: ByteArray) {
                Log.i("DylanOfflineVoice", "CLIENT_PCM language=$language ms=${SystemClock.elapsedRealtime()-start} bytes=${audio.size}")
                if (firstPcm && operation == "cancelAfterFirst") status.post { nativeTts.stop() }
                firstPcm = false
            }
            override fun onStop(id: String, interrupted: Boolean) { Log.i("DylanOfflineVoice", "CLIENT_STOP language=$language ms=${SystemClock.elapsedRealtime()-start} interrupted=$interrupted") }
            override fun onDone(id: String) { Log.i("DylanOfflineVoice", "CLIENT_DONE language=$language ms=${SystemClock.elapsedRealtime()-start}") }
            @Deprecated("Framework callback") override fun onError(id: String) { Log.e("DylanOfflineVoice", "CLIENT_ERROR language=$language") }
            override fun onError(id: String, code: Int) { Log.e("DylanOfflineVoice", "CLIENT_ERROR language=$language code=$code") }
        })
        val resultName = if (operation?.startsWith("cancel") == true) "cancel-$language" else "result-$language"
        val params = Bundle().apply {
            if (operation == "stream" || operation?.startsWith("cancel") == true) putBoolean("dylan.streaming", true)
        }
        nativeTts.synthesizeToFile(text, params, File(filesDir, "$resultName.wav"), language)
        if (operation == "cancelEarly") status.postDelayed({ nativeTts.stop() }, 500)
        status.text = "${ui("正在離線合成")} $language\n$text\n${voice.name}"
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); runProbe() }
    override fun onDestroy() { tts?.shutdown(); super.onDestroy() }
}
