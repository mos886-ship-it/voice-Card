package com.example.voiceai.talkcore

import kotlin.test.*

class ActivityModulesTest {
    private val group = V2Group(1,"G",owner = 1,members = setOf(1,2,3,4,5),expires = 0,anyoneHosts = false)
    private val event = V2Event(10,1,host = 2,module = "dinner",title = "Lunch",day = 0,place = "Park",
        minimum = 1,limit = 10,audience = setOf(1,2,3,4),queue = listOf(2,3,4))
    private val ws = V2Workspace(groups = listOf(group),events = listOf(event))

    @Test fun registryIsConsistent() {
        assertEquals(emptyList(),ActivityModules.problems())
        assertEquals(listOf("dinner","hike","ride","badminton","golf","custom","care","draw"),ActivityModules.all.map { it.id })
        assertEquals(listOf("safety","draw"),ActivityModules.groupFeatures.map { it.id })
        assertSame(SafetyModule,ActivityModules.groupById("safety"))
        assertNull(ActivityModules.byId("safety"))
        assertNull(ActivityModules.activity("family"))                               // family 不再是活動代號
        assertSame(DrawModule,ActivityModules.byId("draw"))
        assertNull(ActivityModules.byId("chess"))
        assertEquals(listOf("draw","safety"),ActivityModules.missingScreens(ActivityModules.activities.map { it.module.id }.toSet()))
        assertEquals(emptyList(),ActivityModules.missingScreens(ActivityModules.ids.toSet()))
    }

    /** 樣本順序必須跟舊草稿的 sample 序號一樣（舊版 V2LaunchDraft.kind() 的對照），否則舊草稿會指錯活動。 */
    @Test fun samplesMatchLegacyDraftOrder() {
        val old = listOf("DINNER","HIKE","RIDE","BADMINTON","GOLF","FAMILY","CARE")
        for (i in 0..6) {
            assertEquals(old[i],ActivityModules.forSample(i).legacyKind)
            assertEquals(i,ActivityModules.sampleOf(ActivityModules.byLegacyKind(old[i])!!.module.id))
            assertEquals(i,V2LaunchDraft.of(i,emptyList(),0,0).sample)
        }
        assertNull(ActivityModules.byLegacyKind("CHESS"))
        assertEquals(16,ActivityModules.activity("golf")!!.module.maxParticipants)
        assertEquals("custom",ActivityModules.forSample(5).module.id)                // 第 6 張＝自訂活動（舊種類名稱 FAMILY）
    }

    /** 規格 V2_LADDER_DICE 第 2 節：哪些活動掛抽籤、哪個預設開。 */
    @Test fun drawAttachedPerSpec() {
        val slots = ActivityModules.activities.associate { a -> a.module.id to a.features.singleOrNull { it.module == "draw" } }
        assertEquals(setOf("dinner","hike","ride","badminton","golf","custom","care"),slots.filterValues { it != null }.keys)   // W7：七種都有
        assertEquals(listOf("badminton"),slots.filterValues { it?.defaultOn == true }.keys.toList())
    }

    @Test fun gateRejectsOutsidersRemovedAndCancelled() {
        assertEquals(setOf(1,2,3,4),ActionContext.of(ws,10,3,0).scope)
        assertFailsWith<IllegalArgumentException> { ActionContext.of(ws,10,5,0) }      // 群組成員但沒受邀
        assertFailsWith<IllegalArgumentException> { ActionContext.of(ws,10,9,0) }      // 不是成員
        assertFailsWith<IllegalArgumentException> { ActionContext.of(ws,99,1,0) }
        val removed = ws.copy(groups = listOf(group.copy(members = group.members - 4)))
        assertFailsWith<IllegalArgumentException> { ActionContext.of(removed,10,4,0) }
        assertEquals(setOf(1,2,3),ActionContext.of(removed,10,1,0).scope)             // 移出的人不在範圍
        val cancelled = ws.copy(events = listOf(event.copy(phase = V2Phase.CANCELLED)))
        assertFailsWith<IllegalArgumentException> { ActionContext.of(cancelled,10,2,0) }
    }

    @Test fun drawThroughModuleContract() {
        val m = DrawModule
        fun ctx(actor: Int,now: Long = 0) = ActionContext.of(ws,10,actor,now)
        var d = m.empty()
        val e = EventView.of(event)
        assertEquals(listOf("draw.card.idle"),m.cards(e,d,3).map { it.key })
        assertEquals(emptyList(),m.cards(e,d,5))                                         // 沒受邀看不到
        // 發起資格：主辦 2、群組管理者 1 可以；群組沒開「任何人都能發起」時一般出席成員 3 不行
        assertFailsWith<IllegalArgumentException> { m.apply(d,DrawAction.Dice(listOf(2,3),1,true,1L),ctx(3)) }
        d = m.apply(d,DrawAction.Ladder(listOf(2,3,4),listOf("買單","","點菜"),9L),ctx(1))
        assertEquals(listOf("draw.card.your_turn","draw.card.waiting"),m.cards(e,d,2).map { it.key })
        assertEquals(listOf("ladder","0","3"),m.cards(e,d,1)[0].args.take(3))
        d = m.apply(d,DrawAction.Pick(0),ctx(2))
        d = m.apply(d,DrawAction.Pick(2),ctx(3))
        d = m.apply(d,DrawAction.Pick(1),ctx(4))
        d = m.apply(d,DrawAction.Reveal,ctx(4))
        val card = m.cards(e,d,1).single()
        assertEquals("draw.card.result",card.key)
        assertEquals(listOf("ladder","1"),card.args.take(2))
        val pairs = card.args[2].split(",")
        assertEquals(listOf("2","3","4"),pairs.map { it.substringBefore(":") })
        assertEquals(setOf("買單","","點菜"),pairs.map { it.substringAfter(":") }.toSet())
        // 存檔往返
        val stored = StoredModule.of(m,d)
        assertEquals("draw",stored.module)
        assertEquals(d,m.decode(stored.detail,stored.version))
        assertFailsWith<IllegalArgumentException> { m.decode(stored.detail,2) }          // 未來版本拒絕
        val s = m.summary(e,d)
        assertEquals(listOf("1"),s.args)
        assertEquals(setOf(2,3,4),s.people)
    }

