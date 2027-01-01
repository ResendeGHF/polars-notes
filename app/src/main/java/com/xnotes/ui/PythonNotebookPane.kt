package com.xnotes.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.hrm.latex.renderer.Latex
import com.hrm.latex.renderer.model.LatexConfig
import com.xnotes.R
import com.xnotes.core.model.Stroke as InkStroke
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolConfig
import com.xnotes.platform.HandwritingOcr
import com.xnotes.platform.HeavyEnginePolicy
import com.xnotes.platform.LeanEngineState
import com.xnotes.python.ComputeManager
import com.xnotes.python.KernelResult
import com.xnotes.python.PythonHeavyImports
import com.xnotes.python.KernelSessionState
import com.xnotes.python.KernelStatus
import com.xnotes.python.KIND_CODE
import com.xnotes.python.KIND_MARKDOWN
import com.xnotes.python.KernelVariable
import com.xnotes.python.JupyterNotebook
import com.xnotes.python.NotebookCell
import com.xnotes.python.PythonPackagesDialog
import com.xnotes.python.PythonEngineState
import com.xnotes.python.PythonNotebookState
import com.xnotes.python.PythonOutput
import com.xnotes.python.SandboxFile
import com.xnotes.python.SandboxStore
import com.xnotes.python.engineBadgeColor
import com.xnotes.python.engineStateLabel
import com.xnotes.python.formatRam
import com.xnotes.python.kernelStatusColor
import com.xnotes.python.kernelStatusLabel
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Base64
import java.util.Locale

private const val MAX_IMPORT_BYTES = 8 * 1024 * 1024
private val ALLOWED_IMPORT_EXT = setOf("csv", "txt", "json", "png", "jpg", "jpeg", "webp", "bmp", "gif")

