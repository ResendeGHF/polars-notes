package com.xnotes.paint

import org.junit.Assert.assertEquals
import org.junit.Test

/** Pure-Kotlin checks for the paint preview memory budget used during opening. */
class PaintPreviewBudgetTest {
    @Test fun previewCapScalesWithFullLayerCount() {
        assertEquals(2048, PaintEngine.previewCap(0))
        assertEquals(2048, PaintEngine.previewCap(1))
        assertEquals(2048, PaintEngine.previewCap(4))
        assertEquals(1024, PaintEngine.previewCap(5))
        assertEquals(1024, PaintEngine.previewCap(16))
        assertEquals(512, PaintEngine.previewCap(17))
        assertEquals(512, PaintEngine.previewCap(64))
    }
}
