package com.xnotes.core.model

/**
 * Theme-derived styling for note-link cards: an opaque two-colour gradient built from the current
 * app theme plus text that stays readable across both gradient stops. The user's chosen link colour
 * is painted separately as the solid border.
 */
data class NoteLinkLook(
    val gradientStart: Rgba,
    val gradientEnd: Rgba,
    val text: Rgba,
    val secondaryText: Rgba = text,
) {
    companion object {
        /** Fallback for tests or anything painted before the editor applies its theme. */
        val DEFAULT = NoteLinkLook(
            gradientStart = Rgba(49, 46, 89, 255),
            gradientEnd = Rgba(28, 80, 96, 255),
            text = Rgba(250, 250, 252, 255),
        )

        @Volatile
        var current: NoteLinkLook = DEFAULT
    }
}
