package com.xnotes.ui

import android.content.Intent
import android.graphics.Paint
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.xnotes.R
import com.xnotes.core.tasks.TaskColors
import com.xnotes.core.tasks.TaskMarkdown
import com.xnotes.core.tasks.TaskPriority
import com.xnotes.core.tasks.TaskRecord
import com.xnotes.core.tasks.TaskScope
import com.xnotes.tasks.TaskStore
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

private enum class TaskFilter { ALL, CALENDAR, LOCAL, PRIORITY }
private enum class TaskViewMode { CALENDAR, AGENDA, WEEK, GRAPH }

private fun viewModeCount(): Int = TaskViewMode.values().size

private val DUE_FMT = DateTimeFormatter.ofPattern("MMM d, HH:mm")
private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")
private val DATE_FMT = DateTimeFormatter.ofPattern("MMM d")
private val FULL_DATE_FMT = DateTimeFormatter.ofPattern("EEEE, MMM d")

internal fun newTaskId(): String = "task_" + UUID.randomUUID().toString()

internal fun priorityLabel(p: TaskPriority): Int = when (p) {
    TaskPriority.URGENT -> R.string.task_priority_urgent
    TaskPriority.HIGH -> R.string.task_priority_high
    TaskPriority.MEDIUM -> R.string.task_priority_medium
    TaskPriority.LOW -> R.string.task_priority_low
}

internal fun parseDue(dateRaw: String, timeRaw: String): Result<Long?> {
    val d = dateRaw.trim()
    if (d.isEmpty()) return Result.success(null)
    return runCatching {
        val date = LocalDate.parse(d)
        val time = timeRaw.trim().let { t ->
            if (t.isEmpty()) LocalTime.of(9, 0)
            else if (t.contains(':')) LocalTime.parse(t.padStart(5, '0'))
            else LocalTime.of(t.toIntOrNull() ?: 9, 0)
        }
        LocalDateTime.of(date, time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
}

internal fun formatDue(ms: Long?, now: Long = System.currentTimeMillis()): String {
    if (ms == null) return ""
    val zone = ZoneId.systemDefault()
    val dt = Instant.ofEpochMilli(ms).atZone(zone)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when (dt.toLocalDate()) {
        today -> dt.format(TIME_FMT)
        today.minusDays(1) -> dt.format(TIME_FMT)
        today.plusDays(1) -> dt.format(TIME_FMT)
        else -> dt.format(DUE_FMT)
    }
}

private fun extractUrls(task: TaskRecord): List<String> {
    val text = buildString {
        append(task.title).append(' ').append(task.bodyMarkdown)
        task.externalUrl?.let { append(' ').append(it) }
    }
    return Regex("""https?://[^\s)\]]+""").findAll(text).map { it.value.trimEnd('.', ',', ';') }.distinct().take(6).toList()
}

private fun extractWikiLinks(task: TaskRecord): List<String> =
    Regex("""\[\[([^\]]+)]]""").findAll(task.bodyMarkdown).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.distinct().toList()

@Composable
internal fun AccentButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier.clip(shape)
            .background((if (enabled) palette.accent else palette.border).toComposeColor())
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = (if (enabled) palette.onAccent else palette.textDim).toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun OutlineButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier.clip(shape)
            .border(1.dp, palette.border.toComposeColor(), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = (if (enabled) palette.text else palette.textDim).toComposeColor(), fontSize = 12.5.sp)
    }
}

