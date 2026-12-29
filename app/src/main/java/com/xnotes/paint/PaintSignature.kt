package com.xnotes.paint

import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** One sampled point of a handwritten signature: normalized pad position and stylus/finger pressure. */
data class SignaturePoint(val x: Float, val y: Float, val pressure: Float = 1f)

/** A continuous pen stroke of a signature. */
data class SignatureStroke(val points: List<SignaturePoint>)

data class SignatureBounds(val minX: Float, val minY: Float, val maxX: Float, val maxY: Float) {
    val width: Float get() = maxX - minX
    val height: Float get() = maxY - minY
}

/** Target rectangle (in output pixels) where a signature is finally drawn. */
data class SignatureBox(val left: Float, val top: Float, val width: Float, val height: Float)

/** Where on the drawing the signature is placed. */
enum class SignaturePosition(val id: String) {
    BOTTOM_RIGHT("bottom_right"),
    BOTTOM_LEFT("bottom_left"),
    TOP_RIGHT("top_right"),
    TOP_LEFT("top_left"),
    BOTTOM_CENTER("bottom_center"),
    CENTER("center");

    companion object {
        fun fromId(id: String?): SignaturePosition = entries.firstOrNull { it.id == id } ?: BOTTOM_RIGHT
    }
}

/** How large the signature is relative to the drawing's shorter side. */
enum class SignatureSize(val id: String, val fraction: Float) {
    SMALL("small", 0.18f),
    MEDIUM("medium", 0.26f),
    LARGE("large", 0.36f);

    companion object {
        fun fromId(id: String?): SignatureSize = entries.firstOrNull { it.id == id } ?: MEDIUM
    }
}

/**
 * A handwritten signature stored once on the device. Points are normalized to the capture pad
 * (0..1), and [aspect] records the pad's width/height so the ink keeps its proportions in any
 * export size. It is drawn only into exported copies, never into editable paint layers.
 */
data class PaintSignature(
    val strokes: List<SignatureStroke> = emptyList(),
    val aspect: Float = 3f,
) {
    val isEmpty: Boolean get() = strokes.all { it.points.isEmpty() } || strokes.isEmpty()

    fun bounds(): SignatureBounds? {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var any = false
        for (s in strokes) for (p in s.points) {
            any = true
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
        }
        if (!any) return null
        // A single tap still needs a non-zero box so it can be rendered as an ink dot.
        if (maxX - minX < 1e-4f) {
            minX -= 0.01f
            maxX += 0.01f
        }
        if (maxY - minY < 1e-4f) {
            minY -= 0.01f
            maxY += 0.01f
        }
        return SignatureBounds(minX, minY, maxX, maxY)
    }

    /**
     * The box in a [canvasW] × [canvasH] drawing where the signature lands for [position] and
     * [size]. The signature's own aspect ratio is preserved and it is inset from corner/edge
     * placements; null for an empty signature or invalid canvas.
     */
    fun targetBox(canvasW: Float, canvasH: Float, position: SignaturePosition, size: SignatureSize): SignatureBox? {
        if (isEmpty || canvasW <= 0f || canvasH <= 0f) return null
        val b = bounds() ?: return null
        val padAspect = if (aspect.isFinite() && aspect > 0.01f) aspect else 3f
        val inkAspect = max(0.05f, (b.width * padAspect) / max(1e-4f, b.height))
        val minSide = min(canvasW, canvasH)
        var w = minSide * size.fraction
        var h = w / inkAspect
        val maxH = minSide * 0.28f
        if (h > maxH) {
            h = maxH
            w = h * inkAspect
        }
        w = w.coerceAtMost(canvasW * 0.9f)
        h = h.coerceAtMost(canvasH * 0.9f)
        val margin = minSide * 0.045f
        val left = when (position) {
            SignaturePosition.BOTTOM_RIGHT, SignaturePosition.TOP_RIGHT -> canvasW - margin - w
            SignaturePosition.BOTTOM_LEFT, SignaturePosition.TOP_LEFT -> margin
            SignaturePosition.BOTTOM_CENTER, SignaturePosition.CENTER -> (canvasW - w) / 2f
        }.coerceIn(0f, max(0f, canvasW - w))
        val top = when (position) {
            SignaturePosition.BOTTOM_RIGHT, SignaturePosition.BOTTOM_LEFT, SignaturePosition.BOTTOM_CENTER -> canvasH - margin - h
            SignaturePosition.TOP_RIGHT, SignaturePosition.TOP_LEFT -> margin
            SignaturePosition.CENTER -> (canvasH - h) / 2f
        }.coerceIn(0f, max(0f, canvasH - h))
        return SignatureBox(left, top, w, h)
    }

    /** The signature's strokes mapped into [box] in output coordinates, preserving pressure. */
    fun mappedPoints(box: SignatureBox): List<List<SignaturePoint>> {
        val b = bounds() ?: return emptyList()
        val bw = max(1e-4f, b.width)
        val bh = max(1e-4f, b.height)
        return strokes.mapNotNull { stroke ->
            if (stroke.points.isEmpty()) return@mapNotNull null
            stroke.points.map { p ->
                SignaturePoint(
                    x = box.left + ((p.x - b.minX) / bw) * box.width,
                    y = box.top + ((p.y - b.minY) / bh) * box.height,
                    pressure = p.pressure.coerceIn(0.05f, 1f),
                )
            }
        }
    }
}

