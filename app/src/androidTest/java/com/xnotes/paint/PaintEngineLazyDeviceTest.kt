package com.xnotes.paint

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import android.test.InstrumentationTestCase
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.ImageData
import com.xnotes.core.model.PaintItem
import com.xnotes.core.model.PaintLayer
import com.xnotes.core.model.Rgba
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Device-side check of the lazy paint opening/editing/saving pipeline. */
@Suppress("DEPRECATION")
class PaintEngineLazyDeviceTest : InstrumentationTestCase() {
    private fun png(file: File, configure: (Canvas, Bitmap) -> Unit) {
        val bmp = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
        configure(Canvas(bmp), bmp)
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }

    fun testLazyOpenPreviewEditAndSave() {
        val dir = File(instrumentation.targetContext.cacheDir, "paint-lazy-test").apply {
            mkdirs()
            listFiles()?.forEach { it.delete() }
        }
        val a = File(dir, "layer-a.png")
        val b = File(dir, "layer-b.png")
        val red = Color.rgb(220, 40, 40)
        val blue = Color.rgb(30, 60, 220)
        val green = Color.rgb(30, 200, 70)
        png(a) { c, bmp ->
            c.drawColor(red)
            bmp.setPixel(600, 100, blue)
        }
        png(b) { _, bmp -> bmp.setPixel(10, 10, green) }
        val item = PaintItem(
            Rect(0.0, 0.0, 1024.0, 1024.0), 1024, 1024,
            mutableListOf(
                PaintLayer(1, "Base", image = ImageData(a, 1024, 1024)),
                PaintLayer(2, "Ink", image = ImageData(b, 1024, 1024)),
            ),
        ).also { it.uid = "lazy-test" }

        val progress = AtomicInteger()
        val started = System.nanoTime()
        val engine = PaintEngine.open(item, dir) { done, total ->
            progress.set(done * 100 + total)
        } ?: error("PaintEngine.open returned null")
        val openMs = (System.nanoTime() - started) / 1_000_000
        assertTrue("open progress reported (${progress.get()})", progress.get() > 0)
        assertTrue("lazy open should not materialise every tile (${openMs}ms)", openMs < 4_000)

        // Fit-view rendering uses the sampled previews, not the full tile grid.
        val preview = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        Canvas(preview).apply {
            scale(0.25f, 0.25f)
            engine.drawLayers(this, RectF(0f, 0f, 1024f, 1024f), scale = 0.25f)
        }
        assertTrue("preview rendered base layer", preview.getPixel(50, 50) == red)
        preview.recycle()

        // Editing a lazy layer decodes only the touched tile; untouched original pixels must
        // survive into the next save (green dot at 10,10, red painted block at 750,750).
        val path = Path().apply { addRect(700f, 700f, 800f, 800f, Path.Direction.CW) }
        assertTrue(engine.drawShape(path, RectF(700f, 700f, 800f, 800f), Rgba(240, 240, 240, 255), Rgba(240, 240, 240, 255), 2f))
        val snap = engine.snapshot()
        val saved = engine.encodeSnapshot(snap, dir, item.layers)
        assertNotNull(saved)
        assertEquals(a, saved!![0].image.file) // untouched layer reused byte-for-byte
        val decoded = BitmapFactory.decodeFile(saved[1].image.file.path)
        assertNotNull(decoded)
        assertTrue("untouched layer pixels preserved", decoded.getPixel(10, 10) == green)
        assertEquals(240, Color.red(decoded.getPixel(750, 750)))
        assertEquals(240, Color.green(decoded.getPixel(750, 750)))
        assertEquals(240, Color.blue(decoded.getPixel(750, 750)))
        decoded.recycle()
        engine.adoptSavedLayers(saved)
        engine.markSaved(snap)

        // Detail rendering requests visible tiles in the background, batching each tile row into
        // one decode, and switches progressively from preview to crisp tiles once they arrive.
        val detail = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
        engine.onTilesReady = {
            // Background decode completed; the test below redraws and checks the pixels.
        }
        fun drawDetail() {
            detail.eraseColor(0)
            Canvas(detail).apply {
                engine.drawLayers(this, RectF(0f, 0f, 1024f, 1024f), scale = 1f)
            }
        }
        drawDetail()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (System.nanoTime() < deadline) {
            Thread.sleep(20)
            drawDetail()
            if (detail.getPixel(600, 100) == blue && detail.getPixel(10, 10) == green) break
        }
        assertTrue("detail base pixel from tiles", detail.getPixel(600, 100) == blue)
        assertTrue("detail edited layer pixel from tiles", detail.getPixel(10, 10) == green)
        detail.recycle()
        engine.close()
    }
}