@Composable
internal fun TaskDashboardPane(
    editor: Editor,
    sidebarOpen: Boolean,
    onShowSidebar: () -> Unit,
    onOpenNote: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allTasks by TaskStore.tasks.collectAsState()
    val gsState by com.xnotes.tasks.GoogleCalendarSync.state.collectAsState()
    val prefs = remember(editor.prefsVersion) { editor.preferences }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            now = System.currentTimeMillis()
        }
    }
    var viewMode by remember { mutableStateOf(TaskViewMode.CALENDAR) }
    var filter by remember { mutableStateOf(TaskFilter.ALL) }
    var showCompleted by remember { mutableStateOf(false) }
    var weekAnchor by remember { mutableStateOf(LocalDate.now()) }
    var monthAnchor by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var composerOpen by remember { mutableStateOf(false) }
    var composerTodoList by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var notePickerOpen by remember { mutableStateOf(false) }

    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var syncCalendar by remember { mutableStateOf(false) }
    var dueDate by remember { mutableStateOf("") }
    var dueTime by remember { mutableStateOf("") }
    var duration by remember { mutableStateOf("60") }
    var priority by remember { mutableStateOf(TaskPriority.MEDIUM) }
    var tagsText by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(TaskColors.DEFAULT) }
    var linkNoteId by remember { mutableStateOf<String?>(null) }
    var linkNoteTitle by remember { mutableStateOf<String?>(null) }
    var checklistDraft by remember { mutableStateOf("") }
    var composerError by remember { mutableStateOf<String?>(null) }
    var quickTitle by remember { mutableStateOf("") }

    val visibleTasks = remember(allTasks, editor) { TaskStore.visibleTasks(allTasks) }
    val zone = ZoneId.systemDefault()
    val today = remember(now) { Instant.ofEpochMilli(now).atZone(zone).toLocalDate() }

    fun resetComposerFields() {
        editingId = null
        title = ""
        body = ""
        syncCalendar = false
        dueDate = ""
        dueTime = ""
        duration = "60"
        priority = TaskPriority.MEDIUM
        tagsText = ""
        color = TaskColors.DEFAULT
        linkNoteId = null
        linkNoteTitle = null
        checklistDraft = ""
        composerError = null
        composerTodoList = false
    }

    fun loadTask(t: TaskRecord) {
        resetComposerFields()
        editingId = t.id
        title = t.title
        body = t.bodyMarkdown
        syncCalendar = t.calendarSynced
        val dt = t.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
        dueDate = dt?.toLocalDate()?.toString().orEmpty()
        dueTime = dt?.toLocalTime()?.format(TIME_FMT).orEmpty()
        duration = t.durationMin.coerceAtLeast(5).toString()
        priority = t.priority
        tagsText = t.tags.joinToString(", ")
        color = t.colorArgb
        linkNoteId = t.noteId
        linkNoteTitle = t.noteTitle
        composerError = null
        composerOpen = true
    }

    fun beginNew(todoList: Boolean = false, date: LocalDate? = null) {
        resetComposerFields()
        composerTodoList = todoList
        if (todoList) title = context.getString(R.string.task_todo_list_default_title)
        if (date != null) {
            dueDate = date.toString()
            dueTime = "09:00"
        }
        composerOpen = true
    }

    fun clearComposer() {
        resetComposerFields()
        composerOpen = false
    }

    fun saveComposer() {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            composerError = context.getString(R.string.task_title_hint)
            return
        }
        val due = parseDue(dueDate, dueTime)
        if (due.isFailure) {
            composerError = context.getString(R.string.task_parse_failed)
            return
        }
        val dur = duration.trim().toIntOrNull()?.coerceIn(5, 1440) ?: 60
        val tags = tagsText.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val existing = editingId?.let { id -> allTasks.firstOrNull { it.id == id } }
        val nowMs = System.currentTimeMillis()
        val linkedId = if (syncCalendar) null else linkNoteId
        val linkedTitle = if (linkedId != null) (editor.displayNameForFileId(linkedId)?.substringBeforeLast('.')?.ifBlank { null } ?: linkNoteTitle ?: titleForNote(linkedId)) else null
        scope.launch {
            if (syncCalendar) {
                // Each actionable checkbox becomes its own calendar event (each synced task -> one event).
                val items = TaskMarkdown.uncheckedItems(body)
                if (items.isNotEmpty() && existing != null) {
                    for ((idx, item) in items.withIndex()) {
                        val t = TaskRecord(
                            id = newTaskId(),
                            title = item.take(TaskRecord.MAX_TITLE),
                            bodyMarkdown = "",
                            scope = TaskScope.GLOBAL,
                            dueAt = (due.getOrNull() ?: nowMs) + idx * dur * 60_000L,
                            durationMin = dur,
                            priority = priority,
                            tags = tags,
                            colorArgb = color,
                            calendarSynced = true,
                            localDirty = true,
                            createdAt = nowMs + idx,
                            updatedAt = nowMs + idx,
                        ).normalized()
                        TaskStore.upsert(t, mirrorNote = true, touch = true)
                    }
                    // The original rich task is replaced by the compatible per-item events.
                    TaskStore.delete(existing.id)
                } else {
                    val base = existing ?: TaskRecord(id = newTaskId(), title = "", createdAt = nowMs)
                    val rec = base.copy(
                        title = cleanTitle,
                        bodyMarkdown = "",
                        scope = TaskScope.GLOBAL,
                        noteId = null,
                        noteTitle = null,
                        externalUrl = null,
                        dueAt = due.getOrNull() ?: nowMs,
                        durationMin = dur,
                        priority = priority,
                        tags = tags,
                        colorArgb = color,
                        calendarSynced = true,
                        updatedAt = nowMs,
                    ).normalized()
                    TaskStore.upsert(rec, mirrorNote = true, touch = true)
                }
            } else {
                val base = existing ?: TaskRecord(id = newTaskId(), title = "", createdAt = nowMs)
                val rec = base.copy(
                    title = cleanTitle,
                    bodyMarkdown = body,
                    scope = if (linkedId != null) TaskScope.FILE else TaskScope.GLOBAL,
                    noteId = linkedId,
                    noteTitle = linkedTitle,
                    dueAt = due.getOrNull(),
                    durationMin = dur,
                    priority = priority,
                    tags = tags,
                    colorArgb = color,
                    calendarSynced = false,
                    updatedAt = nowMs,
                ).normalized()
                TaskStore.upsert(rec, mirrorNote = true, touch = true)
            }
            withContext(Dispatchers.Main) { clearComposer() }
        }
    }

    fun quickAdd(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val nowMs = System.currentTimeMillis()
        val current = editor.currentFileId
        val currentVault = current != null && runCatching {
            com.xnotes.tasks.TaskStore.isVaultNote(current) ||
                com.xnotes.tasks.TaskStore.mirror?.isLocked(current) == true
        }.getOrDefault(true)
        val allowCalendar = syncCalendar && !currentVault
        val task = TaskRecord(
            id = newTaskId(),
            title = clean.take(TaskRecord.MAX_TITLE),
            scope = if (current != null) TaskScope.FILE else TaskScope.GLOBAL,
            noteId = current,
            noteTitle = current?.let { editor.openDocumentTitle },
            dueAt = if (syncCalendar) {
                runCatching { LocalDateTime.of(today, LocalTime.of(9, 0)).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
            } else null,
            durationMin = 60,
            priority = TaskPriority.MEDIUM,
            colorArgb = TaskColors.DEFAULT,
            calendarSynced = allowCalendar,
            localDirty = allowCalendar,
            createdAt = nowMs,
            updatedAt = nowMs,
        ).normalized()
        scope.launch { TaskStore.upsert(task, mirrorNote = true, touch = true) }
        quickTitle = ""
    }

    val filtered = remember(visibleTasks, filter, showCompleted, editor) {
        var list = visibleTasks
        if (!showCompleted) list = list.filter { !it.completed }
        list = when (filter) {
            TaskFilter.ALL -> list
            TaskFilter.CALENDAR -> list.filter { it.calendarSynced }
            TaskFilter.LOCAL -> list.filter { !it.calendarSynced }
            TaskFilter.PRIORITY -> list.sortedWith(compareBy<TaskRecord> { it.priority.rank }.thenBy { it.dueAt ?: Long.MAX_VALUE })
        }
        if (filter != TaskFilter.PRIORITY) {
            list = list.sortedWith(compareBy<TaskRecord> { it.completed }.thenBy { it.dueAt ?: Long.MAX_VALUE }.thenBy { it.priority.rank })
        }
        list
    }
    val dayTasks = remember(filtered, selectedDate, zone) {
        filtered.filter { t ->
            t.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() == selectedDate } == true
        }.sortedWith(compareBy<TaskRecord> { it.completed }.thenBy { it.dueAt ?: Long.MAX_VALUE }.thenBy { it.priority.rank })
    }
    val dayLabel = remember(selectedDate) {
        DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault()).format(selectedDate)
    }
    val unscheduled = remember(filtered) {
        filtered.filter { it.dueAt == null }.sortedWith(
            compareBy<TaskRecord> { it.completed }.thenBy { it.priority.rank }.thenBy { it.createdAt },
        )
    }
    fun openNoteByFileId(fileId: String) {
        val uri = editor.uriForFileId(fileId) ?: fileId.takeIf { it.contains("://") } ?: return
        onOpenNote(uri)
    }

    val headerDate = when (viewMode) {
        TaskViewMode.WEEK -> weekAnchor
        TaskViewMode.AGENDA, TaskViewMode.GRAPH -> today
        else -> selectedDate
    }
    val headerSubtitle = remember(headerDate) {
        DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault()).format(headerDate).replaceFirstChar { it.uppercase() }
    }

    Column(Modifier.fillMaxSize().background(palette.desk.toComposeColor())) {
        Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!sidebarOpen) {
                RoundButton(XnotesIcons.menu, stringResource(R.string.show_sidebar), 40.dp, onClick = onShowSidebar)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.task_dashboard_title),
                    color = palette.text.toComposeColor(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    headerSubtitle,
                    color = palette.textDim.toComposeColor(),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (gsState.connected && prefs.taskCalendarSync) {
                RoundButton(XnotesIcons.sync, stringResource(R.string.task_google_sync_now), 40.dp, enabled = !gsState.busy) {
                    scope.launch { withContext(Dispatchers.IO) { com.xnotes.tasks.GoogleCalendarSync.syncNow() } }
                }
            }
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "actions") {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CalendarPrimaryAction(
                        label = stringResource(R.string.task_new_task),
                        icon = XnotesIcons.plus,
                        primary = true,
                        modifier = Modifier.weight(1f),
                    ) { beginNew(false) }
                    CalendarPrimaryAction(
                        label = stringResource(R.string.task_new_todo_list),
                        icon = XnotesIcons.checkboxItem,
                        primary = false,
                        modifier = Modifier.weight(1f),
                    ) { beginNew(true) }
                }
            }

            item(key = "summary") {
                TaskSummaryStrip(visibleTasks, now, today, zone)
            }

            item(key = "quickadd") {
                QuickAddCard(
                    quickTitle = quickTitle,
                    onQuickTitle = { quickTitle = it },
                    syncCalendar = syncCalendar,
                    onSyncCalendar = { syncCalendar = it },
                    onAdd = { quickAdd(quickTitle) },
                    onDictate = { t -> quickTitle = (quickTitle + " " + t).trim() },
                )
            }

            item(key = "controls") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val viewLabels = listOf(
                        stringResource(R.string.task_view_calendar),
                        stringResource(R.string.task_view_agenda),
                        stringResource(R.string.task_view_week),
                        stringResource(R.string.task_view_graph),
                    )
                    PanelSegmented(
                        count = viewModeCount(),
                        selected = viewMode.ordinal,
                        onSelect = { i -> viewMode = TaskViewMode.values()[i] },
                        height = 38.dp,
                    ) { i, on ->
                        Text(
                            viewLabels[i],
                            color = (if (on) palette.selectionForeground else palette.textDim).toComposeColor(),
                            fontSize = 11.5.sp,
                            fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PanelChip(stringResource(R.string.task_filter_all), selected = filter == TaskFilter.ALL) { filter = TaskFilter.ALL }
                        PanelChip(stringResource(R.string.task_filter_calendar), selected = filter == TaskFilter.CALENDAR) { filter = TaskFilter.CALENDAR }
                        PanelChip(stringResource(R.string.task_filter_local), selected = filter == TaskFilter.LOCAL) { filter = TaskFilter.LOCAL }
                        PanelChip(stringResource(R.string.task_filter_priority), selected = filter == TaskFilter.PRIORITY) { filter = TaskFilter.PRIORITY }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PanelChip(
                            stringResource(R.string.task_show_completed),
                            selected = showCompleted,
                            icon = if (showCompleted) XnotesIcons.check else XnotesIcons.checkboxItem,
                        ) { showCompleted = !showCompleted }
                        Spacer(Modifier.weight(1f))
                        val status = if (gsState.connected && prefs.taskCalendarSync) stringResource(R.string.task_google_connected)
                        else if (allTasks.size > visibleTasks.size) stringResource(R.string.task_locked_hidden) else ""
                        if (status.isNotEmpty()) {
                            Text(
                                status,
                                color = palette.textDim.toComposeColor(),
                                fontSize = 10.5.sp,
                                maxLines = 2,
                                textAlign = TextAlign.End,
                                modifier = Modifier.widthIn(max = 150.dp),
                            )
                        }
                    }
                }
            }

            when (viewMode) {
                TaskViewMode.CALENDAR -> {
                    item(key = "month") {
                        MonthCalendar(
                            tasks = filtered,
                            monthAnchor = monthAnchor,
                            selectedDate = selectedDate,
                            now = now,
                            zone = zone,
                            onSelectDate = { selectedDate = it },
                            onPrevMonth = {
                                monthAnchor = monthAnchor.minusMonths(1)
                                selectedDate = monthAnchor.withDayOfMonth(1)
                            },
                            onNextMonth = {
                                monthAnchor = monthAnchor.plusMonths(1)
                                selectedDate = monthAnchor.withDayOfMonth(1)
                            },
                            onToday = {
                                val d = LocalDate.now()
                                monthAnchor = d.withDayOfMonth(1)
                                selectedDate = d
                            },
                            onQuickAddAt = { date -> beginNew(false, date) },
                            onEdit = { loadTask(it) },
                            onToggle = { task, done -> scope.launch { TaskStore.toggleCompleted(task.id, done) } },
                            onOpenNote = { id -> openNoteByFileId(id) },
                        )
                    }
                    item(key = "dayHeader") {
                        DayHeaderCard(
                            selectedDate = selectedDate,
                            dayLabel = dayLabel,
                            dayTasks = dayTasks,
                            onAdd = { beginNew(false, selectedDate) },
                        )
                    }
                    if (dayTasks.isEmpty()) {
                        item(key = "dayEmpty") {
                            CalendarEmptyDay()
                        }
                    } else {
                        items(dayTasks, key = { it.id }) { task ->
                            TaskCard(
                                task = task,
                                now = now,
                                onToggle = { done -> scope.launch { TaskStore.toggleCompleted(task.id, done) } },
                                onEdit = { loadTask(task) },
                                onDelete = { scope.launch { TaskStore.delete(task.id) } },
                                onOpenNote = { task.noteId?.let(::openNoteByFileId) },
                                onOpenBody = { newBody -> scope.launch { TaskStore.upsert(task.copy(bodyMarkdown = newBody)) } },
                                onOpenUrl = { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
                            )
                        }
                    }
                    if (unscheduled.isNotEmpty()) {
                        item(key = "unscheduledHeader") {
                            SectionHeading(
                                icon = XnotesIcons.clock,
                                title = stringResource(R.string.task_no_due),
                                count = unscheduled.size,
                            )
                        }
                        items(unscheduled, key = { "undated_${it.id}" }) { task ->
                            TaskCard(
                                task = task,
                                now = now,
                                onToggle = { done -> scope.launch { TaskStore.toggleCompleted(task.id, done) } },
                                onEdit = { loadTask(task) },
                                onDelete = { scope.launch { TaskStore.delete(task.id) } },
                                onOpenNote = { task.noteId?.let(::openNoteByFileId) },
                                onOpenBody = { newBody -> scope.launch { TaskStore.upsert(task.copy(bodyMarkdown = newBody)) } },
                                onOpenUrl = { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
                                compact = true,
                            )
                        }
                    }
                }
                TaskViewMode.AGENDA -> {
                    val sections = agendaSectionsBy(filtered, filter, now, today, zone) { resId -> context.getString(resId) }
                    if (sections.isEmpty()) {
                        item(key = "emptyAgenda") {
                            CalendarEmptyState(
                                icon = XnotesIcons.checkboxItem,
                                text = stringResource(R.string.task_empty),
                            )
                        }
                    }
                    for ((sectionTitle, list) in sections) {
                        item(key = "sec_$sectionTitle") {
                            SectionHeading(icon = XnotesIcons.filter, title = sectionTitle, count = list.size)
                        }
                        items(list, key = { it.id }) { task ->
                            TaskCard(
                                task = task,
                                now = now,
                                onToggle = { done -> scope.launch { TaskStore.toggleCompleted(task.id, done) } },
                                onEdit = { loadTask(task) },
                                onDelete = { scope.launch { TaskStore.delete(task.id) } },
                                onOpenNote = { task.noteId?.let(::openNoteByFileId) },
                                onOpenBody = { newBody -> scope.launch { TaskStore.upsert(task.copy(bodyMarkdown = newBody)) } },
                                onOpenUrl = { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
                            )
                        }
                    }
                }
                TaskViewMode.WEEK -> item(key = "week") {
                    WeekBoard(
                        tasks = filtered,
                        anchor = weekAnchor,
                        now = now,
                        zone = zone,
                        onPrev = { weekAnchor = weekAnchor.minusWeeks(1) },
                        onNext = { weekAnchor = weekAnchor.plusWeeks(1) },
                        onThis = { weekAnchor = LocalDate.now() },
                        onQuickAddAt = { date -> beginNew(false, date) },
                        onEdit = { loadTask(it) },
                        onToggle = { task, done -> scope.launch { TaskStore.toggleCompleted(task.id, done) } },
                        onDelete = { task -> scope.launch { TaskStore.delete(task.id) } },
                        onOpenNote = { id -> openNoteByFileId(id) },
                    )
                }
                TaskViewMode.GRAPH -> item(key = "graph") {
                    CalendarCard {
                        FlowGraph(tasks = filtered, onEdit = { loadTask(it) }, onOpenNote = { id -> openNoteByFileId(id) })
                    }
                }
            }
        }
    }

    if (composerOpen) {
        val composerTitle = stringResource(
            when {
                editingId != null -> R.string.task_composer_edit
                composerTodoList -> R.string.task_new_todo_list
                else -> R.string.task_new_task
            }
        )
        SheetDialog(
            title = composerTitle,
            onDismiss = { clearComposer() },
            width = 500.dp,
            gap = 12.dp,
            foot = {
                DialogButtons {
                    DialogButton(stringResource(R.string.task_cancel)) { clearComposer() }
                    DialogButton(
                        stringResource(if (editingId != null) R.string.task_save else R.string.task_add),
                        kind = ButtonKind.CONFIRM,
                        enabled = title.isNotBlank(),
                    ) { saveComposer() }
                }
            },
        ) {
            TaskComposer(
                editor = editor,
                title = title,
                onTitle = { title = it },
                body = body,
                onBody = { body = it },
                syncCalendar = syncCalendar,
                onSyncCalendar = {
                    syncCalendar = it
                    if (it) { linkNoteId = null; linkNoteTitle = null }
                },
                dueDate = dueDate,
                onDueDate = { dueDate = it },
                dueTime = dueTime,
                onDueTime = { dueTime = it },
                duration = duration,
                onDuration = { duration = it },
                priority = priority,
                onPriority = { priority = it },
                tagsText = tagsText,
                onTags = { tagsText = it },
                color = color,
                onColor = { color = it },
                linkNoteId = linkNoteId,
                linkNoteTitle = linkNoteTitle,
                onPickNote = { notePickerOpen = true },
                onClearNote = { linkNoteId = null; linkNoteTitle = null },
                onAttachCurrent = editor.currentFileId?.let { cur ->
                    {
                        linkNoteId = cur
                        linkNoteTitle = editor.openDocumentTitle
                    }
                },
                checklistDraft = checklistDraft,
                onChecklistDraft = { checklistDraft = it },
                onAddChecklist = {
                    if (checklistDraft.isNotBlank()) {
                        body = TaskMarkdown.appendChecklistItem(body, checklistDraft)
                        checklistDraft = ""
                    }
                },
                error = composerError,
                editing = editingId != null,
                canSave = title.isNotBlank(),
                onSave = { saveComposer() },
                onCancel = { clearComposer() },
                todoListMode = composerTodoList,
                showActions = false,
            )
        }
    }

    if (notePickerOpen) {
        NoteFilePickerDialog(
            editor = editor,
            excludeUri = null,
            onPick = { uri, name ->
                linkNoteId = editor.fileIdForUri(uri) ?: uri
                linkNoteTitle = name
                notePickerOpen = false
            },
            onDismiss = { notePickerOpen = false },
        )
    }
}

