package com.xnotes.core.model

import com.xnotes.core.geometry.Affine
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.pal.FontFace
import com.xnotes.core.pal.FontSpec
import com.xnotes.core.pal.Pen
import com.xnotes.core.pal.Renderer
import com.xnotes.core.pal.TextFlags
import com.xnotes.core.pal.HAlign
import kotlin.math.min

/**
 * A compact canvas card anchoring a Lean 4 proof/project: shows the theorem/file title and its
 * verification status (✅ Verified, ⚠ sorry, ❌ Error, ○ Unchecked). Tapping it reopens that project
 * in the floating Lean studio. Movable but intentionally fixed-size like a sticky-note icon.
 */
class LeanAnchorItem(
    var rect: Rect,
    var projectId: String,
    var title: String = "Untitled.lean",
    var status: String = LeanStatus.UNCHECKED.id,
) : CanvasItem {
    override val kind = KIND
    override var layer: Int = 0
    override val resizable = false
    override val mirrorable = false
    override var locked = false
    override var link: String? = null
    override var group: Int? = null
    override var omittedBy: Int = 0
    override var sync: SyncMark? = null
    var uid: String = ""

    override fun bounds(): Rect = rect

    override fun paintBounds(): Rect = rect.outset(2.0)

    override fun translate(dx: Double, dy: Double) {
        rect = rect.translate(dx, dy)
    }

    override fun contains(p: Pt): Boolean = rect.contains(p)

    override fun centroid(): Pt = rect.center

    override fun intersectsCircle(cx: Double, cy: Double, radius: Double): Boolean =
        rect.distanceTo(Pt(cx, cy)) <= radius

    override fun snapshotGeometry(): GeometrySnapshot = AnchorSnapshot(rect, title, status, projectId)

    override fun restoreGeometry(snap: GeometrySnapshot) {
        if (snap !is AnchorSnapshot) return
        rect = snap.rect
        title = snap.title
        status = snap.status
        projectId = snap.projectId
    }

    override fun applyTransform(t: Affine) {
        val c = t.apply(rect.center)
        val w = WIDTH
        val h = HEIGHT
        rect = Rect(c.x - w / 2.0, c.y - h / 2.0, w, h)
    }

    override fun paint(r: Renderer) {
        val b = rect
        val st = LeanStatus.fromId(status)
        val accent = when (st) {
            LeanStatus.VERIFIED -> Rgba(52, 168, 83, 255)
            LeanStatus.SORRY -> Rgba(245, 158, 11, 255)
            LeanStatus.ERROR -> Rgba(220, 68, 55, 255)
            LeanStatus.UNCHECKED -> Rgba(128, 138, 152, 255)
        }
        val paper = Rgba(250, 251, 253, 255)
        val border = Rgba(198, 204, 214, 255)
        val outline = MathStudioInstanceItem.roundedOutline(b, RADIUS, 8)
        r.fillPolygon(
            MathStudioInstanceItem.roundedOutline(Rect(b.x, b.y + 1.5, b.w, b.h), RADIUS, 8),
            Rgba(0, 0, 0, 34),
        )
        r.fillPolygon(outline, paper)
        r.strokePolygon(outline, Pen(border, 1.1, cosmetic = false))
        // Status accent bar on the left.
        val barW = 5.0
        val bar = Rect(b.x + 8.0, b.y + 9.0, barW, b.h - 18.0)
        r.fillPolygon(MathStudioInstanceItem.roundedOutline(bar, barW / 2.0, 4), accent)
        // Status disc + glyph.
        val cx = b.x + 32.0
        val cy = b.y + b.h / 2.0
        val rr = 11.0
        r.fillCircle(Pt(cx, cy), rr, accent)
        val glyph = Pen(Rgba(255, 255, 255, 255), 2.0, cosmetic = false)
        val gc = Rgba(255, 255, 255, 255)
        when (st) {
            LeanStatus.VERIFIED -> {
                r.strokePolyline(listOf(Pt(cx - 5.0, cy + 0.2), Pt(cx - 1.5, cy + 4.0), Pt(cx + 5.2, cy - 4.0)), glyph)
            }
            LeanStatus.ERROR -> {
                r.strokePolyline(listOf(Pt(cx - 4.2, cy - 4.2), Pt(cx + 4.2, cy + 4.2)), glyph)
                r.strokePolyline(listOf(Pt(cx + 4.2, cy - 4.2), Pt(cx - 4.2, cy + 4.2)), glyph)
            }
            LeanStatus.SORRY -> {
                r.fillCircle(Pt(cx, cy - 4.0), 1.6, gc)
                r.fillPolygon(
                    listOf(Pt(cx - 1.4, cy - 1.0), Pt(cx + 1.4, cy - 1.0), Pt(cx + 1.0, cy + 4.2), Pt(cx - 1.0, cy + 4.2)),
                    gc,
                )
            }
            LeanStatus.UNCHECKED -> {
                r.fillCircle(Pt(cx, cy), 5.2, gc)
                r.fillCircle(Pt(cx, cy), 3.4, accent)
            }
        }
        // Title + status line, ellipsized to fit.
        val maxTextW = (b.right - 14.0) - (b.x + 52.0)
        val titleFont = FontSpec(12.0, FontFace.SANS, bold = true)
        val subFont = FontSpec(8.6, FontFace.SANS)
        val shown = fit(r, title.ifBlank { "Lean 4" }, titleFont, maxTextW)
        r.drawTextRun(shown, b.x + 52.0, b.y + 25.0, titleFont, Rgba(28, 32, 40, 255))
        val sub = "Lean 4 · ${st.label}"
        r.drawTextRun(fit(r, sub, subFont, maxTextW), b.x + 52.0, b.y + 42.0, subFont, accent)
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

    companion object {
        const val KIND = "lean_anchor"
        const val WIDTH = 238.0
        const val HEIGHT = 58.0
        const val RADIUS = 12.0

        fun anchorLink(projectId: String, file: String = ""): String =
            "xnotes-lean://" + projectId + (if (file.isNotBlank()) "/" + file else "")
    }
}

private data class AnchorSnapshot(
    val rect: Rect,
    val title: String,
    val status: String,
    val projectId: String,
) : GeometrySnapshot
