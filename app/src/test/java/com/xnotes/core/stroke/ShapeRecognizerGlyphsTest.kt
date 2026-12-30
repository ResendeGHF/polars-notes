package com.xnotes.core.stroke

import com.xnotes.core.geometry.Flip
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.shapes.Head
import com.xnotes.core.shapes.PathRole
import com.xnotes.core.shapes.ShapeKind
import com.xnotes.core.shapes.ShapeParams
import com.xnotes.core.shapes.SolidMathKinds
import com.xnotes.core.vector.PathFlattener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Snap-to-shape for arrows, braces/brackets and Greek capital Pi/Sigma. */
class ShapeRecognizerGlyphsTest {
    private val rnd = Random(7)

    private fun jit(amp: Double) = (rnd.nextDouble() * 2.0 - 1.0) * amp

    private fun seg(a: Pt, b: Pt, n: Int, noise: Double = 1.0): List<Pt> =
        (0 until n).map { i ->
            val t = if (n <= 1) 0.0 else i.toDouble() / (n - 1)
            Pt(a.x + (b.x - a.x) * t + jit(noise), a.y + (b.y - a.y) * t + jit(noise))
        }

    private fun join(vararg runs: List<Pt>): List<Pt> {
        val out = ArrayList<Pt>()
        for (r in runs) {
            for (p in r) {
                if (out.isEmpty() || out.last().distanceTo(p) > 1e-6) out.add(p)
            }
        }
        return out
    }

    private fun polyline(verts: List<Pt>, perEdge: Int = 18, noise: Double = 2.0): List<Pt> {
        val out = ArrayList<Pt>()
        for (e in 0 until verts.size - 1) {
            val run = seg(verts[e], verts[e + 1], perEdge, noise)
            out.addAll(if (e == 0) run else run.drop(1))
        }
        return out
    }

    private fun straightArrow(tail: Pt, tip: Pt, headLen: Double = 55.0, spread: Double = 28.0, noise: Double = 1.0): List<Pt> {
        val d = (tip - tail).normalized()
        val barbs = d.perp() * spread
        val back = tip - d * headLen
        val shaft = seg(tail, tip, 60, noise)
        // Retraced V head: tip -> upper barb -> tip -> lower barb.
        val h1 = seg(tip, back + barbs, 10, noise)
        val h2 = seg(back + barbs, tip, 10, noise)
        val h3 = seg(tip, back - barbs, 10, noise)
        return join(shaft, h1, h2, h3)
    }

    private fun rotated(pts: List<Pt>, cx: Double, cy: Double, rad: Double): List<Pt> {
        val cs = cos(rad); val sn = sin(rad)
        return pts.map { p ->
            val dx = p.x - cx; val dy = p.y - cy
            Pt(cx + dx * cs - dy * sn, cy + dx * sn + dy * cs)
        }
    }

    @Test fun straightSingleArrowsSnapInEveryDirection() {
        val cases = listOf(
            Pt(80.0, 300.0) to Pt(420.0, 300.0),   // right
            Pt(420.0, 300.0) to Pt(80.0, 300.0),   // left
            Pt(300.0, 420.0) to Pt(300.0, 80.0),   // up
            Pt(300.0, 80.0) to Pt(300.0, 420.0),   // down
            Pt(90.0, 380.0) to Pt(400.0, 120.0),   // diagonal
        )
        for ((tail, tip) in cases) {
            val rec = ShapeRecognizer.recognizePoints(straightArrow(tail, tip))
            assertNotNull("arrow $tail -> $tip was not recognized", rec)
            assertEquals(ShapeKind.ARROW, rec!!.kind)
            assertEquals(Head.NONE, rec.headStart)
            assertEquals(Head.OPEN, rec.headEnd)
            assertTrue("tail off: ${rec.start} vs $tail", rec.start.distanceTo(tail) < 35.0)
            assertTrue("tip off: ${rec.end} vs $tip", rec.end.distanceTo(tip) < 35.0)
        }
    }

    @Test fun arrowWithConnectedBarbsAndNoisyPenStillSnaps() {
        val tail = Pt(60.0, 240.0)
        val tip = Pt(430.0, 240.0)
        val d = (tip - tail).normalized()
        val p = d.perp() * 24.0
        val back = tip - d * 48.0
        // Shaft, then one barb back and a connecting stroke to the other barb.
        val path = join(seg(tail, tip, 55, 3.0), seg(tip, back + p, 9, 3.0), seg(back + p, back - p, 9, 3.0))
        val rec = ShapeRecognizer.recognizePoints(path)
        assertNotNull(rec)
        assertEquals(ShapeKind.ARROW, rec!!.kind)
        assertEquals(Head.OPEN, rec.headEnd)
    }

