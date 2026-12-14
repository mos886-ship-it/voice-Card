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
}
