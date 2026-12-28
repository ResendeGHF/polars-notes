package com.xnotes.paint

import kotlin.math.roundToInt

/**
 * Pure pixel maths for the smudge tool. Smudging carries real ARGB pixels (colour **and** alpha,
 * so pencil grain and soft-brush falloff survive) instead of flattening them to one opaque dab,
 * then blends that carried patch over the destination through a soft brush mask.
 */
internal object SmudgeMath {

    /** Mix the carried patch [carried] toward a fresh [sampled] pixel in premultiplied space. */
    fun mixCarried(carried: Int, sampled: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        if (t <= 0f) return carried
        if (t >= 1f) return sampled
        val ca = alpha(carried) / 255f
        val sa = alpha(sampled) / 255f
        val oa = ca + (sa - ca) * t
        if (oa <= 1e-5f) return 0
        val cr = red(carried) / 255f * ca
        val cg = green(carried) / 255f * ca
        val cb = blue(carried) / 255f * ca
        val sr = red(sampled) / 255f * sa
        val sg = green(sampled) / 255f * sa
        val sb = blue(sampled) / 255f * sa
        val r = ((cr + (sr - cr) * t) / oa * 255f).roundToInt().coerceIn(0, 255)
        val g = ((cg + (sg - cg) * t) / oa * 255f).roundToInt().coerceIn(0, 255)
        val b = ((cb + (sb - cb) * t) / oa * 255f).roundToInt().coerceIn(0, 255)
        return argb((oa * 255f).roundToInt().coerceIn(0, 255), r, g, b)
    }

    /**
     * Deposit [src] over [dst] at [amount]. Source alpha (the original tool's grain/opacity) is kept,
     * and transparent carry does nothing, so smudging never turns a textured stroke into a solid
     * opaque ballpoint mark and never wipes the page when the brush starts on blank paper.
     */
    fun deposit(dst: Int, src: Int, amount: Float): Int {
        val carriedA = alpha(src) / 255f
        val sa = carriedA * amount.coerceIn(0f, 1f)
        if (sa <= 0f) return dst
        val da = alpha(dst) / 255f
        val overA = sa + da * (1f - sa)
        if (overA <= 1e-5f) return 0
        // Source-over colour, but alpha is capped at the carried ink's own alpha (or the existing
        // destination alpha) so overlapping dabs approach the source's translucency instead of
        // saturating a grainy pencil into an opaque ballpoint lot.
        val outA = minOf(overA, maxOf(da, carriedA))
        val r = ((red(src) / 255f * sa + red(dst) / 255f * da * (1f - sa)) / overA * 255f)
            .roundToInt().coerceIn(0, 255)
        val g = ((green(src) / 255f * sa + green(dst) / 255f * da * (1f - sa)) / overA * 255f)
            .roundToInt().coerceIn(0, 255)
        val b = ((blue(src) / 255f * sa + blue(dst) / 255f * da * (1f - sa)) / overA * 255f)
            .roundToInt().coerceIn(0, 255)
        return argb((outA * 255f).roundToInt().coerceIn(0, 255), r, g, b)
    }

    /**
     * Brush falloff for normalised distance [distanceRatio] (0 at centre, 1 at rim). [softness] 0
     * gives a crisp anti-aliased rim, 1 feathers all the way from the centre.
     */
    fun edgeMask(distanceRatio: Float, softness: Float): Float {
        val u = distanceRatio.coerceIn(0f, 1f)
        if (u >= 1f) return 0f
        val soft = softness.coerceIn(0f, 1f)
        if (soft <= 1e-4f) return 1f
        val inner = 1f - soft
        if (u <= inner) return 1f
        val k = ((u - inner) / soft).coerceIn(0f, 1f)
        val smooth = k * k * (3f - 2f * k)
        return 1f - smooth
    }

    /** Deterministic [0,1) paper-grain noise for the brush-picker dry media mask. */
    fun grain(x: Int, y: Int, seed: Int): Float {
        var h = x * 374761393 + y * 668265263 + seed * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 65535f
    }

    private fun alpha(c: Int) = (c ushr 24) and 0xFF
    private fun red(c: Int) = (c ushr 16) and 0xFF
    private fun green(c: Int) = (c ushr 8) and 0xFF
    private fun blue(c: Int) = c and 0xFF
    private fun argb(a: Int, r: Int, g: Int, b: Int) =
        (a shl 24) or (r shl 16) or (g shl 8) or b
}
