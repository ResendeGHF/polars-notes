package com.xnotes.platform

import android.graphics.Bitmap
import android.graphics.Canvas
import com.xnotes.core.model.Rgba
import com.xnotes.core.pal.RasterSurface
import com.xnotes.core.pal.Renderer
import com.xnotes.core.pal.SurfaceFactory

/** A [RasterSurface] backed by an ARGB_8888 [Bitmap]. */
class AndroidRasterSurface(
    val bitmap: Bitmap,
    override val devicePixelRatio: Double = 1.0,
) : RasterSurface {

    override val width: Int get() = bitmap.width
    override val height: Int get() = bitmap.height

    private var cachedCanvas: Canvas? = null
    private var cachedRenderer: AndroidRenderer? = null
    private var baseSaveCount = 0

    override fun fill(color: Rgba) {
        bitmap.eraseColor(color.toArgb())
    }

    override fun renderer(): Renderer {
        // Reuse the native Canvas/renderer (and its paints, blur cache, math ink and scratch Path)
        // across incremental appends and cache rebuilds on this surface. Callers sometimes scale or
        // translate without save/restore, so each rebind resets to the clean saved base state.
        val c = cachedCanvas ?: Canvas(bitmap).also {
            baseSaveCount = it.saveCount
            it.save()
            cachedCanvas = it
        }
        if (cachedRenderer != null) {
            c.restoreToCount(baseSaveCount)
            c.save()
        }
        val r = cachedRenderer ?: AndroidRenderer(c).also { cachedRenderer = it }
        r.bind(c)
        return r
    }

    override fun recycle() {
        cachedRenderer = null
        cachedCanvas = null
        if (!bitmap.isRecycled) bitmap.recycle()
    }

    companion object {
        fun create(widthPx: Int, heightPx: Int, devicePixelRatio: Double = 1.0): AndroidRasterSurface {
            val bmp = Bitmap.createBitmap(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            return AndroidRasterSurface(bmp, devicePixelRatio)
        }
    }
}

/** Allocates [AndroidRasterSurface]s for the page cache, thumbnails and frames. */
class AndroidSurfaceFactory : SurfaceFactory {
    override fun create(widthPx: Int, heightPx: Int, devicePixelRatio: Double): RasterSurface =
        AndroidRasterSurface.create(widthPx, heightPx, devicePixelRatio)
}
