package com.xnotes.canvas

import com.xnotes.core.FakeSurfaceFactory
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.history.History
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.StickyNoteItem
import com.xnotes.core.tools.Tool
import com.xnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hold-to-snap inside an expanded sticky must stay in the note's note-local ink. */
class StickyShapeSnapTest {

    private fun setup(): Triple<CanvasState, InteractionController, StickyNoteItem> {
        val sticky = StickyNoteItem(Rect(50.0, 50.0, 300.0, 300.0), measurer = FakeTextMeasurer())
        val page = Page(400.0, 800.0, mutableListOf(sticky))
        val state = CanvasState(Document(mutableListOf(page)), FakeSurfaceFactory(), Palette.DEFAULT).apply {
            viewportW = 800
            viewportH = 1000
            relayout()
        }
        // Leave hold-to-snap's real looper timer off; the test fires the dwell seam directly.
        val controller = InteractionController(state, History(), FakeTextMeasurer(), requestRender = {})
        controller.setTool(Tool.PEN)
        return Triple(state, controller, sticky)
    }

    private fun rectanglePoints(left: Double, top: Double, right: Double, bottom: Double): List<Pt> {
        val corners = listOf(
            Pt(left, top), Pt(right, top), Pt(right, bottom), Pt(left, bottom), Pt(left, top),
        )
        val out = ArrayList<Pt>()
        val perEdge = 16
        for (e in 0 until 4) {
            val a = corners[e]
            val b = corners[e + 1]
            for (i in 0 until perEdge) {
                val t = i.toDouble() / perEdge
                out.add(Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
            }
        }
        out.add(corners.first())
        return out
    }

    @Test fun heldStrokeInsideStickySnapsIntoNoteLocalInkNotThePage() {
        val (state, controller, sticky) = setup()
        val points = rectanglePoints(100.0, 100.0, 200.0, 180.0)
        assertTrue(controller.beginDrawForTest(0, points.first(), 0.5, Tool.PEN, 0L))
        var t = 16L
        for (p in points.drop(1).dropLast(1)) {
            controller.addDrawPointForTest(0, p, 0.5, t)
            t += 16L
        }
        controller.addDrawPointForTest(0, points.last(), 0.5, t, force = true)
        controller.snapLiveStrokeForTest()

        // Nothing was added to the page itself (no floating ShapeItem on the background).
        val page = state.document.pages[0]
        assertEquals(listOf(sticky), page.items)
        assertFalse(page.items.any { it is ShapeItem })

        // The snapped rectangle became a clean note-local rectangle stroke inside the sticky.
        assertEquals(1, sticky.ink.size)
        val ink = sticky.ink.single()
        assertTrue(ink.sampleCount >= 4)
        assertTrue("ink must be note-local", ink.samples.all { it.x in 0.0..300.0 && it.y in 0.0..300.0 })
        val xs = ink.samples.map { it.x }
        val ys = ink.samples.map { it.y }
        assertEquals(50.0, xs.min(), 6.0)
        assertEquals(150.0, xs.max(), 6.0)
        assertEquals(50.0, ys.min(), 6.0)
        assertEquals(130.0, ys.max(), 6.0)

        // One undo removes the snapped shape from the note and leaves the note itself.
        controller.history.undo()
        assertTrue(sticky.ink.isEmpty())
        assertEquals(listOf(sticky), page.items)
    }
}
