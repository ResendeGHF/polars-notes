package com.xnotes.core.infinite

import com.xnotes.core.audio.AudioPill
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.AudioItem
import com.xnotes.core.model.AudioLook
import com.xnotes.core.model.BrowserAnchorItem
import com.xnotes.core.model.CanvasItem
import com.xnotes.core.model.ConnectorItem
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.MathStudioInstanceItem
import com.xnotes.core.model.NoteLinkItem
import com.xnotes.core.model.NoteLinkLook
import com.xnotes.core.model.StickyNoteItem
import com.xnotes.core.model.Stroke
import com.xnotes.core.model.TapeItem
import com.xnotes.core.model.TapePattern
import com.xnotes.core.pal.FontFace
import com.xnotes.core.pal.FontSpec
import com.xnotes.core.pal.HAlign
import com.xnotes.core.pal.TextFlags
import com.xnotes.core.pal.TextMeasurer
import com.xnotes.core.stroke.RibbonPoints
import com.xnotes.core.stroke.SquareTip
import com.xnotes.core.tape.TapeGeometry
import com.xnotes.core.tools.Tool

/** How an item's geometry has to reach the framebuffer. */
enum class InkPass {
    /** Straight into the batched draw; the colour is baked into the vertices. */
    OPAQUE,

    /** Stencilled, then covered once at its own alpha, so self-overlap cannot darken. */
    TRANSLUCENT,

    /**
     * Stencilled with an inverting fill, then covered once. Coverage parity is the even-odd rule
     * exactly, for any outline at all, holes and self-crossings included, with no triangulation.
     * A vector fill falls back to this when the triangulator refuses the path; it costs a pair of
     * draw calls, so it is never the default.
     */
    EVEN_ODD,

    /** Signed triangle fans accumulate nonzero winding on the GPU, preserving glyph holes and overlaps. */
    NONZERO,

    /** Like [TRANSLUCENT] but multiplied, and always drawn last, exactly as the paged canvas does. */
    MULTIPLY,

    /** [MULTIPLY]'s mirror image: screened, so the inverse highlighter lightens a dark page. */
    SCREEN,

    /** Blurred into a halo and composited under the item, which is what makes neon glow. */
    GLOW,
}

/**
 * Everything neon needs, from one run of triangles.
 *
 * All four layers are the same geometry: two blurred halos, the lit body, and the white core at a
 * fraction of the width. The renderer draws them from a single buffer slice by overriding the
 * colour and scaling the stored spine offset, so a neon stroke costs one tessellation and one copy
 * rather than three of each. That matters most while the pen is down, when the whole thing is
 * rebuilt on every sample.
 */
class GlowSpec(
    val wideRadius: Double,
    val wideAlpha: Double,
    val tightRadius: Double,
    val tightAlpha: Double,
    /** The lit tube, drawn over the halos. */
    val bodyColor: Rgba,
    /** The white-hot core, at [coreScale] of the body's width. */
    val coreColor: Rgba,
    val coreScale: Double,
)

/** One run of triangles in a single colour. An item is one or more of these, drawn in order. */
class MeshPart(
    val mesh: MeshData,
    /** Ink colour including its alpha; baked into the vertices or used as the cover, per [pass]. */
    val color: Rgba,
    val pass: InkPass,
    /** Set on a [InkPass.GLOW] part: the halos to build from this geometry. */
    val glow: GlowSpec? = null,
    /** Set on a covered tape's body: a highlight beneath it, composited last, has to be drawn round it. */
    val covers: Boolean = false,
)

/** An item turned into triangles, with everything the renderer needs to draw it. */
class MeshedItem(
    /** Back to front: a shape's fill, then its outline over it. */
    val parts: List<MeshPart>,
    /** Content-space region the item paints into, used for culling and for the cover quad. */
    val bounds: Rect,
    /**
     * The item's thinnest half-width in content pixels, or 0 when it has no line. Zoomed out far
     * enough this falls below a pixel on screen, and the renderer fades the item rather than
     * letting it shimmer at a width the display cannot hold.
     */
    val minHalfWidth: Double = 0.0,
) {
    val isEmpty: Boolean get() = parts.isEmpty()
}

/**
 * Turns a model item into the triangles the GL canvas draws. Pure Kotlin so the pass choice and
 * the geometry are both unit-testable; the renderer only uploads what comes out.
 *
 * The pass choice is where parity with the paged canvas lives. Opaque ink can simply be drawn,
 * because overlapping the same colour twice is still that colour. A translucent stroke cannot: its
 * ribbon and its round ends overlap, and a second blend would leave the crossing darker than the
 * stroke, which the paged canvas avoids by accumulating the stroke opaquely and compositing once.
 *
 * Shapes need none of that. A fill is a simple polygon that never overlaps itself, and an outline
 * is drawn opaque, so both composite correctly drawn straight.
 */
object ItemMesher {

    private val labelMeasurer: TextMeasurer by lazy { com.xnotes.platform.AndroidTextMeasurer() }

    /**
     * Tessellation tolerance for vector geometry at [zoom]: the coarsest Lod level that still
     * stays within the half-pixel screen error budget, never finer than the lossless maximum-zoom
     * default. At 1x this is 0.5 content px instead of 64x-zoom detail; at 64x it is the exact
     * default.
     */
    fun toleranceForZoom(zoom: Double): Double =
        maxOf(StrokeTessellator.DEFAULT_TOLERANCE, Lod.toleranceFor(Lod.levelFor(zoom)))

    fun mesh(item: CanvasItem, tolerance: Double = StrokeTessellator.DEFAULT_TOLERANCE): MeshedItem? =
        when (item) {
            is Stroke -> meshStroke(item, tolerance)
            is ShapeItem -> meshShape(item, tolerance)
            is ConnectorItem -> meshConnector(item, tolerance)
            is AudioItem -> meshAudio(item, tolerance)
            is TapeItem -> meshTape(item, tolerance)
            is StickyNoteItem -> meshSticky(item, tolerance)
            is MathStudioInstanceItem -> meshMathInstance(item, tolerance)
            is com.xnotes.core.model.LeanAnchorItem -> meshLeanAnchor(item, tolerance)
            is BrowserAnchorItem -> meshBrowserAnchor(item, tolerance)
            is NoteLinkItem -> meshNoteLink(item, tolerance)
            else -> null // images carry a texture rather than a colour, and take their own path
        }