// ------------------------------------------------------------------------------------ pane

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PythonPane(
    python: PythonNotebookState,
    noteKey: String,
    noteTitle: String,
    onPlaceOutput: (PythonOutput) -> Unit,
    onEvictLean: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current
    val engine by ComputeManager.engine.collectAsState()
    val sessions by ComputeManager.sessions.collectAsState()
    val session = sessions.firstOrNull { it.key == noteKey }
    val sandboxDir = remember(noteKey) { ComputeManager.sandboxDirFor(noteKey) }
    var activeCellId by remember(noteKey) { mutableStateOf<String?>(python.cells.lastOrNull()?.id) }
    var importOpen by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }
    var inkCellId by remember { mutableStateOf<String?>(null) }
    var packagesOpen by remember { mutableStateOf(false) }
    var markdownEditId by remember(noteKey) { mutableStateOf<String?>(null) }
    var busyImport by remember { mutableStateOf(false) }
    var notebookTransferBusy by remember { mutableStateOf(false) }
    var pendingNotebookExport by remember { mutableStateOf<String?>(null) }
    var sandboxStamps by remember(noteKey) { mutableStateOf<Map<String, SandboxStore.FileStamp>>(emptyMap()) }
    var refreshJob by remember(noteKey) { mutableStateOf<Job?>(null) }
    var pendingPythonAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingHeavyModules by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingHeavyAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val approvedHeavy = remember { mutableSetOf<String>() }

    // On compact/memory-starved devices only one of Lean/Python should be resident. The Lean
    // studio saves its source on close; the notebook document itself is never discarded here.
    fun requestPythonAccess(action: () -> Unit) {
        if (LeanEngineState.isActive() && HeavyEnginePolicy.shouldSerialize(context)) {
            pendingPythonAction = action
        } else {
            action()
        }
    }

    fun runWithGuards(code: String, action: () -> Unit) {
        val constrained = HeavyEnginePolicy.shouldSerialize(context)
        val heavy = if (constrained) PythonHeavyImports.heavyModules(code) else emptyList()
        val key = heavy.joinToString(",")
        if (heavy.isNotEmpty() && key !in approvedHeavy) {
            pendingHeavyModules = heavy
            pendingHeavyAction = { requestPythonAccess(action) }
        } else {
            requestPythonAccess(action)
        }
    }

    // Opening the pane registers this note's logical kernel and restores its sandbox files,
    // but never boots the Python engine: the user starts it explicitly with the Start engine button.
    LaunchedEffect(noteKey) {
        python.ensureCell()
        activeCellId = python.cells.lastOrNull()?.id
        ComputeManager.register(noteKey, noteTitle, sandboxDir.absolutePath, python.allowBackground)
        val restored = withContext(Dispatchers.IO) {
            if (python.files.isNotEmpty()) SandboxStore.restoreFiles(sandboxDir, python.files.toList())
            SandboxStore.stampsFor(sandboxDir, python.files.toList())
        }
        sandboxStamps = restored
    }
    LaunchedEffect(activeCellId, python.cells.size) {
        if (python.cells.none { it.id == activeCellId }) activeCellId = python.cells.lastOrNull()?.id
    }
    LaunchedEffect(session?.allowBackground) {
        session?.allowBackground?.let { python.allowBackground = it }
    }
    var lastGeneration by remember(noteKey) { mutableStateOf<Int?>(null) }
    LaunchedEffect(session?.generation) {
        val g = session?.generation
        if (lastGeneration != null && g != null && g != lastGeneration) {
            python.variables = emptyList()
        }
        if (g != null) lastGeneration = g
    }

    fun refreshSandbox() {
        refreshJob?.cancel()
        val previous = python.files.toList()
        val oldStamps = sandboxStamps
        refreshJob = scope.launch {
            val scan = withContext(Dispatchers.IO) { SandboxStore.scanIncremental(sandboxDir, previous, oldStamps) }
            sandboxStamps = scan.stamps
            if (scan.changed) python.replaceFiles(scan.files)
        }
    }

    fun submitRun(cell: NotebookCell) {
        if (cell.busy || cell.code.isBlank() || cell.isMarkdown) return
        cell.clearResult()
        cell.running = true
        cell.queued = true
        cell.cancelRequested = false
        activeCellId = cell.id
        ComputeManager.submitCell(noteKey, cell.id, cell.code, sandboxDir.absolutePath) { result ->
            cell.applyResult(result)
            if (!result.cancelled) python.variables = result.variables
            refreshSandbox()
        }
    }

    fun runCell(cell: NotebookCell) {
        if (cell.busy || cell.code.isBlank() || cell.isMarkdown) return
        runWithGuards(cell.code) { submitRun(cell) }
    }

    fun runAll() {
        val cells = python.cells.filter { it.isCode && it.code.isNotBlank() && !it.busy }
        if (cells.isEmpty()) return
        val code = cells.joinToString("\n") { it.code }
        runWithGuards(code) { for (cell in cells) submitRun(cell) }
    }

    fun restartKernel() {
        ComputeManager.restartSession(noteKey)
        python.variables = emptyList()
    }

    fun restartAndRunAll() {
        restartKernel()
        runAll()
    }

    fun interruptKernel() {
        ComputeManager.cancelTasks(noteKey)
    }

    fun clearAllOutputs() {
        python.clearAllOutputs()
    }

    fun shutdownKernel() {
        ComputeManager.shutdownSession(noteKey)
        python.variables = emptyList()
    }

    fun addCodeCell(index: Int? = null) {
        val added = if (index == null) python.addCell() else python.addCellAt(index)
        activeCellId = added.id
        markdownEditId = null
    }

    fun addMarkdownCell(index: Int? = null) {
        val added = if (index == null) python.addCell(kind = KIND_MARKDOWN) else python.addCellAt(index, kind = KIND_MARKDOWN)
        activeCellId = added.id
        markdownEditId = added.id
    }

    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        busyImport = true
        importError = null
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val imported = ArrayList<SandboxFile>()
                val failures = ArrayList<String>()
                for (uri in uris) {
                    val name = queryDisplayName(context, uri)
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (ext !in ALLOWED_IMPORT_EXT) {
                        failures.add(name)
                        continue
                    }
                    val bytes = runCatching { readLimited(context.contentResolver.openInputStream(uri), MAX_IMPORT_BYTES) }.getOrNull()
                    if (bytes == null) {
                        failures.add(name)
                        continue
                    }
                    val mime = context.contentResolver.getType(uri) ?: SandboxStore.mimeFor(name)
                    val file = SandboxStore.importFile(sandboxDir, name, bytes, mime)
                    if (file == null) failures.add(name) else imported.add(file)
                }
                imported to failures
            }
            val (imported, failures) = outcome
            if (imported.isNotEmpty()) {
                val merged = LinkedHashMap<String, SandboxFile>()
                for (file in python.files) merged[file.name] = file
                for (file in imported) merged[file.name] = file
                python.replaceFiles(merged.values.sortedBy { it.name })
                sandboxStamps = withContext(Dispatchers.IO) { SandboxStore.stampsFor(sandboxDir, python.files.toList()) }
            }
            importError = when {
                failures.isNotEmpty() -> context.getString(R.string.python_import_failed, failures.joinToString(", "))
                imported.isEmpty() -> context.getString(R.string.python_import_empty)
                else -> null
            }
            busyImport = false
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> importUris(uris) }

    fun place(output: PythonOutput) {
        if ((output.type == "text" || output.type == "markdown") && output.text.isBlank()) return
        if (output.type == "latex" && output.latex.isBlank()) return
        if (output.type == "image" && output.imageBase64.isEmpty()) return
        onPlaceOutput(output)
    }

    val notebookBusy = python.cells.any { it.busy } || session?.status == KernelStatus.RUNNING || session?.status == KernelStatus.QUEUED
    val hasOutputs = python.cells.any { it.hasOutput }

    fun importNotebookUri(uri: Uri?) {
        if (uri == null || notebookTransferBusy || notebookBusy) return
        notebookTransferBusy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = readLimited(context.contentResolver.openInputStream(uri), JupyterNotebook.MAX_BYTES)
                        ?: throw JupyterNotebook.JupyterNotebookException(JupyterNotebook.Error.UNREADABLE)
                    JupyterNotebook.parse(bytes.toString(Charsets.UTF_8))
                }
            }
            notebookTransferBusy = false
            result.onSuccess { imported ->
                python.replaceCells(imported)
                python.variables = emptyList()
                // Replace the imported notebook's namespace without booting the engine when dormant.
                if (session != null && session.status != KernelStatus.DORMANT) ComputeManager.restartSession(noteKey)
                activeCellId = python.cells.lastOrNull()?.id
                markdownEditId = null
                Toast.makeText(context, context.getString(R.string.python_jupyter_imported), Toast.LENGTH_SHORT).show()
            }.onFailure { failure ->
                val reason = when (failure) {
                    is JupyterNotebook.JupyterNotebookException -> context.getString(jupyterErrorRes(failure.error))
                    else -> context.getString(R.string.python_jupyter_error_unreadable)
                }
                Toast.makeText(
                    context,
                    context.getString(R.string.python_jupyter_import_failed, reason),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    val notebookImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> importNotebookUri(uri) }
    val notebookExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val payload = pendingNotebookExport
        pendingNotebookExport = null
        if (uri == null || payload == null) {
            notebookTransferBusy = false
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = context.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("No output stream")
                    stream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                }.isSuccess
            }
            notebookTransferBusy = false
            Toast.makeText(
                context,
                context.getString(if (ok) R.string.python_jupyter_exported else R.string.python_jupyter_export_failed),
                if (ok) Toast.LENGTH_SHORT else Toast.LENGTH_LONG,
            ).show()
        }
    }

    fun startNotebookExport() {
        if (notebookBusy || notebookTransferBusy) return
        val payload = try {
            JupyterNotebook.serialize(python.cells)
        } catch (_: Exception) {
            Toast.makeText(context, context.getString(R.string.python_jupyter_export_failed), Toast.LENGTH_LONG).show()
            return
        }
        pendingNotebookExport = payload
        notebookTransferBusy = true
        try {
            notebookExportLauncher.launch(JupyterNotebook.exportFileName(noteTitle))
        } catch (_: Exception) {
            pendingNotebookExport = null
            notebookTransferBusy = false
            Toast.makeText(context, context.getString(R.string.python_jupyter_export_failed), Toast.LENGTH_LONG).show()
        }
    }

    // Shared pieces ----------------------------------------------------------------
    val engineCard: @Composable () -> Unit = {
        TutorialAnchorBox(TutorialAnchor.MATH_PYTHON_ENGINE) {
            PythonEngineCard(engine, session, onStartEngine = {
                requestPythonAccess { ComputeManager.startEngine() }
            }, onToggleBackground = { enabled ->
                ComputeManager.setAllowBackground(noteKey, enabled)
                python.allowBackground = enabled
            })
        }
    }
    val sandboxBar: @Composable () -> Unit = {
        SandboxBar(
            files = python.files,
            error = importError,
            busy = busyImport,
            onOpenDrawer = { importOpen = true },
            onPickFile = { file ->
                val target = python.cellById(activeCellId ?: "") ?: python.cells.lastOrNull()
                if (target != null) {
                    target.insert("\"${file.name}\"")
                    activeCellId = target.id
                }
            },
        )
    }
    val notebookToolbar: @Composable () -> Unit = {
        NotebookToolbar(
            busy = notebookBusy,
            transferBusy = notebookTransferBusy,
            hasOutputs = hasOutputs,
            onRunAll = { runAll() },
            onRestart = { restartKernel() },
            onRestartRunAll = { restartAndRunAll() },
            onInterrupt = { interruptKernel() },
            onClearOutputs = { clearAllOutputs() },
            onImportNotebook = { notebookImportLauncher.launch(arrayOf("*/*")) },
            onExportNotebook = { startNotebookExport() },
            onPackages = { packagesOpen = true },
            onShutdown = { shutdownKernel() },
        )
    }
    val variablesCard: @Composable () -> Unit = {
        VariableInspector(python.variables)
    }
    val cellsList: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        itemsIndexed(python.cells, key = { _, cell -> cell.id }) { index, cell ->
            NotebookCellCard(
                cell = cell,
                index = index,
                active = activeCellId == cell.id,
                editingMarkdown = cell.isMarkdown && markdownEditId == cell.id,
                canMoveUp = index > 0,
                canMoveDown = index < python.cells.lastIndex,
                onActivate = {
                    activeCellId = cell.id
                    if (cell.isMarkdown) markdownEditId = cell.id
                },
                onRun = { runCell(cell) },
                onCancel = { ComputeManager.cancelTasks(noteKey) },
                onDelete = {
                    python.removeCell(cell.id)
                    if (markdownEditId == cell.id) markdownEditId = null
                    activeCellId = python.cells.lastOrNull()?.id
                },
                onAddAbove = {
                    if (cell.isMarkdown) addMarkdownCell(index) else addCodeCell(index)
                },
                onAddBelow = {
                    if (cell.isMarkdown) addMarkdownCell(index + 1) else addCodeCell(index + 1)
                },
                onMoveUp = {
                    if (python.moveCell(cell.id, -1)) activeCellId = cell.id
                },
                onMoveDown = {
                    if (python.moveCell(cell.id, 1)) activeCellId = cell.id
                },
                onDuplicate = {
                    val copy = python.duplicateCell(cell.id)
                    if (copy != null) {
                        activeCellId = copy.id
                        if (copy.isMarkdown) markdownEditId = copy.id
                    }
                },
                onClearOutput = { cell.clearOutput() },
                onToggleKind = {
                    val next = if (cell.isMarkdown) KIND_CODE else KIND_MARKDOWN
                    python.setCellKind(cell.id, next)
                    activeCellId = cell.id
                    markdownEditId = if (next == KIND_MARKDOWN) cell.id else null
                },
                onToggleMarkdownEdit = {
                    markdownEditId = if (markdownEditId == cell.id) null else cell.id
                },
                onHandwriting = { inkCellId = cell.id },
                onPlaceOutput = ::place,
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(palette.bg.toComposeColor())) {
        val wide = maxWidth >= 880.dp
        if (wide) {
            Row(
                Modifier.fillMaxSize().padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LazyColumn(
                    Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 28.dp),
                ) {
                    item(key = "toolbar") { notebookToolbar() }
                    this.cellsList()
                    item(key = "add") {
                        AddCellButton(
                            onAddCode = { addCodeCell() },
                            onAddMarkdown = { addMarkdownCell() },
                        )
                    }
                }
                Column(
                    Modifier.width(310.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    engineCard()
                    sandboxBar()
                    variablesCard()
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 28.dp),
            ) {
                item(key = "engine") { engineCard() }
                item(key = "sandbox") { sandboxBar() }
                item(key = "toolbar") { notebookToolbar() }
                this.cellsList()
                item(key = "add") {
                    AddCellButton(
                        onAddCode = { addCodeCell() },
                        onAddMarkdown = { addMarkdownCell() },
                    )
                }
                item(key = "variables") { variablesCard() }
            }
        }
    }

    if (packagesOpen) {
        PythonPackagesDialog(onDismiss = { packagesOpen = false })
    }

    if (importOpen) {
        SandboxImportSheet(
            files = python.files,
            busy = busyImport,
            error = importError,
            onImport = { importLauncher.launch(arrayOf("text/*", "application/json", "application/csv", "image/*")) },
            onPlaceImage = { file ->
                if (file.dataBase64.isNotEmpty()) {
                    onPlaceOutput(
                        PythonOutput(type = "image", imageBase64 = file.dataBase64, mime = file.mime, source = "sandbox"),
                    )
                    importOpen = false
                }
            },
            onRemove = { file ->
                val target = SandboxStore.resolveInside(sandboxDir, file.name)
                if (target != null) runCatching { target.delete() }
                python.files.removeAll { it.name == file.name }
            },
            onDismiss = { importOpen = false },
        )
    }

    inkCellId?.let { cellId ->
        CodeInkDialog(
            onDismiss = { inkCellId = null },
            onRecognized = { text ->
                val cell = python.cellById(cellId)
                if (cell != null) {
                    cell.insert(text)
                    activeCellId = cell.id
                }
                inkCellId = null
            },
        )
    }

    pendingPythonAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingPythonAction = null },
            title = { Text(stringResource(R.string.python_lean_memory_title)) },
            text = {
                Text(
                    stringResource(R.string.python_lean_memory_body),
                    color = palette.text.toComposeColor(),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingPythonAction = null
                    scope.launch {
                        onEvictLean()
                        kotlinx.coroutines.delay(250)
                        action()
                    }
                }) { Text(stringResource(R.string.python_lean_memory_close_lean)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingPythonAction = null }) { Text(stringResource(R.string.lean_cancel)) }
            },
        )
    }

    if (pendingHeavyModules.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { pendingHeavyModules = emptyList(); pendingHeavyAction = null },
            title = { Text(stringResource(R.string.python_heavy_title)) },
            text = {
                Text(
                    stringResource(R.string.python_heavy_body, pendingHeavyModules.joinToString(", ")),
                    color = palette.text.toComposeColor(),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    approvedHeavy.add(pendingHeavyModules.joinToString(","))
                    val action = pendingHeavyAction
                    pendingHeavyModules = emptyList()
                    pendingHeavyAction = null
                    action?.invoke()
                }) { Text(stringResource(R.string.lean_heavy_proceed)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingHeavyModules = emptyList(); pendingHeavyAction = null }) {
                    Text(stringResource(R.string.lean_heavy_stop))
                }
            },
        )
    }
}

