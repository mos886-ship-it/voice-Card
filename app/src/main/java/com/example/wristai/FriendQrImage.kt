package com.example.wristai

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.qrcode.QRCodeMultiReader

object FriendQrImage {
    fun decodePixels(width: Int, height: Int, pixels: IntArray): List<String> {
        require(width in 1..2048 && height in 1..2048 && pixels.size == width * height)
        val source = RGBLuminanceSource(width, height, pixels)
        val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.CHARACTER_SET to "UTF-8")
        return listOf(source, source.invert()).flatMap { image ->
            try { QRCodeMultiReader().decodeMultiple(BinaryBitmap(HybridBinarizer(image)), hints).map { it.text } }
            catch (_: NotFoundException) { emptyList() }
        }.distinct()
    }

    fun read(context: Context, uri: Uri): List<String> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return emptyList()
        return try {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            decodePixels(bitmap.width, bitmap.height, pixels)
        } finally { bitmap.recycle() }
    }
}
