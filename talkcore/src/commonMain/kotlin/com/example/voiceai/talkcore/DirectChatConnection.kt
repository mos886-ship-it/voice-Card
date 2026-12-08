package com.example.voiceai.talkcore

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

class DirectChatRelay(val url: String, val username: String, val password: String)

/** Keep a live ICE negotiation until it finishes or reaches its deadline. */
object DirectChatConnection {
    const val PHOTO_SEND_MS = 45_000L
    const val PHOTO_RECEIVE_MS = 55_000L
    private const val NEGOTIATION_MS = 32_000L
    private const val RETRY_BACKOFF_MS = 3_000L
    /** 對方送來新的 offer 時，現有連線已嘗試這麼久還沒連上就讓給新的（2026-12-06 實機：舊的一直 checking，擋掉新的白等 33 秒）。 */
    private const val STALE_OFFER_MS = 10_000L

    /** 中繼網址：`turns:`（TLS）或一般 `turn:`（2026-12-07 使用者選：主機還沒網域，先用 IP 的 turn: 3479；媒體本身有 DTLS-SRTP 端對端加密）。 */
    private val RELAY_URL = Regex("""turns?:[A-Za-z0-9.-]+:[0-9]{1,5}(?:\?transport=(?:udp|tcp))?""")

    fun relayFromPoll(response: String): DirectChatRelay? {
        val envelope = runCatching { Json.parseToJsonElement(response) as? JsonObject }.getOrNull()
        val relay = envelope?.get("relay") as? JsonObject ?: return null
        fun string(key: String) = (relay[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        val url = string("url")?.takeIf { it.matches(RELAY_URL) } ?: return null
        val username = string("username")?.takeIf { it.length in 1..150 } ?: return null
        val password = string("password")?.takeIf { it.length in 1..128 } ?: return null
        return DirectChatRelay(url, username, password)
    }

    fun canReplace(open: Boolean, failed: Boolean, ageMs: Long): Boolean =
        !open && ageMs >= if (failed) RETRY_BACKOFF_MS else NEGOTIATION_MS

    fun acceptsOffer(self: String, peer: String, offering: Boolean, open: Boolean, failed: Boolean, ageMs: Long): Boolean =
        !open && (failed || ageMs >= STALE_OFFER_MS || offering && self > peer)
}
