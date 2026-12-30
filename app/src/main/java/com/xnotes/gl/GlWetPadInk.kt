package com.xnotes.gl

import android.opengl.GLES30
import android.util.Log
import com.xnotes.core.geometry.Rect
import com.xnotes.core.infinite.InkPass
import com.xnotes.core.infinite.ItemMesher
import com.xnotes.core.infinite.MeshPart
import com.xnotes.core.infinite.PixelRect
import com.xnotes.core.infinite.WetDamage
import com.xnotes.core.model.Rgba
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The stroke under the pen, drawn into the front buffer.
 *
 * The buffer is the one being scanned out, so a present may only touch pixels it is about to put
 * back correctly. That is the whole shape of this class: work out the damage, rebuild every pixel
 * of it from geometry, and put it down in one blit. Nothing is copied forward and nothing
 * accumulates, so a tail that retracts is not a special case.
 *
 * Ink is antialiased by a multisampled buffer the size of the damage, because the fragment shader
 * emits flat colour and no config with the mutable-render-buffer bit has samples of its own. The
 * resolve is a blit with identical source and destination rectangles, which is the form GLES3
 * allows out of a multisampled read.
 *
 * ### Threads
 *
 * The main thread owns the queue and the session; the render thread owns every GL object and never
 * reads the model. What crosses is the view baked at pen down and triangles that were built
 * before they were handed over. The viewport cannot move while a stroke is down, which is what lets
 * the session be baked once.
 */
class GlWetPadInk {

    /** Everything a present needs from the main thread, baked at pen down and never revisited. */
    private class Session(
        /** Counts up per stroke, so a batch can say which view it was meshed through. */
        val serial: Long,
        val scrollX: Double,
        val scrollY: Double,
        val zoom: Double,
        val width: Int,
        val height: Int,
        /** Where the stroke is allowed to show, in view pixels: a page's paper, or the surface. */
        val clip: PixelRect,
    )

    /** Triangles or raw capsule slices handed over to the pad thread. */
    private class Batch(
        val serial: Long,
        val parts: List<MeshPart>?,
        val meshWork: (() -> List<MeshPart>)?,
        val capsuleSlice: ItemMesher.RibbonSlice?,
        val capsuleColor: Rgba?,
        val settled: Boolean,
    )

    /** An uploaded slice with the pixels it can reach, so a present that misses it can skip it. */
    private class Piece(val slice: BufferSlice, val bounds: PixelRect?, val pass: InkPass, val color: Rgba)

    /** One viewport-space capsule segment with its pixel bounding box for damage culling. */
    private class CapsuleSeg(
        val x0: Float, val y0: Float, val r0: Float,
        val x1: Float, val y1: Float, val r1: Float,
        val r: Byte, val g: Byte, val b: Byte, val a: Byte,
        val left: Int, val top: Int, val right: Int, val bottom: Int,
    )

    /** Minimal growable int list, avoiding boxed allocations in the capsule spatial buckets. */
    private class IntBag(initialCapacity: Int = 8) {
        var data = IntArray(initialCapacity)
        var size = 0
        fun add(value: Int) {
            if (size == data.size) data = data.copyOf(data.size * 2)
            data[size++] = value
        }
    }

    /** A multisampled scratch pair (FBO + resolve FBO) kept for reuse across presents/strokes. */
    private class ScratchTarget(
        val fbo: Int,
        val fboRb: Int,
        val resolveFbo: Int,
        val resolveRb: Int,
        val w: Int,
        val h: Int,
        val samples: Int,
    ) {
        val bytes: Long get() = w.toLong() * h * 4L * (1L + samples)
    }

    private val pending = ConcurrentLinkedQueue<Batch>()

    /** Whether a tail or run batch is still waiting for a present (main thread). */
    val hasPending: Boolean get() = !pending.isEmpty()

    @Volatile
    private var session: Session? = null

    /**
     * The session [end] put down, kept so a stroke starting on the same view can pick it up.
     *
     * Volatile because the pad drops it from whichever thread queued the release that wipes it.
     */
    @Volatile
    private var frozen: Session? = null

    /** Serials handed out, read and written on the main thread only. */
    private var serials = 0L

    // --- render thread ---

    private var current: Session? = null
    private var contextGen = -1
    private var ink: InkShader? = null
    private var capsuleShader: CapsuleShader? = null

    private val runs = GeometryStore()
    private val runPieces = ArrayList<Piece>()

