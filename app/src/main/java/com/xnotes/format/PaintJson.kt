package com.xnotes.format

import com.xnotes.core.model.PAINT_BLENDS
import com.xnotes.core.model.PaintItem

/** One layer entry as stored in a paint item's manifest metadata; its pixels live in the zip asset. */
internal data class PaintLayerSpec(
    val id: Int,
    val name: String,
    val visible: Boolean,
    val opacity: Double,
    val blend: String,
    val asset: String,
    val alphaLock: Boolean,
    val clipped: Boolean,
    val reference: Boolean = false,
    /** Layer PNG pixel size (schema v2); 0 on v1 files, which resolve it while materialising. */
    val width: Int = 0,
    val height: Int = 0,
)

/** Flattened preview image metadata stored alongside a paint item's layers. */
internal data class PaintPreviewSpec(val asset: String, val width: Int, val height: Int)

/** Shared manifest reader/writer for paint item layers, used by both `.pnote` and `.pcanva`. */
internal object PaintJson {
    fun writePreview(j: JsonWrite, item: PaintItem, assets: List<Pair<String, java.io.File>>, nextAsset: IntArray) {
        val preview = item.preview ?: return
        if (!preview.file.isFile) return
        val asset = assets.getOrNull(nextAsset[0]++)?.first ?: return
        j.name("preview").beginObject()
        j.name("asset").value(asset)
        if (preview.width > 0 && preview.height > 0) {
            j.name("w").value(preview.width)
            j.name("h").value(preview.height)
        }
        j.endObject()
    }

    fun readPreview(p: JsonPull): PaintPreviewSpec? {
        if (p.peek() != JsonPull.Token.BEGIN_OBJECT) { p.skipValue(); return null }
        var asset = ""
        var width = 0
        var height = 0
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "asset" -> asset = if (p.peek() == JsonPull.Token.STRING) p.nextString() else { p.skipValue(); "" }
                "w" -> width = if (p.peek() == JsonPull.Token.NUMBER) p.nextInt() else { p.skipValue(); 0 }
                "h" -> height = if (p.peek() == JsonPull.Token.NUMBER) p.nextInt() else { p.skipValue(); 0 }
                else -> p.skipValue()
            }
        }
        p.endObject()
        if (!isSafeAsset(asset)) return null
        return PaintPreviewSpec(
            asset,
            width.coerceIn(0, com.xnotes.core.model.PaintItem.MAX_SIDE * 2),
            height.coerceIn(0, com.xnotes.core.model.PaintItem.MAX_SIDE * 2),
        )
    }
    fun writeLayers(j: JsonWrite, item: PaintItem, assets: List<Pair<String, java.io.File>>, nextAsset: IntArray) {
        j.name("layers").beginArray()
        for (layer in item.layers.take(PaintItem.MAX_LAYERS)) {
            val asset = assets.getOrNull(nextAsset[0]++)?.first ?: continue
            j.beginObject()
            j.name("id").value(layer.id)
            if (layer.name.isNotEmpty()) j.name("name").value(layer.name)
            j.name("visible").value(layer.visible)
            j.name("opacity").value(layer.opacity.coerceIn(0.0, 1.0))
            j.name("blend").value(if (layer.blend in PAINT_BLENDS) layer.blend else "normal")
            j.name("asset").value(asset)
            if (layer.image.width > 0 && layer.image.height > 0) {
                j.name("w").value(layer.image.width)
                j.name("h").value(layer.image.height)
            }
            if (layer.alphaLock) j.name("alpha_lock").value(true)
            if (layer.clipped) j.name("clipped").value(true)
            if (layer.reference) j.name("reference").value(true)
            j.endObject()
        }
        j.endArray()
    }

    fun readLayers(p: JsonPull): List<PaintLayerSpec> {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return emptyList()
        }
        val out = ArrayList<PaintLayerSpec>()
        p.beginArray()
        while (p.hasNext() && out.size < PaintItem.MAX_LAYERS) {
            if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
                p.skipValue()
                continue
            }
            var id = -1
            var name = ""
            var visible = true
            var opacity = 1.0
            var blend = "normal"
            var asset = ""
            var alphaLock = false
            var clipped = false
            var reference = false
            var width = 0
            var height = 0
            p.beginObject()
            while (p.hasNext()) {
                when (p.nextName()) {
                    "id" -> id = if (p.peek() == JsonPull.Token.NUMBER) p.nextInt() else { p.skipValue(); -1 }
                    "name" -> name = if (p.peek() == JsonPull.Token.STRING) p.nextString().take(120) else { p.skipValue(); "" }
                    "visible" -> visible = if (p.peek() == JsonPull.Token.BOOLEAN) p.nextBoolean() else { p.skipValue(); true }
                    "opacity" -> opacity = if (p.peek() == JsonPull.Token.NUMBER) p.nextDouble() else { p.skipValue(); 1.0 }
                    "blend" -> blend = if (p.peek() == JsonPull.Token.STRING) p.nextString() else { p.skipValue(); "normal" }
                    "asset" -> asset = if (p.peek() == JsonPull.Token.STRING) p.nextString() else { p.skipValue(); "" }
                    "w" -> width = if (p.peek() == JsonPull.Token.NUMBER) p.nextInt() else { p.skipValue(); 0 }
                    "h" -> height = if (p.peek() == JsonPull.Token.NUMBER) p.nextInt() else { p.skipValue(); 0 }
                    "alpha_lock" -> alphaLock = if (p.peek() == JsonPull.Token.BOOLEAN) p.nextBoolean() else { p.skipValue(); false }
                    "clipped" -> clipped = if (p.peek() == JsonPull.Token.BOOLEAN) p.nextBoolean() else { p.skipValue(); false }
                    "reference" -> reference = if (p.peek() == JsonPull.Token.BOOLEAN) p.nextBoolean() else { p.skipValue(); false }
                    else -> p.skipValue()
                }
            }
            p.endObject()
            if (id >= 0 && out.none { it.id == id } && isSafeAsset(asset)) {
                val safeBlend = if (blend in PAINT_BLENDS) blend else "normal"
                out.add(
                    PaintLayerSpec(
                        id, name, visible, opacity.coerceIn(0.0, 1.0), safeBlend, asset, alphaLock, clipped, reference,
                        width.coerceIn(0, com.xnotes.core.model.PaintItem.MAX_SIDE * 2),
                        height.coerceIn(0, com.xnotes.core.model.PaintItem.MAX_SIDE * 2),
                    ),
                )
            }
        }
        while (p.hasNext()) p.skipValue()
        p.endArray()
        return out
    }

    /** Only plain asset entries the reader materializes; never a path escaping the bundle. */
    internal fun isSafeAsset(name: String): Boolean =
        name.length in 5..80 && name.startsWith("assets/image-") && name.none { it == '\\' || it == '\u0000' } && ".." !in name
}