@Composable
private fun CalendarCard(
    modifier: Modifier = Modifier,
    padding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(12.dp),
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.extraLarge
    Column(
        modifier.fillMaxWidth().clip(shape)
            .background(if (palette.isDark) panelColors().card else palette.surface.toComposeColor())
            .border(1.dp, palette.border.toComposeColor(), shape)
            .padding(padding),
        content = content,
    )
}

@Composable
private fun CalendarPrimaryAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    primary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Row(
        modifier.height(46.dp).clip(shape)
            .background(if (primary) palette.accent.toComposeColor() else panelColors().card)
            .border(1.dp, if (primary) palette.accent.toComposeColor() else palette.border.toComposeColor(), shape)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(
                if (primary) palette.onAccent.toComposeColor().copy(alpha = 0.18f)
                else palette.accent.toComposeColor().copy(alpha = 0.14f),
            ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = if (primary) palette.onAccent.toComposeColor() else palette.accent.toComposeColor(), modifier = Modifier.size(16.dp))
        }
        Text(
            label,
            color = if (primary) palette.onAccent.toComposeColor() else palette.text.toComposeColor(),
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuickAddCard(
    quickTitle: String,
    onQuickTitle: (String) -> Unit,
    syncCalendar: Boolean,
    onSyncCalendar: (Boolean) -> Unit,
    onAdd: () -> Unit,
    onDictate: (String) -> Unit,
) {
    val palette = LocalPalette.current
    CalendarCard(padding = androidx.compose.foundation.layout.PaddingValues(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(palette.accent.toComposeColor()))
                Text(
                    stringResource(R.string.task_quick_add_title).uppercase(Locale.getDefault()),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogField(
                    value = quickTitle,
                    onValueChange = onQuickTitle,
                    placeholder = stringResource(if (syncCalendar) R.string.task_quick_add_hint_calendar else R.string.task_quick_add_hint),
                    modifier = Modifier.weight(1f),
                    trailing = { DictationMicButton(onText = onDictate) },
                    onDone = { if (quickTitle.isNotBlank()) onAdd() },
                )
                val addShape = RoundedCornerShape(14.dp)
                Box(
                    Modifier.size(48.dp).clip(addShape)
                        .background(if (quickTitle.isNotBlank()) palette.accent.toComposeColor() else palette.border.toComposeColor().copy(alpha = 0.55f))
                        .clickable(enabled = quickTitle.isNotBlank(), role = androidx.compose.ui.semantics.Role.Button, onClick = onAdd),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        XnotesIcons.plus,
                        stringResource(R.string.task_add),
                        tint = if (quickTitle.isNotBlank()) palette.onAccent.toComposeColor() else palette.textDim.toComposeColor(),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor().copy(alpha = 0.6f)))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    XnotesIcons.sync,
                    null,
                    tint = if (syncCalendar) palette.accent.toComposeColor() else palette.textDim.toComposeColor(),
                    modifier = Modifier.size(16.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.task_sync_calendar),
                        color = palette.text.toComposeColor(),
                        fontSize = 12.5.sp,
                    )
                    if (syncCalendar) {
                        Text(
                            stringResource(R.string.task_sync_calendar_hint),
                            color = palette.textDim.toComposeColor(),
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        )
                    }
                }
                Switch(checked = syncCalendar, onCheckedChange = onSyncCalendar)
            }
        }
    }
}