    /** Tape as its body and the pattern printed on it, or, peeled, as the dashed edge of where it lies. All opaque. */
    private fun meshTape(item: TapeItem, tolerance: Double): MeshedItem? {        val s = item.shape
        val parts = ArrayList<MeshPart>(2)
        if (item.peeled) {
            val b = MeshBuilder()
            for (line in s.outline) {
                for (run in MeshBuilder.dashRuns(line.pts, TapeGeometry.DASH_ON, TapeGeometry.DASH_GAP, line.closed)) {
                    b.polylineRibbon(run, TapeGeometry.OUTLINE_WIDTH / 2.0, false, tolerance)
                }
            }
            if (!b.isEmpty) parts.add(MeshPart(b.build(), item.coverColor, InkPass.OPAQUE))
            return if (parts.isEmpty()) null else MeshedItem(parts, item.paintBounds(), TapeGeometry.OUTLINE_WIDTH / 2.0)
        }
        val body = MeshBuilder()
        for (piece in s.body) body.polygon(piece)
        if (!body.isEmpty) parts.add(MeshPart(body.build(), item.coverColor, InkPass.OPAQUE, covers = true))
        if (item.pattern != TapePattern.SOLID) {
            val print = MeshBuilder()
            for (mark in s.pattern(item.pattern)) print.polygon(mark)
            if (!print.isEmpty) parts.add(MeshPart(print.build(), item.printColor, InkPass.OPAQUE))
        }
        return if (parts.isEmpty()) null else MeshedItem(parts, item.paintBounds())
    }

    /** Sticky paper as an opaque body with its controls, fold, text glyphs and note-local ink. */
    private fun meshSticky(item: StickyNoteItem, tolerance: Double): MeshedItem? {
        val parts = ArrayList<MeshPart>()
        fun add(builder: MeshBuilder, color: Rgba, covers: Boolean = false) {
            if (builder.isEmpty) return
            parts.add(
                MeshPart(
                    builder.build(),
                    color,
                    if (color.a >= 255) InkPass.OPAQUE else InkPass.TRANSLUCENT,
                    covers = covers,
                ),
            )
        }
        fun circleStroke(builder: MeshBuilder, c: Pt, radius: Double, halfWidth: Double) {
            builder.polylineRibbon(StickyNoteItem.circleOutline(c, radius), halfWidth, true, tolerance)
        }
        if (item.collapsed) {
            val b = item.iconRect()
            val outline = StickyNoteItem.iconOutline(b)
            MeshBuilder().also { shadow ->
                shadow.polygon(StickyNoteItem.iconOutline(Rect(b.x + 1.5, b.y + 2.5, b.w, b.h)))
                add(shadow, Rgba(0, 0, 0, 42))
            }
            MeshBuilder().also { body ->
                body.polygon(outline)
                add(body, item.paperColor(), covers = true)
            }
            // Outline in the paper color itself, then a hairline definition, fold and ruled lines.
            MeshBuilder().also { edge ->
                edge.polylineRibbon(outline, StickyNoteItem.ICON_EDGE_WIDTH / 2.0, true, tolerance)
                add(edge, item.edgeColor())
            }
            MeshBuilder().also { edge ->
                edge.polylineRibbon(outline, 0.55, true, tolerance)
                add(edge, item.borderColor().withAlpha(70))
            }
            val f = StickyNoteItem.ICON_FOLD
            MeshBuilder().also { fold ->
                fold.polygon(StickyNoteItem.foldPoints(b, f))
                add(fold, item.foldColor())
            }
            MeshBuilder().also { crease ->
                crease.polylineRibbon(listOf(Pt(b.right - f, b.top), Pt(b.right, b.top + f)), 0.55, false, tolerance)
                add(crease, item.detailColor())
            }
            val linePen = StickyNoteItem.ICON_EDGE_WIDTH / 2.0 * 0.72
            MeshBuilder().also { lines ->
                val y1 = b.top + StickyNoteItem.ICON_SIZE * 0.55
                val y2 = b.top + StickyNoteItem.ICON_SIZE * 0.72
                lines.polylineRibbon(listOf(Pt(b.left + 8.0, y1), Pt(b.right - 8.0, y1)), linePen, false, tolerance)
                lines.polylineRibbon(listOf(Pt(b.left + 8.0, y2), Pt(b.right - 15.0, y2)), linePen, false, tolerance)
                add(lines, item.detailColor())
            }
            return if (parts.isEmpty()) null else MeshedItem(parts, item.paintBounds())
        }
        val b = item.rect
        val outline = StickyNoteItem.paperOutline(b)
        // One quiet layered shadow under the paper.
        MeshBuilder().also { shadow ->
            shadow.polygon(StickyNoteItem.paperOutline(Rect(b.x + 1.0, b.y + 2.0, b.w, b.h)))
            add(shadow, Rgba(0, 0, 0, 24))
        }
        MeshBuilder().also { body ->
            body.polygon(outline)
            add(body, item.paperColor(), covers = true)
        }
        MeshBuilder().also { border ->
            border.polylineRibbon(outline, StickyNoteItem.BORDER_WIDTH / 2.0, true, tolerance)
            add(border, item.borderColor())
        }
        val f = StickyNoteItem.FOLD
        MeshBuilder().also { fold ->
            fold.polygon(StickyNoteItem.foldPoints(b, f))
            add(fold, item.foldColor())
        }
        // Minimalist header controls: a thin minus and a small colour swatch ring.
        val fg = item.textColor()
        val c = StickyNoteItem.collapseCenter(b)
        MeshBuilder().also { minimize ->
            val h = StickyNoteItem.COLLAPSE_HALF
            minimize.polylineRibbon(listOf(Pt(c.x - h, c.y), Pt(c.x + h, c.y)), 0.85, false, tolerance)
            add(minimize, fg.withAlpha(150))
        }
        val d = StickyNoteItem.colorCenter(b)
        MeshBuilder().also { swatch ->
            swatch.polygon(StickyNoteItem.circleOutline(d, StickyNoteItem.DOT_RADIUS))
            add(swatch, StickyNoteItem.lighten(item.paperColor(), 0.24))
        }
        MeshBuilder().also { ring ->
            circleStroke(ring, d, StickyNoteItem.DOT_RADIUS, 0.75)
            add(ring, fg.withAlpha(150))
        }
        // Typed text as glyph triangles, laid out exactly like the paged painter.
        if (item.text.isNotEmpty()) {
            val font = FontSpec(StickyNoteItem.TEXT_SIZE, com.xnotes.core.pal.FontFace.SANS)
            val flags = com.xnotes.core.pal.TextFlags(wordWrap = true, alignLeft = true, alignTop = true, hAlign = com.xnotes.core.pal.HAlign.LEFT)
            val box = item.textBox()
            val ink = item.textColor()
            for (line in item.measurer.outlineLines(item.text, font, box.w, flags)) {
                ShapeTessellator.textPart(line.contours, ink) { Pt(box.x + line.origin.x + it.x, box.y + line.origin.y + it.y) }
                    ?.let { parts.add(it) }
            }
        }
        // Note-local ink meshed in place, then shifted onto the paper. The
        // grain tile is page-anchored on both renderers, so the committed
        // note matches the live page stroke with no per-stroke fix-up.
        var minHalfWidth = Double.MAX_VALUE
        for (s in item.ink) {
            val meshed = meshStroke(s, tolerance) ?: continue
            for (part in meshed.parts) {
                parts.add(translated(part, b.x, b.y))
            }
            if (meshed.minHalfWidth > 0.0) minHalfWidth = minOf(minHalfWidth, meshed.minHalfWidth)
        }
        if (parts.isEmpty()) return null
        return MeshedItem(parts, item.paintBounds(), if (minHalfWidth == Double.MAX_VALUE) 0.0 else minHalfWidth)
    }

