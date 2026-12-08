package com.example.wristai

/** Session-local PCM history. The capture thread never waits for the recognizer. */
internal class PcmReplayBuffer(private val maxBytes: Int) {
    data class Chunk(val startByte: Long, val bytes: ByteArray) {
        val endByte: Long get() = startByte + bytes.size
    }

    private val chunks = ArrayDeque<Chunk>()
    private var size = 0
    private var end = 0L

    init {
        require(maxBytes > 0)
    }

    @Synchronized
    fun append(bytes: ByteArray, count: Int) {
        require(count in 1..maxBytes && count <= bytes.size)
        chunks.addLast(Chunk(end, bytes.copyOf(count)))
        end += count
        size += count
        while (size > maxBytes) size -= chunks.removeFirst().bytes.size
    }

    @Synchronized
    fun readFrom(position: Long): Chunk? = chunks.firstOrNull { it.endByte > position }
}

/** The written position only advances after a successful pipe write. */
internal class PcmReadCursor(private val startByte: Long) {
    @Volatile var writtenThrough: Long = startByte
        private set

    fun markWritten(chunk: PcmReplayBuffer.Chunk) {
        writtenThrough = chunk.endByte
    }

    fun resumeFrom(recovery: Boolean, publishedText: Boolean): Long =
        if (recovery && !publishedText) startByte else writtenThrough
}
