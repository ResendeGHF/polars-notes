package com.xnotes.paint

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmudgeMathTest {

    private fun a(c: Int) = (c ushr 24) and 0xFF
    private fun r(c: Int) = (c ushr 16) and 0xFF
    private fun g(c: Int) = (c ushr 8) and 0xFF
    private fun b(c: Int) = c and 0xFF
    private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b

    @Test fun carriedPatchMixesPremultipliedColourAndAlpha() {
        val red = argb(255, 255, 0, 0)
        val blueHalf = argb(128, 0, 0, 255)
        val mixed = SmudgeMath.mixCarried(red, blueHalf, 0.5f)
        // Halfway from opaque red to half-alpha blue: both alpha and channel mix smoothly.
        assertTrue(a(mixed) in 180..200)
        assertTrue(r(mixed) > 150)
        assertTrue(b(mixed) > 60)
        // Carried paint fades when the fresh source is blank instead of staying opaque forever.
        val faded = SmudgeMath.mixCarried(red, 0, 1f)
        assertEquals(0, faded)
        val halfFaded = SmudgeMath.mixCarried(red, 0, 0.5f)
        assertTrue(a(halfFaded) in 120..135)
    }

    @Test fun depositKeepsSourceGrainAlphaAndNeverErasesDestination() {
        val blank = 0
        val pencilGrain = argb(90, 20, 20, 20)
        val deposited = SmudgeMath.deposit(blank, pencilGrain, 0.5f)
        assertEquals("pencil grain stays translucent, not a solid ballpoint dab", 45, a(deposited))
        var repeated = blank
        repeat(12) { repeated = SmudgeMath.deposit(repeated, pencilGrain, 0.8f) }
        assertEquals("repeated dabs approach the source alpha, never turn opaque", a(pencilGrain), a(repeated))

        val dest = argb(200, 10, 120, 20)
        assertEquals("transparent carried pixel is a no-op", dest, SmudgeMath.deposit(dest, 0, 1f))
        val over = SmudgeMath.deposit(dest, argb(100, 250, 0, 0), 0.4f)
        assertTrue("destination alpha is not wiped", a(over) >= a(dest))
        assertTrue("red carries into green", r(over) > r(dest))
    }

    @Test fun edgeMaskIsFullInCentreAndFeatheredAtRim() {
        assertEquals(1f, SmudgeMath.edgeMask(0f, 0.5f), 1e-6f)
        assertEquals(0f, SmudgeMath.edgeMask(1f, 0.5f), 1e-6f)
        val soft = SmudgeMath.edgeMask(0.75f, 1f)
        val hard = SmudgeMath.edgeMask(0.75f, 0.2f)
        assertTrue(soft < hard)
        assertEquals(1f, SmudgeMath.edgeMask(0.99f, 0f), 1e-6f)
        assertEquals(0f, SmudgeMath.edgeMask(1f, 0f), 1e-6f)
    }

    @Test fun grainIsDeterministicPerCanvasCoordinate() {
        val a = SmudgeMath.grain(12, 34, 56)
        assertEquals(a, SmudgeMath.grain(12, 34, 56))
        assertTrue(a in 0f..1f)
        assertTrue(SmudgeMath.grain(13, 34, 56) != a)
    }
}
