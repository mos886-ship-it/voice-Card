package com.example.voiceai.talkcore

object VideoReactions {
    private val phrases = mapOf(
        "zh" to listOf("我懂了", "請再說一次", "請說慢一點"),
        "en" to listOf("Got it", "Please say that again", "Please speak more slowly"),
        "ko" to listOf("이해했어요", "다시 말해 주세요", "천천히 말해 주세요"),
        "ja" to listOf("わかりました", "もう一度言ってください", "ゆっくり話してください"),
        "vi" to listOf("Tôi hiểu rồi", "Vui lòng nói lại", "Vui lòng nói chậm hơn"),
        "th" to listOf("เข้าใจแล้ว", "ช่วยพูดอีกครั้ง", "ช่วยพูดช้าลง"),
        "id" to listOf("Saya mengerti", "Tolong ulangi", "Tolong bicara lebih pelan"),
    )
    private val phraseIds = listOf("got_it", "again", "slower")
    private val emoji = mapOf("heart" to "❤️", "laugh" to "😂", "party" to "🎉")
    val ids = phraseIds + emoji.keys
    private val chinese = setOf("zh", "cmn", "yue", "nan", "hak")

    fun isEmoji(id: String): Boolean = id in emoji

    fun label(id: String, lang: String): String {
        emoji[id]?.let { return it }
        // 說的語言可能是 cmn-Hant-TW、yue-Hant-HK、nan-TW、hak-TW 這類辨識碼：都用中文
        val language = lang.substringBefore('-').substringBefore('_').lowercase().let { if (it in chinese) "zh" else it }
        return (phrases[language] ?: phrases.getValue("en")).getOrNull(phraseIds.indexOf(id)).orEmpty()
    }
}
