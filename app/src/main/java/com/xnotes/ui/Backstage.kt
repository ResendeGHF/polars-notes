package com.xnotes.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.NoteMeta
import com.xnotes.core.model.Orientation
import com.xnotes.core.model.Rgba
import com.xnotes.platform.PdfOpenError
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.mutableIntStateOf
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.WeekFields
import com.xnotes.settings.ExplorerView
import com.xnotes.settings.ExplorerLayout
import com.xnotes.settings.FolderPlacement
import com.xnotes.settings.GroupBy
import com.xnotes.settings.ThumbShape
import com.xnotes.settings.TileSize
import com.xnotes.core.util.DocumentKind
import com.xnotes.core.util.ReaderKind
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.positionChanged
import com.xnotes.settings.ExplorerSortKey
import com.xnotes.settings.PinnedFolder
import androidx.compose.material.icons.Icons
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.ColorMath
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.nested
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.math.roundToInt

/** Which pane the backstage shows on the right. */
enum class BackstageView { HOME, GRAPH, COMPANION, DASHBOARD, PREFERENCES, TOOLBARS, ABOUT, TRASH, SYNC }

/** Whether the Home explorer is awaiting a new file/folder name. */
private enum class CreateMode { NONE, FILE, CANVAS, PAINT, TEMPLATE, FOLDER, ENCRYPTED_FOLDER }

/** Entries copied or cut in the explorer; each remembers the folder it was listed in. */
private data class ClipItem(val entries: List<BrowseEntry>, val isCut: Boolean)

/** The stem (no extension) offered for a fresh note in [entries], from the filename template. */
private fun nextUntitled(editor: Editor, entries: List<BrowseEntry>?): String =
    editor.newNoteStem(entries.orEmpty().filter { !it.isDir }.map { it.name.lowercase() }.toSet())

/**
 * The full-screen "File" area (the home screen): an in-app file explorer rooted at a folder the user
 * granted, beside a navigation sidebar. On wide screens the sidebar collapses into an icon rail; on
 * phones it is a slide-over drawer. Creating things lives in the explorer's create button.
 */
@Composable
fun Backstage(
    editor: Editor,
    view: BackstageView,
    onSelectView: (BackstageView) -> Unit,
    onImportPdf: () -> Unit,
    onOpenFile: (String) -> Unit,
    onPickRoot: () -> Unit,
    onShareFile: (String) -> Unit,
    onSaveCopyFile: (String) -> Unit,
    onExportFilePdf: (String) -> Unit,
    onExportFileSdocx: (String) -> Unit = {},
    onExportFileLatex: (String) -> Unit = {},
    onExportFileMarkdown: (String) -> Unit = {},
    /** Home is the app's root: back from here leaves the app rather than dropping into the editor. */
    onExitApp: () -> Unit,
    /** Preferences asked to import a Helix code theme. */
    onImportCodeTheme: () -> Unit = {},
    /** Preferences asked to import a font file. */
    onImportFont: () -> Unit = {},
    /** Preferences asked to export the settings ([export]) or import them. */
    onBackup: (export: Boolean) -> Unit = {},
    /** Two picked files are to be opened together, one per pane of a split view. */
    onOpenSplit: (String, String) -> Unit = { _, _ -> },
    /** Several files are to be shared at once, as they are. */
    onShareFiles: (List<String>) -> Unit = {},
    /** Opens a file beside the note last open; null when there's no note to pair it with. */
    onOpenBeside: (String) -> (() -> Unit)? = { null },
    /** Picked items are to be exported as PDFs, zipped under the given name; the callback runs once a destination is chosen. */
    onExportPdfs: (List<BrowseEntry>, String, () -> Unit) -> Unit = { _, _, _ -> },
    onImportIntoNote: (String) -> Unit = {},
    /** The New note screen asked to import a template file. */
    onImportTemplate: () -> Unit = {},
    /** The New note screen asked to make a cover or page template from a picture. */
    onTemplateFromImage: (com.xnotes.core.template.TemplateKind) -> Unit = {},
    /** The explorer asked to trace a scan/photo/PDF into editable strokes. */
    onTraceScan: () -> Unit = {},
    /** The explorer asked to shoot a photo to scan and optionally trace. */
    onTraceCamera: () -> Unit = {},
    /** The explorer created or opened a standalone pixel painting. */
    onOpenPainting: (String, String) -> Unit = { _, _ -> },
    /** Close tabs at or under these document URIs before the files are deleted/trashed. */
    onCloseTabsForDeletion: (List<String>) -> Unit = {},
) {
    // Below this width the sidebar becomes a slide-over drawer instead of a persistent pane.
    val compact = LocalConfiguration.current.screenWidthDp < COMPACT_WIDTH_DP
    // A folder is required to import into; without one, send the user to pick a folder first.
    val calls = ExplorerCalls(
        openFile = onOpenFile,
        pickRoot = onPickRoot,
        importPdf = { if (editor.browseRoot != null) onImportPdf() else onPickRoot() },
        shareFile = onShareFile,
        shareFiles = onShareFiles,
        saveCopyFile = onSaveCopyFile,
        exportFilePdf = onExportFilePdf,
        exportFileSdocx = onExportFileSdocx,
        exportFileLatex = onExportFileLatex,
        exportFileMarkdown = onExportFileMarkdown,
        openSplit = onOpenSplit,
        openBeside = onOpenBeside,
        exportPdfs = onExportPdfs,
        importInto = onImportIntoNote,
        importTemplate = onImportTemplate,
        templateFromImage = onTemplateFromImage,
        traceScan = { if (editor.browseRoot != null) onTraceScan() else onPickRoot() },
        traceCamera = { if (editor.browseRoot != null) onTraceCamera() else onPickRoot() },
        openPainting = onOpenPainting,
        closeTabsForDeletion = onCloseTabsForDeletion,
    )
    // The backstage is the root of the stack — ordinary base content, not a dialog. The activity
    // window already runs edge-to-edge with the system bars hidden (EditorActivity.applyFullscreen).
    // Home keeps solid chrome even when liquid glass is on for notes.
    androidx.compose.runtime.CompositionLocalProvider(
        com.xnotes.ui.glass.LocalGlassLook provides com.xnotes.ui.glass.GlassLook(),
    ) {
        BackstageContent(editor, compact, view, onSelectView, calls, onExitApp, onImportCodeTheme, onImportFont, onBackup, onCloseTabsForDeletion)
    }
}

/** How far a swipe right on Home travels before it opens the sidebar. */
private val SIDEBAR_SWIPE = 64.dp

/** Width at or above which the sidebar is a persistent pane rather than a drawer. */
internal const val COMPACT_WIDTH_DP = 600

/** Open/close animation duration for the sidebar drawer/pane and its scrim. */
private const val SIDEBAR_ANIM_MS = 150

private val SIDEBAR_WIDTH = 264.dp
private val RAIL_WIDTH = 80.dp
private val PANE_GUTTER = 16.dp
private val DRAWER_WIDTH = 296.dp

/** The sidebar's sheet floats this far off the screen's edges, as the floating toolbar does. */
private val SHEET_MARGIN = 8.dp

/** Manifest peeks resolved together per batch while metadata fills in behind the listing. */
private const val META_BATCH = 16

/** Subfolders warmed in the background after the current folder paints, for instant entry. */
private const val PREFETCH_FOLDERS = 12

/** Delay before warming subfolders, so the current folder's own paint is never held up. */
private const val PREFETCH_DELAY_MS = 250L

/**
 * The home-first layout: the explorer (or Preferences) fills the screen beside the sidebar. Wide
 * screens show either the full sidebar or its rail, remembered across launches; phones slide the
 * sidebar over the explorer from a hamburger.
 */
@Composable
private fun BackstageContent(
    editor: Editor,
    compact: Boolean,
    view: BackstageView,
    onSelectView: (BackstageView) -> Unit,
    calls: ExplorerCalls,
    onExitApp: () -> Unit,
    onImportCodeTheme: () -> Unit,
    onImportFont: () -> Unit,
    onBackup: (Boolean) -> Unit,
    onCloseTabsForDeletion: (List<String>) -> Unit = {},
) {
    val palette = LocalPalette.current
    var createMode by remember { mutableStateOf(CreateMode.NONE) }
    var drawerOpen by remember { mutableStateOf(false) }
    val prefs = remember(editor.prefsVersion) { editor.preferences }
    // Close animates only on a true dismiss (scrim, back); a command swaps the pane already composed
    // underneath, so it closes instantly.
    var animateClose by remember { mutableStateOf(true) }
    val dismissDrawer = { animateClose = true; drawerOpen = false }
    val setRailed: (Boolean) -> Unit = { editor.showRail(it) }

    val selectView: (BackstageView) -> Unit = { v ->
        if (v == BackstageView.HOME) createMode = CreateMode.NONE
        onSelectView(v)
        animateClose = false
        drawerOpen = false
    }
    val scope = rememberCoroutineScope()
    val explorerRoot = editor.browseRoot
    // One source of truth for what the explorer is showing: the sidebar selection and the
    // explorer pane both read this same holder, so they can never disagree for a frame.
    val explorer = remember(explorerRoot) { ExplorerState() }

    fun openExplorerFilter(color: Rgba? = null, recent: Boolean = false, templates: Boolean = false) {
        explorer.cancelFolderNav()
        explorer.colorFilter = color
        explorer.showRecent = recent
        explorer.showTemplates = templates
        explorer.navEpoch++
    }

    fun openExplorerRoot() {
        explorer.cancelFolderNav()
        explorer.stack.clear()
        explorer.colorFilter = null
        explorer.showRecent = false
        explorer.showTemplates = false
        explorer.navEpoch++
    }

    fun openExplorerFolder(folderUri: String?) {
        explorer.cancelFolderNav()
        explorer.navEpoch++
        if (folderUri == null) {
            explorer.stack.clear()
            explorer.colorFilter = null
            explorer.showRecent = false
            explorer.showTemplates = false
            return
        }
        val root = explorerRoot
        if (root == null) {
            explorer.pendingFolderUri = null
            explorer.openFolderFailed++
            return
        }
        explorer.pendingFolderUri = folderUri
        explorer.colorFilter = null
        explorer.showRecent = false
        explorer.showTemplates = false
        explorer.folderNavJob = scope.launch {
            val chain = withContext(Dispatchers.IO) { editor.folderChain(root, folderUri) }
            if (chain == null) {
                explorer.pendingFolderUri = null
                explorer.openFolderFailed++
            } else {
                explorer.stack.clear()
                explorer.stack.addAll(chain)
                explorer.pendingFolderUri = null
            }
        }
    }

    // A tab's Show in folder lands on the folder its file is in.
    LaunchedEffect(editor.tabs.revealFolder) {
        val folder = editor.tabs.revealFolder ?: return@LaunchedEffect
        editor.tabs.revealFolder = null
        selectView(BackstageView.HOME)
        openExplorerFolder(folder)
    }
    var renamingColor by remember { mutableStateOf<Rgba?>(null) }
    val pinsOpen = rememberSaveable { mutableStateOf(true) }
    // Colour names live in the notes folder, so pick up another device's edits whenever Home comes back.
    LaunchedEffect(editor.browseRoot, editor.tabs.homeEpoch) {
        withContext(Dispatchers.IO) {
            editor.loadColorNames()
            editor.loadNotePins()
        }
    }
    val colors = editor.colorNames.entries.sortedBy { it.value.lowercase() }.map { it.key to it.value }
    val pins = if (prefs.sidebarPinned) editor.sidebarPins else emptyList()
    val shownColors = if (prefs.sidebarColours) colors else emptyList()
    // With Trash off it leaves the sidebar, once whatever was already in it is restored or emptied.
    val trashCount = if (prefs.sidebarTrash && explorerRoot != null && (prefs.trashDays != 0 || editor.trashCount > 0)) editor.trashCount else -1
    LaunchedEffect(explorerRoot) { explorerRoot?.let { r -> withContext(Dispatchers.IO) { editor.purgeExpiredTrash(r, prefs.trashDays) } } }
    // Kept while its inputs hold, so folding the sidebar never recomposes the rail or the sidebar.
    val showRecentItem = prefs.sidebarRecent && explorerRoot != null
    val showTemplatesItem = prefs.sidebarTemplates && explorerRoot != null
    // Only whether sync needs the user, so a transfer's progress never recomposes the sidebar.
    val syncAlert by remember { com.xnotes.platform.sync.SyncEngine.state.map { it.needsYou }.distinctUntilChanged().flowOn(Dispatchers.Default) }.collectAsState(false)
    // Hidden from the sidebar, Sync still shows while something there needs the user.
    val sync = if (prefs.sidebarSync || syncAlert) syncAlert else null
    // Selection flags are lambdas read inside the individual sidebar rows: switching between
    // Browse / Home(Recent) / Templates must not recompose the whole backstage and sidebar tree.
    val nav = remember(view, shownColors, pins, trashCount, showRecentItem, showTemplatesItem, compact, prefs, sync, explorerRoot) {
        fun activePinNow(): Int {
            if (view != BackstageView.HOME || explorer.colorFilter != null || explorer.showRecent || explorer.showTemplates) return -1
            val folderDocId = explorer.stack.lastOrNull()?.first ?: return -1
            val pending = explorer.pendingFolderUri
            val pendingPin = if (pending != null) pins.indexOfFirst { it.uri == pending } else -1
            if (pendingPin >= 0) return pendingPin
            return pins.indexOfFirst { runCatching { editor.browseDocId(it.uri) }.getOrNull() == folderDocId }
        }
        SidebarNav(
            view = view,
            homeSelected = {
                view == BackstageView.HOME && explorer.pendingFolderUri == null &&
                    explorer.colorFilter == null && !explorer.showRecent && !explorer.showTemplates &&
                    activePinNow() < 0
            },
            recent = if (!showRecentItem) null else true,
            recentSelected = { view == BackstageView.HOME && explorer.showRecent },
            onRecent = { selectView(BackstageView.HOME); openExplorerFilter(recent = true) },
            templates = if (!showTemplatesItem) null else true,
            templatesSelected = { view == BackstageView.HOME && explorer.showTemplates },
            onTemplates = { selectView(BackstageView.HOME); openExplorerFilter(templates = true) },
            colors = shownColors,
            activeColor = { if (view == BackstageView.HOME) explorer.colorFilter else null },
            pins = pins,
            activePin = { activePinNow() },
            trashCount = trashCount,
            sync = sync,
            syncLive = { !editor.homeCovered },
            onHome = { selectView(BackstageView.HOME); openExplorerRoot() },
            onSelectView = selectView,
            onOpenColor = { selectView(BackstageView.HOME); openExplorerFilter(color = it) },
            onRenameColor = { renamingColor = it },
            onForgetColor = { c -> scope.launch { withContext(Dispatchers.IO) { editor.setColorName(c, null) } } },
            onOpenPin = { selectView(BackstageView.HOME); openExplorerFolder(it.uri) },
            onUnpin = { editor.unpinFolder(it.uri) },
            onOpenFile = { e -> if (compact) dismissDrawer(); calls.openFile(e.documentUri) },
            onOpenFolder = { e -> selectView(BackstageView.HOME); openExplorerFolder(e.documentUri) },
            pinsOpen = pinsOpen,
            showFiles = prefs.sidebarFiles,
            showAbout = prefs.sidebarAbout,
        )
    }
    renamingColor?.let { c -> ColorNameDialog(editor, c) { renamingColor = null } }

    // Home is the app's root, so it owns every back press while it's up (the editor sits
    // underneath in the same activity — letting the dialog dismiss would just bounce back to
    // it, and the editor's own handler would re-open Home: an endless loop). Back peels off
    // one layer at a time — drawer, Preferences, an in-progress create — and once at the bare
    // Home screen it leaves the app instead. A deeper explorer folder is popped first by the
    // explorer's own (more-nested) handler before this one ever sees the press.
    BackHandler {
        when {
            compact && drawerOpen -> dismissDrawer()
            // Preferences, About, Trash and Sync are sub-pages of Home: back lands on Home rather than leaving the app.
            view != BackstageView.HOME -> selectView(BackstageView.HOME)
            createMode != CreateMode.NONE -> createMode = CreateMode.NONE
            else -> onExitApp()
        }
    }

    if (compact) {
        Box(Modifier.fillMaxSize().background(palette.desk.toComposeColor())) {
            BackstageMain(
                Modifier.fillMaxSize(), editor, view, compact, drawerOpen, { animateClose = true; drawerOpen = true }, { selectView(BackstageView.HOME) },
                calls, createMode, { createMode = it }, onImportCodeTheme, onImportFont, onBackup, explorer, { selectView(BackstageView.PREFERENCES) },
                onCloseTabsForDeletion, { selectView(BackstageView.SYNC) },
            )
            AnimatedVisibility(
                visible = drawerOpen,
                enter = fadeIn(animationSpec = tween(SIDEBAR_ANIM_MS)),
                exit = if (animateClose) fadeOut(animationSpec = tween(SIDEBAR_ANIM_MS)) else ExitTransition.None,
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(Modifier.fillMaxSize().background(palette.materialColors.scrim.withAlpha(82).toComposeColor()).clickable { dismissDrawer() })
            }
            AnimatedVisibility(
                visible = drawerOpen,
                enter = slideInHorizontally(animationSpec = tween(SIDEBAR_ANIM_MS), initialOffsetX = { -it }),
                exit = if (animateClose) slideOutHorizontally(animationSpec = tween(SIDEBAR_ANIM_MS), targetOffsetX = { -it }) else ExitTransition.None,
            ) {
                // Flush with the screen's edge, so only its open side is rounded.
                val shape = MaterialTheme.shapes.large.copy(topStart = CornerSize(0.dp), bottomStart = CornerSize(0.dp))
                BackstageSidebar(
                    Modifier.width(DRAWER_WIDTH).background(palette.menuBg.toComposeColor(), shape).clip(shape).padding(vertical = SHEET_MARGIN),
                    editor, nav, dismissDrawer,
                )
            }
        }
    } else {
        // The sidebar width animates while the explorer gets its new room once per toggle, so
        // folding never reflows the whole file grid on every frame. Rail and width state are read
        // only in layout/measure, keeping a fold from recomposing the browser.
        val sidebar = rememberBackstageSidebarState(editor)
        Box(Modifier.fillMaxSize().background(palette.desk.toComposeColor())) {
            // A navigation surface is always on screen here, so the panes never need their own menu button.
            BackstageMain(
                Modifier.fillMaxSize().layout { measurable, constraints ->
                    val inset = (if (sidebar.railed) RAIL_WIDTH else SIDEBAR_WIDTH).roundToPx().coerceIn(0, constraints.maxWidth)
                    val w = constraints.maxWidth - inset
                    val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                    layout(constraints.maxWidth, placeable.height) { placeable.place(inset, 0) }
                },
                editor, view, compact, true, { setRailed(false) }, { selectView(BackstageView.HOME) },
                calls, createMode, { createMode = it }, onImportCodeTheme, onImportFont, onBackup, explorer, { selectView(BackstageView.PREFERENCES) },
                onCloseTabsForDeletion, { selectView(BackstageView.SYNC) },
            )
            // Both stay composed so a fold never pays to build one; only the current one is measured and placed.
            // The sheet floats over the desk with rounded corners and inset pill rows.
            Layout(
                content = {
                    BackstageRail(Modifier.width(RAIL_WIDTH - SHEET_MARGIN), editor, nav) { setRailed(false) }
                    BackstageSidebar(Modifier.width(SIDEBAR_WIDTH - SHEET_MARGIN), editor, nav) { setRailed(true) }
                },
                modifier = Modifier
                    .fillMaxHeight()
                    .layout { measurable, constraints ->
                        val w = sidebar.widthDp.dp.roundToPx().coerceIn(constraints.minWidth, constraints.maxWidth)
                        val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                        layout(w, placeable.height) { placeable.place(0, 0) }
                    }
                    .padding(start = SHEET_MARGIN, top = SHEET_MARGIN, bottom = SHEET_MARGIN)
                    .floatingBar(),
            ) { measurables, constraints ->
                // Measure both forms with fixed constraints so a fold reuses the hidden one's layout
                // instead of measuring the full sidebar tree from scratch on first open.
                val child = Constraints(maxHeight = constraints.maxHeight, minHeight = constraints.maxHeight)
                val rail = measurables[0].measure(child)
                val full = measurables[1].measure(child)
                val shown = if (sidebar.railed) rail else full
                layout(constraints.maxWidth, constraints.maxHeight) { shown.place(0, 0) }
            }
        }
    }
}

/** The sidebar fold state, kept in a stable holder so its updates invalidate layout, not composition. */
private class SidebarRailState(initialRail: Boolean) {
    var railed by mutableStateOf(initialRail)
    var widthDp by mutableStateOf((if (initialRail) RAIL_WIDTH else SIDEBAR_WIDTH).value)
}

@Composable
private fun rememberBackstageSidebarState(editor: Editor): SidebarRailState {
    val state = remember(editor) { SidebarRailState(editor.backstageRailInitial) }
    LaunchedEffect(editor) {
        var first = true
        snapshotFlow { editor.backstageRail }.collect { rail ->
            state.railed = rail
            val target = (if (rail) RAIL_WIDTH else SIDEBAR_WIDTH).value
            if (first) {
                first = false
                state.widthDp = target
            } else {
                val from = state.widthDp
                if (from != target) {
                    Animatable(from).animateTo(target, tween(SIDEBAR_ANIM_MS)) {
                        state.widthDp = value
                    }
                }
            }
        }
    }
    return state
}

/**
 * The explorer's actual folder and filter state. The sidebar and the explorer pane read the
 * same holder, so a click updates the selection and the screen in one recomposition instead of
 * syncing a delayed mirror after the fact.
 */
private class ExplorerState {
    val stack = mutableStateListOf<Pair<String, String>>()
    var colorFilter by mutableStateOf<Rgba?>(null)
    var showRecent by mutableStateOf(false)
    var showTemplates by mutableStateOf(false)
    var pendingFolderUri by mutableStateOf<String?>(null)
    var navEpoch by mutableIntStateOf(0)
    var openFolderFailed by mutableIntStateOf(0)
    var initialized by mutableStateOf(false)
    var folderNavJob: Job? = null

    fun cancelFolderNav() {
        folderNavJob?.cancel()
        folderNavJob = null
        pendingFolderUri = null
    }
}

