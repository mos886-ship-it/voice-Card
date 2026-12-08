package com.example.wristai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import com.example.voiceai.talkcore.DirectChatPacket
import com.example.voiceai.talkcore.VideoBoardEvent
import com.example.voiceai.talkcore.VideoBoardEvent.*
import com.example.voiceai.talkcore.VideoBoardEvent.Companion.MAX_MARKS
import com.example.voiceai.talkcore.VideoBoardEvent.Companion.MAX_PAGES
import kotlinx.coroutines.CancellationException
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import org.webrtc.VideoTrack

/** All control events run on main. The share is owned by the participant who opens it. */
internal class CallVideoBoard(
    private val context: Context,
    private val scope: CoroutineScope,
    private val local: StateFlow<VideoTrack?>,
    private val peers: () -> Set<String>,
    private val connection: (String) -> String?,
    private val send: (String, VideoBoardEvent) -> Boolean,
    private val front: () -> Boolean,
) {
    data class View(
        val id: String,
        val owner: String?,
        val page: Show,
        val image: Bitmap? = null,
        val marks: List<Mark> = emptyList(),
    )

    private data class Pending(val event: VideoBoardEvent, var sentAt: Long? = null)
    private val view = MutableStateFlow<View?>(null)
    val state = view.asStateFlow()
    private var track: VideoTrack? = null
    private var worker: Job? = null
    private var pages = emptyList<ByteArray>()
    private val pending = mutableMapOf<String, LinkedHashMap<String, Pending>>()
    private val seen = linkedSetOf<Pair<String, String>>()
    private val mine = linkedSetOf<String>()
    private val closed = mutableSetOf<Pair<String, String>>()
    private val synced = mutableSetOf<String>()
    private val connections = mutableMapOf<String, String>()
    private val pageMarks = mutableMapOf<Int, List<Mark>>()
    private var parts: Array<ByteArray?>? = null
    private var lastOwnerSeen = 0L
    private var loading = false

    suspend fun freeze(): Boolean {
        val camera = local.value ?: return false
        if (front() || view.value != null || loading) return false
        loading = true
        return try {
            val jpeg = captureStill(camera) ?: return false
            if (front()) false else open(camera, listOf(jpeg))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        } finally {
            loading = false
        }
    }

    suspend fun share(uris: List<Uri>): Boolean {
        val camera = local.value ?: return false
        if (view.value != null || loading || uris.isEmpty()) return false
        loading = true
        return try {
            val images = withContext(Dispatchers.IO) {
                uris.take(MAX_PAGES).mapNotNull { uri ->
                    val temporary = File.createTempFile("video-board-", ".jpg", context.cacheDir)
                    try {
                        FoodPhotos.encode(context, uri, temporary)?.takeIf { it.length() in 1..DirectChatPacket.MAX_PHOTO_BYTES.toLong() }
                            ?.readBytes()
                    } finally {
                        temporary.delete()
                    }
                }
            }
            images.size == uris.size && open(camera, images)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        } finally {
            loading = false
        }
    }

    private fun open(camera: VideoTrack, images: List<ByteArray>): Boolean {
        if (local.value !== camera || view.value != null || images.isEmpty() || peers().isEmpty()) return false
        startWorker(camera)
        val page = Show(videoEventId(), 0, images.size)
        val bitmap = decodeImage(images[0]) ?: return false
        pages = images
        synced.clear()
        view.value = View(videoEventId(), null, page, bitmap)
        syncNewPeers(peers())
        return true
    }

    fun select(index: Int) {
        val board = view.value ?: return
        if (board.owner != null || index !in pages.indices || index == board.page.index) return
        val page = Show(videoEventId(), index, pages.size)
        val bitmap = decodeImage(pages[index]) ?: return
        pageMarks[board.page.index] = board.marks
        view.value = board.copy(page = page, image = bitmap,
            marks = pageMarks[index].orEmpty().map { it.copy(page = page.page) })
        synced.clear()
        syncNewPeers(peers())
    }

    fun mark(mark: Mark) = submit(mark)
    fun clear() { view.value?.let { submit(Clear(it.page.page)) } }
    fun end() = submit(End)

    private fun submit(action: Action) {
        val board = view.value ?: return
        val event = VideoBoardEvent(videoEventId(), board.id, action)
        if (board.owner != null) {
            // 看別人分享的：自己畫的線、清除先顯示，分享者轉回來的同一個事件不再重畫
            if (action !is End) applyAction(event, board)
            mine.add(event.nonce)
            if (mine.size > MAX_REMEMBERED) mine.remove(mine.first())
            enqueue(board.owner, event)
        }
        else if (applyAction(event, board)) peers().forEach { enqueue(it, event) }
    }

    fun receive(peer: String, event: VideoBoardEvent) {
        val camera = local.value ?: return
        if (peer !in peers()) return
        startWorker(camera)
        val board = view.value
        if (event.action == Ack) {
            val queue = pending[peer] ?: return
            if (queue[event.nonce]?.event?.board == event.board) queue.remove(event.nonce)
            return
        }

        val identity = peer to event.nonce
        val ownerEvent = board?.owner == peer && board.id == event.board
        if (identity in seen || peer to event.board in closed) {
            acknowledge(peer, event)
            return
        }
        val action = event.action
        val applied = when {
            action is Show && (board == null || ownerEvent ||
                event.board < board.id) -> {
                if (board != null && board.id != event.board) {
                    discard(board)
                    if (board.owner == null) {
                        val end = VideoBoardEvent(videoEventId(), board.id, End)
                        peers().forEach { enqueue(it, end) }
                    }
                }
                lastOwnerSeen = SystemClock.elapsedRealtime()
                parts = null
                view.value = View(event.board, peer, action)
                true
            }
            board == null || board.id != event.board -> false
            ownerEvent -> if (event.nonce in mine) true else applyAction(event, board)
            board.owner == null && action !is Image && action !is Show -> {
                val ok = applyAction(event, board)
                if (ok) peers().forEach { enqueue(it, event) }
                ok
            }
            else -> false
        }
        // Stale commands have no effect. Acknowledging them also keeps a superseded page from blocking the send queue.
        if (applied) {
            seen.add(identity)
            if (seen.size > MAX_REMEMBERED) seen.remove(seen.first())
        }
        acknowledge(peer, event)
    }

    private fun acknowledge(peer: String, event: VideoBoardEvent) {
        send(peer, event.copy(action = Ack))
    }

    private fun applyAction(event: VideoBoardEvent, board: View): Boolean = when (val action = event.action) {
        is Image -> if (action.page != board.page.page || board.image != null) false else {
            val buffer = parts ?: arrayOfNulls<ByteArray>(action.count).also { parts = it }
            val chunk = runCatching { Base64.decode(action.base64, Base64.NO_WRAP) }.getOrNull()
            if (buffer.size != action.count || chunk == null || chunk.size !in 1..DirectChatPacket.CHUNK_BYTES) false
            else {
                buffer[action.part] = chunk
                if (buffer.all { it != null }) {
                    val bytes = ByteArrayOutputStream()
                    buffer.forEach { bytes.write(checkNotNull(it)) }
                    view.value = board.copy(image = decodeImage(bytes.toByteArray()))
                    parts = null
                }
                true
            }
        }
        is Mark -> if (action.page != board.page.page) false else {
            view.value = board.copy(marks = (board.marks + action).takeLast(MAX_MARKS))
            true
        }
        is Clear -> if (action.page != board.page.page) false else {
            view.value = board.copy(marks = emptyList())
            true
        }
        End -> { discard(board); true }
        else -> false
    }

    private fun discard(board: View) {
        board.owner?.let { closed.add(it to board.id) }
        pending.values.forEach { queue -> queue.values.removeAll { it.event.board == board.id } }
        view.value = null
        pages = emptyList()
        pageMarks.clear()
        synced.clear()
        parts = null
    }

    private fun syncNewPeers(current: Set<String>) {
        val board = view.value?.takeIf { it.owner == null } ?: return
        for (peer in current - synced) {
            val queue = pending[peer]
            queue?.values?.removeAll { it.event.board == board.id }
            fun emit(action: Action) = enqueue(peer, VideoBoardEvent(videoEventId(), board.id, action))
            emit(board.page)
            val image = pages[board.page.index]
            val size = DirectChatPacket.CHUNK_BYTES
            val count = (image.size + size - 1) / size
            for (part in 0 until count) {
                val bytes = image.copyOfRange(part * size, minOf(image.size, (part + 1) * size))
                emit(Image(board.page.page, part, count, Base64.encodeToString(bytes, Base64.NO_WRAP)))
            }
            board.marks.forEach(::emit)
            synced.add(peer)
        }
    }

    private fun enqueue(peer: String, event: VideoBoardEvent) {
        val queue = pending.getOrPut(peer) { linkedMapOf() }
        if (queue.size >= MAX_PENDING && event.action is Mark) return
        queue[event.nonce] = Pending(event)
    }

    private fun startWorker(camera: VideoTrack) {
        if (track === camera && worker?.isActive == true) return
        worker?.cancel()
        reset()
        track = camera
        worker = scope.launch {
            try {
                while (isActive && local.value === camera) {
                    val current = peers()
                    val owner = view.value?.owner
                    val now = SystemClock.elapsedRealtime()
                    if (owner == null || owner in current) lastOwnerSeen = now
                    else if (now - lastOwnerSeen >= 15_000) view.value?.let(::discard)
                    synced.retainAll(current)
                    syncNewPeers(current)
                    for (peer in current) {
                        val queue = pending[peer] ?: continue
                        val id = connection(peer) ?: continue
                        if (connections.put(peer, id) != id) queue.values.forEach { it.sentAt = null }
                        for (item in queue.values) {
                            if (item.sentAt?.let { now - it < 1_000 } == true) continue
                            if (!send(peer, item.event)) break
                            item.sentAt = now
                        }
                    }
                    delay(125)
                }
            } finally {
                if (track === camera) reset()
            }
        }
    }

    private fun reset() {
        track = null
        view.value = null
        pages = emptyList()
        pageMarks.clear()
        parts = null
        seen.clear()
        mine.clear()
        closed.clear()
        synced.clear()
        pending.clear()
        connections.clear()
    }

    companion object {
        private const val MAX_REMEMBERED = 8_192
        private const val MAX_PENDING = 4_096

        private fun decodeImage(bytes: ByteArray): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth !in 1..DirectChatPacket.MAX_RECEIVED_EDGE ||
                bounds.outHeight !in 1..DirectChatPacket.MAX_RECEIVED_EDGE) return null
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    }
}

