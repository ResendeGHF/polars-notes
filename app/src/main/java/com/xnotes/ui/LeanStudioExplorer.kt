package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.LeanFile
import com.xnotes.core.model.LeanProject
import com.xnotes.core.model.LeanStatus
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.Palette
import com.xnotes.ui.theme.toComposeColor

/** In-studio file clipboard for copying a `.lean` file between projects. */
internal data class LeanFileClipboard(val name: String, val source: String)

private data class FileTransferRequest(val index: Int, val move: Boolean)

/**
 * Explorer sidebar for the Lean studio: projects on top, the active project's files below, with
 * explicit new/import/rename/duplicate/copy/move/reorder/delete actions and a small file clipboard.
 */
@Composable
internal fun LeanExplorerPanel(
    editor: Editor,
    project: LeanProject,
    palette: Palette,
    clipboard: LeanFileClipboard?,
    onClipboardChange: (LeanFileClipboard?) -> Unit,
    onFlush: () -> Unit,
    onClose: (() -> Unit)?,
    onImportFile: () -> Unit,
    onShareProject: () -> Unit,
    onShareFile: (LeanFile) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val projects = editor.state.document.leanProjects
    val activeIndex = project.activeFile.coerceIn(0, project.files.lastIndex.coerceAtLeast(0))

    var newProjectOpen by remember { mutableStateOf(false) }
    var renameProjectOpen by remember(project.id) { mutableStateOf(false) }
    var newFileOpen by remember(project.id) { mutableStateOf(false) }
    var renameFileIndex by remember(project.id) { mutableStateOf<Int?>(null) }
    var deleteProjectOpen by remember(project.id) { mutableStateOf(false) }
    var deleteFileIndex by remember(project.id) { mutableStateOf<Int?>(null) }
    var transfer by remember { mutableStateOf<FileTransferRequest?>(null) }

    Column(
        modifier
            .background(palette.panel.toComposeColor())
            .border(1.dp, palette.border.toComposeColor()),
    ) {
        // Explorer heading.
        Row(
            Modifier.fillMaxWidth().height(38.dp).padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                stringResource(R.string.lean_explorer),
                color = palette.text.toComposeColor(),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (onClose != null) {
                Box(
                    Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)).clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(XnotesIcons.close, stringResource(R.string.lean_close), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(14.dp))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))

        // Primary creation actions.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExplorerActionButton(XnotesIcons.plus, stringResource(R.string.lean_new_project_title), palette) { newProjectOpen = true }
            ExplorerActionButton(XnotesIcons.file, stringResource(R.string.lean_new_file), palette) { newFileOpen = true }
            ExplorerActionButton(XnotesIcons.folder, stringResource(R.string.lean_import_file), palette) { onFlush(); onImportFile() }
            ExplorerActionButton(
                XnotesIcons.paste,
                stringResource(R.string.lean_paste_file),
                palette,
                enabled = clipboard != null,
            ) {
                val clip = clipboard ?: return@ExplorerActionButton
                onFlush()
                val added = editor.importLeanFile(project.id, clip.name, clip.source)
                if (added != null) {
                    editor.message = context.getString(R.string.lean_imported, added.name)
                    onClipboardChange(null)
                } else {
                    editor.message = context.getString(R.string.lean_import_failed)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))

        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            // Projects section.
            ExplorerSectionHeader(
                label = stringResource(R.string.lean_projects_section),
                count = projects.size,
                palette = palette,
            )
            for ((pi, p) in projects.withIndex()) {
                key(p.id) {
                    var menu by remember(p.id) { mutableStateOf(false) }
                    val selected = p.id == project.id
                    val status = LeanStatus.fromId(p.status)
                    Box {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 1.dp)
                                .height(34.dp).clip(RoundedCornerShape(7.dp))
                                .background(if (selected) palette.selectionBackground.toComposeColor() else Color.Transparent)
                                .clickable {
                                    if (!selected) {
                                        onFlush()
                                        editor.openLeanStudio(p.id)
                                    }
                                }
                                .padding(start = 8.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                if (selected) XnotesIcons.folder else XnotesIcons.file,
                                null,
                                tint = (if (selected) palette.selectionForeground else palette.textDim).toComposeColor(),
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                p.name,
                                color = (if (selected) palette.selectionForeground else palette.text).toComposeColor(),
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                Modifier.size(7.dp).clip(CircleShape)
                                    .background(statusColor(status, palette).toComposeColor()),
                            )
                            Box(
                                Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)).clickable { menu = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(XnotesIcons.more, stringResource(R.string.lean_project_actions), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(15.dp))
                            }
                        }
                        ExplorerMenu(menu, palette, onDismiss = { menu = false }) {
                            ExplorerMenuItem(stringResource(R.string.lean_open), XnotesIcons.folder, palette) {
                                menu = false
                                if (!selected) { onFlush(); editor.openLeanStudio(p.id) }
                            }
                            ExplorerMenuItem(stringResource(R.string.lean_new_file), XnotesIcons.plus, palette) {
                                menu = false
                                if (!selected) { onFlush(); editor.openLeanStudio(p.id) }
                                newFileOpen = true
                            }
                            ExplorerMenuItem(stringResource(R.string.lean_rename), XnotesIcons.rename, palette) {
                                menu = false
                                if (!selected) { onFlush(); editor.openLeanStudio(p.id) }
                                renameProjectOpen = true
                            }
                            ExplorerMenuItem(stringResource(R.string.lean_duplicate), XnotesIcons.copy, palette) {
                                menu = false
                                onFlush()
                                val copy = editor.duplicateLeanProject(p.id)
                                if (copy != null) editor.openLeanStudio(copy.id)
                            }
                            ExplorerMenuItem(stringResource(R.string.lean_move_up), XnotesIcons.arrowUp, palette, enabled = pi > 0) {
                                menu = false
                                editor.moveLeanProject(p.id, pi - 1)
                            }
                            ExplorerMenuItem(stringResource(R.string.lean_move_down), XnotesIcons.arrowDown, palette, enabled = pi < projects.lastIndex) {
                                menu = false
                                editor.moveLeanProject(p.id, pi + 1)
                            }
                            ExplorerMenuItem(stringResource(R.string.lean_share_project), XnotesIcons.share, palette) {
                                menu = false
                                if (selected) onFlush()
                                onShareProject()
                            }
                            ExplorerMenuItem(stringResource(R.string.lean_delete_project), XnotesIcons.trash, palette, danger = true) {
                                menu = false
                                if (!selected) { onFlush(); editor.openLeanStudio(p.id) }
                                deleteProjectOpen = true
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))
            // Active project's files.
            ExplorerSectionHeader(
                label = stringResource(R.string.lean_files_section),
                count = project.files.size,
                palette = palette,
            )
            for ((fi, f) in project.files.withIndex()) {
                key(fi, f.name) {
                    var menu by remember(fi, f.name) { mutableStateOf(false) }
                    val active = fi == activeIndex
                    Box {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 1.dp, bottom = 1.dp)
                                .height(34.dp).clip(RoundedCornerShape(7.dp))
                                .background(if (active) palette.selectionBackground.toComposeColor() else Color.Transparent)
                                .clickable {
                                    if (!active) {
                                        onFlush()
                                        editor.setLeanActiveFile(project.id, fi)
                                    }
                                }
                                .padding(start = 8.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                XnotesIcons.file,
                                null,
                                tint = (if (active) palette.selectionForeground else palette.textDim).toComposeColor(),
                                modifier = Modifier.size(15.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    f.name,
                                    color = (if (active) palette.selectionForeground else palette.text).toComposeColor(),
                                    fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    stringResource(R.string.lean_file_stats, f.source.count { it == '\n' } + 1, f.source.length),
                                    color = palette.textDim.toComposeColor(),
                                    fontSize = 9.5.sp,
                                    maxLines = 1,
                                )
                            }
                            Box(
                                Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)).clickable { menu = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(XnotesIcons.more, stringResource(R.string.lean_file_actions), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(15.dp))
                            }
                        }
                        ExplorerMenu(menu, palette, onDismiss = { menu = false }) {
                            if (!active) {
                                ExplorerMenuItem(stringResource(R.string.lean_open), XnotesIcons.file, palette) {
                                    menu = false
                                    onFlush()
                                    editor.setLeanActiveFile(project.id, fi)
                                }
                            }
                            ExplorerMenuItem(stringResource(R.string.lean_rename), XnotesIcons.rename, palette) {
                                menu = false
                                renameFileIndex = fi
                            }
                            ExplorerMenuItem(stringResource(R.string.lean_duplicate), XnotesIcons.copy, palette) {
                                menu = false
                                onFlush()
                                editor.duplicateLeanFile(project.id, fi)
                            }
                            ExplorerMenuItem(stringResource(R.string.lean_copy_file), XnotesIcons.copy, palette) {
                                menu = false
                                onFlush()
                                onClipboardChange(LeanFileClipboard(f.name, f.source))
                                editor.message = context.getString(R.string.lean_file_copied, f.name)
                            }
                            ExplorerMenuItem(stringResource(R.string.lean_move_up), XnotesIcons.arrowUp, palette, enabled = fi > 0) {
                                menu = false
                                onFlush()
                                editor.moveLeanFile(project.id, fi, fi - 1)
                            }
                            ExplorerMenuItem(stringResource(R.string.lean_move_down), XnotesIcons.arrowDown, palette, enabled = fi < project.files.lastIndex) {
                                menu = false
                                onFlush()
                                editor.moveLeanFile(project.id, fi, fi + 1)
                            }
                            ExplorerMenuItem(stringResource(R.string.lean_copy_to_project), XnotesIcons.copy, palette, enabled = projects.size > 1) {
                                menu = false
                                onFlush()
                                transfer = FileTransferRequest(fi, move = false)
                            }
                            ExplorerMenuItem(
                                stringResource(R.string.lean_move_to_project),
                                XnotesIcons.next,
                                palette,
                                enabled = projects.size > 1 && project.files.size > 1,
                            ) {
                                menu = false
                                onFlush()
                                transfer = FileTransferRequest(fi, move = true)
                            }
                            ExplorerMenuItem(stringResource(R.string.lean_share_file), XnotesIcons.share, palette) {
                                menu = false
                                onFlush()
                                onShareFile(f)
                            }
                            ExplorerMenuItem(stringResource(R.string.lean_delete), XnotesIcons.trash, palette, danger = true, enabled = project.files.size > 1) {
                                menu = false
                                deleteFileIndex = fi
                            }
                        }
                    }
                }
            }

            // Current file clipboard strip.
            clipboard?.let { clip ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.surface.toComposeColor())
                        .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(8.dp))
                        .padding(start = 8.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(XnotesIcons.paste, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(13.dp))
                    Text(
                        stringResource(R.string.lean_clipboard_file, clip.name),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).clickable { onClipboardChange(null) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(XnotesIcons.close, stringResource(R.string.lean_clear_clipboard), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(12.dp))
                    }
                }
            }
        }
    }

    if (newProjectOpen) {
        LeanPromptDialog(
            title = stringResource(R.string.lean_new_project_title),
            label = stringResource(R.string.lean_new_project_name),
            initial = "Untitled.lean",
            confirmLabel = stringResource(R.string.lean_create),
            palette = palette,
            onDismiss = { newProjectOpen = false },
            onConfirm = { name ->
                newProjectOpen = false
                onFlush()
                val created = editor.newLeanProject(name = name)
                if (created != null) editor.openLeanStudio(created.id)
            },
        )
    }
    if (renameProjectOpen) {
        LeanPromptDialog(
            title = stringResource(R.string.lean_rename_project_title),
            label = stringResource(R.string.lean_project_name),
            initial = project.name,
            confirmLabel = stringResource(R.string.lean_save),
            palette = palette,
            onDismiss = { renameProjectOpen = false },
            onConfirm = { name ->
                renameProjectOpen = false
                onFlush()
                editor.renameLeanProject(project.id, name)
            },
        )
    }
    if (newFileOpen) {
        LeanPromptDialog(
            title = stringResource(R.string.lean_new_file_title),
            label = stringResource(R.string.lean_new_file_name),
            initial = "Lemma.lean",
            confirmLabel = stringResource(R.string.lean_create),
            palette = palette,
            onDismiss = { newFileOpen = false },
            onConfirm = { name ->
                newFileOpen = false
                onFlush()
                editor.addLeanFile(project.id, name)
            },
        )
    }
    renameFileIndex?.let { index ->
        val file = project.files.getOrNull(index)
        if (file != null) {
            LeanPromptDialog(
                title = stringResource(R.string.lean_rename_file_title),
                label = stringResource(R.string.lean_new_file_name),
                initial = file.name,
                confirmLabel = stringResource(R.string.lean_save),
                palette = palette,
                onDismiss = { renameFileIndex = null },
                onConfirm = { name ->
                    renameFileIndex = null
                    onFlush()
                    editor.renameLeanFile(project.id, index, name)
                },
            )
        } else {
            renameFileIndex = null
        }
    }
    if (deleteProjectOpen) {
        AlertDialog(
            onDismissRequest = { deleteProjectOpen = false },
            title = { Text(stringResource(R.string.lean_delete_project)) },
            text = { Text(stringResource(R.string.lean_delete_project_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteProjectOpen = false
                    onFlush()
                    editor.deleteLeanProject(project.id)
                }) { Text(stringResource(R.string.lean_delete), color = palette.danger.toComposeColor()) }
            },
            dismissButton = {
                TextButton(onClick = { deleteProjectOpen = false }) { Text(stringResource(R.string.lean_cancel)) }
            },
        )
    }
    deleteFileIndex?.let { index ->
        val file = project.files.getOrNull(index)
        if (file != null) {
            AlertDialog(
                onDismissRequest = { deleteFileIndex = null },
                title = { Text(stringResource(R.string.lean_delete)) },
                text = { Text(stringResource(R.string.lean_delete_file_confirm, file.name)) },
                confirmButton = {
                    TextButton(onClick = {
                        deleteFileIndex = null
                        onFlush()
                        editor.deleteLeanFile(project.id, index)
                    }) { Text(stringResource(R.string.lean_delete), color = palette.danger.toComposeColor()) }
                },
                dismissButton = {
                    TextButton(onClick = { deleteFileIndex = null }) { Text(stringResource(R.string.lean_cancel)) }
                },
            )
        } else {
            deleteFileIndex = null
        }
    }
    transfer?.let { req ->
        val source = project.files.getOrNull(req.index)
        val targets = projects.filter { it.id != project.id }
        if (source == null || targets.isEmpty()) {
            transfer = null
        } else {
            AlertDialog(
                onDismissRequest = { transfer = null },
                title = {
                    Text(
                        stringResource(
                            if (req.move) R.string.lean_move_file_title else R.string.lean_copy_file_title,
                        ),
                    )
                },
                text = {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.lean_choose_project), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                        Text(source.name, color = palette.text.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        for (target in targets) {
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                    .background(palette.surface.toComposeColor())
                                    .clickable {
                                        transfer = null
                                        onFlush()
                                        if (req.move) {
                                            val ok = editor.moveLeanFileToProject(project.id, req.index, target.id)
                                            editor.message = if (ok) context.getString(R.string.lean_file_moved_to, source.name, target.name)
                                            else context.getString(R.string.lean_file_move_failed)
                                        } else {
                                            val copy = editor.copyLeanFileToProject(project.id, req.index, target.id)
                                            editor.message = if (copy != null) context.getString(R.string.lean_file_copied_to, source.name, target.name)
                                            else context.getString(R.string.lean_file_move_failed)
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(XnotesIcons.folder, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(16.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(target.name, color = palette.text.toComposeColor(), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        stringResource(R.string.lean_file_count, target.files.size),
                                        color = palette.textDim.toComposeColor(),
                                        fontSize = 10.sp,
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { transfer = null }) { Text(stringResource(R.string.lean_cancel)) }
                },
            )
        }
    }
}

@Composable
private fun ExplorerSectionHeader(label: String, count: Int, palette: Palette) {
    Row(
        Modifier.fillMaxWidth().height(28.dp).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, color = palette.textDim.toComposeColor(), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
        Text(count.toString(), color = palette.textDim.toComposeColor(), fontSize = 9.5.sp)
    }
}

@Composable
private fun ExplorerActionButton(
    icon: ImageVector,
    label: String,
    palette: Palette,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val fg = (if (enabled) palette.text else palette.disabled).toComposeColor()
    Row(
        Modifier.height(28.dp).clip(RoundedCornerShape(7.dp))
            .background(palette.surface.toComposeColor())
            .border(1.dp, palette.border.toComposeColor().copy(alpha = if (enabled) 1f else 0.45f), RoundedCornerShape(7.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, tint = if (enabled) palette.textDim.toComposeColor() else fg, modifier = Modifier.size(13.dp))
        Text(label, color = fg, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
private fun ExplorerMenu(
    expanded: Boolean,
    palette: Palette,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.medium,
        containerColor = palette.menuBg.toComposeColor(),
        border = androidx.compose.foundation.BorderStroke(1.dp, palette.border.toComposeColor()),
    ) {
        Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides palette.text.toComposeColor(),
            ) { content() }
        }
    }
}

@Composable
private fun ExplorerMenuItem(
    label: String,
    icon: ImageVector,
    palette: Palette,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = when {
        !enabled -> palette.disabled
        danger -> palette.danger
        else -> palette.text
    }.toComposeColor()
    DropdownMenuItem(
        text = { Text(label, color = tint, fontSize = 12.5.sp, maxLines = 1) },
        leadingIcon = { Icon(icon, null, tint = tint, modifier = Modifier.size(15.dp)) },
        enabled = enabled,
        onClick = onClick,
        modifier = Modifier.heightIn(min = 36.dp),
    )
}

@Composable
private fun LeanPromptDialog(
    title: String,
    label: String,
    initial: String,
    confirmLabel: String,
    palette: Palette,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(label, color = palette.textDim.toComposeColor(), fontSize = 11.5.sp)
                LeanDialogTextField(
                    value = text,
                    onValueChange = { text = it.take(120) },
                    placeholder = label,
                    palette = palette,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.trim().isNotEmpty(),
                onClick = { onConfirm(text.trim()) },
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.lean_cancel)) }
        },
    )
}
