package com.xnotes.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.xnotes.R
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolbarItem
import com.xnotes.core.tools.ToolbarGeometry
import com.xnotes.core.tools.ToolbarLayout
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.toComposeColor

/** Which tool a toolbar item arms, for the items that are simply a tool button. */
private val CANVAS_TOOL_OF: Map<ToolbarItem, Tool> = mapOf(
    ToolbarItem.PEN to Tool.PEN,
    ToolbarItem.DASHED to Tool.DASHED,
    ToolbarItem.CALLIGRAPHY to Tool.CALLIGRAPHY,
    ToolbarItem.SPEED to Tool.SPEED,
    ToolbarItem.TAPER to Tool.TAPER,
    ToolbarItem.HIGHLIGHTER to Tool.HIGHLIGHTER,
    ToolbarItem.ERASER to Tool.ERASER,
    ToolbarItem.PAN to Tool.PAN,
    ToolbarItem.SELECT to Tool.SELECT,
    ToolbarItem.SHAPE to Tool.SHAPE,
    ToolbarItem.TEXT_BOX to Tool.TEXT_BOX,
    ToolbarItem.TAPE to Tool.TAPE,
    ToolbarItem.INSERT_SPACE to Tool.INSERT_SPACE,
)

/**
 * The infinite canvas's chrome. A separate bar from the paged [Toolbar] because most of that one
 * addresses pages, viewing modes, pagination and text, none of which exist here; but it is built
 * from the same pieces, so the two look like one app rather than two.
 *
 * It draws from its own [com.xnotes.core.tools.ToolbarLayout], arranged in Preferences exactly as
 * the paged bar is. Its own, not the paged one: page navigation means nothing here and a waypoint
 * means nothing there, so the two layouts hold different items and are stored apart.
 */
