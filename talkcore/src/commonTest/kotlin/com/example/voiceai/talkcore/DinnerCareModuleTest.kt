package com.example.voiceai.talkcore

import kotlin.test.*

class DinnerCareModuleTest {
    private val group = V2Group(1,"G",owner = 1,members = setOf(1,2,3,4,5),expires = 0)
    private fun event(kind: V2Kind,phase: V2Phase = V2Phase.OPEN) = V2Event(7,1,host = 2,module = kind.module,title = "T",day = 0,place = "P",
        minimum = 1,limit = 10,audience = setOf(1,2,3,4),queue = listOf(2,3,4),phase = phase)
    private fun ctx(kind: V2Kind,actor: Int,now: Long = 0,solo: Boolean = false,phase: V2Phase = V2Phase.OPEN) =
        ActionContext.of(V2Workspace(groups = listOf(group),events = listOf(event(kind,phase))),7,actor,now,solo)

    @Test fun dinnerVoteDietAndPermissions() {
        val k = V2Kind.DINNER
        var d = DinnerModule.empty()
        assertFailsWith<IllegalArgumentException> { DinnerModule.apply(d,DinnerAction.Vote(setOf(0)),ctx(k,3)) }   // 還沒有候選
        assertFailsWith<IllegalArgumentException> { DinnerModule.apply(d,DinnerAction.Menu(listOf("三杯雞")),ctx(k,3)) } // 只有主辦
        assertFailsWith<IllegalArgumentException> { DinnerModule.apply(d,DinnerAction.Menu(listOf("A","A")),ctx(k,2)) }
        d = DinnerModule.apply(d,DinnerAction.Menu(listOf("三杯雞","清蒸鱸魚","蒜泥白肉"),picks = 2,until = 100),ctx(k,2))
        d = DinnerModule.apply(d,DinnerAction.Vote(setOf(0,1)),ctx(k,3))
        d = DinnerModule.apply(d,DinnerAction.Vote(setOf(0)),ctx(k,4))
        assertFailsWith<IllegalArgumentException> { DinnerModule.apply(d,DinnerAction.Vote(setOf(0,1,2)),ctx(k,1)) } // 超過可投數
        assertFailsWith<IllegalArgumentException> { DinnerModule.apply(d,DinnerAction.Vote(setOf(5)),ctx(k,1)) }
        assertFailsWith<IllegalArgumentException> { DinnerModule.apply(d,DinnerAction.Vote(setOf(2)),ctx(k,1,now = 100)) } // 截止
        assertEquals(listOf(0 to 2,1 to 1,2 to 0),d.tally())
        d = DinnerModule.apply(d,DinnerAction.Vote(emptySet()),ctx(k,4))
        assertEquals(setOf(3),d.votes.keys)
        d = DinnerModule.apply(d,DinnerAction.Diet("不吃牛"),ctx(k,3))
        d = DinnerModule.apply(d,DinnerAction.Diet("  "),ctx(k,3))
        assertEquals(emptyMap(),d.diet)
        assertFailsWith<IllegalArgumentException> { DinnerModule.apply(d,DinnerAction.Diet("x"),ctx(k,3,phase = V2Phase.DONE)) }
        // 個人資料：自己可以設候選
        assertEquals(1,DinnerModule.apply(DinnerModule.empty(),DinnerAction.Menu(listOf("A")),ctx(k,3,solo = true)).dishes.size)
    }

