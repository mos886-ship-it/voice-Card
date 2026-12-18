package com.example.wristai

import android.content.Context
import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.talkcore.BoardTransfer
import com.example.voiceai.talkcore.TalkGroup
import com.example.voiceai.talkcore.TalkMember
import com.example.wristai.ui.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*

/** Opt in with -e boardFixture true and adb reverse tcp:49731 tcp:49731 to fake_host.py --board-test. */
class V2BoardTransferTest {
    @Test fun twoAccounts() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") &&
            android.os.Build.MODEL.contains("sdk") &&
            InstrumentationRegistry.getArguments().getString("boardFixture") == "true")
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val base = "http://127.0.0.1:49731"
        val fixture = RemoteTalk.http("GET", "$base/board-fixture").second
        val a = fixture.getJSONObject("a")
        val b = fixture.getJSONObject("b")
        val members = listOf(a,b).map { TalkMember(it.getString("id"), "Test", "zh", "", 0L) }
        val group = TalkGroup(base, fixture.getString("gid"), "Test", members.first().id, 0, members)
        val prefs = c.getSharedPreferences("talk_store", Context.MODE_PRIVATE)
        val key = "id:$base"
        check(!prefs.contains(key))
        val image = java.io.File.createTempFile("synthetic", ".jpg", c.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(90, 60, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.CYAN)
            image.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            bitmap.recycle()
            val photos = requireNotNull(saveBoardPhotos(c, listOf(image, image)))
            val expected = photos.map { java.io.File(boardDirectory(c), it).readBytes() }
            prefs.edit().putString(key, a.toString()).apply()
            runBlocking {
                check(RemoteTalk.http("POST", "$base/v1/talk/key", JSONObject().put("pk", PhotoSeal.publicKey(c)),
                    contactToken = b.getString("token")).first == 200)
                check(publishBoard(c, group, "活動", photos))
                prefs.edit().putString(key, b.toString()).apply()
                val client = BoardClient(c, group)
                val row = BoardTransfer.read(client.request("board").toString()).single { it.photos == photos }
                check(row.sender == members.first().id && row.text == "活動")
                val received = client.download(row)
                check(received.size == expected.size)
                received.forEachIndexed { i, file ->
                    check(file.parentFile != boardDirectory(c))
                    Assert.assertArrayEquals(expected[i], file.readBytes())
                }
            }
        } finally {
            prefs.edit().remove(key).apply()
            image.delete()
        }
    }
}
