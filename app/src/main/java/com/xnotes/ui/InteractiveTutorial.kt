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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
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
import com.xnotes.core.model.TableItem
import com.xnotes.core.model.TextItem
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolbarItem
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The primary editor, available to any tutorial anchor in the current screen. */
internal val LocalTutorialEditor = staticCompositionLocalOf<Editor?> { null }

/** Real on-screen controls the tutorial can spotlight, registered by their own composables. */
internal enum class TutorialAnchor {
    HOME_CREATE,
    HOME_MENU_BUTTON,
    NOTE_MORE,
    SIDEBAR,
    SIDEBAR_PREFS,
    SIDEBAR_ABOUT,
    NOTE_TOOLBAR,
    CANVAS_TOOLBAR,
    NOTE_CANVAS,
    LONG_PRESS_TARGET,
    TOOL_PEN,
    TOOL_COLORS,
    TOOL_HIGHLIGHTER,
    TOOL_ERASER,
    TOOL_SELECT,
    TOOL_SHAPE,
    TOOL_TABLE,
    TOOL_TEXT,
    TOOL_PAN,
    TOOL_INSERT,
    TOOL_UNDO,
    TOOL_REDO,
    TOOL_ZOOM,
    TOOL_SETTINGS,
    TOOL_CHAT,
    TOOL_MATH,
    TOOL_STYLES,
    TOOL_WAYPOINTS,
    TOOL_MINIMAP,
    TOOL_PENCILCASE,
    MATH_TABS,
    MATH_EXPRESSION,
    MATH_TAB_GRAPH2D,
    MATH_TAB_MATRIX,
    MATH_TAB_PYTHON,
    MATH_PYTHON_ENGINE,
    CHAT_MODEL,
    CHAT_ACTIONS,
    CHAT_PAGES,
    CHAT_PROMPT,
    PREFS_SEARCH,
    PREFS_CATEGORY,
    PREFS_THEME,
    PREFS_TOOLBAR_LOOK,
    PREFS_TOOLBAR_CONFIGURE,
    PREFS_PEN_BUTTONS,
    PREFS_PEN_SNAP,
    PREFS_TOUCH_FINGER,
    PREFS_TOUCH_TAPS,
    PREFS_NOTES_FULLSCREEN,
    PREFS_NOTES_PAGES,
    PREFS_NOTES_ZOOM,
    PREFS_NEW_NOTES_NAME,
    PREFS_NEW_NOTES_PAGE,
    PREFS_TEXT_MARKDOWN,
    PREFS_TEXT_CODE,
    PREFS_HOME_OPEN,
    PREFS_HOME_LAYOUT,
    PREFS_SYNC_ACCOUNT,
    PREFS_SYNC_DOWNLOAD,
    PREFS_OCR_LANGUAGE,
    PREFS_OCR_MATH,
    PREFS_OCR_AI,
    PREFS_OCR_LLM,
    PREFS_VLM_POLICIES,
    PREFS_SECURITY_OPENPGP,
    PREFS_SECURITY_PORT,
    PREFS_DEVICE_MEMORY,
    PREFS_DEVICE_BACKUP,
    PREFS_DEVICE_RESET,
    ABOUT_WIKI,
}

/** The complete guided tour: Home, notes, canvas, Math Studio, Preferences/LLM/security, and About. */
internal enum class TutorialStep {
    WELCOME,
    HOME_NOTES,
    HOME_NOTE_MENU,
    HOME_SIDEBAR,
    PREFS_SEARCH,
    PREFS_CATEGORIES,
    PREFS_APPEARANCE,
    PREFS_TOOLBAR,
    PREFS_PEN,
    PREFS_TOUCH,
    PREFS_NOTES,
    PREFS_NEW_NOTES,
    PREFS_TEXT,
    PREFS_HOME,
    PREFS_SYNC,
    PREFS_SECURITY,
    PREFS_OCR,
    PREFS_LLM_PROVIDER,
    PREFS_LLM_OPTIONS,
    PREFS_VLM_POLICIES,
    PREFS_DEVICE,
    HOME_ENCRYPTED_FOLDER,
    HOME_ENCRYPTED_FOLDER_DIALOG,
    HOME_ENCRYPTED_SHARE,
    NOTE_BASICS,
    NOTE_PEN_SETTINGS,
    PRACTICE_DRAW,
    PRACTICE_UNDO,
    PRACTICE_COLOR,
    NOTE_HIGHLIGHTER_SETTINGS,
    PRACTICE_HIGHLIGHT,
    NOTE_ERASER,
    PRACTICE_ERASE,
    NOTE_SHAPE,
    PRACTICE_SHAPE,
    NOTE_TABLE,
    PRACTICE_TABLE,
    PRACTICE_ZOOM,
    PRACTICE_SELECT,
    PRACTICE_TEXT,
    NOTE_INSERT,
    NOTE_LONG_PRESS,
    NOTE_SETTINGS,
    NOTE_MATH,
    NOTE_MATH_INSTANCE,
    MATH_STUDIO_TABS,
    MATH_CALCULATOR,
    MATH_GRAPH,
    MATH_MATRIX,
    MATH_PYTHON,
    MATH_INSTANCE,
    MATH_VLM,
    CANVAS_BASICS,
    CANVAS_DRAW,
    CANVAS_PAN,
    CANVAS_SHAPE,
    CANVAS_TEXT,
    CANVAS_INSERT,
    CANVAS_PEN_SETTINGS,
    CANVAS_STYLES,
    CANVAS_WAYPOINTS,
    CANVAS_MINIMAP,
    CANVAS_SETTINGS,
    CANVAS_ZOOM,
    LLM_CHAT_MODEL,
    LLM_CHAT_HISTORY,
    LLM_CHAT_PROMPT,
    LLM_CHAT_CONTEXT,
    LLM_CHAT_TOOLS,
    ABOUT_WIKI,
    DONE;

    val isPractice: Boolean
        get() = this in setOf(
            PRACTICE_DRAW, PRACTICE_UNDO, PRACTICE_COLOR, PRACTICE_HIGHLIGHT,
            PRACTICE_ERASE, PRACTICE_SHAPE, PRACTICE_TABLE, PRACTICE_ZOOM, PRACTICE_SELECT,
            PRACTICE_TEXT, CANVAS_DRAW,
        )

