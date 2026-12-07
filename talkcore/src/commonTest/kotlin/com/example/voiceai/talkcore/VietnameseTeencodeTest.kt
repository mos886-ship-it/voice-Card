package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals

class VietnameseTeencodeTest {
    @Test
    fun expandsVietnameseChatWithoutChangingPunctuation() {
        assertEquals(
            "Mình cũng nhận được rồi. Gửi gì vậy, được không?!",
            VietnameseTeencode.forTranslation("Mik cx nhận dc ròi. Gửi j zậy, đc ko?!", "vi-VN"),
        )
    }

    @Test
    fun protectsOtherLanguagesAndAmbiguousTokens() {
        val text = "Mời Hong, dùng KO và mã dc-123; A vs B. @mik #khum https://example.com/ko"
        assertEquals(text, VietnameseTeencode.forTranslation(text, "vi"))
        assertEquals("Gửi gì?", VietnameseTeencode.forTranslation("Gửi j?", "vi"))
        assertEquals("Gửi j?", VietnameseTeencode.forTranslation("Gửi j?", "en"))
    }
}
