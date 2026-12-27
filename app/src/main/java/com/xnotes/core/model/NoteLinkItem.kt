package com.xnotes.core.model

import com.xnotes.core.geometry.Affine
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.pal.FontFace
import com.xnotes.core.pal.FillRule
import com.xnotes.core.pal.FontSpec
import com.xnotes.core.pal.HAlign
import com.xnotes.core.pal.Pen
import com.xnotes.core.pal.Renderer
import com.xnotes.core.pal.TextFlags
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** One run of text inside a note-link button, placed in page space. */
data class NoteLinkTextBlock(
    val text: String,
    val font: FontSpec,
    val box: Rect,
    val secondary: Boolean = false,
)

/** The fitted, centred text stack of a note-link button. */
data class NoteLinkTextLayout(
    val blocks: List<NoteLinkTextBlock>,
    val pad: Double,
    val flags: TextFlags,
)

/**
 * A tappable link to pages of another note (or the same note), placed freely on
 * a page like an image: it moves with long-press drag and resizes by its corners.
 *
 * - [displayName] is the custom label painted on the button.
 * - [targetUri] is the SAF document URI of the linked note, or "" for a link
 *   within the same document ("jump" instead of opening another tab).
 * - [targetName] is the linked file's display name (for the button + dialogs).
 * - [pages] are 0-based page indices in the linked document (one or more).
 * - [color] fills the outer margin around the button.
 *
 * The button is layered: a coloured margin, a larger background, then a lighter inner
 * button carrying the text. Its corner shape follows the app's corner preference. The
 * painted text always scales with the box and is truncated to fit inside the inner button,
 * so shrinking it can never push text outside.
 */
