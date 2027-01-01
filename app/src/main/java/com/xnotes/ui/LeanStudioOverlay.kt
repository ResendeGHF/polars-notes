package com.xnotes.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.DeviceTier
import com.xnotes.core.model.DeviceTierPolicy
import com.xnotes.core.model.LeanFile
import com.xnotes.core.model.LeanImportScan
import com.xnotes.core.model.LeanImports
import com.xnotes.core.model.LeanProject
import com.xnotes.core.model.LeanStatus
import com.xnotes.core.model.LeanSyntax
import com.xnotes.core.model.LeanText
import com.xnotes.core.model.LeanTokenKind
import com.xnotes.platform.DeviceMemory
import com.xnotes.platform.HeavyEnginePolicy
import com.xnotes.platform.LeanBackend
import com.xnotes.platform.LeanDiagnostic
import com.xnotes.platform.LeanDefinitionLocation
import com.xnotes.platform.LeanLocalRuntime
import com.xnotes.platform.LeanSession
import com.xnotes.platform.LeanWorkerMemory
import com.xnotes.platform.LeanLspClient
import com.xnotes.platform.LeanLspState
import com.xnotes.platform.MathlibClosure
import com.xnotes.platform.MathlibInstallPhase
import com.xnotes.platform.MathlibPack
import com.xnotes.platform.MathlibSourcePhase
import com.xnotes.platform.RemoteLeanSession
import com.xnotes.python.ComputeManager
import com.xnotes.platform.SystemClipboard
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.Palette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class DefinitionPreview(
    val location: String,
    val excerpt: String,
    val found: Boolean = true,
)

/** Modal gate shown before a heavy or unavailable Mathlib import is sent to the local LSP. */
private sealed interface ImportGatePrompt {
    val importKey: String

    data class MissingPack(
        override val importKey: String,
        val modules: List<String>,
    ) : ImportGatePrompt

    data class Heavy(
        override val importKey: String,
        val scan: LeanImportScan,
        val closure: MathlibClosure,
        val fixes: List<String>,
        val tier: DeviceTier,
        val exactMathlib: Boolean,
    ) : ImportGatePrompt

    data class PythonMemory(
        override val importKey: String,
        val activeCell: Boolean,
    ) : ImportGatePrompt
}

/**
 * A movable, resizable, minimizable floating Lean 4 studio over the active note canvas.
 * The code editor is a native Compose text field with Lean syntax highlighting and Unicode
 * math shortcuts; the infoview connects to a remote/self-hosted Lean LSP WebSocket bridge and
 * tears the session down whenever the window is minimized or closed.
 */
