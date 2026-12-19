package com.example.voiceai.talkcore

import kotlinx.serialization.json.*

/**
 * 貼圖生成佇列（2026-12-19 Dylan 定案貼圖整合）：
 * 生成路線「尚未定案」（大D 伺服器限量生成 vs 用戶自帶金鑰），所以這裡只定義佇列資料與規則，
 * 引擎名稱／模型名由引擎自己回報、每筆佇列都記（沿用「每筆辨識寫模型」規則），不在程式裡寫死路線。
 */
data class StickerGenJob(
    val id: String,
    val prompt: String,
    val count: Int,
    /** queued／running／done／failed（見 [StickerGenRules.STATUSES]）。 */
    val status: String,
    /** 哪個引擎做的（例：測試引擎（佔位））。 */
    val engine: String = "",
    /** 這筆用的模型（每筆記錄寫模型；路線未定案時是佔位引擎名）。 */
    val model: String = "",
    val createdAt: Long = 0L,
    /** 失敗訊息（給人看）。 */
    val error: String = "",
    /** 產生幾張（done 時）。 */
    val resultCount: Int = 0,
)

/**
 * 生成路線（Dylan 2026-12-19 決定）：**兩段式**——先用大D 伺服器限量生成；
 * 額度用完／不可用時，改用自己的金鑰（自備金鑰）；兩條都不行才失敗。
 */
object StickerGenRoutes {
    const val SERVER = "server_quota"
    const val BYOK = "byok"
    /** Dylan 2026-12-19：大D 伺服器生圖「先不提供」→ 第一段關閉，直接用自備金鑰；日後要開改 true。 */
    const val SERVER_OFFERED = false
    fun choose(serverAvailable: Boolean, serverQuotaLeft: Int, hasByoKey: Boolean): String? = when {
        serverAvailable && serverQuotaLeft > 0 -> SERVER
        hasByoKey -> BYOK
        else -> null
    }
}

object StickerGenRules {
    const val MAX_PROMPT = 200
    /** Dylan 2026-12-19：張數同貼圖包規則＝8 的倍數（8／16／24／32，一排 4 個）。 */
    const val MIN_COUNT = StickerPackRules.MIN_COUNT
    const val MAX_COUNT = StickerPackRules.MAX_COUNT
    val STATUSES = setOf("queued", "running", "done", "failed")

    fun validPrompt(text: String): Boolean = text.trim().length in 1..MAX_PROMPT
    fun validCount(count: Int): Boolean = StickerPackRules.validCount(count)
    fun validStatus(status: String): Boolean = status in STATUSES

    private fun jobJson(j: StickerGenJob): JsonObject = buildJsonObject {
        put("id", j.id); put("prompt", j.prompt); put("count", j.count); put("status", j.status)
        put("engine", j.engine); put("model", j.model); put("createdAt", j.createdAt)
        put("error", j.error); put("resultCount", j.resultCount)
    }

    fun encode(jobs: List<StickerGenJob>): String = buildJsonArray { jobs.forEach { add(jobJson(it)) } }.toString()

    fun decode(text: String): List<StickerGenJob> = runCatching {
        Json.parseToJsonElement(text).jsonArray.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
            fun i(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0
            fun l(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L
            val id = s("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val status = s("status").takeIf { validStatus(it) } ?: "failed"
            StickerGenJob(id, s("prompt"), i("count").coerceIn(MIN_COUNT, MAX_COUNT), status,
                s("engine"), s("model"), l("createdAt"), s("error"), i("resultCount"))
        }
    }.getOrDefault(emptyList())
}
