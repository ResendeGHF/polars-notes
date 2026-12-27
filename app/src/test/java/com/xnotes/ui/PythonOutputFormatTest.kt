package com.xnotes.ui

import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.TableItem
import com.xnotes.core.pal.FontFace
import com.xnotes.core.text.ListKind
import com.xnotes.python.PythonOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PythonOutputFormatTest {

    @Test fun tableGridIncludesHeaderPadsRaggedRowsAndCapsSize() {
        val out = PythonOutput(
            type = "table",
            columns = listOf("a", "b"),
            rows = (0 until 80).map { listOf("$it") },
            totalRows = 80,
        )
        val grid = PythonOutputFormat.tableGrid(out)!!
        assertEquals(TableItem.MAX_LINES, grid.size)
        assertEquals(listOf("a", "b"), grid[0])
        assertEquals(listOf("0", ""), grid[1])
    }

    @Test fun wideTableCapsColumnsToTableLimit() {
        val cols = (0 until 80).map { "c$it" }
        val out = PythonOutput(type = "table", columns = cols, rows = listOf(cols), totalRows = 1)
        val grid = PythonOutputFormat.tableGrid(out)!!
        assertEquals(TableItem.MAX_LINES, grid.first().size)
        assertEquals(2, grid.size)
    }

    @Test fun markdownBuildsRichTextWithHeadingListCodeAndFittedTable() {
        val md = """
            # Results

            - **bold** item

            | a | b |
            | --- | --- |
            | 1 | 2 |

            ```python
            print(1)
            ```
        """.trimIndent()
        val item = PythonOutputFormat.markdownItem(
            md, 320.0, Rgba(20, 20, 20, 255), 12.0, FontFace.SANS, FakeTextMeasurer(),
        )
        assertTrue(item.flow.paragraphs.any { it.headingLevel == 1 })
        assertTrue(item.flow.paragraphs.any { it.list == ListKind.BULLET })
        assertTrue(item.flow.paragraphs.any { it.codeLang == "python" })
        val table = item.flow.paragraphs.firstNotNullOfOrNull { it.table }
        assertNotNull(table)
        assertEquals(1.0, table!!.widths.sum(), 1e-6)
        assertTrue(item.content.h > 0.0)
        assertTrue("rich table lays out inside the text box", item.content.frame.pages.any { it.tables.isNotEmpty() })
        assertTrue(item.text.contains("Results"))
        assertTrue(item.text.contains("1"))
    }

    @Test fun markdownOutputRoundTripsThroughJson() {
        val out = PythonOutput(type = "markdown", text = "# Notes\n\nText")
        val back = PythonOutput.fromJson(out.toJson())
        assertEquals("markdown", back?.type)
        assertEquals("# Notes\n\nText", back?.text)
    }
}
