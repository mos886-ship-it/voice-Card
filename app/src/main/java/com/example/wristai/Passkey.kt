package com.example.wristai

import android.content.Context
import android.util.Base64
import androidx.credentials.CredentialManager
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import com.example.voiceai.talkcore.AccountPasskey
import org.json.JSONObject
import java.security.SecureRandom

/**
 * 帳號註冊（V2 M2）：建立系統 Passkey（FIDO2）→ 帳號服務要的三樣材料
 * （credential_id、public_key＝base64url；sign_count）。規格：
 * 交接/DYLAN_ACCOUNT_REGISTRATION.md；伺服器端只收存、不印、不記
 * （S1 local-ai/account_api.py 的 _parse_passkey）。
 *
 * 所有權驗證（登入時驗章、sign_count 更新）是後續里程碑；這裡先照 schema 建立並送出。
 */

/** Passkey 建立失敗／被取消（用戶端的事，不是伺服器錯誤）。 */
class PasskeyUnavailable(message: String) : Exception(message)

/** 測試／模擬可換掉（模擬器沒有 Passkey 供應商）。預設走系統 API。 */
var passkeySource: suspend (Context) -> AccountPasskey = { context -> createSystemPasskey(context) }

private fun b64url(bytes: ByteArray): String =
    Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

/**
 * 建立系統 Passkey。requestJson 是標準 WebAuthn 建立選項（challenge、rp、pubKeyCredParams、user）；
 * user.id 用這台裝置的穩定代號（第一次用到時產生、存本機），同一個人換機再說（M4 認領）。
 */
suspend fun createSystemPasskey(context: Context): AccountPasskey {
    val manager = CredentialManager.create(context)
    val request = CreatePublicKeyCredentialRequest(buildCreationOptions(context))
    val response = try {
        manager.createCredential(context, request)
    } catch (e: CreateCredentialCancellationException) {
        throw PasskeyUnavailable("Passkey 建立已取消。")
    } catch (e: CreateCredentialException) {
        throw PasskeyUnavailable("Passkey 建立失敗，請再試一次。")
    }
    val created = response as? CreatePublicKeyCredentialResponse
        ?: throw PasskeyUnavailable("Passkey 回傳格式看不懂。")
    val j = JSONObject(created.registrationResponseJson)
    val credId = (j.optString("credentialId").ifEmpty { j.optString("credential_id") }).takeIf { it.isNotBlank() }
        ?: throw PasskeyUnavailable("Passkey 缺少 credential id。")
    val pubKey = (j.optString("publicKey").ifEmpty { j.optString("public_key") }).takeIf { it.isNotBlank() }
        ?: throw PasskeyUnavailable("Passkey 缺少 public key。")
    val signCount = if (j.has("signCount")) j.optLong("signCount") else j.optLong("sign_count")
    return AccountPasskey(credId, pubKey, signCount)
}

/** WebAuthn 建立選項 JSON（org.json 組，避免跳脫錯誤）。 */
private fun buildCreationOptions(context: Context): String {
    val random = SecureRandom()
    val challenge = b64url(ByteArray(32).also { random.nextBytes(it) })
    val host = BuildConfig.DEFAULT_DYLAN_HOST
        .removePrefix("https://").substringBefore(":")
        .ifBlank { "bluemagpie.app" }
    val userHandle = userHandle(context)
    val rp = JSONObject().put("name", "大D").put("id", host)
    val user = JSONObject().put("id", userHandle).put("name", "dylan").put("displayName", "大D")
    val params = org.json.JSONArray().put(
        JSONObject().put("type", "public-key").put("alg", -7)   // ES256
    ).put(JSONObject().put("type", "public-key").put("alg", -257))  // RS256
    return JSONObject()
        .put("challenge", challenge)
        .put("rp", rp)
        .put("pubKeyCredParams", params)
        .put("user", user)
        .put("timeout", 60000)
        .toString()
}

/** 這台裝置的 Passkey user 代號（第一次用到時產生、存本機；不上傳）。 */
private fun userHandle(context: Context): String {
    val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    val saved = prefs.getString("passkey_user_handle", null)
    if (saved != null) return saved
    val fresh = b64url(ByteArray(16).also { SecureRandom().nextBytes(it) })
    prefs.edit().putString("passkey_user_handle", fresh).apply()
    return fresh
}