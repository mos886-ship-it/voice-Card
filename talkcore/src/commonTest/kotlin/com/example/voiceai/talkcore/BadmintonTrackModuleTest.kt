package com.example.voiceai.talkcore

import kotlin.random.Random
import kotlin.test.*

class BadmintonTrackModuleTest {
    private val group = V2Group(1,"G",owner = 1,members = setOf(1,2,3),expires = 0)
    private fun event(kind: V2Kind) = V2Event(7,1,host = 2,kind = kind,title = "T",day = 0,place = "P",
        minimum = 1,limit = 10,audience = setOf(1,2,3),queue = listOf(1,2,3),radius = 100)
    private fun ws(kind: V2Kind) = V2Workspace(groups = listOf(group),events = listOf(event(kind)))
    private fun ctx(kind: V2Kind,actor: Int = 2,solo: Boolean = false) = ActionContext.of(ws(kind),7,actor,0,solo)

    /** 隨機打完整場，每一分都要跟 V2Detail.point 一樣（不改玩法）。 */
    @Test fun badmintonMatchesLegacyPointRule() {
        val c = ctx(V2Kind.BADMINTON)
        for (seed in 0 until 20) {
            val rnd = Random(seed)
            var d = BadmintonModule.empty()
            var legacy = V2Detail()
            while (!d.over) {
                val a = rnd.nextInt(100) < 45 + seed
                d = BadmintonModule.apply(d,BadmintonAction.Point(a),c)
                legacy = legacy.point(a)
                assertEquals(BadmintonModule.fromLegacy(legacy),d)
            }
            assertFailsWith<IllegalArgumentException> { BadmintonModule.apply(d,BadmintonAction.Point(true),c) }
            assertFailsWith<IllegalArgumentException> { legacy.point(true) }
            assertEquals(2,maxOf(d.leftWins,d.rightWins))
        }
    }

    @Test fun badmintonDoublesOnlyBeforeStartAndCards() {
        val c = ctx(V2Kind.BADMINTON)
        val e = EventView.of(event(V2Kind.BADMINTON))
        var d = BadmintonModule.apply(BadmintonModule.empty(),BadmintonAction.Doubles(true),c)
        assertTrue(d.doubles)
        assertEquals(emptyList(),BadmintonModule.cards(e,d,1))
        d = BadmintonModule.apply(d,BadmintonAction.Point(false),c)
        assertFailsWith<IllegalArgumentException> { BadmintonModule.apply(d,BadmintonAction.Doubles(false),c) }
        assertFailsWith<IllegalArgumentException> { BadmintonModule.apply(d,BadmintonAction.Point(true),ctx(V2Kind.BADMINTON,3)) }
        assertEquals(listOf("0","1","0","0","B"),BadmintonModule.cards(e,d,1).single().args)
        repeat(21) { d = BadmintonModule.apply(d,BadmintonAction.Point(true),c) }
        assertEquals(listOf("21 – 1"),d.games)
        repeat(21) { d = BadmintonModule.apply(d,BadmintonAction.Point(true),c) }
        assertEquals("badminton.card.final",BadmintonModule.cards(e,d,1).single().key)
        assertEquals(listOf("21 – 1,21 – 0"),BadmintonModule.summary(e,d).args)
        val back = BadmintonModule.toLegacy(d,V2Detail(expense = 5))
        assertEquals(5,back.expense)
        assertEquals(d,BadmintonModule.fromLegacy(back))
        assertEquals(d,BadmintonModule.decode(BadmintonModule.encode(d),1))
    }

    private fun sample(at: Long,alt: Int,remaining: Int,acc: Int = 8) = V2Sample(at,alt,remaining,acc,4,40,55)

    /** 讀數、抵達、爬升都要跟 V2Detail 一樣。 */
    @Test fun trackMatchesLegacyRules() {
        val tracks = listOf(
            listOf(sample(0,100,300),sample(5000,120,80),sample(10000,110,40),sample(15000,130,10)),
            listOf(sample(0,100,50),sample(2000,100,50),sample(4000,100,50)),          // 間隔太短
            listOf(sample(0,100,90,acc = 31),sample(5000,100,50),sample(10000,100,20)), // 精度不夠
            listOf(sample(0,100,20),sample(5000,100,20)))
        for (t in tracks) {
            val d = TrackDetail(t)
            val legacy = V2Detail(track = t)
            assertEquals(legacy.ascent,d.ascent)
            for (now in listOf(t.last().at,t.last().at+60000,t.last().at+60001,t.last().at-1))
                for (radius in listOf(50,100,200)) {
                    assertEquals(legacy.arrived(radius,now),d.arrived(radius,now))
                    assertEquals(legacy.reading(now),d.reading(now))
                }
        }
        assertTrue(TrackDetail(tracks[0]).arrived(100,15000))
    }

    @Test fun trackActionsCardsAndRegistry() {
        val e = EventView.of(event(V2Kind.HIKE))
        var d = HikeModule.empty()
        assertFailsWith<IllegalArgumentException> { HikeModule.apply(d,TrackAction.Add(sample(0,100,300)),ctx(V2Kind.HIKE,3)) }
        d = HikeModule.apply(d,TrackAction.Add(sample(0,100,300)),ctx(V2Kind.HIKE,3,solo = true))
        assertEquals(listOf("hike","40","4","300"),HikeModule.cards(e,d,1,1000).single().args)
        assertEquals(emptyList(),HikeModule.cards(e,d,1,70000))                     // 超過一分鐘沒有新讀數
        for (i in 1..3) d = HikeModule.apply(d,TrackAction.Add(sample(i*5000L,100+i*10,20)),ctx(V2Kind.HIKE))
        assertEquals("track.card.arrived",HikeModule.cards(e,d,1).single().key)
        assertEquals(listOf("hike","30","4"),HikeModule.summary(e,d).args)
        assertEquals(emptyList(),HikeModule.cards(e,d,9))
        val back = HikeModule.toLegacy(d,V2Detail(left = 2))
        assertEquals(2,back.left)
        assertEquals(d,HikeModule.fromLegacy(back))
        assertEquals(d,HikeModule.decode(HikeModule.encode(d),1))
        assertFailsWith<IllegalArgumentException> { RideModule.apply(d,GolfAction.Stroke(0,0,4),ctx(V2Kind.RIDE)) }

        assertSame(HikeModule,ActivityModules.activity("hike")!!.module)
        assertSame(RideModule,ActivityModules.activity("ride")!!.module)
        assertSame(BadmintonModule,ActivityModules.activity(V2Kind.BADMINTON).module)
        assertEquals(setOf(Capability.LOCATION,Capability.BLE_SENSOR,Capability.HEALTH),RideModule.needs)
        assertEquals(setOf(Capability.LOCATION),HikeModule.needs)
        assertEquals(listOf("dinner","custom","care"),ActivityModules.activities.filter { it.module is LegacyActivity }.map { it.module.id })
    }
}
