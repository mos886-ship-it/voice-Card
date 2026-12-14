package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThemeFileTest {
    private val sample = """{"format":1,"id":"sakura","name":"櫻花","base":"paper",
        "colors":{"ground":"#FFF4F6","sel":"#C2185B","action":"#80C2185B"},"radiusScale":1.2,"pillRadius":-1,"art":"ink_boat","extra":1}"""

    @Test fun parsesAndKeepsOverrides() {
        val s = ThemeFiles.parse(sample)
        assertEquals("sakura", s.id)
        assertEquals("paper", s.base)
        assertEquals(3, s.colors.size)
        assertEquals(1.2f, s.radiusScale)
        assertEquals(-1f, s.pillRadius)
        assertNull(s.serif)
        assertEquals(s, ThemeFiles.parse(ThemeFiles.encode(s)))
    }

    @Test fun exportAlwaysWritesFormatAndBase() {
        val text = ThemeFiles.encode(ThemeSpec(id = "my-theme", name = "我的主題"))
        assertTrue(text.contains("\"format\":1") && text.contains("\"base\":\"paper\""), text)
    }
    @Test fun colorsConvert() {
        assertEquals(0xFFFFF4F6L, ThemeFiles.argb("#FFF4F6"))
        assertEquals(0x80C2185BL, ThemeFiles.argb("#80c2185b"))
        assertEquals("#FFF4F6", ThemeFiles.hex(0xFFFFF4F6L))
        assertEquals("#80C2185B", ThemeFiles.hex(0x80C2185BL))
    }

    @Test fun rejectsBadFiles() {
        fun bad(text: String) = assertFailsWith<IllegalArgumentException> { ThemeFiles.parse(text) }
        bad("not json")
        bad("""{"format":2,"id":"a","name":"A"}""")
        bad("""{"id":"Bad Id","name":"A"}""")
        bad("""{"id":"paper","name":"A"}""")                       // 不能覆蓋內建
        bad("""{"id":"a","name":""}""")
        bad("""{"id":"a","name":"A","base":"nope"}""")
        bad("""{"id":"a","name":"A","colors":{"ground":"red"}}""")
        bad("""{"id":"a","name":"A","colors":{"unknown":"#000000"}}""")
        bad("""{"id":"a","name":"A","radiusScale":9}""")
        bad("""{"id":"a","name":"A","pillRadius":-2}""")
        bad("""{"id":"a","name":"A","art":"http://x"}""")
        bad("""{"id":"a","name":"${"x".repeat(20000)}"}""")
    }

    @Test fun addReplacesSameIdAndLimits() {
        val a = ThemeFiles.parse("""{"id":"a","name":"A"}""")
        val a2 = a.copy(name = "A2")
        var list = ThemeFiles.add(emptyList(), a)
        list = ThemeFiles.add(list, a2)
        assertEquals(listOf(a2), list)
        val many = (1..20).map { ThemeSpec(id = "t$it", name = "T$it") }
        assertFailsWith<IllegalArgumentException> { ThemeFiles.add(many, a) }
        assertEquals(list, ThemeFiles.decodeAll(ThemeFiles.encodeAll(list)))
        assertTrue(ThemeFiles.decodeAll("garbage").isEmpty())
    }

    @Test fun packagePlanKeepsOnlyUsedSafeFiles() {
        val spec = ThemeFiles.parse("""{"id":"p","name":"P","iconTone":"ink","background":"bg.webp",
            "icons":{"contacts":"icons/contacts.svg","food":"icons/food.png"}}""")
        val entries = mapOf("theme.json" to 300L, "bg.webp" to 1000L, "icons/contacts.svg" to 500L,
            "icons/food.png" to 800L, "icons/extra.svg" to 10L)
        assertEquals(setOf("bg.webp", "icons/contacts.svg", "icons/food.png"), ThemePackage.plan(spec, entries))
    }

    @Test fun packageRejectsUnsafeOrMissingOrHuge() {
        val spec = ThemeFiles.parse("""{"id":"p","name":"P","icons":{"contacts":"icons/contacts.svg"}}""")
        fun bad(entries: Map<String, Long>) = assertFailsWith<IllegalArgumentException> { ThemePackage.plan(spec, entries) }
        bad(mapOf("icons/contacts.svg" to 1L))                                                    // 沒有 theme.json
        bad(mapOf("theme.json" to 1L))                                                            // 用到的圖示不在套件
        bad(mapOf("theme.json" to 1L, "icons/contacts.svg" to 1L, "../evil.svg" to 1L))           // 跳出資料夾
        bad(mapOf("theme.json" to 1L, "icons/contacts.svg" to 1L, "/abs.png" to 1L))
        bad(mapOf("theme.json" to 1L, "icons/contacts.svg" to 1L, "a/b/c.png" to 1L))
        bad(mapOf("theme.json" to 1L, "icons/contacts.svg" to 3L * 1024 * 1024))                  // 單檔太大
        bad((1..41).associate { "f$it.png" to 1L } + ("theme.json" to 1L))                       // 檔太多
        assertFailsWith<IllegalArgumentException> { ThemeFiles.parse("""{"id":"p","name":"P","icons":{"nope":"icons/a.svg"}}""") }
        assertFailsWith<IllegalArgumentException> { ThemeFiles.parse("""{"id":"p","name":"P","icons":{"food":"food.svg"}}""") }
        assertFailsWith<IllegalArgumentException> { ThemeFiles.parse("""{"id":"p","name":"P","background":"icons/bg.png"}""") }
        assertFailsWith<IllegalArgumentException> { ThemeFiles.parse("""{"id":"p","name":"P","iconTone":"neon"}""") }
    }

    @Test fun sceneColorsReadAndChecked() {
        val ok = ThemeFiles.parse("""{"format":1,"id":"dusk","name":"黃昏","scene":{"darkL":0.1,"lightL":0.9,"tintHue":20,"tintSat":0.5,"tintMix":0.3}}""")
        assertEquals(SceneSpec(darkL = 0.1f, lightL = 0.9f, tintHue = 20f, tintSat = 0.5f, tintMix = 0.3f), ok.scene)
        assertEquals(ok, ThemeFiles.parse(ThemeFiles.encode(ok)))
        assertNull(ThemeFiles.parse("""{"format":1,"id":"plain","name":"x"}""").scene)
        listOf("""{"darkL":0.8,"lightL":0.2}""", """{"tintMix":2}""", """{"tintHue":400}""", """{"satKeep":-1}""").forEach { bad ->
            assertFailsWith<IllegalArgumentException> { ThemeFiles.parse("""{"format":1,"id":"bad","name":"x","scene":$bad}""") }
        }
    }
}
