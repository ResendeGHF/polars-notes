package com.xnotes.core.model

import com.xnotes.core.geometry.Affine
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.pal.FontFace
import com.xnotes.core.pal.FontSpec
import com.xnotes.core.pal.HAlign
import com.xnotes.core.pal.Pen
import com.xnotes.core.pal.Renderer
import com.xnotes.core.pal.TextFlags
import kotlin.math.roundToInt

/** A compact canvas shortcut that opens an interactive HTML page or URL in the floating browser. */
class BrowserAnchorItem(
    var rect: Rect,
    var title: String = DEFAULT_TITLE,
    /** Web URL for a live page, empty for an inline HTML shortcut. */
    var url: String = "",
    /** Inline local HTML source for an imported shortcut (bounded at import time). */
    var html: String = "",
    var color: Rgba = DEFAULT_COLOR,
    /** Optional CSS background colour applied when this shortcut's HTML is rendered. */
    var htmlColor: Rgba? = null,
    /** Per-item network permission stored in the note; effective only when Browser prefs allow it too. */
    var allowNetwork: Boolean = false,
    /** Per-item history/cookie persistence permission; effective only when global private mode is off. */
    var allowStorage: Boolean = false,
    /** Bounded JSON snapshot of this item's browser session, empty unless [allowStorage] is on. */
    var sessionJson: String = "",
) : CanvasItem {
    override val kind = KIND
    override var layer = 0
    override val resizable = false
    override val mirrorable = false
    override var locked = false
    override var link: String? = null
    override var group: Int? = null
    override var omittedBy = 0
    override var sync: SyncMark? = null
    var uid: String = ""

    fun iconRect(): Rect = Rect(rect.x, rect.y, ICON_SIZE, ICON_SIZE)
    override fun bounds(): Rect = iconRect()
    override fun paintBounds(): Rect = bounds().outset(5.0).union(labelRect()?.outset(2.0) ?: bounds())
    fun labelRect(): Rect = Rect(iconRect().centerX - LABEL_WIDTH / 2.0, bounds().bottom + 4.0, LABEL_WIDTH, LABEL_HEIGHT)

    override fun translate(dx: Double, dy: Double) { rect = rect.translate(dx, dy) }
    override fun contains(p: Pt): Boolean = bounds().contains(p)
    override fun centroid(): Pt = bounds().center
    override fun intersectsCircle(cx: Double, cy: Double, radius: Double): Boolean =
        bounds().distanceTo(Pt(cx, cy)) <= radius

    override fun snapshotGeometry(): GeometrySnapshot = BrowserSnap(rect, title, url, html, color, htmlColor, allowNetwork, allowStorage, sessionJson)
    override fun restoreGeometry(snap: GeometrySnapshot) {
        if (snap !is BrowserSnap) return
        rect = snap.rect; title = snap.title; url = snap.url; html = snap.html; color = snap.color
        htmlColor = snap.htmlColor; allowNetwork = snap.allowNetwork; allowStorage = snap.allowStorage; sessionJson = snap.sessionJson
    }

    override fun applyTransform(t: Affine) {
        val c = t.apply(rect.center)
        rect = Rect(c.x - ICON_SIZE / 2.0, c.y - ICON_SIZE / 2.0, ICON_SIZE, ICON_SIZE)
    }

    override fun paint(r: Renderer) {
        val b = iconRect()
        val paper = color.withAlpha(255)
        val edge = shade(color, 0.18)
        val fg = if (color.luminance() > 0.5) Rgba(28, 32, 40, 255) else Rgba(248, 250, 252, 255)
        val body = MathStudioInstanceItem.roundedOutline(b, RADIUS, 8)
        r.fillPolygon(MathStudioInstanceItem.roundedOutline(Rect(b.x, b.y + 1.2, b.w, b.h), RADIUS, 8), Rgba(0, 0, 0, 28))
        r.fillPolygon(body, paper)
        r.strokePolygon(body, Pen(edge, 1.2, cosmetic = false))
        // Happy minimal globe: circle, equator, meridian.
        val c = b.center
        val rad = b.w * 0.29
        val pen = Pen(fg.withAlpha(235), 1.35, cosmetic = false)
        r.strokePolygon(circle(c, rad), pen)
        r.strokePolyline(listOf(Pt(c.x - rad, c.y), Pt(c.x + rad, c.y)), pen)
        r.strokePolygon(ellipse(c.x, c.y, rad * 0.46, rad), pen)
        r.strokePolyline(listOf(Pt(c.x, c.y - rad), Pt(c.x, c.y + rad)), pen)
        // Caption plate under the icon.
        val lb = labelRect()
        r.fillPolygon(MathStudioInstanceItem.roundedOutline(lb, 7.0, 6), paper)
        r.strokePolygon(MathStudioInstanceItem.roundedOutline(lb, 7.0, 6), Pen(edge.withAlpha(160), 0.9, cosmetic = false))
        val font = FontSpec(8.5, FontFace.SANS, bold = true)
        val text = fit(r, title.ifBlank { DEFAULT_TITLE }, font, lb.w - 12.0)
        val tw = r.textWidth(text, font)
        r.drawTextRun(text, lb.centerX - tw / 2.0, lb.center.y + 3.0, font, fg.withAlpha(230))
    }

    private fun fit(r: Renderer, text: String, font: FontSpec, maxW: Double): String {
        if (maxW <= 0.0) return ""
        if (r.textWidth(text, font) <= maxW) return text
        var lo = 0; var hi = text.length
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            val cand = text.substring(0, mid).trimEnd() + "…"
            if (r.textWidth(cand, font) <= maxW) lo = mid else hi = mid - 1
        }
        return if (lo <= 0) "…" else text.substring(0, lo).trimEnd() + "…"
    }

    private fun shade(c: Rgba, toBlack: Double): Rgba {
        val f = toBlack.coerceIn(0.0, 1.0)
        return Rgba((c.r * (1 - f)).roundToInt().coerceIn(0, 255), (c.g * (1 - f)).roundToInt().coerceIn(0, 255), (c.b * (1 - f)).roundToInt().coerceIn(0, 255), 255)
    }

    private fun circle(c: Pt, r: Double): List<Pt> = (0 until 24).map {
        val a = it * Math.PI * 2.0 / 24.0
        Pt(c.x + r * kotlin.math.cos(a), c.y + r * kotlin.math.sin(a))
    }

    private fun ellipse(cx: Double, cy: Double, rx: Double, ry: Double): List<Pt> = (0 until 24).map {
        val a = it * Math.PI * 2.0 / 24.0
        Pt(cx + rx * kotlin.math.cos(a), cy + ry * kotlin.math.sin(a))
    }

    companion object {
        const val KIND = "browser_anchor"
        const val DEFAULT_TITLE = "HTML"
        const val ICON_SIZE = 48.0
        const val RADIUS = 12.0
        const val LABEL_WIDTH = 128.0
        const val LABEL_HEIGHT = 20.0
        const val MAX_HTML_CHARS = 512 * 1024
        const val MAX_SESSION_CHARS = 64 * 1024
        val DEFAULT_COLOR = Rgba(232, 106, 44, 255)
        val PALETTE = listOf(
            DEFAULT_COLOR,
            Rgba(66, 133, 244, 255),
            Rgba(52, 168, 83, 255),
            Rgba(234, 67, 53, 255),
            Rgba(154, 66, 245, 255),
            Rgba(0, 150, 136, 255),
            Rgba(251, 188, 4, 255),
        )
    }
}

private data class BrowserSnap(
    val rect: Rect,
    val title: String,
    val url: String,
    val html: String,
    val color: Rgba,
    val htmlColor: Rgba?,
    val allowNetwork: Boolean,
    val allowStorage: Boolean,
    val sessionJson: String,
) : GeometrySnapshot
