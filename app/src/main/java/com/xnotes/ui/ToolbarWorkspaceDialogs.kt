package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.Rgba
import com.xnotes.core.tools.ToolbarContext
import com.xnotes.core.tools.ToolbarTransferDraft
import com.xnotes.core.tools.ToolbarWorkspace
import com.xnotes.settings.ToolbarLook
import com.xnotes.settings.ToolbarWorkspacePreset
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/** Review the destination as it will look, including existing toolbars and omitted tools. */
@Composable
internal fun ToolbarCopyDialog(
    targetLabel: String,
    candidate: ToolbarWorkspace,
    draft: ToolbarTransferDraft,
    look: ToolbarLook,
    colors: List<Rgba>,
    activeColorIndex: Int,
    surface: ToolbarPreviewSurface,
    sharedCanvasWillDisable: Boolean,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    SheetDialog(
        title = "Copy toolbar to $targetLabel",
        onDismiss = onDismiss,
        width = 440.dp,
        gap = 10.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), onClick = onDismiss)
                DialogButton(
                    "Copy toolbar",
                    kind = ButtonKind.CONFIRM,
                    enabled = draft.retainedCount > 0,
                    onClick = onCopy,
                )
            }
        },
    ) {
        Text(
            "Preview in $targetLabel · ${draft.retainedCount} of ${draft.retainedCount + draft.omitted.size} tools compatible",
            color = palette.textDim.toComposeColor(), fontSize = 12.5.sp, lineHeight = 17.sp,
        )
        ToolbarWorkspacePreview(
            workspace = candidate,
            look = look,
            selectedId = draft.bar.id,
            selectedEntry = null,
            colors = colors,
            activeColorIndex = activeColorIndex,
            pageNumber = 1,
            pageCount = 1,
            zoomLabel = "100%",
            titleLabel = targetLabel,
            onSelectBar = {},
            onSelectEntry = { _, _, _ -> },
            onMoveBar = { _, _ -> },
            surface = surface,
            heightLimit = 230.dp,
            readOnly = true,
        )
        if (draft.omitted.isNotEmpty()) {
            NoticeCard(
                title = "Not available in $targetLabel (${draft.omitted.size})",
                text = draft.omitted.joinToString { it.id.replace('_', ' ') },
            )
        } else {
            Text("All tools are compatible.", color = palette.textDim.toComposeColor(), fontSize = 12.5.sp)
        }
        if (sharedCanvasWillDisable) {
            NoticeCard(
                title = "Polars Canvas becomes independent",
                text = "Polars Canvas currently uses the Polars Notes toolbar. Copying here gives Canvas its own toolbar.",
            )
        }
        Text(
            "The toolbar's size, sections, spacing and alignment are preserved.",
            color = palette.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 17.sp,
        )
    }
}

@Composable
private fun NoticeCard(title: String, text: String) {
    val palette = LocalPalette.current
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
            .background(panelColors().raised).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(title, color = palette.accent.toComposeColor(), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
        Text(text, color = palette.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 16.sp)
    }
}

