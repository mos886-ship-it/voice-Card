package com.example.voiceai.talkcore

// Unhandled Kotlin serialization errors terminate Swift callers. Export throwing boundaries.
object AppleAccount {
    @Throws(Exception::class) fun challenge(raw: String) = parseAccountChallenge(raw)
    @Throws(Exception::class) fun registration(raw: String) = parseAccountRegisterResult(raw)
    @Throws(Exception::class) fun session(raw: String) = parseAccountRedeemResult(raw)
    @Throws(Exception::class) fun friends(raw: String) = parseAccountFriends(raw)
    @Throws(Exception::class) fun invite(raw: String) = parseFriendTicket(raw)
    @Throws(Exception::class) fun accept(raw: String) = parseFriendAcceptance(raw)
    @Throws(Exception::class) fun devices(raw: String) = parseAccountDevices(raw)
    @Throws(Exception::class) fun recovery(raw: String) = parseAccountRecoveryCode(raw)
    @Throws(Exception::class) fun messages(raw: String) = TalkProtocol.msgs(raw)
    fun error(status: Int, raw: String) = accountErrorText(status, runCatching { accountServerMessage(raw) }.getOrNull())
}
