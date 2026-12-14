package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InviteLinkTest {
    @Test fun parsesJoinLink() {
        val i = InviteLink.parse("https://host.example.com/join#c=Ab3_-x9Kq2Zp")!!
        assertEquals("https://host.example.com", i.base)
        assertEquals("Ab3_-x9Kq2Zp", i.code)
        assertEquals("dylan://pair?url=https%3A%2F%2Fhost.example.com&code=Ab3_-x9Kq2Zp", i.pairLink)
        assertEquals("http://192.168.1.20:8765", InviteLink.parse(" http://192.168.1.20:8765/join/#c=Ab3_-x9Kq2Zp&x=1 ")!!.base)
    }

    @Test fun parsesPairLink() {
        val i = InviteLink.parse("dylan://pair?url=https%3A%2F%2Fhost.example.com%3A8443&code=Ab3_-x9Kq2Zp")!!
        assertEquals("https://host.example.com:8443", i.base)
        assertEquals("Ab3_-x9Kq2Zp", i.code)
        assertEquals("http://10.0.0.5:8765", InviteLink.parse("dylan://pair?lan=http%3A%2F%2F10.0.0.5%3A8765&code=Ab3_-x9Kq2Zp")!!.base)
    }

    @Test fun parsesChatEdition() {
        val j = InviteLink.parse("https://chat.example.com/join?edition=chat#c=Ab3_-x9Kq2Zp")!!
        assertEquals("https://chat.example.com", j.base)
        assertTrue(j.chat)
        assertEquals("dylan-chat://pair?url=https%3A%2F%2Fchat.example.com&code=Ab3_-x9Kq2Zp", j.pairLink("dylan-chat"))
        val p = InviteLink.parse("dylan-chat://pair?url=https%3A%2F%2Fchat.example.com&code=Ab3_-x9Kq2Zp")!!
        assertEquals("https://chat.example.com", p.base)
        assertTrue(p.chat)
        assertFalse(InviteLink.parse("https://host.example.com/join#c=Ab3_-x9Kq2Zp")!!.chat)
        assertNull(InviteLink.parse("https://host.example.com/join?edition=chat"))
    }

    @Test fun rejectsOtherQrCodes() {
        assertNull(InviteLink.parse("K7MX-29QP"))
        assertNull(InviteLink.parse("https://host.example.com/join"))
        assertNull(InviteLink.parse("https://host.example.com/other#c=Ab3_-x9Kq2Zp"))
        assertNull(InviteLink.parse("https://host.example.com/join#c=short"))
        assertNull(InviteLink.parse("https://evil.example.com@host/join#c=Ab3_-x9Kq2Zp"))
        assertNull(InviteLink.parse("javascript://x/join#c=Ab3_-x9Kq2Zp"))
        assertNull(InviteLink.parse("dylan://pair?url=https%3A%2F%2Fh.example&code=bad"))
        assertNull(InviteLink.parse("dylan://talk?room=1&code=Ab3_-x9Kq2Zp"))
    }

    @Test fun lanOnly() {
        assertTrue(InviteLink.lanOnly("http://192.168.0.8:8765/join#c=Ab3_-x9Kq2Zp"))
        assertTrue(InviteLink.lanOnly("http://10.1.2.3:8765/join#c=x"))
        assertTrue(InviteLink.lanOnly("http://172.20.0.1/join#c=x"))
        assertTrue(InviteLink.lanOnly("http://mac-mini.local:8765/join#c=x"))
        assertTrue(InviteLink.lanOnly("http://[fe80::1]:8765/join#c=x"))
        assertFalse(InviteLink.lanOnly("https://host.example.com/join#c=x"))
        assertFalse(InviteLink.lanOnly("http://8.8.8.8:8765/join#c=x"))
        assertFalse(InviteLink.lanOnly("http://172.32.0.1/join#c=x"))
    }
}