@Composable
fun InfiniteToolbar(
    editor: InfiniteEditor,
    owner: Editor,
    fullscreen: Boolean = owner.fullscreen,
    onToggleFullscreen: () -> Unit = {},
    onOpenBackstage: () -> Unit,
    onInsertImage: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    onScanPages: () -> Unit = {},
    onInsertHtml: () -> Unit = {},
    onOpenBrowser: () -> Unit = {},
    onClosePane: (() -> Unit)? = null,
    onOpenMathStudio: () -> Unit = {},
    onOpenLeanStudio: () -> Unit = {},
    onInsertNoteLink: () -> Unit = {},
    onInsertAudio: () -> Unit = {},
    onRecordAudio: () -> Unit = {},
    onConfigureToolbars: () -> Unit = {},
    layout: ToolbarLayout = editor.toolbarLayout,
    geometry: ToolbarGeometry? = null,
    tabsVisible: Boolean = true,
    onToggleTabs: () -> Unit = {},
    onToggleChat: () -> Unit = {},
    chatOpen: Boolean = false,
) {
    // The stroke tools use the same designed drawables the paged toolbar does, so a pen looks like
    // a pen on either canvas rather than like a generic glyph.
    val toolIcons: Map<Tool, ImageVector> = mapOf(
        Tool.PEN to ImageVector.vectorResource(R.drawable.ic_stroke_regular),
        Tool.DASHED to ImageVector.vectorResource(R.drawable.ic_stroke_dashed),
        Tool.CALLIGRAPHY to ImageVector.vectorResource(R.drawable.ic_stroke_calligraphy),
        Tool.SPEED to ImageVector.vectorResource(R.drawable.ic_stroke_speed),
        Tool.TAPER to ImageVector.vectorResource(R.drawable.ic_stroke_taper),
        Tool.HIGHLIGHTER to ImageVector.vectorResource(R.drawable.ic_stroke_highlighter),
        Tool.PAN to XnotesIcons.pan,
        Tool.ERASER to XnotesIcons.eraser,
        Tool.SHAPE to XnotesIcons.shape,
        Tool.TEXT_BOX to XnotesIcons.textBox,
        Tool.SELECT to XnotesIcons.select,
        Tool.LASSO to XnotesIcons.lasso,
        Tool.TAPE to XnotesIcons.tape,
        Tool.INSERT_SPACE to XnotesIcons.insertSpace,
    )
    var stylesOpen by remember { mutableStateOf(false) }
    var layersOpen by remember { mutableStateOf(false) }
    var eraserOpen by remember { mutableStateOf(false) }
    var shapeOpen by remember { mutableStateOf(false) }
    var waypointsOpen by remember { mutableStateOf(false) }
    var penOpen by remember { mutableStateOf<Tool?>(null) }
    var selectOpen by remember { mutableStateOf<Tool?>(null) }
    var tapeOpen by remember { mutableStateOf(false) }
    var insertOpen by remember { mutableStateOf(false) }
    var paintPickerOpen by remember { mutableStateOf(false) }
    var panOpen by remember { mutableStateOf(false) }
    var textBoxOpen by remember { mutableStateOf(false) }
    // Which swatch has the colour picker open, as on the paged bar: tapping the armed swatch again
    // opens it, so the five colours are both the ink and the way to change it.
    var switcherIndex by remember { mutableStateOf<Int?>(null) }
    var widthSwitcherIndex by remember { mutableStateOf<Int?>(null) }
    val tutorialPenConfig = if (owner.tutorialOpen && owner.tutorialStep == TutorialStep.CANVAS_PEN_SETTINGS) Tool.PEN else null
    var tutorialDrivenPen by remember { mutableStateOf<Tool?>(null) }
    LaunchedEffect(tutorialPenConfig) {
        if (tutorialPenConfig != null) {
            tutorialDrivenPen = tutorialPenConfig
            penOpen = tutorialPenConfig
        } else {
            val driven = tutorialDrivenPen
            if (driven != null) {
                if (penOpen == driven) penOpen = null
                tutorialDrivenPen = null
            }
        }
    }

    // Pinned outside the scrolling strip so closing a split pane is always one tap away.
    ToolbarFrame(armed = editor.tool, layout = layout, geometry = geometry, trailing = onClosePane?.let { { ClosePaneButton(it) } }) {
        ToolbarSections(layout) { _, section ->
            ToolbarSectionGrid(section) { entry ->
                TutorialToolbarItem(owner, toolbarAnchorFor(entry.item, canvas = true)) {
                when (val item = entry.item) {
                    ToolbarItem.UNIFIED_PEN -> UnifiedPenLauncher(
                        host = editor, armedTool = editor.tool, ink = editor.inkColor.toComposeColor(),
                        onChooseTool = { editor.armTool(it) }, onSelectColor = { editor.pickColor(it) },
                    )
                    ToolbarItem.SPACER -> ToolbarSpacer(entry)
                    ToolbarItem.TABS -> ToolbarIcon(Icons.Outlined.Tab, stringResource(R.string.toolbar_tabs), active = tabsVisible) { onToggleTabs() }
                    ToolbarItem.CHAT -> ToolbarIcon(XnotesIcons.chat, stringResource(R.string.toolbar_chat), active = chatOpen) { onToggleChat() }
                    ToolbarItem.HOME -> ToolbarIcon(XnotesIcons.prev, stringResource(R.string.toolbar_home)) { onOpenBackstage() }

                    // A name has no room down a side rail.
                    ToolbarItem.TITLE -> if (!LocalBar.current.vertical) Label(if (editor.document.displayName == null && editor.document.path == null) stringResource(R.string.untitled) else editor.title, Modifier.padding(end = 4.dp))

                    in CANVAS_TOOL_OF -> {
                        val tool = if (item == ToolbarItem.SELECT) shownOf(Tool.SELECTIONS, editor.tool, editor.lastSelection) else CANVAS_TOOL_OF.getValue(item)
                        val icon = toolIcons[tool]
                        if (icon != null) {
                            Box {
                                // Tapping the armed tool again opens its settings, as the paged bar does.
                                val armed = editor.tool == tool
                                val configurable = tool.isStroke || tool == Tool.ERASER || tool == Tool.SHAPE || tool in Tool.SELECTIONS || tool == Tool.TAPE || tool == Tool.INSERT_SPACE || tool == Tool.PAN || tool == Tool.TEXT_BOX
                                ToolbarIcon(
                                    icon,
                                    stringResource(tool.labelRes),
                                    active = armed,
                                    hint = if (armed && configurable) stringResource(R.string.tip_tap_for_settings) else null,
                                ) {
                                    when {
                                        tool == Tool.ERASER && editor.tool == tool -> eraserOpen = true
                                        tool == Tool.SHAPE && editor.tool == tool -> shapeOpen = true
                                        (tool == Tool.SELECT || tool == Tool.LASSO) && editor.tool == tool -> selectOpen = tool
                                        tool == Tool.PAN && editor.tool == tool -> panOpen = true
                                        tool == Tool.TAPE && editor.tool == tool -> tapeOpen = true
                                        tool == Tool.INSERT_SPACE && editor.tool == tool -> insertOpen = true
                                        tool == Tool.TEXT_BOX && editor.tool == tool -> textBoxOpen = true
                                        tool.isStroke && editor.tool == tool -> penOpen = tool
                                        else -> editor.armTool(tool)
                                    }
                                }
                                // The very popups the paged toolbar opens, not lookalikes: same
                                // controls, same wording, same ranges, and they cannot drift apart.
                                if (tool == Tool.ERASER && eraserOpen) EraserConfigPopup(editor) { eraserOpen = false }
                                if (tool == Tool.PAN && panOpen) PanConfigPopup(editor) { panOpen = false }
                                if (tool == Tool.SHAPE && shapeOpen) ShapeConfigPopup(editor) { shapeOpen = false }
                                if (selectOpen == tool) SelectConfigPopup(editor, tool, onPick = { next ->
                                    editor.armTool(next)
                                    selectOpen = next
                                }) { selectOpen = null }
                                if (tool == Tool.TAPE && tapeOpen) TapeConfigPopup(editor) { tapeOpen = false }
                                if (tool == Tool.INSERT_SPACE && insertOpen) InsertSpaceConfigPopup(editor, rooms = null) { insertOpen = false }
                                if (tool == Tool.TEXT_BOX && textBoxOpen) TextBoxConfigPopup(owner) { textBoxOpen = false }
                                if (penOpen == tool) ToolConfigPopup(editor, tool) { penOpen = null }
                            }
                        }
                    }

                    ToolbarItem.WAND -> ToolbarIcon(
                        XnotesIcons.magicWand,
                        stringResource(R.string.tool_wand),
                        active = editor.wandEnabled,
                    ) { editor.toggleWand() }

                    ToolbarItem.IMAGE -> InsertButton(
                        owner = editor,
                        imageRows = listOf(
                            InsertRow(XnotesIcons.image, stringResource(R.string.insert_image_ellipsis)) { onInsertImage() },
                            InsertRow(XnotesIcons.camera, stringResource(R.string.take_photo)) { onTakePhoto() },
                            InsertRow(XnotesIcons.traceScan, stringResource(R.string.scan_pages)) { onScanPages() },
                            InsertRow(XnotesIcons.brush, stringResource(R.string.paint_insert_file)) { paintPickerOpen = true },
                            InsertRow(XnotesIcons.note, stringResource(R.string.sticky_note)) { editor.insertStickyNote() },
                            InsertRow(XnotesIcons.diagram, stringResource(R.string.mermaid_insert)) { owner.startMermaidInsert() },
                            InsertRow(XnotesIcons.globe, stringResource(R.string.html_insert)) { onInsertHtml() },
                            InsertRow(XnotesIcons.globe, stringResource(R.string.browser_open)) { onOpenBrowser() },
                            InsertRow(Icons.Outlined.Calculate, stringResource(R.string.math_instance_insert)) { editor.insertMathInstance() },
                            InsertRow(XnotesIcons.lambda, stringResource(R.string.lean_insert_menu)) { owner.requestLeanInsert(null) },
                        ),
                        onAudioFromFile = onInsertAudio,
                        onRecord = onRecordAudio,
                        linkRows = listOf(InsertRow(XnotesIcons.link, stringResource(R.string.insert_note_link)) { onInsertNoteLink() }),
                    )

                    ToolbarItem.COLORS ->
                        entry.colorIndices(editor.toolbarColorCount).forEach { i ->
                            val color = editor.toolbarColors[i]
                            Box {
                                Swatch(editor.swatchDisplayColor(color).toComposeColor(), active = editor.activeColorIndex == i, drag = editor, ink = color) {
                                    if (editor.activeColorIndex == i) switcherIndex = i else editor.pickColor(i)
                                }
                                if (switcherIndex == i) ColorSwitcherPopup(editor, i) { switcherIndex = null }
                            }
                        }

                    ToolbarItem.WIDTH -> {
                        editor.toolbarWidths.forEachIndexed { i, w ->
                            Box {
                                ThicknessSwatch(w, active = editor.activeWidthIndex == i, drag = editor) {
                                    if (editor.activeWidthIndex == i) widthSwitcherIndex = i else editor.pickWidth(i)
                                }
                                if (widthSwitcherIndex == i) WidthSwitcherPopup(editor, i) { widthSwitcherIndex = null }
                            }
                        }
                        FollowThicknessButton(
                            follow = editor.followThickness,
                            tools = editor.followThicknessTools,
                            onToggle = { editor.updateFollowThickness(!editor.followThickness) },
                            onChangeTools = { editor.updateFollowThicknessTools(it) },
                        )
                    }

                    ToolbarItem.UNDO ->
                        ToolbarIcon(XnotesIcons.undo, stringResource(R.string.undo), enabled = editor.canUndo, shortcut = Keys.UNDO) { editor.undo() }
                    ToolbarItem.REDO ->
                        ToolbarIcon(XnotesIcons.redo, stringResource(R.string.redo), enabled = editor.canRedo, shortcut = Keys.REDO) { editor.redo() }

                    // Where the paged bar keeps its page, styles and view menus. Waypoints take the
                    // place of pagination: on an unbounded canvas, a saved view is what a page
                    // number was.
                    ToolbarItem.STYLES -> Box {
                        ToolbarIcon(XnotesIcons.sliders, stringResource(R.string.toolbar_styles), active = stylesOpen) { stylesOpen = true }
                        if (stylesOpen) CanvasStylesPopup(editor, onConfigureToolbars) { stylesOpen = false }
                    }
                    ToolbarItem.LAYERS -> {
                        val stack = editor.document.layers
                        val activeName = stack.byId(stack.active)?.let { layerName(it) } ?: stringResource(R.string.toolbar_layers)
                        val label = if (stack.layers.size > 1) "${stringResource(R.string.toolbar_layers)} · $activeName" else stringResource(R.string.toolbar_layers)
                        val above = stack.active != stack.layers[0].id
                        ToolbarIcon(XnotesIcons.layers, label, active = layersOpen || above) { layersOpen = true }
                        if (layersOpen) {
                            SheetDialog(
                                title = stringResource(R.string.layers),
                                onDismiss = { layersOpen = false },
                                gap = 8.dp,
                            ) {
                                LayersPane(editor.layerActions)
                            }
                        }
                    }
                    ToolbarItem.WAYPOINTS -> Box {
                        ToolbarIcon(XnotesIcons.bookmark, stringResource(R.string.toolbar_waypoints), active = waypointsOpen) { waypointsOpen = true }
                        if (waypointsOpen) CanvasWaypointsPopup(editor) { waypointsOpen = false }
                    }
                    ToolbarItem.MINIMAP ->
                        ToolbarIcon(XnotesIcons.map, stringResource(R.string.toolbar_minimap), active = editor.minimapVisible) {
                            editor.toggleMinimap()
                        }

                    ToolbarItem.SETTINGS -> CanvasSettingsButton(
                        editor = editor,
                        owner = owner,
                        fullscreen = fullscreen,
                        onToggleFullscreen = onToggleFullscreen,
                        tabsVisible = tabsVisible,
                        onToggleTabs = onToggleTabs,
                    )

                    ToolbarItem.ZOOM -> {
                        ToolbarIcon(XnotesIcons.zoomOut, stringResource(R.string.zoom_out), enabled = !editor.zoomLocked, shortcut = Keys.ZOOM_OUT) {
                            editor.zoomBy(1.0 / InfiniteEditor.ZOOM_STEP)
                        }
                        Label("${editor.zoomPercent}%")
                        ToolbarIcon(XnotesIcons.zoomIn, stringResource(R.string.zoom_in), enabled = !editor.zoomLocked, shortcut = Keys.ZOOM_IN) {
                            editor.zoomBy(InfiniteEditor.ZOOM_STEP)
                        }
                    }
                    ToolbarItem.FIT ->
                        ToolbarIcon(XnotesIcons.fit, stringResource(R.string.fit_all), enabled = !editor.zoomLocked, shortcut = Keys.FIT_ALL) { editor.zoomToFit() }

                    ToolbarItem.ZOOM_LOCK -> ToolbarIcon(
                        if (editor.zoomLocked) XnotesIcons.lock else XnotesIcons.unlock,
                        stringResource(if (editor.zoomLocked) R.string.unlock_zoom else R.string.lock_zoom),
                        active = editor.zoomLocked,
                    ) { editor.toggleZoomLock() }

                    ToolbarItem.MATH ->
                        ToolbarIcon(Icons.Outlined.Functions, stringResource(R.string.math_toolbar)) { onOpenMathStudio() }

                    ToolbarItem.LEAN ->
                        ToolbarIcon(XnotesIcons.lambda, stringResource(R.string.lean_toolbar)) { onOpenLeanStudio() }

                    ToolbarItem.PENCILCASE ->
                        PencilcaseButton(owner)

                    // Everything else belongs to the paged bar; a shared toolbar renders it disabled.
                    else -> UnavailableSharedToolbarItem(item)
                }
                }
            }
        }

        if (!LocalBar.current.vertical) editor.renderFailure?.let {
            Separator()
            Label(stringResource(R.string.gl_unavailable))
        }
        if (!LocalBar.current.vertical && editor.outOfMemory) {
            Separator()
            Label(stringResource(R.string.canvas_out_of_memory))
        }
        Spacer(Modifier.padding(horizontal = 2.dp))
    }
    if (paintPickerOpen) {
        PaintFilePickerDialog(
            editor = owner,
            onCreate = {
                paintPickerOpen = false
                owner.startNewPaintingForInsert()
            },
            onPick = { uri, _ ->
                paintPickerOpen = false
                owner.insertPaintingFromFile(uri)
            },
            onDismiss = { paintPickerOpen = false },
        )
    }
}
