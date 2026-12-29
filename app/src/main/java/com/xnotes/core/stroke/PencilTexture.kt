package com.xnotes.core.stroke

import android.graphics.Bitmap
import kotlin.math.floor
import kotlin.random.Random

/**
 * The pencil's graphite tooth: one shared, deterministic field of fine grains, soft clumps and a
 * few darker fibres. Both renderers consume the same field:
 * - the infinite canvas samples the alpha field in its fragment shader and thresholds it by
 *   pressure-driven density;
 * - the paged/note renderer uses pre-thresholded, cached repeating tiles (one per density step).
 *
 * Grains are binary (paper or opaque ink), so overlapping path pieces and pressure bands never
 * compound into darker blobs. Thresholds nest, so pressing harder adds grains instead of moving
 * existing ones.
 */
object PencilTexture {

    /** Tile edge, in tex px. Power of two so GL can mipmap it. */
    const val SIZE_PX = 256

    /** Content px one tile spans: fine grains at normal writing widths. */
    const val TILE_CONTENT_PX = 40.0

    /** Quantization steps used for cached density tiles/shaders. */
    const val DENSITY_STEPS = 20

    @Volatile
    private var field: Bitmap? = null

    private val fieldLock = Any()

    private var fieldPixels: FloatArray? = null
    private val tiles = HashMap<Int, Bitmap>()

    /**
     * Per-thread bitmap-shader cache. The shader's local matrix is mutated per fill for stroke
     * phase and paper offset, so sharing one shader across renderer threads would race; each
     * thread gets its own tiny cache, keyed by the quantized density tile.
     */
    private val shaders = ThreadLocal.withInitial { HashMap<Int, android.graphics.BitmapShader>() }

    fun densityKey(density: Double): Int =
        (density.coerceIn(0.0, 1.0) * DENSITY_STEPS).toInt().coerceIn(0, DENSITY_STEPS)

    /** The shared field as a GL-ready bitmap (alpha carries the field, RGB white). */
    fun fieldBitmap(): Bitmap {
        field?.let { return it }
        synchronized(fieldLock) {
            field?.let { return it }
            val px = field()
            val argb = IntArray(px.size)
            for (i in px.indices) {
                argb[i] = ((px[i] * 255.0).toInt().coerceIn(0, 255) shl 24) or 0x00FFFFFF
            }
            val bmp = Bitmap.createBitmap(SIZE_PX, SIZE_PX, Bitmap.Config.ARGB_8888)
            bmp.setPixels(argb, 0, SIZE_PX, 0, 0, SIZE_PX, SIZE_PX)
            field = bmp
            return bmp
        }
    }

    /** White-or-transparent stipple tile for [density], cached by quantized density. */
    fun tileForDensity(density: Double): Bitmap {
        val key = densityKey(density)
        synchronized(fieldLock) {
            tiles[key]?.let { return it }
            val px = stipplePixels(density)
            val bmp = Bitmap.createBitmap(SIZE_PX, SIZE_PX, Bitmap.Config.ARGB_8888)
            bmp.setPixels(px, 0, SIZE_PX, 0, 0, SIZE_PX, SIZE_PX)
            tiles[key] = bmp
            return bmp
        }
    }

    /** Last-wins repeating shader over the cached [tileForDensity] for graphite [density]. */
    fun tileShader(density: Double): android.graphics.BitmapShader {
        val key = densityKey(density)
        val cache = shaders.get()
        cache[key]?.let { return it }
        val sh = android.graphics.BitmapShader(
            tileForDensity(density),
            android.graphics.Shader.TileMode.REPEAT,
            android.graphics.Shader.TileMode.REPEAT,
        )
        cache[key] = sh
        return sh
    }

    /** Raw stipple pixels for [density], row-major white-or-transparent ints. Pure Kotlin. */
    fun stipplePixels(density: Double): IntArray {
        val f = field()
        val d = densityKey(density) / DENSITY_STEPS.toDouble()
        return IntArray(SIZE_PX * SIZE_PX) { i ->
            if (f[i] < d) 0xFFFFFFFF.toInt() else 0x00000000
        }
    }

    /**
     * The raw field in `[0, 1)`, row-major: mostly uniform fine grains over shallow medium clumps,
     * plus sparse fibres pressed darker. Fixed seed, pure Kotlin, unit-testable.
     */
    fun field(): FloatArray {
        fieldPixels?.let { return it }
        synchronized(fieldLock) {
            fieldPixels?.let { return it }
            val n = SIZE_PX
            val rnd = Random(0x5EEDBEEFL)
            val lat = DoubleArray(8 * 8) { rnd.nextDouble() }
            val mid = DoubleArray(64 * 64) { rnd.nextDouble() }
            val out = FloatArray(n * n)
            for (y in 0 until n) {
                for (x in 0 until n) {
                    val bias = vnoise(lat, 8, x / n.toDouble() * 8, y / n.toDouble() * 8)
                    val clump = vnoise(mid, 64, x / n.toDouble() * 64, y / n.toDouble() * 64)
                    out[y * n + x] = (rnd.nextDouble() * 0.68 + bias * 0.12 + clump * 0.20).toFloat()
                }
            }
            repeat(48) {
                var fx = rnd.nextDouble() * n
                var fy = rnd.nextDouble() * n
                val ang = rnd.nextDouble() * Math.PI * 2
                val len = 5 + rnd.nextDouble() * 14
                val dx = Math.cos(ang)
                val dy = Math.sin(ang) * 0.6
                var t = 0.0
                while (t < len) {
                    val ix = (((floor(fx).toInt()) % n) + n) % n
                    val iy = (((floor(fy).toInt()) % n) + n) % n
                    val i = iy * n + ix
                    out[i] = (out[i] * 0.4).toFloat()
                    fx += dx
                    fy += dy
                    t += 1.0
                }
            }
            fieldPixels = out
            return out
        }
    }

    private fun vnoise(lat: DoubleArray, cells: Int, x: Double, y: Double): Double {
        val x0 = floor(x).toInt()
        val y0 = floor(y).toInt()
        val fx = x - x0
        val fy = y - y0
        val sx = fx * fx * (3 - 2 * fx)
        val sy = fy * fy * (3 - 2 * fy)
        fun at(ix: Int, iy: Int): Double {
            val wx = ((ix % cells) + cells) % cells
            val wy = ((iy % cells) + cells) % cells
            return lat[wy * cells + wx]
        }
        val v00 = at(x0, y0)
        val v10 = at(x0 + 1, y0)
        val v01 = at(x0, y0 + 1)
        val v11 = at(x0 + 1, y0 + 1)
        return (v00 * (1 - sx) + v10 * sx) * (1 - sy) + (v01 * (1 - sx) + v11 * sx) * sy
    }

    /** Drop cached bitmaps (GL context loss / memory trim); the field array survives. */
    fun clearBitmaps() {
        synchronized(fieldLock) {
            field = null
            tiles.clear()
        }
    }
}
