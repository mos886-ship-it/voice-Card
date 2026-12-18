package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals

class PhotoAlbumTest {
    private fun p(from: String, at: Long, recalled: Boolean = false) = PhotoAlbum.Spot(from, at, photo = true, recalled = recalled)
    private fun t(from: String, at: Long) = PhotoAlbum.Spot(from, at, photo = false)

    @Test fun consecutivePhotosFromSameSenderBecomeOneAlbum() {
        val rows = listOf(t("a", 0), p("a", 1000), p("a", 2000), p("a", 3000), t("b", 4000), p("b", 5000))
        assertEquals(listOf(1..3), PhotoAlbum.groups(rows))
    }

    @Test fun differentSenderGapOrRecallBreaksAlbum() {
        val rows = listOf(p("a", 0), p("a", 1000), p("b", 2000), p("b", 3000), p("b", 3000 + PhotoAlbum.WINDOW_MS + 1),
            p("a", 200_000), p("a", 200_500, recalled = true), p("a", 201_000), p("a", 201_500))
        assertEquals(listOf(0..1, 2..3, 7..8), PhotoAlbum.groups(rows))
    }

    @Test fun gridRowsFollowKakao() {
        assertEquals(listOf(2), PhotoAlbum.rows(2))
        assertEquals(listOf(3), PhotoAlbum.rows(3))
        assertEquals(listOf(2, 2), PhotoAlbum.rows(4))
        assertEquals(listOf(3, 2), PhotoAlbum.rows(5))
        assertEquals(listOf(3, 2, 2), PhotoAlbum.rows(7))
        assertEquals(listOf(3, 3, 3, 3, 2), PhotoAlbum.rows(14))
        assertEquals(14, PhotoAlbum.rows(14).sum())
        for (n in 1..30) assertEquals(n, PhotoAlbum.rows(n).sum())
    }

    @Test fun lineRowsFollowLine() {
        assertEquals(listOf(2), PhotoAlbum.lineRows(2))
        assertEquals(listOf(2, 1), PhotoAlbum.lineRows(3))
        assertEquals(listOf(2, 2), PhotoAlbum.lineRows(4))
        assertEquals(listOf(2, 2, 1), PhotoAlbum.lineRows(5))
        assertEquals(listOf(2, 2, 2), PhotoAlbum.lineRows(6))
        for (n in 1..12) assertEquals(n, PhotoAlbum.lineRows(n).sum())
    }
}
