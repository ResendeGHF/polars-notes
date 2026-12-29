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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.PaintPalette
import com.xnotes.core.model.PaintPalettes
import com.xnotes.core.model.Rgba
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

@Composable
private fun builtInPaletteName(id: String, fallback: String): String = when (id) {
    PaintPalettes.DEFAULT_ID -> stringResource(R.string.paint_palette_essentials)
    "builtin_rainbow" -> stringResource(R.string.paint_palette_rainbow)
    "builtin_pastel" -> stringResource(R.string.paint_palette_pastel)
    "builtin_earth" -> stringResource(R.string.paint_palette_earth)
    "builtin_neon" -> stringResource(R.string.paint_palette_neon)
    "builtin_skin" -> stringResource(R.string.paint_palette_skin)
    "builtin_watercolor" -> stringResource(R.string.paint_palette_watercolor)
    "builtin_vintage" -> stringResource(R.string.paint_palette_vintage)
    "builtin_ocean" -> stringResource(R.string.paint_palette_ocean)
    "builtin_grayscale" -> stringResource(R.string.paint_palette_grayscale)
    "builtin_sunset" -> stringResource(R.string.paint_palette_sunset)
    else -> fallback
}

@Composable
internal fun paletteName(p: PaintPalette): String =
    if (p.builtIn) builtInPaletteName(p.id, p.name) else p.name

/** Compact circle swatch used in palette previews/toolbar strips. */
@Composable
internal fun PaletteDot(
    color: Rgba,
    selected: Boolean,
    size: Int = 24,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val shape = CircleShape
    val base = modifier
        .size(size.dp)
        .clip(shape)
        .background(color.toComposeColor())
        .border(
            if (selected) 2.dp else 1.dp,
            (if (selected) palette.accent else palette.border).toComposeColor(),
            shape,
        )
    Box(
        if (onClick != null) base.clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = Rgba.toHex(color) } else base,
    )
}

/** Multiple palette colours shown directly on the paint toolbar for one-tap drawing. */
@Composable
internal fun PaintPaletteStrip(
    palette: PaintPalette,
    current: Rgba,
    onPick: (Rgba) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for (c in palette.colors) {
            PaletteDot(
                color = c,
                selected = c == current,
                size = 23,
                onClick = { onPick(c) },
            )
        }
    }
}

