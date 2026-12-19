package com.example.voiceai.talkcore

/**
 * 聊天火星文／縮寫前處理的單一入口（2026-12-20）：依來源語言選詞庫，原文不動、只展開後送翻譯。
 * 台灣華語＝[TwChatSlang]（交接/TW_CHAT_SLANG.md）、越南語＝[VietnameseTeencode]（越南 teencode）；
 * 台語完整短句另由 [TaigiChat] 在聊天室流程處理（不是逐詞展開）。
 */
object ChatSlang {
    fun forTranslation(text: String, sourceLanguage: String): String =
        TwChatSlang.forTranslation(VietnameseTeencode.forTranslation(text, sourceLanguage), sourceLanguage)

    /** 內建詞庫（畫面顯示用）：名稱 → 條數。 */
    val libraries: List<Pair<String, Int>> = listOf(
        "台灣華語" to TwChatSlang.entries.size,
        "越南語" to VietnameseTeencode.entries.size,
    )
}
