package com.xnotes.paint

/**
 * Pure pixel maths for the smudge tool. Smudging carries real ARGB pixels (colour **and** alpha,
 * so pencil grain and soft-brush falloff survive) instead of flattening them to one opaque dab,
 * then blends that carried patch over the destination through a soft brush mask.
 *
 * The hot per-pixel helpers stay in float but avoid divisions and repeated channel normalisations:
 * smudge deposits thousands of pixels per dab on the UI thread, and an alpha division per channel
 * was the dominant cost at large brush sizes.
 */
internal object SmudgeMath {

    private const val INV_255 = 1f / 255f

    /** Mix the carried patch [carried] toward a fresh [sampled] pixel in premultiplied space. */
    fun mixCarried(carried: Int, sampled: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        if (t <= 0f) return carried
        if (t >= 1f) return sampled
        val ac = (carried ushr 24).toFloat()
        val as_ = (sampled ushr 24).toFloat()
        // Premultiplied mix weights in 0..255 alpha units; the /255 denominators cancel.
        val wc = ac * (1f - t)
        val ws = as_ * t
        val oa = wc + ws
        if (oa <= 1e-5f * 255f) return 0
        val r = ((wc * ((carried ushr 16) and 0xFF) + ws * ((sampled ushr 16) and 0xFF)) / oa + 0.5f)
            .toInt().coerceIn(0, 255)
        val g = ((wc * ((carried ushr 8) and 0xFF) + ws * ((sampled ushr 8) and 0xFF)) / oa + 0.5f)
            .toInt().coerceIn(0, 255)
        val b = ((wc * (carried and 0xFF) + ws * (sampled and 0xFF)) / oa + 0.5f)
            .toInt().coerceIn(0, 255)
        val outA = (oa + 0.5f).toInt().coerceIn(0, 255)
        return (outA shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * Deposit [src] over [dst] at [amount]. Source alpha (the original tool's grain/opacity) is kept,
     * and transparent carry does nothing, so smudging never turns a textured stroke into a solid
     * opaque ballpoint mark and never wipes the page when the brush starts on blank paper.
     */
    fun deposit(dst: Int, src: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        val srcA = ((src ushr 24) and 0xFF).toFloat()
        val weightS = srcA * t
        if (weightS <= 0f) return dst
        val dstA = ((dst ushr 24) and 0xFF).toFloat()
        // Same source-over weights as the old normalised form, without the per-channel /255 and /overA
        // divisions: weightS is srcA*t in 0..255 units and weightD is dstA*(1 - srcA*t/255).
        val weightD = dstA * (1f - weightS * INV_255)
        val overA = weightS + weightD
        if (overA <= 1e-5f * 255f) return 0
        // Source-over colour, but alpha is capped at the carried ink's own alpha (or the existing
        // destination alpha) so overlapping dabs approach the source's translucency instead of
        // saturating a grainy pencil into an opaque ballpoint lot.
        val outA = minOf(overA, maxOf(dstA, srcA))
        val invOver = 1f / overA
        val r = ((((src ushr 16) and 0xFF) * weightS + ((dst ushr 16) and 0xFF) * weightD) * invOver + 0.5f)
            .toInt().coerceIn(0, 255)
        val g = ((((src ushr 8) and 0xFF) * weightS + ((dst ushr 8) and 0xFF) * weightD) * invOver + 0.5f)
            .toInt().coerceIn(0, 255)
        val b = (((src and 0xFF) * weightS + (dst and 0xFF) * weightD) * invOver + 0.5f)
            .toInt().coerceIn(0, 255)
        val a = (outA + 0.5f).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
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
}
