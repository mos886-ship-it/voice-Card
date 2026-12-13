package com.example.wristai

import com.example.voiceai.talkcore.*

import com.example.wristai.ui.CareSimulation
import org.junit.Test
import org.junit.Assert.*

class CareSimulationTest {
    @Test fun queueStopsAtTurn(){
        val d=CareSimulation()
        assertEquals(36,d.waitMinutes)
        val near=d.advance().advance()
        assertEquals(3,near.ahead)
        assertEquals(0,near.advance().advance().ahead)
        assertEquals(4,d.check(2).check(3).event.checked.size)
    }
    @Test fun questionsAndPendingVoiceStayPrivate(){
        val d=CareSimulation().ask().ask().ask().voice().voice()
        assertEquals(4,d.detail.notes.size)
        assertFalse(d.detail.orders.single().confirmed)
        assertTrue(d.detail.ordersFor(2,1).isEmpty())
        assertThrows(IllegalArgumentException::class.java){d.state.act(2,1,false,CareAction.ConfirmOrder(0),1)}
        val saved=d.state.act(1,1,false,CareAction.ConfirmOrder(0),1)
        assertTrue(saved.data(2,1,false,CareModule).ordersFor(2,1).single().confirmed)
    }
}
