package com.xnotes.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.Rgba
import com.xnotes.platform.ReaderHtml
import com.xnotes.platform.SpeechModel
import com.xnotes.settings.Preferences
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/** State of the floating audio transcript pane. */
enum class TranscriptStatus { NEEDS_MODEL, TRANSCRIBING, READY, FAILED }

/**
 * Floating Markdown transcript pane for a permanently stored recording. Mirrors the LLM chat
 * pane's drag/resize geometry and persists its own fractions in preferences. Transcribing runs
 * fully on-device with the optional [SpeechModel]; audio is never modified or deleted.
 */
@Composable
internal fun FloatingTranscriptPane(
    editor: Editor,
    modifier: Modifier = Modifier,
    panelModifier: Modifier = Modifier,
    onClose: () -> Unit = { editor.closeTranscript() },
) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val prefs = remember(editor.prefsVersion) { editor.preferences }
    var widthFraction by remember(editor) {
        mutableStateOf(
            prefs.transcriptWidthFraction.coerceIn(
                Preferences.TRANSCRIPT_WIDTH_MIN,
                Preferences.TRANSCRIPT_WIDTH_MAX,
            ),
        )
    }
    var heightFraction by remember(editor) {
        mutableStateOf(
            prefs.transcriptHeightFraction.coerceIn(
                Preferences.TRANSCRIPT_HEIGHT_MIN,
                Preferences.TRANSCRIPT_HEIGHT_MAX,
            ),
        )
    }
    var xFraction by remember(editor) { mutableStateOf(prefs.transcriptXFraction.coerceIn(0f, 1f)) }
    var yFraction by remember(editor) { mutableStateOf(prefs.transcriptYFraction.coerceIn(0f, 1f)) }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .padding(LocalToolbarCover.current),
    ) {
        val margin = 8.dp
        val availableWidth = (maxWidth - margin * 2).coerceAtLeast(0.dp)
        val availableHeight = (maxHeight - margin * 2).coerceAtLeast(0.dp)
        val minWidth = maxOf(300.dp, availableWidth * Preferences.TRANSCRIPT_WIDTH_MIN)
            .coerceAtMost(availableWidth)
        val minHeight = maxOf(300.dp, availableHeight * Preferences.TRANSCRIPT_HEIGHT_MIN)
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
                    transcriptWidthFraction = widthFraction,
                    transcriptHeightFraction = heightFraction,
                    transcriptXFraction = xFraction,
                    transcriptYFraction = yFraction,
                ),
            )
        }

        fun updateGeometry(newWidthPx: Float, newHeightPx: Float, newLeftPx: Float, newTopPx: Float) {
            val w = newWidthPx.coerceIn(minWPx, availWPx)
            val h = newHeightPx.coerceIn(minHPx, availHPx)
            val maxLeft = (availWPx - w).coerceAtLeast(0f)
            val maxTop = (availHPx - h).coerceAtLeast(0f)
            val leftOffset = (newLeftPx - marginPx).coerceIn(0f, maxLeft)
            val topOffset = (newTopPx - marginPx).coerceIn(0f, maxTop)
            widthFraction = (w / availWPx).coerceIn(
                Preferences.TRANSCRIPT_WIDTH_MIN,
                Preferences.TRANSCRIPT_WIDTH_MAX,
            )
            heightFraction = (h / availHPx).coerceIn(
                Preferences.TRANSCRIPT_HEIGHT_MIN,
                Preferences.TRANSCRIPT_HEIGHT_MAX,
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
        val resizeLabel = stringResource(R.string.transcript_resize)
        Box(
            Modifier
                .offset(x = left, y = top)
                .size(width = width, height = height)
                .floatingBar()
                .then(panelModifier),
        ) {
            TranscriptPanel(
                editor = editor,
                modifier = Modifier.fillMaxSize().padding(bottom = footerHeight),
                headerDragModifier = moveModifier,
                onClose = onClose,
            )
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
                    Box(Modifier.width(4.dp).height(36.dp).clip(RoundedCornerShape(2.dp)).background(resizeColor.copy(alpha = 0.42f)))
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
                    Box(Modifier.width(4.dp).height(36.dp).clip(RoundedCornerShape(2.dp)).background(resizeColor.copy(alpha = 0.42f)))
                }
            }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(footerHeight)
                    .semantics { contentDescription = resizeLabel }
                    .then(resizeBottomModifier),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.width(42.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(resizeColor.copy(alpha = 0.38f)))
            }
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

