package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DirectChatPacketTest {
    @kotlin.test.Test
    fun videoCaptionUsesBoundedCallHistoryAndRejectsInvalidWireData() {
        val id = "0123456789abcdef0123456789abcdef"
        val packet = DirectChatPacket.Caption(id, "vi-VN", "Xin chào!")
        kotlin.test.assertEquals(packet, DirectChatPacket.decode(packet.encode()))
        kotlin.test.assertNull(DirectChatPacket.decode(packet.copy(lang = "not a language").encode()))
        kotlin.test.assertNull(DirectChatPacket.decode(packet.copy(text = "a".repeat(501)).encode()))
        val line = VideoCaptionHistory.Line("speaker", packet)
        val one = VideoCaptionHistory.append(emptyList(), line)
        kotlin.test.assertEquals(one, VideoCaptionHistory.append(one, line))
        kotlin.test.assertEquals(2, VideoCaptionHistory.append(one, line.copy(speaker = "another")).size)
        val history = (0..15).fold(one) { lines, i ->
            VideoCaptionHistory.append(lines, line.copy(caption = packet.copy(id = i.toString())))
        }
        kotlin.test.assertEquals(VideoCaptionHistory.MAX_LINES, history.size)
        kotlin.test.assertEquals(listOf("請慢慢說。", "我正在看字幕。"), VideoCaptionHistory.segments("請慢慢說。 我正在看字幕。"))
    }

    @kotlin.test.Test
    fun videoBoardEventsRoundTripAndRejectInvalidPayloads() {
        val id = "0123456789abcdef0123456789abcdef"
        val start = VideoBoardEvent.Point(0f, 0.72f)
        val end = VideoBoardEvent.Point(1f, 0f)
        val actions = listOf(
            VideoBoardEvent.Show(id, 1, 2),
            VideoBoardEvent.Image(id, 1, 3, "AQID"),
            VideoBoardEvent.Mark(id, start, end),
            VideoBoardEvent.Clear(id),
            VideoBoardEvent.End,
            VideoBoardEvent.Ack,
        )
        for (action in actions) {
            val packet = DirectChatPacket.Board(VideoBoardEvent(id, id, action))
            kotlin.test.assertEquals(packet, DirectChatPacket.decode(packet.encode()))
        }
        val invalid = listOf(
            VideoBoardEvent.Mark(id, start.copy(x = -0.1f), end),
            VideoBoardEvent.Show(id, 2, 2),
            VideoBoardEvent.Image(id, 1, 1, "AQID"),
            VideoBoardEvent.Clear("invalid"),
        )
        for (action in invalid) {
            kotlin.test.assertNull(DirectChatPacket.decode(DirectChatPacket.Board(VideoBoardEvent(id, id, action)).encode()))
        }
    }

    @kotlin.test.Test
    fun videoReactionWireFormatAndLabels() {
        val nonce = "0123456789abcdef0123456789abcdef"
        for (id in VideoReactions.ids) {
            val packet = DirectChatPacket.Reaction(id, nonce)
            kotlin.test.assertEquals("""{"t":"video_react","r":"$id","id":"$nonce"}""", packet.encode())
            kotlin.test.assertEquals(packet, DirectChatPacket.decode(packet.encode()))
            for (language in listOf("zh-TW", "en", "ko", "ja", "vi", "th", "id")) {
                kotlin.test.assertTrue(VideoReactions.label(id, language).isNotBlank(), "$id/$language")
            }
        }
        kotlin.test.assertNull(DirectChatPacket.decode(DirectChatPacket.Reaction("unknown", nonce).encode()))
        kotlin.test.assertNull(DirectChatPacket.decode(DirectChatPacket.Reaction("again", nonce.uppercase()).encode()))
        kotlin.test.assertEquals("Please say that again", VideoReactions.label("again", "fr"))
        for (code in listOf("cmn-Hant-TW", "yue-Hant-HK", "nan-TW", "hak-TW", "zh-TW")) kotlin.test.assertEquals("請再說一次", VideoReactions.label("again", code))
    }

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

    @Test
    fun fullChunkWithEscapedSlashesStillDecodes() {
        // org.json 會把每個 "/" 寫成 "\/"；全是 "/" 的滿分段是最壞情況
        val id = "0123456789abcdef0123456789abcdef"
        val data = "/".repeat(4 * ((DirectChatPacket.CHUNK_BYTES + 2) / 3))
        val escaped = DirectChatPacket.Photo(id, 0, 2, data).encode().replace("/", "\\/")
        assertEquals(DirectChatPacket.Photo(id, 0, 2, data), DirectChatPacket.decode(escaped))
        assertNull(DirectChatPacket.decode(DirectChatPacket.Photo(id, 0, 2, data + "AAAA").encode()))
    }
}
