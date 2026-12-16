package com.example.voiceai.talkcore

import kotlin.test.*

class JoinInputTest {
    @Test fun plainIdsNormalizeWithoutHostSettings() {
        assertEquals("K7MX-29QP", JoinInput.parse(" k7mx29qp ").friendId)
        assertEquals(JoinInputKind.FRIEND_ID, JoinInput.parse("K7MX-29QP").kind)
        assertEquals(JoinInputKind.INVALID, JoinInput.parse("K7MX-29QP garbage").kind)
    }
    @Test fun exactProductOriginAndParametersOnly() {
        val code = "0123456789_abcdef"
        val valid = JoinInput.parse("https://chat.bluemagpie.app/invite?code=$code")
        assertEquals(JoinInputKind.PRODUCT_INVITE, valid.kind)
        assertEquals(code, valid.inviteCode)
        listOf("http://chat.bluemagpie.app", "https://chat.bluemagpie.app.evil.test", "https://user@chat.bluemagpie.app", "https://chat.bluemagpie.app:443").forEach {
            assertEquals(JoinInputKind.INVALID, JoinInput.parse("$it/invite?code=$code").kind)
        }
        listOf("&url=private", "#fragment", "&code=other", "&token=secret").forEach {
            assertEquals(JoinInputKind.INVALID, JoinInput.parse("https://chat.bluemagpie.app/invite?code=$code$it").kind)
        }
    }
    @Test fun oldPairingIsNeverAProductInvitation() {
        listOf("dylan://pair?url=host&code=old", "dylan-play://pair?code=old", "https://chat.bluemagpie.app/join#c=old").forEach {
            assertEquals(JoinInputKind.HOST_PAIRING, JoinInput.parse(it).kind)
        }
    }
    @Test fun invalidDataAndLogsDoNotLeakInvitation() {
        assertEquals(JoinInputKind.INVALID, JoinInput.parse("x".repeat(2049)).kind)
        assertEquals(JoinInputKind.INVALID, JoinInput.parse("K7MX\n29QP").kind)
        val result = JoinInput.parse("https://chat.bluemagpie.app/invite?code=0123456789_abcdef")
        assertFalse(result.toString().contains(result.inviteCode))
        assertEquals(JoinInputKind.PRODUCT_HOME, JoinInput.parse(JoinInput.PRODUCT_HOME).kind)
    }
}
