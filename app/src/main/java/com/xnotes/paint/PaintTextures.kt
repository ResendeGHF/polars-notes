package com.xnotes.paint

/** Procedural texture presets that can be placed on a new paint layer. */
enum class PaintTextureKind(val id: String) {
    PAPER("paper"),
    CANVAS("canvas"),
    LINEN("linen"),
    NOISE("noise"),
    DOTS("dots"),
    STRIPES("stripes"),
    CROSSHATCH("crosshatch"),
    HEX("hex"),
    GRID("grid");

    companion object {
        fun fromId(id: String?): PaintTextureKind = entries.firstOrNull { it.id == id } ?: PAPER
    }
}
