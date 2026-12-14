package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocationShareTest {
    @Test fun distanceAndEtaByHowYouTravel() {
        assertEquals(0.0, LocationShare.distanceKm(25.0, 121.0, 25.0, 121.0))
        assertEquals("1.1", LocationShare.kmText(LocationShare.distanceKm(25.0, 121.0, 25.01, 121.0)))   // 緯度 0.01 度約 1.1 公里
        assertEquals(1, LocationShare.etaMinutes(0.01, "走路"))
        assertEquals(15, LocationShare.etaMinutes(1.0, "走路"))
        assertEquals(10, LocationShare.etaMinutes(3.0, "騎車中"))
        assertEquals(6, LocationShare.etaMinutes(1.9, "搭公車中"))
        assertEquals(60, LocationShare.etaMinutes(21.0, ""))
        assertEquals("geo:0,0?q=25.0,121.0(停車場)", LocationShare.navUri(SharePlace("停車場", 25.0, 121.0)))
    }

    /** 有集合點：你最前，其他人照幾分到；你停止共享就沒有抵達時間、排在你那列但不算。 */
    @Test fun rowsToMeetingPoint() {
        val rows = LocationShare.rows(V2Car.shareMembers("Dylan"), V2Car.meet)
        assertEquals(listOf("me", "azhe", "mom"), rows.map { it.member.id })
        assertEquals(listOf(12, 6, 18), rows.map { it.eta })
        assertEquals(listOf("4.2", "1.8", "5.6"), rows.map { it.kmText })
        assertEquals(listOf("阿哲" to 6, "你" to 12, "媽媽" to 18), LocationShare.whoIsClose(rows))
        val off = LocationShare.rows(V2Car.shareMembers("Dylan", sharing = false), V2Car.meet)
        assertNull(off.first { it.member.me }.eta)
        assertEquals(listOf("阿哲" to 6, "媽媽" to 18, "你" to null), LocationShare.whoIsClose(off))
    }

    /** 對話即時位置（沒有集合點）：以你為中心算距離；過期、過時、無效座標不列。 */
    @Test fun liveChatSharesAroundYou() {
        val now = 1_000_000L
        val points = listOf(
            LiveMapPoint("self", "我", 25.0, 121.0, now - 1000, now + 60_000),
            LiveMapPoint("a", "阿哲", 25.002, 121.0, now - 1000, now + 60_000),
            LiveMapPoint("b", "媽媽", 25.05, 121.0, now - 1000, now + 60_000),
            LiveMapPoint("c", "過期", 25.0, 121.0, now - 1000, now - 1),
            LiveMapPoint("d", "過時", 25.0, 121.0, now - 120_000, now + 60_000),
        )
        val members = LocationShare.fromLive(points, now)
        assertEquals(setOf("self", "a", "b"), members.map { it.id }.toSet())
        val rows = LocationShare.rows(members, null)
        assertEquals(listOf("self", "a", "b"), rows.map { it.member.id })
        assertNull(rows[0].eta)
        assertTrue(rows[1].near)
        assertEquals("5.6", rows[2].kmText)
    }

    /** 路線：頭、尾、中間照長度內插。 */
    @Test fun routeTurnsProgressIntoCoordinates() {
        val r = ShareRoute(listOf(25.0 to 121.0, 25.01 to 121.0, 25.01 to 121.01))
        assertEquals(25.0 to 121.0, r.at(0.0))
        assertEquals(r.end, r.at(1.0))
        assertEquals(r.end, r.at(3.0))
        val mid = r.at(0.25)
        assertTrue(mid.first > 25.0 && mid.first < 25.01 && mid.second == 121.0)
    }

    /** 登山：座標在步道上、剩餘照步道算（不是直線）、你最前、最快攻頂的人最先到。 */
    @Test fun hikeTeamSharesTrailPositions() {
        val names = listOf("阿哲", "小芬", "建宏", "你", "美玲", "小雯", "阿凱", "志明")
        val d = HikeSimulation(60)
        val rows = LocationShare.rows(d.shareMembers(names), HikeSimulation.summit)
        assertEquals(8, rows.size)
        assertTrue(rows[0].member.me)
        assertEquals(d.me.left / 1000.0, rows[0].km)
        assertEquals(LocationShare.etaAt(d.me.left / 1000.0, d.me.avg), rows[0].eta)           // 用你這趟的平均速度（上坡約 1 公里／時）
        assertTrue(rows.none { it.resting })                                                      // 上坡慢慢走不算停下
        assertEquals("阿哲", LocationShare.whoIsClose(rows).first().first)
        val start = HikeSimulation.route.points.first()
        rows.forEach { assertTrue(it.member.lat in start.first..HikeSimulation.summit.lat + 0.001) }
        val done = HikeSimulation(100000)
        assertEquals(HikeSimulation.route.end, done.position(done.team[0]))
    }

    /** 騎乘：剩餘照 42 公里路線算，速度用騎車。 */
    @Test fun rideTeamSharesRoutePositions() {
        val names = listOf("建宏", "阿凱", "你", "小雯", "志明", "美玲")
        val d = RideSimulation(0)
        val rows = LocationShare.rows(d.shareMembers(names), RideSimulation.finish)
        assertTrue(rows[0].member.me)
        assertEquals(LocationShare.etaAt(42.0 - d.me.distance, d.me.avg), rows[0].eta)         // 用你這趟的平均車速
        assertEquals("建宏", LocationShare.whoIsClose(rows).first().first)
    }

    /** 一律用平均車速：快、慢、等紅燈、休息時間都一樣；剛出發沒平均用當下速度；休息中排在後面、不算快到了。 */
    @Test fun etaFollowsSpeedAndHandlesStops() {
        fun m(now: Double?, avg: Double?, stopped: Int = 0) = ShareMember("a", "阿", "阿", 0.0, 0.0, "騎車中", leftKm = 10.0,
            speedKmh = now, avgKmh = avg, stoppedSec = stopped)
        val place = SharePlace("終點", 0.0, 0.0)
        fun row(x: ShareMember) = LocationShare.rows(listOf(x), place)[0]
        assertEquals(24, row(m(30.0, 25.0)).eta)                 // 當下 30，照平均 25
        assertEquals(24, row(m(60.0, 25.0)).eta)                 // 下坡 60 也一樣
        assertEquals(24, row(m(5.0, 25.0)).eta)                  // 上坡 5 也一樣
        assertEquals(20, row(m(30.0, null)).eta)                 // 剛出發沒平均：用當下 30
        val light = row(m(0.0, 25.0, 90))                        // 停 90 秒（長紅燈）
        assertEquals(24, light.eta); assertTrue(!light.resting)  // 等紅燈：用平均，不算休息
        assertTrue(row(m(0.0, 25.0, 120)).resting)              // 滿 2 分鐘才算休息
        val rest = row(m(0.0, 25.0, 300))
        assertEquals(24, rest.eta); assertTrue(rest.resting)     // 休息：出發後還要 24 分
        assertEquals(33, row(m(null, null)).eta)                 // 沒有速度：照騎車平均 18 公里／時
        val near = ShareMember("b", "近", "近", 0.0, 0.0, leftKm = 0.5, speedKmh = 0.0, avgKmh = 25.0, stoppedSec = 120)
        assertTrue(!LocationShare.rows(listOf(near), place)[0].near)    // 在 500 公尺外休息：不算快到了
        val moving = m(30.0, 25.0).copy(id = "c", name = "動", leftKm = 15.0)      // 比休息的人晚到，仍排前面
        assertEquals(listOf("動", "阿"), LocationShare.byArrival(LocationShare.rows(listOf(m(0.0, 25.0, 300), moving), place)).map { it.member.name })
    }

    /** 騎乘範例：志明 30–210 秒停下（不前進、速度 0），停滿 2 分鐘才算休息，休息完繼續。 */
    @Test fun rideSampleRestsThenGoesOn() {
        val before = RideSimulation(29).riders[RideSimulation.REST_ID]
        val resting = RideSimulation(150).riders[RideSimulation.REST_ID]
        val after = RideSimulation(250).riders[RideSimulation.REST_ID]
        assertEquals(0.0, resting.speed); assertEquals(120, resting.stopped)
        assertEquals(RideSimulation(30).riders[RideSimulation.REST_ID].distance, resting.distance)
        assertTrue(after.distance > resting.distance && after.speed > 0 && before.speed > 0)
        val early = LocationShare.rows(RideSimulation(100).shareMembers(listOf("建宏", "阿凱", "你", "小雯", "志明", "美玲")), RideSimulation.finish)
        assertTrue(!early.first { it.member.name == "志明" }.resting)                             // 才停 70 秒：還不算休息
        val rows = LocationShare.rows(RideSimulation(150).shareMembers(listOf("建宏", "阿凱", "你", "小雯", "志明", "美玲")), RideSimulation.finish)
        assertTrue(rows.first { it.member.name == "志明" }.resting)
    }

    /** 全員排位：照抵達先後排名，休息中排在還在動的人後面；位置照路線全長畫。 */
    @Test fun rankingOrdersByArrivalAndRoute() {
        val names = listOf("建宏", "阿凱", "你", "小雯", "志明", "美玲")
        val rows = LocationShare.rows(RideSimulation(160).shareMembers(names), RideSimulation.finish)
        val ranks = LocationShare.ranking(rows, RideSimulation.LENGTH_KM)
        assertEquals((1..6).toList(), ranks.map { it.place })
        assertEquals("志明", ranks.last().row.member.name)                       // 休息中排最後
        assertTrue(ranks.all { it.progress in 0.0..1.0 })
        val jh = ranks.first { it.row.member.name == "建宏" }
        assertEquals(1.0 - jh.row.km / RideSimulation.LENGTH_KM, jh.progress, 1e-9)
        assertEquals(1, LocationShare.ranking(rows.take(1)).size)                  // 不知道全程也畫得出來
        assertEquals(0.0, ranks.last().lead, 1e-9)                                // 隊伍放大：最後面的志明在 0
        assertEquals(1.0, ranks.maxOf { it.lead }, 1e-9)                          // 最前面的人在 1
    }
}
