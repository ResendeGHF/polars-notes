package com.xnotes.platform

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.xnotes.core.model.Model3D
import com.xnotes.core.model.Model3DException
import com.xnotes.core.model.Model3DMarker
import com.xnotes.core.model.Model3DParser
import com.xnotes.core.model.Model3DRaster
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Copies a picked 3D model into the note's private work dir, validates/parses it within the
 * bounded parser and renders the first transparent PNG preview with the marker that turns the
 * canvas picture into an interactive 3D frame. All work here is IO/CPU-heavy: call off the main
 * thread.
 */
object Model3DImport {
    const val PREVIEW_SIZE = 640

    enum class Failure { UNSUPPORTED, TOO_LARGE, INVALID }

    sealed class Result {
        class Ok(
            val raw: File,
            val format: String,
            val title: String,
            val preview: File,
            val width: Int,
            val height: Int,
        ) : Result()
        class Err(val failure: Failure, val detail: String = "") : Result()
    }

    fun prepare(context: Context, uri: Uri, name: String, imageDir: File): Result {
        val format = Model3D.formatForName(name) ?: return Result.Err(Failure.UNSUPPORTED)
        val title = name.substringBeforeLast('.').ifBlank { "3D model" }.take(120)
        if (!imageDir.isDirectory && !imageDir.mkdirs()) return Result.Err(Failure.INVALID)
        val raw = runCatching { File.createTempFile("model", ".$format", imageDir) }.getOrNull()
            ?: return Result.Err(Failure.INVALID)
        val preview = runCatching { File.createTempFile("modelprev", ".png", imageDir) }.getOrNull()
        if (preview == null) { raw.delete(); return Result.Err(Failure.INVALID) }
        try {
            val input = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
                ?: return fail(raw, preview, Failure.INVALID)
            input.use { src ->
                FileOutputStream(raw).use { dst ->
                    val buf = ByteArray(128 * 1024)
                    var total = 0L
                    while (true) {
                        val n = src.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > Model3D.MAX_FILE_BYTES) return fail(raw, preview, Failure.TOO_LARGE)
                        dst.write(buf, 0, n)
                    }
                    if (total <= 0L) return fail(raw, preview, Failure.INVALID)
                }
            }
            val mesh = try {
                Model3DParser.parse(raw, format)
            } catch (e: Model3DException) {
                val failure = if (raw.length() > Model3D.MAX_FILE_BYTES) Failure.TOO_LARGE else Failure.INVALID
                return fail(raw, preview, failure, e.message.orEmpty())
            } catch (_: OutOfMemoryError) {
                return fail(raw, preview, Failure.TOO_LARGE)
            }
            val pixels = try {
                Model3DRaster.render(mesh, PREVIEW_SIZE, PREVIEW_SIZE)
            } catch (_: OutOfMemoryError) {
                return fail(raw, preview, Failure.TOO_LARGE)
            }
            val bmp = runCatching { Bitmap.createBitmap(pixels, PREVIEW_SIZE, PREVIEW_SIZE, Bitmap.Config.ARGB_8888) }.getOrNull()
                ?: return fail(raw, preview, Failure.INVALID)
            val png = try {
                encodePng(bmp)?.let { Model3DMarker.embed(it, format, title) }
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            } ?: return fail(raw, preview, Failure.INVALID)
            preview.writeBytes(png)
            return Result.Ok(raw, format, title, preview, PREVIEW_SIZE, PREVIEW_SIZE)
        } catch (_: Throwable) {
            return fail(raw, preview, Failure.INVALID)
        }
    }

    /**
     * Encode a GL capture [bitmap] as a marked preview PNG in [imageDir], returning the new file
     * and its pixel size. Does not recycle [bitmap]; the caller owns it.
     */
    fun encodePreview(bitmap: Bitmap, format: String, title: String, imageDir: File): Pair<File, Int>? {
        if (!imageDir.isDirectory && !imageDir.mkdirs()) return null
        val bytes = encodePng(bitmap)?.let { Model3DMarker.embed(it, format, title) } ?: return null
        val file = runCatching { File.createTempFile("modelprev", ".png", imageDir) }.getOrNull() ?: return null
        val ok = runCatching {
            FileOutputStream(file).use { it.write(bytes) }
            true
        }.getOrDefault(false)
        if (!ok) { file.delete(); return null }
        return file to bitmap.width
    }

    private fun encodePng(bitmap: Bitmap): ByteArray? = runCatching {
        ByteArrayOutputStream().use { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) null else out.toByteArray()
        }
    }.getOrNull()

    private fun fail(raw: File, preview: File, failure: Failure, detail: String = ""): Result {
        runCatching { raw.delete() }
        runCatching { preview.delete() }
        return Result.Err(failure, detail)
    }
}
