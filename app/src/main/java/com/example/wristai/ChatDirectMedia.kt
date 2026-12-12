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
import com.example.voiceai.talkcore.DirectChatConnection.PHOTO_SEND_MS
import com.example.voiceai.talkcore.DirectChatPacket.Companion.CHUNK_BYTES
import com.example.voiceai.talkcore.DirectChatPacket.Companion.MAX_PHOTO_BYTES
import com.example.voiceai.talkcore.LocationDuration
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
import org.webrtc.VideoTrack
import java.io.File
import java.security.MessageDigest
import java.util.UUID

internal class ChatDirectMedia(
    private val context: Context,
    group: TalkGroup,
    private val scope: CoroutineScope,
    private val readLocation: suspend () -> GeoFix? = { GeoFix.current(context, 4_000) },
) {
    @Volatile private var currentGroup: TalkGroup = group

    val group get() = currentGroup

    fun queueVideoText(text: String): Boolean {
        if (video.local.value == null) return false
        val g = currentGroup
        val me = TalkGroups.myId(context, g.base) ?: return false
        ChatMessageOutbox.forChat(context, g, me).enqueue("text", text)
        return true
    }

    /** 我開了視訊：對話裡放一則「邀請視訊」（主機會推播給對方）。 */
    fun sendVideoInvite() {
        val g = currentGroup
        scope.launch { runCatching { TalkGroups.sendVideoInvite(context, g) }.onFailure { DirectDiag.log("video invite failed ${it.message}") } }
    }

    data class Photo(
        val id: String, val file: File, val sender: String?, val pending: Set<String>, val delivered: Set<String>,
        val cancelled: Boolean = false, val previewsReceived: Set<String> = emptySet(),
        val decisions: Map<String, String> = emptyMap(), val offersSent: Set<String> = emptySet(),
    ) {
        val eligiblePeers get() = pending.filterNotTo(mutableSetOf()) { decisions[it] in setOf("paused", "declined") }
    }
    data class LocationMessage(
        val id: String, val sender: String?, val at: Long, val live: Boolean, val fix: GeoFix?,
        val activeUntil: Long = 0L, val pending: Set<String> = emptySet(),
        val cancelled: Boolean = false, val delivered: Set<String> = emptySet(),
    )
    private data class Incoming(val id: String, val chunks: Array<ByteArray?>)

    private val directory = File(context.filesDir, "direct-chat/${sha256(group.key)}").apply { mkdirs() }
    private val metadata = AtomicFile(File(directory, "photos.json"))
    private val mutablePhotos = MutableStateFlow(loadPhotos())
    val photos: StateFlow<List<Photo>> = mutablePhotos
    private val locationFile = AtomicFile(File(directory, "locations.json"))
    private val mutableLocations = MutableStateFlow(loadLocations())
    val locations: StateFlow<List<LocationMessage>> = mutableLocations
    private val mutableSendingSpots = MutableStateFlow<Set<String>>(emptySet())
    val sendingSpots: StateFlow<Set<String>> = mutableSendingSpots
    private val spotJobs = mutableMapOf<String, Job>()
    private val liveByPeer = mutableMapOf<String, String>()
    private var localLive: String? = null
    private val mutableSharing = MutableStateFlow(false)
    val sharing: StateFlow<Boolean> = mutableSharing
    private val incoming = mutableMapOf<String, Incoming>()
    private val attempted = mutableMapOf<Pair<String, String>, Long>()
    private val previews = mutableMapOf<String, String?>()
    private val ready = mutableSetOf<Pair<String, String>>()
    private val nextOffer = mutableMapOf<Pair<String, String>, Long>()
    private val woke = mutableSetOf<Pair<String, String>>()
    private val deadlines = mutableMapOf<String, Long>()
    private val receipts = mutableMapOf<String, Long>()
    private val mutableSending = MutableStateFlow<Set<String>>(emptySet())
    val sending: StateFlow<Set<String>> = mutableSending
    private val chatKey = group.key
    private var foreground = false
    private var viewingPhotos = false
    private val links = ChatDirectLinks(context, group, scope, ::receive, ::receivePhotoStatus, ::receiveVideoTrack,
        onRelayPhoto = ::receiveRelayPhoto, onRelayAck = ::markDelivered)
    /** 直連多久連不上就改走主機中繼（照片已加密）。 */
    private val relayWaitStarted = mutableMapOf<Pair<String, String>, Long>()
    private val relayed = mutableSetOf<Pair<String, String>>()
    /** 直連開著、對方也要了（ready），但一直沒 ack 的開始時間：太久就也走中繼（2026-12-07 實測：通道開著但分段一直湊不齊）。 */
    private val stuckSince = mutableMapOf<Pair<String, String>, Long>()
    private val relayBusy = mutableSetOf<Pair<String, String>>()
    val video: ChatDirectVideo = ChatDirectVideo(context, links, scope, this) { connected ->
        val g = currentGroup
        scope.launch { runCatching { TalkGroups.sendVideoEnd(context, g, connected) }.onFailure { DirectDiag.log("video end failed ${it.message}") } }
    }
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
                for (photo in photos.value.filter { it.id in deadlines && it.pending.isNotEmpty() }) {
                    for (peer in photo.eligiblePeers.intersect(links.peers)) {
                        if (SystemClock.elapsedRealtime() >= (deadlines[photo.id] ?: 0L)) break
                        val key = photo.id to peer
                        if (photo.id !in previews) previews[photo.id] = preview(photo.file)
                        if (woke.add(key) && links.wakeForPhoto(peer, photo.id, previews[photo.id])) {
                            val current = photos.value
                            savePhotos(current.map {
                                if (it.id == photo.id && it.sender == null) it.copy(offersSent = it.offersSent + peer) else it
                            })
                        }
                        if (!links.connected(peer)) {
                            DirectDiag.once("wait-${photo.id}-$peer", 10_000, "photo waiting ${DirectDiag.short(photo.id)}: link not open")
                            ready.remove(key)
                            links.connect(peer)
                            val waited = now - relayWaitStarted.getOrPut(key) { now }
                            if (waited >= RELAY_AFTER_MS && key !in relayed && relayBusy.add(key)) {
                                scope.launch { try { relayPhoto(peer, photo) } finally { relayBusy.remove(key) } }
                            }
                            continue
                        }
                        relayWaitStarted.remove(key)
                        if (key !in ready) {
                            if (now >= nextOffer.getOrDefault(key, 0L)) {
                                nextOffer[key] = now + 2_000L
                                val ok = links.send(peer, DirectChatPacket.PhotoOffer(photo.id, previews[photo.id]))
                                DirectDiag.once("offer-${photo.id}-$peer", 10_000, "photo offer sent ${DirectDiag.short(photo.id)} ok=$ok")
                            }
                            continue
                        }
                        val stuck = now - stuckSince.getOrPut(key) { now }
                        if (stuck >= STUCK_RELAY_MS && key !in relayed && relayBusy.add(key)) {
                            DirectDiag.log("photo ${DirectDiag.short(photo.id)} not acked after ${stuck / 1000}s on open link: relay")
                            scope.launch { try { relayPhoto(peer, photo) } finally { relayBusy.remove(key) } }
                        }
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
        ready.clear()
        previews.clear()
        nextOffer.clear()
        mutableSending.value = emptySet()
    }

    /** 送幾張照片。用聊天室自己的 scope：「＋」選單一關掉，畫面的 scope 就取消了，照片會送不出去（2026-12-08 使用者「送出後對話框沒反應」）。 */
    fun sendPhotos(uris: List<Uri>, onFail: () -> Unit) {
        scope.launch {
            for (u in uris) if (!addPhoto(u)) { withContext(Dispatchers.Main) { onFail() }; break }
        }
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
        ready.removeAll { it.first == id }
        nextOffer.keys.removeAll { it.first == id }
        deadlines.remove(id)
        resumePhotoAttempt(id, PHOTO_SEND_MS)
        IncomingPhotoWorker.enqueueSend(context, chatKey, id, System.currentTimeMillis() + PHOTO_SEND_MS)
    }

    fun cancelPhoto(id: String): Boolean {
        val photo = photos.value.firstOrNull {
            it.id == id && it.sender == null && !it.cancelled && it.pending.isNotEmpty()
        } ?: return false
        if (!savePhotos(photos.value.map { if (it == photo) it.copy(cancelled = true) else it })) return false
        deadlines.remove(id)
        attempted.keys.removeAll { it.first == id }
        woke.removeAll { it.first == id }
        ready.removeAll { it.first == id }
        nextOffer.keys.removeAll { it.first == id }
        mutableSending.value = deadlines.keys.toSet()
        IncomingPhotoWorker.cancelSend(context, chatKey, id)
        return true
    }

    fun resumePhotoAttempt(id: String, remaining: Long) {
        if (remaining <= 0 || !hasPending(id) || id in deadlines) return
        deadlines[id] = SystemClock.elapsedRealtime() + remaining.coerceAtMost(PHOTO_SEND_MS)
        mutableSending.value = deadlines.keys.toSet()
    }

    /** 有照片正在傳或正在收（App 切到背景時先不要關直連，讓它傳完）。 */
    fun busy(): Boolean = deadlines.isNotEmpty() || incoming.isNotEmpty() || relayBusy.isNotEmpty()

    fun hasPending(photo: String) = photos.value.any { it.id == photo && it.sender == null && !it.cancelled && it.eligiblePeers.isNotEmpty() }
    fun receiptSince(photo: String, started: Long) = (receipts[photo] ?: -1L) >= started

    fun updatePeers(group: TalkGroup) {
        currentGroup = group
        links.updatePeers(group)
        if (!video.available) video.stop()
    }

    fun setForeground(value: Boolean) {
        foreground = value
        if (value) video.start()
        else {
            viewingPhotos = false
            // 視訊中離開聊天室（縮小、換頁、子母畫面）不掛斷（使用者 2026-12-08）
            if (video.local.value == null) video.stop()
            spotJobs.values.toList().forEach { it.cancel() }
        }
    }

    fun setViewingPhotos(value: Boolean) {
        viewingPhotos = value && foreground
        if (viewingPhotos) TalkMessageNotice.onPhotosRead(context, chatKey)
    }

    suspend fun requestPhoto(sender: String, photo: String) {
        if (sender in links.peers) links.requestPhoto(sender, photo)
    }

    fun askForPhoto(sender: String, photo: String) {
        if (sender !in links.peers) return
        if (links.connected(sender)) links.send(sender, DirectChatPacket.PhotoFetch(photo))
        else links.connect(sender)
    }

    private suspend fun preview(file: File): String? = withContext(Dispatchers.IO) {
        val bitmap = android.graphics.BitmapFactory.decodeFile(file.path) ?: return@withContext null
        val ratio = 64f / maxOf(bitmap.width, bitmap.height)
        val thumb = android.graphics.Bitmap.createScaledBitmap(
            bitmap, (bitmap.width * ratio).toInt().coerceAtLeast(1), (bitmap.height * ratio).toInt().coerceAtLeast(1), true,
        )
        val bytes = java.io.ByteArrayOutputStream()
        thumb.compress(android.graphics.Bitmap.CompressFormat.JPEG, 45, bytes)
        Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP).takeIf { it.length <= DirectChatPacket.PREVIEW_BASE64_LIMIT }
    }

    /** 直連不通：用收件人的裝置公鑰加密，交給主機轉送（主機看不懂內容）。 */
    private suspend fun relayPhoto(peer: String, photo: Photo) {
        val key = photo.id to peer
        val pk = links.memberKey(peer)
        if (pk == null) { DirectDiag.once("nokey-$peer", 30_000, "relay skipped ${DirectDiag.short(photo.id)}: peer has no device key"); return }
        val sealed = withContext(Dispatchers.Default) {
            runCatching { PhotoSeal.seal(pk, photo.id, photo.file.readBytes()) }.getOrNull()
        } ?: return
        val code = links.relayPut(peer, photo.id, sealed)
        DirectDiag.log("relay put ${DirectDiag.short(photo.id)} ${sealed.size} bytes -> $code")
        if (code == 200) relayed.add(key)
    }

    /** 主機上有別人加密給我的照片：允許自動接收（或我按了下載）就取下來、解開、存起來，回 ack 讓主機刪掉。 */
    private fun receiveRelayPhoto(sender: String, photo: String) {
        val key = photo to sender
        if (photos.value.any { it.id == photo && it.sender == sender }) {
            scope.launch { links.relayAck(sender, photo) }
            return
        }
        if (!TalkMessageNotice.photoAllowed(context, chatKey, sender, photo) || !relayBusy.add(key)) return
        scope.launch {
            try {
                val blob = links.relayGet(sender, photo) ?: return@launch
                val jpeg = withContext(Dispatchers.Default) { runCatching { PhotoSeal.open(context, photo, blob) }.getOrNull() }
                if (jpeg == null) { DirectDiag.log("relay open failed ${DirectDiag.short(photo)}"); return@launch }
                if (storeReceived(sender, photo, jpeg)) {
                    links.relayAck(sender, photo)
                    DirectDiag.log("relay photo complete ${DirectDiag.short(photo)} ${jpeg.size} bytes")
                }
            } finally { relayBusy.remove(key) }
        }
    }

    private suspend fun sendPhoto(peer: String, photo: Photo) {
        val bytes = withContext(Dispatchers.IO) { runCatching { photo.file.readBytes() }.getOrNull() } ?: return
        val count = (bytes.size + CHUNK_BYTES - 1) / CHUNK_BYTES
        for (i in 0 until count) {
            val part = bytes.copyOfRange(i * CHUNK_BYTES, minOf(bytes.size, (i + 1) * CHUNK_BYTES))
            val packet = DirectChatPacket.Photo(photo.id, i, count, Base64.encodeToString(part, Base64.NO_WRAP))
            var sent = false
            for (attempt in 1..10) {
                if (SystemClock.elapsedRealtime() >= (deadlines[photo.id] ?: 0L) ||
                    photos.value.none { it.id == photo.id && !it.cancelled && peer in it.eligiblePeers }
                ) return
                sent = links.send(peer, packet)
                if (sent || !links.connected(peer)) break
                delay(100)
            }
            if (!sent) { DirectDiag.log("photo chunks sent ${DirectDiag.short(photo.id)} $i/$count stopped"); return }
        }
        DirectDiag.log("photo chunks sent ${DirectDiag.short(photo.id)} $count/$count ${bytes.size} bytes")
    }

    /** 連續分享位置，同樣用聊天室的 scope（選單關掉也不會被取消）。 */
    fun startLocation(onFail: () -> Unit, duration: LocationDuration = LocationDuration.FIFTEEN_MINUTES) {
        scope.launch { if (!startLocation(duration)) withContext(Dispatchers.Main) { onFail() } }
    }

    suspend fun startLocation(duration: LocationDuration = LocationDuration.FIFTEEN_MINUTES): Boolean {
        if (gps?.isActive == true || !MainActivity.isVisible || !GeoFix.hasPermission(context) || links.peers.isEmpty()) return false
        if (!links.locationSlot(true)) return false
        if (!MainActivity.isVisible) {
            links.locationSlot(false)
            return false
        }
        mutableSharing.value = true
        val startedAt = System.currentTimeMillis()
        val id = UUID.randomUUID().toString().replace("-", "")
        localLive = id
        if (!saveLocation(LocationMessage(id, null, startedAt, true, null, duration.deadline(startedAt)))) {
            stopLocation()
            return false
        }
        if (!LiveLocationService.begin(context)) { stopLocation(); return false }
        val expiresAt = duration.deadline(SystemClock.elapsedRealtime())
        gps = scope.launch {
            try {
                var last: GeoFix? = null
                var lastSent = 0L
                val sentTo = mutableSetOf<String>()
                while (isActive && SystemClock.elapsedRealtime() < expiresAt) {
                    if (!GeoFix.hasPermission(context)) break
                    if (!links.locationSlot(true)) break
                    val fix = try { readLocation() }
                        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                        catch (_: Exception) { null }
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
                            locations.value.firstOrNull { it.sender == null && it.id == id }
                                ?.let { saveLocation(it.copy(fix = fix)) }
                        }
                        links.peers.forEach { peer ->
                            if (peer !in sentTo) {
                                links.connect(peer)
                                if (links.send(peer, DirectChatPacket.Position(fix.lat, fix.lon, fix.at, duration.packetLease(expiresAt - now), id))) sentTo += peer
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
        LiveLocationService.refresh()
        gps?.cancel()
        gps = null
        localLive?.let { stopLocationRow(null, it) }
        localLive = null
        if (wasSharing) {
            links.peers.forEach { links.send(it, DirectChatPacket.StopLocation) }
            scope.launch { if (!mutableSharing.value) links.locationSlot(false) }
        }
    }

    fun sendCurrentLocation(duringVideo: Boolean = false): Boolean {
        val track = if (duringVideo) video.local.value ?: return false else null
        if ((!foreground && track == null) || !GeoFix.hasPermission(context) || links.peers.isEmpty()) return false
        val id = UUID.randomUUID().toString().replace("-", "")
        if (!saveLocation(LocationMessage(id, null, System.currentTimeMillis(), false, null, pending = links.peers))) return false
        retrySpot(id, track)
        return true
    }

    fun sendSelectedLocation(fix: GeoFix): Boolean {
        if (!com.example.voiceai.talkcore.LocationDraft(fix.lat, fix.lon, fix.place.orEmpty()).valid || !foreground || links.peers.isEmpty()) return false
        val id = UUID.randomUUID().toString().replace("-", "")
        if (!saveLocation(LocationMessage(id, null, System.currentTimeMillis(), false, fix, pending = links.peers))) return false
        retrySpot(id)
        return true
    }

    fun retrySpot(id: String, videoTrack: VideoTrack? = null) {
        fun canSend() = if (videoTrack == null) foreground else video.local.value === videoTrack && MainActivity.isVisible
        val entry = locations.value.firstOrNull { it.id == id && it.sender == null && !it.live && !it.cancelled && it.pending.isNotEmpty() } ?: return
        if (!canSend() || spotJobs[id]?.isActive == true) return
        mutableSendingSpots.value += id
        spotJobs[id] = scope.launch {
            try {
                val fix = entry.fix ?: GeoFix.current(context, 8_000)
                    ?.takeIf { System.currentTimeMillis() - it.at < STALE_MS } ?: return@launch
                if (entry.fix == null && !saveLocation(entry.copy(fix = fix))) return@launch
                val started = SystemClock.elapsedRealtime()
                val end = started + SEND_LIMIT_MS
                while (canSend() && SystemClock.elapsedRealtime() < end) {
                    val current = locations.value.firstOrNull { it.sender == null && it.id == id } ?: break
                    if (current.cancelled || current.pending.isEmpty()) break
                    // 直連一直不通（對方沒開這個聊天室，iPhone／iPad 在背景就不會接直連）：改當一般聊天訊息經大D的主機送，
                    // 對方會收到通知、打開就看得到（使用者 2026-12-08：GPS 無法傳送）。成功後這一列由主機那則取代。
                    if (SystemClock.elapsedRealtime() - started >= SPOT_HOST_AFTER_MS) {
                        val g = currentGroup
                        val ok = runCatching { TalkGroups.sendLocation(context, g, fix) }
                            .onFailure { DirectDiag.log("spot ${DirectDiag.short(id)} via host failed ${it.message}") }.isSuccess
                        if (ok) {
                            DirectDiag.log("spot ${DirectDiag.short(id)} sent via host (direct link not answered)")
                            removeLocation(id)
                            break
                        }
                    }
                    for (peer in current.pending.intersect(links.peers)) {
                        links.connect(peer)
                        links.send(peer, DirectChatPacket.Spot(id, fix.lat, fix.lon, fix.at))
                    }
                    delay(2_000)
                }
            } finally {
                mutableSendingSpots.value -= id
                spotJobs.remove(id)
            }
        }
    }

    fun cancelSpot(id: String): Boolean {
        val spot = locations.value.firstOrNull {
            it.id == id && it.sender == null && !it.live && !it.cancelled && it.pending.isNotEmpty()
        } ?: return false
        if (!saveLocation(spot.copy(cancelled = true))) return false
        spotJobs.remove(id)?.cancel()
        mutableSendingSpots.value -= id
        return true
    }

    private fun stopLocationRow(sender: String?, id: String) {
        locations.value.firstOrNull { it.sender == sender && it.id == id }
            ?.let { saveLocation(it.copy(activeUntil = 0L)) }
    }

    private fun receive(peer: String, packet: DirectChatPacket) {
        when (packet) {
            is DirectChatPacket.PhotoOffer -> {
                DirectDiag.log("photo offer received ${DirectDiag.short(packet.id)} from ${DirectDiag.short(peer)} allowed=${TalkMessageNotice.photoAllowed(context, chatKey, peer, packet.id)}")
                TalkMessageNotice.onPhotoOffer(context, mapOf(
                    "me" to links.self.orEmpty(), "gid" to chatKey.substringAfterLast('|'), "from" to peer, "photo" to packet.id,
                    "preview" to packet.preview.orEmpty(),
                ))
                if (TalkMessageNotice.photoAllowed(context, chatKey, peer, packet.id)) {
                    DirectDiag.log("photo ready sent ${DirectDiag.short(packet.id)} ok=${links.send(peer, DirectChatPacket.PhotoReady(packet.id))}")
                }
            }
            is DirectChatPacket.PhotoFetch -> {
                DirectDiag.log("photo fetch received ${DirectDiag.short(packet.id)}")
                if (photos.value.any { it.id == packet.id && it.sender == null && !it.cancelled && peer in it.pending }) {
                    resumePhotoAttempt(packet.id, PHOTO_SEND_MS)
                }
            }
            is DirectChatPacket.PhotoReady -> {
                DirectDiag.log("photo ready received ${DirectDiag.short(packet.id)}")
                if (photos.value.any { it.id == packet.id && it.sender == null && !it.cancelled && peer in it.pending }) {
                    ready.add(packet.id to peer)
                }
            }
            is DirectChatPacket.Photo -> if (TalkMessageNotice.photoAllowed(context, chatKey, peer, packet.id)) receivePhoto(peer, packet)
                else DirectDiag.once("notallowed-${packet.id}", 10_000, "photo chunk dropped ${DirectDiag.short(packet.id)}: not allowed (auto-receive off, not requested)")
            is DirectChatPacket.Ack -> {
                DirectDiag.log("photo ack received ${DirectDiag.short(packet.id)}")
                markDelivered(peer, packet.id)
            }
            is DirectChatPacket.Position -> {
                if (!foreground) return
                val now = System.currentTimeMillis()
                val id = packet.session ?: liveByPeer[peer] ?: locations.value.lastOrNull {
                    it.sender == peer && it.live && it.activeUntil > now
                }?.id ?: UUID.randomUUID().toString().replace("-", "")
                liveByPeer.put(peer, id)?.takeIf { it != id }?.let { stopLocationRow(peer, it) }
                val previous = locations.value.firstOrNull { it.sender == peer && it.id == id }
                if (previous?.fix?.at?.let { it > packet.measuredAt } == true) return
                saveLocation(LocationMessage(id, peer, previous?.at ?: now, true,
                    GeoFix(packet.latitude, packet.longitude, 0f, packet.measuredAt), now + packet.remainingMs))
            }
            is DirectChatPacket.Spot -> {
                val exists = locations.value.any { it.id == packet.id && it.sender == peer }
                val fix = GeoFix(packet.latitude, packet.longitude, 0f, packet.measuredAt)
                if (exists || saveLocation(LocationMessage(packet.id, peer, System.currentTimeMillis(), false, fix))) {
                    links.send(peer, DirectChatPacket.SpotAck(packet.id))
                }
            }
            is DirectChatPacket.SpotAck -> locations.value.firstOrNull {
                it.id == packet.id && it.sender == null && !it.live && peer in it.pending
            }?.let { saveLocation(it.copy(pending = it.pending - peer, delivered = it.delivered + peer)) }
            DirectChatPacket.StopLocation -> liveByPeer.remove(peer)?.let { stopLocationRow(peer, it) }
            is DirectChatPacket.Caption -> video.receiveCaption(peer, packet)
            is DirectChatPacket.Board -> video.board.receive(peer, packet.event)
            is DirectChatPacket.Reaction -> video.receiveReaction(peer, packet)
            DirectChatPacket.JoinVideo -> if (foreground || video.local.value != null) video.packet(peer, joined = true)
            DirectChatPacket.LeaveVideo -> video.packet(peer, joined = false)
        }
    }

    private fun receivePhotoStatus(peer: String, id: String, preview: Boolean, decision: String) {
        val photo = photos.value.firstOrNull { it.id == id && it.sender == null && peer in it.pending } ?: return
        val next = photo.copy(
            previewsReceived = if (preview) photo.previewsReceived + peer else photo.previewsReceived,
            decisions = if (decision in setOf("requested", "paused", "declined")) photo.decisions + (peer to decision) else photo.decisions,
        )
        if (next == photo || !savePhotos(photos.value.map { if (it == photo) next else it })) return
        if (decision == "paused" || decision == "declined") ready.remove(id to peer)
        if (decision == "requested" && !photo.cancelled && photo.decisions[peer] == "paused") {
            resumePhotoAttempt(id, PHOTO_SEND_MS)
        }
    }

    private fun receiveVideoTrack(peer: String, track: org.webrtc.VideoTrack?) {
        video.remoteTrack(peer, track)
    }

    private fun loadLocations(): List<LocationMessage> = runCatching {
        val array = JSONArray(locationFile.readFully().toString(Charsets.UTF_8))
        (0 until array.length()).map { index ->
            val row = array.getJSONObject(index)
            val sender = row.optString("sender").ifBlank { null }
            LocationMessage(row.getString("id"), sender,
                row.getLong("at"), row.optBoolean("live"), GeoFix.fromJson(row.optString("fix").ifBlank { null }),
                if (sender == null) 0L else row.optLong("until"), set(row.optJSONArray("pending")),
                row.optBoolean("cancelled"), set(row.optJSONArray("delivered")))
        }
    }.getOrDefault(emptyList())

    /** 拿掉我送出的一列位置（已改經主機送，對話裡由主機那則取代）。 */
    private fun removeLocation(id: String) {
        val entries = locations.value.filterNot { it.id == id && it.sender == null }
        val encoded = JSONArray(entries.map {
            JSONObject().put("id", it.id).put("sender", it.sender.orEmpty()).put("at", it.at)
                .put("live", it.live).put("fix", it.fix?.toJson().orEmpty()).put("until", it.activeUntil)
                .put("pending", JSONArray(it.pending)).put("cancelled", it.cancelled)
                .put("delivered", JSONArray(it.delivered))
        })
        if (saveJson(locationFile, encoded)) mutableLocations.value = entries
    }

    private fun saveLocation(row: LocationMessage): Boolean {
        val entries = (locations.value.filterNot { it.id == row.id && it.sender == row.sender } + row)
            .sortedBy { it.at }.takeLast(2_000)
        val encoded = JSONArray(entries.map {
            JSONObject().put("id", it.id).put("sender", it.sender.orEmpty()).put("at", it.at)
                .put("live", it.live).put("fix", it.fix?.toJson().orEmpty()).put("until", it.activeUntil)
                .put("pending", JSONArray(it.pending)).put("cancelled", it.cancelled)
                .put("delivered", JSONArray(it.delivered))
        })
        if (!saveJson(locationFile, encoded)) return false
        mutableLocations.value = entries
        return true
    }

    /** 收件人收到了（直連 ack，或從主機中繼取走）。 */
    private fun markDelivered(peer: String, id: String) {
        val photo = photos.value.firstOrNull { it.id == id && it.sender == null && peer in it.pending } ?: return
        if (savePhotos(photos.value.map { if (it == photo) it.copy(pending = it.pending - peer, delivered = it.delivered + peer) else it })) {
            attempted.remove(id to peer)
            relayed.remove(id to peer); relayWaitStarted.remove(id to peer); stuckSince.remove(id to peer)
            if (photo.pending.size == 1) {
                deadlines.remove(id)
                mutableSending.value = deadlines.keys.toSet()
            }
        }
    }

    private fun receivePhoto(peer: String, packet: DirectChatPacket.Photo) {
        val (id, index, count, encoded) = packet
        val ack = DirectChatPacket.Ack(id)
        if (photos.value.any { it.id == id && it.sender == peer }) {
            if (links.send(peer, ack)) receipts[id] = SystemClock.elapsedRealtime()
            return
        }
        if (photos.value.size >= MAX_PHOTOS) { DirectDiag.once("full-$id", 10_000, "photo chunk dropped ${DirectDiag.short(id)}: chat has $MAX_PHOTOS photos"); return }
        val bytes = runCatching { Base64.decode(encoded, Base64.NO_WRAP) }.getOrNull()
            ?.takeIf { it.size in 1..CHUNK_BYTES } ?: run { DirectDiag.log("photo chunk rejected ${DirectDiag.short(id)} #$index"); return }
        val transfer = incoming[peer]?.takeIf { it.id == id && it.chunks.size == count }
            ?: Incoming(id, arrayOfNulls(count)).also { incoming[peer] = it }
        transfer.chunks[index] = bytes
        if (index == 0) DirectDiag.log("photo chunks arriving ${DirectDiag.short(id)} count=$count")
        if (transfer.chunks.any { it == null }) {
            if (index == count - 1) DirectDiag.log("photo chunks ${DirectDiag.short(id)} last arrived, missing ${transfer.chunks.count { it == null }}/$count")
            return
        }
        incoming.remove(peer)
        val received = java.io.ByteArrayOutputStream().apply { transfer.chunks.forEach { write(checkNotNull(it)) } }.toByteArray()
        if (storeReceived(peer, id, received)) {
            val acked = links.send(peer, ack)
            DirectDiag.log("photo complete ${DirectDiag.short(id)} ${received.size} bytes, ack sent=$acked")
            if (acked) receipts[id] = SystemClock.elapsedRealtime()
        }
    }

    /** 檢查是不是正常的 JPEG（大小合理）再存起來、跳通知。直連和中繼共用。 */
    private fun storeReceived(peer: String, id: String, received: ByteArray): Boolean {
        if (photos.value.any { it.id == id && it.sender == peer }) return true
        if (photos.value.size >= MAX_PHOTOS) return false
        if (received.size < 2 || received[0] != 0xff.toByte() || received[1] != 0xd8.toByte()) return false
        val image = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(received, 0, received.size, image)
        val edge = DirectChatPacket.MAX_RECEIVED_EDGE
        if (image.outMimeType != "image/jpeg" || image.outWidth !in 1..edge || image.outHeight !in 1..edge) {
            DirectDiag.once("decode-$id", 30_000, "photo decode failed ${DirectDiag.short(id)} ${image.outMimeType} ${image.outWidth}x${image.outHeight}")
            return false
        }
        val file = File(directory, "${sha256(peer)}-$id.jpg")
        if (runCatching { file.writeBytes(received) }.isFailure) return false
        if (!savePhotos(photos.value + Photo(id, file, peer, emptySet(), emptySet()))) return false
        // App 在背景時 viewingPhotos 不會被畫面清掉（Compose 在背景不重組），所以再看一次 App 是不是在前面
        if (!viewingPhotos || !MainActivity.isVisible) TalkMessageNotice.onPhotoReceived(context, chatKey, peer, id)
        return true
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
            val decisions = item.optJSONObject("decisions")
            Photo(id, file, sender, set(item.optJSONArray("pending")), set(item.optJSONArray("delivered")), item.optBoolean("cancelled"),
                set(item.optJSONArray("previewsReceived")),
                decisions?.keys()?.asSequence()?.associateWith { decisions.optString(it) }.orEmpty(),
                set(item.optJSONArray("offersSent")))
        }
    }.getOrDefault(emptyList())

    private fun savePhotos(items: List<Photo>): Boolean {
        val encoded = JSONArray()
        items.forEach { item ->
            encoded.put(JSONObject().put("id", item.id).put("sender", item.sender.orEmpty())
                .put("pending", JSONArray(item.pending)).put("delivered", JSONArray(item.delivered))
                .put("cancelled", item.cancelled).put("previewsReceived", JSONArray(item.previewsReceived))
                .put("decisions", JSONObject(item.decisions)).put("offersSent", JSONArray(item.offersSent)))
        }
        if (!saveJson(metadata, encoded)) return false
        mutablePhotos.value = items
        return true
    }

    private fun saveJson(file: AtomicFile, encoded: JSONArray): Boolean =
        runCatching {
            val stream = file.startWrite()
            try {
                stream.write(encoded.toString().toByteArray(Charsets.UTF_8))
                file.finishWrite(stream)
            } catch (error: Exception) {
                file.failWrite(stream)
                throw error
            }
        }.isSuccess

    private fun set(values: JSONArray?): Set<String> =
        if (values == null) emptySet() else (0 until values.length()).map { values.getString(it) }.toSet()

    companion object {
        /** 直連連不上多久就改走主機中繼（照片已加密）。 */
        private const val RELAY_AFTER_MS = 10_000L
        /** 直連開著、已送過分段但這麼久沒 ack：同時改走中繼（直連照樣重試，先到的算）。 */
        private const val STUCK_RELAY_MS = 25_000L
        private const val MAX_PHOTOS = 100
        private const val RETRY_MS = 12_000L
        private const val SEND_LIMIT_MS = 30_000L
        /** 位置直連等多久沒收到就改經主機送。 */
        private const val SPOT_HOST_AFTER_MS = 8_000L
        private fun sha256(text: String): String = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}
