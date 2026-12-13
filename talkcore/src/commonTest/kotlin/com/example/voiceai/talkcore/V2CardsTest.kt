package com.example.voiceai.talkcore

import kotlin.test.*

/** 今天頁與通知的活動卡片：收集、排序、去重通知、文字。 */
class V2CardsTest {
    private val now = 1_000_000L
    private val ws = V2Workspace(groups = listOf(V2Group(1,"G",owner = 1,members = setOf(1,2,3,4),expires = 0)),
        events = listOf(
            V2Event(1,1,host = 1,module = "dinner",title = "Supper",day = 5,place = "P",minimum = 1,limit = 10,
                audience = setOf(1,2,3),queue = listOf(1,2,3)),
            V2Event(2,1,host = 1,module = "care",title = "Clinic",day = 3,place = "P",minimum = 1,limit = 10,
                audience = setOf(1,2),queue = listOf(1,2)),
            V2Event(3,1,host = 1,module = "golf",title = "Links",day = 1,place = "P",minimum = 1,limit = 10,
                audience = setOf(1,2,3,4),queue = listOf(1,2))))
    private val describe: (DrawRound) -> String = { "#${it.no}" }
    private fun text(c: TodayCard) = CardText.of(c.card,{ "P$it" },{ "t$it" })!!.let { (t,a) ->
        a.foldIndexed(t) { i,s,v -> s.replace("{$i}",v) } }

    @Test fun emptyEventsGiveNoCards() {
        assertEquals(emptyList(),ws.todayCards(1,now))                                         // 沒資料的活動不顯示（抽籤 idle 也不列）
    }

    @Test fun urgentFirstThenDay() {
        val s = ws.act(1,1,false,DinnerAction.Menu(listOf("A","B","C"),2),now)
            .act(1,3,false,GolfAction.Stroke(0,0,4),now)
        val cards = s.todayCards(2,now)
        assertEquals(listOf("dinner.card.vote_me","golf.card.leader","dinner.card.vote"),cards.map { it.card.key })
        assertEquals(listOf("點餐投票還差你，可選 2 道","高爾夫領先 A1，4 桿（1 洞）","點餐投票 0／3 人已投"),cards.map(::text))
        assertEquals(emptyList(),s.todayCards(4,now).filter { it.event == 1 })                 // 沒受邀看不到
    }

    @Test fun doneAndCancelledEventsHidden() {
        val s = ws.act(1,1,false,DinnerAction.Menu(listOf("A")),now)
        val done = s.copy(events = s.events.map { it.copy(phase = V2Phase.DONE) })
        val cancelled = s.copy(events = s.events.map { it.copy(phase = V2Phase.CANCELLED) })
        assertTrue(s.todayCards(2,now).isNotEmpty())
        assertEquals(emptyList(),done.todayCards(2,now))
        assertEquals(emptyList(),cancelled.todayCards(2,now))
    }

    @Test fun alertsOnceUntilHandledThenAgain() {
        var s = ws.act(1,1,false,DinnerAction.Menu(listOf("A","B")),now)
        val (first,sent) = s.alerts(2,now,emptySet())
        assertEquals(listOf("1:dinner:dinner.card.vote_me"),first.map { it.alertId })
        assertEquals(emptyList(),s.alerts(2,now,sent).first)                                   // 同一張不重發
        s = s.act(2,1,false,DinnerAction.Vote(setOf(0)),now)
        val (none,cleared) = s.alerts(2,now,sent)
        assertEquals(emptyList(),none)
        assertEquals(emptySet(),cleared)                                                        // 投完就從記錄拿掉
        s = s.act(1,2,false,CareAction.Escort(2,true),now).act(1,2,false,CareAction.AddOrder("Rest"),now)
        assertEquals(listOf("有 1 筆醫囑等你確認"),s.alerts(2,now,cleared).first.map(::text))
    }

    @Test fun drawYourTurnAlertsEachRound() {
        var s = ws.draw(1,1,DrawAction.Ladder(listOf(1,2,3),listOf("買單","",""),11L),now,describe)
        var (a,sent) = s.alerts(2,now,emptySet())
        assertEquals(listOf("輪到你爬梯子"),a.map(::text))
        assertTrue(s.todayCards(2,now).any { it.card.key == "draw.card.waiting" })
        s = s.draw(1,1,DrawAction.Pick(0),now,describe).draw(2,1,DrawAction.Pick(1),now,describe)
            .draw(3,1,DrawAction.Pick(2),now,describe).draw(1,1,DrawAction.Reveal,now,describe)
        s.alerts(2,now,sent).let { (x,y) -> assertEquals(emptyList(),x); sent = y }
        val result = s.todayCards(2,now).single { it.card.key == "draw.card.result" }
        assertTrue(text(result).startsWith("爬梯子第 1 次結果：P1 → "),text(result))
        s = s.draw(1,1,DrawAction.Dice(listOf(1,2),1,false,5L),now,describe)
        assertEquals(listOf("輪到你擲骰子"),s.alerts(2,now,sent).first.map(::text))           // 下一輪再通知
    }

