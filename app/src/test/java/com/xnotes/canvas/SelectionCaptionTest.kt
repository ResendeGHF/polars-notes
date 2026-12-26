package com.xnotes.canvas

import com.xnotes.core.FakeSurfaceFactory
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Pt
import com.xnotes.core.history.History
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.TextItem
import com.xnotes.core.shapes.ShapeKind
import com.xnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Add/edit caption groups an image or shape with its text box; the pair acts as one for link/label/caption. */
class SelectionCaptionTest {

    private fun setup(vararg items: com.xnotes.core.model.CanvasItem): Pair<CanvasState, InteractionController> {
        val doc = Document(mutableListOf(Page(600.0, 900.0, items.toMutableList())))
        val state = CanvasState(doc, FakeSurfaceFactory(), Palette.DEFAULT).apply {
            viewportW = 800
            viewportH = 1000
            relayout()
        }
        val history = History()
        val controller = InteractionController(state, history, FakeTextMeasurer(), requestRender = {})
        controller.flowText = FlowTextController(
            state, history,
            flow = { state.document.flow },
            frame = { null },
            slotHeight = { 10.0 },
            onChanged = {}, onFlushed = {}, onSessionChanged = {}, onViewChanged = {}, requestRender = {},
        )
        return state to controller
    }

    private fun shape(): ShapeItem =
        ShapeItem(ShapeKind.RECTANGLE, Pt(40.0, 60.0), Pt(200.0, 150.0), Rgba(0, 0, 0, 255))

    @Test fun aNewCaptionIsCentredUnderTheItemAndJoinsItsGroup() {
        val box = shape()
        val (state, controller) = setup(box)
        val page = state.document.pages[0]
        controller.selectSingle(0, box)
        assertTrue(controller.canCaptionSelection())
        assertFalse(controller.selectionHasCaption())

        controller.captionSelection()
        assertTrue(controller.isEditingText)
        controller.flowText!!.applyReplace(controller.flowText!!.selection, "Figure 1")
        controller.commitTextEdit()

        val caption = page.items.filterIsInstance<TextItem>().single()
        assertEquals("Figure 1", caption.text)
        assertNotNull("caption joins the item's group", box.group)
        assertEquals(box.group, caption.group)
        assertEquals(com.xnotes.core.text.ParaAlign.CENTER, caption.flow.paragraphs.first().align)

        // Selecting the page selects both members; they act as one item for caption, link and label.
        controller.selectAll()
        assertTrue(controller.selectionHasCaption())
        assertTrue(controller.canCaptionSelection())
        assertSame(box, controller.singleSelectedItem())
        assertTrue(controller.canLabelSelection())
        controller.setSelectedLink("https://example.com")
        assertEquals("https://example.com", box.link)
        assertEquals(null, caption.link)
    }

    @Test fun captionActionEditsTheExistingCaptionInsteadOfAddingAnother() {
        val box = shape()
        val (state, controller) = setup(box)
        val page = state.document.pages[0]
        controller.selectSingle(0, box)
        controller.captionSelection()
        controller.flowText!!.applyReplace(controller.flowText!!.selection, "First")
        controller.commitTextEdit()
        controller.selectAll()

        controller.captionSelection()
        assertTrue(controller.isEditingText)
        controller.flowText!!.selectAll()
        controller.flowText!!.applyReplace(controller.flowText!!.selection, "Second")
        controller.commitTextEdit()

        val caption = page.items.filterIsInstance<TextItem>().single()
        assertEquals("Second", caption.text)
        assertEquals(2, page.items.size)
    }
}