    @Test fun straightDoubleArrowSnapsWithBothHeads() {
        // Draw the left head as a returning loop, the shaft, then the right head.
        val tail = Pt(80.0, 280.0)
        val tip = Pt(440.0, 280.0)
        val d = (tip - tail).normalized()
        val p = d.perp() * 28.0
        val leftBack = tail + d * 55.0
        val rightBack = tip - d * 55.0
        val path = join(
            seg(tail, leftBack + p, 10), seg(leftBack + p, tail, 10), seg(tail, leftBack - p, 10), seg(leftBack - p, tail, 10),
            seg(tail, tip, 60), seg(tip, rightBack + p, 10), seg(rightBack + p, tip, 10), seg(tip, rightBack - p, 10),
        )
        val rec = ShapeRecognizer.recognizePoints(path)
        assertNotNull(rec)
        assertEquals(ShapeKind.ARROW, rec!!.kind)
        assertEquals(Head.OPEN, rec.headStart)
        assertEquals(Head.OPEN, rec.headEnd)
        assertTrue(rec.start.distanceTo(tail) < 35.0)
        assertTrue(rec.end.distanceTo(tip) < 35.0)
    }

    private fun curvedShaft(a: Pt, c: Pt, b: Pt, n: Int = 70, noise: Double = 1.0): List<Pt> =
        (0 until n).map { i ->
            val t = i.toDouble() / (n - 1)
            val u = 1.0 - t
            Pt(
                u * u * a.x + 2 * u * t * c.x + t * t * b.x + jit(noise),
                u * u * a.y + 2 * u * t * c.y + t * t * b.y + jit(noise),
            )
        }

    @Test fun curvedArrowSnapsToCurveWithHead() {
        val tail = Pt(80.0, 420.0)
        val ctrl = Pt(260.0, 120.0)
        val tip = Pt(500.0, 300.0)
        val shaft = curvedShaft(tail, ctrl, tip)
        val tangent = (tip - ctrl).normalized()
        val back = tip - tangent * 55.0
        val side = tangent.perp() * 28.0
        val path = join(
            shaft,
            seg(tip, back + side, 10), seg(back + side, tip, 10), seg(tip, back - side, 10),
        )
        val rec = ShapeRecognizer.recognizePoints(path)
        assertNotNull(rec)
        assertEquals(ShapeKind.CURVE, rec!!.kind)
        assertNotNull(rec.controls)
        assertEquals(Head.NONE, rec.headStart)
        assertEquals(Head.OPEN, rec.headEnd)
        val shape = rec.toShape(com.xnotes.core.model.Rgba(0, 0, 0), 3.0, null, false, 0.0, false, 0.0, 0.0)
        assertTrue(shape.hasHeads())
        val roles = shape.paths().map { it.role }
        assertTrue(roles.any { it == PathRole.HEAD })
    }

    @Test fun curvedDoubleArrowSnapsWithBothHeads() {
        val leftTip = Pt(100.0, 360.0)
        val rightTip = Pt(480.0, 220.0)
        val ctrl = Pt(280.0, 100.0)
        val shaft = curvedShaft(leftTip, ctrl, rightTip, 80)
        val tl = (leftTip - ctrl).let { if (it.length() > 1e-6) it.normalized() else Pt(1.0, 0.0) }
        val tr = (rightTip - ctrl).normalized()
        // Tangent at each tip (approx from control; reverse left).
        val leftOut = (leftTip - shaft[6]).normalized()
        val rightOut = (rightTip - shaft[shaft.size - 7]).normalized()
        val lb = leftTip - leftOut * 55.0
        val rb = rightTip - rightOut * 55.0
        val path = join(
            seg(leftTip, lb + leftOut.perp() * 28.0, 10),
            seg(lb + leftOut.perp() * 28.0, leftTip, 10),
            seg(leftTip, lb - leftOut.perp() * 28.0, 10),
            seg(lb - leftOut.perp() * 28.0, leftTip, 10),
            shaft,
            seg(rightTip, rb + rightOut.perp() * 28.0, 10),
            seg(rb + rightOut.perp() * 28.0, rightTip, 10),
            seg(rightTip, rb - rightOut.perp() * 28.0, 10),
        )
        val rec = ShapeRecognizer.recognizePoints(path)
        assertNotNull(rec)
        assertEquals(ShapeKind.CURVE, rec!!.kind)
        assertEquals(Head.OPEN, rec.headStart)
        assertEquals(Head.OPEN, rec.headEnd)
    }

    @Test fun verticalAndHorizontalBracketsSnapWithFacing() {
        val left = listOf(Pt(300.0, 70.0), Pt(220.0, 70.0), Pt(220.0, 450.0), Pt(300.0, 450.0))
        val rec = ShapeRecognizer.recognizePoints(polyline(left, 18, 2.0))
        assertNotNull(rec)
        assertEquals(SolidMathKinds.SQUARE_BRACKET, rec!!.kind)
        assertEquals(Flip.NONE, rec.flip)
        assertEquals(0.0, rec.rotation, 1e-9)
        assertEquals(80.0, abs(rec.end.x - rec.start.x), 10.0)
        assertEquals(380.0, abs(rec.end.y - rec.start.y), 12.0)

        val right = left.map { Pt(520.0 - it.x, it.y) }
        val recRight = ShapeRecognizer.recognizePoints(polyline(right, 18, 2.0))
        assertNotNull(recRight)
        assertEquals(SolidMathKinds.SQUARE_BRACKET, recRight!!.kind)
        assertEquals(Flip.X, recRight.flip)

        val wide = rotated(left, 260.0, 260.0, PI / 2.0)
        val recWide = ShapeRecognizer.recognizePoints(polyline(wide, 18, 2.0))
        assertNotNull(recWide)
        assertEquals(SolidMathKinds.SQUARE_BRACKET, recWide!!.kind)
        assertEquals(Flip.NONE, recWide.flip)
        assertEquals(PI / 2.0, recWide.rotation, 0.05)
        val shape = recWide.toShape(com.xnotes.core.model.Rgba(0, 0, 0), 3.0, null, false, 0.0, false, 0.0, 0.0)
        val b = shape.bounds()
        assertTrue("wide bracket should be wider than tall", b.w > b.h * 2.0)
    }

