package com.example.wristai

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * 鈴聲與提醒音（2026-12-19 delta「鈴聲／提醒音／對講機」）。
 *
 * - 聲音清單／音符／波形／震動與預設值照 preview（`blue-magpie-preview.html` ringtone 段）：
 *   來電 6（藍鵲鳴唱／山林晨光／溪流／海浪／鑼鼓迎賓／靜音）＋自訂（上傳或錄音）、
 *   訊息 5（藍鵲啾一聲／水滴／木魚／風鈴／靜音）、提醒 6 種可換（平安異常警鈴不能靜音、集合號角、回診叮咚、投票木魚三敲、建議風鈴）。
 * - 合成聲音（正弦／三角／方波＋滑音），不需要音檔；自訂鈴聲用 MediaPlayer 播本機檔案（只存在手機）。
 * - 專屬鈴聲：存「contact → tone」「gid → tone」；來電時 [incomingTone] 依打來的人／群組查表。
 * - 夜間靜音（22:00–08:00）：非緊急訊息／提醒不響（只震動）；家人來電與平安異常照響；平安警鈴不受靜音鈴聲／夜間影響。
 * - 設定存 SharedPreferences `dylan_sounds`（跨裝置同步等 S1 A27）。
 */
object Sounds {
    data class Note(val f: Double, val t: Double, val d: Double, val g: Double = 0.0)
    data class Tone(val id: String, val name: String, val sub: String, val wave: String = "sine", val vol: Double = 0.3, val notes: List<Note> = emptyList())
    data class Remind(val id: String, val name: String, val sub: String, val av: String, val color: String, val def: String, val noSilent: Boolean = false)
    data class Own(val id: String, val name: String, val sub: String, val path: String)

    private fun N(f: Double, t: Double, d: Double, g: Double = 0.0) = Note(f, t, d, g)