/** Compact, forgiving text codec for the one saved signature (pure Kotlin, easy to test/back up). */
object PaintSignatureCodec {
    const val HEADER = "xnotes-signature-v1"
    private const val MAX_STROKES = 128
    private const val MAX_POINTS = 20_000

    fun encode(signature: PaintSignature): String {
        val out = StringBuilder()
        out.append(HEADER).append('\n')
        out.append("aspect=").append(fmt(signature.aspect)).append('\n')
        var total = 0
        for (stroke in signature.strokes.take(MAX_STROKES)) {
            if (stroke.points.isEmpty()) continue
            val line = StringBuilder("s=")
            var first = true
            for (p in stroke.points) {
                if (total >= MAX_POINTS) break
                if (!first) line.append(';')
                first = false
                line.append(fmt(p.x)).append(',').append(fmt(p.y)).append(',').append(fmt(p.pressure))
                total++
            }
            if (!first) out.append(line).append('\n')
        }
        return out.toString()
    }

    fun decode(text: String?): PaintSignature? {
        if (text.isNullOrBlank()) return null
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.firstOrNull() != HEADER) return null
        var aspect = 3f
        val strokes = ArrayList<SignatureStroke>()
        var total = 0
        for (line in lines.drop(1)) {
            if (line.startsWith("aspect=")) {
                line.removePrefix("aspect=").toFloatOrNull()?.takeIf { it.isFinite() && it in 0.2f..20f }?.let { aspect = it }
                continue
            }
            val body = line.removePrefix("s=")
            if (body == line) continue // unknown key, skip
            val pts = ArrayList<SignaturePoint>()
            for (chunk in body.split(';')) {
                if (chunk.isBlank()) continue
                val parts = chunk.split(',')
                if (parts.size < 2) continue
                val x = parts[0].toFloatOrNull()?.takeIf { it.isFinite() } ?: continue
                val y = parts[1].toFloatOrNull()?.takeIf { it.isFinite() } ?: continue
                val p = parts.getOrNull(2)?.toFloatOrNull()?.takeIf { it.isFinite() } ?: 1f
                pts.add(SignaturePoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f), p.coerceIn(0.05f, 1f)))
                total++
                if (total >= MAX_POINTS) break
            }
            if (pts.isNotEmpty()) strokes.add(SignatureStroke(pts))
            if (strokes.size >= MAX_STROKES || total >= MAX_POINTS) break
        }
        if (strokes.isEmpty()) return null
        return PaintSignature(strokes, aspect)
    }

    private fun fmt(v: Float): String = String.format(Locale.ROOT, "%.4f", v)
}
