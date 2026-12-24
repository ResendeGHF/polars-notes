package com.xnotes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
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
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Real on-screen controls the tutorial can spotlight, registered by their own composables. */
internal enum class TutorialAnchor {
    HOME_CREATE,
    HOME_MENU_BUTTON,
    NOTE_MORE,
    SIDEBAR,
    SIDEBAR_PREFS,
    SIDEBAR_ABOUT,
    NOTE_TOOLBAR,
    NOTE_CANVAS,
    LONG_PRESS_TARGET,
    PREFS_SEARCH,
    PREFS_CATEGORY,
    ABOUT_WIKI,
}

/** The tour order: Home, note practice, real menus, Preferences, and About's Wiki. */
internal enum class TutorialStep {
    WELCOME,
    HOME_NOTES,
    HOME_NOTE_MENU,
    HOME_SIDEBAR,
    NOTE_BASICS,
    PRACTICE_DRAW,
    PRACTICE_UNDO,
    PRACTICE_COLOR,
    PRACTICE_HIGHLIGHT,
    PRACTICE_ZOOM,
    PRACTICE_SELECT,
    PRACTICE_TEXT,
    NOTE_LONG_PRESS,
    PREFS_SEARCH,
    PREFS_CATEGORIES,
    ABOUT_WIKI,
    DONE;

    val isPractice: Boolean
        get() = this == PRACTICE_DRAW || this == PRACTICE_UNDO || this == PRACTICE_COLOR ||
            this == PRACTICE_HIGHLIGHT || this == PRACTICE_ZOOM || this == PRACTICE_SELECT ||
            this == PRACTICE_TEXT

    val usesPracticeNote: Boolean
        get() = ordinal >= NOTE_BASICS.ordinal && ordinal <= PREFS_CATEGORIES.ordinal

    fun next(): TutorialStep = entries.getOrElse(ordinal + 1) { this }

    fun previous(): TutorialStep = entries.getOrElse(ordinal - 1) { this }
}

private val STEP_COUNT = TutorialStep.entries.size

/**
 * Records the bounds of a real UI item in root coordinates while the tutorial is open. Every target
 * is wrapped by a card spotlight, so the walkthrough points at the actual buttons/rows rather than
 * drawing a detached mock. Disposal removes stale bounds when a pane leaves the composition.
 */
internal fun Modifier.tutorialAnchor(editor: Editor, anchor: TutorialAnchor): Modifier {
    if (!editor.tutorialOpen) return this
    return composed {
        val last = remember { arrayOfNulls<Rect>(1) }
        DisposableEffect(editor, anchor) {
            onDispose {
                val rect = last[0]
                if (rect != null && editor.tutorialAnchors[anchor] == rect) editor.tutorialAnchors.remove(anchor)
            }
        }
        onGloballyPositioned { coords ->
            val rect = coords.boundsInRoot()
            last[0] = rect
            editor.tutorialAnchors[anchor] = rect
        }
    }
}

/**
 * Modal guided walkthrough over the live app. Cards dim the screen and cut a spotlight around an
 * actual UI anchor. Tour steps block background touches and drive real surfaces (note tile menu,
 * Preferences sheet, About pane, practice note); the hand-on practice steps let the learner touch
 * the highlighted toolbar/page and auto-advance when the real editor state changes.
 */
