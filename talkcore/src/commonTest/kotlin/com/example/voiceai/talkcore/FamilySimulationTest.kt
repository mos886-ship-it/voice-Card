package com.example.voiceai.talkcore

import kotlin.test.*

class FamilySimulationTest {
    @Test fun groupIsolationAndMigration() {
        val ws=V2Workspace(groups=listOf(V2Group(1,"group",1,setOf(1,2),expires=9)))
        assertFailsWith<IllegalArgumentException>{ws.updateSafety(1,3,SafetyAction.Report,0)}
        assertFailsWith<IllegalArgumentException>{ws.updateSafety(1,1,SafetyAction.Invite(setOf(3)),0)}
        val saved=ws.updateSafety(1,1,SafetyAction.Invite(setOf(2)),1).updateSafety(1,2,SafetyAction.Accept(1),1).updateSafety(1,1,SafetyAction.Report,2)
        val restored=V2Workspace.decode(saved.encode())
        assertEquals(ws.groups,restored.groups)
        assertEquals(2L,restored.safety(1,1).reports[1])
        assertEquals(listOf(1),SafetyModule.watching(GroupView.of(ws.groups.first()),restored.safety(1,2),2))
        assertFailsWith<IllegalArgumentException>{restored.safety(1,3)}
    }
}