/** What the sidebar and its rail show and do, shared so the two never drift apart. */
@Stable
private class SidebarNav(
    val view: BackstageView,
    val homeSelected: () -> Boolean,
    /** Present when Recent is shown; null leaves Recent out of the sidebar. */
    val recent: Boolean?,
    val recentSelected: () -> Boolean,
    val onRecent: () -> Unit,
    /** Present when Templates is shown; null leaves Templates out of the sidebar. */
    val templates: Boolean?,
    val templatesSelected: () -> Boolean,
    val onTemplates: () -> Unit,
    /** Named colours only, by name; unnamed ones never reach the sidebar. */
    val colors: List<Pair<Rgba, String>>,
    val activeColor: () -> Rgba?,
    val pins: List<PinnedFolder>,
    /** Index into [pins] of the folder the explorer is showing, or -1. */
    val activePin: () -> Int,
    /** How many items wait in Trash, or -1 to leave Trash out of the sidebar. */
    val trashCount: Int,
    /** Whether Sync needs the user, its red dot; null leaves Sync out of the sidebar. */
    val sync: Boolean?,
    /** Whether the sync ring moves: not under an open note, where its steps would keep the window drawing. */
    val syncLive: () -> Boolean,
    val onHome: () -> Unit,
    val onSelectView: (BackstageView) -> Unit,
    val onOpenColor: (Rgba) -> Unit,
    val onRenameColor: (Rgba) -> Unit,
    val onForgetColor: (Rgba) -> Unit,
    val onOpenPin: (PinnedFolder) -> Unit,
    val onUnpin: (PinnedFolder) -> Unit,
    val onOpenFile: (BrowseEntry) -> Unit,
    val onOpenFolder: (BrowseEntry) -> Unit,
    /** Whether the sidebar's Pinned group is unfolded; kept here so the phone drawer remembers it. */
    val pinsOpen: MutableState<Boolean>,
    val showFiles: Boolean,
    val showAbout: Boolean,
)

/** The full sidebar, drawn on the surface its caller gives it: a floating sheet on wide screens, a slide-over drawer on phones. */
@Composable
private fun BackstageSidebar(modifier: Modifier, editor: Editor, nav: SidebarNav, onCollapse: () -> Unit) {
    val palette = LocalPalette.current
    Column(modifier.fillMaxHeight().tutorialAnchor(editor, TutorialAnchor.SIDEBAR).padding(vertical = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 2.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.app_name),
                color = palette.text.toComposeColor(),
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
            Spacer(Modifier.weight(1f))
            Tooltip(stringResource(R.string.collapse_sidebar)) {
                IconButton(onClick = onCollapse) {
                    Icon(XnotesIcons.prev, stringResource(R.string.collapse_sidebar), tint = palette.text.toComposeColor(), modifier = Modifier.size(22.dp))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            nav.recent?.let { CommandState(XnotesIcons.home, stringResource(R.string.home), selected = nav.recentSelected) { nav.onRecent() } }
            nav.templates?.let { CommandState(XnotesIcons.pages, stringResource(R.string.note_templates), selected = nav.templatesSelected) { nav.onTemplates() } }
            CommandState(XnotesIcons.folder, stringResource(R.string.browse), selected = nav.homeSelected) { nav.onHome() }
            Command(XnotesIcons.link, stringResource(R.string.companion_title), selected = nav.view == BackstageView.COMPANION) { nav.onSelectView(BackstageView.COMPANION) }
            Command(XnotesIcons.graph, stringResource(R.string.graph), selected = nav.view == BackstageView.GRAPH) { nav.onSelectView(BackstageView.GRAPH) }
            Command(XnotesIcons.timeline, stringResource(R.string.task_dashboard), selected = nav.view == BackstageView.DASHBOARD) { nav.onSelectView(BackstageView.DASHBOARD) }
            if (nav.trashCount >= 0) {
                Command(XnotesIcons.trash, stringResource(R.string.trash), selected = nav.view == BackstageView.TRASH, count = nav.trashCount.takeIf { it > 0 }?.toString()) {
                    nav.onSelectView(BackstageView.TRASH)
                }
            }
            if (nav.pins.isNotEmpty()) {
                var pinsOpen by nav.pinsOpen
                Command(XnotesIcons.pin, stringResource(R.string.pinned), folded = !pinsOpen) { pinsOpen = !pinsOpen }
                if (pinsOpen) nav.pins.forEachIndexed { i, pin ->
                    key(pin.uri) {
                        PinnedCommand(pin.name, selected = { i == nav.activePin() }, onClick = { nav.onOpenPin(pin) }, onUnpin = { nav.onUnpin(pin) })
                    }
                }
            }
            if (nav.showFiles) {
                if (editor.browseRoot != null) RailDivider()
                SidebarFileTree(editor, nav.onOpenFile, nav.onOpenFolder)
            }
            if (nav.colors.isNotEmpty()) {
                SidebarLabel(stringResource(R.string.toolbar_colours))
                nav.colors.forEach { (color, name) ->
                    key(color) {
                        ColorCommand(
                            color, name, selected = { color == nav.activeColor() },
                            onClick = { nav.onOpenColor(color) }, onRename = { nav.onRenameColor(color) }, onForget = { nav.onForgetColor(color) },
                        )
                    }
                }
            }
        }
        RailDivider()
        if (nav.sync != null) {
            val selected = nav.view == BackstageView.SYNC
            Command(
                XnotesIcons.sync, stringResource(R.string.sync), selected = selected,
                mark = { tint -> SyncArrows(tint, stringResource(R.string.sync), nav.syncLive) },
                trailing = { SyncCount(rail = false, selected, nav.syncLive) },
            ) {
                nav.onSelectView(BackstageView.SYNC)
            }
        }
        Command(
            XnotesIcons.sliders, stringResource(R.string.preferences),
            selected = nav.view == BackstageView.PREFERENCES || nav.view == BackstageView.TOOLBARS,
            modifier = Modifier.tutorialAnchor(editor, TutorialAnchor.SIDEBAR_PREFS),
        ) { nav.onSelectView(BackstageView.PREFERENCES) }
        if (nav.showAbout) Command(
            XnotesIcons.info, stringResource(R.string.about),
            selected = nav.view == BackstageView.ABOUT,
            modifier = Modifier.tutorialAnchor(editor, TutorialAnchor.SIDEBAR_ABOUT),
        ) { nav.onSelectView(BackstageView.ABOUT) }
    }
}

/** The sidebar collapsed to icons on wide screens, on the same floating sheet; its menu button expands it back. */
@Composable
private fun BackstageRail(modifier: Modifier, editor: Editor, nav: SidebarNav, onExpand: () -> Unit) {
    val palette = LocalPalette.current
    Column(
        modifier.fillMaxHeight().tutorialAnchor(editor, TutorialAnchor.SIDEBAR).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Tooltip(stringResource(R.string.expand_sidebar), side = TipSide.RIGHT) {
            IconButton(onClick = onExpand, modifier = Modifier.size(48.dp)) {
                Icon(XnotesIcons.menu, stringResource(R.string.expand_sidebar), tint = palette.text.toComposeColor(), modifier = Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            nav.recent?.let { RailItemState(XnotesIcons.home, stringResource(R.string.home), selected = nav.recentSelected) { nav.onRecent() } }
            nav.templates?.let { RailItemState(XnotesIcons.pages, stringResource(R.string.note_templates), selected = nav.templatesSelected) { nav.onTemplates() } }
            RailItemState(XnotesIcons.folder, stringResource(R.string.browse), selected = nav.homeSelected) { nav.onHome() }
            RailItem(XnotesIcons.link, stringResource(R.string.companion_title), selected = nav.view == BackstageView.COMPANION) { nav.onSelectView(BackstageView.COMPANION) }
            RailItem(XnotesIcons.graph, stringResource(R.string.graph), selected = nav.view == BackstageView.GRAPH) { nav.onSelectView(BackstageView.GRAPH) }
            RailItem(XnotesIcons.timeline, stringResource(R.string.task_dashboard), selected = nav.view == BackstageView.DASHBOARD) { nav.onSelectView(BackstageView.DASHBOARD) }
            if (nav.trashCount >= 0) RailItem(XnotesIcons.trash, stringResource(R.string.trash), selected = nav.view == BackstageView.TRASH) { nav.onSelectView(BackstageView.TRASH) }
            if (nav.pins.isNotEmpty()) Spacer(Modifier.height(8.dp))
            nav.pins.forEachIndexed { i, pin ->
                key(pin.uri) {
                    var menuOpen by remember { mutableStateOf(false) }
                    Box {
                        RailItemState(XnotesIcons.folder, pin.name, selected = { i == nav.activePin() }, labelled = true, onLongClick = { menuOpen = true }) { nav.onOpenPin(pin) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.unpin_from_sidebar)) }, onClick = { menuOpen = false; nav.onUnpin(pin) })
                        }
                    }
                }
            }
        }
        if (nav.sync != null) {
            val selected = nav.view == BackstageView.SYNC
            val label = stringResource(R.string.sync)
            RailItem(XnotesIcons.sync, label, selected = selected, mark = { tint ->
                SyncArrows(tint, label, nav.syncLive)
                SyncCount(rail = true, selected, nav.syncLive, Modifier.align(Alignment.TopStart).offset(x = 31.dp, y = 2.dp))
            }) { nav.onSelectView(BackstageView.SYNC) }
        }
        Box(Modifier.tutorialAnchor(editor, TutorialAnchor.SIDEBAR_PREFS)) {
            RailItem(XnotesIcons.sliders, stringResource(R.string.preferences), selected = nav.view == BackstageView.PREFERENCES || nav.view == BackstageView.TOOLBARS) { nav.onSelectView(BackstageView.PREFERENCES) }
        }
        if (nav.showAbout) Box(Modifier.tutorialAnchor(editor, TutorialAnchor.SIDEBAR_ABOUT)) {
            RailItem(XnotesIcons.info, stringResource(R.string.about), selected = nav.view == BackstageView.ABOUT) { nav.onSelectView(BackstageView.ABOUT) }
        }
    }
}

