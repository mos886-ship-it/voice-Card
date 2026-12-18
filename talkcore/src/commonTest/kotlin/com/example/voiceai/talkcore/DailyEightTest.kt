package com.example.voiceai.talkcore

import kotlin.test.*

class DailyEightTest {
    @Test fun portions(){
        assertEquals(listOf(602,860,1118),listOf(70,100,130).map{MealPortion.scale(860,it)})
        assertEquals(420, MealPortion.scale(546,100,130))
        assertFailsWith<IllegalArgumentException>{MealPortion.scale(1,0)}
    }
    @Test fun checkInDoesNotLeakNutrition() {
        assertEquals("早餐", MealPortion.publicLabel(" 早餐 "))
        assertEquals("這一餐", MealPortion.publicLabel("午餐 800 大卡"))
    }
    @Test fun mixedSpeech(){
        val notes=SpokenNote.parse("晚餐牛肉麵，860 大卡。提醒我週六回診，血壓 120/80。")
        assertEquals(listOf("飲食","待辦","血壓"),notes.map{it.category})
        assertTrue(notes.first().text.contains("860"))
        assertTrue(SpokenNote.parse(" ").isEmpty())
    }
}