    private val tail = GeometryStore(orphanOnClear = true, initialVertices = 1024, initialIndices = 3072)
    private var tailPieces: List<Piece> = emptyList()

    private val capsuleRuns = ArrayList<CapsuleSeg>()
    private val capsuleTail = ArrayList<CapsuleSeg>()

    /** Spatial hash of settled capsule-run indices by view-pixel cell, for damage-local draws. */
    private val capsuleCells = HashMap<Long, IntBag>()
    private var capsuleStamp = IntArray(32)
    private var capsuleStampGen = 0

    private var scratch: ScratchTarget? = null
    private val scratchPool = ArrayList<ScratchTarget>()

    /** Smallest scratch this stroke may use, and the largest bucket it has asked for, per axis. */
    private var floorW = SCRATCH_MIN
    private var floorH = SCRATCH_MIN
    private var peakW = SCRATCH_MIN
    private var peakH = SCRATCH_MIN

    private val damage = PixelRect()
    private val lastTail = PixelRect()

    /** The union of every damage this stroke has had, which is what the handover captures. */
    private val strokeBox = PixelRect()

    /** What the last present drew, in view pixels, for the debug readout. */
    @Volatile
    var lastDamage = ""
        private set

    /**
     * Every pixel this stroke has put ink on, in view pixels, read from the main thread.
     *
     * Four numbers rather than a rectangle because the render thread writes them and the handover
     * reads them: each is written once per present and read once per stroke, and a box that is a
     * pixel stale in either direction only widens what gets captured.
     */
    @Volatile
    var boxLeft = 0
        private set

    @Volatile
    var boxTop = 0
        private set

    @Volatile
    var boxRight = 0
        private set

    @Volatile
    var boxBottom = 0
        private set

    /** Why the last present drew nothing, for the trace. */
    @Volatile
    var why = ""
        private set

    /**
     * Presents that wrote pixels for the live stroke. Written on the render thread, read on the
     * main thread: the host watches it to bound a wedged pad to a few frames instead of holding
     * a live stroke invisible for the whole gesture.
     */
    @Volatile
    var drawnPresents = 0L
        private set

    // --- main thread ---

    /**
     * Take the stroke. The view given here is the view the whole stroke is painted through, and
     * [clip] is the only part of the surface it may reach, in view pixels: the paged canvas clips
     * live ink to the paper it is on, and a pen crossing the edge must meet it here too.
     */
    fun begin(
        scrollX: Double,
        scrollY: Double,
        zoom: Double,
        width: Int,
        height: Int,
        clip: PixelRect? = null,
    ): Boolean {
        if (width <= 0 || height <= 0 || !zoom.isFinite() || zoom <= 0.0) return false
        val box = PixelRect(0, 0, width, height)
        if (clip != null) {
            box.set(clip)
            box.clampTo(width, height)
            if (box.isEmpty) return false
        }
        frozen = null
        session = Session(++serials, scrollX, scrollY, zoom, width, height, box)
        return true
    }

    /**
     * Pick the frozen stroke's view back up for a stroke starting on exactly it, so the ink already
     * on the pad stays where it is and this one is laid over the top.
     *
     * Exact equality on every number, because the alternative to being the same view is being a
     * slightly wrong one, and the ink already down cannot be redrawn through the new one.
     */
    fun extend(
        scrollX: Double,
        scrollY: Double,
        zoom: Double,
        width: Int,
        height: Int,
        clip: PixelRect? = null,
    ): Boolean {
        val s = frozen ?: session ?: return false
        if (s.width != width || s.height != height) return false
        if (s.scrollX != scrollX || s.scrollY != scrollY || s.zoom != zoom) return false
        val box = PixelRect(0, 0, width, height)
        if (clip != null) {
            box.set(clip)
            box.clampTo(width, height)
        }
        if (!box.sameAs(s.clip)) return false
        frozen = null
        session = s
        return true
    }

    /** Ribbon that has stopped moving, added to what is already down. */
    fun appendRun(parts: List<MeshPart>) {
        if (parts.isEmpty()) return
        val s = session ?: return
        pending.add(Batch(s.serial, parts, null, null, null, settled = true))
    }

    /** Ribbon that has stopped moving, meshed on the pad thread. */
    fun appendRunAsync(work: () -> List<MeshPart>) {
        val s = session ?: return
        pending.add(Batch(s.serial, null, work, null, null, settled = true))
    }