// ------------------------------------------------------------------------------------ engine & sandbox

@Composable
private fun PythonEngineCard(
    engine: com.xnotes.python.PythonEngineInfo,
    session: KernelSessionState?,
    onStartEngine: () -> Unit,
    onToggleBackground: (Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    MathCard(Modifier.fillMaxWidth(), padding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(34.dp).clip(MaterialTheme.shapes.medium).background(palette.selectionBackground.toComposeColor()), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Terminal, null, tint = palette.selectionForeground.toComposeColor(), modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.python_notebook),
                    color = palette.text.toComposeColor(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(engineBadgeColor(engine.state)))
                    Text(
                        stringResource(R.string.compute_engine_state, stringResource(engineStateLabel(engine.state))),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.sp,
                    )
                    Text(
                        "· " + formatRam(engine.ramKb),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
        val kernelDetails = buildList {
            if (engine.pythonVersion.isNotBlank()) add("Python ${engine.pythonVersion}")
            if (engine.implementation.isNotBlank()) add(engine.implementation.replaceFirstChar { it.uppercase() })
            if (engine.moduleCount > 0) add("${engine.moduleCount} modules")
        }.joinToString(" · ")
        if (kernelDetails.isNotBlank()) {
            Text(
                kernelDetails,
                color = palette.textDim.toComposeColor(),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        engine.error?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = palette.danger.toComposeColor(), fontSize = 11.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (engine.state) {
                PythonEngineState.OFF, PythonEngineState.ERROR -> ScanButton(
                    label = stringResource(R.string.python_start_engine),
                    modifier = Modifier.weight(1f),
                    icon = Icons.Outlined.Terminal,
                    onClick = onStartEngine,
                )
                PythonEngineState.STARTING -> ScanButton(
                    label = stringResource(R.string.compute_state_starting),
                    modifier = Modifier.weight(1f),
                    enabled = false,
                    loading = true,
                    onClick = {},
                )
                PythonEngineState.STOPPING -> ScanButton(
                    label = stringResource(R.string.compute_state_stopping),
                    modifier = Modifier.weight(1f),
                    enabled = false,
                    loading = true,
                    onClick = {},
                )
                PythonEngineState.READY, PythonEngineState.RUNNING -> ScanButton(
                    label = stringResource(R.string.python_stop_engine),
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.DESTROY,
                    icon = Icons.Outlined.Stop,
                    onClick = { ComputeManager.shutdownAll() },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.python_allow_background),
                    color = palette.text.toComposeColor(),
                    fontSize = 11.sp,
                )
                if (session != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(kernelStatusColor(session.status)))
                        Text(
                            stringResource(kernelStatusLabel(session.status)),
                            color = palette.textDim.toComposeColor(),
                            fontSize = 10.sp,
                        )
                    }
                }
            }
            Switch(checked = session?.allowBackground ?: false, onCheckedChange = onToggleBackground)
        }
    }
}

