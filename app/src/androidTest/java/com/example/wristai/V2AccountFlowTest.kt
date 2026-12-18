package com.example.wristai

import android.util.Base64
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.talkcore.*
import org.json.JSONObject
import org.junit.Assume
import org.junit.Test
import java.security.*
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec

/** Opt in only against the loopback fake_host.py --account-test fixture, using synthetic keys. */
class V2AccountFlowTest {
    private fun b64(data: ByteArray) = Base64.encodeToString(data, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    private fun hash(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data)
    private fun client(c: AccountChallenge, action: String) = JSONObject()
        .put("type", "webauthn.$action").put("challenge", c.challenge)
        .put("origin", "https://account.test").toString().toByteArray()

    private inner class Authenticator {
        val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val cred = ByteArray(16).also { SecureRandom().nextBytes(it) }

        fun register(): AccountRegisterResult {
            val c = AccountClient.begin(true)
            check(JSONObject(creationOptions(c)).getString("challenge") == c.challenge && !c.challenge.endsWith("="))
            val point = (keys.public as ECPublicKey).w
            fun fixed(n: java.math.BigInteger) = (ByteArray(32) + n.toByteArray()).takeLast(32).toByteArray()
            val cose = byteArrayOf(0xa5.toByte(),1,2,3,38,32,1,33,88,32) + fixed(point.affineX) +
                byteArrayOf(34,88,32) + fixed(point.affineY)
            val auth = hash(c.rpId.toByteArray()) + byteArrayOf(69) + ByteArray(20) + byteArrayOf(0,16) + cred + cose
            val att = byteArrayOf(0xa3.toByte()) + "cfmtdnonegattStmt".toByteArray() +
                byteArrayOf(0xa0.toByte()) + "hauthData".toByteArray() + byteArrayOf(88,auth.size.toByte()) + auth
            val response = JSONObject().put("attestationObject", b64(att)).put("clientDataJSON", b64(client(c,"create")))
            val passkey = createdPasskey(JSONObject().put("rawId", b64(cred)).put("response", response).toString())
            return AccountClient.register(1990, 1, passkey)
        }

        fun assertion(): AccountAssertion {
            val c = AccountClient.begin(false)
            val json = client(c, "get")
            val auth = hash(c.rpId.toByteArray()) + byteArrayOf(5,0,0,0,1)
            val sig = Signature.getInstance("SHA256withECDSA").run {
                initSign(keys.private)
                update(auth + hash(json))
                sign()
            }
            val response = JSONObject().put("clientDataJSON", b64(json)).put("authenticatorData", b64(auth))
                .put("signature", b64(sig))
            return signedAssertion(JSONObject().put("rawId", b64(cred)).put("response", response).toString())
        }
    }

    private fun denied(code: Int, run: () -> Unit) {
        try { run(); error("Expected refusal") } catch (e: AccountServiceError) { check(e.code == code) }
    }

    @Test fun signInInviteChatRecoverAndRevoke() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk") &&
            InstrumentationRegistry.getArguments().getString("accountFixture") == "true")
        val old = AccountClient.baseUrlOverride
        AccountClient.baseUrlOverride = "http://127.0.0.1:49732"
        try {
            val first = Authenticator()
            val a = first.register()
            val b = Authenticator().register()
            val assertion = first.assertion()
            val second = AccountClient.login(assertion)
            check(second.contact == a.contact && second.deviceId != a.deviceId)
            denied(401) { AccountClient.login(assertion) }
            check(AccountClient.devices(a.deviceSecret).size == 2)
            denied(403) { AccountClient.messages(b.deviceSecret, a.contact, 0) }
            val invite = AccountClient.invite(a.deviceSecret)
            check(AccountClient.accept(b.deviceSecret, invite.code).friendContact == a.contact)
            check(AccountClient.friends(second.deviceSecret).friends == listOf(b.contact))
            check(AccountClient.friends(b.deviceSecret).friends == listOf(a.contact))
            repeat(2) { AccountClient.messages(second.deviceSecret, b.contact, 0, "你好", "a".repeat(32)) }
            val got = AccountClient.messages(b.deviceSecret, a.contact, 0).single()
            check(got.from == a.contact && got.text == "你好")
            AccountClient.messages(b.deviceSecret, a.contact, got.seq, "收到", "b".repeat(32))
            check(AccountClient.messages(a.deviceSecret, b.contact, got.seq).single().text == "收到")
            AccountClient.revoke(a.deviceSecret, second.deviceId)
            denied(401) { AccountClient.messages(second.deviceSecret, b.contact, 0) }
            val restored = AccountClient.redeem(a.recoveryCode, "recovery")
            check(restored.contact == a.contact)
            denied(401) { AccountClient.friends(a.deviceSecret) }
            check(AccountClient.messages(restored.deviceSecret, b.contact, 0).size == 2)
        } finally { AccountClient.baseUrlOverride = old }
    }
}
