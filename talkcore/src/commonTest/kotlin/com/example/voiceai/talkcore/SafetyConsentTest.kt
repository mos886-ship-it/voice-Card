package com.example.voiceai.talkcore

import kotlin.test.*

/** 家庭平安的邀請與同意（架構文件第 4c 節，W6）。 */
class SafetyConsentTest {
    private val group = V2Group(1,"Family",owner = 1,members = setOf(1,2,3,4),expires = 0)
    private val ws = V2Workspace(groups = listOf(group))
    private val g = GroupView.of(group)
    private val m = SafetyModule
    private fun V2Workspace.act(actor: Int, a: SafetyAction, now: Long = 0) = updateSafety(1,actor,a,now)
    private fun V2Workspace.d() = safety(1,1)

    @Test fun inviteIsNotSharing() {
        val s = ws.act(2,SafetyAction.Invite(setOf(3)))
        assertEquals(emptySet(),m.visible(g,s.d(),3,2))                                 // 邀請人看不到受邀者
        assertEquals(emptySet(),m.visible(g,s.d(),2,3))                                 // 還沒接受：受邀者也看不到邀請人（Mac 檢查第 1 點）
        assertEquals(listOf(2),m.invitations(g,s.d(),3))
        assertEquals(emptyList(),m.invitations(g,s.d(),2))
    }

    /** Mac 檢查第 1 點：邀請人的平安在對方接受後才分享。 */
    @Test fun invitersSafetySharedOnlyAfterAccept() {
        val invited = ws.act(2,SafetyAction.Invite(setOf(3))).act(2,SafetyAction.Report,now = 5)
        assertEquals(emptySet(),m.visible(g,invited.d(),2,3))
        assertEquals(emptyList(),m.watching(g,invited.d(),3))
        val accepted = invited.act(3,SafetyAction.Accept(2))
        assertEquals(ShareKind.DEFAULT,m.visible(g,accepted.d(),2,3))
        assertEquals(listOf(2),m.watching(g,accepted.d(),3))
        assertEquals(ShareKind.DEFAULT,m.visible(g,accepted.d(),3,2))
    }

    @Test fun inviteeChoosesItemsAndOnlyThoseAreVisible() {
        val s = ws.act(2,SafetyAction.Invite(setOf(3))).act(3,SafetyAction.Accept(2,setOf(ShareKind.SAFETY,ShareKind.HEALTH_VITALS)))
        assertEquals(setOf(ShareKind.SAFETY,ShareKind.HEALTH_VITALS),m.visible(g,s.d(),3,2))
        assertFalse(ShareKind.LOCATION in m.visible(g,s.d(),3,2))                      // 沒勾的看不到
        assertEquals(emptyList(),m.invitations(g,s.d(),3))                               // 邀請已回覆
        assertEquals(listOf(3),m.watching(g,s.d(),2))
        assertEquals(emptyList(),m.watching(g,s.d(),4))                                  // 沒分享給別人
        assertFailsWith<IllegalArgumentException> { s.act(3,SafetyAction.Accept(2)) }   // 沒有邀請不能再同意
        assertFailsWith<IllegalArgumentException> { ws.act(3,SafetyAction.Accept(2)) }  // 沒被邀請
        assertEquals(ShareKind.DEFAULT,SafetyAction.Accept(2).kinds)                    // 預設只勾平安
    }

    @Test fun declineShowsNothingAndDropsInvitersShare() {
        val s = ws.act(2,SafetyAction.Invite(setOf(3))).act(3,SafetyAction.Decline(2))
        assertEquals(emptySet(),m.visible(g,s.d(),3,2))
        assertEquals(emptySet(),m.visible(g,s.d(),2,3))
        assertEquals(emptyList(),m.invitations(g,s.d(),3))
        assertFailsWith<IllegalArgumentException> { ws.act(3,SafetyAction.Decline(2)) }
    }

