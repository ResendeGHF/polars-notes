package com.xnotes.core.stroke

import kotlin.math.pow

/**
 * The pencil's look — a dry, grainy graphite stroke modelled on the Gyrfalcon paint brush.
 *
 * The grain pattern is phase-shifted per stroke from its first sample, so live and committed ink
 * share the same tooth and separate strokes layer without re-inking the same speckles. Pressure
 * drives both a gentle width change (in normal stroke geometry) and the graphite density/shade
 * maps below. All constants are mirrored by the GL pencil shader and the paged bitmap tiles.
 */
data class PencilStyle(
    /** Grain tile phase in tile units, from the stroke's first sample. */
    val phaseX: Double,
    /** Grain tile phase in tile units, from the stroke's first sample. */
    val phaseY: Double,
) {
    companion object {
        /** Pressure bands used by the paged renderer so one fill covers a whole stretch at one tone. */
        const val BANDS = 6

        /** Density at zero pressure, added at full pressure, and the curve between. */
        const val DENSITY_BASE = 0.48
        const val DENSITY_SPAN = 0.40
        const val DENSITY_GAMMA = 0.72
        const val DENSITY_MAX = 0.90

        /** Grain colour mix toward white at zero pressure, and at full pressure. */
        const val SHADE_BASE = 0.42
        const val SHADE_SPAN = 0.58
        const val SHADE_GAMMA = 0.72

        /** Stable style for a stroke starting at ([firstX], [firstY]). */
        fun of(firstX: Double, firstY: Double): PencilStyle {
            // Quantize exactly as the save format does (two decimals, half-up), so a saved stroke
            // reloads with the same phase and its grain never jumps on reopen.
            val qx = java.lang.Math.round(firstX * 100.0)
            val qy = java.lang.Math.round(firstY * 100.0)
            var h = qx * 0x8DA6B343L + qy * 0xD8163841L + 0x9E3779B9L
            h = h xor (h ushr 13)
            h *= 0x5BD1E995L
            h = h xor (h ushr 15)
            val a = (h ushr 11) % 1000L
            val b = (h ushr 29) % 1000L
            return PencilStyle(phaseX = a / 1000.0, phaseY = b / 1000.0)
        }

        fun effectivePressure(p: Double): Double =
            if (p.isNaN()) 0.0 else p.coerceIn(0.0, 1.0)

        /** Graphite coverage in [0, DENSITY_MAX]. */
        fun densityFor(p: Double): Double {
            val pe = effectivePressure(p)
            return ((DENSITY_BASE + DENSITY_SPAN * pe.pow(DENSITY_GAMMA)) * 1.0).coerceIn(0.0, DENSITY_MAX)
        }

        /** Ink colour mix in [0, 1]: lower is lighter graphite. */
        fun shadeFor(p: Double): Double {
            val pe = effectivePressure(p)
            return (SHADE_BASE + SHADE_SPAN * pe.pow(SHADE_GAMMA)).coerceIn(0.0, 1.0)
        }

        fun bandOf(p: Double): Int =
            (effectivePressure(p) * BANDS).toInt().coerceIn(0, BANDS - 1)

        fun bandDensity(band: Int): Double =
            densityFor((band.coerceIn(0, BANDS - 1) + 0.5) / BANDS)

        fun bandShade(band: Int): Double =
            shadeFor((band.coerceIn(0, BANDS - 1) + 0.5) / BANDS)
    }
}
