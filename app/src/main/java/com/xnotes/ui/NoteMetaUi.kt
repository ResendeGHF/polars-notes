package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.NoteMeta
import com.xnotes.core.tasks.TaskRecord
import com.xnotes.core.tasks.TaskScope
import com.xnotes.tasks.TaskStore
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import kotlinx.coroutines.launch
import java.util.UUID
import com.xnotes.ui.theme.toComposeColor

/** The abstract and keywords blocks shared by Preview and the Info card. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoteMetaContent(meta: NoteMeta, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.note_abstract),
            color = palette.textDim.toComposeColor(),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.3.sp,
        )
        if (meta.abstractText.isBlank()) {
            Text(
                stringResource(R.string.note_abstract_empty),
                color = palette.textDim.toComposeColor(),
                fontSize = 13.sp,
            )
        } else {
            SelectionContainer {
                Text(
                    meta.abstractText,
                    color = palette.text.toComposeColor(),
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.note_keywords),
            color = palette.textDim.toComposeColor(),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.3.sp,
        )
        if (meta.keywords.isEmpty()) {
            Text(
                stringResource(R.string.note_keywords_empty),
                color = palette.textDim.toComposeColor(),
                fontSize = 13.sp,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (keyword in meta.keywords) {
                    val shape = MaterialTheme.shapes.small
                    Text(
                        keyword,
                        color = palette.accent.toComposeColor(),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(shape)
                            .background(palette.surface.toComposeColor())
                            .border(1.dp, palette.border.toComposeColor(), shape)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

/** The one modal for both fields, opened by every "Set Abstract" button. */
@Composable
internal fun NoteMetaDialog(initial: NoteMeta, noteId: String? = null, noteTitle: String? = null, onDismiss: () -> Unit, onSave: (NoteMeta) -> Unit) {
    val palette = LocalPalette.current
    var abstractText by remember { mutableStateOf(initial.abstractText) }
    var keywords by remember { mutableStateOf(NoteMeta.keywordsToInput(initial.keywords)) }
    val save = { onSave(NoteMeta(abstractText, NoteMeta.keywordsFromInput(keywords)).normalized()) }
    SheetDialog(
        title = stringResource(R.string.note_meta_title),
        onDismiss = onDismiss,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), onClick = onDismiss)
                DialogButton(stringResource(R.string.save), kind = ButtonKind.CONFIRM, onClick = save)
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DialogField(
                value = abstractText,
                onValueChange = { abstractText = it },
                label = stringResource(R.string.note_abstract),
                placeholder = stringResource(R.string.note_abstract_hint),
                lines = 4,
                onEscape = onDismiss,
            )
            DialogField(
                value = keywords,
                onValueChange = { keywords = it },
                label = stringResource(R.string.note_keywords),
                placeholder = stringResource(R.string.note_keywords_hint),
                lines = 2,
                onEscape = onDismiss,
            )
            Text(
                stringResource(R.string.note_keywords_help),
                color = palette.textDim.toComposeColor(),
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 10.dp),
            )
            FileTodosSection(noteId, noteTitle)
        }
    }
}

