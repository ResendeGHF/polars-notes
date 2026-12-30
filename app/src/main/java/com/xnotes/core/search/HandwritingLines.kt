package com.xnotes.core.search

import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Stroke
import kotlin.math.max
import kotlin.math.min

/** A group of pen strokes recognized as one handwriting line/block, with its page-space bounds. */
class HandwritingLine(val strokes: List<Stroke>, val bounds: Rect)

/**
 * Spatial pre-pass for handwriting OCR: sorts strokes into reading-order line blocks in
 * O(n log n) time, avoiding one model invocation per freehand stroke. Strokes are never copied;
 * only their raw sample extents are read.
 */
object HandwritingLines {
    private const val LINE_GAP_FACTOR = 0.85
    private const val MIN_LINE_GAP = 8.0
    private const val BLOCK_GAP_FACTOR = 4.0
    private const val MIN_BLOCK_GAP = 80.0

    private class Box(val stroke: Stroke, val minX: Double, val minY: Double, val maxX: Double, val maxY: Double) {
        val bounds: Rect get() = Rect(minX, minY, maxX - minX, maxY - minY)
        val centerY: Double get() = (minY + maxY) / 2.0
    }

    fun group(strokes: List<Stroke>): List<HandwritingLine> {
        if (strokes.isEmpty()) return emptyList()
        val boxes = ArrayList<Box>(strokes.size)
        for (s in strokes) {
            if (!s.hasSamples) continue
            var minX = Double.POSITIVE_INFINITY
            var minY = Double.POSITIVE_INFINITY
            var maxX = Double.NEGATIVE_INFINITY
            var maxY = Double.NEGATIVE_INFINITY
            s.forEachSample { x, y, _, _, _ ->
                if (x.isFinite() && y.isFinite()) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
            if (minX.isFinite() && minY.isFinite()) boxes.add(Box(s, minX, minY, maxX, maxY))
        }
        if (boxes.isEmpty()) return emptyList()

        val heights = DoubleArray(boxes.size) { max(4.0, boxes[it].maxY - boxes[it].minY) }
        heights.sort()
        val medianH = heights[heights.size / 2]
        val lineGap = max(MIN_LINE_GAP, medianH * LINE_GAP_FACTOR)
        val blockGap = max(MIN_BLOCK_GAP, medianH * BLOCK_GAP_FACTOR)

        boxes.sortWith(compareBy<Box> { it.centerY }.thenBy { it.minX })
        val rows = ArrayList<ArrayList<Box>>()
        var row = ArrayList<Box>()
        var lastY = Double.NaN
        for (b in boxes) {
            if (row.isNotEmpty() && b.centerY - lastY > lineGap) {
                rows.add(row)
                row = ArrayList()
            }
            row.add(b)
            lastY = b.centerY
        }
        if (row.isNotEmpty()) rows.add(row)

        val out = ArrayList<HandwritingLine>(rows.size)
        for (r in rows) {
            r.sortBy { it.minX }
            var block = ArrayList<Box>()
            var right = Double.NEGATIVE_INFINITY
            fun emit() {
                if (block.isEmpty()) return
                var minX = Double.POSITIVE_INFINITY
                var minY = Double.POSITIVE_INFINITY
                var maxX = Double.NEGATIVE_INFINITY
                var maxY = Double.NEGATIVE_INFINITY
                val ordered = ArrayList<Stroke>(block.size)
                for (box in block) {
                    ordered.add(box.stroke)
                    if (box.minX < minX) minX = box.minX
                    if (box.maxX > maxX) maxX = box.maxX
                    if (box.minY < minY) minY = box.minY
                    if (box.maxY > maxY) maxY = box.maxY
                }
                val pad = 2.0
                out.add(HandwritingLine(ordered, Rect(minX - pad, minY - pad, maxX - minX + pad * 2, maxY - minY + pad * 2)))
                block = ArrayList()
                right = Double.NEGATIVE_INFINITY
            }
            for (b in r) {
                if (block.isNotEmpty() && b.minX - right > blockGap) emit()
                block.add(b)
                right = max(right, b.maxX)
            }
            emit()
        }
        return out
    }
}
