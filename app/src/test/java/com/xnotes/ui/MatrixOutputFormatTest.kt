package com.xnotes.ui

import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.TableItem
import com.xnotes.core.model.TableLook
import com.xnotes.core.model.TextItem
import com.xnotes.core.pal.FontFace
import com.xnotes.math.Complex
import com.xnotes.math.Matrix
import com.xnotes.math.MatrixBundle
import com.xnotes.math.MatrixObject
import com.xnotes.math.MatrixPart
import com.xnotes.math.MatrixScalar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatrixOutputFormatTest {
    private val measurer = FakeTextMeasurer()
    private val ink = Rgba(20, 20, 20, 255)
    private val face = FontFace.SANS

    private fun matrix(vararg values: Double): Matrix =
        Matrix(2, 2, values.map { Complex.real(it) })

    private fun layout(value: com.xnotes.math.MatrixEvalValue, fraction: Boolean = false) =
        MatrixOutputFormat.build(
            MatrixOutputFormat.parts(value, fraction),
            measurer, ink, 12.0, face, maxWidth = 420.0, maxHeight = 360.0,
        )

    @Test fun scalarBecomesANumberNotATable() {
        val value = MatrixScalar(Complex(1.5, -2.0))
        val parts = MatrixOutputFormat.parts(value, fraction = false)
        val number = parts.single() as MatrixOutputFormat.Part.Number
        assertNull(number.label)
        assertEquals(MatrixOutputFormat.cell(Complex(1.5, -2.0), false), number.text)
        val laid = layout(value)!!
        val item = laid.items.single() as TextItem
        assertTrue(item.autoWidth)
        assertEquals(number.text, item.text)
    }

    @Test fun matrixBecomesAnEditableSolidTable() {
        val value = MatrixObject(matrix(1.0, 2.0, 3.0, 4.0))
        val parts = MatrixOutputFormat.parts(value, fraction = true)
        val tablePart = parts.single() as MatrixOutputFormat.Part.Table
        assertNull(tablePart.label)
        assertEquals(2, tablePart.grid.size)
        assertEquals(2, tablePart.grid.first().size)
        val laid = layout(value, fraction = true)!!
        val table = laid.items.single() as TableItem
        assertEquals(2, table.rows)
        assertEquals(2, table.cols)
        assertEquals(tablePart.grid, table.cellGrid())
        assertTrue("matrix data has no header row", !table.headerRow)
        assertTrue("matrix uses solid banded rows", table.bandedRows)
        assertEquals(TableLook.modern().box, table.box)
        assertTrue(table.rect.w <= 420.0 + 1e-9)
        assertTrue(table.rect.h <= 360.0 + 1e-9)
        assertTrue(laid.width >= table.rect.w - 1e-9)
        assertTrue(laid.height >= table.rect.h - 1e-9)
    }

    @Test fun bundlePlacesEveryPartWithItsLabel() {
        val lu = MatrixBundle(
            "LU decomposition",
            listOf(
                MatrixPart("P", MatrixObject(matrix(1.0, 0.0, 0.0, 1.0))),
                MatrixPart("L", MatrixObject(matrix(1.0, 0.0, 2.0, 1.0))),
                MatrixPart("U", MatrixObject(matrix(3.0, 4.0, 0.0, 5.0))),
            ),
        )
        val parts = MatrixOutputFormat.parts(lu, fraction = false)
        assertEquals(listOf("P", "L", "U"), parts.map { it.label })
        assertTrue(parts.all { it is MatrixOutputFormat.Part.Table })
        val laid = layout(lu)!!
        val labels = laid.items.filterIsInstance<TextItem>().map { it.text }
        assertEquals(listOf("P", "L", "U"), labels)
        assertEquals(3, laid.items.count { it is TableItem })
        // Stacked top to bottom, no two tables overlapping.
        val boxes = laid.items.filterIsInstance<TableItem>().map { it.rect }.sortedBy { it.top }
        assertTrue(boxes[0].bottom <= boxes[1].top)
        assertTrue(boxes[1].bottom <= boxes[2].top)
    }

    @Test fun bundleScalarPartStaysANumber() {
        val bundle = MatrixBundle(
            "Mixed",
            listOf(
                MatrixPart("rank", MatrixScalar(Complex.real(2.0))),
                MatrixPart("A", MatrixObject(matrix(1.0, 2.0, 3.0, 4.0))),
            ),
        )
        val parts = MatrixOutputFormat.parts(bundle, fraction = false)
        assertEquals(2, parts.size)
        assertTrue(parts[0] is MatrixOutputFormat.Part.Number)
        assertTrue(parts[1] is MatrixOutputFormat.Part.Table)
        val laid = layout(bundle)!!
        assertEquals(1, laid.items.count { it is TableItem })
        assertEquals(3, laid.items.count { it is TextItem }) // two labels plus the scalar number
    }
}
