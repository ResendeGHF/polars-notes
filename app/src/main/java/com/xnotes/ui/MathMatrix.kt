package com.xnotes.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.math.AngleMode
import com.xnotes.math.Matrix
import com.xnotes.math.MatrixBundle
import com.xnotes.math.MatrixCalc
import com.xnotes.math.MatrixEvalValue
import com.xnotes.math.MatrixException
import com.xnotes.math.MatrixObject
import com.xnotes.math.MatrixPart
import com.xnotes.math.MatrixScalar
import com.xnotes.math.Numbers
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val MATRIX_UI_MAX_DIM = 32

/** One named matrix in the Matrix Calculator: its editable cells and dimensions. */
internal class MatrixEntry internal constructor(
    val id: Long,
    name: String,
    rows: Int = 2,
    cols: Int = 2,
    cells: List<List<String>> = emptyList(),
) {
    var name by mutableStateOf(name)
    var rows by mutableStateOf(rows.coerceIn(1, MATRIX_UI_MAX_DIM))
        private set
    var cols by mutableStateOf(cols.coerceIn(1, MATRIX_UI_MAX_DIM))
        private set
    var cells by mutableStateOf(fit(cells, this.rows, this.cols))
        private set

    private fun fit(src: List<List<String>>, r: Int, c: Int): List<List<String>> =
        List(r) { rr -> List(c) { cc -> src.getOrNull(rr)?.getOrNull(cc) ?: "" } }

    fun setCell(r: Int, c: Int, value: String) {
        if (r !in 0 until rows || c !in 0 until cols) return
        cells = cells.mapIndexed { ri, row ->
            if (ri != r) row else row.toMutableList().also { it[c] = value }
        }
    }

    fun addRow() {
        if (rows >= MATRIX_UI_MAX_DIM) return
        rows++
        cells = fit(cells, rows, cols)
    }

    fun removeRow() {
        if (rows <= 1) return
        rows--
        cells = fit(cells, rows, cols)
    }

    fun addCol() {
        if (cols >= MATRIX_UI_MAX_DIM) return
        cols++
        cells = fit(cells, rows, cols)
    }

    fun removeCol() {
        if (cols <= 1) return
        cols--
        cells = fit(cells, rows, cols)
    }

    fun moveRow(from: Int, to: Int) {
        if (from !in 0 until rows || to !in 0 until rows || from == to) return
        val list = cells.toMutableList()
        val row = list.removeAt(from)
        list.add(to, row)
        cells = list
    }

    fun moveCol(from: Int, to: Int) {
        if (from !in 0 until cols || to !in 0 until cols || from == to) return
        cells = cells.map { row ->
            val r = row.toMutableList()
            val value = r.removeAt(from)
            r.add(to, value)
            r
        }
    }

    fun copyCells(): List<List<String>> = cells.map { it.toList() }
}

internal enum class MatrixNameProblem { INVALID, TAKEN, RESERVED }

/** Everything the Matrix Calculator keeps across tab switches and in a note's studio snapshot. */
internal class MatrixState {
    val entries = mutableStateListOf<MatrixEntry>()
    var selectedIndex by mutableStateOf(0)
    var input by mutableStateOf(TextFieldValue(""))
    var result by mutableStateOf<MatrixEvalValue?>(null)
    var error by mutableStateOf<String?>(null)
    var resultExpression by mutableStateOf("")
    var useFractions by mutableStateOf(false)
    var busy by mutableStateOf(false)
    private var nextId = 0L

    init {
        addMatrix("A", 2, 2)
    }

    val selected: MatrixEntry?
        get() = if (entries.isEmpty()) null else entries.getOrNull(selectedIndex.coerceIn(0, entries.lastIndex))

    fun nextName(): String {
        var index = 0
        while (true) {
            val candidate = columnName(index)
            if (entries.none { it.name.equals(candidate, ignoreCase = true) }) return candidate
            index++
        }
    }

    private fun columnName(index: Int): String {
        var n = index
        val out = StringBuilder()
        do {
            out.append(('A' + n % 26))
            n = n / 26 - 1
        } while (n >= 0)
        return out.reverse().toString()
    }

