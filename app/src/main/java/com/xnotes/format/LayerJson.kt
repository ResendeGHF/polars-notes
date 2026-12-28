package com.xnotes.format

import com.xnotes.core.model.Layer
import com.xnotes.core.model.LayerStack

/**
 * The manifest's optional "layers" and "active_layer" keys, shared by paged notes and canvases.
 * Written only once the user actually changed layers, so files without layers keep the exact old
 * bytes and old readers ignore the unknown keys.
 */
internal object LayerJson {
    fun write(j: JsonWrite, stack: LayerStack) {
        if (stack.isDefault) return
        j.name("layers").beginArray()
        for (l in stack.layers) {
            j.beginObject()
            j.name("id").value(l.id)
            if (l.name.isNotEmpty()) j.name("name").value(l.name)
            if (!l.visible) j.name("visible").value(false)
            if (l.locked) j.name("locked").value(true)
            j.endObject()
        }
        j.endArray()
        j.name("active_layer").value(stack.active)
    }

    /** Reads the "layers" array; a malformed entry is skipped rather than failing the whole file. */
    fun read(p: JsonPull): List<Layer> {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return emptyList()
        }
        val out = ArrayList<Layer>()
        p.beginArray()
        while (p.hasNext()) {
            if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
                p.skipValue()
                continue
            }
            var id: Int? = null
            var name = ""
            var visible = true
            var locked = false
            p.beginObject()
            while (p.hasNext()) {
                when (p.nextName()) {
                    "id" -> if (p.peek() == JsonPull.Token.NUMBER) id = p.nextInt() else p.skipValue()
                    "name" -> if (p.peek() == JsonPull.Token.STRING) name = p.nextString() else p.skipValue()
                    "visible" -> if (p.peek() == JsonPull.Token.BOOLEAN) visible = p.nextBoolean() else p.skipValue()
                    "locked" -> if (p.peek() == JsonPull.Token.BOOLEAN) locked = p.nextBoolean() else p.skipValue()
                    else -> p.skipValue()
                }
            }
            p.endObject()
            if (id != null && out.none { it.id == id }) out.add(Layer(id, name.take(60), visible, locked))
        }
        p.endArray()
        return out
    }

    fun activeOrNull(p: JsonPull): Int? =
        if (p.peek() == JsonPull.Token.NUMBER) p.nextInt() else null.also { p.skipValue() }
}