    private fun meshMathInstance(item: MathStudioInstanceItem, tolerance: Double): MeshedItem? {
        val parts = ArrayList<MeshPart>()
        val b = item.iconRect()
        fun add(builder: MeshBuilder, color: Rgba, covers: Boolean = false) {
            if (builder.isEmpty) return
            parts.add(
                MeshPart(
                    builder.build(),
                    color,
                    if (color.a >= 255) InkPass.OPAQUE else InkPass.TRANSLUCENT,
                    covers = covers,
                ),
            )
        }
        val body = MathStudioInstanceItem.bodyRect(b)
        val radius = MathStudioInstanceItem.bodyRadius()
        val outline = MathStudioInstanceItem.bodyOutline(b)
        // Quiet shadow under the symmetric badge.
        MeshBuilder().also { shadow ->
            shadow.polygon(
                MathStudioInstanceItem.roundedOutline(
                    Rect(body.x, body.y + MathStudioInstanceItem.ICON_SHADOW_DY, body.w, body.h),
                    radius, 6,
                ),
            )
            add(shadow, Rgba(0, 0, 0, MathStudioInstanceItem.ICON_SHADOW_ALPHA))
        }
        MeshBuilder().also { fill ->
            fill.polygon(outline)
            add(fill, item.paperColor(), covers = true)
        }
        MeshBuilder().also { edge ->
            edge.polylineRibbon(outline, MathStudioInstanceItem.ICON_EDGE_WIDTH / 2.0, true, tolerance)
            add(edge, item.borderColor())
        }
        MeshBuilder().also { rim ->
            rim.polylineRibbon(
                MathStudioInstanceItem.roundedOutline(
                    Rect(body.x + 1.0, body.y + 1.0, body.w - 2.0, body.h - 2.0),
                    (radius - 1.0).coerceAtLeast(1.0), 5,
                ),
                0.4, true, tolerance,
            )
            add(rim, Rgba(255, 255, 255, MathStudioInstanceItem.ICON_RIM_ALPHA))
        }
        // Symmetric display bar + 3×3 rounded keypad.
        val fg = item.textColor()
        MeshBuilder().also { display ->
            display.polygon(roundedRect(MathStudioInstanceItem.displayRect(b), MathStudioInstanceItem.DISPLAY_RADIUS))
            add(display, fg.withAlpha(MathStudioInstanceItem.DISPLAY_ALPHA))
        }
        for (key in MathStudioInstanceItem.keyRects(b)) {
            MeshBuilder().also { chip ->
                chip.polygon(roundedRect(key, MathStudioInstanceItem.KEY_RADIUS))
                add(chip, fg.withAlpha(MathStudioInstanceItem.KEY_ALPHA))
            }
        }
        // Readable caption pill under the icon — meshed for GL so infinite canvas shows it at any zoom.
        val labelBox = item.labelRect()
        val labelLayout = item.labelLayout { text, font ->
            labelMeasurer.advances(text, font).sum()
        }
        if (labelBox != null && labelLayout != null) {
            MeshBuilder().also { shadow ->
                shadow.polygon(
                    MathStudioInstanceItem.roundedOutline(
                        Rect(
                            labelBox.x,
                            labelBox.y + MathStudioInstanceItem.LABEL_SHADOW_DY,
                            labelBox.w,
                            labelBox.h,
                        ),
                        MathStudioInstanceItem.LABEL_RADIUS, 8,
                    ),
                )
                add(shadow, item.labelShadowColor())
            }
            val plate = MathStudioInstanceItem.labelOutline(labelBox)
            MeshBuilder().also { fill ->
                fill.polygon(plate)
                add(fill, item.labelPlateColor(), covers = true)
            }
            MeshBuilder().also { edge ->
                edge.polylineRibbon(
                    plate,
                    MathStudioInstanceItem.LABEL_BORDER_WIDTH / 2.0,
                    true,
                    tolerance,
                )
                add(edge, item.labelBorderColor())
            }
            val lineHeight = labelMeasurer.lineHeight(labelLayout.font).coerceAtLeast(1.0)
            val textTop = MathStudioInstanceItem.labelTextTop(labelBox, lineHeight)
            for (line in labelMeasurer.outlineLines(labelLayout.text, labelLayout.font, labelBox.w, MathStudioInstanceItem.LABEL_FLAGS)) {
                ShapeTessellator.textPart(line.contours, item.labelColor()) { Pt(labelBox.x + line.origin.x + it.x, textTop + line.origin.y + it.y) }?.let { parts.add(it) }
            }
        }
        return if (parts.isEmpty()) null else MeshedItem(parts, item.paintBounds())
    }

