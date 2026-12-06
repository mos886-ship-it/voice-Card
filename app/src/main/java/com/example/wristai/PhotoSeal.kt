package com.example.wristai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECPublicKeySpec
import java.security.spec.PKCS8EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 照片中繼的加密（格式 DP1，參考實作 `local-ai/dp1.py`，iOS 照同一個格式）：
 * 手機直連不通時，照片用收件人的裝置公鑰加密後交給大D的主機轉送；主機只拿到看不懂的密文。
 * 每個 App 安裝一把 P-256 裝置金鑰；私鑰用 Android Keystore 的 AES 金鑰加密後存在本機，不離開手機。
 */
object PhotoSeal {
    private const val PREFS = "photo_seal"
    private const val ALIAS = "dylan_photo_device_key"
    private val MAGIC = byteArrayOf(0x44, 0x50, 0x31, 0x00)   // "DP1\0"
    private const val PUB = 65
    private const val NONCE = 12
    @Volatile private var cached: KeyPair? = null

    @Volatile private var registered = ""

    /** 把裝置公鑰登記到每台有身分的主機（上線回報開始時叫；每次啟動一次）。 */
    fun register(c: Context) {
        val ctx = c.applicationContext
        Thread {
            runCatching {
                val pk = publicKey(ctx)
                val bases = TalkStore.bases(ctx)
                val sig = pk + "|" + bases.sorted().joinToString(",")
                if (sig == registered) return@Thread
                var ok = true
                for (b in bases) {
                    val id = TalkStore.identity(ctx, b) ?: continue
                    val code = runCatching { RemoteTalk.http("POST", "$b/v1/talk/key", org.json.JSONObject().put("pk", pk),
                        contactToken = id.token, readMs = 10_000).first }.getOrDefault(0)
                    if (code != 200) ok = false
                }
                if (ok) registered = sig
            }
        }.start()
    }

    /** 這台手機的裝置公鑰（未壓縮 65 位元組，base64），登記到主機。 */
    fun publicKey(c: Context): String = Base64.encodeToString(encodePoint(deviceKey(c).public as ECPublicKey), Base64.NO_WRAP)

    @Synchronized
    private fun deviceKey(c: Context): KeyPair {
        cached?.let { return it }
        val prefs = c.getSharedPreferences(PREFS, 0)
        val stored = prefs.getString("key", null)
        val pair = stored?.let { runCatching { load(it) }.getOrNull() } ?: run {
            val fresh = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
            prefs.edit().putString("key", wrap(fresh.private.encoded) + "|" +
                Base64.encodeToString(encodePoint(fresh.public as ECPublicKey), Base64.NO_WRAP)).apply()
            fresh
        }
        cached = pair
        return pair
    }

    private fun load(stored: String): KeyPair {
        val (priv, pub) = stored.split('|', limit = 2)
        val kf = KeyFactory.getInstance("EC")
        val private = kf.generatePrivate(PKCS8EncodedKeySpec(unwrap(priv)))
        return KeyPair(decodePoint(Base64.decode(pub, Base64.NO_WRAP)), private)
    }

    /** 加密一張照片給 [recipientPub]（base64 公鑰）。 */
    fun seal(recipientPub: String, photoId: String, jpeg: ByteArray): ByteArray {
        val recipient = Base64.decode(recipientPub, Base64.NO_WRAP)
        val eph = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val nonce = ByteArray(NONCE).also { SecureRandom().nextBytes(it) }
        return sealWith(eph, recipient, photoId, jpeg, nonce)
    }

    internal fun sealWith(eph: KeyPair, recipient: ByteArray, photoId: String, jpeg: ByteArray, nonce: ByteArray): ByteArray {
        val ephPub = encodePoint(eph.public as ECPublicKey)
        val key = derive(agree(eph.private, decodePoint(recipient)), ephPub, recipient, photoId)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(photoId.toByteArray(Charsets.US_ASCII))
        return MAGIC + ephPub + nonce + cipher.doFinal(jpeg)
    }

    /** 打開別人加密給我的照片；格式不對或被改過丟例外。 */
    fun open(c: Context, photoId: String, blob: ByteArray): ByteArray = openWith(deviceKey(c), photoId, blob)

    internal fun openWith(me: KeyPair, photoId: String, blob: ByteArray): ByteArray {
        require(blob.size >= MAGIC.size + PUB + NONCE + 16 && blob.copyOfRange(0, 4).contentEquals(MAGIC)) { "not DP1" }
        val ephPub = blob.copyOfRange(4, 4 + PUB)
        val nonce = blob.copyOfRange(4 + PUB, 4 + PUB + NONCE)
        val key = derive(agree(me.private, decodePoint(ephPub)), ephPub, encodePoint(me.public as ECPublicKey), photoId)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(photoId.toByteArray(Charsets.US_ASCII))
        return cipher.doFinal(blob, 4 + PUB + NONCE, blob.size - 4 - PUB - NONCE)
    }

    private fun agree(private: PrivateKey, public: ECPublicKey): ByteArray =
        KeyAgreement.getInstance("ECDH").apply { init(private); doPhase(public, true) }.generateSecret()

    /** HKDF-SHA256（RFC 5869）：salt = eph 公鑰‖收件公鑰，info = "dylan-photo-v1|"+照片 id，32 位元組。 */
    private fun derive(shared: ByteArray, ephPub: ByteArray, recipientPub: ByteArray, photoId: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(ephPub + recipientPub, "HmacSHA256"))
        val prk = mac.doFinal(shared)
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        mac.update(("dylan-photo-v1|$photoId").toByteArray(Charsets.US_ASCII))
        mac.update(byteArrayOf(1))
        return mac.doFinal().copyOf(32)
    }

    // ---------- P-256 公鑰 ↔ 未壓縮點 ----------
    private val params: ECParameterSpec by lazy {
        (KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair().public as ECPublicKey).params
    }

    private fun encodePoint(k: ECPublicKey): ByteArray {
        fun fixed(v: BigInteger) = v.toByteArray().let { b -> if (b.size >= 32) b.copyOfRange(b.size - 32, b.size) else ByteArray(32 - b.size) + b }
        return byteArrayOf(4) + fixed(k.w.affineX) + fixed(k.w.affineY)
    }

    private fun decodePoint(raw: ByteArray): ECPublicKey {
        require(raw.size == PUB && raw[0] == 4.toByte()) { "bad public key" }
        val point = ECPoint(BigInteger(1, raw.copyOfRange(1, 33)), BigInteger(1, raw.copyOfRange(33, 65)))
        return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, params)) as ECPublicKey
    }

    /** 測試用：私鑰數值＋公鑰（未壓縮）→ 金鑰對。 */
    internal fun pairFrom(d: BigInteger, publicRaw: ByteArray): KeyPair =
        KeyPair(decodePoint(publicRaw), KeyFactory.getInstance("EC").generatePrivate(ECPrivateKeySpec(d, params)))

    // ---------- 私鑰在本機的保護（Android Keystore AES-GCM） ----------
    private fun wrapKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    private fun wrap(plain: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, wrapKey()) }
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(cipher.doFinal(plain), Base64.NO_WRAP)
    }

    private fun unwrap(stored: String): ByteArray {
        val (iv, enc) = stored.split(':', limit = 2).map { Base64.decode(it, Base64.NO_WRAP) }
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, iv)) }.doFinal(enc)
    }
}
