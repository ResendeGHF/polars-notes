package com.xnotes.core.model

import com.xnotes.core.geometry.Affine
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.links.LinkTarget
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
 * The button is layered: a thin coloured margin, a larger background, then a lighter inner
 * button carrying a small link icon, a single-line label with optional page summary, and a
 * subtle open chevron. Its corner shape follows the app's corner preference. Text never wraps
 * to a second line: it scales to fit vertically and truncates with an ellipsis when narrow.
 */
class NoteLinkItem(
    var rect: Rect,
    var displayName: String = "",
    var targetUri: String = "",
    var targetName: String = "",
    pages: List<Int> = emptyList(),
    var color: Rgba = DEFAULT_COLOR,
    var targetPoint: LinkTarget.Point? = null,
    /** Stable unique id of the linked file; authoritative across renames and same-name replacements. */
    var targetId: String = "",
    /**
     * For an infinite-canvas self link: the target coordinate in canvas content space. Paged notes
     * use [targetPoint] (page + page-space point) instead.
     */
    var targetCanvasPoint: Pt? = null,
) : CanvasItem, Resizable {

    override val kind = KIND
    override var layer: Int = 0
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
    val isSelf: Boolean get() = targetUri.isBlank() && targetId.isBlank()

    init {
        // A spot target always carries its page too, so export/graph page lists stay complete.
        targetPoint?.let { p -> if (p.page >= 0 && p.page !in pages) this.pages = (pages + p.page).distinct().sorted() }
    }

    /** The exact spot inside this note, when one was picked; null for a plain page link. */
    fun targetSpot(): LinkTarget.Point? = targetPoint?.takeIf {
        isSelf && it.page >= 0 && it.x.isFinite() && it.y.isFinite()
    }

    /** The exact coordinate inside this infinite canvas, when one was picked; null otherwise. */
    fun targetCanvasSpot(): Pt? = targetCanvasPoint?.takeIf {
        isSelf && it.x.isFinite() && it.y.isFinite()
    }

    /** First linked page, or null when no pages are set. */
    val firstPage: Int? get() = pages.firstOrNull() ?: targetSpot()?.page

    /** The label painted on the button: the custom name, else the file name, else a fallback. */
    fun label(): String = displayName.ifBlank { targetName.ifBlank { "Note link" } }

    /** Human 1-based "p. 5" / "pp. 5-7" summary of [pages], or "" when empty. */
    fun pagesLabel(): String =
        if (targetCanvasSpot() != null) ""
        else formatPages(pages.ifEmpty { targetSpot()?.let { listOf(it.page) } ?: emptyList() })

    /** Coloured outer margin between the item box and the larger background. */
    fun frameMargin(): Double =
        (minOf(rect.w, rect.h) * FRAME_FRACTION).coerceIn(MIN_FRAME_MARGIN, MAX_FRAME_MARGIN)

    /** Gap between the larger background and the inner button. */
    fun innerGap(): Double =
        (minOf(rect.w, rect.h) * INNER_GAP_FRACTION).coerceIn(MIN_INNER_GAP, MAX_INNER_GAP)

    /** The larger outer background, inset by [frameMargin]. */
    fun outerBackgroundRect(): Rect = insetRect(rect, frameMargin())

    /** The lighter inner button that holds the icon, text and chevron. */
    fun innerButtonRect(): Rect = insetRect(rect, frameMargin() + innerGap())

    /** Inner horizontal/vertical padding. */
    fun innerPadding(): Double {
        val inner = innerButtonRect()
        return min(PAD, minOf(inner.w, inner.h) * PAD_FRACTION).coerceAtLeast(0.0)
    }

    /** Minimalist link-icon box at the inner button's leading edge. */
    fun iconRect(): Rect {
        val inner = innerButtonRect()
        val pad = innerPadding()
        val size = (inner.h * 0.50).coerceIn(12.0, 28.0)
        return Rect(inner.left + pad, inner.centerY - size / 2.0, size, size)
    }

    /** Subtle open-chevron box at the trailing edge, or null on very narrow buttons. */
    fun chevronRect(): Rect? {
        val inner = innerButtonRect()
        if (inner.w < 96.0) return null
        val pad = innerPadding()
        val w = (inner.h * 0.16).coerceIn(7.0, 10.0)
        val h = (inner.h * 0.28).coerceIn(12.0, 18.0)
        return Rect(inner.right - pad - w, inner.centerY - h / 2.0, w, h)
    }

    /** Area available to the label and page summary, between the icon and chevron. */
    fun textAreaRect(): Rect {
        val inner = innerButtonRect()
        val pad = innerPadding()
        val icon = iconRect()
        val gap = (icon.w * 0.36).coerceIn(4.0, 9.0)
        val left = icon.right + gap
        val chevron = chevronRect()
        val right = (chevron?.left ?: inner.right - pad) - if (chevron != null) gap.coerceAtMost(5.0) else 0.0
        return Rect(
            left,
            inner.top + pad,
            (right - left).coerceAtLeast(1.0),
            (inner.h - pad * 2.0).coerceAtLeast(1.0),
        )
    }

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
        // Inner button: a lighter shade of the same background, carrying the content.
        r.fillPolygon(
            roundedOutline(inner, (radius - margin - gap).coerceAtLeast(0.0)),
            look.innerBackground.withAlpha(255),
            FillRule.NONZERO,
        )
        paintIcon(r, iconRect(), look)
        chevronRect()?.let { paintChevron(r, it, look) }
        val layout = layoutText { text, font, width, flags -> r.textHeight(text, font, width, flags) } ?: return
        if (layout.blocks.isEmpty()) return
        val area = textAreaRect()
        // The layout keeps every run on one line; the clip is a final guard against any backend's
        // glyph overhang painting outside the content area.
        r.save()
        r.clipRect(area)
        for (block in layout.blocks) {
            val ink = if (block.secondary) look.secondaryText else look.text
            r.drawText(block.text, block.box, block.font, ink, layout.flags)
        }
        r.restore()
    }

    /** Two interlocked chain-link capsule outlines for the link icon box, shared with the canvas mesher. */
    fun linkIconRuns(box: Rect = iconRect()): List<List<Pt>> {
        if (box.w <= 0.0 || box.h <= 0.0) return emptyList()
        val s = minOf(box.w, box.h)
        val cx = box.centerX
        val cy = box.centerY
        val radius = s * 0.135
        val half = s * 0.105
        val offset = s * 0.155
        val ax = 0.70710678
        val ay = -0.70710678
        val c1 = Pt(cx - ax * offset, cy - ay * offset)
        val c2 = Pt(cx + ax * offset, cy + ay * offset)
        return listOf(capsuleOutline(c1, half, radius, -PI / 4.0), capsuleOutline(c2, half, radius, -PI / 4.0))
    }

    /** A small tinted square with two interlocked chain-link outlines. */
    private fun paintIcon(r: Renderer, box: Rect, look: NoteLinkLook) {
        if (box.w <= 0.0 || box.h <= 0.0) return
        r.fillPolygon(
            roundedOutline(box, box.w * 0.30),
            color.withAlpha(46),
            FillRule.NONZERO,
        )
        val s = minOf(box.w, box.h)
        val pen = Pen(look.text.withAlpha(225), width = (s * 0.075).coerceIn(1.15, 1.9), cosmetic = false)
        for (run in linkIconRuns(box)) r.strokePolyline(run, pen)
    }

    private fun capsuleOutline(center: Pt, half: Double, radius: Double, angle: Double): List<Pt> {
        val ax = cos(angle)
        val ay = sin(angle)
        val e2 = Pt(center.x + ax * half, center.y + ay * half)
        val e1 = Pt(center.x - ax * half, center.y - ay * half)
        val out = ArrayList<Pt>(2 * (CAPSULE_STEPS + 1) + 1)
        for (i in 0..CAPSULE_STEPS) {
            val a = angle + PI / 2.0 - PI * i / CAPSULE_STEPS
            out.add(Pt(e2.x + radius * cos(a), e2.y + radius * sin(a)))
        }
        for (i in 0..CAPSULE_STEPS) {
            val a = angle - PI / 2.0 - PI * i / CAPSULE_STEPS
            out.add(Pt(e1.x + radius * cos(a), e1.y + radius * sin(a)))
        }
        out.add(out.first())
        return out
    }

    private fun paintChevron(r: Renderer, box: Rect, look: NoteLinkLook) {
        val cy = box.centerY
        val x0 = box.left + box.w * 0.12
        val x1 = box.right - box.w * 0.12
        val half = box.h * 0.34
        r.strokePolyline(
            listOf(Pt(x0, cy - half), Pt(x1, cy), Pt(x0, cy + half)),
            Pen(look.secondaryText.withAlpha(185), width = (box.w * 0.16).coerceIn(1.15, 1.75), cosmetic = false),
        )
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
     * Lay out [label] and the page summary in [textAreaRect] as a left-aligned, vertically centred
     * stack. Each run stays on one line: it scales down to fit vertically and truncates with an
     * ellipsis if it is still too wide, never wrapping to two lines. [measure] supplies wrapped
     * text height using the same font/wrap contract as the target renderer.
     */
    fun layoutText(measure: (String, FontSpec, Double, TextFlags) -> Double): NoteLinkTextLayout? {
        val area = textAreaRect()
        val availW = area.w
        val availH = area.h
        if (availW <= 0.0 || availH <= 0.0) return null
        val labelText = label().replace('\n', ' ').trim()
        val pagesText = pagesLabel().replace('\n', ' ').trim()
        val flags = TextFlags(wordWrap = false, alignLeft = true, alignTop = true, hAlign = HAlign.LEFT)
        fun gapAt(scale: Double): Double = if (pagesText.isEmpty()) 0.0 else max(1.0, BASE_GAP_PX * scale)
        fun fonts(scale: Double): Pair<FontSpec, FontSpec?> = FontSpec(MAX_LABEL_PT * scale, FontFace.SANS, bold = true) to
            if (pagesText.isEmpty()) null else FontSpec(MAX_PAGES_PT * scale, FontFace.SANS, bold = false)
        fun heightAt(scale: Double): Double {
            val (labelFont, pagesFont) = fonts(scale)
            val lh = measure(labelText, labelFont, SINGLE_LINE_WIDTH, flags)
            if (pagesFont == null) return lh
            return lh + gapAt(scale) + measure(pagesText, pagesFont, SINGLE_LINE_WIDTH, flags)
        }
        val scale = if (heightAt(1.0) <= availH + 0.01) {
            1.0
        } else {
            var lo = MIN_FIT_SCALE
            var hi = 1.0
            repeat(12) {
                val mid = (lo + hi) / 2.0
                if (heightAt(mid) <= availH) lo = mid else hi = mid
            }
            var fit = lo
            var guard = 0
            while (fit > 1e-4 && heightAt(fit) > availH + 0.01 && guard < 8) {
                fit *= (availH / heightAt(fit)).coerceIn(0.05, 0.95)
                guard++
            }
            fit.coerceAtLeast(MIN_FIT_SCALE)
        }
        val (labelFont, pagesFont) = fonts(scale)
        val shownLabel = fitSingleLine(labelText, labelFont, availW, flags, measure)
        val shownPages = pagesFont?.let { fitSingleLine(pagesText, it, availW, flags, measure) }.orEmpty()
        val labelH = measure(shownLabel.ifEmpty { labelText }, labelFont, availW, flags).coerceAtLeast(0.0)
        val pagesH = pagesFont?.let { measure(shownPages.ifEmpty { pagesText }, it, availW, flags).coerceAtLeast(0.0) } ?: 0.0
        val gap = gapAt(scale)
        val total = labelH + gap + pagesH
        val top = area.y + max(0.0, (availH - total) / 2.0)
        val blocks = ArrayList<NoteLinkTextBlock>(if (pagesFont == null) 1 else 2)
        blocks += NoteLinkTextBlock(
            shownLabel.ifEmpty { labelText }, labelFont,
            Rect(area.x, top, availW, max(1.0, labelH)),
        )
        if (pagesFont != null) {
            blocks += NoteLinkTextBlock(
                shownPages.ifEmpty { pagesText }, pagesFont,
                Rect(area.x, top + labelH + gap, availW, max(1.0, pagesH)),
                secondary = true,
            )
        }
        return NoteLinkTextLayout(blocks, innerPadding(), flags)
    }

    /** Keep [text] on one line, adding an ellipsis only when it cannot fit [availW]. */
    private fun fitSingleLine(
        text: String,
        font: FontSpec,
        availW: Double,
        flags: TextFlags,
        measure: (String, FontSpec, Double, TextFlags) -> Double,
    ): String {
        if (text.isEmpty()) return ""
        val lineH = measure(text, font, SINGLE_LINE_WIDTH, flags)
        if (measure(text, font, availW, flags) <= lineH + 0.01) return text
        var lo = 1
        var hi = text.length
        var best = 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val candidate = truncate(text, mid)
            if (measure(candidate, font, availW, flags) <= lineH + 0.01) {
                best = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return truncate(text, best)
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

        const val DEFAULT_WIDTH = 240.0
        const val DEFAULT_HEIGHT = 68.0
        const val MIN_WIDTH = 60.0
        const val MIN_HEIGHT = 32.0

        /** Largest point sizes of the main label and the secondary page summary; both shrink together to fit. */
        const val MAX_LABEL_PT = 14.0
        const val MAX_PAGES_PT = 9.5
        const val MIN_FIT_SCALE = 0.05
        const val PAD_FRACTION = 0.08
        const val BASE_GAP_PX = 3.0
        const val SECONDARY_ALPHA = 0.82f

        /** Thin coloured outer margin and hairline gap between the outer background and inner button. */
        const val FRAME_FRACTION = 0.025
        const val INNER_GAP_FRACTION = 0.020
        const val MIN_FRAME_MARGIN = 1.25
        const val MAX_FRAME_MARGIN = 2.25
        const val MIN_INNER_GAP = 0.75
        const val MAX_INNER_GAP = 1.75

        private const val SINGLE_LINE_WIDTH = 1_000_000.0
        private const val CAPSULE_STEPS = 6

        /** Legacy single-line layout constants kept for API compatibility; paint uses [layoutText]. */
        const val WIDTH_EMS = 9.0
        const val HEIGHT_EMS = 2.5
        const val MIN_TEXT_SIZE = 8.0
        const val MAX_TEXT_SIZE = 24.0
        const val LINE_HEIGHT = 1.25
        const val CHAR_WIDTH = 0.64
        const val PAD = 4.5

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
