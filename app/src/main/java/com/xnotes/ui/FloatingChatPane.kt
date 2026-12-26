package com.xnotes.ui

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
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xnotes.R
import com.xnotes.settings.Preferences
import com.xnotes.ui.icons.XnotesIcons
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
            detectDragGestures(
                onDragStart = {
                    startW = widthNow
                    startH = heightNow
                    startLeft = marginPx + (availWPx - startW) * xFraction
                    startTop = marginPx + (availHPx - startH) * yFraction
                    startRight = startLeft + startW
                },
                onDrag = { change, drag ->
                    change.consume()
                    val maxW = (startRight - marginPx).coerceAtLeast(minWPx)
                    val newW = (startW - drag.x).coerceIn(minWPx, maxW)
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
            detectDragGestures(
                onDragStart = {
                    startW = widthNow
                    startH = heightNow
                    startLeft = marginPx + (availWPx - startW) * xFraction
                    startTop = marginPx + (availHPx - startH) * yFraction
                },
                onDrag = { change, drag ->
                    change.consume()
                    val maxW = (availWPx - (startLeft - marginPx)).coerceAtLeast(minWPx)
                    val newW = (startW + drag.x).coerceIn(minWPx, maxW)
                    updateGeometry(newW, startH, startLeft, startTop)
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
            detectDragGestures(
                onDragStart = {
                    startW = widthNow
                    startH = heightNow
                    startLeft = marginPx + (availWPx - startW) * xFraction
                    startTop = marginPx + (availHPx - startH) * yFraction
                },
                onDrag = { change, drag ->
                    change.consume()
                    val maxH = (availHPx - (startTop - marginPx)).coerceAtLeast(minHPx)
                    val newH = (startH + drag.y).coerceIn(minHPx, maxH)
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
            detectDragGestures(
                onDragStart = {
                    startW = widthNow
                    startH = heightNow
                    startLeft = marginPx + (availWPx - startW) * xFraction
                    startTop = marginPx + (availHPx - startH) * yFraction
                    startRight = startLeft + startW
                },
                onDrag = { change, drag ->
                    change.consume()
                    val maxW = (startRight - marginPx).coerceAtLeast(minWPx)
                    val newW = (startW - drag.x).coerceIn(minWPx, maxW)
                    val maxH = (availHPx - (startTop - marginPx)).coerceAtLeast(minHPx)
                    val newH = (startH + drag.y).coerceIn(minHPx, maxH)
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
            detectDragGestures(
                onDragStart = {
                    startW = widthNow
                    startH = heightNow
                    startLeft = marginPx + (availWPx - startW) * xFraction
                    startTop = marginPx + (availHPx - startH) * yFraction
                },
                onDrag = { change, drag ->
                    change.consume()
                    val maxW = (availWPx - (startLeft - marginPx)).coerceAtLeast(minWPx)
                    val newW = (startW + drag.x).coerceIn(minWPx, maxW)
                    val maxH = (availHPx - (startTop - marginPx)).coerceAtLeast(minHPx)
                    val newH = (startH + drag.y).coerceIn(minHPx, maxH)
                    updateGeometry(newW, newH, startLeft, startTop)
                },
                onDragEnd = { persistGeometry() },
                onDragCancel = { persistGeometry() },
            )
        }

        val resizeColor = palette.textDim.toComposeColor()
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
                    modifier = Modifier.fillMaxSize(),
                    headerDragModifier = moveModifier,
                    onClose = onClose,
                )
            }
            Box(Modifier.fillMaxSize().padding(top = 56.dp)) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(8.dp)
                        .then(resizeLeftModifier),
                )
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(8.dp)
                        .then(resizeRightModifier),
                )
            }
            Box(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(8.dp)
                        .then(resizeBottomModifier),
                )
            }
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .size(18.dp)
                    .then(resizeBottomLeftModifier),
            )
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(18.dp)
                    .then(resizeBottomRightModifier),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    XnotesIcons.resize,
                    stringResource(R.string.llm_chat_resize),
                    tint = resizeColor.copy(alpha = 0.45f),
                    modifier = Modifier.size(12.dp),
                )
            }
        }
    }
}
