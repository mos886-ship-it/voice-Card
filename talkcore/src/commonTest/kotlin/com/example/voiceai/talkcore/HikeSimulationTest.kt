package com.example.voiceai.talkcore
import kotlin.test.*

class HikeSimulationTest {
    @Test fun initialProfileAndThreshold() {
        val h=HikeSimulation(0)
        assertEquals(943,h.me.altitude)
        assertEquals(68,h.percent)
        assertEquals(41,h.minutes)                                // 0.78 公里 ÷ 這趟平均約 1.2 公里／時
        assertEquals(780,h.me.left)
        assertEquals(listOf(4,5,6,7),h.behind.map {it.id})
        assertFalse(h.canCheckIn)
    }
    @Test fun summitAndClamps() {
        val h=HikeSimulation(2500)
        assertTrue(h.canCheckIn)
        assertEquals(1120,h.me.altitude)
        assertEquals(0,h.me.left)
        assertEquals(100,h.percent)
        assertEquals(560.0,HikeSimulation.elevation(-1.0))
    }
}
