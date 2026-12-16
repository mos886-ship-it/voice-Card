package com.example.voiceai.talkcore

import kotlin.test.*

class GolfSimulationTest {
    @Test fun opening() {
        val d=GolfSimulation()
        assertEquals(32,d.gross)
        assertEquals(10,d.stable)
        assertEquals(60,d.hitRate)
        assertEquals(6,d.ranking.indexOf(5))
        assertEquals(listOf(7,11,16,18),d.teams.map(d::teamScore))
    }
    @Test fun limitsAndBestThree(){
        val a=GolfSimulation().change(true,-9).change(false,4)
        assertEquals(1,a.strokes)
        assertEquals(0,a.putts)
        val b=a.change(true,15).record()
        assertEquals(12,b.scores.last())
        assertEquals(15,b.teamScore(1))
        assertEquals(9,b.hole)
    }
    @Test fun parThreeAndFinish(){
        val d=(1..11).fold(GolfSimulation()){s,_->s.copy(fairway=true,gir=true).record()}
        assertEquals(14,d.chances)
        assertEquals(12,d.hits)
        assertEquals(13,d.greens)
        assertEquals(35,d.puttsTotal)
        assertEquals(-14,d.net)
        assertEquals(18,d.thru(1))
        assertEquals(d,d.record().change(true,1))
    }
}
