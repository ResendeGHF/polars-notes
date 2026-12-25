package com.xnotes.canvas

import com.xnotes.core.FakeSurfaceFactory
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Pt
import com.xnotes.core.history.History
import com.xnotes.core.links.DocLink
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.Stroke
import com.xnotes.core.shapes.ShapeKind
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** A stroke or shape selected on a paged note can take or clear a website / in-note coordinate link. */
class ItemLinkControllerTest {

    private class Fixture(
        val state: CanvasState,
        val controller: InteractionController,
        val linkChanges: () -> Int,
    )

    private fun setup(): Fixture {
        val doc = Document(mutableListOf(Page(600.0, 900.0)))
        val state = CanvasState(doc, FakeSurfaceFactory(), Palette.DEFAULT).apply {
            viewportW = 800
            viewportH = 1000
            relayout()
        }
        var changes = 0
        val controller = InteractionController(
            state, History(), FakeTextMeasurer(),
            requestRender = {},
            onContentChanged = { changes++ },
        )
        return Fixture(state, controller, { changes })
    }

    @Test fun aSelectedStrokeAndShapeCanTakeWebsiteAndCoordinateLinks() {
        val f = setup()
        val page = f.state.document.pages[0]
        val stroke = Stroke(
            Tool.PEN, ToolDefaults.configFor(Tool.PEN),
            mutableListOf(Sample(10.0, 10.0, 1.0), Sample(60.0, 10.0, 1.0)),
        )
        val shape = ShapeItem(ShapeKind.RECTANGLE, Pt(10.0, 100.0), Pt(120.0, 180.0), Rgba(0, 0, 0, 255))
        page.items.addAll(listOf(stroke, shape))

        f.controller.selectSingle(0, stroke)
        assertSame(stroke, f.controller.singleSelectedItem())
        assertNull(stroke.link)
        val point = DocLink.point(1, 44.5, 66.25)
        f.controller.setSelectedLink(point)
        assertEquals(point, stroke.link)
        assertTrue(f.state.document.dirty)
        assertEquals(1, f.linkChanges())
        // Setting the same target again does not schedule another save.
        f.controller.setSelectedLink(point)
        assertEquals(1, f.linkChanges())

        val web = "https://example.com/a?b=1"
        f.controller.selectSingle(0, shape)
        assertSame(shape, f.controller.singleSelectedItem())
        f.controller.setSelectedLink(web)
        assertEquals(web, shape.link)
        assertEquals(2, f.linkChanges())
        f.controller.setSelectedLink(null)
        assertNull(shape.link)
        assertEquals(3, f.linkChanges())
        // The stroke kept its own link untouched.
        assertEquals(point, stroke.link)
    }
}
