package com.example.voiceai.talkcore

/**
 * 边说边切句：辨识器常常要等人停很久才给一句，一口气说很长就要等很久才翻。主要靠停顿切；这里是标点与太长的备用切法。
 * 还在说的文字里出现句号、问号…就把前面切成一句；没有标点但太长（中日韩约 40 字、其他约 20 个字，只在一直没停顿时才会用到）
 * 就在逗号或空白处切，最后几个字留着（辨识器还可能改）。
 */
object CaptionChunker {
    private const val ENDS = "。！？!?"
    private const val SOFT = "，、,："
    private val abbreviation = Regex("""(?i)(?:\b(?:Mr|Mrs|Ms|Dr|Prof|Sr|Jr|St|vs|etc)|\b(?:[A-Z]\.)+[A-Z])$""")

    private fun isCjk(ch: Char) = ch in '぀'..'ヿ' || ch in '㐀'..'鿿' || ch in '가'..'힯' || ch in '豈'..'﫿'
    private fun cjk(s: String) = s.count { isCjk(it) } * 2 > s.count { it.isLetterOrDigit() }

    /** 已经切出去的前段 [cut] 拿掉，回传剩下的；辨识器改了前面的字（开头对不上）就照字数略过。 */
    fun remainder(t: String, cut: String): String {
        if (cut.isEmpty()) return t.trim()
        if (t.startsWith(cut)) return t.substring(cut.length).trimStart(' ', *SOFT.toCharArray(), *ENDS.toCharArray()).trim()
        var k = cut.count { it.isLetterOrDigit() }
        var i = 0
        while (i < t.length && k > 0) { if (t[i].isLetterOrDigit()) k--; i++ }
        return t.substring(i).trimStart(' ', *SOFT.toCharArray(), *ENDS.toCharArray()).trim()
    }

    /** 切完以后的「已切前段」：尽量是辨识结果 [t] 的开头原文（下次比对用）。 */
    fun newCut(t: String, cut: String, piece: String, after: String): String {
        val tt = t.trimEnd()
        return if (after.isNotEmpty() && tt.endsWith(after)) tt.substring(0, tt.length - after.length) else cut + piece
    }

    /** 要切的话回传 (切出去的一句, 剩下还在说的)；不用切回 null。[rest] 是原文的尾段（切点前后都照原文）。 */
    fun split(rest: String): Pair<String, String>? {
        // 1) 句尾标点：后面还有字（标点后面的字表示这句真的说完了），前段至少 4 个字
        var at = -1
        for (i in rest.indices) {
            val c = rest[i]
            val end = c in ENDS || (c == '.' && rest.getOrNull(i + 1)?.isWhitespace() == true &&
                !abbreviation.containsMatchIn(rest.substring(0, i)))
            if (end && i + 1 < rest.length && rest.substring(i + 1).any { it.isLetterOrDigit() } &&
                rest.substring(0, i).count { it.isLetterOrDigit() } >= 4) {
                at = i
                while (rest.getOrNull(at + 1)?.let { it in ".${ENDS}”’\"')」』" } == true) at++
                break
            }
        }
        if (at >= 0) return rest.substring(0, at + 1).trim() to rest.substring(at + 1).trimStart()
        // 2) 太长：在逗号 / 空白处切，最后几个字留着
        val asian = cjk(rest)
        val letters = rest.count { it.isLetterOrDigit() }
        if (asian) {
            if (letters < 40) return null
            val limit = rest.length - 6
            val soft = (limit - 1 downTo 8).firstOrNull { rest[it] in SOFT }
            val cutAt = soft?.plus(1) ?: wordSafeCut(rest, limit)
            return rest.substring(0, cutAt).trim() to rest.substring(cutAt).trimStart()
        } else {
            val words = rest.trim().split(Regex("\\s+"))
            if (words.size < 20) return null
            // 留最后 3 个字；前面有逗号就在逗号切
            val keepFrom = words.size - 3
            val commaWord = (keepFrom - 1 downTo 4).firstOrNull { words[it].lastOrNull()?.let { c -> c in SOFT } == true }
            val n = (commaWord?.plus(1)) ?: keepFrom
            val head = words.take(n).joinToString(" ")
            val idx = rest.indexOf(head).takeIf { it >= 0 } ?: return null
            val end = idx + head.length
            return rest.substring(0, end).trim() to rest.substring(end).trimStart()
        }
    }

    // 没有逗号时，不要把词切成两半（「上班所|以早点」）：先找连接词前面，再找空白（韩文）、句尾语气词／日文助词后面。
    private val CONNECTIVES = listOf(
        "所以", "但是", "可是", "不過", "不过", "然後", "然后", "因為", "因为", "而且", "如果", "還有", "还有",
        "接著", "接着", "後來", "后来", "另外", "就是說", "就是说", "或者", "雖然", "虽然", "於是", "于是",
    )
    private const val PARTICLES = "了吧呢嗎吗啊呀喔哦啦耶囉嘛ねよはがをにでともへ"
    private const val LOOK_BACK = 15

    /** 在 [limit] 前面（最多往回 [LOOK_BACK] 个字、至少留 8 个字）找不会切断词的位置；找不到就照 [limit]。 */
    internal fun wordSafeCut(rest: String, limit: Int): Int {
        val lo = maxOf(8, limit - LOOK_BACK)
        if (lo > limit) return limit
        (limit downTo lo).firstOrNull { i -> CONNECTIVES.any { rest.startsWith(it, i) } }?.let { return it }
        (limit downTo lo).firstOrNull { i -> rest[i - 1].isWhitespace() }?.let { return it }
        (limit downTo lo).firstOrNull { i ->
            rest[i - 1] in PARTICLES && CONNECTIVES.none { c -> c.length > 1 && rest.startsWith(c, i - 1) } && rest[i] !in PARTICLES
        }?.let { return it }
        return limit
    }

    /** A final callback sometimes adds just a sentence terminator to an already committed partial. */
    fun lateEnding(finalText: String, committed: String): String? {
        if (committed.isEmpty() || !finalText.startsWith(committed)) return null
        return finalText.substring(committed.length).trim().takeIf { ending ->
            ending.isNotEmpty() && ending.all { it in ".${ENDS}”’\"')」』" }
        }
    }
}

