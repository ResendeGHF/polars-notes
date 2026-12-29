package com.xnotes.paint

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** How strongly a reference guide stroke is drawn. */
enum class RefWeight { THIN, STRONG, ACCENT }

data class RefLine(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val weight: RefWeight = RefWeight.THIN)
data class RefCircle(val cx: Float, val cy: Float, val r: Float, val weight: RefWeight = RefWeight.THIN)
data class RefDot(val cx: Float, val cy: Float, val r: Float, val weight: RefWeight = RefWeight.THIN)
data class RefPolyline(val points: List<Float>, val closed: Boolean = false, val weight: RefWeight = RefWeight.THIN)

/** Resolution-independent geometry of one drawing reference, in canvas coordinates. */
data class ReferenceGeometry(
    val lines: List<RefLine> = emptyList(),
    val circles: List<RefCircle> = emptyList(),
    val dots: List<RefDot> = emptyList(),
    val polylines: List<RefPolyline> = emptyList(),
) {
    val isEmpty: Boolean get() = lines.isEmpty() && circles.isEmpty() && dots.isEmpty() && polylines.isEmpty()
}

/**
 * Drawing page presets for the pixel-paint editor. They are pure reference guides: the geometry is
 * drawn only as an on-screen overlay and is never painted into a layer, saved as pixels or written
 * to an export. A painting stores just the preset id in its manifest metadata.
 */
object PaintReferences {
    const val NONE = "none"
    const val GRID = "grid"
    const val DOTS = "dots"
    const val GRAPH = "graph"
    const val TRIANGLES = "triangles"
    const val HEXAGONS = "hexagons"
    const val DIAMOND = "diamond"
    const val ISOMETRIC = "isometric"
    const val ISOMETRIC_DOTS = "isometric_dots"
    const val PERSPECTIVE_1 = "perspective_1"
    const val PERSPECTIVE_2 = "perspective_2"
    const val PERSPECTIVE_3 = "perspective_3"
    const val POLAR = "polar"
    const val GOLDEN_RATIO = "golden_ratio"
    const val GOLDEN_SPIRAL = "golden_spiral"
    const val SEMILOG = "semilog"
    const val LOGLOG = "loglog"
    const val THIRDS = "thirds"

    /** Every preset id in gallery order, starting with the plain-paper [NONE]. */
    val PRESETS: List<String> = listOf(
        NONE, GRID, DOTS, GRAPH, TRIANGLES, HEXAGONS, DIAMOND, ISOMETRIC, ISOMETRIC_DOTS,
        PERSPECTIVE_1, PERSPECTIVE_2, PERSPECTIVE_3, POLAR, GOLDEN_RATIO, GOLDEN_SPIRAL,
        SEMILOG, LOGLOG, THIRDS,
    )

    private val known = PRESETS.toSet()

    fun isKnown(id: String?): Boolean = id != null && id in known

    /** A persisted id made safe for a manifest: `none`, blank or unknown becomes null. */
    fun normalize(id: String?): String? = id?.takeIf { it.isNotEmpty() && it != NONE && it in known }

    /** Whether a painting showing [id] has any guide lines to draw. */
    fun hasOverlay(id: String?): Boolean = normalize(id) != null

