package com.xnotes.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorPath
import com.xnotes.canvas.CanvasState
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.HtmlPage
import com.xnotes.core.model.HtmlPageLayout
import com.xnotes.core.model.Page
import com.xnotes.ui.icons.XnotesIcons
import kotlin.math.abs
import kotlin.math.max

/** Per-page runtime state shared by the Compose host and the canvas-drawn header. */
internal class HtmlPageRuntime {
    var page: Page? = null
    var html: HtmlPage? = null
    var running: Boolean = false
    var annotating: Boolean = false
    var reloadGen: Int = 0
    var sourceEditorOpen: Boolean = false
    var formatDialogOpen: Boolean = false
    /** Effective network gate: global Browser prefs Offline only AND the page's own allow flag. */
    var networkAllowed: Boolean = false

    fun bind(page: Page, html: HtmlPage) {
        if (this.page === page && this.html === html) return
        this.page = page
        this.html = html
        running = false
        annotating = false
        reloadGen = 0
        sourceEditorOpen = false
        formatDialogOpen = false
    }
}

internal enum class HtmlHeaderAction { STOP, RELOAD, PLAY, RESET, ANNOTATE, EDIT_SOURCE, FORMAT, PREV, NEXT }

internal class HtmlHeaderButton(val action: HtmlHeaderAction, val rect: Rect)

internal class HtmlHeaderGeometry(
    val bar: Rect,
    val titleRect: Rect,
    val buttons: List<HtmlHeaderButton>,
)

/** Viewport rectangle of a page-space rect; null while the page is not laid out. */
internal fun htmlPageViewportRect(st: CanvasState, pageIndex: Int, pageSpace: Rect): Rect? {
    val page = st.document.pages.getOrNull(pageIndex) ?: return null
    val content = st.fromPageSpaceRect(pageIndex, pageSpace)
    val tl = st.contentToViewport(Pt(content.left, content.top))
    val br = st.contentToViewport(Pt(content.right, content.bottom))
    return Rect(minOf(tl.x, br.x), minOf(tl.y, br.y), abs(br.x - tl.x), abs(br.y - tl.y))
}

/** Whether any part of the page's HTML body is inside the visible canvas viewport. */
internal fun htmlPageBodyVisible(st: CanvasState, pageIndex: Int, page: Page): Boolean {
    if (st.viewportW <= 0 || st.viewportH <= 0) return false
    val body = htmlPageViewportRect(st, pageIndex, HtmlPageLayout.bodyRect(page)) ?: return false
    return body.right > 0.0 && body.left < st.viewportW.toDouble() &&
        body.bottom > 0.0 && body.top < st.viewportH.toDouble()
}

/** Fixed page-space layout of the host header, mapped to viewport pixels for the current zoom. */
internal fun htmlHeaderGeometry(
    st: CanvasState,
    pageIndex: Int,
    page: Page,
    running: Boolean,
): HtmlHeaderGeometry? {
    val bar = htmlPageViewportRect(st, pageIndex, HtmlPageLayout.headerRect(page)) ?: return null
    if (bar.w <= 1.0 || bar.h <= 1.0) return null
    val h = bar.h
    val btn = h * 0.68
    val pad = h * 0.12
    val gap = h * 0.06
    val actions = ArrayList<HtmlHeaderAction>(8)
    if (running) {
        actions.add(HtmlHeaderAction.STOP)
        actions.add(HtmlHeaderAction.RELOAD)
    } else {
        actions.add(HtmlHeaderAction.PLAY)
        actions.add(HtmlHeaderAction.RESET)
    }
    actions.add(HtmlHeaderAction.ANNOTATE)
    actions.add(HtmlHeaderAction.EDIT_SOURCE)
    actions.add(HtmlHeaderAction.FORMAT)
    actions.add(HtmlHeaderAction.PREV)
    actions.add(HtmlHeaderAction.NEXT)
    val total = actions.size * btn + (actions.size - 1) * gap
    var x = bar.right - pad - total
    val cy = bar.top + bar.h / 2.0
    val buttons = ArrayList<HtmlHeaderButton>(actions.size)
    for (a in actions) {
        buttons.add(HtmlHeaderButton(a, Rect(x, cy - btn / 2.0, btn, btn)))
        x += btn + gap
    }
    val titleLeft = bar.left + pad * 2.0
    val titleRight = (buttons.firstOrNull()?.rect?.left ?: (bar.right - pad)) - pad
    val titleRect = Rect(titleLeft, bar.top, (titleRight - titleLeft).coerceAtLeast(0.0), bar.h)
    return HtmlHeaderGeometry(bar, titleRect, buttons)
}

