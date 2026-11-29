package com.xnotes.canvas

import com.xnotes.core.FakeSurfaceFactory
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.history.History
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.core.model.Stroke
import com.xnotes.core.tools.Tool
import com.xnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Motion predictions are display-only: a predicted tip shown mid-stroke must never
 * reach the committed stroke, even if the pen lifts before real samples overwrite it.
 *
 * Driven through the public Onyx entry points (primitives only, no MotionEvent) so
 * the same commit path the predictor feeds is exercised off-device.
 */
class PredictedTipNeverCommitsTest {
    private fun setup(): Pair<CanvasState, InteractionController> {
        val doc = Document(mutableListOf(Page(400.0, 800.0)))
        val st = CanvasState(doc, FakeSurfaceFactory(), Palette.DEFAULT).apply {
            viewportW = 800
            viewportH = 1000
            relayout()
        }
        val c = InteractionController(st, History(), FakeTextMeasurer(), requestRender = {})
        c.setTool(Tool.PEN)
        return st to c
    }

    @Test fun predictedTipDoesNotBakeIntoCommit() {
        val (st, c) = setup()
        // Viewport (400,300) maps to page content (200,200): the page is centered in
        // the 800x1000 viewport (origin (200,100) at zoom 1).
        assertTrue(c.tryOnyxPenDown(400.0, 300.0, 0.5, 1000L))
        // A real move, then a wildly wrong on-page prediction shown as the tip.
        c.onyxPenMove(410.0, 300.0, 0.5, 1016L)
        c.showPredictedTip(550.0, 850.0, 0.5, 1024L)
        c.onyxPenUp(412.0, 300.0, 0.5, 1032L)

        val items = st.document.pages[0].items
        assertEquals(1, items.size)
        val stroke = items[0] as Stroke
        assertTrue(stroke.sampleCount in 1..12)
        // Every committed sample sits near the real nib; the (350,750) guess is gone.
        for (i in 0 until stroke.sampleCount) {
            assertTrue("x[${stroke.xAt(i)}] baked a prediction", stroke.xAt(i) < 400.0)
            assertTrue("y[${stroke.yAt(i)}] baked a prediction", stroke.yAt(i) < 400.0)
        }
        // The tip slot itself is dropped at lift, so cached geometry can never
        // include the guess either — the commit paints exactly what was committed.
        assertEquals(null, stroke.tip)
    }

    @Test fun predictionOffPageIsIgnored() {
        val (_, c) = setup()
        assertTrue(c.tryOnyxPenDown(400.0, 300.0, 0.5, 1000L))
        // Off the page entirely: no tip, no crash.
        c.showPredictedTip(5000.0, 5000.0, 0.5, 1016L)
        c.onyxPenUp(410.0, 300.0, 0.5, 1032L)
    }

    @Test fun predictionClampedToOneFrame() {
        val (st, c) = setup()
        assertTrue(c.tryOnyxPenDown(400.0, 300.0, 0.5, 1000L))
        c.onyxPenMove(410.0, 300.0, 0.5, 1016L)
        // Absurd jump to on-page (350,700): reined in to one frame of travel past the
        // last confirmed sample instead of slinging the tip across the page.
        c.showPredictedTip(550.0, 800.0, 0.5, 1024L)
        val tip = c.liveTipSnapshot()
        assertTrue(tip != null)
        val tipVp = st.contentToViewport(st.fromPageSpace(0, com.xnotes.core.geometry.Pt(tip!!.x, tip.y)))
        val dx = tipVp.x - 410.0
        val dy = tipVp.y - 300.0
        val d = kotlin.math.sqrt(dx * dx + dy * dy)
        assertTrue("unclamped prediction at $tipVp", d <= InteractionController.PREDICT_MAX_STEP_PX + 1.0)
        c.onyxPenUp(412.0, 300.0, 0.5, 1032L)
    }
}
