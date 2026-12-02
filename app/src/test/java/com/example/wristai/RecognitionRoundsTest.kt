package com.example.wristai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionRoundsTest {
    @Test fun duplicateCompletionAndOldCallbacksCannotRestartNewRound() {
        val sessions = RecognitionRounds()
        val first = sessions.open(0)
        assertTrue(sessions.finish(first))
        assertFalse(sessions.finish(first))
        assertTrue(sessions.takeRestart(first))
        assertFalse(sessions.takeRestart(first))
        val second = sessions.open(150)
        assertFalse(sessions.owns(first))
        assertFalse(sessions.finish(first))
        assertTrue(sessions.owns(second))
    }

    @Test fun stoppedSessionCannotRestart() {
        val sessions = RecognitionRounds()
        val first = sessions.open(0)
        assertTrue(sessions.finish(first))
        sessions.stop()
        val second = sessions.open(200)
        assertFalse(sessions.takeRestart(first))
        assertTrue(sessions.owns(second))
    }

    @Test fun silenceWaitsButUnansweredSpeechRecovers() {
        val sessions = RecognitionRounds()
        val round = sessions.open(0)
        assertTrue(sessions.stalled(round, 8_000))
        sessions.ready(round)
        assertFalse(sessions.stalled(round, 10_000))
        sessions.voice(round, 10_500)
        assertTrue(sessions.awaitingText(round, 12_500))
        assertFalse(sessions.stalled(round, 13_000))
        assertTrue(sessions.stalled(round, 14_500))
        sessions.progress(round)
        assertFalse(sessions.awaitingText(round, 20_000))
        assertFalse(sessions.stalled(round, 20_000))
    }

    @Test fun repeatedSpeechWithoutTextCannotPostponeRecoveryForever() {
        val sessions = RecognitionRounds()
        val round = sessions.open(0)
        sessions.ready(round)
        sessions.voice(round, 100)
        sessions.voice(round, 4_000)
        sessions.voice(round, 7_000)
        assertTrue(sessions.stalled(round, 8_100))
    }
}
