package com.example.voiceai.talkcore

enum class JoinInputKind { FRIEND_ID, PRODUCT_INVITE, PRODUCT_HOME, HOST_PAIRING, INVALID }

class JoinInputResult(val kind: JoinInputKind, val friendId: String = "", val inviteCode: String = "") {
    override fun toString() = "JoinInputResult(kind=$kind)"
}

/** Product invitations never carry private-host settings. No platform URL parser differences. */
object JoinInput {
    const val PRODUCT_HOME = "https://bluemagpie.app/"
    private val friend = Regex("[A-Z0-9]{4}-?[A-Z0-9]{4}")
    private val invitation = Regex("https://chat[.]bluemagpie[.]app/invite[?]code=([A-Za-z0-9_-]{16,128})")

    fun parse(value: String): JoinInputResult {
        val raw = value.trim()
        if (raw.length > 2048 || raw.any { it.code < 32 }) return JoinInputResult(JoinInputKind.INVALID)
        val upper = raw.uppercase()
        if (friend.matches(upper)) {
            val id = upper.replace("-", "")
            return JoinInputResult(JoinInputKind.FRIEND_ID, id.take(4) + "-" + id.drop(4))
        }
        if (raw == PRODUCT_HOME || raw == PRODUCT_HOME.dropLast(1)) return JoinInputResult(JoinInputKind.PRODUCT_HOME)
        invitation.matchEntire(raw)?.let { return JoinInputResult(JoinInputKind.PRODUCT_INVITE, inviteCode = it.groupValues[1]) }
        val lower = raw.lowercase()
        if (lower.startsWith("dylan://pair?") || lower.startsWith("dylan-play://pair?") ||
            lower.startsWith("dylan-chat://pair?") || lower.startsWith("dylan-local://pair?") ||
            lower.startsWith("dylan-play-chat://pair?") ||
            (lower.startsWith("https://") && lower.contains("/join") && lower.contains("#c="))) {
            return JoinInputResult(JoinInputKind.HOST_PAIRING)
        }
        return JoinInputResult(JoinInputKind.INVALID)
    }
}
