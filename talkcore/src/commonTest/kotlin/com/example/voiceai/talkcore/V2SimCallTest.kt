package com.example.voiceai.talkcore

import kotlin.test.*

class V2SimCallTest{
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
