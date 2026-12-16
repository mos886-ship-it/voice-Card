package com.example.wristai

import android.content.Context
import android.media.ExifInterface
import android.net.Uri
import com.example.voiceai.shared.GeoFix
import org.json.JSONObject
import java.io.File
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Local sidecar only: normalized images remain free of EXIF, including GPS. */
data class FoodPhotoMetadata(val fromGallery: Boolean, val capturedAt: Long?, val assumedTimeZone: Boolean, val geo: GeoFix?) {
    fun write(image: File) = sidecar(image).writeText(JSONObject()
        .put("fromGallery", fromGallery).put("capturedAt", capturedAt)
        .put("assumedTimeZone", assumedTimeZone).put("geo", geo?.let { JSONObject(it.toJson()) }).toString())

    companion object {
        fun sidecar(image: File) = File(image.parentFile, image.name + ".meta.json")
        fun load(image: File): FoodPhotoMetadata? = runCatching {
            val j = JSONObject(sidecar(image).readText())
            FoodPhotoMetadata(j.getBoolean("fromGallery"), if (j.isNull("capturedAt")) null else j.getLong("capturedAt"),
                j.optBoolean("assumedTimeZone"), GeoFix.fromJson(j.optJSONObject("geo")?.toString()))
        }.getOrNull()

        fun read(context: Context, uri: Uri, fromGallery: Boolean): FoodPhotoMetadata {
            val exif = runCatching { context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) } }.getOrNull()
                ?: return FoodPhotoMetadata(fromGallery, null, false, null)
            val raw = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
            val offset = exif.getAttribute("OffsetTimeOriginal")
            val validOffset = offset?.matches(Regex("[+-](?:0[0-9]|1[0-4]):[0-5][0-9]")) == true
            val parser = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).apply {
                isLenient = false
                timeZone = if (validOffset) TimeZone.getTimeZone("GMT$offset") else TimeZone.getDefault()
            }
            val position = ParsePosition(0)
            val captured = raw?.let { value -> parser.parse(value, position)?.takeIf { position.index == value.length }?.time }
            val coords = FloatArray(2)
            val geo = if (exif.getLatLong(coords) && coords.all { it.isFinite() } && coords[0] in -90f..90f && coords[1] in -180f..180f)
                GeoFix(coords[0].toDouble(), coords[1].toDouble(), 0f, captured ?: 0L, source = "photo") else null
            return FoodPhotoMetadata(fromGallery, captured, captured != null && !validOffset, geo)
        }
    }
}