    fun geometry(id: String?, width: Float, height: Float): ReferenceGeometry {
        val key = normalize(id) ?: return ReferenceGeometry()
        if (!(width > 0f) || !(height > 0f) || width.isNaN() || height.isNaN()) return ReferenceGeometry()
        val b = Builder(width, height)
        when (key) {
            GRID -> {
                val step = min(width, height) / 14f
                b.family(0f, step)
                b.family(90f, step)
            }
            DOTS -> {
                val step = min(width, height) / 16f
                val cols = ceil(width / step).toInt().coerceAtLeast(1)
                val rows = ceil(height / step).toInt().coerceAtLeast(1)
                val ox = (width - (cols - 1) * step) / 2f
                val oy = (height - (rows - 1) * step) / 2f
                val r = max(1.2f, step * 0.065f)
                for (j in 0 until rows) for (i in 0 until cols) b.dot(ox + i * step, oy + j * step, r)
            }
            GRAPH -> {
                val step = min(width, height) / 40f
                b.family(0f, step)
                b.family(90f, step)
                b.family(0f, step * 5f, RefWeight.STRONG)
                b.family(90f, step * 5f, RefWeight.STRONG)
            }
            TRIANGLES -> {
                val side = min(width, height) / 12f
                val gap = side * SQRT_3 / 2f
                b.family(0f, gap)
                b.family(60f, gap)
                b.family(120f, gap)
            }
            HEXAGONS -> {
                val r = min(width, height) / 16f
                val dx = SQRT_3 * r
                val dy = 1.5f * r
                val pts = ArrayList<Float>(14)
                var row = 0
                var cy = -r
                while (cy <= height + r) {
                    val shift = if (row % 2 == 0) 0f else dx / 2f
                    var cx = -dx + shift
                    while (cx <= width + dx) {
                        if (cx + r >= 0f && cx - r <= width && cy + r >= 0f && cy - r <= height) {
                            pts.clear()
                            for (k in 0 until 6) {
                                val a = Math.toRadians(-90.0 + 60.0 * k)
                                pts += (cx + r * cos(a).toFloat())
                                pts += (cy + r * sin(a).toFloat())
                            }
                            b.poly(pts.toList(), closed = true)
                        }
                        cx += dx
                    }
                    cy += dy
                    row++
                }
            }
            DIAMOND -> {
                val step = min(width, height) / 10f
                b.family(45f, step)
                b.family(-45f, step)
            }
            ISOMETRIC -> {
                val side = min(width, height) / 12f
                val gap = side * SQRT_3 / 2f
                b.family(90f, gap)
                b.family(30f, gap)
                b.family(150f, gap)
            }
            ISOMETRIC_DOTS -> {
                val side = min(width, height) / 15f
                val rowH = side * SQRT_3 / 2f
                val rows = (height / rowH).toInt() + 2
                val cols = (width / side).toInt() + 2
                val r = max(1.2f, side * 0.06f)
                for (j in -1..rows) {
                    val y = j * rowH + (height - (rows - 1) * rowH) / 2f
                    val shift = if ((j and 1) == 0) 0f else side / 2f
                    val startX = (width - (cols - 1) * side) / 2f + shift
                    for (i in -1..cols) {
                        val x = startX + i * side
                        if (x in 0f..width && y in 0f..height) b.dot(x, y, r)
                    }
                }
            }
            PERSPECTIVE_1 -> {
                val hy = height * 0.42f
                val vx = width / 2f
                b.line(0f, hy, width, hy, RefWeight.ACCENT)
                b.dot(vx, hy, max(1.5f, min(width, height) * 0.008f), RefWeight.ACCENT)
                val count = 24
                for (i in 0 until count) {
                    val a = i * (TAU / count)
                    b.line(vx, hy, vx + cos(a).toFloat() * b.reach, hy + sin(a).toFloat() * b.reach, RefWeight.THIN)
                }
            }
            PERSPECTIVE_2 -> {
                val hy = height * 0.42f
                val left = -width * 0.18f
                val right = width * 1.18f
                b.line(0f, hy, width, hy, RefWeight.ACCENT)
                b.fan(left, hy, 22)
                b.fan(right, hy, 22)
                val dotR = max(1.5f, min(width, height) * 0.008f)
                b.dot(left, hy, dotR, RefWeight.ACCENT)
                b.dot(right, hy, dotR, RefWeight.ACCENT)
            }
            PERSPECTIVE_3 -> {
                val hy = height * 0.40f
                val left = -width * 0.18f
                val right = width * 1.18f
                val thirdX = width / 2f
                val thirdY = height * 1.45f
                b.line(0f, hy, width, hy, RefWeight.ACCENT)
                b.fan(left, hy, 18)
                b.fan(right, hy, 18)
                b.fan(thirdX, thirdY, 18)
                val dotR = max(1.5f, min(width, height) * 0.008f)
                b.dot(left, hy, dotR, RefWeight.ACCENT)
                b.dot(right, hy, dotR, RefWeight.ACCENT)
                b.dot(thirdX, thirdY, dotR, RefWeight.ACCENT)
            }
            POLAR -> {
                val cx = width / 2f
                val cy = height / 2f
                val ring = min(width, height) / 20f
                val maxR = hypot(width / 2f, height / 2f)
                val rings = ceil(maxR / ring).toInt().coerceAtLeast(1)
                for (i in 1..rings) {
                    b.circle(cx, cy, ring * i, if (i % 5 == 0) RefWeight.STRONG else RefWeight.THIN)
                }
                val spokes = 24
                for (i in 0 until spokes) {
                    val a = i * (TAU / spokes)
                    val w = when {
                        i % 6 == 0 -> RefWeight.ACCENT
                        i % 3 == 0 -> RefWeight.STRONG
                        else -> RefWeight.THIN
                    }
                    b.line(cx, cy, cx + cos(a).toFloat() * maxR, cy + sin(a).toFloat() * maxR, w)
                }
                b.dot(cx, cy, max(1.5f, min(width, height) * 0.008f), RefWeight.ACCENT)
            }
            GOLDEN_RATIO -> {
                var l = 0f
                var t = 0f
                var r = width
                var bo = height
                b.rectOutline(l, t, r, bo, RefWeight.STRONG)
                for (i in 0 until 10) {
                    val ww = r - l
                    val hh = bo - t
                    if (ww < 2f || hh < 2f) break
                    if (ww >= hh) {
                        val cut = if (i % 2 == 0) l + hh else r - hh
                        b.line(cut, t, cut, bo, if (i < 2) RefWeight.STRONG else RefWeight.THIN)
                        if (i % 2 == 0) l = cut else r = cut
                    } else {
                        val cut = if (i % 2 == 0) t + ww else bo - ww
                        b.line(l, cut, r, cut, if (i < 2) RefWeight.STRONG else RefWeight.THIN)
                        if (i % 2 == 0) t = cut else bo = cut
                    }
                }
            }
            GOLDEN_SPIRAL -> {
                val cx = width / 2f
                val cy = height / 2f
                val maxR = min(width, height) * 0.46f
                val bCoef = ln(PHI) / (Math.PI / 2.0)
                val thetaMax = Math.PI * 4.0
                val steps = 240
                val pts = ArrayList<Float>((steps + 1) * 2)
                for (i in 0..steps) {
                    val theta = thetaMax * i / steps
                    val r = maxR * exp(-bCoef * (thetaMax - theta)).toFloat()
                    pts += cx + r * cos(theta).toFloat()
                    pts += cy + r * sin(theta).toFloat()
                }
                b.poly(pts, closed = false, weight = RefWeight.ACCENT)
                b.dot(cx, cy, max(1.5f, min(width, height) * 0.008f), RefWeight.ACCENT)
            }
            SEMILOG -> {
                val vertical = 16
                for (i in 0..vertical) {
                    val x = width * i / vertical
                    b.line(x, 0f, x, height, if (i % 4 == 0) RefWeight.STRONG else RefWeight.THIN)
                }
                b.logGrid(horizontal = true, decades = 3, span = height, otherSpan = width)
            }
            LOGLOG -> {
                b.logGrid(horizontal = true, decades = 3, span = height, otherSpan = width)
                b.logGrid(horizontal = false, decades = 3, span = width, otherSpan = height)
            }
            THIRDS -> {
                val x1 = width / 3f
                val x2 = width * 2f / 3f
                val y1 = height / 3f
                val y2 = height * 2f / 3f
                b.line(x1, 0f, x1, height, RefWeight.STRONG)
                b.line(x2, 0f, x2, height, RefWeight.STRONG)
                b.line(0f, y1, width, y1, RefWeight.STRONG)
                b.line(0f, y2, width, y2, RefWeight.STRONG)
                b.line(0f, 0f, width, height, RefWeight.THIN)
                b.line(width, 0f, 0f, height, RefWeight.THIN)
            }
        }
        return b.build()
    }

