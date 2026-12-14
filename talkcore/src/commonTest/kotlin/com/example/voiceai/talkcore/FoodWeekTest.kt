package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FoodWeekTest {
    private val g = FoodWeek.Goals(1800, 75, 0)
    private fun m(d: Int, k: Int, p: Int = 25) = FoodWeek.Meal(d, k, p, 60, 20)

    @Test fun barsAveragesAndLevels() {
        val r = FoodWeek.compute(listOf(m(0, 900), m(0, 800), m(1, 2000, 30), m(2, 500)), 7, 2, g)
        assertEquals(FoodWeek.Bar.OK, r.days[0].bar)
        assertEquals(FoodWeek.Bar.OVER, r.days[1].bar)
        assertEquals(FoodWeek.Bar.TODAY, r.days[2].bar)
        assertEquals(FoodWeek.Bar.NONE, r.days[3].bar)
        assertEquals(3, r.logged)
        assertEquals(1850, r.avgKcal)                 // 今天還在記，不算進平均
        assertEquals(false, r.withinGoal)
        assertEquals(2000f / (1800 * FoodWeek.SCALE), r.days[1].height)
        val protein = r.nutrients[0]
        assertEquals(40, protein.avg)
        assertEquals(FoodWeek.Level.LOW, protein.level)
        assertEquals(FoodWeek.Level.UNKNOWN, r.nutrients[2].level)
        assertNull(r.nutrients[3].avg)
        assertTrue(r.observation.any { it.key.startsWith("蛋白質平均") && it.args[2] == "35" })
        assertTrue(r.observation.any { it.key.startsWith("有 {0} 天熱量超過") })
    }

    @Test fun emptyAndFormat() {
        val r = FoodWeek.compute(emptyList(), 7, 0, g)
        assertNull(r.withinGoal)
        assertEquals(0, r.logged)
        assertEquals("1,674", FoodWeek.fmt(1674))
        assertEquals("800", FoodWeek.fmt(800))
    }
}
