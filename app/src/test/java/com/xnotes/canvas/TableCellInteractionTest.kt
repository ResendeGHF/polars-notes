package com.xnotes.canvas

import com.xnotes.core.FakeSurfaceFactory
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.history.History
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.Stroke
import com.xnotes.core.model.TableItem
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Inline table-cell typing and automatic handwriting-in-cell triggers. */
class TableCellInteractionTest {
    private class Fixture(
        val state: CanvasState,
        val controller: InteractionController,
        val history: History,
        val table: TableItem?,
    ) {
        fun vp(local: Pt): Pt = state.contentToViewport(state.fromPageSpace(0, local))
    }

    private fun setup(withTable: Boolean = true): Fixture {
        val doc = Document(mutableListOf(Page(600.0, 900.0)))
        val state = CanvasState(doc, FakeSurfaceFactory(), Palette.DEFAULT).apply {
            viewportW = 800
            viewportH = 1000
            relayout()
        }
        val history = History()
        val controller = InteractionController(state, history, FakeTextMeasurer(), requestRender = {})
        controller.setTool(Tool.PEN)
        val table = if (withTable) {
            TableItem.create(Rect(50.0, 50.0, 300.0, 180.0), 3, 3, Rgba(0, 0, 0, 255)).also {
                it.setCell(0, 0, "A1")
                it.setCell(1, 1, "B2")
                state.document.pages[0].items.add(it)
            }
        } else null
        return Fixture(state, controller, history, table)
    }

    private fun stroke(vararg points: Pt): Stroke {
        val s = Stroke(
            Tool.PEN, ToolDefaults.configFor(Tool.PEN),
            points.mapTo(mutableListOf()) { Sample(it.x, it.y, 1.0) },
        )
        s.finished = true
        return s
    }

    @Test fun cellHitTestSkipsBordersLockedAndOmittedTables() {
        val f = setup()
        val table = f.table!!
        assertEquals(TableCellRef(0, table, 1, 2), f.controller.tableCellAt(0, Pt(300.0, 140.0)))
        assertNull("outside the table", f.controller.tableCellAt(0, Pt(30.0, 30.0)))
        assertNull("on the outer frame", f.controller.tableCellAt(0, Pt(300.0, 50.0)))
        table.locked = true
        assertNull("locked", f.controller.tableCellAt(0, Pt(300.0, 140.0)))
        table.locked = false
        table.omittedBy = 1
        assertNull("omitted", f.controller.tableCellAt(0, Pt(300.0, 140.0)))
    }

    @Test fun inlineCellEditUpdatesLiveCommitsAndUndoesAsOneStep() {
        val f = setup()
        val starts = mutableListOf<EditingField?>()
        val ends = mutableListOf<Unit>()
        val c = InteractionController(
            f.state, f.history, FakeTextMeasurer(), requestRender = {},
            onTextEditStart = { starts += it }, onTextEditEnd = { ends += Unit },
        )
        c.setTool(Tool.PEN)
        val ref = c.tableCellAt(0, Pt(300.0, 140.0))!!
        c.startTableCellEditing(ref)
        assertTrue(c.isEditingText)
        assertEquals(1, starts.size)
        assertEquals(Triple(f.table, 1, 2), c.editingTableTarget())
        assertNotNull(f.table!!.editingCell)
        val field = c.editingField()!!
        assertTrue(field.singleLine)
        assertTrue(field.session > 0L)
        assertEquals("", field.text)
        assertEquals(88.0, field.width, 1e-9)
        assertEquals(com.xnotes.core.pal.HAlign.RIGHT, field.align)

        c.updateEditingText("hello")
        assertEquals("hello", f.table.cell(2, 1))
        assertEquals("hello", c.editingField()!!.text)
        assertFalse("typing stays live until commit", f.history.canUndo)

        c.commitTextEdit()
        assertFalse(c.isEditingText)
        assertNull(f.table.editingCell)
        assertEquals("hello", f.table.cell(2, 1))
        assertTrue(f.history.canUndo)
        assertEquals(1, ends.size)

        f.history.undo()
        assertEquals("", f.table.cell(2, 1))
        f.history.redo()
        assertEquals("hello", f.table.cell(2, 1))
    }