/**
 * Draws the interactive HTML page's host header directly into the canvas frame, so its position
 * and scale can never lag or flicker behind the page during zoom/pan. All metrics derive from the
 * current viewport header rect, keeping the layout fixed relative to the page at every zoom level.
 */
internal class HtmlPageChromeRenderer {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val iconBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val tmpRect = RectF()
    private var cachedTitle: String? = null
    private var cachedTitleKey: String? = null

    fun draw(canvas: Canvas, st: CanvasState, rt: HtmlPageRuntime) {
        val visible = st.visiblePages(st.visibleContentRect())
        for (idx in visible) {
            val page = st.document.pages.getOrNull(idx) ?: continue
            val html = page.htmlPage ?: continue
            val runtimePage = rt.page === page && rt.html === html
            val running = runtimePage && rt.running
            val annotating = runtimePage && rt.annotating
            val geo = htmlHeaderGeometry(st, idx, page, running) ?: continue
            drawHeader(canvas, st, html, geo, running, annotating)
        }
    }

    private fun drawHeader(
        canvas: Canvas,
        st: CanvasState,
        html: HtmlPage,
        geo: HtmlHeaderGeometry,
        running: Boolean,
        annotating: Boolean,
    ) {
        val bar = geo.bar
        val palette = st.palette
        canvas.save()
        // Background and hairline border follow the page-space header rect exactly.
        fill.color = palette.panel.toArgb()
        tmpRect.set(bar.left.toFloat(), bar.top.toFloat(), bar.right.toFloat(), bar.bottom.toFloat())
        canvas.drawRect(tmpRect, fill)
        val bw = max(1f, bar.h.toFloat() * 0.013f)
        stroke.color = palette.border.toArgb()
        stroke.strokeWidth = bw
        canvas.drawRect(
            bar.left.toFloat() + bw / 2f,
            bar.top.toFloat() + bw / 2f,
            bar.right.toFloat() - bw / 2f,
            bar.bottom.toFloat() - bw / 2f,
            stroke,
        )

        // Title, fitted once here instead of Compose re-layout on every zoom frame.
        val titleSize = (bar.h * 0.36).toFloat().coerceAtLeast(1f)
        text.color = palette.text.toArgb()
        text.textSize = titleSize
        val rawTitle = html.title.ifBlank { "Interactive page" }
        val title = fitTitle(rawTitle, geo.titleRect.w.toFloat(), titleSize)
        val fm = text.fontMetrics
        val baseline = (bar.top + bar.h / 2.0 - (fm.ascent + fm.descent) / 2.0).toFloat()
        if (geo.titleRect.w > 1.0) {
            canvas.save()
            canvas.clipRect(
                geo.titleRect.left.toFloat(),
                geo.titleRect.top.toFloat(),
                geo.titleRect.right.toFloat(),
                geo.titleRect.bottom.toFloat(),
            )
            canvas.drawText(title, geo.titleRect.left.toFloat(), baseline, text)
            canvas.restore()
        }

        for (b in geo.buttons) {
            val r = b.rect
            if (b.action == HtmlHeaderAction.ANNOTATE && annotating) {
                iconBg.color = palette.selectionBackground.toArgb()
                val radius = (r.w * 0.24).toFloat()
                tmpRect.set(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat())
                canvas.drawRoundRect(tmpRect, radius, radius, iconBg)
            }
            val tint = when (b.action) {
                HtmlHeaderAction.PLAY -> palette.accent
                HtmlHeaderAction.STOP -> palette.text
                HtmlHeaderAction.ANNOTATE ->
                    if (annotating) palette.selectionForeground else palette.textDim
                else -> palette.textDim
            }
            val vector = iconFor(b.action)
            val side = (r.w * 0.62).toFloat().coerceAtLeast(1f)
            val path = XnotesIcons.androidPath(vector)
            val viewport = max(vector.viewportWidth, vector.viewportHeight).coerceAtLeast(1f)
            val s = side / viewport
            val left = (r.center.x - side / 2.0).toFloat()
            val top = (r.center.y - side / 2.0).toFloat()
            icon.color = tint.toArgb()
            canvas.save()
            canvas.translate(left, top)
            canvas.scale(s, s)
            canvas.drawPath(path, icon)
            canvas.restore()
        }
        canvas.restore()
    }

