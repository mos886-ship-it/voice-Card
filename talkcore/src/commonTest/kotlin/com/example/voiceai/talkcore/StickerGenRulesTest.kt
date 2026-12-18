package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StickerGenRulesTest {
    @Test fun promptRules() {
        assertTrue(StickerGenRules.validPrompt("說一句話：早安"))
        assertFalse(StickerGenRules.validPrompt("  "))
        assertFalse(StickerGenRules.validPrompt("字".repeat(StickerGenRules.MAX_PROMPT + 1)))
    }

    @Test fun countBounds() {
        assertTrue(StickerGenRules.validCount(1))
        assertTrue(StickerGenRules.validCount(StickerGenRules.MAX_COUNT))
        assertFalse(StickerGenRules.validCount(0))
        assertFalse(StickerGenRules.validCount(StickerGenRules.MAX_COUNT + 1))
    }

    @Test fun encodeDecodeRoundTrip() {
        val jobs = listOf(
            StickerGenJob("a1", "早安", 4, "done", "測試引擎", "test-model", 1700000000000L, "", 4),
            StickerGenJob("b2", "謝謝", 2, "failed", "測試引擎", "test-model", 1700000001000L, "圖產生失敗", 0),
        )
        assertEquals(jobs, StickerGenRules.decode(StickerGenRules.encode(jobs)))
        assertEquals(emptyList(), StickerGenRules.decode("壞資料"))
    }

    @Test fun badStatusFallsBackToFailed() {
        val decoded = StickerGenRules.decode("""[{"id":"x","prompt":"p","count":999,"status":"weird"}]""")
        assertEquals(1, decoded.size)
        assertEquals("failed", decoded[0].status)
        assertEquals(StickerGenRules.MAX_COUNT, decoded[0].count)
    }
}
