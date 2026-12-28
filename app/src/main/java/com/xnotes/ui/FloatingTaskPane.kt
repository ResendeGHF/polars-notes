package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.tasks.TaskMarkdown
import com.xnotes.core.tasks.TaskPriority
import com.xnotes.core.tasks.TaskRecord
import com.xnotes.core.tasks.TaskScope
import com.xnotes.settings.Preferences
import com.xnotes.tasks.TaskStore
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/**
 * The Current Context TODOs pane floating over the note, matching the LLM chat and transcript
 * panes: drag the header to move it, drag the edges or corners to resize. Its geometry is stored
 * as fractions of the editor pane so it survives rotation and screen size changes.
 */
@Composable
internal fun FloatingTaskPane(
    editor: Editor,
    modifier: Modifier = Modifier,
    panelModifier: Modifier = Modifier,
    onClose: () -> Unit = { editor.tray.taskContextOpen = false },
    onOpenNote: (String) -> Unit,
    onOpenDashboard: () -> Unit,
) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val prefs = remember(editor.prefsVersion) { editor.preferences }
    var widthFraction by remember(editor) {
        mutableStateOf(prefs.taskPaneWidthFraction.coerceIn(Preferences.TASK_PANE_WIDTH_MIN, Preferences.TASK_PANE_WIDTH_MAX))
    }
    var heightFraction by remember(editor) {
        mutableStateOf(prefs.taskPaneHeightFraction.coerceIn(Preferences.TASK_PANE_HEIGHT_MIN, Preferences.TASK_PANE_HEIGHT_MAX))
    }
    var xFraction by remember(editor) { mutableStateOf(prefs.taskPaneXFraction.coerceIn(0f, 1f)) }
    var yFraction by remember(editor) { mutableStateOf(prefs.taskPaneYFraction.coerceIn(0f, 1f)) }

    BoxWithConstraints(
        modifier.fillMaxSize().padding(LocalToolbarCover.current),
    ) {
        val margin = 8.dp
        val availableWidth = (maxWidth - margin * 2).coerceAtLeast(0.dp)
        val availableHeight = (maxHeight - margin * 2).coerceAtLeast(0.dp)
        val minWidth = maxOf(280.dp, availableWidth * Preferences.TASK_PANE_WIDTH_MIN).coerceAtMost(availableWidth)
        val minHeight = maxOf(260.dp, availableHeight * Preferences.TASK_PANE_HEIGHT_MIN).coerceAtMost(availableHeight)
        val width = (availableWidth * widthFraction).coerceIn(minWidth, availableWidth)
        val height = (availableHeight * heightFraction).coerceIn(minHeight, availableHeight)
        val travelX = (availableWidth - width).coerceAtLeast(0.dp)
        val travelY = (availableHeight - height).coerceAtLeast(0.dp)
        val left = margin + travelX * xFraction
        val top = margin + travelY * yFraction

        val availWPx = with(density) { availableWidth.toPx() }.coerceAtLeast(1f)
        val availHPx = with(density) { availableHeight.toPx() }.coerceAtLeast(1f)
        val marginPx = with(density) { margin.toPx() }
        val minWPx = with(density) { minWidth.toPx() }
        val minHPx = with(density) { minHeight.toPx() }
        val widthPx = with(density) { width.toPx() }
        val heightPx = with(density) { height.toPx() }
        val widthNow by rememberUpdatedState(widthPx)
        val heightNow by rememberUpdatedState(heightPx)

        fun persistGeometry() {
            editor.applyHomePreferences(
                editor.preferences.copy(
                    taskPaneWidthFraction = widthFraction,
                    taskPaneHeightFraction = heightFraction,
                    taskPaneXFraction = xFraction,
                    taskPaneYFraction = yFraction,
                ),
            )
        }

        fun updateGeometry(newWidthPx: Float, newHeightPx: Float, newLeftPx: Float, newTopPx: Float) {
            val w = newWidthPx.coerceIn(minWPx, availWPx)
            val h = newHeightPx.coerceIn(minHPx, availHPx)
            val maxLeft = (availWPx - w).coerceAtLeast(0f)
            val maxTop = (availHPx - h).coerceAtLeast(0f)
            val leftOffset = (newLeftPx - marginPx).coerceIn(0f, maxLeft)
            val topOffset = (newTopPx - marginPx).coerceIn(0f, maxTop)
            widthFraction = (w / availWPx).coerceIn(Preferences.TASK_PANE_WIDTH_MIN, Preferences.TASK_PANE_WIDTH_MAX)
            heightFraction = (h / availHPx).coerceIn(Preferences.TASK_PANE_HEIGHT_MIN, Preferences.TASK_PANE_HEIGHT_MAX)
            xFraction = if (maxLeft > 0.5f) (leftOffset / maxLeft).coerceIn(0f, 1f) else 0f
            yFraction = if (maxTop > 0.5f) (topOffset / maxTop).coerceIn(0f, 1f) else 0f
        }

        val moveModifier = Modifier.pointerInput(availWPx, availHPx) {
            var startX = 0f
            var startY = 0f
            detectDragGestures(
                onDragStart = { startX = xFraction; startY = yFraction },
                onDrag = { change, drag ->
                    change.consume()
                    val travelXPx = (availWPx - widthNow).coerceAtLeast(0f)
                    val travelYPx = (availHPx - heightNow).coerceAtLeast(0f)
                    if (travelXPx > 0.5f) startX = (startX + drag.x / travelXPx).coerceIn(0f, 1f)
                    if (travelYPx > 0.5f) startY = (startY + drag.y / travelYPx).coerceIn(0f, 1f)
                    xFraction = startX
                    yFraction = startY
                },
                onDragEnd = { persistGeometry() },
                onDragCancel = { persistGeometry() },
            )
        }

        fun resizeModifier(handleLeft: Boolean, handleRight: Boolean, handleBottom: Boolean): Modifier =
            Modifier.pointerInput(availWPx, availHPx, minWPx, minHPx, handleLeft, handleRight, handleBottom) {
                var startW = 0f
                var startH = 0f
                var startLeft = 0f
                var startTop = 0f
                var startRight = 0f
                var totalX = 0f
                var totalY = 0f
                detectDragGestures(
                    onDragStart = {
                        startW = widthNow
                        startH = heightNow
                        startLeft = marginPx + (availWPx - startW) * xFraction
                        startTop = marginPx + (availHPx - startH) * yFraction
                        startRight = startLeft + startW
                        totalX = 0f
                        totalY = 0f
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        totalX += drag.x
                        totalY += drag.y
                        var newW = startW
                        var newLeft = startLeft
                        if (handleLeft) {
                            val maxW = (startRight - marginPx).coerceAtLeast(minWPx)
                            newW = (startW - totalX).coerceIn(minWPx, maxW)
                            newLeft = startRight - newW
                        }
                        if (handleRight) {
                            val rightBound = marginPx + availWPx
                            val proposed = startW + totalX
                            if (totalX > 0f && startRight >= rightBound - 0.5f) {
                                newW = proposed.coerceIn(minWPx, availWPx)
                                newLeft = startRight - newW
                            } else {
                                val maxW = (rightBound - startLeft).coerceAtLeast(minWPx)
                                newW = proposed.coerceIn(minWPx, maxW)
                                newLeft = startLeft
                            }
                        }
                        var newH = startH
                        if (handleBottom) {
                            val maxH = (availHPx - (startTop - marginPx)).coerceAtLeast(minHPx)
                            newH = (startH + totalY).coerceIn(minHPx, maxH)
                        }
                        updateGeometry(newW, newH, newLeft, startTop)
                    },
                    onDragEnd = { persistGeometry() },
                    onDragCancel = { persistGeometry() },
                )
            }

        val resizeColor = palette.textDim.toComposeColor()
        val footerHeight = 26.dp
        val cornerSize = 26.dp
        val resizeLabel = stringResource(R.string.task_pane_resize)
        Box(
            Modifier
                .offset(x = left, y = top)
                .size(width = width, height = height)
                .floatingBar()
                .then(panelModifier),
        ) {
            CurrentContextTodosPanel(
                editor = editor,
                modifier = Modifier.fillMaxSize().padding(bottom = footerHeight),
                headerDragModifier = moveModifier,
                onClose = onClose,
                onOpenNote = onOpenNote,
                onOpenDashboard = onOpenDashboard,
            )
            Box(Modifier.fillMaxSize().padding(top = 56.dp, bottom = footerHeight)) {
                Box(
                    Modifier.align(Alignment.CenterStart).fillMaxHeight().width(16.dp)
                        .semantics { contentDescription = resizeLabel }
                        .then(resizeModifier(true, false, false)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.width(4.dp).height(36.dp).clip(RoundedCornerShape(2.dp)).background(resizeColor.copy(alpha = 0.42f)))
                }
                Box(
                    Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(16.dp)
                        .semantics { contentDescription = resizeLabel }
                        .then(resizeModifier(false, true, false)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.width(4.dp).height(36.dp).clip(RoundedCornerShape(2.dp)).background(resizeColor.copy(alpha = 0.42f)))
                }
            }
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(footerHeight)
                    .semantics { contentDescription = resizeLabel }
                    .then(resizeModifier(false, false, true)),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.width(42.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(resizeColor.copy(alpha = 0.38f)))
            }
            Box(
                Modifier.align(Alignment.BottomStart).size(cornerSize)
                    .semantics { contentDescription = resizeLabel }
                    .then(resizeModifier(true, false, true)),
                contentAlignment = Alignment.Center,
            ) {
                ResizeCornerGrip(Modifier.size(18.dp), resizeColor.copy(alpha = 0.62f), mirrored = true)
            }
            Box(
                Modifier.align(Alignment.BottomEnd).size(cornerSize)
                    .semantics { contentDescription = resizeLabel }
                    .then(resizeModifier(false, true, true)),
                contentAlignment = Alignment.Center,
            ) {
                ResizeCornerGrip(Modifier.size(18.dp), resizeColor.copy(alpha = 0.62f))
            }
        }
    }
}

