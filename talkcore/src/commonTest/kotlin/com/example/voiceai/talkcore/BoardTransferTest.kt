package com.example.voiceai.talkcore

import kotlin.test.*

class BoardTransferTest {
    @Test fun validateAndRoundTrip() {
        val id = "d".repeat(32)
        val draft = BoardTransfer.draft(listOf("b", "a"), "活動", listOf(id))
        assertTrue(draft.contains("""["a","b"]"""))
        val raw = """{"posts":[{"sender":"a","text":"活動","photos":["$id"],"at":123}]}"""
        assertEquals(listOf(id), BoardTransfer.read(raw).single().photos)
        assertFails { BoardTransfer.read(raw.replace(id, "../other")) }
        assertFails { BoardTransfer.draft(listOf("a","b"), "活動", listOf(id,id)) }
        assertFails { BoardTransfer.draft(listOf("a"), "活動", listOf(id)) }
    }
}