class NoteLinkItem(
    var rect: Rect,
    var displayName: String = "",
    var targetUri: String = "",
    var targetName: String = "",
    pages: List<Int> = emptyList(),
    var color: Rgba = DEFAULT_COLOR,
) : CanvasItem, Resizable {

    override val kind = KIND
    override val resizable = true
    override val mirrorable = false
    override var locked = false
    override var omittedBy: Int = 0
    override var group: Int? = null

    var pages: List<Int> = pages.filter { it >= 0 }.distinct().sorted()
        set(value) {
            field = value.filter { it >= 0 }.distinct().sorted()
        }

    /** The card's fixed aspect ratio: resizing scales it uniformly so the text layout never distorts. */
    val aspectRatio: Double =
        if (rect.w > 0.0 && rect.h > 0.0) rect.w / rect.h else DEFAULT_WIDTH / DEFAULT_HEIGHT

    /** True when this links within its own document (tap jumps instead of opening a tab). */
    val isSelf: Boolean get() = targetUri.isBlank()

    /** First linked page, or null when no pages are set. */
    val firstPage: Int? get() = pages.firstOrNull()

    /** The label painted on the button: the custom name, else the file name, else a fallback. */
    fun label(): String = displayName.ifBlank { targetName.ifBlank { "Note link" } }

    /** Human 1-based "p. 5" / "pp. 5-7" summary of [pages], or "" when empty. */
    fun pagesLabel(): String = formatPages(pages)

    /** Coloured outer margin between the item box and the larger background. */
    fun frameMargin(): Double =
        (minOf(rect.w, rect.h) * FRAME_FRACTION).coerceIn(MIN_FRAME_MARGIN, MAX_FRAME_MARGIN)

    /** Gap between the larger background and the inner button. */
    fun innerGap(): Double =
        (minOf(rect.w, rect.h) * INNER_GAP_FRACTION).coerceIn(MIN_INNER_GAP, MAX_INNER_GAP)

    /** The larger outer background, inset by [frameMargin]. */
    fun outerBackgroundRect(): Rect = insetRect(rect, frameMargin())

    /** The lighter inner button that holds the text. */
    fun innerButtonRect(): Rect = insetRect(rect, frameMargin() + innerGap())

    /** The item's full outline in page space using the current corner preference. */
    fun outline(look: NoteLinkLook = NoteLinkLook.current): List<Pt> =
        roundedOutline(rect, cornerRadius(rect, look.cornerScale.toDouble()))

    override fun paint(r: Renderer) {
        val look = NoteLinkLook.current
        val radius = cornerRadius(rect, look.cornerScale.toDouble())
        val margin = frameMargin()
        val gap = innerGap()
        val outer = outerBackgroundRect()
        val inner = innerButtonRect()
        // Outside both: the user's chosen colour as a solid margin.
        r.fillPolygon(
            roundedOutline(rect, radius),
            color.withAlpha(255),
            FillRule.NONZERO,
        )
        // Larger background: the app's default background colour.
        r.fillPolygon(
            roundedOutline(outer, (radius - margin).coerceAtLeast(0.0)),
            look.background.withAlpha(255),
            FillRule.NONZERO,
        )
        // Inner button: a lighter shade of the same background, carrying the text.
        r.fillPolygon(
            roundedOutline(inner, (radius - margin - gap).coerceAtLeast(0.0)),
            look.innerBackground.withAlpha(255),
            FillRule.NONZERO,
        )
        val layout = layoutText { text, font, width, flags -> r.textHeight(text, font, width, flags) } ?: return
        if (layout.blocks.isEmpty()) return
        val clip = Rect(
            inner.x + layout.pad, inner.y + layout.pad,
            (inner.w - layout.pad * 2.0).coerceAtLeast(1.0),
            (inner.h - layout.pad * 2.0).coerceAtLeast(1.0),
        )
        // The layout fits every run inside the padded inner button; the clip is a final guard
        // against any backend's glyph overhang painting outside it.
        r.save()
        r.clipRect(clip)
        for (block in layout.blocks) {
            val ink = if (block.secondary) look.secondaryText else look.text
            r.drawText(block.text, block.box, block.font, ink, layout.flags)
        }
        r.restore()
    }

    private fun insetRect(source: Rect, by: Double): Rect {
        val d = by.coerceAtLeast(0.0)
        return Rect(
            source.x + d,
            source.y + d,
            (source.w - 2.0 * d).coerceAtLeast(0.0),
            (source.h - 2.0 * d).coerceAtLeast(0.0),
        )
    }

    /**
     * Lay out the full label and page summary inside the inner button, wrapped and centred as a
     * single stack. Both runs are always kept whole and scaled down together when needed; adding
     * or removing text or resizing the button never drops characters. [measure] supplies wrapped
     * text height using the same font/wrap contract as the target renderer.
     */
    fun layoutText(measure: (String, FontSpec, Double, TextFlags) -> Double): NoteLinkTextLayout? {
        val inner = innerButtonRect()
        val pad = min(PAD, min(inner.w, inner.h) * PAD_FRACTION).coerceAtLeast(0.0)
        val availW = inner.w - pad * 2.0
        val availH = inner.h - pad * 2.0
        if (availW <= 0.0 || availH <= 0.0) return null
        val labelText = label()
        val pagesText = pagesLabel()
        val flags = TextFlags(wordWrap = true, alignLeft = false, alignTop = false, hAlign = HAlign.CENTER)
        fun gapAt(scale: Double): Double = if (pagesText.isEmpty()) 0.0 else max(1.0, BASE_GAP_PX * scale)
        fun fonts(scale: Double): Pair<FontSpec, FontSpec?> = FontSpec(MAX_LABEL_PT * scale, FontFace.SANS, bold = true) to
            if (pagesText.isEmpty()) null else FontSpec(MAX_PAGES_PT * scale, FontFace.SANS, bold = false)
        fun heightAt(scale: Double): Double {
            val (labelFont, pagesFont) = fonts(scale)
            val lh = measure(labelText, labelFont, availW, flags)
            if (pagesFont == null) return lh
            return lh + gapAt(scale) + measure(pagesText, pagesFont, availW, flags)
        }
        val scale = if (heightAt(1.0) <= availH + 0.01) {
            1.0
        } else {
            var lo = MIN_FIT_SCALE
            var hi = 1.0
            repeat(10) {
                val mid = (lo + hi) / 2.0
                if (heightAt(mid) <= availH) lo = mid else hi = mid
            }
            // Even absurdly long labels must stay whole: if the initial floor still
            // overflows, shrink further so the clipping guard never removes glyphs.
            var fit = lo
            var guard = 0
            while (fit > 1e-5 && heightAt(fit) > availH + 0.01 && guard < 8) {
                fit *= (availH / heightAt(fit)).coerceIn(0.05, 0.95)
                guard++
            }
            fit
        }
        val (labelFont, pagesFont) = fonts(scale)
        val labelH = measure(labelText, labelFont, availW, flags).coerceAtLeast(0.0)
        val pagesH = pagesFont?.let { measure(pagesText, it, availW, flags).coerceAtLeast(0.0) } ?: 0.0
        val gap = gapAt(scale)
        val total = labelH + gap + pagesH
        val top = inner.y + pad + max(0.0, (availH - total) / 2.0)
        val blocks = ArrayList<NoteLinkTextBlock>(if (pagesFont == null) 1 else 2)
        blocks += NoteLinkTextBlock(
            labelText, labelFont,
            Rect(inner.x + pad, top, availW, max(1.0, labelH)),
        )
        if (pagesFont != null) {
            blocks += NoteLinkTextBlock(
                pagesText, pagesFont,
                Rect(inner.x + pad, top + labelH + gap, availW, max(1.0, pagesH)),
                secondary = true,
            )
        }
        return NoteLinkTextLayout(blocks, pad, flags)
    }

    /**
     * The text that fits on one line in an [availW] x [availH] box: the label plus
     * the page summary ("Label · p. 5"), truncated with an ellipsis so it never
     * overflows. Always a single line, so every backend (canvas and PDF export)
     * lays it out identically. Public for tests.
     */
    fun fittedText(availW: Double, availH: Double): String {
        val size = textSize(availW, availH)
        if (size <= 0.0 || availW <= 0.0 || availH <= 0.0) return ""
        val perLine = (availW / (size * CHAR_WIDTH)).toInt().coerceAtLeast(1)
        val sub = pagesLabel()
        val single = if (sub.isEmpty()) label() else "${label()} · $sub"
        return truncate(single, perLine)
    }

    /** The point size for an [availW] x [availH] box, clamped to a readable range. */
    fun textSize(availW: Double, availH: Double): Double {
        if (availW <= 0.0 || availH <= 0.0) return 0.0
        return minOf(availW / WIDTH_EMS, availH / HEIGHT_EMS).coerceIn(MIN_TEXT_SIZE, MAX_TEXT_SIZE)
    }

    override fun bounds(): Rect = rect

    override fun translate(dx: Double, dy: Double) {
        rect = rect.translate(dx, dy)
    }

    override fun contains(p: Pt): Boolean = rect.contains(p)

    override fun centroid(): Pt = rect.center

    override fun intersectsCircle(cx: Double, cy: Double, radius: Double): Boolean =
        rect.distanceTo(Pt(cx, cy)) <= radius

    override fun geometry(): GeoHandle = RectHandle(rect)

    override fun setGeometry(handle: GeoHandle) {
        if (handle !is RectHandle) return
        // Uniformly scale around the requested centre, keeping the fixed aspect ratio and minimum size.
        val target = handle.rect
        val minW = max(MIN_WIDTH, MIN_HEIGHT * aspectRatio)
        val w = target.w.coerceAtLeast(minW)
        val h = w / aspectRatio
        rect = Rect(target.centerX - w / 2.0, target.centerY - h / 2.0, w, h)
    }

    override fun snapshotGeometry(): GeometrySnapshot = NoteLinkSnapshot(rect)

    override fun restoreGeometry(snap: GeometrySnapshot) {
        if (snap is NoteLinkSnapshot) rect = snap.rect
    }

    override fun applyTransform(t: Affine) {
        // Upright box like an image: no rotation support; preserve the fixed proportions under
        // group/box transforms by applying one uniform scale about the transformed centre.
        val old = rect
        val corners = listOf(
            t.apply(Pt(old.left, old.top)), t.apply(Pt(old.right, old.top)),
            t.apply(Pt(old.right, old.bottom)), t.apply(Pt(old.left, old.bottom)),
        )
        val target = Rect.bounding(corners)
        val minScale = max(MIN_WIDTH / old.w, MIN_HEIGHT / old.h)
        val s = t.linearScale.coerceAtLeast(minScale).coerceAtLeast(0.0001)
        val w = old.w * s
        val h = old.h * s
        rect = Rect(target.centerX - w / 2.0, target.centerY - h / 2.0, w, h)
    }

    companion object {
        const val KIND = "notelink"
        val DEFAULT_COLOR = Rgba(64, 156, 255)
        /** Legacy constants kept for API compatibility; buttons paint opaque layers instead. */
        const val FILL_ALPHA = 255
        const val BORDER_WIDTH = 2.5

        const val DEFAULT_WIDTH = 220.0
        const val DEFAULT_HEIGHT = 64.0
        const val MIN_WIDTH = 60.0
        const val MIN_HEIGHT = 32.0

        /** Largest point sizes of the main label and the secondary page summary; both shrink together to fit. */
        const val MAX_LABEL_PT = 16.0
        const val MAX_PAGES_PT = 10.5
        const val MIN_FIT_SCALE = 0.05
        const val PAD_FRACTION = 0.10
        const val BASE_GAP_PX = 4.0
        const val SECONDARY_ALPHA = 0.82f

        /** Coloured outer margin and the gap showing the larger background around the inner button. */
        const val FRAME_FRACTION = 0.06
        const val INNER_GAP_FRACTION = 0.06
        const val MIN_FRAME_MARGIN = 2.0
        const val MAX_FRAME_MARGIN = 5.0
        const val MIN_INNER_GAP = 1.5
        const val MAX_INNER_GAP = 4.5

        /** Legacy single-line layout constants kept for API compatibility; paint uses [layoutText]. */
        const val WIDTH_EMS = 9.0
        const val HEIGHT_EMS = 2.5
        const val MIN_TEXT_SIZE = 8.0
        const val MAX_TEXT_SIZE = 24.0
        const val LINE_HEIGHT = 1.25
        const val CHAR_WIDTH = 0.64
        const val PAD = 5.0

        /** Base corner radius relative to the box's smaller side, scaled by the app corner preference. */
        const val CORNER_FRACTION = 0.16
        const val CORNER_SEGMENTS = 5

        /** Box of the default size centred on [center]. */
        fun boxAt(center: Pt): Rect =
            Rect(center.x - DEFAULT_WIDTH / 2.0, center.y - DEFAULT_HEIGHT / 2.0, DEFAULT_WIDTH, DEFAULT_HEIGHT)

        /** Corner radius for [rect] under the app corner preference [cornerScale]. */
        fun cornerRadius(rect: Rect, cornerScale: Double): Double {
            val short = minOf(rect.w, rect.h).coerceAtLeast(0.0)
            return (short * CORNER_FRACTION * cornerScale.coerceAtLeast(0.0)).coerceIn(0.0, short / 2.0)
        }

        /** Clockwise rounded-rectangle outline of [rect] with corner [radius]. */
        fun roundedOutline(rect: Rect, radius: Double): List<Pt> {
            val r = radius.coerceIn(0.0, minOf(rect.w, rect.h) / 2.0)
            if (r <= 0.0) return listOf(rect.topLeft, Pt(rect.right, rect.top), Pt(rect.right, rect.bottom), Pt(rect.left, rect.bottom))
            val out = ArrayList<Pt>(4 * (CORNER_SEGMENTS + 1))
            // Corner centres clockwise from the top-right, with their start angles.
            val corners = listOf(
                Triple(Pt(rect.right - r, rect.top + r), -PI / 2.0, 0.0),
                Triple(Pt(rect.right - r, rect.bottom - r), 0.0, PI / 2.0),
                Triple(Pt(rect.left + r, rect.bottom - r), PI / 2.0, PI),
                Triple(Pt(rect.left + r, rect.top + r), PI, 3.0 * PI / 2.0),
            )
            for ((centre, from, to) in corners) {
                for (i in 0..CORNER_SEGMENTS) {
                    val a = from + (to - from) * i / CORNER_SEGMENTS
                    out.add(Pt(centre.x + r * cos(a), centre.y + r * sin(a)))
                }
            }
            return out
        }

        /** [s] shortened to [max] characters with an ellipsis, or unchanged when it fits. */
        fun truncate(s: String, max: Int): String {
            if (max <= 0) return ""
            if (s.length <= max) return s
            if (max == 1) return "…"
            return s.take(max - 1) + "…"
        }

        /** "p. 5" for one page, "pp. 5, 7-9" for several (1-based for display). */
        fun formatPages(pages: List<Int>): String {
            if (pages.isEmpty()) return ""
            val ones = pages.sorted().distinct().map { it + 1 }
            // Collapse runs: 5,6,7 -> "5-7".
            val parts = ArrayList<String>()
            var runStart = ones[0]
            var runEnd = ones[0]
            for (n in ones.drop(1)) {
                if (n == runEnd + 1) {
                    runEnd = n
                } else {
                    parts.add(if (runStart == runEnd) "$runStart" else "$runStart-$runEnd")
                    runStart = n
                    runEnd = n
                }
            }
            parts.add(if (runStart == runEnd) "$runStart" else "$runStart-$runEnd")
            val body = parts.joinToString(", ")
            return if (ones.size == 1) "p. $body" else "pp. $body"
        }

        /**
         * Parse a user-typed page spec (1-based, e.g. "1, 3-5") into 0-based indices.
         * Out-of-range/high values are kept (validated against the target on follow/export);
         * unparseable tokens are dropped. Empty input yields an empty list.
         */
        fun parsePages(spec: String): List<Int> {
            val out = LinkedHashSet<Int>()
            for (raw in spec.split(',', ';', ' ', '\n', '\t')) {
                val t = raw.trim()
                if (t.isEmpty()) continue
                val dash = t.indexOfFirst { it == '-' || it == '–' || it == '—' }
                if (dash >= 0) {
                    val a = t.substring(0, dash).trim().toIntOrNull()
                    val b = t.substring(dash + 1).trim().toIntOrNull()
                    if (a != null && b != null && a >= 1 && b >= 1) {
                        val lo = minOf(a, b)
                        val hi = maxOf(a, b)
                        // Guard against absurd ranges blowing up the list.
                        if (hi - lo > 10_000) continue
                        for (n in lo..hi) out.add(n - 1)
                    }
                } else {
                    t.toIntOrNull()?.takeIf { it >= 1 }?.let { out.add(it - 1) }
                }
            }
            return out.sorted()
        }

        /** 1-based spec for [pages], e.g. "5" or "1, 3-5" ("" when empty). */
        fun specFor(pages: List<Int>): String {
            if (pages.isEmpty()) return ""
            val ones = pages.sorted().distinct().map { it + 1 }
            val parts = ArrayList<String>()
            var runStart = ones[0]
            var runEnd = ones[0]
            for (n in ones.drop(1)) {
                if (n == runEnd + 1) {
                    runEnd = n
                } else {
                    parts.add(if (runStart == runEnd) "$runStart" else "$runStart-$runEnd")
                    runStart = n
                    runEnd = n
                }
            }
            parts.add(if (runStart == runEnd) "$runStart" else "$runStart-$runEnd")
            return parts.joinToString(", ")
        }
    }
}

/** Snapshot of a note link's geometry (only its box moves/resizes). */
private data class NoteLinkSnapshot(val rect: Rect) : GeometrySnapshot