    /** Settled round-nib ribbon rendered via analytic capsule SDF directly into FBO 0. */
    fun appendCapsules(slice: ItemMesher.RibbonSlice, color: Rgba) {
        val s = session ?: return
        pending.add(Batch(s.serial, null, null, slice, color, settled = true))
    }

    /** The points still in play, replacing whatever was there. */
    fun setTail(parts: List<MeshPart>) {
        val s = session ?: return
        pending.add(Batch(s.serial, parts, null, null, null, settled = false))
    }

    /** The points still in play, meshed on the pad thread only if not superseded before drain. */
    fun setTailAsync(work: () -> List<MeshPart>) {
        val s = session ?: return
        pending.add(Batch(s.serial, null, work, null, null, settled = false))
    }

    /** Moving round-nib tail rendered via analytic capsule SDF directly into FBO 0. */
    fun setTailCapsules(slice: ItemMesher.RibbonSlice, color: Rgba) {
        val s = session ?: return
        pending.add(Batch(s.serial, null, null, slice, color, settled = false))
    }

    fun end() {
        // Not an unconditional swap: ending twice would put the frozen stroke's view down as well,
        // and a stroke that could have joined it would find nothing to join.
        if (session != null) frozen = session
        session = null
    }

    /** Drop both, for a surface that is going away and taking every pixel on it. */
    fun forget() {
        session = null
        frozen = null
    }

    /** Drop only the frozen one, for a wipe: nothing that survives it can be joined. */
    fun forgetFrozen() {
        frozen = null
    }

    /** Whether a stroke is live, so the pad knows whether a beat has anything to do. */
    val active: Boolean get() = session != null

    // --- render thread ---

    fun onContextCreated(gen: Int) {
        contextGen = gen
        ink = try {
            InkShader(gen)
        } catch (e: GlShaderException) {
            Log.e(TAG, "wet pad ink shader unavailable", e)
            null
        }
        capsuleShader = try {
            CapsuleShader(gen)
        } catch (e: GlShaderException) {
            Log.e(TAG, "wet pad capsule shader unavailable", e)
            null
        }
        runs.onContextCreated(gen)
        tail.onContextCreated(gen)
        maxSamples = -1
        scratch = null
        scratchPool.clear()
        capsuleCells.clear()
        capsuleRuns.clear()
        capsuleTail.clear()
        current = null
    }

    /**
     * Paint one present into the bound front buffer, and say whether anything was written.
     *
     * [samples] is what the canvas got for its own surface, so live ink is antialiased to the same
     * standard as the ink it will become.
     */
    fun draw(surfaceW: Int, surfaceH: Int, samples: Int): Boolean {
        val s = session ?: run { why = "no session"; return false }
        val program = ink ?: run { why = "no shader"; return false }
        if (program.contextGen != contextGen) { why = "stale shader"; return false }
        if (s !== current) startSession(s)
        // The view was baked at pen down. A surface that changed size under the stroke would put
        // every pixel somewhere else, so there is nothing to draw that would be right.
        if (surfaceW != s.width || surfaceH != s.height) {
            why = "session ${s.width}x${s.height}"
            return false
        }

        drain(s)
        damage.clampTo(s.clip.left, s.clip.top, s.clip.right, s.clip.bottom)
        if (damage.isEmpty) { why = "no damage, runs=${runPieces.size} tail=${tailPieces.size}"; return false }

        val dw = damage.width
        val dh = damage.height
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glEnable(GLES30.GL_BLEND)

        val caps = capsuleShader
        val hasCapsules = capsuleRuns.isNotEmpty() || capsuleTail.isNotEmpty()
        val hasMeshes = runPieces.isNotEmpty() || tailPieces.isNotEmpty()
        if (hasCapsules && !hasMeshes && caps != null && caps.contextGen == contextGen) {
            // Fast path: analytic capsule SDF directly into FBO 0 with zero offscreen FBOs and zero blits.
            val bottom = surfaceH - damage.bottom
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
            GLES30.glScissor(damage.left, bottom, dw, dh)
            GLES30.glViewport(0, 0, surfaceW, surfaceH)
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            drawCapsules(caps, surfaceW, surfaceH)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)

            lastDamage = "${dw}x$dh"
            strokeBox.union(damage)
            boxLeft = strokeBox.left
            boxTop = strokeBox.top
            boxRight = strokeBox.right
            boxBottom = strokeBox.bottom
            damage.clear()
            drawnPresents++
            return true
        }

