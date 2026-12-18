package com.example.wristai

import android.graphics.*
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.wristai.ui.PhotoExtras
import org.junit.*
import java.io.File

class V2PhotoExtrasTest {
    @get:Rule val rule = createComposeRule()
    @Test fun syntheticCardAndConfirmedPhoto() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("course", ".jpg", context.cacheDir)
        val picture = Bitmap.createBitmap(640, 240, Bitmap.Config.ARGB_8888)
        Canvas(picture).apply {
            drawColor(Color.WHITE)
            drawText("8 4 392", 24f, 160f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK; textSize = 96f; typeface = Typeface.MONOSPACE
            })
        }
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        picture.recycle()
        val posted = mutableListOf<String>()
        try {
            rule.setContent {
                androidx.compose.foundation.layout.Column(Modifier.safeDrawingPadding()) {
                    PhotoExtras(listOf(file), listOf(7 to "Family")) { id, _, refs ->
                        check(id == 7)
                        posted.addAll(refs)
                    }
                }
            }
            rule.waitUntil(30000) { rule.onAllNodesWithTag("ph:kind:活動照片").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("ph:kind:記分卡").performClick()
            rule.waitUntil(5000) { rule.onAllNodesWithTag("ph:hole:0").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("ph:hole:0").performTextReplacement("8 4 392")
            rule.onNodeWithTag("ph:saveCourse").assertExists()
            rule.onNodeWithTag("ph:cancelExtra").performClick()
            rule.onNodeWithTag("ph:kind:活動照片").performClick()
            rule.onNodeWithTag("ph:event:7").performClick()
            rule.runOnIdle { Assert.assertTrue(posted.isEmpty()) }
            rule.onNodeWithTag("ph:shareEvent").performClick()
            rule.waitUntil(10000) { posted.isNotEmpty() }
            Assert.assertTrue(File(context.filesDir, "v2-board-photos/" + posted.single()).isFile)
        } finally {
            posted.forEach { File(context.filesDir, "v2-board-photos/" + it).delete() }
            file.delete()
        }
    }
}
