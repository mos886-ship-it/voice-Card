package com.example.voiceai.talkcore

object VietnameseTeencode {
    private val tokens = Regex(
        """(?:[A-Za-z][A-Za-z0-9+.-]*://|www\.)\S+|[\w.+-]+@[\w.-]+|[@#][\p{L}\p{M}\p{N}_]+|[\p{L}\p{M}\p{N}_]+(?:[-.][\p{L}\p{M}\p{N}_]+)*""",
        RegexOption.IGNORE_CASE,
    )

    // Short ambiguous forms (k, z, r, vs, ny) need sentence-level disambiguation.
    private val expansions = mapOf(
        "ko" to "không", "khum" to "không", "hông" to "không",
        "hok" to "không", "đc" to "được", "dc" to "được", "j" to "gì",
        "zậy" to "vậy", "cx" to "cũng", "mik" to "mình", "ròi" to "rồi",
    )

    /** 給設定畫面看的詞條（原文 → 展開）。 */
    val entries: List<Pair<String, String>> = expansions.toList()

    fun forTranslation(text: String, sourceLanguage: String): String {
        val language = sourceLanguage.substringBefore('-').substringBefore('_')
        if (!language.equals("vi", ignoreCase = true)) return text

        return tokens.replace(text) { match ->
            val original = match.value
            val lower = original.lowercase()
            val expanded = expansions[lower]
            when {
                expanded == null -> original
                original == lower -> expanded
                original.length > 1 && original == lower.replaceFirstChar { it.uppercaseChar() } ->
                    expanded.replaceFirstChar { it.uppercaseChar() }
                else -> original
            }
        }
    }
}
