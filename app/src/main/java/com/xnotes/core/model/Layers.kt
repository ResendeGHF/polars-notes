package com.xnotes.core.model

/** One user layer. A blank [name] shows as "Layer N" in the user's language. */
data class Layer(
    val id: Int,
    val name: String = "",
    val visible: Boolean = true,
    val locked: Boolean = false,
) {
    companion object {
        /** Layer numbers start at 1 for people; ids stay stable when layers are reordered. */
        fun numberName(id: Int): String = "Layer ${id + 1}"
    }
}

/** Tape and audio recordings sit above every layer: always visible and never locked with a layer. */
val CanvasItem.layerless: Boolean get() = this is TapeItem || this is AudioItem

/** Helper for commands that must not assign a layer to layerless items. */
fun isLayerless(item: CanvasItem): Boolean = item.layerless

/**
 * A document's layers, bottom first, and the one new content goes on. Items name their layer
 * through [CanvasItem.layer]; the item list stays single and flat, grouped in this order, so
 * every reader of z-order keeps working unchanged. With the default single layer no item pays
 * anything beyond a constant integer comparison.
 */
class LayerStack(layers: List<Layer> = listOf(DEFAULT_LAYER)) {
    val layers: MutableList<Layer> = layers.ifEmpty { listOf(DEFAULT_LAYER) }.toMutableList()

    var active: Int = this.layers.last().id
        set(value) {
            field = if (byId(value) != null) value else layers.last().id
        }

    /** True for a document that never had layers touched: nothing to write in the manifest. */
    val isDefault: Boolean get() = layers.size == 1 && layers[0] == DEFAULT_LAYER

    fun byId(id: Int): Layer? {
        for (i in layers.indices) if (layers[i].id == id) return layers[i]
        return null
    }

    /** Where [id] sits from the bottom; an id no layer has (hand-edited file) counts as the bottom. */
    fun rank(id: Int): Int {
        for (i in layers.indices) if (layers[i].id == id) return i
        return 0
    }

    private fun rank(item: CanvasItem): Int =
        if (item is ImageItem && item.paper) -1
        else if (item.layerless) {
            // With a single layer, audio and tape keep their historical z slot exactly as before;
            // once several layers exist they sit above all of them, as recordings and tape should.
            if (layers.size <= 1) 0 else Int.MAX_VALUE
        } else rank(item.layer)

    fun nextId(): Int = (layers.maxOf { it.id }) + 1

    fun visible(id: Int): Boolean {
        for (i in layers.indices) if (layers[i].id == id) return layers[i].visible
        return true
    }

    fun shows(item: CanvasItem): Boolean =
        item.layerless || (item is ImageItem && item.paper) || visible(item.layer)

    /** Whether [layer] takes new content: it exists, is shown and unlocked. */
    fun open(layer: Int): Boolean {
        for (i in layers.indices) {
            val l = layers[i]
            if (l.id == layer) return l.visible && !l.locked
        }
        return false
    }

    /** Whether [item]'s layer lets it be picked, erased or moved (its own lock is checked separately). */
    fun open(item: CanvasItem): Boolean {
        if (item.layerless) return true
        if (item is ImageItem && item.paper) return true
        for (i in layers.indices) {
            val l = layers[i]
            if (l.id == item.layer) return l.visible && !l.locked
        }
        return true
    }

    fun editable(item: CanvasItem): Boolean = !item.locked && open(item)

    /** [editable], and unless [allLayers] on the active layer or on none (tape/recordings). */
    fun reaches(item: CanvasItem, allLayers: Boolean): Boolean =
        editable(item) && (allLayers || item.layerless || item.layer == active)

    /** The layer that takes what is inserted or pasted: the active one, or the topmost open one. */
    fun landing(): Int = if (open(active)) active else layers.lastOrNull { it.visible && !it.locked }?.id ?: active

    /** The slot a new item on [layer] goes in: just above the topmost item at or below that layer. */
    fun insertIndex(items: List<CanvasItem>, layer: Int = active): Int {
        val r = rank(layer)
        for (i in items.indices.reversed()) {
            val item = items[i]
            if (item.layerless && layers.size > 1) continue
            if (rank(item) <= r) return i + 1
        }
        return 0
    }

    /** The slot a new [item] goes in: on top of its layer, or at the end when it is layerless. */
    fun slotFor(items: List<CanvasItem>, item: CanvasItem): Int =
        if (item.layerless || (isDefault && !(item is ImageItem && item.paper))) items.size
        else insertIndex(items, item.layer)

    /** The slot at the very bottom of [layer]: just above every item on a lower layer. */
    fun bottomIndex(items: List<CanvasItem>, layer: Int = active): Int {
        val r = rank(layer)
        for (i in items.indices) {
            val item = items[i]
            if (item.layerless) return i
            if (rank(item) >= r) return i
        }
        return items.size
    }

    /** [items] regrouped into layer order, keeping their order within each layer; layerless stay on top. */
    fun sorted(items: List<CanvasItem>): List<CanvasItem> {
        if (inOrder(items)) return items
        return items.sortedBy { rank(it) }
    }

    fun inOrder(items: List<CanvasItem>): Boolean {
        var last = -1
        var seenLayerless = false
        val topLayerless = layers.size > 1
        for (item in items) {
            if (topLayerless && item.layerless) {
                seenLayerless = true
                continue
            }
            if (seenLayerless) return false
            val r = rank(item)
            if (r < last) return false
            last = r
        }
        return true
    }

    /** Puts every item naming a layer this stack has not got onto the bottom layer. */
    fun adopt(items: Iterable<CanvasItem>) {
        val bottom = layers[0].id
        for (item in items) if (!item.layerless && byId(item.layer) == null) item.layer = bottom
    }

    fun copy(): LayerStack = LayerStack(layers.toList()).also { it.active = active }

    fun restore(from: LayerStack) {
        layers.clear()
        layers.addAll(from.layers)
        active = from.active
    }

    companion object {
        const val DEFAULT_ID = 0
        private val DEFAULT_LAYER = Layer(DEFAULT_ID)
    }
}

/** Puts [item] on [layer] (default: the landing layer), above what that layer already holds. */
fun MutableList<CanvasItem>.addOnLayer(stack: LayerStack, item: CanvasItem, layer: Int = stack.landing()) {
    if (!item.layerless) item.layer = layer
    add(stack.slotFor(this, item), item)
}

/** [addOnLayer] for several items, kept in their order; with [keep], each keeps its layer while open. */
fun MutableList<CanvasItem>.addAllOnLayer(stack: LayerStack, added: List<CanvasItem>, keep: Boolean = false) {
    for (item in added) {
        val layer = if (keep && !item.layerless && stack.open(item.layer) && stack.shows(item)) item.layer else stack.landing()
        if (!item.layerless) item.layer = layer
        add(stack.slotFor(this, item), item)
    }
}
