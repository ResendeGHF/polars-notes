package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.history.Command
import com.xnotes.core.history.CompositeCommand
import com.xnotes.core.history.EditLayers
import com.xnotes.core.model.CanvasItem
import com.xnotes.core.model.Layer
import com.xnotes.core.model.LayerStack
import com.xnotes.core.model.layerless
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/**
 * The layer operations both editors offer, each one undo step. An editor supplies how its items
 * are held (pages in a note, one flat list on a canvas), how to copy/remove/insert them, and how
 * to repaint; the stack edits and their undo commands are shared.
 */
abstract class LayerActions {
    abstract val stack: LayerStack

    /** Bumped on every layer change, undo and redo included, so the panel redraws. */
    var version by mutableIntStateOf(0)
        private set

    /** True for a paged note, where layers span all pages. */
    open val paged: Boolean get() = false

    protected abstract fun selected(): List<CanvasItem>

    /** Every item on [layer], across all pages of the open file. */
    protected abstract fun itemsOn(layer: Int): List<CanvasItem>

    /** Applies [items]' layer field change and returns its undo command (already applied). */
    protected abstract fun relayer(items: List<CanvasItem>, layer: Int): Command

    /** Puts every item list in layer order, [onTop] over the rest of its layer, applied; returns undo commands. */
    protected abstract fun regroup(onTop: Set<CanvasItem> = emptySet()): List<Command>

    /** Removes every item on [layer], applied; null when it holds none. */
    protected abstract fun removeItemsOn(layer: Int): Command?

    /** Copies everything on [layer] onto [newLayer], applied; null when it holds none. */
    protected abstract fun duplicateItems(layer: Int, newLayer: Int): Command?

    protected abstract fun clearSelection()

    /** Records an already-applied command; must not apply it again. */
    protected abstract fun pushCommand(command: Command)

    /** Visibility of the layers in [toggled] changed (or all layers if [all]); repaint. */
    protected abstract fun repaint(toggled: Set<Int>)

    /** Marks the document changed and refreshes the view after a non-history action (active layer). */
    protected abstract fun touched()

    fun changed(toggled: Set<Int> = emptySet()) {
        version++
        if (toggled.isNotEmpty()) repaint(toggled)
    }

    private fun edit(change: (LayerStack) -> Unit): Command {
        val before = stack.copy()
        val after = stack.copy().also(change)
        return EditLayers(stack, before, after, ::changed).also { it.redo() }
    }

    private fun LayerStack.update(id: Int, change: (Layer) -> Layer) {
        val i = layers.indexOfFirst { it.id == id }
        if (i >= 0) layers[i] = change(layers[i])
    }

    /** When the active layer is hidden or locked, new ink goes to the topmost layer still open. */
    private fun LayerStack.leave(id: Int) {
        if (active != id) return
        layers.lastOrNull { it.id != id && it.visible && !it.locked }?.let { active = it.id }
    }

    private fun commit(repaintAll: Boolean = false, dropSelection: Boolean = false, build: () -> Command?) {
        if (dropSelection) clearSelection()
        val cmd = build() ?: return
        pushCommand(cmd)
        touched()
        if (repaintAll) repaint(emptySet())
    }

    fun add() = commit {
        edit { s ->
            val id = s.nextId()
            s.layers.add(s.layers.indexOfFirst { it.id == s.active } + 1, Layer(id))
            s.active = id
        }
    }

    fun rename(id: Int, name: String) = commit {
        edit { s -> s.update(id) { it.copy(name = name.trim().take(60)) } }
    }

    fun setVisible(id: Int, visible: Boolean) = commit(dropSelection = !visible) {
        edit { s ->
            s.update(id) { it.copy(visible = visible) }
            if (!visible) s.leave(id)
        }
    }

    fun setLocked(id: Int, locked: Boolean) = commit(dropSelection = locked) {
        edit { s ->
            s.update(id) { it.copy(locked = locked) }
            if (locked) s.leave(id)
        }
    }

    fun activate(id: Int) {
        if (stack.byId(id) == null || stack.active == id) return
        stack.active = id
        touched()
        version++
    }

    fun move(id: Int, up: Boolean) {
        val i = stack.layers.indexOfFirst { it.id == id }
        val j = if (up) i + 1 else i - 1
        if (i < 0 || j !in stack.layers.indices) return
        moveTo(id, j)
    }

