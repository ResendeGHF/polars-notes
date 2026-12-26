package com.xnotes.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xnotes.R
import com.xnotes.core.model.TableItem
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/** Quote a CSV field only when it needs it, doubling embedded quotes. */
private fun csvField(s: String): String {
    val needs = s.contains(',') || s.contains('"') || s.contains('\n') ||
        s.startsWith(' ') || s.endsWith(' ') || s.startsWith('\t') || s.endsWith('\t')
    return if (!needs) s else "\"" + s.replace("\"", "\"\"") + "\""
}

/** A cell grid as comma-separated values, padded to a rectangle. */
internal fun tableGridToCsv(grid: List<List<String>>): String {
    val w = grid.maxOfOrNull { it.size } ?: 0
    if (w == 0) return ""
    return grid.joinToString("\n") { row ->
        List(w) { row.getOrElse(it) { "" } }.joinToString(",") { csvField(it) }
    }
}

/** A cell grid as a LaTeX tabular with rules. */
internal fun tableGridToLatex(grid: List<List<String>>): String {
    val w = grid.maxOfOrNull { it.size } ?: 0
    if (w == 0) return ""
    val cols = List(w) { "c" }.joinToString("|", "|", "|")
    val body = grid.joinToString(" \\\\\n\\hline\n") { row ->
        List(w) { row.getOrElse(it) { "" }.replace("&", "\\&") }.joinToString(" & ") + " \\\\"
    }
    return "\\begin{tabular}{$cols}\n\\hline\n$body\n\\hline\n\\end{tabular}"
}

/** A cell grid as a GitHub-style Markdown table. */
internal fun tableGridToMarkdown(grid: List<List<String>>): String {
    val w = grid.maxOfOrNull { it.size } ?: 0
    if (w == 0 || grid.isEmpty()) return ""
    fun rowCells(row: List<String>) = List(w) { row.getOrElse(it) { "" }.replace("|", "\\|") }
    val head = "| " + rowCells(grid[0]).joinToString(" | ") + " |"
    val rule = "| " + List(w) { "---" }.joinToString(" | ") + " |"
    val body = grid.drop(1).map { "| " + rowCells(it).joinToString(" | ") + " |" }
    return (listOf(head, rule) + body).joinToString("\n")
}

/** Strip balanced outer parentheses, repeatedly: "((1)/(2))" reads as "(1)/(2)". */
internal fun stripOuterParens(s: String): String {
    var t = s.trim()
    while (t.length >= 2 && t.startsWith("(") && matchingClose(t, 0) == t.length - 1) {
        t = t.substring(1, t.length - 1).trim()
    }
    return t
}

private fun matchingClose(s: String, open: Int): Int {
    var depth = 0
    for (i in open until s.length) {
        when (s[i]) {
            '(' -> depth++
            ')' -> {
                depth--
                if (depth == 0) return i
            }
        }
    }
    return -1
}

/**
 * Assign strokes to the cell holding each stroke's centre. Strokes outside the grid are dropped,
 * so stray ink never lands in a cell by accident.
 */
internal fun assignCells(table: com.xnotes.core.model.TableItem, strokes: List<com.xnotes.core.model.Stroke>): Map<Pair<Int, Int>, List<com.xnotes.core.model.Stroke>> {
    val out = LinkedHashMap<Pair<Int, Int>, MutableList<com.xnotes.core.model.Stroke>>()
    val bounds = table.rect
    for (s in strokes) {
        val c = s.bounds().center
        if (!c.x.isFinite() || !c.y.isFinite()) continue
        if (c.x < bounds.left || c.x > bounds.right || c.y < bounds.top || c.y > bounds.bottom) continue
        val fc = (0 until table.cols).firstOrNull { c.x <= table.colX(it + 1) } ?: (table.cols - 1)
        val fr = (0 until table.rows).firstOrNull { c.y <= table.rowY(it + 1) } ?: (table.rows - 1)
        out.getOrPut(fc to fr) { ArrayList() }.add(s)
    }
    return out
}

/** Split one line on comma (quote-aware), semicolon, tab, or whitespace runs, in that order. */
private fun splitTableLine(line: String): List<String> {
    if (',' in line) {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length && line[i + 1] == '"') { cur.append('"'); i++ } else inQuotes = false
                } else cur.append(c)
            } else if (c == '"') inQuotes = true
            else if (c == ',') { out.add(cur.toString()); cur.clear() }
            else cur.append(c)
            i++
        }
        out.add(cur.toString())
        return out
    }
    if (';' in line) return line.split(';')
    if ('\t' in line) return line.split('\t')
    return line.trim().split(Regex("\\s+"))
}

/** CSV-ish text to rows; blank and `#` comment lines are skipped. */
internal fun parseTableCsv(text: String): List<List<String>> {
    val rows = ArrayList<List<String>>()
    for (raw in text.lines()) {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("#")) continue
        rows += splitTableLine(line)
    }
    return rows
}