/**
 * Palette picker/manager: choose a built-in or custom palette (shown as a strip on the paint
 * toolbar), edit/duplicate/delete custom palettes, or create a new palette starting from the
 * current paint colour.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PaintPaletteDialog(
    activeId: String,
    custom: List<PaintPalette>,
    currentColor: Rgba,
    onSelect: (PaintPalette) -> Unit,
    onPickColor: (Rgba) -> Unit,
    onSaveCustom: (PaintPalette) -> Unit,
    onDeleteCustom: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    val dim = palette.textDim.toComposeColor()
    val text = palette.text.toComposeColor()
    val active = PaintPalettes.find(activeId, custom)
    val activeName = paletteName(active)
    val copySuffix = stringResource(R.string.paint_palette_copy_suffix)
    var editing by remember { mutableStateOf<PaintPalette?>(null) }
    SheetDialog(
        title = stringResource(R.string.paint_palettes_title),
        text = stringResource(R.string.paint_palettes_hint),
        onDismiss = { if (editing == null) onDismiss() },
        width = 420.dp,
        gap = 10.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.paint_palette_new), kind = ButtonKind.CHOICE) {
                    editing = PaintPalette(
                        id = PaintPalettes.newCustomId(custom),
                        name = "",
                        colors = listOf(currentColor.copy(a = 255), Rgba(0, 0, 0, 255), Rgba(255, 255, 255, 255)),
                        builtIn = false,
                    )
                }
                DialogButton(stringResource(R.string.done), kind = ButtonKind.CONFIRM, onClick = onDismiss)
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.paint_palette_presets), color = dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (p in PaintPalettes.BUILT_IN) {
                    ModeChip(paletteName(p), selected = active.id == p.id) { onSelect(p) }
                }
            }
            Text(stringResource(R.string.paint_palette_custom_section), color = dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
            if (custom.isEmpty()) {
                Text(
                    stringResource(R.string.paint_palette_none_custom),
                    color = dim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp),
                )
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (p in custom) {
                        ModeChip(paletteName(p), selected = active.id == p.id) { onSelect(p) }
                    }
                }
            }
            PanelCard(padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        activeName,
                        color = text, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.paint_palette_count, active.colors.size),
                        color = dim, fontSize = 11.sp,
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (c in active.colors) {
                        PaletteDot(color = c, selected = c == currentColor, size = 28, onClick = { onPickColor(c) })
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (active.builtIn) {
                        SheetButton(
                            stringResource(R.string.paint_palette_duplicate),
                            Modifier.weight(1f), kind = ButtonKind.CHOICE,
                        ) {
                            editing = active.copy(
                                id = PaintPalettes.newCustomId(custom),
                                name = activeName + " " + copySuffix,
                                builtIn = false,
                            )
                        }
                    } else {
                        SheetButton(
                            stringResource(R.string.paint_palette_edit),
                            Modifier.weight(1f), kind = ButtonKind.CHOICE,
                        ) { editing = active }
                        SheetButton(
                            stringResource(R.string.delete),
                            Modifier.weight(1f), kind = ButtonKind.DISCARD,
                        ) { onDeleteCustom(active.id) }
                    }
                }
            }
        }
    }
    editing?.let { target ->
        PaintPaletteEditorDialog(
            initial = target,
            currentColor = currentColor,
            onDismiss = { editing = null },
            onSave = { saved ->
                onSaveCustom(saved)
                editing = null
            },
        )
    }
}

/** Create or edit one custom palette: name, colour swatches (tap to recolour, remove), add current. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaintPaletteEditorDialog(
    initial: PaintPalette,
    currentColor: Rgba,
    onDismiss: () -> Unit,
    onSave: (PaintPalette) -> Unit,
) {
    val palette = LocalPalette.current
    val dim = palette.textDim.toComposeColor()
    val text = palette.text.toComposeColor()
    val border = palette.border.toComposeColor()
    var name by remember { mutableStateOf(TextFieldValue(initial.name, TextRange(initial.name.length))) }
    var colors by remember { mutableStateOf(initial.colors.toList()) }
    var pickIndex by remember { mutableStateOf<Int?>(null) }
    val isNew = initial.name.isEmpty()
    val canSave = name.text.isNotBlank() && colors.isNotEmpty()
    SheetDialog(
        title = stringResource(if (isNew) R.string.paint_palette_new_title else R.string.paint_palette_edit_title),
        onDismiss = onDismiss,
        width = 400.dp,
        gap = 10.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), onClick = onDismiss)
                DialogButton(
                    stringResource(R.string.save),
                    kind = ButtonKind.CONFIRM,
                    enabled = canSave,
                    onClick = { onSave(initial.copy(name = name.text.trim(), colors = colors).normalized()) },
                )
            }
        },
    ) {
        DialogField(
            value = name,
            onValueChange = { name = it },
            label = stringResource(R.string.paint_palette_name),
            placeholder = stringResource(R.string.paint_palette_name_hint),
        )
        Text(
            stringResource(R.string.paint_palette_count, colors.size),
            color = dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            colors.forEachIndexed { index, c ->
                Box(Modifier.size(40.dp)) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(c.toComposeColor())
                            .border(1.dp, border, CircleShape)
                            .clickable(role = Role.Button) { pickIndex = index }
                            .semantics { contentDescription = Rgba.toHex(c) },
                    )
                    Box(
                        Modifier.align(Alignment.TopEnd).size(16.dp).clip(CircleShape)
                            .background(palette.panel.toComposeColor())
                            .border(1.dp, border, CircleShape)
                            .clickable(role = Role.Button) {
                                colors = colors.toMutableList().also { it.removeAt(index) }
                                if (pickIndex == index) pickIndex = null
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(XnotesIcons.close, stringResource(R.string.delete), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(10.dp))
                    }
                    if (pickIndex == index) {
                        ColorPickerPopup(initial = c, recents = emptyList(), onDismiss = { pickIndex = null }) { picked ->
                            colors = colors.toMutableList().also { it[index] = picked.copy(a = 255) }
                            pickIndex = null
                        }
                    }
                }
            }
        }
        SheetButton(
            stringResource(R.string.paint_palette_add_current),
            Modifier.fillMaxWidth(),
            kind = ButtonKind.CHOICE,
            enabled = colors.size < PaintPalette.MAX_COLORS,
        ) {
            val c = currentColor.copy(a = 255)
            if (c !in colors) colors = colors + c
        }
        Text(
            stringResource(R.string.paint_palette_edit_hint),
            color = text.copy(alpha = 0.72f), fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}