/** File-level TODOs stored in the folder's metadata sidecar; checking/editing here updates the Dashboard too. */
@Composable
internal fun FileTodosSection(noteId: String?, noteTitle: String? = null, modifier: Modifier = Modifier) {
    if (noteId == null) return
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val all by TaskStore.tasks.collectAsState()
    // Legacy tasks may still carry a URI; compare against the stable id first.
    val legacyUri = remember(noteId) { noteId.takeIf { it.contains("://") } }
    val tasks = remember(all, noteId, legacyUri) {
        all.filter { (it.noteId == noteId || (legacyUri != null && it.noteId == legacyUri)) && (it.scope == TaskScope.FILE || it.scope == TaskScope.GLOBAL) }
            .sortedWith(compareBy<TaskRecord> { it.completed }.thenBy { it.dueAt ?: Long.MAX_VALUE }.thenBy { it.priority.rank })
    }
    var draft by remember(noteId) { mutableStateOf("") }
    var editingTask by remember { mutableStateOf<TaskRecord?>(null) }
    var deleteConfirm by remember { mutableStateOf<TaskRecord?>(null) }
    val shownTitle = noteTitle?.takeIf { it.isNotBlank() } ?: "Note"

    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HorizontalDivider(color = palette.border.toComposeColor())
        Text(
            stringResource(R.string.task_current_note) + " · TODOs",
            color = palette.textDim.toComposeColor(),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.3.sp,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.task_quick_add_hint), fontSize = 11.5.sp) },
            )
            DictationMicButton(onText = { t -> draft = (draft + " " + t).trim() })
            PrefTextButton(stringResource(R.string.task_add)) {
                val clean = draft.trim()
                if (clean.isEmpty()) return@PrefTextButton
                val now = System.currentTimeMillis()
                val task = TaskRecord(
                    id = "task_" + UUID.randomUUID().toString(),
                    title = clean.take(TaskRecord.MAX_TITLE),
                    scope = TaskScope.FILE,
                    noteId = noteId,
                    noteTitle = shownTitle,
                    createdAt = now,
                    updatedAt = now,
                ).normalized()
                draft = ""
                scope.launch { TaskStore.upsert(task, mirrorNote = true, touch = true) }
            }
        }
        if (tasks.isEmpty()) {
            Text(stringResource(R.string.task_empty), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
        } else {
            tasks.forEach { task ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = task.completed,
                        onCheckedChange = { done -> scope.launch { TaskStore.toggleCompleted(task.id, done) } },
                    )
                    Text(
                        task.title.ifBlank { "Untitled" },
                        color = palette.text.toComposeColor(),
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { editingTask = task }, modifier = Modifier.size(34.dp)) {
                        Icon(XnotesIcons.edit, stringResource(R.string.task_composer_edit), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = { deleteConfirm = task }, modifier = Modifier.size(34.dp)) {
                        Icon(XnotesIcons.trash, stringResource(R.string.task_delete), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
                    }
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

/** The whole metadata card: Info rows first, then Abstract and Keywords (just below it). */
@Composable
internal fun NoteInfoDialog(
    b: ExplorerBody,
    e: BrowseEntry,
    onDismiss: () -> Unit,
    onEditMeta: () -> Unit,
    noteId: String? = null,
    noteTitle: String? = null,
) {
    val palette = LocalPalette.current
    val kind = b.kind(e)
    val pages = b.pages(e).takeIf { it > 0 && (kind == EntryKind.NOTE || kind == EntryKind.PDF) }
    val rows = listOfNotNull(
        stringResource(R.string.file_info_name) to e.name,
        stringResource(R.string.group_kind) to kindLabel(kind),
        pages?.let { stringResource(R.string.pages) to "$it" },
        stringResource(R.string.sort_size) to formatSize(e.size),
        e.created.takeIf { it > 0 }?.let { stringResource(R.string.sort_created) to formatFull(b.words, it, b.clock24, b.zone) },
        e.modified.takeIf { it > 0 }?.let { stringResource(R.string.sort_modified) to formatFull(b.words, it, b.clock24, b.zone) },
        stringResource(R.string.file_info_location) to readablePath(e.documentUri),
    )
    SheetDialog(
        title = stringResource(R.string.file_info),
        onDismiss = onDismiss,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.close), onClick = onDismiss)
                DialogButton(stringResource(R.string.set_abstract), kind = ButtonKind.CONFIRM, onClick = onEditMeta)
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((label, value) in rows) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(label, color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                    Text(value, color = palette.text.toComposeColor(), fontSize = 14.sp)
                }
            }
            HorizontalDivider(color = palette.border.toComposeColor())
            NoteMetaContent(NoteMeta(e.abstractText, e.keywords))
            FileTodosSection(noteId, noteTitle)
        }
    }
}

/** A stored file's path as the device's file managers show it, for shared storage; the provider's own id otherwise. */
internal fun readablePath(documentUri: String): String {
    val uri = android.net.Uri.parse(documentUri)
    val id = runCatching { android.provider.DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return documentUri
    if (uri.authority != "com.android.externalstorage.documents") return id
    val volume = id.substringBefore(':')
    val base = if (volume == "primary") "/storage/emulated/0" else "/storage/$volume"
    return "$base/${id.substringAfter(':', "")}"
}
