package com.example.wristai

import android.content.Context
import android.location.Location
import android.net.Uri
import android.os.SystemClock
import android.util.AtomicFile
import android.util.Base64
import com.example.voiceai.shared.GeoFix
import com.example.voiceai.talkcore.TalkGroup
import com.example.voiceai.talkcore.DirectChatPacket
import com.example.voiceai.talkcore.DirectChatPacket.Companion.CHUNK_BYTES
import com.example.voiceai.talkcore.DirectChatPacket.Companion.MAX_PHOTO_BYTES
import com.example.voiceai.talkcore.DirectChatPacket.Companion.SHARE_MS
import com.example.voiceai.talkcore.DirectChatPacket.Companion.STALE_MS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

internal class ChatDirectMedia(
    private val context: Context,
    group: TalkGroup,
    private val scope: CoroutineScope,
) {
    data class Photo(val id: String, val file: File, val sender: String?, val pending: Set<String>, val delivered: Set<String>)
    data class Position(val fix: GeoFix, val receivedAt: Long, val expiresAt: Long)
    private data class Incoming(val id: String, val chunks: Array<ByteArray?>)

    private val directory = File(context.filesDir, "direct-chat/${sha256(group.key)}").apply { mkdirs() }
    private val metadata = AtomicFile(File(directory, "photos.json"))
    private val mutablePhotos = MutableStateFlow(loadPhotos())
    val photos: StateFlow<List<Photo>> = mutablePhotos
    private val mutablePositions = MutableStateFlow<Map<String, Position>>(emptyMap())
    val positions: StateFlow<Map<String, Position>> = mutablePositions
    private val mutableSharing = MutableStateFlow(false)
    val sharing: StateFlow<Boolean> = mutableSharing
    private val incoming = mutableMapOf<String, Incoming>()
    private val attempted = mutableMapOf<Pair<String, String>, Long>()
    private val woke = mutableSetOf<Pair<String, String>>()
    private val deadlines = mutableMapOf<String, Long>()
    private val receipts = mutableMapOf<String, Long>()
    private val mutableSending = MutableStateFlow<Set<String>>(emptySet())
    val sending: StateFlow<Set<String>> = mutableSending
    private val chatKey = group.key
    private var foreground = false
    private var viewingPhotos = false
    private val links = ChatDirectLinks(context, group, scope, ::receive, ::receiveVideoTrack)
    val video: ChatDirectVideo = ChatDirectVideo(context, links, scope)
    private var work: Job? = null
    private var gps: Job? = null

    fun start() {
        if (work?.isActive == true) return
        links.start()
        if (foreground) video.start()
        work = scope.launch {
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                deadlines.entries.removeAll { it.value <= now }
                mutableSending.value = deadlines.keys.toSet()
                mutablePositions.value = mutablePositions.value.filterValues { it.expiresAt > now }
                for (photo in photos.value.filter { it.id in deadlines && it.pending.isNotEmpty() }) {
                    for (peer in photo.pending.intersect(links.peers)) {
                        if (SystemClock.elapsedRealtime() >= (deadlines[photo.id] ?: 0L)) break
                        if (!links.connected(peer)) {
                            links.connect(peer)
                            if (woke.add(photo.id to peer)) links.wakeForPhoto(peer, photo.id)
                            continue
                        }
                        val key = photo.id to peer
                        if (now - (attempted[key] ?: -RETRY_MS) < RETRY_MS) continue
                        attempted[key] = now
                        sendPhoto(peer, photo)
                    }
                }
                delay(1_000)
            }
        }
    }

    fun stop() {
        stopLocation()
        work?.cancel()
        work = null
        video.stop()
        links.stop()
        incoming.clear()
        attempted.clear()
        deadlines.clear()
        woke.clear()
        mutableSending.value = emptySet()
        mutablePositions.value = emptyMap()
    }

    suspend fun addPhoto(uri: Uri): Boolean {
        if (links.peers.isEmpty() || photos.value.size >= MAX_PHOTOS) return false
        val id = UUID.randomUUID().toString().replace("-", "")
        val file = withContext(Dispatchers.IO) { FoodPhotos.encode(context, uri, File(directory, "$id.jpg")) }
            ?.takeIf { it.length() in 1..MAX_PHOTO_BYTES.toLong() } ?: return false
        if (!savePhotos(photos.value + Photo(id, file, null, links.peers, emptySet()))) return false
        retryPhoto(id)
        return true
    }

    fun retryPhoto(id: String) {
        if (!hasPending(id)) return
        attempted.keys.removeAll { it.first == id }
        woke.removeAll { it.first == id }
        deadlines.remove(id)
        resumePhotoAttempt(id, SEND_LIMIT_MS)
        IncomingPhotoWorker.enqueueSend(context, chatKey, id, System.currentTimeMillis() + SEND_LIMIT_MS)
    }

    fun resumePhotoAttempt(id: String, remaining: Long) {
        if (remaining <= 0 || !hasPending(id) || id in deadlines) return
        deadlines[id] = SystemClock.elapsedRealtime() + remaining.coerceAtMost(SEND_LIMIT_MS)
        mutableSending.value = deadlines.keys.toSet()
    }

    fun hasPending(photo: String) = photos.value.any { it.id == photo && it.sender == null && it.pending.isNotEmpty() }
    fun receiptSince(photo: String, started: Long) = (receipts[photo] ?: -1L) >= started

    fun updatePeers(group: TalkGroup) {
        links.updatePeers(group)
        if (!video.available) video.stop()
    }

    fun setForeground(value: Boolean) {
        foreground = value
        if (value) video.start()
        else {
            viewingPhotos = false
            stopLocation()
            video.stop()
            mutablePositions.value = emptyMap()
        }
    }

    fun setViewingPhotos(value: Boolean) {
        viewingPhotos = value && foreground
        if (viewingPhotos) TalkMessageNotice.onPhotosRead(context, chatKey)
    }

    private suspend fun sendPhoto(peer: String, photo: Photo) {
        val bytes = withContext(Dispatchers.IO) { runCatching { photo.file.readBytes() }.getOrNull() } ?: return
        val count = (bytes.size + CHUNK_BYTES - 1) / CHUNK_BYTES
        for (i in 0 until count) {
            val part = bytes.copyOfRange(i * CHUNK_BYTES, minOf(bytes.size, (i + 1) * CHUNK_BYTES))
            val packet = DirectChatPacket.Photo(photo.id, i, count, Base64.encodeToString(part, Base64.NO_WRAP))
            var sent = false
            for (attempt in 1..10) {
                sent = links.send(peer, packet)
                if (sent || !links.connected(peer)) break
                delay(100)
            }
            if (!sent) return
        }
    }

    suspend fun startLocation(): Boolean {
        if (gps?.isActive == true || !MainActivity.isVisible || !GeoFix.hasPermission(context) || links.peers.isEmpty()) return false
        if (!links.locationSlot(true)) return false
        if (!MainActivity.isVisible) {
            links.locationSlot(false)
            return false
        }
        mutableSharing.value = true
        val expiresAt = SystemClock.elapsedRealtime() + SHARE_MS
        gps = scope.launch {
            try {
                var last: GeoFix? = null
                var lastSent = 0L
                val sentTo = mutableSetOf<String>()
                while (isActive && SystemClock.elapsedRealtime() < expiresAt) {
                    if (!links.locationSlot(true)) break
                    val fix = GeoFix.current(context, 4_000)
                    val now = SystemClock.elapsedRealtime()
                    if (fix != null && now < expiresAt && System.currentTimeMillis() - fix.at < STALE_MS) {
                        val moved = last?.let { previous ->
                            val meters = FloatArray(1)
                            Location.distanceBetween(previous.lat, previous.lon, fix.lat, fix.lon, meters)
                            meters[0] >= 10f
                        } ?: true
                        if (moved || now - lastSent >= 30_000) {
                            last = fix
                            lastSent = now
                            sentTo.clear()
                        }
                        links.peers.forEach { peer ->
                            if (peer !in sentTo) {
                                links.connect(peer)
                                if (links.send(peer, DirectChatPacket.Position(fix.lat, fix.lon, fix.at, expiresAt - now))) sentTo += peer
                            }
                        }
                    }
                    delay(10_000)
                }
            } finally {
                if (coroutineContext[Job] === gps) stopLocation()
            }
        }
        return true
    }

    fun stopLocation() {
        val wasSharing = mutableSharing.value
        mutableSharing.value = false
        gps?.cancel()
        gps = null
        if (wasSharing) {
            links.peers.forEach { links.send(it, DirectChatPacket.StopLocation) }
            scope.launch { if (!mutableSharing.value) links.locationSlot(false) }
        }
    }

    private fun receive(peer: String, packet: DirectChatPacket) {
        when (packet) {
            is DirectChatPacket.Photo -> receivePhoto(peer, packet)
            is DirectChatPacket.Ack -> {
                val id = packet.id
                val photo = photos.value.firstOrNull { it.id == id && it.sender == null && peer in it.pending } ?: return
                if (savePhotos(photos.value.map { if (it == photo) it.copy(pending = it.pending - peer, delivered = it.delivered + peer) else it })) {
                    attempted.remove(id to peer)
                    if (photo.pending.size == 1) {
                        deadlines.remove(id)
                        mutableSending.value = deadlines.keys.toSet()
                    }
                }
            }
            is DirectChatPacket.Position -> {
                if (!foreground) return
                val limit = if (sharing.value) 3 else 4
                if (peer !in positions.value && positions.value.size >= limit) return
                val now = SystemClock.elapsedRealtime()
                val position = Position(GeoFix(packet.latitude, packet.longitude, 0f, packet.measuredAt), now, now + packet.remainingMs)
                mutablePositions.value = positions.value + (peer to position)
            }
            DirectChatPacket.StopLocation -> mutablePositions.value = positions.value - peer
            DirectChatPacket.JoinVideo -> if (foreground) video.packet(peer, joined = true)
            DirectChatPacket.LeaveVideo -> video.packet(peer, joined = false)
        }
    }

    private fun receiveVideoTrack(peer: String, track: org.webrtc.VideoTrack?) {
        video.remoteTrack(peer, track)
    }

    private fun receivePhoto(peer: String, packet: DirectChatPacket.Photo) {
        val (id, index, count, encoded) = packet
        val ack = DirectChatPacket.Ack(id)
        if (photos.value.any { it.id == id && it.sender == peer }) {
            if (links.send(peer, ack)) receipts[id] = SystemClock.elapsedRealtime()
            return
        }
        if (photos.value.size >= MAX_PHOTOS) return
        val bytes = runCatching { Base64.decode(encoded, Base64.NO_WRAP) }.getOrNull()
            ?.takeIf { it.size in 1..CHUNK_BYTES } ?: return
        val transfer = incoming[peer]?.takeIf { it.id == id && it.chunks.size == count }
            ?: Incoming(id, arrayOfNulls(count)).also { incoming[peer] = it }
        transfer.chunks[index] = bytes
        if (transfer.chunks.any { it == null }) return
        incoming.remove(peer)
        val first = transfer.chunks.firstOrNull() ?: return
        if (first.size < 2 || first[0] != 0xff.toByte() || first[1] != 0xd8.toByte()) return
        val received = java.io.ByteArrayOutputStream().apply { transfer.chunks.forEach { write(checkNotNull(it)) } }.toByteArray()
        val image = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(received, 0, received.size, image)
        if (image.outMimeType != "image/jpeg" || image.outWidth !in 1..FoodPhotos.LONG_EDGE ||
            image.outHeight !in 1..FoodPhotos.LONG_EDGE) return
        val file = File(directory, "${sha256(peer)}-$id.jpg")
        if (runCatching { file.writeBytes(received) }.isFailure) return
        if (savePhotos(photos.value + Photo(id, file, peer, emptySet(), emptySet()))) {
            if (links.send(peer, ack)) receipts[id] = SystemClock.elapsedRealtime()
            if (!viewingPhotos) TalkMessageNotice.onPhotoReceived(context, chatKey)
        }
    }

    private fun loadPhotos(): List<Photo> = runCatching {
        val stored = JSONArray(metadata.readFully().toString(Charsets.UTF_8))
        (0 until stored.length()).mapNotNull {
            val item = stored.getJSONObject(it)
            val id = item.getString("id")
            if (!DirectChatPacket.validPhotoId(id)) return@mapNotNull null
            val sender = item.optString("sender").ifEmpty { null }
            val file = File(directory, if (sender == null) "$id.jpg" else "${sha256(sender)}-$id.jpg")
            if (!file.isFile) return@mapNotNull null
            Photo(id, file, sender, set(item.optJSONArray("pending")), set(item.optJSONArray("delivered")))
        }
    }.getOrDefault(emptyList())

    private fun savePhotos(items: List<Photo>): Boolean {
        val encoded = JSONArray()
        items.forEach { item ->
            encoded.put(JSONObject().put("id", item.id).put("sender", item.sender.orEmpty())
                .put("pending", JSONArray(item.pending)).put("delivered", JSONArray(item.delivered)))
        }
        val saved = runCatching {
            val stream = metadata.startWrite()
            try {
                stream.write(encoded.toString().toByteArray(Charsets.UTF_8))
                metadata.finishWrite(stream)
            } catch (error: Exception) {
                metadata.failWrite(stream)
                throw error
            }
        }.isSuccess
        if (saved) mutablePhotos.value = items
        return saved
    }

    private fun set(values: JSONArray?): Set<String> =
        if (values == null) emptySet() else (0 until values.length()).map { values.getString(it) }.toSet()

    companion object {
        private const val MAX_PHOTOS = 100
        private const val RETRY_MS = 12_000L
        private const val SEND_LIMIT_MS = 30_000L
        private fun sha256(text: String): String = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}
