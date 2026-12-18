package com.example.voiceai.talkcore

import kotlin.test.*

class DailyEightTest {
    @Test fun spokenMealsAndPrivacy() {
        val note = SpokenNote("飲食", "晚餐牛肉麵 860 大卡")
        assertEquals("晚餐", note.mealName)
        assertEquals(860, note.explicitKcal)
        assertNull(SpokenNote("血壓", "120/80").explicitKcal)
        assertNull(SpokenNote("飲食", "牛肉麵").explicitKcal)
        val state = V2Workspace(groups=listOf(V2Group(1, "Family", owner=1, expires=0)))
        val key = "a".repeat(32)
        val saved = state.postToGroup(1, 1, "早餐", 100L, listOf(key))
        assertEquals(listOf(key), saved.posts(1,1).single().photos)
        assertFails { saved.posts(1,2) }
        assertFails { state.postToGroup(1,1,"早餐",101L,listOf("../x")) }
    }
    @Test fun splitAndTwoWay() {
        val call = V2SimCall(1, 0, video=true, twoWay=true, splitVideo=true)
        assertTrue(call.splitCaptions)
        assertFalse(call.switchMode().splitCaptions)
        val people = listOf(1,2,3)
        assertEquals(listOf(2,1,3,1), (0..3).map { call.captionAt(it*5000L, people)?.speaker })
        assertNotEquals(1, call.copy(muted=true).captionAt(5000, people)?.speaker)
    }
    @Test fun reviewedGolfRows() {
        val rows = CourseRow.parse("第8洞 Par 4 392碼\n9 5 490\n總計 72 6400")
        assertEquals(2, rows.size)
        assertEquals(392, rows.first().applyTo(GolfSimulation()).yards)
        assertTrue(CourseRow.parse("8 4 200\n8 4 340\n19 3 123").isEmpty())
    }
    @Test fun missingMacrosStayUnknown() {
        val result = FoodWeek.compute(listOf(FoodWeek.Meal(0, 480, -1, -1, -1)), 1, 0, FoodWeek.Goals(1800, 60, 200))
        assertEquals(480, result.avgKcal)
        assertNull(result.nutrients.first().avg)
    }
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
