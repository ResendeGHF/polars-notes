package com.xnotes.gl

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The front layer persists, so every frame paints only newly arrived points (carrying
 * the last drawn one for continuity); a resize or a restarted stroke redraws whole.
 */
class WetTrailAccumulatorTest {

    private fun pts(vararg v: Float) = v

    @Test fun firstFrameDrawsWholePolyline() {
        val a = WetTrailAccumulator()
        val d = a.advance(pts(0f, 0f, 10f, 0f, 20f, 0f), 100, 100)
        assertTrue(d.fullRedraw)
        assertArrayEquals(pts(0f, 0f, 10f, 0f, 20f, 0f), d.segments, 0f)
    }

    @Test fun secondFrameDrawsOnlyNewTail() {
        val a = WetTrailAccumulator()
        a.advance(pts(0f, 0f, 10f, 0f), 100, 100)
        val d = a.advance(pts(0f, 0f, 10f, 0f, 20f, 0f, 30f, 5f), 100, 100)
        assertTrue(!d.fullRedraw)
        // Carry point (10,0) plus the two new points.
        assertArrayEquals(pts(10f, 0f, 20f, 0f, 30f, 5f), d.segments, 0f)
    }

    @Test fun unchangedFrameDrawsNothing() {
        val a = WetTrailAccumulator()
        a.advance(pts(0f, 0f, 10f, 0f), 100, 100)
        val d = a.advance(pts(0f, 0f, 10f, 0f), 100, 100)
        assertEquals(0, d.segments.size)
    }

    @Test fun resizeRedrawsWhole() {
        val a = WetTrailAccumulator()
        a.advance(pts(0f, 0f, 10f, 0f), 100, 100)
        val d = a.advance(pts(0f, 0f, 10f, 0f, 20f, 0f), 200, 100)
        assertTrue(d.fullRedraw)
        assertArrayEquals(pts(0f, 0f, 10f, 0f, 20f, 0f), d.segments, 0f)
    }

    @Test fun shrunkStrokeRedrawsWhole() {
        val a = WetTrailAccumulator()
        a.advance(pts(0f, 0f, 10f, 0f, 20f, 0f), 100, 100)
        // A new stroke after a page handover restarts the point list: paint it whole
        // rather than joining the previous stroke's tail to the wrong page.
        val d = a.advance(pts(5f, 5f, 15f, 5f), 100, 100)
        assertTrue(d.fullRedraw)
        assertArrayEquals(pts(5f, 5f, 15f, 5f), d.segments, 0f)
    }

    @Test fun emptyDrawsNothing() {
        val a = WetTrailAccumulator()
        val d = a.advance(FloatArray(0), 100, 100)
        assertEquals(0, d.segments.size)
    }

    @Test fun resetRestarts() {
        val a = WetTrailAccumulator()
        a.advance(pts(0f, 0f, 10f, 0f), 100, 100)
        a.reset()
        val d = a.advance(pts(0f, 0f, 10f, 0f), 100, 100)
        assertTrue(d.fullRedraw)
    }
}