@Composable
fun InteractiveTutorialOverlay(editor: Editor) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val accent = palette.accent.toComposeColor()
    val step = editor.tutorialStep
    val stepIndex = step.ordinal.coerceIn(0, STEP_COUNT - 1)
    val isPractice = step.isPractice

    // Practice-note observations (also read only on practice steps; harmless elsewhere).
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

    // Snapshot bases at step entry, so returning via Back or Skip starts a fresh observation.
    var baseInk by remember(step) { mutableIntStateOf(inkCount) }
    var baseColor by remember(step) { mutableIntStateOf(color) }
    var baseHigh by remember(step) { mutableIntStateOf(highlighterCount) }
    var baseZoom by remember(step) { mutableIntStateOf(zoom) }
    var baseText by remember(step) { mutableIntStateOf(textCount) }

    val done = when (step) {
        TutorialStep.PRACTICE_DRAW -> inkCount > 0
        TutorialStep.PRACTICE_UNDO -> inkCount < baseInk
        TutorialStep.PRACTICE_COLOR -> color != baseColor && inkCount > baseInk
        TutorialStep.PRACTICE_HIGHLIGHT -> highlighterCount > baseHigh
        TutorialStep.PRACTICE_ZOOM -> zoom != baseZoom
        TutorialStep.PRACTICE_SELECT -> selection
        TutorialStep.PRACTICE_TEXT -> editingText || textCount > baseText || flowTextPresent
        else -> false
    }

    fun next() {
        if (step == TutorialStep.DONE) return
        editor.tutorialStep = step.next()
    }

    fun previous() {
        if (step == TutorialStep.WELCOME) return
        editor.tutorialStep = step.previous()
    }

    // Drive real app state for each stop: backstage navigation, practice note, sheet and menus.
    LaunchedEffect(editor.tutorialOpen, step) {
        if (!editor.tutorialOpen) return@LaunchedEffect
        editor.tutorialNoteMenuUri = null
        when (step) {
            TutorialStep.WELCOME, TutorialStep.HOME_NOTES, TutorialStep.HOME_SIDEBAR, TutorialStep.DONE -> {
                editor.tutorialGoBackstage(BackstageView.HOME)
            }
            TutorialStep.HOME_NOTE_MENU -> {
                editor.tutorialGoBackstage(BackstageView.HOME)
                val uri = withContext(Dispatchers.IO) { editor.tutorialFindNoteMenuUri() }
                if (editor.tutorialOpen && editor.tutorialStep == step) editor.tutorialNoteMenuUri = uri
            }
            TutorialStep.ABOUT_WIKI -> {
                editor.tutorialGoBackstage(BackstageView.ABOUT)
            }
            TutorialStep.NOTE_BASICS, TutorialStep.PRACTICE_DRAW, TutorialStep.PRACTICE_UNDO,
            TutorialStep.PRACTICE_COLOR, TutorialStep.PRACTICE_HIGHLIGHT, TutorialStep.PRACTICE_ZOOM,
            TutorialStep.PRACTICE_SELECT, TutorialStep.PRACTICE_TEXT -> {
                editor.tray.preferencesOpen = false
                editor.dismissContextMenu()
                editor.ensureTutorialPracticeNote()
            }
            TutorialStep.NOTE_LONG_PRESS -> {
                editor.tray.preferencesOpen = false
                editor.ensureTutorialPracticeNote()
                editor.openTutorialLongPressMenu()
            }
            TutorialStep.PREFS_SEARCH, TutorialStep.PREFS_CATEGORIES -> {
                editor.dismissContextMenu()
                editor.ensureTutorialPracticeNote()
                editor.tray.preferencesOpen = true
            }
        }
    }

    // Hands-on practice steps advance themselves as soon as real editor state shows the action.
    LaunchedEffect(step, done) {
        if (step.isPractice && done) {
            delay(260)
            if (editor.tutorialStep == step) editor.tutorialStep = step.next()
        }
    }

    BackHandler {
        if (step != TutorialStep.WELCOME) previous() else editor.finishInteractiveTutorial()
    }

    val target: Rect? = when (step) {
        TutorialStep.HOME_NOTES -> editor.tutorialAnchors[TutorialAnchor.HOME_CREATE]
        TutorialStep.HOME_NOTE_MENU ->
            if (editor.tutorialNoteMenuUri != null) editor.tutorialAnchors[TutorialAnchor.NOTE_MORE]
            else editor.tutorialAnchors[TutorialAnchor.HOME_CREATE]
        TutorialStep.HOME_SIDEBAR ->
            editor.tutorialAnchors[TutorialAnchor.SIDEBAR_PREFS]
                ?: editor.tutorialAnchors[TutorialAnchor.SIDEBAR]
                ?: editor.tutorialAnchors[TutorialAnchor.HOME_MENU_BUTTON]
        TutorialStep.NOTE_BASICS, TutorialStep.PRACTICE_DRAW, TutorialStep.PRACTICE_UNDO,
        TutorialStep.PRACTICE_COLOR, TutorialStep.PRACTICE_HIGHLIGHT, TutorialStep.PRACTICE_ZOOM,
        TutorialStep.PRACTICE_SELECT, TutorialStep.PRACTICE_TEXT -> editor.tutorialAnchors[TutorialAnchor.NOTE_TOOLBAR]
        TutorialStep.NOTE_LONG_PRESS ->
            editor.tutorialAnchors[TutorialAnchor.LONG_PRESS_TARGET]
                ?: editor.tutorialAnchors[TutorialAnchor.NOTE_CANVAS]
        TutorialStep.PREFS_SEARCH -> editor.tutorialAnchors[TutorialAnchor.PREFS_SEARCH]
        TutorialStep.PREFS_CATEGORIES -> editor.tutorialAnchors[TutorialAnchor.PREFS_CATEGORY]
        TutorialStep.ABOUT_WIKI -> editor.tutorialAnchors[TutorialAnchor.ABOUT_WIKI]
        else -> null
    }?.takeUnless { it.isEmpty }

    val titleRes: Int
    val bodyRes: Int
    when (step) {
        TutorialStep.WELCOME -> { titleRes = R.string.tutorial_welcome_title; bodyRes = R.string.tutorial_welcome_body }
        TutorialStep.HOME_NOTES -> { titleRes = R.string.tutorial_tour_home_title; bodyRes = R.string.tutorial_tour_home_body }
        TutorialStep.HOME_NOTE_MENU -> {
            titleRes = R.string.tutorial_note_menu_title
            bodyRes = if (editor.tutorialNoteMenuUri != null) R.string.tutorial_note_menu_body_with_note
            else R.string.tutorial_note_menu_empty_body
        }
        TutorialStep.HOME_SIDEBAR -> { titleRes = R.string.tutorial_sidebar_title; bodyRes = R.string.tutorial_sidebar_body }
        TutorialStep.NOTE_BASICS -> { titleRes = R.string.tutorial_note_basics_title; bodyRes = R.string.tutorial_note_basics_body }
        TutorialStep.PRACTICE_DRAW -> { titleRes = R.string.tutorial_step_draw_title; bodyRes = R.string.tutorial_step_draw_body }
        TutorialStep.PRACTICE_UNDO -> { titleRes = R.string.tutorial_step_undo_title; bodyRes = R.string.tutorial_step_undo_body }
        TutorialStep.PRACTICE_COLOR -> { titleRes = R.string.tutorial_step_color_title; bodyRes = R.string.tutorial_step_color_body }
        TutorialStep.PRACTICE_HIGHLIGHT -> { titleRes = R.string.tutorial_step_highlight_title; bodyRes = R.string.tutorial_step_highlight_body }
        TutorialStep.PRACTICE_ZOOM -> { titleRes = R.string.tutorial_step_zoom_title; bodyRes = R.string.tutorial_step_zoom_body }
        TutorialStep.PRACTICE_SELECT -> { titleRes = R.string.tutorial_step_select_title; bodyRes = R.string.tutorial_step_select_body }
        TutorialStep.PRACTICE_TEXT -> { titleRes = R.string.tutorial_step_text_title; bodyRes = R.string.tutorial_step_text_body }
        TutorialStep.NOTE_LONG_PRESS -> { titleRes = R.string.tutorial_long_press_title; bodyRes = R.string.tutorial_long_press_body }
        TutorialStep.PREFS_SEARCH -> { titleRes = R.string.tutorial_prefs_search_title; bodyRes = R.string.tutorial_prefs_search_body }
        TutorialStep.PREFS_CATEGORIES -> { titleRes = R.string.tutorial_prefs_categories_title; bodyRes = R.string.tutorial_prefs_categories_body }
        TutorialStep.ABOUT_WIKI -> { titleRes = R.string.tutorial_about_wiki_title; bodyRes = R.string.tutorial_about_wiki_body }
        TutorialStep.DONE -> { titleRes = R.string.tutorial_step_done_title; bodyRes = R.string.tutorial_step_done_body }
    }

    val centered = step == TutorialStep.WELCOME || step == TutorialStep.DONE
    val scrimAlpha = if (isPractice) 0.20f else 0.62f

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val targetCenterY = target?.let { with(density) { it.center.y.toDp() } }
        // The long-press menu opens from the centre downward, so keep the card clear at the top.
        val placeTop = step == TutorialStep.NOTE_LONG_PRESS ||
            (targetCenterY != null && targetCenterY > maxHeight / 2)

        Canvas(Modifier.fillMaxSize()) {
            val hole = target?.let { t ->
                val pad = 6.dp.toPx()
                var left = t.left - pad
                var top = t.top - pad
                var right = t.right + pad
                var bottom = t.bottom + pad
                // Tiny anchors (a long-press point or a 1dp host) expand to a visible ring.
                val tiny = t.width < 8.dp.toPx() || t.height < 8.dp.toPx()
                if (tiny) {
                    val minSize = 72.dp.toPx()
                    if (right - left < minSize) {
                        left = t.center.x - minSize / 2f
                        right = t.center.x + minSize / 2f
                    }
                    if (bottom - top < minSize) {
                        top = t.center.y - minSize / 2f
                        bottom = t.center.y + minSize / 2f
                    }
                }
                Rect(
                    left.coerceIn(0f, size.width),
                    top.coerceIn(0f, size.height),
                    right.coerceIn(0f, size.width),
                    bottom.coerceIn(0f, size.height),
                )
            }
            val radius = 16.dp.toPx()
            val path = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(0f, 0f, size.width, size.height))
                if (hole != null) addRoundRect(RoundRect(hole, CornerRadius(radius, radius)))
            }
            drawPath(path, Color.Black.copy(alpha = scrimAlpha))
            if (hole != null) {
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(hole.left, hole.top),
                    size = Size(hole.width, hole.height),
                    cornerRadius = CornerRadius(radius, radius),
                    style = DrawStroke(width = 2.5.dp.toPx()),
                )
            }
        }

        // Tour steps are truly modal: swallow touches outside the card. Practice steps leave the
        // canvas and toolbar live so the learner can actually draw/undo/select/type.
        if (!isPractice) {
            Box(
                Modifier.fillMaxSize().pointerInput(step) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        }
                    }
                },
            )
        }

        Box(
            Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(12.dp),
            contentAlignment = if (centered) Alignment.Center else if (placeTop) Alignment.TopCenter else Alignment.BottomCenter,
        ) {
            val shape = MaterialTheme.shapes.large
            val interaction = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .widthIn(max = 520.dp).fillMaxWidth()
                    .clip(shape)
                    .background(palette.menuBg.toComposeColor())
                    .border(1.dp, accent.copy(alpha = 0.65f), shape)
                    .clickable(interactionSource = interaction, indication = null) {}
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        XnotesIcons.magicWand,
                        null,
                        tint = accent,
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
                            when (step) {
                                TutorialStep.DONE -> stringResource(R.string.tutorial_step_complete)
                                else -> stringResource(R.string.tutorial_step_progress, stepIndex + 1, STEP_COUNT)
                            },
                            color = palette.textDim.toComposeColor(),
                            fontSize = 11.5.sp,
                        )
                    }
                    if (step.usesPracticeNote) {
                        Text(
                            stringResource(R.string.tutorial_practice_badge),
                            color = accent,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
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
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (step != TutorialStep.WELCOME) {
                        TextButton(onClick = { previous() }) {
                            Text(stringResource(R.string.tutorial_back), fontSize = 12.5.sp)
                        }
                    }
                    if (isPractice && done) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = accent,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.tutorial_step_done),
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    when {
                        step == TutorialStep.WELCOME -> {
                            SheetButton(
                                stringResource(R.string.tutorial_start),
                                kind = ButtonKind.CONFIRM,
                            ) { next() }
                        }
                        step == TutorialStep.DONE -> {
                            SheetButton(
                                stringResource(R.string.tutorial_finish),
                                kind = ButtonKind.CONFIRM,
                            ) { editor.finishInteractiveTutorial() }
                        }
                        isPractice -> {
                            TextButton(onClick = { next() }) {
                                Text(stringResource(R.string.tutorial_skip_step), fontSize = 12.5.sp)
                            }
                        }
                        else -> {
                            SheetButton(
                                stringResource(R.string.tutorial_next),
                                kind = ButtonKind.CONFIRM,
                            ) { next() }
                        }
                    }
                }
            }
        }
    }
}
