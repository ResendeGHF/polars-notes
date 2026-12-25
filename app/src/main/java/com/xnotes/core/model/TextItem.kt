package com.xnotes.core.model

import com.xnotes.core.geometry.Affine
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.pal.FontFace
import com.xnotes.core.pal.FontSpec
import com.xnotes.core.pal.HAlign
import com.xnotes.core.pal.MathBox
import com.xnotes.core.pal.MathTypesetter
import com.xnotes.core.pal.Pen
import com.xnotes.core.pal.Renderer
import com.xnotes.core.pal.TextFlags
import com.xnotes.core.pal.TextMeasurer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A text box's own frame: what is painted behind and around its text. All off by default. */
data class BoxStyle(
    val fill: Rgba? = null,
    val border: Rgba? = null,
    val borderWidth: Double = 0.0,
    val corner: Double = 0.0,
) {
    /** Whether the frame draws an outline of its own. */
    val outlined: Boolean get() = border != null && borderWidth > 0.0

    /** Whether there is anything to see of the frame at all. */
    val visible: Boolean get() = fill != null || outlined

    companion object {
        val NONE = BoxStyle()
        const val MAX_BORDER = 12.0
        const val MAX_CORNER = 48.0
    }
}

/** What a new text box starts as: the Text box tool's defaults. A null [color] follows the theme. */
data class BoxDefaults(
    val face: FontFace = FontFace.SANS,
    val sizePt: Double = com.xnotes.core.text.TextFlow.DEFAULT_SIZE_PT,
    val color: Rgba? = null,
    val box: BoxStyle = BoxStyle.NONE,
)

/**
 * A wrapped plain-text box (spec 02 §5.3). [width] is the wrap width; the box
 * grows to fit its text, so [height] is a *reserved minimum* — the rendered box
 * is `max(height, content height)` tall and never clips. A box created by a tap
 * has `height == 0` (pure auto-height, as before); one dragged out reserves the
 * dragged height. The [measurer] lays out text identically for bounds and paint.
 */
