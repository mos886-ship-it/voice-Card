package com.example.wristai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.OffsetDateTime
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

class FoodMetadataSimulationTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir get() = File(context.filesDir, "food-metadata-simulation").apply { mkdirs() }
    @Before fun isolatedOnly() {
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation"))
        assumeTrue(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
    }
    private fun image(name: String): File = File(dir, name).also { file ->
        val b = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888)
        b.eraseColor(Color.BLUE)
        file.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 100, it) }
        b.recycle()
    }
    @Test fun exifPreservedLocallyButStrippedFromImage() {
        val source = image("original.jpg")
        ExifInterface(source).apply {
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2020:02:03 04:05:06")
            setAttribute("OffsetTimeOriginal", "+08:00")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "25/1,0/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "121/1,0/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "E")
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val staged = FoodPhotos.stage(context, Uri.fromFile(source), true)!!
        val metadata = FoodPhotoMetadata.load(staged)!!
        assertEquals(OffsetDateTime.parse("2020-02-03T04:05:06+08:00").toInstant().toEpochMilli(), metadata.capturedAt)
        assertFalse(metadata.assumedTimeZone)
        assertEquals(25.0, metadata.geo!!.lat, 0.0001)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(staged.path, bounds)
        assertEquals(40, bounds.outWidth); assertEquals(80, bounds.outHeight)
        assertNull(ExifInterface(staged).getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        assertNull(ExifInterface(staged).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        val id = "food_sim_metadata_${System.nanoTime()}"
        FoodPhotos.attach(context, id, listOf(staged))
        assertEquals(metadata, FoodPhotoMetadata.load(FoodPhotos.files(context, id).single()))
        assertTrue(source.exists()) // Import never moves/deletes the user's original.
    }
    @Test fun missingOrInvalidExifDoesNotInventTimeOrLocation() {
        val original = image("missing.jpg")
        var metadata = FoodPhotoMetadata.read(context, Uri.fromFile(original), true)
        assertTrue(metadata.fromGallery); assertNull(metadata.capturedAt); assertNull(metadata.geo)
        ExifInterface(original).apply {
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2020:02:31 25:99:99")
            saveAttributes()
        }
        metadata = FoodPhotoMetadata.read(context, Uri.fromFile(original), true)
        assertNull(metadata.capturedAt); assertNull(metadata.geo)
    }
    @Test fun allEightExifOrientationsPreserveTheExpectedTopLeftCorner() {
        val colors = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
        val expected = listOf(0, 1, 3, 2, 0, 2, 3, 1)
        for (orientation in 1..8) {
            val file = File(dir, "orientation-$orientation.jpg")
            val bitmap = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888)
            for (y in 0 until 40) for (x in 0 until 80) bitmap.setPixel(x, y, colors[(if(y >= 20) 2 else 0) + if(x >= 40) 1 else 0])
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it) }; bitmap.recycle()
            ExifInterface(file).apply { setAttribute(ExifInterface.TAG_ORIENTATION, "$orientation"); saveAttributes() }
            val output = File(dir, "normalized-$orientation.jpg")
            assertNotNull(FoodPhotos.encode(context, Uri.fromFile(file), output))
            val decoded = BitmapFactory.decodeFile(output.path)
            val pixel = decoded.getPixel(decoded.width / 4, decoded.height / 4)
            val want = colors[expected[orientation-1]]
            assertTrue("orientation=$orientation", kotlin.math.abs(Color.red(pixel)-Color.red(want)) < 30 &&
                kotlin.math.abs(Color.green(pixel)-Color.green(want)) < 30 && kotlin.math.abs(Color.blue(pixel)-Color.blue(want)) < 30)
            decoded.recycle()
        }
    }
}
