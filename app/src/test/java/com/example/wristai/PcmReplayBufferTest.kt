package com.example.wristai

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PcmReplayBufferTest {
    @Test fun resetMidSentenceReplaysThePrefixAndKeepsSpeechCapturedDuringTheGap() {
        val buffer = PcmReplayBuffer(20)
        val firstRound = PcmReadCursor(0)
        val reusedCaptureBuffer = byteArrayOf(1, 2)
        buffer.append(reusedCaptureBuffer, 2)
        firstRound.markWritten(checkNotNull(buffer.readFrom(0)))

        val retryAt = firstRound.resumeFrom(recovery = true, publishedText = false)
        reusedCaptureBuffer[0] = 3
        reusedCaptureBuffer[1] = 4
        buffer.append(reusedCaptureBuffer, 2)
        buffer.append(byteArrayOf(5, 6), 2)

        val secondRound = PcmReadCursor(retryAt)
        val recovered = mutableListOf<Byte>()
        repeat(3) {
            val chunk = checkNotNull(buffer.readFrom(secondRound.writtenThrough))
            recovered += chunk.bytes.toList()
            secondRound.markWritten(chunk)
        }

        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6), recovered.toByteArray())
        assertNull(buffer.readFrom(secondRound.writtenThrough))
    }

    @Test fun retryAfterPublishingTextStartsWithAudioNotYetWritten() {
        val buffer = PcmReplayBuffer(20)
        val cursor = PcmReadCursor(0)
        buffer.append(byteArrayOf(1, 2), 2)
        cursor.markWritten(checkNotNull(buffer.readFrom(0)))
        buffer.append(byteArrayOf(3, 4), 2)
        val left = checkNotNull(buffer.readFrom(cursor.resumeFrom(recovery = true, publishedText = true)))
        assertArrayEquals(byteArrayOf(3, 4), left.bytes)
        assertEquals(2L, cursor.resumeFrom(recovery = false, publishedText = false))
    }

    @Test fun anExpiredPositionExposesTheGapInsteadOfReorderingAudio() {
        val buffer = PcmReplayBuffer(4)
        buffer.append(byteArrayOf(1, 2), 2)
        buffer.append(byteArrayOf(3, 4), 2)
        buffer.append(byteArrayOf(5, 6), 2)
        assertEquals(2L, buffer.readFrom(0)?.startByte)
        assertArrayEquals(byteArrayOf(5, 6), buffer.readFrom(4L)?.bytes)
    }
}
