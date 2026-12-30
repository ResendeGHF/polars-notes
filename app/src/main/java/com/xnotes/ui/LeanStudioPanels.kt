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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.LeanFile
import com.xnotes.core.model.LeanProject
import com.xnotes.platform.LeanBackend
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.Palette
import com.xnotes.ui.theme.toComposeColor

/** Manage Lean projects/files: rename, duplicate, delete, import/export and switch files. */
@Composable
internal fun LeanFileManagerDialog(
    editor: Editor,
    project: LeanProject,
    palette: Palette,
    onFlush: () -> Unit,
    onDismiss: () -> Unit,
    onNewProject: () -> Unit,
    onShareProject: () -> Unit,
    onShareActiveFile: (LeanFile) -> Unit,
    onImportFile: () -> Unit,
) {
    var projectName by remember(project.id) { mutableStateOf(project.name) }
    var renamingFile by remember(project.id) { mutableStateOf<Int?>(null) }
    var renameText by remember(project.id) { mutableStateOf("") }
    var creatingFile by remember(project.id) { mutableStateOf(false) }
    var newFileText by remember(project.id) { mutableStateOf("") }
    var confirmDeleteProject by remember(project.id) { mutableStateOf(false) }
    var confirmDeleteFile by remember(project.id) { mutableStateOf<Int?>(null) }
    val activeIndex = project.activeFile.coerceIn(0, project.files.lastIndex.coerceAtLeast(0))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lean_file_manager_title)) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.lean_project_name), color = palette.textDim.toComposeColor(), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LeanDialogTextField(
                        value = projectName,
                        onValueChange = { projectName = it.take(80) },
                        placeholder = stringResource(R.string.lean_project_name),
                        palette = palette,
                        modifier = Modifier.weight(1f),
                    )
                    LeanDialogAction(
                        label = stringResource(R.string.lean_rename),
                        palette = palette,
                        enabled = projectName.trim().isNotEmpty() && projectName.trim() != project.name,
                    ) {
                        onFlush()
                        if (editor.renameLeanProject(project.id, projectName)) {
                            projectName = editor.leanProject(project.id)?.name ?: projectName.trim()
                        }
                    }
                }

                Text(stringResource(R.string.lean_project_actions), color = palette.textDim.toComposeColor(), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LeanDialogAction(stringResource(R.string.lean_new_project), palette) {
                        onFlush()
                        onNewProject()
                    }
                    LeanDialogAction(stringResource(R.string.lean_duplicate), palette) {
                        onFlush()
                        val copy = editor.duplicateLeanProject(project.id)
                        if (copy != null) {
                            editor.openLeanStudio(copy.id)
                            onDismiss()
                        }
                    }
                    LeanDialogAction(stringResource(R.string.lean_import_file), palette) {
                        onFlush()
                        onImportFile()
                    }
                    LeanDialogAction(stringResource(R.string.lean_share_file), palette) {
                        onFlush()
                        onShareActiveFile(project.activeFile())
                    }
                    LeanDialogAction(stringResource(R.string.lean_share_project), palette) {
                        onFlush()
                        onShareProject()
                    }
                    LeanDialogAction(stringResource(R.string.lean_delete_project), palette, danger = true) {
                        confirmDeleteProject = true
                    }
                }
                if (confirmDeleteProject) {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(palette.surface.toComposeColor())
                            .border(1.dp, palette.danger.toComposeColor().copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(stringResource(R.string.lean_delete_project_confirm), color = palette.text.toComposeColor(), fontSize = 12.sp, lineHeight = 16.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LeanDialogAction(stringResource(R.string.lean_delete), palette, danger = true) {
                                onFlush()
                                editor.deleteLeanProject(project.id)
                                onDismiss()
                            }
                            LeanDialogAction(stringResource(R.string.lean_cancel), palette) { confirmDeleteProject = false }
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.lean_file_section, project.files.size),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    LeanDialogAction(stringResource(R.string.lean_new_file), palette) {
                        creatingFile = !creatingFile
                        confirmDeleteFile = null
                    }
                }
                if (creatingFile) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LeanDialogTextField(
                            value = newFileText,
                            onValueChange = { newFileText = it.take(96) },
                            placeholder = stringResource(R.string.lean_new_file_name),
                            palette = palette,
                            modifier = Modifier.weight(1f),
                        )
                        LeanDialogAction(
                            label = stringResource(R.string.lean_create),
                            palette = palette,
                            enabled = newFileText.trim().isNotEmpty(),
                        ) {
                            onFlush()
                            val added = editor.addLeanFile(project.id, newFileText)
                            if (added != null) {
                                newFileText = ""
                                creatingFile = false
                            }
                        }
                    }
                }
                for (index in project.files.indices) {
                    val file = project.files[index]
                    val active = index == activeIndex
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background((if (active) palette.selectionBackground else palette.surface).toComposeColor())
                            .border(
                                1.dp,
                                (if (active) palette.accent else palette.border).toComposeColor().copy(alpha = if (active) 0.65f else 1f),
                                RoundedCornerShape(8.dp),
                            )
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (renamingFile == index) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                LeanDialogTextField(
                                    value = renameText,
                                    onValueChange = { renameText = it.take(96) },
                                    placeholder = stringResource(R.string.lean_new_file_name),
                                    palette = palette,
                                    modifier = Modifier.weight(1f),
                                )
                                LeanDialogAction(
                                    label = stringResource(R.string.lean_save),
                                    palette = palette,
                                    enabled = renameText.trim().isNotEmpty(),
                                ) {
                                    onFlush()
                                    if (editor.renameLeanFile(project.id, index, renameText)) renamingFile = null
                                }
                                LeanDialogAction(stringResource(R.string.lean_cancel), palette) { renamingFile = null }
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(XnotesIcons.file, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        file.name,
                                        color = if (active) palette.selectionForeground.toComposeColor() else palette.text.toComposeColor(),
                                        fontSize = 12.5.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        stringResource(R.string.lean_file_stats, file.source.count { it == '\n' } + 1, file.source.length),
                                        color = palette.textDim.toComposeColor(),
                                        fontSize = 10.sp,
                                    )
                                }
                                if (active) {
                                    Text(
                                        stringResource(R.string.lean_active),
                                        color = palette.accent.toComposeColor(),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                if (!active) {
                                    LeanDialogAction(stringResource(R.string.lean_open), palette) {
                                        onFlush()
                                        editor.setLeanActiveFile(project.id, index)
                                        confirmDeleteFile = null
                                    }
                                }
                                LeanDialogAction(stringResource(R.string.lean_rename), palette) {
                                    renamingFile = index
                                    renameText = file.name
                                    confirmDeleteFile = null
                                }
                                LeanDialogAction(stringResource(R.string.lean_duplicate), palette) {
                                    onFlush()
                                    editor.duplicateLeanFile(project.id, index)
                                    confirmDeleteFile = null
                                }
                                LeanDialogAction(
                                    label = stringResource(R.string.lean_delete),
                                    palette = palette,
                                    enabled = project.files.size > 1,
                                    danger = true,
                                ) {
                                    confirmDeleteFile = if (confirmDeleteFile == index) null else index
                                }
                            }
                            if (confirmDeleteFile == index) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        stringResource(R.string.lean_delete_file_confirm, file.name),
                                        color = palette.danger.toComposeColor(),
                                        fontSize = 11.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    LeanDialogAction(stringResource(R.string.lean_delete), palette, danger = true) {
                                        onFlush()
                                        editor.deleteLeanFile(project.id, index)
                                        confirmDeleteFile = null
                                        renamingFile = null
                                    }
                                    LeanDialogAction(stringResource(R.string.lean_cancel), palette) { confirmDeleteFile = null }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.lean_done)) }
        },
    )
}

