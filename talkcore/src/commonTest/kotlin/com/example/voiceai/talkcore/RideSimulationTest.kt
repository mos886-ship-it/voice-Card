package com.example.voiceai.talkcore

import kotlin.test.*

class RideSimulationTest {
    @Test fun initialReadingsMatchProvidedExample() {
        val d=RideSimulation(0)
        assertEquals(6,d.riders.size)
        assertEquals("0:49:19",d.time)
        assertEquals(111.10,d.total,.001)
        assertEquals(.89,d.gap,.001)
        assertEquals(27.4,d.me.speed)
        assertEquals(142,d.me.hr)
        assertEquals(60,d.trend(0).size)
    }
    @Test fun rideStopsAtDestination() {
        assertTrue(RideSimulation(1).me.distance>RideSimulation(0).me.distance)
        val finish=RideSimulation(7200)
        assertTrue(finish.riders.all {it.distance==42.0 && it.speed==0.0})
        assertEquals(0.0,finish.gap)
    }
}
