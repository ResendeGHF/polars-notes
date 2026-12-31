package com.xnotes.ui

import com.xnotes.ui.glass.glassHere
import com.xnotes.ui.glass.drawGlassBead
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.Rgba
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolbarItem
import com.xnotes.core.tools.ToolbarEntry
import com.xnotes.core.tools.ToolbarGeometry
import com.xnotes.core.tools.ToolbarLayout
import com.xnotes.platform.ImageDecoder
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Toolbar(
    editor: Editor,
    onToggleFullscreen: () -> Unit,
    onOpenBackstage: () -> Unit,
    onInsertImage: () -> Unit,
    onAddStickers: () -> Unit,
    onClosePane: (() -> Unit)? = null,
    onImportTemplate: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    onScanPages: () -> Unit = {},
    onImagePage: () -> Unit = {},
    onInsertHtmlPage: () -> Unit = {},
    onInsertHtmlShortcut: () -> Unit = {},
    onOpenBrowser: () -> Unit = {},
    onInsertModel3D: () -> Unit = {},
    onOpenMathStudio: () -> Unit = {},
    onOpenLeanStudio: () -> Unit = {},
    onInsertAudio: () -> Unit = {},
    onRecordAudio: () -> Unit = {},
    onInsertNoteLink: () -> Unit = {},
    onConfigureToolbars: () -> Unit = {},
    layout: ToolbarLayout = editor.toolbarLayout,
    geometry: ToolbarGeometry? = null,
    tabsVisible: Boolean = true,
    onToggleTabs: () -> Unit = {},
    onToggleChat: () -> Unit = { editor.toggleChat() },
    chatOpen: Boolean = editor.chatOpen,
    fullscreen: Boolean = editor.fullscreen,
) {
    // The five stroke tools use the designed vector drawables (res/drawable/ic_stroke_*),
    // tinted at the call site like every other icon; the rest use the built-in line set.
    val toolIcons: Map<Tool, ImageVector> = mapOf(
        Tool.PEN to ImageVector.vectorResource(R.drawable.ic_stroke_regular),
        Tool.DASHED to ImageVector.vectorResource(R.drawable.ic_stroke_dashed),
        Tool.CALLIGRAPHY to ImageVector.vectorResource(R.drawable.ic_stroke_calligraphy),
        Tool.SPEED to ImageVector.vectorResource(R.drawable.ic_stroke_speed),
        Tool.TAPER to ImageVector.vectorResource(R.drawable.ic_stroke_taper),
        Tool.HIGHLIGHTER to ImageVector.vectorResource(R.drawable.ic_stroke_highlighter),
        Tool.ERASER to XnotesIcons.eraser,
        Tool.PAN to XnotesIcons.pan,
        Tool.SELECT to XnotesIcons.select,
        Tool.LASSO to XnotesIcons.lasso,
        Tool.SCREENSHOT to XnotesIcons.scissors,
        Tool.SHAPE to XnotesIcons.shape,
        Tool.TEXT to XnotesIcons.text,
        Tool.TEXT_BOX to XnotesIcons.textBox,
        Tool.TABLE to XnotesIcons.table,
        Tool.MARKUP to XnotesIcons.markup,
        Tool.TAPE to XnotesIcons.tape,
        Tool.INSERT_SPACE to XnotesIcons.insertSpace,
        Tool.OMIT to XnotesIcons.omit,
    )
    var configForTool by remember { mutableStateOf<Tool?>(null) }
    var switcherIndex by remember { mutableStateOf<Int?>(null) }
    var widthSwitcherIndex by remember { mutableStateOf<Int?>(null) }
    var renaming by remember { mutableStateOf(false) }
    // Tutorial settings stops open the real tool popup for the highlighted tool, then close it.
    val tutorialToolConfig = if (editor.tutorialOpen) when (editor.tutorialStep) {
        TutorialStep.NOTE_PEN_SETTINGS -> Tool.PEN
        TutorialStep.NOTE_HIGHLIGHTER_SETTINGS -> Tool.HIGHLIGHTER
        TutorialStep.NOTE_ERASER -> Tool.ERASER
        TutorialStep.NOTE_SHAPE -> Tool.SHAPE
        TutorialStep.NOTE_TABLE -> Tool.TABLE
        else -> null
    } else null
    var tutorialDrivenTool by remember { mutableStateOf<Tool?>(null) }
    LaunchedEffect(tutorialToolConfig) {
        if (tutorialToolConfig != null) {
            tutorialDrivenTool = tutorialToolConfig
            configForTool = tutorialToolConfig
        } else {
            val driven = tutorialDrivenTool
            if (driven != null) {
                if (configForTool == driven) configForTool = null
                tutorialDrivenTool = null
            }
        }
    }
    @Composable
    fun Item(entry: ToolbarEntry) = ToolbarItemView(
        editor = editor,
        entry = entry,
        toolIcons = toolIcons,
        configForTool = configForTool,
        setConfigForTool = { configForTool = it },
        switcherIndex = switcherIndex,
        setSwitcherIndex = { switcherIndex = it },
        widthSwitcherIndex = widthSwitcherIndex,
        setWidthSwitcherIndex = { widthSwitcherIndex = it },
        onRename = { renaming = true },
        onOpenBackstage = onOpenBackstage,
        onConfigureToolbars = onConfigureToolbars,
        onInsertImage = onInsertImage,
        onTakePhoto = onTakePhoto,
        onScanPages = onScanPages,
        onImagePage = onImagePage,
        onInsertHtmlPage = onInsertHtmlPage,
        onInsertHtmlShortcut = onInsertHtmlShortcut,
        onOpenBrowser = onOpenBrowser,
        onInsertModel3D = onInsertModel3D,
        onAddStickers = onAddStickers,
        onToggleFullscreen = onToggleFullscreen,
        onImportTemplate = onImportTemplate,
        fullscreen = fullscreen,
        onOpenMathStudio = onOpenMathStudio,
        onOpenLeanStudio = onOpenLeanStudio,
        onInsertAudio = onInsertAudio,
        onRecordAudio = onRecordAudio,
        onInsertNoteLink = onInsertNoteLink,
        tabsVisible = tabsVisible,
        onToggleTabs = onToggleTabs,
        onToggleChat = onToggleChat,
        activeChat = chatOpen,
    )
    if (editor.readerMode) {
        // The file reader's bar for a note: where you are and how you see it, and the way back to editing.
        ToolbarFrame(
            armed = null,
            layout = layout,
            geometry = geometry,
            trailing = {
                ToolbarIcon(Icons.Outlined.AutoStories, stringResource(R.string.reader_exit), active = true) { editor.exitReader() }
                onClosePane?.let { ClosePaneButton(it) }
            },
        ) {
            Item(ToolbarEntry(ToolbarItem.HOME))
            Item(ToolbarEntry(ToolbarItem.TITLE))
            Separator()
            Item(ToolbarEntry(ToolbarItem.SIDEBAR))
            Separator()
            Icon(XnotesIcons.lock, null, tint = LocalPalette.current.textDim.toComposeColor(), modifier = Modifier.padding(4.dp).size(16.dp))
            if (!LocalBar.current.vertical) Label(stringResource(R.string.reader_read_only))
            Separator()
            Item(ToolbarEntry(ToolbarItem.PAGE_NAV))
            Item(ToolbarEntry(ToolbarItem.SEARCH))
            Separator()
            Item(ToolbarEntry(ToolbarItem.ZOOM))
            Item(ToolbarEntry(ToolbarItem.FIT))
            Separator()
            Item(ToolbarEntry(ToolbarItem.SETTINGS))
            Item(ToolbarEntry(ToolbarItem.FULLSCREEN))
        }
    } else {
        // Pinned outside the scrolling strip so closing a split pane is always one tap away.
        ToolbarFrame(armed = editor.tool, layout = layout, geometry = geometry, trailing = onClosePane?.let { { ClosePaneButton(it) } }) {
            // The bar is driven by the user-customisable layout; separators sit between non-empty
            // sections, and each item dispatches to its renderer (see ToolbarItemView).
            ToolbarSections(layout) { _, section ->
                ToolbarSectionGrid(section) { entry -> Item(entry) }
            }
        }
    }

    if (renaming) {
        RenameDialog(
            initial = editor.title,
            onConfirm = { name -> editor.renameCurrentDocument(name) },
            onDismiss = { renaming = false },
        )
    }
}

