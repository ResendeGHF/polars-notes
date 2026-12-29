package com.xnotes.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/** Stores the floating pixel-paint reference image and decodes picked image URIs. */
object PaintReferenceStore {
    private const val FLOATING_FILE = "paint_floating_reference.png"
    const val MAX_DECODE_SIDE = 2048

    /** Decode an image picked through the system picker, applying EXIF rotation and downsampling. */
    fun decodeImage(context: Context, uri: Uri, maxSide: Int = MAX_DECODE_SIDE): Bitmap? {
        val app = context.applicationContext
        val tmp = runCatching { File.createTempFile("paintref", ".img", app.cacheDir) }.getOrNull() ?: return null
        return try {
            val copied = app.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmp).use { out -> input.copyTo(out) }
                true
            } ?: false
            if (!copied) return null
            val decoded = ImageDecoder.decodeSampledFile(tmp.path, maxSide, maxSide) ?: return null
            val turn = ImageDecoder.exifTurn(tmp.path)
            if (turn == 0) {
                decoded
            } else {
                runCatching {
                    val m = Matrix().apply { postRotate(turn.toFloat()) }
                    val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
                    if (rotated !== decoded) decoded.recycle()
                    rotated
                }.getOrElse {
                    decoded.recycle()
                    null
                }
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { tmp.delete() }
        }
    }

    private fun floatingFile(context: Context): File = File(context.applicationContext.filesDir, FLOATING_FILE)

    fun hasFloating(context: Context): Boolean = floatingFile(context).let { it.isFile && it.length() > 0L }

    fun saveFloating(context: Context, bitmap: Bitmap): Boolean {
        val target = floatingFile(context)
        val dir = target.parentFile ?: return false
        if (!dir.exists()) dir.mkdirs()
        val tmp = runCatching { File.createTempFile("paintref", ".png", dir) }.getOrNull() ?: return false
        return try {
            val ok = FileOutputStream(tmp).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (ok && tmp.isFile) {
                target.delete()
                if (tmp.renameTo(target)) true else { tmp.delete(); false }
            } else {
                tmp.delete()
                false
            }
        } catch (_: Throwable) {
            runCatching { tmp.delete() }
            false
        }
    }

    fun loadFloating(context: Context): Bitmap? = runCatching {
        val f = floatingFile(context)
        if (!f.isFile) null else BitmapFactory.decodeFile(f.path)
    }.getOrNull()

    fun clearFloating(context: Context) {
        runCatching { floatingFile(context).delete() }
    }
}
