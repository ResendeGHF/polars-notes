package com.xnotes.core.text

import com.xnotes.core.model.Rgba
import com.xnotes.core.model.Stroke
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TableCellInkTest {

    private fun stroke(x0: Double, y0: Double, x1: Double, y1: Double, color: Rgba? = null): Stroke =
        Stroke(
            Tool.PEN,
            if (color == null) ToolDefaults.configFor(Tool.PEN) else ToolDefaults.configFor(Tool.PEN).copy(rgba = color),
            mutableListOf(Sample(x0, y0, 1.0), Sample(x1, y1, 1.0)),
        )

    @Test fun textColourFollowsTheInkCarryingTheMostSamples() {
        assertNull(TableCellInk.colorFor(emptyList()))
        val red = Rgba(220, 40, 40, 255)
        val blue = Rgba(40, 90, 230, 255)
        val short = stroke(0.0, 0.0, 1.0, 0.0, red)
        val long = Stroke(
            Tool.PEN,
            ToolDefaults.configFor(Tool.PEN).copy(rgba = blue),
            mutableListOf(Sample(0.0, 0.0, 1.0), Sample(1.0, 0.0, 1.0), Sample(2.0, 0.0, 1.0), Sample(3.0, 0.0, 1.0)),
        )
        assertEquals(blue, TableCellInk.colorFor(listOf(short, long)))
        assertEquals(red, TableCellInk.colorFor(listOf(short)))
    }

    @Test fun plainTextRemovesLatexAndMarkdownSyntax() {
        assertEquals("1/2", TableCellInk.plainText("\\frac{1}{2}"))
        assertEquals("3.14", TableCellInk.plainText("$3.14$"))
        assertEquals("hello", TableCellInk.plainText("**hello**"))
        assertEquals("42", TableCellInk.plainText("`42`"))
        assertEquals("", TableCellInk.plainText("   "))
        val cleaned = TableCellInk.plainText("\\mathrm{varLambda}")
        assertFalse(cleaned.contains("\\"))
        assertFalse(cleaned.contains("{"))
    }

    @Test fun recognizesSimpleNumericCellForms() {
        listOf("42", "-7", "3.14", ",5", "1/2", "-1/2", "2,5", "3+4i", "3 - 4i", "2i", "-i", "50%").forEach {
            assertTrue("expected numeric: $it", TableCellInk.isNumericCell(it))
        }
        listOf("hello", "varLambda", "A1", "1 2", "").forEach {
            assertFalse("expected non-numeric: $it", TableCellInk.isNumericCell(it))
        }
    }

    @Test fun numericCandidateBeatsLetterLookalike() {
        val one = stroke(10.0, 0.0, 10.0, 40.0)
        assertEquals("1", TableCellInk.selectPlain(listOf("l", "I", "1"), listOf(one)))
        assertEquals("0", TableCellInk.selectPlain(listOf("O", "0"), listOf(stroke(0.0, 0.0, 20.0, 40.0))))
        assertEquals("3+4i", TableCellInk.selectPlain(listOf("3+4l", "3+4i"), emptyList()))
        assertEquals("hello", TableCellInk.selectPlain(listOf("hello", "hell0"), emptyList()))
    }

    @Test fun aLoneTallStrokeFallsBackToTheDigitOne() {
        val vertical = stroke(10.0, 0.0, 10.0, 40.0)
        assertEquals("1", TableCellInk.selectPlain(listOf("l"), listOf(vertical)))
        assertEquals("1", TableCellInk.selectPlain(emptyList(), listOf(vertical)))
        val stem = stroke(10.0, 8.0, 10.0, 48.0)
        val dot = stroke(10.0, 0.0, 12.0, 2.0)
        assertEquals("i", TableCellInk.selectPlain(listOf("i", "l"), listOf(stem, dot)))
    }

    @Test fun stackedFractionNotesAreExposedForPlainReading() {
        val num = stroke(30.0, 10.0, 90.0, 30.0)
        val bar = stroke(0.0, 55.0, 120.0, 55.0)
        val den = stroke(30.0, 80.0, 90.0, 110.0)
        val parts = InkMath.fractionParts(listOf(num, bar, den))
        assertTrue(parts != null)
        assertTrue(parts!!.first.contains(num))
        assertTrue(parts.second.contains(den))
        assertFalse(parts.first.contains(bar))
        assertFalse(parts.second.contains(bar))
    }
}
