package com.example.voiceai.talkcore

import kotlin.test.*

class V2WorkspaceTest {
    private val invited = V2Workspace().create(1,"Club",setOf(2,3),0,true,true)
    private val group = invited.respond(2,1,1,true).respond(3,1,1,true)
    private val base = group.launch(2,1,V2Kind.DINNER,"Lunch",42,"Park",1,1,setOf(1,2))
    @Test fun chatAcl() {
        val s=V2Sticker("draft","1.png","Smile")
        assertFails { group.send(1,1,"",s) }
        val sent=group.activate(1,"draft").send(1,1,"",s)
        val msg=sent.chat(2,1).single()
        assertEquals("[Smile]",msg.text)
        assertFails {sent.recall(2,1,msg.id)}
        assertFails {sent.remove(1,1,2).chat(2,1)}
        assertFails {sent.send(4,1,"hello")}
        assertFails {sent.recall(1,1,msg.id).send(2,1,"hello",reply=msg.id)}
        assertNull(sent.recall(1,1,msg.id).messages.first().sticker)
    }
    @Test fun camera() {
        val c=MapCamera(1,0.5,0.5).move(256.0,1024.0,-3)
        assertEquals(0.0,c.x)
        assertEquals(0.0,c.y)
        assertEquals(0,c.zoom)
        assertEquals(17,c.move(0.0,0.0,40).zoom)
    }
    @Test fun familyOnlySelf() {
        val s=group.launch(1,1,V2Kind.FAMILY,"Home",1,"",1,4,setOf(1,2))
        assertFails {s.act(3,2,false,CustomAction.Report,0)}
        assertEquals(setOf(1),s.act(1,2,false,CustomAction.Report,0).data(1,2,false,CustomModule).reports.keys)  // 只記自己，不能替別人報
        assertTrue(s.act(2,2,false,CustomAction.Report,0).data(1,2,false,CustomModule).fresh(2,10))
    }
    @Test fun suggestionBadges() {
        val pending=base.chooseSuggestion(1,1,3)
        assertEquals(7,pending.remaining(1))
        val voted=pending.chooseSuggestion(1,1,0)
        assertEquals(voted,voted.chooseSuggestion(1,1,1))
        assertEquals(2,voted.confirmations(1))
        assertEquals(7,voted.remaining(2))
        assertEquals(6,V2Workspace.decode(voted.encode()).remaining(1))
        assertFails { voted.chooseSuggestion(1,0,0) }
    }
    @Test fun invitation() {
        assertEquals(group,group.respond(2,1,10,true))
        assertFails { invited.respond(2,1,86400000,true) }
        assertFails { invited.respond(2,1,1,false).respond(2,1,2,true) }
        assertFails { invited.invite(1,1,emptySet(),1).respond(2,1,2,true) }
        assertFails { invited.respond(4,1,1,true) }
    }
    @Test fun friendship() {
        val state = group.friend(1,2,false)
        assertFalse(state.linked(1,2))
        assertFails { state.friend(1,2,true) }
        assertTrue(state.friend(2,1,true).linked(1,2))
    }
    @Test fun voteAndBoard() {
        assertFails { base.advance(2,2) }
        val confirmed = base.attend(2,2,true).vote(2,2,V2Vote.YES).advance(2,2)
        assertFails { confirmed.vote(2,2,V2Vote.NO) }
        val done = confirmed.add(2,2,"Posted",false).advance(2,2).advance(2,2)
        val event = V2Workspace.decode(done.encode()).visible(1).single()
        assertEquals(V2Phase.DONE,event.phase)
        assertEquals(listOf("Posted"),event.board)
        assertTrue(done.visible(3).isEmpty())
        assertFails { done.add(2,2,"again",false) }
    }
    @Test fun acl() {
        assertFails { base.vote(3,2,V2Vote.YES) }
        assertFails { base.add(1,2,"x",false) }
        assertFails { base.attend(4,2,true) }
        assertTrue(base.remove(1,1,2).visible(2).isEmpty())
        assertFails { base.remove(2,1,1) }
    }
    @Test fun promotion() {
        val state = base.attend(2,2,true).attend(1,2,true).attend(2,2,true)
        assertEquals(listOf(1),state.events.first().waiting)
        assertEquals(listOf(1),state.attend(2,2,false).events.first().going)
    }
    @Test fun series() {
        val state = group.launch(1,1,V2Kind.RIDE,"R",3,"",1,2,setOf(1),3)
        assertEquals(listOf(4L,10L,17L),state.reschedule(1,2,4,false).events.map { it.day })
        assertEquals(listOf(4L,11L,18L),state.reschedule(1,2,4,true).events.map { it.day })
    }
    @Test fun recovery() {
        val state = base.cancel(2,2,10)
        assertFails { state.restore(2,2,86400010) }
        assertEquals(V2Phase.OPEN,state.restore(2,2,86400009).events.first().phase)
    }
    @Test fun repeatClean() {
        val state = base.attend(1,2,true).act(2,2,false,DinnerAction.Expense(99),0).repeat(2,2,50)
        assertEquals(99,state.data(2,state.events.first().id,false,DinnerModule).expense)
        assertEquals(0,state.data(2,state.events.last().id,false,DinnerModule).expense)
        assertTrue(state.events.last().queue.isEmpty())
    }
    @Test fun isolation() {
        val state = base.act(1,2,true,DinnerAction.Expense(33),0)
        assertEquals(33,state.data(1,2,true,DinnerModule).expense)
        assertEquals(0,state.data(2,2,true,DinnerModule).expense)
        assertEquals(0,state.data(1,2,false,DinnerModule).expense)
        assertFails { state.act(1,2,false,DinnerAction.Expense(1),0) }
    }
    @Test fun reminders() {
        val s = base.remind(2,2,5,false,10)
        assertEquals(s,s.remind(2,2,14,false,10))
        assertFails { s.remind(2,2,16,true,10) }
        val skip = base.vote(1,2,V2Vote.SKIP)
        assertEquals(skip,skip.remind(2,2,5,false,10))
    }
    @Test fun suggestions() {
        val s = base.copy(permissions=mapOf(2 to setOf("board"))).propose(2,2,"B",0)
        val p = s.proposals.single()
        assertFails { s.decide(2,p,true,3600000) }
        assertFails { s.attend(1,2,true).decide(2,p,true,1) }
        assertFails { s.copy(permissions=emptyMap()).decide(2,p,true,1) }
        assertFails { s.decide(2,p,false,1).decide(2,p,true,2) }
        assertFails { s.decide(2,p,true,1).decide(2,p,true,2) }
    }
    @Test fun staleClient() {
        var raw: String? = null
        val store = V2Store({raw},{raw=it;true})
        val old = store.load()
        val saved = store.save(old,base)
        assertEquals(saved,store.load())
        assertFails { store.save(old,group) }
        assertFails { V2Workspace.decode("""{"schema":3}""") }
        assertFails { V2Store({null},{false}).save(old,base) }
    }
    @Test fun deuce() {
        assertEquals(21,V2Detail(left=20,right=20).point(true).left)
        assertEquals(1,V2Detail(left=29,right=29).point(false).rightWins)
        assertFails { V2Detail(leftWins=2).point(false) }
    }
    @Test fun golf() {
        val s = V2Detail().stroke(15,17,4).stroke(15,0,3).stroke(15,17,5)
        assertEquals(8,s.holes.getValue(15).sum())
        assertFails { s.stroke(16,1,2) }
    }
    @Test fun split() { assertEquals(listOf(34,33,33),V2Detail(expense=100).split(3)) }
    @Test fun gps() {
        val s = V2Detail(track=(1..3).map { V2Sample(it*5000L,it,20,10,8,10,20) })
        assertEquals(2,s.ascent)
        assertTrue(s.arrived(50,16000))
        assertFalse(s.arrived(50,90000))
        assertFalse(s.copy(track=s.track.take(1)).arrived(50,16000))
        assertFalse(s.copy(track=s.track.map { it.copy(accuracy=70) }).arrived(100,16000))
    }
    @Test fun safety() {
        val s = V2Detail(reports=mapOf(2 to 0L))
        assertTrue(s.fresh(2,3599999))
        assertFalse(s.fresh(2,3600000))
        assertFalse(s.fresh(1,1))
    }
}
