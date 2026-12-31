package com.xnotes.canvas

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.KeyEvent
import android.view.MotionEvent
import com.xnotes.core.geometry.Affine
import com.xnotes.core.text.FlowLayout
import com.xnotes.core.text.FlowPos
import com.xnotes.core.text.FlowRange
import com.xnotes.core.text.PageBox
import com.xnotes.core.geometry.Geometry
import com.xnotes.core.geometry.Obb
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.history.AddItem
import com.xnotes.core.history.AddItems
import com.xnotes.core.history.AddPage
import com.xnotes.core.history.Command
import com.xnotes.core.history.CompositeCommand
import com.xnotes.core.history.EraseItems
import com.xnotes.core.history.History
import com.xnotes.core.history.LockItems
import com.xnotes.core.history.SetStickyCollapsed
import com.xnotes.core.history.EditStickyText
import com.xnotes.core.history.EditStickyInk
import com.xnotes.core.history.RecolorSticky
import com.xnotes.core.history.EditLabel
import com.xnotes.core.history.EditTableCells
import com.xnotes.core.history.EditText
import com.xnotes.core.history.MoveItems
import com.xnotes.core.history.RefillShapes
import com.xnotes.core.history.ReorderItems
import com.xnotes.core.history.InsertItem
import com.xnotes.core.history.RestyleHighlighters
import com.xnotes.core.history.Regroup
import com.xnotes.core.infinite.sameOrder
import com.xnotes.core.model.Arrange
import com.xnotes.core.model.arrangeOrder
import com.xnotes.core.history.RemoveMarkup
import com.xnotes.core.history.ReplacePageItems
import com.xnotes.core.history.ResizeItem
import com.xnotes.core.history.RestyleBox
import com.xnotes.core.history.RestyleItems
import com.xnotes.core.history.TransferItems
import com.xnotes.core.history.TransformItems
import com.xnotes.core.model.CanvasItem
import com.xnotes.core.model.applySelectionTransform
import com.xnotes.core.model.isMixedSelection
import com.xnotes.core.model.ConnectorDraft
import com.xnotes.core.model.ConnectorEdit
import com.xnotes.core.model.ConnectorItem
import com.xnotes.core.model.Document
import com.xnotes.core.model.FunctionSpec
import com.xnotes.core.model.DrawStyle
import com.xnotes.core.model.deepCopy
import com.xnotes.core.model.deepCopyAll
import com.xnotes.core.model.GeoHandle
import com.xnotes.core.history.ReplaceImage
import com.xnotes.core.model.ImageData
import com.xnotes.core.model.EraseRule
import com.xnotes.core.model.AudioItem
import com.xnotes.core.model.BoxDefaults
import com.xnotes.core.model.BoxStyle
import com.xnotes.core.model.ImageItem
import com.xnotes.core.model.NoteLinkItem
import com.xnotes.core.model.StickyNoteItem
import com.xnotes.core.model.Page
import com.xnotes.core.model.PageLayers
import com.xnotes.core.model.RectHandle
import com.xnotes.core.model.Resizable
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.Room
import com.xnotes.core.model.TableItem
import com.xnotes.core.model.TableLook
import com.xnotes.core.model.CellStyle
import com.xnotes.core.history.RestyleTables
import com.xnotes.core.model.ShapeHandle
import com.xnotes.core.model.GeometrySnapshot
import com.xnotes.core.model.Glue
import com.xnotes.core.model.GlueFollow
import com.xnotes.core.model.Labelled
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.ShapeLabel
import com.xnotes.core.model.Stroke
import com.xnotes.core.model.layerless
import com.xnotes.core.model.TapeHandle
import com.xnotes.core.model.TapeItem
import com.xnotes.core.model.TapeMode
import com.xnotes.core.model.TapePattern
import com.xnotes.core.tape.TapeGeometry
import com.xnotes.core.model.TextHandle
import com.xnotes.core.model.TextItem
import com.xnotes.core.model.TextMarkup
import com.xnotes.core.model.TextStyle
import androidx.annotation.VisibleForTesting
import com.xnotes.core.pal.FontFace
import com.xnotes.core.pal.HAlign
import com.xnotes.core.pal.FontSpec
import com.xnotes.core.pal.BlendMode
import com.xnotes.core.pal.Pen
import com.xnotes.core.pal.Renderer
import com.xnotes.core.pal.withSave
import com.xnotes.core.pal.TextMeasurer
import com.xnotes.core.room.OmitCut
import com.xnotes.core.room.RoomCut
import com.xnotes.gl.JetpackWetPad
import com.xnotes.core.pdf.MarkupPainter
import com.xnotes.core.stroke.RecognizedShape
import com.xnotes.core.stroke.CircleLasso
import com.xnotes.core.stroke.Scribble
import com.xnotes.core.stroke.Sample
import com.xnotes.core.stroke.HighlighterShape
import com.xnotes.core.stroke.ShapeInk
import com.xnotes.core.stroke.ShapeRecognizer
import com.xnotes.core.stroke.Stabilizer
import com.xnotes.core.stroke.SteadyReadout
import com.xnotes.core.stroke.SteadyTrace
import com.xnotes.core.stroke.StrokeFingerprint
import com.xnotes.core.stroke.StrokeEngine
import com.xnotes.core.stroke.StrokeSimplify
import com.xnotes.core.tools.EraseMode
import com.xnotes.core.tools.EraserSpeed
import com.xnotes.core.tools.InkPalette
import com.xnotes.core.tools.SelectKind
import com.xnotes.core.tools.ShapeConfig
import com.xnotes.core.shapes.ShapeKind
import com.xnotes.core.tools.MarkupMode
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolConfig
import com.xnotes.core.tools.ToolConversions
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.handwrite.FlowRow
import com.xnotes.handwrite.HBlock
import com.xnotes.handwrite.HandwriteTrace
import com.xnotes.handwrite.PdfPageContent
import com.xnotes.handwrite.layoutBlocks
import com.xnotes.ui.theme.Palette
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import com.xnotes.core.model.displayPoint
import com.xnotes.core.model.sourcePoint

/** The pointer state machine modes (spec 06 §1). */
/**
 * A committed local Insert space edit, for the sync bridge to submit as an op.
 * [open] opens room at [a] (to [b]), else closes the strip [a] to [b].
 */
data class RoomEdit(val page: Int, val sideways: Boolean, val open: Boolean, val a: Double, val b: Double)

enum class PointerMode {
    IDLE, DRAW, ERASE, BAND, LASSO_DRAW, SHOT, SHAPE, MOVE, RESIZE, TRANSFORM, PAN, PINCH, FLOW_TEXT,
    TEXT_DRAG, RULER_MOVE, RULER_TRANSFORM, RULER_ROTATE, PDF_TEXT, VERTEX, POLYGON, CONNECT, JOINT, SLIDE,
    TABLE_LINE, TABLE_GRIP, TABLE_PICK, TABLE_DRAW, CROP, TAPE, ROOM,
    ROOM_BUTTON, OMIT, OMIT_BUTTON, SHOT_RESIZE, SHOT_MOVE,
}

/** Column/row counts, look and line colour for the next table drawn with the table tool. */
data class TableToolDefaults(val cols: Int, val rows: Int, val look: TableLook, val color: Rgba? = null)

/** A cell of a canvas table at a page-space point. */
data class TableCellRef(val pageIndex: Int, val table: TableItem, val row: Int, val col: Int)

/**
 * Geometry of the live text editor field: [x]/[y] place its top-left in viewport pixels, while
 * [width]/[height]/[fontPx] are **content-space** (page pixels, pre-zoom) and [zoom] maps them
 * to the screen. The overlay lays text out at content scale and draws scaled by [zoom] — the
 * same mechanism as the baked painter — so its line wrapping matches the canvas exactly.
 */
data class EditingField(
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
    val fontPx: Double,
    val zoom: Double,
    val face: FontFace,
    val rgba: Rgba,
    val text: String,
    /** The turn (deg cw): the view's page rotation, plus a label's shape; the overlay spins by this around (x, y). */
    val rotation: Double = 0.0,
    /** Every line centred, as a shape's label sets. */
    val centred: Boolean = false,
    /** Opaque backdrop for the field: sticky notes keep their paper in the cache and the
     *  field covers the old words with it while typing (text boxes lift out instead). */
    val fill: Rgba? = null,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val align: com.xnotes.core.pal.HAlign = com.xnotes.core.pal.HAlign.LEFT,
    /** Changes only when a new edit target opens; the overlay uses it to reset its IME value. */
    val session: Long = 0L,
    /** Table cells stay on one line and never grow the overlay past the cell. */
    val singleLine: Boolean = false,
) {
    /** The field's on-screen bounding box, turned corners and all. */
    fun screenBounds(): Rect {
        val a = Math.toRadians(rotation)
        val cs = kotlin.math.cos(a)
        val sn = kotlin.math.sin(a)
        val w = width * zoom
        val h = height * zoom
        return Rect.bounding(listOf(Pt(0.0, 0.0), Pt(w, 0.0), Pt(w, h), Pt(0.0, h)).map { Pt(x + it.x * cs - it.y * sn, y + it.x * sn + it.y * cs) })
    }
}

/** The floating text style bar's target: the active box's viewport rect + its style. */
data class TextBar(
    val rect: Rect,
    val face: FontFace,
    val pointSize: Double,
    val rgba: Rgba,
    /** True while the keyboard field is up (vs the box merely being selected). */
    val editing: Boolean,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val align: com.xnotes.core.pal.HAlign = com.xnotes.core.pal.HAlign.LEFT,
)

/**
 * Drives editing from pointer input (spec 06): drawing, the object eraser,
 * rubber-band and lasso selection, moving a selection, plus pan/zoom. Resize,
 * shapes, long-press and text are layered on in later commits.
 */
class InteractionController(
    private val state: CanvasState,
    val history: History,
    private val textMeasurer: TextMeasurer,
    private val requestRender: () -> Unit,
    private val onContentChanged: () -> Unit = {},
    private val onViewChanged: () -> Unit = {},
    /** A pinch just snapped the view to fit-to-width (newly): surface the lock hint. */
    private val onFitWidthSnapped: () -> Unit = {},
    /** A pinch broke past the fit-to-width magnet: dismiss the lock hint. */
    private val onFitWidthReleased: () -> Unit = {},
    /** Two fingers just moved enough to be a pinch: surface the zoom pill. */
    private val onPinchEngaged: () -> Unit = {},
    private val onSelectionChanged: (Boolean) -> Unit = {},
    private val onToolChanged: (Tool) -> Unit = {},
    private val onTextEditStart: (EditingField?) -> Unit = {},
    private val onTextEditEnd: () -> Unit = {},
    /** Selection menu: a viewport rect to show it anchored to, or null to hide. */
    private val onSelectionMenu: (Rect?) -> Unit = {},
    /** Screenshot menu: a viewport rect to anchor the "copy as image" bar to, or null to hide. */
    private val onScreenshotMenu: (Rect?) -> Unit = {},
    /** Crop bar: a viewport rect to anchor the Apply/Cancel crop bar to, or null to hide. */
    private val onCropMenu: (Rect?) -> Unit = {},
    /** Long-press on empty space: open a context menu at (viewport, content). */
    /** Long press on empty space, or on a locked item: the third argument is that item, if any. */
    private val onContextMenu: (Pt, Pt, CanvasItem?) -> Unit = { _, _, _ -> },
    /** Pulled past the document's bottom end far enough and released: append a new page. */
    private val onAddPageAtEnd: () -> Unit = {},
    /** A short haptic tick (e.g. the overscroll pull crossed the add-page threshold). */
    private val onHaptic: () -> Unit = {},
    /** Told when a creating tool was refused because the active/landing layer is hidden or locked. */
    private val onLayerBlocked: () -> Unit = {},
) {
    /** Whether the system clipboard currently holds an image (provided by the host). */
    var clipboardHasImage: () -> Boolean = { false }

    /** True, with a word on why, while the active/landing layer is hidden or locked. */
    private fun layerBlocked(): Boolean {
        val layers = state.document.layers
        if (layers.open(layers.landing())) return false
        onLayerBlocked()
        return true
    }

    /** Puts [item] on the landing layer, at the top of it (or below ink for a behind-highlighter); returns its slot. */
    private fun addNewItem(page: Page, item: CanvasItem, behind: Boolean = false): Int {
        val layers = state.document.layers
        val at = when {
            item.layerless -> page.items.size
            else -> {
                item.layer = layers.landing()
                if (behind) maxOf(PageLayers.underText(page.items), layers.bottomIndex(page.items, item.layer))
                else layers.slotFor(page.items, item)
            }
        }
        page.items.add(at, item)
        return at
    }

    /** The inline-flow caret controller; TEXT-tool gestures route here (installed by the Editor). */
    var flowText: FlowTextController? = null

    /** Host hook for tap-to-open PDF links. A finger tap landed on page [pageIndex] at [pageLocal]
     *  (page-local content px). Returns true if it hit a known link and was handled, so the tap is
     *  consumed (skipping the selection-dismiss / fling). The host parses link rects lazily off the
     *  main thread, so a tap on a not-yet-parsed page returns false and opens the link a moment later
     *  once it is ready. */
    var onLinkTap: ((pageIndex: Int, pageLocal: Pt) -> Boolean)? = null

    /** A hand pan or pinch moved the view past tap range: once a gesture, unlike [onUserMovedView]. */
    var onUserDraggedView: (() -> Unit)? = null

    /** A pan tap that nothing on the page took: no link, tape, pill, markup, note or selection. */
    var onBareTap: (() -> Unit)? = null

    private var viewDragged = false

    /** Host hook for a finger tap on a canvas item's or the flow text's own hyperlink, tried before
     *  selecting, markups and PDF links since those sit on top. True when it opened one. */
    var onItemLinkTap: ((pageIndex: Int, pageLocal: Pt) -> Boolean)? = null

    /** The view was panned or pinched by hand, as distinct from moved by the app. */
    var onUserMovedView: (() -> Unit)? = null

    /** A finger tap that may land on an audio pill, at [pageLocal] on page [pageIndex]; true when one took it. */
    var onAudioTap: ((pageIndex: Int, pageLocal: Pt) -> Boolean)? = null
    /** A tap on the play badge of a Math Studio animation frame; opens the saved animation. */
    var onMathAnimTap: ((pageIndex: Int, pageLocal: Pt) -> Boolean)? = null
    /** A tap on the 3D badge of an interactive model frame; opens the model viewer. */
    var onModel3DTap: ((pageIndex: Int, pageLocal: Pt) -> Boolean)? = null
    /** A tap on the edit badge of a Mermaid diagram frame; reopens the Mermaid editor. */
    var onMermaidTap: ((pageIndex: Int, pageLocal: Pt) -> Boolean)? = null

    /**
     * A tap that may open a markup, at viewport point [at]: a pan tap ([withLink], so a menu can offer
     * the link under it) or the markup tool's. True when a markup or its note icon took it.
     */
    var onMarkupTap: ((at: Pt, withLink: Boolean) -> Boolean)? = null

    /** A pan tap or a markup tool tap at viewport point [at], told before anything acts on it. */
    var onTap: ((at: Pt) -> Boolean)? = null

    /** A finger tap on page [page]'s top-right corner, which bookmarks it or takes its bookmarks off. */
    var onBookmarkCorner: ((page: Int) -> Unit)? = null

    /** The View menu's PDF colour filter, which decides how dark a PDF page's paper shows. */
    var pdfFilter: (() -> PdfPageFilter)? = null

    /** This frame's chrome colour, from [chromeColor]. */
    private var chrome: Rgba = Rgba(0, 0, 0)

    /** PDF text selection: a free pointer's long press on a PDF page selects there (installed by the Editor). */
    var pdfText: PdfTextController? = null

    /** The open search's matches, tinted under the selections. */
    var searchTints: SearchTints? = null

    /** Text markups the page layers don't show yet, under everything else in the overlay. */
    var markupOverlay: MarkupOverlay? = null

    /** Boxes around the PDF links on the pages shown, over the background. */
    var linkOverlay: LinkOverlay? = null

    /** The icons over noted markups, above all the page's content. */
    var noteIcons: NoteIcons? = null
    /** The far side's live runs, painted in the overlay (installed by the sync host). */
    var remoteLive: RemoteLiveStrokes? = null

    /** A stroke started on [page] by the local pointer. */
    var onStrokeStarted: ((page: Int) -> Unit)? = null
    /** A finished stroke committed to [page] by the local pointer (pen-up, crossings included). */
    var onStrokeCommitted: ((page: Int, stroke: Stroke) -> Unit)? = null
    /**
     * A recognized/drawn [ShapeItem] committed to [page] (hold-to-snap or the
     * shape tool): the sync layer pushes the file at once and drops any live
     * run the snap superseded, so the companion shows the final shape
     * instead of stale raw ink.
     */
    var onShapeCommitted: ((page: Int, shape: ShapeItem) -> Unit)? = null
    /** Strokes the local eraser took off [page]. Area-erase splits are not reported. */
    var onStrokesErased: ((page: Int, strokes: List<Stroke>) -> Unit)? = null
    /**
     * Committed stroke replacements: move/resize/rotate/restyle/delete and
     * area-erase splits, as (erase from [StrokeReplacement.erasePage] the
     * pre-change [StrokeReplacement.removed], add post-change
     * [StrokeReplacement.added] on [StrokeReplacement.addPage]). The sync
     * layer replays them as erase_strokes + add_stroke ops, so every peer
     * converges without a new wire type. Non-stroke items are not carried.
     */
    var onStrokesReplaced: ((changes: List<StrokeReplacement>) -> Unit)? = null

    /** Pre-gesture stroke snapshots for the sync replacement hook. */
    private var moveSyncBefore: List<Triple<Int, Stroke, Stroke>> = emptyList()
    private var txSyncBefore: List<Triple<Int, Stroke, Stroke>> = emptyList()
    private var restyleSyncBefore: List<Triple<Int, Stroke, Stroke>>? = null

    /**
     * Snapshot [strokes] (with pages) before a mutating gesture: each live
     * ref paired with a frozen pre-change copy. After the mutation,
     * [emitStrokeReplacements] fingerprints both and reports what changed, so
     * preview settles that changed nothing stay quiet.
     */
    private fun snapshotStrokes(strokes: List<Pair<Int, Stroke>>): List<Triple<Int, Stroke, Stroke>> =
        strokes.map { (page, s) -> Triple(page, s, Stroke(s)) }

    /** Strokes of the current selection, with pages. */
    private fun selectionStrokes(): List<Pair<Int, Stroke>> {
        val out = ArrayList<Pair<Int, Stroke>>()
        for (sel in selection) (sel.item as? Stroke)?.let { out += sel.pageIndex to it }
        return out
    }

    private fun emitStrokeReplacements(before: List<Triple<Int, Stroke, Stroke>>) {
        if (before.isEmpty() || onStrokesReplaced == null) return
        val removed = LinkedHashMap<Pair<Int, Int>, ArrayList<Stroke>>()
        val added = LinkedHashMap<Pair<Int, Int>, ArrayList<Stroke>>()
        for ((page, live, frozen) in before) {
            val newPage = state.document.pages.indexOfFirst { p -> p.items.any { it === live } }
            if (newPage < 0) {
                // Gone from the document: a delete reports the removal even
                // though the content never changed.
                removed.getOrPut(page to page) { ArrayList() } += frozen
                continue
            }
            // Untouched in place (a preview that settled back): stay quiet.
            // Fingerprint covers tool/width/color/samples; also compare full
            // config so a pure restyle (taper/highlighter/dashed)
            // still propagates as a replacement.
            if (newPage == page && StrokeFingerprint.of(live) == StrokeFingerprint.of(frozen) && live.config == frozen.config) continue
            removed.getOrPut(page to newPage) { ArrayList() } += frozen
            added.getOrPut(page to newPage) { ArrayList() } += live
        }
        val changes = (removed.keys + added.keys).distinct().mapNotNull { key ->
            val (erasePage, addPage) = key
            val r = removed[key].orEmpty()
            val a = added[key].orEmpty()
            if (r.isEmpty() && a.isEmpty()) null else StrokeReplacement(erasePage, r, addPage, a)
        }
        if (changes.isNotEmpty()) onStrokesReplaced?.invoke(changes)
    }

    /** Area-erase diff for [page]: identity-based (fragments are new objects). */
    private fun emitAreaReplacements(page: Page, before: List<CanvasItem>) {
        if (onStrokesReplaced == null) return
        val pageIndex = state.document.pages.indexOf(page)
        if (pageIndex < 0) return
        val beforeStrokes = before.filterIsInstance<Stroke>()
        val afterStrokes = page.items.filterIsInstance<Stroke>()
        val afterSet = afterStrokes.toSet()
        val beforeSet = beforeStrokes.toSet()
        val removedStrokes = beforeStrokes.filter { it !in afterSet }
        val addedStrokes = afterStrokes.filter { it !in beforeSet }
        if (removedStrokes.isEmpty() && addedStrokes.isEmpty()) return
        onStrokesReplaced?.invoke(listOf(StrokeReplacement(pageIndex, removedStrokes, pageIndex, addedStrokes)))
    }
    /** Text markups the local eraser took off [page], by id. */
    var onMarkupsErased: ((page: Int, ids: List<String>) -> Unit)? = null
    /** A pointer sample in page space, as drawn (for live streaming). */
    var onStrokeSample: ((page: Int, x: Double, y: Double, p: Double) -> Unit)? = null
    /** A committed local room edit: [RoomEdit.open] opens room at [RoomEdit.a] (to [RoomEdit.b]), else closes the strip. */
    var onRoomCommitted: ((RoomEdit) -> Unit)? = null
    /** Fired per local room-drag frame: the preview geometry, without touching the model. */
    var onRoomPreview: ((page: Int, sideways: Boolean, split: Double, resume: Double, shift: Double) -> Unit)? = null
    /** Fired when the local preview ends without a commit (abort, undersized drag). */
    var onRoomPreviewDone: (() -> Unit)? = null
    /** True while the local Insert space gesture is mid-drag. */
    val roomGestureActive: Boolean get() = insertSpace.active
    /** Show the far side's room drag on [page] without touching the model. */
    fun previewRemoteRoom(page: Int, sideways: Boolean, split: Double, resume: Double, shift: Double) {
        val pg = state.document.pages.getOrNull(page) ?: return
        insertSpace.showRemotePreview(pg, sideways, split, resume, shift)
    }
    /** Drop the far side's room preview. */
    fun clearRemoteRoom() {
        insertSpace.hideRemotePreview()
    }
    /** Apply the far side's committed room edit without touching undo; true when it changed. */
    fun applyRemoteRoomEdit(page: Int, sideways: Boolean, open: Boolean, a: Double, b: Double): Boolean =
        insertSpace.applyRemote(page, sideways, open, a, b)
    val document: Document get() = state.document

    var tool: Tool = Tool.DEFAULT
        private set

    /** The single immediately-prior Tool (not a stack); null until the first switch. Used by the
     *  tap-gesture toggles. Ruler/wand are never Tools, so they can't land here. Not persisted. */
    var previousTool: Tool? = null
        private set
    var inkColor: Rgba = InkPalette.DEFAULT

    /** Whether a finger draws (true) or pans (false). The stylus always uses the armed tool. */
    var fingerDraws: Boolean = false

    /** Panning allowed while zoom is locked: "single" (default) | "double" | "none". */
    var zoomLockPan: String = "single"

    /** False stops the view where the finger lifts, with no glide after a flick. */
    var flingEnabled: Boolean = true

    /** Whether holding a freehand ink stroke still snaps it to a recognized shape (spec: "hold to snap"). */
    var detectShapes: Boolean = false

    /** When true, the thickness-bearing tools in [followThicknessTools] draw at [globalThickness]
     *  instead of their own base width. */
    var followThickness: Boolean = false

    /** Which thickness-bearing tools follow [globalThickness] while [followThickness] is on. */
    var followThicknessTools: Set<Tool> = Tool.THICKNESS_TOOLS.toSet()

    /** The armed thickness preset in dp, applied to the following tools while [followThickness] is on. */
    var globalThickness: Double = ToolDefaults.configFor(Tool.PEN).baseWidth

    /** The stroke width the shape tools draw at: the armed preset when following (and the shape is in
     *  the follow set), else the shape's own. */
    private fun effectiveShapeWidth(): Double =
        if (followThickness && Tool.SHAPE in followThicknessTools) globalThickness.coerceIn(1.0, 20.0) else shapeConfig.strokeWidth

    /** Tool the stylus side button activates while held, or null to ignore the button. */
    var penButtonTool: Tool? = Tool.ERASER

    /** Reader mode: every pointer pans and follows links, and a long press only selects PDF text. */
    var readOnly: Boolean = false

    /** Tool a two-button pen's second side button activates while held, or null to ignore it. */
    var penButton2Tool: Tool? = Tool.PAN

    /** The side button, latched as on the infinite canvas; read only at touch-down, so a press
     *  after the pen is already down does not activate the mapped tool. */
    private val stylusButtons = StylusButtonLatch()

    private fun penButtonToolFor(button: Int): Tool? = when (button) {
        StylusButtonLatch.BUTTON_1 -> penButtonTool
        StylusButtonLatch.BUTTON_2 -> penButton2Tool
        else -> null
    }

    /** When true, the side-button tool also runs off the hover stream (no contact needed); eraser/pan only. */
    var penButtonHover: Boolean = false

    /**
     * Stylus parallax correction in dp, from Settings → Input → Calibrate. Added to every
     * stylus/eraser-tip sample (× [CanvasState.devicePxPerDp]) before the viewport→content
     * transform, so ink lands under the nib at any zoom. Finger input is never shifted.
     */
    var stylusOffsetDp: Pt = Pt.ZERO

    /** The side-button tool currently running off the hover stream, or null when no hover gesture is live. */
    private var hoverActionTool: Tool? = null

    private val toolConfigs: MutableMap<Tool, ToolConfig> =
        Tool.entries.associateWith { ToolDefaults.configFor(it) }.toMutableMap()

    private var mode = PointerMode.IDLE

    // DRAW
    private var liveStrokeField: Stroke? = null

    /**
     * The stroke under the pen. Clearing it is how every abort path in here ends, so that is where
     * the front buffer is told to give its pixels back; a stroke that reached [fileStroke] has
     * already handed them over and is not disturbed.
     */
    private var liveStroke: Stroke?
        get() = liveStrokeField
        set(value) {
            liveStrokeField = value
            if (value == null) frontInk?.abandon()
        }
    private var strokePageIndex: Int? = null

    // --- Onyx BOOX low-latency stylus (see OnyxPen) ---
    /** True while a stroke fed by the Onyx raw channel (not MotionEvent) is under the pen. */
    private var onyxStroke = false
    /** True when the current gesture started with a finger (never for stylus/Onyx/eraser pointers). */
    private var gestureIsFinger = false
    /** True while an erasure fed by the Onyx raw channel is in progress. */
    private var onyxErasing = false
    /** Down point of the Onyx-owned gesture in viewport px, for the tap-vs-drag slop. */
    private var onyxDownViewport = Pt.ZERO
    /** True while the Onyx gesture is owned by this controller (drawn or tapped). */
    val isOnyxActive: Boolean get() = onyxStroke || onyxErasing

    // --- Standard low-latency ink (Jetpack front-buffered fallback) ---
    /** Jetpack front-buffered wet trail; created lazily via [jetpackWetProvider] only if GL pad is unavailable. */
    var jetpackWet: JetpackWetPad? = null
    /** Lazy factory for [jetpackWet], invoked only when the GL pad cannot take a stroke. */
    var jetpackWetProvider: (() -> JetpackWetPad?)? = null
    /** Fired at the end of every pen-up commit (or empty lift); the host settles wet layers. */
    var onLiveStrokeSettled: (() -> Unit)? = null

    /** Event time of the live stroke's first sample; later samples store `eventTime − this` (the speed pen reads it). */
    private var strokeStartTimeMs = 0L

    /** The live stroke's stabilization, or null while its pen draws the nib as is. */
    private var steadier: Stabilizer? = null

    /** Debug HUD: what stabilization did to the last stroke. */
    val steadyReadout = SteadyReadout()

    /** Whether strokes are measured for [steadyReadout]; true only while the debug HUD is up. */
    var measureSteadying: () -> Boolean = { false }

    private val steadyTrace = SteadyTrace()
    private var tracing = false
    private var drawingPointerId = -1
    private var drawingIsStylus = false
    /** True while the live gesture's down-pointer was a stylus or stylus-eraser tip, so every
     *  later sample of the gesture takes the calibration offset. */
    private var drawingIsCalibrated = false

    /** Viewport-px correction for the live gesture ([stylusOffsetDp] × density), or zero. */
    private fun offsetPx(): Pt = Pt(stylusOffsetDp.x * state.devicePxPerDp, stylusOffsetDp.y * state.devicePxPerDp)

    /** Shift a down/hover sample when its pointer is a pen tip. */
    private fun calDown(vx: Double, vy: Double, toolType: Int): Pt =
        if (toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER) {
            val o = offsetPx()
            Pt(vx + o.x, vy + o.y)
        } else Pt(vx, vy)

    /** Shift a move/up sample of the live gesture when it began with a pen tip. */
    private fun calLive(vx: Double, vy: Double): Pt =
        if (drawingIsCalibrated) {
            val o = offsetPx()
            Pt(vx + o.x, vy + o.y)
        } else Pt(vx, vy)

    // SHAPE SNAP (hold a freehand stroke still → it becomes a real shape)
    /** Pending "pen held still" timer; non-null only while a stroke is eligible and armed. */
    private var dwellRunnable: Runnable? = null
    /** Viewport px of the last point that re-armed the dwell timer (sub-slop jitter doesn't reset it). */
    private var dwellAnchor = Pt.ZERO
    /** True for the current stroke when snapping is allowed (pref on, an ink pen, not a straight line). */
    private var dwellEligible = false
    /** A mid-stroke snap auto-selected a shape; show its menu once the pen lifts (endDraw). */
    private var snappedSelectionPendingMenu = false
    /** This stroke began by dismissing an active selection; a bare tap then leaves no dot. */
    private var strokeDismissedSelection = false

    /** Segments the current stroke left behind on pages it has already walked off, so the whole
     *  crossing lifts and re-lays as one undo step. Empty for a stroke that stayed on its page. */
    private val crossedSegments = mutableListOf<Command>()

    /** The pieces a stroke left on the pages it crossed, with their page and whether ephemeral ink holds them. */
    private val crossedPieces = mutableListOf<Triple<Stroke, Int, Boolean>>()

    // PAN + inertial fling
    private var lastPan = Pt.ZERO
    private var lastMoveMs = 0L
    private var panVel = Pt.ZERO // smoothed finger velocity, viewport px/s
    private var panDownViewport = Pt.ZERO // where the current pan began (viewport px), for tap-to-dismiss
    private var panFromPenButton = false // a side-button pan parks where the pen lifted: no glide
    private var downStoppedFling = false // this touch landed on a moving glide, so its lift isn't a dismiss tap
    private var panMayCommitText = false // pan begun off an open text box: a tap commits it, a drag scrolls
    private var downView: CanvasState.ViewSnapshot? = null // retained; cancelled gestures keep the view, never rewind to it
    /** Retained; a rejected finger no longer rewinds the pinch it joined, so the view never jumps. */
    private var pinchStartView: CanvasState.ViewSnapshot? = null
    private var touchTakenBack = false // Android took back a finger of this touch, so the rest of it is ignored
    // Framework singletons, created lazily on first use (always a gesture on the main thread) so
    // the controller's selection/edit logic stays constructible — and unit-testable — off-device.
    private val choreographer by lazy { Choreographer.getInstance() }
    private var flinging = false
    private var flingVel = Pt.ZERO // scroll-space velocity, viewport px/s
    private var lastFlingMs = 0L
    private val flingFrame = Choreographer.FrameCallback { frameTimeNanos -> stepFling(frameTimeNanos) }

    // Animate the incoming spread from the side after a paginated swipe.
    private var pageFlipAnimating = false
    private var pageFlipStartMs = 0L
    private var pageFlipStartOffset = 0.0
    private var pageFlipTargetOffset = 0.0
    private var pageFlipDestinationRow: Int? = null
    private var pageFlipDurationMs = 0.0
    private val pageFlipFrame = Choreographer.FrameCallback { frameTimeNanos -> stepPageFlip(frameTimeNanos) }

    // ELASTIC OVERSCROLL (pull past the bottom end to add a page)
    /** True once the live stretch has crossed the add-page threshold, so the haptic fires once. */
    private var overscrollArmed = false
    private var overscrollSettling = false
    private var lastOverscrollMs = 0L
    private val overscrollFrame = Choreographer.FrameCallback { frameTimeNanos -> stepOverscrollSettle(frameTimeNanos) }

    // PINCH
    private var pinchInitDist = 1.0
    private val pinchGate = PinchGate()
    private var pinchInitZoom = 1.0
    private var pinchAnchorContent = Pt.ZERO

    // RULER (transient screen-space straightedge; no model/undo state)
    val ruler = Ruler()
    private var rulerGrabOffset = Pt.ZERO            // ruler.center − grab point, for 1-finger move
    private var rulerXformStartCentroid = Pt.ZERO    // two-finger transform anchors
    private var rulerXformStartFingerAngle = 0.0
    private var rulerXformStartCenter = Pt.ZERO
    private var rulerXformStartRuler = 0.0
    private var rulerRotateSign = 1.0                // +1 if dragging the +direction handle, −1 the other
    private val rulerSnap = AxisSnap()
    // SNAP (per-sample magnet, live for the current stroke only)
    private var snapEngaged = false
    private var snapTopSide = false                  // which long edge the ink is riding
    private var snapRunStartEdge: Pt? = null         // start of the current engaged run, on the edge (viewport)
    private var snapCurrentEdge: Pt? = null          // current point on the edge (viewport)
    private var snapPenViewport: Pt? = null          // actual (unprojected) pen, for readout placement

    // MAGIC WAND (ephemeral "disappearing ink"; no model/undo/cache/save state)
    private var wandMode = false
    private val fadingStrokes = mutableListOf<FadingStroke>()
    private var fadeAlpha = 1.0                       // shared multiplier, 1 = solid, 0 = gone
    private var fading = false                        // true while the fade loop runs
    private var fadeStartMs = 0L
    private val fadeFrame = Choreographer.FrameCallback { t -> stepFade(t) }
    private var fadeTimerRunnable: Runnable? = null

    private class FadingStroke(val stroke: Stroke, val pageIndex: Int)

    // SELECTION
    private val selection = mutableListOf<Selected>()
    private val lassoPoints = mutableListOf<Pt>()
    private var lassoErasing = false
    private var bandRect: Rect? = null
    private var moveOrigin = Pt.ZERO
    private var moveOffset = Pt.ZERO

    // SCREENSHOT (drag a rectangle; on release it stays frozen and offers "copy as image")
    /** The capture rectangle in content space: live while dragging (mode == SHOT), then frozen
     *  with its menu showing until copied, dismissed, or the tool changes. */
    var screenshotRect: Rect? = null
        private set
    private var screenshotOrigin = Pt.ZERO
    /** The frozen capture as it was when an adjust started, so a cancel can put it back. */
    private var shotStart: Rect? = null
    /** The handle being dragged on the frozen capture, and where the pen grabbed it. */
    private var shotGrab: HandleId? = null
    private var shotGrabAt = Pt.ZERO

    // ERASE
    private val eraseRemovals = mutableListOf<Pair<Page, CanvasItem>>()
    /** AREA mode: each touched page's item list snapshotted on first contact this gesture, so the
     *  whole split-and-trim drag undoes/redoes as one [ReplacePageItems] step. */
    private val eraseSnapshots = linkedMapOf<Page, List<CanvasItem>>()
    /** The text markups this erase took off, one [RemoveMarkup] each in the order taken, so undo puts them back in place. */
    private val eraseMarkups = mutableListOf<RemoveMarkup>()
    /** Filled shapes whose fill alone this erase took, with the fill each had. */
    private val eraseUnfilled = mutableListOf<RefillShapes.Entry>()
    private var eraserCursor: Pt? = null // viewport pixels
    /** Tool armed just before the eraser was selected, for the "switch back after erasing" option. */
    private var toolBeforeEraser: Tool? = null
    /** Tool armed just before the select tool, for the "switch back after a selection action" option. */
    private var toolBeforeSelect: Tool? = null
    /** Tool armed just before the screenshot tool, to return to after a capture is copied. */
    private var toolBeforeScreenshot: Tool? = null
    /** Tool armed just before the text tool, to return to once an edit is committed. */
    private var toolBeforeText: Tool? = null
    /** Insert space's gesture, its live room and what it lifts out of the page's cache. */
    private val insertSpace = InsertSpaceGesture(
        state, history, { requestRender() },
        { configFor(Tool.INSERT_SPACE).colorOverride },
        { configFor(Tool.INSERT_SPACE).insertWholeStrokes },
    ) { page, rect -> repairRegion(page, rect) }
        .also { g ->
            g.onLocalPreview = { pi, sideways, split, resume, shift -> onRoomPreview?.invoke(pi, sideways, split, resume, shift) }
            g.onLocalCommit = { onRoomCommitted?.invoke(it) }
            g.onLocalPreviewDone = { onRoomPreviewDone?.invoke() }
        }
    /** Show/hide and remove buttons on the Omit tool's markers. */
    private val omissionControls = OmissionControls(state)

    /** Whether the live erase is finger-driven (vs the stylus eraser tip / side button): a finger
     *  erase yields to a two-finger pinch, a stylus erase ignores incidental finger/palm contact. */
    private var erasingWithFinger = false

    fun hasClipboardItems(): Boolean = ItemClipboard.clip != null

    // SHAPE
    var shapeConfig: ShapeConfig = ShapeConfig()
        set(value) {
            val marked = connecting
            field = value
            // Arming a connector chip shows where connectors glue; choosing a shape hides it again.
            if (marked != connecting) requestRender()
        }

    // A connector being drawn with a connector chip armed, on the page it set off from.
    private var connectorDraft: ConnectorDraft? = null
    private var connectorPage = -1

    /** The connection points lit for the chrome, with their pages: under a hovering pen, at a drawn connector's ends. */
    private var connectHot: List<Pair<Int, Pt>> = emptyList()

    /** True when the shape tool has a connector chip armed, so the points connectors glue to show. */
    val connecting: Boolean get() = tool == Tool.SHAPE && shapeConfig.connector != null

    /** True while the points connectors glue to show: a connector armed, or an end being dragged to glue again. */
    private val marking: Boolean
        get() = connecting || jointEdit?.grab.let { it == ConnectorEdit.Grab.START || it == ConnectorEdit.Grab.END }

    // Connectors kept joined to what a gesture moves, page by page, drawn live (lifted) while it runs.
    private var follows: List<Pair<Int, GlueFollow>> = emptyList()
    private var followed: Set<CanvasItem> = emptySet()
    private var followedFrom: List<Rect> = emptyList()

    // A drag of a lone connector's own handle.
    private var jointEdit: ConnectorEdit? = null
    private var jointPage = -1
    private var jointDownAt = Pt.ZERO
    private var jointMoved = false
    private var lastWaypointTap = -1
    private var lastWaypointTapAt = 0L

    // A lone connector dragged by its line lets go of what it joined; how it was, for undo.
    private var looseBefore: GeometrySnapshot? = null

    // A label being slid along its line, on its page, and the item as the slide found it.
    private var slideSel: Selected? = null
    private var slideBefore: GeometrySnapshot? = null
    private var pendingShape: ShapeItem? = null
    private var shapePageIndex: Int? = null

    // TABLE (drawn like a shape). The defaults come from the editor's table-tool settings, read live.
    var tableToolDefaults: () -> TableToolDefaults = { TableToolDefaults(3, 3, TableLook(2.0, BoxStyle.NONE, com.xnotes.core.model.TableLines())) }
    private var pendingTable: TableItem? = null
    private var tableDrawPageIndex: Int? = null
    private var tableDrawStart = Pt.ZERO
    // TAPE (laid by a drag; a tap on one peels it back or covers it again)
    private var pendingTape: TapeItem? = null
    private var tapePageIndex: Int? = null
    private var tapeStart: Pt? = null                // the press, page space
    private val tapePath = ArrayList<Pt>()           // a freehand band's path so far, page space
    private var tapeReach = 0.0                      // farthest the drag has gone from the press, page px

    // STICKY NOTE (a collapsible paper square holding text + note-local ink)
    /** The expanded sticky the live stroke is being drawn into, or null for page ink. */
    private var stickyDrawTarget: StickyNoteItem? = null
    private var stickyDrawPage = -1
    private var stickyDrawBefore: List<Stroke>? = null
    /** First-touch ink snapshots for stickies an erase gesture touches, for one undo step. */
    private val eraseStickySnapshots = linkedMapOf<StickyNoteItem, List<Stroke>>()
    /** Host hook to edit a sticky's text (shows a dialog); true when handled. */
    var onStickyEditText: ((item: StickyNoteItem, pageIndex: Int) -> Boolean)? = null
    /** Host hook for the sticky's color dot: open the swatch picker at [anchorViewport]. */
    var onStickyColorDot: ((item: StickyNoteItem, pageIndex: Int, anchorViewport: Rect) -> Unit)? = null

    // MATH STUDIO INSTANCE (floating calculator icon holding a per-instance workspace)
    var onMathInstanceTap: ((item: com.xnotes.core.model.MathStudioInstanceItem, pageIndex: Int) -> Boolean)? = null
    /** Tapping a Lean 4 proof status card opens its floating studio project. */
    var onLeanAnchorTap: ((item: com.xnotes.core.model.LeanAnchorItem, pageIndex: Int) -> Boolean)? = null
    /** Tapping an HTML/browser shortcut icon opens its page in the floating browser. */
    var onBrowserAnchorTap: ((item: com.xnotes.core.model.BrowserAnchorItem, pageIndex: Int) -> Boolean)? = null

    /**
     * A pen stroke finished inside a table cell. The host debounces the cell's ink and turns it
     * into plain text; returning false leaves the stroke as ordinary ink. Only called on pen-up
     * when the stroke centre lands inside a cell, so drawing outside any table costs nothing.
     */
    var onTableCellInk: ((pageIndex: Int, table: TableItem, row: Int, col: Int, stroke: Stroke) -> Boolean)? = null

    // RESIZE
    private var resizeItem: CanvasItem? = null
    private var resizeHandle: HandleId? = null
    private var resizeOldGeom: GeoHandle? = null
    private var resizePageIndex: Int = -1

    // CROP (adjusting an image's crop rectangle before baking it)
    private var cropItem: ImageItem? = null
    private var cropPageIndex = -1
    private var cropRect: Rect = Rect(0.0, 0.0, 0.0, 0.0) // page-local, within the image's rect
    private var cropHandle: HandleId? = null
    private var cropMoving = false
    private var cropMoveGrab = Pt.ZERO

    // TABLE_LINE (dragging an interior row/column boundary of the selected table)
    private var tableLineItem: TableItem? = null
    private var tableLineBefore: GeometrySnapshot? = null
    private var tableLineIsColumn = false
    private var tableLineIndex = -1
    private var tableLinePageIndex = -1

    // The columns and rows picked on the selected table's handle bars; null means all of them.
    private var tableColPick: IntRange? = null
    private var tableRowPick: IntRange? = null
    // TABLE_GRIP (dragging a bar end, resizing the picked range) and TABLE_PICK (dragging along a bar).
    private var tableGripAtEnd = true
    private var tablePickAnchor = -1
    private var tablePickPrior: IntRange? = null

    // GENERIC TRANSFORM (resize + rotate for any single non-line / multi / mixed selection)
    private var selObb: Obb? = null // the tilting selection box; null when nothing is selected
    /** Margin and centre lines a move snapped onto, in content space. */
    private var snapGuides: List<Pair<Pt, Pt>> = emptyList()
    private var txItems: List<Selected> = emptyList()
    private var txSnaps: List<GeometrySnapshot> = emptyList()
    private var txStartObb: Obb? = null
    private var txMargin = 0.0 // how far outside the box its handles sat, kept behind the pointer
    private var txHandle: HandleId? = null // non-null = scale via this box handle; null = rotate
    /** Stroke selections preview through a render transform and bake only on pen-up. */
    private var txPreview = false
    private var txPreviewWorld: Affine? = null
    private var txPreviewMixed = false

    // A point drag on a lone shape: what it grabbed, the shape before (for a tap that changes
    // nothing) and the free, maybe split shape the drag measures from.
    private var vertexSel: Selected? = null
    private var vertexSpot: com.xnotes.core.shapes.PathSpot? = null
    private var vertexBefore: GeometrySnapshot? = null
    private var vertexBase: GeometrySnapshot? = null
    private var vertexDownAt = Pt.ZERO
    private var vertexMoved = false
    private var vertexWasEdge = false
    private var knobIndex = -1 // set when the point drag is a knob's rather than a vertex's

    // The last tap on a vertex dot, for the double tap that deletes it.
    private var lastVertexTap: com.xnotes.core.shapes.PathSpot? = null
    private var lastVertexTapAt = 0L
    private var txCenter = Pt.ZERO
    private var txGrabAngle = 0.0
    private var txStartAngle = 0.0

    // LONG-PRESS GRAB
    private val handler by lazy { Handler(Looper.getMainLooper()) } // lazy: see [choreographer]
    private var longPressRunnable: Runnable? = null
    private var longPressStart = Pt.ZERO
    private var longPressContent = Pt.ZERO
    private var longPressIsFinger = false
    private var longPressFree = false
    private var longPressPrevTool: Tool? = null

    /** True while a long-press grab is borrowing the select tool temporarily. */
    val grabbing: Boolean get() = longPressPrevTool != null

    /** A press zoom lock kept from panning, where it went down: a tap there still ends a PDF text selection. */
    private var lockedPressAt: Pt? = null

    /** A Shape tool press that only put the selection away, where it went down: a tap there is still a Shape tool tap. */
    private var dismissPressAt: Pt? = null

    /** Where the markup tool pressed, in the viewport, so a lift there counts as a tap. */
    private var markupPressAt: Pt? = null

    // TEXT EDITING
    private var editingText: TextItem? = null
    private var editingIsNew = false
    private var editingPageIndex = -1
    /** The image or shape a new draft captions: on commit the two join one group. */
    private var editingCaptionOf: CanvasItem? = null
    private var editingSurface: BoxSurface? = null
    /** The step that put a box typed for the first time on its page, dropped again if it ends empty. */
    private var editingAdd: Command? = null
    /** What the box being typed in painted over when the typing began. */
    private var editingWas: Rect? = null
    val editingItem: TextItem? get() = editingText

    /** Told when typing in a text box begins and ends. */
    var onBoxTyping: (Boolean) -> Unit = {}

    /** Which formula of a paragraph shows its source under the caret, for the box being typed in. */
    var boxReveal: (com.xnotes.core.text.Paragraph) -> Int = { -1 }

    /** A press on the selected text box: lifted where it went down, it opens the box for typing. */
    private var textTapEdits = false
    private var textTapAt = Pt.ZERO

    /** True while a text box, a sticky note, a shape label or a table cell is being typed in. */
    val isEditingText: Boolean get() = editingText != null || editingLabel != null || editingSticky != null || editingTableCell != null

    /** True while a pen stroke is still being drawn (used to defer table-cell ink recognition). */
    val isDrawingStroke: Boolean get() = liveStroke != null && mode == PointerMode.DRAW

    /** True while a shape's label is open in the overlay. */
    val isEditingLabel: Boolean get() = editingLabel != null
    val editingPage: Int get() = editingPageIndex

    // LABEL EDITING (a shape's label, typed in the same overlay a text box uses)
    private var editingLabel: Labelled? = null
    private var labelPageIndex = -1
    private var labelBefore: ShapeLabel? = null

    // STICKY EDITING (a sticky note's text, typed in the same overlay a text box uses)
    private var editingSticky: StickyNoteItem? = null
    private var editingStickyOldText = ""
    private var editingStickyPage = -1

    // TABLE CELL EDITING (typed in the same in-place overlay as a text box, anchored to the cell)
    private var editingTableCell: TableItem? = null
    private var editingTablePage = -1
    private var editingTableRow = -1
    private var editingTableCol = -1
    private var editingTableBefore: GeometrySnapshot? = null
    private var editingTableOriginalText: String? = null
    private var editingTableOriginalColor: Rgba = TableItem.DEFAULT_CELL_TEXT
    private var tableEditSession = 0L

    /** The table cell currently open for inline typing, or null. */
    fun editingTableTarget(): Triple<TableItem, Int, Int>? =
        editingTableCell?.let { Triple(it, editingTableRow, editingTableCol) }

    /** The cell containing [local] on [pageIndex], scanning topmost first; locked tables are skipped. */
    fun tableCellAt(pageIndex: Int, local: Pt): TableCellRef? {
        val page = state.document.pages.getOrNull(pageIndex) ?: return null
        for (i in page.items.indices.reversed()) {
            val item = page.items[i]
            if (item !is TableItem || item.omittedBy != 0 || item.locked) continue
            if (!item.rect.contains(local)) continue
            val inset = 1.0 / state.zoom.coerceAtLeast(0.001)
            if (local.x <= item.rect.left + inset || local.x >= item.rect.right - inset) continue
            if (local.y <= item.rect.top + inset || local.y >= item.rect.bottom - inset) continue
            return TableCellRef(pageIndex, item, rowAt(item, local.y), columnAt(item, local.x))
        }
        return null
    }

    private fun tableCellAtContent(content: Pt): TableCellRef? {
        val pi = state.pageIndexAtContent(content) ?: return null
        return tableCellAt(pi, state.toPageSpace(pi, content))
    }

    private fun repairTableCell(table: TableItem, pageIndex: Int, row: Int, col: Int) {
        val page = state.document.pages.getOrNull(pageIndex) ?: return
        val r = table.cellRect(row, col).outset(REPAIR_PAD + table.strokeWidth)
        if (!state.repairRegion(page, r)) state.invalidatePage(page)
    }

    /** Open [ref] in the in-place text overlay; commits any previous edit first. */
    fun startTableCellEditing(ref: TableCellRef) {
        val table = ref.table
        if (table.locked) return
        if (editingTableCell === table && editingTableRow == ref.row && editingTableCol == ref.col) return
        commitTextEdit(restoreTool = false)
        clearSelection()
        editingTableCell = table
        editingTablePage = ref.pageIndex
        editingTableRow = ref.row
        editingTableCol = ref.col
        editingTableBefore = table.snapshotGeometry()
        editingTableOriginalText = table.cell(ref.col, ref.row)
        editingTableOriginalColor = table.cellTextColor(ref.row, ref.col)
        // TableItem keys editingCell by (column, row), matching its paint loop and cell(c, r).
        table.editingCell = ref.col to ref.row
        tableEditSession++
        repairTableCell(table, ref.pageIndex, ref.row, ref.col)
        onTextEditStart(editingField())
        requestRender()
    }

    // DOUBLE TAP (a shape's label)
    private var tapCandidate = false
    private var tapDownViewport = Pt.ZERO
    private var tapDownTime = 0L
    private var lastTapViewport: Pt? = null
    private var lastTapTime = 0L

    // What was selected as each tap went down: a double tap labels only a shape that was not.
    private var tapDownSelected: Set<CanvasItem> = emptySet()
    private var lastTapSelected: Set<CanvasItem> = emptySet()

    /** What a new text box starts as; the Text box tool's popup, owned by the paged editor. */
    var boxDefaults: BoxDefaults = BoxDefaults()

    /** The style new text boxes are created with; mirrors the active box while one is open. */
    var textFace: FontFace = TextItem.DEFAULT_FACE
        private set
    var textPointSize: Double = TextItem.DEFAULT_POINT_SIZE
        private set

    // TEXT DRAG-CREATE (drag a rectangle to size a new box; a tap makes a default one)
    private var textDragStart = Pt.ZERO // content space
    private var textDragRect: Rect? = null // content space, for the live preview
    private var textDragPageIndex = -1

    /** Front-buffered wet ink, installed by the host when the device can do it. */
    var frontInk: FrontInk? = null

    init {
        state.isLiftedItem = { item ->
            item === editingText || item === editingLabel || item in followed || frontInk?.holding(item) == true ||
                selection.any { it.item === item } || item in insertSpace.lifted || item in omitLifted
        }
        // A selected fill under the typed text stays under the ink, moving with the drag.
        state.paintLiftedUnderText = { page, r ->
            for (sel in selection) {
                if (sel.item in followed || state.document.pages.getOrNull(sel.pageIndex) !== page) continue
                if (!state.isUnderText(page, sel.item)) continue
                r.withSave {
                    r.translate(moveOffset.x, moveOffset.y)
                    state.applyPageTransform(r, page)
                    state.paintItem(sel.item, r)
                }
            }
        }
    }

    val hasSelection: Boolean get() = selection.isNotEmpty()

    /** The selected items, in the order they were picked. */
    fun selectedItems(): List<CanvasItem> = selection.map { it.item }

    /** The selected items grouped by the page they sit on, for selection-scoped drops. */
    fun selectedByPage(): Map<Int, List<CanvasItem>> =
        selection.groupBy({ it.pageIndex }, { it.item })

    fun configFor(t: Tool): ToolConfig {
        val base = toolConfigs[t] ?: ToolDefaults.configFor(t)
        // Follow-thickness: a tool in the follow set draws at the armed preset; the eraser's base
        // width is its radius. Tools not in the set keep their own width.
        return if (followThickness && t in followThicknessTools)
            base.copy(baseWidth = ToolConversions.snapWidth(t, globalThickness)) else base
    }

    /**
     * The style a stroke of [t] commits with right now: the toolbar's ink
     * color (unless the tool overrides its own) and the zoom-normalized
     * width. The sync live path must send exactly this — the stored tool
     * config alone goes stale whenever the toolbar color changes, which
     * showed the far side's live run in the wrong color.
     */
    fun resolvedStrokeConfig(t: Tool): ToolConfig {
        val cfg0 = configFor(t)
        val drawColor = cfg0.colorOverride ?: inkColor
        return if (cfg0.scale) {
            cfg0.copy(rgba = drawColor)
        } else {
            val z = state.zoom
            cfg0.copy(
                rgba = drawColor,
                baseWidth = cfg0.baseWidth / z,
                dashLength = cfg0.dashLength / z,
                dashGap = cfg0.dashGap / z,
                scale = true,
            )
        }
    }

    fun setToolConfig(t: Tool, config: ToolConfig) {
        toolConfigs[t] = config
    }

    fun setTool(t: Tool) {
        if (t == tool) {
            return
        }
        // Remember what to re-arm if the eraser/select/screenshot/text later switches back (the tool it replaced).
        if (t == Tool.ERASER) toolBeforeEraser = tool
        if (t in Tool.SELECTIONS) toolBeforeSelect = tool
        if (t == Tool.SCREENSHOT) toolBeforeScreenshot = tool
        if (t == Tool.TEXT_BOX) toolBeforeText = tool
        if (tool == Tool.INSERT_SPACE) insertSpace.hoverAt(null)
        omitHover = null
        commitTextEdit()
        if (t != Tool.TEXT) flowText?.endSession()
        abortGesture()
        finishPolygonDraft()
        clearSelection()
        clearScreenshot()
        eraserCursor = null
        previousTool = tool
        tool = t
        onToolChanged(t)
        requestRender()
    }

    fun rulerVisible(): Boolean = ruler.visible

    /** Toggle the on-screen ruler; on first show it places itself in the current viewport. */
    fun toggleRuler() {
        ruler.visible = !ruler.visible
        if (ruler.visible && !ruler.initialized) {
            ruler.placeDefault(state.viewportW.toDouble(), state.viewportH.toDouble(), state.devicePxPerDp)
        }
        if (ruler.visible) clampRuler()
        requestRender()
    }

    fun wandEnabled(): Boolean = wandMode

    /** Peel back every tape in the note, or cover them all again, repainting only where they lie. */
    fun setAllTapePeeled(peeled: Boolean) {
        for (page in state.document.pages) {
            var dirty: Rect? = null
            for (item in page.items) {
                if (item.omittedBy != 0 || item !is TapeItem || item.peeled == peeled) continue
                item.peeled = peeled
                dirty = dirty?.union(item.paintBounds()) ?: item.paintBounds()
            }
            dirty?.let { repairRegion(page, it) }
        }
        requestRender()
    }

    /** Toggle disappearing-ink mode; turning it off vanishes anything currently held or fading. */
    fun toggleWand() {
        wandMode = !wandMode
        if (!wandMode) clearFading()
        requestRender()
    }

    // --- touch entry point ---

    fun onTouch(e: MotionEvent): Boolean {
        if (touchTakenBack && e.actionMasked != MotionEvent.ACTION_DOWN) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchTakenBack = false
                tapDown(e)
                handleDown(e)
                downView = state.snapshotView()
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                tapCandidate = false
                handlePointerDown(e)
            }
            MotionEvent.ACTION_MOVE -> {
                if (tapCandidate) {
                    val mv = calLive(e.x.toDouble(), e.y.toDouble())
                    if (Pt(mv.x, mv.y).distanceTo(tapDownViewport) > TAP_SLOP) tapCandidate = false
                }
                handleMove(e)
            }
            MotionEvent.ACTION_POINTER_UP ->
                if (isCancelledLift(e) && movingView()) {
                    handleCancelledPointerUp(e)
                } else {
                    handlePointerUp(e)
                }
            MotionEvent.ACTION_UP -> {
                handleUp(e)
                tapUp(e)
            }
            MotionEvent.ACTION_CANCEL -> takeBackTouch()
        }
        return true
    }

    private fun movingView(): Boolean = mode == PointerMode.PAN || mode == PointerMode.PINCH

    /** Android took this touch back (palm rejection, a stylus coming into proximity, or a
     *  synthetic cancel): drop the gesture but keep the view where it is. Rewinding to [downView]
     *  here would discard an intentional pan/zoom the moment the pen approaches — the "pan jumps
     *  back" bug — so a cancelled gesture commits what it did so far rather than undoing it. */
    private fun takeBackTouch() {
        tapCandidate = false
        // An erase a palm cut short still switches back once it has taken something.
        if (mode == PointerMode.ERASE && endErase()) maybeSwitchBackAfterErase()
        abortGesture()
        pinchStartView = null
        requestRender()
    }

    /**
     * One finger of a pan/pinch was rejected as a palm (ACTION_POINTER_UP with FLAG_CANCELED):
     * keep what the pinch did so far and carry on with the finger(s) still down. Rewinding the
     * pinch (or the whole touch to [downView]) would discard legitimate work the moment the
     * stylus approaches, so nothing is reverted and no jump can happen.
     */
    private fun handleCancelledPointerUp(e: MotionEvent) {
        if (mode != PointerMode.PINCH) {
            handlePointerUp(e)
            return
        }
        // Keep the pinch's progress: restoring [pinchStartView] would jump the zoom/scroll back
        // the moment the stylus approaches while pinching.
        pinchStartView = null
        val remaining = (0 until e.pointerCount).filter { it != e.actionIndex }
        if (remaining.size >= 2) {
            // Two or more fingers still down: stay pinching, re-anchored on them so the
            // rejected finger's position cannot skew the next update.
            val a = Pt(e.getX(remaining[0]).toDouble(), e.getY(remaining[0]).toDouble())
            val b = Pt(e.getX(remaining[1]).toDouble(), e.getY(remaining[1]).toDouble())
            val mid = (a + b) * 0.5
            pinchInitDist = a.distanceTo(b).coerceAtLeast(1.0)
            pinchInitZoom = state.zoom
            pinchAnchorContent = state.viewportToContent(mid)
            startTrackingVelocity(mid.x, mid.y)
        } else if (remaining.size == 1) {
            // One finger left: relax back into a pan from where it is, so the drag does not
            // jump. Fresh velocity, so the palm's flick cannot fling the page.
            endPinchZoom()
            val rp = calDown(
                e.getX(remaining[0]).toDouble(), e.getY(remaining[0]).toDouble(),
                e.getToolType(remaining[0]),
            )
            beginPan(rp.x, rp.y)
        } else {
            // No fingers left: out of the pinch the same way a clean lift leaves it.
            endPinchZoom()
            mode = PointerMode.IDLE
        }
        requestRender()
    }

    /**
     * Leave a pinch's zoom behind: unflag the gesture the caches and the sharp viewport were
     * holding their breath for, and rebuild the former at the settled zoom. Every other way
     * out of a pinch ([endPinch], [abortGesture]) does this; a palm rejection that demotes
     * the pinch to a pan (or to idle) must too, or every raster stays pinned to a stale
     * resolution and the sharp viewport never builds again.
     */
    private fun endPinchZoom() {
        if (state.zoomingInProgress) {
            state.zoomingInProgress = false
            state.invalidateCachesForZoom()
        }
    }

    fun onHover(e: MotionEvent): Boolean {
        if (handleHoverAction(e)) return true
        if (hoverConnect(e)) return true
        if (tool == Tool.INSERT_SPACE && mode == PointerMode.IDLE) {
            val gone = e.actionMasked == MotionEvent.ACTION_HOVER_EXIT
            val v = Pt(e.x.toDouble(), e.y.toDouble())
            insertSpace.hoverAt(if (gone) null else state.viewportToContent(v), v)
            return true
        }
        if (tool == Tool.OMIT && mode == PointerMode.IDLE) {
            val gone = e.actionMasked == MotionEvent.ACTION_HOVER_EXIT
            val v = Pt(e.x.toDouble(), e.y.toDouble())
            val onButton = !gone && omissionControls.buttonAt(v) != null
            val content = if (gone || onButton) null else state.viewportToContent(v)
            val next = content?.let { c -> state.pageIndexAtContent(c)?.let { it to state.toPageSpace(it, c) } }
            if (next != omitHover) {
                omitHover = next
                requestRender()
            }
            return true
        }
        val toolType = e.getToolType(0)
        val isEraserPointer = toolType == MotionEvent.TOOL_TYPE_ERASER
        if (tool != Tool.ERASER && !isEraserPointer) return false
        eraserCursor = if (e.actionMasked == MotionEvent.ACTION_HOVER_EXIT) {
            null
        } else {
            calDown(e.x.toDouble(), e.y.toDouble(), toolType)
        }
        requestRender()
        return true
    }

    /** Drive the side-button tool (eraser/pan) off the hover stream while the button is held and
     *  "activate during hover" is on, so the pen erases or pans without touching the screen. */
    private fun handleHoverAction(e: MotionEvent): Boolean {
        val button = if (e.actionMasked == MotionEvent.ACTION_HOVER_EXIT) 0 else stylusButtons.buttonFor(e)
        // A press that may still be a click waits, so a click never erases under the hovering pen.
        val want = if (readOnly) null else penButtonToolFor(button).takeIf {
            penButtonHover && (it == Tool.ERASER || it == Tool.PAN) && !StylusButtonLatch.clicks.mayStillClick(e.eventTime)
        }
        val cal = calDown(e.x.toDouble(), e.y.toDouble(), e.getToolType(0))
        val vx = cal.x
        val vy = cal.y
        return when {
            want != null && want == hoverActionTool -> { extendHoverAction(vx, vy); true }
            want != null -> {
                if (hoverActionTool != null) endHoverAction() // the other button took over mid-hover
                beginHoverAction(vx, vy, want)
                true
            }
            hoverActionTool != null -> { endHoverAction(); true }
            else -> false
        }
    }

    private fun beginHoverAction(vx: Double, vy: Double, tool: Tool) {
        hoverActionTool = tool
        when (tool) {
            Tool.ERASER -> { clearSelection(); beginErase(vx, vy) }
            Tool.PAN -> beginPan(vx, vy, fromPenButton = true)
            else -> hoverActionTool = null
        }
        requestRender()
    }

    private fun extendHoverAction(vx: Double, vy: Double) {
        when (hoverActionTool) {
            Tool.ERASER -> eraseAt(vx, vy)
            Tool.PAN -> extendPan(vx, vy)
            else -> Unit
        }
    }

    /** End a live hover gesture: commit the erase, or stop the pan (with a flick if it was moving). */
    private fun endHoverAction() {
        when (hoverActionTool) {
            Tool.ERASER -> endErase()
            Tool.PAN -> { mode = PointerMode.IDLE; startPanFling() }
            else -> Unit
        }
        hoverActionTool = null
        requestRender()
    }

    /** Some pens report the side button only on the hovering generic-motion stream
     *  (ACTION_BUTTON_PRESS/RELEASE), never in the touch buttonState. Latch it here; a release
     *  here also ends an in-progress hover gesture even if the pen has not moved. */
    fun onGenericMotion(e: MotionEvent) {
        if (stylusButtons.onGenericMotion(e) && hoverActionTool != null) endHoverAction()
    }

    /** Feeder C: Bluetooth/USI pens often deliver the side button only as a KeyEvent, never in any
     *  MotionEvent buttonState. Latch those ([down] true on key-down); a key-up also ends a live
     *  hover gesture. Returns true if the key was a stylus side button, so the host consumes it. */
    fun onStylusButtonKey(keyCode: Int, down: Boolean): Boolean {
        if (!stylusButtons.onKey(keyCode, down)) return false
        if (!stylusButtons.held && hoverActionTool != null) endHoverAction()
        return true
    }

    private fun handleDown(e: MotionEvent) {
        viewDragged = false
        if (hoverActionTool != null) endHoverAction() // a hovering side-button gesture yields to contact
        downStoppedFling = flinging // captured before stopping: a tap that only halts a glide must not dismiss
        stopFling() // a new touch halts any in-progress glide
        if (pageFlipAnimating) finishPageFlip() // a touch mid-turn lands it rather than undoing it
        if (!state.verticalScroll) clearFlipPull()
        stopOverscrollSettle() // ...and lets a re-grab take over the elastic mid-spring
        panMayCommitText = false // a fresh gesture; the editing branch below re-arms it if it applies
        lockedPressAt = null
        dismissPressAt = null
        markupPressAt = null
        val toolType = e.getToolType(0)
        val down = calDown(e.getX(0).toDouble(), e.getY(0).toDouble(), toolType)
        val vx = down.x
        val vy = down.y
        val content = state.viewportToContent(Pt(vx, vy))
        drawingPointerId = e.getPointerId(0)
        drawingIsStylus = toolType == MotionEvent.TOOL_TYPE_STYLUS
        drawingIsCalibrated = toolType == MotionEvent.TOOL_TYPE_STYLUS ||
            toolType == MotionEvent.TOOL_TYPE_ERASER
        gestureIsFinger = toolType == MotionEvent.TOOL_TYPE_FINGER

        // Coordinate-link picking: every single-pointer gesture pans (or becomes a tap on lift),
        // never draws or grabs a selection handle; multi-pointer pinches still zoom.
        if (pointPick != null) {
            beginPan(vx, vy)
            return
        }

        // Cropping an image is modal: a press adjusts the crop rect (handle drag or move), never ink.
        if (mode == PointerMode.CROP) { beginCropDrag(content); return }

        // Resolve which tool this pointer drives:
        //  - the stylus eraser end, or the held side button, force the eraser/side-button tool;
        //  - a finger pans unless finger-draw is enabled;
        //  - otherwise the armed tool.
        val button = if (readOnly) 0 else stylusButtons.buttonFor(e)
        val buttonHeld = button != 0
        val buttonTool = penButtonToolFor(button)
        val effectiveTool: Tool = if (pointPick != null) Tool.PAN else when {
            readOnly -> Tool.PAN
            toolType == MotionEvent.TOOL_TYPE_ERASER -> Tool.ERASER
            buttonTool != null -> buttonTool
            // While something is selected, the stylus grabs that selection (resize on a handle,
            // move on the body) instead of inking through it, matching the finger. Off the
            // selection a pen or tape draws and dismisses it (see beginDraw); the Shape tool only dismisses.
            hasSelection && drawingIsStylus && (tool.isStroke || tool == Tool.SHAPE || tool == Tool.TAPE) &&
                drawingGrabsSelection(content) -> Tool.SELECT
            hasSelection && tool == Tool.TABLE && fingerHitsSelection(content) -> Tool.SELECT
            // A finger may grab/resize the ACTIVE selection even when finger-draw is off;
            // off the selection it still pans.
            toolType == MotionEvent.TOOL_TYPE_FINGER && !fingerDraws && tool.fingerPansWhenOff &&
                fingerHitsSelection(content) -> Tool.SELECT
            // Likewise a frozen capture: a finger on a handle or inside it adjusts it.
            toolType == MotionEvent.TOOL_TYPE_FINGER && !fingerDraws && tool == Tool.SCREENSHOT &&
                fingerHitsCapture(content) -> Tool.SCREENSHOT
            // A finger otherwise pans instead of drawing/selecting/shaping/erasing (text stays usable by finger).
            toolType == MotionEvent.TOOL_TYPE_FINGER && !fingerDraws && tool.fingerPansWhenOff -> Tool.PAN
            else -> tool
        }
        val isFinger = toolType == MotionEvent.TOOL_TYPE_FINGER
        val free = FreePointer.isFree(tool, effectiveTool, isFinger)

        // A press off the box while editing. With a finger we defer: a tap commits (re-arming the
        // prior tool), a drag scrolls the page with the edit kept live (decided in handleUp's PAN
        // branch). A stylus / side-button / eraser press commits now and proceeds as usual. A Text
        // press never spawns a new box on the same gesture (that double-create was a bug).
        if (editingText != null || editingLabel != null || editingSticky != null || editingTableCell != null) {
            // On the box being typed in the press is the caret's: a tap places it, a hold selects.
            if (editingText != null && pressTypes(content, Pt(vx, vy))) {
                mode = PointerMode.FLOW_TEXT
                flowText?.pressAt(content, Pt(vx, vy))
                return
            }
            if (editingTableCell != null) {
                // A finger off the cell pans and leaves the edit live until the tap settles; a
                // stylus commits at once and proceeds to write ink instead of reopening a cell.
                if (toolType == MotionEvent.TOOL_TYPE_FINGER) {
                    panMayCommitText = true
                    beginPan(vx, vy)
                    return
                }
                commitTextEdit(restoreTool = true)
            } else {
                if (toolType == MotionEvent.TOOL_TYPE_FINGER && (effectiveTool == Tool.TEXT_BOX || editingLabel != null || editingSticky != null)) {
                    panMayCommitText = true
                    beginPan(vx, vy)
                    return
                }
                val typedBox = editingText != null
                commitTextEdit(restoreTool = true, select = true)
                if (typedBox || effectiveTool == Tool.TEXT_BOX) {
                    mode = PointerMode.IDLE
                    return
                }
            }
        }

        // A room's close button takes a press from a pen or a finger alike, and acts once it lifts there.
        if (tool == Tool.INSERT_SPACE && toolType != MotionEvent.TOOL_TYPE_ERASER) {
            insertSpace.buttonAt(Pt(vx, vy))?.let { button ->
                roomButton = button
                roomButtonAt = Pt(vx, vy)
                mode = PointerMode.ROOM_BUTTON
                return
            }
        }

        // An omission marker's show/hide or × button likewise acts on lift.
        if (tool == Tool.OMIT && toolType != MotionEvent.TOOL_TYPE_ERASER) {
            omissionControls.buttonAt(Pt(vx, vy))?.let { button ->
                omitButton = button
                omitButtonAt = Pt(vx, vy)
                mode = PointerMode.OMIT_BUTTON
                return
            }
        }

        // Touching the ruler grabs it before the normal tool dispatch — for the stylus too, so a
        // pen-down ON the body moves it. A pen-down OFF the body falls through to drawing, where the
        // magnet snaps the in-progress stroke to the edge. Its buttons toggle; its body moves it.
        if (ruler.visible) {
            val v = Pt(vx, vy)
            val hi = ruler.hitHandle(v, rulerHandleDist(), (RULER_HANDLE_HIT * state.devicePxPerDp).coerceAtLeast(ruler.handleRadiusPx()))
            if (hi != null && !ruler.lockAngle) {
                rulerRotateSign = if (hi == 0) 1.0 else -1.0
                rulerSnap.begin()
                mode = PointerMode.RULER_ROTATE
                cancelLongPress()
                requestRender()
                return
            }
            val btn = ruler.hitButton(v, (RULER_BTN_HIT * state.devicePxPerDp).coerceAtLeast(ruler.buttonRadiusPx()))
            if (btn != null) {
                when (btn) {
                    RulerButton.LOCK_POS -> ruler.lockPosition = !ruler.lockPosition
                    RulerButton.LOCK_ANGLE -> ruler.lockAngle = !ruler.lockAngle
                }
                mode = PointerMode.IDLE
                requestRender()
                return
            }
            // Move zone: the body, minus an inner margin (as wide as the magnet band) along each edge
            // for the STYLUS — so a pen drawing right along the edge never accidentally grabs the ruler.
            val band = RULER_SNAP_DP * state.devicePxPerDp
            val moveHalf =
                if (toolType == MotionEvent.TOOL_TYPE_STYLUS) (ruler.thicknessPx / 2.0 - band).coerceAtLeast(0.0)
                else ruler.thicknessPx / 2.0
            if (abs(ruler.signedAcross(v)) <= moveHalf) {
                if (ruler.lockPosition) {
                    mode = PointerMode.IDLE // locked: swallow so it neither pans nor draws under the ruler
                } else {
                    mode = PointerMode.RULER_MOVE
                    rulerGrabOffset = ruler.center - v
                }
                requestRender()
                return
            }
        }

        // Taken before a draft is finished below, since that selects its polygon.
        val selected = hasSelection

        // With a connector armed, a press on a point it can glue to starts one, or only dismisses what is selected.
        val inks = toolType != MotionEvent.TOOL_TYPE_FINGER || fingerDraws
        if (connecting && inks && !buttonHeld && toolType != MotionEvent.TOOL_TYPE_ERASER && glueHitAt(content) != null) {
            cancelLongPress()
            if (polygonDraft != null) finishPolygonDraft()
            if (selected) dismissFirst(content) else beginConnector(content)
            return
        }

        // A PDF text selection's handle drags with any pointer. Otherwise only a pan or a pinch keeps
        // the selection: anything else ends it now, and a tap ends it on release.
        pdfText?.let { text ->
            if (text.press(Pt(vx, vy))) {
                mode = PointerMode.PDF_TEXT
                cancelLongPress()
                return
            }
            if (effectiveTool != Tool.PAN) text.clear()
        }

        // Zoom-lock pan preference, or both pan axes locked: swallow a single-finger pan.
        // The pointer stays free, so a long press still picks up an item or selects text.
        if (effectiveTool == Tool.PAN && (!singleFingerPanAllowed() || panCfg().lockPanX && panCfg().lockPanY)) {
            mode = PointerMode.IDLE
            lockedPressAt = Pt(vx, vy)
            armLongPress(Pt(vx, vy), content, isFinger, free)
            return
        }

        // A draft only lives through Free polygon presses; anything else that draws or edits ends it.
        if (polygonDraft != null && effectiveTool != Tool.PAN && !(effectiveTool == Tool.SHAPE && shapeConfig.placesCorners)) {
            finishPolygonDraft()
        }
        when {
            effectiveTool == Tool.PAN -> beginPan(vx, vy, fromPenButton = buttonTool == Tool.PAN)
            effectiveTool.isStroke -> beginDraw(content, resolvePressure(e, 0, toolType), effectiveTool, e.eventTime, Pt(vx, vy))
            effectiveTool == Tool.ERASER -> {
                clearSelection()
                erasingWithFinger = toolType == MotionEvent.TOOL_TYPE_FINGER
                beginErase(vx, vy)
            }
            effectiveTool == Tool.SELECT -> beginSelect(content)
            effectiveTool == Tool.LASSO -> beginLasso(content)
            effectiveTool == Tool.SCREENSHOT -> beginScreenshotGesture(content)
            effectiveTool == Tool.SHAPE && selected -> dismissFirst(content)
            effectiveTool == Tool.SHAPE && shapeConfig.placesCorners -> beginPolygonTap(content)
            effectiveTool == Tool.SHAPE && shapeConfig.connector != null -> beginConnector(content)
            effectiveTool == Tool.SHAPE -> beginShape(content)
            effectiveTool == Tool.TABLE -> beginTable(content)
            effectiveTool == Tool.TEXT -> beginTextGesture(content, Pt(vx, vy))
            effectiveTool == Tool.TEXT_BOX -> beginTextBoxGesture(content)
            effectiveTool == Tool.MARKUP -> beginMarkup(content)
            effectiveTool == Tool.TAPE -> beginTape(content)
            effectiveTool == Tool.INSERT_SPACE -> beginInsertSpace(content)
            effectiveTool == Tool.OMIT -> beginOmit(content)
            else -> Unit
        }
        // The flow caret owns its own long press (word selection), mid text-drag it is suppressed so
        // a hold-then-drag still sizes a box, and a markup drag held still is just a slow drag; room
        // held still under the pen is just room opened slowly, and so is a capture adjusted slowly.
        if (mode != PointerMode.FLOW_TEXT && mode != PointerMode.TEXT_DRAG && mode != PointerMode.PDF_TEXT &&
            mode != PointerMode.POLYGON && mode != PointerMode.ROOM && mode != PointerMode.OMIT &&
            mode != PointerMode.SHOT_RESIZE && mode != PointerMode.SHOT_MOVE &&
            // The Text box tool already holds the box it pressed: a hold there is a slow drag, not a grab.
            !(effectiveTool == Tool.TEXT_BOX && (mode == PointerMode.MOVE || mode == PointerMode.TRANSFORM))
        ) {
            armLongPress(Pt(vx, vy), content, isFinger, free)
        }
    }

    /** Insert space's press: room opens or closes from here as the pen drags. */
    private fun beginInsertSpace(content: Pt) {
        clearSelection()
        insertSpace.preservePageSize = configFor(Tool.INSERT_SPACE).preservePageSize
        if (insertSpace.press(content)) mode = PointerMode.ROOM
        requestRender()
    }

    /** The pen lifted off Insert space's drag: room it opened or closed is made, and the tool stays armed for the next. */
    private fun endInsertSpace() {
        mode = PointerMode.IDLE
        if (insertSpace.release()) onContentChanged()
    }

    /** The room button pressed, until the press lifts on it (closing its room) or wanders off. */
    private var roomButton: InsertSpaceGesture.RoomButton? = null
    private var roomButtonAt = Pt.ZERO

    // OMIT: drag a vertical range to collapse it behind a double line, or tap a marker to restore it.
    private var omitPage = -1
    private var omitStart = Pt.ZERO
    private var omitPen = Pt.ZERO
    private var omitMarker = 0.0
    private var omitButton: OmissionControls.Button? = null
    private var omitButtonAt = Pt.ZERO
    /** The page and page-space point under a hovering pen while Omit is armed, for its live cut line. */
    private var omitHover: Pair<Int, Pt>? = null
    /** Items lifted out of the old cache during an Omit transition and drawn live by its RoomView. */
    private val omitLifted = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<CanvasItem, Boolean>())

    private fun omitMarkerPx(): Double = OMIT_MARKER_MM * state.document.dpi / 25.4
    private val omitEPS = 0.05

    /** Items a whole-item Omit/collapse would draw differently from the old cache's cut at [a] or [b]. */
    private fun wholeCrossingOmitItems(page: Page, a: Double, b: Double, split: Boolean): List<CanvasItem> {
        val out = ArrayList<CanvasItem>()
        for (item in page.items) {
            if (item.omittedBy != 0 || (item is Stroke && item.isHighlighterInk())) continue
            val (lo, hi) = RoomCut.reach(item, false)
            val crosses = (lo < a - omitEPS && hi > a + omitEPS) || (lo < b - omitEPS && hi > b + omitEPS)
            if (!crosses) continue
            if (split && RoomCut.canSplit(item, false)) continue
            out += item
        }
        return out
    }

    /** Visible items crossing any of [lines] along [axis], lifted so no whole item is cut by the cache transition. */
    private fun crossingOmitItems(page: Page, axis: Boolean, lines: List<Double>): List<CanvasItem> {
        val out = ArrayList<CanvasItem>()
        for (item in page.items) {
            if (item.omittedBy != 0 || (item is Stroke && item.isHighlighterInk())) continue
            val (lo, hi) = RoomCut.reach(item, axis)
            if (lines.any { lo < it - omitEPS && hi > it + omitEPS }) out += item
        }
        return out
    }

    /** Erase [items] from the old page caches before mutating the model, so the RoomView draws them live. */
    private fun liftOmitItems(page: Page, items: List<CanvasItem>) {
        if (items.isEmpty()) return
        omitLifted.addAll(items)
        var region: Rect? = null
        for (item in items) {
            val b = item.paintBounds()
            region = region?.union(b) ?: b
        }
        if (region != null) repairRegion(page, region)
    }

    /** Items of [candidates] still showing after the edit, to draw live while the new caches build. */
    private fun omitAnchors(candidates: Collection<CanvasItem>, page: Page): List<CanvasItem> =
        candidates.filter { item ->
            item.omittedBy == 0 && !(item is Stroke && item.isHighlighterInk()) &&
                page.items.any { it === item }
        }

    /** Commit an Omit edit smoothly: keep the old caches cut by [view] while new ones rebuild, no blank frame. */
    private fun commitOmitTransition(page: Page, command: Command, view: RoomView) {
        omitLifted.clear()
        history.push(command)
        state.document.dirty = true
        state.settleRoom(view)
        state.clampScroll()
        onHaptic()
        onContentChanged()
    }

    private fun trimOmitDrag(page: Page, press: Pt, pen: Pt, marker: Double, split: Boolean): Boolean {
        val a = minOf(press.y, pen.y).coerceIn(0.0, page.height)
        val b = maxOf(press.y, pen.y).coerceIn(0.0, page.height)
        if (!OmitCut.canOmit(page, a, b, marker)) return false
        val cfg = configFor(Tool.OMIT)
        val cover = state.footprint(page)
        val lift = wholeCrossingOmitItems(page, a, b, split)
        liftOmitItems(page, lift)
        val command = OmitCut.omit(page, a, b, marker, color = cfg.colorOverride, split = split)
        if (command == null) {
            omitLifted.clear()
            state.invalidatePage(page)
            return false
        }
        val anchors = omitAnchors(lift, page)
        commitOmitTransition(
            page, command,
            RoomView(page, false, a, b, marker - (b - a), anchors, cover),
        )
        return true
    }

    private fun revealOmission(page: Page, room: Room): Boolean {
        val target = page.rooms.firstOrNull { it.isOmission && it.omissionId == room.omissionId } ?: return false
        if (target.revealed) return false
        val shift = target.omitted - target.size
        if (shift <= omitEPS) return false
        val axis = target.sideways
        val a = target.at
        val start = target.end
        val hidden = page.items.filter { it.omittedBy == target.omissionId }
        val cover = state.footprint(page)
        val crossings = crossingOmitItems(page, axis, listOf(a, start))
        liftOmitItems(page, crossings)
        val command = OmitCut.reveal(page, target)
        if (command == null) {
            omitLifted.clear()
            state.invalidatePage(page)
            return false
        }
        val anchors = omitAnchors(crossings + hidden, page)
        commitOmitTransition(
            page, command,
            RoomView(page, axis, a, start, shift, anchors, cover),
        )
        return true
    }

    private fun collapseOmission(page: Page, room: Room): Boolean {
        val target = page.rooms.firstOrNull { it.isOmission && it.omissionId == room.omissionId } ?: return false
        if (!target.revealed) return false
        val shift = target.omitted - target.size
        if (shift <= omitEPS) return false
        val axis = target.sideways
        val a = target.at
        val b = target.at + target.omitted
        val cover = state.footprint(page)
        val crossings = crossingOmitItems(page, axis, listOf(a, b))
        liftOmitItems(page, crossings)
        val command = OmitCut.collapse(page, target)
        if (command == null) {
            omitLifted.clear()
            state.invalidatePage(page)
            return false
        }
        val anchors = omitAnchors(crossings, page)
        commitOmitTransition(
            page, command,
            RoomView(page, axis, a, b, -shift, anchors, cover),
        )
        return true
    }

    private fun restoreOmission(page: Page, room: Room): Boolean {
        val target = page.rooms.firstOrNull { it.isOmission && it.omissionId == room.omissionId } ?: return false
        if (target.revealed) {
            val command = OmitCut.restore(page, target) ?: return false
            history.push(command)
            state.document.dirty = true
            if (state.hasPageBackground(page)) state.rebakeBackground(page, emptyList())
            else state.invalidateBackground(page)
            state.relayout()
            state.clampScroll()
            onHaptic()
            onContentChanged()
            return true
        }
        val shift = target.omitted - target.size
        if (shift <= omitEPS) return false
        val axis = target.sideways
        val a = target.at
        val start = target.end
        val hidden = page.items.filter { it.omittedBy == target.omissionId }
        val cover = state.footprint(page)
        val crossings = crossingOmitItems(page, axis, listOf(a, start))
        liftOmitItems(page, crossings)
        val command = OmitCut.restore(page, target)
        if (command == null) {
            omitLifted.clear()
            state.invalidatePage(page)
            return false
        }
        val anchors = omitAnchors(crossings + hidden, page)
        commitOmitTransition(
            page, command,
            RoomView(page, axis, a, start, shift, anchors, cover),
        )
        return true
    }

    private fun beginOmit(content: Pt) {
        val pi = state.pageIndexAtContent(content) ?: return
        clearSelection()
        omitPage = pi
        omitStart = state.toPageSpace(pi, content)
        omitPen = omitStart
        omitMarker = omitMarkerPx()
        omitHover = null
        mode = PointerMode.OMIT
        requestRender()
    }

    private fun extendOmit(content: Pt) {
        if (mode != PointerMode.OMIT) return
        val pi = omitPage
        if (pi < 0 || state.pageIndexAtContent(content) != pi) return
        val page = state.document.pages.getOrNull(pi) ?: return
        val local = state.toPageSpace(pi, content)
        omitPen = Pt(omitStart.x, local.y.coerceIn(0.0, page.height))
        requestRender()
    }

    private fun endOmit() {
        val pi = omitPage
        val page = state.document.pages.getOrNull(pi)
        val press = omitStart
        val pen = omitPen
        val reach = OMIT_TAP_REACH_DP * state.devicePxPerDp / state.zoom
        mode = PointerMode.IDLE
        omitPage = -1
        if (page == null) {
            requestRender()
            return
        }
        omitHover = null
        val tap = kotlin.math.abs(pen.y - press.y) <= reach
        if (tap) {
            OmitCut.omissionAt(page, press, reach + omitMarker)?.let { restoreOmission(page, it) }
        } else {
            val cfg = configFor(Tool.OMIT)
            trimOmitDrag(page, press, pen, omitMarker, split = !cfg.insertWholeStrokes)
        }
        requestRender()
    }

    /** A press on an omission marker's button lifted at viewport [up]: act if still on it. */
    private fun endOmitButton(up: Pt) {
        mode = PointerMode.IDLE
        val button = omitButton ?: return
        omitButton = null
        if (up.distanceTo(omitButtonAt) > TAP_SLOP) return
        val page = state.document.pages.getOrNull(button.page) ?: return
        val room = page.rooms.firstOrNull { it.isOmission && it.omissionId == button.room.omissionId } ?: return
        when (button.action) {
            OmissionControls.Action.TOGGLE_REVEAL ->
                if (room.revealed) collapseOmission(page, room) else revealOmission(page, room)
            OmissionControls.Action.RESTORE -> restoreOmission(page, room)
        }
        requestRender()
    }

    /** A press on a room's button lifted at viewport [up]: on the button still, it closes that room. */
    private fun endRoomButton(up: Pt) {
        mode = PointerMode.IDLE
        val button = roomButton ?: return
        roomButton = null
        if (up.distanceTo(roomButtonAt) > TAP_SLOP) return
        if (insertSpace.closeRoom(button)) onContentChanged()
    }

    /** The markup tool's press: selects, or marks, the PDF text it then drags over; anywhere else nothing. */
    private fun beginMarkup(content: Pt) {
        val text = pdfText ?: return
        val (page, local) = state.pagePointAt(content) ?: return
        if (state.document.pages.getOrNull(page)?.pdfPage == null) return
        mode = PointerMode.PDF_TEXT
        markupPressAt = state.contentToViewport(content)
        text.beginToolDrag(page, local, mark = configFor(Tool.MARKUP).markupMode != MarkupMode.SELECT)
    }

    private fun handlePointerDown(e: MotionEvent) {
        cancelLongPress()
        // A second finger turns a PDF text drag into a pinch; the selection stays, a mark in the making goes.
        if (mode == PointerMode.PDF_TEXT) {
            pdfText?.interrupt()
            mode = PointerMode.IDLE
        }
        // A second finger on a ruler being moved twists/translates it instead of pinch-zooming.
        if (mode == PointerMode.RULER_MOVE && e.pointerCount >= 2) {
            beginRulerTransform(e)
            return
        }
        if (mode == PointerMode.RULER_ROTATE) return // handle-drag rotation ignores extra fingers
        if (mode == PointerMode.DRAW && drawingIsStylus) return
        // Tape laid with the pen ignores a resting hand as its ink does; laid with a finger, it yields to the pinch.
        if (mode == PointerMode.TAPE && drawingIsStylus) return
        // So does room opened with the pen; with a finger it gives way to the pinch, nothing changed.
        if (mode == PointerMode.ROOM) {
            if (drawingIsStylus) return
            insertSpace.abort()
            mode = PointerMode.IDLE
        }
        if (mode == PointerMode.OMIT) {
            if (drawingIsStylus) return
            omitPage = -1
            mode = PointerMode.IDLE
        }
        if (mode == PointerMode.OMIT_BUTTON) {
            omitButton = null
            mode = PointerMode.IDLE
        }
        // A pinch begun on a room's button is a pinch, and the room stays.
        if (mode == PointerMode.ROOM_BUTTON) {
            roomButton = null
            mode = PointerMode.IDLE
        }
        // A finger erase (finger-draw on) yields to a two-finger pinch: commit what was erased so
        // far as one undo step, then start the zoom. A stylus-eraser erase keeps ignoring incidental
        // finger/palm contact, so a resting hand never starts a zoom mid-erase.
        if (mode == PointerMode.ERASE) {
            if (erasingWithFinger && e.pointerCount >= 2) { endErase(); beginPinch(e) }
            return
        }
        if (e.pointerCount >= 2) beginPinch(e)
    }

    private fun handleMove(e: MotionEvent) {
        val idx = e.findPointerIndex(drawingPointerId).coerceAtLeast(0)
        val raw = calLive(e.getX(idx).toDouble(), e.getY(idx).toDouble())
        val vx = raw.x
        val vy = raw.y
        val content = state.viewportToContent(Pt(vx, vy))
        maybeCancelLongPress(Pt(vx, vy))
        when (mode) {
            PointerMode.DRAW -> extendDraw(e)
            PointerMode.PAN -> extendPan(vx, vy)
            PointerMode.PINCH -> updatePinch(e)
            PointerMode.RULER_MOVE -> { ruler.center = Pt(vx, vy) + rulerGrabOffset; clampRuler(); requestRender() }
            PointerMode.RULER_TRANSFORM -> updateRulerTransform(e)
            PointerMode.RULER_ROTATE -> updateRulerRotate(e)
            PointerMode.ERASE -> eraseAt(vx, vy)
            PointerMode.BAND -> extendBand(content)
            PointerMode.LASSO_DRAW -> extendLasso(content)
            PointerMode.SHOT -> extendScreenshot(content)
            PointerMode.SHOT_RESIZE -> extendScreenshotResize(content)
            PointerMode.SHOT_MOVE -> extendScreenshotMove(content)
            PointerMode.MOVE -> extendMove(content)
            PointerMode.RESIZE -> extendResize(content)
            PointerMode.CROP -> extendCrop(content)
            PointerMode.TABLE_LINE -> extendTableLine(content)
            PointerMode.TABLE_GRIP -> extendTableGrip(content)
            PointerMode.TABLE_PICK -> extendTablePick(content)
            PointerMode.TABLE_DRAW -> extendTable(content)
            PointerMode.TRANSFORM -> extendTransform(content)
            PointerMode.VERTEX -> extendVertex(content)
            PointerMode.POLYGON -> showPolygonDraft(content)
            PointerMode.SHAPE -> extendShape(content)
            PointerMode.TAPE -> extendTape(content)
            PointerMode.ROOM -> insertSpace.drag(content, Pt(vx, vy))
            PointerMode.OMIT -> extendOmit(content)
            PointerMode.OMIT_BUTTON -> if (Pt(vx, vy).distanceTo(omitButtonAt) > TAP_SLOP) { omitButton = null; mode = PointerMode.IDLE }
            PointerMode.ROOM_BUTTON -> if (Pt(vx, vy).distanceTo(roomButtonAt) > TAP_SLOP) { roomButton = null; mode = PointerMode.IDLE }
            PointerMode.CONNECT -> extendConnector(content)
            PointerMode.JOINT -> extendJoint(content)
            PointerMode.SLIDE -> extendSlide(content)
            PointerMode.FLOW_TEXT ->
                // A plain drag with the text tool scrolls the document; only a long-pressed
                // drag extends the selection (dragTo returns true to request the pan handoff).
                if (flowText?.dragTo(content, Pt(vx, vy)) == true) beginPan(vx, vy)
            PointerMode.TEXT_DRAG -> extendTextDrag(content)
            PointerMode.PDF_TEXT -> pdfText?.dragTo(Pt(vx, vy))
            else -> Unit
        }
    }

    private fun handlePointerUp(e: MotionEvent) {
        if (mode == PointerMode.RULER_TRANSFORM) {
            // One finger lifted: fall back to a single-finger move with whichever finger remains.
            val up = e.actionIndex
            val remaining = (0 until e.pointerCount).firstOrNull { it != up }
            if (remaining != null) {
                drawingPointerId = e.getPointerId(remaining)
                rulerGrabOffset = ruler.center - Pt(e.getX(remaining).toDouble(), e.getY(remaining).toDouble())
                mode = PointerMode.RULER_MOVE
            } else {
                mode = PointerMode.IDLE
            }
            requestRender()
            return
        }
        if (mode == PointerMode.PINCH && e.pointerCount <= 2) endPinch()
    }

    private fun handleUp(e: MotionEvent) {
        cancelLongPress()
        val idx = e.findPointerIndex(drawingPointerId).coerceAtLeast(0)
        val up = calLive(e.getX(idx).toDouble(), e.getY(idx).toDouble())
        val content = state.viewportToContent(up)
        when (mode) {
            PointerMode.DRAW -> endDraw(e)
            PointerMode.PAN -> {
                mode = PointerMode.IDLE
                val upViewport = up
                val tap = !downStoppedFling && upViewport.distanceTo(panDownViewport) <= TAP_SLOP
                val putAway = pointPick == null && tap && onTap?.invoke(upViewport) == true
                val finger = e.getToolType(idx) == MotionEvent.TOOL_TYPE_FINGER
                if (tap && pointPick != null) {
                    pointPick?.invoke(upViewport)
                    mode = PointerMode.IDLE
                    panMayCommitText = false
                } else if (panMayCommitText) {
                    // Press off the box while editing: only a tap commits (and re-arms the prior tool);
                    // a drag just scrolled with the edit kept live. Either way settle any elastic/glide.
                    panMayCommitText = false
                    when {
                        tap -> {
                            val nextCell = if (finger) tableCellAtContent(content) else null
                            commitTextEdit(restoreTool = true, select = true)
                            if (nextCell != null && editingTableCell == null && state.overscrollY <= 0.0) {
                                startTableCellEditing(nextCell)
                            }
                        }
                        state.overscrollY > 0.0 -> releaseOverscroll()
                        !state.verticalScroll -> endPanPaginated()
                        else -> startPanFling()
                    }
                } else {
                    // A tap ends a PDF text selection and does nothing else.
                    val textCleared = tap && pdfText?.selection != null
                    if (textCleared) pdfText?.clear()
                    // A finger tap (no drag) that didn't just halt a glide, landing off the current
                    // selection, dismisses it — the finger's counterpart to the stylus's empty-tap clear.
                    val cornerHandled = !textCleared && tap && !putAway && finger && state.overscrollY <= 0.0 && tryBookmarkCorner(upViewport)
                    val linkHandled = !textCleared && !cornerHandled && tap && state.overscrollY <= 0.0 && tryLinkTap(content)
                    // Only a finger opens a table cell for typing; a stylus over a cell writes ink.
                    val tableTap = if (tap && finger && !putAway && !textCleared && !cornerHandled && !linkHandled &&
                        state.overscrollY <= 0.0 && editingTableCell == null && e.eventTime - e.downTime < LONG_PRESS_MS
                    ) tableCellAtContent(content) else null
                    if (tap && !putAway && !textCleared && !cornerHandled && !linkHandled && tableTap == null && !hasSelection && e.eventTime - e.downTime < LONG_PRESS_MS) onBareTap?.invoke()
                    when {
                        tableTap != null -> startTableCellEditing(tableTap)
                        textCleared || linkHandled || cornerHandled -> Unit
                        state.overscrollY > 0.0 -> releaseOverscroll()
                        tap && hasSelection && selectionChromeBox()?.contains(content) != true -> clearSelection()
                        !state.verticalScroll -> endPanPaginated()
                        else -> startPanFling()
                    }
                }
            }
            PointerMode.PINCH -> endPinch()
            PointerMode.ERASE -> { endErase(); maybeSwitchBackAfterErase() }
            PointerMode.BAND -> endBand()
            PointerMode.LASSO_DRAW -> endLasso()
            PointerMode.SHOT -> endScreenshot()
            PointerMode.SHOT_RESIZE -> endScreenshotAdjust()
            PointerMode.SHOT_MOVE -> endScreenshotAdjust()
            PointerMode.MOVE -> endMove(content)
            PointerMode.RESIZE -> endResize()
            PointerMode.CROP -> endCrop()
            PointerMode.TABLE_LINE, PointerMode.TABLE_GRIP -> endTableLine()
            PointerMode.TABLE_PICK -> endTablePick()
            PointerMode.TABLE_DRAW -> endTable()
            PointerMode.TRANSFORM -> endTransform()
            PointerMode.VERTEX -> endVertex(e.eventTime)
            PointerMode.POLYGON -> endPolygonTap(content, e.eventTime)
            PointerMode.SHAPE -> endShape()
            PointerMode.TAPE -> endTape()
            PointerMode.ROOM -> endInsertSpace()
            PointerMode.OMIT -> endOmit()
            PointerMode.OMIT_BUTTON -> endOmitButton(Pt(e.getX(idx).toDouble(), e.getY(idx).toDouble()))
            PointerMode.ROOM_BUTTON -> endRoomButton(Pt(e.getX(idx).toDouble(), e.getY(idx).toDouble()))
            PointerMode.CONNECT -> endConnector()
            PointerMode.JOINT -> endJoint(e.eventTime)
            PointerMode.SLIDE -> endSlide()
            PointerMode.FLOW_TEXT -> {
                mode = PointerMode.IDLE
                flowText?.release(content, up, e.eventTime)
            }
            PointerMode.TEXT_DRAG -> endTextDrag(content)
            PointerMode.PDF_TEXT -> {
                mode = PointerMode.IDLE
                // A markup tool tap marks nothing; on a markup it opens that markup's menu.
                val pressAt = markupPressAt
                markupPressAt = null
                pdfText?.release()
                if (pressAt != null && up.distanceTo(pressAt) <= TAP_SLOP) {
                    onTap?.invoke(pressAt)
                    onMarkupTap?.invoke(pressAt, false)
                }
            }
            PointerMode.IDLE -> {
                lockedPressAt?.let { at ->
                    lockedPressAt = null
                    if (up.distanceTo(at) <= TAP_SLOP) {
                        onTap?.invoke(up)
                        pdfText?.clear()
                    }
                }
                dismissPressAt?.let { at ->
                    dismissPressAt = null
                    if (tapCandidate) state.pageIndexAtContent(at)?.let { shapeTap(it, state.toPageSpace(it, at)) }
                }
            }
            PointerMode.RULER_MOVE -> { mode = PointerMode.IDLE; requestRender() }
            PointerMode.RULER_TRANSFORM -> { mode = PointerMode.IDLE; requestRender() }
            PointerMode.RULER_ROTATE -> { mode = PointerMode.IDLE; requestRender() }
            else -> Unit
        }
    }

    /**
     * Offer a finger tap at [content], top layer first: to [onItemLinkTap], to [fingerTapSelect] with
     * the Select tool, to [onMarkupTap], then as a page + page-space point to [onLinkTap].
     */
    /** Offer a finger tap at [content] to [onMarkupTap], then as a page + page-space point to [onLinkTap]. */
    /** Toggles the bookmark of the page whose top-right corner [viewport] lands in; true when one did. */
    private fun tryBookmarkCorner(viewport: Pt): Boolean {
        val toggle = onBookmarkCorner ?: return false
        val dp = state.devicePxPerDp
        for (i in state.drawablePageRange()) {
            val page = pageOnScreen(i) ?: continue
            if (BookmarkCorner.zone(page, dp).contains(viewport)) {
                toggle(i)
                requestRender()
                return true
            }
        }
        return false
    }

    /** Page [i] as it sits on screen, in viewport px. */
    private fun pageOnScreen(i: Int): Rect? {
        val pr = state.pageRects.getOrNull(i) ?: return null
        val a = state.contentToViewport(Pt(pr.left, pr.top))
        val b = state.contentToViewport(Pt(pr.right, pr.bottom))
        return Rect.ltrb(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y))
    }

    /** The accent made to read on the paper under the chrome now: the band's, the lasso's, the selection's or the view's. */
    private fun chromeColor(): Rgba {
        val at = when {
            mode == PointerMode.BAND -> bandRect?.center
            mode == PointerMode.LASSO_DRAW || lassoErasing -> lassoPoints.firstOrNull()
            selection.isNotEmpty() -> selectionChromeBox()?.center
            else -> screenshotRect?.center
        } ?: state.visibleContentRect().center
        return chromeOver(state.pageIndexAtContent(at)?.let { shownPaper(it) } ?: state.palette.desk)
    }

    private fun chromeOver(paper: Rgba): Rgba = ChromeInk.over(paper, state.palette.accent, state.palette.isDark)

    /** The paper page [i] shows: a PDF page's white through the View filter, else the page's own colour. */
    private fun shownPaper(i: Int): Rgba {
        val page = state.document.pages.getOrNull(i) ?: return state.palette.paper
        if (page.pdfPage == null) return state.paperColor(page)
        val white = Rgba(255, 255, 255)
        val m = pdfFilter?.invoke()?.pageMatrix ?: return white
        return PdfColorFilter.apply(m, white)
    }

    /** A ribbon on each bookmarked page in view. */
    private fun drawBookmarkRibbons(r: Renderer) {
        val marks = state.document.bookmarks
        if (marks.isEmpty()) return
        val dp = state.devicePxPerDp
        for (i in state.drawablePageRange()) {
            if (marks.none { it.page == i }) continue
            val ribbon = BookmarkCorner.ribbon(pageOnScreen(i) ?: continue, dp)
            r.fillPolygon(ribbon, chromeOver(shownPaper(i)))
        }
    }

    private fun tryLinkTap(content: Pt): Boolean {
        val pageIndex = state.pageIndexAtContent(content)
        val local = pageIndex?.let { state.toPageSpace(it, content) }
        if (pageIndex != null && local != null) {
            // Math Studio instance icon opens its private workspace.
            if (mathInstanceTapAt(pageIndex, local)) return true
            if (leanAnchorTapAt(pageIndex, local)) return true
            if (browserAnchorTapAt(pageIndex, local)) return true
            // A collapsed sticky's icon (or an expanded one's ×) toggles before anything else.
            if (stickyToggleAt(pageIndex, local)) return true
            // The expanded paper's color dot cycles the paper before links do.
            if (stickyColorTapAt(pageIndex, local)) return true
            // A tape lies over whatever else the tap could reach, so it takes the tap first.
            if (peelTapeAt(pageIndex, local)) return true
            if (onItemLinkTap?.invoke(pageIndex, local) == true) return true
            if (onAudioTap?.invoke(pageIndex, local) == true) return true
            if (onMathAnimTap?.invoke(pageIndex, local) == true) return true
            if (onModel3DTap?.invoke(pageIndex, local) == true) return true
            if (onMermaidTap?.invoke(pageIndex, local) == true) return true
            if (tool == Tool.SELECT && fingerTapSelect(content)) return true
        }
        if (onMarkupTap?.invoke(state.contentToViewport(content), true) == true) return true
        val cb = onLinkTap ?: return false
        if (pageIndex == null || local == null) return false
        return cb(pageIndex, local)
    }

    // --- DRAW ---

    private fun beginDraw(content: Pt, pressure: Double, drawTool: Tool, timeMs: Long, downViewport: Pt) {
        if (layerBlocked()) return
        val pageIndex = state.pageIndexAtContent(content) ?: return
        // A pen press on a Math instance icon opens its studio instead of starting a stroke.
        if (mathInstanceTapAt(pageIndex, state.toPageSpace(pageIndex, content))) return
        if (leanAnchorTapAt(pageIndex, state.toPageSpace(pageIndex, content))) return
        if (browserAnchorTapAt(pageIndex, state.toPageSpace(pageIndex, content))) return
        // A pen press on a collapsed icon expands it (or on an expanded × collapses it)
        // instead of starting a stroke.
        if (stickyToggleAt(pageIndex, state.toPageSpace(pageIndex, content))) return
        // A pen tap on an interactive 3D frame's corner badge opens its viewer instead of inking.
        if (onModel3DTap?.invoke(pageIndex, state.toPageSpace(pageIndex, content)) == true) return
        if (onMermaidTap?.invoke(pageIndex, state.toPageSpace(pageIndex, content)) == true) return
        // Ink starting inside an expanded sticky belongs to the sticky (note-local).
        stickyDrawTarget = null
        stickyDrawPage = -1
        stickyDrawBefore = null
        stickyAt(pageIndex, state.toPageSpace(pageIndex, content))
            ?.takeIf { !it.collapsed && !it.locked && it.rect.contains(state.toPageSpace(pageIndex, content)) }
            ?.let {
                stickyDrawTarget = it
                stickyDrawPage = pageIndex
                stickyDrawBefore = it.ink.map { s -> Stroke(s) }
            }
        // Reaching here with a live selection means the press landed off it (on it the stylus would
        // have grabbed it): dismiss it. A bare tap that only dismissed is dropped in endDraw.
        strokeDismissedSelection = hasSelection
        if (hasSelection) clearSelection()
        // Capture content-px → dp scale now, so the speed pen judges gesture speed in
        // zoom- and density-independent dp regardless of how the stroke is later viewed.
        val speedScale = state.zoom / state.devicePxPerDp
        val cfg = resolvedStrokeConfig(drawTool)
        val straight = drawTool == Tool.HIGHLIGHTER && cfg.straightLine
        val stroke = Stroke(
            drawTool, cfg, speedScale = speedScale, straight = straight,
            smoothScale = smoothScaleFor(state.zoom),
        )
        // Live until pen-up, so lift-time rules (the calligraphy dot swell) can't fire mid-draw.
        stroke.finished = false
        strokeStartTimeMs = timeMs
        // Pen back down: re-solidify the held batch, so a long stroke can't outlive the previous fade.
        if (wandMode && drawTool.isStroke) {
            stopFade()
            fadeAlpha = 1.0
            scheduleFade()
        }
        // Ruler magnet: reset per-stroke engagement, then snap the first sample if it lands in the zone.
        snapEngaged = false
        snapRunStartEdge = null
        snapCurrentEdge = null
        snapPenViewport = null
        val down = state.viewportToContent(magnetize(downViewport))
        val first = state.toPageSpace(pageIndex, down)
        stroke.addSample(Sample(first.x, first.y, pressure)) // first sample: t = 0
        steadier = Stabilizer.forStroke(cfg.stabilize && !straight, cfg.stabilizeTrail, cfg.stabilizeCrossover, speedScale)
        steadier?.start(down.x, down.y, 0.0)
        tracing = measureSteadying()
        if (tracing) steadyTrace.start(down.x, down.y)
        liveStroke = stroke
        strokePageIndex = pageIndex
        mode = PointerMode.DRAW
        // Note-local sticky ink does not sync in v1: keep it off the wire entirely.
        if (drawTool.isStroke && stickyDrawTarget == null) onStrokeStarted?.invoke(pageIndex)
        // Hold-to-shape: ink pens and the highlighter, never on the ruler or under the wand (its ink is ephemeral).
        dwellEligible = detectShapes && drawTool.isStroke && !straight && !snapEngaged && !wandMode
        if (dwellEligible) {
            dwellAnchor = downViewport
            armDwell()
        }
        // Sticky ink uses the same front-buffered pad as page ink; only its clip differs, so the
        // stroke stays paper-local and low-latency without spilling outside the note.
        if (!onyxStroke) frontInk?.wet(stroke, pageIndex, stickyDrawClip(pageIndex))
        maybeBeginJetpackTrail()
        requestRender()
    }

    private fun extendDraw(e: MotionEvent) {
        val idx = e.findPointerIndex(drawingPointerId)
        if (idx < 0) return
        val offX = if (drawingIsCalibrated) stylusOffsetDp.x * state.devicePxPerDp else 0.0
        val offY = if (drawingIsCalibrated) stylusOffsetDp.y * state.devicePxPerDp else 0.0
        for (h in 0 until e.historySize) {
            val hPressure = if (drawingIsStylus) e.getHistoricalPressure(idx, h).toDouble() else 1.0
            addStrokePoint(
                e.getHistoricalX(idx, h).toDouble() + offX,
                e.getHistoricalY(idx, h).toDouble() + offY,
                hPressure,
                e.getHistoricalEventTime(h),
                force = false,
            )
        }
        val cPressure = if (drawingIsStylus) e.getPressure(idx).toDouble() else 1.0
        addStrokePoint(
            e.getX(idx).toDouble() + offX,
            e.getY(idx).toDouble() + offY,
            cPressure,
            e.eventTime,
            force = false,
        )
        if (!onyxStroke) {
            frontInk?.wet(liveStroke, strokePageIndex, stickyDrawClip(strokePageIndex))
            wetJetpackTrail()
        }
        requestRender()
    }

    private fun addStrokePoint(vx: Double, vy: Double, pressure: Double, timeMs: Long, force: Boolean) {
        val stroke = liveStroke ?: return
        val pi = strokePageIndex ?: return
        if (state.pageRects.getOrNull(pi) == null) return
        val vp = magnetize(Pt(vx, vy))
        // Once the ruler grabs the stroke it is a line, so hold-to-shape stays off until pen-up.
        if (dwellEligible && snapEngaged) {
            cancelDwell()
            dwellEligible = false
        }
        val nib = state.viewportToContent(vp)
        var t = (timeMs - strokeStartTimeMs).toDouble()
        // A steadied stroke takes the point the filter has reached and draws on to the nib as a
        // tip; the lift lands the nib itself, at the tip's time, so lifting changes nothing.
        val steady = steadier?.takeIf { !stroke.straight }
        val content = when {
            steady == null -> nib
            force -> {
                if (steady.moved) t = steady.tipTime
                nib
            }
            else -> {
                steady.step(nib.x, nib.y, t)
                Pt(steady.x, steady.y)
            }
        }
        if (tracing && steady != null) steadyTrace.add(nib.x, nib.y, content.x, content.y)
        // Ink starting inside an expanded sticky stays on the note: clamp it to the paper
        // so the live preview never spills onto the page. Committed ink is clipped the
        // same way when it paints, so what the pen shows is what pen-up keeps.
        val stickyTarget = if (stickyDrawTarget != null && pi == stickyDrawPage) stickyDrawTarget else null
        // The pen has walked onto another page: carry the stroke over rather than let it slide
        // under the paper. A straight line is one segment by definition and never hands over.
        // A sticky stroke never hands over: it is clamped to its paper on this page.
        if (!stroke.straight && stickyTarget == null) {
            val onPage = state.pageIndexAtContent(content)
            if (onPage != null && onPage != pi) {
                handOverStroke(stroke, pi, onPage, content, pressure, t)
                if (steady != null && !force) showTip(nib, pressure, steady.tipTime)
                return
            }
        }
        val rawLocal = state.toPageSpace(pi, content)
        val local = if (stickyTarget != null) {
            Pt(
                rawLocal.x.coerceIn(stickyTarget.rect.left, stickyTarget.rect.right),
                rawLocal.y.coerceIn(stickyTarget.rect.top, stickyTarget.rect.bottom),
            )
        } else rawLocal
        if (stroke.straight) {
            // Straight-line mode: the stroke is always pen-down → current point, so the moving
            // endpoint just tracks the pointer (decimation/spacing gates don't apply). It snaps to
            // the configured angle step like a dragged line, unless the ruler is already steering it.
            val end = if (stroke.hasSamples && !ruler.visible) ResizeMath.snapAbout(Pt(stroke.firstX, stroke.firstY), local) else local
            stroke.setStraightEnd(Sample(end.x, end.y, pressure.coerceIn(0.0, 1.0), t))
            if (stickyDrawTarget == null) onStrokeSample?.invoke(pi, end.x, end.y, pressure.coerceIn(0.0, 1.0))
            return
        }
        val hasLast = stroke.hasSamples
        // Decimate by on-screen spacing, not content spacing: the gate is MIN_SAMPLE_DIST
        // viewport px (content px ÷ zoom), capped so it never coarsens past the old 1-content-px
        // floor when zoomed out. A fixed content-px gate discarded ever-finer detail the more you
        // zoomed in, so strokes drawn while zoomed faceted into ~zoom-px chords.
        val gate = (MIN_SAMPLE_DIST / state.zoom).coerceAtMost(MIN_SAMPLE_DIST)
        // Manhattan distance inline: no Sample/Pt boxing on the per-sample hot path.
        val farEnough = !hasLast ||
            kotlin.math.abs(stroke.lastX - local.x) + kotlin.math.abs(stroke.lastY - local.y) >= gate
        if (force || farEnough) {
            val clampedP = pressure.coerceIn(0.0, 1.0)
            stroke.addSample(local.x, local.y, clampedP, t)
            if (stickyDrawTarget == null && stickyTarget == null) onStrokeSample?.invoke(pi, local.x, local.y, clampedP)
        }
        if (steady != null && !force) showTip(nib, pressure, steady.tipTime)
        // Real movement restarts the hold-to-snap clock; staying within the slop lets it mature,
        // so the snap fires only once the pen has actually come to rest. (Sub-slop jitter is ignored
        // even when a sample is decimated out above, so a trembling-but-still pen still triggers.)
        if (dwellEligible && kotlin.math.hypot(vx - dwellAnchor.x, vy - dwellAnchor.y) > SHAPE_DWELL_SLOP) {
            dwellAnchor = Pt(vx, vy)
            armDwell()
        }
    }

    /** Draw the live stroke on to the nib at [content], where its steadied samples have not reached yet. */
    private fun showTip(content: Pt, pressure: Double, t: Double) {
        val stroke = liveStroke ?: return
        val pi = strokePageIndex ?: return
        val local = state.toPageSpace(pi, content)
        stroke.setTip(local.x, local.y, pressure.coerceIn(0.0, 1.0), t)
    }

    /**
     * Display-only predicted nib, used by the on-device motion predictor and by tests. It never
     * adds a sample to the stroke: the tip slot is cleared at lift, so a wrong guess cannot bake
     * into the commit. The step is clamped in viewport space before calibration and page mapping,
     * so a turn or a stop cannot sling the visible tip across the page.
     */
    @VisibleForTesting
    fun showPredictedTip(vx: Double, vy: Double, pressure: Double, timeMs: Long) {
        val stroke = liveStroke ?: return
        if (mode != PointerMode.DRAW || stroke.straight) return
        val pi = strokePageIndex ?: return
        if (!stroke.hasSamples) return
        val lastVp = state.contentToViewport(state.fromPageSpace(pi, Pt(stroke.lastX, stroke.lastY)))
        val dx = vx - lastVp.x
        val dy = vy - lastVp.y
        val dist = sqrt(dx * dx + dy * dy)
        val (cx, cy) = if (dist > PREDICT_MAX_STEP_PX && dist > 0.0) {
            (lastVp.x + dx * PREDICT_MAX_STEP_PX / dist) to (lastVp.y + dy * PREDICT_MAX_STEP_PX / dist)
        } else vx to vy
        val cal = calLive(cx, cy)
        val content = state.viewportToContent(Pt(cal.x, cal.y))
        if (state.pageIndexAtContent(content) != pi) return
        var local = state.toPageSpace(pi, content)
        val sticky = if (stickyDrawTarget != null && pi == stickyDrawPage) stickyDrawTarget else null
        if (sticky != null) {
            local = Pt(
                local.x.coerceIn(sticky.rect.left, sticky.rect.right),
                local.y.coerceIn(sticky.rect.top, sticky.rect.bottom),
            )
        }
        stroke.setTip(local.x, local.y, pressure.coerceIn(0.0, 1.0), (timeMs - strokeStartTimeMs).toDouble())
    }

    /** Test seam: start a draw at page-local [local], without a MotionEvent. */
    @VisibleForTesting
    internal fun beginDrawForTest(pageIndex: Int, local: Pt, pressure: Double, tool: Tool, timeMs: Long): Boolean {
        val content = state.fromPageSpace(pageIndex, local)
        beginDraw(content, pressure, tool, timeMs, state.contentToViewport(content))
        return mode == PointerMode.DRAW
    }

    /** Test seam: feed one drawn sample at page-local [local], without a MotionEvent. */
    @VisibleForTesting
    internal fun addDrawPointForTest(pageIndex: Int, local: Pt, pressure: Double, timeMs: Long, force: Boolean = false) {
        val vp = state.contentToViewport(state.fromPageSpace(pageIndex, local))
        addStrokePoint(vp.x, vp.y, pressure, timeMs, force)
    }

    /** Test seam: fire hold-to-snap for the live stroke without waiting on the looper timer. */
    @VisibleForTesting
    internal fun snapLiveStrokeForTest() {
        dwellEligible = true
        onDwellElapsed()
    }

    /**
     * Hand the stroke under the pen from one page to the next, so a line drawn across a page
     * boundary keeps going instead of disappearing under the paper.
     *
     * The part already drawn is retired onto the page it belongs to, and a fresh segment picks up
     * on the new one carrying the last point across: that bridging sample lands outside the new
     * page and is clipped there, so the ribbon meets the paper's edge rather than starting a
     * blunt millimetre inside it. Everything the crossing files is one undo step (see [endDraw]).
     */
    private fun handOverStroke(
        stroke: Stroke,
        fromPage: Int,
        toPage: Int,
        content: Pt,
        pressure: Double,
        t: Double,
    ) {
        // A stroke long enough to reach the next page is a line, not a held shape.
        cancelDwell()
        dwellEligible = false
        val hadLast = stroke.hasSamples
        val lastX = if (hadLast) stroke.lastX else 0.0
        val lastY = if (hadLast) stroke.lastY else 0.0
        val lastP = if (hadLast) stroke.lastPressure else 0.0
        val lastT = if (hadLast) stroke.lastT else 0.0
        retireCrossedSegment(stroke, fromPage)
        val next = Stroke(
            stroke.tool,
            stroke.config,
            speedScale = stroke.speedScale,
            smoothScale = stroke.smoothScale,
        )
        next.finished = false
        if (hadLast) {
            val bridge = state.toPageSpace(toPage, state.fromPageSpace(fromPage, Pt(lastX, lastY)))
            next.addSample(bridge.x, bridge.y, lastP, lastT)
        }
        val local = state.toPageSpace(toPage, content)
        next.addSample(local.x, local.y, pressure.coerceIn(0.0, 1.0), t)
        liveStroke = next
        strokePageIndex = toPage
        requestRender()
    }

    /** Put a crossed-off segment where it belongs: ephemeral ink waits for its fade, ordinary ink
     *  joins the page it was drawn on and holds its command back for the one composite undo. */
    private fun retireCrossedSegment(stroke: Stroke, pageIndex: Int) {
        stroke.finished = true
        val fading = wandMode && stroke.tool.isStroke
        crossedPieces.add(Triple(stroke, pageIndex, fading))
        if (fading) {
            fadingStrokes.add(FadingStroke(stroke, pageIndex))
            frontInk?.holdFading(stroke)
            return
        }
        crossedSegments.add(fileStroke(stroke, pageIndex))
    }

    /** Speed pen: once the pen lifts, work the widths out across every page the stroke crossed, so no edge steps. */
    private fun stitchCrossedSpeedWidths(last: Stroke) {
        if (crossedPieces.isEmpty() || last.config.speedStrength <= 0.0) return
        val before = crossedPieces.map { it.first.paintBounds() }
        Stroke.stitchSpeedWidths(crossedPieces.map { it.first } + last)
        for ((i, piece) in crossedPieces.withIndex()) {
            val (stroke, pageIndex, fading) = piece
            if (fading || frontInk?.holding(stroke) == true) continue
            val page = state.document.pages.getOrNull(pageIndex) ?: continue
            repairRegion(page, before[i].union(stroke.paintBounds()))
        }
    }

    /** Push this stroke's whole edit — every page it crossed plus [last], if any — as one undo
     *  step. A no-op when the stroke neither crossed a page nor committed anything. */
    private fun pushStrokeEdit(last: Command?) {
        val all = if (last == null) crossedSegments.toList() else crossedSegments + last
        crossedSegments.clear()
        crossedPieces.clear()
        if (all.isEmpty()) return
        history.push(if (all.size == 1) all[0] else CompositeCommand(all))
        onContentChanged()
    }

    /** Add a finished stroke to its page and its cache; returns the command that undoes it. */
    private fun fileStroke(stroke: Stroke, pageIndex: Int): Command {
        simplifyForCommit(stroke)
        val page = state.document.pages[pageIndex]
        // A highlighter kept behind goes under all the ink, just above the fills under the typed text.
        val behind = stroke.isBehindHighlighter()
        val at = addNewItem(page, stroke, behind)
        // The front buffer is still showing this stroke, and drawing it here as well would put two
        // antialiased edges over each other. It goes into the cache once the pad has let go.
        if (frontInk?.hold(stroke, page) != true) state.appendToCache(page, stroke)
        state.document.dirty = true
        onStrokeCommitted?.invoke(pageIndex, stroke)
        return if (behind) InsertItem(page, stroke, at) else AddItem(page, stroke, state.document.layers)
    }

    /** Commit a finished stroke into an expanded sticky's note-local ink. */
    private fun fileStickyStroke(stroke: Stroke, target: StickyNoteItem, pageIndex: Int, before: List<Stroke>) =
        fileStickyStrokes(listOf(stroke), target, pageIndex, before)

    /** Commit one or more finished strokes into an expanded sticky's note-local ink as one edit. */
    private fun fileStickyStrokes(strokes: List<Stroke>, target: StickyNoteItem, pageIndex: Int, before: List<Stroke>) {
        if (strokes.isEmpty()) return
        for (stroke in strokes) simplifyForCommit(stroke)
        // Page-local samples become note-local, clamped to the paper so no run can live
        // on the page outside the note.
        val committed = ShapeInk.noteLocal(strokes, target)
        val page = state.document.pages.getOrNull(pageIndex)
        target.ink.addAll(committed)
        val after = target.ink.map { Stroke(it) }
        history.push(EditStickyInk(target, before, after))
        state.document.dirty = true
        if (page != null) {
            // The front buffer still shows this stroke: hold it out of the cache like a
            // finished page stroke, so the frame never draws it twice. The settle paints
            // the sticky (now holding the ink) over the cache once the pad lets go.
            if (frontInk?.hold(target, page) != true) {
                if (!state.repairRegion(page, target.paintBounds().outset(REPAIR_PAD))) state.invalidatePage(page)
            }
        }
        onContentChanged()
        stickyDrawTarget = null
        stickyDrawBefore = null
    }

    private fun endDraw(e: MotionEvent) {
        // Drop the dwell timer before the final sample so the lift can't re-arm or fire a snap.
        cancelDwell()
        dwellEligible = false
        // A predicted tip must never bake into the commit: the lift's own forced sample
        // lands the nib instead, exactly where the pen is.
        liveStroke?.clearTip()
        val idx = e.findPointerIndex(drawingPointerId).coerceAtLeast(0)
        // The UP batch carries the hand's last samples: replay its history like a MOVE so the
        // committed stroke ends where the pen actually lifted, not where the previous event
        // left it. At high zoom that last stretch is many device pixels wide and clearly visible.
        for (h in 0 until e.historySize) {
            val hp = calLive(
                e.getHistoricalX(idx, h).toDouble(),
                e.getHistoricalY(idx, h).toDouble(),
            )
            addStrokePoint(
                hp.x,
                hp.y,
                if (drawingIsStylus) e.getHistoricalPressure(idx, h).toDouble() else 1.0,
                e.getHistoricalEventTime(h),
                force = false,
            )
        }
        val up = calLive(e.getX(idx).toDouble(), e.getY(idx).toDouble())
        addStrokePoint(
            up.x, up.y,
            if (drawingIsStylus) e.getPressure(idx).toDouble() else 1.0, e.eventTime, force = true,
        )
        // A mid-stroke snap already committed a shape and cleared liveStroke, so this block is
        // skipped and the freehand stroke is intentionally not also committed.
        commitLiveStroke(e.eventTime)
    }

    /**
     * File the live stroke where it belongs: the shared pen-up commit for the touch path
     * ([endDraw]) and the Onyx raw path ([onyxPenUp]). The caller adds the lift's final
     * samples first; this handles snapping, fading, scribble-erase, filing, and the
     * repaint that swaps the preview (touch overlay or Onyx A2 buffer) for committed ink.
     */
    private fun commitLiveStroke(upTimeMs: Long) {
        val stroke = liveStroke
        val pi = strokePageIndex
        if (stroke != null && pi != null && !stroke.isEmpty) {
            // Present the final tail — including the UP samples just added — before the hold
            // freezes the pad. The front buffer would otherwise hold the stroke without its
            // last segment through the whole handover, and the tip would visibly pop in a few
            // frames after the lift instead of already being there. Sticky ink uses the same pad
            // clipped to its paper, exactly as during the drag.
            if (!onyxStroke) frontInk?.wet(stroke, pi, stickyDrawClip(pi))
            if (tracing && !tapCandidate) recordSteadying(stroke)
            // The pen is up: rebuild with lift-time rules on (a dot-sized calligraphy stroke
            // takes the nib's broad face) before the stroke is committed or held for fading.
            stroke.finished = true
            stitchCrossedSpeedWidths(stroke)
            val tapCellAt = if (tapCandidate && upTimeMs - tapDownTime < LONG_PRESS_MS &&
                stickyDrawTarget == null && stroke.tool != Tool.HIGHLIGHTER
            ) tableCellAt(pi, Pt(stroke.xAt(0), stroke.yAt(0))) else null
            // Only a finger tap opens a cell for typing. A stylus tap is handwriting: keep the dot.
            val tapCell = tapCellAt?.takeIf { gestureIsFinger }
            val stylusCellDot = tapCellAt != null && !gestureIsFinger && stroke.tool != Tool.HIGHLIGHTER
            var filedStroke: Pair<Int, Stroke>? = null
            when {
                // A bare tap whose only job was to dismiss the selection: drop the dot it would leave.
                strokeDismissedSelection && tapCandidate && tapCell == null && !stylusCellDot -> {
                    stickyDrawTarget = null
                    stickyDrawBefore = null
                }
                // A bare tap on tape peels it back or covers it again, and leaves no dot.
                tapCandidate && upTimeMs - tapDownTime < LONG_PRESS_MS && peelTapeAt(pi, Pt(stroke.xAt(0), stroke.yAt(0))) -> {
                    stickyDrawTarget = null
                    stickyDrawBefore = null
                }
                // A bare tap on a sticky's color dot cycles the paper, and leaves no dot.
                tapCandidate && upTimeMs - tapDownTime < LONG_PRESS_MS && stickyColorTapAt(pi, Pt(stroke.xAt(0), stroke.yAt(0))) -> {
                    stickyDrawTarget = null
                    stickyDrawBefore = null
                }
                // A finger tap inside a table cell opens it for typing and leaves no dot.
                tapCell != null -> {
                    frontInk?.wet(null, null)
                    stickyDrawTarget = null
                    stickyDrawBefore = null
                    startTableCellEditing(tapCell)
                }
                wandMode && stroke.tool.isStroke -> {
                    // Disappearing ink: held ephemerally, never committed to the model/undo/cache/save.
                    // A stroke drawn mid-fade cancels the fade and re-solidifies the whole held batch.
                    fadingStrokes.add(FadingStroke(stroke, pi))
                    frontInk?.holdFading(stroke)
                    stopFade()
                    fadeAlpha = 1.0
                    scheduleFade()
                    stickyDrawTarget = null
                    stickyDrawBefore = null
                }
                circleSelect(stroke, pi) -> {
                    frontInk?.wet(null, null)
                    stickyDrawTarget = null
                    stickyDrawBefore = null
                }
                scribbleErase(stroke, pi) -> {
                    stickyDrawTarget = null
                    stickyDrawBefore = null
                }
                stickyDrawTarget != null && pi == stickyDrawPage -> {
                    fileStickyStroke(stroke, stickyDrawTarget!!, stickyDrawPage, stickyDrawBefore ?: emptyList())
                }
                else -> {
                    val filed = fileStroke(stroke, pi)
                    filedStroke = pi to stroke
                    pushStrokeEdit(filed)
                }
            }
            // A handwritten stroke finishing inside a table cell feeds the host's debounced
            // cell-ink recognizer; this runs only on pen-up and only when the centre lands in one.
            if (filedStroke != null && stroke.tool != Tool.HIGHLIGHTER) {
                val (page, s) = filedStroke
                val center = s.bounds().center
                if (center.x.isFinite() && center.y.isFinite()) {
                    tableCellAt(page, center)?.let { ref ->
                        if (ref.table.isCellHandwriting(s.bounds(), ref.row, ref.col)) {
                            onTableCellInk?.invoke(page, ref.table, ref.row, ref.col, s)
                        }
                    }
                }
            }
        }
        // Nothing was committed here (a dismissing tap, or ephemeral ink), but a crossing may
        // still have filed segments that need their undo step.
        pushStrokeEdit(null)
        strokeDismissedSelection = false
        liveStroke = null
        strokePageIndex = null
        stickyDrawTarget = null
        stickyDrawBefore = null
        stickyDrawPage = -1
        snapEngaged = false
        snapRunStartEdge = null
        snapCurrentEdge = null
        snapPenViewport = null
        mode = PointerMode.IDLE
        // A mid-stroke snap left a shape selected; now that the gesture is idle, surface its menu.
        if (snappedSelectionPendingMenu) {
            snappedSelectionPendingMenu = false
            refreshSelectionMenu()
        }
        state.liveStrokeEnded()
        requestRender()
        // The model now holds the stroke; the host hides any external wet layer once the
        // canvas has published the frame carrying it, so no refresh drops the ink.
        onLiveStrokeSettled?.invoke()
    }

    // --- Onyx BOOX raw stylus (driven by OnyxPen, see canOnyxTakeOver for the v1 scope) ---

    /**
     * Whether an Onyx raw gesture may take over instead of the MotionEvent path.
     *
     * v1 only takes plain ink/eraser strokes on a bare page: no selection, no ruler, no
     * open text edit handling beyond committing it, reader mode off, and the side button
     * not held (its tool switch is a MotionEvent `buttonState` the raw channel never
     * sees). Anything else returns false and the touch pipeline owns the whole gesture.
     */
    fun canOnyxTakeOver(eraserTip: Boolean): Boolean {
        if (mode != PointerMode.IDLE) return false
        if (readOnly) return false
        if (stylusButtons.held) return false
        if (ruler.visible) return false
        if (hasSelection) return false
        if (connecting) return false
        if (polygonDraft != null) return false
        if (eraserTip) return true
        val t = tool
        return t.isStroke || t == Tool.ERASER
    }

    /**
     * Start an Onyx-owned pen gesture at the view-local point ([vx], [vy]). Returns true
     * when this controller owns the gesture — including down-as-tap outcomes (math icon,
     * sticky toggle) — so the caller must swallow the matching touch events. Strokes
     * accumulate quietly (the SDK's A2 buffer is the live preview); the single
     * [requestRender] lands in [commitLiveStroke] once the pen lifts.
     */
    fun tryOnyxPenDown(vx: Double, vy: Double, pressure: Double, timeMs: Long): Boolean {
        if (!canOnyxTakeOver(eraserTip = false)) return false
        val down = calDown(vx, vy, MotionEvent.TOOL_TYPE_STYLUS)
        val content = state.viewportToContent(down)
        // A fresh touch halts any glide and lands a page turn; the raw path must too.
        stopFling()
        if (pageFlipAnimating) finishPageFlip()
        // A pen landing on a PDF text handle drags the selection; never inks.
        val text = pdfText
        if (text != null && text.press(Pt(down.x, down.y))) return false
        if (connecting && glueHitAt(content) != null) return false
        // Sticky ink is clipped to its paper, which the SDK preview cannot do: ride the
        // ordinary path there instead of spilling A2 ink across the page mid-stroke.
        val pi0 = state.pageIndexAtContent(content)
        if (pi0 != null) {
            val local = state.toPageSpace(pi0, content)
            val sticky = stickyAt(pi0, local)
            if (sticky != null && !sticky.collapsed && !sticky.locked && sticky.rect.contains(local)) {
                return false
            }
        }
        // A press off an open edit commits it first, exactly like the touch path.
        if (editingTableCell != null) {
            commitTextEdit(restoreTool = true)
        } else if (editingText != null || editingLabel != null || editingSticky != null) {
            commitTextEdit(restoreTool = true, select = true)
            val t = tool
            if (!t.isStroke && t != Tool.ERASER) return false
        }
        onyxStroke = true
        gestureIsFinger = false
        onyxDownViewport = Pt(vx, vy)
        tapCandidate = true
        tapDownViewport = Pt(vx, vy)
        tapDownTime = timeMs
        beginDraw(content, pressure.coerceIn(0.0, 1.0), tool, timeMs, down)
        if (mode != PointerMode.DRAW) {
            // The down acted as a tap rather than a stroke; still owned, so the matching
            // touch events must be swallowed rather than re-dispatching the same tap.
            requestRender()
            onyxStroke = false
        }
        return true
    }

    /** Feed one Onyx raw move into the live stroke. No repaint: the A2 buffer shows it. */
    fun onyxPenMove(vx: Double, vy: Double, pressure: Double, timeMs: Long) {
        if (!onyxStroke || mode != PointerMode.DRAW) return
        if (tapCandidate && Pt(vx, vy).distanceTo(onyxDownViewport) > TAP_SLOP) tapCandidate = false
        val cal = calLive(vx, vy)
        addStrokePoint(cal.x, cal.y, pressure, timeMs, force = false)
    }

    /** Lift the Onyx pen: land the nib and file the stroke, or finish a dwell-snapped shape. */
    fun onyxPenUp(vx: Double, vy: Double, pressure: Double, timeMs: Long) {
        if (!onyxStroke) return
        when (mode) {
            PointerMode.DRAW -> {
                cancelDwell()
                dwellEligible = false
                val cal = calLive(vx, vy)
                addStrokePoint(cal.x, cal.y, pressure, timeMs, force = true)
                commitLiveStroke(timeMs)
            }
            PointerMode.SHAPE -> endShape()
            else -> requestRender()
        }
        onyxStroke = false
    }

    /** Start an Onyx-owned erasure with the stylus eraser tip. Live feedback as usual. */
    fun tryOnyxEraseDown(vx: Double, vy: Double): Boolean {
        if (!canOnyxTakeOver(eraserTip = true)) return false
        clearSelection()
        gestureIsFinger = false
        erasingWithFinger = false
        val down = calDown(vx, vy, MotionEvent.TOOL_TYPE_ERASER)
        onyxErasing = true
        beginErase(down.x, down.y)
        return true
    }

    /** Feed one Onyx raw eraser move. */
    fun onyxEraseMove(vx: Double, vy: Double) {
        if (!onyxErasing || mode != PointerMode.ERASE) return
        val cal = calLive(vx, vy)
        eraseAt(cal.x, cal.y)
    }

    /** Lift the eraser tip: commit the erasure like a touch lift. */
    fun onyxEraseUp() {
        if (!onyxErasing) return
        onyxErasing = false
        if (mode == PointerMode.ERASE) {
            endErase()
            maybeSwitchBackAfterErase()
        }
    }

    /** Drop an Onyx-owned gesture without committing (focus lost, view detached). */
    fun onyxAbort() {
        onyxStroke = false
        onyxErasing = false
        if (mode == PointerMode.DRAW || mode == PointerMode.ERASE || mode == PointerMode.SHAPE) {
            abortGesture()
        }
        requestRender()
    }

    /** A2 preview width for the armed tool in device px, for the SDK's live render pass. */
    fun onyxPreviewWidthPx(): Float = previewStrokeWidthPx()

    /** Live ink width in device px: shared by the Onyx A2 preview and any wet layer. */
    fun previewStrokeWidthPx(): Float =
        (configFor(tool).baseWidth * state.zoom * state.devicePxPerDp).toFloat().coerceIn(1f, 64f)

    // --- Standard low-latency ink (Jetpack front-buffered fallback) ---

    /** The live stroke's display tip, or null. Test/diagnostic hook: the tip is transient and never committed. */
    @VisibleForTesting
    fun liveTipSnapshot(): Sample? = liveStroke?.tip

    /** The stroke under the pen and its page, for cast frames; null when nothing is being drawn. */
    fun liveStrokeForCast(): Pair<Int, Stroke>? {
        val stroke = liveStroke ?: return null
        val page = strokePageIndex ?: return null
        return page to stroke
    }

    /** True while the live stroke is visible only on an external front-buffered surface. */
    fun liveStrokeExternallyDrawn(): Boolean = frontInk?.live == true || jetpackWet?.isShowing == true

    /** Page-space clip for a sticky-note live stroke, or null when it is ordinary page ink. */
    fun liveStrokeClipForCast(): Rect? =
        stickyDrawTarget?.takeIf { stickyDrawPage == strokePageIndex }?.rect

    /** Paint of the live stroke for external wet layers: argb, width in device px, alpha, multiply blend. */
    data class LiveStrokePaint(val argb: Int, val widthPx: Float, val alpha: Float, val multiply: Boolean)

    /** Paint of the stroke under the pen, or null when no committable live stroke is down. */
    fun liveStrokePaint(): LiveStrokePaint? {
        val s = liveStroke ?: return null
        if (mode != PointerMode.DRAW || strokePageIndex == null) return null
        val rc = s.renderColor
        return LiveStrokePaint(
            argb = rc.toArgb(),
            widthPx = previewStrokeWidthPx(),
            alpha = (rc.a / 255.0).toFloat(),
            multiply = s.blendMode == BlendMode.MULTIPLY,
        )
    }

    /**
     * Viewport-space polyline of the live stroke (committed samples plus the display
     * tip) for external wet layers, or null when there is nothing drawable: no live
     * stroke, a rotated view (the simple mapping below only covers scroll and zoom),
     * or a lost page.
     */
    fun liveStrokeViewportPolyline(): FloatArray? {
        val s = liveStroke ?: return null
        if (mode != PointerMode.DRAW) return null
        val pi = strokePageIndex ?: return null
        if (state.rotationDeg != 0) return null
        if (state.pageRects.getOrNull(pi) == null) return null
        val out = ArrayList<Float>(s.sampleCount * 2 + 2)
        for (i in 0 until s.sampleCount) {
            val v = state.contentToViewport(state.fromPageSpace(pi, Pt(s.xAt(i), s.yAt(i))))
            out.add(v.x.toFloat())
            out.add(v.y.toFloat())
        }
        s.tip?.let { t ->
            val v = state.contentToViewport(state.fromPageSpace(pi, Pt(t.x, t.y)))
            out.add(v.x.toFloat())
            out.add(v.y.toFloat())
        }
        return out.toFloatArray()
    }

    /**
     * Start the Jetpack front-buffered trail when the GL front-buffer pad can never
     * take this stroke. Both the user preference (front buffering allowed) and the
     * GL pad's state are honored: the GL pad stays primary everywhere it works (or
     * might still take over — this yields to it mid-stroke), and "disable front
     * buffering" in settings turns this trail off too.
     */
    private fun maybeBeginJetpackTrail() {
        if (onyxStroke || mode != PointerMode.DRAW) return
        if (state.rotationDeg != 0) return
        if (frontInk?.isPadAvailable() == true) return
        if (frontInk?.isFrontBufferingAllowed() != true) {
            jetpackWet?.cancelNow()
            return
        }
        val fw = jetpackWet ?: jetpackWetProvider?.invoke()?.also { jetpackWet = it } ?: return
        val paint = liveStrokePaint() ?: run { fw.cancelNow(); return }
        fw.maybeBegin(paint.argb, paint.widthPx, stickyDrawClipViewport())
    }

    /** Page-space clip of the sticky paper being drawn in, or null when drawing on the page itself. */
    private fun stickyDrawClip(pageIndex: Int?): Rect? {
        val sticky = stickyDrawTarget ?: return null
        return if (pageIndex == stickyDrawPage) sticky.rect else null
    }

    /** Viewport-space clip of the sticky paper, for the Jetpack fallback trail. */
    private fun stickyDrawClipViewport(): Rect? {
        val pi = strokePageIndex ?: return null
        val sticky = stickyDrawTarget ?: return null
        if (pi != stickyDrawPage) return null
        val page = state.pageRects.getOrNull(pi) ?: return null
        val local = state.fromPageSpaceRect(pi, sticky.rect)
        val l = maxOf(page.left, local.left)
        val t = maxOf(page.top, local.top)
        val r = minOf(page.right, local.right)
        val b = minOf(page.bottom, local.bottom)
        val tl = state.contentToViewport(Pt(l, t))
        val br = state.contentToViewport(Pt(r, b))
        return Rect(tl.x, tl.y, (br.x - tl.x).coerceAtLeast(0.0), (br.y - tl.y).coerceAtLeast(0.0))
    }

    /** Feed the Jetpack trail this frame's polyline, yielding the moment the GL pad is live. */
    private fun wetJetpackTrail() {
        val fw = jetpackWet ?: return
        if (frontInk?.live == true) {
            // The GL pad took over mid-stroke: hand the preview back to it.
            if (fw.isShowing) fw.cancelNow()
            return
        }
        val poly = liveStrokeViewportPolyline() ?: run { fw.cancelNow(); return }
        fw.wetFrame(poly)
    }

    /** Debug HUD: log what stabilization did to the stroke just lifted, or that it was off. */
    private fun recordSteadying(stroke: Stroke) {
        val cfg = stroke.config
        val effect = if (steadier != null) steadyTrace.measure(stroke.speedScale * SteadyTrace.MM_PER_DP) else null
        steadyReadout.last =
            SteadyReadout.Row(ToolConversions.trailToStrength(cfg.stabilizeTrail), ToolConversions.dpPerSToCrossover(cfg.stabilizeCrossover), effect)
    }

    /** Pen-up sample reduction: like the capture gate, the tolerance is screen-space — viewport
     *  px at the draw zoom (÷ zoom → content px), capped so zoomed-out ink keeps content fidelity.
     *  The stroke's just-built geometry supplies the half-width channel, so pressure/speed width
     *  variation survives the reduction. */
    private fun simplifyForCommit(stroke: Stroke) {
        stroke.freezeSpeedWidths()
        if (StrokeSimplify.enabled && !stroke.straight) {
            val eps = (SIMPLIFY_EPS / state.zoom).coerceAtMost(SIMPLIFY_EPS)
            val keep = StrokeSimplify.simplifyStroke(
                stroke, stroke.geometry().halfWidths, eps,
                stroke.smoothScale, stroke.config.directionStrength,
            )
            if (keep != null) {
                stroke.retainSamples(keep)
                return
            }
        }
        // Nothing was dropped, so the stroke still carries the slack capture doubling left behind.
        stroke.trimToSize()
    }

    private fun armDwell() {
        cancelDwell()
        val r = Runnable { onDwellElapsed() }
        dwellRunnable = r
        handler.postDelayed(r, SHAPE_DWELL_MS)
    }

    private fun cancelDwell() {
        dwellRunnable?.let { handler.removeCallbacks(it) }
        dwellRunnable = null
    }

    /** Fired when the pen has held still: snap the live stroke to a shape if it's a confident match. */
    private fun onDwellElapsed() {
        dwellRunnable = null
        if (!dwellEligible) return
        val stroke = liveStroke ?: return
        val pi = strokePageIndex ?: return
        // A steadied stroke is judged as lifting it now would leave it, out to the nib.
        val path = stroke.tip?.let { stroke.samples + it } ?: stroke.samples
        if (path.size < SHAPE_MIN_SAMPLES) return // not enough yet; the next move re-arms
        val rec = ShapeRecognizer.recognize(path) ?: return // not a shape; the next move re-arms
        commitRecognizedShape(stroke, pi, rec)
    }

    /** Replace the (uncommitted) live stroke with a recognized [ShapeItem], as one undoable add. */
    private fun commitRecognizedShape(stroke: Stroke, pageIndex: Int, rec: RecognizedShape) {
        val page = state.document.pages.getOrNull(pageIndex) ?: return
        val sticky = if (stickyDrawTarget != null && pageIndex == stickyDrawPage) stickyDrawTarget else null
        if (stroke.tool == Tool.HIGHLIGHTER) {
            val traced = HighlighterShape.trace(stroke, rec) ?: return
            if (sticky != null) return commitStickySnapped(listOf(traced), sticky, pageIndex)
            return commitSnapped(stroke, pageIndex, traced)
        }
        val strokeWidth = snappedShapeWidth(stroke)
        val color = stroke.config.rgba // the as-drawn ink colour (not renderColor's alpha-scaled one)
        val dashed = stroke.tool == Tool.DASHED // a dashed pen snaps to a dashed shape
        // A neon pen snaps to a neon shape.
        val shape = rec.toShape(
            color, strokeWidth, shapeConfig.fillFor(rec.kind, color), stroke.config.neon, stroke.config.neonStrength,
            dashed, stroke.config.dashLength, stroke.config.dashGap,
        )
        if (sticky != null) return commitStickySnapped(ShapeInk.trace(shape, stroke), sticky, pageIndex)
        if (rec.kind == ShapeKind.LINE) {
            // Keep the recognized line live until lift, using the shape tool's endpoint drag.
            // Its ink style and starting point come from the stroke, not the selected shape preset.
            pendingShape = shape
            shapeAnchor = shape.start
            shapeAspect = null
            shapePageIndex = pageIndex
            liveStroke = null
            strokePageIndex = null
            strokeDismissedSelection = false
            dwellEligible = false
            cancelDwell()
            frontInk?.wet(null, null)
            mode = PointerMode.SHAPE
            onHaptic()
            requestRender()
            return
        }
        commitSnapped(stroke, pageIndex, shape)
    }

    /** File a snapped shape's traced ink into the sticky note the stroke started in. */
    private fun commitStickySnapped(strokes: List<Stroke>, target: StickyNoteItem, pageIndex: Int) {
        if (strokes.isEmpty()) return
        fileStickyStrokes(strokes, target, pageIndex, stickyDrawBefore ?: target.ink.map { Stroke(it) })
        // The stroke was never added to the page, so dropping it makes the live preview vanish
        // the instant it snaps; the eventual pen-up then commits nothing.
        liveStroke = null
        strokePageIndex = null
        strokeDismissedSelection = false
        dwellEligible = false
        cancelDwell()
        stickyDrawPage = -1
        stickyDrawTarget = null
        stickyDrawBefore = null
        frontInk?.wet(null, null)
        onHaptic()
        requestRender()
    }

    /** Swap the live [stroke] for [item], as one undoable add, and select it. */
    private fun commitSnapped(stroke: Stroke, pageIndex: Int, item: CanvasItem) {
        val page = state.document.pages.getOrNull(pageIndex) ?: return
        addNewItem(page, item)
        state.appendToCache(page, item)
        history.push(AddItem(page, item, state.document.layers))
        state.document.dirty = true
        (item as? ShapeItem)?.let { onShapeCommitted?.invoke(pageIndex, it) }
        // The stroke was never added to the page, so clearing liveStroke makes the live ink preview
        // vanish the instant it snaps; the eventual pen-up in endDraw then commits nothing.
        liveStroke = null
        dwellEligible = false
        cancelDwell()
        // Auto-select the new shape so it can be resized right away. The menu only shows once the
        // gesture settles, so flag it for the pen lift (endDraw) rather than mid-stroke here.
        setSelection(listOf(Selected(pageIndex, item)))
        snappedSelectionPendingMenu = true
        onContentChanged()
        onHaptic()
        requestRender()
    }

    /** Circle to select: a pen loop around something selects what it holds, and the loop never lands as ink. */
    private fun circleSelect(stroke: Stroke, pageIndex: Int): Boolean {
        if (!configFor(Tool.LASSO).circleLasso || !stroke.tool.isStroke || stroke.tool == Tool.HIGHLIGHTER) return false
        if (crossedSegments.isNotEmpty()) return false // it ran across a page edge
        val page = state.document.pages.getOrNull(pageIndex) ?: return false
        val dpPerUnit = state.zoom / state.devicePxPerDp
        val ring = CircleLasso.loop(List(stroke.sampleCount) { Pt(stroke.xAt(it), stroke.yAt(it)) }, dpPerUnit) ?: return false
        val members = SelectionMath.lassoMembers(
            page.items, ring, configFor(Tool.LASSO).selectWholeItems, configFor(Tool.SELECT).selectKinds,
        )
        if (members.isEmpty()) return false
        setSelection(members.map { Selected(pageIndex, it) })
        // The selection menu waits until commitLiveStroke has returned the mode to IDLE.
        snappedSelectionPendingMenu = true
        return true
    }

    /**
     * Scribble to erase: when [stroke] reads as a scribble over ink, take that ink off instead of
     * filing the scribble. The undo stack gets the scribble and then its erase, so one undo says
     * "that was not an erase" and gives both back. False when the stroke stays ink.
     */
    private fun scribbleErase(stroke: Stroke, pageIndex: Int): Boolean {
        val eraser = configFor(Tool.ERASER)
        if (!eraser.scribbleErase || !stroke.tool.isStroke || stroke.tool == Tool.HIGHLIGHTER) return false
        if (crossedSegments.isNotEmpty()) return false // it ran across a page edge
        val page = state.document.pages.getOrNull(pageIndex) ?: return false
        val dpPerUnit = state.zoom / state.devicePxPerDp
        val path = List(stroke.sampleCount) { Pt(stroke.xAt(it), stroke.yAt(it)) }
        val passes = Scribble.passes(path, dpPerUnit) ?: return false
        val radius = stroke.config.baseWidth / 2.0 + Scribble.TOUCH_DP / dpPerUnit
        val reach = Rect.bounding(path).outset(radius)
        val candidates = ArrayList<Any>()
        val eraseLayers = state.document.layers
        page.items.filterTo(candidates) { eraseLayers.editable(it) && it.omittedBy == 0 && EraseRule.erasable(it, eraser.erasableKinds) && it.cullBounds().intersects(reach) }
        if (eraser.eraseMarkups) candidates.addAll(page.markups)
        val ptPerPx = 72.0 / state.document.dpi
        // A scribble is ink, so it takes only lines, never a fill.
        val taken = Scribble.taken(passes, radius, candidates) { c, x, y, r ->
            when (c) {
                is CanvasItem -> EraseRule.touchesLine(c, x, y, r)
                is TextMarkup -> page.sourcePoint(Pt(x, y))?.let { at -> MarkupPainter.touches(c, at.x * ptPerPx, at.y * ptPerPx, r * ptPerPx) } == true
                else -> false
            }
        }
        if (taken.isEmpty()) return false
        simplifyForCommit(stroke)
        val order = java.util.IdentityHashMap<CanvasItem, Int>(page.items.size * 2 + 1)
        for (i in page.items.indices) order[page.items[i]] = i
        val items = taken.filterIsInstance<CanvasItem>().sortedBy { order[it] ?: Int.MAX_VALUE }
        var dirty: Rect? = null
        for (item in items) {
            page.items.remove(item)
            val b = item.paintBounds()
            dirty = dirty?.union(b) ?: b
        }
        dirty?.let { if (!state.repairRegion(page, it.outset(REPAIR_PAD))) state.invalidatePage(page) }
        // The scribble rides with the erase, so undoing it comes back on top of the ink, as drawn.
        val cmds = ArrayList<Command>()
        cmds += EraseItems(items.map { page to it } + (page to stroke))
        val marks = taken.filterIsInstance<TextMarkup>()
        for (m in marks) cmds += RemoveMarkup(page, m).also { it.redo() }
        if (marks.isNotEmpty()) {
            state.rebakeBackground(page, emptyList())
            onMarkupsErased?.invoke(state.document.pages.indexOf(page), marks.map { it.id })
        }
        history.push(AddItem(page, stroke))
        history.push(cmds.singleOrNull() ?: CompositeCommand(cmds))
        state.document.dirty = true
        onContentChanged()
        onHaptic()
        return true
    }

    // --- ERASE ---

    // SCALE off: hold the eraser at a constant on-screen size by shrinking its content-space
    // radius as you zoom in (both the hit-test and the cursor circle derive from this).
    private fun eraserRadius(): Double {
        val cfg = configFor(Tool.ERASER)
        val grow = if (cfg.dynamicErase) eraserSpeed.factor else 1.0
        return grow * if (cfg.scale) cfg.baseWidth else cfg.baseWidth / state.zoom
    }

    private val eraserSpeed = EraserSpeed()

    /** Lazily built per-page spatial grid used during an eraser drag. */
    private class EraseGrid(val items: List<CanvasItem>, private val cell: Double = 256.0) {
        private val cells = HashMap<Long, ArrayList<CanvasItem>>()

        private fun key(cx: Int, cy: Int): Long = (cx.toLong() shl 32) xor (cy.toLong() and 0xffffffffL)
        private fun cellIndex(v: Double): Int = kotlin.math.floor(v / cell).toInt()

        init {
            for (item in items) {
                if (item.omittedBy != 0) continue
                // cullBounds() is a conservative superset that never forces StrokeEngine geometry
                // construction; the erase hit tests still use the exact ribbon afterwards.
                val b = item.cullBounds()
                val x0 = cellIndex(b.left)
                val x1 = cellIndex(b.right)
                val y0 = cellIndex(b.top)
                val y1 = cellIndex(b.bottom)
                for (cy in y0..y1) for (cx in x0..x1) {
                    cells.getOrPut(key(cx, cy)) { ArrayList() }.add(item)
                }
            }
        }

        fun query(box: Rect): List<CanvasItem> {
            val x0 = cellIndex(box.left)
            val x1 = cellIndex(box.right)
            val y0 = cellIndex(box.top)
            val y1 = cellIndex(box.bottom)
            var out: ArrayList<CanvasItem>? = null
            var seen: java.util.IdentityHashMap<CanvasItem, Boolean>? = null
            for (cy in y0..y1) for (cx in x0..x1) {
                val bucket = cells[key(cx, cy)] ?: continue
                for (item in bucket) {
                    val s = seen ?: java.util.IdentityHashMap<CanvasItem, Boolean>().also { seen = it }
                    if (s.put(item, true) != null) continue
                    if (item.cullBounds().intersects(box)) {
                        (out ?: ArrayList<CanvasItem>().also { out = it }).add(item)
                    }
                }
            }
            return out ?: emptyList()
        }
    }

    private val eraseGrids = HashMap<Page, EraseGrid>()

    private fun eraseGrid(page: Page): EraseGrid = eraseGrids.getOrPut(page) { EraseGrid(page.items) }

    private fun eraseCandidates(page: Page, cx: Double, cy: Double, radius: Double): List<CanvasItem> =
        eraseGrid(page).query(Rect(cx - radius, cy - radius, radius * 2, radius * 2))

    private val pendingRepairs = LinkedHashMap<Page, Rect>()
    private var repairFlushPosted = false

    /** Coalesce eraser cache repairs: one unioned repair per page on the next main-loop turn. */
    private fun queueRepair(page: Page, rect: Rect) {
        pendingRepairs[page] = pendingRepairs[page]?.union(rect) ?: rect
        if (repairFlushPosted) return
        repairFlushPosted = true
        state.postToMain {
            repairFlushPosted = false
            if (pendingRepairs.isEmpty()) return@postToMain
            val work = ArrayList(pendingRepairs.entries)
            pendingRepairs.clear()
            for ((p, r) in work) {
                if (!state.repairRegion(p, r)) state.invalidatePage(p)
            }
        }
    }

    private fun areaErase(): Boolean = configFor(Tool.ERASER).eraseMode == EraseMode.AREA

    private fun beginErase(vx: Double, vy: Double) {
        eraseRemovals.clear()
        eraseSnapshots.clear()
        eraseMarkups.clear()
        eraseUnfilled.clear()
        eraseStickySnapshots.clear()
        eraseGrids.clear()
        mode = PointerMode.ERASE
        lassoErasing = configFor(Tool.ERASER).eraseMode == EraseMode.LASSO
        if (lassoErasing) lassoPoints.clear()
        eraserSpeed.reset()
        eraseAt(vx, vy)
    }

    private fun eraseAt(vx: Double, vy: Double) {
        val content = state.viewportToContent(Pt(vx, vy))
        if (lassoErasing) return extendLasso(content)
        eraserCursor = Pt(vx, vy)
        eraserSpeed.move(Pt(vx, vy) / state.devicePxPerDp, System.nanoTime())
        val radius = eraserRadius()
        val eraserBox = Rect(content.x - radius, content.y - radius, radius * 2, radius * 2)
        val area = areaErase()
        val kinds = configFor(Tool.ERASER).erasableKinds
        var changed = false
        val drawable = state.drawablePageRange()
        for (pi in state.document.pages.indices) {
            if (pi !in drawable) continue // a hidden paginated neighbour can't be erased
            val pr = state.pageRects.getOrNull(pi) ?: continue
            if (!pr.intersects(eraserBox)) continue // skip pages the eraser isn't over
            val page = state.document.pages[pi]
            val local = state.toPageSpace(pi, content)
            val cx = local.x
            val cy = local.y
            // Note-local ink of expanded stickies erases before page ink does.
            val stickyDirty = eraseStickyInk(page, cx, cy, radius, kinds)
            if (stickyDirty != null) {
                queueRepair(page, stickyDirty.outset(REPAIR_PAD))
                changed = true
            }
            val dirty = if (area) eraseAreaFromPage(page, cx, cy, radius, kinds)
            else eraseStrokesFromPage(page, cx, cy, radius, kinds)
            if (dirty != null) {
                // Repaint only the erased area in place; fall back to a full
                // rebuild only when the page has no live cache yet.
                queueRepair(page, dirty.outset(REPAIR_PAD))
                changed = true
            }
            if (eraseMarkupsFromPage(page, cx, cy, radius)) changed = true
        }
        if (changed) onContentChanged()
        requestRender()
    }

    /** Takes off [page]'s text markups the eraser circle touches, when the eraser is set to; true if any. */
    private fun eraseMarkupsFromPage(page: Page, cx: Double, cy: Double, radius: Double): Boolean {
        if (page.markups.isEmpty() || !configFor(Tool.ERASER).eraseMarkups) return false
        val ptPerPx = 72.0 / state.document.dpi
        // Markups lie on the page as it was before room was inserted; the eraser in room touches none.
        val at = page.sourcePoint(Pt(cx, cy)) ?: return false
        val hit = page.markups.filter { MarkupPainter.touches(it, at.x * ptPerPx, at.y * ptPerPx, radius * ptPerPx) }
        if (hit.isEmpty()) return false
        for (m in hit) eraseMarkups += RemoveMarkup(page, m).also { it.redo() }
        onMarkupsErased?.invoke(state.document.pages.indexOf(page), hit.map { it.id })
        state.rebakeBackground(page, emptyList())
        return true
    }

    /** STROKE mode: remove every item of [kinds] the eraser circle touches, and every fill it
     *  touches at all. Returns the repaint region, or null if nothing changed. */
    private fun eraseStrokesFromPage(page: Page, cx: Double, cy: Double, radius: Double, kinds: Set<SelectKind>): Rect? {
        var dirty = unfillOnPage(page, cx, cy, radius, kinds)
        val layers = state.document.layers
        val toRemove = eraseCandidates(page, cx, cy, radius).filter {
            layers.editable(it) && it.omittedBy == 0 && EraseRule.takes(it, cx, cy, radius, kinds)
        }
        if (toRemove.isEmpty()) return dirty
        for (item in toRemove) {
            if (!page.items.remove(item)) continue
            eraseRemovals.add(page to item)
            val b = item.paintBounds()
            dirty = dirty?.union(b) ?: b
        }
        eraseGrids.remove(page)
        return dirty
    }

    /** AREA mode: replace each touched stroke or shape with the fragments that survive the eraser
     *  circle, spliced in at the original's z-position. Anything else of [kinds] goes whole. Returns
     *  the repaint region, or null if nothing changed. */
    private fun eraseAreaFromPage(page: Page, cx: Double, cy: Double, radius: Double, kinds: Set<SelectKind>): Rect? {
        var dirty = unfillOnPage(page, cx, cy, radius, kinds)
        val candidates = eraseCandidates(page, cx, cy, radius)
        var mutated = false
        for (item in candidates) {
            val frags: List<CanvasItem>? = if (!state.document.layers.editable(item) || item.omittedBy != 0 || !EraseRule.erasable(item, kinds)) {
                null
            } else if (EraseRule.whole(item)) {
                // Only lines are cut: whatever the eraser touches of anything else, it takes whole.
                if (EraseRule.takes(item, cx, cy, radius, kinds)) emptyList() else null
            } else {
                when (item) {
                    is Stroke -> item.erasedBy(cx, cy, radius)
                    // A cut shape's label stays behind as a text box.
                    is ShapeItem -> item.erasedBy(cx, cy, radius)?.let { it + listOfNotNull(item.labelAsTextBox()) }
                    // So does a cut connector's; its glue goes with it.
                    is ConnectorItem -> item.erasedBy(cx, cy, radius)?.let { it + listOfNotNull(item.labelAsTextBox()) }
                    else -> null
                }
            }
            if (frags == null) continue
            var i = 0
            while (i < page.items.size && page.items[i] !== item) i++
            if (i >= page.items.size) continue
            // Snapshot the page's items on first contact this gesture, before mutating it.
            if (!eraseSnapshots.containsKey(page)) eraseSnapshots[page] = page.items.toList()
            for (f in frags) {
                f.sync = item.sync // pieces were written when the whole was
                f.group = item.group
                f.layer = item.layer
            }
            val b = frags.fold(item.paintBounds()) { acc, f -> acc.union(f.paintBounds()) }
            dirty = dirty?.union(b) ?: b
            page.items.removeAt(i)
            page.items.addAll(i, frags)
            mutated = true
        }
        if (mutated) eraseGrids.remove(page)
        return dirty
    }

    /** Take the fill alone off the filled shapes the eraser touches inside but not on their outline; the repaint region, or null. */
    private fun unfillOnPage(page: Page, cx: Double, cy: Double, radius: Double, kinds: Set<SelectKind>): Rect? {
        var dirty: Rect? = null
        for (item in eraseCandidates(page, cx, cy, radius)) {
            if (!state.document.layers.editable(item) || item.omittedBy != 0 || !EraseRule.takesFill(item, cx, cy, radius, kinds)) continue
            val shape = item as ShapeItem
            eraseUnfilled += RefillShapes.Entry(shape, shape.fillRgba, null)
            shape.fillRgba = null
            val b = shape.paintBounds()
            dirty = dirty?.union(b) ?: b
        }
        return dirty
    }

    /** Commits the erase as one undo step; true when it took anything. */
    private fun endErase(): Boolean {
        eraserSpeed.reset()
        if (lassoErasing) return endLassoErase()
        val cmds = ArrayList<Command>()
        // A fill came off before any cut or removal of its shape, so it goes back after them.
        if (eraseUnfilled.isNotEmpty()) cmds += RefillShapes(eraseUnfilled.toList())
        if (areaErase()) {
            // One drag may split/trim many strokes across pages; commit each touched page's
            // net before/after as one undo step.
            val areaChanged = eraseSnapshots.mapNotNull { (page, before) ->
                val after = page.items.toList()
                if (after != before) {
                    emitAreaReplacements(page, before)
                    ReplacePageItems(page, before, after)
                } else null
            }
            areaChanged.mapNotNullTo(cmds) { it }
        } else if (eraseRemovals.isNotEmpty()) {
            cmds += EraseItems(eraseRemovals.toList())
            val erased = eraseRemovals.mapNotNull { (page, item) -> (item as? Stroke)?.let { page to it } }
            for ((page, strokes) in erased.groupBy({ it.first }, { it.second })) {
                if (strokes.isNotEmpty()) onStrokesErased?.invoke(state.document.pages.indexOf(page), strokes)
            }
        }
        // Sticky note-local ink erased this gesture, one entry per note.
        for ((item, before) in eraseStickySnapshots) {
            val after = item.ink.map { Stroke(it) }
            cmds += EditStickyInk(item, before, after)
        }
        cmds += eraseMarkups
        if (cmds.isNotEmpty()) {
            history.push(cmds.singleOrNull() ?: CompositeCommand(cmds))
            state.document.dirty = true
            onContentChanged()
        }
        eraseRemovals.clear()
        eraseSnapshots.clear()
        eraseMarkups.clear()
        eraseUnfilled.clear()
        eraseStickySnapshots.clear()
        eraseGrids.clear()
        eraserCursor = null
        mode = PointerMode.IDLE
        requestRender()
        return cmds.isNotEmpty()
    }

    // --- LASSO ERASE ---

    private fun endLassoErase(): Boolean {
        lassoErasing = false
        mode = PointerMode.IDLE
        var took = false
        if (lassoPoints.size >= 3) {
            val drawable = state.drawablePageRange()
            val kinds = configFor(Tool.ERASER).erasableKinds
            val members = SelectionMath.lassoMembers(state.document.pages, state.pageRects, lassoPoints, configFor(Tool.LASSO).selectWholeItems, kinds) { i, p ->
                state.toPageSpace(i, p)
            }.filter { it.pageIndex in drawable && state.document.layers.editable(it.item) && EraseRule.erasable(it.item, kinds) }
            val markups = lassoEraseMarkups(drawable)
            took = members.isNotEmpty() || markups.isNotEmpty()
            if (members.isNotEmpty()) {
                setSelection(members)
                deleteSelection(markups)
            } else if (markups.isNotEmpty()) {
                history.push(markups.singleOrNull() ?: CompositeCommand(markups))
                state.document.dirty = true
                onContentChanged()
            }
        }
        lassoPoints.clear()
        eraserCursor = null
        requestRender()
        return took
    }

    /** Takes off the text markups with a corner inside the lasso, when the eraser is set to. */
    private fun lassoEraseMarkups(drawable: IntRange): List<RemoveMarkup> {
        if (!configFor(Tool.ERASER).eraseMarkups) return emptyList()
        val pxPerPt = state.document.dpi / 72.0
        val removed = ArrayList<RemoveMarkup>()
        for (pi in drawable) {
            val page = state.document.pages.getOrNull(pi) ?: continue
            if (page.markups.isEmpty()) continue
            val ring = lassoPoints.map { state.toPageSpace(pi, it) }
            val hit = page.markups.filter { m ->
                m.quads.any { q -> MarkupPainter.corners(q).any { c -> Geometry.pointInPolygon(ring, page.displayPoint(Pt(c.x * pxPerPt, c.y * pxPerPt))) } }
            }
            if (hit.isEmpty()) continue
            for (m in hit) removed += RemoveMarkup(page, m).also { it.redo() }
            onMarkupsErased?.invoke(pi, hit.map { it.id })
            state.rebakeBackground(page, emptyList())
        }
        return removed
    }

    /**
     * "Switch back after erasing": once a toolbar-eraser drag lifts, re-arm whatever tool was active
     * before the eraser. Only when the armed tool is the eraser, so a stylus-tip or side-button
     * erase, which never changed the armed tool, is left alone.
     */
    private fun maybeSwitchBackAfterErase() {
        if (tool != Tool.ERASER || !configFor(Tool.ERASER).switchBackAfterErase) return
        toolBeforeEraser?.let { setTool(it) }
    }

    /**
     * "Switch back after a selection action": once a select-tool action (move, resize, or a menu
     * op like delete/cut/copy/duplicate) completes, re-arm the pen/highlighter that was active
     * before the select tool. Only when the armed tool is the select tool and the remembered tool
     * is a stroke tool; a long-press temporary grab is left to its own restore on deselect.
     */
    private fun maybeSwitchBackAfterSelect() {
        if (longPressPrevTool != null) return
        if (tool !in Tool.SELECTIONS || !configFor(tool).switchBackAfterSelect) return
        val back = toolBeforeSelect ?: return
        if (back.isStroke) setTool(back)
    }

    // --- SELECT / BAND ---

    /** The single selected line/arrow or straight tape whose two ends are its own resize handles, or
     *  null. Every other selection (single non-line, multi, mixed) uses the generic box handles. */
    private fun singleEndpointShape(): Selected? {
        val sel = selection.singleOrNull() ?: return null
        val item = sel.item
        return if ((item is ShapeItem && item.shape.isEndpointShape) || (item is TapeItem && item.mode == TapeMode.STRAIGHT)) sel else null
    }

    /** The lone selected rectangle of tape, whose box is its own turned frame and whose corners move freely. */
    private fun loneTapeBox(): TapeItem? = (selection.singleOrNull()?.item as? TapeItem)?.takeIf { it.mode == TapeMode.RECTANGLE }

    /** Resize handles for the current selection in content space: a single line/arrow's two
     *  endpoint handles, else the handles of the oriented selection box (corners only for a lone
     *  shape that keeps its aspect). */
    private fun selectionResizeHandles(): List<ResizeHandle> {
        if (singleSelectedTable() != null) return emptyList()
        // A collapsed sticky is a fixed-size icon: no resize handles until expanded.
        if ((selection.singleOrNull()?.item as? StickyNoteItem)?.collapsed == true) return emptyList()
        val endpoint = singleEndpointShape()
        if (endpoint != null) return endpointHandles(endpoint)
        val all = selectionChromeBox()?.let { ResizeMath.obbHandles(it) } ?: return emptyList()
        // A pill scales by its corners and lengthens by its sides; nothing stretches it upright.
        // Nor does a text box have a height to drag: its text decides that.
        if (selection.all { it.item is AudioItem } || selection.all { it.item is TextItem }) return all.filter { it.id != HandleId.T && it.id != HandleId.B }
        val square = (selection.singleOrNull()?.item as? ShapeItem)?.shape?.keepsAspect == true
        val link = selection.singleOrNull()?.item is NoteLinkItem
        return if (square || link || loneTapeBox() != null) all.filter { it.id in CORNER_HANDLES } else all
    }

    /** The lone selected connector, whose chrome is its own handles rather than a box. */
    private fun loneConnector(): Selected? = selection.singleOrNull()?.takeIf { it.item is ConnectorItem }

    /** Whether content point [content] lands on the lone connector: a handle, its line or its label. */
    private fun grabsConnector(sel: Selected, content: Pt): Boolean {
        if (state.pageRects.getOrNull(sel.pageIndex) == null) return false
        val c = sel.item as ConnectorItem
        val local = state.toPageSpace(sel.pageIndex, content)
        return ConnectorEdit.grab(c, local, dotReach()) != null || c.touches(local, OUTLINE_GRAB / state.zoom)
    }

    /** The lone selected shape that shows its own frame, or null. */
    private fun framedShape(): Selected? =
        selection.singleOrNull()?.takeIf { (it.item as? ShapeItem)?.frameObb() != null }

    /** The lone selected shape whose point dots can be grabbed: framed, or a line or arrow. */
    private fun pointShape(): Selected? = selection.singleOrNull()?.takeIf { it.item is ShapeItem }

    /**
     * How far the chrome sits outside [selObb]: nothing for a group, whose box already wraps the
     * ink, but a lone shape's frame gets its outline's reach plus a fixed on-screen gap, so the box
     * corners clear the shape's own corners and their dots.
     */
    private fun selectionChromeMargin(): Double {
        val shape = framedShape()?.item as? ShapeItem ?: return 0.0
        return shape.framePad + com.xnotes.core.infinite.OverlayTessellator.FRAME_MARGIN_PX / state.zoom
    }

    /** The box the chrome draws and grabs by: [selObb] pushed out by [selectionChromeMargin]. */
    private fun selectionChromeBox(): Obb? = if (loneConnector() != null) null else selObb?.grow(selectionChromeMargin())

    /** The four corners of [b], rounded when a corner radius is given, as a closed outline. */
    private fun boxFrame(b: Rect, corner: Double = 0.0): List<Pt> {
        val radius = corner.coerceIn(0.0, minOf(b.w, b.h) / 2.0)
        return if (radius <= 0.0) listOf(Pt(b.left, b.top), Pt(b.right, b.top), Pt(b.right, b.bottom), Pt(b.left, b.bottom))
        else TextItem.roundedRect(b, radius)
    }

    private fun boxFramePen(): Pen = chromePen(1.3)

    /** A line/arrow's or a strip of tape's two end handles, mapped from page space into content space. */
    private fun endpointHandles(sel: Selected): List<ResizeHandle> {
        val (start, end) = when (val item = sel.item) {
            is ShapeItem -> item.start to item.end
            is TapeItem -> item.shape.points[0] to item.shape.points[1]
            else -> return emptyList()
        }
        if (state.pageRects.getOrNull(sel.pageIndex) == null) return emptyList()
        return listOf(
            ResizeHandle(HandleId.START, state.fromPageSpace(sel.pageIndex, start)),
            ResizeHandle(HandleId.END, state.fromPageSpace(sel.pageIndex, end)),
        )
    }

    /** The move grip under a selection too small to grab by its body, in content space, or null. */
    private fun selectionMoveGrip(): Pt? {
        val obb = selectionChromeBox() ?: return null
        return ResizeMath.obbMoveGrip(obb, state.zoom, ROTATE_ARM / state.zoom)
    }

    /** Strokes, shapes, connectors and images rotate; text doesn't. A mixed selection rotates only
     *  when every member is rotatable. */
    private fun selectionIsRotatable(): Boolean =
        selection.isNotEmpty() && selection.all { it.item is Stroke || it.item is ShapeItem || it.item is ConnectorItem || it.item is ImageItem || it.item is TapeItem }

    /** Rotate-grip centre (content space, no move offset), out past the oriented box's top edge, or
     *  null when the selection can't rotate or is a single line/arrow (reoriented by an endpoint). */
    private fun selectionRotatePoint(): Pt? {
        if (!selectionIsRotatable() || singleEndpointShape() != null) return null
        val obb = selectionChromeBox() ?: return null
        return ResizeMath.obbRotateGrip(obb, ROTATE_ARM / state.zoom)
    }

    /** True when [content] lands on the active selection — a resize or rotate handle, or inside the
     *  oriented box. Lets a finger grab the selection even when finger-draw is off (off the
     *  selection the finger still pans). */
    private fun fingerHitsSelection(content: Pt): Boolean {
        if (selection.isEmpty()) return false
        loneConnector()?.let { return grabsConnector(it, content) }
        val tol = HANDLE_HIT / state.zoom
        selectionRotatePoint()?.let { if (it.distanceTo(content) <= tol) return true }
        selectionMoveGrip()?.let { if (it.distanceTo(content) <= tol) return true }
        if (tableChromeHit(content)) return true
        if (ResizeMath.hitHandle(selectionResizeHandles(), content, tol) != null) return true
        // A dot can sit outside the box: a knob out on a callout's tail, a thin line's middle.
        pointShape()?.let { sel ->
            if (state.pageRects.getOrNull(sel.pageIndex) != null) {
                if ((sel.item as ShapeItem).dotNear(state.toPageSpace(sel.pageIndex, content), dotReach())) return true
            }
        }
        return selectionChromeBox()?.contains(content) == true
    }

    /**
     * Whether a drawing tool's press at [content] grabs the selection instead of drawing. A lone
     * shape is grabbed only by its handles, its dots, its outline or its fill: inside an unfilled
     * one, or anywhere else in its box, a pen writes and the Shape tool dismisses. Any other
     * selection is grabbed anywhere in its box, as a finger grabs everything.
     */
    private fun drawingGrabsSelection(content: Pt): Boolean {
        loneConnector()?.let { return grabsConnector(it, content) }
        // Ink is written directly on a selected table's cells; the table moves/resizes by its
        // handles/finger instead, so a pen landing inside a cell never steals the stroke.
        if (selection.singleOrNull()?.item is TableItem) return false
        val lone = pointShape() ?: return fingerHitsSelection(content)
        if (state.pageRects.getOrNull(lone.pageIndex) == null) return false
        val tol = HANDLE_HIT / state.zoom
        selectionRotatePoint()?.let { if (it.distanceTo(content) <= tol) return true }
        if (ResizeMath.hitHandle(selectionResizeHandles(), content, tol) != null) return true
        val local = state.toPageSpace(lone.pageIndex, content)
        val shape = lone.item as ShapeItem
        return shape.dotNear(local, dotReach()) || shape.touches(local, OUTLINE_GRAB / state.zoom)
    }

    /** If [content] grabs a resize or rotate handle of the settled selection, begin that gesture
     *  and return true. Handles only; the caller handles an inside-the-bounds move. Shared by the
     *  select and lasso tools so both grab handles the same way. */
    private fun tryGrabSelectionHandle(content: Pt): Boolean {
        if (selection.isEmpty()) return false
        loneConnector()?.let { sel ->
            if (state.pageRects.getOrNull(sel.pageIndex) == null) return false
            val edit = ConnectorEdit.grab(sel.item as ConnectorItem, state.toPageSpace(sel.pageIndex, content), dotReach()) ?: return false
            beginJoint(sel, edit, content)
            return true
        }
        if (tryGrabDot(content)) return true
        val tol = HANDLE_HIT / state.zoom
        selectionRotatePoint()?.let {
            if (it.distanceTo(content) <= tol) {
                beginTransform(null, content)
                return true
            }
        }
        selectionMoveGrip()?.let {
            if (it.distanceTo(content) <= tol) {
                beginMove(content)
                return true
            }
        }
        val endpoint = singleEndpointShape()
        if (endpoint != null) {
            val id = ResizeMath.hitHandle(endpointHandles(endpoint), content, tol) ?: return false
            beginResize(endpoint, id)
            return true
        }
        val id = ResizeMath.hitHandle(selectionResizeHandles(), content, tol) ?: return false
        beginTransform(id, content)
        return true
    }

    /** A finger tap with the select tool picks the item under it; a drag still pans. */
    private fun fingerTapSelect(content: Pt): Boolean {
        val pageIndex = state.pageIndexAtContent(content) ?: return false
        if (pageIndex !in state.drawablePageRange()) return false
        val local = state.toPageSpace(pageIndex, content)
        val slop = TAP_SLOP / state.zoom
        val items = state.document.pages[pageIndex].items
        val layers = state.document.layers
        val hit = items.lastOrNull { layers.editable(it) && it.omittedBy == 0 && it.contains(local) }
            ?: items.lastOrNull { layers.editable(it) && it.omittedBy == 0 && it.intersectsCircle(local.x, local.y, slop) }
            ?: return false
        if (hit is TableItem && gestureIsFinger) {
            tableCellAt(pageIndex, local)?.let { ref ->
                startTableCellEditing(ref)
                return true
            }
        }
        setSelection(listOf(Selected(pageIndex, hit)))
        refreshSelectionMenu()
        return true
    }

    private fun beginSelect(content: Pt) {
        if (beginTableChrome(content)) return
        if (tryGrabSelectionHandle(content)) return
        if (trySlideLabel(content)) return
        // Inside the settled selection the press moves it, whatever it landed on. Hit-testing
        // first would re-pick the stroke under the finger, and you meant to drag what is
        // selected, not to select what happens to sit inside it.
        if (selectionChromeBox()?.contains(content) == true) {
            beginMove(content)
            return
        }
        val pageIndex = state.pageIndexAtContent(content)
        if (pageIndex != null) {
            val local = state.toPageSpace(pageIndex, content)
            if (mathInstanceTapAt(pageIndex, local)) return
            if (leanAnchorTapAt(pageIndex, local)) return
            if (browserAnchorTapAt(pageIndex, local)) return
            // A sticky's × collapses it; a collapsed icon expands on tap.
            if (stickyToggleAt(pageIndex, local)) return
            // The expanded paper's color dot cycles the paper.
            if (stickyColorTapAt(pageIndex, local)) return
            val hit = state.document.pages[pageIndex].items.lastOrNull { state.document.layers.editable(it) && it.omittedBy == 0 && it.contains(local) }
            if (hit != null) {
                if (selection.none { it.item === hit }) setSelection(listOf(Selected(pageIndex, hit)))
                beginMove(content)
                return
            }
        }
        clearSelection()
        mode = PointerMode.BAND
        moveOrigin = content
        bandRect = Rect.fromPoints(content, content)
    }

    private fun extendBand(content: Pt) {
        bandRect = Rect.fromPoints(moveOrigin, content)
        requestRender()
    }

    private fun endBand() {
        bandRect?.let { band ->
            val drawable = state.drawablePageRange()
            setSelection(
                SelectionMath.bandMembers(state.document.pages, state.pageRects, band, configFor(Tool.SELECT).selectWholeItems, configFor(Tool.SELECT).selectKinds) { i, p ->
                    state.toPageSpace(i, p)
                }.filter { it.pageIndex in drawable && state.document.layers.editable(it.item) }, // hidden pages/layers don't select
            )
        }
        bandRect = null
        mode = PointerMode.IDLE
        refreshSelectionMenu()
        requestRender()
    }

    // --- LASSO ---

    private fun beginLasso(content: Pt) {
        // A tap on the settled selection grabs it (a resize/rotate handle, or a move when inside the
        // oriented box) instead of starting a fresh lasso.
        if (beginTableChrome(content)) return
        if (tryGrabSelectionHandle(content)) return
        if (trySlideLabel(content)) return
        if (selectionChromeBox()?.contains(content) == true) {
            beginMove(content)
            return
        }
        clearSelection()
        lassoPoints.clear()
        lassoPoints.add(content)
        mode = PointerMode.LASSO_DRAW
    }

    private fun extendLasso(content: Pt) {
        lassoPoints.add(content)
        requestRender()
    }

    private fun endLasso() {
        if (lassoPoints.size >= 3) {
            val drawable = state.drawablePageRange()
            val members = SelectionMath.lassoMembers(state.document.pages, state.pageRects, lassoPoints, configFor(Tool.LASSO).selectWholeItems, configFor(Tool.SELECT).selectKinds) { i, p ->
                state.toPageSpace(i, p)
            }.filter { it.pageIndex in drawable && state.document.layers.editable(it.item) } // hidden pages/layers don't select
            if (members.isEmpty()) {
                clearSelection()
            } else {
                setSelection(members)
            }
        } else {
            clearSelection()
        }
        lassoPoints.clear()
        mode = PointerMode.IDLE
        refreshSelectionMenu()
        requestRender()
    }

    // --- SCREENSHOT ---

    /**
     * A press with the screenshot tool. On a capture that is already frozen, a press on one of its
     * handles resizes it and a press inside it moves it; anywhere else starts a fresh capture, so a
     * drag still replaces the old one.
     */
    private fun beginScreenshotGesture(content: Pt) {
        val rect = screenshotRect
        if (rect != null) {
            val grab = ResizeMath.hitHandle(ResizeMath.boxHandles(rect), content, HANDLE_HIT / state.zoom)
            if (grab != null) {
                shotStart = rect
                shotGrab = grab
                onScreenshotMenu(null) // hidden while the pen is down, so it never sits under it
                mode = PointerMode.SHOT_RESIZE
                return
            }
            if (rect.contains(content)) {
                shotStart = rect
                shotGrabAt = content
                onScreenshotMenu(null)
                mode = PointerMode.SHOT_MOVE
                return
            }
        }
        beginScreenshot(content)
    }

    /** Whether [content] lands on the frozen capture's handles or inside it. */
    private fun fingerHitsCapture(content: Pt): Boolean {
        val rect = screenshotRect ?: return false
        return ResizeMath.hitHandle(ResizeMath.boxHandles(rect), content, HANDLE_HIT / state.zoom) != null || rect.contains(content)
    }

    /** Drag a handle of the frozen capture: the edge it moves follows the pen, the opposite one stays. */
    private fun extendScreenshotResize(content: Pt) {
        val start = shotStart ?: return
        val grab = shotGrab ?: return
        screenshotRect = screenshotResizeRect(start, grab, content)
        requestRender()
    }

    /** Drag inside the frozen capture: it moves whole, keeping the size it was adjusted to. */
    private fun extendScreenshotMove(content: Pt) {
        val start = shotStart ?: return
        screenshotRect = screenshotMoveRect(start, shotGrabAt, content)
        requestRender()
    }

    /** The pen lifted off an adjust: the capture stays where it was left, with its menu on it. */
    private fun endScreenshotAdjust() {
        mode = PointerMode.IDLE
        shotGrab = null
        shotStart = null
        refreshScreenshotMenu()
        requestRender()
    }

    /** A cut-short adjust: the capture goes back where it was, with its menu on it. */
    private fun abandonScreenshotAdjust() {
        val start = shotStart ?: return
        screenshotRect = start
        shotGrab = null
        shotStart = null
        onScreenshotMenu(screenshotRectViewport(start))
        requestRender()
    }

    private fun beginScreenshot(content: Pt) {
        clearScreenshot() // drop any previous frozen capture + its menu
        mode = PointerMode.SHOT
        screenshotOrigin = content
        screenshotRect = Rect.fromPoints(content, content)
    }

    private fun extendScreenshot(content: Pt) {
        screenshotRect = Rect.fromPoints(screenshotOrigin, content)
        requestRender()
    }

    private fun endScreenshot() {
        mode = PointerMode.IDLE
        val rect = screenshotRect
        // A tap or a sliver isn't a capture: drop it. Otherwise freeze the rect and show its menu.
        if (rect == null || rect.w < SHOT_MIN || rect.h < SHOT_MIN) clearScreenshot()
        else refreshScreenshotMenu()
        requestRender()
    }

    /** Drop the capture rectangle and hide its menu (after a copy, a tool change, or a re-drag). */
    fun clearScreenshot() {
        if (screenshotRect == null) return
        screenshotRect = null
        onScreenshotMenu(null)
        requestRender()
    }

    /** After a capture is copied, return to the previous pen, mirroring the eraser's switch-back. */
    fun switchBackAfterScreenshot() {
        if (tool != Tool.SCREENSHOT) return
        val back = toolBeforeScreenshot ?: return
        if (back.isStroke) setTool(back)
    }

    private fun refreshScreenshotMenu() {
        val rect = screenshotRect
        onScreenshotMenu(if (rect != null && mode == PointerMode.IDLE) screenshotRectViewport(rect) else null)
    }

    private fun screenshotRectViewport(rect: Rect): Rect {
        val tl = state.contentToViewport(rect.topLeft)
        val br = state.contentToViewport(Pt(rect.right, rect.bottom))
        return Rect.fromPoints(tl, br)
    }

    // --- MOVE ---

    private fun beginMove(content: Pt) {
        textTapEdits = false
        mode = PointerMode.MOVE
        moveOrigin = content
        moveOffset = Pt.ZERO
        // A lone connector dragged by its line lets go of what it joined; anything else keeps it.
        val lone = loneConnector()
        looseBefore = lone?.item?.snapshotGeometry()
        beginFollow(rigid = true, pin = lone == null)
        moveSyncBefore = snapshotStrokes(selectionStrokes())
        onSelectionMenu(null) // hide while dragging
    }

    private fun extendMove(content: Pt) {
        moveOffset = snapMove(content - moveOrigin)
        if (follows.isNotEmpty()) {
            val local = state.vectorToPageSpace(moveOffset)
            val shift = Affine.translateBy(local.x, local.y)
            for ((_, f) in follows) f.follow(shift) { shift }
        }
        requestRender()
    }

    /**
     * [raw] nudged so the moved box's sides or centre land on the text margins or centre lines
     * of the page under it, when one is within [MARGIN_SNAP_PX] on screen. Sets [snapGuides].
     */
    private fun snapMove(raw: Pt): Pt {
        snapGuides = emptyList()
        if (!configFor(if (tool == Tool.LASSO) Tool.LASSO else Tool.SELECT).snapToMargins) return raw
        val box = selObb?.let { Rect.bounding(it.corners()) }?.translate(raw.x, raw.y) ?: return raw
        val pi = state.pageIndexAtContent(box.center) ?: return raw
        val m = marginRect(pi) ?: return raw
        val paper = state.pageRects.getOrNull(pi) ?: return raw
        val reach = MARGIN_SNAP_PX / state.zoom
        fun pull(sides: List<Double>, targets: List<Double>): Pair<Double, Double>? =
            sides.flatMap { s -> targets.map { t -> (t - s) to t } }.filter { abs(it.first) <= reach }.minByOrNull { abs(it.first) }
        val dx = pull(listOf(box.left, box.centerX, box.right), listOf(m.left, m.centerX, m.right))
        val dy = pull(listOf(box.top, box.centerY, box.bottom), listOf(m.top, m.centerY, m.bottom))
        snapGuides = listOfNotNull(
            dx?.let { Pt(it.second, paper.top) to Pt(it.second, paper.bottom) },
            dy?.let { Pt(paper.left, it.second) to Pt(paper.right, it.second) },
        )
        return Pt(raw.x + (dx?.first ?: 0.0), raw.y + (dy?.first ?: 0.0))
    }

    /** Page [pi]'s text margins (the box flow text is held to) in content space. */
    private fun marginRect(pi: Int): Rect? {
        val page = state.document.pages.getOrNull(pi) ?: return null
        val text = FlowLayout.contentRectOf(PageBox(page.width, page.height), state.document.flow.margins, state.document.dpi)
        return state.fromPageSpaceRect(pi, text)
    }

    private fun endMove(content: Pt) {
        moveOffset = snapMove(content - moveOrigin)
        snapGuides = emptyList()
        val moved = abs(moveOffset.x) > MOVE_EPS || abs(moveOffset.y) > MOVE_EPS
        if (moved) {
            val items = selection.map { it.item }
            // Items hold page-space geometry: rotate the on-screen offset into page space.
            val local = state.vectorToPageSpace(moveOffset)
            for (item in items) item.translate(local.x, local.y)
            val shift = Affine.translateBy(local.x, local.y)
            for ((_, f) in follows) {
                f.follow(shift)
                f.settle()
            }
            selObb = selObb?.translate(moveOffset.x, moveOffset.y)
            // A lone connector let go: recorded whole, so undo glues it back.
            val loose = loneConnector()?.item as? ConnectorItem
            val looseWas = looseBefore
            if (loose != null) loose.letGo()
            val moving = items.filter { it !in followed && !(loose != null && it === loose) }
            val move: Command? = if (moving.isEmpty()) null else MoveItems(moving, local.x, local.y)
            val looseCmd = if (loose != null && looseWas != null) TransformItems(listOf(loose), listOf(looseWas), listOf(loose.snapshotGeometry())) else null
            val joined = followCommand()
            val transfer = reassignSelectionPages()
            val cmds = listOfNotNull(move, looseCmd, joined, transfer)
            history.push(cmds.singleOrNull() ?: CompositeCommand(cmds))
            state.document.dirty = true
            // Moved items stay lifted (drawn live in the overlay), so the ink cache — which
            // already excludes them — needs no repair; it is repainted at their final spot
            // when the selection is later cleared.
            onContentChanged()
            emitStrokeReplacements(moveSyncBefore)
        }
        // A press that never really moved leaves the connectors as it found them.
        if (!moved) for ((_, f) in follows) f.restore()
        moveOffset = Pt.ZERO
        looseBefore = null
        endFollow()
        mode = PointerMode.IDLE
        val opens = textTapEdits && !moved
        textTapEdits = false
        val lone = selection.singleOrNull()
        if (opens && lone != null && lone.item is TextItem) {
            startEditing(lone.item, lone.pageIndex, isNew = false, at = textTapAt)
            return
        }
        // A finger tap on a selected table opens its cell; a stylus tap writes ink instead, and a
        // long-press grab stays a selection so the table can still be moved, restyled or deleted.
        if (!moved && gestureIsFinger && longPressPrevTool == null && lone != null && lone.item is TableItem && editingTableCell == null) {
            val hit = tableCellAt(lone.pageIndex, state.toPageSpace(lone.pageIndex, content))
            if (hit != null) {
                startTableCellEditing(hit)
                return
            }
        }
        refreshSelectionMenu()
        requestRender()
        if (moved) maybeSwitchBackAfterSelect()
    }

    // --- RESIZE ---

    private fun beginResize(sel: Selected, handle: HandleId) {
        resizeItem = sel.item
        resizeHandle = handle
        resizePageIndex = sel.pageIndex
        resizeOldGeom = (sel.item as Resizable).geometry()
        mode = PointerMode.RESIZE
        onSelectionMenu(null) // hide while resizing
    }

    private fun extendResize(content: Pt) {
        val item = resizeItem ?: return
        val handle = resizeHandle ?: return
        if (state.pageRects.getOrNull(resizePageIndex) == null) return
        val local = state.toPageSpace(resizePageIndex, content)
        when (item) {
            is ImageItem -> item.setGeometry(RectHandle(ResizeMath.resizeImage(item.rect, handle, local)))
            is com.xnotes.core.model.PaintItem -> item.setGeometry(RectHandle(ResizeMath.resizeImage(item.rect, handle, local)))
            is NoteLinkItem -> {
                // Note-link cards scale uniformly so their proportion (and text layout) never changes.
                val r = ResizeMath.resizeImage(
                    item.rect, handle, local, NoteLinkItem.MIN_WIDTH, NoteLinkItem.MIN_HEIGHT,
                )
                item.setGeometry(RectHandle(r))
            }
            is StickyNoteItem -> {
                // Collapsed stickies resize their paper; the icon follows the top-left.
                val target = if (item.collapsed) item.rect else item.rect
                var r = ResizeMath.resizeImage(target, handle, local)
                r = com.xnotes.core.geometry.Rect(
                    r.x, r.y,
                    r.w.coerceAtLeast(StickyNoteItem.MIN_WIDTH),
                    r.h.coerceAtLeast(StickyNoteItem.MIN_HEIGHT),
                )
                item.setGeometry(RectHandle(r))
            }
            is TapeItem -> {
                val s = item.shape
                val (a, b) = ResizeMath.resizeOpenShape(s.points[0], s.points[1], handle, local)
                // The end being dragged snaps level or upright against the one held still, as when laid.
                val ends = if (handle == HandleId.START) listOf(TapeGeometry.snap(b, a), b) else listOf(a, TapeGeometry.snap(a, b))
                item.setGeometry(TapeHandle(s.copy(points = ends)))
            }
            is ShapeItem -> {
                val (s, en) = when {
                    item.shape.isEndpointShape -> ResizeMath.resizeOpenShape(item.start, item.end, handle, local)
                    item.shape.keepsAspect -> ResizeMath.resizeSquareShape(item.start, item.end, handle, local)
                    else -> ResizeMath.resizeClosedShape(item.start, item.end, handle, local)
                }
                item.setGeometry(ShapeHandle(s, en))
            }
        }
        requestRender()
    }

    private fun endResize() {
        val item = resizeItem as? Resizable
        val old = resizeOldGeom
        var changed = false
        if (item != null && old != null) {
            val new = item.geometry()
            if (new != old) {
                changed = true
                history.push(ResizeItem(item, old, new))
                state.document.dirty = true
                // The resized item stays lifted (overlay-drawn); the ink cache it was already
                // lifted out of needs no repair — it is repainted at its new size on deselect.
                onContentChanged()
            }
        }
        resizeItem = null
        resizeHandle = null
        resizeOldGeom = null
        // The endpoint resize (a single line/arrow) reshapes the box; refit it upright.
        selObb = selectionBox()
        mode = PointerMode.IDLE
        refreshSelectionMenu()
        requestRender()
        if (changed) maybeSwitchBackAfterSelect()
    }

    // --- POINT EDITING ---

    /**
     * A press on one of a lone shape's dots: a vertex dot drags that point, an edge dot splits its
     * edge and drags the new point. The dots sit inside the box, so they are tried before it.
     */
    private fun tryGrabDot(content: Pt): Boolean {
        val sel = pointShape() ?: return false
        val shape = sel.item as ShapeItem
        if (state.pageRects.getOrNull(sel.pageIndex) == null) return false
        val local = state.toPageSpace(sel.pageIndex, content)
        val reach = com.xnotes.core.infinite.OverlayTessellator.DOT_TOUCH_PX / state.zoom
        // Knobs first: one can sit right on a vertex, and the knob is the finer control.
        val knob = shape.knobDots().withIndex().minByOrNull { it.value.distanceTo(local) }?.takeIf { it.value.distanceTo(local) <= reach }
        if (knob != null) {
            beginFollow(rigid = false, pin = false)
            vertexBefore = shape.snapshotGeometry()
            vertexBase = vertexBefore
            vertexSel = sel
            vertexSpot = null
            knobIndex = knob.index
            vertexDownAt = content
            vertexMoved = false
            vertexWasEdge = false
            mode = PointerMode.VERTEX
            onSelectionMenu(null)
            requestRender()
            return true
        }
        val vertex = shape.vertexDots().minByOrNull { it.at.distanceTo(local) }?.takeIf { it.at.distanceTo(local) <= reach }
        val edge = if (vertex != null) null else {
            shape.edgeDots(com.xnotes.core.infinite.OverlayTessellator.EDGE_DOT_MIN_PX / state.zoom)
                .minByOrNull { it.at.distanceTo(local) }?.takeIf { it.at.distanceTo(local) <= reach }
        }
        val dot = vertex ?: edge ?: return false
        beginFollow(rigid = false, pin = false)
        vertexBefore = shape.snapshotGeometry()
        shape.toFree()
        vertexSpot = if (edge != null) shape.splitEdge(dot.spot) ?: dot.spot else dot.spot
        vertexBase = shape.snapshotGeometry()
        vertexSel = sel
        vertexDownAt = content
        vertexMoved = false
        vertexWasEdge = edge != null
        selObb = selectionBox()
        mode = PointerMode.VERTEX
        onSelectionMenu(null)
        requestRender()
        return true
    }

    private fun extendVertex(content: Pt) {
        val sel = vertexSel ?: return
        val shape = sel.item as? ShapeItem ?: return
        val base = vertexBase ?: return
        if (state.pageRects.getOrNull(sel.pageIndex) == null) return
        // A dot is small: a press that wobbles a pixel or two is still a tap, not an edit.
        if (!vertexMoved && content.distanceTo(vertexDownAt) * state.zoom < LONG_PRESS_SLOP) return
        vertexMoved = true
        shape.restoreGeometry(base)
        val local = state.toPageSpace(sel.pageIndex, content)
        if (knobIndex >= 0) shape.dragKnob(knobIndex, local) else shape.moveVertex(vertexSpot ?: return, local)
        for ((_, f) in follows) f.follow(Affine.IDENTITY)
        selObb = selectionBox()
        requestRender()
    }

    /** Pen up on a point drag: an edit is one undo step; a tap changes nothing, and a second one deletes. */
    private fun endVertex(eventTime: Long) {
        val sel = vertexSel
        val shape = sel?.item as? ShapeItem
        val before = vertexBefore
        val spot = vertexSpot
        if (shape != null && before != null) {
            if (vertexMoved) {
                commitPointEdit(shape, before)
                lastVertexTap = null
            } else {
                shape.restoreGeometry(before)
                for ((_, f) in follows) f.restore()
                if (knobIndex < 0 && !vertexWasEdge && spot != null && spot == lastVertexTap &&
                    eventTime - lastVertexTapAt <= DOUBLE_TAP_MS
                ) {
                    lastVertexTap = null
                    shape.toFree()
                    if (shape.deleteVertex(spot)) {
                        for ((_, f) in follows) f.follow(Affine.IDENTITY)
                        commitPointEdit(shape, before)
                    } else {
                        shape.restoreGeometry(before)
                    }
                } else {
                    lastVertexTap = if (vertexWasEdge) null else spot
                    lastVertexTapAt = eventTime
                }
            }
        }
        clearVertex()
        endFollow()
        selObb = selectionBox()
        mode = PointerMode.IDLE
        refreshSelectionMenu()
        requestRender()
    }

    // --- TABLE_LINE (drag an interior row/column boundary of the selected table) ---

    /** If [content] grabs an interior grid line of the single selected table, start dragging it. */
    private fun tryGrabTableLine(content: Pt): Boolean {
        val sel = selection.singleOrNull() ?: return false
        val t = sel.item as? TableItem ?: return false
        if (state.pageRects.getOrNull(sel.pageIndex) == null) return false
        val local = state.toPageSpace(sel.pageIndex, content)
        val tol = HANDLE_HIT / state.zoom
        val col = t.columnLineNear(local, tol)
        val row = t.rowLineNear(local, tol)
        if (col < 0 && row < 0) return false
        tableLineItem = t
        tableLinePageIndex = sel.pageIndex
        tableLineBefore = t.snapshotGeometry()
        // When a press is near both a column and a row line, take the nearer one.
        if (col >= 0 && (row < 0 || abs(local.x - t.colX(col)) <= abs(local.y - t.rowY(row)))) {
            tableLineIsColumn = true; tableLineIndex = col
        } else {
            tableLineIsColumn = false; tableLineIndex = row
        }
        mode = PointerMode.TABLE_LINE
        onSelectionMenu(null)
        return true
    }

    private fun extendTableLine(content: Pt) {
        val t = tableLineItem ?: return
        if (state.pageRects.getOrNull(tableLinePageIndex) == null) return
        val local = state.toPageSpace(tableLinePageIndex, content)
        if (tableLineIsColumn) t.moveColumnLine(tableLineIndex, local.x) else t.moveRowLine(tableLineIndex, local.y)
        requestRender()
    }

    private fun endTableLine() {
        val t = tableLineItem
        val before = tableLineBefore
        if (t != null && before != null && t.snapshotGeometry() != before) {
            history.push(TransformItems(listOf(t), listOf(before), listOf(t.snapshotGeometry())))
            state.document.dirty = true
            onContentChanged()
        }
        tableLineItem = null
        tableLineBefore = null
        selObb = selectionBox()
        mode = PointerMode.IDLE
        refreshSelectionMenu()
        requestRender()
    }

    /** One undo step for a shape [before] a point edit, and the connectors that followed it. */
    private fun commitPointEdit(shape: ShapeItem, before: GeometrySnapshot) {
        val cmds = listOfNotNull(TransformItems(listOf(shape), listOf(before), listOf(shape.snapshotGeometry())), followCommand())
        history.push(cmds.singleOrNull() ?: CompositeCommand(cmds))
        state.document.dirty = true
        onContentChanged()
    }

    private fun abandonVertex() {
        val shape = vertexSel?.item as? ShapeItem
        vertexBefore?.let { shape?.restoreGeometry(it) }
        for ((_, f) in follows) f.restore()
        clearVertex()
        selObb = selectionBox()
    }

    private fun clearVertex() {
        vertexSel = null
        vertexSpot = null
        vertexBefore = null
        vertexBase = null
        vertexMoved = false
        knobIndex = -1
    }

    private fun dotReach(): Double = com.xnotes.core.infinite.OverlayTessellator.DOT_TOUCH_PX / state.zoom

    /** A lone shape's point dots over its chrome: faint ones halfway along edges, solid ones on vertices. */
    private fun drawEditDots(r: Renderer) {
        if (mode == PointerMode.MOVE || mode == PointerMode.TRANSFORM || mode == PointerMode.RESIZE) return
        val sel = pointShape() ?: return
        val shape = sel.item as ShapeItem
        if (state.pageRects.getOrNull(sel.pageIndex) == null) return
        val ot = com.xnotes.core.infinite.OverlayTessellator
        val accent = state.selectionAccent(sel.pageIndex)
        for (d in shape.edgeDots(ot.EDGE_DOT_MIN_PX / state.zoom)) {
            r.fillCircle(state.fromPageSpace(sel.pageIndex, d.at), ot.EDGE_DOT_PX / 2.0 / state.zoom, accent.withAlpha(140))
        }
        for (d in shape.vertexDots()) {
            val c = state.fromPageSpace(sel.pageIndex, d.at)
            r.fillCircle(c, ot.VERTEX_DOT_PX / 2.0 / state.zoom, accent)
            r.fillCircle(c, ot.VERTEX_CORE_PX / 2.0 / state.zoom, ot.DOT_CORE)
        }
        for (k in shape.knobDots()) {
            val diamond = ot.knobDiamond(state.fromPageSpace(sel.pageIndex, k), ot.KNOB_PX / 2.0 / state.zoom)
            r.fillPolygon(diamond, ot.KNOB_FILL)
            r.strokePolygon(diamond, Pen(ot.KNOB_EDGE, ot.KNOB_EDGE_PX, cosmetic = true))
        }
    }

    /** Page-local geometry of a selected table's handle bars: a bar above the columns and one left
     *  of the rows, each with grips at the ends of the picked range and a -/+ pair past its end. */
    class TableChrome(
        val topBar: Rect, val leftBar: Rect,
        val barY: Double, val barX: Double,
        val colStart: Pt, val colEnd: Pt,
        val rowStart: Pt, val rowEnd: Pt,
        val colMinus: Rect, val colPlus: Rect,
        val rowMinus: Rect, val rowPlus: Rect,
    )

    private fun colPick(t: TableItem): IntRange = tableColPick?.takeIf { it.first >= 0 && it.last < t.cols } ?: 0 until t.cols
    private fun rowPick(t: TableItem): IntRange = tableRowPick?.takeIf { it.first >= 0 && it.last < t.rows } ?: 0 until t.rows

    private fun tableChrome(t: TableItem): TableChrome {
        val gap = HANDLE_SIZE * 0.9 / state.zoom
        val hit = HANDLE_HIT / state.zoom
        val bs = HANDLE_SIZE * 1.1 / state.zoom
        fun sq(cx: Double, cy: Double) = Rect(cx - bs / 2, cy - bs / 2, bs, bs)
        val barY = t.rect.top - gap
        val barX = t.rect.left - gap
        val cols = colPick(t)
        val rows = rowPick(t)
        return TableChrome(
            topBar = Rect(t.rect.left, barY - hit / 2, t.rect.w, hit),
            leftBar = Rect(barX - hit / 2, t.rect.top, hit, t.rect.h),
            barY = barY, barX = barX,
            colStart = Pt(t.colX(cols.first), barY), colEnd = Pt(t.colX(cols.last + 1), barY),
            rowStart = Pt(barX, t.rowY(rows.first)), rowEnd = Pt(barX, t.rowY(rows.last + 1)),
            colMinus = sq(t.rect.right + gap + bs * 0.5, barY), colPlus = sq(t.rect.right + gap + bs * 1.7, barY),
            rowMinus = sq(barX, t.rect.bottom + gap + bs * 0.5), rowPlus = sq(barX, t.rect.bottom + gap + bs * 1.7),
        )
    }

    /** The selected table and [content] in its page space, or null when the selection isn't one table. */
    private fun tableAt(content: Pt): Pair<TableItem, Pt>? {
        val sel = selection.singleOrNull() ?: return null
        val t = sel.item as? TableItem ?: return null
        if (state.pageRects.getOrNull(sel.pageIndex) == null) return null
        return t to state.toPageSpace(sel.pageIndex, content)
    }

    /** True when [content] lands on the selected table's bars, grips or -/+ buttons. */
    private fun tableChromeHit(content: Pt): Boolean {
        val (t, local) = tableAt(content) ?: return false
        val c = tableChrome(t)
        val tol = HANDLE_HIT / state.zoom
        return c.topBar.outset(tol / 2).contains(local) || c.leftBar.outset(tol / 2).contains(local) ||
            listOf(c.colMinus, c.colPlus, c.rowMinus, c.rowPlus).any { it.contains(local) }
    }

    /**
     * Handle a press on the selected table's chrome: a -/+ button, a bar-end grip (resize the picked
     * columns or rows), the bar itself (pick columns or rows), or an interior line. Returns false when
     * the press missed all of them, so the caller moves or reselects as usual.
     */
    private fun beginTableChrome(content: Pt): Boolean {
        val (t, local) = tableAt(content) ?: return false
        val c = tableChrome(t)
        val tol = HANDLE_HIT / state.zoom
        when {
            c.colPlus.contains(local) -> {
                val at = tableColPick?.let { colPick(t).last + 1 } ?: t.cols
                editSelectedTable { it.insertColumn(at) }
                if (tableColPick != null) tableColPick = at..at
                return true
            }
            c.colMinus.contains(local) -> {
                val drop = tableColPick?.let { colPick(t) } ?: (t.cols - 1..t.cols - 1)
                editSelectedTable { it.removeColumns(drop) }
                tableColPick = null
                return true
            }
            c.rowPlus.contains(local) -> {
                val at = tableRowPick?.let { rowPick(t).last + 1 } ?: t.rows
                editSelectedTable { it.insertRow(at) }
                if (tableRowPick != null) tableRowPick = at..at
                return true
            }
            c.rowMinus.contains(local) -> {
                val drop = tableRowPick?.let { rowPick(t) } ?: (t.rows - 1..t.rows - 1)
                editSelectedTable { it.removeRows(drop) }
                tableRowPick = null
                return true
            }
        }
        val grips = listOf(c.colStart, c.colEnd, c.rowStart, c.rowEnd)
        val g = grips.indices.minByOrNull { grips[it].distanceTo(local) }
        if (g != null && grips[g].distanceTo(local) <= tol) {
            tableLineIsColumn = g < 2
            tableGripAtEnd = g % 2 == 1
            beginTableDrag(t, PointerMode.TABLE_GRIP)
            return true
        }
        val tickCol = if (c.topBar.contains(local)) t.columnLineNear(Pt(local.x, t.rect.top), tol / 2) else -1
        val tickRow = if (c.leftBar.contains(local)) t.rowLineNear(Pt(t.rect.left, local.y), tol / 2) else -1
        if (tickCol >= 0 || tickRow >= 0) {
            tableLineIsColumn = tickCol >= 0
            tableLineIndex = if (tableLineIsColumn) tickCol else tickRow
            beginTableDrag(t, PointerMode.TABLE_LINE)
            return true
        }
        if (c.topBar.contains(local) || c.leftBar.contains(local)) {
            tableLineIsColumn = c.topBar.contains(local)
            tablePickPrior = if (tableLineIsColumn) tableColPick else tableRowPick
            tablePickAnchor = if (tableLineIsColumn) columnAt(t, local.x) else rowAt(t, local.y)
            setTablePick(tablePickAnchor..tablePickAnchor)
            beginTableDrag(t, PointerMode.TABLE_PICK)
            return true
        }
        return tryGrabTableLine(content)
    }

    private fun beginTableDrag(t: TableItem, dragMode: PointerMode) {
        tableLineItem = t
        tableLinePageIndex = selection.single().pageIndex
        tableLineBefore = t.snapshotGeometry()
        mode = dragMode
        onSelectionMenu(null)
        requestRender()
    }

    private fun columnAt(t: TableItem, x: Double): Int = (0 until t.cols).firstOrNull { x < t.colX(it + 1) } ?: (t.cols - 1)
    private fun rowAt(t: TableItem, y: Double): Int = (0 until t.rows).firstOrNull { y < t.rowY(it + 1) } ?: (t.rows - 1)

    private fun setTablePick(range: IntRange?) {
        if (tableLineIsColumn) tableColPick = range else tableRowPick = range
    }

    /** Drag a bar-end grip: the picked columns (or rows) share the new span, the rest keep their size. */
    private fun extendTableGrip(content: Pt) {
        val t = tableLineItem ?: return
        if (state.pageRects.getOrNull(tableLinePageIndex) == null) return
        val local = state.toPageSpace(tableLinePageIndex, content)
        if (tableLineIsColumn) {
            val r = colPick(t)
            t.resizeColumnRange(r.first, r.last, local.x, tableGripAtEnd)
        } else {
            val r = rowPick(t)
            t.resizeRowRange(r.first, r.last, local.y, tableGripAtEnd)
        }
        selObb = selectionBox()
        requestRender()
    }

    /** Drag along a bar: pick the columns (or rows) between the press and the pointer. */
    private fun extendTablePick(content: Pt) {
        val t = tableLineItem ?: return
        if (state.pageRects.getOrNull(tableLinePageIndex) == null) return
        val local = state.toPageSpace(tableLinePageIndex, content)
        val at = if (tableLineIsColumn) columnAt(t, local.x) else rowAt(t, local.y)
        setTablePick(minOf(at, tablePickAnchor)..maxOf(at, tablePickAnchor))
        requestRender()
    }

    /** A pick covering the whole side means all of it; tapping the lone picked segment again clears it. */
    private fun endTablePick() {
        val t = tableLineItem
        if (t != null) {
            val picked = if (tableLineIsColumn) tableColPick else tableRowPick
            val all = if (tableLineIsColumn) 0 until t.cols else 0 until t.rows
            if (picked == all || (picked == tablePickPrior && picked?.first == picked?.last)) setTablePick(null)
        }
        tableLineItem = null
        tableLineBefore = null
        mode = PointerMode.IDLE
        refreshSelectionMenu()
        requestRender()
    }

    // --- CROP (adjust an image's crop rectangle, then bake it) ---

    /** Enter crop mode for the single selected image; the crop rect starts as the whole image. */
    fun beginCrop() {
        val sel = selection.singleOrNull() ?: return
        val img = sel.item as? ImageItem ?: return
        if (state.pageRects.getOrNull(sel.pageIndex) == null) return
        cropItem = img
        cropPageIndex = sel.pageIndex
        cropRect = img.rect
        cropHandle = null
        cropMoving = false
        mode = PointerMode.CROP
        onSelectionMenu(null)
        refreshCropMenu()
        requestRender()
    }

    /** The image being cropped and its current (page-local) crop rect, for the host to bake. */
    fun cropTarget(): Pair<ImageItem, Rect>? = cropItem?.let { it to cropRect }

    /** Finish cropping: swap in the baked [newImage] at [newRect] (undoable), or just exit if null. */
    fun finishCrop(newImage: ImageData?, newRect: Rect?) {
        val img = cropItem
        if (img != null && newImage != null && newRect != null) {
            history.push(ReplaceImage(img, img.image, img.rect, newImage, newRect))
            img.image = newImage
            img.rect = newRect
            state.document.dirty = true
            onContentChanged()
        }
        exitCrop(reselect = img)
    }

    fun cancelCrop() = exitCrop(reselect = cropItem)

    private fun exitCrop(reselect: ImageItem?) {
        val pi = cropPageIndex
        cropItem = null
        cropHandle = null
        cropMoving = false
        mode = PointerMode.IDLE
        onCropMenu(null)
        if (reselect != null && pi in state.document.pages.indices) setSelection(listOf(Selected(pi, reselect)))
        else refreshSelectionMenu()
        requestRender()
    }

    private fun refreshCropMenu() {
        val img = cropItem ?: return onCropMenu(null)
        onCropMenu(screenshotRectViewport(state.fromPageSpaceRect(cropPageIndex, img.bounds())))
    }

    private fun beginCropDrag(content: Pt) {
        val img = cropItem ?: return
        if (state.pageRects.getOrNull(cropPageIndex) == null) return
        // Work in the image's upright frame so a rotated image crops correctly.
        val local = img.unturn(state.toPageSpace(cropPageIndex, content))
        val tol = HANDLE_HIT / state.zoom
        cropHandle = ResizeMath.hitHandle(ResizeMath.boxHandles(cropRect), local, tol)
        cropMoving = cropHandle == null && cropRect.contains(local)
        cropMoveGrab = local
        onCropMenu(null) // hide the bar while dragging
    }

    private fun extendCrop(content: Pt) {
        val img = cropItem ?: return
        if (state.pageRects.getOrNull(cropPageIndex) == null) return
        val local = img.unturn(state.toPageSpace(cropPageIndex, content))
        val bounds = img.rect
        when {
            cropHandle != null -> {
                val (pos, w, h) = ResizeMath.resizeText(cropRect.topLeft, cropRect.w, cropRect.h, cropHandle!!, local)
                cropRect = clampRectInside(Rect(pos.x, pos.y, w, h), bounds)
            }
            cropMoving -> {
                val dx = local.x - cropMoveGrab.x
                val dy = local.y - cropMoveGrab.y
                cropMoveGrab = local
                cropRect = clampRectInside(cropRect.translate(dx, dy), bounds)
            }
        }
        requestRender()
    }

    private fun endCrop() {
        cropHandle = null
        cropMoving = false
        refreshCropMenu()
        requestRender()
    }

    /** Keep [r] within [bounds] (image rect): clamp size then position; never smaller than a min cell. */
    private fun clampRectInside(r: Rect, bounds: Rect): Rect {
        val minW = minOf(24.0, bounds.w)
        val minH = minOf(24.0, bounds.h)
        val w = r.w.coerceIn(minW, bounds.w)
        val h = r.h.coerceIn(minH, bounds.h)
        val x = r.x.coerceIn(bounds.left, bounds.right - w)
        val y = r.y.coerceIn(bounds.top, bounds.bottom - h)
        return Rect(x, y, w, h)
    }

    /** Draw the crop overlay (content space): dim the trimmed border, outline the crop rect + handles.
     *  Everything is built in the image's upright frame then turned by its angle, so the overlay
     *  tracks a rotated image. */
    private fun drawCrop(r: Renderer) {
        val img = cropItem ?: return
        val pi = cropPageIndex
        if (state.pageRects.getOrNull(pi) == null) return
        // Map an upright-frame (page-space) point through the image's turn into content space.
        fun toContent(p: Pt): Pt = state.fromPageSpace(pi, img.turn(p))
        fun quad(rect: Rect): List<Pt> = listOf(
            toContent(Pt(rect.left, rect.top)), toContent(Pt(rect.right, rect.top)),
            toContent(Pt(rect.right, rect.bottom)), toContent(Pt(rect.left, rect.bottom)),
        )
        val outer = img.rect
        val c = cropRect
        val dim = Rgba(0, 0, 0, 120)
        // Four dim bands between the image edge and the crop rect, as turned quads.
        if (c.top > outer.top) r.fillPolygon(quad(Rect(outer.left, outer.top, outer.w, c.top - outer.top)), dim)
        if (c.bottom < outer.bottom) r.fillPolygon(quad(Rect(outer.left, c.bottom, outer.w, outer.bottom - c.bottom)), dim)
        if (c.left > outer.left) r.fillPolygon(quad(Rect(outer.left, c.top, c.left - outer.left, c.h)), dim)
        if (c.right < outer.right) r.fillPolygon(quad(Rect(c.right, c.top, outer.right - c.right, c.h)), dim)
        val sel = state.selectionAccent(pi)
        r.strokePolygon(quad(c), Pen(sel, 1.6, cosmetic = true))
        val side = HANDLE_SIZE / state.zoom
        for (h in ResizeMath.boxHandles(c)) {
            val hc = toContent(h.content)
            r.fillRect(Rect(hc.x - side / 2, hc.y - side / 2, side, side), sel)
        }
    }

    /** Draw the selected table's handle bars (content space): each bar with a tick at every line,
     *  the picked range solid between its two grips, and the -/+ pair past the bar's end. */
    private fun drawTableChrome(r: Renderer) {
        val t = singleSelectedTable() ?: return
        val pi = selection.firstOrNull()?.pageIndex ?: return
        if (state.pageRects.getOrNull(pi) == null) return
        val c = tableChrome(t)
        val sel = state.selectionAccent(pi)
        val onSel = state.onSelectionAccent(pi)
        fun at(p: Pt): Pt = state.fromPageSpace(pi, p).let { Pt(it.x + moveOffset.x, it.y + moveOffset.y) }
        val tick = HANDLE_SIZE * 0.3 / state.zoom
        val grip = HANDLE_SIZE * 0.42 / state.zoom
        r.strokePolyline(listOf(at(Pt(t.rect.left, c.barY)), at(Pt(t.rect.right, c.barY))), Pen(sel.withAlpha(110), 4.0, cosmetic = true))
        r.strokePolyline(listOf(at(Pt(c.barX, t.rect.top)), at(Pt(c.barX, t.rect.bottom))), Pen(sel.withAlpha(110), 4.0, cosmetic = true))
        val tickPen = Pen(sel, 1.3, cosmetic = true)
        for (i in 0..t.cols) r.strokePolyline(listOf(at(Pt(t.colX(i), c.barY - tick)), at(Pt(t.colX(i), c.barY + tick))), tickPen)
        for (j in 0..t.rows) r.strokePolyline(listOf(at(Pt(c.barX - tick, t.rowY(j))), at(Pt(c.barX + tick, t.rowY(j)))), tickPen)
        // Interior ticks drag their line, so they get a knob like the grips, only smaller.
        for (i in 1 until t.cols) r.fillCircle(at(Pt(t.colX(i), c.barY)), grip * 0.85, sel)
        for (j in 1 until t.rows) r.fillCircle(at(Pt(c.barX, t.rowY(j))), grip * 0.85, sel)
        if (mode == PointerMode.TABLE_LINE && tableLineItem === t) {
            val guide = Pen(sel, 2.0, cosmetic = true)
            if (tableLineIsColumn) r.strokePolyline(listOf(at(Pt(t.colX(tableLineIndex), c.barY)), at(Pt(t.colX(tableLineIndex), t.rect.bottom))), guide)
            else r.strokePolyline(listOf(at(Pt(c.barX, t.rowY(tableLineIndex))), at(Pt(t.rect.right, t.rowY(tableLineIndex)))), guide)
        }
        r.strokePolyline(listOf(at(c.colStart), at(c.colEnd)), Pen(sel, 4.0, cosmetic = true))
        r.strokePolyline(listOf(at(c.rowStart), at(c.rowEnd)), Pen(sel, 4.0, cosmetic = true))
        for (p in listOf(c.colStart, c.colEnd, c.rowStart, c.rowEnd)) r.fillCircle(at(p), grip, sel)
        fun button(localRect: Rect, plus: Boolean) {
            val tl = at(localRect.topLeft)
            val box = Rect(tl.x, tl.y, localRect.w, localRect.h)
            r.fillRect(box, sel)
            val pad = box.w * 0.28
            val pen = Pen(onSel, 1.6, cosmetic = true)
            r.strokePolyline(listOf(Pt(box.left + pad, box.centerY), Pt(box.right - pad, box.centerY)), pen)
            if (plus) r.strokePolyline(listOf(Pt(box.centerX, box.top + pad), Pt(box.centerX, box.bottom - pad)), pen)
        }
        button(c.colMinus, false)
        button(c.colPlus, true)
        button(c.rowMinus, false)
        button(c.rowPlus, true)
    }

    // --- TRANSFORM (generic resize + rotate) ---

    /** Begin a resize ([handle] non-null) or rotate ([handle] null) of the whole selection. Snapshots
     *  every member and the oriented box so each move can restore-then-rebake without drift. */
    private fun beginTransform(handle: HandleId?, content: Pt) {
        txItems = selection.toList()
        txSnaps = txItems.map { it.item.snapshotGeometry() }
        txPreview = txItems.any { it.item is Stroke }
        txPreviewWorld = null
        txPreviewMixed = false
        beginFollow(rigid = true, pin = true)
        txSyncBefore = snapshotStrokes(selectionStrokes())
        txStartObb = selObb
        txMargin = selectionChromeMargin()
        txHandle = handle
        if (handle == null) {
            val c = selObb?.center ?: content
            txCenter = c
            txGrabAngle = atan2(content.y - c.y, content.x - c.x)
            txStartAngle = selObb?.angle ?: 0.0
        }
        mode = PointerMode.TRANSFORM
        onSelectionMenu(null) // hide while transforming
    }

    private fun extendTransform(content: Pt) {
        val obb0 = txStartObb ?: return
        val world: Affine
        val handle = txHandle
        if (handle != null) {
            val res = if (loneTapeBox() != null && handle in CORNER_HANDLES) {
                ResizeMath.obbResizeFree(obb0, handle, content)
            } else {
                ResizeMath.obbResize(obb0, handle, content, txMargin)
            }
            selObb = res.obb
            world = res.transform
        } else {
            val raw = atan2(content.y - txCenter.y, content.x - txCenter.x) - txGrabAngle
            val theta = ResizeMath.snapAngle(txStartAngle + raw) - txStartAngle
            selObb = obb0.copy(angle = txStartAngle + theta)
            world = Affine.rotateAbout(txCenter, theta)
        }
        val mixed = isMixedSelection(txItems.map { it.item })
        if (txPreview) {
            // Preview completely through a render transform: no sample arrays or ribbon geometry
            // are rebuilt per pointer event. endTransform bakes this final transform once.
            txPreviewWorld = world
            txPreviewMixed = mixed
        } else {
            // Restore every member to its gesture-start geometry, then bake the current transform so the
            // result is a pure function of the pointer (no per-frame compounding, e.g. of a rotation).
            txItems.forEachIndexed { i, sel -> sel.item.restoreGeometry(txSnaps[i]) }
            // Items hold page-space geometry, so express the content-space transform per page
            // (a translation shift, plus the display rotation when the view is rotated).
            for (sel in txItems) {
                if (state.pageRects.getOrNull(sel.pageIndex) == null) continue
                sel.item.applySelectionTransform(state.affineToPageSpace(sel.pageIndex, world), mixed)
            }
            // A pill stops at its smallest by itself, and a text box is as tall as its text sets, so the box is read back.
            if (txItems.isNotEmpty() && (txItems.all { it.item is AudioItem } || txItems.all { it.item is TextItem })) selObb = selectionBox()
        }
        for ((pi, f) in follows) {
            if (state.pageRects.getOrNull(pi) == null) continue
            f.follow(state.affineToPageSpace(pi, world))
        }
        requestRender()
    }

    /**
     * Apply a general affine through the axis-aligned renderer using an SVD decomposition
     * R(theta) * diag(s1, s2) * R(-phi). Used only for the live transform preview.
     */
    private fun applyPreviewAffine(r: Renderer, t: Affine) {
        val a = t.a; val b = t.b; val c = t.c; val d = t.d
        val m11 = a * a + b * b
        val m12 = a * c + b * d
        val m22 = c * c + d * d
        val phi = 0.5 * atan2(2.0 * m12, m11 - m22)
        val cp = kotlin.math.cos(phi)
        val sp = kotlin.math.sin(phi)
        val vx = cp
        val vy = sp
        val w1x = a * vx + c * vy
        val w1y = b * vx + d * vy
        val s1 = kotlin.math.hypot(w1x, w1y)
        if (s1 < 1e-12) {
            r.translate(t.e, t.f)
            return
        }
        val theta = atan2(w1y, w1x)
        val det = a * d - b * c
        val s2 = if (kotlin.math.abs(det) < 1e-18) 0.0 else det / s1
        r.translate(t.e, t.f)
        r.rotate(Math.toDegrees(theta))
        r.scale(s1, s2)
        r.rotate(-Math.toDegrees(phi))
    }

    private fun endTransform() {
        val items = txItems.map { it.item }
        if (txPreview) {
            val world = txPreviewWorld
            if (world != null && items.isNotEmpty()) {
                txItems.forEachIndexed { i, sel ->
                    if (state.pageRects.getOrNull(sel.pageIndex) == null) return@forEachIndexed
                    sel.item.restoreGeometry(txSnaps[i])
                    sel.item.applySelectionTransform(state.affineToPageSpace(sel.pageIndex, world), txPreviewMixed)
                }
            }
        }
        txPreview = false
        txPreviewWorld = null
        txPreviewMixed = false
        var changed = false
        if (items.isNotEmpty()) {
            val after = items.map { it.snapshotGeometry() }
            if (after == txSnaps) for ((_, f) in follows) f.restore()
            if (after != txSnaps) {
                changed = true
                for ((_, f) in follows) f.settle()
                val tx: Command = TransformItems(items, txSnaps, items.map { it.snapshotGeometry() })
                val joined = followCommand()
                val transfer = reassignSelectionPages()
                val cmds = listOfNotNull(tx, joined, transfer)
                history.push(cmds.singleOrNull() ?: CompositeCommand(cmds))
                state.document.dirty = true
                // Members stay lifted (overlay-drawn); the ink cache they were lifted out of needs
                // no repair — it is repainted at their new geometry on deselect.
                onContentChanged()
                emitStrokeReplacements(txSyncBefore)
            }
        }
        txItems = emptyList()
        txSnaps = emptyList()
        txStartObb = null
        txHandle = null
        endFollow()
        // A lone shape knows its own frame, so its box is refound rather than kept as dragged.
        if ((selection.singleOrNull()?.item as? ShapeItem)?.frameObb() != null) selObb = selectionBox()
        mode = PointerMode.IDLE
        refreshSelectionMenu()
        requestRender()
        if (changed) maybeSwitchBackAfterSelect()
    }

    // --- SHAPE ---

    /** A Shape tool press while something is selected only puts it away; the next press draws. */
    private fun dismissFirst(content: Pt) {
        clearSelection()
        mode = PointerMode.IDLE
        // Free polygon taps place corners, so only the other chips pick up a shape on a tap.
        if (!shapeConfig.placesCorners) dismissPressAt = content
    }

    private fun beginShape(content: Pt) {
        if (layerBlocked()) return
        val pageIndex = state.pageIndexAtContent(content) ?: return
        // A draft this press finished left its polygon selected; the new shape takes over from it.
        clearSelection()
        val startLocal = state.toPageSpace(pageIndex, content)
        pendingShape = shapeConfig.startShape(startLocal, inkColor, effectiveShapeWidth() * SHAPE_PEN_PARITY)
        shapeAnchor = startLocal
        shapeAspect = pendingShape?.function?.naturalAspect()?.takeIf { it > 1e-9 }?.let { 1.0 / it }
        shapePageIndex = pageIndex
        mode = PointerMode.SHAPE
        requestRender()
    }

    // Where the shape drag began (a circle's centre) and a function's true width over height.
    private var shapeAnchor = Pt.ZERO
    private var shapeAspect: Double? = null

    private fun extendShape(content: Pt) {
        val shape = pendingShape ?: return
        val pi = shapePageIndex ?: return
        if (state.pageRects.getOrNull(pi) == null) return
        val raw = state.toPageSpace(pi, content)
        if (shape.shape == ShapeKind.CIRCLE) {
            // Circle: grown out from its centre, so the drag ends on the rim.
            val (s, e) = ResizeMath.circleFromCentre(shapeAnchor, raw)
            shape.start = s
            shape.end = e
        } else if (shapeAspect.let { it != null }) {
            // A function graph keeps equal x and y scales while drawn; its handles stretch it later.
            shape.end = ResizeMath.aspectCorner(shape.start, raw, shapeAspect!!)
        } else {
            val (start, end) = ResizeMath.drawnFrame(shape, shapeAnchor, raw, shapeConfig.perfect, shapeConfig.fromCentre)
            shape.start = start
            shape.end = end
        }
        shapeConfig.followDrag(shape)
        requestRender()
    }

    private fun endShape() {
        val shape = pendingShape
        val pi = shapePageIndex
        pendingShape = null
        shapePageIndex = null
        mode = PointerMode.IDLE
        if (shape != null && pi != null && shape.start.distanceTo(shape.end) > SHAPE_MIN_DRAG) {
            val page = state.document.pages[pi]
            addNewItem(page, shape)
            state.appendToCache(page, shape)
            history.push(AddItem(page, shape, state.document.layers))
            state.document.dirty = true
            onShapeCommitted?.invoke(pi, shape)
            onContentChanged()
            // A new shape stays selected, so it can be resized, turned or reshaped straight away.
            setSelection(listOf(Selected(pi, shape)))
            refreshSelectionMenu()
        } else if (shape != null && pi != null) {
            shapeTap(pi, shapeAnchor)
        }
        requestRender()
    }

    /** A tap with the shape tool peels a tape lying on top there, or else picks up the shape under it. */
    private fun shapeTap(pi: Int, local: Pt) {
        if (tapeOnTopAt(pi, local)) peelTapeAt(pi, local) else selectShapeAt(pi, local)
    }

    // --- TAPE ---

    private fun beginTape(content: Pt) {
        if (layerBlocked()) return
        val pageIndex = state.pageIndexAtContent(content) ?: return
        clearSelection()
        val local = state.toPageSpace(pageIndex, content)
        tapePageIndex = pageIndex
        tapeStart = local
        tapePath.clear()
        tapePath.add(local)
        tapeReach = 0.0
        pendingTape = null
        mode = PointerMode.TAPE
    }

    private fun extendTape(content: Pt) {
        val pi = tapePageIndex ?: return
        val start = tapeStart ?: return
        if (state.pageRects.getOrNull(pi) == null) return
        val at = state.toPageSpace(pi, content)
        tapeReach = maxOf(tapeReach, start.distanceTo(at))
        val cfg = configFor(Tool.TAPE)
        val width = if (cfg.scale) cfg.baseWidth else cfg.baseWidth / state.zoom
        if (cfg.tapeMode == TapeMode.FREEHAND && at.distanceTo(tapePath.last()) * state.zoom >= TAPE_STEP) tapePath.add(at)
        val shape = TapeGeometry.laid(cfg.tapeMode, start, at, tapePath.toList(), width)
        val tape = pendingTape ?: TapeItem(shape, cfg.colorOverride ?: inkColor, cfg.tapePattern).also { pendingTape = it }
        tape.shape = shape
        requestRender()
    }

    private fun endTape() {
        val tape = pendingTape
        val pi = tapePageIndex
        val start = tapeStart
        pendingTape = null
        tapePageIndex = null
        tapeStart = null
        mode = PointerMode.IDLE
        // Only a real drag lays tape; a press that stayed within a tap's slop was a tap.
        val laid = tape != null && tapeReach * state.zoom > TAP_SLOP
        if (tape != null && pi != null && laid) {
            if (tape.mode == TapeMode.FREEHAND) {
                val eps = (TapeItem.FREEHAND_TOLERANCE / state.zoom).coerceAtMost(TapeItem.FREEHAND_TOLERANCE)
                tape.shape = tape.shape.copy(points = TapeGeometry.simplify(tape.shape.points, eps))
            }
            val page = state.document.pages[pi]
            addNewItem(page, tape)
            state.appendToCache(page, tape)
            history.push(AddItem(page, tape, state.document.layers))
            state.document.dirty = true
            onContentChanged()
        } else if (pi != null && start != null) {
            // A tap with the tape tool peels the tape under it back, or covers it again.
            peelTapeAt(pi, start)
        }
        tapePath.clear()
        requestRender()
    }

    private fun dropTapeDraft() {
        pendingTape = null
        tapePageIndex = null
        tapeStart = null
        tapePath.clear()
    }

    /** The topmost tape on page [pi] at page point [local], within a fingertip of its edge, or null. */
    private fun tapeAt(pi: Int, local: Pt): TapeItem? {
        val reach = TAPE_TAP_REACH * state.devicePxPerDp / state.zoom
        return state.document.pages.getOrNull(pi)?.items?.lastOrNull { it.omittedBy == 0 && it is TapeItem && it.under(local, reach) } as? TapeItem
    }

    /** Whether the tape at [local] on page [pi] lies over every shape a shape-tool tap there would pick. */
    private fun tapeOnTopAt(pi: Int, local: Pt): Boolean {
        val items = state.document.pages.getOrNull(pi)?.items ?: return false
        val tape = tapeAt(pi, local) ?: return false
        val reach = OUTLINE_GRAB / state.zoom
        val above = items.subList(items.indexOf(tape) + 1, items.size)
        return above.none { state.document.layers.editable(it) && it.omittedBy == 0 && !it.locked && ((it is ShapeItem && it.touches(local, reach)) || (it is ConnectorItem && it.touches(local, reach))) }
    }

    /** Peel back the tape at page point [local] on page [pi], or cover it again; false when there is none. Never an edit. */
    private fun peelTapeAt(pi: Int, local: Pt): Boolean {
        val tape = tapeAt(pi, local) ?: return false
        tape.peeled = !tape.peeled
        if (!state.isLiftedItem(tape)) repairRegion(state.document.pages[pi], tape.paintBounds())
        requestRender()
        return true
    }

    // --- STICKY NOTE ---

    /** The topmost sticky on page [pi] containing page point [local], or null. */
    private fun stickyAt(pi: Int, local: Pt): StickyNoteItem? =
        state.document.pages.getOrNull(pi)?.items?.lastOrNull {
            state.document.layers.editable(it) && it.omittedBy == 0 && it is StickyNoteItem && !it.locked && it.contains(local)
        } as? StickyNoteItem

    /**
     * Toggle a sticky at page point [local] on page [pi]: a collapsed icon expands, the
     * expanded paper's × collapses. True when a toggle happened (the tap is consumed).
     */
    private fun stickyToggleAt(pi: Int, local: Pt): Boolean {
        val item = stickyAt(pi, local) ?: return false
        val page = state.document.pages[pi]
        // Repair the union of both states: collapsing leaves the paper's pixels behind
        // if only the icon is repainted, and expanding leaves the icon's.
        val was = item.paintBounds()
        if (item.collapsed) {
            val before = item.collapsed
            val rectBefore = item.rect
            // An icon parked at the page's far right/bottom would otherwise open its paper
            // off the page; shift it minimally so the whole note stays visible.
            val fitted = StickyNoteItem.fitExpanded(item.rect, state.footprint(page))
            item.collapsed = false
            item.rect = fitted
            val rectShift = if (fitted != rectBefore) fitted else null
            history.push(SetStickyCollapsed(listOf(SetStickyCollapsed.Entry(item, before, false, rectBefore, rectShift))))
            state.document.dirty = true
            repairRegion(page, was.union(item.paintBounds()))
            onContentChanged()
            requestRender()
            return true
        }
        if (item.isCollapseHit(local)) {
            val before = item.collapsed
            item.collapsed = true
            history.push(SetStickyCollapsed(listOf(SetStickyCollapsed.Entry(item, before, true))))
            state.document.dirty = true
            repairRegion(page, was.union(item.paintBounds()))
            onContentChanged()
            requestRender()
            return true
        }
        return false
    }

    /**
     * The paper-color dot of the expanded sticky at page point [local] on page [pi]:
     * open the swatch picker there. True when a dot took the tap.
     */
    private fun stickyColorTapAt(pi: Int, local: Pt): Boolean {
        val item = stickyAt(pi, local)?.takeIf { !it.collapsed && it.isColorHit(local) } ?: return false
        val cb = onStickyColorDot ?: return false
        val hit = item.colorHit()
        val tl = state.contentToViewport(state.fromPageSpace(pi, Pt(hit.x, hit.y)))
        cb(item, pi, Rect(tl.x, tl.y, hit.w * state.zoom, hit.h * state.zoom))
        return true
    }

    /** Place a fresh sticky note centred on content point [content], selected, as one undo step. */
    fun placeStickyNoteAt(content: Pt, color: Rgba = StickyNoteItem.DEFAULT_COLOR): StickyNoteItem? {
        if (layerBlocked()) return null
        val (pi, local) = state.pagePointAt(content) ?: return null
        val page = state.document.pages.getOrNull(pi) ?: return null
        val rect = Rect(local.x - StickyNoteItem.DEFAULT_WIDTH / 2.0, local.y - StickyNoteItem.DEFAULT_HEIGHT / 2.0,
            StickyNoteItem.DEFAULT_WIDTH, StickyNoteItem.DEFAULT_HEIGHT)
        val item = StickyNoteItem(rect, color, collapsed = false, measurer = textMeasurer)
        addNewItem(page, item)
        history.push(AddItem(page, item, state.document.layers))
        state.document.dirty = true
        state.invalidatePage(page)
        setSelection(listOf(Selected(pi, item)))
        refreshSelectionMenu()
        onContentChanged()
        requestRender()
        return item
    }

    // --- MATH STUDIO INSTANCE ---

    private fun mathInstanceAt(pi: Int, local: Pt): com.xnotes.core.model.MathStudioInstanceItem? =
        state.document.pages.getOrNull(pi)?.items?.lastOrNull {
            state.document.layers.editable(it) && it.omittedBy == 0 && it is com.xnotes.core.model.MathStudioInstanceItem && !it.locked && it.contains(local)
        } as? com.xnotes.core.model.MathStudioInstanceItem

    private fun mathInstanceTapAt(pi: Int, local: Pt): Boolean {
        val item = mathInstanceAt(pi, local) ?: return false
        val cb = onMathInstanceTap ?: return false
        return cb(item, pi)
    }

    private fun leanAnchorAt(pi: Int, local: Pt): com.xnotes.core.model.LeanAnchorItem? =
        state.document.pages.getOrNull(pi)?.items?.lastOrNull {
            state.document.layers.editable(it) && it.omittedBy == 0 && it is com.xnotes.core.model.LeanAnchorItem && !it.locked && it.contains(local)
        } as? com.xnotes.core.model.LeanAnchorItem

    private fun leanAnchorTapAt(pi: Int, local: Pt): Boolean {
        val item = leanAnchorAt(pi, local) ?: return false
        val cb = onLeanAnchorTap ?: return false
        return cb(item, pi)
    }

    private fun browserAnchorAt(pi: Int, local: Pt): com.xnotes.core.model.BrowserAnchorItem? =
        state.document.pages.getOrNull(pi)?.items?.lastOrNull {
            state.document.layers.editable(it) && it.omittedBy == 0 && it is com.xnotes.core.model.BrowserAnchorItem && !it.locked && it.contains(local)
        } as? com.xnotes.core.model.BrowserAnchorItem

    private fun browserAnchorTapAt(pi: Int, local: Pt): Boolean {
        val item = browserAnchorAt(pi, local) ?: return false
        val cb = onBrowserAnchorTap ?: return false
        return cb(item, pi)
    }

    fun placeMathInstanceAt(
        content: Pt,
        name: String = com.xnotes.core.model.MathStudioInstanceItem.DEFAULT_NAME,
        color: Rgba = com.xnotes.core.model.MathStudioInstanceItem.DEFAULT_COLOR,
        studioJson: String = "",
    ): com.xnotes.core.model.MathStudioInstanceItem? {
        if (layerBlocked()) return null
        val (pi, local) = state.pagePointAt(content) ?: return null
        val page = state.document.pages.getOrNull(pi) ?: return null
        val rect = com.xnotes.core.model.MathStudioInstanceItem.boxAt(local, name, color, studioJson)
        val item = com.xnotes.core.model.MathStudioInstanceItem(rect, name, color, studioJson)
        addNewItem(page, item)
        history.push(AddItem(page, item, state.document.layers))
        state.document.dirty = true
        state.invalidatePage(page)
        setSelection(listOf(Selected(pi, item)))
        refreshSelectionMenu()
        onContentChanged()
        requestRender()
        return item
    }

    fun renameMathInstance(item: com.xnotes.core.model.MathStudioInstanceItem, name: String, color: Rgba) {
        if (item.name == name && item.color == color) return
        val before = item.snapshotGeometry()
        item.name = name
        item.color = color
        val after = item.snapshotGeometry()
        history.push(TransformItems(listOf(item), listOf(before), listOf(after)))
        state.document.dirty = true
        state.document.pages.firstOrNull { p -> p.items.any { it === item } }?.let { state.invalidatePage(it) }
        onContentChanged()
        requestRender()
    }

    fun storeMathInstanceJson(item: com.xnotes.core.model.MathStudioInstanceItem, json: String) {
        if (item.studioJson == json) return
        item.studioJson = json
        state.document.dirty = true
        // No invalidation needed: icon appearance does not depend on json, but notifying the host
        // schedules the autosave so the instance workspace is written with the note.
        onContentChanged()
    }

    /** Collapse or expand [item], wherever it sits, as one undo step. */
    fun toggleStickyCollapsed(item: StickyNoteItem) {
        val page = state.document.pages.firstOrNull { p -> p.items.any { it === item } } ?: return
        val next = !item.collapsed
        val before = item.collapsed
        val rectBefore = item.rect
        item.collapsed = next
        var rectAfter: Rect? = null
        if (!next) {
            // Expanding from the far edge must not open the paper off the page.
            val fitted = StickyNoteItem.fitExpanded(item.rect, state.footprint(page))
            item.rect = fitted
            if (fitted != rectBefore) rectAfter = fitted
        }
        history.push(SetStickyCollapsed(listOf(SetStickyCollapsed.Entry(item, before, next, rectBefore, rectAfter))))
        state.document.dirty = true
        state.invalidatePage(page)
        onContentChanged()
        requestRender()
    }

    /** Recolor the sticky notes among the current selection. */
    fun setStickyColor(color: Rgba) {
        val stickies = selection.mapNotNull { it.item as? StickyNoteItem }
        if (stickies.isEmpty()) return
        val entries = RecolorSticky.of(stickies, color)
        if (entries.isEmpty()) return
        for (e in entries) e.item.color = e.after
        history.push(RecolorSticky(entries))
        state.document.dirty = true
        val locate = { item: CanvasItem -> state.document.pages.firstOrNull { p -> p.items.any { it === item } } }
        for (e in entries) locate(e.item)?.let { state.invalidatePage(it) }
        onContentChanged()
        requestRender()
    }

    /** Recolor one sticky note (the editor dialog), wherever it sits. */
    fun setStickyColorFor(item: StickyNoteItem, color: Rgba) {
        if (item.color == color) return
        val before = item.color
        item.color = color
        history.push(RecolorSticky(listOf(RecolorSticky.Entry(item, before, color))))
        state.document.dirty = true
        state.document.pages.firstOrNull { p -> p.items.any { it === item } }?.let { state.invalidatePage(it) }
        onContentChanged()
        requestRender()
    }

    /** Ask the host to edit [item]'s text (a dialog); falls back to selecting it. */
    fun editStickyText(item: StickyNoteItem) {
        val pi = state.document.pages.indexOfFirst { p -> p.items.any { it === item } }
        if (pi < 0) return
        if (onStickyEditText?.invoke(item, pi) != true) {
            setSelection(listOf(Selected(pi, item)))
            refreshSelectionMenu()
        }
    }

    /** Commit a host-edited sticky text, recording undo when it changed. */
    fun commitStickyText(item: StickyNoteItem, text: String) {
        if (item.text == text) return
        val old = item.text
        item.text = text
        history.push(EditStickyText(item, old, text))
        state.document.dirty = true
        state.document.pages.firstOrNull { p -> p.items.any { it === item } }?.let { state.invalidatePage(it) }
        onContentChanged()
        requestRender()
    }

    /** Erase the note-local ink of expanded stickies the eraser circle touches; the repaint region, or null. */
    private fun eraseStickyInk(page: Page, cx: Double, cy: Double, radius: Double, kinds: Set<SelectKind>): Rect? {
        var dirty: Rect? = null
        for (item in eraseCandidates(page, cx, cy, radius)) {
            if (!state.document.layers.editable(item) || item.omittedBy != 0 || item !is StickyNoteItem || item.collapsed || item.ink.isEmpty()) continue
            // Circle in note-local coordinates.
            val lx = cx - item.rect.x
            val ly = cy - item.rect.y
            val hit = item.ink.filter { SelectKind.of(it) in kinds && it.intersectsCircle(lx, ly, radius) }
            if (hit.isEmpty()) continue
            if (!eraseStickySnapshots.containsKey(item)) eraseStickySnapshots[item] = item.ink.map { Stroke(it) }
            for (h in hit) item.ink.remove(h)
            val b = item.paintBounds()
            dirty = dirty?.union(b) ?: b
        }
        return dirty
    }

    /** Select the topmost shape on page [pi] whose outline or fill is under page point [local], if any. */
    private fun selectShapeAt(pi: Int, local: Pt) {
        val reach = OUTLINE_GRAB / state.zoom
        val hit = state.document.pages.getOrNull(pi)?.items?.lastOrNull {
            state.document.layers.editable(it) && it.omittedBy == 0 && !it.locked && ((it is ShapeItem && it.touches(local, reach)) || (it is ConnectorItem && it.touches(local, reach)))
        } ?: return
        setSelection(listOf(Selected(pi, hit)))
        refreshSelectionMenu()
    }

    // --- CONNECTORS ---

    /** The connection point within reach of content point [content], on the page under it, with that page. */
    private fun glueHitAt(content: Pt): Pair<Int, Glue.Hit>? {
        val pi = state.pageIndexAtContent(content) ?: return null
        val page = state.document.pages.getOrNull(pi) ?: return null
        return Glue.nearest(page.items, state.toPageSpace(pi, content), dotReach())?.let { pi to it }
    }

    /** How far a route keeps clear of what it goes round: a fixed distance on screen. */
    private fun routeMargin(): Double = ROUTE_MARGIN_DP * state.devicePxPerDp / state.zoom

    /** A hovering pen lights the connection point under it while a connector is armed. */
    private fun hoverConnect(e: MotionEvent): Boolean {
        val on = connecting && mode == PointerMode.IDLE && e.actionMasked != MotionEvent.ACTION_HOVER_EXIT
        val hit = if (on) glueHitAt(state.viewportToContent(Pt(e.x.toDouble(), e.y.toDouble()))) else null
        val hot = hit?.let { listOf(it.first to it.second.point.at) } ?: emptyList()
        if (hot != connectHot) {
            connectHot = hot
            requestRender()
        }
        return on
    }

    /** A press with a connector chip: the connector sets off on the page under it, glued to the point under the pen if any. */
    private fun beginConnector(content: Pt) {
        if (layerBlocked()) return
        val pi = state.pageIndexAtContent(content) ?: return
        val page = state.document.pages[pi]
        clearSelection()
        val width = effectiveShapeWidth()
        val draft = ConnectorDraft.startAt(state.toPageSpace(pi, content), page.items, dotReach()) {
            shapeConfig.startConnector(it, inkColor, width)
        } ?: return
        connectorDraft = draft
        connectorPage = pi
        connectHot = listOfNotNull(draft.connector.start.takeIf { it.glued }?.let { pi to it.at })
        mode = PointerMode.CONNECT
        onSelectionMenu(null)
        requestRender()
    }

    /** The far end follows the pen on the starting page, gluing near a point there, the route planned afresh. */
    private fun extendConnector(content: Pt) {
        val draft = connectorDraft ?: return
        val pi = connectorPage
        val page = state.document.pages.getOrNull(pi) ?: return
        if (state.pageRects.getOrNull(pi) == null) return
        draft.drag(state.toPageSpace(pi, content), page.items, dotReach(), routeMargin())
        val c = draft.connector
        connectHot = listOfNotNull(c.start.takeIf { it.glued }?.let { pi to it.at }, draft.hot?.let { pi to it.point.at })
        requestRender()
    }

    /** Pen up: a connector worth keeping goes on its page and stays selected; a tap picks up what is under it. */
    private fun endConnector() {
        val draft = connectorDraft ?: return
        val pi = connectorPage
        dropConnectorDraft()
        mode = PointerMode.IDLE
        val page = state.document.pages.getOrNull(pi)
        if (page != null && draft.worthKeeping(SHAPE_MIN_DRAG)) {
            val c = draft.connector
            addNewItem(page, c)
            state.appendToCache(page, c)
            history.push(AddItem(page, c, state.document.layers))
            state.document.dirty = true
            onContentChanged()
            setSelection(listOf(Selected(pi, c)))
            refreshSelectionMenu()
        } else if (page != null) {
            selectShapeAt(pi, draft.connector.start.at)
        }
        requestRender()
    }

    private fun dropConnectorDraft() {
        connectorDraft = null
        connectorPage = -1
        connectHot = emptyList()
    }

    /** A cross on every connection point of the pages in view, and a ring on each lit one. */
    private fun drawConnectionMarks(r: Renderer) {
        val ot = com.xnotes.core.infinite.OverlayTessellator
        val accent = state.selectionAccent()
        val view = Rect.fromPoints(state.viewportToContent(Pt.ZERO), state.viewportToContent(Pt(state.viewportW.toDouble(), state.viewportH.toDouble())))
        val pen = Pen(accent, ot.MARK_LINE_PX, cosmetic = true)
        val arm = ot.MARK_PX / 2.0 / state.zoom
        val drawing = connectorDraft?.connector ?: jointEdit?.connector
        var count = 0
        marks@ for (pi in state.pageRects.indices) {
            if (!state.pageRects[pi].intersects(view)) continue
            val page = state.document.pages.getOrNull(pi) ?: continue
            for (item in page.items) {
                if (item.omittedBy != 0 || item === drawing) continue
                for (cp in Glue.points(item)) {
                    val c = state.fromPageSpace(pi, cp.at)
                    r.strokePolyline(listOf(Pt(c.x - arm, c.y - arm), Pt(c.x + arm, c.y + arm)), pen)
                    r.strokePolyline(listOf(Pt(c.x - arm, c.y + arm), Pt(c.x + arm, c.y - arm)), pen)
                    if (++count > MAX_MARKS) break@marks
                }
            }
        }
        for ((pi, p) in connectHot) {
            if (state.pageRects.getOrNull(pi) == null) continue
            val c = state.fromPageSpace(pi, p)
            r.fillCircle(c, ot.HOT_PX / 2.0 / state.zoom, accent)
            r.fillCircle(c, ot.HOT_CORE_PX / 2.0 / state.zoom, ot.DOT_CORE)
        }
    }

    // --- FREE POLYGON ---

    private var polygonDraft: com.xnotes.core.shapes.PolygonDraft? = null
    private var polygonPage: Int? = null

    /** A press with the Free polygon chip: the first starts a draft on its page, each one a corner on release. */
    private fun beginPolygonTap(content: Pt) {
        if (polygonDraft == null) {
            if (layerBlocked()) return
            polygonPage = state.pageIndexAtContent(content) ?: return
            polygonDraft = com.xnotes.core.shapes.PolygonDraft()
            clearSelection()
        }
        mode = PointerMode.POLYGON
        showPolygonDraft(content)
    }

    /** Show the draft as a line through its corners, with a band out to [content] while pressed. */
    private fun showPolygonDraft(content: Pt?) {
        val draft = polygonDraft ?: return
        val pi = polygonPage ?: return
        if (state.pageRects.getOrNull(pi) == null) return
        val pts = draft.preview(content?.let { state.toPageSpace(pi, it) })
        pendingShape = if (pts.size >= 2) shapeConfig.copy(fill = false).placedShape(pts, false, inkColor, effectiveShapeWidth()) else null
        shapePageIndex = pi
        requestRender()
    }

    private fun endPolygonTap(content: Pt, eventTime: Long) {
        val draft = polygonDraft ?: return
        val pi = polygonPage ?: return
        mode = PointerMode.IDLE
        if (state.pageRects.getOrNull(pi) == null) return
        val reach = com.xnotes.core.infinite.OverlayTessellator.DOT_TOUCH_PX / state.zoom
        when (draft.tap(state.toPageSpace(pi, content), eventTime, reach, DOUBLE_TAP_MS)) {
            com.xnotes.core.shapes.PolygonDraft.Outcome.CONTINUE -> showPolygonDraft(null)
            com.xnotes.core.shapes.PolygonDraft.Outcome.CLOSED -> commitPolygon(closed = true)
            com.xnotes.core.shapes.PolygonDraft.Outcome.OPEN -> commitPolygon(closed = false)
        }
    }

    private fun commitPolygon(closed: Boolean) {
        val draft = polygonDraft
        val pi = polygonPage
        polygonDraft = null
        polygonPage = null
        pendingShape = null
        shapePageIndex = null
        if (draft != null && pi != null && draft.points.size >= (if (closed) 3 else 2)) {
            val page = state.document.pages[pi]
            val shape = shapeConfig.placedShape(draft.points, closed, inkColor, effectiveShapeWidth())
            addNewItem(page, shape)
            state.appendToCache(page, shape)
            history.push(AddItem(page, shape, state.document.layers))
            state.document.dirty = true
            onContentChanged()
            setSelection(listOf(Selected(pi, shape)))
            refreshSelectionMenu()
        }
        requestRender()
    }

    /** End a draft something else interrupts: two corners or more stay, as an open line. */
    fun finishPolygonDraft() {
        if (polygonDraft != null) commitPolygon(closed = false)
    }

    // --- TABLE (drawn) ---

    private fun beginTable(content: Pt) {
        if (layerBlocked()) return
        val pageIndex = state.pageIndexAtContent(content) ?: return
        // Off-selection press with the table tool: like the shape tool, drop the current selection so
        // dragging out a new table also clears the old one (a tap makes nothing; endTable gates it).
        clearSelection()
        val d = tableToolDefaults()
        tableDrawStart = state.toPageSpace(pageIndex, content)
        pendingTable = TableItem.create(Rect(tableDrawStart.x, tableDrawStart.y, 0.0, 0.0), d.cols, d.rows, d.color ?: inkColor, d.look.width).also { d.look.applyTo(it) }
        tableDrawPageIndex = pageIndex
        mode = PointerMode.TABLE_DRAW
        requestRender()
    }

    private fun extendTable(content: Pt) {
        val table = pendingTable ?: return
        val pi = tableDrawPageIndex ?: return
        if (state.pageRects.getOrNull(pi) == null) return
        table.rect = Rect.fromPoints(tableDrawStart, state.toPageSpace(pi, content))
        requestRender()
    }

    private fun endTable() {
        val table = pendingTable
        val pi = tableDrawPageIndex
        if (table != null && pi != null && table.rect.w > SHAPE_MIN_DRAG && table.rect.h > SHAPE_MIN_DRAG) {
            val page = state.document.pages[pi]
            addNewItem(page, table)
            state.appendToCache(page, table)
            history.push(AddItem(page, table, state.document.layers))
            state.document.dirty = true
            onContentChanged()
            selectSingle(pi, table)
        }
        pendingTable = null
        tableDrawPageIndex = null
        mode = PointerMode.IDLE
        requestRender()
    }

    // --- TEXT ---

    /**
     * A press with the Text tool (and no edit already open). Tapping an existing legacy
     * box is the text box tool's business; here everything routes to the inline-flow
     * caret (tap = place caret / toggle checkbox / fill empty lines, drag = select).
     */
    private fun beginTextGesture(content: Pt, viewport: Pt) {
        clearSelection()
        mode = PointerMode.FLOW_TEXT
        flowText?.pressAt(content, viewport)
        requestRender()
    }

    /**
     * A press with the Text box tool while nothing is being typed. The selected box's handles and
     * body come first: a handle resizes, a drag on it moves it, a tap on it opens it for typing.
     * Another box is selected and moves with the drag. Off every box a press only puts a selection
     * away, and with none it begins a tap-or-drag for a new box ([endTextDrag] decides which).
     */
    private fun beginTextBoxGesture(content: Pt) {
        if (tryGrabSelectionHandle(content)) return
        val stickyPage = state.pageIndexAtContent(content)
        if (stickyPage != null) {
            val local = state.toPageSpace(stickyPage, content)
            stickyAt(stickyPage, local)?.takeIf { !it.collapsed }?.let {
                when {
                    it.isCollapseHit(local) -> stickyToggleAt(stickyPage, local)
                    it.isColorHit(local) -> stickyColorTapAt(stickyPage, local)
                    else -> startStickyEdit(it, stickyPage)
                }
                mode = PointerMode.IDLE
                return
            }
        }
        if (selectionChromeBox()?.contains(content) == true) {
            // A formula is edited as LaTeX from its selection menu, so a tap on it only moves it.
            val opens = (selection.singleOrNull()?.item as? TextItem)?.math == false
            beginMove(content)
            textTapEdits = opens
            textTapAt = content
            return
        }
        val pi = state.pageIndexAtContent(content)
        val hit = pi?.let { textBoxAt(it, state.toPageSpace(it, content)) }
        if (pi != null && hit != null) {
            setSelection(listOf(Selected(pi, hit)))
            beginMove(content)
            return
        }
        if (selection.isNotEmpty()) {
            clearSelection()
            mode = PointerMode.IDLE
            return
        }
        pi ?: return
        mode = PointerMode.TEXT_DRAG
        textDragPageIndex = pi
        textDragStart = content
        textDragRect = null
        requestRender()
    }

    /** The topmost text box at page point [local] that can be picked up. */
    private fun textBoxAt(pi: Int, local: Pt): TextItem? =
        state.document.pages.getOrNull(pi)?.items?.lastOrNull {
            state.document.layers.editable(it) && it.omittedBy == 0 && it is TextItem && !it.locked && it.contains(local)
        } as? TextItem

    private fun extendTextDrag(content: Pt) {
        textDragRect = Rect.fromPoints(textDragStart, content)
        requestRender()
    }

    /**
     * Finish a tap-or-drag. A tap starts a box that hugs its text, its first line where the tap
     * landed. A drag across draws the box itself: its text wraps at that width from then on.
     */
    private fun endTextDrag(content: Pt) {
        val pi = textDragPageIndex
        textDragRect = null
        mode = PointerMode.IDLE
        if (state.pageRects.getOrNull(pi) == null) return
        val d = boxDefaults
        val startLocal = state.toPageSpace(pi, textDragStart)
        val rect = Rect.fromPoints(startLocal, state.toPageSpace(pi, content))
        val item = if (rect.w * state.zoom >= TEXT_DRAG_SLOP) {
            val w = (rect.w - 2 * TextItem.PAD_X).coerceAtLeast(MIN_BOX_TEXT_WIDTH)
            TextItem(Pt(rect.left + TextItem.PAD_X, rect.top + TextItem.PAD_Y), w, "", d.color, d.sizePt, d.face, textMeasurer)
        } else {
            val line = textMeasurer.lineHeight(FontSpec(d.sizePt, d.face))
            TextItem(Pt(startLocal.x, startLocal.y - line / 2.0), text = "", rgba = d.color, pointSize = d.sizePt, face = d.face, measurer = textMeasurer, autoWidth = true)
        }
        item.box = d.box
        startEditing(item, pi, isNew = true, at = null)
    }

    /**
     * Begin typing in [item]: the caret goes to content point [at], or to the end of the text. A
     * new box goes on its page now, so each stretch of typing in it is a step undo can take back.
     */
    internal fun startEditing(item: TextItem, pi: Int, isNew: Boolean, at: Pt? = null) {
        val ft = flowText ?: return
        if (isNew && layerBlocked()) return
        val page = state.document.pages.getOrNull(pi) ?: return
        commitTextEdit()
        ft.endSession() // the note's own text, if its caret was open
        val wasSelected = selection.any { it.item === item }
        editingText = item
        editingIsNew = isNew
        editingPageIndex = pi
        editingWas = item.paintBounds()
        editingAdd = null
        editingCaptionOf = null
        if (isNew) {
            addNewItem(page, item)
            editingAdd = AddItem(page, item, state.document.layers).also { history.push(it) }
            state.document.dirty = true
        }
        val surface = BoxSurface(state, item, pi) { onBoxEdited() }
        editingSurface = surface
        item.revealedMath = boxReveal
        // The style bar / next new box follow the box being edited.
        textFace = item.face
        textPointSize = item.pointSize
        // Typing shows no selection: the box is lifted as the one being typed in instead.
        clearSelection()
        if (!isNew && !wasSelected) repairTextRegion(page, item)
        ft.retarget(surface)
        if (at != null) ft.tapAt(at) else ft.startSession(FlowRange.caret(item.flow.endPos()))
        onBoxTyping(true)
        requestRender()
    }

    /** An edit landed in the box being typed in, which has set its text again. */
    private fun onBoxEdited() {
        state.document.dirty = true
        requestRender()
    }

    /** Whether a press at [content] belongs to the caret of the box being typed in: on the box, or on a handle of its selection. */
    private fun pressTypes(content: Pt, viewport: Pt): Boolean {
        val item = editingText ?: return false
        if (flowText?.grabsHandle(viewport) == true) return true
        if (state.pageIndexAtContent(content) != editingPageIndex) return false
        return item.bounds().contains(state.toPageSpace(editingPageIndex, content))
    }

    /** Open the in-place editor on [item]'s text (the paper stays cached under an opaque field). */
    private fun startStickyEdit(item: StickyNoteItem, pi: Int) {
        commitTextEdit()
        editingSticky = item
        editingStickyOldText = item.text
        editingStickyPage = pi
        onTextEditStart(editingField())
        requestRender()
    }

    /** Repaint a sticky note's region in place after an edit, like the text-box smart path. */
    private fun repairStickyRegion(page: Page, item: StickyNoteItem) {
        if (!state.repairRegion(page, item.paintBounds().outset(REPAIR_PAD))) state.invalidatePage(page)
    }

    /** Keep the model in sync with the live editor field of a label, sticky or table cell. */
    fun updateEditingText(text: String) {
        editingTableCell?.let { table ->
            if (editingTableRow in 0 until table.rows && editingTableCol in 0 until table.cols) {
                table.setCell(editingTableCol, editingTableRow, text)
                // Keyboard-entered text is white; only an untouched converted cell keeps its ink colour.
                table.setCellTextColor(
                    editingTableRow, editingTableCol,
                    if (text == editingTableOriginalText) editingTableOriginalColor else null,
                )
            }
            // Keep the host's EditingField (and any external text sync/dictation) in step with the
            // cell text; the overlay suppresses re-seeding when the text came from its own IME.
            onTextEditStart(editingField())
            return
        }
        editingLabel?.let { shape ->
            shape.label = shape.label?.withText(text)
            // The lines stay centred on the shape, so the field moves as they wrap.
            onTextEditStart(editingField())
            return
        }
        editingSticky?.let {
            it.text = text
            return
        }
    }

    /**
     * Pan the document while a label or sticky edit stays open: a one-finger drag over the editor
     * scrolls the page (the overlay re-tracks the field through [editingField]) instead of scrolling
     * the field's own text. [dxFinger]/[dyFinger] are viewport-space finger deltas; the content
     * follows the finger, as in [extendPan]. A plain drag with no fling/overscroll.
     */
    fun panWhileEditing(dxFinger: Double, dyFinger: Double) {
        if (editingLabel == null && editingSticky == null && editingTableCell == null) return
        state.scrollBy(-dxFinger, -dyFinger)
        onViewChanged()
        requestRender()
    }

    /** Current on-screen geometry of the editor field, or null when not editing. */
    fun editingField(): EditingField? {
        editingTableCell?.let { table ->
            val pi = editingTablePage
            if (state.pageRects.getOrNull(pi) == null) return null
            if (editingTableRow !in 0 until table.rows || editingTableCol !in 0 until table.cols) return null
            val cell = table.cellRect(editingTableRow, editingTableCol)
            val pad = table.cellPadding.coerceIn(0.0, minOf(cell.w, cell.h) * 0.35)
            val fontPx = table.cellFontPx(editingTableRow)
            val lineH = fontPx * 1.25
            val topInCell = ((cell.h - lineH) / 2.0).coerceAtLeast(0.0)
            val tl = state.contentToViewport(state.fromPageSpace(pi, Pt(cell.left + pad, cell.top + topInCell)))
            return EditingField(
                x = tl.x,
                y = tl.y,
                width = (cell.w - pad * 2.0).coerceAtLeast(16.0),
                height = (cell.h - topInCell - pad * 0.25).coerceAtLeast(lineH),
                fontPx = fontPx,
                zoom = state.zoom,
                face = FontFace.SANS,
                rgba = table.cellTextColor(editingTableRow, editingTableCol),
                text = table.cell(editingTableCol, editingTableRow),
                rotation = state.rotationDeg.toDouble(),
                bold = table.headerRow && editingTableRow == 0,
                // Baked table cells are right-aligned; the live field must sit at the same edge.
                align = com.xnotes.core.pal.HAlign.RIGHT,
                session = tableEditSession,
                singleLine = true,
            )
        }
        editingLabel?.let { return labelField(it) }
        editingSticky?.let { sticky ->
            if (state.pageRects.getOrNull(editingStickyPage) == null) return null
            val box = sticky.textBox()
            val topLeft = state.contentToViewport(state.fromPageSpace(editingStickyPage, Pt(box.x, box.y)))
            return EditingField(
                x = topLeft.x,
                y = topLeft.y,
                width = box.w,
                height = box.h,
                fontPx = StickyNoteItem.TEXT_SIZE * com.xnotes.platform.AndroidText.POINTS_TO_PX,
                zoom = state.zoom,
                face = FontFace.SANS,
                rgba = sticky.textColor(),
                text = sticky.text,
                rotation = state.rotationDeg.toDouble(),
                fill = sticky.paperColor(),
            )
        }
        return null
    }

    /** Commit the cell edit, restoring the baked text and recording one undo step when it changed. */
    private fun commitTableCellEdit(finalText: String?, select: Boolean) {
        val table = editingTableCell ?: return
        val pi = editingTablePage
        val row = editingTableRow
        val col = editingTableCol
        val before = editingTableBefore
        if (finalText != null && row in 0 until table.rows && col in 0 until table.cols) {
            table.setCell(col, row, finalText)
            table.setCellTextColor(
                row, col,
                if (finalText == editingTableOriginalText) editingTableOriginalColor else null,
            )
        }
        table.editingCell = null
        editingTableCell = null
        editingTablePage = -1
        editingTableRow = -1
        editingTableCol = -1
        editingTableBefore = null
        editingTableOriginalText = null
        editingTableOriginalColor = TableItem.DEFAULT_CELL_TEXT
        val changed = before != null && table.snapshotGeometry() != before
        if (changed) {
            val after = table.snapshotGeometry()
            history.push(TransformItems(listOf(table), listOf(before!!), listOf(after)))
            state.document.dirty = true
            if (row in 0 until table.rows && col in 0 until table.cols) repairTableCell(table, pi, row, col)
            onContentChanged()
        } else if (row in 0 until table.rows && col in 0 until table.cols) {
            repairTableCell(table, pi, row, col)
        }
        onTextEditEnd()
        requestRender()
        if (select) {
            setSelection(listOf(Selected(pi, table)))
            refreshSelectionMenu()
        }
    }

    /**
     * End the typing (a press off the box, Back, a tool switch) with the text as it stands. A box
     * left empty is dropped: a new one as if it had never been, one that held text in a single
     * step that undo puts back with its words. With [select] the box is left selected, so it can
     * be moved or resized at once. The single source of truth for ending an edit.
     */
    fun commitTextEdit(finalText: String? = null, restoreTool: Boolean = false, select: Boolean = false) {
        if (editingTableCell != null) return commitTableCellEdit(finalText, select)
        if (editingLabel != null) return commitLabelEdit(finalText)
        editingSticky?.let { sticky ->
            finalText?.let { sticky.text = it }
            val pi = editingStickyPage
            val page = state.document.pages.getOrNull(pi)
            // An empty note stays a note: only a change is recorded, never a deletion.
            if (page != null && sticky.text != editingStickyOldText) {
                history.push(EditStickyText(sticky, editingStickyOldText, sticky.text))
                state.document.dirty = true
                onContentChanged()
            }
            editingSticky = null
            editingStickyOldText = ""
            editingStickyPage = -1
            page?.let { repairStickyRegion(it, sticky) }
            onTextEditEnd()
            requestRender()
            if (restoreTool) {
                val back = toolBeforeText
                toolBeforeText = null
                if (back != null && back != Tool.TEXT_BOX && tool == Tool.TEXT_BOX) setTool(back)
            }
            return
        }
        val item = editingText ?: return
        val surface = editingSurface
        val add = editingAdd
        val was = editingWas
        val pi = editingPageIndex
        val isNew = editingIsNew
        val captionOf = editingCaptionOf
        // Let go first: ending the session reports back, and must find nothing left to end.
        editingText = null
        editingIsNew = false
        editingCaptionOf = null
        editingPageIndex = -1
        editingSurface = null
        editingAdd = null
        editingWas = null
        // Ends the session, which records the typing still open as its last step.
        flowText?.retarget(null)
        // With the caret gone every formula closes over its source again.
        item.revealedMath = { -1 }
        if (finalText != null) item.text = finalText
        item.reflow()
        val page = state.document.pages.getOrNull(pi)
        val onPage = page != null && page.items.any { it === item }
        var selected = false
        if (page != null && onPage) {
            if (item.text.isBlank()) {
                val steps = history.takeLastWhile { it === add || (surface != null && it in surface.recorded) }
                page.items.removeAll { it === item }
                if (!isNew) history.push(CompositeCommand(steps + EraseItems(listOf(page to item))))
            } else {
                followTyped(page, item, was)
                // A new caption joins the image or shape it was made for in one group.
                val target = captionOf?.takeIf { isNew && page.items.any { t -> t === it } }
                if (target != null) {
                    val id = target.group ?: com.xnotes.core.model.Groups.nextId(state.document.pages.flatMap { p -> p.items })
                    history.push(Regroup(listOf(target, item), id).also { it.redo() })
                }
                selected = select
            }
            state.document.dirty = true
            onContentChanged()
        }
        // It is unlifted now, so it bakes back in where it stands and off where it stood.
        page?.let {
            val region = (was?.union(item.paintBounds()) ?: item.paintBounds()).outset(REPAIR_PAD)
            if (!state.repairRegion(it, region)) state.invalidatePage(it)
        }
        onBoxTyping(false)
        if (selected) {
            setSelection(listOf(Selected(pi, item)))
            refreshSelectionMenu()
        }
        requestRender()
        // Finishing an edit (tap outside / Escape / Back) re-arms whatever tool the text tool replaced,
        // so the pen/highlighter/pan is back without a manual switch. Skipped when the commit is itself
        // a tool switch (setTool passes restoreTool = false), which already arms the chosen tool.
        if (restoreTool) {
            val back = toolBeforeText
            toolBeforeText = null
            if (back != null && back != Tool.TEXT_BOX && tool == Tool.TEXT_BOX) setTool(back)
        }
    }

    /** A box that grew or shrank as it was typed in takes the connectors glued to it along. */
    private fun followTyped(page: Page, item: TextItem, was: Rect?) {
        if (was == null || was == item.paintBounds()) return
        val present = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<CanvasItem, Boolean>()).apply { addAll(page.items) }
        val follow = GlueFollow.of(listOf(item), page.items, { it in present }, rigid = false, pin = false)
        if (follow.isEmpty) return
        val before = follow.items.map { it.paintBounds() }
        follow.follow(Affine.IDENTITY)
        history.push(TransformItems(follow.items, follow.startSnapshots, follow.items.map { it.snapshotGeometry() }))
        for ((i, c) in follow.items.withIndex()) repairRegion(page, before[i].union(c.paintBounds()))
    }

    /** Typing was cut short by undo taking the box itself away: let go of it without a trace. */
    fun dropTypingIfGone() {
        val item = editingText ?: return
        val page = state.document.pages.getOrNull(editingPageIndex)
        if (page != null && page.items.any { it === item }) return
        editingText = null
        editingIsNew = false
        editingPageIndex = -1
        editingSurface = null
        editingAdd = null
        editingWas = null
        flowText?.retarget(null)
        item.revealedMath = { -1 }
        item.reflow()
        onBoxTyping(false)
        requestRender()
    }

    /**
     * Repaint only the text box's region of the ink cache in place — the eraser/selection smart
     * path ([CanvasState.repairRegion]) — instead of a full-page rebuild, which flickered the whole
     * ink layer on every edit start/commit. The box is excluded while lifted (editing) and painted
     * back once unlifted, per isLiftedItem. Falls back to a rebuild only when there is no live cache.
     */
    private fun repairTextRegion(page: Page, box: TextItem) {
        if (!state.repairRegion(page, box.paintBounds().outset(REPAIR_PAD))) state.invalidatePage(page)
    }

    // --- text boxes and labels: what the style controls act on ---

    /** The text box being typed in, or the lone selected one: what the format strip styles. */
    fun activeTextItem(): TextItem? = editingText ?: (selection.singleOrNull()?.item as? TextItem)

    /** The page [activeTextItem] is on. */
    fun activeTextPage(): Int = if (editingText != null) editingPageIndex else selection.singleOrNull()?.pageIndex ?: -1

    /** Whether the selection is one text box, which the pencil opens. */
    fun canEditSelectedText(): Boolean = (selection.singleOrNull()?.item as? TextItem)?.locked == false

    /** Where to anchor a label's style bar and the label's current style, or null when none is being typed. */
    fun computeTextBar(): TextBar? {
        val shape = editingLabel ?: return null
        val f = editingField() ?: return null
        val l = shape.label ?: return null
        return TextBar(f.screenBounds(), l.style.face, l.style.pointSize, l.style.rgba, editing = true)
    }

    fun setTextFace(face: FontFace) {
        textFace = face
        restyleLabel { it.copy(face = face) }
    }

    fun setTextPointSize(size: Double) {
        val s = size.coerceIn(TEXT_MIN_PT, TEXT_MAX_PT)
        textPointSize = s
        restyleLabel { it.copy(pointSize = s) }
    }

    /** Set the ink colour (for new strokes) and recolour the label being typed, if any. */
    fun pickInk(c: Rgba) {
        inkColor = c
        restyleLabel { it.copy(rgba = c) }
    }

    /**
     * Record [edit], already applied to [item]'s text or frame from outside a typing session (the
     * format strip on a selected box, its Style menu), and repaint where the box was and is.
     */
    fun recordBoxChange(item: TextItem, pageIndex: Int, was: Rect, edit: Command) {
        val page = state.document.pages.getOrNull(pageIndex) ?: return
        history.push(edit)
        state.document.dirty = true
        if (selection.any { it.item === item }) {
            selObb = selectionBox()
            refreshSelectionMenu()
        } else {
            repairRegion(page, was.union(item.paintBounds()).outset(REPAIR_PAD))
        }
        onContentChanged()
        requestRender()
    }

    /** Restyle the label being typed, false when none is; the whole edit is one undo step, taken at commit. */
    private fun restyleLabel(change: (TextStyle) -> TextStyle): Boolean {
        val shape = editingLabel ?: return false
        val l = shape.label ?: return false
        shape.label = l.withStyle(change(l.style))
        onTextEditStart(editingField())
        requestRender()
        return true
    }

    // --- connectors following what they join ---

    /**
     * Collect, page by page, the connectors glued to what the gesture starting now moves (the
     * selection), and lift them out of the cache: the overlay draws them live
     * until [endFollow]. [rigid] for a move, turn or resize; [pin] unless a lone connector lets go.
     */
    private fun beginFollow(rigid: Boolean, pin: Boolean) {
        val out = ArrayList<Pair<Int, GlueFollow>>()
        for ((pi, sels) in selection.groupBy { it.pageIndex }) {
            val page = state.document.pages.getOrNull(pi) ?: continue
            val present = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<CanvasItem, Boolean>()).apply { addAll(page.items) }
            val f = GlueFollow.of(sels.map { it.item }, page.items, { it in present }, rigid, pin)
            if (!f.isEmpty) out += pi to f
        }
        follows = out
        followed = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<CanvasItem, Boolean>()).apply { for ((_, f) in out) addAll(f.items) }
        followedFrom = out.map { (_, f) -> f.items.map { it.paintBounds() }.fold(null as Rect?) { a, b -> a?.union(b) ?: b } ?: Rect(0.0, 0.0, 0.0, 0.0) }
        for ((i, pf) in out.withIndex()) state.document.pages.getOrNull(pf.first)?.let { repairRegion(it, followedFrom[i]) }
    }

    /** The connectors the gesture placed, from how it found them to how they are, as one undoable step; null when none. */
    private fun followCommand(): Command? {
        val items = follows.flatMap { it.second.items }
        if (items.isEmpty()) return null
        return TransformItems(items, follows.flatMap { it.second.startSnapshots }, items.map { it.snapshotGeometry() })
    }

    /** Put the connectors a gesture placed back into the cache, where they were and where they are. */
    private fun endFollow() {
        if (follows.isEmpty()) return
        val done = follows
        val was = followedFrom
        follows = emptyList()
        followed = emptySet()
        followedFrom = emptyList()
        for ((i, pf) in done.withIndex()) {
            val page = state.document.pages.getOrNull(pf.first) ?: continue
            repairRegion(page, was[i])
            for (c in pf.second.items) repairRegion(page, c.paintBounds())
        }
    }

    // --- sliding a line's label ---

    /** A press on the label of a lone line or connector slides it along; true when it did. */
    private fun trySlideLabel(content: Pt): Boolean {
        val sel = selection.singleOrNull() ?: return false
        val item = sel.item as? Labelled ?: return false
        if (!item.labelSlides || state.pageRects.getOrNull(sel.pageIndex) == null) return false
        if (!item.labelContains(state.toPageSpace(sel.pageIndex, content))) return false
        slideSel = sel
        slideBefore = item.snapshotGeometry()
        mode = PointerMode.SLIDE
        onSelectionMenu(null)
        return true
    }

    private fun extendSlide(content: Pt) {
        val sel = slideSel ?: return
        val item = sel.item as? Labelled ?: return
        if (state.pageRects.getOrNull(sel.pageIndex) == null) return
        slideBefore?.let { item.restoreGeometry(it) }
        item.slideLabel(state.toPageSpace(sel.pageIndex, content))
        selObb = selectionBox()
        requestRender()
    }

    private fun endSlide() {
        val item = slideSel?.item
        val before = slideBefore
        slideSel = null
        slideBefore = null
        if (item != null && before != null && item.snapshotGeometry() != before) {
            history.push(TransformItems(listOf(item), listOf(before), listOf(item.snapshotGeometry())))
            state.document.dirty = true
            onContentChanged()
        }
        selObb = selectionBox()
        mode = PointerMode.IDLE
        refreshSelectionMenu()
        requestRender()
    }

    // --- a lone connector's own handles ---

    private fun beginJoint(sel: Selected, edit: ConnectorEdit, content: Pt) {
        jointEdit = edit
        jointPage = sel.pageIndex
        jointDownAt = content
        jointMoved = false
        beginFollow(rigid = false, pin = false)
        mode = PointerMode.JOINT
        onSelectionMenu(null)
        requestRender()
    }

    private fun extendJoint(content: Pt) {
        val edit = jointEdit ?: return
        val page = state.document.pages.getOrNull(jointPage) ?: return
        if (state.pageRects.getOrNull(jointPage) == null) return
        // A handle is small: a press that wobbles a pixel or two is still a tap.
        if (!jointMoved && content.distanceTo(jointDownAt) * state.zoom < LONG_PRESS_SLOP) return
        jointMoved = true
        edit.drag(state.toPageSpace(jointPage, content), page.items, dotReach(), routeMargin())
        for ((_, f) in follows) f.follow(Affine.IDENTITY)
        connectHot = listOfNotNull(edit.hot?.let { jointPage to it.point.at })
        selObb = selectionBox()
        requestRender()
    }

    /** Pen up: a drag is one undo step; a tap changes nothing, and a second on a waypoint removes it. */
    private fun endJoint(eventTime: Long) {
        val edit = jointEdit ?: return
        val c = edit.connector
        val removing = !jointMoved && edit.grab == ConnectorEdit.Grab.WAYPOINT && edit.index == lastWaypointTap &&
            eventTime - lastWaypointTapAt <= DOUBLE_TAP_MS
        if (!jointMoved) {
            edit.restore()
            for ((_, f) in follows) f.restore()
            if (removing) {
                c.removeWaypoint(edit.index)
                for ((_, f) in follows) f.follow(Affine.IDENTITY)
            }
            lastWaypointTap = if (edit.grab == ConnectorEdit.Grab.WAYPOINT && !removing) edit.index else -1
            lastWaypointTapAt = eventTime
        } else {
            lastWaypointTap = -1
        }
        if (jointMoved || removing) {
            val cmds = listOfNotNull(TransformItems(listOf(c), listOf(edit.before), listOf(c.snapshotGeometry())), followCommand())
            history.push(cmds.singleOrNull() ?: CompositeCommand(cmds))
            state.document.dirty = true
            onContentChanged()
        }
        jointEdit = null
        jointPage = -1
        connectHot = emptyList()
        endFollow()
        selObb = selectionBox()
        mode = PointerMode.IDLE
        refreshSelectionMenu()
        requestRender()
    }

    /** True when the lone selection is a connector whose route can be planned afresh. */
    fun canRerouteSelection(): Boolean =
        (loneConnector()?.item as? ConnectorItem)?.let { !it.locked && (it.routing.orthogonal || it.waypoints.isNotEmpty()) } == true

    /** Plan the lone connector's route afresh round what is in its way, as one undo step. */
    fun rerouteSelection() {
        val sel = loneConnector() ?: return
        val c = sel.item as ConnectorItem
        val page = state.document.pages.getOrNull(sel.pageIndex) ?: return
        beginFollow(rigid = false, pin = false)
        val before = c.snapshotGeometry()
        Glue.reroute(c, page.items, routeMargin())
        for ((_, f) in follows) f.follow(Affine.IDENTITY)
        val cmds = listOfNotNull(TransformItems(listOf(c), listOf(before), listOf(c.snapshotGeometry())), followCommand())
        history.push(cmds.singleOrNull() ?: CompositeCommand(cmds))
        endFollow()
        state.document.dirty = true
        selObb = selectionBox()
        onContentChanged()
        refreshSelectionMenu()
        requestRender()
    }

    /** True when the selection can be mirrored: it holds no text, which would read backwards. */
    fun canMirrorSelection(): Boolean = selection.isNotEmpty() && selection.all { it.item.mirrorable }

    /** Mirror the selection about its box's centre, left to right or [upsideDown] on screen, as one undo step. */
    fun mirrorSelection(upsideDown: Boolean) {
        if (!canMirrorSelection()) return
        val box = selObb ?: return
        val world = if (upsideDown) Affine.scaleAbout(box.center, 1.0, -1.0) else Affine.scaleAbout(box.center, -1.0, 1.0)
        val members = selection.toList()
        val before = members.map { it.item.snapshotGeometry() }
        beginFollow(rigid = true, pin = true)
        for (sel in members) {
            if (state.pageRects.getOrNull(sel.pageIndex) == null) continue
            sel.item.applyTransform(state.affineToPageSpace(sel.pageIndex, world))
        }
        for ((pi, f) in follows) {
            if (state.pageRects.getOrNull(pi) == null) continue
            f.follow(state.affineToPageSpace(pi, world))
        }
        for ((_, f) in follows) f.settle()
        val tx = TransformItems(members.map { it.item }, before, members.map { it.item.snapshotGeometry() })
        val cmds = listOfNotNull(tx, followCommand(), reassignSelectionPages())
        history.push(cmds.singleOrNull() ?: CompositeCommand(cmds))
        endFollow()
        state.document.dirty = true
        // Members stay lifted, so only the box needs to follow: mirrored about its own centre.
        selObb = if ((selection.singleOrNull()?.item as? ShapeItem)?.frameObb() != null) selectionBox() else box.copy(angle = -box.angle)
        onContentChanged()
        refreshSelectionMenu()
        requestRender()
    }

    /** The selection box's width and height in page units, or null when the selection has no box to size (a lone connector or table). */
    fun selectionSize(): Pair<Double, Double>? {
        if (loneConnector() != null || singleSelectedTable() != null) return null
        val box = selObb ?: return null
        return box.halfW * 2.0 to box.halfH * 2.0
    }

    /** Scale the selection about its box's centre, along the box's own axes, to [w] by [h], as one undo step. A flat side keeps its size. */
    fun resizeSelection(w: Double, h: Double) {
        val (bw, bh) = selectionSize() ?: return
        val box = selObb ?: return
        if (w <= 0.0 || h <= 0.0) return
        val world = Affine.scaleAlongAxes(box.center, box.angle, if (bw > 0.0) w / bw else 1.0, if (bh > 0.0) h / bh else 1.0)
        val members = selection.toList()
        val before = members.map { it.item.snapshotGeometry() }
        val mixed = isMixedSelection(members.map { it.item })
        beginFollow(rigid = true, pin = true)
        for (sel in members) {
            if (state.pageRects.getOrNull(sel.pageIndex) == null) continue
            sel.item.applySelectionTransform(state.affineToPageSpace(sel.pageIndex, world), mixed)
        }
        for ((pi, f) in follows) {
            if (state.pageRects.getOrNull(pi) == null) continue
            f.follow(state.affineToPageSpace(pi, world))
        }
        for ((_, f) in follows) f.settle()
        val tx = TransformItems(members.map { it.item }, before, members.map { it.item.snapshotGeometry() })
        val cmds = listOfNotNull(tx, followCommand(), reassignSelectionPages())
        history.push(cmds.singleOrNull() ?: CompositeCommand(cmds))
        endFollow()
        state.document.dirty = true
        selObb = selectionBox()
        onContentChanged()
        refreshSelectionMenu()
        requestRender()
    }

    /** A lone connector's own chrome: its ends (solid when glued), middle segments, waypoints and stretch middles. */
    private fun drawConnectorChrome(r: Renderer) {
        if (mode == PointerMode.MOVE) return
        val sel = loneConnector() ?: return
        if (state.pageRects.getOrNull(sel.pageIndex) == null) return
        val c = sel.item as ConnectorItem
        val page = state.document.pages[sel.pageIndex]
        val ot = com.xnotes.core.infinite.OverlayTessellator
        val accent = state.selectionAccent(sel.pageIndex)
        val z = state.zoom
        fun at(p: Pt) = state.fromPageSpace(sel.pageIndex, p)
        for (d in c.midpointDots()) r.fillCircle(at(d), ot.EDGE_DOT_PX / 2.0 / z, accent.withAlpha(140))
        val half = ot.HANDLE_PX / 2.0 / z
        for (h in c.segmentHandles()) {
            val p = at(h)
            r.fillRect(Rect(p.x - half, p.y - half, 2 * half, 2 * half), accent)
        }
        for (w in c.waypoints) {
            r.fillCircle(at(w), ot.VERTEX_DOT_PX / 2.0 / z, accent)
            r.fillCircle(at(w), ot.VERTEX_CORE_PX / 2.0 / z, ot.DOT_CORE)
        }
        for (end in listOf(c.start, c.end)) {
            r.fillCircle(at(end.at), ot.END_PX / 2.0 / z, accent)
            val glued = end.target?.let { t -> page.items.any { it === t } } == true
            if (!glued) r.fillCircle(at(end.at), ot.END_CORE_PX / 2.0 / z, ot.DOT_CORE)
        }
    }

    // --- shape labels ---

    /** True when the selection is a shape that can take a label; a shape grouped with its caption counts as alone. */
    fun canLabelSelection(): Boolean = (singleSelectedItem() as? Labelled)?.let { it.takesLabel && !it.locked } == true

    /** True when that shape's label already has words. */
    fun selectionHasLabel(): Boolean = (singleSelectedItem() as? Labelled)?.label?.text?.isNotBlank() == true

    /** Type the selected shape's label; a shape grouped with its caption counts as selected alone. */
    fun labelSelection() {
        val shape = singleSelectedItem() as? Labelled ?: return
        val pi = selection.firstOrNull()?.pageIndex ?: return
        if (shape.takesLabel && !shape.locked) startLabelEdit(shape, pi)
    }

    /**
     * Open the overlay on [shape]'s label, giving it one in the text box defaults if it has none.
     * The shape is lifted out of the cache and drawn live without its words while the field shows them.
     */
    private fun startLabelEdit(shape: Labelled, pi: Int) {
        commitTextEdit()
        flowText?.endSession()
        clearSelection()
        val page = state.document.pages.getOrNull(pi) ?: return
        editingLabel = shape
        labelPageIndex = pi
        labelBefore = shape.label
        val l = shape.label ?: ShapeLabel("", ShapeLabel.styleFor(shape, textPointSize, textFace), textMeasurer).also { shape.label = it }
        textFace = l.style.face
        textPointSize = l.style.pointSize
        shape.labelHidden = true
        repairRegion(page, shape.paintBounds())
        onTextEditStart(editingField())
        requestRender()
    }

    /** End the label edit with its current (or [finalText]) words: blank clears the label; any change is one undo step. */
    private fun commitLabelEdit(finalText: String?) {
        val shape = editingLabel ?: return
        finalText?.let { t -> shape.label = shape.label?.withText(t) }
        val page = state.document.pages.getOrNull(labelPageIndex)
        val before = labelBefore
        val typed = shape.label
        val after = typed?.takeIf { it.text.isNotBlank() }
        val was = shape.paintBounds()
        shape.label = after
        shape.labelHidden = false
        editingLabel = null
        labelPageIndex = -1
        labelBefore = null
        val changed = if (after == null) before != null else !after.sameAs(before)
        if (changed && page != null) {
            history.push(EditLabel(shape, before, after))
            state.document.dirty = true
            onContentChanged()
        }
        page?.let { repairRegion(it, was.union(shape.paintBounds())) }
        onTextEditEnd()
        requestRender()
    }

    /** The overlay over [shape]'s label: its top-left corner on screen, turned with the shape and the view. */
    private fun labelField(shape: Labelled): EditingField? {
        if (state.pageRects.getOrNull(labelPageIndex) == null) return null
        val l = shape.label ?: return null
        val r = shape.labelFrame() ?: return null
        val topLeft = state.contentToViewport(state.fromPageSpace(labelPageIndex, shape.labelToPage(r.topLeft)))
        return EditingField(
            x = topLeft.x,
            y = topLeft.y,
            width = r.w,
            height = r.h,
            fontPx = l.style.pointSize * com.xnotes.platform.AndroidText.POINTS_TO_PX,
            zoom = state.zoom,
            face = l.style.face,
            rgba = l.style.rgba,
            text = l.text,
            rotation = state.rotationDeg + Math.toDegrees(shape.labelTurn),
            centred = true,
        )
    }

    private fun repairRegion(page: Page, rect: Rect) {
        if (!state.repairRegion(page, rect.outset(REPAIR_PAD))) state.invalidatePage(page)
    }

    private fun tapDown(e: MotionEvent) {
        tapCandidate = true
        val toolType = e.getToolType(0)
        tapDownViewport = calDown(e.x.toDouble(), e.y.toDouble(), toolType)
        tapDownTime = e.eventTime
        tapDownSelected = selection.mapTo(HashSet()) { it.item }
    }

    /** A tap that follows another close by and soon after is a double tap. */
    private fun tapUp(e: MotionEvent) {
        val at = calLive(e.x.toDouble(), e.y.toDouble())
        val tap = tapCandidate && e.eventTime - tapDownTime < LONG_PRESS_MS
        tapCandidate = false
        if (!tap) {
            lastTapViewport = null
            return
        }
        val prev = lastTapViewport
        if (prev != null && tapDownTime - lastTapTime <= DOUBLE_TAP_MS && prev.distanceTo(at) <= DOUBLE_TAP_SLOP_DP * state.devicePxPerDp) {
            lastTapViewport = null
            onDoubleTap(at, e.getToolType(0), lastTapSelected)
            return
        }
        lastTapViewport = at
        lastTapTime = e.eventTime
        lastTapSelected = tapDownSelected
    }

    /**
     * A double tap on a closed shape, with the Shape or Select tool or a finger that pans, types its
     * label. Only on a shape that was not selected when the first tap went down: on a selected shape
     * a double tap is a vertex's, so it never labels one, whatever its kind. [selectedBefore] is that
     * selection; the first tap may well have selected the shape itself.
     */
    /** Whether page point [local] lands on [item] for a label: a shape's outline, fill, label or inside; a line's line. */
    private fun labelTargetHit(item: CanvasItem, local: Pt, reach: Double): Boolean = when (item) {
        is ShapeItem -> item.takesLabel && (item.touches(local, reach) || (item.shape.isClosed && item.encloses(local)))
        is ConnectorItem -> item.touches(local, reach)
        else -> false
    }

    private fun onDoubleTap(viewport: Pt, toolType: Int, selectedBefore: Set<CanvasItem>) {
        val fingerPans = toolType == MotionEvent.TOOL_TYPE_FINGER && !fingerDraws && tool.fingerPansWhenOff
        if (tool != Tool.SHAPE && tool != Tool.SELECT && !fingerPans) return
        // The free polygon's own double tap closes its outline.
        if (tool == Tool.SHAPE && shapeConfig.placesCorners) return
        if (editingText != null || editingLabel != null || editingSticky != null) return
        val content = state.viewportToContent(viewport)
        val pi = state.pageIndexAtContent(content) ?: return
        val local = state.toPageSpace(pi, content)
        val reach = OUTLINE_GRAB / state.zoom
        val shape = state.document.pages[pi].items.lastOrNull { state.document.layers.editable(it) && labelTargetHit(it, local, reach) } as? Labelled ?: return
        if (shape in selectedBefore) return
        startLabelEdit(shape, pi)
    }

    // --- LONG-PRESS GRAB ---

    private fun armLongPress(viewport: Pt, content: Pt, isFinger: Boolean, free: Boolean) {
        cancelLongPress()
        // Long press (grab an item, select PDF text, or the paste menu on empty space) is a finger
        // gesture. A stylus or mouse only has it when free, under the PAN tool, where it mirrors the
        // finger; otherwise it draws, so resting it never grabs or pops a menu.
        if (pointPick != null || (!isFinger && !free)) return
        // The item hit test (a full page scan that builds ribbon geometry) is deferred to
        // trigger time: a pan cancels before firing, so starting one never scans the page.
        // Only a press that actually holds still pays for it. Warm the PDF text during the
        // hold from a cheap page lookup; the expensive stroke scan waits.
        longPressStart = viewport
        longPressContent = content
        longPressIsFinger = isFinger
        longPressFree = free
        val pageIndex = state.pageIndexAtContent(content)
        val text = pdfText
        if (free && text != null && pageIndex != null && state.document.pages.getOrNull(pageIndex)?.pdfPage != null) {
            text.prefetch(pageIndex)
        }
        val r = Runnable { triggerLongPress() }
        longPressRunnable = r
        handler.postDelayed(r, LONG_PRESS_MS)
    }

    private fun maybeCancelLongPress(viewport: Pt) {
        if (longPressRunnable != null && viewport.distanceTo(longPressStart) > LONG_PRESS_SLOP) cancelLongPress()
    }

    private fun cancelLongPress() {
        longPressRunnable?.let { handler.removeCallbacks(it) }
        longPressRunnable = null
    }

    private fun triggerLongPress() {
        longPressRunnable = null
        val viewport = longPressStart
        val content = longPressContent
        val isFinger = longPressIsFinger
        val free = longPressFree
        if (!isFinger && !free) return
        // The hold matured: scan the page now (with the bounds fast-reject in
        // Stroke.contains keeping empty-area holds cheap even on dense pages).
        val grabEligible = !readOnly && (tool.isStroke || tool == Tool.PAN || tool == Tool.SELECT ||
            tool == Tool.LASSO || tool == Tool.SHAPE || tool == Tool.TEXT || tool == Tool.TEXT_BOX || tool == Tool.TAPE)
        val pageIndex = state.pageIndexAtContent(content)
        val hit = if (pageIndex != null) {
            val local = state.toPageSpace(pageIndex, content)
            state.document.pages[pageIndex].items.lastOrNull { state.document.layers.open(it) && it.omittedBy == 0 && it.contains(local) }
        } else {
            null
        }
        // A locked item cannot be picked up, so a held finger offers to release it instead. That is
        // the only way back: it is out of reach of the band, the lasso and every tap.
        val locked = hit?.takeIf { it.locked && !readOnly }
        val candidate =
            if (grabEligible && hit != null && !hit.locked) Selected(pageIndex!!, hit) else null
        // An item on top wins; a free pointer on the bare PDF selects its text.
        val text = pdfText
        val textPage =
            if (free && text != null && hit == null && pageIndex != null && state.document.pages[pageIndex].pdfPage != null) pageIndex else -1
        // A hold with nothing to grab, unlock or select still opens the paste menu on
        // empty space when there is content to paste.
        val showEmptyMenu = !readOnly && hit == null && (hasClipboardItems() || clipboardHasImage())
        if (candidate == null && locked == null && textPage < 0 && !showEmptyMenu) return
        dismissPressAt = null
        // Abort the in-progress gesture (keep eraser removals); commit any text edit.
        commitTextEdit()
        liveStroke = null
        strokePageIndex = null
        pendingShape = null
        shapePageIndex = null
        dropTapeDraft()
        dropConnectorDraft()
        bandRect = null
        lassoPoints.clear()
        if (candidate != null) {
            // Grab the item: switch to select, select it, and start a move.
            longPressPrevTool = tool
            tool = Tool.SELECT
            onToolChanged(tool)
            setSelection(listOf(candidate))
            beginMove(state.viewportToContent(longPressStart))
        } else if (textPage >= 0 && pdfText != null) {
            // Select the word under the press, which may drag on to extend it; no text there means
            // empty space, so the paste menu as before.
            mode = PointerMode.PDF_TEXT
            pdfText?.longPress(textPage, state.toPageSpace(textPage, content)) {
                if (!readOnly && (hasClipboardItems() || clipboardHasImage())) onContextMenu(viewport, content, null)
            }
        } else {
            // Empty space, or a locked item: open the context menu at the press point.
            mode = PointerMode.IDLE
            onContextMenu(viewport, content, locked)
        }
        requestRender()
    }

    // --- selection management ---

    private fun setSelection(picked: List<Selected>) {
        // A member picked brings its whole group along, from its own page: a group never spans pages.
        val onPages = picked.map { it.pageIndex }.distinct().asSequence()
            .flatMap { i -> state.document.pages.getOrNull(i)?.items.orEmpty().asSequence().map { Selected(i, it) } }
        val items = com.xnotes.core.model.Groups.withMembers(picked, onPages.asIterable()) { it.item }
        // Items whose lifted state flips: those leaving the old selection (repainted back
        // into the cache) and those entering it (lifted out of it). Update the selection
        // first so the in-place repair below sees the new lifted set.
        val touched = selection + items
        // The picked table columns and rows belong to that table's selection; a new one starts over.
        if (items.singleOrNull()?.item !== selection.singleOrNull()?.item) {
            tableColPick = null
            tableRowPick = null
            cellsBefore = null
            tableLookBaseline = null
        }
        selection.clear()
        selection.addAll(items)
        // A fresh selection starts upright around the items, unless it is a lone shape in its frame.
        selObb = selectionBox()
        repairRegions(dirtyRegions(touched))
        onSelectionChanged(selection.isNotEmpty())
        requestRender()
    }

    /** Select just [item] on [pageIndex] (used right after inserting a table). */
    fun selectSingle(pageIndex: Int, item: CanvasItem) = setSelection(listOf(Selected(pageIndex, item)))

    /** The single selected table plus the selected strokes on its page, for cell handwriting readout. */
    fun tableWithCellStrokes(): Triple<Int, TableItem, List<Stroke>>? {
        val tableSel = selection.mapNotNull { s -> (s.item as? TableItem)?.let { s.pageIndex to it } }.singleOrNull() ?: return null
        val strokes = selection.filter { it.pageIndex == tableSel.first }.mapNotNull { it.item as? Stroke }
        if (strokes.isEmpty()) return null
        return Triple(tableSel.first, tableSel.second, strokes)
    }

    /** Write recognized cell values and erase the consumed handwriting as one undoable edit. */
    fun adoptTableCellValues(page: Page, table: TableItem, values: Map<Pair<Int, Int>, String>, consumed: List<Stroke>) {
        if (page.items.none { it === table }) return
        val before = table.snapshotGeometry()
        val strokesByCell = consumed.groupBy { s ->
            val c = s.bounds().center
            if (c.x.isFinite() && c.y.isFinite()) table.cellAt(c) else null
        }
        for ((cell, v) in values) {
            val col = cell.first
            val row = cell.second
            table.setCell(col, row, v)
            // Converted handwriting inherits its ink colour per cell; absent strokes fall back to white.
            val ss = strokesByCell[cell].orEmpty()
            table.setCellTextColor(row, col, com.xnotes.core.text.TableCellInk.colorFor(ss))
        }
        val after = table.snapshotGeometry()
        val removals = consumed.filter { page.items.contains(it) }.map { page to it }
        var dirty = if (after != before) table.paintBounds() else null
        for ((_, item) in removals) {
            val b = item.paintBounds()
            dirty = dirty?.union(b) ?: b
            page.items.remove(item)
        }
        val cmds = ArrayList<Command>()
        if (after != before) cmds.add(TransformItems(listOf(table), listOf(before), listOf(after)))
        if (removals.isNotEmpty()) cmds.add(EraseItems(removals))
        if (cmds.isEmpty()) return
        history.push(if (cmds.size == 1) cmds[0] else CompositeCommand(cmds))
        state.document.dirty = true
        // Update the cached page pixels immediately: otherwise removed strokes and the new cell
        // text only show up after some unrelated selection forces a cache rebuild.
        dirty?.let {
            val region = it.outset(REPAIR_PAD)
            if (!state.repairRegion(page, region)) state.invalidatePage(page)
        }
        onContentChanged()
        refreshSelectionMenu()
        requestRender()
    }

    /** The single selected table, or null. */
    fun singleSelectedTable(): TableItem? = selection.singleOrNull()?.item as? TableItem

    /** The single selected image, or null (enables the Crop action). */
    fun singleSelectedImage(): ImageItem? = selection.singleOrNull()?.item as? ImageItem

    /** The single selected text box, or null (enables the Edit action). */
    fun singleSelectedText(): TextItem? = selection.singleOrNull()?.item as? TextItem

    /** The single selected item, or the image/shape of a selected captioned pair (backs the Add/Edit link action). */
    fun singleSelectedItem(): CanvasItem? = selection.singleOrNull()?.item ?: captionedSelection()?.first?.item

    private fun captionable(item: CanvasItem) = (item is ImageItem || item is ShapeItem) && !item.locked

    /** A selected group of exactly one image or shape and one text box: the item and its caption. */
    private fun captionedSelection(): Pair<Selected, TextItem>? {
        if (selection.size != 2) return null
        val (a, b) = selection
        if (a.pageIndex != b.pageIndex || a.item.group == null || a.item.group != b.item.group) return null
        val text = (a.item as? TextItem ?: b.item as? TextItem) ?: return null
        val main = if (text === a.item) b else a
        return if (captionable(main.item) && !text.locked) main to text else null
    }

    fun canCaptionSelection(): Boolean = selection.singleOrNull()?.item?.let(::captionable) == true || captionedSelection() != null

    fun selectionHasCaption(): Boolean = captionedSelection() != null

    /** Edit the selected item's caption, or open a centred draft under it that joins the item's group once typed. */
    fun captionSelection() {
        captionedSelection()?.let { (sel, text) ->
            if (state.pageRects.getOrNull(sel.pageIndex) != null) startEditing(text, sel.pageIndex, isNew = false)
            return
        }
        if (!canCaptionSelection()) return
        val sel = selection.singleOrNull() ?: return
        if (state.pageRects.getOrNull(sel.pageIndex) == null) return
        val b = sel.item.bounds()
        val w = b.w.coerceAtLeast(80.0)
        val d = boxDefaults
        val item = TextItem(Pt(b.center.x - w / 2.0, b.bottom + CAPTION_GAP), w, "", d.color, d.sizePt, d.face, textMeasurer)
        item.flow.paragraphs.first().align = com.xnotes.core.text.ParaAlign.CENTER
        item.reflow()
        startEditing(item, sel.pageIndex, isNew = true)
        editingCaptionOf = sel.item
    }

    /** Set the single selected item's hyperlink. Not undoable (metadata, not geometry). */
    fun setSelectedLink(url: String?) {
        val item = singleSelectedItem() ?: return
        if (item.link == url) return
        item.link = url
        state.document.dirty = true
        onContentChanged()
        requestRender()
    }

    /** During coordinate-link picking this intercepts a tap (after drags pan normally). */
    var pointPick: ((Pt) -> Unit)? = null

    /** Page whose chosen coordinate is previewed while picking (viewport-space marker in drawOverlay). */
    var pointPickMarkerPage: Int = -1
    var pointPickMarkerLocal: Pt = Pt.ZERO

    /** Retype the selected formula box's LaTeX as one undoable edit; false (unchanged) when it will not set. */
    fun setSelectedMath(latex: String): Boolean {
        val item = singleSelectedText()?.takeIf { it.math } ?: return false
        val old = item.text
        item.text = latex
        if (item.mathBox() == null) {
            item.text = old
            return false
        }
        item.mathBox()?.let { item.width = it.width }
        history.push(EditText(item, old, latex))
        state.document.dirty = true
        selObb = selectionBox()
        onContentChanged()
        refreshSelectionMenu()
        requestRender()
        return true
    }

    /** Replace the single selected table's cell grid as one undoable edit. */
    fun setSelectedTableCells(cells: List<List<String>>) {
        val t = singleSelectedTable() ?: return
        val before = t.snapshotGeometry()
        val oldGrid = t.cellGrid()
        val oldRows = t.rows
        val oldCols = t.cols
        // The dialog may add or drop rows/columns: resize the grid first so every
        // saved cell lands in a real cell, then fill the values.
        val needC = cells.maxOfOrNull { it.size }?.coerceIn(1, TableItem.MAX_LINES) ?: t.cols
        val needR = cells.size.coerceIn(1, TableItem.MAX_LINES)
        t.setColumns(needC)
        t.setRows(needR)
        t.setCells(cells)
        // Text typed in the keyboard cell editor is white by default; untouched converted cells
        // keep the ink colour recorded when their handwriting was recognised.
        for (r in 0 until t.rows) for (c in 0 until t.cols) {
            val old = if (r < oldRows && c < oldCols) oldGrid[r][c] else null
            if (t.cell(c, r) != old) t.setCellTextColor(r, c, null)
        }
        val after = t.snapshotGeometry()
        if (after == before) return
        history.push(TransformItems(listOf(t), listOf(before), listOf(after)))
        state.document.dirty = true
        selObb = selectionBox()
        onContentChanged()
        refreshSelectionMenu()
        requestRender()
    }

    /** Open the lone selected text box for typing, arming the Text box tool: the selection menu's pencil. */
    fun editSelectedText() {
        val sel = selection.singleOrNull() ?: return
        val item = sel.item as? TextItem ?: return
        if (item.locked) return
        setTool(Tool.TEXT_BOX)
        startEditing(item, sel.pageIndex, isNew = false, at = null)
    }

    /** The selected handwriting on one page, captured for an async convert-to-text. */
    class InkSelection(val pageIndex: Int, val strokes: List<Stroke>, val bounds: Rect)

    /**
     * The selected ink strokes on the primary selected page, or null when nothing selected is a
     * stroke. Snapshotted so the caller can run recognition off-thread while the selection stands.
     */
    fun inkSelection(): InkSelection? {
        if (selection.isEmpty()) return null
        val pi = selection.first().pageIndex
        val strokes = selection.filter { it.pageIndex == pi }.mapNotNull { it.item as? Stroke }
        if (strokes.isEmpty()) return null
        val bounds = strokes.map { it.bounds() }.reduce { a, b -> a.union(b) }
        return InkSelection(pi, strokes, bounds)
    }

    /**
     * Replace [sel]'s strokes with a text box holding [text], as one undoable step. The box sits at
     * the ink's top-left and wraps to its width. Strokes gone since the snapshot are simply skipped.
     */
    fun replaceInkWithText(sel: InkSelection, text: String) {
        val page = state.document.pages.getOrNull(sel.pageIndex) ?: return
        val strokes = sel.strokes.filter { s -> page.items.any { it === s } }
        if (strokes.isEmpty()) return
        val pageRight = state.footprint(page).right
        val maxW = (pageRight - sel.bounds.left - 8.0).coerceAtLeast(40.0)
        val width = sel.bounds.w.coerceIn(40.0, maxW)
        val d = boxDefaults
        val box = TextItem(Pt(sel.bounds.left, sel.bounds.top), width, text = text, rgba = inkColor, pointSize = d.sizePt, face = d.face, measurer = textMeasurer).also { it.box = d.box }
        swapInk(page, strokes, box)
    }

    /** Replace the selected handwriting with a formula box set about as tall as the writing was. */
    fun replaceInkWithMath(sel: InkSelection, latex: String) {
        val page = state.document.pages.getOrNull(sel.pageIndex) ?: return
        val strokes = sel.strokes.filter { s -> page.items.any { it === s } }
        if (strokes.isEmpty()) return
        val box = TextItem(Pt(sel.bounds.left, sel.bounds.top), sel.bounds.w, text = latex, rgba = inkColor, pointSize = textPointSize, face = textFace, measurer = textMeasurer, math = true)
        box.mathBox()?.let { m ->
            if (m.height > 0.0) box.pointSize = (textPointSize * sel.bounds.h / m.height).coerceIn(textPointSize, textPointSize * 6.0)
        }
        box.mathBox()?.let { box.width = it.width }
        swapInk(page, strokes, box)
    }

    /**
     * Set [blocks] as handwriting on the page under [atContent] (or the viewport
     * centre): glyph lines, editable math and editable tables flowing down the
     * paper and onto fresh pages appended after it, so documents of any length
     * fit. One undoable step; the first page's new items end up selected.
     * Returns false when there was nothing to set.
     */
    fun insertHandwritingBlocks(blocks: List<HBlock>, pointSize: Double, atContent: Pt? = null): Boolean =
        insertPdfPages(listOf(PdfPageContent.Text(blocks)), pointSize, atContent) > 0

    /**
     * A whole document (PDF pages, long files) as handwriting, in order: text
     * sections become glyph/math/table rows, scans become traced strokes. The
     * first entry starts on the viewport page; every later entry starts on a
     * fresh page, so a whole PDF converts in its entirety. Everything lands in
     * one undoable step. Returns how many entries were converted.
     */
    fun insertPdfPages(contents: List<PdfPageContent>, pointSize: Double, atContent: Pt? = null): Int {
        if (contents.isEmpty()) return 0
        val doc = state.document
        val centre = atContent ?: state.viewportToContent(Pt(state.viewportW / 2.0, state.viewportH / 2.0))
        var pi = (state.pageIndexAtContent(centre) ?: state.currentPageIndex())
            .coerceIn(0, doc.pages.lastIndex)
        val local = state.toPageSpace(pi, centre)
        clearSelection()
        val acc = FlowAcc()
        var converted = 0
        var first = true
        for (content in contents) {
            when (content) {
                is PdfPageContent.Text -> {
                    val cover = state.footprint(doc.pages[pi])
                    val rows = layoutBlocks(content.blocks, textMeasurer, inkColor, pointSize, cover.w * 0.94)
                    if (rows.all { it.items.isEmpty() }) continue
                    pi = flowRows(
                        acc, pi, rows,
                        FlowOpts(centered = true, x0 = 0.0, yCenter = if (first) local.y else null, forceNewPage = !first, remove = null),
                    )
                    if (pi < 0) continue
                    converted++
                    first = false
                }
                is PdfPageContent.Scan -> {
                    pi = flowScan(acc, pi, content.page)
                    if (pi < 0) continue
                    converted++
                    first = false
                }
            }
        }
        if (converted == 0 || !finishFlow(acc)) return 0
        return converted
    }

    /**
     * Replace text box [item] with [blocks] set as handwriting at the box's
     * top-left and width, flowing onto fresh pages after it when the words run
     * past the paper, as one undoable step. False when the box is gone or
     * there was nothing to set.
     */
    fun replaceTextWithHandwritingBlocks(item: TextItem, blocks: List<HBlock>, pointSize: Double): Boolean {
        val pi = state.document.pages.indexOfFirst { p -> p.items.any { it === item } }
        if (pi < 0) return false
        val cover = state.footprint(state.document.pages[pi])
        val wrap = item.width.coerceIn(40.0, cover.w * 0.94)
        val rows = layoutBlocks(blocks, textMeasurer, inkColor, pointSize, wrap)
        if (rows.all { it.items.isEmpty() }) return false
        clearSelection()
        val acc = FlowAcc()
        val end = flowRows(
            acc, pi, rows,
            FlowOpts(centered = false, x0 = item.pos.x, yCenter = null, forceNewPage = false, remove = item, yTop = item.pos.y),
        )
        if (end < 0) return false
        return finishFlow(acc)
    }

    /** How one flow run starts: centred block or fixed left edge, from the paper top or a viewport point. */
    private class FlowOpts(
        val centered: Boolean,
        val x0: Double,
        val yCenter: Double?,
        val forceNewPage: Boolean,
        val remove: TextItem?,
        /** Fixed top when [yCenter] is null and this is the first page (replaces start at the box). */
        val yTop: Double? = null,
    )

    /** One flow run's accumulating commands, placements and fresh-page count. */
    private class FlowAcc(
        val cmds: ArrayList<Command> = ArrayList(),
        val placed: LinkedHashMap<Page, MutableList<CanvasItem>> = LinkedHashMap(),
        var newPages: Int = 0,
    )

    /**
     * Lay pre-built [rows] (block coordinates, x from 0) down from page
     * [startPi], continuing onto fresh blank pages appended after it whenever
     * a row runs past the paper. Returns the end page index, or -1 when
     * nothing was placed.
     */
    private fun flowRows(acc: FlowAcc, startPi: Int, rows: List<FlowRow>, opts: FlowOpts): Int {
        val doc = state.document
        opts.remove?.let { item ->
            val rpi = doc.pages.indexOfFirst { p -> p.items.any { it === item } }
            if (rpi >= 0) {
                val rp = doc.pages[rpi]
                rp.items.remove(item)
                acc.cmds.add(EraseItems(listOf(rp to (item as CanvasItem))))
                state.invalidatePage(rp)
            }
        }
        var pi = startPi.coerceIn(0, doc.pages.lastIndex)
        var page = doc.pages[pi]
        var cover = state.footprint(page)
        if (opts.forceNewPage) {
            pi = freshPageAfter(acc, pi)
            page = doc.pages[pi]
            cover = state.footprint(page)
        }
        val blockW = rows.maxOf { rowWidth(it) }.coerceAtLeast(0.0)
        var cursor = when {
            opts.yCenter != null -> {
                val totalH = rows.lastOrNull()?.let { it.top + it.height }.orZero() - rows.firstOrNull()?.top.orZero()
                val fitH = minOf(totalH, cover.h)
                (opts.yCenter - fitH / 2.0).coerceIn(cover.top, (cover.bottom - fitH).coerceAtLeast(cover.top))
            }
            opts.yTop != null -> opts.yTop
            else -> cover.top
        }
        for (row in rows) {
            if (row.items.isEmpty()) {
                cursor += row.height
                continue
            }
            // A row taller than the paper, or wider than it, shrinks uniformly
            // to fit. Rows never enlarge.
            var bounds = rowBounds(row) ?: continue
            if (row.height > cover.h && row.height > 0.0) {
                val k = (cover.h * 0.9 / row.height).coerceIn(0.0, 1.0)
                if (k < 1.0 && k > 0.0) {
                    for (item in row.items) item.applyTransform(Affine.scaleAbout(Pt(bounds.left, bounds.top), k, k))
                    row.height *= k
                    bounds = rowBounds(row) ?: continue
                }
            }
            if (bounds.w > cover.w * 0.96 && bounds.w > 0.0) {
                val k = (cover.w * 0.96 / bounds.w).coerceIn(0.0, 1.0)
                if (k < 1.0 && k > 0.0) {
                    for (item in row.items) item.applyTransform(Affine.scaleAbout(Pt(bounds.left, bounds.top), k, k))
                    row.height *= k
                    bounds = rowBounds(row) ?: continue
                }
            }
            // Past the paper's bottom (and not already at its top): continue on
            // a fresh blank page appended right after this one.
            if (cursor + row.height > cover.bottom + 1e-9 && cursor > cover.top + 1e-9) {
                pi = freshPageAfter(acc, pi)
                page = doc.pages[pi]
                cover = state.footprint(page)
                cursor = cover.top
            }
            val xc = if (opts.centered) {
                cover.left + ((cover.w - blockW) / 2.0).coerceAtLeast(0.0)
            } else {
                opts.x0.coerceIn(cover.left, (cover.right - blockW).coerceAtLeast(cover.left))
            }
            val dx = xc
            val dy = cursor - row.top
            if (dx != 0.0 || dy != 0.0) for (item in row.items) item.translate(dx, dy)
            for (item in row.items) {
                addNewItem(page, item)
                state.appendToCache(page, item)
            }
            acc.placed.getOrPut(page) { ArrayList() }.addAll(row.items)
            for (item in row.items) acc.cmds.add(AddItem(page, item, doc.layers))
            cursor += row.height
        }
        return if (acc.placed.isEmpty()) -1 else pi
    }

    /**
     * A scanned page (no text layer) as traced strokes filling a fresh page
     * appended after [startPi]. Returns the new page index, or -1 when the
     * trace held no ink.
     */
    private fun flowScan(acc: FlowAcc, startPi: Int, scan: HandwriteTrace.ScanPage): Int {
        val doc = state.document
        val strokes = HandwriteTrace.toStrokes(scan, inkColor, configFor(Tool.PEN).baseWidth)
        val bounds = strokes.map { it.bounds() }.reduceOrNull { a, b -> a.union(b) } ?: return -1
        if (bounds.w <= 0.0 || bounds.h <= 0.0) return -1
        val pi = freshPageAfter(acc, startPi.coerceIn(0, doc.pages.lastIndex))
        val page = doc.pages[pi]
        val cover = state.footprint(page)
        val k = minOf(cover.w * 0.96 / bounds.w, cover.h * 0.96 / bounds.h).coerceIn(0.0, 2.0)
        if (k <= 0.0 || !k.isFinite()) return -1
        for (s in strokes) s.applyTransform(Affine.scaleAbout(Pt(bounds.left, bounds.top), k, k))
        val placed = strokes.map { it.bounds() }.reduce { a, b -> a.union(b) }
        val dx = cover.left + (cover.w - placed.w) / 2.0 - placed.left
        val dy = cover.top + (cover.h - placed.h) / 2.0 - placed.top
        for (s in strokes) s.translate(dx, dy)
        for (s in strokes) {
            addNewItem(page, s)
            state.appendToCache(page, s)
        }
        acc.placed.getOrPut(page) { ArrayList() }.addAll(strokes)
        for (s in strokes) acc.cmds.add(AddItem(page, s, doc.layers))
        return pi
    }

    /** A fresh blank page after [pi], recorded in [acc]; returns its index. */
    private fun freshPageAfter(acc: FlowAcc, pi: Int): Int {
        val doc = state.document
        val (bw, bh) = doc.blankPageSize(doc.pages[pi])
        val fresh = Page(bw, bh)
        doc.pages.add(pi + 1, fresh)
        acc.cmds.add(AddPage(doc, fresh, pi + 1))
        acc.newPages++
        return pi + 1
    }

    /** Commit one flow run: a single undo step over every page and item it touched. */
    private fun finishFlow(acc: FlowAcc): Boolean {
        if (acc.placed.isEmpty()) return false
        history.push(CompositeCommand(acc.cmds))
        state.document.dirty = true
        if (acc.newPages > 0) state.relayout()
        for (p in acc.placed.keys) state.invalidatePage(p)
        val first = acc.placed.keys.first()
        selectPlaced(state.document.pages.indexOf(first), acc.placed.getValue(first))
        onContentChanged()
        requestRender()
        return true
    }

    /** Union of a row's item bounds, or null when it holds nothing. */
    private fun rowBounds(row: FlowRow): Rect? =
        row.items.map { it.bounds() }.reduceOrNull { a, b -> a.union(b) }

    /** Ink width of a row, for centring the block on the page. */
    private fun rowWidth(row: FlowRow): Double = rowBounds(row)?.w ?: 0.0

    private fun Double?.orZero(): Double = this ?: 0.0

    private fun swapInk(page: Page, strokes: List<CanvasItem>, box: TextItem) {
        val removals = strokes.map { page to (it as CanvasItem) }
        for (s in strokes) page.items.remove(s)
        addNewItem(page, box)
        history.push(CompositeCommand(listOf(EraseItems(removals), AddItem(page, box, state.document.layers))))
        state.document.dirty = true
        clearSelection()
        state.invalidatePage(page)
        onContentChanged()
        requestRender()
    }

    /** Apply [mutate] to the single selected table as one undoable edit (add/remove line, etc.). */
    fun editSelectedTable(mutate: (TableItem) -> Unit) {
        val t = singleSelectedTable() ?: return
        val before = t.snapshotGeometry()
        mutate(t)
        val after = t.snapshotGeometry()
        if (after == before) return
        history.push(TransformItems(listOf(t), listOf(before), listOf(after)))
        state.document.dirty = true
        selObb = selectionBox()
        onContentChanged()
        refreshSelectionMenu()
        requestRender()
    }

    fun singleSelectedFunction(): ShapeItem? =
        (selection.singleOrNull()?.item as? ShapeItem)?.takeIf { it.shape == ShapeKind.FUNCTION }

    /** Replot the selected function curve as one undoable edit; false when [spec] cannot be drawn. */
    fun setSelectedFunction(spec: FunctionSpec): Boolean {
        val fn = singleSelectedFunction() ?: return false
        val before = fn.snapshotGeometry()
        if (!fn.setFunction(spec)) return false
        history.push(TransformItems(listOf(fn), listOf(before), listOf(fn.snapshotGeometry())))
        state.document.dirty = true
        selObb = selectionBox()
        onContentChanged()
        refreshSelectionMenu()
        requestRender()
        return true
    }

    /** Select [items] just placed on page [pageIndex], as a paste leaves its clones, so they can be dragged at once. */
    fun selectPlaced(pageIndex: Int, items: List<CanvasItem>) {
        setSelection(items.map { Selected(pageIndex, it) })
        refreshSelectionMenu()
    }

    fun clearSelection() {
        // Restore the tool a long-press grab temporarily switched away from.
        longPressPrevTool?.let {
            tool = it
            longPressPrevTool = null
            onToolChanged(tool)
        }
        onSelectionMenu(null)
        tableColPick = null
        tableRowPick = null
        cellsBefore = null
        tableLookBaseline = null
        selObb = null
        if (selection.isEmpty()) return
        val regions = dirtyRegions(selection) // where the now-unlifted items sit (before clearing)
        selection.clear()
        repairRegions(regions) // repaint them back into the cache in place — no full rebuild
        onSelectionChanged(false)
        requestRender()
    }

    /**
     * Page-local dirty rects keyed by page index, unioning each item's paint extent (incl.
     * soft overflow such as neon glow) — the regions whose cached ink must be repaired when
     * these items' lifted state changes (lifting clears them out, unlifting repaints them).
     */
    private fun dirtyRegions(items: List<Selected>): Map<Int, Rect> {
        val regions = HashMap<Int, Rect>()
        for (s in items) {
            val b = s.item.paintBounds()
            regions[s.pageIndex] = regions[s.pageIndex]?.union(b) ?: b
        }
        return regions
    }

    /**
     * Repaint just [regions] of each page's ink cache in place — the eraser's smart path
     * ([CanvasState.repairRegion]), which keeps the cache entry and the (PDF/template)
     * background layer intact, so a selection edit no longer blanks the whole ink layer.
     * Falls back to a full page rebuild only where there is no live cache to repair.
     */
    private fun repairRegions(regions: Map<Int, Rect>) {
        for ((pageIndex, rect) in regions) {
            val page = state.document.pages.getOrNull(pageIndex) ?: continue
            if (!state.repairRegion(page, rect.outset(REPAIR_PAD))) state.invalidatePage(page)
        }
    }

    /**
     * Re-home selected items that a drag or transform carried onto another page. Item geometry is
     * page-local and every page renders clipped to itself, so an item left behind on its old page
     * vanishes the moment it is unlifted. Returns the undoable transfer, or null if nothing crossed.
     */
    private fun reassignSelectionPages(): Command? {
        val transfers = ArrayList<TransferItems.Transfer>()
        val rehomed = ArrayList<Selected>(selection.size)
        for (sel in selection) {
            val from = state.document.pages.getOrNull(sel.pageIndex)
            val target = if (from == null || state.pageRects.getOrNull(sel.pageIndex) == null) {
                null
            } else {
                pageIndexForBounds(state.fromPageSpaceRect(sel.pageIndex, sel.item.bounds()))
            }
            if (from == null || target == null || target == sel.pageIndex) {
                rehomed.add(sel)
                continue
            }
            // Both pages share the view rotation, so the change of frame is a pure page-space shift.
            val d = state.toPageSpace(target, state.fromPageSpace(sel.pageIndex, Pt.ZERO))
            transfers.add(TransferItems.Transfer(from, state.document.pages[target], sel.item, d.x, d.y))
            rehomed.add(Selected(target, sel.item))
        }
        if (transfers.isEmpty()) return null
        val cmd = TransferItems(transfers)
        cmd.redo()
        // The items stay lifted, so no cache is out of date: the old page never held them, and the
        // new one bakes them in when the selection clears (dirtyRegions now names the new page).
        selection.clear()
        selection.addAll(rehomed)
        return cmd
    }

    /** The page an item belongs to after a move: the drawable page its content-space bounds cover
     *  most, falling back to the nearest page when it was dropped in a gap. */
    private fun pageIndexForBounds(b: Rect): Int? {
        val drawable = state.drawablePageRange()
        var best = -1
        var bestArea = 0.0
        var nearest = -1
        var nearestDist = Double.MAX_VALUE
        for (i in state.pageRects.indices) {
            if (i !in drawable) continue
            val pr = state.pageRects[i]
            val w = min(b.right, pr.right) - max(b.left, pr.left)
            val h = min(b.bottom, pr.bottom) - max(b.top, pr.top)
            if (w > 0 && h > 0 && w * h > bestArea) {
                bestArea = w * h
                best = i
            }
            val d = pr.distanceTo(b.center)
            if (d < nearestDist) {
                nearestDist = d
                nearest = i
            }
        }
        return if (best >= 0) best else nearest.takeIf { it >= 0 }
    }

    /** A lone shape's or rectangle of tape's own turned frame, or else the upright box around everything selected. */
    private fun selectionBox(): Obb? {
        val one = selection.singleOrNull()
        val frame = (one?.item as? ShapeItem)?.frameObb() ?: loneTapeBox()?.shape?.frame()
        if (one != null && frame != null && state.pageRects.getOrNull(one.pageIndex) != null) {
            val turn = frame.angle + Math.toRadians(state.rotationDeg.toDouble())
            return Obb(state.fromPageSpace(one.pageIndex, frame.center), frame.halfW, frame.halfH, turn)
        }
        // A single rotated image gets a box hugging its turned rect, not the larger upright one around it.
        val img = one?.item as? ImageItem
        if (img != null && img.angle != 0.0 && state.pageRects.getOrNull(one.pageIndex) != null) {
            val cs = img.corners().map { state.fromPageSpace(one.pageIndex, it) }
            val center = Pt((cs[0].x + cs[2].x) / 2.0, (cs[0].y + cs[2].y) / 2.0)
            val halfW = cs[0].distanceTo(cs[1]) / 2.0
            val halfH = cs[0].distanceTo(cs[3]) / 2.0
            val angle = atan2(cs[1].y - cs[0].y, cs[1].x - cs[0].x)
            return Obb(center, halfW, halfH, angle)
        }
        return selectionBoundsContent()?.let { Obb.fromAabb(it) }
    }

    private fun selectionBoundsContent(): Rect? {
        if (selection.isEmpty()) return null
        var acc: Rect? = null
        for (sel in selection) {
            if (state.pageRects.getOrNull(sel.pageIndex) == null) continue
            val b = state.fromPageSpaceRect(sel.pageIndex, sel.item.bounds())
            acc = acc?.union(b) ?: b
        }
        return acc
    }

    // --- public edit operations (toolbar / context menu) ---

    fun deleteSelection(alongWith: List<Command> = emptyList()) {
        if (selection.isEmpty()) return
        val syncBefore = snapshotStrokes(selectionStrokes())
        val removals = selection.map { state.document.pages[it.pageIndex] to it.item }
        for ((page, item) in removals) page.items.remove(item)
        history.push(if (alongWith.isEmpty()) EraseItems(removals) else CompositeCommand(listOf(EraseItems(removals)) + alongWith))
        state.document.dirty = true
        // clearSelection repairs the vacated regions in place; the removed items were lifted
        // (already out of the ink cache) so they simply stop being drawn. The background/PDF
        // cache is left untouched — no full flush, no flicker.
        clearSelection()
        onContentChanged()
        emitStrokeReplacements(syncBefore)
        maybeSwitchBackAfterSelect()
    }

    fun selectAll() {
        val all = ArrayList<Selected>()
        state.document.pages.forEachIndexed { i, page ->
            page.items.forEach { if (state.document.layers.editable(it) && it.omittedBy == 0 && !it.locked) all.add(Selected(i, it)) }
        }
        setSelection(all)
    }

    /**
     * Restack the selection on each page it covers, as one undo step. The selection is let go
     * afterwards: selected items are painted above the page, so their new depth only shows once
     * they are back in its cache.
     */
    fun arrange(how: Arrange) {
        if (selection.isEmpty()) return
        val cmds = ArrayList<Command>()
        for ((pageIndex, sels) in selection.groupBy { it.pageIndex }) {
            val page = state.document.pages.getOrNull(pageIndex) ?: continue
            val picked = sels.mapTo(HashSet()) { it.item }
            val old = page.items.toList()
            val new = state.document.layers.sorted(arrangeOrder(old, { it in picked }, how) { it.paintBounds() })
            if (sameOrder(old, new)) continue
            cmds.add(ReorderItems(page, old, new))
            page.items.clear()
            page.items.addAll(new)
        }
        // A highlighter otherwise paints over all ink whatever its depth, so going back keeps it behind.
        if (how == Arrange.BACK || how == Arrange.BACKWARD) {
            val entries = selection.map { it.item }.filterIsInstance<Stroke>().mapNotNull { stroke ->
                if (stroke.tool != Tool.HIGHLIGHTER || stroke.config.highlighterBehind) null
                else RestyleHighlighters.Entry(stroke, stroke.config, stroke.config.copy(highlighterBehind = true))
            }
            if (entries.isNotEmpty()) {
                val command = RestyleHighlighters(entries)
                command.redo()
                cmds.add(command)
            }
        }
        if (cmds.isEmpty()) return
        history.push(cmds.singleOrNull() ?: CompositeCommand(cmds))
        state.document.dirty = true
        clearSelection()
        onContentChanged()
        maybeSwitchBackAfterSelect()
    }

    // --- groups ---

    fun canGroupSelection(): Boolean = com.xnotes.core.model.Groups.canGroup(selection.map { it.item })

    fun canUngroupSelection(): Boolean = com.xnotes.core.model.Groups.hasGroup(selection.map { it.item })

    /** Put the selection in one group, page by page since a group never spans pages, any groups in it merged; one undo step. */
    fun groupSelection() {
        if (!canGroupSelection()) return
        var next = com.xnotes.core.model.Groups.nextId(state.document.pages.flatMap { it.items })
        val cmds = selection.groupBy { it.pageIndex }.values.filter { it.size >= 2 }
            .map { sels -> Regroup(sels.map { it.item }, next++).also { it.redo() } }
        if (cmds.isEmpty()) return
        history.push(cmds.singleOrNull() ?: CompositeCommand(cmds))
        state.document.dirty = true
        onContentChanged()
        refreshSelectionMenu()
    }

    /** Free every item of the groups in the selection; it stays selected, now as loose items. */
    fun ungroupSelection() {
        val grouped = selection.map { it.item }.filter { it.group != null }
        if (grouped.isEmpty()) return
        history.push(Regroup(grouped, null).also { it.redo() })
        state.document.dirty = true
        onContentChanged()
        refreshSelectionMenu()
    }

    /** The styles the selection's drawn items carry, for the restyle popup to open on. */
    fun selectionStyles(): List<DrawStyle> = selection.mapNotNull { DrawStyle.of(it.item) }

    /** The fills of the selected shapes that have one. */
    fun selectionFills(): List<Rgba> = selection.mapNotNull { (it.item as? ShapeItem)?.fillRgba }

    /** Tables held from the first restyle preview, so a slider drag undoes in one step. */
    private var tableLookBaseline: Map<TableItem, TableLook>? = null

    /** The first selected table's width, frame and line effects, or null when no table is selected. */
    fun selectionTableLook(): TableLook? =
        selection.firstNotNullOfOrNull { (it.item as? TableItem)?.takeUnless { t -> t.locked }?.let(TableLook::of) }

    /** True when the selection is one or more tables and nothing else. */
    fun selectionOnlyTables(): Boolean = selection.isNotEmpty() && selection.all { it.item is TableItem }

    /**
     * Restyle every selected table's width, frame and line effects. A [preview] call skips history;
     * the next call without it records everything since as one undo step.
     */
    fun restyleSelectionTables(preview: Boolean, change: (TableLook) -> TableLook) {
        val tables = selection.mapNotNull { it.item as? TableItem }.filterNot { it.locked }
        if (tables.isEmpty()) return
        val baseline = tableLookBaseline ?: tables.associateWith { TableLook.of(it) }
        tableLookBaseline = if (preview) baseline else null
        for (t in baseline.keys) {
            val now = TableLook.of(t)
            val next = change(now)
            if (next != now) next.applyTo(t)
        }
        if (!preview) {
            val entries = baseline.mapNotNull { (t, before) ->
                TableLook.of(t)?.takeIf { it != before }?.let { RestyleTables.Entry(t, before, it) }
            }
            if (entries.isNotEmpty()) history.push(RestyleTables(entries))
        }
        state.document.dirty = true
        onContentChanged()
        requestRender()
    }

    /** Snapshot of the picked table cells as their restyle began, so a drag undoes in one step. */
    private var cellsBefore: GeometrySnapshot? = null

    /** The first picked cell's own style when the lone selected table has columns or rows picked, else null. */
    fun selectionTableCells(): CellStyle? {
        val t = singleSelectedTable() ?: return null
        if (tableColPick == null && tableRowPick == null) return null
        return t.cellStyles[rowPick(t).first to colPick(t).first] ?: CellStyle()
    }

    /** Apply [change] to each picked cell; a [preview] skips history and the next settled call records one step. */
    fun restyleSelectionCells(preview: Boolean, change: (CellStyle) -> CellStyle) {
        val t = singleSelectedTable() ?: return
        val before = cellsBefore ?: t.snapshotGeometry()
        for (r in rowPick(t)) for (c in colPick(t)) {
            val old = t.cellStyles[r to c] ?: CellStyle()
            t.setCellStyle(r, c, change(old))
        }
        cellsBefore = if (preview) before else null
        val after = t.snapshotGeometry()
        if (!preview && after != before) history.push(TransformItems(listOf(t), listOf(before), listOf(after)))
        state.document.dirty = true
        onContentChanged()
        requestRender()
    }

    /** The first selected tape's pattern, or null when no tape is selected. */
    fun selectionTapePattern(): TapePattern? = selection.firstNotNullOfOrNull { (it.item as? TapeItem)?.pattern }

    /** Print [pattern] on every selected tape, as one undo step. */
    fun setSelectionTapePattern(pattern: TapePattern) {
        val entries = com.xnotes.core.history.RepatternTape.of(selection.mapNotNull { it.item as? TapeItem }, pattern)
        if (entries.isEmpty()) return
        val command = com.xnotes.core.history.RepatternTape(entries)
        command.redo()
        history.push(command)
        state.document.dirty = true
        onContentChanged()
        requestRender()
    }

    /** Recolour the selected shapes' fills in [color], each keeping its opacity; null matches each outline. */
    fun refillSelection(color: Rgba?, preview: Boolean = false) {
        val shapes = selection.mapNotNull { (it.item as? ShapeItem)?.takeIf { s -> s.fillRgba != null } }
        if (shapes.isEmpty()) return
        val baseline = refillBaseline ?: shapes.associateWith { it.fillRgba }
        refillBaseline = if (preview) baseline else null
        com.xnotes.core.history.RefillShapes(com.xnotes.core.history.RefillShapes.of(shapes, color)).redo()
        if (!preview) {
            val entries = baseline.mapNotNull { (s, before) ->
                s.fillRgba.takeIf { it != before }?.let { com.xnotes.core.history.RefillShapes.Entry(s, before, it) }
            }
            if (entries.isNotEmpty()) history.push(com.xnotes.core.history.RefillShapes(entries))
        }
        state.document.dirty = true
        onContentChanged()
        requestRender()
    }

    /** The fills as a refill preview found them, so its settling call records them as one step. */
    private var refillBaseline: Map<ShapeItem, Rgba?>? = null

    /** The lone selected shape whose points or sides a minus/plus can change, or null. */
    fun countedShape(): ShapeItem? = (selection.singleOrNull()?.item as? ShapeItem)?.takeIf { it.shape.nRange != null }

    /** Set the lone selected star's points or polygon's sides, as one undo step. */
    fun setSelectionCount(n: Int) {
        val shape = countedShape() ?: return
        val range = shape.shape.nRange ?: return
        val next = n.coerceIn(range.first, range.last)
        if (next == shape.n) return
        beginFollow(rigid = false, pin = false)
        val before = shape.snapshotGeometry()
        shape.n = next
        for ((_, f) in follows) f.follow(Affine.IDENTITY)
        commitPointEdit(shape, before)
        endFollow()
        refreshSelectionMenu()
        requestRender()
    }

    /** Frame held from the first [restyleSelectedBox] preview, so a slider drag undoes in one step. */
    private var boxStyleWas: BoxStyle? = null

    /**
     * Give the lone selected text box the frame [style]. A [preview] call skips history; the next
     * call without it records everything since as one undo step, so a slider drag is one edit.
     */
    fun restyleSelectedBox(style: BoxStyle, preview: Boolean = false) {
        val item = selection.singleOrNull()?.item as? TextItem ?: return
        val was = boxStyleWas ?: item.box
        item.box = style
        boxStyleWas = if (preview) was else null
        if (!preview && style != was) {
            history.push(RestyleBox(item, was, style))
            state.document.dirty = true
            onContentChanged()
        }
        refreshSelectionMenu()
        requestRender()
    }

    /** Styles held from the first [restyleSelection] preview, so a slider drag undoes in one step. */
    private var restyleBaseline: MutableMap<CanvasItem, DrawStyle>? = null

    /**
     * Recolour and/or re-thicken the selection's strokes and shapes. A null [color] or [width]
     * leaves that half of each item's style alone, so a mixed selection can be recoloured without
     * flattening its widths.
     *
     * A [preview] call applies the change without touching history; the next call with [preview]
     * off records everything since as a single undo step. Passing both values null with [preview]
     * off does nothing but close a pending preview, which is how a dismissed popup settles up.
     * No cache repair is needed: a selected item is lifted, so it is drawn live rather than baked.
     */
    fun restyleSelection(color: Rgba?, width: Double?, preview: Boolean = false) {
        if (selection.isEmpty()) return
        val baseline = restyleBaseline ?: HashMap<CanvasItem, DrawStyle>().also { map ->
            for (s in selection) DrawStyle.of(s.item)?.let { map[s.item] = it }
        }
        restyleBaseline = if (preview) baseline else null
        if (restyleSyncBefore == null) restyleSyncBefore = snapshotStrokes(selectionStrokes())
        if (color != null || width != null) {
            for (s in selection) {
                val current = DrawStyle.of(s.item) ?: continue
                DrawStyle(color ?: current.color, width ?: current.width).applyTo(s.item)
            }
        }
        if (!preview) {
            val entries = baseline.mapNotNull { (item, before) ->
                DrawStyle.of(item)?.takeIf { it != before }?.let { RestyleItems.Entry(item, before, it) }
            }
            // Pushed after the fact, like every command: redo only ever re-applies an undone edit.
            if (entries.isNotEmpty()) history.push(RestyleItems(entries))
        }
        state.document.dirty = true
        onContentChanged()
        if (!preview) {
            emitStrokeReplacements(restyleSyncBefore.orEmpty())
            restyleSyncBefore = null
        }
        requestRender()
    }

    fun escape() {
        val flow = flowText
        if (flow != null && flow.active) {
            flow.endSession()
            requestRender()
            return
        }
        commitTextEdit(restoreTool = true)
        clearSelection()
        requestRender()
    }

    // --- clipboard: copy / cut / duplicate / paste ---

    /** Put copies of the selection on the shared item clipboard; a [cut]'s are spent by the paste that lands them. */
    private fun copyToClipboard(cut: Boolean) {
        if (selection.isEmpty()) return
        ItemClipboard.clip = ItemClipboard.Clip(selection.map { it.item }.deepCopyAll(textMeasurer), state.document.dpi, state.document, cut)
    }

    fun copySelection() {
        if (selection.isEmpty()) return
        copyToClipboard(cut = false)
        maybeSwitchBackAfterSelect()
    }

    fun cutSelection() {
        if (selection.isEmpty()) return
        copyToClipboard(cut = true)
        deleteSelection() // also runs the select tool's switch-back, once
    }

    /**
     * Pin the selection where it is, then put the selection away, since a locked item cannot stay
     * selected. Clearing also repaints the items back into the page cache, which lifting them for
     * the drag had taken them out of.
     */
    fun lockSelection() {
        if (selection.isEmpty()) return
        val items = selection.map { it.item }
        for (item in items) item.locked = true
        history.push(LockItems(items, true))
        clearSelection()
        maybeSwitchBackAfterSelect()
        onContentChanged()
        requestRender()
    }

    /** Release [item], so it can be selected again. Nothing else about it changes. */
    fun unlockItem(item: CanvasItem) {
        if (!item.locked) return
        item.locked = false
        history.push(LockItems(listOf(item), false))
        onContentChanged()
    }

    fun duplicateSelection() {
        if (selection.isEmpty()) return
        val pageIndex = selection.first().pageIndex
        // Offset slightly from the originals, leaving the clipboard as it was.
        val clones = selection.map { it.item }.deepCopyAll(textMeasurer)
        for (c in clones) c.translate(DUPLICATE_NUDGE, DUPLICATE_NUDGE)
        landClones(pageIndex, clones, moves = false)
        maybeSwitchBackAfterSelect()
    }

    /** Paste the clipboard items so their top-left lands at the given content point. */
    fun pasteItemsAt(content: Pt) {
        val pageIndex = state.pageIndexAtContent(content) ?: state.currentPageIndex()
        pasteOnPage(pageIndex, content, centred = false)
    }

    /** Paste the clipboard items centred in the view, on the page there. */
    fun pasteAtViewCentre() {
        val centre = state.viewportToContent(Pt(state.viewportW / 2.0, state.viewportH / 2.0))
        val pageIndex = state.pageIndexAtContent(centre) ?: state.currentPageIndex()
        pasteOnPage(pageIndex, centre, centred = true)
    }

    /** Land fresh copies of the clipboard's items on page [pageIndex], their box's top-left (or centre, when [centred]) at [target]. */
    private fun pasteOnPage(pageIndex: Int, target: Pt, centred: Boolean) {
        val clip = ItemClipboard.clip ?: return
        if (state.pageRects.getOrNull(pageIndex) == null) return
        val clones = ItemClipboard.copiesFor(clip, state.document.dpi, clip.isFrom(state.document), textMeasurer)
        // Collective bounds (page-local) of the clones.
        var box: Rect? = null
        for (c in clones) box = box?.union(c.bounds()) ?: c.bounds()
        val b = box ?: return
        val targetLocal = state.toPageSpace(pageIndex, target)
        val dx = targetLocal.x - (if (centred) b.center.x else b.left)
        val dy = targetLocal.y - (if (centred) b.center.y else b.top)
        for (c in clones) c.translate(dx, dy)
        // A cut's clipboard is spent by the paste that lands it: the items were taken from where
        // they were, so putting them down finishes the move rather than starting a series of copies.
        if (clip.cut && ItemClipboard.clip === clip) ItemClipboard.clip = null
        landClones(pageIndex, clones, moves = clip.cut)
    }

    /** Put [clones] on page [pageIndex] as one undo step, in groups of their own, and leave them selected. */
    private fun landClones(pageIndex: Int, clones: List<CanvasItem>, moves: Boolean) {
        val page = state.document.pages.getOrNull(pageIndex) ?: return
        val existing = state.document.pages.flatMap { it.items }
        com.xnotes.core.model.Groups.refresh(clones, existing)
        com.xnotes.core.audio.RecordingIds.adopt(clones, existing, moves = moves)
        val layers = state.document.layers
        val arranged = layers.sorted(clones) // invalid layer ids are adopted by addAllOnLayer below
        for (clone in arranged) {
            if (!clone.layerless && (layers.byId(clone.layer) == null || !layers.open(clone))) clone.layer = layers.landing()
        }
        // Keep relative z order within each layer while inserting each clone on top of its layer.
        for (clone in layers.sorted(arranged)) {
            if (clone.layerless) page.items.add(clone) else {
                val at = layers.slotFor(page.items, clone)
                page.items.add(at, clone)
            }
        }
        history.push(AddItems(page, clones, layers))
        state.document.dirty = true
        // The clones are immediately selected (lifted) below; setSelection repairs their
        // region in place, so no separate page rebuild is needed here.
        setSelection(clones.map { Selected(pageIndex, it) })
        refreshSelectionMenu()
        onContentChanged()
    }

    // --- selection menu ---

    /** Show the selection menu when a selection is settled (idle), else hide it. */
    private fun refreshSelectionMenu() {
        onSelectionMenu(if (selection.isNotEmpty() && mode == PointerMode.IDLE) selectionBoundsViewport() else null)
    }

    private fun selectionBoundsViewport(): Rect? {
        val content = selectionBoundsContent() ?: return null
        val tl = state.contentToViewport(content.topLeft)
        val br = state.contentToViewport(Pt(content.right, content.bottom))
        var rect = Rect.fromPoints(tl, br)
        // Raise the menu's anchor top above the rotate grip (drawn ROTATE_ARM + grip radius above the
        // box) so the floating action bar floats over the grip instead of covering it. Bottom is left
        // put, so the below-the-selection fallback placement is unchanged.
        val clearance = ROTATE_ARM + HANDLE_SIZE * 0.8
        if (selectionRotatePoint() != null) rect = Rect(rect.left, rect.top - clearance, rect.w, rect.h + clearance)
        // Likewise drop the bottom below the move grip, so the fallback placement clears it.
        if (selectionMoveGrip() != null) rect = Rect(rect.left, rect.top, rect.w, rect.h + clearance)
        // A table's column bar sits above it: lift the bar's anchor clear of it too.
        if (singleSelectedTable() != null) {
            val lift = HANDLE_SIZE * 0.9 + HANDLE_HIT / 2
            rect = Rect(rect.left, rect.top - lift, rect.w, rect.h + lift)
        }
        return rect
    }

    // --- PAN ---

    // When zoom is locked, the zoomLockPan preference decides which pan gestures still move the
    // viewport: "single" keeps both, "double" drops the single finger, "none" freezes the page.
    private fun singleFingerPanAllowed(): Boolean = !(state.zoomLocked && zoomLockPan != "single")
    private fun pinchPanAllowed(): Boolean = !(state.zoomLocked && zoomLockPan == "none")

    private fun panCfg() = configFor(Tool.PAN)

    private fun beginPan(vx: Double, vy: Double, fromPenButton: Boolean = false) {
        mode = PointerMode.PAN
        panDownViewport = Pt(vx, vy)
        panFromPenButton = fromPenButton
        startTrackingVelocity(vx, vy)
    }

    private fun extendPan(vx: Double, vy: Double) {
        trackVelocity(vx, vy)
        onUserMovedView?.invoke()
        val pan = panCfg().panDelta(-(vx - lastPan.x), -(vy - lastPan.y))
        val dx = pan.x
        var dy = pan.y
        if (!state.verticalScroll) {
            extendPanPaginated(dx, dy)
            lastPan = Pt(vx, vy)
            onViewChanged()
            requestRender()
            return
        }
        // While the bottom elastic is stretched, finger motion works the elastic first (rubber-band)
        // rather than the scroll, so pulling back relaxes the stretch before the document scrolls.
        // Stretching it further needs the document end on screen: right after a pull adds a page
        // the end sits a full page below, so a quick swipe toward it must scroll, not re-arm.
        if (state.overscrollY > 0.0 && (dy < 0.0 || state.isDocumentEndVisible())) {
            val relaxed = (state.overscrollY + dy * OVERSCROLL_RESIST).coerceAtLeast(0.0)
            val consumed = (relaxed - state.overscrollY) / OVERSCROLL_RESIST
            state.overscrollY = relaxed.coerceAtMost(OVERSCROLL_MAX)
            dy -= consumed
            updateOverscrollArmed()
        }
        // Apply the remaining pan to the scroll; whatever the clamp rejects at the bottom feeds the elastic.
        val beforeY = state.scrollY
        state.scrollBy(dx, dy)
        val leftoverY = dy - (state.scrollY - beforeY)
        // Only feed the elastic when the document's end is actually on screen. Inferring "at the end"
        // from a rejected downward scroll alone is unsafe: a transient bad scroll/layout state right
        // after a document opens can make the clamp fire while there is still document below the fold,
        // spuriously arming add-page (seen on first open, even on long PDFs). isDocumentEndVisible()
        // checks the last page's bottom against the viewport through the same transform that draws the
        // frame, so the affordance can never appear while the user can still see more document below.
        if (leftoverY > 0.0 && state.isDocumentEndVisible()) {
            state.overscrollY = (state.overscrollY + leftoverY * OVERSCROLL_RESIST).coerceAtMost(OVERSCROLL_MAX)
            updateOverscrollArmed()
        }
        lastPan = Pt(vx, vy)
        onViewChanged()
        requestRender()
    }

    /** Fire the threshold haptic once as the live stretch crosses the add-page point. */
    private fun updateOverscrollArmed() {
        val past = state.overscrollY >= OVERSCROLL_TRIGGER
        if (past && !overscrollArmed) onHaptic()
        overscrollArmed = past
    }

    // --- paginated page flip ---

    /**
     * Pan inside the current row until its horizontal edge. Beyond that, keep the
     * existing and incoming rows attached to the finger without elastic resistance.
     * Only the document ends retain a damped pull.
     */
    private fun extendPanPaginated(dx0: Double, dy: Double) {
        var dx = dx0
        val pull = state.flipOffsetX
        if (pull != 0.0 && dx * pull < 0.0) {
            // Retracting unwinds at the rate the pull was built, so dragging back to the start lands where it began.
            val (relaxed, rest) = PaginatedFlipPolicy.retract(pull, dx, pullGain(if (pull > 0.0) 1 else -1))
            state.flipOffsetX = relaxed
            dx = rest
        }
        val beforeX = state.scrollX
        state.scrollBy(dx, dy)
        val leftover = dx - (state.scrollX - beforeX)
        if (leftover != 0.0) {
            val direction = if (leftover > 0.0) 1 else -1
            val hasNeighbour = state.currentRow + direction in state.rowRanges().indices
            val previous = state.flipOffsetX
            val cap = if (hasNeighbour) {
                state.linkedPageTravel(state.currentRow + direction)
            } else state.viewportW.toDouble()
            // A mild boundary resistance indicates that there is no existing next row.
            // The separate, longer add-page threshold protects against accidental creation.
            val isAddPageEdge = direction > 0 && state.currentRow == state.rowRanges().lastIndex
            state.flipOffsetX = (previous + leftover * pullGain(direction)).coerceIn(-cap, cap)
            val threshold = if (isAddPageEdge) {
                PaginatedFlipPolicy.addPageThreshold(state.viewportW, state.devicePxPerDp)
            } else pageFlipThreshold()
            if (abs(previous) < threshold && abs(state.flipOffsetX) >= threshold) onHaptic()
        }
    }

    /** Share of finger travel past the row edge that becomes pull: all of it toward a neighbour, damped at the note's ends. */
    private fun pullGain(direction: Int): Double = when {
        state.currentRow + direction in state.rowRanges().indices -> 1.0
        direction > 0 -> ADD_PAGE_PULL_GAIN
        else -> FLIP_RESIST
    }

    /** A page changes after a full edge pull or a shorter deliberate outward flick. */
    private fun pageFlipThreshold(): Double =
        PaginatedFlipPolicy.threshold(state.viewportW, state.devicePxPerDp, state.zoom)

    /** Release a paginated drag without changing the vertical-scrolling gesture path. */
    private fun endPanPaginated() {
        val rows = state.rowRanges().size
        val pull = state.flipOffsetX
        // A finger that stopped before lifting has no flick left, however fast it moved earlier.
        val stopped = System.nanoTime() / 1_000_000L - lastMoveMs > PaginatedFlipPolicy.RELEASE_MOTION_MAX_AGE_MS
        val v = if (stopped) Pt.ZERO else panCfg().panDelta(panVel.x, panVel.y)
        val deliberate = PaginatedFlipPolicy.shouldCommitOnRelease(
            pull, state.viewportW, state.devicePxPerDp, v.x, v.y, state.zoom,
        )
        when {
            // Appending a new page remains distance-only to avoid unintended document edits.
            pull >= PaginatedFlipPolicy.addPageThreshold(state.viewportW, state.devicePxPerDp) &&
                state.currentRow >= rows - 1 -> {
                stopPageFlipAnimation()
                clearFlipPull()
                onAddPageAtEnd()
                val grown = state.rowRanges().size
                if (grown > rows) flipTo(grown - 1) else { onViewChanged(); requestRender() }
            }
            deliberate && pull > 0.0 && state.currentRow < rows - 1 ->
                flipTo(state.currentRow + 1)
            deliberate && pull < 0.0 && state.currentRow > 0 ->
                flipTo(state.currentRow - 1)
            pull != 0.0 -> {
                animateFlipPullBack()
                onViewChanged()
                requestRender()
            }
            else -> startPanFling()
        }
    }

    /** Continue the existing drag until the linked neighbouring row fully occupies the viewport. */
    private fun flipTo(rowIndex: Int) {
        stopFling()
        val direction = if (rowIndex > state.currentRow) 1.0 else -1.0
        val target = direction * state.linkedPageTravel(rowIndex)
        beginPageFlipAnimation(state.flipOffsetX, target, rowIndex)
    }

    /** A cancelled drag simply slides the same two pages back into their starting positions. */
    private fun animateFlipPullBack() {
        if (state.flipOffsetX == 0.0) return
        stopFling()
        beginPageFlipAnimation(state.flipOffsetX, 0.0, null)
    }

    private fun stopPageFlipAnimation() {
        pageFlipAnimating = false
        state.pageFlipAnimating = false
        pageFlipDestinationRow = null
        choreographer.removeFrameCallback(pageFlipFrame)
    }

    /** Land the turn in flight now: on its new page, or at rest for a cancelled pull. */
    private fun finishPageFlip() {
        val destination = pageFlipDestinationRow
        stopPageFlipAnimation()
        destination?.let { state.landFlip(it) }
        state.flipOffsetX = 0.0
        onViewChanged()
        requestRender()
    }

    private fun beginPageFlipAnimation(from: Double, to: Double, destination: Int?) {
        stopPageFlipAnimation()
        pageFlipStartOffset = from
        pageFlipTargetOffset = to
        pageFlipDestinationRow = destination
        state.flipOffsetX = from
        pageFlipStartMs = System.nanoTime() / 1_000_000L
        // The release continues the drag instead of feeling like a second, fixed-duration
        // transition. A near-complete pull settles almost immediately; a shorter flick
        // uses a longer but still brisk ease-out.
        val remainingFraction = abs(to - from) / maxOf(abs(to), state.viewportW * 0.5)
        pageFlipDurationMs = (75.0 + remainingFraction * 125.0).coerceIn(80.0, 205.0)
        pageFlipAnimating = true
        state.pageFlipAnimating = true
        choreographer.postFrameCallback(pageFlipFrame)
    }

    private fun stepPageFlip(frameTimeNanos: Long) {
        if (!pageFlipAnimating) return
        val now = frameTimeNanos / 1_000_000L
        val t = ((now - pageFlipStartMs) / pageFlipDurationMs).coerceIn(0.0, 1.0)
        val remaining = 1.0 - t
        val eased = 1.0 - remaining * remaining * remaining
        state.flipOffsetX = pageFlipStartOffset +
            (pageFlipTargetOffset - pageFlipStartOffset) * eased
        if (t >= 1.0 || abs(state.flipOffsetX - pageFlipTargetOffset) < 0.35) {
            finishPageFlip()
        } else {
            choreographer.postFrameCallback(pageFlipFrame)
        }
        requestRender()
    }

    // --- inertial fling ---

    private fun startTrackingVelocity(vx: Double, vy: Double) {
        stopFling()
        lastPan = Pt(vx, vy)
        lastMoveMs = System.nanoTime() / 1_000_000L
        panVel = Pt.ZERO
    }

    private fun trackVelocity(vx: Double, vy: Double) {
        val now = System.nanoTime() / 1_000_000L
        val dt = ((now - lastMoveMs).coerceAtLeast(1L)) / 1000.0
        // Single Pt allocation: the instantaneous velocity is folded inline instead of
        // allocating a throwaway Pt for it. Runs per pointer event during pan/pinch.
        panVel = Pt(panVel.x * VEL_SMOOTH + ((vx - lastPan.x) / dt) * (1 - VEL_SMOOTH),
            panVel.y * VEL_SMOOTH + ((vy - lastPan.y) / dt) * (1 - VEL_SMOOTH))
        lastMoveMs = now
    }

    /** Glide on after a lifted pan, unless the pen's side button drove it: that one stops dead. */
    private fun startPanFling() {
        if (!panFromPenButton) startFling(panVel)
    }

    private fun startFling(fingerVel: Pt) {
        val vel = panCfg().panDelta(-fingerVel.x, -fingerVel.y) // scroll moves opposite the finger
        if (!flingEnabled || !panCfg().panGlide || vel.length() < FLING_MIN_START) return
        flingVel = vel
        flinging = true
        lastFlingMs = System.nanoTime() / 1_000_000L
        choreographer.postFrameCallback(flingFrame)
    }

    private fun stopFling() {
        flinging = false
    }

    private fun stepFling(frameTimeNanos: Long) {
        if (!flinging) return
        val now = frameTimeNanos / 1_000_000L
        val dt = ((now - lastFlingMs).coerceIn(1L, 40L)) / 1000.0
        lastFlingMs = now
        val beforeX = state.scrollX
        val beforeY = state.scrollY
        state.scrollBy(flingVel.x * dt, flingVel.y * dt)
        val decay = exp(-FLING_FRICTION * dt)
        flingVel = Pt(flingVel.x * decay, flingVel.y * decay)
        onViewChanged()
        requestRender()
        val moved = state.scrollX != beforeX || state.scrollY != beforeY
        if (flingVel.length() < FLING_MIN_STOP || !moved) {
            flinging = false
        } else {
            choreographer.postFrameCallback(flingFrame)
        }
    }

    // --- disappearing ink (magic wand) ---

    /** Drop all held ephemeral strokes and stop any pending or running fade. */
    private fun clearFading() {
        cancelFadeTimer()
        stopFade()
        fadingStrokes.clear()
        fadeAlpha = 1.0
    }

    /** (Re)start the debounce so the held batch fades only once drawing has paused. */
    private fun scheduleFade() {
        cancelFadeTimer()
        val r = Runnable { startFade() }
        fadeTimerRunnable = r
        handler.postDelayed(r, WAND_HOLD_MS)
    }

    private fun cancelFadeTimer() {
        fadeTimerRunnable?.let { handler.removeCallbacks(it) }
        fadeTimerRunnable = null
    }

    private fun startFade() {
        fadeTimerRunnable = null
        if (fadingStrokes.isEmpty()) return
        // Still drawing: the batch only fades once the pen has been up for the whole hold.
        if (liveStroke != null) {
            scheduleFade()
            return
        }
        fading = true
        fadeAlpha = 1.0
        fadeStartMs = System.nanoTime() / 1_000_000L
        choreographer.postFrameCallback(fadeFrame)
    }

    private fun stopFade() {
        fading = false
    }

    private fun stepFade(frameTimeNanos: Long) {
        if (!fading) return
        val now = frameTimeNanos / 1_000_000L
        val t = ((now - fadeStartMs).toDouble() / WAND_FADE_MS).coerceIn(0.0, 1.0)
        fadeAlpha = (1.0 - t) * (1.0 - t) // ease-out so the batch melts away rather than blinking off
        requestRender()
        if (t >= 1.0) {
            fadingStrokes.clear()
            fadeAlpha = 1.0
            fading = false
        } else {
            choreographer.postFrameCallback(fadeFrame)
        }
    }

    // --- elastic overscroll release ---

    /** Finger lifted while the bottom elastic was stretched: add a page if pulled far enough, then spring back. */
    private fun releaseOverscroll() {
        stopFling()
        if (state.overscrollY >= OVERSCROLL_TRIGGER) {
            onAddPageAtEnd()
            // The stretch is spent: sink it below the trigger so a re-grab mid-spring
            // cannot release it as a second add.
            state.overscrollY = OVERSCROLL_TRIGGER - 1.0
        }
        overscrollArmed = false
        if (!overscrollSettling) {
            overscrollSettling = true
            lastOverscrollMs = System.nanoTime() / 1_000_000L
            choreographer.postFrameCallback(overscrollFrame)
        }
    }

    private fun stopOverscrollSettle() {
        overscrollSettling = false
    }

    /** Drop the elastic immediately (no spring) — used when a gesture is cancelled or supplanted. */
    private fun clearOverscroll() {
        overscrollSettling = false
        overscrollArmed = false
        state.overscrollY = 0.0
    }

    /** Fold any paginated edge-pull back into the (clamped) scroll, with no animation. */
    private fun clearFlipPull() {
        if (state.flipOffsetX != 0.0) {
            state.scrollX += state.flipOffsetX
            state.flipOffsetX = 0.0
            state.clampScroll()
        }
    }

    /**
     * Drop any in-flight scroll/zoom physics and partial gesture so the previous document's fling,
     * elastic stretch or half-finished pan can't bleed into a freshly opened one. The editor calls
     * this whenever it swaps the open document — otherwise a stale fling/overscroll could leave the
     * new document at (or believing it is at) its bottom, spuriously arming add-page on first scroll.
     */
    fun resetGestureState() {
        stopFling()
        stopPageFlipAnimation()
        state.flipOffsetX = 0.0
        clearOverscroll()
        cancelDwell()
        clearFading()
        crossedSegments.clear() // they belong to the outgoing document, whose history is gone
        crossedPieces.clear()
        dwellEligible = false
        drawingIsCalibrated = false
        onyxStroke = false
        onyxErasing = false
        jetpackWet?.cancelNow()
        downView = null
        pinchStartView = null
        touchTakenBack = false
        mode = PointerMode.IDLE
        dismissPressAt = null
        lastPan = Pt.ZERO
        panVel = Pt.ZERO
    }

    private fun stepOverscrollSettle(frameTimeNanos: Long) {
        if (!overscrollSettling) return
        val now = frameTimeNanos / 1_000_000L
        val dt = ((now - lastOverscrollMs).coerceIn(1L, 40L)) / 1000.0
        lastOverscrollMs = now
        state.overscrollY *= exp(-OVERSCROLL_SPRING * dt) // exponential ease toward rest
        if (state.overscrollY < 0.5) {
            state.overscrollY = 0.0
            overscrollSettling = false
        } else {
            choreographer.postFrameCallback(overscrollFrame)
        }
        onViewChanged()
        requestRender()
    }

    // --- PINCH ---

    private fun beginPinch(e: MotionEvent) {
        liveStroke = null
        strokePageIndex = null
        dropTapeDraft()
        cancelDwell() // a second finger turns the gesture into a zoom; don't snap a shape mid-pinch
        dwellEligible = false
        bandRect = null
        lassoPoints.clear()
        if (mode == PointerMode.SHOT) clearScreenshot() // a second finger turns the drag into a zoom
        if (mode == PointerMode.SHOT_RESIZE || mode == PointerMode.SHOT_MOVE) abandonScreenshotAdjust()
        clearOverscroll() // a second finger ends any bottom-pull; the elastic snaps away
        clearFlipPull() // ...and any paginated edge-pull folds back into the scroll
        pinchStartView = state.snapshotView()
        mode = PointerMode.PINCH
        val a = Pt(e.getX(0).toDouble(), e.getY(0).toDouble())
        val b = Pt(e.getX(1).toDouble(), e.getY(1).toDouble())
        val mid = (a + b) * 0.5
        val midX = mid.x
        val midY = mid.y
        pinchInitDist = a.distanceTo(b).coerceAtLeast(1.0)
        pinchInitZoom = state.zoom
        pinchAnchorContent = state.viewportToContent(mid)
        pinchGate.start(a, b)
        startTrackingVelocity(mid.x, mid.y)
    }

    /** The fingers just left the still zone: the pinch starts from where they are, so the view does not jump. */
    private fun engagePinch(dist: Double, mid: Pt) {
        pinchInitDist = dist
        pinchInitZoom = state.zoom
        pinchAnchorContent = state.viewportToContent(mid)
        startTrackingVelocity(mid.x, mid.y)
        onPinchEngaged()
    }

    /** Tells [onUserDraggedView] the first time this touch has [moved] the view past tap range. */
    private fun noteViewDragged(moved: Boolean) {
        if (!moved || viewDragged) return
        viewDragged = true
        onUserDraggedView?.invoke()
    }

    private fun updatePinch(e: MotionEvent) {
        if (e.pointerCount < 2) return
        val a = Pt(e.getX(0).toDouble(), e.getY(0).toDouble())
        val b = Pt(e.getX(1).toDouble(), e.getY(1).toDouble())
        val dist = a.distanceTo(b)
        if (dist < 1e-3) return
        val mid = (a + b) * 0.5
        if (!pinchGate.engaged) {
            if (!pinchGate.passes(a, b)) return
            engagePinch(dist, mid)
        }
        onUserMovedView?.invoke()
        trackVelocity(mid.x, mid.y)
        noteViewDragged(true)
        // Zoom lock: pan only (keep the initial zoom).
        val raw = (pinchInitZoom * (dist / pinchInitDist)).coerceIn(state.minZoom, state.maxZoom)
        val wasFit = state.fitWidthActive || state.fitHeightActive
        // Magnetic fit: the live zoom sticks to fit-width, and paginated fit-height, while within
        // the band (pinch past it to break free). A locked pinch is pan-only, so it never snaps.
        val z = if (state.zoomLocked) pinchInitZoom else state.snapZoomToFit(raw)
        if (!state.zoomLocked) {
            state.zoom = z
            val nowFit = state.fitWidthActive || state.fitHeightActive
            if (!wasFit && nowFit) onFitWidthSnapped()
            else if (wasFit && !nowFit) onFitWidthReleased()
        }
        // A two-finger pan held at its zoom (locked, or on a fit magnet) keeps prefetching like a one-finger one.
        if (z != pinchInitZoom) state.zoomingInProgress = true
        state.zoom = z
        if (pinchPanAllowed()) {
            val pan = panCfg()
            val targetX = if (pan.lockPanX) state.scrollX else pinchAnchorContent.x * z - mid.x
            val targetY = if (pan.lockPanY) state.scrollY else pinchAnchorContent.y * z - mid.y
            state.scrollX = targetX
            state.scrollY = targetY
            state.clampScroll()
            // Only a pan-only (zoom-locked) pinch works the elastics. While the zoom is changing the
            // clamp rejects scroll for reasons that have nothing to do with reaching past the end.
            if (state.zoomLocked) applyPinchElastic(targetX - state.scrollX, targetY - state.scrollY)
        }
        lastPan = Pt(mid.x, mid.y)
        onViewChanged() // live zoom %: refresh the toolbar each pinch frame, not just at the end
        requestRender()
    }

    /**
     * Work the scroll the clamp rejected into the same elastics a one-finger pan drives: the
     * add-page stretch scrolling vertically, the edge-pull paginated. Without this a two-finger
     * pan — the only pan there is with zoom locked to two fingers — could never reach either.
     *
     * The pinch positions the scroll from a fixed content anchor, so the rejected amount is the
     * whole overshoot rather than one frame's worth: the elastic is set, not accumulated.
     */
    private fun applyPinchElastic(overX: Double, overY: Double) {
        if (state.verticalScroll) {
            state.overscrollY =
                if (overY > 0.0 && state.isDocumentEndVisible()) (overY * OVERSCROLL_RESIST).coerceAtMost(OVERSCROLL_MAX)
                else 0.0
            updateOverscrollArmed()
            return
        }
        val cap = FLIP_MAX_FRACTION * state.viewportW
        val threshold = pageFlipThreshold()
        val armedBefore = abs(state.flipOffsetX) >= threshold
        state.flipOffsetX = (overX * FLIP_RESIST).coerceIn(-cap, cap)
        if (!armedBefore && abs(state.flipOffsetX) >= threshold) onHaptic()
    }

    private fun endPinch() {
        mode = PointerMode.IDLE
        pinchStartView = null
        if (state.zoomingInProgress) {
            state.zoomingInProgress = false
            state.invalidateCachesForZoom() // keep stale surfaces to blit until the sharp rebuild lands
        }
        onViewChanged()
        requestRender()
        if (!pinchGate.engaged || !pinchPanAllowed()) return
        when {
            state.overscrollY > 0.0 -> releaseOverscroll()
            !state.verticalScroll && state.flipOffsetX != 0.0 -> endPanPaginated()
            else -> startFling(panVel)
        }
    }

    private fun abortGesture() {
        cancelLongPress()
        cancelDwell()
        dwellEligible = false
        onyxStroke = false
        onyxErasing = false
        jetpackWet?.cancelNow()
        drawingIsCalibrated = false
        snappedSelectionPendingMenu = false
        strokeDismissedSelection = false
        panMayCommitText = false
        stopFling()
        clearFlipPull()
        clearOverscroll()
        pinchStartView = null
        if (mode == PointerMode.ERASE) endErase() // what a cancelled erase took stays one undo step
        if (mode == PointerMode.VERTEX) abandonVertex()
        if (mode == PointerMode.JOINT) jointEdit?.restore()
        jointEdit = null
        if (mode == PointerMode.SLIDE) slideBefore?.let { slideSel?.item?.restoreGeometry(it) }
        slideSel = null
        slideBefore = null
        if (mode == PointerMode.POLYGON) showPolygonDraft(null)
        if (mode == PointerMode.ROOM) insertSpace.abort()
        if (mode == PointerMode.OMIT) omitPage = -1
        roomButton = null
        omitButton = null
        if (mode == PointerMode.MOVE) { moveOffset = Pt.ZERO; snapGuides = emptyList() }
        if (mode == PointerMode.TRANSFORM) { txPreview = false; txPreviewWorld = null; txPreviewMixed = false }
        if (mode == PointerMode.MOVE || mode == PointerMode.TRANSFORM || mode == PointerMode.VERTEX || mode == PointerMode.JOINT) {
            for ((_, f) in follows) f.restore()
        }
        looseBefore = null
        endFollow()
        pushStrokeEdit(null) // a cancelled crossing still left segments on the pages behind it
        liveStroke = null
        strokePageIndex = null
        drawingIsCalibrated = false
        snapEngaged = false
        snapRunStartEdge = null
        snapCurrentEdge = null
        snapPenViewport = null
        pendingShape = null
        shapePageIndex = null
        dropTapeDraft()
        dropConnectorDraft()
        bandRect = null
        lassoPoints.clear()
        textDragRect = null
        // Cancel an in-progress capture drag; a frozen capture (mode IDLE) survives.
        if (mode == PointerMode.SHOT) { screenshotRect = null; onScreenshotMenu(null) }
        // A cancelled adjust puts the frozen capture back where it was.
        if (mode == PointerMode.SHOT_RESIZE || mode == PointerMode.SHOT_MOVE) abandonScreenshotAdjust()
        if (mode == PointerMode.PINCH && state.zoomingInProgress) {
            state.zoomingInProgress = false
            state.invalidateCachesForZoom()
        }
        mode = PointerMode.IDLE
        state.liveStrokeEnded()
    }

    private fun resolvePressure(e: MotionEvent, pointerIndex: Int, toolType: Int): Double =
        if (toolType == MotionEvent.TOOL_TYPE_STYLUS) e.getPressure(pointerIndex).toDouble().coerceIn(0.0, 1.0) else 1.0

    // --- overlay ---

    /** The live Omit range: a tinted band with its two cut lines, or the hovering pen's cut line. */
    private fun drawOmitOverlay(r: Renderer) {
        val accent = state.palette.accent
        if (mode != PointerMode.OMIT) {
            if (tool != Tool.OMIT) return
            val (pi, p) = omitHover ?: return
            val page = state.document.pages.getOrNull(pi) ?: return
            val f = state.footprint(page)
            val y = p.y.coerceIn(0.0, page.height)
            val line = state.fromPageSpaceRect(pi, Rect(f.left, y, f.w, 0.0))
            r.strokePolyline(listOf(line.topLeft, Pt(line.right, line.bottom)), Pen(accent, 1.6, cosmetic = true))
            return
        }
        val page = state.document.pages.getOrNull(omitPage) ?: return
        val a = minOf(omitStart.y, omitPen.y).coerceIn(0.0, page.height)
        val b = maxOf(omitStart.y, omitPen.y).coerceIn(0.0, page.height)
        if (b - a <= 0.0) return
        val f = state.footprint(page)
        val band = state.fromPageSpaceRect(omitPage, Rect(f.left, a, f.w, b - a))
        r.fillRect(band, accent.scaleAlpha(0.12))
        val pen = Pen(accent, 1.6, cosmetic = true)
        for (y in listOf(a, b)) {
            val line = state.fromPageSpaceRect(omitPage, Rect(f.left, y, f.w, 0.0))
            r.strokePolyline(listOf(line.topLeft, Pt(line.right, line.bottom)), pen)
        }
    }

    fun drawOverlay(r: Renderer) {
        val origin = state.origin()
        chrome = chromeColor()
        r.withSave {
            r.translate(origin.x, origin.y)
            r.scale(state.zoom, state.zoom)

            markupOverlay?.draw(r)

            linkOverlay?.draw(r)

            // Lifted (selected) items, drawn live at the move offset; one that bends to stay joined is drawn below.
            val previewWorld = if (mode == PointerMode.TRANSFORM && txPreview) txPreviewWorld else null
            for (sel in selection) {
                if (sel.item in followed) continue
                val pr = state.pageRects.getOrNull(sel.pageIndex) ?: continue
                if (state.isUnderText(state.document.pages[sel.pageIndex], sel.item)) continue // painted under the ink
                r.withSave {
                    r.translate(pr.left + moveOffset.x, pr.top + moveOffset.y)
                    state.applyPageTransform(r, state.document.pages[sel.pageIndex])
                    if (previewWorld != null) {
                        r.withSave {
                            applyPreviewAffine(r, state.affineToPageSpace(sel.pageIndex, previewWorld))
                            paintPageInverted(r, sel.pageIndex) { rr -> state.paintItem(sel.item, rr) }
                        }
                    } else {
                        paintPageInverted(r, sel.pageIndex) { rr -> state.paintItem(sel.item, rr) }
                    }
                }
            }

            // Connectors kept joined to what moves, placed in the model frame by frame.
            for ((pi, f) in follows) {
                val pr = state.pageRects.getOrNull(pi) ?: continue
                r.withSave {
                    r.translate(pr.left, pr.top)
                    state.applyPageTransform(r, state.document.pages[pi])
                    paintPageInverted(r, pi) { rr -> for (item in f.items) state.paintItem(item, rr) }
                }
            }

            // The text box being typed in, out of the cache and drawn here as it changes.
            editingText?.let { box ->
                val pr = state.pageRects.getOrNull(editingPageIndex)
                if (pr != null) {
                    r.withSave {
                        r.translate(pr.left, pr.top)
                        state.applyPageTransform(r, state.document.pages[editingPageIndex])
                        paintPageInverted(r, editingPageIndex) { rr -> state.paintItem(box, rr) }
                    }
                    // Only a box with a width of its own shows where its lines will wrap.
                    if (!box.autoWidth) r.strokePolygon(boxFrame(state.fromPageSpaceRect(editingPageIndex, box.bounds())), boxFramePen())
                }
            }

            // A shape whose label is being typed, out of the cache and drawn here without its words.
            editingLabel?.let { shape ->
                val pr = state.pageRects.getOrNull(labelPageIndex)
                if (pr != null) {
                    r.withSave {
                        r.translate(pr.left, pr.top)
                        state.applyPageTransform(r, state.document.pages[labelPageIndex])
                        paintPageInverted(r, labelPageIndex) { rr -> shape.paint(rr) }
                    }
                }
            }

            // Live in-progress stroke / shape preview, clipped to its page. The stroke goes through
            // the wet cache, which blits whatever has stopped moving instead of refilling it.
            // A sticky stroke is clipped to its paper as well, so it never reads as page ink.
            // Either front-buffered trail (GL pad or Jetpack fallback) showing means the canvas
            // must not paint the live stroke a second time underneath it.
            if (frontInk?.live != true && jetpackWet?.isShowing != true) {
                liveStroke?.let { stroke ->
                    paintClippedToPage(r, strokePageIndex) {
                        val sticky = if (strokePageIndex == stickyDrawPage) stickyDrawTarget else null
                        if (sticky != null) {
                            r.withSave {
                                r.clipRect(sticky.rect)
                                state.paintLiveStroke(r, stroke, strokePageIndex)
                            }
                        } else {
                            state.paintLiveStroke(r, stroke, strokePageIndex)
                        }
                    }
                }
            }
            pendingShape?.let { shape -> paintClippedToPage(r, shapePageIndex) { paintPageInverted(r, shapePageIndex) { rr -> shape.paint(rr) } } }
            pendingTape?.let { tape -> paintClippedToPage(r, tapePageIndex) { paintPageInverted(r, tapePageIndex) { rr -> tape.paint(rr) } } }
            connectorDraft?.let { d -> paintClippedToPage(r, connectorPage) { paintPageInverted(r, connectorPage) { rr -> d.connector.paint(rr) } } }
            pendingTable?.let { table -> paintClippedToPage(r, tableDrawPageIndex) { paintPageInverted(r, tableDrawPageIndex) { rr -> table.paint(rr) } } }

            // Disappearing ink (magic wand): ephemeral strokes drawn live at the shared fade alpha,
            // without mutating their stored colour. Highlighters keep their MULTIPLY look while fading.
            for (fs in fadingStrokes) {
                // Still on the front buffer, which would otherwise draw it a second time.
                if (frontInk?.holding(fs.stroke) == true) continue
                paintClippedToPage(r, fs.pageIndex) {
                    r.saveLayerBlended(fs.stroke.paintBounds(), fadeAlpha, fs.stroke.blendMode)
                    paintPageInverted(r, fs.pageIndex) { rr -> fs.stroke.paint(rr) }
                    r.restore()
                }
            }

            // Screenshot capture region: the live drag rect, kept frozen until "copy as image" is used.
            screenshotRect?.let { shot ->
                r.strokeRect(shot, chromePen(1.6))
                // Once frozen, its handles stay on screen: the capture can be adjusted, not redrawn.
                if (mode != PointerMode.SHOT) {
                    val side = HANDLE_SIZE / state.zoom
                    for (h in ResizeMath.boxHandles(shot)) {
                        r.fillRect(Rect(h.content.x - side / 2, h.content.y - side / 2, side, side), chrome)
                    }
                }
            }

            for ((a, b) in snapGuides) r.strokePolyline(listOf(a, b), chromePen(1.0))

            // Selection chrome.
            val accent = chromePen(1.3)
            // Search matches, then the flow caret + selection highlight, under the selection chrome; then the PDF's.
            searchTints?.draw(r)
            flowText?.drawOverlay(r)
            pdfText?.drawOverlay(r)

            when {
                mode == PointerMode.BAND -> bandRect?.let { r.strokeRect(it, accent) }
                mode == PointerMode.TEXT_DRAG -> textDragRect?.let { r.strokeRect(it, accent) }
                (mode == PointerMode.LASSO_DRAW || lassoErasing) && lassoPoints.size >= 2 ->
                    r.strokePolyline(lassoPoints, chromePen(1.3))
                selection.isNotEmpty() && mode != PointerMode.CROP ->
                    selectionChromeBox()?.let { obb ->
                        r.strokePolygon(obb.corners().map { Pt(it.x + moveOffset.x, it.y + moveOffset.y) }, accent)
                    }
            }

            // Crop mode: dim the trimmed border and show the crop rect + handles instead of the box.
            if (mode == PointerMode.CROP) {
                drawCrop(r)
            } else
            // Resize + rotate handles for the settled selection (single, multi, or mixed).
            if (selection.isNotEmpty() && mode != PointerMode.BAND && mode != PointerMode.LASSO_DRAW) {
                val side = HANDLE_SIZE / state.zoom
                val sel = state.selectionAccent(selectionPageIndex())
                // Rotate grip: a short stem out from the box's top edge up to a round handle.
                selectionRotatePoint()?.let { rp ->
                    selectionChromeBox()?.let { obb ->
                        val base = ResizeMath.obbTopMid(obb)
                        val stemTop = Pt(base.x + moveOffset.x, base.y + moveOffset.y)
                        val grip = Pt(rp.x + moveOffset.x, rp.y + moveOffset.y)
                        r.strokePolyline(listOf(grip, stemTop), Pen(sel, 1.3, cosmetic = true))
                        r.fillCircle(grip, side * 0.6, sel)
                    }
                }
                for (h in selectionResizeHandles()) {
                    val c = Pt(h.content.x + moveOffset.x, h.content.y + moveOffset.y)
                    r.fillRect(Rect(c.x - side / 2, c.y - side / 2, side, side), sel)
                }
                drawTableChrome(r)
                selectionMoveGrip()?.let { g ->
                    val c = Pt(g.x + moveOffset.x, g.y + moveOffset.y)
                    r.fillCircle(c, side * 0.8, sel)
                    val glyph = Pen(state.onSelectionAccent(selectionPageIndex()), 1.6, cosmetic = true)
                    for (run in ResizeMath.moveGlyph(c, side * 0.5)) r.strokePolyline(run, glyph)
                }
                drawEditDots(r)
                drawConnectorChrome(r)
            }

            // Where a connector can glue, while one is armed or an end is being dragged.
            if (marking) drawConnectionMarks(r)

            // Room on the pages, the cut a hovering pen would make, while Insert space is armed.
            if (tool == Tool.INSERT_SPACE || insertSpace.active) insertSpace.drawOverlay(r, state.visibleContentRect())
            if (tool == Tool.OMIT || mode == PointerMode.OMIT) drawOmitOverlay(r)

            // The far side's live runs, over content and chrome but in content space
            // (the page offset + transform only make sense under origin + zoom).
            remoteLive?.draw(r)
        }

        // Note icons: chrome of one size at any zoom, so in viewport space.
        noteIcons?.draw(r)

        drawBookmarkRibbons(r)

        // Coordinate-link marker, in viewport space so it stays one size while panning/zooming.
        if (pointPick != null && pointPickMarkerPage in state.pageRects.indices) {
            val at = state.contentToViewport(state.fromPageSpace(pointPickMarkerPage, pointPickMarkerLocal))
            val accent = state.palette.accent
            val ring = 13.0 * state.devicePxPerDp
            val pen = Pen(accent, 2.0, cosmetic = true)
            r.strokeEllipse(at, ring, ring, pen)
            r.fillCircle(at, 4.0 * state.devicePxPerDp, accent)
            for (seg in listOf(
                Pt(at.x - ring * 1.45, at.y) to Pt(at.x - ring - 2.0, at.y),
                Pt(at.x + ring + 2.0, at.y) to Pt(at.x + ring * 1.45, at.y),
                Pt(at.x, at.y - ring * 1.45) to Pt(at.x, at.y - ring - 2.0),
                Pt(at.x, at.y + ring + 2.0) to Pt(at.x, at.y + ring * 1.45),
            )) {
                r.strokePolyline(listOf(seg.first, seg.second), pen)
            }
        }

        // Each room's close button while Insert space is armed, and the room's height beside the pen while it drags.
        if (tool == Tool.INSERT_SPACE || insertSpace.active) insertSpace.drawViewport(r)
        // Each omission marker's show/hide and remove buttons while Omit is armed (hidden during a drag).
        if (tool == Tool.OMIT && mode != PointerMode.OMIT) omissionControls.draw(r)

        // Eraser cursor (viewport space, after the transform is restored).
        eraserCursor?.let {
            val radius = eraserRadius() * state.zoom
            r.strokeEllipse(it, radius, radius, Pen(state.palette.textDim, 1.3, cosmetic = true))
        }

        // Ruler (viewport space; floats above all content and the live stroke).
        if (ruler.visible) drawRuler(r)
    }

    /** The page the selection sits on, or null (the current page) when nothing is selected. */
    private fun selectionPageIndex(): Int? = selection.firstOrNull()?.pageIndex

    /**
     * A marquee pen: dashed, so chrome reads as chrome rather than as ink, off the same dp runs
     * the infinite canvas tessellates its own from, so a band, a lasso and a selection box look
     * like each other and like themselves on the other canvas. A cosmetic pen takes its dash runs
     * in device px, which is what the conversion here produces.
     */
    private fun chromePen(width: Double): Pen = Pen(
        state.selectionAccent(selectionPageIndex()),
        width,
        cosmetic = true,
        dashed = true,
        dashOn = com.xnotes.core.infinite.OverlayTessellator.DASH_ON_DP * state.devicePxPerDp,
        dashGap = com.xnotes.core.infinite.OverlayTessellator.DASH_GAP_DP * state.devicePxPerDp,
    )

    /** Paint page content through its color-inversion wrapper, resetting the shared [r] after. */
    private inline fun paintPageInverted(r: Renderer, pageIndex: Int?, paint: (Renderer) -> Unit) {
        val page = state.document.pages.getOrNull(pageIndex ?: -1)
        if (page == null) return paint(r)
        val rr = state.contentRenderer(r, page)
        try {
            paint(rr)
        } finally {
            state.resetContentRenderer(r)
        }
    }

    private inline fun paintClippedToPage(r: Renderer, pageIndex: Int?, crossinline paint: () -> Unit) {        val pi = pageIndex ?: -1
        val pr = state.pageRects.getOrNull(pi) ?: return
        r.withSave {
            r.clipRect(pr)
            r.translate(pr.left, pr.top)
            state.applyPageTransform(r, state.document.pages[pi])
            paint()
        }
    }

    // --- ruler ---

    private fun beginRulerTransform(e: MotionEvent) {
        cancelLongPress()
        val a = Pt(e.getX(0).toDouble(), e.getY(0).toDouble())
        val b = Pt(e.getX(1).toDouble(), e.getY(1).toDouble())
        rulerXformStartCentroid = (a + b) * 0.5
        rulerXformStartFingerAngle = atan2(b.y - a.y, b.x - a.x)
        rulerXformStartCenter = ruler.center
        rulerXformStartRuler = ruler.angleRad
        rulerSnap.begin()
        mode = PointerMode.RULER_TRANSFORM
        requestRender()
    }

    private fun updateRulerTransform(e: MotionEvent) {
        if (e.pointerCount < 2) return
        val a = Pt(e.getX(0).toDouble(), e.getY(0).toDouble())
        val b = Pt(e.getX(1).toDouble(), e.getY(1).toDouble())
        if (!ruler.lockPosition) {
            ruler.center = rulerXformStartCenter + ((a + b) * 0.5 - rulerXformStartCentroid)
            clampRuler()
        }
        if (!ruler.lockAngle) {
            ruler.angleRad = rulerSnap.angle(rulerXformStartRuler + (atan2(b.y - a.y, b.x - a.x) - rulerXformStartFingerAngle), e.eventTime)
        }
        requestRender()
    }

    private fun clampRuler() = ruler.clampCenter(
        state.insetLeft, state.insetTop, state.insetLeft + state.clearW, state.insetTop + state.clearH)

    /** How far the rotation handles sit from the ruler centre (kept on-screen). */
    private fun rulerHandleDist(): Double = 0.30 * minOf(state.viewportW, state.viewportH).toDouble()

    /** Drag a rotation handle: spin the ruler about its centre so the grabbed handle tracks the pointer. */
    private fun updateRulerRotate(e: MotionEvent) {
        if (ruler.lockAngle) return
        val idx = e.findPointerIndex(drawingPointerId).coerceAtLeast(0)
        val v = (Pt(e.getX(idx).toDouble(), e.getY(idx).toDouble()) - ruler.center) * rulerRotateSign
        if (v.length() < 1e-3) return
        ruler.angleRad = rulerSnap.angle(atan2(v.y, v.x), e.eventTime)
        requestRender()
    }

    /**
     * The ruler magnet for a viewport draw point. Engages when the pen enters the snap band beside a
     * long edge, then clamps the ink onto that edge — so a stroke can't pass through the body — and
     * releases only when the pen retreats back out past the band on the engaged side. Updates the
     * engagement state and returns the point to actually draw.
     */
    private fun magnetize(vp: Pt): Pt {
        if (!ruler.visible) return vp
        val ht = ruler.thicknessPx / 2.0
        val band = RULER_SNAP_DP * state.devicePxPerDp
        val across = ruler.signedAcross(vp)
        val active = when {
            snapEngaged -> {
                // Release only on an outward retreat past the band on the engaged side; pushing inward
                // (toward/through the body) stays clamped to the edge, so ink can't cross the ruler.
                val retreated = if (snapTopSide) across > ht + band else across < -(ht + band)
                if (retreated) {
                    snapEngaged = false
                    snapRunStartEdge = null
                    snapCurrentEdge = null
                }
                snapEngaged
            }
            abs(across) <= ht + band -> {
                snapTopSide = across >= 0.0
                snapEngaged = true
                true
            }
            else -> false
        }
        if (!active) return vp
        snapPenViewport = vp
        val edge = ruler.projectToEdge(vp, snapTopSide)
        if (snapRunStartEdge == null) snapRunStartEdge = edge
        snapCurrentEdge = edge
        return edge
    }

    /** Paint the ruler in viewport space: an infinite frosted band, dual-edge graduations and readouts. */
    private fun drawRuler(r: Renderer) {
        val pal = state.palette
        val density = state.devicePxPerDp
        // Visible along-range: project the four viewport corners onto the band's length axis.
        val d = ruler.direction()
        val vw = state.viewportW.toDouble()
        val vh = state.viewportH.toDouble()
        var sMin = Double.MAX_VALUE
        var sMax = -Double.MAX_VALUE
        for (c in listOf(Pt(0.0, 0.0), Pt(vw, 0.0), Pt(0.0, vh), Pt(vw, vh))) {
            val s = Geometry.dot(c - ruler.center, d)
            if (s < sMin) sMin = s
            if (s > sMax) sMax = s
        }
        val pad = 4.0 * density
        sMin -= pad
        sMax += pad

        // Body: a neutral frosted strip with thin neutral edges (no accent).
        val quad = ruler.bodyQuad(sMin, sMax)
        r.fillPolygon(quad, pal.panel.scaleAlpha(if (pal.isDark) 0.6 else 0.5))
        val edgePen = Pen(pal.textDim, 1.2, cosmetic = true)
        r.strokePolyline(listOf(quad[0], quad[1]), edgePen)
        r.strokePolyline(listOf(quad[3], quad[2]), edgePen)

        drawRulerTicks(r, density, pal, sMin, sMax)
        drawRulerButtons(r, pal)
        drawRulerHandles(r, density, pal)

        if (snapEngaged) {
            val a = snapRunStartEdge
            val b = snapCurrentEdge
            val pen = snapPenViewport
            if (a != null && b != null && pen != null) {
                val cm = RulerMath.viewportLenToCm(a.distanceTo(b), state.zoom, document.dpi)
                drawReadout(r, "%.1f cm".format(cm), pen + Pt(30.0, -30.0) * density, density, pal)
            }
        }
    }

    /** The two rotation handles with permanent angle readouts: counter-clockwise from −x on the +x
     *  side, clockwise from +x on the other. Dragging a handle spins the ruler about its centre. */
    private fun drawRulerHandles(r: Renderer, density: Double, pal: Palette) {
        val dist = rulerHandleDist()
        val radius = ruler.handleRadiusPx()
        // Readings are tied to the handle (not the screen side) so they never swap as the ruler turns:
        // the +direction handle reads counter-clockwise from +x, the −direction handle clockwise from −x.
        val phi = Math.toDegrees(atan2(ruler.direction().y, ruler.direction().x))
        val ccwFromPlusX = ((-phi) % 360 + 360) % 360
        val cwFromMinusX = (phi % 360 + 360) % 360
        val handles = ruler.handleCenters(dist)
        for (i in handles.indices) {
            val h = handles[i]
            r.fillCircle(h, radius, pal.menuBg.scaleAlpha(0.95))
            r.strokeEllipse(h, radius, radius, Pen(pal.text, 1.4, cosmetic = true))
            r.strokePolyline(arcPolyline(h, radius * 0.5, 25.0, 155.0, 10), Pen(pal.textDim, 1.3, cosmetic = true))
            r.strokePolyline(arcPolyline(h, radius * 0.5, 205.0, 335.0, 10), Pen(pal.textDim, 1.3, cosmetic = true))
            val deg = if (i == 0) ccwFromPlusX else cwFromMinusX
            val outward = (h - ruler.center).normalized()
            drawReadout(r, "%.0f°".format(deg), h + outward * (radius + 28.0 * density), density, pal)
        }
    }

    /** cm/mm graduations on BOTH long edges; spacing scales with zoom; origin (0) at the ruler centre. */
    private fun drawRulerTicks(r: Renderer, density: Double, pal: Palette, sMin: Double, sMax: Double) {
        val cmPx = RulerMath.contentPxPerCm(document.dpi) * state.zoom
        if (cmPx <= 0.0) return
        val d = ruler.direction()
        val n = ruler.normal()
        val ht = ruler.thicknessPx / 2.0
        val tickPen = Pen(pal.text, 1.0, cosmetic = true)
        val labelFont = FontSpec(5.0 * density)
        val showMinor = cmPx >= 46.0
        val showLabels = cmPx >= 26.0
        val unitPx = if (showMinor) cmPx / 10.0 else cmPx
        val unitsPerLabel = if (showMinor) 10 else 1
        val step = if (showMinor || cmPx >= 12.0) 1 else 5 // crowd guard when zoomed far out
        var j = Math.ceil(sMin / unitPx).toInt()
        val jMax = Math.floor(sMax / unitPx).toInt()
        while (j <= jMax) {
            if (step == 1 || j % step == 0) {
                val mid = ruler.center + d * (j * unitPx)
                val top = mid + n * ht
                val bot = mid - n * ht
                val len = when {
                    !showMinor || j % 10 == 0 -> ht * 0.46
                    j % 5 == 0 -> ht * 0.30
                    else -> ht * 0.18
                }
                r.strokePolyline(listOf(top, top - n * len), tickPen)
                r.strokePolyline(listOf(bot, bot + n * len), tickPen)
                if (showLabels && j % unitsPerLabel == 0) drawTickLabel(r, abs(j / unitsPerLabel), mid, labelFont, pal.textDim)
            }
            j++
        }
    }

    private fun drawTickLabel(r: Renderer, cm: Int, center: Pt, font: FontSpec, color: Rgba) {
        val s = cm.toString()
        val w = s.length * font.pointSize * 1.25 + 2.0
        val h = font.pointSize * 2.1
        r.drawText(s, Rect(center.x - w / 2.0, center.y - h / 2.0, w, h), font, color)
    }

    private fun drawRulerButtons(r: Renderer, pal: Palette) {
        val radius = ruler.buttonRadiusPx()
        for ((btn, c) in ruler.buttonCenters()) {
            val active = when (btn) {
                RulerButton.LOCK_POS -> ruler.lockPosition
                RulerButton.LOCK_ANGLE -> ruler.lockAngle
            }
            r.fillCircle(c, radius, pal.menuBg.scaleAlpha(0.95))
            r.strokeEllipse(c, radius, radius, Pen(if (active) pal.text else pal.border, 1.3, cosmetic = true))
            val pen = Pen(if (active) pal.text else pal.textDim, 1.4, cosmetic = true)
            when (btn) {
                RulerButton.LOCK_POS -> {
                    val rr = radius * 0.5
                    r.strokeEllipse(c, rr * 0.5, rr * 0.5, pen)
                    r.strokePolyline(listOf(Pt(c.x, c.y - rr), Pt(c.x, c.y - rr * 0.5)), pen)
                    r.strokePolyline(listOf(Pt(c.x, c.y + rr * 0.5), Pt(c.x, c.y + rr)), pen)
                    r.strokePolyline(listOf(Pt(c.x - rr, c.y), Pt(c.x - rr * 0.5, c.y)), pen)
                    r.strokePolyline(listOf(Pt(c.x + rr * 0.5, c.y), Pt(c.x + rr, c.y)), pen)
                }
                RulerButton.LOCK_ANGLE -> {
                    val s = radius * 0.5
                    val v = Pt(c.x - s, c.y + s)
                    r.strokePolyline(listOf(v, Pt(c.x + s, c.y + s)), pen)
                    r.strokePolyline(listOf(v, Pt(c.x + s, c.y - s)), pen)
                    r.strokePolyline(arcPolyline(v, s * 0.95, 0.0, -45.0, 6), pen)
                }
            }
        }
    }

    private fun arcPolyline(center: Pt, radius: Double, startDeg: Double, endDeg: Double, segments: Int): List<Pt> {
        val pts = ArrayList<Pt>(segments + 1)
        for (i in 0..segments) {
            val t = Math.toRadians(startDeg + (endDeg - startDeg) * i / segments)
            pts.add(Pt(center.x + radius * cos(t), center.y + radius * sin(t)))
        }
        return pts
    }

    /** A small pill + text readout in viewport space, kept on-screen. */
    private fun drawReadout(r: Renderer, text: String, at: Pt, density: Double, pal: Palette) {
        val font = FontSpec(7.0 * density, bold = true)
        val padX = 7.0 * density
        val padY = 4.0 * density
        val textW = text.length * font.pointSize * 1.25
        val textH = font.pointSize * 2.1
        val w = textW + padX * 2
        val h = textH + padY * 2
        val left = (at.x - w / 2.0).coerceIn(2.0, (state.viewportW - w - 2.0).coerceAtLeast(2.0))
        val top = (at.y - h / 2.0).coerceIn(2.0, (state.viewportH - h - 2.0).coerceAtLeast(2.0))
        r.fillRect(Rect(left, top, w, h), pal.menuBg.scaleAlpha(0.92))
        r.strokeRect(Rect(left, top, w, h), Pen(pal.textDim, 1.2, cosmetic = true))
        r.drawText(text, Rect(left + padX, top + padY, textW + 2.0, textH), font, pal.text)
    }

    companion object {
        const val MIN_SAMPLE_DIST = 1.0

        /** Viewport px a predicted nib may lead the last real sample by; display-only (see [showPredictedTip]). */
        const val PREDICT_MAX_STEP_PX = 48.0

        /** Content px a duplicate lands from its original, so the copy is visibly a copy. */
        const val DUPLICATE_NUDGE = 24.0

        /** Pen-up reduction tolerance, viewport px at the draw zoom (see [simplifyForCommit]). */
        const val SIMPLIFY_EPS = 0.2

        /** Scale on the ink low-pass lengths for a stroke drawn at [zoom], captured at pen-down
         *  and carried on the stroke. Screen-space like the capture gate and the pen-up tolerance:
         *  the smoothing hides the digitizer's jitter, which is a fixed size on screen, so writing
         *  small at high zoom must not be smoothed as if it were written large. Capped at 1 so
         *  zooming out cannot smear content detail the page will keep. */
        fun smoothScaleFor(zoom: Double): Double =
            if (zoom.isFinite() && zoom > 0.0) (1.0 / zoom).coerceAtMost(1.0) else 1.0

        const val MOVE_EPS = 0.01

        /** How close a moved edge must be, on screen, before it snaps to a margin or centre line. */
        const val MARGIN_SNAP_PX = 8.0

        /** Vendor key some pens send for a genuinely held side button (OnePlus Pad Go 2 Stylo,
         *  which reports a real down/up pair with auto-repeat rather than a momentary click). */
        const val VENDOR_HELD_BUTTON_KEYCODE = KeyEvent.KEYCODE_F21

        /** The Xiaomi Focus Pen Pro has no button and sends its pinch as a held key with auto-repeat. */
        const val FOCUS_PEN_PRO_PINCH_KEYCODE = KeyEvent.KEYCODE_BUTTON_7

        /** A finger lifting that Android judged accidental, a resting palm say (FLAG_CANCELED, Android 13 on). */
        fun isCancelledLift(e: MotionEvent): Boolean = isCancelledLift(e.flags, Build.VERSION.SDK_INT)

        internal fun isCancelledLift(flags: Int, sdk: Int): Boolean =
            sdk >= Build.VERSION_CODES.TIRAMISU && (flags and MotionEvent.FLAG_CANCELED) != 0

        /** Magic wand: idle time (ms) after the last stroke before the held batch fades. */
        const val WAND_HOLD_MS = 1000L

        /** Magic wand: fade-out duration (ms) once the batch starts disappearing. */
        const val WAND_FADE_MS = 500.0

        /** Ruler: a stylus-down within this (dp) of a long edge snaps the stroke to that edge. */
        const val RULER_SNAP_DP = 12.0

        /** Ruler: finger hit radius (dp) for the on-ruler control buttons. */
        const val RULER_BTN_HIT = 22.0

        /** Ruler: finger hit radius (dp) for the rotation handles. */
        const val RULER_HANDLE_HIT = 24.0

        /** Max finger drift (viewport px) from touch-down still counted as a tap (e.g. tap-to-dismiss). */
        const val TAP_SLOP = 12.0

        /** How far outside a tape's edge a tap still peels it, in dp. */
        const val TAPE_TAP_REACH = 4.0

        /** Height of an Omit marker's collapsed band, in millimetres. */
        const val OMIT_MARKER_MM = 2.0

        /** How close to an omission marker a tap with the Omit tool restores it, in dp. */
        const val OMIT_TAP_REACH_DP = 10.0

        /** A freehand band takes a point of the hand's path each time it moves this far on screen, in px. */
        const val TAPE_STEP = 3.0

        /** Padding (content px) added around erased items' bounds when repairing
         *  the cache, to cover stroke anti-aliasing at the dirty-rect edge. */
        const val REPAIR_PAD = 2.0

        /** Drawn side length (viewport px) of a resize-handle square. Also sizes the table edit
         *  chrome (per-line handles and add/remove buttons), which derives from it. */
        const val HANDLE_SIZE = 24.0

        /** Touch radius (viewport px) around a handle centre — larger than the drawn
         *  square so a fingertip can grab it without the squares obscuring content. */
        const val HANDLE_HIT = 36.0

        /** Gap (viewport px) from the selection's top edge up to the rotate grip. */
        const val ROTATE_ARM = 44.0
        const val SHAPE_MIN_DRAG = 3.0
        /** Fork tuning: shape stroke widths are drawn at this fraction of the slider value. */
        const val SHAPE_PEN_PARITY = 0.675

        /** How far a drawn connector's route keeps clear of what it goes round, in dp. */
        const val ROUTE_MARGIN_DP = 12.0

        /** Past this many connection points in view, no more are marked. */
        const val MAX_MARKS = 4000

        /** Min capture size (content px, both axes) for the screenshot tool; below it a drag is a tap. */
        const val SHOT_MIN = 6.0

        /** The frozen capture after dragging [grab] to [content]: its edge follows the pen, the opposite stays. */
        internal fun screenshotResizeRect(start: Rect, grab: HandleId, content: Pt): Rect {
            var left = start.left
            var top = start.top
            var right = start.right
            var bottom = start.bottom
            val dir = ResizeMath.handleDirection(grab)
            // Floored at SHOT_MIN, so a capture can't be dragged across itself into nothing.
            if (dir.x < 0) left = min(content.x, right - SHOT_MIN)
            if (dir.x > 0) right = max(content.x, left + SHOT_MIN)
            if (dir.y < 0) top = min(content.y, bottom - SHOT_MIN)
            if (dir.y > 0) bottom = max(content.y, top + SHOT_MIN)
            return Rect(left, top, right - left, bottom - top)
        }

        /** The frozen capture moved whole from [grabAt] to [content], keeping the size it had. */
        internal fun screenshotMoveRect(start: Rect, grabAt: Pt, content: Pt): Rect {
            val d = content - grabAt
            return Rect(start.left + d.x, start.top + d.y, start.w, start.h)
        }

        /** Min drag (viewport px, either axis) for a text-box gesture to size a box rather than tap-create. */
        const val TEXT_DRAG_SLOP = 14.0

        /** The narrowest text a box drawn with the Text box tool holds. */
        const val MIN_BOX_TEXT_WIDTH = 40.0

        /** Gap in content px between an image/shape and its new caption draft. */
        const val CAPTION_GAP = 6.0

        /** Text point-size clamp for the style bar. */
        const val TEXT_MIN_PT = 6.0
        const val TEXT_MAX_PT = 96.0
        const val LONG_PRESS_MS = 450L
        const val LONG_PRESS_SLOP = 6.0

        /** How near a lone selected shape's outline (device px) a drawing tool's press grabs it. */
        const val OUTLINE_GRAB = 14.0

        /** Two taps on the same vertex dot within this long (ms) delete the vertex. */
        const val DOUBLE_TAP_MS = 320L

        /** How far apart, in dp, the two taps of a double tap may land. */
        const val DOUBLE_TAP_SLOP_DP = 24.0

        private val CORNER_HANDLES = setOf(HandleId.TL, HandleId.TR, HandleId.BL, HandleId.BR)

        /** Hold-to-snap: how long the pen must rest (ms) before a freehand stroke snaps to a shape. */
        const val SHAPE_DWELL_MS = 500L

        /** Hold-to-snap: pen drift (viewport px) above which the dwell timer restarts rather than fires. */
        const val SHAPE_DWELL_SLOP = 4.0

        /** Hold-to-snap: minimum samples before recognition is even attempted (mirrors the recognizer). */
        const val SHAPE_MIN_SAMPLES = 8

        /** How thick a shape snapped from [stroke] is: the width it drew, on the width sliders' stops. */
        fun snappedShapeWidth(stroke: Stroke): Double {
            val c = stroke.config
            return ToolConversions.snapWidth(StrokeEngine.meanWidth(stroke.samples, c.baseWidth, c.pressureEnabled, c.pressureMinFactor))
        }

        /** A line/arrow drawn with the shape tool snaps flat when within this angle (deg) of an axis.
         *  Half the recognizer's hold-to-snap angle: a live drag is steadier, so it needs less help. */
        const val SHAPE_AXIS_SNAP_DEG = 4.0

        /** With the Perfect switch on, a line/arrow keeps its angle to whole steps of this (deg). */
        const val SHAPE_PERFECT_STEP_DEG = 15.0

        /** Half-width (rad) of the sticky zone around each 90-degree step for snap-rotation. */
        val ROTATE_SNAP_STICK_RAD = Math.toRadians(6.0)

        // Inertial fling tuning (viewport px/s).
        const val VEL_SMOOTH = 0.4 // EMA weight on the previous velocity estimate
        const val FLING_FRICTION = 2.5 // higher = stops sooner; lower = floatier
        const val FLING_MIN_START = 120.0 // minimum flick velocity to start a glide
        const val FLING_MIN_STOP = 24.0 // velocity at which the glide ends

        // Elastic overscroll tuning (pull past the bottom end to add a page).
        const val OVERSCROLL_RESIST = 0.5 // fraction of past-end finger travel that becomes stretch (tighter < 1)
        const val OVERSCROLL_MAX = 320.0 // hard cap on the visible stretch (viewport px)
        const val OVERSCROLL_TRIGGER = 250.0 // stretch at which releasing appends a page
        const val OVERSCROLL_SPRING = 14.0 // spring-back rate toward rest (1/s; higher = snappier)

        // Paginated page-flip tuning.
        const val ADD_PAGE_PULL_GAIN = 0.85
        const val FLIP_RESIST = 0.48 // keep movement free near the edge without arming the flip too soon
        const val FLIP_MAX_FRACTION = 0.78 // maximum visual pull before the page settles
    }
}
