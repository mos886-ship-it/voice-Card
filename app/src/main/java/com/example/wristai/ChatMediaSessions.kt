package com.example.wristai

import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import android.content.Context
import com.example.voiceai.talkcore.TalkGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** All callers acquire and release on main. One mailbox poll per room, also during a foreground/background transition. */
internal object ChatMediaSessions {
    fun sharingCount() = sessions.values.count { it.media.sharing.value }
    fun sharingGroups() = sessions.values.filter { it.media.sharing.value }.map { it.media.group }
    fun stopAllLocations() { sessions.values.toList().forEach { it.media.stopLocation() } }
    /** 正在即時共享位置的對話（自己或別人在共享）：給車機 GPS 共享用（共用模組 LocationShare）。 */
    data class LiveShare(val group: TalkGroup, val points: List<com.example.voiceai.talkcore.LiveMapPoint>, val mine: Boolean, val stop: () -> Unit)
    fun liveShares(): List<LiveShare> = sessions.values.mapNotNull { e ->
        val g = e.media.group
        val points = com.example.wristai.ui.liveMapPoints(e.media.locations.value, g.members.associate { it.id to it.name })
        if (points.isEmpty()) null else LiveShare(g, points, e.media.sharing.value) { e.media.stopLocation() }
    }
    private data class Entry(val media: ChatDirectMedia, var refs: Int)
    private val sessions = mutableMapOf<String, Entry>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun acquire(context: Context, group: TalkGroup, locationSource: (suspend () -> com.example.voiceai.shared.GeoFix?)? = null): ChatDirectMedia {
        val entry = sessions.getOrPut(group.key) {
            val app = context.applicationContext
            Entry(ChatDirectMedia(app, group, scope, locationSource ?: { com.example.voiceai.shared.GeoFix.current(app, 4_000) }), 0)
        }
        entry.refs++
        entry.media.updatePeers(group)
        entry.media.start()
        return entry.media
    }

    /** 已經開著的這個聊天室的直連（不增加參照）。 */
    fun peek(key: String): ChatDirectMedia? = sessions[key]?.media

    fun release(key: String) {
        val entry = sessions[key] ?: return
        entry.refs--
        if (entry.refs == 0) {
            if (entry.media.sharing.value) {
                scope.launch {
                    entry.media.sharing.first { !it }
                    if (entry.refs == 0 && sessions[key] === entry) {
                        // Re-evaluate video and photo retention after location sharing ends.
                        entry.refs = 1
                        release(key)
                    }
                }
                return
            }
            // 視訊中：離開聊天室、切到背景都不掛斷，等視訊結束（或又打開聊天室）再收（使用者 2026-12-08）
            if (entry.media.video.local.value != null) {
                DirectDiag.log("session kept for video")
                scope.launch {
                    entry.media.video.local.first { it == null }
                    if (entry.refs == 0 && sessions[key] === entry) {
                        entry.refs = 1
                        release(key)
                        DirectDiag.log("session closed after video")
                    }
                }
                return
            }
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
