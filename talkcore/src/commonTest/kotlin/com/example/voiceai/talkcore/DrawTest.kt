package com.example.voiceai.talkcore

import kotlinx.serialization.json.Json
import kotlin.test.*

class DrawTest {
    private val scope = setOf(1,2,3,4,5,6,7)
    private val t0 = 1_000_000L
    private val min = 60_000L

    /** 固定測例：演算法一改，Android、iOS、主機算出來就不一樣，這裡必須失敗。 */
    @Test fun pinnedVectors() {
        val rungs = Draw.ladder(42L,4)
        assertEquals(Draw.rows(4),rungs.size)
        assertEquals(listOf(true,false,true),rungs[0])
        assertEquals(listOf(true,false,false),rungs[1])
        assertEquals(listOf(false,true,false),rungs[11])
        assertEquals(listOf(5,2,6),Draw.roll(42L,1,0,3))
        assertEquals(listOf(1,1,5),Draw.roll(42L,2,0,3))
        assertEquals(listOf(2),Draw.roll(42L,1,1,1))
    }

    @Test fun sameSeedSameResult() {
        assertEquals(Draw.ladder(7L,6),Draw.ladder(7L,6))
        assertEquals(Draw.roll(7L,3,2,2),Draw.roll(7L,3,2,2))
        assertNotEquals(Draw.ladder(7L,6),Draw.ladder(8L,6))
        assertTrue((0 until 50).map { Draw.roll(it.toLong(),1,0,1) }.flatten().toSet() == (1..6).toSet())
    }

    @Test fun ladderIsOneToOneWithoutAdjacentRungs() {
        for (n in 2..Draw.LADDER_MAX) for (seed in 0L until 40L) {
            val rungs = Draw.ladder(seed,n)
            assertTrue(rungs.all { row -> row.size == n-1 && row.zipWithNext().none { (a,b) -> a && b } })
            assertEquals((0 until n).toSet(),(0 until n).map { Draw.walk(rungs,it) }.toSet())
        }
    }

    @Test fun ladderPickRevealAndLock() {
        var d = DrawDetail().ladder(1,listOf(1,2,3,4),listOf("買單","點菜","","倒茶"),scope,t0,99L)
        d = d.pick(1,0,scope).pick(2,3,scope).pick(3,1,scope)
        assertEquals(setOf(4),d.current!!.waitingFor())
        assertNull(d.current!!.outcomeOf(1))                          // 揭曉前看不到
        assertFailsWith<IllegalArgumentException> { d.pick(4,0,scope) } // 已被選走的線
        assertFailsWith<IllegalArgumentException> { d.pick(1,2,scope) } // 選了不能改
        assertFailsWith<IllegalArgumentException> { d.reveal(1,scope,t0) } // 還有人沒選
        d = d.pick(4,2,scope).reveal(3,scope,t0+1)
        val r = d.rounds.single()
        assertNull(d.current)
        assertTrue(r.verified())
        assertEquals(listOf("買單","點菜","","倒茶").toSet(),r.people.map { r.outcomeOf(it) }.toSet())
        val rungs = Draw.ladder(99L,4)
        assertEquals("買單,點菜,,倒茶".split(",")[Draw.walk(rungs,0)],r.outcomeOf(1))
        // 揭曉後鎖定
        assertFailsWith<IllegalArgumentException> { d.reveal(1,scope,t0+2) }
        assertFailsWith<IllegalArgumentException> { d.pick(1,0,scope) }
        // 再抽一次是新的一筆，舊筆保留
        val again = d.ladder(1,listOf(1,2,3,4),r.outcomes,scope,t0+5,100L)
        assertEquals(listOf(1,2),again.rounds.map { it.no })
        assertEquals(r,again.rounds[0])
    }