/** Renders one toolbar item by id, reusing the same controls/popups the bar has always used. */
@Composable
private fun ToolbarItemView(
    editor: Editor,
    entry: com.xnotes.core.tools.ToolbarEntry,
    toolIcons: Map<Tool, ImageVector>,
    configForTool: Tool?,
    setConfigForTool: (Tool?) -> Unit,
    switcherIndex: Int?,
    setSwitcherIndex: (Int?) -> Unit,
    widthSwitcherIndex: Int?,
    setWidthSwitcherIndex: (Int?) -> Unit,
    onRename: () -> Unit,
    onOpenBackstage: () -> Unit,
    onConfigureToolbars: () -> Unit,
    onInsertImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onScanPages: () -> Unit,
    onImagePage: () -> Unit,
    onInsertHtmlPage: () -> Unit,
    onInsertHtmlShortcut: () -> Unit = {},
    onOpenBrowser: () -> Unit = {},
    onInsertModel3D: () -> Unit,
    onAddStickers: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onImportTemplate: () -> Unit,
    fullscreen: Boolean,
    onOpenMathStudio: () -> Unit,
    onOpenLeanStudio: () -> Unit = {},
    onInsertAudio: () -> Unit,
    onRecordAudio: () -> Unit,
    onInsertNoteLink: () -> Unit = {},
    tabsVisible: Boolean = true,
    onToggleTabs: () -> Unit = {},
    onToggleChat: () -> Unit = {},
    activeChat: Boolean = false,
) {
    TutorialToolbarItem(editor, toolbarAnchorFor(entry.item)) {
    when (val item = entry.item) {
        // Canvas-only items; a stored paged layout can never hold one, so nothing is drawn.
        // In a shared split toolbar a format-exclusive item renders disabled instead of vanishing.
        ToolbarItem.WAYPOINTS, ToolbarItem.MINIMAP -> UnavailableSharedToolbarItem(item)
        ToolbarItem.SPACER -> ToolbarSpacer(entry)

        ToolbarItem.UNIFIED_PEN -> UnifiedPenLauncher(
            host = editor, armedTool = editor.tool, ink = editor.controller.inkColor.toComposeColor(),
            onChooseTool = { editor.selectTool(it) }, onSelectColor = { editor.pickColor(it) },
        )
        ToolbarItem.MATH -> ToolbarIcon(
            icon = Icons.Outlined.Functions,
            contentDescription = stringResource(R.string.math_toolbar),
            onClick = onOpenMathStudio,
        )
        ToolbarItem.LEAN -> ToolbarIcon(
            icon = XnotesIcons.lambda,
            contentDescription = stringResource(R.string.lean_toolbar),
            onClick = onOpenLeanStudio,
        )

        ToolbarItem.HOME -> ToolbarIcon(XnotesIcons.prev, stringResource(R.string.toolbar_home)) { onOpenBackstage() }
        // A name has no room down a side rail.
        ToolbarItem.TITLE -> if (!LocalBar.current.vertical) Tooltip(stringResource(R.string.rename_note)) {
            Label(
                if (editor.state.document.displayName == null && editor.state.document.path == null) stringResource(R.string.untitled) else editor.title,
                modifier = Modifier
                    .widthIn(max = 160.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .clickable { onRename() },
            )
        }
        ToolbarItem.READER ->
            ToolbarIcon(Icons.Outlined.AutoStories, stringResource(R.string.tool_reader)) { editor.enterReader() }
        ToolbarItem.SIDEBAR ->
            ToolbarIcon(XnotesIcons.sidebar, stringResource(R.string.side_panel), active = editor.sidebarVisible, shortcut = Keys.SIDEBAR) { editor.toggleSidebar() }
        ToolbarItem.TABS ->
            ToolbarIcon(Icons.Outlined.Tab, stringResource(R.string.toolbar_tabs), active = tabsVisible) { onToggleTabs() }
        ToolbarItem.CHAT ->
            ToolbarIcon(XnotesIcons.chat, stringResource(R.string.toolbar_chat), active = activeChat) { onToggleChat() }

        ToolbarItem.SELECT -> {
            val shown = shownOf(Tool.SELECTIONS, editor.tool, editor.lastSelection)
            ToolButton(editor, shown, toolIcons[shown], configForTool, setConfigForTool)
        }
        ToolbarItem.PEN, ToolbarItem.DASHED, ToolbarItem.CALLIGRAPHY, ToolbarItem.SPEED,
        ToolbarItem.TAPER, ToolbarItem.HIGHLIGHTER, ToolbarItem.ERASER, ToolbarItem.PAN,
        ToolbarItem.SCREENSHOT, ToolbarItem.SHAPE,
        ToolbarItem.TEXT, ToolbarItem.TEXT_BOX, ToolbarItem.TABLE, ToolbarItem.TAPE, ToolbarItem.INSERT_SPACE,
        ToolbarItem.OMIT -> {
            val tool = Tool.fromId(item.id)
            if (tool != null) ToolButton(editor, tool, toolIcons[tool], configForTool, setConfigForTool)
        }

        // Marks a PDF's text, so a note without a PDF has no use for it.
        ToolbarItem.MARKUP ->
            if (editor.hasPdf) ToolButton(editor, Tool.MARKUP, toolIcons[Tool.MARKUP], configForTool, setConfigForTool)

        ToolbarItem.WAND ->
            ToolbarIcon(XnotesIcons.magicWand, stringResource(R.string.tool_wand), active = editor.wandEnabled) { editor.toggleWand() }
        ToolbarItem.RULER ->
            ToolbarIcon(XnotesIcons.ruler, stringResource(R.string.tool_ruler), active = editor.rulerVisible) { editor.toggleRuler() }

        ToolbarItem.IMAGE -> NoteInsertMenu(editor, onInsertImage, onTakePhoto, onScanPages, onImagePage, onInsertHtmlPage, onInsertModel3D, onAddStickers, onInsertAudio, onRecordAudio, onInsertNoteLink, onInsertHtmlShortcut, onOpenBrowser)

        ToolbarItem.UNDO -> ToolbarIcon(XnotesIcons.undo, stringResource(R.string.undo), enabled = editor.canUndo, shortcut = Keys.UNDO) { editor.undo() }
        ToolbarItem.REDO -> ToolbarIcon(XnotesIcons.redo, stringResource(R.string.redo), enabled = editor.canRedo, shortcut = Keys.REDO) { editor.redo() }
        ToolbarItem.PAGE_NAV -> {
            ToolbarIcon(XnotesIcons.prev, stringResource(R.string.previous_page), shortcut = Keys.PREV_PAGE) { editor.prevPage() }
            var jumpOpen by remember { mutableStateOf(false) }
            Box {
                Tooltip(stringResource(R.string.title_go_to_page)) {
                    PageCounter(
                        editor.pageIndex + 1,
                        editor.pageCount,
                        Modifier
                            .clip(MaterialTheme.shapes.extraSmall)
                            .clickable { jumpOpen = true },
                    )
                }
                if (jumpOpen) PageJumpPopup(editor) { jumpOpen = false }
            }
            ToolbarIcon(XnotesIcons.next, stringResource(R.string.next_page), shortcut = Keys.NEXT_PAGE) { editor.nextPage() }
        }
        ToolbarItem.SEARCH -> {
            val open = editor.sidebarVisible && editor.sidePanelTab == SidePanelTab.SEARCH
            ToolbarIcon(XnotesIcons.search, stringResource(R.string.search), active = open) {
                if (open) editor.sidebarVisible = false else editor.openSearch()
            }
        }
        ToolbarItem.STYLES -> StylesButton(editor, onImportTemplate)
        ToolbarItem.LAYERS -> {
            val open = editor.sidebarVisible && editor.sidePanelTab == SidePanelTab.LAYERS
            val stack = editor.state.document.layers
            val activeName = stack.byId(stack.active)?.let { layerName(it) } ?: stringResource(R.string.toolbar_layers)
            val title = if (stack.layers.size > 1) "${stringResource(R.string.toolbar_layers)} · $activeName" else stringResource(R.string.toolbar_layers)
            val above = stack.active != stack.layers[0].id
            ToolbarIcon(XnotesIcons.layers, title, active = open || above) {
                if (open) {
                    editor.sidebarVisible = false
                } else {
                    editor.sidePanelTab = SidePanelTab.LAYERS
                    editor.sidebarVisible = true
                }
            }
        }
        ToolbarItem.MARGINS -> MarginsButton(editor)
        ToolbarItem.VIEW -> ViewButton(editor, onConfigureToolbars)
        ToolbarItem.SETTINGS -> NoteSettingsButton(editor, fullscreen, onToggleFullscreen, onImportTemplate, tabsVisible, onToggleTabs)

        ToolbarItem.ZOOM -> {
            ToolbarIcon(XnotesIcons.zoomOut, stringResource(R.string.zoom_out), enabled = !editor.zoomLocked, shortcut = Keys.ZOOM_OUT) { editor.zoomOut() }
            var zoomMenuOpen by remember { mutableStateOf(false) }
            Box {
                Tooltip(stringResource(R.string.title_zoom)) {
                    Label(
                        "${editor.zoomPercent}%",
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.extraSmall)
                            .clickable { zoomMenuOpen = true },
                    )
                }
                if (zoomMenuOpen) ZoomMenuPopup(editor) { zoomMenuOpen = false }
            }
            ToolbarIcon(XnotesIcons.zoomIn, stringResource(R.string.zoom_in), enabled = !editor.zoomLocked, shortcut = Keys.ZOOM_IN) { editor.zoomIn() }
        }
        ToolbarItem.FIT -> FitMenu(editor)
        ToolbarItem.ZOOM_LOCK -> ToolbarIcon(
            if (editor.zoomLocked) XnotesIcons.lock else XnotesIcons.unlock,
            stringResource(if (editor.zoomLocked) R.string.unlock_zoom else R.string.lock_zoom),
            active = editor.zoomLocked,
        ) { editor.toggleZoomLock() }

        ToolbarItem.FULLSCREEN -> ToolbarIcon(XnotesIcons.fullscreen, stringResource(R.string.toolbar_fullscreen), shortcut = Keys.FULLSCREEN) { onToggleFullscreen() }

        ToolbarItem.PENCILCASE -> PencilcaseButton(editor)

        ToolbarItem.COLORS -> entry.colorIndices(editor.toolbarColorCount).forEach { i ->
            val color = editor.toolbarColors[i]
            Box {
                Swatch(
                    color = editor.swatchDisplayColor(color).toComposeColor(),
                    active = i == editor.activeColorIndex,
                    drag = editor,
                    ink = color,
                    onClick = { if (i == editor.activeColorIndex) setSwitcherIndex(i) else editor.pickColor(i) },
                )
                if (switcherIndex == i) ColorSwitcherPopup(editor, i) { setSwitcherIndex(null) }
            }
        }

        ToolbarItem.WIDTH -> {
            editor.toolbarWidths.forEachIndexed { i, w ->
                Box {
                    ThicknessSwatch(
                        width = w,
                        active = i == editor.activeWidthIndex,
                        drag = editor,
                        onClick = { if (i == editor.activeWidthIndex) setWidthSwitcherIndex(i) else editor.pickWidth(i) },
                    )
                    if (widthSwitcherIndex == i) WidthSwitcherPopup(editor, i) { setWidthSwitcherIndex(null) }
                }
            }
            // The follow toggle: tap to share the armed preset, long-press to choose which tools follow.
            FollowThicknessButton(
                follow = editor.followThickness,
                tools = editor.followThicknessTools,
                onToggle = { editor.updateFollowThickness(!editor.followThickness) },
                onChangeTools = { editor.updateFollowThicknessTools(it) },
            )
        }
    }
    }
}

