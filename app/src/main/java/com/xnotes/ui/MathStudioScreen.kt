package com.xnotes.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.ScatterPlot
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.math.AngleMode
import com.xnotes.math.Complex
import com.xnotes.math.EvalScope
import com.xnotes.math.Evaluator
import com.xnotes.math.ExpressionParser
import com.xnotes.math.MathCatalog
import com.xnotes.math.MatrixEvalValue
import com.xnotes.math.Numbers
import com.xnotes.python.PythonNotebookState
import com.xnotes.python.PythonOutput
import com.xnotes.ui.icons.XnotesIcons
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/** The tabs of the maths workspace. */
internal enum class MathTab(val labelRes: Int, val icon: ImageVector) {
    CALCULATOR(R.string.math_tab_calculator, Icons.Outlined.Calculate),
    SOLVER(R.string.math_tab_solver, Icons.Outlined.Science),
    GRAPH_2D(R.string.math_tab_graph2d, Icons.AutoMirrored.Outlined.ShowChart),
    GRAPH_3D(R.string.math_tab_graph3d, Icons.Outlined.ViewInAr),
    FIELDS(R.string.math_tab_fields, Icons.Outlined.ScatterPlot),
    CALCULUS(R.string.math_tab_calculus, Icons.Outlined.Insights),
    DATA(R.string.math_tab_data, Icons.Outlined.TableChart),
    MATRIX(R.string.math_tab_matrix, XnotesIcons.table),
    PYTHON(R.string.math_tab_python, Icons.Outlined.Terminal),
    SYMBOLIC(R.string.math_tab_symbolic, Icons.Outlined.Functions),
    UNITS(R.string.math_tab_units, Icons.Outlined.Straighten),
    CATALOG(R.string.math_tab_catalog, Icons.AutoMirrored.Outlined.MenuBook),
}

/** A history line in the calculator. */
internal data class CalcHistory(val expression: String, val result: String)

/** Everything the calculator keeps between tab switches. */
internal class CalculatorState {
    var input by mutableStateOf(TextFieldValue(""))
    var result by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    var angle by mutableStateOf(AngleMode.RADIANS)
    var ans by mutableStateOf(Complex.ZERO)
    val history = mutableStateListOf<CalcHistory>()
    val variables = mutableStateMapOf<String, Complex>()
    /** True right after `=` put the answer in the visor: operators keep chaining on it,
     *  anything else starts a fresh entry. */
    var justEvaluated by mutableStateOf(false)

    fun insert(text: String) {
        if (justEvaluated && CONTINUE_AFTER_EQUALS.none { text.startsWith(it) }) {
            input = TextFieldValue(text, TextRange(text.length))
            justEvaluated = false
            return
        }
        val value = input
        val start = value.selection.start.coerceIn(0, value.text.length)
        val end = value.selection.end.coerceIn(start, value.text.length)
        val next = value.text.replaceRange(start, end, text)
        input = TextFieldValue(next, TextRange(start + text.length))
        justEvaluated = false
    }

    fun backspace() {
        val value = input
        val start = value.selection.start.coerceIn(0, value.text.length)
        val end = value.selection.end.coerceIn(start, value.text.length)
        input = when {
            start != end -> TextFieldValue(value.text.removeRange(start, end), TextRange(start))
            start == 0 -> value
            else -> TextFieldValue(value.text.removeRange(start - 1, start), TextRange(start - 1))
        }
        justEvaluated = false
    }

    fun clear() {
        input = TextFieldValue("")
        result = ""
        error = null
        justEvaluated = false
    }

    fun evaluate() {
        val text = input.text.trim()
        if (text.isEmpty()) return
        error = null
        justEvaluated = false
        try {
            val assignment = ASSIGNMENT.matchEntire(text)
            if (assignment != null) {
                val name = assignment.groupValues[1]
                val rhs = assignment.groupValues[2]
                val value = eval(rhs)
                variables[name] = value
                ans = value
                val shown = Numbers.formatComplex(value)
                result = "$name = $shown"
                addHistory(text, shown)
            } else {
                val value = eval(text)
                ans = value
                result = Numbers.formatComplex(value)
                addHistory(text, result)
            }
            // The answer goes back into the visor, like a pocket calculator.
            input = TextFieldValue(result, TextRange(result.length))
            justEvaluated = true
        } catch (t: Throwable) {
            result = ""
            error = t.message ?: t.javaClass.simpleName
        }
    }

    private fun eval(text: String): Complex {
        val expr = ExpressionParser.parse(text)
        val scope = EvalScope(angle)
        scope.vars.putAll(variables)
        scope.ans = ans
        scope.maxIterations = 500_000
        return Evaluator.evaluate(expr, scope)
    }

    private fun addHistory(expression: String, value: String) {
        history.removeAll { it.expression == expression }
        history.add(0, CalcHistory(expression, value))
        if (history.size > 60) history.removeAt(history.lastIndex)
    }

    private companion object {
        val ASSIGNMENT = Regex("^([A-Za-z_][A-Za-z0-9_]*)\\s*=\\s*(.+)$")
        /** Keypad entries that keep chaining on a just-computed answer instead of starting over. */
        val CONTINUE_AFTER_EQUALS = setOf("+", "-", "*", "/", "^", "%", ")")
    }
}

/**
 * A canvas selection's expression, opened in Math Studio at [tab] (a [MathTab] name).
 */
data class MathStudioRequest(val tab: String, val expression: String, val tableCsv: String? = null)

