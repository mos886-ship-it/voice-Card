package com.example.voiceai.talkcore

/** Final segments are attributed to the authenticated call peer, not to a name in the packet. */
object VideoCaptionHistory {
    const val MAX_TEXT = 500
    const val MAX_LINES = 12
    private val language = Regex("[a-zA-Z]{2,8}(?:-[a-zA-Z0-9]{1,8}){0,4}")

    data class Line(val speaker: String?, val caption: DirectChatPacket.Caption, val receivedAtMs: Long = 0L)

    fun validLanguage(tag: String): Boolean = language.matches(tag)

    fun append(lines: List<Line>, line: Line): List<Line> {
        if (lines.any { it.speaker == line.speaker && it.caption.id == line.caption.id }) return lines
        return (lines + line).takeLast(MAX_LINES)
    }

    /** Recognizer segments can contain multiple sentences. Use the same punctuation rules as live translation. */
    fun segments(text: String): List<String> = buildList {
        var rest = text.trim()
        while (rest.isNotEmpty()) {
            val split = CaptionChunker.split(rest)
            val sentence = split?.first ?: rest
            if (sentence.length <= MAX_TEXT) {
                add(sentence)
                rest = split?.second.orEmpty()
            } else {
                val boundary = sentence.lastIndexOf(' ', MAX_TEXT).takeIf { it >= MAX_TEXT / 2 }
                    ?: if (sentence[MAX_TEXT - 1] in '\uD800'..'\uDBFF') MAX_TEXT - 1 else MAX_TEXT
                add(rest.substring(0, boundary))
                rest = rest.substring(boundary).trimStart()
            }
        }
    }
}
