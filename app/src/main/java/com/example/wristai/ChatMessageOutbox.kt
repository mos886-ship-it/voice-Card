package com.example.wristai

import android.content.Context
import com.example.voiceai.talkcore.ChatTransportError
import com.example.voiceai.talkcore.TalkGroup
import com.example.voiceai.talkcore.TalkMsg
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** The Compose screen can close while a queued message is sending. All mutations run on main. */
internal class ChatMessageOutbox private constructor(context: Context, private val group: TalkGroup, private val account: String) {
    /** [re] = 回覆哪一則；[dur] = 語音訊息秒數（kind = voice，content = 聽寫的字）。 */
    data class Entry(val id: String, val kind: String, val content: String, val at: Long, val seq: Int? = null,
        val re: Int? = null, val dur: Int? = null)

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("chat_message_actions", Context.MODE_PRIVATE)
    private val key = "outbox:$account:${group.key}"
    private val mutableEntries = MutableStateFlow(load())
    val entries = mutableEntries.asStateFlow()
    private val mutableQueued = MutableStateFlow<Set<String>>(emptySet())
    val queued = mutableQueued.asStateFlow()
    private val mutableSending = MutableStateFlow<String?>(null)
    val sending = mutableSending.asStateFlow()
    private var processing = false
    private val retryTimers = mutableMapOf<String, Job>()
    private val attempts = mutableMapOf<String, Int>()

    fun enqueue(kind: String, content: String, re: Int? = null, dur: Int? = null) {
        val entry = Entry(UUID.randomUUID().toString().replace("-", ""), kind, content, System.currentTimeMillis(), re = re, dur = dur)
        save(entries.value + entry)
        retry(entry.id)
    }

    fun retry(id: String) {
        if (entries.value.none { it.id == id && it.seq == null } || sending.value == id) return
        retryTimers.remove(id)?.cancel()
        mutableQueued.value += id
        if (processing) return
        processing = true
        scope.launch {
            try {
                while (queued.value.isNotEmpty()) {
                    val id = queued.value.first()
                    // Keep the row cancellable before committing the request to the host.
                    delay(900)
                    if (id !in queued.value) continue
                    mutableQueued.value -= id
                    val entry = entries.value.firstOrNull { it.id == id } ?: continue
                    mutableSending.value = id
                    try {
                        check(TalkGroups.myId(app, group.base) == account)
                        val seq = TalkGroups.sendQueued(app, group, entry)
                        attempts.remove(id)
                        save(entries.value.map { if (it.id == id) it.copy(seq = seq) else it })
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: ChatTransportError) {
                        retryAfterDisconnect(id)
                    } catch (_: Exception) {
                        attempts.remove(id)
                        // Keep the same ID on retry, including after a lost HTTP response.
                    } finally {
                        mutableSending.value = null
                    }
                }
            } finally {
                processing = false
            }
        }
    }

    private fun retryAfterDisconnect(id: String) {
        val attempt = attempts[id] ?: 0
        val seconds = listOf(3L, 6L, 12L, 24L).getOrNull(attempt) ?: return
        attempts[id] = attempt + 1
        retryTimers[id] = scope.launch {
            delay(seconds * 1000)
            retryTimers.remove(id)
            retry(id)
        }
    }

    fun cancel(id: String) {
        if (sending.value == id) return
        retryTimers.remove(id)?.cancel()
        attempts.remove(id)
        mutableQueued.value -= id
        val next = entries.value.filterNot { it.id == id && it.seq == null }
        if (next != entries.value) save(next)
    }

    fun reconcile(messages: List<TalkMsg>, account: String) {
        val own = messages.filter { it.from == account }
        val seqs = own.mapTo(hashSetOf()) { it.seq }
        val ids = own.mapNotNullTo(hashSetOf()) { it.client }
        val remaining = entries.value.filterNot { it.seq in seqs || it.id in ids }
        if (remaining != entries.value) {
            entries.value.filter { it.seq in seqs || it.id in ids }.forEach {
                retryTimers.remove(it.id)?.cancel()
                attempts.remove(it.id)
                mutableQueued.value -= it.id
            }
            save(remaining)
        }
    }

    private fun load(): List<Entry> = runCatching {
        val array = JSONArray(prefs.getString(key, "[]"))
        List(array.length()) { i ->
            val row = array.getJSONObject(i)
            Entry(row.getString("id"), row.getString("kind"), row.getString("content"), row.getLong("at"),
                row.optInt("seq").takeIf { it > 0 }, row.optInt("re").takeIf { it > 0 }, row.optInt("dur").takeIf { it > 0 })
        }
    }.getOrDefault(emptyList())

    private fun save(rows: List<Entry>) {
        val array = JSONArray(rows.map { JSONObject().put("id", it.id).put("kind", it.kind)
            .put("content", it.content).put("at", it.at).put("seq", it.seq).put("re", it.re).put("dur", it.dur) })
        prefs.edit().putString(key, array.toString()).apply()
        mutableEntries.value = rows
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private val sessions = mutableMapOf<Pair<String, String>, ChatMessageOutbox>()

        fun forChat(context: Context, group: TalkGroup, account: String): ChatMessageOutbox =
            sessions.getOrPut(group.key to account) { ChatMessageOutbox(context, group, account) }

        fun photoRecalls(context: Context, chat: String, account: String?): Set<String> =
            context.getSharedPreferences("chat_message_actions", Context.MODE_PRIVATE)
                .getStringSet("photo-recalls:$account:$chat", emptySet()).orEmpty()

        fun rememberPhotoRecalls(context: Context, chat: String, account: String?, seen: Set<String>): Set<String> {
            val prior = photoRecalls(context, chat, account)
            val updated = prior + seen
            if (updated != prior) context.getSharedPreferences("chat_message_actions", Context.MODE_PRIVATE)
                .edit().putStringSet("photo-recalls:$account:$chat", updated).apply()
            return updated
        }

        fun hidden(context: Context, chat: String, account: String?): Set<String> =
            context.getSharedPreferences("chat_message_actions", Context.MODE_PRIVATE)
                .getStringSet("hidden:$account:$chat", emptySet()).orEmpty()

        fun hide(context: Context, chat: String, account: String?, id: String): Set<String> =
            (hidden(context, chat, account) + id).also {
                context.getSharedPreferences("chat_message_actions", Context.MODE_PRIVATE)
                    .edit().putStringSet("hidden:$account:$chat", it).apply()
            }
    }
}
