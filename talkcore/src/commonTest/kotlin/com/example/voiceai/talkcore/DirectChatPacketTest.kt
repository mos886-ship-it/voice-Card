package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DirectChatPacketTest {
    private val id = "a".repeat(32)

    @Test
    fun roundTripPreservesEachDirectPacket() {
        val messages = listOf(
            DirectChatPacket.Photo(id, 1, 2, "/9g="),
            DirectChatPacket.Ack(id),
            DirectChatPacket.Position(25.02, 121.51, 1_700_000L, 15_000L),
            DirectChatPacket.Position(25.02, 121.51, 1_700_000L, 15_000L, id),
            DirectChatPacket.Spot(id, 25.02, 121.51, 1_700_000L),
            DirectChatPacket.SpotAck(id),
            DirectChatPacket.StopLocation,
            DirectChatPacket.JoinVideo,
            DirectChatPacket.LeaveVideo,
        )
        messages.forEach { assertEquals(it, DirectChatPacket.decode(it.encode())) }
    }

    @Test
    fun rejectsOversizedTransfersAndInvalidCoordinates() {
        assertNull(DirectChatPacket.decode(DirectChatPacket.Photo(id, 0, 100, "YQ==").encode()))
        assertNull(DirectChatPacket.decode(DirectChatPacket.Photo(id, 2, 2, "YQ==").encode()))
        assertNull(DirectChatPacket.decode(DirectChatPacket.Position(100.0, 0.0, 1L, 2L).encode()))
        assertNull(DirectChatPacket.decode(DirectChatPacket.Spot(id, 0.0, -181.0, 1L).encode()))
        assertNull(DirectChatPacket.decode(DirectChatPacket.Position(0.0, 0.0, 1L, DirectChatPacket.SHARE_MS + 1L).encode()))
    }
}
