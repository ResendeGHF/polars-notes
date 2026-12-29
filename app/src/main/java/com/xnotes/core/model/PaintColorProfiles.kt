package com.xnotes.core.model

/** RGB or CMYK canvas colour space, as ProCraft and Krita organise profiles. */
enum class PaintProfileSpace(val id: String) {
    RGB("rgb"),
    CMYK("cmyk");

    companion object {
        fun fromId(id: String?): PaintProfileSpace = entries.firstOrNull { it.id == id } ?: RGB
    }
}

/** One selectable canvas colour profile; [id] is persisted in painting metadata. */
data class PaintColorProfile(val id: String, val name: String, val space: PaintProfileSpace)

/**
 * Built-in drawing-canvas profiles. RGB includes ProCraft's five built-in profiles plus Adobe RGB;
 * CMYK includes ProCraft's Generic CMYK plus common press profiles used alongside Krita.
 */
object PaintProfiles {
    const val DEFAULT_ID = "srgb"

    val RGB: List<PaintColorProfile> = listOf(
        PaintColorProfile("display_p3", "Display P3", PaintProfileSpace.RGB),
        PaintColorProfile("srgb", "sRGB IEC61966-2.1", PaintProfileSpace.RGB),
        PaintColorProfile("srgb_v4_appearance", "sRGB v4 ICC Appearance", PaintProfileSpace.RGB),
        PaintColorProfile("srgb_v4_preference", "sRGB v4 ICC Preference", PaintProfileSpace.RGB),
        PaintColorProfile("srgb_v4_preference_display", "sRGB v4 ICC Preference Display Class", PaintProfileSpace.RGB),
        PaintColorProfile("adobe_rgb", "Adobe RGB (1998)", PaintProfileSpace.RGB),
    )

    val CMYK: List<PaintColorProfile> = listOf(
        PaintColorProfile("generic_cmyk", "Generic CMYK", PaintProfileSpace.CMYK),
        PaintColorProfile("swop_v2", "U.S. Web Coated (SWOP) v2", PaintProfileSpace.CMYK),
        PaintColorProfile("fogra39", "Coated FOGRA39 (ISO 13664-2:2004)", PaintProfileSpace.CMYK),
        PaintColorProfile("gracol2006", "GRACoL 2006 Coated", PaintProfileSpace.CMYK),
        PaintColorProfile("japan_color_2001", "Japan Color 2001 Coated", PaintProfileSpace.CMYK),
    )

    val ALL: List<PaintColorProfile> = RGB + CMYK

    private val byId: Map<String, PaintColorProfile> = ALL.associateBy { it.id }

    fun profile(id: String?): PaintColorProfile = byId[id] ?: byId[DEFAULT_ID] ?: ALL.first()

    fun isValid(id: String?): Boolean = id != null && id in byId

    fun normalizedId(id: String?): String = if (isValid(id)) id!! else DEFAULT_ID

    fun forSpace(space: PaintProfileSpace): List<PaintColorProfile> =
        if (space == PaintProfileSpace.CMYK) CMYK else RGB

    fun defaultForSpace(space: PaintProfileSpace): PaintColorProfile =
        if (space == PaintProfileSpace.CMYK) CMYK.first() else profile(DEFAULT_ID)

    fun isCmyk(id: String?): Boolean = profile(id).space == PaintProfileSpace.CMYK
}
