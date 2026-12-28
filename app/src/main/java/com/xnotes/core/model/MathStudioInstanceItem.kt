package com.xnotes.core.model

import com.xnotes.core.geometry.Affine
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.pal.FontFace
import com.xnotes.core.pal.FontSpec
import com.xnotes.core.pal.HAlign
import com.xnotes.core.pal.Renderer
import com.xnotes.core.pal.TextFlags
import kotlin.math.roundToInt

/**
 * A floating Math Studio instance pinned on the page.
 *
 * Rendered as a small rounded icon (like a collapsed sticky) with a calculator glyph,
 * colored with [color] and labeled with [name]. Tapping it opens Math Studio with
 * the workspace stored in [studioJson] — every calculation, plot and data series for
 * that instance. The JSON is the same opaque blob that [Document.mathStudioJson] used
 * to store for the single global studio, now per-instance so a single note can hold
 * many independent studios.
 *
 * The item is intentionally not resizable — only movable — so it stays a recognizable
 * icon. Its [rect] is always an [ICON_SIZE] square anchored at its top-left.
 */
class MathStudioInstanceItem(
    var rect: Rect,
    var name: String = DEFAULT_NAME,
    var color: Rgba = DEFAULT_COLOR,
    var studioJson: String = "",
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

    /** Unique in-process workspace id: keeps each instance's Python kernel/sandbox separate. */
    val workspaceKey: String = java.util.UUID.randomUUID().toString()

    fun iconRect(): Rect = Rect(rect.x, rect.y, ICON_SIZE, ICON_SIZE)

    override fun bounds(): Rect = iconRect()

    /** Bounded caption area under the badge; wide enough for the fitted, ellipsized label. */
    fun labelRect(): Rect? {
        if (displayLabel() == null) return null
        val b = iconRect()
        return Rect(b.centerX - LABEL_WIDTH / 2.0, b.bottom + LABEL_GAP, LABEL_WIDTH, LABEL_HEIGHT)
    }

    private fun displayLabel(): String? {
        if (name.isBlank()) return null
        val clean = name.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty() || clean == DEFAULT_NAME) return null
        return if (clean.length <= LABEL_MAX_CHARS) clean
        else clean.take(LABEL_MAX_CHARS - 1).trimEnd() + "…"
    }

    /**
     * Fits the caption into [LABEL_WIDTH] by gently reducing its size, then ellipsizing only
     * when necessary. Shared by the paged/PDF painter and the infinite-canvas outline mesher so
     * both render identical bounds and text.
     */
    fun labelLayout(measure: (String, FontSpec) -> Double): LabelLayout? {
        var text = displayLabel() ?: return null
        val maxWidth = LABEL_WIDTH - LABEL_INSET_X * 2.0
        var point = LABEL_POINT_SIZE
        var font = FontSpec(point, FontFace.SANS, bold = true)
        var width = measure(text, font)
        if (width > maxWidth) {
            point = (point * (maxWidth / width) * 0.99).coerceIn(LABEL_MIN_POINT_SIZE, point)
            font = FontSpec(point, FontFace.SANS, bold = true)
            width = measure(text, font)
        }
        var guard = 0
        while (width > maxWidth && text.length > 1 && guard++ < 64) {
            val keep = if (text.endsWith("…")) (text.length - 2).coerceAtLeast(1) else text.length - 1
            text = text.take(keep).trimEnd() + "…"
            width = measure(text, font)
        }
        return LabelLayout(text, font)
    }

    override fun paintBounds(): Rect {
        val b = bounds().outset(4.0)
        val l = labelRect() ?: return b
        return b.union(l.outset(1.0))
    }

    override fun paint(r: Renderer) {
        val b = iconRect()
        val body = bodyRect(b)
        val outline = bodyOutline(b)
        // Quiet offset shadow keeps the badge lifted without a heavy drop-shadow look.
        r.fillPolygon(
            roundedOutline(Rect(body.x, body.y + ICON_SHADOW_DY, body.w, body.h), bodyRadius(), 6),
            Rgba(0, 0, 0, ICON_SHADOW_ALPHA),
        )
        r.fillPolygon(outline, paperColor())
        r.strokePolygon(outline, com.xnotes.core.pal.Pen(borderColor(), ICON_EDGE_WIDTH, cosmetic = false))
        // One hairline inset rim gives the rounded badge a crisp, even edge at every zoom.
        r.strokePolygon(
            roundedOutline(Rect(body.x + 1.0, body.y + 1.0, body.w - 2.0, body.h - 2.0), (bodyRadius() - 1.0).coerceAtLeast(1.0), 5),
            com.xnotes.core.pal.Pen(Rgba(255, 255, 255, ICON_RIM_ALPHA), 0.8, cosmetic = false),
        )

        // Symmetric calculator glyph: a rounded display bar over an evenly spaced 3×3 keypad.
        val fg = textColor()
        r.fillPolygon(
            roundedOutline(displayRect(b), DISPLAY_RADIUS, 4),
            fg.withAlpha(DISPLAY_ALPHA),
        )
        for (key in keyRects(b)) {
            r.fillPolygon(
                roundedOutline(key, KEY_RADIUS, 3),
                fg.withAlpha(KEY_ALPHA),
            )
        }

        // A readable caption pill under the badge: bold type on an opaque plate matching the
        // badge, with a border and quiet shadow so it stays legible on any paper or canvas.
        val layout = labelLayout { text, font -> r.textWidth(text, font) }
        val lb = labelRect()
        if (layout != null && lb != null) {
            r.fillPolygon(
                roundedOutline(Rect(lb.x, lb.y + LABEL_SHADOW_DY, lb.w, lb.h), LABEL_RADIUS, 8),
                labelShadowColor(),
            )
            val plate = labelOutline(lb)
            r.fillPolygon(plate, labelPlateColor())
            r.strokePolygon(
                plate,
                com.xnotes.core.pal.Pen(labelBorderColor(), LABEL_BORDER_WIDTH, cosmetic = false),
            )
            val lineHeight = r.textHeight(layout.text, layout.font, lb.w, LABEL_FLAGS).coerceAtLeast(1.0)
            val textTop = MathStudioInstanceItem.labelTextTop(lb, lineHeight)
            r.drawText(
                layout.text,
                Rect(lb.x, textTop, lb.w, minOf(lineHeight, lb.h)),
                layout.font,
                labelColor(),
                LABEL_FLAGS,
            )
        }
    }

    /** High-contrast caption ink that pairs with the badge's opaque pill plate. */
    fun labelColor(): Rgba = textColor().withAlpha(LABEL_INK_ALPHA)
    fun labelPlateColor(): Rgba = paperColor()
    fun labelBorderColor(): Rgba = borderColor()
    fun labelShadowColor(): Rgba = Rgba(0, 0, 0, LABEL_SHADOW_ALPHA)

    fun paperColor(): Rgba = color.withAlpha(255)
    fun edgeColor(): Rgba = borderColor()
    fun borderColor(): Rgba = shade(color, 0.18)
    fun foldColor(): Rgba = shade(color, 0.18)
    fun textColor(): Rgba = if (color.luminance() > 0.50) INK_ON_LIGHT else INK_ON_DARK

    private fun shade(c: Rgba, toBlack: Double): Rgba {
        val f = toBlack.coerceIn(0.0, 1.0)
        return Rgba(
            (c.r * (1.0 - f)).roundToInt().coerceIn(0, 255),
            (c.g * (1.0 - f)).roundToInt().coerceIn(0, 255),
            (c.b * (1.0 - f)).roundToInt().coerceIn(0, 255),
            255,
        )
    }

    override fun translate(dx: Double, dy: Double) {
        rect = rect.translate(dx, dy)
    }

    override fun contains(p: Pt): Boolean = bounds().contains(p)

    override fun centroid(): Pt = bounds().center

    override fun intersectsCircle(cx: Double, cy: Double, radius: Double): Boolean =
        bounds().distanceTo(Pt(cx, cy)) <= radius

    override fun snapshotGeometry(): GeometrySnapshot = InstanceSnapshot(rect, name, color, studioJson)

    override fun restoreGeometry(snap: GeometrySnapshot) {
        if (snap !is InstanceSnapshot) return
        rect = snap.rect
        name = snap.name
        color = snap.color
        studioJson = snap.studioJson
    }

    override fun applyTransform(t: Affine) {
        val old = rect
        val corners = listOf(
            t.apply(Pt(old.left, old.top)), t.apply(Pt(old.right, old.top)),
            t.apply(Pt(old.right, old.bottom)), t.apply(Pt(old.left, old.bottom)),
        )
        rect = Rect.bounding(corners)
        // Keep it an icon square after any transform
        val size = ICON_SIZE
        rect = Rect(rect.center.x - size / 2.0, rect.center.y - size / 2.0, size, size)
    }

    companion object {
        const val KIND = "math_instance"

        val DEFAULT_COLOR = Rgba(66, 133, 244, 255) // Polars blue
        const val DEFAULT_NAME = "Math Studio"

        val PALETTE = listOf(
            Rgba(66, 133, 244, 255), // blue
            Rgba(52, 168, 83, 255),  // green
            Rgba(234, 67, 53, 255),  // red
            Rgba(251, 188, 4, 255),  // yellow
            Rgba(154, 66, 245, 255), // purple
            Rgba(255, 109, 0, 255),  // orange
        )

        const val ICON_SIZE = 48.0
        const val ICON_RADIUS = 12.0
        const val ICON_FOLD = 9.0 // retained for old snapshots/tests; the new badge is symmetric
        const val ICON_EDGE_WIDTH = 1.25
        const val ICON_INSET = 2.0
        const val ICON_SHADOW_DY = 1.0
        const val ICON_SHADOW_ALPHA = 26
        const val ICON_RIM_ALPHA = 34
        const val GLYPH_WIDTH = 20.0
        const val DISPLAY_HEIGHT = 5.0
        const val DISPLAY_RADIUS = 2.5
        const val DISPLAY_GAP = 4.0
        const val KEY_SIZE = 4.0
        const val KEY_GAP_X = 4.0
        const val KEY_GAP_Y = 3.0
        const val KEY_RADIUS = 1.3
        const val DISPLAY_ALPHA = 255
        const val KEY_ALPHA = 205

        const val LABEL_POINT_SIZE = 10.0
        const val LABEL_MIN_POINT_SIZE = 8.0
        const val LABEL_WIDTH = 184.0
        const val LABEL_HEIGHT = 26.0
        const val LABEL_GAP = 5.0
        const val LABEL_INSET_X = 8.0
        const val LABEL_MAX_CHARS = 26
        const val LABEL_RADIUS = 8.0
        const val LABEL_BORDER_WIDTH = 1.0
        const val LABEL_SHADOW_DY = 1.0
        const val LABEL_SHADOW_ALPHA = 42
        const val LABEL_INK_ALPHA = 255
        val LABEL_FLAGS = TextFlags(wordWrap = false, alignLeft = false, alignTop = true, hAlign = HAlign.CENTER)
        val COLOR_NAMES = listOf("blue", "green", "red", "yellow", "purple", "orange")

        val INK_ON_LIGHT = Rgba(35, 35, 35, 255)
        val INK_ON_DARK = Rgba(245, 245, 245, 255)

        fun colorIndex(color: Rgba): Int {
            val opaque = color.withAlpha(255)
            return PALETTE.indexOfFirst { it.withAlpha(255) == opaque }.takeIf { it >= 0 } ?: 0
        }

        fun labelColorName(index: Int): String = COLOR_NAMES[index.coerceIn(COLOR_NAMES.indices)]

        fun boxAt(center: Pt, name: String = DEFAULT_NAME, color: Rgba = DEFAULT_COLOR, json: String = ""): Rect =
            Rect(center.x - ICON_SIZE / 2.0, center.y - ICON_SIZE / 2.0, ICON_SIZE, ICON_SIZE)

        /** The rounded-square badge inside the 48 px item box (2 px even margin on every side). */
        fun bodyRect(b: Rect): Rect = Rect(
            b.x + ICON_INSET,
            b.y + ICON_INSET,
            (b.w - ICON_INSET * 2.0).coerceAtLeast(1.0),
            (b.h - ICON_INSET * 2.0).coerceAtLeast(1.0),
        )

        fun bodyRadius(): Double = ICON_RADIUS.coerceAtMost((ICON_SIZE - ICON_INSET * 2.0) / 2.0)

        fun iconOutline(b: Rect): List<Pt> = bodyOutline(b)

        fun bodyOutline(b: Rect): List<Pt> = roundedOutline(bodyRect(b), bodyRadius(), 6)

        /** Rounded caption plate outline, shared by paged/PDF paint and infinite-canvas meshing. */
        fun labelOutline(b: Rect): List<Pt> = roundedOutline(b, LABEL_RADIUS, 8)

        /** Top edge of the single caption line centred vertically inside [labelBox]. */
        fun labelTextTop(labelBox: Rect, lineHeight: Double): Double =
            labelBox.top + ((labelBox.h - lineHeight) / 2.0).coerceAtLeast(0.0)

        fun displayRect(b: Rect): Rect {
            val body = bodyRect(b)
            val gridHeight = KEY_SIZE * 3.0 + KEY_GAP_Y * 2.0
            val totalHeight = DISPLAY_HEIGHT + DISPLAY_GAP + gridHeight
            val top = body.center.y - totalHeight / 2.0
            return Rect(body.center.x - GLYPH_WIDTH / 2.0, top, GLYPH_WIDTH, DISPLAY_HEIGHT)
        }

        fun keyRects(b: Rect): List<Rect> {
            val disp = displayRect(b)
            val left = disp.left
            val top = disp.bottom + DISPLAY_GAP
            val out = ArrayList<Rect>(9)
            for (row in 0 until 3) {
                for (col in 0 until 3) {
                    val x = left + col * (KEY_SIZE + KEY_GAP_X)
                    val y = top + row * (KEY_SIZE + KEY_GAP_Y)
                    out.add(Rect(x, y, KEY_SIZE, KEY_SIZE))
                }
            }
            return out
        }

        /** A closed rounded rectangle with [segments] samples per corner, clockwise from top-left. */
        fun roundedOutline(b: Rect, radius: Double, segments: Int = 6): List<Pt> {
            val r = radius.coerceIn(0.0, minOf(b.w, b.h) / 2.0)
            if (r <= 0.01) {
                return listOf(Pt(b.left, b.top), Pt(b.right, b.top), Pt(b.right, b.bottom), Pt(b.left, b.bottom))
            }
            val seg = segments.coerceAtLeast(2)
            val out = ArrayList<Pt>(4 * seg + 4)
            out.add(Pt(b.left + r, b.top))
            out.add(Pt(b.right - r, b.top))
            fun arc(cx: Double, cy: Double, from: Double, to: Double, skipFirst: Boolean, skipLast: Boolean = false) {
                val first = if (skipFirst) 1 else 0
                val last = if (skipLast) seg - 1 else seg
                for (i in first..last) {
                    val a = from + (to - from) * i / seg
                    out.add(Pt(cx + r * kotlin.math.cos(a), cy + r * kotlin.math.sin(a)))
                }
            }
            // Top-right, bottom-right, bottom-left then top-left; straight edges bridge arcs.
            arc(b.right - r, b.top + r, -Math.PI / 2.0, 0.0, skipFirst = true)
            arc(b.right - r, b.bottom - r, 0.0, Math.PI / 2.0, skipFirst = false)
            arc(b.left + r, b.bottom - r, Math.PI / 2.0, Math.PI, skipFirst = false)
            arc(b.left + r, b.top + r, Math.PI, 3.0 * Math.PI / 2.0, skipFirst = false, skipLast = true)
            return out
        }
    }
}

data class LabelLayout(
    val text: String,
    val font: FontSpec,
)

private data class InstanceSnapshot(
    val rect: Rect,
    val name: String,
    val color: Rgba,
    val studioJson: String,
) : GeometrySnapshot
