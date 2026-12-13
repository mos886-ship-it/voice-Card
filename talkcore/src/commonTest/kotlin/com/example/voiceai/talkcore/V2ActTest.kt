package com.example.voiceai.talkcore

import kotlin.test.*

/** C4：活動頁改走 `V2Workspace.act`（經模組）後，每個畫面動作的存檔結果與舊寫法完全相同。 */
class V2ActTest {
    private val now = 1_000_000L
    private fun ws(kind: V2Kind) = V2Workspace(groups = listOf(V2Group(1,"G",owner = 1,members = setOf(1,2,3),expires = 0)),
        events = listOf(V2Event(1,1,host = 1,kind = kind,title = "T",day = 0,place = "P",minimum = 1,limit = 8,
            audience = setOf(1,2,3),queue = listOf(1,2))))
    private fun same(old: V2Workspace,new: V2Workspace) = assertEquals(old.encode(),new.encode())
    private fun rejected(block: () -> Unit) = assertFailsWith<IllegalArgumentException> { block() }

    @Test fun golfStrokeSameForGroupAndSolo() {
        val s = ws(V2Kind.GOLF)
        same(s.updateDetail(1,1,false,s.detail(1,1,false).stroke(3,5,4)),s.act(1,1,false,GolfAction.Stroke(3,5,4),now))
        same(s.updateDetail(2,1,true,s.detail(2,1,true).stroke(0,0,7)),s.act(2,1,true,GolfAction.Stroke(0,0,7),now))
        rejected { s.updateDetail(2,1,false,s.detail(2,1,false).stroke(0,0,4)) }
        rejected { s.act(2,1,false,GolfAction.Stroke(0,0,4),now) }                         // 群組資料只有主辦
    }

    @Test fun badmintonPointsAndDoublesSame() {
        var old = ws(V2Kind.BADMINTON); var new = old
        old = old.updateDetail(1,1,false,old.detail(1,1,false).copy(doubles = true)); new = new.act(1,1,false,BadmintonAction.Doubles(true),now)
        repeat(25) { i -> val a = i < 21 || i % 2 == 0
            old = old.updateDetail(1,1,false,old.detail(1,1,false).point(a)); new = new.act(1,1,false,BadmintonAction.Point(a),now) }
        same(old,new)
        assertEquals(1,new.events[0].detail.games.size)
    }

    @Test fun trackAddSameForHikeAndRide() {
        for (kind in listOf(V2Kind.HIKE,V2Kind.RIDE)) {
            val s = ws(kind)
            val sample = V2Sample(now,103,120,8,4,40,55)
            same(s.updateDetail(1,1,false,s.detail(1,1,false).copy(track = listOf(sample))),s.act(1,1,false,TrackAction.Add(sample),now))
            same(s.updateDetail(3,1,true,s.detail(3,1,true).copy(track = listOf(sample))),s.act(3,1,true,TrackAction.Add(sample),now))
        }
    }

    @Test fun customReportSameAndAnyInviteeMay() {
        val s = ws(V2Kind.FAMILY)
        same(s.report(2,1,now),s.act(2,1,false,CustomAction.Report,now))
        val done = s.copy(events = s.events.map { it.copy(phase = V2Phase.DONE) })
        rejected { done.report(2,1,now) }
        rejected { done.act(2,1,false,CustomAction.Report,now) }
    }

    @Test fun dinnerMenuExpenseNotesSame() {
        val s = ws(V2Kind.DINNER)
        same(s.menu(2,1,"No nuts"),s.act(2,1,false,DinnerAction.Diet("No nuts"),now))                    // 受邀者分享偏好
        same(s.updateDetail(2,1,true,s.detail(2,1,true).copy(menu = mapOf(2 to "Tea"))),s.act(2,1,true,DinnerAction.Diet("Tea"),now))
        same(s.updateDetail(1,1,false,s.detail(1,1,false).copy(expense = 1200)),s.act(1,1,false,DinnerAction.Expense(1200),now))
        same(s.updateDetail(1,1,false,s.detail(1,1,false).copy(notes = listOf("Window"))),s.act(1,1,false,DinnerAction.Note("Window"),now))
        rejected { s.act(2,1,false,DinnerAction.Expense(1),now) }
        rejected { s.act(2,1,false,DinnerAction.Note("x"),now) }
    }

    @Test fun careEscortAndNotesSame() {
        val s = ws(V2Kind.CARE)
        same(s.updateDetail(1,1,false,s.detail(1,1,false).copy(companions = setOf(2))),s.act(1,1,false,CareAction.Escort(2,true),now))
        same(s.updateDetail(3,1,true,s.detail(3,1,true).copy(companions = setOf(3))),s.act(3,1,true,CareAction.Escort(3,true),now))
        rejected { s.act(3,1,true,CareAction.Escort(2,true),now) }                         // 個人資料只能勾自己
        same(s.updateDetail(1,1,false,s.detail(1,1,false).copy(notes = listOf("Rx"))),s.act(1,1,false,CareAction.Note("Rx"),now))
    }

    @Test fun wrongModuleActionAndCancelledRejected() {
        val s = ws(V2Kind.GOLF)
        rejected { s.act(1,1,false,BadmintonAction.Point(true),now) }
        val cancelled = s.copy(events = s.events.map { it.copy(phase = V2Phase.CANCELLED) })
        rejected { cancelled.act(1,1,true,GolfAction.Stroke(0,0,4),now) }
        val once = s.act(1,1,false,GolfAction.Stroke(0,0,4),now)
        assertSame(once,once.act(1,1,false,GolfAction.Stroke(0,0,4),now))                  // 沒變就不升版本
    }

    @Test fun dataReadsThroughModule() {
        val s = ws(V2Kind.DINNER).act(2,1,false,DinnerAction.Diet("No nuts"),now).act(1,1,false,DinnerAction.Expense(900),now)
        val d = s.data(1,1,false,DinnerModule)
        assertEquals(mapOf(2 to "No nuts"),d.diet)
        assertEquals(s.detail(1,1,false).split(3),d.split(3))
        rejected { s.data(1,1,false,GolfModule) }                                            // 不是這個活動的模組
        assertEquals(TrackDetail(),ws(V2Kind.HIKE).data(1,1,true,HikeModule))
    }
}
