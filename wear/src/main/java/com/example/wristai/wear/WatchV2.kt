package com.example.wristai.wear

import android.content.Context
import com.example.voiceai.talkcore.V2Watch
import com.example.voiceai.talkcore.WatchAction
import com.example.voiceai.talkcore.WatchDigest
import com.example.voiceai.talkcore.WatchRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * 手錶版大D（手錶端）：手機推來的摘要（talkcore V2Watch 格式）存著，離線也看得到上一份；
 * 錶上按了投票、出席、報平安：先標「已送出」，送到手機，手機套用後推回新的摘要就清掉標記。
 */
object WatchV2 {
    private const val PREFS = "wristai_watch_v2"
    private const val KEY = "digest"

    private val _digest = MutableStateFlow<WatchDigest?>(null)
    val digest: StateFlow<WatchDigest?> = _digest.asStateFlow()

    /** 按過、等手機回的項目 id。 */
    private val _sent = MutableStateFlow<Set<String>>(emptySet())
    val sent: StateFlow<Set<String>> = _sent.asStateFlow()

    /** 錶上按「知道了」的提醒（只收在手錶，不回手機）。 */
    private val _dismissed = MutableStateFlow<Set<String>>(emptySet())
    val dismissed: StateFlow<Set<String>> = _dismissed.asStateFlow()
    fun dismiss(context: Context, id: String) {
        _dismissed.value = _dismissed.value + id
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet("dismissed", _dismissed.value).apply()
        WatchComplication.refresh(context)
    }

    /** 送不出去（找不到手機）時的訊息；null＝沒事。 */
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun load(context: Context) {
        if (_digest.value != null) return
        _dismissed.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet("dismissed", emptySet()).orEmpty()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?.let { raw -> runCatching { V2Watch.decodeDigest(raw) }.getOrNull() }?.let { _digest.value = it }
    }

    /** 手機推來新摘要：存起來；已處理（不在新摘要裡、或已 done）的「已送出」標記清掉。 */
    fun save(context: Context, raw: String) {
        val d = runCatching { V2Watch.decodeDigest(raw) }.getOrNull() ?: return
        _digest.value = d
        _sent.value = emptySet()
        _error.value = null
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, raw).apply()
        WatchComplication.refresh(context)
    }

    /** 送一個動作給手機。身分跟著摘要（手機換了模擬身分，手機會拒絕並推新的摘要）。 */
    suspend fun act(context: Context, itemId: String, action: WatchAction) {
        val actor = _digest.value?.actor ?: return
        _sent.value = _sent.value + itemId
        _error.value = null
        val ok = runCatching { send(context, V2Watch.PATH_ACTION, V2Watch.encode(WatchRequest(actor, action))) }.isSuccess
        if (!ok) { _sent.value = _sent.value - itemId; _error.value = "找不到手機" }
    }

    /** 打開手錶 App 時跟手機要最新摘要。 */
    suspend fun ask(context: Context) { runCatching { send(context, V2Watch.PATH_ASK, "") } }

    /** 實際送出（測試可換掉，抓手錶要送給手機的內容）。 */
    internal var send: suspend (Context, String, String) -> Unit = { c, path, text -> wearSend(c, path, text) }

    private suspend fun wearSend(context: Context, path: String, text: String) = withContext(Dispatchers.IO) {
        val phone = Wearable.getCapabilityClient(context)
            .getCapability(com.example.voiceai.shared.WristAiProtocol.CAPABILITY_PHONE, com.google.android.gms.wearable.CapabilityClient.FILTER_REACHABLE)
            .await().nodes.let { n -> n.firstOrNull { it.isNearby } ?: n.firstOrNull() } ?: error("no phone")
        Wearable.getMessageClient(context).sendMessage(phone.id, path, text.toByteArray()).await()
        Unit
    }

    /** 測試用：直接放一份摘要（不經手機）。 */
    fun setForTest(d: WatchDigest?) { _digest.value = d; _sent.value = emptySet(); _error.value = null; _dismissed.value = emptySet() }
}
