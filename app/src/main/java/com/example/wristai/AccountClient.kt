package com.example.wristai

import com.example.voiceai.talkcore.AccountDevice
import com.example.voiceai.talkcore.AccountPasskey
import com.example.voiceai.talkcore.AccountRegisterRequest
import com.example.voiceai.talkcore.AccountRegisterResult
import com.example.voiceai.talkcore.AccountRedeemResult
import com.example.voiceai.talkcore.AccountServiceError
import com.example.voiceai.talkcore.accountServerMessage
import com.example.voiceai.talkcore.encodeAccountRegisterRequest
import com.example.voiceai.talkcore.parseAccountDevices
import com.example.voiceai.talkcore.parseAccountRegisterResult
import com.example.voiceai.talkcore.parseAccountRedeemResult
import com.example.wristai.ai.Http
import org.json.JSONObject

/**
 * 帳號服務（V2 帳號註冊）的用戶端：S1 的 /v1/accounts 端點（chat.bluemagpie.app 同一個 origin）。
 * 公開註冊不經過大D的主機配對、不用存取碼（母規格 2026-12-12）；
 * 後續請求帶裝置憑證標頭 X-Account-Token。錯誤一律包成 [AccountServiceError]（代碼＋伺服器字），
 * 給使用者看的字由 talkcore 的 accountErrorText 決定（共用、可翻）。
 */
object AccountClient {
    /** 測試／模擬可換掉（模擬器沒有正式帳號服務）；null → BuildConfig.DEFAULT_DYLAN_HOST。 */
    var baseUrlOverride: String? = null

    fun baseUrl(): String = baseUrlOverride?.takeIf { it.isNotBlank() } ?: BuildConfig.DEFAULT_DYLAN_HOST

    private fun url(path: String): String {
        val base = baseUrl()
        if (base.isBlank()) throw AccountServiceError(503, "帳號服務尚未接線")   // 開發／模擬版沒有正式入口
        return "$base$path"
    }

    private fun call(path: String, method: String, headers: Map<String, String>, jsonBody: String?): String {
        val r = Http.request(
            url(path), method, headers,
            jsonBody?.toByteArray(Charsets.UTF_8),
            if (jsonBody != null) "application/json" else null,
        )
        if (r.code !in 200..299) throw AccountServiceError(r.code, runCatching { accountServerMessage(r.body) }.getOrNull())
        return r.body
    }

    /** 公開自助註冊：只送出生年、月與 Passkey 材料（不送日、不送身分、不用存取碼）。 */
    fun register(birthYear: Int, birthMonth: Int, passkey: AccountPasskey): AccountRegisterResult {
        val body = encodeAccountRegisterRequest(AccountRegisterRequest(birthYear, birthMonth, passkey))
        return parseAccountRegisterResult(call("/v1/accounts/register", "POST", emptyMap(), body))
    }

    /** 兌換一次性代碼（purpose＝device 新裝置憑證／recovery 全數遺失）。好友邀請（friend）是 M4。 */
    fun redeem(code: String, purpose: String): AccountRedeemResult {
        val body = JSONObject().put("code", code).put("purpose", purpose).toString()
        return parseAccountRedeemResult(call("/v1/accounts/redeem", "POST", emptyMap(), body))
    }

    /** 這個帳號的有效裝置清單（X-Account-Token＝裝置憑證）。 */
    fun devices(deviceSecret: String): List<AccountDevice> {
        val body = call("/v1/accounts/devices", "GET", mapOf("X-Account-Token" to deviceSecret), null)
        return parseAccountDevices(body)
    }

    /** 撤銷這帳號的一台裝置（只能撤銷自己的；200＝成功）。 */
    fun revoke(deviceSecret: String, deviceId: String) {
        val body = JSONObject().put("id", deviceId).toString()
        call("/v1/accounts/devices/revoke", "POST", mapOf("X-Account-Token" to deviceSecret), body)
    }
}