    /** Steps where the highlighted control itself stays live for the learner to tap. */
    val allowsTargetTap: Boolean
        get() = this == HOME_NOTES

    val usesPracticeDoc: Boolean
        get() = ordinal >= NOTE_BASICS.ordinal && ordinal <= LLM_CHAT_TOOLS.ordinal

    val isMath: Boolean
        get() = ordinal in MATH_STUDIO_TABS.ordinal..MATH_VLM.ordinal

    val isCanvas: Boolean
        get() = ordinal in CANVAS_BASICS.ordinal..CANVAS_ZOOM.ordinal

    val isPrefs: Boolean
        get() = ordinal >= PREFS_SEARCH.ordinal && ordinal <= PREFS_DEVICE.ordinal

    val isChat: Boolean
        get() = ordinal in LLM_CHAT_MODEL.ordinal..LLM_CHAT_TOOLS.ordinal

    val isNote: Boolean
        get() = ordinal >= NOTE_BASICS.ordinal && ordinal <= NOTE_MATH_INSTANCE.ordinal && !isMath

    fun prefCategory(): PrefCategory? = when (this) {
        PREFS_APPEARANCE -> PrefCategory.APPEARANCE
        PREFS_TOOLBAR -> PrefCategory.TOOLBAR
        PREFS_PEN -> PrefCategory.PEN
        PREFS_TOUCH -> PrefCategory.TOUCH
        PREFS_NOTES -> PrefCategory.NOTES
        PREFS_NEW_NOTES -> PrefCategory.NEW_NOTES
        PREFS_TEXT -> PrefCategory.TEXT
        PREFS_HOME -> PrefCategory.HOME
        PREFS_SYNC -> PrefCategory.SYNC
        PREFS_SECURITY -> PrefCategory.SECURITY
        PREFS_OCR, PREFS_LLM_PROVIDER, PREFS_LLM_OPTIONS -> PrefCategory.OCR
        PREFS_VLM_POLICIES -> PrefCategory.VLM_POLICIES
        PREFS_DEVICE -> PrefCategory.DEVICE
        else -> null
    }

