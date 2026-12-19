package com.example.wristai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.example.voiceai.talkcore.StickerGenJob
import com.example.voiceai.talkcore.StickerGenRoutes
import com.example.voiceai.talkcore.StickerGenRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/** 引擎回傳：圖片檔＋這筆用什麼模型（每筆生成記錄都要寫模型）。 */
data class StickerOutput(val files: List<File>, val model: String)

/**
 * 貼圖生成引擎接口（Dylan 2026-12-19：生成路線＝**兩段式**——先用大D 伺服器限量生成，額度用完改自備金鑰）。
 * 接哪個引擎由 [StickerGenQueue.runAuto] 依 [StickerGenRoutes.choose] 決定；引擎自己回報 name／model。
 */
interface StickerEngine {
    val name: String
    val model: String
    suspend fun generate(context: Context, job: StickerGenJob, outDir: File): StickerOutput
}

/**
 * 佔位測試引擎（僅開發／驗介面用）：不連網、不呼叫 AI，只畫「測試圖・引擎未定案」512×512 卡。
 * 正式兩段式路線不會用到它。
 */
object PlaceholderStickerEngine : StickerEngine {
    override val name = "測試引擎（佔位）"
    override val model = "placeholder-test-v0（測試用）"
    override suspend fun generate(context: Context, job: StickerGenJob, outDir: File): StickerOutput = withContext(Dispatchers.IO) {
        outDir.mkdirs()
        val files = (1..job.count).map { i ->
            val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawRoundRect(RectF(28f, 28f, 484f, 484f), 56f, 56f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFFCF3") })
            c.drawRoundRect(RectF(28f, 28f, 484f, 484f), 56f, 56f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E7DCC2"); style = Paint.Style.STROKE; strokeWidth = 6f })
            val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1F2233"); textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            ink.textSize = 56f
            c.drawText(job.prompt.trim().take(6), 256f, 230f, ink)
            ink.textSize = 34f
            c.drawText("${i}/${job.count}", 256f, 300f, ink)
            ink.textSize = 26f
            ink.color = Color.parseColor("#6B6B63")
            c.drawText("測試圖・引擎未定案", 256f, 360f, ink)
            val f = File(outDir, "$i.png")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            f
        }
        StickerOutput(files, model)
    }
}

/**
 * 第一段：大D 伺服器限量生成（S1 A13 端點，尚未部署 → 會丟出「伺服器貼圖生成尚未上線」讓兩段式退回自備金鑰）。
 * 流程：POST /v1/accounts/stickers/generate {prompt,count} → 輪詢 GET .../generate/<id> → 下載 .../file/<file_id>。
 */
object ServerQuotaStickerEngine : StickerEngine {
    override val name = "大D 伺服器（限量）"
    override val model = "server-quota"
    override suspend fun generate(context: Context, job: StickerGenJob, outDir: File): StickerOutput = withContext(Dispatchers.IO) {
        val secret = AccountStore.deviceSecret(context) ?: throw IllegalStateException("尚未登入帳號，大D 伺服器生成不能用")
        outDir.mkdirs()
        val created = AccountClient.stickerGenerate(secret, job.prompt, job.count)
        val id = created.optString("id").ifBlank { throw IllegalStateException("伺服器沒有回生成編號") }
        var model = created.optString("model").ifBlank { model }
        var status = created.optString("status")
        var files = emptyList<String>()
        var error = ""
        var tries = 0
        while (tries++ < 60) {
            if (status == "done") break
            if (status == "failed") { error = created.optString("error").ifBlank { "伺服器生成失敗" }; break }
            delay(2000)
            val st = AccountClient.stickerGenerateStatus(secret, id)
            status = st.optString("status")
            model = st.optString("model").ifBlank { model }
            error = st.optString("error")
            val arr: JSONArray? = st.optJSONArray("files")
            if (arr != null) files = (0 until arr.length()).map { i ->
                val el = arr.opt(i)
                if (el is JSONObject) el.optString("id") else el?.toString().orEmpty()
            }.filter { it.isNotBlank() }
        }
        if (status != "done" || files.isEmpty()) throw IllegalStateException(error.ifBlank { "伺服器生成逾時" })
        val out = files.mapIndexed { i, fid ->
            val f = File(outDir, "${i + 1}.png")
            if (!AccountClient.stickerGenerateFile(secret, id, fid, f)) throw IllegalStateException("下載生成貼圖失敗")
            f
        }
        StickerOutput(out, model)
    }
}

/** 第二段：自備金鑰（Gemini 圖片模型；使用者自己的 key，存在設定裡，不外流）。 */
object ByoKeyStickerEngine : StickerEngine {
    override val name = "自備金鑰（Gemini）"
    override val model = "gemini-2.5-flash-image（自備金鑰）"
    override suspend fun generate(context: Context, job: StickerGenJob, outDir: File): StickerOutput = withContext(Dispatchers.IO) {
        val key = Settings.geminiKey(context).trim()
        if (key.isBlank()) throw IllegalStateException("尚未設定自備金鑰")
        outDir.mkdirs()
        val files = (1..job.count).map { i ->
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts",
                    JSONArray().put(JSONObject().put("text", job.prompt)))))
                .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("IMAGE")))
            val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-image:generateContent?key=$key")
                .openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; connectTimeout = 10_000; readTimeout = 90_000
                doOutput = true; setRequestProperty("Content-Type", "application/json")
            }
            val text: String
            try {
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code !in 200..299) throw IllegalStateException("Gemini 產生失敗（$code）")
                text = raw
            } finally { conn.disconnect() }
            val parts = JSONObject(text).optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts")
            var b64 = ""
            if (parts != null) for (k in 0 until parts.length()) {
                val inline = parts.optJSONObject(k)?.optJSONObject("inlineData") ?: parts.optJSONObject(k)?.optJSONObject("inline_data")
                val d = inline?.optString("data").orEmpty()
                if (d.isNotBlank()) { b64 = d; break }
            }
            if (b64.isBlank()) throw IllegalStateException("Gemini 沒有回傳圖片")
            val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
            val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IllegalStateException("Gemini 回傳的圖讀不出來")
            val canvas = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
            val c = Canvas(canvas)
            val scale = minOf(472f / src.width, 472f / src.height)
            val w = src.width * scale; val h = src.height * scale
            c.drawBitmap(src, null, RectF((512 - w) / 2, (512 - h) / 2, (512 + w) / 2, (512 + h) / 2),
                Paint(Paint.FILTER_BITMAP_FLAG))
            src.recycle()
            val f = File(outDir, "$i.png")
            f.outputStream().use { canvas.compress(Bitmap.CompressFormat.PNG, 100, it) }
            canvas.recycle()
            f
        }
        StickerOutput(files, model)
    }
}

