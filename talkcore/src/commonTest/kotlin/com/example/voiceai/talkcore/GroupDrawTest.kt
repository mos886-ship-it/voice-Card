package com.example.voiceai.talkcore

import kotlin.test.*

/** W7：爬梯子・骰子擴大（V2_LADDER_DICE.md 第 2、2b 節）。 */
class GroupDrawTest {
    private val group = V2Group(1,"G",owner = 1,members = setOf(1,2,3,4),expires = 0,anyoneHosts = false)
    private val ws = V2Workspace(groups = listOf(group,V2Group(2,"Other",owner = 9,members = setOf(9),expires = 0)))
    private val describe: (DrawRound) -> String = { "#${it.no}:${it.result}" }

    @Test fun anyMemberStartsAndRevealPostsToGroupBoard() {
        var s = ws.groupDraw(1,3,DrawAction.Ladder(listOf(2,3,4),listOf("背公糧","","押隊"),11L),100,describe)   // 一般成員也能發起
        assertNotNull(s.groupDraw(1,2).current)
        assertEquals(emptyList(),s.posts(1,2))
        s = s.groupDraw(1,2,DrawAction.Pick(0),100,describe).groupDraw(1,3,DrawAction.Pick(2),100,describe)
            .groupDraw(1,4,DrawAction.Pick(1),100,describe).groupDraw(1,4,DrawAction.Reveal,200,describe)
        val r = s.groupDraw(1,1).rounds.single()
        assertTrue(r.revealed)
        val post = s.posts(1,1).single()
        assertEquals("#1:${r.result}",post.text)
        assertEquals(0,post.author)                                                              // 作者＝大D
        assertEquals(200L,post.at)
        // 再抽一次（骰子）：新的一筆、再一則佈告，舊結果保留
        s = s.groupDraw(1,2,DrawAction.Dice(listOf(1,2),1,true,5L),300,describe)
        while (s.groupDraw(1,1).current != null) for (p in s.groupDraw(1,1).current!!.waitingFor()) s = s.groupDraw(1,p,DrawAction.Roll,300,describe)
        assertEquals(listOf(1,2),s.groupDraw(1,1).rounds.map { it.no })
        assertEquals(listOf(2,1),s.posts(1,1).map { it.id })                                    // 新的在前
        // 存檔往返（含升級再降級）
        assertEquals(s,V2Workspace.decode(s.encode()))
        assertEquals(s.copy(groupModules = emptyMap(),groupPosts = emptyMap()),               // 降級回舊檔不留群組常駐資料（照 V2Migration 規則）
            V2Workspace.decode(V2Migration.downgrade(V2Migration.upgrade(s.encode()))))
        assertEquals("draw",s.groupModules.getValue(1).getValue("draw").module)
    }

    @Test fun nonMembersCannotStartJoinOrSee() {
        assertFailsWith<IllegalArgumentException> { ws.groupDraw(1,9,DrawAction.Dice(listOf(1,2),1,true,5L),0,describe) }  // 非成員發起
        assertFailsWith<IllegalArgumentException> { ws.groupDraw(1,1,DrawAction.Dice(listOf(1,9),1,true,5L),0,describe) }  // 參加者不在群組
        assertFailsWith<IllegalArgumentException> { ws.groupDraw(1,9) }
        assertFailsWith<IllegalArgumentException> { ws.posts(1,9) }
        val s = ws.groupDraw(1,1,DrawAction.Ladder(listOf(1,4),listOf("A","B"),3L),0,describe)
        val removed = s.copy(groups = listOf(group.copy(members = setOf(1,2,3))))
        assertFailsWith<IllegalArgumentException> { removed.groupDraw(1,4,DrawAction.Pick(0),0,describe) }  // 移出後不能動
        assertEquals(emptyList(),GroupDrawModule.cards(GroupView.of(removed.groups[0]),s.groupDraw(1,1),4))
    }

    @Test fun todayCardsAndAlertsForGroupDraw() {
        val s = ws.groupDraw(1,1,DrawAction.Dice(listOf(1,2),1,true,5L),0,describe)
        val cards = s.todayCards(2,0).filter { it.event == null }
        assertEquals(listOf("draw.card.your_turn","draw.card.waiting"),cards.map { it.card.key })
        assertEquals("G",cards[0].title)
        assertEquals("g1:draw:draw.card.your_turn",s.alerts(2,0,emptySet()).first.single().alertId)   // 輪到你擲 → 通知
        assertEquals(emptyList(),ws.todayCards(2,0).filter { it.event == null })                       // 沒資料不列（不顯示 idle）
        assertEquals(emptyList(),s.todayCards(3,0).filter { it.event == null && it.card.urgent })      // 沒被選到的人不急
    }

    /** 登山、回診的模組清單最後加「爬梯子・骰子」，預設不開；舊草稿與舊活動的勾選不錯位。 */
    @Test fun hikeAndCareGetDrawAtEndWithoutShiftingOldSelections() {
        for (id in listOf("hike","care")) {
            val a = ActivityModules.activity(id)!!
            assertEquals("draw",a.options.last())
            assertEquals(FeatureSlot("draw",false),a.features.single())
            assertEquals(7,a.parts.size)
            val sample = ActivityModules.sampleOf(id)
            val old = V2LaunchDraft.of(sample,listOf(0,3,6),0,0)                                   // 舊勾選索引（加 draw 前就有的 0..6）
            assertEquals(listOf(a.parts[0],a.parts[3],a.parts[6]),old.parts)
            assertEquals(listOf(0,3,6),old.modules)
            assertEquals("draw",V2LaunchDraft.of(sample,listOf(7),0,0).parts.single())             // 新勾的抽籤
        }
        // schema 1 草稿（索引）→ 升級成代號 → 降級回索引，不錯位
        val v1 = """{"groups":[],"launchDrafts":{"1":{"sample":1,"modules":[0,6],"time":0,"scope":0},"2":{"sample":6,"modules":[2,5],"time":0,"scope":0}}}"""
        val up = V2Workspace.decode(v1)
        assertEquals(listOf("attendance_carpool","split"),up.launchDrafts.getValue("1").parts)
        assertEquals(listOf("meds","translate_call"),up.launchDrafts.getValue("2").parts)
        val back = kotlinx.serialization.json.Json.parseToJsonElement(V2Migration.downgrade(up.encode())).toString()
        assertTrue(back.contains("\"modules\":[0,6]"),back)
        assertTrue(back.contains("\"modules\":[2,5]"),back)
    }
}