@Composable
private fun SandboxBar(
    files: List<SandboxFile>,
    error: String?,
    busy: Boolean,
    onOpenDrawer: () -> Unit,
    onPickFile: (SandboxFile) -> Unit,
) {
    val palette = LocalPalette.current
    MathCard(Modifier.fillMaxWidth(), padding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.python_sandbox_files),
                color = palette.text.toComposeColor(),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .clip(MaterialTheme.shapes.small)
                    .background(palette.selectionBackground.toComposeColor())
                    .clickable(role = Role.Button, onClick = onOpenDrawer)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                Text(
                    if (busy) stringResource(R.string.python_importing) else stringResource(R.string.python_import_files),
                    color = palette.selectionForeground.toComposeColor(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (files.isEmpty()) {
                Text(
                    stringResource(R.string.python_sandbox_empty),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 11.sp,
                )
            } else {
                for (file in files) {
                    val shape = MaterialTheme.shapes.small
                    Row(
                        Modifier
                            .clip(shape)
                            .background(panelColors().well)
                            .border(1.dp, palette.border.toComposeColor(), shape)
                            .clickable(role = Role.Button) { onPickFile(file) }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            file.name,
                            color = palette.text.toComposeColor(),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                        )
                        Text(
                            formatBytes(file.size),
                            color = palette.textDim.toComposeColor(),
                            fontSize = 9.sp,
                        )
                    }
                }
            }
        }
        error?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = palette.danger.toComposeColor(), fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun SandboxImportSheet(
    files: List<SandboxFile>,
    busy: Boolean,
    error: String?,
    onImport: () -> Unit,
    onPlaceImage: (SandboxFile) -> Unit,
    onRemove: (SandboxFile) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    SheetDialog(
        title = stringResource(R.string.python_sandbox_drawer_title),
        onDismiss = onDismiss,
        width = 520.dp,
        text = stringResource(R.string.python_sandbox_hint),
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.close), onClick = onDismiss)
                SheetButton(
                    label = if (busy) stringResource(R.string.python_importing) else stringResource(R.string.python_import_from_device),
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.CONFIRM,
                    enabled = !busy,
                    onClick = onImport,
                )
            }
        },
    ) {
        if (error != null) {
            Text(error, color = palette.danger.toComposeColor(), fontSize = 12.sp)
        }
        if (files.isEmpty()) {
            Text(stringResource(R.string.python_sandbox_empty), color = palette.textDim.toComposeColor(), fontSize = 13.sp)
        } else {
            for (file in files) {
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(panelColors().card).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(file.name, color = palette.text.toComposeColor(), fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                        Text(
                            "${file.mime} · ${formatBytes(file.size)}",
                            color = palette.textDim.toComposeColor(),
                            fontSize = 10.sp,
                        )
                    }
                    if (file.mime.startsWith("image/")) {
                        val chipShape = MaterialTheme.shapes.small
                        Row(
                            Modifier.clip(chipShape).background(panelColors().card)
                                .border(1.dp, palette.border.toComposeColor(), chipShape)
                                .clickable(role = Role.Button) { onPlaceImage(file) }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(XnotesIcons.canvas, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(13.dp))
                            Text(
                                stringResource(R.string.python_place_canvas),
                                color = palette.text.toComposeColor(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = stringResource(R.string.delete),
                        tint = palette.danger.toComposeColor(),
                        modifier = Modifier.size(20.dp).clickable { onRemove(file) },
                    )
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

private fun jupyterErrorRes(error: JupyterNotebook.Error): Int = when (error) {
    JupyterNotebook.Error.INVALID_JSON -> R.string.python_jupyter_error_invalid_json
    JupyterNotebook.Error.NOT_NOTEBOOK -> R.string.python_jupyter_error_not_notebook
    JupyterNotebook.Error.UNSUPPORTED_VERSION -> R.string.python_jupyter_error_unsupported_version
    JupyterNotebook.Error.INVALID_CELL -> R.string.python_jupyter_error_invalid_cell
    JupyterNotebook.Error.TOO_LARGE -> R.string.python_jupyter_error_too_large
    JupyterNotebook.Error.LIMIT_EXCEEDED -> R.string.python_jupyter_error_limits
    JupyterNotebook.Error.UNREADABLE -> R.string.python_jupyter_error_unreadable
}

private fun queryDisplayName(context: Context, uri: Uri): String {
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val value = cursor.getString(idx)
                    if (!value.isNullOrBlank()) return value
                }
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "imported_file"
}

private fun readLimited(input: InputStream?, max: Int): ByteArray? {
    if (input == null) return null
    input.use { stream ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n <= 0) break
            total += n
            if (total > max) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

// ------------------------------------------------------------------------------------ quick bar & variables

@Composable
private fun NotebookToolbar(
    busy: Boolean,
    transferBusy: Boolean,
    hasOutputs: Boolean,
    onRunAll: () -> Unit,
    onRestart: () -> Unit,
    onRestartRunAll: () -> Unit,
    onInterrupt: () -> Unit,
    onClearOutputs: () -> Unit,
    onImportNotebook: () -> Unit,
    onExportNotebook: () -> Unit,
    onPackages: () -> Unit,
    onShutdown: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToolbarAction(stringResource(R.string.python_toolbar_run_all), enabled = !transferBusy, onClick = onRunAll)
        ToolbarAction(stringResource(R.string.python_toolbar_interrupt), enabled = busy && !transferBusy, danger = busy && !transferBusy, onClick = onInterrupt)
        ToolbarAction(stringResource(R.string.python_toolbar_restart), enabled = !busy && !transferBusy, onClick = onRestart)
        ToolbarAction(stringResource(R.string.python_toolbar_restart_run_all), enabled = !busy && !transferBusy, onClick = onRestartRunAll)
        ToolbarAction(stringResource(R.string.python_toolbar_clear_outputs), enabled = hasOutputs && !busy && !transferBusy, onClick = onClearOutputs)
        ToolbarAction(stringResource(R.string.python_toolbar_import_jupyter), enabled = !busy && !transferBusy, onClick = onImportNotebook)
        ToolbarAction(stringResource(R.string.python_toolbar_export_jupyter), enabled = !busy && !transferBusy, onClick = onExportNotebook)
        ToolbarAction(stringResource(R.string.python_packages), enabled = !transferBusy, highlight = true, onClick = onPackages)
        ToolbarAction(stringResource(R.string.python_toolbar_shutdown), enabled = !busy && !transferBusy, danger = true, onClick = onShutdown)
    }
}

@Composable
private fun ToolbarAction(
    label: String,
    enabled: Boolean,
    danger: Boolean = false,
    highlight: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.small
    val bg = when {
        highlight && enabled -> palette.selectionBackground.toComposeColor()
        else -> panelColors().card
    }
    val ink = when {
        !enabled -> palette.disabled.toComposeColor()
        highlight -> palette.selectionForeground.toComposeColor()
        danger -> palette.danger.toComposeColor()
        else -> palette.text.toComposeColor()
    }
    Box(
        Modifier
            .heightIn(min = 34.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, if (highlight && enabled) bg else palette.border.toComposeColor(), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = ink, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun VariableInspector(variables: List<KernelVariable>) {
    val palette = LocalPalette.current
    MathCard(Modifier.fillMaxWidth(), padding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.python_variables),
                color = palette.text.toComposeColor(),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                variables.size.toString(),
                color = palette.textDim.toComposeColor(),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
        if (variables.isEmpty()) {
            Text(
                stringResource(R.string.python_variables_empty),
                color = palette.textDim.toComposeColor(),
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        } else {
            Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                for (variable in variables) {
                    val shape = MaterialTheme.shapes.small
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(panelColors().well)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                variable.name,
                                color = palette.text.toComposeColor(),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                variable.type,
                                color = palette.accent.toComposeColor(),
                                fontSize = 10.sp,
                                maxLines = 1,
                            )
                            if (variable.shape.isNotBlank()) {
                                Text(
                                    variable.shape,
                                    color = palette.textDim.toComposeColor(),
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (variable.preview.isNotBlank()) {
                            Text(
                                variable.preview,
                                color = palette.textDim.toComposeColor(),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddCellButton(onAddCode: () -> Unit, onAddMarkdown: () -> Unit) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AddCellButtonItem(
            label = stringResource(R.string.python_add_cell),
            modifier = Modifier.weight(1f),
            onClick = onAddCode,
        )
        AddCellButtonItem(
            label = stringResource(R.string.python_add_markdown_cell),
            modifier = Modifier.weight(1f),
            onClick = onAddMarkdown,
        )
    }
}

@Composable
private fun AddCellButtonItem(label: String, modifier: Modifier, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Row(
        modifier
            .clip(shape)
            .background(panelColors().card)
            .border(1.dp, palette.border.toComposeColor(), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Add, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            label,
            color = palette.text.toComposeColor(),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

// ------------------------------------------------------------------------------------ cell

@Composable
private fun NotebookCellCard(
    cell: NotebookCell,
    index: Int,
    active: Boolean,
    editingMarkdown: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onActivate: () -> Unit,
    onRun: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onAddAbove: () -> Unit,
    onAddBelow: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDuplicate: () -> Unit,
    onClearOutput: () -> Unit,
    onToggleKind: () -> Unit,
    onToggleMarkdownEdit: () -> Unit,
    onHandwriting: () -> Unit,
    onPlaceOutput: (PythonOutput) -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.large
    val border = if (active) palette.accent.toComposeColor() else palette.border.toComposeColor()
    var menuOpen by remember(cell.id) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(panelColors().card)
            .border(1.dp, border, shape)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (cell.isMarkdown) "MD" else stringResource(R.string.python_in_prompt, execPrompt(cell)),
                color = if (cell.busy) palette.accent.toComposeColor() else palette.textDim.toComposeColor(),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            if (cell.isMarkdown) {
                CellAction(
                    Icons.Outlined.Edit,
                    stringResource(if (editingMarkdown) R.string.python_markdown_done else R.string.python_edit_markdown),
                    enabled = true,
                    tint = if (editingMarkdown) palette.accent.toComposeColor() else palette.textDim.toComposeColor(),
                    onClick = onToggleMarkdownEdit,
                )
            } else {
                CellAction(Icons.Outlined.PlayArrow, stringResource(R.string.python_run), enabled = !cell.busy, tint = palette.accent.toComposeColor(), onClick = onRun)
                if (cell.busy) {
                    CellAction(Icons.Outlined.Stop, stringResource(R.string.python_cancel), enabled = true, tint = palette.danger.toComposeColor(), onClick = onCancel)
                }
                CellAction(XnotesIcons.edit, stringResource(R.string.python_handwriting), enabled = true, tint = palette.textDim.toComposeColor(), onClick = onHandwriting)
            }
            Box {
                CellAction(
                    Icons.Outlined.MoreVert,
                    stringResource(R.string.python_cell_more),
                    enabled = true,
                    tint = palette.textDim.toComposeColor(),
                    onClick = { menuOpen = true },
                )
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.python_add_cell_above), fontSize = 13.sp) },
                        onClick = { menuOpen = false; onAddAbove() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.python_add_cell_below), fontSize = 13.sp) },
                        onClick = { menuOpen = false; onAddBelow() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.python_move_up), fontSize = 13.sp) },
                        enabled = canMoveUp,
                        onClick = { menuOpen = false; onMoveUp() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.python_move_down), fontSize = 13.sp) },
                        enabled = canMoveDown,
                        onClick = { menuOpen = false; onMoveDown() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.python_duplicate_cell), fontSize = 13.sp) },
                        onClick = { menuOpen = false; onDuplicate() },
                    )
                    if (!cell.isMarkdown && cell.hasOutput && !cell.busy) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.python_clear_cell_output), fontSize = 13.sp) },
                            onClick = { menuOpen = false; onClearOutput() },
                        )
                    }
                    if (cell.isMarkdown && cell.code.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.python_place_canvas), fontSize = 13.sp) },
                            onClick = {
                                menuOpen = false
                                onPlaceOutput(PythonOutput(type = "markdown", text = cell.code))
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(if (cell.isMarkdown) R.string.python_cell_code else R.string.python_cell_markdown),
                                fontSize = 13.sp,
                            )
                        },
                        enabled = !cell.busy,
                        onClick = { menuOpen = false; onToggleKind() },
                    )
                }
            }
            CellAction(Icons.Outlined.Delete, stringResource(R.string.delete), enabled = !cell.busy, tint = palette.textDim.toComposeColor(), onClick = onDelete)
        }
        if (cell.isMarkdown && !editingMarkdown && cell.code.isNotBlank()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(panelColors().well)
                    .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.medium)
                    .clickable { onActivate() }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                MarkdownPreview(cell.code)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                PlaceOnCanvasChip { onPlaceOutput(PythonOutput(type = "markdown", text = cell.code)) }
            }
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(panelColors().well)
                    .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.medium)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                BasicTextField(
                    value = cell.editor,
                    onValueChange = {
                        cell.editor = it
                        onActivate()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).onFocusChanged { if (it.isFocused) onActivate() },
                    textStyle = if (cell.isMarkdown) {
                        TextStyle(
                            color = palette.text.toComposeColor(),
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                    } else {
                        TextStyle(
                            color = palette.text.toComposeColor(),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    },
                    cursorBrush = SolidColor(palette.accent.toComposeColor()),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        keyboardType = KeyboardType.Ascii,
                    ),
                    decorationBox = { inner ->
                        if (cell.editor.text.isEmpty()) {
                            Text(
                                if (cell.isMarkdown) stringResource(R.string.python_markdown_placeholder)
                                else stringResource(R.string.python_cell_placeholder, index + 1),
                                color = palette.textDim.toComposeColor().copy(alpha = 0.7f),
                                fontSize = 12.sp,
                                fontFamily = if (cell.isMarkdown) FontFamily.Default else FontFamily.Monospace,
                            )
                        }
                        inner()
                    },
                )
            }
            if (cell.isMarkdown && editingMarkdown) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    val chipShape = MaterialTheme.shapes.small
                    Box(
                        Modifier
                            .clip(chipShape)
                            .background(palette.selectionBackground.toComposeColor())
                            .clickable(role = Role.Button, onClick = onToggleMarkdownEdit)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            stringResource(R.string.python_markdown_done),
                            color = palette.selectionForeground.toComposeColor(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
        if (cell.isCode) {
            val outNum = cell.execCount
            if (cell.stdout.isNotBlank()) {
                OutputBlock(stringResource(R.string.python_out_prompt, outNum)) {
                    PythonOutputCard(
                        output = PythonOutput(type = "text", text = cell.stdout),
                        onPlace = { onPlaceOutput(PythonOutput(type = "text", text = cell.stdout)) },
                    )
                }
            }
            if (cell.stderr.isNotBlank()) {
                OutputBlock(stringResource(R.string.python_err_prompt, outNum)) {
                    Text(
                        cell.stderr,
                        color = palette.danger.toComposeColor(),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(panelColors().well).padding(10.dp),
                    )
                }
            }
            if (cell.outputs.isNotEmpty()) {
                OutputBlock(stringResource(R.string.python_out_prompt, outNum)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (output in cell.outputs) {
                            PythonOutputCard(output = output, onPlace = { onPlaceOutput(output) })
                        }
                    }
                }
            }
            cell.error?.takeIf { it.isNotBlank() }?.let { err ->
                OutputBlock(stringResource(R.string.python_err_prompt, outNum)) {
                    Column(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(palette.danger.toComposeColor().copy(alpha = 0.10f)).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(err, color = palette.danger.toComposeColor(), fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
                        if (cell.traceback.isNotBlank()) {
                            Text(
                                cell.traceback.trim(),
                                color = palette.textDim.toComposeColor(),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 8,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            if (cell.durationMs > 0 && !cell.busy) {
                Text(
                    stringResource(R.string.python_execution_time, cell.durationMs),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }
}

@Composable
private fun MarkdownPreview(text: String) {
    val palette = LocalPalette.current
    val lines = text.lines()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        var i = 0
        while (i < lines.size) {
            val raw = lines[i]
            val trimmed = raw.trim()
            if (trimmed.startsWith("```")) {
                val code = ArrayList<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    code.add(lines[i])
                    i++
                }
                if (i < lines.size) i++
                val codeShape = MaterialTheme.shapes.small
                Box(
                    Modifier.fillMaxWidth().clip(codeShape).background(panelColors().card)
                        .border(1.dp, palette.border.toComposeColor(), codeShape)
                        .padding(8.dp),
                ) {
                    Text(
                        code.joinToString("\n"),
                        color = palette.text.toComposeColor(),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                continue
            }
            when {
                trimmed.isEmpty() -> Spacer(Modifier.height(4.dp))
                trimmed == "---" || trimmed == "***" -> Box(
                    Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor().copy(alpha = 0.55f)),
                )
                trimmed.startsWith("### ") -> MarkdownInline(trimmed.removePrefix("### "), 14.sp, FontWeight.SemiBold)
                trimmed.startsWith("## ") -> MarkdownInline(trimmed.removePrefix("## "), 16.sp, FontWeight.SemiBold)
                trimmed.startsWith("# ") -> MarkdownInline(trimmed.removePrefix("# "), 19.sp, FontWeight.Bold)
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("•", color = palette.accent.toComposeColor(), fontSize = 13.sp)
                    MarkdownInline(trimmed.drop(2), 13.sp, FontWeight.Normal, Modifier.weight(1f))
                }
                trimmed.startsWith("> ") -> MarkdownInline(
                    trimmed.removePrefix("> "),
                    13.sp,
                    FontWeight.Normal,
                    Modifier.padding(start = 8.dp),
                    italic = true,
                    dim = true,
                )
                else -> MarkdownInline(raw, 13.sp, FontWeight.Normal)
            }
            i++
        }
    }
}

@Composable
private fun MarkdownInline(
    text: String,
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight,
    modifier: Modifier = Modifier,
    italic: Boolean = false,
    dim: Boolean = false,
) {
    val palette = LocalPalette.current
    val textColor = if (dim) palette.textDim.toComposeColor() else palette.text.toComposeColor()
    val accent = palette.accent.toComposeColor()
    val codeBg = panelColors().well
    val annotated = buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val close = text.indexOf("**", i + 2)
                    if (close > i + 2) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(i + 2, close)) }
                        i = close + 2
                    } else {
                        append(text[i]); i++
                    }
                }
                text[i] == '`' -> {
                    val close = text.indexOf('`', i + 1)
                    if (close > i + 1) {
                        withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg, color = accent)) {
                            append(text.substring(i + 1, close))
                        }
                        i = close + 1
                    } else {
                        append(text[i]); i++
                    }
                }
                text[i] == '*' -> {
                    val close = text.indexOf('*', i + 1)
                    if (close > i + 1) {
                        withStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) {
                            append(text.substring(i + 1, close))
                        }
                        i = close + 1
                    } else {
                        append(text[i]); i++
                    }
                }
                else -> {
                    append(text[i]); i++
                }
            }
        }
    }
    Text(
        annotated,
        color = textColor,
        fontSize = fontSize,
        lineHeight = (fontSize.value * 1.35f).sp,
        fontWeight = fontWeight,
        fontStyle = if (italic) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal,
        modifier = modifier,
    )
}

