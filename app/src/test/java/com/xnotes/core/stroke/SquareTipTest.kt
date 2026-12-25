package com.xnotes.core.stroke

import com.xnotes.core.FakeRenderer
import com.xnotes.core.geometry.Pt
import com.xnotes.core.model.Stroke
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SquareTipTest {

    private fun ribbon(vararg pts: Pt, h: Float = 2f) = StrokeGeometry(
        FloatArray(pts.size * 2) { if (it % 2 == 0) pts[it / 2].x.toFloat() else pts[it / 2].y.toFloat() },
        FloatArray(pts.size) { h },
    )

    private fun area(p: List<Pt>) = p.indices.sumOf { val a = p[it]; val b = p[(it + 1) % p.size]; a.x * b.y - b.x * a.y } / 2

    @Test
    fun dotIsOneSquare() {
        val h = SquareTip.hulls(ribbon(Pt(5.0, 5.0)))
        assertEquals(1, h.size)
        assertEquals(4, h[0].size)
        assertEquals(16.0, kotlin.math.abs(area(h[0])), 1e-9)
    }

    @Test
    fun horizontalRunIsFlatEndedBox() {
        val h = SquareTip.hulls(ribbon(Pt(0.0, 0.0), Pt(10.0, 0.0)))
        assertEquals(4, h[0].size)
        assertEquals(14.0 * 4.0, kotlin.math.abs(area(h[0])), 1e-9)
    }

    @Test
    fun everyHullWindsTheSameWay() {
        val h = SquareTip.hulls(ribbon(Pt(0.0, 0.0), Pt(10.0, 3.0), Pt(4.0, 12.0), Pt(-6.0, 2.0)))
        assertEquals(3, h.size)
        val signs = h.map { Math.signum(area(it)) }.toSet()
        assertEquals(1, signs.size)
        h.forEach { assertEquals(6, it.size) }
    }

    @Test
    fun aRunSlicesTheSameHulls() {
        val g = ribbon(Pt(0.0, 0.0), Pt(10.0, 0.0), Pt(20.0, 0.0))
        val slice = SquareTip.hulls(g, from = 1, count = 2)
        assertEquals(1, slice.size)
        assertEquals(14.0 * 4.0, kotlin.math.abs(area(slice[0])), 1e-9)
    }

    @Test
    fun squareTipHighlighterPaintsHullsInsteadOfRoundRibbon() {
        val config = ToolDefaults.configFor(Tool.HIGHLIGHTER).copy(highlighterSquareTip = true)
        val square = Stroke(Tool.HIGHLIGHTER, config, mutableListOf(Sample(0.0, 0.0, 1.0), Sample(10.0, 0.0, 1.0)))
        val r = FakeRenderer()
        square.paint(r)
        assertTrue(r.ops.contains("fillPath"))
        assertFalse(r.ribbonRuns.isNotEmpty())

        val round = Stroke(Tool.HIGHLIGHTER, config.copy(highlighterSquareTip = false), mutableListOf(Sample(0.0, 0.0, 1.0), Sample(10.0, 0.0, 1.0)))
        val rr = FakeRenderer()
        round.paint(rr)
        assertFalse(rr.ops.contains("fillPath"))
        assertTrue(rr.ribbonRuns.isNotEmpty())
    }
}
