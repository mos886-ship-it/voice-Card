package app.bluemagpie.voice

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import java.io.File

/** Android settings uses this handshake before presenting installed voice data. */
class VoiceDataActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val installed = listOf("synthetic", "own").any { File(filesDir, "voices/$it.bin").isFile } &&
            listOf("qwen-talker-0.6b-base-Q4_K_M.gguf", "qwen-tokenizer-12hz-Q4_K_M.gguf")
                .all { File(filesDir, "models/$it").isFile }
        val voices = arrayListOf("zho-TWN", "eng-USA", "kor-KOR")
        setResult(if (installed) TextToSpeech.Engine.CHECK_VOICE_DATA_PASS else TextToSpeech.Engine.CHECK_VOICE_DATA_FAIL,
            Intent().putStringArrayListExtra(TextToSpeech.Engine.EXTRA_AVAILABLE_VOICES, if (installed) voices else arrayListOf())
                .putStringArrayListExtra(TextToSpeech.Engine.EXTRA_UNAVAILABLE_VOICES, if (installed) arrayListOf() else voices))
        finish()
    }
}
