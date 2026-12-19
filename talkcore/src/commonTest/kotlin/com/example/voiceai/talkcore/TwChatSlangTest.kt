package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TwChatSlangTest {
    @Test fun expandsSafePhrases() {
        assertEquals("不好意思，我晚點到", TwChatSlang.forTranslation("ㄅ好意思，我晚點到", "zh-TW"))
        assertEquals("你到了嗎？", TwChatSlang.forTranslation("你到ㄌㄇ？", "zh"))
        assertEquals("這樣可以嗎？", TwChatSlang.forTranslation("這樣可以ㄇ？", "zh-TW"))
        assertEquals("晚點再聊吧", TwChatSlang.forTranslation("晚點再聊ㄅ", "zh-TW"))
        assertEquals("這是你的嗎？", TwChatSlang.forTranslation("這是你ㄉ嗎？", "zh-TW"))
        assertEquals("好啦，明天見", TwChatSlang.forTranslation("豪啦，明天見", "zh-TW"))
        assertEquals("半夜不要開擴音啦", TwChatSlang.forTranslation("半夜母湯開擴音啦", "zh-TW"))
        assertEquals("這家店很有感覺", TwChatSlang.forTranslation("這家店很有 fu", "zh-TW"))
        assertEquals("收到囉，謝謝！", TwChatSlang.forTranslation("收到囉，3Q！", "zh-TW"))
        assertEquals("我要下線了，掰掰", TwChatSlang.forTranslation("我要下線了，88", "zh-TW"))
        assertEquals("（笑） 太棒了", TwChatSlang.forTranslation("XD 太棒了", "zh-TW"))
        assertEquals("差一秒就趕上了 （懊惱）", TwChatSlang.forTranslation("差一秒就趕上了 orz", "zh-TW"))
    }

    @Test fun leavesOtherLanguagesAlone() {
        assertEquals("3Q very much", TwChatSlang.forTranslation("3Q very much", "en"))
        assertEquals("88", TwChatSlang.forTranslation("88", "ja"))
        assertEquals("母湯", TwChatSlang.forTranslation("母湯", "nan-TW"))
    }

    @Test fun keepsCounterExamples() {
        for (s in listOf("88 號公車往哪裡開？", "2026 Q3 報告", "編號 3Q-174", "他頭很暈", "消防員正在滅火",
            "https://example.com/88", "@88 你好", "ㄅㄆㄇ練習", "第 88 屆校慶")) {
            assertEquals(s, TwChatSlang.forTranslation(s, "zh-TW"), s)
        }
    }

    @Test fun chatSlangRoutesByLanguage() {
        assertEquals("Gửi gì?", ChatSlang.forTranslation("Gửi j?", "vi"))
        assertEquals("收到囉，謝謝！", ChatSlang.forTranslation("收到囉，3Q！", "zh-TW"))
        assertEquals("mik", ChatSlang.forTranslation("mik", "zh-TW"))
        assertEquals("3Q", ChatSlang.forTranslation("3Q", "en"))
        assertTrue(ChatSlang.libraries.size == 2 && ChatSlang.libraries.all { it.second > 0 })
    }

    @Test fun entriesAndRulesStayInSync() {
        assertTrue(TwChatSlang.entries.size >= 15)
        TwChatSlang.entries.forEach { (from, _) ->
            assertTrue(TwChatSlang.forTranslation(from, "zh-TW") != from, from)
        }
    }
}
