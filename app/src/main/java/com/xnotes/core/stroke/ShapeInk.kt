package com.xnotes.core.stroke

import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.StickyNoteItem
import com.xnotes.core.model.Stroke
import com.xnotes.core.vector.PathFlattener

/**
 * Ink forms of a geometric [ShapeItem], used where only ink can live:
 * a sticky note's note-local content and a highlighter's snapped trace.
 */
object ShapeInk {
    /** How far a flattened trace may stray from the true curve, in content px. */
    private const val TOLERANCE = 0.25

    /**
     * [shape]'s stroked paths redrawn as constant-width, straight ink, one stroke per contour.
     * The replacement keeps the pen tool's colour, translucency and neon settings while taking
     * the snapped shape's outline width and dash rhythm, so it looks like the shape it stands for.
     */
    fun trace(shape: ShapeItem, like: Stroke): List<Stroke> {
        if (shape.strokeWidth <= 0.0) return emptyList()
        val config = like.config.copy(
            baseWidth = shape.strokeWidth,
            pressureEnabled = false,
            pressureMinFactor = 1.0,
            directionStrength = 0.0,
            speedStrength = 0.0,
            taperEnabled = false,
            taperMinFactor = 0.0,
            rgba = shape.strokeRgba,
            neon = shape.neon,
            neonStrength = shape.neonStrength,
            dashLength = shape.dashLength,
            dashGap = shape.dashGap,
        )
        val out = ArrayList<Stroke>()
        for (path in shape.paths()) {
            if (!path.role.strokes) continue
            for (contour in path.contours) {
                val pts = PathFlattener.flatten(contour, TOLERANCE).toMutableList()
                if (contour.closed && pts.size > 1) pts += pts.first()
                if (pts.size < 2) continue
                val stroke = Stroke(
                    like.tool,
                    config,
                    pts.map { Sample(it.x, it.y, 1.0) },
                    like.speedScale,
                    straight = true,
                    smoothScale = like.smoothScale,
                )
                stroke.finished = true
                out += stroke
            }
        }
        return out
    }

    /**
     * Rebase page/content-space [strokes] into an expanded sticky's note-local coordinates,
     * clamping every sample to the paper so no part of a snapped shape can live outside the note.
     */
    fun noteLocal(strokes: List<Stroke>, target: StickyNoteItem): List<Stroke> = strokes.map { stroke ->
        val rect = target.rect
        val local = stroke.samples.map {
            val x = it.x.coerceIn(rect.left, rect.right)
            val y = it.y.coerceIn(rect.top, rect.bottom)
            Sample(x - rect.x, y - rect.y, it.pressure, it.t)
        }
        Stroke(stroke.tool, stroke.config, local, stroke.speedScale, stroke.straight, stroke.smoothScale).also {
            it.finished = true
        }
    }
}
