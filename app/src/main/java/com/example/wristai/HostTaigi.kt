package com.example.wristai

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.example.voiceai.shared.tr
import com.example.wristai.ai.LocalHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * 即時翻譯的「台語（經大D的主機）」：手機的語音辨識沒有台語，所以自己收音、照停頓切句，一句一句送大D的主機
 * （`POST /v1/asr`，Breeze-ASR-26）辨識成中文字，再照平常翻成對方的語言。
 *
 * 限制（畫面上有說明）：每句要等主機，約 2～5 秒才出現；要連得到大D的主機；只能「說台語」，不能翻成台語；
 * 遠距對話（對講機）暫時不能選。
 */
object HostTaigi {
    private const val TAG = "HostTaigi"
    const val TAG_NAN = "nan-TW"
    private const val RATE = 16000

    fun isHostLang(tag: String?) = tag?.lowercase()?.let { it == "nan" || it.startsWith("nan-") || it == "hak" || it.startsWith("hak-") } == true

    /** 能不能用。 */
    enum class Status { CHECKING, READY, NOT_PAIRED, UNREACHABLE, NOT_READY }

    private val _status = MutableStateFlow(Status.CHECKING)
    val status: StateFlow<Status> = _status
    @Volatile private var checkedAt = 0L

    fun statusText(s: Status) = when (s) {
        Status.CHECKING -> "檢查中…".tr
        Status.READY -> "可用".tr
        Status.NOT_PAIRED -> "沒有配對大D的主機".tr
        Status.UNREACHABLE -> "連不到大D的主機".tr
        Status.NOT_READY -> "主機的台語模型還沒準備好".tr
    }

    /** 問主機能不能用（30 秒內問過就不再問，除非 [force]）。 */
    internal fun readiness(reply: JSONObject, language: String): Status {
        val langs = reply.optJSONArray("langs")
        val ready = if (language.startsWith("hak"))
            langs != null && (0 until langs.length()).any { langs.optString(it) == "hak" }
        else reply.optBoolean("ready")
        return if (ready) Status.READY else Status.NOT_READY
    }

    suspend fun refresh(c: Context, force: Boolean = false, language: String = TAG_NAN): Status = withContext(Dispatchers.IO) {
        val hakka = language.startsWith("hak")
        if (!hakka && !force && System.currentTimeMillis() - checkedAt < 30_000 && _status.value != Status.CHECKING) return@withContext _status.value
        val s = if (!LocalHost.configured(c)) Status.NOT_PAIRED else runCatching {
            val conn = (URL(LocalHost.url(c) + "/v1/asr").openConnection() as HttpURLConnection).apply {
                connectTimeout = 4_000; readTimeout = 6_000
                setRequestProperty("Authorization", "Bearer " + LocalHost.token(c))
            }
            try {
                when (conn.responseCode) {
                    200 -> {
                        val reply = JSONObject(conn.inputStream.bufferedReader().readText())
                        readiness(reply, language)
                    }
                    401, 403 -> Status.NOT_PAIRED
                    404 -> Status.NOT_READY   // 舊主機沒有這個功能
                    else -> Status.UNREACHABLE
                }
            } finally { conn.disconnect() }
        }.getOrElse { Status.UNREACHABLE }
        if (hakka) return@withContext s
        checkedAt = System.currentTimeMillis()
        _status.value = s
        s
    }

