package com.xnotes.core.model

import kotlin.math.floor
import kotlin.math.roundToInt

/** How a painting paper preset's or custom size's sides are stored. */
enum class PaintPaperUnit(val id: String, val perInch: Double?) {
    PIXELS("px", null),
    MILLIMETRES("mm", 25.4),
    CENTIMETRES("cm", 2.54),
    INCHES("in", 1.0);

    /** Convert a length in this unit to canvas pixels at [dpi]. Pixel lengths are unchanged. */
    fun toPixels(value: Double, dpi: Int): Double =
        if (perInch == null) value else value / perInch * dpi

    /** Convert canvas pixels at [dpi] into this unit. Pixel lengths are unchanged. */
    fun fromPixels(px: Double, dpi: Int): Double =
        if (perInch == null) px else px / dpi * perInch

    companion object {
        fun fromId(id: String?): PaintPaperUnit = entries.firstOrNull { it.id == id } ?: PIXELS
    }
}

/**
 * One paper size/shape offered when creating a new painting. Sides are always stored as the
 * shorter and longer side; [Orientation] decides which one is the width. It covers every paper
 * size a normal note has plus the standard ProCraft canvas presets (Square, 4K, Screen Size,
 * 4 × 6 Photo, Paper and Comic) and a few extra common drawing papers.
 */
data class PaintPaperPreset(
    val id: String,
    val unit: PaintPaperUnit,
    val shortSide: Double,
    val longSide: Double,
    /** The device screen's own pixel size, resolved when the painting is made. */
    val deviceScreen: Boolean = false,
) {
    /** Sides in millimetres for a physical paper preset, or null for a pixel preset. */
    fun millimetres(): Pair<Double, Double>? {
        val perInch = unit.perInch ?: return null
        val factor = 25.4 / perInch
        return (shortSide * factor) to (longSide * factor)
    }
}

object PaintPapers {
    const val SCREEN = "screen"
    const val SQUARE = "square"
    const val LARGE_SQUARE = "large_square"
    const val FOUR_K = "4k"
    const val SCREEN_SIZE = "screen_size"
    const val A4 = "a4"
    const val A5 = "a5"
    const val A3 = "a3"
    const val A6 = "a6"
    const val B4 = "b4"
    const val B5 = "b5"
    const val LETTER = "letter"
    const val LEGAL = "legal"
    const val TABLOID = "tabloid"
    const val EXECUTIVE = "executive"
    const val POSTCARD = "postcard"
    const val SLIDE_16_9 = "slide_16_9"
    const val SLIDE_4_3 = "slide_4_3"
    const val SAMSUNG_NOTES = "samsung_notes"
    const val PHOTO_4X6 = "photo_4x6"
    const val PAPER = "paper"
    const val COMIC = "comic"
    const val CUSTOM = "custom"

    /** Physical presets default to the same resolution as new notes. */
    const val DPI = PageSize.DEFAULT_DPI
    const val MIN_DPI = 1
    const val MAX_DPI = 9999

    const val CUSTOM_MIN_MM = 10.0
    /** A custom side that still fits the paint engine's pixel limit at [DPI]. */
    val CUSTOM_MAX_MM: Double = minOf(PageSize.CUSTOM_MAX_MM, floor(PageSize.pxToMm(PaintItem.MAX_SIDE.toDouble(), DPI)))

    private fun mm(id: String, short: Double, long: Double) =
        PaintPaperPreset(id, PaintPaperUnit.MILLIMETRES, short, long)

    private fun px(id: String, short: Int, long: Int) =
        PaintPaperPreset(id, PaintPaperUnit.PIXELS, short.toDouble(), long.toDouble())

    /** The choices in the order the New Painting paper menu lists them. */
    val ORDER: List<String> = listOf(
        SCREEN,
        SQUARE,
        LARGE_SQUARE,
        FOUR_K,
        SCREEN_SIZE,
        A4,
        A5,
        LETTER,
        LEGAL,
        SLIDE_16_9,
        SLIDE_4_3,
        SAMSUNG_NOTES,
        PHOTO_4X6,
        PAPER,
        COMIC,
        A3,
        A6,
        B5,
        B4,
        TABLOID,
        EXECUTIVE,
        POSTCARD,
        CUSTOM,
    )

    val PRESETS: List<PaintPaperPreset> = listOf(
        PaintPaperPreset(SCREEN, PaintPaperUnit.PIXELS, 0.0, 0.0, deviceScreen = true),
        px(SQUARE, 2048, 2048),
        px(LARGE_SQUARE, 4096, 4096),
        px(FOUR_K, 1714, 4096),
        px(SCREEN_SIZE, 1600, 2560),
        mm(A4, 210.0, 297.0),
        mm(A5, 148.0, 210.0),
        mm(LETTER, 215.9, 279.4),
        mm(LEGAL, 215.9, 355.6),
        mm(SLIDE_16_9, 190.5, 338.7),
        mm(SLIDE_4_3, 190.5, 254.0),
        mm(SAMSUNG_NOTES, 243.84, 344.76),
        mm(PHOTO_4X6, 101.6, 152.4),
        mm(PAPER, 215.9, 279.4),
        mm(COMIC, 152.4, 241.3),
        mm(A3, 297.0, 420.0),
        mm(A6, 105.0, 148.0),
        mm(B5, 176.0, 250.0),
        mm(B4, 250.0, 353.0),
        mm(TABLOID, 279.4, 431.8),
        mm(EXECUTIVE, 184.15, 266.7),
        mm(POSTCARD, 100.0, 148.0),
    )