/** A compact library with saved profiles and built-in layouts in separate sections. */
@Composable
internal fun ToolbarPresetsDialog(
    presets: List<ToolbarWorkspacePreset>,
    templates: List<ToolbarWorkspacePreset>,
    statusMessage: String?,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onUseTemplate: (ToolbarWorkspacePreset) -> Unit,
    onSave: (String) -> Boolean,
    onRestore: (ToolbarWorkspacePreset) -> Unit,
    onDelete: (String) -> Unit,
    onExportOne: (ToolbarWorkspacePreset) -> Unit,
    onExportCurrent: () -> Unit,
    onExportAll: () -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    var saving by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    SheetDialog(
        title = "Workspaces",
        onDismiss = onDismiss,
        width = 440.dp,
        gap = 10.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.close), onClick = onDismiss)
            }
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PanelChip("My workspace" + if (presets.size == 1) "" else "s", selected = selectedTab == 0) { onSelectTab(0) }
            PanelChip("Templates", selected = selectedTab == 1) { onSelectTab(1) }
        }
        statusMessage?.let {
            Text(it, color = palette.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 16.sp)
        }
        if (selectedTab == 0) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PanelChip("Save current", icon = XnotesIcons.plus, selected = saving) {
                    saving = !saving
                    error = null
                }
                PanelChip("Import", icon = XnotesIcons.importDoc) { onImport() }
                PanelChip("Export current", icon = XnotesIcons.exportDoc) { onExportCurrent() }
                if (presets.isNotEmpty()) {
                    PanelChip("Export all", icon = XnotesIcons.exportDoc) { onExportAll() }
                }
            }
            if (saving) {
                PanelCard(padding = PaddingValues(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Save workspace", color = palette.accent.toComposeColor(), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it.take(48); error = null },
                            label = { Text("Workspace name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            DialogButton("Save", kind = ButtonKind.CONFIRM, enabled = name.isNotBlank()) {
                                if (onSave(name)) {
                                    saving = false
                                    name = ""
                                    error = null
                                } else error = "Use a different name (limit of 20 workspaces)."
                            }
                            DialogButton(stringResource(R.string.cancel)) { saving = false; error = null }
                        }
                        error?.let { Text(it, color = palette.danger.toComposeColor(), fontSize = 12.sp) }
                    }
                }
            }
            if (presets.isEmpty() && !saving) {
                Text(
                    "No saved workspaces yet. Save the current layout to reuse it across devices or before experimenting.",
                    color = palette.textDim.toComposeColor(), fontSize = 12.5.sp, lineHeight = 17.sp,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            presets.forEach { preset ->
                val cardShape = MaterialTheme.shapes.small
                Column(
                    Modifier.fillMaxWidth().clip(cardShape)
                        .background(panelColors().card)
                        .border(1.dp, palette.border.toComposeColor(), cardShape)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(preset.name, style = MaterialTheme.typography.titleSmall, color = palette.text.toComposeColor(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${preset.workspaces.note.bars.size} Notes toolbar${if (preset.workspaces.note.bars.size == 1) "" else "s"} · ${preset.workspaces.canvas.bars.size} Canvas toolbar${if (preset.workspaces.canvas.bars.size == 1) "" else "s"}",
                                style = MaterialTheme.typography.bodySmall, color = palette.textDim.toComposeColor(),
                            )
                        }
                        PanelChip("Preview", icon = XnotesIcons.eye, selected = false) { onRestore(preset) }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        PanelChip("Export", icon = XnotesIcons.exportDoc) { onExportOne(preset) }
                        PanelChip("Delete", icon = XnotesIcons.trash) { pendingDelete = if (pendingDelete == preset.id) null else preset.id }
                    }
                    if (pendingDelete == preset.id) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Delete this saved workspace?", color = palette.textDim.toComposeColor(), fontSize = 12.sp, modifier = Modifier.weight(1f))
                            DialogButton("Delete", kind = ButtonKind.DESTROY) { onDelete(preset.id); pendingDelete = null }
                            DialogButton(stringResource(R.string.cancel)) { pendingDelete = null }
                        }
                    }
                }
            }
        } else {
            templates.forEach { template ->
                val cardShape = MaterialTheme.shapes.small
                Row(
                    Modifier.fillMaxWidth().clip(cardShape)
                        .background(panelColors().card)
                        .border(1.dp, palette.border.toComposeColor(), cardShape)
                        .clickable { onUseTemplate(template) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(template.name, style = MaterialTheme.typography.titleSmall, color = palette.text.toComposeColor())
                        Text(
                            workspaceTemplateDescription(template.id),
                            style = MaterialTheme.typography.bodySmall, color = palette.textDim.toComposeColor(), lineHeight = 16.sp,
                        )
                    }
                    Icon(XnotesIcons.chevronRight, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

private fun workspaceTemplateDescription(id: String): String = when (id) {
    "builtin-original" -> "Default Polars Notes and Canvas toolbars, to restart a customization."
    "builtin-focus" -> "A single compact bottom toolbar for distraction-free writing."
    "builtin-study" -> "Top navigation with writing on a separate bottom toolbar."
    "builtin-pdf" -> "Document navigation on top, annotation tools on the right."
    "builtin-drawing" -> "Strokes arranged in two lanes, a colour palette, and actions on top."
    "builtin-markup" -> "Bottom markup case with separate document controls."
    "builtin-complete" -> "All main actions on top, aligned to Start, Center and End."
    "builtin-two-rows" -> "Tools in two bottom lanes with navigation on top."
    else -> "Another Polars toolbar arrangement."
}

/** Preview both profiles before replacing the live workspace with a saved or built-in layout. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ToolbarPresetPreviewDialog(
    preset: ToolbarWorkspacePreset,
    canvasInitially: Boolean,
    surfaceFor: (Boolean) -> ToolbarPreviewSurface,
    onApply: (ToolbarContext?) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    var canvasPreview by remember(preset.id) { mutableStateOf(canvasInitially) }
    var applyBoth by remember(preset.id) { mutableStateOf(false) }
    val context = if (canvasPreview) ToolbarContext.CANVAS else ToolbarContext.NOTE
    val workspace = preset.workspaces.forContext(context)
    SheetDialog(
        title = preset.name,
        onDismiss = onDismiss,
        width = 440.dp,
        gap = 10.dp,
        foot = {
            DialogButtons {
                DialogButton("Back to list", onClick = onDismiss)
                DialogButton(
                    if (applyBoth) "Apply to both" else "Apply to ${if (canvasPreview) "Canvas" else "Notes"}",
                    kind = ButtonKind.CONFIRM,
                    onClick = { onApply(if (applyBoth) null else context) },
                )
            }
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PanelChip("Polars Notes", icon = XnotesIcons.file, selected = !canvasPreview) { canvasPreview = false }
            PanelChip("Polars Canvas", icon = XnotesIcons.canvas, selected = canvasPreview) { canvasPreview = true }
        }
        ToolbarWorkspacePreview(
            workspace = workspace,
            look = preset.look,
            selectedId = workspace.bars.first().id,
            selectedEntry = null,
            colors = preset.colors.take(preset.colorCount),
            activeColorIndex = 0,
            pageNumber = 1,
            pageCount = 1,
            zoomLabel = "100%",
            titleLabel = if (canvasPreview) "Polars Canvas" else "Polars Notes",
            onSelectBar = {},
            onSelectEntry = { _, _, _ -> },
            onMoveBar = { _, _ -> },
            surface = surfaceFor(canvasPreview),
            heightLimit = 230.dp,
            readOnly = true,
        )
        PanelChip("Also apply to the other editor", icon = if (applyBoth) XnotesIcons.check else null, selected = applyBoth) {
            applyBoth = !applyBoth
        }
        Text(
            if (applyBoth)
                "Replaces the Polars Notes and Polars Canvas toolbars, plus the global appearance and palette."
            else "Replaces only the ${if (canvasPreview) "Polars Canvas" else "Polars Notes"} toolbars. The other editor, colours and global appearance are preserved.",
            color = palette.textDim.toComposeColor(), fontSize = 12.5.sp, lineHeight = 17.sp,
        )
    }
}
