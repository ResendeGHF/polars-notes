package com.xnotes.core.model

/**
 * Theme-derived accent tints for modern table header and alternating body rows. Table lines and
 * text keep the user's [TableItem.strokeRgba] colour.
 */
data class TableVisualLook(
    val headerFill: Rgba,
    val bandFill: Rgba,
) {
    companion object {
        val DEFAULT = TableVisualLook(
            headerFill = Rgba(64, 96, 180, 40),
            bandFill = Rgba(64, 96, 180, 16),
        )

        @Volatile
        var current: TableVisualLook = DEFAULT
    }
}
