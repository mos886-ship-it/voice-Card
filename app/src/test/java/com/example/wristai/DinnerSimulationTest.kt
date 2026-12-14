package com.example.wristai

import com.example.voiceai.talkcore.*

import org.junit.Test
import org.junit.Assert.*

class DinnerSimulationTest {
    @Test fun voteAndDiet(){
        val d=DinnerPreview()
        assertEquals(listOf(5,4,3,2),d.tallyCounts)
        val two=d.vote(1)
        assertEquals(two,two.vote(2))
        assertEquals(1,two.vote(0).tallyDishes.first())
        assertEquals(listOf("少鹽"),d.toggle(0).toggle(4).restrictions)
    }
    @Test fun receiptAndMeal(){
        val d=DinnerPreview()
        assertThrows(IllegalArgumentException::class.java){d.state.act(6,1,false,DinnerAction.Paid(6,true),0)}
        val saved=d.pay().log().log().photo()
        val restored=DinnerPreview(V2Workspace.decode(saved.state.encode()))
        assertEquals(1,restored.state.meals.size)
        assertTrue(restored.paid)
        assertEquals(3,restored.detail.photos.size)
        assertEquals(listOf("佩珊","俊傑"),restored.unpaid)
    }
}
