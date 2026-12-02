package com.example.wristai

/** The main dispatcher owns each recognition round and its single restart ticket. */
internal class RecognitionRounds {
    private var serial = 0L
    private var active: Long? = null
    private var pending: Long? = null
    private var openedAt = 0L
    private var ready = false
    private var voiceSince: Long? = null
    private var lastVoice: Long? = null

    fun open(now: Long): Long {
        check(active == null && pending == null)
        return (++serial).also {
            active = it
            openedAt = now
            ready = false
            voiceSince = null
            lastVoice = null
        }
    }

    fun owns(round: Long): Boolean = active == round

    fun finish(round: Long): Boolean {
        if (!owns(round)) return false
        active = null
        pending = round
        return true
    }

    fun takeRestart(round: Long): Boolean {
        if (pending != round) return false
        pending = null
        return true
    }

    fun stop() {
        active = null
        pending = null
    }

    fun ready(round: Long) {
        if (owns(round)) ready = true
    }

    fun voice(round: Long, now: Long) {
        if (!owns(round)) return
        if (voiceSince == null) voiceSince = now
        lastVoice = now
    }

    fun progress(round: Long) {
        if (!owns(round)) return
        ready = true
        voiceSince = null
        lastVoice = null
    }

    fun hasVoice(round: Long): Boolean = owns(round) && voiceSince != null

    fun awaitingText(round: Long, now: Long): Boolean =
        owns(round) && voiceSince?.let { now - it >= 2_000L } == true

    fun stalled(round: Long, now: Long): Boolean {
        if (!owns(round)) return false
        if (!ready && now - openedAt >= READY_TIMEOUT_MS) return true
        val first = voiceSince ?: return false
        val last = lastVoice ?: return false
        return now - last >= NO_RESULT_AFTER_SPEECH_MS || now - first >= SPEECH_TIMEOUT_MS
    }

    private companion object {
        const val READY_TIMEOUT_MS = 8_000L
        const val SPEECH_TIMEOUT_MS = 8_000L
        const val NO_RESULT_AFTER_SPEECH_MS = 4_000L
    }
}
