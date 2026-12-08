package com.example.wristai

/** One physical capture owner. Audio consumers borrow PCM from the owner instead of opening a second mic. */
internal class MicrophoneControl {
    enum class Owner { PHONE_RECORDING, REMOTE_TALK, LIVE_TRANSLATION, DIRECT_VIDEO }

    class Lease internal constructor(val owner: Owner)

    private var active: Lease? = null
    /** 現在誰在用麥克風（記錄用：視訊開不起來時知道是誰佔著）。 */
    val holder: Owner? get() = active?.owner

    @Synchronized
    fun acquire(owner: Owner): Lease? {
        if (active != null) return null
        return Lease(owner).also { active = it }
    }

    @Synchronized
    fun release(lease: Lease?) {
        if (active === lease) active = null
    }

    companion object {
        val app = MicrophoneControl()
    }
}
