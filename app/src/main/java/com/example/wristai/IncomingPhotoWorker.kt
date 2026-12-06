package com.example.wristai

import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.voiceai.talkcore.DirectChatConnection.PHOTO_RECEIVE_MS
import com.example.voiceai.talkcore.DirectChatPacket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class IncomingPhotoWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main.immediate) {
        val key = inputData.getString("chat") ?: return@withContext Result.failure()
        val identity = inputData.getString("recipient") ?: return@withContext Result.failure()
        val photo = inputData.getString("photo") ?: return@withContext Result.failure()
        val expires = inputData.getLong("sendUntil", 0L)
        val remaining = if (expires == 0L) PHOTO_RECEIVE_MS else expires - System.currentTimeMillis()
        if (remaining <= 0L) return@withContext Result.success()
        val context = applicationContext
        val started = SystemClock.elapsedRealtime()
        val state = inputData.getString("status")
        if (state != null) {
            val sender = inputData.getString("request") ?: return@withContext Result.failure()
            return@withContext withContext(Dispatchers.IO) {
                val base = key.substringBeforeLast('|')
                val contact = TalkStore.identity(context, base)?.takeIf { it.id == identity } ?: return@withContext Result.failure()
                val body = org.json.JSONObject().put("from", sender).put("photo", photo).put("status", state)
                val result = runCatching {
                    RemoteTalk.http("POST", "$base/v1/talk/groups/${key.substringAfterLast('|')}/photo-status",
                        body, contactToken = contact.token, readMs = 4_000)
                }.getOrNull()?.first
                if (result == null || result >= 500 || result == 429) {
                    if (runAttemptCount < 5) Result.retry() else Result.failure()
                } else if (result == 200) Result.success() else Result.failure()
            }
        }
        val base = key.substringBeforeLast('|')
        if (TalkStore.identity(context, base)?.id != identity) return@withContext Result.failure()
        TalkGroups.load(context)
        var group = TalkGroups.state.value.groups.firstOrNull { it.key == key }
        if (group == null) {
            withTimeoutOrNull(8_000L) { TalkGroups.refresh(context) }
            group = TalkGroups.state.value.groups.firstOrNull { it.key == key }
        }
        group ?: return@withContext Result.failure()
        val media = ChatMediaSessions.acquire(context, group)
        try {
            if (expires == 0L) {
                val sender = inputData.getString("request")
                if (sender != null && media.photos.value.any { it.id == photo && it.sender == sender }) {
                    return@withContext Result.success()
                }
                withTimeoutOrNull(remaining) {
                    sender?.let { media.requestPhoto(it, photo) }
                    while (!media.receiptSince(photo, started)) {
                        sender?.let { media.askForPhoto(it, photo) }
                        delay(if (sender == null) 300 else 1_500)
                    }
                    // Give the data channel time to flush the receipt.
                    delay(1_200)
                }
            } else {
                media.resumePhotoAttempt(photo, expires - System.currentTimeMillis())
                withTimeoutOrNull((expires - System.currentTimeMillis()).coerceAtLeast(1L)) {
                    while (media.hasPending(photo)) delay(300)
                }
            }
            Result.success()
        } finally {
            ChatMediaSessions.release(key)
        }
    }

    companion object {
        internal fun enqueueStatus(context: Context, key: String, sender: String, photo: String, status: String) {
            val me = TalkStore.identity(context, key.substringBeforeLast('|'))?.id ?: return
            val request = OneTimeWorkRequestBuilder<IncomingPhotoWorker>().setInputData(workDataOf(
                "chat" to key, "recipient" to me, "photo" to photo, "request" to sender, "status" to status,
            )).build()
            val scope = if (status == "preview") "preview" else "decision"
            WorkManager.getInstance(context).enqueueUniqueWork("photo-status:$scope:$key:$sender:$photo", ExistingWorkPolicy.REPLACE, request)
        }

        internal fun cancelReceive(context: Context, key: String, photo: String) {
            WorkManager.getInstance(context).cancelUniqueWork("direct-photo:$key:$photo")
        }

        internal fun requestPhoto(context: Context, key: String, sender: String, photo: String) {
            val me = TalkStore.identity(context, key.substringBeforeLast('|'))?.id ?: return
            enqueue(context, mapOf("me" to me, "gid" to key.substringAfterLast('|'), "photo" to photo, "request" to sender))
        }

        internal fun onPhotoRequest(context: Context, data: Map<String, String>) {
            val me = data["me"] ?: return
            val gid = data["gid"]?.takeIf { it.isNotBlank() && it.length <= 128 && '|' !in it } ?: return
            val photo = data["photo"]?.takeIf(DirectChatPacket::validPhotoId) ?: return
            val base = TalkStore.bases(context).firstOrNull { TalkStore.identity(context, it)?.id == me } ?: return
            enqueueSend(context, TalkGroups.key(base, gid), photo, System.currentTimeMillis() +
                com.example.voiceai.talkcore.DirectChatConnection.PHOTO_SEND_MS)
        }

        internal fun enqueue(context: Context, data: Map<String, String>) {
            val me = data["me"]?.takeIf { it.isNotBlank() } ?: return
            val gid = data["gid"]?.takeIf { it.isNotBlank() && it.length <= 128 && '|' !in it } ?: return
            val photo = data["photo"]?.takeIf(DirectChatPacket::validPhotoId) ?: return
            val base = TalkStore.bases(context).firstOrNull { TalkStore.identity(context, it)?.id == me } ?: return
            val key = TalkGroups.key(base, gid)
            val request = OneTimeWorkRequestBuilder<IncomingPhotoWorker>().setInputData(workDataOf(
                "chat" to key, "recipient" to me, "photo" to photo, "request" to data["request"],
            ))
            if (Build.VERSION.SDK_INT >= 31) request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            WorkManager.getInstance(context).enqueueUniqueWork("direct-photo:$key:$photo", ExistingWorkPolicy.KEEP, request.build())
        }

        internal fun cancelSend(context: Context, key: String, photo: String) {
            WorkManager.getInstance(context).cancelUniqueWork(sendWorkName(key, photo))
        }

        private fun sendWorkName(key: String, photo: String) = "send-photo:$key:$photo"

        internal fun enqueueSend(context: Context, key: String, photo: String, expires: Long) {
            val identity = TalkStore.identity(context, key.substringBeforeLast('|'))?.id ?: return
            val request = OneTimeWorkRequestBuilder<IncomingPhotoWorker>().setInputData(workDataOf(
                "chat" to key, "recipient" to identity, "photo" to photo, "sendUntil" to expires,
            ))
            if (Build.VERSION.SDK_INT >= 31) request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            WorkManager.getInstance(context).enqueueUniqueWork(sendWorkName(key, photo), ExistingWorkPolicy.REPLACE, request.build())
        }
    }
}
