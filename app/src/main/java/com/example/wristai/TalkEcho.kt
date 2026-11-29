package com.example.wristai

/**
 * 遠距對話的回音比對：雙方同時說話時麥克風一直開著，喇叭播出來的對方原聲／翻譯可能被自己的辨識器聽到。
 * 回音消除會消掉大部分；漏網的用文字比對：我這邊辨識出來的句子跟最近 20 秒播出來的很像，就當回音丟掉。
 */
object TalkEcho {
    /** 最近 20 秒播出來（或要播）的對方原文、翻譯：我這邊辨識出一樣的字就是回音。 */
    private val heard = java.util.concurrent.ConcurrentLinkedDeque<Pair<Long, String>>()

    fun remember(text: String?) {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return
        val now = System.currentTimeMillis()
        heard.addLast(now to t)
        while (heard.size > 40 || (heard.peekFirst()?.first ?: now) < now - 20_000) heard.pollFirst() ?: break
    }

    /** 我這句跟最近播出來的哪句很像（字的兩兩組合重疊 ≥ 60%）→ 回音。太短的（< 4 個字）不判斷，免得「好」「OK」被吃掉。 */
    fun isEcho(mine: String, now: Long = System.currentTimeMillis()): Boolean {
        val a = echoKey(mine)
        if (a.length < 4) return false
        return heard.any { (at, t) -> now - at < 20_000 && similarity(a, echoKey(t)) >= 0.6 }
    }

    internal fun echoKey(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** 字的兩兩組合（bigram）的 Dice 係數：0～1。中文、英文都適用。 */
    internal fun similarity(a: String, b: String): Double {
        if (a.length < 2 || b.length < 2) return if (a == b) 1.0 else 0.0
        val x = a.windowed(2).groupingBy { it }.eachCount()
        val y = b.windowed(2).groupingBy { it }.eachCount()
        val common = x.entries.sumOf { (k, v) -> minOf(v, y[k] ?: 0) }
        // 我這句可能只辨識到對方那句的一部分：用短的那句當分母
        return common.toDouble() / minOf(a.length - 1, b.length - 1)
    }


    fun clear() = heard.clear()

    /** 測試用：直接放一句「播出來的」，時間自己給。 */
    internal fun rememberAt(at: Long, text: String) { heard.addLast(at to text) }
}