@Composable
private fun TranscriptPanel(
    editor: Editor,
    modifier: Modifier = Modifier,
    headerDragModifier: Modifier = Modifier,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val item = editor.transcriptItem
    val status = editor.transcriptStatus
    val modelState by SpeechModel.state.collectAsState()
    LaunchedEffect(modelState) {
        if (modelState == SpeechModel.State.Installed) editor.onSpeechModelInstalled()
    }
    val clipboard = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }
    Column(modifier.fillMaxSize()) {
        ChatHeader(
            title = stringResource(R.string.transcript_title),
            subtitle = item?.name,
            dragModifier = headerDragModifier,
            onClose = onClose,
            leadingIcon = XnotesIcons.mic,
            leadingTint = palette.accent.toComposeColor(),
            closeLabelRes = R.string.transcript_close,
        )
        HorizontalDivider(color = palette.border.toComposeColor())
        when (status) {
            TranscriptStatus.NEEDS_MODEL -> {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.transcript_model_needed),
                        color = palette.text.toComposeColor(),
                        fontSize = 13.sp,
                    )
                    SpeechModelControls(showDelete = false)
                }
            }
            TranscriptStatus.TRANSCRIBING -> {
                val progress = editor.transcriptProgress
                Column(
                    Modifier.fillMaxSize().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (progress > 0f) {
                        CircularProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.5.dp,
                            color = palette.accent.toComposeColor(),
                            trackColor = palette.border.toComposeColor(),
                        )
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.5.dp,
                            color = palette.accent.toComposeColor(),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (progress > 0f) {
                            stringResource(R.string.transcript_progress, (progress * 100f).toInt().coerceIn(0, 100))
                        } else {
                            stringResource(R.string.transcript_transcribing)
                        },
                        color = palette.text.toComposeColor(),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.transcript_offline_note),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = { editor.closeTranscript() }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            }
            TranscriptStatus.FAILED -> {
                Column(
                    Modifier.fillMaxSize().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        editor.transcriptError ?: stringResource(R.string.transcript_failed),
                        color = palette.danger.toComposeColor(),
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = { editor.retryTranscript() }) {
                        Text(stringResource(R.string.transcript_retry))
                    }
                }
            }
            TranscriptStatus.READY -> {
                val text = editor.transcriptText
                val copyLabel = stringResource(R.string.transcript_copy)
                val placeLabel = stringResource(R.string.transcript_place)
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                enabled = text.isNotBlank(),
                                onClick = {
                                    runCatching {
                                        clipboard?.setPrimaryClip(ClipData.newPlainText(copyLabel, text))
                                        Toast.makeText(context, context.getString(R.string.copied), Toast.LENGTH_SHORT).show()
                                    }
                                },
                            ) {
                                Icon(XnotesIcons.copy, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(copyLabel, fontSize = 13.sp)
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { editor.retryTranscript() }) {
                                Text(stringResource(R.string.transcript_retranscribe), fontSize = 13.sp)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                enabled = text.isNotBlank(),
                                onClick = {
                                    val ok = editor.placeTranscriptInCanvas()
                                    Toast.makeText(
                                        context,
                                        context.getString(if (ok) R.string.transcript_placed else R.string.transcript_place_failed),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                },
                            ) {
                                Icon(XnotesIcons.note, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(placeLabel, fontSize = 13.sp)
                            }
                        }
                        Text(
                            stringResource(R.string.transcript_place_hint),
                            color = palette.textDim.toComposeColor(),
                            fontSize = 11.sp,
                            modifier = Modifier.padding(start = 12.dp, bottom = 4.dp),
                        )
                        if (item?.transcript != null) {
                            Text(
                                stringResource(R.string.transcript_saved_note),
                                color = palette.accent.toComposeColor(),
                                fontSize = 11.sp,
                                modifier = Modifier.padding(start = 12.dp, bottom = 4.dp),
                            )
                        }
                    }
                    HorizontalDivider(color = palette.border.toComposeColor())
                    if (text.isBlank()) {
                        Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                            Text(
                                stringResource(R.string.transcript_empty),
                                color = palette.textDim.toComposeColor(),
                                fontSize = 13.sp,
                            )
                        }
                    } else {
                        val colors = remember(palette) {
                            ReaderHtml.Colors(
                                background = Rgba.toHex(palette.menuBg),
                                text = Rgba.toHex(palette.text),
                                muted = Rgba.toHex(palette.textDim),
                                accent = Rgba.toHex(palette.accent),
                                surface = Rgba.toHex(palette.surfaceHi),
                                border = Rgba.toHex(palette.border),
                            )
                        }
                        val labels = remember(context) {
                            ReaderHtml.Labels(empty = context.getString(R.string.reader_empty))
                        }
                        Column(
                            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
                        ) {
                            ChatMarkdown(
                                text = text,
                                colors = colors,
                                background = palette.menuBg.toComposeColor(),
                                textColor = palette.text.toComposeColor(),
                                labels = labels,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}
