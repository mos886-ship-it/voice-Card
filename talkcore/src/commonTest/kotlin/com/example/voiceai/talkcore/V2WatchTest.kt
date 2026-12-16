package com.example.voiceai.talkcore

import kotlin.test.*

/** 手錶版大D：摘要內容與排序、通知分級、錶上動作套用、身分不符不套用、JSON 來回。 */
class V2WatchTest {
    private val now = 10_000_000L
    private val text: (ModuleCard) -> String? = { c ->
        CardText.of(c, { "P$it" }, { "t$it" })?.let { (t, a) -> a.foldIndexed(t) { i, s, v -> s.replace("{$i}", v) } }
    }
    private val base = V2Workspace(
        groups = listOf(V2Group(1, "Club", owner = 1, members = setOf(1, 2, 3), expires = 0),
            V2Group(2, "Family", owner = 1, members = setOf(1, 2), expires = 0)),
        events = listOf(
            V2Event(1, 1, host = 1, module = "dinner", title = "Supper", day = 9, place = "P", minimum = 1, limit = 10,
                audience = setOf(1, 2, 3)),                                                     // 開放中，2 還沒投
            V2Event(2, 1, host = 1, module = "hike", title = "Hike", day = 5, place = "P", minimum = 1, limit = 10,
                audience = setOf(1, 2), phase = V2Phase.CONFIRMED, votes = mapOf(1 to V2Vote.YES, 2 to V2Vote.YES),
                queue = listOf(1)),                                                             // 已成團，2 還沒確認出席
            V2Event(3, 1, host = 1, module = "ride", title = "Ride", day = 1, place = "P", minimum = 1, limit = 10,
                audience = setOf(1, 3))))                                                       // 2 不在受邀名單
        .updateSafety(2, 1, SafetyAction.Invite(setOf(2)), 1).updateSafety(2, 2, SafetyAction.Accept(1), 2)

    @Test fun digestListsWhatNeedsYouFirst() {
        val d = base.watchDigest(2, "Mina", now, text)
        assertEquals(listOf("attend:2", "safe:2", "vote:1"), d.items.filter { it.kind != WatchKind.INFO }.map { it.id })
        assertEquals(3, d.pending)
        assertEquals(WatchLevel.BUZZ, d.items.first { it.id == "attend:2" }.level)            // 活動集合：震動
        assertEquals(WatchLevel.QUIET, d.items.first { it.id == "vote:1" }.level)             // 一般投票：安靜
        assertNull(d.items.find { it.event == 3 })                                             // 沒受邀的看不到
        assertTrue(d.items.none { it.text.contains("你還沒回報平安") })                         // 自己的平安由「平安回報」代表，不重複
        val info = d.items.filter { it.kind == WatchKind.INFO }
        assertEquals(listOf("P1 還沒回報平安"), info.map { it.text })                           // 家人沒報平安：資訊、震動
        assertEquals(WatchLevel.BUZZ, info.single().level)
        assertEquals(d.items.size, d.items.map { it.id }.toSet().size)                          // id 不重複
    }

    @Test fun nextEventIsTheOneYouAreGoingTo() {
        val n = base.watchDigest(2, "Mina", now, text, names = { "P$it" }).next!!
        assertEquals(listOf(2, 5, "Club", 3, "hike", "P"), listOf(n.event, n.day.toInt(), n.groupName, n.members, n.module, n.place))   // 投了參加的登山
        assertEquals(listOf("P1"), n.people)                                                       // 一起去的人（不含自己）
        assertNull(base.watchDigest(2, "Mina", now, text, today = 6).next)                         // 已經過了
        val voted = base.applyWatch(2, WatchRequest(2, WatchAction.Vote(1, V2Vote.YES)), now)
        assertEquals(1, voted.watchDigest(2, "Mina", now, text, today = 6).next?.event)            // 下一個變聚餐
        assertNull(base.watchDigest(3, "Jo", now, text).next)                                      // 還沒投、不是主辦
    }

