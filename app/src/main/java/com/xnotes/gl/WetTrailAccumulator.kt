package com.xnotes.gl

/**
 * Incremental bookkeeping for a persistent front-buffered trail.
 *
 * The front layer keeps what was drawn into it, so every frame paints only the
 * polyline points that arrived since the previous frame (carrying the last drawn
 * point for continuity). A buffer resize or a shrinking point list (new stroke after
 * a page handover) falls back to drawing the whole polyline at once.
 *
 * Pure Kotlin, no Android dependencies: unit-tested.
 */
class WetTrailAccumulator {

    /** New segments to draw this frame, plus whether they replace rather than extend. */
    data class Drain(val segments: FloatArray, val fullRedraw: Boolean)

    private var drawnPoints = 0
    private var bufW = 0
    private var bufH = 0

    fun advance(total: FloatArray, w: Int, h: Int): Drain {
        if (total.isEmpty()) return Drain(FloatArray(0), false)
        val totalPoints = total.size / 2
        if (w != bufW || h != bufH || totalPoints < drawnPoints) {
            bufW = w
            bufH = h
            drawnPoints = totalPoints
            return Drain(total.copyOf(), true)
        }
        if (totalPoints == drawnPoints) return Drain(FloatArray(0), false)
        // Carry the last drawn point so the new run joins without a gap.
        val from = (drawnPoints - 1).coerceAtLeast(0) * 2
        drawnPoints = totalPoints
        return Drain(total.copyOfRange(from, total.size), false)
    }

    fun reset() {
        drawnPoints = 0
        bufW = 0
        bufH = 0
    }
}