    fun addMatrix(
        name: String? = null,
        rows: Int = 2,
        cols: Int = 2,
        cells: List<List<String>> = emptyList(),
    ): MatrixEntry {
        val chosen = name?.trim()?.takeIf { it.isNotEmpty() } ?: nextName()
        val entry = MatrixEntry(nextId++, chosen, rows, cols, cells)
        entries.add(entry)
        selectedIndex = entries.lastIndex
        return entry
    }

    fun duplicate(entry: MatrixEntry) {
        addMatrix(null, entry.rows, entry.cols, entry.copyCells())
    }

    fun remove(entry: MatrixEntry) {
        entries.remove(entry)
        selectedIndex = if (entries.isEmpty()) 0 else selectedIndex.coerceIn(0, entries.lastIndex)
    }

    /** Renames [entry], rewriting whole-word references in the expression; null means success. */
    fun rename(entry: MatrixEntry, raw: String): MatrixNameProblem? {
        val name = raw.trim()
        if (!Regex("^[A-Za-z_][A-Za-z0-9_]*$").matches(name)) return MatrixNameProblem.INVALID
        if (MatrixCalc.isReservedName(name)) return MatrixNameProblem.RESERVED
        if (entries.any { it !== entry && it.name.equals(name, ignoreCase = true) }) return MatrixNameProblem.TAKEN
        val old = entry.name
        if (old == name) return null
        entry.name = name
        if (input.text.isNotEmpty()) {
            val token = Regex("(?<![A-Za-z0-9_])${Regex.escape(old)}(?![A-Za-z0-9_])")
            val next = token.replace(input.text, name)
            input = TextFieldValue(next, TextRange(next.length))
        }
        return null
    }

    /** Parse comma/tab/semicolon-separated rows into a new named matrix. */
    fun importCsv(text: String): MatrixEntry {
        val rows = parseTableCsv(text)
        if (rows.isEmpty() || rows.all { row -> row.all { it.isBlank() } }) {
            throw MatrixException("No matrix values found")
        }
        val cols = rows.maxOfOrNull { it.size } ?: 0
        if (rows.size > MATRIX_UI_MAX_DIM || cols > MATRIX_UI_MAX_DIM) {
            throw MatrixException("Table is too large (maximum $MATRIX_UI_MAX_DIM×$MATRIX_UI_MAX_DIM)")
        }
        val normalized = rows.map { row -> List(cols) { c -> row.getOrElse(c) { "" }.trim() } }
        for (r in normalized.indices) for (c in 0 until cols) {
            val raw = normalized[r][c].trim()
            if (raw.isEmpty()) continue
            try {
                MatrixCalc.parseCell(raw)
            } catch (e: Exception) {
                throw MatrixException("Row ${r + 1}, column ${c + 1}: ${e.message ?: "bad entry"}")
            }
        }
        return addMatrix(null, rows.size, cols, normalized)
    }

    fun clearExpression() {
        input = TextFieldValue("")
        result = null
        error = null
        resultExpression = ""
    }

    /** Synchronous evaluation used by the background path and by snapshot restore. */
    fun evaluateNow(expression: String = input.text) {
        val text = expression.trim()
        if (text.isEmpty()) {
            result = null
            error = null
            resultExpression = ""
            return
        }
        val namesAndGrids = entries.map { it.name to it.copyCells() }
        val names = namesAndGrids.map { it.first }
        val byName = namesAndGrids.toMap()
        try {
            val value = MatrixCalc.evaluate(
                text,
                names,
                { name -> byName[name]?.let { MatrixCalc.parseGrid(it, AngleMode.RADIANS, name) } },
                AngleMode.RADIANS,
            )
            result = value
            error = null
        } catch (e: Exception) {
            result = null
            error = e.message ?: e.javaClass.simpleName
        }
        resultExpression = text
    }

    /** Insert a function call at the caret, wrapping any selected text and moving inside `()`. */
    fun insertCall(name: String) {
        val value = input
        val start = minOf(value.selection.start, value.selection.end).coerceIn(0, value.text.length)
        val end = maxOf(value.selection.start, value.selection.end).coerceIn(start, value.text.length)
        val selected = value.text.substring(start, end)
        val call = when {
            name == "exp" && selected.isEmpty() -> "exp(, 5)"
            name == "exp" -> "exp($selected, 5)"
            selected.isEmpty() -> "$name()"
            else -> "$name($selected)"
        }
        val next = value.text.replaceRange(start, end, call)
        val caret = if (name == "exp" && selected.isEmpty()) start + 4 else start + call.length
        input = TextFieldValue(next, TextRange(caret))
        error = null
    }
}