    fun targetAnchors(): List<TutorialAnchor> = when (this) {
        HOME_NOTES -> listOf(TutorialAnchor.HOME_CREATE)
        HOME_NOTE_MENU -> listOf(TutorialAnchor.NOTE_MORE, TutorialAnchor.HOME_CREATE)
        HOME_SIDEBAR -> listOf(TutorialAnchor.PREFS_CATEGORY, TutorialAnchor.PREFS_SEARCH, TutorialAnchor.SIDEBAR, TutorialAnchor.SIDEBAR_PREFS)
        HOME_ENCRYPTED_FOLDER -> listOf(TutorialAnchor.HOME_CREATE)
        HOME_ENCRYPTED_FOLDER_DIALOG -> listOf(TutorialAnchor.HOME_CREATE)
        HOME_ENCRYPTED_SHARE -> listOf(TutorialAnchor.NOTE_MORE, TutorialAnchor.HOME_CREATE)
        NOTE_BASICS -> listOf(TutorialAnchor.NOTE_TOOLBAR)
        NOTE_PEN_SETTINGS -> listOf(TutorialAnchor.TOOL_PEN, TutorialAnchor.NOTE_TOOLBAR)
        PRACTICE_DRAW -> listOf(TutorialAnchor.TOOL_PEN, TutorialAnchor.NOTE_TOOLBAR)
        PRACTICE_UNDO -> listOf(TutorialAnchor.TOOL_UNDO, TutorialAnchor.NOTE_TOOLBAR)
        PRACTICE_COLOR -> listOf(TutorialAnchor.TOOL_COLORS, TutorialAnchor.TOOL_PEN, TutorialAnchor.NOTE_TOOLBAR)
        NOTE_HIGHLIGHTER_SETTINGS, PRACTICE_HIGHLIGHT -> listOf(TutorialAnchor.TOOL_HIGHLIGHTER, TutorialAnchor.NOTE_TOOLBAR)
        NOTE_ERASER, PRACTICE_ERASE -> listOf(TutorialAnchor.TOOL_ERASER, TutorialAnchor.NOTE_TOOLBAR)
        NOTE_SHAPE, PRACTICE_SHAPE -> listOf(TutorialAnchor.TOOL_SHAPE, TutorialAnchor.NOTE_TOOLBAR)
        NOTE_TABLE, PRACTICE_TABLE -> listOf(TutorialAnchor.TOOL_TABLE, TutorialAnchor.NOTE_TOOLBAR)
        PRACTICE_ZOOM -> listOf(TutorialAnchor.TOOL_ZOOM, TutorialAnchor.NOTE_TOOLBAR)
        PRACTICE_SELECT -> listOf(TutorialAnchor.TOOL_SELECT, TutorialAnchor.NOTE_TOOLBAR)
        PRACTICE_TEXT -> listOf(TutorialAnchor.TOOL_TEXT, TutorialAnchor.NOTE_TOOLBAR)
        NOTE_INSERT -> listOf(TutorialAnchor.TOOL_INSERT, TutorialAnchor.NOTE_TOOLBAR)
        NOTE_LONG_PRESS -> listOf(TutorialAnchor.LONG_PRESS_TARGET, TutorialAnchor.NOTE_CANVAS)
        NOTE_SETTINGS -> listOf(TutorialAnchor.TOOL_SETTINGS, TutorialAnchor.NOTE_TOOLBAR)
        NOTE_MATH -> listOf(TutorialAnchor.TOOL_MATH, TutorialAnchor.NOTE_TOOLBAR)
        NOTE_MATH_INSTANCE -> listOf(TutorialAnchor.TOOL_INSERT, TutorialAnchor.TOOL_MATH, TutorialAnchor.NOTE_TOOLBAR)
        MATH_STUDIO_TABS -> listOf(TutorialAnchor.MATH_TABS)
        MATH_CALCULATOR -> listOf(TutorialAnchor.MATH_EXPRESSION, TutorialAnchor.MATH_TABS)
        MATH_GRAPH -> listOf(TutorialAnchor.MATH_TAB_GRAPH2D, TutorialAnchor.MATH_TABS)
        MATH_MATRIX -> listOf(TutorialAnchor.MATH_TAB_MATRIX, TutorialAnchor.MATH_TABS)
        MATH_PYTHON -> listOf(TutorialAnchor.MATH_PYTHON_ENGINE, TutorialAnchor.MATH_TAB_PYTHON, TutorialAnchor.MATH_TABS)
        MATH_INSTANCE -> listOf(TutorialAnchor.MATH_TABS)
        MATH_VLM -> listOf(TutorialAnchor.MATH_TABS)
        CANVAS_BASICS -> listOf(TutorialAnchor.CANVAS_TOOLBAR, TutorialAnchor.TOOL_PEN)
        CANVAS_DRAW -> listOf(TutorialAnchor.TOOL_PEN, TutorialAnchor.CANVAS_TOOLBAR)
        CANVAS_PAN -> listOf(TutorialAnchor.TOOL_PAN, TutorialAnchor.CANVAS_TOOLBAR)
        CANVAS_SHAPE -> listOf(TutorialAnchor.TOOL_SHAPE, TutorialAnchor.CANVAS_TOOLBAR)
        CANVAS_TEXT -> listOf(TutorialAnchor.TOOL_TEXT, TutorialAnchor.CANVAS_TOOLBAR)
        CANVAS_INSERT -> listOf(TutorialAnchor.TOOL_INSERT, TutorialAnchor.CANVAS_TOOLBAR)
        CANVAS_PEN_SETTINGS -> listOf(TutorialAnchor.TOOL_PEN, TutorialAnchor.CANVAS_TOOLBAR)
        CANVAS_STYLES -> listOf(TutorialAnchor.TOOL_STYLES, TutorialAnchor.CANVAS_TOOLBAR)
        CANVAS_WAYPOINTS -> listOf(TutorialAnchor.TOOL_WAYPOINTS, TutorialAnchor.CANVAS_TOOLBAR)
        CANVAS_MINIMAP -> listOf(TutorialAnchor.TOOL_MINIMAP, TutorialAnchor.CANVAS_TOOLBAR)
        CANVAS_SETTINGS -> listOf(TutorialAnchor.TOOL_SETTINGS, TutorialAnchor.CANVAS_TOOLBAR)
        CANVAS_ZOOM -> listOf(TutorialAnchor.TOOL_ZOOM, TutorialAnchor.CANVAS_TOOLBAR)
        PREFS_SEARCH -> listOf(TutorialAnchor.PREFS_SEARCH)
        PREFS_CATEGORIES -> listOf(TutorialAnchor.PREFS_CATEGORY)
        PREFS_APPEARANCE -> listOf(TutorialAnchor.PREFS_THEME, TutorialAnchor.PREFS_CATEGORY)
        PREFS_TOOLBAR -> listOf(TutorialAnchor.PREFS_TOOLBAR_CONFIGURE, TutorialAnchor.PREFS_TOOLBAR_LOOK)
        PREFS_PEN -> listOf(TutorialAnchor.PREFS_PEN_BUTTONS, TutorialAnchor.PREFS_PEN_SNAP)
        PREFS_TOUCH -> listOf(TutorialAnchor.PREFS_TOUCH_FINGER, TutorialAnchor.PREFS_TOUCH_TAPS)
        PREFS_NOTES -> listOf(TutorialAnchor.PREFS_NOTES_FULLSCREEN, TutorialAnchor.PREFS_NOTES_PAGES, TutorialAnchor.PREFS_NOTES_ZOOM)
        PREFS_NEW_NOTES -> listOf(TutorialAnchor.PREFS_NEW_NOTES_NAME, TutorialAnchor.PREFS_NEW_NOTES_PAGE)
        PREFS_TEXT -> listOf(TutorialAnchor.PREFS_TEXT_MARKDOWN, TutorialAnchor.PREFS_TEXT_CODE)
        PREFS_HOME -> listOf(TutorialAnchor.PREFS_HOME_OPEN, TutorialAnchor.PREFS_HOME_LAYOUT)
        PREFS_SYNC -> listOf(TutorialAnchor.PREFS_SYNC_ACCOUNT, TutorialAnchor.PREFS_SYNC_DOWNLOAD)
        PREFS_SECURITY -> listOf(TutorialAnchor.PREFS_SECURITY_OPENPGP, TutorialAnchor.PREFS_SECURITY_PORT)
        PREFS_OCR -> listOf(TutorialAnchor.PREFS_OCR_LANGUAGE, TutorialAnchor.PREFS_OCR_MATH)
        PREFS_LLM_PROVIDER -> listOf(TutorialAnchor.PREFS_OCR_AI)
        PREFS_LLM_OPTIONS -> listOf(TutorialAnchor.PREFS_OCR_LLM)
        PREFS_VLM_POLICIES -> listOf(TutorialAnchor.PREFS_VLM_POLICIES)
        PREFS_DEVICE -> listOf(TutorialAnchor.PREFS_DEVICE_MEMORY, TutorialAnchor.PREFS_DEVICE_BACKUP, TutorialAnchor.PREFS_DEVICE_RESET)
        LLM_CHAT_MODEL -> listOf(TutorialAnchor.CHAT_MODEL)
        LLM_CHAT_HISTORY -> listOf(TutorialAnchor.CHAT_ACTIONS, TutorialAnchor.CHAT_MODEL)
        LLM_CHAT_PROMPT -> listOf(TutorialAnchor.CHAT_PROMPT)
        LLM_CHAT_CONTEXT -> listOf(TutorialAnchor.CHAT_PAGES, TutorialAnchor.CHAT_PROMPT)
        LLM_CHAT_TOOLS -> listOf(TutorialAnchor.CHAT_PROMPT, TutorialAnchor.CHAT_MODEL)
        ABOUT_WIKI -> listOf(TutorialAnchor.ABOUT_WIKI)
        else -> emptyList()
    }

    fun next(): TutorialStep = entries.getOrElse(ordinal + 1) { this }

