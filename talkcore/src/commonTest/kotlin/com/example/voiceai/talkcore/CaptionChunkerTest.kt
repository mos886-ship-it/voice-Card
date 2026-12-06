package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CaptionChunkerTest {
    @Test
    fun preservesDecimalsAndAbbreviationsWhileSplittingFirstSentence() {
        assertEquals(
            "Ask Dr. Chen if 3.14 works." to "Does it? Let me know",
            CaptionChunker.split("Ask Dr. Chen if 3.14 works. Does it? Let me know"),
        )
        assertEquals("你吃飽了嗎？" to "我準備出門。等一下見", CaptionChunker.split("你吃飽了嗎？我準備出門。等一下見"))
    }

    @Test
    fun acceptsLateTerminalPunctuationWithoutTreatingNewWordsAsPunctuation() {
        assertEquals("？", CaptionChunker.lateEnding("你要一起去嗎？", "你要一起去嗎"))
        assertEquals(".", CaptionChunker.lateEnding("I measured 3.14.", "I measured 3.14"))
        assertNull(CaptionChunker.lateEnding("I measured 3.14. Then I left.", "I measured 3.14"))
    }
}
