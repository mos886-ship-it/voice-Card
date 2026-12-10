package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InviteHostTest {
    @Test
    fun detectsLanHostsWithoutMislabelingPublicEndpoints() {
        listOf("192.168.0.20", "10.24.1.2", "172.31.0.1", "dylan.local", "[fe80::1]", "::1", "fd00::1")
            .forEach { assertTrue(InviteHost.isLanOnly(it), it) }
        listOf("chat.bluemagpie.app", "172.32.1.1", "198.51.100.8", "2001:db8::1", "")
            .forEach { assertFalse(InviteHost.isLanOnly(it), it) }
    }
}
