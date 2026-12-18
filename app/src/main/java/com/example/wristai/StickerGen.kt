package com.example.wristai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.example.voiceai.talkcore.StickerGenJob
import com.example.voiceai.talkcore.StickerGenRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * 貼圖生成引擎接口（2026-12-19 Dylan 貼圖整合）。
 * 生成路線尚未定案（大D 伺服器限量生成 vs 用戶自帶金鑰），所以先留接口與佇列；接哪個引擎由外面決定。
 * 每筆都要記引擎與模型（沿用「每筆辨識寫模型」規則）。
 */
interface StickerEngine {
    val name: String
    val model: String
    suspend fun generate(context: Context, job: StickerGenJob, outDir: File): List<File>
}

/**
 * 佔位測試引擎：不連網、不呼叫 AI，只畫測試卡（「測試圖・引擎未定案」）。
 * 用途：生成路線定案前驗證四步流程的佇列、挑選加字、匯入我的貼圖。
 */
object PlaceholderStickerEngine : StickerEngine {
    override val name = "測試引擎（佔位）"
    override val model = "placeholder-test-v0（生成路線未定案）"
    override suspend fun generate(context: Context, job: StickerGenJob, outDir: File): List<File> = withContext(Dispatchers.IO) {
        outDir.mkdirs()
        (1..job.count).map { i ->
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

    /** 跑一筆佇列：queued → running → done／failed；引擎與模型寫進這筆記錄。 */
    suspend fun run(c: Context, job: StickerGenJob, engine: StickerEngine): StickerGenJob {
        var cur = job.copy(status = "running", engine = engine.name, model = engine.model, error = "")
        update(c, cur)
        cur = try {
            val files = engine.generate(c, cur, jobDir(c, cur.id))
            if (files.isEmpty()) cur.copy(status = "failed", error = "沒有產生圖片") else cur.copy(status = "done", resultCount = files.size)
        } catch (e: kotlinx.coroutines.CancellationException) {
            cur.copy(status = "failed", error = "已取消")
        } catch (e: Exception) {
            cur.copy(status = "failed", error = e.message ?: "產生失敗")
        }
        update(c, cur)
        return cur
    }
}