private fun parsePlainNumber(s: String): Double? {
    var t = s.replace(" ", "").replace("'", "").replace(" ", "")
    if (t.isEmpty()) return null
    if ('.' in t) {
        // Dots are decimal points; commas can only be thousand separators.
        t = t.replace(",", "")
    } else if (t.count { it == ',' } == 1) {
        val before = t.substringBefore(',')
        val after = t.substringAfter(',')
        t = if (after.length == 3 && before.length in 1..3 &&
            before.all { it.isDigit() } && after.all { it.isDigit() }
        ) {
            before + after // thousands: 1,000
        } else {
            t.replace(',', '.') // decimal comma: 1,5
        }
    } else {
        t = t.replace(",", "")
    }
    // More than one dot is never a number.
    if (t.count { it == '.' } > 1) return null
    return t.toDoubleOrNull()?.takeIf { it.isFinite() }
}

/**
 * A cell's number: decimals, decimal commas, thousands separators, `a/b` fractions
 * (including `1 1/2`), and trailing `%`. Null when it is not a number.
 */
internal fun parseTableNumber(raw: String): Double? {
    var s = stripOuterParens(raw)
    if (s.isEmpty()) return null
    var pct = false
    if (s.endsWith("%")) {
        pct = true
        s = s.dropLast(1).trim()
    }
    val slash = s.indexOf('/')
    if (slash > 0) {
        val numPart = stripOuterParens(s.substring(0, slash).trim())
        val denPart = stripOuterParens(s.substring(slash + 1).trim())
        val den = parsePlainNumber(denPart)
        if (den == null || den == 0.0) return null
        val numBits = numPart.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val v = when (numBits.size) {
            1 -> {
                val num = parsePlainNumber(numBits[0]) ?: return null
                num / den
            }
            // Mixed number: whole + num/den.
            2 -> {
                val whole = parsePlainNumber(numBits[0]) ?: return null
                val num = parsePlainNumber(numBits[1]) ?: return null
                whole + num / den
            }
            else -> return null
        }
        return if (pct) v / 100.0 else v
    }
    val v = parsePlainNumber(s) ?: return null
    return if (pct) v / 100.0 else v
}

private fun copyPlainText(context: Context, label: String, text: String): Boolean = runCatching {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    true
}.getOrDefault(false)

/**
 * Edit a canvas table's cells as text, resize the grid, copy it out as CSV / LaTeX / Markdown,
 * or send it to the Data lab. Saving replaces the whole grid as one undoable edit.
 */
