package app.bluemagpie.voice

import android.annotation.SuppressLint
import android.media.*
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class VoiceRecording {
    @Volatile private var active = true
    fun stop() { active = false }
    @SuppressLint("MissingPermission")
    fun start(file: File, complete: (Result<File>) -> Unit) {
        Thread {
            complete(runCatching {
                val size = AudioRecord.getMinBufferSize(24000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                check(size > 0)
                val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 24000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(size, 8192))
                try {
                    check(recorder.state == AudioRecord.STATE_INITIALIZED)
                    recorder.startRecording()
                    RandomAccessFile(file, "rw").use { output ->
                        output.write(ByteArray(44))
                        val buffer = ByteArray(8192)
                        var bytes = 0
                        while (active && bytes < 720000) {
                            val count = recorder.read(buffer, 0, minOf(buffer.size, 720000 - bytes))
                            check(count > 0)
                            output.write(buffer, 0, count); bytes += count
                        }
                        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                        header.put("RIFF".toByteArray()).putInt(bytes + 36).put("WAVEfmt ".toByteArray())
                            .putInt(16).putShort(1).putShort(1).putInt(24000).putInt(48000)
                            .putShort(2).putShort(16).put("data".toByteArray()).putInt(bytes)
                        output.seek(0); output.write(header.array())
                        check(bytes >= 144000)
                    }
                    file
                } finally { runCatching { recorder.stop() }; recorder.release() }
            })
        }.start()
    }
}
