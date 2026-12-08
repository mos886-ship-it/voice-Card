package com.example.voiceai.talkcore

import kotlin.concurrent.Volatile

/**
 * 遠距對話的回音比對（Android、iOS 共用）：雙方同時說話時麥克風一直開著，喇叭播出來的對方原聲／翻譯可能被自己的辨識器聽到。
 * 回音消除會消掉大部分；漏網的用文字比對：我這邊辨識出來的句子跟最近 20 秒播出來的很像，就當回音丟掉。
 */
object TalkEcho {
    const val WINDOW_MS = 20_000L
    const val THRESHOLD = 0.6
    const val MIN_CHARS = 4

    /** 最近播出來（或要播）的對方原文、翻譯（換整份清單寫入：兩個執行緒同時寫最多掉一筆，不會壞）。 */
    @Volatile private var heard: List<Pair<Long, String>> = emptyList()

    /** 記住一句要播出來的（對方原文或翻譯）。 */
    fun remember(text: String?, now: Long) {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return
        heard = (heard.filter { now - it.first < WINDOW_MS } + (now to t)).takeLast(40)
    }

    /** 我這句跟最近播出來的哪句很像（字的兩兩組合重疊 ≥ 60%）→ 回音。太短的（< 4 個字）不判斷，免得「好」「OK」被吃掉。 */
    fun isEcho(mine: String, now: Long): Boolean = isEcho(mine, now, since = now)

    /**
     * since＝我這句第一次出字的時間。真的回音一定是「對方那句先到、播出來、我才聽到」；
     * 對方那句比我這句開始得晚，表示兩支手機在同一個房間同時聽到同一個人說話（2026-12-08 Fold5＋13 Pro 同房測：
     * iPhone 自己說的全被當回音丟掉，只剩 Fold5 送來的），不算回音。
     */
    fun isEcho(mine: String, now: Long, since: Long): Boolean {
        val a = key(mine)
        if (a.length < MIN_CHARS) return false
        return heard.any { (at, t) -> now - at < WINDOW_MS && at <= since && similarity(a, key(t)) >= THRESHOLD }
    }

    fun clear() { heard = emptyList() }

    internal fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** 字的兩兩組合（bigram）重疊：0～1，用短的那句當分母（聽到一部分也算）。中文、英文都適用。 */
    fun similarity(a: String, b: String): Double {
        if (a.length < 2 || b.length < 2) return if (a == b) 1.0 else 0.0
        val x = a.windowed(2).groupingBy { it }.eachCount()
        val y = b.windowed(2).groupingBy { it }.eachCount()
        val common = x.entries.sumOf { (k, v) -> minOf(v, y[k] ?: 0) }
        return common.toDouble() / minOf(a.length - 1, b.length - 1)
    }
}
