package com.xnotes.platform

import android.graphics.Bitmap
import android.graphics.Color
import com.xnotes.core.model.ImageData
import com.xnotes.core.model.PaintItem
import com.xnotes.paint.PaintEngine
import java.io.File
import java.io.FileOutputStream

/**
 * Produces the flattened high-quality preview stored on a [PaintItem] for single-bitmap canvas
 * rendering, thumbnails and note/canvas embedding. Visible artwork layers are composited over
 * transparency (matching the paint editor's canvas) at up to [MAX_SIDE] on the long edge and
 * written losslessly as PNG so transparency, blends and fine ink stay exact.
 */
object PaintPreviewRenderer {
    const val MAX_SIDE = 2048

    fun render(engine: PaintEngine, dir: File): ImageData? {
        val bitmap = engine.renderCompositeBitmap(MAX_SIDE, Color.TRANSPARENT) ?: return null
        return try {
            write(bitmap, dir)
        } finally {
            if (!bitmap.isRecycled) runCatching { bitmap.recycle() }
        }
    }

    /** Flatten an item from its current layer files using a short-lived PaintEngine. */
    fun renderFromItem(item: PaintItem, dir: File): ImageData? {
        val engine = PaintEngine.open(item, dir) ?: return null
        return try {
            render(engine, dir)
        } finally {
            runCatching { engine.close() }
        }
    }

    private fun write(bitmap: Bitmap, dir: File): ImageData? {
        if (!dir.isDirectory && !dir.mkdirs()) return null
        val file = runCatching { File.createTempFile("paintpreview", ".png", dir) }.getOrNull() ?: return null
        val ok = runCatching {
            FileOutputStream(file).buffered().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }.getOrDefault(false)
        if (!ok) {
            runCatching { file.delete() }
            return null
        }
        return ImageData(file, bitmap.width, bitmap.height)
    }
}