    @Test fun ladderStarterRevealsAfterDeadlineWithAutoPick() {
        var d = DrawDetail().ladder(1,listOf(1,2,3),listOf("A","B","C"),scope,t0,5L,minutes = 5).pick(2,2,scope)
        assertFailsWith<IllegalArgumentException> { d.reveal(1,scope,t0+5*min-1) }
        assertFailsWith<IllegalArgumentException> { d.reveal(2,scope,t0+5*min) } // 只有發起人能提早揭曉
        d = d.reveal(1,scope,t0+5*min)
        val r = d.rounds.single()
        assertEquals(mapOf(2 to 2,1 to 0,3 to 1),r.picks)               // 依序代選剩下的線
        assertEquals(mapOf(1 to true,3 to true),r.proxy)
        assertTrue(r.verified())
    }

    /** 找一個第一輪就同點的種子，確認只有同點的人加擲。 */
    @Test fun diceTieOnlyTiedReroll() {
        val people = listOf(1,2,3,4,5,6)
        val seed = (0L until 500L).first { s ->
            val sums = people.map { Draw.roll(s,it,0,1).sum() }
            sums.toSet().size < sums.size
        }
        var d = DrawDetail().dice(2,people,1,true,scope,t0,seed)
        for (p in people) d = d.roll(p,scope)
        var r = d.current!!
        val first = people.associateWith { Draw.roll(seed,it,0,1).sum() }
        val tied = first.filter { (_,v) -> first.values.count { it == v } > 1 }.keys
        assertEquals(tied,r.waitingFor())
        assertFailsWith<IllegalArgumentException> { d.roll((people - tied).first(),scope) }
        while (d.current != null) for (p in d.current!!.waitingFor()) d = d.roll(p,scope)
        r = d.rounds.single()
        assertEquals(people.toSet(),r.result!!.toSet())
        assertTrue(r.verified())
        assertTrue(r.rolls.filterKeys { it !in tied }.values.all { it.size == 1 })
        // 比大：第一輪點數由大到小
        val order = r.result!!.map { first.getValue(it) }
        assertEquals(order.sortedDescending(),order)
        assertFailsWith<IllegalArgumentException> { d.roll(1,scope) }      // 揭曉後鎖定
    }

    @Test fun diceLowOrdersAscending() {
        val people = listOf(1,2,3,4,5)
        var d = DrawDetail().dice(1,people,3,false,scope,t0,1234L)
        while (d.current != null) for (p in d.current!!.waitingFor()) d = d.roll(p,scope)
        val r = d.rounds.single()
        val first = r.result!!.map { Draw.roll(1234L,it,0,3).sum() }
        assertEquals(first.sorted(),first)
        assertTrue(r.verified())
    }

    @Test fun diceTimeoutProxyOrExcludeIsRecorded() {
        var d = DrawDetail().dice(1,listOf(1,2,3),2,true,scope,t0,77L,minutes = 10).roll(1,scope)
        assertFailsWith<IllegalArgumentException> { d.settle(1,2,true,t0+10*min-1) } // 期限未到
        assertFailsWith<IllegalArgumentException> { d.settle(2,3,true,t0+10*min) }   // 不是發起人
        assertFailsWith<IllegalArgumentException> { d.settle(1,1,true,t0+10*min) }   // 已經擲了
        d = d.settle(1,2,true,t0+10*min).settle(1,3,false,t0+10*min)
        while (d.current != null) for (p in d.current!!.waitingFor()) d = d.settle(1,p,true,t0+10*min)
        val r = d.rounds.single()
        assertEquals(true,r.proxy[2])
        assertEquals(false,r.proxy[3])
        assertFalse(3 in r.result!!)                                       // 排除的人不在名次
        assertEquals(setOf(1,2),r.result!!.toSet())
        assertTrue(r.verified())
    }

