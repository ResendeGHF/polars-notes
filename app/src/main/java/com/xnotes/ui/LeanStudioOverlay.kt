package com.xnotes.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.LeanFile
import com.xnotes.core.model.LeanProject
import com.xnotes.core.model.LeanStatus
import com.xnotes.core.model.LeanSyntax
import com.xnotes.core.model.LeanText
import com.xnotes.core.model.LeanTokenKind
import com.xnotes.platform.LeanDiagnostic
import com.xnotes.platform.LeanLspClient
import com.xnotes.platform.LeanLspState
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.Palette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A movable, resizable, minimizable floating Lean 4 studio over the active note canvas.
 * The code editor is a native Compose text field with Lean syntax highlighting and Unicode
 * math shortcuts; the infoview connects to a remote/self-hosted Lean LSP WebSocket bridge and
 * tears the session down whenever the window is minimized or closed.
 */
@Composable
internal fun LeanStudioOverlay(editor: Editor, modifier: Modifier = Modifier) {
    val projectId = editor.leanStudioProjectId ?: return
    val project = editor.leanProject(projectId)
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
    val fileIndex = project.activeFile.coerceIn(0, project.files.lastIndex)
    val file = project.files[fileIndex]
    var sourceField by remember(project.id, fileIndex) {
        mutableStateOf(TextFieldValue(file.source, TextRange(file.source.length)))
    }
    val latestText by rememberUpdatedState(sourceField.text)
    val savedText = remember(project.id, fileIndex) { arrayOf(file.source) }

    fun flushSource() {
        val text = sourceField.text
        if (text != savedText[0]) {
            editor.saveLeanFileSource(project.id, fileIndex, text)
            savedText[0] = text
        }
    }
    DisposableEffect(project.id, fileIndex) {
        onDispose {
            val text = latestText
            if (text != savedText[0]) editor.saveLeanFileSource(project.id, fileIndex, text)
        }
    }
    LaunchedEffect(sourceField.text, project.id, fileIndex) {
        val text = sourceField.text
        if (text == savedText[0]) return@LaunchedEffect
        delay(850)
        if (sourceField.text == text && text != savedText[0]) {
            editor.saveLeanFileSource(project.id, fileIndex, text)
            savedText[0] = text
        }
    }

    var serverInput by remember(project.id) { mutableStateOf(project.serverUrl) }
    var connectGen by remember(project.id) { mutableIntStateOf(0) }
    var lspState by remember(project.id, fileIndex, project.serverUrl) { mutableStateOf(LeanLspState("offline")) }
    var lspClient by remember(project.id, fileIndex, project.serverUrl, connectGen) { mutableStateOf<LeanLspClient?>(null) }
    var lspKey by remember(project.id, fileIndex, project.serverUrl) { mutableStateOf(project.serverUrl) }
    val lspConnected = lspState.status == "connected"
    val docUri = remember(project.id, file.name) { LeanLspClient.documentUri(project.id, file.name) }

    // Live LSP session; disposed/closed when the project/file changes, URL changes, or the window minimizes/closes.
    LaunchedEffect(project.id, fileIndex, lspKey, connectGen) {
        val url = lspKey.trim()
        if (url.isEmpty()) {
            lspState = LeanLspState("offline")
            lspClient = null
            return@LaunchedEffect
        }
        val client = LeanLspClient(url) { state ->
            mainHandler.post { lspState = state }
        }
        lspClient = client
        lspState = LeanLspState("connecting")
        try {
            val pos = LeanText.lspPosition(sourceField.text, sourceField.selection.start)
            client.start(docUri, sourceField.text, pos.first, pos.second)
            awaitCancellation()
        } finally {
            client.close()
            if (lspClient === client) lspClient = null
        }
    }
    LaunchedEffect(lspClient, lspState.status, sourceField.text, sourceField.selection.start) {
        val client = lspClient ?: return@LaunchedEffect
        if (lspState.status != "connected") return@LaunchedEffect
        delay(320)
        val pos = LeanText.lspPosition(sourceField.text, sourceField.selection.start)
        client.updateDocument(sourceField.text, pos.first, pos.second)
    }

    val hasErrors = lspState.diagnostics.any { it.severity == 1 }
    val hasWarnings = lspState.diagnostics.any { it.severity == 2 }
    val derivedStatus = LeanText.localStatus(sourceField.text, lspConnected, hasErrors, hasWarnings)
    LaunchedEffect(derivedStatus, lspState.goal) {
        val goal = lspState.goal
        if (project.status != derivedStatus.id || (goal.isNotBlank() && project.cachedGoal != goal)) {
            editor.updateLeanProjectMeta(project.id, status = derivedStatus.id, goal = goal.takeIf { it.isNotBlank() })
        }
    }

    fun insertAtCursor(symbol: String) {
        val v = sourceField
        val start = minOf(v.selection.start, v.selection.end).coerceIn(0, v.text.length)
        val end = maxOf(v.selection.start, v.selection.end).coerceIn(0, v.text.length)
        val text = v.text.replaceRange(start, end, symbol)
        sourceField = TextFieldValue(text, TextRange(start + symbol.length))
    }

    Column(modifier) {
        // Project and file switchers.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (p in editor.state.document.leanProjects.take(12)) {
                val selected = p.id == project.id
                LeanChip(
                    label = p.name,
                    selected = selected,
                    accent = palette,
                    onClick = {
                        if (!selected) {
                            flushSource()
                            editor.openLeanStudio(p.id)
                        }
                    },
                )
            }
            LeanChip(
                label = "＋",
                selected = false,
                accent = palette,
                onClick = {
                    flushSource()
                    val created = editor.newLeanProject()
                    if (created != null) editor.openLeanStudio(created.id)
                },
            )
            LeanChip(label = stringResource(R.string.lean_new_file), selected = false, accent = palette, onClick = {
                flushSource()
                editor.addLeanFile(project.id)
            })
        }

        // Server connection row.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(8.dp))
                    .background(palette.surface.toComposeColor())
                    .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    value = serverInput,
                    onValueChange = { serverInput = it.take(2048) },
                    singleLine = true,
                    textStyle = TextStyle(color = palette.text.toComposeColor(), fontSize = 11.sp, fontFamily = FontFamily.Monospace),
                    cursorBrush = SolidColor(palette.accent.toComposeColor()),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        if (serverInput.isEmpty()) Text(stringResource(R.string.lean_server_url), color = palette.textDim.toComposeColor(), fontSize = 11.sp, maxLines = 1)
                        inner()
                    },
                )
            }
            LeanChip(
                label = if (lspConnected || lspState.status == "connecting") stringResource(R.string.lean_disconnect) else stringResource(R.string.lean_connect),
                selected = lspConnected,
                accent = palette,
                onClick = {
                    if (lspConnected || lspState.status == "connecting") {
                        lspKey = ""
                        editor.updateLeanProjectMeta(project.id, serverUrl = "")
                        serverInput = ""
                        lspState = LeanLspState("offline")
                    } else {
                        val url = serverInput.trim()
                        if (url.isNotEmpty()) {
                            runCatching { LeanLspClient.parseEndpoint(url) }.onSuccess {
                                lspKey = url
                                editor.updateLeanProjectMeta(project.id, serverUrl = url)
                                connectGen++
                            }.onFailure { lspState = LeanLspState("error", message = it.message) }
                        }
                    }
                },
            )
            Text(
                when (lspState.status) {
                    "connected" -> stringResource(R.string.lean_connected)
                    "connecting" -> stringResource(R.string.lean_connecting)
                    "error" -> lspState.message ?: stringResource(R.string.lean_disconnected)
                    else -> stringResource(R.string.lean_disconnected)
                },
                color = if (lspState.status == "error") palette.danger.toComposeColor() else palette.textDim.toComposeColor(),
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 130.dp),
            )
        }

        // Action strip.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LeanActionChip(stringResource(R.string.lean_insert_markdown), palette) {
                flushSource()
                val markdown = LeanText.toMarkdown(project, file)
                editor.message = if (editor.placeLeanMarkdown(project.id, file.name, markdown)) context.getString(R.string.lean_inserted) else context.getString(R.string.lean_insert_failed)
            }
            LeanActionChip(stringResource(R.string.lean_insert_snapshot), palette) {
                flushSource()
                val snippet = sourceField.text.ifBlank { project.name }
                val ok = editor.placeLeanSnapshot(project.id, file.name, "${project.displayTitle()} · proof", snippet, "proof")
                editor.message = context.getString(if (ok) R.string.lean_inserted else R.string.lean_insert_failed)
            }
            LeanActionChip(stringResource(R.string.lean_update_blocks), palette) {
                flushSource()
                val n = editor.updateLeanCanvasBlocks(project.id)
                editor.message = context.getString(if (n > 0) R.string.lean_blocks_updated else R.string.lean_no_blocks)
            }
            LeanActionChip(stringResource(R.string.lean_share_project), palette) {
                flushSource()
                scope.launch {
                    val shared = withContext(Dispatchers.IO) { shareLeanProject(context, project) }
                    if (!shared) editor.message = context.getString(R.string.lean_share_failed)
                }
            }
        }

        // Adaptive split: side-by-side on wide windows, stacked on phones.
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            if (maxWidth >= 540.dp) {
                Row(Modifier.fillMaxSize()) {
                    LeanCodePane(project, file, sourceField, palette, Modifier.weight(1.06f).fillMaxHeight(), onFieldChange = { sourceField = it }, onSymbol = ::insertAtCursor)
                    Box(Modifier.width(1.dp).fillMaxHeight().background(palette.border.toComposeColor()))
                    LeanInfoviewPane(editor, project, file, lspState, derivedStatus, palette, Modifier.weight(0.94f).fillMaxHeight()) { goalText ->
                        val ok = editor.placeLeanSnapshot(project.id, file.name, "Goal · ${project.displayTitle()}", goalText, "goal")
                        editor.message = context.getString(if (ok) R.string.lean_inserted else R.string.lean_insert_failed)
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    LeanCodePane(project, file, sourceField, palette, Modifier.fillMaxWidth().weight(1.1f), onFieldChange = { sourceField = it }, onSymbol = ::insertAtCursor)
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))
                    LeanInfoviewPane(editor, project, file, lspState, derivedStatus, palette, Modifier.fillMaxWidth().weight(0.9f)) { goalText ->
                        val ok = editor.placeLeanSnapshot(project.id, file.name, "Goal · ${project.displayTitle()}", goalText, "goal")
                        editor.message = context.getString(if (ok) R.string.lean_inserted else R.string.lean_insert_failed)
                    }
                }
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
    Column(modifier.background(palette.surface.toComposeColor())) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("${file.name} · ${project.toolchain}", color = palette.textDim.toComposeColor(), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text("Ln ${LeanText.lspPosition(field.text, field.selection.start).first + 1}", color = palette.textDim.toComposeColor(), fontSize = 10.sp)
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (sym in LeanText.QUICK_SYMBOLS) {
                Box(
                    Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)).background(palette.surfaceHi.toComposeColor())
                        .clickable(role = Role.Button) { onSymbol(sym) },
                    contentAlignment = Alignment.Center,
                ) { Text(sym, color = palette.text.toComposeColor(), fontSize = 13.sp) }
            }
        }
        Box(
            Modifier.fillMaxWidth().weight(1f).padding(6.dp).clip(RoundedCornerShape(8.dp))
                .background(palette.paper.toComposeColor())
                .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(8.dp)),
        ) {
            BasicTextField(
                value = field,
                onValueChange = { next ->
                    val expanded = LeanText.expandUnicodeShortcut(next.text, next.selection.start)
                    val v = if (expanded != null) TextFieldValue(expanded.first, TextRange(expanded.second)) else next
                    onFieldChange(v)
                },
                textStyle = TextStyle(
                    color = palette.text.toComposeColor(),
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    fontFamily = FontFamily.Monospace,
                ),
                cursorBrush = SolidColor(palette.accent.toComposeColor()),
                visualTransformation = transformation,
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp),
            )
        }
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
) {
    val connected = lspState.status == "connected"
    val diagnostics = lspState.diagnostics
    val goal = lspState.goal.ifBlank { if (connected) "" else project.cachedGoal }
    Column(modifier.background(palette.surface.toComposeColor())) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Infoview", color = palette.text.toComposeColor(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(statusColor(status, palette).toComposeColor()))
            Text(status.label, color = statusColor(status, palette).toComposeColor(), fontSize = 10.sp)
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (goal.isNotBlank()) {
                Text(stringResource(R.string.lean_goals), color = palette.accent.toComposeColor(), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(palette.paper.toComposeColor())
                        .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(8.dp)).padding(8.dp),
                ) {
                    Text(goal, color = palette.text.toComposeColor(), fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, lineHeight = 16.sp)
                }
                LeanActionChip(stringResource(R.string.lean_insert_snapshot), palette) { onSnapshotGoal(goal) }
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
                Text(stringResource(R.string.lean_diagnostics), color = palette.accent.toComposeColor(), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                for (d in diagnostics.take(24)) {
                    DiagnosticCard(d, palette)
                }
            } else if (connected) {
                Text("No diagnostics", color = palette.textDim.toComposeColor(), fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun DiagnosticCard(d: LeanDiagnostic, palette: Palette) {
    val color = when (d.severity) {
        1 -> palette.danger
        2 -> com.xnotes.core.model.Rgba(245, 158, 11, 255)
        else -> palette.accent
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).background(palette.paper.toComposeColor())
            .border(1.dp, color.toComposeColor().copy(alpha = 0.45f), RoundedCornerShape(7.dp)).padding(7.dp),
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

private fun statusColor(status: LeanStatus, palette: Palette): com.xnotes.core.model.Rgba = when (status) {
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
