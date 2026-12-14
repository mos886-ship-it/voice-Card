package com.example.voiceai.talkcore

/**
 * 錄音明細頁（補齊 8 頁的 data-screen="recdetail"）要顯示的內容，從一份錄音報告（Markdown）與逐字稿整理出來。
 * Android 與 iOS 共用：報告格式兩邊一樣（## 摘要／## 重點／## 結論 / 決定／## 待辦事項，逐字稿每行「[mm:ss] 說話者X：內容」）。
 * 沒有的內容就是空的，畫面顯示「--」或「待補」，不另外編。
 */
object RecDetail {
    data class Todo(val decision: Boolean, val text: String, val sub: String?)
    data class Line(val time: String?, val seconds: Int?, val speaker: String?, val text: String)
    data class Content(val summary: List<String>, val todos: List<Todo>, val transcript: List<Line>) {
        val speakers: Int get() = transcript.mapNotNull { it.speaker }.distinct().size
    }

    private val SUMMARY = setOf("摘要", "summary", "요약")
    private val POINTS = setOf("重點", "key points", "핵심 내용", "討論重點", "discussion", "논의 내용")
    private val DECISIONS = setOf("結論 / 決定", "conclusions / decisions", "결론 / 결정", "決議事項", "decisions", "결정 사항")
    private val TODOS = setOf("待辦事項", "待办事项", "action items", "할 일")
    private val NONE = setOf("無", "无", "none", "n/a", "없음", "해당 없음")
    private val BLANK_CELL = setOf("", "-", "—", "未指定", "未提及", "unassigned", "not specified", "미지정")

    private fun isNone(s: String) = s.trim().trimEnd('.', '。').lowercase() in NONE
    private fun clean(s: String) = s.replace("**", "").trim()

    /** 報告切成「章節標題（小寫）→ 內容行」。 */
    private fun sections(markdown: String): Map<String, List<String>> {
        val out = linkedMapOf<String, MutableList<String>>()
        var cur: MutableList<String>? = null
        for (raw in markdown.lines()) {
            val t = raw.trim()
            if (t.startsWith("#")) { cur = out.getOrPut(clean(t.trimStart('#')).trim('*').trim().lowercase()) { mutableListOf() }; continue }
            if (t.isNotEmpty() && t != "---") cur?.add(t)
        }
        return out
    }

    private fun bullets(lines: List<String>): List<String> = lines.mapNotNull { l ->
        val m = Regex("^([-*•]|\\d+[.、)])\\s*(.+)").find(l) ?: return@mapNotNull null
        clean(m.groupValues[2]).takeUnless { it.isEmpty() || isNone(it) }
    }

    /** 摘要段落拆成句子（沒有條列的「重點」時用）。 */
    private fun sentences(lines: List<String>): List<String> =
        lines.filterNot { it.startsWith("|") || isNone(it) }.joinToString("").split(Regex("(?<=[。！？!?])"))
            .map { clean(it) }.filter { it.isNotEmpty() }

    fun parse(markdown: String?, transcript: String?): Content {
        val sec = markdown?.let(::sections).orEmpty()
        fun pick(keys: Set<String>) = sec.filterKeys { it in keys }.values.flatten()
        val summary = bullets(pick(POINTS)).ifEmpty { sentences(pick(SUMMARY)) }
        val decisions = (bullets(pick(DECISIONS)).ifEmpty { sentences(pick(DECISIONS)) }).map { Todo(true, it, null) }
        val todos = mutableListOf<Todo>()
        var header = false
        for (l in pick(TODOS)) {
            if (l.startsWith("|")) {
                val cells = l.trim('|').split('|').map { clean(it).trim('*').trim() }
                if (cells.all { c -> c.isEmpty() || c.all { it == '-' || it == ':' || it == ' ' } }) continue
                if (!header) { header = true; continue }
                val task = cells.getOrNull(0).orEmpty()
                if (task.isEmpty() || isNone(task)) continue
                val sub = listOfNotNull(cells.getOrNull(1), cells.getOrNull(2)).filterNot { it.lowercase() in BLANK_CELL || isNone(it) }
                todos += Todo(false, task, sub.joinToString(" · ").ifEmpty { null })
            } else bullets(listOf(l)).forEach { todos += Todo(false, it, null) }
        }
        return Content(summary, decisions + todos, lines(transcript))
    }

    /** 逐字稿一行：`[mm:ss] 說話者A：內容`、`[h:mm:ss] 內容` 或只有內容。 */
    fun lines(transcript: String?): List<Line> = transcript.orEmpty().lines().mapNotNull { raw ->
        var rest = raw.trim()
        if (rest.isEmpty()) return@mapNotNull null
        var time: String? = null
        Regex("^\\[(\\d{1,2}:\\d{2}(:\\d{2})?)]\\s*").find(rest)?.let { m -> time = m.groupValues[1]; rest = rest.substring(m.range.last + 1) }
        var speaker: String? = null
        val colon = rest.indexOfFirst { it == '：' || it == ':' }
        if (colon in 1..12) { speaker = rest.substring(0, colon).trim(); rest = rest.substring(colon + 1).trim() }
        Line(time, time?.let(::seconds), speaker, rest)
    }

    fun seconds(stamp: String): Int? {
        val p = stamp.split(':').map { it.toIntOrNull() ?: return null }
        return when (p.size) { 2 -> p[0] * 60 + p[1]; 3 -> p[0] * 3600 + p[1] * 60 + p[2]; else -> null }
    }

    /** 進度條下的時間：00:00、42:00、1:02:03。 */
    fun clock(sec: Int): String {
        val s = sec.coerceAtLeast(0)
        return if (s >= 3600) "${s / 3600}:${pad(s / 60 % 60)}:${pad(s % 60)}" else "${pad(s / 60)}:${pad(s % 60)}"
    }
    private fun pad(n: Int) = n.toString().padStart(2, '0')

    /** 播到第幾秒時亮哪一句（最後一句開始時間 ≤ 目前位置）；沒有就 -1。 */
    fun activeLine(lines: List<Line>, sec: Int): Int = lines.indexOfLast { it.seconds != null && it.seconds <= sec }

    /** 波形：把音量包絡縮成 n 根（0..1），讓最大那根到 1。沒有音量資料就回空的（畫面不畫假波形）。 */
    fun bars(levels: List<Float>, n: Int): List<Float> {
        if (levels.isEmpty() || n <= 0) return emptyList()
        val out = List(n) { i ->
            val a = i * levels.size / n; val b = maxOf(a + 1, (i + 1) * levels.size / n)
            levels.subList(a, minOf(b, levels.size)).maxOrNull() ?: 0f
        }
        val max = out.maxOrNull()?.takeIf { it > 0f } ?: return List(n) { 0f }
        return out.map { it / max }
    }
}
