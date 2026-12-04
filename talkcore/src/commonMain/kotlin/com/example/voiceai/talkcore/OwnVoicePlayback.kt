package com.example.voiceai.talkcore

/** Correlates an optional synthetic voice reply with a single final translated chat line. */
data class OwnVoiceLine(
    val roomId: String,
    val speakerId: String,
    val messageId: String,
    val targetLanguage: String,
    val revision: Int,
) {
    companion object {
        const val VERSION = 1
        const val WAIT_MS = 1_500L

        fun modelLanguage(tag: String): String? = when (tag.trim().lowercase().substringBefore('-')) {
            "zh", "cmn" -> "zh"
            "en" -> "en"
            "ko" -> "ko"
            else -> null
        }
    }
}

data class OwnVoiceAsset(val version: Int, val line: OwnVoiceLine, val audioId: String)

/** Call on the playback queue's owner thread. Whichever path wins can start exactly once. */
class OwnVoicePlayback(private val line: OwnVoiceLine, private val enqueuedAtMs: Long) {
    private var chosen = false

    fun accept(asset: OwnVoiceAsset, nowMs: Long): Boolean {
        if (chosen || nowMs - enqueuedAtMs !in 0 until OwnVoiceLine.WAIT_MS ||
            asset.version != OwnVoiceLine.VERSION || asset.line != line || asset.audioId.isBlank()) return false
        chosen = true
        return true
    }

    fun fallback(): Boolean {
        if (chosen) return false
        chosen = true
        return true
    }
}
