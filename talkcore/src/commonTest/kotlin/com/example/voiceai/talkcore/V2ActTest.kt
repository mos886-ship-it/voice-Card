package com.example.voiceai.talkcore

import kotlin.test.*

/**
 * 活動頁每個動作經 `V2Workspace.act` 寫進模組資料（schema 2）。
 * C4 時這裡逐動作比對過新舊寫法相同（1968fbe）；C5 拿掉舊寫法後，改成鎖住結果與權限。
 */
class V2ActTest {
    private val now = 1_000_000L
    private fun ws(kind: V2Kind) = V2Workspace(groups = listOf(V2Group(1,"G",owner = 1,members = setOf(1,2,3),expires = 0)),
        events = listOf(V2Event(1,1,host = 1,module = kind.module,title = "T",day = 0,place = "P",minimum = 1,limit = 8,
            audience = setOf(1,2,3),queue = listOf(1,2))))
    private fun rejected(block: () -> Unit) = assertFailsWith<IllegalArgumentException> { block() }

    @Test fun golfStrokeGroupAndSolo() {
        val s = ws(V2Kind.GOLF)
        val g = s.act(1,1,false,GolfAction.Stroke(3,5,4),now)
        assertEquals(4,g.data(2,1,false,GolfModule).holes[3]!![5])
        assertEquals(1,g.events[0].version)
        val p = s.act(2,1,true,GolfAction.Stroke(0,0,7),now)
        assertEquals(7,p.data(2,1,true,GolfModule).holes[0]!![0])
        assertEquals(GolfDetail(),p.data(1,1,true,GolfModule))                                // 個人資料各自分開
        assertEquals(0,p.events[0].version)                                                   // 個人資料不升活動版本
        rejected { s.act(2,1,false,GolfAction.Stroke(0,0,4),now) }                            // 群組資料只有主辦
    }

    @Test fun badmintonPointsAndDoubles() {
        var s = ws(V2Kind.BADMINTON).act(1,1,false,BadmintonAction.Doubles(true),now)
        repeat(25) { i -> s = s.act(1,1,false,BadmintonAction.Point(i < 21 || i % 2 == 0),now) }
        val d = s.data(1,1,false,BadmintonModule)
        val legacy = (0 until 25).fold(V2Detail(doubles = true)) { x,i -> x.point(i < 21 || i % 2 == 0) }
        assertEquals(BadmintonModule.fromLegacy(legacy),d)                                     // 跟舊規則同結果
        assertEquals(1,d.games.size)
        rejected { s.act(1,1,false,BadmintonAction.Doubles(false),now) }                       // 開打後不能改單雙打
    }

    @Test fun trackAddHikeAndRide() {
        for (kind in listOf(V2Kind.HIKE,V2Kind.RIDE)) {
            val sample = V2Sample(now,103,120,8,4,40,55)
            val s = ws(kind).act(1,1,false,TrackAction.Add(sample),now).act(3,1,true,TrackAction.Add(sample),now)
            val m = ActivityModules.activity(kind).module as TrackModule
            assertEquals(listOf(sample),s.data(1,1,false,m).track)
            assertEquals(listOf(sample),s.data(3,1,true,m).track)
        }
    }

    @Test fun customReportAnyInviteeNotAfterDone() {
        val s = ws(V2Kind.FAMILY).act(2,1,false,CustomAction.Report,now)
        assertTrue(s.data(1,1,false,CustomModule).fresh(2,now))
        val done = s.copy(events = s.events.map { it.copy(phase = V2Phase.DONE) })
        rejected { done.act(2,1,false,CustomAction.Report,now) }
    }

    @Test fun dinnerDietExpenseNotes() {
        val s = ws(V2Kind.DINNER).act(2,1,false,DinnerAction.Diet("No nuts"),now).act(1,1,false,DinnerAction.Expense(1200),now)
            .act(1,1,false,DinnerAction.Note("Window"),now).act(2,1,true,DinnerAction.Diet("Tea"),now)
        val d = s.data(3,1,false,DinnerModule)
        assertEquals(mapOf(2 to "No nuts"),d.diet)
        assertEquals(1200,d.expense)
        assertEquals(listOf("Window"),d.notes)
        assertEquals(mapOf(2 to "Tea"),s.data(2,1,true,DinnerModule).diet)
        rejected { s.act(2,1,false,DinnerAction.Expense(1),now) }
        rejected { s.act(2,1,false,DinnerAction.Note("x"),now) }
    }

    @Test fun dinnerNewFeaturesNowSaved() {
        // schema 1 存不下的新功能（訂位、點餐投票），C5 起存得住，存檔往返不掉
        val s = ws(V2Kind.DINNER).act(1,1,false,DinnerAction.Book("老地方",8,now+60_000,500),now)
            .act(1,1,false,DinnerAction.Menu(listOf("A","B","C"),2,now+60_000),now).act(2,1,false,DinnerAction.Vote(setOf(0,2)),now)
        val back = V2Workspace.decode(s.encode())
        assertEquals(s,back)
        assertEquals("老地方",back.data(1,1,false,DinnerModule).booking!!.place)
        assertEquals(mapOf(2 to setOf(0,2)),back.data(1,1,false,DinnerModule).votes)
    }

    @Test fun careEscortAndNotes() {
        val s = ws(V2Kind.CARE).act(1,1,false,CareAction.Escort(2,true),now).act(3,1,true,CareAction.Escort(3,true),now)
            .act(1,1,false,CareAction.Note("Rx"),now)
        assertEquals(setOf(2),s.data(1,1,false,CareModule).companions)
        assertEquals(setOf(3),s.data(3,1,true,CareModule).companions)
        assertEquals(listOf("Rx"),s.data(1,1,false,CareModule).notes)
        rejected { s.act(3,1,true,CareAction.Escort(2,true),now) }                             // 個人資料只能勾自己
    }

    @Test fun wrongModuleCancelledAndNoOp() {
        val s = ws(V2Kind.GOLF)
        rejected { s.act(1,1,false,BadmintonAction.Point(true),now) }
        rejected { s.data(1,1,false,DinnerModule) }
        val cancelled = s.copy(events = s.events.map { it.copy(phase = V2Phase.CANCELLED) })
        rejected { cancelled.act(1,1,true,GolfAction.Stroke(0,0,4),now) }
        val once = s.act(1,1,false,GolfAction.Stroke(0,0,4),now)
        assertSame(once,once.act(1,1,false,GolfAction.Stroke(0,0,4),now))                     // 沒變就不升版本
        assertEquals(TrackDetail(),ws(V2Kind.HIKE).data(1,1,true,HikeModule))
    }
}
