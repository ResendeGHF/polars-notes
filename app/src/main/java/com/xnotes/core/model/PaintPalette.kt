package com.xnotes.core.model

import java.util.Base64

/** A named paint colour palette: a built-in preset or a user-created custom palette. */
data class PaintPalette(
    val id: String,
    val name: String,
    val colors: List<Rgba>,
    val builtIn: Boolean = false,
) {
    fun normalized(): PaintPalette = copy(
        id = id.take(48),
        name = name.trim().take(80).ifEmpty { "Palette" },
        colors = colors.take(MAX_COLORS).map {
            Rgba(it.r.coerceIn(0, 255), it.g.coerceIn(0, 255), it.b.coerceIn(0, 255), 255)
        },
    )

    companion object {
        const val MAX_COLORS = 64
    }
}

object PaintPalettes {
    const val DEFAULT_ID = "builtin_essentials"

    private fun rgb(hex: Int): Rgba = Rgba((hex shr 16) and 0xFF, (hex shr 8) and 0xFF, hex and 0xFF, 255)
    private fun palette(id: String, name: String, vararg colors: Int) =
        PaintPalette(id, name, colors.map(::rgb), builtIn = true)

    /** Pre-defined painting palettes shown in the palette picker and toolbar. */
    val BUILT_IN: List<PaintPalette> = listOf(
        palette(
            DEFAULT_ID, "Essentials",
            0x000000, 0x404040, 0x808080, 0xC0C0C0, 0xFFFFFF, 0xE53935,
            0xFB8C00, 0xFDD835, 0x43A047, 0x00897B, 0x1E88E5, 0x8E24AA,
        ),
        palette(
            "builtin_rainbow", "Rainbow",
            0xE53935, 0xF4511E, 0xFB8C00, 0xFDD835, 0xC0CA33, 0x7CB342,
            0x43A047, 0x00ACC1, 0x1E88E5, 0x3949AB, 0x8E24AA, 0xD81B60,
        ),
        palette(
            "builtin_pastel", "Pastel",
            0xFFCDD2, 0xFFE0B2, 0xFFF9C4, 0xC8E6C9, 0xB2EBF2, 0xBBDEFB,
            0xC5CAE9, 0xE1BEE7, 0xF8BBD0, 0xD7CCC8, 0xCFD8DC, 0xF5F5F5,
        ),
        palette(
            "builtin_earth", "Earth tones",
            0x3E2723, 0x5D4037, 0x795548, 0x8D6E63, 0xA1887F, 0xBCAAA4,
            0xD7CCC8, 0xEFEBE9, 0x6D4C41, 0x9E6B4B, 0xB08968, 0x7F8C8D,
        ),
        palette(
            "builtin_neon", "Neon",
            0xFF1744, 0xFF9100, 0xFFEA00, 0x76FF03, 0x00E676, 0x1DE9B6,
            0x00E5FF, 0x00B0FF, 0x2979FF, 0x651FFF, 0xD500F9, 0xF50057,
        ),
        palette(
            "builtin_skin", "Skin tones",
            0xFFE0BD, 0xFFCD94, 0xF1C27D, 0xE0AC69, 0xC68642, 0x8D5524,
            0xFFDBAC, 0xF1C27D, 0xE5B887, 0xD49E6B, 0xB07A4F, 0x6F4A2F,
        ),
        palette(
            "builtin_watercolor", "Watercolor",
            0x8DA9C4, 0x9CADCE, 0x7EB5A6, 0x9FC490, 0xD4E09B, 0xF4E285,
            0xE5A27D, 0xD98C8C, 0xB08497, 0x8E7DBE, 0x6D9DC5, 0x9BB7D4,
        ),
        palette(
            "builtin_vintage", "Vintage",
            0x2F3E46, 0x354F52, 0x52796F, 0x84A98C, 0xCAD2C5, 0xE9D8A6,
            0xD4A373, 0xBC6C25, 0x9C6644, 0x7F5539, 0x6B705C, 0xA5A58D,
        ),
        palette(
            "builtin_ocean", "Ocean",
            0x03045E, 0x023E8A, 0x0077B6, 0x0096C7, 0x00B4D8, 0x48CAE4,
            0x90E0EF, 0xCAF0F8, 0xADE8F4, 0x006D77, 0x83C5BE, 0xEDF6F9,
        ),
        palette(
            "builtin_grayscale", "Grayscale",
            0x000000, 0x1C1C1C, 0x333333, 0x4D4D4D, 0x666666, 0x808080,
            0x999999, 0xB3B3B3, 0xCCCCCC, 0xE0E0E0, 0xF2F2F2, 0xFFFFFF,
        ),
        palette(
            "builtin_sunset", "Sunset",
            0x2B193D, 0x4B2E5C, 0x7B3F61, 0xA84E61, 0xD65D5D, 0xF07E4F,
            0xF6A04B, 0xFFC75F, 0xFFE08A, 0xC94C7C, 0x9A3B7C, 0x5C2B6B,
        ),
    )

