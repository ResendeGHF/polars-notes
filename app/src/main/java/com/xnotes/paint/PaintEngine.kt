package com.xnotes.paint

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import com.xnotes.core.model.ImageData
import com.xnotes.core.model.PAINT_BLENDS
import com.xnotes.core.model.PaintItem
import com.xnotes.core.model.PaintLayer
import com.xnotes.core.model.Rgba
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A brush preset: name, group shown in the picker, and how it stamps along a path. */
data class PaintBrush(
    val name: String,
    val set: String,
    val soft: Boolean = false,
    val round: Boolean = false,
    val spacing: Float = 0.14f,
    val pressureSize: Float = 0.35f,
    val pressureOpacity: Float = 0.15f,
    val texture: Float = 0f,
    val flow: Float = 1f,
    /** Dry media rendered as a world-aligned grain stroke: overlaps reinforce the same paper grain. */
    val grainStroke: Boolean = false,
) {
    /** Unique id across sets (some ProCraft sets share display names). */
    val id: String get() = "$set/$name"
}

object PaintBrushes {
    /** ProCraft's set layout with the same brush names, each mapped to our own paint-engine preset. */
    val SETS: List<Pair<String, List<String>>> = ProCraftBrushSets.SETS
    val ALL: List<PaintBrush> by lazy { SETS.flatMap { (set, names) -> names.map { build(set, it) } } }
    val byId: Map<String, PaintBrush> by lazy { ALL.associateBy { it.id } }
    private val byName: Map<String, PaintBrush> by lazy { ALL.groupBy { it.name }.mapValues { it.value.first() } }

    /** Old paint-editor brush names keep working when they were saved in preferences. */
    private val legacyAliases = mapOf(
        "Round Pen" to "Legacy/Round Pen",
        "Ink Pen" to "Legacy/Studio Ink",
        "Soft Round" to "Airbrushing/Soft Airbrush",
        "Marker" to "Legacy/Marker",
        "Airbrush" to "Legacy/Soft Airbrush",
        "Pencil" to "Sketching/HB Pencil",
        "Charcoal" to "Sketching/Charcoal Pencil",
        "Chalk" to "Legacy/Chalk",
        "Flat Brush" to "Legacy/Flat Brush",
        "Dry Brush" to "Legacy/Dry Brush",
        "Splatter" to "Spraypaints/Splatter",
    )

    fun of(key: String?): PaintBrush {
        if (key.isNullOrBlank()) return byId[legacyAliases["Round Pen"]] ?: ALL.first()
        return byId[key] ?: byName[key] ?: legacyAliases[key]?.let { byId[it] } ?: ALL.first()
    }

    fun brushesIn(set: String): List<PaintBrush> {
        val names = SETS.firstOrNull { it.first == set }?.second ?: return emptyList()
        return names.mapNotNull { byId["$set/$it"] }
    }

    fun setOf(brush: PaintBrush): String = brush.set

    // --- heuristic presets (deterministic per set + brush name) ---

    private val drySets = setOf("pencils", "sketching", "charcoals", "pastels")
    private val dryWords = listOf(
        "pencil", "graphite", "charcoal", "chalk", "pastel", "crayon", "conté", "conte", "litho",
        "lead holder", "shading", "vine", "willow", "burnt", "carbon", "6b", "4b", "2b", "hb", "sketch", "dry brush",
    )
    private val softSets = setOf("airbrushing", "spraypaints", "watercolors", "watercolor", "watercolour", "gouache")
    private val softWords = listOf(
        "airbrush", "air brush", "spray", "mist", "nozzle", "water", "wash", "wet", "bleed", "blot",
        "gouache", "smoke", "cloud", "fog", "bokeh", "glow", "flare", "light", "aurora", "nebula",
        "blend", "highlighter", "soft air", "soft round",
    )
    private val markerSets = setOf("markers")
    private val flatSets = setOf("calligraphy", "lettering")
    private val inkSets = setOf("pens", "inks", "inking", "comics")
    private val texturizedSets = setOf(
        "textures", "materials", "grunge", "street art", "vintage", "retro", "abstract",
        "organic", "nature", "earth", "pixel", "industrial", "elements", "effects",
    )

    private fun build(set: String, name: String): PaintBrush {
        val sl = set.lowercase()
        val nl = name.lowercase()
        val hash = set.hashCode() * 31 + name.hashCode()
        fun vary(min: Float, max: Float, shift: Int): Float {
            val u = ((hash ushr shift) and 0xFF) / 255f
            return min + (max - min) * u
        }
        val hasPencil = nl.contains("pencil")
        val hasPen = !hasPencil && (nl.contains("pen") || nl.contains("liner") || nl.contains("ink") ||
            nl.contains("ballpoint") || nl.contains("monoline") || nl.contains("nib"))
        val dry = !hasPen && (sl in drySets || dryWords.any { nl.contains(it) })
        val soft = !dry && !hasPen && (sl in softSets || softWords.any { nl.contains(it) })
        val marker = !dry && !soft && (sl in markerSets || nl.contains("marker"))
        val flat = !dry && !soft && !marker && (sl in flatSets || nl.contains("chisel") || nl.contains("script") || nl.contains("broad") || nl.contains("flat"))
        val ink = !dry && !soft && !marker && !flat && (sl in inkSets || hasPen || nl.contains("gel") || nl.contains("technical"))
        val grainSet = !dry && !soft && !marker && !ink && !flat && (sl in texturizedSets ||
            nl.contains("grunge") || nl.contains("rough") || nl.contains("scratch") || nl.contains("speckle") || nl.contains("grit") || nl.contains("sand"))
        return when {
            dry -> PaintBrush(
                name, set, round = false, spacing = vary(0.16f, 0.30f, 2),
                pressureSize = vary(0.28f, 0.62f, 6), pressureOpacity = vary(0.55f, 0.90f, 10),
                texture = vary(0.62f, 1f, 14), flow = vary(0.62f, 0.90f, 18), grainStroke = true,
            )
            soft -> PaintBrush(
                name, set, soft = true, round = false, spacing = vary(0.14f, 0.24f, 2),
                pressureSize = vary(0.18f, 0.42f, 6), pressureOpacity = vary(0.58f, 0.88f, 10),
                texture = 0f, flow = vary(0.20f, 0.46f, 18), grainStroke = false,
            )
            marker -> PaintBrush(
                name, set, round = false, spacing = vary(0.15f, 0.24f, 2),
                pressureSize = vary(0.20f, 0.38f, 6), pressureOpacity = vary(0.18f, 0.42f, 10),
                texture = vary(0f, 0.12f, 14), flow = vary(0.52f, 0.82f, 18),
            )
            flat -> PaintBrush(
                name, set, round = false, spacing = vary(0.14f, 0.22f, 2),
                pressureSize = vary(0.28f, 0.52f, 6), pressureOpacity = vary(0.25f, 0.55f, 10),
                texture = vary(0.04f, 0.22f, 14), flow = vary(0.68f, 0.94f, 18),
            )
            ink -> PaintBrush(
                name, set, round = true, spacing = vary(0.10f, 0.16f, 2),
                pressureSize = vary(0.48f, 0.82f, 6), pressureOpacity = vary(0.06f, 0.26f, 10),
                texture = 0f, flow = vary(0.90f, 1f, 18),
            )
            grainSet -> PaintBrush(
                name, set, round = false, spacing = vary(0.18f, 0.36f, 2),
                pressureSize = vary(0.25f, 0.56f, 6), pressureOpacity = vary(0.50f, 0.86f, 10),
                texture = vary(0.55f, 1f, 14), flow = vary(0.52f, 0.88f, 18), grainStroke = true,
            )
            else -> PaintBrush(
                name, set, round = false, spacing = vary(0.17f, 0.34f, 2),
                pressureSize = vary(0.28f, 0.58f, 6), pressureOpacity = vary(0.30f, 0.72f, 10),
                texture = vary(0.25f, 0.88f, 14), flow = vary(0.50f, 0.86f, 18),
            )
        }
    }
}

data class PaintLayerInfo(
    val id: Int,
    val name: String,
    val visible: Boolean,
    val opacity: Float,
    val blend: String,
    val alphaLock: Boolean,
    val clipped: Boolean,
    val reference: Boolean = false,
)

enum class PaintStrokeKind { BRUSH, ERASER, SMUDGE }

/** Immutable snapshot of a layer for off-thread PNG encoding. Its tile bitmaps are copy-on-write and safe to read. */
class PaintLayerSnapshot internal constructor(
    internal val id: Int,
    internal val name: String,
    internal val visible: Boolean,
    internal val opacity: Float,
    internal val blend: String,
    internal val alphaLock: Boolean,
    internal val clipped: Boolean,
    internal val reference: Boolean,
    internal val width: Int,
    internal val height: Int,
    internal val baseColor: Int,
    internal val tileSize: Int,
    internal val tilesX: Int,
    internal val tileMap: Map<Int, Bitmap>,
    internal val revision: Long,
    internal val dirty: Boolean,
    /** Source PNG when a lazy layer still has unloaded tiles, else null. */
    internal val sourceFile: File? = null,
    /** True when the tile map already holds every grid cell. */
    internal val fullTiles: Boolean = false,
    /** Sampled preview kept for fast zoomed-out drawing and layer thumbnails. */
    internal val preview: Bitmap? = null,
)

/** Full-state snapshot of a painting for saving. */
class PaintSnapshot internal constructor(internal val layers: List<PaintLayerSnapshot>, internal val revision: Long)

/**
 * Tiled, pure-Kotlin paint engine. Every layer stores 512px ARGB tiles sparsely allocated on first
 * edit, plus an optional uniform [baseColor] for untouched areas (so a white background or a blank
 * transparent layer costs no bitmap). Edits copy-on-write the touched tiles: the previous tile is
 * kept in the undo command and swapped back on undo/redo in O(touched tiles), never copying a
 * whole layer. Brush strokes are native Canvas draws into only the tiles they intersect.
 */
class PaintEngine private constructor(val width: Int, val height: Int) {
    companion object {
        const val TILE = 512
        private const val MAX_HISTORY_BYTES = 96L * 1024 * 1024
        private const val STAMP_VARIANTS = 4

        /** At or above this canvas-to-screen scale drawing switches to exact tiles when possible. */
        private const val DETAIL_SCALE = 0.75f

        /** Fast first-pass previews are capped here and refined in the background when worthwhile. */
        private const val FAST_PREVIEW_CAP = 1024
        private const val MAX_PREVIEW_CAP = 2048
        private const val PREVIEW_BUDGET_BYTES = 64L * 1024 * 1024

        /** Avoid requesting a huge, unbounded tile grid while a low-resolution preview is still shown. */
        private const val MAX_TILE_REQUESTS_PER_FRAME = 16

        /** Idle background region decoders kept for reuse across tile jobs. */
        private const val MAX_BG_DECODERS = 4

        /** Once a preview is magnified past this factor, refine the visible region with tiles. */
        private const val TILE_DETAIL_RATIO = 1.1f

        /**
         * Decode layer metadata and small sampled previews only: the full-resolution tiles are
         * loaded lazily as the user zooms in or edits, so a multi-layer 8K painting opens without
         * decoding every tile up front. [onProgress] reports completed layers for the loading UI.
         */
        fun open(
            item: PaintItem,
            imageDir: File,
            onProgress: ((done: Int, total: Int) -> Unit)? = null,
        ): PaintEngine? {
            if (item.width !in 1..PaintItem.MAX_SIDE || item.height !in 1..PaintItem.MAX_SIDE) return null
            val engine = PaintEngine(item.width, item.height)
            val source = item.layers.take(PaintItem.MAX_LAYERS)
            if (source.isEmpty()) return null
            val total = source.size
            // 1x1 solid placeholders and foreign-size layers never get sampled previews, so they
            // should not consume the preview memory budget for the real full-size artwork layers.
            val previewLayerCount = source.count {
                it.image.width == engine.width && it.image.height == engine.height
            }
            val cap = previewCap(previewLayerCount)
            // Open with a bounded first pass so the editor appears sooner on large/high-layer
            // paintings; the highest-value previews are upgraded to [cap] off the main thread.
            val initialCap = minOf(cap, FAST_PREVIEW_CAP)
            val previewJobs = ArrayList<Pair<PLayer, File>>()
            val previewFutures = ArrayList<java.util.concurrent.Future<Bitmap?>>()
            val pool = if (total > 1) {
                Executors.newFixedThreadPool(minOf(4, total)) { r -> Thread(r, "xnotes-paint-preview").apply { isDaemon = true } }
            } else null
            try {
                for (layer in source) {
                    val file = layer.image.file
                    val w = layer.image.width
                    val h = layer.image.height
                    if (w <= 0 || h <= 0 || w > PaintItem.MAX_SIDE * 2 || h > PaintItem.MAX_SIDE * 2) {
                        pool?.shutdownNow()
                        return engine.failOpen()
                    }
                    val runtime = PLayer(
                        layer.id, layer.name, layer.visible, layer.opacity.toFloat().coerceIn(0f, 1f),
                        if (layer.blend in PAINT_BLENDS) layer.blend else "normal",
                        layer.alphaLock, layer.clipped, 0,
                        reference = layer.reference,
                    )
                    if (w == 1 && h == 1) {
                        val one = BitmapFactory.decodeFile(file.path)
                            ?: run { pool?.shutdownNow(); return engine.failOpen(previewJobs, previewFutures) }
                        runtime.baseColor = one.getPixel(0, 0)
                        one.recycle()
                        runtime.materialized = true
                        engine.layers.add(runtime)
                        onProgress?.invoke(engine.layers.size, total)
                    } else if (w == engine.width && h == engine.height) {
                        runtime.sourceFile = file
                        runtime.sourceWidth = w
                        runtime.sourceHeight = h
                        runtime.sourceGen = engine.nextSourceGen++
                        engine.layers.add(runtime)
                        previewJobs.add(runtime to file)
                        val future = if (pool != null) {
                            pool.submit(Callable { decodePreviewFile(file, w, h, initialCap) })
                        } else {
                            java.util.concurrent.FutureTask { decodePreviewFile(file, w, h, initialCap) }.also { it.run() }
                        }
                        previewFutures.add(future)
                    } else {
                        // Foreign/stale layer size: scale it into the canvas once as before.
                        if (!engine.loadForeignLayer(runtime, layer, w, h)) {
                            pool?.shutdownNow()
                            return engine.failOpen(previewJobs, previewFutures)
                        }
                        runtime.materialized = true
                        engine.layers.add(runtime)
                        onProgress?.invoke(engine.layers.size, total)
                    }
                }
                pool?.shutdown()
                var done = engine.layers.size - previewJobs.size
                for (i in previewJobs.indices) {
                    val runtime = previewJobs[i].first
                    val bmp = runCatching { previewFutures[i].get() }.getOrNull()
                    if (bmp == null) {
                        pool?.shutdownNow()
                        return engine.failOpen(previewJobs, previewFutures)
                    }
                    runtime.preview = bmp
                    done++
                    onProgress?.invoke(done, total)
                }
                if (engine.layers.isEmpty()) return null
                engine.activeId = engine.layers.last().id
                engine.markClean()
                if (cap > initialCap) {
                    // Upgrade top/active layers first so the artwork being edited sharpens soonest.
                    for ((runtime, file) in previewJobs.asReversed()) {
                        engine.schedulePreviewRefinement(runtime, file, engine.width, engine.height, cap)
                    }
                }
                return engine
            } catch (t: Throwable) {
                pool?.shutdownNow()
                engine.abortOpen()
                throw t
            }
        }

        /**
         * Spend a fixed preview memory budget across layers instead of dropping abruptly from
         * 1024 to 512 after a handful of layers: 1-4 layers get 2048px, up to 16 get 1024px,
         * and very deep stacks stay at 512px.
         */
        internal fun previewCap(layerCount: Int): Int {
            val count = layerCount.coerceAtLeast(1)
            var cap = MAX_PREVIEW_CAP
            while (cap > 512 && count.toLong() * cap * cap * 4L > PREVIEW_BUDGET_BYTES) cap /= 2
            return cap
        }

        private fun decodePreviewFile(file: File, w: Int, h: Int, cap: Int): Bitmap? {
            var sample = 1
            val longest = max(w, h)
            while (longest / sample > cap) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = true // previews are patched in place after edits
                inScaled = false
            }
            val bmp = runCatching { BitmapFactory.decodeFile(file.path, opts) }.getOrNull() ?: return null
            if (bmp.isMutable) return bmp
            val copy = runCatching { bmp.copy(Bitmap.Config.ARGB_8888, true) }.getOrNull()
            bmp.recycle()
            return copy
        }

