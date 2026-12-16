package com.example.wristai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import com.example.voiceai.talkcore.StickerPackRules as Rules
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry

/** Local-only drafts. No owner, activation or chat publication is inferred from import. */
object StickerDrafts {
    data class Draft(val id: String, val title: String, val images: List<File>, val labels: List<String>, val bytes: Long)
    private fun root(context: Context) = File(context.filesDir, "sticker_drafts").apply { mkdirs() }
    fun remove(context: Context, id: String) {
        require(Regex("[a-f0-9-]{36}").matches(id))
        val parent = root(context).canonicalFile
        val folder = File(parent, id).canonicalFile
        require(folder.parentFile == parent)
        check(folder.deleteRecursively())
    }
    fun list(context: Context): List<Draft> = root(context).listFiles().orEmpty().mapNotNull { folder -> runCatching {
        val j = JSONObject(File(folder, "draft.json").readText())
        val count = j.getInt("count").also { require(it in 1..Rules.MAX_COUNT) }
        val order = j.optJSONArray("order")?.let { rows -> (0 until rows.length()).map { rows.getString(it) } } ?: (1..count).map { "$it.png" }
        require(order.size == count && order.distinct().size == count && order.all { it.matches(Regex("[0-9]{1,2}[.]png")) })
        Draft(folder.name, j.getString("title"), order.map { File(folder, it).also { f -> require(f.isFile) } },
            (0 until count).map { j.getJSONArray("labels").getString(it) }, folder.walkTopDown().filter { it.isFile }.sumOf { it.length() })
    }.getOrNull() }.sortedBy { it.title }

    fun edit(context: Context, id: String, title: String, ordered: List<Pair<String, String>>): Draft {
        val draft = list(context).first { it.id == id }
        require(title.trim().length in 1..40 && ordered.size == draft.images.size)
        require(ordered.map { it.first }.toSet() == draft.images.map { it.name }.toSet())
        require(ordered.all { it.second.trim().length in 1..40 })
        val json = JSONObject().put("title", title.trim()).put("count", ordered.size)
            .put("order", JSONArray(ordered.map { it.first })).put("labels", JSONArray(ordered.map { it.second.trim() }))
        val target = android.util.AtomicFile(File(draft.images.first().parentFile, "draft.json"))
        val output = target.startWrite()
        try { output.write(json.toString().toByteArray()); target.finishWrite(output) }
        catch (error: Throwable) { target.failWrite(output); throw error }
        return list(context).first { it.id == id }
    }

    fun export(context: Context, id: String): File {
        val draft = list(context).first { it.id == id }
        val destination = File(File(context.cacheDir, "share").apply { mkdirs() }, "$id.dylanstickers")
        val items = JSONArray()
        draft.images.forEachIndexed { index, _ -> items.put(JSONObject().put("id", "s${index+1}").put("file", "stickers/${index+1}.png").put("label", draft.labels[index])) }
        val manifest = JSONObject().put("format", "dylan.sticker-pack").put("schemaVersion", 1).put("title", draft.title).put("stickers", items)
        ZipOutputStream(destination.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json")); zip.write(manifest.toString().toByteArray()); zip.closeEntry()
            draft.images.forEachIndexed { index, file ->
                zip.putNextEntry(ZipEntry("stickers/${index+1}.png")); file.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            }
        }
        return destination
    }

