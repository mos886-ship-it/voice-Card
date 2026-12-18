package com.example.wristai

import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 辨识语言（每笔录音选一次，跟 iOS `SpeechLang` 一样）：
 * - 国语 `zh`（预设；旧资料没有这栏＝国语）：大D的主機用 FunASR。
 * - 台语・国台语 `nan`：主机用 Breeze-ASR-26（较慢）。
 * - 客语 `hak`＋腔调 [HakkaDialect]：主机用数位部 Taiwan Tongues（腔调只放进报告提示词；主机没装客语模型时回错误 → 改用 Gemini）。
 * 台湾的国台语常在同一句里夹杂，所以不逐句切换，整笔录音一个语言。
 */
enum class SpeechLang(val code: String, val label: String, val short: String, val hint: String,
                       /** 一个字的标签（逐字稿每段前、清单） */ val tag: String,
                       /** 手机内建辨识（Android SpeechRecognizer）用的语言 */ val locale: String,
                       /** 给 Gemini 的语言名称（其他语言才用） */ val spoken: String = label) {
    ZH("zh", "國語".tr, "國語".tr, "國語（夾雜英文也選這個，英文照原文寫）".tr, "國".tr, "zh-TW"),
    NAN("nan", "台語・國台語".tr, "台語".tr, "有台語就選這個（國台語夾雜也是），比較慢".tr, "台".tr, "zh-TW"),
    HAK("hak", "客語".tr, "客語".tr, "客語：數位部 Taiwan Tongues 模型，比較慢".tr, "客".tr, "zh-TW"),
    // ---------- 其他语言（「其他 ▾」选单）：Gemini 照原文写逐字稿、报告用繁体中文 ----------
    EN("en", "英語".tr, "英語".tr, "整段英文用這個；中文夾英文選國語就好".tr, "英".tr, "en-US"),
    JA("ja", "日語".tr, "日語".tr, "日語：逐字稿寫日文，報告用中文".tr, "日".tr, "ja-JP"),
    KO("ko", "韓語".tr, "韓語".tr, "韓語：逐字稿寫韓文，報告用中文".tr, "韓".tr, "ko-KR"),
    YUE("yue", "粵語".tr, "粵語".tr, "粵語（廣東話）：逐字稿寫繁體粵語字".tr, "粵".tr, "yue-Hant-HK", "粵語（廣東話）".tr),
    VI("vi", "越南語".tr, "越語".tr, "越南語：逐字稿寫越南文，報告用中文".tr, "越".tr, "vi-VN"),
    TH("th", "泰語".tr, "泰語".tr, "泰語：逐字稿寫泰文，報告用中文".tr, "泰".tr, "th-TH"),
    ID("id", "印尼語".tr, "印尼語".tr, "印尼語：逐字稿寫印尼文，報告用中文".tr, "印".tr, "id-ID");

    /** 国语 / 台语 / 客语以外的「其他语言」 */
    val other: Boolean get() = ordinal > HAK.ordinal

    /** 标签的无障碍朗读：「國語」「台語」「客語四縣腔」。 */
    fun tagLabel(dialect: String?): String = if (this == HAK) "客語".tr + HakkaDialect.of(dialect).label + "腔".tr else short

    companion object {
        private const val PREFS = "wristai_settings"
        private const val KEY = "speech_lang"

        /** 现在选的（新录音用）；Compose 状态，主页和录音页的选择器同步。 */
        var current by mutableStateOf(ZH)
            private set

        fun of(code: String?): SpeechLang = entries.firstOrNull { it.code == code } ?: ZH

        fun load(c: Context) {
            current = of(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))
            HakkaDialect.load(c)
        }

        fun set(c: Context, v: SpeechLang, notifyWatch: Boolean = true) {
            current = v
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, v.code).apply()
            if (notifyWatch) WatchNotifier.broadcastLang(c)
        }

        /** 建立新录音时存进 [Meeting.lang] 的值（读设定档，服务里也能用）。 */
        fun currentCode(c: Context): String =
            of(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)).code

        /** 建立新录音时存进 [Meeting.dialect] 的值：客语才有腔调，其他 null。 */
        fun currentDialect(c: Context): String? = if (currentCode(c) == HAK.code) HakkaDialect.currentCode(c) else null

        /** 「客語・四縣」「台語」「國語」：录音卡、清单用。 */
        fun display(code: String?, dialect: String?): String =
            if (code == "auto") "自動偵測".tr else if (of(code) == HAK) "客語・".tr + HakkaDialect.of(dialect).label else of(code).short

        /** 给 Gemini 的额外说明（跟 iOS 一字不差）；国语没有。 */
        fun geminiNote(code: String?, dialect: String? = null): String = if (code == "auto")
            "按實際聲音逐段辨別國語、台語或客語，允許混用。逐字稿保留原意，以台灣繁體中文書寫，聽不清楚請標示，不猜內容。"
        else when (of(code)) {
            NAN -> "這段錄音有台語（可能和國語夾雜在同一句裡）。逐字稿請一律用台灣繁體中文的華語字寫出意思（台語的部分翻成通順的華語，" +
                "國語照說的寫），不要用台羅拼音，也不要寫成同音的錯字。"
            HAK -> "這段錄音是客語（${HakkaDialect.of(dialect).label}腔，可能和國語夾雜）。逐字稿請一律用台灣繁體中文的華語字寫出意思（客語的部分翻成通順的華語，" +
                "國語照說的寫），不要用客語拼音，也不要寫成同音的錯字。"
            ZH -> ""
            YUE -> "這段錄音主要是粵語（廣東話，可能夾雜國語或英文）。逐字稿照說的寫：粵語用繁體中文粵語字（例如「佢」「唔係」「咗」），" +
                "國語照說的寫，英文寫英文，不要翻譯。標題、摘要和報告仍用繁體中文（台灣用語）。"
            else -> of(code).let { l ->
                "這段錄音主要是${l.spoken}（可能夾雜國語或其他語言）。逐字稿照原本的語言寫：${l.spoken}的部分用${l.spoken}原文，" +
                    "國語寫繁體中文，不要翻譯。標題、摘要和報告仍用繁體中文（台灣用語），報告裡引用的原話、專有名詞可以保留原文。"
            }
        }
    }
}

/** 客语腔调（只放进报告提示词）。存在 `hakka_dialect`，录音时跟着存到 [Meeting.dialect]。 */
enum class HakkaDialect(val code: String, val label: String) {
    SIXIAN("sixian", "四縣".tr),
    HAILU("hailu", "海陸".tr),
    DAPU("dapu", "大埔".tr),
    RAOPING("raoping", "饒平".tr),
    ZHAOAN("zhaoan", "詔安".tr),
    NANSIXIAN("nansixian", "南四縣".tr);

    companion object {
        private const val PREFS = "wristai_settings"
        private const val KEY = "hakka_dialect"

        var current by mutableStateOf(SIXIAN)
            private set

        fun of(code: String?): HakkaDialect = entries.firstOrNull { it.code == code } ?: SIXIAN

        fun load(c: Context) {
            current = of(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))
        }

        fun set(c: Context, v: HakkaDialect, notifyWatch: Boolean = true) {
            current = v
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, v.code).apply()
            if (notifyWatch) WatchNotifier.broadcastLang(c)
        }

        fun currentCode(c: Context): String = of(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)).code
    }
}
