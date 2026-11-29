package com.example.wristai

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TalkEchoTest {
    @After fun reset() = TalkEcho.clear()

    @Test fun translationHeardBackIsEcho() {
        val now = 1_000_000L
        TalkEcho.rememberAt(now - 3_000, "我們明天下午在車站見面")
        assertTrue(TalkEcho.isEcho("明天下午在車站見面", now))          // 辨識到一部分
        assertTrue(TalkEcho.isEcho("我們明天下午在車站見麵", now))       // 一個字聽錯
    }

    @Test fun realReplyIsNotEcho() {
        val now = 1_000_000L
        TalkEcho.rememberAt(now - 3_000, "我們明天下午在車站見面")
        assertFalse(TalkEcho.isEcho("好啊那我三點到", now))
        assertFalse(TalkEcho.isEcho("好", now))                          // 太短不判斷
    }

    @Test fun englishAndOldLines() {
        val now = 1_000_000L
        TalkEcho.rememberAt(now - 2_000, "See you at the station tomorrow")
        assertTrue(TalkEcho.isEcho("see you at the station", now))
        assertFalse(TalkEcho.isEcho("I will bring the tickets", now))
        TalkEcho.clear()
        TalkEcho.rememberAt(now - 25_000, "See you at the station tomorrow")
        assertFalse(TalkEcho.isEcho("see you at the station", now))     // 超過 20 秒就不算
    }
}
