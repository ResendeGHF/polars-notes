package com.xnotes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.tools.ToolbarAnchor
import com.xnotes.core.tools.ToolbarBar
import com.xnotes.core.tools.ToolbarContext
import com.xnotes.core.tools.ToolbarGeometry
import com.xnotes.core.tools.ToolbarItem
import com.xnotes.core.tools.ToolbarLayout
import com.xnotes.core.tools.ToolbarScale
import com.xnotes.core.tools.ToolbarWorkspace
import com.xnotes.settings.Preferences
import com.xnotes.settings.ToolbarSize
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.delay

private enum class ToolbarStudioTab(val label: String, val icon: ImageVector) {
    BAR("Bar", XnotesIcons.sliders),
    APPEARANCE("Size & position", XnotesIcons.pageSize),
    ELEMENTS("Elements", XnotesIcons.grip),
}

private val STUDIO_WIDE = 680.dp

/**
 * The toolbar studio: a live preview beside a focused inspector. Notes and Canvas keep their own
 * profiles; the preview follows the real placement plan, and every edit applies immediately.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ToolbarPreferencesPane(editor: Editor, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val palette = LocalPalette.current
    val focusManager = LocalFocusManager.current
    val screenConfiguration = LocalConfiguration.current
    val toolbarWord = stringResource(R.string.pref_toolbar)
    val notesName = "Polars Notes"
    val canvasName = "Polars Canvas"
    var prefs by remember { mutableStateOf(editor.preferences) }
    fun update(p: Preferences) {
        prefs = p
        editor.applyPreferences(p)
    }
    fun updateHome(p: Preferences) {
        prefs = p
        editor.applyHomePreferences(p)
    }
    LaunchedEffect(editor.prefsVersion) { prefs = editor.preferences }
    val notePageWidth = editor.newNotePageMm(prefs.defaultPageOrientation).first
    val noteSurface = remember(editor.newNoteStyle, prefs, palette, notePageWidth) {
        toolbarPreviewNoteSurface(editor.newNoteStyle, prefs, palette, notePageWidth)
    }
    val canvasSurface = remember(editor.newCanvasBackground, prefs, palette) {
        toolbarPreviewCanvasSurface(editor.newCanvasBackground, prefs, palette)
    }

    val paneScroll = rememberScrollState()
    val previewScroll = rememberScrollState()
    val inspectorScroll = rememberScrollState()
    var studioTab by remember { mutableStateOf(ToolbarStudioTab.BAR) }
    var colorControlsExpanded by remember { mutableStateOf(false) }
    var dockError by remember { mutableStateOf<String?>(null) }
    var canvasTab by remember { mutableStateOf(false) }
    var selectedBarId by remember { mutableStateOf<String?>(null) }
    var transferDraft by remember { mutableStateOf<com.xnotes.core.tools.ToolbarTransferDraft?>(null) }
    val workspaceLibrary = remember { ToolbarWorkspaceLibraryState(editor.toolbarWorkspacePresets) }
    fun activeWorkspacePreset() = com.xnotes.settings.ToolbarWorkspacePreset(
        id = "current-export",
        name = "Current workspace",
        workspaces = editor.toolbarWorkspaces,
        look = prefs.toolbarLook,
        colors = editor.toolbarColors,
        colorCount = editor.toolbarColorCount,
    )
    val toolbarInteraction = remember { ToolbarEditorInteractionState() }
    var selectedEntry by toolbarInteraction.selectedEntry
    val sharedCanvas = editor.toolbarWorkspaces.shared
    fun onCanvasEditing(): Boolean = canvasTab && !sharedCanvas
    fun editedContext(): ToolbarContext = if (onCanvasEditing()) ToolbarContext.CANVAS else ToolbarContext.NOTE
    fun editedWorkspace(): ToolbarWorkspace =
        if (onCanvasEditing()) editor.toolbarWorkspaces.canvas else editor.toolbarWorkspaces.note
    fun selectedBar(): ToolbarBar = editedWorkspace().bars.firstOrNull { it.id == selectedBarId }
        ?: editedWorkspace().bars.first()
    val layout = selectedBar().layout
    val dragItem by toolbarInteraction.dragItem
    val dragFinger by toolbarInteraction.dragFinger
    val dragGrab by toolbarInteraction.dragGrab
    val chipBounds = toolbarInteraction.chipBounds
    val sectionBounds = toolbarInteraction.sectionBounds
    val dragSection by toolbarInteraction.dragSection
    var paneTopLeft by remember { mutableStateOf(Offset.Zero) }
    var paneViewport by remember { mutableStateOf(Rect.Zero) }

    fun editedLayout(): ToolbarLayout = selectedBar().layout
    fun applyEdited(next: ToolbarLayout) {
        val workspace = editedWorkspace()
        val bar = selectedBar()
        if (bar.id == workspace.bars.first().id) {
            if (onCanvasEditing()) editor.applyCanvasToolbarLayout(next) else editor.applyToolbarLayout(next)
        } else {
            val profiles = editor.toolbarWorkspaces
            val changed = workspace.replaceBar(bar.copy(layout = next))
            editor.applyToolbarWorkspaces(profiles.updateWorkspace(editedContext()) { changed })
        }
    }
    fun updateSelectedBar(transform: (ToolbarBar) -> ToolbarBar) {
        val profiles = editor.toolbarWorkspaces
        val changed = editedWorkspace().replaceBar(transform(selectedBar()))
        editor.applyToolbarWorkspaces(profiles.updateWorkspace(editedContext()) { changed })
    }
    fun configureDock(next: ToolbarGeometry, nextLook: com.xnotes.settings.ToolbarLook = prefs.toolbarLook) {
        val bar = selectedBar()
        val candidate = editedWorkspace().replaceBar(bar.copy(geometry = next.constrained()))
        if (!toolbarPlacementFits(
                candidate, nextLook, screenConfiguration.screenWidthDp.dp,
                screenConfiguration.screenHeightDp.dp, editor.toolbarColorCount,
                dockWorkspace = candidate.onlyItems(if (onCanvasEditing()) ToolbarLayout.CANVAS_ITEMS else ToolbarLayout.NOTE_ITEMS),
            )) {
            dockError = "No space available. Shrink the toolbar, change the edge, or pick another lane."
            return
        }
        dockError = null
        updateSelectedBar { it.copy(geometry = next.constrained()) }
        if (nextLook != prefs.toolbarLook) updateHome(prefs.copy(toolbarLook = nextLook))
    }

    fun showTab(canvas: Boolean) {
        if (canvasTab == canvas) return
        canvasTab = canvas
        selectedBarId = null
        toolbarInteraction.resetForSelectionChange()
    }
    fun showBar(id: String) {
        if (selectedBarId == id) return
        selectedBarId = id
        toolbarInteraction.resetForSelectionChange()
    }

    fun addBar() {
        val old = editedWorkspace()
        val id = generateSequence(1) { it + 1 }.map { "bar-$it" }
            .first { key -> old.bars.none { it.id == key } }
        val defaults = if (onCanvasEditing()) ToolbarLayout.CANVAS_DEFAULT else ToolbarLayout.DEFAULT
        val compact = ToolbarLayout(defaults.sections.map { section ->
            section.copy(entries = section.entries.map { entry ->
                entry.copy(visible = entry.item == ToolbarItem.COLORS)
            })
        })
        val bar = ToolbarBar(
            id = id,
            name = "$toolbarWord ${old.bars.size + 1}",
            layout = compact,
            geometry = ToolbarGeometry(anchor = ToolbarAnchor.BOTTOM_RIGHT, floating = true),
        )
        val changed = old.addBar(bar)
        val dockPlan = toolbarDockPlan(changed, prefs.toolbarLook,
            screenConfiguration.screenWidthDp.dp, screenConfiguration.screenHeightDp.dp)
        val floated = toolbarFloatingPlan(changed, prefs.toolbarLook,
            screenConfiguration.screenWidthDp.dp - dockPlan.leftInset.dp - dockPlan.rightInset.dp,
            screenConfiguration.screenHeightDp.dp - dockPlan.topInset.dp - dockPlan.bottomInset.dp,
            editor.toolbarColorCount)
        if (id in floated.rejected) {
            dockError = "Bar limit reached on the current lanes. Free space before adding another toolbar."
            return
        }
        dockError = null
        editor.applyToolbarWorkspaces(editor.toolbarWorkspaces.updateWorkspace(editedContext()) { changed })
        showBar(id)
    }

    fun duplicateSelectedBar() {
        val old = editedWorkspace()
        val bar = selectedBar()
        val id = generateSequence(1) { it + 1 }.map { "bar-$it" }
            .first { key -> old.bars.none { it.id == key } }
        val changed = old.duplicateBar(bar.id, id, "$toolbarWord ${old.bars.size + 1}")
        if (!toolbarPlacementFits(changed, prefs.toolbarLook,
                screenConfiguration.screenWidthDp.dp, screenConfiguration.screenHeightDp.dp,
                editor.toolbarColorCount)) {
            dockError = "The copy does not fit the available lanes. Adjust its size or arrangement first."
            return
        }
        dockError = null
        editor.applyToolbarWorkspaces(editor.toolbarWorkspaces.updateWorkspace(editedContext()) { changed })
        showBar(id)
    }

    fun removeSelectedBar() {
        val old = editedWorkspace()
        val bar = selectedBar()
        if (old.bars.size <= 1 || bar.id == old.bars.first().id) return
        val changed = old.removeBar(bar.id)
        editor.applyToolbarWorkspaces(editor.toolbarWorkspaces.updateWorkspace(editedContext()) { changed })
        showBar(changed.bars.first().id)
    }

    fun resetSelectedBar() {
        val candidate = planToolbarReset(editedWorkspace(), selectedBar().id,
            editedContext(), prefs.toolbarLook,
            screenConfiguration.screenWidthDp.dp, screenConfiguration.screenHeightDp.dp,
            editor.toolbarColorCount)
        if (candidate == null) {
            dockError = "The default layout does not fit alongside the other bars. Shrink or move them before restoring."
            return
        }
        dockError = null
        applyEdited(candidate.bars.first { it.id == selectedBar().id }.layout)
        toolbarInteraction.resetForSelectionChange()
    }

    fun beginCopyToolbar() {
        val profiles = editor.toolbarWorkspaces
        if (canvasTab && profiles.shared) {
            dockError = "Polars Canvas is using the Notes toolbar. Turn off sharing to copy a Canvas toolbar."
            return
        }
        val targetCanvas = !canvasTab
        val destination = if (targetCanvas) profiles.canvas else profiles.note
        val target = if (targetCanvas) ToolbarContext.CANVAS else ToolbarContext.NOTE
        val source = selectedBar()
        val initial = com.xnotes.core.tools.prepareToolbarTransfer(source, destination, target)
        if (initial.retainedCount == 0) {
            dockError = "This toolbar has no tools compatible with the destination."
            return
        }
        val draft = planToolbarCopy(source,
            editedWorkspace().bars.first().id == source.id, destination, target,
            prefs.toolbarLook, screenConfiguration.screenWidthDp.dp,
            screenConfiguration.screenHeightDp.dp, editor.toolbarColorCount)
        if (draft == null) {
            dockError = "No room for this toolbar in the destination. Shrink it before copying."
            return
        }
        dockError = null
        transferDraft = draft
    }

    fun retarget() { toolbarInteraction.retargetItem(editedLayout()) }
    fun retargetSection() { toolbarInteraction.retargetSection(editedLayout()) }
    transferDraft?.let { draft ->
        val profiles = editor.toolbarWorkspaces
        val targetCanvas = !canvasTab
        val destination = if (targetCanvas) profiles.canvas else profiles.note
        ToolbarCopyDialog(
            targetLabel = if (targetCanvas) canvasName else notesName,
            candidate = destination.addBar(draft.bar),
            draft = draft,
            look = prefs.toolbarLook,
            colors = editor.toolbarColors.take(editor.toolbarColorCount),
            activeColorIndex = editor.activeColorIndex,
            sharedCanvasWillDisable = targetCanvas && profiles.shared,
            surface = if (targetCanvas) canvasSurface else noteSurface,
            onCopy = {
                val changed = destination.addBar(draft.bar)
                editor.applyToolbarWorkspaces(
                    if (targetCanvas) profiles.copy(canvas = changed, shared = false)
                    else profiles.copy(note = changed),
                )
                transferDraft = null
                showTab(targetCanvas)
                showBar(draft.bar.id)
            },
            onDismiss = { transferDraft = null },
        )
    }
    ToolbarWorkspaceLibrary(
        state = workspaceLibrary,
        canvasInitially = canvasTab,
        currentPreset = { activeWorkspacePreset() },
        getPresets = { editor.toolbarWorkspacePresets },
        onSave = { editor.saveToolbarWorkspacePreset(it) },
        onDelete = { editor.deleteToolbarWorkspacePreset(it) },
        onImport = { editor.importToolbarWorkspacePresets(it) },
        surfaceFor = { canvas -> if (canvas) canvasSurface else noteSurface },
        onApply = { preset, targetContext ->
            editor.applyToolbarWorkspacePreset(preset, targetContext)
            prefs = editor.preferences
            selectedBarId = null
            selectedEntry = null
        },
    )

    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } }
            .onGloballyPositioned { paneTopLeft = it.boundsInRoot().topLeft },
    ) {
        Column(Modifier.fillMaxSize()) {
            ToolbarStudioHeader(
                onBack = onBack,
                onWorkspaces = { workspaceLibrary.show(editor.toolbarWorkspacePresets) },
            )
            val workspace = editedWorkspace()
            val currentBar = selectedBar()
            val previewWorkspace = workspace.onlyItems(if (canvasTab) ToolbarLayout.CANVAS_ITEMS else ToolbarLayout.NOTE_ITEMS)
            val barSize = if (currentBar.id == workspace.bars.first().id) prefs.toolbarLook.size
                else when (currentBar.geometry.scale) {
                    ToolbarScale.COMPACT -> ToolbarSize.COMPACT
                    ToolbarScale.REGULAR -> ToolbarSize.REGULAR
                    ToolbarScale.COMFORTABLE -> ToolbarSize.COMFORTABLE
                }
            val defaultEntrySize = resolvedBarMetrics(barSize, currentBar.geometry).button.value.toInt()
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth()
                    .onGloballyPositioned { paneViewport = it.boundsInRoot() },
            ) {
                val wide = maxWidth >= STUDIO_WIDE
                val previewCard: @Composable () -> Unit = {
                    ToolbarPreviewCard(
                        canvasTab = canvasTab,
                        sharedCanvas = sharedCanvas,
                        notesName = notesName,
                        canvasName = canvasName,
                        onMode = { showTab(it) },
                        workspace = previewWorkspace,
                        look = prefs.toolbarLook,
                        selectedId = currentBar.id,
                        selectedEntry = if (sharedCanvas && canvasTab) null else selectedEntry,
                        colors = editor.toolbarColors.take(editor.toolbarColorCount),
                        activeColorIndex = editor.activeColorIndex,
                        pageNumber = editor.pageIndex + 1,
                        pageCount = editor.pageCount,
                        zoomLabel = "${editor.zoomPercent}%",
                        titleLabel = editor.title,
                        surface = if (canvasTab) canvasSurface else noteSurface,
                        maxPreviewHeight = if (wide) null else 300.dp,
                        onSelectBar = { id ->
                            showBar(id)
                            selectedEntry = null
                            studioTab = ToolbarStudioTab.BAR
                        },
                        onSelectEntry = { id, section, index ->
                            showBar(id)
                            selectedEntry = section to index
                            studioTab = ToolbarStudioTab.ELEMENTS
                        },
                        onMoveBar = { id, anchor ->
                            editor.moveToolbarBar(editedContext(), id, anchor)
                        },
                    )
                }
                val headerCard: @Composable () -> Unit = {
                    PanelCard(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Toolbars", color = palette.text.toComposeColor(), fontWeight = FontWeight.Medium, fontSize = 15.sp)
                                    Text(
                                        if (sharedCanvas && canvasTab) "Canvas is using the Notes toolbar."
                                        else "Choose a toolbar to edit, or add another one.",
                                        color = palette.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 16.sp,
                                    )
                                }
                                PanelChip("New", icon = XnotesIcons.plus, onClick = { addBar() })
                            }
                            ToolbarBarSelector(
                                bars = workspace.bars,
                                selectedId = currentBar.id,
                                onSelect = { id -> showBar(id); selectedEntry = null },
                            )
                            ToolbarStudioTabs(
                                selected = studioTab,
                                onSelect = { tab ->
                                    if (tab != ToolbarStudioTab.ELEMENTS) selectedEntry = null
                                    studioTab = tab
                                },
                            )
                        }
                    }
                }
                val inspectorBody: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        dockError?.let { message ->
                            ToolbarErrorBanner(message) { dockError = null }
                        }
                        when (studioTab) {
                            ToolbarStudioTab.BAR -> {
                                ToolbarBarSettings(
                                    currentBar = currentBar,
                                    barIndex = workspace.bars.indexOfFirst { it.id == currentBar.id },
                                    barCount = workspace.bars.size,
                                    look = prefs.toolbarLook,
                                    onUpdateBar = { transform -> updateSelectedBar(transform) },
                                    onConfigureDock = { geometry, look -> configureDock(geometry, look) },
                                    onReorder = { index ->
                                        val updated = editedWorkspace().moveBar(currentBar.id, index)
                                        editor.applyToolbarWorkspaces(
                                            editor.toolbarWorkspaces.updateWorkspace(editedContext()) { updated },
                                        )
                                    },
                                )
                                ToolbarManageCard(
                                    canRemove = workspace.bars.size > 1 && currentBar.id != workspace.bars.first().id,
                                    showCopy = !(canvasTab && sharedCanvas),
                                    copyLabel = if (canvasTab) "Copy to Notes" else "Copy to Canvas",
                                    onDuplicate = { duplicateSelectedBar() },
                                    onCopy = { beginCopyToolbar() },
                                    onReset = { resetSelectedBar() },
                                    onRemove = { removeSelectedBar() },
                                )
                            }
                            ToolbarStudioTab.APPEARANCE -> ToolbarAppearanceSettings(
                                geometry = currentBar.geometry,
                                onGeometryChange = { next -> configureDock(next) },
                                onScaleChange = { scale ->
                                    val primary = currentBar.id == workspace.bars.first().id
                                    val size = when (scale) {
                                        ToolbarScale.COMPACT -> ToolbarSize.COMPACT
                                        ToolbarScale.REGULAR -> ToolbarSize.REGULAR
                                        ToolbarScale.COMFORTABLE -> ToolbarSize.COMFORTABLE
                                    }
                                    configureDock(currentBar.geometry.copy(scale = scale),
                                        if (primary) prefs.toolbarLook.copy(size = size) else prefs.toolbarLook)
                                },
                            )
                            ToolbarStudioTab.ELEMENTS -> ToolbarElementsEditor(
                                layout = layout,
                                currentLayout = { editedLayout() },
                                availableItems = if (canvasTab) ToolbarLayout.CANVAS_ITEMS else ToolbarLayout.NOTE_ITEMS,
                                interaction = toolbarInteraction,
                                defaultEntrySize = defaultEntrySize,
                                colorCount = editor.toolbarColorCount,
                                colorControlsExpanded = colorControlsExpanded,
                                onToggleColorControls = { colorControlsExpanded = !colorControlsExpanded },
                                onColorCountChange = { editor.applyToolbarColorCount(it) },
                                onApplyLayout = { applyEdited(it) },
                            )
                        }
                    }
                }
                if (wide) {
                    Row(
                        Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(
                            Modifier.weight(1.08f).fillMaxHeight().verticalScroll(previewScroll).padding(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            previewCard()
                            ToolbarPreviewTips(canvasTab, sharedCanvas)
                        }
                        Column(Modifier.weight(0.92f).fillMaxHeight()) {
                            headerCard()
                            Spacer(Modifier.height(10.dp))
                            Column(
                                Modifier.weight(1f).fillMaxWidth().verticalScroll(inspectorScroll).padding(bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) { inspectorBody() }
                        }
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize().imePadding().verticalScroll(paneScroll)
                            .padding(horizontal = 12.dp).padding(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        previewCard()
                        headerCard()
                        inspectorBody()
                    }
                }
                val activeScroll = if (wide) inspectorScroll else paneScroll
                LaunchedEffect(dragItem != null || dragSection != null, wide) {
                    while (dragItem != null || dragSection != null) {
                        val band = 90f
                        val y = dragFinger.y
                        val delta = when {
                            y < paneViewport.top + band -> -((paneViewport.top + band - y) / band) * 14f
                            y > paneViewport.bottom - band -> ((y - (paneViewport.bottom - band)) / band) * 14f
                            else -> 0f
                        }
                        if (delta != 0f) {
                            activeScroll.scrollBy(delta)
                            if (dragItem != null) retarget() else retargetSection()
                        }
                        delay(16L)
                    }
                }
            }
        }
        val gx = (dragFinger.x - dragGrab.x - paneTopLeft.x).toInt()
        val gy = (dragFinger.y - dragGrab.y - paneTopLeft.y).toInt()
        val ghostEntry = dragItem?.let { (sec, idx) ->
            editedLayout().sections.getOrNull(sec)?.entries?.getOrNull(idx)
        }
        val ghostSecIdx = dragSection
        if (ghostEntry != null) {
            val widthPx = dragItem?.let { chipBounds[it]?.width }
            if (widthPx != null) {
                Box(Modifier.offset { IntOffset(gx, gy) }) {
                    ToolbarDragGhost(ghostEntry.item, ghostEntry.visible, widthPx)
                }
            }
        } else if (ghostSecIdx != null) {
            val sectionG = editedLayout().sections.getOrNull(ghostSecIdx)
            val widthG = sectionBounds[ghostSecIdx]?.width
            if (sectionG != null && widthG != null) {
                Box(Modifier.offset { IntOffset(gx, gy) }) { SectionCardGhost(sectionG, widthG) }
            }
        }
    }
}

@Composable
private fun ToolbarStudioHeader(onBack: () -> Unit, onWorkspaces: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 8.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tooltip(stringResource(R.string.back)) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(XnotesIcons.prev, stringResource(R.string.back), tint = palette.text.toComposeColor(), modifier = Modifier.size(22.dp))
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.toolbar_configure),
                    color = palette.text.toComposeColor(), fontSize = 21.sp, fontWeight = FontWeight.Medium,
                )
                InfoButton(
                    stringResource(R.string.toolbar_configure),
                    "Design Polars Notes and Polars Canvas toolbars. Pick a toolbar in Live preview, then use the tabs to change its placement, size and tools. Drag a movable toolbar in the preview to move it.",
                )
            }
            Text(
                "Polars Notes and Polars Canvas toolbars",
                color = palette.textDim.toComposeColor(), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        PanelChip("Workspaces", icon = XnotesIcons.save, onClick = onWorkspaces)
    }
}

@Composable
private fun ToolbarModeSwitch(
    canvasTab: Boolean,
    notesName: String,
    canvasName: String,
    onMode: (Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        Modifier.clip(MaterialTheme.shapes.medium).background(panelColors().well).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (canvas in listOf(false, true)) {
            val selected = canvasTab == canvas
            val shape = MaterialTheme.shapes.small
            val label = if (canvas) canvasName else notesName
            Row(
                Modifier
                    .clip(shape)
                    .background(if (selected) palette.selectionBackground.toComposeColor() else androidx.compose.ui.graphics.Color.Transparent)
                    .border(1.dp, if (selected) palette.accent.toComposeColor() else androidx.compose.ui.graphics.Color.Transparent, shape)
                    .semantics { this.selected = selected }
                    .clickable(role = Role.Tab) { onMode(canvas) }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                val tint = if (selected) palette.selectionForeground.toComposeColor() else palette.textDim.toComposeColor()
                Icon(if (canvas) XnotesIcons.canvas else XnotesIcons.file, null, tint = tint, modifier = Modifier.size(15.dp))
                Text(label, color = tint, fontSize = 12.5.sp, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ToolbarPreviewCard(
    canvasTab: Boolean,
    sharedCanvas: Boolean,
    notesName: String,
    canvasName: String,
    onMode: (Boolean) -> Unit,
    workspace: ToolbarWorkspace,
    look: com.xnotes.settings.ToolbarLook,
    selectedId: String,
    selectedEntry: Pair<Int, Int>?,
    colors: List<com.xnotes.core.model.Rgba>,
    activeColorIndex: Int,
    pageNumber: Int,
    pageCount: Int,
    zoomLabel: String,
    titleLabel: String,
    surface: ToolbarPreviewSurface,
    maxPreviewHeight: androidx.compose.ui.unit.Dp?,
    onSelectBar: (String) -> Unit,
    onSelectEntry: (String, Int, Int) -> Unit,
    onMoveBar: (String, ToolbarAnchor) -> Unit,
) {
    val palette = LocalPalette.current
    PanelCard(padding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.toolbar_preview), color = palette.text.toComposeColor(), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text("Live layout on this device", color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                }
                ToolbarModeSwitch(canvasTab, notesName, canvasName, onMode)
            }
            if (sharedCanvas && canvasTab) {
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                        .background(panelColors().raised).padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(XnotesIcons.link, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(16.dp))
                    Text(
                        "Polars Canvas is using the Polars Notes toolbar. Changes here apply to both.",
                        color = palette.text.toComposeColor(), fontSize = 12.sp, lineHeight = 16.sp,
                    )
                }
            }
            ToolbarWorkspacePreview(
                workspace = workspace,
                look = look,
                selectedId = selectedId,
                selectedEntry = selectedEntry,
                colors = colors,
                activeColorIndex = activeColorIndex,
                pageNumber = pageNumber,
                pageCount = pageCount,
                zoomLabel = zoomLabel,
                titleLabel = titleLabel,
                onSelectBar = onSelectBar,
                onSelectEntry = onSelectEntry,
                onMoveBar = onMoveBar,
                surface = surface,
                heightLimit = maxPreviewHeight,
            )
            Text(
                "Tap a toolbar or tool in the preview to edit it. Drag a movable toolbar to move it; drop it at a screen edge to dock it.",
                color = palette.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 17.sp,
            )
        }
    }
}

@Composable
private fun ToolbarPreviewTips(canvasTab: Boolean, sharedCanvas: Boolean) {
    val palette = LocalPalette.current
    PanelCard(padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Quick guide", color = palette.accent.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            TipLine("Bar tab", "Change the name, placement, dock edge and lanes of the selected toolbar.")
            TipLine("Size & position", "Choose a size preset and fine-tune width, height, spacing and buttons.")
            TipLine("Elements", "Add tools, hide or remove them, and drag to reorder tools, lanes and sections.")
            if (canvasTab && sharedCanvas) {
                TipLine("Sharing", "Turn off shared toolbars in Preferences → Toolbar → Split view toolbars to give Canvas its own layout.")
            }
        }
    }
}

@Composable
private fun TipLine(title: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 6.dp).size(5.dp).clip(CircleShape).background(LocalPalette.current.accent.toComposeColor()))
        Column {
            Text(title, color = LocalPalette.current.text.toComposeColor(), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            Text(text, color = LocalPalette.current.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun ToolbarBarSelector(bars: List<ToolbarBar>, selectedId: String, onSelect: (String) -> Unit) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        bars.forEachIndexed { index, bar ->
            val selected = bar.id == selectedId
            val shape = MaterialTheme.shapes.small
            Row(
                Modifier
                    .clip(shape)
                    .background(if (selected) palette.selectionBackground.toComposeColor() else panelColors().card)
                    .border(1.dp, (if (selected) palette.accent else palette.border).toComposeColor(), shape)
                    .semantics { this.selected = selected }
                    .clickable(role = Role.Tab) { onSelect(bar.id) }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "${index + 1}",
                    color = (if (selected) palette.selectionForeground else palette.textDim).toComposeColor(),
                    fontSize = 11.sp, fontWeight = FontWeight.Medium,
                )
                if (!bar.visible) {
                    Icon(XnotesIcons.eyeOff, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(13.dp))
                }
                Text(
                    bar.name.ifBlank { "Toolbar" },
                    color = (if (selected) palette.selectionForeground else palette.text).toComposeColor(),
                    fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 140.dp),
                )
            }
        }
    }
}

@Composable
private fun ToolbarStudioTabs(selected: ToolbarStudioTab, onSelect: (ToolbarStudioTab) -> Unit) {
    val palette = LocalPalette.current
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (tab in ToolbarStudioTab.entries) {
            val on = tab == selected
            val shape = MaterialTheme.shapes.small
            Row(
                Modifier
                    .clip(shape)
                    .background(if (on) palette.selectionBackground.toComposeColor() else androidx.compose.ui.graphics.Color.Transparent)
                    .border(1.dp, (if (on) palette.accent else palette.border).toComposeColor(), shape)
                    .semantics { this.selected = on }
                    .clickable(role = Role.Tab) { onSelect(tab) }
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val fg = (if (on) palette.selectionForeground else palette.text).toComposeColor()
                Icon(tab.icon, null, tint = fg, modifier = Modifier.size(15.dp))
                Text(tab.label, color = fg, fontSize = 12.5.sp, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ToolbarManageCard(
    canRemove: Boolean,
    showCopy: Boolean,
    copyLabel: String,
    onDuplicate: () -> Unit,
    onCopy: () -> Unit,
    onReset: () -> Unit,
    onRemove: () -> Unit,
) {
    val palette = LocalPalette.current
    PanelCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Manage toolbars", color = palette.accent.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(
                "Duplicate this toolbar, copy it to the other editor, restore its default tools, or remove it.",
                color = palette.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 17.sp,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolbarActionButton("Duplicate", XnotesIcons.duplicate, onClick = onDuplicate)
                if (showCopy) ToolbarActionButton(copyLabel, XnotesIcons.copy, onClick = onCopy)
                ToolbarActionButton("Restore defaults", XnotesIcons.undo, onClick = onReset)
                if (canRemove) {
                    ToolbarActionButton("Delete toolbar", XnotesIcons.trash, danger = true, onClick = onRemove)
                }
            }
        }
    }
}

@Composable
private fun ToolbarActionButton(
    label: String,
    icon: ImageVector,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val tint = if (danger) palette.danger.toComposeColor() else palette.accent.toComposeColor()
    val shape = MaterialTheme.shapes.small
    Row(
        Modifier
            .height(36.dp)
            .clip(shape)
            .background(panelColors().raised)
            .border(1.dp, (if (danger) palette.danger else palette.border).toComposeColor(), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(15.dp))
        Text(label, color = if (danger) tint else palette.text.toComposeColor(), fontSize = 12.5.sp, maxLines = 1)
    }
}

@Composable
private fun ToolbarErrorBanner(message: String, onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
            .background(palette.danger.toComposeColor().copy(alpha = 0.14f))
            .border(1.dp, palette.danger.toComposeColor().copy(alpha = 0.5f), MaterialTheme.shapes.small)
            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(XnotesIcons.exclaim, null, tint = palette.danger.toComposeColor(), modifier = Modifier.size(16.dp))
        Text(message, color = palette.text.toComposeColor(), fontSize = 12.5.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f))
        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
            Icon(XnotesIcons.close, stringResource(R.string.close), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(14.dp))
        }
    }
}
