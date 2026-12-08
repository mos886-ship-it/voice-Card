package com.example.voiceai.talkcore

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Direct data channel messages. None of these payloads belong in the host signaling API. */
sealed interface DirectChatPacket {
    data class Photo(val id: String, val index: Int, val count: Int, val base64: String) : DirectChatPacket
    data class PhotoOffer(val id: String, val preview: String? = null) : DirectChatPacket
    data class PhotoFetch(val id: String) : DirectChatPacket
    data class PhotoReady(val id: String) : DirectChatPacket
    data class Ack(val id: String) : DirectChatPacket
    data class Position(val latitude: Double, val longitude: Double, val measuredAt: Long, val remainingMs: Long, val session: String? = null) : DirectChatPacket
    data class Spot(val id: String, val latitude: Double, val longitude: Double, val measuredAt: Long) : DirectChatPacket
    data class SpotAck(val id: String) : DirectChatPacket
    data object StopLocation : DirectChatPacket
    data class Reaction(val id: String, val nonce: String) : DirectChatPacket
    data class Caption(val id: String, val lang: String, val text: String) : DirectChatPacket
    data class Board(val event: VideoBoardEvent) : DirectChatPacket
    data object JoinVideo : DirectChatPacket
    data object LeaveVideo : DirectChatPacket

    fun encode(): String = buildJsonObject {
        when (val packet = this@DirectChatPacket) {
            is Photo -> {
                put("t", "photo")
                put("id", packet.id)
                put("i", packet.index)
                put("n", packet.count)
                put("d", packet.base64)
            }
            is PhotoOffer -> { put("t", "photo_offer"); put("id", packet.id); packet.preview?.let { put("preview", it) } }
            is PhotoFetch -> { put("t", "photo_fetch"); put("id", packet.id) }
            is PhotoReady -> { put("t", "photo_ready"); put("id", packet.id) }
            is Ack -> {
                put("t", "photo_ack")
                put("id", packet.id)
            }
            is Position -> {
                put("t", "gps")
                put("lat", packet.latitude)
                put("lon", packet.longitude)
                put("at", packet.measuredAt)
                put("remaining", packet.remainingMs)
                packet.session?.let { put("session", it) }
            }
            is Spot -> {
                put("t", "gps_spot")
                put("id", packet.id)
                put("lat", packet.latitude)
                put("lon", packet.longitude)
                put("at", packet.measuredAt)
            }
            is SpotAck -> {
                put("t", "gps_spot_ack")
                put("id", packet.id)
            }
            is Reaction -> { put("t", "video_react"); put("r", packet.id); put("id", packet.nonce) }
            is Caption -> { put("t", "video_caption"); put("id", packet.id); put("lang", packet.lang); put("text", packet.text) }
            is Board -> { put("t", "video_board"); packet.event.writeTo(this) }
            StopLocation -> put("t", "gps_end")
            JoinVideo -> put("t", "video_join")
            LeaveVideo -> put("t", "video_leave")
        }
    }.toString()

    companion object {
        const val PREVIEW_BASE64_LIMIT = 2_400
        const val CHUNK_BYTES = 9_000
        /** 收到的聊天照片長邊上限（像素）。iOS 傳最大 1200、Android 傳 768；收件端都要接受到這麼大（2026-12-07：Android 只收 768 → iPad 的照片全被丟）。 */
        const val MAX_RECEIVED_EDGE = 2_048
        const val MAX_CHUNKS = 56
        const val MAX_PHOTO_BYTES = CHUNK_BYTES * MAX_CHUNKS
        const val SHARE_MS = 15 * 60_000L
        const val STALE_MS = 45_000L
        private const val MAX_BASE64 = 4 * ((CHUNK_BYTES + 2) / 3)
        private val photoId = Regex("[a-f0-9]{32}")

        fun validPhotoId(id: String): Boolean = photoId.matches(id)

        fun decode(text: String): DirectChatPacket? {
            // 外層長度放寬到兩倍：org.json（Android）會把 "/" 寫成 "\/"，滿的分段會超過 MAX_BASE64+256 被靜靜丟掉
            // （2026-12-07 實測：Android 送的滿分段約六成被丟，照片永遠湊不齊）。解析後 "d" 仍限 MAX_BASE64。
            if (text.length > 2 * MAX_BASE64 + 512) return null
            val obj = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
            fun field(key: String) = obj[key] as? JsonPrimitive
            fun id() = field("id")?.contentOrNull?.takeIf(::validPhotoId)
            return when (field("t")?.contentOrNull) {
                "photo_offer" -> id()?.let { PhotoOffer(it, field("preview")?.contentOrNull?.takeIf { value -> value.length in 1..PREVIEW_BASE64_LIMIT }) }
                "photo_fetch" -> id()?.let(::PhotoFetch)
                "photo_ready" -> id()?.let(::PhotoReady)
                "photo" -> {
                    val transferId = id() ?: return null
                    val count = field("n")?.intOrNull?.takeIf { it in 1..MAX_CHUNKS } ?: return null
                    val index = field("i")?.intOrNull?.takeIf { it in 0 until count } ?: return null
                    val data = field("d")?.contentOrNull?.takeIf { it.length in 1..MAX_BASE64 } ?: return null
                    Photo(transferId, index, count, data)
                }
                "photo_ack" -> id()?.let(::Ack)
                "gps", "gps_spot" -> {
                    val lat = field("lat")?.doubleOrNull?.takeIf { it in -90.0..90.0 } ?: return null
                    val lon = field("lon")?.doubleOrNull?.takeIf { it in -180.0..180.0 } ?: return null
                    val measured = field("at")?.longOrNull?.takeIf { it > 0 } ?: return null
                    if (field("t")?.contentOrNull == "gps_spot") {
                        Spot(id() ?: return null, lat, lon, measured)
                    } else {
                        val ttl = field("remaining")?.longOrNull?.takeIf { it in 1..SHARE_MS } ?: return null
                        Position(lat, lon, measured, ttl, field("session")?.contentOrNull?.takeIf(::validPhotoId))
                    }
                }
                "gps_spot_ack" -> id()?.let(::SpotAck)
                "gps_end" -> StopLocation
                "video_react" -> {
                    val reaction = field("r")?.contentOrNull?.takeIf { it in VideoReactions.ids } ?: return null
                    Reaction(reaction, id() ?: return null)
                }
                "video_caption" -> {
                    val lang = field("lang")?.takeIf { it.isString }?.contentOrNull?.takeIf(VideoCaptionHistory::validLanguage) ?: return null
                    val caption = field("text")?.takeIf { it.isString }?.contentOrNull
                        ?.takeIf { it.length <= VideoCaptionHistory.MAX_TEXT && it.isNotBlank() } ?: return null
                    Caption(id() ?: return null, lang, caption)
                }
                "video_board" -> VideoBoardEvent.decode(obj)?.let(::Board)
                "video_join" -> JoinVideo
                "video_leave" -> LeaveVideo
                else -> null
            }
        }
    }
}
