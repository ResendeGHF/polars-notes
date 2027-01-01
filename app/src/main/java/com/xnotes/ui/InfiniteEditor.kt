package com.xnotes.ui

import android.content.Context
import android.os.Trace
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.xnotes.R
import com.xnotes.canvas.InteractionController
import com.xnotes.canvas.ItemClipboard
import com.xnotes.canvas.isBehindHighlighter
import com.xnotes.core.fill.ColorDrop
import com.xnotes.core.fill.DropAction
import com.xnotes.core.fill.FillGrid
import com.xnotes.core.geometry.Affine
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.history.Command
import com.xnotes.core.history.CompositeCommand
import com.xnotes.core.history.EditLabel
import com.xnotes.core.history.BoxBase
import com.xnotes.core.history.BoxEdit
import com.xnotes.core.history.EditText
import com.xnotes.core.history.FlowSplice
import com.xnotes.core.history.RebaseBox
import com.xnotes.core.history.RestyleBox
import com.xnotes.core.history.History
import com.xnotes.core.history.LockItems
import com.xnotes.core.history.RefillShapes
import com.xnotes.core.history.RestyleItems
import com.xnotes.core.history.RestyleHighlighters
import com.xnotes.core.history.SetItemLayer
import com.xnotes.core.infinite.AddCanvasItem
import com.xnotes.core.infinite.AddCanvasItems
import com.xnotes.core.infinite.CanvasBackground
import com.xnotes.core.infinite.CanvasSelection
import com.xnotes.core.infinite.CanvasViewport
import com.xnotes.core.infinite.EraseCanvasItems
import com.xnotes.core.infinite.InsertCanvasItem
import com.xnotes.core.infinite.MeshPart
import com.xnotes.core.infinite.MeshedItem
import com.xnotes.core.infinite.Minimap
import com.xnotes.core.infinite.OnCanvas
import com.xnotes.core.infinite.OverlayTessellator
import com.xnotes.core.infinite.ReplaceCanvasItems
import com.xnotes.core.infinite.StrokeTessellator
import com.xnotes.core.infinite.EraseSession
import com.xnotes.core.infinite.GlowSpec
import com.xnotes.core.infinite.InfiniteDocument
import com.xnotes.core.infinite.InkPass
import com.xnotes.core.infinite.ItemMesher
import com.xnotes.core.infinite.Lod
import com.xnotes.core.infinite.isRigidTextQuadMotion
import com.xnotes.core.infinite.textWrapChanged
import com.xnotes.core.infinite.textBitmapScale
import com.xnotes.core.infinite.textRasterZoomTier
import com.xnotes.core.infinite.shouldRefineTextBitmap
import com.xnotes.core.infinite.Waypoint
import com.xnotes.core.infinite.sameOrder
import com.xnotes.core.model.TableItem
import com.xnotes.core.model.BoxDefaults
import com.xnotes.core.model.BoxStyle
import com.xnotes.core.model.CanvasItem
import com.xnotes.core.model.ConnectorItem
import com.xnotes.core.model.DrawStyle
import com.xnotes.core.model.FunctionSpec
import com.xnotes.core.model.ImageData
import com.xnotes.core.model.ImageItem
import com.xnotes.core.model.PageLayers
import com.xnotes.core.model.deepCopy
import com.xnotes.core.model.forExport
import com.xnotes.core.model.deepCopyAll
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.Labelled
import com.xnotes.core.model.layerless
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.ShapeLabel
import com.xnotes.core.shapes.ShapeKind
import com.xnotes.core.model.Stroke
import com.xnotes.core.model.TapeItem
import com.xnotes.core.model.TextItem
import com.xnotes.core.model.TextStyle
import com.xnotes.core.pal.FontFace
import com.xnotes.core.pal.Renderer
import com.xnotes.core.pal.TextMeasurer
import com.xnotes.core.tools.InkPalette
import com.xnotes.core.tools.ShapeConfig
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolConfig
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.core.tools.ToolConversions
import com.xnotes.core.stroke.ShapeInk
import com.xnotes.core.vector.VectorMesher
import com.xnotes.gl.CanvasScene
import com.xnotes.gl.InfiniteCanvasView
import com.xnotes.ui.theme.Palette

/**
 * The infinite canvas's orchestrator, mirroring [Editor]'s role for the paged notebook: it owns the
 * document, the view, the history stack and the gesture layer, and exposes the Compose-observable
 * state the chrome reads.
 *
 * It is a sibling of [Editor], not a mode inside it. [Editor] is already the largest file in the
 * project and every file operation would have grown a document-type branch. It also deliberately
 * creates no temp directories of its own at construction: [Editor]'s constructor purges the shared
 * ones, so a second object doing the same would delete the open note's live files.
 */
/** How near ink a finger tap during playback may land to play from it, in dp. */
private const val INK_TAP_DP = 8.0

@Stable
class InfiniteEditor(context: Context) : ToolPopupHost, PenMenuHost, SelectionMenuHost, LongPressMenuHost, TextEditHost, ToastHost, ColorDropHost, AudioHost, CropHost, ZoomPillHost {

    private val appContext = context.applicationContext

    var document: InfiniteDocument = InfiniteDocument()
        private set

    lateinit var externalDrop: com.xnotes.platform.ExternalDrop.Receiver
        internal set

    val history = History()

    /** Host hook to clear a stale Math instance edit dialog that pointed at a now-deleted icon. */
    var onCheckStaleMathInstance: (() -> Unit)? = null

    private fun commandTouchesMathInstance(cmd: Command): Boolean {
        if (cmd.added().any { it is com.xnotes.core.model.MathStudioInstanceItem }) return true
        val touched = runCatching { cmd.touched { null } }.getOrNull()
        if (touched?.any { it.second is com.xnotes.core.model.MathStudioInstanceItem } == true) return true
        if (cmd is CompositeCommand && cmd.commands.any { commandTouchesMathInstance(it) }) return true
        return false
    }

    val view = InfiniteCanvasView(appContext)

    /** The front buffer wet ink goes into, above [view] and transparent whenever no pen is down. */
    val pad = com.xnotes.gl.GlWetPad(appContext)

    /**
     * During text resize, draw with the very same StaticLayout as paged XNote text.
     * Layout is inexpensive; vector triangulation is deferred until the gesture ends.
     */
    private val nativeTextResize = object : android.view.View(appContext) {
        var item: TextItem? = null

        init {
            setWillNotDraw(false)
            isClickable = false
            visibility = android.view.View.GONE
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
            val text = item ?: return
            if (text.text.isEmpty() && !text.box.visible) return
            val b = text.paintBounds()
            val at = view.viewport.contentToViewport(b.topLeft)
            val r = com.xnotes.platform.AndroidRenderer(canvas)
            r.save()
            r.translate(at.x, at.y)
            r.scale(view.viewport.zoom, view.viewport.zoom)
            r.translate(-b.left, -b.top)
            text.paint(r)
            r.restore()
        }
    }

    /**
     * The two surfaces, in order. They are siblings rather than one view because the canvas needs a
     * multisampled config and the front buffer cannot have one.
     */
    val surfaces = android.widget.FrameLayout(appContext).apply {
        addView(view, android.widget.FrameLayout.LayoutParams(-1, -1))
        addView(pad, android.widget.FrameLayout.LayoutParams(-1, -1))
        addView(nativeTextResize, android.widget.FrameLayout.LayoutParams(-1, -1))
    }

    val viewport: CanvasViewport get() = view.viewport

    val interaction = InfiniteInteraction(
        viewport = view.viewport,
        requestRender = { view.publish() },
        onViewChanged = { onViewChanged() },
        onPinchEngaged = { zoomPillShown++ },
        setInteractive = { active, linger -> view.setInteractive(active, linger) },
        keepWarm = { view.keepWarm() },
        configFor = { configFor(it) },
        onWetStroke = { publishWetStroke(it) },
        onCommitStroke = { commitStroke(it) },
        layerBlocked = { layerBlocked() },
        onCommitStickyStrokes = { strokes, target -> commitStickyStrokes(strokes, target) },
        onScribbleErase = { stroke, taken -> commitScribbleErase(stroke, taken) },
        onEraseBegin = { EraseSession(document) },
        onEraseEnd = { commitErase(it) },
        onEraseLifted = { maybeSwitchBackAfterErase() },
        onEraserCursor = { at, radius -> view.setEraserCursor(at, radius) },
        onPendingShape = { publishPendingShape(it) },
        onCommitShape = { commitItem(it) },
        onCreateTextBox = { from, to -> createTextBox(from, to) },
        onEditTextBoxAt = { at -> editTextBoxAt(at) },
        onInsertSpace = { from, to -> insertSpace(from, to) },
        shapeConfig = { shapeConfigForDraw() },
        inkColor = { inkColor },
        detectShapes = { detectShapes },
        selection = { selection },
        itemsIn = { rect ->
            val found = document.itemsIn(rect)
            if (document.layers.isDefault) found else found.filter { document.layers.open(it) }
        },
        itemsInUnsorted = { rect ->
            val found = document.itemsInUnsorted(rect)
            if (document.layers.isDefault) found else found.filter { document.layers.open(it) }
        },
        onSelectionChanged = { publishOverlay() },
        onCommitSelection = { commitSelection(it) },
        onLiftSelection = { items, at ->
            liftGen++
            if (items.isEmpty()) {
                scene.setLift(emptyList(), at)
                scene.clearLiftProxy(liftGen)
            } else {
                scene.setLift(items, at)
                maybeStartLiftProxy(items, liftGen)
            }
            // A recently reflowed text box may still use the native fallback while its GL
            // mesh is being rebuilt. Move that fallback with the selection too, otherwise
            // the outline follows the pointer while the glyphs remain at their old spot.
            val nativeItem = nativeTextResize.item
            if (nativeItem != null) {
                val follows = nativeItem in items && at.isLinearIdentity
                nativeTextResize.translationX = if (follows) (at.dx * viewport.zoom).toFloat() else 0f
                nativeTextResize.translationY = if (follows) (at.dy * viewport.zoom).toFloat() else 0f
                if (!follows) nativeTextResize.invalidate()
            }
        },
        onLiftAt = { at -> scene.setLiftAt(at) },
        onTextResizeStart = { startTextResizePreview(it) },
        onTextResizeMove = { previewTextResize(it) },
        onTextResizeEnd = { cancelled -> finishTextResizePreview(cancelled) },
        devicePxPerDp = { devicePxPerDp },
        measureSteadying = { debugVisible },
        onMinimapPress = { vx, vy -> minimapTap(vx, vy) },
        onContextMenu = { vp, content, locked -> contextMenu = ContextMenuTarget(vp.x, vp.y, content, locked) },
        hasPasteContent = { hasClipboardItems || clipboardHasImage },
        onToolChanged = { adoptTool(it) },
        onDoubleTap = { vp, toolType, selectedBefore -> onDoubleTap(vp, toolType, selectedBefore) },
        isEditingText = { editingLabel != null || editingTextItem != null },
        onCommitText = { commitText() },
        onCreateText = { createTextItem(it) },
        onNativeTextResizeStart = { startNativeTextResize(it) },
        onNativeTextResizeEnd = { finishNativeTextResize(it) },
        onItemLinkTap = { at -> tapItemLink(at) },
        onAudioTap = { tapAudio(it) },
        onMathAnimTap = { tapMathAnim(it) },
        onPeelTape = { peelTape(it) },
        onToggleSticky = { toggleStickyCollapsed(it) },
        onStickyColorDot = { item, anchor -> onStickyColorDot?.invoke(item, anchor) },
        onStickyEditText = { onStickyEditText?.invoke(it) == true },
        onMathInstanceTap = { tapMathInstance(it) },
        onLeanAnchorTap = { tapLeanAnchor(it) },
        onBrowserAnchorTap = { tapBrowserAnchor(it) },
        onNoteLinkTap = { tapNoteLink(it) },
        onUserMovedView = { AudioPlayback.userMoved(this) },
    )

    private val devicePxPerDp = appContext.resources.displayMetrics.density.toDouble()
    private val imageCodec = com.xnotes.platform.AndroidImageCodec()

    /** Per-tool style, with the toolbar's active ink colour folded in at draw time. */
    private val toolConfigs = HashMap<Tool, ToolConfig>()

    /** Bumped when the armed tool's style or colour changes, so the pencilcase redraws. */
    private var toolConfigTick by mutableStateOf(0)

    /** The armed tool, mirrored into Compose so the toolbar can show which one it is. */
    var tool by mutableStateOf(Tool.PEN)
        private set

    /** The last selection kind armed, shown on the merged selection toolbar button. */
    var lastSelection by mutableStateOf(Tool.DEFAULT_SELECTION)

    /** The active ink colour, used by any tool without a colour override of its own. */
    var inkColor by mutableStateOf(InkPalette.DEFAULT)
        private set

    /** The shape tool's style. */
    var shapeConfig by mutableStateOf(ShapeConfig())
        private set

    /** When true, the thickness-bearing tools in [followThicknessTools] draw at [globalThickness]
     *  instead of their own base width. */
    var followThickness by mutableStateOf(false)

    /** Which thickness-bearing tools follow [globalThickness] while [followThickness] is on. */
    var followThicknessTools by mutableStateOf(Tool.THICKNESS_TOOLS.toSet())

    /** The armed thickness preset in dp, applied to the following tools while [followThickness] is on. */
    var globalThickness: Double = ToolDefaults.configFor(Tool.PEN).baseWidth

    /** The shape style the draw path uses: the armed thickness preset when following (and the shape is
     *  in the follow set). */
    private fun shapeConfigForDraw(): ShapeConfig =
        if (followThickness && Tool.SHAPE in followThicknessTools) shapeConfig.copy(strokeWidth = globalThickness.coerceIn(1.0, 20.0)) else shapeConfig

    /** The toolbar's thickness presets, mirrored from the host editor; the canvas reports edits back up. */
    var toolbarWidths by mutableStateOf(com.xnotes.settings.Settings.DEFAULT_TOOLBAR_WIDTHS)
        private set

    /** Which of [toolbarWidths] is armed. */
    var activeWidthIndex by mutableStateOf(1)
        private set

    /** A preset was edited live; the host persists and mirrors it. */
    var onWidthChanged: ((Int, Double) -> Unit)? = null

    /** A preset was armed here; the host keeps the paged bar and saved active preset in step. */
    var onWidthPicked: ((Int) -> Unit)? = null

    /** The thickness popup closed; the host commits the presets. */
    var onWidthCommitted: (() -> Unit)? = null

    /** The follow-thickness toggle changed; the host persists it. */
    var onFollowThicknessChanged: ((Boolean) -> Unit)? = null

    /** Which tools follow the armed thickness changed; the host persists it. */
    var onFollowThicknessToolsChanged: ((Set<Tool>) -> Unit)? = null

    /** Push the presets and armed index from the host (also sets [globalThickness]/[followThickness]). */
    fun pushThicknessState(widths: List<Double>, activeIndex: Int) {
        val safe = widths.filter { it.isFinite() && it > 0.0 }.map { it.coerceIn(1.0, 20.0) }
            .ifEmpty { com.xnotes.settings.Settings.DEFAULT_TOOLBAR_WIDTHS }
        toolbarWidths = safe
        activeWidthIndex = activeIndex.coerceIn(0, safe.lastIndex)
        globalThickness = safe[activeWidthIndex]
    }

    /** Arm thickness preset [index] on the canvas, the same way the paged bar picks one. */
    fun pickWidth(index: Int) {
        if (index !in toolbarWidths.indices) return
        activeWidthIndex = index
        globalThickness = toolbarWidths[index]
        onWidthPicked?.invoke(index)
        onToolStyleChanged?.invoke()
    }

    override fun setWidthPreset(index: Int, width: Double) {
        if (index !in toolbarWidths.indices) return
        toolbarWidths = toolbarWidths.toMutableList().also { it[index] = width }
        if (index == activeWidthIndex) globalThickness = width
        onWidthChanged?.invoke(index, width)
        onToolStyleChanged?.invoke()
    }

    override fun commitWidthPreset() { onWidthCommitted?.invoke() }

    /** Turn following the armed thickness on/off on the canvas, and report it up. */
    fun updateFollowThickness(on: Boolean) {
        followThickness = on
        onFollowThicknessChanged?.invoke(on)
        onToolStyleChanged?.invoke()
    }

    /** Set which tools follow the armed thickness on the canvas, and report it up. */
    fun updateFollowThicknessTools(tools: Set<Tool>) {
        followThicknessTools = tools
        onFollowThicknessToolsChanged?.invoke(tools)
        onToolStyleChanged?.invoke()
    }

    override val hostToolbarWidths: List<Double> get() = toolbarWidths

    override val hostFollowThicknessTools: Set<Tool> get() = followThicknessTools

    /** Whether a held freehand stroke may snap to the shape it looks like. */
    private var detectShapes = false

    /** Live zoom, mirrored into Compose so a readout can follow a pinch frame by frame. */
    override var zoomPercent by mutableStateOf(100)
        private set

    /** Zoom lock: pinch and the zoom buttons stop changing the zoom, as in the paged editor. */
    override var zoomLocked by mutableStateOf(false)
        private set

    override var zoomPillShown by mutableStateOf(0)
        private set

    var title by mutableStateOf("Untitled")
        private set

    var canUndo by mutableStateOf(false)
        private set

    var canRedo by mutableStateOf(false)
        private set

    /** Set when the GL surface refuses to come up, so the host can say so instead of showing black. */
    var renderFailure by mutableStateOf<String?>(null)
        private set

    /** Set while some items are left undrawn because the device could not spare the memory. */
    var outOfMemory by mutableStateOf(false)
        private set

    /** Fired after any edit that makes the document dirty, so the host can schedule an autosave. */
    var onContentChanged: (() -> Unit)? = null

    /** Whether the minimap is shown. */
    var minimapVisible by mutableStateOf(true)
        private set

    /** Fired when the user turned the minimap on or off, so the host can remember it for every canvas. */
    var onMinimapToggled: ((Boolean) -> Unit)? = null

    fun toggleMinimap() {
        showMinimap(!minimapVisible)
        onMinimapToggled?.invoke(minimapVisible)
    }

    /** Show or hide the minimap without reporting it back; the host's saved choice arrives this way. */
    fun showMinimap(visible: Boolean) {
        minimapVisible = visible
        view.minimapVisible = visible
    }

    /**
     * Disappearing ink: strokes are held on screen and melt away instead of joining the document.
     * The same hold and fade the paged canvas uses, so the wand behaves alike on either surface.
     */
    var wandEnabled by mutableStateOf(false)
        private set

    fun toggleWand() {
        wandEnabled = !wandEnabled
        interaction.wandEnabled = wandEnabled
        if (!wandEnabled) clearFading()
    }

    /** Saved views, mirrored into Compose so the chrome can list them. */
    var waypoints by mutableStateOf<List<Waypoint>>(emptyList())
        private set

    /** Whether the debug HUD is up; the Show debug menu gesture toggles it, as on the paged canvas. */
    var debugVisible by mutableStateOf(false)
        private set

    fun toggleDebug() {
        debugVisible = !debugVisible
        view.publish()
    }

    /** What is selected, and the arithmetic of moving, scaling and rotating it. */
    var selection = CanvasSelection(document)
        private set

    /** True while anything is selected, so the chrome can offer the actions that need one. */
    var hasSelection by mutableStateOf(false)
        private set

    override var toastText by mutableStateOf<String?>(null)
        private set
    override var toastToken by mutableStateOf(0)
        private set

    /** Flash a brief themed pill at the bottom of the canvas (delete/copy/cut/paste feedback). */
    fun showToast(text: String) {
        toastText = text
        toastToken++
    }

    /** Set while cut composes copy+delete internally, so only the "Cut" pill shows. */
    private var suppressToast = false

    /** The GL-side mirror of the document. Fed by [modelListener]; never reads the model itself. */
    private val scene = CanvasScene()

