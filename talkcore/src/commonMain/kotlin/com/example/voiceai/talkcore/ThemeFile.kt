package com.example.voiceai.talkcore

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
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
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ThemeSpec(
    @EncodeDefault val format: Int = 1,          // 匯出一定寫版本與底稿，跟規範一致
    val id: String,
    val name: String,
    @EncodeDefault val base: String = "paper",
    val colors: Map<String, String> = emptyMap(),
    val dark: Boolean? = null,
    val serif: Boolean? = null,
    /** 圓角倍數（設計稿圓角 × 這個數），0–3。 */
    val radiusScale: Float? = null,
    /** 圓角上限（dp），0–40；方角木刻風用 2–4。 */
    val radiusMax: Float? = null,
    /** 選擇鈕圓角（dp），0–40；不寫＝照底，寫 -1＝膠囊。 */
    val pillRadius: Float? = null,
    /** 背景畫：內建名稱之一，或 none。套件裡的背景圖用 background。 */
    val art: String? = null,
    /** 圖示色調：none、ink（墨色）、warm（和紙暖色）、bright（深色底提亮）、soft（降飽和）。 */
    val iconTone: String? = null,
    /** 套件裡的背景圖檔名（例 background.webp），優先於 art。 */
    val background: String? = null,
    /** 套件裡的圖示：圖示名稱 → 檔名（例 "contacts" to "icons/contacts.svg"）；沒寫的用內建藍鵲圖。 */
    val icons: Map<String, String> = emptyMap(),
    /** 插畫顏色（活動頁、儀表板裡畫的圖）；不寫＝照底稿主題。 */
    val scene: SceneSpec? = null,
)

/**
 * 插畫顏色換算：保留色相，亮度對到 darkL–lightL（0–1），invert＝亮暗對調（深色主題用，夜景插畫不翻），
 * 飽和度乘 satKeep（0–1），再往色調 tintHue（0–360 度）、tintSat（0–1）拉 tintMix（0–1）。
 * 原色：darkL 0、lightL 1、satKeep 1、tintMix 0。
 */
@Serializable
data class SceneSpec(
    val darkL: Float = 0f,
    val lightL: Float = 1f,
    val invert: Boolean = false,
    val satKeep: Float = 1f,
    val tintHue: Float = 0f,
    val tintSat: Float = 0f,
    val tintMix: Float = 0f,
)

object ThemeFiles {
    const val FORMAT = 1
    const val MAX_BYTES = 16 * 1024
    val builtIn = listOf("paper", "clear", "taiwan", "ukiyoe", "ink")
    /** 可以覆寫的顏色名稱。 */
    val colorKeys = listOf(
        "ground", "inset", "navy", "second", "muted", "gold", "cream", "blue", "red", "green", "line", "darkLine",
        "goldFrame", "blueFrame", "redFrame", "greenFrame", "card", "sel", "onSel", "action", "onAction",
        "shellInk", "shellAccent", "shellSoft", "shellBg", "shellNote", "tagGold", "tagGoldText", "tagBlue", "check", "onCheck",
    )
    val arts = listOf("none", "taiwan_island", "taiwan_wafer", "taiwan_city", "ukiyoe_geisha", "ukiyoe_crane",
        "ukiyoe_castle", "ink_boat", "ink_lotus", "ink_shrimp")

    val iconTones = listOf("none", "ink", "warm", "bright", "soft")
    /** 可以換的圖示（Android res/raw/v2_<名稱>.svg）。 */
    val iconKeys = listOf("bolt", "bulletin_board", "cat", "center", "chat", "contacts", "everyone", "flame", "food",
        "friends", "groups", "magpie", "meet_map", "mine", "photo", "recording_report", "records", "say", "star",
        "translate", "wheel", "watch", "car")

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
        spec.iconTone?.let { require(it in iconTones) { "不認得的圖示色調：$it" } }
        spec.background?.let { require(ThemePackage.isImage(it)) { "背景圖要是 png、webp 或 jpg：$it" } }
        spec.scene?.let { sc ->
            require(sc.darkL in 0f..1f && sc.lightL in 0f..1f && sc.darkL < sc.lightL) { "插畫亮度範圍要在 0–1，暗的比亮的小" }
            require(sc.satKeep in 0f..1f && sc.tintSat in 0f..1f && sc.tintMix in 0f..1f) { "插畫飽和度與混色要在 0–1" }
            require(sc.tintHue in 0f..360f) { "插畫色調要在 0–360" }
        }
        spec.icons.forEach { (k, v) ->
            require(k in iconKeys) { "不認得的圖示：$k" }
            require(ThemePackage.isIcon(v)) { "圖示要是 svg、png 或 webp：$k" }
        }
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

/**
 * 主題套件（.dylantheme，zip）：最上層 theme.json（ThemeSpec），可附 background 圖與 icons/ 圖示。
 * 平台負責解壓；這裡決定哪些檔可以收、多大、放哪（兩平台同一套規則）。
 */
object ThemePackage {
    const val MANIFEST = "theme.json"
    const val MAX_FILE = 2 * 1024 * 1024
    const val MAX_TOTAL = 8 * 1024 * 1024
    const val MAX_FILES = 40
    private val safeName = Regex("(icons/)?[A-Za-z0-9_-]{1,40}\\.(svg|png|webp|jpg|jpeg|json)")

    fun isImage(name: String) = safe(name) && !name.startsWith("icons/") && name.substringAfterLast('.').lowercase() in listOf("png", "webp", "jpg", "jpeg")
    fun isIcon(name: String) = safe(name) && name.startsWith("icons/") && name.substringAfterLast('.').lowercase() in listOf("svg", "png", "webp")
    /** 只收最上層或 icons/ 底下、名稱單純的檔（擋 ../、絕對路徑、隱藏檔）。 */
    fun safe(name: String) = safeName.matches(name)

    /**
     * 解壓前檢查套件目錄：每個檔的名稱與（解壓後）大小。回傳要留下的檔名（主題檔用到的才留）。
     * 不合規則丟 IllegalArgumentException（訊息給使用者看）。
     */
    fun plan(spec: ThemeSpec, entries: Map<String, Long>): Set<String> {
        require(entries.size <= MAX_FILES) { "套件檔案太多" }
        require(MANIFEST in entries) { "套件裡沒有 theme.json" }
        entries.forEach { (n, size) ->
            require(safe(n)) { "套件裡有不允許的檔名：$n" }
            require(size in 0..MAX_FILE.toLong()) { "套件裡的檔案太大：$n" }
        }
        require(entries.values.sum() <= MAX_TOTAL) { "套件太大" }
        val used = spec.icons.values.toSet() + listOfNotNull(spec.background)
        used.forEach { require(it in entries) { "套件裡找不到 $it" } }
        return used
    }
}