    @Test fun everyModuleRejectsForeignActions() {
        val c = ActionContext.of(ws,10,1,0)
        val other = object : ModuleAction {}
        assertFailsWith<IllegalArgumentException> { DrawModule.apply(DrawModule.empty(),other,c) }
        for (a in ActivityModules.activities) {
            @Suppress("UNCHECKED_CAST") val m = a.module as ActivityModule<Any?>
            assertFailsWith<IllegalArgumentException> { m.apply(m.empty(),other,c) }
        }
        assertFailsWith<IllegalArgumentException> { GolfModule.apply(GolfModule.empty(),other,c) }
    }

    @Test fun diceRollsGoThroughContract() {
        val anyone = ws.copy(groups = listOf(group.copy(anyoneHosts = true)))
        fun ctx(actor: Int,now: Long = 0) = ActionContext.of(anyone,10,actor,now)
        var d = DrawModule.apply(DrawModule.empty(),DrawAction.Dice(listOf(3,4),1,true,3L,minutes = 1),ctx(3))
        d = DrawModule.apply(d,DrawAction.Roll,ctx(3))
        assertFailsWith<IllegalArgumentException> { DrawModule.apply(d,DrawAction.Settle(4,true),ctx(3,59_999)) }
        d = DrawModule.apply(d,DrawAction.Settle(4,false),ctx(3,60_000))
        assertEquals(listOf(3),d.rounds.single().result)
        assertEquals(listOf("dice","1","3"),DrawModule.cards(EventView.of(event),d,1).single().args)
    }

    @Test fun groupGateAndSafety() {
        assertEquals(setOf(1,2,3,4,5),GroupContext.of(ws,1,5,0).scope)                // 群組成員，不必受邀活動
        assertFailsWith<IllegalArgumentException> { GroupContext.of(ws,1,9,0) }
        assertFailsWith<IllegalArgumentException> { GroupContext.of(ws,2,1,0) }
        val m = SafetyModule
        fun ctx(actor: Int,now: Long = 0,w: V2Workspace = ws) = GroupContext.of(w,1,actor,now)
        var d = m.empty()
        assertFailsWith<IllegalArgumentException> { m.apply(d,SafetyAction.Invite(setOf(3)),ctx(3)) }   // 不能邀自己
        assertFailsWith<IllegalArgumentException> { m.apply(d,SafetyAction.Invite(setOf(9)),ctx(3)) }   // 不是成員
        assertFailsWith<IllegalArgumentException> { m.apply(d,DrawAction.Roll,ctx(3)) }                  // 別的模組的動作
        // 3 邀請 1、2；4 邀請 1。都同意（預設只分享平安）
        d = m.apply(d,SafetyAction.Invite(setOf(1,2)),ctx(3))
        d = m.apply(d,SafetyAction.Invite(setOf(1)),ctx(4))
        d = m.apply(d,SafetyAction.Accept(3),ctx(1))
        d = m.apply(d,SafetyAction.Accept(3),ctx(2))
        d = m.apply(d,SafetyAction.Accept(4),ctx(1))
        val g = GroupView.of(group)
        assertEquals(listOf("safety.card.missing","safety.card.self"),m.cards(g,d,2).map { it.key })
        d = m.apply(d,SafetyAction.Report,ctx(3,500))
        assertEquals(listOf("3","500"),m.cards(g,d,2)[0].args)
        assertEquals(listOf(3,4),m.watching(g,d,1))
        assertEquals(emptyList(),m.watching(g,d,5))                                    // 沒有分享給他的人看不到
        assertEquals(emptyList(),m.cards(g,d,9))
        // 被移出群組：他的回報不再顯示，他也看不到
        val gone = GroupView.of(group.copy(members = group.members - 3))
        assertEquals(listOf(4),m.watching(gone,d,1))
        assertEquals(emptyList(),m.cards(gone,d,3))
        // 撤回分享、存檔往返
        d = m.apply(d,SafetyAction.SetShare(1,emptySet()),ctx(4))
        assertEquals(listOf(3),m.watching(g,d,1))
        val stored = StoredModule.of(m,d)
        assertEquals("safety",stored.module)
        assertEquals(2,stored.version)
        assertEquals(d,m.decode(stored.detail,stored.version))
        assertFailsWith<IllegalArgumentException> { m.decode(stored.detail,3) }
        assertEquals(setOf(Capability.LOCATION),m.needs)
    }
}