/**
 * The full-screen maths workspace opened from a note or a canvas: calculator, 2D and 3D plots,
 * scalar and vector fields, numerical calculus, symbolic calculus, units and a searchable reference.
 * Every pane shares the app palette and the same text-field and button vocabulary so it reads as one
 * instrument rather than eight unrelated screens.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MathStudioScreen(
    onClose: () -> Unit,
    onInsertGraph: (ByteArray) -> Unit,
    onInsertMath: (String) -> Unit,
    initialAnim: MathAnimSpec? = null,
    initialRequest: MathStudioRequest? = null,
    initialData: String? = null,
    computeKey: String? = null,
    computeTitle: String? = null,
    onPlacePython: (PythonOutput) -> Unit = {},
    onEvictLean: () -> Unit = {},
    onPlaceMatrix: (MatrixEvalValue, Boolean) -> Unit = { _, _ -> },
    onPersist: ((String) -> Unit)? = null,
    leanBridge: LeanToolBridge? = null,
) {
    val palette = LocalPalette.current

    val calculator = remember { CalculatorState() }
    val solver = remember { SolverState() }
    val plot2d = remember { Plot2DState() }
    val plot3d = remember { Plot3DState() }
    val fields = remember { FieldState() }
    val calculus = remember { CalculusState() }
    val symbolic = remember { SymbolicState() }
    val units = remember { UnitState() }
    val data = remember { DataState() }
    val matrix = remember { MatrixState() }
    val python = remember { PythonNotebookState() }

    // Restore and apply opening requests synchronously before the first frame, so the selected
    // pane is already the saved/requested one on the very first composition. Doing this in a
    // LaunchedEffect painted the default Calculator pane for one frame before switching.
    val initialTab = remember {
        var chosen = MathTab.CALCULATOR.name
        if (initialData != null) {
            MathStudioData.restore(
                initialData, calculator, solver, plot2d, plot3d, fields, calculus, symbolic, units, data, matrix, python,
            )?.let { chosen = it }
        }
        if (initialAnim != null) {
            chosen = initialAnim.applyTo(plot2d, plot3d, fields)
        }
        if (initialRequest != null) {
            applyMathStudioRequest(initialRequest, plot2d, plot3d, symbolic, solver, data, matrix, python)
            chosen = initialRequest.tab
        }
        chosen
    }
    var tabName by rememberSaveable { mutableStateOf(initialTab) }
    val tab = MathTab.entries.firstOrNull { it.name == tabName } ?: MathTab.CALCULATOR
    val liveGraphTheme = rememberGraphTheme()
    val pythonKey = computeKey ?: remember(python) { "studio-" + System.identityHashCode(python) }
    val pythonTitle = computeTitle ?: stringResource(R.string.python_notebook)
    val latestInsertGraph by rememberUpdatedState(onInsertGraph)
    val latestInsertMath by rememberUpdatedState(onInsertMath)
    val latestPlacePython by rememberUpdatedState(onPlacePython)
    val latestPlaceMatrix by rememberUpdatedState(onPlaceMatrix)
    val latestPersist by rememberUpdatedState(onPersist)

    fun snapshotNow(): String = MathStudioData.capture(
        tabName, calculator, solver, plot2d, plot3d, fields, calculus, symbolic, units, data, matrix, python,
    )

    // Every exit path funnels through here so the note's workspace is stored before it closes.
    fun doClose() {
        onPersist?.let { runCatching { it(snapshotNow()) } }
        onClose()
    }
    BackHandler(onBack = ::doClose)

    // Whatever removes the studio (close button, back, tab closed underneath) stores it first.
    DisposableEffect(Unit) {
        onDispose { onPersist?.let { runCatching { it(snapshotNow()) } } }
    }

    // A debounced live copy, so killing the app with the studio open still keeps the workspace.
    LaunchedEffect(onPersist) {
        if (onPersist == null) return@LaunchedEffect
        snapshotFlow { snapshotNow() }
            .distinctUntilChanged()
            .drop(1)
            .debounce(2000)
            .collect { onPersist(it) }
    }

    DisposableEffect(Unit) {
        val callbacks = MathStudioCallbacks(
            insertImage = { bytes -> latestInsertGraph(bytes); true },
            insertMath = { latex -> latestInsertMath(latex); true },
            placePython = { output -> latestPlacePython(output); true },
            placeMatrix = { value, fraction -> latestPlaceMatrix(value, fraction); true },
            selectTab = { requested ->
                MathTab.entries.firstOrNull { it.name == requested }?.let { tabName = it.name }
            },
            lean = leanBridge,
        )
        val ctx = MathStudioApiContext(
            calculator = calculator,
            solver = solver,
            plot2d = plot2d,
            plot3d = plot3d,
            fields = fields,
            calculus = calculus,
            symbolic = symbolic,
            units = units,
            data = data,
            matrix = matrix,
            python = python,
            noteKey = pythonKey,
            noteTitle = pythonTitle,
            graphTheme = liveGraphTheme,
            tableStyle = com.xnotes.core.text.TableStyle(headerRow = true, banded = true),
            callbacks = callbacks,
        )
        val host = MathStudioLiveHost(
            ownerKey = pythonKey,
            execute = { name, args -> MathStudioApi.execute(name, args, ctx) },
            persist = { latestPersist?.invoke(snapshotNow()) },
        )
        MathStudioAutomation.attach(host)
        onDispose { MathStudioAutomation.detach(host) }
    }

    // Opening data was already restored synchronously above on the first composition. These
    // effects only handle a later request replacing the opening input without recreating the screen.
    var appliedData by remember { mutableStateOf(initialData) }
    LaunchedEffect(initialData) {
        if (initialData != null && initialData != appliedData) {
            appliedData = initialData
            val restored = MathStudioData.restore(
                initialData, calculator, solver, plot2d, plot3d, fields, calculus, symbolic, units, data, matrix, python,
            )
            if (restored != null) tabName = restored
        }
    }

    var appliedAnim by remember { mutableStateOf(initialAnim) }
    LaunchedEffect(initialAnim) {
        if (initialAnim != null && initialAnim != appliedAnim) {
            appliedAnim = initialAnim
            tabName = initialAnim.applyTo(plot2d, plot3d, fields)
        }
    }

    var appliedRequest by remember { mutableStateOf(initialRequest) }
    LaunchedEffect(initialRequest) {
        if (initialRequest != null && initialRequest != appliedRequest) {
            appliedRequest = initialRequest
            applyMathStudioRequest(initialRequest, plot2d, plot3d, symbolic, solver, data, matrix, python)
            tabName = initialRequest.tab
        }
    }

    // Tapping Reference in the calculator inserts the picked constant/function at the cursor
    // instead of replacing the expression; any other entry into the catalog replaces as before.
    var catalogInsert by rememberSaveable { mutableStateOf(false) }

    fun useInCalculator(text: String) {
        if (catalogInsert) calculator.insert(text)
        else {
            calculator.input = TextFieldValue(text, TextRange(text.length))
            calculator.justEvaluated = false
        }
        catalogInsert = false
        tabName = MathTab.CALCULATOR.name
    }

    // The current real-valued answer, if any, seeds the unit converter.
    val unitSeed = calculator.result
        .takeIf { it.isNotEmpty() && calculator.error == null }
        ?.let {
            if (calculator.ans.im == 0.0 && calculator.ans.re.isFinite()) Numbers.format(calculator.ans.re)
            else null
        }

    // Opaque to hover and touch: the note, canvas and toolbars behind the studio must never
    // receive pointer events while the studio is in front.
    Column(Modifier.fillMaxSize().background(palette.bg.toComposeColor()).keepsTouches()) {
        MathStudioBar(
            onClose = ::doClose,
            onOpenReference = {
                catalogInsert = true
                tabName = MathTab.CATALOG.name
            },
        )
        Box(
            Modifier
                .fillMaxWidth()
                .background(palette.bg.toComposeColor())
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .tutorialAnchor(TutorialAnchor.MATH_TABS),
        ) {
            FlowRow(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(panelColors().sheet)
                    .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.large)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (entry in MathTab.entries) {
                    val anchor = when (entry) {
                        MathTab.GRAPH_2D -> TutorialAnchor.MATH_TAB_GRAPH2D
                        MathTab.MATRIX -> TutorialAnchor.MATH_TAB_MATRIX
                        MathTab.PYTHON -> TutorialAnchor.MATH_TAB_PYTHON
                        else -> null
                    }
                    if (anchor != null) {
                        TutorialAnchorBox(anchor) {
                            MathTabChip(entry, selected = entry == tab) { tabName = entry.name }
                        }
                    } else {
                        MathTabChip(entry, selected = entry == tab) { tabName = entry.name }
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                MathTab.CALCULATOR -> CalculatorPane(
                    calculator,
                    onSendToUnits = { unitSeed?.let { units.value = it; tabName = MathTab.UNITS.name } },
                    sendToUnitsEnabled = unitSeed != null,
                    onOpenReference = { catalogInsert = true; tabName = MathTab.CATALOG.name },
                )
                MathTab.SOLVER -> SolverPane(solver, onInsertMath)
                MathTab.GRAPH_2D -> Plot2DPane(plot2d, onInsertGraph)
                MathTab.GRAPH_3D -> Plot3DPane(plot3d, onInsertGraph)
                MathTab.FIELDS -> FieldPane(fields, onInsertGraph)
                MathTab.CALCULUS -> CalculusPane(calculus)
                MathTab.DATA -> DataPane(data, onInsertGraph)
                MathTab.MATRIX -> MatrixPane(matrix, onPlaceResult = { value, fraction -> latestPlaceMatrix(value, fraction) })
                MathTab.PYTHON -> {
                    PythonPane(
                        python = python,
                        noteKey = pythonKey,
                        noteTitle = pythonTitle,
                        onPlaceOutput = onPlacePython,
                        onEvictLean = onEvictLean,
                    )
                }
                MathTab.SYMBOLIC -> SymbolicPane(symbolic)
                MathTab.UNITS -> UnitPane(units, onTakeResult = { v ->
                    val text = Numbers.format(v)
                    calculator.input = TextFieldValue(text, TextRange(text.length))
                    calculator.evaluate()
                    tabName = MathTab.CALCULATOR.name
                })
                MathTab.CATALOG -> CatalogPane(::useInCalculator)
            }
        }
    }
}

/** Heads like `y =`, `z =` or `f(x) =` stripped when an expression lands in a plotter. */
private val PLOT_HEAD_Y = Regex("^\\s*(?:y|f\\s*\\([^)]*\\))\\s*=(.+)$", RegexOption.DOT_MATCHES_ALL)
private val PLOT_HEAD_Z = Regex("^\\s*(?:z|f\\s*\\([^)]*\\))\\s*=(.+)$", RegexOption.DOT_MATCHES_ALL)
private val PLOT_HEAD_R = Regex("^\\s*r\\s*=(.+)$", RegexOption.DOT_MATCHES_ALL)