/** A stroke/edit tool button: arms the tool, and re-clicking an armed config tool opens its popup. */
@Composable
private fun ToolButton(
    editor: Editor,
    tool: Tool,
    icon: ImageVector?,
    configForTool: Tool?,
    setConfigForTool: (Tool?) -> Unit,
) {
    if (icon == null) return
    val armed = editor.tool == tool
    val configurable = tool.isStroke || tool == Tool.SHAPE || tool == Tool.ERASER || tool == Tool.SELECT || tool == Tool.LASSO || tool == Tool.TEXT || tool == Tool.TEXT_BOX || tool == Tool.TABLE || tool == Tool.MARKUP || tool == Tool.TAPE || tool == Tool.INSERT_SPACE || tool == Tool.OMIT || tool == Tool.PAN
    Box {
        ToolbarIcon(
            icon,
            stringResource(tool.labelRes),
            active = armed,
            hint = if (armed && configurable) stringResource(R.string.tip_tap_for_settings) else null,
            shortcut = PAGED_TOOL_KEYS[tool],
        ) {
            if (armed && configurable) {
                setConfigForTool(tool)
            } else {
                editor.selectTool(tool)
                setConfigForTool(null)
            }
        }
        if (configForTool == tool) {
            when {
                tool == Tool.SHAPE -> ShapeConfigPopup(editor) { setConfigForTool(null) }
                tool == Tool.TABLE -> TableConfigPopup(editor) { setConfigForTool(null) }
                tool == Tool.ERASER -> EraserConfigPopup(editor) { setConfigForTool(null) }
                tool == Tool.SELECT || tool == Tool.LASSO -> SelectConfigPopup(editor, tool, onPick = { next ->
                    editor.selectTool(next)
                    setConfigForTool(next)
                }) { setConfigForTool(null) }
                tool == Tool.TEXT -> TextToolConfigPopup(editor) { setConfigForTool(null) }
                tool == Tool.TEXT_BOX -> TextBoxConfigPopup(editor) { setConfigForTool(null) }
                tool == Tool.MARKUP -> MarkupToolPopup(editor) { setConfigForTool(null) }
                tool == Tool.TAPE -> TapeConfigPopup(editor) { setConfigForTool(null) }
                tool == Tool.INSERT_SPACE -> InsertSpaceConfigPopup(editor, rooms = editor) { setConfigForTool(null) }
                tool == Tool.OMIT -> OmitConfigPopup(editor, rooms = editor) { setConfigForTool(null) }
                tool == Tool.PAN -> PanConfigPopup(editor) { setConfigForTool(null) }
                else -> ToolConfigPopup(editor, tool) { setConfigForTool(null) }
            }
        }
    }
}

