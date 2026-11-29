package com.xnotes.canvas

import com.xnotes.core.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Upstream 0.9.11 cut page layers into bands. This fork keeps its whole-page cache for its own
 * rendering and stroke-pipeline optimizations, but carries the extracted band geometry forward and
 * tests it directly: a long layer is bounded, gutters keep seam samples real, and an edit asks only
 * for the bands it lands on.
 */
class BandedLayerTest {
    private val band = 512
    private val gutter = 8
    private val cover = Rect(0.0, 0.0, 300.0, 3000.0)

    private fun grid(
        cover: Rect = this.cover,
        res: Double = 1.0,
        sideways: Boolean = false,
        bandPx: Int = band,
        gutter: Int = this.gutter,
    ) = BandGrid(cover, res, sideways, bandPx, gutter)

    @Test fun aTallLayerIsCutIntoBandsOfBoundedSize() {
        val g = grid()
        assertEquals(6, g.count)
        for (k in 0 until g.count) {
            assertEquals(300, g.surfaceW(k))
            assertTrue("a band and its gutters, never the page", g.surfaceH(k) <= band + 2 * gutter)
        }
        assertEquals(Rect(0.0, 0.0, 300.0, 512.0), g.shown(0))
        assertEquals("the last band is clipped to the paper", 440.0, g.shown(5).h, 1e-9)
    }

    @Test fun aBandHoldsItsNeighboursPixelsAtTheSeam() {
        val g = grid()
        assertEquals(Rect(0.0, 0.0, 300.0, 520.0), g.held(0))
        assertEquals(Rect(0.0, 0.0, 300.0, 512.0), g.source(0))
        assertEquals(
            "a blit reads the gutters, not the whole layer",
            g.bytes(0),
            4L * g.surfaceW(0) * g.surfaceH(0),
        )
    }

    @Test fun anEditAsksOnlyForTheBandsItMeets() {
        val g = grid()
        assertEquals(0..0, g.meeting(Rect(0.0, 100.0, 300.0, 20.0)))
        assertEquals(2..2, g.meeting(Rect(0.0, 1250.0, 300.0, 100.0)))
        assertEquals("an edit wholly off the paper asks for nothing", 0..-1, g.meeting(Rect(0.0, 3100.0, 300.0, 20.0)))
    }

    @Test fun inkOnASeamHeldByAGutterAsksForBothBands() {
        val g = grid()
        assertEquals(1..1, g.meeting(Rect(0.0, 512.0, 300.0, 1.0)))
        assertEquals(0..1, g.meeting(Rect(0.0, 512.0, 300.0, 1.0), held = true))
    }

    @Test fun aQuarterTurnedViewSlicesAcrossThePage() {
        val g = grid(sideways = true)
        assertEquals(3000, g.across)
        assertEquals(300, g.length)
        assertEquals(1, g.count)
        assertTrue(g.surfaceW(0) <= band + 2 * gutter)
        assertEquals(3000, g.surfaceH(0))
    }

    @Test fun aGridFitsOnlyTheLayerItWasBuiltFor() {
        val g = grid()
        assertTrue(g.fits(cover, 1.0, false))
        assertFalse(g.fits(cover, 2.0, false))
        assertFalse(g.fits(cover, 1.0, true))
        assertFalse(g.fits(Rect(0.0, 0.0, 300.0, 3001.0), 1.0, false))
    }
}
