package com.xnotes.core.infinite

import com.xnotes.core.audio.AudioPill
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.AudioItem
import com.xnotes.core.model.AudioLook
import com.xnotes.core.model.CanvasItem
import com.xnotes.core.model.ConnectorItem
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.MathStudioInstanceItem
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
     * Tessellation tolerance for vector ink at [zoom]: the finest geometry that stays within the
     * half-pixel screen error budget. Zoomed in this is the lossless default; zoomed out the
     * coarser Lod levels drop cap/join discs that would cover fractions of a pixel.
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
        // Soft layered card shadows.
        MeshBuilder().also { shadow ->
            shadow.polygon(StickyNoteItem.paperOutline(Rect(b.x + 2.5, b.y + 5.0, b.w, b.h)))
            add(shadow, Rgba(0, 0, 0, 20))
        }
        MeshBuilder().also { shadow ->
            shadow.polygon(StickyNoteItem.paperOutline(Rect(b.x + 1.0, b.y + 2.5, b.w, b.h)))
            add(shadow, Rgba(0, 0, 0, 28))
        }
        MeshBuilder().also { body ->
            body.polygon(outline)
            add(body, item.paperColor(), covers = true)
        }
        MeshBuilder().also { border ->
            border.polylineRibbon(outline, StickyNoteItem.BORDER_WIDTH / 2.0, true, tolerance)
            add(border, item.borderColor())
        }
        val radius = StickyNoteItem.cardRadius(b)
        val f = StickyNoteItem.FOLD
        MeshBuilder().also { shine ->
            shine.polylineRibbon(
                listOf(Pt(b.left + radius * 0.55, b.top + 1.5), Pt(b.right - f * 0.7, b.top + 1.5)),
                0.6, false, tolerance,
            )
            add(shine, item.highlightColor().withAlpha(110))
        }
        MeshBuilder().also { shade ->
            shade.polylineRibbon(
                listOf(Pt(b.left + radius * 0.4, b.bottom - 2.0), Pt(b.right - radius * 0.4, b.bottom - 2.0)),
                0.6, false, tolerance,
            )
            add(shade, item.bottomEdgeColor().withAlpha(55))
        }
        MeshBuilder().also { fold ->
            fold.polygon(StickyNoteItem.foldPoints(b, f))
            add(fold, item.foldColor())
        }
        MeshBuilder().also { crease ->
            crease.polylineRibbon(listOf(Pt(b.right - f, b.top), Pt(b.right, b.top + f)), 0.75, false, tolerance)
            add(crease, item.detailColor())
        }
        val headerY = b.top + StickyNoteItem.TOP_BAR - 0.5
        MeshBuilder().also { rule ->
            rule.polylineRibbon(listOf(Pt(b.left + StickyNoteItem.PAD, headerY), Pt(b.right - StickyNoteItem.PAD, headerY)), 0.5, false, tolerance)
            add(rule, item.headerRuleColor().withAlpha(55))
        }
        // Raised circular controls: collapse × and the paper-colour swatch.
        val fg = item.textColor()
        val chip = fg.withAlpha(24)
        val ring = fg.withAlpha(92)
        val c = StickyNoteItem.collapseCenter(b)
        MeshBuilder().also { shadow ->
            shadow.circle(c.x, c.y + 1.5, StickyNoteItem.CONTROL_RADIUS + 0.5, tolerance)
            add(shadow, Rgba(0, 0, 0, 30))
        }
        MeshBuilder().also { back ->
            back.circle(c.x, c.y, StickyNoteItem.CONTROL_RADIUS, tolerance)
            add(back, chip)
        }
        MeshBuilder().also { outlineRing ->
            circleStroke(outlineRing, c, StickyNoteItem.CONTROL_RADIUS, 0.7)
            add(outlineRing, ring)
        }
        MeshBuilder().also { minimize ->
            val h = 4.4
            minimize.polylineRibbon(listOf(Pt(c.x - h, c.y), Pt(c.x + h, c.y)), 1.1, false, tolerance)
            add(minimize, fg.withAlpha(235))
        }
        val d = StickyNoteItem.colorCenter(b)
        MeshBuilder().also { shadow ->
            shadow.circle(d.x, d.y + 1.5, StickyNoteItem.CONTROL_RADIUS + 0.5, tolerance)
        }.also { add(it, Rgba(0, 0, 0, 30)) }
        MeshBuilder().also { back ->
            back.circle(d.x, d.y, StickyNoteItem.CONTROL_RADIUS, tolerance)
            add(back, chip)
        }
        MeshBuilder().also { outlineRing ->
            circleStroke(outlineRing, d, StickyNoteItem.CONTROL_RADIUS, 0.7)
            add(outlineRing, ring)
        }
        MeshBuilder().also { dot ->
            dot.circle(d.x, d.y, StickyNoteItem.DOT_RADIUS, tolerance)
            add(dot, item.paperColor())
        }
        MeshBuilder().also { ring ->
            circleStroke(ring, d, StickyNoteItem.DOT_RADIUS, 0.8)
            add(ring, fg.withAlpha(170))
        }
        MeshBuilder().also { glint ->
            glint.circle(d.x - StickyNoteItem.DOT_RADIUS * 0.35, d.y - StickyNoteItem.DOT_RADIUS * 0.35, 1.8, tolerance)
            add(glint, StickyNoteItem.lighten(item.paperColor(), 0.60).withAlpha(150))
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
        val outline = MathStudioInstanceItem.iconOutline(b)
        MeshBuilder().also { body ->
            body.polygon(outline)
            if (!body.isEmpty) parts.add(MeshPart(body.build(), item.paperColor(), InkPass.OPAQUE, covers = true))
        }
        MeshBuilder().also { edge ->
            edge.polylineRibbon(outline, MathStudioInstanceItem.ICON_EDGE_WIDTH / 2.0, true, tolerance)
            if (!edge.isEmpty) parts.add(MeshPart(edge.build(), item.edgeColor(), InkPass.OPAQUE))
        }
        val f = MathStudioInstanceItem.ICON_FOLD
        MeshBuilder().also { fold ->
            fold.polygon(listOf(Pt(b.right - f, b.top), Pt(b.right, b.top + f), Pt(b.right - f, b.top + f)))
            if (!fold.isEmpty) parts.add(MeshPart(fold.build(), item.foldColor(), InkPass.OPAQUE))
        }
        // Calculator glyph: display bar + button grid (initial design)
        val fg = item.textColor()
        val cx = b.center.x
        val cy = b.center.y
        val s = MathStudioInstanceItem.ICON_SIZE * 0.62
        val half = s / 2.0
        val calcRect = com.xnotes.core.geometry.Rect(cx - half, cy - half + 2.0, s, s * 0.92)
        MeshBuilder().also { disp ->
            disp.polygon(
                listOf(
                    Pt(calcRect.left + 3, calcRect.top + 4),
                    Pt(calcRect.right - 3, calcRect.top + 4),
                    Pt(calcRect.right - 3, calcRect.top + 10),
                    Pt(calcRect.left + 3, calcRect.top + 10),
                ),
            )
            if (!disp.isEmpty) parts.add(MeshPart(disp.build(), fg.withAlpha(18), InkPass.OPAQUE))
        }
        MeshBuilder().also { dispBorder ->
            dispBorder.polylineRibbon(
                listOf(
                    Pt(calcRect.left + 3, calcRect.top + 4),
                    Pt(calcRect.right - 3, calcRect.top + 4),
                    Pt(calcRect.right - 3, calcRect.top + 10),
                    Pt(calcRect.left + 3, calcRect.top + 10),
                ),
                0.5, true, tolerance,
            )
            if (!dispBorder.isEmpty) parts.add(MeshPart(dispBorder.build(), fg.withAlpha(90), InkPass.OPAQUE))
        }
        val btnSize = 4.5
        val gapX = (calcRect.w - 6 - btnSize * 3) / 2.0
        val gapY = 4.0
        val startX = calcRect.left + 3
        val startY = calcRect.top + 14
        for (row in 0 until 3) {
            for (col in 0 until 3) {
                val bx = startX + col * (btnSize + gapX)
                val by = startY + row * (btnSize + gapY)
                MeshBuilder().also { btn ->
                    btn.polygon(listOf(Pt(bx, by), Pt(bx + btnSize, by), Pt(bx + btnSize, by + btnSize), Pt(bx, by + btnSize)))
                    if (!btn.isEmpty) parts.add(MeshPart(btn.build(), fg.withAlpha(85), InkPass.OPAQUE))
                }
            }
        }
        // Label under icon — meshed for GL so infinite canvas shows it without needing a zoom.
        if (item.name.isNotBlank() && item.name != MathStudioInstanceItem.DEFAULT_NAME) {
            val label = item.name.take(18)
            val font = FontSpec(7.0, FontFace.SANS)
            val flags = TextFlags(wordWrap = false, alignLeft = false, alignTop = true, hAlign = HAlign.CENTER)
            val labelBox = com.xnotes.core.geometry.Rect(b.left - 12, b.bottom + 2, b.w + 24, 12.0)
            val labelColor = Rgba(35, 35, 35, 255)
            val haloColor = Rgba(255, 255, 255, 220)
            // Halo for contrast (inverse of page colour effect via dark/light)
            for (dx in -1..1) {
                for (dy in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    for (line in labelMeasurer.outlineLines(label, font, labelBox.w, flags)) {
                        ShapeTessellator.textPart(line.contours, haloColor) { Pt(labelBox.x + line.origin.x + it.x + dx * 0.6, labelBox.y + line.origin.y + it.y + dy * 0.6) }?.let { parts.add(it) }
                    }
                }
            }
            for (line in labelMeasurer.outlineLines(label, font, labelBox.w, flags)) {
                ShapeTessellator.textPart(line.contours, labelColor) { Pt(labelBox.x + line.origin.x + it.x, labelBox.y + line.origin.y + it.y) }?.let { parts.add(it) }
            }
        }
        return if (parts.isEmpty()) null else MeshedItem(parts, item.paintBounds())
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
