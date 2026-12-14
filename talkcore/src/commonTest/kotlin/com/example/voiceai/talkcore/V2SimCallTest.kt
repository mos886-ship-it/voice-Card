package com.example.voiceai.talkcore

import kotlin.test.*

class V2SimCallTest{
    @Test fun captionGate(){
        val gate=TalkCaptionGate()
        assertTrue(gate.accept(1,"我",true,1))
        assertFalse(gate.accept(1,"我到",true,300))
        assertTrue(gate.accept(1,"我到了",true,601))
        assertTrue(gate.accept(1,"我到了",false,602))
        assertFalse(gate.accept(1,"我到了",false,603))
        assertFalse(gate.accept(2,"回音",false,604){true})
        gate.clear()
        assertTrue(gate.accept(1,"我到了",false,605))
    }

    @Test fun captionTurns(){
        val call=V2SimCall(1,100,muted=true)
        val ids=listOf(1,2,3)
        assertNull(call.captionAt(100,listOf(1)))
        assertNull(call.copy(captions=false).captionAt(100,ids))
        assertEquals("你有空嗎？",call.captionAt(100,ids)?.translation("zh"))
        assertEquals(2,call.captionAt(5099,ids)?.speaker)
        assertEquals(3,call.switchMode().focusOn(2).captionAt(5100,ids)?.speaker)
        assertEquals(2,call.captionAt(5100,listOf(1,2))?.speaker)
        assertEquals("謝謝！",call.captionAt(10100,ids)?.translation("zh"))
        assertEquals((2..6).toList(),(0..4).map{call.captionAt(100+it*5000L,(1..6).toList())?.speaker})
        assertEquals(call.captionMode,call.captionMode.next().next().next())
    }

    @Test fun membership(){
        val s=V2Workspace(groups=listOf(V2Group(1,"Group",owner=1,members=setOf(1,2,3),expires=0)))
            .friend(1,2,false).friend(2,1,true)
        assertEquals(listOf(2,1),s.callRoster(2,s.directRoom(1,2)))
        assertEquals(listOf(3,1,2),s.callRoster(3,1))
        assertTrue(s.callRoster(4,1).isEmpty())
        assertEquals(6,s.callRoster(1,previewRoom(1,0)).distinct().size)
        assertTrue(s.callRoster(2,previewRoom(1,0)).isEmpty())
        assertEquals("01:01",V2SimCall(1,100).elapsed(61100))
    }
}