internal fun videoEventId(): String = UUID.randomUUID().toString().replace("-", "")

private suspend fun captureStill(track: VideoTrack): ByteArray? {
    val frames = Channel<VideoFrame>(1, onUndeliveredElement = VideoFrame::release)
    val captured = AtomicBoolean(false)
    val sink = VideoSink { frame ->
        if (captured.compareAndSet(false, true)) {
            frame.retain()
            if (frames.trySend(frame).isFailure) frame.release()
        }
    }
    track.addSink(sink)
    return try {
        val frame = withTimeoutOrNull(1_500) { frames.receive() } ?: return null
        try {
            withContext(Dispatchers.Default) { frame.toUprightJpeg() }
        } finally {
            frame.release()
        }
    } finally {
        runCatching { track.removeSink(sink) }
        frames.cancel()
    }
}

private fun VideoFrame.toUprightJpeg(): ByteArray? {
    val i420 = buffer.toI420() ?: return null
    val decoded = try {
        val width = i420.width and -2
        val height = i420.height and -2
        if (width < 2 || height < 2) return null
        val nv21 = ByteArray(width * height * 3 / 2)
        val y = i420.dataY
        val u = i420.dataU
        val v = i420.dataV
        var dest = 0
        for (row in 0 until height) for (col in 0 until width) nv21[dest++] = y.get(row * i420.strideY + col)
        for (row in 0 until height / 2) for (col in 0 until width / 2) {
            nv21[dest++] = v.get(row * i420.strideV + col)
            nv21[dest++] = u.get(row * i420.strideU + col)
        }
        val jpeg = ByteArrayOutputStream()
        if (!YuvImage(nv21, ImageFormat.NV21, width, height, null).compressToJpeg(Rect(0, 0, width, height), 85, jpeg)) return null
        val bytes = jpeg.toByteArray()
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    } finally {
        i420.release()
    }
    val upright = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height,
        Matrix().apply { postRotate(rotation.toFloat()) }, true)
    return try {
        ByteArrayOutputStream().use { out ->
            if (upright.compress(Bitmap.CompressFormat.JPEG, 82, out)) out.toByteArray() else null
        }
    } finally {
        if (upright !== decoded) upright.recycle()
        decoded.recycle()
    }
}
