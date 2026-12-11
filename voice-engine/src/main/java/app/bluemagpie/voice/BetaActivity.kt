package app.bluemagpie.voice

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.*
import android.speech.tts.*
import android.text.InputFilter
import android.view.View
import android.widget.*
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import org.json.JSONObject

class BetaActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val translations by lazy { JSONObject(assets.open("i18n/strings.json").bufferedReader().use { it.readText() }) }
    private fun ui(key: String) = translations.optJSONObject(key)?.optString(Locale.getDefault().language)?.takeIf { it.isNotEmpty() } ?: key
    private lateinit var status: TextView
    private lateinit var inventory: TextView
    private lateinit var input: EditText
    private lateinit var language: Spinner
    private lateinit var profile: Spinner
    private lateinit var consent: CheckBox
    private val controls = mutableListOf<View>()
    private val preferences by lazy { getSharedPreferences("voice-beta", MODE_PRIVATE) }
    private var tts: TextToSpeech? = null
    private var player: MediaPlayer? = null
    private var recording: VoiceRecording? = null
    private var processing = false
    @Volatile private var stopping = false
    @Volatile private var closed = false
    private var started = 0L
    private var lastOutput: File? = null
    private var pendingOutput: File? = null
    private var systemEngine: String? = null
    private var ttsReady = false
    private var boundProfile = 0
    private var pendingGenerate = false
    private val tags = listOf("zh", "en", "ko")
    private fun sample() = when (tags[language.selectedItemPosition]) {
        "zh" -> "明天下午三點，請帶七本藍色筆記本。"
        "ko" -> "내일 오후 세 시에 파란 공책 일곱 권을 가져오세요."
        else -> "Tomorrow at three, bring seven blue notebooks."
    }
    private fun setBusy(value: Boolean) {
        processing = value
        controls.forEach { it.isEnabled = !value && recording == null }
    }
    private fun message(key: String) { status.text = ui(key) }
    private val tick = object : Runnable {
        override fun run() {
            if (processing || recording != null) {
                val state = if (recording != null) "正在錄音" else if (stopping) "正在結束處理" else "正在產生音檔"
                status.text = "${ui(state)} ${(SystemClock.elapsedRealtime() - started) / 1000}s"
                if (stopping && !VoiceNativeRuntime.busy && SystemClock.elapsedRealtime() - started > 1000) {
                    stopping = false; setBusy(false); message("已停止")
                }
            }
            handler.postDelayed(this, 250)
        }
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 24, 24, 24) }
        fun label(value: String) = TextView(this).apply { text = value; layout.addView(this) }
        fun button(key: String, action: () -> Unit) = Button(this).apply {
            text = ui(key); setOnClickListener { action() }; layout.addView(this); controls += this
        }
        val version = packageManager.getPackageInfo(packageName, 0)
        label("${ui("大D 聲線內測")} ${version.versionName} (${version.longVersionCode})").textSize = 22f
        label(ui("離線整句試聽，產生聲音需要等待；尚未接入通話。"))
        inventory = label(""); status = label(ui("準備中"))
        language = Spinner(this).apply {
            adapter = ArrayAdapter(this@BetaActivity, android.R.layout.simple_spinner_dropdown_item, listOf("中文", "English", "한국어"))
            layout.addView(this); controls += this
        }
        profile = Spinner(this).apply {
            adapter = ArrayAdapter(this@BetaActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf(ui("合成測試聲線"), ui("我的聲線"), ui("系統離線音色")))
            layout.addView(this); controls += this
        }
        input = EditText(this).apply {
            minLines = 3; maxLines = 6; filters = arrayOf(InputFilter.LengthFilter(200))
            hint = ui("輸入短句，最多 200 字"); layout.addView(this); controls += this
        }
        button("填入測試句") { input.setText(sample()) }
        button("產生音檔") { generate() }
        button("試聽最近結果") { play() }
        Button(this).apply { text = ui("停止"); setOnClickListener { stop() }; layout.addView(this) }
        button("儲存最近音檔") {
            if (lastOutput?.isFile != true) message("還沒有可試聽的音檔") else startActivityForResult(
                Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/wav")
                    .putExtra(Intent.EXTRA_TITLE, lastOutput!!.name), 22)
        }
        label(ui("本人聲線"))
        consent = CheckBox(this).apply { text = ui("我有權使用這段聲音，允許在本機製作聲線。"); layout.addView(this); controls += this }
        button("錄製參考聲音") { record() }
        button("建立我的聲線") { cloneVoice() }
        button("刪除本機聲線資料") { removePersonalData() }
        label(ui("錄音請持續 3 至 15 秒，讀一小段完整句子。錄音與結果只留在本機。"))
        label(ui("好友分享與 Mac 轉檔正在準備，這版不會上傳錄音。"))
        setContentView(ScrollView(this).apply { addView(layout) })
        input.setText(sample())
        language.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) { input.setText(sample()) }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        lastOutput = preferences.getString("lastOutput", null)?.let { File(filesDir, it) }?.takeIf { it.isFile }
        bindTts(packageName); refreshInventory(); handler.post(tick)
    }
    private fun refreshInventory() {
        val ready = listOf("qwen-tokenizer-12hz-Q4_K_M.gguf", "qwen-talker-0.6b-base-Q4_K_M.gguf").all { File(filesDir, "models/$it").isFile }
        val own = File(filesDir, "voices/own.bin").isFile
        inventory.text = "${ui(if (ready) "共用模型已就緒" else "尚未安裝共用模型")} · ${ui(if (own) "我的聲線已就緒" else "尚未建立我的聲線") }"
    }
    private fun bindTts(engine: String) {
        ttsReady = false; tts?.shutdown()
        tts = TextToSpeech(this, { code -> handler.post {
            ttsReady = code == TextToSpeech.SUCCESS
            if (ttsReady) {
                if (systemEngine == null) systemEngine = tts?.engines?.firstOrNull { it.name != packageName }?.name
                installListener(); message("已就緒")
                if (pendingGenerate) { pendingGenerate = false; setBusy(false); generate() }
            } else { pendingGenerate = false; boundProfile = -1; setBusy(false); message("音色引擎無法啟動") }
        } }, engine)
    }
    private fun installListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {}
            override fun onDone(id: String) { handler.post {
                if (closed) return@post
                if (!stopping) {
                    lastOutput = pendingOutput?.takeIf { it.length() > 44 }
                    lastOutput?.let { preferences.edit().putString("lastOutput", it.name).apply() }
                    setBusy(false); message("音檔已完成，可以試聽")
                }
            } }
            @Deprecated("Framework callback") override fun onError(id: String) { handler.post { setBusy(false); message("音檔產生失敗，請確認模型與音色") } }
            override fun onStop(id: String, interrupted: Boolean) { handler.post { stopping = true } }
        })
    }
    private fun generate() {
        if (input.text.isBlank()) { message("請輸入要朗讀的文字"); return }
        if (profile.selectedItemPosition != boundProfile) {
            val target = if (profile.selectedItemPosition == 2) systemEngine else packageName
            if (target == null) { message("找不到已安裝的系統離線音色"); return }
            boundProfile = profile.selectedItemPosition; pendingGenerate = true
            started = SystemClock.elapsedRealtime(); setBusy(true); bindTts(target); return
        }
        if (!ttsReady) { message("準備中"); return }
        val tag = tags[language.selectedItemPosition]
        val own = profile.selectedItemPosition == 1
        val selected = tts?.voices?.firstOrNull {
            if (profile.selectedItemPosition == 2) !it.isNetworkConnectionRequired && (it.locale.language == tag || tag == "zh" && it.locale.language == "cmn")
            else it.name == "dylan.${if (own) "own" else "synthetic"}.$tag"
        }
        if (selected == null) {
            message(if (profile.selectedItemPosition == 2) "找不到已安裝的系統離線音色" else if (own) "尚未建立我的聲線" else "尚未安裝合成測試聲線"); return
        }
        player?.release(); player = null; tts!!.voice = selected
        pendingOutput = File(filesDir, "voice-${System.currentTimeMillis()}.wav")
        stopping = false; started = SystemClock.elapsedRealtime(); setBusy(true)
        if (tts!!.synthesizeToFile(input.text.toString(), Bundle(), pendingOutput!!, "beta-${System.nanoTime()}") != TextToSpeech.SUCCESS) {
            setBusy(false); message("音檔產生失敗，請確認模型與音色")
        }
    }
    private fun play() {
        val file = lastOutput?.takeIf { it.isFile } ?: run { message("還沒有可試聽的音檔"); return }
        player?.release()
        runCatching { player = MediaPlayer().apply { setDataSource(file.path); prepare(); start() }; message("正在試聽") }.onFailure { message("音檔無法播放") }
    }
    private fun stop() {
        pendingGenerate = false
        player?.release(); player = null
        if (recording != null) { recording?.stop(); return }
        if (processing) { stopping = true; tts?.stop() } else message("已停止")
    }
    private fun record() {
        if (!consent.isChecked) { message("請先確認本人聲音授權"); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 21); return
        }
        player?.release(); player = null
        val file = File(filesDir, "reference-${System.currentTimeMillis()}.wav")
        started = SystemClock.elapsedRealtime(); recording = VoiceRecording(); setBusy(false)
        recording!!.start(file) { result -> handler.post {
            if (closed) return@post
            recording = null; setBusy(false)
            result.onSuccess { preferences.edit().putString("reference", it.name).apply(); message("參考錄音已儲存，可以建立聲線") }
                .onFailure { message("錄音失敗，請錄滿 3 秒並確認麥克風權限") }
        } }
    }
    private fun cloneVoice() {
        if (!consent.isChecked) { message("請先確認本人聲音授權"); return }
        val reference = preferences.getString("reference", null)?.let { File(filesDir, it) }?.takeIf { it.isFile }
            ?: run { message("請先錄製參考聲音"); return }
        AlertDialog.Builder(this).setTitle(ui("建立我的聲線")).setMessage(ui("將在本機處理錄音，需要等待。舊錄音與聲線版本會保留。"))
            .setNegativeButton(ui("取消"), null).setPositiveButton(ui("開始")) { _, _ ->
                stopping = false; started = SystemClock.elapsedRealtime(); setBusy(true)
                Thread {
                    val result = runCatching { synchronized(VoiceNativeRuntime.lock) {
                        VoiceNativeRuntime.busy = true
                        try {
                            val directory = File(filesDir, "voices").apply { mkdirs() }
                            val version = File(directory, "own-${System.currentTimeMillis()}.bin")
                            check(VoiceNativeRuntime.obtain(filesDir).extractSpeakerEmbedding(reference.path, version.path))
                            check(version.length() == 4096L)
                            check(!stopping && !closed) { "Cancelled" }
                            val active = File(directory, "own.bin")
                            if (active.isFile) active.copyTo(File(directory, "own-history-${System.nanoTime()}.bin"))
                            val incoming = File(directory, "own-incoming-${System.nanoTime()}.bin")
                            version.copyTo(incoming)
                            Files.move(incoming.toPath(), active.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                        } finally { VoiceNativeRuntime.busy = false }
                    } }
                    handler.post {
                        if (closed) return@post
                        setBusy(false); refreshInventory()
                        result.onSuccess { sendBroadcast(Intent(TextToSpeech.Engine.ACTION_TTS_DATA_INSTALLED)); profile.setSelection(1); message("我的聲線已就緒") }
                            .onFailure { message(if (stopping) "已停止" else "聲線建立失敗，請確認模型與錄音") }
                        stopping = false
                    }
                }.start()
            }.show()
    }
    private fun removePersonalData() {
        if (VoiceNativeRuntime.busy) { message("正在結束處理"); return }
        AlertDialog.Builder(this).setTitle(ui("刪除本機聲線資料"))
            .setMessage(ui("刪除本機參考錄音、我的聲線與歷史版本，並移除系統音色。共用模型和試聽結果會保留。"))
            .setNegativeButton(ui("取消"), null).setPositiveButton(ui("刪除")) { _, _ ->
                val references = filesDir.listFiles()?.filter { it.name.startsWith("reference-") && it.extension == "wav" }.orEmpty()
                val voices = File(filesDir, "voices").listFiles()?.filter { it.name.startsWith("own") && it.extension == "bin" }.orEmpty()
                val removed = (references + voices).map { it.delete() }.all { it }
                if (removed) preferences.edit().remove("reference").apply()
                sendBroadcast(Intent(TextToSpeech.Engine.ACTION_TTS_DATA_INSTALLED)); refreshInventory()
                message(if (removed) "已刪除" else "刪除失敗")
            }.show()
    }
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 22 && result == RESULT_OK) runCatching {
            val uri = requireNotNull(data?.data)
            contentResolver.openOutputStream(uri).use { output -> requireNotNull(output); lastOutput!!.inputStream().use { it.copyTo(output) } }
            message("音檔已儲存")
        }.onFailure { message("音檔儲存失敗") }
    }
    override fun onDestroy() {
        closed = true; stopping = true
        handler.removeCallbacksAndMessages(null); recording?.stop(); player?.release(); tts?.shutdown()
        super.onDestroy()
    }
}
