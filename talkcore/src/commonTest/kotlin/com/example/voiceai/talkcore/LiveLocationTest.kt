package com.example.voiceai.talkcore
import kotlin.test.*
class LiveLocationTest {
    @Test fun fourDurationsUseMonotonicDeadlinesAndRenewLegacyCompatibleLeases() {
        assertEquals(listOf(900_000L,3_600_000L,28_800_000L,null), LocationDuration.entries.map { it.durationMs })
        LocationDuration.entries.forEach { d ->
            assertTrue(d.deadline(1000) > 1000)
            val remaining = d.deadline(1000) - 1000
            val lease = d.packetLease(remaining)
            assertNotNull(DirectChatPacket.decode(DirectChatPacket.Position(25.0,121.0,1000,lease).encode()))
        }
        assertEquals(Long.MAX_VALUE, LocationDuration.CONTINUOUS.deadline(1000))
        assertEquals(Long.MAX_VALUE, LocationDuration.EIGHT_HOURS.deadline(Long.MAX_VALUE-1))
    }
    @Test fun latestParticipantStateExpiresAndDoesNotResurrectOldSessions() {
        val p = LiveMapPoint("a","A",25.0,121.0,1000,100000)
        assertEquals(1,LiveLocationMap.active(listOf(p,p.copy(updatedAt=2000)),3000).size)
        assertTrue(LiveLocationMap.active(listOf(p,p.copy(updatedAt=2000,until=0)),3000).isEmpty())
        assertTrue(LiveLocationMap.active(listOf(p),100000).isEmpty())
        assertTrue(p.stale(50000)); assertFalse(p.stale(2000))
    }
    @Test fun allParticipantsFitIncludingAntimeridianAndPolarCoordinates() {
        for (coords in listOf(listOf(25.0 to 121.0,25.1 to 121.1,24.9 to 121.2),listOf(0.0 to 179.9,0.0 to -179.9), listOf(90.0 to 0.0,-90.0 to 0.0))) {
            val points = coords.mapIndexed { i,(lat,lon) -> LiveMapPoint("$i","$i",lat,lon,1,100) }
            val v = LiveLocationMap.viewport(points,600,360)!!
            val world = 256.0 * (1 shl v.zoom)
            assertTrue(v.points.all { kotlin.math.abs((it.x-v.centerX)*world) <= 300 && kotlin.math.abs((it.y-v.centerY)*world) <= 180 })
            if(coords[0].second == 179.9) assertTrue(v.zoom >= 8)
        }
    }
}
