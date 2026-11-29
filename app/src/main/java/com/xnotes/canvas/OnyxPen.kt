package com.xnotes.canvas

import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import com.onyx.android.sdk.data.note.TouchPoint
import com.onyx.android.sdk.pen.RawInputCallback
import com.onyx.android.sdk.pen.TouchHelper
import com.onyx.android.sdk.pen.data.TouchPointList
import com.xnotes.core.tools.Tool
import com.xnotes.platform.OnyxDevices

/**
 * Onyx BOOX low-latency stylus input for the paged canvas.
 *
 * On BOOX e-ink devices the ordinary MotionEvent pipeline costs 50–100 ms from nib to
 * glass. The Onyx pen SDK short-circuits it: a native reader owns the Wacom I2C
 * digitizer directly and paints each stroke into an A2-waveform hardware layer in
 * under 20 ms, while [RawInputCallback] delivers the same points to the app for the
 * model. xnotes therefore accumulates Onyx points quietly
 * ([InteractionController.onyxPenMove] never repaints) and commits once, on pen-up,
 * when the A2 buffer hands over to the canvas.
 *
 * Lifecycle mirrors the SDK's required order: `create → setLimitRect → openRawDrawing →
 * setRawDrawingEnabled(true)`, torn down with `closeRawDrawing()`. Coordinates from
 * the SDK are screen-absolute; they are translated to the view before entering the
 * interaction layer. The touch pipeline keeps working alongside: finger gestures are
 * never swallowed, and any stylus gesture outside the v1 take-over scope
 * ([InteractionController.canOnyxTakeOver]) stays on MotionEvent entirely.
 *
 * All SDK calls are guarded so a missing/broken SDK can never crash inking — worst
 * case this session is null and everything falls back to the touch path.
 */
