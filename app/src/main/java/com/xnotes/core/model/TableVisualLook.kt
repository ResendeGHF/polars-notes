package com.xnotes.core.model

/**
 * Theme-derived table look: a solid card built from the app background and its shades, with
 * accent-coloured outer edges and separators. Every fill is opaque, so alternating rows read as
 * solid surface tones instead of transparent bands over whatever page lies underneath.
 *
 * The canvas [TableItem] and rich-text flow tables share this palette through [current], which
 * the host installs from the active theme. [of] derives a matching set from any surface/accent
 * pair, which keeps a table's own tint override in the same solid family.
 */
data class TableVisualLook(
    /** Opaque solid card behind the whole table. */
    val surface: Rgba,
    /** Opaque header-row shade. */
    val headerFill: Rgba,
    /** Opaque shade for alternating body rows. */
    val bandFill: Rgba,
    /** Solid inner grid separators. */
    val separator: Rgba,
    /** Solid outer frame / margin edge. */
    val outerBorder: Rgba,
    /** Accent the header and lines derive from. */
    val accent: Rgba,
) {
    /** The same solid surface, with header/lines derived from a user-chosen [tint] instead. */
    fun withTint(tint: Rgba): TableVisualLook =
        if (tint.withAlpha(255) == accent) this else of(surface, tint)

    companion object {
        fun of(surface: Rgba, accent: Rgba): TableVisualLook {
            val s = surface.withAlpha(255)
            val a = accent.withAlpha(255)
            val dark = s.luminance() < 0.45
            val header = mix(s, a, if (dark) 0.26 else 0.16)
            val band = mix(s, Rgba(255, 255, 255, 255), if (dark) 0.055 else 0.62)
            val separator = mix(s, a, if (dark) 0.42 else 0.28)
            val outer = mix(a, s, if (dark) 0.10 else 0.0)
            return TableVisualLook(
                surface = s,
                headerFill = header,
                bandFill = band,
                separator = separator,
                outerBorder = outer,
                accent = a,
            )
        }

        private fun mix(a: Rgba, b: Rgba, t: Double): Rgba {
            val k = t.coerceIn(0.0, 1.0)
            fun ch(x: Int, y: Int) = (x + (y - x) * k).toInt().coerceIn(0, 255)
            return Rgba(ch(a.r, b.r), ch(a.g, b.g), ch(a.b, b.b), 255)
        }

        val DEFAULT: TableVisualLook = of(Rgba(242, 241, 246, 255), Rgba(64, 96, 180, 255))

        @Volatile
        var current: TableVisualLook = DEFAULT
    }
}
