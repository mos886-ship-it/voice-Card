package com.example.voiceai.talkcore

/**
 * 今天頁與通知的活動卡片（V2_MODULE_ARCHITECTURE 第 4 節 `cards`）。
 * 外殼不認識模組欄位：只把各活動的模組卡片與服務卡（爬梯子・骰子）收起來排好，文字由 [CardText] 組。
 */
data class TodayCard(val event: Int?, val group: Int, val title: String, val day: Long, val card: ModuleCard) {
    /** 通知去重用：同一場活動（或群組）的同一種卡。卡片消失後再出現（例如下一輪輪到你）會再通知。 */
    val alertId get() = (event?.toString() ?: "g$group")+":${card.module}:${card.key}"
}

/**
 * 這個人看得到、還沒結束或取消（開放、已成團、進行中）的活動卡片：急件在前，再依日期、活動編號；同一場活動內照模組給的順序。
 * 抽籤沒開過時的 draw.card.idle 不列（沒有要做的事）。
 * 群組常駐模組（例如家庭平安 safety）：只列這個人所在、而且已經有該模組資料的群組；event 為 null，title 是群組名稱，排在活動之後。
 */
fun V2Workspace.todayCards(actor: Int, now: Long): List<TodayCard> {
    val out = mutableListOf<TodayCard>()
    for (e in visible(actor)) {
        if (e.phase == V2Phase.DONE || e.phase == V2Phase.CANCELLED) continue
        val view = EventView.of(e)
        fun add(cards: List<ModuleCard>) = cards.forEach { out += TodayCard(e.id,e.group,e.title,e.day,it) }
        add(e.info.module.cardsOf(view,e.data,actor,now))
        if (e.drawEnabled && DrawModule.id in e.features)
            add(DrawModule.cards(view,e.draw,actor,now).filter { it.key != "draw.card.idle" })
    }
    for (g in groups) {
        if (actor !in g.members) continue
        for (m in ActivityModules.groupFeatures) {
            val stored = groupModules[g.id]?.get(m.id) ?: continue
            m.cardsOf(GroupView.of(g),stored,actor).forEach { out += TodayCard(null,g.id,g.name,Long.MAX_VALUE,it) }
        }
    }
    return out.withIndex().sortedWith(compareBy<IndexedValue<TodayCard>>({ !it.value.card.urgent },{ it.value.day },{ it.value.event ?: Int.MAX_VALUE },{ it.index }))
        .map { it.value }
}

/**
 * 要發系統通知的急件卡。sent＝上次記下的已通知代號；回傳（這次新發的卡, 要記下的代號）。
 * 記下的只留目前仍是急件的卡，所以處理完（投了、繳了、擲了）再出現時會再通知一次。
 */
fun V2Workspace.alerts(actor: Int, now: Long, sent: Set<String>): Pair<List<TodayCard>,Set<String>> {
    val urgent = todayCards(actor,now).filter { it.card.urgent }.distinctBy { it.alertId }
    return urgent.filter { it.alertId !in sent } to urgent.map { it.alertId }.toSet()
}

@Suppress("UNCHECKED_CAST")
private fun ActivityModule<*>.cardsOf(e: EventView, stored: StoredModule?, viewer: Int, now: Long): List<ModuleCard> {
    val m = this as ActivityModule<Any?>
    val d = stored?.let { V2Migration.read(m,it) } ?: m.empty()
    return m.cards(e,d,viewer,now)
}

@Suppress("UNCHECKED_CAST")
private fun GroupModule<*>.cardsOf(g: GroupView, stored: StoredModule, viewer: Int): List<ModuleCard> {
    require(stored.module == id)
    val m = this as GroupModule<Any?>
    return m.cards(g,m.decode(stored.detail,stored.version),viewer)
}

/**
 * 卡片文字：回傳繁中樣板（strings.json 的鍵，{0}{1}… 依序填）與參數；不認得的鍵回 null（畫面略過）。
 * name：人代號 → 名字；clock：毫秒 → 時間字（各平台依語言格式化）。
 */
