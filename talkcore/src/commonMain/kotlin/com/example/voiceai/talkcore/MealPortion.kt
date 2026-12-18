package com.example.voiceai.talkcore

object MealPortion {
    /** Scale from the original analysis, never from an already rounded edit. */
    fun scale(value: Int, percent: Int, from: Int = 100): Int {
        require(from in listOf(70, 100, 130) && percent in listOf(70, 100, 130))
        return ((value.toLong() * percent + from / 2) / from).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    }

    /** A model-generated label can itself contain private nutrition or notes. */
    fun publicLabel(meal: String): String = when (meal.trim()) {
        "早餐", "午餐", "晚餐", "點心", "宵夜", "飲料" -> meal.trim()
        else -> "這一餐"
    }
}
