package com.example.voiceai.talkcore

import kotlin.test.*

class OfflineVoicePolicyTest {
    @Test fun downloadRequiresExactFriendAndActiveFriendship() {
        val grant = OfflineVoiceGrant("owner", "friend", "pack", 1)
        assertTrue(grant.canDownload("friend", setOf("friend")))
        assertFalse(grant.canDownload("stranger", setOf("friend")))
        assertFalse(grant.canDownload("friend", emptySet()))
        assertFalse(grant.copy(revoked = true).canDownload("friend", setOf("friend")))
    }
    @Test fun newPackageVersionDoesNotSilentlyChangeLocalVoiceSelection() {
        val preference = OfflineVoicePreference("friend", "pack", 1)
        assertTrue(OfflineVoicePolicy.useOwnVoice(preference, "friend", "pack", 1))
        assertFalse(OfflineVoicePolicy.useOwnVoice(preference, "friend", "pack", 2))
        assertFalse(OfflineVoicePolicy.useOwnVoice(preference, "other", "pack", 1))
        assertFalse(OfflineVoicePolicy.useOwnVoice(null, "friend", "pack", 1))
    }
    @Test fun revocationClearsOnlyMatchingFriendAndPack() {
        val revoked = OfflineVoicePreference("owner", "pack", 1)
        val other = OfflineVoicePreference("other", "pack", 1)
        assertEquals(listOf(other), OfflineVoicePolicy.afterRevocation(listOf(revoked, other), "owner", "pack"))
    }
}
