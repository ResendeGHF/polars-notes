package com.xnotes.core.model

import com.xnotes.core.geometry.Affine
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.pal.BlendMode
import com.xnotes.core.pal.Renderer
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** One raster layer of a [PaintItem]. Its [image] is a file-backed PNG (1x1 for a blank/solid fill). */
class PaintLayer(
    val id: Int,
    var name: String,
    var visible: Boolean = true,
    var opacity: Double = 1.0,
    var blend: String = "normal",
    var image: ImageData,
    var alphaLock: Boolean = false,
    var clipped: Boolean = false,
    /** Editor-only background reference image: visible while painting, excluded from renders/exports. */
    var reference: Boolean = false,
) {
    fun copyForPaint(): PaintLayer = PaintLayer(id, name, visible, opacity, blend, image, alphaLock, clipped, reference)
}

/** Blend names recognised by [PaintItem] and the paint editor. */
val PAINT_BLENDS: List<String> = listOf("normal", "multiply", "screen", "overlay", "darken", "lighten", "add")

fun paintBlendMode(blend: String): BlendMode = when (blend) {
    "multiply" -> BlendMode.MULTIPLY
    "screen" -> BlendMode.SCREEN
    "overlay" -> BlendMode.OVERLAY
    "darken" -> BlendMode.DARKEN
    "lighten" -> BlendMode.LIGHTEN
    "add" -> BlendMode.ADD
    else -> BlendMode.SRC_OVER
}

/**
 * A pixel painting placed in a note or canvas. Unlike [ImageItem], which holds one bitmap, a
 * painting keeps its stack of editable paint layers (each file-backed PNG) plus its pixel size.
 * The document keeps only metadata and file references; the full-resolution layer bitmaps are
 * decoded on demand for rendering and edited by the tiled paint editor. In both native bundles
 * the layers travel as STORED assets of the existing `assets/image-NNN.png` naming scheme, and
 * the manifest item carries only their small metadata, so `.pnote`/`.pcanva` stay compatible.
 */
class PaintItem(
    var rect: Rect,
    val width: Int,
    val height: Int,
    val layers: MutableList<PaintLayer>,
    /** Free rotation about [rect]'s centre, radians clockwise. */
    var angle: Double = 0.0,
    /**
     * Drawing-reference preset id shown only as an editor overlay (never painted into layers or
     * included in exports/previews). Null means plain paper.
     */
    var reference: String? = null,
    /** Whether the eye button currently shows [reference] in the paint editor. */
    var referenceVisible: Boolean = true,
    /** Canvas resolution chosen for this painting (used for physical dimensions/export metadata). */
    var dpi: Int = PageSize.DEFAULT_DPI,
    /** Colour profile id from [PaintProfiles] (RGB or CMYK). */
    var colorProfile: String = PaintProfiles.DEFAULT_ID,
    /**
     * Flattened high-quality preview (lossless PNG, transparent where the artwork is) of visible
     * artwork layers, used for fast single-bitmap rendering on notes/canvas and as the embedded
     * appearance after editing. Null falls back to compositing the editable layers (legacy bundles
     * before the first save).
     */
    var preview: ImageData? = null,
) : CanvasItem, Resizable {
    override val kind: String get() = KIND
    override var layer: Int = 0
    override val resizable: Boolean get() = true
    override var locked: Boolean = false
    var uid: String = ""
    override var link: String? = null
    override var group: Int? = null
    override var omittedBy: Int = 0
    override var sync: SyncMark? = null

    /** Bumped whenever the layer stack's pixels change, so cached previews know to redraw. */
    var contentRevision: Long = 0L

    private fun rectangles(): List<Rect> = listOf(rect)

    override fun paint(r: Renderer) {
        if (rect.w <= 0.0 || rect.h <= 0.0) return
        // Flattened preview: one decoded bitmap instead of N layer bitmaps. This removes layer
        // arrival-order flicker during fast zoom/pan and is much cheaper to draw/decode.
        preview?.takeIf { it.file.isFile }?.let { p ->
            r.drawImageLayer(p, rect, angle, 1.0, BlendMode.SRC_OVER)
            return
        }
        for (layer in layers) {
            if (!layer.visible || layer.reference) continue
            val alpha = layer.opacity.coerceIn(0.0, 1.0)
            if (alpha <= 0.0) continue
            // Single-bitmap layers can composite directly with paint alpha/blend on capable
            // backends, avoiding a full-rect saveLayer per translucent or blended layer.
            r.drawImageLayer(layer.image, rect, angle, alpha, paintBlendMode(layer.blend))
        }
    }

    override fun bounds(): Rect = if (angle == 0.0) rect else Rect.bounding(corners())

    /** The turned rect's four corners, in the item's own space. */
    fun corners(): List<Pt> {
        val cs = cos(angle)
        val sn = sin(angle)
        val c = rect.center
        return listOf(
            Pt(rect.left, rect.top), Pt(rect.right, rect.top),
            Pt(rect.right, rect.bottom), Pt(rect.left, rect.bottom),
        ).map {
            val dx = it.x - c.x
            val dy = it.y - c.y
            Pt(c.x + dx * cs - dy * sn, c.y + dx * sn + dy * cs)
        }
    }

    fun unturn(p: Pt): Pt {
        if (angle == 0.0) return p
        val cs = cos(angle)
        val sn = sin(angle)
        val c = rect.center
        val dx = p.x - c.x
        val dy = p.y - c.y
        return Pt(c.x + dx * cs + dy * sn, c.y - dx * sn + dy * cs)
    }

    override fun translate(dx: Double, dy: Double) {
        rect = rect.translate(dx, dy)
    }

    override fun contains(p: Pt): Boolean = rect.contains(unturn(p))

    override fun centroid(): Pt = rect.center

    override fun intersectsCircle(cx: Double, cy: Double, radius: Double): Boolean =
        rect.distanceTo(unturn(Pt(cx, cy))) <= radius

    override fun geometry(): GeoHandle = RectHandle(rect)

    override fun setGeometry(handle: GeoHandle) {
        if (handle is RectHandle) rect = handle.rect
    }

    override fun snapshotGeometry(): GeometrySnapshot = PaintSnapshot(rect, angle)

    override fun restoreGeometry(snap: GeometrySnapshot) {
        if (snap is PaintSnapshot) {
            rect = snap.rect
            angle = snap.angle
        }
    }

    /** Scale the box about its mapped centre; a rotation turns it about the same point. */
    override fun applyTransform(t: Affine) {
        val c = t.apply(rect.center)
        val ca = cos(angle)
        val sa = sin(angle)
        val wScale = hypot(t.a * ca + t.c * sa, t.b * ca + t.d * sa)
        val hScale = hypot(-t.a * sa + t.c * ca, -t.b * sa + t.d * ca)
        val w = rect.w * wScale
        val h = rect.h * hScale
        rect = Rect(c.x - w / 2.0, c.y - h / 2.0, w, h)
        angle += t.rotationAngle
    }

    companion object {
        const val KIND = "paint"
        const val MAX_SIDE = 8192
        const val MAX_LAYERS = 64
    }
}

data class PaintSnapshot(val rect: Rect, val angle: Double) : GeometrySnapshot
