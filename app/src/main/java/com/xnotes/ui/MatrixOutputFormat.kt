package com.xnotes.ui

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.CanvasItem
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.TableItem
import com.xnotes.core.model.TableLook
import com.xnotes.core.model.TextItem
import com.xnotes.core.pal.FontFace
import com.xnotes.core.pal.TextMeasurer
import com.xnotes.math.Complex
import com.xnotes.math.Matrix
import com.xnotes.math.MatrixBundle
import com.xnotes.math.MatrixEvalValue
import com.xnotes.math.MatrixObject
import com.xnotes.math.MatrixScalar
import com.xnotes.math.Numbers
import kotlin.math.max
import kotlin.math.min

/**
 * Converts Math Studio Matrix results into native note/canvas objects: matrix values become
 * editable [TableItem] grids, scalar results become text numbers, and multi-part results such as
 * LU/SVD/eigen decompositions become labelled tables/numbers stacked as one selection.
 */
internal object MatrixOutputFormat {
    internal sealed interface Part {
        val label: String?
        data class Table(override val label: String?, val grid: List<List<String>>) : Part
        data class Number(override val label: String?, val text: String) : Part
    }

    internal class Layout(val items: List<CanvasItem>, val width: Double, val height: Double)

    private const val GAP = 14.0
    private const val LABEL_GAP = 4.0
    private const val ROW_HEIGHT = 30.0
    private const val TABLE_LINE = 1.6

    fun cell(value: Complex, fraction: Boolean): String =
        if (fraction) Numbers.formatComplexFraction(value) else Numbers.formatComplex(value)

    fun grid(matrix: Matrix, fraction: Boolean): List<List<String>> {
        val rows = matrix.rows.coerceAtMost(TableItem.MAX_LINES)
        val cols = matrix.cols.coerceAtMost(TableItem.MAX_LINES)
        return List(rows) { r -> List(cols) { c -> cell(matrix[r, c], fraction) } }
    }

    /** Flatten a result into the tables/numbers that should be placed, preserving bundle labels. */
    fun parts(value: MatrixEvalValue, fraction: Boolean): List<Part> = buildList {
        fun collect(v: MatrixEvalValue, label: String?) {
            when (v) {
                is MatrixScalar -> add(Part.Number(label, cell(v.value, fraction)))
                is MatrixObject -> {
                    val grid = grid(v.matrix, fraction)
                    if (grid.isNotEmpty() && grid.first().isNotEmpty()) add(Part.Table(label, grid))
                }
                is MatrixBundle -> for (part in v.parts) {
                    val next = when {
                        label.isNullOrBlank() -> part.label
                        part.label.isBlank() -> label
                        else -> "$label · ${part.label}"
                    }
                    collect(part.value, next)
                }
            }
        }
        collect(value, null)
    }

    private fun tableSize(grid: List<List<String>>, maxWidth: Double, maxHeight: Double): Pair<Double, Double> {
        val rows = grid.size.coerceAtLeast(1)
        val cols = grid.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
        var desired = 0.0
        for (c in 0 until cols) {
            val longest = grid.maxOfOrNull { row -> row.getOrElse(c) { "" }.length } ?: 2
            desired += (longest.coerceIn(2, 18) * 9.5 + 30.0).coerceIn(64.0, 150.0)
        }
        val capW = maxWidth.coerceAtLeast(24.0)
        val minW = min(desired, capW)
        val w = desired.coerceIn(minW, capW)
        val capH = maxHeight.coerceAtLeast(24.0)
        val minH = (TableItem.MIN_CELL * rows).coerceAtMost(capH)
        val h = (rows * ROW_HEIGHT).coerceIn(minH, capH)
        return w to h
    }

    /** Build the native objects at the origin, stacked vertically and centered within the layout width. */
    fun build(
        parts: List<Part>,
        measurer: TextMeasurer,
        ink: Rgba,
        pointSize: Double,
        face: FontFace,
        maxWidth: Double,
        maxHeight: Double,
    ): Layout? {
        if (parts.isEmpty()) return null
        val placed = ArrayList<Pair<CanvasItem, Double>>()
        var y = 0.0
        var width = 0.0
        val labelSize = (pointSize * 0.85).coerceAtLeast(8.0)
        var first = true
        for (part in parts) {
            val empty = when (part) {
                is Part.Table -> part.grid.isEmpty() || part.grid.first().isEmpty()
                is Part.Number -> part.text.isBlank()
            }
            if (empty) continue
            if (!first) y += GAP
            val labelText = part.label?.takeIf { it.isNotBlank() }
            if (labelText != null) {
                val label = TextItem(
                    Pt(0.0, y), width = TextItem.MIN_TEXT_WIDTH, text = labelText,
                    rgba = ink, pointSize = labelSize, face = face, measurer = measurer, autoWidth = true,
                )
                placed += label to label.content.w
                width = max(width, label.content.w)
                y += label.content.h + LABEL_GAP
            }
            when (part) {
                is Part.Table -> {
                    val grid = part.grid
                    val (w, h) = tableSize(grid, maxWidth, maxHeight)
                    val table = TableItem.create(Rect(0.0, y, w, h), grid.first().size, grid.size, ink, TABLE_LINE)
                    val modern = TableLook.modern(TABLE_LINE)
                    TableLook(TABLE_LINE, modern.box, modern.lines, headerRow = false, bandedRows = true, cellPadding = modern.cellPadding).applyTo(table)
                    table.setCells(grid)
                    placed += table to w
                    width = max(width, w)
                    y += h
                }
                is Part.Number -> {
                    val box = TextItem(
                        Pt(0.0, y), width = TextItem.MIN_TEXT_WIDTH, text = part.text,
                        rgba = ink, pointSize = pointSize, face = face, measurer = measurer, autoWidth = true,
                    )
                    placed += box to box.content.w
                    width = max(width, box.content.w)
                    y += box.content.h
                }
            }
            first = false
        }
        if (placed.isEmpty()) return null
        width = max(width, 1.0)
        val height = max(y, 1.0)
        val items = placed.map { (item, itemW) ->
            val dx = (width - itemW) / 2.0
            if (dx > 0.0) item.translate(dx, 0.0)
            item
        }
        return Layout(items, width, height)
    }
}