    private fun fitTitle(raw: String, maxWidth: Float, sizePx: Float): String {
        if (maxWidth <= 0f || raw.isEmpty()) return raw
        val key = "$sizePx|${maxWidth.toInt()}|$raw"
        if (key == cachedTitleKey) return cachedTitle ?: raw
        val out = if (text.measureText(raw) <= maxWidth) raw else {
            val ellipsis = "…"
            var lo = 0
            var hi = raw.length
            while (lo < hi) {
                val mid = (lo + hi + 1) / 2
                val candidate = raw.substring(0, mid).trimEnd() + ellipsis
                if (text.measureText(candidate) <= maxWidth) lo = mid else hi = mid - 1
            }
            if (lo <= 0) ellipsis else raw.substring(0, lo).trimEnd() + ellipsis
        }
        cachedTitleKey = key
        cachedTitle = out
        return out
    }

    private fun iconFor(action: HtmlHeaderAction): ImageVector = when (action) {
        HtmlHeaderAction.STOP -> XnotesIcons.stop
        HtmlHeaderAction.RELOAD, HtmlHeaderAction.RESET -> XnotesIcons.restore
        HtmlHeaderAction.PLAY -> XnotesIcons.play
        HtmlHeaderAction.ANNOTATE -> XnotesIcons.edit
        HtmlHeaderAction.EDIT_SOURCE -> XnotesIcons.textCode
        HtmlHeaderAction.FORMAT -> XnotesIcons.pageSize
        HtmlHeaderAction.PREV -> XnotesIcons.prev
        HtmlHeaderAction.NEXT -> XnotesIcons.next
    }
}

/** Canvas-side hit testing for the header buttons drawn by [HtmlPageChromeRenderer]. */
internal class HtmlHeaderTouchHandler(
    private val st: CanvasState,
    private val rt: HtmlPageRuntime,
) {
    private var activePageIndex = -1
    private var downInsideBar = false
    private var pressed: HtmlHeaderButton? = null

    private fun geometryFor(idx: Int): HtmlHeaderGeometry? {
        val page = st.document.pages.getOrNull(idx) ?: return null
        val html = page.htmlPage ?: return null
        val running = rt.running && rt.page === page && rt.html === html
        return htmlHeaderGeometry(st, idx, page, running)
    }

    fun onTouch(ev: MotionEvent): Boolean {
        val p = Pt(ev.x.toDouble(), ev.y.toDouble())
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePageIndex = -1
                downInsideBar = false
                pressed = null
                for (idx in st.visiblePages(st.visibleContentRect())) {
                    val geo = geometryFor(idx) ?: continue
                    if (!inside(geo.bar, p)) continue
                    activePageIndex = idx
                    downInsideBar = true
                    pressed = geo.buttons.firstOrNull { inside(it.rect, p) }
                    return true
                }
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!downInsideBar) return false
                val geo = geometryFor(activePageIndex)
                val held = pressed
                if (geo == null || (held != null && !inside(held.rect, p))) pressed = null
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!downInsideBar) return false
                val hit = pressed?.takeIf { inside(it.rect, p) }
                val idx = activePageIndex
                downInsideBar = false
                pressed = null
                activePageIndex = -1
                if (hit != null) onAction?.invoke(hit.action, idx)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                val was = downInsideBar
                downInsideBar = false
                pressed = null
                activePageIndex = -1
                return was
            }
            else -> {
                if (!downInsideBar) return false
                if (ev.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                    // A second finger on the header becomes a page pinch; stop consuming it.
                    downInsideBar = false
                    pressed = null
                    activePageIndex = -1
                    return false
                }
                return true
            }
        }
    }

    var onAction: ((HtmlHeaderAction, Int) -> Unit)? = null

    private fun inside(r: Rect, p: Pt): Boolean =
        p.x >= r.left && p.x <= r.right && p.y >= r.top && p.y <= r.bottom
}