object CardText {
    fun of(c: ModuleCard, name: (Int) -> String, clock: (Long) -> String): Pair<String,List<String>>? {
        val a = c.args
        fun t(i: Int) = a.getOrNull(i)?.toLongOrNull()?.let(clock) ?: ""
        val ladder = a.getOrNull(0) == "ladder"
        val hike = a.getOrNull(0) == "hike"
        return when (c.key) {
            "draw.card.your_turn" -> (if (ladder) "輪到你爬梯子" else "輪到你擲骰子") to emptyList()
            "draw.card.waiting" -> (if (ladder) "爬梯子：{0}／{1} 人完成，{2} 截止" else "擲骰子：{0}／{1} 人完成，{2} 截止") to listOf(a[1],a[2],t(3))
            "draw.card.result" -> {
                val text = if (ladder) a[2].split(',').filter { it.isNotEmpty() }.joinToString("、") {
                    val who = it.substringBefore(':').toIntOrNull()?.let(name) ?: ""
                    "$who → ${it.substringAfter(':')}"
                } else a[2].split(',').mapNotNull { it.toIntOrNull()?.let(name) }.joinToString(" > ")
                (if (ladder) "爬梯子第 {0} 次結果：{1}" else "擲骰子第 {0} 次順序：{1}") to listOf(a[1],text)
            }
            "badminton.card.score" -> "羽球比分 {0}：{1}，局數 {2}：{3}，{4} 方發球" to a
            "badminton.card.final" -> "羽球比賽結束，局數 {0}：{1}" to a
            "golf.card.leader" -> {
                val p = a[0].toInt()
                "高爾夫領先 {0}，{1} 桿（{2} 洞）" to listOf("${'A' + p / 4}${p % 4 + 1}",a[1],a[2])
            }
            "track.card.arrived" -> (if (hike) "登山：已到達集合點" else "騎乘：已到達集合點") to emptyList()
            "track.card.reading" -> (if (hike) "登山：已走 {0} 公尺，時速 {1}，離集合點 {2} 公尺" else "騎乘：已騎 {0} 公尺，時速 {1}，離集合點 {2} 公尺") to a.drop(1)
            "care.card.confirm" -> "有 {0} 筆醫囑等你確認" to a
            "care.card.duty" -> "你的分工：{0}" to a
            "care.card.queue" -> "看診號 {0}，目前 {1} 號，前面還有 {2} 位" to a
            "care.card.orders" -> "已確認 {0} 筆醫囑" to a
            "custom.card.report_me" -> "你還沒回報平安" to emptyList()
            "custom.card.reported" -> "一小時內 {0}／{1} 人回報平安" to a
            "dinner.card.vote_me" -> "點餐投票還差你，可選 {0} 道" to a
            "dinner.card.vote" -> if (a[2].isEmpty()) "點餐投票 {0}／{1} 人已投" to a.take(2)
                                  else "點餐投票 {0}／{1} 人已投，{2} 截止" to listOf(a[0],a[1],t(2))
            "dinner.card.booking" -> "已訂位：{0}，{1} 位，保留到 {2}" to listOf(a[0],a[1],t(2))
            "dinner.card.unpaid" -> "聚餐每人 {0} 元，你還沒繳" to a
            "dinner.card.split" -> "聚餐費用 {0} 元，每人 {1} 元，已繳 {2}／{3} 人" to a
            "safety.card.self" -> if (a[0].isEmpty()) "你還沒回報平安" to emptyList() else "你上次回報平安：{0}" to listOf(t(0))
            "safety.card.report" -> "{0} 已回報平安：{1}" to listOf(a[0].toIntOrNull()?.let(name) ?: "",t(1))
            "safety.card.missing" -> "{0} 還沒回報平安" to listOf(a[0].toIntOrNull()?.let(name) ?: "")
            "safety.card.invite" -> "{0} 邀請你當家人，要不要分享平安" to listOf(a[0].toIntOrNull()?.let(name) ?: "")
            else -> null
        }
    }

    /** 所有樣板（給 strings.json 檢查用）。 */
    val templates = listOf("輪到你爬梯子","輪到你擲骰子","爬梯子：{0}／{1} 人完成，{2} 截止","擲骰子：{0}／{1} 人完成，{2} 截止",
        "爬梯子第 {0} 次結果：{1}","擲骰子第 {0} 次順序：{1}","羽球比分 {0}：{1}，局數 {2}：{3}，{4} 方發球","羽球比賽結束，局數 {0}：{1}",
        "高爾夫領先 {0}，{1} 桿（{2} 洞）","登山：已到達集合點","騎乘：已到達集合點",
        "登山：已走 {0} 公尺，時速 {1}，離集合點 {2} 公尺","騎乘：已騎 {0} 公尺，時速 {1}，離集合點 {2} 公尺",
        "有 {0} 筆醫囑等你確認","你的分工：{0}","看診號 {0}，目前 {1} 號，前面還有 {2} 位","已確認 {0} 筆醫囑",
        "你還沒回報平安","一小時內 {0}／{1} 人回報平安","點餐投票還差你，可選 {0} 道","點餐投票 {0}／{1} 人已投",
        "點餐投票 {0}／{1} 人已投，{2} 截止","已訂位：{0}，{1} 位，保留到 {2}","聚餐每人 {0} 元，你還沒繳",
        "聚餐費用 {0} 元，每人 {1} 元，已繳 {2}／{3} 人","你上次回報平安：{0}","{0} 已回報平安：{1}","{0} 還沒回報平安","{0} 邀請你當家人，要不要分享平安")
}