    val ALL_IDS: Set<String> = BUILT_IN.map { it.id }.toSet()

    fun find(id: String?, custom: List<PaintPalette>): PaintPalette =
        BUILT_IN.firstOrNull { it.id == id }
            ?: custom.firstOrNull { it.id == id }
            ?: BUILT_IN.first()

    fun isBuiltIn(id: String?): Boolean = id in ALL_IDS

    fun newCustomId(existing: List<PaintPalette>): String {
        val used = (customIds(existing) + ALL_IDS).toHashSet()
        var n = 1
        while ("custom_$n" in used) n++
        return "custom_$n"
    }

    fun customIds(palettes: List<PaintPalette>): List<String> = palettes.filter { !it.builtIn }.map { it.id }
}

/** Compact, forgiving persistence codec for custom palettes (pure Kotlin, unit-testable). */
object PaintPaletteCodec {
    const val HEADER = "xnotes-palettes-v1"
    private val SAFE_ID = Regex("[A-Za-z0-9_-]{1,48}")

    fun encode(palettes: List<PaintPalette>): String {
        val out = StringBuilder()
        out.append(HEADER).append('\n')
        for (p in palettes.take(100)) {
            val clean = p.normalized()
            if (clean.colors.isEmpty() || !SAFE_ID.matches(clean.id)) continue
            val name = Base64.getUrlEncoder().withoutPadding().encodeToString(clean.name.toByteArray(Charsets.UTF_8))
            val colors = clean.colors.joinToString(",") {
                "%06x".format((it.r shl 16) or (it.g shl 8) or it.b)
            }
            out.append(clean.id).append('\t').append(name).append('\t').append(colors).append('\n')
        }
        return out.toString()
    }

    fun decode(text: String?): List<PaintPalette> {
        if (text.isNullOrBlank()) return emptyList()
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.firstOrNull() != HEADER) return emptyList()
        val out = ArrayList<PaintPalette>()
        val seen = HashSet<String>()
        for (line in lines.drop(1)) {
            if (out.size >= 100) break
            val parts = line.split('\t')
            if (parts.size != 3) continue
            val id = parts[0].takeIf { SAFE_ID.matches(it) } ?: continue
            if (id in PaintPalettes.ALL_IDS || !seen.add(id)) continue
            val name = runCatching {
                val bytes = Base64.getUrlDecoder().decode(parts[1])
                val decoded = Charsets.UTF_8.newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(bytes))
                    .toString()
                decoded.trim().take(80)
            }.getOrNull()?.takeIf { it.isNotEmpty() && it.none { ch -> ch.isISOControl() || ch == '\uFFFD' } } ?: continue
            val colors = ArrayList<Rgba>()
            for (tok in parts[2].split(',')) {
                if (colors.size >= PaintPalette.MAX_COLORS) break
                val h = tok.trim()
                if (h.length != 6) continue
                val c = Rgba.fromHex("#$h") ?: continue
                colors.add(c.copy(a = 255))
            }
            if (colors.isNotEmpty()) out.add(PaintPalette(id, name, colors, builtIn = false))
        }
        return out
    }
}
