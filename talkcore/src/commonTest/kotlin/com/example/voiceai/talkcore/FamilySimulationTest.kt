package com.example.voiceai.talkcore

import kotlin.test.*

class FamilySimulationTest {
    @Test fun groupIsolationAndMigration() {
        val ws=V2Workspace(groups=listOf(V2Group(1,"group",1,setOf(1,2),expires=9)))
        assertFailsWith<IllegalArgumentException>{ws.updateSafety(1,3,SafetyAction.Report,0)}
        assertFailsWith<IllegalArgumentException>{ws.updateSafety(1,1,SafetyAction.Choose(setOf(3)),0)}
        val saved=ws.updateSafety(1,1,SafetyAction.Choose(setOf(2)),1).updateSafety(1,1,SafetyAction.Report,2)
        val restored=V2Workspace.decode(saved.reportFamilySample(1,3).encode())
        assertEquals(ws.groups,restored.groups)
        assertEquals(2L,restored.safety(1,1).reports[1])
        assertEquals(3L,restored.sampleReportTime(1))
        assertNull(restored.sampleReportTime(2))
        assertEquals(listOf(1),SafetyModule.watching(GroupView.of(ws.groups.first()),restored.safety(1,2),2))
        assertFailsWith<IllegalArgumentException>{restored.safety(1,3)}
    }

    @Test fun reportOnlySelf() {
        val mother=FamilySimulation()
        assertFalse(mother.report().reported)
        assertEquals(1497,mother.current.average)
        assertEquals(65,mother.current.bar(0))
        val me=mother.copy(selected=5)
        assertTrue(me.pending)
        assertEquals(6,me.current.week.sum())
        val done=me.report()
        assertEquals(done,done.report())
        assertEquals(7,done.current.week.sum())
        assertEquals(mother.current,done.copy(selected=0).current)
        assertFalse(done.copy(selected=0).copy(selected=5).pending)
    }
}