    @Test fun safetyGroupCardsOnlyWithData() {
        assertEquals(emptyList(),ws.todayCards(2,now).filter { it.event == null })             // 沒有平安資料就不列
        val inv = ws.updateSafety(1,2,SafetyAction.Invite(setOf(1)),now)                          // 2 邀請 1：2 的平安分享給 1
        assertEquals(listOf("P2 邀請你當家人，要不要分享平安","你還沒回報平安","P2 還沒回報平安"),inv.todayCards(1,now).filter { it.event == null }.map(::text))
        assertEquals(listOf("你還沒回報平安"),inv.todayCards(2,now).filter { it.event == null }.map(::text))   // 邀請不等於分享
        val s = inv.updateSafety(1,1,SafetyAction.Accept(2),now)                                  // 1 同意，預設只分享平安
        assertEquals(listOf("你還沒回報平安","P2 還沒回報平安"),s.todayCards(1,now).filter { it.event == null }.map(::text))
        assertEquals(listOf("你還沒回報平安","P1 還沒回報平安"),s.todayCards(2,now).filter { it.event == null }.map(::text))
        val r = s.updateSafety(1,2,SafetyAction.SetShare(1,emptySet()),now).updateSafety(1,1,SafetyAction.Report,now)
        val cards = r.todayCards(2,now).filter { it.event == null }
        assertEquals(listOf("你還沒回報平安","P1 已回報平安：t$now"),cards.map(::text))
        assertEquals("G",cards[0].title)
        assertEquals("g1:safety:safety.card.report",cards[1].alertId)
        assertEquals(emptyList(),r.alerts(2,now,emptySet()).first)                                // 平安卡不是急件，不發通知
        assertEquals(emptyList(),r.todayCards(4,now).filter { it.event == null }.filter { it.card.key != "safety.card.self" })
        val left = r.copy(groups = r.groups.map { it.copy(members = it.members - 2) })
        assertEquals(emptyList(),left.todayCards(2,now).filter { it.event == null })              // 離開群組就不顯示
    }

    @Test fun everyTemplateIsListedAndKnown() {
        val samples = listOf(
            ModuleCard("draw","draw.card.your_turn",listOf("dice")),
            ModuleCard("draw","draw.card.waiting",listOf("ladder","1","3","5")),
            ModuleCard("draw","draw.card.result",listOf("dice","2","3,1")),
            ModuleCard("badminton","badminton.card.score",listOf("3","5","0","1","A")),
            ModuleCard("badminton","badminton.card.final",listOf("2","1")),
            ModuleCard("hike","track.card.arrived",listOf("hike")),
            ModuleCard("ride","track.card.reading",listOf("ride","100","20","50")),
            ModuleCard("care","care.card.duty",listOf("Drive")),
            ModuleCard("care","care.card.queue",listOf("12","9","3")),
            ModuleCard("care","care.card.orders",listOf("2")),
            ModuleCard("custom","custom.card.report_me"),
            ModuleCard("custom","custom.card.reported",listOf("1","3")),
            ModuleCard("dinner","dinner.card.vote",listOf("1","3","9")),
            ModuleCard("dinner","dinner.card.booking",listOf("Inn","6","9")),
            ModuleCard("dinner","dinner.card.unpaid",listOf("300")),
            ModuleCard("dinner","dinner.card.split",listOf("900","300","1","3")),
            ModuleCard("safety","safety.card.self",listOf("")),
            ModuleCard("safety","safety.card.self",listOf("9")),
            ModuleCard("safety","safety.card.report",listOf("2","9")),
            ModuleCard("safety","safety.card.missing",listOf("2")),
            ModuleCard("safety","safety.card.invite",listOf("2")))
        for (c in samples) {
            val (t,a) = assertNotNull(CardText.of(c,{ "P$it" },{ "t$it" }),c.key)
            assertTrue(t in CardText.templates,t)
            assertEquals(Regex("\\{\\d}").findAll(t).count(),a.size,t)                        // 參數數量對得上
        }
        assertEquals("擲骰子第 2 次順序：P3 > P1",CardText.of(samples[2],{ "P$it" },{ "" })!!.let { (t,a) -> t.replace("{0}",a[0]).replace("{1}",a[1]) })
        assertNull(CardText.of(ModuleCard("draw","draw.card.idle"),{ "" },{ "" }))
    }
}