    fun previous(): TutorialStep = entries.getOrElse(ordinal - 1) { this }
}

/** Maps one real toolbar item to the spotlit control, avoiding duplicate anchors for siblings. */
internal fun toolbarAnchorFor(item: ToolbarItem, canvas: Boolean = false): TutorialAnchor? = when (item) {
    // Pen-family siblings each have their own button; only the ordinary Pen carries the Pen anchor,
    // so a later Dashed/Taper button cannot overwrite the spotlight.
    ToolbarItem.PEN -> TutorialAnchor.TOOL_PEN
    ToolbarItem.COLORS -> TutorialAnchor.TOOL_COLORS
    ToolbarItem.HIGHLIGHTER -> TutorialAnchor.TOOL_HIGHLIGHTER
    ToolbarItem.ERASER -> TutorialAnchor.TOOL_ERASER
    ToolbarItem.SELECT -> TutorialAnchor.TOOL_SELECT
    ToolbarItem.SHAPE -> TutorialAnchor.TOOL_SHAPE
    ToolbarItem.TABLE -> TutorialAnchor.TOOL_TABLE
    ToolbarItem.TEXT -> if (canvas) null else TutorialAnchor.TOOL_TEXT
    ToolbarItem.TEXT_BOX -> if (canvas) TutorialAnchor.TOOL_TEXT else null
    ToolbarItem.PAN -> TutorialAnchor.TOOL_PAN
    ToolbarItem.IMAGE -> TutorialAnchor.TOOL_INSERT
    ToolbarItem.UNDO -> TutorialAnchor.TOOL_UNDO
    ToolbarItem.REDO -> TutorialAnchor.TOOL_REDO
    ToolbarItem.ZOOM -> TutorialAnchor.TOOL_ZOOM
    ToolbarItem.SETTINGS -> TutorialAnchor.TOOL_SETTINGS
    ToolbarItem.CHAT -> TutorialAnchor.TOOL_CHAT
    ToolbarItem.MATH -> TutorialAnchor.TOOL_MATH
    ToolbarItem.STYLES -> TutorialAnchor.TOOL_STYLES
    ToolbarItem.WAYPOINTS -> TutorialAnchor.TOOL_WAYPOINTS
    ToolbarItem.MINIMAP -> TutorialAnchor.TOOL_MINIMAP
    ToolbarItem.PENCILCASE -> TutorialAnchor.TOOL_PENCILCASE
    else -> null
}

private val STEP_COUNT = TutorialStep.entries.size

/**
 * Records the bounds of a real UI item in root coordinates while the tutorial is open. Every target
 * is wrapped by a card spotlight, so the walkthrough points at the actual controls rather than
 * drawing detached mocks. The focused anchor also scrolls itself into view in Preferences.
 */
internal fun Modifier.tutorialAnchor(editor: Editor, anchor: TutorialAnchor): Modifier {
    if (!editor.tutorialOpen) return this
    return composed {
        val last = remember { arrayOfNulls<Rect>(1) }
        val requester = remember(anchor) { BringIntoViewRequester() }
        DisposableEffect(editor, anchor) {
            onDispose {
                val rect = last[0]
                if (rect != null && editor.tutorialAnchors[anchor] == rect) editor.tutorialAnchors.remove(anchor)
            }
        }
        LaunchedEffect(editor.tutorialOpen, editor.tutorialStep, editor.tutorialFocusAnchor, anchor) {
            if (editor.tutorialOpen && editor.tutorialFocusAnchor == anchor) {
                delay(140)
                runCatching { requester.bringIntoView() }
                delay(80)
            }
        }
        bringIntoViewRequester(requester).onGloballyPositioned { coords ->
            val rect = coords.boundsInRoot()
            last[0] = rect
            editor.tutorialAnchors[anchor] = rect
        }
    }
}

/** Wraps one rendered toolbar item in its real bar orientation, anchored only when one is needed. */
@Composable
internal fun TutorialToolbarItem(editor: Editor, anchor: TutorialAnchor?, content: @Composable () -> Unit) {
    if (!editor.tutorialOpen || anchor == null) {
        content()
        return
    }
    if (LocalBar.current.vertical) {
        Column(Modifier.tutorialAnchor(editor, anchor), horizontalAlignment = Alignment.CenterHorizontally) { content() }
    } else {
        Row(Modifier.tutorialAnchor(editor, anchor), verticalAlignment = Alignment.CenterVertically) { content() }
    }
}

/** Opaque touch sink for the scrim outside a spotlight hole. */
@Composable
private fun TutorialTouchBlocker(step: TutorialStep, modifier: Modifier) {
    Box(
        modifier.pointerInput(step) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    event.changes.forEach { it.consume() }
                }
            }
        },
    )
}

/** Explanatory card embedded at the top of a real modal dialog the walkthrough is showing. */
@Composable
internal fun TutorialVaultDialogBanner(editor: Editor) {
    val palette = LocalPalette.current
    val accent = palette.accent.toComposeColor()
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.menuBg.toComposeColor())
            .border(1.dp, accent.copy(alpha = 0.65f), shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(XnotesIcons.magicWand, null, tint = accent, modifier = Modifier.size(18.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.tutorial_home_encrypted_folder_dialog_title),
                    color = palette.text.toComposeColor(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
                Text(
                    stringResource(R.string.tutorial_step_progress, editor.tutorialStep.ordinal + 1, TutorialStep.entries.size),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 11.sp,
                )
            }
        }
        Text(
            stringResource(R.string.tutorial_home_encrypted_folder_dialog_body),
            color = palette.textDim.toComposeColor(),
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
    }
}

/** Back and Next for a tutorial step shown inside a real dialog window. */
@Composable
internal fun TutorialVaultDialogActions(editor: Editor) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { editor.tutorialStep = editor.tutorialStep.previous() }) {
            Text(stringResource(R.string.tutorial_back), fontSize = 13.sp)
        }
        Spacer(Modifier.weight(1f))
        SheetButton(
            stringResource(R.string.tutorial_next),
            kind = ButtonKind.CONFIRM,
        ) { editor.tutorialStep = editor.tutorialStep.next() }
    }
}

