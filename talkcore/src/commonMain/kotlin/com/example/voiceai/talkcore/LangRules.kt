package com.example.voiceai.talkcore

/**
 * 送出去的訊息標什麼語言（Android、iOS 共用的規則）。偵測本身用各平台的（Android ML Kit、iOS NaturalLanguage），
 * 偵測結果怎麼用、偵測不出來怎麼猜，都在這裡。
 */
object LangRules {
    /** 我說的語言是這些（不是拉丁字母）時，偵測不出來的拉丁字母短句當英文。 */
    val NON_LATIN = setOf("zh", "ja", "ko", "th", "ar", "ru", "hi", "he", "el", "uk")

    /**
     * 偵測器給的標籤 → 語言代碼（en、zh…）；「und」（不知道）或「ar-Latn」這種羅馬拼音猜測（短句常猜錯）→ null。
     */
    fun cleanDetected(tag: String?): String? {
        val t = tag?.trim().orEmpty()
        if (t.isEmpty() || t == "und" || t.endsWith("-Latn")) return null
        return t.substringBefore('-').lowercase().takeIf { it.length in 2..3 }
    }

    /** 偵測不出來（太短）時看文字：韓文字母 → ko、假名 → ja、漢字 → zh；只有拉丁字母的不猜（null）。 */
    fun scriptGuess(text: String): String? {
        var han = false
        for (ch in text) {
            val c = ch.code
            when {
                c in 0xAC00..0xD7A3 || c in 0x1100..0x11FF || c in 0x3130..0x318F -> return "ko"
                c in 0x3040..0x30FF -> return "ja"
                c in 0x4E00..0x9FFF || c in 0x3400..0x4DBF -> han = true
            }
        }
        return if (han) "zh" else null
    }

    /** 這段字只有拉丁字母（加數字、標點、空白）。 */
    fun latinOnly(text: String): Boolean =
        text.any { it.isLetter() } && text.all { !it.isLetter() || it.code in 0x41..0x5A || it.code in 0x61..0x7A || it.code in 0xC0..0x24F || it.code in 0x1E00..0x1EFF }

    /**
     * 決定送出的 lang：[detected] = 偵測到的代碼（已經過 [cleanDetected]、平台換成翻譯支援的代碼；沒有就 null），
     * [mine] = 我設定的說話語言（zh-TW），[mineCode] = 它的代碼（zh）。
     * 偵測到的跟我的一樣 → 送完整設定；不一樣 → 送偵測到的；偵測不出來 → 看文字猜；拉丁字母而我說非拉丁文字 → en；其他 → 我的設定。
     */
    fun sendLang(text: String, detected: String?, mine: String, mineCode: String?): String {
        val code = detected ?: scriptGuess(text)
            ?: return if (latinOnly(text) && mineCode in NON_LATIN) "en" else mine
        return if (code == mineCode) mine else code
    }
}
