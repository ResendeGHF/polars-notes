package com.xnotes.core.model

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [Stroke.cullBounds] is what the spatial index and every cull query uses, instead of the exact
 * paint box which needs the ribbon geometry. It has to enclose [Stroke.paintBounds] for every
 * style, including the neon glow and a live nib tip, or ink would vanish at viewport edges.
 */
class StrokeCullBoundsTest {

    private fun assertEncloses(cull: Rect, exact: Rect, what: String = "") {
        val eps = 1e-6
        assertTrue("$what left ${cull.left} > ${exact.left}", cull.left <= exact.left + eps)
        assertTrue("$what top ${cull.top} > ${exact.top}", cull.top <= exact.top + eps)
        assertTrue("$what right ${cull.right} < ${exact.right}", cull.right >= exact.right - eps)
        assertTrue("$what bottom ${cull.bottom} < ${exact.bottom}", cull.bottom >= exact.bottom - eps)
        assertTrue("$what width negative", cull.w >= 0.0)
        assertTrue("$what height negative", cull.h >= 0.0)
    }

    private fun stroke(
        tool: Tool = Tool.PEN,
        config: ToolConfig = ToolConfig(),
        samples: List<Sample> = listOf(
            Sample(0.0, 0.0, 0.1),
            Sample(20.0, 30.0, 0.5),
            Sample(-10.0, 80.0, 1.0),
            Sample(60.0, 40.0, 0.0),
        ),
        widthFactors: DoubleArray? = null,
    ): Stroke {
        val s = Stroke(tool, config, samples)
        if (widthFactors != null) s.keepSpeedWidths(widthFactors)
        return s
    }

    @Test fun plainFinishedStrokeIsNotMeshedByCulling() {
        val s = stroke()
        assertFalse(s.hasGeometry)
        val cull = s.cullBounds()
        assertFalse("cullBounds must not build the ribbon", s.hasGeometry)
        assertEncloses(cull, s.paintBounds())
    }

    @Test fun emptyStrokeHasZeroBounds() {
        val s = Stroke(Tool.PEN, ToolConfig())
        assertEquals(Rect(0.0, 0.0, 0.0, 0.0), s.cullBounds())
        assertEncloses(s.cullBounds(), s.paintBounds(), "empty")
    }

    @Test fun singleSampleDotCoversTheCalligraphyDirectionSwell() {
        val cfg = ToolConfig(baseWidth = 8.0, directionStrength = 1.0)
        val s = stroke(Tool.CALLIGRAPHY, cfg, listOf(Sample(5.0, 5.0, 1.0)))
        val cull = s.cullBounds()
        assertEncodesWithoutMeshing(s, cull)
    }

    @Test fun liveTipIsIncluded() {
        val cfg = ToolConfig(baseWidth = 4.0, stabilize = true)
        val live = Stroke(Tool.PEN, cfg, listOf(Sample(0.0, 0.0, 1.0)), smoothScale = 0.5)
        live.finished = false
        live.addSample(Sample(10.0, 0.0, 1.0))
        live.setTip(400.0, -250.0, 1.0, 0.0)
        val cull = live.cullBounds()
        assertTrue("tip x must be inside cull bounds", cull.contains(Pt(400.0, -250.0)))
        assertEncloses(cull, live.paintBounds(), "tip")
    }

    @Test fun cutsOnlyShrinkThePaintBox() {
        val s = stroke()
        s.cuts = listOf(CutEdge.along(20.0, sideways = true, keepAfter = false, near = 0.0))
        val cull = s.cullBounds()
        assertEncloses(cull, s.paintBounds(), "cut")
    }

    @Test fun everyStyleFitsInsideTheCullBox() {
        val tools = listOf(Tool.PEN, Tool.CALLIGRAPHY, Tool.HIGHLIGHTER, Tool.PENCIL, Tool.SPEED, Tool.TAPER, Tool.DASHED)
        val base = listOf(
            ToolConfig(baseWidth = 1.5, pressureEnabled = true, pressureMinFactor = 0.35),
            ToolConfig(baseWidth = 12.0, pressureEnabled = true, pressureMinFactor = 0.0, directionStrength = 1.0),
            ToolConfig(baseWidth = 7.0, pressureEnabled = false, taperEnabled = true, taperMinFactor = 0.25),
            ToolConfig(baseWidth = 4.0, speedStrength = 0.8),
            ToolConfig(baseWidth = 9.0, neon = true, neonStrength = 1.0, directionStrength = 0.6),
            ToolConfig(baseWidth = 20.0, pressureEnabled = true, pressureMinFactor = 0.5, neon = true, neonStrength = 0.0),
        )
        val widthSets = listOf(
            null,
            doubleArrayOf(0.2, 0.2, 0.2, 0.2),
            doubleArrayOf(1.5, 0.5, 2.0, 0.25), // arbitrary stored factors, even ones above 1
        )
        for (tool in tools) for (cfg0 in base) for (wf in widthSets) {
            val cfg = cfg0.copy(
                speedStrength = if (wf != null) 0.8 else cfg0.speedStrength,
                taperEnabled = tool == Tool.TAPER || cfg0.taperEnabled,
            )
            val s = stroke(tool, cfg, widthFactors = wf)
            val cull = s.cullBounds()
            val exact = s.paintBounds()
            assertEncloses(cull, exact, "tool=$tool cfg=$cfg wf=${wf?.toList()}")
            // The cull box is meant to be conservative, not exact: it must at least cover the raw
            // samples themselves, including the width the stroke can draw at.
            for (i in 0 until s.sampleCount) {
                assertTrue(
                    "sample $i outside cull for tool=$tool cfg=$cfg",
                    cull.contains(Pt(s.xAt(i), s.yAt(i))),
                )
            }
        }
    }

    @Test fun aNeonBoxReachesIntoTheGlowForCulling() {
        val s = stroke(Tool.PEN, ToolConfig(baseWidth = 4.0, neon = true, neonStrength = 0.6))
        val cull = s.cullBounds()
        val exact = s.paintBounds()
        assertTrue("cull must include the glow beyond the ink", cull.left <= exact.left && cull.right >= exact.right)
        assertEncloses(cull, exact, "neon")
    }

    @Test fun speedWidthsInvalidateTheCullCache() {
        val s = stroke(Tool.SPEED, ToolConfig(baseWidth = 4.0, speedStrength = 0.8))
        val before = s.cullBounds()
        s.keepSpeedWidths(doubleArrayOf(4.0, 4.0, 4.0, 4.0))
        val after = s.cullBounds()
        assertTrue("a widened stroke must grow its cull box", after.w > before.w)
        assertEncloses(after, s.paintBounds(), "after width update")
    }

    private fun assertEncodesWithoutMeshing(s: Stroke, cull: Rect) {
        assertFalse("single-sample cull must not mesh", s.hasGeometry)
        assertEncloses(cull, s.paintBounds(), "single sample")
    }
}