/** The main pane (the explorer, or Preferences); shows a hamburger when the sidebar is hidden. */
@Composable
private fun BackstageMain(
    modifier: Modifier,
    editor: Editor,
    view: BackstageView,
    compact: Boolean,
    sidebarOpen: Boolean,
    onShowSidebar: () -> Unit,
    onBackToHome: () -> Unit,
    calls: ExplorerCalls,
    createMode: CreateMode,
    onCreateMode: (CreateMode) -> Unit,
    onImportCodeTheme: () -> Unit,
    onImportFont: () -> Unit,
    onBackup: (Boolean) -> Unit,
    explorer: ExplorerState,
    onOpenPreferences: () -> Unit,
    onCloseTabsForDeletion: (List<String>) -> Unit = {},
    onOpenSync: () -> Unit = {},
) {
    val palette = LocalPalette.current
    Column(modifier) {
        // About's slim top bar (constant height so toggling the sidebar never shifts it) holds the
        // same leading control as Home/Preferences: a Back arrow to Home on compact, else a hamburger.
        if (view == BackstageView.ABOUT) {
            Box(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 6.dp, end = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (compact) {
                    Tooltip(stringResource(R.string.back_to_home)) {
                        IconButton(onClick = onBackToHome) {
                            Icon(XnotesIcons.prev, stringResource(R.string.back_to_home), tint = palette.text.toComposeColor(), modifier = Modifier.size(24.dp))
                        }
                    }
                } else if (!sidebarOpen) {
                    Tooltip(stringResource(R.string.show_sidebar)) {
                        IconButton(onClick = onShowSidebar) {
                            Icon(XnotesIcons.menu, stringResource(R.string.show_sidebar), tint = palette.text.toComposeColor(), modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(start = PANE_GUTTER, end = PANE_GUTTER, top = 4.dp, bottom = 12.dp)) {
            when (view) {
                BackstageView.HOME -> HomePane(editor, calls, createMode, onCreateMode, sidebarOpen, onShowSidebar, explorer)
                BackstageView.GRAPH -> GraphPane(editor, sidebarOpen, onShowSidebar, onBackToHome, calls.openFile)
                BackstageView.DASHBOARD -> TaskDashboardPane(editor, sidebarOpen, onShowSidebar, onOpenNote = calls.openFile)
                BackstageView.COMPANION -> CompanionPane(editor)
                BackstageView.PREFERENCES, BackstageView.TOOLBARS -> PreferencesPane(editor, compact, sidebarOpen, onShowSidebar, onBackToHome, onImportCodeTheme, onImportFont, onBackup, onOpenSync = onOpenSync, openToolbarEditor = view == BackstageView.TOOLBARS)
                BackstageView.TRASH -> TrashPane(editor, sidebarOpen, onShowSidebar, onOpenPreferences, onCloseTabsForDeletion)
                BackstageView.SYNC -> SyncPane(editor, sidebarOpen, onShowSidebar, live = !editor.homeCovered)
                BackstageView.ABOUT -> AboutPane(editor, onOpenPreferences)
            }
        }
    }
}

// --- left rail ---

private val ROW_INSET = 8.dp

/** A sidebar row; [folded] adds a chevron for a group that unfolds in place. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.sidebarRow(selected: Boolean): Modifier {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.large.nested(ROW_INSET, LocalDensity.current)
    // Fast fade of the selection pill only; no gradient or ripple-driven relayout.
    val fill by animateColorAsState(
        targetValue = if (selected) palette.selectionBackground.toComposeColor() else Color.Transparent,
        animationSpec = tween(120),
        label = "sidebarRowBg",
    )
    return fillMaxWidth()
        .padding(horizontal = ROW_INSET, vertical = 2.dp)
        .height(44.dp)
        .clip(shape)
        .background(fill)
}

/** Content padding inside a sidebar row's pill, wider on the text side (see the menus' rows). */
private val SIDEBAR_ROW_PADDING = PaddingValues(start = 12.dp, end = 16.dp)

/** [Command] whose selected flag is read in this child scope, isolating state reads from the sidebar column. */
@Composable
private fun CommandState(
    icon: ImageVector,
    label: String,
    selected: () -> Boolean,
    onClick: () -> Unit,
) {
    Command(icon, label, selected = selected(), onClick = onClick)
}

/** [RailItem] with an isolated selected-state read. */
@Composable
private fun RailItemState(
    icon: ImageVector,
    label: String,
    selected: () -> Boolean,
    labelled: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    RailItem(icon, label, selected = selected(), labelled = labelled, onLongClick = onLongClick, onClick = onClick)
}

@Composable
private fun Command(
    icon: ImageVector,
    label: String,
    selected: Boolean = false,
    count: String? = null,
    folded: Boolean? = null,
    onLongClick: (() -> Unit)? = null,
    mark: (@Composable (tint: Color) -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val tint by animateColorAsState(
        targetValue = (if (selected) palette.selectionForeground else palette.accent).toComposeColor(),
        animationSpec = tween(120),
        label = "sidebarIconInk",
    )
    val labelInk by animateColorAsState(
        targetValue = (if (selected) palette.selectionForeground else palette.text).toComposeColor(),
        animationSpec = tween(120),
        label = "sidebarLabelInk",
    )
    Row(
        modifier
            .sidebarRow(selected)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(SIDEBAR_ROW_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (mark != null) mark(tint) else Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Text(
            label,
            color = labelInk,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
        if (count != null) Text(count, color = palette.textDim.toComposeColor(), fontSize = 13.sp)
        if (folded != null) {
            Icon(
                XnotesIcons.chevronDown, null, tint = palette.textDim.toComposeColor(),
                modifier = Modifier.size(18.dp).rotate(if (folded) -90f else 0f),
            )
        }
    }
}

/** What the Sync entry tells: how many questions wait, whether sync stopped, and how many notes are left to move. */
private data class SyncTally(val asked: Int, val stopped: Boolean, val left: Int)

private fun tallyOf(s: com.xnotes.platform.sync.SyncEngine.State) = SyncTally(
    s.questions.distinctBy { com.xnotes.core.sync.SyncPaths.key(it.path) }.size,
    s.trouble != null,
    if (s.transfers.isEmpty()) 0 else maxOf(s.queue.size, s.transfers.size),
)

/** The engine's tally, read by the Sync entry's own pieces so a transfer redraws them and nothing around; still under a note. */
@Composable
private fun rememberSyncTally(live: () -> Boolean): SyncTally {
    val on = live()
    val tally by remember(on) {
        if (!on) emptyFlow() else com.xnotes.platform.sync.SyncEngine.state.map(::tallyOf).distinctUntilChanged().heldWhileMoving { it.left > 0 }.flowOn(Dispatchers.Default)
    }.collectAsState(tallyOf(com.xnotes.platform.sync.SyncEngine.state.value))
    return tally
}

/** The Sync entry's arrows, turning while notes move. */
@Composable
private fun SyncArrows(tint: Color, label: String, live: () -> Boolean) {
    val turning = live() && rememberSyncTally(live).left > 0
    val angle = if (turning) {
        rememberInfiniteTransition(label = "syncTurn").animateFloat(0f, 360f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "syncAngle")
    } else null
    Icon(XnotesIcons.sync, label, tint = tint, modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = angle?.value ?: 0f })
}

/** The Sync entry's badge: the questions waiting in red, a red ! when sync stopped, else the notes left while they move. */
@Composable
private fun SyncCount(rail: Boolean, selected: Boolean, live: () -> Boolean, modifier: Modifier = Modifier) {
    val t = rememberSyncTally(live)
    val palette = LocalPalette.current
    val danger = palette.danger.toComposeColor()
    val onDanger = palette.materialColors.onError.toComposeColor()
    val shown = { n: Int -> if (n > 99) "99+" else "$n" }
    val (text, said) = when {
        t.asked > 0 -> shown(t.asked) to pluralStringResource(R.plurals.sync_last_asked, t.asked, t.asked)
        t.stopped -> "!" to stringResource(R.string.sync_state_stopped)
        t.left > 0 -> shown(t.left) to pluralStringResource(R.plurals.sync_moving_left, t.left, t.left)
        else -> return
    }
    val red = t.asked > 0 || t.stopped
    val fill = if (red) danger else (if (selected) palette.selectionForeground else palette.accent).toComposeColor()
    val ink = if (red) onDanger else (if (selected) palette.selectionBackground else palette.onAccent).toComposeColor()
    val height = if (rail) 16.dp else 20.dp
    Box(
        modifier.height(height).widthIn(min = height).clip(CircleShape).background(fill)
            .padding(horizontal = if (rail) 4.dp else 6.dp).semantics { contentDescription = said },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = ink, fontSize = if (rail) 11.sp else 12.sp, lineHeight = if (rail) 11.sp else 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** One rail destination: an icon in a pill that fills when selected. Only [labelled] ones show their name beneath; the rest name themselves in a tip. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RailItem(
    icon: ImageVector,
    label: String,
    selected: Boolean = false,
    labelled: Boolean = false,
    mark: (@Composable BoxScope.(tint: Color) -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val pill = MaterialTheme.shapes.large
    val item = @Composable {
        Column(
            Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(top = if (labelled) 6.dp else 8.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Painted, not clipped, so a badge in [mark] may run past the pill.
            Box(
                Modifier.size(width = 56.dp, height = 32.dp)
                    .background(if (selected) palette.selectionBackground.toComposeColor() else Color.Transparent, pill),
                contentAlignment = Alignment.Center,
            ) {
                val tint = (if (selected) palette.selectionForeground else palette.accent).toComposeColor()
                if (mark != null) mark(tint) else Icon(icon, if (labelled) null else label, tint = tint, modifier = Modifier.size(20.dp))
            }
            if (labelled) {
                Spacer(Modifier.height(4.dp))
                Text(
                    label,
                    color = palette.text.toComposeColor(),
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
    if (labelled) item() else Tooltip(label, side = TipSide.RIGHT) { item() }
}

/** A small caption over a group of sidebar rows. */
@Composable
private fun SidebarLabel(text: String) {
    Text(
        text,
        color = LocalPalette.current.textDim.toComposeColor(),
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp,
        modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp),
    )
}

/** A named colour in the sidebar: shows everything carrying it; long-press to rename or forget the name. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColorCommand(color: Rgba, name: String, selected: () -> Boolean, onClick: () -> Unit, onRename: () -> Unit, onForget: () -> Unit) {
    val palette = LocalPalette.current
    val isSelected = selected()
    val nameInk by animateColorAsState(
        targetValue = (if (isSelected) palette.selectionForeground else palette.text).toComposeColor(),
        animationSpec = tween(120),
        label = "colorRowInk",
    )
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .sidebarRow(isSelected)
                .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true })
                .padding(SIDEBAR_ROW_PADDING),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(codeOutline(color, palette.isDark).toComposeColor()))
            }
            Spacer(Modifier.width(14.dp))
            Text(
                name,
                color = nameInk,
                fontSize = 15.sp,
                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = { menuOpen = false; onRename() })
            DropdownMenuItem(text = { Text(stringResource(R.string.remove_name)) }, onClick = { menuOpen = false; onForget() })
        }
    }
}

/** Names a colour for every folder; a blank name forgets it, which also drops it from the sidebar. */
@Composable
internal fun ColorNameDialog(editor: Editor, color: Rgba, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    NameDialog(
        title = stringResource(R.string.name_this_colour),
        initial = editor.colorNames[color].orEmpty(),
        confirmLabel = stringResource(R.string.save),
        placeholder = stringResource(R.string.colour_name_placeholder),
        allowEmpty = true,
        onConfirm = { name -> scope.launch { withContext(Dispatchers.IO) { editor.setColorName(color, name) }; onDone() } },
        onDismiss = onDone,
        onRemove = if (editor.colorNames[color] == null) null else {
            { scope.launch { withContext(Dispatchers.IO) { editor.setColorName(color, null) }; onDone() } }
        },
    )
}

/** A pinned folder in the sidebar; long-press offers to unpin it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PinnedCommand(label: String, selected: () -> Boolean, onClick: () -> Unit, onUnpin: () -> Unit) {
    val palette = LocalPalette.current
    val isSelected = selected()
    val iconTint by animateColorAsState(
        targetValue = (if (isSelected) palette.selectionForeground else palette.accent).toComposeColor(),
        animationSpec = tween(120),
        label = "pinIcon",
    )
    val labelInk by animateColorAsState(
        targetValue = (if (isSelected) palette.selectionForeground else palette.text).toComposeColor(),
        animationSpec = tween(120),
        label = "pinInk",
    )
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .sidebarRow(isSelected)
                .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true })
                .padding(SIDEBAR_ROW_PADDING),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(XnotesIcons.folder, null, tint = iconTint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(14.dp))
            Text(
                label,
                color = labelInk,
                fontSize = 15.sp,
                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.unpin_from_sidebar)) }, onClick = { menuOpen = false; onUnpin() })
        }
    }
}

@Composable
private fun RailDivider() {
    HorizontalDivider(color = LocalPalette.current.border.toComposeColor(), modifier = Modifier.padding(horizontal = ROW_INSET, vertical = 8.dp))
}

/** One row of the explorer's "Sort by" menu: a check and direction arrow mark the active field. */
@Composable
private fun SortOption(
    label: String,
    key: ExplorerSortKey,
    activeKey: ExplorerSortKey,
    descending: Boolean,
    onPick: (ExplorerSortKey, Boolean) -> Unit,
) {
    val active = key == activeKey
    ChoiceMenuItem(
        active,
        onClick = { if (active) onPick(key, !descending) else onPick(key, key != ExplorerSortKey.NAME) },
        trailingIcon = if (active) {
            { fg ->
                Icon(
                    if (descending) XnotesIcons.arrowDown else XnotesIcons.arrowUp,
                    if (descending) stringResource(R.string.sort_descending) else stringResource(R.string.sort_ascending),
                    tint = fg,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else null,
    ) { fg -> Text(label, color = fg) }
}

// --- home pane: the folder explorer ---

/** The things the explorer can add to the current folder; shared by the quick-create button and the ⋮ menu. */
@Composable
private fun NewItemMenuItems(
    onClose: () -> Unit,
    onCreateMode: (CreateMode) -> Unit,
    onImportPdf: () -> Unit,
    onImportEncrypted: () -> Unit,
    onTraceScan: () -> Unit = {},
    onTraceCamera: () -> Unit = {},
    folders: Boolean = true,
) {
    val tint = LocalPalette.current.text.toComposeColor()
    // Taller than a default menu row (the explorer's primary create affordance), but only as wide
    // as the longest label plus a margin. The end padding is the larger of the two on purpose: the
    // icons carry ~1dp of their own inset, so an equal split reads as tight on the text side.
    val row = Modifier.height(52.dp)
    val pad = PaddingValues(start = 14.dp, end = 18.dp)
    val tutorial = LocalTutorialEditor.current
    @Composable
    fun item(icon: ImageVector, label: String, allowInTutorial: Boolean = false, onPick: () -> Unit) = DropdownMenuItem(
        text = { Text(label, fontSize = 16.sp) },
        leadingIcon = { Icon(icon, null, tint = tint, modifier = Modifier.size(21.dp)) },
        onClick = {
            onClose()
            val step = tutorial?.takeIf { it.tutorialOpen }?.tutorialStep
            if (step != null && !(step == TutorialStep.HOME_ENCRYPTED_FOLDER && allowInTutorial)) return@DropdownMenuItem
            onPick()
        },
        modifier = row,
        contentPadding = pad,
    )
    item(XnotesIcons.edit, stringResource(R.string.new_note_menu)) { onCreateMode(CreateMode.FILE) }
    item(XnotesIcons.canvas, stringResource(R.string.new_canvas_menu)) { onCreateMode(CreateMode.CANVAS) }
    item(XnotesIcons.brush, stringResource(R.string.new_painting_menu)) { onCreateMode(CreateMode.PAINT) }
    item(XnotesIcons.pages, stringResource(R.string.use_template)) { onCreateMode(CreateMode.TEMPLATE) }
    item(XnotesIcons.importDoc, stringResource(R.string.import_file)) { onImportPdf() }
    item(XnotesIcons.traceScan, stringResource(R.string.trace_scan_menu)) { onTraceScan() }
    item(XnotesIcons.camera, stringResource(R.string.trace_from_camera)) { onTraceCamera() }
    if (folders) {
        item(XnotesIcons.newFolder, stringResource(R.string.new_folder_menu)) { onCreateMode(CreateMode.FOLDER) }
        item(XnotesIcons.lock, stringResource(R.string.new_encrypted_folder_menu), allowInTutorial = true) { onCreateMode(CreateMode.ENCRYPTED_FOLDER) }
        item(XnotesIcons.lock, stringResource(R.string.import_encrypted_menu)) { onImportEncrypted() }
    }
}

/** What the explorer hands back to the activity: opening, sharing and exporting files it can't do itself. */
private class ExplorerCalls(
    val openFile: (String) -> Unit,
    val pickRoot: () -> Unit,
    val importPdf: () -> Unit,
    val shareFile: (String) -> Unit,
    val shareFiles: (List<String>) -> Unit,
    val saveCopyFile: (String) -> Unit,
    val exportFilePdf: (String) -> Unit,
    val exportFileSdocx: (String) -> Unit = {},
    val exportFileLatex: (String) -> Unit = {},
    val exportFileMarkdown: (String) -> Unit = {},
    val openSplit: (String, String) -> Unit,
    /** Opens a file beside the note last open, or null when there is none to pair it with. */
    val openBeside: (String) -> (() -> Unit)?,
    /** Exports picked items as PDFs, zipped under the given name; the callback runs once a destination is chosen. */
    val exportPdfs: (List<BrowseEntry>, String, () -> Unit) -> Unit,
    /** Picks a file and appends it to the note at this URI. */
    val importInto: (String) -> Unit,
    val importTemplate: () -> Unit,
    val templateFromImage: (com.xnotes.core.template.TemplateKind) -> Unit,
    /** Picks a scan/photo/PDF to trace into editable strokes. */
    val traceScan: () -> Unit = {},
    /** Shoots a photo to scan (corners + filters) and optionally trace. */
    val traceCamera: () -> Unit = {},
    /** Opens a created/opened painting in the standalone pixel editor. */
    val openPainting: (String, String) -> Unit = { _, _ -> },
    /** Close tabs at or under these document URIs before the files are deleted/trashed. */
    val closeTabsForDeletion: (List<String>) -> Unit = {},
)

@Composable
private fun HomePane(
    editor: Editor,
    calls: ExplorerCalls,
    createMode: CreateMode,
    onCreateMode: (CreateMode) -> Unit,
    sidebarOpen: Boolean,
    onShowSidebar: () -> Unit,
    explorer: ExplorerState,
) {
    val palette = LocalPalette.current
    val focusManager = LocalFocusManager.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    // A tap on empty space anywhere in the pane drops focus from the search field, dismissing it
    // (children like tiles and buttons consume their own taps, so this only fires "outside").
    // A swipe right brings in the sidebar; scrolling children claim their own horizontal drags first.
    Box(
        Modifier.fillMaxSize().background(palette.desk.toComposeColor())
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } }
            .pointerInput(onShowSidebar) {
                val trigger = SIDEBAR_SWIPE.toPx()
                var dragged = 0f
                detectHorizontalDragGestures(onDragStart = { dragged = 0f }) { change, dx ->
                    change.consume()
                    dragged += dx
                    if (dragged > trigger) {
                        dragged = Float.NEGATIVE_INFINITY
                        onShowSidebar()
                    }
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            // Pulling down from the top lists the folder again, picking up files changed elsewhere.
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    refreshing = true
                    scope.launch {
                        editor.relistTree()
                        refreshing = false
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                ExplorerSection(editor, calls, createMode, onCreateMode, sidebarOpen, onShowSidebar, explorer)
            }
        }
    }
}

/** The explorer's quick-create button, the ⋮ menu's New block; while items are picked it stretches into an Export PDF pill. */
@Composable
private fun CreateButton(
    exporting: Boolean,
    onCreateMode: (CreateMode) -> Unit,
    onImportPdf: () -> Unit,
    onImportEncrypted: () -> Unit,
    onTraceScan: () -> Unit,
    onTraceCamera: () -> Unit,
    onExport: () -> Unit,
    modifier: Modifier = Modifier,
    folders: Boolean = true,
) {
    val palette = LocalPalette.current
    val tutorial = LocalTutorialEditor.current
    var menuOpen by remember { mutableStateOf(false) }
    // The tour opens the create menu for the encrypted-folder stop and closes it on every other stop.
    LaunchedEffect(tutorial?.tutorialOpen, tutorial?.tutorialStep) {
        if (tutorial?.tutorialOpen == true) {
            menuOpen = tutorial.tutorialStep == TutorialStep.HOME_ENCRYPTED_FOLDER
        } else if (menuOpen) {
            menuOpen = false
        }
    }
    val createLabel = stringResource(R.string.create_new)
    val exportLabel = stringResource(R.string.export_pdf_action)
    Box(modifier) {
        // One button throughout, so the pill grows out of the circle instead of replacing it.
        Tooltip(if (exporting) exportLabel else createLabel) {
            ExtendedFloatingActionButton(
                text = { Text(exportLabel) },
                icon = {
                    Icon(if (exporting) XnotesIcons.pdfFile else XnotesIcons.edit, if (exporting) exportLabel else createLabel, Modifier.size(24.dp))
                },
                onClick = { if (exporting) onExport() else menuOpen = true },
                expanded = exporting,
                shape = MaterialTheme.shapes.large,
                containerColor = palette.accent.toComposeColor(),
                contentColor = palette.onAccent.toComposeColor(),
            )
        }
        val tutorialOpen = tutorial?.tutorialOpen == true
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            properties = androidx.compose.ui.window.PopupProperties(
                focusable = !tutorialOpen,
                dismissOnBackPress = !tutorialOpen,
                dismissOnClickOutside = !tutorialOpen,
            ),
        ) {
            NewItemMenuItems({ menuOpen = false }, onCreateMode, onImportPdf, onImportEncrypted, onTraceScan, onTraceCamera, folders)
        }
    }
}

// --- explorer section ---

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ExplorerSection(
    editor: Editor,
    calls: ExplorerCalls,
    createMode: CreateMode,
    onCreateMode: (CreateMode) -> Unit,
    sidebarOpen: Boolean,
    onShowSidebar: () -> Unit,
    explorer: ExplorerState,
) {
    val palette = LocalPalette.current
    val root = editor.browseRoot
    if (root == null) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!sidebarOpen) {
                    Tooltip(stringResource(R.string.show_sidebar)) {
                        IconButton(onClick = onShowSidebar) {
                            Icon(XnotesIcons.menu, stringResource(R.string.show_sidebar), tint = palette.text.toComposeColor(), modifier = Modifier.size(24.dp))
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    Text("Notes", color = palette.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 19.sp)
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.weight(1f))
                EmptyIllustration(EmptyArt.PAGES)
                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.choose_folder_hint), color = palette.textDim.toComposeColor(), fontSize = 14.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PrimaryButton(XnotesIcons.folder, stringResource(R.string.choose_folder), Modifier.fillMaxHeight(), calls.pickRoot)
                    PrimaryButton(XnotesIcons.database, stringResource(R.string.use_app_storage), Modifier.fillMaxHeight()) { editor.useInternalStorage() }
                }
                Spacer(Modifier.weight(1f))
            }
        }
        return
    }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val words = rememberExplorerWords()
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val compactScreen = screenWidthDp < COMPACT_WIDTH_DP
    // The pane's width with the rail beside it (a compact screen's drawer covers it instead), so folding the sidebar never reflows the gallery.
    val railedWidth = screenWidthDp.dp - (if (compactScreen) 0.dp else RAIL_WIDTH) - PANE_GUTTER * 2
    val prefs = remember(editor.prefsVersion) { editor.preferences }
    val rootDocId = remember(root) { editor.browseRootDocId(root) }
    val stack = explorer.stack
    val currentDocId = if (stack.isEmpty()) rootDocId else stack.last().first
    var refreshKey by remember(root) { mutableIntStateOf(0) }
    var fieldError by remember(root) { mutableStateOf<String?>(null) }
    var renaming by remember(root) { mutableStateOf<BrowseEntry?>(null) }
    val selection = remember(root) { mutableStateListOf<BrowseEntry>() }
    // Notes picked for Merge, in pick order, while its review dialog is up.
    var merging by remember(root) { mutableStateOf<List<BrowseEntry>?>(null) }
    merging?.let { picked ->
        MergeDialog(picked, onDismiss = { merging = null }) { order, name ->
            merging = null
            editor.mergeNotes(order.map { it.documentUri }, name) { made ->
                if (made == null) return@mergeNotes
                selection.clear()
                refreshKey++
                editor.say(
                    context.getString(R.string.merged_into, com.xnotes.core.util.DocumentKind.stripSuffix(made.name)),
                    context.getString(R.string.open) to { calls.openFile(made.uri) },
                )
            }
        }
    }
    var clipboard by remember(root) { mutableStateOf<ClipItem?>(null) }
    var pendingDelete by remember(root) { mutableStateOf<List<BrowseEntry>?>(null) }
    var moving by remember(root) { mutableStateOf<List<BrowseEntry>?>(null) }
    var previewing by remember(root) { mutableStateOf<BrowseEntry?>(null) }
    var inspecting by remember(root) { mutableStateOf<BrowseEntry?>(null) }
    var editingMeta by remember(root) { mutableStateOf<BrowseEntry?>(null) }
    var llmAbstracting by remember(root) { mutableStateOf<BrowseEntry?>(null) }
    var llmAbstractCancel by remember(root) { mutableStateOf<java.util.concurrent.atomic.AtomicBoolean?>(null) }
    var pgpExport by remember(root) { mutableStateOf<BrowseEntry?>(null) }
    var pgpImport by remember(root) { mutableStateOf<ByteArray?>(null) }
    var pgpBusy by remember(root) { mutableStateOf(false) }
    var askUnlock by remember(root) { mutableStateOf(false) }
    var lockVaultRequest by remember(root, currentDocId) { mutableStateOf<String?>(null) }
    var vaultBusy by remember(root) { mutableStateOf(false) }
    // The tour opens the real vault dialog for its dialog stop and closes it when that stop ends.
    val tutorialEditor = LocalTutorialEditor.current
    var tutorialVaultDriven by remember { mutableStateOf(false) }
    LaunchedEffect(tutorialEditor?.tutorialOpen, tutorialEditor?.tutorialStep, createMode, vaultBusy) {
        val open = tutorialEditor?.tutorialOpen == true
        val step = tutorialEditor?.tutorialStep
        if (open && step == TutorialStep.HOME_ENCRYPTED_FOLDER && createMode == CreateMode.ENCRYPTED_FOLDER && !tutorialVaultDriven) {
            tutorialVaultDriven = true
            tutorialEditor.tutorialStep = TutorialStep.HOME_ENCRYPTED_FOLDER_DIALOG
        } else if (open && step == TutorialStep.HOME_ENCRYPTED_FOLDER_DIALOG) {
            if (createMode == CreateMode.NONE && !vaultBusy) {
                tutorialVaultDriven = true
                onCreateMode(CreateMode.ENCRYPTED_FOLDER)
            }
        } else if (tutorialVaultDriven && createMode == CreateMode.ENCRYPTED_FOLDER) {
            onCreateMode(CreateMode.NONE)
            tutorialVaultDriven = false
        } else if (!open && tutorialVaultDriven) {
            if (createMode == CreateMode.ENCRYPTED_FOLDER) onCreateMode(CreateMode.NONE)
            tutorialVaultDriven = false
        }
    }
    val vaultEpoch = com.xnotes.crypto.VaultSession.epoch
    // Per-folder vault + listing state, reset on navigation: a stale folder's list or gate
    // can never paint under the new breadcrumb (the empty-with-create-buttons flash). The
    // memory cache seeds each folder instantly; provider IO then refreshes it in place.
    val vaultSeed = remember(root, currentDocId) { editor.cachedVaultId(root, currentDocId) }
    var vaultFolderId by remember(root, currentDocId) { mutableStateOf(vaultSeed.second) }
    var vaultResolved by remember(root, currentDocId) { mutableStateOf(vaultSeed.first == Editor.VaultResolution.RESOLVED) }
    val showCounts = prefs.showFolderCounts
    val seeded = remember(root, currentDocId) { editor.cachedChildren(root, currentDocId) }
    // Only seed cached folder rows when their counts are cached too: names and counts paint in
    // the same frame instead of a date/count popping in several seconds later. Prefetching warms
    // both, so cached navigation is still instantaneous.
    val seededReady = remember(root, currentDocId, seeded, showCounts) {
        seeded == null || !showCounts || seeded.filter { it.isDir && !it.cloud }.all { editor.cachedFolderCount(it) != null }
    }
    var folderEntries by remember(root, currentDocId) { mutableStateOf(if (seededReady) seeded else null) }
    var navLoaded by remember(root, currentDocId) { mutableStateOf(false) }
    var countsVersion by remember(root) { mutableIntStateOf(0) }
    val showCountsNow = rememberUpdatedState(showCounts)
    // First load for this folder: resolve the vault, refresh the listing and warm folder counts
    // together, so rows and their item counts publish in one frame.
    LaunchedEffect(root, currentDocId) {
        editor.cancelStaleTiles() // tiles queued for the folder just left abort before heavy work
        val vault = async(Dispatchers.IO) { editor.vaultHere(root, currentDocId) }
        val fresh = withContext(Dispatchers.IO) {
            val list = editor.browseChildren(root, currentDocId)
            if (showCountsNow.value) runCatching { editor.warmFolderCounts(root, list) }
            list
        }
        if (!isActive) return@LaunchedEffect
        countsVersion++
        folderEntries = fresh
        vaultFolderId = vault.await()
        vaultResolved = true
        navLoaded = true
    }
    // Quiet in-place refresh for the same folder (create/rename/return from editor/...):
    // the old list stays up until the fresh one lands, so nothing flashes.
    LaunchedEffect(root, currentDocId, refreshKey, editor.noteOpen, editor.treeVersion) {
        if (!navLoaded) return@LaunchedEffect
        val fresh = withContext(Dispatchers.IO) {
            val list = editor.browseChildren(root, currentDocId)
            if (showCountsNow.value) runCatching { editor.warmFolderCounts(root, list) }
            list
        }
        if (isActive) {
            countsVersion++
            folderEntries = fresh
        }
    }
    // Vault revalidation that never hides the gate (lock/unlock): the current gate stays
    // up while the new answer is read.
    LaunchedEffect(root, currentDocId, vaultEpoch) {
        if (!navLoaded) return@LaunchedEffect
        val v = withContext(Dispatchers.IO) { editor.vaultHere(root, currentDocId) }
        if (isActive) {
            vaultFolderId = v
            vaultResolved = true
        }
    }
    // A locked encrypted folder shows a password gate instead of any files or create actions.
    // Unknown until resolved: while the gate is unknown the body shows loading, never content.
    val vaultLocked = vaultResolved && vaultFolderId != null && !editor.vaultUnlocked(vaultFolderId!!)
    val importEncrypted = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            pgpImport = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            }
        }
    }
    var pendingPgp by remember(root) { mutableStateOf<ByteArray?>(null) }
    val savePgp = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pgp-encrypted")) { uri ->
        val bytes = pendingPgp
        pendingPgp = null
        if (uri != null && bytes != null) {
            scope.launch(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } }
                bytes.fill(0)
            }
        } else {
            bytes?.fill(0)
        }
    }
    var opError by remember(root) { mutableStateOf<String?>(null) }
    var query by remember(root) { mutableStateOf("") }
    var kindFilter by remember(root) { mutableStateOf<EntryKind?>(null) }
    var includeSubfolders by remember(root) { mutableStateOf(true) }
    var timelineMonth by remember(root) { mutableStateOf<YearMonth?>(null) }
    var columnsPick by remember(root) { mutableStateOf<BrowseEntry?>(null) }
    var namingColor by remember(root) { mutableStateOf<Rgba?>(null) }
    var converting by remember(root) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var metaTick by remember(root) { mutableIntStateOf(0) }
    fun clearUp() { selection.clear(); opError = null; columnsPick = null }
    // A sidebar pick clears transient explorer UI; the destination itself already lives in [explorer].
    LaunchedEffect(explorer.navEpoch) {
        selection.clear()
        columnsPick = null
        query = ""
        opError = null
    }
    LaunchedEffect(explorer.openFolderFailed) {
        if (explorer.openFolderFailed > 0) opError = context.getString(R.string.err_open_folder)
    }
    LaunchedEffect(query) {
        if (query.isNotBlank()) {
            explorer.colorFilter = null
            explorer.showRecent = false
            explorer.showTemplates = false
        }
    }
    // Home opens on the folder last shown when set to; until that's settled, nothing is saved over it.
    var settled by remember(root) { mutableStateOf(false) }
    LaunchedEffect(root) {
        if (!explorer.initialized) {
            val last = editor.lastFolder
            val startEpoch = explorer.navEpoch
            if (prefs.homeOpensTo == "last" && startEpoch == 0 && last != null && stack.isEmpty()) {
                withContext(Dispatchers.IO) { editor.folderChain(root, last) }?.let { chain ->
                    if (explorer.navEpoch == 0 && stack.isEmpty()) stack.addAll(chain)
                }
            }
            explorer.initialized = true
        }
        settled = true
    }
    LaunchedEffect(currentDocId, settled) {
        if (settled) editor.setLastFolder(if (stack.isEmpty()) null else android.provider.DocumentsContract.buildDocumentUriUsingTree(android.net.Uri.parse(root), currentDocId).toString())
    }
    // Changing folders drops a stale query so it can't carry into a folder the user just opened.
    LaunchedEffect(currentDocId) { query = "" }
    // Inside a subfolder, back climbs one level out (this sits below the Backstage's root
    // handler, so it's consulted first and only fires while there's a folder to leave).
    BackHandler(enabled = stack.isNotEmpty() && explorer.colorFilter == null) {
        explorer.cancelFolderNav()
        stack.removeAt(stack.lastIndex)
        clearUp()
    }
    BackHandler(enabled = explorer.colorFilter != null) {
        explorer.cancelFolderNav()
        explorer.colorFilter = null
        selection.clear()
    }
    BackHandler(enabled = explorer.showRecent) {
        explorer.cancelFolderNav()
        explorer.showRecent = false
        selection.clear()
    }
    BackHandler(enabled = explorer.showTemplates) {
        explorer.cancelFolderNav()
        explorer.showTemplates = false
        selection.clear()
    }
    if (explorer.pendingFolderUri != null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(stringResource(R.string.loading))
        }
        return
    }

    val folderKey = editor.folderKey(root, currentDocId)
    val view = editor.viewFor(folderKey)
    val setView: (ExplorerView) -> Unit = { editor.setView(folderKey, it) }
    val setViewNow = rememberUpdatedState(setView)
    val searching = query.isNotBlank()
    val flat = searching || explorer.colorFilter != null || explorer.showRecent || explorer.showTemplates
    val layout = when {
        flat && (view.layout == ExplorerLayout.COLUMNS || view.layout == ExplorerLayout.TIMELINE) -> ExplorerLayout.GRID
        compactScreen && view.layout == ExplorerLayout.COLUMNS -> ExplorerLayout.LIST
        else -> view.layout
    }
    val switcherLayouts = prefs.switcherLayouts.filter { !(compactScreen && it == ExplorerLayout.COLUMNS) }

    // Listing. [folderEntries] always belongs to [currentDocId] (it resets on navigation
    // and refreshes in place otherwise), so returning from a folder can never flash its
    // list — or the empty-folder screen — under the new breadcrumb.
    val entries: List<BrowseEntry>? = folderEntries
    // Notes only on Google Drive, and the folders holding them, join the folder's own, dimmed, until they
    // are here. Only what the listing needs is read, so a transfer's progress never recomposes the explorer.
    val syncConnected by remember { com.xnotes.platform.sync.SyncEngine.state.map { it.connected }.distinctUntilChanged().flowOn(Dispatchers.Default) }
        .collectAsState(com.xnotes.platform.sync.SyncEngine.state.value.connected)
    val syncTick = remember { com.xnotes.platform.sync.SyncEngine.state.map { it.tick }.distinctUntilChanged().flowOn(Dispatchers.Default) }
        .collectAsState(com.xnotes.platform.sync.SyncEngine.state.value.tick)
    val syncFolder = stack.joinToString("/") { it.second }
    // The count is read inside, so a note going up recomposes the explorer only when the notes on Drive alone change.
    val cloudEntries by remember(entries, syncConnected, syncFolder, currentDocId) {
        val here = entries.orEmpty().mapTo(HashSet()) { it.name.lowercase() }
        derivedStateOf(structuralEqualityPolicy()) {
            syncTick.value
            if (!syncConnected) emptyList() else com.xnotes.platform.sync.SyncEngine.cloudOnly(syncFolder, here).map { d ->
                BrowseEntry(
                    com.xnotes.core.sync.SyncPaths.name(d.path), BrowseEntry.CLOUD_URI + d.path, d.folder, if (d.folder) 0L else d.size, d.modified,
                    d.created.takeIf { it > 0 } ?: d.modified, parentDocId = currentDocId, cloud = true,
                )
            }
        }
    }
    val listed = entries?.let { if (cloudEntries.isEmpty()) it else it + cloudEntries }
    var pulling by remember(root) { mutableStateOf(false) }
    LaunchedEffect(pulling) {
        if (!pulling) return@LaunchedEffect
        delay(600)
        com.xnotes.platform.sync.SyncEngine.state.first { it.status != com.xnotes.platform.sync.SyncEngine.Status.CHECKING }
        pulling = false
    }
    val trimmed = query.trim()
    // When searching, recurse the whole subtree (debounced) and show only the matching notes — no
    // folders, since a deep hit doesn't belong to the folder the breadcrumb is sitting in.
    val results by produceState<List<BrowseEntry>?>(emptyList(), root, currentDocId, trimmed, refreshKey, editor.tabs.homeEpoch, editor.treeVersion) {
        if (trimmed.isEmpty()) { value = emptyList(); return@produceState }
        value = null
        delay(250) // debounce keystrokes before walking the tree
        value = withContext(Dispatchers.IO) { editor.searchNotes(root, currentDocId, trimmed) }
    }
    val colorResults by produceState<List<BrowseEntry>?>(null, root, explorer.colorFilter, refreshKey, editor.tabs.homeEpoch, editor.treeVersion) {
        val c = explorer.colorFilter ?: run { value = emptyList(); return@produceState }
        value = null
        value = withContext(Dispatchers.IO) { editor.findByColor(root, c) }
    }
    val timeline by produceState<TreeFiles?>(null, root, currentDocId, includeSubfolders, refreshKey, editor.tabs.homeEpoch, editor.treeVersion, layout == ExplorerLayout.TIMELINE) {
        if (layout != ExplorerLayout.TIMELINE) return@produceState
        value = withContext(Dispatchers.IO) { editor.filesUnder(root, currentDocId, includeSubfolders) }
    }
    val shelves = prefs.homeOpensTo == "shelves" && stack.isEmpty() && !flat &&
        (layout == ExplorerLayout.GRID || layout == ExplorerLayout.GALLERY || layout == ExplorerLayout.LIST)
    val recentsWanted = explorer.showRecent || shelves
    val quickRecents = remember(root, editor.recentDocs, recentsWanted) {
        if (recentsWanted) editor.quickRecentEntries(root) else null
    }
    val recents by produceState<List<RecentEntry>?>(quickRecents, root, recentsWanted, editor.recentDocs, refreshKey, editor.tabs.homeEpoch, editor.treeVersion) {
        if (!recentsWanted) return@produceState
        // Paint the persisted Recent list on the very first frame; resolve metadata in the background.
        val quick = editor.quickRecentEntries(root)
        if (value == null || value.orEmpty().map { it.entry.documentUri } != quick.map { it.entry.documentUri }) {
            value = quick
        }
        value = withContext(Dispatchers.IO) { editor.recentEntries(root) }
    }
    val recentByUri = remember(recents) { recents.orEmpty().associateBy { it.entry.documentUri } }
    var templatesDocId by remember(root) { mutableStateOf(editor.cachedNoteTemplatesDocId(root)) }
    var templateList by remember(root) { mutableStateOf(editor.cachedNoteTemplateEntries(root)) }
    LaunchedEffect(root, explorer.showTemplates, refreshKey, editor.treeVersion) {
        // Paint cached rows synchronously; refresh in the background when Templates is visible
        // (and warm the cache once after a root change so opening Templates never flashes Loading).
        editor.cachedNoteTemplatesDocId(root)?.let { if (templatesDocId == null) templatesDocId = it }
        editor.cachedNoteTemplateEntries(root)?.let { templateList = it }
        if (explorer.showTemplates || templateList == null) {
            val (doc, fresh) = withContext(Dispatchers.IO) {
                val doc = runCatching { editor.noteTemplatesDocId(root) }.getOrNull()
                doc to editor.noteTemplateEntries(root)
            }
            if (!isActive) return@LaunchedEffect
            templatesDocId = doc ?: templatesDocId
            templateList = fresh
        }
    }
    // In the Templates view, new notes/canvases and pasted copies land in the templates folder.
    val createDocId = if (explorer.showTemplates) templatesDocId ?: currentDocId else currentDocId
    // Pinned notes head the top folder in the layouts that read top to bottom, nowhere else.
    val showPinned = stack.isEmpty() && !flat &&
        (layout == ExplorerLayout.GRID || layout == ExplorerLayout.GALLERY || layout == ExplorerLayout.LIST)
    val pinnedRaw by produceState<List<BrowseEntry>?>(
        if (showPinned) editor.quickPinnedEntries(root) else emptyList(),
        root, showPinned, editor.notePins, refreshKey, editor.noteOpen, editor.treeVersion,
    ) {
        if (!showPinned) {
            if (value !== emptyList<BrowseEntry>()) value = emptyList()
            return@produceState
        }
        // Paint the persisted pins immediately, then resolve current names/colours/metadata in the background.
        val quick = editor.quickPinnedEntries(root)
        if (value == null || value.orEmpty().map { it.documentUri } != quick.map { it.documentUri }) value = quick
        value = if (editor.notePins.isNotEmpty()) {
            withContext(Dispatchers.IO) { editor.pinnedEntries(root) }
        } else emptyList()
    }
    val pinnedUris = remember(pinnedRaw) { pinnedRaw.orEmpty().mapTo(HashSet()) { it.documentUri } }
    val source: List<BrowseEntry>? = when {
        explorer.showTemplates -> templateList
        explorer.showRecent -> recents?.map { it.entry }
        explorer.colorFilter != null -> colorResults
        searching -> results
        layout == ExplorerLayout.TIMELINE -> timeline?.files
        // A pinned note living in the top folder shows under Pinned only.
        showPinned && pinnedUris.isNotEmpty() -> listed?.filterNot { it.documentUri in pinnedUris }
        else -> listed
    }
    // Page counts, PDF flags and the created times files record fill in behind the listing.
    // Resolved concurrently in bounded batches, then published in at most two passes, so a
    // folder of many notes paints its tiles at once instead of six at a time.
    LaunchedEffect(source) {
        if (vaultLocked) return@LaunchedEffect // the gate shows no tiles; ciphertext peeks would fail anyway
        val todo = source?.filter { !it.isDir && !it.cloud && editor.cachedMeta(it) == null && DocumentKind.isDocument(it.name) }
        if (todo.isNullOrEmpty()) return@LaunchedEffect
        val groups = todo.chunked(META_BATCH)
        for ((i, chunk) in groups.withIndex()) {
            coroutineScope {
                chunk.map { e -> async(Dispatchers.IO) { editor.docMetaFor(e) } }.awaitAll()
            }
            if (i == 0 || i == groups.lastIndex) metaTick++
            ensureActive()
        }
    }
    // Warm memory tiles from disk in one batch once the listing lands, so the grid
    // paints cached tiles instead of staggering per-tile loads and renders.
    LaunchedEffect(source, view.thumb) {
        if (vaultLocked) return@LaunchedEffect // sealed tiles never reach disk
        val pool = source?.takeIf { it.isNotEmpty() } ?: return@LaunchedEffect
        editor.prefetchTiles(pool, view.thumb == ThumbShape.PAGE)
    }
    val kindOf: (BrowseEntry) -> EntryKind = { entryKind(it, editor.cachedMeta(it)) }
    val withCreated: (BrowseEntry) -> BrowseEntry = { e -> editor.createdOf(e).let { if (it == e.created) e else e.copy(created = it) } }
    val arrange: (List<BrowseEntry>) -> List<BrowseEntry> = remember(view.sortKey, view.descending, view.folders, kindFilter, metaTick) {
        { list ->
            list.filter { e -> if (e.isDir) view.folders != FolderPlacement.HIDDEN && kindFilter == null else kindFilter == null || kindOf(e) == kindFilter }
                .map(withCreated)
                .sortedWith(explorerComparator(view.sortKey, view.descending, foldersFirst = view.folders != FolderPlacement.MIXED) { it.created })
        }
    }
    // Recent keeps the order things were opened in.
    val arranged = remember(source, arrange, explorer.showRecent) {
        if (explorer.showRecent) source?.filter { kindFilter == null || kindOf(it) == kindFilter } else source?.let(arrange)
    }
    // Columns are how one gets around in that layout, so their folders stay whatever the placement says.
    val columnsArrange: (List<BrowseEntry>) -> List<BrowseEntry> = remember(view.sortKey, view.descending, kindFilter, metaTick) {
        { list ->
            list.filter { e -> e.isDir || kindFilter == null || kindOf(e) == kindFilter }
                .map(withCreated)
                .sortedWith(explorerComparator(view.sortKey, view.descending) { it.created })
        }
    }
    val pinned = remember(pinnedRaw, arrange, showPinned) { if (showPinned) arrange(pinnedRaw.orEmpty()).filterNot { it.isDir } else emptyList() }
    val now = remember(arranged) { System.currentTimeMillis() }
    val folderRow = remember(arranged, view.folders, layout) {
        if (view.folders == FolderPlacement.TOP && layout != ExplorerLayout.TIMELINE) arranged.orEmpty().filter { it.isDir } else emptyList()
    }
    val pool = remember(arranged, view.folders) { if (view.folders == FolderPlacement.MIXED) arranged.orEmpty() else arranged.orEmpty().filterNot { it.isDir } }
    val colorNames = editor.colorNames
    val groups = remember(pool, view.groupBy, view.sortKey, view.descending, colorNames, metaTick, explorer.showRecent, explorer.showTemplates) {
        groupEntries(
            words,
            pool, if (explorer.showRecent || explorer.showTemplates) GroupBy.NONE else view.groupBy, view.sortKey, view.descending, kindOf, { colorNames[it] }, now, ZoneId.systemDefault(),
            WeekFields.of(java.util.Locale.getDefault()).firstDayOfWeek,
        )
    }
    val metas = remember(arranged, metaTick) { arranged.orEmpty().filter { !it.isDir }.associate { it.documentUri to editor.cachedMeta(it) } }
    val foldersForCounts = remember(arranged) { arranged.orEmpty().filter { it.isDir && !it.cloud } }
    // Synchronous read from the count store each time the folder set or count version changes:
    // the listing warm-up has already filled the store, so names and counts paint together with
    // no async produceState frame lag.
    val counts: Map<String, Int> = remember(foldersForCounts, prefs.showFolderCounts, countsVersion) {
        if (!prefs.showFolderCounts) emptyMap() else editor.cachedFolderCounts(foldersForCounts)
    }
    LaunchedEffect(foldersForCounts, prefs.showFolderCounts, countsVersion) {
        if (!prefs.showFolderCounts) return@LaunchedEffect
        val missing = foldersForCounts.filter { editor.cachedFolderCount(it) == null }
        if (missing.isEmpty()) return@LaunchedEffect
        withContext(Dispatchers.IO) { runCatching { editor.warmFolderCounts(root, missing) } }
        if (isActive) countsVersion++
    }

    // Drag-to-move state. While a selection is being dragged onto a folder, [dragPos] is the finger
    // position in window coords, [folderSpots] maps each visible folder to its coordinates for
    // hit-testing, [dropTargetUri] is the folder under the finger, and [pulseUri] flashes the folder a
    // dropped move just landed in. [boxCoords] anchors the floating preview into the body's own space.
    // Coordinates, not rects: tiles move every frame of a scroll or resize, and only a drag needs bounds.
    val folderSpots = remember(root) { HashMap<String, LayoutCoordinates>() }
    val fileSpots = remember(root) { HashMap<String, LayoutCoordinates>() }
    var dragItems by remember(root) { mutableStateOf<List<BrowseEntry>>(emptyList()) }
    var dragPos by remember(root) { mutableStateOf<Offset?>(null) }
    var dropTargetUri by remember(root) { mutableStateOf<String?>(null) }
    var pulseUri by remember(root) { mutableStateOf<String?>(null) }
    var boxCoords by remember(root) { mutableStateOf<LayoutCoordinates?>(null) }
    var dragCardSize by remember(root) { mutableStateOf<IntSize?>(null) }
    val gridState = rememberLazyGridState()
    val galleryState = rememberLazyGridState()
    val listState = rememberLazyListState()
    val timelineState = rememberLazyListState()
    val scrollNow = rememberUpdatedState<ScrollableState>(
        when (layout) { ExplorerLayout.LIST -> listState; ExplorerLayout.GALLERY -> galleryState; ExplorerLayout.TIMELINE -> timelineState; else -> gridState },
    )
    fun toggleSelect(e: BrowseEntry) {
        val i = selection.indexOfFirst { it.documentUri == e.documentUri }
        if (i >= 0) selection.removeAt(i) else selection.add(e)
    }
    // The folder under the finger, ignoring any folder that's itself part of the dragged selection.
    fun updateDropTarget(pos: Offset) {
        dropTargetUri = folderSpots.entries
            .firstOrNull { (uri, c) -> c.isAttached && c.boundsInWindow().contains(pos) && dragItems.none { it.documentUri == uri } }?.key
    }
    // While dragging a selection near the top/bottom edge of the body, keep it scrolling so a folder
    // that's currently off-screen can still be reached, the same way the toolbar drag does.
    val autoScrollBand = with(density) { 72.dp.toPx() }
    val headerBand = with(density) { EXPLORER_HEADER.toPx() }
    LaunchedEffect(dragPos != null) {
        while (dragPos != null) {
            val pos = dragPos
            val bc = boxCoords
            if (pos != null && bc != null) {
                val b = bc.boundsInWindow()
                val top = b.top + headerBand // the files run up under the header, so its bottom is their top edge
                val delta = when {
                    pos.y < top + autoScrollBand -> -((top + autoScrollBand - pos.y) / autoScrollBand).coerceIn(0f, 1f) * autoScrollBand
                    pos.y > b.bottom - autoScrollBand -> ((pos.y - (b.bottom - autoScrollBand)) / autoScrollBand).coerceIn(0f, 1f) * autoScrollBand
                    else -> 0f
                }
                if (delta != 0f) {
                    scrollNow.value.scrollBy(delta)
                    updateDropTarget(pos)
                }
            }
            delay(16L)
        }
    }

    val callsNow = rememberUpdatedState(calls)
    val prefsNow = rememberUpdatedState(prefs)
    val rootName by produceState(editor.cachedRootName(root), root) { value = withContext(Dispatchers.IO) { editor.browseRootName(root) } }
    fun openChain(folderUri: String) {
        explorer.cancelFolderNav()
        explorer.folderNavJob = scope.launch {
            val chain = withContext(Dispatchers.IO) { editor.folderChain(root, folderUri) }
            if (chain == null) opError = context.getString(R.string.err_open_folder) else {
                stack.clear()
                stack.addAll(chain)
                explorer.colorFilter = null
                explorer.showRecent = false
                explorer.showTemplates = false
                query = ""
                clearUp()
            }
        }
    }
    fun openFolder(e: BrowseEntry) {
        explorer.cancelFolderNav()
        opError = null
        // Read afresh: the tile callbacks outlive the composition this was built in.
        if (query.isNotBlank() || explorer.colorFilter != null || explorer.showRecent || explorer.showTemplates) openChain(e.documentUri) else {
            stack.add(editor.browseDocId(e.documentUri) to e.name)
            columnsPick = null
        }
    }
    // Into Trash with an Undo, or through the delete-for-good dialog when Trash is off or can't take an item.
    fun remove(items: List<BrowseEntry>) {
        if (items.isEmpty()) return
        if (prefsNow.value.trashDays == 0) { pendingDelete = items; return }
        // Close their tabs before the files move, so no tab outlives its note.
        callsNow.value.closeTabsForDeletion(items.map { it.documentUri })
        selection.clear(); opError = null
        scope.launch {
            val (trashed, failed) = withContext(Dispatchers.IO) { editor.trashEntries(root, items) }
            refreshKey++
            if (trashed.isNotEmpty()) {
                val what = if (trashed.size == 1) context.getString(R.string.moved_one_to_trash, entryLabel(trashed.first().entry)) else context.resources.getQuantityString(R.plurals.moved_items_to_trash, trashed.size, trashed.size)
                editor.say(what, context.getString(R.string.undo) to { editor.undoTrash(root, trashed) })
            }
            if (failed.isNotEmpty()) {
                opError = context.resources.getQuantityString(R.plurals.err_move_items_to_trash, failed.size, failed.size)
                pendingDelete = failed
            }
        }
    }
    // PDFs go in as they are; the other reader files are printed to PDF first so the note looks like the reader.
    // Samsung Notes files import natively (strokes, text, shapes, images): no printing involved.
    fun convertToNote(e: BrowseEntry) {
        opError = null
        val name = e.name.substringBeforeLast('.')
        val title = context.getString(R.string.convert_to_note)
        if (com.xnotes.core.util.ReaderKind.isSdocx(e.name)) {
            editor.requestImport(ImportKind.SDOCX, name, e.documentUri, e.name, "application/octet-stream", e.parentDocId, title)
            return
        }
        if (ReaderKind.ofName(e.name) == ReaderKind.PDF) {
            editor.requestImport(ImportKind.PDF, name, e.documentUri, e.name, "application/pdf", e.parentDocId, title)
            return
        }
        converting?.cancel()
        converting = scope.launch {
            val pdf = readerFileToPdf(context, editor, ReaderFile(e.documentUri, e.name))
            converting = null
            if (pdf == null) opError = context.getString(R.string.err_convert_to_note)
            else editor.requestImport(ImportKind.PDF, name, android.net.Uri.fromFile(pdf).toString(), pdf.name, "application/pdf", e.parentDocId, title)
        }
    }
    fun recolor(items: List<BrowseEntry>, c: Rgba?) {
        scope.launch {
            withContext(Dispatchers.IO) {
                items.groupBy { it.parentDocId }.forEach { (parent, list) ->
                    editor.setItemColors(root, parent, list.associate { (it.fileId.takeIf { id -> id.isNotEmpty() } ?: it.name) to c })
                }
            }
            refreshKey++
        }
    }
    var deletingCloud by remember(root) { mutableStateOf<String?>(null) }
    var resolving by remember(root) { mutableStateOf<String?>(null) }
    var confirmFolder by remember(root) { mutableStateOf<(() -> Unit)?>(null) }
    // A note only on Drive comes down on a tap, and opens once it has; offline, the tap says so instead of spinning.
    fun fetchCloud(e: BrowseEntry, open: Boolean) {
        val name = DocumentKind.stripSuffix(e.name)
        if (!com.xnotes.platform.sync.SyncEngine.isOnline()) {
            editor.say(context.getString(R.string.sync_offline_open, name))
            return
        }
        com.xnotes.platform.sync.SyncEngine.fetch(e.cloudPath) { uri ->
            refreshKey++
            if (uri == null) editor.say(context.getString(R.string.sync_fetch_failed, name))
            else if (open) callsNow.value.openFile(uri)
        }
    }
    // A folder only on Drive is made here, empty, and opened; the notes in it stay on Drive until each is opened.
    var makingFolder by remember(root) { mutableStateOf(false) }
    fun openCloudFolder(e: BrowseEntry) {
        if (makingFolder) return
        makingFolder = true
        scope.launch {
            val uri = withContext(Dispatchers.IO) { editor.newFolder(root, e.parentDocId, e.name) }
            makingFolder = false
            refreshKey++
            if (uri == null) opError = context.getString(R.string.err_create_folder)
            else if ((stack.lastOrNull()?.first ?: rootDocId) == e.parentDocId) openFolder(e.copy(documentUri = uri, cloud = false))
        }
    }
    fun syncPathOf(e: BrowseEntry): String? = com.xnotes.platform.sync.SyncEngine.pathOf(e.documentUri)
    fun saveTemplates(entries: List<BrowseEntry>) {
        val currentRoot = editor.browseRoot ?: return
        scope.launch {
            val ok = entries.all { e ->
                withContext(Dispatchers.IO) { editor.saveAsNoteTemplate(currentRoot, e.documentUri) }
            }
            if (ok) editor.message = context.getString(R.string.saved_as_template)
            else opError = context.getString(R.string.err_save_template)
            refreshKey++
        }
    }
    fun startLlmAbstract(target: BrowseEntry) {
        opError = null
        editor.llmAbstractBlocker()?.let {
            opError = it
            return
        }
        val cancel = java.util.concurrent.atomic.AtomicBoolean(false)
        llmAbstractCancel?.set(true)
        llmAbstractCancel = cancel
        llmAbstracting = target
        scope.launch {
            try {
                val meta = withContext(Dispatchers.IO) {
                    editor.generateNoteMeta(target.documentUri, isCancelled = { cancel.get() })
                }
                if (!cancel.get()) {
                    // Generated result is a bounded immutable NoteMeta; the user edits it before saving.
                    llmAbstracting = null
                    editingMeta = target.copy(abstractText = meta.abstractText, keywords = meta.keywords)
                }
            } catch (_: com.xnotes.format.DocumentCodec.WriteCancelled) {
                // User cancelled.
            } catch (t: Throwable) {
                opError = t.message?.takeIf { it.isNotBlank() } ?: context.getString(R.string.err_llm_abstract)
            } finally {
                if (llmAbstractCancel === cancel) {
                    llmAbstracting = null
                    llmAbstractCancel = null
                }
            }
        }
    }

    val host = remember(root) {
        TileHost(
            isSelected = { e -> selection.any { it.documentUri == e.documentUri } },
            selecting = { selection.isNotEmpty() },
            isCut = { e -> clipboard?.let { c -> c.isCut && c.entries.any { it.documentUri == e.documentUri } } == true },
            isPinned = { e -> e.isDir && editor.isPinned(e.documentUri) },
            isNotePinned = { e -> !e.isDir && editor.isNotePinned(e.documentUri) },
            isDropTarget = { e -> dragPos != null && dropTargetUri == e.documentUri },
            isPulsing = { e -> pulseUri == e.documentUri },
            onPulseDone = { e -> if (pulseUri == e.documentUri) pulseUri = null },
            onClick = { e ->
                opError = null
                when {
                    e.cloud -> if (selection.isEmpty()) { if (e.isDir) openCloudFolder(e) else fetchCloud(e, open = true) }
                    selection.isNotEmpty() -> toggleSelect(e)
                    e.isDir -> openFolder(e)
                    // A Samsung Notes file is an import source: tapping queues
                    // its conversion (the name dialog appears) instead of
                    // previewing or opening it.
                    ReaderKind.isSdocx(e.name) -> convertToNote(e)
                    prefsNow.value.tapPreviews && !ReaderKind.isReadable(e.name) -> previewing = e
                    else -> callsNow.value.openFile(e.documentUri)
                }
            },
            onLongClick = { e ->
                if (!e.cloud) {
                    renaming = null; opError = null
                    if (selection.none { it.documentUri == e.documentUri }) selection.add(e)
                }
            },
            onPlaced = { e, c ->
                // A folder only on Drive takes no drop: nothing moves into it before it is here.
                val spots = if (!e.isDir) fileSpots else if (e.cloud) null else folderSpots
                if (spots != null) { if (c == null) spots.remove(e.documentUri) else spots[e.documentUri] = c }
            },
            menu = EntryActions(
                rename = { renaming = it },
                copy = { clipboard = ClipItem(listOf(it), false) },
                cut = { clipboard = ClipItem(listOf(it), true) },
                moveTo = { moving = listOf(it) },
                delete = { remove(listOf(it)) },
                color = { e, c -> recolor(listOf(e), c) },
                nameColor = { namingColor = it },
                togglePin = { e ->
                    scope.launch {
                        if (editor.isPinned(e.documentUri)) editor.unpinFolder(e.documentUri)
                        else if (!withContext(Dispatchers.IO) { editor.pinFolder(e.documentUri, e.name) }) {
                            opError = context.getString(R.string.err_vault_private)
                        }
                    }
                },
                toggleNotePin = { e ->
                    scope.launch {
                        val vaulted = withContext(Dispatchers.IO) { editor.isVaultUri(e.documentUri) }
                        val ok = if (vaulted) false else withContext(Dispatchers.IO) { editor.setNotePinned(e.documentUri, !editor.isNotePinned(e.documentUri)) }
                        if (!ok) opError = context.getString(if (vaulted) R.string.err_vault_private else R.string.err_pin_note)
                        refreshKey++
                    }
                },
                share = { callsNow.value.shareFile(it.documentUri) },
                saveCopy = { callsNow.value.saveCopyFile(it.documentUri) },
                exportPdf = { callsNow.value.exportFilePdf(it.documentUri) },
                convert = { e -> editor.convertDocument(e.documentUri) { refreshKey++ } },
                exportSdocx = { callsNow.value.exportFileSdocx(it.documentUri) },
                exportLatex = { callsNow.value.exportFileLatex(it.documentUri) },
                exportMarkdown = { callsNow.value.exportFileMarkdown(it.documentUri) },
                exportPgp = { pgpExport = it },
                preview = { previewing = it },
                info = { inspecting = it },
                llmAbstract = { startLlmAbstract(it) },
                convertToNote = { convertToNote(it) },
                importInto = { callsNow.value.importInto(it.documentUri) },
                saveAsTemplate = { e -> saveTemplates(listOf(e)) },
                download = { e -> fetchCloud(e, open = false) },
                deleteFromDrive = { e -> deletingCloud = e.cloudPath },
                dontSync = { e, on ->
                    syncPathOf(e)?.let { p ->
                        com.xnotes.platform.sync.SyncEngine.ignore(p, e.isDir, on) { ok ->
                            if (!ok) opError = context.getString(R.string.sync_action_failed)
                            refreshKey++
                        }
                    }
                },
                resolve = { e -> resolving = syncPathOf(e) },
            ),
        )
    }
    val folderNames = timeline?.folderNames
    val clock24 = android.text.format.DateFormat.is24HourFormat(context)
    // Kept while what it describes holds, so a drag (which recomposes this every frame) leaves the tiles be.
    val restLabel = stringResource(R.string.in_folder, rootName ?: stringResource(R.string.folder))
    // Files open in a tab carry a mark; tapping one goes back to its tab.
    val openKeys = remember(editor.tabs.strip.order, editor.tabs.homeEpoch) { editor.tabs.openKeys() }
    val body = remember(view, folderRow, groups, metas, counts, now, clock24, prefs, host, explorer.showRecent, recentByUri, folderNames, layout, words, pinned, restLabel, shelves, rootDocId, openKeys, syncConnected) { ExplorerBody(
        editor = editor,
        openKeys = openKeys,
        view = view,
        folders = folderRow,
        groups = groups,
        // Home's shelves, when they're up, take the pinned notes in among their own.
        pinned = if (shelves) emptyList() else pinned,
        restLabel = restLabel,
        pinnedWhere = { e -> e.parentDocId.takeIf { it != rootDocId }?.removePrefix("$rootDocId/")?.replace("/", " / ") },
        metas = metas,
        counts = counts,
        showFolderCounts = prefs.showFolderCounts,
        now = now,
        clock24 = clock24,
        dateStyle = prefs.dateStyle,
        showExtensions = prefs.showExtensions,
        deleteLabel = if (prefs.trashDays == 0) context.getString(R.string.delete) else context.getString(R.string.move_to_trash),
        host = host,
        words = words,
        whereOf = when {
            explorer.showRecent -> ({ e -> recentByUri[e.documentUri]?.where })
            layout == ExplorerLayout.TIMELINE && folderNames != null -> ({ e -> folderNames[e.parentDocId] })
            else -> null
        },
        metaOverride = if (explorer.showRecent) ({ e -> recentByUri[e.documentUri]?.let { openedLabel(words, it.opened, now) } }) else null,
        syncing = syncConnected,
    ) }
    val pathText = if (explorer.showTemplates) stringResource(R.string.note_templates)
    else (listOf(rootName ?: stringResource(R.string.folder)) + stack.map { it.second }).joinToString(" / ")
    // The Timeline opens on the month of the newest note, until a month is picked.
    val newestMonth = remember(arranged, view.timelineByCreated) {
        arranged.orEmpty().maxOfOrNull { view.timelineTime(it) }?.takeIf { it > 0 }
            ?.let { YearMonth.from(java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) } ?: YearMonth.now()
    }
    val shownMonth = timelineMonth ?: newestMonth
    fun previewActions(e: BrowseEntry) = PreviewActions(
        open = { previewing = null; calls.openFile(e.documentUri) },
        openBeside = calls.openBeside(e.documentUri)?.let { go -> { previewing = null; go() } },
        share = { calls.shareFile(e.documentUri) },
        exportPdf = { calls.exportFilePdf(e.documentUri) },
        exportSdocx = if (com.xnotes.core.util.DocumentKind.ofName(e.name) == com.xnotes.core.util.DocumentKind.NOTE) {
            { calls.exportFileSdocx(e.documentUri) }
        } else null,
        color = { c -> recolor(listOf(e), c) },
        setAbstract = { editingMeta = e },
    )

    fun paste(clip: ClipItem) {
        opError = null
        scope.launch {
            val locked = withContext(Dispatchers.IO) { editor.isLockedFolder(root, createDocId) }
            if (locked) {
                opError = context.getString(R.string.vault_destination_locked)
                return@launch
            }
            val allOk = withContext(Dispatchers.IO) {
                val done = if (clip.isCut) editor.moveEntriesInto(root, clip.entries, createDocId)
                else editor.copyEntriesInto(root, clip.entries, createDocId)
                done == clip.entries.size
            }
            refreshKey++
            if (allOk) clipboard = null else opError = context.getString(R.string.err_paste_some)
        }
    }

    // A failed operation shows in the app's snackbar, which stays in view however far the files are scrolled.
    LaunchedEffect(opError) { opError?.let { editor.say(it); opError = null } }
    LaunchedEffect(vaultLocked) {
        if (vaultLocked) {
            selection.clear()
            columnsPick = null
        }
    }
    // Warm the next navigation: list the visible subfolders and resolve their vault markers
    // in the background (cancellable on navigation), so tapping one paints from cache.
    val entriesNow = rememberUpdatedState(folderEntries)
    val gateNow = rememberUpdatedState(vaultLocked)
    LaunchedEffect(root, currentDocId) {
        delay(PREFETCH_DELAY_MS) // let the current folder paint first
        if (gateNow.value) return@LaunchedEffect
        val children = entriesNow.value?.filter { it.isDir }?.take(PREFETCH_FOLDERS)
        if (children.isNullOrEmpty()) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            children.chunked(3).forEach { chunk ->
                coroutineScope {
                    chunk.map { c ->
                        async {
                            val id = editor.browseDocId(c.documentUri)
                            val list = runCatching { editor.browseChildren(root, id) }.getOrNull()
                            if (list != null && showCountsNow.value) runCatching { editor.warmFolderCounts(root, list) }
                            runCatching { editor.vaultHere(root, id) }
                        }
                    }.awaitAll()
                }
                ensureActive()
            }
        }
    }
    val empty = when {
        !vaultResolved -> EmptyState(stringResource(R.string.loading))
        explorer.colorFilter != null && colorResults == null -> EmptyState(stringResource(R.string.finding))
        explorer.colorFilter != null && colorResults!!.isEmpty() -> EmptyState(stringResource(R.string.nothing_this_colour), EmptyArt.SEARCH)
        searching && results == null -> EmptyState(stringResource(R.string.searching))
        searching && results!!.isEmpty() -> EmptyState(stringResource(R.string.no_notes_match, trimmed), EmptyArt.SEARCH)
        explorer.showRecent && recents == null -> EmptyState(stringResource(R.string.loading))
        explorer.showRecent && recents!!.isEmpty() -> EmptyState(stringResource(R.string.recent_empty), EmptyArt.RECENT)
        explorer.showTemplates && templateList == null -> EmptyState(stringResource(R.string.loading))
        explorer.showTemplates && templateList!!.isEmpty() -> EmptyState(stringResource(R.string.note_templates_empty))
        source == null -> EmptyState(stringResource(R.string.loading))
        layout == ExplorerLayout.COLUMNS -> null
        pinned.isNotEmpty() -> null
        source.isEmpty() -> EmptyState(
            if (layout == ExplorerLayout.TIMELINE) stringResource(R.string.nothing_here_yet) else stringResource(R.string.folder_empty),
            EmptyArt.PAGES, offersCreate = true,
        )
        arranged.isNullOrEmpty() -> EmptyState(
            when (kindFilter) {
                null -> stringResource(R.string.nothing_to_show)
                EntryKind.PDF -> stringResource(R.string.no_pdf_notes_here)
                EntryKind.FOLDER -> stringResource(R.string.kind_no_folders)
                EntryKind.NOTE -> stringResource(R.string.kind_no_notes)
                EntryKind.CANVAS -> stringResource(R.string.kind_no_canvases)
                EntryKind.FILE -> stringResource(R.string.kind_no_read_only_files)
            },
            EmptyArt.SEARCH,
        )
        else -> null
    }
    // Files scroll under the header except in Columns and the empty states, which keep it over plain background.
    val liftSource = rememberUpdatedState(if ((empty == null || shelves) && layout != ExplorerLayout.COLUMNS) scrollNow.value else null)
    val headerLift = remember { Animatable(0f) }
    LaunchedEffect(headerLift) {
        snapshotFlow { liftSource.value?.canScrollBackward == true }.collectLatest { headerLift.animateTo(if (it) 1f else 0f, tween(180)) }
    }
    val liftNow: () -> Float = remember(headerLift) { { headerLift.value } }
    val floatFill = panelColors().sheet
    val floatEdge = palette.border.toComposeColor()
    // The chip row is the files' first row, so it scrolls away with them; under the pinned selection bar it stays empty.
    val chipRow: @Composable (Dp) -> Unit = { height ->
        Box(Modifier.fillMaxWidth().height(height).padding(top = 8.dp)) {
            if (selection.isEmpty()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    FittedChipRow(Modifier.weight(1f)) { labelled ->
                        if (layout == ExplorerLayout.TIMELINE) {
                            var byOpen by remember { mutableStateOf(false) }
                            Box {
                                ExplorerChip(if (view.timelineByCreated) stringResource(R.string.sort_created) else stringResource(R.string.sort_modified), true, icon = XnotesIcons.sort, trailing = XnotesIcons.chevronDown, labelled = labelled) { byOpen = true }
                                DropdownMenu(expanded = byOpen, onDismissRequest = { byOpen = false }) {
                                    listOf(true to stringResource(R.string.sort_created), false to stringResource(R.string.sort_modified)).forEach { (created, label) ->
                                        ChoiceMenuItem(created == view.timelineByCreated, onClick = { byOpen = false; setView(view.copy(timelineByCreated = created)) }) { fg ->
                                            Text(label, color = fg)
                                        }
                                    }
                                }
                            }
                            ExplorerChip(stringResource(R.string.include_subfolders), includeSubfolders, icon = XnotesIcons.folder) { includeSubfolders = !includeSubfolders }
                        } else if (layout != ExplorerLayout.LIST && layout != ExplorerLayout.COLUMNS && !explorer.showRecent) {
                            var sortOpen by remember { mutableStateOf(false) }
                            Box {
                                ExplorerChip(sortLabel(view.sortKey), true, icon = XnotesIcons.sort, trailing = if (view.descending) XnotesIcons.arrowDown else XnotesIcons.arrowUp, labelled = labelled) { sortOpen = true }
                                DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                                    val pick: (ExplorerSortKey, Boolean) -> Unit = { k, d -> sortOpen = false; setView(view.copy(sortKey = k, descending = d)) }
                                    ExplorerSortKey.entries.forEach { k -> SortOption(sortLabel(k), k, view.sortKey, view.descending, pick) }
                                }
                            }
                        }
                        if (layout != ExplorerLayout.TIMELINE && layout != ExplorerLayout.COLUMNS && !explorer.showRecent) {
                            var groupOpen by remember { mutableStateOf(false) }
                            Box {
                                val grouped = view.groupBy != GroupBy.NONE
                                ExplorerChip(stringResource(view.groupBy.chipRes), grouped, icon = XnotesIcons.layers, trailing = XnotesIcons.chevronDown, labelled = labelled) { groupOpen = true }
                                DropdownMenu(expanded = groupOpen, onDismissRequest = { groupOpen = false }) {
                                    GroupBy.entries.forEach { g ->
                                        ChoiceMenuItem(g == view.groupBy, onClick = { groupOpen = false; setView(view.copy(groupBy = g)) }) { fg ->
                                            Text(stringResource(g.labelRes), color = fg)
                                        }
                                    }
                                }
                            }
                        }
                        var kindOpen by remember { mutableStateOf(false) }
                        Box {
                            val k = kindFilter
                            ExplorerChip(k?.let { words.kinds(it) } ?: stringResource(R.string.all_kinds), k != null, icon = XnotesIcons.filter, trailing = XnotesIcons.chevronDown, labelled = labelled) { kindOpen = true }
                            DropdownMenu(expanded = kindOpen, onDismissRequest = { kindOpen = false }) {
                                (listOf<EntryKind?>(null) + listOf(EntryKind.NOTE, EntryKind.PDF, EntryKind.CANVAS, EntryKind.FILE)).forEach { option ->
                                    ChoiceMenuItem(option == kindFilter, onClick = { kindOpen = false; kindFilter = option }) { fg ->
                                        Text(option?.let { words.kinds(it) } ?: stringResource(R.string.all_kinds), color = fg)
                                    }
                                }
                            }
                        }
                        clipboard?.let { clip ->
                            ExplorerChip(pluralStringResource(R.plurals.paste_items, clip.entries.size, clip.entries.size), true, icon = XnotesIcons.paste) { paste(clip) }
                            ExplorerIcon(XnotesIcons.close, stringResource(R.string.clear_clipboard), palette.textDim.toComposeColor()) { clipboard = null }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    val files = arranged.orEmpty().count { !it.isDir }
                    val folders = arranged.orEmpty().count { it.isDir }
                    val label = if (layout == ExplorerLayout.TIMELINE) {
                        val m = shownMonth
                        val n = arranged.orEmpty().count { !it.isDir && view.timelineTime(it) > 0 && YearMonth.from(java.time.Instant.ofEpochMilli(view.timelineTime(it)).atZone(ZoneId.systemDefault())) == m }
                        pluralStringResource(if (view.timelineByCreated) R.plurals.notes_created_in else R.plurals.notes_saved_in, n, n, words.month(m.month))
                    } else {
                        val size = if (layout == ExplorerLayout.LIST) arranged.orEmpty().filterNot { it.isDir }.sumOf { it.size }.takeIf { it > 0 }?.let { formatSize(it) } else null
                        listOfNotNull(countsLabel(words, folders, files).ifEmpty { null }, size).joinToString(" · ")
                    }
                    Box(Modifier.padding(end = 2.dp).clip(CircleShape).background(panelColors().card).padding(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(label, color = palette.textDim.toComposeColor(), fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                }
            }
        }
    }

    val viewNow = rememberUpdatedState(view)
    val pinchable = layout == ExplorerLayout.GRID || layout == ExplorerLayout.GALLERY || layout == ExplorerLayout.TIMELINE
    val filesNow = rememberUpdatedState(arranged.orEmpty())
    val pinnedNow = rememberUpdatedState(pinned)
    val pullState = rememberPullToRefreshState()
    Box(Modifier.fillMaxSize()) {
        Box(
            // The keyboard slides over the files; ending the body at its edge lets the last ones scroll clear of it.
            Modifier.fillMaxSize().imePadding()
                .onPlaced { boxCoords = it }
                // With Google Drive connected, pulling the files down from the top looks for changes there now.
                .pullToRefresh(
                    isRefreshing = pulling,
                    state = pullState,
                    enabled = syncConnected && layout != ExplorerLayout.COLUMNS,
                    onRefresh = {
                        pulling = true
                        com.xnotes.platform.sync.SyncEngine.run(com.xnotes.core.sync.Direction.SYNC)
                    },
                )
                // Pinching the tiles steps their size, a step each time the fingers spread or close far enough.
                .then(if (!pinchable) Modifier else Modifier.pointerInput(layout) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var zoom = 1f
                        do {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            if (e.changes.count { it.pressed } >= 2) {
                                zoom *= e.calculateZoom()
                                e.changes.forEach { if (it.positionChanged()) it.consume() }
                                val step = when { zoom > 1.3f -> 1; zoom < 0.77f -> -1; else -> 0 }
                                if (step != 0) {
                                    val v = viewNow.value
                                    val size = TileSize.entries[(v.tileSize.ordinal + step).coerceIn(0, TileSize.entries.lastIndex)]
                                    if (size != v.tileSize) setViewNow.value(v.copy(tileSize = size))
                                    zoom = 1f
                                }
                            }
                        } while (e.changes.any { it.pressed })
                    }
                })
                // Drag-to-move lives on the container (not the tiles) so the gesture keeps running while
                // the body auto-scrolls and the picked-up tile scrolls out of view. We can't reuse the
                // tiles' clickable for the long-press because a child consuming it (consumeUntilUp) would
                // starve this ancestor, so this is a hand-rolled long-press that hit-tests the file tiles
                // and consumes in the Initial pass (ahead of the tiles) to claim the gesture cleanly.
                .pointerInput(root) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        // Long-press gate: only a held, near-stationary single finger qualifies. A quick
                        // lift (tap), an early move (scroll) or a second finger (pinch) returns from the
                        // timeout normally so the body keeps those; holding past it throws, which is the signal.
                        val longPress = try {
                            withTimeout(viewConfiguration.longPressTimeoutMillis) {
                                while (true) {
                                    val e = awaitPointerEvent()
                                    val c = e.changes.firstOrNull { it.id == down.id }
                                    if (c == null || !c.pressed || c.isConsumed) return@withTimeout false
                                    if (e.changes.any { it.id != down.id && it.pressed }) return@withTimeout false
                                    if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop) return@withTimeout false
                                }
                                @Suppress("UNREACHABLE_CODE") false
                            }
                        } catch (_: PointerEventTimeoutCancellationException) {
                            true
                        }
                        if (!longPress) return@awaitEachGesture
                        // Long-press fired. Find the file tile under the finger; ignore folders/empty.
                        val winDown = boxCoords?.localToWindow(down.position) ?: return@awaitEachGesture
                        val hitUri = fileSpots.entries.firstOrNull { it.value.isAttached && it.value.boundsInWindow().contains(winDown) }?.key
                        if (hitUri == null) return@awaitEachGesture
                        if (selection.none { it.documentUri == hitUri }) {
                            // First long-press selects. Consume to the up (Initial pass, ahead of the
                            // tile) so its click can't toggle the selection straight back off.
                            val hit = filesNow.value.firstOrNull { it.documentUri == hitUri } ?: pinnedNow.value.firstOrNull { it.documentUri == hitUri }
                            (hit ?: timeline?.files?.firstOrNull { it.documentUri == hitUri })?.takeIf { !it.cloud }?.let {
                                renaming = null; opError = null; selection.add(it)
                            }
                            do {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                e.changes.forEach { it.consume() }
                            } while (e.changes.any { it.id == down.id && it.pressed })
                            return@awaitEachGesture
                        }
                        // Second long-press on a selected tile: pick the whole selection up and drag it.
                        // Dragging moves files only; if any folder is selected, claim the gesture but don't drag.
                        if (selection.any { it.isDir }) {
                            do {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                e.changes.forEach { it.consume() }
                            } while (e.changes.any { it.id == down.id && it.pressed })
                            return@awaitEachGesture
                        }
                        val rect = fileSpots[hitUri]?.takeIf { it.isAttached }?.boundsInWindow()
                        dragItems = selection.toList()
                        dragCardSize = rect?.let { IntSize(it.width.roundToInt(), it.height.roundToInt()) }
                        var pos = winDown
                        dragPos = pos
                        updateDropTarget(pos)
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            val c = e.changes.firstOrNull { it.id == down.id } ?: break
                            // Read the delta before consuming: positionChange() reports zero once consumed.
                            val delta = c.positionChange()
                            c.consume()
                            if (!c.pressed) break
                            pos += delta
                            dragPos = pos
                            updateDropTarget(pos)
                        }
                        // Drop: move the carried notes into the highlighted folder, then pulse it.
                        val target = dropTargetUri
                        val items = dragItems
                        dragPos = null; dropTargetUri = null; dragItems = emptyList()
                        if (target != null) {
                            val targetDocId = editor.browseDocId(target)
                            pulseUri = target; opError = null
                            scope.launch {
                                val locked = withContext(Dispatchers.IO) { editor.isLockedFolder(root, targetDocId) }
                                if (locked) {
                                    opError = context.getString(R.string.vault_destination_locked)
                                    return@launch
                                }
                                val ok = withContext(Dispatchers.IO) {
                                    val carried = items.filter { it.documentUri != target }
                                    editor.moveEntriesInto(root, carried, targetDocId) == carried.size
                                }
                                selection.clear(); refreshKey++
                                if (!ok) opError = context.getString(R.string.err_move_some)
                            }
                        }
                    }
                }
                .then(
                    // In select mode, tapping empty space (not a tile) clears the selection.
                    if (selection.isNotEmpty()) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { selection.clear() } else Modifier,
                ),
        ) {
            val shelfBlock: (@Composable () -> Unit)? = if (!shelves) null else ({
                HomeShelves(
                    body, recents.orEmpty(), pinned, layout == ExplorerLayout.GALLERY || (layout == ExplorerLayout.GRID && view.thumb == ThumbShape.PAGE),
                    editor.sidebarPins, rootName ?: stringResource(R.string.folder),
                    counts = countsLabel(words, arranged.orEmpty().count { it.isDir }, arranged.orEmpty().count { !it.isDir }),
                    onSeeAll = { explorer.cancelFolderNav(); explorer.showRecent = true; selection.clear() },
                    onOpenRecent = { host.onClick(it) },
                    onOpenPin = { openChain(it.uri) },
                )
            })
            val gridTop: (LazyGridScope.() -> Unit)? = shelfBlock?.let { c -> { item(key = "shelves", span = { GridItemSpan(maxLineSpan) }, contentType = "shelves") { c() } } }
            val lockedGate = vaultLocked && !flat
            when {
                lockedGate -> LockedVaultPane(
                    editor = editor,
                    root = root,
                    vaultId = vaultFolderId!!,
                    folderName = stack.lastOrNull()?.second ?: rootName ?: stringResource(R.string.folder),
                    onUnlocked = { refreshKey++ },
                )
                empty != null && !shelves -> Column(Modifier.fillMaxSize()) {
                    Spacer(Modifier.height(EXPLORER_HEADER))
                    chipRow(48.dp)
                    EmptyPane(empty.text, empty.art, if (!empty.offersCreate || vaultLocked) null else { {
                        PrimaryButton(XnotesIcons.edit, stringResource(R.string.new_note_menu)) { onCreateMode(CreateMode.FILE) }
                        PrimaryButton(XnotesIcons.canvas, stringResource(R.string.new_canvas_menu)) { onCreateMode(CreateMode.CANVAS) }
                        PrimaryButton(XnotesIcons.importDoc, stringResource(R.string.import_pdf), onClick = calls.importPdf)
                        PrimaryButton(XnotesIcons.traceScan, stringResource(R.string.trace_scan_menu), onClick = calls.traceScan)
                        PrimaryButton(XnotesIcons.camera, stringResource(R.string.trace_from_camera), onClick = calls.traceCamera)
                    } })
                }
                layout == ExplorerLayout.GRID -> GridBody(body, gridState, gridColumns(screenWidthDp, view.tileSize), chipRow, gridTop, Modifier.fillMaxSize())
                layout == ExplorerLayout.GALLERY -> GalleryBody(body, galleryState, galleryColumns(railedWidth, view.tileSize), chipRow, gridTop, Modifier.fillMaxSize())
                layout == ExplorerLayout.LIST -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    ListBody(
                        body, listState, wide = maxWidth >= 720.dp,
                        onSort = if (explorer.showRecent) null else ({ k -> setView(if (view.sortKey == k) view.copy(descending = !view.descending) else view.copy(sortKey = k, descending = k != ExplorerSortKey.NAME)) }),
                        chips = chipRow,
                        top = shelfBlock?.let { c -> { item(key = "shelves", contentType = "shelves") { c() } } }, modifier = Modifier.fillMaxSize(),
                    )
                }
                layout == ExplorerLayout.TIMELINE -> TimelineBody(body, arranged.orEmpty().filterNot { it.isDir }, shownMonth, { timelineMonth = it }, timelineState, chipRow, Modifier.fillMaxSize())
                // Each column scrolls on its own, so here the chip row stays put under the header.
                else -> Column(Modifier.fillMaxSize()) {
                    Spacer(Modifier.height(EXPLORER_HEADER))
                    chipRow(48.dp)
                    ColumnsBody(
                        body, root,
                        levels = listOf(rootDocId to (rootName ?: stringResource(R.string.folder))) + stack,
                        refreshKey = refreshKey,
                        arrange = columnsArrange,
                        picked = columnsPick,
                        onOpenFolder = { level, e ->
                            if (selection.isNotEmpty()) { toggleSelect(e); return@ColumnsBody }
                            explorer.cancelFolderNav()
                            while (stack.size > level) stack.removeAt(stack.lastIndex)
                            stack.add(editor.browseDocId(e.documentUri) to e.name)
                            columnsPick = null
                        },
                        onPickFile = { level, e ->
                            if (selection.isNotEmpty()) { toggleSelect(e); return@ColumnsBody }
                            explorer.cancelFolderNav()
                            while (stack.size > level) stack.removeAt(stack.lastIndex)
                            columnsPick = e
                        },
                        preview = { e -> FilePreview(body, e, pathText, previewActions(e), Modifier.fillMaxSize()) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            // Floating stack of the dragged notes, the primary card centred on the finger and lifted.
            val pos = dragPos
            val bc = boxCoords
            val sz = dragCardSize
            if (pos != null && bc != null && sz != null && sz.width > 0) {
                val origin = bc.positionInWindow()
                val lift = with(density) { 24.dp.toPx() }
                val dx = pos.x - origin.x - sz.width / 2f
                val dy = pos.y - origin.y - sz.height / 2f - lift
                DragPreview(editor, dragItems, sz, Modifier.offset { IntOffset(dx.roundToInt(), dy.roundToInt()) })
            }
            if (syncConnected) {
                PullToRefreshDefaults.Indicator(
                    state = pullState,
                    isRefreshing = pulling,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = EXPLORER_HEADER),
                    containerColor = palette.surface.toComposeColor(),
                    color = palette.accent.toComposeColor(),
                )
            }
        }
        // The header floats over the files; its controls take on their own backing once files slide under them.
        Column(Modifier.fillMaxWidth()) {
            // Header: where we are, then search, the layout switcher, View options and ⋮.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 760.dp
                val headerWidth = maxWidth
                Row(Modifier.fillMaxWidth().height(EXPLORER_HEADER), verticalAlignment = Alignment.CenterVertically) {
                    if (!sidebarOpen) {
                        Box(Modifier.size(48.dp).tutorialAnchor(editor, TutorialAnchor.HOME_MENU_BUTTON), contentAlignment = Alignment.Center) {
                            Tooltip(stringResource(R.string.show_sidebar)) {
                                Box(
                                    Modifier.size(40.dp).floatingBacking(liftNow, CircleShape, floatFill, floatEdge)
                                        .clip(CircleShape).clickable(role = Role.Button, onClick = onShowSidebar),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(XnotesIcons.menu, stringResource(R.string.show_sidebar), tint = palette.text.toComposeColor(), modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        Box(Modifier.height(40.dp).floatingBacking(liftNow, CircleShape, floatFill, floatEdge).liftPadding(liftNow, 14.dp), contentAlignment = Alignment.CenterStart) {
                            val filter = explorer.colorFilter
                            if (explorer.showRecent) Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(XnotesIcons.home, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.home), color = palette.text.toComposeColor(), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.opened_on_device), color = palette.textDim.toComposeColor(), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                if (!recents.isNullOrEmpty()) {
                                    Text(
                                        stringResource(R.string.clear), color = palette.accent.toComposeColor(), fontSize = 13.5.sp, fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(start = 6.dp).clip(MaterialTheme.shapes.extraSmall).clickable { editor.clearRecents() }.padding(horizontal = 6.dp, vertical = 4.dp),
                                    )
                                }
                            } else if (filter != null) Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(12.dp).clip(CircleShape).background(codeTint(filter, palette)))
                                Spacer(Modifier.width(8.dp))
                                Text(editor.colorNames[filter] ?: hueName(words, filter), color = palette.text.toComposeColor(), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.in_every_folder), color = palette.textDim.toComposeColor(), fontSize = 14.sp, maxLines = 1)
                                ExplorerIcon(XnotesIcons.close, stringResource(R.string.clear_colour_filter), palette.textDim.toComposeColor()) { explorer.cancelFolderNav(); explorer.colorFilter = null; selection.clear() }
                            } else Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    XnotesIcons.home, stringResource(R.string.top_folder),
                                    tint = (if (stack.isEmpty()) palette.accent else palette.textDim).toComposeColor(),
                                    modifier = Modifier.size(18.dp).clip(MaterialTheme.shapes.extraSmall).clickable { explorer.cancelFolderNav(); stack.clear(); clearUp() },
                                )
                                Spacer(Modifier.width(8.dp))
                                Crumb(rootName ?: stringResource(R.string.folder), current = stack.isEmpty()) { explorer.cancelFolderNav(); stack.clear(); clearUp() }
                                stack.forEachIndexed { i, (_, name) ->
                                    Text("/", color = palette.textDim.toComposeColor(), fontSize = 15.sp, modifier = Modifier.padding(horizontal = 4.dp))
                                    Crumb(name, current = i == stack.lastIndex) {
                                        explorer.cancelFolderNav()
                                        while (stack.size > i + 1) stack.removeAt(stack.lastIndex)
                                        clearUp()
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    if (vaultFolderId != null) {
                        val unlocked = editor.vaultUnlocked(vaultFolderId!!)
                        ExplorerIcon(
                            if (unlocked) XnotesIcons.unlock else XnotesIcons.lock,
                            stringResource(if (unlocked) R.string.lock_folder else R.string.unlock_folder),
                        ) {
                            val id = vaultFolderId ?: return@ExplorerIcon
                            if (unlocked) lockVaultRequest = id else askUnlock = true
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    ExplorerSearchField(query, { query = it }, expandedWidth = if (wide) 320.dp else (headerWidth - 144.dp).coerceAtLeast(160.dp), lift = liftNow)
                    if (wide && switcherLayouts.size > 1) {
                        Spacer(Modifier.width(8.dp))
                        LayoutSwitcher(switcherLayouts, layout, liftNow) { setView(view.copy(layout = it)); columnsPick = null }
                    }
                    Spacer(Modifier.width(4.dp))
                    var optionsOpen by remember { mutableStateOf(false) }
                    Box(Modifier.floatingBacking(liftNow, CircleShape, floatFill, floatEdge)) {
                        ExplorerIcon(XnotesIcons.sliders, stringResource(R.string.view_options)) { optionsOpen = true }
                        DropdownMenu(expanded = optionsOpen, onDismissRequest = { optionsOpen = false }) {
                            ViewOptionsContent(
                                view = view.copy(layout = layout),
                                layouts = ExplorerLayout.entries.filter { !(compactScreen && it == ExplorerLayout.COLUMNS) },
                                everyFolder = !prefs.perFolderViews,
                                hideDotItems = prefs.hideDotItems,
                                // Results shown in the grid for now leave the folder's own layout alone unless another is picked.
                                onChange = { v -> setView(if (v.layout == layout) v.copy(layout = view.layout) else v); if (v.layout != layout) columnsPick = null },
                                onReset = { editor.setView(folderKey, null) },
                                onEveryFolder = { every -> editor.applyHomePreferences(editor.preferences.copy(perFolderViews = !every)) },
                                onHideDotItems = { editor.setHideDotItems(it) },
                                onClose = { optionsOpen = false },
                            )
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    var moreOpen by remember { mutableStateOf(false) }
                    Box(Modifier.floatingBacking(liftNow, CircleShape, floatFill, floatEdge)) {
                        ExplorerIcon(XnotesIcons.more, stringResource(R.string.more)) { moreOpen = true }
                        DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                            clipboard?.let { clip ->
                                DropdownMenuItem(text = { Text(pluralStringResource(R.plurals.paste_items_here, clip.entries.size, clip.entries.size)) }, onClick = { moreOpen = false; paste(clip) })
                            }
                            MenuItem(stringResource(R.string.select_all), XnotesIcons.selectAll, onClick = { moreOpen = false; selection.clear(); selection.addAll(arranged.orEmpty().filterNot { it.cloud }) })
                            MenuItem(stringResource(R.string.change_folder), XnotesIcons.folder, onClick = {
                                moreOpen = false
                                if (syncConnected) confirmFolder = { calls.pickRoot() } else calls.pickRoot()
                            })
                            MenuItem(stringResource(R.string.forget_folder), XnotesIcons.close, onClick = {
                                moreOpen = false
                                if (syncConnected) confirmFolder = { editor.clearBrowseRoot() } else editor.clearBrowseRoot()
                            })
                        }
                    }
                }
            }
            // While items are picked, the selection bar stays pinned where the chip row starts.
            if (selection.isNotEmpty()) Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.CenterStart) {
                // Registered when the bar appears, after the search field's, so Back clears the picks first.
                BackHandler { selection.clear() }
                SelectionBar(selection.size, onClear = { selection.clear() }, onSelectAll = { selection.clear(); selection.addAll(arranged.orEmpty().filterNot { it.cloud }) }) {
                    val files = selection.filterNot { it.isDir }
                    val fg = palette.selectionForeground.toComposeColor()
                    if (selection.size == 1) ExplorerIcon(XnotesIcons.edit, stringResource(R.string.rename), fg) { renaming = selection.first(); selection.clear() }
                    val singleFile = selection.singleOrNull()?.takeIf { !it.isDir }
                    if (singleFile != null) ExplorerIcon(XnotesIcons.info, stringResource(R.string.file_info), fg) { selection.clear(); inspecting = singleFile }
                    val pair = files.map { it.documentUri }.distinct().takeIf { it.size == 2 && files.size == selection.size }
                    if (pair != null) ExplorerIcon(XnotesIcons.split, stringResource(R.string.open_side_by_side), fg) { selection.clear(); calls.openSplit(pair[0], pair[1]) }
                    ExplorerIcon(XnotesIcons.moveToFolder, stringResource(R.string.move_to_folder), fg) { moving = selection.toList() }
                    // Only editable notes merge: canvases, reader files and folders have no pages to join.
                    val notes = selection.all { DocumentKind.ofName(it.name) == DocumentKind.NOTE }
                    ExplorerIcon(XnotesIcons.merge, stringResource(R.string.merge_notes), fg, enabled = selection.size >= 2 && notes) { merging = selection.toList() }
                    ExplorerIcon(XnotesIcons.copy, stringResource(R.string.copy), fg) { clipboard = ClipItem(selection.toList(), false); selection.clear() }

                    SelectionDivider()
                    ExplorerIcon(XnotesIcons.trash, if (prefs.trashDays == 0) stringResource(R.string.delete) else stringResource(R.string.move_to_trash), fg) { remove(selection.toList()) }
                    // The rest live in the same grouped menu as the three-dot button, keeping the bar compact.
                    var moreOpen by remember { mutableStateOf(false) }
                    Box {
                        ExplorerIcon(XnotesIcons.more, stringResource(R.string.more), fg) { moreOpen = true }
                        val one = selection.singleOrNull()
                        if (one != null) {
                            EntryMenuFor(body, one, moreOpen, onDismiss = { moreOpen = false }, onAction = { selection.clear() })
                        } else {
                            val picked = selection.toList()
                            val pickedFiles = picked.filterNot { it.isDir }
                            val allFiles = pickedFiles.size == picked.size && pickedFiles.isNotEmpty()
                            val mergeable = picked.size >= 2 && picked.all { !it.isDir && DocumentKind.ofName(it.name) == DocumentKind.NOTE }
                            val templatable = picked.all {
                                !it.isDir && DocumentKind.ofName(it.name).let { k -> k == DocumentKind.NOTE || k == DocumentKind.CANVAS }
                            }
                            EntryMenu(
                                expanded = moreOpen,
                                onDismiss = { moreOpen = false },
                                onCopy = { clipboard = ClipItem(picked, false) },
                                onCut = { clipboard = ClipItem(picked, true) },
                                onDelete = { remove(picked) },
                                onShare = if (allFiles) ({
                                    val uris = pickedFiles.map { it.documentUri }
                                    if (uris.size == 1) calls.shareFile(uris[0]) else calls.shareFiles(uris)
                                }) else null,
                                onColor = { c -> recolor(picked, c) },
                                onMoveTo = { moving = picked },
                                onMerge = if (mergeable) ({ merging = picked }) else null,
                                onSaveAsTemplate = if (templatable) ({ saveTemplates(picked) }) else null,
                                deleteLabel = if (prefs.trashDays == 0) stringResource(R.string.delete) else stringResource(R.string.move_to_trash),
                                onAction = { selection.clear() },
                            )
                        }
                    }
                }
            }
        }
        if (vaultResolved && !vaultLocked) {
            CreateButton(
                exporting = selection.isNotEmpty(),
                onCreateMode = onCreateMode,
                onImportPdf = calls.importPdf,
                onImportEncrypted = { importEncrypted.launch(arrayOf("*/*")) },
                onTraceScan = calls.traceScan,
                onTraceCamera = calls.traceCamera,
                onExport = {
                    val picked = selection.toList()
                    // A lone folder zips under its own name, anything else under the folder it was picked in.
                    val name = picked.singleOrNull()?.takeIf { it.isDir }?.name ?: stack.lastOrNull()?.second ?: rootName ?: context.getString(R.string.folder)
                    calls.exportPdfs(picked, name) { selection.clear() }
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)
                    .tutorialAnchor(editor, TutorialAnchor.HOME_CREATE),
                folders = !explorer.showTemplates,
            )
        }
    }

    // A multi-file pick gets no name prompt: it imports straight into the folder on screen, one file
    // at a time, taking each note's name from its source. This runs here because the explorer is
    // where the target folder is known. Cancelling keeps whatever already landed.
    val pendingImports = editor.pendingImports
    if (vaultResolved && !vaultLocked && pendingImports.isNotEmpty() && !editor.importing) {
        // Asked once for all of them: each stays a PDF, or each becomes a note.
        fun land(asPdf: Boolean) {
            scope.launch {
                val n = editor.commitImportsAsync(root, createDocId, asPdf)
                refreshKey++
                if (n > 0) editor.message = context.resources.getQuantityString(R.plurals.imported_pdfs, n, n)
            }
        }
        // The Preferences answer stands in for the question when one is set.
        if (prefs.importPdfAs != "ask") {
            LaunchedEffect(pendingImports) { land(asPdf = prefs.importPdfAs == "pdf") }
        } else {
            SheetDialog(
                title = pluralStringResource(R.plurals.import_pdfs_title, pendingImports.size, pendingImports.size),
                onDismiss = { editor.requestImports(emptyList()) },
                foot = {
                    DialogButtons {
                        DialogButton(stringResource(R.string.keep_as_pdf), ButtonKind.CHOICE) { land(asPdf = true) }
                        DialogButton(stringResource(R.string.make_a_note), ButtonKind.CHOICE) { land(asPdf = false) }
                    }
                    SheetButton(stringResource(R.string.cancel), Modifier.fillMaxWidth()) { editor.requestImports(emptyList()) }
                },
            )
        }
    }
    LaunchedEffect(pendingImports, vaultLocked) {
        if (pendingImports.isNotEmpty()) {
            if (vaultLocked) {
                editor.say(context.getString(R.string.vault_destination_locked))
            }
        }
    }

    val pendingImport = editor.pendingImport
    // Clear any stale error when a fresh name dialog opens for a new operation.
    LaunchedEffect(createMode, pendingImport, renaming) { fieldError = null }
    // A locked folder allows no creation at all; its gate owns the screen instead.
    // A new note gets the full-screen New note; it opens once it is made.
    if (vaultResolved && !vaultLocked && createMode == CreateMode.FILE && pendingImport == null && !editor.importing) {
        var busy by remember { mutableStateOf(false) }
        NewNoteScreen(
            editor = editor,
            folderName = stack.lastOrNull()?.second ?: rootName ?: stringResource(R.string.folder),
            initialName = remember { nextUntitled(editor, editor.cachedChildren(root, createDocId)) },
            error = fieldError,
            busy = busy,
            onImportTemplate = { callsNow.value.importTemplate() },
            onTemplateFromImage = { callsNow.value.templateFromImage(it) },
            onCreate = { n, setup ->
                busy = true
                scope.launch {
                    val uri = withContext(Dispatchers.IO) { editor.createNoteFile(root, createDocId, n, setup) }
                    busy = false
                    if (uri != null) {
                        fieldError = null
                        onCreateMode(CreateMode.NONE)
                        refreshKey++
                        callsNow.value.openFile(uri)
                    } else {
                        fieldError = context.getString(R.string.err_create_note)
                    }
                }
            },
            onClose = { fieldError = null; onCreateMode(CreateMode.NONE) },
        )
    }
    // A new painting gets the full-screen New Painting setup (paper size/shape, orientation and
    // drawing reference); it opens once it is made.
    if (vaultResolved && !vaultLocked && createMode == CreateMode.PAINT && pendingImport == null && !editor.importing) {
        var busy by remember { mutableStateOf(false) }
        NewPaintingScreen(
            editor = editor,
            folderName = stack.lastOrNull()?.second ?: rootName ?: stringResource(R.string.folder),
            initialName = remember { nextUntitled(editor, editor.cachedChildren(root, createDocId)) },
            error = fieldError,
            busy = busy,
            onCreate = { n, setup ->
                busy = true
                scope.launch {
                    val uri = withContext(Dispatchers.IO) { editor.createBlankPaintFile(root, createDocId, n, setup) }
                    busy = false
                    if (uri != null) {
                        fieldError = null
                        onCreateMode(CreateMode.NONE)
                        refreshKey++
                        val display = com.xnotes.core.util.DocumentKind.withSuffix(
                            if (n.isBlank()) nextUntitled(editor, editor.cachedChildren(root, createDocId)) else n,
                            com.xnotes.core.util.DocumentKind.CANVAS,
                        )
                        calls.openPainting(uri, display)
                    } else {
                        fieldError = context.getString(R.string.err_create_painting)
                    }
                }
            },
            onClose = { fieldError = null; onCreateMode(CreateMode.NONE) },
        )
    }
    // Picking a saved note/canvas template creates a copy in the folder on screen (or in Templates).
    if (vaultResolved && !vaultLocked && createMode == CreateMode.TEMPLATE) {
        NoteTemplateDialog(editor, root, onDismiss = { onCreateMode(CreateMode.NONE) }) { t ->
            scope.launch {
                val uri = withContext(Dispatchers.IO) { editor.createFromNoteTemplate(root, createDocId, t) }
                onCreateMode(CreateMode.NONE)
                if (uri != null) {
                    refreshKey++
                    calls.openFile(uri)
                } else {
                    opError = context.getString(R.string.err_create_note)
                }
            }
        }
    }
    // Name entry for a new canvas, new folder, or a pending PDF import. Hidden while an import is
    // actually being written, so only the "Importing…" dialog shows. Also hidden in a locked
    // folder: nothing can be created there until it is unlocked.
    if (vaultResolved && !vaultLocked && (createMode == CreateMode.CANVAS || createMode == CreateMode.FOLDER || pendingImport != null) && !editor.importing) {
        val isFolder = pendingImport == null && createMode == CreateMode.FOLDER
        // A PDF coming in is asked whether it stays a PDF unless Preferences already says; text only ever becomes a note.
        val pdfIn = pendingImport != null && !pendingImport.markdown
        val keepPdf = pdfIn && prefs.importPdfAs == "pdf"
        val default = when {
            pendingImport != null -> pendingImport.defaultName // import names default to the source file
            createMode == CreateMode.FILE || createMode == CreateMode.CANVAS ->
                nextUntitled(editor, editor.cachedChildren(root, createDocId))
            else -> "" // new folder
        }
        NameDialog(
            title = when {
                pendingImport != null -> pendingImport.title ?: stringResource(R.string.import_title)
                isFolder -> stringResource(R.string.new_folder)
                createMode == CreateMode.CANVAS -> stringResource(R.string.new_canvas)
                else -> stringResource(R.string.new_note)
            },
            initial = default,
            confirmLabel = when {
                pendingImport == null -> stringResource(R.string.create)
                pendingImport.markdown -> stringResource(R.string.save)
                keepPdf -> stringResource(R.string.keep_as_pdf)
                else -> stringResource(R.string.make_a_note)
            },
            secondLabel = if (pdfIn && prefs.importPdfAs == "ask") stringResource(R.string.keep_as_pdf) else null,
            onSecond = { n ->
                scope.launch {
                    val uri = editor.commitImportAsync(root, pendingImport?.parentDocId ?: createDocId, n, asPdf = true)
                    when {
                        uri != null -> refreshKey++
                        editor.pendingImport != null -> fieldError = context.getString(
                            if (editor.lastImportError == PdfOpenError.PASSWORD) R.string.err_pdf_password else R.string.err_save_that_note,
                        )
                    }
                }
            },
            placeholder = if (isFolder) stringResource(R.string.folder_name) else null,
            allowEmpty = !isFolder, // a folder needs a name; a blank note name becomes "untitled_N"
            error = fieldError,
            onConfirm = { n ->
                when {
                    pendingImport != null -> scope.launch {
                        // Land the import in the current folder; it opens only when the user taps it.
                        // commitImportAsync drives the "Importing…" dialog and runs the copy off-thread.
                        val uri = editor.commitImportAsync(root, pendingImport.parentDocId ?: createDocId, n, asPdf = keepPdf)
                        when {
                            uri != null -> refreshKey++
                            editor.pendingImport != null -> fieldError = context.getString( // genuine failure; keep the prompt
                                if (editor.lastImportError == PdfOpenError.PASSWORD) R.string.err_pdf_password else R.string.err_save_that_note,
                            )
                            // else: cancelled — the prompt already dismissed (pendingImport cleared)
                        }
                    }
                    isFolder -> scope.launch {
                        val ok = withContext(Dispatchers.IO) { editor.createFolder(root, createDocId, n) }
                        if (ok) { onCreateMode(CreateMode.NONE); refreshKey++ } else fieldError = context.getString(R.string.err_create_folder)
                    }
                    createMode == CreateMode.CANVAS -> scope.launch {
                        val uri = withContext(Dispatchers.IO) { editor.createBlankCanvasFile(root, createDocId, n) }
                        if (uri != null) { onCreateMode(CreateMode.NONE); refreshKey++; calls.openFile(uri) } else fieldError = context.getString(R.string.err_create_canvas)
                    }
                }
            },
            onDismiss = { fieldError = null; if (pendingImport != null) editor.cancelImport() else onCreateMode(CreateMode.NONE) },
        )
    }
    // A scan/photo/PDF picked for "trace into strokes": its preview + conversion dialog.
    // Hidden in a locked folder like every other creation path.
    val pendingTrace = editor.pendingTrace
    if (vaultResolved && !vaultLocked && pendingTrace != null && !editor.importing) {
        TraceScanDialog(
            editor = editor,
            request = pendingTrace,
            root = root,
            parentDocId = pendingTrace.parentDocId ?: currentDocId,
            onClose = { editor.clearTrace() },
            onDone = { uri -> editor.clearTrace(); refreshKey++; callsNow.value.openFile(uri) },
        )
    }
    // A photo just taken for "trace from camera": corner adjustment first, then
    // tracing or a filtered save. Hidden in a locked folder like every creation path.
    val pendingCam = editor.pendingCameraScan
    if (vaultResolved && !vaultLocked && pendingCam != null && !editor.importing) {
        ScanCaptureDialog(
            editor = editor,
            photo = pendingCam.file,
            initialName = pendingCam.name,
            root = root,
            parentDocId = currentDocId,
            onClose = { pendingCam.file.delete(); editor.clearCameraScan() },
            onRetake = { pendingCam.file.delete(); editor.clearCameraScan(); callsNow.value.traceCamera() },
            onTraceStrokes = { warped, name ->
                pendingCam.file.delete()
                editor.requestTrace(
                    android.net.Uri.fromFile(warped).toString(),
                    "$name.jpg", "image/jpeg", currentDocId, file = warped,
                )
                editor.clearCameraScan()
            },
            onSaved = { uri -> editor.clearCameraScan(); refreshKey++; callsNow.value.openFile(uri) },
        )
    }
    // A multi-page scan session started from inside a note: tune every page,
    // then place them all on the note. Hidden in a locked folder like every
    // other creation path.
    val scanSession = editor.scanSession
    if (vaultResolved && !vaultLocked && scanSession != null && !editor.importing) {
        ScanSessionDialog(
            session = scanSession,
            onClose = { editor.clearScanSession() },
        )
    }
    if (createMode == CreateMode.ENCRYPTED_FOLDER) {
        EncryptedFolderDialog(
            error = fieldError,
            busy = vaultBusy,
            onConfirm = { name, password, params ->
                vaultBusy = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        editor.createEncryptedFolder(root, currentDocId, name, password, params)
                    }
                    vaultBusy = false
                    when (result) {
                        VaultCreateResult.CREATED -> { fieldError = null; onCreateMode(CreateMode.NONE); refreshKey++ }
                        VaultCreateResult.NESTED -> fieldError = context.getString(R.string.err_nested_vault)
                        VaultCreateResult.FAILED -> fieldError = context.getString(R.string.err_create_folder)
                    }
                }
            },
            onDismiss = { if (!vaultBusy) { fieldError = null; onCreateMode(CreateMode.NONE) } },
        )
    }
    // Either pane can be the one whose open hit the locked folder; the prompt must act on that pane.
    val promptEditor = editor.vaultPrompt?.let { editor }
        ?: editor.secondary?.takeIf { it.vaultPrompt != null }
    lockVaultRequest?.let { id ->
        LockVaultDialog(
            onConfirm = {
                lockVaultRequest = null
                editor.lockVault(id)
            },
            onDismiss = { lockVaultRequest = null },
        )
    }
    val unlockId = promptEditor?.vaultPrompt ?: vaultFolderId.takeIf { askUnlock }
    if (unlockId != null) {
        val promptPane = promptEditor ?: editor
        UnlockVaultDialog(
            error = fieldError,
            busy = vaultBusy,
            folderName = if (askUnlock) stack.lastOrNull()?.second ?: rootName else null,
            onConfirm = { password ->
                vaultBusy = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { editor.unlockVault(root, unlockId, password) }
                    vaultBusy = false
                    if (ok) {
                        fieldError = null
                        askUnlock = false
                        // The open that hit the locked folder was remembered; carry it through now.
                        promptPane.reopenPendingVault(unlockId)
                        refreshKey++
                    } else fieldError = context.getString(R.string.err_unlock_folder)
                }
            },
            onDismiss = {
                if (!vaultBusy) {
                    fieldError = null
                    askUnlock = false
                    (promptEditor ?: editor).clearVaultPrompt()
                }
            },
        )
    }
    pgpExport?.let { entry ->
        PgpExportDialog(
            editor = editor,
            fileName = entry.name,
            busy = pgpBusy,
            error = fieldError,
            onConfirm = { recipient, signer, pass ->
                pgpBusy = true
                scope.launch {
                    val message = withContext(Dispatchers.IO) {
                        runCatching {
                            val plain = editor.plainDocumentBytes(entry.documentUri)
                            if (plain == null) {
                                error(
                                    if (editor.lockedVaultId(entry.documentUri) != null) context.getString(R.string.err_vault_locked)
                                    else context.getString(R.string.err_import_pgp),
                                )
                            }
                            try {
                                editor.pgp.encryptAndSign(plain, entry.name, recipient, signer, pass)
                            } finally {
                                plain.fill(0)
                                pass.fill('\u0000')
                            }
                        }
                    }
                    pgpBusy = false
                    message.onSuccess { bytes ->
                        fieldError = null
                        pgpExport = null
                        pendingPgp = bytes
                        val stem = entry.name.substringBeforeLast('.')
                        savePgp.launch("$stem.pgp")
                    }.onFailure {
                        fieldError = it.message ?: context.getString(R.string.err_import_pgp)
                    }
                }
            },
            onDismiss = { if (!pgpBusy) { fieldError = null; pgpExport = null } },
        )
    }
    pgpImport?.let { packet ->
        PgpImportDialog(
            editor = editor,
            busy = pgpBusy,
            error = fieldError,
            onConfirm = { secret, pass ->
                pgpBusy = true
                scope.launch {
                    val lockedFirst = withContext(Dispatchers.IO) { editor.isLockedFolder(root, currentDocId) }
                    if (lockedFirst) {
                        pgpBusy = false
                        packet.fill(0)
                        pgpImport = null
                        pass.fill('\u0000')
                        editor.message = context.getString(R.string.vault_destination_locked)
                        return@launch
                    }
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            try {
                                val opened = editor.pgp.decryptAndVerify(packet, secret, pass)
                                try {
                                    val uri = editor.importPlainNote(
                                        opened.plain, root, currentDocId, safeImportedStem(opened.fileName),
                                    )
                                    if (uri == null) error("save")
                                    opened.signerUserId
                                } finally {
                                    // The decrypted note may be large; wipe it whichever path we leave by.
                                    opened.plain.fill(0)
                                }
                            } finally {
                                pass.fill('\u0000')
                            }
                        }
                    }
                    pgpBusy = false
                    packet.fill(0)
                    pgpImport = null
                    result.onSuccess { who ->
                        fieldError = null
                        refreshKey++
                        editor.message = context.getString(R.string.imported_verified, who)
                    }.onFailure {
                        fieldError = null
                        editor.message = it.message ?: context.getString(R.string.err_import_pgp)
                    }
                }
            },
            onDismiss = { if (!pgpBusy) { packet.fill(0); pgpImport = null; fieldError = null } },
        )
    }

    namingColor?.let { c -> ColorNameDialog(editor, c) { namingColor = null } }
    if (converting != null) com.xnotes.SpinnerDialog(stringResource(R.string.converting_to_note)) { converting?.cancel(); converting = null }

    deletingCloud?.let { p -> DeleteFromDriveDialog(editor, p) { deletingCloud = null } }
    resolving?.let { p -> SyncQuestionSheet(editor, p) { resolving = null } }
    confirmFolder?.let { go ->
        SheetDialog(
            title = stringResource(R.string.sync_change_folder_title),
            onDismiss = { confirmFolder = null },
            text = stringResource(R.string.sync_change_folder_body),
            foot = {
                ConfirmButtons(stringResource(R.string.sync_continue), { confirmFolder = null }) {
                    confirmFolder = null
                    go()
                }
            },
        )
    }

    renaming?.let { entry ->
        NameDialog(
            title = if (entry.isDir) stringResource(R.string.rename_folder) else stringResource(R.string.rename_note),
            initial = entryLabel(entry),
            confirmLabel = stringResource(R.string.rename),
            allowEmpty = false,
            error = fieldError,
            onConfirm = { raw ->
                val kind = DocumentKind.ofName(entry.name)
                val newName = when {
                    entry.isDir -> raw
                    kind != null -> DocumentKind.withSuffix(DocumentKind.stripSuffix(raw), kind)
                    // A reader file that lost its extension would drop out of the explorer, so keep the old one.
                    !ReaderKind.isReadable(raw) -> "$raw.${entry.name.substringAfterLast('.')}"
                    else -> raw
                }
                // Renames touch the open-note binding (Compose state) so run on the main thread.
                if (editor.renameDocument(entry.documentUri, newName)) {
                    renaming = null
                    // Carry the colour code and metadata to the new name (sidecar is keyed by name), then re-list.
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            if (entry.color != null) editor.moveItemColor(root, entry.parentDocId, entry.name, newName)
                            editor.moveItemMetadata(root, entry.parentDocId, entry.name, newName)
                        }
                        refreshKey++
                    }
                } else {
                    fieldError = context.getString(if (entry.isDir) R.string.err_rename_folder else R.string.err_rename_note)
                }
            },
            onDismiss = { renaming = null },
        )
    }

    merging?.let { items ->
        MergeDialog(
            initial = context.getString(R.string.merged_name, DocumentKind.stripSuffix(items.first().name)),
            onConfirm = { name, trashOriginals ->
                merging = null
                selection.clear()
                scope.launch {
                    val uri = editor.mergeNotes(items.map { it.documentUri }, root, currentDocId, name)
                    if (uri == null) opError = context.getString(R.string.err_merge_notes)
                    else if (trashOriginals) remove(items)
                    refreshKey++
                }
            },
            onDismiss = { merging = null },
        )
    }

    moving?.let { items ->
        val movingFolders = remember(items) { items.filter { it.isDir }.map { editor.browseDocId(it.documentUri) } }
        FolderPickerDialog(
            editor, root, rootName ?: stringResource(R.string.folder),
            title = if (items.size == 1) stringResource(R.string.move_one_to, entryLabel(items.first())) else pluralStringResource(R.plurals.move_items_to, items.size, items.size),
            confirmLabel = stringResource(R.string.move_here),
            start = stack.toList(),
            blocked = { id -> movingFolders.any { com.xnotes.core.util.DocKeys.within(id, it) } },
            onPick = { target ->
                moving = null
                scope.launch {
                    val nested = withContext(Dispatchers.IO) {
                        val dstVault = editor.vaultHere(root, target) != null
                        dstVault && items.any { it.isDir && editor.isVaultFolder(root, editor.browseDocId(it.documentUri)) }
                    }
                    if (nested) {
                        opError = context.getString(R.string.err_nested_vault)
                        return@launch
                    }
                    val locked = withContext(Dispatchers.IO) { editor.isLockedFolder(root, target) }
                    if (locked) {
                        opError = context.getString(R.string.vault_destination_locked)
                        return@launch
                    }
                    val moved = withContext(Dispatchers.IO) { editor.moveEntriesInto(root, items, target) }
                    selection.clear(); refreshKey++
                    opError = if (moved < items.size) context.getString(R.string.err_move_some) else null
                }
            },
            onDismiss = { moving = null },
        )
    }

    previewing?.let { e -> FilePreviewDialog(body, e, pathText.takeIf { !flat }, previewActions(e)) { previewing = null } }

    fun saveNoteMeta(target: BrowseEntry, raw: NoteMeta) {
        val meta = raw.normalized()
        editingMeta = null
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                editor.setNoteMetadata(root, target.parentDocId, target.fileId.takeIf { it.isNotEmpty() } ?: target.name, if (meta.isEmpty) null else meta)
            }
            if (!ok) {
                opError = context.getString(R.string.err_note_metadata)
                return@launch
            }
            fun BrowseEntry.updated(): BrowseEntry =
                if (documentUri == target.documentUri) copy(abstractText = meta.abstractText, keywords = meta.keywords) else this
            inspecting = inspecting?.updated()
            previewing = previewing?.updated()
            for (i in selection.indices) selection[i] = selection[i].updated()
            refreshKey++
        }
    }

    inspecting?.let { e ->
        NoteInfoDialog(body, e, onDismiss = { inspecting = null }, onEditMeta = { editingMeta = e }, noteId = e.fileId.takeIf { it.isNotEmpty() }, noteTitle = e.name.substringBeforeLast('.'))
    }
    editingMeta?.let { e ->
        NoteMetaDialog(
            initial = NoteMeta(e.abstractText, e.keywords),
            noteId = e.fileId.takeIf { it.isNotEmpty() },
            noteTitle = e.name.substringBeforeLast('.'),
            onDismiss = { editingMeta = null },
            onSave = { saveNoteMeta(e, it) },
        )
    }
    if (llmAbstracting != null) {
        com.xnotes.SpinnerDialog(stringResource(R.string.llm_abstract_progress)) {
            llmAbstractCancel?.set(true)
            llmAbstractCancel = null
            llmAbstracting = null
        }
    }

    pendingDelete?.let { targets ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.delete_confirm_title)) },
            text = {
                Text(
                    if (targets.size == 1) stringResource(R.string.delete_one_confirm, entryLabel(targets.first()))
                    else pluralStringResource(R.plurals.delete_items_confirm, targets.size, targets.size),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val items = targets.toList()
                    pendingDelete = null; selection.clear(); opError = null
                    // Close their tabs before the files are gone, so no tab outlives its note.
                    callsNow.value.closeTabsForDeletion(items.map { it.documentUri })
                    scope.launch {
                        val allOk = withContext(Dispatchers.IO) {
                            var ok = true
                            items.forEach { e ->
                                if (editor.deleteDocument(e.documentUri)) {
                                    // Drop its colour entry from the parent sidecar (a deleted folder's
                                    // own sidecar goes with it).
                                    val key = e.fileId.takeIf { it.isNotEmpty() } ?: e.name
                                    if (e.color != null) editor.setItemColor(root, e.parentDocId, key, null)
                                    if (!e.isDir) editor.setNoteMetadata(root, e.parentDocId, key, null)
                                } else {
                                    ok = false
                                }
                            }
                            ok
                        }
                        refreshKey++
                        if (!allOk) opError = context.getString(R.string.err_delete_some)
                    }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Height of the search pill (also its rounded-end radius via CircleShape), and the idle icon's width. */
private val SEARCH_HEIGHT = 40.dp

/**
 * The explorer's recursive name filter. Idle it's a bare magnifier like the header's other icons; tapped,
 * it eases out into a rounded pill of [expandedWidth] holding the field and stops (no overshoot). Tapping
 * outside drops focus, which clears the query and lets it ease back. A trailing ✕ does the same by hand,
 * and so does Back once the keyboard is down; the keyboard's Search key only hides the keyboard.
 */
@Composable
internal fun ExplorerSearchField(query: String, onQueryChange: (String) -> Unit, expandedWidth: Dp, lift: () -> Float = { 0f }) {
    val palette = LocalPalette.current
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // `active` bootstraps the field into composition on tap so its FocusRequester can grab focus;
    // `focused` is the real focus state. Either keeps the pill expanded.
    var active by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val expanded = active || focused
    // Open and close in place: a 260 ms width animation delayed showing the field and made the
    // header feel unresponsive while the rest of the page was already interactive.
    val open = if (expanded) 1f else 0f
    val surface = panelColors().sheet
    val border = palette.border.toComposeColor()
    val shape = MaterialTheme.shapes.large
    LaunchedEffect(active) { if (active) runCatching { focus.requestFocus() } }
    // Back exits the search
    BackHandler(enabled = expanded) { focusManager.clearFocus() }
    Row(
        Modifier
            .width(lerp(SEARCH_HEIGHT, expandedWidth, open))
            .height(SEARCH_HEIGHT)
            // The pill's backing shows once it opens, or while files scroll under it; the shadow only for the latter.
            .floatingBacking({ maxOf(open, lift()) }, shape, surface, border, shadow = lift)
            .clip(shape)
            .clickable(enabled = !expanded, role = Role.Button) { active = true }
            .padding(horizontal = lerp(10.dp, 12.dp, open)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            XnotesIcons.search, stringResource(R.string.search_notes),
            tint = lerp(palette.text.toComposeColor(), palette.textDim.toComposeColor(), open),
            modifier = Modifier.size(lerp(20.dp, 18.dp, open)),
        )
        if (expanded) {
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = palette.text.toComposeColor(), fontSize = 14.sp),
                cursorBrush = SolidColor(palette.accent.toComposeColor()),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                modifier = Modifier.weight(1f)
                    .focusRequester(focus)
                    .onFocusChanged {
                        if (it.isFocused) {
                            focused = true
                            active = false // bootstrap done; `focused` holds it open now
                        } else {
                            if (focused) onQueryChange("") // a real blur (tap outside) ends the search
                            focused = false
                        }
                    },
            )
            if (query.isNotEmpty()) {
                Icon(
                    XnotesIcons.close, stringResource(R.string.clear_search),
                    tint = palette.textDim.toComposeColor(),
                    modifier = Modifier.size(16.dp).clip(CircleShape)
                        .clickable { onQueryChange(""); focusManager.clearFocus() },
                )
            }
        }
    }
}