    @Test fun dinnerSplitBookingPhotosCards() {
        val k = V2Kind.DINNER
        val e = EventView.of(event(k))
        var d = DinnerModule.apply(DinnerModule.empty(),DinnerAction.Expense(4961),ctx(k,2))
        assertEquals(V2Detail(expense = 4961).split(3),d.split(3))                  // 分帳規則跟舊版一樣
        d = DinnerModule.apply(d,DinnerAction.Paid(3,true),ctx(k,2))
        assertFailsWith<IllegalArgumentException> { DinnerModule.apply(d,DinnerAction.Paid(9,true),ctx(k,2)) }
        assertFailsWith<IllegalArgumentException> { DinnerModule.apply(d,DinnerAction.Paid(4,true),ctx(k,4)) }
        d = DinnerModule.apply(d,DinnerAction.Book("老地方熱炒 包廂 A",8,500,1000),ctx(k,2))
        d = DinnerModule.apply(d,DinnerAction.Photo("三杯雞"),ctx(k,4,now = 9))
        assertEquals(MealPhoto(4,"三杯雞",9),d.photos.single())
        val mine = DinnerModule.cards(e,d,4).map { it.key }
        assertEquals(listOf("dinner.card.booking","dinner.card.unpaid","dinner.card.split"),mine)
        assertEquals(listOf("4961","1654","1","3"),DinnerModule.cards(e,d,3).last().args)
        assertEquals(emptyList(),DinnerModule.cards(e,d,5))
        d = DinnerModule.apply(d,DinnerAction.Menu(listOf("A","B")),ctx(k,2))
        assertEquals("dinner.card.vote_me",DinnerModule.cards(e,d,3,0).first().key)
        d = DinnerModule.apply(d,DinnerAction.Vote(setOf(1)),ctx(k,3))
        assertEquals(listOf("4961","B","1"),DinnerModule.summary(e,d).args)
        // 舊資料對照
        val legacy = V2Detail(expense = 300,menu = mapOf(3 to "素"),notes = listOf("花生過敏"),holes = mapOf(0 to List(18) { 4 }))
        val m = DinnerModule.fromLegacy(legacy)
        assertEquals(mapOf(3 to "素"),m.diet)
        assertEquals(legacy,DinnerModule.toLegacy(m,legacy))
        assertEquals(d,DinnerModule.decode(DinnerModule.encode(d),1))
    }

    @Test fun careOrdersNeedCompanionConfirmation() {
        val k = V2Kind.CARE
        var d = CareModule.empty()
        assertFailsWith<IllegalArgumentException> { CareModule.apply(d,CareAction.Escort(3,true),ctx(k,3)) }   // 只有主辦排陪診
        assertFailsWith<IllegalArgumentException> { CareModule.apply(d,CareAction.Escort(5,true),ctx(k,2)) }   // 不在受邀範圍
        d = CareModule.apply(d,CareAction.Escort(3,true),ctx(k,2))
        d = CareModule.apply(d,CareAction.Duty(4,"領藥"),ctx(k,2))
        assertFailsWith<IllegalArgumentException> { CareModule.apply(d,CareAction.AddOrder("x"),ctx(k,4)) }   // 不是主辦或陪診
        d = CareModule.apply(d,CareAction.AddOrder("血壓藥早晚各一顆"),ctx(k,3,now = 5))             // 陪診手寫＝已確認
        d = CareModule.apply(d,CareAction.AddOrder("三個月後回診",OrderSource.AI),ctx(k,3))           // AI 整理要確認
        d = CareModule.apply(d,CareAction.AddOrder("少吃鹹"),ctx(k,2))                                  // 主辦手寫要確認
        assertEquals(listOf(true,false,false),d.orders.map { it.confirmed })
        assertEquals(1,d.ordersFor(4,host = 2).size)                                                    // 其他家人只看已確認
        assertEquals(3,d.ordersFor(3,host = 2).size)
        assertFailsWith<IllegalArgumentException> { CareModule.apply(d,CareAction.ConfirmOrder(1),ctx(k,2)) } // 主辦不是陪診
        val e = EventView.of(event(k))
        assertEquals(listOf("care.card.confirm","care.card.orders"),CareModule.cards(e,d,3).map { it.key })
        assertEquals(listOf("2"),CareModule.cards(e,d,3).first().args)
        d = CareModule.apply(d,CareAction.ConfirmOrder(1),ctx(k,3))
        assertFailsWith<IllegalArgumentException> { CareModule.apply(d,CareAction.ConfirmOrder(1),ctx(k,3)) }
        assertEquals(OrderSource.AI,d.orders[1].source)
        assertEquals(3,d.orders[1].confirmedBy)
        assertEquals(listOf("care.card.duty","care.card.orders"),CareModule.cards(e,d,4).map { it.key })
        assertEquals(emptyList(),CareModule.cards(e,d,5))
    }