        // Separate alpha, unlike the canvas. The canvas draws into an opaque window where the alpha
        // channel is ignored; this is a translucent layer the compositor reads as premultiplied,
        // and the ordinary blend would square the alpha of a sub-pixel stroke and leave its colour
        // too bright for the coverage it claims.
        GLES30.glBlendFuncSeparate(
            GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA,
            GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA,
        )

        val camChunkX = floor(s.scrollX / GeometryStore.CHUNK_SIZE)
        val camChunkY = floor(s.scrollY / GeometryStore.CHUNK_SIZE)
        val camOffX = s.scrollX - camChunkX * GeometryStore.CHUNK_SIZE
        val camOffY = s.scrollY - camChunkY * GeometryStore.CHUNK_SIZE

        if (wantedSamples(samples) < 2) {
            // Direct-to-front-buffer 1x path: scissor and draw straight into FBO 0 with zero
            // offscreen FBOs and zero blits.
            val bottom = surfaceH - damage.bottom
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
            GLES30.glScissor(damage.left, bottom, dw, dh)
            GLES30.glViewport(damage.left, bottom, dw, dh)
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

            program.begin(
                camChunkX, camChunkY, camOffX, camOffY,
                s.zoom, dw.toDouble(), dh.toDouble(),
                damage.left.toDouble(), damage.top.toDouble(),
            )
            drawBuffer(program, runs, runPieces)
            drawBuffer(program, tail, tailPieces)
            program.disableAttributes()
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        } else {
            val tileW = minOf(dw, SCRATCH_MAX)
            val tileH = minOf(dh, SCRATCH_MAX)
            peakW = max(peakW, bucket(tileW))
            peakH = max(peakH, bucket(tileH))
            val sc = ensureScratch(max(peakW, floorW), max(peakH, floorH), samples) ?: return false

            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            var ty = damage.top
            while (ty < damage.bottom) {
                val th = minOf(SCRATCH_MAX, damage.bottom - ty)
                var tx = damage.left
                while (tx < damage.right) {
                    val tw = minOf(SCRATCH_MAX, damage.right - tx)
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sc.fbo)
                    GLES30.glClearColor(0f, 0f, 0f, 0f)
                    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                    GLES30.glViewport(0, 0, tw, th)

                    program.begin(
                        camChunkX, camChunkY, camOffX, camOffY,
                        s.zoom, tw.toDouble(), th.toDouble(),
                        tx.toDouble(), ty.toDouble(),
                    )
                    drawBuffer(program, runs, runPieces)
                    drawBuffer(program, tail, tailPieces)
                    program.disableAttributes()

                    // Out of a multisampled read GLES3 allows one shape of blit: identical rectangles. So the
                    // resolve lands at the twin's origin, and the twin, which carries no such rule, goes to
                    // wherever on the surface the damage tile is.
                    GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, sc.fbo)
                    GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, sc.resolveFbo)
                    GLES30.glBlitFramebuffer(0, 0, tw, th, 0, 0, tw, th, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST)
                    GLES30.glInvalidateFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 1, INVALIDATE_COLOR, 0)

                    // The surface counts up from the bottom and the damage counts down from the top.
                    val bottom = surfaceH - (ty + th)
                    GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, sc.resolveFbo)
                    GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, 0)
                    GLES30.glBlitFramebuffer(
                        0, 0, tw, th,
                        tx, bottom, tx + tw, bottom + th,
                        GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST,
                    )
                    GLES30.glInvalidateFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 1, INVALIDATE_COLOR, 0)
                    tx += tw
                }
                ty += th
            }
        }
        lastDamage = "${dw}x$dh"
        strokeBox.union(damage)
        boxLeft = strokeBox.left
        boxTop = strokeBox.top
        boxRight = strokeBox.right
        boxBottom = strokeBox.bottom
        damage.clear()
        drawnPresents++
        return true
    }

    /** Wipe the whole surface, for the moment the canvas takes the stroke back. */
    fun clearSurface() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
    }

    /** Scissor-clear only the pixels touched by the last stroke, avoiding a full-screen clear. */
    fun clearStrokeBox(surfaceW: Int, surfaceH: Int) {
        val l = strokeBox.left.coerceIn(0, surfaceW)
        val t = strokeBox.top.coerceIn(0, surfaceH)
        val r = strokeBox.right.coerceIn(0, surfaceW)
        val b = strokeBox.bottom.coerceIn(0, surfaceH)
        if (r <= l || b <= t) return
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        GLES30.glScissor(l, surfaceH - b, r - l, b - t)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
    }

    // --- internals ---

    private fun startSession(s: Session) {
        current = s
        floorW = minOf(peakW, SCRATCH_FLOOR_MAX)
        floorH = minOf(peakH, SCRATCH_FLOOR_MAX)
        peakW = SCRATCH_MIN
        peakH = SCRATCH_MIN
        runs.clear()
        tail.clear()
        runPieces.clear()
        tailPieces = emptyList()
        capsuleRuns.clear()
        capsuleTail.clear()
        capsuleCells.clear()
        lastTail.clear()
        damage.clear()
        strokeBox.clear()
        boxLeft = 0
        boxTop = 0
        boxRight = 0
        boxBottom = 0
    }

    /**
     * Take everything the main thread has handed over for *this* stroke, and work out what it
     * dirtied.
     *
     * A present reads the session once and can still be here when the next pen down installs the
     * following one, so a batch says which view it was meshed through rather than being assumed to
     * belong to whatever is being drawn. Anything older is left over from a stroke already handed
     * over; anything newer belongs to a present that has not started yet, and waits for it.
     */
    private fun drain(s: Session) {
        // Coalesce superseded tails: the pointer outruns a present, so most tail batches would
        // be uploaded only to be replaced before anything shows them. Only the newest tail is
        // ever presented; older ones never touched the glass and skip straight to it. Runs all
        // stay: every one of them is shown exactly once.
        var newestTail: Batch? = null
        for (b in pending) {
            if (b.serial == s.serial && !b.settled) newestTail = b
        }
        while (true) {
            val batch = pending.peek() ?: break
            if (batch.serial > s.serial) break
            pending.poll()
            if (batch.serial < s.serial) continue
            if (batch.settled) {
                if (batch.capsuleSlice != null && batch.capsuleColor != null) {
                    addCapsules(batch.capsuleSlice, batch.capsuleColor, s, capsuleRuns, trackTail = false)
                } else {
                    val parts = batch.parts ?: batch.meshWork?.invoke() ?: emptyList()
                    val added = upload(parts, runs, s)
                    if (added.isNotEmpty()) runPieces.addAll(added)
                    for (piece in added) piece.bounds?.let { damage.union(it) }
                }
            } else {
                // Superseded before anything presented it: drop it without paying a mesh or upload.
                if (batch !== newestTail) continue
                if (batch.capsuleSlice != null && batch.capsuleColor != null) {
                    capsuleTail.clear()
                    tail.clear()
                    tailPieces = emptyList()
                    damage.union(lastTail)
                    lastTail.clear()
                    addCapsules(batch.capsuleSlice, batch.capsuleColor, s, capsuleTail, trackTail = true)
                } else {
                    val parts = batch.parts ?: batch.meshWork?.invoke() ?: emptyList()
                    // A degenerate end segment meshes to nothing; keep the last good tail so the tip
                    // never blinks out (explicit clears pass batch.parts = emptyList()).
                    if (batch.meshWork != null && parts.isEmpty()) continue
                    capsuleTail.clear()
                    tail.clear()
                    tailPieces = upload(parts, tail, s)
                    // The tail is rebuilt from scratch and can retract, so where it *was* has to be
                    // repainted as well as where it is.
                    damage.union(lastTail)
                    lastTail.clear()
                    for (piece in tailPieces) {
                        val bounds = piece.bounds ?: continue
                        damage.union(bounds)
                        lastTail.union(bounds)
                    }
                }
            }
        }
    }

    private fun addCapsules(
        slice: ItemMesher.RibbonSlice,
        color: Rgba,
        s: Session,
        out: ArrayList<CapsuleSeg>,
        trackTail: Boolean,
    ) {
        val n = slice.pointCount
        if (n <= 0) return
        val rByte = color.r.toByte()
        val gByte = color.g.toByte()
        val bByte = color.b.toByte()
        val aByte = color.a.toByte()
        val segs = if (n == 1) 1 else n - 1
        for (i in 0 until segs) {
            val j = if (n == 1) 0 else i + 1
            val x0 = ((slice.cx(i) - s.scrollX) * s.zoom).toFloat()
            val y0 = ((slice.cy(i) - s.scrollY) * s.zoom).toFloat()
            val r0 = (slice.hw(i) * s.zoom).toFloat()
            val x1 = ((slice.cx(j) - s.scrollX) * s.zoom).toFloat()
            val y1 = ((slice.cy(j) - s.scrollY) * s.zoom).toFloat()
            val r1 = (slice.hw(j) * s.zoom).toFloat()
            val pad0 = max(r0, 0.5f) + 2f
            val pad1 = max(r1, 0.5f) + 2f
            val left = floor(min(x0 - pad0, x1 - pad1)).toInt()
            val top = floor(min(y0 - pad0, y1 - pad1)).toInt()
            val right = ceil(max(x0 + pad0, x1 + pad1)).toInt()
            val bottom = ceil(max(y0 + pad0, y1 + pad1)).toInt()
            val seg = CapsuleSeg(x0, y0, r0, x1, y1, r1, rByte, gByte, bByte, aByte, left, top, right, bottom)
            if (out === capsuleRuns) {
                indexCapsuleRun(seg, s)
            } else {
                out.add(seg)
            }
            val box = PixelRect(left, top, right, bottom)
            damage.union(box)
            if (trackTail) lastTail.union(box)
        }
    }

    /** Add a settled capsule slice to the cell index so a tail present only visits nearby runs. */
    private fun indexCapsuleRun(seg: CapsuleSeg, s: Session) {
        val idx = capsuleRuns.size
        capsuleRuns.add(seg)
        if (idx >= capsuleStamp.size) {
            var cap = capsuleStamp.size.coerceAtLeast(32)
            while (cap <= idx) cap *= 2
            capsuleStamp = capsuleStamp.copyOf(cap)
        }
        // Clamp to the session clip: anything outside never intersects a damage box, and an
        // enormous zoomed-in radius must not explode into a screen-sized grid insertion.
        val cx0 = maxOf(Math.floorDiv(s.clip.left, CAPSULE_CELL), Math.floorDiv(seg.left, CAPSULE_CELL))
        val cx1 = minOf(Math.floorDiv(s.clip.right - 1, CAPSULE_CELL), Math.floorDiv(seg.right - 1, CAPSULE_CELL))
        val cy0 = maxOf(Math.floorDiv(s.clip.top, CAPSULE_CELL), Math.floorDiv(seg.top, CAPSULE_CELL))
        val cy1 = minOf(Math.floorDiv(s.clip.bottom - 1, CAPSULE_CELL), Math.floorDiv(seg.bottom - 1, CAPSULE_CELL))
        if (cx0 > cx1 || cy0 > cy1) return
        for (cy in cy0..cy1) {
            for (cx in cx0..cx1) {
                capsuleCells.getOrPut(cellKey(cx, cy)) { IntBag() }.add(idx)
            }
        }
    }

    private fun cellKey(cx: Int, cy: Int): Long =
        (cx.toLong() shl 32) xor (cy.toLong() and 0xffffffffL)

    private fun nextCapsuleStamp(): Int {
        capsuleStampGen++
        if (capsuleStampGen <= 0) {
            capsuleStamp.fill(0)
            capsuleStampGen = 1
        }
        return capsuleStampGen
    }

    private fun drawCapsules(shader: CapsuleShader, surfaceW: Int, surfaceH: Int) {
        shader.beginBatch()
        val dl = damage.left
        val dt = damage.top
        val dr = damage.right
        val db = damage.bottom
        if (capsuleRuns.isNotEmpty()) {
            val gen = nextCapsuleStamp()
            val cx0 = Math.floorDiv(dl, CAPSULE_CELL)
            val cx1 = Math.floorDiv(dr - 1, CAPSULE_CELL)
            val cy0 = Math.floorDiv(dt, CAPSULE_CELL)
            val cy1 = Math.floorDiv(db - 1, CAPSULE_CELL)
            for (cy in cy0..cy1) {
                for (cx in cx0..cx1) {
                    val bag = capsuleCells[cellKey(cx, cy)] ?: continue
                    val data = bag.data
                    for (k in 0 until bag.size) {
                        val idx = data[k]
                        if (capsuleStamp[idx] == gen) continue
                        capsuleStamp[idx] = gen
                        val c = capsuleRuns[idx]
                        if (c.right <= dl || c.left >= dr || c.bottom <= dt || c.top >= db) continue
                        shader.push(c.x0, c.y0, c.r0, c.x1, c.y1, c.r1, c.r, c.g, c.b, c.a)
                    }
                }
            }
        }
        for (i in 0 until capsuleTail.size) {
            val c = capsuleTail[i]
            if (c.right <= dl || c.left >= dr || c.bottom <= dt || c.top >= db) continue
            shader.push(c.x0, c.y0, c.r0, c.x1, c.y1, c.r1, c.r, c.g, c.b, c.a)
        }
        shader.flush(surfaceW, surfaceH)
    }

    /** Upload each part and record where it lands, which is both the damage and the cull's box. */
    private fun upload(parts: List<MeshPart>, into: GeometryStore, s: Session): List<Piece> {
        if (parts.isEmpty()) return emptyList()
        val built = ArrayList<Piece>(parts.size)
        for (part in parts) {
            // The pad has no copy of the page, so only self-contained ink lives
            // here: flat triangles. The pencil needs the stencil-consume cover
            // and keeps the ordinary path. Anything else that composites
            // against the page does too.
            if (part.pass != InkPass.OPAQUE) continue
            val slice = into.put(part.mesh, part.color) ?: run {
                Log.i(TAG, "wet pad upload: put failed, mesh verts=${part.mesh.vertexCount} tris=${part.mesh.triangleCount} pass=${part.pass}")
                continue
            }
            val pixels = PixelRect()
            val bounds = boundsOf(part.mesh.positions)
            // No box means nothing may reject it: a part whose bounds will not map is drawn every
            // present rather than dropped from all of them.
            val mapped = bounds != null &&
                WetDamage.map(bounds, s.scrollX, s.scrollY, s.zoom, OUTSET, pixels)
            if (!mapped) {
                Log.i(TAG, "wet pad upload: unmapped, bounds=$bounds scroll=(${s.scrollX},${s.scrollY}) zoom=${s.zoom} pass=${part.pass}")
            }
            built.add(Piece(slice, if (mapped) pixels else null, part.pass, part.color.withAlpha(255)))
        }
        return built
    }

    /** The content-space box of one mesh's triangles. */
    private fun boundsOf(p: DoubleArray): Rect? {
        var lo0 = Double.MAX_VALUE
        var lo1 = Double.MAX_VALUE
        var hi0 = -Double.MAX_VALUE
        var hi1 = -Double.MAX_VALUE
        var any = false
        var i = 0
        while (i < p.size) {
            val x = p[i]
            val y = p[i + 1]
            if (x < lo0) lo0 = x
            if (x > hi0) hi0 = x
            if (y < lo1) lo1 = y
            if (y > hi1) hi1 = y
            any = true
            i += 2
        }
        if (!any) return null
        return Rect(lo0, lo1, hi0 - lo0, hi1 - lo1)
    }

    /**
     * Draw the pieces that reach the damage, which is what keeps a present the size of what moved
     * rather than the size of the stroke. A long stroke is nearly all somewhere else, and a
     * rectangle test throws it out before a vertex is transformed.
     */
    private fun drawBuffer(program: InkShader, store: GeometryStore, pieces: List<Piece>) {
        if (pieces.isEmpty()) return
        if (!store.bindForDraw(contextGen)) return
        store.bindAttributes(program)
        // Runs go into a fresh buffer in order, so a whole stroke's worth land back to back and
        // collapse into one call rather than one per run.
        var start = -1
        var count = 0
        for (piece in pieces) {
            val bounds = piece.bounds
            if (bounds != null && !bounds.intersects(damage)) continue
            val slice = piece.slice
            if (start >= 0 && slice.indexOffset == start + count) {
                count += slice.indexCount
                continue
            }
            if (start >= 0) store.drawRange(start, count)
            start = slice.indexOffset
            count = slice.indexCount
        }
        if (start >= 0) store.drawRange(start, count)
    }

    /**
     * The multisampled buffer a present draws into, and the single-sampled twin it resolves to.
     *
     * A full clear is the fast path on a tiler, so the way to stop paying for a screenful of
     * samples to paint a sliver is to make the attachment smaller rather than to scissor the clear.
     * The two sides are bucketed apart because a stroke's damage is a sliver and a square around it
     * is mostly waste. Grow-only within a stroke, since reallocating mid-stroke costs a present,
     * and each stroke starts at what the last one turned out to need. Released buckets are pooled
     * (bounded by count and bytes) rather than deleted, so damage that changes size between
     * strokes reuses its FBO/renderbuffer pair instead of allocating and validating new ones.
     */
    private fun ensureScratch(w: Int, h: Int, samples: Int): ScratchTarget? {
        val want = wantedSamples(samples)
        val cur = scratch
        if (cur != null && cur.w == w && cur.h == h && cur.samples == want) return cur
        if (cur != null) {
            stashOrDestroy(cur)
            scratch = null
        }
        var picked: ScratchTarget? = null
        for (i in scratchPool.indices) {
            val target = scratchPool[i]
            if (target.w == w && target.h == h && target.samples == want) {
                scratchPool.removeAt(i)
                picked = target
                break
            }
        }
        val target = picked ?: createScratch(w, h, want) ?: return null
        scratch = target
        return target
    }

    private fun createScratch(w: Int, h: Int, samples: Int): ScratchTarget? {
        val ms = framebuffer(w, h, samples) ?: return null
        val resolve = framebuffer(w, h, 0)
        if (resolve == null) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(ms[0]), 0)
            GLES30.glDeleteRenderbuffers(1, intArrayOf(ms[1]), 0)
            return null
        }
        return ScratchTarget(ms[0], ms[1], resolve[0], resolve[1], w, h, samples)
    }

    private fun stashOrDestroy(target: ScratchTarget) {
        if (scratchPool.size >= SCRATCH_POOL_MAX) {
            destroyScratch(target)
            return
        }
        var pooledBytes = 0L
        for (t in scratchPool) pooledBytes += t.bytes
        if (pooledBytes + target.bytes > SCRATCH_POOL_BYTES) {
            destroyScratch(target)
            return
        }
        scratchPool.add(target)
    }

    private fun destroyScratch(target: ScratchTarget) {
        GLES30.glDeleteFramebuffers(2, intArrayOf(target.fbo, target.resolveFbo), 0)
        GLES30.glDeleteRenderbuffers(2, intArrayOf(target.fboRb, target.resolveRb), 0)
    }

    /** A colour-only framebuffer of renderbuffers, because nothing ever samples either of these. */
    private fun framebuffer(w: Int, h: Int, samples: Int): IntArray? {
        val fbo = IntArray(1)
        val rb = IntArray(1)
        GLES30.glGenFramebuffers(1, fbo, 0)
        GLES30.glGenRenderbuffers(1, rb, 0)
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, rb[0])
        if (samples >= 2) {
            GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, samples, GLES30.GL_RGBA8, w, h)
        } else {
            GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_RGBA8, w, h)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
        GLES30.glFramebufferRenderbuffer(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_RENDERBUFFER, rb[0],
        )
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            Log.e(TAG, "wet pad target incomplete: $status at ${w}x$h ${samples}x")
            GLES30.glDeleteFramebuffers(1, fbo, 0)
            GLES30.glDeleteRenderbuffers(1, rb, 0)
            return null
        }
        return intArrayOf(fbo[0], rb[0])
    }

    private fun bucket(need: Int): Int {
        var size = SCRATCH_MIN
        while (size < need + 2 && size < SCRATCH_MAX) size *= 2
        return size
    }

    /** GL_MAX_SAMPLES for this context; queried once, since it never moves under a context. */
    private var maxSamples = -1

    private fun wantedSamples(samples: Int): Int {
        if (samples < 2) return 0
        if (maxSamples < 0) {
            val max = IntArray(1)
            GLES30.glGetIntegerv(GLES30.GL_MAX_SAMPLES, max, 0)
            maxSamples = max[0].coerceAtLeast(0)
        }
        return minOf(samples, maxSamples)
    }

    private companion object {
        const val TAG = "xnotes.gl"

        /** Spatial cell size for settled capsule runs, in view pixels. */
        const val CAPSULE_CELL = 256

        /** How many released scratch targets stay pooled. */
        const val SCRATCH_POOL_MAX = 4

        /** Cap on pooled scratch renderbuffer memory (approximate bytes). */
        const val SCRATCH_POOL_BYTES = 12L * 1024 * 1024

        /** The largest scratch side, in pixels; a damage wider than this is tiled in chunks of this size. */
        const val SCRATCH_MAX = 1024

        /** Cap on the scratch floor carried over between strokes so one fast flick doesn't bloat later strokes. */
        const val SCRATCH_FLOOR_MAX = 256

        const val SCRATCH_MIN = 16

        /** Read only, and only from the render thread, which is the only thread with a context. */
        val INVALIDATE_COLOR = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0)

        /**
         * Pixels a damaged box grows on every side: one for its own antialiasing, and the width a
         * sub-pixel stroke is pushed back out to before its alpha is taken instead.
         */
        val OUTSET = WetDamage.OUTSET + InkShader.MIN_HALF_WIDTH_PX
    }
}
