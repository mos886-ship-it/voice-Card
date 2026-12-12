package com.example.wristai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.shared.I18n
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** Only run this class in the isolated simulation application on an emulator. */
class RedesignSimulationTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val output get() = File(context.filesDir, "redesign-simulation").apply { mkdirs() }

    @Before fun isolatedOnly() {
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation"))
        assumeTrue(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
        assertEquals("", BuildConfig.DEFAULT_DYLAN_HOST)
        assertEquals("", BuildConfig.FCM_APP_ID)
        I18n.setOverride(context, "zh")
    }

    @Test fun productEntryDoesNotPairHost() {
        val prefs = context.getSharedPreferences("wristai_settings", 0)
        val before = prefs.all.toMap()
        val activity = instrumentation.startActivitySync(android.content.Intent(context, SimulationPreviewActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            assertNotNull(findText("從相簿選 QR 圖片"))
            screenshot("friend-entry.png")
            var share = findText("分享大D下載資訊")!!
            while (!share.isClickable && share.parent != null) share = share.parent
            assertTrue(share.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
            assertNotNull(findText("這是產品入口，不含主機位址或配對碼。新版帳號加入流程準備中，掃碼不會自動成為好友。"))
            screenshot("product-entry.png")
            assertEquals(listOf(com.example.voiceai.talkcore.JoinInput.PRODUCT_HOME),
                FriendQrImage.read(context, Uri.fromFile(File(output, "product-entry.png"))))
            assertEquals(before, prefs.all)
        } finally { instrumentation.runOnMainSync { activity.finish() } }
    }

    @Test fun readsImageUriAndRejectsNonImages() {
        val matrix = QRCodeWriter().encode("K7MX-29QP", BarcodeFormat.QR_CODE, 300, 300)
        val bitmap = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(IntArray(90000) { i -> if (matrix[i % 300, i / 300]) Color.BLACK else Color.WHITE }, 0, 300, 0, 0, 300, 300)
        val file = File(output, "friend-qr.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        assertEquals(listOf("K7MX-29QP"), FriendQrImage.read(context, Uri.fromFile(file)))
        val invalid = File(output, "not-image.txt").apply { writeText("synthetic test only") }
        assertTrue(runCatching { FriendQrImage.read(context, Uri.fromFile(invalid)) }.isFailure)
    }

    @Test fun pdfPreservesTextAndFitsPortraitAndLandscapePhotos() {
        val photos = listOf(photo("portrait.png", 400, 800), photo("landscape.png", 800, 400))
        val pdf = File(output, "meal-photos.pdf")
        ReportExport.pdf("餐點模擬報告", "## 午餐\n合成照片測試，無真人資料。\n| 項目 | 數量 |\n|---|---|\n| 測試餐點 | 1 |", pdf, "僅模擬驗證", photos)
        ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                assertEquals(3, renderer.pageCount)
                for (i in 0 until renderer.pageCount) renderer.openPage(i).use { page ->
                    val rendered = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                    rendered.eraseColor(Color.WHITE)
                    page.render(rendered, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    if (i > 0) {
                        val center = rendered.getPixel(page.width / 2, 200)
                        assertTrue(Color.red(center) <= 4 && Color.green(center) >= 251 && Color.blue(center) >= 251)
                    }
                    File(output, "meal-page-${i + 1}.png").outputStream().use { rendered.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    rendered.recycle()
                }
            }
        }
        val plain = File(output, "text-only.pdf")
        ReportExport.pdf("文字報告", "無照片的既有匯出", plain)
        ParcelFileDescriptor.open(plain, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { assertEquals(1, it.pageCount) }
        }
        val broken = File(output, "broken.jpg").apply { writeText("synthetic invalid image") }
        assertTrue(runCatching { ReportExport.pdf("錯誤測試", "不應假裝成功", File(output, "invalid.pdf"), photos = listOf(broken)) }.isFailure)
        // A previous decode failure must not leave the next document unusable.
        ReportExport.pdf("重試", "成功", File(output, "retry.pdf"))
    }

    private fun photo(name: String, w: Int, h: Int): File {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.CYAN)
        Canvas(bitmap).drawRect(0f, 0f, w.toFloat(), h / 10f, Paint().apply { color = Color.RED })
        return File(output, name).also { file ->
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    private fun screenshot(name: String) {
        instrumentation.waitForIdleSync()
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        File(output, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private fun findText(text: String): android.view.accessibility.AccessibilityNodeInfo? {
        fun visit(node: android.view.accessibility.AccessibilityNodeInfo?): android.view.accessibility.AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.text?.toString() == text && node.isVisibleToUser) return node
            for (i in 0 until node.childCount) visit(node.getChild(i))?.let { return it }
            return null
        }
        val deadline = android.os.SystemClock.uptimeMillis() + 8000
        do {
            instrumentation.waitForIdleSync()
            visit(instrumentation.uiAutomation.rootInActiveWindow)?.let { return it }
            android.os.SystemClock.sleep(100)
        } while (android.os.SystemClock.uptimeMillis() < deadline)
        return null
    }
}