@Composable
internal fun Crumb(text: String, current: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Text(
        text,
        color = (if (current) palette.text else palette.textDim).toComposeColor(),
        fontSize = 14.sp,
        maxLines = 1,
        modifier = Modifier.clip(MaterialTheme.shapes.extraSmall).clickable(onClick = onClick).padding(horizontal = 2.dp, vertical = 2.dp),
    )
}


private fun entryLabel(entry: BrowseEntry): String =
    if (entry.isDir) entry.name else com.xnotes.core.util.DocumentKind.stripSuffix(entry.name)

/** A file's last-edited date for the line beneath its tile (relative, e.g. "2 days ago"). */
private fun entryDate(entry: BrowseEntry): String =
    if (entry.modified > 0)
        android.text.format.DateUtils.getRelativeTimeSpanString(
            entry.modified, System.currentTimeMillis(), android.text.format.DateUtils.DAY_IN_MILLIS,
        ).toString()
    else ""

/** A colour-coded outline, deepened in the light theme like the accent (dark/oled keep it as stored). */
private fun codeOutline(c: Rgba, isDark: Boolean): Rgba = if (isDark) c else ColorMath.darkenForLight(c)

/** The per-entry overflow menu, grouped into topic submenus so both the three-dot and selection menus stay compact. */
@Composable
internal fun EntryMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onRename: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    onCut: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onSaveCopy: (() -> Unit)? = null,
    onExportPdf: (() -> Unit)? = null,
    convertLabel: Int? = null,
    onConvert: (() -> Unit)? = null,
    onExportSdocx: (() -> Unit)? = null,
    onConvertLatex: (() -> Unit)? = null,
    onConvertMarkdown: (() -> Unit)? = null,
    onExportPgp: (() -> Unit)? = null,
    onColor: ((Rgba?) -> Unit)? = null,
    pinned: Boolean = false,
    onTogglePin: (() -> Unit)? = null,
    notePinned: Boolean = false,
    onToggleNotePin: (() -> Unit)? = null,
    onNameColor: (() -> Unit)? = null,
    onMoveTo: (() -> Unit)? = null,
    onPreview: (() -> Unit)? = null,
    onInfo: (() -> Unit)? = null,
    onLlmAbstract: (() -> Unit)? = null,
    onConvertToNote: (() -> Unit)? = null,
    onImportInto: (() -> Unit)? = null,
    onSaveAsTemplate: (() -> Unit)? = null,
    onMerge: (() -> Unit)? = null,
    deleteLabel: String = stringResource(R.string.delete),
    /** Google Drive sync's rows for this item; they call the dismiss they are given. */
    syncRows: (@Composable (() -> Unit) -> Unit)? = null,
    /** Runs before an action selected from this menu, e.g. clearing the explorer's multi-selection. */
    onAction: () -> Unit = {},
) {
    // Submenus and the colour swatches swap the menu's contents in place, with a back row on top;
    // closing the menu resets them so it always reopens on the main list.
    var page by remember { mutableStateOf<String?>(null) }
    var showColors by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) { if (!expanded) { page = null; showColors = false } }
    val tutorialEditor = LocalTutorialEditor.current
    val tutorialDemo = tutorialEditor?.tutorialOpen == true &&
        (tutorialEditor.tutorialStep == TutorialStep.HOME_NOTE_MENU || tutorialEditor.tutorialStep == TutorialStep.HOME_ENCRYPTED_SHARE)
    val run: (() -> Unit) -> () -> Unit = { f -> { if (tutorialDemo) onDismiss() else { onDismiss(); onAction(); f() } } }
    val colourRows = listOfNotNull(
        onColor?.let { EntryMenuRow(stringResource(R.string.colour_code), XnotesIcons.palette) { showColors = true; page = null } },
        onNameColor?.let { EntryMenuRow(stringResource(R.string.name_colour_ellipsis), XnotesIcons.palette, run(it)) },
    )
    val organizeRows = listOfNotNull(
        onMoveTo?.let { EntryMenuRow(stringResource(R.string.move_to_folder_ellipsis), XnotesIcons.moveToFolder, run(it)) },
        onCopy?.let { EntryMenuRow(stringResource(R.string.copy), XnotesIcons.copy, run(it)) },
        onCut?.let { EntryMenuRow(stringResource(R.string.cut), XnotesIcons.cut, run(it)) },
        onMerge?.let { EntryMenuRow(stringResource(R.string.merge_ellipsis), XnotesIcons.merge, run(it)) },
    )
    val convertToNote = onConvertToNote ?: if (convertLabel == R.string.convert_to_note) onConvert else null
    val useInRows = listOfNotNull(
        onLlmAbstract?.let { EntryMenuRow(stringResource(R.string.llm_to_abstract), XnotesIcons.idea, run(it)) },
        onConvertLatex?.let { EntryMenuRow(stringResource(R.string.convert_handwritten_latex), XnotesIcons.edit, run(it)) },
        onConvertMarkdown?.let { EntryMenuRow(stringResource(R.string.convert_handwritten_markdown), XnotesIcons.edit, run(it)) },
        onSaveAsTemplate?.let { EntryMenuRow(stringResource(R.string.save_as_template), XnotesIcons.layers, run(it)) },
        onImportInto?.let { EntryMenuRow(stringResource(R.string.import_into_note), XnotesIcons.importDoc, run(it)) },
        convertToNote?.let { EntryMenuRow(stringResource(R.string.convert_to_note), XnotesIcons.edit, run(it)) },
    )
    val exportRows = listOfNotNull(
        onSaveCopy?.let { EntryMenuRow(stringResource(R.string.save_copy_ellipsis), XnotesIcons.save, run(it)) },
        onExportPdf?.let { EntryMenuRow(stringResource(R.string.export_pdf), XnotesIcons.pdf, run(it)) },
        if (convertLabel == R.string.convert_to_pdf) {
            onConvert?.let { EntryMenuRow(stringResource(R.string.convert_to_pdf), XnotesIcons.pdfFile, run(it)) }
        } else null,
        onExportSdocx?.let { EntryMenuRow(stringResource(R.string.export_sdocx), XnotesIcons.exportDoc, run(it)) },
        onExportPgp?.let { EntryMenuRow(stringResource(R.string.export_pgp), XnotesIcons.lock, run(it)) },
    )
    val groups = listOf(
        EntryMenuGroup("colour", R.string.colour, XnotesIcons.palette, colourRows),
        EntryMenuGroup("organize", R.string.menu_organize, XnotesIcons.moveToFolder, organizeRows),
        EntryMenuGroup("use_in", R.string.use_in, XnotesIcons.layers, useInRows),
        EntryMenuGroup("export", R.string.menu_export, XnotesIcons.exportDoc, exportRows),
    )
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.PopupProperties(
            focusable = !tutorialDemo,
            dismissOnBackPress = !tutorialDemo,
            dismissOnClickOutside = !tutorialDemo,
        ),
    ) {
        val open = groups.firstOrNull { it.id == page }
        when {
            showColors -> ColorCodeMenuContent(onBack = { showColors = false }) { c -> onDismiss(); if (!tutorialDemo) { onAction(); onColor?.invoke(c) } }
            open != null -> {
                MenuBack(stringResource(open.title)) { page = null }
                for (r in open.rows) MenuItem(r.label, r.icon, onClick = r.action)
            }
            else -> {
                var topRows = 0
                if (onInfo != null) {
                    MenuItem(stringResource(R.string.file_info), XnotesIcons.info, onClick = run(onInfo)); topRows++
                }
                if (onPreview != null) {
                    MenuItem(stringResource(R.string.preview), XnotesIcons.view, onClick = run(onPreview)); topRows++
                }
                if (onShare != null) {
                    MenuItem(stringResource(R.string.share), XnotesIcons.share, onClick = run(onShare)); topRows++
                }
                if (syncRows != null) {
                    syncRows.invoke { onDismiss(); onAction() }; topRows++
                }
                if (topRows > 0) MenuDivider()
                if (onRename != null) MenuItem(stringResource(R.string.rename), XnotesIcons.edit, onClick = run(onRename))
                if (onTogglePin != null) {
                    MenuItem(stringResource(if (pinned) R.string.unpin_from_sidebar else R.string.pin_to_sidebar), XnotesIcons.pin, onClick = run(onTogglePin))
                }
                if (onToggleNotePin != null) {
                    MenuItem(stringResource(if (notePinned) R.string.unpin_from_top else R.string.pin_to_top), XnotesIcons.pin, onClick = run(onToggleNotePin))
                }
                // A group with a single entry shows that entry itself rather than a submenu of one.
                for (g in groups) when (g.rows.size) {
                    0 -> Unit
                    1 -> g.rows[0].let { MenuItem(it.label, it.icon, onClick = it.action) }
                    else -> MenuItem(stringResource(g.title), g.icon, more = true, onClick = { page = g.id })
                }
                if (onDelete != null) {
                    MenuDivider()
                    MenuItem(deleteLabel, XnotesIcons.trash, danger = true, onClick = run(onDelete))
                }
            }
        }
    }
}

