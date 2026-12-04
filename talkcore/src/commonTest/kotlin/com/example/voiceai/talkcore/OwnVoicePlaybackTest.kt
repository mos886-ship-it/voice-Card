package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OwnVoicePlaybackTest {
    private val line = OwnVoiceLine("room", "speaker", "message", "ko-KR", 2)

    @Test
    fun acceptsOnlyMatchingCurrentReplyOnce() {
        val playback = OwnVoicePlayback(line, 100)
        assertFalse(playback.accept(OwnVoiceAsset(1, line.copy(revision = 1), "previous"), 200))
        assertTrue(playback.accept(OwnVoiceAsset(1, line, "current"), 300))
        assertFalse(playback.fallback())
    }

    @Test
    fun systemVoiceWinsOnceAfterDeadline() {
        val playback = OwnVoicePlayback(line, 100)
        assertFalse(playback.accept(OwnVoiceAsset(1, line, "late"), 1_600))
        assertTrue(playback.fallback())
        assertFalse(playback.accept(OwnVoiceAsset(1, line, "duplicate"), 1_601))
    }
}
