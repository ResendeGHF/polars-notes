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
    internal val width: Int,
    internal val height: Int,
    internal val baseColor: Int,
    internal val tileSize: Int,
    internal val tilesX: Int,
    internal val tileMap: Map<Int, Bitmap>,
    internal val revision: Long,
    internal val dirty: Boolean,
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

        fun open(item: PaintItem, imageDir: File): PaintEngine? {
            if (item.width !in 1..PaintItem.MAX_SIDE || item.height !in 1..PaintItem.MAX_SIDE) return null
            val engine = PaintEngine(item.width, item.height)
            for (layer in item.layers.take(PaintItem.MAX_LAYERS)) {
                if (!engine.loadLayer(layer)) return null
            }
            if (engine.layers.isEmpty()) return null
            engine.activeId = engine.layers.last().id
            engine.markClean()
            return engine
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
    ) {
        val tiles = HashMap<Int, Bitmap>()
    }

    private class Meta(val name: String, val visible: Boolean, val opacity: Float, val blend: String, val alphaLock: Boolean, val clipped: Boolean)

    private val layers = ArrayList<PLayer>()
    private val tilesX = (width + TILE - 1) / TILE
    private val tilesY = (height + TILE - 1) / TILE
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
    private val tileCanvases = java.util.IdentityHashMap<Bitmap, Canvas>()
    private fun tileCanvas(bmp: Bitmap): Canvas = tileCanvases.getOrPut(bmp) { Canvas(bmp) }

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
        onDirty?.invoke(d.left.toInt(), d.top.toInt(), d.right.toInt(), d.bottom.toInt(), false)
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
                if (next == null) layer.tiles.remove(s.key) else layer.tiles[s.key] = next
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
    }
    private inner class CompositeCmd(val commands: List<Cmd>) : Cmd {
        override val bytes: Long get() = commands.sumOf { it.bytes }
        override fun undo() { for (c in commands.asReversed()) c.undo() }
        override fun redo() { for (c in commands) c.redo() }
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

    fun undo(): Boolean {
        val cmd = undoStack.removeLastOrNull() ?: return false
        cmd.undo()
        redoStack.add(cmd)
        bumpAllTouchedRevisions()
        revision++
        onDirty?.invoke(0, 0, width, height, true)
        onChange?.invoke()
        return true
    }

    fun redo(): Boolean {
        val cmd = redoStack.removeLastOrNull() ?: return false
        cmd.redo()
        undoStack.add(cmd)
        bumpAllTouchedRevisions()
        revision++
        onDirty?.invoke(0, 0, width, height, true)
        onChange?.invoke()
        return true
    }

    private fun bumpAllTouchedRevisions() {
        for (l in layers) l.revision++
    }

    // --- layer loading ---
    private fun loadLayer(layer: PaintLayer): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(layer.image.file.path, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0 || w > PaintItem.MAX_SIDE * 2 || h > PaintItem.MAX_SIDE * 2) return false
        val runtime = PLayer(
            layer.id, layer.name, layer.visible, layer.opacity.toFloat().coerceIn(0f, 1f),
            if (layer.blend in PAINT_BLENDS) layer.blend else "normal",
            layer.alphaLock, layer.clipped, 0,
        )
        if (w == 1 && h == 1) {
            val one = BitmapFactory.decodeFile(layer.image.file.path) ?: return false
            runtime.baseColor = one.getPixel(0, 0)
            one.recycle()
        } else if (w == width && h == height) {
            val decoder = try { BitmapRegionDecoder.newInstance(layer.image.file.path, false) } catch (_: Throwable) { null } ?: return false
            try {
                val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
                for (ty in 0 until tilesY) for (tx in 0 until tilesX) {
                    val left = tx * TILE
                    val top = ty * TILE
                    val rw = min(TILE, width - left)
                    val rh = min(TILE, height - top)
                    val bmp = decoder.decodeRegion(Rect(left, top, left + rw, top + rh), opts)
                    if (bmp != null) runtime.tiles[ty * tilesX + tx] = bmp
                }
            } catch (_: Throwable) {
                for (b in runtime.tiles.values) b.recycle()
                return false
            } finally {
                if (Build.VERSION.SDK_INT >= 31) decoder.recycle() else runCatching { decoder.recycle() }
            }
        } else {
            // A foreign/stale layer at another size: scale it into the canvas once.
            val src = BitmapFactory.decodeFile(layer.image.file.path, BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inSampleSize = sampleFor(max(w, h), max(width, height))
            }) ?: return false
            val full = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            Canvas(full).apply {
                drawBitmap(src, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            src.recycle()
            for (ty in 0 until tilesY) for (tx in 0 until tilesX) {
                val left = tx * TILE; val top = ty * TILE
                val rw = min(TILE, width - left); val rh = min(TILE, height - top)
                runtime.tiles[ty * tilesX + tx] = Bitmap.createBitmap(full, left, top, rw, rh)
            }
            full.recycle()
        }
        layers.add(runtime)
        return true
    }

    private fun sampleFor(srcMin: Int, dstMin: Int): Int {
        var s = 1
        while (srcMin / (s * 2) >= max(1, dstMin / 2)) s *= 2
        return s
    }

    // --- queries ---
    fun layerInfos(): List<PaintLayerInfo> = layers.map {
        PaintLayerInfo(it.id, it.name, it.visible, it.opacity, it.blend, it.alphaLock, it.clipped)
    }

    val activeLayer: PaintLayerInfo? get() = layerById(activeId)?.let {
        PaintLayerInfo(it.id, it.name, it.visible, it.opacity, it.blend, it.alphaLock, it.clipped)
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

    private fun ensureTile(layer: PLayer, tx: Int, ty: Int): Bitmap? {
        if (tx !in 0 until tilesX || ty !in 0 until tilesY) return null
        val key = ty * tilesX + tx
        val old = layer.tiles[key]
        val ck = captureKey(layer.id, key)
        if (!capture.containsKey(ck)) {
            capture[ck] = Swap(layer.id, key, old)
            val fresh = Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888)
            if (old != null) Canvas(fresh).drawBitmap(old, 0f, 0f, null) else fresh.eraseColor(layer.baseColor)
            layer.tiles[key] = fresh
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
        return PixelCmd(swaps, bases)
    }

    private fun discardCapture() {
        capture.clear()
        baseCapture.clear()
    }

    private fun revertCapture() {
        for (s in capture.values) {
            layerById(s.layerId)?.tiles?.let { tiles ->
                val cur = tiles[s.key]
                val restore = s.bitmap
                if (restore == null) tiles.remove(s.key) else tiles[s.key] = restore
                cur?.recycle()
            }
        }
        for ((id, base) in baseCapture) layerById(id)?.baseColor = base
        discardCapture()
    }

    // --- layer operations ---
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

    fun deleteLayer(id: Int): Boolean {
        if (layers.size <= 1) return false
        val index = layers.indexOfFirst { it.id == id }
        if (index < 0) return false
        val layer = layers[index]
        val cmd = DeleteLayerCmd(layer, index)
        cmd.redo()
        if (activeId == id) activeId = layers.getOrNull(index.coerceAtMost(layers.lastIndex))?.id ?: layers.last().id
        push(cmd)
        onDirty?.invoke(0, 0, width, height, true)
        return true
    }

    fun duplicateLayer(id: Int): Int? {
        if (layers.size >= PaintItem.MAX_LAYERS) return null
        val source = layerById(id) ?: return null
        val copy = PLayer(
            nextLayerId(), source.name, source.visible, source.opacity, source.blend, source.alphaLock, source.clipped, source.baseColor,
            revision = revision + 1,
        )
        for ((key, bmp) in source.tiles) copy.tiles[key] = bmp.copy(Bitmap.Config.ARGB_8888, true)
        val at = layers.indexOfFirst { it.id == id } + 1
        val cmd = InsertLayerCmd(copy, at)
        cmd.redo()
        activeId = copy.id
        push(cmd)
        onDirty?.invoke(0, 0, width, height, true)
        return copy.id
    }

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

    fun setLayerClipped(id: Int, on: Boolean): Boolean = changeMeta(id) { it.clipped = on }

    /** Clear a layer's pixels as one undoable edit. */
    fun clearLayer(id: Int): Boolean {
        val layer = layerById(id) ?: return false
        if (layer.tiles.isEmpty() && layer.baseColor == 0) return false
        for (key in layer.tiles.keys.toList()) {
            val tx = key % tilesX
            val ty = key / tilesX
            val tile = ensureTile(layer, tx, ty) ?: continue
            tile.eraseColor(0)
        }
        noteBase(layer)
        layer.baseColor = 0
        val cmd = commitCapture() ?: return false
        commitPixel(layer, cmd)
        return true
    }

    private fun commitPixel(layer: PLayer, cmd: PixelCmd) {
        layer.revision++
        push(cmd)
        onDirty?.invoke(0, 0, width, height, true)
    }

    /** Flip a layer about the canvas centre; one undo step. */
    fun flipLayer(id: Int, horizontal: Boolean): Boolean {
        val layer = layerById(id) ?: return false
        if (layer.tiles.isEmpty() && layer.baseColor == 0) return false
        val src = renderLayerBitmap(layer) ?: return false
        val m = Matrix().apply { if (horizontal) postScale(-1f, 1f, width / 2f, height / 2f) else postScale(1f, -1f, width / 2f, height / 2f) }
        val dst = try { Bitmap.createBitmap(src, 0, 0, width, height, m, true) } catch (_: Throwable) { src.recycle(); return false }
        if (dst !== src) src.recycle()
        // Capture every grid tile's previous bitmap (null included) and install the flipped tiles.
        val oldTiles = HashMap(layer.tiles)
        layer.tiles.clear()
        noteBase(layer)
        layer.baseColor = 0
        for (ty in 0 until tilesY) for (tx in 0 until tilesX) {
            val key = ty * tilesX + tx
            capture[captureKey(layer.id, key)] = Swap(layer.id, key, oldTiles[key])
            val tile = Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888)
            Canvas(tile).drawBitmap(dst, (tx * TILE).toFloat(), (ty * TILE).toFloat(), null)
            layer.tiles[key] = tile
        }
        dst.recycle()
        val cmd = commitCapture()
        if (cmd == null) { layer.baseColor = 0; return false }
        commitPixel(layer, cmd)
        return true
    }

    /** Merge [id] into the layer below it (compositing opacity/visibility/blend), as one undo step. */
    fun mergeDown(id: Int): Boolean {
        val index = layers.indexOfFirst { it.id == id }
        if (index <= 0) return false
        val top = layers[index]
        val bottom = layers[index - 1]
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
    fun drawLayers(canvas: Canvas, clip: RectF) {
        val tx0 = floor(clip.left / TILE).toInt().coerceIn(0, tilesX - 1)
        val tx1 = floor((clip.right - 0.001f) / TILE).toInt().coerceIn(0, tilesX - 1)
        val ty0 = floor(clip.top / TILE).toInt().coerceIn(0, tilesY - 1)
        val ty1 = floor((clip.bottom - 0.001f) / TILE).toInt().coerceIn(0, tilesY - 1)
        for (index in layers.indices) {
            val layer = layers[index]
            if (!layer.visible || layer.opacity <= 0f) continue
            if (layer.clipped) {
                // A clipping mask uses the alpha of the nearest layer below that is itself unclipped.
                val base = layers.subList(0, index).lastOrNull { !it.clipped }
                if (base == null || !base.visible || base.opacity <= 0f) continue
                clipOuterPaint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255).toInt()
                clipOuterPaint.xfermode = blendXfer(layer.blend)
                val saved = canvas.saveLayer(clip, clipOuterPaint)
                drawLayerContent(canvas, layer, clip, tx0, tx1, ty0, ty1, raw = true)
                // DST_IN keeps only the pixels where the base layer is opaque.
                clipMaskPaint.alpha = 255
                clipMaskPaint.xfermode = xferDstIn
                if (base.baseColor != 0) {
                    clipMaskBasePaint.alpha = 255
                    clipMaskBasePaint.xfermode = xferDstIn
                    clipMaskBasePaint.color = base.baseColor
                    canvas.drawRect(clip.left, clip.top, clip.right, clip.bottom, clipMaskBasePaint)
                }
                for (ty in ty0..ty1) for (tx in tx0..tx1) {
                    val tile = base.tiles[ty * tilesX + tx] ?: continue
                    if (tile.isRecycled) continue
                    canvas.drawBitmap(tile, (tx * TILE).toFloat(), (ty * TILE).toFloat(), clipMaskPaint)
                }
                canvas.restoreToCount(saved)
            } else {
                drawLayerContent(canvas, layer, clip, tx0, tx1, ty0, ty1, raw = false)
            }
        }
    }

    private fun drawLayerContent(
        canvas: Canvas,
        layer: PLayer,
        clip: RectF,
        tx0: Int,
        tx1: Int,
        ty0: Int,
        ty1: Int,
        raw: Boolean,
    ) {
        val paint = if (raw) layerRawPaint else layerPaintScratch
        if (raw) {
            paint.alpha = 255
            paint.xfermode = null
        } else {
            paint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255).toInt()
            paint.xfermode = blendXfer(layer.blend)
        }
        if (layer.baseColor != 0) {
            val basePaint = layerBasePaintScratch
            basePaint.alpha = paint.alpha
            basePaint.xfermode = paint.xfermode
            basePaint.color = layer.baseColor
            // alpha for flat colour is carried in its alpha channel & paint alpha
            canvas.drawRect(clip.left, clip.top, clip.right, clip.bottom, basePaint)
        }
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val tile = layer.tiles[ty * tilesX + tx] ?: continue
            if (tile.isRecycled) continue
            val left = (tx * TILE).toFloat()
            val top = (ty * TILE).toFloat()
            canvas.drawBitmap(tile, left, top, paint)
        }
    }

    /** Pixels of one layer at a point (unpremultiplied interpretation of Android's ARGB int). */
    private fun layerPixel(layer: PLayer, x: Int, y: Int): Int {
        if (x !in 0 until width || y !in 0 until height) return 0
        val tx = x / TILE; val ty = y / TILE
        val tile = layer.tiles[ty * tilesX + tx] ?: return layer.baseColor
        if (tile.isRecycled) return layer.baseColor
        val px = x - tx * TILE; val py = y - ty * TILE
        return tile.getPixel(px, py)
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
            val canvas = tileCanvas(tile)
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
        flushDirty()
        strokeX = strokeSmoothX; strokeY = strokeSmoothY
        strokePressure = p
    }

    @Synchronized
    fun strokeEnd() {
        if (!strokeActive) return
        val layerId = strokeLayerId
        strokeActive = false
        clearStampCache()
        clearSmudgeState()
        val layer = layerById(layerId)
        if (layer != null) {
            val cmd = commitCapture()
            if (cmd != null) {
                layer.revision++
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
        clearStampCache()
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

    private fun clearStampCache() {
        for (i in stampBitmaps.indices) {
            stampBitmaps[i]?.let { runCatching { it.recycle() } }
            stampBitmaps[i] = null
        }
        stampKey = ""
        stampKeySize = Float.NaN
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
        for (i in smudgePatches.indices) {
            smudgePatches[i] = null
            smudgeSeeded[i] = false
        }
        smudgeCarry.fill(0f)
    }

    /** Seed each mirror's carried patch from the pixels under the pen at touch-down. */
    private fun beginSmudge(layer: PLayer, cx: Float, cy: Float) {
        val dim = ceil(strokeSize).toInt().coerceAtLeast(3)
        if (smudgeFresh.size != dim * dim) smudgeFresh = IntArray(dim * dim)
        smudgeDim = dim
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
        val softness = when {
            strokeBrush.soft -> 1f
            strokeBrush.grainStroke || strokeBrush.texture > 0.45f -> 0.7f
            else -> 0.28f
        }
        val texture = strokeBrush.texture.coerceIn(0f, 1f)
        val seed = strokeBrush.id.hashCode()
        val r2 = radius * radius
        val col0 = max(0, floor(x - radius - left).toInt())
        val col1 = min(dim - 1, ceil(x + radius - left).toInt())
        val row0 = max(0, floor(y - radius - top).toInt())
        val row1 = min(dim - 1, ceil(y + radius - top).toInt())
        var changed = false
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
                var mask = SmudgeMath.edgeMask(sqrt(d2) / radius, softness)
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
                }
            }
        }
        if (!changed) return
        writeLayerRect(layer, left, top, dim, dim, fresh)
        markDirty(
            max(0, left), max(0, top),
            min(width, left + dim), min(height, top + dim),
        )
    }

    /** Copy a canvas-space rectangle from [layer] into [out] ([w]×[h], ARGB ints, zero outside). */
    private fun readLayerRect(layer: PLayer, left: Int, top: Int, w: Int, h: Int, out: IntArray) {
        java.util.Arrays.fill(out, 0, w * h, 0)
        val yStart = max(0, top)
        val yEnd = min(height, top + h)
        if (yStart >= yEnd) return
        val xStart = max(0, left)
        val xEnd = min(width, left + w)
        if (xStart >= xEnd) return
        var y = yStart
        while (y < yEnd) {
            val ty = y / TILE
            val tyOff = y - ty * TILE
            val row = y - top
            var x = xStart
            while (x < xEnd) {
                val tx = x / TILE
                val txOff = x - tx * TILE
                val run = min(xEnd - x, TILE - txOff)
                val tile = layer.tiles[ty * tilesX + tx]
                val dstOff = row * w + (x - left)
                if (tile != null && !tile.isRecycled) {
                    tile.getPixels(out, dstOff, w, txOff, tyOff, run, 1)
                } else if (layer.baseColor != 0) {
                    java.util.Arrays.fill(out, dstOff, dstOff + run, layer.baseColor)
                }
                x += run
            }
            y++
        }
    }

    /** Write a [w]×[h] ARGB rectangle at canvas ([left], [top]) into [layer]'s copy-on-write tiles. */
    private fun writeLayerRect(layer: PLayer, left: Int, top: Int, w: Int, h: Int, pixels: IntArray) {
        val yStart = max(0, top)
        val yEnd = min(height, top + h)
        if (yStart >= yEnd) return
        val xStart = max(0, left)
        val xEnd = min(width, left + w)
        if (xStart >= xEnd) return
        var y = yStart
        while (y < yEnd) {
            val ty = y / TILE
            val tyOff = y - ty * TILE
            val row = y - top
            var x = xStart
            while (x < xEnd) {
                val tx = x / TILE
                val txOff = x - tx * TILE
                val run = min(xEnd - x, TILE - txOff)
                val tile = ensureTile(layer, tx, ty) ?: continue
                val srcOff = row * w + (x - left)
                tile.setPixels(pixels, srcOff, w, txOff, tyOff, run, 1)
                x += run
            }
            y++
        }
    }

    // --- fill / pick ---
    @Synchronized
    fun fill(x: Float, y: Float, color: Rgba): Boolean {
        val layer = active() ?: return false
        if (!layer.visible) return false
        val ix = x.toInt().coerceIn(0, width - 1)
        val iy = y.toInt().coerceIn(0, height - 1)
        val seed = layerPixel(layer, ix, iy)
        val target = Color.argb(color.a, color.r, color.g, color.b)
        if (layer.alphaLock) {
            if (Color.alpha(seed) == 0) return false
        } else if (seed == target) return false
        val n = width * height
        val pixels = IntArray(n)
        // Read the layer into one array: tiles copied row by row.
        for (ty in 0 until tilesY) for (tx in 0 until tilesX) {
            val tile = layer.tiles[ty * tilesX + tx]
            val left = tx * TILE; val top = ty * TILE
            val rw = min(TILE, width - left); val rh = min(TILE, height - top)
            val rows = IntArray(rw * rh)
            if (tile != null && !tile.isRecycled) tile.getPixels(rows, 0, rw, 0, 0, rw, rh)
            else java.util.Arrays.fill(rows, layer.baseColor)
            for (row in 0 until rh) System.arraycopy(rows, row * rw, pixels, (top + row) * width + left, rw)
        }
        if (layer.alphaLock) {
            if (Color.alpha(seed) == 0) return false
            if ((seed and 0x00FFFFFF) == (target and 0x00FFFFFF)) return false
        } else if (seed == target) return false
        val fillColor = if (layer.alphaLock) (target and 0x00FFFFFF) or (seed and -0x1000000) else target
        if (fillColor == seed) return false
        var minX = ix; var maxX = ix; var minY = iy; var maxY = iy
        // Iterative scanline with a growable IntArray stack (x, y pairs).
        var stackArr = IntArray(1024)
        var top = 0
        fun push(xx: Int, yy: Int) {
            if (top + 2 >= stackArr.size) stackArr = stackArr.copyOf(stackArr.size * 2)
            stackArr[top++] = xx; stackArr[top++] = yy
        }
        // After a pixel is written, match must stop seeing it as part of the region. Non-alpha-lock
        // writes the target colour, which differs from seed; alpha-lock preserves each pixel's alpha,
        // so compare the RGB channels against the fill RGB instead (seed RGB == target already returned).
        val fillRgb = fillColor and 0x00FFFFFF
        fun match(px: Int): Boolean = if (layer.alphaLock) {
            Color.alpha(px) != 0 && (px and 0x00FFFFFF) != fillRgb
        } else px == seed
        push(ix, iy)
        while (top > 0) {
            val yy = stackArr[--top]
            val xx = stackArr[--top]
            val rowStart = yy * width
            if (!match(pixels[rowStart + xx])) continue
            var xl = xx
            while (xl > 0 && match(pixels[rowStart + xl - 1])) xl--
            var xr = xx
            while (xr < width - 1 && match(pixels[rowStart + xr + 1])) xr++
            for (k in xl..xr) {
                pixels[rowStart + k] = if (layer.alphaLock) (fillColor and 0x00FFFFFF) or (pixels[rowStart + k] and -0x1000000) else fillColor
            }
            if (xl < minX) minX = xl
            if (xr > maxX) maxX = xr
            if (yy < minY) minY = yy
            if (yy > maxY) maxY = yy
            var ny = yy - 1
            while (ny <= yy + 1) {
                if (ny in 0 until height) {
                    val nr = ny * width
                    var k = xl
                    while (k <= xr) {
                        if (match(pixels[nr + k])) {
                            push(k, ny)
                            // Skip the rest of this contiguous matching run; the span fill handles it.
                            while (k <= xr && match(pixels[nr + k])) k++
                        } else k++
                    }
                }
                ny += 2
            }
        }
        // Write back only the bounding tile rectangle; copy-on-write captures previous tiles.
        val tx0 = minX / TILE; val tx1 = maxX / TILE; val ty0 = minY / TILE; val ty1 = maxY / TILE
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val tile = ensureTile(layer, tx, ty) ?: continue
            val left = tx * TILE; val topY = ty * TILE
            val rw = min(TILE, width - left); val rh = min(TILE, height - topY)
            val rows = IntArray(rw * rh)
            for (row in 0 until rh) System.arraycopy(pixels, (topY + row) * width + left, rows, row * rw, rw)
            tile.setPixels(rows, 0, rw, 0, 0, rw, rh)
        }
        val cmd = commitCapture() ?: return false
        layer.revision++
        push(cmd)
        onDirty?.invoke(minX, minY, maxX + 1, maxY + 1, false)
        return true
    }

    /** Top composite colour at a canvas point, or null when fully transparent. */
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
            val tile = layer.tiles[ty * tilesX + tx] ?: continue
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
            val tile = layer.tiles[ty * tilesX + tx] ?: continue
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
    fun cropLayerToSelection(path: Path, bounds: RectF): Boolean {
        val layer = active() ?: return false
        if (!layer.visible) return false
        val r = clippedSelectionBounds(bounds) ?: return false
        // A flat background colour lives outside tiles; materialize it first so crop can punch holes.
        if (layer.baseColor != 0) {
            for (ty in 0 until tilesY) for (tx in 0 until tilesX) ensureTile(layer, tx, ty)
            noteBase(layer)
            layer.baseColor = 0
        }
        for ((key, tile) in layer.tiles.toList()) {
            if (tile.isRecycled) continue
            val tx = key % tilesX
            val ty = key / tilesX
            val c = Canvas(tile)
            c.save()
            c.translate(-(tx * TILE).toFloat(), -(ty * TILE).toFloat())
            c.clipOutPath(path)
            c.drawColor(0, PorterDuff.Mode.CLEAR)
            c.restore()
        }
        val cmd = commitCapture() ?: return false
        layer.revision++
        push(cmd)
        onDirty?.invoke(0, 0, width, height, true)
        return true
    }

    /**
     * Add a new layer above the active one filled with a procedural [kind] texture in [color]
     * (bounded by [selectionPath] when given). Layer [opacity] and [blend] make it easy to place
     * as an overlay/multiply texture over a drawing; clipping-mask can then trim it to the art below.
     */
    fun addTextureLayer(
        kind: PaintTextureKind,
        color: Rgba,
        scale: Float,
        opacity: Float,
        blend: String,
        name: String,
        selectionPath: Path? = null,
        selectionBounds: RectF? = null,
    ): Int? {
        if (layers.size >= PaintItem.MAX_LAYERS) return null
        val sourceIndex = layers.indexOfFirst { it.id == activeId }.takeIf { it >= 0 } ?: (layers.size - 1)
        val newLayer = PLayer(
            nextLayerId(), name, true, opacity.coerceIn(0f, 1f),
            if (blend in PAINT_BLENDS) blend else "normal", false, false, 0,
        )
        val region = selectionBounds?.let { clippedSelectionBounds(it) } ?: RectF(0f, 0f, width.toFloat(), height.toFloat())
        val tx0 = floor(region.left / TILE).toInt().coerceIn(0, tilesX - 1)
        val tx1 = floor((region.right - 0.001f) / TILE).toInt().coerceIn(0, tilesX - 1)
        val ty0 = floor(region.top / TILE).toInt().coerceIn(0, tilesY - 1)
        val ty1 = floor((region.bottom - 0.001f) / TILE).toInt().coerceIn(0, tilesY - 1)
        val argb = Color.argb(color.a.coerceIn(0, 255), color.r.coerceIn(0, 255), color.g.coerceIn(0, 255), color.b.coerceIn(0, 255))
        val safeScale = scale.coerceIn(0.4f, 8f)
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val tile = runCatching { Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888) }.getOrNull() ?: continue
            val c = Canvas(tile)
            c.save()
            c.translate(-(tx * TILE).toFloat(), -(ty * TILE).toFloat())
            if (selectionPath != null) c.clipPath(selectionPath)
            val left = tx * TILE
            val top = ty * TILE
            drawTexturePattern(c, kind, argb, safeScale, left, top, min(width, left + TILE), min(height, top + TILE))
            c.restore()
            newLayer.tiles[ty * tilesX + tx] = tile
        }
        if (newLayer.tiles.isEmpty()) return null
        val insert = InsertLayerCmd(newLayer, (sourceIndex + 1).coerceIn(0, layers.size))
        insert.redo()
        activeId = newLayer.id
        push(insert)
        onDirty?.invoke(0, 0, width, height, true)
        return newLayer.id
    }

    private fun texHash(x: Int, y: Int, seed: Int): Int {
        var h = x * 374761393 + y * 668265263 + seed * 1274126177
        h = (h xor (h ushr 13)) * 1274126177
        return h xor (h ushr 16)
    }

    private fun drawTexturePattern(canvas: Canvas, kind: PaintTextureKind, color: Int, scale: Float, left: Int, top: Int, right: Int, bottom: Int) {
        val rgb = color and 0x00FFFFFF
        val baseAlpha = Color.alpha(color).coerceAtLeast(1)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.color = rgb
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = rgb
        }
        fun alpha(base: Int) = (baseAlpha * base.coerceIn(0, 255) / 255).coerceIn(1, 255)
        val lf = left.toFloat(); val tf = top.toFloat(); val rf = right.toFloat(); val bf = bottom.toFloat()
        when (kind) {
            PaintTextureKind.PAPER -> {
                val step = 13f * scale
                val ix0 = floor(lf / step).toInt(); val ix1 = floor(rf / step).toInt()
                val iy0 = floor(tf / step).toInt(); val iy1 = floor(bf / step).toInt()
                for (iy in iy0..iy1) for (ix in ix0..ix1) {
                    val h = texHash(ix, iy, 11)
                    if ((h and 3) == 0) continue
                    val ox = (ix + 0.5f) * step + (((h ushr 4) and 31) / 31f - 0.5f) * step * 0.8f
                    val oy = (iy + 0.5f) * step + (((h ushr 10) and 31) / 31f - 0.5f) * step * 0.8f
                    val len = (1.0f + ((h ushr 16) and 7) / 3f) * scale
                    stroke.strokeWidth = max(0.8f, 1.1f * scale)
                    stroke.alpha = alpha(22 + ((h ushr 20) and 63))
                    val horiz = ((h ushr 18) and 1) == 0
                    if (horiz) canvas.drawLine(ox - len, oy, ox + len, oy, stroke)
                    else canvas.drawLine(ox, oy - len, ox, oy + len, stroke)
                }
            }
            PaintTextureKind.CANVAS -> {
                val step = 11f * scale
                val ix0 = floor(lf / step).toInt(); val ix1 = floor(rf / step).toInt()
                val iy0 = floor(tf / step).toInt(); val iy1 = floor(bf / step).toInt()
                for (ix in ix0..ix1) {
                    val h = texHash(ix, 0, 21)
                    stroke.strokeWidth = (1.1f + ((h and 3) * 0.35f)) * scale
                    stroke.alpha = alpha(70 + (h ushr 4 and 70))
                    canvas.drawLine(ix * step, tf, ix * step, bf, stroke)
                }
                for (iy in iy0..iy1) {
                    val h = texHash(0, iy, 27)
                    stroke.strokeWidth = (1.1f + ((h and 3) * 0.35f)) * scale
                    stroke.alpha = alpha(55 + (h ushr 4 and 70))
                    canvas.drawLine(lf, iy * step, rf, iy * step, stroke)
                }
            }
            PaintTextureKind.LINEN -> {
                val step = 8f * scale
                val ix0 = floor(lf / step).toInt(); val ix1 = floor(rf / step).toInt()
                val iy0 = floor(tf / step).toInt(); val iy1 = floor(bf / step).toInt()
                for (ix in ix0..ix1) {
                    val h = texHash(ix, 3, 31)
                    stroke.strokeWidth = max(0.7f, 1.0f * scale)
                    stroke.alpha = alpha(60 + (h and 80))
                    canvas.drawLine(ix * step, tf, ix * step, bf, stroke)
                }
                for (iy in iy0..iy1) {
                    val h = texHash(4, iy, 37)
                    stroke.strokeWidth = max(0.7f, 1.0f * scale)
                    stroke.alpha = alpha(50 + (h and 70))
                    canvas.drawLine(lf, iy * step, rf, iy * step, stroke)
                }
            }
            PaintTextureKind.NOISE -> {
                val step = 5f * scale
                val ix0 = floor(lf / step).toInt(); val ix1 = floor(rf / step).toInt()
                val iy0 = floor(tf / step).toInt(); val iy1 = floor(bf / step).toInt()
                for (iy in iy0..iy1) for (ix in ix0..ix1) {
                    val h = texHash(ix, iy, 41)
                    if ((h and 7) > 2) continue
                    val ox = (ix + ((h ushr 4) and 15) / 15f) * step
                    val oy = (iy + ((h ushr 8) and 15) / 15f) * step
                    fill.alpha = alpha(40 + ((h ushr 12) and 110))
                    canvas.drawCircle(ox, oy, max(0.7f, scale * (0.8f + ((h ushr 16) and 3) * 0.35f)), fill)
                }
            }
            PaintTextureKind.DOTS -> {
                val step = 20f * scale
                val ix0 = floor(lf / step).toInt(); val ix1 = floor(rf / step).toInt()
                val iy0 = floor(tf / step).toInt(); val iy1 = floor(bf / step).toInt()
                fill.alpha = alpha(170)
                for (iy in iy0..iy1) for (ix in ix0..ix1) {
                    val ox = (ix + 0.5f) * step
                    val oy = (iy + 0.5f) * step
                    canvas.drawCircle(ox, oy, 3.2f * scale, fill)
                }
            }
            PaintTextureKind.STRIPES -> {
                val spacing = 22f * scale
                stroke.strokeWidth = spacing * 0.34f
                stroke.alpha = alpha(150)
                var c = floor((lf - bf) / spacing) * spacing
                val cEnd = rf - tf
                while (c <= cEnd) {
                    canvas.drawLine(c + tf, tf, c + bf, bf, stroke)
                    c += spacing
                }
            }
            PaintTextureKind.CROSSHATCH -> {
                val spacing = 20f * scale
                stroke.strokeWidth = max(1f, 1.5f * scale)
                stroke.alpha = alpha(105)
                var c = floor((lf - bf) / spacing) * spacing
                val cEnd = rf - tf
                while (c <= cEnd) {
                    canvas.drawLine(c + tf, tf, c + bf, bf, stroke)
                    c += spacing
                }
                c = floor((lf + tf) / spacing) * spacing
                val cEnd2 = rf + bf
                while (c <= cEnd2) {
                    canvas.drawLine(c - tf, tf, c - bf, bf, stroke)
                    c += spacing
                }
            }
            PaintTextureKind.HEX -> {
                val r = 20f * scale
                val dx = (kotlin.math.sqrt(3.0).toFloat()) * r
                val dy = 1.5f * r
                val path = Path()
                stroke.strokeWidth = max(1f, 1.6f * scale)
                stroke.alpha = alpha(135)
                var row = floor(tf / dy).toInt() - 1
                val lastRow = floor(bf / dy).toInt() + 1
                while (row <= lastRow) {
                    val cy = row * dy
                    val shift = if ((row and 1) == 0) 0f else dx / 2f
                    var col = floor((lf - shift) / dx).toInt() - 1
                    val lastCol = floor((rf - shift) / dx).toInt() + 1
                    while (col <= lastCol) {
                        val cx = col * dx + shift
                        if (cx + r >= lf && cx - r <= rf && cy + r >= tf && cy - r <= bf) {
                            path.rewind()
                            for (k in 0 until 6) {
                                val a = Math.toRadians(-90.0 + 60.0 * k)
                                val px = cx + r * kotlin.math.cos(a).toFloat()
                                val py = cy + r * kotlin.math.sin(a).toFloat()
                                if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
                            }
                            path.close()
                            canvas.drawPath(path, stroke)
                        }
                        col++
                    }
                    row++
                }
            }
            PaintTextureKind.GRID -> {
                val step = 24f * scale
                val ix0 = floor(lf / step).toInt(); val ix1 = floor(rf / step).toInt()
                val iy0 = floor(tf / step).toInt(); val iy1 = floor(bf / step).toInt()
                for (ix in ix0..ix1) {
                    val major = ix % 5 == 0
                    stroke.strokeWidth = (if (major) 3f else 1.4f) * scale
                    stroke.alpha = alpha(if (major) 180 else 100)
                    canvas.drawLine(ix * step, tf, ix * step, bf, stroke)
                }
                for (iy in iy0..iy1) {
                    val major = iy % 5 == 0
                    stroke.strokeWidth = (if (major) 3f else 1.4f) * scale
                    stroke.alpha = alpha(if (major) 180 else 100)
                    canvas.drawLine(lf, iy * step, rf, iy * step, stroke)
                }
            }
        }
    }

    // --- draw path / shape fill (used by the shape tool) ---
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
    @Synchronized
    fun snapshot(): PaintSnapshot {
        val out = ArrayList<PaintLayerSnapshot>(layers.size)
        for (l in layers) {
            out.add(
                PaintLayerSnapshot(
                    l.id, l.name, l.visible, l.opacity, l.blend, l.alphaLock, l.clipped,
                    width, height, l.baseColor, TILE, tilesX, HashMap(l.tiles), l.revision,
                    l.revision != l.savedRevision,
                ),
            )
        }
        return PaintSnapshot(out, revision)
    }

    fun encodeSnapshot(snap: PaintSnapshot, dir: File, previous: List<PaintLayer>? = null): List<PaintLayer>? {
        val out = ArrayList<PaintLayer>(snap.layers.size)
        val created = ArrayList<File>()
        val oldById = previous?.associateBy { it.id }.orEmpty()
        try {
            for (l in snap.layers) {
                val prev = oldById[l.id]
                // Unchanged layers reuse their already-encoded PNG file instead of re-encoding
                // a full canvas bitmap every autosave tick.
                if (!l.dirty && prev != null && prev.image.file.isFile && prev.image.width == (if (l.tileMap.isEmpty()) 1 else l.width) &&
                    prev.image.height == (if (l.tileMap.isEmpty()) 1 else l.height)
                ) {
                    out.add(
                        PaintLayer(
                            l.id, l.name, l.visible, l.opacity.toDouble(), l.blend,
                            prev.image,
                            l.alphaLock, l.clipped,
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
                        ImageData(file, if (l.tileMap.isEmpty()) 1 else l.width, if (l.tileMap.isEmpty()) 1 else l.height),
                        l.alphaLock, l.clipped,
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
            if (l.tileMap.isEmpty()) {
                val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                bmp.setPixel(0, 0, l.baseColor)
                FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bmp.recycle()
                true
            } else {
                val full = Bitmap.createBitmap(l.width, l.height, Bitmap.Config.ARGB_8888)
                val c = Canvas(full)
                if (l.baseColor != 0) c.drawColor(l.baseColor)
                for ((key, tile) in l.tileMap) {
                    val tx = key % l.tilesX; val ty = key / l.tilesX
                    c.drawBitmap(tile, (tx * TILE).toFloat(), (ty * TILE).toFloat(), null)
                }
                FileOutputStream(file).use { full.compress(Bitmap.CompressFormat.PNG, 100, it) }
                full.recycle()
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Flatten all visible layers over [paperColor] for sharing/export, capped to [maxSide] on the
     * longer edge. Drawing references are an editor-only overlay and are never part of this bitmap.
     * Call off the main thread when the painting is large.
     */
    @Synchronized
    fun renderCompositeBitmap(maxSide: Int, paperColor: Int = Color.WHITE): Bitmap? {
        val cap = maxSide.coerceAtLeast(1)
        val longSide = maxOf(width, height).coerceAtLeast(1)
        val scale = minOf(1.0, cap.toDouble() / longSide.toDouble())
        val outW = (width * scale).roundToInt().coerceIn(1, cap)
        val outH = (height * scale).roundToInt().coerceIn(1, cap)
        val bmp = runCatching { Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        return runCatching {
            val canvas = Canvas(bmp)
            canvas.drawColor(paperColor)
            canvas.save()
            canvas.scale(outW.toFloat() / width.toFloat(), outH.toFloat() / height.toFloat())
            drawLayers(canvas, RectF(0f, 0f, width.toFloat(), height.toFloat()))
            canvas.restore()
            bmp
        }.getOrElse {
            bmp.recycle()
            null
        }
    }

    /** Called after a successful save: mark current revisions clean only if nothing changed meanwhile. */
    fun markSaved(snap: PaintSnapshot): Boolean {
        if (snap.revision != revision) return false
        savedRevision = snap.revision
        for (sl in snap.layers) layerById(sl.id)?.savedRevision = sl.revision
        onChange?.invoke()
        return true
    }

    val busy: Boolean get() = strokeActive || liftActive

    fun isDirty(): Boolean = revision != savedRevision

    fun markClean() { savedRevision = revision }

    /** Release nothing global; engine tiles are ordinary GC-managed bitmaps, kept until the editor closes. */
    fun close() {
        if (strokeActive) cancelStroke()
    }

    /** Small previews of each layer for the layer menu, bottom first; safe off the main thread. */
    fun layerThumbnails(maxSide: Int): Map<Int, Bitmap> {
        // Copy-on-write snapshot under the engine lock, then render the previews outside it.
        val snap = snapshot()
        val scale = min(maxSide.toFloat() / width, maxSide.toFloat() / height)
        val tw = max(1, (width * scale).toInt())
        val th = max(1, (height * scale).toInt())
        val out = HashMap<Int, Bitmap>(snap.layers.size)
        for (layer in snap.layers) {
            if (layer.tileMap.isEmpty() && layer.baseColor == 0) continue
            val bmp = runCatching { Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888) }.getOrNull() ?: continue
            val c = Canvas(bmp)
            c.scale(tw.toFloat() / width, th.toFloat() / height)
            if (layer.baseColor != 0) c.drawColor(layer.baseColor)
            for ((key, tile) in layer.tileMap) {
                if (tile.isRecycled) continue
                val tx = key % layer.tilesX; val ty = key / layer.tilesX
                c.drawBitmap(tile, (tx * TILE).toFloat(), (ty * TILE).toFloat(), null)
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