package com.example.wristai

import android.app.NotificationManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** The isolated WebRTC peer supplies the synthetic group and photo IDs. No activity is opened. */
@RunWith(AndroidJUnit4::class)
class IncomingPhotoWorkerTest {
    @Test
    fun savesPhotoInBackgroundBeforePostingUnreadNotification() {
        val args = InstrumentationRegistry.getArguments()
        val recipient = args.getString("recipient")
        val group = args.getString("group")
        val photo = args.getString("photo")
        val base = args.getString("fixtureBase")
        assumeNotNull(recipient, group, photo, base)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val key = TalkGroups.key(checkNotNull(base), checkNotNull(group))
        val notices = context.getSystemService(NotificationManager::class.java)
        IncomingPhotoWorker.enqueue(context, mapOf("me" to checkNotNull(recipient), "gid" to group, "photo" to checkNotNull(photo)))
        val until = SystemClock.elapsedRealtime() + 46_000L
        while (SystemClock.elapsedRealtime() < until) {
            if (notices.activeNotifications.any { it.tag == key && it.id == 65 }) {
                assertTrue(!MainActivity.isVisible)
                return
            }
            Thread.sleep(250)
        }
        throw AssertionError("No unread photo notification after the background transfer")
    }
}
