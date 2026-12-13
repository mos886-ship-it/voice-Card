package com.example.voiceai.talkcore

import kotlin.test.*

class GolfModuleTest {
    private val group = V2Group(1,"G",owner = 1,members = setOf(1,2,3),expires = 0)
    private val event = V2Event(7,1,host = 2,module = V2Kind.GOLF.module,title = "月例賽",day = 0,place = "青山",
        minimum = 1,limit = 16,audience = setOf(1,2,3),queue = listOf(1,2,3))
    private val ws = V2Workspace(groups = listOf(group),events = listOf(event))
    private fun ctx(actor: Int,solo: Boolean = false,w: V2Workspace = ws) = ActionContext.of(w,7,actor,0,solo)

    /** 規則必須跟 V2Detail.stroke 一模一樣（不改玩法）。 */
    @Test fun strokeMatchesLegacyRule() {
        var d = GolfModule.empty()
        var legacy = V2Detail()
        for ((p,h,n) in listOf(Triple(0,0,4),Triple(0,1,5),Triple(5,0,3),Triple(0,0,6),Triple(15,17,99))) {
            d = GolfModule.apply(d,GolfAction.Stroke(p,h,n),ctx(2))
            legacy = legacy.stroke(p,h,n)
        }
        assertEquals(legacy.holes,d.holes)
        assertEquals(GolfModule.fromLegacy(legacy),d)
        for (bad in listOf(GolfAction.Stroke(16,0,4),GolfAction.Stroke(0,18,4),GolfAction.Stroke(0,0,0),GolfAction.Stroke(0,0,100))) {
            assertFailsWith<IllegalArgumentException> { GolfModule.apply(d,bad,ctx(2)) }
            assertFailsWith<IllegalArgumentException> { legacy.stroke(bad.player,bad.hole,bad.strokes) }
        }
    }

    @Test fun onlyHostEditsGroupDataButAnyoneEditsSolo() {
        val s = GolfAction.Stroke(0,0,4)
        assertFailsWith<IllegalArgumentException> { GolfModule.apply(GolfModule.empty(),s,ctx(3)) }
        assertEquals(4,GolfModule.apply(GolfModule.empty(),s,ctx(3,solo = true)).total(0))
        val done = ws.copy(events = listOf(event.copy(phase = V2Phase.DONE)))
        assertFailsWith<IllegalArgumentException> { GolfModule.apply(GolfModule.empty(),s,ctx(2,w = done)) }
        assertFailsWith<IllegalArgumentException> { GolfModule.apply(GolfModule.empty(),s,ctx(3,solo = true,w = done)) }
    }

    @Test fun leadersCardsAndSummary() {
        var d = GolfModule.empty()
        val e = EventView.of(event)
        assertEquals(emptyList(),GolfModule.cards(e,d,1))
        d = GolfModule.apply(d,GolfAction.Stroke(4,0,5),ctx(2))
        d = GolfModule.apply(d,GolfAction.Stroke(1,0,4),ctx(2))
        d = GolfModule.apply(d,GolfAction.Stroke(1,1,6),ctx(2))
        d = GolfModule.apply(d,GolfAction.Stroke(2,0,5),ctx(2))
        assertEquals(listOf(2,4,1),d.leaders())                 // 5、5、10；同桿依位置
        assertEquals(2,d.played(1))
        assertEquals(listOf("2","5","1"),GolfModule.cards(e,d,3).single().args)
        assertEquals(emptyList(),GolfModule.cards(e,d,9))
        assertEquals(listOf("3","2","5"),GolfModule.summary(e,d).args)
    }

    @Test fun legacyBridgeAndStorage() {
        val base = V2Detail(left = 3,expense = 900,holes = mapOf(0 to List(18) { 4 }))
        val d = GolfModule.fromLegacy(base)
        val next = GolfModule.apply(d,GolfAction.Stroke(0,0,3),ctx(2))
        val back = GolfModule.toLegacy(next,base)
        assertEquals(3,back.left)                                // 別的活動欄位不動
        assertEquals(900,back.expense)
        assertEquals(3,back.holes.getValue(0)[0])
        val stored = StoredModule.of(GolfModule,next)
        assertEquals("golf",stored.module)
        assertEquals(next,GolfModule.decode(stored.detail,1))
        assertFailsWith<IllegalArgumentException> { GolfModule.decode(stored.detail,2) }
        assertSame(GolfModule,ActivityModules.activity("golf")!!.module)
        assertEquals(V2Kind.GOLF,ActivityModules.activity("golf")!!.kind)
    }
}