    @Test fun careQueueMedsAndLegacy() {
        val k = V2Kind.CARE
        var d = CareModule.apply(CareModule.empty(),CareAction.Escort(3,true),ctx(k,2))
        d = CareModule.apply(d,CareAction.Queue(28,21),ctx(k,3,now = 7))
        assertEquals(7,d.ahead)
        d = CareModule.apply(d,CareAction.AddMed("Amlodipine","5mg","早餐後"),ctx(k,3))
        d = CareModule.apply(d,CareAction.AddMed("Aspirin"),ctx(k,2))
        d = CareModule.apply(d,CareAction.RemoveMed(0),ctx(k,2))
        assertEquals(listOf("Aspirin"),d.meds.map { it.name })
        assertFailsWith<IllegalArgumentException> { CareModule.apply(d,CareAction.Queue(1,1),ctx(k,4)) }
        assertEquals(listOf("28","21","7"),CareModule.cards(EventView.of(event(k)),d,1).single().args)
        // 個人資料：陪診只能勾自己（照舊畫面規則）
        assertFailsWith<IllegalArgumentException> { CareModule.apply(CareModule.empty(),CareAction.Escort(4,true),ctx(k,3,solo = true)) }
        assertEquals(setOf(3),CareModule.apply(CareModule.empty(),CareAction.Escort(3,true),ctx(k,3,solo = true)).companions)
        val legacy = V2Detail(companions = setOf(2,3),notes = listOf("藥單照片"),expense = 9)
        assertEquals(legacy,CareModule.toLegacy(CareModule.fromLegacy(legacy),legacy))
        assertEquals(d,CareModule.decode(CareModule.encode(d),1))
        assertEquals(listOf("1","0","1"),CareModule.summary(EventView.of(event(k)),d).args)
    }

    @Test fun customReportMatchesLegacy() {
        val k = V2Kind.FAMILY
        var d = CustomModule.apply(CustomModule.empty(),CustomAction.Report,ctx(k,3,now = 1000))
        val legacy = V2Detail(reports = mapOf(3 to 1000L))
        assertEquals(CustomModule.fromLegacy(legacy),d)
        for (now in listOf(999L,1000L,3600999L,3601000L)) assertEquals(legacy.fresh(3,now),d.fresh(3,now))
        assertFailsWith<IllegalArgumentException> { CustomModule.apply(d,CustomAction.Report,ctx(k,3,phase = V2Phase.DONE)) }
        val e = EventView.of(event(k))
        assertEquals(listOf("custom.card.report_me","custom.card.reported"),CustomModule.cards(e,d,4,2000).map { it.key })
        assertEquals(listOf("1","4"),CustomModule.cards(e,d,3,2000).single().args)
        d = CustomModule.apply(d,CustomAction.Report,ctx(k,4,now = 3000))
        assertEquals(listOf("2"),CustomModule.summary(e,d).args)
    }

    @Test fun registryHasPartsForEveryTemplate() {
        assertEquals(emptyList(),ActivityModules.problems())
        val sizes = listOf(7,7,8,7,8,7,7)                                   // V2Templates 各樣本的勾選項數
        assertEquals(sizes,ActivityModules.activities.map { it.parts.size })
        assertEquals("draw",ActivityModules.activity("badminton")!!.options.last())
        assertEquals("safety_report",ActivityModules.activity("custom")!!.options[6])
        assertSame(DinnerModule,ActivityModules.activity(V2Kind.DINNER).module)
        assertSame(CareModule,ActivityModules.activity(V2Kind.CARE).module)
        assertSame(CustomModule,ActivityModules.activity(V2Kind.FAMILY).module)
    }
}
