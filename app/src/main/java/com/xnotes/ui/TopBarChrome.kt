package com.xnotes.ui

import androidx.compose.animation.core.CubicBezierEasing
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

/** Decelerating curve shared by the tab capsule and tray cells as a selection flows between them. */
internal val TOP_BAR_SELECTION_EASE = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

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
    val connectLeft = left != TopBarJoin.NONE
    val connectRight = right != TopBarJoin.NONE
    val shape = if (reveal >= 0.999f) {
        topBarSelectionPath(leftEdge, 0f, rightEdge, size.height, connectLeft, connectRight)
    } else {
        topBarFluidPath(
            left = leftEdge, top = 0f, right = rightEdge, bottom = size.height,
            connectLeft = connectLeft, connectRight = connectRight,
            progress = reveal, fromLeft = fromLeft,
        )
    }
    // Trim any liquid tail that reaches past the cell into the gap; the tab/neighbour selection
    // covers the shared boundary, so a connected edge stays flat as the liquid settles.
    clipRect(leftEdge, 0f, rightEdge, size.height) {
        drawTopBarSelectionShape(shape, leftEdge, 0f, rightEdge, size.height, color, connectLeft, connectRight)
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
    drawTopBarSelectionShape(
        topBarSelectionPath(left, top, right, bottom, connectLeft, connectRight),
        left, top, right, bottom, fill, connectLeft, connectRight,
    )
}

/** The settled capsule for a top-bar cell, with corners flattened where it joins a neighbour/tab. */
private fun topBarSelectionPath(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    connectLeft: Boolean,
    connectRight: Boolean,
): Path {
    val full = (bottom - top) / 2f
    val radiusLeft = if (connectLeft) 0f else full
    val radiusRight = if (connectRight) 0f else full
    return Path().apply {
        addRoundRect(
            RoundRect(
                left, top, right, bottom,
                topLeftCornerRadius = CornerRadius(radiusLeft),
                topRightCornerRadius = CornerRadius(radiusRight),
                bottomRightCornerRadius = CornerRadius(radiusRight),
                bottomLeftCornerRadius = CornerRadius(radiusLeft),
            ),
        )
    }
}

/**
 * The moving liquid tongue of a toggled cell: it grows out of [fromLeft]/right (usually the tab
 * beside it) with a rounded leading head and a soft trailing neck, then settles into the capsule.
 * Running progress back toward zero draws the liquid back into the tab on deselect.
 */
private fun topBarFluidPath(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    connectLeft: Boolean,
    connectRight: Boolean,
    progress: Float,
    fromLeft: Boolean,
): Path {
    val width = right - left
    val height = bottom - top
    if (width <= 0f || height <= 0f) return Path()
    val cy = (top + bottom) / 2f
    val full = height / 2f
    val span = (width * progress).coerceAtLeast(0.01f)
    val cap = minOf(full, span / 2f)
    val tail = (cap * (0.35f + 0.65f * progress)).coerceAtLeast(0.01f)
    val connectOrigin = if (fromLeft) connectLeft else connectRight
    val tailX = if (connectOrigin) 0f else tail
    val headX = span - cap
    fun map(x: Float): Float = if (fromLeft) left + x else right - x
    val kappa = 0.5522848f * cap
    val kappaTail = 0.5522848f * tail
    val path = Path()
    path.moveTo(map(tailX), cy - tail)
    // Top edge: narrow trailing neck swelling into the full-height rounded head.
    val c1 = tailX + (headX - tailX) * 0.42f
    val c2 = headX - (headX - tailX) * 0.42f
    path.cubicTo(map(c1), cy - tail, map(c2), cy - cap, map(headX), cy - cap)
    // Leading half-circle.
    path.cubicTo(map(headX + kappa), cy - cap, map(headX + cap), cy - kappa, map(headX + cap), cy)
    path.cubicTo(map(headX + cap), cy + kappa, map(headX + kappa), cy + cap, map(headX), cy + cap)
    // Bottom edge back to the neck.
    path.cubicTo(map(c2), cy + cap, map(c1), cy + tail, map(tailX), cy + tail)
    if (connectOrigin) {
        // Flat connected edge against the tab or selected neighbour.
        path.lineTo(map(0f), cy - tail)
    } else {
        // Rounded trailing end.
        path.cubicTo(map(tailX - kappaTail), cy + tail, map(0f), cy + kappaTail, map(0f), cy)
        path.cubicTo(map(0f), cy - kappaTail, map(tailX - kappaTail), cy - tail, map(tailX), cy - tail)
    }
    path.close()
    return path
}

private fun DrawScope.drawTopBarSelectionShape(
    shape: Path,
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