    @Test fun revokeTakesEffectImmediatelyIncludingPastReports() {
        val s = ws.act(2,SafetyAction.Invite(setOf(3))).act(3,SafetyAction.Accept(2)).act(3,SafetyAction.Report,500)
        assertEquals(listOf("3","500"),m.cards(g,s.d(),2).single { it.key == "safety.card.report" }.args)
        val r = s.act(3,SafetyAction.SetShare(2,emptySet()))
        assertEquals(emptyList(),m.watching(g,r.d(),2))
        assertTrue(m.cards(g,r.d(),2).none { it.key == "safety.card.report" || it.key == "safety.card.missing" && it.args == listOf("3") })
        val back = r.act(3,SafetyAction.SetShare(2,setOf(ShareKind.LOCATION)))          // 隨時可加回、只分享位置
        assertEquals(setOf(ShareKind.LOCATION),m.visible(g,back.d(),3,2))
        assertEquals(emptyList(),m.watching(g,back.d(),2))
    }

    @Test fun onlyTheSharerChangesTheirShare() {
        // 群主（1）不能替 3 同意或撤回：所有動作都以操作者本人為分享者
        val s = ws.act(2,SafetyAction.Invite(setOf(3)))
        assertFailsWith<IllegalArgumentException> { s.act(1,SafetyAction.Accept(2)) }   // 群主沒被邀請
        val owner = s.act(1,SafetyAction.SetShare(2,setOf(ShareKind.HEALTH_MEDS)))
        assertEquals(setOf(ShareKind.HEALTH_MEDS),m.visible(g,owner.d(),1,2))           // 改的是群主自己的分享
        assertEquals(emptySet(),m.visible(g,owner.d(),3,2))                              // 3 還是沒分享
        assertFailsWith<IllegalArgumentException> { ws.act(3,SafetyAction.SetShare(3,ShareKind.DEFAULT)) } // 不能分享給自己
        assertFailsWith<IllegalArgumentException> { ws.act(3,SafetyAction.SetShare(9,ShareKind.DEFAULT)) } // 不是成員
    }

    @Test fun leavingGroupVoidsEverythingBothWays() {
        val s = ws.act(2,SafetyAction.Invite(setOf(3,4))).act(3,SafetyAction.Accept(2)).act(3,SafetyAction.Report,9)
        val left = s.copy(groups = listOf(group.copy(members = setOf(1,2,4))))
        val lg = GroupView.of(left.groups.single())
        assertEquals(emptyList(),m.watching(lg,left.d(),2))
        assertEquals(emptySet(),m.visible(lg,left.d(),2,3))
        // 下一個動作就把離開者的資料清掉；之後再加入也不會復活
        val after = left.act(2,SafetyAction.Report,10)
        assertNull(after.d().shares[3]); assertNull(after.d().reports[3])
        assertFalse(3 in after.d().shares[2].orEmpty())
        val rejoin = after.copy(groups = listOf(group))
        assertEquals(emptyList(),m.watching(GroupView.of(group),rejoin.d(),2))
        assertEquals(listOf(2),m.invitations(GroupView.of(group),rejoin.d(),4))         // 還在群組的人的邀請保留
    }

    @Test fun v1FamilyUpgradesToSafetyShares() {
        val raw = """{"family":{"3":[1,2]},"reports":{"3":500}}"""
        val d = m.decode(raw,1)
        assertEquals(setOf(ShareKind.SAFETY),d.shared(3,1))
        assertEquals(setOf(ShareKind.SAFETY),d.shared(3,2))
        assertEquals(500L,d.reports[3])
        assertEquals(listOf(3),m.watching(g,d,1))
        // 存檔往返：v1 存檔升級後以 v2 存回，再讀一樣
        val stored = StoredModule.of(m,d)
        assertEquals(2,stored.version)
        assertEquals(d,m.decode(stored.detail,stored.version))
        val old = ws.copy(groupModules = mapOf(1 to mapOf("safety" to StoredModule("safety",1,raw))))
        assertEquals(d,V2Workspace.decode(old.encode()).safety(1,1))
    }
}
