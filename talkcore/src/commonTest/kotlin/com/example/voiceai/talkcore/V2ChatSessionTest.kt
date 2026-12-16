package com.example.voiceai.talkcore

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeout
import kotlin.test.*

class V2ChatSessionTest {
    @Test fun twoClientsReopenTranslateAndRecall()=runTest {
        var ws=V2Workspace().friend(1,2,false).friend(2,1,true)
        val room=ws.directRoom(1,2)
        fun client(id:Int)=V2ChatSession(id,room,"zh-TW",{ws=it(ws);true},{100L})
        val a=client(1)
        val b=client(2)
        try {
            val id=a.sendMessage("first","你甘有閒？")
            assertEquals(id,a.sendMessage("first","你甘有閒？"))
            assertEquals("nan-TW",ws.messages.single().language)
            ws=V2Workspace.decode(ws.encode())
            b.receive(ws)
            val row=withContext(Dispatchers.Default){
                withTimeout(5000){b.state.first{it.msgs[b.key]?.firstOrNull()?.translated!=null}.msgs.getValue(b.key).first()}
            }
            assertEquals("你甘有閒？",row.text)
            assertEquals("你有空嗎？",row.translated)
            assertFailsWith<ChatError>{b.recallMessage(id)}
            b.sendMessage("second","好",reply=id)
            a.receive(ws)
            assertEquals(id,a.state.value.msgs.getValue(a.key).last().re)
            a.recallMessage(id)
            b.receive(ws)
            val recalled=b.state.value.msgs.getValue(b.key).first()
            assertEquals("recalled",recalled.kind)
            assertNull(recalled.translated)
            assertNull(recalled.text)
            assertFailsWith<ChatError>{b.sendMessage("third","bad",reply=id)}
            assertEquals(id,a.sendMessage("first","你甘有閒？"))
            assertTrue(ws.messages.first().recalled)
        } finally {a.close();b.close()}
    }
    @Test fun archivedMessagesDoNotStartUnboundedTranslation()=runTest {
        val linked=V2Workspace().friend(1,2,false).friend(2,1,true)
        val room=linked.directRoom(1,2)
        val ws=linked.copy(messages=(1..250).map{V2Message(it,room,1,"你甘有閒？")})
        val b=V2ChatSession(2,room,"zh-TW",{false},{0L})
        try {
            b.receive(V2Workspace.decode(ws.encode()))
            val messages=withContext(Dispatchers.Default){
                withTimeout(5000){b.state.first{state->
                    state.msgs[b.key].orEmpty().count{it.translated!=null}==200
                }.msgs.getValue(b.key)}
            }
            assertEquals(250,messages.size)
            assertTrue(messages.take(50).all{it.translated==null})
            assertTrue(messages.takeLast(200).all{it.translated=="你有空嗎？"})
        } finally {b.close()}
    }

    @Test fun photoIsRoomScopedAndRecallHidesReference()=runTest{
        var ws=V2Workspace().friend(1,2,false).friend(2,1,true)
        val room=ws.directRoom(1,2)
        val chat=V2ChatSession(1,room,"zh-TW",{ws=it(ws);true},{1L})
        val id="a".repeat(32)
        try{
            assertFails{chat.attachPhoto("../invalid",null)}
            assertTrue(chat.attachPhoto(id,null))
            assertTrue(chat.attachPhoto(id,null))
            val msg=V2Workspace.decode(ws.encode()).chat(2,room).single()
            assertEquals(id,msg.imageId)
            assertFails{ws.chat(3,room)}
            assertFails{ws.recall(2,room,msg.id)}
            chat.recallMessage(msg.id)
            assertNull(ws.chat(2,room).single().imageId)
        }finally{chat.close()}
    }

    @Test fun retryAndStickerPermission()=runTest {
        var ws=V2Workspace().create(1,"Club",setOf(2),0,true,true)
        var online=false
        val chat=V2ChatSession(1,1,"zh-TW",{if(!online)false else {ws=it(ws);true}},{10L})
        try {
            val sticker=V2Sticker("set","1.png","ok")
            assertFailsWith<ChatError>{chat.sendMessage("one","hello")}
            assertTrue(ws.messages.isEmpty())
            online=true
            val seq=chat.sendMessage("one","hello")
            assertFailsWith<ChatError>{chat.sendMessage("two","",sticker,seq)}
            ws=ws.activate(1,"set")
            chat.sendMessage("two","",sticker,seq)
            assertEquals(sticker,ws.messages.last().sticker)
            assertEquals("[ok]",ws.messages.last().text)
            assertEquals("en",ws.messages.first().language)
        } finally {chat.close()}
    }
}