    private fun templateStroke(kind: ShapeKind, box: Rect, flip: Flip = Flip.NONE, horizontal: Boolean = false, n: Int = 70, noise: Double = 1.5): List<Pt> {
        val buildBox = if (horizontal) Rect(box.centerX - box.h / 2.0, box.centerY - box.w / 2.0, box.h, box.w) else box
        val geom = kind.build(buildBox, ShapeParams())
        val g = if (flip == Flip.NONE) geom else geom.flipped(flip, buildBox)
        val contour = g.paths.first { it.role == PathRole.STROKE_ONLY }.contours.first()
        val dense = PathFlattener.flatten(contour, 0.25)
        val sampled = resamplePath(dense, n)
        val noisy = sampled.map { Pt(it.x + jit(noise), it.y + jit(noise)) }
        return if (horizontal) rotated(noisy, box.centerX, box.centerY, PI / 2.0) else noisy
    }

    private fun resamplePath(pts: List<Pt>, n: Int): List<Pt> {
        val out = ArrayList<Pt>(n)
        var total = 0.0
        for (i in 1 until pts.size) total += pts[i - 1].distanceTo(pts[i])
        val step = total / (n - 1)
        out.add(pts.first())
        var acc = 0.0
        var prev = pts.first()
        var i = 1
        while (i < pts.size && out.size < n) {
            val cur = pts[i]
            var seg = prev.distanceTo(cur)
            if (acc + seg >= step && seg > 1e-9) {
                val t = (step - acc) / seg
                val np = Pt(prev.x + (cur.x - prev.x) * t, prev.y + (cur.y - prev.y) * t)
                out.add(np); prev = np; acc = 0.0
            } else {
                acc += seg; prev = cur; i++
            }
        }
        while (out.size < n) out.add(pts.last())
        return out
    }

    @Test fun curlyBracesSnapInBothFacingsAndOrientations() {
        val box = Rect(160.0, 80.0, 70.0, 360.0)
        for (flip in listOf(Flip.NONE, Flip.X)) {
            val rec = ShapeRecognizer.recognizePoints(templateStroke(SolidMathKinds.CURLY_BRACE, box, flip))
            assertNotNull("brace flip $flip", rec)
            assertEquals(SolidMathKinds.CURLY_BRACE, rec!!.kind)
            assertEquals(flip, rec.flip)
            assertEquals(0.0, rec.rotation, 1e-9)
        }
        val wideBox = Rect(180.0, 160.0, 360.0, 70.0)
        val recWide = ShapeRecognizer.recognizePoints(templateStroke(SolidMathKinds.CURLY_BRACE, wideBox, horizontal = true))
        assertNotNull(recWide)
        assertEquals(SolidMathKinds.CURLY_BRACE, recWide!!.kind)
        assertEquals(PI / 2.0, recWide.rotation, 0.05)
        val shape = recWide.toShape(com.xnotes.core.model.Rgba(0, 0, 0), 3.0, null, false, 0.0, false, 0.0, 0.0)
        assertTrue(shape.bounds().w > shape.bounds().h * 2.0)
    }

    @Test fun capitalPiAndSigmaSnapToTheirGreekKinds() {
        val piPath = polyline(listOf(Pt(220.0, 420.0), Pt(220.0, 120.0), Pt(380.0, 120.0), Pt(380.0, 420.0)), 20, 2.0)
        val pi = ShapeRecognizer.recognizePoints(piPath)
        assertNotNull(pi)
        assertEquals(SolidMathKinds.CAPITAL_PI.id, pi!!.kind.id)
        assertTrue(pi.kind == SolidMathKinds.CAPITAL_PI)
        assertEquals(160.0, abs(pi.end.x - pi.start.x), 12.0)
        assertEquals(300.0, abs(pi.end.y - pi.start.y), 12.0)

        val w = 160.0; val h = 300.0
        val sigmaPath = polyline(
            listOf(Pt(380.0, 120.0), Pt(220.0, 120.0), Pt(220.0 + 0.58 * w, 120.0 + h / 2.0), Pt(220.0, 420.0), Pt(380.0, 420.0)),
            18, 2.0,
        )
        val sigma = ShapeRecognizer.recognizePoints(sigmaPath)
        assertNotNull(sigma)
        assertTrue(sigma!!.kind == SolidMathKinds.CAPITAL_SIGMA)
    }
}