    /** Lean proof icon: coloured rounded badge with a λ glyph, status dot and caption plate. */
    private fun meshLeanAnchor(item: com.xnotes.core.model.LeanAnchorItem, tolerance: Double): MeshedItem? {
        val parts = ArrayList<MeshPart>()
        fun add(builder: MeshBuilder, color: Rgba, covers: Boolean = false) {
            if (builder.isEmpty) return
            parts.add(
                MeshPart(
                    builder.build(),
                    color,
                    if (color.a >= 255) InkPass.OPAQUE else InkPass.TRANSLUCENT,
                    covers = covers,
                ),
            )
        }
        val b = item.iconRect()
        val paper = item.color.withAlpha(255)
        val edge = shadeColor(item.color, 0.18)
        val fg = if (item.color.luminance() > 0.5) Rgba(28, 32, 40, 255) else Rgba(248, 250, 252, 255)
        val body = MathStudioInstanceItem.roundedOutline(b, com.xnotes.core.model.LeanAnchorItem.RADIUS, 8)
        MeshBuilder().also { shadow ->
            shadow.polygon(MathStudioInstanceItem.roundedOutline(Rect(b.x, b.y + 1.2, b.w, b.h), com.xnotes.core.model.LeanAnchorItem.RADIUS, 8))
            add(shadow, Rgba(0, 0, 0, 28))
        }
        MeshBuilder().also { fill ->
            fill.polygon(body)
            add(fill, paper, covers = true)
        }
        MeshBuilder().also { stroke ->
            stroke.polylineRibbon(body, 0.6, true, tolerance)
            add(stroke, edge)
        }
        // λ glyph, centred by the same line-box geometry as the paged renderer.
        val glyphFont = FontSpec(com.xnotes.core.model.LeanAnchorItem.GLYPH_FONT_PT, FontFace.SANS, bold = true)
        val glyph = "λ"
        val glyphFlags = TextFlags(wordWrap = false, alignLeft = false, alignTop = true, hAlign = HAlign.CENTER)
        val gh = labelMeasurer.lineHeight(glyphFont).coerceAtLeast(1.0)
        val gt = b.centerY - gh / 2.0 + com.xnotes.core.model.LeanAnchorItem.GLYPH_OPTICAL_DY
        val gx = b.x + com.xnotes.core.model.LeanAnchorItem.GLYPH_OPTICAL_DX
        for (line in labelMeasurer.outlineLines(glyph, glyphFont, b.w, glyphFlags)) {
            ShapeTessellator.textPart(line.contours, fg.withAlpha(240)) {
                Pt(gx + line.origin.x + it.x, gt + line.origin.y + it.y)
            }?.let { parts.add(it) }
        }
        // Status badge at bottom-right.
        val st = com.xnotes.core.model.LeanStatus.fromId(item.status)
        val accent = when (st) {
            com.xnotes.core.model.LeanStatus.VERIFIED -> Rgba(34, 160, 78, 255)
            com.xnotes.core.model.LeanStatus.SORRY -> Rgba(245, 158, 11, 255)
            com.xnotes.core.model.LeanStatus.ERROR -> Rgba(220, 68, 55, 255)
            com.xnotes.core.model.LeanStatus.UNCHECKED -> Rgba(128, 138, 152, 255)
        }
        val badgeInset = com.xnotes.core.model.LeanAnchorItem.BADGE_INSET
        val badgeOuter = com.xnotes.core.model.LeanAnchorItem.BADGE_OUTER_RADIUS
        val badgeInner = com.xnotes.core.model.LeanAnchorItem.BADGE_INNER_RADIUS
        val bc = Pt(b.right - badgeInset, b.bottom - badgeInset)
        MeshBuilder().also { c ->
            c.polygon((0 until 20).map { i -> val a = i * Math.PI * 2.0 / 20.0; Pt(bc.x + badgeOuter * kotlin.math.cos(a), bc.y + badgeOuter * kotlin.math.sin(a)) })
            add(c, Rgba(250, 251, 253, 255))
        }
        MeshBuilder().also { c ->
            c.polygon((0 until 20).map { i -> val a = i * Math.PI * 2.0 / 20.0; Pt(bc.x + badgeInner * kotlin.math.cos(a), bc.y + badgeInner * kotlin.math.sin(a)) })
            add(c, accent)
        }
        val markColor = Rgba(255, 255, 255, 255)
        when (st) {
            com.xnotes.core.model.LeanStatus.VERIFIED -> MeshBuilder().also { m ->
                m.polylineRibbon(listOf(Pt(bc.x - 2.8, bc.y + 0.1), Pt(bc.x - 0.7, bc.y + 2.2), Pt(bc.x + 2.9, bc.y - 2.2)), 0.725, false, tolerance)
                add(m, markColor)
            }
            com.xnotes.core.model.LeanStatus.ERROR -> MeshBuilder().also { m ->
                m.polylineRibbon(listOf(Pt(bc.x - 2.2, bc.y - 2.2), Pt(bc.x + 2.2, bc.y + 2.2)), 0.725, false, tolerance)
                m.polylineRibbon(listOf(Pt(bc.x + 2.2, bc.y - 2.2), Pt(bc.x - 2.2, bc.y + 2.2)), 0.725, false, tolerance)
                add(m, markColor)
            }
            com.xnotes.core.model.LeanStatus.SORRY -> MeshBuilder().also { m ->
                m.polygon((0 until 16).map { i -> val a = i * Math.PI * 2.0 / 16.0; Pt(bc.x + 1.6 * kotlin.math.cos(a), bc.y + 1.6 * kotlin.math.sin(a)) })
                add(m, markColor)
            }
            com.xnotes.core.model.LeanStatus.UNCHECKED -> MeshBuilder().also { m ->
                m.polylineRibbon(listOf(Pt(bc.x - 2.5, bc.y), Pt(bc.x, bc.y - 2.5), Pt(bc.x + 2.5, bc.y), Pt(bc.x, bc.y + 2.5)), 0.725, true, tolerance)
                add(m, markColor)
            }
        }
        // Caption plate.
        val lb = item.labelRect()
        MeshBuilder().also { fill ->
            fill.polygon(MathStudioInstanceItem.roundedOutline(lb, 7.0, 6))
            add(fill, paper, covers = true)
        }
        MeshBuilder().also { stroke ->
            stroke.polylineRibbon(MathStudioInstanceItem.roundedOutline(lb, 7.0, 6), 0.45, true, tolerance)
            add(stroke, edge.withAlpha(160))
        }
        val font = FontSpec(com.xnotes.core.model.LeanAnchorItem.CAPTION_FONT_PT, FontFace.SANS, bold = true)
        val maxW = (lb.w - 12.0).coerceAtLeast(1.0)
        var text = item.title.trim().ifBlank { com.xnotes.core.model.LeanAnchorItem.DEFAULT_TITLE }
        fun textWidth(s: String): Double = labelMeasurer.advances(s, font).sum()
        if (textWidth(text) > maxW) {
            var lo = 0; var hi = text.length
            while (lo < hi) {
                val mid = (lo + hi + 1) / 2
                if (textWidth(text.substring(0, mid).trimEnd() + "…") <= maxW) lo = mid else hi = mid - 1
            }
            text = if (lo <= 0) "…" else text.substring(0, lo).trimEnd() + "…"
        }
        val captionFlags = TextFlags(wordWrap = false, alignLeft = false, alignTop = true, hAlign = HAlign.CENTER)
        val lineHeight = labelMeasurer.lineHeight(font).coerceAtLeast(1.0)
        val textTop = lb.top + (lb.h - lineHeight) / 2.0 + com.xnotes.core.model.LeanAnchorItem.CAPTION_OPTICAL_DY
        for (line in labelMeasurer.outlineLines(text, font, lb.w, captionFlags)) {
            ShapeTessellator.textPart(line.contours, fg.withAlpha(230)) {
                Pt(lb.x + line.origin.x + it.x, textTop + line.origin.y + it.y)
            }?.let { parts.add(it) }
        }
        return if (parts.isEmpty()) null else MeshedItem(parts, item.paintBounds())
    }