    val CALL: List<Tone> = listOf(
        Tone("magpie", "藍鵲鳴唱", "大D 的招牌聲，清亮兩段啾鳴", "triangle", 0.3,
            listOf(N(1318.0, 0.0, 0.14), N(1760.0, 0.13, 0.14), N(2093.0, 0.26, 0.22), N(1760.0, 0.52, 0.14), N(1318.0, 0.65, 0.14), N(1568.0, 0.78, 0.3))),
        Tone("morning", "山林晨光", "五聲音階慢慢爬升，溫柔不吵", "sine", 0.3,
            listOf(N(523.0, 0.0, 0.34), N(659.0, 0.3, 0.34), N(784.0, 0.6, 0.34), N(880.0, 0.9, 0.4), N(784.0, 1.3, 0.34), N(659.0, 1.6, 0.5))),
        Tone("stream", "溪流", "水珠一顆顆跳，輕快", "sine", 0.3,
            listOf(N(1568.0, 0.0, 0.12, 2093.0), N(1318.0, 0.16, 0.12, 1760.0), N(1760.0, 0.32, 0.12, 2349.0), N(1568.0, 0.48, 0.12, 2093.0), N(2093.0, 0.64, 0.2, 2637.0))),
        Tone("wave", "海浪", "低沉的浪一波一波來", "sine", 0.3,
            listOf(N(392.0, 0.0, 0.9, 523.0), N(523.0, 0.95, 0.9, 392.0), N(392.0, 1.9, 0.9, 587.0))),
        Tone("gong", "鑼鼓迎賓", "廟口迎賓的鑼鼓，熱鬧好認", "square", 0.16,
            listOf(N(196.0, 0.0, 0.28), N(262.0, 0.3, 0.28), N(196.0, 0.6, 0.28), N(330.0, 0.9, 0.5), N(262.0, 1.45, 0.28), N(392.0, 1.75, 0.6))),
        Tone("silent", "靜音（只震動）", "不響，只震動提醒"),
    )
    val MSG: List<Tone> = listOf(
        Tone("chirp", "藍鵲啾一聲", "短短兩聲啾", "triangle", 0.3, listOf(N(1760.0, 0.0, 0.1), N(2093.0, 0.11, 0.16))),
        Tone("drop", "水滴", "一滴水落下的聲音", "sine", 0.3, listOf(N(1175.0, 0.0, 0.22, 587.0))),
        Tone("wood", "木魚", "敲一下，沉穩", "sine", 0.3, listOf(N(392.0, 0.0, 0.16), N(392.0, 0.2, 0.2))),
        Tone("chime", "風鈴", "高處輕輕一串", "sine", 0.3, listOf(N(2637.0, 0.0, 0.3), N(2093.0, 0.09, 0.3), N(3136.0, 0.18, 0.42))),
        Tone("silent", "靜音（只震動）", "訊息來只震一下"),
    )
    val REMIND: List<Tone> = listOf(
        Tone("alarm", "警鈴連響", "急促連響，聽到就知道是大事", "square", 0.15,
            listOf(N(988.0, 0.0, 0.16), N(988.0, 0.2, 0.16), N(988.0, 0.4, 0.16), N(988.0, 0.6, 0.16), N(988.0, 0.8, 0.16), N(1318.0, 1.0, 0.4))),
        Tone("horn", "號角集合", "吹號集合，出發的聲音", "triangle", 0.3, listOf(N(392.0, 0.0, 0.3), N(523.0, 0.32, 0.3), N(659.0, 0.64, 0.55))),
        Tone("dingdong", "叮咚提醒", "門鈴式的兩聲，溫和", "sine", 0.3, listOf(N(784.0, 0.0, 0.4), N(659.0, 0.42, 0.6))),
        Tone("wood3", "木魚三敲", "敲三下，截止前提醒", "sine", 0.3, listOf(N(440.0, 0.0, 0.16), N(440.0, 0.26, 0.16), N(440.0, 0.52, 0.26))),
        Tone("chime", "風鈴輕響", "最輕的一聲，有空再看", "sine", 0.3, listOf(N(2637.0, 0.0, 0.3), N(2093.0, 0.09, 0.3), N(3136.0, 0.18, 0.42))),
        Tone("silent", "靜音（只震動）", "不響，只震動"),
    )
    val REMINDS: List<Remind> = listOf(
        Remind("safety", "平安異常", "家人平安出狀況時", "!", "#C62F3B", "alarm", noSilent = true),
        Remind("meet", "集合提醒", "活動集合時間到了", "集", "#2E7D5B", "horn"),
        Remind("care", "回診提醒", "出門與候診提醒", "診", "#17779E", "dingdong"),
        Remind("vote", "投票截止", "截止前私下提醒你", "投", "#B8860B", "wood3"),
        Remind("suggest", "建議卡", "大D 有新建議時", "建", "#525D6E", "chime"),
    )
    val VIB: List<Pair<String, String>> = listOf(
        "rhythm" to "跟隨鈴聲節奏", "strong" to "連震", "light" to "輕震一次", "off" to "不震動",
    )
    val VIB_SUB: List<Pair<String, String>> = listOf(
        "rhythm" to "震動跟隨鈴聲節奏", "strong" to "震動連震", "light" to "震動輕震一次", "off" to "不震動",
    )

    data class State(
        val call: String = "magpie",
        val msg: String = "chirp",
        val remind: Map<String, String> = mapOf("safety" to "alarm", "meet" to "horn", "care" to "dingdong", "vote" to "wood3", "suggest" to "chime"),
        /** key＝"c:<contact>" 或 "g:<gid>" → tone id（"default"＝跟隨預設）。 */
        val targets: Map<String, String> = emptyMap(),
        /** 專屬鈴聲列的名字（顯示用，同步前只在本機）。 */
        val targetLabels: Map<String, String> = emptyMap(),
        val own: List<Own> = emptyList(),
        val vib: String = "rhythm",
        val night: Boolean = true,
        val fade: Boolean = true,
    )

    private const val PREFS = "dylan_sounds"
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var app: Context? = null

