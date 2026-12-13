package com.example.voiceai.talkcore

import kotlin.test.*

class V2ConversationsTest {
    private val linked=V2Workspace().friend(1,2,false).friend(2,1,true)
    @Test fun directMessagesArePrivate(){
        val id=linked.directRoom(1,2)
        assertEquals(id,linked.directRoom(2,1))
        assertFails{V2Workspace().friend(1,2,false).send(1,id,"test")}
        val a=linked.send(1,id,"hello",sentAt=10)
        assertFails{a.chat(3,id)}
        assertFails{a.send(3,id,"bad")}
        assertFails{a.recall(2,id,1)}
        assertTrue(a.groups.isEmpty())
        assertEquals(1,a.conversations(2).single().unread)
        val b=V2Workspace.decode(a.readChat(2,id).send(2,id,"hi",reply=1).encode())
        assertEquals(0,b.conversations(2).single().unread)
        assertEquals(1,b.conversations(1).single().unread)
        assertEquals(10L,b.chat(2,id).first().sentAt)
        assertTrue(b.recall(1,id,1).chat(2,id).first().text.isEmpty())
        assertFails{b.send(1,previewRoom(1,2),"other",reply=1)}
    }
    @Test fun unreadAndLastMessageRespectRooms(){
        val id=linked.directRoom(1,2)
        val ws=linked.create(1,"Club",setOf(2),1,true,true).respond(2,1,2,true)
            .send(1,id,"hi").send(1,1,"group")
        assertEquals(listOf(1,id),ws.conversations(2).map{it.room})
        assertEquals(listOf(0,1),ws.readChat(2,1).conversations(2).map{it.unread})
        assertEquals(0,ws.recall(1,id,2).conversations(2).last().unread)
        assertFails{ws.chat(2,previewRoom(1,1))}
        assertTrue(ws.conversations(3).isEmpty())
    }
}