    /**
     * A note-link button on the infinite canvas: coloured outer margin, outer/inner plates, the
     * chain-link icon, chevron and fitted label/page stack — matching [NoteLinkItem.paint].
     */
    private fun meshNoteLink(item: NoteLinkItem, tolerance: Double): MeshedItem? {
        val parts = ArrayList<MeshPart>()
        fun add(builder: MeshBuilder, color: Rgba, covers: Boolean = false) {
            if (builder.isEmpty) return
            parts.add(
                MeshPart(
                    builder.build(),
                    color,
                    if (color.a >= 255) InkPass.OPAQUE else InkPass.TRANSLUCENT,
                    covers = covers,
                ),
            )
        }
        val look = NoteLinkLook.current
        val radius = NoteLinkItem.cornerRadius(item.rect, look.cornerScale.toDouble())
        val margin = item.frameMargin()
        val gap = item.innerGap()
        val outer = item.outerBackgroundRect()
        val inner = item.innerButtonRect()
        MeshBuilder().also { b ->
            b.polygon(NoteLinkItem.roundedOutline(item.rect, radius))
            add(b, item.color.withAlpha(255), covers = true)
        }
        MeshBuilder().also { b ->
            b.polygon(NoteLinkItem.roundedOutline(outer, (radius - margin).coerceAtLeast(0.0)))
            add(b, look.background.withAlpha(255), covers = true)
        }
        MeshBuilder().also { b ->
            b.polygon(NoteLinkItem.roundedOutline(inner, (radius - margin - gap).coerceAtLeast(0.0)))
            add(b, look.innerBackground.withAlpha(255), covers = true)
        }
        val iconBox = item.iconRect()
        if (iconBox.w > 0.0 && iconBox.h > 0.0) {
            MeshBuilder().also { b ->
                b.polygon(NoteLinkItem.roundedOutline(iconBox, iconBox.w * 0.30))
                add(b, item.color.withAlpha(46))
            }
            val s = minOf(iconBox.w, iconBox.h)
            val iconWidth = (s * 0.075).coerceIn(1.15, 1.9)
            MeshBuilder().also { b ->
                for (run in item.linkIconRuns(iconBox)) b.polylineRibbon(run, iconWidth / 2.0, false, tolerance)
                add(b, look.text.withAlpha(225))
            }
        }
        item.chevronRect()?.let { box ->
            val cy = box.centerY
            val x0 = box.left + box.w * 0.12
            val x1 = box.right - box.w * 0.12
            val half = box.h * 0.34
            val chevronWidth = (box.w * 0.16).coerceIn(1.15, 1.75)
            MeshBuilder().also { b ->
                b.polylineRibbon(listOf(Pt(x0, cy - half), Pt(x1, cy), Pt(x0, cy + half)), chevronWidth / 2.0, false, tolerance)
                add(b, look.secondaryText.withAlpha(185))
            }
        }
        item.layoutText { text, font, width, flags -> labelMeasurer.measure(text, font, width, flags).h }?.let { layout ->
            for (block in layout.blocks) {
                val ink = if (block.secondary) look.secondaryText else look.text
                for (line in labelMeasurer.outlineLines(block.text, block.font, block.box.w, layout.flags)) {
                    ShapeTessellator.textPart(line.contours, ink) {
                        Pt(block.box.x + line.origin.x + it.x, block.box.y + line.origin.y + it.y)
                    }?.let { parts.add(it) }
                }
            }
        }
        return if (parts.isEmpty()) null else MeshedItem(parts, item.paintBounds())
    }