private class EntryMenuRow(val label: String, val icon: ImageVector, val action: () -> Unit)

private class EntryMenuGroup(val id: String, val title: Int, val icon: ImageVector, val rows: List<EntryMenuRow>)

/** Step each deeper card down-and-right by this much so the stack reads as a tidy pile. */
private val DRAG_STACK_STEP = 8.dp

/**
 * A neat stack of the dragged notes drawn as full-size tile cards (same size as the grid tiles, taken
 * from the picked-up tile), trailing the finger while they're moved onto a folder.
 */
@Composable
private fun DragPreview(editor: Editor, items: List<BrowseEntry>, sizePx: IntSize, modifier: Modifier) {
    val density = LocalDensity.current
    val cardW = with(density) { sizePx.width.toDp() }
    val cardH = with(density) { sizePx.height.toDp() }
    // At most three cards; the primary note sits on top of the pile, the rest peek out behind it.
    val shown = items.take(3)
    val spread = DRAG_STACK_STEP * shown.lastIndex.coerceAtLeast(0)
    Box(modifier.size(cardW + spread, cardH + spread)) {
        for (i in shown.indices.reversed()) {
            val shift = DRAG_STACK_STEP * i
            StackedNoteCard(
                editor, shown[i],
                Modifier.offset(shift, shift).size(cardW, cardH).alpha(if (i == 0) 1f else 0.97f),
            )
        }
    }
}

