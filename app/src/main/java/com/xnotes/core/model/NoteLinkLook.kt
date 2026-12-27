package com.xnotes.core.model

/**
 * Theme-derived styling for note-link buttons: a larger background, a slightly lighter inner
 * button that carries the text, and the user's chosen colour painted as the outer margin. Shape
 * follows the app's corner preference ([cornerScale], from CornerStyle).
 */
data class NoteLinkLook(
    val background: Rgba,
    val innerBackground: Rgba,
    val text: Rgba,
    val secondaryText: Rgba = text,
    val cornerScale: Float = DEFAULT_CORNER_SCALE,
) {
    companion object {
        const val DEFAULT_CORNER_SCALE = 1.75f

        /** Fallback for tests or anything painted before the editor applies its theme. */
        val DEFAULT = NoteLinkLook(
            background = Rgba(24, 24, 28, 255),
            innerBackground = Rgba(46, 46, 54, 255),
            text = Rgba(250, 250, 252, 255),
            secondaryText = Rgba(208, 208, 214, 255),
            cornerScale = DEFAULT_CORNER_SCALE,
        )

        @Volatile
        var current: NoteLinkLook = DEFAULT
    }
}
