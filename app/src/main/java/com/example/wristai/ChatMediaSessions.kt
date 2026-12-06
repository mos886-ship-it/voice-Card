package com.example.wristai

import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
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
            // 照片還在傳／收：先留著直連，最多 60 秒，傳完（或又打開聊天室）再說；不然切到背景就把傳到一半的照片斷掉
            if (entry.media.busy()) {
                DirectDiag.log("session kept for in-flight photo")
                scope.launch {
                    val until = System.currentTimeMillis() + 60_000
                    while (entry.refs == 0 && entry.media.busy() && System.currentTimeMillis() < until) delay(2_000)
                    if (entry.refs == 0 && sessions[key] === entry) {
                        sessions.remove(key)
                        entry.media.stop()
                        DirectDiag.log("session closed after background grace")
                    }
                }
                return
            }
            sessions.remove(key)
            entry.media.stop()
        }
    }
}
