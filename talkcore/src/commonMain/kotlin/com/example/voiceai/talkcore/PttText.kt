package com.example.voiceai.talkcore

/**
 * 對講機模式（Android、iOS 共用）：一次按住發話＝一則訊息。
 * 辨識器在一次按住裡可能分好幾段給結果（停頓、標點、它自己分段），這裡把這次按住的所有段落接成一句。
 */
object PttText {
    private fun cjk(c: Char) = c.code in 0x3040..0x30FF || c.code in 0x3400..0x4DBF || c.code in 0x4E00..0x9FFF ||
        c.code in 0xAC00..0xD7A3 || c.code in 0xF900..0xFAFF || c.code in 0x3000..0x303F || c.code in 0xFF00..0xFFEF

    /** 接起來：兩邊都是中日韓字（或全形標點）就直接接，其他中間空一格；空白的段落不算。 */
    fun join(pieces: List<String>): String {
        val out = StringBuilder()
        for (raw in pieces) {
            val p = raw.trim()
            if (p.isEmpty()) continue
            if (out.isNotEmpty() && !(cjk(out.last()) && cjk(p.first()))) out.append(' ')
            out.append(p)
        }
        return out.toString()
    }

    /** 這次按住的段落都翻好了才接成整句的譯文（有一段還沒翻好 → null，等對方那邊自己翻）。 */
    fun joinTranslations(pieces: List<String?>): String? =
        if (pieces.isEmpty() || pieces.any { it.isNullOrBlank() }) null else join(pieces.map { it!! })
}