class OnyxPenSession private constructor(
    private val view: CanvasView,
    private val controller: InteractionController,
) {

    /** True while a raw pen/eraser gesture is owned here; its touch twins are swallowed. */
    @Volatile
    private var ownsGesture = false

    private var helper: TouchHelper? = null
    private var lastRect: Rect? = null
    private var inkPreviewWanted = true

    private val callback = object : RawInputCallback() {
        override fun onBeginRawDrawing(b: Boolean, p: TouchPoint) {
            view.post {
                val v = toView(p)
                ownsGesture = controller.tryOnyxPenDown(v.x, v.y, p.pressure.coerceIn(0f, 1f).toDouble(), p.timestamp)
                if (ownsGesture) refreshStrokeStyle()
            }
        }

        override fun onEndRawDrawing(b: Boolean, p: TouchPoint) {
            view.post {
                if (!ownsGesture) return@post
                ownsGesture = false
                val v = toView(p)
                controller.onyxPenUp(v.x, v.y, p.pressure.coerceIn(0f, 1f).toDouble(), p.timestamp)
            }
        }

        override fun onRawDrawingTouchPointMoveReceived(p: TouchPoint) {
            view.post {
                if (!ownsGesture) return@post
                val v = toView(p)
                controller.onyxPenMove(v.x, v.y, p.pressure.coerceIn(0f, 1f).toDouble(), p.timestamp)
            }
        }

        override fun onRawDrawingTouchPointListReceived(list: TouchPointList) {
            // Ignored: moves were already accumulated incrementally above.
        }

        override fun onBeginRawErasing(b: Boolean, p: TouchPoint) {
            view.post {
                val v = toView(p)
                ownsGesture = controller.tryOnyxEraseDown(v.x, v.y)
            }
        }

        override fun onEndRawErasing(b: Boolean, p: TouchPoint) {
            view.post {
                if (!ownsGesture) return@post
                ownsGesture = false
                controller.onyxEraseUp()
            }
        }

        override fun onRawErasingTouchPointMoveReceived(p: TouchPoint) {
            view.post {
                if (!ownsGesture) return@post
                val v = toView(p)
                controller.onyxEraseMove(v.x, v.y)
            }
        }

        override fun onRawErasingTouchPointListReceived(list: TouchPointList) {
            // Ignored, same as the drawing list.
        }
    }

    private val attachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            view.addOnLayoutChangeListener(layoutChangeListener)
            focusObserver = runCatching {
                view.viewTreeObserver.also {
                    it.addOnWindowFocusChangeListener(focusListener)
                }
            }.getOrNull()
            view.post { checkLayout() }
        }

        override fun onViewDetachedFromWindow(v: View) {
            view.removeOnLayoutChangeListener(layoutChangeListener)
            runCatching {
                if (focusObserver?.isAlive == true) {
                    focusObserver?.removeOnWindowFocusChangeListener(focusListener)
                }
            }
            focusObserver = null
            teardown()
        }
    }

    private var focusObserver: ViewTreeObserver? = null

    private val layoutChangeListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        checkLayout()
    }

    private fun checkLayout() {
        if (!view.isAttachedToWindow) return
        val rect = Rect()
        if (!view.getGlobalVisibleRect(rect) || rect.isEmpty) return
        if (rect != lastRect) {
            lastRect = rect
            initHelper(rect)
        }
    }

    private val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
        if (hasFocus) {
            runCatching { helper?.setRawDrawingEnabled(true) }
        } else {
            ownsGesture = false
            controller.onyxAbort()
            runCatching { helper?.setRawDrawingEnabled(false) }
        }
    }

    /** Whether the SDK should paint its A2 live preview (ink/eraser armed, see Editor). */
    fun setInkPreviewActive(active: Boolean) {
        inkPreviewWanted = active
        runCatching { helper?.setRawDrawingRenderEnabled(active) }
        if (active) refreshStrokeStyle()
    }

    /** True when a raw gesture is owned here; its stylus/eraser touch twins must not dispatch. */
    fun shouldSwallow(ev: MotionEvent): Boolean {
        if (!ownsGesture) return false
        return when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP,
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                val idx = ev.actionIndex.coerceIn(0, ev.pointerCount - 1)
                val t = ev.getToolType(idx)
                t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER
            }
            // CANCEL passes through so the controller can unwind normally.
            else -> false
        }
    }

    private fun initHelper(rect: Rect) {
        closeQuietly()
        try {
            val h = TouchHelper.create(view, callback)
            h.setLimitRect(mutableListOf(Rect(rect)), gestureExcludes())
            h.setStrokeWidth(controller.previewStrokeWidthPx())
            h.setStrokeStyle(
                if (controller.tool == Tool.HIGHLIGHTER) TouchHelper.STROKE_STYLE_MARKER
                else TouchHelper.STROKE_STYLE_PENCIL,
            )
            h.openRawDrawing()
            h.setRawDrawingRenderEnabled(inkPreviewWanted)
            h.setPenUpRefreshEnabled(false)
            h.setRawDrawingEnabled(true)
            helper = h
        } catch (_: Throwable) {
            helper = null
        }
    }

    /** Match the A2 preview width/style to the newly armed tool mid-session. */
    private fun refreshStrokeStyle() {
        val h = helper ?: return
        runCatching {
            h.setStrokeWidth(controller.previewStrokeWidthPx())
            h.setStrokeStyle(
                if (controller.tool == Tool.HIGHLIGHTER) TouchHelper.STROKE_STYLE_MARKER
                else TouchHelper.STROKE_STYLE_PENCIL,
            )
        }
    }

    /**
     * Screen-absolute SDK point → view-local px. The SDK maps the limit rect through
     * `EpdController`, so points arrive in the same space `getGlobalVisibleRect`
     * reports; subtracting the view's screen origin lands in viewport px.
     */
    private fun toView(p: TouchPoint): ViewPoint {
        val at = IntArray(2)
        view.getLocationOnScreen(at)
        return ViewPoint((p.x - at[0]).toDouble(), (p.y - at[1]).toDouble())
    }

    /**
     * System-gesture strips excluded from the raw region so swipe-up (home) and
     * pull-down (notifications) keep working while inking (SDK 1.4.12 holds the EPD
     * in A2 and would otherwise starve the gesture recogniser).
     */
    private fun gestureExcludes(): MutableList<Rect> {
        val out = mutableListOf<Rect>()
        val root = view.rootView
        val w = (root?.width ?: view.width)
        val h = (root?.height ?: view.height)
        if (w <= 0 || h <= 0) return out
        val density = view.resources.displayMetrics.density
        var top = (24 * density).toInt()
        var bottom = (40 * density).toInt()
        runCatching {
            val insets = androidx.core.view.ViewCompat.getRootWindowInsets(view)
                ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemGestures())
            if (insets != null) {
                top = maxOf(top, insets.top)
                bottom = maxOf(bottom, insets.bottom)
            }
        }
        if (top > 0) out.add(Rect(0, 0, w, top))
        if (bottom > 0) out.add(Rect(0, h - bottom, w, h))
        return out
    }

    private fun closeQuietly() {
        runCatching { helper?.closeRawDrawing() }
        helper = null
    }

    private fun teardown() {
        ownsGesture = false
        controller.onyxAbort()
        closeQuietly()
        lastRect = null
    }

    private data class ViewPoint(val x: Double, val y: Double)

    companion object {
        /**
         * Attach low-latency Onyx input to the paged canvas, or null when unavailable:
         * not a BOOX device, or the SDK failed to initialise. Wraps [CanvasView.input]
         * so owned raw gestures swallow their touch twins; everything else dispatches
         * exactly as before.
         */
        fun attach(view: CanvasView, controller: InteractionController): OnyxPenSession? {
            if (!OnyxDevices.isOnyx) return null
            return try {
                val session = OnyxPenSession(view, controller)
                val prev = view.input
                view.input = { ev ->
                    if (session.shouldSwallow(ev)) true else prev?.invoke(ev) ?: false
                }
                session.inkPreviewWanted = controller.tool.isStroke || controller.tool == Tool.ERASER
                view.addOnAttachStateChangeListener(session.attachListener)
                if (view.isAttachedToWindow) {
                    session.attachListener.onViewAttachedToWindow(view)
                }
                session
            } catch (_: Throwable) {
                null
            }
        }
    }
}
