package com.xnotes.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** The height of the top workspace strip shared by tabs and tray tools. */
internal val TOP_BAR_HEIGHT = 42.dp
internal val TOP_BAR_INSET = 2.dp
internal val TOP_BAR_SELECT_HEIGHT = TOP_BAR_HEIGHT - TOP_BAR_INSET * 2

/** Which neighbour a selected top-bar item flows into, dropping the gap on that side. */
internal enum class TopBarMerge { NONE, LEFT, RIGHT }

/** How far a selected item reaches into the gap toward the item it merges with. */
internal const val TOP_BAR_CELL_MERGE_DP = 2f
internal const val TOP_BAR_TAB_MERGE_DP = 4f

private val MERGED_CORNER = 5.dp
private val RIM_WIDTH = 1.dp

/**
 * Shared selection for every option in the top bar: tools and document tabs alike get the same
 * rounded capsule, a darker gradient that deepens toward the merged side, and one fading rim line
 * kept on that side. The fill extends into the gap so the selected item joins its neighbour.
 */
internal fun Modifier.topBarSelection(fill: Color?, merge: TopBarMerge): Modifier = drawBehind {
    if (fill == null) return@drawBehind
    val extend = TOP_BAR_CELL_MERGE_DP.dp.toPx()
    val left = if (merge == TopBarMerge.LEFT) -extend else 0f
    val right = size.width + if (merge == TopBarMerge.RIGHT) extend else 0f
    drawTopBarSelection(left, 0f, right, size.height, fill, merge)
}

internal fun DrawScope.drawTopBarSelection(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    fill: Color,
    merge: TopBarMerge,
) {
    if (right <= left || bottom <= top) return
    val height = bottom - top
    val full = height / 2f
    val merged = minOf(MERGED_CORNER.toPx(), full)
    val topLeft = if (merge == TopBarMerge.LEFT) merged else full
    val bottomLeft = if (merge == TopBarMerge.LEFT) merged else full
    val topRight = if (merge == TopBarMerge.RIGHT) merged else full
    val bottomRight = if (merge == TopBarMerge.RIGHT) merged else full
    val shape = Path().apply {
        addRoundRect(
            RoundRect(
                left, top, right, bottom,
                topLeftCornerRadius = CornerRadius(topLeft),
                topRightCornerRadius = CornerRadius(topRight),
                bottomRightCornerRadius = CornerRadius(bottomRight),
                bottomLeftCornerRadius = CornerRadius(bottomLeft),
            ),
        )
    }
    val deep = darken(fill, 0.22f)
    val mid = darken(fill, 0.08f)
    val fillBrush = when (merge) {
        TopBarMerge.NONE -> Brush.verticalGradient(listOf(fill, darken(fill, 0.10f)), startY = top, endY = bottom)
        TopBarMerge.LEFT -> Brush.horizontalGradient(listOf(deep, mid, fill), startX = left, endX = right)
        TopBarMerge.RIGHT -> Brush.horizontalGradient(listOf(fill, mid, deep), startX = left, endX = right)
    }
    drawPath(shape, fillBrush)
    val rim = darken(fill, 0.34f).copy(alpha = (fill.alpha * 0.6f).coerceIn(0f, 1f))
    val clear = rim.copy(alpha = 0f)
    val rimBrush = when (merge) {
        TopBarMerge.NONE -> Brush.verticalGradient(listOf(rim, clear), startY = top, endY = bottom)
        TopBarMerge.LEFT -> Brush.horizontalGradient(0f to rim, 0.45f to clear, 1f to clear, startX = left, endX = right)
        TopBarMerge.RIGHT -> Brush.horizontalGradient(0f to clear, 0.55f to clear, 1f to rim, startX = left, endX = right)
    }
    drawPath(shape, rimBrush, style = Stroke(width = RIM_WIDTH.toPx()))
}

private fun darken(color: Color, amount: Float): Color =
    Color(
        red = color.red * (1f - amount),
        green = color.green * (1f - amount),
        blue = color.blue * (1f - amount),
        alpha = color.alpha,
    )