        /** Stamp a small PNG for a new layer; 1x1 placeholders keep blank creations instant and tiny. */
        fun solidPng(color: Int): ByteArray {
            val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            bmp.setPixel(0, 0, color)
            val out = java.io.ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            bmp.recycle()
            return out.toByteArray()
        }
    }

    private class PLayer(
        val id: Int,
        var name: String,
        var visible: Boolean,
        var opacity: Float,
        var blend: String,
        var alphaLock: Boolean,
        var clipped: Boolean,
        var baseColor: Int,
        var revision: Long = 0L,
        var savedRevision: Long = 0L,
        var reference: Boolean = false,
    ) {
        val tiles = HashMap<Int, Bitmap>()
        var sourceFile: File? = null
        var sourceWidth: Int = 0
        var sourceHeight: Int = 0
        var sourceGen: Int = 0
        var preview: Bitmap? = null
        var previewStale: Boolean = false
        val previewRemoved = HashSet<Int>()
        /** True while [preview] was the bitmap actually drawn on the last frame. */
        var previewOnScreen: Boolean = false
        /** Dirty rect deferred while no frame is displaying [preview], patched in one burst later. */
        var previewPending: Boolean = false
        var previewPendingL: Int = 0
        var previewPendingT: Int = 0
        var previewPendingR: Int = 0
        var previewPendingB: Int = 0
        var materialized: Boolean = false

        fun addPreviewPending(l: Int, t: Int, r: Int, b: Int) {
            if (!previewPending) {
                previewPending = true
                previewPendingL = l; previewPendingT = t
                previewPendingR = r; previewPendingB = b
            } else {
                if (l < previewPendingL) previewPendingL = l
                if (t < previewPendingT) previewPendingT = t
                if (r > previewPendingR) previewPendingR = r
                if (b > previewPendingB) previewPendingB = b
            }
        }
        fun clearPreviewPending() {
            previewPending = false
        }
        var decoder: BitmapRegionDecoder? = null
        var decoderFile: File? = null
        val decoderLock = Any()
    }

    private class Meta(val name: String, val visible: Boolean, val opacity: Float, val blend: String, val alphaLock: Boolean, val clipped: Boolean)

    private val layers = ArrayList<PLayer>()
    private val tilesX = (width + TILE - 1) / TILE
    private val tilesY = (height + TILE - 1) / TILE
    private val previewPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val fullCanvasRect = RectF(0f, 0f, width.toFloat(), height.toFloat())
    private val previewDirtyRect = RectF()
    private val previewSrcRect = Rect()
    private val previewTileDstRect = RectF()
    private var previewCanvasBitmap: Bitmap? = null
    private var previewCanvas: Canvas? = null
    private val tileDetailIds = HashSet<Int>()
    private val tileRequestBudget = IntArray(1)
    private val tileExecutor = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "xnotes-paint-tiles").apply { isDaemon = true }
    }
    private val previewExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "xnotes-paint-preview-hi").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
        }
    }
    private val pendingDecodes = HashSet<Long>()
    /** Idle background region decoders, reused across tile jobs to avoid reopening the PNG header each frame. */
    private val bgDecoderLock = Any()
    private val bgDecoders = java.util.ArrayDeque<Pair<File, BitmapRegionDecoder>>()
    private var nextSourceGen = 1
    @Volatile private var closed = false

    /** Called off the main thread after background tiles arrive; the view should invalidate. */
    var onTilesReady: (() -> Unit)? = null
    var activeId: Int = 0
        private set
    var revision: Long = 1L
        private set
    private var savedRevision: Long = 0L

    /** Called after any committed or live pixel change; coordinates are canvas pixels (half-open). */
    var onDirty: ((Int, Int, Int, Int, Boolean) -> Unit)? = null
    /** Called when the layer stack, undo state, or saved state changes. */
    var onChange: (() -> Unit)? = null

    // --- reusable draw scratch (engine state is main-thread except explicit snapshot/encode) ---
    // Never cache tile bitmaps in a map: old COW tiles move through undo history and must be
    // collectable as soon as history drops them. A short-lived Canvas per touched tile is cheap.
    private fun previewCanvas(pv: Bitmap): Canvas {
        val existing = previewCanvas
        if (previewCanvasBitmap === pv && existing != null) return existing
        val canvas = Canvas(pv)
        previewCanvasBitmap = pv
        previewCanvas = canvas
        return canvas
    }

    private val linePaintScratch = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stampPaintScratch = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val stampDst = RectF()
    private val layerPaintScratch = Paint(Paint.FILTER_BITMAP_FLAG)
    private val layerBasePaintScratch = Paint(Paint.FILTER_BITMAP_FLAG)
    private val layerRawPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val clipOuterPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val clipMaskPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val clipMaskBasePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val xferDstOut by lazy { PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private val xferDstIn by lazy { PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val xferSrcAtop by lazy { PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }
    private val blendXferCache = HashMap<String, PorterDuffXfermode>()

    private var pendingDirty: RectF? = null

    private fun markDirty(l: Int, t: Int, r: Int, b: Int) {
        val acc = pendingDirty
        if (acc == null) pendingDirty = RectF(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat())
        else {
            if (l < acc.left) acc.left = l.toFloat()
            if (t < acc.top) acc.top = t.toFloat()
            if (r > acc.right) acc.right = r.toFloat()
            if (b > acc.bottom) acc.bottom = b.toFloat()
        }
    }

    private fun flushDirty() {
        val d = pendingDirty ?: return
        pendingDirty = null
        val layer = if (strokeActive) layerById(strokeLayerId) ?: active() else active()
        val l = d.left.toInt(); val t = d.top.toInt(); val r = d.right.toInt(); val b = d.bottom.toInt()
        val pv = layer?.preview
        if (layer != null && pv != null && !pv.isRecycled) {
            if (layer.previewOnScreen) {
                // The preview is what the screen is drawing right now, so it must follow the nib.
                patchPreviewRect(layer, l, t, r, b)
                if (layer.previewRemoved.isEmpty()) layer.previewStale = false
            } else {
                // Zoomed in, the canvas reads the live tiles directly. Mutating the large sampled
                // preview on every stylus sample only churns HWUI's texture cache and doubles the
                // per-sample bitmap work; remember the rect and repair it in one batch when needed.
                layer.addPreviewPending(l, t, r, b)
            }
        }
        onDirty?.invoke(l, t, r, b, false)
    }

    // --- undo/redo ---
    private class Swap(val layerId: Int, val key: Int, var bitmap: Bitmap?)
    private class BaseChange(val layerId: Int, val before: Int, val after: Int)
    private inner class PixelCmd(val swaps: List<Swap>, val bases: List<BaseChange>) : Cmd {
        override val bytes: Long get() = swaps.size * (TILE.toLong() * TILE * 4L)
        private fun swap() {
            for (s in swaps) {
                val layer = layerById(s.layerId) ?: continue
                val current = layer.tiles[s.key]
                val next = s.bitmap
                if (next == null) {
                    layer.tiles.remove(s.key)
                    layer.previewRemoved.add(s.key)
                } else {
                    layer.tiles[s.key] = next
                    layer.previewRemoved.remove(s.key)
                }
                layer.previewStale = true
                s.bitmap = current
            }
        }
        override fun undo() {
            swap()
            for (b in bases) layerById(b.layerId)?.baseColor = b.before
        }
        override fun redo() {
            swap()
            for (b in bases) layerById(b.layerId)?.baseColor = b.after
        }
        override fun pixelLayers(out: MutableSet<Int>) {
            for (s in swaps) out.add(s.layerId)
            for (b in bases) out.add(b.layerId)
        }
    }
    private inner class InsertLayerCmd(val layer: PLayer, val index: Int) : Cmd {
        override val bytes: Long get() = layerMemory(layer)
        override fun undo() {
            layers.remove(layer)
            if (activeId == layer.id) activeId = layers.getOrNull(index.coerceAtMost(layers.lastIndex))?.id ?: layers.lastOrNull()?.id ?: 0
        }
        override fun redo() { layers.add(index.coerceIn(0, layers.size), layer) }
    }
    private inner class DeleteLayerCmd(val layer: PLayer, val index: Int) : Cmd {
        override val bytes: Long get() = layerMemory(layer)
        override fun undo() { layers.add(index.coerceIn(0, layers.size), layer) }
        override fun redo() { layers.remove(layer) }
    }
    /**
     * Clear a whole layer in O(1) bitmap work: keep the old tile map/source/preview by reference
     * for undo and install an empty sparse state for redo/save. No full-canvas materialization or
     * per-tile transparent allocations are needed.
     */
    private inner class ClearLayerCmd(layer: PLayer) : Cmd {
        val layerId = layer.id
        private val oldTiles = HashMap(layer.tiles)
        private val oldBase = layer.baseColor
        val oldSourceFile: File? = layer.sourceFile
        private val oldSourceWidth = layer.sourceWidth
        private val oldSourceHeight = layer.sourceHeight
        private val oldMaterialized = layer.materialized
        private val oldPreview = layer.preview
        private val oldPreviewStale = layer.previewStale || layer.previewPending
        private val oldPreviewRemoved = HashSet(layer.previewRemoved)

        override val bytes: Long
            get() = oldTiles.size * (TILE.toLong() * TILE * 4L) +
                (oldPreview?.takeIf { !it.isRecycled }?.byteCount?.toLong() ?: 0L)

        private fun clear(layer: PLayer) {
            closeDecoder(layer)
            layer.tiles.clear()
            layer.baseColor = 0
            layer.sourceFile = null
            layer.sourceWidth = 0
            layer.sourceHeight = 0
            layer.sourceGen = nextSourceGen++
            layer.materialized = true
            layer.preview = null
            layer.previewStale = false
            layer.previewRemoved.clear()
            layer.clearPreviewPending()
            layer.previewOnScreen = false
        }

        override fun undo() {
            val layer = layerById(layerId) ?: return
            closeDecoder(layer)
            layer.tiles.clear()
            layer.tiles.putAll(oldTiles)
            layer.baseColor = oldBase
            layer.sourceFile = oldSourceFile
            layer.sourceWidth = oldSourceWidth
            layer.sourceHeight = oldSourceHeight
            layer.sourceGen = nextSourceGen++
            layer.materialized = oldMaterialized
            layer.preview = oldPreview
            layer.previewStale = oldPreviewStale
            layer.previewRemoved.clear()
            layer.previewRemoved.addAll(oldPreviewRemoved)
            layer.clearPreviewPending()
        }

        override fun redo() {
            layerById(layerId)?.let(::clear)
        }

        override fun pixelLayers(out: MutableSet<Int>) {
            out.add(layerId)
        }
    }
    /**
     * Swap a layer's whole pixel state (tiles, flat colour, lazy source and preview) for an
     * operation like crop that both rebuilds a sparse tile set and drops the old source PNG.
     */
    private inner class ReplaceLayerStateCmd(
        val layerId: Int,
        val beforeTiles: HashMap<Int, Bitmap>,
        val beforeBase: Int,
        val beforeSourceFile: File?,
        val beforeSourceWidth: Int,
        val beforeSourceHeight: Int,
        val beforeMaterialized: Boolean,
        val beforePreview: Bitmap?,
        val beforePreviewStale: Boolean,
        val beforePreviewRemoved: HashSet<Int>,
        val afterTiles: HashMap<Int, Bitmap>,
        val afterBase: Int,
        val afterSourceFile: File?,
        val afterSourceWidth: Int,
        val afterSourceHeight: Int,
        val afterMaterialized: Boolean,
        val afterPreview: Bitmap?,
        val afterPreviewStale: Boolean,
        val afterPreviewRemoved: HashSet<Int>,
    ) : Cmd {
        override val bytes: Long
            get() = beforeTiles.size * (TILE.toLong() * TILE * 4L) +
                (beforePreview?.takeIf { !it.isRecycled }?.byteCount?.toLong() ?: 0L)

        private fun apply(
            tiles: HashMap<Int, Bitmap>,
            base: Int,
            sourceFile: File?,
            sourceWidth: Int,
            sourceHeight: Int,
            materialized: Boolean,
            preview: Bitmap?,
            previewStale: Boolean,
            previewRemoved: HashSet<Int>,
        ) {
            val layer = layerById(layerId) ?: return
            closeDecoder(layer)
            layer.tiles.clear()
            layer.tiles.putAll(tiles)
            layer.baseColor = base
            layer.sourceFile = sourceFile
            layer.sourceWidth = sourceWidth
            layer.sourceHeight = sourceHeight
            layer.materialized = materialized
            layer.sourceGen = nextSourceGen++
            layer.preview = preview
            layer.previewStale = previewStale
            layer.previewRemoved.clear()
            layer.previewRemoved.addAll(previewRemoved)
            layer.clearPreviewPending()
        }

        override fun undo() {
            apply(
                beforeTiles, beforeBase, beforeSourceFile, beforeSourceWidth, beforeSourceHeight,
                beforeMaterialized, beforePreview, beforePreviewStale, beforePreviewRemoved,
            )
        }

        override fun redo() {
            apply(
                afterTiles, afterBase, afterSourceFile, afterSourceWidth, afterSourceHeight,
                afterMaterialized, afterPreview, afterPreviewStale, afterPreviewRemoved,
            )
        }

        override fun pixelLayers(out: MutableSet<Int>) {
            out.add(layerId)
        }
    }
    private inner class ReorderLayerCmd(val layerId: Int, val from: Int, val to: Int) : Cmd {
        override val bytes: Long get() = 64L
        private fun move(a: Int, b: Int) {
            val layer = layers.removeAt(a)
            layers.add(b.coerceIn(0, layers.size), layer)
        }
        override fun undo() = move(to, from)
        override fun redo() = move(from, to)
    }
    private inner class MetaCmd(val layerId: Int, val before: Meta, val after: Meta) : Cmd {
        override val bytes: Long get() = 256L
        private fun set(m: Meta) {
            val layer = layerById(layerId) ?: return
            layer.name = m.name
            layer.visible = m.visible
            layer.opacity = m.opacity
            layer.blend = m.blend
            layer.alphaLock = m.alphaLock
            layer.clipped = m.clipped
        }
        override fun undo() = set(before)
        override fun redo() = set(after)
    }
    private interface Cmd {
        val bytes: Long
        fun undo()
        fun redo()
        /** Layers whose pixels this command restores/changes, so their cached PNG must be refreshed. */
        fun pixelLayers(out: MutableSet<Int>) {}
    }
    private inner class CompositeCmd(val commands: List<Cmd>) : Cmd {
        override val bytes: Long get() = commands.sumOf { it.bytes }
        override fun undo() { for (c in commands.asReversed()) c.undo() }
        override fun redo() { for (c in commands) c.redo() }
        override fun pixelLayers(out: MutableSet<Int>) { for (c in commands) c.pixelLayers(out) }
    }

    private val undoStack = ArrayList<Cmd>()
    private val redoStack = ArrayList<Cmd>()
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    private fun push(cmd: Cmd) {
        undoStack.add(cmd)
        redoStack.clear()
        trimHistory()
        revision++
        onChange?.invoke()
    }

    private fun trimHistory() {
        var total = undoStack.sumOf { it.bytes }
        while (undoStack.size > 1 && total > MAX_HISTORY_BYTES) {
            total -= undoStack.removeAt(0).bytes
        }
    }

    @Synchronized
    fun undo(): Boolean {
        val cmd = undoStack.removeLastOrNull() ?: return false
        cmd.undo()
        redoStack.add(cmd)
        bumpTouchedRevisions(cmd)
        revision++
        onDirty?.invoke(0, 0, width, height, true)
        onChange?.invoke()
        return true
    }

    @Synchronized
    fun redo(): Boolean {
        val cmd = redoStack.removeLastOrNull() ?: return false
        cmd.redo()
        undoStack.add(cmd)
        bumpTouchedRevisions(cmd)
        revision++
        onDirty?.invoke(0, 0, width, height, true)
        onChange?.invoke()
        return true
    }

    private fun bumpTouchedRevisions(cmd: Cmd) {
        val touched = HashSet<Int>()
        cmd.pixelLayers(touched)
        if (touched.isEmpty()) return
        for (l in layers) if (l.id in touched) l.revision++
    }

    /** Source files (live or in undo/redo layers) whose temp files must survive a save cleanup. */
    @Synchronized
    fun retainedSourceFiles(): Set<File> {
        val out = HashSet<File>()
        for (l in layers) l.sourceFile?.let { out.add(it) }
        fun walk(cmd: Cmd) {
            when (cmd) {
                is InsertLayerCmd -> cmd.layer.sourceFile?.let { out.add(it) }
                is DeleteLayerCmd -> cmd.layer.sourceFile?.let { out.add(it) }
                is ClearLayerCmd -> cmd.oldSourceFile?.let { out.add(it) }
                is ReplaceLayerStateCmd -> {
                    cmd.beforeSourceFile?.let { out.add(it) }
                    cmd.afterSourceFile?.let { out.add(it) }
                }
                is CompositeCmd -> for (c in cmd.commands) walk(c)
                else -> Unit
            }
        }
        for (c in undoStack) walk(c)
        for (c in redoStack) walk(c)
        return out
    }

    // --- layer loading ---
    private fun failOpen(): PaintEngine? {
        abortOpen()
        return null
    }

    private fun failOpen(
        _jobs: List<Pair<PLayer, File>>,
        futures: List<java.util.concurrent.Future<Bitmap?>>,
    ): PaintEngine? {
        for (f in futures) {
            runCatching { if (f.isDone) f.get()?.recycle() }
            runCatching { f.cancel(true) }
        }
        abortOpen()
        return null
    }

    private fun abortOpen() {
        for (l in layers) {
            l.preview?.let { if (!it.isRecycled) runCatching { it.recycle() } }
            l.preview = null
            closeDecoder(l)
            for (t in l.tiles.values) runCatching { if (!t.isRecycled) t.recycle() }
            l.tiles.clear()
        }
        layers.clear()
    }

    /** Foreign/stale layer size: scale it into the canvas once (rare legacy path). */
    private fun loadForeignLayer(runtime: PLayer, layer: PaintLayer, w: Int, h: Int): Boolean {
        val src = runCatching {
            BitmapFactory.decodeFile(layer.image.file.path, BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inSampleSize = sampleFor(max(w, h), max(width, height))
            })
        }.getOrNull() ?: return false
        val full = try { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) } catch (_: Throwable) { src.recycle(); return false }
        Canvas(full).apply {
            drawBitmap(src, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        src.recycle()
        for (ty in 0 until tilesY) for (tx in 0 until tilesX) {
            val left = tx * TILE; val top = ty * TILE
            val rw = min(TILE, width - left); val rh = min(TILE, height - top)
            val tile = runCatching { Bitmap.createBitmap(full, left, top, rw, rh) }.getOrNull()
            if (tile != null) runtime.tiles[ty * tilesX + tx] = tile
        }
        full.recycle()
        return runtime.tiles.isNotEmpty()
    }

    private fun sampleFor(srcMin: Int, dstMin: Int): Int {
        var s = 1
        while (srcMin / (s * 2) >= max(1, dstMin / 2)) s *= 2
        return s
    }

    private fun closeDecoder(layer: PLayer) {
        val oldFile = layer.decoderFile ?: layer.sourceFile
        synchronized(layer.decoderLock) {
            runCatching { layer.decoder?.recycle() }
            layer.decoder = null
            layer.decoderFile = null
        }
        discardBgDecoders(oldFile)
    }

    private fun openRegionDecoder(file: File): BitmapRegionDecoder? =
        runCatching { BitmapRegionDecoder.newInstance(file.path, false) }.getOrNull()

    private fun acquireBgDecoder(file: File): BitmapRegionDecoder? {
        synchronized(bgDecoderLock) {
            val it = bgDecoders.iterator()
            while (it.hasNext()) {
                val (f, d) = it.next()
                if (f == file) {
                    it.remove()
                    return d
                }
            }
        }
        return openRegionDecoder(file)
    }

    private fun releaseBgDecoder(file: File, decoder: BitmapRegionDecoder?) {
        if (decoder == null) return
        var kept = false
        synchronized(bgDecoderLock) {
            if (!closed && bgDecoders.size < MAX_BG_DECODERS && file.isFile) {
                bgDecoders.addLast(file to decoder)
                kept = true
            }
        }
        if (!kept) runCatching { decoder.recycle() }
    }

    private fun discardBgDecoders(file: File?) {
        if (file == null) return
        var drop: ArrayList<BitmapRegionDecoder>? = null
        synchronized(bgDecoderLock) {
            val it = bgDecoders.iterator()
            while (it.hasNext()) {
                val (f, d) = it.next()
                if (f == file) {
                    it.remove()
                    (drop ?: ArrayList<BitmapRegionDecoder>().also { drop = it }).add(d)
                }
            }
        }
        drop?.forEach { runCatching { it.recycle() } }
    }

    private fun decodeFullRegion(file: File, rect: Rect): Bitmap? {
        val full = runCatching {
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            })
        }.getOrNull() ?: return null
        return try {
            val rw = rect.width()
            val rh = rect.height()
            if (rw <= 0 || rh <= 0) return null
            val tile = runCatching { Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888) }.getOrNull()
            if (tile != null) {
                Canvas(tile).drawBitmap(full, -rect.left.toFloat(), -rect.top.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            tile
        } finally {
            full.recycle()
        }
    }

    private fun decodeWithRegion(
        file: File,
        rect: Rect,
        decoder: BitmapRegionDecoder?,
    ): Bitmap? {
        if (decoder != null) {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            val bmp = runCatching { decoder.decodeRegion(rect, opts) }.getOrNull()
            if (bmp != null) return bmp
        }
        return decodeFullRegion(file, rect)
    }

    /** Decode a rectangle synchronously using the layer's reusable decoder; falls back if needed. */
    private fun decodeRegion(layer: PLayer, rect: Rect, file: File): Bitmap? {
        synchronized(layer.decoderLock) {
            if (layer.decoder == null || layer.decoderFile != file) {
                runCatching { layer.decoder?.recycle() }
                layer.decoder = null
                layer.decoderFile = null
                val d = openRegionDecoder(file)
                if (d != null) {
                    layer.decoder = d
                    layer.decoderFile = file
                }
            }
            val d = layer.decoder
            if (d != null) {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inScaled = false
                }
                val bmp = runCatching { d.decodeRegion(rect, opts) }.getOrNull()
                if (bmp != null) return bmp
            }
        }
        // Some unusual PNGs/encodings refuse region decode; decode once and cut the region out.
        return decodeFullRegion(file, rect)
    }

    /** Decode one 512px tile straight from its source PNG. */
    private fun decodeTile(layer: PLayer, tx: Int, ty: Int, file: File): Bitmap? {
        val left = tx * TILE
        val top = ty * TILE
        val rw = min(TILE, width - left)
        val rh = min(TILE, height - top)
        if (rw <= 0 || rh <= 0) return null
        return decodeRegion(layer, Rect(left, top, left + rw, top + rh), file)
    }

    /**
     * Decode a contiguous horizontal run of tiles with one region decode, then slice the resulting
     * strip. PNG region decoders still walk each row's stream; asking for one 512px-high strip
     * instead of several independent tile regions avoids repeating that work per tile. Background
     * callers pass their own decoder so slow row decodes never block a synchronous pen edit.
     */
    private fun decodeTileRun(
        layer: PLayer,
        tx0: Int,
        tx1: Int,
        ty: Int,
        file: File,
        decoder: BitmapRegionDecoder? = null,
    ): List<Pair<Int, Bitmap>> {
        val left = tx0 * TILE
        val top = ty * TILE
        val right = min((tx1 + 1) * TILE, width)
        val bottom = min(top + TILE, height)
        if (right <= left || bottom <= top) return emptyList()
        val owned = if (decoder == null) openRegionDecoder(file) else null
        val d = decoder ?: owned
        try {
            val region = decodeWithRegion(file, Rect(left, top, right, bottom), d) ?: return emptyList()
            if (tx0 == tx1) return listOf((ty * tilesX + tx0) to region)
            val out = ArrayList<Pair<Int, Bitmap>>(tx1 - tx0 + 1)
            try {
                if (region.width == right - left && region.height == bottom - top) {
                    for (tx in tx0..tx1) {
                        val tileLeft = tx * TILE
                        val rw = min(TILE, width - tileLeft)
                        val tile = runCatching {
                            Bitmap.createBitmap(region, tileLeft - left, 0, rw, region.height)
                        }.getOrNull()
                        if (tile != null) out.add((ty * tilesX + tx) to tile)
                    }
                }
            } finally {
                runCatching { region.recycle() }
            }
            if (out.size < tx1 - tx0 + 1) {
                val have = out.mapTo(HashSet()) { it.first }
                for (tx in tx0..tx1) {
                    val key = ty * tilesX + tx
                    if (key in have) continue
                    decodeTile(layer, tx, ty, file)?.let { out.add(key to it) }
                }
            }
            return out
        } finally {
            runCatching { owned?.recycle() }
        }
    }

    /**
     * Decode a rectangular band of adjacent requested tile rows in one region decode, so a PNG's
     * top-down stream is walked once for the whole band instead of once per 512px row strip.
     */
    private fun decodeTileBand(
        layer: PLayer,
        tx0: Int,
        tx1: Int,
        ty0: Int,
        ty1: Int,
        file: File,
        decoder: BitmapRegionDecoder?,
    ): List<Pair<Int, Bitmap>> {
        if (ty0 == ty1) return decodeTileRun(layer, tx0, tx1, ty0, file, decoder)
        val left = tx0 * TILE
        val top = ty0 * TILE
        val right = min((tx1 + 1) * TILE, width)
        val bottom = min((ty1 + 1) * TILE, height)
        if (right <= left || bottom <= top) return emptyList()
        val expected = (tx1 - tx0 + 1) * (ty1 - ty0 + 1)
        val region = decodeWithRegion(file, Rect(left, top, right, bottom), decoder) ?: return emptyList()
        val out = ArrayList<Pair<Int, Bitmap>>(expected)
        try {
            if (region.width == right - left && region.height == bottom - top) {
                for (ty in ty0..ty1) {
                    val tileTop = ty * TILE
                    val rh = min(TILE, height - tileTop)
                    for (tx in tx0..tx1) {
                        val tileLeft = tx * TILE
                        val rw = min(TILE, width - tileLeft)
                        val tile = runCatching {
                            Bitmap.createBitmap(region, tileLeft - left, tileTop - top, rw, rh)
                        }.getOrNull()
                        if (tile != null) out.add((ty * tilesX + tx) to tile)
                    }
                }
            }
        } finally {
            runCatching { region.recycle() }
        }
        if (out.size < expected) {
            val have = out.mapTo(HashSet()) { it.first }
            for (ty in ty0..ty1) for (tx in tx0..tx1) {
                val key = ty * tilesX + tx
                if (key in have) continue
                decodeTile(layer, tx, ty, file)?.let { out.add(key to it) }
            }
        }
        return out
    }

    /** Load a tile into the layer's map now (used by edits, picking and preview repairs). */
    @Synchronized
    private fun loadTileNow(layer: PLayer, tx: Int, ty: Int): Bitmap? {
        val key = ty * tilesX + tx
        layer.tiles[key]?.let { return it }
        val file = layer.sourceFile ?: return null
        val bmp = decodeTile(layer, tx, ty, file) ?: return null
        layer.tiles[key] = bmp
        return bmp
    }

    /**
     * Schedule background decodes for the visible tile range, batching each row of requested
     * tiles into one region decode. [budget] lets the caller throttle fresh work per frame and
     * prioritise the active layer so interaction stays responsive.
     */
    private fun requestTiles(
        layer: PLayer,
        tx0: Int,
        tx1: Int,
        ty0: Int,
        ty1: Int,
        budget: IntArray? = null,
    ) {
        val file = layer.sourceFile ?: return
        if (layer.materialized || closed) return
        val gen = layer.sourceGen
        val requested = ArrayList<Int>()
        synchronized(this) {
            outer@ for (ty in ty0..ty1) {
                for (tx in tx0..tx1) {
                    if (budget != null && budget[0] <= 0) break@outer
                    val key = ty * tilesX + tx
                    if (layer.tiles[key] != null) continue
                    val tok = token(layer.id, gen, key)
                    if (pendingDecodes.add(tok)) {
                        requested.add(key)
                        if (budget != null) budget[0]--
                    }
                }
            }
        }
        if (requested.isEmpty()) return
        // requested is sorted row-major, so adjacent missing tiles coalesce into one decode strip.
        val runs = ArrayList<IntArray>()
        var i = 0
        while (i < requested.size) {
            val key = requested[i]
            val ty = key / tilesX
            val txStart = key % tilesX
            var txEnd = txStart
            i++
            while (i < requested.size) {
                val next = requested[i]
                if (next / tilesX != ty || next % tilesX != txEnd + 1) break
                txEnd = next % tilesX
                i++
            }
            runs.add(intArrayOf(ty, txStart, txEnd))
        }
        // Merge adjacent rows with the same tile span into one band decode so a multi-row load
        // walks the PNG stream once instead of once per row.
        val bands = ArrayList<IntArray>()
        for (run in runs) {
            val last = bands.lastOrNull()
            if (last != null && last[2] == run[1] && last[3] == run[2] && last[1] + 1 == run[0]) {
                last[1] = run[0]
            } else {
                bands.add(intArrayOf(run[0], run[0], run[1], run[2]))
            }
        }
        val tokens = requested.map { token(layer.id, gen, it) }
        try {
            tileExecutor.execute {
                val decoded = ArrayList<Pair<Int, Bitmap>>()
                var delivered = false
                var decoder: BitmapRegionDecoder? = null
                try {
                    decoder = acquireBgDecoder(file)
                    for (band in bands) {
                        if (closed) break
                        decoded.addAll(
                            decodeTileBand(layer, band[2], band[3], band[0], band[1], file, decoder),
                        )
                    }
                    var notify = false
                    var callback: (() -> Unit)? = null
                    synchronized(this) {
                        for (tok in tokens) pendingDecodes.remove(tok)
                        val valid = !closed && layer.sourceFile === file && layer.sourceGen == gen &&
                            layers.any { it === layer }
                        if (valid) {
                            for ((key, bmp) in decoded) {
                                if (layer.tiles[key] == null) {
                                    layer.tiles[key] = bmp
                                    notify = true
                                } else {
                                    runCatching { bmp.recycle() }
                                }
                            }
                            delivered = true
                            if (notify) callback = onTilesReady
                        }
                    }
                    if (notify) runCatching { callback?.invoke() }
                } finally {
                    releaseBgDecoder(file, decoder)
                    if (!delivered) for ((_, bmp) in decoded) runCatching { bmp.recycle() }
                    synchronized(this) { for (tok in tokens) pendingDecodes.remove(tok) }
                }
            }
        } catch (_: RejectedExecutionException) {
            synchronized(this) { for (tok in tokens) pendingDecodes.remove(tok) }
        }
    }

    private fun token(layerId: Int, gen: Int, key: Int): Long =
        ((layerId.toLong() and 0xFFFF) shl 48) xor ((gen.toLong() and 0xFFFFFF) shl 24) xor (key.toLong() and 0xFFFFFF)

    /**
     * Fully decode a lazy source layer into its tiles (one sequential decode + slice, far faster
     * than 256 independent region decodes). Used only by explicit full-layer operations/export.
     */
    private fun materializeLayer(layer: PLayer) {
        synchronized(this) {
            if (layer.materialized) return
            val file = layer.sourceFile
            if (file == null) {
                layer.materialized = true
                return
            }
            val missing = ArrayList<Int>()
            for (ty in 0 until tilesY) for (tx in 0 until tilesX) {
                val key = ty * tilesX + tx
                if (layer.tiles[key] == null) missing.add(key)
            }
            if (missing.isEmpty()) {
                layer.materialized = true
                closeDecoder(layer)
                return
            }
            // A full-canvas ARGB decode plus a same-size slice doubles peak memory on an 8K
            // painting (hundreds of MB). Region-decode tiles directly once the canvas is large.
            val huge = width.toLong() * height.toLong() > 16L * 1024 * 1024
            val full = if (huge) null else runCatching {
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                })
            }.getOrNull()?.takeIf { it.width == width && it.height == height }
            var complete = true
            if (full != null) {
                for (key in missing) {
                    if (layer.tiles[key] != null) continue
                    val tx = key % tilesX
                    val ty = key / tilesX
                    val left = tx * TILE
                    val top = ty * TILE
                    val rw = min(TILE, width - left)
                    val rh = min(TILE, height - top)
                    val tile = runCatching { Bitmap.createBitmap(full, left, top, rw, rh) }.getOrNull()
                    if (tile != null) layer.tiles[key] = tile else complete = false
                }
            } else {
                // Huge canvas: decode one horizontal strip per missing run with a single reusable
                // region decoder, so we neither open a decoder per row nor decode one region per tile.
                var bgDecoder: BitmapRegionDecoder? = null
                try {
                    bgDecoder = openRegionDecoder(file)
                    for (ty in 0 until tilesY) {
                        var tx = 0
                        while (tx < tilesX) {
                            val key = ty * tilesX + tx
                            if (layer.tiles[key] != null) {
                                tx++
                                continue
                            }
                            var txEnd = tx
                            while (txEnd + 1 < tilesX && layer.tiles[ty * tilesX + txEnd + 1] == null) txEnd++
                            val decoded = decodeTileRun(layer, tx, txEnd, ty, file, bgDecoder)
                            for ((k, bmp) in decoded) {
                                if (layer.tiles[k] == null) layer.tiles[k] = bmp else bmp.recycle()
                            }
                            for (x in tx..txEnd) {
                                if (layer.tiles[ty * tilesX + x] == null) complete = false
                            }
                            tx = txEnd + 1
                        }
                    }
                } finally {
                    runCatching { bgDecoder?.recycle() }
                }
            }
            full?.let { if (!it.isRecycled) it.recycle() }
            if (complete) {
                layer.materialized = true
                closeDecoder(layer)
            }
        }
    }

    /**
     * Decode a higher-resolution sampled preview in the background after the fast initial open.
     * Any tiles/undo state already loaded on the layer are patched back over the new preview so
     * edits are never lost when the upgrade lands.
     */
    private fun schedulePreviewRefinement(layer: PLayer, file: File, w: Int, h: Int, cap: Int) {
        val gen = layer.sourceGen
        try {
            previewExecutor.execute {
                if (closed) return@execute
                val bmp = runCatching { decodePreviewFile(file, w, h, cap) }.getOrNull() ?: return@execute
                // Snapshot the COW tiles under the engine lock, then paint them over the decoded
                // preview out here. Patching a large preview under the lock stalled stylus input
                // whenever a refinement landed mid-stroke. Removed-tile restoration is rare and
                // still goes through the locked repair path below.
                var valid = false
                var fallback = false
                var tiles: HashMap<Int, Bitmap>? = null
                synchronized(this) {
                    if (!closed && layer.sourceFile === file && layer.sourceGen == gen &&
                        layers.any { it === layer }
                    ) {
                        valid = true
                        if (layer.previewRemoved.isNotEmpty()) {
                            fallback = true
                        } else {
                            tiles = snapshotTiles(layer)
                        }
                    }
                }
                if (!valid) {
                    runCatching { bmp.recycle() }
                    return@execute
                }
                val snapTiles = tiles
                if (!fallback && snapTiles != null) {
                    val pw = bmp.width
                    val ph = bmp.height
                    if (pw > 0 && ph > 0) {
                        val c = Canvas(bmp)
                        val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG)
                        val srcRect = Rect()
                        val dstRect = RectF()
                        for ((key, tile) in snapTiles) {
                            if (tile.isRecycled) continue
                            val tx = key % tilesX
                            val ty = key / tilesX
                            val left = tx * TILE
                            val top = ty * TILE
                            val rw = min(TILE, width - left)
                            val rh = min(TILE, height - top)
                            if (rw <= 0 || rh <= 0) continue
                            val dl = left.toFloat() * pw / width
                            val dt = top.toFloat() * ph / height
                            val dr = (left + rw).toFloat() * pw / width
                            val db = (top + rh).toFloat() * ph / height
                            if (dr <= dl || db <= dt) continue
                            val sw = min(rw, tile.width)
                            val sh = min(rh, tile.height)
                            if (sw <= 0 || sh <= 0) continue
                            srcRect.set(0, 0, sw, sh)
                            dstRect.set(dl, dt, dr, db)
                            c.save()
                            c.clipRect(dl, dt, dr, db)
                            c.drawBitmap(tile, srcRect, dstRect, tilePaint)
                            c.restore()
                        }
                    }
                }
                var notify = false
                var callback: (() -> Unit)? = null
                var installed = false
                synchronized(this) {
                    if (!closed && layer.sourceFile === file && layer.sourceGen == gen &&
                        layers.any { it === layer }
                    ) {
                        val oldPreviews = layer.preview
                        if (previewCanvasBitmap === oldPreviews) {
                            previewCanvasBitmap = null
                            previewCanvas = null
                        }
                        layer.preview = bmp
                        if (fallback || layer.previewRemoved.isNotEmpty()) {
                            layer.previewStale = true
                            layer.clearPreviewPending()
                            patchAllLoadedTiles(layer)
                        } else if (snapTiles != null && sameTileRefs(layer.tiles, snapTiles) && !layer.previewPending) {
                            layer.previewStale = false
                        } else {
                            // Edits landed while the preview was being patched; let the next
                            // draw repair the full set once rather than trusting a stale bitmap.
                            layer.previewStale = true
                            layer.clearPreviewPending()
                        }
                        notify = true
                        callback = onTilesReady
                        installed = true
                    }
                }
                if (!installed) {
                    runCatching { bmp.recycle() }
                    return@execute
                }
                if (notify) runCatching { callback?.invoke() }
            }
        } catch (_: RejectedExecutionException) {
        }
    }

    /** Whether two tile maps reference the exact same live bitmaps for the same keys. */
    private fun sameTileRefs(a: HashMap<Int, Bitmap>, b: HashMap<Int, Bitmap>): Boolean {
        if (a.size != b.size) return false
        for ((key, tile) in a) if (b[key] !== tile) return false
        return true
    }

    // --- sampled previews for lazy layers ---

    private fun patchTilePreview(layer: PLayer, key: Int, tile: Bitmap, dirty: RectF? = null) {
        val pv = layer.preview ?: return
        if (tile.isRecycled || pv.isRecycled) return
        val tx = key % tilesX
        val ty = key / tilesX
        val left = tx * TILE
        val top = ty * TILE
        val rw = min(TILE, width - left)
        val rh = min(TILE, height - top)
        val pw = pv.width
        val ph = pv.height
        val dl = left.toFloat() * pw / width
        val dt = top.toFloat() * ph / height
        val dr = (left + rw).toFloat() * pw / width
        val db = (top + rh).toFloat() * ph / height
        val clipL: Float
        val clipT: Float
        val clipR: Float
        val clipB: Float
        if (dirty == null) {
            clipL = dl; clipT = dt; clipR = dr; clipB = db
        } else {
            val il = max(left.toFloat(), dirty.left)
            val it = max(top.toFloat(), dirty.top)
            val ir = min((left + rw).toFloat(), dirty.right)
            val ib = min((top + rh).toFloat(), dirty.bottom)
            if (ir <= il || ib <= it) return
            // Expand by one preview pixel, but stay inside this tile's destination so a live
            // brush dab only refreshes the affected part of the preview instead of the whole tile.
            clipL = max(dl, il * pw / width - 1f)
            clipT = max(dt, it * ph / height - 1f)
            clipR = min(dr, ir * pw / width + 1f)
            clipB = min(db, ib * ph / height + 1f)
            if (clipR <= clipL || clipB <= clipT) return
        }
        val c = previewCanvas(pv)
        c.save()
        c.clipRect(clipL, clipT, clipR, clipB)
        c.drawColor(0, PorterDuff.Mode.CLEAR)
        val sw = min(rw, tile.width)
        val sh = min(rh, tile.height)
        previewSrcRect.set(0, 0, sw, sh)
        previewTileDstRect.set(dl, dt, dr, db)
        c.drawBitmap(tile, previewSrcRect, previewTileDstRect, previewPaint)
        c.restore()
    }

    private fun patchRemovedPreviews(layer: PLayer) {
        if (layer.previewRemoved.isEmpty()) return
        val pv = layer.preview
        if (pv == null || pv.isRecycled) {
            layer.previewRemoved.clear()
            return
        }
        val source = layer.sourceFile
        for (key in layer.previewRemoved.toList()) {
            val tx = key % tilesX
            val ty = key / tilesX
            val left = tx * TILE
            val top = ty * TILE
            val rw = min(TILE, width - left)
            val rh = min(TILE, height - top)
            val pw = pv.width
            val ph = pv.height
            val dl = left.toFloat() * pw / width
            val dt = top.toFloat() * ph / height
            val dr = (left + rw).toFloat() * pw / width
            val db = (top + rh).toFloat() * ph / height
            val c = previewCanvas(pv)
            c.save()
            c.clipRect(dl, dt, dr, db)
            c.drawColor(0, PorterDuff.Mode.CLEAR)
            if (source != null) {
                val tile = decodeTile(layer, tx, ty, source)
                if (tile != null) {
                    previewSrcRect.set(0, 0, min(rw, tile.width), min(rh, tile.height))
                    previewTileDstRect.set(dl, dt, dr, db)
                    c.drawBitmap(tile, previewSrcRect, previewTileDstRect, previewPaint)
                    tile.recycle()
                }
            } else if (layer.baseColor != 0) {
                c.drawColor(layer.baseColor)
            }
            c.restore()
        }
        layer.previewRemoved.clear()
    }

    /** Flush a deferred live-stroke dirty rect into the sampled preview in one clipped pass. */
    private fun patchPendingPreview(layer: PLayer) {
        if (!layer.previewPending) return
        layer.previewPending = false
        patchPreviewRect(layer, layer.previewPendingL, layer.previewPendingT, layer.previewPendingR, layer.previewPendingB)
    }

    private fun patchAllLoadedTiles(layer: PLayer) {
        patchPendingPreview(layer)
        if (!layer.previewStale && layer.previewRemoved.isEmpty()) return
        patchRemovedPreviews(layer)
        val pv = layer.preview
        if (pv != null && !pv.isRecycled) {
            for ((key, tile) in layer.tiles) {
                if (!tile.isRecycled) patchTilePreview(layer, key, tile)
            }
        }
        layer.previewStale = false
    }

    private fun patchPreviewRect(layer: PLayer, l: Int, t: Int, r: Int, b: Int) {
        if (layer.preview == null) return
        val cl = l.coerceIn(0, width)
        val ct = t.coerceIn(0, height)
        val cr = r.coerceIn(0, width)
        val cb = b.coerceIn(0, height)
        if (cr <= cl || cb <= ct) return
        previewDirtyRect.set(cl.toFloat(), ct.toFloat(), cr.toFloat(), cb.toFloat())
        val tx0 = (cl / TILE).coerceIn(0, tilesX - 1)
        val tx1 = ((cr - 1) / TILE).coerceIn(0, tilesX - 1)
        val ty0 = (ct / TILE).coerceIn(0, tilesY - 1)
        val ty1 = ((cb - 1) / TILE).coerceIn(0, tilesY - 1)
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val key = ty * tilesX + tx
            val tile = layer.tiles[key] ?: continue
            patchTilePreview(layer, key, tile, previewDirtyRect)
        }
    }

    // --- queries ---
    fun layerInfos(): List<PaintLayerInfo> = layers.map {
        PaintLayerInfo(it.id, it.name, it.visible, it.opacity, it.blend, it.alphaLock, it.clipped, it.reference)
    }

    val activeLayer: PaintLayerInfo? get() = layerById(activeId)?.let {
        PaintLayerInfo(it.id, it.name, it.visible, it.opacity, it.blend, it.alphaLock, it.clipped, it.reference)
    }

    fun activeLayerName(): String = layerById(activeId)?.name ?: ""

    private fun layerById(id: Int): PLayer? = layers.firstOrNull { it.id == id }

    private fun active(): PLayer? = layerById(activeId) ?: layers.lastOrNull()

    fun selectLayer(id: Int): Boolean {
        if (layerById(id) == null) return false
        if (activeId == id) return false
        activeId = id
        onChange?.invoke()
        return true
    }

    private fun nextLayerId(): Int = (layers.maxOfOrNull { it.id } ?: 0) + 1

    // --- capture / copy-on-write ---
    private val capture = LinkedHashMap<Long, Swap>()
    private val baseCapture = LinkedHashMap<Int, Int>()

    private fun captureKey(layerId: Int, key: Int): Long = (layerId.toLong() shl 32) or (key.toLong() and 0xFFFFFFFFL)

    @Synchronized
    private fun ensureTile(layer: PLayer, tx: Int, ty: Int): Bitmap? {
        if (tx !in 0 until tilesX || ty !in 0 until tilesY) return null
        val key = ty * tilesX + tx
        var old = layer.tiles[key]
        if (old == null && layer.sourceFile != null) {
            old = loadTileNow(layer, tx, ty)
            if (old != null) layer.tiles[key] = old
        }
        val ck = captureKey(layer.id, key)
        if (!capture.containsKey(ck)) {
            capture[ck] = Swap(layer.id, key, old)
            val fresh = Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888)
            if (old != null) Canvas(fresh).drawBitmap(old, 0f, 0f, null) else fresh.eraseColor(layer.baseColor)
            layer.tiles[key] = fresh
            layer.previewStale = true
        }
        return layer.tiles[key]
    }

    private fun noteBase(layer: PLayer) {
        if (!baseCapture.containsKey(layer.id)) baseCapture[layer.id] = layer.baseColor
    }

    private fun commitCapture(): PixelCmd? {
        if (capture.isEmpty() && baseCapture.isEmpty()) return null
        val swaps = capture.values.toList()
        val bases = baseCapture.mapNotNull { (id, before) ->
            val now = layerById(id)?.baseColor ?: return@mapNotNull null
            if (now == before) null else BaseChange(id, before, now)
        }
        capture.clear()
        baseCapture.clear()
        if (swaps.isEmpty() && bases.isEmpty()) return null
        for (sw in swaps) layerById(sw.layerId)?.let { it.previewStale = true }
        return PixelCmd(swaps, bases)
    }

    private fun discardCapture() {
        capture.clear()
        baseCapture.clear()
    }

    private fun revertCapture() {
        for (s in capture.values) {
            layerById(s.layerId)?.let { layer ->
                val tiles = layer.tiles
                val cur = tiles[s.key]
                val restore = s.bitmap
                if (restore == null) {
                    tiles.remove(s.key)
                    layer.previewRemoved.add(s.key)
                } else {
                    tiles[s.key] = restore
                    layer.previewRemoved.remove(s.key)
                }
                layer.previewStale = true
                cur?.recycle()
            }
        }
        for ((id, base) in baseCapture) layerById(id)?.baseColor = base
        discardCapture()
    }

    // --- layer operations ---
    @Synchronized
    fun addLayer(name: String): Int {
        if (layers.size >= PaintItem.MAX_LAYERS) return -1
        val id = nextLayerId()
        val layer = PLayer(id, name, true, 1f, "normal", false, false, 0)
        val at = (layers.indexOfFirst { it.id == activeId }.takeIf { it >= 0 } ?: (layers.size - 1)) + 1
        val cmd = InsertLayerCmd(layer, at)
        cmd.redo()
        activeId = id
        push(cmd)
        onDirty?.invoke(0, 0, width, height, true)
        return id
    }

    @Synchronized
    fun deleteLayer(id: Int): Boolean {
        if (layers.size <= 1) return false
        val index = layers.indexOfFirst { it.id == id }
        if (index < 0) return false
        val layer = layers[index]
        closeDecoder(layer)
        val cmd = DeleteLayerCmd(layer, index)
        cmd.redo()
        if (activeId == id) activeId = layers.getOrNull(index.coerceAtMost(layers.lastIndex))?.id ?: layers.last().id
        push(cmd)
        onDirty?.invoke(0, 0, width, height, true)
        return true
    }

    /**
     * Put [bitmap] fitted and centred as the bottom reference layer, replacing any previous
     * background reference. The layer stays visible in the editor only and is excluded from
     * renders, thumbnails and exports. The active drawing layer is left selected.
     */
    @Synchronized
    fun setBackgroundReferenceImage(bitmap: Bitmap, name: String): Int? {
        if (bitmap.width <= 0 || bitmap.height <= 0) return null
        val old = layers.firstOrNull { it.reference }
        if (old == null && layers.size >= PaintItem.MAX_LAYERS) return null
        val scale = min(width.toDouble() / bitmap.width, height.toDouble() / bitmap.height)
        if (!scale.isFinite() || scale <= 0.0) return null
        val dw = bitmap.width * scale
        val dh = bitmap.height * scale
        val left = ((width - dw) / 2.0).toFloat()
        val top = ((height - dh) / 2.0).toFloat()
        val dest = RectF(left, top, (left + dw).toFloat(), (top + dh).toFloat())
        val layer = PLayer(nextLayerId(), name, true, 1f, "normal", false, false, 0, reference = true)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val tx0 = floor(dest.left / TILE).toInt().coerceIn(0, tilesX - 1)
        val tx1 = floor((dest.right - 0.001f) / TILE).toInt().coerceIn(0, tilesX - 1)
        val ty0 = floor(dest.top / TILE).toInt().coerceIn(0, tilesY - 1)
        val ty1 = floor((dest.bottom - 0.001f) / TILE).toInt().coerceIn(0, tilesY - 1)
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val tileLeft = tx * TILE
            val tileTop = ty * TILE
            if (tileLeft >= dest.right || tileLeft + TILE <= dest.left || tileTop >= dest.bottom || tileTop + TILE <= dest.top) continue
            val tile = runCatching { Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888) }.getOrNull() ?: continue
            val c = Canvas(tile)
            c.save()
            c.translate(-tileLeft.toFloat(), -tileTop.toFloat())
            c.drawBitmap(bitmap, null, dest, paint)
            c.restore()
            layer.tiles[ty * tilesX + tx] = tile
        }
        if (layer.tiles.isEmpty()) return null
        val commands = ArrayList<Cmd>()
        if (old != null) {
            val del = DeleteLayerCmd(old, layers.indexOf(old))
            del.redo()
            if (activeId == old.id) activeId = layers.lastOrNull { !it.reference }?.id ?: layers.lastOrNull()?.id ?: activeId
            commands.add(del)
        }
        // Keep the reference above an untouched solid paper background, below the artwork layers.
        var at = 0
        while (at < layers.size) {
            val below = layers[at]
            if (below.reference || below.tiles.isNotEmpty() || below.baseColor == 0) break
            at++
        }
        val ins = InsertLayerCmd(layer, at)
        ins.redo()
        commands.add(ins)
        push(if (commands.size == 1) commands[0] else CompositeCmd(commands))
        onDirty?.invoke(0, 0, width, height, true)
        return layer.id
    }

    /** Remove every background reference layer as one undoable edit, keeping the artwork layers. */
    @Synchronized
    fun removeBackgroundReference(): Boolean {
        val refs = layers.filter { it.reference }
        if (refs.isEmpty() || layers.size - refs.size < 1) return false
        val commands = ArrayList<Cmd>()
        for (ref in refs) {
            val index = layers.indexOf(ref)
            if (index < 0) continue
            val del = DeleteLayerCmd(ref, index)
            del.redo()
            if (activeId == ref.id) activeId = layers.lastOrNull { !it.reference }?.id ?: layers.lastOrNull()?.id ?: activeId
            commands.add(del)
        }
        if (commands.isEmpty()) return false
        push(if (commands.size == 1) commands[0] else CompositeCmd(commands))
        onDirty?.invoke(0, 0, width, height, true)
        return true
    }

    @Synchronized
    fun duplicateLayer(id: Int): Int? {
        if (layers.size >= PaintItem.MAX_LAYERS) return null
        val source = layerById(id) ?: return null
        val copy = PLayer(
            nextLayerId(), source.name, source.visible, source.opacity, source.blend, source.alphaLock, source.clipped, source.baseColor,
            revision = revision + 1, reference = source.reference,
        )
        copy.sourceFile = source.sourceFile
        copy.sourceWidth = source.sourceWidth
        copy.sourceHeight = source.sourceHeight
        copy.sourceGen = nextSourceGen++
        copy.materialized = source.materialized
        copy.previewStale = true
        copy.preview = source.preview?.let { runCatching { it.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() }
        copy.previewRemoved.addAll(source.previewRemoved)
        // Tile bitmaps are immutable by convention: every edit goes through ensureTile(), which
        // COW-copies the tile first. Sharing them makes duplicating a full 8K layer O(1) memory
        // instead of another 256 MiB copy. The preview stays private because it is patched in place.
        for ((key, bmp) in source.tiles) {
            if (!bmp.isRecycled) copy.tiles[key] = bmp
        }
        val at = layers.indexOfFirst { it.id == id } + 1
        val cmd = InsertLayerCmd(copy, at)
        cmd.redo()
        activeId = copy.id
        push(cmd)
        onDirty?.invoke(0, 0, width, height, true)
        return copy.id
    }

    @Synchronized
    fun moveLayer(id: Int, delta: Int): Boolean {
        val from = layers.indexOfFirst { it.id == id }
        if (from < 0) return false
        val to = from + delta
        if (to !in layers.indices || to == from) return false
        val cmd = ReorderLayerCmd(id, from, to)
        cmd.redo()
        push(cmd)
        onDirty?.invoke(0, 0, width, height, true)
        return true
    }

    private fun metaOf(layer: PLayer) = Meta(layer.name, layer.visible, layer.opacity, layer.blend, layer.alphaLock, layer.clipped)

    private fun changeMeta(id: Int, change: (PLayer) -> Unit): Boolean {
        val layer = layerById(id) ?: return false
        val before = metaOf(layer)
        change(layer)
        val after = metaOf(layer)
        if (before == after) return false
        val cmd = MetaCmd(id, before, after)
        push(cmd)
        onDirty?.invoke(0, 0, width, height, true)
        return true
    }

    fun renameLayer(id: Int, name: String): Boolean {
        val trimmed = name.trim().take(80)
        if (trimmed.isEmpty()) return false
        return changeMeta(id) { it.name = trimmed }
    }

    fun setLayerVisible(id: Int, visible: Boolean): Boolean = changeMeta(id) { it.visible = visible }

    fun setLayerOpacity(id: Int, opacity: Float): Boolean =
        changeMeta(id) { it.opacity = opacity.coerceIn(0f, 1f) }

    fun setLayerBlend(id: Int, blend: String): Boolean {
        if (blend !in PAINT_BLENDS) return false
        return changeMeta(id) { it.blend = blend }
    }

    fun setLayerAlphaLock(id: Int, on: Boolean): Boolean = changeMeta(id) { it.alphaLock = on }

    fun setLayerClipped(id: Int, on: Boolean): Boolean {
        if (on) {
            val index = layers.indexOfFirst { it.id == id }
            // The bottom layer has nothing below to clip to; a clipped layer needs an unclipped base.
            if (index <= 0 || layers.subList(0, index).none { !it.clipped }) return false
        }
        return changeMeta(id) { it.clipped = on }
    }

    /** Clear a layer's pixels as one undoable edit. */
    @Synchronized
    fun clearLayer(id: Int): Boolean {
        val layer = layerById(id) ?: return false
        if (layer.sourceFile == null && layer.tiles.isEmpty() && layer.baseColor == 0) return false
        val cmd = ClearLayerCmd(layer)
        cmd.redo()
        layer.revision++
        push(cmd)
        onDirty?.invoke(0, 0, width, height, true)
        return true
    }

    private fun commitPixel(layer: PLayer, cmd: PixelCmd) {
        layer.revision++
        push(cmd)
        onDirty?.invoke(0, 0, width, height, true)
    }

    /**
     * Flip a layer about the canvas centre; one undo step. Works tile-by-tile: each existing
     * tile is mirrored straight into the destination tiles it overlaps, so a sparse layer (or a
     * huge 8K layer) never allocates full-canvas source/destination bitmaps or a full tile grid.
     */
    @Synchronized
    fun flipLayer(id: Int, horizontal: Boolean): Boolean {
        val layer = layerById(id) ?: return false
        if (layer.sourceFile == null && layer.tiles.isEmpty() && layer.baseColor == 0) return false
        materializeLayer(layer)
        val oldTiles = HashMap(layer.tiles)
        // A uniform baseColor is unchanged by a canvas-centre flip; with no tiles there is nothing
        // to mirror and no edit worth an undo step.
        if (oldTiles.isEmpty()) return false
        val m = Matrix().apply {
            if (horizontal) postScale(-1f, 1f, width / 2f, height / 2f)
            else postScale(1f, -1f, width / 2f, height / 2f)
        }
        val newTiles = HashMap<Int, Bitmap>(oldTiles.size)
        val bounds = RectF()
        for ((key, srcTile) in oldTiles) {
            if (srcTile.isRecycled) continue
            val tx = key % tilesX
            val ty = key / tilesX
            val left = (tx * TILE).toFloat()
            val top = (ty * TILE).toFloat()
            bounds.set(left, top, left + srcTile.width, top + srcTile.height)
            m.mapRect(bounds)
            val dtx0 = floor(bounds.left / TILE).toInt().coerceIn(0, tilesX - 1)
            val dtx1 = floor((bounds.right - 0.001f) / TILE).toInt().coerceIn(0, tilesX - 1)
            val dty0 = floor(bounds.top / TILE).toInt().coerceIn(0, tilesY - 1)
            val dty1 = floor((bounds.bottom - 0.001f) / TILE).toInt().coerceIn(0, tilesY - 1)
            for (dty in dty0..dty1) for (dtx in dtx0..dtx1) {
                val dkey = dty * tilesX + dtx
                val dst = newTiles.getOrPut(dkey) {
                    Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888).also { it.eraseColor(0) }
                }
                val c = Canvas(dst)
                c.save()
                c.translate(-(dtx * TILE).toFloat(), -(dty * TILE).toFloat())
                c.concat(m)
                c.drawBitmap(srcTile, left, top, null)
                c.restore()
            }
        }
        if (newTiles.isEmpty()) return false
        val keys = LinkedHashSet<Int>(oldTiles.size + newTiles.size)
        keys.addAll(oldTiles.keys)
        keys.addAll(newTiles.keys)
        for (key in keys) {
            capture[captureKey(layer.id, key)] = Swap(layer.id, key, oldTiles[key])
        }
        layer.tiles.clear()
        layer.tiles.putAll(newTiles)
        val cmd = commitCapture() ?: return false
        commitPixel(layer, cmd)
        return true
    }

    /** Merge [id] into the layer below it (compositing opacity/visibility/blend), as one undo step. */
    @Synchronized
    fun mergeDown(id: Int): Boolean {
        val index = layers.indexOfFirst { it.id == id }
        if (index <= 0) return false
        val top = layers[index]
        val bottom = layers[index - 1]
        if (!top.visible || (top.sourceFile == null && top.tiles.isEmpty() && top.baseColor == 0)) {
            // A hidden or empty layer contributes no pixels: merging it just removes it
            // without decoding either layer's lazy tiles.
            val del = DeleteLayerCmd(top, index)
            del.redo()
            if (activeId == top.id) activeId = bottom.id
            push(del)
            onDirty?.invoke(0, 0, width, height, true)
            return true
        }
        materializeLayer(top)
        // Do not materialize the bottom layer: only tiles touched by the top layer need to
        // be decoded (ensureTile loads those lazily), so merging a small top layer into a
        // large lazy bottom layer no longer decodes and allocates the whole bottom canvas.
        val beforeBase = bottom.baseColor
        noteBase(bottom)
        val keys = LinkedHashSet<Int>()
        keys.addAll(top.tiles.keys)
        keys.addAll(bottom.tiles.keys)
        if (top.baseColor != 0) {
            // A uniform base on top can cover every tile; process all of them.
            for (ty in 0 until tilesY) for (tx in 0 until tilesX) keys.add(ty * tilesX + tx)
        }
        val composite = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (top.opacity.coerceIn(0f, 1f) * 255).toInt()
            xfermode = blendXfer(top.blend)
        }
        for (key in keys) {
            val tx = key % tilesX; val ty = key / tilesX
            val topTile = top.tiles[key]
            if (topTile == null && (top.baseColor == 0 || !top.visible)) continue
            val dst = ensureTile(bottom, tx, ty) ?: continue
            val c = Canvas(dst)
            if (top.visible) {
                if (top.baseColor != 0) {
                    val p = Paint(composite)
                    p.alpha = 255
                    p.color = if (top.opacity < 1f) withAlpha(top.baseColor, (Color.alpha(top.baseColor) * top.opacity).toInt()) else top.baseColor
                    // baseColor covers the tile's real pixels only
                    val left = tx * TILE; val topY = ty * TILE
                    val rw = min(TILE, width - left); val rh = min(TILE, height - topY)
                    c.drawRect(0f, 0f, rw.toFloat(), rh.toFloat(), p)
                }
                if (topTile != null) c.drawBitmap(topTile, 0f, 0f, composite)
            }
        }
        // bottom base stays; clear top then remove it
        val del = DeleteLayerCmd(top, index)
        del.redo()
        if (activeId == top.id) activeId = bottom.id
        val pixel = commitCapture()
        val compositeCmd = if (pixel != null) CompositeCmd(listOf(pixel, del)) else CompositeCmd(listOf(del))
        bottom.revision++
        push(compositeCmd)
        onDirty?.invoke(0, 0, width, height, true)
        return true
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    private fun blendXfer(blend: String): PorterDuffXfermode = blendXferCache.getOrPut(blend) {
        PorterDuffXfermode(
            when (blend) {
                "multiply" -> PorterDuff.Mode.MULTIPLY
                "screen" -> PorterDuff.Mode.SCREEN
                "overlay" -> PorterDuff.Mode.OVERLAY
                "darken" -> PorterDuff.Mode.DARKEN
                "lighten" -> PorterDuff.Mode.LIGHTEN
                "add" -> PorterDuff.Mode.ADD
                else -> PorterDuff.Mode.SRC_OVER
            },
        )
    }

    // --- rendering ---
    /**
     * Draw the visible layers in [clip] (canvas coordinates) after the caller has applied its view
     * transform to [canvas]. Only tiles whose rectangle meets the clip are visited.
     */
    @Synchronized
    fun drawLayers(canvas: Canvas, clip: RectF, includeReference: Boolean = true, scale: Float = 1f) {
        val tx0 = floor(clip.left / TILE).toInt().coerceIn(0, tilesX - 1)
        val tx1 = floor((clip.right - 0.001f) / TILE).toInt().coerceIn(0, tilesX - 1)
        val ty0 = floor(clip.top / TILE).toInt().coerceIn(0, tilesY - 1)
        val ty1 = floor((clip.bottom - 0.001f) / TILE).toInt().coerceIn(0, tilesY - 1)

        val layerCount = layers.size
        val tileDetailIds = this.tileDetailIds
        tileDetailIds.clear()
        fun consider(layer: PLayer) {
            if (!layer.visible || layer.opacity <= 0f) return
            if (!includeReference && layer.reference) return
            if (shouldUseTileDetail(layer, tx0, tx1, ty0, ty1, scale, layerCount)) {
                tileDetailIds.add(layer.id)
            }
        }
        for (layer in layers) layer.previewOnScreen = false
        val activeLayer = layerById(activeId)
        if (activeLayer != null) consider(activeLayer)
        for (i in layers.indices.reversed()) {
            val layer = layers[i]
            if (layer !== activeLayer) consider(layer)
        }
        val requestBudget = tileRequestBudget
        requestBudget[0] = MAX_TILE_REQUESTS_PER_FRAME
        fun requestFor(layer: PLayer) {
            if (layer.id !in tileDetailIds || layer.materialized) return
            if (layer.sourceFile == null) return
            requestTiles(layer, tx0, tx1, ty0, ty1, requestBudget)
        }
        if (activeLayer != null) requestFor(activeLayer)
        for (i in layers.indices.reversed()) {
            val layer = layers[i]
            if (layer !== activeLayer) requestFor(layer)
        }

        for (index in layers.indices) {
            val layer = layers[index]
            if (!layer.visible || layer.opacity <= 0f) continue
            if (!includeReference && layer.reference) continue
            if (layer.clipped) {
                // A clipping mask uses the alpha of the nearest layer below that is itself unclipped.
                val base = layers.subList(0, index).lastOrNull { !it.clipped && (includeReference || !it.reference) }
                if (base == null || !base.visible || base.opacity <= 0f) continue
                clipOuterPaint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255).toInt()
                clipOuterPaint.xfermode = blendXfer(layer.blend)
                val saved = canvas.saveLayer(clip, clipOuterPaint)
                drawLayerContent(
                    canvas, layer, clip, tx0, tx1, ty0, ty1,
                    raw = true, useTiles = layer.id in tileDetailIds,
                )
                // DST_IN keeps only the pixels where the base layer is opaque.
                drawLayerContent(
                    canvas, base, clip, tx0, tx1, ty0, ty1,
                    raw = true, useTiles = base.id in tileDetailIds, mask = true,
                )
                canvas.restoreToCount(saved)
            } else {
                drawLayerContent(
                    canvas, layer, clip, tx0, tx1, ty0, ty1,
                    raw = false, useTiles = layer.id in tileDetailIds,
                )
            }
        }
    }

    /** True when the layer's sampled preview is too coarse for [scale] and tiles should take over. */
    private fun shouldUseTileDetail(
        layer: PLayer,
        tx0: Int,
        tx1: Int,
        ty0: Int,
        ty1: Int,
        scale: Float,
        layerCount: Int,
    ): Boolean {
        val pv = layer.preview
        if (pv == null || pv.isRecycled) return true
        val previewScale = pv.width.toFloat() / width.coerceAtLeast(1)
        if (scale < DETAIL_SCALE && scale <= previewScale * TILE_DETAIL_RATIO) return false
        if (layer.sourceFile != null && !layer.materialized) {
            val span = (tx1 - tx0 + 1) * (ty1 - ty0 + 1)
            val maxSpan = when {
                layerCount <= 4 -> 32
                layerCount <= 8 -> 24
                else -> 16
            }
            if (span > maxSpan) return false
        }
        return true
    }

    /**
     * Draw one layer either from its sampled preview or from exact tiles. When tiles are selected
     * but some have not arrived yet, already loaded cells draw sharp immediately and only the
     * missing cells fall back to the clipped preview, so detail appears progressively.
     */
    private fun drawLayerContent(
        canvas: Canvas,
        layer: PLayer,
        clip: RectF,
        tx0: Int,
        tx1: Int,
        ty0: Int,
        ty1: Int,
        raw: Boolean,
        useTiles: Boolean,
        mask: Boolean = false,
    ) {
        val paint: Paint
        val basePaint: Paint
        if (mask) {
            paint = clipMaskPaint
            paint.alpha = 255
            paint.xfermode = xferDstIn
            basePaint = clipMaskBasePaint
            basePaint.alpha = 255
            basePaint.xfermode = xferDstIn
        } else if (raw) {
            paint = layerRawPaint
            paint.alpha = 255
            paint.xfermode = null
            basePaint = layerBasePaintScratch
        } else {
            paint = layerPaintScratch
            paint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255).toInt()
            paint.xfermode = blendXfer(layer.blend)
            basePaint = layerBasePaintScratch
        }
        val fullRect = fullCanvasRect
        if (!useTiles) {
            val pv = layer.preview
            if (pv != null && !pv.isRecycled) {
                if (layer.previewStale || layer.previewPending || layer.previewRemoved.isNotEmpty()) {
                    patchAllLoadedTiles(layer)
                }
                if (!pv.isRecycled) {
                    layer.previewOnScreen = true
                    canvas.drawBitmap(pv, null, fullRect, paint)
                    return
                }
            }
        }
        val pv = layer.preview?.takeIf { !it.isRecycled }
        if (pv != null && layer.previewRemoved.isNotEmpty()) patchRemovedPreviews(layer)
        if (layer.baseColor != 0) {
            basePaint.alpha = paint.alpha
            basePaint.xfermode = paint.xfermode
            basePaint.color = layer.baseColor
            // alpha for flat colour is carried in its alpha channel & paint alpha
            canvas.drawRect(clip.left, clip.top, clip.right, clip.bottom, basePaint)
        }
        if (pv != null) {
            var hasTile = false
            loop@ for (ty in ty0..ty1) for (tx in tx0..tx1) {
                val tile = layer.tiles[ty * tilesX + tx]
                if (tile != null && !tile.isRecycled) {
                    hasTile = true
                    break@loop
                }
            }
            if (!hasTile) {
                // Nothing in this clip has decoded yet: one blit of the sampled preview is cheaper
                // than clipping it per tile and looks exactly the same.
                patchPendingPreview(layer)
                layer.previewOnScreen = true
                canvas.drawBitmap(pv, null, fullRect, paint)
                return
            }
            for (ty in ty0..ty1) for (tx in tx0..tx1) {
                val key = ty * tilesX + tx
                val tile = layer.tiles[key]
                val left = (tx * TILE).toFloat()
                val top = (ty * TILE).toFloat()
                if (tile != null && !tile.isRecycled) {
                    canvas.drawBitmap(tile, left, top, paint)
                } else {
                    val rw = min(TILE, width - tx * TILE)
                    val rh = min(TILE, height - ty * TILE)
                    if (rw <= 0 || rh <= 0) continue
                    patchPendingPreview(layer)
                    layer.previewOnScreen = true
                    canvas.save()
                    canvas.clipRect(left, top, left + rw, top + rh)
                    canvas.drawBitmap(pv, null, fullRect, paint)
                    canvas.restore()
                }
            }
            return
        }
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val tile = layer.tiles[ty * tilesX + tx] ?: continue
            if (tile.isRecycled) continue
            val left = (tx * TILE).toFloat()
            val top = (ty * TILE).toFloat()
            canvas.drawBitmap(tile, left, top, paint)
        }
    }

    /**
     * Pixels of one layer at a point (unpremultiplied interpretation of Android's ARGB int).
     * Never synchronously decodes a lazy tile: callers on the UI path (picking, fill seed) use
     * the loaded tile when present, otherwise the sampled preview or flat base colour.
     */
    private fun layerPixel(layer: PLayer, x: Int, y: Int): Int {
        if (x !in 0 until width || y !in 0 until height) return 0
        val tx = x / TILE; val ty = y / TILE
        val key = ty * tilesX + tx
        val tile = layer.tiles[key]
        if (tile != null && !tile.isRecycled) {
            val px = x - tx * TILE; val py = y - ty * TILE
            return tile.getPixel(px, py)
        }
        val pv = layer.preview
        if (pv != null && !pv.isRecycled) {
            val px = ((x.toLong() * pv.width) / width.toInt()).toInt().coerceIn(0, pv.width - 1)
            val py = ((y.toLong() * pv.height) / height.toInt()).toInt().coerceIn(0, pv.height - 1)
            return pv.getPixel(px, py)
        }
        return layer.baseColor
    }

    /** Applies a drawn dab on limited tiles: native Canvas drawing clipped to each intersecting tile. */
    private inline fun forTiles(x0: Float, y0: Float, x1: Float, y1: Float, block: (PLayer, Int, Int, Canvas) -> Unit) {
        val layer = active() ?: return
        if (!layer.visible) return
        val l = floor(x0 / TILE).toInt().coerceIn(0, tilesX - 1)
        val r = floor(x1 / TILE).toInt().coerceIn(0, tilesX - 1)
        val t = floor(y0 / TILE).toInt().coerceIn(0, tilesY - 1)
        val b = floor(y1 / TILE).toInt().coerceIn(0, tilesY - 1)
        for (ty in t..b) for (tx in l..r) {
            val tile = ensureTile(layer, tx, ty) ?: continue
            val canvas = Canvas(tile)
            canvas.save()
            canvas.translate(-(tx * TILE).toFloat(), -(ty * TILE).toFloat())
            block(layer, tx, ty, canvas)
            canvas.restore()
        }
        val rx0 = floor(x0).toInt().coerceIn(0, width)
        val ry0 = floor(y0).toInt().coerceIn(0, height)
        val rx1 = ceil(x1).toInt().coerceIn(0, width)
        val ry1 = ceil(y1).toInt().coerceIn(0, height)
        if (rx1 > rx0 && ry1 > ry0) markDirty(rx0, ry0, rx1, ry1)
    }

    // --- brush strokes ---
    private var strokeKind = PaintStrokeKind.BRUSH
    private var strokeBrush = PaintBrushes.of("Round Pen")
    private var strokeColor = Color.BLACK
    private var strokeSize = 12f
    private var strokeOpacity = 1f
    private var strokeStabilization = 0f
    private var strokePressureSizeScale = 1f
    private var strokePressureOpacityScale = 1f
    private var strokePressureSensitivity = 0.35f
    private var strokeMirrorX = false
    private var strokeMirrorY = false
    private var strokeLayerId = -1
    private var strokeActive = false
    private var strokeX = 0f
    private var strokeY = 0f
    private var strokePressure = 1f
    private var strokeSmoothX = 0f
    private var strokeSmoothY = 0f
    /** Textured stamps are cached in a few noise variants so overlapping strokes keep a varying grain. */
    private val stampBitmaps = arrayOfNulls<Bitmap>(STAMP_VARIANTS)
    private var stampVariantSeq = 0
    private var stampKey = ""
    private var stampKeyErase = false
    private var stampKeyBrush = ""
    private var stampKeySize = Float.NaN
    private var stampKeyColor = 0
    private var stampKeyOpacity = Float.NaN
    /** Distance walked since the last stamp for each mirror copy (0 = main, 1 = X, 2 = Y, 3 = XY). */
    private val stampCarry = FloatArray(4)
    // Smudge carries the actual pixels (colour + alpha, grain and soft edges included) under the
    // brush as a patch per mirror copy, so smearing preserves how the original tool laid them down.
    private var smudgeDim = 0
    private var smudgeFresh = IntArray(0)
    private val smudgePatches = arrayOfNulls<IntArray>(4)
    private val smudgeSeeded = BooleanArray(4)
    private val smudgeCarry = FloatArray(4)
    /** Normalised squared-distance falloff LUT for the current smudge brush softness. */
    private val smudgeMaskLut = FloatArray(1025)
    private var smudgeSoftness = -1f
    // World-aligned dry-media grain shader (charcoal, pencil, chalk, dry brush).
    private var grainTile: Bitmap? = null
    private var grainKey = ""
    private var grainShader: android.graphics.BitmapShader? = null
    private val grainStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val grainDotPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    @Synchronized
    fun beginStroke(
        kind: PaintStrokeKind,
        brush: String,
        color: Rgba,
        size: Float,
        opacity: Float,
        stabilization: Float,
        pressureSizeScale: Float = 1f,
        pressureOpacityScale: Float = 1f,
        pressureSensitivity: Float = 0.35f,
        mirrorX: Boolean = false,
        mirrorY: Boolean = false,
    ): Boolean {
        val layer = active() ?: return false
        if (!layer.visible) return false
        if (kind == PaintStrokeKind.ERASER && layer.alphaLock) return false
        if (strokeActive) strokeEnd()
        strokeKind = kind
        strokeBrush = PaintBrushes.of(brush)
        strokeColor = Color.argb(color.a.coerceIn(0, 255), color.r.coerceIn(0, 255), color.g.coerceIn(0, 255), color.b.coerceIn(0, 255))
        strokeSize = size.coerceIn(1f, 400f)
        strokeOpacity = opacity.coerceIn(0.01f, 1f)
        strokeStabilization = stabilization.coerceIn(0f, 1f)
        strokePressureSizeScale = pressureSizeScale.coerceIn(0f, 1.5f)
        strokePressureOpacityScale = pressureOpacityScale.coerceIn(0f, 1.5f)
        strokePressureSensitivity = pressureSensitivity.coerceIn(0f, 1f)
        strokeMirrorX = mirrorX
        strokeMirrorY = mirrorY
        strokeLayerId = layer.id
        strokeActive = true
        stampCarry.fill(0f)
        smudgeCarry.fill(0f)
        stampVariantSeq = 0
        return true
    }

    /**
     * Turns raw pen pressure into a shaped response. Lower sensitivity needs a firmer press
     * before the stroke reaches full width/opacity, which keeps light pencil/charcoal detail alive
     * instead of saturating into a solid black line.
     */
    private fun effectivePressure(pressure: Float): Float {
        val raw = pressure.coerceIn(0f, 1f)
        if (raw >= 1f) return 1f
        val gamma = (2.0f - 1.5f * strokePressureSensitivity).coerceIn(0.5f, 2.0f)
        return if (gamma == 1f) raw else java.lang.Math.pow(raw.toDouble(), gamma.toDouble()).toFloat()
    }

    @Synchronized
    fun strokeBegin(x: Float, y: Float, pressure: Float) {
        if (!strokeActive) return
        strokeX = x; strokeY = y
        strokeSmoothX = x; strokeSmoothY = y
        strokePressure = pressure.coerceIn(0.05f, 1f)
        val cx = x.coerceIn(0f, width.toFloat() - 0.001f)
        val cy = y.coerceIn(0f, height.toFloat() - 0.001f)
        val layer = active() ?: return
        val hardLine = strokeBrush.round && strokeBrush.texture == 0f
        if (strokeKind == PaintStrokeKind.SMUDGE) {
            beginSmudge(layer, cx, cy)
        } else if (hardLine) {
            // A tiny line gives a round-cap dot for hard pens.
            drawSymmetric(cx, cy, strokePressure, cx + 0.01f, cy + 0.01f, strokePressure)
        } else if (strokeBrush.grainStroke) {
            // A single grain dot on touch-down; strokes keep the same paper-grain pattern aligned to
            // canvas coordinates, so overlaps never wash the texture out into a solid line.
            drawGrainDot(layer, cx, cy, strokePressure)
            if (strokeMirrorX) drawGrainDot(layer, width - cx, cy, strokePressure)
            if (strokeMirrorY) drawGrainDot(layer, cx, height - cy, strokePressure)
            if (strokeMirrorX && strokeMirrorY) drawGrainDot(layer, width - cx, height - cy, strokePressure)
        } else {
            // One stamp on touch-down: a textured brush keeps its full detail as a single dot.
            stampAt(layer, cx, cy, strokePressure)
            if (strokeMirrorX) stampAt(layer, width - cx, cy, strokePressure)
            if (strokeMirrorY) stampAt(layer, cx, height - cy, strokePressure)
            if (strokeMirrorX && strokeMirrorY) stampAt(layer, width - cx, height - cy, strokePressure)
        }
        flushDirty()
    }

    @Synchronized
    fun strokeMove(x: Float, y: Float, pressure: Float) {
        if (!strokeActive) return
        strokeMoveInternal(x, y, pressure)
        flushDirty()
    }

    /**
     * Apply a whole MotionEvent's historical samples plus its current point under one lock and
     * one dirty flush: stylus events can carry a dozen historical points, and flushing/invalidating
     * (and repairing the preview bitmap) once per sample thrashed the UI thread and the bitmap
     * cache for a single input event. [samples] holds x/y/pressure triples.
     */
    @Synchronized
    fun strokeMoveBatch(samples: FloatArray, count: Int) {
        if (!strokeActive || count <= 0) return
        var i = 0
        while (i < count) {
            val at = i * 3
            if (at + 2 >= samples.size) break
            strokeMoveInternal(samples[at], samples[at + 1], samples[at + 2])
            i++
        }
        flushDirty()
    }

    private fun strokeMoveInternal(x: Float, y: Float, pressure: Float) {
        val p = pressure.coerceIn(0.05f, 1f)
        val targetX = x.coerceIn(0f, width.toFloat() - 0.001f)
        val targetY = y.coerceIn(0f, height.toFloat() - 0.001f)
        val s = strokeStabilization
        if (s > 0.001f) {
            val k = (1f - s * 0.92f).coerceIn(0.04f, 1f)
            strokeSmoothX += (targetX - strokeSmoothX) * k
            strokeSmoothY += (targetY - strokeSmoothY) * k
        } else {
            strokeSmoothX = targetX; strokeSmoothY = targetY
        }
        drawSymmetric(strokeX, strokeY, strokePressure, strokeSmoothX, strokeSmoothY, p)
        strokeX = strokeSmoothX; strokeY = strokeSmoothY
        strokePressure = p
    }

    @Synchronized
    fun strokeEnd() {
        if (!strokeActive) return
        val layerId = strokeLayerId
        strokeActive = false
        clearSmudgeState()
        val layer = layerById(layerId)
        if (layer != null) {
            val cmd = commitCapture()
            if (cmd != null) {
                layer.revision++
                // Live stroke moves already patched the dirty preview rectangles incrementally;
                // do not mark every loaded tile stale again and force a full preview repair.
                if (layer.preview != null && layer.previewRemoved.isEmpty()) layer.previewStale = false
                push(cmd)
                onDirty?.invoke(0, 0, width, height, false)
            }
        } else {
            discardCapture()
        }
        pendingDirty = null
    }

    @Synchronized
    fun cancelStroke() {
        if (!strokeActive) return
        strokeActive = false
        clearSmudgeState()
        revertCapture()
        onDirty?.invoke(0, 0, width, height, true)
    }

    private fun pressureScale(p: Float): Float {
        val amount = (strokeBrush.pressureSize * strokePressureSizeScale).coerceIn(0f, 0.96f)
        return 1f - amount * (1f - effectivePressure(p))
    }

    private fun segmentPaint(layer: PLayer, pressure: Float): Paint {
        val erase = strokeKind == PaintStrokeKind.ERASER
        val pressureOp = (strokeBrush.pressureOpacity * strokePressureOpacityScale).coerceIn(0f, 0.98f)
        val alpha = (strokeOpacity * (1f - pressureOp * (1f - effectivePressure(pressure))) * strokeBrush.flow).coerceIn(0.01f, 1f)
        return linePaintScratch.apply {
            style = Paint.Style.STROKE
            strokeCap = if (strokeBrush.name.contains("Flat")) Paint.Cap.SQUARE else Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = (strokeSize * pressureScale(pressure)).coerceAtLeast(1f)
            xfermode = null
            if (erase) {
                color = Color.BLACK
                xfermode = xferDstOut
            } else {
                color = strokeColor
                this.alpha = (Color.alpha(strokeColor) * alpha).toInt().coerceIn(1, 255)
                if (layer.alphaLock) xfermode = xferSrcAtop
            }
        }
    }

    /** Draw one segment plus any enabled mirror copies across the canvas centre lines. */
    private fun drawSymmetric(x0: Float, y0: Float, p0: Float, x1: Float, y1: Float, p1: Float) {
        drawSegment(x0, y0, p0, x1, y1, p1, 0)
        if (strokeMirrorX) drawSegment(width - x0, y0, p0, width - x1, y1, p1, 1)
        if (strokeMirrorY) drawSegment(x0, height - y0, p0, x1, height - y1, p1, 2)
        if (strokeMirrorX && strokeMirrorY) drawSegment(width - x0, height - y0, p0, width - x1, height - y1, p1, 3)
    }

    private fun drawSegment(x0: Float, y0: Float, p0: Float, x1: Float, y1: Float, p1: Float, mirrorIndex: Int) {
        val layer = active() ?: return
        if (strokeKind == PaintStrokeKind.SMUDGE) {
            smudgeSegment(layer, x0, y0, p0, x1, y1, p1, mirrorIndex)
            return
        }
        val dist = hypot((x1 - x0).toDouble(), (y1 - y0).toDouble()).toFloat()
        val hardLine = strokeBrush.round && strokeBrush.texture == 0f
        if (strokeBrush.grainStroke) {
            if (dist < 0.01f) return
            val p = (p0 + p1) * 0.5f
            val widthPx = max(0.8f, strokeSize * pressureScale(p))
            val paint = grainPaint(layer, p, stroke = true)
            val half = widthPx / 2f + 2f
            forTiles(min(x0, x1) - half, min(y0, y1) - half, max(x0, x1) + half, max(y0, y1) + half) { _, _, _, canvas ->
                // Butt caps keep dense pen samples from overlapping and double-saturating the grain.
                canvas.drawLine(x0, y0, x1, y1, paint)
            }
            return
        }
        if (hardLine) {
            val half = strokeSize * 0.5f * max(pressureScale(p0), pressureScale(p1)) + 2f
            forTiles(min(x0, x1) - half, min(y0, y1) - half, max(x0, x1) + half, max(y0, y1) + half) { _, _, _, canvas ->
                canvas.drawLine(x0, y0, x1, y1, segmentPaint(layer, (p0 + p1) * 0.5f))
            }
            return
        }
        if (dist < 0.001f) return
        val spacing = max(1f, strokeSize * strokeBrush.spacing)
        var travelled = 0f
        // Carry the distance since the previous stamp so tiny motion events do not pile stamps up
        // at the same spot (which made every soft or textured stroke saturate into solid ink).
        var guard = 0
        while (guard++ < 4096) {
            val need = spacing - stampCarry[mirrorIndex]
            if (travelled + need > dist + 0.0001f) {
                stampCarry[mirrorIndex] += dist - travelled
                break
            }
            travelled += need
            val t = (travelled / dist).coerceIn(0f, 1f)
            val x = x0 + (x1 - x0) * t
            val y = y0 + (y1 - y0) * t
            val p = p0 + (p1 - p0) * t
            stampAt(layer, x, y, p)
            stampCarry[mirrorIndex] = 0f
            if (travelled >= dist - 0.0001f) break
        }
    }

    /** Drop generated brush stamps only when the brush style key changes (or the engine closes). */
    private fun clearStampCache() {
        for (i in stampBitmaps.indices) {
            stampBitmaps[i]?.let { runCatching { it.recycle() } }
            stampBitmaps[i] = null
        }
        stampKey = ""
        stampKeySize = Float.NaN
        stampKeyErase = false
        stampKeyBrush = ""
        stampKeyColor = 0
        stampKeyOpacity = Float.NaN
    }

    private fun grainPaint(layer: PLayer, pressure: Float, stroke: Boolean): Paint {
        val erase = strokeKind == PaintStrokeKind.ERASER
        val p = if (stroke) grainStrokePaint else grainDotPaint
        p.style = if (stroke) Paint.Style.STROKE else Paint.Style.FILL
        p.strokeCap = Paint.Cap.BUTT
        p.strokeJoin = Paint.Join.MITER
        if (stroke) p.strokeWidth = max(0.8f, strokeSize * pressureScale(pressure))
        p.shader = grainShader()
        p.xfermode = when {
            erase -> xferDstOut
            layer.alphaLock -> xferSrcAtop
            else -> null
        }
        val pressureOp = (strokeBrush.pressureOpacity * strokePressureOpacityScale).coerceIn(0f, 0.98f)
        val colorAlpha = if (erase) 1f else Color.alpha(strokeColor) / 255f
        val alphaVal = (strokeOpacity * strokeBrush.flow * colorAlpha *
            (1f - pressureOp * (1f - effectivePressure(pressure)))).coerceIn(0.005f, 1f)
        p.alpha = (alphaVal * 255f).toInt().coerceIn(1, 255)
        return p
    }

    private fun drawGrainDot(layer: PLayer, x: Float, y: Float, pressure: Float) {
        val r = max(0.5f, strokeSize * pressureScale(pressure) * 0.5f)
        val paint = grainPaint(layer, pressure, stroke = false)
        forTiles(x - r - 1f, y - r - 1f, x + r + 1f, y + r + 1f) { _, _, _, canvas ->
            canvas.drawCircle(x, y, r, paint)
        }
    }

    /** Tileable world-anchored paper-grain shader for the active dry brush and ink colour. */
    private fun grainShader(): android.graphics.BitmapShader {
        val erase = strokeKind == PaintStrokeKind.ERASER
        val inkColor = if (erase) Color.BLACK else strokeColor
        val key = "${strokeBrush.id}|${strokeBrush.texture}|$inkColor"
        grainShader?.takeIf { grainKey == key && grainTile?.isRecycled == false }?.let { return it }
        grainTile?.let { runCatching { it.recycle() } }
        val dim = 192
        val grid = 24
        val pixels = IntArray(dim * dim)
        var seed = (strokeBrush.id.hashCode().toLong() * 31L + 0x517CC1B7L) and 0xFFFFFFFFL
        fun nextUnit(): Float {
            seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL
            return ((seed ushr 8) and 0xFFFF) / 65535f
        }
        val coarse = FloatArray(grid * grid)
        for (i in coarse.indices) coarse[i] = nextUnit()
        val t = strokeBrush.texture.coerceIn(0f, 1f)
        val threshold = 0.16f + 0.22f * (1f - t)
        val invThreshold = 1f / (1f - threshold).coerceAtLeast(0.01f)
        val cr = Color.red(inkColor)
        val cg = Color.green(inkColor)
        val cb = Color.blue(inkColor)
        val g1 = grid - 1
        for (y in 0 until dim) {
            val fy = y.toFloat() / dim * g1
            val iy = fy.toInt().coerceIn(0, grid - 1)
            val iy1 = (iy + 1) % grid
            val ty = fy - iy
            for (x in 0 until dim) {
                val fx = x.toFloat() / dim * g1
                val ix = fx.toInt().coerceIn(0, grid - 1)
                val ix1 = (ix + 1) % grid
                val tx = fx - ix
                val c00 = coarse[iy * grid + ix]
                val c10 = coarse[iy * grid + ix1]
                val c01 = coarse[iy1 * grid + ix]
                val c11 = coarse[iy1 * grid + ix1]
                val coarseV = (c00 * (1 - tx) + c10 * tx) * (1 - ty) + (c01 * (1 - tx) + c11 * tx) * ty
                val fine = nextUnit()
                val grain = coarseV * 0.65f + fine * 0.35f
                if (grain <= threshold) continue
                val cover = ((grain - threshold) * invThreshold).coerceIn(0f, 1f)
                // Sharper contrast between grain and paper tooth keeps dry media looking dusty.
                val a = (cover * cover.sqrt() * 255f).toInt().coerceIn(1, 255)
                pixels[y * dim + x] = Color.argb(a, cr, cg, cb)
            }
        }
        val tile = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888)
        tile.setPixels(pixels, 0, dim, 0, 0, dim, dim)
        val shader = android.graphics.BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        grainTile = tile
        grainKey = key
        grainShader = shader
        return shader
    }

    private fun Float.sqrt(): Float = kotlin.math.sqrt(this)

    private fun stampFor(variant: Int): Bitmap {
        val erase = strokeKind == PaintStrokeKind.ERASER
        val colorKey = if (erase) 0 else strokeColor
        val same = stampKeyErase == erase && stampKeyBrush == strokeBrush.id &&
            stampKeySize == strokeSize && stampKeyColor == colorKey && stampKeyOpacity == strokeOpacity
        if (!same) {
            clearStampCache()
            stampKeyErase = erase
            stampKeyBrush = strokeBrush.id
            stampKeySize = strokeSize
            stampKeyColor = colorKey
            stampKeyOpacity = strokeOpacity
        }
        stampBitmaps[variant]?.takeIf { !it.isRecycled }?.let { return it }
        val base = if (erase) Color.BLACK else strokeColor
        val bmp = if (strokeBrush.texture > 0f) {
            texturedStamp(base, strokeBrush.texture, variant)
        } else {
            val diameter = ceil(strokeSize + 4f).toInt().coerceAtLeast(3)
            val bmp = Bitmap.createBitmap(diameter, diameter, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val r = diameter / 2f
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            if (strokeBrush.soft) {
                val rgb = Color.rgb(Color.red(base), Color.green(base), Color.blue(base))
                p.shader = RadialGradient(
                    r, r, r,
                    intArrayOf(Color.argb(255, Color.red(rgb), Color.green(rgb), Color.blue(rgb)), Color.argb(0, Color.red(rgb), Color.green(rgb), Color.blue(rgb))),
                    floatArrayOf(0.12f, 1f), Shader.TileMode.CLAMP,
                )
                c.drawCircle(r, r, r - 0.5f, p)
            } else {
                p.color = Color.argb(255, Color.red(base), Color.green(base), Color.blue(base))
                c.drawCircle(r, r, r - 1f, p)
            }
            bmp
        }
        stampBitmaps[variant] = bmp
        return bmp
    }

    /**
     * Dry-media stamp: paper-grain holes and soft irregular edges, generated at a comfortable
     * resolution and cached in four noise phases so consecutive stamps never repeat the same
     * speckle pattern and long strokes keep visible charcoal/pencil/chalk grain.
     */
    private fun texturedStamp(base: Int, texture: Float, variant: Int): Bitmap {
        val dim = max(64, ceil(strokeSize + 4f).toInt()).coerceAtMost(192)
        val radius = dim / 2f - 1f
        val rr = radius - 0.5f
        val pixels = IntArray(dim * dim)
        val grid = 13
        val coarse = FloatArray(grid * grid)
        var seed = (strokeBrush.id.hashCode().toLong() * 31L + variant * 7919L + 0x9E3779B9L) and 0xFFFFFFFFL
        fun nextUnit(): Float {
            seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL
            return ((seed ushr 8) and 0xFFFF) / 65535f
        }
        for (i in coarse.indices) coarse[i] = nextUnit()
        val t = texture.coerceIn(0f, 1f)
        // Thinner media keep more holes: charcoal at texture=1 drops roughly a quarter of pixels.
        val threshold = 0.12f + 0.18f * (1f - t)
        val invThreshold = 1f / (1f - threshold).coerceAtLeast(0.01f)
        val cr = Color.red(base)
        val cg = Color.green(base)
        val cb = Color.blue(base)
        val g1 = grid - 1
        for (y in 0 until dim) {
            val dy = y + 0.5f - dim / 2f
            for (x in 0 until dim) {
                val dx = x + 0.5f - dim / 2f
                val d = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (d > rr) {
                    nextUnit() // keep each pixel's fine noise independent of where the circle clips
                    continue
                }
                val fx = x.toFloat() / dim * g1
                val fy = y.toFloat() / dim * g1
                val ix = fx.toInt().coerceIn(0, grid - 2)
                val iy = fy.toInt().coerceIn(0, grid - 2)
                val tx = fx - ix
                val ty = fy - iy
                val c00 = coarse[iy * grid + ix]
                val c10 = coarse[iy * grid + ix + 1]
                val c01 = coarse[(iy + 1) * grid + ix]
                val c11 = coarse[(iy + 1) * grid + ix + 1]
                val coarseV = (c00 * (1 - tx) + c10 * tx) * (1 - ty) + (c01 * (1 - tx) + c11 * tx) * ty
                val fine = nextUnit()
                val grain = coarseV * 0.68f + fine * 0.32f
                if (grain <= threshold) continue
                // Normalised coverage above the paper-grain threshold, tapered at the soft edge.
                val cover = ((grain - threshold) * invThreshold).coerceIn(0f, 1f)
                val edge = (1f - (d / rr).coerceIn(0f, 1f)).coerceAtLeast(0f)
                val edgeSoft = (edge / 0.35f).coerceIn(0f, 1f)
                val a = (cover * (0.35f + 0.65f * edgeSoft) * 255f).toInt().coerceIn(1, 255)
                pixels[y * dim + x] = Color.argb(a, cr, cg, cb)
            }
        }
        val bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, dim, 0, 0, dim, dim)
        return bmp
    }

    private fun stampAt(layer: PLayer, x: Float, y: Float, pressure: Float) {
        val erase = strokeKind == PaintStrokeKind.ERASER
        val bmp = stampFor((stampVariantSeq++) and (STAMP_VARIANTS - 1))
        val scale = pressureScale(pressure)
        val drawSize = max(1f, strokeSize * scale)
        val half = drawSize / 2f
        val pressureOp = (strokeBrush.pressureOpacity * strokePressureOpacityScale).coerceIn(0f, 0.98f)
        val colorAlpha = if (erase) 1f else Color.alpha(strokeColor) / 255f
        val alphaVal = (strokeOpacity * strokeBrush.flow * colorAlpha *
            (1f - pressureOp * (1f - effectivePressure(pressure)))).coerceIn(0.005f, 1f)
        val p = stampPaintScratch.apply {
            alpha = (alphaVal * 255f).toInt().coerceIn(1, 255)
            xfermode = null
            if (erase) xfermode = xferDstOut
            else if (layer.alphaLock) xfermode = xferSrcAtop
        }
        val dst = stampDst
        dst.set(x - half, y - half, x + half, y + half)
        forTiles(dst.left - 1f, dst.top - 1f, dst.right + 1f, dst.bottom + 1f) { _, _, _, canvas ->
            canvas.drawBitmap(bmp, null, dst, p)
        }
    }

    private fun clearSmudgeState() {
        smudgeDim = 0
        smudgeFresh = IntArray(0)
        smudgeSoftness = -1f
        for (i in smudgePatches.indices) {
            smudgePatches[i] = null
            smudgeSeeded[i] = false
        }
        smudgeCarry.fill(0f)
    }

    private fun smudgeSoftness(): Float = when {
        strokeBrush.soft -> 1f
        strokeBrush.grainStroke || strokeBrush.texture > 0.45f -> 0.7f
        else -> 0.28f
    }

    private fun ensureSmudgeMaskLut(softness: Float) {
        val soft = softness.coerceIn(0f, 1f)
        if (smudgeSoftness == soft) return
        smudgeSoftness = soft
        val last = smudgeMaskLut.size - 1
        for (i in 0..last) {
            val u = sqrt(i.toFloat() / last)
            smudgeMaskLut[i] = SmudgeMath.edgeMask(u, soft)
        }
    }

    /** Seed each mirror's carried patch from the pixels under the pen at touch-down. */
    private fun beginSmudge(layer: PLayer, cx: Float, cy: Float) {
        val dim = ceil(strokeSize).toInt().coerceAtLeast(3)
        if (smudgeFresh.size != dim * dim) smudgeFresh = IntArray(dim * dim)
        smudgeDim = dim
        ensureSmudgeMaskLut(smudgeSoftness())
        for (i in smudgePatches.indices) {
            smudgePatches[i] = null
            smudgeSeeded[i] = false
        }
        smudgeCarry.fill(0f)
        seedSmudge(layer, cx, cy, 0)
        if (strokeMirrorX) seedSmudge(layer, width - cx, cy, 1)
        if (strokeMirrorY) seedSmudge(layer, cx, height - cy, 2)
        if (strokeMirrorX && strokeMirrorY) seedSmudge(layer, width - cx, height - cy, 3)
    }

    private fun seedSmudge(layer: PLayer, x: Float, y: Float, mirrorIndex: Int) {
        val dim = smudgeDim
        if (dim <= 0) return
        val patch = IntArray(dim * dim)
        val left = Math.round(x - dim * 0.5f)
        val top = Math.round(y - dim * 0.5f)
        readLayerRect(layer, left, top, dim, dim, patch)
        smudgePatches[mirrorIndex] = patch
        smudgeSeeded[mirrorIndex] = true
    }

    private fun smudgeSegment(
        layer: PLayer,
        x0: Float, y0: Float, p0: Float,
        x1: Float, y1: Float, p1: Float,
        mirrorIndex: Int,
    ) {
        if (smudgeDim <= 0 || smudgePatches[mirrorIndex] == null) return
        val dx = x1 - x0
        val dy = y1 - y0
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (dist < 0.0001f) return
        val spacing = max(1f, strokeSize * 0.14f)
        var travelled = spacing - smudgeCarry[mirrorIndex]
        if (travelled > dist) {
            smudgeCarry[mirrorIndex] += dist
            return
        }
        var guard = 0
        while (travelled <= dist && guard++ < 4096) {
            val t = (travelled / dist).coerceIn(0f, 1f)
            smudgeDab(
                layer,
                x0 + dx * t,
                y0 + dy * t,
                p0 + (p1 - p0) * t,
                mirrorIndex,
            )
            travelled += spacing
        }
        smudgeCarry[mirrorIndex] = (dist - (travelled - spacing)).coerceAtLeast(0f)
        // smudgeDab already unions its own changed rects into pendingDirty.
    }

    /**
     * One smudge dab: blend a little fresh source into the carried pixel patch (premultiplied mix,
     * so alpha fades naturally when leaving paint), then deposit that patch with the brush's own
     * mask, pressure and opacity. The patch keeps the original pixels' grain/softness intact.
     */
    private fun smudgeDab(layer: PLayer, x: Float, y: Float, pressure: Float, mirrorIndex: Int) {
        val dim = smudgeDim
        val patch = smudgePatches[mirrorIndex] ?: return
        val n = dim * dim
        val fresh = smudgeFresh
        if (fresh.size != n) return
        val left = Math.round(x - dim * 0.5f)
        val top = Math.round(y - dim * 0.5f)
        readLayerRect(layer, left, top, dim, dim, fresh)

        val eff = effectivePressure(pressure)
        val pickup = (0.14f + 0.22f * strokeOpacity * (0.5f + 0.5f * strokeBrush.flow)).coerceIn(0.06f, 0.55f)
        for (i in 0 until n) patch[i] = SmudgeMath.mixCarried(patch[i], fresh[i], pickup)

        val pressureOp = (strokeBrush.pressureOpacity * strokePressureOpacityScale).coerceIn(0f, 0.95f)
        val pressureFactor = 1f - pressureOp * (1f - eff)
        val strength = (strokeOpacity * (0.08f + 0.18f * strokeBrush.flow) * pressureFactor).coerceIn(0.01f, 0.28f)
        val radius = (strokeSize * pressureScale(pressure) * 0.5f).coerceAtLeast(0.5f)
        val softness = smudgeSoftness()
        ensureSmudgeMaskLut(softness)
        val texture = strokeBrush.texture.coerceIn(0f, 1f)
        val seed = strokeBrush.id.hashCode()
        val r2 = radius * radius
        val invR2 = 1f / r2
        val lutLast = smudgeMaskLut.size - 1
        val col0 = max(0, floor(x - radius - left).toInt())
        val col1 = min(dim - 1, ceil(x + radius - left).toInt())
        val row0 = max(0, floor(y - radius - top).toInt())
        val row1 = min(dim - 1, ceil(y + radius - top).toInt())
        var changed = false
        var minC = Int.MAX_VALUE
        var maxC = -1
        var minR = Int.MAX_VALUE
        var maxR = -1
        for (iy in row0..row1) {
            val py = top + iy + 0.5f
            val ddy = py - y
            val rowBase = iy * dim
            for (ix in col0..col1) {
                val px = left + ix + 0.5f
                val ddx = px - x
                val d2 = ddx * ddx + ddy * ddy
                if (d2 > r2) continue
                val idx = rowBase + ix
                val src = patch[idx]
                if ((src ushr 24) == 0) continue
                // Squared-distance LUT replaces a per-pixel sqrt + smoothstep for the falloff.
                var mask = smudgeMaskLut[(d2 * invR2 * lutLast).toInt().coerceIn(0, lutLast)]
                if (mask <= 0f) continue
                if (texture > 0.2f) {
                    val grain = SmudgeMath.grain(left + ix, top + iy, seed)
                    val threshold = 0.10f + 0.20f * (1f - texture)
                    if (grain <= threshold) continue
                    val cover = ((grain - threshold) / (1f - threshold)).coerceIn(0f, 1f)
                    mask *= 0.45f + 0.55f * cover
                }
                val dst = fresh[idx]
                var out = SmudgeMath.deposit(dst, src, strength * mask)
                if (layer.alphaLock) out = (out and 0x00FFFFFF) or (dst and -0x1000000)
                if (out != dst) {
                    fresh[idx] = out
                    changed = true
                    if (ix < minC) minC = ix
                    if (ix > maxC) maxC = ix
                    if (iy < minR) minR = iy
                    if (iy > maxR) maxR = iy
                }
            }
        }
        if (!changed) return
        val subW = maxC - minC + 1
        val subH = maxR - minR + 1
        writeLayerRect(
            layer, left + minC, top + minR, subW, subH, fresh,
            stride = dim, baseOffset = minR * dim + minC,
        )
        markDirty(
            max(0, left + minC), max(0, top + minR),
            min(width, left + maxC + 1), min(height, top + maxR + 1),
        )
    }

    /**
     * Copy a canvas-space rectangle from [layer] into [out] ([w]×[h], ARGB ints, zero outside).
     * Reads each intersecting tile intersection in one `getPixels` call rather than per row.
     */
    private fun readLayerRect(layer: PLayer, left: Int, top: Int, w: Int, h: Int, out: IntArray) {
        java.util.Arrays.fill(out, 0, w * h, 0)
        val yStart = max(0, top)
        val yEnd = min(height, top + h)
        if (yStart >= yEnd) return
        val xStart = max(0, left)
        val xEnd = min(width, left + w)
        if (xStart >= xEnd) return
        val tx0 = xStart / TILE
        val tx1 = (xEnd - 1) / TILE
        val ty0 = yStart / TILE
        val ty1 = (yEnd - 1) / TILE
        for (ty in ty0..ty1) {
            val tileTop = ty * TILE
            val y0 = max(yStart, tileTop)
            val y1 = min(yEnd, tileTop + TILE)
            for (tx in tx0..tx1) {
                val tileLeft = tx * TILE
                val x0 = max(xStart, tileLeft)
                val x1 = min(xEnd, tileLeft + TILE)
                val key = ty * tilesX + tx
                val tile = layer.tiles[key] ?: if (layer.sourceFile != null) loadTileNow(layer, tx, ty) else null
                val dstOff = (y0 - top) * w + (x0 - left)
                if (tile != null && !tile.isRecycled) {
                    val lx = x0 - tileLeft
                    val ly = y0 - tileTop
                    val rw = min(x1 - x0, tile.width - lx)
                    val rh = min(y1 - y0, tile.height - ly)
                    if (rw > 0 && rh > 0) tile.getPixels(out, dstOff, w, lx, ly, rw, rh)
                } else if (layer.baseColor != 0) {
                    val color = layer.baseColor
                    var rowOff = dstOff
                    val rowRun = x1 - x0
                    for (yy in y0 until y1) {
                        java.util.Arrays.fill(out, rowOff, rowOff + rowRun, color)
                        rowOff += w
                    }
                }
            }
        }
    }

    /**
     * Write a [w]×[h] ARGB rectangle at canvas ([left], [top]) into [layer]'s copy-on-write tiles.
     * [pixels] uses [stride] between rows with [baseOffset] as its first source index; each tile
     * intersection is written in one `setPixels` call.
     */
    private fun writeLayerRect(
        layer: PLayer,
        left: Int,
        top: Int,
        w: Int,
        h: Int,
        pixels: IntArray,
        stride: Int = w,
        baseOffset: Int = 0,
    ) {
        val yStart = max(0, top)
        val yEnd = min(height, top + h)
        if (yStart >= yEnd) return
        val xStart = max(0, left)
        val xEnd = min(width, left + w)
        if (xStart >= xEnd) return
        val tx0 = xStart / TILE
        val tx1 = (xEnd - 1) / TILE
        val ty0 = yStart / TILE
        val ty1 = (yEnd - 1) / TILE
        for (ty in ty0..ty1) {
            val tileTop = ty * TILE
            val y0 = max(yStart, tileTop)
            val y1 = min(yEnd, tileTop + TILE)
            for (tx in tx0..tx1) {
                val tileLeft = tx * TILE
                val x0 = max(xStart, tileLeft)
                val x1 = min(xEnd, tileLeft + TILE)
                val tile = ensureTile(layer, tx, ty) ?: continue
                if (tile.isRecycled) continue
                val lx = x0 - tileLeft
                val ly = y0 - tileTop
                val rw = min(x1 - x0, tile.width - lx)
                val rh = min(y1 - y0, tile.height - ly)
                if (rw <= 0 || rh <= 0) continue
                val srcOff = baseOffset + (y0 - top) * stride + (x0 - left)
                tile.setPixels(pixels, srcOff, stride, lx, ly, rw, rh)
            }
        }
    }

    // --- fill / pick ---
    @Synchronized
    fun fill(x: Float, y: Float, color: Rgba): Boolean {
        val layer = active() ?: return false
        if (!layer.visible) return false
        val ix = x.toInt().coerceIn(0, width - 1)
        val iy = y.toInt().coerceIn(0, height - 1)
        val target = Color.argb(color.a, color.r, color.g, color.b)

        // Tile-local scanline fill: only visited tile rows are decoded/cached (bounded LRU),
        // and COW tiles are captured as spans are written. Memory stays O(visited tiles + cache)
        // instead of a full W*H IntArray / full-layer materialization.
        val rowCache = java.util.LinkedHashMap<Long, IntArray>(64, 0.75f, true)
        fun rowKey(yy: Int, tx: Int): Long = (yy.toLong() shl 32) xor (tx.toLong() and 0xffffffffL)

        fun row(yy: Int, tx: Int): IntArray {
            val key = rowKey(yy, tx)
            rowCache[key]?.let { return it }
            val ty = yy / TILE
            val left = tx * TILE
            val rw = min(TILE, width - left)
            val tile = layer.tiles[ty * tilesX + tx]
                ?: if (layer.sourceFile != null) loadTileNow(layer, tx, ty) else null
            val arr = IntArray(rw)
            if (tile != null && !tile.isRecycled && yy - ty * TILE < tile.height) {
                val localY = yy - ty * TILE
                val cw = min(rw, tile.width)
                tile.getPixels(arr, 0, rw, 0, localY, cw, 1)
                if (cw < rw) java.util.Arrays.fill(arr, cw, rw, layer.baseColor)
            } else if (layer.baseColor != 0) {
                java.util.Arrays.fill(arr, layer.baseColor)
            }
            rowCache[key] = arr
            if (rowCache.size > 128) {
                val eldest = rowCache.entries.iterator()
                if (eldest.hasNext()) { eldest.next(); eldest.remove() }
            }
            return arr
        }

        // The seed must be the exact source pixel (not a sampled preview approximation).
        val seedArr = row(iy, ix / TILE)
        val seed = seedArr[ix % TILE]
        if (layer.alphaLock) {
            if (Color.alpha(seed) == 0) return false
            if ((seed and 0x00FFFFFF) == (target and 0x00FFFFFF)) return false
        } else if (seed == target) return false
        val fillColor = if (layer.alphaLock) (target and 0x00FFFFFF) or (seed and -0x1000000) else target
        if (fillColor == seed) return false
        val fillRgb = fillColor and 0x00FFFFFF

        fun matches(px: Int): Boolean = if (layer.alphaLock) {
            Color.alpha(px) != 0 && (px and 0x00FFFFFF) != fillRgb
        } else px == seed

        fun writeSpan(yy: Int, xl: Int, xr: Int) {
            val ty = yy / TILE
            val localY = yy - ty * TILE
            var tx = xl / TILE
            val lastTx = xr / TILE
            while (tx <= lastTx) {
                val left = tx * TILE
                val rw = min(TILE, width - left)
                val start = max(xl, left)
                val end = min(xr, left + rw - 1)
                val tile = ensureTile(layer, tx, ty)
                if (tile != null) {
                    val arr = row(yy, tx)
                    val localStart = start - left
                    val localEnd = end - left
                    if (layer.alphaLock) {
                        for (i in localStart..localEnd) arr[i] = (arr[i] and -0x1000000) or fillRgb
                    } else {
                        java.util.Arrays.fill(arr, localStart, localEnd + 1, fillColor)
                    }
                    tile.setPixels(arr, localStart, rw, localStart, localY, localEnd - localStart + 1, 1)
                }
                tx++
            }
        }

        var minX = ix; var maxX = ix; var minY = iy; var maxY = iy
        var stackArr = IntArray(1024)
        var top = 0
        fun push(xx: Int, yy: Int) {
            if (top + 2 >= stackArr.size) stackArr = stackArr.copyOf(stackArr.size * 2)
            stackArr[top++] = xx; stackArr[top++] = yy
        }

        push(ix, iy)
        while (top > 0) {
            val yy = stackArr[--top]
            val xx = stackArr[--top]
            val seedTx = xx / TILE
            val seedArr = row(yy, seedTx)
            val seedIdx = xx - seedTx * TILE
            if (seedIdx !in seedArr.indices || !matches(seedArr[seedIdx])) continue
            // Expand left across tile boundaries using cached rows.
            var curTx = seedTx
            var arr = seedArr
            var idx = seedIdx
            while (true) {
                while (idx > 0 && matches(arr[idx - 1])) idx--
                if (idx == 0 && curTx > 0) {
                    val prev = row(yy, curTx - 1)
                    if (prev.isNotEmpty() && matches(prev[prev.size - 1])) {
                        curTx--; arr = prev; idx = prev.size - 1; continue
                    }
                }
                break
            }
            val xl = curTx * TILE + idx
            // Expand right across tile boundaries.
            curTx = seedTx; arr = seedArr; idx = seedIdx
            while (true) {
                while (idx < arr.size - 1 && matches(arr[idx + 1])) idx++
                if (idx == arr.size - 1) {
                    val nextStart = (curTx + 1) * TILE
                    if (nextStart < width) {
                        val next = row(yy, curTx + 1)
                        if (next.isNotEmpty() && matches(next[0])) {
                            curTx++; arr = next; idx = 0; continue
                        }
                    }
                }
                break
            }
            val xr = curTx * TILE + idx
            writeSpan(yy, xl, xr)
            if (xl < minX) minX = xl
            if (xr > maxX) maxX = xr
            if (yy < minY) minY = yy
            if (yy > maxY) maxY = yy
            var ny = yy - 1
            while (ny <= yy + 1) {
                if (ny in 0 until height) {
                    var k = xl
                    while (k <= xr) {
                        val tx = k / TILE
                        val rowArr = row(ny, tx)
                        val left = tx * TILE
                        val startLocal = k - left
                        val endLocal = min(xr, left + rowArr.size - 1) - left
                        var i = startLocal
                        var runStart = -1
                        while (i <= endLocal) {
                            if (matches(rowArr[i])) {
                                if (runStart < 0) runStart = left + i
                            } else if (runStart >= 0) {
                                push(runStart, ny)
                                runStart = -1
                            }
                            i++
                        }
                        if (runStart >= 0) push(runStart, ny)
                        k = left + endLocal + 1
                    }
                }
                ny += 2
            }
        }
        val cmd = commitCapture() ?: return false
        layer.revision++
        push(cmd)
        onDirty?.invoke(minX, minY, maxX + 1, maxY + 1, false)
        return true
    }

    /** Top composite colour at a canvas point, or null when fully transparent. */
    @Synchronized
    fun pick(x: Float, y: Float): Rgba? {
        val ix = x.toInt().coerceIn(0, width - 1)
        val iy = y.toInt().coerceIn(0, height - 1)
        var r = 0; var g = 0; var b = 0; var a = 0f
        for (layer in layers) {
            if (!layer.visible || layer.opacity <= 0f) continue
            val px = layerPixel(layer, ix, iy)
            val pa = Color.alpha(px) / 255f * layer.opacity
            if (pa <= 0f) continue
            val outA = pa + a * (1f - pa)
            if (outA <= 0f) continue
            r = ((Color.red(px) * pa + r * a * (1f - pa)) / outA).toInt()
            g = ((Color.green(px) * pa + g * a * (1f - pa)) / outA).toInt()
            b = ((Color.blue(px) * pa + b * a * (1f - pa)) / outA).toInt()
            a = outA
        }
        if (a <= 0f) return null
        return Rgba(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255), (a * 255f).toInt().coerceIn(0, 255))
    }

    // --- selection ---
    /** Clear pixels inside [path] on the active layer as one undo step. */
    @Synchronized
    fun clearSelection(path: Path, bounds: RectF): Boolean {
        val layer = active() ?: return false
        if (!layer.visible) return false
        val r = RectF(bounds).apply { intersect(0f, 0f, width.toFloat(), height.toFloat()) }
        if (r.isEmpty) return false
        var touched = false
        val tx0 = floor(r.left / TILE).toInt().coerceIn(0, tilesX - 1)
        val tx1 = floor((r.right - 0.001f) / TILE).toInt().coerceIn(0, tilesX - 1)
        val ty0 = floor(r.top / TILE).toInt().coerceIn(0, tilesY - 1)
        val ty1 = floor((r.bottom - 0.001f) / TILE).toInt().coerceIn(0, tilesY - 1)
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val tile = ensureTile(layer, tx, ty) ?: continue
            val c = Canvas(tile)
            c.save()
            c.translate(-(tx * TILE).toFloat(), -(ty * TILE).toFloat())
            c.clipPath(path)
            c.drawColor(0, PorterDuff.Mode.CLEAR)
            c.restore()
            touched = true
        }
        if (!touched) return false
        val cmd = commitCapture() ?: return false
        layer.revision++
        push(cmd)
        onDirty?.invoke(r.left.toInt(), r.top.toInt(), ceil(r.right).toInt(), ceil(r.bottom).toInt(), false)
        return true
    }

    private var liftActive = false
    private var liftLayerId = -1
    private var liftPath: Path? = null
    private var liftBounds: RectF = RectF()

    /**
     * Lift the active layer's pixels inside [path] into a transparent bitmap of [bounds] size,
     * leaving a transparent hole. The operation is committed by [finishLift] or cancelled by
     * [cancelLift]. Only the touched tiles are captured, so undo costs O(touched tiles).
     */
    @Synchronized
    fun liftSelection(path: Path, bounds: RectF): Bitmap? {
        val layer = active() ?: return null
        if (!layer.visible || liftActive) return null
        val r = RectF(bounds).apply { intersect(0f, 0f, width.toFloat(), height.toFloat()) }
        val bw = ceil(r.width()).toInt()
        val bh = ceil(r.height()).toInt()
        if (bw <= 0 || bh <= 0) return null
        val bmp = try { Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888) } catch (_: Throwable) { return null }
        val c = Canvas(bmp)
        c.save()
        c.translate(-r.left, -r.top)
        c.clipPath(path)
        if (layer.baseColor != 0) {
            val bp = Paint().apply { color = layer.baseColor }
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bp)
        }
        val tx0 = floor(r.left / TILE).toInt().coerceIn(0, tilesX - 1)
        val tx1 = floor((r.right - 0.001f) / TILE).toInt().coerceIn(0, tilesX - 1)
        val ty0 = floor(r.top / TILE).toInt().coerceIn(0, tilesY - 1)
        val ty1 = floor((r.bottom - 0.001f) / TILE).toInt().coerceIn(0, tilesY - 1)
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val tile = layer.tiles[ty * tilesX + tx] ?: loadTileNow(layer, tx, ty) ?: continue
            if (!tile.isRecycled) c.drawBitmap(tile, (tx * TILE).toFloat(), (ty * TILE).toFloat(), null)
        }
        c.restore()
        // Clear the source pixels (captures the old tiles).
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val tile = ensureTile(layer, tx, ty) ?: continue
            val tc = Canvas(tile)
            tc.save()
            tc.translate(-(tx * TILE).toFloat(), -(ty * TILE).toFloat())
            tc.clipPath(path)
            tc.drawColor(0, PorterDuff.Mode.CLEAR)
            tc.restore()
        }
        liftActive = true
        liftLayerId = layer.id
        liftPath = path
        liftBounds = r
        onDirty?.invoke(r.left.toInt(), r.top.toInt(), ceil(r.right).toInt(), ceil(r.bottom).toInt(), false)
        return bmp
    }

    /** Place a lifted bitmap back at [matrix] (bitmap-local to canvas transform), committing the move. */
    @Synchronized
    fun finishLift(bitmap: Bitmap, matrix: Matrix): Boolean {
        if (!liftActive) return false
        val layer = layerById(liftLayerId)
        if (layer == null) { cancelLift(bitmap); return false }
        val m = Matrix(matrix)
        val out = RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
        m.mapRect(out)
        val r = RectF(out).apply { intersect(0f, 0f, width.toFloat(), height.toFloat()) }
        if (!r.isEmpty) {
            val tx0 = floor(r.left / TILE).toInt().coerceIn(0, tilesX - 1)
            val tx1 = floor((r.right - 0.001f) / TILE).toInt().coerceIn(0, tilesX - 1)
            val ty0 = floor(r.top / TILE).toInt().coerceIn(0, tilesY - 1)
            val ty1 = floor((r.bottom - 0.001f) / TILE).toInt().coerceIn(0, tilesY - 1)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                if (layer.alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
            for (ty in ty0..ty1) for (tx in tx0..tx1) {
                val tile = ensureTile(layer, tx, ty) ?: continue
                val c = Canvas(tile)
                c.save()
                c.translate(-(tx * TILE).toFloat(), -(ty * TILE).toFloat())
                c.drawBitmap(bitmap, m, paint)
                c.restore()
            }
        }
        bitmap.recycle()
        liftActive = false
        liftPath = null
        val cmd = commitCapture()
        if (cmd != null) {
            layer.revision++
            push(cmd)
        }
        onDirty?.invoke(0, 0, width, height, true)
        return true
    }

    @Synchronized
    fun cancelLift(bitmap: Bitmap) {
        if (!liftActive) { bitmap.recycle(); return }
        bitmap.recycle()
        liftActive = false
        liftPath = null
        layerById(liftLayerId)?.let { l -> l.revision++ }
        revertCapture()
        onDirty?.invoke(0, 0, width, height, true)
    }

    // --- advanced selection & texture operations ---

    private fun clippedSelectionBounds(bounds: RectF): RectF? {
        val r = RectF(bounds)
        r.intersect(0f, 0f, width.toFloat(), height.toFloat())
        return r.takeIf { it.width() > 0f && it.height() > 0f }
    }

    private fun selectionBitmap(layer: PLayer, path: Path, r: RectF): Bitmap? {
        val bw = ceil(r.width()).toInt().coerceAtLeast(1)
        val bh = ceil(r.height()).toInt().coerceAtLeast(1)
        val bmp = runCatching { Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        val c = Canvas(bmp)
        c.save()
        c.translate(-r.left, -r.top)
        c.clipPath(path)
        if (layer.baseColor != 0) {
            val bp = Paint().apply { color = layer.baseColor }
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bp)
        }
        val tx0 = floor(r.left / TILE).toInt().coerceIn(0, tilesX - 1)
        val tx1 = floor((r.right - 0.001f) / TILE).toInt().coerceIn(0, tilesX - 1)
        val ty0 = floor(r.top / TILE).toInt().coerceIn(0, tilesY - 1)
        val ty1 = floor((r.bottom - 0.001f) / TILE).toInt().coerceIn(0, tilesY - 1)
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val tile = layer.tiles[ty * tilesX + tx] ?: loadTileNow(layer, tx, ty) ?: continue
            if (!tile.isRecycled) c.drawBitmap(tile, (tx * TILE).toFloat(), (ty * TILE).toFloat(), null)
        }
        c.restore()
        return bmp
    }

    private fun clearLayerPath(layer: PLayer, path: Path, r: RectF) {
        val tx0 = floor(r.left / TILE).toInt().coerceIn(0, tilesX - 1)
        val tx1 = floor((r.right - 0.001f) / TILE).toInt().coerceIn(0, tilesX - 1)
        val ty0 = floor(r.top / TILE).toInt().coerceIn(0, tilesY - 1)
        val ty1 = floor((r.bottom - 0.001f) / TILE).toInt().coerceIn(0, tilesY - 1)
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val tile = ensureTile(layer, tx, ty) ?: continue
            val tc = Canvas(tile)
            tc.save()
            tc.translate(-(tx * TILE).toFloat(), -(ty * TILE).toFloat())
            tc.clipPath(path)
            tc.drawColor(0, PorterDuff.Mode.CLEAR)
            tc.restore()
        }
    }

    /**
     * Move or copy the selected pixels from the active layer into a fresh layer above [above]
     * (or at the very back when [toBack] is true), leaving the source intact when [copy] is true.
     */
    @Synchronized
    fun selectionToNewLayer(path: Path, bounds: RectF, copy: Boolean, above: Boolean, toBack: Boolean, name: String): Boolean {
        if (layers.size >= PaintItem.MAX_LAYERS) return false
        val source = active() ?: return false
        if (!source.visible) return false
        val r = clippedSelectionBounds(bounds) ?: return false
        val bmp = selectionBitmap(source, path, r) ?: return false
        val sourceIndex = layers.indexOf(source)
        val newLayer = PLayer(nextLayerId(), name, true, 1f, "normal", false, false, 0)
        val tx0 = floor(r.left / TILE).toInt().coerceIn(0, tilesX - 1)
        val tx1 = floor((r.right - 0.001f) / TILE).toInt().coerceIn(0, tilesX - 1)
        val ty0 = floor(r.top / TILE).toInt().coerceIn(0, tilesY - 1)
        val ty1 = floor((r.bottom - 0.001f) / TILE).toInt().coerceIn(0, tilesY - 1)
        val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val tile = runCatching { Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888) }.getOrNull() ?: continue
            val c = Canvas(tile)
            c.drawBitmap(bmp, r.left - tx * TILE, r.top - ty * TILE, drawPaint)
            newLayer.tiles[ty * tilesX + tx] = tile
        }
        bmp.recycle()
        var pixelCmd: Cmd? = null
        if (!copy) {
            clearLayerPath(source, path, r)
            pixelCmd = commitCapture()
        }
        val at = when {
            toBack -> 0
            above -> layers.size
            else -> (sourceIndex + 1).coerceAtMost(layers.size)
        }
        val insert = InsertLayerCmd(newLayer, at)
        insert.redo()
        activeId = newLayer.id
        val cmds = listOfNotNull(pixelCmd, insert)
        if (cmds.size == 1) push(cmds[0]) else push(CompositeCmd(cmds))
        onDirty?.invoke(0, 0, width, height, true)
        return true
    }

    /** Keep only pixels inside [path] on the active layer, clearing everything outside it. */
    @Synchronized
    fun cropLayerToSelection(path: Path, bounds: RectF): Boolean {
        val layer = active() ?: return false
        if (!layer.visible) return false
        val r = clippedSelectionBounds(bounds) ?: return false
        val oldTiles = HashMap(layer.tiles)
        val sourceFile = layer.sourceFile
        val baseColor = layer.baseColor
        val hadContent = oldTiles.isNotEmpty() || sourceFile != null || baseColor != 0
        if (!hadContent) return false
        // Rebuild only the tiles that can contain the selection: crop discards everything
        // outside it, so decoding/materializing the rest of a lazy or huge layer is wasted
        // work. The old full state is kept by ReplaceLayerStateCmd for undo/redo.
        val leftPad = (r.left - 1f).coerceAtLeast(0f)
        val topPad = (r.top - 1f).coerceAtLeast(0f)
        val rightPad = (r.right + 1f).coerceAtMost(width.toFloat())
        val bottomPad = (r.bottom + 1f).coerceAtMost(height.toFloat())
        val tx0 = floor(leftPad / TILE).toInt().coerceIn(0, tilesX - 1)
        val tx1 = floor((rightPad - 0.001f) / TILE).toInt().coerceIn(0, tilesX - 1)
        val ty0 = floor(topPad / TILE).toInt().coerceIn(0, tilesY - 1)
        val ty1 = floor((bottomPad - 0.001f) / TILE).toInt().coerceIn(0, tilesY - 1)
        val newTiles = HashMap<Int, Bitmap>()
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val key = ty * tilesX + tx
            val oldTile = oldTiles[key]?.takeIf { !it.isRecycled }
            var decoded: Bitmap? = null
            var source = oldTile
            if (source == null && sourceFile != null) {
                decoded = decodeTile(layer, tx, ty, sourceFile)
                source = decoded
            }
            if (source == null && baseColor == 0) continue
            val fresh = runCatching { Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888) }.getOrNull()
            if (fresh == null) {
                runCatching { decoded?.recycle() }
                continue
            }
            val c = Canvas(fresh)
            if (source != null) c.drawBitmap(source, 0f, 0f, null) else fresh.eraseColor(baseColor)
            runCatching { decoded?.recycle() }
            c.save()
            c.translate(-(tx * TILE).toFloat(), -(ty * TILE).toFloat())
            c.clipOutPath(path)
            c.drawColor(0, PorterDuff.Mode.CLEAR)
            c.restore()
            newTiles[key] = fresh
        }
        val cmd = ReplaceLayerStateCmd(
            layerId = layer.id,
            beforeTiles = oldTiles,
            beforeBase = baseColor,
            beforeSourceFile = sourceFile,
            beforeSourceWidth = layer.sourceWidth,
            beforeSourceHeight = layer.sourceHeight,
            beforeMaterialized = layer.materialized,
            beforePreview = layer.preview,
            beforePreviewStale = layer.previewStale || layer.previewPending,
            beforePreviewRemoved = HashSet(layer.previewRemoved),
            afterTiles = newTiles,
            afterBase = 0,
            afterSourceFile = null,
            afterSourceWidth = 0,
            afterSourceHeight = 0,
            afterMaterialized = true,
            afterPreview = null,
            afterPreviewStale = false,
            afterPreviewRemoved = HashSet(),
        )
        cmd.redo()
        layer.revision++
        push(cmd)
        onDirty?.invoke(0, 0, width, height, true)
        return true
    }

    // --- draw path / shape fill (used by the shape tool) ---
    @Synchronized
    fun drawShape(path: Path, bounds: RectF, fillColor: Rgba?, strokeColor: Rgba, strokeWidth: Float): Boolean {
        val layer = active() ?: return false
        if (!layer.visible) return false
        val r = RectF(bounds).apply { inset(-strokeWidth, -strokeWidth); intersect(0f, 0f, width.toFloat(), height.toFloat()) }
        if (r.isEmpty) return false
        val tx0 = floor(r.left / TILE).toInt().coerceIn(0, tilesX - 1)
        val tx1 = floor((r.right - 0.001f) / TILE).toInt().coerceIn(0, tilesX - 1)
        val ty0 = floor(r.top / TILE).toInt().coerceIn(0, tilesY - 1)
        val ty1 = floor((r.bottom - 0.001f) / TILE).toInt().coerceIn(0, tilesY - 1)
        val fill = fillColor?.let {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.argb(it.a, it.r, it.g, it.b)
                if (layer.alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.strokeWidth = strokeWidth.coerceAtLeast(1f)
            color = Color.argb(strokeColor.a, strokeColor.r, strokeColor.g, strokeColor.b)
            if (layer.alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        }
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val tile = ensureTile(layer, tx, ty) ?: continue
            val c = Canvas(tile)
            c.save()
            c.translate(-(tx * TILE).toFloat(), -(ty * TILE).toFloat())
            fill?.let { c.drawPath(path, it) }
            c.drawPath(path, stroke)
            c.restore()
        }
        val cmd = commitCapture() ?: return false
        layer.revision++
        push(cmd)
        onDirty?.invoke(r.left.toInt(), r.top.toInt(), ceil(r.right).toInt(), ceil(r.bottom).toInt(), false)
        return true
    }

    // --- saving ---
    /**
     * Copy a layer's tile map for an off-lock reader. Tiles are immutable by convention except the
     * fresh COW tiles of an in-progress stroke/lift, so those few mutable tiles are copied here.
     */
    private fun snapshotTiles(layer: PLayer): HashMap<Int, Bitmap> {
        if (capture.isEmpty()) return HashMap(layer.tiles)
        val out = HashMap<Int, Bitmap>(layer.tiles.size)
        for ((key, bmp) in layer.tiles) {
            if (capture.containsKey(captureKey(layer.id, key)) && !bmp.isRecycled) {
                val copy = runCatching { bmp.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
                out[key] = copy ?: bmp
            } else {
                out[key] = bmp
            }
        }
        return out
    }

    @Synchronized
    fun snapshot(ensurePreviews: Boolean = false): PaintSnapshot {
        val out = ArrayList<PaintLayerSnapshot>(layers.size)
        for (l in layers) {
            if (ensurePreviews && (l.previewStale || l.previewPending || l.previewRemoved.isNotEmpty())) patchAllLoadedTiles(l)
            val fullTiles = l.tiles.size >= tilesX * tilesY && l.sourceFile != null
            out.add(
                PaintLayerSnapshot(
                    l.id, l.name, l.visible, l.opacity, l.blend, l.alphaLock, l.clipped, l.reference,
                    width, height, l.baseColor, TILE, tilesX, snapshotTiles(l), l.revision,
                    l.revision != l.savedRevision,
                    sourceFile = if (l.sourceFile != null && !fullTiles) l.sourceFile else null,
                    fullTiles = fullTiles,
                    preview = l.preview,
                ),
            )
        }
        return PaintSnapshot(out, revision)
    }

    private class CompositeSnapshot(
        val layers: List<PaintLayerSnapshot>,
        val sources: Map<Int, java.io.FileInputStream>,
    ) {
        fun close() {
            for (s in sources.values) runCatching { s.close() }
        }
    }

    /**
     * Freeze metadata, tile references and open file descriptors for a lazy layer's source PNG
     * while holding the engine lock. The descriptors keep the source readable even if a racing
     * save adopts and deletes the old temp file; compositing then runs entirely off-lock.
     */
    @Synchronized
    private fun snapshotForComposite(): CompositeSnapshot {
        val out = ArrayList<PaintLayerSnapshot>(layers.size)
        val sources = HashMap<Int, java.io.FileInputStream>()
        try {
            for (l in layers) {
                val tiles = snapshotTiles(l)
                val fullTiles = tiles.size >= tilesX * tilesY && l.sourceFile != null
                val src = if (l.sourceFile != null && !fullTiles) l.sourceFile else null
                if (src != null && l.visible && l.opacity > 0f && !l.reference) {
                    runCatching { java.io.FileInputStream(src) }.getOrNull()?.let { sources[l.id] = it }
                }
                out.add(
                    PaintLayerSnapshot(
                        l.id, l.name, l.visible, l.opacity, l.blend, l.alphaLock, l.clipped, l.reference,
                        width, height, l.baseColor, TILE, tilesX, tiles, l.revision,
                        l.revision != l.savedRevision,
                        sourceFile = src,
                        fullTiles = fullTiles,
                    ),
                )
            }
        } catch (t: Throwable) {
            for (s in sources.values) runCatching { s.close() }
            throw t
        }
        return CompositeSnapshot(out, sources)
    }

    fun encodeSnapshot(snap: PaintSnapshot, dir: File, previous: List<PaintLayer>? = null): List<PaintLayer>? {
        val out = ArrayList<PaintLayer>(snap.layers.size)
        val created = ArrayList<File>()
        val oldById = previous?.associateBy { it.id }.orEmpty()
        try {
            for (l in snap.layers) {
                val prev = oldById[l.id]
                val full = l.fullTiles || l.tileMap.isNotEmpty() || l.sourceFile != null
                val outW = if (full) l.width else 1
                val outH = if (full) l.height else 1
                // Unchanged layers reuse their already-encoded PNG file instead of re-encoding
                // a full canvas bitmap every autosave tick.
                if (!l.dirty && prev != null && prev.image.file.isFile && prev.image.width == outW && prev.image.height == outH) {
                    out.add(
                        PaintLayer(
                            l.id, l.name, l.visible, l.opacity.toDouble(), l.blend,
                            prev.image,
                            l.alphaLock, l.clipped, l.reference,
                        ),
                    )
                    continue
                }
                val file = File.createTempFile("paintlayer", ".png", dir)
                created.add(file)
                val ok = writeLayerPng(l, file)
                if (!ok) {
                    file.delete()
                    for (x in created) x.delete()
                    return null
                }
                out.add(
                    PaintLayer(
                        l.id, l.name, l.visible, l.opacity.toDouble(), l.blend,
                        ImageData(file, outW, outH),
                        l.alphaLock, l.clipped, l.reference,
                    ),
                )
            }
        } catch (_: Throwable) {
            for (x in created) x.delete()
            return null
        }
        return out
    }

    private fun writeLayerPng(l: PaintLayerSnapshot, file: File): Boolean {
        return try {
            if (!l.fullTiles && l.sourceFile == null && l.tileMap.isEmpty()) {
                val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                bmp.setPixel(0, 0, l.baseColor)
                FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bmp.recycle()
                return true
            }
            val needsSource = !l.fullTiles && l.sourceFile != null
            val full: Bitmap
            if (needsSource) {
                // The untouched pixels live in the layer's source PNG; decode it once (mutable)
                // and paint the edited tiles over it, so lazily loaded layers never lose pixels.
                val decoded0 = runCatching {
                    BitmapFactory.decodeFile(l.sourceFile!!.path, BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                        inMutable = true
                    })
                }.getOrNull()
                val decoded = if (decoded0 != null && !decoded0.isMutable) {
                    val copy = runCatching { decoded0.copy(Bitmap.Config.ARGB_8888, true) }.getOrNull()
                    decoded0.recycle()
                    copy
                } else decoded0
                if (decoded == null || decoded.width != l.width || decoded.height != l.height) {
                    decoded?.recycle()
                    return false
                }
                full = decoded
            } else {
                full = Bitmap.createBitmap(l.width, l.height, Bitmap.Config.ARGB_8888)
                if (l.baseColor != 0) Canvas(full).drawColor(l.baseColor)
            }
            val c = Canvas(full)
            // Loaded tiles are exact replacements for their source region (the untouched pixels
            // live in the decoded source). Replace rather than src-over them: drawing an identical
            // semi-transparent tile over itself would double-blend alpha and corrupt the saved layer.
            val tilePaint = if (needsSource) Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) } else null
            for ((key, tile) in l.tileMap) {
                if (tile.isRecycled) continue
                val tx = key % l.tilesX; val ty = key / l.tilesX
                c.drawBitmap(tile, (tx * TILE).toFloat(), (ty * TILE).toFloat(), tilePaint)
            }
            FileOutputStream(file).use { full.compress(Bitmap.CompressFormat.PNG, 100, it) }
            full.recycle()
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun snapshotXfer(blend: String, cache: HashMap<String, PorterDuffXfermode>): PorterDuffXfermode? {
        if (blend == "normal") return null
        return cache.getOrPut(blend) {
            PorterDuffXfermode(
                when (blend) {
                    "multiply" -> PorterDuff.Mode.MULTIPLY
                    "screen" -> PorterDuff.Mode.SCREEN
                    "overlay" -> PorterDuff.Mode.OVERLAY
                    "darken" -> PorterDuff.Mode.DARKEN
                    "lighten" -> PorterDuff.Mode.LIGHTEN
                    "add" -> PorterDuff.Mode.ADD
                    else -> PorterDuff.Mode.SRC_OVER
                },
            )
        }
    }

    /**
     * Decode a lazy layer's source PNG straight to the export scale (never above it) from the
     * snapshot's open descriptor. Retries at a coarser sample under memory pressure instead of
     * failing the export; missing tiles can then be drawn from this one transient bitmap rather
     * than materializing every layer's full-resolution tile grid.
     */
    private fun decodeSnapshotSource(
        layer: PaintLayerSnapshot,
        stream: java.io.FileInputStream?,
        outW: Int,
        outH: Int,
    ): Bitmap? {
        if (stream == null) return null
        val maxSrc = max(layer.width, layer.height).coerceAtLeast(1)
        val maxOut = max(outW, outH).coerceAtLeast(1)
        var sample = 1
        while (true) {
            val next = sample * 2
            if (next > maxSrc || maxSrc / next < maxOut) break
            sample = next
        }
        while (true) {
            runCatching { stream.channel.position(0L) }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            val bmp = runCatching { BitmapFactory.decodeFileDescriptor(stream.fd, null, opts) }.getOrNull()
            if (bmp != null) return bmp
            if (sample >= maxSrc) return null
            sample = (sample * 2).coerceAtMost(maxSrc)
        }
    }

    private fun drawSnapshotLayerContent(
        canvas: Canvas,
        layer: PaintLayerSnapshot,
        snap: CompositeSnapshot,
        clip: RectF,
        outW: Int,
        outH: Int,
        raw: Boolean,
        mask: Boolean,
        xferCache: HashMap<String, PorterDuffXfermode>,
    ) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        when {
            mask -> {
                paint.alpha = 255
                paint.xfermode = xferDstIn
            }
            raw -> {
                paint.alpha = 255
                paint.xfermode = null
            }
            else -> {
                paint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255).toInt()
                paint.xfermode = snapshotXfer(layer.blend, xferCache)
            }
        }
        if (layer.baseColor != 0) {
            val basePaint = Paint(Paint.FILTER_BITMAP_FLAG)
            basePaint.alpha = paint.alpha
            basePaint.xfermode = paint.xfermode
            basePaint.color = layer.baseColor
            canvas.drawRect(clip.left, clip.top, clip.right, clip.bottom, basePaint)
        }
        val tileSize = layer.tileSize
        val tiles = layer.tileMap
        val fullRect = RectF(0f, 0f, layer.width.toFloat(), layer.height.toFloat())
        if (layer.sourceFile != null && !layer.fullTiles) {
            val src = decodeSnapshotSource(layer, snap.sources[layer.id], outW, outH)
            if (src != null) {
                canvas.save()
                canvas.clipRect(clip)
                for (key in tiles.keys) {
                    val tx = key % layer.tilesX
                    val ty = key / layer.tilesX
                    val left = (tx * tileSize).toFloat()
                    val top = (ty * tileSize).toFloat()
                    val right = min(left + tileSize, layer.width.toFloat())
                    val bottom = min(top + tileSize, layer.height.toFloat())
                    if (right > left && bottom > top) canvas.clipOutRect(left, top, right, bottom)
                }
                canvas.drawBitmap(src, null, fullRect, paint)
                canvas.restore()
                src.recycle()
            }
        }
        for ((key, tile) in tiles) {
            if (tile.isRecycled) continue
            val tx = key % layer.tilesX
            val ty = key / layer.tilesX
            val left = (tx * tileSize).toFloat()
            val top = (ty * tileSize).toFloat()
            if (left >= clip.right || top >= clip.bottom) continue
            if (left + tile.width <= clip.left || top + tile.height <= clip.top) continue
            canvas.drawBitmap(tile, left, top, paint)
        }
    }

    private fun drawSnapshotLayers(
        canvas: Canvas,
        snap: CompositeSnapshot,
        clip: RectF,
        outW: Int,
        outH: Int,
    ) {
        val layers = snap.layers
        val xferCache = HashMap<String, PorterDuffXfermode>()
        for (index in layers.indices) {
            val layer = layers[index]
            if (!layer.visible || layer.opacity <= 0f || layer.reference) continue
            if (layer.clipped) {
                var base: PaintLayerSnapshot? = null
                for (i in index - 1 downTo 0) {
                    val candidate = layers[i]
                    if (!candidate.clipped && !candidate.reference) {
                        base = candidate
                        break
                    }
                }
                if (base == null || !base.visible || base.opacity <= 0f) continue
                val outerPaint = Paint(Paint.FILTER_BITMAP_FLAG)
                outerPaint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255).toInt()
                outerPaint.xfermode = snapshotXfer(layer.blend, xferCache)
                val saved = canvas.saveLayer(clip, outerPaint)
                drawSnapshotLayerContent(canvas, layer, snap, clip, outW, outH, raw = true, mask = false, xferCache = xferCache)
                drawSnapshotLayerContent(canvas, base, snap, clip, outW, outH, raw = true, mask = true, xferCache = xferCache)
                canvas.restoreToCount(saved)
            } else {
                drawSnapshotLayerContent(canvas, layer, snap, clip, outW, outH, raw = false, mask = false, xferCache = xferCache)
            }
        }
    }

    /**
     * Flatten visible artwork layers over [paperColor] for sharing/export, capped to [maxSide] on
     * the longer edge. Freezes a COW snapshot + source descriptors under a short lock and decodes
     * lazy sources at output scale one at a time off-lock, so exporting an 8K painting no longer
     * materializes every layer's full-resolution tile grid or blocks drawing/input. Reference
     * layers are editor-only and never part of the bitmap.
     */
    fun renderCompositeBitmap(maxSide: Int, paperColor: Int = Color.WHITE): Bitmap? {
        val snap = snapshotForComposite()
        try {
            val cap = maxSide.coerceAtLeast(1)
            val longSide = maxOf(width, height).coerceAtLeast(1)
            val scale = minOf(1.0, cap.toDouble() / longSide.toDouble())
            val outW = (width * scale).roundToInt().coerceIn(1, cap)
            val outH = (height * scale).roundToInt().coerceIn(1, cap)
            val bmp = runCatching { Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
            return try {
                val canvas = Canvas(bmp)
                canvas.drawColor(paperColor)
                canvas.save()
                canvas.scale(outW.toFloat() / width.toFloat(), outH.toFloat() / height.toFloat())
                drawSnapshotLayers(canvas, snap, RectF(0f, 0f, width.toFloat(), height.toFloat()), outW, outH)
                canvas.restore()
                bmp
            } catch (_: Throwable) {
                bmp.recycle()
                null
            }
        } finally {
            snap.close()
        }
    }

    /**
     * Fast small composite for explorer tiles: uses the cached sampled previews and already
     * loaded tiles instead of decoding full-resolution layers. Call off the main thread.
     */
    @Synchronized
    fun renderPreviewBitmap(wPx: Int, hPx: Int, paperColor: Rgba): Bitmap? {
        val w = wPx.coerceAtLeast(1)
        val h = hPx.coerceAtLeast(1)
        val bmp = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        return runCatching {
            val c = Canvas(bmp)
            c.drawColor(android.graphics.Color.argb(paperColor.a, paperColor.r, paperColor.g, paperColor.b))
            val margin = minOf(w, h) * 0.06
            val scale = minOf((w - 2 * margin) / width.toDouble(), (h - 2 * margin) / height.toDouble()).coerceAtMost(1.0)
            c.save()
            c.translate(
                (margin + (w - 2 * margin - width * scale) / 2.0).toFloat(),
                (margin + (h - 2 * margin - height * scale) / 2.0).toFloat(),
            )
            c.scale(scale.toFloat(), scale.toFloat())
            // Explicitly prefer sampled previews (and loaded tiles for new layers); a thumbnail
            // must never materialize or request full-resolution tiles.
            drawLayers(c, RectF(0f, 0f, width.toFloat(), height.toFloat()), includeReference = false, scale = 0f)
            c.restore()
            bmp
        }.getOrElse {
            bmp.recycle()
            null
        }
    }

    /**
     * Called after a successful save: mark current revisions clean only if nothing changed meanwhile.
     * When newer edits landed during encoding, the snapshot is still a valid checkpoint: layers
     * whose revision is unchanged since the snapshot are marked clean and changed/new layers stay
     * dirty for the next autosave, so one racing edit does not throw away the whole encode.
     */
    fun markSaved(snap: PaintSnapshot): Boolean {
        if (snap.revision == revision) {
            savedRevision = snap.revision
            for (sl in snap.layers) layerById(sl.id)?.savedRevision = sl.revision
            onChange?.invoke()
            return true
        }
        for (sl in snap.layers) {
            val layer = layerById(sl.id) ?: continue
            if (layer.revision == sl.revision) layer.savedRevision = sl.revision
        }
        onChange?.invoke()
        return false
    }

    val busy: Boolean get() = strokeActive || liftActive

    fun isDirty(): Boolean = revision != savedRevision

    fun markClean() { savedRevision = revision }

    /**
     * Point the engine's lazy layers at the freshly saved PNG files (called after a successful save
     * before the old temp files are deleted), so tiles loaded later still have a live source.
     */
    @Synchronized
    fun adoptSavedLayers(saved: List<PaintLayer>) {
        val byId = saved.associateBy { it.id }
        for (l in layers) {
            val img = byId[l.id]?.image ?: continue
            if (l.sourceFile == null) continue
            if (img.width <= 1 || img.height <= 1) {
                // A solid placeholder supersedes a full image only if everything is already in memory.
                if (l.tiles.size >= tilesX * tilesY) {
                    closeDecoder(l)
                    l.sourceFile = null
                    l.materialized = true
                }
                continue
            }
            closeDecoder(l)
            l.sourceFile = img.file
            l.sourceWidth = img.width
            l.sourceHeight = img.height
            l.sourceGen = nextSourceGen++
        }
    }

    /** Release decoders/previews and stop background tile work once the editor closes. */
    @Synchronized
    fun close() {
        if (closed) return
        if (strokeActive) cancelStroke()
        closed = true
        clearStampCache()
        clearSmudgeState()
        grainTile?.let { runCatching { it.recycle() } }
        grainTile = null
        grainShader = null
        grainKey = ""
        runCatching { tileExecutor.shutdownNow() }
        runCatching { previewExecutor.shutdownNow() }
        pendingDecodes.clear()
        for (l in layers) {
            closeDecoder(l)
            // Let the snapshot/thumbnail jobs finish without recycling a preview under them; GC frees it.
            l.preview = null
        }
        previewCanvasBitmap = null
        previewCanvas = null
        val pooledDecoders = synchronized(bgDecoderLock) {
            val list = bgDecoders.map { it.second }
            bgDecoders.clear()
            list
        }
        for (d in pooledDecoders) runCatching { d.recycle() }
    }

    /** Small previews of each layer for the layer menu, bottom first; safe off the main thread. */
    fun layerThumbnails(maxSide: Int): Map<Int, Bitmap> {
        // Copy-on-write snapshot under the engine lock, then render the previews outside it so
        // opening the layer menu never stalls drawing or input for a long multi-layer stack.
        val snap = snapshot(ensurePreviews = true)
        val scale = min(maxSide.toFloat() / width, maxSide.toFloat() / height)
        val tw = max(1, (width * scale).toInt())
        val th = max(1, (height * scale).toInt())
        val out = HashMap<Int, Bitmap>(snap.layers.size)
        val thumbRect = RectF(0f, 0f, tw.toFloat(), th.toFloat())
        val thumbPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        for (layer in snap.layers) {
            if (layer.tileMap.isEmpty() && layer.baseColor == 0 && layer.preview == null) continue
            val bmp = runCatching { Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888) }.getOrNull() ?: continue
            val c = Canvas(bmp)
            val preview = layer.preview
            if (preview != null && !preview.isRecycled && !layer.fullTiles) {
                if (layer.baseColor != 0) c.drawColor(layer.baseColor)
                c.drawBitmap(preview, null, thumbRect, thumbPaint)
            } else {
                c.scale(tw.toFloat() / width, th.toFloat() / height)
                if (layer.baseColor != 0) c.drawColor(layer.baseColor)
                for ((key, tile) in layer.tileMap) {
                    if (tile.isRecycled) continue
                    val tx = key % layer.tilesX; val ty = key / layer.tilesX
                    c.drawBitmap(tile, (tx * TILE).toFloat(), (ty * TILE).toFloat(), null)
                }
            }
            out[layer.id] = bmp
        }
        return out
    }

    private fun renderLayerBitmap(layer: PLayer): Bitmap? {
        return try {
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            if (layer.baseColor != 0) c.drawColor(layer.baseColor)
            for ((key, tile) in layer.tiles) {
                if (tile.isRecycled) continue
                val tx = key % tilesX; val ty = key / tilesX
                c.drawBitmap(tile, (tx * TILE).toFloat(), (ty * TILE).toFloat(), null)
            }
            bmp
        } catch (_: Throwable) { null }
    }

    private fun layerMemory(layer: PLayer): Long = layer.tiles.size * (TILE.toLong() * TILE * 4L)

    /** Draw a compact live sample for the picker; returns a small Bitmap. */
    fun brushPreview(brush: String, color: Rgba, w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w.coerceAtLeast(8), h.coerceAtLeast(8), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val preset = PaintBrushes.of(brush)
        val ink = Color.argb(color.a, color.r, color.g, color.b)
        val path = Path()
        path.moveTo(w * 0.07f, h * 0.58f)
        path.cubicTo(w * 0.28f, h * 0.12f, w * 0.46f, h * 0.9f, w * 0.62f, h * 0.46f)
        path.cubicTo(w * 0.74f, h * 0.14f, w * 0.84f, h * 0.66f, w * 0.93f, h * 0.4f)
        val size = max(2f, h * 0.30f)
        if (preset.round && preset.texture == 0f) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                this.color = ink
                strokeWidth = size
            }
            c.drawPath(path, p)
            return bmp
        }
        val spacing = max(1f, size * preset.spacing)
        val measure = android.graphics.PathMeasure(path, false)
        val length = measure.length
        var d = 0f
        val pos = floatArrayOf(0f, 0f)
        var seed = preset.id.hashCode().toLong() and 0xFFFFFFFFL
        fun unit(): Float {
            seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL
            return ((seed ushr 8) and 0xFFFF) / 65535f
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        while (d <= length) {
            measure.getPosTan(d, pos, null)
            val t = if (length > 0f) d / length else 0f
            // Show pressure taper across the sample so the slider effect is visible in the menu.
            val pressure = (0.35f + 0.65f * sin(t * Math.PI).toFloat()).coerceIn(0.25f, 1f)
            val radius = size * 0.5f * (1f - preset.pressureSize * 0.55f * (1f - pressure))
            val alpha = (1f - preset.pressureOpacity * 0.95f * (1f - pressure)).coerceIn(0.15f, 1f) * preset.flow
            val rgb = Color.rgb(Color.red(ink), Color.green(ink), Color.blue(ink))
            if (preset.texture > 0f) {
                // A little cluster of grain flecks per step, thinning at the edges and on light pressure.
                val flecks = 3
                for (k in 0..flecks) {
                    val a = (unit() * 6.2831853).toFloat()
                    val r = radius * sqrt(unit()) * 0.85f
                    val grain = (0.35f + 0.65f * unit()) * alpha * (1f - preset.texture * 0.25f)
                    paint.color = Color.argb((Color.alpha(ink) * grain).toInt().coerceIn(1, 255), Color.red(rgb), Color.green(rgb), Color.blue(rgb))
                    c.drawCircle(pos[0] + cos(a) * r, pos[1] + sin(a) * r, max(0.7f, radius * (0.28f + 0.25f * unit())), paint)
                }
            } else if (preset.soft) {
                val steps = 3
                for (k in 1..steps) {
                    val frac = k.toFloat() / steps
                    paint.color = Color.argb((Color.alpha(ink) * alpha / steps).toInt().coerceIn(1, 255), Color.red(rgb), Color.green(rgb), Color.blue(rgb))
                    c.drawCircle(pos[0], pos[1], max(0.6f, radius * frac), paint)
                }
            } else {
                paint.color = Color.argb((Color.alpha(ink) * alpha).toInt().coerceIn(1, 255), Color.red(rgb), Color.green(rgb), Color.blue(rgb))
                c.drawCircle(pos[0], pos[1], max(0.7f, radius), paint)
            }
            d += spacing
        }
        return bmp
    }
}