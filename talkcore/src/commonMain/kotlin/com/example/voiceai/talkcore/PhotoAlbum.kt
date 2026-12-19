package com.example.voiceai.talkcore

/**
 * 聊天室的照片相簿（使用者 2026-12-08，照 Kakao）：同一個人一次送好幾張，聊天室只顯示一個方格泡泡，
 * 點進去左右滑看每一張。Android、iOS 都照這份分組與排版。
 */
object PhotoAlbum {
    /** 同一個人連續的照片，前後相隔在這個時間內就算同一次送的。 */
    const val WINDOW_MS = 60_000L

    /** 聊天室的一列：[photo] 是不是照片、[recalled] 收回的照片不併。 */
    data class Spot(val from: String, val at: Long, val photo: Boolean, val recalled: Boolean = false)

    /** 要合成相簿的列（index 範圍，照時間排好的列表），兩張以上才算。 */
    fun groups(rows: List<Spot>): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var start = -1
        fun close(end: Int) { if (start >= 0 && end - start >= 1) out += start..end; start = -1 }
        for (i in rows.indices) {
            val r = rows[i]
            val prev = rows.getOrNull(i - 1)
            val joins = start >= 0 && r.photo && !r.recalled && prev != null &&
                prev.from == r.from && r.at - prev.at in 0..WINDOW_MS
            if (joins) continue
            close(i - 1)
            if (r.photo && !r.recalled) start = i
        }
        close(rows.size - 1)
        return out
    }

    /** 方格每一行幾張：一行 3 張，剩 1 張時最後兩行改 2＋2，剩 2 張最後一行 2 張（14 → 3,3,3,3,2；4 → 2,2）。 */
    fun rows(count: Int): List<Int> = when {
        count <= 0 -> emptyList()
        count <= 3 -> listOf(count)
        count == 4 -> listOf(2, 2)
        count % 3 == 0 -> List(count / 3) { 3 }
        count % 3 == 2 -> List(count / 3) { 3 } + 2
        else -> List(count / 3 - 1) { 3 } + listOf(2, 2)
    }

    /**
     * LINE 式的相簿排法（Dylan 2026-12-19 指定照 LINE）：一次最多 2 欄，剩 1 張時最後一列是單張橫幅
     * （3 → 2,1；5 → 2,2,1；4 → 2,2）。單張那一列橫跨整個泡泡寬度、高度約 0.66 倍寬（見 AccountConversation）。
     */
    fun lineRows(count: Int): List<Int> = when {
        count <= 0 -> emptyList()
        count % 2 == 0 -> List(count / 2) { 2 }
        else -> List(count / 2) { 2 } + 1
    }
}
