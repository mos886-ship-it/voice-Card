package com.example.wristai

import org.junit.Assert.assertEquals
import org.junit.Test

class DylanMoodTest {
    @Test fun idleDaytime() {
        assertEquals(DylanMood.State.IDLE, DylanMood.moodFor(false, false, false, false, 14))
    }
    @Test fun listeningWins() {
        assertEquals(DylanMood.State.LISTENING, DylanMood.moodFor(true, true, true, true, 14))
    }
    @Test fun thinkingBeforeCelebrate() {
        assertEquals(DylanMood.State.THINKING, DylanMood.moodFor(false, true, true, false, 14))
        assertEquals(DylanMood.State.THINKING, DylanMood.moodFor(false, true, false, true, 14))
    }
    @Test fun celebrateBeforeRemind() {
        assertEquals(DylanMood.State.CELEBRATE, DylanMood.moodFor(false, false, true, true, 14))
    }
    @Test fun remindingDaytime() {
        assertEquals(DylanMood.State.REMINDING, DylanMood.moodFor(false, false, false, true, 9))
    }
    @Test fun restAtNight() {
        assertEquals(DylanMood.State.REST, DylanMood.moodFor(false, false, false, false, 22))
        assertEquals(DylanMood.State.REST, DylanMood.moodFor(false, false, false, false, 0))
        assertEquals(DylanMood.State.REST, DylanMood.moodFor(false, false, false, false, 5))
        assertEquals(DylanMood.State.IDLE, DylanMood.moodFor(false, false, false, false, 6))
        assertEquals(DylanMood.State.IDLE, DylanMood.moodFor(false, false, false, false, 21))
    }
    @Test fun flagsFlowThroughObject() {
        DylanMood.reset()
        DylanMood.listening(true)
        assertEquals(DylanMood.State.LISTENING, DylanMood.mood.value)
        DylanMood.listening(false)
        DylanMood.celebrate()
        assertEquals(DylanMood.State.CELEBRATE, DylanMood.mood.value)
        DylanMood.celebrateDone()
        DylanMood.reset()
    }
}
