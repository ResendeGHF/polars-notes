package com.xnotes.core.model

import com.xnotes.core.FakeRenderer
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TableStyleTest {
    private fun table() = TableItem.create(Rect(0.0, 0.0, 300.0, 300.0), 3, 3, Rgba(0, 0, 0, 255)).also {
        it.setCell(0, 0, "A1")
        it.setCell(1, 2, "3.14")
    }

    @Test fun styledCellsFollowInsertedAndRemovedLinesWhileTextStays() {
        val t = table()
        val red = CellStyle(fill = Rgba(255, 0, 0, 255))
        val ringed = CellStyle(border = Rgba(0, 0, 255, 255), borderWidth = 2.5)
        t.setCellStyle(0, 0, red)
        t.setCellStyle(2, 1, ringed)
        assertEquals(mapOf((0 to 0) to red, (2 to 1) to ringed), t.cellStyles)
        t.insertColumn(0)
        t.removeRows(1..1)
        assertEquals(mapOf((0 to 1) to red, (1 to 2) to ringed), t.cellStyles)
        t.removeColumns(1..1)
        assertEquals(mapOf((1 to 1) to ringed), t.cellStyles)
        assertEquals(3, t.cols)
        assertEquals(2, t.rows)
    }

    @Test fun textCellsSurviveStructuralEditsAndSnapshots() {
        val t = table()
        val before = t.snapshotGeometry()
        t.box = BoxStyle(Rgba(1, 2, 3, 80), Rgba(4, 5, 6, 255), 2.0, 8.0)
        t.lines = TableLines(dashed = true, dashLength = 12.0, neon = true, neonStrength = 0.4)
        t.setCellStyle(1, 1, CellStyle(fill = Rgba(9, 8, 7, 255)))
        t.insertColumn(1)
        assertEquals("A1", t.cell(0, 0))
        assertEquals("3.14", t.cell(2, 2))
        t.restoreGeometry(before)
        assertEquals(3, t.cols)
        assertEquals("A1", t.cell(0, 0))
        assertEquals("3.14", t.cell(1, 2))
        assertEquals(BoxStyle.NONE, t.box)
        assertTrue(t.cellStyles.isEmpty())
        assertEquals(TableLines(), t.lines)
    }

    @Test fun textCellsKeepTheirRowAndColumnWhenALineIsInserted() {
        val t = table()
        t.insertColumn(0)
        t.insertRow(0)
        assertEquals("A1", t.cell(1, 1))
        assertEquals("3.14", t.cell(2, 3))
        t.removeColumns(0..0)
        t.removeRows(0..0)
        assertEquals("A1", t.cell(0, 0))
        assertEquals("3.14", t.cell(1, 2))
    }

    @Test fun frameFillBordersAndCellFillsPaintThenText() {
        val t = table()
        t.box = BoxStyle(fill = Rgba(250, 240, 150, 255), border = Rgba(20, 30, 40, 255), borderWidth = 3.0, corner = 6.0)
        t.setCellStyle(0, 0, CellStyle(fill = Rgba(255, 0, 0, 255)))
        val r = FakeRenderer()
        t.paint(r)
        assertTrue(r.ops.contains("fillPolygon"))
        assertTrue(r.ops.contains("fillRect"))
        assertTrue(r.ops.contains("strokePath"))
        val fills = r.ops.count { it == "fillRect" }
        assertEquals(1, fills)
        assertTrue(r.ops.contains("drawText"))
        assertTrue(t.paintBounds().w >= 300.0)
    }

    @Test fun neonGlowWidensPaintBounds() {
        val t = table()
        val plain = t.paintBounds()
        t.lines = TableLines(neon = true, neonStrength = 0.8)
        assertTrue(t.paintBounds().w > plain.w)
    }

    @Test fun tableLookRoundTripsThroughItem() {
        val t = table()
        val look = TableLook(
            4.0, BoxStyle(fill = Rgba(1, 2, 3, 64), corner = 8.0), TableLines(dashed = true, neon = true),
            headerRow = true, bandedRows = true, cellPadding = 9.0,
        )
        look.applyTo(t)
        assertEquals(look, TableLook.of(t))
    }

    @Test fun modernLookAppliesHeaderBandsAndPadding() {
        val t = table()
        val look = TableLook.modern()
        look.applyTo(t)
        assertTrue(t.headerRow)
        assertTrue(t.bandedRows)
        assertEquals(8.0, t.cellPadding, 1e-9)
        assertTrue(t.box.corner > 0.0)
        assertEquals(look, TableLook.of(t))
    }

    @Test fun modernTablePaintsBandsAndEditingCellSkipsItsText() {
        val t = table()
        TableLook.modern().applyTo(t)
        val r1 = FakeRenderer()
        t.paint(r1)
        assertTrue(r1.ops.contains("clipPolygon"))
        assertEquals("header plus one alternating body band", 2, r1.ops.count { it == "fillRect" })
        assertEquals(2, r1.ops.count { it == "drawText" })
        assertTrue(r1.clips.any { it.w < 300.0 && it.h < 100.0 })

        t.editingCell = 1 to 2
        val r2 = FakeRenderer()
        t.paint(r2)
        assertEquals(1, r2.ops.count { it == "drawText" })
    }

    @Test fun modernTableIsASolidOpaqueThemeSurface() {
        val t = table()
        TableLook.modern().applyTo(t)
        val r = FakeRenderer()
        t.paint(r)
        val look = TableVisualLook.current
        assertEquals("the rounded body paints the solid surface", listOf(look.surface), r.polygonFills)
        assertEquals("header then the alternating band", listOf(look.headerFill, look.bandFill), r.rectFills)
        assertTrue((r.polygonFills + r.rectFills).all { it.a == 255 })
        assertTrue("outer frame takes the accent edge", r.pathPens.any { it.color == look.outerBorder && it.color.a == 255 })
        assertTrue("separators take the solid separator shade", r.pathPens.any { it.color == look.separator && it.color.a == 255 })
    }

    @Test fun headerBandsAndPaddingAreSnapshotUndoState() {
        val t = table()
        val before = t.snapshotGeometry()
        t.headerRow = true
        t.bandedRows = true
        t.cellPadding = 11.0
        assertTrue(t.snapshotGeometry() != before)
        t.restoreGeometry(before)
        assertFalse(t.headerRow)
        assertFalse(t.bandedRows)
        assertEquals(TableItem.DEFAULT_CELL_PADDING, t.cellPadding, 1e-9)
    }

    @Test fun cellTextDefaultsToWhiteAndUsesPerCellColourWhenSet() {
        val t = TableItem.create(Rect(0.0, 0.0, 300.0, 300.0), 3, 3, Rgba(0, 0, 0, 255))
        t.setCell(0, 0, "typed")
        t.setCell(1, 0, "inked")
        t.setCellTextColor(0, 1, Rgba(220, 40, 40, 255))
        val r = FakeRenderer()
        t.paint(r)
        val byText = r.drawnTexts.associateBy { it.text }
        assertEquals(Rgba(255, 255, 255, 255), byText.getValue("typed").color)
        assertEquals(Rgba(220, 40, 40, 255), byText.getValue("inked").color)
        t.setCellTextColor(0, 1, null)
        assertEquals(TableItem.DEFAULT_CELL_TEXT, t.cellTextColor(1, 0))
        assertTrue(t.cellTextColors.isEmpty())
        t.setCellTextColor(9, 9, Rgba(1, 2, 3, 255))
        assertTrue("out-of-grid cell colour is ignored", t.cellTextColors.isEmpty())
    }

    @Test fun deepCopyKeepsFrameLinesAndCellStyles() {
        val t = table()
        t.box = BoxStyle(fill = Rgba(1, 2, 3, 255), border = Rgba(4, 5, 6, 255), borderWidth = 2.0, corner = 5.0)
        t.lines = TableLines(dashed = true, neon = true)
        t.headerRow = true
        t.bandedRows = true
        t.cellPadding = 8.0
        t.setCellStyle(0, 0, CellStyle(fill = Rgba(9, 9, 9, 255)))
        t.setCellTextColor(0, 0, Rgba(220, 40, 40, 255))
        val c = t.deepCopy(FakeTextMeasurer()) as TableItem
        assertEquals(t.box, c.box)
        assertEquals(t.lines, c.lines)
        assertTrue(c.headerRow)
        assertTrue(c.bandedRows)
        assertEquals(8.0, c.cellPadding, 1e-9)
        assertEquals(t.cellStyles, c.cellStyles)
        assertEquals(t.cellTextColors, c.cellTextColors)
        assertEquals(t.cellGrid(), c.cellGrid())
    }

    @Test fun bareTablePaintsASolidSurface() {
        val r = FakeRenderer()
        table().paint(r)
        assertEquals(listOf(TableVisualLook.current.surface), r.rectFills)
        assertEquals(255, r.rectFills.single().a)
        assertFalse(r.ops.contains("fillPolygon"))
    }
}

