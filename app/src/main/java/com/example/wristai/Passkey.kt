package com.example.wristai

import android.content.Context
import android.util.Base64
import androidx.credentials.*
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialException
import com.example.voiceai.talkcore.AccountAssertion
import com.example.voiceai.talkcore.AccountChallenge
import com.example.voiceai.talkcore.AccountPasskey
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

class PasskeyUnavailable(message: String) : Exception(message)

internal fun creationOptions(begin: AccountChallenge): String {
    val handle = Base64.encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) },
        Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    return JSONObject()
        .put("challenge", begin.challenge)
        .put("rp", JSONObject().put("name", "Dylan").put("id", begin.rpId))
        .put("user", JSONObject().put("id", handle).put("name", "Dylan").put("displayName", "Dylan"))
        .put("pubKeyCredParams", JSONArray().put(JSONObject().put("type", "public-key").put("alg", -7)))
        .put("attestation", "none")
        .put("authenticatorSelection", JSONObject().put("residentKey", "required")
            .put("requireResidentKey", true).put("userVerification", "required"))
        .put("timeout", 60000).toString()
}

internal fun createdPasskey(json: String): AccountPasskey {
    val credential = JSONObject(json)
    val response = credential.getJSONObject("response")
    return AccountPasskey(credential.getString("rawId"), response.getString("attestationObject"),
        response.getString("clientDataJSON"))
}

internal fun signedAssertion(json: String): AccountAssertion {
    val credential = JSONObject(json)
    val response = credential.getJSONObject("response")
    return AccountAssertion(credential.getString("rawId"), response.getString("clientDataJSON"),
        response.getString("authenticatorData"), response.getString("signature"))
}

suspend fun createSystemPasskey(context: Context, begin: AccountChallenge): AccountPasskey {
    try {
        val result = CredentialManager.create(context).createCredential(context,
            CreatePublicKeyCredentialRequest(creationOptions(begin)))
        return createdPasskey((result as CreatePublicKeyCredentialResponse).registrationResponseJson)
    } catch (_: CreateCredentialException) {
        throw PasskeyUnavailable("未完成 Passkey 建立，請再試一次。")
    }
}

suspend fun getSystemPasskey(context: Context, begin: AccountChallenge): AccountAssertion {
    val options = JSONObject().put("challenge", begin.challenge).put("rpId", begin.rpId)
        .put("userVerification", "required").put("timeout", 60000).toString()
    try {
        val result = CredentialManager.create(context).getCredential(context,
            GetCredentialRequest(listOf(GetPublicKeyCredentialOption(options))))
        return signedAssertion((result.credential as PublicKeyCredential).authenticationResponseJson)
    } catch (_: GetCredentialException) {
        throw PasskeyUnavailable("未完成 Passkey 登入，請再試一次。")
    }
}