    @Test fun committingAnUnchangedCellAddsNoUndoStep() {
        val f = setup()
        val c = f.controller
        c.startTableCellEditing(c.tableCellAt(0, Pt(100.0, 80.0))!!)
        c.commitTextEdit()
        assertFalse(f.history.canUndo)
        assertFalse(c.isEditingText)
        assertEquals("A1", f.table!!.cell(0, 0))
    }

    @Test fun openingAnotherCellCommitsThePreviousAndStartsANewSession() {
        val f = setup()
        val c = f.controller
        c.startTableCellEditing(c.tableCellAt(0, Pt(100.0, 80.0))!!)
        val firstSession = c.editingField()!!.session
        c.updateEditingText("changed")
        val next = c.tableCellAt(0, Pt(300.0, 140.0))!!
        c.startTableCellEditing(next)
        assertEquals("changed", f.table!!.cell(0, 0))
        assertEquals(Triple(f.table, 1, 2), c.editingTableTarget())
        assertEquals("", c.editingField()!!.text)
        assertTrue(c.editingField()!!.session > firstSession)
        assertTrue(f.history.canUndo)
    }

    @Test fun toolSwitchCommitsTheCellEdit() {
        val f = setup()
        val c = f.controller
        c.startTableCellEditing(c.tableCellAt(0, Pt(100.0, 80.0))!!)
        c.updateEditingText("saved")
        c.setTool(Tool.ERASER)
        assertFalse(c.isEditingText)
        assertEquals("saved", f.table!!.cell(0, 0))
        assertTrue(f.history.canUndo)
    }

    @Test fun lockedTableCannotStartCellEditing() {
        val f = setup()
        val table = f.table!!
        table.locked = true
        f.controller.startTableCellEditing(TableCellRef(0, table, 0, 0))
        assertFalse(f.controller.isEditingText)
    }

    @Test fun stylusTapInCellWritesDotInsteadOfOpeningEditor() {
        val f = setup()
        val c = f.controller
        val at = f.vp(Pt(300.0, 140.0))
        assertTrue(c.tryOnyxPenDown(at.x, at.y, 0.5, 1000L))
        c.onyxPenUp(at.x, at.y, 0.5, 1010L)
        assertFalse("a stylus tap must not enter cell edit mode", c.isEditingText)
        assertNull(c.editingTableTarget())
        assertNull(f.table!!.editingCell)
        // The tap became an ink dot in the cell rather than a keyboard edit.
        val strokes = f.state.document.pages[0].items.filterIsInstance<Stroke>()
        assertEquals(1, strokes.size)
        assertTrue(f.table.rect.contains(strokes.single().bounds().center))
    }

    @Test fun openingAnotherCellCommitsPreviousThroughControllerUpdate() {
        val f = setup()
        val c = f.controller
        c.startTableCellEditing(c.tableCellAt(0, Pt(300.0, 140.0))!!)
        // Off-diagonal cell must be the one hidden while editing.
        assertEquals(2 to 1, f.table!!.editingCell)
        c.updateEditingText("typed")
        assertEquals("typed", f.table.cell(2, 1))
        val other = c.tableCellAt(0, Pt(100.0, 80.0))!!
        c.startTableCellEditing(other)
        assertEquals("typed", f.table.cell(2, 1))
        assertEquals(Triple(f.table, 0, 0), c.editingTableTarget())
        assertEquals(0 to 0, f.table.editingCell)
        assertTrue(f.table.editingCell != (2 to 1))
        assertTrue(f.history.canUndo)
    }

    @Test fun inkStrokeInsideACellReportsThatCellOnly() {
        val f = setup()
        val events = mutableListOf<Triple<Int, Pair<Int, Int>, Stroke>>()
        f.controller.onTableCellInk = { page, table, row, col, s ->
            assertTrue(table === f.table)
            events += Triple(page, row to col, s)
            true
        }
        val a = f.vp(Pt(280.0, 130.0))
        val b = f.vp(Pt(288.0, 140.0))
        val end = f.vp(Pt(320.0, 150.0))
        assertTrue(f.controller.tryOnyxPenDown(a.x, a.y, 0.5, 1000L))
        assertTrue(f.controller.isDrawingStroke)
        f.controller.onyxPenMove(b.x, b.y, 0.5, 1020L)
        f.controller.onyxPenUp(end.x, end.y, 0.5, 1040L)
        assertFalse(f.controller.isDrawingStroke)
        assertEquals(1, events.size)
        assertEquals(0, events[0].first)
        assertEquals(1 to 2, events[0].second)
        assertTrue(f.state.document.pages[0].items.contains(events[0].third))
        assertFalse(f.controller.isEditingText)
    }

