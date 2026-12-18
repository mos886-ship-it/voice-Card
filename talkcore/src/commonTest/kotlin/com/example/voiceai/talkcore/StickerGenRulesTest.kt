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
        // Dylan 2026-12-19：張數要 8 的倍數（8／16／24／32；一排 4 個）
        assertTrue(StickerGenRules.validCount(8))
        assertTrue(StickerGenRules.validCount(16))
        assertTrue(StickerGenRules.validCount(24))
        assertTrue(StickerGenRules.validCount(StickerGenRules.MAX_COUNT))
        assertFalse(StickerGenRules.validCount(0))
        assertFalse(StickerGenRules.validCount(1))
        assertFalse(StickerGenRules.validCount(12))
        assertFalse(StickerGenRules.validCount(StickerGenRules.MAX_COUNT + 1))
    }

    @Test fun encodeDecodeRoundTrip() {
        val jobs = listOf(
            StickerGenJob("a1", "早安", 8, "done", "測試引擎", "test-model", 1700000000000L, "", 8),
            StickerGenJob("b2", "謝謝", 16, "failed", "測試引擎", "test-model", 1700000001000L, "圖產生失敗", 0),
        )
        assertEquals(jobs, StickerGenRules.decode(StickerGenRules.encode(jobs)))
        assertEquals(emptyList(), StickerGenRules.decode("壞資料"))
    }

    @Test fun twoStageRouteChoice() {
        // 兩段式：伺服器有額度先用伺服器；額度用完／不可用才用自己的金鑰；都沒有才失敗（null）
        assertEquals(StickerGenRoutes.SERVER, StickerGenRoutes.choose(serverAvailable = true, serverQuotaLeft = 3, hasByoKey = true))
        assertEquals(StickerGenRoutes.BYOK, StickerGenRoutes.choose(serverAvailable = true, serverQuotaLeft = 0, hasByoKey = true))
        assertEquals(StickerGenRoutes.BYOK, StickerGenRoutes.choose(serverAvailable = false, serverQuotaLeft = 5, hasByoKey = true))
        assertEquals(null, StickerGenRoutes.choose(serverAvailable = true, serverQuotaLeft = 0, hasByoKey = false))
        assertEquals(null, StickerGenRoutes.choose(serverAvailable = false, serverQuotaLeft = 0, hasByoKey = false))
        // Dylan 2026-12-19：大D 生圖先不提供 → 第一段關閉（SERVER_OFFERED=false），只能走自備金鑰或失敗
        assertEquals(false, StickerGenRoutes.SERVER_OFFERED)
        assertEquals(StickerGenRoutes.BYOK, StickerGenRoutes.choose(StickerGenRoutes.SERVER_OFFERED, 5, hasByoKey = true))
        assertEquals(null, StickerGenRoutes.choose(StickerGenRoutes.SERVER_OFFERED, 5, hasByoKey = false))
    }

    @Test fun badStatusFallsBackToFailed() {
        val decoded = StickerGenRules.decode("""[{"id":"x","prompt":"p","count":999,"status":"weird"}]""")
        assertEquals(1, decoded.size)
        assertEquals("failed", decoded[0].status)
        assertEquals(StickerGenRules.MAX_COUNT, decoded[0].count)
    }
}