/** The single keys that arm a tool in a note (see [Editor.handleKeyDown]). */
private val PAGED_TOOL_KEYS = mapOf(
    Tool.PEN to "P",
    Tool.CALLIGRAPHY to "C",
    Tool.HIGHLIGHTER to "H",
    Tool.ERASER to "E",
    Tool.SELECT to "V",
    Tool.LASSO to "L",
    Tool.SHAPE to "S",
    Tool.TEXT to "T",
)

/** Which member of [family] a merged toolbar button shows: the armed one, else [last], the one last armed there. */
internal fun shownOf(family: List<Tool>, armed: Tool, last: Tool): Tool = if (armed in family) armed else last

/** Renames the open note: a small prefilled text field; the ".pnote" suffix is implicit. */
@Composable
internal fun RenameDialog(initial: String, onConfirm: (String) -> Boolean, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    val renameFailed = stringResource(R.string.err_rename_note)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename_note)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    error = null
                },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (onConfirm(text)) onDismiss() else error = renameFailed },
                enabled = text.isNotBlank(),
            ) { Text(stringResource(R.string.rename)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Opens the page-styles popup (paper colour + ruling) for the document and the current page. */
@Composable
private fun StylesButton(editor: Editor, onImportTemplate: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    PrewarmTemplateThumbs(editor, open)
    Box {
        ToolbarIcon(XnotesIcons.sliders, stringResource(R.string.toolbar_styles)) { open = true }
        if (open) StylesPopup(editor, onImportTemplate) { open = false }
    }
}

/** Opens the page-margins popup (extra paper on any edge, for the document or the current page). */
@Composable
private fun MarginsButton(editor: Editor) {
    var open by remember { mutableStateOf(false) }
    Box {
        ToolbarIcon(XnotesIcons.margins, stringResource(R.string.toolbar_margins)) { open = true }
        if (open) MarginsPopup(editor) { open = false }
    }
}

/** Opens the view menu (viewing mode, scroll direction, free movement, PDF filters, rotation, scrollbar). */
@Composable
private fun ViewButton(editor: Editor, onConfigureToolbars: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ToolbarIcon(XnotesIcons.view, stringResource(R.string.toolbar_view)) { open = true }
        if (open) ViewMenuPopup(editor, onConfigureToolbars) { open = false }
    }
}

private const val SELECT_FADE_MS = 150

/**
 * The armed-tool circle of one bar, drawn once behind the row so it can glide from the old tool to
 * the new one. Tool buttons report their centres here and the row paints the circle.
 */
internal data class ToolGlideTarget(val center: Offset, val radiusPx: Float)

internal class ToolGlide {
    val centers = mutableStateMapOf<Any, ToolGlideTarget>()
    var row: LayoutCoordinates? = null
}

internal val LocalToolGlide = staticCompositionLocalOf<ToolGlide?> { null }

/** One hop of the glide along the bar: where it set out from and is headed, and how far it may stretch. */
internal class GlideTrip {
    var from = 0f
    var to = 0f
    var fromAcross = 0f
    var toAcross = 0f
    var fromRadius = 0f
    var toRadius = 0f
    var stretch = 0f
    /** Stretch left over from a hop cut short, let go of over the new one. */
    var carry = 0f

    /** Where the circle's centre is at [t] of the way: eased in and out along a half cosine. */
    private fun ease(t: Float) = (1 - cos(PI * t).toFloat()) / 2
    fun x(t: Float) = from + (to - from) * ease(t)
    fun across(t: Float) = fromAcross + (toAcross - fromAcross) * ease(t)
    fun radius(t: Float) = fromRadius + (toRadius - fromRadius) * ease(t)

    /** How drawn out it is at [t]: in step with its speed, so it swells and settles smoothly. */
    fun drawnOut(t: Float) = stretch * sin(PI * t).toFloat() + carry * (1 + cos(PI * t).toFloat()) / 2
}

/**
 * Paints [glide]'s circle under the button keyed [armed]. On a change it eases across to the new
 * tool, drawn out in proportion to its speed: the stretch builds slowly, peaks midway and gathers
 * back into a circle as it lands.
 */
@Composable
internal fun Modifier.toolGlide(glide: ToolGlide, armed: Any?): Modifier {
    val target = glide.centers[armed]
    val density = LocalDensity.current
    val bar = LocalBar.current
    val trip = remember { GlideTrip() }
    val progress = remember { Animatable(1f) }
    val shown = remember { Animatable(0f) }
    LaunchedEffect(target) {
        if (target == null) {
            shown.animateTo(0f, tween(SELECT_FADE_MS))
            return@LaunchedEffect
        }
        val t = progress.value
        val along = if (bar.vertical) target.center.y else target.center.x
        val across = if (bar.vertical) target.center.x else target.center.y
        trip.carry = if (shown.value == 0f) 0f else trip.drawnOut(t)
        trip.from = if (shown.value == 0f) along else trip.x(t)
        trip.to = along
        trip.fromAcross = if (shown.value == 0f) across else trip.across(t)
        trip.toAcross = across
        trip.fromRadius = if (shown.value == 0f) target.radiusPx else trip.radius(t)
        trip.toRadius = target.radiusPx
        val hopDp = kotlin.math.hypot(trip.to - trip.from, trip.toAcross - trip.fromAcross) / density.density
        // Longer hops stretch further, levelling off towards the cap rather than hitting it.
        trip.stretch = with(density) { GLIDE_MAX_STRETCH.toPx() } * (1 - exp(-hopDp / GLIDE_REACH_DP))
        launch { shown.animateTo(1f, tween(SELECT_FADE_MS)) }
        progress.snapTo(0f)
        progress.animateTo(1f, tween((GLIDE_BASE_MS + hopDp * GLIDE_MS_PER_DP).toInt().coerceAtMost(GLIDE_MAX_MS), easing = LinearEasing))
    }
    val fill = LocalPalette.current.selectionBackground.toComposeColor()
    val bead = glassHere()
    val dark = LocalPalette.current.isDark
    return onPlaced { glide.row = it }.drawBehind {
        if (shown.value == 0f) return@drawBehind
        val t = progress.value
        val x = trip.x(t)
        val cross = trip.across(t)
        val r = trip.radius(t)
        val s = trip.drawnOut(t)
        // The leading side takes most of the stretch, so the tail seems to trail behind.
        val ahead = if (trip.to >= trip.from) GLIDE_LEAD else 1 - GLIDE_LEAD
        val start = x - r - s * (1 - ahead)
        val topLeft = if (bar.vertical) Offset(cross - r, start) else Offset(start, cross - r)
        val size = if (bar.vertical) Size(2 * r, 2 * r + s) else Size(2 * r + s, 2 * r)
        val color = fill.copy(alpha = fill.alpha * shown.value)
        if (bead) drawGlassBead(topLeft, size, color, dark)
        else drawRoundRect(color, topLeft, size, CornerRadius(r))
    }
}

/** A mark gliding along one axis, read while drawing: how faded in, where its centre is and how drawn out. */
internal class Glide internal constructor(
    private val trip: GlideTrip,
    private val progress: Animatable<Float, *>,
    private val shown: Animatable<Float, *>,
) {
    val visible: Float get() = shown.value
    val center: Float get() = trip.x(progress.value)
    val stretch: Float get() = trip.drawnOut(progress.value)

    /** Where the mark starts along the axis, [length] long before stretching; the leading side takes most of the stretch, so the tail trails. */
    fun start(length: Float): Float {
        val ahead = if (trip.to >= trip.from) GLIDE_LEAD else 1 - GLIDE_LEAD
        return center - length / 2 - stretch * (1 - ahead)
    }
}

/**
 * Glides to [along] (px) whenever it changes, drawn out in proportion to its speed: the stretch
 * builds slowly, peaks midway and gathers back as it lands. Null fades the mark out.
 */
@Composable
internal fun rememberGlide(along: Float?): Glide {
    val density = LocalDensity.current
    val trip = remember { GlideTrip() }
    val progress = remember { Animatable(1f) }
    val shown = remember { Animatable(0f) }
    LaunchedEffect(along) {
        if (along == null) {
            shown.animateTo(0f, tween(SELECT_FADE_MS))
            return@LaunchedEffect
        }
        val t = progress.value
        trip.carry = if (shown.value == 0f) 0f else trip.drawnOut(t)
        trip.from = if (shown.value == 0f) along else trip.x(t)
        trip.to = along
        val hopDp = abs(trip.to - trip.from) / density.density
        // Longer hops stretch further, levelling off towards the cap rather than hitting it.
        trip.stretch = with(density) { GLIDE_MAX_STRETCH.toPx() } * (1 - exp(-hopDp / GLIDE_REACH_DP))
        launch { shown.animateTo(1f, tween(SELECT_FADE_MS)) }
        progress.snapTo(0f)
        progress.animateTo(1f, tween((GLIDE_BASE_MS + hopDp * GLIDE_MS_PER_DP).toInt().coerceAtMost(GLIDE_MAX_MS), easing = LinearEasing))
    }
    return remember { Glide(trip, progress, shown) }
}

/** How long a gliding mark's icon takes to turn, so it changes with the mark's arrival rather than ahead of it. */
internal const val GLIDE_TINT_MS = 2 * SELECT_FADE_MS

private val GLIDE_MAX_STRETCH = 48.dp
private const val GLIDE_REACH_DP = 120f
private const val GLIDE_LEAD = 0.65f
private const val GLIDE_MS_PER_DP = 0.6f
private const val GLIDE_BASE_MS = 80f
private const val GLIDE_MAX_MS = 300

/**
 * A toolbar button, named by a tooltip when the pen hovers it. While [active] it sits in a circle,
 * which comes and goes at once.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ToolbarIcon(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean = false,
    enabled: Boolean = true,
    glideKey: Any? = null,
    hint: String? = null,
    shortcut: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val bar = LocalBar.current
    val glide = if (glideKey != null) LocalToolGlide.current else null
    val tint by animateColorAsState(
        when {
            !enabled -> palette.disabled.toComposeColor()
            active -> palette.selectionForeground.toComposeColor()
            else -> palette.textDim.toComposeColor()
        },
        // A gliding circle takes a moment to arrive, so the icon turns with it rather than ahead of it.
        tween(if (glide != null) 2 * SELECT_FADE_MS else SELECT_FADE_MS), label = "toolTint",
    )
    val fill by animateFloatAsState(if (active && glide == null) 1f else 0f, tween(SELECT_FADE_MS), label = "toolFill")
    if (glide != null) DisposableEffect(glide, glideKey) { onDispose { glide.centers.remove(glideKey) } }
    val circle = palette.selectionBackground.toComposeColor()
    // As glass a button's own mark is the same bead the gliding one is.
    val bead = glassHere()
    // No ripple: the circle is the feedback, and a white flash over it reads as a glitch.
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.86f else 1f, tween(70), label = "toolPress")
    Tooltip(contentDescription, hint = hint, shortcut = shortcut) {
        Box(
            Modifier.size(bar.button).combinedClickable(interaction, indication = null, enabled = enabled, role = Role.Button, onLongClick = onLongClick, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(bar.circle)
                    .then(
                        if (glide == null || glideKey == null) Modifier
                        else Modifier.onGloballyPositioned { c ->
                            glide.row?.let {
                                glide.centers[glideKey] = ToolGlideTarget(
                                    center = it.localPositionOf(c, Offset(c.size.width / 2f, c.size.height / 2f)),
                                    radiusPx = c.size.width / 2f,
                                )
                            }
                        },
                    )
                    .drawBehind {
                        if (fill > 0f) {
                            val c = circle.copy(alpha = circle.alpha * fill)
                            if (bead) drawGlassBead(Offset.Zero, size, c, palette.isDark) else drawCircle(c)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(bar.icon).graphicsLayer { scaleX = press; scaleY = press })
            }
        }
    }
}

/** What a pane's ✕ says it does: with tabs it takes the pane's tab out of the split, without it closes the pane. */
internal val LocalClosePaneLabel = androidx.compose.runtime.staticCompositionLocalOf { R.string.close_pane }

/** Closes this pane of a split, or takes its tab out of it, leaving the other to fill the window. Shown on both toolbars. */
@Composable
internal fun ClosePaneButton(onClose: () -> Unit) {
    Rule()
    ToolbarIcon(XnotesIcons.close, stringResource(LocalClosePaneLabel.current), onClick = onClose)
}

/** A toolbar ink swatch; given a [drag] host and its [ink], it can also be pulled off the bar onto the page to fill. */
@Composable
internal fun Swatch(
    color: androidx.compose.ui.graphics.Color,
    active: Boolean,
    drag: ColorDropHost? = null,
    ink: Rgba? = null,
    onClick: () -> Unit,
) {
    val bar = LocalBar.current
    val palette = LocalPalette.current
    val panel = palette.panel.toComposeColor().luminance()
    val lum = color.luminance()
    // A swatch close to the bar's own colour (black on OLED, white on light) gets a hairline so it still shows.
    val blends = (maxOf(lum, panel) + 0.05f) / (minOf(lum, panel) + 0.05f) < 1.6f
    Box(
        modifier = Modifier
            .then(if (bar.vertical) Modifier.padding(vertical = 3.dp) else Modifier.padding(horizontal = 3.dp))
            .size(bar.swatch)
            .then(if (drag != null && ink != null) Modifier.colorDragSource(drag, ink, bar.vertical) else Modifier)
            // The selection ring is white on a dark theme and black on a light one, so it shows whatever the swatch.
            .then(if (active) Modifier.border(2.dp, if (palette.isDark) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color.Black, CircleShape) else Modifier)
            .padding(4.dp)
            .then(if (blends) Modifier.border(1.dp, palette.textDim.toComposeColor(), CircleShape) else Modifier)
            .clip(CircleShape)
            .background(color)
            .clickable(onClick = onClick),
    )
}

/** A toolbar thickness preset: a pill whose height is the preset's width, ringed when armed. */
@Composable
internal fun ThicknessSwatch(width: Double, active: Boolean, drag: ColorDropHost, onClick: () -> Unit) {
    val bar = LocalBar.current
    val palette = LocalPalette.current
    val box = bar.swatch
    val t = ((width - 1.0) / 19.0).coerceIn(0.0, 1.0).toFloat()
    val lineH = 2.dp + box * (0.6f * t)
    Box(
        modifier = Modifier
            .then(if (bar.vertical) Modifier.padding(vertical = 3.dp) else Modifier.padding(horizontal = 3.dp))
            .size(box)
            .then(if (active) Modifier.border(2.dp, if (palette.isDark) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color.Black, CircleShape) else Modifier)
            .padding(4.dp)
            .clip(CircleShape)
            .widthDragSource(drag, width, bar.vertical)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .width(box * 0.6f)
                .height(lineH)
                .clip(CircleShape)
                .background(palette.text.toComposeColor()),
        )
    }
}