/**
 * Places a canvas selection's expression into symbolic calculus or one of the graphic
 * calculators. Equations keep their meaning: `y = …`/`f(x) = …` plot the right-hand side,
 * while `x`/`y` equations with no named head land in the implicit plotter.
 */
private fun applyMathStudioRequest(
    req: MathStudioRequest,
    plot2d: Plot2DState,
    plot3d: Plot3DState,
    symbolic: SymbolicState,
    solver: SolverState,
    data: DataState,
    matrix: MatrixState,
    python: PythonNotebookState,
) {
    if (req.tab == MathTab.PYTHON.name) {
        python.ensureCell()
        val expr = req.expression.trim()
        if (expr.isNotEmpty()) python.addCell(code = expr) else python.ensureCell()
        return
    }
    if (req.tab == MathTab.DATA.name) {
        val csv = req.tableCsv?.takeIf { it.isNotBlank() } ?: req.expression
        if (csv.isNotBlank()) data.importCsv(csv, DataImportMode.TABLE, "Table")
        return
    }
    if (req.tab == MathTab.MATRIX.name) {
        val csv = req.tableCsv?.takeIf { it.isNotBlank() }
        if (csv != null) {
            runCatching { matrix.importCsv(csv) }
                .onFailure { matrix.error = it.message ?: "Could not import the table" }
                .onSuccess { matrix.error = null }
        }
        val expr = req.expression.trim()
        if (expr.isNotEmpty() && csv == null) {
            matrix.input = TextFieldValue(expr, TextRange(expr.length))
        }
        return
    }
    val expr = req.expression.trim()
    if (expr.isEmpty()) return
    when (req.tab) {
        MathTab.SOLVER.name -> {
            solver.input = TextFieldValue(expr, TextRange(expr.length))
            solver.title = ""
            solver.result = ""
            solver.detail = null
            solver.latex = null
            solver.insertLatex = ""
            solver.error = null
            solver.odePoints = emptyList()
        }
        MathTab.SYMBOLIC.name -> {
            symbolic.expression = expr
            symbolic.title = ""
            symbolic.result = ""
            symbolic.detail = null
            symbolic.latex = null
            symbolic.error = null
        }
        MathTab.GRAPH_2D.name -> {
            val polar = PLOT_HEAD_R.matchEntire(expr)
            val head = polar ?: PLOT_HEAD_Y.matchEntire(expr)
            if (head != null) {
                plot2d.mode = if (polar != null) Plot2DMode.POLAR else Plot2DMode.CARTESIAN
                val body = head.groupValues[1].trim().ifEmpty { expr }
                plot2d.expressions = if (plot2d.expressions.isEmpty()) listOf(MathEntry(body))
                    else plot2d.expressions.toMutableList().also { it[0] = it[0].copy(text = body) }
            } else if ('=' in expr && ('x' in expr || 'y' in expr)) {
                plot2d.mode = Plot2DMode.IMPLICIT
                plot2d.implicitList = listOf(MathEntry(expr))
            } else {
                plot2d.mode = Plot2DMode.CARTESIAN
                plot2d.expressions = if (plot2d.expressions.isEmpty()) listOf(MathEntry(expr))
                    else plot2d.expressions.toMutableList().also { it[0] = it[0].copy(text = expr) }
            }
        }
        MathTab.GRAPH_3D.name -> {
            val head = PLOT_HEAD_Z.matchEntire(expr)
            if (head != null) {
                plot3d.mode = SurfaceMode.CARTESIAN
                plot3d.cartesianList = listOf(MathEntry(head.groupValues[1].trim().ifEmpty { expr }))
            } else if ('=' in expr && ('x' in expr || 'y' in expr || 'z' in expr)) {
                plot3d.mode = SurfaceMode.IMPLICIT
                plot3d.implicitList = listOf(MathEntry(expr))
            } else {
                plot3d.mode = SurfaceMode.CARTESIAN
                plot3d.cartesianList = listOf(MathEntry(expr))
            }
        }
    }
}