    private fun bounded(input: InputStream, max: Int): ByteArray = input.use {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val size = it.read(buffer)
            if (size < 0) break
            require(output.size().toLong() + size <= max)
            output.write(buffer, 0, size)
        }
        output.toByteArray()
    }

    private fun image(bytes: ByteArray, output: File) {
        val png = bytes.size >= 8 && bytes.take(8) == listOf(137,80,78,71,13,10,26,10).map { it.toByte() }
        val jpg = bytes.size > 3 && bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() && bytes[2] == 0xff.toByte()
        require(png || jpg)
        if (png) {
            var at = 8
            while (at + 12 <= bytes.size) {
                val size = java.nio.ByteBuffer.wrap(bytes, at, 4).int
                require(size >= 0 && at.toLong() + 12 + size <= bytes.size)
                require(String(bytes, at + 4, 4, Charsets.US_ASCII) != "acTL") // APNG is not a static sticker.
                at += size + 12
            }
            require(at == bytes.size)
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth in 1..4096 && bounds.outHeight in 1..4096)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
        val original = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: error("image")
        val normalized = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        var oriented = original
        try {
            val orientation = runCatching { android.media.ExifInterface(bytes.inputStream()).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)
            val matrix = android.graphics.Matrix().apply { when (orientation) {
                2 -> postScale(-1f, 1f)
                3 -> postRotate(180f)
                4 -> postScale(1f, -1f)
                5 -> { postScale(-1f, 1f); postRotate(270f) }
                6 -> postRotate(90f)
                7 -> { postScale(-1f, 1f); postRotate(90f) }
                8 -> postRotate(270f)
            } }
            oriented = Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
            val scale = minOf(448f / oriented.width, 448f / oriented.height)
            val w = oriented.width * scale; val h = oriented.height * scale
            Canvas(normalized).drawBitmap(oriented, null, RectF((512-w)/2, (512-h)/2, (512+w)/2, (512+h)/2), Paint(Paint.FILTER_BITMAP_FLAG))
            output.outputStream().use { check(normalized.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            require(output.length() <= 2 * 1024 * 1024)
            val thumbnail = Bitmap.createScaledBitmap(normalized, 128, 128, true)
            try { File(output.parentFile, output.nameWithoutExtension + "-thumb.png").outputStream().use { thumbnail.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            finally { thumbnail.recycle() }
        } finally { if (oriented !== original) oriented.recycle(); original.recycle(); normalized.recycle() }
    }

    fun importImages(context: Context, uris: List<Uri>, title: String): Draft {
        require(uris.size in 1..Rules.MAX_COUNT)
        return create(context, title, uris.mapIndexed { i, _ -> "${i+1}" }) { dir ->
            uris.forEachIndexed { i, uri ->
                image(bounded(context.contentResolver.openInputStream(uri) ?: error("image"), Rules.MAX_SOURCE_BYTES), File(dir, "${i+1}.png"))
            }
        }
    }

    fun importZip(context: Context, uri: Uri): Draft {
        val temporary = File(context.cacheDir, "sticker-import-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            // Spool compressed input with a strict budget; never extract to paths supplied by the archive.
            val archive = File(temporary, "input.zip")
            archive.outputStream().use { out ->
                context.contentResolver.openInputStream(uri)!!.use { input ->
                    val buffer = ByteArray(8192); var size = 0L
                    while (true) { val n = input.read(buffer); if (n < 0) break; size += n; require(size <= Rules.MAX_ZIP_BYTES); out.write(buffer, 0, n) }
                }
            }
            val files = linkedMapOf<String, File>(); val lower = mutableSetOf<String>(); var expanded = 0L; var entries = 0
            ZipInputStream(archive.inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(++entries <= 64)
                    val path = entry.name
                    require(Rules.safePath(path.removeSuffix("/")))
                    if (entry.isDirectory) { zip.closeEntry(); continue }
                    require(files.size < 33 && lower.add(path.lowercase()))
                    val maximum = if (path == "manifest.json") 65536 else Rules.MAX_SOURCE_BYTES
                    val file = File(temporary, "entry-${files.size}")
                    file.outputStream().use { output ->
                        val buffer = ByteArray(8192); var size = 0
                        while (true) { val n = zip.read(buffer); if (n < 0) break; size += n; expanded += n
                            require(size <= maximum && expanded <= Rules.MAX_EXPANDED_BYTES); output.write(buffer, 0, n) }
                    }
                    files[path] = file; zip.closeEntry()
                }
            }
            val manifest = Rules.parseManifest(files["manifest.json"]!!.readText())
            require(files.keys == (manifest.stickers.map { it.file } + "manifest.json").toSet())
            return create(context, manifest.title, manifest.stickers.map { it.label }) { dir ->
                manifest.stickers.forEachIndexed { i, item -> image(files[item.file]!!.readBytes(), File(dir, "${i+1}.png")) }
            }
        } finally { temporary.deleteRecursively() }
    }

    private fun create(context: Context, title: String, labels: List<String>, write: (File) -> Unit): Draft {
        require(title.trim().length in 1..40)
        val id = UUID.randomUUID().toString()
        val temporary = File(context.cacheDir, "sticker-draft-$id").apply { mkdirs() }
        try {
            write(temporary)
            File(temporary, "draft.json").writeText(JSONObject().put("title", title.trim()).put("count", labels.size).put("labels", JSONArray(labels)).toString())
            val destination = File(root(context), id)
            check(temporary.renameTo(destination))
            return list(context).first { it.id == id }
        } finally { temporary.deleteRecursively() }
    }
}
