package com.example.voiceai.talkcore

import kotlin.test.*

class BallSimulationTest {
    @Test fun service() {
        val b=BallSimulation()
        assertEquals(0,b.server)
        assertEquals(5,b.receiver)
        val c=b.score(true)
        assertEquals(0,c.server)
        assertEquals(1,c.receiver)
        val d=c.score(false)
        assertEquals(c.left,d.left)
        assertEquals(1,d.server)
        assertEquals(16,d.points[1])
        assertEquals(488,d.kcal)
    }
    @Test fun deuceAndCap() {
        val b=BallSimulation(20,20).score(true)
        assertFalse(b.ended)
        val c=b.score(true)
        assertTrue(c.ended)
        assertEquals(3,c.wins(2))
        assertEquals(2,c.losses(1))
        assertEquals(c,c.score(false))
        assertTrue(BallSimulation(29,29).score(true).ended)
    }
    @Test fun decidingGame() {
        val d=BallSimulation(them=20).score(false)
        assertEquals(3,d.game)
        assertEquals(0,d.them)
        assertEquals(1,d.server)
        val interval=d.copy(them=10).score(false)
        assertTrue(interval.interval)
        assertFalse(interval.score(true).interval)
        assertEquals(2,d.copy(them=20).score(false).losses(2))
    }
    @Test fun rotation() {
        val b=BallSimulation()
        assertEquals(listOf(6,7,8,9),b.rotate().pool.take(4))
        assertEquals(b,(1..7).fold(b){d,_->d.rotate()})
    }
}