    fun moveTo(id: Int, to: Int) {
        val from = stack.layers.indexOfFirst { it.id == id }
        if (from < 0 || to !in stack.layers.indices || from == to) return
        commit(repaintAll = true) {
            val e = edit { s -> s.layers.add(to, s.layers.removeAt(from)) }
            val reorders = regroup()
            if (reorders.isEmpty()) e else CompositeCommand(listOf(e) + reorders)
        }
    }

    fun duplicate(id: Int) {
        val i = stack.layers.indexOfFirst { it.id == id }
        if (i < 0) return
        commit(repaintAll = true) {
            val copy = stack.nextId()
            val e = edit { s ->
                s.layers.add(i + 1, s.layers[i].copy(id = copy, locked = false))
                if (s.open(copy)) s.active = copy
            }
            val items = duplicateItems(id, copy)
            if (items == null) e else CompositeCommand(listOf(e, items))
        }
    }

    fun canMerge(from: Int, into: Int): Boolean {
        val a = stack.byId(from) ?: return false
        val b = stack.byId(into) ?: return false
        return a.id != b.id && a.visible == b.visible && !a.locked && !b.locked
    }

    fun merge(from: Int, into: Int) {
        if (!canMerge(from, into)) return
        commit(repaintAll = true, dropSelection = true) {
            val moved = itemsOn(from).takeIf { it.isNotEmpty() }?.let { relayer(it, into) }
            val e = edit { s ->
                s.layers.removeAll { it.id == from }
                if (s.active == from) s.active = into
            }
            val reorders = regroup()
            CompositeCommand(listOfNotNull(moved, e) + reorders)
        }
    }

    fun delete(id: Int) {
        if (stack.layers.size <= 1) return
        commit(repaintAll = true, dropSelection = true) {
            val erase = removeItemsOn(id)
            val e = edit { s ->
                s.layers.removeAll { it.id == id }
                if (s.active == id) s.active = s.layers.last().id
            }
            if (erase == null) e else CompositeCommand(listOf(erase, e))
        }
    }

    val canMoveSelection: Boolean
        get() = selected().any { !it.layerless && !(it is com.xnotes.core.model.ImageItem && it.paper) }

    fun canTakeSelection(id: Int): Boolean =
        stack.open(id) && selected().any { !it.layerless && !(it is com.xnotes.core.model.ImageItem && it.paper) && it.layer != id }

    fun moveSelection(id: Int) {
        val items = selected().filterNot { it.layerless || (it is com.xnotes.core.model.ImageItem && it.paper) }
        if (items.isEmpty() || !stack.open(id)) return
        commit(repaintAll = true, dropSelection = true) {
            val rel = relayer(items, id)
            CompositeCommand(listOf(rel) + regroup(onTop = items.toSet()))
        }
    }
}

@Composable
internal fun layerName(layer: Layer): String =
    layer.name.ifBlank { stringResource(R.string.layer_n, layer.id + 1) }

