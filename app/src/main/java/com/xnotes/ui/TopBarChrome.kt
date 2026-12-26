package com.xnotes.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp

/** The height of the top workspace strip shared by tabs and tray tools. */
internal val TOP_BAR_HEIGHT = 42.dp
internal val TOP_BAR_INSET = 2.dp
internal val TOP_BAR_SELECT_HEIGHT = TOP_BAR_HEIGHT - TOP_BAR_INSET * 2

/** How a selected top-bar item joins an adjacent selected item. */
internal enum class TopBarJoin {
    NONE,

    /** Joins the selected cell next to it in the same tray row, sharing the gap between them. */
    CELL,

    /** Joins the active tab across the strip boundary; the tab's capsule reaches out to the cell. */
    TAB,
}

/** Half of the 2 dp gap between tray cells. */
internal const val TOP_BAR_CELL_MERGE_DP = 1f

/** How far the active tab reaches out to meet an adjacent selected tray cell. */
internal const val TOP_BAR_TAB_MERGE_DP = 2f

private val RIM_WIDTH = 1.dp
private val EDGE_SHADE = 24.dp

/** Neighbourhood facts shared by the three parts of the top strip as selection changes. */
@Stable
class TopBarLinks {
    /** The tool at the right edge of the leading tray is selected. */
    var leftTraySelected by mutableStateOf(false)

    /** The tool at the left edge of the trailing tray is selected. */
    var rightTraySelected by mutableStateOf(false)

    /** The active tab touches the left edge of the tab viewport. */
    var tabTouchesLeft by mutableStateOf(false)

    /** The active tab touches the right edge of the tab viewport. */
    var tabTouchesRight by mutableStateOf(false)
}

/**
 * Shared selection for every option in the top bar: a rounded capsule matching the strip height.
 * Adjoining selected controls—the active tab and selected tray tools, or consecutive selected
 * tools—flatten their shared edge and keep their vertical gradient continuous, making one long
 * capsule with a darker gradient and fading rim only on its exposed outer ends.
 */
internal fun Modifier.topBarSelection(
    fill: () -> Color,
    left: TopBarJoin = TopBarJoin.NONE,
    right: TopBarJoin = TopBarJoin.NONE,
    progress: () -> Float = { 1f },
    fromLeft: Boolean = left != TopBarJoin.NONE,
): Modifier = drawBehind {
    val reveal = progress().coerceIn(0f, 1f)
    if (reveal <= 0f) return@drawBehind
    val color = fill()
    if (color.alpha <= 0f) return@drawBehind
    val extend = TOP_BAR_CELL_MERGE_DP.dp.toPx()
    val leftEdge = if (left == TopBarJoin.CELL) -extend else 0f
    val rightEdge = size.width + if (right == TopBarJoin.CELL) extend else 0f
    val wave = (rightEdge - leftEdge) * reveal
    val clipLeft = if (fromLeft) leftEdge else rightEdge - wave
    val clipRight = if (fromLeft) leftEdge + wave else rightEdge
    clipRect(clipLeft, 0f, clipRight, size.height) {
        drawTopBarSelection(
            left = leftEdge,
            top = 0f,
            right = rightEdge,
            bottom = size.height,
            fill = color,
            connectLeft = left != TopBarJoin.NONE,
            connectRight = right != TopBarJoin.NONE,
        )
    }
}

internal fun DrawScope.drawTopBarSelection(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    fill: Color,
    connectLeft: Boolean,
    connectRight: Boolean,
) {
    if (right <= left || bottom <= top) return
    val width = right - left
    val height = bottom - top
    val full = height / 2f
    val topLeft = if (connectLeft) 0f else full
    val bottomLeft = if (connectLeft) 0f else full
    val topRight = if (connectRight) 0f else full
    val bottomRight = if (connectRight) 0f else full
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
    // The vertical gradient has the same coordinates in every top-bar segment, so adjoining
    // selected controls line up seamlessly when their shared edge is flattened.
    drawPath(shape, Brush.verticalGradient(listOf(fill, darken(fill, 0.10f)), startY = top, endY = bottom))
    val shadeWidth = minOf(width, EDGE_SHADE.toPx())
    val dark = darken(fill, 0.24f)
    clipPath(shape) {
        if (!connectLeft) {
            drawRect(
                brush = Brush.horizontalGradient(listOf(dark, Color.Transparent), startX = left, endX = left + shadeWidth),
                topLeft = Offset(left, top),
                size = Size(shadeWidth, height),
            )
        }
        if (!connectRight) {
            drawRect(
                brush = Brush.horizontalGradient(listOf(Color.Transparent, dark), startX = right - shadeWidth, endX = right),
                topLeft = Offset(right - shadeWidth, top),
                size = Size(shadeWidth, height),
            )
        }
    }
    val rim = darken(fill, 0.34f).copy(alpha = (fill.alpha * 0.55f).coerceIn(0f, 1f))
    val clear = rim.copy(alpha = 0f)
    val rimBrush = when {
        connectLeft && connectRight -> return
        connectLeft -> Brush.horizontalGradient(0f to clear, 0.55f to clear, 1f to rim, startX = left, endX = right)
        connectRight -> Brush.horizontalGradient(0f to rim, 0.45f to clear, 1f to clear, startX = left, endX = right)
        else -> Brush.verticalGradient(listOf(rim, clear), startY = top, endY = bottom)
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
