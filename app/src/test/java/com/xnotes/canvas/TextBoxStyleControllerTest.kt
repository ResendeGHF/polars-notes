package com.xnotes.canvas

import com.xnotes.core.FakeSurfaceFactory
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.history.History
import com.xnotes.core.model.BoxDefaults
import com.xnotes.core.model.BoxStyle
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.Stroke
import com.xnotes.core.model.TextItem
import com.xnotes.core.pal.FontFace
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextBoxStyleControllerTest {
    private class Fixture(
        val state: CanvasState,
        val controller: InteractionController,
        val history: History,
    )

    private fun setup(): Fixture {
        val doc = Document(mutableListOf(Page(600.0, 900.0)))
        val state = CanvasState(doc, FakeSurfaceFactory(), Palette.DEFAULT).apply {
            viewportW = 800
            viewportH = 1000
            relayout()
        }
        val history = History()
        return Fixture(state, InteractionController(state, history, FakeTextMeasurer(), requestRender = {}), history)
    }

    @Test fun convertedTextBoxesUseTheTextBoxDefaults() {
        val f = setup()
        val page = f.state.document.pages[0]
        val stroke = Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), mutableListOf(Sample(10.0, 10.0, 1.0), Sample(40.0, 10.0, 1.0)))
        page.items.add(stroke)
        val box = BoxStyle(fill = Rgba(255, 241, 150, 255), border = Rgba(0, 0, 0, 255), borderWidth = 2.0, corner = 8.0)
        f.controller.boxDefaults = BoxDefaults(face = FontFace.SERIF, sizePt = 20.0, color = Rgba(9, 8, 7, 255), box = box)
        f.controller.inkColor = Rgba(1, 2, 3, 255)
        f.controller.replaceInkWithText(InteractionController.InkSelection(0, listOf(stroke), stroke.bounds()), "note")
        val item = page.items.single() as TextItem
        assertEquals(FontFace.SERIF, item.face)
        assertEquals(20.0, item.pointSize, 0.0)
        assertEquals(Rgba(1, 2, 3, 255), item.rgba)
        assertEquals(box, item.box)
    }

    @Test fun restyleSelectedBoxPreviewsThenCommitsOneUndoStep() {
        val f = setup()
        val page = f.state.document.pages[0]
        val item = TextItem(com.xnotes.core.geometry.Pt(10.0, 20.0), 180.0, text = "box", rgba = Rgba(0, 0, 0, 255), pointSize = 14.0, face = FontFace.SANS, measurer = FakeTextMeasurer())
        page.items.add(item)
        f.controller.selectSingle(0, item)
        val first = BoxStyle(fill = Rgba(255, 241, 150, 255))
        val settled = first.copy(border = Rgba(0, 0, 0, 255), borderWidth = 1.5, corner = 8.0)

        f.controller.restyleSelectedBox(first, preview = true)
        assertEquals(first, item.box)
        assertFalse(f.history.canUndo)

        f.controller.restyleSelectedBox(settled, preview = false)
        assertEquals(settled, item.box)
        assertTrue(f.history.canUndo)

        f.history.undo()
        assertEquals(BoxStyle.NONE, item.box)
        f.history.redo()
        assertEquals(settled, item.box)
    }

    @Test fun restyleSelectedBoxIgnoresASelectionWithNoTextBox() {
        val f = setup()
        val page = f.state.document.pages[0]
        val stroke = Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), mutableListOf(Sample(10.0, 10.0, 1.0)))
        page.items.add(stroke)
        f.controller.selectSingle(0, stroke)
        f.controller.restyleSelectedBox(BoxStyle(fill = Rgba(255, 0, 0, 255)))
        assertFalse(f.history.canUndo)
    }
}
