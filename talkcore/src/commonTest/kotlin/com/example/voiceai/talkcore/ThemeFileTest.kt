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
}
