package com.xnotes.canvas

import com.xnotes.core.FakeSurfaceFactory
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.core.model.Stroke
import com.xnotes.core.room.OmitCut
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Omission markers offer both a show/hide chevron and a remove × button in view. */
class OmissionControlsTest {

    @Test fun markerOffersToggleAndRemoveButtonsInBothStates() {
        val stroke = Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), listOf(Sample(50.0, 170.0, 1.0), Sample(90.0, 170.0, 1.0)))
        val page = Page(200.0, 400.0, mutableListOf(stroke))
        OmitCut.omit(page, 120.0, 220.0, marker = 10.0)!!
        val state = CanvasState(Document(mutableListOf(page)), FakeSurfaceFactory(), Palette.DEFAULT).apply {
            viewportW = 800
            viewportH = 1200
            relayout()
        }
        val controls = OmissionControls(state)
        val collapsed = controls.buttons()
        assertEquals(2, collapsed.size)
        assertEquals(setOf(OmissionControls.Action.TOGGLE_REVEAL, OmissionControls.Action.RESTORE), collapsed.map { it.action }.toSet())
        assertTrue(collapsed.all { controls.buttonAt(it.center) != null })
        for (button in collapsed) assertNotNull(controls.buttonAt(button.center))

        OmitCut.reveal(page, page.rooms.single())!!
        state.relayout()
        val revealed = controls.buttons()
        assertEquals(2, revealed.size)
        assertTrue(revealed.all { it.room.revealed })
        // The two controls don't overlap one another.
        val centers = revealed.map { it.center }
        assertTrue(centers[0].distanceTo(centers[1]) > 20.0)
        assertEquals(centers[0].y, centers[1].y, 1e-9)
    }
}