@Composable
private fun CalendarPillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    filled: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.height(36.dp).clip(shape)
            .background(if (filled) palette.accent.toComposeColor() else panelColors().card)
            .border(1.dp, if (filled) palette.accent.toComposeColor() else palette.border.toComposeColor(), shape)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (filled) palette.onAccent.toComposeColor() else palette.accent.toComposeColor(), modifier = Modifier.size(15.dp))
        }
        Text(
            label,
            color = if (filled) palette.onAccent.toComposeColor() else palette.text.toComposeColor(),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun DayHeaderCard(
    selectedDate: LocalDate,
    dayLabel: String,
    dayTasks: List<TaskRecord>,
    onAdd: () -> Unit,
) {
    val palette = LocalPalette.current
    CalendarCard(padding = androidx.compose.foundation.layout.PaddingValues(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                Modifier.size(50.dp).clip(RoundedCornerShape(16.dp)).background(palette.accent.toComposeColor()),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    selectedDate.dayOfMonth.toString(),
                    color = palette.onAccent.toComposeColor(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    lineHeight = 20.sp,
                )
                Text(
                    selectedDate.format(DateTimeFormatter.ofPattern("MMM", Locale.getDefault())).uppercase(Locale.getDefault()),
                    color = palette.onAccent.toComposeColor().copy(alpha = 0.86f),
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 10.sp,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    dayLabel.replaceFirstChar { it.uppercase() },
                    color = palette.text.toComposeColor(),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (dayTasks.isEmpty()) stringResource(R.string.task_day_empty)
                    else stringResource(R.string.task_month_task_count, dayTasks.size),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 11.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            CalendarPillButton(stringResource(R.string.task_add), XnotesIcons.plus, filled = true, onClick = onAdd)
        }
    }
}

@Composable
private fun CalendarEmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
) {
    val palette = LocalPalette.current
    CalendarCard(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 24.dp)) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(palette.accent.toComposeColor().copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(21.dp))
            }
            Text(
                text,
                color = palette.textDim.toComposeColor(),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun CalendarEmptyDay() {
    CalendarEmptyState(
        icon = XnotesIcons.checkboxItem,
        text = stringResource(R.string.task_day_empty),
    )
}

@Composable
private fun SectionHeading(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    count: Int,
) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(26.dp).clip(CircleShape).background(palette.accent.toComposeColor().copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(14.dp))
        }
        Text(
            title,
            color = palette.text.toComposeColor(),
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier.clip(RoundedCornerShape(8.dp)).background(panelColors().raised)
                .padding(horizontal = 7.dp, vertical = 2.dp),
        ) {
            Text(count.toString(), color = palette.textDim.toComposeColor(), fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun TaskSummaryStrip(
    tasks: List<TaskRecord>,
    now: Long,
    today: LocalDate,
    zone: ZoneId,
) {
    val palette = LocalPalette.current
    val open = tasks.count { !it.completed }
    val overdue = tasks.count { t ->
        if (t.completed) return@count false
        val due = t.dueAt ?: return@count false
        Instant.ofEpochMilli(due).atZone(zone).toLocalDate().isBefore(today)
    }
    val todayCount = tasks.count { t ->
        if (t.completed) return@count false
        t.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() == today } == true
    }
    val upcoming = tasks.count { t ->
        if (t.completed) return@count false
        val due = t.dueAt ?: return@count false
        val d = Instant.ofEpochMilli(due).atZone(zone).toLocalDate()
        d.isAfter(today) && !d.isAfter(today.plusDays(7))
    }
    val items = listOf(
        Triple(open, R.string.task_summary_open, palette.accent),
        Triple(overdue, R.string.task_summary_overdue, palette.danger),
        Triple(todayCount, R.string.task_summary_today, palette.accent),
        Triple(upcoming, R.string.task_summary_upcoming, palette.text),
    )
    CalendarCard(padding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            items.forEachIndexed { index, (count, label, tint) ->
                if (index > 0) {
                    Box(Modifier.width(1.dp).height(34.dp).align(Alignment.CenterVertically).background(palette.border.toComposeColor().copy(alpha = 0.7f)))
                }
                Column(
                    Modifier.weight(1f).padding(horizontal = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(tint.toComposeColor()))
                        Text(
                            stringResource(label).uppercase(Locale.getDefault()),
                            color = palette.textDim.toComposeColor(),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.3.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(count.toString(), color = tint.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 23.sp)
                }
            }
        }
    }
}

@Composable
private fun MonthCalendar(
    tasks: List<TaskRecord>,
    monthAnchor: LocalDate,
    selectedDate: LocalDate,
    now: Long,
    zone: ZoneId,
    onSelectDate: (LocalDate) -> Unit,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onToday: () -> Unit,
    onQuickAddAt: (LocalDate) -> Unit,
    onEdit: (TaskRecord) -> Unit,
    onToggle: (TaskRecord, Boolean) -> Unit,
    onOpenNote: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val today = LocalDate.now()
    val first = monthAnchor.withDayOfMonth(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val days = remember(monthAnchor) { (0L until 42L).map { first.plusDays(it) } }
    val tasksByDay = remember(tasks, zone) {
        tasks.groupBy { t -> t.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } }
    }
    val monthTitle = remember(monthAnchor) {
        DateTimeFormatter.ofPattern("MMMM", Locale.getDefault()).format(monthAnchor).replaceFirstChar { it.uppercase() }
    }
    val monthTaskCount = remember(tasksByDay, monthAnchor) {
        tasksByDay.filterKeys { it != null && it.year == monthAnchor.year && it.month == monthAnchor.month }.values.sumOf { it.size }
    }
    val weekdays = remember {
        DayOfWeek.entries.map { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(3).uppercase(Locale.getDefault()) }
    }
    CalendarCard(padding = androidx.compose.foundation.layout.PaddingValues(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RoundButton(XnotesIcons.prev, stringResource(R.string.task_month_prev), 38.dp, onClick = onPrevMonth)
                Column(Modifier.weight(1f).padding(start = 2.dp)) {
                    Text(
                        monthTitle,
                        color = palette.text.toComposeColor(),
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${monthAnchor.year} · ${stringResource(R.string.task_month_task_count, monthTaskCount)}",
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PanelChip(
                    stringResource(R.string.task_today),
                    selected = monthAnchor.year == today.year && monthAnchor.month == today.month,
                    onClick = onToday,
                )
                RoundButton(XnotesIcons.next, stringResource(R.string.task_month_next), 38.dp, onClick = onNextMonth)
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(panelColors().well).padding(vertical = 6.dp),
            ) {
                for (label in weekdays) {
                    Text(
                        label,
                        color = palette.textDim.toComposeColor(),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            for (week in 0 until 6) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (col in 0 until 7) {
                        val day = days[week * 7 + col]
                        val inMonth = day.month == monthAnchor.month && day.year == monthAnchor.year
                        val selected = day == selectedDate
                        val isToday = day == today
                        val dayTasks = tasksByDay[day].orEmpty().let { list ->
                            list.sortedWith(compareBy<TaskRecord> { it.completed }.thenBy { it.dueAt ?: Long.MAX_VALUE }.thenBy { it.priority.rank })
                        }
                        val cellShape = RoundedCornerShape(16.dp)
                        val bg = when {
                            selected -> palette.accent.toComposeColor().copy(alpha = 0.17f)
                            isToday -> palette.accent.toComposeColor().copy(alpha = 0.09f)
                            inMonth -> panelColors().well
                            else -> Color.Transparent
                        }
                        val borderColor = when {
                            selected -> palette.accent.toComposeColor()
                            isToday -> palette.accent.toComposeColor().copy(alpha = 0.45f)
                            inMonth -> palette.border.toComposeColor().copy(alpha = 0.65f)
                            else -> palette.border.toComposeColor().copy(alpha = 0.22f)
                        }
                        Box(
                            Modifier.weight(1f).height(90.dp).clip(cellShape)
                                .background(bg)
                                .border(if (selected) 1.6.dp else 1.dp, borderColor, cellShape)
                                .clickable { onSelectDate(day) },
                        ) {
                            Column(
                                Modifier.fillMaxSize().padding(start = 4.dp, top = 4.dp, end = 4.dp, bottom = 22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(22.dp).clip(RoundedCornerShape(8.dp))
                                            .background(if (isToday) palette.accent.toComposeColor() else Color.Transparent),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            day.dayOfMonth.toString(),
                                            color = when {
                                                isToday -> palette.onAccent.toComposeColor()
                                                selected -> palette.accent.toComposeColor()
                                                inMonth -> palette.text.toComposeColor()
                                                else -> palette.textDim.toComposeColor().copy(alpha = 0.55f)
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = if (isToday || selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                        )
                                    }
                                    Spacer(Modifier.weight(1f))
                                    if (dayTasks.isNotEmpty()) {
                                        Box(
                                            Modifier.size(16.dp).clip(CircleShape)
                                                .background(if (selected) palette.accent.toComposeColor().copy(alpha = 0.2f) else panelColors().raised),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                dayTasks.size.toString(),
                                                color = if (selected) palette.accent.toComposeColor() else palette.textDim.toComposeColor(),
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.Bold,
                                                lineHeight = 8.sp,
                                            )
                                        }
                                    }
                                }
                                Box(
                                    Modifier.weight(1f).fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (dayTasks.isNotEmpty()) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                                            dayTasks.take(4).forEach { t ->
                                                Box(
                                                    Modifier.size(5.5.dp).clip(CircleShape)
                                                        .background(Color(t.colorArgb).copy(alpha = if (t.completed) 0.35f else 1f)),
                                                )
                                            }
                                            if (dayTasks.size > 4) {
                                                Text(
                                                    "+${dayTasks.size - 4}",
                                                    color = palette.textDim.toComposeColor(),
                                                    fontSize = 8.sp,
                                                    lineHeight = 8.sp,
                                                    modifier = Modifier.padding(start = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (inMonth) {
                                val addShape = CircleShape
                                Box(
                                    Modifier.align(Alignment.BottomEnd).padding(4.dp)
                                        .size(28.dp).clip(addShape)
                                        .background(
                                            if (selected) palette.accent.toComposeColor()
                                            else palette.accent.toComposeColor().copy(alpha = 0.14f),
                                        )
                                        .border(
                                            1.dp,
                                            if (selected) palette.accent.toComposeColor()
                                            else palette.accent.toComposeColor().copy(alpha = 0.24f),
                                            addShape,
                                        )
                                        .clickable(role = androidx.compose.ui.semantics.Role.Button) { onQuickAddAt(day) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        XnotesIcons.plus,
                                        stringResource(R.string.task_add_on_day),
                                        tint = if (selected) palette.onAccent.toComposeColor() else palette.accent.toComposeColor(),
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun titleForNote(noteId: String): String {
    if (!noteId.contains('/') && !noteId.contains('%') && !noteId.contains('.')) return "Note"
    val last = noteId.substringAfterLast('/').substringAfterLast('%')
    val decoded = runCatching { java.net.URLDecoder.decode(last, "UTF-8") }.getOrDefault(last)
    return decoded.substringBeforeLast('.').ifBlank { decoded }.ifBlank { "Note" }
}

private fun pickerDate(raw: String): LocalDate? =
    runCatching { LocalDate.parse(raw.trim()) }.getOrNull()

private fun pickerTime(raw: String): LocalTime? {
    val t = raw.trim()
    if (t.isEmpty()) return null
    return runCatching { LocalTime.parse(t.padStart(5, '0')) }.getOrNull()
        ?: t.toIntOrNull()?.let { h -> runCatching { LocalTime.of(h.coerceIn(0, 23), 0) }.getOrNull() }
}

private fun pickerDateLabel(date: LocalDate): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()))

@Composable
private fun TaskPickerField(
    label: String,
    value: String,
    placeholder: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            color = palette.textDim.toComposeColor(),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
        Row(
            Modifier.fillMaxWidth().height(48.dp).clip(shape).background(panelColors().card)
                .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
                .padding(start = 16.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                value.ifBlank { placeholder },
                color = (if (value.isBlank()) palette.textDim else palette.text).toComposeColor(),
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onClear != null) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape)
                        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClear),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        XnotesIcons.close,
                        stringResource(R.string.clear),
                        tint = palette.textDim.toComposeColor(),
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
            Icon(icon, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskDatePickerDialog(
    initial: LocalDate?,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial
            ?.atStartOfDay(ZoneOffset.UTC)
            ?.toInstant()
            ?.toEpochMilli(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = {
                    state.selectedDateMillis?.let { ms ->
                        onPick(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    onDismiss()
                },
            ) { Text(stringResource(R.string.apply), color = palette.accent.toComposeColor()) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.task_cancel)) }
        },
    ) { DatePicker(state = state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskTimePickerDialog(
    initial: LocalTime?,
    onPick: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    val start = initial ?: LocalTime.of(9, 0)
    val state = rememberTimePickerState(
        initialHour = start.hour,
        initialMinute = start.minute,
        is24Hour = true,
    )
    TimePickerDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(R.string.task_time),
                color = palette.text.toComposeColor(),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onPick(LocalTime.of(state.hour, state.minute))
                    onDismiss()
                },
            ) { Text(stringResource(R.string.apply), color = palette.accent.toComposeColor()) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.task_cancel)) }
        },
    ) { TimePicker(state = state) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskComposer(
    editor: Editor,
    title: String,
    onTitle: (String) -> Unit,
    body: String,
    onBody: (String) -> Unit,
    syncCalendar: Boolean,
    onSyncCalendar: (Boolean) -> Unit,
    dueDate: String,
    onDueDate: (String) -> Unit,
    dueTime: String,
    onDueTime: (String) -> Unit,
    duration: String,
    onDuration: (String) -> Unit,
    priority: TaskPriority,
    onPriority: (TaskPriority) -> Unit,
    tagsText: String,
    onTags: (String) -> Unit,
    color: Int,
    onColor: (Int) -> Unit,
    linkNoteId: String?,
    linkNoteTitle: String?,
    onPickNote: () -> Unit,
    onClearNote: () -> Unit,
    onAttachCurrent: (() -> Unit)?,
    checklistDraft: String,
    onChecklistDraft: (String) -> Unit,
    onAddChecklist: () -> Unit,
    error: String?,
    editing: Boolean,
    canSave: Boolean,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    todoListMode: Boolean = false,
    showActions: Boolean = true,
) {
    val palette = LocalPalette.current
    var datePickerOpen by remember { mutableStateOf(false) }
    var timePickerOpen by remember { mutableStateOf(false) }
    val pickedDate = pickerDate(dueDate)
    val pickedTime = pickerTime(dueTime) ?: LocalTime.of(9, 0)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DialogField(
            value = title,
            onValueChange = onTitle,
            label = stringResource(if (editing) R.string.task_composer_edit else R.string.task_composer_title),
            placeholder = stringResource(R.string.task_title_hint),
            modifier = Modifier.fillMaxWidth(),
            trailing = { DictationMicButton(onText = { t -> onTitle((title + " " + t).trim()) }) },
        )
        CalendarCard(padding = androidx.compose.foundation.layout.PaddingValues(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        XnotesIcons.sync,
                        null,
                        tint = if (syncCalendar) palette.accent.toComposeColor() else palette.textDim.toComposeColor(),
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        stringResource(R.string.task_sync_calendar),
                        color = palette.text.toComposeColor(),
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = syncCalendar, onCheckedChange = onSyncCalendar)
                }
                if (todoListMode) {
                    Text(stringResource(R.string.task_todo_list_hint), color = palette.textDim.toComposeColor(), fontSize = 11.sp)
                }
                if (syncCalendar) {
                    Text(stringResource(R.string.task_sync_calendar_hint), color = palette.textDim.toComposeColor(), fontSize = 11.sp, lineHeight = 15.sp)
                }
            }
        }
        if (!syncCalendar) {
            DialogField(
                value = body,
                onValueChange = onBody,
                label = stringResource(if (todoListMode) R.string.task_checklist_item_hint else R.string.task_body_hint),
                lines = 4,
                modifier = Modifier.fillMaxWidth().heightIn(min = 104.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogField(
                    value = checklistDraft,
                    onValueChange = onChecklistDraft,
                    label = stringResource(R.string.task_checklist_item_hint),
                    modifier = Modifier.weight(1f),
                    trailing = { DictationMicButton(onText = { t -> onChecklistDraft((checklistDraft + " " + t).trim()) }) },
                    onDone = { if (checklistDraft.isNotBlank()) onAddChecklist() },
                )
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (checklistDraft.isNotBlank()) palette.accent.toComposeColor() else panelColors().raised)
                        .clickable(enabled = checklistDraft.isNotBlank(), role = androidx.compose.ui.semantics.Role.Button, onClick = onAddChecklist),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        XnotesIcons.plus,
                        stringResource(R.string.task_checklist_add_item),
                        tint = if (checklistDraft.isNotBlank()) palette.onAccent.toComposeColor() else palette.textDim.toComposeColor(),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            CalendarCard(padding = androidx.compose.foundation.layout.PaddingValues(10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            if (linkNoteId != null) XnotesIcons.link else XnotesIcons.unlink,
                            null,
                            tint = if (linkNoteId != null) palette.accent.toComposeColor() else palette.textDim.toComposeColor(),
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            if (linkNoteId != null) "${stringResource(R.string.task_linked_note)}: ${linkNoteTitle ?: titleForNote(linkNoteId)}"
                            else stringResource(R.string.task_linked_note_none),
                            color = if (linkNoteId != null) palette.accent.toComposeColor() else palette.textDim.toComposeColor(),
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (onAttachCurrent != null) {
                            PanelChip(stringResource(R.string.task_current_note), icon = XnotesIcons.link, onClick = onAttachCurrent)
                        }
                        PanelChip(stringResource(R.string.task_linked_note_pick), icon = XnotesIcons.search, onClick = onPickNote)
                        if (linkNoteId != null) {
                            PanelChip(stringResource(R.string.task_linked_note_clear), icon = XnotesIcons.unlink, onClick = onClearNote)
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TaskPickerField(
                label = stringResource(R.string.task_date),
                value = pickedDate?.let(::pickerDateLabel).orEmpty(),
                placeholder = stringResource(R.string.task_no_date),
                icon = XnotesIcons.calendar,
                onClick = { datePickerOpen = true },
                onClear = if (pickedDate != null) {
                    { onDueDate(""); onDueTime("") }
                } else null,
                modifier = Modifier.weight(1.4f),
            )
            TaskPickerField(
                label = stringResource(R.string.task_time),
                value = pickedTime.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())),
                placeholder = stringResource(R.string.task_time),
                icon = XnotesIcons.clock,
                onClick = { timePickerOpen = true },
                modifier = Modifier.weight(0.75f),
            )
            DialogField(
                value = duration,
                onValueChange = onDuration,
                label = stringResource(R.string.task_duration),
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                modifier = Modifier.weight(0.75f),
            )
        }
        if (syncCalendar) {
            Text(stringResource(R.string.task_subitem_hint), color = palette.textDim.toComposeColor(), fontSize = 11.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.task_priority),
                color = palette.textDim.toComposeColor(),
                fontSize = 12.sp,
                maxLines = 1,
                modifier = Modifier.padding(start = 4.dp),
            )
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TaskPriority.entries.forEach { p ->
                    PanelChip(stringResource(priorityLabel(p)), selected = priority == p, onClick = { onPriority(p) })
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DialogField(
                value = tagsText,
                onValueChange = onTags,
                label = stringResource(R.string.task_tags),
                modifier = Modifier.weight(1f),
            )
            TaskColorSwatches(selected = color, onSelect = onColor)
        }
        error?.let { Text(it, color = palette.danger.toComposeColor(), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp)) }
        if (showActions) {
            DialogButtons {
                DialogButton(stringResource(R.string.task_cancel)) { onCancel() }
                DialogButton(stringResource(if (editing) R.string.task_save else R.string.task_add), kind = ButtonKind.CONFIRM, enabled = canSave) { onSave() }
            }
        }
    }
    if (datePickerOpen) {
        TaskDatePickerDialog(
            initial = pickedDate,
            onPick = { date ->
                onDueDate(date.toString())
                if (dueTime.isBlank()) onDueTime("09:00")
            },
            onDismiss = { datePickerOpen = false },
        )
    }
    if (timePickerOpen) {
        TaskTimePickerDialog(
            initial = pickedTime,
            onPick = { time ->
                if (dueDate.isBlank()) onDueDate(LocalDate.now().toString())
                onDueTime(time.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())))
            },
            onDismiss = { timePickerOpen = false },
        )
    }
}

internal fun paletteForPriority(p: TaskPriority): Color = when (p) {
    TaskPriority.URGENT -> Color(0xFFEF4444)
    TaskPriority.HIGH -> Color(0xFFF59E0B)
    TaskPriority.MEDIUM -> Color(0xFF3B82F6)
    TaskPriority.LOW -> Color(0xFF10B981)
}

@Composable
private fun TaskColorSwatches(selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        TaskColors.PALETTE.forEach { c ->
            val col = Color(c)
            Box(
                Modifier.size(20.dp).clip(CircleShape)
                    .background(col)
                    .border(if (c == selected) 2.dp else 0.dp, LocalPalette.current.text.toComposeColor(), CircleShape)
                    .clickable { onSelect(c) },
            )
        }
    }
}

private fun agendaSectionsBy(
    tasks: List<TaskRecord>,
    filter: TaskFilter,
    now: Long,
    today: LocalDate,
    zone: ZoneId,
    strings: (Int) -> String,
): List<Pair<String, List<TaskRecord>>> {
    if (filter == TaskFilter.PRIORITY) {
        return TaskPriority.entries.mapNotNull { p ->
            val list = tasks.filter { it.priority == p }
            if (list.isEmpty()) null else strings(priorityLabel(p)) to list
        }
    }
    val overdue = ArrayList<TaskRecord>()
    val todayList = ArrayList<TaskRecord>()
    val tomorrow = ArrayList<TaskRecord>()
    val future = LinkedHashMap<LocalDate, MutableList<TaskRecord>>()
    val noDue = ArrayList<TaskRecord>()
    for (t in tasks) {
        val due = t.dueAt
        if (due == null) { noDue += t; continue }
        val date = Instant.ofEpochMilli(due).atZone(zone).toLocalDate()
        when {
            date.isBefore(today) && !t.completed -> overdue += t
            date == today -> todayList += t
            date == today.plusDays(1) -> tomorrow += t
            else -> future.getOrPut(date) { ArrayList() } += t
        }
    }
    val out = ArrayList<Pair<String, List<TaskRecord>>>()
    if (overdue.isNotEmpty()) out += strings(R.string.task_due_overdue_section) to overdue
    if (todayList.isNotEmpty()) out += strings(R.string.task_today) to todayList
    if (tomorrow.isNotEmpty()) out += strings(R.string.task_tomorrow) to tomorrow
    for ((date, list) in future.toSortedMap()) out += DATE_FMT.format(date) to list
    if (noDue.isNotEmpty()) out += strings(R.string.task_no_due) to noDue
    return out
}

@Composable
private fun TaskCheck(
    checked: Boolean,
    tint: Color,
    onCheckedChange: (Boolean) -> Unit,
    compact: Boolean = false,
) {
    val palette = LocalPalette.current
    val outer = if (compact) 28.dp else 34.dp
    val inner = if (compact) 18.dp else 22.dp
    Box(
        Modifier.size(outer).clip(CircleShape).clickable(role = androidx.compose.ui.semantics.Role.Checkbox) { onCheckedChange(!checked) },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(inner).clip(RoundedCornerShape(if (compact) 6.dp else 7.dp))
                .background(if (checked) tint else Color.Transparent)
                .border(1.5.dp, if (checked) tint else palette.border.toComposeColor(), RoundedCornerShape(if (compact) 6.dp else 7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(XnotesIcons.check, null, tint = Color.White, modifier = Modifier.size(if (compact) 12.dp else 14.dp))
        }
    }
}

@Composable
private fun TaskPill(
    text: String,
    color: Color = LocalPalette.current.textDim.toComposeColor(),
    background: Color = panelColors().raised,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: (() -> Unit)? = null,
    maxWidth: androidx.compose.ui.unit.Dp = 180.dp,
) {
    val shape = RoundedCornerShape(8.dp)
    val base = Modifier.clip(shape).background(background)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(horizontal = 6.dp, vertical = 3.dp)
    Row(
        base,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = color, modifier = Modifier.size(11.dp))
        Text(
            text,
            color = color,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = maxWidth),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskCard(
    task: TaskRecord,
    now: Long,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenNote: () -> Unit,
    onOpenBody: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    compact: Boolean = false,
) {
    val palette = LocalPalette.current
    var confirmDelete by remember { mutableStateOf(false) }
    val pColor = paletteForPriority(task.priority)
    val taskColor = Color(task.colorArgb)
    val shape = RoundedCornerShape(18.dp)
    val cardColor = when {
        task.completed -> palette.surface.toComposeColor().copy(alpha = 0.58f)
        palette.isDark -> panelColors().card
        else -> palette.surface.toComposeColor()
    }
    val urls = remember(task) { extractUrls(task) }
    val wiki = remember(task) { extractWikiLinks(task) }
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(cardColor)
            .border(1.dp, palette.border.toComposeColor(), shape),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp, end = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            TaskCheck(checked = task.completed, tint = taskColor, onCheckedChange = onToggle)
            Column(
                Modifier.weight(1f).padding(start = 2.dp, end = 4.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    task.title.ifBlank { "Untitled" },
                    color = palette.text.toComposeColor(),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    lineHeight = 19.sp,
                    maxLines = if (compact) 2 else 4,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (task.completed) TextDecoration.LineThrough else TextDecoration.None,
                    modifier = Modifier.clickable(onClick = onEdit),
                )
                if (task.bodyMarkdown.isNotBlank() && !compact) {
                    val lines = task.bodyMarkdown.replace("\r\n", "\n").split('\n')
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        lines.forEachIndexed { index, line ->
                            val m = Regex("""^(\s*)[-*]\s+\[([ xX])]\s+(.*)$""").matchEntire(line)
                            if (m != null) {
                                val checked = m.groupValues[2].lowercase() == "x"
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    TaskCheck(
                                        checked = checked,
                                        tint = taskColor,
                                        onCheckedChange = { checkedNew -> onOpenBody(TaskMarkdown.setChecked(task.bodyMarkdown, index, checkedNew)) },
                                        compact = true,
                                    )
                                    Text(
                                        m.groupValues[3],
                                        color = if (checked) palette.textDim.toComposeColor() else palette.text.toComposeColor().copy(alpha = 0.86f),
                                        fontSize = 12.5.sp,
                                        lineHeight = 17.sp,
                                        textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None,
                                    )
                                }
                            } else if (line.isNotBlank()) {
                                Text(line, color = palette.textDim.toComposeColor(), fontSize = 12.5.sp, lineHeight = 17.sp)
                            }
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    TaskPill(
                        stringResource(priorityLabel(task.priority)),
                        color = pColor,
                        background = pColor.copy(alpha = 0.16f),
                    )
                    task.dueAt?.let { due ->
                        val overdue = due < now && !task.completed
                        TaskPill(
                            formatDue(due, now),
                            color = if (overdue) palette.danger.toComposeColor() else palette.textDim.toComposeColor(),
                            background = if (overdue) palette.danger.toComposeColor().copy(alpha = 0.13f) else panelColors().raised,
                            icon = XnotesIcons.clock,
                        )
                    }
                    if (task.calendarSynced) {
                        TaskPill(
                            "Google",
                            color = palette.accent.toComposeColor(),
                            background = palette.accent.toComposeColor().copy(alpha = 0.13f),
                            icon = XnotesIcons.sync,
                        )
                    } else {
                        TaskPill(
                            stringResource(if (task.scope == TaskScope.FILE) R.string.task_current_note else R.string.task_filter_local),
                            color = palette.textDim.toComposeColor(),
                            background = panelColors().raised,
                        )
                    }
                    if (task.noteId != null) {
                        TaskPill(
                            task.noteTitle?.takeIf { it.isNotBlank() } ?: titleForNote(task.noteId),
                            color = palette.accent.toComposeColor(),
                            background = palette.accent.toComposeColor().copy(alpha = 0.12f),
                            icon = XnotesIcons.link,
                            onClick = onOpenNote,
                            maxWidth = 140.dp,
                        )
                    }
                    task.tags.take(3).forEach { tag ->
                        TaskPill(
                            "#$tag",
                            color = palette.accent.toComposeColor(),
                            background = palette.accent.toComposeColor().copy(alpha = 0.10f),
                            maxWidth = 90.dp,
                        )
                    }
                }
                if ((urls.isNotEmpty() || wiki.isNotEmpty()) && !compact) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        wiki.forEach { name ->
                            TaskPill("[[$name]]", color = palette.accent.toComposeColor(), background = panelColors().raised, icon = XnotesIcons.link, onClick = onOpenNote)
                        }
                        urls.forEach { url ->
                            TaskPill(url.take(48), color = palette.accent.toComposeColor(), background = panelColors().raised, icon = XnotesIcons.globe, onClick = { onOpenUrl(url) })
                        }
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(XnotesIcons.edit, stringResource(R.string.task_composer_edit), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = { confirmDelete = true }, modifier = Modifier.size(32.dp)) {
                    Icon(XnotesIcons.trash, stringResource(R.string.task_delete), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.task_delete)) },
            text = { Text(stringResource(R.string.task_delete_confirm)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(stringResource(R.string.task_delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.task_cancel)) } },
        )
    }
}

@Composable
private fun WeekBoard(
    tasks: List<TaskRecord>,
    anchor: LocalDate,
    now: Long,
    zone: ZoneId,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onThis: () -> Unit,
    onQuickAddAt: (LocalDate) -> Unit,
    onEdit: (TaskRecord) -> Unit,
    onToggle: (TaskRecord, Boolean) -> Unit,
    onDelete: (TaskRecord) -> Unit,
    onOpenNote: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val start = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val days = (0L..6L).map { start.plusDays(it) }
    val tasksByDay = remember(tasks, anchor) {
        tasks.groupBy { t -> t.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CalendarCard(padding = androidx.compose.foundation.layout.PaddingValues(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RoundButton(XnotesIcons.prev, stringResource(R.string.task_week_prev), 38.dp, onClick = onPrev)
                Column(Modifier.weight(1f).padding(horizontal = 2.dp)) {
                    Text(
                        "${DATE_FMT.format(days.first())} – ${DATE_FMT.format(days.last())}",
                        color = palette.text.toComposeColor(),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(R.string.task_view_week),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.sp,
                    )
                }
                PanelChip(stringResource(R.string.task_week_this), onClick = onThis)
                RoundButton(XnotesIcons.next, stringResource(R.string.task_week_next), 38.dp, onClick = onNext)
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            for (day in days) {
                val isToday = day == LocalDate.now()
                val dayShape = RoundedCornerShape(18.dp)
                Column(
                    Modifier.width(220.dp).heightIn(min = 190.dp).clip(dayShape)
                        .background(if (isToday) palette.accent.withAlpha(20).toComposeColor() else if (palette.isDark) panelColors().card else palette.surface.toComposeColor())
                        .border(1.dp, if (isToday) palette.accent.toComposeColor().copy(alpha = 0.55f) else palette.border.toComposeColor(), dayShape)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                day.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault())).replaceFirstChar { it.uppercase() },
                                color = if (isToday) palette.accent.toComposeColor() else palette.textDim.toComposeColor(),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                DATE_FMT.format(day),
                                color = palette.text.toComposeColor(),
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                            )
                        }
                        Box(
                            Modifier.size(34.dp).clip(RoundedCornerShape(11.dp))
                                .background(palette.accent.toComposeColor().copy(alpha = 0.14f))
                                .clickable(role = androidx.compose.ui.semantics.Role.Button) { onQuickAddAt(day) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(XnotesIcons.plus, stringResource(R.string.task_add), tint = palette.accent.toComposeColor(), modifier = Modifier.size(18.dp))
                        }
                    }
                    val dayTasks = tasksByDay[day].orEmpty().sortedWith(
                        compareBy<TaskRecord> { it.completed }.thenBy { it.dueAt ?: Long.MAX_VALUE }.thenBy { it.priority.rank },
                    )
                    if (dayTasks.isEmpty()) {
                        Text(
                            stringResource(R.string.task_day_empty),
                            color = palette.textDim.toComposeColor(),
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        )
                    }
                    dayTasks.forEach { task ->
                        val rowShape = RoundedCornerShape(12.dp)
                        Row(
                            Modifier.fillMaxWidth().clip(rowShape)
                                .background(panelColors().well)
                                .clickable { onEdit(task) }
                                .padding(start = 2.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TaskCheck(checked = task.completed, tint = Color(task.colorArgb), onCheckedChange = { onToggle(task, it) }, compact = true)
                            Column(Modifier.weight(1f).padding(start = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    task.title.ifBlank { "Untitled" },
                                    color = palette.text.toComposeColor(),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    textDecoration = if (task.completed) TextDecoration.LineThrough else TextDecoration.None,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(paletteForPriority(task.priority)))
                                    task.dueAt?.let { Text(formatDue(it, now), color = palette.textDim.toComposeColor(), fontSize = 10.sp, maxLines = 1) }
                                    if (task.noteId != null) Icon(XnotesIcons.link, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(11.dp))
                                }
                            }
                            IconButton(onClick = { onDelete(task) }, modifier = Modifier.size(28.dp)) {
                                Icon(XnotesIcons.trash, stringResource(R.string.task_delete), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class GraphNode(val key: String, val label: String, val kind: Int, val x: Float, val y: Float, val color: Int, val taskId: String? = null)
private data class GraphEdge(val from: String, val to: String, val color: Int)

@Composable
private fun FlowGraph(
    tasks: List<TaskRecord>,
    onEdit: (TaskRecord) -> Unit,
    onOpenNote: (String) -> Unit,
) {
    fun noteLabel(id: String, tasks: List<TaskRecord>): String =
        tasks.firstOrNull { it.noteId == id }?.noteTitle?.takeIf { it.isNotBlank() } ?: titleForNote(id)
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val zone = ZoneId.systemDefault()
    val graph = remember(tasks) {
        val taskNodes = tasks.take(18)
        val dateKeys = LinkedHashSet<String>()
        val noteKeys = LinkedHashSet<String>()
        val linkKeys = LinkedHashSet<String>()
        for (t in taskNodes) {
            t.dueAt?.let { ms ->
                val d = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
                dateKeys += d.toString()
            }
            t.noteId?.let { noteKeys += it }
            extractUrls(t).forEach { linkKeys += it }
        }
        val cols = listOf(taskNodes, dateKeys.toList(), noteKeys.toList(), linkKeys.toList())
        val nodes = ArrayList<GraphNode>()
        val edges = ArrayList<GraphEdge>()
        val xs = listOf(0.12f, 0.40f, 0.65f, 0.88f)
        fun place(list: List<Any>, col: Int, kind: Int, labelOf: (Any) -> String, color: Int, taskIdOf: (Any) -> String? = { null }) {
            if (list.isEmpty()) return
            val count = list.size
            list.forEachIndexed { i, item ->
                val y = if (count == 1) 0.52f else 0.16f + 0.68f * (i.toFloat() / (count - 1))
                val key = "$col:${item.hashCode()}"
                nodes += GraphNode(key, labelOf(item), kind, xs[col], y, color, taskIdOf(item))
            }
        }
        place(taskNodes, 0, 0, { (it as TaskRecord).title.ifBlank { "Untitled" } }, 0, { (it as TaskRecord).id })
        // color for task nodes handled in draw from taskId map; store default accent
        val taskColors = taskNodes.associate { it.id to it.colorArgb }
        place(dateKeys.toList(), 1, 1, { it as String }, 0)
        place(noteKeys.toList(), 2, 2, { noteLabel(it as String, taskNodes) }, 0)
        place(linkKeys.toList(), 3, 3, { (it as String).removePrefix("https://").removePrefix("http://").take(24) }, 0)
        fun nodeKey(col: Int, item: Any): String = "$col:${item.hashCode()}"
        for (t in taskNodes) {
            val from = nodeKey(0, t)
            t.dueAt?.let { ms ->
                val d = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toString()
                edges += GraphEdge(from, nodeKey(1, d), t.colorArgb)
            }
            t.noteId?.let { edges += GraphEdge(from, nodeKey(2, it), t.colorArgb) }
            extractUrls(t).forEach { edges += GraphEdge(from, nodeKey(3, it), t.colorArgb) }
        }
        Triple(nodes, edges, taskColors)
    }
    val nodes = graph.first
    val edges = graph.second
    val taskColors = graph.third
    var canvasSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val labelPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = with(density) { 11.sp.toPx() }
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.NORMAL)
        }
    }
    val headerPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = with(density) { 12.sp.toPx() }
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        }
    }
    val textColor = palette.text.toArgb()
    val dimColor = palette.textDim.toArgb()
    val surfaceColor = palette.surface.toArgb()
    val borderColor = palette.border.toArgb()
    val accentColor = palette.accent.toArgb()
    val headers = listOf(
        stringResource(R.string.task_graph_tasks),
        stringResource(R.string.task_graph_dates),
        stringResource(R.string.task_graph_notes),
        stringResource(R.string.task_graph_links),
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.task_flow_hint), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
        if (nodes.isEmpty()) {
            Text(stringResource(R.string.task_graph_empty), color = palette.textDim.toComposeColor(), fontSize = 13.sp, modifier = Modifier.padding(vertical = 24.dp))
        } else {
            val height = max(360, min(620, 120 + nodes.size * 18)).dp
            BoxWithConstraints(
                Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(14.dp))
                    .background(palette.surface.toComposeColor())
                    .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(14.dp)),
            ) {
                Canvas(
                    Modifier.fillMaxSize()
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(nodes, canvasSize) {
                            detectTapGestures { pos ->
                                if (canvasSize.width == 0 || canvasSize.height == 0) return@detectTapGestures
                                val nx = pos.x / canvasSize.width
                                val ny = pos.y / canvasSize.height
                                val hit = nodes.filter { it.kind == 0 && it.taskId != null }
                                    .minByOrNull { node -> val dx = (node.x - nx) * 2.2f; val dy = node.y - ny; dx * dx + dy * dy }
                                if (hit != null) {
                                    val dx = (hit.x - nx) * 2.2f
                                    val dy = hit.y - ny
                                    if (dx * dx + dy * dy < 0.015f) {
                                        tasks.firstOrNull { it.id == hit.taskId }?.let(onEdit)
                                    }
                                }
                            }
                        }
                        .then(Modifier),
                ) {
                    val w = size.width
                    val h = size.height
                    val nodeMap = nodes.associateBy { it.key }
                    // Headers
                    val colXs = listOf(0.12f, 0.40f, 0.65f, 0.88f)
                    headers.forEachIndexed { i, header ->
                        val px = colXs[i] * w
                        drawContext.canvas.nativeCanvas.drawText(header, px, with(density) { 18.dp.toPx() }, headerPaint.apply { color = accentColor })
                    }
                    // Edges
                    for (e in edges) {
                        val a = nodeMap[e.from] ?: continue
                        val b = nodeMap[e.to] ?: continue
                        val c = Color(e.color)
                        drawLine(
                            color = c.copy(alpha = 0.45f),
                            start = Offset(a.x * w, a.y * h),
                            end = Offset(b.x * w, b.y * h),
                            strokeWidth = with(density) { 1.4.dp.toPx() },
                        )
                    }
                    // Nodes
                    val radius = with(density) { 7.dp.toPx() }
                    for (n in nodes) {
                        val cx = n.x * w
                        val cy = n.y * h
                        val col = when (n.kind) {
                            0 -> Color(taskColors[n.taskId] ?: TaskColors.DEFAULT)
                            1 -> Color(0xFFF59E0B)
                            2 -> Color(0xFF8B5CF6)
                            else -> Color(0xFF14B8A6)
                        }
                        drawRoundRect(
                            color = Color(surfaceColor),
                            topLeft = Offset(cx - with(density) { 6.dp.toPx() }, cy - with(density) { 10.dp.toPx() }),
                            size = Size(with(density) { 190.dp.toPx() }, with(density) { 20.dp.toPx() }),
                            cornerRadius = CornerRadius(with(density) { 8.dp.toPx() }),
                        )
                        drawCircle(col, radius, Offset(cx, cy))
                        labelPaint.color = if (n.kind == 0) textColor else dimColor
                        val text = n.label.take(if (n.kind == 0) 22 else 24)
                        val tx = cx - with(density) { 98.dp.toPx() }
                        val ty = cy + with(density) { 4.dp.toPx() }
                        drawContext.canvas.nativeCanvas.drawText(text, tx, ty, labelPaint)
                    }
                }
            }
            if (tasks.size > 18) {
                Text("+${tasks.size - 18}…", color = palette.textDim.toComposeColor(), fontSize = 11.sp)
            }
        }
    }
}

/** Bottom-sheet overlay for the customizable "Current Context TODOs" tab-bar action. */
@Composable
internal fun CurrentContextTodosSheet(
    editor: Editor,
    onDismiss: () -> Unit,
    onOpenNote: (String) -> Unit,
    onOpenDashboard: () -> Unit,
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val allTasks by TaskStore.tasks.collectAsState()
    val visible = remember(allTasks, editor) { TaskStore.visibleTasks(allTasks) }
    val currentNoteId = editor.currentFileId
    val currentNoteTitle = editor.openDocumentTitle
    val zone = ZoneId.systemDefault()
    val now = remember { System.currentTimeMillis() }
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val noteTasks = remember(visible, currentNoteId) {
        if (currentNoteId == null) emptyList() else visible.filter { it.noteId == currentNoteId }.sortedWith(
            compareBy<TaskRecord> { it.completed }.thenBy { it.dueAt ?: Long.MAX_VALUE }.thenBy { it.priority.rank },
        )
    }
    val todayTasks = remember(visible, today) {
        visible.filter { t ->
            if (t.completed) return@filter false
            if (t.noteId != null && currentNoteId != null && t.noteId == currentNoteId) return@filter false
            val due = t.dueAt ?: return@filter false
            val date = Instant.ofEpochMilli(due).atZone(zone).toLocalDate()
            !date.isAfter(today) && (t.noteId == null || t.scope == TaskScope.GLOBAL || t.noteId != currentNoteId)
        }.sortedWith(compareBy<TaskRecord> { it.dueAt ?: Long.MAX_VALUE }.thenBy { it.priority.rank })
    }
    var noteQuick by remember { mutableStateOf("") }
    var dashQuick by remember { mutableStateOf("") }
    var editingTask by remember { mutableStateOf<TaskRecord?>(null) }
    var deleteConfirm by remember { mutableStateOf<TaskRecord?>(null) }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(onClick = onDismiss)) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().widthIn(max = 720.dp)
                .heightIn(max = 620.dp)
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(palette.menuBg.toComposeColor())
                .clickable { /* consume */ }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(XnotesIcons.checkboxItem, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.task_current_context), color = palette.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(XnotesIcons.close, stringResource(R.string.task_cancel), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(18.dp))
                }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (currentNoteId != null) {
                    Text(
                        "${stringResource(R.string.task_current_note)} · $currentNoteTitle",
                        color = palette.accent.toComposeColor(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = noteQuick,
                            onValueChange = { noteQuick = it },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            placeholder = { Text(stringResource(R.string.task_quick_add_hint), fontSize = 12.sp) },
                        )
                        DictationMicButton(onText = { t -> noteQuick = (noteQuick + " " + t).trim() })
                        AccentButton(stringResource(R.string.task_add), enabled = noteQuick.isNotBlank()) {
                            val clean = noteQuick.trim()
                            val m = System.currentTimeMillis()
                            val task = TaskRecord(
                                id = newTaskId(), title = clean.take(TaskRecord.MAX_TITLE), scope = TaskScope.FILE,
                                noteId = currentNoteId, noteTitle = currentNoteTitle, createdAt = m, updatedAt = m,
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
                                onOpenNote = t.noteId?.let { id -> { onDismiss(); (editor.uriForFileId(id) ?: id.takeIf { it.contains("://") })?.let(onOpenNote) } },
                                onEdit = { editingTask = t },
                                onDelete = { deleteConfirm = t },
                            )
                        }
                    }
                } else {
                    Text(stringResource(R.string.task_no_due), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                }
                Spacer(Modifier.height(2.dp))
                Text(stringResource(R.string.task_dashboard_section), color = palette.accent.toComposeColor(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dashQuick,
                        onValueChange = { dashQuick = it },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(stringResource(R.string.task_quick_add_hint), fontSize = 12.sp) },
                    )
                    DictationMicButton(onText = { t -> dashQuick = (dashQuick + " " + t).trim() })
                    AccentButton(stringResource(R.string.task_add), enabled = dashQuick.isNotBlank()) {
                        val clean = dashQuick.trim()
                        val m = System.currentTimeMillis()
                        val task = TaskRecord(
                            id = newTaskId(), title = clean.take(TaskRecord.MAX_TITLE), scope = TaskScope.GLOBAL,
                            dueAt = runCatching { LocalDateTime.of(today, LocalTime.of(9, 0)).atZone(zone).toInstant().toEpochMilli() }.getOrNull(),
                            createdAt = m, updatedAt = m,
                        ).normalized()
                        dashQuick = ""
                        scope.launch { TaskStore.upsert(task, mirrorNote = true, touch = true) }
                    }
                }
                if (todayTasks.isEmpty() && (currentNoteId == null || noteTasks.isEmpty())) {
                    Text(stringResource(R.string.task_context_empty), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                } else if (todayTasks.isNotEmpty()) {
                    todayTasks.forEach { t ->
                        ContextTaskRow(
                            task = t,
                            now = now,
                            onToggle = { done -> scope.launch { TaskStore.toggleCompleted(t.id, done) } },
                            onOpenNote = t.noteId?.let { id -> { (editor.uriForFileId(id) ?: id.takeIf { it.contains("://") })?.let(onOpenNote); onDismiss() } },
                            onEdit = { editingTask = t },
                            onDelete = { deleteConfirm = t },
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                AccentButton(stringResource(R.string.task_context_open_dashboard)) {
                    onDismiss()
                    onOpenDashboard()
                }
            }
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

@Composable
internal fun ContextTaskRow(
    task: TaskRecord,
    now: Long,
    onToggle: (Boolean) -> Unit,
    onOpenNote: (() -> Unit)?,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Checkbox(checked = task.completed, onCheckedChange = onToggle, modifier = Modifier.size(34.dp))
        Column(Modifier.weight(1f)) {
            Text(
                task.title.ifBlank { "Untitled" },
                color = palette.text.toComposeColor(),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (task.completed) TextDecoration.LineThrough else TextDecoration.None,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(priorityLabel(task.priority)), color = paletteForPriority(task.priority), fontSize = 10.sp)
                task.dueAt?.let { Text(formatDue(it, now), color = palette.textDim.toComposeColor(), fontSize = 10.sp) }
                if (task.calendarSynced) Icon(XnotesIcons.sync, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(11.dp))
                if (task.noteTitle != null) Text(task.noteTitle, color = palette.textDim.toComposeColor(), fontSize = 10.sp, maxLines = 1)
            }
        }
        if (onOpenNote != null) {
            IconButton(onClick = onOpenNote, modifier = Modifier.size(32.dp)) {
                Icon(XnotesIcons.link, stringResource(R.string.task_action_open_note), tint = palette.accent.toComposeColor(), modifier = Modifier.size(16.dp))
            }
        }
        if (onEdit != null) {
            IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                Icon(XnotesIcons.edit, stringResource(R.string.task_composer_edit), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(15.dp))
            }
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(XnotesIcons.trash, stringResource(R.string.task_delete), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(15.dp))
            }
        }
    }
}

/** Compact dialog for editing any task/to-do, including ones shown in context panes. */
@Composable
internal fun TaskQuickEditDialog(
    task: TaskRecord,
    onDismiss: () -> Unit,
    onSave: (TaskRecord) -> Unit,
) {
    val palette = LocalPalette.current
    val zone = ZoneId.systemDefault()
    val dt = task.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
    var title by remember(task.id) { mutableStateOf(task.title) }
    var body by remember(task.id) { mutableStateOf(task.bodyMarkdown) }
    var dueDate by remember(task.id) { mutableStateOf(dt?.toLocalDate()?.toString().orEmpty()) }
    var dueTime by remember(task.id) { mutableStateOf(dt?.toLocalTime()?.format(TIME_FMT).orEmpty()) }
    var duration by remember(task.id) { mutableStateOf(task.durationMin.coerceAtLeast(5).toString()) }
    var priority by remember(task.id) { mutableStateOf(task.priority) }
    var tagsText by remember(task.id) { mutableStateOf(task.tags.joinToString(", ")) }
    var color by remember(task.id) { mutableStateOf(task.colorArgb) }
    var error by remember(task.id) { mutableStateOf<String?>(null) }
    var datePickerOpen by remember(task.id) { mutableStateOf(false) }
    var timePickerOpen by remember(task.id) { mutableStateOf(false) }
    val pickedDate = pickerDate(dueDate)
    val pickedTime = pickerTime(dueTime) ?: LocalTime.of(9, 0)
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().widthIn(max = 560.dp).heightIn(max = 680.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(palette.menuBg.toComposeColor())
                .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.task_composer_edit),
                    color = palette.text.toComposeColor(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(XnotesIcons.close, stringResource(R.string.task_cancel), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(18.dp))
                }
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it; error = null },
                singleLine = true,
                label = { Text(stringResource(R.string.task_composer_title), fontSize = 12.sp) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                label = { Text(stringResource(R.string.task_body_hint), fontSize = 11.5.sp) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 200.dp),
                maxLines = 8,
            )
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TaskPickerField(
                    label = stringResource(R.string.task_date),
                    value = pickedDate?.let(::pickerDateLabel).orEmpty(),
                    placeholder = stringResource(R.string.task_no_date),
                    icon = XnotesIcons.calendar,
                    onClick = { datePickerOpen = true },
                    onClear = if (pickedDate != null) {
                        { dueDate = ""; dueTime = "" }
                    } else null,
                    modifier = Modifier.weight(1.3f),
                )
                TaskPickerField(
                    label = stringResource(R.string.task_time),
                    value = pickedTime.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())),
                    placeholder = stringResource(R.string.task_time),
                    icon = XnotesIcons.clock,
                    onClick = { timePickerOpen = true },
                    modifier = Modifier.weight(0.7f),
                )
                OutlinedTextField(
                    value = duration,
                    onValueChange = { duration = it.filter { c -> c.isDigit() }.take(4) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.task_duration), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.weight(0.8f),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.task_priority), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                TaskPriority.entries.forEach { p ->
                    val selected = priority == p
                    val c = paletteForPriority(p)
                    Box(
                        Modifier.clip(RoundedCornerShape(8.dp))
                            .background(if (selected) c else palette.surface.toComposeColor())
                            .border(1.dp, c, RoundedCornerShape(8.dp))
                            .clickable { priority = p }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    ) {
                        Text(stringResource(priorityLabel(p)), color = if (selected) Color.White else c, fontSize = 11.sp)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.task_tags), fontSize = 11.sp) },
                    modifier = Modifier.weight(1f),
                )
                TaskColorSwatches(selected = color, onSelect = { color = it })
            }
            error?.let { Text(it, color = palette.danger.toComposeColor(), fontSize = 12.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AccentButton(stringResource(R.string.task_save), enabled = title.isNotBlank()) {
                    val due = parseDue(dueDate, dueTime)
                    if (due.isFailure) {
                        error = context.getString(R.string.task_parse_failed)
                        return@AccentButton
                    }
                    val dur = duration.trim().toIntOrNull()?.coerceIn(5, 1440) ?: task.durationMin
                    val tags = tagsText.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    onSave(
                        task.copy(
                            title = title.trim(),
                            bodyMarkdown = body,
                            dueAt = due.getOrNull(),
                            durationMin = dur,
                            priority = priority,
                            tags = tags,
                            colorArgb = color,
                            updatedAt = System.currentTimeMillis(),
                        ).normalized(),
                    )
                }
                OutlineButton(stringResource(R.string.task_cancel)) { onDismiss() }
            }
        }
    }
    if (datePickerOpen) {
        TaskDatePickerDialog(
            initial = pickedDate,
            onPick = { date ->
                dueDate = date.toString()
                if (dueTime.isBlank()) dueTime = "09:00"
                error = null
            },
            onDismiss = { datePickerOpen = false },
        )
    }
    if (timePickerOpen) {
        TaskTimePickerDialog(
            initial = pickedTime,
            onPick = { time ->
                if (dueDate.isBlank()) dueDate = LocalDate.now().toString()
                dueTime = time.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()))
                error = null
            },
            onDismiss = { timePickerOpen = false },
        )
    }
}