private fun floatingTaskId(): String = "task_" + UUID.randomUUID().toString()

/** Content of the floating Current Context TODOs pane. */
@Composable
internal fun CurrentContextTodosPanel(
    editor: Editor,
    modifier: Modifier = Modifier,
    headerDragModifier: Modifier = Modifier,
    onClose: () -> Unit,
    onOpenNote: (String) -> Unit,
    onOpenDashboard: () -> Unit,
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val allTasks by TaskStore.tasks.collectAsState()
    val visible = remember(allTasks, editor) { TaskStore.visibleTasks(allTasks) }
    val currentNoteId = editor.currentFileId
    val currentNoteTitle = editor.openDocumentTitle
    val zone = ZoneId.systemDefault()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000L)
            now = System.currentTimeMillis()
        }
    }
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val noteTasks = remember(visible, currentNoteId) {
        if (currentNoteId == null) emptyList() else visible.filter { it.noteId == currentNoteId }.sortedWith(
            compareBy<TaskRecord> { it.completed }.thenBy { it.dueAt ?: Long.MAX_VALUE }.thenBy { it.priority.rank },
        )
    }
    val todayTasks = remember(visible, today, currentNoteId) {
        visible.filter { t ->
            if (t.completed) return@filter false
            if (t.noteId != null && currentNoteId != null && t.noteId == currentNoteId) return@filter false
            val due = t.dueAt ?: return@filter false
            val date = Instant.ofEpochMilli(due).atZone(zone).toLocalDate()
            !date.isAfter(today) && (t.noteId == null || t.scope == TaskScope.GLOBAL || t.noteId != currentNoteId)
        }.sortedWith(compareBy<TaskRecord> { it.dueAt ?: Long.MAX_VALUE }.thenBy { it.priority.rank })
    }
    var noteQuick by remember { mutableStateOf("") }
    var todoQuick by remember { mutableStateOf("") }
    var editingTask by remember { mutableStateOf<TaskRecord?>(null) }
    var deleteConfirm by remember { mutableStateOf<TaskRecord?>(null) }

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp).then(headerDragModifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(XnotesIcons.checkboxItem, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.task_current_context),
                    color = palette.text.toComposeColor(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (currentNoteTitle.isNotBlank()) {
                    Text(
                        currentNoteTitle,
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onOpenDashboard, modifier = Modifier.size(34.dp)) {
                Icon(XnotesIcons.timeline, stringResource(R.string.task_context_open_dashboard), tint = palette.accent.toComposeColor(), modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                Icon(XnotesIcons.close, stringResource(R.string.task_cancel), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(18.dp))
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (currentNoteId != null) {
                Text(
                    stringResource(R.string.task_current_note),
                    color = palette.accent.toComposeColor(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = noteQuick,
                        onValueChange = { noteQuick = it },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(stringResource(R.string.task_note_todo_hint), fontSize = 12.sp) },
                    )
                    DictationMicButton(onText = { t -> noteQuick = (noteQuick + " " + t).trim() })
                    AccentButton(stringResource(R.string.task_add_todo), enabled = noteQuick.isNotBlank()) {
                        val clean = noteQuick.trim()
                        val m = System.currentTimeMillis()
                        val task = TaskRecord(
                            id = floatingTaskId(), title = clean.take(TaskRecord.MAX_TITLE), scope = TaskScope.FILE,
                            noteId = currentNoteId, noteTitle = currentNoteTitle,
                            createdAt = m, updatedAt = m,
                        ).normalized()
                        noteQuick = ""
                        scope.launch { TaskStore.upsert(task, mirrorNote = true, touch = true) }
                    }
                }
                if (noteTasks.isEmpty()) {
                    Text(stringResource(R.string.task_empty), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                } else {
                    noteTasks.forEach { t ->
                        ContextTaskRow(
                            task = t,
                            now = now,
                            onToggle = { done -> scope.launch { TaskStore.toggleCompleted(t.id, done) } },
                            onOpenNote = t.noteId?.let { id -> { onClose(); (editor.uriForFileId(id) ?: id.takeIf { it.contains("://") })?.let(onOpenNote) } },
                            onEdit = { editingTask = t },
                            onDelete = { deleteConfirm = t },
                        )
                    }
                }
            } else {
                Text(stringResource(R.string.task_no_due), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
            }

            // A compact to-do list: several checklist lines added to the current note in one go.
            if (currentNoteId != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(R.string.task_new_todo_list),
                    color = palette.accent.toComposeColor(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = todoQuick,
                        onValueChange = { todoQuick = it },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(stringResource(R.string.task_checklist_item_hint), fontSize = 12.sp) },
                    )
                    OutlineButton(stringResource(R.string.task_checklist_add_item), enabled = todoQuick.isNotBlank()) {
                        val clean = todoQuick.trim()
                        val m = System.currentTimeMillis()
                        val existing = noteTasks.firstOrNull { it.scope == TaskScope.FILE && it.title == context.getString(R.string.task_todo_list_default_title) && !it.completed }
                        val title = existing?.title ?: context.getString(R.string.task_todo_list_default_title)
                        val task = (existing ?: TaskRecord(
                            id = floatingTaskId(), title = title, scope = TaskScope.FILE,
                            noteId = currentNoteId, noteTitle = currentNoteTitle,
                            createdAt = m, updatedAt = m,
                        ).normalized()).copy(bodyMarkdown = TaskMarkdown.appendChecklistItem(existing?.bodyMarkdown.orEmpty(), clean))
                        todoQuick = ""
                        scope.launch { TaskStore.upsert(task, mirrorNote = true, touch = true) }
                    }
                }
            }

            Spacer(Modifier.height(2.dp))
            Text(stringResource(R.string.task_dashboard_section), color = palette.accent.toComposeColor(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            if (todayTasks.isEmpty()) {
                Text(stringResource(R.string.task_context_empty), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
            } else {
                todayTasks.forEach { t ->
                    ContextTaskRow(
                        task = t,
                        now = now,
                        onToggle = { done -> scope.launch { TaskStore.toggleCompleted(t.id, done) } },
                        onOpenNote = t.noteId?.let { id -> { onClose(); (editor.uriForFileId(id) ?: id.takeIf { it.contains("://") })?.let(onOpenNote) } },
                        onEdit = { editingTask = t },
                        onDelete = { deleteConfirm = t },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.End) {
            AccentButton(stringResource(R.string.task_context_open_dashboard)) { onOpenDashboard() }
        }
    }
    editingTask?.let { task ->
        TaskQuickEditDialog(
            task = task,
            onDismiss = { editingTask = null },
            onSave = { updated ->
                editingTask = null
                scope.launch { TaskStore.upsert(updated, mirrorNote = true, touch = true) }
            },
        )
    }
    deleteConfirm?.let { task ->
        AlertDialog(
            onDismissRequest = { deleteConfirm = null },
            title = { Text(stringResource(R.string.task_delete)) },
            text = { Text(stringResource(R.string.task_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteConfirm = null
                    scope.launch { TaskStore.delete(task.id) }
                }) { Text(stringResource(R.string.task_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleteConfirm = null }) { Text(stringResource(R.string.task_cancel)) } },
        )
    }
}
