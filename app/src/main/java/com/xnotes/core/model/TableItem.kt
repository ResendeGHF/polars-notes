package com.xnotes.core.model

import com.xnotes.core.geometry.Affine
import com.xnotes.core.geometry.Geometry
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.pal.FontFace
import com.xnotes.core.pal.FontSpec
import com.xnotes.core.pal.HAlign
import com.xnotes.core.pal.Pen
import com.xnotes.core.pal.Renderer
import com.xnotes.core.pal.TextFlags
import com.xnotes.core.shapes.PathRole
import com.xnotes.core.shapes.ShapePainter
import com.xnotes.core.shapes.ShapePath
import kotlin.math.max

/** What the table tool and a table's Change style both set, colour aside. */
data class TableLook(
    val width: Double,
    val box: BoxStyle,
    val lines: TableLines,
    val headerRow: Boolean = false,
    val bandedRows: Boolean = false,
    val cellPadding: Double = TableItem.DEFAULT_CELL_PADDING,
) {
    fun applyTo(t: TableItem) {
        t.strokeWidth = width
        t.box = box
        t.lines = lines
        t.headerRow = headerRow
        t.bandedRows = bandedRows
        t.cellPadding = cellPadding.coerceIn(0.0, 24.0)
    }

    companion object {
        fun of(t: TableItem) = TableLook(t.strokeWidth, t.box, t.lines, t.headerRow, t.bandedRows, t.cellPadding)
        fun modern(width: Double = 1.6) = TableLook(
            width = width,
            box = BoxStyle(corner = 12.0),
            lines = TableLines(),
            headerRow = true,
            bandedRows = true,
            cellPadding = 8.0,
        )
    }
}

/** How a table's lines look beyond colour and thickness: dashes and glow. */
data class TableLines(
    val dashed: Boolean = false,
    val dashLength: Double = 10.0,
    val dashGap: Double = 8.0,
    val neon: Boolean = false,
    val neonStrength: Double = 0.6,
)

/** A cell's own fill and border, drawn over the table's. */
data class CellStyle(val fill: Rgba? = null, val border: Rgba? = null, val borderWidth: Double = 0.0) {
    val isEmpty: Boolean get() = fill == null && border == null
}

/**
 * A grid table (spec: notes addition): an outer [rect] divided into columns and rows. Column
 * widths and row heights are stored as fractions that sum to 1, so the grid scales with the box and
 * individual columns/rows can be resized by moving an interior line. Cells hold optional text values
 * and their own style; the table can also be drawn as plain ruling, with the user's writing over it.
 */
