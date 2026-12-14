package com.example.wristai.car

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileNotFoundException

/**
 * 車機媒體清單的圖示：車機（Android Auto／車上系統）讀不了向量圖示（xml），會換成預設音符；
 * 這裡把我們的 ic_sc_* 畫成 PNG 給它讀。只給 ic_sc_ 開頭的圖示，沒有別的資料。
 */
class CarIconProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val c = context ?: throw FileNotFoundException()
        val name = uri.lastPathSegment?.removeSuffix(".png").orEmpty()
        if (mode != "r" || !NAME.matches(name)) throw FileNotFoundException(name)
        val id = c.resources.getIdentifier(name, "drawable", c.packageName)
        if (id == 0) throw FileNotFoundException(name)
        val f = File(File(c.cacheDir, "car-icons").apply { mkdirs() }, "$name-$SIZE.png")
        if (!f.exists()) synchronized(this) {
            if (!f.exists()) {
                val d = ContextCompat.getDrawable(c, id) ?: throw FileNotFoundException(name)
                val b = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
                d.setBounds(0, 0, SIZE, SIZE); d.draw(Canvas(b))
                val tmp = File(f.path + ".tmp")
                tmp.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                tmp.renameTo(f)
            }
        }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri) = "image/png"
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        private const val SIZE = 128
        private val NAME = Regex("ic_sc_[a-z_]+")
        fun uri(c: Context, res: Int): Uri =
            Uri.parse("content://${c.packageName}.caricons/${c.resources.getResourceEntryName(res)}.png")
    }
}