/** Backend tier settings: offline, companion wss/loopback forward, or Termux/proot on-device. */
@Composable
internal fun LeanBackendDialog(
    currentUrl: String,
    currentMode: String,
    localRuntimeAvailable: Boolean,
    localRuntimeReason: String?,
    palette: Palette,
    onDisconnect: () -> Unit,
    onApply: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var url by remember { mutableStateOf(LeanBackend.normalizeEndpoint(currentUrl)) }
    var mode by remember {
        mutableStateOf(
            if (LeanBackend.normalizeEndpoint(currentUrl).isEmpty()) {
                if (LeanBackend.sanitizeMode(currentMode) == LeanBackend.MODE_ON_DEVICE) LeanBackend.MODE_ON_DEVICE
                else LeanBackend.MODE_OFFLINE
            } else {
                LeanBackend.sanitizeMode(currentMode).takeIf { it != LeanBackend.MODE_OFFLINE }
                    ?: LeanBackend.modeFor(currentUrl, "")
            },
        )
    }
    val error = LeanBackend.validationError(url)
    val normalized = LeanBackend.normalizeEndpoint(url)
    val valid = error == null &&
        !(mode == LeanBackend.MODE_ON_DEVICE && normalized.isEmpty() && !localRuntimeAvailable)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lean_backend_title)) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.lean_backend_subtitle), color = palette.textDim.toComposeColor(), fontSize = 11.5.sp, lineHeight = 16.sp)

                BackendModeCard(
                    title = stringResource(R.string.lean_backend_offline),
                    hint = stringResource(R.string.lean_backend_offline_hint),
                    selected = mode == LeanBackend.MODE_OFFLINE,
                    palette = palette,
                ) {
                    mode = LeanBackend.MODE_OFFLINE
                    url = ""
                }

                BackendModeCard(
                    title = stringResource(R.string.lean_backend_companion),
                    hint = stringResource(R.string.lean_backend_companion_hint),
                    selected = mode == LeanBackend.MODE_COMPANION,
                    palette = palette,
                ) {
                    mode = LeanBackend.MODE_COMPANION
                    if (url.isBlank()) url = "wss://your-lean-server.example/websocket/mathlib"
                }
                if (mode == LeanBackend.MODE_COMPANION) {
                    BackendSteps(
                        text = stringResource(R.string.lean_backend_companion_steps),
                        palette = palette,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        LeanDialogAction(stringResource(R.string.lean_backend_use_companion), palette) {
                            url = LeanBackend.LOCAL_FORWARD_URL
                        }
                    }
                    Text(
                        stringResource(R.string.lean_backend_lean4web_hint),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                    )
                }

                BackendModeCard(
                    title = stringResource(R.string.lean_backend_ondevice),
                    hint = stringResource(R.string.lean_backend_ondevice_hint),
                    selected = mode == LeanBackend.MODE_ON_DEVICE,
                    palette = palette,
                ) {
                    mode = LeanBackend.MODE_ON_DEVICE
                    if (localRuntimeAvailable) {
                        if (url.isNotBlank() && !LeanBackend.isLoopback(url)) url = ""
                    } else if (url.isBlank() || !LeanBackend.isLoopback(url)) {
                        url = LeanBackend.ON_DEVICE_URL
                    }
                }
                if (mode == LeanBackend.MODE_ON_DEVICE) {
                    if (localRuntimeAvailable) {
                        Text(
                            stringResource(R.string.lean_local_runtime_ready),
                            color = palette.accent.toComposeColor(),
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp,
                        )
                    } else {
                        Text(
                            stringResource(R.string.lean_local_runtime_missing, localRuntimeReason ?: "runtime unavailable"),
                            color = palette.danger.toComposeColor(),
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        LeanDialogAction(
                            label = stringResource(R.string.lean_local_runtime_use),
                            palette = palette,
                            enabled = localRuntimeAvailable,
                        ) { url = "" }
                        LeanDialogAction(stringResource(R.string.lean_backend_use_ondevice), palette) {
                            url = LeanBackend.ON_DEVICE_URL
                        }
                    }
                    if (url.isNotBlank() || !localRuntimeAvailable) {
                        BackendSteps(text = stringResource(R.string.lean_backend_ondevice_steps), palette = palette)
                    }
                    Text(
                        stringResource(R.string.lean_backend_hybrid_hint),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                    )
                }

                Text(stringResource(R.string.lean_backend_url), color = palette.textDim.toComposeColor(), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                LeanDialogTextField(
                    value = url,
                    onValueChange = { next ->
                        url = next.take(2048)
                        if (url.isBlank()) {
                            if (mode != LeanBackend.MODE_ON_DEVICE) mode = LeanBackend.MODE_OFFLINE
                        } else if (mode == LeanBackend.MODE_OFFLINE) {
                            mode = LeanBackend.modeFor(url, "")
                        }
                    },
                    placeholder = stringResource(
                        if (mode == LeanBackend.MODE_ON_DEVICE && localRuntimeAvailable) R.string.lean_server_local_placeholder
                        else R.string.lean_server_url,
                    ),
                    palette = palette,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(error, color = palette.danger.toComposeColor(), fontSize = 10.5.sp, lineHeight = 14.sp)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (normalized.isNotEmpty()) {
                    TextButton(onClick = {
                        onDisconnect()
                        onDismiss()
                    }) { Text(stringResource(R.string.lean_backend_clear)) }
                }
                TextButton(
                    enabled = valid,
                    onClick = {
                        val appliedMode = when {
                            normalized.isEmpty() -> if (mode == LeanBackend.MODE_ON_DEVICE) LeanBackend.MODE_ON_DEVICE else LeanBackend.MODE_OFFLINE
                            else -> mode
                        }
                        onApply(if (normalized.isEmpty()) "" else normalized, appliedMode)
                        onDismiss()
                    },
                ) { Text(stringResource(R.string.lean_backend_apply)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.lean_cancel)) }
        },
    )
}