/**
 * The Math Studio Matrix Calculator: any number of named matrices, an expression line with
 * matrix-aware functions, editable cells and row/column permutations.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MatrixPane(state: MatrixState, onPlaceResult: (MatrixEvalValue, Boolean) -> Unit = { _, _ -> }) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var renameTarget by remember { mutableStateOf<MatrixEntry?>(null) }
    var importOpen by remember { mutableStateOf(false) }

    fun evaluate() {
        if (state.busy) return
        val expression = state.input.text.trim()
        if (expression.isEmpty()) {
            state.result = null
            state.error = null
            state.resultExpression = ""
            return
        }
        val names = state.entries.map { it.name }
        val grids = state.entries.associate { it.name to it.copyCells() }
        state.busy = true
        scope.launch {
            val outcome = withContext(Dispatchers.Default) {
                runCatching {
                    MatrixCalc.evaluate(
                        expression,
                        names,
                        { name -> grids[name]?.let { MatrixCalc.parseGrid(it, AngleMode.RADIANS, name) } },
                        AngleMode.RADIANS,
                    )
                }
            }
            state.busy = false
            state.resultExpression = expression
            outcome.fold(
                onSuccess = { state.result = it; state.error = null },
                onFailure = { state.result = null; state.error = it.message ?: context.getString(R.string.math_error) },
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        if (wide) {
            Row(Modifier.fillMaxSize().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MatrixExpressionCard(state, onEvaluate = ::evaluate)
                    MatrixResultSection(state, context, onPlaceResult)
                    MatrixSyntaxCard()
                }
                Column(
                    Modifier.weight(1.05f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MatrixBookCard(
                        state = state,
                        onRename = { renameTarget = it },
                        onImport = { importOpen = true },
                    )
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MatrixExpressionCard(state, onEvaluate = ::evaluate)
                MatrixResultSection(state, context, onPlaceResult)
                MatrixBookCard(
                    state = state,
                    onRename = { renameTarget = it },
                    onImport = { importOpen = true },
                )
                MatrixSyntaxCard()
            }
        }
    }

    renameTarget?.let { entry ->
        RenameMatrixDialog(entry, state) { renameTarget = null }
    }
    if (importOpen) {
        ImportMatrixDialog(
            onDismiss = { importOpen = false },
            onImport = { text ->
                val rows = parseTableCsv(text)
                if (rows.isEmpty() || rows.all { row -> row.all { it.isBlank() } }) {
                    context.getString(R.string.matrix_import_empty)
                } else {
                    val cols = rows.maxOfOrNull { it.size } ?: 0
                    if (rows.size > MATRIX_UI_MAX_DIM || cols > MATRIX_UI_MAX_DIM) {
                        context.getString(R.string.matrix_too_large, MATRIX_UI_MAX_DIM, MATRIX_UI_MAX_DIM)
                    } else {
                        runCatching { state.importCsv(text) }.fold(
                            onSuccess = { importOpen = false; null },
                            onFailure = { it.message ?: context.getString(R.string.math_error) },
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun MatrixExpressionCard(state: MatrixState, onEvaluate: () -> Unit) {
    val palette = LocalPalette.current
    MathCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MathSectionTitle(stringResource(R.string.matrix_title), Modifier.weight(1f))
            MathChip(stringResource(R.string.matrix_decimal), selected = !state.useFractions) { state.useFractions = false }
            MathChip(stringResource(R.string.matrix_fraction), selected = state.useFractions) { state.useFractions = true }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = state.input,
            onValueChange = { state.input = it; state.error = null },
            label = { Text(stringResource(R.string.math_expression), fontSize = 11.sp, maxLines = 1) },
            placeholder = { Text(stringResource(R.string.matrix_expression_example), fontSize = 13.sp) },
            minLines = 2,
            maxLines = 4,
            textStyle = TextStyle(
                color = palette.text.toComposeColor(),
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontFamily = FontFamily.Monospace,
            ),
            colors = mathFieldColors(),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MathPrimaryButton(
                if (state.busy) stringResource(R.string.math_3d_computing) else stringResource(R.string.math_evaluate),
                Modifier.weight(1.2f),
                enabled = !state.busy,
                onClick = onEvaluate,
            )
            MathSecondaryButton(stringResource(R.string.math_clear), Modifier.weight(0.8f)) {
                state.clearExpression()
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.matrix_functions).uppercase(),
            color = palette.textDim.toComposeColor(),
            fontSize = 10.sp,
            letterSpacing = 1.1.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (name in listOf(
                "det", "inv", "transpose", "rank", "trace", "rref", "ref", "adj", "cofactor", "minors",
                "charpoly", "eigenvalues", "eigenvectors", "eigen", "lu", "qr", "chol", "svd",
                "singularValues", "solve", "pinv", "diag", "identity", "zeros", "ones", "dot", "norm",
                "swapRows", "swapCols", "exp",
            )) {
                MathChip(name, selected = false) {
                    state.insertCall(name)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MatrixResultSection(
    state: MatrixState,
    context: Context,
    onPlaceResult: (MatrixEvalValue, Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    val value = state.result
    val error = state.error
    if (value == null && error == null) {
        MathCard(Modifier.fillMaxWidth()) {
            MathSectionTitle(stringResource(R.string.matrix_result))
            Spacer(Modifier.height(4.dp))
            MathHint(stringResource(R.string.matrix_result_empty))
        }
        return
    }
    MathCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MathSectionTitle(
                if (error != null) stringResource(R.string.math_error) else stringResource(R.string.matrix_result),
                Modifier.weight(1f),
            )
            if (value != null) {
                MathSecondaryButton(stringResource(R.string.copy)) {
                    if (copyMatrixText(context, MatrixCalc.formatValue(value, state.useFractions))) {
                        Toast.makeText(context, context.getString(R.string.copied), Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        if (state.resultExpression.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                state.resultExpression,
                color = palette.textDim.toComposeColor(),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
        if (error != null) {
            Text(
                error,
                color = palette.danger.toComposeColor(),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontFamily = FontFamily.Monospace,
            )
        } else if (value != null) {
            val place: (MatrixEvalValue, String?) -> Unit = { v, label ->
                val name = label?.takeIf { it.isNotBlank() }
                val out = if (name == null) v else MatrixBundle("", listOf(MatrixPart(name, v)))
                onPlaceResult(out, state.useFractions)
            }
            MatrixValueView(value, state.useFractions, onPlacePart = { v, label -> place(v, label) })
            Spacer(Modifier.height(8.dp))
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val placeLabel = when (value) {
                    is MatrixScalar -> stringResource(R.string.matrix_place_number)
                    is MatrixObject -> stringResource(R.string.matrix_place_table)
                    is MatrixBundle -> stringResource(R.string.matrix_place_all)
                }
                MathPrimaryButton(placeLabel) { place(value, null) }
                if (value is MatrixObject) {
                    val grid = value.matrix
                    val fmtCell: (com.xnotes.math.Complex) -> String =
                        if (state.useFractions) Numbers::formatComplexFraction else Numbers::formatComplex
                    MathSecondaryButton(stringResource(R.string.matrix_save_result)) {
                        state.addMatrix(
                            null,
                            grid.rows,
                            grid.cols,
                            List(grid.rows) { r -> List(grid.cols) { c -> fmtCell(grid[r, c]) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MatrixSyntaxCard() {
    MathCard(Modifier.fillMaxWidth()) {
        MathSectionTitle(stringResource(R.string.matrix_functions))
        Spacer(Modifier.height(6.dp))
        MathHint(stringResource(R.string.matrix_syntax))
    }
}

@Composable
private fun MatrixBookCard(
    state: MatrixState,
    onRename: (MatrixEntry) -> Unit,
    onImport: () -> Unit,
) {
    val palette = LocalPalette.current
    val selected = state.selected
    MathCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MathSectionTitle(stringResource(R.string.matrix_matrices), Modifier.weight(1f))
            MathChip(stringResource(R.string.matrix_add), selected = false) { state.addMatrix() }
            MathChip(stringResource(R.string.matrix_import), selected = false, onClick = onImport)
        }
        Spacer(Modifier.height(8.dp))
        if (state.entries.isEmpty()) {
            MathHint(stringResource(R.string.matrix_empty))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MathPrimaryButton(stringResource(R.string.matrix_add)) { state.addMatrix() }
                MathSecondaryButton(stringResource(R.string.matrix_import), onClick = onImport)
            }
        } else {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                state.entries.forEachIndexed { index, entry ->
                    MathChip(entry.name, selected = index == state.selectedIndex) {
                        state.selectedIndex = index
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (selected != null) {
                MatrixEditor(
                    entry = selected,
                    onRename = { onRename(selected) },
                    onDuplicate = { state.duplicate(selected) },
                    onDelete = { state.remove(selected) },
                )
            }
        }
    }
}

@Composable
private fun MatrixEditor(
    entry: MatrixEntry,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val border = palette.border.toComposeColor()
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(36.dp).clip(MaterialTheme.shapes.medium)
                .background(palette.selectionBackground.toComposeColor()),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                entry.name.take(3),
                color = palette.selectionForeground.toComposeColor(),
                fontSize = if (entry.name.length > 2) 11.sp else 14.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                color = palette.text.toComposeColor(),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${entry.rows} × ${entry.cols}",
                color = palette.textDim.toComposeColor(),
                fontSize = 11.sp,
            )
        }
        MathIconButton(XnotesIcons.rename, stringResource(R.string.rename), onClick = onRename)
        MathIconButton(XnotesIcons.duplicate, stringResource(R.string.duplicate), onClick = onDuplicate)
        MathIconButton(
            XnotesIcons.trash,
            stringResource(R.string.delete),
            tint = palette.danger.toComposeColor(),
            onClick = onDelete,
        )
    }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                stringResource(R.string.table_rows),
                color = palette.textDim.toComposeColor(),
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            MenuStepper(
                value = "${entry.rows}",
                less = stringResource(R.string.decrease),
                more = stringResource(R.string.increase),
                modifier = Modifier.fillMaxWidth(),
                canLess = entry.rows > 1,
                canMore = entry.rows < MATRIX_UI_MAX_DIM,
                onLess = { entry.removeRow() },
                onMore = { entry.addRow() },
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                stringResource(R.string.table_columns),
                color = palette.textDim.toComposeColor(),
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            MenuStepper(
                value = "${entry.cols}",
                less = stringResource(R.string.decrease),
                more = stringResource(R.string.increase),
                modifier = Modifier.fillMaxWidth(),
                canLess = entry.cols > 1,
                canMore = entry.cols < MATRIX_UI_MAX_DIM,
                onLess = { entry.removeCol() },
                onMore = { entry.addCol() },
            )
        }
    }
    Spacer(Modifier.height(4.dp))
    MathHint(stringResource(R.string.matrix_help_permute))
    Spacer(Modifier.height(6.dp))
    val shape = MaterialTheme.shapes.medium
    Box(
        Modifier.fillMaxWidth().clip(shape)
            .background(panelColors().well)
            .border(1.dp, border, shape)
            .padding(8.dp),
    ) {
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(32.dp))
                    for (c in 0 until entry.cols) {
                        MatrixIndexMenu(
                            index = c,
                            count = entry.cols,
                            isRow = false,
                            modifier = Modifier.width(92.dp).height(28.dp),
                            onMove = { from, to -> entry.moveCol(from, to) },
                        )
                    }
                }
                for (r in 0 until entry.rows) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        MatrixIndexMenu(
                            index = r,
                            count = entry.rows,
                            isRow = true,
                            modifier = Modifier.width(32.dp).height(44.dp),
                            onMove = { from, to -> entry.moveRow(from, to) },
                        )
                        for (c in 0 until entry.cols) {
                            MatrixCellField(entry, r, c, Modifier.width(92.dp).height(44.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MatrixIndexMenu(
    index: Int,
    count: Int,
    isRow: Boolean,
    modifier: Modifier,
    onMove: (Int, Int) -> Unit,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.small
    Box(
        modifier.clip(shape)
            .background(panelColors().card)
            .border(1.dp, palette.border.toComposeColor(), shape)
            .clickable { open = true },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "${index + 1}",
            color = palette.accent.toComposeColor(),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (isRow) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.toolbar_move_up)) },
                    enabled = index > 0,
                    onClick = { onMove(index, index - 1); open = false },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.toolbar_move_down)) },
                    enabled = index < count - 1,
                    onClick = { onMove(index, index + 1); open = false },
                )
            } else {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.matrix_move_left)) },
                    enabled = index > 0,
                    onClick = { onMove(index, index - 1); open = false },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.matrix_move_right)) },
                    enabled = index < count - 1,
                    onClick = { onMove(index, index + 1); open = false },
                )
            }
        }
    }
}

@Composable
private fun MatrixCellField(entry: MatrixEntry, r: Int, c: Int, modifier: Modifier) {
    val palette = LocalPalette.current
    var focused by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.small
    val value = entry.cells.getOrNull(r)?.getOrNull(c).orEmpty()
    BasicTextField(
        value = value,
        onValueChange = { entry.setCell(r, c, it) },
        singleLine = true,
        textStyle = TextStyle(
            color = palette.text.toComposeColor(),
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
        ),
        cursorBrush = SolidColor(palette.accent.toComposeColor()),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Next,
        ),
        modifier = modifier
            .clip(shape)
            .background(if (focused) panelColors().sheet else panelColors().card)
            .border(1.dp, if (focused) palette.accent.toComposeColor() else palette.border.toComposeColor(), shape)
            .onFocusChanged { focused = it.isFocused }
            .padding(horizontal = 8.dp),
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) { inner() }
        },
    )
}

@Composable
private fun MatrixValueView(
    value: MatrixEvalValue,
    fraction: Boolean,
    onPlacePart: ((MatrixEvalValue, String?) -> Unit)? = null,
) {
    val palette = LocalPalette.current
    when (value) {
        is MatrixScalar -> {
            val fmt = if (fraction) Numbers.formatComplexFraction(value.value) else Numbers.formatComplex(value.value)
            Text(
                fmt,
                color = palette.text.toComposeColor(),
                fontSize = 20.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
            )
        }
        is MatrixObject -> MatrixResultGrid(value.matrix, fraction)
        is MatrixBundle -> {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (value.title.isNotBlank()) {
                    Text(
                        value.title,
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                for (part in value.parts) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                part.label,
                                color = palette.accent.toComposeColor(),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (onPlacePart != null) {
                                val placeLabel = when (part.value) {
                                    is MatrixScalar -> stringResource(R.string.matrix_place_number)
                                    is MatrixObject -> stringResource(R.string.matrix_place_table)
                                    is MatrixBundle -> stringResource(R.string.matrix_place_all)
                                }
                                MathChip(placeLabel, selected = false) {
                                    onPlacePart(part.value, part.label)
                                }
                            }
                        }
                        MatrixValueView(part.value, fraction)
                    }
                }
            }
        }
    }
}

@Composable
private fun MatrixResultGrid(matrix: Matrix, fraction: Boolean) {
    val palette = LocalPalette.current
    val fmt = if (fraction) Numbers::formatComplexFraction else Numbers::formatComplex
    val texts = remember(matrix, fraction) { matrix.cells.map(fmt) }
    val widths = remember(matrix, fraction, texts) {
        IntArray(matrix.cols) { c ->
            (0 until matrix.rows).maxOf { r -> texts[r * matrix.cols + c].length }.coerceIn(2, 20)
        }
    }
    val kind = when {
        matrix.rows == matrix.cols -> stringResource(R.string.matrix_square)
        matrix.rows == 1 -> stringResource(R.string.matrix_row_vector)
        matrix.cols == 1 -> stringResource(R.string.matrix_column_vector)
        else -> null
    }
    Text(
        if (kind != null) "${matrix.rows} × ${matrix.cols} · $kind" else "${matrix.rows} × ${matrix.cols}",
        color = palette.textDim.toComposeColor(),
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
    )
    Spacer(Modifier.height(4.dp))
    val shape = MaterialTheme.shapes.medium
    Box(
        Modifier.fillMaxWidth().clip(shape)
            .background(panelColors().well)
            .border(1.dp, palette.border.toComposeColor(), shape)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(
            Modifier.drawBehind {
                val stroke = 1.4.dp.toPx()
                val tick = 5.dp.toPx()
                val x = stroke
                val r = size.width - stroke
                val ink = palette.textDim.toComposeColor()
                drawLine(ink, Offset(x, 0f), Offset(x, size.height), strokeWidth = stroke)
                drawLine(ink, Offset(x, 0f), Offset(x + tick, 0f), strokeWidth = stroke)
                drawLine(ink, Offset(x, size.height), Offset(x + tick, size.height), strokeWidth = stroke)
                drawLine(ink, Offset(r, 0f), Offset(r, size.height), strokeWidth = stroke)
                drawLine(ink, Offset(r - tick, 0f), Offset(r, 0f), strokeWidth = stroke)
                drawLine(ink, Offset(r - tick, size.height), Offset(r, size.height), strokeWidth = stroke)
            }.padding(horizontal = 10.dp, vertical = 2.dp),
        ) {
            Column(Modifier.widthIn(min = 60.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                for (r in 0 until matrix.rows) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (c in 0 until matrix.cols) {
                            val w = (widths[c] * 7.8f + 12f).coerceIn(42f, 190f).dp
                            Text(
                                texts[r * matrix.cols + c],
                                color = palette.text.toComposeColor(),
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.width(w),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RenameMatrixDialog(entry: MatrixEntry, state: MatrixState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    var value by remember(entry) { mutableStateOf(entry.name) }
    var error by remember { mutableStateOf<String?>(null) }
    fun submit() {
        val problem = state.rename(entry, value)
        if (problem == null) {
            onDismiss()
        } else {
            error = context.getString(
                when (problem) {
                    MatrixNameProblem.INVALID -> R.string.matrix_name_invalid
                    MatrixNameProblem.TAKEN -> R.string.matrix_name_taken
                    MatrixNameProblem.RESERVED -> R.string.matrix_name_reserved
                },
            )
        }
    }
    SheetDialog(
        title = stringResource(R.string.matrix_rename_title),
        onDismiss = onDismiss,
        width = 340.dp,
        gap = 10.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), onClick = onDismiss)
                DialogButton(stringResource(R.string.save), kind = ButtonKind.CONFIRM) { submit() }
            }
        },
    ) {
        DialogField(
            value = value,
            onValueChange = { value = it.take(24); error = null },
            label = stringResource(R.string.matrix_name),
            error = error,
            autoFocus = true,
            onDone = { submit() },
            onEscape = onDismiss,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            stringResource(R.string.matrix_name_invalid),
            color = palette.textDim.toComposeColor(),
            fontSize = 11.sp,
            lineHeight = 15.sp,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
    }
}

@Composable
private fun ImportMatrixDialog(onDismiss: () -> Unit, onImport: (String) -> String?) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    fun paste() {
        val pasted = readMatrixClipboard(context)
        if (pasted.isNotBlank()) {
            text = pasted
            error = null
        }
    }
    SheetDialog(
        title = stringResource(R.string.matrix_import_title),
        onDismiss = onDismiss,
        width = 360.dp,
        gap = 10.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), onClick = onDismiss)
                DialogButton(stringResource(R.string.matrix_import), kind = ButtonKind.CONFIRM, enabled = text.isNotBlank()) {
                    val failure = onImport(text)
                    if (failure == null) onDismiss() else error = failure
                }
            }
        },
    ) {
        Text(
            stringResource(R.string.matrix_import_hint),
            color = palette.textDim.toComposeColor(),
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        DialogField(
            value = text,
            onValueChange = { text = it; error = null },
            label = stringResource(R.string.matrix_import_field),
            placeholder = "1, 2, 3\n4, 5, 6",
            lines = 6,
            onEscape = onDismiss,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PanelChip(stringResource(R.string.paste), icon = XnotesIcons.copy, onClick = ::paste)
        }
        if (error != null) {
            Text(
                error ?: "",
                color = palette.danger.toComposeColor(),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

private fun copyMatrixText(context: Context, text: String): Boolean = runCatching {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Matrix", text))
    true
}.getOrDefault(false)

private fun readMatrixClipboard(context: Context): String = runCatching {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
}.getOrDefault("")
