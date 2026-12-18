package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** 帳號服務共用模型與錯誤字（M2 用戶端契約，照 S1 account_api.py）。 */
class AccountModelsTest {
    @Test fun registerResultParses() {
        val json = """{"contact": "AbCd123456", "device_id": "550e8400-e29b-41d4-a716-446655440000",
            "device_secret": "s3cr3tT3xt", "recovery_code": "RcV9x2PLmQ", "recovery_days": 30}"""
        val r = parseAccountRegisterResult(json)
        assertEquals("AbCd123456", r.contact)
        assertEquals("550e8400-e29b-41d4-a716-446655440000", r.deviceId)
        assertEquals("s3cr3tT3xt", r.deviceSecret)
        assertEquals("RcV9x2PLmQ", r.recoveryCode)
        assertEquals(30, r.recoveryDays)
    }

    @Test fun redeemResultParses() {
        val json = """{"contact": "XyZ7890123", "device_id": "d1", "device_secret": "tok"}"""
        val r = parseAccountRedeemResult(json)
        assertEquals("XyZ7890123", r.contact)
        assertEquals("d1", r.deviceId)
        assertEquals("tok", r.deviceSecret)
    }

    @Test fun devicesListParses() {
        val json = """{"devices": [{"id": "1", "bound": "2026-12-17T03:00:00+00:00"}, {"id": "2", "bound": "2026-12-16T10:00:00+00:00"}]}"""
        val list = parseAccountDevices(json)
        assertEquals(2, list.size)
        assertEquals("1", list[0].id)
        assertEquals("2026-12-17T03:00:00+00:00", list[0].bound)
    }

    @Test fun devicesMissingIsEmpty() {
        assertEquals(emptyList(), parseAccountDevices("""{}"""))
    }

    @Test fun registerRequestEncodesSnakeCase() {
        // 用戶端用 encodeDefaults 的 Json（sign_count 明說 0，不靠伺服器補預設）。
        val req = AccountRegisterRequest(2010, 6, AccountPasskey("cred1", "obj", "data"))
        val json = kotlinx.serialization.json.Json { encodeDefaults = true }
            .encodeToString(AccountRegisterRequest.serializer(), req)
        assertEquals("""{"birth_year":2010,"birth_month":6,"attestation":{"credential_id":"cred1","attestation_object":"obj","client_data_json":"data"}}""", json)
    }

    @Test fun serverMessageExtracted() {
        assertEquals("目前無法建立帳號", accountServerMessage("""{"error": "目前無法建立帳號"}"""))
        assertNull(accountServerMessage("""{"ok": true}"""))
    }

    @Test fun errorTextKnownCodes() {
        assertEquals("目前無法建立帳號", accountErrorText(403, null))          // 未滿：不說明門檻
        assertEquals("註冊嘗試太多次，請稍後再試", accountErrorText(429, null))
        assertEquals("帳號服務目前無法使用", accountErrorText(503, "帳號服務尚未接線"))  // 503 用本地字
        assertEquals("帳號裝置憑證已失效，請重新登入", accountErrorText(401, null))
        assertEquals("這個代碼無效或已失效", accountErrorText(404, null))
        assertEquals("已經存在或已使用，請再試一次", accountErrorText(409, null))
    }

    @Test fun errorTextDetailCodesUseServerMessage() {
        assertEquals("出生年、月格式不對", accountErrorText(400, "出生年、月格式不對"))
        assertEquals("帳號服務處理失敗", accountErrorText(500, "帳號服務處理失敗"))
        assertEquals("帳號服務處理失敗，請稍後再試", accountErrorText(500, null))     // 沒有伺服器字→泛稱
        assertEquals("自訂錯誤", accountErrorText(418, "自訂錯誤"))               // 未知碼→伺服器字
        assertEquals("帳號服務處理失敗，請稍後再試", accountErrorText(418, ""))        // 空字→泛稱
    }

    @Test fun badJsonThrows() {
        assertFailsWith<Exception> { parseAccountRegisterResult("not json") }
    }

    @Test fun recoveryCodeParses() {
        val json = """{"recovery_code": "NEWrecovery123", "recovery_days": 30}"""
        val r = parseAccountRecoveryCode(json)
        assertEquals("NEWrecovery123", r.recoveryCode)
        assertEquals(30, r.recoveryDays)
    }

    @Test fun errorText429UsesServerMessage() {
        assertEquals("登入嘗試太多次，請稍後再試", accountErrorText(429, "登入嘗試太多次，請稍後再試"))
        assertEquals("註冊嘗試太多次，請稍後再試", accountErrorText(429, null))      // 沒有伺服器字→本地字
    }
}