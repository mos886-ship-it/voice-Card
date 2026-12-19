package com.example.voiceai.talkcore

/**
 * 大D 台灣華語聊天火星文（詞庫來自 2026-12-08 交接/TW_CHAT_SLANG.md；2026-12-20 接入翻譯前處理）。
 * 只展開「完整詞組與句型」的安全項目：注音縮寫（ㄅ好意思、到了ㄇ、ㄌㄇ、聊ㄅ、是ㄉ、你ㄉ、我ㄉ）、
 * 諧音（豪啦、母湯、很有 fu）、數字與表情（3Q、88、orz、XD）。
 * 模糊的單字（單獨的 ㄅ、笑死、破防、好暈、滅火）不處理，留給翻譯看上下文；反例保留
 * 「88 號公車」「2026 Q3」「3Q-174」「ㄅㄆㄇ練習」「他頭很暈」「消防員正在滅火」、網址與帳號。
 * 聊天原文照舊顯示；展開後的文字只送進翻譯，不覆寫訊息。
 */
object TwChatSlang {
    /** 給畫面看的內建詞條（原文 → 展開）。 */
    val entries: List<Pair<String, String>> = listOf(
        "ㄅ好意思" to "不好意思",
        "到了ㄇ" to "到了嗎",
        "可以ㄇ" to "可以嗎",
        "ㄌㄇ" to "了嗎",
        "聊ㄅ" to "聊吧",
        "是ㄉ" to "是的",
        "你ㄉ" to "你的",
        "我ㄉ" to "我的",
        "豪啦" to "好啦",
        "母湯" to "不要",
        "很有 fu" to "很有感覺",
        "3Q" to "謝謝",
        "88" to "掰掰",
        "orz" to "（懊惱）",
        "XD" to "（笑）",
    )

    private val rules: List<Regex> = listOf(
        Regex("ㄅ好意思"), Regex("到了ㄇ"), Regex("可以ㄇ"), Regex("ㄌㄇ"), Regex("聊ㄅ"),
        Regex("是ㄉ"), Regex("你ㄉ"), Regex("我ㄉ"), Regex("豪啦"), Regex("母湯"),
        Regex("很有\\s*fu(?![A-Za-z])", RegexOption.IGNORE_CASE),
        Regex("(?<![0-9A-Za-z./:@_%\\-])3Q(?![0-9A-Za-z./:@_%\\-])", RegexOption.IGNORE_CASE),
        Regex("(?<![0-9A-Za-z./:@_%\\-第])88(?![0-9A-Za-z./:@_%\\-])(?![\\s]*[號公車元歲折分屆秒])"),
        Regex("(?<![A-Za-z])orz(?![A-Za-z])", RegexOption.IGNORE_CASE),
        Regex("(?<![A-Za-z])XD(?![A-Za-z])", RegexOption.IGNORE_CASE),
    )

    /** 來源是台灣華語（zh、zh-TW…）才展開；其他語言原樣回傳。 */
    fun forTranslation(text: String, sourceLanguage: String): String {
        if (text.isEmpty()) return text
        val lang = sourceLanguage.substringBefore('-').substringBefore('_').lowercase()
        if (lang != "zh") return text
        var out = text
        entries.forEachIndexed { i, (_, to) -> out = rules[i].replace(out, Regex.escapeReplacement(to)) }
        return out
    }
}
