package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.Stroke
import com.xnotes.core.model.TextItem
import com.xnotes.core.tools.Tool
import com.xnotes.settings.ToolbarPosition
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.delay

private enum class TutorialStep { DRAW, UNDO, COLOR, HIGHLIGHT, ZOOM, SELECT, TEXT, DONE }

private const val STEP_COUNT = 7

/**
 * The hands-on tutorial shown over a temporary, unsaved blank note. Each step watches real editor
 * state (ink, undo, colour, highlighter, zoom, selection, text) and advances when the user actually
 * performs the action; Skip remains available for custom toolbars or devices without a stylus.
 */
@Composable
fun InteractiveTutorialOverlay(editor: Editor) {
    val palette = LocalPalette.current
    var step by remember { mutableStateOf(TutorialStep.DRAW) }
    var baseInk by remember { mutableIntStateOf(0) }
    var baseColor by remember { mutableIntStateOf(0) }
    var baseHigh by remember { mutableIntStateOf(0) }
    var baseZoom by remember { mutableIntStateOf(0) }
    var baseText by remember { mutableIntStateOf(0) }

    // Reading these Compose states makes the overlay recompose whenever the learner acts.
    val version = editor.contentVersion
    val flowTick = editor.flowSelTick
    val tool = editor.tool
    val color = editor.activeColorIndex
    val zoom = editor.zoomPercent
    val selection = editor.hasSelection
    val editingText = editor.editingField != null
    val flowTextPresent = remember(flowTick, version) {
        editor.state.document.flow.paragraphs.any { it.plainText().isNotBlank() }
    }
    val pageItems = remember(version) { editor.state.document.pages.flatMap { it.items } }
    val inkCount = remember(version) { pageItems.count { it is Stroke || it is ShapeItem } }
    val highlighterCount = remember(version) { pageItems.count { it is Stroke && it.tool == Tool.HIGHLIGHTER } }
    val textCount = remember(version) { pageItems.count { it is TextItem } }

    fun advance() {
        if (step == TutorialStep.DONE) return
        step = TutorialStep.entries[step.ordinal + 1]
        baseInk = inkCount
        baseColor = color
        baseHigh = highlighterCount
        baseZoom = zoom
        baseText = textCount
    }

    val done = when (step) {
        TutorialStep.DRAW -> inkCount > 0
        TutorialStep.UNDO -> inkCount < baseInk
        TutorialStep.COLOR -> color != baseColor && inkCount > baseInk
        TutorialStep.HIGHLIGHT -> highlighterCount > baseHigh
        TutorialStep.ZOOM -> zoom != baseZoom
        TutorialStep.SELECT -> selection
        TutorialStep.TEXT -> editingText || textCount > baseText || flowTextPresent
        TutorialStep.DONE -> false
    }
    LaunchedEffect(step, done) {
        if (done) {
            delay(260)
            if (step != TutorialStep.DONE) advance()
        }
    }

    val (titleRes, bodyRes) = when (step) {
        TutorialStep.DRAW -> R.string.tutorial_step_draw_title to R.string.tutorial_step_draw_body
        TutorialStep.UNDO -> R.string.tutorial_step_undo_title to R.string.tutorial_step_undo_body
        TutorialStep.COLOR -> R.string.tutorial_step_color_title to R.string.tutorial_step_color_body
        TutorialStep.HIGHLIGHT -> R.string.tutorial_step_highlight_title to R.string.tutorial_step_highlight_body
        TutorialStep.ZOOM -> R.string.tutorial_step_zoom_title to R.string.tutorial_step_zoom_body
        TutorialStep.SELECT -> R.string.tutorial_step_select_title to R.string.tutorial_step_select_body
        TutorialStep.TEXT -> R.string.tutorial_step_text_title to R.string.tutorial_step_text_body
        TutorialStep.DONE -> R.string.tutorial_step_done_title to R.string.tutorial_step_done_body
    }
    val toolbarAtTop = editor.toolbarLook.position == ToolbarPosition.TOP
    val alignTop = !toolbarAtTop
    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (alignTop) Arrangement.Top else Arrangement.Bottom,
    ) {
        val shape = MaterialTheme.shapes.large
        val interaction = remember { MutableInteractionSource() }
        Column(
            Modifier
                .widthIn(max = 520.dp).fillMaxWidth()
                .clip(shape)
                .background(palette.menuBg.toComposeColor())
                .border(1.dp, palette.accent.toComposeColor().copy(alpha = 0.55f), shape)
                .clickable(interactionSource = interaction, indication = null) {}
                .padding(PaddingValues(horizontal = 16.dp, vertical = 14.dp)),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    XnotesIcons.magicWand,
                    null,
                    tint = palette.accent.toComposeColor(),
                    modifier = Modifier.size(20.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.tutorial_interactive_title),
                        color = palette.text.toComposeColor(),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (step == TutorialStep.DONE) stringResource(R.string.tutorial_step_complete)
                        else stringResource(R.string.tutorial_step_progress, step.ordinal + 1, STEP_COUNT),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.5.sp,
                    )
                }
                Text(
                    stringResource(R.string.tutorial_practice_badge),
                    color = palette.accent.toComposeColor(),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                val closeLabel = stringResource(R.string.tutorial_close)
                IconButton(onClick = { editor.finishInteractiveTutorial() }, modifier = Modifier.size(34.dp)) {
                    Icon(XnotesIcons.close, closeLabel, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(18.dp))
                }
            }
            Text(
                stringResource(titleRes),
                color = palette.text.toComposeColor(),
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
            Text(
                stringResource(bodyRes),
                color = palette.textDim.toComposeColor(),
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
            )
            if (step == TutorialStep.DONE) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    SheetButton(
                        stringResource(R.string.tutorial_finish),
                        kind = ButtonKind.CONFIRM,
                    ) { editor.finishInteractiveTutorial() }
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (done) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent.toComposeColor(),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.tutorial_step_done),
                            color = palette.accent.toComposeColor(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = ::advance) {
                        Text(stringResource(R.string.tutorial_skip_step), fontSize = 12.5.sp)
                    }
                }
            }
        }
    }
}
