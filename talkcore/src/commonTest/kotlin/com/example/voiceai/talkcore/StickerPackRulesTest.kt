package com.example.voiceai.talkcore

import kotlin.test.*

class StickerPackRulesTest {
    private fun manifest(items: String) = """{"format":"dylan.sticker-pack","schemaVersion":1,"title":"我的貼圖","stickers":[$items]}"""
    @Test fun acceptsAiManifestWithoutOwnerOrServerIdentifiers() {
        val pack = StickerPackRules.parseManifest(manifest("""{"id":"thanks","file":"stickers/a.png","label":"謝謝"}"""))
        assertEquals("謝謝", pack.stickers.single().label)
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
