package com.example.voiceai.talkcore

/** Offline voice sharing contract. S1 authorizes downloads, never synthesizes audio. */
data class OfflineVoiceGrant(
    val ownerId: String,
    val friendId: String,
    val packId: String,
    val version: Long,
    val revoked: Boolean = false,
) {
    init {
        require(ownerId.isNotBlank() && friendId.isNotBlank() && packId.isNotBlank())
        require(version > 0)
    }
    fun canDownload(requesterId: String, currentFriendIds: Set<String>): Boolean =
        !revoked && requesterId == friendId && friendId in currentFriendIds
}

/** The receiver stores this locally. No preference is sent to the friend or S1. */
data class OfflineVoicePreference(val friendId: String, val packId: String, val version: Long)

object OfflineVoicePolicy {
    /** A synchronized revocation also removes the corresponding local listening selection. */
    fun afterRevocation(preferences: List<OfflineVoicePreference>, ownerId: String, packId: String): List<OfflineVoicePreference> =
        preferences.filterNot { it.friendId == ownerId && it.packId == packId }

    /** User-installed system TTS is the default; own voice requires a local opt-in + exact installed version. */
    fun useOwnVoice(preference: OfflineVoicePreference?, friendId: String, installedPackId: String?, installedVersion: Long?): Boolean =
        preference != null && preference.friendId == friendId && preference.packId == installedPackId && preference.version == installedVersion
}
