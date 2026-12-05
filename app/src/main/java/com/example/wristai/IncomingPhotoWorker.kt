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
                withTimeoutOrNull(remaining) {
                    while (!media.receiptSince(photo, started)) delay(300)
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
        internal fun enqueue(context: Context, data: Map<String, String>) {
            val me = data["me"]?.takeIf { it.isNotBlank() } ?: return
            val gid = data["gid"]?.takeIf { it.isNotBlank() && it.length <= 128 && '|' !in it } ?: return
            val photo = data["photo"]?.takeIf(DirectChatPacket::validPhotoId) ?: return
            val base = TalkStore.bases(context).firstOrNull { TalkStore.identity(context, it)?.id == me } ?: return
            val key = TalkGroups.key(base, gid)
            val request = OneTimeWorkRequestBuilder<IncomingPhotoWorker>().setInputData(workDataOf(
                "chat" to key, "recipient" to me, "photo" to photo,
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
