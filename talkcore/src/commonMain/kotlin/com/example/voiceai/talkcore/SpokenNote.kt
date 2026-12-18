package com.example.voiceai.talkcore

data class SpokenNote(val category:String,val text:String) {
    val mealName: String? get() = if (category != "飲食") null else when {
        Regex("早餐|breakfast|아침", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "早餐"
        Regex("午餐|lunch|점심", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "午餐"
        Regex("晚餐|dinner|저녁", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "晚餐"
        else -> "點心"
    }
    val explicitKcal: Int? get() {
        if (category != "飲食") return null
        return Regex("""(?<![0-9.,])([0-9]{1,5})\s*(?:大卡|千卡|kcal|卡路里)""", RegexOption.IGNORE_CASE)
            .findAll(text).singleOrNull()?.groupValues?.get(1)?.toIntOrNull()
    }

    companion object {
        val categories=listOf("飲食","待辦","血壓","行程","想法")
        fun parse(text:String):List<SpokenNote> {
            val rules=listOf(
                "血壓" to Regex("血壓|收縮壓|舒張壓|血压|blood pressure|혈압",RegexOption.IGNORE_CASE),
                "待辦" to Regex("待辦|提醒|記得|別忘|明天要|提醒我|remember|remind|알림",RegexOption.IGNORE_CASE),
                "飲食" to Regex("早餐|午餐|晚餐|點心|吃了|食咗|大卡|熱量|卡路里|breakfast|lunch|dinner|kcal|아침|점심|저녁",RegexOption.IGNORE_CASE),
                "行程" to Regex("行程|開會|回診|約會|會議|appointment|meeting|회의",RegexOption.IGNORE_CASE))
            val notes=mutableListOf<SpokenNote>()
            for(part in text.split(Regex("[。！？；;，、\n]+")).map{it.trim()}.filter{it.isNotEmpty()}){
                val category=rules.firstOrNull{it.second.containsMatchIn(part)}?.first
                if(notes.isNotEmpty() && (category==null || category==notes.last().category)){
                    val prev=notes.removeAt(notes.lastIndex)
                    notes+=prev.copy(text=prev.text+"，"+part)
                }else notes+=SpokenNote(category ?: "想法",part)
            }
            return notes
        }
    }
}