    fun init(c: Context) {
        app = c.applicationContext
        if (!loaded) { loaded = true; _state.value = load(c.applicationContext) }
    }
    private var loaded = false

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(c: Context): State {
        val raw = prefs(c).getString("state", null) ?: return State()
        return runCatching {
            val o = JSONObject(raw)
            val remind = mutableMapOf("safety" to "alarm", "meet" to "horn", "care" to "dingdong", "vote" to "wood3", "suggest" to "chime")
            o.optJSONObject("remind")?.let { m -> m.keys().forEach { k -> remind[k] = m.optString(k) } }
            val targets = mutableMapOf<String, String>()
            o.optJSONObject("targets")?.let { m -> m.keys().forEach { k -> targets[k] = m.optString(k) } }
            val labels = mutableMapOf<String, String>()
            o.optJSONObject("targetLabels")?.let { m -> m.keys().forEach { k -> labels[k] = m.optString(k) } }
            val own = mutableListOf<Own>()
            o.optJSONArray("own")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val x = arr.optJSONObject(i) ?: continue
                    val p = x.optString("path")
                    if (p.isNotBlank() && File(p).exists()) own += Own(x.optString("id"), x.optString("name"), x.optString("sub"), p)
                }
            }
            State(
                call = o.optString("call", "magpie"), msg = o.optString("msg", "chirp"), remind = remind,
                targets = targets, targetLabels = labels, own = own,
                vib = o.optString("vib", "rhythm"), night = o.optBoolean("night", true), fade = o.optBoolean("fade", true),
            )
        }.getOrDefault(State())
    }

    private fun persist(s: State) {
        val c = app ?: return
        val o = JSONObject()
            .put("call", s.call).put("msg", s.msg)
            .put("remind", JSONObject(s.remind as Map<*, *>))
            .put("targets", JSONObject(s.targets as Map<*, *>))
            .put("targetLabels", JSONObject(s.targetLabels as Map<*, *>))
            .put("vib", s.vib).put("night", s.night).put("fade", s.fade)
        o.put("own", JSONArray().apply { s.own.forEach { t -> put(JSONObject().put("id", t.id).put("name", t.name).put("sub", t.sub).put("path", t.path)) } })
        prefs(c).edit().putString("state", o.toString()).apply()
    }

    fun update(block: (State) -> State) {
        val next = block(_state.value)
        _state.value = next
        persist(next)
    }

    // ---------------- 查名字／選聲音 ----------------

    fun callTones(s: State = _state.value): List<Tone> = CALL + s.own.map { Tone(it.id, it.name, it.sub, "file", 0.3) }
    fun toneOf(kind: String, id: String, s: State = _state.value): Tone {
        val list = when (kind) { "call" -> callTones(s); "msg" -> MSG; "remind" -> REMIND; else -> CALL }
        return list.firstOrNull { it.id == id } ?: list.first()
    }
    fun toneName(kind: String, id: String): String = toneOf(kind, id).name
    fun callName(c: Context? = null): String = toneName("call", _state.value.call)

    fun ownOf(s: State, id: String): Own? = s.own.firstOrNull { it.id == id }

    /** 這通來電用哪個鈴聲（contact 優先，其次群組）；回 (toneId, 是否專屬, 是否家人)。 */
    fun incomingChoice(from: String?, gid: String?, groupKind: String?): Triple<String, Boolean, Boolean> {
        val s = _state.value
        val family = groupKind == "family"
        val keyC = from?.let { "c:$it" }
        val keyG = gid?.let { "g:$it" }
        val tC = keyC?.let { s.targets[it] }?.takeIf { it != "default" && it != null }
        val tG = keyG?.let { s.targets[it] }?.takeIf { it != "default" && it != null }
        val t = tC ?: tG
        return Triple(t ?: s.call, t != null, family)
    }
    fun targetKeyLabel(s: State, key: String): String? = s.targetLabels[key]

    fun inQuietHours(nowMs: Long = System.currentTimeMillis()): Boolean {
        val h = java.util.Calendar.getInstance().apply { timeInMillis = nowMs }.get(java.util.Calendar.HOUR_OF_DAY)
        return h >= 22 || h < 8
    }

    // ---------------- 播放 ----------------

    private val lock = Any()
    /** 每次播放遞增；舊的播放執行緒看到編號不同就自己收掉（不再用會被重設的 boolean，否則舊執行緒會繼續響）。 */
    @Volatile private var gen = 0L
    @Volatile private var liveTrack: AudioTrack? = null
    private var worker: Thread? = null
    private var mp: MediaPlayer? = null
    private var vib: Vibrator? = null
    private var ringback: ToneGenerator? = null

    private fun vibOf(c: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java)

    private fun vibratePattern(c: Context, mode: String, loop: Boolean) {
        if (mode == "off") return
        val v = vibOf(c) ?: return
        vib = v
        val pat: LongArray = when (mode) {
            "strong" -> longArrayOf(0, 220, 90, 220, 90, 220, if (loop) 900 else 0)
            "light" -> longArrayOf(0, 90)
            else -> longArrayOf(0, 140, 80, 140, if (loop) 900 else 0)
        }
        if (loop && mode != "light") runCatching { v.vibrate(VibrationEffect.createWaveform(pat, 0)) }
        else runCatching { v.vibrate(VibrationEffect.createWaveform(pat.dropLast(if (pat.last() == 0L) 1 else 0).toLongArray(), -1)) }
    }

    /** 把 tones 的 notes 合成 PCM 16-bit mono。 */
    private fun synth(tone: Tone, gainRamp: Boolean): ByteArray {
        val sr = 22050
        val end = tone.notes.maxOfOrNull { it.t + it.d }?.plus(0.15) ?: 0.2
        val n = (end * sr).toInt().coerceAtLeast(1)
        val buf = FloatArray(n)
        val vol = tone.vol
        for (nt in tone.notes) {
            val s0 = (nt.t * sr).toInt(); val len = (nt.d * sr).toInt()
            if (len <= 0) continue
            var phase = 0.0
            val attack = 0.015 * sr
            for (i in 0 until len) {
                val idx = s0 + i
                if (idx >= n) break
                val p = i.toDouble() / len
                val f = if (nt.g > 0.0) nt.f * (nt.g / nt.f).pow(p) else nt.f
                phase += f / sr
                val ph = phase - kotlin.math.floor(phase)
                val wave = when (tone.wave) {
                    "triangle" -> (2.0 / PI) * asin(sin(2 * PI * ph))
                    "square" -> sign(sin(2 * PI * ph))
                    else -> sin(2 * PI * ph)
                }
                val env = if (i < attack) i / attack else exp(ln(0.001) * ((i - attack) / (len - attack).coerceAtLeast(1.0)))
                buf[idx] += (wave * env * vol).toFloat()
            }
        }
        if (gainRamp) {
            val fadeLen = (2.4 * sr).toInt().coerceAtMost(n)
            for (i in 0 until fadeLen) { val g = 0.25 + 0.75 * i / fadeLen; buf[i] *= g.toFloat() }
        }
        val out = ByteArray(n * 2)
        for (i in 0 until n) {
            val v = (buf[i].coerceIn(-0.98f, 0.98f) * 32767f).toInt()
            out[i * 2] = (v and 0xff).toByte()
            out[i * 2 + 1] = ((v shr 8) and 0xff).toByte()
        }
        return out
    }

    private fun playPcm(c: Context, tone: Tone, usage: Int, loop: Boolean, gainRamp: Boolean, pauseAfterMs: Long = 0) {
        val pcm = synth(tone, gainRamp)
        val sr = 22050
        val my = gen
        worker = Thread {
            val attrs = AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            val fmt = AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
            val track = runCatching {
                AudioTrack.Builder().setAudioAttributes(attrs).setAudioFormat(fmt)
                    .setBufferSizeInBytes(maxOf(pcm.size, AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT) * 2))
                    .setTransferMode(AudioTrack.MODE_STATIC).build()
            }.getOrNull() ?: return@Thread
            liveTrack = track
            try {
                if (gen != my) return@Thread
                track.write(pcm, 0, pcm.size)
                track.play()
                val durMs = pcm.size / 2 * 1000L / sr
                var wait = durMs + 30
                while (gen == my) {
                    if (!loop) { Thread.sleep(wait); break }
                    var slept = 0L
                    val target = durMs + pauseAfterMs
                    while (slept < target && gen == my) { Thread.sleep(50); slept += 50 }
                    if (gen != my) break
                    track.stop(); track.reloadStaticData(); track.play()
                }
            } catch (_: Exception) {
            } finally {
                if (liveTrack === track) liveTrack = null
                runCatching { track.stop(); track.release() }
            }
        }.also { it.isDaemon = true; it.start() }
    }

    private fun playFile(c: Context, own: Own, usage: Int, loop: Boolean, gainRamp: Boolean) {
        val p = MediaPlayer()
        val fileGen = gen
        p.setAudioAttributes(AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        p.setDataSource(own.path)
        p.isLooping = loop
        if (gainRamp) {
            p.setVolume(0.25f, 0.25f)
            if (gen != fileGen) return
            var v = 0.25f
            val h = android.os.Handler(android.os.Looper.getMainLooper())
            val myGen = gen
            val r = object : Runnable {
                override fun run() {
                    if (gen != myGen || mp !== p) return
                    v = (v + 0.13f).coerceAtMost(1f)
                    runCatching { p.setVolume(v, v) }
                    if (v < 1f && gen == myGen) h.postDelayed(this, 700)
                }
            }
            h.postDelayed(r, 700)
        }
        p.start()
        mp = p
        if (!loop) {
            val myGen = gen
            Thread { runCatching { Thread.sleep(8000); if (gen == myGen && mp === p) stop() }; }.also { it.isDaemon = true; it.start() }
        }
    }

    /** 停止所有播放／震動（立刻停掉 AudioTrack，並讓舊的播放執行緒失效）。 */
    fun stop() {
        synchronized(lock) {
            gen += 1
            runCatching { liveTrack?.pause(); liveTrack?.flush(); liveTrack?.stop(); liveTrack?.release() }
            liveTrack = null
            runCatching { mp?.stop(); mp?.release() }; mp = null
            runCatching { vib?.cancel() }
            app?.let { runCatching { vibOf(it)?.cancel() } }
            vib = null
            val t = worker; worker = null
            runCatching { t?.join(300) }
        }
    }

    fun stopRingback() { runCatching { ringback?.stopTone(); ringback?.release() }; ringback = null }

    /** 試聽（點列就試聽並選定）。 */
    fun preview(c: Context, kind: String, toneId: String) {
        init(c)
        stop()
        val s = _state.value
        val tone = toneOf(kind, toneId, s)
        val usage = if (kind == "call") AudioAttributes.USAGE_NOTIFICATION_RINGTONE else AudioAttributes.USAGE_NOTIFICATION
        ownOf(s, toneId)?.let { own -> playFile(c, own, usage, loop = false, gainRamp = false); return }
        if (tone.notes.isEmpty()) { vibratePattern(c, s.vib, loop = false); return }
        vibratePattern(c, s.vib, loop = false)
        playPcm(c, tone, usage, loop = false, gainRamp = kind == "call" && s.fade)
    }

    /** 來電鈴聲（循環、可淡入、依震動模式；夜間非家人只震動、平安警鈴不受影響）。回傳實際播放的 tone id（""＝只有震動）。 */
    fun startIncoming(c: Context, from: String?, gid: String?, groupKind: String?): String {
        init(c)
        stop()
        val s = _state.value
        val (id, _, family) = incomingChoice(from, gid, groupKind)
        val quiet = s.night && inQuietHours()
        if (quiet && !family) { vibratePattern(c, s.vib, loop = true); return "" }
        ownOf(s, id)?.let { own ->
            vibratePattern(c, s.vib, loop = true)
            playFile(c, own, AudioAttributes.USAGE_NOTIFICATION_RINGTONE, loop = true, gainRamp = s.fade)
            return id
        }
        val tone = toneOf("call", id, s)
        vibratePattern(c, s.vib, loop = true)
        if (tone.notes.isNotEmpty()) playPcm(c, tone, AudioAttributes.USAGE_NOTIFICATION_RINGTONE, loop = true, gainRamp = s.fade, pauseAfterMs = 900)
        return if (tone.notes.isEmpty()) "" else id
    }

    /** 提醒音（平安異常：不看夜間、不看靜音；其他：夜間只震動、靜音鈴聲只震動）。 */
    fun playRemind(c: Context, remindId: String) {
        init(c)
        stop()
        val s = _state.value
        val r = REMINDS.firstOrNull { it.id == remindId } ?: return
        val id = s.remind[remindId] ?: r.def
        if (r.noSilent) {
            val tone = toneOf("remind", id.takeIf { it != "silent" } ?: "alarm", s)
            vibratePattern(c, "strong", loop = false)
            playPcm(c, tone, AudioAttributes.USAGE_ALARM, loop = false, gainRamp = false)
            return
        }
        if (s.night && inQuietHours()) { vibratePattern(c, s.vib, loop = false); return }
        val tone = toneOf("remind", id, s)
        vibratePattern(c, s.vib, loop = false)
        if (tone.notes.isNotEmpty()) playPcm(c, tone, AudioAttributes.USAGE_NOTIFICATION, loop = false, gainRamp = false)
    }

    fun playMsg(c: Context) {
        init(c)
        stop()
        val s = _state.value
        if (s.night && inQuietHours()) { vibratePattern(c, s.vib, loop = false); return }
        val tone = toneOf("msg", s.msg, s)
        vibratePattern(c, s.vib, loop = false)
        if (tone.notes.isNotEmpty()) playPcm(c, tone, AudioAttributes.USAGE_NOTIFICATION, loop = false, gainRamp = false)
    }

    /** 撥號中回鈴音（嘟——嘟——）。 */
    fun startRingback() {
        stopRingback()
        ringback = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 60) }.getOrNull()
        runCatching { ringback?.startTone(ToneGenerator.TONE_SUP_RINGTONE) }
    }

    /** 對講機嗶聲：single＝按下（高）、release＝放開（兩聲）。 */
    fun pttBeep(c: Context, release: Boolean) {
        Thread {
            val g = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }.getOrNull() ?: return@Thread
            try {
                if (release) {
                    g.startTone(ToneGenerator.TONE_PROP_BEEP, 100); Thread.sleep(160)
                    g.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
                } else g.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
                Thread.sleep(260)
            } finally { runCatching { g.release() } }
        }.also { it.isDaemon = true; it.start() }
    }

    /** 上傳音檔（SAF）：複製到 app 私有資料夾，加入自訂鈴聲並設為預設。回錯誤字或 null。 */
    fun importOwn(c: Context, uri: android.net.Uri, displayName: String?): String? {
        init(c)
        return runCatching {
            val name = (displayName ?: "鈴聲").substringBeforeLast('.').take(24).ifBlank { "鈴聲" }
            val ext = (displayName ?: "").substringAfterLast('.', "mp3").lowercase().take(5)
            val f = File(c.filesDir, "own_${System.currentTimeMillis()}.$ext")
            c.contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } } ?: error("開不了檔案")
            val id = "own" + System.currentTimeMillis()
            update { s -> s.copy(own = s.own + Own(id, name, "你上傳的音檔，只存在這支手機", f.absolutePath), call = id) }
            null
        }.getOrElse { "讀不到這個音檔" }
    }

    /** 錄音檔存好後加入：name 例如「我錄的聲音」。 */
    fun addRecorded(c: Context, file: File, name: String = "我錄的聲音") {
        init(c)
        val id = "own" + System.currentTimeMillis()
        update { s -> s.copy(own = s.own + Own(id, name, "剛剛錄的，只存在這支手機", file.absolutePath), call = id) }
    }

    fun deleteOwn(c: Context, id: String) {
        init(c)
        update { s ->
            val gone = s.own.firstOrNull { it.id == id }
            gone?.let { runCatching { File(it.path).delete() } }
            s.copy(own = s.own.filter { it.id != id }, call = if (s.call == id) "magpie" else s.call,
                targets = s.targets.mapValues { if (it.value == id) "default" else it.value }.filterValues { it != "default" })
        }
    }
}
