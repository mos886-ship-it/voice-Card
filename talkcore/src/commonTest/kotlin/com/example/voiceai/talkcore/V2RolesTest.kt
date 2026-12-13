package com.example.voiceai.talkcore

import kotlin.test.*

/**
 * W8 角色權限第 1 版（V2_ROLES.md）。每個表格格子至少一條允許或拒絕（訪客第 2 階段，不在此）。
 * 角色：1＝群主、2＝管理者、3、4＝成員、9＝群外。活動 10 由 3 主辦，受邀 1–4。
 */
class V2RolesTest {
    private val g = V2Group(1,"G",owner = 1,members = setOf(1,2,3,4),expires = 0,anyoneHosts = false,admins = setOf(2))
    private val ws = V2Workspace(next = 20,groups = listOf(g,V2Group(5,"Other",owner = 9,members = setOf(9),expires = 0)),
        events = listOf(V2Event(10,1,host = 3,module = "dinner",title = "D",day = 0,place = "P",minimum = 1,limit = 10,
            audience = setOf(1,2,3,4),queue = listOf(1,2,3,4))))
    private fun V2Workspace.g1() = groups.single { it.id == 1 }
    private fun V2Workspace.e10() = events.single { it.id == 10 }
    private fun fails(block: () -> Unit) { assertFailsWith<IllegalArgumentException> { block() } }

    // ── 第 2 節 群組 ──
    @Test fun seeMembersAndBoard() {
        val s = ws.postToGroup(1,4,"hi",0)
        for (p in listOf(1,2,3)) { assertEquals(setOf(1,2,3,4),s.group(p,1).members); assertEquals("hi",s.posts(1,p).single().text) }
        fails { s.posts(1,9) }
    }
    @Test fun invite() {
        for (p in listOf(1,2,3)) assertEquals(setOf(7),ws.invite(p,1,setOf(7),0).g1().invited)      // 群主、管理者、成員都能邀
        val strict = ws.configure(1,1,false,adminsInvite = true,assistants = false)
        assertEquals(setOf(7),strict.invite(2,1,setOf(7),0).g1().invited)
        assertEquals(setOf(7),strict.invite(1,1,setOf(7),0).g1().invited)
        assertFails { strict.invite(3,1,setOf(7),0) }                                             // 只有管理者能邀請
        assertFails { ws.invite(9,1,setOf(7),0) }
    }
    @Test fun removeMembers() {
        assertFalse(3 in ws.remove(1,1,3).g1().members)                                          // 群主移除成員
        assertFalse(2 in ws.remove(1,1,2).g1().members)                                          // 群主移除管理者
        assertFalse(2 in ws.remove(1,1,2).g1().admins)
        assertFalse(4 in ws.remove(2,1,4).g1().members)                                          // 管理者移除成員
        fails { ws.remove(2,1,1) }                                                               // 管理者不能移除群主
        fails { ws.setAdmin(1,1,4,true).remove(2,1,4) }                                         // 管理者不能移除其他管理者
        fails { ws.remove(3,1,4) }                                                               // 成員不能移除
        assertEquals(1,ws.remove(2,1,3).e10().host)                                              // 被移除的主辦：活動交給群主（V2_ROLES 第 5 節第 5 點）
    }
    @Test fun assignAndRevokeAdmins() {
        assertEquals(setOf(2,3),ws.setAdmin(1,1,3,true).g1().admins)
        assertEquals(emptySet(),ws.setAdmin(1,1,2,false).g1().admins)
        fails { ws.setAdmin(2,1,3,true) }                                                        // 管理者不能指派
        fails { ws.setAdmin(3,1,3,true) }
        fails { ws.setAdmin(1,1,1,true) }                                                        // 群主不必當管理者
        fails { ws.setAdmin(1,1,9,true) }                                                        // 不是成員
    }
    @Test fun transferOwner() {
        val t = ws.transferOwner(1,1,2)
        assertEquals(2,t.g1().owner)
        assertFalse(2 in t.g1().admins)
        assertTrue(1 in t.g1().members && !t.g1().manages(1))                                    // 原群主變一般成員
        fails { ws.transferOwner(2,1,3) }
        fails { ws.transferOwner(3,1,4) }
        fails { ws.transferOwner(1,1,9) }
    }
    @Test fun renameAndSettings() {
        assertEquals("New",ws.rename(1,1,"New").g1().name)
        assertEquals("New",ws.rename(2,1,"New").g1().name)
        fails { ws.rename(3,1,"New") }
        assertTrue(ws.configure(2,1,true,false,true).g1().let { it.anyoneHosts && it.assistants })
        assertTrue(ws.configure(1,1,false,true,false).g1().adminsInvite)
        fails { ws.configure(3,1,true,false,false) }
    }
    @Test fun dissolve() {
        val s = ws.groupDraw(1,1,DrawAction.Dice(listOf(1,2),1,true,5L),0) {""}.postToGroup(1,3,"x",0)
        val d = s.dissolve(1,1)
        assertNull(d.groups.singleOrNull { it.id == 1 })
        assertNull(d.groupModules[1]); assertNull(d.groupPosts[1])
        assertEquals(V2Phase.CANCELLED,d.e10().phase)
        fails { ws.dissolve(2,1) }
        fails { ws.dissolve(3,1) }
    }
    @Test fun postToBoard() {
        for (p in listOf(1,2,3)) assertEquals(p,ws.postToGroup(1,p,"t",0).posts(1,p).single().author)
        fails { ws.postToGroup(1,9,"t",0) }
        fails { ws.postToGroup(1,3," ",0) }
    }
    @Test fun pinAndDeleteOthersPosts() {
        val s = ws.postToGroup(1,3,"a",0).postToGroup(1,4,"b",1)
        assertEquals(listOf(1,2),s.pinPost(1,1,1,true).posts(1,1).map { it.id })                 // 群主置頂 → 排最前
        assertTrue(s.pinPost(1,2,2,true).posts(1,2).first().pinned)                               // 管理者置頂
        fails { s.pinPost(1,3,1,true) }                                                          // 成員不能置頂
        assertEquals(listOf(2),s.deletePost(1,1,1).posts(1,1).map { it.id })                     // 群主刪別人的
        assertEquals(listOf(1),s.deletePost(1,2,2).posts(1,1).map { it.id })                     // 管理者刪別人的
        fails { s.deletePost(1,4,1) }                                                            // 成員不能刪別人的
    }
    @Test fun deleteOwnPost() {
        val s = ws.postToGroup(1,1,"o",0).postToGroup(1,2,"a",0).postToGroup(1,3,"m",0)
        assertEquals(listOf(2,3),s.deletePost(1,1,1).groupPosts[1]!!.map { it.id })
        assertEquals(listOf(1,3),s.deletePost(1,2,2).groupPosts[1]!!.map { it.id })
        assertEquals(listOf(1,2),s.deletePost(1,3,3).groupPosts[1]!!.map { it.id })
        val sys = ws.groupDraw(1,1,DrawAction.Ladder(listOf(3,4),listOf("A",""),1L),0) {""}
            .groupDraw(1,3,DrawAction.Pick(0),0) {"result"}.groupDraw(1,4,DrawAction.Pick(1),0) {"result"}
            .groupDraw(1,3,DrawAction.Reveal,0) {"result"}
        fails { sys.deletePost(1,3,1) }                                                          // 大D 的貼文只有群主、管理者能刪
        assertTrue(sys.deletePost(1,2,1).groupPosts[1]!!.isEmpty())
    }
    @Test fun leaveGroup() {
        assertFalse(4 in ws.leave(4,1).g1().members)                                             // 成員退出
        assertFalse(2 in ws.leave(2,1).g1().let { it.members + it.admins })                      // 管理者退出
        // 群主退出：交給最早被指派的管理者
        val two = ws.setAdmin(1,1,4,true)
        assertEquals(listOf(2,4),two.g1().admins.toList())
        val left = two.leave(1,1)
        assertEquals(2,left.g1().owner); assertEquals(setOf(4),left.g1().admins); assertFalse(1 in left.g1().members)
        // 沒有管理者：交給最早加入的成員
        val noAdmin = ws.setAdmin(1,1,2,false).leave(1,1)
        assertEquals(2,noAdmin.g1().owner)
        // 只剩群主：群組解散
        val solo = V2Workspace(groups = listOf(V2Group(1,"S",owner = 1,members = setOf(1),expires = 0)))
        assertTrue(solo.leave(1,1).groups.isEmpty())
        assertFails { ws.leave(9,1) }                                                            // 不是成員
    }

