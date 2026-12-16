package com.example.voiceai.talkcore

import kotlin.test.*

class V2DrawWorkspaceTest {
    private val ws = V2Workspace(groups = listOf(V2Group(1,"G",owner = 1,members = setOf(1,2,3,4),expires = 0,anyoneHosts = false)),
        events = listOf(
            V2Event(1,1,host = 2,module = "dinner",title = "Lunch",day = 0,place = "P",minimum = 1,limit = 10,
                audience = setOf(1,2,3,4),queue = listOf(2,3,4)),
            V2Event(2,1,host = 2,module = "hike",title = "Hike",day = 0,place = "P",minimum = 1,limit = 10,
                audience = setOf(1,2,3),queue = listOf(2,3))))
    private val describe: (DrawRound) -> String = { "#${it.no}:${it.result}" }

    @Test fun ladderRevealByParticipantPostsBoardOnce() {
        var s = ws.draw(2,1,DrawAction.Ladder(listOf(2,3,4),listOf("買單","","點菜"),11L),0,describe)
        assertTrue(s.events[0].board.isEmpty())
        assertFailsWith<IllegalArgumentException> { s.draw(1,2,DrawAction.Roll,0,describe) }     // 登山這場沒有進行中的抽籤
        s = s.draw(2,1,DrawAction.Pick(0),0,describe).draw(3,1,DrawAction.Pick(2),0,describe).draw(4,1,DrawAction.Pick(1),0,describe)
        s = s.draw(4,1,DrawAction.Reveal,0,describe)                                            // 一般參加者揭曉，不限主辦
        val e = s.events[0]
        assertEquals(1,e.board.size)
        assertEquals("#1:${e.draw.rounds.single().result}",e.board.single())
        assertEquals(ws.events[0].version+5,e.version)
        // 再抽一次：新的一筆、再一則佈告，舊結果保留
        s = s.draw(1,1,DrawAction.Dice(listOf(2,3),1,true,5L),0,describe)                       // 群組管理者可以發起
        while (s.events[0].draw.current != null) for (p in s.events[0].draw.current!!.waitingFor()) s = s.draw(p,1,DrawAction.Roll,0,describe)
        assertEquals(2,s.events[0].board.size)
        assertEquals(listOf(1,2),s.events[0].draw.rounds.map { it.no })
        // 存檔往返（schema 1 與升級後再降級）
        assertEquals(s,V2Workspace.decode(s.encode()))
        assertEquals(s,V2Workspace.decode(V2Migration.downgrade(V2Migration.upgrade(s.encode()))))
    }

    @Test fun gateAndStartRulesApply() {
        assertFailsWith<IllegalArgumentException> { ws.draw(3,1,DrawAction.Dice(listOf(2,3),1,true,5L),0,describe) } // 一般成員不能發起
        val removed = ws.copy(groups = listOf(ws.groups[0].copy(members = setOf(1,2,3))))
        assertFailsWith<IllegalArgumentException> { removed.draw(2,1,DrawAction.Dice(listOf(2,4),1,true,5L),0,describe) } // 4 已移出
        val cancelled = ws.copy(events = listOf(ws.events[0].copy(phase = V2Phase.CANCELLED)))
        assertFailsWith<IllegalArgumentException> { cancelled.draw(2,1,DrawAction.Dice(listOf(2,3),1,true,5L),0,describe) }
        assertTrue(ws.events[0].drawEnabled)
        assertTrue(ws.events[1].drawEnabled)                                                     // W7：登山、回診也能抽籤
        assertTrue(ActivityModules.activities.all { a -> a.features.any { it.module == "draw" } })
        assertEquals(DrawDetail(),ws.events[0].draw)
    }
}
