package com.example.voiceai.talkcore
import kotlin.test.*
class LocationDraftTest {
    @Test fun supportsEquatorAndBoundaryWithoutPermissions() {
        assertNotNull(LocationDraft.parse("0", "0"))
        assertNotNull(LocationDraft.parse("-90", "180", "地點"))
        assertEquals("地點", LocationDraft.parse("25.0", "121.0", " 地點 ")?.label)
    }
    @Test fun refusesNonFiniteOutOfRangeAndIncompleteCoordinates() {
        listOf("NaN" to "0", "Infinity" to "0", "91" to "0", "0" to "-181", "" to "1", "25,0" to "121").forEach { (a,b) ->
            assertNull(LocationDraft.parse(a,b))
        }
        assertNull(LocationDraft.parse("25", "121", "x".repeat(121)))
    }
}
