package com.xnotes.core.tools

/** The tool set (spec 04 §1). */
enum class Tool(val id: String) {
    PEN("pen"),
    PENCIL("pencil"),
    DASHED("dashed"),
    CALLIGRAPHY("calligraphy"),
    SPEED("speed"),
    TAPER("taper"),
    HIGHLIGHTER("highlighter"),
    ERASER("eraser"),
    PAN("pan"),
    SELECT("select"),
    LASSO("lasso"),
    SCREENSHOT("screenshot"),
    SHAPE("shape"),
    TEXT("text"),
    TEXT_BOX("text_box"),
    TABLE("table"),
    IMAGE("image"),

    /** Marks a PDF's text: highlights and lines along it, or selects it ([MarkupMode]). */
    MARKUP("markup"),

    /** Lays tape over the page to hide what is under it until a tap peels it back. */
    TAPE("tape"),

    /** A drag down opens room across the page under the pen, a drag up inside room closes it; on a canvas it opens room on any axis. */
    INSERT_SPACE("insert_space"),

    /** A page-only tool: drag a vertical range to collapse it behind a double-line marker, or tap a marker to restore it. */
    OMIT("omit");

    /** Tools that produce ink via the stroke engine. */
    val isStroke: Boolean get() = this == PEN || this == PENCIL || this == DASHED || this == CALLIGRAPHY ||
        this == SPEED || this == TAPER || this == HIGHLIGHTER

    /** Legacy default alpha scale, kept as a compatibility API. Live alpha now comes from [ToolConfig]. */
    val alphaScale: Double get() = if (this == HIGHLIGHTER) 0.35 else 1.0

    /**
     * Tools the "draw with finger" gate covers: when finger-draw is off, a finger pans
     * instead of activating these (the stroke tools plus select/lasso/shape/eraser/markup). The
     * stylus always uses the armed tool (its eraser tip still erases); text and pan stay
     * usable by finger either way.
     */
    val fingerPansWhenOff: Boolean get() = isStroke ||
        this == SELECT || this == LASSO || this == SCREENSHOT || this == SHAPE || this == ERASER || this == MARKUP ||
        this == TABLE || this == TAPE || this == INSERT_SPACE || this == OMIT

    companion object {
        fun fromId(id: String?): Tool? = entries.firstOrNull { it.id == id }

        /** Armed at startup. */
        val DEFAULT = PAN

        /** The pen kinds the one toolbar pen switches between. */
        val PENS = listOf(PEN, PENCIL, DASHED, CALLIGRAPHY, SPEED, TAPER)

        /** Every tool that carries a stroke thickness: the pens, the highlighter, the eraser (its
         *  radius) and the shape tool (its outline). These are the tools the thickness tool's follow
         *  filter can include. */
        val THICKNESS_TOOLS = PENS + listOf(HIGHLIGHTER, ERASER, SHAPE)

        /** Default armed selection mode for the shared Select button and Select shortcuts. */
        val DEFAULT_SELECTION = LASSO

        /** The selection shapes the one toolbar select button switches between. */
        val SELECTIONS = listOf(SELECT, LASSO)

        /** Quick-tool-wheel order (spec 06 §11 / 10 §7). */
        val wheelOrder = listOf(PEN, PENCIL, DASHED, CALLIGRAPHY, SPEED, TAPER, HIGHLIGHTER, ERASER, SELECT, LASSO, INSERT_SPACE, OMIT, SCREENSHOT, TAPE, SHAPE, TEXT, MARKUP, PAN)
    }
}