    @Test fun scopeAndStartRules() {
        assertFailsWith<IllegalArgumentException> { DrawDetail().dice(1,listOf(1,9),1,true,scope,t0,1L) } // 9 不在受邀範圍
        assertFailsWith<IllegalArgumentException> { DrawDetail().dice(9,listOf(1,2),1,true,scope,t0,1L) } // 發起人不在範圍
        assertFailsWith<IllegalArgumentException> { DrawDetail().dice(1,listOf(1,1),1,true,scope,t0,1L) }
        assertFailsWith<IllegalArgumentException> { DrawDetail().dice(1,listOf(1,2),4,true,scope,t0,1L) }
        assertFailsWith<IllegalArgumentException> { DrawDetail().dice(1,listOf(1,2),1,true,scope,t0,1L,minutes = 61) }
        assertFailsWith<IllegalArgumentException> { DrawDetail().ladder(1,listOf(1,2,3),listOf("A","B"),scope,t0,1L) }
        assertFailsWith<IllegalArgumentException> { DrawDetail().ladder(1,(1..13).toList(),List(13) { "" },(1..13).toSet(),t0,1L) }
        val d = DrawDetail().dice(1,listOf(1,2,3),1,true,scope,t0,1L)
        assertFailsWith<IllegalArgumentException> { d.dice(1,listOf(1,2),1,true,scope,t0,2L) }      // 上一筆還沒揭曉
        val removed = scope - 3                                                 // 3 被移出群組
        assertFailsWith<IllegalArgumentException> { d.roll(3,removed) }
        assertFalse(d.visibleTo(3,removed))
        assertFalse(d.visibleTo(9,scope))
        assertTrue(d.visibleTo(5,scope))                                        // 受邀但沒參加，看得到

        assertTrue(Draw.canStart(5,host = 5,owner = 1,anyoneHosts = false,going = emptyList()))
        assertTrue(Draw.canStart(1,host = 5,owner = 1,anyoneHosts = false,going = emptyList()))
        assertFalse(Draw.canStart(2,host = 5,owner = 1,anyoneHosts = false,going = listOf(2)))
        assertTrue(Draw.canStart(2,host = 5,owner = 1,anyoneHosts = true,going = listOf(2)))
        assertFalse(Draw.canStart(3,host = 5,owner = 1,anyoneHosts = true,going = listOf(2)))
    }

    @Test fun tamperedRecordFailsVerification() {
        var d = DrawDetail().dice(1,listOf(1,2),1,true,scope,t0,5L)
        while (d.current != null) for (p in d.current!!.waitingFor()) d = d.roll(p,scope)
        val r = d.rounds.single()
        assertTrue(r.verified())
        val fake = r.rolls.getValue(1).toMutableList().also { it[0] = listOf(7) }
        assertFalse(r.copy(rolls = r.rolls + (1 to fake)).verified())
        assertFalse(r.copy(result = r.result!!.reversed()).verified())
    }

    @Test fun jsonRoundTrip() {
        var d = DrawDetail().ladder(1,listOf(1,2),listOf("A","B"),scope,t0,3L).pick(1,1,scope).pick(2,0,scope).reveal(1,scope,t0)
        d = d.dice(2,listOf(1,2,3),2,false,scope,t0+1,4L).roll(1,scope)
        val back = Json.decodeFromString<DrawDetail>(Json.encodeToString(DrawDetail.serializer(),d))
        assertEquals(d,back)
        assertTrue(back.rounds.all { it.verified() })
        assertEquals(DrawDetail(),Json.decodeFromString<DrawDetail>("{}"))
    }

    @Test fun pathEndsWhereWalkEnds() {
        for (n in 2..Draw.LADDER_MAX) {
            val rungs = Draw.ladder(7L*n,n)
            for (lane in 0 until n) {
                val p = Draw.path(rungs,lane)
                assertEquals(rungs.size+1,p.size)
                assertEquals(lane,p.first())
                assertTrue(p.zipWithNext().all { (a,b) -> kotlin.math.abs(a-b) <= 1 })
                assertEquals(Draw.walk(rungs,lane),p.last())
            }
        }
    }
}
