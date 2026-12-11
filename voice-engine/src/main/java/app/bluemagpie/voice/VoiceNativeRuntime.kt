package app.bluemagpie.voice

import com.qwen.tts.studio.engine.QwenEngine
import java.io.File

/** One resident model, serialized across cloning and Android TTS synthesis. */
internal object VoiceNativeRuntime {
    val lock = Any()
    @Volatile var busy = false
    private var native: QwenEngine? = null
    fun obtain(directory: File): QwenEngine {
        check(Thread.holdsLock(lock))
        native?.let { return it }
        val created = QwenEngine()
        try {
            created.setBackendPreference(QwenEngine.BACKEND_CPU)
            created.setCpuThreads(4)
            check(created.loadModels(File(directory, "models").path, "qwen-talker-0.6b-base-Q4_K_M.gguf")) { created.getLastError().orEmpty() }
            native = created
            return created
        } catch (failure: Throwable) { created.close(); throw failure }
    }
    fun releaseAsync() {
        Thread {
            synchronized(lock) { native?.close(); native = null }
        }.start()
    }
}
