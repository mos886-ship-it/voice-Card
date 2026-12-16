package com.example.wristai.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 哪些大D的主機位址算「家裡的網路」（Android 17 要區域網路權限）。 */
class LocalNetworkAccessTest {
    @Test fun privateAddressesAndLocalNamesNeedPermission() {
        listOf("http://192.168.1.20:8765", "10.0.2.2:8765", "http://172.20.0.5:8765", "http://169.254.3.4",
            "http://Dylan-Mac-mini.local:8765", "http://nas.lan", "http://dylanhost:8765", "http://[fe80::1]:8765", "http://[fd00::5]")
            .forEach { assertTrue(it, LocalNetworkAccess.isLocal(it)) }
    }

    @Test fun publicHostsDoNot() {
        listOf("https://chat.bluemagpie.app", "http://8.8.8.8:8765", "http://172.32.0.1", "http://192.169.1.1", "https://[2001:db8::1]")
            .forEach { assertFalse(it, LocalNetworkAccess.isLocal(it)) }
    }
}