    // ── 第 3 節 活動 ──
    @Test fun launchEvents() {
        assertEquals(2,ws.launch(1,1,"ride","R",0,"",1,2,setOf(1)).events.size)                  // 群主
        assertEquals(2,ws.launch(2,1,"ride","R",0,"",1,2,setOf(2)).events.size)                  // 管理者
        assertFails { ws.launch(3,1,"ride","R",0,"",1,2,setOf(3)) }                               // 成員（任何人都能發起關閉）
        val open = ws.configure(1,1,true,false,false)
        assertEquals(2,open.launch(3,1,"ride","R",0,"",1,2,setOf(3)).events.size)                // 開啟後成員也能
    }
    @Test fun editEventHostOnly() {
        assertEquals(5L,ws.reschedule(3,10,5,false).e10().day)                                   // 主辦
        for (p in listOf(1,2,4)) assertFails { ws.reschedule(p,10,5,false) }                     // 群主、管理者、成員不能改
    }
    /** Mac 檢查第 2 點：管理者移除主辦，活動交給群主（不是管理者本人）。 */
    @Test fun adminRemovingHostHandsEventsToOwner() {
        val s = ws.remove(2,1,3)
        assertEquals(1,s.e10().host)
        assertFalse(3 in s.g1().members)
        assertEquals(1,ws.remove(1,1,3).e10().host)
    }
    /** Mac 檢查第 3 點：能取消的人（主辦、群主、管理者）24 小時內都能復原。 */
    @Test fun restoreByHostOwnerOrAdminWithin24h() {
        val cancelled = ws.cancel(2,10,0)
        for (p in listOf(3,1,2)) assertEquals(ws.e10().phase,cancelled.restore(p,10,1000).e10().phase)
        fails { cancelled.restore(4,10,1000) }                                                   // 受邀成員不能
        fails { cancelled.restore(1,10,86_400_000) }                                             // 超過 24 小時
    }
    @Test fun cancelEvent() {
        for (p in listOf(3,1,2)) assertEquals(V2Phase.CANCELLED,ws.cancel(p,10,0).e10().phase)  // 主辦、群主、管理者
        fails { ws.cancel(4,10,0) }                                                              // 受邀成員不能
    }
    @Test fun transferHost() {
        val t = ws.transferHost(3,10,4)
        assertEquals(4,t.e10().host)
        assertFails { ws.transferHost(1,10,4) }                                                  // 群主不能轉
        assertFails { ws.transferHost(2,10,4) }                                                  // 管理者不能轉
        assertFails { ws.transferHost(4,10,1) }
        assertFails { ws.transferHost(3,10,9) }                                                  // 對象要是受邀成員
    }
    @Test fun replyAndOwnData() {
        for (p in listOf(1,2,3,4)) assertFalse(p in ws.attend(p,10,false).e10().queue)          // 每個人回覆自己的出席
        for (p in listOf(1,2,3,4)) assertEquals("花生",ws.act(p,10,false,DinnerAction.Diet("花生"),0)   // 每個人填自己的忌口
            .data(3,10,false,DinnerModule).diet[p])
    }
    @Test fun sharedDataByModule() {
        assertEquals(500,ws.act(3,10,false,DinnerAction.Expense(500),0).data(3,10,false,DinnerModule).expense)  // 主辦
        for (p in listOf(1,2,4)) assertFails { ws.act(p,10,false,DinnerAction.Expense(500),0) }  // 群主、管理者不因角色取得改共用資料的權限（依模組）
    }
    @Test fun startEventDraw() {
        val d = DrawAction.Dice(listOf(1,2),1,true,5L)
        for (p in listOf(3,1,2)) assertNotNull(ws.draw(p,10,d,0) {""}.e10().draw.current)       // 主辦、群主、管理者
        assertFails { ws.draw(4,10,d,0) {""} }                                                   // 成員（任何人都能發起關閉）
        val open = ws.configure(1,1,true,false,false)
        assertNotNull(open.draw(4,10,d,0) {""}.e10().draw.current)                              // 開啟且已出席
        assertTrue(Draw.canStart(2,host = 3,owner = 1,anyoneHosts = false,going = emptyList(),admins = setOf(2)))
    }
    @Test fun joinEventDraw() {
        var s = ws.draw(3,10,DrawAction.Dice(listOf(1,2,3,4),1,true,5L),0) {""}
        for (p in listOf(1,2,3,4)) s = s.draw(p,10,DrawAction.Roll,0) {""}                      // 每個角色都能參加
        assertTrue(s.e10().draw.rounds.single().revealed)
    }