    /** One low-priority thread decoding images, so a big photo never stalls a frame. */
    private val decodeExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "xnotes-canvas-decode").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    /** Text reflow must never triangulate on the input thread, even on a cache miss. */
    private val textExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "xnotes-text-mesh").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    }
    private val preparedText = java.util.IdentityHashMap<ShapeItem, com.xnotes.core.infinite.PreparedShapeText>()
    private val textMeshes = com.xnotes.core.util.LatestWork<CanvasItem>(
        textExecutor, minimumStartIntervalMs = 60L,
    ) { callback -> view.post { callback() } }

    // Imported editable text has a cheap native layout/raster path, independent of vector meshing.
    private val textRasterExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "xnotes-text-raster").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }
    }
    private val textRasters = com.xnotes.core.util.LatestWork<CanvasItem>(
        textRasterExecutor, minimumStartIntervalMs = 12L,
    ) { callback -> view.post { callback() } }

    private data class TextRaster(val bitmap: android.graphics.Bitmap, val corners: DoubleArray,
        val bounds: Rect, val durationMs: Double, val rasterScale: Double)

    /** A bitmap already rendered at this wrap width; its four corners may move without reflow. */
    private data class PresentedText(val label: ShapeLabel, val corners: DoubleArray,
        val preview: Boolean = false, val rasterScale: Double = 1.0)
    private val presentedText = java.util.IdentityHashMap<ShapeItem, PresentedText>()

    /** Refine only after camera movement settles: the current bitmap remains on the GPU
     * throughout every pinch and pan, and the worker never recalculates line breaks on input. */
    private val textZoomRefinement = Runnable {
        textRefinePending = false
        refineVisibleTextResolution()
    }
    private var textRefinePending = false

    /** Lod level each directly meshed item was tessellated at. Labelled shapes/tables use the
     * text worker and images/text boxes use their own raster paths; direct shapes, connectors,
     * tape, stickies, audio pills and strokes are tracked here for zoom refinement. */
    private val itemLodLevel = java.util.IdentityHashMap<CanvasItem, Int>()
    private var lodLastNeeded = -1
    private val lodRefineRunnable = Runnable {
        lodRefinePending = false
        refineStrokeLod()
    }
    private var lodRefinePending = false
    /** Last zoom % pushed to Compose; avoids recomposing the readout per MOVE for the same value. */
    private var lastZoomPercentSent = -1
    /** Items revision the minimap/contentBounds was last published for; pan without edits skips it. */
    private var lastBoundsRevision = -1

    /**
     * One low-priority thread that decimates lifted strokes while a drag runs, so a thousand
     * strokes never stall the input thread at drag start. Daemon, like the image decoder: the
     * drag owns nothing it needs to outlive.
     */
    private val dragLodExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "xnotes-drag-lod").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    /** Lift generation: bumped on every lift change, so a background proxy build that finishes
     * after its drag ended retires instead of landing on the next drag. */
    @Volatile private var liftGen = 0L

    private fun scheduleTextZoomRefinement() {
        if (textRefinePending) return
        textRefinePending = true
        view.postDelayed(textZoomRefinement, 190L)
    }

    /**
     * Downgrades for settled zoom-outs land here, debounced like the text refinement: the fine
     * meshes stay on screen while refining, so a wrong (too coarse) mesh is never shown, only a
     * too-fine one for a few frames longer. Upgrades past a threshold (zooming in) cannot wait
     * and go through [upgradeVisibleStrokes] instead. Coalesced: a continuous gesture schedules
     * once, the pending run sees the settled zoom.
     */
    private fun scheduleLodRefine() {
        if (lodRefinePending) return
        lodRefinePending = true
        view.postDelayed(lodRefineRunnable, LOD_REFINE_DELAY_MS)
    }

    /** Re-mesh settled visible strokes at the settled zoom's Lod level, a few per frame.
     *  Skipped when zoomed so far out the cull would fall back to a full scan: refining
     *  thousands of tiny strokes the user cannot see is pure settle jank. */
    private fun refineStrokeLod() {
        if (textResizeState != null || editingLabel != null) return
        if (interaction.mode != CanvasPointerMode.IDLE) {
            scheduleLodRefine()
            return
        }
        if (isCullHuge()) return
        val needed = Lod.levelFor(viewport.zoom)
        val pending = ArrayList<CanvasItem>()
        for (item in document.itemsInUnsorted(viewport.cullRect(96.0))) {
            val level = itemLodLevel[item] ?: continue
            if (level != needed) {
                pending.add(item)
                if (pending.size >= REFINE_SCAN_CAP) break
            }
        }
        if (pending.isEmpty()) return
        refineStrokeLodBatch(pending, needed, 0)
    }

    private fun refineStrokeLodBatch(pending: List<CanvasItem>, needed: Int, from: Int) {
        if (interaction.mode != CanvasPointerMode.IDLE) return
        if (Lod.levelFor(viewport.zoom) != needed) {
            scheduleLodRefine()
            return
        }
        val end = minOf(from + LOD_REFINE_BATCH, pending.size)
        for (i in from until end) {
            val s = pending[i]
            if (document.holds(s) && (itemLodLevel[s] ?: 0) != Lod.levelFor(viewport.zoom)) {
                pushItem(s)
            }
        }
        if (end < pending.size) view.post { refineStrokeLodBatch(pending, needed, end) }
        else view.publish()
    }

    /**
     * Zooming in past a Lod threshold needs finer meshes now, not after a settle delay: re-mesh
     * the visible strokes that are coarser than [needed]. Zooming in shrinks the visible set,
     * so this stays a handful of meshes; zooming out only ever shows too-fine meshes and waits
     * for the settle refinement instead.
     */
    private fun upgradeVisibleStrokes(needed: Int) {
        var done = 0
        for (item in document.itemsInUnsorted(viewport.cullRect(96.0))) {
            if (done >= LOD_UPGRADE_BURST) break
            val level = itemLodLevel[item] ?: continue
            if (level > needed) {
                pushItem(item)
                done++
            }
        }
        if (done > 0) view.publish()
    }

    /**
     * Draw a big selection from decimated stand-ins while it is dragged: one background pass
     * over the lifted ink, then a single cheap swap on the render thread. The drag starts on the
     * full meshes (nothing waits), and the finger lifts the full meshes back — the swap is within
     * a pixel either way, so nothing ever visibly pops.
     *
     * Only worth it past [DRAG_PROXY_MIN_ITEMS] proxyable items: below that the full meshes
     * already move at frame rate and a build would be pure overhead. Strokes decimate by sample
     * count (the body's quads are per-sample); shapes and connectors re-flatten at a drag pixel
     * budget, which is exactly what sets their outline density.
     */
    private fun maybeStartLiftProxy(items: List<CanvasItem>, gen: Long) {
        var eligible = 0
        for (item in items) {
            if (isProxyable(item)) eligible++
        }
        if (eligible < DRAG_PROXY_MIN_ITEMS) return
        val zoomAtStart = viewport.zoom
        val doInvert = invertInk
        val lodTol = ItemMesher.toleranceForZoom(zoomAtStart)
        val eps = DRAG_PROXY_ERROR_PX / zoomAtStart
        dragLodExecutor.execute {
            val built = java.util.IdentityHashMap<CanvasItem, List<MeshPart>>(eligible * 2 + 1)
            for (item in items) {
                if (gen != liftGen) return@execute // its drag ended; retire, don't land
                val meshed = when (item) {
                    is Stroke -> item.dragProxy(eps)?.let { ItemMesher.mesh(it, lodTol) }
                    is ShapeItem -> if (isProxyable(item)) ItemMesher.mesh(item, coarseShapeTol(zoomAtStart)) else null
                    is ConnectorItem -> ItemMesher.mesh(item, coarseShapeTol(zoomAtStart))
                    else -> null
                }
                if (meshed == null || meshed.isEmpty) continue
                built[item] = if (doInvert) meshed.parts.map { it.inverted() } else meshed.parts
            }
            if (gen != liftGen || built.isEmpty()) return@execute
            scene.setLiftProxy(built, zoomAtStart, gen)
        }
    }

    /** Strokes too small to matter, room-cut runs that must stay exact, and text boxes and
     * images, which already draw as single quads, stay on their full meshes during a drag. */
    private fun isProxyable(item: CanvasItem): Boolean = when (item) {
        is Stroke -> item.cuts.isEmpty() && item.sampleCount >= 16
        is ShapeItem -> !item.isTextOnlyBox()
        is ConnectorItem -> true
        else -> false
    }

    /** Drag pixel budget for shape/connector outlines: flattening tolerance is what sets their
     * vertex count, so this is their sample decimation. Never finer than the Lod budget. */
    private fun coarseShapeTol(zoom: Double): Double =
        maxOf(ItemMesher.toleranceForZoom(zoom), DRAG_PROXY_ERROR_PX / zoom)

    private fun refineVisibleTextResolution() {
        if (textResizeState != null || editingLabel != null) return
        if (isCullHuge()) return
        val detail = textRasterZoomTier(viewport.zoom)
        var scanned = 0
        // Order-independent: each text box refines against its own presented raster.
        for (item in document.itemsInUnsorted(viewport.cullRect(96.0))) {
            if (scanned++ >= REFINE_SCAN_CAP) break
            if (item is TextItem) {
                if (item === editingTextItem || item.canvasEditingHidden) continue
                val current = presentedBoxes[item] ?: continue
                val rect = item.paintBounds()
                val wanted = textBitmapScale(rect.w, rect.h, scene.maxTextTextureSide,
                    preview = false, targetScale = detail)
                if (shouldRefineTextBitmap(current.rasterScale, wanted)) {
                    pushTextAsync(item, forceRaster = true)
                }
                continue
            }
            val shape = item as? ShapeItem ?: continue
            if (!shape.isTextOnlyBox() || shape.labelHidden) continue
            val current = presentedText[shape] ?: continue
            if (current.preview || shape.label?.sameAs(current.label) != true) continue
            val rect = shape.labelRect() ?: continue
            val wanted = textBitmapScale(rect.w, rect.h, scene.maxTextTextureSide,
                preview = false, targetScale = detail)
            if (shouldRefineTextBitmap(current.rasterScale, wanted)) {
                pushTextOnlyBox(shape, forceRaster = true)
            }
        }
    }

    /** True when the current cull would span so many spatial cells the index falls back to a
     *  full scan: refining there means walking the whole document on the main thread for
     *  thumbnails the user cannot read at this zoom. */
    private fun isCullHuge(): Boolean {
        val r = viewport.cullRect(96.0)
        if (!r.w.isFinite() || !r.h.isFinite()) return true
        val cellsW = r.w / 512.0 + 1.0
        val cellsH = r.h / 512.0 + 1.0
        return cellsW * cellsH > REFINE_MAX_CELLS.toDouble()
    }

    /** Where inserted images are written; supplied by the host so both editors share one dir. */
    var imageDir: java.io.File? = null

    /** Host hook: reopen the paint editor on an embedded painting selected on this canvas. */
    var onPaintEdit: ((com.xnotes.core.model.PaintItem) -> Unit)? = null

    /** Host hook: reopen the Mermaid editor on a selected diagram image. */
    var onMermaidEdit: ((com.xnotes.core.model.ImageItem) -> Unit)? = null

    private data class PaintRasterState(
        var revision: Long,
        var bitmap: android.graphics.Bitmap?,
        var generation: Long,
        var loadingRevision: Long,
    )

    private val paintRasters = java.util.concurrent.ConcurrentHashMap<com.xnotes.core.model.PaintItem, PaintRasterState>()

    /** Drop GL textures while hidden/under memory pressure; the GL thread re-uploads/re-decodes on demand. */
    fun trimMemory() {
        scene.trimTextures()
    }
    private var paintGen = 0L
    /** Reused on [paintExecutor] so flattening avoids rebuilding renderer paints/scratch each edit. */
    private var flattenRenderer: com.xnotes.platform.AndroidRenderer? = null
    private val emptyFlattenCanvas = android.graphics.Canvas()
    private val paintExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "xnotes-paint-raster").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
        }
    }

    private fun retireBitmap(bitmap: android.graphics.Bitmap) {
        if (bitmap.isRecycled) return
        mainHandler.postDelayed({ runCatching { if (!bitmap.isRecycled) bitmap.recycle() } }, 900L)
    }

    /**
     * Decode the stored flattened preview (normally one small PNG) off the main thread. Only
     * legacy paint items without a preview need [flattenPainting]'s layer composite fallback.
     */
    private fun decodePaintPreview(path: String, width: Int, height: Int): android.graphics.Bitmap? =
        runCatching { com.xnotes.platform.ImageDecoder.decodeSampledFile(path, width, height) }.getOrNull()

    /** Flatten a legacy layer stack into one bitmap for the GL canvas (used when no preview is stored). */
    private fun flattenPainting(width: Int, height: Int, layers: List<com.xnotes.core.model.PaintLayer>): android.graphics.Bitmap? {
        val maxSide = 2048
        val long = maxOf(width, height).coerceAtLeast(1)
        val scale = if (long > maxSide) maxSide.toDouble() / long else 1.0
        val w = (width * scale).toInt().coerceAtLeast(1)
        val h = (height * scale).toInt().coerceAtLeast(1)
        val bmp = try { android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888) } catch (_: Throwable) { return null }
        val canvas = android.graphics.Canvas(bmp)
        val renderer = (flattenRenderer ?: com.xnotes.platform.AndroidRenderer(canvas).also { flattenRenderer = it })
            .also { it.bind(canvas) }
        return try {
            val preview = com.xnotes.core.model.PaintItem(
                com.xnotes.core.geometry.Rect(0.0, 0.0, w.toDouble(), h.toDouble()),
                width, height, layers.toMutableList(),
            )
            preview.paint(renderer)
            bmp
        } catch (_: Throwable) {
            bmp.recycle()
            null
        } finally {
            // Do not keep the last published preview bitmap reachable through the cached Canvas.
            renderer.bind(emptyFlattenCanvas)
        }
    }

    private fun pushPaint(item: com.xnotes.core.model.PaintItem) {
        val bounds = item.paintBounds()
        val state = paintRasters[item]
        if (state != null && state.revision == item.contentRevision && state.bitmap != null && !state.bitmap!!.isRecycled) {
            scene.upsertPaint(item, state.bitmap!!, bounds)
            return
        }
        if (state != null && state.loadingRevision == item.contentRevision) {
            state.bitmap?.takeIf { !it.isRecycled }?.let { scene.upsertPaint(item, it, bounds) }
            return
        }
        val generation = ++paintGen
        val rev = item.contentRevision
        val current = state ?: PaintRasterState(rev, null, generation, rev).also { paintRasters[item] = it }
        current.generation = generation
        current.loadingRevision = rev
        current.bitmap?.takeIf { !it.isRecycled }?.let { scene.upsertPaint(item, it, bounds) }
        val width = item.width
        val height = item.height
        val preview = item.preview?.takeIf { it.file.isFile }
        val previewPath = preview?.file?.absolutePath
        val previewW = preview?.width?.takeIf { it > 0 } ?: width
        val previewH = preview?.height?.takeIf { it > 0 } ?: height
        val layers = item.layers.take(com.xnotes.core.model.PaintItem.MAX_LAYERS).map { it.copyForPaint() }
        paintExecutor.execute {
            // Skip work that was already superseded while waiting in the single-thread queue.
            val queued = paintRasters[item]
            if (queued == null || queued.generation != generation) return@execute
            val bmp = previewPath?.let { decodePaintPreview(it, previewW, previewH) }
                ?: flattenPainting(width, height, layers)
            mainHandler.post {
                val live = paintRasters[item]
                if (live == null || live.generation != generation) {
                    bmp?.recycle()
                    return@post
                }
                if (bmp == null) {
                    live.loadingRevision = -1
                    return@post
                }
                val old = live.bitmap
                live.bitmap = bmp
                live.revision = rev
                live.loadingRevision = -1
                if (old != null && old !== bmp) retireBitmap(old)
                if (document.holds(item) && document.layers.shows(item)) {
                    scene.upsertPaint(item, bmp, item.paintBounds())
                    view.publish()
                }
            }
        }
    }

    /** Insert an already copied [item] at the middle of the view. */
    fun insertPainting(item: com.xnotes.core.model.PaintItem): Boolean {
        if (layerBlocked()) return false
        val visible = viewport.visibleContentRect()
        val maxW = visible.w * 0.6
        val maxH = visible.h * 0.6
        val scale = minOf(1.0, maxW / item.width, maxH / item.height)
        val w = item.width * scale
        val h = item.height * scale
        val centre = viewport.centerContent
        item.rect = Rect(centre.x - w / 2.0, centre.y - h / 2.0, w, h)
        item.angle = 0.0
        return commitItem(item)
    }

    /** Redraw after a legacy item gained its flattened preview without changing document content. */
    fun refreshPaintPreview(item: com.xnotes.core.model.PaintItem) {
        if (!document.holds(item)) return
        item.contentRevision++
        pushPaint(item)
        refresh()
        view.publish()
    }

    /** Redraw after the paint editor replaced the item's layers. */
    fun paintingChanged(item: com.xnotes.core.model.PaintItem) {
        if (!document.holds(item)) return
        item.contentRevision++
        pushItem(item)
        selection.refreshBox()
        markDirty()
        refresh()
        publishOverlay()
    }

    /**
     * Keeps the renderer in step with the model. Every mutation goes through [InfiniteDocument],
     * including the ones history performs, so undo and redo repaint through exactly this path with
     * nothing extra to remember.
     */
    private val modelListener = object : InfiniteDocument.Listener {
        override fun onItemAdded(item: CanvasItem) {
            itemsRevision++
            sceneBuildRemoved.remove(item)
            pushItem(item)
        }

        override fun onItemRemoved(item: CanvasItem) {
            itemsRevision++
            sceneBuildRemoved.add(item) // a pending load batch must not resurrect this item
            if (textResizeState?.item === item) textResizeState = null
            itemLodLevel.remove(item)
            // Drop any mesh job still running for it, so its result cannot file the record again.
            if (item is ImageItem) vectorMeshGen.remove(item)
            textMeshes.cancel(item)
            textRasters.cancel(item)
            preparedText.remove(item)
            presentedText.remove(item)
            if (item is TextItem) {
                presentedBoxes.remove(item)
                if (nativeTextResize.item === item) {
                    liveResizingText = null
                    nativeTextResize.item = null
                    nativeTextResize.visibility = android.view.View.GONE
                }
            }
            if (item is com.xnotes.core.model.PaintItem) {
                paintRasters.remove(item)?.let { st ->
                    st.generation = -1
                    st.bitmap?.let(::retireBitmap)
                }
            }
            scene.remove(item)
            if (item === AudioPlayback.session?.item) AudioPlayback.closeIfGone(this@InfiniteEditor)
        }

        override fun onOrderChanged() {
            // Once per structural edit rather than once per item, so an eraser drag that cuts a
            // dozen strokes publishes one ordering instead of a dozen.
            scene.setOrder(document.items)
            view.publish()
        }

        override fun onItemChanged(item: CanvasItem) {
            pushItem(item)
            view.publish()
        }

        override fun onReset() {
            itemsRevision++
            textResizeState = null
            paintGen++
            for (st in paintRasters.values) {
                st.generation = -1
                st.bitmap?.let(::retireBitmap)
            }
            paintRasters.clear()
            rebuildScene()
            view.publish()
            AudioPlayback.closeIfGone(this@InfiniteEditor)
        }
    }

    init {
        view.input = { interaction.onTouch(it) }
        view.genericMotion = { interaction.onGenericMotion(it) }
        view.hover = { interaction.onHover(it) }
        view.afterLayout = { applyInitialView() }
        view.onContextReady = { renderFailure = view.failure }
        pad.onSurfaceLost = { endFrontInk(); settleHeld() }
        view.minimapVisible = minimapVisible
        view.scene = scene
        // Decoding reads a file and can take tens of milliseconds, so it never runs on the render
        // thread; the finished bitmap is uploaded at the start of the next frame, which the decode
        // asks for itself, since nothing else may be drawing.
        scene.decodeOn = { work -> decodeExecutor.execute { work.run(); view.requestRender() } }
        scene.onOutOfMemory = { short -> view.post { outOfMemory = short } }
        document.listener = modelListener
        // Whatever is added while this canvas records takes the recording's moment.
        history.onPush = { command ->
            AudioRecording.stamp(this, command.added())
            if (commandTouchesMathInstance(command)) onCheckStaleMathInstance?.invoke()
        }
    }

    /**
     * Set only while the stroke under the pen is being committed, so the message that adds it also
     * releases the wet buffer. Two messages would let a frame fall between them and blink.
     */
    private var committingWetStroke = false

    /**
     * Whether committed vector ink is currently shown lightness-inverted (the styles popup's
     * "invert colors"): paper and ruling invert in the shaders, ink inverts here by
     * meshing with inverted colours, so selection chrome keeps its own colours.
     */
    private val invertInk: Boolean get() = document.background.invertColors

    /** Whether the live stroke is only on the front-buffer pad, absent from the GL canvas capture. */
    internal val castLiveOnFrontBuffer: Boolean get() = frontInk

    /** The stroke under the pen, for Cast screen frames. */
    internal fun castLiveStroke(): Stroke? = interaction.liveStrokeForCast()

    /** Whether live ink renders lightness-inverted, for Cast overlays. */
    internal val castInvertInk: Boolean get() = invertInk

    /** Whether image content (placed rasters, vector pictures) inverts along with the ink. */
    private val invertImageContent: Boolean
        get() = document.background.invertColors && document.background.invertImages

    /** lightness-invert a meshed run for the inversion display mode (alpha untouched, glow with it). */
    private fun MeshPart.inverted(): MeshPart = MeshPart(
        mesh, color.inverted(), pass,
        glow?.let {
            GlowSpec(it.wideRadius, it.wideAlpha, it.tightRadius, it.tightAlpha,
                it.bodyColor.inverted(), it.coreColor.inverted(), it.coreScale)
        },
        covers,
    )

    private fun invertParts(parts: List<MeshPart>): List<MeshPart> =
        if (!invertInk) parts else parts.map { it.inverted() }

    /** Tessellate [item] and hand the triangles to the renderer, or drop it if it draws nothing. */
    private fun pushItem(item: CanvasItem) {
        // Cleared up front; direct-mesh branches set it again after rebuilding. Async/raster paths
        // (images, text, labelled shapes) deliberately opt out of the geometry LOD map.
        itemLodLevel.remove(item)
        // An item on a hidden layer has no triangles; showing the layer again re-pushes it.
        if (!document.layers.shows(item)) {
            scene.remove(item)
            return
        }
        // Held back while the front buffer is still the only thing showing this stroke. The
        // document and the history already have it; only its triangles wait.
        for (h in heldItems) if (h === item) return
        if (item is com.xnotes.core.model.PaintItem) {
            pushPaint(item)
            return
        }
        if (item is ImageItem) {
            if (!pushVectorImage(item)) scene.upsertImage(item, item.paintBounds())
            return
        }
        if (item is TextItem) {
            pushTextAsync(item)
            return
        }
        if (item is ShapeItem && item.isTextOnlyBox() && !item.labelHidden && !item.label?.text.isNullOrEmpty()) {
            pushTextOnlyBox(item)
            return
        }
        presentedText.remove(item)
        textRasters.cancel(item)
        val labelled = item as? com.xnotes.core.model.Labelled
        if (labelled?.label != null && !labelled.labelHidden) {
            pushLabelledItem(item)
            return
        }
        // Hiding/removing a label also invalidates any older visible-text result.
        textMeshes.cancel(item)
        preparedText.remove(item)
        val lodLevel = Lod.levelFor(viewport.zoom)
        val started = System.nanoTime()
        Trace.beginSection("Xnotes.item.mesh")
        val meshed = try {
            ItemMesher.mesh(item, ItemMesher.toleranceForZoom(viewport.zoom))
        } finally { Trace.endSection() }
        scene.lastTessellateMs = (System.nanoTime() - started) / 1_000_000.0
        if (meshed == null || meshed.isEmpty) {
            itemLodLevel.remove(item)
            scene.remove(item)
            return
        }
        itemLodLevel[item] = lodLevel
        scene.upsert(item, invertParts(meshed.parts), meshed.bounds, committingWetStroke)
    }

    /**
     * Live text reflow is an optional, low-rate *bitmap* preview. The model and full-quality raster
     * remain untouched until release. Every preview is positioned relative to the original
     * top-edge midpoint: centred horizontally, top-anchored vertically, without glyph scaling.
     */
    private data class TextResizeState(
        val item: ShapeItem,
        val source: ShapeItem,
        val originalTextTop: Pt,
        val owner: InfiniteDocument,
        var lastQueuedAt: Long = 0L,
        @Volatile var lastPublishedBreaks: IntArray? = null,
    )
    private data class TextResizeRaster(
        val bitmap: android.graphics.Bitmap?,
        val corners: DoubleArray?,
        val lineEnds: IntArray,
        val durationMs: Double,
    )
    private var textResizeState: TextResizeState? = null

    private fun startTextResizePreview(item: ShapeItem) {
        textResizeState?.let { textRasters.cancel(it.item) }
        textResizeState = TextResizeState(
            item, item.deepCopy(textMeasurer) as ShapeItem,
            item.toPage(Pt(item.box.centerX, item.box.top)), document,
        )
    }

    private fun finishTextResizePreview(cancelled: Boolean) {
        val state = textResizeState ?: return
        textResizeState = null
        textRasters.cancel(state.item)
        if (cancelled && document === state.owner && document.holds(state.item)) {
            // No model edit happened: bring its original native layout back after cancellation.
            presentedText.remove(state.item)
            pushTextOnlyBox(state.item)
        }
    }

    private fun previewTextResize(transform: com.xnotes.core.geometry.Affine) {
        val state = textResizeState ?: return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - state.lastQueuedAt < 90L) return
        state.lastQueuedAt = now
        textRasters.submit(state.item, compute = {
            val started = System.nanoTime()
            Trace.beginSection("Xnotes.text.preview")
            try {
                val snapshot = state.source.deepCopy(textMeasurer) as ShapeItem
                snapshot.applyTransform(transform)
                val label = requireNotNull(snapshot.label)
                val host = snapshot.box
                val width = maxOf(host.w, label.lineHeight * ShapeLabel.MIN_WIDTH_LINES).coerceAtLeast(1.0)
                val layout = com.xnotes.platform.AndroidText.drawLayout(
                    label.text, label.normalizedWidth(width),
                    label.normalizedFont, label.style.rgba.toArgb(), ShapeLabel.FLAGS,
                )
                val glyphScale = label.style.pointSize / ShapeLabel.NORMALIZED_POINT_SIZE
                val ends = IntArray(layout.lineCount) { layout.getLineEnd(it) }
                if (!textWrapChanged(state.lastPublishedBreaks, ends)) {
                    TextResizeRaster(null, null, ends, (System.nanoTime() - started) / 1_000_000.0)
                } else {
                    val height = (layout.height * glyphScale).coerceAtLeast(1.0)
                    // Skinny, very tall text must not be crushed to a 1024px texture: give
                    // extreme aspect ratios up to 4 MiB, retaining glyph sharpness.
                    val scale = textBitmapScale(width, height, scene.maxTextTextureSide,
                        preview = true)
                    val bitmap = android.graphics.Bitmap.createBitmap(
                        kotlin.math.ceil(width * scale).toInt().coerceAtLeast(1),
                        kotlin.math.ceil(height * scale).toInt().coerceAtLeast(1),
                        android.graphics.Bitmap.Config.ARGB_8888,
                    )
                    try {
                        val canvas = android.graphics.Canvas(bitmap)
                        canvas.scale((scale * glyphScale).toFloat(),
                            (scale * glyphScale).toFloat())
                        layout.draw(canvas)
                    } catch (e: Exception) {
                        bitmap.recycle()
                        throw e
                    }
                    val area = Rect(host.left, host.top, width, height)
                    val pts = listOf(area.topLeft, Pt(area.right, area.top),
                        Pt(area.right, area.bottom), Pt(area.left, area.bottom)).map(snapshot::toPage)
                    // Remove the sampled top-edge shift: the current GPU lift tracks the latest
                    // top anchor even when the preview worker finishes after more pointer moves.
                    val moved = transform.apply(state.originalTextTop)
                    val dx = moved.x - state.originalTextTop.x
                    val dy = moved.y - state.originalTextTop.y
                    val corners = doubleArrayOf(
                        pts[0].x - dx, pts[0].y - dy, pts[1].x - dx, pts[1].y - dy,
                        pts[3].x - dx, pts[3].y - dy, pts[2].x - dx, pts[2].y - dy,
                    )
                    TextResizeRaster(bitmap, corners, ends,
                        (System.nanoTime() - started) / 1_000_000.0)
                }
            } finally { Trace.endSection() }
        }, publish = { result ->
            if (textResizeState === state && document === state.owner && state.owner.holds(state.item)) {
                if (result.bitmap != null && result.corners != null) {
                    state.lastPublishedBreaks = result.lineEnds
                    val pts = (0 until 4).map { i ->
                        Pt(result.corners[2 * i], result.corners[2 * i + 1])
                    }
                    presentedText[state.item] = PresentedText(state.source.label!!,
                        result.corners, preview = true)
                    scene.lastTessellateMs = result.durationMs
                    scene.upsertText(state.item, result.bitmap, result.corners, Rect.bounding(pts))
                    view.publish()
                }
            } else result.bitmap?.recycle()
        }, failed = { e -> android.util.Log.e("InfiniteEditor", "Live text preview failed", e) },
            previewGroup = state.item, discard = { it.bitmap?.recycle() })
    }

    /** Reflow with Android's native StaticLayout, then upload a single RGBA quad instead of glyph meshes. */
    private fun pushTextOnlyBox(item: ShapeItem, forceRaster: Boolean = false) {
        textMeshes.cancel(item)
        preparedText.remove(item)
        val owner = document
        val snapshot = item.deepCopy(textMeasurer) as ShapeItem
        val label = snapshot.label ?: return
        val rect = snapshot.labelRect() ?: return
        val cornerPts = snapshot.labelCorners()
        val corners = doubleArrayOf(
            cornerPts[0].x, cornerPts[0].y, cornerPts[1].x, cornerPts[1].y,
            cornerPts[3].x, cornerPts[3].y, cornerPts[2].x, cornerPts[2].y,
        )
        val bounds = snapshot.paintBounds()
        val previous = presentedText[item]
        val requestedScale = if (forceRaster) textRasterZoomTier(viewport.zoom)
            else previous?.rasterScale ?: 1.0
        if (!forceRaster && previous != null && !previous.preview && label.sameAs(previous.label) &&
            isRigidTextQuadMotion(previous.corners, corners)) {
            // Translation and rotation only relocate the existing textured quad. Rebuilding
            // a bitmap on release used to draw a translation-only placeholder for a turn,
            // causing a visible jump until the rotation raster arrived.
            textRasters.cancel(item)
            presentedText[item] = PresentedText(label, corners, rasterScale = previous.rasterScale)
            scene.relocateText(item, corners, bounds)
            // A move can cancel a pending zoom refinement. Request it again once the gesture ends.
            val wanted = textBitmapScale(rect.w, rect.h, scene.maxTextTextureSide,
                preview = false, targetScale = textRasterZoomTier(viewport.zoom))
            if (shouldRefineTextBitmap(previous.rasterScale, wanted)) scheduleTextZoomRefinement()
            return
        }
        if (!forceRaster && previous != null && label.text == previous.label.text &&
            label.style.face == previous.label.style.face &&
            label.style.rgba == previous.label.style.rgba) {
            if (label.style.pointSize != previous.label.style.pointSize) {
                // Corner scaling intentionally changes the font size: retain the scaled preview
                // until its full-resolution raster arrives.
                scene.relocateText(item, corners, bounds)
            } else {
                // Side resizing changes wrapping, not glyph size. Keep the old bitmap rigid while
                // the worker prepares the new lines, including during the pointer-up transition.
                // The label is horizontally centred: preserve the previous lines' centre,
                // not the old bitmap's left edge, until the new wrap replaces it.
                val dx = (corners[0] + corners[2] -
                    previous.corners[0] - previous.corners[2]) / 2.0
                val dy = (corners[1] + corners[3] -
                    previous.corners[1] - previous.corners[3]) / 2.0
                val shifted = previous.corners.copyOf()
                for (i in 0 until 4) {
                    shifted[2 * i] += dx
                    shifted[2 * i + 1] += dy
                }
                val rigidBounds = Rect.bounding((0 until 4).map { i ->
                    Pt(shifted[2 * i], shifted[2 * i + 1])
                })
                presentedText[item] = PresentedText(previous.label, shifted, previous.preview,
                    previous.rasterScale)
                scene.relocateText(item, shifted, rigidBounds)
            }
        }
        textRasters.submit(item, compute = {
            val started = System.nanoTime()
            Trace.beginSection("Xnotes.text.raster")
            try {
                val width = rect.w.coerceAtLeast(1.0)
                val height = rect.h.coerceAtLeast(1.0)
                // Keep the 8 MiB allocation cap, but use the actual GPU texture limit.
                // Tall narrow paragraphs can fit at full resolution without downsampling.
                val scale = textBitmapScale(width, height, scene.maxTextTextureSide,
                    preview = false, targetScale = requestedScale)
                val pxWidth = kotlin.math.ceil(width * scale).toInt().coerceAtLeast(1)
                val pxHeight = kotlin.math.ceil(height * scale).toInt().coerceAtLeast(1)
                val bitmap = android.graphics.Bitmap.createBitmap(pxWidth, pxHeight,
                    android.graphics.Bitmap.Config.ARGB_8888)
                try {
                    val canvas = android.graphics.Canvas(bitmap)
                    canvas.scale(scale.toFloat(), scale.toFloat())
                    val layout = com.xnotes.platform.AndroidText.drawLayout(label.text,
                        label.normalizedWidth(width), label.normalizedFont,
                        label.style.rgba.toArgb(), ShapeLabel.FLAGS)
                    val glyphScale = label.style.pointSize / ShapeLabel.NORMALIZED_POINT_SIZE
                    // Canonical line breaks, drawn at the chosen font size in document pixels.
                    canvas.scale(glyphScale.toFloat(), glyphScale.toFloat())
                    layout.draw(canvas)
                } catch (e: Exception) {
                    bitmap.recycle()
                    throw e
                }
                TextRaster(bitmap, corners, bounds, (System.nanoTime() - started) / 1_000_000.0,
                    rasterScale = scale)
            } finally { Trace.endSection() }
        }, publish = { ready ->
            if (textResizeState?.item !== item && document === owner && owner.holds(item) &&
                item.isTextOnlyBox() && !item.labelHidden) {
                scene.lastTessellateMs = ready.durationMs
                presentedText[item] = PresentedText(label, ready.corners, rasterScale = ready.rasterScale)
                scene.upsertText(item, ready.bitmap, ready.corners, ready.bounds)
                val wantedNow = textBitmapScale(rect.w, rect.h, scene.maxTextTextureSide,
                    preview = false, targetScale = textRasterZoomTier(viewport.zoom))
                if (shouldRefineTextBitmap(ready.rasterScale, wantedNow)) scheduleTextZoomRefinement()
                view.publish()
            } else ready.bitmap.recycle()
        }, failed = { e -> android.util.Log.e("InfiniteEditor", "Text raster failed", e) },
            previewGroup = item, discard = { it.bitmap.recycle() })
    }

    private fun pushLabelledItem(item: CanvasItem) {
        val owner = document
        // The worker sees an independent geometry snapshot, never the live gesture model.
        val snapshot = item.deepCopy(textMeasurer)
        if (item is ShapeItem) {
            val reused = preparedText[item]?.rigidCopyFor(item)
            if (reused != null) {
                textMeshes.cancel(item)
                scene.upsert(item, invertParts(reused.parts), reused.bounds)
                preparedText[item] = com.xnotes.core.infinite.PreparedShapeText(snapshot as ShapeItem, reused)
                return
            }
        }
        val labelled = snapshot as com.xnotes.core.model.Labelled
        labelled.labelHidden = (item as com.xnotes.core.model.Labelled).labelHidden
        textMeshes.submit(item, compute = {
            val started = System.nanoTime()
            Trace.beginSection("Xnotes.text.mesh")
            try { ItemMesher.mesh(snapshot) to (System.nanoTime() - started) / 1_000_000.0 }
            finally { Trace.endSection() }
        }, publish = { (meshed, ms) ->
            if (document === owner && owner.holds(item)) {
                scene.lastTessellateMs = ms
                if (meshed == null || meshed.isEmpty) {
                    preparedText.remove(item)
                    scene.remove(item)
                } else {
                    if (item is ShapeItem) preparedText[item] = com.xnotes.core.infinite.PreparedShapeText(snapshot as ShapeItem, meshed)
                    scene.upsert(item, invertParts(meshed.parts), meshed.bounds)
                }
                view.publish()
            }
        }, failed = { e -> android.util.Log.e("InfiniteEditor", "Text mesh failed", e) },
            previewGroup = labelled.label)
    }

    /** Live resize fallback drawn natively while the rich box's cached bitmap is rebuilt. */
    private var liveResizingText: TextItem? = null

    private fun startNativeTextResize(item: TextItem) {
        liveResizingText = item
        nativeTextResize.item = item
        nativeTextResize.visibility = android.view.View.VISIBLE
        nativeTextResize.invalidate()
        scene.remove(item)
        view.publish()
    }

    private fun finishNativeTextResize(item: TextItem) {
        if (liveResizingText !== item) return
        liveResizingText = null
        pushTextAsync(item, forceRaster = true)
    }

    private data class PresentedBox(
        val version: com.xnotes.core.model.BoxContent,
        val box: BoxStyle,
        val corners: DoubleArray,
        val rasterScale: Double,
        val bounds: Rect,
    )
    private val presentedBoxes = java.util.IdentityHashMap<TextItem, PresentedBox>()

    /** Rasterize one rich [TextItem] off the UI thread and publish it as a textured quad. */
    private fun pushTextAsync(item: TextItem, forceRaster: Boolean = false) {
        if (liveResizingText === item) {
            nativeTextResize.invalidate()
            return
        }
        if (item.canvasEditingHidden || (item.text.isEmpty() && !item.box.visible)) {
            textRasters.cancel(item)
            presentedBoxes.remove(item)
            scene.remove(item)
            if (nativeTextResize.item === item && liveResizingText !== item) {
                nativeTextResize.item = null
                nativeTextResize.visibility = android.view.View.GONE
            }
            return
        }
        val version = item.content
        val box = item.box
        val bounds = item.paintBounds()
        val corners = doubleArrayOf(
            bounds.left, bounds.top, bounds.right, bounds.top,
            bounds.left, bounds.bottom, bounds.right, bounds.bottom,
        )
        val previous = presentedBoxes[item]
        if (!forceRaster && previous != null && previous.version === version && previous.box == box) {
            if (!previous.corners.contentEquals(corners) || previous.bounds != bounds) {
                presentedBoxes[item] = previous.copy(corners = corners, bounds = bounds)
                scene.relocateText(item, corners, bounds)
            }
            return
        }
        val snapshot = item.copy()
        val owner = document
        val requestedScale = if (forceRaster) textRasterZoomTier(viewport.zoom) else previous?.rasterScale ?: 1.0
        // Keep large text visible with a native painting pass while the bitmap lands, so an edit
        // or a fresh box never flashes blank.
        if (document.holds(item)) {
            nativeTextResize.item = item
            nativeTextResize.visibility = android.view.View.VISIBLE
            nativeTextResize.invalidate()
        }
        textRasters.submit(item, compute = {
            val started = System.nanoTime()
            Trace.beginSection("Xnotes.text.box.raster")
            try {
                val b = snapshot.paintBounds()
                val width = b.w.coerceAtLeast(1.0)
                val height = b.h.coerceAtLeast(1.0)
                val scale = textBitmapScale(width, height, scene.maxTextTextureSide, preview = false, targetScale = requestedScale)
                val pxWidth = kotlin.math.ceil(width * scale).toInt().coerceAtLeast(1)
                val pxHeight = kotlin.math.ceil(height * scale).toInt().coerceAtLeast(1)
                val bitmap = android.graphics.Bitmap.createBitmap(pxWidth, pxHeight, android.graphics.Bitmap.Config.ARGB_8888)
                try {
                    val r = com.xnotes.platform.AndroidRenderer(android.graphics.Canvas(bitmap))
                    r.scale(scale, scale)
                    r.translate(-b.left, -b.top)
                    snapshot.paint(r)
                } catch (e: Exception) {
                    bitmap.recycle()
                    throw e
                }
                TextRaster(bitmap, corners, bounds, (System.nanoTime() - started) / 1_000_000.0, rasterScale = scale)
            } finally { Trace.endSection() }
        }, publish = { ready ->
            if (document === owner && owner.holds(item) && !item.canvasEditingHidden &&
                (item.text.isNotEmpty() || item.box.visible)) {
                scene.lastTessellateMs = ready.durationMs
                presentedBoxes[item] = PresentedBox(version, box, ready.corners, ready.rasterScale, ready.bounds)
                scene.upsertText(item, ready.bitmap, ready.corners, ready.bounds)
                val wanted = textBitmapScale(bounds.w, bounds.h, scene.maxTextTextureSide,
                    preview = false, targetScale = textRasterZoomTier(viewport.zoom))
                if (shouldRefineTextBitmap(ready.rasterScale, wanted)) scheduleTextZoomRefinement()
                if (nativeTextResize.item === item && liveResizingText !== item) {
                    view.publishThen {
                        view.post {
                            if (nativeTextResize.item === item && liveResizingText !== item && !item.canvasEditingHidden) {
                                nativeTextResize.item = null
                                nativeTextResize.visibility = android.view.View.GONE
                            }
                        }
                    }
                } else {
                    view.publish()
                }
            } else {
                ready.bitmap.recycle()
            }
        }, failed = { e -> android.util.Log.e("InfiniteEditor", "Text box raster failed", e) },
            previewGroup = null, discard = { it.bitmap.recycle() })
    }

    /**
     * A placed SVG becomes triangles like everything else, so it stays sharp at any zoom instead of
     * magnifying a texture. Nothing about it is cached as pixels, which is why a pinch costs it
     * nothing.
     *
     * The meshing runs on the decode thread. A thousand-path drawing takes long enough that doing
     * it inline would stall the edit that triggered it, and a placeholder box holds the space
     * meanwhile since there is no texture to stand in. The box also stays put when a document uses
     * only constructs this pipeline does not draw: the gap should be visible, not silent.
     *
     * Returns false for a raster image, which takes the texture path as before.
     */
    private fun pushVectorImage(item: ImageItem): Boolean {
        if (!com.xnotes.platform.ImageDecoder.isVector(item.image.file.path)) return false
        val bounds = item.paintBounds()
        scene.upsert(item, vectorPlaceholder(bounds), bounds)
        val token = vectorMeshSeq.incrementAndGet()
        vectorMeshGen[item] = token
        val rect = item.rect
        val orientation = item.orientation
        val angle = item.angle
        val flip = item.flip
        decodeExecutor.execute {
            val started = System.nanoTime()
            val parsed = com.xnotes.platform.VectorScenes.sceneFor(item.image.file)
            val parts = if (parsed == null) {
                emptyList()
            } else {
                VectorMesher.mesh(parsed, rect, orientation, angle, StrokeTessellator.DEFAULT_TOLERANCE, flip)
            }
            val ms = (System.nanoTime() - started) / 1_000_000.0
            // The mesher stops at a vertex ceiling; say so rather than silently drawing part of it.
            if (parts.sumOf { it.mesh.vertexCount } >= VectorMesher.MAX_VERTICES) {
                android.util.Log.w(
                    "InfiniteEditor",
                    "svg drawn only as far as the ${VectorMesher.MAX_VERTICES} vertex ceiling: " +
                        item.image.file.path,
                )
            }
            // Claimed and filed on the main thread, so this cannot land after a removal that was
            // decided while it ran and put the item back on the canvas.
            view.post {
                if (!vectorMeshGen.remove(item, token) || parts.isEmpty()) return@post
                scene.lastTessellateMs = ms
                // A vector picture is image content: it inverts only with "invert images".
                val shown = if (invertImageContent) parts.map { it.inverted() } else parts
                scene.upsert(item, shown, bounds)
                view.publish()
            }
        }
        return true
    }

    /** The faint box that holds a vector image's place until its triangles land. */
    private fun vectorPlaceholder(bounds: Rect): List<MeshPart> {
        val b = com.xnotes.core.infinite.MeshBuilder(4, 6)
        b.rect(bounds.left, bounds.top, bounds.w, bounds.h)
        return listOf(MeshPart(b.build(), VECTOR_PLACEHOLDER, InkPass.OPAQUE))
    }

    /** Which mesh job owns each vector image's record, so a stale one cannot overwrite a newer. */
    private val vectorMeshGen = java.util.concurrent.ConcurrentHashMap<ImageItem, Long>()
    private val vectorMeshSeq = java.util.concurrent.atomic.AtomicLong()

    /**
     * Building every stroke synchronously here blocked the UI while a dense .pcanva opened.
     * Publish the first few items immediately, then yield a frame between later batches.
     * A document switch invalidates the old callbacks, and removals cannot resurrect items.
     */
    private val sceneBuild = com.xnotes.core.infinite.IncrementalBuild<CanvasItem>()
    private val sceneBuildRemoved = java.util.Collections.newSetFromMap(
        java.util.IdentityHashMap<CanvasItem, Boolean>(),
    )

    /** Re-tessellate the whole document, after a load or a wholesale list replacement. */
    private fun rebuildScene() {
        sceneBuild.cancel()
        sceneBuildRemoved.clear()
        itemLodLevel.clear()
        scene.reset()
        vectorMeshGen.clear()
        textMeshes.clear()
        textRasters.clear()
        preparedText.clear()
        presentedText.clear()
        presentedBoxes.clear()
        liveResizingText = null
        nativeTextResize.item = null
        nativeTextResize.visibility = android.view.View.GONE
        val items = document.items.toList()
        scene.setOrder(items)
        sceneBuild.start(
            items = items,
            // Keep each UI-thread meshing burst short, including on mid-range tablets.
            batchSize = 4,
            onBatch = { batch ->
                scene.batch {
                    for (item in batch) if (item !in sceneBuildRemoved) pushItem(item)
                }
                view.publish()
            },
            // Yield to queued input without imposing 16 ms of artificial latency per four items.
            schedule = { next -> view.post(next) },
        )
    }

    /** Repaint the canvas with whatever the model currently says. */
    fun requestRender() = view.publish()

    // --- tools ---

    /** The single tool armed before this one, for the tap-gesture toggles; null until a switch. */
    private var previousTool: Tool? = null

    /** The tools the eraser and the select tool replaced, for their "switch back" options. */
    private var toolBeforeEraser: Tool? = null
    private var toolBeforeSelect: Tool? = null

    fun armTool(next: Tool) {
        commitText()
        // Leaving the selection tools drops the selection, so its chrome cannot linger over ink.
        if (tool != next && (tool == Tool.SELECT || tool == Tool.LASSO)) interaction.clearSelection()
        // After the clear, so a long-press grab's borrowed selection tool is never remembered.
        if (tool != next) {
            previousTool = tool
            if (next == Tool.ERASER) toolBeforeEraser = tool
            if (next in Tool.SELECTIONS && tool !in Tool.SELECTIONS) toolBeforeSelect = tool
        }
        if (next in Tool.SELECTIONS) lastSelection = next
        adoptTool(next)
    }

    /**
     * "Switch back after erasing", as on a note: a lifted drag of the armed eraser re-arms the tool
     * it replaced. A stylus-tip or side-button erase never armed the eraser, so it is left alone.
     */
    private fun maybeSwitchBackAfterErase() {
        if (tool != Tool.ERASER || !toolConfig(Tool.ERASER).switchBackAfterErase) return
        toolBeforeEraser?.let { armTool(it) }
    }

    /**
     * "Switch back after a selection action", as on a note: a move, resize, turn or menu action of
     * the select tool re-arms the pen it replaced. A long-press grab gives its tool back by itself.
     */
    private fun maybeSwitchBackAfterSelect() {
        if (interaction.grabbing) return
        if (tool !in Tool.SELECTIONS || !toolConfig(tool).switchBackAfterSelect) return
        toolBeforeSelect?.takeIf { it.isStroke }?.let { armTool(it) }
    }

    /** Run the action a finger or stylus tap is mapped to, as the paged editor does. */
    fun dispatchTapGesture(action: String, at: Pt? = null) {
        when (action) {
            "tool_settings" -> if (penMenu.at != null || penMenuTool != null) {
                penMenu.toggle(at ?: Pt(view.width / 2.0, view.height / 2.0))
            }
            "undo" -> undo()
            "redo" -> redo()
            "toggle_pan" -> toggleTool(Tool.PAN)
            "toggle_eraser" -> toggleTool(Tool.ERASER)
            "toggle_lasso" -> toggleTool(Tool.LASSO)
            "toggle_previous" -> previousTool?.let { armTool(it) }
        }
    }

    /** Arm [target], or if it is already armed, return to the previous tool. */
    private fun toggleTool(target: Tool) {
        if (tool == target) previousTool?.let { armTool(it) } else armTool(target)
    }

    /** Show a tool the gesture layer armed by itself: a long-press grab, and its release. */
    private fun adoptTool(next: Tool) {
        toolConfigTick++
        val marked = interaction.connecting
        tool = next
        if (next in Tool.SELECTIONS && !interaction.grabbing) lastSelection = next
        interaction.tool = next
        if (marked != interaction.connecting) publishOverlay()
    }

    // --- selection actions ---

    /**
     * The selection's own clipboard, and the actions the floating menu offers.
     *
     * These are the canvas's siblings of the paged controller's, not a reuse of them: the paged ones
     * are written against pages, and every one of them would need a page index that does not exist
     * here. The behaviour they present is the same, which is what the shared [SelectionMenu] holds
     * them to.
     */
    /** Only text needs a measurer to clone, and the canvas has none; this satisfies the signature. */
    private val textMeasurer = com.xnotes.platform.AndroidTextMeasurer()

    // Boxes following the theme take the dark or light text that reads on this paper, as on a note.
    init {
        textMeasurer.autoTextColor = {
            if (view.paperColor.luminance() < 0.5) com.xnotes.core.text.TextFlow.DEFAULT_COLOR
            else Rgba(28, 28, 28, 255)
        }
    }

    /** Where the floating menu sits, or null while a gesture is running or nothing is selected. */
    override var selectionMenuRect: Rect? by mutableStateOf(null)
        private set

    /** Re-anchor the floating menu over the settled selection, or take it away. */
    private fun refreshSelectionMenu() {
        val box = selection.box
        if (box == null || interaction.mode != CanvasPointerMode.IDLE) {
            selectionMenuRect = null
            return
        }
        val bounds = Rect.bounding(box.corners().map { viewport.contentToViewport(it) })
        // Lift the anchor's top clear of the rotate grip, which is drawn its arm plus its own
        // radius above the box. Without this the bar lands on the grip and buries it. The bottom
        // stays put, so the fallback placement below the selection is unchanged.
        val clearance = OverlayTessellator.GRIP_ARM_PX + OverlayTessellator.GRIP_PX / 2.0
        // The move grip under a small selection sits the same distance below, so the fallback clears it too.
        val below = if (selection.moveGrip(viewport.zoom, OverlayTessellator.GRIP_ARM_PX / viewport.zoom) != null) clearance else 0.0
        selectionMenuRect = Rect(bounds.x, bounds.y - clearance, bounds.w, bounds.h + clearance + below)
    }

    override fun dismissSelectionMenu() {
        selectionMenuRect = null
    }

    /** True, with a word on why, while the active/landing layer is hidden or locked. */
    private fun layerBlocked(): Boolean {
        if (document.layers.open(document.layers.landing())) return false
        onMessage?.invoke(appContext.getString(R.string.layer_blocked), null)
        return true
    }

    /** The canvas's layers; each change is one undo step and repaint is limited to what moved or toggled. */
    val layerActions: LayerActions = object : LayerActions() {
        override val stack get() = document.layers

        override fun selected(): List<CanvasItem> = selection.items.toList()

        override fun itemsOn(layer: Int): List<CanvasItem> =
            document.items.filter { it.layer == layer && !it.layerless && !(it is ImageItem && it.paper) }

        override fun relayer(items: List<CanvasItem>, layer: Int): Command = SetItemLayer(items, layer).also { it.redo() }

        override fun regroup(onTop: Set<CanvasItem>): List<Command> {
            val old = document.items.toList()
            val base = if (onTop.isEmpty()) old else old.filter { it !in onTop } + old.filter { it in onTop }
            val next = document.layers.sorted(base)
            if (sameOrder(old, next)) return emptyList()
            document.replaceAll(next)
            return listOf(ReplaceCanvasItems(document, old, next))
        }

        override fun removeItemsOn(layer: Int): Command? {
            val gone = itemsOn(layer).takeIf { it.isNotEmpty() } ?: return null
            val cmd = EraseCanvasItems.capture(document, gone)
            document.removeAll(gone)
            return cmd
        }

        override fun duplicateItems(layer: Int, newLayer: Int): Command? {
            val source = itemsOn(layer).takeIf { it.isNotEmpty() } ?: return null
            val clones = source.deepCopyAll(textMeasurer)
            com.xnotes.core.model.Groups.refresh(clones, document.items)
            com.xnotes.core.audio.RecordingIds.adopt(clones, document.items, moves = false)
            for (clone in clones) {
                if (!clone.layerless) clone.layer = newLayer
                document.add(clone)
            }
            return AddCanvasItems(document, clones)
        }

        override fun clearSelection() = interaction.clearSelection()

        override fun pushCommand(command: Command) { history.push(command) }

        override fun repaint(toggled: Set<Int>) {
            scene.batch {
                for (item in document.items) {
                    if (!item.layerless && item.layer in toggled) pushItem(item)
                }
            }
            scene.setOrder(document.items)
            view.contentBounds = document.contentBounds()
            view.publish()
        }

        override fun touched() {
            markDirty()
            refresh()
            view.publish()
        }
    }

    /** Delete whatever is selected, as one undoable edit. */
    override fun deleteSelection() {
        val items = selection.items
        if (items.isEmpty()) return
        if (!suppressToast) showToast("Deleted")
        val command = EraseCanvasItems.capture(document, items)
        document.removeAll(items)
        history.push(command)
        interaction.clearSelection()
        markDirty()
        refresh()
        maybeSwitchBackAfterSelect()
    }

    override fun copySelection() {
        if (selection.isEmpty) return
        copyToClipboard(cut = false)
        showToast("Copied")
        maybeSwitchBackAfterSelect()
    }

    /** Put copies of the selection on the item clipboard both panes share; a [cut]'s are spent by the paste that lands them. */
    private fun copyToClipboard(cut: Boolean) {
        ItemClipboard.clip = ItemClipboard.Clip(selection.items.deepCopyAll(textMeasurer), document.dpi, document, cut)
    }

    override fun cutSelection() {
        if (selection.isEmpty) return
        copyToClipboard(cut = true)
        suppressToast = true
        deleteSelection() // also runs the select tool's switch-back, once
        suppressToast = false
        showToast("Cut")
        deleteSelection() // also runs the select tool's switch-back, once
        suppressToast = false
        showToast("Cut")
    }

    /** Clone the selection a nudge down and right, and leave the copies selected. */
    override fun duplicateSelection() {
        if (selection.isEmpty) return
        val clones = selection.items.deepCopyAll(textMeasurer)
        com.xnotes.core.model.Groups.refresh(clones, document.items)
        for (clone in clones) clone.translate(DUPLICATE_NUDGE, DUPLICATE_NUDGE)
        com.xnotes.core.audio.RecordingIds.adopt(clones, document.items, moves = false)
        document.addAllOnLayer(clones, keep = true)
        history.push(AddCanvasItems(document, clones))
        selection.select(clones)
        markDirty()
        refresh()
        publishOverlay()
        maybeSwitchBackAfterSelect()
    }

    /**
     * Pin the selection where it is, then put the selection away, since a locked item cannot stay
     * selected. A held finger over it is the only way back, and it offers exactly that.
     */
    override fun lockSelection() {
        if (selection.isEmpty) return
        val items = selection.items.toList()
        for (item in items) item.locked = true
        history.push(LockItems(items, true))
        interaction.clearSelection()
        markDirty()
        refresh()
        publishOverlay()
        maybeSwitchBackAfterSelect()
    }

    // Tables are a paged-note feature; the infinite canvas has none.

    override val selectionFunction: FunctionSpec? get() = selection.function()?.function

    override fun setSelectionFunction(spec: FunctionSpec): Boolean {
        val command = selection.editFunction(spec) ?: return false
        history.push(command)
        markDirty()
        refresh()
        publishOverlay()
        return true
    }

    // Crop is a paged-note image action; not offered on the infinite canvas.
    override val selectionIsImage: Boolean get() = false
    override fun cropSelection() {}

    override fun selectedTextBox(): TextItem? =
        (selection.items.singleOrNull() as? TextItem)?.takeUnless { it.locked }

    override fun editSelectionText() {
        val box = selectedTextBox()?.takeUnless { it.math } ?: return
        if (tool != Tool.TEXT_BOX) armTool(Tool.TEXT_BOX)
        startBoxEdit(box)
    }

    override val selectionIsText: Boolean get() = selectedTextBox()?.math == false

    override val selectionIsPaint: Boolean
        get() = selection.items.singleOrNull() is com.xnotes.core.model.PaintItem

    override fun editSelectedPainting() {
        val item = selection.items.singleOrNull() as? com.xnotes.core.model.PaintItem ?: return
        onPaintEdit?.invoke(item)
    }

    override val selectionMermaid: com.xnotes.core.model.MermaidSpec?
        get() = (selection.items.singleOrNull() as? com.xnotes.core.model.ImageItem)
            ?.let { com.xnotes.core.model.MermaidPng.readSpec(it.image.file) }

    override fun editSelectedMermaid() {
        val item = selection.items.singleOrNull() as? com.xnotes.core.model.ImageItem ?: return
        if (com.xnotes.core.model.MermaidPng.readSpec(item.image.file) == null) return
        onMermaidEdit?.invoke(item)
    }

    override val selectionModel3D: ImageItem? get() = null
    override fun openSelectedModel3D() {}

    private var boxStyleWas: Pair<TextItem, BoxStyle>? = null

    /** Frame the selected box; a [preview] skips history, and the next call records all since as one step. */
    override fun setSelectedBoxStyle(style: BoxStyle, preview: Boolean) {
        val box = selectedTextBox() ?: return
        val was = boxStyleWas?.takeIf { it.first === box }?.second ?: box.box
        box.box = style
        boxStyleWas = if (preview) box to was else null
        document.itemsChanged(listOf(box))
        selection.refreshBox()
        if (!preview && style != was) {
            history.push(OnCanvas(document, RestyleBox(box, was, style), listOf(box)))
            markDirty()
        }
        refresh()
        publishOverlay()
    }

    override val singleSelectedSticky: com.xnotes.core.model.StickyNoteItem?
        get() = selection.items.singleOrNull() as? com.xnotes.core.model.StickyNoteItem

    override fun editSelectedSticky() {
        val item = singleSelectedSticky ?: return
        onStickyEditText?.invoke(item)
    }

    override fun toggleSelectedStickyCollapsed() {
        val item = singleSelectedSticky ?: return
        toggleStickyCollapsed(item)
    }

    override val singleSelectedLeanAnchor: com.xnotes.core.model.LeanAnchorItem?
        get() = selection.items.singleOrNull() as? com.xnotes.core.model.LeanAnchorItem

    override fun openSelectedLeanAnchor() {
        val item = singleSelectedLeanAnchor ?: return
        openLeanAnchor(item)
    }

    override fun editSelectedLeanAnchor() {
        val item = singleSelectedLeanAnchor ?: return
        onLeanAnchorEdit?.invoke(item)
    }

    override val singleSelectedBrowserAnchor: com.xnotes.core.model.BrowserAnchorItem?
        get() = selection.items.singleOrNull() as? com.xnotes.core.model.BrowserAnchorItem

    override fun openSelectedBrowserAnchor() {
        val item = singleSelectedBrowserAnchor ?: return
        openBrowserAnchor(item)
    }

    override fun editSelectedBrowserAnchor() {
        val item = singleSelectedBrowserAnchor ?: return
        onBrowserAnchorEdit?.invoke(item)
    }

    override fun browserAnchorAt(content: Pt): com.xnotes.core.model.BrowserAnchorItem? {
        val pad = 12.0 / viewport.zoom.coerceAtLeast(0.05)
        return document.itemsIn(Rect(content.x - pad, content.y - pad, pad * 2, pad * 2))
            .filter { document.layers.editable(it) && it.omittedBy == 0 }
            .lastOrNull { it is com.xnotes.core.model.BrowserAnchorItem && !it.locked && it.contains(content) } as? com.xnotes.core.model.BrowserAnchorItem
    }

    override fun openBrowserAnchor(item: com.xnotes.core.model.BrowserAnchorItem) {
        onBrowserAnchorOpen?.invoke(item)
    }

    override fun editBrowserAnchor(item: com.xnotes.core.model.BrowserAnchorItem) {
        onBrowserAnchorEdit?.invoke(item)
    }

    /** Record an edited browser icon as one undoable canvas edit. Main thread. */
    fun updateBrowserAnchorHistory(
        item: com.xnotes.core.model.BrowserAnchorItem,
        before: com.xnotes.core.model.GeometrySnapshot,
        after: com.xnotes.core.model.GeometrySnapshot,
    ): Boolean {
        if (!document.holds(item) || layerBlocked()) return false
        val cmd = com.xnotes.core.history.TransformItems(listOf(item), listOf(before), listOf(after))
        document.itemsChanged(listOf(item))
        history.push(com.xnotes.core.infinite.OnCanvas(document, cmd, listOf(item)))
        markDirty()
        refresh()
        publishOverlay()
        return true
    }

    /** A lone selected item can carry a clickable link, as on a paged note. */
    override val selectionCanLink: Boolean get() = selection.items.size == 1

    /** The selected item's hyperlink, or null when none / not a single item. */
    override val selectionLink: String? get() = selection.items.singleOrNull()?.link

    /** Set (or clear, when null) the selected item's hyperlink, and mark the canvas for save. */
    override fun setSelectionLink(url: String?) {
        val item = selection.items.singleOrNull() ?: return
        val next = url?.trim()?.ifEmpty { null }
        if (item.link == next) return
        item.link = next
        markDirty()
        view.publish()
    }

    /** A finger/pan tap on an item's clickable link: opens a website or mail link, true when one took it. */
    fun tapItemLink(at: Pt): Boolean {
        val item = document.itemsIn(Rect(at.x - 1.0, at.y - 1.0, 2.0, 2.0))
            .filter { document.layers.open(it) }
            .lastOrNull { it.link != null && it.contains(at) } ?: return false
        openLink(item.link)
        return true
    }

    /** Host hook to follow a tapped note-link button card: self coordinate or another file. */
    var onNoteLinkOpen: ((com.xnotes.core.model.NoteLinkItem) -> Unit)? = null

    fun tapNoteLink(item: com.xnotes.core.model.NoteLinkItem): Boolean {
        onNoteLinkOpen?.invoke(item)
        return onNoteLinkOpen != null
    }

    /** Place a note-link button on the canvas at [atContent] or the view centre, undoably. */
    fun insertNoteLink(
        displayName: String,
        targetUri: String,
        targetName: String,
        pages: List<Int>,
        color: com.xnotes.core.model.Rgba,
        atContent: Pt? = null,
        targetCanvasPoint: Pt? = null,
        targetId: String = "",
    ): com.xnotes.core.model.NoteLinkItem? {
        if (layerBlocked()) return null
        val centre = atContent ?: viewport.centerContent
        val box = com.xnotes.core.model.NoteLinkItem.boxAt(centre)
        val spot = targetCanvasPoint?.takeIf {
            targetUri.isBlank() && it.x.isFinite() && it.y.isFinite()
        }
        val stableTarget = if (targetUri.isBlank()) "" else targetId.ifBlank {
            com.xnotes.platform.FileIdentity.idForUri(targetUri).orEmpty()
        }
        val item = com.xnotes.core.model.NoteLinkItem(
            rect = box,
            displayName = displayName,
            targetUri = targetUri,
            targetName = targetName,
            pages = pages,
            color = color,
            targetPoint = null,
            targetId = stableTarget,
            targetCanvasPoint = spot,
        )
        if (!commitItem(item)) return null
        selection.select(listOf(item))
        publishOverlay()
        return item
    }

    /** Centre the view on a content coordinate (a self note-link destination). */
    fun jumpToContentPoint(point: Pt) {
        viewport.centerOn(point.x, point.y)
        onViewChanged()
        view.publish()
    }

    private var pointPickMarkerContent: Pt? = null

    /** Coordinate-pick mode for a self note link: pan/zoom, tap a spot, and confirm. */
    fun startCanvasPointPick(onPick: (Pt) -> Unit) {
        interaction.pointPick = { vp -> onPick(viewport.viewportToContent(vp)) }
        pointPickMarkerContent = null
        publishOverlay()
    }

    fun setCanvasPointPickMarker(content: Pt?) {
        pointPickMarkerContent = content
        publishOverlay()
    }

    fun stopCanvasPointPick() {
        if (interaction.pointPick == null && pointPickMarkerContent == null) return
        interaction.pointPick = null
        pointPickMarkerContent = null
        publishOverlay()
    }

    /** Open a link stored on a canvas item. A paged location has no meaning on the infinite canvas. */
    private fun openLink(url: String?) {
        val target = com.xnotes.core.links.DocLink.parse(url) ?: return
        when (target) {
            is com.xnotes.core.links.LinkTarget.Point ->
                onMessage?.invoke(appContext.getString(R.string.link_location_missing), null)
            is com.xnotes.core.links.LinkTarget.Url -> {
                val u = target.url.trim()
                val ok = u.startsWith("http://", ignoreCase = true) ||
                    u.startsWith("https://", ignoreCase = true) ||
                    u.startsWith("mailto:", ignoreCase = true)
                if (!ok) return
                runCatching {
                    appContext.startActivity(
                        android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
        }
    }

    override val selectionHasInk: Boolean get() = false
    override fun convertSelectionToText() {}
    override val canConvertToMath: Boolean get() = false
    override val selectionMath: String? get() = selectedTextBox()?.takeIf { it.math }?.text

    override fun setSelectionMath(latex: String): Boolean {
        val box = selectedTextBox()?.takeIf { it.math } ?: return false
        val old = box.text
        box.text = latex
        if (box.mathBox() == null) {
            box.text = old
            return false
        }
        box.mathBox()?.let { box.width = it.width }
        history.push(OnCanvas(document, EditText(box, old, latex), listOf(box)))
        document.itemsChanged(listOf(box))
        selection.refreshBox()
        markDirty()
        refresh()
        publishOverlay()
        return true
    }
    override fun convertSelectionToMath() {}
    override val canSendSelectionToMath: Boolean get() = false
    override fun sendSelectionToMathStudio(destination: MathStudioDestination) {}

    override fun unlockItem(item: CanvasItem) {
        if (!item.locked) return
        item.locked = false
        history.push(LockItems(listOf(item), false))
        markDirty()
        refresh()
    }

    /**
     * Paste the clipboard with its top-left at [atContent]; without one, a nudge from where it was
     * copied on this canvas, or centred in the view when it came from elsewhere.
     */
    fun pasteClipboard(atContent: Pt? = null) {
        val clip = ItemClipboard.clip ?: return
        val home = clip.isFrom(document)
        val clones = ItemClipboard.copiesFor(clip, document.dpi, home, textMeasurer)
        if (clones.any { !it.layerless } && layerBlocked()) return
        var box: Rect? = null
        for (clone in clones) box = box?.union(clone.bounds()) ?: clone.bounds()
        val bounds = box ?: return
        val (dx, dy) = when {
            atContent != null -> atContent.x - bounds.left to atContent.y - bounds.top
            home -> DUPLICATE_NUDGE to DUPLICATE_NUDGE
            else -> viewport.centerContent.let { c -> c.x - bounds.center.x to c.y - bounds.center.y }
        }
        for (clone in clones) clone.translate(dx, dy)
        com.xnotes.core.model.Groups.refresh(clones, document.items)
        com.xnotes.core.audio.RecordingIds.adopt(clones, document.items, moves = clip.cut)
        document.addAllOnLayer(clones, keep = home)
        history.push(AddCanvasItems(document, clones))
        showToast("Inserted")
        if (clip.cut && ItemClipboard.clip === clip) ItemClipboard.clip = null
        selection.select(clones)
        armTool(Tool.SELECT)
        markDirty()
        refresh()
        publishOverlay()
    }

    override val hasClipboardItems: Boolean get() = ItemClipboard.clip != null

    // --- long-press paste menu ---

    /** Where a held finger opened the paste menu, or null when no menu is open. */
    override var contextMenu: ContextMenuTarget? by mutableStateOf(null)

    /** The armed tool's settings, opened at the pen by the side button (see [PenMenuState]). */
    override val penMenu = PenMenuState()

    // The canvas's own toolbar has no text or markup settings to show.
    override val penMenuTool: Tool? get() = tool.takeIf { it.hasSettings && it != Tool.TEXT && it != Tool.TEXT_BOX && it != Tool.MARKUP }

    override val clipboardHasImage: Boolean
        get() = com.xnotes.platform.SystemClipboard.hasImage(appContext)

    override fun dismissContextMenu() {
        contextMenu = null
    }

    override fun pasteItemsAt(content: Pt) {
        pasteClipboard(content)
    }

    override fun pasteClipboardImageAt(content: Pt) {
        val bytes = com.xnotes.platform.SystemClipboard.imageBytes(appContext) ?: return
        insertImage(bytes, content)
        showToast("Inserted")
    }

    // --- crop: a lone picture cut down to part of itself, for good ---

    override fun canCropSelection(): Boolean = selection.items.singleOrNull() is ImageItem

    override var cropFrame by mutableStateOf<CropFrame?>(null)
        private set

    /** The picture in crop mode, or null outside it. */
    private var cropping: ImageItem? = null

    override fun startCrop() {
        val item = selection.items.singleOrNull() as? ImageItem ?: return
        interaction.clearSelection()
        publishOverlay()
        cropping = item
        val c = viewport.contentToViewport(item.rect.center)
        cropFrame = CropFrame(
            c.x.toFloat(), c.y.toFloat(), (item.rect.w * viewport.zoom).toFloat(), (item.rect.h * viewport.zoom).toFloat(),
            Math.toDegrees(item.angle).toFloat(),
        )
    }

    override fun finishCrop(part: Rect?) {
        val item = cropping ?: return
        cropping = null
        cropFrame = null
        if (part == null || com.xnotes.core.model.ImageCrop.isWhole(part)) return
        val dir = imageDir ?: return
        val image = item.image
        val source = com.xnotes.core.model.ImageCrop.sourceRect(item, image.width, image.height, part)
        decodeExecutor.execute {
            val cut = com.xnotes.platform.ImageCropper.crop(image.file, image.width, image.height, source, dir)
            mainHandler.post {
                if (cut == null || item.image !== image) {
                    if (cut == null) onMessage?.invoke(appContext.getString(R.string.err_crop), null)
                    return@post
                }
                val cmd = com.xnotes.core.infinite.OnCanvas(
                    document,
                    com.xnotes.core.history.ReplaceImage(item, image to item.rect, cut to com.xnotes.core.model.ImageCrop.croppedRect(item, part)),
                    listOf(item),
                )
                cmd.redo()
                history.push(cmd)
                markDirty()
                refresh()
                publishOverlay()
            }
        }
    }

    override fun copySelectionAsImage() {
        val bmp = renderSelectionBitmap() ?: run {
            onMessage?.invoke(appContext.getString(R.string.err_copy_image), null)
            return
        }
        com.xnotes.platform.SystemClipboard.putImageAsync(appContext, bmp, "xnotes selection") { ok ->
            onMessage?.invoke(appContext.getString(if (ok) R.string.image_copied else R.string.err_copy_image), null)
        }
    }

    override fun selectionImageForShare(): java.io.File? {
        val bmp = renderSelectionBitmap()
        val file = try {
            bmp?.let { com.xnotes.platform.ShareFiles.png(appContext, it, document.title) }
        } finally {
            bmp?.let { if (!it.isRecycled) it.recycle() }
        }
        if (file == null) onMessage?.invoke(appContext.getString(R.string.err_share_image), null)
        return file
    }

    /**
     * The selected items alone over the canvas's paper and ruling, cut to their bounds, at twice
     * content size with the longest side capped, like the paged Screenshot tool's capture.
     */
    private fun renderSelectionBitmap(): android.graphics.Bitmap? {
        if (selection.isEmpty) return null
        val items = selection.items.filter { document.holds(it) }.forExport()
        val bounds = items.map { it.paintBounds() }.reduceOrNull { a, b -> a.union(b) } ?: return null
        if (bounds.w <= 0.0 || bounds.h <= 0.0) return null
        val maxDim = 4096.0
        val res = minOf(2.0, maxDim / bounds.w, maxDim / bounds.h).coerceAtLeast(0.05)
        val surface = com.xnotes.platform.AndroidRasterSurface.create(
            kotlin.math.ceil(bounds.w * res).toInt().coerceIn(1, maxDim.toInt()),
            kotlin.math.ceil(bounds.h * res).toInt().coerceIn(1, maxDim.toInt()),
        )
        surface.fill(if (document.background.invertColors) view.paperColor.inverted() else view.paperColor)
        val base = surface.renderer()
        // The shared-image decode cache must not be polluted, so image inversion stays scoped
        // to this capture's renderer.
        base.invertImageContent = document.background.invertColors && document.background.invertImages
        val r: com.xnotes.core.pal.Renderer =
            if (document.background.invertColors) com.xnotes.core.pal.InvertingRenderer(base) else base
        r.scale(res, res)
        r.translate(-bounds.left, -bounds.top)
        val bg = document.background
        if (bg.pattern != com.xnotes.core.model.PagePattern.NONE) {
            val spacing = bg.clampedSpacing
            val period = spacing * com.xnotes.core.infinite.BackgroundPattern.levelMultiplier(spacing, res)
            com.xnotes.core.model.paintPagePattern(r, bg.pattern, bg.patternColor, period, bounds, bounds)
        }
        for (item in items) item.paint(r)
        return surface.bitmap
    }

    // --- groups ---

    override fun canGroupSelection(): Boolean = com.xnotes.core.model.Groups.canGroup(selection.items)

    override fun canUngroupSelection(): Boolean = com.xnotes.core.model.Groups.hasGroup(selection.items)

    override fun groupSelection() {
        if (!canGroupSelection()) return
        history.push(com.xnotes.core.history.Regroup(selection.items, com.xnotes.core.model.Groups.nextId(document.items)).also { it.redo() })
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun ungroupSelection() {
        val grouped = selection.items.filter { it.group != null }
        if (grouped.isEmpty()) return
        history.push(com.xnotes.core.history.Regroup(grouped, null).also { it.redo() })
        markDirty()
        refresh()
        publishOverlay()
    }

    /** Restack the selection. On a flat canvas that is purely a reorder of the item list. */
    override fun arrange(how: com.xnotes.core.model.Arrange) {
        if (selection.isEmpty) return
        val before = document.items.toList()
        val picked = HashSet(selection.items)
        val after = com.xnotes.core.model.arrangeOrder(before, { it in picked }, how) { it.paintBounds() }
        val back = how == com.xnotes.core.model.Arrange.BACK || how == com.xnotes.core.model.Arrange.BACKWARD
        // A highlighter otherwise paints over all ink whatever its depth, so going back keeps it behind.
        val entries = if (back) selection.items.filterIsInstance<Stroke>().mapNotNull { stroke ->
            if (stroke.tool != Tool.HIGHLIGHTER || stroke.config.highlighterBehind) null
            else RestyleHighlighters.Entry(stroke, stroke.config, stroke.config.copy(highlighterBehind = true))
        } else emptyList()
        val restyle = if (entries.isEmpty()) null else RestyleHighlighters(entries).also { it.redo() }
        val reorder = !com.xnotes.core.infinite.sameOrder(before, after)
        if (reorder || restyle != null) {
            if (reorder) document.replaceAll(after)
            if (restyle != null && !reorder) document.itemsChanged(selection.items)
            val cmds = listOfNotNull(
                ReplaceCanvasItems(document, before, after).takeIf { reorder },
                restyle?.let { OnCanvas(document, it, selection.items) },
            )
            history.push(cmds.singleOrNull() ?: CompositeCommand(cmds))
            markDirty()
            refresh()
            publishOverlay()
        }
        maybeSwitchBackAfterSelect()
    }

    override fun selectionStyles(): List<DrawStyle> = selection.items.mapNotNull { DrawStyle.of(it) }

    override fun selectionFills(): List<Rgba> = selection.items.mapNotNull { (it as? ShapeItem)?.fillRgba }

    override fun refillSelection(color: Rgba?, preview: Boolean) {
        val shapes = selection.items.mapNotNull { (it as? ShapeItem)?.takeIf { s -> s.fillRgba != null } }
        if (shapes.isEmpty()) return
        val baseline = refillBaseline ?: shapes.associateWith { it.fillRgba }
        refillBaseline = if (preview) baseline else null
        com.xnotes.core.history.RefillShapes(com.xnotes.core.history.RefillShapes.of(shapes, color)).redo()
        document.itemsChanged(shapes)
        if (!preview) {
            val entries = baseline.mapNotNull { (s, before) ->
                s.fillRgba.takeIf { it != before }?.let { com.xnotes.core.history.RefillShapes.Entry(s, before, it) }
            }
            if (entries.isNotEmpty()) history.push(OnCanvas(document, com.xnotes.core.history.RefillShapes(entries), entries.map { it.shape }))
            color?.let { onColorRemembered?.invoke(it) }
        }
        markDirty()
        refresh()
        publishOverlay()
    }

    /** The fills as a refill preview found them, so its settling call records them as one step. */
    private var refillBaseline: Map<ShapeItem, Rgba?>? = null

    override fun selectionTapePattern(): com.xnotes.core.model.TapePattern? =
        selection.items.firstNotNullOfOrNull { (it as? TapeItem)?.pattern }

    override fun setSelectionTapePattern(pattern: com.xnotes.core.model.TapePattern) {
        val tapes = selection.items.filterIsInstance<TapeItem>()
        val entries = com.xnotes.core.history.RepatternTape.of(tapes, pattern)
        if (entries.isEmpty()) return
        val command = com.xnotes.core.history.RepatternTape(entries)
        command.redo()
        document.itemsChanged(entries.map { it.tape })
        history.push(OnCanvas(document, command, entries.map { it.tape }))
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun selectionCount(): ShapeCount? = ShapeCount.of(selection.items.singleOrNull() as? ShapeItem)

    override fun canLabelSelection(): Boolean = (selection.items.singleOrNull() as? Labelled)?.let { it.takesLabel && !it.locked } == true

    override fun selectionHasLabel(): Boolean = (selection.items.singleOrNull() as? Labelled)?.label?.text?.isNotBlank() == true

    override fun canRerouteSelection(): Boolean =
        selection.loneConnector?.let { !it.locked && (it.routing.orthogonal || it.waypoints.isNotEmpty()) } == true

    override fun rerouteSelection() {
        val c = selection.loneConnector ?: return
        val follow = selection.followOf(listOf(c), rigid = false, pin = false)
        val before = c.snapshotGeometry()
        val margin = InfiniteInteraction.ROUTE_MARGIN_DP * devicePxPerDp / viewport.zoom
        // Order-independent: Glue.reroute sorts its obstacles by distance itself.
        com.xnotes.core.model.Glue.reroute(c, document.itemsInUnsorted(com.xnotes.core.model.Glue.routeArea(c.start.at, c.end.at, margin)), margin)
        follow.follow(com.xnotes.core.geometry.Affine.IDENTITY)
        val changed = listOf<CanvasItem>(c) + follow.items
        document.itemsChanged(changed)
        history.push(selection.commandFor(changed, listOf(before) + follow.startSnapshots))
        selection.refreshBox()
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun canMirrorSelection(): Boolean = !selection.isEmpty && selection.items.all { it.mirrorable }

    override fun mirrorSelection(upsideDown: Boolean) {
        if (!canMirrorSelection()) return
        selection.mirror(upsideDown)?.let { history.push(it) }
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun documentDpi(): Int = document.dpi

    override fun selectionSize(): Pair<Double, Double>? {
        if (selection.loneConnector != null || selection.items.singleOrNull() is com.xnotes.core.model.TableItem) return null
        val box = selection.box ?: return null
        return box.halfW * 2.0 to box.halfH * 2.0
    }

    override fun resizeSelection(width: Double, height: Double) {
        val (bw, bh) = selectionSize() ?: return
        val box = selection.box ?: return
        if (width <= 0.0 || height <= 0.0) return
        selection.transform(
            Affine.scaleAlongAxes(box.center, box.angle, if (bw > 0.0) width / bw else 1.0, if (bh > 0.0) height / bh else 1.0),
        )?.let { history.push(it) }
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun labelSelection() {
        val shape = selection.items.singleOrNull() as? Labelled ?: return
        if (shape.takesLabel && !shape.locked) startLabelEdit(shape)
    }

    // --- shape labels, typed in the overlay a note's text boxes use ---

    /** The shape or connector whose label is open in the overlay, and that label as it was before. */
    private var editingLabel: Labelled? = null
    private var labelBefore: ShapeLabel? = null
    /** New text hosts are drafts until the user commits nonblank text. */
    private var newTextBoxDraft: ShapeItem? = null
    private var editingTextItem: TextItem? = null

    /** The rich box as it was before editing, or null for a new draft not yet on the canvas. */
    private class BoxBefore(
        val paras: List<com.xnotes.core.text.Paragraph>,
        val text: String,
        val base: BoxBase,
    )
    private var boxBefore: BoxBefore? = null

    /** Where the overlay sits while a label is open, or null. */
    var editingField by mutableStateOf<com.xnotes.canvas.EditingField?>(null)
        private set

    /** Stable identity for one edit session; never carry an IME buffer into another box. */
    var textEditSession by mutableStateOf(0L)
        private set

    override var textBar by mutableStateOf<com.xnotes.canvas.TextBar?>(null)
        private set
    override val editAccent: com.xnotes.core.model.Rgba get() = palette?.selectionAccent(view.paperColor) ?: InkPalette.DEFAULT

    /** The type a new label starts in, following the last one styled. */
    private var textFace: FontFace = TextItem.DEFAULT_FACE
    private var textPointSize: Double = TextItem.DEFAULT_POINT_SIZE

    /** What a new text box starts as; the Text box tool's popup, owned by the paged editor. */
    var boxDefaults: () -> BoxDefaults = { BoxDefaults() }

    /** The canvas Text Box tool draws a box, its text wrapping at that width; a tap creates one at the point. */
    private fun createTextBox(from: Pt, to: Pt) {
        if (layerBlocked()) return
        val rect = Rect.fromPoints(from, to)
        if (rect.w * viewport.zoom < com.xnotes.canvas.InteractionController.TEXT_DRAG_SLOP) return createTextItem(from)
        val d = boxDefaults()
        val w = (rect.w - 2 * TextItem.PAD_X).coerceAtLeast(com.xnotes.canvas.InteractionController.MIN_BOX_TEXT_WIDTH)
        val box = TextItem(
            Pt(rect.left + TextItem.PAD_X, rect.top + TextItem.PAD_Y), w,
            text = "", rgba = d.color, pointSize = d.sizePt, face = d.face, measurer = textMeasurer,
        )
        box.box = d.box
        startBoxEdit(box)
    }

    /** Open the room an Insert space drag from [from] to [to] marked, as one undo step; connectors glued to what moves follow. */
    private fun insertSpace(from: Pt, to: Pt) {
        val slop = com.xnotes.canvas.InteractionController.TAP_SLOP / viewport.zoom
        if (maxOf(kotlin.math.abs(to.x - from.x), kotlin.math.abs(to.y - from.y)) < slop) return
        val split = !configFor(Tool.INSERT_SPACE).insertWholeStrokes
        val axes = listOf(true to to.x - from.x, false to to.y - from.y)
        fun fate(item: CanvasItem, sideways: Boolean, d: Double): com.xnotes.core.infinite.CanvasInsertSpace.Fate {
            val (lo, hi) = com.xnotes.core.room.RoomCut.reach(item, sideways)
            // A grouped item is never cut, so its group does not come apart in pieces.
            val cuttable = item.group == null && (item is Stroke || item is ImageItem)
            return com.xnotes.core.infinite.CanvasInsertSpace.fate(lo, hi, if (sideways) from.x else from.y, d, cuttable, split)
        }
        // Glued connectors are left to follow what they are glued to.
        val items = document.items.filterNot { !document.layers.shows(it) || it is com.xnotes.core.model.ConnectorItem && (it.start.target != null || it.end.target != null) }.toMutableList()
        val touched = items.filter { item -> axes.any { (sideways, d) -> fate(item, sideways, d) != com.xnotes.core.infinite.CanvasInsertSpace.Fate.STAYS } }
        if (touched.isEmpty()) return
        // Built before anything changes, as it notes where each glued connector started.
        val follow = selection.followOf(touched, rigid = false, pin = true)
        val before = java.util.IdentityHashMap<CanvasItem, com.xnotes.core.model.GeometrySnapshot>()
        for (item in touched) before[item] = item.snapshotGeometry()
        val pieces = ArrayList<CanvasItem>()
        // One axis after the other: moving across leaves what lies down the page as it was, and the pieces of the first cut meet the second.
        for ((sideways, d) in axes) {
            if (d == 0.0) continue
            val dx = if (sideways) d else 0.0
            val dy = if (sideways) 0.0 else d
            for (item in items.toList()) when (fate(item, sideways, d)) {
                com.xnotes.core.infinite.CanvasInsertSpace.Fate.STAYS -> Unit
                com.xnotes.core.infinite.CanvasInsertSpace.Fate.MOVES -> item.translate(dx, dy)
                com.xnotes.core.infinite.CanvasInsertSpace.Fate.CUT -> {
                    val (near, far) = com.xnotes.core.room.RoomCut.split(item, sideways, if (sideways) from.x else from.y) ?: continue
                    near.layer = item.layer
                    far.layer = item.layer
                    pieces += far
                    items += far
                    (if (d > 0) far else near).translate(dx, dy)
                }
            }
        }
        for (piece in pieces) document.add(piece)
        follow.follow(com.xnotes.core.geometry.Affine.IDENTITY)
        val changed = touched + follow.items
        document.itemsChanged(changed)
        val transform = selection.commandFor(changed, touched.map { before[it]!! } + follow.startSnapshots)
        history.push(if (pieces.isEmpty()) transform else CompositeCommand(listOf(AddCanvasItems(document, pieces), transform)))
        markDirty()
        refresh()
    }

    /** Tapping a previously typed box reopens it, like the notebook's Text Box tool. */
    private fun editTextBoxAt(at: Pt): Boolean {
        val reach = 8.0 / viewport.zoom
        val near = Rect(at.x - reach, at.y - reach, 2 * reach, 2 * reach)
        val text = document.itemsIn(near).filter { document.layers.open(it) }.lastOrNull {
            it is TextItem && !it.locked && it.contains(at)
        } as? TextItem
        if (text != null) {
            if (text.math) {
                selection.select(listOf(text))
                publishOverlay()
            } else {
                startBoxEdit(text)
            }
            return true
        }
        // Old canvases stored a dragged text box as an invisible shape host with a label.
        val shape = document.itemsIn(near).filter { document.layers.open(it) }.lastOrNull {
            it is ShapeItem && !it.locked &&
                (it.shape == ShapeKind.RECTANGLE || it.shape == ShapeKind.POLYGON) &&
                it.label != null && it.strokeWidth == 0.0 && it.strokeRgba.a == 0 &&
                it.fillRgba == null && it.labelContains(at)
        } as? ShapeItem ?: return false
        startLabelEdit(shape)
        return true
    }

    /** A double tap on an unselected shape that takes a label types it, with the tools a note allows. */
    private fun onDoubleTap(vp: com.xnotes.core.geometry.Pt, toolType: Int, selectedBefore: Set<CanvasItem>) {
        if (editingLabel != null || editingTextItem != null) return
        val at = viewport.viewportToContent(vp)
        val text = document.itemsIn(Rect(at.x - 1.0, at.y - 1.0, 2.0, 2.0)).filter { document.layers.open(it) }.lastOrNull {
            it is TextItem && !it.locked && !it.math && it.contains(at)
        } as? TextItem
        if (text != null) {
            startBoxEdit(text)
            return
        }
        interaction.labelTargetAt(vp, toolType, selectedBefore)?.let { startLabelEdit(it) }
    }

    /** The Text box tool's tap on empty canvas: a new box hugging its text, its first line there. */
    private fun createTextItem(at: Pt) {
        if (layerBlocked()) return
        val d = boxDefaults()
        val line = textMeasurer.lineHeight(com.xnotes.core.pal.FontSpec(d.sizePt, d.face))
        val box = TextItem(
            Pt(at.x, at.y - line / 2.0), text = "", rgba = d.color, pointSize = d.sizePt, face = d.face,
            measurer = textMeasurer, autoWidth = true,
        )
        box.box = d.box
        startBoxEdit(box)
    }

    /** Open [box] in the overlay. A rich box keeps its runs; a plain edit preserves untouched paragraphs. */
    private fun startBoxEdit(box: TextItem) {
        commitText()
        interaction.clearSelection()
        if (nativeTextResize.item === box) {
            nativeTextResize.item = null
            nativeTextResize.visibility = android.view.View.GONE
        }
        editingTextItem = box
        textEditSession++
        val existing = document.holds(box)
        boxBefore = if (existing) BoxBefore(box.flow.paragraphs.toList(), box.text, BoxBase.of(box)) else null
        textFace = box.face
        textPointSize = box.pointSize
        if (existing) {
            box.canvasEditingHidden = true
            document.itemChanged(box)
        }
        refreshField()
        view.publish()
    }

    private fun startLabelEdit(shape: Labelled) {
        commitText()
        interaction.clearSelection()
        editingLabel = shape
        textEditSession++
        labelBefore = shape.label
        val l = shape.label ?: ShapeLabel("", ShapeLabel.styleFor(shape, textPointSize, textFace), textMeasurer).also { shape.label = it }
        textFace = l.style.face
        textPointSize = l.style.pointSize
        shape.labelHidden = true
        document.itemChanged(shape)
        refreshField()
        view.publish()
    }

    override fun updateEditingText(text: String) {
        editingTextItem?.let {
            it.text = text
            refreshField()
            return
        }
        val shape = editingLabel ?: return
        shape.label = shape.label?.withText(text)
        document.itemChanged(shape)
        refreshField()
    }

    /** Append dictated plain text to the open canvas text box or label; false when none is editing. */
    override fun insertDictatedText(text: String): Boolean {
        val core = text.trim()
        if (core.isEmpty()) return false
        editingTextItem?.let { box ->
            box.text = box.text + com.xnotes.core.speech.WhisperText.dictatedText(box.text, "", core)
            refreshField()
            return true
        }
        val shape = editingLabel ?: return false
        val current = shape.label?.text.orEmpty()
        shape.label = shape.label?.withText(current + com.xnotes.core.speech.WhisperText.dictatedText(current, "", core))
        document.itemChanged(shape)
        refreshField()
        return true
    }

    override fun panWhileEditing(dxFinger: Float, dyFinger: Float) {
        if (editingLabel == null && editingTextItem == null) return
        viewport.panByViewport(dxFinger.toDouble(), dyFinger.toDouble())
        onViewChanged()
        view.publish()
    }

    override fun setTextFace(face: FontFace) {
        textFace = face
        restyleLabel { it.copy(face = face) }
    }

    override fun setTextPointSize(size: Double) {
        val s = size.coerceIn(InteractionController.TEXT_MIN_PT, InteractionController.TEXT_MAX_PT)
        textPointSize = s
        restyleLabel { it.copy(pointSize = s) }
    }

    /** Restyle the open label; the whole edit is one undo step, taken when it ends. */
    private fun restyleLabel(change: (TextStyle) -> TextStyle) {
        editingTextItem?.let {
            change(TextStyle.of(it)).applyTo(it)
            refreshField()
            return
        }
        val shape = editingLabel ?: return
        val l = shape.label ?: return
        shape.label = l.withStyle(change(l.style))
        document.itemChanged(shape)
        refreshField()
    }

    /**
     * End the box edit. A new box goes on the canvas only with words, an emptied one comes off, and
     * any change is one undo step. The overlay types plain text, so a box keeps its rich runs unless its words changed.
     */
    private fun commitBox(box: TextItem) {
        val before = boxBefore
        editingTextItem = null
        boxBefore = null
        editingField = null
        textBar = null
        box.canvasEditingHidden = false
        when {
            before == null -> if (box.text.isNotBlank()) commitItem(box)
            box.text.isBlank() -> {
                RebaseBox(box, BoxBase.of(box), before.base).redo()
                box.flow.paragraphs.clear()
                box.flow.paragraphs.addAll(before.paras)
                box.reflow()
                history.push(EraseCanvasItems.capture(document, listOf(box)))
                document.remove(box)
                markDirty()
                refresh()
            }
            else -> {
                val words = if (box.text == before.text) before.paras else TextItem.keepUnchanged(before.paras, box.flow.paragraphs.toList())
                val base = BoxBase.of(box)
                box.flow.paragraphs.clear()
                box.flow.paragraphs.addAll(before.paras)
                if (words === before.paras && base == before.base) {
                    box.reflow()
                    document.itemChanged(box)
                } else {
                    val edit = CompositeCommand(
                        listOf(FlowSplice(box.flow, 0, before.paras, words), RebaseBox(box, before.base, base)),
                    )
                    val command = OnCanvas(document, BoxEdit(box, edit), listOf(box))
                    command.redo()
                    history.push(followTyped(box)?.let { CompositeCommand(listOf(command, it)) } ?: command)
                    markDirty()
                    refresh()
                }
            }
        }
        // The box stays selected, as on a note, so it can be moved or opened again at once.
        if (document.holds(box)) selection.select(listOf(box))
        publishOverlay()
        view.publish()
    }

    /** A box that grew or shrank as it was typed in takes the connectors glued to it along. */
    private fun followTyped(box: TextItem): Command? {
        val follow = selection.followOf(listOf(box), rigid = false, pin = false)
        if (follow.isEmpty) return null
        follow.follow(Affine.IDENTITY)
        return selection.commandFor(follow.items, follow.startSnapshots)
    }

    /** End the label or box edit with its current (or [text]) words: blank clears the label; any change is one undo step. */
    override fun commitText(text: String?) {
        editingTextItem?.let { box ->
            text?.let { box.text = it }
            return commitBox(box)
        }
        val shape = editingLabel ?: return
        text?.let { t -> shape.label = shape.label?.withText(t) }
        val before = labelBefore
        val after = shape.label?.takeIf { it.text.isNotBlank() }
        shape.label = after
        shape.labelHidden = false
        editingLabel = null
        labelBefore = null
        editingField = null
        textBar = null
        if (newTextBoxDraft === shape) {
            newTextBoxDraft = null
            if (after == null) {
                // Cancelled or empty drafts must never leave invisible shapes in the document.
                document.remove(shape)
            } else {
                val box = shape.box
                val requiredHeight = after.height(box.w)
                if (requiredHeight > box.h) shape.end = Pt(shape.end.x, shape.start.y + requiredHeight)
                document.itemChanged(shape)
                history.push(AddCanvasItem(document, shape))
                markDirty()
                refresh()
            }
            view.publish()
            return
        }
        document.itemChanged(shape)
        val changed = if (after == null) before != null else !after.sameAs(before)
        if (changed) {
            history.push(OnCanvas(document, EditLabel(shape, before, after), listOf(shape)))
            markDirty()
            refresh()
        }
        view.publish()
    }

    /** Put the overlay back over the open label after its text, its style or the view moved. */
    private fun refreshField() {
        editingTextItem?.let { box ->
            val r = box.textRect()
            val topLeft = viewport.contentToViewport(r.topLeft)
            val f = com.xnotes.canvas.EditingField(
                x = topLeft.x, y = topLeft.y, width = r.w, height = r.h,
                fontPx = box.pointSize * com.xnotes.platform.AndroidText.POINTS_TO_PX,
                zoom = viewport.zoom, face = box.face, rgba = box.rgba,
                text = box.text, fill = box.box.fill,
            )
            editingField = f
            textBar = com.xnotes.canvas.TextBar(f.screenBounds(), box.face, box.pointSize, box.rgba, editing = true)
            return
        }
        val shape = editingLabel
        val l = shape?.label
        val r = shape?.labelFrame()
        if (shape == null || l == null || r == null) {
            editingField = null
            textBar = null
            return
        }
        val topLeft = viewport.contentToViewport(shape.labelToPage(r.topLeft))
        val f = com.xnotes.canvas.EditingField(
            x = topLeft.x,
            y = topLeft.y,
            width = r.w,
            height = r.h,
            fontPx = l.style.pointSize * com.xnotes.platform.AndroidText.POINTS_TO_PX,
            zoom = viewport.zoom,
            face = l.style.face,
            rgba = l.style.rgba,
            text = l.text,
            rotation = Math.toDegrees(shape.labelTurn),
            centred = true,
        )
        editingField = f
        textBar = com.xnotes.canvas.TextBar(f.screenBounds(), l.style.face, l.style.pointSize, l.style.rgba, editing = true)
    }

    override fun setSelectionCount(n: Int) {
        val shape = (selection.items.singleOrNull() as? ShapeItem) ?: return
        val range = shape.shape.nRange ?: return
        val next = n.coerceIn(range.first, range.last)
        if (next == shape.n) return
        // What is glued to it follows the points that moved.
        val follow = selection.followOf(listOf(shape), rigid = false, pin = false)
        val before = shape.snapshotGeometry()
        shape.n = next
        follow.follow(com.xnotes.core.geometry.Affine.IDENTITY)
        val changed = listOf<CanvasItem>(shape) + follow.items
        document.itemsChanged(changed)
        history.push(selection.commandFor(changed, listOf(before) + follow.startSnapshots))
        selection.refreshBox()
        markDirty()
        refresh()
        publishOverlay()
    }

    /** Styles held from the first restyle preview, so a slider drag undoes in one step. */
    private var restyleBaseline: MutableMap<CanvasItem, DrawStyle>? = null

    /**
     * Recolour and/or re-thicken the selected strokes and shapes, with the same preview/commit
     * contract the paged editor uses. The command is wrapped in [OnCanvas] so undo and redo re-file
     * the index and re-mesh through exactly the path the edit did.
     */
    override fun restyleSelection(color: Rgba?, width: Double?, preview: Boolean) {
        if (selection.isEmpty) return
        val baseline = restyleBaseline ?: HashMap<CanvasItem, DrawStyle>().also { map ->
            for (item in selection.items) DrawStyle.of(item)?.let { map[item] = it }
        }
        restyleBaseline = if (preview) baseline else null
        if (color != null || width != null) {
            for (item in selection.items) {
                val current = DrawStyle.of(item) ?: continue
                DrawStyle(color ?: current.color, width ?: current.width).applyTo(item)
            }
            document.itemsChanged(selection.items)
        }
        if (!preview) {
            val entries = baseline.mapNotNull { (item, before) ->
                DrawStyle.of(item)?.takeIf { it != before }?.let { RestyleItems.Entry(item, before, it) }
            }
            if (entries.isNotEmpty()) {
                history.push(OnCanvas(document, RestyleItems(entries), entries.map { it.item }))
            }
            color?.let { onColorRemembered?.invoke(it) }
        }
        markDirty()
        refresh()
        publishOverlay()
    }

    fun armInkColor(color: Rgba) {
        toolConfigTick++
        inkColor = color
        restyleLabel { it.copy(rgba = color) }
    }

    /** Share future ink between panes without restyling their selected or edited content. */
    internal fun adoptSharedInk(source: ToolPopupHost, color: Rgba) {
        toolConfigTick++
        toolbarColors = source.hostToolbarColors
        toolbarColorCount = source.hostToolbarColorCount
        activeColorIndex = source.hostActiveColorIndex.coerceIn(0, toolbarColors.lastIndex)
        inkColor = color
    }

    /** Arm swatch [index], the same way the paged toolbar picks its ink; an open label takes it too. */
    fun pickColor(index: Int) {
        if (index !in toolbarColors.indices) return
        toolConfigTick++
        activeColorIndex = index
        inkColor = toolbarColors[index]
        restyleLabel { it.copy(rgba = toolbarColors[index]) }
        onToolStyleChanged?.invoke()
    }

    /** The host turned light or dark: its other swatches, the same slot armed, so the ink becomes that slot's colour. */
    fun adoptSwatches(colors: List<Rgba>) {
        toolbarColors = colors
        colors.getOrNull(activeColorIndex)?.let { inkColor = it }
    }

    fun setToolConfig(forTool: Tool, config: ToolConfig) {
        toolConfigs[forTool] = config
        toolConfigTick++
    }

    fun armShapeConfig(config: ShapeConfig) {
        shapeConfig = config
        toolConfigTick++
    }

    fun configFor(forTool: Tool): ToolConfig {
        val base = toolConfigs.getOrPut(forTool) { ToolDefaults.configFor(forTool) }
        // A tool with a colour override always draws in its own colour; the rest follow the
        // toolbar's active ink.
        val inked = base.copy(rgba = base.colorOverride ?: inkColor)
        // Follow-thickness: a tool in the follow set draws at the armed preset; the eraser's base
        // width is its radius. Tools not in the set keep their own width.
        return if (followThickness && forTool in followThicknessTools)
            inked.copy(baseWidth = ToolConversions.snapWidth(forTool, globalThickness)) else inked
    }

    /**
     * The stored style for [tool], without the ink colour folded in. The popups edit this, and it
     * is what gets persisted, so a pen tuned here is the same pen on a note.
     */
    override fun toolConfig(tool: Tool): ToolConfig =
        toolConfigs.getOrPut(tool) { ToolDefaults.configFor(tool) }

    override fun updateToolConfig(tool: Tool, config: ToolConfig) {
        toolConfigs[tool] = config
        toolConfigTick++
        onToolStyleChanged?.invoke()
    }

    override var snapHeldToShapes: Boolean
        get() = detectShapes
        set(v) { detectShapes = v; onDetectShapesChanged?.invoke(v) }

    /** Fired when the snap-to-shapes toggle changed here, so the host can persist it. */
    var onDetectShapesChanged: ((Boolean) -> Unit)? = null

    /** The paged editor that keeps the app's preferences. */
    var preferencesHost: ToolPopupHost? = null
    override val hostPreferences: com.xnotes.settings.Preferences get() = preferencesHost?.hostPreferences ?: com.xnotes.settings.Preferences()
    override fun updatePreferences(p: com.xnotes.settings.Preferences) { preferencesHost?.updatePreferences(p) }

    override val hostShapeConfig: ShapeConfig get() = shapeConfig
    override val hostFollowThickness: Boolean get() = followThickness

    /** The app's hidden shape chips and pages, read live from the preferences the paged editor holds. */
    var hiddenShapes: () -> Set<String> = { emptySet() }

    override val hostHiddenShapes: Set<String> get() = hiddenShapes()
    /** Peel [tape] back, or cover it again: the mesh changes, the history and the file do not. */
    private fun peelTape(tape: TapeItem) {
        tape.peeled = !tape.peeled
        document.itemsChanged(listOf(tape))
        requestRender()
    }

    override fun setAllTapePeeled(peeled: Boolean) {
        val turned = document.items.filter { it is TapeItem && it.peeled != peeled }
        if (turned.isEmpty()) return
        for (t in turned) (t as TapeItem).peeled = peeled
        // Peeling is a look, not an edit: the meshes change, the history and the file do not.
        document.itemsChanged(turned)
        requestRender()
    }

    override fun updateShapeConfig(config: ShapeConfig) {
        toolConfigTick++
        val marked = interaction.connecting
        shapeConfig = config
        onToolStyleChanged?.invoke()
        if (marked != interaction.connecting) publishOverlay()
    }


    /** [pencilcaseSnapshot], read so the pencilcase redraws its selected item when the armed setup changes. */
    val pencilcaseArmed: com.xnotes.core.tools.PencilcaseItem?
        get() { toolConfigTick; return pencilcaseSnapshot() }

    /** The armed tool as a pencilcase item, or null when it is not one the pencilcase holds. */
    fun pencilcaseSnapshot(): com.xnotes.core.tools.PencilcaseItem? = tool.takeIf { it in com.xnotes.core.tools.PencilcaseItem.TOOLS }
        ?.let { com.xnotes.core.tools.PencilcaseItem.of(it, toolConfig(it), shapeConfig, inkColor) }

    /** Arm [item]'s tool with its saved setup and ink; the ink goes through its swatch when one matches. */
    fun armPencilcase(item: com.xnotes.core.tools.PencilcaseItem) {
        if (item.tool == Tool.TABLE || item.tool == Tool.MARKUP) return // a canvas has no tables or PDF text
        armTool(item.tool)
        if (item.tool == Tool.SHAPE) updateShapeConfig(item.shape) else updateToolConfig(item.tool, item.config)
        if (item.tool == Tool.ERASER) return
        val swatch = toolbarColors.take(toolbarColorCount).indexOf(item.color)
        if (swatch >= 0) pickColor(swatch) else armInkColor(item.color)
    }

    override val hostToolbarColors: List<Rgba> get() = toolbarColors
    override val hostActiveColorIndex: Int get() = activeColorIndex
    override val hostRecentColors: List<Rgba> get() = recentsWith(recentColors, toolbarColors)
    override val hostPaperColor: Rgba get() = view.paperColor
    override val hostZoom: Double get() = viewport.zoom
    override val hostZoomLocked: Boolean get() = zoomLocked
    override fun toggleHostZoomLock() = toggleZoomLock()

    /**
     * Recolour a swatch from the picker. The swatches belong to the host, which owns the settings
     * file, so the change is reported rather than only kept here: a colour mixed on the canvas is
     * the same colour on a note, and it is still there next launch.
     */
    override fun setSwatchColor(index: Int, color: Rgba) {
        if (index !in toolbarColors.indices) return
        toolbarColors = toolbarColors.toMutableList().also { it[index] = color }
        pickColor(index)
        onSwatchColorChanged?.invoke(index, color)
    }

    override fun rememberSwatchColor(index: Int) {
        toolbarColors.getOrNull(index)?.let { onColorRemembered?.invoke(it) }
    }

    // --- colour drop ---

    /** Where a colour drag looks for areas, fixed for the drag: the screen and a margin round it, and what lies there. */
    private var dropWindow: Rect? = null
    private var dropItems: List<CanvasItem> = emptyList()
    private var dropSelectionBounds: Rect? = null
    private var widthDropActive = false

    private fun prepareDropWindow() {
        val seen = viewport.visibleContentRect()
        val window = seen.outset(maxOf(seen.w, seen.h) * DROP_MARGIN)
        dropWindow = window
        dropItems = document.itemsIn(window).filter { document.layers.open(it) }
    }

    private val colorDropper = ColorDropper(object : DropSurface {
        override fun beginDrop() {
            widthDropActive = false
            dropSelectionBounds = null
            if (editingLabel != null) commitText()
            interaction.clearSelection()
            prepareDropWindow()
        }

        override fun beginWidthDrop() {
            widthDropActive = true
            if (editingLabel != null) commitText()
            dropSelectionBounds = selection.items.fold<CanvasItem, Rect?>(null) { acc, item ->
                val b = item.paintBounds(); acc?.union(b) ?: b
            }
            prepareDropWindow()
        }

        override fun spotAt(view: Pt): DropSpot? {
            val window = dropWindow ?: return null
            if (view.x < 0.0 || view.y < 0.0 || view.x >= this@InfiniteEditor.view.width || view.y >= this@InfiniteEditor.view.height) return null
            val zoom = viewport.zoom
            val grid = FillGrid.fitting(window, zoom, DROP_CELL_BUDGET)
            return DropSpot(
                frame = 0,
                key = window,
                at = viewport.viewportToContent(view),
                items = dropItems,
                grid = grid,
                reach = DROP_REACH_DP * devicePxPerDp / zoom,
                smallHole = (DROP_SMALL_HOLE_MM / 25.4 * appContext.resources.displayMetrics.xdpi / zoom * grid.scale).toInt(),
                selection = if (widthDropActive) dropSelectionBounds else null,
            )
        }

        override fun applyDrop(spot: DropSpot, action: DropAction, color: Rgba) = applyColorDrop(action, color)

        override fun applyWidthDrop(spot: DropSpot, action: DropAction, width: Double) = doWidthDrop(spot, action, width)

        override fun viewInWindow(): Offset {
            val at = IntArray(2).also { view.getLocationInWindow(it) }
            return Offset(at[0].toFloat(), at[1].toFloat())
        }

        override val measurer: TextMeasurer get() = textMeasurer
    })

    override val colorDrag: ColorDrag? get() = colorDropper.drag

    override fun beginColorDrag(color: Rgba, window: Offset) = colorDropper.begin(color, window)

    override fun beginWidthDrag(width: Double, window: Offset) = colorDropper.beginWidth(width, window)

    override fun moveColorDrag(window: Offset) = colorDropper.move(window)

    override fun endColorDrag(window: Offset) = colorDropper.end(window)

    override fun cancelColorDrag() = colorDropper.cancel()

    override fun canvasInWindow(): androidx.compose.ui.geometry.Rect {
        val at = IntArray(2).also { view.getLocationInWindow(it) }
        return androidx.compose.ui.geometry.Rect(at[0].toFloat(), at[1].toFloat(), (at[0] + view.width).toFloat(), (at[1] + view.height).toFloat())
    }

    override fun enterDropFrame(r: Renderer, frame: Int) {
        r.scale(viewport.zoom, viewport.zoom)
        r.translate(-viewport.scrollX, -viewport.scrollY)
    }

    override fun isDropFrameInverted(frame: Int): Boolean = document.background.invertColors

    override fun dropDiscFrame(): Int = 0

    /** Fired with a short message for the user, such as why a drop did nothing. */
    var onSay: ((String) -> Unit)? = null

    /** Carry out a colour drop as one undo step, or say why nothing happened. */
    private fun applyColorDrop(action: DropAction, color: Rgba) {
        val command: Command = when (action) {
            is DropAction.Recolour -> {
                val item = action.item.takeIf { document.containsRef(it) } ?: return
                val before = DrawStyle.of(item) ?: return
                OnCanvas(document, RestyleItems(listOf(RestyleItems.Entry(item, before, before.copy(color = color)))), listOf(item))
            }
            is DropAction.FillShape -> refillCommand(action.shape, color) ?: return
            is DropAction.Refill -> refillCommand(action.fill, color) ?: return
            is DropAction.AddFill -> {
                val gone = action.replaced.filter { document.containsRef(it) }
                val after = document.items.filter { item -> gone.none { it === item } }
                // A canvas has no typed text, but its fills keep to the bottom just as a page's do.
                val at = action.above?.let { a -> after.indexOfFirst { it === a } + 1 }?.takeIf { it > 0 }
                    ?: PageLayers.underText(after)
                val insert = InsertCanvasItem(document, action.fill, at)
                if (gone.isEmpty()) insert else CompositeCommand(listOf(EraseCanvasItems.capture(document, gone), insert))
            }
            DropAction.NotClosed -> {
                onSay?.invoke(appContext.getString(R.string.colour_drop_not_closed))
                return
            }
            DropAction.None -> return
        }
        command.redo()
        history.push(command)
        markDirty()
        refresh()
        publishOverlay()
    }

    /** Carry out a thickness drop as one undo step: restyle the line or the selection it lands on to
     *  [width]. The canvas has no markups or fills to recolour, so only lines and the selection apply. */
    private fun doWidthDrop(spot: DropSpot, action: DropAction, width: Double) {
        val onSelection = spot.selection?.outset(spot.reach)?.contains(spot.at) == true
        if (onSelection) {
            val entries = selection.items.mapNotNull { item ->
                DrawStyle.of(item)?.let { RestyleItems.Entry(item, it, it.copy(width = width)) }
            }
            if (entries.isEmpty()) return
            val command = OnCanvas(document, RestyleItems(entries), entries.map { it.item })
            command.redo()
            history.push(command)
            markDirty()
            refresh()
            publishOverlay()
            return
        }
        val command: Command = when (action) {
            is DropAction.Recolour -> {
                val item = action.item.takeIf { document.containsRef(it) } ?: return
                if (item is com.xnotes.core.model.TextItem) return
                val before = DrawStyle.of(item) ?: return
                OnCanvas(document, RestyleItems(listOf(RestyleItems.Entry(item, before, before.copy(width = width)))), listOf(item))
            }
            else -> return
        }
        command.redo()
        history.push(command)
        markDirty()
        refresh()
        publishOverlay()
    }

    /** The edit that gives [shape] the dropped [color] as its fill, or null when it is no longer on the canvas. */
    private fun refillCommand(shape: ShapeItem, color: Rgba): Command? {
        if (!document.containsRef(shape)) return null
        val refill = RefillShapes(listOf(ColorDrop.refill(shape, color)))
        return OnCanvas(document, refill, listOf(shape))
    }

    override val hostToolbarColorCount: Int get() = toolbarColorCount

    /** Recolour a swatch from a fill row's picker without arming it, reported like any recolour. */
    override fun recolorSwatch(index: Int, color: Rgba) {
        if (index !in toolbarColors.indices) return
        toolbarColors = toolbarColors.toMutableList().also { it[index] = color }
        if (index == activeColorIndex) inkColor = color
        onSwatchRecolored?.invoke(index, color)
    }

    /** Fired when a fill row recoloured a swatch without arming it, so the host keeps the same set. */
    var onSwatchRecolored: ((Int, Rgba) -> Unit)? = null

    /** Fired when a swatch was recoloured here, so the host can adopt it and persist it. */
    var onSwatchColorChanged: ((Int, Rgba) -> Unit)? = null

    /** Fired when the picker closed on a colour, so the host can keep it among its recents. */
    var onColorRemembered: ((Rgba) -> Unit)? = null

    /** The toolbar's swatches and recents, handed over by the host so both surfaces share them. */
    var toolbarColors by mutableStateOf(InkPalette.dark)
    var activeColorIndex by mutableStateOf(0)
    var recentColors by mutableStateOf<List<Rgba>>(emptyList())
    var toolbarColorCount by mutableStateOf(7)

    /** How this bar is arranged, handed over by the host, which owns the settings file. */
    var toolbarLayout by mutableStateOf(com.xnotes.core.tools.ToolbarLayout.CANVAS_DEFAULT)

    /** Fired when a tool's style changed here, so the host can persist it. */
    var onToolStyleChanged: (() -> Unit)? = null

    /** The saved background new canvases start with (null ⇒ app built-ins), fed by the host. */
    var newCanvasBackground by mutableStateOf<CanvasBackground?>(null)

    /** Fired when the styles popup saved (or cleared) that background, so the host can persist it. */
    var onSaveNewCanvasBackground: ((CanvasBackground?) -> Unit)? = null

    /** The colour circles the styles popup offers, kept in the host's settings. */
    lateinit var swatchStore: SwatchStore

    /** Save (or, passing null, forget) the background new canvases start with. */
    fun saveNewCanvasBackground(background: CanvasBackground?) {
        if (newCanvasBackground == background) return
        newCanvasBackground = background
        onSaveNewCanvasBackground?.invoke(background)
    }

    /** Latch a stylus side button that arrived as a key event, so the pen behaves as on a note. */
    fun onStylusButtonKey(keyCode: Int, down: Boolean): Boolean =
        interaction.onStylusButtonKey(keyCode, down)

    // --- drawing ---

    /** The stroke whose settled runs are already in the scene's wet buffer, by identity. */
    private var wetOwner: Stroke? = null

    /** Ribbon points of [wetOwner] already meshed into it, and the arc those points spent. */
    private var wetMeshed = 0
    private var wetArc = 0.0

    /** Whether this stroke is being painted into the front buffer rather than into the scene. */
    private var frontInk = false

    /** Points a run holds, which differs between the two paths. */
    private var runPoints = WET_RUN_POINTS

    /** Whether this stroke's route has been chosen; it needs one meshed tail to look at. */
    private var frontDecided = false

    /**
     * Committed strokes whose triangles are waiting for the front buffer to go opaque.
     *
     * More than one when strokes joined each other on the pad, which is what a hand quicker than
     * the handover produces.
     */
    private var heldItems: List<CanvasItem> = emptyList()

    /** Bumped by anything that outdates a handover in flight, so a stale capture cannot land. */
    @Volatile
    private var handoffGen = 0

    /** Reusable capture buffer for [PixelCopy], avoiding per-stroke ARGB_8888 allocations. */
    private var captureBitmap: android.graphics.Bitmap? = null
    private var captureInUse = false

    /**
     * Whether ink given back to the scene is still only in its buffers and not yet on the glass.
     *
     * Being handed over is not the same as being shown, and a wipe inside that window is a blink.
     */
    private var awaitingPublish = false

    /** Settles the current tail into a run if another stroke joins the pad. */
    private var wetTailSettle: (() -> Unit)? = null

    /** [wetTailSettle] of the stroke just committed, waiting for a joiner or for the handover. */
    private var handoverTailSettle: (() -> Unit)? = null

    private val mainHandler = android.os.Handler(appContext.mainLooper)

    /**
     * Hand the stroke under the pen to the scene, in two pieces where the pen allows it.
     *
     * Re-meshing and re-uploading the whole ribbon on every sample makes a frame cost what the
     * stroke has already laid down, so a long one falls behind the hand. Instead the run that has
     * stopped moving is uploaded once, [WET_RUN_POINTS] at a time and never again, and only the
     * few points still in play are rebuilt each frame. The two runs overlap by a point so the quad
     * bridging them belongs to the later one and no gap can open on the join.
     *
     * Translucent ink and highlighters also take the run path: the scene accumulates every run's
     * triangles into one stencil mask and composites a single cover, so the seam overlap cannot
     * compound and the whole stroke is no longer re-meshed per frame. Neon, whose halos would
     * compound where they meet, and the taper pen and straight-line tools, which have no settled
     * run to speak of, are still meshed whole.
     */
    private fun publishWetStroke(stroke: Stroke?) {
        // Pen back down under the wand: the held batch goes solid again, so a long stroke cannot
        // outlive a fade that had already started.
        if (wandEnabled && stroke != null && stroke !== wandLive) {
            wandLive = stroke
            solidifyFading()
        }
        if (stroke == null) {
            endFrontInk()
            forgetWetStroke()
            scene.setWetParts(emptyList(), Rect(0.0, 0.0, 0.0, 0.0))
            return
        }
        val ribbon = stroke.wetRibbon
        val neonGlow = stroke.config.neon && stroke.tool != Tool.HIGHLIGHTER
        if (ribbon == null || neonGlow) {
            endFrontInk()
            forgetWetStroke()
            // Neon and taper ink is meshed whole every sample, so a fast event stream
            // re-tessellates the entire stroke per event. Collapse meshes closer together than
            // a frame: the drawn mesh goes at most one frame stale, with identical pixels,
            // whatever the digitizer rate.
            val wholeStartNs = System.nanoTime()
            if (wholeMeshStroke !== stroke || wholeStartNs - lastWholeMeshNs >= WHOLE_MESH_MIN_NS) {
                val meshed = ItemMesher.mesh(stroke) ?: return
                // Every run, not just the first: a neon stroke is a halo, a lit body and a white core,
                // and keeping only one of them left the wet stroke invisible until the pen lifted.
                scene.setWetParts(invertParts(meshed.parts), meshed.bounds)
                wholeMeshStroke = stroke
                lastWholeMeshNs = wholeStartNs
                scene.noteWetMesh((System.nanoTime() - wholeStartNs) / 1_000_000.0)
            }
            return
        }
        if (wetOwner !== stroke) {
            endFrontInk()
            forgetWetStroke()
            wetOwner = stroke
            scene.setWetParts(emptyList(), Rect(0.0, 0.0, 0.0, 0.0))
            frontDecided = false
            runPoints = WET_RUN_POINTS
        }
        if (!frontDecided) decideFrontInk(stroke)
        // Wet runs are rebuilt every sample, so they take the Lod budget too: zoomed out, the
        // settled discs shrink to a few segments instead of dozens.
        val wetTol = ItemMesher.toleranceForZoom(viewport.zoom)
        val meshStartNs = System.nanoTime()
        val settled = ribbon.settledCount
        if (frontInk) {
            val strokeTool = stroke.tool
            val strokeColor = if (invertInk) stroke.renderColor.inverted() else stroke.renderColor
            val strokePass = ItemMesher.passFor(stroke)
            val dashLen = stroke.config.dashLength
            val dashGap = stroke.config.dashGap
            val baseW = stroke.config.baseWidth
            val useCapsules = strokeTool != Tool.DASHED && !stroke.squareTip
            if (settled - wetMeshed >= runPoints) {
                val from = (wetMeshed - 1).coerceAtLeast(0)
                val runSlice = if (useCapsules) {
                    ItemMesher.RibbonSlice.copyCenters(ribbon, from, settled - from)
                } else {
                    ItemMesher.RibbonSlice.copyOf(ribbon, from, settled - from)
                }
                if (useCapsules) {
                    pad.appendCapsules(runSlice, strokeColor)
                } else {
                    val runArc = wetArc
                    pad.appendRunAsync {
                        val part = ItemMesher.meshSlice(runSlice, strokeTool, strokeColor, strokePass, dashLen, dashGap, baseW, runArc, wetTol)
                        if (part != null) listOf(part) else emptyList()
                    }
                }
                for (k in from + 1 until settled) {
                    wetArc += kotlin.math.hypot(ribbon.cx(k) - ribbon.cx(k - 1), ribbon.cy(k) - ribbon.cy(k - 1))
                }
                wetMeshed = settled
            }
            val tailFrom = (wetMeshed - 1).coerceAtLeast(0)
            val tailCount = ribbon.pointCount - tailFrom
            if (tailCount > 0) {
                val tailSlice = if (useCapsules) {
                    ItemMesher.RibbonSlice.copyCenters(ribbon, tailFrom, tailCount)
                } else {
                    ItemMesher.RibbonSlice.copyOf(ribbon, tailFrom, tailCount)
                }
                if (useCapsules) {
                    wetTailSettle = { pad.appendCapsules(tailSlice, strokeColor) }
                    pad.setTailCapsules(tailSlice, strokeColor)
                } else {
                    val tailArc = wetArc
                    val work: () -> List<MeshPart> = {
                        val part = ItemMesher.meshSlice(tailSlice, strokeTool, strokeColor, strokePass, dashLen, dashGap, baseW, tailArc, wetTol)
                        if (part != null) listOf(part) else emptyList()
                    }
                    wetTailSettle = { pad.appendRunAsync(work) }
                    pad.setTailAsync(work)
                }
            } else {
                wetTailSettle = null
                pad.setTail(emptyList())
            }
        } else {
            val bounds = stroke.paintBounds()
            if (settled - wetMeshed >= runPoints) {
                val from = (wetMeshed - 1).coerceAtLeast(0)
                ItemMesher.meshRun(stroke, ribbon, from, settled - from, wetArc, wetTol)?.let {
                    val run = if (invertInk) it.inverted() else it
                    scene.appendWetRun(listOf(run), bounds)
                }
                for (k in from + 1 until settled) {
                    wetArc += kotlin.math.hypot(ribbon.cx(k) - ribbon.cx(k - 1), ribbon.cy(k) - ribbon.cy(k - 1))
                }
                wetMeshed = settled
            }
            val tailFrom = (wetMeshed - 1).coerceAtLeast(0)
            val tail = ItemMesher.meshRun(stroke, ribbon, tailFrom, ribbon.pointCount - tailFrom, wetArc, wetTol)
            val parts = if (tail == null) emptyList() else listOf(if (invertInk) tail.inverted() else tail)
            scene.setWetTail(parts, bounds)
        }
        scene.noteWetMesh((System.nanoTime() - meshStartNs) / 1_000_000.0)
    }

    /** Re-mesh the live tail and present it. */
    private fun refreshWetTail(stroke: Stroke) {
        val ribbon = stroke.wetRibbon ?: return
        if (wetOwner !== stroke) return
        val wetTol = ItemMesher.toleranceForZoom(viewport.zoom)
        val tailFrom = (wetMeshed - 1).coerceAtLeast(0)
        val tail = ItemMesher.meshRun(stroke, ribbon, tailFrom, ribbon.pointCount - tailFrom, wetArc, wetTol) ?: return
        val parts = listOf(if (invertInk) tail.inverted() else tail)
        wetTailSettle = { pad.appendRun(parts) }
        if (frontInk) pad.setTail(parts) else scene.setWetTail(parts, stroke.paintBounds())
        requestRender()
    }

    /**
     * Whether this stroke can go on the front buffer, decided from what it meshes to rather than
     * from the tool.
     *
     * The pad has no copy of what is under it, so anything that composites against the page cannot
     * live there: a stencilled translucent pass, a halo, or the pencil's stencil-consume cover.
     * Plain triangles can, and that is what a pen is.
     */
    private fun decideFrontInk(stroke: Stroke) {
        frontDecided = true
        // Turned off for this device, so there is no pad to consult and nothing to time against it.
        if (!pad.frontBuffering) return
        if (ItemMesher.passFor(stroke) != InkPass.OPAQUE) return
        if (joinFrontInk()) return
        // Nothing joined, so the pad has to be wiped for this stroke, and whatever it was showing
        // has to be on the glass first. Being handed over is not that: the scene has the triangles,
        // but the frame carrying them may still be out, and a handover a moment ago is exactly the
        // case where it is.
        if (heldItems.isNotEmpty() || awaitingPublish) return waitToStartFrontInk(stroke)
        takePad(stroke)
    }

    /**
     * Lay this stroke over the ones the pad is still holding, on the same view.
     *
     * A hand that comes back down inside the handover is quicker than the handover is, and wiping
     * the pad for it would take ink off the glass that the canvas has not drawn yet. The pad keeps
     * every pixel instead; only the tail changes hands, and it is settled into a run first because
     * this stroke's own tail replaces it. One handover at the end covers every stroke in the run.
     */
    private fun joinFrontInk(): Boolean {
        if (heldItems.isEmpty() || !roomToJoin()) return false
        if (!pad.extendStroke(viewport.scrollX, viewport.scrollY, viewport.zoom)) return false
        // The capture the last stroke started is of a box this one is about to grow past.
        handoffGen++
        handoverTailSettle?.invoke()
        handoverTailSettle = null
        pad.setTail(emptyList())
        frontInk = true
        runPoints = FRONT_RUN_POINTS
        view.setUnbufferedStylus(true)
        return true
    }

    /**
     * Whether the pad may grow any further.
     *
     * The handover ends with an opaque copy of the canvas under the whole run, and the canvas is
     * frozen behind it for a few refreshes. A sliver of it is invisible; most of the screen is not.
     */
    private fun roomToJoin(): Boolean {
        val box = pad.strokeBox() ?: return true
        val seen = view.width.toLong() * view.height
        return seen <= 0L || box.width().toLong() * box.height() * 2 <= seen
    }

    /**
     * Take the pad once the canvas has published the ink it was showing.
     *
     * The canvas has to have published the last stroke, and then the pad has to come *down*: a
     * committed frame is only queued, and a wipe of a front buffer is on the glass at the next
     * scanout whatever the canvas has queued, so wiping on the commit still drops the stroke for the
     * refresh in between. Hiding is a transaction, latched like a buffer, so both layers change in
     * one composite. The stroke goes into the scene's wet buffer until then, as every stroke does
     * before it is decided, and is taken back out when the pad takes over.
     */
    private fun waitToStartFrontInk(stroke: Stroke) {
        settleHeld()
        val gen = handoffGen
        view.publishThen {
            mainHandler.post {
                // A moved generation means another stroke has taken the pad and is answerable for it.
                if (gen == handoffGen) takePad(stroke)
            }
        }
    }

    /**
     * Take the pad, once it is down.
     *
     * Never by clearing it where it stands. A wipe of a front buffer is on the glass at the next
     * scanout whatever the canvas has queued, and a frame the canvas has *committed* is only queued:
     * it is latched a vsync later. So a wipe timed against a commit still drops whatever the pad was
     * showing for the refresh in between, which is the blink. Hiding is a transaction, latched like
     * a buffer, so both layers change in one composite; only then are the pixels this stroke's.
     */
    private fun takePad(stroke: Stroke) {
        // Already down, which is every stroke that starts after any sort of pause: take it here so
        // the caller's own publish is the first one, rather than re-entering it.
        if (!pad.showing) {
            startFrontInk()
            return
        }
        val gen = handoffGen
        pad.standDown {
            if (gen != handoffGen) return@standDown
            if (wetOwner !== stroke || !startFrontInk()) return@standDown pad.release()
            // Out of the scene's wet buffer and onto the pad, in that order.
            wetMeshed = 0
            wetArc = 0.0
            scene.setWetParts(emptyList(), Rect(0.0, 0.0, 0.0, 0.0))
            publishWetStroke(stroke)
            view.publish()
        }
    }

    /** Give the held strokes to the scene, leaving the pad alone, and outdate any capture for them. */
    private fun settleHeld(): Boolean {
        handoffGen++
        val items = heldItems
        if (items.isEmpty()) return false
        heldItems = emptyList()
        handoverTailSettle = null
        // One erased while it was held (a scribble over ink still on the pad) must not come back.
        for (item in items) if (document.holds(item)) pushItem(item)
        // Every handover tracks its own publication, whichever path settled: what the caller does
        // next is not what says when these triangles reached the glass.
        awaitingPublish = true
        view.publishThen { mainHandler.post { awaitingPublish = false } }
        return true
    }

    private fun startFrontInk(): Boolean {
        frontInk = pad.beginStroke(viewport.scrollX, viewport.scrollY, viewport.zoom, minOf(view.msaaSamples, 2))
        if (!frontInk) return false
        // A shorter run on the front buffer, because there the tail is what a present has to clear
        // and rebuild, and its extent is the size of everything that present does.
        runPoints = FRONT_RUN_POINTS
        view.setUnbufferedStylus(true)
        return true
    }

    /** Give the ink back with nothing to hand over, for a stroke that was abandoned. */
    private fun endFrontInk() {
        if (!frontInk) return
        frontInk = false
        // Strokes that joined this one are still the pad's, and the pad is about to be wiped.
        settleHeld()
        view.setUnbufferedStylus(false)
        pad.endStroke()
    }

    private fun forgetWetStroke() {
        wetOwner = null
        wetMeshed = 0
        wetArc = 0.0
        wetTailSettle = null
        wholeMeshStroke = null
    }

    /** A whole wet mesh at most this often; closer events reuse the mesh in flight. */
    private var wholeMeshStroke: Stroke? = null
    private var lastWholeMeshNs = 0L

    /**
     * Rebuild the chrome drawn over the content: the selection box and handles, or whichever
     * marquee a drag is sweeping out. It goes through the same transient buffer the wet stroke
     * uses, since inking and selecting can never happen at once.
     *
     * Transform drags rebuild this every sample; a pure move only translates the last build
     * instead (see [tryShiftMoveChrome]), and resize/rotate builds coalesce to one per frame.
     */
    private fun publishOverlay() {
        hasSelection = !selection.isEmpty
        refreshSelectionMenu()
        when (interaction.mode) {
            CanvasPointerMode.IDLE -> {
                if (overlayCoalesced) {
                    view.removeCallbacks(overlayFlush)
                    overlayCoalesced = false
                }
                moveChrome = null
                publishOverlayNow()
            }
            CanvasPointerMode.MOVE -> {
                if (!tryShiftMoveChrome()) publishOverlayNow()
            }
            CanvasPointerMode.RESIZE, CanvasPointerMode.ROTATE -> {
                if (!overlayCoalesced) {
                    overlayCoalesced = true
                    if (!view.post(overlayFlush)) {
                        overlayCoalesced = false
                        publishOverlayNow()
                    }
                }
            }
            else -> publishOverlayNow()
        }
    }

    private var overlayCoalesced = false
    private val overlayFlush = Runnable {
        overlayCoalesced = false
        publishOverlayNow()
    }

    /** The last selection-box build a move can shift instead of rebuilding: base parts, bounds
     * and the selection they were built from. The parts are a pure function of the box shape,
     * so the same items at the same zoom rebuild identically. */
    private var moveChrome: MoveChrome? = null

    private data class MoveChrome(
        val parts: List<MeshPart>,
        val bounds: Rect,
        val items: List<CanvasItem>,
        val center: Pt,
        val halfW: Double,
        val halfH: Double,
        val angle: Double,
        val zoom: Double,
    )

    /**
     * Shift the last selection-box build by the move since, when the rebuild would draw the
     * same thing translated: same items and zoom, same box shape, fully on screen (so the
     * visible-rect clipping both builds share is a no-op). Bit-near-identical to a rebuild at
     * a fraction of the cost, and synchronous, so the chrome never lags the finger a frame.
     */
    private fun tryShiftMoveChrome(): Boolean {
        if (interaction.mode != CanvasPointerMode.MOVE) return false
        val box = selection.box ?: return false
        if (pendingItem != null || interaction.marking || interaction.bandRect != null ||
            interaction.connectorChrome() != null
        ) return false
        val cached = moveChrome ?: return false
        val zoom = viewport.zoom
        if (cached.items !== selection.items || cached.zoom != zoom ||
            cached.halfW != box.halfW || cached.halfH != box.halfH || cached.angle != box.angle
        ) return false
        val visible = viewport.cullRect(64.0)
        if (!containsRect(visible, cached.bounds)) return false
        val fresh = OverlayTessellator.selectionBounds(box, zoom)
        if (!containsRect(visible, fresh)) return false
        // cached.parts stays at the gesture-start coordinates: translate it by the TOTAL move
        // from its base center, not by the per-sample delta (which would jitter near the start).
        val dx = box.center.x - cached.center.x
        val dy = box.center.y - cached.center.y
        scene.setWetParts(OverlayTessellator.translated(cached.parts, dx, dy), cached.bounds.translate(dx, dy))
        view.publish()
        return true
    }

    private fun containsRect(outer: Rect, inner: Rect): Boolean =
        outer.left <= inner.left && outer.top <= inner.top &&
            outer.right >= inner.right && outer.bottom >= inner.bottom

    /**
     * The overlay build itself. During a move of a settled selection with nothing else on the
     * buffer, the result is cached as a shift base (see [tryShiftMoveChrome]).
     */
    private fun publishOverlayNow() {
        // The canvas has one paper, so the chrome takes one colour that reads on it.
        val accent = palette?.let { com.xnotes.canvas.ChromeInk.over(document.background.paperColor ?: it.paper, it.accent, it.isDark) } ?: InkPalette.DEFAULT
        val zoom = viewport.zoom
        // Chrome tessellation follows the Lod budget: zoomed out, cap/join discs that would
        // cover fractions of a pixel collapse to a few segments instead of dozens.
        val lodTol = ItemMesher.toleranceForZoom(zoom)
        // A lasso drag owns the buffer on its own: it clears the selection when it starts and no
        // marquee can be out at the same time, so nothing else needs a place in the same publish.
        if (publishLasso(zoom, accent)) return
        lassoSettled = 0
        val parts = ArrayList<MeshPart>(3)
        var bounds: Rect? = null
        // A shape or connector being drawn sits under the chrome, in the same buffer.
        // It is content, so it inverts with the ink; the chrome around it keeps its colours.
        pendingItem?.let { item ->
            ItemMesher.mesh(item)?.let { m ->
                parts += invertParts(m.parts)
                bounds = m.bounds
            }
        }
        if (interaction.marking) {
            val marks = interaction.connectionMarks()
            val hot = interaction.connectHot
            parts += OverlayTessellator.connectionMarks(marks, hot, zoom, accent, lodTol)
            val pad = OverlayTessellator.HOT_PX / zoom
            for (p in marks + hot) bounds = (bounds ?: Rect(p.x, p.y, 0.0, 0.0)).union(Rect(p.x - pad, p.y - pad, 2 * pad, 2 * pad))
        }
        interaction.bandRect?.let {
            if (interaction.mode == CanvasPointerMode.INSERT_SPACE) {
                // The lines run across the view and stop short of its sides.
                val view = viewport.visibleContentRect()
                val m = INSERT_LINE_INSET_DP * devicePxPerDp / zoom
                val span = Rect(view.left + m, view.top + m, (view.w - 2 * m).coerceAtLeast(0.0), (view.h - 2 * m).coerceAtLeast(0.0))
                parts += OverlayTessellator.spaceLines(it, span, zoom, accent, lodTol, devicePxPerDp)
                bounds = view
            } else {
                parts += OverlayTessellator.band(it, zoom, accent, lodTol, devicePxPerDp)
                bounds = it.outset(4.0 / zoom)
            }
        }
        val margin = OverlayTessellator.FRAME_MARGIN_PX / zoom
        val connectorChrome = interaction.connectorChrome()
        connectorChrome?.let { cc ->
            parts += OverlayTessellator.connectorChrome(cc.ends, cc.segments, cc.waypoints, cc.midpoints, zoom, accent, lodTol)
            val pad = OverlayTessellator.END_PX / zoom
            for (p in cc.ends.map { it.first } + cc.segments + cc.waypoints + cc.midpoints) {
                bounds = (bounds ?: Rect(p.x, p.y, 0.0, 0.0)).union(Rect(p.x - pad, p.y - pad, 2 * pad, 2 * pad))
            }
        }
        selection.chromeBox(margin)?.let { box ->
            // A lone shape also shows the dots that edit its points, except while a drag carries it.
            val shape = (selection.items.singleOrNull() as? ShapeItem)?.takeIf { interaction.showsEditDots }
            val selStart = parts.size
            parts += OverlayTessellator.selection(
                box, zoom, accent, lodTol, devicePxPerDp,
                handles = selection.handles(margin).map { it.content },
                vertexDots = shape?.vertexDots()?.map { it.at }.orEmpty(),
                edgeDots = shape?.edgeDots(OverlayTessellator.EDGE_DOT_MIN_PX / zoom)?.map { it.at }.orEmpty(),
                knobs = shape?.knobDots().orEmpty(),
                moveGrip = selection.moveGrip(zoom, OverlayTessellator.GRIP_ARM_PX / zoom, margin),
                onAccent = palette?.onSelectionAccent(view.paperColor) ?: com.xnotes.core.model.Rgba(255, 255, 255, 255),
                visibleRect = viewport.cullRect(64.0),
            )
            val b = OverlayTessellator.selectionBounds(box, zoom)
            bounds = bounds?.union(b) ?: b
            // A settled selection being moved rebuilds this same box translated every sample;
            // keep the build as a shift base instead of re-tessellating it.
            moveChrome = if (interaction.mode == CanvasPointerMode.MOVE && pendingItem == null &&
                !interaction.marking && interaction.bandRect == null && connectorChrome == null
            ) {
                MoveChrome(parts.subList(selStart, parts.size).toList(), b, selection.items,
                    box.center, box.halfW, box.halfH, box.angle, zoom)
            } else null
        } ?: run {
            if (interaction.mode != CanvasPointerMode.MOVE) moveChrome = null
        }
        pointPickMarkerContent?.let { at ->
            parts += OverlayTessellator.pickMarker(at, zoom, accent, lodTol, devicePxPerDp)
            val pad = 22.0 * devicePxPerDp / zoom
            val markerBounds = Rect(at.x - pad, at.y - pad, pad * 2.0, pad * 2.0)
            bounds = bounds?.union(markerBounds) ?: markerBounds
        }
        if (parts.isEmpty()) {
            scene.setWet(null, InkPalette.DEFAULT, InkPass.OPAQUE, Rect(0.0, 0.0, 0.0, 0.0))
        } else {
            scene.setWetParts(parts, bounds ?: Rect(0.0, 0.0, 0.0, 0.0))
        }
        view.publish()
    }

    /** Lasso vertices already in the scene's settled runs; 0 when no lasso owns the buffer. */
    private var lassoSettled = 0

    /** The zoom those runs were tessellated at, since the marquee's width is an on-screen one. */
    private var lassoZoom = 0.0

    /** Running bounds of the lasso, and how many of its points are in them. */
    private var lassoBounds = Rect(0.0, 0.0, 0.0, 0.0)
    private var lassoBounded = 0

    /** Arc the settled runs spent, which is where the dash pattern has got to. */
    private var lassoArc = 0.0

    /**
     * Publish the lasso as runs and a moving tail, and say whether it took the buffer.
     *
     * A lasso is a polyline that only grows at its end, and the marquee gives every vertex a disc
     * of its own, so rebuilding the loop on every touch sample costs the whole loop again: a long
     * one reached tens of thousands of triangles re-tessellated and re-uploaded at the pen's full
     * rate, and the drag got heavier the longer it ran. The settled stretch is uploaded once and
     * never rewritten and only the last few points are rebuilt, so a sample costs the same at the
     * end of a lasso as at its start.
     */
    private fun publishLasso(zoom: Double, accent: Rgba): Boolean {
        val points = interaction.lassoPoints
        if (points.size < 2 || zoom <= 0.0) return false
        // The marquee's width is an on-screen one, so a zoom would restate every run already up.
        // Nothing can zoom under a lasso, but starting over is the honest way to say so. A list
        // shorter than what is already published is a lasso that restarted, and starts over too.
        if (lassoSettled == 0 || points.size < lassoSettled || zoom != lassoZoom) {
            scene.setWetParts(emptyList(), EMPTY_RECT)
            lassoZoom = zoom
            lassoSettled = 1
            lassoBounded = 0
            lassoArc = 0.0
            lassoBounds = Rect(points[0].x, points[0].y, 0.0, 0.0)
        }
        while (lassoBounded < points.size) {
            val p = points[lassoBounded++]
            lassoBounds = lassoBounds.union(Rect(p.x, p.y, 0.0, 0.0))
        }
        val bounds = lassoBounds.outset(4.0 / zoom)
        // Same Lod budget as the other chrome.
        val lodTol = ItemMesher.toleranceForZoom(zoom)
        if (points.size - lassoSettled >= LASSO_RUN_POINTS) {
            // From one point back, so the segment bridging this run to the last one is drawn. The
            // arc is measured through that same point, so it is both the phase this run starts at
            // and, once its own length is added, the phase the tail starts at.
            val from = lassoSettled - 1
            val run = OverlayTessellator.lassoRun(
                points, from, points.size - from, zoom, accent, lodTol,
                lassoArc, devicePxPerDp,
            )
            if (run.isNotEmpty()) scene.appendWetRun(run, bounds)
            for (k in from + 1 until points.size) {
                lassoArc += points[k].distanceTo(points[k - 1])
            }
            lassoSettled = points.size
        }
        scene.setWetTail(
            OverlayTessellator.lassoTail(
                points, lassoSettled - 1, zoom, accent, lodTol,
                lassoArc, devicePxPerDp,
            ),
            bounds,
        )
        view.publish()
        return true
    }

    /** A finished selection drag: record it, if it changed anything. */
    private fun commitSelection(command: com.xnotes.core.history.Command?) {
        if (command == null) return
        history.push(command)
        markDirty()
        refresh()
        maybeSwitchBackAfterSelect()
    }

    /** The shape or connector being drawn, shown live under the chrome until it is committed. */
    private var pendingItem: CanvasItem? = null

    private fun publishPendingShape(item: CanvasItem?) {
        pendingItem = item
        publishOverlay()
    }

    /** Add a finished item and record the edit, the common tail of every creating tool. False when blocked. */
    private fun commitItem(item: CanvasItem): Boolean {
        if (!item.layerless && !document.layers.open(document.layers.landing())) {
            layerBlocked()
            return false
        }
        val landing = if (item.layerless) document.layers.active else document.layers.landing()
        if (!item.layerless) item.layer = landing
        // A highlighter kept behind goes to the bottom of its layer; everything else tops its layer.
        val behind = item.isBehindHighlighter()
        val at = when {
            item.layerless -> document.items.size
            behind -> document.layers.bottomIndex(document.items, item.layer)
            else -> document.layers.insertIndex(document.items, item.layer)
        }
        committingWetStroke = true
        try {
            document.add(at, item)
        } finally {
            committingWetStroke = false
        }
        history.push(if (at < document.itemCount - 1 || behind) InsertCanvasItem(document, item, at) else AddCanvasItem(document, item))
        markDirty()
        refresh()
        return true
    }

    /** Keep a pending drop tied to the canvas that was open when the user released it. */
    fun prepareExternalDrop(viewportPoint: Pt, dir: java.io.File): com.xnotes.platform.ExternalDrop.Target {
        val doc = document
        val at = viewport.viewportToContent(viewportPoint)
        val area = viewport.visibleContentRect()
        return com.xnotes.platform.ExternalDrop.Target(dir) { content ->
            if (document !== doc || !surfaces.isAttachedToWindow) false else {
                commitText()
                val color = inkColor
                val size = textPointSize
                val face = textFace
                // Placement measures the full imported paragraph. Keep its initial StaticLayout
                // off the input thread, just like subsequent text rasterization.
                val items = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.xnotes.core.importing.DropPlacement.items(
                        content, at, area, false, color, size, face,
                        com.xnotes.platform.AndroidTextMeasurer(), textAsLabel = true,
                    )
                }
                if (document !== doc || !surfaces.isAttachedToWindow || items.isEmpty()) false else if (layerBlocked()) false else {
                    document.addAllOnLayer(items)
                    history.push(AddCanvasItems(document, items))
                    selection.select(items)
                    armTool(Tool.SELECT)
                    markDirty()
                    refresh()
                    publishOverlay()
                    true
                }
            }
        }
    }

    /**
     * Insert an encoded image, centred on [atContent] or on the middle of the view. The bytes are
     * written to a file and the item keeps only that path, so a canvas full of photographs never
     * holds their pixels: each is decoded when drawn, at the size the screen can show.
     */
    fun insertImage(bytes: ByteArray, atContent: com.xnotes.core.geometry.Pt? = null): Boolean {
        if (layerBlocked()) return false
        val dir = imageDir ?: return false
        val file = runCatching {
            java.io.File.createTempFile("img", null, dir).apply { writeBytes(bytes) }
        }.getOrNull()
        val size = file?.let { imageCodec.probeFile(it.path) }
        if (file == null || size == null || size.width <= 0 || size.height <= 0) {
            file?.delete()
            return false
        }
        // Land it at a comfortable size for the current view rather than at its pixel size, which
        // on an unbounded canvas would be arbitrary.
        val turn = com.xnotes.platform.ImageDecoder.exifTurn(file.path)
        val added = insertImageData(ImageData(file, size.width, size.height), atContent, orientation = turn)
        if (!added) file.delete()
        return added
    }

    /** Place an already materialized image file at the centre of the view (or [atContent]). */
    fun insertImageData(image: ImageData, atContent: com.xnotes.core.geometry.Pt? = null, orientation: Int = 0): Boolean {
        if (layerBlocked()) return false
        if (image.width <= 0 || image.height <= 0) return false
        val (iw, ih) = if (orientation % 180 != 0) image.height to image.width else image.width to image.height
        val visible = viewport.visibleContentRect()
        val maxW = visible.w * 0.6
        val maxH = visible.h * 0.6
        val scale = minOf(1.0, maxW / iw, maxH / ih)
        val w = iw * scale
        val h = ih * scale
        val centre = atContent ?: viewport.centerContent
        val rect = Rect(centre.x - w / 2.0, centre.y - h / 2.0, w, h)
        return commitItem(ImageItem(image, rect, orientation = orientation))
    }

    /** Replace a diagram image via an undoable history step, keeping the old file for undo. */
    fun replaceImageForEdit(item: ImageItem, newImage: ImageData, newRect: Rect): Boolean {
        if (!document.holds(item) || layerBlocked()) return false
        val cmd = com.xnotes.core.infinite.OnCanvas(
            document,
            com.xnotes.core.history.ReplaceImage(item, item.image to item.rect, newImage to newRect),
            listOf(item),
        )
        cmd.redo()
        history.push(cmd)
        markDirty()
        refresh()
        publishOverlay()
        return true
    }

    /** Place [audio] as a pill in the middle of the view, sized for this zoom, selected so it can be dragged at once. */
    fun placeAudio(audio: com.xnotes.core.model.AudioData, name: String, rid: Int? = null): com.xnotes.core.model.AudioItem {
        val box = com.xnotes.core.model.AudioItem.boxAt(viewport.centerContent, document.dpi, viewport.zoom)
        // A recording keeps its own id, so the ink written during it stays tied, unless a pill took it meanwhile.
        val taken = rid != null && document.items.any { it is com.xnotes.core.model.AudioItem && it.rid == rid }
        val item = com.xnotes.core.model.AudioItem(audio, box, name, rid?.takeUnless { taken } ?: freshRecordingId(), textMeasurer)
        document.add(item)
        history.push(AddCanvasItem(document, item))
        selection.select(listOf(item))
        markDirty()
        refresh()
        publishOverlay()
        return item
    }

    /**
     * Place a Math Studio result as a formula box in the middle of the view, selected
     * so it can be dragged at once. Returns false when there is nothing to place.
     */
    fun placeMathResult(latex: String): Boolean {
        if (latex.isBlank() || layerBlocked()) return false
        val probe = TextItem(Pt(0.0, 0.0), TextItem.DEFAULT_WIDTH, text = latex, rgba = inkColor, pointSize = textPointSize, face = textFace, measurer = textMeasurer, math = true)
        val w = probe.mathBox()?.takeIf { it.width > 0 }?.width ?: TextItem.DEFAULT_WIDTH
        val h = probe.mathBox()?.takeIf { it.height > 0 }?.height ?: TextItem.DEFAULT_WIDTH / 4
        val centre = viewport.centerContent
        val box = TextItem(Pt(centre.x - w / 2.0, centre.y - h / 2.0), w, text = latex, rgba = inkColor, pointSize = textPointSize, face = textFace, measurer = textMeasurer, math = true)
        box.layer = document.layers.landing()
        document.add(box)
        history.push(AddCanvasItem(document, box))
        selection.select(listOf(box))
        markDirty()
        refresh()
        publishOverlay()
        return true
    }

    /**
     * Place a sticky note in the middle of the view (or at [atContent]), expanded
     * and selected. Tap its × to collapse it to a small icon; tap the icon to reopen it.
     */
    fun insertStickyNote(
        atContent: com.xnotes.core.geometry.Pt? = null,
        color: com.xnotes.core.model.Rgba = com.xnotes.core.model.StickyNoteItem.DEFAULT_COLOR,
    ): com.xnotes.core.model.StickyNoteItem? {
        val centre = atContent ?: viewport.centerContent
        // Keep the paper a comfortable size for the current view.
        val w = (com.xnotes.core.model.StickyNoteItem.DEFAULT_WIDTH / viewport.zoom).coerceIn(
            com.xnotes.core.model.StickyNoteItem.MIN_WIDTH, 1200.0,
        )
        val h = (com.xnotes.core.model.StickyNoteItem.DEFAULT_HEIGHT / viewport.zoom).coerceIn(
            com.xnotes.core.model.StickyNoteItem.MIN_HEIGHT, 1200.0,
        )
        val item = com.xnotes.core.model.StickyNoteItem(
            com.xnotes.core.geometry.Rect(centre.x - w / 2.0, centre.y - h / 2.0, w, h),
            color, collapsed = false, measurer = textMeasurer,
        )
        if (!commitItem(item)) return null
        selection.select(listOf(item))
        publishOverlay()
        return item
    }

    /**
     * Place a Matrix-pane calculation result on the infinite canvas: matrices become native
     * [TableItem] tables, scalars become editable number boxes, and bundles stack all parts.
     */
    fun placeMatrixResult(value: com.xnotes.math.MatrixEvalValue, fraction: Boolean = false): Boolean {
        if (layerBlocked()) return false
        val visible = viewport.visibleContentRect()
        val layout = MatrixOutputFormat.build(
            MatrixOutputFormat.parts(value, fraction),
            textMeasurer, inkColor, textPointSize, textFace,
            maxWidth = (visible.w * 0.62).coerceAtLeast(24.0),
            maxHeight = (visible.h * 0.62).coerceAtLeast(24.0),
        ) ?: return false
        val centre = viewport.centerContent
        val left = centre.x - layout.width / 2.0
        val top = centre.y - layout.height / 2.0
        val landing = document.layers.landing()
        for (item in layout.items) {
            if (left != 0.0 || top != 0.0) item.translate(left, top)
            if (!item.layerless) item.layer = landing
            document.add(item)
        }
        history.push(AddCanvasItems(document, layout.items))
        selection.select(layout.items)
        markDirty()
        refresh()
        publishOverlay()
        return true
    }

    /**
     * Place Markdown as a native rich text item centred in the viewport. Undoable. Used for
     * transcripts; the paged note version lays the same Markdown across new pages instead.
     */
    fun placeMarkdown(markdown: String): Boolean {
        if (markdown.isBlank() || layerBlocked()) return false
        val visible = viewport.visibleContentRect()
        val w = (visible.w * 0.62).coerceAtLeast(TextItem.MIN_TEXT_WIDTH)
        val item = PythonOutputFormat.markdownItem(
            markdown, w, inkColor, textPointSize, textFace, textMeasurer,
            com.xnotes.core.text.TableStyle(headerRow = true, banded = true),
        )
        val centre = viewport.centerContent
        item.pos = Pt(centre.x - item.content.w / 2.0, centre.y - item.content.h / 2.0)
        item.layer = document.layers.landing()
        document.add(item)
        history.push(AddCanvasItem(document, item))
        selection.select(listOf(item))
        markDirty()
        refresh()
        publishOverlay()
        return true
    }

    /**
     * Place a Python Notebook result as a native canvas item: Markdown as rich text,
     * text/LaTeX formulas, a real table grid (including NumPy/Polars/builtin arrays) or a
     * resizable image. Returns false when the result has nothing placeable.
     */
    fun placePythonOutput(output: com.xnotes.python.PythonOutput): Boolean {
        if (layerBlocked()) return false
        if (output.type == "image") {
            val bytes = runCatching { java.util.Base64.getDecoder().decode(output.imageBase64) }.getOrNull()
            if (bytes == null || bytes.isEmpty()) return false
            return insertImage(bytes)
        }
        if (output.type == "latex") return placeMathResult(output.latex)
        val visible = viewport.visibleContentRect()
        if (output.type == "markdown") {
            val markdown = output.text.take(40000)
            if (markdown.isBlank()) return false
            val w = (visible.w * 0.62).coerceAtLeast(TextItem.MIN_TEXT_WIDTH)
            val item = PythonOutputFormat.markdownItem(
                markdown, w, inkColor, textPointSize, textFace, textMeasurer,
                com.xnotes.core.text.TableStyle(headerRow = true, banded = true),
            )
            val centre = viewport.centerContent
            item.pos = Pt(centre.x - item.content.w / 2.0, centre.y - item.content.h / 2.0)
            item.layer = document.layers.landing()
            document.add(item)
            history.push(AddCanvasItem(document, item))
            selection.select(listOf(item))
            markDirty()
            refresh()
            publishOverlay()
            return true
        }
        if (output.type == "table") {
            val grid = PythonOutputFormat.tableGrid(output) ?: return false
            val cols = grid.first().size
            val w = visible.w * 0.6
            val h = (grid.size * 20.0).coerceAtMost(visible.h * 0.6)
            val centre = viewport.centerContent
            val item = TableItem.create(
                Rect(centre.x - w / 2.0, centre.y - h / 2.0, w, h),
                cols, grid.size, inkColor, 1.6,
            )
            com.xnotes.core.model.TableLook.modern(1.6).applyTo(item)
            item.setCells(grid)
            item.layer = document.layers.landing()
            document.add(item)
            history.push(AddCanvasItem(document, item))
            selection.select(listOf(item))
            markDirty()
            refresh()
            publishOverlay()
            return true
        }
        if (output.type != "text") return false
        val text = output.text.take(4000)
        if (text.isEmpty()) return false
        val w = visible.w * 0.52
        val charsPerLine = (w / (textPointSize * 0.55)).toInt().coerceAtLeast(12)
        val lines = text.split('\n').sumOf { (it.length / charsPerLine) + 1 }.coerceAtLeast(1)
        val h = (lines * textPointSize * 1.45).coerceAtMost(visible.h * 0.7)
        val centre = viewport.centerContent
        val item = TextItem(
            Pt(centre.x - w / 2.0, centre.y - h / 2.0), w,
            text = text, rgba = inkColor, pointSize = textPointSize, face = textFace,
            measurer = textMeasurer, math = false,
        )
        item.layer = document.layers.landing()
        document.add(item)
        history.push(AddCanvasItem(document, item))
        selection.select(listOf(item))
        markDirty()
        refresh()
        publishOverlay()
        return true
    }

    /** Collapse or expand [item], wherever it sits, as one undo step. */
    fun toggleStickyCollapsed(item: com.xnotes.core.model.StickyNoteItem) {
        val expanding = item.collapsed
        val rectBefore = item.rect
        var rectAfter: com.xnotes.core.geometry.Rect? = null
        if (expanding) {
            // An icon parked at the viewport's far edge would otherwise open its paper
            // off-screen; shift it minimally so the whole note stays visible.
            val fitted = com.xnotes.core.model.StickyNoteItem.fitExpanded(item.rect, viewport.visibleContentRect())
            item.rect = fitted
            if (fitted != rectBefore) rectAfter = fitted
        }
        val cmd = com.xnotes.core.history.SetStickyCollapsed(
            listOf(
                com.xnotes.core.history.SetStickyCollapsed.Entry(item, item.collapsed, !item.collapsed, rectBefore, rectAfter),
            ),
        )
        cmd.redo()
        document.itemsChanged(listOf(item))
        history.push(com.xnotes.core.infinite.OnCanvas(document, cmd, listOf(item)))
        markDirty()
        refresh()
        publishOverlay()
    }

    /** Commit a host-edited sticky text, recording undo when it changed. */
    fun commitStickyText(item: com.xnotes.core.model.StickyNoteItem, text: String) {
        if (item.text == text) return
        val cmd = com.xnotes.core.history.EditStickyText(item, item.text, text)
        cmd.redo()
        document.itemsChanged(listOf(item))
        history.push(com.xnotes.core.infinite.OnCanvas(document, cmd, listOf(item)))
        markDirty()
        refresh()
        publishOverlay()
    }

    /** Recolor one sticky note's paper, recording undo. */
    fun recolorSticky(item: com.xnotes.core.model.StickyNoteItem, color: com.xnotes.core.model.Rgba) {
        if (item.color == color) return
        val cmd = com.xnotes.core.history.RecolorSticky(
            listOf(com.xnotes.core.history.RecolorSticky.Entry(item, item.color, color)),
        )
        cmd.redo()
        document.itemsChanged(listOf(item))
        history.push(com.xnotes.core.infinite.OnCanvas(document, cmd, listOf(item)))
        markDirty()
        refresh()
        publishOverlay()
    }

    fun insertMathInstance(
        atContent: Pt? = null,
        name: String = com.xnotes.core.model.MathStudioInstanceItem.DEFAULT_NAME,
        color: com.xnotes.core.model.Rgba = com.xnotes.core.model.MathStudioInstanceItem.DEFAULT_COLOR,
        studioJson: String = "",
        avoidOverlap: Boolean = false,
    ): com.xnotes.core.model.MathStudioInstanceItem? {
        val centre = atContent ?: viewport.centerContent
        val size = com.xnotes.core.model.MathStudioInstanceItem.ICON_SIZE / viewport.zoom.coerceAtLeast(0.5)
        val base = com.xnotes.core.geometry.Rect(centre.x - size / 2.0, centre.y - size / 2.0, size, size)
        val rect = if (avoidOverlap) {
            com.xnotes.ui.MathStudioInstanceLayout.avoidOverlap(
                base,
                null,
                document.items.filterIsInstance<com.xnotes.core.model.MathStudioInstanceItem>()
                    .map { it.paintBounds().outset(size * 0.12) },
                gap = size * 0.22,
            )
        } else base
        val item = com.xnotes.core.model.MathStudioInstanceItem(rect, name, color, studioJson)
        if (!commitItem(item)) return null
        selection.select(listOf(item))
        publishOverlay()
        return item
    }

    fun insertBrowserAnchor(
        atContent: Pt? = null,
        title: String = com.xnotes.core.model.BrowserAnchorItem.DEFAULT_TITLE,
        url: String = "",
        html: String = "",
        color: com.xnotes.core.model.Rgba = com.xnotes.core.model.BrowserAnchorItem.DEFAULT_COLOR,
        htmlColor: com.xnotes.core.model.Rgba? = null,
        allowNetwork: Boolean = false,
        allowStorage: Boolean = false,
    ): com.xnotes.core.model.BrowserAnchorItem? {
        val centre = atContent ?: viewport.centerContent
        val size = com.xnotes.core.model.BrowserAnchorItem.ICON_SIZE / viewport.zoom.coerceAtLeast(0.5)
        val rect = com.xnotes.core.geometry.Rect(centre.x - size / 2.0, centre.y - size / 2.0, size, size)
        val item = com.xnotes.core.model.BrowserAnchorItem(
            rect,
            title = title.trim().take(48).ifBlank { com.xnotes.core.model.BrowserAnchorItem.DEFAULT_TITLE },
            url = url.trim().take(2048),
            html = html.take(com.xnotes.core.model.BrowserAnchorItem.MAX_HTML_CHARS),
            color = color,
            htmlColor = htmlColor,
            allowNetwork = allowNetwork,
            allowStorage = allowStorage,
        )
        item.uid = java.util.UUID.randomUUID().toString()
        if (!commitItem(item)) return null
        selection.select(listOf(item))
        publishOverlay()
        return item
    }

    /** Add a Lean proof icon for [project] at [atContent] or the view centre, undoably. */
    fun insertLeanAnchor(
        project: com.xnotes.core.model.LeanProject,
        atContent: Pt? = null,
        color: com.xnotes.core.model.Rgba = com.xnotes.core.model.LeanAnchorItem.DEFAULT_COLOR,
    ): com.xnotes.core.model.LeanAnchorItem? {
        if (layerBlocked()) return null
        val centre = atContent ?: viewport.centerContent
        val size = com.xnotes.core.model.LeanAnchorItem.ICON_SIZE
        val rect = com.xnotes.core.geometry.Rect(centre.x - size / 2.0, centre.y - size / 2.0, size, size)
        val item = com.xnotes.core.model.LeanAnchorItem(
            rect = rect,
            projectId = project.id,
            title = project.name.ifBlank { com.xnotes.core.model.LeanAnchorItem.DEFAULT_TITLE },
            status = project.status,
            color = color,
        )
        item.uid = java.util.UUID.randomUUID().toString()
        if (!commitItem(item)) return null
        selection.select(listOf(item))
        publishOverlay()
        return item
    }

    fun tapLeanAnchor(item: com.xnotes.core.model.LeanAnchorItem): Boolean {
        onLeanAnchorOpen?.invoke(item)
        return onLeanAnchorOpen != null
    }

    var onLeanAnchorOpen: ((com.xnotes.core.model.LeanAnchorItem) -> Unit)? = null
    var onLeanAnchorEdit: ((com.xnotes.core.model.LeanAnchorItem) -> Unit)? = null

    fun openLeanAnchor(item: com.xnotes.core.model.LeanAnchorItem) {
        onLeanAnchorOpen?.invoke(item)
    }

    /** Delete a canvas Lean project and all of its icon items as one undoable step. */
    fun deleteLeanProjectWithAnchors(project: com.xnotes.core.model.LeanProject, index: Int, anchors: List<Pair<Int, com.xnotes.core.model.LeanAnchorItem>>): Boolean {
        if (layerBlocked()) return false
        val cmd = com.xnotes.core.history.DeleteLeanProjectOnCanvas(document, project, index, anchors)
        cmd.redo()
        var droppedSelected = false
        for ((_, item) in anchors) if (selection.items.any { it === item }) droppedSelected = true
        if (droppedSelected) selection.select(emptyList())
        history.push(cmd)
        markDirty()
        refresh()
        publishOverlay()
        return true
    }

    /** Refresh every icon for [projectId] after its project name/status changes; marks dirty. */
    fun syncLeanAnchors(projectId: String, title: String, status: String) {
        val changed = document.items.filterIsInstance<com.xnotes.core.model.LeanAnchorItem>()
            .filter { it.projectId == projectId && (it.title != title || it.status != status) }
        if (changed.isEmpty()) return
        for (item in changed) {
            item.title = title
            item.status = status
        }
        document.itemsChanged(changed)
        markDirty()
        refresh()
        publishOverlay()
    }

    /** Mark the canvas dirty after Lean project source/meta changed (no icon geometry change). */
    fun notifyLeanProjectDataChanged() {
        markDirty()
    }

    /** Rename/recolour a Lean icon as one undoable canvas edit. */
    fun renameLeanAnchor(item: com.xnotes.core.model.LeanAnchorItem, title: String, color: com.xnotes.core.model.Rgba): Boolean {
        if (!document.holds(item) || layerBlocked()) return false
        if (item.title == title && item.color == color) return true
        val before = item.snapshotGeometry()
        item.title = title
        item.color = color
        val after = item.snapshotGeometry()
        val cmd = com.xnotes.core.history.TransformItems(listOf(item), listOf(before), listOf(after))
        cmd.redo()
        document.itemsChanged(listOf(item))
        history.push(com.xnotes.core.infinite.OnCanvas(document, cmd, listOf(item)))
        markDirty()
        refresh()
        publishOverlay()
        return true
    }

    fun storeBrowserSession(item: com.xnotes.core.model.BrowserAnchorItem) {
        if (!document.containsRef(item)) return
        markDirty()
        view.publish()
    }

    fun tapBrowserAnchor(item: com.xnotes.core.model.BrowserAnchorItem): Boolean {
        onBrowserAnchorOpen?.invoke(item)
        return onBrowserAnchorOpen != null
    }

    var onBrowserAnchorOpen: ((com.xnotes.core.model.BrowserAnchorItem) -> Unit)? = null
    var onBrowserAnchorEdit: ((com.xnotes.core.model.BrowserAnchorItem) -> Unit)? = null

    fun renameMathInstance(item: com.xnotes.core.model.MathStudioInstanceItem, name: String, color: com.xnotes.core.model.Rgba) {
        if (item.name == name && item.color == color) return
        val before = item.snapshotGeometry()
        item.name = name
        item.color = color
        val after = item.snapshotGeometry()
        val cmd = com.xnotes.core.history.TransformItems(listOf(item), listOf(before), listOf(after))
        cmd.redo()
        document.itemsChanged(listOf(item))
        history.push(com.xnotes.core.infinite.OnCanvas(document, cmd, listOf(item)))
        markDirty()
        refresh()
        publishOverlay()
    }

    fun storeMathInstanceJson(item: com.xnotes.core.model.MathStudioInstanceItem, json: String) {
        if (!document.containsRef(item)) return
        if (item.studioJson == json) return
        item.studioJson = json
        markDirty()
    }

    fun tapMathInstance(item: com.xnotes.core.model.MathStudioInstanceItem): Boolean {
        onMathInstanceOpen?.invoke(item)
        return onMathInstanceOpen != null
    }

    /** Shows a message to the user, with an optional button; the paged editor that owns this canvas sets it. */
    var onMessage: ((String, Pair<String, () -> Unit>?) -> Unit)? = null

    /** Host hook to edit a sticky note's text (a dialog); true when handled. Set by the owning editor. */
    var onStickyEditText: ((com.xnotes.core.model.StickyNoteItem) -> Boolean)? = null

    /** Host hook for a sticky note's color dot: open the swatch picker at [anchorViewport]. */
    var onStickyColorDot: ((com.xnotes.core.model.StickyNoteItem, com.xnotes.core.geometry.Rect) -> Unit)? = null

    var onMathInstanceOpen: ((com.xnotes.core.model.MathStudioInstanceItem) -> Unit)? = null

    override fun audioRepaint(item: com.xnotes.core.model.AudioItem) = audioChanged(item, save = false)

    override fun holdsAudio(item: com.xnotes.core.model.AudioItem): Boolean = document.containsRef(item)

    /** True while the open canvas lives in an encrypted folder: set by the owning editor. Positions stay in RAM only then. */
    var vaultGuard: () -> Boolean = { false }

    override fun audioPositionKey(rid: Int): String? {
        if (vaultGuard()) return null
        return document.path?.let { "$it#$rid" }
    }

    override fun audioFailed() {
        onMessage?.invoke(appContext.getString(com.xnotes.R.string.err_audio_unplayable), null)
    }

    override fun audioBusy() {
        onMessage?.invoke(appContext.getString(com.xnotes.R.string.audio_off_while_recording), null)
    }

    override fun freshRecordingId(): Int = com.xnotes.core.audio.RecordingIds.next(document.items)

    override fun placeRecording(audio: com.xnotes.core.model.AudioData, name: String, rid: Int) = placeAudio(audio, name, rid)

    override fun recordingMoved(item: com.xnotes.core.model.AudioItem, audio: com.xnotes.core.model.AudioData) {
        if (!document.containsRef(item)) return
        item.audio = audio
        audioChanged(item)
    }

    override val recordingKey: String get() = document.path?.let { "canvas|$it" } ?: "canvas-session"

    /** Place recordings a crash left behind for this canvas, once it has a size to place them in the middle of. */
    fun recoverRecordings(fromSession: Boolean, tries: Int = 0) {
        view.postDelayed({
            if (view.width <= 0 || view.height <= 0) {
                if (tries < 40) recoverRecordings(fromSession, tries + 1)
                return@postDelayed
            }
            val keys = listOfNotNull(document.path?.let { "canvas|$it" }, "canvas-session".takeIf { fromSession })
            AudioRecording.recover(this, keys)
        }, 250L)
    }

    override fun recordingMessage(text: String, action: Pair<String, () -> Unit>?) {
        onMessage?.invoke(text, action)
    }

    override val recordingDir: java.io.File get() = imageDir ?: appContext.filesDir

    override val recordingTitle: String get() = title

    /**
     * A finger tap at [at] on a pill plays it (see [AudioPlayback.tap]); during playback a tap on ink
     * written during that recording plays from a little before it. False when neither is there.
     */
    fun tapAudio(at: Pt): Boolean {
        val reach = INK_TAP_DP * devicePxPerDp / viewport.zoom
        val near = document.itemsIn(Rect(at.x - reach, at.y - reach, 2 * reach, 2 * reach))
        val item = near.lastOrNull { it is com.xnotes.core.model.AudioItem && it.contains(at) } as? com.xnotes.core.model.AudioItem
        if (item != null) {
            AudioPlayback.tap(this, item, at)
            return true
        }
        val s = AudioPlayback.session?.takeIf { it.owner === this } ?: return false
        val ink = near.lastOrNull { it.sync?.rid == s.item.rid && (it.contains(at) || it.intersectsCircle(at.x, at.y, reach)) } ?: return false
        AudioPlayback.playFromMoment(ink.sync!!.ms)
        return true
    }

    /** Reopens a Math Studio animation when its play badge is tapped. */
    var onMathAnimSpec: ((MathAnimSpec) -> Unit)? = null

    /** Asks the owning paged editor to open its floating transcript pane for an audio item. */
    var onTranscribeAudio: ((com.xnotes.core.model.AudioItem) -> Unit)? = null

    fun tapMathAnim(at: Pt): Boolean {
        val item = document.itemsIn(Rect(at.x - 1, at.y - 1, 2.0, 2.0))
            .lastOrNull { it is com.xnotes.core.model.ImageItem && it.contains(at) } as? com.xnotes.core.model.ImageItem
            ?: return false
        if (!com.xnotes.platform.MathAnimPng.hasSpec(item.image.file.path)) return false
        val pxPerUnit = devicePxPerDp * viewport.zoom
        val lx = at.x - item.rect.left; val ly = at.y - item.rect.top
        if (!com.xnotes.platform.MathAnimPng.hitsBadge(item.rect.w, item.rect.h, pxPerUnit, lx, ly)) return false
        val spec = com.xnotes.platform.MathAnimPng.readSpec(item.image.file)
            ?.let { MathAnimSpec.parse(it) } ?: return false
        onMathAnimSpec?.invoke(spec)
        return onMathAnimSpec != null
    }

    /** The playing recording's items in moment order, kept until the canvas changes. */
    private var syncIndex: com.xnotes.core.audio.SyncIndex<Unit>? = null
    private var syncIndexRevision = -1

    /** Bumped by every item added, removed or reloaded, so the index above knows it is stale. */
    private var itemsRevision = 0

    private fun syncIndexFor(rid: Int): com.xnotes.core.audio.SyncIndex<Unit> {
        syncIndex?.takeIf { it.rid == rid && syncIndexRevision == itemsRevision }?.let { return it }
        return com.xnotes.core.audio.SyncIndex(rid, document.items.filter { it.sync?.rid == rid }.map { Unit to it }).also {
            syncIndex = it
            syncIndexRevision = itemsRevision
        }
    }

    override fun audioPlayhead(rid: Int?, from: Int, to: Int) {
        val prev = scene.fade
        val next = rid?.let { com.xnotes.core.audio.InkFade(it, to) }
        scene.fade = next
        if (prev == null && next == null) return
        // A fade is two uniforms' worth of work on this canvas, so a frame is drawn only when it changes what shows.
        if (prev != null && next != null && prev.rid == next.rid) {
            val crossed = syncIndexFor(next.rid).between(minOf(from, to), maxOf(from, to))
            if (crossed.isEmpty()) return
            if (to > from && AudioPlayback.follow && AudioPlayback.session?.playing == true) followInk(crossed.last().item)
        }
        view.publish()
    }

    /** Bring ink the playback just reached into the middle of the view, the zoom kept; nothing when it is on screen. */
    private fun followInk(item: CanvasItem) {
        val b = item.paintBounds()
        val v = viewport.visibleContentRect()
        if (v.contains(b.topLeft) && v.contains(Pt(b.right, b.bottom))) return
        viewport.centerOn(b.centerX, b.centerY)
        onViewChanged()
    }

    override fun selectedAudio(): com.xnotes.core.model.AudioItem? = selection.items.singleOrNull() as? com.xnotes.core.model.AudioItem

    override fun transcribeSelectedAudio() {
        selectedAudio()?.let { item ->
            onTranscribeAudio?.invoke(item) ?: onMessage?.invoke(appContext.getString(com.xnotes.R.string.transcript_failed), null)
        }
    }

    override fun transcribeAudio(item: com.xnotes.core.model.AudioItem) {
        onTranscribeAudio?.invoke(item) ?: onMessage?.invoke(appContext.getString(com.xnotes.R.string.transcript_failed), null)
    }

    override fun playSelectedAudio() {
        val item = selectedAudio() ?: return
        val s = AudioPlayback.session
        if (s != null && s.item === item) AudioPlayback.toggle() else AudioPlayback.open(this, item)
    }

    override fun renameSelectedAudio(name: String) {
        val item = selectedAudio() ?: return
        val next = name.trim()
        if (next.isEmpty() || next == item.name) return
        val command = OnCanvas(document, com.xnotes.core.history.RenameAudio(item, item.name, next), listOf(item))
        command.redo()
        history.push(command)
        markDirty()
        refresh()
    }

    override fun unlinkSelectedAudio() {
        val item = selectedAudio() ?: return
        val marks = document.items.mapNotNull { it.sync?.takeIf { m -> m.rid == item.rid }?.let { m -> it to m } }
        if (marks.isEmpty()) {
            onMessage?.invoke(appContext.getString(com.xnotes.R.string.audio_nothing_linked), null)
            return
        }
        val command = com.xnotes.core.history.UnlinkSync(marks)
        command.redo()
        history.push(command)
        itemsRevision++
        markDirty()
        refresh()
        view.publish()
        onMessage?.invoke(appContext.getString(com.xnotes.R.string.audio_unlinked), appContext.getString(com.xnotes.R.string.undo) to { undo() })
    }

    /** [item] changed how it looks (its waveform arrived, or playback moved): mesh it again and keep the change. */
    fun audioChanged(item: com.xnotes.core.model.AudioItem, save: Boolean = true) {
        if (document.items.none { it === item }) return
        document.itemsChanged(listOf(item))
        if (save) markDirty()
        view.publish()
    }

    /** Pen up on an eraser drag: the whole drag is one undoable edit, however much it cut. */
    private fun commitErase(session: EraseSession) {
        val command = session.buildCommand() ?: return
        history.push(command)
        markDirty()
        refresh()
        view.publish()
    }

    /**
     * A scribble over ink: it joins the document and leaves again with what it took, as two undo
     * steps, so one undo says "that was not an erase" and gives both back.
     */
    private fun commitScribbleErase(stroke: Stroke, taken: List<CanvasItem>) {
        if (!stroke.layerless) stroke.layer = document.layers.landing()
        document.add(stroke)
        history.push(AddCanvasItem(document, stroke))
        val erase = EraseCanvasItems.capture(document, taken + stroke)
        erase.redo()
        history.push(erase)
        markDirty()
        refresh()
        view.publish()
        runCatching { view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) }
    }

    /** Pen up: the finished stroke joins the document, and the edit joins the undo stack. */
    private fun commitStroke(stroke: Stroke) {
        // Ink starting inside an expanded sticky belongs to the sticky (note-local).
        if (!wandEnabled) {
            val start = stroke.samples.firstOrNull()
            if (start != null) {
                val target = document.items.lastOrNull {
                    it is com.xnotes.core.model.StickyNoteItem && !it.collapsed && it.rect.contains(Pt(start.x, start.y))
                } as? com.xnotes.core.model.StickyNoteItem
                if (target != null) {
                    commitStickyStroke(stroke, target)
                    return
                }
            }
        }
        // The commit message releases the wet buffers on the GL thread, so forget what was in them.
        val tailSettle = wetTailSettle
        val front = frontInk
        forgetWetStroke()
        frontInk = false
        if (!front) {
            if (wandEnabled && stroke.tool.isStroke) holdEphemeral(stroke) else commitItem(stroke)
            return
        }
        // The tail was never settled into a run, so a stroke that joins this one has to do it.
        handoverTailSettle = tailSettle
        view.setUnbufferedStylus(false)
        // The wand's ink never becomes a committed item, so there is nothing to hand it over to.
        if (wandEnabled && stroke.tool.isStroke) {
            pad.freeze()
            holdEphemeral(stroke)
            settleHeld()
            val gen = handoffGen
            view.publishThen { if (gen == handoffGen) pad.release() }
            return
        }
        // A capture in flight was started for a run this stroke has since grown.
        val gen = ++handoffGen
        // Its triangles are held until the pad is opaque, so the canvas cannot draw the stroke
        // while the pad is also showing it. Everything else about the commit happens now.
        heldItems = heldItems + stroke
        commitItem(stroke)
        pad.flushTailAsync {
            if (gen != handoffGen) return@flushTailAsync
            pad.freeze()
            mainHandler.postDelayed({ if (gen == handoffGen) captureBehindStroke() }, CAPTURE_DELAY_MS)
        }
    }

    /** Commit a finished stroke into an expanded sticky's note-local ink. */
    private fun commitStickyStroke(stroke: Stroke, target: com.xnotes.core.model.StickyNoteItem) =
        commitStickyStrokes(listOf(stroke), target)

    /** Commit finished stroke(s) into an expanded sticky's note-local ink as one undo step. */
    private fun commitStickyStrokes(strokes: List<Stroke>, target: com.xnotes.core.model.StickyNoteItem) {
        if (strokes.isEmpty()) return
        forgetWetStroke()
        val front = frontInk
        frontInk = false
        // Content samples become note-local, clamped to the paper so no run can live
        // on the canvas outside the note.
        val committed = ShapeInk.noteLocal(strokes, target)
        val before = target.ink.map { Stroke(it) }
        target.ink.addAll(committed)
        val after = target.ink.map { Stroke(it) }
        val cmd = com.xnotes.core.history.EditStickyInk(target, before, after)
        if (!front) {
            history.push(com.xnotes.core.infinite.OnCanvas(document, cmd, listOf(target)))
            // Like commitItem: add and clear the wet buffer in one message, so no frame
            // shows both the wet tail and the committed mesh.
            committingWetStroke = true
            try {
                document.itemsChanged(listOf(target))
            } finally {
                committingWetStroke = false
            }
            markDirty()
            refresh()
            return
        }
        // The tail was never settled into a run, so a stroke that joins this one has to do it.
        handoverTailSettle = wetTailSettle
        view.setUnbufferedStylus(false)
        val gen = ++handoffGen
        // Hold the sticky, not the stroke: the pad keeps showing the ink while the scene
        // re-meshes the paper with it, then takes the pad down once that frame is out.
        heldItems = heldItems + target
        history.push(com.xnotes.core.infinite.OnCanvas(document, cmd, listOf(target)))
        document.itemsChanged(listOf(target))
        markDirty()
        pad.flushTailAsync {
            if (gen != handoffGen) return@flushTailAsync
            pad.freeze()
            mainHandler.postDelayed({ if (gen == handoffGen) captureBehindStroke() }, CAPTURE_DELAY_MS)
        }
    }

    /**
     * Take the canvas as it stands, put it behind the ink on the pad, and only then hand over.
     *
     * This is the step that makes the handover free rather than timed. Until it runs the pad is
     * transparent and the screen is the two layers together, so hiding the pad has to be raced
     * against the canvas drawing the committed stroke, and one refresh either way is a blink or a
     * doubled antialiased edge. Once the capture is behind the ink the pad holds that composite
     * opaquely, the canvas underneath can change unseen, and the hide lands wherever it likes.
     *
     * Every failure path ends the same way, because a handover that is merely timed is far better
     * than a stroke that never reaches the canvas.
     */
    private fun acquireCaptureBitmap(w: Int, h: Int): android.graphics.Bitmap? {
        val existing = captureBitmap
        if (!captureInUse && existing != null && !existing.isRecycled) {
            if (existing.width == w && existing.height == h) return existing
            val needBytes = w.toLong() * h * 4L
            if (needBytes <= existing.allocationByteCount) {
                try {
                    existing.reconfigure(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                    return existing
                } catch (_: IllegalArgumentException) {
                    // Fall through to allocate a fresh bitmap.
                }
            }
        }
        return try {
            android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also {
                if (!captureInUse) captureBitmap = it
            }
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    private fun captureBehindStroke() {
        val box = pad.strokeBox()
        if (box == null || box.width() <= 0 || box.height() <= 0) return handOffStroke()
        val capture = acquireCaptureBitmap(box.width(), box.height()) ?: return handOffStroke()
        val pooled = capture === captureBitmap
        if (pooled) captureInUse = true
        val gen = handoffGen
        // However the capture goes, the stroke reaches the canvas: late is a blink, never is a
        // lost stroke. One Runnable, held, because a fresh method reference cannot be cancelled.
        val timeout = Runnable {
            if (pooled) captureInUse = false
            if (gen == handoffGen) handOffStroke()
        }
        mainHandler.postDelayed(timeout, CAPTURE_TIMEOUT_MS)
        android.view.PixelCopy.request(view, box, capture, { result ->
            mainHandler.removeCallbacks(timeout)
            if (gen != handoffGen || result != android.view.PixelCopy.SUCCESS) {
                if (pooled) captureInUse = false
                if (gen == handoffGen) handOffStroke()
                return@request
            }
            pad.coverWith(capture, box) {
                if (pooled) captureInUse = false
                if (gen == handoffGen) handOffStroke()
            }
        }, mainHandler)
    }

    /** Let the held strokes reach the canvas, and take the pad down once that frame is out. */
    private fun handOffStroke() {
        if (!settleHeld()) return
        // The wait is a frame long, which is long enough for a new stroke to have taken the pad.
        // Its ink would then be the only copy on screen, and this would wipe it.
        val gen = handoffGen
        view.publishThen { if (gen == handoffGen) pad.release() }
    }

    // --- disappearing ink (magic wand) ---

    /** A held stroke and the triangles it was meshed into once, recoloured as the batch fades. */
    private class FadingStroke(val stroke: Stroke, val meshed: MeshedItem)

    private val fadingStrokes = mutableListOf<FadingStroke>()
    private var fadeAlpha = 1.0
    private var fading = false
    private var fadeStartMs = 0L
    private var fadeTimer: Runnable? = null

    /** The stroke the wand last saw under the pen, so the next one can re-solidify the batch. */
    private var wandLive: Stroke? = null
    private val fadeHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private val choreographer by lazy { android.view.Choreographer.getInstance() }
    private val fadeFrame = android.view.Choreographer.FrameCallback { t -> stepFade(t) }

    /**
     * Pen up under the wand: hold the stroke rather than file it.
     *
     * It is handed to the renderer like any committed item, but never to the document — so it
     * draws, culls and blends exactly as ink does while touching no model, no history, no autosave
     * and nothing on disk. It is meshed once here and only recoloured as it melts, so a fading
     * batch costs an upload a frame instead of a tessellation.
     */
    private fun holdEphemeral(stroke: Stroke) {
        val meshed = ItemMesher.mesh(stroke)
        if (meshed == null || meshed.isEmpty) {
            scene.setWetParts(emptyList(), Rect(0.0, 0.0, 0.0, 0.0))
            view.publish()
            return
        }
        fadingStrokes.add(FadingStroke(stroke, meshed))
        // clearsWet releases the buffer under the pen in the same message this stroke arrives in,
        // so no frame can fall between the two and blink.
        scene.upsert(stroke, invertParts(meshed.parts), meshed.bounds, clearsWet = true)
        solidifyFading()
        view.publish()
    }

    /** Put the batch back to full strength and restart the hold, so it melts only once drawing
     *  has paused. A no-op when nothing is being held. */
    private fun solidifyFading() {
        if (fadingStrokes.isEmpty()) return
        fading = false
        if (fadeAlpha != 1.0) {
            fadeAlpha = 1.0
            republishFading()
        }
        scheduleFade()
    }

    /** Drop the held batch and stop any pending or running fade. */
    private fun clearFading() {
        cancelFadeTimer()
        fading = false
        fadeAlpha = 1.0
        wandLive = null
        if (fadingStrokes.isEmpty()) return
        for (f in fadingStrokes) scene.remove(f.stroke)
        fadingStrokes.clear()
        view.publish()
    }

    private fun scheduleFade() {
        cancelFadeTimer()
        val r = Runnable { startFade() }
        fadeTimer = r
        fadeHandler.postDelayed(r, InteractionController.WAND_HOLD_MS)
    }

    private fun cancelFadeTimer() {
        fadeTimer?.let { fadeHandler.removeCallbacks(it) }
        fadeTimer = null
    }

    private fun startFade() {
        fadeTimer = null
        if (fadingStrokes.isEmpty()) return
        fading = true
        fadeAlpha = 1.0
        fadeStartMs = System.nanoTime() / 1_000_000L
        choreographer.postFrameCallback(fadeFrame)
    }

    private fun stepFade(frameTimeNanos: Long) {
        if (!fading) return
        val now = frameTimeNanos / 1_000_000L
        val t = ((now - fadeStartMs) / InteractionController.WAND_FADE_MS).coerceIn(0.0, 1.0)
        fadeAlpha = (1.0 - t) * (1.0 - t) // ease-out, so the batch melts rather than blinking off
        if (t >= 1.0) {
            for (f in fadingStrokes) scene.remove(f.stroke)
            fadingStrokes.clear()
            fadeAlpha = 1.0
            fading = false
        } else {
            republishFading()
        }
        view.publish()
        if (fading) choreographer.postFrameCallback(fadeFrame)
    }

    /** Re-file every held stroke at the current alpha, from the triangles it already has. */
    private fun republishFading() {
        for (f in fadingStrokes) {
            scene.upsert(f.stroke, invertParts(f.meshed.parts.map { fadedPart(it, fadeAlpha) }), f.meshed.bounds)
        }
    }

    /** One meshed run at [alpha] of its own opacity; neon's halos dim with the ink they come from. */
    private fun fadedPart(part: MeshPart, alpha: Double): MeshPart {
        if (alpha >= 1.0) return part
        val g = part.glow
        return MeshPart(
            part.mesh,
            part.color.scaledAlpha(alpha),
            part.pass,
            if (g == null) {
                null
            } else {
                GlowSpec(
                    g.wideRadius, g.wideAlpha * alpha, g.tightRadius, g.tightAlpha * alpha,
                    g.bodyColor.scaledAlpha(alpha), g.coreColor.scaledAlpha(alpha), g.coreScale,
                )
            },
        )
    }

    private fun Rgba.scaledAlpha(f: Double): Rgba = withAlpha((a * f).toInt().coerceIn(0, 255))

    private fun markDirty() {
        document.dirty = true
        onContentChanged?.invoke()
    }

    /** Adopt the app's pen preferences, so the canvas and the paged note behave the same. */
    fun applyInputPrefs(
        fingerDraws: Boolean,
        penButtonTool: Tool?,
        penButton2Tool: Tool?,
        zoomLockPan: String,
        detectShapes: Boolean,
        scrollMomentum: Boolean,
    ) {
        interaction.fingerDraws = fingerDraws
        interaction.flingEnabled = scrollMomentum
        interaction.penButtonTool = penButtonTool
        interaction.penButton2Tool = penButton2Tool
        interaction.zoomLockPan = zoomLockPan
        this.detectShapes = detectShapes
    }

    override fun toggleZoomLock() {
        zoomLocked = !zoomLocked
        interaction.zoomLocked = zoomLocked
    }

    /** Adopt the configured zoom range, then pull the current zoom back into it. */
    fun applyZoomRange(minPercent: Int, maxPercent: Int) {
        viewport.minZoom = (minPercent / 100.0).coerceAtLeast(0.0001)
        viewport.maxZoom = (maxPercent / 100.0).coerceAtLeast(viewport.minZoom)
        viewport.clampZoom()
        onViewChanged()
        view.publish()
    }

    /** Keyboard shortcuts. Only the ones that mean something without pages. */
    fun handleKeyDown(e: android.view.KeyEvent): Boolean {
        // A text box or shape label owns Backspace, Delete and navigation while editing.
        // Otherwise canvas shortcuts can delete the selected item instead of its characters.
        if (editingLabel != null || editingTextItem != null) {
            if (e.keyCode != android.view.KeyEvent.KEYCODE_ESCAPE) return false
            commitText()
            return true
        }
        val ctrl = e.isCtrlPressed
        val shift = e.isShiftPressed
        when {
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_Z && shift -> redo()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_Z -> undo()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_Y -> redo()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_A -> selectAll()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_C -> copySelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_X -> cutSelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_V -> pasteClipboard()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_D -> duplicateSelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_G -> if (shift) ungroupSelection() else groupSelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_0 -> zoomToFit()
            ctrl && (e.keyCode == android.view.KeyEvent.KEYCODE_PLUS || e.keyCode == android.view.KeyEvent.KEYCODE_EQUALS) -> zoomBy(ZOOM_STEP)
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_MINUS -> zoomBy(1.0 / ZOOM_STEP)
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_RIGHT_BRACKET ->
                arrange(if (shift) com.xnotes.core.model.Arrange.FRONT else com.xnotes.core.model.Arrange.FORWARD)
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_LEFT_BRACKET ->
                arrange(if (shift) com.xnotes.core.model.Arrange.BACK else com.xnotes.core.model.Arrange.BACKWARD)
            e.keyCode == android.view.KeyEvent.KEYCODE_DEL || e.keyCode == android.view.KeyEvent.KEYCODE_FORWARD_DEL -> deleteSelection()
            e.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE -> interaction.clearSelection()
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT -> panStep(-1, 0)
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> panStep(1, 0)
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP -> panStep(0, -1)
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN -> panStep(0, 1)
            else -> return false
        }
        return true
    }

    /** Show more of the canvas toward ([dx], [dy]) by an eighth of the view, as the arrow keys do. */
    private fun panStep(dx: Int, dy: Int) {
        viewport.panByViewport(-dx * viewport.widthPx / PAN_STEPS, -dy * viewport.heightPx / PAN_STEPS)
        onViewChanged()
        view.publish()
    }

    /** Select everything unlocked on the canvas, which on an unbounded one means most of it. */
    fun selectAll() {
        if (document.isEmpty) return
        selection.select(document.items.filter { document.layers.editable(it) })
        armTool(Tool.SELECT)
        publishOverlay()
    }

    fun zoomBy(factor: Double) {
        if (zoomLocked) return
        viewport.zoomAroundCenter(viewport.zoom * factor)
        onViewChanged()
        view.publish()
    }

    fun setZoom(scale: Float) {
        if (zoomLocked) return
        viewport.zoomAroundCenter(scale.toDouble())
        onViewChanged()
        view.publish()
    }

    private var palette: Palette? = null

    /** Adopt the chrome's palette, so the paper and the selection accent match the rest of the app. */
    fun applyPalette(palette: Palette) {
        this.palette = palette
        setPaperColor(document.background.paperColor ?: palette.paper)
        view.accent = palette.accent
        // The pills are meshed in the accent, so a new one means new triangles for each.
        val look = com.xnotes.core.model.AudioLook.current
        if (look != meshedAudioLook) {
            meshedAudioLook = look
            for (item in document.items) if (item is com.xnotes.core.model.AudioItem) pushItem(item)
            view.publish()
        }
    }

    /** The look the canvas's pills were last meshed in. */
    private var meshedAudioLook: com.xnotes.core.model.AudioLook? = null

    // --- documents ---

    fun replaceDocument(next: InfiniteDocument) {
        AudioRecording.stopFor(this) // closing the canvas places its recording
        AudioPlayback.closeFor(this)
        clearFading() // whatever was melting belongs to the outgoing canvas
        // An open label belongs to the outgoing canvas too; its history goes with it.
        editingLabel?.labelHidden = false
        editingLabel = null
        labelBefore = null
        editingTextItem?.canvasEditingHidden = false
        editingTextItem = null
        boxBefore = null
        newTextBoxDraft = null
        editingField = null
        textBar = null
        document.listener = null
        document = next
        next.listener = modelListener
        selection = CanvasSelection(next)
        hasSelection = false
        history.clear()
        interaction.resetGestureState()
        view.background = next.background
        view.paperColor = next.background.paperColor ?: view.paperColor
        // Its boxes were laid out as read, before this paper was known.
        for (item in next.items) if (item is TextItem) item.reflow()
        rebuildScene()
        appliedInitialView = false
        applyInitialView()
        refresh()
        view.publish()
    }

    /** What the tabs off screen hold against their budget, for the debug HUD; installed by the host. */
    var tabsHud: () -> String? = { null }

    /** Puts back the undo and zoom lock a tab kept while this canvas was set aside. */
    fun restoreUndo(stacks: History.Stacks, locked: Boolean) {
        history.restore(stacks)
        zoomLocked = locked
        interaction.zoomLocked = locked
        refresh()
    }

    // --- view ---

    private var appliedInitialView = false

    /**
     * Put the canvas where it was left, or on its content, or at the origin. Runs once the viewport
     * has a size, since both fitting and centring need one.
     */
    private fun applyInitialView() {
        if (appliedInitialView) return
        if (viewport.widthPx <= 0 || viewport.heightPx <= 0) return
        appliedInitialView = true
        val saved = document.lastView
        when {
            saved != null -> viewport.apply(saved)
            else -> document.contentBounds()?.let { viewport.fit(it) } ?: viewport.centerOn(0.0, 0.0)
        }
        onViewChanged()
        view.publish()
    }

    /** Frame every item on the canvas. */
    fun zoomToFit() {
        if (zoomLocked) return
        val bounds = document.contentBounds()
        if (bounds == null) {
            viewport.zoom = 1.0
            viewport.centerOn(0.0, 0.0)
        } else {
            viewport.fit(bounds)
        }
        onViewChanged()
        view.publish()
    }

    /** What a floating toolbar covers of the canvas, in px per edge; centring and fitting keep clear of it. */
    fun setToolbarCover(left: Double, top: Double, right: Double, bottom: Double) {
        val v = viewport
        if (v.insetLeft == left && v.insetTop == top && v.insetRight == right && v.insetBottom == bottom) return
        // What sat in the middle of the clear area stays in the middle as the area changes.
        val center = v.centerContent
        v.insetLeft = left
        v.insetTop = top
        v.insetRight = right
        v.insetBottom = bottom
        v.centerOn(center.x, center.y)
        onViewChanged()
        view.publish()
    }

    fun jumpTo(waypoint: Waypoint) {
        viewport.apply(waypoint)
        onViewChanged()
        view.publish()
    }

    /** Save the current view under [name], replacing any waypoint that already has it. */
    fun saveWaypoint(name: String) {
        val clean = Waypoint.sanitizeName(name)
        if (clean.isEmpty()) return
        document.waypoints.removeAll { it.name.equals(clean, ignoreCase = true) }
        document.waypoints.add(viewport.toWaypoint(clean))
        waypoints = document.waypoints.toList()
        markDirty()
    }

    fun removeWaypoint(waypoint: Waypoint) {
        document.waypoints.removeAll { it.name == waypoint.name }
        waypoints = document.waypoints.toList()
        markDirty()
    }

    /** A tap on the minimap: centre the view on whatever was tapped. */
    fun minimapTap(vx: Double, vy: Double): Boolean {
        if (!minimapVisible) return false
        val panel = Minimap.panel(viewport.widthPx, viewport.heightPx, viewport.insetRight, viewport.insetBottom)
        if (!panel.contains(Pt(vx, vy))) return false
        val extent = Minimap.mappedExtent(document.contentBounds(), viewport.visibleContentRect())
        val target = Minimap.toContent(Pt(vx, vy), extent, panel)
        viewport.centerOn(target.x, target.y)
        onViewChanged()
        view.publish()
        return true
    }

    fun setBackground(background: CanvasBackground) {
        val invertChanged = document.background.invertColors != background.invertColors ||
            document.background.invertImages != background.invertImages
        document.background = background
        view.background = background
        setPaperColor(background.paperColor ?: view.paperColor)
        // Ink colours are baked into the GPU buffers at mesh time, so a flag flip needs
        // every item re-meshed; paper and ruling follow the flags live, flag-free.
        if (invertChanged) rebuildScene()
        backgroundRevision++
        markDirty()
    }

    /** Boxes following the theme take their text colour from the paper, so a new one reflows them. */
    private fun setPaperColor(color: Rgba) {
        if (color == view.paperColor) return
        view.paperColor = color
        for (item in document.items) if (item is TextItem) {
            item.reflow()
            pushItem(item)
        }
        view.publish()
    }

    /** Bumped on every background change, so toolbar swatch dots track color inversion. */
    var backgroundRevision by mutableStateOf(0)
        private set

    /**
     * A toolbar swatch dot as it paints on the canvas: lightness-inverted when the canvas is
     * color-inverted, so the dot previews the stroke. The armed colour itself stays raw.
     */
    fun swatchDisplayColor(color: Rgba): Rgba {
        backgroundRevision // subscribe: dots follow background changes
        return if (document.background.invertColors) color.inverted() else color
    }

    // --- history ---

    // History moves geometry the selection box cannot follow: an undone rotation puts the ink back
    // upright and leaves the box turned over it. The paged editor drops the selection for the same
    // reason, so both surfaces behave alike.
    fun undo() {
        commitText() // a label being typed is the first thing undo takes back
        val cmd = history.nextUndo
        history.undo()
        interaction.clearSelection()
        markDirty()
        refresh()
        view.publish()
        if (cmd != null && commandTouchesMathInstance(cmd)) onCheckStaleMathInstance?.invoke()
    }

    fun redo() {
        commitText()
        val cmd = history.nextRedo
        history.redo()
        interaction.clearSelection()
        markDirty()
        refresh()
        view.publish()
        if (cmd != null && commandTouchesMathInstance(cmd)) onCheckStaleMathInstance?.invoke()
    }

    private fun onViewChanged() {
        nativeTextResize.invalidate()
        if (editingLabel != null || editingTextItem != null) refreshField()
        // The connection marks and coordinate-pick marker are sized for the screen.
        if (interaction.marking || pointPickMarkerContent != null) publishOverlay()
        document.lastView = viewport.toWaypoint()
        val zp = Math.round(viewport.zoom * 100).toInt()
        if (zp != lastZoomPercentSent) {
            lastZoomPercentSent = zp
            zoomPercent = zp
        }
        // Strokes meshed coarser than the zoom now needs come back up at once; coarser-than-
        // needed ones wait for the settle refinement, which only ever swaps in cheaper meshes.
        // Strokes meshed coarser than the zoom now needs come back up, but never mid-gesture:
        // re-meshing a burst synchronously while the fingers are moving is a hitch of its own,
        // and the settle refinement below picks the remainder up 250 ms after the camera stops.
        val needed = Lod.levelFor(viewport.zoom)
        if (needed < lodLastNeeded && interaction.mode == CanvasPointerMode.IDLE) upgradeVisibleStrokes(needed)
        lodLastNeeded = needed
        scheduleLodRefine()
        // The menu is anchored in viewport pixels, so a pan or a zoom moves it — but only while
        // something is selected. Clearing a null menu per MOVE recomposes Compose for nothing.
        if (!selection.isEmpty || selectionMenuRect != null) refreshSelectionMenu()
        // The minimap maps everything drawn, so its extent moves with the content, not the view.
        // Content bounds are cached in the document and only change on edits: skip the publish
        // (which itself publishes a FrameState) while panning over unchanged content.
        if (itemsRevision != lastBoundsRevision) {
            lastBoundsRevision = itemsRevision
            view.contentBounds = document.contentBounds()
        }
        scheduleTextZoomRefinement()
    }

    private fun refresh() {
        title = document.title
        canUndo = history.canUndo
        canRedo = history.canRedo
        waypoints = document.waypoints.toList()
        lastBoundsRevision = itemsRevision
        view.contentBounds = document.contentBounds()
    }

    companion object {
        /** Zoom step for the keyboard, matching a comfortable notch of a pinch. */
        const val ZOOM_STEP = 1.25

        /** How far the Insert space lines stop short of the view's sides, in dp. */
        const val INSERT_LINE_INSET_DP = 24.0

        /** Settle refinements stop scanning after this many items: zoomed out, the rest are
         *  sub-pixel and refining them is pure main-thread jank. */
        const val REFINE_SCAN_CAP = 2000
        /** ... and skip entirely when the cull spans more spatial cells than this. */
        const val REFINE_MAX_CELLS = 2048

        /** An arrow key moves the view by this fraction of itself, as a divisor. */
        const val PAN_STEPS = 8.0

        /** Content pixels a duplicate lands from its original, so the copy is visibly a copy. */
        const val DUPLICATE_NUDGE = 24.0

        /** Grace window before starting PixelCopy so rapid consecutive strokes can join the pad (ms). */
        const val CAPTURE_DELAY_MS = 20L

        /** Longest a handover waits for a capture before giving the stroke back untimed. */
        const val CAPTURE_TIMEOUT_MS = 120L

        /**
         * Ribbon points that have to settle before the wet stroke gives the scene another run.
         * It sets both halves of the cost: the tail re-meshed each frame is at most this plus the
         * pen's own lookahead, and the runs a stroke leaves behind it are its length over this.
         * Uploading each point the moment it settled would be one buffer slice per sample.
         */
        const val WET_RUN_POINTS = 96

        /**
         * The same, for a stroke on the front buffer. Far shorter, because there the tail is what
         * a present has to clear and rebuild, and it sets the size of everything that present does.
         * At panel rate the nib moves about fourteen pixels between presents, so anything much
         * above this repaints ink that has not moved.
         */
        const val FRONT_RUN_POINTS = 8

        /** Lasso vertices a settled run holds; the tail is rebuilt on every sample. */
        const val LASSO_RUN_POINTS = 16

        /** Lod settle delay: zoom-out downgrades wait for the camera to stop, like text. */
        const val LOD_REFINE_DELAY_MS = 250L

        /**
         * A meshed-whole wet stroke re-meshes at most this often: faster samples
         * reuse the mesh already posted, so the tessellation cost per second stays
         * flat whatever the digitizer rate.
         */
        const val WHOLE_MESH_MIN_NS = 8_000_000L

        /** Strokes re-meshed per frame by the settle refinement, to never stall a frame. */
        const val LOD_REFINE_BATCH = 12

        /** Cap on synchronous zoom-in upgrades: the visible set already shrinks as zoom rises. */
        const val LOD_UPGRADE_BURST = 24

        /** A drag builds decimated stand-ins only past this many proxyable items. */
        const val DRAG_PROXY_MIN_ITEMS = 24

        /** Screen-space deviation a drag stand-in may introduce, in device pixels. */
        const val DRAG_PROXY_ERROR_PX = 1.0

        private val EMPTY_RECT = Rect(0.0, 0.0, 0.0, 0.0)

        /** The box that stands in for a vector image while it meshes, or where it cannot be drawn. */
        val VECTOR_PLACEHOLDER = Rgba(128, 128, 128, 36)
    }
}