    /** 一句話 → 主機辨識的文字；失敗丟例外（訊息已是介面文字）。 */
    fun recognize(c: Context, pcm: ShortArray, language: String = TAG_NAN): String {
        val conn = (URL(LocalHost.url(c) + "/v1/asr").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true
            connectTimeout = 5_000; readTimeout = 30_000
            setRequestProperty("Authorization", "Bearer " + LocalHost.token(c))
            setRequestProperty("X-Lang", if (language.startsWith("hak")) "hak" else "nan")
            setRequestProperty("Content-Type", "audio/wav")
        }
        try {
            conn.outputStream.use { it.write(wav(pcm)) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
            val j = runCatching { JSONObject(body) }.getOrNull()
            if (code != 200) {
                if (!language.startsWith("hak")) _status.value = when (code) { 401, 403 -> Status.NOT_PAIRED; 404, 503 -> Status.NOT_READY; else -> _status.value }
                throw IllegalStateException(j?.optString("error")?.ifBlank { null } ?: "大D的主機辨識失敗（{0}）".tr.replace("{0}", code.toString()))
            }
            if (!language.startsWith("hak")) _status.value = Status.READY
            return j?.optString("text").orEmpty().trim()
        } catch (e: java.io.IOException) {
            _status.value = Status.UNREACHABLE
            throw IllegalStateException("連不到大D的主機".tr)
        } finally { conn.disconnect() }
    }

    private fun wav(pcm: ShortArray): ByteArray {
        val data = pcm.size * 2
        val out = ByteArrayOutputStream(44 + data)
        fun i32(v: Int) { out.write(v and 0xff); out.write(v shr 8 and 0xff); out.write(v shr 16 and 0xff); out.write(v shr 24 and 0xff) }
        fun i16(v: Int) { out.write(v and 0xff); out.write(v shr 8 and 0xff) }
        out.write("RIFF".toByteArray()); i32(36 + data); out.write("WAVE".toByteArray())
        out.write("fmt ".toByteArray()); i32(16); i16(1); i16(1); i32(RATE); i32(RATE * 2); i16(2); i16(16)
        out.write("data".toByteArray()); i32(data)
        val b = ByteArray(data)
        for (k in pcm.indices) { b[2 * k] = (pcm[k].toInt() and 0xff).toByte(); b[2 * k + 1] = (pcm[k].toInt() shr 8).toByte() }
        out.write(b)
        return out.toByteArray()
    }

    /**
     * 照停頓切句：音量超過門檻（依背景噪音自動調）算在說話；說話後安靜 0.7 秒就是一句；
     * 一句最長 15 秒（一直說就硬切）、太短（< 0.4 秒）不算。[onSentence] 在收音執行緒叫。
     */
    class Segmenter(private val onSentence: (ShortArray) -> Unit, private val onSpeaking: (Boolean) -> Unit = {}) {
        private val buf = ArrayList<Short>(RATE * 15)
        private var noise = 300.0
        private var speaking = false
        private var quietSamples = 0
        private var pre = ShortArray(0)   // 開口前 0.3 秒（不要切掉第一個字）

        fun push(chunk: ShortArray, n: Int) {
            if (n <= 0) return
            var sum = 0.0
            for (k in 0 until n) { val v = chunk[k].toDouble(); sum += v * v }
            val rms = kotlin.math.sqrt(sum / n)
            if (!speaking) noise = noise * 0.95 + rms * 0.05
            val loud = rms > maxOf(500.0, noise * 3)
            if (!speaking) {
                // 留最近 0.3 秒
                val keep = (RATE * 3 / 10)
                val merged = (pre.asList() + chunk.copyOf(n).asList()).takeLast(keep)
                pre = merged.toShortArray()
                if (loud) { speaking = true; onSpeaking(true); buf.clear(); buf.addAll(pre.asList()); quietSamples = 0 }
                return
            }
            for (k in 0 until n) buf.add(chunk[k])
            quietSamples = if (loud) 0 else quietSamples + n
            if (quietSamples >= RATE * 7 / 10 || buf.size >= RATE * 15) flush()
        }

        /** 停止時：還在說的那句也送出。 */
        fun flush() {
            if (!speaking) return
            speaking = false; onSpeaking(false)
            val trimmed = buf.size - minOf(quietSamples, buf.size)
            val out = buf.subList(0, maxOf(0, trimmed)).toShortArray()
            buf.clear(); quietSamples = 0; pre = ShortArray(0)
            if (out.size >= RATE * 4 / 10) onSentence(out)
        }
    }

    /** 自己開麥克風收音（沒有同時錄音時用）。 */
    class Mic(private val seg: Segmenter) {
        @Volatile private var running = false
        private var record: AudioRecord? = null

        @SuppressLint("MissingPermission")
        fun start(): Boolean {
            val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val r = runCatching {
                AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min * 2, 8192))
            }.getOrNull() ?: return false
            if (r.state != AudioRecord.STATE_INITIALIZED || runCatching { r.startRecording() }.isFailure) {
                r.release()
                return false
            }
            record = r; running = true
            Thread {
                val b = ShortArray(1600)   // 0.1 秒
                while (running) {
                    val n = r.read(b, 0, b.size)
                    if (n < 0) break
                    if (n > 0 && !Speaker.blocksRecognition) seg.push(b, n)
                }
            }.apply { isDaemon = true; name = "host-taigi"; start() }
            return true
        }

        fun stop() {
            running = false
            runCatching { record?.stop() }; runCatching { record?.release() }; record = null
            seg.flush()
        }
    }

    fun log(m: String) = Log.d(TAG, m)
}
