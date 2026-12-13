package com.example.voiceai.talkcore

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 可匯入的 V2 主題檔（JSON，Android 與 iOS 共用格式）。
 * 以一個內建主題為底（base），再覆寫顏色、造型（圓角）、選擇鈕形狀、字體、背景畫；沒寫的照底。
 *
 * 範例：
 * {"format":1,"id":"sakura","name":"櫻花","base":"paper",
 *  "colors":{"ground":"#FFF4F6","sel":"#C2185B","action":"#C2185B"},
 *  "radiusScale":1.2,"pillRadius":null,"serif":false,"art":"none"}
 */
@Serializable
data class ThemeSpec(
    val format: Int = 1,
    val id: String,
    val name: String,
    val base: String = "paper",
    val colors: Map<String, String> = emptyMap(),
    val dark: Boolean? = null,
    val serif: Boolean? = null,
    /** 圓角倍數（設計稿圓角 × 這個數），0–3。 */
    val radiusScale: Float? = null,
    /** 圓角上限（dp），0–40；方角木刻風用 2–4。 */
    val radiusMax: Float? = null,
    /** 選擇鈕圓角（dp），0–40；不寫＝照底，寫 -1＝膠囊。 */
    val pillRadius: Float? = null,
    /** 背景畫：內建名稱之一，或 none。 */
    val art: String? = null,
)

object ThemeFiles {
    const val FORMAT = 1
    const val MAX_BYTES = 16 * 1024
    val builtIn = listOf("paper", "clear", "taiwan", "ukiyoe", "ink")
    /** 可以覆寫的顏色名稱。 */
    val colorKeys = listOf(
        "ground", "inset", "navy", "second", "muted", "gold", "cream", "blue", "red", "green", "line", "darkLine",
        "goldFrame", "blueFrame", "redFrame", "greenFrame", "card", "sel", "onSel", "action", "onAction",
        "shellInk", "shellAccent", "shellSoft", "shellBg", "shellNote", "tagGold", "tagGoldText", "tagBlue",
    )
    val arts = listOf("none", "taiwan_island", "taiwan_wafer", "taiwan_city", "ukiyoe_geisha", "ukiyoe_crane",
        "ukiyoe_castle", "ink_boat", "ink_lotus", "ink_shrimp")

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; explicitNulls = false }
    private val idPattern = Regex("[a-z0-9_-]{1,32}")
    private val hex = Regex("#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})")

    /** 讀主題檔；格式不對丟 IllegalArgumentException（訊息可直接給使用者看）。 */
    fun parse(text: String): ThemeSpec {
        require(text.encodeToByteArray().size <= MAX_BYTES) { "主題檔太大" }
        val spec = runCatching { json.decodeFromString(ThemeSpec.serializer(), text.trim()) }
            .getOrElse { throw IllegalArgumentException("不是主題檔") }
        return validate(spec)
    }

    fun validate(spec: ThemeSpec): ThemeSpec {
        require(spec.format == FORMAT) { "主題檔版本不支援" }
        require(idPattern.matches(spec.id)) { "主題代號只能用小寫英文、數字、- 或 _" }
        require(spec.id !in builtIn) { "不能覆蓋內建主題" }
        require(spec.name.isNotBlank() && spec.name.length <= 30) { "主題名稱要 1–30 字" }
        require(spec.base in builtIn) { "找不到底稿主題" }
        spec.colors.forEach { (k, v) ->
            require(k in colorKeys) { "不認得的顏色：$k" }
            require(hex.matches(v)) { "顏色格式要像 #12AB34：$k" }
        }
        spec.radiusScale?.let { require(it in 0f..3f) { "圓角倍數要在 0–3" } }
        spec.radiusMax?.let { require(it in 0f..40f) { "圓角上限要在 0–40" } }
        spec.pillRadius?.let { require(it == -1f || it in 0f..40f) { "選擇鈕圓角要在 0–40，或 -1" } }
        spec.art?.let { require(it in arts) { "不認得的背景畫：$it" } }
        return spec
    }

    fun encode(spec: ThemeSpec): String = json.encodeToString(ThemeSpec.serializer(), spec)
    fun encodeAll(specs: List<ThemeSpec>): String = json.encodeToString(kotlinx.serialization.builtins.ListSerializer(ThemeSpec.serializer()), specs)
    /** 讀已存的自訂主題清單；壞掉的略過。 */
    fun decodeAll(text: String?): List<ThemeSpec> = text?.let {
        runCatching { json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(ThemeSpec.serializer()), it) }.getOrNull()
    }.orEmpty().mapNotNull { runCatching { validate(it) }.getOrNull() }

    /** 匯入：同代號的取代舊的，其他保留，最多 20 個。 */
    fun add(list: List<ThemeSpec>, spec: ThemeSpec): List<ThemeSpec> {
        val next = list.filter { it.id != spec.id } + validate(spec)
        require(next.size <= 20) { "自訂主題最多 20 個" }
        return next
    }

    /** "#RRGGBB" 或 "#AARRGGBB" → ARGB。 */
    fun argb(value: String): Long {
        require(hex.matches(value)) { "顏色格式要像 #12AB34" }
        val digits = value.substring(1)
        return if (digits.length == 6) 0xFF000000L or digits.toLong(16) else digits.toLong(16)
    }

    fun hex(argb: Long): String {
        val a = (argb ushr 24) and 0xFF
        val rgb = (argb and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')
        return if (a == 0xFFL) "#$rgb" else "#" + a.toString(16).uppercase().padStart(2, '0') + rgb
    }
}