@Composable
private fun MathStudioBar(onClose: () -> Unit, onOpenReference: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(panelColors().sheet)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MathIconButton(XnotesIcons.prev, stringResource(R.string.math_close), onClick = onClose)
        Spacer(Modifier.width(4.dp))
        Box(
            Modifier
                .size(40.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(palette.selectionBackground.toComposeColor()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Functions,
                contentDescription = null,
                tint = palette.selectionForeground.toComposeColor(),
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.math_studio),
                color = palette.text.toComposeColor(),
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Text(
                stringResource(R.string.math_subtitle),
                color = palette.textDim.toComposeColor(),
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        Row(
            Modifier
                .clip(MaterialTheme.shapes.medium)
                .background(panelColors().card)
                .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.medium)
                .clickable(onClick = onOpenReference)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.MenuBook,
                contentDescription = null,
                tint = palette.accent.toComposeColor(),
                modifier = Modifier.size(18.dp),
            )
            Column {
                Text(
                    stringResource(R.string.math_open_reference),
                    color = palette.text.toComposeColor(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                Text(
                    stringResource(R.string.math_reference_count, MathCatalog.functions.size, MathCatalog.constants.size),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun MathTabChip(tab: MathTab, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    val fill by animateColorAsState(
        targetValue = if (selected) palette.selectionBackground.toComposeColor() else Color.Transparent,
        animationSpec = tween(120),
        label = "mathTabFill",
    )
    val iconInk by animateColorAsState(
        targetValue = (if (selected) palette.selectionForeground else palette.textDim).toComposeColor(),
        animationSpec = tween(120),
        label = "mathTabIcon",
    )
    val textInk by animateColorAsState(
        targetValue = (if (selected) palette.selectionForeground else palette.text).toComposeColor(),
        animationSpec = tween(120),
        label = "mathTabInk",
    )
    Row(
        Modifier
            .height(38.dp)
            .clip(shape)
            .background(fill)
            .border(
                1.dp,
                if (selected) Color.Transparent else palette.border.toComposeColor(),
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            tab.icon,
            contentDescription = null,
            tint = iconInk,
            modifier = Modifier.size(16.dp),
        )
        Text(
            stringResource(tab.labelRes),
            color = textInk,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------------- calculator

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalculatorPane(
    state: CalculatorState,
    onSendToUnits: () -> Unit,
    sendToUnitsEnabled: Boolean,
    onOpenReference: () -> Unit,
) {
    var historyOpen by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 760.dp
        if (wide) {
            Row(Modifier.fillMaxSize().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CalculatorBody(
                    state, Modifier.weight(1f),
                    onSendToUnits, sendToUnitsEnabled, onOpenReference,
                )
                HistoryPanel(state, Modifier.width(320.dp).fillMaxHeight())
            }
        } else {
            CalculatorBody(
                state, Modifier.fillMaxSize().padding(8.dp),
                onSendToUnits, sendToUnitsEnabled, onOpenReference,
                showHistoryAction = true,
                onOpenHistory = { historyOpen = true },
            )
        }
    }
    if (historyOpen) {
        SheetDialog(
            title = stringResource(R.string.math_history),
            onDismiss = { historyOpen = false },
            width = 440.dp,
            foot = {
                DialogButtons {
                    DialogButton(stringResource(R.string.close), kind = ButtonKind.CONFIRM, onClick = { historyOpen = false })
                }
            },
        ) {
            HistoryEntries(
                state,
                onPick = { expr ->
                    state.input = TextFieldValue(expr, TextRange(expr.length))
                    state.justEvaluated = false
                    historyOpen = false
                },
            )
        }
    }
}

@Composable
private fun CalculatorBody(
    state: CalculatorState,
    modifier: Modifier = Modifier,
    onSendToUnits: () -> Unit = {},
    sendToUnitsEnabled: Boolean = false,
    onOpenReference: () -> Unit = {},
    showHistoryAction: Boolean = false,
    onOpenHistory: () -> Unit = {},
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val totalH = maxHeight
        val pad = when {
            totalH < 360.dp -> 4.dp
            totalH < 520.dp -> 6.dp
            else -> 10.dp
        }
        val gap = when {
            totalH < 360.dp -> 3.dp
            totalH < 520.dp -> 5.dp
            else -> 8.dp
        }
        val cap = (totalH * 0.45f).coerceAtLeast(0.dp)
        val controlsH = (totalH * if (totalH < 520.dp) 0.35f else 0.36f).coerceIn(
            minOf(112.dp, cap),
            minOf(250.dp, cap),
        )
        Column(Modifier.fillMaxSize().padding(pad), verticalArrangement = Arrangement.spacedBy(gap)) {
            CalculatorControlsCard(
                state = state,
                onSendToUnits = onSendToUnits,
                sendToUnitsEnabled = sendToUnitsEnabled,
                onOpenReference = onOpenReference,
                showHistoryAction = showHistoryAction,
                onOpenHistory = onOpenHistory,
                modifier = Modifier.fillMaxWidth().height(controlsH),
            )
            CalculatorKeypad(state, Modifier.fillMaxWidth().weight(1f))
        }
    }
}

@Composable
private fun CalculatorControlsCard(
    state: CalculatorState,
    onSendToUnits: () -> Unit,
    sendToUnitsEnabled: Boolean,
    onOpenReference: () -> Unit,
    showHistoryAction: Boolean,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    BoxWithConstraints(modifier) {
        val cardPad = if (maxHeight < 140.dp) 5.dp else 8.dp
        MathCard(Modifier.fillMaxSize(), padding = cardPad) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val innerH = maxHeight
                val gap = if (innerH < 120.dp) 4.dp else 6.dp
                val buttonH = when {
                    innerH >= 180.dp -> 38.dp
                    innerH >= 120.dp -> 32.dp
                    else -> 26.dp
                }
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    if (innerH >= 62.dp) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                stringResource(R.string.math_expression).uppercase(),
                                color = palette.textDim.toComposeColor(),
                                fontSize = if (innerH < 150.dp) 9.sp else 10.sp,
                                letterSpacing = 1.2.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (showHistoryAction) {
                                CalcMiniIconButton(
                                    Icons.Outlined.History,
                                    stringResource(R.string.math_history),
                                    if (innerH < 130.dp) 24.dp else 28.dp,
                                    onOpenHistory,
                                )
                            }
                            AngleChip(state, compact = innerH < 140.dp)
                        }
                    }
                    if (state.variables.isNotEmpty() && innerH >= 150.dp) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            for ((k, v) in state.variables) {
                                MathChip("$k = ${Numbers.formatComplex(v)}", selected = false) { state.insert(k) }
                            }
                        }
                    }
                    CalculatorVisor(state, Modifier.fillMaxWidth().weight(1f))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (innerH < 120.dp) 4.dp else 6.dp),
                    ) {
                        CalcActionButton(
                            stringResource(R.string.math_evaluate),
                            Modifier.weight(1.15f),
                            primary = true,
                            height = buttonH,
                            onClick = { state.evaluate() },
                        )
                        CalcActionButton(
                            stringResource(R.string.math_clear),
                            Modifier.weight(0.75f),
                            height = buttonH,
                            onClick = { state.clear() },
                        )
                        CalcActionButton(
                            stringResource(R.string.math_send_to_units),
                            Modifier.weight(1.35f),
                            height = buttonH,
                            enabled = sendToUnitsEnabled,
                            onClick = onSendToUnits,
                        )
                        CalcActionButton(
                            stringResource(R.string.math_open_reference),
                            Modifier.weight(1.0f),
                            height = buttonH,
                            onClick = onOpenReference,
                        )
                    }
                }
            }
        }
    }
}

