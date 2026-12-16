package com.example.wristai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

class StickerDraftSimulationTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir get() = File(context.cacheDir, "sticker-tests").apply { mkdirs() }
    @Before fun isolatedOnly() {
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation"))
        assumeTrue(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
    }
    private fun png(): ByteArray {
        val bitmap = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GREEN)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it); bitmap.recycle() }.toByteArray()
    }
    private fun zip(entries: List<Pair<String, ByteArray>>): Uri {
        val file = File(dir, "test-${System.nanoTime()}.zip")
        ZipOutputStream(file.outputStream()).use { zip -> entries.forEach { (name, bytes) ->
            zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
        } }
        return Uri.fromFile(file)
    }
    private val manifest = """{"format":"dylan.sticker-pack","schemaVersion":1,"title":"合成模擬貼圖","ownerId":"ignored","stickers":[{"id":"yes","file":"stickers/yes.png","label":"收到"}]}""".toByteArray()

    @Test fun importPersistsNormalizedTransparentDraftAndThumbnail() {
        val file = File(dir, "synthetic.png").apply { writeBytes(png()) }
        val draft = StickerDrafts.importImages(context, listOf(Uri.fromFile(file)), "合成圖片草稿")
        val image = BitmapFactory.decodeFile(draft.images.single().path)
        assertEquals(512, image.width); assertEquals(512, image.height)
        assertEquals(0, Color.alpha(image.getPixel(0,0)))
        assertEquals(Color.GREEN, image.getPixel(256,256)); image.recycle()
        assertTrue(File(draft.images.single().parentFile, "1-thumb.png").isFile)
        assertEquals(draft.id, StickerDrafts.list(context).first { it.id == draft.id }.id)
        assertTrue(file.exists())
        StickerDrafts.remove(context, draft.id)
        assertFalse(StickerDrafts.list(context).any { it.id == draft.id })
    }
    @Test fun acceptsAiZipAndRejectsUnlistedFilesAndTraversalAtomically() {
        val draft = StickerDrafts.importZip(context, zip(listOf("manifest.json" to manifest, "stickers/yes.png" to png())))
        assertEquals(listOf("收到"), draft.labels)
        val count = StickerDrafts.list(context).size
        listOf(
            listOf("manifest.json" to manifest, "../outside.png" to png()),
            listOf("manifest.json" to manifest, "stickers/yes.png" to png(), "extra.txt" to byteArrayOf(1)),
            listOf("manifest.json" to manifest, "stickers/yes.png" to "not an image".toByteArray()),
            listOf("manifest.json" to manifest, "stickers/yes.png" to png(), "STICKERS/YES.PNG" to png())
        ).forEach { entries -> assertTrue(runCatching { StickerDrafts.importZip(context, zip(entries)) }.isFailure) }
        assertEquals(count, StickerDrafts.list(context).size)
        assertFalse(File(context.cacheDir, "outside.png").exists())
    }
    @Test fun rejectsTooManyImagesAndNonImageInput() {
        val file = File(dir, "invalid.svg").apply { writeText("<svg/>") }
        assertTrue(runCatching { StickerDrafts.importImages(context, listOf(Uri.fromFile(file)), "錯誤") }.isFailure)
        assertTrue(runCatching { StickerDrafts.importImages(context, List(33) { Uri.fromFile(file) }, "過多") }.isFailure)
    }
    @Test fun editsOrderAndLabelsThenExportsAnImportablePack() {
        val first = File(dir, "edit1.png").apply { writeBytes(png()) }
        val second = File(dir, "edit2.png").apply { writeBytes(png()) }
        val draft = StickerDrafts.importImages(context, listOf(Uri.fromFile(first), Uri.fromFile(second)), "編輯前")
        val updated = StickerDrafts.edit(context, draft.id, "編輯後", listOf("2.png" to "晚安", "1.png" to "謝謝"))
        assertEquals("2.png", updated.images.first().name)
        assertEquals(listOf("晚安", "謝謝"), updated.labels)
        val exported = StickerDrafts.export(context, draft.id)
        val imported = StickerDrafts.importZip(context, Uri.fromFile(exported))
        assertEquals("編輯後", imported.title)
        assertEquals(updated.labels, imported.labels)
        assertTrue(runCatching { StickerDrafts.edit(context, draft.id, "非法", listOf("../1.png" to "x", "1.png" to "y")) }.isFailure)
    }
    @Test fun rejectsExpansionBudgetsExcessEntriesAndAnimatedPng() {
        val before = StickerDrafts.list(context).size
        val bomb = zip(listOf("manifest.json" to manifest, "stickers/yes.png" to ByteArray(11 * 1024 * 1024)))
        assertTrue(runCatching { StickerDrafts.importZip(context, bomb) }.isFailure)
        val directories = (1..65).map { "d$it/" to byteArrayOf() }
        assertTrue(runCatching { StickerDrafts.importZip(context, zip(directories)) }.isFailure)
        val original = png()
        val chunk = ByteArrayOutputStream().also { output ->
            java.io.DataOutputStream(output).use { stream ->
                stream.writeInt(8); stream.writeBytes("acTL"); stream.writeInt(1); stream.writeInt(0)
                val crc = java.util.zip.CRC32().apply { update("acTL".toByteArray()); update(byteArrayOf(0,0,0,1,0,0,0,0)) }
                stream.writeInt(crc.value.toInt())
            }
        }.toByteArray()
        val animated = File(dir, "animated.png").apply { writeBytes(original.copyOfRange(0,33) + chunk + original.copyOfRange(33, original.size)) }
        assertTrue(runCatching { StickerDrafts.importImages(context, listOf(Uri.fromFile(animated)), "動畫") }.isFailure)
        assertEquals(before, StickerDrafts.list(context).size)
    }
    @Test fun importsMaximumPackSequentiallyWithPssEvidence() {
        val source = File(dir, "large-synthetic.jpg")
        val bitmap = Bitmap.createBitmap(4096,4096,Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.MAGENTA)
        source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }; bitmap.recycle()
        System.gc()
        val running = java.util.concurrent.atomic.AtomicBoolean(true)
        val peak = java.util.concurrent.atomic.AtomicLong(android.os.Debug.getPss())
        val before = peak.get()
        val monitor = Thread { while (running.get()) {
            peak.accumulateAndGet(android.os.Debug.getPss()) { a,b -> maxOf(a,b) }
            Thread.sleep(20)
        } }
        monitor.start()
        try {
            val draft = StickerDrafts.importImages(context, List(32) { Uri.fromFile(source) }, "32張合成容量測試")
            assertEquals(32, draft.images.size)
            File(context.filesDir, "redesign-simulation/sticker-memory.json").apply { parentFile?.mkdirs() }.writeText(
                org.json.JSONObject().put("synthetic", true).put("count", 32).put("inputEdge",4096)
                    .put("beforePssKiB",before).put("sampledPeakPssKiB",peak.get()).put("storedBytes",draft.bytes).toString())
        } finally { running.set(false); monitor.join(2000) }
    }
}