class TableItem(
    var rect: Rect,
    colFractions: List<Double>,
    rowFractions: List<Double>,
    var strokeRgba: Rgba,
    var strokeWidth: Double = 2.0,
    cells: List<List<String>> = emptyList(),
) : CanvasItem, Resizable {

    override val kind = KIND
    override var layer: Int = 0
    override val resizable = true
    override var locked = false
    override var omittedBy: Int = 0
    /** Stable sync id, persisted; assigned at creation, derived on read for legacy items. */
    var uid: String = ""
    override var link: String? = null

    /** The frame around the grid: its fill, an outline of its own and rounded corners. */
    var box: BoxStyle = BoxStyle.NONE

    /** Dashes and glow on every line, the frame's included. */
    var lines: TableLines = TableLines()

    /** First row takes a tinted header band and a heavier sans weight. */
    var headerRow: Boolean = false

    /** Alternate body rows get a subtle tint band. */
    var bandedRows: Boolean = false

    /** Horizontal/vertical padding inside each cell (page pixels). */
    var cellPadding: Double = DEFAULT_CELL_PADDING

    /**
     * Cell whose baked text is skipped while the live Compose editor is the only text, keyed by
     * **(column, row)** like [cell] and the paint loop; null when no cell is being edited.
     */
    var editingCell: Pair<Int, Int>? = null

    /** Per-cell styles, keyed by (row, column), drawn over the table's own. */
    val cellStyles: MutableMap<Pair<Int, Int>, CellStyle> = mutableMapOf()

    /**
     * Per-cell text colours, keyed by (row, column). Cells absent here draw in
     * [DEFAULT_CELL_TEXT] (white), which is what keyboard-entered text always uses; handwriting
     * converted to a cell records the colour of the strokes it came from.
     */
    val cellTextColors: MutableMap<Pair<Int, Int>, Rgba> = mutableMapOf()

    val colFractions: MutableList<Double> = colFractions.toMutableList()
    val rowFractions: MutableList<Double> = rowFractions.toMutableList()
    /** Cell contents, rows × cols; entries outside the grid are inert leftovers of structural edits. */
    val cells: MutableList<MutableList<String>> =
        cells.map { it.toMutableList() }.toMutableList()

    val cols: Int get() = colFractions.size
    val rows: Int get() = rowFractions.size

    /** Cell text at ([c], [r]), or blank when out of range. */
    fun cell(c: Int, r: Int): String =
        if (c in 0 until cols && r in 0 until rows) cells.getOrNull(r)?.getOrNull(c).orEmpty() else ""

    /** Replace the whole grid (rows × cols); ragged input is padded, extras are dropped. */
    fun setCells(grid: List<List<String>>) {
        cells.clear()
        for (r in 0 until rows) {
            val row = MutableList(cols) { "" }
            for (c in 0 until cols) row[c] = grid.getOrNull(r)?.getOrNull(c).orEmpty()
            cells.add(row)
        }
    }

    /** A rows × cols snapshot of the live region, for undo and the codec. */
    fun cellGrid(): List<List<String>> = List(rows) { r -> List(cols) { c -> cell(c, r) } }

    /** True when at least one cell holds text. */
    fun hasCells(): Boolean = (0 until rows).any { r -> (0 until cols).any { c -> cell(c, r).isNotBlank() } }

    /** Write one text cell; out-of-grid writes are ignored. */
    fun setCell(c: Int, r: Int, v: String) {
        if (c !in 0 until cols || r !in 0 until rows) return
        while (cells.size <= r) cells.add(MutableList(cols) { "" })
        val row = cells[r]
        while (row.size <= c) row.add("")
        row[c] = v
    }

    /** Set or clear one cell's own style. */
    fun setCellStyle(row: Int, col: Int, style: CellStyle) {
        if (style.isEmpty) cellStyles.remove(row to col) else cellStyles[row to col] = style
    }

    /** Colour a cell's text draws in; white unless a converted handwritten cell recorded one. */
    fun cellTextColor(row: Int, col: Int): Rgba = cellTextColors[row to col] ?: DEFAULT_CELL_TEXT

    /** Set or clear one cell's text colour; null (or the default white) resets it. */
    fun setCellTextColor(row: Int, col: Int, color: Rgba?) {
        if (row !in 0 until rows || col !in 0 until cols) return
        if (color == null || color == DEFAULT_CELL_TEXT) cellTextColors.remove(row to col)
        else cellTextColors[row to col] = color
    }

    /** [setCellTextColor] with the cell keyed as (col, row), matching [cell] and OCR results. */
    fun setCellTextColorAt(col: Int, row: Int, color: Rgba?) = setCellTextColor(row, col, color)

    /** Sponka-compatible name for [setCellStyle]. */
    fun setCell(row: Int, col: Int, style: CellStyle) = setCellStyle(row, col, style)

    fun cellRect(row: Int, col: Int) = Rect(colX(col), rowY(row), colX(col + 1) - colX(col), rowY(row + 1) - rowY(row))

    /** The (col, row) cell containing [p], or null when [p] lies outside the table. */
    fun cellAt(p: Pt): Pair<Int, Int>? {
        if (cols <= 0 || rows <= 0) return null
        if (!rect.contains(p)) return null
        val col = (0 until cols).firstOrNull { p.x <= colX(it + 1) } ?: (cols - 1)
        val row = (0 until rows).firstOrNull { p.y <= rowY(it + 1) } ?: (rows - 1)
        return col to row
    }

    /** Absolute x of the [i]-th vertical line (0 = left edge, [cols] = right edge). */
    fun colX(i: Int): Double {
        var f = 0.0
        for (k in 0 until i.coerceIn(0, cols)) f += colFractions[k]
        return rect.left + f * rect.w
    }

    /** Absolute y of the [j]-th horizontal line (0 = top edge, [rows] = bottom edge). */
    fun rowY(j: Int): Double {
        var f = 0.0
        for (k in 0 until j.coerceIn(0, rows)) f += rowFractions[k]
        return rect.top + f * rect.h
    }

    override fun paint(r: Renderer) {
        val look = TableVisualLook.current
        val pen = Pen(color = strokeRgba, width = strokeWidth, cosmetic = false, dashed = lines.dashed, dashOn = lines.dashLength, dashGap = lines.dashGap)
        val frame = box.border?.takeIf { box.outlined }?.let { pen.copy(color = it, width = box.borderWidth) }
            ?: pen.copy(color = look.outerBorder)
        // No rounder than the outer cells, so no inner line pokes out past a corner.
        val corner = listOf(box.corner, colFractions.first() * rect.w, colFractions.last() * rect.w, rowFractions.first() * rect.h, rowFractions.last() * rect.h)
            .min().coerceAtLeast(0.0)
        val ring = if (corner > 0.0) TextItem.roundedRect(rect, corner) else null
        // A table is a solid surface first: the background card (or an explicit frame fill),
        // with opaque shades for the header and alternating rows on top of it.
        val baseFill = box.fill ?: look.surface
        if (ring != null) r.fillPolygon(ring, baseFill) else r.fillRect(rect, baseFill)
        val inner = (1 until cols).map { i -> ShapePath.lines(listOf(Pt(colX(i), rect.top), Pt(colX(i), rect.bottom)), closed = false) } +
            (1 until rows).map { j -> ShapePath.lines(listOf(Pt(rect.left, rowY(j)), Pt(rect.right, rowY(j))), closed = false) }
        val edge = ShapePath.lines(ring ?: listOf(Pt(rect.left, rect.top), Pt(rect.right, rect.top), Pt(rect.right, rect.bottom), Pt(rect.left, rect.bottom)), closed = true)
        val headerTint = look.headerFill.withAlpha(255)
        val bandTint = look.bandFill.withAlpha(255)
        val hasCellFills = cellStyles.any { (at, c) -> at.first < rows && at.second < cols && c.fill != null }
        if ((headerRow && rows > 0) || bandedRows || hasCellFills) {
            r.save()
            if (ring != null) r.clipPolygon(ring) else r.clipRect(rect)
            if (headerRow && rows > 0) {
                r.fillRect(Rect(rect.left, rowY(0), rect.w, rowY(1) - rowY(0)), headerTint)
            }
            if (bandedRows) {
                for (rj in 0 until rows) {
                    val body = rj - if (headerRow) 1 else 0
                    if (body >= 0 && body % 2 == 1) {
                        val top = rowY(rj)
                        r.fillRect(Rect(rect.left, top, rect.w, rowY(rj + 1) - top), bandTint)
                    }
                }
            }
            for ((at, c) in cellStyles) {
                if (at.first >= rows || at.second >= cols) continue
                c.fill?.let { r.fillRect(cellRect(at.first, at.second), it) }
            }
            r.restore()
        }
        // Theme-coloured solid separators inside, accent frame outside; user style overrides still win.
        val innerPen = pen.copy(
            color = look.separator,
            width = (strokeWidth * 0.78).coerceAtLeast(1.0),
        )
        if (inner.isNotEmpty()) strokeLines(r, ShapePath(inner, PathRole.STROKE_ONLY), innerPen)
        strokeLines(r, ShapePath(listOf(edge), PathRole.STROKE_ONLY), frame)
        for ((at, c) in cellStyles) {
            if (at.first >= rows || at.second >= cols) continue
            val b = c.border ?: continue
            val cell = cellRect(at.first, at.second)
            val outline = ShapePath.lines(listOf(Pt(cell.left, cell.top), Pt(cell.right, cell.top), Pt(cell.right, cell.bottom), Pt(cell.left, cell.bottom)), closed = true)
            strokeLines(r, ShapePath(listOf(outline), PathRole.STROKE_ONLY), pen.copy(color = b, width = c.borderWidth))
        }
        // Cell values: one right-aligned standard across every row (header included). Long
        // values shrink first so decimals stay visible; if still too narrow, spreadsheet-style
        // hash marks indicate overflow instead of clipping digits or wrapping artefacts.
        for (rj in 0 until rows) {
            val top = rowY(rj)
            val h = rowY(rj + 1) - top
            if (h <= 0) continue
            val baseFontPx = cellFontPx(rj)
            val header = headerRow && rj == 0
            for (ci in 0 until cols) {
                if (editingCell == (ci to rj)) continue
                val text = cell(ci, rj)
                if (text.isBlank()) continue
                val left = colX(ci)
                val w = colX(ci + 1) - left
                if (w <= 0) continue
                val pad = cellPadding.coerceIn(0.0, minOf(w, h) * 0.35)
                val innerW = (w - pad * 2.0).coerceAtLeast(1.0)
                val innerH = (h - pad * 2.0).coerceAtLeast(1.0)
                val flags = TextFlags(
                    wordWrap = false,
                    alignLeft = true,
                    alignTop = true,
                    hAlign = HAlign.RIGHT,
                )
                fun fontAt(px: Double) = FontSpec(px * 72.0 / 150.0, FontFace.SANS, bold = header)
                fun widthAt(s: String, px: Double) = r.textWidth(s, fontAt(px))
                val lineH = r.textHeight("0", fontAt(baseFontPx), 10_000.0, flags).coerceAtLeast(baseFontPx)
                val maxFontPx = (baseFontPx * (innerH / lineH).coerceAtMost(1.0)).coerceAtLeast(1.0)
                val minFontPx = minOf(maxFontPx, MIN_FIT_FONT_PX)
                var drawFontPx = maxFontPx
                var drawText = text
                var drawWidth = widthAt(drawText, drawFontPx)
                if (drawWidth > innerW && drawFontPx > minFontPx) {
                    drawFontPx = (drawFontPx * (innerW / drawWidth) * 0.99).coerceIn(minFontPx, drawFontPx)
                    drawWidth = widthAt(drawText, drawFontPx)
                    var guard = 0
                    while (drawWidth > innerW && drawFontPx > minFontPx && guard++ < 4) {
                        val next = (drawFontPx * (innerW / drawWidth) * 0.98).coerceIn(minFontPx, drawFontPx - 0.01)
                        if (next >= drawFontPx) break
                        drawFontPx = next
                        drawWidth = widthAt(drawText, drawFontPx)
                    }
                }
                if (drawWidth > innerW) {
                    drawText = "#"
                    var hashFont = maxFontPx
                    var hashWidth = widthAt(drawText, hashFont)
                    if (hashWidth > innerW) {
                        hashFont = (hashFont * (innerW / hashWidth) * 0.98).coerceAtLeast(1.0)
                        hashWidth = widthAt(drawText, hashFont)
                    }
                    val count = if (hashWidth > 0.0) (innerW / hashWidth).toInt().coerceIn(1, 64) else 1
                    drawText = "#".repeat(count)
                    drawFontPx = hashFont
                    drawWidth = widthAt(drawText, drawFontPx)
                }
                val drawFont = fontAt(drawFontPx)
                val th = r.textHeight(drawText, drawFont, maxOf(innerW, drawWidth + 2.0), flags).coerceAtMost(innerH)
                val textTop = top + ((h - th) / 2.0).coerceAtLeast(0.0)
                r.save()
                r.clipRect(Rect(left + 1.0, top + 1.0, (w - 2.0).coerceAtLeast(1.0), (h - 2.0).coerceAtLeast(1.0)))
                r.drawText(drawText, Rect(left + pad, textTop, innerW, th), drawFont, cellTextColor(rj, ci), flags)
                r.restore()
            }
        }
    }

    /** Content-pixel font size for row [row] (independent of text so editing never reflows). */
    fun cellFontPx(row: Int): Double {
        val top = rowY(row)
        val h = rowY(row + 1) - top
        return (h * 0.36).coerceIn(10.0, 44.0)
    }

    /**
     * True when [strokeBounds] looks like writing in cell ([c], [r]): its centre lands in the
     * cell and enough of its box (or length, for a straight line) is inside it, so a long line
     * merely crossing the table is not consumed as cell handwriting.
     */
    fun isCellHandwriting(strokeBounds: Rect, r: Int, c: Int): Boolean {
        if (r !in 0 until rows || c !in 0 until cols) return false
        if (!strokeBounds.w.isFinite() || !strokeBounds.h.isFinite()) return false
        val center = strokeBounds.center
        if (!center.x.isFinite() || !center.y.isFinite()) return false
        val cell = cellRect(r, c)
        if (!cell.contains(center)) return false
        val eps = 1e-6
        val ow = minOf(strokeBounds.right, cell.right) - maxOf(strokeBounds.left, cell.left)
        val oh = minOf(strokeBounds.bottom, cell.bottom) - maxOf(strokeBounds.top, cell.top)
        if (ow <= 0.0 || oh <= 0.0) return false
        return when {
            strokeBounds.w <= eps && strokeBounds.h <= eps -> true
            strokeBounds.w <= eps -> oh / strokeBounds.h >= 0.5
            strokeBounds.h <= eps -> ow / strokeBounds.w >= 0.5
            else -> (ow * oh) / (strokeBounds.w * strokeBounds.h) >= 0.5
        }
    }

    private fun looksNumeric(text: String): Boolean = NUMERIC.matches(text.trim())

    private fun strokeLines(r: Renderer, path: ShapePath, pen: Pen) {
        if (lines.neon) Outline.paintNeon(r, listOf(path), null, pen, lines.neonStrength, paintBounds())
        else ShapePainter.stroke(r, listOf(path), pen)
    }

    private val widest: Double get() = maxOf(strokeWidth, if (box.outlined) box.borderWidth else 0.0, cellStyles.values.maxOfOrNull { it.borderWidth } ?: 0.0)

    override fun bounds(): Rect = rect.outset(widest / 2.0 + 1.0)

    override fun paintBounds(): Rect =
        if (lines.neon) bounds().outset(Outline.glowRadius(widest, lines.neonStrength) * 2.0 + 4.0) else bounds()

    override fun translate(dx: Double, dy: Double) { rect = rect.translate(dx, dy) }

    override fun contains(p: Pt): Boolean = rect.contains(p)

    override fun centroid(): Pt = rect.center

    override fun intersectsCircle(cx: Double, cy: Double, radius: Double): Boolean {
        val p = Pt(cx, cy)
        if (bounds().distanceTo(p) > radius) return false
        val tol = radius + strokeWidth / 2.0
        // Any of the four borders or interior lines within tolerance counts as a hit.
        for (i in 0..cols) if (Geometry.distancePointToSegment(p, Pt(colX(i), rect.top), Pt(colX(i), rect.bottom)) <= tol) return true
        for (j in 0..rows) if (Geometry.distancePointToSegment(p, Pt(rect.left, rowY(j)), Pt(rect.right, rowY(j))) <= tol) return true
        return false
    }

    override fun geometry(): GeoHandle = RectHandle(rect)

    override fun setGeometry(handle: GeoHandle) {
        if (handle is RectHandle) rect = handle.rect
    }

    override fun snapshotGeometry(): GeometrySnapshot =
        TableSnapshot(rect, colFractions.toList(), rowFractions.toList(), strokeWidth, cellGrid(), box, lines, cellStyles.toMap(), cellTextColors.toMap(), headerRow, bandedRows, cellPadding)

    override fun restoreGeometry(snap: GeometrySnapshot) {
        if (snap !is TableSnapshot) return
        rect = snap.rect
        colFractions.clear(); colFractions.addAll(snap.cols)
        rowFractions.clear(); rowFractions.addAll(snap.rows)
        strokeWidth = snap.strokeWidth
        setCells(snap.cells)
        box = snap.box
        lines = snap.lines
        headerRow = snap.headerRow
        bandedRows = snap.bandedRows
        cellPadding = snap.cellPadding
        cellStyles.clear(); cellStyles.putAll(snap.cellStyles)
        cellTextColors.clear(); cellTextColors.putAll(snap.cellTextColors)
    }

    /** Scale (and, for a rotation, re-fit upright) the box; fractions are relative, so they follow. */
    override fun applyTransform(t: Affine) {
        strokeWidth *= t.linearScale
        val corners = listOf(
            t.apply(Pt(rect.left, rect.top)), t.apply(Pt(rect.right, rect.top)),
            t.apply(Pt(rect.right, rect.bottom)), t.apply(Pt(rect.left, rect.bottom)),
        )
        rect = Rect.bounding(corners)
    }

    // --- structure edits ---

    /** Add a column of average width on the right, keeping the others' proportions. */
    fun addColumn() {
        if (cols >= MAX_LINES) return
        val avg = 1.0 / (cols + 1)
        val k = cols.toDouble() / (cols + 1)
        for (i in colFractions.indices) colFractions[i] = colFractions[i] * k
        colFractions.add(avg)
        setCells(cellGrid())
    }

    /** Add a row of average height at the bottom, keeping the others' proportions. */
    fun addRow() {
        if (rows >= MAX_LINES) return
        val avg = 1.0 / (rows + 1)
        val k = rows.toDouble() / (rows + 1)
        for (i in rowFractions.indices) rowFractions[i] = rowFractions[i] * k
        rowFractions.add(avg)
        setCells(cellGrid())
    }

    /** Remove the last column (keeps at least one), renormalizing the rest. */
    fun removeColumn() {
        if (cols <= 1) return
        removeColumns(cols - 1..cols - 1)
    }

    /** Remove the last row (keeps at least one), renormalizing the rest. */
    fun removeRow() {
        if (rows <= 1) return
        removeRows(rows - 1..rows - 1)
    }

    /** Insert a column of average width before column [at] (0..cols), keeping the others' proportions. */
    fun insertColumn(at: Int) {
        if (cols >= MAX_LINES) return
        val old = cellGrid()
        insertLine(colFractions, at)
        val grid = old.map { it.toMutableList() }.toMutableList()
        val idx = at.coerceIn(0, cols - 1)
        for (row in grid) row.add(idx.coerceIn(0, row.size), "")
        setCells(grid)
        moveCellStyles { (r, c) -> r to if (c >= idx) c + 1 else c }
        moveCellTextColors { (r, c) -> r to if (c >= idx) c + 1 else c }
    }

    /** Insert a row of average height before row [at] (0..rows), keeping the others' proportions. */
    fun insertRow(at: Int) {
        if (rows >= MAX_LINES) return
        val old = cellGrid()
        insertLine(rowFractions, at)
        val grid = old.map { it.toMutableList() }.toMutableList()
        val idx = at.coerceIn(0, rows - 1)
        grid.add(idx, MutableList(cols) { "" })
        setCells(grid)
        moveCellStyles { (r, c) -> (if (r >= idx) r + 1 else r) to c }
        moveCellTextColors { (r, c) -> (if (r >= idx) r + 1 else r) to c }
    }

    /** Remove columns [range] (at least one column always stays), renormalizing the rest. */
    fun removeColumns(range: IntRange) {
        val old = cellGrid()
        val keep = old.firstOrNull()?.indices?.filter { it !in range } ?: emptyList()
        val n = cols
        removeLines(colFractions, range)
        if (keep.size == cols) setCells(old.map { row -> keep.map { row.getOrElse(it) { "" } } })
        else setCells(cellGrid())
        if (cols != n) {
            moveCellStyles { (r, c) -> if (c in range) null else r to c - range.count { it < c } }
            moveCellTextColors { (r, c) -> if (c in range) null else r to c - range.count { it < c } }
        }
    }

    /** Remove rows [range] (at least one row always stays), renormalizing the rest. */
    fun removeRows(range: IntRange) {
        val old = cellGrid()
        val keep = old.indices.filter { it !in range }
        val n = rows
        removeLines(rowFractions, range)
        if (keep.size == rows) setCells(keep.map { old[it] })
        else setCells(cellGrid())
        if (rows != n) {
            moveCellStyles { (r, c) -> if (r in range) null else (r - range.count { it < r }) to c }
            moveCellTextColors { (r, c) -> if (r in range) null else (r - range.count { it < r }) to c }
        }
    }

    /** Re-key every styled cell; a null key drops it. */
    private fun moveCellStyles(to: (Pair<Int, Int>) -> Pair<Int, Int>?) {
        val moved = cellStyles.mapNotNull { (k, v) -> to(k)?.let { it to v } }
        cellStyles.clear()
        cellStyles.putAll(moved)
    }

    /** Re-key every coloured cell's text alongside its content; a null key drops it. */
    private fun moveCellTextColors(to: (Pair<Int, Int>) -> Pair<Int, Int>?) {
        val moved = cellTextColors.mapNotNull { (k, v) -> to(k)?.let { it to v } }
        cellTextColors.clear()
        cellTextColors.putAll(moved)
    }

    /**
     * Move the far edge ([atEnd]) or the near edge of columns [first]..[last] to absolute [x]. The
     * chosen columns share the new span in proportion, the other columns keep their widths, and the
     * table grows or shrinks on the dragged side.
     */
    fun resizeColumnRange(first: Int, last: Int, x: Double, atEnd: Boolean) {
        val (origin, size) = resizeRange(colFractions, rect.left, rect.w, first, last, x, atEnd) ?: return
        rect = Rect(origin, rect.y, size, rect.h)
    }

    /** [resizeColumnRange] for rows [first]..[last], moving their bottom ([atEnd]) or top edge to [y]. */
    fun resizeRowRange(first: Int, last: Int, y: Double, atEnd: Boolean) {
        val (origin, size) = resizeRange(rowFractions, rect.top, rect.h, first, last, y, atEnd) ?: return
        rect = Rect(rect.x, origin, rect.w, size)
    }

    fun setColumns(n: Int) { val t = n.coerceIn(1, MAX_LINES); while (cols < t) addColumn(); while (cols > t) removeColumn() }
    fun setRows(n: Int) { val t = n.coerceIn(1, MAX_LINES); while (rows < t) addRow(); while (rows > t) removeRow() }

    /** Move interior vertical line [i] (1..cols-1) to absolute x, resizing its two neighbour columns. */
    fun moveColumnLine(i: Int, x: Double) {
        if (i < 1 || i >= cols) return
        val leftEdge = colX(i - 1)
        val rightEdge = colX(i + 1)
        val span = rightEdge - leftEdge
        if (span <= 0) return
        val minFrac = MIN_CELL / rect.w
        val spanFrac = span / rect.w
        // When the pair is too narrow for two min cells, split it evenly instead of clamping to an inverted range.
        val newLeft = if (spanFrac <= 2 * minFrac) spanFrac / 2
            else ((x - leftEdge) / rect.w).coerceIn(minFrac, spanFrac - minFrac)
        val pairTotal = colFractions[i - 1] + colFractions[i]
        colFractions[i - 1] = newLeft
        colFractions[i] = pairTotal - newLeft
    }

    /** Move interior horizontal line [j] (1..rows-1) to absolute y, resizing its two neighbour rows. */
    fun moveRowLine(j: Int, y: Double) {
        if (j < 1 || j >= rows) return
        val topEdge = rowY(j - 1)
        val bottomEdge = rowY(j + 1)
        val span = bottomEdge - topEdge
        if (span <= 0) return
        val minFrac = MIN_CELL / rect.h
        val spanFrac = span / rect.h
        // When the pair is too short for two min cells, split it evenly instead of clamping to an inverted range.
        val newTop = if (spanFrac <= 2 * minFrac) spanFrac / 2
            else ((y - topEdge) / rect.h).coerceIn(minFrac, spanFrac - minFrac)
        val pairTotal = rowFractions[j - 1] + rowFractions[j]
        rowFractions[j - 1] = newTop
        rowFractions[j] = pairTotal - newTop
    }

    /** The interior vertical line nearest [p] within [tol] (1..cols-1), or -1. */
    fun columnLineNear(p: Pt, tol: Double): Int {
        if (p.y < rect.top - tol || p.y > rect.bottom + tol) return -1
        for (i in 1 until cols) if (kotlin.math.abs(p.x - colX(i)) <= tol) return i
        return -1
    }

    /** The interior horizontal line nearest [p] within [tol] (1..rows-1), or -1. */
    fun rowLineNear(p: Pt, tol: Double): Int {
        if (p.x < rect.left - tol || p.x > rect.right + tol) return -1
        for (j in 1 until rows) if (kotlin.math.abs(p.y - rowY(j)) <= tol) return j
        return -1
    }

    companion object {
        const val KIND = "table"
        const val MIN_CELL = 12.0
        /** Default colour of cell text placed with the keyboard; converted handwriting keeps its ink colour. */
        val DEFAULT_CELL_TEXT = Rgba(255, 255, 255, 255)
        private const val MIN_FIT_FONT_PX = 7.0
        const val MAX_LINES = 64
        const val DEFAULT_CELL_PADDING = 6.0

        private val NUMERIC = Regex("^[+-]?(?:\\d+(?:[.,]\\d+)?|[.,]\\d+)(?:[eE][+-]?\\d+)?%?$|^[+-]?\\d+/\\d+$")

        private fun insertLine(fr: MutableList<Double>, at: Int) {
            if (fr.size >= MAX_LINES) return
            val k = fr.size.toDouble() / (fr.size + 1)
            for (i in fr.indices) fr[i] = fr[i] * k
            fr.add(at.coerceIn(0, fr.size), 1.0 / (fr.size + 1))
        }

        private fun removeLines(fr: MutableList<Double>, range: IntRange) {
            val drop = range.filter { it in fr.indices }
            if (drop.isEmpty() || drop.size >= fr.size) return
            for (i in drop.sortedDescending()) fr.removeAt(i)
            renormalize(fr)
        }

        /** Rescale lines [first]..[last] of a table side at [origin] spanning [size] so the dragged
         *  edge lands on [to]; returns the side's new origin and size, or null when out of range. */
        private fun resizeRange(
            fr: MutableList<Double>, origin: Double, size: Double,
            first: Int, last: Int, to: Double, atEnd: Boolean,
        ): Pair<Double, Double>? {
            if (first < 0 || last >= fr.size || first > last || size <= 0) return null
            val widths = fr.map { it * size }
            val a = origin + widths.take(first).sum()
            val b = a + widths.subList(first, last + 1).sum()
            val old = b - a
            if (old <= 0) return null
            val smallest = widths.subList(first, last + 1).min()
            val minSpan = old * (MIN_CELL / smallest).coerceAtMost(1.0)
            val span = (if (atEnd) to - a else b - to).coerceAtLeast(minSpan)
            val k = span / old
            val next = widths.mapIndexed { i, w -> if (i in first..last) w * k else w }
            val total = next.sum()
            for (i in fr.indices) fr[i] = next[i] / total
            return (if (atEnd) origin else origin + old - span) to total
        }

        private fun renormalize(fr: MutableList<Double>) {
            val sum = fr.sum()
            if (sum <= 0) { val e = 1.0 / fr.size; for (i in fr.indices) fr[i] = e } else for (i in fr.indices) fr[i] = fr[i] / sum
        }

        /** A fresh table of [cols]×[rows] even cells filling [rect]. */
        fun create(rect: Rect, cols: Int, rows: Int, strokeRgba: Rgba, strokeWidth: Double = 2.0): TableItem {
            val c = cols.coerceIn(1, MAX_LINES)
            val r = rows.coerceIn(1, MAX_LINES)
            return TableItem(rect, List(c) { 1.0 / c }, List(r) { 1.0 / r }, strokeRgba, strokeWidth)
        }
    }
}

/** Snapshot of a table's geometry (box + line distribution + line width + cells + look) for undo. */
private data class TableSnapshot(
    val rect: Rect,
    val cols: List<Double>,
    val rows: List<Double>,
    val strokeWidth: Double,
    val cells: List<List<String>>,
    val box: BoxStyle,
    val lines: TableLines,
    val cellStyles: Map<Pair<Int, Int>, CellStyle>,
    val cellTextColors: Map<Pair<Int, Int>, Rgba>,
    val headerRow: Boolean,
    val bandedRows: Boolean,
    val cellPadding: Double,
) : GeometrySnapshot