    private val byId: Map<String, PaintPaperPreset> = PRESETS.associateBy { it.id }

    fun preset(id: String?): PaintPaperPreset? = byId[id]

    fun isValid(id: String?): Boolean = id == CUSTOM || id in byId

    /** The painting paper matching an existing note's default page size. */
    fun fromPageSize(size: PageSize): String = when (size) {
        PageSize.CUSTOM -> CUSTOM
        PageSize.A4 -> A4
        PageSize.A5 -> A5
        PageSize.LETTER -> LETTER
        PageSize.LEGAL -> LEGAL
        PageSize.SLIDE_16_9 -> SLIDE_16_9
        PageSize.SLIDE_4_3 -> SLIDE_4_3
        PageSize.SAMSUNG_NOTES -> SAMSUNG_NOTES
    }

    /**
     * Pixel dimensions for [id] in [orientation]. [screen] is the current device's shorter and
     * longer side in pixels, used only by [SCREEN]. Custom uses [customWidth] × [customHeight] in
     * [customUnit] literally (the UI swaps them when the orientation changes). [dpi] converts
     * physical lengths; pixel presets keep their pixel size. Results are clamped to
     * [PaintItem.MAX_SIDE]. Returns `(0, 0)` only for an unknown id.
     */
    fun pixels(
        id: String,
        orientation: Orientation,
        screen: Pair<Int, Int>,
        customWidth: Double = PageSize.A4.shortMm,
        customHeight: Double = PageSize.A4.longMm,
        dpi: Int = DPI,
        customUnit: PaintPaperUnit = PaintPaperUnit.MILLIMETRES,
    ): Pair<Int, Int> {
        val safeDpi = dpi.coerceIn(MIN_DPI, MAX_DPI)
        if (id == CUSTOM) {
            val w = customUnit.toPixels(customWidth, safeDpi).roundToInt().coerceIn(1, PaintItem.MAX_SIDE)
            val h = customUnit.toPixels(customHeight, safeDpi).roundToInt().coerceIn(1, PaintItem.MAX_SIDE)
            return w to h
        }
        val preset = byId[id] ?: return 0 to 0
        val portrait = when {
            preset.deviceScreen -> screen.first.coerceIn(1, PaintItem.MAX_SIDE) to screen.second.coerceIn(1, PaintItem.MAX_SIDE)
            preset.unit == PaintPaperUnit.PIXELS -> preset.shortSide.roundToInt() to preset.longSide.roundToInt()
            else -> {
                val shortPx = preset.unit.toPixels(preset.shortSide, safeDpi).roundToInt()
                val longPx = preset.unit.toPixels(preset.longSide, safeDpi).roundToInt()
                shortPx to longPx
            }
        }
        val (w, h) = if (orientation == Orientation.PORTRAIT) portrait else portrait.second to portrait.first
        return w.coerceIn(1, PaintItem.MAX_SIDE) to h.coerceIn(1, PaintItem.MAX_SIDE)
    }

    /** Convert a custom dimension between units, through pixels when either side is pixels. */
    fun convertUnit(value: Double, from: PaintPaperUnit, to: PaintPaperUnit, dpi: Int): Double {
        if (from == to) return value
        val px = from.toPixels(value, dpi.coerceIn(MIN_DPI, MAX_DPI))
        return to.fromPixels(px, dpi.coerceIn(MIN_DPI, MAX_DPI))
    }

    /** Whether a custom size produces a valid 1..[PaintItem.MAX_SIDE] pixel canvas at [dpi]. */
    fun isCustomSizeValid(width: Double?, height: Double?, unit: PaintPaperUnit, dpi: Int): Boolean {
        if (width == null || height == null || !width.isFinite() || !height.isFinite() || width <= 0.0 || height <= 0.0) return false
        if (dpi !in MIN_DPI..MAX_DPI) return false
        val w = unit.toPixels(width, dpi).roundToInt()
        val h = unit.toPixels(height, dpi).roundToInt()
        return w in 1..PaintItem.MAX_SIDE && h in 1..PaintItem.MAX_SIDE
    }

    /** The physical paper's sides in mm in [orientation], or null for pixel/custom presets. */
    fun millimetres(id: String, orientation: Orientation): Pair<Double, Double>? {
        val mm = preset(id)?.millimetres() ?: return null
        return if (orientation == Orientation.PORTRAIT) mm else mm.second to mm.first
    }
}
