package com.example.wristai

import android.app.NotificationManager
import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class GroupInviteSimulationTest {
    @Test fun notifiesInviteeBeforeJoiningAndDeduplicatesWithoutChatContent() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation"))
        assumeTrue(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
        assertEquals("", BuildConfig.FCM_APP_ID)
        val base = "http://127.0.0.1:9"
        val me = "synthetic-invitee"
        val gid = "synthetic-group-${System.nanoTime()}"
        val key = TalkGroups.key(base, gid)
        TalkStore.saveIdentity(context, base, me, "synthetic-session-not-valid-on-any-service")
        val manager = context.getSystemService(NotificationManager::class.java)
        val prefs = context.getSharedPreferences("talk_message_notices", Context.MODE_PRIVATE)
        try {
            val data = mapOf("me" to me, "gid" to gid, "seq" to "4")
            TalkMessageNotice.onGroupInvite(context, data)
            val notice = manager.activeNotifications.single { it.tag == key }
            assertNotNull(notice.notification.contentIntent)
            assertFalse(notice.notification.extras.toString().contains("synthetic-session"))
            assertEquals(4, prefs.getInt("group-invite:$key", 0))
            TalkMessageNotice.onGroupInvite(context, data)
            TalkMessageNotice.onGroupInvite(context, data + ("seq" to "3"))
            assertEquals(4, prefs.getInt("group-invite:$key", 0))
            TalkMessageNotice.onGroupInvite(context, data + ("me" to "other-account") + ("seq" to "5"))
            assertEquals(4, prefs.getInt("group-invite:$key", 0))
            TalkMessageNotice.onGroupInvite(context, data + ("seq" to "5"))
            assertEquals(5, prefs.getInt("group-invite:$key", 0))
        } finally {
            manager.cancel(key, 64)
            context.getSharedPreferences("talk_store", Context.MODE_PRIVATE).edit().remove("id:$base").commit()
            prefs.edit().remove("group-invite:$key").commit()
        }
    }
}
