package com.example.wristai

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

internal object ChatPhotoGallery {
    suspend fun save(context: Context, photos: List<File>): Int = withContext(Dispatchers.IO) {
        photos.count { saveOne(context, it) }
    }

    private fun saveOne(context: Context, photo: File): Boolean {
        if (!photo.isFile || photo.length() == 0L) return false
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Dylan-${UUID.randomUUID()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Dylan")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = runCatching { resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull()
            ?: return false
        val written = runCatching {
            val target = checkNotNull(resolver.openOutputStream(uri))
            target.use { out -> photo.inputStream().use { it.copyTo(out) } }
            if (Build.VERSION.SDK_INT >= 29) {
                check(resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) == 1)
            }
        }.isSuccess
        if (!written) runCatching { resolver.delete(uri, null, null) }
        return written
    }
}