@Composable
private fun BackendModeCard(
    title: String,
    hint: String,
    selected: Boolean,
    palette: Palette,
    onClick: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background((if (selected) palette.selectionBackground else palette.surface).toComposeColor())
            .border(
                1.dp,
                (if (selected) palette.accent else palette.border).toComposeColor().copy(alpha = if (selected) 0.75f else 1f),
                RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.size(8.dp).clip(RoundedCornerShape(4.dp))
                    .background((if (selected) palette.accent else palette.textDim).toComposeColor()),
            )
            Text(
                title,
                color = if (selected) palette.selectionForeground.toComposeColor() else palette.text.toComposeColor(),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(hint, color = palette.textDim.toComposeColor(), fontSize = 10.5.sp, lineHeight = 14.sp)
    }
}

@Composable
private fun BackendSteps(text: String, palette: Palette) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).background(palette.paper.toComposeColor())
            .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(7.dp)).padding(8.dp),
    ) {
        Text(
            text,
            color = palette.text.toComposeColor(),
            fontSize = 10.5.sp,
            lineHeight = 15.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun LeanDialogTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    palette: Palette,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier.height(36.dp).clip(RoundedCornerShape(8.dp))
            .background(palette.surface.toComposeColor())
            .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = palette.text.toComposeColor(), fontSize = 12.sp),
            cursorBrush = SolidColor(palette.accent.toComposeColor()),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(placeholder, color = palette.textDim.toComposeColor(), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                inner()
            },
        )
    }
}

@Composable
private fun LeanDialogAction(
    label: String,
    palette: Palette,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val fg = when {
        !enabled -> palette.disabled
        danger -> palette.danger
        else -> palette.text
    }
    Box(
        Modifier.height(28.dp).clip(RoundedCornerShape(8.dp))
            .background((if (danger) palette.surface else palette.panel).toComposeColor())
            .border(1.dp, (if (danger && enabled) palette.danger else palette.border).toComposeColor().copy(alpha = if (enabled) 1f else 0.45f), RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = fg.toComposeColor(), fontSize = 10.5.sp, maxLines = 1)
    }
}
