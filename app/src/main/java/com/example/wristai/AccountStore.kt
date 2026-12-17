package com.example.wristai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.voiceai.talkcore.AccountRegisterResult
import com.example.voiceai.talkcore.AccountRedeemResult
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 帳號註冊（V2 M2）的本機儲存：
 * - device_secret（裝置憑證）用 Android Keystore AES-GCM 加密後存（跟存取碼同一把套路，
 *   見 ai/LocalHost.kt；這把是帳號服務自己的 alias）。明文只在記憶體中（用於請求），不寫進 log。
 * - 聯絡人 ID、裝置 ID 存一般 prefs（不是秘密）。
 * - 未滿年齡的 24 小時擋重填記在本機（只存時間戳，不上傳；母規格）。
 * 登出＝清掉本機帳號狀態；伺服器上的裝置記錄要另外撤銷（我的裝置頁）。
 */
object AccountStore {
    private const val PREFS = "account"
    private const val KEYSTORE_ALIAS = "dylan_account_device_secret"
    private const val LOCKOUT_WINDOW_MS = 24L * 60L * 60L * 1000L

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun registered(c: Context): Boolean = prefs(c).getString("contact", null) != null
    fun contact(c: Context): String? = prefs(c).getString("contact", null)
    fun deviceId(c: Context): String? = prefs(c).getString("device_id", null)

    /** 裝置憑證（解密後的明文；只在這裡與 HTTP 標頭用，不寫進 log）。 */
    fun deviceSecret(c: Context): String? {
        val stored = prefs(c).getString("secret_enc", null) ?: return null
        return runCatching { decrypt(stored) }.getOrNull()
    }

    fun saveRegistration(c: Context, r: AccountRegisterResult) {
        prefs(c).edit()
            .putString("contact", r.contact)
            .putString("device_id", r.deviceId)
            .putString("secret_enc", encrypt(r.deviceSecret))
            .putLong("blocked_at", 0L)
            .apply()
    }

    fun saveRedemption(c: Context, r: AccountRedeemResult) {
        prefs(c).edit()
            .putString("contact", r.contact)
            .putString("device_id", r.deviceId)
            .putString("secret_enc", encrypt(r.deviceSecret))
            .apply()
    }

    /** 未滿年齡被擋的時間（0＝從未被擋）。 */
    fun blockedAt(c: Context): Long = prefs(c).getLong("blocked_at", 0L)

    /** 24 小時內是否還在擋重填（演算法在 talkcore，共用）。 */
    fun lockoutActive(c: Context, now: Long = System.currentTimeMillis()): Boolean =
        com.example.voiceai.talkcore.lockoutActive(blockedAt(c).takeIf { it > 0L }, now, LOCKOUT_WINDOW_MS)

    /** 被擋（未滿年齡）：記下時間，24 小時內不再讓填出生年月。 */
    fun markBlocked(c: Context, now: Long = System.currentTimeMillis()) {
        prefs(c).edit().putLong("blocked_at", now).apply()
    }

    /** 登出本機：清掉帳號狀態（含加密的裝置憑證）。伺服器裝置記錄仍在，要撤銷。 */
    fun logout(c: Context) {
        prefs(c).edit().remove("contact").remove("device_id").remove("secret_enc").remove("blocked_at").apply()
    }

    // ---------------- 存取碼加密（Android Keystore AES-GCM，跟 LocalHost.kt 同一套路） ----------------

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(KEYSTORE_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
        }.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val enc = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(enc, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val parts = stored.split(':', limit = 2)
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val enc = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
        return String(cipher.doFinal(enc), Charsets.UTF_8)
    }
}