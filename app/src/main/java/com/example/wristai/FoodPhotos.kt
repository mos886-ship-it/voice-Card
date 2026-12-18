package com.example.wristai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.io.File

/**
 * 饮食拍照：一餐最多 [MAX] 张，存成 photo_1.jpg… 放在记录资料夹里（Drive 备份会一起备份）。
 *
 * 照片一律缩成长边 [LONG_EDGE] 像素、JPEG 品质 [QUALITY]（约 60–120 KB）：
 * Gemini 768 以内都算一样的价钱（一块），手机上看也够清楚；重新编码顺便去掉 EXIF（GPS 位置）。
 */
object FoodPhotos {
    const val MAX = 3
    const val LONG_EDGE = 768
    const val QUALITY = 80

    /** 「拍照＋口述」：照片先放这里，手机录音开始时（[PhoneRecordingService]）接进那笔饮食记录。 */
    @Volatile var pendingForVoice: List<File>? = null

    /** 拍照记录的位置：打开拍照时就开始定位（在哪里拍的），送出后存进记录；口述的由手机录音自己定位。 */
    @Volatile private var geoJob: kotlinx.coroutines.Deferred<com.example.voiceai.shared.GeoFix?>? = null

    fun startGeo(context: Context) {
        val app = context.applicationContext
        geoJob?.cancel()
        geoJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
            .async { com.example.voiceai.shared.GeoFix.current(app) }
    }

    fun cancelGeo() { geoJob?.cancel(); geoJob = null }

    fun files(context: Context, id: String): List<File> =
        MeetingStore.dir(context, id).listFiles { f -> f.name.matches(Regex("photo_\\d+\\.jpg")) }
            ?.sortedBy { it.name }.orEmpty()

    /** 系统相机要写入的位置（FileProvider，不需要相机权限）。 */
    fun newCaptureUri(context: Context): Pair<File, Uri> {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val f = File(dir, "cap_${System.currentTimeMillis()}.jpg")
        return f to FileProvider.getUriForFile(context, context.packageName + ".files", f)
    }

    private fun stagingDir(context: Context) = File(context.cacheDir, "food_pending").apply { mkdirs() }

    /** 清掉还没送出的照片（打开拍照画面 / 取消时）。 */
    fun clearStaging(context: Context) {
        stagingDir(context).listFiles()?.forEach { it.delete() }
        File(context.cacheDir, "camera").listFiles()?.forEach { it.delete() }
        pendingForVoice = null
    }

    /** 读进一张照片（相机或相簿），转正、缩小、去 EXIF，存到暂存区；失败回 null。 */
    fun stage(context: Context, src: Uri, fromGallery: Boolean = true): File? {
        val metadata = FoodPhotoMetadata.read(context, src, fromGallery)
        return encode(context, src, File(stagingDir(context), "p_${System.nanoTime()}.jpg"))?.let { image ->
            runCatching { metadata.write(image); image }.getOrElse { image.delete(); null }
        }
    }

    internal fun encode(context: Context, src: Uri, file: File): File? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(src)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val longest = maxOf(bounds.outWidth, bounds.outHeight).takeIf { it > 0 } ?: return null
        var sample = 1
        while (longest / (sample * 2) >= LONG_EDGE) sample *= 2
        val decoded = context.contentResolver.openInputStream(src)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val orientation = runCatching { context.contentResolver.openInputStream(src)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val scale = minOf(1f, LONG_EDGE.toFloat() / maxOf(decoded.width, decoded.height))
        val m = Matrix().apply {
            postScale(scale, scale)
            when (orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { postScale(-1f, 1f); postRotate(270f) }
                ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> { postScale(-1f, 1f); postRotate(90f) }
                ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            }
        }
        val out = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
        try {
            file.outputStream().use { check(out.compress(Bitmap.CompressFormat.JPEG, QUALITY, it)) }
            file
        } finally {
            if (out !== decoded) out.recycle()
            decoded.recycle()
        }
    }.getOrNull()

    /** 把暂存的照片搬进记录资料夹（photo_1.jpg…）。 */
    fun attach(context: Context, id: String, staged: List<File>) {
        val start = files(context, id).size
        staged.take(MAX - start).forEachIndexed { i, f ->
            val dst = File(MeetingStore.dir(context, id), "photo_${start + i + 1}.jpg")
            val metadata = FoodPhotoMetadata.load(f)
            if (!f.renameTo(dst)) { f.copyTo(dst, overwrite = true); f.delete() }
            metadata?.write(dst)
            FoodPhotoMetadata.sidecar(f).delete()
        }
    }

    /** 只有照片（没有口述）：建一笔饮食记录并开始处理，回传记录 id。 */
    fun createPhotoOnly(context: Context, staged: List<File>,portionPercent:Int=100,selectedMeal:String?=null): String {
        val id = com.example.voiceai.shared.RecordingIds.newId(context, FoodLog.ID_PREFIX)
        val now = System.currentTimeMillis()
        val metadata = staged.firstOrNull()?.let { FoodPhotoMetadata.load(it) }
        MeetingStore.save(context, Meeting(
            id = id, status = MeetingStatus.RECEIVED, createdAt = metadata?.capturedAt ?: now, durationSec = 0.0,
            watchNodeId = null, title = null, error = null, source = SOURCE,
            portionPercent=portionPercent,selectedMeal=selectedMeal,
            importedAt = if (metadata?.fromGallery == true) now else null,
            lang = SpeechLang.currentCode(context), dialect = SpeechLang.currentDialect(context),
        ))
        attach(context, id, staged)
        metadata?.geo?.let { MeetingStore.saveGeo(context, id, it) }
        ProcessMeetingWorker.enqueue(context, id)
        // Imported images must never inherit the phone's present location.
        if (metadata?.fromGallery == true || metadata?.geo != null) { cancelGeo(); return id }
        // 位置：等打开拍照时开始的定位（没有就现在定位），存成这笔记录的地点
        val app = context.applicationContext
        val job = geoJob ?: kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
            .async { com.example.voiceai.shared.GeoFix.current(app) }
        geoJob = null
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching { job.await() }.getOrNull()?.let { MeetingStore.saveGeo(app, id, it.copy(source = "phone")) }
        }
        return id
    }

    /** Meeting.source：只有照片的饮食记录。 */
    const val SOURCE = "photo"
}