private fun execPrompt(cell: NotebookCell): String = when {
    cell.running -> "*"
    cell.queued -> "·"
    cell.execCount > 0 -> cell.execCount.toString()
    else -> " "
}

@Composable
private fun CellAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean,
    tint: Color,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Box(
        Modifier
            .size(30.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = if (enabled) tint else palette.disabled.toComposeColor(),
            modifier = Modifier.size(17.dp),
        )
    }
}

@Composable
private fun OutputBlock(prompt: String, content: @Composable () -> Unit) {
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            prompt,
            color = palette.textDim.toComposeColor(),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.widthIn(min = 48.dp).padding(top = 8.dp),
        )
        Box(Modifier.weight(1f)) { content() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PythonOutputCard(output: PythonOutput, onPlace: () -> Unit) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(panelColors().well)
            .border(1.dp, palette.border.toComposeColor(), shape)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when (output.type) {
            "text" -> Text(
                output.text,
                color = palette.text.toComposeColor(),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                fontFamily = FontFamily.Monospace,
            )
            "latex" -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
                    Latex(
                        latex = "\\displaystyle " + output.latex,
                        config = LatexConfig(fontSize = 18.sp, theme = latexTheme()),
                    )
                }
                if (output.text.isNotBlank()) {
                    Text(
                        output.text,
                        color = palette.textDim.toComposeColor(),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            "table" -> TableOutputView(output)
            "image" -> ImageOutputView(output)
            "markdown" -> MarkdownPreview(output.text)
            else -> Text(output.text.ifBlank { output.latex }, color = palette.text.toComposeColor(), fontSize = 12.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            val canPlace = when (output.type) {
                "latex" -> output.latex.isNotBlank()
                "image" -> output.imageBase64.isNotEmpty()
                "table" -> output.columns.isNotEmpty()
                "markdown" -> output.text.isNotBlank()
                else -> output.text.isNotBlank()
            }
            if (canPlace) PlaceOnCanvasChip(onClick = onPlace)
        }
    }
}

@Composable
private fun PlaceOnCanvasChip(onClick: () -> Unit) {
    val palette = LocalPalette.current
    val chipShape = MaterialTheme.shapes.small
    Row(
        Modifier
            .clip(chipShape)
            .background(panelColors().card)
            .border(1.dp, palette.border.toComposeColor(), chipShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(XnotesIcons.canvas, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(13.dp))
        Text(
            stringResource(R.string.python_place_canvas),
            color = palette.text.toComposeColor(),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun TableOutputView(output: PythonOutput) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Column {
                Row(Modifier.background(panelColors().card)) {
                    for (col in output.columns) {
                        TableCellText(col, header = true)
                    }
                }
                for (row in output.rows) {
                    Row(Modifier.border(1.dp, palette.border.toComposeColor().copy(alpha = 0.35f))) {
                        for (c in output.columns.indices) {
                            TableCellText(row.getOrElse(c) { "" }, header = false)
                        }
                    }
                }
            }
        }
        if (output.totalRows > output.rows.size) {
            Text(
                stringResource(R.string.python_table_capped, output.rows.size, output.totalRows),
                color = palette.textDim.toComposeColor(),
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
private fun TableCellText(text: String, header: Boolean) {
    val palette = LocalPalette.current
    Text(
        text,
        color = if (header) palette.text.toComposeColor() else palette.textDim.toComposeColor(),
        fontSize = 10.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(min = 54.dp, max = 150.dp).padding(horizontal = 6.dp, vertical = 4.dp),
    )
}

@Composable
private fun ImageOutputView(output: PythonOutput) {
    val palette = LocalPalette.current
    val bitmap = remember(output.imageBase64) {
        runCatching {
            val bytes = Base64.getDecoder().decode(output.imageBase64)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = stringResource(R.string.python_image_output),
            modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(MaterialTheme.shapes.small),
            contentScale = ContentScale.Fit,
        )
        if (output.width > 0 && output.height > 0) {
            Text(
                stringResource(R.string.python_image_size, output.width, output.height),
                color = palette.textDim.toComposeColor(),
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    } else {
        Text(stringResource(R.string.python_image_decode_failed), color = palette.danger.toComposeColor(), fontSize = 11.sp)
    }
}

// ------------------------------------------------------------------------------------ handwriting to code

@Composable
private fun CodeInkDialog(
    onDismiss: () -> Unit,
    onRecognized: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    val current = remember { mutableStateListOf<Offset>() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val language = remember {
        val tag = Locale.getDefault().toLanguageTag()
        when {
            tag in HandwritingOcr.LANGUAGES -> tag
            Locale.getDefault().language in HandwritingOcr.LANGUAGES -> Locale.getDefault().language
            else -> "en"
        }
    }

    SheetDialog(
        title = stringResource(R.string.python_ink_title),
        onDismiss = { if (!busy) onDismiss() },
        width = 560.dp,
        text = stringResource(R.string.python_ink_hint),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        foot = {
            DialogButtons {
                SheetButton(
                    label = stringResource(R.string.clear),
                    modifier = Modifier.weight(1f),
                    enabled = !busy && (strokes.isNotEmpty() || current.isNotEmpty()),
                    onClick = { strokes.clear(); current.clear(); error = null },
                )
                DialogButton(stringResource(R.string.cancel), enabled = !busy, onClick = onDismiss)
                SheetButton(
                    label = if (busy) stringResource(R.string.python_recognizing) else stringResource(R.string.python_ink_recognize),
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.CONFIRM,
                    enabled = !busy && strokes.isNotEmpty(),
                    onClick = {
                        if (strokes.isEmpty()) return@SheetButton
                        busy = true
                        error = null
                        val built = strokes.map { points ->
                            InkStroke(
                                Tool.PEN,
                                ToolConfig(),
                                points.mapIndexed { i, p -> Sample(p.x.toDouble(), p.y.toDouble(), 1.0, i * 8.0, 0.0) },
                            )
                        }
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching { HandwritingOcr.recognize(built, language) }
                            }
                            busy = false
                            result.onSuccess { text ->
                                if (text.isBlank()) error = "No text recognized"
                                else onRecognized(text)
                            }.onFailure { t ->
                                error = t.message ?: "Handwriting recognition failed"
                            }
                        }
                    },
                )
            }
        },
        content = {
            if (error != null) {
                Text(error!!, color = palette.danger.toComposeColor(), fontSize = 12.sp)
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(panelColors().well)
                    .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.medium)
                    .pointerInputInk(
                        onStart = { offset ->
                            current.clear()
                            current.add(offset)
                        },
                        onMove = { offset -> if (current.isNotEmpty()) current.add(offset) },
                        onEnd = {
                            if (current.isNotEmpty()) {
                                strokes.add(current.toList())
                                current.clear()
                            }
                        },
                    ),
            ) {
                val inkColor = palette.text.toComposeColor()
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize().padding(10.dp)) {
                    val ink = inkColor
                    fun drawStroke(points: List<Offset>) {
                        if (points.isEmpty()) return
                        val path = Path()
                        path.moveTo(points[0].x, points[0].y)
                        for (i in 1 until points.size) path.lineTo(points[i].x, points[i].y)
                        drawPath(path, color = ink, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        if (points.size == 1) drawCircle(ink, radius = 1.6.dp.toPx(), center = points[0])
                    }
                    for (s in strokes) drawStroke(s)
                    drawStroke(current.toList())
                }
            }
        },
    )
}

private fun Modifier.pointerInputInk(
    onStart: (Offset) -> Unit,
    onMove: (Offset) -> Unit,
    onEnd: () -> Unit,
): Modifier = this.then(
    Modifier.pointerInput(Unit) {
        detectDragGestures(
            onDragStart = { offset -> onStart(offset) },
            onDrag = { change, _ ->
                change.consume()
                onMove(change.position)
            },
            onDragEnd = { onEnd() },
            onDragCancel = { onEnd() },
        )
    },
)