class TableCellLayoutTest {
    private fun table() = TableItem.create(Rect(0.0, 0.0, 300.0, 120.0), 3, 3, Rgba(0, 0, 0, 255))

    @Test fun everyCellUsesTheSameRightAlignmentIncludingHeader() {
        val t = table()
        t.headerRow = true
        t.setCell(0, 0, "A")
        t.setCell(1, 0, "1.25")
        t.setCell(0, 1, "Value")
        t.setCell(2, 2, "42")
        val r = FakeRenderer()
        t.paint(r)
        assertEquals(4, r.drawnTexts.size)
        assertTrue(r.drawnTexts.all { it.flags.hAlign == com.xnotes.core.pal.HAlign.RIGHT })
        assertTrue(r.drawnTexts.all { it.flags.wordWrap == false })
    }

    @Test fun longNumberShrinksToFitInsteadOfClipping() {
        val t = table()
        t.expressionsForTest()
        t.setCell(0, 0, "123456.789012345")
        val r = FakeRenderer()
        t.paint(r)
        val drawn = r.drawnTexts.single()
        assertEquals("123456.789012345", drawn.text)
        val basePx = t.cellFontPx(0)
        val drawnPx = drawn.font.pointSize * 150.0 / 72.0
        assertTrue("font shrank from $basePx to $drawnPx", drawnPx < basePx)
        val pad = t.cellPadding.coerceIn(0.0, minOf(t.cellRect(0, 0).w, t.cellRect(0, 0).h) * 0.35)
        assertTrue(drawn.rect.w <= t.cellRect(0, 0).w - pad * 2.0 + 0.001)
    }

    @Test fun impossibleNumberShowsSpreadsheetHashMarks() {
        val t = table()
        t.colFractions[0] = 0.02
        t.colFractions[1] = 0.49
        t.colFractions[2] = 0.49
        t.setCell(0, 0, "1234567890.12345678901234567890")
        val r = FakeRenderer()
        t.paint(r)
        val drawn = r.drawnTexts.single()
        assertTrue(drawn.text.isNotEmpty() && drawn.text.all { it == '#' })
        assertTrue("hash marks should fit the cell", drawn.rect.w > 0.0 && drawn.rect.w <= t.cellRect(0, 0).w + 0.001)
    }

    private fun TableItem.expressionsForTest() {}
}