@Composable
internal fun LeanStudioOverlay(editor: Editor, modifier: Modifier = Modifier) {
    val projectId = editor.leanStudioProjectId ?: return
    val project = remember(projectId, editor.leanProjectRevision) { editor.leanProject(projectId) }
    if (project == null) {
        LaunchedEffect(projectId) { editor.closeLeanStudio() }
        return
    }
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val minimized = editor.leanStudioMinimized
    var xFraction by remember(editor) { mutableStateOf(0.03f) }
    var yFraction by remember(editor) { mutableStateOf(0.06f) }
    var widthFraction by remember(editor) { mutableStateOf(0.94f) }
    var heightFraction by remember(editor) { mutableStateOf(0.84f) }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .padding(LocalToolbarCover.current)
            .padding(4.dp),
    ) {
        val margin = 4.dp
        val availW = (maxWidth - margin * 2).coerceAtLeast(120.dp)
        val availH = (maxHeight - margin * 2).coerceAtLeast(80.dp)
        val minW = minOf(340.dp, availW)
        val minH = minOf(300.dp, availH)
        val baseWidth = (availW * widthFraction).coerceIn(minW, availW)
        val width = if (minimized) minOf(baseWidth, 460.dp).coerceAtLeast(minW) else baseWidth
        val height = if (minimized) 46.dp else (availH * heightFraction).coerceIn(minH, availH)
        val travelX = (availW - width).coerceAtLeast(0.dp)
        val travelY = (availH - height).coerceAtLeast(0.dp)
        val left = margin + travelX * xFraction
        val top = margin + travelY * yFraction
        val availWPx = with(density) { availW.toPx() }.coerceAtLeast(1f)
        val availHPx = with(density) { availH.toPx() }.coerceAtLeast(1f)
        val widthNow by rememberUpdatedState(with(density) { width.toPx() })
        val heightNow by rememberUpdatedState(with(density) { height.toPx() })
        val xNow by rememberUpdatedState(xFraction)
        val yNow by rememberUpdatedState(yFraction)
        val wNow by rememberUpdatedState(widthFraction)
        val hNow by rememberUpdatedState(heightFraction)

        val moveModifier = Modifier.pointerInput(availWPx, availHPx) {
            var startX = 0f; var startY = 0f
            detectDragGestures(
                onDragStart = { startX = xNow; startY = yNow },
                onDrag = { change, drag ->
                    change.consume()
                    val tx = (availWPx - widthNow).coerceAtLeast(0f)
                    val ty = (availHPx - heightNow).coerceAtLeast(0f)
                    if (tx > 0.5f) startX = (startX + drag.x / tx).coerceIn(0f, 1f)
                    if (ty > 0.5f) startY = (startY + drag.y / ty).coerceIn(0f, 1f)
                    xFraction = startX
                    yFraction = startY
                },
            )
        }
        val resizeModifier = Modifier.pointerInput(availWPx, availHPx) {
            var startW = 0f; var startH = 0f
            detectDragGestures(
                onDragStart = { startW = availWPx * wNow; startH = availHPx * hNow },
                onDrag = { change, drag ->
                    change.consume()
                    val minWPx = with(density) { minW.toPx() }
                    val minHPx = with(density) { minH.toPx() }
                    val nextW = (startW + drag.x).coerceIn(minWPx, availWPx)
                    val nextH = (startH + drag.y).coerceIn(minHPx, availHPx)
                    widthFraction = (nextW / availWPx).coerceIn(0.25f, 1f)
                    heightFraction = (nextH / availHPx).coerceIn(0.25f, 1f)
                    startW = nextW; startH = nextH
                },
            )
        }
        val shape = RoundedCornerShape(14.dp)
        Box(
            Modifier
                .offset(left, top)
                .size(width, height)
                .clip(shape)
                .background(palette.menuBg.toComposeColor())
                .border(1.dp, palette.border.toComposeColor(), shape)
                .keepsTouches(),
        ) {
            Column(Modifier.fillMaxSize()) {
                // Header strip: draggable move target, title, status, minimize/close.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .background(palette.panel.toComposeColor())
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        Modifier.weight(1f).fillMaxHeight().then(moveModifier),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(palette.accent.toComposeColor()),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("λ", color = palette.onAccent.toComposeColor(), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                project.displayTitle(),
                                color = palette.text.toComposeColor(),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "Lean 4 · ${project.leanStatus.label}",
                                color = statusColor(project.leanStatus, palette).toComposeColor(),
                                fontSize = 9.5.sp,
                                maxLines = 1,
                            )
                        }
                    }
                    HeaderIconButton(
                        icon = if (minimized) XnotesIcons.restore else XnotesIcons.minus,
                        description = stringResource(if (minimized) R.string.lean_restore else R.string.lean_minimize),
                        tint = palette.textDim.toComposeColor(),
                    ) { if (minimized) editor.restoreLeanStudio() else editor.minimizeLeanStudio() }
                    HeaderIconButton(
                        icon = XnotesIcons.close,
                        description = stringResource(R.string.lean_close),
                        tint = palette.text.toComposeColor(),
                    ) { editor.closeLeanStudio() }
                }
                if (!minimized) {
                    LeanWindowBody(editor, project, palette, Modifier.fillMaxWidth().weight(1f))
                    // Resize grip at the bottom-right corner.
                    Box(
                        Modifier.align(Alignment.End).offset(y = (-26).dp).size(26.dp).then(resizeModifier),
                        contentAlignment = Alignment.BottomEnd,
                    ) {
                        Icon(XnotesIcons.grip, "Resize studio", tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, tint: ComposeColor, onClick: () -> Unit) {
    Box(
        Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun LeanWindowBody(editor: Editor, project: LeanProject, palette: Palette, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    editor.contentVersion // observe file/project management and status updates
    val fileIndex = project.activeFile.coerceIn(0, project.files.lastIndex)
    val file = project.files[fileIndex]
    var showBackend by remember(project.id) { mutableStateOf(false) }
    var fileClipboard by remember { mutableStateOf<LeanFileClipboard?>(null) }
    var narrowPane by remember(project.id) { mutableIntStateOf(0) }
    var sourceField by remember(project.id, file) {
        mutableStateOf(TextFieldValue(file.source, TextRange(file.source.length)))
    }
    val latestText by rememberUpdatedState(sourceField.text)
    val savedText = remember(project.id, file) { arrayOf(file.source) }
    val packState by MathlibPack.installState.collectAsState()
    val sourceState by MathlibPack.sourceState.collectAsState()
    val sourcesInstalled = sourceState.phase == MathlibSourcePhase.INSTALLED
    LaunchedEffect(Unit) { MathlibPack.refresh(context) }
    val importScan = remember(sourceField.text) { LeanImports.scan(sourceField.text) }
    val importKey = remember(importScan) { importScan.imports.joinToString("\n") }
    val deviceSnapshot = remember(project.id) { DeviceMemory.snapshot(context) }
    var gateApprovedKey by remember(project.id, file) { mutableStateOf<String?>(null) }
    var gateStoppedKey by remember(project.id, file) { mutableStateOf<String?>(null) }
    var gatePrompt by remember(project.id, file) { mutableStateOf<ImportGatePrompt?>(null) }
    var gateReviewToken by remember(project.id, file) { mutableIntStateOf(0) }
    var workerMemory by remember(project.id, file) { mutableStateOf<LeanWorkerMemory?>(null) }
    var definitionPreview by remember(project.id, file) { mutableStateOf<DefinitionPreview?>(null) }
    var definitionNeedsSources by remember(project.id, file) { mutableStateOf(false) }

    fun flushSource() {
        val text = sourceField.text
        if (text != savedText[0]) {
            editor.saveLeanFileSource(project.id, file, text)
            savedText[0] = text
        }
    }
    DisposableEffect(project.id, file) {
        onDispose {
            val text = latestText
            if (text != savedText[0]) editor.saveLeanFileSource(project.id, file, text)
        }
    }
    LaunchedEffect(sourceField.text, project.id, file) {
        val text = sourceField.text
        if (text == savedText[0]) return@LaunchedEffect
        delay(850)
        if (sourceField.text == text && text != savedText[0]) {
            editor.saveLeanFileSource(project.id, file, text)
            savedText[0] = text
        }
    }

    var serverInput by remember(project.id) { mutableStateOf(project.serverUrl) }
    var connectGen by remember(project.id) { mutableIntStateOf(0) }
    var lspState by remember(project.id, file, project.serverUrl, project.backendMode) { mutableStateOf(LeanLspState("connecting")) }
    var lspClient by remember(project.id, file, file.name, project.serverUrl, project.backendMode, connectGen) { mutableStateOf<LeanSession?>(null) }
    var lspKey by remember(project.id, file, file.name, project.serverUrl, project.backendMode) { mutableStateOf(project.serverUrl) }
    val lspConnected = lspState.status == "connected" && lspState.checked
    val docUri = remember(project.id, file.name) { LeanLspClient.documentUri(project.id, file.name) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            flushSource()
            scope.launch {
                val imported = withContext(Dispatchers.IO) { readLeanImport(context, uri) }
                if (imported == null) {
                    editor.message = context.getString(R.string.lean_import_failed)
                } else {
                    val added = editor.importLeanFile(project.id, imported.first, imported.second)
                    if (added == null) editor.message = context.getString(R.string.lean_import_failed)
                    else editor.message = context.getString(R.string.lean_imported, added.name)
                }
            }
        }
    }
    fun connectBackend(raw: String, mode: String = "") {
        val url = LeanBackend.normalizeEndpoint(raw)
        val requested = mode.takeIf { it == LeanBackend.MODE_COMPANION || it == LeanBackend.MODE_ON_DEVICE }
        if (url.isEmpty()) {
            // Default: built-in on-device runtime — no URL, no network; the LSP effect spawns lean --server.
            serverInput = ""
            lspKey = ""
            lspState = LeanLspState("connecting")
            editor.updateLeanProjectMeta(project.id, serverUrl = "", backendMode = LeanBackend.MODE_ON_DEVICE)
            connectGen++
            return
        }
        runCatching { LeanLspClient.parseEndpoint(url) }.onSuccess {
            val chosen = requested ?: LeanBackend.modeFor(url, project.backendMode)
            serverInput = url
            lspKey = url
            editor.updateLeanProjectMeta(project.id, serverUrl = url, backendMode = chosen)
            connectGen++
        }.onFailure { lspState = LeanLspState("error", message = it.message) }
    }

    fun handleDefinition(location: LeanDefinitionLocation?) {
        mainHandler.post {
            if (location == null) {
                definitionPreview = DefinitionPreview("", context.getString(R.string.lean_definition_none), found = false)
                return@post
            }
            scope.launch {
                val preview = withContext(Dispatchers.IO) {
                    buildDefinitionPreview(context, location, MathlibPack.sourceRoot(context))
                }
                definitionPreview = preview
            }
        }
    }

    // Pre-flight gate: resolve Mathlib closure from the bundled manifest without spawning Lean.
    // Heavy graphs and a missing pack require an explicit decision before any LSP session starts.
    LaunchedEffect(
        project.id, file, importKey, lspKey, project.backendMode, packState.phase, gateReviewToken,
    ) {
        val local = lspKey.trim().isEmpty()
        if (!local) {
            gatePrompt = null
            gateStoppedKey = null
            gateApprovedKey = importKey
            return@LaunchedEffect
        }
        if (gateStoppedKey != null && gateStoppedKey != importKey) gateStoppedKey = null
        if (gateStoppedKey == importKey) {
            gateApprovedKey = null
            gatePrompt = null
            return@LaunchedEffect
        }
        if (gateApprovedKey == importKey) {
            gatePrompt = null
            return@LaunchedEffect
        }
        if (HeavyEnginePolicy.shouldSerialize(context) && ComputeManager.isEngineRunning()) {
            gateApprovedKey = null
            gatePrompt = ImportGatePrompt.PythonMemory(importKey, ComputeManager.hasActiveCells())
            return@LaunchedEffect
        }
        if (!importScan.usesMathlib) {
            gatePrompt = null
            gateApprovedKey = importKey
            return@LaunchedEffect
        }
        if (!MathlibPack.isInstalled(context)) {
            gateApprovedKey = null
            gatePrompt = ImportGatePrompt.MissingPack(importKey, importScan.mathlibImports)
            return@LaunchedEffect
        }
        val resolved = withContext(Dispatchers.IO) {
            runCatching {
                val manifest = MathlibPack.manifest(context)
                val closure = MathlibPack.closure(manifest, importScan.imports)
                val fixes = LeanImports.quickFixes(manifest)
                closure to fixes
            }
        }
        val bundle = resolved.getOrNull()
        if (bundle == null) {
            gateApprovedKey = null
            gatePrompt = ImportGatePrompt.MissingPack(importKey, importScan.mathlibImports)
            return@LaunchedEffect
        }
        val (closure, fixes) = bundle
        val threshold = DeviceTierPolicy.heavyImportThresholdBytes(deviceSnapshot.tier)
        val heavy = importScan.hasBroadHub || closure.bytes > threshold
        if (heavy) {
            gateApprovedKey = null
            gatePrompt = ImportGatePrompt.Heavy(
                importKey, importScan, closure, fixes, deviceSnapshot.tier, importScan.exactMathlib,
            )
        } else {
            gatePrompt = null
            gateApprovedKey = importKey
        }
    }

    // Live LSP session; disposed/closed when the project/file changes, URL/backend changes, an
    // import gate closes, or the window minimizes/closes. Built-in mode starts lean --server.
    LaunchedEffect(
        project.id, file, file.name, lspKey, project.backendMode, connectGen, importKey, gateApprovedKey,
        sourcesInstalled,
    ) {
        workerMemory = null
        if (gateApprovedKey != importKey) {
            lspState = LeanLspState("paused", message = context.getString(R.string.lean_heavy_stopped))
            lspClient = null
            return@LaunchedEffect
        }
        // No configured URL means the default built-in on-device runtime (including legacy projects
        // that stored offline/blank); a configured loopback or wss URL uses the WebSocket bridge.
        val localRequested = lspKey.trim().isEmpty()
        var client: LeanSession? = null
        try {
            val active = if (localRequested) {
                var mathlibLib: java.io.File? = null
                if (importScan.usesMathlib) {
                    mathlibLib = withContext(Dispatchers.IO) {
                        val manifest = MathlibPack.manifest(context)
                        val closure = MathlibPack.closure(manifest, importScan.imports)
                        if (closure.modules.isNotEmpty()) {
                            MathlibPack.materialize(context, closure.modules) { done, total ->
                                mainHandler.post {
                                    lspState = LeanLspState(
                                        "connecting",
                                        message = context.getString(R.string.lean_preparing_mathlib, done, total),
                                    )
                                }
                            }
                            MathlibPack.materializedLibRoot(context, manifest.meta)
                        } else null
                    }
                }
                val mathlibSrc = if (importScan.usesMathlib && sourcesInstalled) MathlibPack.sourceRoot(context) else null
                // The LSP client and liblean.so live in android:process=":lean"; the UI only
                // exchanges document operations and state snapshots with that worker.
                RemoteLeanSession(
                    context.applicationContext,
                    mathlibLib?.absolutePath,
                    mathlibSrc?.absolutePath,
                    onMemory = { memory -> mainHandler.post { workerMemory = memory } },
                    onDefinition = { location -> handleDefinition(location) },
                ) { state ->
                    mainHandler.post { lspState = state }
                }
            } else {
                LeanLspClient(
                    LeanBackend.normalizeEndpoint(lspKey),
                    onDefinition = { location -> handleDefinition(location) },
                ) { state ->
                    mainHandler.post { lspState = state }
                }
            }
            client = active
            lspClient = active
            lspState = LeanLspState("connecting")
            val pos = LeanText.lspPosition(sourceField.text, sourceField.selection.start)
            active.start(docUri, sourceField.text, pos.first, pos.second)
            awaitCancellation()
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            lspState = LeanLspState("error", message = t.message ?: t.javaClass.simpleName)
        } finally {
            client?.close()
            if (lspClient === client) lspClient = null
            workerMemory = null
        }
    }
    LaunchedEffect(
        lspClient, lspState.status, sourceField.text, sourceField.selection.start,
        gateApprovedKey, importKey,
    ) {
        val client = lspClient ?: return@LaunchedEffect
        if (gateApprovedKey != importKey) return@LaunchedEffect
        if (lspState.status != "connected") return@LaunchedEffect
        delay(if (importScan.usesMathlib) 700 else 320)
        val pos = LeanText.lspPosition(sourceField.text, sourceField.selection.start)
        client.updateDocument(sourceField.text, pos.first, pos.second)
    }

    val hasErrors = lspState.diagnostics.any { it.severity == 1 }
    val hasWarnings = lspState.diagnostics.any { it.severity == 2 }
    val derivedStatus = LeanText.localStatus(
        sourceField.text, lspConnected, hasErrors, hasWarnings, LeanText.hasCustomAxiom(sourceField.text),
    )
    LaunchedEffect(derivedStatus, lspState.goal) {
        val goal = lspState.goal
        if (project.status != derivedStatus.id || (goal.isNotBlank() && project.cachedGoal != goal)) {
            editor.updateLeanProjectMeta(project.id, status = derivedStatus.id, goal = goal.takeIf { it.isNotBlank() })
        }
    }

    fun replaceBroadImports(module: String) {
        val re = Regex("""^([ \t]*(?:(?:public|private|meta)[ \t]+)*import[ \t]+)([A-Za-z_][A-Za-z0-9_'.]*)""")
        val out = sourceField.text.split("\n").joinToString("\n") { line ->
            val m = re.find(line)
            val imported = m?.groupValues?.getOrNull(2)
            if (imported != null && (imported == "Mathlib" || imported == "Mathlib.Tactic" || imported.endsWith(".All"))) {
                m.groupValues[1] + module
            } else line
        }
        sourceField = sourceField.copy(text = out, selection = TextRange(sourceField.selection.start.coerceIn(0, out.length)))
    }
    fun insertAtCursor(symbol: String) {
        val v = sourceField
        val start = minOf(v.selection.start, v.selection.end).coerceIn(0, v.text.length)
        val end = maxOf(v.selection.start, v.selection.end).coerceIn(0, v.text.length)
        val text = v.text.replaceRange(start, end, symbol)
        sourceField = TextFieldValue(text, TextRange(start + symbol.length))
    }

    fun shareActiveLeanFile() {
        flushSource()
        val target = file
        scope.launch {
            val shared = withContext(Dispatchers.IO) { shareLeanFile(context, target.name, target.source) }
            if (!shared) editor.message = context.getString(R.string.lean_share_failed)
        }
    }
    fun jumpToDiagnostic(d: LeanDiagnostic) {
        val offset = LeanText.offsetForLspPosition(sourceField.text, d.line, d.character)
        sourceField = sourceField.copy(selection = TextRange(offset))
    }
    fun shareProjectZip() {
        flushSource()
        val target = project
        scope.launch {
            val shared = withContext(Dispatchers.IO) { shareLeanProject(context, target) }
            if (!shared) editor.message = context.getString(R.string.lean_share_failed)
        }
    }

    val effectiveMode = LeanBackend.modeFor(project.serverUrl, project.backendMode)
    val backendLabel = when {
        lspState.status == "connected" -> stringResource(R.string.lean_backend_connected)
        lspState.status == "connecting" -> stringResource(R.string.lean_backend_connecting)
        lspState.status == "error" -> stringResource(R.string.lean_backend_error)
        project.serverUrl.isBlank() -> stringResource(R.string.lean_backend_builtin)
        effectiveMode == LeanBackend.MODE_COMPANION -> stringResource(R.string.lean_backend_companion_short)
        else -> stringResource(R.string.lean_backend_ondevice_short)
    }
    val backendTint = when {
        lspState.status == "connected" -> ComposeColor(0xFF34A853)
        lspState.status == "connecting" -> ComposeColor(0xFFF59E0B)
        lspState.status == "error" -> palette.danger.toComposeColor()
        else -> palette.accent.toComposeColor()
    }

    BoxWithConstraints(modifier) {
        val availableWidth = maxWidth
        val wideLayout = availableWidth >= 760.dp
        var explorerShown by remember(project.id, wideLayout) { mutableStateOf(wideLayout) }
        Column(Modifier.fillMaxSize()) {
            // Organized top bar: explorer toggle, project/file breadcrumb, backend status.
            Row(
                Modifier.fillMaxWidth().height(40.dp)
                    .background(palette.panel.toComposeColor())
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LeanStudioIconButton(
                    icon = XnotesIcons.folder,
                    description = stringResource(R.string.lean_explorer_toggle),
                    tint = if (explorerShown) palette.accent.toComposeColor() else palette.textDim.toComposeColor(),
                    background = if (explorerShown) palette.selectionBackground.toComposeColor() else ComposeColor.Transparent,
                    active = explorerShown,
                ) { explorerShown = !explorerShown }
                Row(
                    Modifier.weight(1f).height(28.dp).clip(RoundedCornerShape(7.dp))
                        .clickable { explorerShown = true }.padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        project.name,
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("/", color = palette.textDim.toComposeColor(), fontSize = 11.sp)
                    Icon(XnotesIcons.file, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(13.dp))
                    Text(
                        file.name,
                        color = palette.text.toComposeColor(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                Row(
                    Modifier.height(28.dp).clip(RoundedCornerShape(8.dp))
                        .background(palette.surface.toComposeColor())
                        .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(8.dp))
                        .clickable { showBackend = true }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(backendTint))
                    Icon(XnotesIcons.link, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(12.dp))
                    Text(backendLabel, color = palette.text.toComposeColor(), fontSize = 10.5.sp, maxLines = 1)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))
            // Compact action strip, aligned and horizontally scrollable on narrow windows.
            Row(
                Modifier.fillMaxWidth().background(palette.panel.toComposeColor())
                    .horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!editor.canvasOpen) {
                    LeanActionChip(stringResource(R.string.lean_insert_markdown), palette) {
                        flushSource()
                        val markdown = LeanText.toMarkdown(project, file)
                        editor.message = if (editor.placeLeanMarkdown(project.id, file.name, markdown)) context.getString(R.string.lean_inserted) else context.getString(R.string.lean_insert_failed)
                    }
                }
                LeanActionChip(stringResource(R.string.lean_insert_snapshot), palette) {
                    flushSource()
                    val snippet = sourceField.text.ifBlank { project.name }
                    val ok = editor.placeLeanSnapshot(project.id, file.name, "${project.displayTitle()} · proof", snippet, "proof")
                    editor.message = context.getString(if (ok) R.string.lean_inserted else R.string.lean_insert_failed)
                }
                if (!editor.canvasOpen) {
                    LeanActionChip(stringResource(R.string.lean_update_blocks), palette) {
                        flushSource()
                        val n = editor.updateLeanCanvasBlocks(project.id)
                        editor.message = context.getString(if (n > 0) R.string.lean_blocks_updated else R.string.lean_no_blocks)
                    }
                }
                if (gateStoppedKey == importKey) {
                    LeanActionChip(stringResource(R.string.lean_heavy_review), palette) {
                        gateStoppedKey = null
                        gateReviewToken++
                    }
                }
                LeanActionChip(stringResource(R.string.lean_definition), palette) {
                    if (lspKey.trim().isEmpty() && importScan.usesMathlib && !sourcesInstalled) {
                        definitionNeedsSources = true
                    } else if (lspState.status != "connected" || lspClient == null) {
                        definitionPreview = DefinitionPreview("", context.getString(R.string.lean_definition_none), found = false)
                    } else {
                        val pos = LeanText.lspPosition(sourceField.text, sourceField.selection.start)
                        lspClient?.requestDefinition(pos.first, pos.second)
                    }
                }
                LeanActionChip(stringResource(R.string.lean_share_file), palette) { shareActiveLeanFile() }
                LeanActionChip(stringResource(R.string.lean_share_project), palette) { shareProjectZip() }
            }
            val mem = workerMemory
            if (lspKey.trim().isEmpty() && mem != null && (mem.warning || mem.limitReached) && gateApprovedKey == importKey) {
                Row(
                    Modifier.fillMaxWidth().background(palette.danger.toComposeColor().copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        if (mem.limitReached) {
                            stringResource(R.string.lean_memory_limit_reached, formatPackBytes(mem.pssBytes))
                        } else {
                            stringResource(R.string.lean_memory_warning, formatPackBytes(mem.pssBytes), formatPackBytes(mem.softLimitBytes))
                        },
                        color = if (mem.limitReached) palette.danger.toComposeColor() else palette.text.toComposeColor(),
                        fontSize = 10.5.sp,
                        modifier = Modifier.weight(1f),
                    )
                    LeanActionChip(
                        stringResource(if (mem.limitReached) R.string.lean_memory_review else R.string.lean_memory_stop),
                        palette,
                    ) {
                        gateStoppedKey = importKey
                        gateApprovedKey = null
                        gatePrompt = null
                        workerMemory = null
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))

            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (wideLayout) {
                    Row(Modifier.fillMaxSize()) {
                        if (explorerShown) {
                            LeanExplorerPanel(
                                editor = editor,
                                project = project,
                                palette = palette,
                                clipboard = fileClipboard,
                                onClipboardChange = { fileClipboard = it },
                                onFlush = ::flushSource,
                                onClose = { explorerShown = false },
                                onImportFile = { importLauncher.launch(arrayOf("*/*")) },
                                onShareProject = { shareProjectZip() },
                                onShareFile = { target ->
                                    scope.launch {
                                        val shared = withContext(Dispatchers.IO) { shareLeanFile(context, target.name, target.source) }
                                        if (!shared) editor.message = context.getString(R.string.lean_share_failed)
                                    }
                                },
                                modifier = Modifier.width(238.dp).fillMaxHeight(),
                            )
                            Box(Modifier.width(1.dp).fillMaxHeight().background(palette.border.toComposeColor()))
                        }
                        val workspaceWidth = availableWidth - if (explorerShown) 239.dp else 0.dp
                        LeanWorkspaceArea(
                            editor = editor,
                            project = project,
                            file = file,
                            sourceField = sourceField,
                            palette = palette,
                            lspState = lspState,
                            status = derivedStatus,
                            sideBySide = workspaceWidth >= 520.dp,
                            narrowPane = narrowPane,
                            onNarrowPane = { narrowPane = it },
                            onFieldChange = { sourceField = it },
                            onSymbol = ::insertAtCursor,
                            onSnapshotGoal = { goalText ->
                                val ok = editor.placeLeanSnapshot(project.id, file.name, "Goal · ${project.displayTitle()}", goalText, "goal")
                                editor.message = context.getString(if (ok) R.string.lean_inserted else R.string.lean_insert_failed)
                            },
                            onDiagnostic = ::jumpToDiagnostic,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                } else {
                    Box(Modifier.fillMaxSize()) {
                        LeanWorkspaceArea(
                            editor = editor,
                            project = project,
                            file = file,
                            sourceField = sourceField,
                            palette = palette,
                            lspState = lspState,
                            status = derivedStatus,
                            sideBySide = availableWidth >= 600.dp,
                            narrowPane = narrowPane,
                            onNarrowPane = { narrowPane = it },
                            onFieldChange = { sourceField = it },
                            onSymbol = ::insertAtCursor,
                            onSnapshotGoal = { goalText ->
                                val ok = editor.placeLeanSnapshot(project.id, file.name, "Goal · ${project.displayTitle()}", goalText, "goal")
                                editor.message = context.getString(if (ok) R.string.lean_inserted else R.string.lean_insert_failed)
                            },
                            onDiagnostic = ::jumpToDiagnostic,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (explorerShown) {
                            Box(
                                Modifier.fillMaxSize().background(ComposeColor.Black.copy(alpha = 0.30f))
                                    .clickable { explorerShown = false },
                            )
                            LeanExplorerPanel(
                                editor = editor,
                                project = project,
                                palette = palette,
                                clipboard = fileClipboard,
                                onClipboardChange = { fileClipboard = it },
                                onFlush = ::flushSource,
                                onClose = { explorerShown = false },
                                onImportFile = { importLauncher.launch(arrayOf("*/*")) },
                                onShareProject = { shareProjectZip() },
                                onShareFile = { target ->
                                    scope.launch {
                                        val shared = withContext(Dispatchers.IO) { shareLeanFile(context, target.name, target.source) }
                                        if (!shared) editor.message = context.getString(R.string.lean_share_failed)
                                    }
                                },
                                modifier = Modifier.align(Alignment.CenterStart)
                                    .width((availableWidth * 0.86f).coerceIn(220.dp, 320.dp))
                                    .fillMaxHeight(),
                            )
                        }
                    }
                }
            }
        }
        val prompt = gatePrompt
        if (prompt is ImportGatePrompt.PythonMemory) {
            AlertDialog(
                onDismissRequest = {
                    gateStoppedKey = prompt.importKey
                    gateApprovedKey = null
                    gatePrompt = null
                },
                title = { Text(stringResource(R.string.lean_python_memory_title)) },
                text = {
                    Text(
                        stringResource(if (prompt.activeCell) R.string.lean_python_memory_active_body else R.string.lean_python_memory_body),
                        color = palette.text.toComposeColor(),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        gatePrompt = null
                        ComputeManager.shutdownAll {
                            gateStoppedKey = null
                            gateApprovedKey = prompt.importKey
                        }
                    }) { Text(stringResource(R.string.lean_python_memory_stop_python)) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        gateStoppedKey = prompt.importKey
                        gateApprovedKey = null
                        gatePrompt = null
                    }) { Text(stringResource(R.string.lean_heavy_stop)) }
                },
            )
        } else if (prompt is ImportGatePrompt.MissingPack) {
            val busy = packState.phase == MathlibInstallPhase.DOWNLOADING || packState.phase == MathlibInstallPhase.VERIFYING
            AlertDialog(
                onDismissRequest = {
                    gateStoppedKey = prompt.importKey
                    gateApprovedKey = null
                    gatePrompt = null
                },
                title = { Text(stringResource(R.string.lean_mathlib_missing_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.lean_mathlib_missing_body), color = palette.text.toComposeColor(), fontSize = 12.sp, lineHeight = 17.sp)
                        Text(prompt.modules.take(4).joinToString(", "), color = palette.textDim.toComposeColor(), fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
                        when (packState.phase) {
                            MathlibInstallPhase.DOWNLOADING -> Text(
                                stringResource(
                                    R.string.lean_mathlib_downloading,
                                    packState.chunkIndex.coerceAtMost(packState.chunkCount),
                                    packState.chunkCount,
                                    formatPackBytes(packState.bytesDone),
                                    formatPackBytes(packState.bytesTotal),
                                ),
                                color = palette.accent.toComposeColor(), fontSize = 11.sp,
                            )
                            MathlibInstallPhase.VERIFYING -> Text(
                                stringResource(R.string.lean_mathlib_verifying),
                                color = palette.accent.toComposeColor(), fontSize = 11.sp,
                            )
                            MathlibInstallPhase.FAILED -> Text(
                                stringResource(R.string.lean_mathlib_failed, packState.message ?: "unknown error"),
                                color = palette.danger.toComposeColor(), fontSize = 11.sp,
                            )
                            else -> Unit
                        }
                    }
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton(onClick = {
                            gatePrompt = null
                            showBackend = true
                        }) { Text(stringResource(R.string.lean_mathlib_use_companion)) }
                        TextButton(
                            enabled = !busy && packState.phase != MathlibInstallPhase.INSTALLED,
                            onClick = { MathlibPack.startInstall(context) },
                        ) {
                            Text(stringResource(if (packState.phase == MathlibInstallPhase.FAILED) R.string.lean_mathlib_retry else R.string.lean_mathlib_download))
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        gateStoppedKey = prompt.importKey
                        gateApprovedKey = null
                        gatePrompt = null
                    }) { Text(stringResource(R.string.lean_heavy_stop)) }
                },
            )
        } else if (prompt is ImportGatePrompt.Heavy) {
            val reason = when {
                prompt.exactMathlib -> stringResource(R.string.lean_heavy_exact_mathlib)
                prompt.scan.hasBroadHub -> stringResource(R.string.lean_heavy_broad)
                else -> stringResource(R.string.lean_heavy_large)
            }
            val tierLabel = stringResource(
                when (prompt.tier) {
                    DeviceTier.COMPACT -> R.string.lean_tier_compact
                    DeviceTier.STANDARD -> R.string.lean_tier_standard
                    DeviceTier.HIGH -> R.string.lean_tier_high
                },
            )
            AlertDialog(
                onDismissRequest = {
                    gateStoppedKey = prompt.importKey
                    gateApprovedKey = null
                    gatePrompt = null
                },
                title = { Text(stringResource(R.string.lean_heavy_title)) },
                text = {
                    Column(
                        Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Text(
                            stringResource(
                                R.string.lean_heavy_body, reason, prompt.closure.modules.size,
                                formatPackBytes(prompt.closure.bytes), tierLabel,
                            ),
                            color = palette.text.toComposeColor(),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                        if (prompt.fixes.isNotEmpty()) {
                            Text(stringResource(R.string.lean_heavy_quickfix), color = palette.textDim.toComposeColor(), fontSize = 11.sp)
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                for (fix in prompt.fixes) {
                                    LeanDialogAction(fix, palette) {
                                        replaceBroadImports(fix)
                                        gatePrompt = null
                                        gateStoppedKey = null
                                        gateApprovedKey = null
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        gateApprovedKey = prompt.importKey
                        gateStoppedKey = null
                        gatePrompt = null
                    }) { Text(stringResource(R.string.lean_heavy_proceed)) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        gateStoppedKey = prompt.importKey
                        gateApprovedKey = null
                        gatePrompt = null
                    }) { Text(stringResource(R.string.lean_heavy_stop)) }
                },
            )
        }
        definitionPreview?.let { preview ->
            AlertDialog(
                onDismissRequest = { definitionPreview = null },
                title = { Text(stringResource(R.string.lean_definition_title)) },
                text = {
                    Column(
                        Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (preview.location.isNotBlank()) {
                            Text(preview.location, color = palette.accent.toComposeColor(), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                        if (preview.excerpt.isNotBlank()) {
                            Box(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).background(palette.paper.toComposeColor())
                                    .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(7.dp)).padding(8.dp),
                            ) {
                                Text(preview.excerpt, color = palette.text.toComposeColor(), fontSize = 10.5.sp, lineHeight = 14.sp, fontFamily = FontFamily.Monospace)
                            }
                        } else {
                            Text(
                                if (preview.found) stringResource(R.string.lean_definition_source_unavailable) else stringResource(R.string.lean_definition_none),
                                color = palette.textDim.toComposeColor(), fontSize = 11.5.sp, lineHeight = 16.sp,
                            )
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { definitionPreview = null }) { Text(stringResource(R.string.lean_close)) } },
            )
        }
        if (definitionNeedsSources) {
            AlertDialog(
                onDismissRequest = { definitionNeedsSources = false },
                title = { Text(stringResource(R.string.lean_definition_title)) },
                text = { Text(stringResource(R.string.lean_definition_needs_sources), color = palette.text.toComposeColor(), fontSize = 12.sp, lineHeight = 17.sp) },
                confirmButton = {
                    TextButton(onClick = {
                        definitionNeedsSources = false
                        showBackend = true
                    }) { Text(stringResource(R.string.lean_definition_open_backend)) }
                },
                dismissButton = { TextButton(onClick = { definitionNeedsSources = false }) { Text(stringResource(R.string.lean_cancel)) } },
            )
        }
        if (showBackend) {
            val localRuntime = remember(showBackend, project.id) { LeanLocalRuntime.status(context) }
            val shownMode = if (project.serverUrl.isBlank()) {
                LeanBackend.MODE_ON_DEVICE
            } else {
                LeanBackend.modeFor(project.serverUrl, project.backendMode)
            }
            LeanBackendDialog(
                currentUrl = serverInput,
                currentMode = shownMode,
                localRuntimeAvailable = localRuntime.available,
                localRuntimeReason = localRuntime.reason,
                palette = palette,
                onApply = { url, mode -> connectBackend(url, mode) },
                onDismiss = { showBackend = false },
            )
        }
    }
}

private fun buildDefinitionPreview(context: Context, location: LeanDefinitionLocation, sourceRoot: java.io.File?): DefinitionPreview {
    val path = runCatching { android.net.Uri.parse(location.uri).path }.getOrNull()
    val file = path?.let { runCatching { java.io.File(it).canonicalFile }.getOrNull() }
    var shownPath = location.uri
    if (file != null && sourceRoot != null) {
        val root = runCatching { sourceRoot.canonicalFile }.getOrNull()
        val rel = if (root != null) runCatching { file.relativeTo(root).path }.getOrNull() else null
        if (!rel.isNullOrBlank() && !rel.startsWith("..")) shownPath = rel
    }
    val title = context.getString(R.string.lean_definition_location, shownPath, location.line + 1)
    if (file == null) return DefinitionPreview(title, "")
    if (!file.isFile) return DefinitionPreview(title, "")
    val lines = runCatching { file.readLines() }.getOrNull() ?: return DefinitionPreview(title, "")
    val from = (location.line - 2).coerceAtLeast(0)
    val to = (location.line + 3).coerceAtMost(lines.size)
    if (from >= to) return DefinitionPreview(title, "")
    val excerpt = (from until to).joinToString("\n") { idx ->
        "%4d  %s".format(idx + 1, lines[idx].take(180))
    }
    return DefinitionPreview(title, excerpt)
}

@Composable
private fun LeanStudioIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: ComposeColor,
    background: ComposeColor,
    active: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(background)
            .border(1.dp, (if (active) LocalPalette.current.accent else LocalPalette.current.border).toComposeColor(), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun LeanWorkspaceArea(
    editor: Editor,
    project: LeanProject,
    file: LeanFile,
    sourceField: TextFieldValue,
    palette: Palette,
    lspState: LeanLspState,
    status: LeanStatus,
    sideBySide: Boolean,
    narrowPane: Int,
    onNarrowPane: (Int) -> Unit,
    onFieldChange: (TextFieldValue) -> Unit,
    onSymbol: (String) -> Unit,
    onSnapshotGoal: (String) -> Unit,
    onDiagnostic: (LeanDiagnostic) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (sideBySide) {
        Row(modifier) {
            LeanCodePane(project, file, sourceField, palette, Modifier.weight(1.06f).fillMaxHeight(), onFieldChange = onFieldChange, onSymbol = onSymbol)
            Box(Modifier.width(1.dp).fillMaxHeight().background(palette.border.toComposeColor()))
            LeanInfoviewPane(editor, project, file, lspState, status, palette, Modifier.weight(0.94f).fillMaxHeight(), onSnapshotGoal, onDiagnostic)
        }
    } else {
        Column(modifier) {
            Row(
                Modifier.fillMaxWidth().height(34.dp).background(palette.panel.toComposeColor()).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for ((i, label) in listOf(
                    stringResource(R.string.lean_workspace_code) to (lspState.diagnostics.count { it.severity == 1 }),
                    stringResource(R.string.lean_workspace_infoview) to lspState.diagnostics.size,
                ).withIndex()) {
                    val selected = narrowPane == i
                    Row(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(7.dp))
                            .background(if (selected) palette.selectionBackground.toComposeColor() else ComposeColor.Transparent)
                            .clickable { onNarrowPane(i) },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            label.first,
                            color = (if (selected) palette.selectionForeground else palette.textDim).toComposeColor(),
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        if (i == 1 && label.second > 0) {
                            Spacer(Modifier.width(4.dp))
                            Text("(${label.second})", color = palette.textDim.toComposeColor(), fontSize = 10.sp)
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))
            if (narrowPane == 0) {
                LeanCodePane(project, file, sourceField, palette, Modifier.fillMaxWidth().weight(1f), onFieldChange = onFieldChange, onSymbol = onSymbol)
            } else {
                LeanInfoviewPane(editor, project, file, lspState, status, palette, Modifier.fillMaxWidth().weight(1f), onSnapshotGoal, onDiagnostic)
            }
        }
    }
}

@Composable
private fun LeanCodePane(
    project: LeanProject,
    file: LeanFile,
    field: TextFieldValue,
    palette: Palette,
    modifier: Modifier = Modifier,
    onFieldChange: (TextFieldValue) -> Unit,
    onSymbol: (String) -> Unit,
) {
    val transformation = remember(palette) { LeanSyntaxTransformation(palette) }
    var editorSize by remember { mutableFloatStateOf(12.5f) }
    Column(modifier.background(palette.surface.toComposeColor())) {
        Row(
            Modifier.fillMaxWidth().height(30.dp).background(palette.panel.toComposeColor()).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(XnotesIcons.file, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(13.dp))
            Text(
                file.name,
                color = palette.text.toComposeColor(),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                project.toolchain,
                color = palette.textDim.toComposeColor(),
                fontSize = 9.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.weight(1f))
            val pos = LeanText.lspPosition(field.text, field.selection.start)
            Text(
                "Ln ${pos.first + 1}:${pos.second + 1}",
                color = palette.textDim.toComposeColor(),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
            )
            LeanTextToolButton("−", palette, enabled = editorSize > 10f) { editorSize = (editorSize - 1f).coerceAtLeast(10f) }
            LeanTextToolButton("+", palette, enabled = editorSize < 20f) { editorSize = (editorSize + 1f).coerceAtMost(20f) }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))
        Row(
            Modifier.fillMaxWidth().background(palette.panel.toComposeColor())
                .horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (sym in LeanText.QUICK_SYMBOLS) {
                Box(
                    Modifier.size(25.dp).clip(RoundedCornerShape(6.dp)).background(palette.surfaceHi.toComposeColor())
                        .clickable(role = Role.Button) { onSymbol(sym) },
                    contentAlignment = Alignment.Center,
                ) { Text(sym, color = palette.text.toComposeColor(), fontSize = 13.sp) }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))
        Box(
            Modifier.fillMaxWidth().weight(1f).padding(6.dp).clip(RoundedCornerShape(8.dp))
                .background(palette.paper.toComposeColor())
                .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(8.dp)),
        ) {
            BasicTextField(
                value = field,
                onValueChange = { next ->
                    val expanded = LeanText.expandUnicodeShortcut(next.text, next.selection.start)
                    val v = when {
                        expanded != null -> TextFieldValue(expanded.first, TextRange(expanded.second))
                        next.text.length == field.text.length + 1 -> {
                            val indented = LeanText.autoIndentAfterNewline(field.text, next.text, next.selection.start)
                            if (indented != null) TextFieldValue(indented.first, TextRange(indented.second)) else next
                        }
                        else -> next
                    }
                    onFieldChange(v)
                },
                textStyle = TextStyle(
                    color = palette.text.toComposeColor(),
                    fontSize = editorSize.sp,
                    lineHeight = (editorSize * 1.44f).sp,
                    fontFamily = FontFamily.Monospace,
                ),
                cursorBrush = SolidColor(palette.accent.toComposeColor()),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    keyboardType = KeyboardType.Ascii,
                ),
                visualTransformation = transformation,
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp),
            )
        }
    }
}

@Composable
private fun LeanTextToolButton(label: String, palette: Palette, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(22.dp).clip(RoundedCornerShape(6.dp))
            .background(palette.surface.toComposeColor())
            .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = (if (enabled) palette.text else palette.disabled).toComposeColor(),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun LeanInfoviewPane(
    editor: Editor,
    project: LeanProject,
    file: LeanFile,
    lspState: LeanLspState,
    status: LeanStatus,
    palette: Palette,
    modifier: Modifier = Modifier,
    onSnapshotGoal: (String) -> Unit,
    onDiagnostic: (LeanDiagnostic) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }
    val connected = lspState.status == "connected"
    val diagnostics = lspState.diagnostics
    val goal = lspState.goal.ifBlank { if (connected) "" else project.cachedGoal }
    var goalCopied by remember(goal) { mutableStateOf(false) }
    LaunchedEffect(goalCopied) {
        if (goalCopied) {
            delay(1500L)
            goalCopied = false
        }
    }
    val connectionLabel = when (lspState.status) {
        "connected" -> stringResource(R.string.lean_backend_connected)
        "connecting" -> stringResource(R.string.lean_backend_connecting)
        "error" -> stringResource(R.string.lean_backend_error)
        else -> stringResource(R.string.lean_backend_not_connected)
    }
    Column(modifier.background(palette.surface.toComposeColor())) {
        Row(
            Modifier.fillMaxWidth().height(30.dp).background(palette.panel.toComposeColor()).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Infoview", color = palette.text.toComposeColor(), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(if (lspState.status == "error") palette.danger.toComposeColor() else if (connected) ComposeColor(0xFF34A853) else palette.textDim.toComposeColor()))
            Text(connectionLabel, color = palette.textDim.toComposeColor(), fontSize = 9.5.sp)
            Box(Modifier.size(3.dp))
            Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(statusColor(status, palette).toComposeColor()))
            Text(status.label, color = statusColor(status, palette).toComposeColor(), fontSize = 9.5.sp)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (goal.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(stringResource(R.string.lean_goals), color = palette.accent.toComposeColor(), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    LeanActionChip(stringResource(if (goalCopied) R.string.lean_goal_copied else R.string.lean_copy_goal), palette) {
                        clipboard?.let { SystemClipboard.putText(it, context.getString(R.string.lean_goals), goal) }
                        goalCopied = true
                    }
                    LeanActionChip(stringResource(R.string.lean_insert_snapshot), palette) { onSnapshotGoal(goal) }
                }
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(palette.paper.toComposeColor())
                        .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(8.dp)).padding(8.dp),
                ) {
                    Text(goal, color = palette.text.toComposeColor(), fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, lineHeight = 16.sp)
                }
            } else {
                val hint = when (lspState.status) {
                    "connecting" -> stringResource(R.string.lean_connecting)
                    "error" -> lspState.message ?: stringResource(R.string.lean_viewer_failed)
                    "connected" -> stringResource(R.string.lean_no_goals)
                    else -> stringResource(R.string.lean_offline_hint)
                }
                Text(hint, color = palette.textDim.toComposeColor(), fontSize = 11.5.sp, lineHeight = 16.sp)
            }
            if (diagnostics.isNotEmpty()) {
                Text(
                    "${stringResource(R.string.lean_diagnostics)} (${diagnostics.size})",
                    color = palette.accent.toComposeColor(),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                for (d in diagnostics.take(24)) {
                    DiagnosticCard(d, palette) { onDiagnostic(d) }
                }
            } else if (connected) {
                Text(stringResource(R.string.lean_no_diagnostics), color = palette.textDim.toComposeColor(), fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun DiagnosticCard(d: LeanDiagnostic, palette: Palette, onClick: () -> Unit) {
    val color = when (d.severity) {
        1 -> palette.danger
        2 -> com.xnotes.core.model.Rgba(245, 158, 11, 255)
        else -> palette.accent
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).background(palette.paper.toComposeColor())
            .border(1.dp, color.toComposeColor().copy(alpha = 0.45f), RoundedCornerShape(7.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("L${d.line + 1}:${d.character + 1}", color = color.toComposeColor(), fontSize = 9.5.sp, fontFamily = FontFamily.Monospace)
        Text(d.message, color = palette.text.toComposeColor(), fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun LeanChip(label: String, selected: Boolean, accent: Palette, onClick: () -> Unit) {
    val bg = if (selected) accent.selectionBackground else accent.surface
    val fg = if (selected) accent.selectionForeground else accent.textDim
    Box(
        Modifier.height(26.dp).clip(RoundedCornerShape(8.dp)).background(bg.toComposeColor())
            .border(1.dp, accent.border.toComposeColor(), RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = fg.toComposeColor(), fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun LeanActionChip(label: String, palette: Palette, onClick: () -> Unit) {
    Box(
        Modifier.height(28.dp).clip(RoundedCornerShape(8.dp)).background(palette.panel.toComposeColor())
            .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = palette.text.toComposeColor(), fontSize = 10.5.sp, maxLines = 1)
    }
}

internal fun statusColor(status: LeanStatus, palette: Palette): com.xnotes.core.model.Rgba = when (status) {
    LeanStatus.VERIFIED -> com.xnotes.core.model.Rgba(52, 168, 83, 255)
    LeanStatus.SORRY -> com.xnotes.core.model.Rgba(245, 158, 11, 255)
    LeanStatus.ERROR -> palette.danger
    LeanStatus.UNCHECKED -> palette.textDim
}

/** VisualTransformation applying Lean 4 keyword/tactic/comment/string/number colours. */
private class LeanSyntaxTransformation(private val palette: Palette) : VisualTransformation {
    private val keyword = palette.accent
    private val tactic = if (palette.isDark) com.xnotes.core.model.Rgba(121, 214, 166, 255) else com.xnotes.core.model.Rgba(24, 128, 86, 255)
    private val comment = palette.textDim
    private val string = if (palette.isDark) com.xnotes.core.model.Rgba(244, 190, 112, 255) else com.xnotes.core.model.Rgba(176, 112, 20, 255)
    private val number = palette.danger
    private val operator = if (palette.isDark) com.xnotes.core.model.Rgba(122, 190, 255, 255) else com.xnotes.core.model.Rgba(37, 99, 235, 255)

    override fun filter(text: AnnotatedString): TransformedText {
        val spans = LeanSyntax.spans(text.text)
        if (spans.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val styled = buildAnnotatedString {
            append(text)
            for (s in spans) {
                val end = s.end.coerceAtMost(text.length)
                if (s.start < end) {
                    val color = when (s.kind) {
                        LeanTokenKind.KEYWORD -> keyword
                        LeanTokenKind.TACTIC -> tactic
                        LeanTokenKind.COMMENT -> comment
                        LeanTokenKind.STRING -> string
                        LeanTokenKind.NUMBER -> number
                        LeanTokenKind.OPERATOR -> operator
                    }
                    addStyle(SpanStyle(color = color.toComposeColor()), s.start, end)
                }
            }
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }
}

/** Read an imported `.lean` file (bounded) with its display name. IO. */
private fun readLeanImport(context: Context, uri: Uri): Pair<String, String>? = runCatching {
    val display = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "Imported.lean"
    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > 600_000) return null
            out.write(buf, 0, n)
        }
        out.toByteArray()
    } ?: return null
    val source = String(bytes, Charsets.UTF_8)
    if (source.length > 200_000) return null
    display to source
}.getOrNull()

/** Share a single `.lean` source file through the system sheet. */
private fun shareLeanFile(context: Context, name: String, source: String): Boolean = runCatching {
    val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val stem = name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_.-]"), "_").ifBlank { "Main" }
    val file = java.io.File(dir, "$stem.lean")
    file.writeText(source.take(200_000), Charsets.UTF_8)
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_STREAM, uri)
        putExtra(android.content.Intent.EXTRA_SUBJECT, file.name)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(android.content.Intent.createChooser(send, file.name).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    true
}.getOrDefault(false)

/** Write a standalone lake-project ZIP with the `.lean` files and share it through the system sheet. */
private fun shareLeanProject(context: Context, project: LeanProject): Boolean = runCatching {
    val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val stem = project.name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_.-]"), "_").ifBlank { "lean_project" }
    val file = java.io.File(dir, "$stem.zip")
    file.writeBytes(LeanText.exportProjectZip(project))
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "application/zip"
        putExtra(android.content.Intent.EXTRA_STREAM, uri)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(android.content.Intent.createChooser(send, "Lean 4 project").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    true
}.getOrDefault(false)