/** One opaque card mirroring a file tile (thumbnail + name + date), for the dragged stack. */
@Composable
private fun StackedNoteCard(editor: Editor, entry: BrowseEntry, modifier: Modifier) {
    val palette = LocalPalette.current
    val thumb = editor.cachedNoteTile(entry.documentUri)
    val shape = MaterialTheme.shapes.medium
    Column(modifier.clip(shape).background(palette.desk.toComposeColor()).border(1.dp, palette.accent.toComposeColor(), shape)) {
        Box(Modifier.fillMaxWidth().weight(1f).background(palette.paper.toComposeColor())) {
            if (thumb != null) {
                Image(thumb, null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.matchParentSize())
            } else {
                Icon(XnotesIcons.file, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(32.dp).align(Alignment.Center))
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(entryLabel(entry), color = palette.text.toComposeColor(), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val date = entryDate(entry)
            if (date.isNotEmpty()) {
                Text(date, color = palette.textDim.toComposeColor(), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// --- shared bits ---

/** The new-note prompt: its name, page orientation and the toolbar's page-style controls (template, page colour), preset from the new-note defaults. */
@Composable
private fun NewNoteDialog(
    editor: Editor,
    initial: String,
    error: String?,
    onConfirm: (String, com.xnotes.core.model.PageStyle, Orientation) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    var text by remember { mutableStateOf(TextFieldValue(initial, selection = TextRange(0, initial.length))) }
    var style by remember { mutableStateOf(editor.newNoteStyle) }
    var orientation by remember { mutableStateOf(editor.preferences.defaultPageOrientation) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val confirm = { onConfirm(text.text.trim(), style, orientation) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_note)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(it, color = Color(0xFFE5534B)) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { confirm() }),
                    modifier = Modifier
                        .focusRequester(focus)
                        .onPreviewKeyEvent { ev ->
                            when {
                                ev.type != KeyEventType.KeyDown -> false
                                ev.key == Key.Enter || ev.key == Key.NumPadEnter -> { confirm(); true }
                                ev.key == Key.Escape -> { onDismiss(); true }
                                else -> false
                            }
                        },
                )
                StyleCaption(stringResource(R.string.pref_orientation))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ModeChip(stringResource(R.string.orientation_portrait), orientation == Orientation.PORTRAIT) { orientation = Orientation.PORTRAIT }
                    ModeChip(stringResource(R.string.orientation_landscape), orientation == Orientation.LANDSCAPE) { orientation = Orientation.LANDSCAPE }
                }
                Spacer(Modifier.size(12.dp))
                PageStyleControls(editor, style, editor.newNotePageMm(orientation)) { style = it }
            }
        },
        confirmButton = { TextButton(onClick = { confirm() }) { Text(stringResource(R.string.create)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        containerColor = palette.menuBg.toComposeColor(),
    )
}

/**
 * A small modal that asks for a single name, used for new notes, new folders, renames, and
 * naming a pending import. Pre-fills [initial] (fully selected so typing replaces it), confirms
 * on the keyboard's Done action or hardware Enter, and dismisses on Cancel, the scrim, or Esc.
 * When [allowEmpty] is false the confirm button stays disabled until something is typed; a
 * non-null [error] shows under the field and keeps the dialog open after a failed operation.
 * A non-null [onRemove] adds a Delete button before Cancel.
 */
@Composable
internal fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    placeholder: String? = null,
    allowEmpty: Boolean,
    error: String? = null,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    onRemove: (() -> Unit)? = null,
    removeLabel: String? = null,
    /** A second way to confirm, beside [confirmLabel], for a name that can be put to two uses. */
    secondLabel: String? = null,
    onSecond: (String) -> Unit = {},
    /** Optional extra controls under the name field (e.g. painting size chips). */
    extra: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    var text by remember { mutableStateOf(TextFieldValue(initial, selection = TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val confirm = {
        val n = text.text.trim()
        // With two ways to confirm, the keyboard's Done picks neither: the choice is the user's to make.
        if (secondLabel == null && (allowEmpty || n.isNotEmpty())) onConfirm(n)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    isError = error != null,
                    placeholder = placeholder?.let { { Text(it) } },
                    supportingText = error?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { confirm() }),
                    modifier = Modifier
                        .focusRequester(focus)
                        .onPreviewKeyEvent { ev ->
                            when {
                                ev.type != KeyEventType.KeyDown -> false
                                ev.key == Key.Enter || ev.key == Key.NumPadEnter -> { confirm(); true }
                                ev.key == Key.Escape -> { onDismiss(); true }
                                else -> false
                            }
                        },
                )
                extra?.invoke()
            }
        },
        confirmButton = {
            val ready = allowEmpty || text.text.isNotBlank()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (secondLabel != null) TextButton(onClick = { onSecond(text.text.trim()) }, enabled = ready) { Text(secondLabel) }
                TextButton(onClick = { onConfirm(text.text.trim()) }, enabled = ready) { Text(confirmLabel) }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onRemove != null) TextButton(onClick = onRemove) { Text(removeLabel ?: stringResource(R.string.delete)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

private const val PRESS_FILL_MS = 120L

/** Line glyph above a label in a bordered box; fills with the selection container while pressed. Matches the About pane buttons. */
@Composable
private fun PrimaryButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    // Keep the pressed fill visible for a minimum time so even a millisecond tap registers.
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(interaction) {
        val scope = this
        var pressedAt = 0L
        var clearJob: Job? = null
        interaction.interactions.collect { event ->
            when (event) {
                is PressInteraction.Press -> {
                    clearJob?.cancel()
                    pressedAt = System.currentTimeMillis()
                    pressed = true
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    val remaining = PRESS_FILL_MS - (System.currentTimeMillis() - pressedAt)
                    clearJob?.cancel()
                    clearJob = scope.launch {
                        if (remaining > 0) delay(remaining)
                        pressed = false
                    }
                }
            }
        }
    }
    val accent = palette.accent.toComposeColor()
    val onAccent = palette.selectionForeground.toComposeColor()
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier
            .clip(shape)
            .background(if (pressed) palette.selectionBackground.toComposeColor() else Color.Transparent)
            .border(1.dp, if (pressed) accent else palette.border.toComposeColor(), shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = if (pressed) onAccent else accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(8.dp))
        Text(
            label,
            color = if (pressed) onAccent else palette.text.toComposeColor(),
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
    }
}

/** What an empty explorer body says, the picture above it, and whether it offers to make something. */
private class EmptyState(val text: String, val art: EmptyArt? = null, val offersCreate: Boolean = false)

/**
 * Center gate for a locked encrypted folder: no files, no create actions, just the
 * locked message and an inline password field. Unlocking restores the normal body.
 */
@Composable
private fun LockedVaultPane(
    editor: Editor,
    root: String,
    vaultId: String,
    folderName: String,
    onUnlocked: () -> Unit,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember(vaultId) { mutableStateOf("") }
    var busy by remember(vaultId) { mutableStateOf(false) }
    var error by remember(vaultId) { mutableStateOf<String?>(null) }
    fun unlock() {
        if (busy || password.isEmpty()) return
        busy = true
        error = null
        val pass = password.toCharArray()
        password = ""
        scope.launch {
            val ok = withContext(Dispatchers.IO) { editor.unlockVault(root, vaultId, pass) }
            busy = false
            if (ok) {
                onUnlocked()
            } else {
                error = context.getString(R.string.err_unlock_folder)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val sheetShape = MaterialTheme.shapes.large
            Column(
                Modifier.widthIn(max = 380.dp).clip(sheetShape).background(panelColors().sheet)
                    .border(1.dp, palette.border.toComposeColor(), sheetShape)
                    .padding(horizontal = 22.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(54.dp).clip(CircleShape).background(panelColors().raised),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(XnotesIcons.lock, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(26.dp))
                }
                Text(
                    stringResource(R.string.vault_locked_title),
                    color = palette.text.toComposeColor(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(R.string.vault_locked_message),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                )
                PasswordDialogField(
                    value = password,
                    onValueChange = { password = it; error = null },
                    label = stringResource(R.string.password),
                    error = error,
                    enabled = !busy,
                    onDone = { unlock() },
                )
                SheetButton(
                    label = stringResource(R.string.unlock_folder),
                    modifier = Modifier.fillMaxWidth(),
                    kind = ButtonKind.CONFIRM,
                    enabled = !busy && password.isNotEmpty(),
                    onClick = { unlock() },
                )
                Text(
                    stringResource(R.string.vault_locked_hint),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                )
                if (folderName.isNotBlank()) {
                    Text(
                        folderName,
                        color = palette.textDim.toComposeColor(),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** An empty body: a picture, what is (not) here, and ways to fill it; scrolls when the window is short. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmptyPane(text: String, art: EmptyArt? = null, actions: (@Composable FlowRowScope.() -> Unit)? = null) {
    val palette = LocalPalette.current
    val sheetShape = MaterialTheme.shapes.large
    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(
                Modifier.widthIn(max = 440.dp).clip(sheetShape).background(panelColors().sheet)
                    .border(1.dp, palette.border.toComposeColor(), sheetShape)
                    .padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (art != null) {
                    EmptyIllustration(art)
                    Spacer(Modifier.height(18.dp))
                }
                Text(text, color = palette.textDim.toComposeColor(), fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 360.dp))
                if (actions != null) {
                    Spacer(Modifier.height(20.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        content = actions,
                    )
                }
            }
        }
    }
}

/**
 * A PGP message's file name comes from the sender, so treat it as a label rather than a path:
 * drop directory components and control characters, cap its length, and leave a useful default.
 */
private fun safeImportedStem(raw: String): String =
    raw.substringAfterLast('/').substringAfterLast('\\')
        .substringBeforeLast('.')
        .filterNot { it.isISOControl() }
        .trim()
        .take(120)
        .ifBlank { "Imported" }

/** Names the note that selected notes merge into, and whether the originals go to trash after. */
@Composable
private fun MergeDialog(initial: String, onConfirm: (String, Boolean) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    var trash by remember { mutableStateOf(false) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.merge_notes)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { trash = !trash }) {
                    androidx.compose.material3.Checkbox(checked = trash, onCheckedChange = { trash = it })
                    Text(stringResource(R.string.merge_trash_originals))
                }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name.trim(), trash) }) { Text(stringResource(R.string.merge)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