/** 本機生成佇列（filesDir/sticker_gen/jobs.json）：排隊／生成中／完成／失敗＋每筆引擎與模型。 */
object StickerGenQueue {
    private fun dir(c: Context) = File(c.filesDir, "sticker_gen").apply { mkdirs() }
    private fun file(c: Context) = File(dir(c), "jobs.json")

    fun list(c: Context): List<StickerGenJob> = runCatching { StickerGenRules.decode(file(c).readText()) }.getOrDefault(emptyList())
    private fun save(c: Context, jobs: List<StickerGenJob>) { runCatching { file(c).writeText(StickerGenRules.encode(jobs)) } }
    fun jobDir(c: Context, id: String) = File(dir(c), id).apply { mkdirs() }
    fun images(c: Context, id: String): List<File> = jobDir(c, id).listFiles()
        ?.filter { it.extension.lowercase() == "png" }
        ?.sortedBy { it.nameWithoutExtension.toIntOrNull() ?: 0 }.orEmpty()

    fun add(c: Context, prompt: String, count: Int): StickerGenJob {
        require(StickerGenRules.validPrompt(prompt) && StickerGenRules.validCount(count))
        val job = StickerGenJob(UUID.randomUUID().toString(), prompt.trim(), count, "queued", "", "", System.currentTimeMillis())
        save(c, list(c) + job)
        return job
    }
    fun update(c: Context, job: StickerGenJob) { save(c, list(c).map { if (it.id == job.id) job else it }) }
    fun remove(c: Context, id: String) {
        save(c, list(c).filterNot { it.id == id })
        runCatching { jobDir(c, id).deleteRecursively() }
    }
    fun clearImages(c: Context, id: String) { runCatching { jobDir(c, id).listFiles()?.forEach { it.delete() } } }