    private fun meshBrowserAnchor(item: BrowserAnchorItem, tolerance: Double): MeshedItem? {
        val parts = ArrayList<MeshPart>()
        fun add(builder: MeshBuilder, color: Rgba, covers: Boolean = false) {
            if (builder.isEmpty) return
            parts.add(
                MeshPart(
                    builder.build(),
                    color,
                    if (color.a >= 255) InkPass.OPAQUE else InkPass.TRANSLUCENT,
                    covers = covers,
                ),
            )
        }
        val b = item.iconRect()
        val paper = item.color.withAlpha(255)
        val edge = shadeColor(item.color, 0.18)
        val fg = if (item.color.luminance() > 0.5) Rgba(28, 32, 40, 255) else Rgba(248, 250, 252, 255)
        val body = MathStudioInstanceItem.roundedOutline(b, BrowserAnchorItem.RADIUS, 8)
        MeshBuilder().also { shadow ->
            shadow.polygon(MathStudioInstanceItem.roundedOutline(Rect(b.x, b.y + 1.2, b.w, b.h), BrowserAnchorItem.RADIUS, 8))
            add(shadow, Rgba(0, 0, 0, 28))
        }
        MeshBuilder().also { fill ->
            fill.polygon(body)
            add(fill, paper, covers = true)
        }
        MeshBuilder().also { stroke ->
            stroke.polylineRibbon(body, 0.6, true, tolerance)
            add(stroke, edge)
        }
        val c = b.center
        val rad = b.w * 0.29
        val globePen = fg.withAlpha(235)
        fun ring(cx: Double, cy: Double, rx: Double, ry: Double, n: Int = 24): List<Pt> =
            (0 until n).map {
                val a = it * Math.PI * 2.0 / n
                Pt(cx + rx * kotlin.math.cos(a), cy + ry * kotlin.math.sin(a))
            }
        MeshBuilder().also { g ->
            g.polylineRibbon(ring(c.x, c.y, rad, rad), 0.675, true, tolerance)
            g.polylineRibbon(listOf(Pt(c.x - rad, c.y), Pt(c.x + rad, c.y)), 0.675, false, tolerance)
            g.polylineRibbon(ring(c.x, c.y, rad * 0.46, rad), 0.675, true, tolerance)
            g.polylineRibbon(listOf(Pt(c.x, c.y - rad), Pt(c.x, c.y + rad)), 0.675, false, tolerance)
            add(g, globePen)
        }
        val lb = item.labelRect()
        MeshBuilder().also { fill ->
            fill.polygon(MathStudioInstanceItem.roundedOutline(lb, 7.0, 6))
            add(fill, paper, covers = true)
        }
        MeshBuilder().also { stroke ->
            stroke.polylineRibbon(MathStudioInstanceItem.roundedOutline(lb, 7.0, 6), 0.45, true, tolerance)
            add(stroke, edge.withAlpha(160))
        }
        val font = FontSpec(8.5, FontFace.SANS, bold = true)
        val maxW = (lb.w - 12.0).coerceAtLeast(1.0)
        var text = item.title.trim().ifBlank { BrowserAnchorItem.DEFAULT_TITLE }
        fun textWidth(s: String): Double = labelMeasurer.advances(s, font).sum()
        if (textWidth(text) > maxW) {
            var lo = 0; var hi = text.length
            while (lo < hi) {
                val mid = (lo + hi + 1) / 2
                if (textWidth(text.substring(0, mid).trimEnd() + "…") <= maxW) lo = mid else hi = mid - 1
            }
            text = if (lo <= 0) "…" else text.substring(0, lo).trimEnd() + "…"
        }
        val lineHeight = labelMeasurer.lineHeight(font).coerceAtLeast(1.0)
        val textTop = MathStudioInstanceItem.labelTextTop(lb, lineHeight)
        for (line in labelMeasurer.outlineLines(text, font, lb.w, com.xnotes.core.pal.TextFlags(wordWrap = false, alignLeft = false, alignTop = true, hAlign = HAlign.CENTER))) {
            ShapeTessellator.textPart(line.contours, fg.withAlpha(230)) {
                Pt(lb.x + line.origin.x + it.x, textTop + line.origin.y + it.y)
            }?.let { parts.add(it) }
        }
        return if (parts.isEmpty()) null else MeshedItem(parts, item.paintBounds())
    }

    private fun shadeColor(c: Rgba, toBlack: Double): Rgba {
        val f = toBlack.coerceIn(0.0, 1.0)
        return Rgba(
            (c.r * (1.0 - f)).toInt().coerceIn(0, 255),
            (c.g * (1.0 - f)).toInt().coerceIn(0, 255),
            (c.b * (1.0 - f)).toInt().coerceIn(0, 255),
            255,
        )
    }

    private fun roundedRect(r: Rect, radius: Double): List<Pt> {
        val rad = radius.coerceIn(0.0, minOf(r.w, r.h) / 2.0)
        if (rad <= 0.25) return listOf(r.topLeft, Pt(r.right, r.top), Pt(r.right, r.bottom), Pt(r.left, r.bottom))
        val seg = 3
        val out = ArrayList<Pt>(4 * seg + 8)
        fun arc(cx: Double, cy: Double, from: Double, to: Double) {
            for (i in 0..seg) {
                val a = from + (to - from) * i / seg
                out.add(Pt(cx + rad * kotlin.math.cos(a), cy + rad * kotlin.math.sin(a)))
            }
        }
        out.add(Pt(r.left + rad, r.top))
        out.add(Pt(r.right - rad, r.top))
        arc(r.right - rad, r.top + rad, -Math.PI / 2.0, 0.0)
        out.add(Pt(r.right, r.top + rad))
        out.add(Pt(r.right, r.bottom - rad))
        arc(r.right - rad, r.bottom - rad, 0.0, Math.PI / 2.0)
        out.add(Pt(r.right - rad, r.bottom))
        out.add(Pt(r.left + rad, r.bottom))
        arc(r.left + rad, r.bottom - rad, Math.PI / 2.0, Math.PI)
        out.add(Pt(r.left, r.bottom - rad))
        out.add(Pt(r.left, r.top + rad))
        arc(r.left + rad, r.top + rad, Math.PI, 3.0 * Math.PI / 2.0)
        return out
    }

    private fun shade(c: Rgba, toBlack: Double): Rgba {
        val f = toBlack.coerceIn(0.0, 1.0)
        return Rgba((c.r * (1.0 - f)).toInt().coerceIn(0, 255), (c.g * (1.0 - f)).toInt().coerceIn(0, 255), (c.b * (1.0 - f)).toInt().coerceIn(0, 255), 255)
    }

    /** [part] shifted by a paper offset, for note-local ink meshed at the origin. */
    private fun translated(part: MeshPart, dx: Double, dy: Double): MeshPart {
        if (dx == 0.0 && dy == 0.0) return part
        val m = part.mesh
        val pos = m.positions.copyOf()
        for (i in pos.indices step 2) {
            pos[i] += dx
            pos[i + 1] += dy
        }
        return MeshPart(MeshData(pos, m.offsets, m.indices, m.colors), part.color, part.pass, part.glow, part.covers)
    }

