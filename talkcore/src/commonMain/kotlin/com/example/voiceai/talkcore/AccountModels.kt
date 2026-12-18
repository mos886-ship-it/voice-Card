package com.example.voiceai.talkcore

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 帳號服務（V2 帳號註冊，M2 用戶端／M3 骨架）的共用資料與錯誤字。
 * 規格：交接/DYLAN_ACCOUNT_REGISTRATION.md（母）、交接/M1_ACCOUNT_REGISTRATION_HANDOFF.md。
 * 伺服器端：S1 local-ai/account_api.py（小福，分支 hermes/account-api）。
 *
 * 鐵律：出生年月不送、不存（只送年、月，伺服器只存年齡區間）；
 * device_secret 存平台安全儲存；復原碼明文只回這一次。
 * Android 與 iOS（經 TalkCore.xcframework）共用這一份，不兩邊各寫。
 */

/** 註冊請求的 Passkey 材料（base64url 文字；伺服器只收存、不印、不記）。 */
@Serializable
data class AccountPasskey(
    @SerialName("credential_id") val credentialId: String,
    @SerialName("attestation_object") val attestationObject: String,
    @SerialName("client_data_json") val clientDataJson: String,
)

/** POST /v1/accounts/register 的請求（只收出生年、月；不送日、不送身分）。 */
@Serializable
data class AccountRegisterRequest(
    @SerialName("birth_year") val birthYear: Int,
    @SerialName("birth_month") val birthMonth: Int,
    val attestation: AccountPasskey,
)

@Serializable
data class AccountChallenge(val challenge: String, @SerialName("rp_id") val rpId: String)

@Serializable
data class AccountAssertion(
    @SerialName("credential_id") val credentialId: String,
    @SerialName("client_data_json") val clientDataJson: String,
    @SerialName("authenticator_data") val authenticatorData: String,
    val signature: String,
)

/** A1（S1 2026-12-19）：好友清單多 profiles（contact → 名字；沒填 name=""），舊欄位 contact／friends 不變。 */
@Serializable
data class AccountFriendProfile(val name: String = "")

@Serializable
data class AccountFriendsList(val contact: String, val friends: List<String>,
                              val profiles: Map<String, AccountFriendProfile> = emptyMap())

fun parseAccountFriends(raw: String) = accountJson.decodeFromString<AccountFriendsList>(raw)

/** A2（S1 2026-12-19）：帳號制個人檔案（自己與好友同一形狀；沒填回空字串／空陣列）。 */
@Serializable
data class AccountProfile(
    val id: String = "", val name: String = "", val bio: String = "", val place: String = "",
    val work: String = "", val langs: List<String> = emptyList(), val tz: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
)

fun parseAccountProfile(raw: String) = accountJson.decodeFromString<AccountProfile>(raw)

/** A3（S1 2026-12-19）：帳號一對一對話清單（照最後訊息時間新到舊）。 */
@Serializable
data class AccountChatLast(val seq: Int = 0, val from: String = "", val kind: String = "text",
                           val text: String? = null, val at: Long = 0)

@Serializable
data class AccountChat(val peer: String, val name: String = "", val last: AccountChatLast = AccountChatLast(),
                       val unread: Int = 0, @SerialName("peer_read") val peerRead: Int = 0)

@Serializable
data class AccountChatsList(val chats: List<AccountChat> = emptyList())

fun parseAccountChats(raw: String) = accountJson.decodeFromString<AccountChatsList>(raw)

/** A5（S1 2026-12-19）：已讀回報回應。 */
@Serializable
data class AccountReadResult(val ok: Boolean = false, val seq: Int = 0,
                             @SerialName("my_read") val myRead: Int = 0,
                             @SerialName("peer_read") val peerRead: Int = 0)

fun parseAccountRead(raw: String) = accountJson.decodeFromString<AccountReadResult>(raw)

/** A8（S1 2026-12-19）：好友邀請待處理（指定對象佇列）。 */
@Serializable
data class AccountInviteFrom(val contact: String = "", val name: String = "")

@Serializable
data class AccountIncomingInvite(val id: String, val from: AccountInviteFrom = AccountInviteFrom(),
                                 @SerialName("via_group") val viaGroup: String? = null, val at: Long = 0)

fun parseAccountIncomingInvites(raw: String) = accountJson.decodeFromString<List<AccountIncomingInvite>>(raw)

@Serializable
data class FriendTicket(val code: String, @SerialName("expires_in") val expiresIn: Int)