    // ── 第 4 節 群組常駐頁 ──
    @Test fun startGroupDraw() {
        for (p in listOf(1,2,3)) assertNotNull(ws.groupDraw(1,p,DrawAction.Dice(listOf(3,4),1,true,5L),0) {""}.groupDraw(1,4).current)
        fails { ws.groupDraw(1,9,DrawAction.Dice(listOf(3,4),1,true,5L),0) {""} }
    }
    @Test fun familySafetyOnlyForSelf() {
        // 每個角色都只能改自己的分享；群主、管理者不能替別人同意（細項見 SafetyConsentTest）
        val inv = ws.updateSafety(1,3,SafetyAction.Invite(setOf(4)),0)
        for (p in listOf(1,2)) fails { inv.updateSafety(1,p,SafetyAction.Accept(3),0) }
        val ok = inv.updateSafety(1,4,SafetyAction.Accept(3),0)
        assertEquals(ShareKind.DEFAULT,ok.safety(1,1).shared(4,3))
        for (p in listOf(1,2,3,4)) assertEquals(5L,ws.updateSafety(1,p,SafetyAction.Report,5).safety(1,p).reports[p])
    }
    @Test fun seeOthersSafetyOnlyIfShared() {
        val s = ws.updateSafety(1,3,SafetyAction.Invite(setOf(4)),0).updateSafety(1,4,SafetyAction.Accept(3),0)
        val v = GroupView.of(s.g1())
        assertEquals(ShareKind.DEFAULT,SafetyModule.visible(v,s.safety(1,3),4,3))
        for (p in listOf(1,2)) assertEquals(emptySet(),SafetyModule.visible(v,s.safety(1,p),4,p))   // 群主、管理者看不到
    }

    @Test fun oldSavesReadWithDefaults() {
        val raw = """{"schema":2,"groups":[{"id":1,"name":"G","owner":1,"members":[1,2],"expires":0}]}"""
        val g = V2Workspace.decode(raw).groups.single()
        assertEquals(emptySet(),g.admins); assertFalse(g.adminsInvite)
        val s = ws.setAdmin(1,1,3,true)
        assertEquals(s,V2Workspace.decode(s.encode()))
    }
}
