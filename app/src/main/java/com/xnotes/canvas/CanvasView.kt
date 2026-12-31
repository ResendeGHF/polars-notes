package com.xnotes.canvas

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.xnotes.core.pal.withSave
import com.xnotes.R
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.PriorityBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Page
import com.xnotes.core.model.Stroke
import com.xnotes.core.model.StickyNoteItem
import com.xnotes.core.model.TapeItem
import com.xnotes.core.pal.BlendMode
import com.xnotes.platform.AndroidRenderer
import com.xnotes.platform.MathRendering
import kotlin.math.ceil
import kotlin.math.floor

/**
 * The on-screen canvas. Draws the document in immediate mode each frame
 * (spec 05 §6): window background, then visible pages (paper + hairline border +
 * cached background layer + cached ink). Selection overlay, the live stroke and
 * the eraser cursor are layered on top by later interaction code.
 */
class CanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var state: CanvasState? = null
        set(value) {
            field = value
            value?.let { st ->
                st.devicePxPerDp = resources.displayMetrics.density.toDouble()
                // Rasterize newly visible pages off the UI thread so scrolling never
                // stalls while a page is built; publish the surface back on the main
                // thread and ask for a repaint.
                st.runAsync = { work -> enqueueCacheWork(work, urgent = false) }
                st.runUrgent = { work -> enqueueCacheWork(work, urgent = true) }
                st.runBackground = { work -> enqueueBackgroundWork(work) }
                st.postToMain = { work -> mainHandler.post(work) }
                st.onCacheReady = { requestRender() }
            }
            invalidate()
        }

    private val mainHandler = Handler(Looper.getMainLooper())

    /** Single background thread that builds Skia page caches; lives while the view is attached. */
    private var cacheExecutor: ExecutorService? = null
    /** Second worker for PDF/template background rasters, so PDFium never blocks Skia ink builds. */
    private var backgroundExecutor: ExecutorService? = null
    private val cacheTaskSeq = AtomicLong(0)

    private class CacheTask(val urgent: Boolean, val seq: Long, val work: () -> Unit) : Runnable, Comparable<CacheTask> {
        override fun run() = work()
        override fun compareTo(other: CacheTask): Int {
            if (urgent != other.urgent) return if (urgent) -1 else 1
            return seq.compareTo(other.seq)
        }
    }

    private fun enqueueCacheWork(work: () -> Unit, urgent: Boolean) {
        val ex = cacheExecutor
        if (ex != null && !ex.isShutdown) {
            runCatching { ex.execute(CacheTask(urgent, cacheTaskSeq.incrementAndGet(), work)) }.onFailure { work() }
        } else {
            work()
        }
    }

    private fun enqueueBackgroundWork(work: () -> Unit) {
        val ex = backgroundExecutor
        if (ex != null && !ex.isShutdown) {
            runCatching { ex.execute(CacheTask(urgent = false, seq = cacheTaskSeq.incrementAndGet(), work = work)) }
                .onFailure { work() }
        } else {
            work()
        }
    }

    /** Hook for overlay drawing (selection/live-stroke/eraser), set by the interaction layer. */
    var drawOverlay: ((renderer: AndroidRenderer, canvas: Canvas) -> Unit)? = null

    /** Hook for page chrome that must stay frame-locked to the canvas (interactive HTML header). */
    var drawPageChrome: ((canvas: Canvas, state: CanvasState) -> Unit)? = null

    /** Touch hook for page chrome drawn in [drawPageChrome]; true consumes the event. */
    var pageChromeTouch: ((MotionEvent) -> Boolean)? = null

    /** Pointer handler installed by the interaction layer. */
    var input: ((MotionEvent) -> Boolean)? = null

    /** Clean two-finger tap (finger-only, brief, near-stationary), for the configurable gesture. */
    var onTwoFingerTap: (() -> Unit)? = null

    /** Clean three-finger tap (finger-only, brief, near-stationary), for the configurable gesture. */
    var onThreeFingerTap: (() -> Unit)? = null

    /** Clean four-finger tap, for the configurable gesture. */
    var onFourFingerTap: (() -> Unit)? = null

    /** Invoked after the viewport is (re)laid out and the initial fit applied. */
    var afterLayout: (() -> Unit)? = null

    /** Hover handler (stylus/mouse hover) for the eraser cursor. */
    var hover: ((MotionEvent) -> Boolean)? = null

    /** Stylus side-button presses (generic-motion stream), for pens that don't put it in the touch buttonState. */
    var genericMotion: ((MotionEvent) -> Unit)? = null

    /** Side-button clicks with the pen over the page, and the touch that closes the pen menu. */
    val sideButton = SideButtonClicks()

    /** The inline flow text input surface (IME mirror), installed by the Editor. */
    var flowInput: FlowInput? = null

    /** Hardware keys arriving while this view holds focus (flow text sessions), fed to the Editor. */
    var onKey: ((android.view.KeyEvent) -> Boolean)? = null

    override fun onCheckIsTextEditor(): Boolean = flowInput?.sessionActive == true

    override fun onCreateInputConnection(outAttrs: android.view.inputmethod.EditorInfo): android.view.inputmethod.InputConnection? {
        val input = flowInput
        if (input == null || !input.sessionActive) return null
        return input.createInputConnection(outAttrs)
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean =
        onKey?.invoke(event) == true || super.onKeyDown(keyCode, event)

    /** Transparent debug HUD (frame rate / cache / heap), toggled by a four-finger tap. */
    val debugOverlay = DebugOverlay()

    /** True when the GL front-buffer pad is available to take stylus strokes without window repaints. */
    var frontBufferingActive: () -> Boolean = { false }

    /**
     * Keep the frame pipeline hot for a moment after real work, so the next gesture never
     * pays a cold start. Panning (or inking) after seconds idle otherwise stumbles for its
     * first instants: the Choreographer/vsync registration, the render thread and the
     * CPU/GPU clocks all ramp from their floor, and at high zoom the first scrolled frames
     * are the most expensive ones to draw cold. A static frame every [WARM_BEAT_MS] during
     * [WARM_LINGER_MS] holds everything just warm enough — the same reason the infinite
     * canvas renders continuously for a linger after work — at the cost of a handful of
     * identical frames. Self-terminating; cleared on detach.
     */
    private var warmUntilMs = 0L
    private var warmBeatMs = WARM_BEAT_MS
    private val warmTick: Runnable = Runnable {
        if (SystemClock.uptimeMillis() < warmUntilMs) {
            requestRender()
            // Back off while idle: the steepest clock decay is in the first moments, so
            // early beats are dense and later ones sparse, for the same handful of frames.
            warmBeatMs = (warmBeatMs * 2).coerceAtMost(WARM_BEAT_MAX_MS)
            mainHandler.postDelayed(warmTick, warmBeatMs)
        }
    }

    /** Second warm frame a tick after contact, in case DOWN coalesced with the gesture's frames. */
    private val warmBurst = Runnable { requestRender() }

    /** (Re)start the keep-warm linger: a heartbeat of static frames until it lapses. */
    private fun keepWarm() {
        warmUntilMs = SystemClock.uptimeMillis() + WARM_LINGER_MS
        warmBeatMs = WARM_BEAT_MS
        mainHandler.removeCallbacks(warmTick)
        mainHandler.postDelayed(warmTick, warmBeatMs)
    }

    /** Whether the canvas scrollbar is shown (the View menu's per-note toggle). */
    var scrollbarEnabled = false

    /** Invoked after a scrollbar drag moved the view, so the host can refresh (page indicator). */
    var onScrollbarScrolled: (() -> Unit)? = null

    // Scrollbar drag state; the thumb is tracked as a fraction so fast drags don't drift.
    private var scrollbarDragging = false
    private var scrollbarFrac = 0.0
    private var scrollbarLastY = 0f
    private val scrollbarPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scrollbarText = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val scrollbarLabelFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scrollbarLabelEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** The Corners preference's scale, so the page label beside the thumb curves like the chrome. */
    var cornerScale = 1f

    // The page outline sits on whole device pixels, so it needs no antialiasing.
    private val borderPaint = Paint()

    /** Reused frame renderer so onDraw does not rebuild paints/scratch structures every frame. */
    private val frameRenderer by lazy {
        AndroidRenderer(Canvas()).apply {
            asyncImages = true
            onImageReady = { mainHandler.post { requestRender() } }
        }
    }

    private class HlPlanEntry(
        val index: Int,
        val item: Stroke,
        /** Shared page tape list (item index + tape), and the first tape after this highlighter. */
        val tapes: List<Pair<Int, TapeItem>>,
        val tapeStart: Int,
        val stickies: List<StickyNoteItem>,
    )
    private var hlPlanGen = -1L
    private var hlPlanFade: com.xnotes.core.audio.InkFade? = null
    private val hlPlans = HashMap<Page, List<HlPlanEntry>>()

    private fun highlighterPlan(st: CanvasState, page: Page): List<HlPlanEntry> {
        val gen = st.viewGeneration
        val fade = st.fade
        if (gen != hlPlanGen || fade !== hlPlanFade) {
            hlPlanGen = gen
            hlPlanFade = fade
            hlPlans.clear()
        }
        return hlPlans.getOrPut(page) {
            val items = page.items
            val stickies = items.filterIsInstance<StickyNoteItem>().filter { it.omittedBy == 0 }
            val tapes = ArrayList<Pair<Int, TapeItem>>()
            val highlights = ArrayList<Pair<Int, Stroke>>()
            for (i in items.indices) {
                when (val item = items[i]) {
                    is TapeItem -> tapes.add(i to item)
                    is Stroke -> if (item.omittedBy == 0 && item.isHighlighterInk()) highlights.add(i to item)
                }
            }
            // One forward pass builds every highlighter's suffix position in O(items) instead of
            // rescanning all following items (and copying tape lists) per highlighter.
            val out = ArrayList<HlPlanEntry>(highlights.size)
            var tapeStart = 0
            for ((i, item) in highlights) {
                while (tapeStart < tapes.size && tapes[tapeStart].first <= i) tapeStart++
                out.add(HlPlanEntry(i, item, tapes, tapeStart, stickies))
            }
            out
        }
    }

    // Reused paints for the elastic "pull to add page" badge, so onDraw allocates nothing.
    private val overscrollStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val overscrollText = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val pullLabel = context.getString(R.string.pull_to_add_page)
    private val releaseLabel = context.getString(R.string.release_to_add_page)
    private val overscrollArc = RectF()

    /**
     * Low-rate repaint while the HUD is visible. The canvas only repaints on interaction,
     * so without this the frame-rate line would freeze at its last value when idle instead
     * of falling to 0. Runs only while [DebugOverlay.enabled]; costs nothing otherwise.
     */
    private val debugTick = object : Runnable {
        override fun run() {
            if (!debugOverlay.enabled) return
            requestRender() // vsync-aligned repaint, like scroll/cache-ready; a plain invalidate() does
                            // not reliably repaint this Compose-hosted view while idle, which froze the HUD
            mainHandler.postDelayed(this, DEBUG_TICK_MS)
        }
    }

    /** (Re)start the HUD's idle repaint loop when it's showing; safe to call repeatedly. */
    /** Shows or hides the debug overlay. */
    fun toggleDebug() {
        debugOverlay.toggle()
        startDebugTick()
        requestRender()
    }

    private fun startDebugTick() {
        mainHandler.removeCallbacks(debugTick)
        if (debugOverlay.enabled) mainHandler.postDelayed(debugTick, DEBUG_TICK_MS)
    }

    // --- four-finger-tap recognition (toggles the debug HUD) ---
    private var gestureDownMs = 0L
    private var gestureMaxPointers = 0
    private var fourFingerActive = false
    private var fourCx = 0f
    private var fourCy = 0f
    private var fourMoved = false

    // --- two/three-finger-tap recognition (configurable gesture actions) ---
    private val fingerTaps = MultiFingerTap()

    init {
        isFocusableInTouchMode = true
        setWillNotDraw(false)
    }

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (pageChromeTouch?.invoke(event) == true) return true
        // Warm the frame pipeline on contact for finger/pan/zoom, but skip full Skia repaints
        // on stylus contact when the GL front-buffer pad is active so they don't compete with it.
        val stylusFront = event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS && frontBufferingActive()
        if (event.actionMasked == MotionEvent.ACTION_DOWN && !stylusFront) {
            requestRender()
            keepWarm()
            mainHandler.postDelayed(warmBurst, WARM_BURST_MS)
        }
        if ((event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) && !stylusFront) {
            keepWarm()
        }
        if (sideButton.onTouch(event)) return true
        if (trackScrollbar(event)) return true
        if (trackFourFingerTap(event)) return true
        if (trackMultiFingerTap(event)) return true
        return input?.invoke(event) ?: super.onTouchEvent(event)
    }

    // --- canvas scrollbar (View menu toggle; drawn in [onDraw], dragged like the sidebar's) ---
    // Continuous mode: a vertical bar at the right edge mapping the scroll. Paginated mode: a
    // horizontal scrubber along the bottom whose thumb is the current row; dragging snaps per row.

    /** True when the scrollbar has anything to scroll for the current view. */
    private fun scrollbarActive(st: CanvasState): Boolean = scrollbarEnabled &&
        if (st.verticalScroll) st.maxScrollY() > st.minScrollY() else st.rowRanges().size > 1

    /** Thumb length (viewport px): the viewport's share of the content, floored for grabbability. */
    private fun scrollbarThumb(st: CanvasState): Float {
        val minThumb = SCROLLBAR_MIN_THUMB_DP * resources.displayMetrics.density
        if (!st.verticalScroll) {
            val track = st.clearW.toFloat()
            val rows = st.rowRanges().size.coerceAtLeast(1)
            return (track / rows).coerceAtLeast(minThumb).coerceAtMost(track)
        }
        val track = st.clearH.toFloat()
        val share = (st.clearH / (st.contentH * st.zoom)).toFloat().coerceAtMost(1f)
        return (track * share).coerceAtLeast(minThumb).coerceAtMost(track)
    }

    /** The thumb's 0..1 position for the current view. */
    private fun scrollbarFraction(st: CanvasState): Double =
        if (st.verticalScroll) {
            ((st.scrollY - st.minScrollY()) / (st.maxScrollY() - st.minScrollY())).coerceIn(0.0, 1.0)
        } else {
            val last = (st.rowRanges().size - 1).coerceAtLeast(1)
            st.currentRow.toDouble() / last
        }

    /**
     * Capture and drive a drag that starts on the scrollbar's thumb (right edge, or the bottom
     * edge in paginated mode); the rest of the edge goes to the page. Deltas accumulate into a locally tracked fraction (seeded from
     * the current position) and map back onto the scroll — or snap per row in paginated mode —
     * exactly like the side panel's scrollbar; once a drag is live every event is consumed
     * until the finger lifts so no ink is drawn under the bar.
     */
    private fun trackScrollbar(e: MotionEvent): Boolean {
        val st = state ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!scrollbarActive(st)) return false
                val d = resources.displayMetrics.density
                val thumb = scrollbarThumb(st)
                val frac = scrollbarFraction(st).toFloat()
                val grabbed = if (st.verticalScroll) {
                    val start = ScrollbarMath.thumbStart(st.insetTop.toFloat(), st.clearH.toFloat(), thumb, frac)
                    ScrollbarMath.onThumb(e.y, (st.viewportW - st.insetRight).toFloat() - e.x, start, thumb, SCROLLBAR_TOUCH_DP * d, SCROLLBAR_SLOP_DP * d)
                } else {
                    val start = ScrollbarMath.thumbStart(st.insetLeft.toFloat(), st.clearW.toFloat(), thumb, frac)
                    ScrollbarMath.onThumb(e.x, (st.viewportH - st.insetBottom).toFloat() - e.y, start, thumb, SCROLLBAR_TOUCH_DP * d, SCROLLBAR_SLOP_DP * d)
                }
                if (!grabbed) return false
                scrollbarDragging = true
                scrollbarLastY = if (st.verticalScroll) e.y else e.x
                scrollbarFrac = scrollbarFraction(st)
                requestRender()
                return true
            }
            MotionEvent.ACTION_MOVE -> if (scrollbarDragging) {
                val pos = if (st.verticalScroll) e.y else e.x
                val delta = pos - scrollbarLastY
                scrollbarLastY = pos
                val track = if (st.verticalScroll) st.clearH.toFloat() else st.clearW.toFloat()
                val travel = track - scrollbarThumb(st)
                if (delta != 0f && travel > 0f) {
                    scrollbarFrac = (scrollbarFrac + delta / travel).coerceIn(0.0, 1.0)
                    if (st.verticalScroll) {
                        st.scrollY = st.minScrollY() + scrollbarFrac * (st.maxScrollY() - st.minScrollY())
                        st.clampScroll()
                        onScrollbarScrolled?.invoke()
                    } else {
                        val rows = st.rowRanges()
                        val target = (scrollbarFrac * (rows.size - 1)).toInt().coerceIn(0, rows.lastIndex)
                        if (target != st.currentRow) {
                            st.goToPage(rows[target].first)
                            onScrollbarScrolled?.invoke()
                        }
                    }
                    requestRender()
                }
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP ->
                if (scrollbarDragging) return true // extra fingers never reach the canvas mid-drag
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (scrollbarDragging) {
                scrollbarDragging = false
                requestRender()
                return true
            }
        }
        return false
    }

    /** Draw the scrollbar thumb (round-ended, dim; accent while dragged, with the page beside it). */
    private fun drawScrollbar(canvas: Canvas, st: CanvasState) {
        if (!scrollbarActive(st)) return
        val d = resources.displayMetrics.density
        val barW = SCROLLBAR_WIDTH_DP * d
        val thumb = scrollbarThumb(st)
        val frac = scrollbarFraction(st).toFloat()
        scrollbarPaint.color = (if (scrollbarDragging) st.palette.accent else st.palette.textDim).toArgb()
        // Inside the clear area, so a floating toolbar never sits on it.
        val right = (st.viewportW - st.insetRight).toFloat()
        val bottom = (st.viewportH - st.insetBottom).toFloat()
        val r = barW / 2f
        if (st.verticalScroll) {
            val top = ScrollbarMath.thumbStart(st.insetTop.toFloat(), st.clearH.toFloat(), thumb, frac)
            canvas.drawRoundRect(right - barW, top, right, top + thumb, r, r, scrollbarPaint)
            if (scrollbarDragging) drawScrollbarPage(canvas, st, right - barW, top + thumb / 2f, vertical = true)
        } else {
            val left = ScrollbarMath.thumbStart(st.insetLeft.toFloat(), st.clearW.toFloat(), thumb, frac)
            canvas.drawRoundRect(left, bottom - barW, left + thumb, bottom, r, r, scrollbarPaint)
            if (scrollbarDragging) drawScrollbarPage(canvas, st, left + thumb / 2f, bottom - barW, vertical = false)
        }
    }

    /** The page in view as "12 / 40": left of a vertical thumb whose inner edge is [x] and middle [y], or above a flat one. */
    private fun drawScrollbarPage(canvas: Canvas, st: CanvasState, x: Float, y: Float, vertical: Boolean) {
        val count = st.pageRects.size
        if (count == 0) return
        val d = resources.displayMetrics.density
        val label = "${st.currentPageIndex() + 1} / $count"
        scrollbarText.textSize = 13f * resources.configuration.fontScale * d
        scrollbarText.color = st.palette.text.toArgb()
        val w = scrollbarText.measureText(label) + 24f * d
        val h = 28f * d
        val gap = 8f * d
        val clearL = st.insetLeft.toFloat()
        val clearT = st.insetTop.toFloat()
        val left: Float
        val top: Float
        if (vertical) {
            left = x - gap - w
            top = (y - h / 2f).coerceIn(clearT, (clearT + st.clearH.toFloat() - h).coerceAtLeast(clearT))
        } else {
            left = (x - w / 2f).coerceIn(clearL, (clearL + st.clearW.toFloat() - w).coerceAtLeast(clearL))
            top = y - gap - h
        }
        val r = (16f * cornerScale * d).coerceAtMost(h / 2f)
        scrollbarLabelFill.color = st.palette.panel.toArgb()
        scrollbarLabelEdge.color = st.palette.border.toArgb()
        scrollbarLabelEdge.strokeWidth = d
        canvas.drawRoundRect(left, top, left + w, top + h, r, r, scrollbarLabelFill)
        canvas.drawRoundRect(left + d / 2f, top + d / 2f, left + w - d / 2f, top + h - d / 2f, r, r, scrollbarLabelEdge)
        val fm = scrollbarText.fontMetrics
        canvas.drawText(label, left + w / 2f, top + h / 2f - (fm.ascent + fm.descent) / 2f, scrollbarText)
    }

    /**
     * Watch the touch stream for a clean four-finger tap. Once a 4th finger lands we
     * cancel whatever gesture the interaction layer began (e.g. a pinch) and swallow the
     * rest of the gesture; on a quick, near-stationary release with exactly four fingers
     * we call [onFourFingerTap]. Returns true when the event was consumed here (so the
     * caller must not forward it to the interaction layer).
     */
    private fun trackFourFingerTap(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gestureDownMs = e.eventTime
                gestureMaxPointers = 1
                fourFingerActive = false
                fourMoved = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                gestureMaxPointers = maxOf(gestureMaxPointers, e.pointerCount)
                if (!fourFingerActive && e.pointerCount >= 4) {
                    fourFingerActive = true
                    val (cx, cy) = centroid(e)
                    fourCx = cx; fourCy = cy
                    cancelInteraction(e) // abort the pinch the controller already started
                }
                if (fourFingerActive) return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (fourFingerActive) {
                    val (cx, cy) = centroid(e)
                    if (kotlin.math.hypot((cx - fourCx).toDouble(), (cy - fourCy).toDouble()) > TAP_SLOP) {
                        fourMoved = true
                    }
                    return true
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (fourFingerActive) return true // wait for the last finger to lift
            }
            MotionEvent.ACTION_UP -> {
                if (fourFingerActive) {
                    fourFingerActive = false
                    val quick = e.eventTime - gestureDownMs <= TAP_TIMEOUT_MS
                    if (quick && !fourMoved && gestureMaxPointers == 4) onFourFingerTap?.invoke()
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (fourFingerActive) {
                    fourFingerActive = false
                    return true
                }
            }
        }
        return false
    }

    private fun centroid(e: MotionEvent): Pair<Float, Float> {
        var sx = 0f; var sy = 0f
        for (i in 0 until e.pointerCount) { sx += e.getX(i); sy += e.getY(i) }
        return sx / e.pointerCount to sy / e.pointerCount
    }

    /** Forward a synthetic CANCEL so the interaction layer abandons its in-flight gesture. */
    private fun cancelInteraction(e: MotionEvent) {
        val cancel = MotionEvent.obtain(e)
        cancel.action = MotionEvent.ACTION_CANCEL
        input?.invoke(cancel)
        cancel.recycle()
    }

    /** Fire the configured two/three-finger tap, cancelling the pinch it began; true when consumed. */
    private fun trackMultiFingerTap(e: MotionEvent): Boolean {
        val cb = when (fingerTaps.tapEndedBy(e)) {
            2 -> onTwoFingerTap
            3 -> onThreeFingerTap
            else -> null
        } ?: return false
        cancelInteraction(e)
        cb()
        return true
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        sideButton.onHover(event)
        return hover?.invoke(event) ?: super.onHoverEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        sideButton.onGenericMotion(event)
        genericMotion?.invoke(event)
        return super.onGenericMotionEvent(event)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (cacheExecutor?.isShutdown != false) {
            val queue = PriorityBlockingQueue<Runnable>()
            cacheExecutor = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, queue) { r ->
                Thread(r, "xnotes-cache").apply { isDaemon = true }
            }
        }
        if (backgroundExecutor?.isShutdown != false) {
            val queue = PriorityBlockingQueue<Runnable>()
            backgroundExecutor = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, queue) { r ->
                Thread(r, "xnotes-cache-bg").apply { isDaemon = true }
            }
        }
        startDebugTick() // resume the HUD ticker if it was left enabled across a detach/reattach
    }

    override fun onDetachedFromWindow() {
        cacheExecutor?.shutdown()
        backgroundExecutor?.shutdown()
        mainHandler.removeCallbacks(debugTick)
        mainHandler.removeCallbacks(sharpDebounce)
        mainHandler.removeCallbacks(warmTick)
        mainHandler.removeCallbacks(warmBurst)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val st = state ?: return
        st.viewportW = w
        st.viewportH = h
        st.relayout()
        if (!st.didInitialFit && w > 0 && h > 0) {
            st.establishInitialView()
        } else if (w != oldw && w > 0) {
            st.reflowFitWidthForResize() // sidebar opened/closed: re-fit to the new width
        }
        st.clampScroll()
        afterLayout?.invoke()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val st = state ?: return
        canvas.drawColor(st.palette.desk.toArgb())
        // Room made and its page's caches rebuilt to hold it: the page draws as any other again.
        st.roomView?.let { v -> if (!v.live && st.roomSettled(v.page)) st.roomView = null }
        val room = st.roomView

        val origin = st.origin()
        val effZoom = st.zoom
        val visible = st.visibleContentRect()
        // Paginated mode shows only the current row; neighbours never draw. Iterate only the pages
        // intersecting the viewport (cached for still frames) instead of scanning all pages.
        val drawable = st.drawablePageRange()
        val visiblePages = st.visiblePages(visible)

        // Resolve the sharp viewport once: the page loop below and the sharp block after it
        // must agree, and when it sits exactly over this frame its opaque base already holds
        // the window background, the paper and the page backgrounds, so blitting the soft
        // layers again underneath is pure overdraw. Skipped then (their builds are still
        // scheduled, so pan strips and zoom-outs keep their soft caches); the live passes
        // and the ink blits stay, so nothing that composites visibly is lost.
        // A settled room (pen lifted, caches catching up) is static, so a sharp frame of it
        // is valid and ends the soft window as soon as it lands; only a live room keeps the
        // sharp path off, since it moves part of a page off what any sharp frame shows.
        val sharpActive = (room == null || !room.live) && st.isPastResolutionCap() && !st.pageFlipAnimating && st.flipOffsetX == 0.0
        val sharpBlit = if (sharpActive) st.sharpViewportBlit() else null
        val sharpExact = sharpBlit != null && sharpBlit.scale == 1.0 && sharpBlit.dx == 0.0 &&
            sharpBlit.dy == 0.0 && st.rotationDeg == 0
        // When a slid/scaled sharp frame is on screen, its opaque base covers every pixel in this
        // rect, so clipping the soft page pass out of it avoids full-page overdraw under the sharp
        // image (pans previously repainted the whole soft page beneath a mostly overlapping sharp
        // frame, then the sharp base and ink on top). Live flow/formulas are redrawn clipped to
        // the blit above, so nothing that sits on the sharp base is lost.
        val sharpCover = if (sharpActive && sharpBlit != null && !sharpExact) {
            val dw = sharpBlit.base.width * sharpBlit.scale
            val dh = sharpBlit.base.height * sharpBlit.scale
            val l = sharpBlit.dx.toFloat()
            val t = sharpBlit.dy.toFloat()
            val rr = (sharpBlit.dx + dw).toFloat()
            val bb = (sharpBlit.dy + dh).toFloat()
            if (rr > 0f && bb > 0f && l < st.viewportW && t < st.viewportH) {
                canvas.save()
                canvas.clipOutRect(l, t, rr, bb)
                true
            } else false
        } else false

        val r = frameRenderer
        r.bind(canvas)
        r.mathPace = MathRendering.Pace.LIVE
        r.save()
        r.translate(origin.x, origin.y)
        r.scale(effZoom, effZoom)

        for (i in visiblePages) {
            val pr = st.pageRects.getOrNull(i) ?: continue
            val page = st.document.pages[i]
            if (room != null && room.page === page) {
                drawRoomPage(r, st, page, pr, room, visible)
                continue
            }

            if (!sharpExact) {
                st.fillPaper(r, page, pr)
                st.backgroundForOrSchedule(page)?.let { blitPageSurface(r, st, page, pr, it.surface) }
            } else {
                // Covered, but keep the soft layers building for the strip the next pan
                // reveals and for the zoom-out that drops back to them.
                st.backgroundForOrSchedule(page)
            }
            // A live caret session lifts the flow out of the ink cache; paint it
            // immediate-mode here (under the ink, over the background) so every
            // keystroke shows without waiting for a cache rebuild. Formulas are
            // never cached, so one that finishes setting shows on the next frame.
            // Skipped when the sharp frame sits exactly over this frame: its own live
            // pass below repaints the same regions, so this would only draw twice.
            if (!sharpExact) {
                r.withSave {
                    r.clipRect(pr)
                    r.translate(pr.left, pr.top)
                    paintUnderInk(r, st, page, st.displayRectToPage(page, visible.translate(-pr.left, -pr.top)))
                }
            }
            if (!sharpExact) {
                st.cacheForOrSchedule(page)?.let { blitPageSurface(r, st, page, pr, it.surface) }
            } else {
                // Still schedule the soft cache for the strip the next pan reveals; the opaque
                // sharp frame already covers the viewport, so blitting soft ink here is pure overdraw.
                st.cacheForOrSchedule(page)
            }
        }
        r.restore()
        if (sharpCover) canvas.restore()

        // Draw the adjacent spread throughout the gesture and settlement animation,
        // with clipping to the actual viewport and no stale sharp overlay.
        val neighbour = st.linkedNeighbourRow()?.let { it to st.linkedNeighbourOffset(it) }
        neighbour?.let { (neighbourRow, offset) ->
            // The neighbour is positioned relative to the current page and viewport;
            // clipping here avoids painting the offscreen part of the strip.
            canvas.save()
            canvas.clipRect(0f, 0f, st.viewportW.toFloat(), st.viewportH.toFloat())
            r.save()
                r.translate(origin.x + offset.x, origin.y + offset.y)
                r.scale(effZoom, effZoom)
                val neighbourOriginX = origin.x + offset.x
                val neighbourOriginY = origin.y + offset.y
                val neighbourVisible = Rect.fromPoints(
                    Pt(-neighbourOriginX / effZoom, -neighbourOriginY / effZoom),
                    Pt((st.viewportW - neighbourOriginX) / effZoom, (st.viewportH - neighbourOriginY) / effZoom),
                )
                for (i in st.rowRanges()[neighbourRow]) {
                    val pr = st.pageRects.getOrNull(i) ?: continue
                    if (!pr.intersects(neighbourVisible)) continue
                    val page = st.document.pages[i]
                    st.fillPaper(r, page, pr)
                    st.backgroundForOrSchedule(page)?.let { blitPageSurface(r, st, page, pr, it.surface) }
                    r.withSave {
                        r.clipRect(pr)
                        r.translate(pr.left, pr.top)
                        paintUnderInk(r, st, page, st.displayRectToPage(page, neighbourVisible.translate(-pr.left, -pr.top)))
                    }
                    st.cacheForOrSchedule(page)?.let { blitPageSurface(r, st, page, pr, it.surface) }
                }
                r.restore()
                canvas.restore()
        }

        // Past the resolution cap, cover the (soft, capped) page caches with a razor-sharp,
        // full-resolution render of just the viewport. While panning we slide the previous sharp
        // render with the content (so short pans stay sharp) and let the soft cache show only in
        // the strip panning into view; once the view settles we re-render the sharp viewport for
        // the new area. A zoom change drops back to the soft caches until the settle re-render.
        // A live room moves part of a page off what any sharp frame shows, so the soft caches
        // serve while the pen drags; a settled room is static and takes the sharp frame like the
        // finished edit it already is.
        if (sharpActive) {
            val blit = sharpBlit
            if (blit != null) {
                val dw = blit.base.width * blit.scale
                val dh = blit.base.height * blit.scale
                r.drawRaster(blit.base, Rect(blit.dx, blit.dy, dw, dh))
                // A lifted flow and the formulas are absent from the sharp ink layer
                // too: draw them live between the sharp base and sharp ink so the
                // stack order holds. Clipped to the blit's own rect: outside it the
                // page loop's live pass already painted them, and a second
                // (translucent) chip on top reads as a lighter band while the slid
                // sharp frame settles.
                if (st.flowLifted || st.paintMath != null || st.paintLiftedUnderText != null) {
                    r.withSave {
                        r.clipRect(Rect(blit.dx, blit.dy, dw, dh))
                        r.translate(origin.x, origin.y)
                        r.scale(st.zoom, st.zoom)
                        for (i in visiblePages) {
                            val pr = st.pageRects.getOrNull(i) ?: continue
                            val page = st.document.pages[i]
                            r.withSave {
                                r.clipRect(pr)
                                r.translate(pr.left, pr.top)
                                paintUnderInk(r, st, page, st.displayRectToPage(page, visible.translate(-pr.left, -pr.top)))
                            }
                        }
                    }
                }
                r.drawRaster(blit.ink, Rect(blit.dx, blit.dy, dw, dh))
                // Off the exact rendered view (panned or zoomed): re-render for where we settle.
                val exact = blit.scale == 1.0 && blit.dx == 0.0 && blit.dy == 0.0
                if (!exact) scheduleSharp() else cancelSharp()
            } else {
                scheduleSharp()
            }
        } else if (!st.pageFlipAnimating && st.flipOffsetX == 0.0) {
            cancelSharp()
            st.clearSharpViewport()
        }

        // Highlighters composite here, over the finished page (paper + background + ink), so
        // their MULTIPLY blend darkens against everything beneath instead of washing it out —
        // matching the live preview. They're few and drawn at screen resolution (so crisp at
        // any zoom); pen/calligraphy ink stays cached underneath.
        r.withSave {
            r.translate(origin.x, origin.y)
            r.scale(st.zoom, st.zoom)
            for (i in visiblePages) {
                val pr = st.pageRects.getOrNull(i) ?: continue
                val page = st.document.pages[i]
                // Page-space visible rect, so off-band highlighters on a tall page skip the composite.
                val visLocal = st.displayRectToPage(page, visible.translate(-pr.left, -pr.top))
                if (room != null && room.page === page) {
                    drawRoomHighlighters(r, st, page, pr, room)
                    continue
                }
                r.withSave {
                    r.clipRect(pr)
                    r.translate(pr.left, pr.top)
                    st.applyPageTransform(r, page)
                    val plan = highlighterPlan(st, page)
                    for (entry in plan) {
                        val item = entry.item
                        if (st.isLiftedItem(item) || !st.document.layers.shows(item) || !item.bounds().intersects(visLocal)) continue
                        // Blit the pre-rendered opaque ribbon at the ink's alpha and blend,
                        // instead of re-tessellating the ribbon every frame. Rebuilds go to
                        // the worker; a highlighter with nothing reusable yet skips frames
                        // until its first bake lands (cold open builds it synchronously).
                        val hc = st.highlighterForDraw(item, page) ?: continue
                        val faint = if (st.fade?.fades(item) == true) com.xnotes.core.audio.InkFade.ALPHA else 1.0
                        // Composited over the finished page, so tape laid over it has to be cut out by hand.
                        val bounds = item.bounds()
                        val covers = coveringTapes(st, entry, bounds)
                        val stickyCovers = coveringStickies(st, entry, bounds)
                        val allCovers = when {
                            covers == null -> stickyCovers
                            stickyCovers == null -> covers
                            else -> ArrayList<List<Pt>>(covers.size + stickyCovers.size).apply { addAll(covers); addAll(stickyCovers) }
                        }
                        r.withSave {
                            if (allCovers != null) r.clipOutPolygons(allCovers)
                            r.drawRasterBlended(hc.surface, hc.cover, item.renderColor.a / 255.0 * faint, item.blendMode)
                        }
                    }
                }
            }
        }

        // Outlines go on last, over each page's soft edge and the sharp viewport alike.
        if (st.pageBorders) {
            borderPaint.color = st.palette.paperBorder.toArgb()
            for (i in visiblePages) {
                val pr = st.pageRects.getOrNull(i) ?: continue
                drawPageBorder(canvas, pr, st.zoom, origin)
            }
            neighbour?.let { (row, offset) ->
                for (i in st.rowRanges()[row]) {
                    st.pageRects.getOrNull(i)?.let { drawPageBorder(canvas, it, st.zoom, origin + offset) }
                }
            }
        }

        drawOverlay?.invoke(r, canvas)
        drawPageChrome?.invoke(canvas, st)

        // Elastic "pull past the end to add a page" affordance, on top of everything (viewport space).
        if (st.overscrollY > 1.0) {
            drawOverscrollIndicator(canvas, st)
        } else if (!st.verticalScroll && st.flipOffsetX > 1.0 && st.currentRow >= st.rowRanges().size - 1) {
            drawFlipAddPageIndicator(canvas, st)
        }

        drawScrollbar(canvas, st)

        st.prefetchAndPrune()

        // Debug HUD on top, reading the just-pruned cache state (viewport space).
        debugOverlay.sampleFrame(System.nanoTime())
        debugOverlay.draw(r, st)

        // A formula still being set shimmers in its place; keep the sweep moving until it lands.
        if (r.standIns > 0) postInvalidateDelayed(SHIMMER_FRAME_MS)
    }

    /**
     * The page room is being drawn through ([CanvasState.roomView]): its old layers cut at the room,
     * the near part where it was and the far part moved on, with paper ruled where room opens. What
     * the cut cannot split is drawn live where it stays. A layer rebuilt since is drawn as it is.
     */
    private fun drawRoomPage(r: AndroidRenderer, st: CanvasState, page: Page, pr: Rect, v: RoomView, visible: Rect) {
        st.fillPaper(r, page, pr)
        // Asked for so a settled room's changed footprint schedules the rebuilds that end it.
        st.backgroundForOrSchedule(page)
        st.cacheForOrSchedule(page)
        val bg = st.rawBackgroundCache(page)
        val ink = st.rawInkCache(page)
        r.withSave {
            r.clipRect(pr)
            r.translate(pr.left, pr.top)
            st.applyPageTransform(r, page)
            if (bg != null) {
                when {
                    bg.cover != v.cover -> r.drawRaster(bg.surface, bg.cover)
                    // A plain page's ruling is laid for the page, not carried by what is on it.
                    page.pdfPage == null -> r.drawRaster(bg.surface, bg.cover)
                    else -> drawCut(r, bg.surface, bg.cover, v)
                }
            }
            if (bg == null || bg.cover == v.cover) st.paintRoomPaper?.invoke(v, r)
        }
        r.withSave {
            r.clipRect(pr)
            r.translate(pr.left, pr.top)
            paintUnderInk(r, st, page, st.displayRectToPage(page, visible.translate(-pr.left, -pr.top)))
        }
        r.withSave {
            r.clipRect(pr)
            r.translate(pr.left, pr.top)
            st.applyPageTransform(r, page)
            // What stays put is out of the old ink layer, so it is drawn here until a layer that holds it lands.
            // Content paints inverted per page; the blits above and below stay raw (finished layers).
            val rr = st.contentRenderer(r, page)
            try {
                val old = ink == null || ink.cover == v.cover
                if (old) for (item in v.fills) st.paintItem(item, rr)
                if (ink != null) {
                    if (ink.cover == v.cover) drawCut(r, ink.surface, ink.cover, v) else r.drawRaster(ink.surface, ink.cover)
                }
                if (old) for (item in v.over) st.paintItem(item, rr)
            } finally {
                st.resetContentRenderer(r)
            }
        }
    }

    /** [surface], a page layer built for [cover], drawn cut at [v]'s room: what lay before it in place, what lay past it moved on. */
    private fun drawCut(r: AndroidRenderer, surface: com.xnotes.core.pal.RasterSurface, cover: Rect, v: RoomView) {
        val far = 1e9
        r.withSave {
            r.clipRect(if (v.sideways) Rect.ltrb(-far, -far, v.split, far) else Rect.ltrb(-far, -far, far, v.split))
            r.drawRaster(surface, cover)
        }
        r.withSave {
            if (v.sideways) r.translate(v.shift, 0.0) else r.translate(0.0, v.shift)
            r.clipRect(if (v.sideways) Rect.ltrb(v.resume, -far, far, far) else Rect.ltrb(-far, v.resume, far, far))
            r.drawRaster(surface, cover)
        }
    }

    /**
     * The room page's highlights while the pen drags: each cut at the room like the layers under
     * it. Once committed, the room no longer moves: highlights draw whole at their committed
     * spots instead (anchored ones already drew with the page's fills/over, so they are skipped
     * here). Built synchronously: an async bake would show moved ink a frame late at its old spot.
     */
    private fun drawRoomHighlighters(r: AndroidRenderer, st: CanvasState, page: Page, pr: Rect, v: RoomView) {
        if (!v.live) {
            drawSettledRoomHighlighters(r, st, page, pr, v)
            return
        }
        val far = 1e9
        r.withSave {
            r.clipRect(pr)
            r.translate(pr.left, pr.top)
            st.applyPageTransform(r, page)
            for (item in page.items) {
                if (item.omittedBy != 0 || item !is Stroke || !item.isHighlighterInk() || st.isLiftedItem(item) || !st.document.layers.shows(item)) continue
                val hc = st.highlighterForDraw(item, page) ?: continue
                val faint = if (st.fade?.fades(item) == true) com.xnotes.core.audio.InkFade.ALPHA else 1.0
                val alpha = item.renderColor.a / 255.0 * faint
                r.withSave {
                    r.clipRect(if (v.sideways) Rect.ltrb(-far, -far, v.split, far) else Rect.ltrb(-far, -far, far, v.split))
                    r.drawRasterBlended(hc.surface, hc.cover, alpha, item.blendMode)
                }
                r.withSave {
                    if (v.sideways) r.translate(v.shift, 0.0) else r.translate(0.0, v.shift)
                    r.clipRect(if (v.sideways) Rect.ltrb(v.resume, -far, far, far) else Rect.ltrb(-far, v.resume, far, far))
                    r.drawRasterBlended(hc.surface, hc.cover, alpha, item.blendMode)
                }
            }
        }
    }

    /**
     * The highlights a settled room's page keeps out of its ink cache: composited live like on any
     * finished page, at their committed positions. Anchored ones already drew with the page's
     * fills/over — unless the ink layer is fresh, which holds everything but highlights and so
     * needs no fills — so only the undrawn ones composite here. Built synchronously: an async
     * bake would show moved ink a frame late at its old spot.
     */
    private fun drawSettledRoomHighlighters(r: AndroidRenderer, st: CanvasState, page: Page, pr: Rect, v: RoomView) {
        val ink = st.rawInkCache(page)
        val drewOver = ink == null || ink.cover == v.cover
        r.withSave {
            r.clipRect(pr)
            r.translate(pr.left, pr.top)
            st.applyPageTransform(r, page)
            for (entry in highlighterPlan(st, page)) {
                val item = entry.item
                if (item.omittedBy != 0 || st.isLiftedItem(item) || !st.document.layers.shows(item)) continue
                if (drewOver && item in v.anchored) continue // drew with the fills/over
                val hc = st.highlighterCacheFor(item, page)
                val faint = if (st.fade?.fades(item) == true) com.xnotes.core.audio.InkFade.ALPHA else 1.0
                val alpha = item.renderColor.a / 255.0 * faint
                val bounds = item.bounds()
                val covers = coveringTapes(st, entry, bounds)
                val stickyCovers = coveringStickies(st, entry, bounds)
                val allCovers = when {
                    covers != null && stickyCovers != null -> covers + stickyCovers
                    covers != null -> covers
                    else -> stickyCovers
                }
                r.withSave {
                    if (allCovers != null) r.clipOutPolygons(allCovers)
                    r.drawRasterBlended(hc.surface, hc.cover, alpha, item.blendMode)
                }
            }
        }
    }

    /**
     * The bodies of the covered tapes laid after a highlighter over [bounds], or null for none.
     * Uses the cached plan's candidate tapes instead of rescanning every later page item.
     */
    private fun coveringTapes(st: CanvasState, plan: HlPlanEntry, bounds: Rect): List<List<Pt>>? {
        var out: ArrayList<List<Pt>>? = null
        for (k in plan.tapeStart until plan.tapes.size) {
            val t = plan.tapes[k].second
            if (t.omittedBy != 0 || t.peeled || st.isLiftedItem(t) || !st.document.layers.shows(t) || !t.bounds().intersects(bounds)) continue
            (out ?: ArrayList<List<Pt>>().also { out = it }).addAll(t.shape.body)
        }
        return out
    }

    /**
     * Every sticky note on the page overlapping [bounds], as paper quads. Uses the cached plan's
     * sticky candidates instead of walking every item per highlighter per frame.
     */
    private fun coveringStickies(st: CanvasState, plan: HlPlanEntry, bounds: Rect): List<List<Pt>>? {
        var out: ArrayList<List<Pt>>? = null
        for (s in plan.stickies) {
            if (s.omittedBy != 0 || st.isLiftedItem(s) || !st.document.layers.shows(s) || !s.bounds().intersects(bounds)) continue
            val b = s.bounds()
            val quad = listOf(b.topLeft, Pt(b.right, b.top), Pt(b.right, b.bottom), Pt(b.left, b.bottom))
            (out ?: ArrayList<List<Pt>>().also { out = it }).add(quad)
        }
        return out
    }

    /**
     * What goes live between a page's background and its ink cache: the fills under its typed text
     * that the cache leaves out, a lifted flow, and the formulas. [r] stands at the page's display origin.
     */
    private fun paintUnderInk(r: AndroidRenderer, st: CanvasState, page: Page, region: Rect) {
        // The frame renderer is shared across pages: wrap per page and reset afterwards so
        // blits of finished surfaces (and other pages) never see inversion flags or colors.
        val rr = st.contentRenderer(r, page)
        try {
            rr.withSave {
                st.applyPageTransform(rr, page)
                st.paintUnderText(page, rr, region)
            }
            st.paintLiftedUnderText?.invoke(page, rr)
            rr.withSave {
                st.applyPageTransform(rr, page)
                if (st.flowLifted) st.paintFlow?.invoke(page, rr, region)
                st.paintMath?.invoke(page, rr, region)
            }
        } finally {
            st.resetContentRenderer(r)
        }
    }

    /** Fires once the view has been still for [SHARP_SETTLE_MS], rendering the sharp viewport.
     *  Guarded by [sharpPending] so a continuous pan does not churn remove/post per frame.
     *  If a build is already in flight the request is parked for the draw loop's next settle
     *  pass instead of being dropped: otherwise a settle with no further frames leaves stale
     *  soft content on screen until the next touch. The parked pass never stacks an
     *  immediate rebuild behind a discarded pan-frame build. */
    private val sharpDebounce = Runnable {
        sharpPending = false
        val st = state
        if (st != null && st.isSharpBuildPending) st.retrySharpViewport()
        else st?.requestSharpViewport()
    }
    private var sharpPending = false

    private fun scheduleSharp() {
        // Sliding window: every inexact frame re-arms the timer so a settle render is
        // only requested once the view has actually been still for SHARP_SETTLE_MS. Firing
        // mid-pan would start a viewport encode that is discarded on publish while fresher
        // cache builds wait behind it on the single worker.
        mainHandler.removeCallbacks(sharpDebounce)
        sharpPending = true
        mainHandler.postDelayed(sharpDebounce, SHARP_SETTLE_MS)
    }

    private fun cancelSharp() {
        if (!sharpPending) return
        mainHandler.removeCallbacks(sharpDebounce)
        sharpPending = false
    }

    /** Outline [pr] in the device pixel row or column each edge falls in, so zooming never smears or splits it. */
    private fun drawPageBorder(canvas: Canvas, pr: Rect, zoom: Double, origin: Pt) {
        val l = ceil(pr.left * zoom + origin.x).toFloat() - 1f
        val t = ceil(pr.top * zoom + origin.y).toFloat() - 1f
        val r = floor(pr.right * zoom + origin.x).toFloat()
        val b = floor(pr.bottom * zoom + origin.y).toFloat()
        canvas.drawRect(l, t, r + 1f, t + 1f, borderPaint)
        canvas.drawRect(l, b, r + 1f, b + 1f, borderPaint)
        canvas.drawRect(l, t + 1f, l + 1f, b, borderPaint)
        canvas.drawRect(r, t + 1f, r + 1f, b, borderPaint)
    }

    /** Blit a page-space cache surface into the page's display rect, rotated per the view. The
     *  surface covers the page's whole footprint (margins included), so it blits at [CanvasState.footprint]. */
    private fun blitPageSurface(r: AndroidRenderer, st: CanvasState, page: Page, pr: Rect, surface: com.xnotes.core.pal.RasterSurface) {
        if (st.rotationDeg == 0) {
            r.drawRaster(surface, pr)
            return
        }
        r.withSave {
            r.translate(pr.left, pr.top)
            st.applyPageTransform(r, page)
            r.drawRaster(surface, st.footprint(page))
        }
    }

    /**
     * Draw the elastic add-page badge in the gap the pull opens below the last page: an accent
     * progress ring with a "+" that closes to a full circle once the pull is far enough to release.
     * Everything fades in with the stretch so a small accidental tug shows almost nothing.
     */
    private fun drawOverscrollIndicator(canvas: Canvas, st: CanvasState) {
        val over = st.overscrollY
        if (st.pageRects.isEmpty()) return
        val d = resources.displayMetrics.density
        val progress = (over / InteractionController.OVERSCROLL_TRIGGER).coerceIn(0.0, 1.0).toFloat()
        val radius = (16f * d) * (0.8f + 0.2f * progress)

        val last = st.pageRects.last()
        val anchor = st.contentToViewport(Pt(last.centerX, last.bottom))
        val cx = anchor.x.toFloat().coerceIn(0f, st.viewportW.toFloat())
        // Pin the badge just below the page's bottom edge so it rises into the gap, never over the page.
        val cy = anchor.y.toFloat() + 12f * d + radius
        drawAddPageBadge(canvas, st, cx, cy, radius, progress, over / (InteractionController.OVERSCROLL_TRIGGER * 0.4))
    }

    /**
     * The same badge for the paginated strip, in the gap the edge-pull opens past the last page.
     * Only the last row shows it — an earlier row's pull flips to the next page instead.
     */
    private fun drawFlipAddPageIndicator(canvas: Canvas, st: CanvasState) {
        val pull = st.flipOffsetX
        val rows = st.rowRanges()
        val lastPage = rows.lastOrNull()?.last ?: return
        val rect = st.pageRects.getOrNull(lastPage) ?: return
        val d = resources.displayMetrics.density
        val threshold = PaginatedFlipPolicy.addPageThreshold(st.viewportW, st.devicePxPerDp)
        val progress = (pull / threshold).coerceIn(0.0, 1.0).toFloat()
        val radius = (16f * d) * (0.8f + 0.2f * progress)

        val anchor = st.contentToViewport(Pt(rect.right, rect.centerY))
        val cx = anchor.x.toFloat() + 12f * d + radius
        val cy = anchor.y.toFloat().coerceIn(radius + 8f * d, st.viewportH.toFloat() - radius - 24f * d)
        drawAddPageBadge(canvas, st, cx, cy, radius, progress, pull / (threshold * 0.4))
    }

    /** The shared add-page badge: progress ring, "+", and the pull/release caption under it. */
    private fun drawAddPageBadge(
        canvas: Canvas,
        st: CanvasState,
        cx: Float,
        cy: Float,
        radius: Float,
        progress: Float,
        rawAlpha: Double,
    ) {
        val d = resources.displayMetrics.density
        val alpha = rawAlpha.coerceIn(0.0, 1.0).toFloat()
        val ready = progress >= 1f
        val accent = st.palette.accent.toArgb()
        val dim = st.palette.textDim.toArgb()

        // Faint full track behind the progress.
        overscrollStroke.color = dim
        overscrollStroke.alpha = (45 * alpha).toInt()
        overscrollStroke.strokeWidth = 2.5f * d
        canvas.drawCircle(cx, cy, radius, overscrollStroke)

        // Accent progress ring (closes to a full circle once armed) with a "+", never filled solid.
        overscrollStroke.color = accent
        overscrollStroke.alpha = (255 * alpha).toInt()
        overscrollStroke.strokeWidth = 2.8f * d
        overscrollArc.set(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(overscrollArc, -90f, 360f * progress, false, overscrollStroke)
        drawPlus(canvas, cx, cy, radius * 0.46f, accent, (255 * alpha).toInt(), 2.4f * d)

        overscrollText.color = if (ready) accent else dim
        overscrollText.alpha = (235 * alpha).toInt()
        overscrollText.textSize = 11f * d
        canvas.drawText(if (ready) releaseLabel else pullLabel, cx, cy + radius + 16f * d, overscrollText)
    }

    /** A centred "+" glyph (two rounded strokes) for the overscroll badge. */
    private fun drawPlus(canvas: Canvas, cx: Float, cy: Float, half: Float, color: Int, a: Int, w: Float) {
        overscrollStroke.color = color
        overscrollStroke.alpha = a
        overscrollStroke.strokeWidth = w
        canvas.drawLine(cx - half, cy, cx + half, cy, overscrollStroke)
        canvas.drawLine(cx, cy - half, cx, cy + half, overscrollStroke)
    }

    /** Request a vsync-aligned repaint (rides the display refresh while drawing). */
    fun requestRender() = postInvalidateOnAnimation()

    /**
     * Repaint just the live overlay's damage (in view px): a 120 Hz pointer
     * stream from the far side invalidates a small rect instead of the view.
     */
    fun requestLiveRender(rect: com.xnotes.core.geometry.Rect?) {
        if (rect == null) {
            requestRender()
            return
        }
        postInvalidate(rect.left.toInt() - 1, rect.top.toInt() - 1, rect.right.toInt() + 1, rect.bottom.toInt() + 1)
    }

    /**
     * Repaint, and run [action] once that frame has been handed to the compositor.
     *
     * The front buffer's handover needs it: the pad may only come down after the canvas has
     * actually put the committed stroke on screen, and a plain [requestRender] says nothing about
     * when that happened. A timer backs the callback up rather than replacing it, because a
     * handover that never finishes leaves the pad holding the last stroke forever.
     */
    fun publishThen(action: () -> Unit) {
        var done = false
        val once = Runnable {
            if (done) return@Runnable
            done = true
            action()
        }
        // A detached view has no live observer to register with, and the timer covers it.
        if (android.os.Build.VERSION.SDK_INT >= 29 && isAttachedToWindow) {
            runCatching { viewTreeObserver.registerFrameCommitCallback(once) }
        }
        mainHandler.postDelayed(once, FRAME_COMMIT_TIMEOUT_MS)
        requestRender()
    }

    /**
     * Take the pen's samples as the driver produces them rather than batched to the frame the view
     * tree is about to draw.
     *
     * Only while the front buffer has the stroke. There the canvas is not drawing the ink at all,
     * so a batch is pure delay; on the ordinary path it is doing a job, since one frame's samples
     * collapse into one repaint and a stroke re-filled per sample gets slower as it grows.
     */
    fun setUnbufferedStylus(on: Boolean) {
        if (android.os.Build.VERSION.SDK_INT < 30) return
        requestUnbufferedDispatch(
            if (on) android.view.InputDevice.SOURCE_STYLUS else android.view.InputDevice.SOURCE_CLASS_NONE,
        )
    }

    companion object {
        /** Max gesture duration (ms) still counted as a tap. */
        private const val TAP_TIMEOUT_MS = 500L

        /** Max centroid drift (viewport px) the four fingers may wander and still tap. */
        private const val TAP_SLOP = 40.0

        /** How long the view must be still before the sharp viewport is rendered (ms). */
        private const val SHARP_SETTLE_MS = 90L

        /** Repaint interval (ms) while a formula's stand-in shimmers. */
        private const val SHIMMER_FRAME_MS = 33L

        /** Idle repaint interval (ms) while the debug HUD is visible, so its FPS falls to 0. */
        private const val DEBUG_TICK_MS = 250L

        /**
         * Keep-warm heartbeat (ms): static frames stay cheap (identical pixels, caches already
         * built) while holding vsync, the render thread and the clocks off their floor, mirroring
         * the infinite canvas's linger. Slow enough to cost nothing measurable. Beats back off
         * while idle, so a long pause still ends instead of drawing forever.
         */
        private const val WARM_BEAT_MS = 150L

        /** Slowest keep-warm beat while idling (ms); beats double from [WARM_BEAT_MS] to here. */
        private const val WARM_BEAT_MAX_MS = 1200L

        /** How long after the last touch static heartbeat frames keep going (ms). */
        private const val WARM_LINGER_MS = 5000L

        /** Delay (ms) of the second warm frame after contact, past the first vsync. */
        private const val WARM_BURST_MS = 16L

        /** Drawn scrollbar thumb width (dp), matching the side panel's. */
        private const val SCROLLBAR_WIDTH_DP = 8f

        /** Touch band width (dp) that grabs the scrollbar — wider than the drawn bar for fingers. */
        private const val SCROLLBAR_TOUCH_DP = 16f

        /** How far past either end of the thumb (dp) a touch still grabs it. */
        private const val SCROLLBAR_SLOP_DP = 8f

        /** Minimum thumb length (dp), matching the side panel's. */
        private const val SCROLLBAR_MIN_THUMB_DP = 28f

        /** How long [publishThen] waits for a frame before running the action anyway (ms). */
        private const val FRAME_COMMIT_TIMEOUT_MS = 120L
    }
}
