package com.example.voiceai.talkcore

/** Keep a live ICE negotiation until it finishes or reaches its deadline. */
object DirectChatConnection {
    const val PHOTO_SEND_MS = 45_000L
    const val PHOTO_RECEIVE_MS = 55_000L
    private const val NEGOTIATION_MS = 32_000L
    private const val RETRY_BACKOFF_MS = 3_000L

    fun canReplace(open: Boolean, failed: Boolean, ageMs: Long): Boolean =
        !open && ageMs >= if (failed) RETRY_BACKOFF_MS else NEGOTIATION_MS

    fun acceptsOffer(self: String, peer: String, offering: Boolean, open: Boolean, failed: Boolean, ageMs: Long): Boolean =
        !open && (failed || canReplace(open, false, ageMs) || offering && self > peer)
}