    /** 跑指定引擎一筆：queued → running → done／failed；引擎與模型寫進這筆記錄。 */
    suspend fun run(c: Context, job: StickerGenJob, engine: StickerEngine): StickerGenJob {
        var cur = job.copy(status = "running", engine = engine.name, model = engine.model, error = "")
        update(c, cur)
        cur = try {
            val out = engine.generate(c, cur, jobDir(c, cur.id))
            if (out.files.isEmpty()) cur.copy(status = "failed", error = "沒有產生圖片")
            else cur.copy(status = "done", model = out.model, resultCount = out.files.size)
        } catch (e: kotlinx.coroutines.CancellationException) {
            cur.copy(status = "failed", error = "已取消")
        } catch (e: Exception) {
            cur.copy(status = "failed", error = e.message ?: "產生失敗")
        }
        update(c, cur)
        return cur
    }

    /**
     * 正式路線：Dylan 2026-12-19 決定「兩段式」，但同一天補充「大D 生圖先不提供」→ 第一段關閉
     * （[StickerGenRoutes.SERVER_OFFERED] = false），目前直接用**自備金鑰**（Gemini）；沒設金鑰就失敗並指引。
     * 日後要開伺服器生圖，把 SERVER_OFFERED 改成 true 即接回 [ServerQuotaStickerEngine]。
     */
    suspend fun runAuto(c: Context, job: StickerGenJob): StickerGenJob {
        var cur = job.copy(status = "running", engine = "", model = "", error = "")
        update(c, cur)
        val hasKey = Settings.geminiKey(c).isNotBlank()
        val route = StickerGenRoutes.choose(StickerGenRoutes.SERVER_OFFERED, serverQuotaLeft = 0, hasByoKey = hasKey)
        if (route == StickerGenRoutes.SERVER) {
            try {
                val out = ServerQuotaStickerEngine.generate(c, cur, jobDir(c, cur.id))
                cur = cur.copy(status = "done", engine = ServerQuotaStickerEngine.name, model = out.model, resultCount = out.files.size)
                update(c, cur); return cur
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { clearImages(c, cur.id) }
        }
        if (route == StickerGenRoutes.BYOK || hasKey) {
            try {
                val out = ByoKeyStickerEngine.generate(c, cur, jobDir(c, cur.id))
                cur = cur.copy(status = "done", engine = ByoKeyStickerEngine.name, model = out.model, resultCount = out.files.size)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                cur = cur.copy(status = "failed", engine = ByoKeyStickerEngine.name, model = ByoKeyStickerEngine.model,
                    error = e.message ?: "自備金鑰生成失敗")
            }
        } else {
            cur = cur.copy(status = "failed", engine = "", model = "",
                error = "大D 生圖先不提供；尚未設定自備金鑰（到「我的 → 模型選擇」設定）")
        }
        update(c, cur)
        return cur
    }
}

/** 內建「大D 角色貼圖」：assets/stickers/dylan_character（Dylan 2026-12-19 範例圖拆圖，tools/build_character_stickers.py 產生）。 */
object CharacterStickers {
    const val PACK = "dylan_character"
    const val DIR = "stickers/dylan_character"
    data class Item(val id: String, val file: String, val label: String)
    data class Pack(val pack: String, val title: String, val stickers: List<Item>)

    fun packs(c: Context): List<Pack> = runCatching {
        val text = c.assets.open("$DIR/manifest.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val arr = JSONObject(text).getJSONArray("packs")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val sa = o.getJSONArray("stickers")
            val items = (0 until sa.length()).map { k ->
                val s = sa.getJSONObject(k)
                Item(s.getString("id"), s.getString("file"), s.optString("label"))
            }
            Pack(o.getString("pack"), o.optString("title"), items)
        }
    }.getOrDefault(emptyList())

    fun bitmap(c: Context, file: String): Bitmap? = runCatching {
        c.assets.open(file).use { BitmapFactory.decodeStream(it) }
    }.getOrNull()
}
