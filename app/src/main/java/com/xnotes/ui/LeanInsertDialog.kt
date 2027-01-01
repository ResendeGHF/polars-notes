package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.geometry.Pt
import com.xnotes.core.model.LeanAnchorItem
import com.xnotes.core.model.Rgba
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/** Request to create a new Lean proof icon at [atContent], or edit an existing [icon]. */
data class LeanInsertRequest(
    val atContent: Pt? = null,
    val icon: LeanAnchorItem? = null,
)

/** The unified themed modal for creating or editing a Lean 4 proof icon on a page or canvas. */
@Composable
internal fun LeanInsertDialog(editor: Editor) {
    val request = editor.leanInsertRequest ?: return
    val icon = request.icon
    if (icon != null && !editor.holdsLeanAnchor(icon)) {
        LaunchedEffect(icon) { editor.dismissLeanInsert() }
        return
    }
    val palette = LocalPalette.current
    val editing = icon != null
    var name by remember(request) { mutableStateOf(icon?.title ?: "Untitled Proof") }
    var colorIndex by remember(request) { mutableIntStateOf(icon?.let { LeanAnchorItem.colorIndex(it.color) } ?: 0) }
    val colors = LeanAnchorItem.PALETTE
    val selectedColor = colors[colorIndex.coerceIn(colors.indices)]
    val ready = name.trim().isNotEmpty()
    val dismiss = { editor.dismissLeanInsert() }
    fun save() {
        if (!ready) return
        val ok = if (icon != null) editor.saveLeanIconEdit(icon, name, selectedColor)
        else editor.createLeanProjectFromDialog(name, selectedColor)
        if (!ok) {
            // Keep the modal open only if the canvas refused insertion; otherwise the request is cleared.
            if (editor.leanInsertRequest == null) return
        }
    }
    SheetDialog(
        title = stringResource(if (editing) R.string.lean_icon_edit_title else R.string.lean_insert_title),
        text = stringResource(if (editing) R.string.lean_icon_edit_intro else R.string.lean_insert_intro),
        onDismiss = dismiss,
        width = 360.dp,
        gap = 10.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), onClick = dismiss)
                DialogButton(
                    stringResource(if (editing) R.string.save else R.string.lean_insert_action),
                    kind = ButtonKind.CONFIRM,
                    enabled = ready,
                    onClick = ::save,
                )
            }
        },
    ) {
        Column(
            Modifier.padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DialogField(
                value = name,
                onValueChange = { name = it.take(80) },
                label = stringResource(R.string.lean_icon_name),
                autoFocus = true,
                onDone = { if (ready) save() },
                onEscape = dismiss,
            )
            PanelCard(padding = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(selectedColor.toComposeColor()),
                        )
                        Text(
                            stringResource(R.string.lean_icon_color),
                            color = palette.text.toComposeColor(),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for ((index, swatch) in colors.withIndex()) {
                            LeanColorSwatch(
                                color = swatch,
                                active = index == colorIndex,
                                onClick = { colorIndex = index },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LeanColorSwatch(color: Rgba, active: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val fill = color.toComposeColor()
    val check = (if (color.luminance() > 0.72) Rgba(35, 35, 35, 255) else Rgba(245, 245, 245, 255)).toComposeColor()
    val hex = Rgba.toHex(color)
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .then(if (active) Modifier.border(2.dp, palette.accent.toComposeColor(), CircleShape) else Modifier)
            .padding(4.dp)
            .clip(CircleShape)
            .background(fill)
            .border(1.dp, palette.border.toComposeColor(), CircleShape)
            .semantics {
                selected = active
                contentDescription = hex
            }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (active) Icon(XnotesIcons.check, null, tint = check, modifier = Modifier.size(16.dp))
    }
}