@Composable
internal fun Label(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = LocalPalette.current.textDim.toComposeColor(),
        fontSize = LocalBar.current.label,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(horizontal = 4.dp),
    )
}

@Composable
internal fun Separator() {
    Box(Modifier.padding(if (LocalBar.current.vertical) PaddingValues(vertical = 4.dp) else PaddingValues(horizontal = 4.dp))) { Rule() }
}

/** A hairline across the bar. */
@Composable
private fun Rule() {
    val bar = LocalBar.current
    Box(
        Modifier
            .then(if (bar.vertical) Modifier.height(1.dp).width(bar.rule) else Modifier.width(1.dp).height(bar.rule))
            .background(LocalPalette.current.border.toComposeColor()),
    )
}

/** "3 / 12" along the bar; down a side rail, where that is too wide, the two numbers stack. */
@Composable
internal fun PageCounter(current: Int, count: Int, modifier: Modifier) {
    if (!LocalBar.current.vertical) {
        Label("$current / $count", modifier)
        return
    }
    Column(modifier.padding(vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Label("$current")
        Rule()
        Label("$count")
    }
}

@Composable
private fun NoteInsertMenu(
    editor: Editor,
    onInsertImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onScanPages: () -> Unit,
    onImagePage: () -> Unit,
    onInsertHtmlPage: () -> Unit,
    onInsertModel3D: () -> Unit,
    onAddStickers: () -> Unit,
    onInsertAudio: () -> Unit,
    onRecordAudio: () -> Unit,
    onInsertNoteLink: () -> Unit = {},
    onInsertHtmlShortcut: () -> Unit = {},
    onOpenBrowser: () -> Unit = {},
) {
    var handwriteOpen by remember { mutableStateOf(false) }
    var paintPickerOpen by remember { mutableStateOf(false) }
    InsertButton(
        owner = editor,
        imageRows = listOf(
            InsertRow(XnotesIcons.image, stringResource(R.string.insert_image_ellipsis)) { onInsertImage() },
            InsertRow(XnotesIcons.camera, stringResource(R.string.take_photo)) { onTakePhoto() },
            InsertRow(XnotesIcons.traceScan, stringResource(R.string.scan_pages)) { onScanPages() },
            InsertRow(XnotesIcons.paste, stringResource(R.string.paste_image)) { editor.pasteImage() },
            InsertRow(XnotesIcons.page, stringResource(R.string.image_as_page)) { onImagePage() },
            InsertRow(XnotesIcons.globe, stringResource(R.string.html_insert_page)) { onInsertHtmlPage() },
            InsertRow(XnotesIcons.globe, stringResource(R.string.html_insert_shortcut)) { onInsertHtmlShortcut() },
            InsertRow(XnotesIcons.globe, stringResource(R.string.browser_open)) { onOpenBrowser() },
            InsertRow(XnotesIcons.cube, stringResource(R.string.model_insert)) { onInsertModel3D() },
            InsertRow(XnotesIcons.diagram, stringResource(R.string.mermaid_insert)) { editor.startMermaidInsert() },
            InsertRow(XnotesIcons.brush, stringResource(R.string.paint_insert_file)) { paintPickerOpen = true },
            InsertRow(XnotesIcons.note, stringResource(R.string.sticky_note)) { editor.insertStickyNote() },
            InsertRow(Icons.Outlined.Calculate, stringResource(R.string.math_instance_insert)) { editor.insertMathInstance() },
            InsertRow(XnotesIcons.fontFace, stringResource(R.string.handwrite_menu)) { handwriteOpen = true },
            InsertRow(XnotesIcons.sticker, stringResource(R.string.stickers), page = { close -> StickersPage(editor, onAddStickers, close) }),
        ),
        onAudioFromFile = onInsertAudio,
        onRecord = onRecordAudio,
        linkRows = listOf(InsertRow(XnotesIcons.link, stringResource(R.string.insert_note_link)) { onInsertNoteLink() }),
    ) {
        if (handwriteOpen) TextToStrokesDialog(editor.controller, onDismiss = { handwriteOpen = false }, onMessage = editor::showToast)
        if (paintPickerOpen) {
            PaintFilePickerDialog(
                editor = editor,
                onCreate = {
                    paintPickerOpen = false
                    editor.startNewPaintingForInsert()
                },
                onPick = { uri, _ ->
                    paintPickerOpen = false
                    editor.insertPaintingFromFile(uri)
                },
                onDismiss = { paintPickerOpen = false },
            )
        }
    }
}

private val STICKER_TILE = 80.dp
private val STICKER_GAP = 6.dp

/**
 * The sticker library, a page of the Insert menu: a grid of saved images that insert with one tap,
 * so a recurring image never needs the gallery round trip. Stickers live on disk (see
 * [Editor.stickers]); each tile decodes its own small preview off the main thread.
 */
@Composable
private fun StickersPage(editor: Editor, onAddStickers: () -> Unit, onClose: () -> Unit) {
    PanelCard(padding = PaddingValues(0.dp)) {
        InsertCardRow(XnotesIcons.plus, stringResource(R.string.add_stickers), onClick = onAddStickers)
    }
    if (editor.stickers.isEmpty()) {
        PanelCaption(stringResource(R.string.no_stickers), Modifier.padding(start = 10.dp))
        return
    }
    PanelCard(padding = PaddingValues(10.dp)) {
        // The height must be fixed: the menu measures its content by intrinsics, which a lazy grid
        // cannot answer (it crashes) - a fixed size short-circuits the query.
        val rows = ((editor.stickers.size + 2) / 3).coerceAtMost(3)
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            horizontalArrangement = Arrangement.spacedBy(STICKER_GAP),
            verticalArrangement = Arrangement.spacedBy(STICKER_GAP),
            modifier = Modifier.fillMaxWidth().height(STICKER_TILE * rows + STICKER_GAP * (rows - 1)),
        ) {
            items(editor.stickers, key = { it.name }) { file ->
                StickerTile(
                    file = file,
                    onInsert = { editor.insertSticker(file); onClose() },
                    onRemove = { editor.removeSticker(file) },
                )
            }
        }
    }
    Text(
        stringResource(R.string.stickers_hint),
        color = LocalPalette.current.textDim.toComposeColor(),
        fontSize = 12.sp,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 4.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StickerTile(file: java.io.File, onInsert: () -> Unit, onRemove: () -> Unit) {
    val palette = LocalPalette.current
    val thumbPx = with(LocalDensity.current) { STICKER_TILE.roundToPx() }
    val thumb by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) {
            ImageDecoder.decodeSampledFile(file.path, thumbPx, thumbPx)?.asImageBitmap()
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(STICKER_TILE)
            .clip(MaterialTheme.shapes.small)
            .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.small)
            .combinedClickable(onClick = onInsert, onLongClick = onRemove),
        contentAlignment = Alignment.Center,
    ) {
        thumb?.let {
            Image(
                bitmap = it,
                contentDescription = stringResource(R.string.sticker),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(3.dp),
            )
        }
    }
}

@Composable
private fun FitMenu(editor: Editor) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        ToolbarIcon(XnotesIcons.fit, stringResource(R.string.toolbar_fit)) { expanded = true }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.fit_page)) }, onClick = { editor.fitPage(); expanded = false })
            DropdownMenuItem(text = { Text(stringResource(R.string.fit_width)) }, onClick = { editor.fitWidth(); expanded = false })
            DropdownMenuItem(text = { Text(stringResource(R.string.fit_height)) }, onClick = { editor.fitHeight(); expanded = false })
        }
    }
}

