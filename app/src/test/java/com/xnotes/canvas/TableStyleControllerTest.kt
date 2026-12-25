package com.xnotes.canvas

import com.xnotes.core.FakeSurfaceFactory
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Rect
import com.xnotes.core.history.History
import com.xnotes.core.model.BoxStyle
import com.xnotes.core.model.CellStyle
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.Stroke
import com.xnotes.core.model.TableItem
import com.xnotes.core.model.TableLines
import com.xnotes.core.model.TableLook
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TableStyleControllerTest {
    private class Fixture(val state: CanvasState, val controller: InteractionController, val history: History)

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

    @Test fun tableLookPreviewsThenCommitsAsOneUndoStep() {
        val f = setup()
        val table = TableItem.create(Rect(20.0, 30.0, 300.0, 200.0), 3, 3, Rgba(0, 0, 0, 255)).also {
            it.setCell(0, 0, "42")
        }
        f.state.document.pages[0].items.add(table)
        f.controller.selectSingle(0, table)
        val before = TableLook.of(table)
        assertEquals(before, f.controller.selectionTableLook())
        assertTrue(f.controller.selectionOnlyTables())

        val frame = BoxStyle(fill = Rgba(255, 241, 150, 255), border = Rgba(0, 0, 0, 255), borderWidth = 2.0, corner = 8.0)
        val preview = before.copy(width = 4.0, box = frame)
        f.controller.restyleSelectionTables(preview = true) { preview }
        assertEquals(preview, TableLook.of(table))
        assertFalse(f.history.canUndo)

        val settled = preview.copy(lines = TableLines(dashed = true, neon = true, neonStrength = 0.5))
        f.controller.restyleSelectionTables(preview = false) { settled }
        assertEquals(settled, TableLook.of(table))
        assertTrue(f.history.canUndo)
        assertEquals("42", table.cell(0, 0))

        f.history.undo()
        assertEquals(before, TableLook.of(table))
        f.history.redo()
        assertEquals(settled, TableLook.of(table))
    }

    @Test fun cellStylesRestyleAndUndoWhileKeepingCellText() {
        val f = setup()
        val table = TableItem.create(Rect(20.0, 30.0, 300.0, 200.0), 2, 2, Rgba(0, 0, 0, 255)).also {
            it.setCell(0, 0, "1/2")
            it.setCell(1, 1, "3.14")
        }
        f.state.document.pages[0].items.add(table)
        f.controller.selectSingle(0, table)
        assertNull("with no rows or columns picked there is no cell style popup", f.controller.selectionTableCells())

        val fill = Rgba(255, 220, 0, 255)
        f.controller.restyleSelectionCells(preview = true) { it.copy(fill = fill) }
        assertEquals(fill, table.cellStyles[0 to 0]?.fill)
        assertFalse(f.history.canUndo)
        f.controller.restyleSelectionCells(preview = false) { it.copy(border = Rgba(0, 0, 255, 255), borderWidth = 2.0) }
        assertEquals(fill, table.cellStyles[0 to 0]?.fill)
        assertEquals(Rgba(0, 0, 255, 255), table.cellStyles[1 to 1]?.border)
        assertEquals("1/2", table.cell(0, 0))
        assertEquals("3.14", table.cell(1, 1))
        assertTrue(f.history.canUndo)

        f.history.undo()
        assertTrue(table.cellStyles.isEmpty())
        assertEquals("1/2", table.cell(0, 0))
        f.history.redo()
        assertEquals(fill, table.cellStyles[0 to 0]?.fill)
    }

    @Test fun selectionOnlyTablesIsFalseForMixedSelection() {
        val f = setup()
        val table = TableItem.create(Rect(20.0, 30.0, 200.0, 120.0), 2, 2, Rgba(0, 0, 0, 255))
        val stroke = Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), mutableListOf(Sample(10.0, 10.0, 1.0)))
        f.state.document.pages[0].items.addAll(listOf(table, stroke))
        f.controller.selectAll()
        assertFalse(f.controller.selectionOnlyTables())
        assertTrue(f.controller.selectionTableLook() != null)
        // selectionTableCells is null without picked rows/columns and for a mixed selection.
        assertNull(f.controller.selectionTableCells())
    }
}