    private const val SQRT_3 = 1.7320508f
    private const val TAU = (Math.PI * 2.0).toFloat()
    private const val PHI = 1.6180339887498949

    private class Builder(val w: Float, val h: Float) {
        private val lines = ArrayList<RefLine>()
        private val circles = ArrayList<RefCircle>()
        private val dots = ArrayList<RefDot>()
        private val polys = ArrayList<RefPolyline>()
        val reach: Float = hypot(w, h) * 1.6f

        fun line(x1: Float, y1: Float, x2: Float, y2: Float, weight: RefWeight = RefWeight.THIN) {
            lines += RefLine(x1, y1, x2, y2, weight)
        }

        fun circle(cx: Float, cy: Float, r: Float, weight: RefWeight = RefWeight.THIN) {
            if (r > 0f) circles += RefCircle(cx, cy, r, weight)
        }

        fun dot(cx: Float, cy: Float, r: Float, weight: RefWeight = RefWeight.THIN) {
            if (r > 0f) dots += RefDot(cx, cy, r, weight)
        }

        fun poly(points: List<Float>, closed: Boolean, weight: RefWeight = RefWeight.THIN) {
            if (points.size >= 4) polys += RefPolyline(points, closed, weight)
        }

        /** Parallel lines at [angle] degrees through the canvas centre, [spacing] apart. */
        fun family(angleDeg: Float, spacing: Float, weight: RefWeight = RefWeight.THIN) {
            if (spacing <= 0f) return
            val a = Math.toRadians(angleDeg.toDouble())
            val dx = cos(a).toFloat()
            val dy = sin(a).toFloat()
            val nx = -dy
            val ny = dx
            val cx = w / 2f
            val cy = h / 2f
            val n = ceil(reach / spacing).toInt() + 1
            for (k in -n..n) {
                val ox = cx + nx * k * spacing
                val oy = cy + ny * k * spacing
                line(ox - dx * reach, oy - dy * reach, ox + dx * reach, oy + dy * reach, weight)
            }
        }

