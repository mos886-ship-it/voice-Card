package com.example.voiceai.talkcore

/** A phrase-based Mandarin pivot for Taiwanese chat when the translation engine has no nan model. */
internal object TaigiChat {
    private val clauses = Regex("""[^，。！？、；,.!?;\r\n]+""")

    private val phrases = mapOf(
        "你敢有閒" to "你有空嗎",
        "你甘有閒" to "你有空嗎",
        "你有閒無" to "你有空嗎",
        "你有閒嘸" to "你有空嗎",
        "我今仔日無閒" to "我今天沒空",
        "我今仔日毋得閒" to "我今天沒空",
        "明仔載見" to "明天見",
        "明仔載欲上班無" to "明天要上班嗎",
        "你食飽未" to "你吃飽了嗎",
        "食飽未" to "吃飽了嗎",
        "我已經到矣" to "我已經到了",
        "你佇佗位" to "你在哪裡",
        "你佇佗位咧" to "你在哪裡",
        "按怎行" to "怎麼走",
        "按怎走" to "怎麼走",
        "傳一張相片予我" to "傳一張照片給我",
        "傳一張照片予我" to "傳一張照片給我",
        "按呢敢會使" to "這樣可以嗎",
        "án-ne 敢會使" to "這樣可以嗎",
        "a\u0301n-ne 敢會使" to "這樣可以嗎",
        "an2-ne1 敢會使" to "這樣可以嗎",
    )

    fun isTaigi(tag: String): Boolean =
        tag.substringBefore('-').substringBefore('_').equals("nan", ignoreCase = true)

    /** Only use a pivot if every clause has a known meaning. Unmatched mixed writing stays intact. */
    fun mandarinPivot(text: String): String? {
        var matched = false
        var unknown = false
        val translated = clauses.replace(text) { clause ->
            val original = clause.value
            val key = original.trim()
            if (key.isEmpty()) return@replace original
            val replacement = phrases[key.lowercase()]
            if (replacement == null) {
                unknown = true
                return@replace original
            }
            matched = true
            val start = original.indexOf(key)
            original.replaceRange(start, start + key.length, replacement)
        }
        return translated.takeIf { matched && !unknown }
    }
}