    @Test fun inkOutsideTablesReportsNothing() {
        val f = setup()
        var calls = 0
        f.controller.onTableCellInk = { _, _, _, _, _ -> calls++; true }
        val a = f.vp(Pt(420.0, 420.0))
        val b = f.vp(Pt(440.0, 430.0))
        assertTrue(f.controller.tryOnyxPenDown(a.x, a.y, 0.5, 1000L))
        f.controller.onyxPenMove(b.x, b.y, 0.5, 1020L)
        f.controller.onyxPenUp(b.x, b.y, 0.5, 1040L)
        assertEquals(0, calls)

        val none = setup(withTable = false)
        none.controller.onTableCellInk = { _, _, _, _, _ -> calls++; true }
        val c = none.vp(Pt(100.0, 100.0))
        val d = none.vp(Pt(120.0, 110.0))
        assertTrue(none.controller.tryOnyxPenDown(c.x, c.y, 0.5, 1000L))
        none.controller.onyxPenMove(d.x, d.y, 0.5, 1020L)
        none.controller.onyxPenUp(d.x, d.y, 0.5, 1040L)
        assertEquals(0, calls)
    }

    @Test fun aLongStrokeCrossingACellIsNotConsumedAsCellWriting() {
        val f = setup()
        var calls = 0
        f.controller.onTableCellInk = { _, _, _, _, _ -> calls++; true }
        // Bounds centre x=145 lands in column 0 (50..150), but only ~34% of the 290px line is in the cell.
        val a = f.vp(Pt(0.0, 140.0))
        val b = f.vp(Pt(290.0, 140.0))
        assertTrue(f.controller.tryOnyxPenDown(a.x, a.y, 0.5, 1000L))
        f.controller.onyxPenMove(b.x, b.y, 0.5, 1020L)
        f.controller.onyxPenUp(b.x, b.y, 0.5, 1040L)
        assertEquals(0, calls)
    }

    @Test fun highlighterInCellNeverReportsHandwriting() {
        val f = setup()
        var calls = 0
        f.controller.onTableCellInk = { _, _, _, _, _ -> calls++; true }
        f.controller.setTool(Tool.HIGHLIGHTER)
        val a = f.vp(Pt(280.0, 130.0))
        val b = f.vp(Pt(300.0, 140.0))
        assertTrue(f.controller.tryOnyxPenDown(a.x, a.y, 0.5, 1000L))
        f.controller.onyxPenMove(b.x, b.y, 0.5, 1020L)
        f.controller.onyxPenUp(b.x, b.y, 0.5, 1040L)
        assertEquals(0, calls)
    }

    @Test fun adoptingRecognizedCellValuesErasesItsStrokesInOneUndoableEdit() {
        val f = setup()
        val page = f.state.document.pages[0]
        val table = f.table!!
        val first = stroke(Pt(280.0, 130.0), Pt(300.0, 145.0))
        val second = stroke(Pt(310.0, 132.0), Pt(330.0, 146.0))
        val outside = stroke(Pt(420.0, 420.0), Pt(440.0, 430.0))
        page.items.addAll(listOf(first, second, outside))

        f.controller.adoptTableCellValues(page, table, mapOf((2 to 1) to "7"), listOf(first, second))
        assertEquals("7", table.cell(2, 1))
        assertFalse(page.items.contains(first))
        assertFalse(page.items.contains(second))
        assertTrue("strokes outside the cell stay", page.items.contains(outside))
        assertTrue(f.history.canUndo)

        f.history.undo()
        assertEquals("", table.cell(2, 1))
        assertTrue(page.items.contains(first))
        assertTrue(page.items.contains(second))
        assertTrue(page.items.contains(outside))

        f.history.redo()
        assertEquals("7", table.cell(2, 1))
        assertFalse(page.items.contains(first))
        assertTrue(page.items.contains(outside))
    }