/** Non-editable calculator visor: keypad input always works without focusing it or opening the IME. */
@Composable
private fun CalculatorVisor(state: CalculatorState, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    val scroll = rememberScrollState()
    val inputText = state.input.text
    val maxScroll = scroll.maxValue
    LaunchedEffect(inputText, maxScroll) { scroll.scrollTo(maxScroll) }
    BoxWithConstraints(
        modifier
            .clip(shape)
            .background(panelColors().well)
            .border(
                1.dp,
                if (state.error != null) palette.danger.toComposeColor().copy(alpha = 0.55f) else palette.border.toComposeColor(),
                shape,
            )
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .tutorialAnchor(TutorialAnchor.MATH_EXPRESSION),
    ) {
        val error = state.error
        val innerH = maxHeight
        val hSp = with(LocalDensity.current) { innerH.toSp().value }
        val fontSize = (hSp * 0.44f).coerceIn(11f, 30f).sp
        if (error != null && innerH < 44.dp) {
            Text(
                error,
                color = palette.danger.toComposeColor(),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                Box(
                    Modifier.fillMaxWidth().then(if (error != null) Modifier.weight(1f) else Modifier),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(Modifier.horizontalScroll(scroll)) {
                        Text(
                            inputText.ifEmpty { "0" },
                            color = if (inputText.isEmpty()) palette.textDim.toComposeColor() else palette.text.toComposeColor(),
                            fontSize = fontSize,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                if (error != null) {
                    Text(
                        error,
                        color = palette.danger.toComposeColor(),
                        fontSize = (fontSize.value * 0.42f).coerceIn(9f, 12f).sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun CalcMiniIconButton(
    icon: ImageVector,
    description: String,
    size: Dp,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Box(
        Modifier.size(size).clip(MaterialTheme.shapes.small).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = palette.accent.toComposeColor(),
            modifier = Modifier.size(size * 0.68f),
        )
    }
}

@Composable
private fun CalcActionButton(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    height: Dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Box(
        modifier
            .height(height)
            .clip(shape)
            .background(
                when {
                    primary && enabled -> palette.accent.toComposeColor()
                    primary -> panelColors().raised
                    else -> panelColors().well
                },
            )
            .border(
                1.dp,
                when {
                    primary && enabled -> palette.accent.toComposeColor()
                    else -> palette.border.toComposeColor()
                },
                shape,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = when {
                primary && enabled -> palette.onAccent.toComposeColor()
                !enabled -> palette.disabled.toComposeColor()
                else -> palette.text.toComposeColor()
            },
            fontSize = 12.sp,
            fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AngleChip(state: CalculatorState, compact: Boolean = false) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.small
    val degrees = state.angle == AngleMode.DEGREES
    Box(
        Modifier
            .clip(shape)
            .background(palette.selectionBackground.toComposeColor())
            .border(1.dp, Color.Transparent, shape)
            .clickable {
                state.angle = if (degrees) AngleMode.RADIANS else AngleMode.DEGREES
            }
            .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 3.dp else 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(if (degrees) R.string.math_angle_deg else R.string.math_angle_rad),
            color = palette.selectionForeground.toComposeColor(),
            fontSize = if (compact) 10.sp else 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun HistoryPanel(state: CalculatorState, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    MathCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
                Icons.Outlined.History,
                contentDescription = null,
                tint = palette.accent.toComposeColor(),
                modifier = Modifier.size(18.dp),
            )
            Text(
                stringResource(R.string.math_history),
                color = palette.text.toComposeColor(),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (state.history.isNotEmpty()) {
                Box(
                    Modifier
                        .clip(MaterialTheme.shapes.small)
                        .background(panelColors().well)
                        .clickable { state.history.clear() }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                ) {
                    Text(
                        stringResource(R.string.math_clear_history),
                        color = palette.accent.toComposeColor(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (state.history.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(panelColors().well)
                    .padding(12.dp),
            ) {
                MathHint(stringResource(R.string.math_no_history))
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(state.history) { item ->
                    HistoryRow(item) {
                        state.input = TextFieldValue(item.expression, TextRange(item.expression.length))
                        state.justEvaluated = false
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryEntries(state: CalculatorState, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    if (state.history.isEmpty()) {
        Box(
            modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(panelColors().well)
                .padding(12.dp),
        ) {
            MathHint(stringResource(R.string.math_no_history))
        }
    } else {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            state.history.forEach { item -> HistoryRow(item) { onPick(item.expression) } }
        }
    }
}

@Composable
private fun HistoryRow(item: CalcHistory, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(panelColors().well)
            .border(1.dp, palette.border.toComposeColor().copy(alpha = 0.6f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            item.expression,
            color = palette.textDim.toComposeColor(),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "= ${item.result}",
            color = palette.text.toComposeColor(),
            fontSize = 14.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private enum class KeyKind { NUMBER, FUNCTION, OPERATOR, ACTION }

private enum class KeyAction { INSERT, CLEAR, BACKSPACE, EVALUATE }

private data class CalcKey(
    val label: String,
    val insert: String = label,
    val kind: KeyKind = KeyKind.NUMBER,
    val action: KeyAction = KeyAction.INSERT,
    val weight: Float = 1f,
)

private val CALC_ROWS: List<List<CalcKey>> = listOf(
    listOf(
        CalcKey("sin", "sin(", KeyKind.FUNCTION), CalcKey("cos", "cos(", KeyKind.FUNCTION),
        CalcKey("tan", "tan(", KeyKind.FUNCTION), CalcKey("ln", "ln(", KeyKind.FUNCTION),
        CalcKey("log", "log(", KeyKind.FUNCTION),
    ),
    listOf(
        CalcKey("asin", "asin(", KeyKind.FUNCTION), CalcKey("acos", "acos(", KeyKind.FUNCTION),
        CalcKey("atan", "atan(", KeyKind.FUNCTION), CalcKey("sinh", "sinh(", KeyKind.FUNCTION),
        CalcKey("cosh", "cosh(", KeyKind.FUNCTION),
    ),
    listOf(
        CalcKey("tanh", "tanh(", KeyKind.FUNCTION), CalcKey("√", "sqrt(", KeyKind.FUNCTION),
        CalcKey("x²", "^2", KeyKind.FUNCTION), CalcKey("xʸ", "^", KeyKind.FUNCTION),
        CalcKey("1/x", "1/(", KeyKind.FUNCTION),
    ),
    listOf(
        CalcKey("rand", "rand()", KeyKind.FUNCTION), CalcKey("randint", "randint(", KeyKind.FUNCTION),
        CalcKey("randn", "randn()", KeyKind.FUNCTION), CalcKey("n!", "!", KeyKind.OPERATOR),
        CalcKey("%", "%", KeyKind.OPERATOR),
    ),
    listOf(
        CalcKey("(", "(", KeyKind.OPERATOR), CalcKey(")", ")", KeyKind.OPERATOR),
        CalcKey("π", "pi", KeyKind.FUNCTION), CalcKey("e", "e", KeyKind.FUNCTION),
        CalcKey("i", "i", KeyKind.FUNCTION),
    ),
    listOf(
        CalcKey("7", "7"), CalcKey("8", "8"), CalcKey("9", "9"), CalcKey("÷", "/", KeyKind.OPERATOR),
        CalcKey("C", kind = KeyKind.ACTION, action = KeyAction.CLEAR),
    ),
    listOf(
        CalcKey("4", "4"), CalcKey("5", "5"), CalcKey("6", "6"), CalcKey("×", "*", KeyKind.OPERATOR),
        CalcKey("⌫", kind = KeyKind.ACTION, action = KeyAction.BACKSPACE),
    ),
    listOf(
        CalcKey("1", "1"), CalcKey("2", "2"), CalcKey("3", "3"), CalcKey("−", "-", KeyKind.OPERATOR),
        CalcKey("Ans", "ans", KeyKind.FUNCTION),
    ),
    listOf(
        CalcKey("0", "0"), CalcKey(".", "."), CalcKey("+", "+", KeyKind.OPERATOR),
        CalcKey("=", kind = KeyKind.ACTION, action = KeyAction.EVALUATE, weight = 2f),
    ),
)

@Composable
private fun CalculatorKeypad(state: CalculatorState, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    BoxWithConstraints(modifier) {
        val cardPad = when {
            maxHeight < 280.dp -> 4.dp
            maxHeight < 460.dp -> 6.dp
            else -> 10.dp
        }
        MathCard(Modifier.fillMaxSize(), padding = cardPad) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // Wide, short panes put the two logical key groups side by side so keys stay large.
                val sideBySide = maxWidth >= 560.dp && maxWidth > maxHeight * 1.25f
                val shortest = minOf(maxWidth.value, maxHeight.value)
                val gap = when {
                    shortest < 260f -> 2.dp
                    shortest < 420f -> 4.dp
                    else -> 6.dp
                }
                if (sideBySide) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        CalcKeyRows(state, CALC_ROWS.take(5), Modifier.weight(1f).fillMaxHeight(), gap)
                        Box(Modifier.width(1.dp).fillMaxHeight().background(palette.border.toComposeColor().copy(alpha = 0.6f)))
                        CalcKeyRows(state, CALC_ROWS.drop(5), Modifier.weight(1f).fillMaxHeight(), gap)
                    }
                } else {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                        CalcKeyRows(state, CALC_ROWS.take(5), Modifier.fillMaxWidth().weight(5f), gap)
                        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor().copy(alpha = 0.6f)))
                        CalcKeyRows(state, CALC_ROWS.drop(5), Modifier.fillMaxWidth().weight(4f), gap)
                    }
                }
            }
        }
    }
}

@Composable
private fun CalcKeyRows(
    state: CalculatorState,
    rows: List<List<CalcKey>>,
    modifier: Modifier = Modifier,
    gap: Dp,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        for (row in rows) {
            Row(
                Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                for (key in row) {
                    CalcKeyButton(key, Modifier.weight(key.weight).fillMaxHeight()) {
                        when (key.action) {
                            KeyAction.INSERT -> state.insert(key.insert.ifEmpty { key.label })
                            KeyAction.CLEAR -> state.clear()
                            KeyAction.BACKSPACE -> state.backspace()
                            KeyAction.EVALUATE -> state.evaluate()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalcKeyButton(key: CalcKey, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val panel = panelColors()
    val shape = MaterialTheme.shapes.medium
    val isEquals = key.action == KeyAction.EVALUATE
    val isDanger = key.label == "C"
    val isUtil = key.label == "⌫"
    val bg = when {
        isEquals -> palette.accent.toComposeColor()
        isDanger -> palette.danger.toComposeColor().copy(alpha = 0.12f)
        isUtil -> panel.raised
        key.kind == KeyKind.NUMBER -> panel.well
        key.kind == KeyKind.OPERATOR -> palette.accent.toComposeColor().copy(alpha = 0.16f)
        else -> panel.raised
    }
    val border = when {
        isEquals -> palette.accent.toComposeColor()
        isDanger -> palette.danger.toComposeColor().copy(alpha = 0.45f)
        key.kind == KeyKind.OPERATOR -> palette.accent.toComposeColor().copy(alpha = 0.45f)
        else -> palette.border.toComposeColor()
    }
    val fg = when {
        isEquals -> palette.onAccent.toComposeColor()
        isDanger -> palette.danger.toComposeColor()
        key.kind == KeyKind.OPERATOR -> palette.accent.toComposeColor()
        else -> palette.text.toComposeColor()
    }
    BoxWithConstraints(
        modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val density = LocalDensity.current
        val hSp = with(density) { maxHeight.toSp().value }
        val wSp = with(density) { maxWidth.toSp().value }
        val base = when {
            key.label.length > 4 -> 11f
            key.label.length > 3 -> 12f
            key.kind == KeyKind.NUMBER -> 20f
            else -> 14f
        }
        val fontSize = minOf(
            base,
            hSp * 0.46f,
            wSp / (key.label.length.coerceAtLeast(1) * 0.7f),
        ).coerceAtLeast(7f).sp
        Text(
            key.label,
            color = fg,
            fontSize = fontSize,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (key.kind == KeyKind.NUMBER || isEquals) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
        )
    }
}

// ------------------------------------------------------------------------------------- catalog

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogPane(onUse: (String) -> Unit) {
    val palette = LocalPalette.current
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    val q = query.trim().lowercase()
    val categories = remember { listOf<String?>(null) + MathCatalog.categories + "Constants" }
    val shownFunctions = MathCatalog.functions.filter { f ->
        (category == null || (category != "Constants" && f.category == category)) &&
            (q.isEmpty() || f.name.lowercase().contains(q) || f.aliases.any { it.lowercase().contains(q) } ||
                f.syntax.lowercase().contains(q) || f.description.lowercase().contains(q))
    }
    val shownConstants = if (category == null || category == "Constants") {
        MathCatalog.constants.filter {
            q.isEmpty() || it.name.lowercase().contains(q) || it.value.lowercase().contains(q) ||
                it.description.lowercase().contains(q)
        }
    } else emptyList()

    Column(Modifier.fillMaxSize().padding(10.dp)) {
        MathCard(Modifier.fillMaxWidth()) {
            MathTextField(
                value = query,
                onValueChange = { query = it },
                label = stringResource(R.string.math_catalog_search),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (entry in categories) {
                    val label = entry ?: stringResource(R.string.math_catalog_all)
                    MathChip(label, selected = category == entry) { category = entry }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.math_catalog_count, shownFunctions.size + shownConstants.size),
                    color = palette.accent.toComposeColor(),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.width(8.dp))
                MathHint(stringResource(R.string.math_catalog_hint), Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (shownConstants.isNotEmpty()) {
                item("constants-header") {
                    CatalogSectionHeader(stringResource(R.string.math_catalog_constants), shownConstants.size)
                }
                items(shownConstants, key = { "const:${it.name}" }) { c ->
                    CatalogRow(
                        title = c.name,
                        detail = c.value,
                        description = c.description,
                        constant = true,
                        onClick = { onUse(c.name) },
                    )
                }
            }
            if (shownFunctions.isNotEmpty()) {
                item("functions-header") {
                    CatalogSectionHeader(stringResource(R.string.math_catalog_functions), shownFunctions.size)
                }
                items(shownFunctions, key = { "fn:${it.name}" }) { f ->
                    CatalogRow(
                        title = f.syntax,
                        detail = f.category,
                        description = f.description,
                        constant = false,
                        onClick = { onUse("${f.name}(") },
                    )
                }
            }
            if (shownFunctions.isEmpty() && shownConstants.isEmpty()) {
                item("empty") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .background(panelColors().well)
                            .padding(18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        MathHint(stringResource(R.string.math_catalog_empty))
                    }
                }
            }
            item("bottom-space") { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun CatalogSectionHeader(title: String, count: Int) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(palette.accent.toComposeColor()),
        )
        Text(
            title.uppercase(),
            color = palette.text.toComposeColor(),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.1.sp,
            modifier = Modifier.weight(1f),
        )
        Text("$count", color = palette.textDim.toComposeColor(), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun CatalogRow(
    title: String,
    detail: String,
    description: String,
    constant: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(panelColors().card)
            .border(1.dp, palette.border.toComposeColor(), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(shape)
                .background(panelColors().well),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (constant) Icons.Outlined.Science else Icons.Outlined.Functions,
                contentDescription = null,
                tint = palette.accent.toComposeColor(),
                modifier = Modifier.size(19.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    title,
                    color = palette.text.toComposeColor(),
                    fontSize = 15.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    detail,
                    color = palette.accent.toComposeColor(),
                    fontSize = 10.sp,
                    fontFamily = if (constant) FontFamily.Monospace else FontFamily.Default,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 150.dp),
                )
            }
            if (description.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    description,
                    color = palette.textDim.toComposeColor(),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            Modifier
                .size(30.dp)
                .clip(MaterialTheme.shapes.small)
                .background(panelColors().well),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Add,
                contentDescription = stringResource(R.string.math_use_in_calculator),
                tint = palette.accent.toComposeColor(),
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

// -------------------------------------------------------------------------------- shared bits

/** The standard grouped card of every Math Studio pane, styled like the app's sheet cards. */
@Composable
internal fun MathCard(
    modifier: Modifier = Modifier,
    padding: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.large
    Column(
        modifier
            .clip(shape)
            .background(panelColors().card)
            .border(1.dp, palette.border.toComposeColor(), shape)
            .padding(padding),
        content = content,
    )
}

@Composable
internal fun MathSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = LocalPalette.current.text.toComposeColor(),
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 19.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
internal fun MathHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = LocalPalette.current.textDim.toComposeColor(),
        fontSize = 11.sp,
        lineHeight = 15.sp,
        modifier = modifier,
    )
}

@Composable
internal fun MathPrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Box(
        modifier
            .height(44.dp)
            .defaultMinSize(minWidth = 64.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(if (enabled) palette.accent.toComposeColor() else panelColors().raised)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) palette.onAccent.toComposeColor() else palette.disabled.toComposeColor(),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun MathSecondaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Box(
        modifier
            .height(44.dp)
            .clip(shape)
            .background(panelColors().well)
            .border(1.dp, palette.border.toComposeColor(), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) palette.text.toComposeColor() else palette.disabled.toComposeColor(),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun MathIconButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    tint: Color? = null,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Box(
        Modifier
            .size(42.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = tint ?: (if (enabled) palette.textDim else palette.disabled).toComposeColor(),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
internal fun MathChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Text(
        text,
        color = (if (selected) palette.selectionForeground else palette.textDim).toComposeColor(),
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 1,
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) palette.selectionBackground.toComposeColor() else panelColors().well)
            .border(
                1.dp,
                if (selected) Color.Transparent else palette.border.toComposeColor(),
                MaterialTheme.shapes.small,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 8.dp),
    )
}

@Composable
internal fun MathTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    onDone: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier,
        singleLine = singleLine,
        minLines = minLines,
        textStyle = TextStyle(
            color = LocalPalette.current.text.toComposeColor(),
            fontSize = 14.sp,
            fontFamily = FontFamily.Monospace,
        ),
        keyboardOptions = KeyboardOptions(imeAction = if (singleLine) ImeAction.Done else ImeAction.Default),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        colors = mathFieldColors(),
        shape = MaterialTheme.shapes.medium,
    )
}

@Composable
internal fun mathFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = LocalPalette.current.text.toComposeColor(),
    unfocusedTextColor = LocalPalette.current.text.toComposeColor(),
    focusedBorderColor = LocalPalette.current.accent.toComposeColor(),
    unfocusedBorderColor = LocalPalette.current.border.toComposeColor(),
    focusedLabelColor = LocalPalette.current.accent.toComposeColor(),
    unfocusedLabelColor = LocalPalette.current.textDim.toComposeColor(),
    cursorColor = LocalPalette.current.accent.toComposeColor(),
    focusedContainerColor = panelColors().well,
    unfocusedContainerColor = panelColors().well,
)

/** A result block shared by the calculus, symbolic and unit panes. */
@Composable
internal fun MathResultCard(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    isError: Boolean = false,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(panelColors().well)
            .border(
                1.dp,
                (if (isError) palette.danger else palette.border).toComposeColor(),
                shape,
            )
            .padding(12.dp),
    ) {
        Text(
            title.uppercase(),
            color = (if (isError) palette.danger else palette.textDim).toComposeColor(),
            fontSize = 10.sp,
            letterSpacing = 1.1.sp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            value,
            color = if (isError) palette.danger.toComposeColor() else palette.text.toComposeColor(),
            fontSize = 18.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
        )
        if (detail != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                detail,
                color = palette.textDim.toComposeColor(),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                lineHeight = 15.sp,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MathToolSelector(
    options: List<Pair<String, String>>,
    selected: String,
    modifier: Modifier = Modifier,
    onSelect: (String) -> Unit,
) {
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for ((key, label) in options) {
            MathChip(label, selected = key == selected) { onSelect(key) }
        }
    }
}

/** A compact labelled number field used throughout the scientific panes. */
@Composable
internal fun MathNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    MathTextField(value, onValueChange, label, modifier, singleLine = true)
}

@Composable
internal fun RowScope.MathWeightedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    weight: Float = 1f,
) {
    MathTextField(value, onValueChange, label, Modifier.weight(weight))
}

@Composable
internal fun MathDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(LocalPalette.current.border.toComposeColor().copy(alpha = 0.6f)))
}
