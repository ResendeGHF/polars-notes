package com.xnotes.core.history

import com.xnotes.core.model.CanvasItem
import com.xnotes.core.model.LayerStack
import com.xnotes.core.model.Page

/**
 * The layer list itself changed (added, renamed, hidden, locked, reordered, made active).
 * [onChange] is told which layers were shown or hidden so only those need repainting when
 * possible; layer identity is stable across undo and redo.
 */
class EditLayers(
    private val stack: LayerStack,
    private val before: LayerStack,
    private val after: LayerStack,
    private val onChange: (toggled: Set<Int>) -> Unit = {},
) : Command {
    private val toggled: Set<Int> = before.layers
        .filter { l -> after.byId(l.id)?.let { it.visible != l.visible } == true }
        .mapTo(HashSet()) { it.id }

    override fun redo() {
        stack.restore(after)
        onChange(toggled)
    }

    override fun undo() {
        stack.restore(before)
        onChange(toggled)
    }

    /** A layer-list change can repaint pixels anywhere (order, visibility): let the caller repaint all. */
    override fun touched(locate: (CanvasItem) -> Page?): List<Pair<Page, CanvasItem>>? = null
}

/** Changes only the layer field of [items]; geometry and z lists are handled by the accompanying order command. */
class SetItemLayer(private val items: List<CanvasItem>, private val layer: Int) : Command {
    private val before = items.map { it.layer }

    override fun redo() {
        for (item in items) if (!com.xnotes.core.model.isLayerless(item)) item.layer = layer
    }

    override fun undo() {
        items.forEachIndexed { i, item -> item.layer = before[i] }
    }

    override fun touched(locate: (CanvasItem) -> Page?): List<Pair<Page, CanvasItem>>? =
        items.mapNotNull { item -> locate(item)?.let { it to item } }
}

/** Wraps [inner] and runs [effect] after both redo and undo; says it touched everything so caches repaint safely. */
class LayerCommand(private val inner: Command, private val effect: () -> Unit) : Command {
    override fun redo() {
        inner.redo()
        effect()
    }

    override fun undo() {
        inner.undo()
        effect()
    }

    override fun added(): List<CanvasItem> = inner.added()

    override fun touched(locate: (CanvasItem) -> Page?): List<Pair<Page, CanvasItem>>? = null
}
