package com.example.wristai

import android.content.Context
import com.example.voiceai.talkcore.TalkGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** All callers acquire and release on main. One mailbox poll per room, also during a foreground/background transition. */
internal object ChatMediaSessions {
    private data class Entry(val media: ChatDirectMedia, var refs: Int)
    private val sessions = mutableMapOf<String, Entry>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun acquire(context: Context, group: TalkGroup): ChatDirectMedia {
        val entry = sessions.getOrPut(group.key) {
            Entry(ChatDirectMedia(context.applicationContext, group, scope), 0)
        }
        entry.refs++
        entry.media.updatePeers(group)
        entry.media.start()
        return entry.media
    }

    fun release(key: String) {
        val entry = sessions[key] ?: return
        entry.refs--
        if (entry.refs == 0) {
            sessions.remove(key)
            entry.media.stop()
        }
    }
}
