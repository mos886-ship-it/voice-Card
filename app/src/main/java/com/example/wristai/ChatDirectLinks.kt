package com.example.wristai

import android.content.Context
import android.os.SystemClock
import com.example.voiceai.talkcore.TalkGroup
import com.example.voiceai.talkcore.DirectChatConnection
import com.example.voiceai.talkcore.DirectChatRelay
import com.example.voiceai.talkcore.DirectChatPacket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

/** Foreground-only direct links. The host sees only addressed SDP and ICE signaling. */
internal class ChatDirectLinks(
    private val context: Context,
    private val group: TalkGroup,
    private val scope: CoroutineScope,
    private val onPacket: (String, DirectChatPacket) -> Unit,
    private val onPhotoStatus: (String, String, Boolean, String) -> Unit,
    private val onVideo: (String, org.webrtc.VideoTrack?) -> Unit,
    /** 主機上有別人加密給我的照片（直連不通時走中繼）：(寄件人, 照片 id)。 */
    private val onRelayPhoto: (String, String) -> Unit = { _, _ -> },
    /** 收件人已經從主機取走我加密的照片：(收件人, 照片 id)。 */
    private val onRelayAck: (String, String) -> Unit = { _, _ -> },
) {
    private data class Link(val sid: String, val connection: TalkP2P, val signals: Channel<JSONObject>, val openedAt: Long, val offering: Boolean)
    private val identity = TalkStore.identity(context, group.base)
    val self = identity?.id
    var peers = group.members.map { it.id }.filter { it != self }.toSet()
        private set
    private val endpoint = "${group.base}/v1/talk/groups/${group.id}/direct"
    private val links = mutableMapOf<String, Link>()
    private val beforeOffer = mutableMapOf<String, MutableList<JSONObject>>()
    private var stunPort = 0
    private var relay: DirectChatRelay? = null
    /** 中繼帳密 http 主機也要（2026-12-07：正式主機是 http，原本只限 https → 中繼從沒用到）。帳密約 20–30 分鐘過期、有配額，
     *  且同一條連線上本來就帶著聯絡人 token，多帶中繼帳密不會更不安全。 */
    private val relayAllowed = group.base.startsWith("https://", ignoreCase = true) || group.base.startsWith("http://", ignoreCase = true)
    private var polling: Job? = null
    private var enabled = false
    private var negotiatedHost = false

    fun start() {
        if (enabled || identity == null) return
        enabled = true
        polling = scope.launch {
            while (isActive) {
                val data = request("GET", url = if (relayAllowed) "$endpoint?relay=1" else endpoint)
                if (data?.has("signals") == true) {
                    negotiatedHost = true
                    stunPort = data.optInt("stun_port")
                    relay = if (relayAllowed) DirectChatConnection.relayFromPoll(data.toString()) else null
                    val statuses = data.optJSONArray("photo_status")
                    if (statuses != null) for (i in 0 until statuses.length()) {
                        val item = statuses.optJSONObject(i) ?: continue
                        val peer = item.optString("to")
                        val photo = item.optString("photo")
                        if (peer in peers && DirectChatPacket.validPhotoId(photo)) {
                            onPhotoStatus(peer, photo, item.optBoolean("preview"), item.optString("decision"))
                        }
                    }
                    data.optJSONArray("relay_photos")?.let { rows ->
                        for (i in 0 until rows.length()) rows.optJSONObject(i)?.let { r ->
                            val from = r.optString("from"); val photo = r.optString("photo")
                            if (from in peers && DirectChatPacket.validPhotoId(photo)) onRelayPhoto(from, photo)
                        }
                    }
                    data.optJSONArray("relay_acks")?.let { rows ->
                        for (i in 0 until rows.length()) rows.optJSONObject(i)?.let { r ->
                            val to = r.optString("to"); val photo = r.optString("photo")
                            if (to in peers && DirectChatPacket.validPhotoId(photo)) onRelayAck(to, photo)
                        }
                    }
                    val signals = data.optJSONArray("signals")
                    if (signals != null) for (i in 0 until signals.length()) {
                        signals.optJSONObject(i)?.let(::receiveSignal)
                    }
                }
                delay(if (data?.has("signals") == true) 1_500 else 8_000)
            }
        }
    }

    fun stop() {
        enabled = false
        negotiatedHost = false
        polling?.cancel()
        polling = null
        for (peer in links.keys.toList()) close(peer)
        beforeOffer.clear()
    }

    fun connect(peer: String) {
        if (!enabled || !negotiatedHost || peer !in peers) return
        val existing = links[peer]
        if (existing != null && !DirectChatConnection.canReplace(
                existing.connection.open, existing.connection.iceFailed, SystemClock.elapsedRealtime() - existing.openedAt,
            )) return
        close(peer)
        open(peer, UUID.randomUUID().toString().replace("-", ""), true)
    }

    fun send(peer: String, packet: DirectChatPacket): Boolean =
        links[peer]?.connection?.sendPacketText(packet.encode()) == true   // 直接送 talkcore 的字串（不經 org.json，免得 "/" 變 "\/" 變長）

    fun openConnectionId(peer: String): String? = links[peer]?.takeIf { it.connection?.open == true }?.sid

    fun connected(peer: String): Boolean = links[peer]?.connection?.open == true

    fun updatePeers(group: TalkGroup) {
        val updated = group.members.map { it.id }.filter { it != self }.toSet()
        (peers - updated).forEach(::close)
        peers = updated
    }

    suspend fun wakeForPhoto(peer: String, photoId: String, preview: String?): Boolean =
        (request("POST", JSONObject().put("to", peer).put("photo", photoId).put("offer", true).put("preview", preview),
            endpoint.substringBeforeLast('/') + "/photo-wake")?.optBoolean("offered") == true)
            .also { DirectDiag.log("photo wake ${DirectDiag.short(photoId)} offered=$it") }

    suspend fun requestPhoto(peer: String, photoId: String) {
        request("POST", JSONObject().put("from", peer).put("photo", photoId), endpoint.substringBeforeLast('/') + "/photo-request")
    }

    // ---------- 照片中繼（直連不通時；照片已用收件人公鑰加密，主機看不懂） ----------
    private var keys: Map<String, String> = emptyMap()
    private var keysAt = 0L

    /** 成員的裝置公鑰（60 秒內用快取）。 */
    suspend fun memberKey(peer: String): String? {
        if (peer !in keys || SystemClock.elapsedRealtime() - keysAt > 60_000) {
            request("GET", url = endpoint.substringBeforeLast('/') + "/keys")?.optJSONObject("keys")?.let { k ->
                keys = k.keys().asSequence().associateWith { k.optString(it) }
                keysAt = SystemClock.elapsedRealtime()
            }
        }
        return keys[peer]?.takeIf { it.isNotBlank() }
    }

    suspend fun relayPut(peer: String, photoId: String, sealed: ByteArray): Int = withContext(Dispatchers.IO) {
        val token = identity?.token ?: return@withContext 0
        runCatching {
            val conn = (java.net.URL(endpoint.substringBeforeLast('/') + "/relay").openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true; connectTimeout = 8_000; readTimeout = 30_000
                setRequestProperty("Content-Type", "application/octet-stream")
                setRequestProperty("X-Contact-Token", token)
                setRequestProperty("X-To", peer)
                setRequestProperty("X-Photo", photoId)
                setFixedLengthStreamingMode(sealed.size)
            }
            try { conn.outputStream.use { it.write(sealed) }; conn.responseCode } finally { conn.disconnect() }
        }.getOrDefault(0)
    }

    suspend fun relayGet(sender: String, photoId: String): ByteArray? = withContext(Dispatchers.IO) {
        val token = identity?.token ?: return@withContext null
        runCatching {
            val url = endpoint.substringBeforeLast('/') + "/relay?from=" + java.net.URLEncoder.encode(sender, "UTF-8") + "&photo=" + photoId
            val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 8_000; readTimeout = 30_000
                setRequestProperty("X-Contact-Token", token)
            }
            try {
                if (conn.responseCode != 200) { DirectDiag.log("relay get ${DirectDiag.short(photoId)} -> ${conn.responseCode}"); null }
                else conn.inputStream.use { it.readBytes() }
            } finally { conn.disconnect() }
        }.getOrNull()
    }

    suspend fun relayAck(sender: String, photoId: String) {
        request("POST", JSONObject().put("from", sender).put("photo", photoId), endpoint.substringBeforeLast('/') + "/relay-ack")
    }

    suspend fun locationSlot(active: Boolean): Boolean =
        request("POST", JSONObject().put("active", active), endpoint.substringBeforeLast('/') + "/location-slot")
            ?.optBoolean("active") == true

    fun setVideoMedia(peer: String, audio: org.webrtc.AudioTrack?, video: org.webrtc.VideoTrack?) {
        links[peer]?.connection?.setVideoMedia(audio, video)
    }

    private fun receiveSignal(body: JSONObject) {
        val peer = body.optString("from")
        val sid = body.optString("sid")
        if (peer !in peers || sid.isBlank()) return
        val signal = body.optJSONObject("signal") ?: return
        val current = links[peer]
        when {
            current?.sid == sid -> {
                if (signal.optString("type") != "cand") DirectDiag.log("got signal ${signal.optString("type")} ${DirectDiag.short(sid)} from ${DirectDiag.short(peer)}")
                current.connection.onSignal(signal)
            }
            signal.optString("type") == "offer" -> {
                DirectDiag.log("got signal offer ${DirectDiag.short(sid)} from ${DirectDiag.short(peer)} (new sid)")
                if (current != null && !DirectChatConnection.acceptsOffer(
                        self.orEmpty(), peer, current.offering, current.connection.open, current.connection.iceFailed,
                        SystemClock.elapsedRealtime() - current.openedAt,
                    )) { DirectDiag.log("offer ignored ${DirectDiag.short(sid)} (keep ${DirectDiag.short(current.sid)})"); return }
                close(peer)
                open(peer, sid, false)?.let { connection ->
                    connection.onSignal(signal)
                    beforeOffer.remove(sid)?.forEach(connection::onSignal)
                }
            }
            signal.optString("type") == "cand" -> {
                if (sid !in beforeOffer && beforeOffer.size >= 8) beforeOffer.remove(beforeOffer.keys.first())
                beforeOffer.getOrPut(sid) { mutableListOf() }.let {
                    if (it.size < 32) it.add(signal) else DirectDiag.once("early-$sid", 10_000, "early cand dropped ${DirectDiag.short(sid)}")
                }
            }
        }
    }

    private fun open(peer: String, sid: String, offerer: Boolean): TalkP2P? {
        val outgoing = Channel<JSONObject>(40)
        val connection = runCatching {
            TalkP2P(context, peer, offerer, TalkP2P.stunUrl(group.base, stunPort),
                sendSig = { outgoing.trySend(it) },
                onLine = { _, _ -> },
                onState = {},
                onPacket = { packet ->
                    val decoded = DirectChatPacket.decode(packet.toString())
                    scope.launch { if (links[peer]?.sid == sid && enabled && decoded != null) onPacket(peer, decoded) }
                },
                videoChat = peers.size in 1..2,
                relay = relay,
                onVideo = { track -> scope.launch { if (links[peer]?.sid == sid && enabled) onVideo(peer, track) } },
            )
        }.getOrNull() ?: return null
        connection.diag = "[${DirectDiag.short(sid)}]"
        DirectDiag.log("attempt ${DirectDiag.short(sid)} peer ${DirectDiag.short(peer)} offerer=$offerer")
        DirectDiag.log("create offerer=$offerer stun=${stunPort > 0} relay=${relay != null} video=${peers.size in 1..2}")
        links[peer] = Link(sid, connection, outgoing, SystemClock.elapsedRealtime(), offerer)
        scope.launch {
            for (signal in outgoing) {
                if (links[peer]?.sid != sid || !enabled) break
                val body = JSONObject().put("to", peer).put("sid", sid).put("signal", signal)
                var code = requestCode("POST", body)
                if (code != 200 && links[peer]?.sid == sid && enabled) { delay(800); code = requestCode("POST", body) }   // 主機忙（429）時重送一次
                if (code != 200 || signal.optString("type") != "cand") {
                    DirectDiag.log("POST signal ${signal.optString("type")} ${DirectDiag.short(sid)} -> $code")
                }
            }
        }
        return connection
    }

    private fun close(peer: String) {
        links.remove(peer)?.let { link ->
            link.signals.cancel()
            onVideo(peer, null)
            link.connection.close()
        }
    }

    private suspend fun request(method: String, body: JSONObject? = null, url: String = endpoint): JSONObject? = withContext(Dispatchers.IO) {
        val token = identity?.token ?: return@withContext null
        val res = runCatching { RemoteTalk.http(method, url, body, contactToken = token, readMs = 4_000) }.getOrNull()
        val path = url.substringAfterLast('/').substringBefore('?')
        if (res?.first != 200 && !(method == "POST" && path == "direct")) DirectDiag.once("req-$method-$path", 10_000, "$method $path -> ${res?.first ?: "error"}")
        res?.takeIf { it.first == 200 }?.second
    }

    private suspend fun requestCode(method: String, body: JSONObject): Int = withContext(Dispatchers.IO) {
        val token = identity?.token ?: return@withContext 0
        runCatching { RemoteTalk.http(method, endpoint, body, contactToken = token, readMs = 4_000).first }.getOrDefault(0)
    }
}
