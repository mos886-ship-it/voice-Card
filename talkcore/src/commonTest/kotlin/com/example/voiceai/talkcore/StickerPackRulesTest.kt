package com.example.voiceai.talkcore

import kotlin.test.*

class StickerPackRulesTest {
    private fun manifest(items: String) = """{"format":"dylan.sticker-pack","schemaVersion":1,"title":"我的貼圖","stickers":[$items]}"""
    private fun rows(n: Int) = (1..n).joinToString(",") { """{"id":"i$it","file":"$it.png","label":"貼圖$it"}""" }
    @Test fun acceptsAiManifestWithoutOwnerOrServerIdentifiers() {
        val pack = StickerPackRules.parseManifest(manifest(rows(8)))
        assertEquals(8, pack.stickers.size)
        assertTrue(pack.stickers.all { it.label.startsWith("貼圖") })
    }
    @Test fun countMustBeMultipleOfEight() {
        assertFalse(StickerPackRules.validCount(1)); assertFalse(StickerPackRules.validCount(7))
        assertTrue(StickerPackRules.validCount(8)); assertFalse(StickerPackRules.validCount(12))
        assertTrue(StickerPackRules.validCount(16)); assertTrue(StickerPackRules.validCount(24))
        assertTrue(StickerPackRules.validCount(32)); assertFalse(StickerPackRules.validCount(33))
        listOf(1, 5, 7, 9, 12, 32 + 1).forEach { assertFails { StickerPackRules.parseManifest(manifest(rows(it))) } }
        listOf(8, 16, 24, 32).forEach { assertEquals(it, StickerPackRules.parseManifest(manifest(rows(it))).stickers.size) }
    }
    @Test fun rejectsPathsCollisionsUnknownVersionsAndOversizedManifest() {
        listOf("../a.png", "/a.png", "a//b.png", "https://evil.test/a.png", "a\\b.png", "C:a.png").forEach { assertFalse(StickerPackRules.safePath(it)) }
        val row = """{"id":"a","file":"a.png"}"""
        assertFails { StickerPackRules.parseManifest(manifest("$row,$row")) }
        assertFails { StickerPackRules.parseManifest(manifest("").replace(":1", ":2")) }
        assertFails { StickerPackRules.parseManifest(" ".repeat(65537)) }
        assertFails { StickerPackRules.parseManifest(manifest((1..33).joinToString { """{"id":"i$it","file":"$it.png"}""" })) }
    }
}