@Serializable
data class FriendAcceptance(@SerialName("friend_contact") val friendContact: String)

fun parseAccountChallenge(raw: String) = accountJson.decodeFromString<AccountChallenge>(raw)
fun encodeAccountAssertion(value: AccountAssertion) = accountJson.encodeToString(AccountAssertion.serializer(), value)
fun parseFriendTicket(raw: String) = accountJson.decodeFromString<FriendTicket>(raw)
fun parseFriendAcceptance(raw: String) = accountJson.decodeFromString<FriendAcceptance>(raw)

/** 註冊成功（POST /v1/accounts/register 的回傳）。 */
@Serializable
data class AccountRegisterResult(
    val contact: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_secret") val deviceSecret: String,
    @SerialName("recovery_code") val recoveryCode: String,
    @SerialName("recovery_days") val recoveryDays: Int,
)

/** 一次性代碼兌換（POST /v1/accounts/redeem，purpose＝device／recovery）的回傳。 */
@Serializable
data class AccountRedeemResult(
    val contact: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_secret") val deviceSecret: String,
)

/** 補發／重置復原碼（POST /v1/accounts/recovery-code 的回傳；舊碼已立即失效）。 */
@Serializable
data class AccountRecoveryCode(
    @SerialName("recovery_code") val recoveryCode: String,
    @SerialName("recovery_days") val recoveryDays: Int,
)

/** 有效裝置的一列（GET /v1/accounts/devices 的 devices 陣列元素）。 */
@Serializable
data class AccountDevice(val id: String, val bound: String)

/** 帳號服務的錯誤（HTTP 狀態碼＋伺服器 {"error": …} 的字；可能沒有）。 */
class AccountServiceError(val code: Int, val serverMessage: String?) : Exception(serverMessage ?: "帳號服務錯誤")

private val accountJson = Json { ignoreUnknownKeys = true }

/** 編碼註冊請求（encodeDefaults：sign_count 明說，不靠伺服器補預設）。 */
fun encodeAccountRegisterRequest(req: AccountRegisterRequest): String =
    Json { encodeDefaults = true }.encodeToString(AccountRegisterRequest.serializer(), req)

/** 解析註冊回傳；格式不對就丟出例外（用戶端再包成給使用者看的字）。 */
fun parseAccountRegisterResult(json: String): AccountRegisterResult = accountJson.decodeFromString<AccountRegisterResult>(json)

/** 解析兌換回傳。 */
fun parseAccountRedeemResult(json: String): AccountRedeemResult = accountJson.decodeFromString<AccountRedeemResult>(json)

/** 解析補發／重置復原碼的回傳。 */
fun parseAccountRecoveryCode(json: String): AccountRecoveryCode = accountJson.decodeFromString<AccountRecoveryCode>(json)

/** 解析 {"devices": [...]}（有效裝置清單）。 */
fun parseAccountDevices(json: String): List<AccountDevice> {
    val root = accountJson.parseToJsonElement(json)
    val arr = (root as? JsonObject)?.get("devices") as? JsonArray ?: return emptyList()
    return arr.map { accountJson.decodeFromJsonElement(AccountDevice.serializer(), it) }
}

/** 從 {"error": …} 挑出伺服器給的字（沒有回 null）。 */
fun accountServerMessage(json: String): String? =
    (accountJson.parseToJsonElement(json) as? JsonObject)?.get("error")
        ?.let { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }

/**
 * 錯誤碼 → 給使用者看的字（繁中原文；App 用 .tr 翻成英／韓）。
 * 已知碼用固定的本地字（伺服器字只有中文，翻不了）；400／500 這類細節碼用伺服器字；
 * 都沒有就泛稱。403「目前無法建立帳號」不說明門檻、不解釋年齡（母規格）。
 */
fun accountErrorText(code: Int, serverMessage: String?): String = when (code) {
    403 -> "目前無法建立帳號"
    429 -> serverMessage?.takeIf { it.isNotBlank() } ?: "註冊嘗試太多次，請稍後再試"
    503 -> "帳號服務目前無法使用"
    401 -> "帳號裝置憑證已失效，請重新登入"
    404 -> "這個代碼無效或已失效"
    409 -> "已經存在或已使用，請再試一次"
    400, 500 -> serverMessage?.takeIf { it.isNotBlank() } ?: "帳號服務處理失敗，請稍後再試"
    else -> serverMessage?.takeIf { it.isNotBlank() } ?: "帳號服務處理失敗，請稍後再試"
}