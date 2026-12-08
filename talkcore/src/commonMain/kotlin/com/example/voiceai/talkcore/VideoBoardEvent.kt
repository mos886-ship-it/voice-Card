package com.example.voiceai.talkcore

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** Video-only board events. Positions are fractions of the upright, fitted image. */
data class VideoBoardEvent(val nonce: String, val board: String, val action: Action) {
    sealed interface Action
    data class Show(val page: String, val index: Int, val total: Int) : Action
    data class Image(val page: String, val part: Int, val count: Int, val base64: String) : Action
    data class Point(val x: Float, val y: Float)
    data class Mark(val page: String, val start: Point, val end: Point) : Action
    data class Clear(val page: String) : Action
    data object End : Action
    data object Ack : Action

    internal fun writeTo(output: JsonObjectBuilder) = with(output) {
        put("id", nonce)
        put("board", board)
        when (val a = action) {
            is Show -> { put("op", "show"); put("page", a.page); put("i", a.index); put("n", a.total) }
            is Image -> { put("op", "image"); put("page", a.page); put("i", a.part); put("n", a.count); put("d", a.base64) }
            is Mark -> {
                put("op", "mark")
                put("page", a.page)
                put("x", a.start.x); put("y", a.start.y); put("u", a.end.x); put("v", a.end.y)
            }
            is Clear -> { put("op", "clear"); put("page", a.page) }
            End -> put("op", "end")
            Ack -> put("op", "ack")
        }
    }

    companion object {
        const val MAX_PAGES = 10
        const val MAX_MARKS = 2048

        internal fun decode(json: JsonObject): VideoBoardEvent? {
            fun field(key: String) = json[key] as? JsonPrimitive
            fun id(key: String) = field(key)?.contentOrNull?.takeIf(DirectChatPacket::validPhotoId)
            fun point(key: String) = field(key)?.floatOrNull?.takeIf { it in 0f..1f }
            val nonce = id("id") ?: return null
            val board = id("board") ?: return null
            val op = field("op")?.contentOrNull
            val page = id("page")
            val index = field("i")?.intOrNull
            val count = field("n")?.intOrNull
            val action = when (op) {
                "show" -> Show(page ?: return null, index ?: return null, count ?: return null)
                    .takeIf { it.total in 1..MAX_PAGES && it.index in 0 until it.total }
                "image" -> Image(page ?: return null, index ?: return null, count ?: return null,
                    field("d")?.contentOrNull ?: return null)
                    .takeIf { it.count in 1..DirectChatPacket.MAX_CHUNKS && it.part in 0 until it.count &&
                        it.base64.length in 1..(4 * ((DirectChatPacket.CHUNK_BYTES + 2) / 3)) }
                "mark" -> Mark(page ?: return null, Point(point("x") ?: return null, point("y") ?: return null),
                    Point(point("u") ?: return null, point("v") ?: return null))
                "clear" -> Clear(page ?: return null)
                "end" -> End
                "ack" -> Ack
                else -> null
            } ?: return null
            return VideoBoardEvent(nonce, board, action)
        }
    }
}
