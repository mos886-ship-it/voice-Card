package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

    @Test
    fun longChineseWithoutCommasCutsBeforeConnectiveNotInsideWord() {
        val text = "我今天早上起床之後覺得有點累因為昨天晚上太晚睡了明天還要上班所以早點休息比較好不然會很累"
        val (head, tail) = CaptionChunker.split(text)!!
        assertEquals(text, head + tail)
        assertEquals("我今天早上起床之後覺得有點累因為昨天晚上太晚睡了明天還要上班", head)
        assertTrue(tail.startsWith("所以"), "cut: $head | $tail")
    }

    @Test
    fun longChineseCutsAfterParticleWhenNoConnective() {
        val text = "這家店的牛肉麵真的很好吃湯頭很濃麵條很有嚼勁老闆人也很好每次去都會多給一點小菜我們下次再一起來吧好不好呀"
        val (head, tail) = CaptionChunker.split(text)!!
        assertEquals(text, head + tail)
        assertTrue(head.length >= 8)
    }

    @Test
    fun koreanLongTextCutsAtSpace() {
        val text = "오늘은 날씨가 정말 좋아서 친구들이랑 공원에 가서 산책도 하고 맛있는 음식도 먹고 사진도 많이 찍었어요 다음에도 또 가고 싶어요"
        val (head, tail) = CaptionChunker.split(text)!!
        assertEquals(text, head + " " + tail)
        assertFalse(head.last().isWhitespace())
    }

    @Test
    fun fallsBackToLengthWhenNothingFits() {
        val text = "一二三四五六七八九十一二三四五六七八九十一二三四五六七八九十一二三四五六七八九十一二三四五六"
        val (head, tail) = CaptionChunker.split(text)!!
        assertEquals(text.length - 6, head.length)
        assertEquals(text, head + tail)
    }
}
