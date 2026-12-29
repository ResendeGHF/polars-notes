package com.xnotes.core.stroke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pencil's graphite field: deterministic, shared and nested-thresholded. */
class PencilTextureTest {

    @Test fun tilePhaseMatchesBothSamplers() {
        assertEquals(256, PencilTexture.SIZE_PX)
        assertEquals(40.0, PencilTexture.TILE_CONTENT_PX, 0.0)
    }

    @Test fun fieldIsDeterministicAndFullRange() {
        val a = PencilTexture.field()
        assertEquals(PencilTexture.SIZE_PX * PencilTexture.SIZE_PX, a.size)
        assertEquals(a.toList(), PencilTexture.field().toList())
        for (v in a) assertTrue(v in 0.0f..1.0f)
        // Mostly bright with real dark structure for the thresholds to bite.
        assertTrue(a.any { it < 0.3f })
        assertTrue(a.average() in 0.45..0.9)
    }

    @Test fun tilesThresholdTheSameField() {
        val lo = PencilTexture.stipplePixels(0.3).toList()
        val hi = PencilTexture.stipplePixels(0.7).toList()
        for (p in lo) assertTrue(p == 0x00000000 || p == 0xFFFFFFFF.toInt())
        for (p in hi) assertTrue(p == 0x00000000 || p == 0xFFFFFFFF.toInt())
        // Nested: pressing harder adds grains instead of reshuffling them.
        val loSet = lo.mapIndexedNotNull { i, p -> if (p != 0) i else null }.toSet()
        val hiSet = hi.mapIndexedNotNull { i, p -> if (p != 0) i else null }.toSet()
        assertTrue(loSet.all { it in hiSet })
        assertTrue(loSet.size.toDouble() / lo.size in 0.15..0.45)
        assertTrue(hiSet.size.toDouble() / hi.size in 0.55..0.85)
    }

    @Test fun tileDensitiesStayGraphite() {
        assertTrue(PencilTexture.stipplePixels(0.0).all { it == 0 })
        assertTrue(PencilTexture.stipplePixels(1.0).all { it != 0 })
    }

    @Test fun densityKeyQuantizes() {
        assertEquals(0, PencilTexture.densityKey(0.0))
        assertEquals(PencilTexture.DENSITY_STEPS, PencilTexture.densityKey(1.0))
        assertEquals(PencilTexture.densityKey(0.5), PencilTexture.densityKey(0.5 + 1e-6))
        assertEquals(PencilTexture.densityKey(-5.0), PencilTexture.densityKey(0.0))
        assertEquals(PencilTexture.densityKey(5.0), PencilTexture.densityKey(1.0))
    }
}