    /** The pill as [AudioPill] lays it out, in opaque parts back to front, its text set as glyphs. */
    private fun meshAudio(item: AudioItem, tolerance: Double): MeshedItem {
        val l = AudioPill.layout(item)
        val look = AudioLook.current
        val parts = ArrayList<MeshPart>()
        fun fill(polys: List<List<Pt>>, color: Rgba) {
            val b = MeshBuilder()
            for (p in polys) b.polygon(p)
            if (!b.isEmpty) parts.add(MeshPart(b.build(), color, InkPass.OPAQUE))
        }
        fun text(s: String, font: FontSpec, at: Pt, color: Rgba) {
            if (s.isEmpty()) return
            val width = item.measurer.advances(s, font).sum() + font.pointSize
            val top = at.y - item.measurer.metrics(font).ascent
            ShapeTessellator.textPart(item.measurer.outline(s, font, width), color) { Pt(at.x + it.x, top + it.y) }?.let { parts.add(it) }
        }
        fill(listOf(l.body), look.body)
        MeshBuilder().also {
            it.circle(l.discCenter.x, l.discCenter.y, l.discRadius, tolerance)
            parts.add(MeshPart(it.build(), look.disc, InkPass.OPAQUE))
        }
        fill(l.glyph, look.glyph)
        for ((color, bars) in l.bars.indices.groupBy { AudioPill.barColor(look, l, it) }) fill(bars.map { l.bars[it] }, color)
        text(l.name, l.nameFont, l.nameAt, look.name)
        text(l.time, l.timeFont, l.timeAt, if (l.active) look.timeActive else look.time)
        return MeshedItem(parts, item.paintBounds())
    }

    private fun meshStroke(stroke: Stroke, tolerance: Double): MeshedItem? {
        if (stroke.isEmpty) return null
        if (stroke.tool == Tool.DASHED) return meshDashed(stroke, tolerance)
        val ribbon = if (stroke.squareTip) MeshBuilder().also { b -> SquareTip.hulls(stroke.geometry()).forEach { b.polygon(it) } }.build()
            else StrokeTessellator.tessellate(stroke.geometry(), tolerance)
        val mesh = MeshClip.clip(ribbon, stroke.cuts)
        if (mesh.isEmpty) return null
        if (stroke.config.neon && stroke.tool != Tool.HIGHLIGHTER) {
            return neonStroke(stroke, mesh, tolerance)
        }
        val part = MeshPart(mesh, stroke.renderColor, passFor(stroke))
        return MeshedItem(listOf(part), stroke.paintBounds(), narrowestHalfWidth(stroke))
    }

    /**
     * One run of a stroke still under the pen, meshed straight off its live ribbon rather than off
     * a built geometry. The infinite canvas draws a wet stroke as runs — the settled ones uploaded
     * once each, the moving one re-meshed every frame — so what a frame costs stops growing with
     * the stroke.
     *
     * Only for ink the runs can be laid over each other freely, which is opaque and un-neon ink
     * ([Stroke.wetCacheable]); anything else is meshed whole by [mesh]. [dashPhase] is the arc the
     * runs before this one spent, so the dashed pen's rhythm carries across the join.
     */
    /** Immutable snapshot of a [RibbonPoints] slice, safe to mesh off the UI thread. */
    class RibbonSlice(
        private val xs: DoubleArray,
        private val ys: DoubleArray,
        private val hws: DoubleArray,
        private val pws: DoubleArray,
        override val hasRails: Boolean,
        private val lxs: DoubleArray?,
        private val lys: DoubleArray?,
        private val rxs: DoubleArray?,
        private val rys: DoubleArray?,
    ) : RibbonPoints {
        override val pointCount: Int get() = xs.size
        override fun cx(i: Int): Double = xs[i]
        override fun cy(i: Int): Double = ys[i]
        override fun hw(i: Int): Double = hws[i]
        override fun pw(i: Int): Double = pws[i]
        override fun leftX(i: Int): Double = lxs?.get(i) ?: xs[i]
        override fun leftY(i: Int): Double = lys?.get(i) ?: ys[i]
        override fun rightX(i: Int): Double = rxs?.get(i) ?: xs[i]
        override fun rightY(i: Int): Double = rys?.get(i) ?: ys[i]

        companion object {
            /** Centreline + radii only, for analytic capsule rendering that never needs rails. */
            fun copyCenters(ribbon: RibbonPoints, from: Int, count: Int): RibbonSlice {
                val xs = DoubleArray(count)
                val ys = DoubleArray(count)
                val hws = DoubleArray(count)
                val pws = DoubleArray(count)
                for (i in 0 until count) {
                    val k = from + i
                    xs[i] = ribbon.cx(k)
                    ys[i] = ribbon.cy(k)
                    hws[i] = ribbon.hw(k)
                    pws[i] = ribbon.pw(k)
                }
                return RibbonSlice(xs, ys, hws, pws, false, null, null, null, null)
            }

            fun copyOf(ribbon: RibbonPoints, from: Int, count: Int): RibbonSlice {
                val xs = DoubleArray(count)
                val ys = DoubleArray(count)
                val hws = DoubleArray(count)
                val pws = DoubleArray(count)
                val rails = ribbon.hasRails
                val lxs = if (rails) DoubleArray(count) else null
                val lys = if (rails) DoubleArray(count) else null
                val rxs = if (rails) DoubleArray(count) else null
                val rys = if (rails) DoubleArray(count) else null
                for (i in 0 until count) {
                    val k = from + i
                    xs[i] = ribbon.cx(k)
                    ys[i] = ribbon.cy(k)
                    hws[i] = ribbon.hw(k)
                    pws[i] = ribbon.pw(k)
                    if (rails) {
                        lxs!![i] = ribbon.leftX(k)
                        lys!![i] = ribbon.leftY(k)
                        rxs!![i] = ribbon.rightX(k)
                        rys!![i] = ribbon.rightY(k)
                    }
                }
                return RibbonSlice(xs, ys, hws, pws, rails, lxs, lys, rxs, rys)
            }
        }
    }

    /** Mesh an immutable [RibbonSlice] off the UI thread without touching the live [Stroke]. */
    fun meshSlice(
        slice: RibbonSlice,
        tool: Tool,
        color: Rgba,
        pass: InkPass,
        dashLength: Double,
        dashGap: Double,
        baseWidth: Double,
        dashPhase: Double,
        tolerance: Double = StrokeTessellator.DEFAULT_TOLERANCE,
    ): MeshPart? {
        val count = slice.pointCount
        if (count <= 0) return null
        val mesh = if (tool == Tool.DASHED) {
            StrokeTessellator.tessellateDashed(
                slice, 0, count,
                dashLength, dashGap, baseWidth / 2.0,
                dashPhase, tolerance,
            )
        } else {
            StrokeTessellator.tessellate(slice, 0, count, tolerance)
        }
        if (mesh.isEmpty) return null
        return MeshPart(mesh, color, pass)
    }