@Composable
internal fun TableCellEditor(
    table: TableItem,
    onConfirm: (List<List<String>>) -> Unit,
    onSendToData: () -> Unit,
    onSendToMatrix: ((List<List<String>>) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    val panel = panelColors()
    val context = LocalContext.current
    var grid by remember(table) {
        mutableStateOf(table.cellGrid().map { it.toMutableList() }.toMutableList())
    }
    fun setCell(c: Int, r: Int, v: String) {
        val next = grid.map { it.toMutableList() }.toMutableList()
        while (next.size <= r) next.add(MutableList(next.firstOrNull()?.size ?: 1) { "" })
        val row = next[r]
        while (row.size <= c) row.add("")
        row[c] = v
        grid = next
    }
    val rows = grid.size
    val cols = grid.maxOfOrNull { it.size } ?: 0
    val shape = MaterialTheme.shapes.large
    val border = palette.border.toComposeColor()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        MatchActivityWindow()
        BoxWithConstraints(
            Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .imePadding()
                .keepsTouches(),
        ) {
            val wide = maxWidth >= 700.dp
            val pad = if (wide) 24.dp else 10.dp
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .heightIn(max = 760.dp)
                        .fillMaxHeight()
                        .clip(shape)
                        .background(panel.sheet)
                        .border(1.dp, border, shape),
                ) {
                    // Header: the Sponka sheet title, grid size and close tile.
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, top = 10.dp, end = 8.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier.size(40.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(palette.selectionBackground.toComposeColor()),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                XnotesIcons.tableEdit,
                                contentDescription = null,
                                tint = palette.selectionForeground.toComposeColor(),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.table_edit_cells),
                                color = palette.text.toComposeColor(),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "$rows × $cols",
                                color = palette.textDim.toComposeColor(),
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                        }
                        ScanIconButton(XnotesIcons.close, stringResource(R.string.close), onClick = onDismiss)
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(border))
                    Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp)) {
                        Column(
                            Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(
                                    Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.table_rows),
                                        color = palette.textDim.toComposeColor(),
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                    )
                                    MenuStepper(
                                        value = "$rows",
                                        less = stringResource(R.string.decrease),
                                        more = stringResource(R.string.increase),
                                        modifier = Modifier.fillMaxWidth(),
                                        canLess = rows > 1,
                                        canMore = rows < TableItem.MAX_LINES,
                                        onLess = {
                                            if (rows > 1) {
                                                grid = grid.dropLast(1).map { it.toMutableList() }.toMutableList()
                                            }
                                        },
                                        onMore = {
                                            if (rows < TableItem.MAX_LINES) {
                                                val next = grid.map { it.toMutableList() }.toMutableList()
                                                next.add(MutableList(cols.coerceAtLeast(1)) { "" })
                                                grid = next
                                            }
                                        },
                                    )
                                }
                                Column(
                                    Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.table_columns),
                                        color = palette.textDim.toComposeColor(),
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                    )
                                    MenuStepper(
                                        value = "$cols",
                                        less = stringResource(R.string.decrease),
                                        more = stringResource(R.string.increase),
                                        modifier = Modifier.fillMaxWidth(),
                                        canLess = cols > 1,
                                        canMore = cols < TableItem.MAX_LINES,
                                        onLess = {
                                            if (cols > 1) {
                                                grid = grid.map { it.dropLast(1).toMutableList() }.toMutableList()
                                            }
                                        },
                                        onMore = {
                                            if (cols < TableItem.MAX_LINES) {
                                                grid = grid.map { (it + "").toMutableList() }.toMutableList()
                                            }
                                        },
                                    )
                                }
                            }
                            Text(
                                stringResource(R.string.table_cells_hint),
                                color = palette.textDim.toComposeColor(),
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                modifier = Modifier.padding(horizontal = 10.dp),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        val gridShape = MaterialTheme.shapes.medium
                        val cellW = if (cols <= 2) 144.dp else 132.dp
                        val gridGap = 8.dp
                        val gridW = cellW * cols.toFloat() + gridGap * (cols - 1).coerceAtLeast(0).toFloat()
                        Box(
                            Modifier.fillMaxWidth()
                                .weight(1f)
                                .clip(gridShape)
                                .background(panel.sheet)
                                .border(1.dp, border, gridShape)
                                .padding(8.dp),
                        ) {
                            Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                                LazyColumn(
                                    Modifier.fillMaxHeight().width(gridW),
                                    verticalArrangement = Arrangement.spacedBy(gridGap),
                                ) {
                                    itemsIndexed(grid, key = { index, _ -> index }) { r, row ->
                                        Row(
                                            Modifier.width(gridW),
                                            horizontalArrangement = Arrangement.spacedBy(gridGap),
                                        ) {
                                            for (c in 0 until cols) {
                                                DialogField(
                                                    value = row.getOrElse(c) { "" },
                                                    onValueChange = { setCell(c, r, it) },
                                                    modifier = Modifier.width(cellW),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        ScanCaption(stringResource(R.string.table_cells_export))
                        Spacer(Modifier.height(4.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val frozen = grid.map { it.toList() }
                            ScanButton(
                                label = stringResource(R.string.table_cells_copy_csv),
                                kind = ButtonKind.PLAIN,
                                icon = XnotesIcons.copy,
                                onClick = {
                                    if (copyPlainText(context, "Table CSV", tableGridToCsv(frozen))) {
                                        Toast.makeText(context, context.getString(R.string.table_cells_copied_csv), Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                            ScanButton(
                                label = stringResource(R.string.table_cells_copy_latex),
                                kind = ButtonKind.PLAIN,
                                icon = XnotesIcons.copy,
                                onClick = {
                                    if (copyPlainText(context, "Table LaTeX", tableGridToLatex(frozen))) {
                                        Toast.makeText(context, context.getString(R.string.table_cells_copied_latex), Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                            ScanButton(
                                label = stringResource(R.string.table_cells_copy_markdown),
                                kind = ButtonKind.PLAIN,
                                icon = XnotesIcons.copy,
                                onClick = {
                                    if (copyPlainText(context, "Table Markdown", tableGridToMarkdown(frozen))) {
                                        Toast.makeText(context, context.getString(R.string.table_cells_copied_markdown), Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                            ScanButton(
                                label = stringResource(R.string.table_send_data_lab),
                                kind = ButtonKind.PLAIN,
                                icon = XnotesIcons.graph,
                                onClick = onSendToData,
                            )
                            if (onSendToMatrix != null) {
                                ScanButton(
                                    label = stringResource(R.string.table_send_matrix),
                                    kind = ButtonKind.PLAIN,
                                    icon = XnotesIcons.table,
                                    onClick = { onSendToMatrix(frozen) },
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(border))
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ScanButton(
                            label = stringResource(R.string.cancel),
                            modifier = Modifier.weight(1f),
                            kind = ButtonKind.PLAIN,
                            onClick = onDismiss,
                        )
                        ScanButton(
                            label = stringResource(R.string.save),
                            modifier = Modifier.weight(1f),
                            kind = ButtonKind.CONFIRM,
                            onClick = { onConfirm(grid.map { it.toList() }) },
                        )
                    }
                }
            }
        }
    }
}