/** In-composition overload for surfaces that do not carry an Editor parameter directly. */
@Composable
internal fun Modifier.tutorialAnchor(anchor: TutorialAnchor): Modifier {
    val editor = LocalTutorialEditor.current ?: return this
    return this.tutorialAnchor(editor, anchor)
}

/** Marks a region of the real UI as a tutorial target without changing its layout size. */
@Composable
internal fun TutorialAnchorBox(
    anchor: TutorialAnchor,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val editor = LocalTutorialEditor.current
    Box(modifier.then(if (editor != null) Modifier.tutorialAnchor(editor, anchor) else Modifier)) { content() }
}

/**
 * Modal guided walkthrough over the live app. Cards dim the screen and cut a spotlight around an
 * actual UI anchor. Tour steps drive real surfaces (note/canvas practice docs, Preferences pages,
 * Math Studio, the chat panel, menus and About); drawing practice steps leave the highlighted tool
 * and canvas live so the learner can act and advance automatically.
 */
@Composable
fun InteractiveTutorialOverlay(editor: Editor) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val accent = palette.accent.toComposeColor()
    val step = editor.tutorialStep
    val stepIndex = step.ordinal.coerceIn(0, STEP_COUNT - 1)
    val isPractice = step.isPractice

    // Practice-note / practice-canvas observations.
    val version = editor.contentVersion
    val flowTick = editor.flowSelTick
    val tool = editor.tool
    val color = editor.activeColorIndex
    val zoom = editor.zoomPercent
    val selection = editor.hasSelection
    val editingText = editor.editingField != null
    val canvasOpen = editor.canvasOpen
    val canvasCanUndo = if (canvasOpen) editor.infinite.canUndo else false
    val flowTextPresent = remember(flowTick, version) {
        editor.state.document.flow.paragraphs.any { it.plainText().isNotBlank() }
    }
    val pageItems = remember(version) { editor.state.document.pages.flatMap { it.items } }
    val inkCount = remember(version) { pageItems.count { it is Stroke || it is ShapeItem } }
    val highlighterCount = remember(version) { pageItems.count { it is Stroke && it.tool == Tool.HIGHLIGHTER } }
    val shapeCount = remember(version) { pageItems.count { it is ShapeItem } }
    val tableCount = remember(version) { pageItems.count { it is TableItem } }
    val textCount = remember(version) { pageItems.count { it is TextItem } }

    var baseInk by remember(step) { mutableIntStateOf(inkCount) }
    var baseColor by remember(step) { mutableIntStateOf(color) }
    var baseHigh by remember(step) { mutableIntStateOf(highlighterCount) }
    var baseShapes by remember(step) { mutableIntStateOf(shapeCount) }
    var baseTables by remember(step) { mutableIntStateOf(tableCount) }
    var baseZoom by remember(step) { mutableIntStateOf(zoom) }
    var baseText by remember(step) { mutableIntStateOf(textCount) }
    var baseCanvasUndo by remember(step) { mutableStateOf(canvasCanUndo) }

    val done = when (step) {
        TutorialStep.PRACTICE_DRAW -> inkCount > 0
        TutorialStep.PRACTICE_UNDO -> inkCount < baseInk
        TutorialStep.PRACTICE_COLOR -> color != baseColor && inkCount > baseInk
        TutorialStep.PRACTICE_HIGHLIGHT -> highlighterCount > baseHigh
        TutorialStep.PRACTICE_ERASE -> inkCount != baseInk
        TutorialStep.PRACTICE_SHAPE -> shapeCount > baseShapes
        TutorialStep.PRACTICE_TABLE -> tableCount > baseTables
        TutorialStep.PRACTICE_ZOOM -> zoom != baseZoom
        TutorialStep.PRACTICE_SELECT -> selection
        TutorialStep.PRACTICE_TEXT -> editingText || textCount > baseText || flowTextPresent
        TutorialStep.CANVAS_DRAW -> canvasOpen && canvasCanUndo != baseCanvasUndo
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

    // Drive real app state for each stop: navigation, practice docs, Preferences, Math Studio, chat.
    LaunchedEffect(editor.tutorialOpen, step) {
        if (!editor.tutorialOpen) return@LaunchedEffect
        editor.tutorialPrefCategory = null
        editor.tutorialPrefSub = null
        editor.tutorialNoteMenuUri = null
        if (!step.isMath) editor.closeTutorialMathStudio()
        editor.chatOpen = step.isChat
        when {
            step == TutorialStep.WELCOME || step == TutorialStep.HOME_NOTES || step == TutorialStep.DONE -> {
                editor.tutorialGoBackstage(BackstageView.HOME)
                editor.tutorialFocusAnchor = if (step == TutorialStep.HOME_NOTES) TutorialAnchor.HOME_CREATE else null
            }
            step == TutorialStep.HOME_SIDEBAR -> {
                editor.tutorialGoBackstage(BackstageView.PREFERENCES)
                editor.tutorialFocusAnchor = TutorialAnchor.PREFS_CATEGORY
            }
            step.isPrefs -> {
                editor.tutorialGoBackstage(BackstageView.PREFERENCES)
                editor.tutorialPrefCategory = step.prefCategory()
                editor.tutorialFocusAnchor = step.targetAnchors().firstOrNull()
            }
            step == TutorialStep.HOME_NOTE_MENU || step == TutorialStep.HOME_ENCRYPTED_SHARE -> {
                editor.tutorialGoBackstage(BackstageView.HOME)
                editor.tutorialFocusAnchor = null
                val uri = editor.tutorialEnsureNoteForMenu()
                if (editor.tutorialOpen && editor.tutorialStep == step) editor.tutorialNoteMenuUri = uri
            }
            step == TutorialStep.HOME_ENCRYPTED_FOLDER -> {
                editor.tutorialGoBackstage(BackstageView.HOME)
                editor.tutorialFocusAnchor = TutorialAnchor.HOME_CREATE
            }
            step == TutorialStep.HOME_ENCRYPTED_FOLDER_DIALOG -> {
                editor.tutorialGoBackstage(BackstageView.HOME)
            }
            step == TutorialStep.ABOUT_WIKI -> {
                editor.tutorialGoBackstage(BackstageView.ABOUT)
                editor.tutorialFocusAnchor = TutorialAnchor.ABOUT_WIKI
            }
            step.isChat -> {
                editor.ensureTutorialPracticeNote()
                editor.dismissContextMenu()
                editor.tray.preferencesOpen = false
                editor.tutorialFocusAnchor = step.targetAnchors().firstOrNull()
            }
            step.isMath -> {
                editor.ensureTutorialPracticeNote()
                editor.dismissContextMenu()
                editor.tray.preferencesOpen = false
                editor.tutorialFocusAnchor = step.targetAnchors().firstOrNull()
                val mathTab = when (step) {
                    TutorialStep.MATH_GRAPH -> "GRAPH_2D"
                    TutorialStep.MATH_MATRIX -> "MATRIX"
                    TutorialStep.MATH_PYTHON -> "PYTHON"
                    else -> "CALCULATOR"
                }
                editor.requestTutorialMathStudio(mathTab)
            }
            step.isCanvas -> {
                editor.dismissContextMenu()
                editor.tray.preferencesOpen = false
                editor.ensureTutorialPracticeCanvas()
                editor.tutorialFocusAnchor = step.targetAnchors().firstOrNull()
                if (step == TutorialStep.CANVAS_BASICS || step == TutorialStep.CANVAS_DRAW ||
                    step == TutorialStep.CANVAS_PEN_SETTINGS
                ) editor.infinite.armTool(Tool.PEN)
            }
            step.isNote -> {
                if (step == TutorialStep.NOTE_BASICS) editor.discardTutorialSampleNote()
                editor.tray.preferencesOpen = false
                editor.ensureTutorialPracticeNote()
                editor.tutorialFocusAnchor = step.targetAnchors().firstOrNull()
                when (step) {
                    TutorialStep.NOTE_BASICS, TutorialStep.NOTE_PEN_SETTINGS, TutorialStep.PRACTICE_DRAW ->
                        editor.selectTool(Tool.PEN)
                    TutorialStep.NOTE_HIGHLIGHTER_SETTINGS, TutorialStep.PRACTICE_HIGHLIGHT ->
                        editor.selectTool(Tool.HIGHLIGHTER)
                    TutorialStep.NOTE_ERASER -> {
                        editor.selectTool(Tool.ERASER)
                        editor.seedTutorialInk()
                    }
                    TutorialStep.PRACTICE_ERASE -> editor.selectTool(Tool.ERASER)
                    TutorialStep.NOTE_SHAPE, TutorialStep.PRACTICE_SHAPE -> editor.selectTool(Tool.SHAPE)
                    TutorialStep.NOTE_TABLE, TutorialStep.PRACTICE_TABLE -> editor.selectTool(Tool.TABLE)
                    else -> Unit
                }
                if (step == TutorialStep.NOTE_LONG_PRESS) editor.openTutorialLongPressMenu() else editor.dismissContextMenu()
            }
        }
    }

    // Hands-on practice steps advance themselves as soon as the real editor state shows the action.
    LaunchedEffect(step, done) {
        if (step.isPractice && done) {
            delay(260)
            if (editor.tutorialStep == step) editor.tutorialStep = step.next()
        }
    }

    BackHandler {
        if (step != TutorialStep.WELCOME) previous() else editor.finishInteractiveTutorial()
    }
    // The vault dialog carries its own tutorial callout inside the dialog window; hide the
    // activity-window card behind it while that step is active.
    if (step == TutorialStep.HOME_ENCRYPTED_FOLDER_DIALOG) return

    val candidates = when (step) {
        TutorialStep.HOME_NOTE_MENU ->
            if (editor.tutorialNoteMenuUri != null) listOf(TutorialAnchor.NOTE_MORE)
            else listOf(TutorialAnchor.HOME_CREATE)
        TutorialStep.HOME_ENCRYPTED_SHARE ->
            if (editor.tutorialNoteMenuUri != null) listOf(TutorialAnchor.NOTE_MORE, TutorialAnchor.HOME_CREATE)
            else listOf(TutorialAnchor.HOME_CREATE)
        else -> step.targetAnchors()
    }
    val target: Rect? = candidates.firstNotNullOfOrNull { editor.tutorialAnchors[it] }
        ?.takeUnless { it.isEmpty }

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
        TutorialStep.HOME_ENCRYPTED_FOLDER -> { titleRes = R.string.tutorial_home_encrypted_folder_title; bodyRes = R.string.tutorial_home_encrypted_folder_body }
        TutorialStep.HOME_ENCRYPTED_FOLDER_DIALOG -> { titleRes = R.string.tutorial_home_encrypted_folder_dialog_title; bodyRes = R.string.tutorial_home_encrypted_folder_dialog_body }
        TutorialStep.HOME_ENCRYPTED_SHARE -> {
            titleRes = R.string.tutorial_home_encrypted_share_title
            bodyRes = if (editor.tutorialNoteMenuUri != null) R.string.tutorial_home_encrypted_share_body_with_note
            else R.string.tutorial_home_encrypted_share_body_empty
        }
        TutorialStep.NOTE_BASICS -> { titleRes = R.string.tutorial_note_basics_title; bodyRes = R.string.tutorial_note_basics_body }
        TutorialStep.NOTE_PEN_SETTINGS -> { titleRes = R.string.tutorial_note_pen_settings_title; bodyRes = R.string.tutorial_note_pen_settings_body }
        TutorialStep.PRACTICE_DRAW -> { titleRes = R.string.tutorial_step_draw_title; bodyRes = R.string.tutorial_step_draw_body }
        TutorialStep.PRACTICE_UNDO -> { titleRes = R.string.tutorial_step_undo_title; bodyRes = R.string.tutorial_step_undo_body }
        TutorialStep.PRACTICE_COLOR -> { titleRes = R.string.tutorial_step_color_title; bodyRes = R.string.tutorial_step_color_body }
        TutorialStep.NOTE_HIGHLIGHTER_SETTINGS -> { titleRes = R.string.tutorial_note_highlighter_settings_title; bodyRes = R.string.tutorial_note_highlighter_settings_body }
        TutorialStep.PRACTICE_HIGHLIGHT -> { titleRes = R.string.tutorial_step_highlight_title; bodyRes = R.string.tutorial_step_highlight_body }
        TutorialStep.NOTE_ERASER -> { titleRes = R.string.tutorial_note_eraser_title; bodyRes = R.string.tutorial_note_eraser_body }
        TutorialStep.PRACTICE_ERASE -> { titleRes = R.string.tutorial_step_erase_title; bodyRes = R.string.tutorial_step_erase_body }
        TutorialStep.NOTE_SHAPE -> { titleRes = R.string.tutorial_note_shape_title; bodyRes = R.string.tutorial_note_shape_body }
        TutorialStep.PRACTICE_SHAPE -> { titleRes = R.string.tutorial_step_shape_title; bodyRes = R.string.tutorial_step_shape_body }
        TutorialStep.NOTE_TABLE -> { titleRes = R.string.tutorial_note_table_title; bodyRes = R.string.tutorial_note_table_body }
        TutorialStep.PRACTICE_TABLE -> { titleRes = R.string.tutorial_step_table_title; bodyRes = R.string.tutorial_step_table_body }
        TutorialStep.PRACTICE_ZOOM -> { titleRes = R.string.tutorial_step_zoom_title; bodyRes = R.string.tutorial_step_zoom_body }
        TutorialStep.PRACTICE_SELECT -> { titleRes = R.string.tutorial_step_select_title; bodyRes = R.string.tutorial_step_select_body }
        TutorialStep.PRACTICE_TEXT -> { titleRes = R.string.tutorial_step_text_title; bodyRes = R.string.tutorial_step_text_body }
        TutorialStep.NOTE_INSERT -> { titleRes = R.string.tutorial_note_insert_title; bodyRes = R.string.tutorial_note_insert_body }
        TutorialStep.NOTE_LONG_PRESS -> { titleRes = R.string.tutorial_long_press_title; bodyRes = R.string.tutorial_long_press_body }
        TutorialStep.NOTE_SETTINGS -> { titleRes = R.string.tutorial_note_settings_title; bodyRes = R.string.tutorial_note_settings_body }
        TutorialStep.NOTE_MATH -> { titleRes = R.string.tutorial_note_math_title; bodyRes = R.string.tutorial_note_math_body }
        TutorialStep.NOTE_MATH_INSTANCE -> { titleRes = R.string.tutorial_note_math_instance_title; bodyRes = R.string.tutorial_note_math_instance_body }
        TutorialStep.MATH_STUDIO_TABS -> { titleRes = R.string.tutorial_math_tabs_title; bodyRes = R.string.tutorial_math_tabs_body }
        TutorialStep.MATH_CALCULATOR -> { titleRes = R.string.tutorial_math_calculator_title; bodyRes = R.string.tutorial_math_calculator_body }
        TutorialStep.MATH_GRAPH -> { titleRes = R.string.tutorial_math_graph_title; bodyRes = R.string.tutorial_math_graph_body }
        TutorialStep.MATH_MATRIX -> { titleRes = R.string.tutorial_math_matrix_title; bodyRes = R.string.tutorial_math_matrix_body }
        TutorialStep.MATH_PYTHON -> { titleRes = R.string.tutorial_math_python_title; bodyRes = R.string.tutorial_math_python_body }
        TutorialStep.MATH_INSTANCE -> { titleRes = R.string.tutorial_math_instance_title; bodyRes = R.string.tutorial_math_instance_body }
        TutorialStep.MATH_VLM -> { titleRes = R.string.tutorial_math_vlm_title; bodyRes = R.string.tutorial_math_vlm_body }
        TutorialStep.CANVAS_BASICS -> { titleRes = R.string.tutorial_canvas_basics_title; bodyRes = R.string.tutorial_canvas_basics_body }
        TutorialStep.CANVAS_DRAW -> { titleRes = R.string.tutorial_canvas_draw_title; bodyRes = R.string.tutorial_canvas_draw_body }
        TutorialStep.CANVAS_PAN -> { titleRes = R.string.tutorial_canvas_pan_title; bodyRes = R.string.tutorial_canvas_pan_body }
        TutorialStep.CANVAS_SHAPE -> { titleRes = R.string.tutorial_canvas_shape_title; bodyRes = R.string.tutorial_canvas_shape_body }
        TutorialStep.CANVAS_TEXT -> { titleRes = R.string.tutorial_canvas_text_title; bodyRes = R.string.tutorial_canvas_text_body }
        TutorialStep.CANVAS_INSERT -> { titleRes = R.string.tutorial_canvas_insert_title; bodyRes = R.string.tutorial_canvas_insert_body }
        TutorialStep.CANVAS_PEN_SETTINGS -> { titleRes = R.string.tutorial_canvas_pen_settings_title; bodyRes = R.string.tutorial_canvas_pen_settings_body }
        TutorialStep.CANVAS_STYLES -> { titleRes = R.string.tutorial_canvas_styles_title; bodyRes = R.string.tutorial_canvas_styles_body }
        TutorialStep.CANVAS_WAYPOINTS -> { titleRes = R.string.tutorial_canvas_waypoints_title; bodyRes = R.string.tutorial_canvas_waypoints_body }
        TutorialStep.CANVAS_MINIMAP -> { titleRes = R.string.tutorial_canvas_minimap_title; bodyRes = R.string.tutorial_canvas_minimap_body }
        TutorialStep.CANVAS_SETTINGS -> { titleRes = R.string.tutorial_canvas_settings_title; bodyRes = R.string.tutorial_canvas_settings_body }
        TutorialStep.CANVAS_ZOOM -> { titleRes = R.string.tutorial_canvas_zoom_title; bodyRes = R.string.tutorial_canvas_zoom_body }
        TutorialStep.PREFS_SEARCH -> { titleRes = R.string.tutorial_prefs_search_title; bodyRes = R.string.tutorial_prefs_search_body }
        TutorialStep.PREFS_CATEGORIES -> { titleRes = R.string.tutorial_prefs_categories_title; bodyRes = R.string.tutorial_prefs_categories_body }
        TutorialStep.PREFS_APPEARANCE -> { titleRes = R.string.tutorial_prefs_appearance_title; bodyRes = R.string.tutorial_prefs_appearance_body }
        TutorialStep.PREFS_TOOLBAR -> { titleRes = R.string.tutorial_prefs_toolbar_title; bodyRes = R.string.tutorial_prefs_toolbar_body }
        TutorialStep.PREFS_PEN -> { titleRes = R.string.tutorial_prefs_pen_title; bodyRes = R.string.tutorial_prefs_pen_body }
        TutorialStep.PREFS_TOUCH -> { titleRes = R.string.tutorial_prefs_touch_title; bodyRes = R.string.tutorial_prefs_touch_body }
        TutorialStep.PREFS_NOTES -> { titleRes = R.string.tutorial_prefs_notes_title; bodyRes = R.string.tutorial_prefs_notes_body }
        TutorialStep.PREFS_NEW_NOTES -> { titleRes = R.string.tutorial_prefs_new_notes_title; bodyRes = R.string.tutorial_prefs_new_notes_body }
        TutorialStep.PREFS_TEXT -> { titleRes = R.string.tutorial_prefs_text_title; bodyRes = R.string.tutorial_prefs_text_body }
        TutorialStep.PREFS_HOME -> { titleRes = R.string.tutorial_prefs_home_title; bodyRes = R.string.tutorial_prefs_home_body }
        TutorialStep.PREFS_SYNC -> { titleRes = R.string.tutorial_prefs_sync_title; bodyRes = R.string.tutorial_prefs_sync_body }
        TutorialStep.PREFS_SECURITY -> { titleRes = R.string.tutorial_prefs_security_title; bodyRes = R.string.tutorial_prefs_security_body }
        TutorialStep.PREFS_OCR -> { titleRes = R.string.tutorial_prefs_ocr_title; bodyRes = R.string.tutorial_prefs_ocr_body }
        TutorialStep.PREFS_LLM_PROVIDER -> { titleRes = R.string.tutorial_prefs_llm_provider_title; bodyRes = R.string.tutorial_prefs_llm_provider_body }
        TutorialStep.PREFS_LLM_OPTIONS -> { titleRes = R.string.tutorial_prefs_llm_options_title; bodyRes = R.string.tutorial_prefs_llm_options_body }
        TutorialStep.PREFS_VLM_POLICIES -> { titleRes = R.string.tutorial_prefs_vlm_policies_title; bodyRes = R.string.tutorial_prefs_vlm_policies_body }
        TutorialStep.PREFS_DEVICE -> { titleRes = R.string.tutorial_prefs_device_title; bodyRes = R.string.tutorial_prefs_device_body }
        TutorialStep.LLM_CHAT_MODEL -> { titleRes = R.string.tutorial_chat_model_title; bodyRes = R.string.tutorial_chat_model_body }
        TutorialStep.LLM_CHAT_HISTORY -> { titleRes = R.string.tutorial_chat_history_title; bodyRes = R.string.tutorial_chat_history_body }
        TutorialStep.LLM_CHAT_PROMPT -> { titleRes = R.string.tutorial_chat_prompt_title; bodyRes = R.string.tutorial_chat_prompt_body }
        TutorialStep.LLM_CHAT_CONTEXT -> { titleRes = R.string.tutorial_chat_context_title; bodyRes = R.string.tutorial_chat_context_body }
        TutorialStep.LLM_CHAT_TOOLS -> { titleRes = R.string.tutorial_chat_tools_title; bodyRes = R.string.tutorial_chat_tools_body }
        TutorialStep.ABOUT_WIKI -> { titleRes = R.string.tutorial_about_wiki_title; bodyRes = R.string.tutorial_about_wiki_body }
        TutorialStep.DONE -> { titleRes = R.string.tutorial_step_done_title; bodyRes = R.string.tutorial_step_done_body }
    }

    val centered = step == TutorialStep.WELCOME || step == TutorialStep.DONE
    val scrimAlpha = if (isPractice) 0.20f else 0.58f

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val targetCenterY = target?.let { with(density) { it.center.y.toDp() } }
        val placeTop = step == TutorialStep.NOTE_LONG_PRESS ||
            (targetCenterY != null && targetCenterY > maxHeight / 2)

        Canvas(Modifier.fillMaxSize()) {
            val hole = target?.let { t ->
                val pad = 6.dp.toPx()
                var left = t.left - pad
                var top = t.top - pad
                var right = t.right + pad
                var bottom = t.bottom + pad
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

        // Tour steps are modal, except practice steps (and the Home create button step, whose
        // highlighted control stays tappable) where the real screen stays live.
        if (!isPractice) {
            if (step.allowsTargetTap && target != null) {
                val pad = with(density) { 8.dp.toPx() }
                val w = with(density) { maxWidth.toPx() }
                val h = with(density) { maxHeight.toPx() }
                val l = (target.left - pad).coerceIn(0f, w)
                val t = (target.top - pad).coerceIn(0f, h)
                val r = (target.right + pad).coerceIn(0f, w)
                val b = (target.bottom + pad).coerceIn(0f, h)
                fun dp(v: Float) = with(density) { v.toDp() }
                TutorialTouchBlocker(step, Modifier.offset(0.dp, 0.dp).size(dp(l), maxHeight))
                TutorialTouchBlocker(step, Modifier.offset(dp(r), 0.dp).size(dp((w - r).coerceAtLeast(0f)), maxHeight))
                TutorialTouchBlocker(step, Modifier.offset(dp(l), 0.dp).size(dp((r - l).coerceAtLeast(0f)), dp(t)))
                TutorialTouchBlocker(step, Modifier.offset(dp(l), dp(b)).size(dp((r - l).coerceAtLeast(0f)), dp((h - b).coerceAtLeast(0f))))
            } else {
                TutorialTouchBlocker(step, Modifier.fillMaxSize())
            }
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
                    Icon(XnotesIcons.magicWand, null, tint = accent, modifier = Modifier.size(20.dp))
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
                    if (step.usesPracticeDoc) {
                        Text(
                            stringResource(if (step.isCanvas) R.string.tutorial_practice_canvas_badge else R.string.tutorial_practice_badge),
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
