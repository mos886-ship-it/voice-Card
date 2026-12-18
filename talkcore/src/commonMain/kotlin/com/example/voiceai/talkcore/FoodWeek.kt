package com.example.voiceai.talkcore

/**
 * 飲食「分析」頁（補齊 8 頁 data-screen="foodanalysis"）的統計：一段日子（本週 7 天、本月每天）的每日熱量、
 * 平均、各營養素平均跟目標比、長條高度、狀態，以及「大D 的觀察」的句子（照資料組，不是 AI 編的）。
 * Android 與 iOS 共用；平台把飲食記錄換成 [Meal] 丟進來。
 */
object FoodWeek {
    data class Meal(val day: Int, val kcal: Int, val protein: Int, val carbs: Int, val fat: Int)
    /** 目標：熱量、蛋白質（克）、碳水上限（克，0＝沒設）。脂肪、鈉目前沒有目標。 */
    data class Goals(val kcal: Int, val protein: Int, val carbCap: Int)

    enum class Bar { NONE, OK, OVER, TODAY }
    enum class Level { NEAR, LOW, OVER, UNKNOWN }

    data class Day(val index: Int, val kcal: Int, val meals: Int, val bar: Bar, val height: Float)
    data class Nutrient(val key: String, val avg: Int?, val goal: Int?, val unit: String, val level: Level, val fill: Float)
    /** 觀察的一句：字串鍵（平台翻譯）＋參數。 */
    data class Line(val key: String, val args: List<String> = emptyList())

    data class Result(val days: List<Day>, val logged: Int, val avgKcal: Int, val withinGoal: Boolean?,
                      val nutrients: List<Nutrient>, val observation: List<Line>, val goalLine: Float)

    /** 長條的最高刻度＝目標的 1.2 倍（目標線在 83% 高），超過的頂到 1。 */
    const val SCALE = 1.2f

    /** [count] 天（index 0..count-1），[today] 是今天的 index（還在記的那天，不算進平均；-1＝不在範圍內）。 */
    fun compute(meals: List<Meal>, count: Int, today: Int, g: Goals): Result {
        val byDay = meals.groupBy { it.day }
        val top = g.kcal.coerceAtLeast(1) * SCALE
        val days = (0 until count).map { i ->
            val list = byDay[i].orEmpty()
            val kcal = list.sumOf { it.kcal }
            val bar = when { list.isEmpty() -> Bar.NONE; i == today -> Bar.TODAY; kcal > g.kcal -> Bar.OVER; else -> Bar.OK }
            Day(i, kcal, list.size, bar, (kcal / top).coerceIn(0f, 1f))
        }
        val full = days.filter { it.meals > 0 && it.index != today }.ifEmpty { days.filter { it.meals > 0 } }
        val n = full.size
        // A negative macro means the speaker supplied calories only. Do not treat it as zero.
        fun avg(f: (Meal) -> Int): Int? {
            val totals = full.mapNotNull { day ->
                val values = byDay[day.index].orEmpty().map(f)
                if (values.any { it < 0 }) null else values.sum()
            }
            return if (totals.isEmpty()) null else totals.sum() / totals.size
        }
        val avgKcal = avg { it.kcal } ?: 0
        fun level(a: Int?, goal: Int?): Level = when {
            a == null || goal == null || goal <= 0 -> Level.UNKNOWN
            a > goal * 1.1 -> Level.OVER
            a >= goal * 0.85 -> Level.NEAR
            else -> Level.LOW
        }
        fun nutrient(key: String, a: Int?, goal: Int?, unit: String) =
            Nutrient(key, a, goal, unit, level(a, goal), if (a == null || goal == null || goal <= 0) 0f else (a.toFloat() / goal).coerceIn(0f, 1f))
        val protein = avg { it.protein }
        val carbs = avg { it.carbs }
        val nutrients = listOf(
            nutrient("蛋白質", protein, g.protein.takeIf { it > 0 }, "g"),
            nutrient("碳水", carbs, g.carbCap.takeIf { it > 0 }, "g"),
            nutrient("脂肪", avg { it.fat }, null, "g"),
            Nutrient("鈉", null, null, "mg", Level.UNKNOWN, 0f),
        )
        val obs = mutableListOf<Line>()
        if (n == 0) obs += Line("這段期間還沒有飲食記錄，記幾餐之後這裡會整理重點。")
        else {
            obs += when {
                avgKcal > g.kcal * 1.1 -> Line("平均每天約 {0} 大卡，比目標 {1} 多一些。", listOf(fmt(avgKcal), fmt(g.kcal)))
                avgKcal < g.kcal * 0.8 -> Line("平均每天約 {0} 大卡，比目標 {1} 少不少，記得每餐都要吃夠。", listOf(fmt(avgKcal), fmt(g.kcal)))
                else -> Line("平均熱量在目標附近（每天約 {0} 大卡）。", listOf(fmt(avgKcal)))
            }
            if (protein != null && g.protein > 0) obs += if (protein < g.protein)
                Line("蛋白質平均 {0} g，離 {1} g 目標還差 {2} g，下一餐加一份豆魚蛋肉就補得回來。", listOf("$protein", "${g.protein}", "${g.protein - protein}"))
            else Line("蛋白質平均 {0} g，有達到 {1} g 目標。", listOf("$protein", "${g.protein}"))
            val over = full.count { it.kcal > g.kcal }
            if (over > 0) obs += Line("有 {0} 天熱量超過目標。", listOf("$over"))
            if (g.carbCap > 0) {
                val carbOver = full.count { d -> byDay[d.index].orEmpty().sumOf { it.carbs } > g.carbCap }
                if (carbOver > 0) obs += Line("有 {0} 天碳水超過 {1} g 上限。", listOf("$carbOver", "${g.carbCap}"))
            }
        }
        return Result(days, days.count { it.meals > 0 }, avgKcal, if (n == 0) null else avgKcal <= g.kcal, nutrients, obs, 1f / SCALE)
    }

    /** 1674 → 1,674。 */
    fun fmt(n: Int): String {
        val s = kotlin.math.abs(n).toString()
        val out = StringBuilder()
        s.forEachIndexed { i, c -> if (i > 0 && (s.length - i) % 3 == 0) out.append(','); out.append(c) }
        return (if (n < 0) "-" else "") + out
    }
}
