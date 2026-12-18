package com.example.voiceai.talkcore

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BoardEntry(val sender: String, val text: String, val photos: List<String>, val at: Long)

object BoardTransfer {
    private val key = Regex("[a-f0-9]{32}")
    private val json = Json { ignoreUnknownKeys = true }
    @Serializable private data class Feed(val posts: List<BoardEntry>)
    @Serializable private data class Draft(val audience: List<String>, val text: String, val photos: List<String>)

    private fun validate(text: String, photos: List<String>) {
        require(text.isNotBlank() && text.length <= 2000)
        require(photos.size in 1..3 && photos.distinct().size == photos.size && photos.all(key::matches))
    }

    fun draft(audience: List<String>, text: String, photos: List<String>): String {
        validate(text, photos)
        require(audience.size >= 2 && audience.distinct().size == audience.size)
        return json.encodeToString(Draft(audience.sorted(), text, photos))
    }

    fun read(raw: String): List<BoardEntry> = json.decodeFromString<Feed>(raw).posts.also { posts ->
        require(posts.size <= 50)
        posts.forEach { validate(it.text, it.photos) }
    }
}