/** The layer manager used by the canvas popup and the note's side-panel tab. */
@Composable
internal fun LayersPane(actions: LayerActions, modifier: Modifier = Modifier, title: Boolean = false) {
    val palette = LocalPalette.current
    actions.version
    val stack = actions.stack
    val shown = stack.layers.reversed()
    var renaming by remember { mutableStateOf<Int?>(null) }
    var renameText by remember { mutableStateOf("") }
    var merging by remember { mutableStateOf<Int?>(null) }
    var deleting by remember { mutableStateOf<Int?>(null) }
    var menuFor by remember { mutableStateOf<Int?>(null) }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (title) {
            Text(
                stringResource(R.string.layers),
                color = palette.text.toComposeColor(),
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 42.dp).clip(RoundedCornerShape(10.dp))
                .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(10.dp))
                .clickable(role = Role.Button) { actions.add() }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(XnotesIcons.plus, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(17.dp))
            Text(stringResource(R.string.add_layer), color = palette.accent.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(2.dp))
        for (layer in shown) {
            val active = layer.id == stack.active
            val name = layerName(layer)
            val shape = RoundedCornerShape(10.dp)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(shape)
                    .background((if (active) palette.selectionBackground else palette.surface).toComposeColor())
                    .border(1.dp, (if (active) palette.accent else palette.border).toComposeColor().copy(alpha = if (active) 0.9f else 0.55f), shape)
                    .clickable(role = Role.RadioButton) { actions.activate(layer.id) }
                    .padding(start = 12.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    name,
                    color = (if (active) palette.selectionForeground else if (!layer.visible) palette.textDim else palette.text).toComposeColor(),
                    fontSize = 13.5.sp,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                LayerIconButton(
                    icon = if (layer.visible) XnotesIcons.eye else XnotesIcons.eyeOff,
                    label = stringResource(if (layer.visible) R.string.hide_layer else R.string.show_layer),
                    active = active,
                    tint = if (layer.visible) null else palette.textDim,
                ) { actions.setVisible(layer.id, !layer.visible) }
                LayerIconButton(
                    icon = if (layer.locked) XnotesIcons.lock else XnotesIcons.unlock,
                    label = stringResource(if (layer.locked) R.string.unlock_layer else R.string.lock_layer),
                    active = active,
                ) { actions.setLocked(layer.id, !layer.locked) }
                Box {
                    LayerIconButton(XnotesIcons.more, stringResource(R.string.layer_options), active = active) { menuFor = layer.id }
                    DropdownMenu(expanded = menuFor == layer.id, onDismissRequest = { if (menuFor == layer.id) menuFor = null }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = {
                            menuFor = null
                            renameText = layer.name
                            renaming = layer.id
                        })
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.move_layer_up)) },
                            enabled = layer.id != shown.first().id,
                            onClick = { menuFor = null; actions.move(layer.id, up = true) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.move_layer_down)) },
                            enabled = layer.id != shown.last().id,
                            onClick = { menuFor = null; actions.move(layer.id, up = false) },
                        )
                        DropdownMenuItem(text = { Text(stringResource(R.string.duplicate_layer)) }, onClick = {
                            menuFor = null
                            actions.duplicate(layer.id)
                        })
                        if (stack.layers.any { it.id != layer.id && actions.canMerge(layer.id, it.id) }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.merge_with)) }, onClick = {
                                menuFor = null
                                merging = layer.id
                            })
                        }
                        if (actions.canMoveSelection) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.move_selection_here)) },
                                enabled = actions.canTakeSelection(layer.id),
                                onClick = { menuFor = null; actions.moveSelection(layer.id) },
                            )
                        }
                        if (stack.layers.size > 1) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.delete_layer)) }, onClick = {
                                menuFor = null
                                deleting = layer.id
                            })
                        }
                    }
                }
            }
        }
    }

    renaming?.let { id ->
        val layer = stack.byId(id)
        if (layer != null) {
            AlertDialog(
                onDismissRequest = { renaming = null },
                title = { Text(stringResource(R.string.rename_layer)) },
                text = {
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it.take(60) },
                        singleLine = true,
                        label = { Text(stringResource(R.string.layer_name)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val next = renameText.trim()
                        renaming = null
                        if (next != layer.name) actions.rename(id, next)
                    }) { Text(stringResource(R.string.save)) }
                },
                dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }

    merging?.let { from ->
        val source = stack.byId(from)
        val targets = if (source == null) emptyList() else stack.layers.filter { it.id != from && actions.canMerge(from, it.id) }
        if (source != null && targets.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { merging = null },
                title = { Text(stringResource(R.string.merge_with)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(R.string.merge_layer_help, layerName(source)),
                            color = LocalPalette.current.textDim.toComposeColor(),
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                        for (target in targets.reversed()) {
                            TextButton(onClick = {
                                merging = null
                                actions.merge(from, target.id)
                            }) { Text(layerName(target)) }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { merging = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }

    deleting?.let { id ->
        val layer = stack.byId(id)
        if (layer != null) {
            AlertDialog(
                onDismissRequest = { deleting = null },
                title = { Text(stringResource(R.string.delete_layer)) },
                text = { Text(stringResource(R.string.delete_layer_confirm, layerName(layer))) },
                confirmButton = {
                    TextButton(onClick = {
                        deleting = null
                        actions.delete(id)
                    }) { Text(stringResource(R.string.delete_layer)) }
                },
                dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }
}

@Composable
private fun LayerIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    tint: com.xnotes.core.model.Rgba? = null,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val color = when {
        tint != null -> tint.toComposeColor()
        active -> palette.selectionForeground.toComposeColor()
        else -> palette.textDim.toComposeColor()
    }
    IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
        Icon(icon, label, tint = color, modifier = Modifier.size(17.dp))
    }
}