        fun rectOutline(l: Float, t: Float, r: Float, b: Float, weight: RefWeight) {
            line(l, t, r, t, weight)
            line(r, t, r, b, weight)
            line(r, b, l, b, weight)
            line(l, b, l, t, weight)
        }

        /**
         * [count] rays from a vanishing point, fanned over the angle the canvas fills as seen from
         * it, so points outside a page edge still send lines across the page.
         */
        fun fan(vx: Float, vy: Float, count: Int, weight: RefWeight = RefWeight.THIN) {
            val corners = listOf(0f to 0f, w to 0f, w to h, 0f to h)
            val mean = atan2(h / 2f - vy, w / 2f - vx).toFloat()
            fun rel(px: Float, py: Float): Float {
                var d = atan2(py - vy, px - vx).toFloat() - mean
                while (d > Math.PI.toFloat()) d -= TAU
                while (d < -Math.PI.toFloat()) d += TAU
                return d
            }
            val rels = corners.map { (x, y) -> rel(x, y) }
            val lo = rels.min()
            val hi = rels.max()
            val span = hi - lo
            val n = max(2, count)
            for (i in 0..n) {
                val a = mean + lo + span * i / n
                line(vx, vy, vx + cos(a) * reach, vy + sin(a) * reach, weight)
            }
        }

        /**
         * Logarithmic grid lines. With [horizontal] true, lines run horizontally at heights
         * `f * span` across `otherSpan` ([span] = canvas height, [otherSpan] = width); otherwise
         * they run vertically at widths `f * span` down `otherSpan`.
         */
        fun logGrid(horizontal: Boolean, decades: Int, span: Float, otherSpan: Float) {
            val count = decades.coerceAtLeast(1)
            for (d in 0..count) {
                val f = d.toFloat() / count
                if (horizontal) line(0f, f * span, otherSpan, f * span, RefWeight.STRONG)
                else line(f * span, 0f, f * span, otherSpan, RefWeight.STRONG)
            }
            for (d in 0 until count) for (k in 2..9) {
                val f = ((d + log10(k.toDouble())) / count).toFloat()
                if (horizontal) line(0f, f * span, otherSpan, f * span, RefWeight.THIN)
                else line(f * span, 0f, f * span, otherSpan, RefWeight.THIN)
            }
        }

        fun build() = ReferenceGeometry(lines, circles, dots, polys)
    }
}
