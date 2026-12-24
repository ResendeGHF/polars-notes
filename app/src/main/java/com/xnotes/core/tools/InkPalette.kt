package com.xnotes.core.tools

import com.xnotes.core.model.Rgba

/** The preset ink colours (spec 04 §4). Ink colour is global across stroke tools. */
object InkPalette {
    private fun hex(rgb: Int) = Rgba((rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF, 255)

    /** The default seven picker colours: white, blue, red, green, orange, gray, yellow. */
    private val defaults = listOf(
        Rgba(234, 234, 234, 255), Rgba(21, 72, 144, 255), Rgba(180, 30, 34, 255),
        Rgba(24, 106, 59, 255), Rgba(180, 83, 9, 255), Rgba(149, 149, 149, 255),
        Rgba(255, 235, 0, 255),
    )

    /** The toolbar swatches on dark chrome: the default picker colours first, then the older extra set. */
    val dark = defaults + listOf(
        hex(0x5C8CFF), hex(0xFF913C), hex(0xBEF03C), hex(0x58C4FF), hex(0x8E8E96),
        hex(0xB98257), hex(0x7B8FE6), hex(0x141414),
    )

    /** The same default picker colours on light chrome, then the older extra set. */
    val light = defaults + listOf(
        hex(0x2457E0), hex(0xE0661A), hex(0x5E9A0A), hex(0x0A84C2), hex(0x6E6E78),
        hex(0x8B5A2E), hex(0x283C8C), hex(0xECECEC),
    )

    val DEFAULT = dark[0]

    /** What a stroke, tape or shape saved without a colour has always loaded as; pinned, it must not follow [DEFAULT]. */
    val LEGACY = Rgba(0, 230, 118, 255)

    /** The one swatch set before light and dark had their own, to tell an untouched set from an edited one. */
    val legacyPresets = listOf(
        LEGACY, hex(0xECECEC), hex(0xFF5C5C), hex(0xFFC740), hex(0x58C4FF), hex(0xC786FF), hex(0x808080),
        hex(0xFF913C), hex(0xFF69B4), hex(0x4678FF), hex(0xBEF03C), hex(0x00BEB4), hex(0xA06E46), hex(0x283C8C), hex(0x141414),
    )

    /** Most swatches the toolbar can show; one per preset. */
    val MAX_SWATCHES = dark.size
}
