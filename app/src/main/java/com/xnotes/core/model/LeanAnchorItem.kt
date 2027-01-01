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

/**
 * A compact coloured canvas icon for one Lean 4 proof/project. Like a Math Studio instance, it is
 * named and coloured by the user, is not resizable, opens its project in the floating Lean studio
 * when tapped, and shows the live verification status as a small badge.
 */
class LeanAnchorItem(
    var rect: Rect,
    var projectId: String,
    /** Display name of the proof/project shown under the icon and refreshed on rename. */
    var title: String = DEFAULT_TITLE,
    var status: String = LeanStatus.UNCHECKED.id,
    var color: Rgba = DEFAULT_COLOR,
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

    fun iconRect(): Rect = Rect(rect.x, rect.y, WIDTH, HEIGHT)
    override fun bounds(): Rect = iconRect()
    override fun paintBounds(): Rect = bounds().outset(4.0).union(labelRect().outset(2.0))

    /** Caption plate under the icon, same geometry as browser/Math Studio anchors. */
    fun labelRect(): Rect = Rect(
        iconRect().centerX - LABEL_WIDTH / 2.0,
        bounds().bottom + LABEL_GAP,
        LABEL_WIDTH,
        LABEL_HEIGHT,
    )

    override fun translate(dx: Double, dy: Double) {
        rect = rect.translate(dx, dy)
    }

    override fun contains(p: Pt): Boolean = bounds().contains(p)
    override fun centroid(): Pt = bounds().center
    override fun intersectsCircle(cx: Double, cy: Double, radius: Double): Boolean =
        bounds().distanceTo(Pt(cx, cy)) <= radius

    override fun snapshotGeometry(): GeometrySnapshot = AnchorSnapshot(rect, title, status, projectId, color)

    override fun restoreGeometry(snap: GeometrySnapshot) {
        if (snap !is AnchorSnapshot) return
        rect = snap.rect
        title = snap.title
        status = snap.status
        projectId = snap.projectId
        color = snap.color
    }

    override fun applyTransform(t: Affine) {
        val c = t.apply(rect.center)
        rect = Rect(c.x - WIDTH / 2.0, c.y - HEIGHT / 2.0, WIDTH, HEIGHT)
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
        // Lean lambda glyph: use the real layout line box so it is optically centred and
        // never overflows the rounded badge.
        val glyphFont = FontSpec(GLYPH_FONT_PT, FontFace.SANS, bold = true)
        val glyph = "λ"
        val glyphFlags = TextFlags(wordWrap = false, alignLeft = false, alignTop = true, hAlign = HAlign.CENTER)
        val glyphLineH = r.textHeight(glyph, glyphFont, b.w, glyphFlags).coerceAtLeast(1.0)
        val glyphTop = b.centerY - glyphLineH / 2.0 + GLYPH_OPTICAL_DY
        r.drawText(glyph, Rect(b.x + GLYPH_OPTICAL_DX, glyphTop, b.w, glyphLineH), glyphFont, fg.withAlpha(240), glyphFlags)
        // Status badge in the bottom-right corner.
        val st = LeanStatus.fromId(status)
        val accent = when (st) {
            LeanStatus.VERIFIED -> Rgba(34, 160, 78, 255)
            LeanStatus.SORRY -> Rgba(245, 158, 11, 255)
            LeanStatus.ERROR -> Rgba(220, 68, 55, 255)
            LeanStatus.UNCHECKED -> Rgba(128, 138, 152, 255)
        }
        val bc = Pt(b.right - BADGE_INSET, b.bottom - BADGE_INSET)
        r.fillCircle(bc, BADGE_OUTER_RADIUS, Rgba(250, 251, 253, 255))
        r.fillCircle(bc, BADGE_INNER_RADIUS, accent)
        val mark = Pen(Rgba(255, 255, 255, 255), 1.45, cosmetic = false)
        when (st) {
            LeanStatus.VERIFIED -> r.strokePolyline(listOf(Pt(bc.x - 2.8, bc.y + 0.1), Pt(bc.x - 0.7, bc.y + 2.2), Pt(bc.x + 2.9, bc.y - 2.2)), mark)
            LeanStatus.ERROR -> {
                r.strokePolyline(listOf(Pt(bc.x - 2.2, bc.y - 2.2), Pt(bc.x + 2.2, bc.y + 2.2)), mark)
                r.strokePolyline(listOf(Pt(bc.x + 2.2, bc.y - 2.2), Pt(bc.x - 2.2, bc.y + 2.2)), mark)
            }
            LeanStatus.SORRY -> r.fillCircle(bc, 1.7, Rgba(255, 255, 255, 255))
            LeanStatus.UNCHECKED -> r.strokePolygon(
                listOf(Pt(bc.x - 2.6, bc.y), Pt(bc.x, bc.y - 2.6), Pt(bc.x + 2.6, bc.y), Pt(bc.x, bc.y + 2.6)),
                mark,
            )
        }
        // Caption plate under the icon.
        val lb = labelRect()
        r.fillPolygon(MathStudioInstanceItem.roundedOutline(lb, 7.0, 6), paper)
        r.strokePolygon(MathStudioInstanceItem.roundedOutline(lb, 7.0, 6), Pen(edge.withAlpha(160), 0.9, cosmetic = false))
        val font = FontSpec(CAPTION_FONT_PT, FontFace.SANS, bold = true)
        val text = fit(r, title.ifBlank { DEFAULT_TITLE }, font, lb.w - 12.0)
        val captionFlags = TextFlags(wordWrap = false, alignLeft = false, alignTop = true, hAlign = HAlign.CENTER)
        val lineH = r.textHeight(text, font, lb.w, captionFlags).coerceAtLeast(1.0)
        val textTop = lb.top + (lb.h - lineH) / 2.0 + CAPTION_OPTICAL_DY
        r.drawText(text, Rect(lb.x, textTop, lb.w, lineH), font, fg.withAlpha(230), captionFlags)
    }

    private fun fit(r: Renderer, text: String, font: FontSpec, maxW: Double): String {
        if (maxW <= 0.0) return ""
        if (r.textWidth(text, font) <= maxW) return text
        var lo = 0
        var hi = text.length
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            val cand = text.substring(0, mid).trimEnd() + "…"
            if (r.textWidth(cand, font) <= maxW) lo = mid else hi = mid - 1
        }
        return if (lo <= 0) "…" else text.substring(0, lo).trimEnd() + "…"
    }

    private fun shade(c: Rgba, toBlack: Double): Rgba {
        val f = toBlack.coerceIn(0.0, 1.0)
        return Rgba(
            (c.r * (1.0 - f)).roundToInt().coerceIn(0, 255),
            (c.g * (1.0 - f)).roundToInt().coerceIn(0, 255),
            (c.b * (1.0 - f)).roundToInt().coerceIn(0, 255),
            255,
        )
    }

    companion object {
        const val KIND = "lean_anchor"
        const val DEFAULT_TITLE = "Lean 4"
        const val ICON_SIZE = 48.0
        /** Point sizes for the λ glyph and the caption pill; rendered by the shared 150-DPI text stack. */
        const val GLYPH_FONT_PT = 14.0
        const val CAPTION_FONT_PT = 7.5
        /** Small optical nudges (content px) so the actual glyph ink sits centred in its pill/badge. */
        const val GLYPH_OPTICAL_DX = -0.5
        const val GLYPH_OPTICAL_DY = 1.6
        const val CAPTION_OPTICAL_DY = 1.25
        /** Status badge geometry shared by paged paint and infinite-canvas meshing. */
        const val BADGE_OUTER_RADIUS = 5.8
        const val BADGE_INNER_RADIUS = 4.3
        const val BADGE_INSET = 9.0
        /** Legacy names kept for older callers/tests: the icon box is now square. */
        const val WIDTH = ICON_SIZE
        const val HEIGHT = ICON_SIZE
        const val RADIUS = 12.0
        const val LABEL_WIDTH = 144.0
        const val LABEL_HEIGHT = 20.0
        const val LABEL_GAP = 4.0
        val DEFAULT_COLOR = Rgba(45, 104, 196, 255)
        val PALETTE = listOf(
            Rgba(45, 104, 196, 255), // blue
            Rgba(52, 168, 83, 255),  // green
            Rgba(154, 66, 245, 255), // purple
            Rgba(0, 150, 136, 255),  // teal
            Rgba(234, 67, 53, 255),  // red
            Rgba(251, 188, 4, 255),  // amber
            Rgba(232, 106, 44, 255), // orange
        )

        fun colorIndex(color: Rgba): Int {
            val opaque = color.withAlpha(255)
            return PALETTE.indexOfFirst { it.withAlpha(255) == opaque }.takeIf { it >= 0 } ?: 0
        }

        fun anchorLink(projectId: String, file: String = ""): String =
            "xnotes-lean://" + projectId + (if (file.isNotBlank()) "/" + file else "")
    }
}

private data class AnchorSnapshot(
    val rect: Rect,
    val title: String,
    val status: String,
    val projectId: String,
    val color: Rgba,
) : GeometrySnapshot
