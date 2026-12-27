package com.xnotes.gl

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.hardware.HardwareBuffer
import android.os.Build
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.graphics.lowlatency.CanvasFrontBufferedRenderer
import com.xnotes.canvas.CanvasView
import com.xnotes.core.geometry.Rect as GeometryRect
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Jetpack front-buffered wet-ink fallback for the paged canvas.
 *
 * Same job as [GlWetPad] — draw the stroke under the pen into the buffer being
 * scanned out, skipping the frame queue — but built on
 * [CanvasFrontBufferedRenderer] instead of hand-rolled EGL. The two mechanisms reach
 * the front buffer differently (HardwareBuffer front-usage flag driven by the library
 * versus `EGL_KHR_mutable_render_buffer` negotiated directly), so devices whose EGL
 * stack cannot serve the GL pad may still serve this one, with the library's own
 * device workarounds applied.
 *
 * Strictly a fallback: [com.xnotes.canvas.InteractionController] only begins it when
 * the GL pad reports unavailable ([com.xnotes.canvas.FrontInk.isPadAvailable]), and
 * yields back the moment the GL pad goes live mid-stroke. The trail is an
 * approximation — a round-cap polyline at the live width and color, without ribbon
 * meshing, neon glow, or multiply compositing — which the commit then swaps for the
 * true rendering. Highlighter ink may read slightly darker where fresh segments
 * overlap; solid pens match.
 *
 * Layering notes (from the library's source): both managed layers are transparent
 * by design — the front buffer is cleared on first render, the multi buffer is only
 * ever cleared to transparent here and `clear()` re-clears it. A black canvas would
 * mean the multi layer presented an uncleared buffer, which this class prevents by
 * priming it transparent at begin and clearing on settle. The overlay view itself
 * stays in the hierarchy for a warm surface (same arrangement as [GlWetPad]).
 *
 * Threading: [wetFrame] runs on the main thread and only swaps an immutable frame;
 * all drawing happens on the renderer's worker thread from that frame alone.
 */
class JetpackWetPad(private val hostView: CanvasView) {

    /** Transparent overlay above the canvas; the front layer draws ink, the multi layer stays empty. */
    val view: SurfaceView = SurfaceView(hostView.context).apply {
        // On top, not a media overlay: a media-overlay SurfaceView punches a transparent hole
        // through the window, and until (or unless) its own surface receives a buffer that hole
        // shows black over the entire canvas. On top there is no hole — the library's child
        // layers blend over the window — exactly how GlWetPad (also on top) avoids this.
        setZOrderOnTop(true)
        holder.setFormat(PixelFormat.TRANSLUCENT)
    }

    init {
        // The library draws into its own child layers and never touches this SurfaceView's
        // own surface — an undrawn SurfaceView hole presents black over the canvas, no
        // matter how transparent the child layers are. Post one transparent frame so the
        // hole always shows what is beneath, exactly like GlWetPad's transparent EGL
        // clear on start. Skipped while a trail is showing so a mid-stroke resize can
        // never wipe pixels.
        //
        // The holder callbacks fire while the surface can still be 0x0 (the view has not
        // been laid out yet), and a 0x0 post leaves the real-sized hole uninitialized.
        // Post from layout instead, and again whenever the surface changes size.
        view.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            if (r - l > 0 && b - t > 0) view.post { postTransparentFrame() }
        }
        view.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                view.post { postTransparentFrame() }
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                view.post { postTransparentFrame() }
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
        })
    }

    private fun postTransparentFrame() {
        if (isShowing) return
        val w = view.width
        val h = view.height
        if (w <= 0 || h <= 0) return
        try {
            val c = view.holder.lockCanvas()
            if (c == null) {
                Log.d(TAG, "transparent base: lockCanvas returned null ${w}x$h")
                return
            }
            c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            view.holder.unlockCanvasAndPost(c)
            Log.d(TAG, "transparent base posted ${c.width}x${c.height} view=${w}x$h")
        } catch (t: Throwable) {
            Log.d(TAG, "transparent base post failed ${w}x$h", t)
        }
    }

    /** One incremental ink frame: new viewport-space polyline points plus paint. */
    private data class TrailFrame(
        val segments: FloatArray,
        val color: Int,
        val widthPx: Float,
        val clip: android.graphics.Rect?,
    )

    private val accumulator = WetTrailAccumulator()
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private var renderer: CanvasFrontBufferedRenderer<TrailFrame>? = null

    @Volatile private var bufW = 0
    @Volatile private var bufH = 0
    @Volatile private var frameColor = 0
    @Volatile private var frameWidthPx = 1f
    @Volatile private var frameClip: android.graphics.Rect? = null

    /** Whether a trail is currently on the front layer. */
    @Volatile
    var isShowing = false
        private set

    private val callback = object : CanvasFrontBufferedRenderer.Callback<TrailFrame> {
        override fun onDrawFrontBufferedLayer(canvas: Canvas, bufferWidth: Int, bufferHeight: Int, param: TrailFrame) {
            bufW = bufferWidth
            bufH = bufferHeight
            if (param.segments.size < 4) return
            val clipped = param.clip != null
            if (clipped) {
                canvas.save()
                canvas.clipRect(param.clip)
            }
            paint.color = param.color
            paint.strokeWidth = param.widthPx.coerceAtLeast(1f)
            path.rewind()
            path.moveTo(param.segments[0], param.segments[1])
            var i = 2
            while (i + 1 < param.segments.size) {
                path.lineTo(param.segments[i], param.segments[i + 1])
                i += 2
            }
            canvas.drawPath(path, paint)
            if (clipped) canvas.restore()
        }

        override fun onDrawMultiBufferedLayer(
            canvas: Canvas,
            bufferWidth: Int,
            bufferHeight: Int,
            params: Collection<TrailFrame>,
        ) {
            // The canvas beneath is the multi-buffered scene: keep this layer empty and
            // transparent. Primed at begin and re-cleared by clear()/settle() so the layer
            // can never present an uncleared (black) buffer over the note.
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        }
    }

    /**
     * Begin a trail, creating the renderer on first use. False when front buffering
     * is unavailable here (below API 29, unsupported buffers, or any renderer
     * failure): the caller keeps the ordinary overlay path.
     *
     * The multi layer is primed transparent first: it must never present an uncleared
     * buffer, or it would cover the note with black for the whole trail.
     */
    fun maybeBegin(argb: Int, widthPx: Float, clip: GeometryRect? = null): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        val clipRect = clip?.let {
            android.graphics.Rect(
                floor(it.left).toInt(), floor(it.top).toInt(),
                ceil(it.right).toInt(), ceil(it.bottom).toInt(),
            )
        }
        if (isShowing) {
            frameColor = argb
            frameWidthPx = widthPx
            frameClip = clipRect
            return true
        }
        return try {
            val w = view.width.coerceAtLeast(1)
            val h = view.height.coerceAtLeast(1)
            if (!HardwareBuffer.isSupported(w, h, HardwareBuffer.RGBA_8888, 1, HardwareBuffer.USAGE_FRONT_BUFFER)) {
                Log.d(TAG, "wet trail unavailable: front buffer not supported ${w}x$h")
                return false
            }
            var r = renderer
            if (r == null || r.isValid() != true) {
                r = CanvasFrontBufferedRenderer(view, callback, HardwareBuffer.RGBA_8888)
                renderer = r
                // Prime the multi layer transparent before any front content exists.
                r.renderMultiBufferedLayer(emptyList())
            }
            frameColor = argb
            frameWidthPx = widthPx
            frameClip = clipRect
            accumulator.reset()
            hostView.setUnbufferedStylus(true)
            isShowing = true
            Log.d(TAG, "wet trail begun ${w}x$h width=$widthPx")
            true
        } catch (t: Throwable) {
            Log.d(TAG, "wet trail begin failed", t)
            renderer = null
            isShowing = false
            false
        }
    }

    /**
     * Draw this frame's new polyline points ([total] is the whole live stroke in
     * viewport px; only the undrawn tail is painted). False when there is no live
     * trail; true also when there was simply nothing new to draw.
     */
    fun wetFrame(total: FloatArray): Boolean {
        val r = renderer ?: return false
        if (!isShowing || r.isValid() != true) return false
        if (total.size < 4) return true
        return try {
            val drain = accumulator.advance(total, bufW, bufH)
            if (drain.segments.isEmpty()) return true
            r.renderFrontBufferedLayer(TrailFrame(drain.segments, frameColor, frameWidthPx, frameClip))
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** Commit landed on the canvas: hide the trail once told, then clear its pixels. */
    fun settle() {
        if (!isShowing) return
        isShowing = false
        hostView.setUnbufferedStylus(false)
        runCatching { renderer?.clear() }
    }

    /** Abandon the trail immediately (cancel, palm rejection, GL pad takeover). */
    fun cancelNow() {
        if (!isShowing) return
        isShowing = false
        hostView.setUnbufferedStylus(false)
        runCatching { renderer?.cancel() }
    }

    /** Tear down the renderer; the overlay view itself is owned by the host layout. */
    fun release() {
        isShowing = false
        runCatching { hostView.setUnbufferedStylus(false) }
        runCatching { renderer?.release(false) {} }
        renderer = null
    }

    private companion object {
        const val TAG = "JetpackWetPad"
    }
}
