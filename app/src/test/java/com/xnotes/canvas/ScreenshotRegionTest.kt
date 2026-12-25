package com.xnotes.canvas

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

/** The frozen screenshot region can be resized from its handles and moved whole. */
class ScreenshotRegionTest {

    private val start = Rect(100.0, 100.0, 200.0, 120.0)

    @Test fun aHandleMovesItsEdgeAndKeepsTheOppositeOne() {
        assertEquals(Rect(50.0, 100.0, 250.0, 120.0), InteractionController.screenshotResizeRect(start, HandleId.L, Pt(50.0, 200.0)))
        assertEquals(Rect(100.0, 100.0, 280.0, 120.0), InteractionController.screenshotResizeRect(start, HandleId.R, Pt(380.0, 10.0)))
        assertEquals(Rect(100.0, 80.0, 200.0, 140.0), InteractionController.screenshotResizeRect(start, HandleId.T, Pt(0.0, 80.0)))
        assertEquals(Rect(100.0, 100.0, 200.0, 170.0), InteractionController.screenshotResizeRect(start, HandleId.B, Pt(0.0, 270.0)))
        assertEquals(Rect(120.0, 90.0, 180.0, 130.0), InteractionController.screenshotResizeRect(start, HandleId.TL, Pt(120.0, 90.0)))
        assertEquals(Rect(100.0, 100.0, 140.0, 160.0), InteractionController.screenshotResizeRect(start, HandleId.BR, Pt(240.0, 260.0)))
    }

    @Test fun resizingStopsAtTheMinimumAndNeverFlips() {
        val min = InteractionController.SHOT_MIN
        assertEquals(Rect(294.0, 100.0, min, 120.0), InteractionController.screenshotResizeRect(start, HandleId.L, Pt(999.0, 0.0)))
        assertEquals(Rect(100.0, 100.0, min, 120.0), InteractionController.screenshotResizeRect(start, HandleId.R, Pt(-999.0, 0.0)))
        assertEquals(Rect(100.0, 214.0, 200.0, min), InteractionController.screenshotResizeRect(start, HandleId.T, Pt(0.0, 999.0)))
        assertEquals(Rect(100.0, 100.0, 200.0, min), InteractionController.screenshotResizeRect(start, HandleId.B, Pt(0.0, -999.0)))
    }

    @Test fun movingKeepsTheAdjustedSize() {
        assertEquals(Rect(130.0, 80.0, 200.0, 120.0), InteractionController.screenshotMoveRect(start, Pt(140.0, 150.0), Pt(170.0, 130.0)))
        assertEquals(start, InteractionController.screenshotMoveRect(start, Pt(40.0, 50.0), Pt(40.0, 50.0)))
    }
}