class TextItem(
    var pos: Pt,
    var width: Double = DEFAULT_WIDTH,
    var height: Double = 0.0,
    var text: String = "",
    var rgba: Rgba = DEFAULT_COLOR,
    var pointSize: Double = DEFAULT_POINT_SIZE,
    var face: FontFace = DEFAULT_FACE,
    private val measurer: TextMeasurer,
    var bold: Boolean = false,
    var italic: Boolean = false,
    var underline: Boolean = false,
    var strike: Boolean = false,
    var align: HAlign = HAlign.LEFT,
    /** [text] is LaTeX, drawn as a formula (Convert to math makes these). */
    var math: Boolean = false,
) : CanvasItem, Resizable {

    override val kind = KIND
    override val mirrorable = false
    override val resizable = true
    /** Hidden only while the native Android text editing overlay is active. */
    var canvasEditingHidden = false
    override var locked = false
    override var link: String? = null
    override var group: Int? = null
    override var omittedBy: Int = 0
    override var sync: SyncMark? = null
    /** Stable sync id, persisted; assigned at creation, derived on read for legacy items. */
    var uid: String = ""

    /** The box's own frame: fill, border, corner radius. Off by default. */
    var box: BoxStyle = BoxStyle.NONE

    val font get() = FontSpec(pointSize, face, bold, italic)

    /** Layout flags carrying this box's decorations and alignment. */
    private fun flags(): TextFlags =
        TextFlags(wordWrap = true, alignLeft = true, alignTop = true, underline = underline, strike = strike, hAlign = align)

    /** A frame can query bounds many times (selection, hit testing, drawing and dirty regions).
     * Reflow only when the wrap width or text styling actually changes. The immutable entry is
     * safe to share with thumbnail rendering on a worker thread. */
    private data class MeasuredHeight(
        val text: String,
        val width: Double,
        val font: FontSpec,
        val flags: TextFlags,
        val height: Double,
    )
    @Volatile private var measuredHeight: MeasuredHeight? = null

    /** Drop the cached text measurement so a theme or font change reflows the box. */
    fun reflow() { measuredHeight = null }

    /** Height the current text needs at the current width (empty ⇒ one line). */
    fun contentHeight(): Double {
        val currentText = text
        val currentWidth = width
        val currentFont = font
        val currentFlags = flags()
        measuredHeight?.let {
            if (it.text == currentText && it.width == currentWidth && it.font == currentFont && it.flags == currentFlags)
                return it.height
        }
        val height = measurer.measure(currentText.ifEmpty { " " }, currentFont, currentWidth, currentFlags).h
        measuredHeight = MeasuredHeight(currentText, currentWidth, currentFont, currentFlags, height)
        return height
    }

    /** The formula's size, or null when this is not maths or the LaTeX cannot be set (then it shows as text). */
    fun mathBox(): MathBox? = if (math && text.isNotEmpty()) mathTypesetter?.measure(text, pointSize, display = true) else null

    /** Outlines for the GL canvas. Paged notes continue to use native text drawing. */
    fun glyphContours() = measurer.outline(text, font, width, flags())

    override fun bounds(): Rect {
        mathBox()?.let { return Rect(pos.x, pos.y, it.width, it.height) }
        return Rect(pos.x, pos.y, width, maxOf(height, contentHeight()))
    }

    override fun paintBounds(): Rect = if (box.outlined) bounds().outset(box.borderWidth / 2.0) else bounds()

    override fun paint(r: Renderer) {
        mathBox()?.let {
            r.drawMath(text, pos.x, pos.y + it.ascent, pointSize, rgba, display = true)
            return
        }
        paintFrame(r)
        if (text.isEmpty()) return
        r.drawText(text, bounds(), font, rgba, flags())
    }

    /** Paint the frame behind and around the text: a fill, an outline, and rounded corners when set. */
    private fun paintFrame(r: Renderer) {
        val s = box
        if (!s.visible) return
        val b = bounds()
        val corner = s.corner.coerceIn(0.0, minOf(b.w, b.h) / 2.0)
        if (corner <= 0.0) {
            s.fill?.let { r.fillRect(b, it) }
            if (s.outlined) r.strokeRect(b, Pen(s.border!!, s.borderWidth, cosmetic = false))
            return
        }
        val ring = roundedRect(b, corner)
        s.fill?.let { r.fillPolygon(ring, it) }
        if (s.outlined) r.strokePolygon(ring, Pen(s.border!!, s.borderWidth, cosmetic = false))
    }

    override fun translate(dx: Double, dy: Double) {
        pos = Pt(pos.x + dx, pos.y + dy)
    }

    override fun contains(p: Pt): Boolean = bounds().contains(p)

    override fun centroid(): Pt = bounds().center

    override fun intersectsCircle(cx: Double, cy: Double, radius: Double): Boolean =
        bounds().distanceTo(Pt(cx, cy)) <= radius

    override fun geometry(): GeoHandle = TextHandle(pos, width, height)

    override fun setGeometry(handle: GeoHandle) {
        if (handle is TextHandle) {
            pos = handle.pos
            width = handle.width
            height = handle.height
        }
    }

    override fun snapshotGeometry(): GeometrySnapshot = TextSnapshot(pos, width, height, pointSize)

    override fun restoreGeometry(snap: GeometrySnapshot) {
        if (snap !is TextSnapshot) return
        pos = snap.pos
        width = snap.width
        height = snap.height
        pointSize = snap.pointSize
    }

    /** Corner scaling changes font size and wrap width together. Keep auto-height automatic:
     *  materializing it into a reserved height prevents a scaled-down box from shrinking.
     *  Vertical edge resizing alone creates an explicit reserved height. */
    override fun applyTransform(t: Affine) {
        val originalContentHeight = if (!t.isUniformScale && t.scaleY != 1.0) contentHeight() else 0.0
        pos = t.apply(pos)
        width *= t.scaleX
        if (t.isUniformScale) {
            pointSize *= t.scaleX
            if (height > 0.0) height *= t.scaleY
        } else if (t.scaleY != 1.0) {
            height = maxOf(height, originalContentHeight) * t.scaleY
        }
    }

    companion object {
        const val KIND = "text"

        /** Sets formula boxes; installed by the app once the LaTeX renderer exists. */
        var mathTypesetter: MathTypesetter? = null
        const val DEFAULT_WIDTH = 300.0
        const val DEFAULT_POINT_SIZE = 13.0
        val DEFAULT_FACE = FontFace.MONO
        val DEFAULT_COLOR = Rgba(236, 236, 236, 255)
        private const val CORNER_STEPS = 6

        /** [b] with its corners rounded to [radius], as a closed ring. */
        internal fun roundedRect(b: Rect, radius: Double): List<Pt> {
            val out = ArrayList<Pt>(4 * (CORNER_STEPS + 1))
            fun arc(cx: Double, cy: Double, from: Double) {
                for (k in 0..CORNER_STEPS) {
                    val a = from + (PI / 2.0) * k / CORNER_STEPS
                    out += Pt(cx + radius * cos(a), cy + radius * sin(a))
                }
            }
            arc(b.right - radius, b.top + radius, -PI / 2.0)
            arc(b.right - radius, b.bottom - radius, 0.0)
            arc(b.left + radius, b.bottom - radius, PI / 2.0)
            arc(b.left + radius, b.top + radius, PI)
            return out
        }
    }
}

/** A snapshot of a text box's restylable properties (colour, size, face, decorations) for undo. */
data class TextStyle(
    val rgba: Rgba,
    val pointSize: Double,
    val face: FontFace,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val align: HAlign = HAlign.LEFT,
) {
    fun applyTo(t: TextItem) {
        t.rgba = rgba
        t.pointSize = pointSize
        t.face = face
        t.bold = bold
        t.italic = italic
        t.underline = underline
        t.strike = strike
        t.align = align
    }

    companion object {
        fun of(t: TextItem) = TextStyle(t.rgba, t.pointSize, t.face, t.bold, t.italic, t.underline, t.strike, t.align)
    }
}

/** Snapshot of a text box's transformable geometry (position, wrap width, reserved height, size). */
private data class TextSnapshot(
    val pos: Pt,
    val width: Double,
    val height: Double,
    val pointSize: Double,
) : GeometrySnapshot