    fun meshRun(
        stroke: Stroke,
        ribbon: RibbonPoints,
        from: Int,
        count: Int,
        dashPhase: Double,
        tolerance: Double = StrokeTessellator.DEFAULT_TOLERANCE,
    ): MeshPart? {
        if (count <= 0) return null
        val mesh = if (stroke.tool == Tool.DASHED) {
            StrokeTessellator.tessellateDashed(
                ribbon, from, count,
                stroke.config.dashLength, stroke.config.dashGap, stroke.config.baseWidth / 2.0,
                dashPhase, tolerance,
            )
        } else if (stroke.squareTip) {
            MeshBuilder().also { b -> SquareTip.hulls(ribbon, from, count).forEach { b.polygon(it) } }.build()
        } else {
            StrokeTessellator.tessellate(ribbon, from, count, tolerance)
        }
        if (mesh.isEmpty) return null
        return MeshPart(mesh, stroke.renderColor, passFor(stroke))
    }

    /**
     * The dashed pen draws a broken, constant-width line down its centreline rather than a solid
     * ribbon, and that beats neon in [Stroke]'s own painter, so it does here too. The full ribbon is
     * still what bounds and hit-tests the stroke, so it stays selectable through the gaps.
     */
    private fun meshDashed(stroke: Stroke, tolerance: Double): MeshedItem? {
        val half = stroke.config.baseWidth / 2.0
        val mesh = MeshClip.clip(
            StrokeTessellator.tessellateDashed(
                stroke.geometry(),
                stroke.config.dashLength,
                stroke.config.dashGap,
                half,
                tolerance,
            ),
            stroke.cuts,
        )
        if (mesh.isEmpty) return null
        return MeshedItem(listOf(MeshPart(mesh, stroke.renderColor, passFor(stroke))), stroke.bounds(), half)
    }

    /**
     * Neon, as four layers back to front: a wide faint halo, a tighter brighter one, the tube body
     * lifted toward white so it reads as lit, and a solid white core down the middle. The layout and
     * every constant come from [Stroke]'s own painter, so the two renderers glow alike.
     */
    private fun neonStroke(stroke: Stroke, ribbon: MeshData, tolerance: Double): MeshedItem {
        val strength = stroke.config.neonStrength.coerceIn(0.0, 1.0)
        val body = stroke.renderColor.withAlpha(255)
        val wideRadius = stroke.neonGlowRadius()
        val tightRadius = (
            stroke.config.baseWidth *
                (Stroke.NEON_BLOOM_TIGHT_FACTOR_MIN + Stroke.NEON_BLOOM_TIGHT_FACTOR_SPAN * strength)
            ).coerceAtLeast(Stroke.NEON_BLOOM_TIGHT_MIN)
        val glow = GlowSpec(
            wideRadius = wideRadius,
            wideAlpha = Stroke.NEON_BLOOM_WIDE_ALPHA_MIN + Stroke.NEON_BLOOM_WIDE_ALPHA_SPAN * strength,
            tightRadius = tightRadius,
            tightAlpha = Stroke.NEON_BLOOM_TIGHT_ALPHA_MIN + Stroke.NEON_BLOOM_TIGHT_ALPHA_SPAN * strength,
            bodyColor = Stroke.lighten(body, Stroke.NEON_BODY_LIGHTEN),
            coreColor = Rgba(255, 255, 255, 255),
            coreScale = Stroke.NEON_CORE_FRAC,
        )
        return MeshedItem(
            listOf(MeshPart(ribbon, body, InkPass.GLOW, glow)),
            stroke.paintBounds(),
            narrowestHalfWidth(stroke) * Stroke.NEON_CORE_FRAC,
        )
    }

    /**
     * The thinnest the stroke gets, in content pixels. The renderer needs it to know when the
     * stroke has fallen below a pixel on screen and should be faded rather than fattened.
     */
    private fun narrowestHalfWidth(stroke: Stroke): Double {
        val widths = stroke.geometry().halfWidths
        if (widths.isEmpty()) return 0.0
        var min = Double.MAX_VALUE
        for (w in widths) if (w > 0f && w < min) min = w.toDouble()
        return if (min == Double.MAX_VALUE) 0.0 else min
    }

    private fun meshShape(shape: ShapeItem, tolerance: Double): MeshedItem? {
        val parts = ShapeTessellator.tessellate(shape, tolerance) + ShapeTessellator.labelParts(shape)
        if (parts.isEmpty()) return null
        // Drawn text has no line to fade when it thins out on screen.
        val half = if (shape.shape == com.xnotes.core.shapes.ShapeKind.GLYPHS) 0.0 else shape.strokeWidth / 2.0
        return MeshedItem(parts, shape.paintBounds(), half)
    }

    private fun meshConnector(connector: ConnectorItem, tolerance: Double): MeshedItem? {
        val parts = ShapeTessellator.tessellate(connector, tolerance) + ShapeTessellator.labelParts(connector)
        if (parts.isEmpty()) return null
        return MeshedItem(parts, connector.paintBounds(), connector.strokeWidth / 2.0)
    }

    /** The pass a stroke has to take, from its tool and its resolved ink alpha. */
    fun passFor(stroke: Stroke): InkPass = when {
        stroke.tool == Tool.HIGHLIGHTER ->
            if (stroke.config.highlighterInverse) InkPass.SCREEN else InkPass.MULTIPLY
        stroke.renderColor.a >= 255 -> InkPass.OPAQUE
        else -> InkPass.TRANSLUCENT
    }

    /** [c] lerped toward white by `1 - alpha`: the colour a multiply blend tints by [alpha]. */
    fun multiplyColor(c: Rgba, alpha: Double): Rgba {
        val f = alpha.coerceIn(0.0, 1.0)
        return Rgba(
            (255 - (255 - c.r) * f).toInt().coerceIn(0, 255),
            (255 - (255 - c.g) * f).toInt().coerceIn(0, 255),
            (255 - (255 - c.b) * f).toInt().coerceIn(0, 255),
            255,
        )
    }

    /** [c] scaled toward black by [alpha]: the colour a screen blend lightens by [alpha]. */
    fun screenColor(c: Rgba, alpha: Double): Rgba {
        val f = alpha.coerceIn(0.0, 1.0)
        return Rgba(
            (c.r * f).toInt().coerceIn(0, 255),
            (c.g * f).toInt().coerceIn(0, 255),
            (c.b * f).toInt().coerceIn(0, 255),
            255,
        )
    }
}
