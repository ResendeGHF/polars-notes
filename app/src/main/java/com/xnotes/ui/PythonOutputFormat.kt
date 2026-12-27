package com.xnotes.ui

import com.xnotes.core.geometry.Pt
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.TableItem
import com.xnotes.core.model.TextItem
import com.xnotes.core.pal.BoxTextHost
import com.xnotes.core.pal.FontFace
import com.xnotes.core.pal.TextMeasurer
import com.xnotes.core.text.CellIndex
import com.xnotes.core.text.FlowLayout
import com.xnotes.core.text.MarkdownParser
import com.xnotes.core.text.TableStyle
import com.xnotes.python.PythonOutput

/** Shape Python notebook results into native note/canvas objects. */
internal object PythonOutputFormat {

    /** A table result as a padded [TableItem] grid (header row first), capped to table limits. */
    fun tableGrid(output: PythonOutput): List<List<String>>? {
        if (output.type != "table") return null
        val source = buildList {
            if (output.columns.isNotEmpty()) add(output.columns)
            addAll(output.rows)
        }
        if (source.isEmpty()) return null
        val cols = source.maxOfOrNull { it.size }?.coerceIn(1, TableItem.MAX_LINES) ?: return null
        val rows = source.take(TableItem.MAX_LINES).map { row ->
            List(cols) { c -> row.getOrElse(c) { "" }.take(80) }
        }
        return rows.takeIf { it.isNotEmpty() }
    }

    /**
     * Build a rich text box from Markdown: headings, inline styles, links, lists,
     * code blocks and pipe tables all render with the flow engine. Table columns
     * are fitted to [width] before the item typesets.
     */
    fun markdownItem(
        markdown: String,
        width: Double,
        rgba: Rgba?,
        pointSize: Double,
        face: FontFace,
        measurer: TextMeasurer,
        tableStyle: TableStyle = TableStyle(headerRow = true, banded = true),
    ): TextItem {
        val inner = width.coerceAtLeast(TextItem.MIN_TEXT_WIDTH)
        val flow = TextItem.boxFlow(rgba, pointSize, face)
        flow.paragraphs.addAll(MarkdownParser.parse(markdown, tableStyle))
        val fitter = FlowLayout(measurer, (measurer as? BoxTextHost)?.math)
        for (block in CellIndex(flow.paragraphs).tables) {
            block.table.widths = fitter.fitColumns(flow, block.table, inner)
        }
        return TextItem(Pt(0.0, 0.0), inner, false, flow, measurer)
    }
}
