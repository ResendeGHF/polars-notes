package com.xnotes.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xnotes.R
import com.xnotes.settings.Preferences
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/**
 * The LLM chat pane floating over the editor. Drag its header to move it; drag its left/right
 * edges, bottom edge, or bottom corners to resize it. Geometry is persisted as fractions of the
 * editor pane so it fits every screen size and orientation.
 */
@Composable
internal fun FloatingChatPane(
    editor: Editor,
    book: LlmChatBook,
    modifier: Modifier = Modifier,
    panelModifier: Modifier = Modifier,
    onClose: () -> Unit = { editor.chatOpen = false },
) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val prefs = remember(editor.prefsVersion) { editor.preferences }
    var widthFraction by remember(editor) {
        mutableStateOf(
            prefs.llmChatWidthFraction.coerceIn(
                Preferences.LLM_CHAT_WIDTH_MIN,
                Preferences.LLM_CHAT_WIDTH_MAX,
            ),
        )
    }
    var heightFraction by remember(editor) {
        mutableStateOf(
            prefs.llmChatHeightFraction.coerceIn(
                Preferences.LLM_CHAT_HEIGHT_MIN,
                Preferences.LLM_CHAT_HEIGHT_MAX,
            ),
        )
    }
    var xFraction by remember(editor) { mutableStateOf(prefs.llmChatXFraction.coerceIn(0f, 1f)) }
    var yFraction by remember(editor) { mutableStateOf(prefs.llmChatYFraction.coerceIn(0f, 1f)) }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .padding(LocalToolbarCover.current),
    ) {
        val margin = 8.dp
        val availableWidth = (maxWidth - margin * 2).coerceAtLeast(0.dp)
        val availableHeight = (maxHeight - margin * 2).coerceAtLeast(0.dp)
        val minWidth = maxOf(300.dp, availableWidth * Preferences.LLM_CHAT_WIDTH_MIN)
            .coerceAtMost(availableWidth)
        val minHeight = maxOf(320.dp, availableHeight * Preferences.LLM_CHAT_HEIGHT_MIN)
            .coerceAtMost(availableHeight)
        val width = (availableWidth * widthFraction).coerceIn(minWidth, availableWidth)
        val height = (availableHeight * heightFraction).coerceIn(minHeight, availableHeight)
        val travelX = (availableWidth - width).coerceAtLeast(0.dp)
        val travelY = (availableHeight - height).coerceAtLeast(0.dp)
        val left = margin + travelX * xFraction
        val top = margin + travelY * yFraction

        val availWPx = with(density) { availableWidth.toPx() }.coerceAtLeast(1f)
        val availHPx = with(density) { availableHeight.toPx() }.coerceAtLeast(1f)
        val marginPx = with(density) { margin.toPx() }
        val minWPx = with(density) { minWidth.toPx() }
        val minHPx = with(density) { minHeight.toPx() }
        val widthPx = with(density) { width.toPx() }
        val heightPx = with(density) { height.toPx() }
        val widthNow by rememberUpdatedState(widthPx)
        val heightNow by rememberUpdatedState(heightPx)

        fun persistGeometry() {
            editor.applyHomePreferences(
                editor.preferences.copy(
                    llmChatWidthFraction = widthFraction,
                    llmChatHeightFraction = heightFraction,
                    llmChatXFraction = xFraction,
                    llmChatYFraction = yFraction,
                ),
            )
        }

        fun updateGeometry(
            newWidthPx: Float,
            newHeightPx: Float,
            newLeftPx: Float,
            newTopPx: Float,
        ) {
            val w = newWidthPx.coerceIn(minWPx, availWPx)
            val h = newHeightPx.coerceIn(minHPx, availHPx)
            val maxLeft = (availWPx - w).coerceAtLeast(0f)
            val maxTop = (availHPx - h).coerceAtLeast(0f)
            val leftOffset = (newLeftPx - marginPx).coerceIn(0f, maxLeft)
            val topOffset = (newTopPx - marginPx).coerceIn(0f, maxTop)
            widthFraction = (w / availWPx).coerceIn(
                Preferences.LLM_CHAT_WIDTH_MIN,
                Preferences.LLM_CHAT_WIDTH_MAX,
            )
            heightFraction = (h / availHPx).coerceIn(
                Preferences.LLM_CHAT_HEIGHT_MIN,
                Preferences.LLM_CHAT_HEIGHT_MAX,
            )
            xFraction = if (maxLeft > 0.5f) (leftOffset / maxLeft).coerceIn(0f, 1f) else 0f
            yFraction = if (maxTop > 0.5f) (topOffset / maxTop).coerceIn(0f, 1f) else 0f
        }

        val moveModifier = Modifier.pointerInput(availWPx, availHPx) {
            var startX = 0f
            var startY = 0f
            detectDragGestures(
                onDragStart = {
                    startX = xFraction
                    startY = yFraction
                },
                onDrag = { change, drag ->
                    change.consume()
                    val travelXPx = (availWPx - widthNow).coerceAtLeast(0f)
                    val travelYPx = (availHPx - heightNow).coerceAtLeast(0f)
                    if (travelXPx > 0.5f) startX = (startX + drag.x / travelXPx).coerceIn(0f, 1f)
                    if (travelYPx > 0.5f) startY = (startY + drag.y / travelYPx).coerceIn(0f, 1f)
                    xFraction = startX
                    yFraction = startY
                },
                onDragEnd = { persistGeometry() },
                onDragCancel = { persistGeometry() },
            )
        }

        val resizeLeftModifier = Modifier.pointerInput(availWPx, availHPx, minWPx, minHPx) {
            var startW = 0f
            var startH = 0f
            var startLeft = 0f
            var startTop = 0f
            var startRight = 0f
            var totalX = 0f
            var totalY = 0f
            detectDragGestures(
                onDragStart = {
                    startW = widthNow
                    startH = heightNow
                    startLeft = marginPx + (availWPx - startW) * xFraction
                    startTop = marginPx + (availHPx - startH) * yFraction
                    startRight = startLeft + startW
                    totalX = 0f
                    totalY = 0f
                },
                onDrag = { change, drag ->
                    change.consume()
                    totalX += drag.x
                    totalY += drag.y
                    val maxW = (startRight - marginPx).coerceAtLeast(minWPx)
                    val newW = (startW - totalX).coerceIn(minWPx, maxW)
                    updateGeometry(newW, startH, startRight - newW, startTop)
                },
                onDragEnd = { persistGeometry() },
                onDragCancel = { persistGeometry() },
            )
        }

        val resizeRightModifier = Modifier.pointerInput(availWPx, availHPx, minWPx, minHPx) {
            var startW = 0f
            var startH = 0f
            var startLeft = 0f
            var startTop = 0f
            var startRight = 0f
            var totalX = 0f
            var totalY = 0f
            detectDragGestures(
                onDragStart = {
                    startW = widthNow
                    startH = heightNow
                    startLeft = marginPx + (availWPx - startW) * xFraction
                    startTop = marginPx + (availHPx - startH) * yFraction
                    startRight = startLeft + startW
                    totalX = 0f
                    totalY = 0f
                },
                onDrag = { change, drag ->
                    change.consume()
                    totalX += drag.x
                    totalY += drag.y
                    val rightBound = marginPx + availWPx
                    val proposed = startW + totalX
                    val newW: Float
                    val newLeft: Float
                    if (totalX > 0f && startRight >= rightBound - 0.5f) {
                        // The pane already meets the right edge: dragging outward grows it leftward.
                        newW = proposed.coerceIn(minWPx, availWPx)
                        newLeft = startRight - newW
                    } else {
                        val maxW = (rightBound - startLeft).coerceAtLeast(minWPx)
                        newW = proposed.coerceIn(minWPx, maxW)
                        newLeft = startLeft
                    }
                    updateGeometry(newW, startH, newLeft, startTop)
                },
                onDragEnd = { persistGeometry() },
                onDragCancel = { persistGeometry() },
            )
        }

        val resizeBottomModifier = Modifier.pointerInput(availWPx, availHPx, minWPx, minHPx) {
            var startW = 0f
            var startH = 0f
            var startLeft = 0f
            var startTop = 0f
            var totalX = 0f
            var totalY = 0f
            detectDragGestures(
                onDragStart = {
                    startW = widthNow
                    startH = heightNow
                    startLeft = marginPx + (availWPx - startW) * xFraction
                    startTop = marginPx + (availHPx - startH) * yFraction
                    totalX = 0f
                    totalY = 0f
                },
                onDrag = { change, drag ->
                    change.consume()
                    totalX += drag.x
                    totalY += drag.y
                    val maxH = (availHPx - (startTop - marginPx)).coerceAtLeast(minHPx)
                    val newH = (startH + totalY).coerceIn(minHPx, maxH)
                    updateGeometry(startW, newH, startLeft, startTop)
                },
                onDragEnd = { persistGeometry() },
                onDragCancel = { persistGeometry() },
            )
        }

        val resizeBottomLeftModifier = Modifier.pointerInput(availWPx, availHPx, minWPx, minHPx) {
            var startW = 0f
            var startH = 0f
            var startLeft = 0f
            var startTop = 0f
            var startRight = 0f
            var totalX = 0f
            var totalY = 0f
            detectDragGestures(
                onDragStart = {
                    startW = widthNow
                    startH = heightNow
                    startLeft = marginPx + (availWPx - startW) * xFraction
                    startTop = marginPx + (availHPx - startH) * yFraction
                    startRight = startLeft + startW
                    totalX = 0f
                    totalY = 0f
                },
                onDrag = { change, drag ->
                    change.consume()
                    totalX += drag.x
                    totalY += drag.y
                    val maxW = (startRight - marginPx).coerceAtLeast(minWPx)
                    val newW = (startW - totalX).coerceIn(minWPx, maxW)
                    val maxH = (availHPx - (startTop - marginPx)).coerceAtLeast(minHPx)
                    val newH = (startH + totalY).coerceIn(minHPx, maxH)
                    updateGeometry(newW, newH, startRight - newW, startTop)
                },
                onDragEnd = { persistGeometry() },
                onDragCancel = { persistGeometry() },
            )
        }

        val resizeBottomRightModifier = Modifier.pointerInput(availWPx, availHPx, minWPx, minHPx) {
            var startW = 0f
            var startH = 0f
            var startLeft = 0f
            var startTop = 0f
            var startRight = 0f
            var totalX = 0f
            var totalY = 0f
            detectDragGestures(
                onDragStart = {
                    startW = widthNow
                    startH = heightNow
                    startLeft = marginPx + (availWPx - startW) * xFraction
                    startTop = marginPx + (availHPx - startH) * yFraction
                    startRight = startLeft + startW
                    totalX = 0f
                    totalY = 0f
                },
                onDrag = { change, drag ->
                    change.consume()
                    totalX += drag.x
                    totalY += drag.y
                    val rightBound = marginPx + availWPx
                    val proposed = startW + totalX
                    val newW: Float
                    val newLeft: Float
                    if (totalX > 0f && startRight >= rightBound - 0.5f) {
                        newW = proposed.coerceIn(minWPx, availWPx)
                        newLeft = startRight - newW
                    } else {
                        val maxW = (rightBound - startLeft).coerceAtLeast(minWPx)
                        newW = proposed.coerceIn(minWPx, maxW)
                        newLeft = startLeft
                    }
                    val maxH = (availHPx - (startTop - marginPx)).coerceAtLeast(minHPx)
                    val newH = (startH + totalY).coerceIn(minHPx, maxH)
                    updateGeometry(newW, newH, newLeft, startTop)
                },
                onDragEnd = { persistGeometry() },
                onDragCancel = { persistGeometry() },
            )
        }

        val resizeColor = palette.textDim.toComposeColor()
        val footerHeight = 26.dp
        val cornerSize = 26.dp
        val resizeLabel = stringResource(R.string.llm_chat_resize)
        Box(
            Modifier
                .offset(x = left, y = top)
                .size(width = width, height = height)
                .floatingBar()
                .then(panelModifier),
        ) {
            key(book) {
                LlmChatPanel(
                    editor = editor,
                    book = book,
                    modifier = Modifier.fillMaxSize().padding(bottom = footerHeight),
                    headerDragModifier = moveModifier,
                    onClose = onClose,
                )
            }
            // Side grips: visible splitter pills with generous vertical hit strips below the header.
            Box(Modifier.fillMaxSize().padding(top = 56.dp, bottom = footerHeight)) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(16.dp)
                        .semantics { contentDescription = resizeLabel }
                        .then(resizeLeftModifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.width(4.dp).height(36.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(resizeColor.copy(alpha = 0.42f)),
                    )
                }
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(16.dp)
                        .semantics { contentDescription = resizeLabel }
                        .then(resizeRightModifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.width(4.dp).height(36.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(resizeColor.copy(alpha = 0.42f)),
                    )
                }
            }
            // Bottom strip resizes height from anywhere along the pane's bottom edge.
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(footerHeight)
                    .semantics { contentDescription = resizeLabel }
                    .then(resizeBottomModifier),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.width(42.dp).height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(resizeColor.copy(alpha = 0.38f)),
                )
            }
            // Visible corner grips resize width and height together.
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .size(cornerSize)
                    .semantics { contentDescription = resizeLabel }
                    .then(resizeBottomLeftModifier),
                contentAlignment = Alignment.Center,
            ) {
                ResizeCornerGrip(Modifier.size(18.dp), resizeColor.copy(alpha = 0.62f), mirrored = true)
            }
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(cornerSize)
                    .semantics { contentDescription = resizeLabel }
                    .then(resizeBottomRightModifier),
                contentAlignment = Alignment.Center,
            ) {
                ResizeCornerGrip(Modifier.size(18.dp), resizeColor.copy(alpha = 0.62f))
            }
        }
    }
}

/** The three diagonal lines of a standard window resize grip in one bottom corner. */
@Composable
internal fun ResizeCornerGrip(modifier: Modifier, color: Color, mirrored: Boolean = false) {
    Canvas(modifier) {
        val stroke = 1.5.dp.toPx()
        val step = 4.dp.toPx()
        val w = size.width
        val h = size.height
        for (i in 0..2) {
            val gap = step * (i + 1) * 0.85f
            if (mirrored) {
                drawLine(
                    color,
                    Offset(gap, h),
                    Offset(0f, h - gap),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            } else {
                drawLine(
                    color,
                    Offset(w - gap, h),
                    Offset(w, h - gap),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
