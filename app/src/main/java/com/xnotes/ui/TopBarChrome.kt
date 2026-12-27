package com.xnotes.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

/** The height of the top workspace strip shared by tabs and tray tools. */
internal val TOP_BAR_HEIGHT = 42.dp
internal val TOP_BAR_INSET = 2.dp
internal val TOP_BAR_SELECT_HEIGHT = TOP_BAR_HEIGHT - TOP_BAR_INSET * 2

/** Smooth decelerating curve shared by tab and tray selection backgrounds. */
internal val TOP_BAR_SELECTION_EASE = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

/**
 * Shared selection for every option in the top bar: one simple solid round/capsule colour
 * behind the active control. No gradients and no merging with neighbours; [progress] fades
 * the capsule smoothly as a cell is selected or deselected.
 */
internal fun Modifier.topBarSelection(
    fill: () -> Color,
    progress: () -> Float = { 1f },
): Modifier = drawBehind {
    val reveal = progress().coerceIn(0f, 1f)
    if (reveal <= 0f) return@drawBehind
    val color = fill()
    if (color.alpha <= 0f) return@drawBehind
    drawTopBarSelection(
        left = 0f,
        top = 0f,
        right = size.width,
        bottom = size.height,
        fill = color.copy(alpha = color.alpha * reveal),
    )
}

/** Solid rounded/capsule background for a top-bar selection. */
internal fun DrawScope.drawTopBarSelection(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    fill: Color,
) {
    if (right <= left || bottom <= top || fill.alpha <= 0f) return
    val radius = (bottom - top) / 2f
    drawRoundRect(
        color = fill,
        topLeft = Offset(left, top),
        size = Size(right - left, bottom - top),
        cornerRadius = CornerRadius(radius, radius),
    )
}