    @Test fun adoptedCellTextTakesItsOwnStrokesColourAndUndoRestoresIt() {
        val f = setup()
        val page = f.state.document.pages[0]
        val table = f.table!!
        val red = Rgba(220, 40, 40, 255)
        val blue = Rgba(40, 90, 230, 255)
        val right = Stroke(
            Tool.PEN, ToolDefaults.configFor(Tool.PEN).copy(rgba = red),
            mutableListOf(Sample(280.0, 130.0, 1.0), Sample(300.0, 145.0, 1.0)),
        ).also { it.finished = true }
        val left = Stroke(
            Tool.PEN, ToolDefaults.configFor(Tool.PEN).copy(rgba = blue),
            mutableListOf(Sample(70.0, 70.0, 1.0), Sample(120.0, 85.0, 1.0)),
        ).also { it.finished = true }
        page.items.addAll(listOf(right, left))

        f.controller.adoptTableCellValues(page, table, mapOf((2 to 1) to "7", (0 to 0) to "8"), listOf(right, left))
        assertEquals(red, table.cellTextColor(1, 2))
        assertEquals(blue, table.cellTextColor(0, 0))
        assertEquals(TableItem.DEFAULT_CELL_TEXT, table.cellTextColor(1, 1))

        f.history.undo()
        assertEquals("", table.cell(2, 1))
        assertEquals("A1", table.cell(0, 0))
        assertTrue(table.cellTextColors.isEmpty())
        assertTrue(page.items.contains(right))
        assertTrue(page.items.contains(left))

        f.history.redo()
        assertEquals(red, table.cellTextColor(1, 2))
        assertEquals(blue, table.cellTextColor(0, 0))
    }

    @Test fun keyboardCellEntryIsWhiteAndUndoRestoresConvertedColour() {
        val f = setup()
        val c = InteractionController(f.state, f.history, FakeTextMeasurer(), requestRender = {})
        c.setTool(Tool.PEN)
        val table = f.table!!
        val red = Rgba(220, 40, 40, 255)
        table.setCell(2, 1, "7")
        table.setCellTextColor(1, 2, red)

        c.startTableCellEditing(c.tableCellAt(0, Pt(300.0, 140.0))!!)
        assertEquals(red, c.editingField()!!.rgba)
        c.updateEditingText("8")
        assertEquals("8", table.cell(2, 1))
        assertEquals(TableItem.DEFAULT_CELL_TEXT, table.cellTextColor(1, 2))
        assertEquals(TableItem.DEFAULT_CELL_TEXT, c.editingField()!!.rgba)
        c.commitTextEdit()
        assertEquals(TableItem.DEFAULT_CELL_TEXT, table.cellTextColor(1, 2))

        f.history.undo()
        assertEquals("7", table.cell(2, 1))
        assertEquals(red, table.cellTextColor(1, 2))
        f.history.redo()
        assertEquals("8", table.cell(2, 1))
        assertEquals(TableItem.DEFAULT_CELL_TEXT, table.cellTextColor(1, 2))
    }

    @Test fun keyboardTableDialogResetsOnlyChangedCellsToWhite() {
        val f = setup()
        val table = f.table!!
        val red = Rgba(220, 40, 40, 255)
        val blue = Rgba(40, 90, 230, 255)
        table.setCell(0, 0, "A1")
        table.setCell(1, 1, "B2")
        table.setCellTextColor(0, 0, red)
        table.setCellTextColor(1, 1, blue)
        f.controller.selectSingle(0, table)

        f.controller.setSelectedTableCells(
            listOf(
                listOf("A2", "", ""),
                listOf("", "B2", ""),
                listOf("", "", ""),
            ),
        )
        assertEquals("A2", table.cell(0, 0))
        assertEquals("B2", table.cell(1, 1))
        assertEquals(TableItem.DEFAULT_CELL_TEXT, table.cellTextColor(0, 0))
        assertEquals(blue, table.cellTextColor(1, 1))

        f.history.undo()
        assertEquals("A1", table.cell(0, 0))
        assertEquals(red, table.cellTextColor(0, 0))
        assertEquals(blue, table.cellTextColor(1, 1))
    }
}