    @Test fun cardsCarryGroupPlaceAndFocus() {
        val d = base.watchDigest(2, "Mina", now, text, today = 9, names = { "P$it" }, big = true)
        val vote = d.items.single { it.id == "vote:1" }
        assertEquals(listOf("Club", 0, "P"), listOf(vote.groupName, vote.yes, vote.place))
        assertEquals(2, d.items.single { it.id == "attend:2" }.yes)
        assertNull(d.focus)                                                                         // 今天（9）沒有自己要去的
        val voted = base.applyWatch(2, WatchRequest(2, WatchAction.Vote(1, V2Vote.YES)), now)
        assertEquals(1, voted.watchDigest(2, "Mina", now, text, today = 9).focus?.event)           // 今天的聚餐成了焦點
        assertTrue(d.big)
        assertEquals(listOf("P1"), d.family)                                                        // 家庭平安群組的家人
    }

    @Test fun voiceNoteKindAndMeal() {
        assertEquals(V2Watch.NOTE_FOOD, V2Watch.noteKind("午餐吃牛肉麵"))
        assertEquals(V2Watch.NOTE_TODO, V2Watch.noteKind("提醒我帶藥袋"))
        assertEquals(V2Watch.NOTE_RECORD, V2Watch.noteKind("血壓 128"))
        assertEquals(listOf("早餐", "午餐", "點心", "晚餐"), listOf(8 * 60, 12 * 60, 15 * 60, 19 * 60).map(V2Watch::meal))
        val r = WatchRequest(2, WatchAction.Note("午餐吃牛肉麵", V2Watch.NOTE_FOOD, 5))
        assertEquals(r, V2Watch.decodeRequest(V2Watch.encode(r)))
        assertEquals(base, base.applyWatch(2, r, now))                                              // 記錄不動工作區
        val depart = base.applyWatch(2, WatchRequest(2, WatchAction.Safe(2, V2Watch.DEPART)), now)
        assertEquals(now, depart.safety(2, 2).reports[2])                                           // 出發了也算報平安
    }

    @Test fun watchActionsApplyWithSameRules() {
        var s = base.applyWatch(2, WatchRequest(2, WatchAction.Vote(1, V2Vote.YES)), now)
        s = s.applyWatch(2, WatchRequest(2, WatchAction.Attend(2, true)), now)
        s = s.applyWatch(2, WatchRequest(2, WatchAction.Safe(2)), now)
        assertEquals(V2Vote.YES, s.events.first { it.id == 1 }.votes[2])
        assertEquals(listOf(1, 2), s.events.first { it.id == 2 }.queue)
        assertEquals(now, s.safety(2, 2).reports[2])
        val after = s.watchDigest(2, "Mina", now + 1, text)
        assertEquals(1, after.pending)                                                          // 投票、出席按完；剩「P1 還沒回報平安」提醒
        assertTrue(after.items.single { it.id == "safe:2" }.done)                               // 一小時內報過：done，還可再報
        assertFalse(s.watchDigest(2, "Mina", now + V2Watch.SAFE_WINDOW_MS, text).items.single { it.id == "safe:2" }.done)
    }

    @Test fun refusesOtherActorAndBadActions() {
        assertFailsWith<IllegalArgumentException> { base.applyWatch(1, WatchRequest(2, WatchAction.Safe(2)), now) }   // 手機換了身分
        assertFails { base.applyWatch(2, WatchRequest(2, WatchAction.Vote(3, V2Vote.YES)), now) }                     // 沒受邀
        assertFails { base.applyWatch(3, WatchRequest(3, WatchAction.Safe(2)), now) }                                 // 不是家庭群組成員
    }

    @Test fun jsonRoundTrip() {
        val d = base.watchDigest(2, "Mina", now, text)
        assertEquals(d, V2Watch.decodeDigest(V2Watch.encode(d)))
        listOf(WatchAction.Vote(1, V2Vote.NO), WatchAction.Attend(2, false), WatchAction.Safe(2)).forEach { a ->
            val r = WatchRequest(2, a)
            assertEquals(r, V2Watch.decodeRequest(V2Watch.encode(r)))
        }
    }

    @Test fun cardLevels() {
        assertEquals(WatchLevel.BUZZ, V2Watch.level(ModuleCard("safety", "safety.card.missing")))
        assertEquals(WatchLevel.BUZZ, V2Watch.level(ModuleCard("track", "track.card.arrived")))
        assertEquals(WatchLevel.BUZZ, V2Watch.level(ModuleCard("draw", "draw.card.your_turn")))
        assertEquals(WatchLevel.QUIET, V2Watch.level(ModuleCard("dinner", "dinner.card.vote_me", urgent = true)))
    }
}
