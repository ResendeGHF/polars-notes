package com.xnotes.ui

import com.xnotes.share.companion.CompanionService
import com.xnotes.ui.theme.audioLook
import com.xnotes.ui.theme.noteLinkLook
import com.xnotes.ui.theme.tableVisualLook
import com.xnotes.core.model.TableItem
import com.xnotes.core.model.forExport
import android.content.Context
import android.util.LruCache
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.xnotes.R
import com.xnotes.canvas.CanvasState
import com.xnotes.canvas.CanvasView
import com.xnotes.canvas.EditingField
import com.xnotes.canvas.FlowTextController
import com.xnotes.canvas.InitialView
import com.xnotes.canvas.InteractionController
import com.xnotes.canvas.StylusButtonLatch
import com.xnotes.canvas.TextBar
import com.xnotes.core.fill.ColorDrop
import com.xnotes.core.fill.DropAction
import com.xnotes.core.fill.FillGrid
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.history.AddItem
import com.xnotes.core.history.AddItems
import com.xnotes.core.history.AddPage
import com.xnotes.core.history.Command
import com.xnotes.core.history.AddMarkups
import com.xnotes.core.history.RemoveMarkup
import com.xnotes.core.history.ReplaceMarkup
import com.xnotes.core.history.CompositeCommand
import com.xnotes.core.history.DeletePage
import com.xnotes.core.history.EraseItems
import com.xnotes.core.history.History
import com.xnotes.core.history.InsertItem
import com.xnotes.core.history.MoveItems
import com.xnotes.core.history.MovePages
import com.xnotes.core.history.ReorderItems
import com.xnotes.core.history.ReplacePageItems
import com.xnotes.core.history.TransferItems
import com.xnotes.core.history.TransformItems
import com.xnotes.core.model.NoteLinkItem
import com.xnotes.core.model.NoteMeta
import com.xnotes.core.history.ReshapePages
import com.xnotes.core.history.RefillShapes
import com.xnotes.core.history.RestyleItems
import com.xnotes.core.history.RestyleText
import com.xnotes.core.model.Bookmark
import com.xnotes.core.model.BoxDefaults
import com.xnotes.core.model.BoxStyle
import com.xnotes.core.model.CanvasItem
import com.xnotes.core.model.FunctionSpec
import com.xnotes.core.model.TextItem
import com.xnotes.core.model.Document
import com.xnotes.core.model.DrawStyle
import com.xnotes.core.model.ImageData
import com.xnotes.math.LatexToExpr
import com.xnotes.core.model.ImageItem
import com.xnotes.core.model.deepCopyAll
import com.xnotes.core.model.layerless
import com.xnotes.core.model.MarkupType
import com.xnotes.core.model.Orientation
import com.xnotes.core.model.Page
import com.xnotes.core.model.PageLayers
import com.xnotes.core.model.PageMargins
import com.xnotes.core.model.PageShape
import com.xnotes.core.model.PageTurn
import com.xnotes.core.model.PageSizeChoice
import com.xnotes.core.model.PagePattern
import com.xnotes.core.model.PageSize
import com.xnotes.core.model.PageStyle
import com.xnotes.core.model.PageTemplates
import com.xnotes.core.model.TemplateMemory
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.TextMarkup
import com.xnotes.core.model.TextStyle
import com.xnotes.core.pal.FontFace
import com.xnotes.core.pal.Renderer
import com.xnotes.core.pal.TextMeasurer
import com.xnotes.core.pdf.MarkupPainter
import com.xnotes.core.search.SearchCorpus
import com.xnotes.core.search.SearchHit
import com.xnotes.core.search.SearchQuery
import com.xnotes.core.search.SearchResults
import com.xnotes.core.search.SearchSession
import com.xnotes.core.search.SearchText
import com.xnotes.core.search.TypedText
import com.xnotes.core.search.TypedTexts
import com.xnotes.core.model.deepCopy
import com.xnotes.core.model.snapshot
import com.xnotes.core.model.insets
import com.xnotes.core.model.sourceHeight
import com.xnotes.core.model.sourceWidth
import com.xnotes.core.model.flowOmissions
import com.xnotes.core.model.paintPaperStrips
import com.xnotes.core.model.paperStrips
import com.xnotes.core.model.resolvedPageColor
import com.xnotes.core.model.resolvedInvertColors
import com.xnotes.core.pal.forInvertedPage
import com.xnotes.core.text.CellIndex
import com.xnotes.core.text.CharStyle
import com.xnotes.core.text.DeadKeyLatch
import com.xnotes.core.text.FlowDefaults
import com.xnotes.core.text.FlowEditor
import com.xnotes.core.text.FlowFrame
import com.xnotes.core.text.FlowLayout
import com.xnotes.core.text.FlowMargins
import com.xnotes.core.text.FlowPainter
import com.xnotes.platform.TemplateLibrary
import com.xnotes.core.text.FlowPos
import com.xnotes.core.text.FlowRange
import com.xnotes.core.text.InputRules
import com.xnotes.core.text.ListKind
import com.xnotes.core.text.PageBox
import com.xnotes.core.text.ParaAlign
import com.xnotes.core.text.Paragraph
import com.xnotes.core.text.PlainMath
import com.xnotes.core.text.SlashCommands
import com.xnotes.core.text.FlowTable
import com.xnotes.core.text.TableDefaults
import com.xnotes.core.text.TableEditor
import com.xnotes.core.text.TableSnapshot
import com.xnotes.core.text.TableStyle
import com.xnotes.core.text.withTableSeparators
import com.xnotes.core.text.wordBoundary
import com.xnotes.core.text.MathCaret
import com.xnotes.core.tools.InkPalette
import com.xnotes.core.tools.ShapeConfig
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.core.tools.ToolbarAnchor
import com.xnotes.core.tools.ToolbarContext
import com.xnotes.core.tools.ToolbarLayout
import com.xnotes.core.util.DocumentKind
import com.xnotes.core.util.FileStamp
import com.xnotes.core.util.NameTemplate
import com.xnotes.format.DocumentCodec
import com.xnotes.format.XnotesPdf
import com.xnotes.format.SvgColors
import com.xnotes.format.XNoteFormatException
import com.xnotes.platform.AndroidImageCodec
import com.xnotes.platform.AndroidSurfaceFactory
import com.xnotes.platform.AndroidTextMeasurer
import com.xnotes.settings.ExplorerSortKey
import com.xnotes.settings.ExplorerView
import com.xnotes.settings.LiveSettings
import com.xnotes.settings.LlmModel
import com.xnotes.settings.SwatchRole
import com.xnotes.settings.Preferences
import com.xnotes.settings.CornerStyle
import com.xnotes.settings.ToolbarLook
import com.xnotes.settings.MaterialColourMode
import com.xnotes.settings.Settings
import com.xnotes.settings.SettingsRepository
import com.xnotes.ui.theme.MaterialColors
import com.xnotes.ui.theme.Palette
import com.xnotes.ui.theme.dynamicMaterialColors
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.xnotes.core.model.sourcePoint
import com.xnotes.core.model.displayRects

/**
 * The app-side glue between the imperative canvas (CanvasView + CanvasState +
 * InteractionController + History) and the Compose chrome. Exposes Compose-
 * observable state and the actions the toolbar/menus invoke.
 */
/** Target of the long-press paste context menu (viewport position + paste point). */
/**
 * Where a long press landed. [locked] is the pinned item under it, if there was one, and it turns
 * the menu into a single offer to release that item.
 */
data class ContextMenuTarget(
    val viewportX: Double,
    val viewportY: Double,
    val content: com.xnotes.core.geometry.Pt,
    val locked: com.xnotes.core.model.CanvasItem? = null,
)

/**
 * One entry (folder or .pnote file) in the in-app explorer. [documentUri] is a SAF document URI.
 * [modified] is SAF's last-modified time; [created] is the app-tracked creation time used for grid
 * ordering (SAF exposes no creation time — see [CreationTimeStore]). [parentDocId] is the listing
 * folder (where colour writes go), and [color] is the item's explorer colour code, if any.
 */
data class BrowseEntry(
    val name: String,
    val documentUri: String,
    val isDir: Boolean,
    val size: Long = 0,
    val modified: Long = 0,
    val created: Long = 0,
    val parentDocId: String = "",
    val color: Rgba? = null,
    /** The user's abstract for this file, from the folder sidecar's metadata.json. */
    val abstractText: String = "",
    /** The user's keywords for this file, from the folder sidecar's metadata.json. */
    val keywords: List<String> = emptyList(),
    /** A note only on Google Drive, shown dimmed until it is downloaded; [documentUri] is then [CLOUD_URI] and its sync path. */
    val cloud: Boolean = false,
) {
    /** For a [cloud] note: its path under the synced folder. */
    val cloudPath: String get() = documentUri.removePrefix(CLOUD_URI)

    companion object {
        const val CLOUD_URI = "xnotes-cloud:"
    }
}

/**
 * How a picked file should be imported: as a PDF-backed note, an image note, a text note (extracted
 * from txt/csv/rtf/html/docx/xlsx/epub), a Samsung Notes note (from .sdocx), or an existing
 * `.pnote`/`.pcanva` opened as-is (legacy `.xnote`/`.xcanvas` too).
 */
enum class ImportKind {
    PDF, IMAGE, TEXT, SDOCX, OPEN;

    companion object {
        /** The document extensions the "Import file" action understands (for the picker + UI hint). */
        val IMPORT_EXTENSIONS = listOf("pdf", "png", "jpg", "jpeg", "webp", "gif", "bmp", "svg",
            "txt", "md", "markdown", "csv", "rtf", "html", "htm", "epub", "docx", "xlsx", "sdocx")

        private val IMAGE_EXT = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "svg", "heic", "heif")
        private val TEXT_EXT = setOf("txt", "md", "markdown", "csv", "rtf", "html", "htm", "epub", "docx", "xlsx")

        /**
         * Upper bound for one link-graph refresh pass over the listed files
         * (manifest reads only). On timeout the indexed part so far is kept
         * with [com.xnotes.core.links.LinkGraph.partial] set, instead of
         * spinning forever on a huge or slow tree.
         */
        const val SCAN_TIMEOUT_MS = 30_000L

        /** Classify a picked file by extension (then mime) into the importer that should handle it. */
        fun classify(name: String, mime: String?): ImportKind {
            val ext = name.substringAfterLast('.', "").lowercase()
            return when {
                ext == "pnote" || ext == "pcanva" || ext == "xnote" || ext == "xcanvas" -> OPEN
                ext == "sdocx" -> SDOCX
                ext == "pdf" || mime == "application/pdf" -> PDF
                ext in IMAGE_EXT || mime?.startsWith("image/") == true -> IMAGE
                ext in TEXT_EXT || mime?.startsWith("text/") == true -> TEXT
                else -> TEXT // best effort for unknown types
            }
        }

        /**
         * Whether an *unprompted* file (an "Open with"/"Share" intent) is worth
         * importing: a known extension, or a MIME type with a matching
         * importer. Anything else (a zip shared as octet-stream, say) is
         * declined instead of becoming a garbage text note.
         */
        fun isKnownImport(name: String, mime: String?): Boolean {
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext in IMPORT_EXTENSIONS) return true
            if (ext == "pnote" || ext == "pcanva" || ext == "xnote" || ext == "xcanvas") return true
            val m = mime.orEmpty()
            return m == "application/pdf" || m.startsWith("image/") ||
                m.startsWith("text/") || m == "text/markdown" || m == "text/x-markdown"
        }
    }
}

/** Every note and canvas under a folder, and the names of the folders they sit in, by document id. */
class TreeFiles(val files: List<BrowseEntry>, val folderNames: Map<String, String>)

/** The document an export of [picked] writes as a plain PDF; null when it takes a zip, for several items or any folder. */
fun lonePdf(picked: List<BrowseEntry>): BrowseEntry? = picked.singleOrNull()?.takeIf { !it.isDir }

/**
 * A deleted note, canvas or folder waiting in Trash. [entry] is the item where it now lies; [path] names the
 * folders it was deleted from, below the top folder, so it can go back even on another device.
 */
class TrashItem(val wrapperDocId: String, val entry: BrowseEntry, val path: List<String>, val deleted: Long)

/** A document from Recent as the explorer shows it: the file now, when it was opened and the folder it sits in. */
class RecentEntry(val entry: BrowseEntry, val opened: Long, val where: String?)

/** A picked file awaiting a name before it's saved into the explorer's current folder. */
data class PendingImport(
    val kind: ImportKind,
    val defaultName: String,
    val uri: String,
    /** Original file name (with extension) and MIME, kept so the text importer can pick a parser. */
    val sourceName: String = "",
    val mime: String = "",
    /** The folder to save into instead of the explorer's current one, and the name prompt's title (Convert to note). */
    val parentDocId: String? = null,
    val title: String? = null,
    /** Set when the pick is a markdown file imported through the upstream markdown note builder. */
    val markdown: Boolean = false,
)

/** A scan/photo/PDF picked for "trace into strokes", awaiting its preview + conversion. */
data class PendingTrace(
    val uri: String,
    /** Original file name (with extension), for the default note name. */
    val sourceName: String,
    val mime: String,
    /** The folder to save the traced note into. */
    val parentDocId: String? = null,
    /** A staged file to read instead of [uri] (the camera flow's warped scan). Deleted once staged. */
    val file: java.io.File? = null,
)

/** A photo just taken for "trace from camera", awaiting corner adjustment. */
data class PendingCameraScan(val file: java.io.File, val name: String)

/** How far a multi-file PDF import has got; drives the count in the import dialog. */
data class ImportProgress(val done: Int, val total: Int)

/** Which version of a PDF changed in another app a note is made from: the note xnotes left in it, or its pages now. */
enum class PdfVersion { OURS, THEIRS }

/** Per-folder colour sidecar: a hidden ".xnote" dir holding "colors.json" (item name -> hex). */
private const val SIDECAR_DIR = ".xnote"
private const val SIDECAR_FILE = "colors.json"

/** Result of creating an encrypted folder. */
enum class VaultCreateResult { CREATED, FAILED, NESTED }

/** Folder document id → whether it is an encrypted-folder root. Shared by every pane. */
private val vaultRootCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
/** In the root folder's sidecar only: the names given to colour codes, so they sync with the notes. */
private const val COLOR_NAMES_FILE = "color-names.json"

/** The most a settings backup's entry may hold: fonts are the largest thing in one. */
private const val SETTINGS_ENTRY_MAX = 32L * 1024 * 1024
private const val TASKS_ENTRY_MAX = 64L * 1024 * 1024
private const val FONTS_TOTAL_MAX = 64L * 1024 * 1024

/** The top folder's sidecar file naming the notes pinned to the top of it. */
private const val PINS_FILE = "pins.json"

/** Per-folder sidecar file: item name -> {abstract, keywords}, so the metadata travels with the notes. */
private const val NOTE_META_FILE = "metadata.json"

/** Inside the top folder's sidecar: deleted items, each in a folder of its own with a [TRASH_INFO] beside it. */
private const val TRASH_DIR = "trash"
private const val TRASH_INFO = "trash.json"

/** Inside the top folder's sidecar: the template library, made on the first import. */
private const val TEMPLATES_DIR = "templates"

/** Notes saved as reusable templates, kept in the top folder's sidecar so they sync without listing as notes. */
private const val NOTE_TEMPLATES_DIR = "note-templates"

/** How long after a tap its settings change is written, clear of the 150 ms animations it starts. */
private const val SETTINGS_SAVE_DELAY_MS = 400L

/** The width of the cover a note's upload carries, for Drive to show where it cannot draw the note itself. */
private const val SYNC_COVER_PX = 320

/** How many opened documents Recent remembers. */
private const val RECENT_MAX = 40

/** Recents resolved concurrently per chunk: bounds parallel SAF queries like the meta badges. */
private const val RECENT_BATCH = 16

/** Tiles warmed from disk per folder visit: bounds parallel disk reads like the meta badges. */
private const val PREFETCH_TILES = 48

/** How long the view must sit still before a PDF text selection's menu shows again. */
private const val PDF_TEXT_MENU_SETTLE_MS = 250L

/** Text handed to another app's text action at most, well inside what an intent can carry. */
private const val PROCESS_TEXT_MAX = 100_000

/** Ctrl shortcuts a focused text field keeps for itself (select, clipboard, undo, word moves). */
private val FIELD_CTRL_KEYS = setOf(
    android.view.KeyEvent.KEYCODE_A, android.view.KeyEvent.KEYCODE_C, android.view.KeyEvent.KEYCODE_V,
    android.view.KeyEvent.KEYCODE_X, android.view.KeyEvent.KEYCODE_Z, android.view.KeyEvent.KEYCODE_Y,
    android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
    android.view.KeyEvent.KEYCODE_DEL, android.view.KeyEvent.KEYCODE_FORWARD_DEL,
)

/** How far off an address written in a PDF's text a tap may land and still open it. */
private const val AUTO_LINK_SLOP_DP = 4.0

/** How many in-note link jumps [Editor.pdfLinkBackStack] keeps; a pathological link loop must not grow it without bound. */
private const val MAX_LINK_BACK_STACK = 50

/** How near ink a finger tap during playback may land to play from it. */
private const val INK_TAP_DP = 8.0

/** Room kept round ink the view follows to. */
private const val FOLLOW_MARGIN_DP = 64.0

/** Past this many on one page, ink the playhead crossed rebuilds off-thread rather than repainting inline. */
private const val MANY_CROSSED = 64

/** A markdown file bigger than this is not notes; the import refuses it rather than lay out a book. */
private const val MAX_MARKDOWN_BYTES = 8 * 1024 * 1024

/** Page-adding passes for an imported markdown note; one is exact unless the pages differ in size. */
private const val MARKDOWN_PAGE_PASSES = 4

/** How far a markup's note window stands off the markup. */
private const val NOTE_PEEK_GAP_DP = 10.0

/** How far in from the view's edges a markup's note window opens, at least. */
private const val NOTE_PEEK_MARGIN_DP = 8.0

/** The one thread every pane's search scans on, at background priority. */
private val searchWorker: java.util.concurrent.Executor by lazy {
    java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            r.run()
        }, "xnotes-search").apply { isDaemon = true }
    }
}

/** Roots with a silent PDF auto-import in flight, so two tabs never import the same tree twice. */
private val pdfAutoImportRoots: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

/** Roots with a silent `.sdocx` auto-import in flight, so two tabs never import the same tree twice. */
private val sdocxAutoImportRoots: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()


/** What the panes know of the files they write, kept for the process since a tab's document moves between them. */
private object FileKnowledge {
    val stamps = java.util.concurrent.ConcurrentHashMap<String, FileStamp>()
    val entries = java.util.concurrent.ConcurrentHashMap<String, com.xnotes.format.ZipTail.Directory>()
    val ends = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
    val tails = java.util.concurrent.ConcurrentHashMap<String, XnotesPdf.Tail>()
    val forks = com.xnotes.core.util.ForkLedger()
}

/** Recent, shared by both panes of a split so a note opened in either shows up; null until first read from settings. */
private val sharedRecents = androidx.compose.runtime.mutableStateOf<List<com.xnotes.settings.RecentDoc>?>(null)

/** Saved zooms, shared live by every pane, note and canvas. */
private val sharedFavoriteZooms = androidx.compose.runtime.mutableStateOf<List<Float>?>(null)

/** The pencilcase as last set here, read only so both panes recompose on a change; the list lives in settings. */
private val sharedPencilcase = androidx.compose.runtime.mutableStateOf<List<com.xnotes.core.tools.PencilcaseItem>?>(null)

/** Longer side a baked crop is capped to, so a large photo's crop stays fast and never OOMs. */
private const val CROP_MAX_PX = 2048

/**
 * Which pane of a split view an editor drives. [PRIMARY] is the app's one editor in the ordinary
 * single-note case and the first pane of a split; [SECONDARY] is the second pane, built only when a
 * split opens. The two differ in the app-level chrome they own, not in what they can edit: the
 * secondary never purges the shared temp dirs (the primary may have a note live in them), keeps its
 * session in its own slot, and leaves the tool/toolbar preference snapshot to the primary.
 */
enum class Pane { PRIMARY, SECONDARY }

@Stable
class Editor(
    context: Context,
    val pane: Pane = Pane.PRIMARY,
) : ToolPopupHost, PenMenuHost, SelectionMenuHost, LongPressMenuHost, TextEditHost, ToastHost, SwatchStore, ColorDropHost, AudioHost, CropHost, ZoomPillHost {

    private val appContext = context.applicationContext

    /** The context the views are built from, kept so a second pane can be built the same way. The
     *  application context will not do: it is not attached to a display, so the cutout probe throws
     *  on it and any View made from it misses the activity's theme. */
    private val viewContext = context
    private val settingsRepo = SettingsRepository(context)

    /** Read and written through the process-wide [LiveSettings] so both split panes share one copy. */
    private var settings: Settings
        get() = LiveSettings.get(settingsRepo)
        set(value) { LiveSettings.set(value) }
    private var pdfSource: com.xnotes.platform.PdfSource? = null

    /** Bumped when the armed tool's style or colour changes, so the pencilcase redraws. Declared before init calls [selectTool]. */
    private var toolConfigTick by mutableStateOf(0)

    /** Whether the open note has a PDF, which the text markup tool needs. Set by the init block, so declared before it. */
    var hasPdf by mutableStateOf(false)
        private set

    /** The markup tool was asked for while the note had no PDF; it comes back with the next note that has one. */
    private var markupResting = false

    private val deviceHasDisplayCutout = com.xnotes.deviceHasDisplayCutout(context)

    /** The flow defaults a new note starts with when none are saved: text sized for this screen. */
    val factoryFlow = FlowDefaults(sizePt = FlowDefaults.sizeForScreen(com.xnotes.deviceShortSideDp(context)))

    /** Whether the OS is in dark mode right now; resolves the "system" appearance. */
    private var systemInDarkMode = (context.resources.configuration.uiMode and
        android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES

    /** Whether the window runs in fullscreen. Persisted via [Preferences.startFullscreen]; when unset
     *  it defaults to on unless the display has a camera cutout. The activity observes this and drives
     *  the window. */
    var fullscreen by mutableStateOf(settings.prefs.startFullscreen ?: !deviceHasDisplayCutout)
        private set

    /** Prepares one of the shared temp dirs. The launch purge drops temps orphaned by a crash, which
     *  is safe for the primary editor because no real note is open yet at construction: an activity
     *  rebuilt in a living process waits out the editor it replaces first ([RetiredEditors]). A
     *  secondary pane is built mid-session, with the primary's note already live in these dirs, so
     *  it only takes the handle. */
    private fun tempDir(name: String): java.io.File =
        java.io.File(appContext.filesDir, name).apply {
            mkdirs()
            if (pane == Pane.PRIMARY) listFiles()?.forEach { it.delete() }
        }

    /** Private dir holding each note's source PDF as a file, so a large PDF is never held whole in
     *  RAM (the renderer memory-maps it). Under filesDir, not the reclaimable cacheDir: the OS could
     *  evict a cacheDir copy mid-session, and the next autosave would then fail to re-embed the PDF.
     *  Both panes share it; the files inside carry unique temp names. */
    private val pdfDir = tempDir("pdfsrc")

    /** Encoded inserted images, streamed to disk so a note full of large images never loads all their
     *  bytes into the heap; the renderer decodes from these files on demand. Under filesDir (not the
     *  reclaimable cacheDir). */
    private val noteImageDir = tempDir("noteimg")

    /**
     * The dir used for newly inserted images, audio and page templates. A note inside an encrypted
     * folder keeps them in that folder's private work dir, which locking overwrites; an ordinary
     * note (or the backstage) uses the shared temp dir.
     */
    private val imageDir: java.io.File
        get() = openVaultId?.let { vaultWorkFor(it) } ?: noteImageDir

    /** Scratch dir for [writeNoteSafely]: a note is encoded here in full before any SAF file is
     *  touched, so a failed encode can never truncate a good note. Lives under filesDir (not the
     *  reclaimable cacheDir). */
    private val saveTmpDir = tempDir("savetmp")

    /** Working files for an unlocked folder. Wiped on lock. Excluded from backup. */
    private val vaultWorkRoot = java.io.File(appContext.filesDir, "vaultwork").apply {
        if (pane == Pane.PRIMARY) com.xnotes.crypto.VaultCrypto.secureDeleteTree(this)
        mkdirs()
    }

    /** OpenPGP keys for import and export. Secret keys are passphrase-wrapped on disk. */
    val pgp = com.xnotes.crypto.PgpKeyStore(java.io.File(appContext.filesDir, "pgp"))

    /** The encrypted folder holding the open document, or null. Drives session/asset handling. */
    private var openVaultId: String? = null

    /** Set when a locked folder blocks an open, so the explorer can ask for the password. */
    var vaultPrompt by mutableStateOf<String?>(null)

    /** The note or canvas an unlock will reopen, and the folder that held it. */
    private class PendingVaultOpen(
        val uri: String,
        val name: String?,
        val canvas: Boolean,
        val vaultId: String,
    )

    private var pendingVaultOpen: PendingVaultOpen? = null

    fun clearVaultPrompt() {
        vaultPrompt = null
        pendingVaultOpen = null
    }

    /** Unlock succeeded for [vaultId]: reopen the note that was blocked by it, if any. */
    suspend fun reopenPendingVault(vaultId: String) {
        val pending = pendingVaultOpen
        pendingVaultOpen = null
        vaultPrompt = null
        if (pending == null || pending.vaultId != vaultId) return
        if (pending.canvas) openCanvasAsync(pending.uri, pending.name)
        else openAsync(pending.uri, pending.name)
    }

    /** Where a batch export renders each document before it joins the zip; one file at a time. */
    private val batchDir = tempDir("batchpdf")

    init {
        // The purge above took the files of what an earlier editor in this process copied.
        if (pane == Pane.PRIMARY) {
            PageClipboard.put(null)
            com.xnotes.canvas.ItemClipboard.clip = null
        }
        runCatching {
            com.xnotes.tasks.TaskStore.init(appContext)
            if (pane == Pane.PRIMARY) {
                com.xnotes.tasks.TaskStore.mirror = taskMirror
                com.xnotes.tasks.TaskScheduler.refresh(appContext)
            }
        }
    }

    /** A commit put a whole new file where this editor may be tracking one: what it knew of the old file is let go. */
    private val pdfReplaced = com.xnotes.platform.PdfExports.Listener { uri, name, before, after ->
        pdfTails.remove(uri)
        if (knownStamps.containsKey(uri)) rememberStamp(uri) // the next save starts from the new file, not a fork
        if (pane == Pane.PRIMARY) invalidateThumb(uri) // the pages changed; the tile is drawn again
    }

    init {
        com.xnotes.platform.PdfExports.init(appContext)
        com.xnotes.platform.PdfExports.listen(pdfReplaced)
        // The exports the queue runs are drawn by the primary editor, in its theme and with its fonts.
        if (pane == Pane.PRIMARY) {
            com.xnotes.platform.PdfExports.exporter = com.xnotes.platform.PdfExports.Exporter { note, pdfName, to, temp, onProgress, isCancelled ->
                // Pages first, then the write: half the ring each, since only one of the two is slow for any one note.
                exportNoteFile(note, pdfName, to, { done, total ->
                    onProgress(if (total < 0) 0.5f + done / 2000f else if (total > 0) done / (2f * total) else 0f)
                }, isCancelled, temp)
            }
        }
    }

    /** The sticker library: encoded image files kept under filesDir across sessions (never purged).
     *  Only [java.io.File] handles are held in memory; thumbnails and inserts decode from disk. */
    // The directory keeps its old "stamps" name so libraries saved before the rename still load.
    private val stickerDir = java.io.File(appContext.filesDir, "stamps").apply { mkdirs() }

    /** Sticker files, oldest first (names embed the add time so a plain name sort is stable). */
    var stickers: List<java.io.File> by mutableStateOf(listStickers())
        private set

    private fun listStickers(): List<java.io.File> = stickerDir.listFiles()?.sortedBy { it.name }.orEmpty()

    /** Re-read the library into both panes: they browse one shared directory, so a sticker added
     *  or removed on one toolbar has to show up on the other. */
    private fun refreshStickers() {
        stickers = listStickers()
        sibling?.let { it.stickers = it.listStickers() }
    }

    /** The temp PDF file backing the currently open document, tracked so it's deleted when the note
     *  is swapped out (transient docs used for export/thumbnails manage their own files locally). */
    private var openPdfTemp: java.io.File? = null

    val state = CanvasState(
        blankDocument().also { stampNewNoteDefaults(it) },
        AndroidSurfaceFactory(),
        buildPalette(settings.prefs),
    )
    val history = History()
    val view = CanvasView(context).also { it.state = state }

    /** The front buffer wet ink goes into, above [view] and transparent whenever no pen is down. */
    val pad = com.xnotes.gl.GlWetPad(context, onTop = true)

    /**
     * The two surfaces, in order. The pad is a sibling above the canvas rather than part of it: the
     * canvas paints into the window and the front buffer has to be a surface of its own.
     */
    val surfaces = android.widget.FrameLayout(context).apply {
        addView(view, android.widget.FrameLayout.LayoutParams(-1, -1))
        addView(pad, android.widget.FrameLayout.LayoutParams(-1, -1))
    }
    private val textMeasurer = AndroidTextMeasurer()
    private val imageCodec = AndroidImageCodec()
    private val codec = DocumentCodec(imageCodec, textMeasurer) { doc, pdfPage ->
        pdfSource?.takeIf { doc.pdfFile != null && it.file == doc.pdfFile }?.pageGeometry(pdfPage)
    }
    private val canvasCodec = com.xnotes.format.CanvasCodec(imageCodec, textMeasurer)

    /** The note-link index behind the Graph screen: which files link to which, kept on every save. */
    private val noteLinkIndex = com.xnotes.platform.NoteLinkIndex(appContext)

    /** Local LLM index: RAG chunks/embeddings, lazy note catalogue and cached page-image text. */
    private val llmRagIndex = com.xnotes.platform.LlmRagIndex(appContext)
    private var llmIndexBackfillAttempted = false

    /** One flow layout + snapshot: repainted from cache threads, so only the published frame is read. */
    private class PublishedFlow(val frame: FlowFrame, val indexOf: Map<Page, Int>)
    private val flowLayout = FlowLayout(textMeasurer, com.xnotes.platform.MathRendering)

    private val treeSitter = com.xnotes.platform.TreeSitterHighlighter(appContext)
    private val highlighter: com.xnotes.core.text.CodeHighlighter? =
        treeSitter.takeIf { com.xnotes.platform.TreeSitterNative.loaded }

    /** A user-imported Helix code theme (parsed once); null = the built-in dark/light pair. */
    private var customCodeTheme: com.xnotes.core.text.HighlightTheme? =
        settings.prefs.codeThemePath?.let { path ->
            runCatching { com.xnotes.format.HelixTheme.parse(java.io.File(path).readText()) }.getOrNull()
        }

    private fun activeCodeTheme(): com.xnotes.core.text.HighlightTheme = customCodeTheme
        ?: if (resolvedAppearance(settings.prefs) != "light") {
            com.xnotes.core.text.HighlightTheme.DARK
        } else {
            com.xnotes.core.text.HighlightTheme.LIGHT
        }

    /** Derived spans per code paragraph, keyed by its revision (main thread only). */
    private val highlightCache = HashMap<Paragraph, Pair<Int, List<com.xnotes.core.text.HighlightSpan>>>()
    private var highlightJob: kotlinx.coroutines.Job? = null

    @Volatile private var publishedFlow: PublishedFlow? = null

    // Declared this early because the constructor already republishes the flow, which reads them.

    /** The table in structure-edit mode (handles and row/column chrome over it), or null. */
    var editingTable by mutableStateOf<FlowTable?>(null)
        private set

    /** Bumped whenever the table chrome must re-place itself (layout or view moved). */
    var tableChromeTick by mutableStateOf(0)
        private set

    /** The table whose action bar is up (a long press landed in it), or null. */
    var tableMenu by mutableStateOf<FlowTable?>(null)
        private set
    private var publishedFlowStamp = -1L
    private var publishedPageList: List<Page> = emptyList()
    /** Each pane keeps its working session in its own slot, so two open notes never overwrite
     *  each other's saved document. */
    private val sessionDir = java.io.File(
        appContext.filesDir,
        if (pane == Pane.PRIMARY) "session" else "session-b",
    )
    private val session = com.xnotes.platform.SessionStore(sessionDir, codec, pdfDir, imageDir)
    private val canvasSession = com.xnotes.platform.CanvasSessionStore(sessionDir, canvasCodec, imageDir)
    private val viewStates = com.xnotes.platform.ViewStateStore(com.xnotes.platform.JsonStore.viewStates(appContext))
    /**
     * Parsed documents for recently switched-away tabs. This stores only model objects, never
     * render surfaces, page bitmaps or GL contexts. Limit both count and document complexity;
     * PDF-backed notes are excluded because their extracted PDF is released on document swap.
     */
    private val inactiveDocuments = object : LinkedHashMap<String, Document>(3, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Document>?) = size > 2
    }
    private val inactiveCanvases = object : LinkedHashMap<String, com.xnotes.core.infinite.InfiniteDocument>(3, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, com.xnotes.core.infinite.InfiniteDocument>?) = size > 2
    }
    /**
     * The last viewport of every document that has a tab. The old tab model kept one Editor (and
     * therefore one CanvasState/CanvasView) per tab; a single Editor now swaps documents, so the
     * view must live beside the tab rather than in the rendered document. This is intentionally
     * in-memory: folder notes also mirror it to [viewStates], while documents opened from outside
     * the granted folder still come back to the same place for the life of the process.
     */
    private val tabViews = HashMap<String, com.xnotes.platform.ViewStateStore.View>()
    /** Canvas views use a centre + zoom waypoint, which survives a pane-size change. */
    private val tabCanvasViews = HashMap<String, com.xnotes.core.infinite.Waypoint>()

    /**
     * Per-tab chrome: zoom lock + side panel (open + tab). A single editor swaps
     * documents when tabs change, so these must live beside the tab — otherwise
     * toggling them in one note leaks into every other. In-memory only.
     */
    private val tabZoomLocked = HashMap<String, Boolean>()
    private val tabSidebarVisible = HashMap<String, Boolean>()
    private val tabSidePanelTab = HashMap<String, SidePanelTab>()
    private val tabChatOpen = HashMap<String, Boolean>()

    /**
     * AI chat conversations for the tabs in this pane, keyed by their document, and the coroutine
     * scope each book owns. A tab switch only hides the panel; its request keeps running and its
     * chat book is laid aside with the tab. Closing the tab, closing the note, or retiring the
     * editor cancels its chat jobs.
     */
    private val chatBooks = HashMap<String, LlmChatBook>()
    /**
     * Audio-transcript session state: the pane, the recording it belongs to, its local transcript
     * and an in-session cache so reopening the same recording does not re-run inference. Kept in
     * memory only; the audio itself is always preserved in the note and can be re-transcribed.
     */
    private val transcriptScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
    private var transcriptJob: kotlinx.coroutines.Job? = null
    private val transcriptCache = HashMap<String, String>()
    var transcriptOpen by mutableStateOf(false)
        private set
    var transcriptItem by mutableStateOf<com.xnotes.core.model.AudioItem?>(null)
        private set
    var transcriptText by mutableStateOf("")
        private set
    var transcriptStatus by mutableStateOf(TranscriptStatus.NEEDS_MODEL)
        private set
    var transcriptError by mutableStateOf<String?>(null)
        private set
    private var activeChatDocument: Any? = null
    private var activeChatKey: String? = null
    private var activeChatBook: LlmChatBook? = null
    /** Source-PDF temp files kept alive while a chat turn captured from their tab still renders pages. */
    private val heldChatPdfs = HashMap<java.io.File, Int>()
    private val pendingChatPdfDeletes = HashSet<java.io.File>()

    private fun chatKey(uri: String?, canvas: Boolean = canvasOpen): String =
        uri?.let { documentKey(it) } ?: if (canvas) "\u0000untitled#canvas" else "\u0000untitled#note"

    /**
     * The chat book for the tab this pane is showing. A first save or rename of the same in-memory
     * document carries its conversations to the new key; switching tabs looks the book up instead
     * of carrying the previous tab's chats over.
     */
    internal fun chatBook(): LlmChatBook {
        val canvas = canvasOpen
        val ref: Any? = if (canvas) infiniteOrNull?.document else state.document
        val key = chatKey(openDocumentUri, canvas)
        val held = activeChatBook
        if (held != null && activeChatDocument === ref && ref != null) {
            if (activeChatKey != key) {
                val old = activeChatKey
                if (old != null) {
                    if (chatBooks[old] === held) chatBooks.remove(old)
                    tabChatOpen.remove(old)?.let { tabChatOpen[key] = it }
                }
                if (chatBooks[key] != null && chatBooks[key] !== held) chatBooks.remove(key)?.close()
                chatBooks[key] = held
                activeChatKey = key
            }
            return held
        }
        val book = chatBooks.getOrPut(key) { LlmChatBook() }
        activeChatDocument = ref
        activeChatKey = key
        activeChatBook = book
        return book
    }

    /** Cancel a tab's active chat work and forget its conversations. */
    private fun forgetChatKey(key: String) {
        val book = chatBooks.remove(key)
        tabChatOpen.remove(key)
        if (activeChatKey == key || activeChatBook === book) {
            activeChatKey = null
            activeChatBook = null
            activeChatDocument = null
        }
        book?.close()
    }

    /** Forget the unsaved scratch document's chat when it is replaced rather than saved. */
    private fun forgetUntitledChat() {
        if (openDocumentUri == null) forgetChatKey(chatKey(null, canvasOpen))
    }

    private fun holdChatPdf(file: java.io.File?): java.io.File? {
        if (file == null) return null
        heldChatPdfs[file] = (heldChatPdfs[file] ?: 0) + 1
        pendingChatPdfDeletes.remove(file)
        return file
    }

    /** Release a chat source's PDF hold, deleting the temp file if leaving its tab wanted it gone. */
    internal fun releaseLlmChatSource(source: LlmChatSource) {
        val file = source.pdfFile ?: return
        val left = (heldChatPdfs[file] ?: 1) - 1
        if (left > 0) {
            heldChatPdfs[file] = left
            return
        }
        heldChatPdfs.remove(file)
        if (file in pendingChatPdfDeletes) {
            pendingChatPdfDeletes.remove(file)
            if (file != openPdfTemp && file != state.document.pdfFile) {
                val pending = noteWriteJob
                autosaveScope.launch { pending?.join(); discardWorkFile(file) }
            }
        }
    }

    /** Stop active chat requests for the current tab, keeping their conversations for when it returns. */
    private fun cancelCurrentChat() {
        closeTranscript()
        val key = chatKey(openDocumentUri, canvasOpen)
        (activeChatBook?.takeIf { activeChatKey == key } ?: chatBooks[key])?.cancelActive()
        activeChatBook = null
        activeChatKey = null
        activeChatDocument = null
    }

    /** Remember this tab's chrome under its document, so leaving never leaks it into the next tab. */
    private fun saveTabUiState() {
        val uri = openDocumentUri ?: return
        val key = documentKey(uri)
        tabZoomLocked[key] = zoomLocked
        tabSidebarVisible[key] = sidebarVisible
        tabSidePanelTab[key] = sidePanelTab
        tabChatOpen[chatKey(uri, canvasOpen)] = chatOpen
    }

    /** Restore the chrome saved for [uri], or the defaults for a tab with nothing saved yet. */
    private fun restoreTabUiState(uri: String?) {
        closeTranscript()
        if (uri == null) {
            zoomLocked = false
            state.zoomLocked = false
            sidebarVisible = false
            chatOpen = false
            sidePanelTab = SidePanelTab.PAGES
            return
        }
        val key = documentKey(uri)
        val locked = tabZoomLocked[key] ?: false
        zoomLocked = locked
        state.zoomLocked = locked
        sidebarVisible = tabSidebarVisible[key] ?: false
        chatOpen = tabChatOpen[chatKey(uri, canvasOpen)] ?: false
        sidePanelTab = tabSidePanelTab[key] ?: SidePanelTab.PAGES
    }

    /** Carry per-tab chrome across a rename or move that changed the document id. */
    private fun rekeyTabUi(from: String, to: String) {
        fun <T> rekey(map: HashMap<String, T>) {
            val moves = map.keys.mapNotNull { k -> com.xnotes.core.util.DocKeys.moved(k, from, to)?.let { k to it } }
            for ((old, new) in moves) map.remove(old)?.let { map[new] = it }
        }
        rekey(tabZoomLocked)
        rekey(tabSidebarVisible)
        rekey(tabSidePanelTab)
        rekey(tabChatOpen)
        rekey(chatBooks)
        chatBooks.entries.firstOrNull { it.value === activeChatBook }?.let { activeChatKey = it.key }
    }

    fun forgetInactiveDocument(uri: String) {
        inactiveDocuments.remove(uri)
        inactiveCanvases.remove(uri)
        val key = documentKey(uri)
        tabViews.remove(key)
        tabCanvasViews.remove(key)
        tabZoomLocked.remove(key)
        tabSidebarVisible.remove(key)
        tabSidePanelTab.remove(key)
        if (openDocumentUri?.let { documentKey(it) } == key) chatOpen = false
        forgetChatKey(key)
    }
    fun clearInactiveDocuments() {
        inactiveDocuments.clear()
        inactiveCanvases.clear()
        tabViews.clear()
        tabCanvasViews.clear()
        tabZoomLocked.clear()
        tabSidebarVisible.clear()
        tabSidePanelTab.clear()
    }

    private fun rememberCanvasView() {
        if (!canvasOpen) return
        val uri = infinite.document.path ?: return
        tabCanvasViews[documentKey(uri)] = infinite.viewport.toWaypoint()
    }

    private fun rememberInactiveCanvas() {
        if (!canvasOpen) return
        val doc = infinite.document
        val uri = doc.path ?: return
        rememberCanvasView()
        if (canvasAutosaveUri == uri && doc.items.size <= 1_500) inactiveCanvases[uri] = doc
    }

    /** Finish the canvas's edits before switching the pane to a paged note. */
    private fun leaveCanvasForPagedNote(): Boolean {
        if (!canvasOpen) return false
        saveTabUiState() // the canvas tab's chrome, before the pane stops showing it
        infinite.commitText()
        flushCanvasAutosave()
        rememberInactiveCanvas()
        // The view goes away with this swap. Android may cancel its in-flight touch as the
        // AndroidView detaches; reset first so that cancellation cannot rewind the viewport to
        // the start of the gesture and overwrite the view just remembered.
        infinite.interaction.resetGestureState()
        canvasAutosaveUri = null
        canvasOpen = false
        return true
    }

    private fun rememberInactiveDocument() {
        val doc = state.document
        val uri = doc.path ?: return
        if (autosaveUri != uri || doc.pdfFile != null || doc.pages.size > 12) return
        if (doc.pages.sumOf { it.items.size } > 1_500) return
        inactiveDocuments[uri] = doc
    }
    private var lastSessionContentVersion = -1
    private var sessionLoaded = false

    // The disk cache is shared by both panes and remembers which theme produced its pixels.
    private val thumbCache = com.xnotes.platform.NoteThumbnailCache(java.io.File(appContext.filesDir, "note_thumbs"))
    @Volatile private var thumbnailGeneration = -1L
    private var thumbnailTheme: String? = null
    var thumbnailVersion by mutableStateOf(0)
        private set
    /** In-memory note-tile thumbnails keyed by SAF URI, bounded by bytes (Compose owns the pixels —
     *  no manual recycle). */
    private val noteThumbs = object : LruCache<String, ImageBitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    /** App-tracked creation times for explorer ordering (SAF exposes only last-modified). */
    private val createdStore = com.xnotes.platform.CreationTimeStore(com.xnotes.platform.JsonStore.createdTimes(appContext))
    private val docMeta = com.xnotes.platform.DocMetaStore(com.xnotes.platform.JsonStore.docMeta(appContext))
    /** Which documents carry which colour (learned while browsing + on every colour edit), for the instant colour filter. */
    private val colorIndex = ColorIndex(com.xnotes.platform.JsonStore.colorIndex(appContext))
    /** Disk-backed inverted index of note names and keywords; lets search answer without walking folders. */
    private val keywordIndex = com.xnotes.platform.NoteKeywordIndex(appContext)
    /** Folder item counts, persisted so rows show them on the first paint after a restart. */
    private val folderCountStore = com.xnotes.platform.FolderCountStore(com.xnotes.platform.JsonStore.folderCounts(appContext))
    /** Last-seen folder listings, persisted so folders paint instantly on a cold start. */
    private val folderListings = FolderListings(com.xnotes.platform.JsonStore.folderListings(appContext))
    /** Explorer thumbnails: parsed and painted concurrently (every task owns its surfaces and
     *  layout pass), at background priority. Bounded so a folder of many notes fills in fast
     *  without starving the UI, render or SAF-provider threads. */
    private val thumbThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
    private val thumbPool = java.util.concurrent.Executors.newFixedThreadPool(thumbThreads) { r ->
        Thread(r, "note-thumbs").apply { priority = Thread.MIN_PRIORITY; isDaemon = true }
    }.asCoroutineDispatcher()
    /** How long a tile waits for a scroll-past to cancel it before any pool work is queued. */
    private val tileSettleMs = 80L
    /**
     * Bumped when the shown folder changes so tiles queued for the old folder abort before any
     * heavy work; already-published tiles stay cached (keyed by URI) for instant back-navigation.
     * Independent of [thumbnailGeneration], which tracks the disk cache's theme.
     */
    @Volatile private var tileEpoch = 0L

    /** Drop tile work queued for the folder just left. Main thread. */
    fun cancelStaleTiles() {
        tileEpoch++
    }

    /** True when a tile task started under [epoch]/[generation] may still publish. */
    private fun tileAlive(epoch: Long, generation: Long) =
        epoch == tileEpoch && isCurrentThumbnail(generation)
    /**
     * Side-panel page thumbnails, rendered once and reused so scrolling the panel doesn't re-render.
     * Keyed by [Page] **identity** (not index) so a drag-reorder keeps each page's bitmap instead of
     * re-rendering every row; the whole cache is dropped when [contentVersion] moves (a real edit).
     */
    private val pageThumbs = object : LruCache<Page, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: Page, value: ImageBitmap) = value.width * value.height * 4
    }
    private var pageThumbsVersion = -1
    /** In-memory caches so reopening the backstage paints instantly (seed first, refresh after). */
    private val browseCache = java.util.concurrent.ConcurrentHashMap<String, List<BrowseEntry>>()
    private val rootNameCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** When non-null, the current note lives in the granted folder and autosaves to this URI. */
    var autosaveUri: String? = null
        private set
    /** Parent of everything this editor runs in the background; [RetiredEditors] completes it once the editor is retired. */
    private val background = kotlinx.coroutines.SupervisorJob()
    private val autosaveScope = kotlinx.coroutines.CoroutineScope(background + kotlinx.coroutines.Dispatchers.Main)
    private val purgeScope = kotlinx.coroutines.CoroutineScope(background + kotlinx.coroutines.Dispatchers.IO)

    private data class TableCellInkKey(val table: TableItem)
    private val tableInkJobs = HashMap<TableCellInkKey, kotlinx.coroutines.Job>()
    private val tableInkGen = HashMap<TableCellInkKey, Long>()
    private var tableInkSeq = 0L

    /** The note autosave's debounce timer. Cancelled freely: nothing has been written yet. */
    private var noteDebounceJob: kotlinx.coroutines.Job? = null

    /**
     * The note write itself, from snapshot to bookkeeping. Never cancelled. The write blocks with
     * no suspension point, so cancelling it does not stop the bytes; it only skips everything after
     * them, leaving the note dirty, the thumbnail stale and a fork unadopted (so the next save forks
     * again). Callers [kotlinx.coroutines.Job.join] it instead, which also keeps at most one write
     * in flight and one waiting behind it.
     */
    private var noteWriteJob: kotlinx.coroutines.Job? = null

    /** Whether a note write is going out. */
    internal val writingNote: Boolean get() = noteWriteJob?.isActive == true

    /** Serializes every write to a note file so an autosave and a flush/Save-As can't truncate and
     *  copy the same destination at once (which would corrupt it). */
    private val saveLock = Any()

    /** Buffer for the temp-to-storage copy every save ends with. `copyTo`'s 8 KB default turns a
     *  large note into thousands of round trips through the provider; a megabyte at a time doesn't. */
    private val copyBuffer = 1024 * 1024

    private val PDF_MIME = "application/pdf"

    /** Below this much ahead of the manifest, a note is rebuilt whole rather than spliced: writing
     *  in place is only worth its (brief) window of an invalid file when the assets are the save. */
    private val MIN_SPLICE_BYTES = 1024L * 1024L

    var tool by mutableStateOf(Tool.DEFAULT)
        private set

    /** The last selection kind armed, shown on the merged selection toolbar button. */
    var lastSelection by mutableStateOf(Tool.DEFAULT_SELECTION)
        private set

    /** Reader mode: the note can be read, searched and followed through links, but not changed. */
    var readerMode by mutableStateOf(false)
        private set
    private var toolBeforeReader: Tool? = null
    var palette by mutableStateOf(state.palette)
        private set
    /** How round the chrome is, [Preferences.cornerStyle]. */
    var cornerStyle by mutableStateOf(CornerStyle.SOFT)
        private set
    /** How the toolbar is drawn, [Preferences.toolbarLook]. */
    var toolbarLook by mutableStateOf(ToolbarLook())
        private set
    /** Whether and how tinted the chrome is glass, [Preferences.liquidGlass] and [Preferences.glassIntensity]. */
    var glassLook by mutableStateOf(com.xnotes.ui.glass.GlassLook())
        private set
    override var zoomPercent by mutableStateOf(100)
        private set
    /** Bumped each time a pinch snaps to fit-to-width; drives the lock hint. */
    var zoomLockHint by mutableStateOf(0)
        private set
    /** Bumped when a pinch breaks past the fit-to-width magnet; dismisses the lock hint. */
    var zoomLockHintDismiss by mutableStateOf(0)
        private set
    /** Last zoom % pushed to Compose; updated only on change so a pinch does not recompose
     *  the toolbar on every pointer event for the same integer percent. */
    private var lastZoomPercentSent = -1

    override var zoomPillShown by mutableStateOf(0)
        private set
    var pageIndex by mutableStateOf(0)
        private set
    var pageCount by mutableStateOf(state.document.pages.size)
        private set
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    /** Set when a canvas edit changed a persisted style, so the next pause writes it out. */
    private var settingsDirty = false

    var activeColorIndex by mutableStateOf(0)
        private set
    /** The swatches of the appearance in use; the other appearance's wait in [otherSwatches]. */
    var toolbarColors by mutableStateOf(InkPalette.dark)
        private set
    private var otherSwatches = InkPalette.light
    private var swatchesDark = true
    var toolbarColorCount by mutableStateOf(7)
        private set
    /** The stroke-thickness presets the thickness tool shows, in dp. */
    var toolbarWidths by mutableStateOf(Settings.DEFAULT_TOOLBAR_WIDTHS)
        private set
    /** Which of [toolbarWidths] is armed. */
    var activeWidthIndex by mutableStateOf(1)
        private set
    /** When true, the thickness-bearing tools in [followThicknessTools] follow [globalThickness];
     *  else each keeps its own base width. */
    var followThickness by mutableStateOf(false)
        private set
    /** Which thickness-bearing tools follow the armed preset while [followThickness] is on. */
    var followThicknessTools by mutableStateOf(Tool.THICKNESS_TOOLS.toSet())
        private set

    /** The armed thickness preset in dp. */
    val globalThickness: Double
        get() = toolbarWidths.getOrElse(activeWidthIndex.coerceIn(0, toolbarWidths.lastIndex)) { 4.0 }
    var toolbarLayout by mutableStateOf(ToolbarLayout.DEFAULT)
    /** Which actions the selection bar shows and in what order; its 3-dot menu holds the rest. */
    var selectionBarLayout by mutableStateOf(settings.prefs.selectionBarLayout)
    /** Whether typed markdown markers convert; the text tool's config popup toggles it. */
    var markdownInput by mutableStateOf(settings.prefs.markdownInput)
        private set
    /** Whether typed "$...$" turns into an equation; the text tool's config popup toggles it. */
    var mathInput by mutableStateOf(settings.prefs.mathInput)
        private set
    /** Whether "/" opens the command menu; the text tool's config popup toggles it. */
    var slashCommands by mutableStateOf(settings.prefs.slashCommands)
        private set
    /** Whether callout titles follow the app language; the text tool's config popup toggles it. */
    var translateCallouts by mutableStateOf(settings.prefs.translateCallouts)
        private set
    /** The infinite canvas's own bar. Its own layout: the two surfaces hold different items. */
    var canvasToolbarLayout by mutableStateOf(ToolbarLayout.CANVAS_DEFAULT)
        private set
    /** Device-wide toolbar profiles; observed by every pane's Compose renderer. */
    var toolbarWorkspaces by mutableStateOf(settings.effectiveToolbarWorkspaces())
        private set
    var renderScale by mutableStateOf(1.0)
        private set
    var sidebarVisible by mutableStateOf(false)
    /** Whether the side-by-side LLM chat panel is open in this pane. */
    var chatOpen by mutableStateOf(false)
    /** Whether the workspace tab strip is shown; hiding it frees a row for focused work. */
    var tabsVisible by mutableStateOf(true)
    /** Granted explorer root (a SAF tree URI), or null until the user picks a folder. Shared by
     *  every tab through [LiveSettings], so picking a folder moves the whole app to it. */
    val browseRoot: String? get() = LiveSettings.browseRoot(settingsRepo)
    /** Folders pinned to the home sidebar on this device, in pin order. */
    var pinnedFolders by mutableStateOf(settings.pinnedFolders)
        private set
    /** Names given to colour codes (only named colours reach the sidebar), read from the root's sidecar. */
    var colorNames by mutableStateOf<Map<Rgba, String>>(emptyMap())
        private set
    /** The view every folder shares, and the fallback for folders without one of their own. */
    var explorerView by mutableStateOf(settings.explorerView)
        private set
    /** Views set in a single folder, by folder key; consulted only while views are per folder. */
    var folderViews by mutableStateOf(settings.folderViews)
        private set
    /** A picked PDF awaiting a name before it's imported into the explorer; drives the inline name field. */
    var pendingImport by mutableStateOf<PendingImport?>(null)
        private set
    /** A scan/photo/PDF picked for "trace into strokes"; drives the trace preview dialog. */
    var pendingTrace by mutableStateOf<PendingTrace?>(null)
        private set
    /** A photo just taken for "trace from camera"; drives the scan capture dialog. */
    var pendingCameraScan by mutableStateOf<PendingCameraScan?>(null)
        private set
    /** A multi-page scan session started from inside a note; drives the scan dialog. */
    var scanSession by mutableStateOf<ScanSession?>(null)
        private set
    /** True while a committed import is being written off-thread; drives the "Importing…" dialog. */
    var importing by mutableStateOf(false)
        private set
    /** PDFs picked together, awaiting a batch import into the current folder; each keeps its own name. */
    var pendingImports by mutableStateOf<List<PendingImport>>(emptyList())
        private set
    /** Files finished so far in a batch import; null for a single-file import. */
    var importProgress by mutableStateOf<ImportProgress?>(null)
        private set
    /** Flipped by the import dialog's Cancel so the in-flight stream-copy aborts at its next buffer. */
    private val importCancelled = java.util.concurrent.atomic.AtomicBoolean(false)
    /** How far an export of explorer picks has got; drives its dialog, null while none runs. */
    var batchExport by mutableStateOf<com.xnotes.platform.PdfBatch.Progress?>(null)
        private set
    /** The running batch export's own cancel flag, so a later batch never un-cancels an earlier one. */
    private var batchCancel: java.util.concurrent.atomic.AtomicBoolean? = null
    /** Holds a batch export back until the one before it has cleaned up, so two never render at once. */
    private val batchLock = kotlinx.coroutines.sync.Mutex()
    /** True while a tapped note is being read off-thread; drives the "Opening note…" dialog. */
    var opening by mutableStateOf(false)
        private set
    /** True while a dirty note is being flushed to its folder file off-thread on close; drives the
     *  "Saving your notes…" dialog so quitting a large note never freezes the UI (ANR). */
    var savingNote by mutableStateOf(false)
        private set
    /**
     * The last document open requested by this pane. A newer request (usually a tab tap) makes
     * every older read stale, so a slow PDF copy can never swap its document in over the tab the
     * user has since selected. The request id is also the open dialog's cancel token.
     */
    private val openGeneration = java.util.concurrent.atomic.AtomicInteger(0)
    /** Flipped by the open dialog's Cancel so a slow open is discarded instead of swapped in. */
    private val openCancelled = java.util.concurrent.atomic.AtomicBoolean(false)
    /** The URI the current open request is trying to show, or null when none is in flight. */
    var pendingOpenUri: String? = null
        private set
    override var zoomLocked by mutableStateOf(false)
    var viewportLock by mutableStateOf(true)
    private var applyingRemoteViewport = false
    private var lastViewportSent: String? = null
        private set

    /** Whether the active theme is dark, selecting which theme's View defaults apply. */
    var viewDefaultsDark by mutableStateOf(resolvedAppearance(settings.prefs) != "light")
        private set

    /** Global View-menu defaults every note without overrides follows (persisted in settings.json). */
    var viewDefaults by mutableStateOf(settings.viewDefaultsFor(resolvedAppearance(settings.prefs) != "light"))
        private set

    /** The open note's View-menu overrides in both themes (stored app-side like zoom/scroll). */
    private var noteViewOverrides = com.xnotes.canvas.NoteViewOverrides()

    /** The open note's View-menu overrides for the current theme, the set the View menu edits. */
    var viewOverrides by mutableStateOf(com.xnotes.canvas.ViewOverrides())
        private set

    /** The open note's effective View settings: [viewOverrides] resolved over [viewDefaults].
     *  This is what the canvas, caches and thumbnails all consume. */
    var viewSettings by mutableStateOf(settings.viewDefaultsFor(resolvedAppearance(settings.prefs) != "light"))
        private set
    var rulerVisible by mutableStateOf(false)
        private set
    var wandEnabled by mutableStateOf(false)
        private set
    var hasSelection by mutableStateOf(false)
        private set
    var shapeConfig by mutableStateOf(ShapeConfig())
        private set
    var message by mutableStateOf<String?>(null)
    /** A button the next [message] carries, such as Undo, with what it does. */
    var messageAction by mutableStateOf<Pair<String, () -> Unit>?>(null)

    /**
     * Host hook for note-link taps: open [uri] in another tab at [page] (0-based).
     * Set by the activity, which owns tabs; null (e.g. previews) shows a message instead.
     */
    var onOpenNoteLink: ((uri: String, page: Int) -> Unit)? = null

    /** Show [text], with [action] as a button on it. */
    fun say(text: String, action: Pair<String, () -> Unit>? = null) {
        messageAction = action
        message = text
    }

    /** Windows over the main screen that show [message] themselves, such as New note, which would hide it. */
    var messageHosts by mutableStateOf(0)

    /** Show [message] on [host], then clear it; its action, when it has one, runs if tapped. */
    suspend fun showMessage(host: androidx.compose.material3.SnackbarHostState) {
        val text = message ?: return
        val action = messageAction
        messageAction = null
        val result = host.showSnackbar(
            text, actionLabel = action?.first,
            duration = if (action != null) androidx.compose.material3.SnackbarDuration.Long else androidx.compose.material3.SnackbarDuration.Short,
        )
        if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) action?.second?.invoke()
        message = null
    }

    /** How many items wait in Trash in the current folder tree. */
    var trashCount by mutableStateOf(0)
        private set

    /** Bumped when files change behind the explorer's back (an undone trash, say), so it lists again. */
    var treeVersion by mutableStateOf(0)
        private set

    /** Has the explorer list again after files changed on disk behind it (a sync, say). */
    fun relistTree() {
        treeVersion++
    }

    override var toastText by mutableStateOf<String?>(null)
        private set
    override var toastToken by mutableStateOf(0)
        private set

    /** Flash a brief themed pill at the bottom of the canvas (delete/copy/cut/paste feedback). */
    fun showToast(text: String) {
        toastText = text
        toastToken++
    }

    /** Bumped on every preferences change so open panes refresh (e.g. after an .scm import). */
    var prefsVersion by mutableStateOf(0)
        private set

    /** Bumped whenever the selected built-in app icon changes. */
    var appIconsVersion by mutableStateOf(0)
        private set
    var editingField by mutableStateOf<EditingField?>(null)
        private set

    /** The floating text style bar's target (active box rect + style), or null when no box is active. */
    override var textBar by mutableStateOf<TextBar?>(null)
        private set
    override val editAccent: Rgba get() = state.selectionAccent()

    /** Viewport rect to anchor the on-selection menu, or null when hidden. */
    var selectionMenu by mutableStateOf<com.xnotes.core.geometry.Rect?>(null)
        private set

    override val selectionMenuRect: com.xnotes.core.geometry.Rect? get() = selectionMenu


    override val selectionFunction: FunctionSpec? get() = controller.singleSelectedFunction()?.function
    override fun setSelectionFunction(spec: FunctionSpec): Boolean = controller.setSelectedFunction(spec)

    // Gates the Crop action; vector (SVG) sources have no bitmap to bake, so crop is not offered.
    override val selectionIsImage: Boolean get() {
        val img = controller.singleSelectedImage() ?: return false
        return !com.xnotes.platform.ImageDecoder.isVector(img.image.file.path)
    }
    override fun cropSelection() = controller.beginCrop()

    override val selectionIsText: Boolean get() = controller.singleSelectedText() != null
    override fun editSelectionText() = controller.editSelectedText()

    private fun selectedPaintItem(): com.xnotes.core.model.PaintItem? =
        if (canvasOpen) {
            infiniteOrNull?.selection?.items?.singleOrNull() as? com.xnotes.core.model.PaintItem
        } else {
            controller.selectedItems().singleOrNull() as? com.xnotes.core.model.PaintItem
        }

    override val selectionIsPaint: Boolean get() = selectedPaintItem() != null
    override fun editSelectedPainting() {
        selectedPaintItem()?.let { onPaintEdit?.invoke(it) }
    }

    override fun selectedTextBox(): TextItem? =
        if (hasSelection) controller.selectedItems().singleOrNull() as? TextItem else null

    override fun setSelectedBoxStyle(style: BoxStyle, preview: Boolean) = controller.restyleSelectedBox(style, preview)

    override val selectionMath: String? get() = controller.singleSelectedText()?.takeIf { it.math }?.text
    override fun setSelectionMath(latex: String): Boolean = controller.setSelectedMath(latex)

    override val selectionCanLink: Boolean get() = controller.singleSelectedItem() != null
    override val selectionLink: String? get() = controller.singleSelectedItem()?.link
    override val selectionCanPickPoint: Boolean get() = canPickLinkPoint()
    override fun setSelectionLink(url: String?) = controller.setSelectedLink(url?.trim()?.ifEmpty { null })

    override val selectionCanCaption: Boolean get() = controller.canCaptionSelection()
    override val selectionHasCaption: Boolean get() = controller.selectionHasCaption()
    override fun captionSelection() = controller.captionSelection()

    override val selectionHasInk: Boolean get() = controller.inkSelection() != null

    /** Recognize the selected handwriting off-thread, then swap it for a text box (undoable). */
    override fun convertSelectionToText() {
        val sel = controller.inkSelection() ?: return
        val lang = settings.prefs.ocrLanguage
        android.widget.Toast.makeText(appContext, "Recognizing handwriting...", android.widget.Toast.LENGTH_SHORT).show()
        autosaveScope.launch {
            val text = try {
                withContext(Dispatchers.IO) { com.xnotes.platform.HandwritingOcr.recognize(sel.strokes, lang) }
            } catch (e: Exception) {
                android.widget.Toast.makeText(appContext, "Handwriting recognition failed: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
                return@launch
            }
            if (text.isBlank()) {
                android.widget.Toast.makeText(appContext, "No text recognized", android.widget.Toast.LENGTH_SHORT).show()
                return@launch
            }
            controller.replaceInkWithText(sel, text)
        }
    }

    override val canConvertToMath: Boolean get() = true

    override fun convertSelectionToMath() {
        val sel = controller.inkSelection() ?: return
        val mathPrefs = settings.prefs
        val lang = mathPrefs.ocrLanguage
        android.widget.Toast.makeText(appContext, "Recognizing math...", android.widget.Toast.LENGTH_SHORT).show()
        autosaveScope.launch {
            // The selected formula model (or custom LLM API) reads whole complex expressions;
            // without an installed/configured model the built-in structural pass still runs.
            val latex = try {
                if (com.xnotes.platform.MathOcr.isInstalled(appContext, mathPrefs.mathOcrModel, mathPrefs)) {
                    withContext(Dispatchers.IO) {
                        com.xnotes.platform.MathOcr.recognize(appContext, sel.strokes, sel.bounds, mathPrefs.mathOcrModel, mathPrefs)
                    }
                } else {
                    withContext(Dispatchers.IO) { com.xnotes.platform.InkMathOcr.recognize(sel.strokes, lang) }
                }
            } catch (e: Exception) {
                android.widget.Toast.makeText(appContext, "Math recognition failed: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
                return@launch
            }
            if (latex.isBlank()) {
                android.widget.Toast.makeText(appContext, "No math recognized", android.widget.Toast.LENGTH_SHORT).show()
                return@launch
            }
            controller.replaceInkWithMath(sel, latex)
        }
    }

    override val canSendSelectionToMath: Boolean get() =
        selectionMath != null ||
            controller.singleSelectedText() != null ||
            controller.inkSelection() != null ||
            (flowText.active && !flowText.selection.normalized().collapsed)

    override val singleSelectedTable get() = controller.singleSelectedTable()

    override val canConvertTableHandwriting: Boolean get() = controller.tableWithCellStrokes() != null

    /**
     * Recognize the selected handwriting inside the selected table's cells and store each
     * cell's reading as its value, erasing the consumed ink. One undoable edit.
     */
    override fun convertTableHandwriting() {
        val found = controller.tableWithCellStrokes() ?: return
        val (pi, table, strokes) = found
        val page = state.document.pages.getOrNull(pi) ?: return
        val live = strokes.filter { page.items.contains(it) }
        if (live.isEmpty()) return
        android.widget.Toast.makeText(appContext, "Reading table cells...", android.widget.Toast.LENGTH_SHORT).show()
        autosaveScope.launch {
            val groups = assignCells(table, live)
            if (groups.isEmpty()) {
                say("No handwriting inside the table cells")
                return@launch
            }
            val read = readTableHandwriting(groups) ?: return@launch
            if (read.values.isEmpty()) {
                say("Could not read any table cell")
                return@launch
            }
            val consumed = groups.filterKeys { it in read.values }.values.flatten()
            controller.adoptTableCellValues(page, table, read.values, consumed)
            sayFilledCells(read.values.size, read.failures)
        }
    }

    private class TableHandwritingRead(val values: LinkedHashMap<Pair<Int, Int>, String>, val failures: Int)

    /**
     * Read every cell's strokes as plain text with ML Kit Digital Ink. The formula model
     * is intentionally not used for table cells: it is slow and typesets simple numbers
     * as LaTeX (even turning a drawn 1 into a Greek command). Numeric candidates are
     * preferred, and mirrored fractions are flattened to `a/b`.
     */
    private suspend fun readTableHandwriting(
        groups: Map<Pair<Int, Int>, List<com.xnotes.core.model.Stroke>>,
    ): TableHandwritingRead? {
        val lang = settings.prefs.ocrLanguage
        val values = LinkedHashMap<Pair<Int, Int>, String>()
        var failures = 0
        for ((cell, ss) in groups) {
            val raw = try {
                withContext(Dispatchers.IO) {
                    com.xnotes.platform.InkMathOcr.recognizePlainText(ss, lang)
                }
            } catch (_: Exception) { "" }
            val v = normalizeCellText(raw)
            if (v.isBlank()) failures++ else values[cell] = v
        }
        return TableHandwritingRead(values, failures)
    }

    private fun sayFilledCells(count: Int, failures: Int) {
        val tail = if (failures > 0) " ($failures unreadable)" else ""
        say("Filled $count table cell${if (count == 1) "" else "s"}$tail")
    }

    /** Cell handwriting normalized to plain text; never Markdown or LaTeX syntax. */
    private fun normalizeCellText(raw: String): String =
        com.xnotes.core.text.TableCellInk.plainText(raw)

    override val singleSelectedSticky: com.xnotes.core.model.StickyNoteItem?
        get() = if (canvasOpen) {
            infiniteOrNull?.selection?.items?.singleOrNull() as? com.xnotes.core.model.StickyNoteItem
        } else {
            controller.selectedItems().singleOrNull() as? com.xnotes.core.model.StickyNoteItem
        }

    override fun editSelectedSticky() {
        val item = singleSelectedSticky ?: return
        if (canvasOpen) {
            infiniteOrNull?.onStickyEditText?.invoke(item)
        } else {
            requestStickyEdit(item)
        }
    }

    override fun toggleSelectedStickyCollapsed() {
        val item = singleSelectedSticky ?: return
        if (canvasOpen) infiniteOrNull?.toggleStickyCollapsed(item) else controller.toggleStickyCollapsed(item)
    }

    override val singleSelectedMathInstance: com.xnotes.core.model.MathStudioInstanceItem?
        get() = if (canvasOpen) {
            infiniteOrNull?.selection?.items?.singleOrNull() as? com.xnotes.core.model.MathStudioInstanceItem
        } else {
            controller.selectedItems().singleOrNull() as? com.xnotes.core.model.MathStudioInstanceItem
        }

    override fun editSelectedMathInstance() {
        val item = singleSelectedMathInstance ?: return
        requestMathInstanceEdit(item)
    }

    override fun openSelectedMathInstance() {
        val item = singleSelectedMathInstance ?: return
        openMathInstance(item)
    }

    override fun setSelectedTableCells(cells: List<List<String>>) = controller.setSelectedTableCells(cells)

    override fun sendSelectedTableToData() {
        val t = controller.singleSelectedTable()
        if (t == null || !t.hasCells()) {
            say("Fill the table cells with numbers first")
            return
        }
        onMathStudioRequest?.invoke(MathStudioRequest("DATA", "", tableCsv = tableGridToCsv(t.cellGrid())))
    }

    override fun sendSelectedTableToMatrix() {
        val selectedTable = controller.singleSelectedTable()
        var found = controller.tableWithCellStrokes()
        if (found == null && selectedTable != null && !selectedTable.hasCells()) {
            // Selecting only the table after writing inside it is enough: gather the page's ink
            // whose centre lies in the table, so OCR can fill the cells before importing.
            val pages = state.document.pages
            for ((pi, page) in pages.withIndex()) {
                if (!page.items.contains(selectedTable)) continue
                val inside = page.items.filterIsInstance<com.xnotes.core.model.Stroke>().filter { s ->
                    val c = s.bounds().center
                    c.x.isFinite() && c.y.isFinite() && selectedTable.rect.contains(c)
                }
                if (inside.isNotEmpty()) found = Triple(pi, selectedTable, inside)
                break
            }
        }
        if (found != null) {
            val (pi, table, strokes) = found
            val page = state.document.pages.getOrNull(pi) ?: return
            val live = strokes.filter { page.items.contains(it) }
            if (live.isEmpty()) return
            android.widget.Toast.makeText(appContext, "Reading table cells...", android.widget.Toast.LENGTH_SHORT).show()
            autosaveScope.launch {
                val groups = assignCells(table, live)
                if (groups.isEmpty()) {
                    say("No handwriting inside the table cells")
                    return@launch
                }
                val read = readTableHandwriting(groups) ?: return@launch
                if (read.values.isEmpty()) {
                    say("Could not read any table cell")
                    return@launch
                }
                val consumed = groups.filterKeys { it in read.values }.values.flatten()
                controller.adoptTableCellValues(page, table, read.values, consumed)
                sayFilledCells(read.values.size, read.failures)
                onMathStudioRequest?.invoke(
                    MathStudioRequest("MATRIX", "", tableCsv = tableGridToCsv(table.cellGrid())),
                )
            }
            return
        }
        val t = controller.singleSelectedTable()
        if (t == null || !t.hasCells()) {
            say("Fill the table cells with numbers first")
            return
        }
        onMathStudioRequest?.invoke(MathStudioRequest("MATRIX", "", tableCsv = tableGridToCsv(t.cellGrid())))
    }

    override fun sendSelectionToMathStudio(destination: MathStudioDestination) {
        // Math boxes first (already LaTeX), then text boxes and flow markdown, OCR for ink last.
        selectionMath?.let { sendMathTextToStudio(it, destination); return }
        controller.singleSelectedText()?.text?.let { sendMathTextToStudio(it, destination); return }
        flowMathSelectionText()?.let { sendMathTextToStudio(it, destination); return }
        val sel = controller.inkSelection()
        if (sel == null) {
            say("Nothing to send: select a formula, text or handwriting first")
            return
        }
        val mathPrefs = settings.prefs
        val lang = mathPrefs.ocrLanguage
        android.widget.Toast.makeText(appContext, "Recognizing math...", android.widget.Toast.LENGTH_SHORT).show()
        autosaveScope.launch {
            val latex = try {
                if (com.xnotes.platform.MathOcr.isInstalled(appContext, mathPrefs.mathOcrModel, mathPrefs)) {
                    withContext(Dispatchers.IO) {
                        com.xnotes.platform.MathOcr.recognize(appContext, sel.strokes, sel.bounds, mathPrefs.mathOcrModel, mathPrefs)
                    }
                } else {
                    withContext(Dispatchers.IO) { com.xnotes.platform.InkMathOcr.recognize(sel.strokes, lang) }
                }
            } catch (e: Exception) {
                android.widget.Toast.makeText(appContext, "Math recognition failed: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
                return@launch
            }
            if (latex.isBlank()) {
                android.widget.Toast.makeText(appContext, "No math recognized", android.widget.Toast.LENGTH_SHORT).show()
                return@launch
            }
            sendMathTextToStudio(latex, destination)
        }
    }

    /** The selected flow paragraph range as plain text, or null when there is no flow selection. */
    private fun flowMathSelectionText(): String? {
        if (!flowText.active) return null
        val sel = flowText.selection.normalized()
        if (sel.collapsed) return null
        val paras = liveFlow.paragraphs
        if (paras.isEmpty()) return null
        return if (sel.start.para == sel.end.para) {
            val plain = paras.getOrNull(sel.start.para)?.plainText() ?: return null
            plain.substring(sel.start.offset.coerceIn(0, plain.length), sel.end.offset.coerceIn(0, plain.length)).takeIf { it.isNotBlank() }
        } else {
            (sel.start.para..sel.end.para).mapNotNull { p ->
                val plain = paras.getOrNull(p)?.plainText() ?: return@mapNotNull null
                val from = if (p == sel.start.para) sel.start.offset.coerceIn(0, plain.length) else 0
                val to = if (p == sel.end.para) sel.end.offset.coerceIn(0, plain.length) else plain.length
                if (to > from) plain.substring(from, to) else null
            }.joinToString("\n").takeIf { it.isNotBlank() }
        }
    }

    private fun sendMathTextToStudio(raw: String, destination: MathStudioDestination) {
        val expr = LatexToExpr.convertOrPass(raw)
        if (expr.isBlank()) {
            say("Could not read an expression from the selection")
            return
        }
        if (destination == MathStudioDestination.PYTHON) {
            // A canvas/VLM calculation routed to Python wakes the shared runtime on demand.
            com.xnotes.python.ComputeManager.ensureEngineStartedForCalculation()
        }
        onMathStudioRequest?.invoke(MathStudioRequest(destination.tab, expr))
    }

    /** True when the flow text holds a non-collapsed selection to send to Math Studio. */
    fun canSendFlowSelectionToMath(): Boolean =
        flowText.active && !flowText.selection.normalized().collapsed

    /** Sends the flow selection's text to Math Studio at [destination]. */
    fun sendFlowSelectionToMathStudio(destination: MathStudioDestination) {
        val text = flowMathSelectionText()
        if (text.isNullOrBlank()) {
            say("Select an expression first")
            return
        }
        sendMathTextToStudio(text, destination)
    }

    /** Opens Math Studio with a canvas selection's expression; set by the host activity. */
    var onMathStudioRequest: ((MathStudioRequest) -> Unit)? = null
    /** Closes Math Studio when the tutorial leaves its stops; set by the host activity. */
    var onCloseMathStudioRequest: (() -> Unit)? = null

    /** Opens Math Studio on [tab] for the tutorial. */
    internal fun requestTutorialMathStudio(tab: String) {
        onMathStudioRequest?.invoke(MathStudioRequest(tab, ""))
    }

    /** Closes Math Studio when the walkthrough leaves its Math steps. */
    internal fun closeTutorialMathStudio() {
        onCloseMathStudioRequest?.invoke()
    }

    private var cropBaking = false

    /** Apply the in-progress crop: bake the trimmed bitmap off-thread and swap it in (undoable).
     *  The region decode + PNG re-encode used to run on the main thread and jank/ANR on big photos. */
    fun applyActiveCrop() {
        if (cropBaking) return
        val (img, cropRect) = controller.cropTarget() ?: return
        cropBaking = true
        autosaveScope.launch {
            val baked = try {
                withContext(Dispatchers.IO) { bakeCrop(img, cropRect) }
            } finally {
                cropBaking = false
            }
            controller.finishCrop(baked?.first, baked?.second)
        }
    }

    fun cancelCrop() = controller.cancelCrop()

    /** Decode [img]'s source, crop it to [cropRect] (page-local, within the image), and save a new
     *  PNG. Returns the new image data + its rect (the crop region), or null on failure. */
    private fun bakeCrop(img: com.xnotes.core.model.ImageItem, cropRect: com.xnotes.core.geometry.Rect): Pair<ImageData, Rect>? {
        if (img.rect.w <= 0.0 || img.rect.h <= 0.0) return null
        val path = img.image.file.path
        val size = imageCodec.probeFile(path) ?: return null
        val sw = size.width
        val sh = size.height
        if (sw <= 0 || sh <= 0) return null
        // The crop region in source pixels.
        val fx = ((cropRect.left - img.rect.left) / img.rect.w).coerceIn(0.0, 1.0)
        val fy = ((cropRect.top - img.rect.top) / img.rect.h).coerceIn(0.0, 1.0)
        val x = (fx * sw).toInt().coerceIn(0, sw - 1)
        val y = (fy * sh).toInt().coerceIn(0, sh - 1)
        val w = (cropRect.w / img.rect.w * sw).toInt().coerceIn(1, sw - x)
        val h = (cropRect.h / img.rect.h * sh).toInt().coerceIn(1, sh - y)
        // Decode only the crop region, downsampled, so a big photo never allocates its full pixels
        // (the old whole-image decode both lagged and OOM-crashed on large photos). Any failure or
        // OOM is swallowed and leaves the image uncropped rather than crashing the app.
        val cropped = decodeCropRegion(path, x, y, w, h) ?: return null
        return try {
            val file = java.io.File.createTempFile("crop", ".png", imageDir)
            java.io.FileOutputStream(file).use { cropped.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            val out = imageCodec.probeFile(file.path) ?: return null
            // Keep a rotated crop where it visually sits: the piece now turns about its own centre,
            // not the original's, so shift the new box by the difference the turn introduces.
            ImageData(file, out.width, out.height) to placedCropRect(img, cropRect)
        } catch (t: Throwable) {
            message = "Couldn't crop this image (it may be too large)."
            null
        } finally {
            cropped.recycle()
        }
    }

    /** Decode the [x,y,w,h] pixel region of the image at [path], downsampled so its longer side stays
     *  within [CROP_MAX_PX]. Region-decodes when the format allows it (no full-image alloc); falls
     *  back to a downsampled whole-image decode otherwise. Null on any failure or out-of-memory. */
    @Suppress("DEPRECATION")
    private fun decodeCropRegion(path: String, x: Int, y: Int, w: Int, h: Int): android.graphics.Bitmap? {
        var ss = 1
        while (w / ss > CROP_MAX_PX || h / ss > CROP_MAX_PX) ss *= 2
        val opts = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = ss
            inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
        }
        runCatching {
            val dec = android.graphics.BitmapRegionDecoder.newInstance(path, false) ?: return@runCatching null
            try {
                dec.decodeRegion(android.graphics.Rect(x, y, x + w, y + h), opts)
            } finally {
                dec.recycle()
            }
        }.getOrNull()?.let { return it }
        // Fallback: some formats can't be region-decoded, so decode the whole image downsampled and
        // cut the region out of that. Still bounded by inSampleSize, so no full-resolution alloc.
        return runCatching {
            val whole = android.graphics.BitmapFactory.decodeFile(path, opts) ?: return null
            val rx = (x / ss).coerceIn(0, whole.width - 1)
            val ry = (y / ss).coerceIn(0, whole.height - 1)
            val rw = (w / ss).coerceIn(1, whole.width - rx)
            val rh = (h / ss).coerceIn(1, whole.height - ry)
            val cut = android.graphics.Bitmap.createBitmap(whole, rx, ry, rw, rh)
            // createBitmap may hand back the source when the region is the whole image.
            if (cut !== whole) whole.recycle()
            cut
        }.getOrNull()
    }

    /** Reposition the crop rect so a rotated image's cropped piece stays visually in place. */
    private fun placedCropRect(
        img: com.xnotes.core.model.ImageItem,
        cropRect: com.xnotes.core.geometry.Rect,
    ): Rect {
        if (img.angle == 0.0) return cropRect
        val oldC = img.rect.center
        val newC = cropRect.center
        val dx = newC.x - oldC.x
        val dy = newC.y - oldC.y
        val cs = kotlin.math.cos(img.angle)
        val sn = kotlin.math.sin(img.angle)
        // T = (R - I) * (newC - oldC): the shift a turn about newC adds versus a turn about oldC.
        val tx = (dx * cs - dy * sn) - dx
        val ty = (dx * sn + dy * cs) - dy
        return cropRect.translate(tx, ty)
    }

    /** Viewport rect to anchor the screenshot tool's "copy as image" menu, or null when hidden. */
    var screenshotMenu by mutableStateOf<com.xnotes.core.geometry.Rect?>(null)
        private set

    /** Viewport rect to anchor the crop Apply/Cancel bar, or null when not cropping. */
    var cropMenu by mutableStateOf<com.xnotes.core.geometry.Rect?>(null)
        private set

    /** Long-press paste context menu target, or null when hidden. */
    override var contextMenu by mutableStateOf<ContextMenuTarget?>(null)
        private set

    /** The armed tool's settings, opened at the pen by the side button (see [PenMenuState]). */
    override val penMenu = PenMenuState()

    override val penMenuTool: Tool? get() = tool.takeIf { it.hasSettings }

    var title by mutableStateOf(state.document.title)
        private set
    var dirty by mutableStateOf(false)
        private set

    /** True when a note is open (the editor is pushed on top of backstage); false = backstage is the
     *  bare root of the stack. Starts false so every launch lands on home with no phantom note. */
    var noteOpen by mutableStateOf(false)
        private set

    /** Whether open panes cover Home, which then has nothing on screen that needs to keep moving. */
    val homeCovered: Boolean get() = !tabs.home && (noteOpen || secondary?.noteOpen == true)

    /** True when the open document is an infinite canvas rather than a paged note, so the editor
     *  layer hosts the GL canvas and its own chrome. Meaningful only while [noteOpen]. */
    var canvasOpen by mutableStateOf(false)
        private set

    private var infiniteOrNull: InfiniteEditor? = null

    /** The live infinite canvas for Cast/screen capture without creating it when it is unused. */
    internal val castCanvas: InfiniteEditor? get() = infiniteOrNull

    /** The infinite canvas's orchestrator, built on first use. It hangs off this editor rather
     *  than standing beside it so it can never race the temp-directory purge in this constructor,
     *  which would delete an open note's live PDF and image files out from under it. */
    val infinite: InfiniteEditor
        get() = infiniteOrNull ?: InfiniteEditor(appContext).also {
            infiniteOrNull = it
            it.applyPalette(palette)
            // Recording positions for a canvas in an encrypted folder stay in RAM only.
            it.vaultGuard = { openVaultId != null }
            // Both editors write inserted images into the same purged-on-launch temp dir.
            it.imageDir = imageDir
            it.externalDrop = com.xnotes.platform.ExternalDrop.create(
                it.surfaces, autosaveScope, viewContext,
                prepare = { point -> if (noteOpen && canvasOpen) it.prepareExternalDrop(point, imageDir) else null },
                onFailure = { message = appContext.getString(R.string.err_drop_content) },
                indicatorColor = { palette.accent.toArgb() },
            )
            it.boxDefaults = { boxDefaults }
            it.onMessage = { m, action -> say(m, action) }
            it.onMathAnimSpec = onMathAnimSpec
            it.tabsHud = { tabsHud() }
            for (t in ToolDefaults.persistedTools) it.setToolConfig(t, settings.configFor(t))
            it.armShapeConfig(settings.shapeConfig)
            it.onDetectShapesChanged = { v -> snapHeldToShapes = v }
            it.preferencesHost = this
            it.onTranscribeAudio = { item -> openAudioTranscript(item) }
            it.toolbarColors = toolbarColors
            it.recentColors = settings.recentColors
            it.toolbarColorCount = toolbarColorCount
            it.pushThicknessState(toolbarWidths, activeWidthIndex)
            it.followThickness = followThickness
            it.globalThickness = globalThickness
            it.followThicknessTools = followThicknessTools
            it.toolbarLayout = canvasToolbarLayout
            it.showMinimap(settings.canvasMinimap)
            it.onMinimapToggled = { visible ->
                settings = settings.copy(canvasMinimap = visible)
                settingsRepo.save(settings)
                sibling?.infiniteOrNull?.showMinimap(visible)
            }
            it.pad.frontBuffering = !settings.prefs.disableFrontBuffering
            it.pickColor(activeColorIndex)
            // A style tuned on the canvas is the same style, so it persists through this editor.
            it.onToolStyleChanged = { settingsDirty = true }
            it.onSwatchColorChanged = { index, color -> adoptSwatchColor(index, color) }
            it.onSwatchRecolored = { index, color ->
                recolorSwatch(index, color)
                settingsDirty = true
            }
            it.onWidthChanged = { index, width -> setWidthPreset(index, width) }
            it.onWidthPicked = { index -> selectWidthFromCanvas(index) }
            it.onWidthCommitted = { commitWidthPreset() }
            it.onFollowThicknessChanged = { on -> updateFollowThickness(on) }
            it.onFollowThicknessToolsChanged = { set -> updateFollowThicknessTools(set) }
            // The new-canvas background lives in the settings file this editor owns.
            it.newCanvasBackground = newCanvasBackground
            it.onSaveNewCanvasBackground = { bg -> saveNewCanvasBackground(bg) }
            it.swatchStore = this
            it.onColorRemembered = { color ->
                settings = settings.rememberColor(color)
                it.recentColors = settings.recentColors
            }
            it.onSay = { text -> say(text) }
            it.onStickyEditText = { item ->
                requestStickyEdit(item)
                true
            }
            it.onStickyColorDot = { item, anchor ->
                requestStickyColor(item, anchor, onCanvas = true)
            }
            it.onMathInstanceOpen = { item -> openMathInstance(item) }
            it.onPaintEdit = { item -> onPaintEdit?.invoke(item) }
            it.onCheckStaleMathInstance = { clearStaleMathInstanceTargets() }
            it.view.onTwoFingerTap = { dispatchTapGesture(preferences.twoFingerTap) }
            it.view.onThreeFingerTap = { dispatchTapGesture(preferences.threeFingerTap) }
            it.view.sideButton.onClick = { at -> dispatchTapGesture(preferences.stylusButtonTap, at) }
            it.view.sideButton.touchClosesMenu = { it.penMenu.takesTouch() }
            it.view.onFourFingerTap = { dispatchTapGesture(preferences.fourFingerTap) }
        }

    /** Take on a swatch the canvas recoloured, so both bars show it and the next save keeps it. */
    private fun adoptSwatchColor(index: Int, color: Rgba) {
        if (index !in toolbarColors.indices) return
        toolbarColors = toolbarColors.toMutableList().also { it[index] = color }
        activeColorIndex = index
        controller.pickInk(color)
        settingsDirty = true
    }

    /** The canvas's autosave binding, the sibling of [autosaveUri] for the paged note. */
    var canvasAutosaveUri: String? = null
        private set

    /** The canvas siblings of [noteDebounceJob] / [noteWriteJob], for the same reasons. */
    private var canvasDebounceJob: kotlinx.coroutines.Job? = null
    private var canvasWriteJob: kotlinx.coroutines.Job? = null

    /** Open a fresh, unsaved infinite canvas on top of backstage. */
    fun newCanvas() {
        cancelOpenInProgress() // a blank canvas replaces whatever a slower tab open was loading
        val doc = com.xnotes.core.infinite.InfiniteDocument(created = System.currentTimeMillis())
        settings.newCanvasBackground?.let { doc.background = it }
        // A blanket default: new canvases start inverted without touching saved backgrounds or old ones.
        if (settings.prefs.invertColorsByDefault) doc.background = doc.background.copy(invertColors = true)
        openCanvasDocument(doc, uri = null, displayName = null)
    }

    /**
     * Read the `.pcanva` at [uri] and push its editor on top of backstage. IO, so call it off the
     * main thread; the model swap itself hops back to the main thread.
     */
    suspend fun openCanvasAsync(uri: String, name: String?): Boolean {
        val request = beginOpen(uri)
        try {
            vaultPrompt = null
            pendingVaultOpen = null
            val vaultId = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vaultOf(uri) }
            if (!isCurrentOpen(request)) return false
            if (vaultId != null && !com.xnotes.crypto.VaultSession.isUnlocked(vaultId)) {
                vaultPrompt = vaultId
                pendingVaultOpen = PendingVaultOpen(uri, name, canvas = true, vaultId)
                message = appContext.getString(R.string.err_vault_locked)
                return false
            }
            val cached = inactiveCanvases.remove(uri)
            if (cached != null) {
                if (!isCurrentOpen(request)) {
                    inactiveCanvases[uri] = cached
                    return false
                }
                openCanvasDocument(cached, uri, name, vaultId = vaultId)
                rememberOpened(uri, name)
                return true
            }
            val doc = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    readXcanvas(uri)?.also { it.created = settleCreated(uri, it.created, vaultId) }
                }.getOrNull()
            }
            if (!isCurrentOpen(request)) return false
            if (doc == null) return false
            openCanvasDocument(doc, uri, name, vaultId = vaultId)
            rememberOpened(uri, name)
            return true
        } finally {
            finishOpen(request)
        }
    }

    private fun openCanvasDocument(
        doc: com.xnotes.core.infinite.InfiniteDocument,
        uri: String?,
        displayName: String?,
        fromSession: Boolean = false,
        vaultId: String? = null,
    ) {
        forgetUntitledChat()
        saveTabUiState() // the outgoing tab's chrome (paged or canvas), before the swap
        if (canvasOpen) {
            infinite.commitText()
            flushCanvasAutosave()
            rememberCanvasView() // keep this canvas's view even when its model is not cached
            if (infinite.document.path != uri) rememberInactiveCanvas()
            // The canvas AndroidView may be detached by the swap and receive a cancellation;
            // drop the gesture first so it cannot rewind the viewport.
            infinite.interaction.resetGestureState()
        } else {
            // A paged note may be open underneath; remember its view before the canvas hides it,
            // then do not leave its edits unwritten.
            saveViewState()
            flushAutosave()
            rememberInactiveDocument()
            // The paged view is about to detach. It must not treat that ordinary cancellation as
            // palm rejection and rewind itself after its view was saved.
            controller.resetGestureState()
        }
        doc.path = uri
        doc.displayName = displayName
        uri?.let { u -> tabCanvasViews[documentKey(u)]?.let { doc.lastView = it } }
        vaultPrompt = null
        pendingVaultOpen = null
        openVaultId = vaultId
        val canvas = infinite
        // A canvas in an encrypted folder keeps its inserted images and recordings in the folder's
        // private work dir, which locking overwrites. [recordingDir] follows imageDir.
        canvas.imageDir = if (vaultId != null) vaultWorkFor(vaultId) else imageDir
        canvas.replaceDocument(doc)
        canvas.applyPalette(palette)
        canvas.applyInputPrefs(
            settings.prefs.fingerDraws,
            controller.penButtonTool,
            controller.penButton2Tool,
            settings.prefs.zoomLockPan,
            settings.prefs.detectShapes,
            settings.prefs.scrollMomentum,
        )
        canvas.interaction.stylusOffsetDp =
            com.xnotes.core.geometry.Pt(settings.prefs.stylusOffsetXDp, settings.prefs.stylusOffsetYDp)
        canvas.applyZoomRange(settings.prefs.canvasMinZoomPercent, settings.prefs.canvasMaxZoomPercent)
        canvas.hiddenShapes = { settings.prefs.hiddenShapes }
        canvas.onContentChanged = { scheduleCanvasAutosave() }
        // Only a canvas living under the granted folder autosaves; anything else is left alone,
        // matching how a note opened from outside the root behaves.
        canvasAutosaveUri = if (uri != null && browseRoot?.let { isUnderTree(uri, it) } == true) uri else null
        canvasAutosaveUri?.let { rememberStamp(it) }
        canvasOpen = true
        noteOpen = true
        // A session restore keeps the launch chrome (the persisted sidebar state) and seeds
        // this tab with it; any other open restores the tab's own chrome, or the defaults.
        if (fromSession) saveTabUiState() else restoreTabUiState(uri)
        canvas.recoverRecordings(fromSession)
        nowShowing()
    }

    /** Write [doc] to [uri] through a private temp, so a failed encode never truncates a good file. */
    private fun writeCanvasSafely(uri: String, doc: com.xnotes.core.infinite.InfiniteDocument): Boolean =
        synchronized(saveLock) {
            when (writeSealed(uri) { canvasCodec.write(doc, it) }) {
                SealedWrite.DONE -> { rememberStamp(uri); return true }
                SealedWrite.FAILED -> return false
                SealedWrite.NOT_VAULT -> Unit
            }
            runCatching {
                val tmp = java.io.File.createTempFile("save", ".pcanva", saveTmpDir)
                try {
                    java.io.FileOutputStream(tmp).use { canvasCodec.write(doc, it) }
                    if (!tmpCanvasValidates(tmp)) return@runCatching false
                    val backup = backupCurrent(uri)
                    if (!copyFileToUri(tmp, uri)) {
                        restoreBackup(uri, backup)
                        backup?.delete()
                        return@runCatching false
                    }
                    if (!verifyCanvasUri(uri)) {
                        if (!copyFileToUri(tmp, uri) || !verifyCanvasUri(uri)) {
                            restoreBackup(uri, backup)
                            backup?.delete()
                            return@runCatching false
                        }
                    }
                    backup?.delete()
                    rememberStamp(uri, entriesIn(tmp))
                    true
                } finally {
                    tmp.delete()
                }
            }.getOrDefault(false)
        }

    private fun scheduleCanvasAutosave() {
        val uri = canvasAutosaveUri ?: return
        canvasDebounceJob?.cancel()
        canvasDebounceJob = autosaveScope.launch {
            kotlinx.coroutines.delay(1200L) // debounce: write after a short idle
            canvasWriteJob?.join() // wait out a write already going out rather than racing it
            val canvas = infiniteOrNull ?: return@launch
            val doc = canvas.document
            if (!doc.dirty) return@launch
            startCanvasWrite(uri, doc, doc.displayName ?: doc.title)
        }
    }

    /**
     * The canvas sibling of [startNoteWrite], tracked as [canvasWriteJob] and never cancelled. The
     * writer gets its own item list over the live items ([InfiniteDocument.snapshotForWrite]), taken
     * here on the main thread; the bookkeeping stays on the live [doc].
     */
    private fun startCanvasWrite(
        uri: String,
        doc: com.xnotes.core.infinite.InfiniteDocument,
        title: String,
        onDone: (() -> Unit)? = null,
    ) {
        val snapshot = doc.snapshotForWrite()
        val wasDirty = doc.dirty
        doc.dirty = false // the snapshot holds these edits; see [startNoteWrite]
        canvasWriteJob = autosaveScope.launch {
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                saveCanvasGuarded(uri, snapshot, title, doc)
            }
            if (res != null) {
                if (infiniteOrNull?.document === doc) res.fork?.let { adoptCanvasFork(it) }
                invalidateThumb(res.uri)
                indexLlmCanvas(res.uri, snapshot, title)
                res.fork?.let { fork -> indexLlmCanvas(fork.uri, snapshot, fork.name) }
            } else if (wasDirty) {
                doc.dirty = true // nothing was written; the edits are still unsaved, on screen or set aside
            }
            onDone?.invoke()
        }
    }

    /** Start writing the open canvas to its file; a no-op when it is not a folder canvas or not
     *  dirty. The sibling of [flushAutosave]: [startCanvasWrite] snapshots on the main thread and
     *  puts the bytes out on IO, so pausing over a dense canvas never blocks on SAF. */
    fun flushCanvasAutosave() {
        canvasDebounceJob?.cancel() // only the debounce; a write already going out is left to finish
        val uri = canvasAutosaveUri ?: return
        val doc = infiniteOrNull?.document ?: return
        if (!doc.dirty) return
        startCanvasWrite(uri, doc, doc.displayName ?: doc.title)
    }

    /**
     * Flush the open canvas to its folder file off the main thread, then run [onDone] on the main
     * thread. Shows the "Saving your notes…" overlay while it runs when [showOverlay]. Runs [onDone]
     * at once (no save) when the canvas isn't a folder canvas or isn't dirty, so the common case
     * stays instant. The sibling of [flushThen], for the same reason: a dense canvas takes long
     * enough to write that doing it on the main thread freezes the UI on close.
     */
    private fun flushCanvasThen(showOverlay: Boolean, onDone: () -> Unit) {
        canvasDebounceJob?.cancel()
        val uri = canvasAutosaveUri
        val doc = infiniteOrNull?.document
        if (uri == null || doc == null || !doc.dirty) { onDone(); return }
        val title = doc.displayName ?: doc.title
        if (showOverlay) savingNote = true
        autosaveScope.launch {
            canvasWriteJob?.join() // a write already going out finishes first; it may be all there was
            if (!doc.dirty) { savingNote = false; onDone(); return@launch }
            startCanvasWrite(uri, doc, title) {
                savingNote = false
                onDone()
            }
        }
    }

    /** Bumped whenever page content changes, to refresh thumbnails. */
    var contentVersion by mutableStateOf(0)
        private set

    /** Bumped when the bookmark list changes. */
    var bookmarkVersion by mutableStateOf(0)
        private set

    /** The open PDF's extracted outline (its table of contents), empty for non-PDF notes or PDFs with
     *  no outline. Parsed off-thread on document open; [tocVersion] bumps when it arrives. */
    private var toc: List<com.xnotes.platform.PdfOutlineEntry> = emptyList()
    val tableOfContents: List<com.xnotes.platform.PdfOutlineEntry> get() = toc
    var tocVersion by mutableStateOf(0)
        private set

    /** Bumped when the side-panel thumbnails must re-render (rotation or PDF filter change).
     *  Observed by the thumbnail producer. */
    var pdfThumbTick by mutableStateOf(0)
        private set

    /** Pages the side panel has selected, by **identity** so reorder/delete never breaks the set. */
    private val selectedPages = mutableStateListOf<Page>()

    /** Deep-cloned pages held for paste (cleared when the document changes). A snapshot list so
     *  paste affordances recompose when it gains/loses contents. */

    /** The current document's storage location (a SAF content URI string), or null. */
    val currentUri: String? get() = state.document.path

    /** The file this pane is showing, whether it is a paged note or a canvas. */
    val openDocumentUri: String? get() = if (canvasOpen) infiniteOrNull?.document?.path else currentUri

    /** The tab title for what this pane is showing; canvases keep their own document title. */
    val openDocumentTitle: String get() = if (canvasOpen) infiniteOrNull?.document?.title ?: "Untitled" else title

    /** This note's Math Studio workspace snapshot, or null when it never opened the studio. */
    fun mathStudioJson(): String? =
        if (canvasOpen) infiniteOrNull?.document?.mathStudioJson else state.document.mathStudioJson

    /** Stores this note's Math Studio workspace snapshot and marks the note dirty so it persists. */
    fun storeMathStudioJson(json: String) {
        if (canvasOpen) {
            val doc = infiniteOrNull?.document ?: return
            if (doc.mathStudioJson != json) {
                doc.mathStudioJson = json
                doc.dirty = true
                infiniteOrNull?.onContentChanged?.invoke()
            }
        } else {
            val doc = state.document
            if (doc.mathStudioJson != json) {
                doc.mathStudioJson = json
                doc.dirty = true
                refreshContent()
            }
        }
    }

    /** The bookmarks in page order; ones on the same page keep the order they were made in. */
    val bookmarks: List<Bookmark> get() = state.document.bookmarks.sortedBy { it.page }

    val controller: InteractionController = InteractionController(
        state,
        history,
        textMeasurer,
        requestRender = { onRender() },
        onContentChanged = { refreshContent() },
        onViewChanged = { refreshView(); syncViewport() },
        onFitWidthSnapped = { showZoomLockHint() },
        onFitWidthReleased = { hideZoomLockHint() },
        onPinchEngaged = { zoomPillShown++ },
        onSelectionChanged = { selected -> hasSelection = selected; flowSelTick++; refreshTextBar() },
        onToolChanged = { t ->
            tool = t
            if (t in Tool.SELECTIONS && !controller.grabbing) lastSelection = t
            onyxPen?.setInkPreviewActive(t.isStroke || t == Tool.ERASER)
            if (t != Tool.TEXT) {
                endTableEdit()
                tableMenu = null
            }
        },
        onTextEditStart = { field -> editingField = field; refreshTextBar() },
        onTextEditEnd = { editingField = null; refreshTextBar() },
        onSelectionMenu = { rect -> selectionMenu = rect },
        onScreenshotMenu = { rect -> screenshotMenu = rect },
        onCropMenu = { rect -> cropMenu = rect },
        onContextMenu = { vp, content, locked -> contextMenu = ContextMenuTarget(vp.x, vp.y, content, locked) },
        onAddPageAtEnd = { addPageAtEnd() },
        onHaptic = { runCatching { view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) } },
        onLayerBlocked = { say(appContext.getString(R.string.layer_blocked)) },
    )

    /** The note's layer operations, shared by the toolbar button and side-panel Layers tab. */
    val layerActions: LayerActions by lazy {
        object : LayerActions() {
            override val stack get() = state.document.layers
            override val paged: Boolean get() = true

            override fun selected(): List<CanvasItem> = controller.selectedItems()

            override fun itemsOn(layer: Int): List<CanvasItem> =
                state.document.pages.flatMap { page ->
                    page.items.filter { it.layer == layer && !it.layerless && !(it is ImageItem && it.paper) }
                }

            override fun relayer(items: List<CanvasItem>, layer: Int): Command =
                com.xnotes.core.history.SetItemLayer(items, layer).also { it.redo() }

            override fun regroup(onTop: Set<CanvasItem>): List<Command> {
                val doc = state.document
                val layers = doc.layers
                val cmds = ArrayList<Command>()
                for (page in doc.pages) {
                    val old = page.items.toList()
                    val base = if (onTop.isEmpty()) old else old.filter { it !in onTop } + old.filter { it in onTop }
                    val next = layers.sorted(base)
                    if (com.xnotes.core.infinite.sameOrder(old, next)) continue
                    page.items.clear()
                    page.items.addAll(next)
                    cmds.add(
                        com.xnotes.core.history.LayerCommand(
                            com.xnotes.core.history.ReplacePageItems(page, old, next),
                        ) {},
                    )
                }
                return cmds
            }

            override fun removeItemsOn(layer: Int): Command? {
                val doc = state.document
                val cmds = ArrayList<Command>()
                for (page in doc.pages) {
                    val before = page.items.toList()
                    if (before.none { it.layer == layer && !it.layerless && !(it is ImageItem && it.paper) }) continue
                    val after = before.filter { it.layer != layer || it.layerless || it is ImageItem && it.paper }
                    page.items.clear()
                    page.items.addAll(after)
                    cmds.add(com.xnotes.core.history.ReplacePageItems(page, before, after))
                }
                return when (cmds.size) {
                    0 -> null
                    1 -> cmds[0]
                    else -> CompositeCommand(cmds)
                }
            }

            override fun duplicateItems(layer: Int, newLayer: Int): Command? {
                val doc = state.document
                val layers = doc.layers
                val existing = doc.pages.flatMap { it.items }.toMutableList()
                val cmds = ArrayList<Command>()
                for (page in doc.pages) {
                    val source = page.items.filter { it.layer == layer && !it.layerless && !(it is ImageItem && it.paper) }
                    if (source.isEmpty()) continue
                    val before = page.items.toList()
                    val clones = source.deepCopyAll(textMeasurer)
                    com.xnotes.core.model.Groups.refresh(clones, existing)
                    com.xnotes.core.audio.RecordingIds.adopt(clones, existing, moves = false)
                    for (clone in clones) {
                        if (!clone.layerless) clone.layer = newLayer
                        val at = layers.slotFor(page.items, clone)
                        page.items.add(at, clone)
                    }
                    existing.addAll(clones)
                    val after = page.items.toList()
                    cmds.add(com.xnotes.core.history.ReplacePageItems(page, before, after))
                }
                return when (cmds.size) {
                    0 -> null
                    1 -> cmds[0]
                    else -> CompositeCommand(cmds)
                }
            }

            override fun clearSelection() = controller.clearSelection()

            override fun pushCommand(command: Command) { history.push(command) }

            override fun repaint(toggled: Set<Int>) {
                if (toggled.isEmpty()) {
                    state.refreshAllInk()
                } else {
                    val pages = state.document.pages.filter { page ->
                        page.items.any { !it.layerless && it.layer in toggled }
                    }
                    if (pages.isNotEmpty()) state.refreshInk(pages)
                }
                refreshContent()
                view.requestRender()
            }

            override fun touched() {
                state.document.dirty = true
                refreshContent()
                view.requestRender()
            }
        }
    }

    /** True, with a word on why, while the active/landing layer is hidden or locked. */
    private fun layerBlocked(): Boolean {
        val layers = state.document.layers
        if (layers.open(layers.landing())) return false
        say(appContext.getString(R.string.layer_blocked))
        return true
    }

    /** Puts a new item on the landing layer at the top of that layer and returns its slot. */
    private fun addNewPageItem(page: Page, item: CanvasItem, behind: Boolean = false): Int {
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

    init {
        // Only strokes that finished inside a table cell reach this; the host debounces each
        // cell's ink so multi-stroke letters are read together, with no timers while not writing.
        controller.onTableCellInk = { pageIndex, table, _, _, _ ->
            scheduleTableCellInk(pageIndex, table)
            true
        }
    }

    /** Wait briefly after the last stroke on [table], then convert every inked cell together. */
    private fun scheduleTableCellInk(pageIndex: Int, table: TableItem) {
        val key = TableCellInkKey(table)
        val gen = ++tableInkSeq
        tableInkGen[key] = gen
        tableInkJobs.remove(key)?.cancel()
        tableInkJobs[key] = autosaveScope.launch {
            try {
                kotlinx.coroutines.delay(900L)
                if (tableInkGen[key] != gen) return@launch
                // A stroke still down will report again on pen-up; don't convert under the moving nib.
                if (controller.isDrawingStroke) return@launch
                val activeEdit = controller.editingTableTarget()
                if (activeEdit != null && activeEdit.first === table) return@launch
                val page = state.document.pages.getOrNull(pageIndex) ?: return@launch
                if (page.items.none { it === table }) return@launch
                val strokes = page.items.filterIsInstance<com.xnotes.core.model.Stroke>().filter { s ->
                    s.omittedBy == 0 && s.tool != com.xnotes.core.tools.Tool.HIGHLIGHTER &&
                        table.rect.contains(s.bounds().center)
                }
                if (strokes.isEmpty()) return@launch
                val groups = assignCells(table, strokes)
                if (groups.isEmpty()) return@launch
                val read = readTableHandwriting(groups) ?: return@launch
                if (tableInkGen[key] != gen) return@launch
                if (read.values.isEmpty()) return@launch
                val livePage = state.document.pages.getOrNull(pageIndex) ?: return@launch
                if (livePage.items.none { it === table }) return@launch
                val stillEditing = controller.editingTableTarget()
                if (stillEditing != null && stillEditing.first === table) return@launch
                val expected = groups.filterKeys { it in read.values }.values.flatten()
                // An eraser or another edit touched the ink while OCR ran: leave it for the next pass
                // instead of writing text from strokes that are no longer there.
                if (expected.isEmpty() || expected.any { livePage.items.none { item -> item === it } }) return@launch
                controller.adoptTableCellValues(livePage, table, read.values, expected)
            } finally {
                if (tableInkGen[key] == gen) {
                    tableInkGen.remove(key)
                    tableInkJobs.remove(key)
                }
            }
        }
    }

    /** What a new text box starts as before anyone sets it: the note text's own font and size, bare. */
    val factoryBox: BoxDefaults get() = BoxDefaults(factoryFlow.face, factoryFlow.sizePt)

    /** What a new text box starts as: the Text box tool's popup. App-wide. */
    var boxDefaults by mutableStateOf(settings.textBox ?: factoryBox)
        private set

    /** Save (or, passing [factoryBox], forget) what new text boxes start as. */
    fun saveBoxDefaults(defaults: BoxDefaults) {
        if (boxDefaults == defaults) return
        boxDefaults = defaults
        controller.boxDefaults = defaults
        settings = settings.copy(textBox = defaults.takeIf { it != factoryBox })
        settingsRepo.save(settings)
    }

    /** BOOX low-latency pen session for the paged canvas; null off-BOOX or when the SDK fails. */
    private var onyxPen: com.xnotes.canvas.OnyxPenSession? = null

    /**
     * Accents from a physical keyboard's dead keys, composed through the layout the user
     * selected. Declared ahead of [flowText] because its caret callback clears the latch.
     */
    private val deadKeys = DeadKeyLatch { accent, ch ->
        android.view.KeyCharacterMap.getDeadChar(accent, ch)
    }

    val flowText: FlowTextController = FlowTextController(
        state,
        history,
        flow = { state.document.flow },
        frame = { publishedFlow?.frame },
        slotHeight = { flowLayout.defaultSlotHeight(state.document.flow) },
        onChanged = { live -> onFlowChanged(live) },
        onFlushed = { onFlowFlushed() },
        onSessionChanged = { active -> onFlowSessionChanged(active) },
        onViewChanged = { refreshView() },
        requestRender = { onRender() },
    ).also { ctrl ->
        controller.flowText = ctrl
        controller.boxReveal = { para -> revealedMathIn(para) }
        controller.onBoxTyping = { typing ->
            boxTyping = typing
            boxRevealedMath = -1L
            flowSelTick++
        }
        ctrl.onHaptic = {
            runCatching { view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) }
        }
        ctrl.onCaretChanged = {
            flowSelTick++
            flowContextMenu = null
            deadKeys.clear()
            // A dismissal only covers the slash it was made against: stepping back onto
            // or before it means the user is starting over, so the menu may open again.
            slashDismissed = slashDismissed?.takeIf { d ->
                val at = ctrl.selection.normalized().start
                at.para == d.para && at.offset > d.offset
            }
            emojiDismissed = emojiDismissed?.takeIf { d ->
                val at = ctrl.selection.normalized().start
                at.para == d.para && at.offset > d.offset
            }
            // Typing re-filters the menu, so any arrowed-to row stops meaning anything.
            slashSelected = -1
            emojiSelected = -1
            // Walking out of a formula is what releases the edge it was held at.
            if (mathHeld >= 0L && !heldMathHoldsCaret()) mathHeld = -1L
            // Opening or closing a formula changes how the paragraph is shaped,
            // not just where the caret sits, so the frame has to be laid out
            // again. Nothing else here does: a caret move cannot otherwise
            // reshape. The comparison is against what is published rather than
            // what was last asked for, because an edit lays out before it moves
            // the caret and can leave a frame behind that neither one matches.
            val box = ctrl.box
            if (box != null) {
                // A box sets its own text: opening or closing a formula there is its layout's to redo.
                val key = revealedMathKey()
                if (key != boxRevealedMath) {
                    boxRevealedMath = key
                    box.item.reflow()
                    onRender()
                }
            } else if (revealedMathKey() != revealedMath) {
                republishFlow(invalidate = true)
                onRender()
            }
        }
        ctrl.onSlashEnter = { commitSlashMenu() }
        ctrl.onEmojiEnter = { commitEmojiMenu() }
        ctrl.styleAt = { pos -> mathStyleAt(pos) }
        ctrl.onContextMenu = { viewport -> flowContextMenu = flowMenuAnchor(viewport) }
        ctrl.gated = { tableEditLive() }
        ctrl.onTableHold = { table ->
            tableMenu = table
            tableChromeTick++
        }
        ctrl.onGatedTap = { endTableEdit() }
        ctrl.caretMetricsFor = { style ->
            val flow = ctrl.surface.flow
            val para = flow.paragraphs.getOrNull(ctrl.selection.normalized().start.para) ?: Paragraph()
            textMeasurer.metrics(com.xnotes.core.text.resolveFont(flow, para, style))
        }
    }

    /** Bumped whenever the flow caret/selection or pending style moves (the format bar keys on it). */
    var flowSelTick by mutableStateOf(0)
        private set

    /** The text the caret is in: a text box's while one is being typed in, else the note's own. */
    internal val liveFlow: com.xnotes.core.text.TextFlow get() = flowText.surface.flow

    /** True while a text box is being typed in (drives the format strip and Back). */
    var boxTyping by mutableStateOf(false)
        private set

    private val flowInput = com.xnotes.canvas.FlowInput(view, flowText, { flowText.surface.flow })
        .also {
            view.flowInput = it
            it.onPaste = { pastePlainAtCaret() }
            it.onBackspaceSpecial = { flowBackspaceSpecial() }
            it.onForwardDeleteSpecial = { flowForwardDeleteSpecial() }
        }

    /** True while the inline text caret session is live (drives the bottom format bar/IME). */
    var flowEditingActive by mutableStateOf(false)
        private set

    /** The PDF text of note pages, read through the open PDF's text cache. */
    private val pdfTexts = object : com.xnotes.canvas.PdfTextSource {
        private fun pdfPageOf(page: Int): Int? = state.document.pages.getOrNull(page)?.pdfKey

        override fun peek(page: Int) = pdfPageOf(page)?.let { pdfSource?.text?.peek(it) }

        override fun prefetch(page: Int) {
            pdfPageOf(page)?.let { pdfSource?.text?.prefetch(it) }
        }

        override fun request(page: Int, onReady: (com.xnotes.core.pdf.PageText?) -> Unit) {
            val src = pdfSource
            val pdf = pdfPageOf(page)
            if (src == null || pdf == null) return onReady(null)
            src.text.request(pdf) { text -> view.post { if (pdfSource === src) onReady(text) } }
        }
    }

    val pdfText = com.xnotes.canvas.PdfTextController(
        state, pdfTexts, onViewChanged = { refreshView() }, requestRender = { onRender() },
    ).also { ctrl ->
        controller.pdfText = ctrl
        ctrl.onHaptic = {
            runCatching { view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) }
        }
        ctrl.onSettled = { pdfTextMenu = ctrl.menuAnchor() }
        ctrl.onCleared = { pdfTextMenu = null }
        ctrl.onMarked = { sel -> controller.configFor(Tool.MARKUP).markupMode.type?.let { markSelection(sel, it) } }
        ctrl.drawMark = { r, page, quads ->
            val cfg = controller.configFor(Tool.MARKUP)
            val type = cfg.markupMode.type
            val p = state.document.pages.getOrNull(page)
            if (type != null && p != null) {
                val mark = TextMarkup("", type, controller.inkColor.withAlpha(255), cfg.markupIntensity, quads, "", null, 0L, 0L)
                markupOverlay.paintOn(r, page, p, listOf(mark))
            }
        }
    }

    /** Marks the PDF text selection as [type]: the selection bar's mark buttons. */
    fun markPdfSelection(type: MarkupType, link: String? = null) {
        pdfText.selection?.let { markSelection(it, type, link) }
    }

    /** Marks [sel] as [type] in the active ink colour, a markup on each page it covers, as one undo step. */
    fun markSelection(sel: com.xnotes.core.pdf.TextSelection, type: MarkupType, link: String? = null) {
        val intensity = controller.configFor(Tool.MARKUP).markupIntensity
        // Link marks draw link-blue; other marks use the active ink colour.
        val color = if (type == MarkupType.NOTE_LINK || type == MarkupType.LINK) Rgba(64, 156, 255, 255) else controller.inkColor
        readPdfTexts(sel.start.page..sel.end.page) { texts ->
            pdfText.clear()
            val made = com.xnotes.core.pdf.Markups.of(sel, { texts[it] }, type, color, intensity, System.currentTimeMillis(), link)
            val pages = state.document.pages
            val steps = made.groupBy({ it.first }, { it.second })
                .mapNotNull { (i, marks) -> pages.getOrNull(i)?.let { AddMarkups(it, marks) } }
            if (steps.isNotEmpty()) applyMarkupEdit(steps.singleOrNull() ?: CompositeCommand(steps))
        }
    }

    /** Set when the host screen can pick a note-link target (shared files + recents). */
    var onPickLinkTarget: (() -> Unit)? = null

    /** A coordinate chosen while picking a clickable link's target, in page-space content px. */
    class PointPickSelection(val page: Int, val x: Double, val y: Double)

    /** True while the coordinate picker is active (tap a page, pan/scroll, confirm or cancel). */
    var pointPickActive by mutableStateOf(false)
        private set

    /** The coordinate the picker has placed so far, or null until the user taps a page. */
    var pointPickPending by mutableStateOf<PointPickSelection?>(null)
        private set

    private var pointPickOnConfirm: ((PointPickSelection) -> Unit)? = null

    /** True when a clickable link can target a coordinate in this document (paged notes only). */
    fun canPickLinkPoint(): Boolean = !canvasOpen && state.document.pages.isNotEmpty()

    /**
     * Enter coordinate-picking mode for a clickable link. The canvas switches to pan for the
     * picker, so the selection, flow session and armed tool are preserved while the user
     * scrolls or zooms; a tap places or moves the marker and [confirmPointPick] applies it.
     */
    private fun startPointPickSelection(onConfirm: (PointPickSelection) -> Unit) {
        if (!canPickLinkPoint()) return
        pointPickOnConfirm = onConfirm
        pointPickPending = null
        pointPickActive = true
        controller.pointPickMarkerPage = -1
        controller.pointPick = pick@{ viewport ->
            val content = state.viewportToContent(viewport)
            val pi = state.pageIndexAtContent(content) ?: return@pick
            val page = state.document.pages.getOrNull(pi) ?: return@pick
            val local = state.toPageSpace(pi, content)
            val sel = PointPickSelection(pi, local.x.coerceIn(0.0, page.width), local.y.coerceIn(0.0, page.height))
            pointPickPending = sel
            controller.pointPickMarkerPage = pi
            controller.pointPickMarkerLocal = Pt(sel.x, sel.y)
            view.requestRender()
        }
        view.requestRender()
    }

    private fun startPointPick(onConfirm: (String) -> Unit) =
        startPointPickSelection { sel -> onConfirm(com.xnotes.core.links.DocLink.point(sel.page, sel.x, sel.y)) }

    /** Pick a coordinate for a self note-link button; the same picker the clickable links use. */
    fun startNoteLinkPointPick(onConfirm: (PointPickSelection) -> Unit) {
        if (!canPickLinkPoint()) return
        startPointPickSelection(onConfirm)
    }

    fun startFlowLinkPointPick() {
        if (!flowText.active) return
        startPointPick { link -> flowSetCharLink(link) }
    }

    override fun startSelectionLinkPointPick() {
        val item = controller.singleSelectedItem() ?: return
        startPointPick { link ->
            item.link = link
            state.document.dirty = true
            refreshContent()
            view.requestRender()
        }
    }

    fun startPdfLinkPointPick() {
        val sel = pdfText.selection ?: return
        startPointPick { link -> markSelection(sel, MarkupType.LINK, link) }
    }

    fun cancelPointPick() {
        if (!pointPickActive) return
        endPointPick()
    }

    fun confirmPointPick() {
        val sel = pointPickPending ?: return
        val apply = pointPickOnConfirm ?: return
        endPointPick()
        apply(sel)
    }

    private fun endPointPick() {
        pointPickOnConfirm = null
        pointPickActive = false
        pointPickPending = null
        controller.pointPick = null
        controller.pointPickMarkerPage = -1
        view.requestRender()
    }

    /** A markup's tap menu: the markup on note page [page], where it shows in the viewport, and the link under the tap. */
    class MarkupMenu(val page: Int, val markup: TextMarkup, val anchor: Rect, val openLink: (() -> Unit)?)

    /** The open markup menu, or null. */
    var markupMenu by mutableStateOf<MarkupMenu?>(null)
        private set

    /** The markup whose note is being written, or null. */
    var markupNote by mutableStateOf<MarkupMenu?>(null)
        private set

    /** The sticky note whose text/color is being edited in a dialog, or null. */
    var stickyEditTarget by mutableStateOf<com.xnotes.core.model.StickyNoteItem?>(null)
        private set

    /** The sticky note whose paper color the swatch picker is open for, or null. */
    var stickyColorTarget by mutableStateOf<StickyColorTarget?>(null)
        private set

    /** The Math Studio instance whose name/color is being edited. */
    var mathInstanceEditTarget by mutableStateOf<com.xnotes.core.model.MathStudioInstanceItem?>(null)
        private set

    var onMathInstanceOpen: ((item: com.xnotes.core.model.MathStudioInstanceItem) -> Unit)? = null

    /** Opens the pixel paint editor on an embedded painting selected in the note or canvas. */
    var onPaintEdit: ((item: com.xnotes.core.model.PaintItem) -> Unit)? = null

    /** A sticky color pick in flight: the note, where its dot sits (viewport px), and which canvas. */
    class StickyColorTarget(
        val item: com.xnotes.core.model.StickyNoteItem,
        val anchorViewport: com.xnotes.core.geometry.Rect,
        val onCanvas: Boolean,
    )

    /** Open the sticky editor on [item]. */
    fun requestStickyEdit(item: com.xnotes.core.model.StickyNoteItem) {
        stickyEditTarget = item
    }

    /** Close the sticky editor without saving. */
    fun dismissStickyEdit() {
        stickyEditTarget = null
    }

    /** Open the swatch picker on [item]'s paper color, anchored at its on-note dot. */
    fun requestStickyColor(item: com.xnotes.core.model.StickyNoteItem, anchorViewport: com.xnotes.core.geometry.Rect, onCanvas: Boolean) {
        stickyColorTarget = StickyColorTarget(item, anchorViewport, onCanvas)
    }

    /** Close the sticky swatch picker without picking. */
    fun dismissStickyColor() {
        stickyColorTarget = null
    }

    /** Save the sticky swatch picker's color, recording undo. */
    fun saveStickyColor(item: com.xnotes.core.model.StickyNoteItem, color: com.xnotes.core.model.Rgba) {
        stickyColorTarget = null
        if (onCanvasSticky(item)) {
            infiniteOrNull?.recolorSticky(item, color)
        } else {
            controller.setStickyColorFor(item, color)
        }
        view.requestRender()
    }

    private fun onCanvasSticky(item: com.xnotes.core.model.StickyNoteItem): Boolean =
        infiniteOrNull?.document?.items?.any { it === item } == true

    /** Save the sticky editor's text and color, recording undo. */
    fun saveStickyEdit(text: String, color: com.xnotes.core.model.Rgba) {
        val item = stickyEditTarget ?: return
        stickyEditTarget = null
        if (onCanvasSticky(item)) {
            val inf = infiniteOrNull ?: return
            if (item.color != color) inf.recolorSticky(item, color)
            inf.commitStickyText(item, text)
            view.requestRender()
            return
        }
        if (item.color != color) controller.setStickyColorFor(item, color)
        controller.commitStickyText(item, text)
        view.requestRender()
    }

    fun requestMathInstanceEdit(item: com.xnotes.core.model.MathStudioInstanceItem) {
        mathInstanceEditTarget = item
    }

    fun dismissMathInstanceEdit() {
        mathInstanceEditTarget = null
    }

    fun saveMathInstanceEdit(name: String, color: com.xnotes.core.model.Rgba) {
        val item = mathInstanceEditTarget ?: return
        mathInstanceEditTarget = null
        val n = name.trim().takeIf { it.isNotEmpty() } ?: com.xnotes.core.model.MathStudioInstanceItem.DEFAULT_NAME
        if (onCanvasMathInstance(item)) {
            infiniteOrNull?.renameMathInstance(item, n, color)
        } else {
            controller.renameMathInstance(item, n, color)
        }
        view.requestRender()
    }

    private fun onCanvasMathInstance(item: com.xnotes.core.model.MathStudioInstanceItem): Boolean =
        infiniteOrNull?.document?.items?.any { it === item } == true

    fun openMathInstance(item: com.xnotes.core.model.MathStudioInstanceItem) {
        onMathInstanceOpen?.invoke(item)
    }

    fun storeMathInstanceJson(item: com.xnotes.core.model.MathStudioInstanceItem, json: String) {
        if (!holdsMathInstance(item)) return
        if (onCanvasMathInstance(item)) {
            infiniteOrNull?.storeMathInstanceJson(item, json)
        } else {
            controller.storeMathInstanceJson(item, json)
        }
        // Mark dirty already done in controller; ensure view state if needed
    }

    fun holdsMathInstance(item: com.xnotes.core.model.MathStudioInstanceItem): Boolean =
        if (canvasOpen) infiniteOrNull?.document?.items?.any { it === item } == true
        else state.document.pages.any { p -> p.items.any { it === item } }

    /** Math Studio instance buttons on the active note/canvas, in page/item order. */
    private fun mathStudioInstances(): List<com.xnotes.core.model.MathStudioInstanceItem> =
        if (canvasOpen) {
            infiniteOrNull?.document?.items?.filterIsInstance<com.xnotes.core.model.MathStudioInstanceItem>().orEmpty()
        } else {
            state.document.pages.flatMap { p -> p.items.filterIsInstance<com.xnotes.core.model.MathStudioInstanceItem>() }
        }

    private fun mathStudioTabOf(json: String?): String? = runCatching {
        if (json.isNullOrBlank()) return@runCatching null
        org.json.JSONObject(json).optString("tab", "").takeIf { t -> MathTab.entries.any { it.name == t } }
    }.getOrNull()

    private fun clearStaleMathInstanceTargets() {
        mathInstanceEditTarget?.let { if (!holdsMathInstance(it)) mathInstanceEditTarget = null }
        onMathInstanceStale?.invoke()
    }

    /** Host hook to immediately close an open instance studio whose icon was just deleted. */
    var onMathInstanceStale: (() -> Unit)? = null

    /** What a tap lands on: [markup] on note page [page], and the tap in its page space when it is on the markup itself. */
    private class MarkupHit(val page: Int, val markup: TextMarkup, val local: Pt?)

    /** The markup a tap at viewport [at] lands on: a note icon first, being drawn on top, then the topmost markup there. */
    private fun markupHit(at: Pt): MarkupHit? {
        noteIcons.at(at)?.let { return MarkupHit(it.page, it.markup, null) }
        val content = state.viewportToContent(at)
        val pageIndex = state.pageIndexAtContent(content) ?: return null
        val page = state.document.pages.getOrNull(pageIndex) ?: return null
        if (page.markups.isEmpty()) return null
        val local = state.toPageSpace(pageIndex, content)
        // Markups lie on the page as it was before room was inserted, and room holds none.
        val at = page.sourcePoint(local) ?: return null
        val ptPerPx = 72.0 / state.document.dpi
        val m = MarkupPainter.markupAt(page.markups, at.x * ptPerPx, at.y * ptPerPx, markupSlopPt()) ?: return null
        return MarkupHit(pageIndex, m, at)
    }

    /** How far off a markup or a written address a tap may land, in points at the current zoom. */
    private fun markupSlopPt(): Double = AUTO_LINK_SLOP_DP * state.devicePxPerDp / state.zoom * 72.0 / state.document.dpi

    /**
     * A tap at viewport [at] on a markup: one with a note shows the note first and its menu on the
     * next tap; any other opens its menu, with "Open link" when [withLink] and a link lies under the
     * tap. False when no markup is there.
     */
    private fun tapMarkup(at: Pt, withLink: Boolean): Boolean {
        val hit = markupHit(at) ?: return false
        // A note link jumps to its note; a clickable link opens its website or document spot.
        if (hit.markup.type == com.xnotes.core.model.MarkupType.NOTE_LINK && hit.markup.link != null) {
            openNoteLink(hit.markup.link!!)
            return true
        }
        if (hit.markup.type == com.xnotes.core.model.MarkupType.LINK && hit.markup.link != null) {
            openUrl(hit.markup.link!!)
            return true
        }
        val anchor = markupAnchor(hit.page, hit.markup) ?: return false
        // Reading toggles a markup's note and never opens its menu; a markup without one lets the tap reach the PDF.
        if (readerMode) {
            if (hit.markup.note == null) return false
            notePeekSize = null
            notePeek = if (notePeek?.markup === hit.markup) null else NotePeek(hit.page, hit.markup, anchor, state.viewportW, state.viewportH)
            return true
        }
        if (hit.markup.note != null && notePeek?.markup !== hit.markup) {
            markupMenu = null
            notePeekSize = null
            notePeek = NotePeek(hit.page, hit.markup, anchor, state.viewportW, state.viewportH)
            return true
        }
        notePeek = null
        val local = hit.local
        val ptPerPx = 72.0 / state.document.dpi
        val link = if (withLink && local != null) {
            linkOpener(state.document.pages[hit.page], (local.x * ptPerPx).toFloat(), (local.y * ptPerPx).toFloat(), markupSlopPt().toFloat())
        } else {
            null
        }
        markupMenu = MarkupMenu(hit.page, hit.markup, anchor, link)
        return true
    }

    /** Opens the link at ([x], [y]) in points on [page]'s PDF page, an annotation's or an address in its text; null for none known yet. */
    private fun linkOpener(page: Page, x: Float, y: Float, slop: Float): (() -> Unit)? {
        val src = pdfSource ?: return null
        val pdfIdx = page.pdfKey ?: return null
        if (src.hasLinks(pdfIdx)) src.linkAt(pdfIdx, x, y)?.let { return { followLink(it) } }
        val text = src.text.peek(pdfIdx) ?: return null
        val link = com.xnotes.core.pdf.PageLinks.at(text, x, y, slop) ?: return null
        return { openUrl(link.uri) }
    }

    /** [m] on note page [pageIndex] in viewport px, its note icon included, for its menu to stand by; null when off the layout. */
    private fun markupAnchor(pageIndex: Int, m: TextMarkup): Rect? {
        val b = MarkupPainter.bounds(m) ?: return null
        if (pageIndex !in state.pageRects.indices) return null
        val s = state.document.dpi / 72.0
        val shown = state.document.pages[pageIndex].displayRects(Rect(b.x * s, b.y * s, b.w * s, b.h * s))
        if (shown.isEmpty()) return null
        val c = state.fromPageSpaceRect(pageIndex, shown.reduce { acc, r -> acc.union(r) })
        val tl = state.contentToViewport(Pt(c.left, c.top))
        val br = state.contentToViewport(Pt(c.right, c.bottom))
        val marks = Rect(tl.x, tl.y, br.x - tl.x, br.y - tl.y)
        if (m.note == null) return marks
        return noteIcons.iconOf(pageIndex, m)?.let { marks.union(noteIcons.bounds(it)) } ?: marks
    }

    fun dismissMarkupMenu() {
        markupMenu = null
    }

    /** A markup's note shown by a tap: the markup on note page [page], and where it and the view stood then, in px. */
    class NotePeek(val page: Int, val markup: TextMarkup, val openedAt: Rect, val viewW: Int, val viewH: Int)

    /** The note on show, or null. */
    var notePeek by mutableStateOf<NotePeek?>(null)
        private set

    /** Bumped as the view moves, so the note's window moves with its markup. */
    var notePeekTick by mutableStateOf(0)
        private set

    /** The note window's size in px as last laid out; null until it is. */
    private var notePeekSize: Pair<Int, Int>? = null

    fun notePeekLaidOut(w: Int, h: Int) {
        notePeekSize = w to h
    }

    /**
     * Where the note's window goes in viewport px, [w] by [h]: above its markup and icon as the menu
     * goes (below when there was no room above), centred on it but on screen, as it opened; from then
     * on it moves with the markup. Null when the markup is not laid out.
     */
    fun notePeekRect(w: Int, h: Int): Rect? {
        val peek = notePeek ?: return null
        val now = markupAnchor(peek.page, peek.markup) ?: return null
        val open = peek.openedAt
        val gap = NOTE_PEEK_GAP_DP * state.devicePxPerDp
        val margin = NOTE_PEEK_MARGIN_DP * state.devicePxPerDp
        val above = open.top - gap - h >= margin
        val x = (open.centerX - w / 2.0).coerceIn(margin, maxOf(margin, peek.viewW - w - margin))
        val y = (if (above) open.top - gap - h else open.bottom + gap).coerceIn(margin, maxOf(margin, peek.viewH - h - margin))
        val dy = if (above) now.top - open.top else now.bottom - open.bottom
        return Rect(x + now.centerX - open.centerX, y + dy, w.toDouble(), h.toDouble())
    }

    /** Keeps the note's window with its markup as the view moves; it goes with the markup, or once out of view. */
    private fun followNotePeek() {
        val peek = notePeek ?: return
        val page = state.document.pages.getOrNull(peek.page)
        if (page == null || page.markups.none { it === peek.markup } || peek.page !in state.drawablePageRange()) {
            notePeek = null
            return
        }
        notePeekTick++
        val (w, h) = notePeekSize ?: return
        val r = notePeekRect(w, h)
        if (r == null || !r.intersects(Rect(0.0, 0.0, state.viewportW.toDouble(), state.viewportH.toDouble()))) notePeek = null
    }

    /** A tap anywhere at viewport [at]: the note on show goes unless the tap is on its markup. */
    private fun tapClosesNotePeek(at: Pt): Boolean {
        val peek = notePeek ?: return false
        if (markupHit(at)?.markup !== peek.markup) {
            notePeek = null
            return true
        }
        return false
    }

    /** Puts [after] in the menu markup's place as one undo step, and closes the menu. */
    private fun replaceMenuMarkup(after: (TextMarkup) -> TextMarkup) {
        val menu = markupMenu ?: markupNote ?: return
        markupMenu = null
        val page = state.document.pages.getOrNull(menu.page) ?: return
        if (page.markups.none { it === menu.markup }) return
        applyMarkupEdit(ReplaceMarkup(page, menu.markup, after(menu.markup)))
    }

    /** Recolours the menu's markup; the toolbar's colour stays as it is. */
    fun recolorMarkup(color: Rgba) = replaceMenuMarkup { it.copy(color = color.withAlpha(255), modified = System.currentTimeMillis()) }

    fun retypeMarkup(type: MarkupType) = replaceMenuMarkup { it.copy(type = type, modified = System.currentTimeMillis()) }

    fun deleteMarkup() {
        val menu = markupMenu ?: return
        markupMenu = null
        val page = state.document.pages.getOrNull(menu.page) ?: return
        if (page.markups.none { it === menu.markup }) return
        applyMarkupEdit(RemoveMarkup(page, menu.markup))
    }

    /** Copies the text the menu's markup marks, as it was when marked. */
    fun copyMarkupText() {
        val menu = markupMenu ?: return
        markupMenu = null
        val cm = appContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        com.xnotes.platform.SystemClipboard.putText(cm, appContext.getString(R.string.copy), menu.markup.text)
    }

    fun openMarkupLink() {
        val open = markupMenu?.openLink ?: return
        markupMenu = null
        open()
    }

    /** Opens the menu markup's note to read or write. */
    fun editMarkupNote() {
        markupNote = markupMenu ?: return
        markupMenu = null
    }

    /** Keeps [text] as the note being written (none when blank) and closes it. */
    fun saveMarkupNote(text: String) {
        val note = text.replace("\r\n", "\n").takeIf { it.isNotBlank() }
        if (note != markupNote?.markup?.note) replaceMenuMarkup { it.copy(note = note, modified = System.currentTimeMillis()) }
        markupNote = null
    }

    fun dismissMarkupNote() {
        markupNote = null
    }

    /** The PDF text of note [pages], read where the cache let it go, handed to [then] on the main thread once all is in. */
    private fun readPdfTexts(pages: IntRange, then: (Map<Int, com.xnotes.core.pdf.PageText>) -> Unit) {
        val got = HashMap<Int, com.xnotes.core.pdf.PageText>()
        val missing = ArrayList<Int>()
        for (p in pages) {
            val t = pdfTexts.peek(p)
            if (t != null) got[p] = t else if (state.document.pages.getOrNull(p)?.pdfPage != null) missing += p
        }
        if (missing.isEmpty()) return then(got)
        var left = missing.size
        for (p in missing) {
            pdfTexts.request(p) { t ->
                if (t != null) got[p] = t
                if (--left == 0) then(got)
            }
        }
    }

    private val searchTints = com.xnotes.canvas.SearchTints(
        state, pdfTexts, frame = { publishedFlow?.frame }, onViewChanged = { refreshView() }, requestRender = { onRender() },
    ).also { controller.searchTints = it }

    private val markupOverlay = com.xnotes.canvas.MarkupOverlay(state) { pdfPageFilter() }.also {
        controller.markupOverlay = it
        controller.pdfFilter = { pdfPageFilter() }
    }

    private val linkOverlay = com.xnotes.canvas.LinkOverlay(state) { notePage -> linkBoxes(notePage) }.also { controller.linkOverlay = it }

    /** Where each in-note link jump came from, oldest first: shared by self note-link buttons,
     *  PDF link annotations and clickable links to coordinates in this note. [goBackPdfLink]
     *  pops one at a time; [forgetPdfLinkHistory] drops them all. */
    var pdfLinkBackStack by mutableStateOf<List<com.xnotes.canvas.CanvasState.ViewSnapshot>>(emptyList())
        private set

    /** A link jump can be undone while anything is on the shared [pdfLinkBackStack]. */
    val canGoBackPdfLink: Boolean get() = pdfLinkBackStack.isNotEmpty()

    /** Return to the view before the last in-note link jump (one jump per press, back to the start). */
    fun goBackPdfLink() {
        if (pdfLinkBackStack.isEmpty()) return
        val top = pdfLinkBackStack.last()
        pdfLinkBackStack = pdfLinkBackStack.dropLast(1)
        state.restoreView(top)
        afterView()
    }

    /** Dismiss the link buttons and forget every view saved by in-note link jumps. */
    fun forgetPdfLinkHistory() {
        if (pdfLinkBackStack.isNotEmpty()) pdfLinkBackStack = emptyList()
    }

    /** Remember the current view before following any in-note link (note button, PDF or clickable). */
    private fun pushLinkBack() {
        pdfLinkBackStack = (pdfLinkBackStack + state.snapshotView()).takeLast(MAX_LINK_BACK_STACK)
    }

    /** Follow an in-note page destination, remembering the view it was tapped from. */
    private fun jumpToPageFromLink(pageIndex: Int) {
        if (pageIndex !in state.document.pages.indices) return
        pushLinkBack()
        goToPage(pageIndex)
    }

    /**
     * Note page [notePage]'s PDF link boxes in page space, or null when its links are not held
     * yet ([warmVisibleLinks] parses them off-thread, then the view repaints and they draw).
     */
    private fun linkBoxes(notePage: Int): List<com.xnotes.core.geometry.Rect>? {
        val src = pdfSource ?: return null
        val page = state.document.pages.getOrNull(notePage) ?: return null
        val pdfIdx = page.pdfKey ?: return null
        val links = src.cachedLinks(pdfIdx) ?: return null
        if (links.isEmpty()) return null
        val s = state.document.dpi / 72.0
        return links.map { l ->
            com.xnotes.core.geometry.Rect(
                l.rect.left * s, l.rect.top * s,
                (l.rect.right - l.rect.left) * s, (l.rect.bottom - l.rect.top) * s,
            )
        }
    }

    private val noteIcons = com.xnotes.canvas.NoteIcons(state).also { controller.noteIcons = it }

    /** Viewport bounds the PDF text selection's menu anchors to, or null when it is hidden. */
    var pdfTextMenu by mutableStateOf<Rect?>(null)
        private set

    /** Whether a pointer is on the canvas; the PDF text menu waits for none before it shows again. */
    private var canvasTouched = false

    private val showPdfTextMenu = Runnable {
        if (!canvasTouched && pdfText.selection != null) pdfTextMenu = pdfText.menuAnchor()
    }

    /** Hides the PDF text menu while the view moves under it, showing it again once it settles. */
    private fun settlePdfTextMenu() {
        if (pdfText.selection == null) return
        pdfTextMenu = null
        view.removeCallbacks(showPdfTextMenu)
        view.postDelayed(showPdfTextMenu, PDF_TEXT_MENU_SETTLE_MS)
    }

    fun dismissPdfTextMenu() {
        pdfTextMenu = null
    }

    /**
     * Hands the PDF text selection to [use] on the main thread, as copied (see [TextSelection.text]).
     * Pages whose text the cache let go are read again off the main thread first.
     */
    private fun withPdfSelectionText(use: (String) -> Unit) {
        val sel = pdfText.selection ?: return
        val src = pdfSource ?: return
        val pdfPages = (sel.start.page..sel.end.page).associateWith { state.document.pages.getOrNull(it)?.pdfKey }
        if (pdfPages.values.all { it == null || src.text.peek(it) != null }) {
            use(sel.text { page -> pdfPages[page]?.let { src.text.peek(it) } })
            return
        }
        autosaveScope.launch {
            val text = withContext(Dispatchers.IO) { sel.text { page -> pdfPages[page]?.let { src.text.get(it) } } }
            if (pdfSource === src) use(text)
        }
    }

    /** Copies the PDF text selection, raw: the PDF's own order, line breaks and hyphens. */
    fun copyPdfText() {
        withPdfSelectionText { text ->
            val cm = appContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                as? android.content.ClipboardManager ?: return@withPdfSelectionText
            runCatching { com.xnotes.platform.SystemClipboard.putText(cm, "xnotes text", text) }
        }
        pdfText.clear()
    }

    /** The apps that act on selected text ("Translate", "Search" and the like): label and activity. */
    fun pdfTextActions(): List<Pair<String, android.content.ComponentName>> {
        val pm = appContext.packageManager
        val query = android.content.Intent(android.content.Intent.ACTION_PROCESS_TEXT).setType("text/plain")
        val found = if (android.os.Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(query, android.content.pm.PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(query, 0)
        }
        return found.map { it.loadLabel(pm).toString() to android.content.ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
    }

    /** Hands the PDF text selection to [app] read-only, as a read-only text field would. */
    fun processPdfText(app: android.content.ComponentName) {
        withPdfSelectionText { text ->
            val intent = android.content.Intent(android.content.Intent.ACTION_PROCESS_TEXT)
                .setType("text/plain")
                .setComponent(app)
                .putExtra(android.content.Intent.EXTRA_PROCESS_TEXT, text.take(PROCESS_TEXT_MAX))
                .putExtra(android.content.Intent.EXTRA_PROCESS_TEXT_READONLY, true)
            runCatching { viewContext.startActivity(intent) }
        }
        pdfText.clear()
    }

    /** The clipboard's text content, or null. */
    private fun clipboardText(): String? {
        val cm = appContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as? android.content.ClipboardManager ?: return null
        val clip = cm.primaryClip?.takeIf { it.itemCount > 0 } ?: return null
        return clip.getItemAt(0).coerceToText(appContext)?.toString()?.takeIf { it.isNotEmpty() }
    }

    fun clipboardHasText(): Boolean = clipboardText() != null

    /** Viewport bounds the flow-editing action bar anchors to, or null when closed. */
    var flowContextMenu by mutableStateOf<Rect?>(null)
        private set

    fun dismissFlowContextMenu() {
        flowContextMenu = null
    }

    /** The flow selection's viewport bounds (the caret's rect when collapsed). */
    private fun flowMenuAnchor(fallback: Pt): Rect {
        val sel = flowText.selection.normalized()
        val surface = flowText.surface
        val rects = surface.frame?.let { f ->
            val local = if (sel.collapsed) listOfNotNull(f.caretRect(sel.end)) else f.selectionRects(sel)
            local.mapNotNull { (pi, r) -> surface.toContent(pi, r) }
        }.orEmpty()
        if (rects.isEmpty()) return Rect(fallback.x, fallback.y, 0.0, 0.0)
        val tl = state.contentToViewport(Pt(rects.minOf { it.left }, rects.minOf { it.top }))
        val br = state.contentToViewport(Pt(rects.maxOf { it.right }, rects.maxOf { it.bottom }))
        return Rect(tl.x, tl.y, br.x - tl.x, br.y - tl.y)
    }

    /**
     * Insert locally dictated plain text into whichever text edit is active: the note's Markdown
     * flow (including a rich text box) or an open label/sticky/table-cell field. Returns false when
     * no text field is being edited.
     */
    override fun insertDictatedText(text: String): Boolean {
        val core = text.trim()
        if (core.isEmpty()) return false
        if (flowText.active) {
            val sel = flowText.selection.normalized()
            val flow = flowText.surface.flow
            val plain = flow.plainText()
            val startOff = flow.globalOffset(sel.start).coerceIn(0, plain.length)
            val endOff = flow.globalOffset(sel.end).coerceIn(startOff, plain.length)
            val prefix = plain.substring(0, startOff)
            val suffix = plain.substring(endOff)
            val piece = com.xnotes.core.speech.WhisperText.dictatedText(prefix, suffix, core)
            if (piece.isNotEmpty()) flowText.replaceExternal(flowText.selection, piece)
            return true
        }
        if (controller.isEditingText) {
            val field = controller.editingField() ?: return false
            val next = field.text + com.xnotes.core.speech.WhisperText.dictatedText(field.text, "", core)
            controller.updateEditingText(next)
            editingField = controller.editingField()
            refreshTextBar()
            return true
        }
        return false
    }

    /** Paste the clipboard's text verbatim at the flow caret. */
    fun pastePlainAtCaret() {
        if (!flowText.active) return
        val text = clipboardText() ?: return
        flowText.replaceExternal(flowText.selection, text)
    }

    /** Parse the clipboard's text as markdown and paste it at the caret's font size. */
    fun pasteMarkdownAtCaret() {
        if (flowText.box != null) return pastePlainAtCaret() // tables, code and quotes have no place in a box
        if (!flowText.active) return
        val text = clipboardText() ?: return
        val caretSize = flowCaretStyle().sizePt
        val paras = com.xnotes.core.text.MarkdownParser.parse(text, newTableDefaults.style, toolbarInk())
        if (caretSize != null) {
            for (p in paras) {
                if (p.headingLevel > 0) continue // its level sizes it
                for (run in p.runs) {
                    if (run.style.sizePt == null) run.style = run.style.copy(sizePt = caretSize)
                }
            }
        }
        // Pasted tables arrive with their text, so their columns can be fitted up front.
        val frame = publishedFlow?.frame
        val page = frame?.caretRect(flowText.selection.end)?.first ?: 0
        frame?.pages?.getOrNull(page)?.contentRect?.w?.let { width ->
            val cells = CellIndex(paras)
            for (b in cells.tables) {
                b.table.widths = flowLayout.fitColumns(state.document.flow, b.grid(paras), b.table.style, width)
            }
        }
        insertFlowParagraphs(paras)
    }

    /** Paste the clipboard's text as a code block, at the caret's font size. */
    fun pasteAsCodeAtCaret() {
        if (flowText.box != null) return pastePlainAtCaret()
        if (!flowText.active) return
        val text = clipboardText() ?: return
        val lang = settings.prefs.defaultCodeLanguage.takeIf { it != "plain" } ?: ""
        val style = CharStyle(sizePt = flowCaretStyle().sizePt)
        insertFlowParagraphs(
            text.split('\n').map { line ->
                Paragraph(
                    if (line.isEmpty()) mutableListOf() else mutableListOf(com.xnotes.core.text.Run(line, style)),
                    codeLang = lang,
                )
            },
        )
    }

    /**
     * Splice ready-made paragraphs at the caret as one undo step (rich paste). Inside a
     * table cell they join the cell as plain rich text (a pasted table flattens); in body
     * text any pasted table gets the empty lines it needs around it.
     */
    private fun insertFlowParagraphs(input: List<Paragraph>) {
        if (input.isEmpty()) return
        flowText.flushBurst()
        val flow = state.document.flow
        val ed = FlowEditor(flow)
        val cmds = mutableListOf<Command>()
        val sel = flowText.selection.normalized()
        var p = sel.start
        if (!sel.collapsed) {
            val (c, np) = ed.replaceRange(sel, "")
            c?.let(cmds::add)
            p = np
        }
        val caretPara = flow.paragraphs.getOrNull(p.para)
        val cellTable = caretPara?.table
        var paras: List<Paragraph> = if (cellTable == null) input else input.onEach {
            it.table = cellTable
            it.cellStart = false
            it.list = ListKind.NONE
            it.checked = false
            it.codeLang = null
            it.indent = 0
            it.rule = false
            it.breakBefore = false
            it.listStart = null
            it.quote = null
        }
        val lastIndex: Int
        when {
            caretPara == null -> {
                paras = withTableSeparators(paras, null, null)
                cmds.add(ed.insertParagraphs(0, paras))
                lastIndex = paras.size - 1
            }
            cellTable != null && caretPara.length == 0 -> {
                paras.first().cellStart = caretPara.cellStart
                cmds.add(ed.replaceParagraphs(p.para, 1, paras))
                lastIndex = p.para + paras.size - 1
            }
            caretPara.length == 0 && caretPara.isDefaultStyle() -> {
                // Pasting on an empty plain line replaces it, so no stray blank stays above.
                paras = withTableSeparators(paras, flow.paragraphs.getOrNull(p.para - 1), flow.paragraphs.getOrNull(p.para + 1))
                cmds.add(ed.replaceParagraphs(p.para, 1, paras))
                lastIndex = p.para + paras.size - 1
            }
            else -> {
                val (c2, _) = ed.replaceRange(FlowRange.caret(p), "\n")
                c2?.let(cmds::add)
                paras = withTableSeparators(paras, flow.paragraphs.getOrNull(p.para), flow.paragraphs.getOrNull(p.para + 1))
                cmds.add(ed.insertParagraphs(p.para + 1, paras))
                lastIndex = p.para + paras.size
            }
        }
        val cmd = if (cmds.size == 1) cmds[0] else CompositeCommand(cmds)
        val caretTo = FlowPos(lastIndex, flow.paragraphs.getOrNull(lastIndex)?.length ?: 0)
        flowText.commitEdit(cmd, caretTo)
    }

    /**
     * A flow mutation landed. While the session is live the flow is lifted out of the
     * caches, so keystrokes only republish the layout snapshot and repaint; everything
     * else (checkbox taps, menu pastes, session-less edits) takes the full invalidate +
     * refresh path so the baked layer and chrome follow.
     */
    private fun onFlowChanged(live: Boolean) {
        tableMenu = null
        state.document.dirty = true
        republishFlow(invalidate = !live)
        if (live) onRender() else refreshContent()
    }

    /** A burst landed. */
    private fun onFlowFlushed() {
        refreshContent()
    }

    private fun onFlowSessionChanged(active: Boolean) {
        flowEditingActive = active
        deadKeys.clear()
        if (active) {
            flowInput.startSession()
        } else {
            flowContextMenu = null
            setMathKeyboard(false)
            flowInput.endSession()
            // A session ended from outside (Escape) while a box was being typed in ends that typing too.
            if (controller.editingItem != null) controller.commitTextEdit(select = true)
            refreshContent()
        }
        onRender()
    }

    /**
     * A repaint was asked for. While the front buffer owns the stroke under the pen with
     * auto-refresh active, skip window invalidations so the UI/RenderThread don't compete with
     * the GL pad. Fall back to waking the container only if auto-refresh is not active.
     */
    private fun onRender() {
        if (controller.frontInk?.live == true) {
            if (!pad.frontBuffered) surfaces.postInvalidateOnAnimation()
        } else {
            view.requestRender()
        }
    }

    /** Formulas set off the main thread landing: a box moves the layout, a raster only repaints. */
    private val mathLanded = com.xnotes.platform.MathRendering.Listener { sized, idle -> onMathLanded(sized, idle) }

    /** Set when a side-panel thumbnail stood in for a formula, so they render again once it lands. */
    @Volatile private var thumbsAwaitMath = false

    val externalDrop: com.xnotes.platform.ExternalDrop.Receiver

    init {
        externalDrop = com.xnotes.platform.ExternalDrop.create(
            surfaces, autosaveScope, viewContext, ::prepareExternalDrop,
            onFailure = { message = appContext.getString(R.string.err_drop_content) },
            indicatorColor = { palette.accent.toArgb() },
        )
        com.xnotes.platform.MathRendering.addListener(mathLanded)
        if (pane == Pane.PRIMARY) reloadTemplateLibrary()
        view.input = { ev ->
            // Any fresh canvas touch quietly retires the flow action bar and still does its job.
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    flowContextMenu = null
                    tableMenu = null
                    pdfTextMenu = null
                    markupMenu = null
                    canvasTouched = true
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    canvasTouched = false
                    settlePdfTextMenu()
                }
            }
            controller.onTouch(ev)
        }
        // BOOX e-ink: skip SDK probing entirely on non-Onyx devices.
        val isOnyxDevice = android.os.Build.MANUFACTURER.equals("onyx", ignoreCase = true) ||
            android.os.Build.BRAND.equals("onyx", ignoreCase = true)
        onyxPen = if (isOnyxDevice) com.xnotes.canvas.OnyxPenSession.attach(view, controller) else null
        // Lazy Jetpack front-buffered fallback: only created and added to [surfaces] if the
        // primary GL front-buffer pad is unavailable, avoiding an idle SurfaceView layer.
        var jetpackInk: com.xnotes.gl.JetpackWetPad? = null
        var jetpackTried = false
        controller.jetpackWetProvider = {
            if (!jetpackTried) {
                jetpackTried = true
                jetpackInk = runCatching {
                    if (android.os.Build.VERSION.SDK_INT < 29) null
                    else com.xnotes.gl.JetpackWetPad(view).also { j ->
                        surfaces.addView(j.view, android.widget.FrameLayout.LayoutParams(-1, -1))
                    }
                }.getOrNull()
            }
            jetpackInk
        }
        controller.onLiveStrokeSettled = {
            val j = jetpackInk
            if (j != null && j.isShowing) view.publishThen { j.settle() }
        }
        surfaces.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) {
                var ctx: Context? = viewContext
                while (ctx is android.content.ContextWrapper) {
                    if (ctx is android.app.Activity) {
                        val w = ctx.window
                        if (android.os.Build.VERSION.SDK_INT >= 34) {
                            w.setFrameRateBoostOnTouchEnabled(true)
                        }
                        if (android.os.Build.VERSION.SDK_INT >= 30 && view.debugOverlay.enabled) {
                            w.setPreferMinimalPostProcessing(true)
                        }
                        break
                    }
                    ctx = ctx.baseContext
                }
            }
            override fun onViewDetachedFromWindow(v: android.view.View) { jetpackInk?.release() }
        })
        view.onTwoFingerTap = { dispatchTapGesture(preferences.twoFingerTap) }
        view.onThreeFingerTap = { dispatchTapGesture(preferences.threeFingerTap) }
        view.sideButton.onClick = { at -> dispatchTapGesture(preferences.stylusButtonTap, at) }
        view.sideButton.touchClosesMenu = { penMenu.takesTouch() }
        view.onFourFingerTap = { dispatchTapGesture(preferences.fourFingerTap) }
        view.hover = { controller.onHover(it) }
        view.genericMotion = { controller.onGenericMotion(it) }
        view.drawOverlay = { renderer, _ -> controller.drawOverlay(renderer) }
        controller.frontInk = com.xnotes.canvas.FrontInk(state, view, pad)
        view.frontBufferingActive = { controller.frontInk?.isPadAvailable() == true }
        pad.onSurfaceLost = { controller.frontInk?.surfaceLost() }
        view.debugOverlay.frontHud = { controller.frontInk?.hud }
        view.debugOverlay.steadyHud = { controller.steadyReadout.lines() }
        controller.measureSteadying = { view.debugOverlay.enabled }
        view.debugOverlay.autoScrollHud = { if (autoScrollOn) autoScroll.secondsToEnd() else null }
        view.debugOverlay.tabsHud = { tabsHud() }
        view.afterLayout = { refreshView() }
        view.onScrollbarScrolled = { refreshView() }
        // The canvas starts at built-in defaults; push any non-default global View settings
        // (mode/rotation/scroll direction/scrollbar) into it before the first document lands.
        onViewSettingsChanged(com.xnotes.canvas.ViewSettings(), viewSettings)
        view.onKey = { e -> e.action == android.view.KeyEvent.ACTION_DOWN && handleKeyDown(e) }
        controller.clipboardHasImage = { clipboardImageUri() != null }
        controller.onMarkupTap = { at, withLink -> tapMarkup(at, withLink) }
        controller.onTap = { at -> tapClosesNotePeek(at) }
        controller.onItemLinkTap = onItemLinkTap@{ pageIndex, pageLocal ->
            val page = state.document.pages.getOrNull(pageIndex) ?: return@onItemLinkTap false
            // A note link wins over everything under the same point: follow it.
            page.items.lastOrNull { state.document.layers.open(it) && it.omittedBy == 0 && it is com.xnotes.core.model.NoteLinkItem && it.contains(pageLocal) }
                ?.let { (it as com.xnotes.core.model.NoteLinkItem).also { link -> followNoteLink(link) }; return@onItemLinkTap true }
            // A canvas item with a hyperlink wins over everything under the same point (it sits on top).
            page.items.lastOrNull { state.document.layers.open(it) && it.omittedBy == 0 && it.link != null && it.contains(pageLocal) }
                ?.link?.let { openUrl(it); return@onItemLinkTap true }
            // A hyperlink in the flow text body (under any items, over a PDF's own links).
            val pf = publishedFlow ?: return@onItemLinkTap false
            val fi = pf.indexOf[page] ?: return@onItemLinkTap false
            pf.frame.linkAt(fi, pageLocal)?.let { openUrl(it); return@onItemLinkTap true }
            false
        }
        controller.onBareTap = { onCanvasTap?.invoke() }
        controller.onBookmarkCorner = { toggleBookmark(it) }
        controller.onUserDraggedView = { onCanvasDrag?.invoke() }
        controller.onAudioTap = { pageIndex, local -> tapAudio(pageIndex, local) }
        controller.onMathAnimTap = { pageIndex, local -> tapMathAnim(pageIndex, local) }
        controller.onStickyEditText = { item, _ ->
            requestStickyEdit(item)
            true
        }
        controller.onStickyColorDot = { item, _, anchor ->
            requestStickyColor(item, anchor, onCanvas = false)
        }
        controller.onMathInstanceTap = { item, _ ->
            openMathInstance(item)
            true
        }
        controller.onUserMovedView = { AudioPlayback.userMoved(this) }
        // Whatever is added while this note records takes the recording's moment.
        history.onPush = { command ->
            AudioRecording.stamp(this, command.added())
            reindexLinksIfNeeded(command)
            clearStaleMathInstanceTargets()
        }
        controller.onLinkTap = onLinkTap@{ pageIndex, pageLocal ->
            flowLinkAt(pageIndex, pageLocal)?.let {
                openUrl(it)
                return@onLinkTap true
            }
            val src = pdfSource ?: return@onLinkTap false
            val page = state.document.pages.getOrNull(pageIndex) ?: return@onLinkTap false
            val pdfIdx = page.pdfKey ?: return@onLinkTap false
            if (page.width <= 0.0 || page.height <= 0.0) return@onLinkTap false
            // Links lie on the page as it was before room was inserted, and room holds none.
            val at = page.sourcePoint(pageLocal) ?: return@onLinkTap false
            // Into PDF points, at the same dpi/72 the page renders with.
            val ptPerPx = 72.0 / state.document.dpi
            val x = (at.x * ptPerPx).toFloat()
            val y = (at.y * ptPerPx).toFloat()
            val slop = (AUTO_LINK_SLOP_DP * state.devicePxPerDp / state.zoom * ptPerPx).toFloat()
            if (src.hasLinks(pdfIdx)) {
                val link = src.linkAt(pdfIdx, x, y) ?: return@onLinkTap openAutoLink(src, pdfIdx, x, y, slop)
                followLink(link)
                true
            } else {
                // Not parsed yet: parse off the main thread, then open on the main thread. The tap
                // is not blocked or consumed; on the first tap of a page the link opens a moment later.
                src.requestLinks(pdfIdx) {
                    view.post {
                        if (pdfSource !== src) return@post
                        val link = src.linkAt(pdfIdx, x, y)
                        if (link != null) followLink(link) else openAutoLink(src, pdfIdx, x, y, slop)
                    }
                }
                false
            }
        }
        maybeAutoEnableFingerDraw()
        applySettings()
        rebuildPdfSource()
    }

    // --- audio ---

    /** The page that last held a pill the player asked about: the player asks about one pill, ten times a second. */
    private var audioPage: Page? = null

    private fun pageOfAudio(item: com.xnotes.core.model.AudioItem): Page? {
        audioPage?.takeIf { p -> p.items.any { it === item } }?.let { return it }
        return state.document.pages.firstOrNull { p -> p.items.any { it === item } }.also { audioPage = it }
    }

    override fun audioRepaint(item: com.xnotes.core.model.AudioItem) {
        val page = pageOfAudio(item) ?: return
        if (!state.repairRegion(page, item.paintBounds())) state.invalidatePage(page)
        view.requestRender()
    }

    override fun holdsAudio(item: com.xnotes.core.model.AudioItem): Boolean = pageOfAudio(item) != null

    override fun audioPositionKey(rid: Int): String? {
        // Recording positions for a note in an encrypted folder stay in RAM only, never in audio_positions.
        if (openVaultId != null) return null
        return state.document.path?.let { "${documentKey(it)}#$rid" }
    }

    override fun audioFailed() {
        message = appContext.getString(R.string.err_audio_unplayable)
    }

    override fun audioBusy() {
        message = appContext.getString(R.string.audio_off_while_recording)
    }

    /** Start recording in this pane, on the canvas when one is open; the microphone is already granted. */
    fun startRecording() {
        if (canvasOpen) AudioRecording.start(infinite) else AudioRecording.start(this)
    }

    // --- local transcription of stored recordings ---

    private fun transcriptKey(item: com.xnotes.core.model.AudioItem): String =
        "${item.audio.file.absolutePath}#${item.rid}"

    override fun transcribeAudio(item: com.xnotes.core.model.AudioItem) {
        openAudioTranscript(item)
    }

    override fun transcribeSelectedAudio() {
        selectedAudio()?.let { openAudioTranscript(it) }
    }

    /** Open the floating transcript pane for [item]; reuse a cached transcript or start local inference. */
    fun openAudioTranscript(item: com.xnotes.core.model.AudioItem) {
        transcriptJob?.cancel()
        transcriptJob = null
        transcriptItem = item
        transcriptOpen = true
        transcriptError = null
        val cached = transcriptCache[transcriptKey(item)]
        if (cached != null) {
            transcriptText = cached
            transcriptStatus = TranscriptStatus.READY
            return
        }
        transcriptText = ""
        com.xnotes.platform.SpeechModel.refresh(appContext)
        if (!com.xnotes.platform.SpeechModel.installed(appContext)) {
            transcriptStatus = TranscriptStatus.NEEDS_MODEL
            return
        }
        startAudioTranscript(item)
    }

    /** Start (or restart) local, offline transcription of the recording behind [item]. */
    private fun startAudioTranscript(item: com.xnotes.core.model.AudioItem) {
        transcriptJob?.cancel()
        val file = item.audio.file
        transcriptItem = item
        transcriptText = ""
        transcriptError = null
        transcriptStatus = TranscriptStatus.TRANSCRIBING
        lateinit var launched: kotlinx.coroutines.Job
        launched = transcriptScope.launch {
            val self = coroutineContext[kotlinx.coroutines.Job]
            try {
                val text = withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.xnotes.platform.LocalWhisper.transcribeAudioFile(appContext, file) { self?.isActive != true }
                }
                if (transcriptItem === item) {
                    transcriptText = text
                    transcriptStatus = TranscriptStatus.READY
                    transcriptError = null
                    transcriptCache[transcriptKey(item)] = text
                    if (transcriptCache.size > 16) {
                        val oldest = transcriptCache.keys.firstOrNull()
                        if (oldest != null) transcriptCache.remove(oldest)
                    }
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (e: Throwable) {
                if (transcriptItem === item && self?.isActive == true) {
                    if (!com.xnotes.platform.SpeechModel.installed(appContext)) {
                        transcriptStatus = TranscriptStatus.NEEDS_MODEL
                    } else {
                        transcriptStatus = TranscriptStatus.FAILED
                        transcriptError = appContext.getString(R.string.transcript_failed)
                    }
                }
            } finally {
                if (transcriptJob === self) transcriptJob = null
            }
        }
        transcriptJob = launched
    }

    /** Retry transcription for the recording in the open transcript pane. */
    fun retryTranscript() {
        val item = transcriptItem ?: return
        transcriptCache.remove(transcriptKey(item))
        transcriptError = null
        com.xnotes.platform.SpeechModel.refresh(appContext)
        if (!com.xnotes.platform.SpeechModel.installed(appContext)) {
            transcriptStatus = TranscriptStatus.NEEDS_MODEL
            return
        }
        startAudioTranscript(item)
    }

    /** Called when the optional on-device speech model finishes downloading while a pane waits for it. */
    fun onSpeechModelInstalled() {
        if (transcriptOpen && transcriptStatus == TranscriptStatus.NEEDS_MODEL) {
            transcriptItem?.let { startAudioTranscript(it) }
        }
    }

    /** Close the floating transcript pane and stop any inference still running for it. */
    fun closeTranscript() {
        transcriptJob?.cancel()
        transcriptJob = null
        if (transcriptOpen || transcriptItem != null) {
            transcriptOpen = false
            transcriptItem = null
            transcriptText = ""
            transcriptError = null
            transcriptStatus = TranscriptStatus.NEEDS_MODEL
        }
    }

    /** Place the active transcript into the current note/canvas as Markdown. */
    fun placeTranscriptInCanvas(): Boolean {
        val text = transcriptText
        if (text.isBlank()) return false
        return placeMarkdownAsNewPages(text)
    }

    override fun freshRecordingId(): Int = com.xnotes.core.audio.RecordingIds.next(state.document.pages.flatMap { it.items })

    override fun placeRecording(audio: com.xnotes.core.model.AudioData, name: String, rid: Int) = placeAudio(audio, name, rid)

    override fun recordingMoved(item: com.xnotes.core.model.AudioItem, audio: com.xnotes.core.model.AudioData) {
        if (pageOfAudio(item) == null) return
        item.audio = audio
        state.document.dirty = true
        audioRepaint(item)
        refreshContent()
    }

    override val recordingKey: String get() = state.document.path?.let { "note|${documentKey(it)}" } ?: "note-session|$pane"

    /**
     * Place recordings a crash left behind for the note now open, once it is laid out, so they land
     * where the view is. [fromSession]: this is the session the app came back to, which a recording
     * in an unsaved note can only be found by.
     */
    private fun recoverRecordings(fromSession: Boolean, tries: Int = 0) {
        view.postDelayed({
            if (!state.didInitialFit || state.viewportW <= 0) {
                if (tries < 40) recoverRecordings(fromSession, tries + 1)
                return@postDelayed
            }
            val keys = listOfNotNull(state.document.path?.let { "note|${documentKey(it)}" }, "note-session|$pane".takeIf { fromSession })
            AudioRecording.recover(this, keys)
        }, 250L)
    }

    override fun recordingMessage(text: String, action: Pair<String, () -> Unit>?) = say(text, action)

    override val recordingDir: java.io.File get() = imageDir

    override val recordingTitle: String get() = title

    /**
     * A finger tap on a pill plays it (see [AudioPlayback.tap]); during playback a tap on ink written
     * during that recording plays from a little before it. Anything else is left to links and markups.
     */
    /** Reopens a Math Studio animation when its play badge is tapped. */
    var onMathAnimSpec: ((MathAnimSpec) -> Unit)? = null
        set(value) {
            field = value
            infiniteOrNull?.onMathAnimSpec = value
        }

    private fun tapMathAnim(pageIndex: Int, local: com.xnotes.core.geometry.Pt): Boolean {
        val page = state.document.pages.getOrNull(pageIndex) ?: return false
        val item = page.items.lastOrNull { state.document.layers.open(it) && it.omittedBy == 0 && it is com.xnotes.core.model.ImageItem && it.contains(local) } as? com.xnotes.core.model.ImageItem
            ?: return false
        if (!com.xnotes.platform.MathAnimPng.hasSpec(item.image.file.path)) return false
        val pxPerUnit = state.devicePxPerDp * state.zoom
        val lx = local.x - item.rect.left; val ly = local.y - item.rect.top
        if (!com.xnotes.platform.MathAnimPng.hitsBadge(item.rect.w, item.rect.h, pxPerUnit, lx, ly)) return false
        val spec = com.xnotes.platform.MathAnimPng.readSpec(item.image.file)
            ?.let { MathAnimSpec.parse(it) } ?: return false
        onMathAnimSpec?.invoke(spec)
        return onMathAnimSpec != null
    }

    private fun tapAudio(pageIndex: Int, local: com.xnotes.core.geometry.Pt): Boolean {
        val page = state.document.pages.getOrNull(pageIndex) ?: return false
        val item = page.items.lastOrNull { state.document.layers.shows(it) && it.omittedBy == 0 && it is com.xnotes.core.model.AudioItem && it.contains(local) } as? com.xnotes.core.model.AudioItem
        if (item != null) {
            AudioPlayback.tap(this, item, local)
            return true
        }
        val s = AudioPlayback.session?.takeIf { it.owner === this } ?: return false
        val reach = INK_TAP_DP * state.devicePxPerDp / state.zoom
        val ink = page.items.lastOrNull { state.document.layers.shows(it) && it.omittedBy == 0 && it.sync?.rid == s.item.rid && (it.contains(local) || it.intersectsCircle(local.x, local.y, reach)) }
            ?: return false
        AudioPlayback.playFromMoment(ink.sync!!.ms)
        return true
    }

    /** The playing recording's items in moment order, kept until the note changes. */
    private var syncIndex: com.xnotes.core.audio.SyncIndex<Page>? = null
    private var syncIndexVersion = -1

    private fun syncIndexFor(rid: Int): com.xnotes.core.audio.SyncIndex<Page> {
        syncIndex?.takeIf { it.rid == rid && syncIndexVersion == contentVersion }?.let { return it }
        val items = state.document.pages.flatMap { p -> p.items.filter { it.sync?.rid == rid }.map { p to it } }
        return com.xnotes.core.audio.SyncIndex(rid, items).also {
            syncIndex = it
            syncIndexVersion = contentVersion
        }
    }

    override fun audioPlayhead(rid: Int?, from: Int, to: Int) {
        val prev = state.fade
        val next = rid?.let { com.xnotes.core.audio.InkFade(it, to) }
        state.fade = next
        if (prev == null && next == null) return
        if (prev == null || next == null || prev.rid != next.rid) {
            // The fade came, went or moved to another recording: the ink it faded or fades now paints
            // again, rebuilt behind the pages still showing, so nothing blinks.
            val regions = HashMap<Page, Rect>()
            for (page in state.document.pages) for (item in page.items) {
                if (prev?.fades(item) != true && next?.fades(item) != true) continue
                val b = item.paintBounds()
                regions[page] = regions[page]?.union(b) ?: b
            }
            state.refreshInkRegions(regions)
            view.requestRender()
            return
        }
        if (from == to) return
        // Only what the playhead passed changes, either way: repaint just where it lies.
        val crossed = syncIndexFor(next.rid).between(minOf(from, to), maxOf(from, to))
        if (crossed.isEmpty()) return
        val wide = HashMap<Page, Rect>()
        for ((page, entries) in crossed.groupBy { it.place }) {
            val region = entries.map { it.item.paintBounds() }.reduce { a, b -> a.union(b) }
            if (entries.size > MANY_CROSSED) wide[page] = region
            else if (!state.repairRegion(page, region)) state.invalidatePage(page)
        }
        state.refreshInkRegions(wide)
        if (to > from && AudioPlayback.follow && AudioPlayback.session?.playing == true) crossed.last().let { followInk(it.place, it.item) }
        view.requestRender()
    }

    /** Bring ink the playback just reached into view, turning to its page if need be; nothing when it is on screen. */
    private fun followInk(page: Page, item: com.xnotes.core.model.CanvasItem) {
        val i = state.document.pages.indexOf(page)
        if (i < 0) return
        val bounds = state.fromPageSpaceRect(i, item.paintBounds())
        if (state.visibleContentRect().let { v -> v.contains(bounds.topLeft) && v.contains(com.xnotes.core.geometry.Pt(bounds.right, bounds.bottom)) }) return
        if (!state.verticalScroll || i !in state.drawablePageRange()) state.goToPage(i)
        state.scrollIntoView(bounds, FOLLOW_MARGIN_DP * state.devicePxPerDp)
        refreshView()
    }

    override fun selectedAudio(): com.xnotes.core.model.AudioItem? = controller.selectedItems().singleOrNull() as? com.xnotes.core.model.AudioItem

    override fun playSelectedAudio() {
        val item = selectedAudio() ?: return
        val s = AudioPlayback.session
        if (s != null && s.item === item) AudioPlayback.toggle() else AudioPlayback.open(this, item)
    }

    override fun renameSelectedAudio(name: String) {
        val item = selectedAudio() ?: return
        val next = name.trim()
        if (next.isEmpty() || next == item.name) return
        val command = com.xnotes.core.history.RenameAudio(item, item.name, next)
        command.redo()
        history.push(command)
        audioRepaint(item)
        state.document.dirty = true
        refreshContent()
    }

    override fun unlinkSelectedAudio() {
        val item = selectedAudio() ?: return
        val pages = ArrayList<Page>()
        val marks = ArrayList<Pair<com.xnotes.core.model.CanvasItem, com.xnotes.core.model.SyncMark>>()
        for (page in state.document.pages) {
            var any = false
            for (it in page.items) it.sync?.takeIf { m -> m.rid == item.rid }?.let { m -> marks.add(it to m); any = true }
            if (any) pages.add(page)
        }
        if (marks.isEmpty()) {
            message = appContext.getString(R.string.audio_nothing_linked)
            return
        }
        val command = com.xnotes.core.history.UnlinkSync(marks)
        command.redo()
        history.push(command)
        // A playback of it was fading that ink; it draws plain now.
        if (state.fade?.rid == item.rid) for (page in pages) state.invalidatePage(page)
        state.document.dirty = true
        refreshContent()
        view.requestRender()
        say(appContext.getString(R.string.audio_unlinked), appContext.getString(R.string.undo) to { undo() })
    }

    // --- selection menu / clipboard ---

    override val hasClipboardItems: Boolean get() = controller.hasClipboardItems()
    override val clipboardHasImage: Boolean get() = clipboardImageUri() != null

    override fun copySelection() {
        if (hasSelection) showToast("Copied")
        controller.copySelection()
    }
    override fun cutSelection() {
        if (hasSelection) showToast("Cut")
        controller.cutSelection()
    }
    override fun duplicateSelection() = controller.duplicateSelection()
    override fun lockSelection() = controller.lockSelection()
    override fun unlockItem(item: com.xnotes.core.model.CanvasItem) = controller.unlockItem(item)
    override fun dismissSelectionMenu() { selectionMenu = null }
    override fun dismissContextMenu() { contextMenu = null }
    fun dismissScreenshot() = controller.clearScreenshot()

    /** Render the screenshot tool's capture rectangle to a PNG and put it on the system clipboard. */
    fun copyScreenshotAsImage() {
        val rect = controller.screenshotRect ?: return
        val bmp = renderRegionBitmap(rect) ?: run {
            controller.clearScreenshot()
            controller.switchBackAfterScreenshot()
            message = appContext.getString(R.string.err_copy_image)
            return
        }
        controller.clearScreenshot()
        controller.switchBackAfterScreenshot() // return to the previous pen, like the eraser
        com.xnotes.platform.SystemClipboard.putImageAsync(appContext, bmp, "xnotes capture") { ok ->
            message = appContext.getString(if (ok) R.string.image_copied else R.string.err_copy_image)
        }
    }

    /** The screenshot tool's capture placed beside it as a picture, selected, as one undo step. */
    fun duplicateScreenshot() {
        if (layerBlocked()) return
        val rect = controller.screenshotRect ?: return
        val bmp = renderRegionBitmap(rect)
        val file = bmp?.let { b ->
            runCatching {
                java.io.File.createTempFile("img", ".png", imageDir).also { f ->
                    java.io.FileOutputStream(f).use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                }
            }.getOrNull()
        }
        controller.clearScreenshot()
        controller.switchBackAfterScreenshot()
        val index = state.pageIndexAtContent(rect.center) ?: state.currentPageIndex()
        val page = state.document.pages.getOrNull(index)
        if (file == null || bmp == null || page == null) {
            file?.delete()
            message = appContext.getString(R.string.err_copy_image)
            return
        }
        val cover = state.footprint(page)
        val scale = minOf(1.0, cover.w * 0.9 / rect.w, cover.h * 0.9 / rect.h)
        val w = rect.w * scale
        val h = rect.h * scale
        val at = state.toPageSpace(index, rect.topLeft)
        val gap = 24.0 // content px between the capture and its copy
        val x = when {
            at.x + rect.w + gap + w <= cover.right -> at.x + rect.w + gap
            at.x - gap - w >= cover.left -> at.x - gap - w
            else -> at.x
        }
        val y = if (x == at.x) at.y + rect.h + gap else at.y
        val placed = Rect(
            x.coerceIn(cover.left, (cover.right - w).coerceAtLeast(cover.left)),
            y.coerceIn(cover.top, (cover.bottom - h).coerceAtLeast(cover.top)),
            w, h,
        )
        val item = ImageItem(ImageData(file, bmp.width, bmp.height), placed)
        addNewPageItem(page, item)
        state.appendToCache(page, item)
        history.push(AddItem(page, item, state.document.layers))
        state.document.dirty = true
        refreshContent()
        controller.selectPlaced(index, listOf(item))
        view.requestRender()
    }

    /** The screenshot tool's capture as a PNG for the share sheet, putting the capture away; null when it failed. */
    fun screenshotImageForShare(): java.io.File? {
        val rect = controller.screenshotRect ?: return null
        val file = renderRegionBitmap(rect)?.let { com.xnotes.platform.ShareFiles.png(appContext, it, state.document.title) }
        controller.clearScreenshot()
        controller.switchBackAfterScreenshot()
        if (file == null) message = appContext.getString(R.string.err_share_image)
        return file
    }

    // --- crop: a lone picture cut down to part of itself, for good ---

    override fun canCropSelection(): Boolean = controller.selectedItems().singleOrNull() is ImageItem

    override var cropFrame by mutableStateOf<CropFrame?>(null)
        private set

    /** The picture in crop mode, or null outside it. */
    private var cropping: ImageItem? = null

    override fun startCrop() {
        val item = controller.selectedItems().singleOrNull() as? ImageItem ?: return
        val index = itemPageLocator()(item)?.let { page -> state.document.pages.indexOfFirst { it === page } }?.takeIf { it >= 0 } ?: return
        controller.clearSelection()
        cropping = item
        val c = state.contentToViewport(state.fromPageSpace(index, item.rect.center))
        cropFrame = CropFrame(
            c.x.toFloat(), c.y.toFloat(), (item.rect.w * state.zoom).toFloat(), (item.rect.h * state.zoom).toFloat(),
            (Math.toDegrees(item.angle) + state.rotationDeg).toFloat(),
        )
    }

    override fun finishCrop(part: Rect?) {
        val item = cropping ?: return
        cropping = null
        cropFrame = null
        if (part == null || com.xnotes.core.model.ImageCrop.isWhole(part)) return
        val image = item.image
        val source = com.xnotes.core.model.ImageCrop.sourceRect(item, image.width, image.height, part)
        autosaveScope.launch {
            val cut = withContext(Dispatchers.IO) { com.xnotes.platform.ImageCropper.crop(image.file, image.width, image.height, source, imageDir) }
            if (cut == null || item.image !== image) {
                if (cut == null) message = appContext.getString(R.string.err_crop)
                return@launch
            }
            val cmd = com.xnotes.core.history.ReplaceImage(item, image to item.rect, cut to com.xnotes.core.model.ImageCrop.croppedRect(item, part))
            val was = touchedRegions(cmd)
            cmd.redo()
            history.push(cmd)
            state.document.dirty = true
            spanning(was, touchedRegions(cmd))?.let { state.repairInkRegions(it) } ?: state.refreshAllInk()
            refreshContent()
            view.requestRender()
        }
    }

    override fun copySelectionAsImage() {
        val bmp = renderSelectionBitmap() ?: run {
            message = appContext.getString(R.string.err_copy_image)
            return
        }
        com.xnotes.platform.SystemClipboard.putImageAsync(appContext, bmp, "xnotes selection") { ok ->
            message = appContext.getString(if (ok) R.string.image_copied else R.string.err_copy_image)
        }
    }

    override fun selectionImageForShare(): java.io.File? {
        val file = renderSelectionBitmap()?.let { com.xnotes.platform.ShareFiles.png(appContext, it, state.document.title) }
        if (file == null) message = appContext.getString(R.string.err_share_image)
        return file
    }

    /** The selected items alone over the pages beneath them, cut to their bounds; null with nothing selected. */
    private fun renderSelectionBitmap(): android.graphics.Bitmap? {
        val picked = controller.selectedItems()
        if (picked.isEmpty()) return null
        val locate = itemPageLocator()
        var bounds: com.xnotes.core.geometry.Rect? = null
        for (item in picked) {
            val page = locate(item) ?: continue
            val pr = state.pageRects.getOrNull(state.document.pages.indexOfFirst { it === page }) ?: continue
            val cover = state.footprint(page)
            val box = item.paintBounds().translate(pr.left - cover.left, pr.top - cover.top)
            bounds = bounds?.union(box) ?: box
        }
        return bounds?.let { renderRegionBitmap(it, HashSet(picked)) }
    }

    /** Render a content-space rectangle (whatever it overlaps: pages, backgrounds, ink, the gap)
     *  into a bitmap, the screenshot tool's "what I see" capture. With [only], just those items
     *  are drawn over the pages, and no typed text. */
    private fun renderRegionBitmap(
        content: com.xnotes.core.geometry.Rect,
        only: Set<com.xnotes.core.model.CanvasItem>? = null,
    ): android.graphics.Bitmap? {
        if (content.w <= 0.0 || content.h <= 0.0) return null
        // 2x content for crispness, but cap the longest side so a big capture can't blow up memory.
        val maxDim = 4096.0
        val res = minOf(2.0, maxDim / content.w, maxDim / content.h).coerceAtLeast(0.05)
        val w = kotlin.math.ceil(content.w * res).toInt().coerceIn(1, maxDim.toInt())
        val h = kotlin.math.ceil(content.h * res).toInt().coerceIn(1, maxDim.toInt())
        val surface = com.xnotes.platform.AndroidRasterSurface.create(w, h)
        surface.fill(state.palette.desk) // the canvas/gap colour shows through any off-page area
        val r = surface.renderer()
        r.scale(res, res)
        r.translate(-content.left, -content.top) // content (left, top) -> output (0, 0)
        for (i in state.document.pages.indices) {
            val pr = state.pageRects.getOrNull(i) ?: continue
            if (!pr.intersects(content)) continue
            val page = state.document.pages[i]
            r.withSave {
                r.clipRect(pr)
                val paper = state.paperColor(page)
                r.fillRect(pr, paper)
                val cover = state.footprint(page)
                r.translate(pr.left - cover.left, pr.top - cover.top) // into page space (past the margins)
                paintPaperStripsFor(r, state.document, page)
                val local = com.xnotes.core.geometry.Rect.ltrb(
                    (content.left - pr.left).coerceAtLeast(0.0) + cover.left,
                    (content.top - pr.top).coerceAtLeast(0.0) + cover.top,
                    (content.right - pr.left).coerceAtMost(cover.w) + cover.left,
                    (content.bottom - pr.top).coerceAtMost(cover.h) + cover.top,
                )
                if (local.w > 0.0 && local.h > 0.0) {
                    // The user is waiting on this capture, so it skips ahead of other PDF renders.
                    com.xnotes.platform.PdfSource.withPriority(com.xnotes.platform.PdfPriority.INTERACTIVE) {
                        state.paintPageBackground?.invoke(page, r, res, local)
                    }
                }
                // Capture what the screen shows: paper and background invert above; ink and text here.
                val rr = state.contentRenderer(r, page)
                try {
                    val showFlow = only == null && local.w > 0.0 && local.h > 0.0
                    val items = itemsSnapshot(page).forExport().let { all -> if (only == null) all else all.filter { it in only } }
                    PageLayers.paint(items, { if (showFlow) state.paintFlow?.invoke(page, rr, local) }) { it.paint(rr) }
                } finally {
                    state.resetContentRenderer(r)
                }
            }
        }
        return surface.bitmap
    }

    override fun pasteItemsAt(content: com.xnotes.core.geometry.Pt) {
        if (hasClipboardItems) showToast("Inserted")
        controller.pasteItemsAt(content)
    }

    override fun pasteClipboardImageAt(content: com.xnotes.core.geometry.Pt) {
        val uri = clipboardImageUri() ?: run {
            clipboardSvgBytes()?.let { insertImageAt(it, content); showToast("Inserted") }
                ?: run { message = appContext.getString(R.string.err_clipboard_no_image) }
            return
        }
        runCatching { appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
            .getOrNull()
            ?.let { insertImageAt(it, content); showToast("Inserted") }
            ?: run { message = appContext.getString(R.string.err_clipboard_no_image) }
    }

    /** SVG markup sitting on the clipboard as plain text (copied source), as insertable bytes. */
    private fun clipboardSvgBytes(): ByteArray? = com.xnotes.platform.SystemClipboard.svgBytes(appContext)

    private fun clipboardImageUri(): android.net.Uri? =
        com.xnotes.platform.SystemClipboard.imageUri(appContext)

    private fun rebuildPdfSource() {
        pdfText.clear()
        forgetPdfLinkHistory()
        // Opening never waits, and queued first it runs before the old document's close.
        val old = pdfSource
        pdfSource = state.document.pdfFile?.let {
            com.xnotes.platform.PdfSource.open(it).also { src ->
                src.onLinksChanged = { view.post { view.requestRender() } }
            }
        }
        old?.close()
        hasPdf = pdfSource != null
        // Asked for again: it rests on a note without a PDF, and wakes on the next one with a PDF.
        if (tool == Tool.MARKUP || (markupResting && tool == Tool.PAN)) selectTool(Tool.MARKUP)
        installPageBackground()
        installFlowPainter()
        installHighlighter()
        republishFlow(invalidate = false)
        state.invalidateAllCaches()
        refreshToc()
        if (search != null) {
            closeSearchSession()
            openSearchSession()
        }
    }

    /** Read the open PDF's outline off-thread, publishing it to the Contents tab when it lands. Clears
     *  the TOC immediately so a non-PDF note or a document swap never shows the previous note's
     *  outline; a read that finishes after another swap is dropped by the source-identity guard. */
    private fun refreshToc() {
        toc = emptyList()
        tocVersion++
        val src = pdfSource ?: return
        autosaveScope.launch {
            val entries = withContext(Dispatchers.IO) { src.outline() }
            if (pdfSource === src) {
                toc = entries
                tocVersion++
            }
        }
    }

    /** Navigate to the page an outline [entry] points at: the note page whose [Page.pdfPage] is the
     *  entry's source PDF page, falling back to the nearest preceding imported page so an entry into a
     *  trimmed import still lands somewhere. No-op when the entry has no resolvable page. */
    fun goToTocEntry(entry: com.xnotes.platform.PdfOutlineEntry) {
        val dest = entry.destPage
        if (dest < 0) return
        val pages = state.document.pages
        val exact = pages.indexOfFirst { it.pdfPage == dest }
        val target = if (exact >= 0) exact else pages.indexOfLast { (it.pdfPage ?: -1) in 0..dest }
        if (target >= 0) goToPage(target)
    }

    /** Records [doc] as the open note for source-PDF temp-file lifetime: deletes the previously open
     *  note's temp PDF (unless [doc] reuses the same file) and tracks [doc]'s. Call on every document
     *  swap so a closed note's (possibly huge) cached PDF doesn't linger on disk. */
    private fun adoptOpenPdf(doc: Document) {
        val keep = doc.pdfFile
        // The outgoing note's flush is still streaming this file into its bundle, so the delete waits
        // that write out rather than pulling the source out from under it.
        val pending = noteWriteJob
        openPdfTemp?.let { old ->
            if (old != keep) {
                // A chat turn started in the outgoing tab may still be rendering its pages.
                if ((heldChatPdfs[old] ?: 0) > 0) pendingChatPdfDeletes += old
                else autosaveScope.launch { pending?.join(); discardWorkFile(old) }
            }
        }
        openPdfTemp = keep
    }

    /**
     * Installs the page-background painter: the source-PDF raster (when the page links one) plus the
     * page-style ruling (lines/dots/grid) on top. Always non-null — so plain notes get rulings too —
     * and reads [pdfSource] live, so a single install survives document swaps; [CanvasState.hasPageBackground]
     * gates which pages actually allocate a background surface (a plain colour page allocates none).
     * Text markups go into the PDF raster, under its colour filter; a page without a PDF draws them last.
     */
    private fun installPageBackground() {
        state.paintPageBackground = { page, renderer, res, region -> paintBackground(page, renderer, res, region) }
        state.paintRoomPaper = { view, renderer -> paintRoomPaper(view, renderer) }
    }

    /**
     * The paper [view]'s old layers leave bare on its page, ruled as the page will be: the room
     * opening on a PDF page, ruled as its margins are, or the page a plain page grew by. Closing
     * room leaves nothing bare.
     */
    private fun paintRoomPaper(view: com.xnotes.canvas.RoomView, renderer: Renderer) {
        val page = view.page
        val r = state.contentRenderer(renderer, page)
        try {
            if (view.shift > 0.0 && !view.sideways) {
                // While the pen drags the page has not grown yet, so it is ruled as it will be.
                val shown = state.shownPage(page)
                val cover = state.footprint(shown)
                val region = if (page.pdfPage != null) {
                    Rect(cover.left, view.split, cover.w, view.shift)
                } else {
                    Rect(cover.left, view.cover.bottom, cover.w, cover.bottom - view.cover.bottom)
                }
                if (region.h > 0.0) {
                    r.withSave {
                        r.clipRect(region)
                        TemplateLibrary.paint(r, state.document, shown, cover, region)
                    }
                }
            }
            // Keep omission marker lines live over the old background while the new one rebuilds.
            if (page.rooms.any { it.isOmission }) {
                com.xnotes.core.model.OmissionPaint.paint(r, state.document, page)
            }
        } finally {
            state.resetContentRenderer(r)
        }
    }

    /** The open note's page background over [region] at [res]; [minLine] is the template's thinnest line in content px. */
    private fun paintBackground(page: Page, renderer: Renderer, res: Double, region: Rect, minLine: Double = 0.0) {
        val src = pdfSource
        val pi = page.pdfKey
        val markups = page.markups
        // Color inversion paints the ruling and the PDF page lightness-inverted (images only
        // with "invert images"); the wrapper forwards finished rasters untouched.
        val r = state.contentRenderer(renderer, page)
        if (src != null && pi != null) {
            // The raster covers the page's content box only; a margin is paper beside it. With room
            // in it, the content box is the page as it was, rendered once and drawn in bands.
            val banded = page.rooms.isNotEmpty()
            val sw = page.sourceWidth
            val sh = page.sourceHeight
            val need = if (banded) com.xnotes.core.model.Rooms.sourceOf(region, page.rooms, sw, sh) else region
            val slice = need?.let { clampToContent(it, sw, sh) }
            if (slice != null) {
                val rx = (slice.left * res).toInt()
                val ry = (slice.top * res).toInt()
                val rw = kotlin.math.ceil(slice.w * res).toInt()
                val rh = kotlin.math.ceil(slice.h * res).toInt()
                // A point is dpi/72 content px, not a fit to the paper: older imports stored whole
                // points, so their PDF runs past the paper by under a point, cropped as before.
                val pxPerPt = res * state.document.dpi / 72.0
                src.renderRegion(pi, pxPerPt, rx, ry, rw, rh, pdfPageFilter(), markups)?.let { bg ->
                    if (banded) {
                        com.xnotes.core.model.Rooms.drawBanded(r, bg, Rect(rx / res, ry / res, rw / res, rh / res), page.rooms, sw, sh)
                    } else {
                        r.drawRaster(bg, slice)
                    }
                    bg.recycle()
                }
            }
        }
        // A template covers a blank note page whole; on an imported PDF page it rules the
        // margins only, so the page itself is never drawn over.
        TemplateLibrary.paint(r, state.document, page, state.footprint(page), region, minLine)
        com.xnotes.core.model.OmissionPaint.paint(r, state.document, page)
        if (pi == null) MarkupPainter.paint(r, markups, state.document.dpi / 72.0)
    }

    /** [region] cropped to a [w] by [h] content box, a page's own size before any room, or null when it misses it. */
    private fun clampToContent(region: com.xnotes.core.geometry.Rect, w: Double, h: Double): com.xnotes.core.geometry.Rect? {
        val l = region.left.coerceAtLeast(0.0)
        val t = region.top.coerceAtLeast(0.0)
        val r = region.right.coerceAtMost(w)
        val b = region.bottom.coerceAtMost(h)
        return if (r > l && b > t) com.xnotes.core.geometry.Rect(l, t, r - l, b - t) else null
    }

    /**
     * Installs the flow-text painter: it draws the PUBLISHED layout snapshot for the page
     * (never the live model — cache threads call this), under the ink and over the page
     * background via [CanvasState.paintFlow]. A page unknown to the snapshot paints nothing.
     * Formulas go through [CanvasState.paintMath] instead, painted live rather than cached.
     */
    private fun installFlowPainter() {
        state.paintFlow = { page, renderer, region ->
            val pf = publishedFlow
            val idx = pf?.indexOf?.get(page)
            if (pf != null && idx != null) {
                FlowPainter.paintPage(renderer, pf.frame, idx, region, math = false, chrome = true, omissions = page.flowOmissions())
            }
        }
        state.paintMath = { page, renderer, region ->
            val pf = publishedFlow
            val idx = pf?.indexOf?.get(page)
            if (pf != null && idx != null) FlowPainter.paintMath(renderer, pf.frame, idx, region, omissions = page.flowOmissions())
        }
        state.prefetchMath = prefetch@{ page, scale ->
            val frame = publishedFlow?.frame ?: return@prefetch
            val idx = publishedFlow?.indexOf?.get(page) ?: return@prefetch
            for (line in frame.pages.getOrNull(idx)?.mathLines.orEmpty()) {
                for (seg in line.segs) {
                    if (!seg.math) continue
                    val color = seg.style.color ?: frame.defaultColor
                    com.xnotes.platform.MathRendering.prefetch(seg.text, seg.font.pointSize, seg.style.mathDisplay, color, scale.toFloat())
                }
            }
        }
    }

    private fun onMathLanded(sized: Boolean, idle: Boolean) {
        if (sized && publishedFlow?.frame?.hasPendingMath == true) republishForMath()
        if (idle && thumbsAwaitMath) {
            thumbsAwaitMath = false
            synchronized(pageThumbs) { pageThumbs.evictAll() }
            pdfThumbTick++
        }
        onRender()
    }

    /**
     * Formula boxes landed: lay the flow out again and rebuild just the pages whose text moved,
     * their old surfaces still up meanwhile, so nothing blinks while a note's maths settles.
     */
    private fun republishForMath() {
        val old = publishedFlow?.frame
        val oldPages = publishedPageList
        republishFlow(invalidate = false)
        if (state.flowLifted) return
        val new = publishedFlow?.frame ?: return
        val moved = HashSet<Page>()
        for (i in 0 until maxOf(old?.pages?.size ?: 0, new.pages.size)) {
            if (old?.textSignature(i) == new.textSignature(i)) continue
            oldPages.getOrNull(i)?.let(moved::add)
            publishedPageList.getOrNull(i)?.let(moved::add)
        }
        if (moved.isNotEmpty()) state.refreshInk(moved)
    }

    /** Feed the layout derived highlight colours (published on the main thread only). */
    private fun installHighlighter() {
        flowLayout.codeSpans = spans@{ para ->
            val (rev, spans) = highlightCache[para] ?: return@spans null
            if (rev != para.rev) return@spans null
            val theme = activeCodeTheme()
            spans.mapNotNull { s ->
                theme.colorFor(s.capture)?.let { com.xnotes.core.text.CodeSpan(s.start, s.end, it) }
            }
        }
        flowLayout.codeBackground = { activeCodeTheme().background }
        flowLayout.autoColor = { defaultTextColor() }
        flowLayout.tableLook = { palette.tableVisualLook() }
        flowLayout.revealedMath = { revealedMathIn(it) }
        flowLayout.pageBreakLabel = appContext.getString(R.string.page_break)
        val callouts = com.xnotes.core.text.CalloutKind.entries.associateWith { appContext.getString(calloutLabelRes(it)) }
        flowLayout.calloutLabel = { com.xnotes.core.text.calloutTitle(it, translateCallouts, callouts.getValue(it)) }
    }

    /**
     * Debounced async highlighting: snapshot the dirty contiguous same-language code
     * blocks on the main thread, parse each block as ONE text off-thread (so
     * multi-line strings/comments highlight right), then publish spans per paragraph
     * only when its revision still matches, and republish the layout.
     */
    private fun scheduleHighlight() {
        val hl = highlighter ?: return
        highlightJob?.cancel()
        highlightJob = autosaveScope.launch {
            kotlinx.coroutines.delay(150)
            val flow = state.document.flow
            highlightCache.keys.retainAll(flow.paragraphs.toHashSet())
            class Block(val paras: List<Paragraph>, val revs: IntArray, val text: String, val lang: String)
            val blocks = mutableListOf<Block>()
            var i = 0
            while (i < flow.paragraphs.size) {
                val lang = flow.paragraphs[i].codeLang
                if (lang.isNullOrEmpty() || !hl.supports(lang)) {
                    i++
                    continue
                }
                val start = i
                while (i < flow.paragraphs.size && flow.paragraphs[i].codeLang == lang) i++
                val paras = flow.paragraphs.subList(start, i).toList()
                if (paras.any { highlightCache[it]?.first != it.rev }) {
                    val revs = IntArray(paras.size) { paras[it].rev }
                    blocks.add(Block(paras, revs, paras.joinToString("\n") { it.plainText() }, lang))
                }
            }
            if (blocks.isEmpty()) return@launch
            val results = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                blocks.map { it to hl.highlight(it.text, it.lang) }
            }
            var changed = false
            for ((block, spans) in results) {
                if (spans == null) continue
                if (block.paras.withIndex().any { (k, p) -> p.rev != block.revs[k] }) continue
                val sorted = spans.sortedBy { it.start }
                var offset = 0
                for (p in block.paras) {
                    val len = p.length
                    val mine = sorted.mapNotNull { s ->
                        val a = (s.start - offset).coerceAtLeast(0)
                        val b = (s.end - offset).coerceAtMost(len)
                        if (b > a) com.xnotes.core.text.HighlightSpan(a, b, s.capture) else null
                    }
                    highlightCache[p] = p.rev to mine
                    offset += len + 1
                    changed = true
                }
            }
            if (changed) {
                republishFlow(invalidate = !flowText.active)
                onRender()
            }
        }
    }

    /** A cheap content fingerprint of the flow (structure + every paragraph revision). */
    private fun flowStamp(): Long {
        val flow = state.document.flow
        var s = flow.rev.toLong()
        for (p in flow.paragraphs) s = s * 31 + p.rev
        return s
    }

    /**
     * Recompute and publish the flow layout for the current document. With [invalidate]
     * the pages the flow covered before or after the change drop their ink caches, so
     * the baked layer follows the text; the undo path instead repaints in place.
     */
    private fun republishFlow(invalidate: Boolean) {
        val doc = state.document
        val oldFlow = publishedFlow
        val oldPages = publishedPageList
        val (addedW, addedH) = doc.blankPageSize(doc.pages.lastOrNull())
        val frame = flowLayout.layout(
            doc.flow, doc.pages.map { PageBox(it.sourceWidth, it.sourceHeight) }, doc.dpi,
            firstPage = flowStart(doc), addedPage = PageBox(addedW, addedH),
        )
        // What this frame actually shows, not what the caller meant it to: an edit
        // republishes before it moves the caret, so a frame can be laid out against
        // a caret the edit has already invalidated. Recording the intent instead
        // let that stale frame stand, because the next check saw nothing new.
        revealedMath = revealedMathKey()
        val index = HashMap<Page, Int>(doc.pages.size * 2)
        doc.pages.forEachIndexed { i, p -> index[p] = i }
        publishedFlow = PublishedFlow(frame, index)
        publishedFlowStamp = flowStamp()
        if (editingTable != null || tableMenu != null) tableChromeTick++
        publishedPageList = doc.pages.toList()
        scheduleHighlight()
        if (invalidate) {
            val stale = HashSet<Page>()
            oldFlow?.frame?.pagesWithLines()?.forEach { i -> oldPages.getOrNull(i)?.let(stale::add) }
            frame.pagesWithLines().forEach { i -> publishedPageList.getOrNull(i)?.let(stale::add) }
            stale.forEach { if (index.containsKey(it)) state.invalidatePage(it) }
        }
    }

    /** Republish the flow when its content or the page list moved (cheap no-op otherwise). */
    private fun republishFlowIfStale() {
        if (publishedFlowStamp == flowStamp() && publishedPageList == state.document.pages) return
        republishFlow(invalidate = true)
    }

    /** Act on a tapped PDF link: open a web/mail URL externally, or jump to an internal destination
     *  page (mapped from the source-PDF page index to whichever document page carries it). An
     *  internal jump pushes the current view onto [pdfLinkBackStack] first, so [goBackPdfLink]
     *  walks back one jump at a time and [forgetPdfLinkHistory] drops the whole trail. */
    private fun followLink(link: com.xnotes.platform.PdfLink) {
        val url = link.url
        if (url != null) {
            openUrl(url)
            return
        }
        val dest = link.destPage ?: return
        val docPage = state.document.pages.indexOfFirst { it.pdfPage == dest }
        if (docPage < 0) return
        jumpToPageFromLink(docPage)
    }

    /**
     * Opens the address written out in the text of [src]'s page [pdfIdx] at ([x], [y]) in points,
     * where no link annotation is. True when it opened at once; a page whose text is not held yet is
     * read first and its link opens a moment later, as an annotation's does on a page's first tap.
     */
    private fun openAutoLink(src: com.xnotes.platform.PdfSource, pdfIdx: Int, x: Float, y: Float, slop: Float): Boolean {
        val text = src.text.peek(pdfIdx)
        if (text != null) {
            val link = com.xnotes.core.pdf.PageLinks.at(text, x, y, slop) ?: return false
            openUrl(link.uri)
            return true
        }
        src.text.request(pdfIdx) { t ->
            view.post { if (pdfSource === src && t != null) com.xnotes.core.pdf.PageLinks.at(t, x, y, slop)?.let { openUrl(it.uri) } }
        }
        return false
    }

    /** The address of a link in the text at [pageLocal] on page [pageIndex], within a finger's reach. */
    private fun flowLinkAt(pageIndex: Int, pageLocal: Pt): String? {
        val pf = publishedFlow ?: return null
        val idx = state.document.pages.getOrNull(pageIndex)?.let { pf.indexOf[it] } ?: return null
        return pf.frame.linkAt(idx, pageLocal, AUTO_LINK_SLOP_DP * state.devicePxPerDp / state.zoom)
    }

    /** Open a clickable link: a coordinate inside this document, or an external web/mail URL. */
    private fun openUrl(url: String) {
        val target = com.xnotes.core.links.DocLink.parse(url)
        if (target is com.xnotes.core.links.LinkTarget.Point) {
            jumpToPoint(target)
            return
        }
        val u = (target as? com.xnotes.core.links.LinkTarget.Url)?.url ?: url.trim()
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

    /** Jump to a page-space coordinate within this document, keeping the current zoom. */
    private fun jumpToPoint(point: com.xnotes.core.links.LinkTarget.Point) {
        if (point.page !in state.document.pages.indices) {
            say(appContext.getString(R.string.link_location_missing))
            return
        }
        pushLinkBack()
        state.goToPage(point.page)
        val content = state.fromPageSpace(point.page, Pt(point.x, point.y))
        state.centerOnContent(content)
        refreshView()
        view.requestRender()
    }

    /** Capture the document and paper under a drop before asynchronously copying its data. */
    private fun prepareExternalDrop(viewportPoint: Pt): com.xnotes.platform.ExternalDrop.Target? {
        if (!noteOpen || canvasOpen) return null
        val doc = state.document
        val contentPoint = state.viewportToContent(viewportPoint)
        val index = state.pageIndexAtContent(contentPoint) ?: return null
        val page = doc.pages.getOrNull(index) ?: return null
        val local = state.toPageSpace(index, contentPoint)
        val area = state.footprint(page)
        return com.xnotes.platform.ExternalDrop.Target(imageDir) { content ->
            val currentIndex = doc.pages.indexOf(page)
            if (state.document !== doc || !noteOpen || canvasOpen || currentIndex < 0) false else {
                controller.commitTextEdit()
                val items = com.xnotes.core.importing.DropPlacement.items(
                    content, local, area, true, controller.inkColor, controller.textPointSize,
                    controller.textFace, textMeasurer,
                )
                if (items.isEmpty() || layerBlocked()) false else {
                    for (it in items) {
                        addNewPageItem(page, it)
                        state.appendToCache(page, it)
                    }
                    history.push(CompositeCommand(items.map { AddItem(page, it, doc.layers) }))
                    doc.dirty = true
                    controller.selectPlaced(currentIndex, items)
                    refreshContent()
                    view.requestRender()
                    true
                }
            }
        }
    }

    fun insertImage(bytes: ByteArray) = insertImageAt(bytes, null)

    /** Insert an image, centred on [atContent] (or on the current page when null). */
    fun insertImageAt(bytes: ByteArray, atContent: com.xnotes.core.geometry.Pt?) {
        if (canvasOpen) {
            infinite.insertImage(bytes, atContent)
            return
        }
        if (layerBlocked()) return
        val file = runCatching {
            java.io.File.createTempFile("img", null, imageDir).apply { writeBytes(bytes) }
        }.getOrNull()
        val size = file?.let { imageCodec.probeFile(it.path) }
        if (file == null || size == null || size.width <= 0 || size.height <= 0) {
            file?.delete()
            message = appContext.getString(R.string.err_read_image)
            return
        }
        val index = (atContent?.let { state.pageIndexAtContent(it) } ?: state.currentPageIndex())
            .coerceIn(0, state.document.pages.lastIndex)
        val page = state.document.pages[index]
        val pr = state.pageRects.getOrNull(index)
        // A photo stands the way its camera's EXIF data says, turned in place rather than re-encoded.
        val turn = com.xnotes.platform.ImageDecoder.exifTurn(file.path)
        val (iw, ih) = if (turn % 180 != 0) size.height to size.width else size.width to size.height
        val maxW = page.width * 0.6
        val maxH = page.height * 0.6
        val scale = minOf(1.0, maxW / iw, maxH / ih)
        val w = iw * scale
        val h = ih * scale
        // Placed anywhere on the paper, margins included, but never hanging off it.
        val cover = state.footprint(page)
        val rect = if (atContent != null && pr != null) {
            Rect(
                (atContent.x - pr.left - w / 2 + cover.left).coerceIn(cover.left, cover.right - w),
                (atContent.y - pr.top - h / 2 + cover.top).coerceIn(cover.top, cover.bottom - h),
                w, h,
            )
        } else {
            Rect((page.width - w) / 2.0, (page.height - h) / 2.0, w, h)
        }
        val item = ImageItem(ImageData(file, size.width, size.height), rect, orientation = turn)
        addNewPageItem(page, item)
        state.appendToCache(page, item)
        history.push(AddItem(page, item, state.document.layers))
        state.document.dirty = true
        refreshContent()
        view.requestRender()
        onImageInserted?.invoke(index, item)
    }

    // --- table tool ---

    /** Column/row counts, look and line colour for the next table drawn with the table tool. */
    var tableToolCols by mutableStateOf(3)
    var tableToolRows by mutableStateOf(3)
    var tableToolLook by mutableStateOf(com.xnotes.core.tools.PencilcaseItem.DEFAULT_TABLE.look)

    /** The next table's line colour; null follows the toolbar's ink colour. */
    var tableToolColor by mutableStateOf<Rgba?>(null)

    /** Line width kept as a direct alias of [tableToolLook]. */
    var tableToolWidth: Double
        get() = tableToolLook.width
        set(value) { tableToolLook = tableToolLook.copy(width = value) }

    /**
     * Attach the audio file at [uri] as a pill where the view is, on the canvas when one is open.
     * The file is copied and checked off the main thread, and its waveform is read after it lands.
     */
    fun attachAudio(uri: android.net.Uri) {
        autosaveScope.launch {
            val result = withContext(Dispatchers.IO) { com.xnotes.platform.AudioFiles.attach(appContext, uri, imageDir) }
            when (result) {
                is com.xnotes.platform.AudioFiles.Result.Ok -> {
                    val data = com.xnotes.core.model.AudioData(result.file, result.ext, result.durationMs, ByteArray(0))
                    val name = result.name.ifBlank { appContext.getString(R.string.insert_group_audio) }
                    val item = if (canvasOpen) infinite.placeAudio(data, name) else placeAudio(data, name)
                    readPeaks(item)
                }
                com.xnotes.platform.AudioFiles.Result.TooBig -> message = appContext.getString(R.string.err_audio_too_big)
                com.xnotes.platform.AudioFiles.Result.Unplayable -> message = appContext.getString(R.string.err_audio_unplayable)
                com.xnotes.platform.AudioFiles.Result.Unreadable -> message = appContext.getString(R.string.err_read_audio)
            }
        }
    }

    /** Place [audio] as a pill on the page in view, centred where the view is, selected so it can be dragged at once. */
    fun placeAudio(audio: com.xnotes.core.model.AudioData, name: String, rid: Int? = null): com.xnotes.core.model.AudioItem {
        val doc = state.document
        val centre = state.viewportToContent(com.xnotes.core.geometry.Pt(state.viewportW / 2.0, state.viewportH / 2.0))
        val index = (state.pageIndexAtContent(centre) ?: state.currentPageIndex()).coerceIn(0, doc.pages.lastIndex)
        val page = doc.pages[index]
        val cover = state.footprint(page)
        val local = state.toPageSpace(index, centre)
        val box = com.xnotes.core.model.AudioItem.boxAt(local, doc.dpi)
        // Anywhere on the paper, margins included, but never hanging off it.
        val rect = Rect(
            box.x.coerceIn(cover.left, (cover.right - box.w).coerceAtLeast(cover.left)),
            box.y.coerceIn(cover.top, (cover.bottom - box.h).coerceAtLeast(cover.top)),
            box.w, box.h,
        )
        // A recording keeps its own id, so the ink written during it stays tied, unless a pill took it meanwhile.
        val taken = rid != null && doc.pages.any { p -> p.items.any { it is com.xnotes.core.model.AudioItem && it.rid == rid } }
        val item = com.xnotes.core.model.AudioItem(audio, rect, name, rid?.takeUnless { taken } ?: freshRecordingId(), textMeasurer)
        addNewPageItem(page, item)
        state.appendToCache(page, item)
        history.push(AddItem(page, item, state.document.layers))
        onAudioInserted?.invoke(index, item)
        doc.dirty = true
        refreshContent()
        controller.selectPlaced(index, listOf(item))
        view.requestRender()
        return item
    }

    /**
     * Place a Math Studio result as a formula box centred where the view is, selected
     * so it can be dragged at once. Returns false when there is nothing to place.
     */
    fun placeMathResult(latex: String): Boolean {
        if (latex.isBlank() || canvasOpen) return false
        if (layerBlocked()) return false
        val doc = state.document
        if (doc.pages.isEmpty()) return false
        val centre = state.viewportToContent(com.xnotes.core.geometry.Pt(state.viewportW / 2.0, state.viewportH / 2.0))
        val index = (state.pageIndexAtContent(centre) ?: state.currentPageIndex()).coerceIn(0, doc.pages.lastIndex)
        val page = doc.pages[index]
        val cover = state.footprint(page)
        val local = state.toPageSpace(index, centre)
        val probe = TextItem(Pt(0.0, 0.0), TextItem.DEFAULT_WIDTH, text = latex, rgba = controller.inkColor, pointSize = controller.textPointSize, face = controller.textFace, measurer = textMeasurer, math = true)
        val w = (probe.mathBox()?.takeIf { it.width > 0 }?.width ?: TextItem.DEFAULT_WIDTH).coerceAtMost(cover.right - cover.left)
        val h = probe.mathBox()?.takeIf { it.height > 0 }?.height ?: TextItem.DEFAULT_WIDTH / 4
        val x = (local.x - w / 2.0).coerceIn(cover.left, (cover.right - w).coerceAtLeast(cover.left))
        val y = (local.y - h / 2.0).coerceIn(cover.top, (cover.bottom - h).coerceAtLeast(cover.top))
        val box = TextItem(Pt(x, y), w, text = latex, rgba = controller.inkColor, pointSize = controller.textPointSize, face = controller.textFace, measurer = textMeasurer, math = true)
        addNewPageItem(page, box)
        state.appendToCache(page, box)
        history.push(AddItem(page, box, state.document.layers))
        state.document.dirty = true
        refreshContent()
        controller.selectPlaced(index, listOf(box))
        view.requestRender()
        return true
    }

    /**
     * Place Markdown as native rich flow text on new page(s), adding as many pages as needed for
     * the whole text. On the infinite canvas it becomes a native Markdown text box. Undoable.
     */
    fun placeMarkdownAsNewPages(markdown: String): Boolean {
        if (markdown.isBlank()) return false
        if (canvasOpen) return infinite.placeMarkdown(markdown)
        val parsed = com.xnotes.core.text.MarkdownParser.parse(markdown, newTableDefaults.style, toolbarInk())
        if (parsed.isEmpty()) return false
        if (flowText.active) flowText.endSession()
        if (controller.isEditingText) controller.commitTextEdit()
        val doc = state.document
        val flow = doc.flow
        val old = flow.paragraphs.toList()
        val flowWasEmpty = flow.isEmpty
        val removed = if (flowWasEmpty) old else emptyList()
        val insertAt = old.size - removed.size
        val firstNew = doc.pages.size
        val (pw, ph) = doc.blankPageSize(doc.pages.lastOrNull())
        val firstPage = Page(pw, ph)
        val pageCmd = com.xnotes.core.history.AddPage(doc, firstPage, firstNew).also { it.redo() }
        // Work out the paragraphs FlowMerge will add without touching the live flow first.
        val probe = com.xnotes.core.text.TextFlow().apply {
            defaultFace = flow.defaultFace
            defaultSizePt = flow.defaultSizePt
            defaultColor = flow.defaultColor
            monoFace = flow.monoFace
            margins = flow.margins
            if (!flowWasEmpty) paragraphs.addAll(old)
        }
        val src = com.xnotes.core.text.TextFlow().apply {
            defaultFace = flow.defaultFace
            defaultSizePt = flow.defaultSizePt
            defaultColor = flow.defaultColor
            monoFace = flow.monoFace
            margins = flow.margins
            paragraphs.addAll(parsed)
        }
        com.xnotes.core.text.FlowMerge.append(probe, src, firstNew)
        val inserted = probe.paragraphs.drop(insertAt)
        if (inserted.isEmpty()) {
            history.push(pageCmd)
        } else {
            val flowCmd = com.xnotes.core.history.FlowSplice(flow, insertAt, removed, inserted).also { it.redo() }
            val cmds = arrayListOf<com.xnotes.core.history.Command>(pageCmd, flowCmd)
            // Add any further pages the newly inserted text needs to finish laying out.
            var guard = 0
            while (guard++ < 4000) {
                val frame = flowLayout.layout(
                    flow,
                    doc.pages.map { com.xnotes.core.text.PageBox(it.width, it.height) },
                    doc.dpi,
                    firstPage = flowStart(doc),
                )
                val need = frame.extraPagesNeeded
                if (need <= 0) break
                repeat(need) {
                    val (w, h) = doc.blankPageSize(doc.pages.lastOrNull())
                    val p = Page(w, h)
                    cmds.add(com.xnotes.core.history.AddPage(doc, p, doc.pages.size).also { it.redo() })
                }
            }
            history.push(if (cmds.size == 1) cmds[0] else com.xnotes.core.history.CompositeCommand(cmds))
        }
        afterPageEdit()
        goToPage(firstNew)
        return true
    }

    /**
     * Place a Matrix-pane calculation result on the active page/canvas: matrices become new
     * native tables, scalars become editable numbers, and bundles (LU/SVD/eigen) stack their
     * parts as one selection.
     */
    fun placeMatrixResult(value: com.xnotes.math.MatrixEvalValue, fraction: Boolean = false): Boolean {
        if (canvasOpen) return infinite.placeMatrixResult(value, fraction)
        if (layerBlocked()) return false
        val doc = state.document
        if (doc.pages.isEmpty()) return false
        val centre = state.viewportToContent(com.xnotes.core.geometry.Pt(state.viewportW / 2.0, state.viewportH / 2.0))
        val index = (state.pageIndexAtContent(centre) ?: state.currentPageIndex()).coerceIn(0, doc.pages.lastIndex)
        val page = doc.pages[index]
        val cover = state.footprint(page)
        val local = state.toPageSpace(index, centre)
        val parts = MatrixOutputFormat.parts(value, fraction)
        val layout = MatrixOutputFormat.build(
            parts, textMeasurer, controller.inkColor, controller.textPointSize, controller.textFace,
            maxWidth = (cover.w * 0.84).coerceAtLeast(24.0),
            maxHeight = (cover.h * 0.72).coerceAtLeast(24.0),
        ) ?: return false
        val left = (local.x - layout.width / 2.0).coerceIn(cover.left, (cover.right - layout.width).coerceAtLeast(cover.left))
        val top = (local.y - layout.height / 2.0).coerceIn(cover.top, (cover.bottom - layout.height).coerceAtLeast(cover.top))
        if (left != 0.0 || top != 0.0) for (item in layout.items) item.translate(left, top)
        for (item in layout.items) {
            addNewPageItem(page, item)
            state.appendToCache(page, item)
        }
        history.push(if (layout.items.size == 1) AddItem(page, layout.items[0], doc.layers) else AddItems(page, layout.items, doc.layers))
        doc.dirty = true
        refreshContent()
        controller.selectPlaced(index, layout.items)
        view.requestRender()
        return true
    }

    /**
     * Place a Python Notebook rich output as a native page/canvas object: Markdown as rich
     * text, plain/LaTeX text as editable boxes, tables (including NumPy/Polars/builtin data)
     * as native TableItems and plots/images as resizable ImageItems.
     */
    fun placePythonOutput(output: com.xnotes.python.PythonOutput): Boolean {
        if (canvasOpen) return infinite.placePythonOutput(output)
        if (layerBlocked()) return false
        val doc = state.document
        if (doc.pages.isEmpty()) return false
        val centre = state.viewportToContent(com.xnotes.core.geometry.Pt(state.viewportW / 2.0, state.viewportH / 2.0))
        val index = (state.pageIndexAtContent(centre) ?: state.currentPageIndex()).coerceIn(0, doc.pages.lastIndex)
        val page = doc.pages[index]
        val cover = state.footprint(page)
        val local = state.toPageSpace(index, centre)
        if (output.type == "latex") return placeMathResult(output.latex)
        if (output.type == "image") {
            val bytes = runCatching { java.util.Base64.getDecoder().decode(output.imageBase64) }.getOrNull()
            if (bytes == null || bytes.isEmpty()) return false
            insertImage(bytes)
            return true
        }
        if (output.type == "markdown") {
            val markdown = output.text.take(40000)
            if (markdown.isBlank()) return false
            val w = ((cover.right - cover.left) * 0.78).coerceAtLeast(TextItem.MIN_TEXT_WIDTH)
            val item = PythonOutputFormat.markdownItem(
                markdown, w, controller.inkColor, controller.textPointSize, controller.textFace, textMeasurer, newTableDefaults.style,
            )
            val cw = item.content.w
            val ch = item.content.h
            val minX = cover.left + TextItem.PAD_X
            val maxX = (cover.right - TextItem.PAD_X - cw).coerceAtLeast(minX)
            val minY = cover.top + TextItem.PAD_Y
            val maxY = (cover.bottom - TextItem.PAD_Y - ch).coerceAtLeast(minY)
            item.pos = com.xnotes.core.geometry.Pt(
                (local.x - cw / 2.0).coerceIn(minX, maxX),
                (local.y - ch / 2.0).coerceIn(minY, maxY),
            )
            addNewPageItem(page, item)
            state.appendToCache(page, item)
            history.push(AddItem(page, item, state.document.layers))
            doc.dirty = true
            refreshContent()
            controller.selectPlaced(index, listOf(item))
            view.requestRender()
            return true
        }
        if (output.type == "table") {
            val grid = PythonOutputFormat.tableGrid(output) ?: return false
            val cols = grid.first().size
            val w = ((cover.right - cover.left) * 0.9).coerceAtLeast(24.0)
            val maxH = ((cover.bottom - cover.top) * 0.85).coerceAtLeast(24.0)
            val minH = (TableItem.MIN_CELL * grid.size).coerceAtMost(maxH)
            val h = (grid.size * 22.0).coerceIn(minH, maxH)
            val x = (local.x - w / 2.0).coerceIn(cover.left, (cover.right - w).coerceAtLeast(cover.left))
            val y = (local.y - h / 2.0).coerceIn(cover.top, (cover.bottom - h).coerceAtLeast(cover.top))
            val item = TableItem.create(com.xnotes.core.geometry.Rect(x, y, w, h), cols, grid.size, controller.inkColor, 1.6)
            com.xnotes.core.model.TableLook.modern(1.6).applyTo(item)
            item.setCells(grid)
            addNewPageItem(page, item)
            state.appendToCache(page, item)
            history.push(AddItem(page, item, state.document.layers))
            doc.dirty = true
            refreshContent()
            controller.selectPlaced(index, listOf(item))
            view.requestRender()
            return true
        }
        if (output.type != "text" && output.type != "latex") return false
        val text = output.text.take(4000).ifBlank { output.latex.take(4000) }
        if (text.isEmpty()) return false
        val w = (cover.right - cover.left) * 0.72
        val charsPerLine = (w / (controller.textPointSize * 0.55)).toInt().coerceAtLeast(12)
        val lines = text.split('\n').sumOf { (it.length / charsPerLine) + 1 }.coerceAtLeast(1)
        val h = (lines * controller.textPointSize * 1.45).coerceAtMost(cover.bottom - cover.top)
        val x = (local.x - w / 2.0).coerceIn(cover.left, (cover.right - w).coerceAtLeast(cover.left))
        val y = (local.y - h / 2.0).coerceIn(cover.top, (cover.bottom - h).coerceAtLeast(cover.top))
        val item = TextItem(
            com.xnotes.core.geometry.Pt(x, y), w,
            text = text, rgba = controller.inkColor, pointSize = controller.textPointSize,
            face = controller.textFace, measurer = textMeasurer, math = false,
        )
        addNewPageItem(page, item)
        state.appendToCache(page, item)
        history.push(AddItem(page, item, state.document.layers))
        doc.dirty = true
        refreshContent()
        controller.selectPlaced(index, listOf(item))
        view.requestRender()
        return true
    }

    /**
     * Place a note link on [placementPage] (or the page holding [atContent]/the view centre),
     * centred at [atContent] when given, selected so it can be dragged at once like an image
     * (long-press + drag moves it; corners resize it). Keeping the origin page explicit lets a
     * coordinate picker navigate to another page without moving where the button lands.
     */
    fun insertNoteLink(
        displayName: String,
        targetUri: String,
        targetName: String,
        pages: List<Int>,
        color: com.xnotes.core.model.Rgba,
        atContent: com.xnotes.core.geometry.Pt? = null,
        targetPoint: com.xnotes.core.links.LinkTarget.Point? = null,
        placementPage: Int? = null,
    ): com.xnotes.core.model.NoteLinkItem? {
        if (canvasOpen) return null
        if (layerBlocked()) return null
        val doc = state.document
        if (doc.pages.isEmpty()) return null
        val centre = atContent ?: state.viewportToContent(com.xnotes.core.geometry.Pt(state.viewportW / 2.0, state.viewportH / 2.0))
        val index = (placementPage ?: state.pageIndexAtContent(centre) ?: state.currentPageIndex()).coerceIn(0, doc.pages.lastIndex)
        val page = doc.pages[index]
        val cover = state.footprint(page)
        val local = state.toPageSpace(index, centre)
        val box0 = com.xnotes.core.model.NoteLinkItem.boxAt(local)
        val box = if (atContent != null && state.pageRects.getOrNull(index) != null) {
            val pr = state.pageRects[index]
            com.xnotes.core.geometry.Rect(
                (atContent.x - pr.left - box0.w / 2 + cover.left).coerceIn(cover.left, (cover.right - box0.w).coerceAtLeast(cover.left)),
                (atContent.y - pr.top - box0.h / 2 + cover.top).coerceIn(cover.top, (cover.bottom - box0.h).coerceAtLeast(cover.top)),
                box0.w, box0.h,
            )
        } else {
            com.xnotes.core.geometry.Rect(
                box0.x.coerceIn(cover.left, (cover.right - box0.w).coerceAtLeast(cover.left)),
                box0.y.coerceIn(cover.top, (cover.bottom - box0.h).coerceAtLeast(cover.top)),
                box0.w, box0.h,
            )
        }
        val spot = targetPoint?.takeIf {
            targetUri.isBlank() && it.page >= 0 && it.x.isFinite() && it.y.isFinite()
        }
        val linkPages = if (spot != null && spot.page !in pages) (pages + spot.page).distinct().sorted() else pages
        val item = com.xnotes.core.model.NoteLinkItem(box, displayName, targetUri, targetName, linkPages, color, spot)
        addNewPageItem(page, item)
        // Index at once, not only on the next save, so the Graph screen sees the
        // link even if the note is closed before an autosave lands.
        state.document.path?.let { indexLinks(it, doc) }
        state.appendToCache(page, item)
        history.push(AddItem(page, item, state.document.layers))
        doc.dirty = true
        refreshContent()
        controller.selectPlaced(index, listOf(item))
        view.requestRender()
        return item
    }

    /**
     * Place a sticky note on the page in view, centred where the view is (or at
     * [atContent] from a long-press), expanded and selected so text/ink lands at
     * once. Tap its × to collapse it to a small icon; tap the icon to reopen it.
     */
    fun insertStickyNote(
        atContent: com.xnotes.core.geometry.Pt? = null,
        color: com.xnotes.core.model.Rgba = com.xnotes.core.model.StickyNoteItem.DEFAULT_COLOR,
    ): com.xnotes.core.model.StickyNoteItem? {
        if (canvasOpen) return infinite.insertStickyNote(atContent, color)
        if (layerBlocked()) return null
        val doc = state.document
        if (doc.pages.isEmpty()) return null
        val centre = atContent ?: state.viewportToContent(com.xnotes.core.geometry.Pt(state.viewportW / 2.0, state.viewportH / 2.0))
        val index = (state.pageIndexAtContent(centre) ?: state.currentPageIndex()).coerceIn(0, doc.pages.lastIndex)
        val page = doc.pages[index]
        val cover = state.footprint(page)
        val local = state.toPageSpace(index, centre)
        val w = com.xnotes.core.model.StickyNoteItem.DEFAULT_WIDTH.coerceAtMost(cover.right - cover.left)
        val h = com.xnotes.core.model.StickyNoteItem.DEFAULT_HEIGHT.coerceAtMost(cover.bottom - cover.top)
        val x = (local.x - w / 2.0).coerceIn(cover.left, (cover.right - w).coerceAtLeast(cover.left))
        val y = (local.y - h / 2.0).coerceIn(cover.top, (cover.bottom - h).coerceAtLeast(cover.top))
        val item = com.xnotes.core.model.StickyNoteItem(
            com.xnotes.core.geometry.Rect(x, y, w, h), color, collapsed = false,
            measurer = textMeasurer,
        )
        addNewPageItem(page, item)
        state.appendToCache(page, item)
        history.push(AddItem(page, item, state.document.layers))
        doc.dirty = true
        refreshContent()
        controller.selectPlaced(index, listOf(item))
        view.requestRender()
        return item
    }

    fun insertMathInstance(
        atContent: com.xnotes.core.geometry.Pt? = null,
        name: String = com.xnotes.core.model.MathStudioInstanceItem.DEFAULT_NAME,
        color: com.xnotes.core.model.Rgba = com.xnotes.core.model.MathStudioInstanceItem.DEFAULT_COLOR,
        studioJson: String = "",
        avoidOverlap: Boolean = false,
    ): com.xnotes.core.model.MathStudioInstanceItem? {
        if (canvasOpen) return infinite.insertMathInstance(atContent, name, color, studioJson, avoidOverlap)
        if (layerBlocked()) return null
        val doc = state.document
        if (doc.pages.isEmpty()) return null
        val centre = atContent ?: state.viewportToContent(com.xnotes.core.geometry.Pt(state.viewportW / 2.0, state.viewportH / 2.0))
        val index = (state.pageIndexAtContent(centre) ?: state.currentPageIndex()).coerceIn(0, doc.pages.lastIndex)
        val page = doc.pages[index]
        val cover = state.footprint(page)
        val local = state.toPageSpace(index, centre)
        // Keep the icon fully inside the page footprint.
        val size = com.xnotes.core.model.MathStudioInstanceItem.ICON_SIZE
        val x = (local.x - size / 2.0).coerceIn(cover.left, (cover.right - size).coerceAtLeast(cover.left))
        val y = (local.y - size / 2.0).coerceIn(cover.top, (cover.bottom - size).coerceAtLeast(cover.top))
        val base = com.xnotes.core.geometry.Rect(x, y, size, size)
        val rect = if (avoidOverlap) {
            MathStudioInstanceLayout.avoidOverlap(
                base,
                cover,
                page.items.filterIsInstance<com.xnotes.core.model.MathStudioInstanceItem>()
                    .map { it.paintBounds().outset(6.0) },
            )
        } else base
        val item = com.xnotes.core.model.MathStudioInstanceItem(rect, name, color, studioJson)
        addNewPageItem(page, item)
        state.appendToCache(page, item)
        history.push(AddItem(page, item, state.document.layers))
        doc.dirty = true
        refreshContent()
        controller.selectPlaced(index, listOf(item))
        view.requestRender()
        return item
    }

    /** Follow a tapped note link: jump within this note, or open the target in another tab. */
    fun followNoteLink(link: com.xnotes.core.model.NoteLinkItem) {
        val first = link.firstPage
        if (link.isSelf) {
            val spot = link.targetSpot()
            if (spot != null) {
                if (spot.page !in state.document.pages.indices) {
                    say(appContext.getString(R.string.link_location_missing))
                    return
                }
                jumpToPoint(spot)
                return
            }
            val idx = (first ?: 0).coerceIn(0, state.document.pages.lastIndex.coerceAtLeast(0))
            if (state.document.pages.isNotEmpty()) jumpToPageFromLink(idx)
            return
        }
        if (first == null) {
            say(appContext.getString(com.xnotes.R.string.note_link_no_pages))
            return
        }
        val open = onOpenNoteLink
        if (open != null) {
            open(link.targetUri, first)
        } else {
            say(appContext.getString(com.xnotes.R.string.note_link_cannot_open))
        }
    }

    /**
     * Load another note for link expansion. Prefers a live open copy (it may hold edits
     * newer than the last autosave); otherwise reads through the same decrypting stream
     * a normal open uses. Null when the target cannot be read (deleted file, locked
     * vault, bad bundle). The [LinkExport.LoadedSource.transient] flag tells the caller
     * which temp files it owns for cleanup (a live snapshot owns none).
     */
    fun loadNoteForExport(uri: String): com.xnotes.core.links.LinkExport.LoadedSource? {
        if (uri.isBlank()) return null
        if (!canvasOpen && currentUri == uri) {
            return com.xnotes.core.links.LinkExport.LoadedSource(state.document.snapshot(), false)
        }
        val second = secondary
        if (second != null && !second.canvasOpen && second.openDocumentUri == uri) {
            return com.xnotes.core.links.LinkExport.LoadedSource(second.state.document.snapshot(), false)
        }
        return runCatching {
            val (pdf, img) = workDirs(uri)
            openDocumentStream(uri)?.use { codec.read(it, pdf, img) }
                ?.let { com.xnotes.core.links.LinkExport.LoadedSource(it, true) }
        }.getOrNull()
    }

    /**
     * Rasterize a PDF-backed page of an *external* note into a plain PNG, so a link
     * export can carry the background without its source PDF. Null when there is no
     * PDF background or it cannot be rendered. IO — call off-thread.
     */
    fun bakePdfBackground(
        source: com.xnotes.core.model.Document,
        page: com.xnotes.core.model.Page,
    ): com.xnotes.core.links.LinkExport.BakedBackground? {
        val pdfFile = source.pdfFile ?: return null
        val key = page.pdfKey ?: return null
        val scale = 150.0 / source.dpi.coerceAtLeast(1)
        val pw = (page.width * scale).toInt().coerceIn(1, 2048)
        val ph = (page.height * scale).toInt().coerceIn(1, 2048)
        return runCatching {
            val src = com.xnotes.platform.PdfSource.create(pdfFile) ?: return null
            try {
                val bmp = src.renderPage(key, pw, ph, com.xnotes.canvas.PdfPageFilter.NONE, emptyList())?.bitmap ?: return null
                val turned = if (page.pdfTurn != 0) {
                    val m = android.graphics.Matrix().apply { postRotate(90f * page.pdfTurn) }
                    android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                        .also { if (it !== bmp) bmp.recycle() }
                } else bmp
                val out = java.io.File.createTempFile("linkpdf", ".png", imageDir)
                val w = turned.width
                val h = turned.height
                try {
                    java.io.FileOutputStream(out).use {
                        turned.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                    }
                } finally {
                    turned.recycle()
                }
                com.xnotes.core.links.LinkExport.BakedBackground(out, w, h)
            } finally {
                src.close()
            }
        }.getOrNull()
    }

    /**
     * The document as a self-contained export sees it: linked pages inlined below their link
     * ([com.xnotes.core.links.LinkExport]), links rewired to the appended same-file pages and
     * appended pages carrying the link's color border. Plain export when [withLinks] is false.
     * Cleans up the expansion's temp files (external extracts, baked backgrounds) behind it.
     */
    fun docForExport(withLinks: Boolean): com.xnotes.core.model.Document {
        if (!withLinks) return state.document
        return expandWithLinks(state.document).document
    }

    /**
     * [doc] expanded with its links inlined (or itself, when expansion fails), with
     * the expansion's temp files cleaned up. The caller must already be off the main
     * thread; [codec.write] streams baked images during the write, so clean up only
     * after it returns.
     */
    fun expandWithLinks(doc: com.xnotes.core.model.Document): com.xnotes.core.links.LinkExport.Result {
        val none = com.xnotes.core.links.LinkExport.Result(doc, doc.pages.size, 0, emptyList())
        return runCatching {
            com.xnotes.core.links.LinkExport.expand(
                doc, ::loadNoteForExport, textMeasurer,
                bakePdfBackground = ::bakePdfBackground,
            )
        }.getOrElse { none }
    }

    /** Drop an expansion's temp files: external extracts, then baked backgrounds. */
    fun discardExpansion(result: com.xnotes.core.links.LinkExport.Result) {
        for (source in result.loadedSources) {
            if (!source.transient) continue
            discardWorkFile(source.doc.pdfFile)
            deleteImageTemps(source.doc)
        }
        for (file in result.sidecars) file.delete()
    }

    /** Read [item]'s waveform in the background, then show it and keep it with the note. */
    private fun readPeaks(item: com.xnotes.core.model.AudioItem) {
        val audio = item.audio
        com.xnotes.platform.AudioPeaks.readLater(audio.file, audio.durationMs) { peaks ->
            view.post {
                if (item.audio !== audio) return@post
                // A file nothing could decode still plays; a flat line stands in for its shape.
                item.audio = audio.withPeaks(peaks ?: ByteArray(com.xnotes.core.model.AudioData.PEAK_BINS) { 40 })
                if (canvasOpen && infiniteOrNull?.document?.items?.any { it === item } == true) {
                    infinite.audioChanged(item)
                    return@post
                }
                val page = state.document.pages.firstOrNull { p -> p.items.any { it === item } } ?: return@post
                if (!state.repairRegion(page, item.paintBounds())) state.invalidatePage(page)
                state.document.dirty = true
                refreshContent()
                view.requestRender()
            }
        }
    }

    /** Save an encoded image into the on-disk sticker library (validated by a probe decode). */
    fun addSticker(bytes: ByteArray) {
        val file = runCatching {
            java.io.File.createTempFile("stamp-${System.currentTimeMillis()}-", null, stickerDir)
                .apply { writeBytes(bytes) }
        }.getOrNull()
        val size = file?.let { imageCodec.probeFile(it.path) }
        if (file == null || size == null || size.width <= 0 || size.height <= 0) {
            file?.delete()
            message = appContext.getString(R.string.err_read_image)
            return
        }
        refreshStickers()
    }

    fun removeSticker(file: java.io.File) {
        file.delete()
        refreshStickers()
    }

    /** Insert a sticker as a fresh copy, so the note never references the library file itself. */
    fun insertSticker(file: java.io.File) {
        val bytes = runCatching { file.takeIf { it.isFile }?.readBytes() }.getOrNull()
        if (bytes == null) {
            message = appContext.getString(R.string.err_read_sticker)
            refreshStickers()
            return
        }
        insertImage(bytes)
    }

    fun pasteImage() {
        val clipboard = appContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        val uri = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        if (uri == null) {
            clipboardSvgBytes()?.let { insertImage(it) }
                ?: run { message = appContext.getString(R.string.err_clipboard_no_image) }
            return
        }
        runCatching { appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
            .getOrNull()
            ?.let { insertImage(it) }
            ?: run { message = appContext.getString(R.string.err_clipboard_no_image) }
    }

    /**
     * A [FlowLayout] carrying the active code theme, for transient layout passes (PDF
     * export, explorer tiles). The async [highlightCache] only feeds the live published
     * layout, so [flow]'s code blocks are parsed synchronously here — cheap (blocks are
     * small) and safe off-thread (the highlighter is stateless per call).
     */
    private fun themedFlowLayout(flow: com.xnotes.core.text.TextFlow): FlowLayout {
        val layout = FlowLayout(textMeasurer, com.xnotes.platform.MathRendering.Blocking)
        val theme = activeCodeTheme()
        layout.codeBackground = { theme.background }
        layout.autoColor = { defaultTextColor() }
        layout.tableLook = { palette.tableVisualLook() }
        val hl = highlighter ?: return layout
        val spans = HashMap<Paragraph, List<com.xnotes.core.text.CodeSpan>>()
        // The native highlighter is shared process-wide; thumbnail renders now run
        // concurrently, so its calls are serialized here (blocks are small — milliseconds).
        synchronized(hl) {
            var i = 0
            while (i < flow.paragraphs.size) {
                val lang = flow.paragraphs[i].codeLang
                if (lang.isNullOrEmpty() || !hl.supports(lang)) {
                    i++
                    continue
                }
                val start = i
                while (i < flow.paragraphs.size && flow.paragraphs[i].codeLang == lang) i++
                val paras = flow.paragraphs.subList(start, i)
                // Contiguous same-language paragraphs parse as ONE text, like [scheduleHighlight].
                val sorted = hl.highlight(paras.joinToString("\n") { it.plainText() }, lang)
                    ?.sortedBy { it.start } ?: continue
                var offset = 0
                for (p in paras) {
                    val len = p.length
                    spans[p] = sorted.mapNotNull { s ->
                        val a = (s.start - offset).coerceAtLeast(0)
                        val b = (s.end - offset).coerceAtMost(len)
                        if (b > a) theme.colorFor(s.capture)?.let { com.xnotes.core.text.CodeSpan(a, b, it) } else null
                    }
                    offset += len + 1
                }
            }
        }
        layout.codeSpans = { spans[it] }
        return layout
    }

    /**
     * The flow layer for a PDF export of [doc]: a private layout pass over its own pages
     * (exports run off-thread and may target transient/subset documents, so the published
     * on-screen snapshot is never reused). Pages foreign to [doc] carry no flow.
     */
    private fun flowExportHooks(doc: Document): com.xnotes.platform.PdfExporter.FlowExport {
        if (doc.flow.isEmpty) return com.xnotes.platform.PdfExporter.FlowExport.NONE
        val frame = themedFlowLayout(doc.flow)
            .layout(doc.flow, doc.pages.map { PageBox(it.sourceWidth, it.sourceHeight) }, doc.dpi, firstPage = flowStart(doc))
        val index = HashMap<Page, Int>(doc.pages.size * 2)
        doc.pages.forEachIndexed { i, p -> index[p] = i }
        return com.xnotes.platform.PdfExporter.FlowExport(doc.flow, frame) { index[it] }
    }

    /**
     * Flatten the open note to a PDF written to [out], reporting per-page progress and
     * polling [isCancelled] so a long export can show a dialog and be aborted. The caller
     * runs this off the main thread; it throws on failure (no message side-effects) so the
     * caller can tell success / failure / cancel apart.
     */
    fun exportPdf(
        out: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
        withLinks: Boolean = false,
    ) {
        // A private PdfSource, not the live [pdfSource], which a note switch mid-export would
        // close. A plain note has no PDF and renders identically.
        val doc = docForExport(withLinks)
        val src = doc.pdfFile?.let { com.xnotes.platform.PdfSource.create(it) }
        try {
            com.xnotes.platform.PdfExporter.export(
                appContext, doc, src, out,
                { exportPaper(doc, it) },
                { page, r -> paintExportRuling(doc, page, r) },
                onProgress, isCancelled,
                flow = flowExportHooks(doc),
                title = title,
                headingBookmarks = settings.prefs.pdfHeadingBookmarks,
            )
        } finally {
            src?.close()
        }
    }

    /**
     * Write the open note as a self-contained `.pnote` bundle (linked pages inlined,
     * links rewired, appended pages color-framed) or a plain copy when [withLinks] is
     * false. The caller runs this off the main thread; it throws on failure.
     */
    fun writeXnoteCopy(
        out: OutputStream,
        withLinks: Boolean = false,
        isCancelled: () -> Boolean = { false },
    ) {
        if (!withLinks) {
            codec.write(state.document, out, isCancelled = isCancelled)
            return
        }
        val expanded = expandWithLinks(state.document)
        try {
            codec.write(expanded.document, out, isCancelled = isCancelled)
        } finally {
            discardExpansion(expanded)
        }
    }

    /**
     * Write the open note as a Samsung Notes `.sdocx` bundle to [out].
     * Pages, vector strokes, images and a single embedded PDF survive; shapes,
     * text, tables, audio and tape are dropped. The caller runs this off the
     * main thread; it throws on failure so the caller can tell success apart.
     */
    fun exportSdocx(
        out: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ) {
        val doc = state.document
        val total = doc.pages.size.coerceAtLeast(1)
        // Report progress per page; the writer itself is one pass, so the ticks
        // only bracket it. Cancellation is honored before the write starts.
        if (isCancelled()) throw com.xnotes.format.DocumentCodec.WriteCancelled()
        onProgress(0, total)
        com.xnotes.sdocx.SdocxExport.writeDocument(doc, out)
        onProgress(total, total)
    }

    val preferences: Preferences get() = settings.prefs

    /**
     * First-run only: a device with no stylus/pen cannot draw at all under the default
     * finger-pans behaviour, so turn finger-draw on automatically. Runs once per install
     * (guarded by [Settings.fingerDrawAutoChecked]); only ever flips the default off→on,
     * never on a device that has a pen — so a stylus tablet keeps finger-pans and any
     * later choice in the Preferences dialog is preserved.
     */
    private fun maybeAutoEnableFingerDraw() {
        if (settings.fingerDrawAutoChecked) return
        var prefs = settings.prefs
        if (!prefs.fingerDraws && !com.xnotes.platform.DeviceCapabilities.hasStylus(appContext)) {
            prefs = prefs.copy(fingerDraws = true)
        }
        settings = settings.copy(prefs = prefs, fingerDrawAutoChecked = true)
        settingsRepo.save(settings)
    }

    private fun applySettings() {
        sharedFavoriteZooms.value = settings.favoriteZooms
        sharedPencilcase.value = settings.pencilcase
        swatchesDark = resolvedAppearance(settings.prefs) != "light"
        toolbarColors = settings.toolbarColors(swatchesDark)
        otherSwatches = settings.toolbarColors(!swatchesDark)
        toolbarColorCount = settings.toolbarColorCount
        toolbarWidths = settings.toolbarWidths
        activeWidthIndex = settings.activeWidth.coerceIn(0, (toolbarWidths.size - 1).coerceAtLeast(0))
        followThickness = settings.followThickness
        followThicknessTools = settings.followThicknessTools
        toolbarLayout = settings.toolbarLayout
        selectionBarLayout = settings.prefs.selectionBarLayout
        canvasToolbarLayout = settings.canvasToolbarLayout
        toolbarWorkspaces = settings.effectiveToolbarWorkspaces()
        activeColorIndex = settings.activeColor.coerceIn(0, toolbarColorCount - 1)
        // Render always at 1x (the DPI/supersampling control was removed).
        renderScale = 1.0
        state.renderScale = 1.0
        sidebarVisible = settings.sidebarVisible
        tabsVisible = settings.tabsVisible
        shapeConfig = settings.shapeConfig
        controller.shapeConfig = settings.shapeConfig
        boxDefaults = settings.textBox ?: factoryBox
        controller.boxDefaults = boxDefaults
        controller.tableToolDefaults = { com.xnotes.canvas.TableToolDefaults(tableToolCols, tableToolRows, tableToolLook, tableToolColor) }
        for (t in ToolDefaults.persistedTools) controller.setToolConfig(t, settings.configFor(t))
        controller.inkColor = toolbarColors[activeColorIndex]
        pushThicknessFollow()
        selectTool(settings.lastTool)
        pushToolsToCanvas()
        applyPagePrefsToState(settings.prefs)
    }

    /** The appearance mode to render: "system" follows the OS dark/light state. */
    private fun resolvedAppearance(p: Preferences): String =
        if (p.uiAppearance == "system") (if (systemInDarkMode) "dark" else "light") else p.uiAppearance

    /** The chrome palette for [p]: the system scheme (default-seeded below Android 12) or a custom seed. */
    private fun buildPalette(p: Preferences, appearance: String = resolvedAppearance(p)): Palette {
        val dark = appearance != "light"
        val m = when (p.materialMode) {
            MaterialColourMode.CUSTOM -> MaterialColors.seeded(p.materialAccent, dark, p.materialStyle, p.materialSurface, p.materialContrast)
            MaterialColourMode.SYSTEM -> dynamicMaterialColors(appContext, dark = dark)
                ?: MaterialColors.seeded(Preferences.DEFAULT_MATERIAL_ACCENT, dark, com.xnotes.settings.MaterialStyle.VIBRANT, Preferences.DEFAULT_MATERIAL_SURFACE)
        }
        return Palette.material(appearance, m)
    }

    /** The app's theme in its light or dark variant, for the reader; the current mode (OLED included) when it already matches. */
    fun readerPalette(dark: Boolean): Palette {
        val p = settings.prefs
        val appearance = resolvedAppearance(p)
        if ((appearance != "light") == dark) return buildPalette(p, appearance)
        return buildPalette(p, if (dark) "dark" else "light")
    }

    /** The OS dark/light state flipped (uiMode arrives via onConfigurationChanged, no activity
     *  recreation): under the "system" appearance, rebuild the chrome and themed content live. */
    fun onSystemDarkModeChanged(dark: Boolean) {
        secondary?.onSystemDarkModeChanged(dark) // the other pane rethemes with this one
        if (systemInDarkMode == dark) return
        systemInDarkMode = dark
        if (settings.prefs.uiAppearance != "system") return
        applyPagePrefsToState(settings.prefs)
        republishFlow(invalidate = true)
        state.invalidateAllCaches()
        refreshView()
        prefsVersion++
        view.requestRender()
    }

    /** Thumbnails render with the theme, the page colour and the View defaults: a change to any starts a fresh cache. */
    private fun useThumbnailTheme() {
        val theme = "$palette|${state.pageColorOverride}|$viewDefaults"
        if (thumbnailTheme == theme) return
        thumbnailTheme = theme
        thumbnailGeneration = thumbCache.useTheme(theme)
        synchronized(noteThumbs) { noteThumbs.evictAll() }
        synchronized(pageThumbs) { pageThumbs.evictAll() }
        thumbnailVersion++
    }

    /** Angle snapping lives in shared geometry helpers, so one switch covers notes and canvases alike. */
    private fun applyGeometryPrefs(p: Preferences) {
        com.xnotes.canvas.ResizeMath.snapStepDeg = if (p.snapRotation) p.snapRotationStep else 0
        com.xnotes.core.stroke.ShapeRecognizer.straightenToAxes = p.snapRotation
        // The canvas turns with the shared helper, so get its chrome redrawn when the step changes.
        infiniteOrNull?.requestRender()
    }

    private fun penButtonTool(id: String, fallback: Tool): Tool? = when (id) {
        "none" -> null
        "select" -> Tool.DEFAULT_SELECTION
        else -> Tool.fromId(id) ?: fallback
    }

    private fun applyPagePrefsToState(p: Preferences) {
        palette = buildPalette(p)
        com.xnotes.platform.AppNightMode.follow(appContext, p.uiAppearance)
        useSwatchesFor(dark = resolvedAppearance(p) != "light")
        cornerStyle = p.cornerStyle
        toolbarLook = p.toolbarLook
        glassLook = com.xnotes.ui.glass.GlassLook.of(p)
        useViewDefaultsFor(dark = resolvedAppearance(p) != "light")
        state.palette = palette
        view.cornerScale = p.cornerStyle.scale
        textMeasurer.autoTextColor = { defaultTextColor() }
        // Boxes following the theme take its text colour afresh.
        for (page in state.document.pages) for (item in page.items) if (item is TextItem) item.reflow()
        com.xnotes.core.model.AudioLook.current = palette.audioLook()
        com.xnotes.core.model.NoteLinkLook.current = palette.noteLinkLook(p.cornerStyle.scale)
        com.xnotes.core.model.TableVisualLook.current = palette.tableVisualLook()
        infiniteOrNull?.applyPalette(palette)
        infiniteOrNull?.applyInputPrefs(
            p.fingerDraws,
            penButtonTool(p.penButtonTool, Tool.ERASER),
            penButtonTool(p.penButton2Tool, Tool.PAN),
            p.zoomLockPan,
            p.detectShapes,
            p.scrollMomentum,
        )
        infiniteOrNull?.interaction?.stylusOffsetDp =
            com.xnotes.core.geometry.Pt(p.stylusOffsetXDp, p.stylusOffsetYDp)
        infiniteOrNull?.applyZoomRange(p.canvasMinZoomPercent, p.canvasMaxZoomPercent)
        // Both surfaces' pads: the switch is about the device, not about one of them.
        pad.frontBuffering = !p.disableFrontBuffering
        infiniteOrNull?.pad?.frontBuffering = !p.disableFrontBuffering
        state.pageColorOverride = if (p.defaultTemplate == "color") p.pageColor else null
        val theme = "$palette|${state.pageColorOverride}"
        if (thumbnailTheme != theme) {
            thumbnailTheme = theme
            thumbnailGeneration = thumbCache.useTheme(theme)
            synchronized(noteThumbs) { noteThumbs.evictAll() }
            synchronized(pageThumbs) { pageThumbs.evictAll() }
            thumbnailVersion++
        }
        controller.fingerDraws = p.fingerDraws
        controller.zoomLockPan = p.zoomLockPan
        controller.flingEnabled = p.scrollMomentum
        controller.detectShapes = p.detectShapes
        applyGeometryPrefs(p)
        flowText.markdownInput = p.markdownInput
        flowText.mathInput = p.mathInput
        flowText.slashCommands = p.slashCommands
        flowText.highlight = { toolbarInk() }
        markdownInput = p.markdownInput
        mathInput = p.mathInput
        slashCommands = p.slashCommands
        translateCallouts = p.translateCallouts
        controller.penButtonTool = penButtonTool(p.penButtonTool, Tool.ERASER)
        controller.penButton2Tool = penButtonTool(p.penButton2Tool, Tool.PAN)
        controller.penButtonHover = p.penButtonHover
        controller.stylusOffsetDp = com.xnotes.core.geometry.Pt(p.stylusOffsetXDp, p.stylusOffsetYDp)
        state.sideMargin = p.sideMargin
        state.pageBorders = !p.hidePageBorders
        state.maxCachePx = p.maxCacheResolution.toDouble()
        state.minZoom = if (p.minZoomEnabled) p.minZoomPercent / 100.0 else CanvasState.MIN_ZOOM
        state.maxZoom = (if (p.maxZoomEnabled) p.maxZoomPercent / 100.0 else CanvasState.MAX_ZOOM)
            .coerceAtLeast(state.minZoom)
        state.clampZoomToLimits()
        state.relayout()
    }

    private var cacheMemoryMb = settings.prefs.cacheMemoryMb

    /** What an automatic page-cache budget comes to in this window, in bytes. */
    fun automaticCacheBudget(): Long {
        val m = viewContext.resources.displayMetrics
        val ram = com.xnotes.platform.DeviceMemory.total(viewContext)
        return com.xnotes.canvas.CacheBudget.automatic(m.widthPixels, m.heightPixels, com.xnotes.canvas.CacheBudget.ceiling(ram))
    }

    /** The HUD's tab row: parked tabs and what they hold against the budget, unloaded ones beside; null with one tab. */
    private fun tabsHud(): String? {
        val tabs = app.tabsOrNull ?: return null
        if (tabs.strip.order.size < 2) return null
        return "%d parked %.0f / %.0f MB  %d unloaded".format(
            tabs.parkedCount, tabs.parkedBytes / 1048576.0, tabBudget() / 1048576.0, tabs.unloadedCount,
        )
    }

    /** What an automatic tab memory budget comes to, in bytes. */
    fun automaticTabBudget(): Long = com.xnotes.core.tabs.TabBudget.automatic(Runtime.getRuntime().maxMemory())

    /** The most tab memory a user may set, in MB. */
    fun maxTabMemoryMb(): Int = com.xnotes.core.tabs.TabBudget.maxMb(Runtime.getRuntime().maxMemory())

    /** The memory the tabs off screen may hold, in bytes: the user's figure or the automatic one. */
    fun tabBudget(): Long = settings.prefs.tabMemoryMb.let { if (it > 0) it.toLong() shl 20 else automaticTabBudget() }

    /** The text of string [id], for chrome that has no resources of its own. */
    internal fun string(id: Int, vararg args: Any): String = appContext.getString(id, *args)

    /** The most cache memory a user may set on this device, in MB. */
    fun maxCacheMemoryMb(): Int = com.xnotes.canvas.CacheBudget.maxMb(com.xnotes.platform.DeviceMemory.total(viewContext))

    /** This pane's page-cache budget in bytes: the user's figure or the automatic one, halved while two panes show. */
    private fun cacheBudget(): Long {
        val whole = if (cacheMemoryMb > 0) cacheMemoryMb.toLong() shl 20 else automaticCacheBudget()
        return if (noteOpen && sibling?.noteOpen == true) whole / 2 else whole
    }

    /** Set the Markdown shortcuts preference, applying it to both panes and persisting it. */
    fun setMarkdownInputPref(on: Boolean) {
        settings = settings.copy(prefs = settings.prefs.copy(markdownInput = on))
        settingsRepo.save(settings)
        for (editor in listOfNotNull(this, sibling)) {
            editor.markdownInput = on
            editor.flowText.markdownInput = on
        }
    }

    /** Set the Math shortcuts preference, applying it to both panes and persisting it. */
    fun setMathInputPref(on: Boolean) {
        settings = settings.copy(prefs = settings.prefs.copy(mathInput = on))
        settingsRepo.save(settings)
        for (editor in listOfNotNull(this, sibling)) {
            editor.mathInput = on
            editor.flowText.mathInput = on
        }
    }

    /** Set the Slash commands preference, applying it to both panes and persisting it. */
    fun setSlashCommandsPref(on: Boolean) {
        settings = settings.copy(prefs = settings.prefs.copy(slashCommands = on))
        settingsRepo.save(settings)
        for (editor in listOfNotNull(this, sibling)) {
            editor.slashCommands = on
            editor.flowText.slashCommands = on
            if (!on) editor.slashDismissed = null
        }
    }

    /** Set the callout title preference, relaying out both panes and persisting it. */
    fun setTranslateCalloutsPref(on: Boolean) {
        settings = settings.copy(prefs = settings.prefs.copy(translateCallouts = on))
        settingsRepo.save(settings)
        for (editor in listOfNotNull(this, sibling)) {
            editor.translateCallouts = on
            editor.republishFlow(invalidate = true)
        }
    }

    /** Set fullscreen and persist it as an explicit choice (used by the toolbar, F11, and the
     *  Preferences toggle); lightweight, no canvas refresh. */
    fun setFullscreenPref(v: Boolean) {
        fullscreen = v
        settings = settings.copy(prefs = settings.prefs.copy(startFullscreen = v))
        settingsRepo.save(settings)
        // An open Preferences pane holds its own copy, which would write the old value back.
        prefsVersion++
    }

    fun toggleFullscreen() = setFullscreenPref(!fullscreen)

    /** Apply edited preferences live and persist (used by the Preferences dialog). */
    fun applyPreferences(p: Preferences) {
        val marginChanged = p.sideMargin != settings.prefs.sideMargin
        settings = settings.copy(prefs = p)
        for (editor in listOfNotNull(this, sibling)) {
            editor.selectionBarLayout = p.selectionBarLayout
            editor.fullscreen = p.startFullscreen ?: !editor.deviceHasDisplayCutout
            editor.applyPagePrefsToState(p)
            editor.republishFlow(invalidate = true)
            editor.state.invalidateAllCaches()
            if (marginChanged) {
                if (editor.state.fitHeightActive) editor.state.fitHeight() else editor.state.fitWidth()
            }
            editor.refreshView()
            editor.prefsVersion++
            editor.view.requestRender()
        }
        com.xnotes.platform.sync.SyncEngine.configure(p.syncDownloads == "auto", p.syncInterval, p.syncWifiOnly, p.syncService)
        settingsRepo.save(settings)
        runCatching { com.xnotes.tasks.TaskScheduler.refresh(appContext, p) }
        runCatching {
            if (p.taskCalendarSync) com.xnotes.tasks.GoogleCalendarSync.appReturned()
        }
        tabsOrNull?.let { tabs ->
            tabs.budgetChanged()
            tabs.turn(settings.prefs.openInTabs)
        }
    }

    /** Apply preferences only the home screen reads, without the canvas refresh [applyPreferences] does. */
    fun applyHomePreferences(p: Preferences) {
        settings = settings.copy(prefs = p)
        applyGeometryPrefs(p)
        com.xnotes.platform.sync.SyncEngine.configure(p.syncDownloads == "auto", p.syncInterval, p.syncWifiOnly, p.syncService)
        runCatching { com.xnotes.tasks.TaskScheduler.refresh(appContext, p) }
        cornerStyle = p.cornerStyle
        com.xnotes.core.model.NoteLinkLook.current = palette.noteLinkLook(p.cornerStyle.scale)
        com.xnotes.core.model.TableVisualLook.current = palette.tableVisualLook()
        toolbarLook = p.toolbarLook
        selectionBarLayout = p.selectionBarLayout
        toolbarWorkspaces = settings.effectiveToolbarWorkspaces()
        glassLook = com.xnotes.ui.glass.GlassLook.of(p)
        saveSettingsSoon()
        prefsVersion++
    }

    /** Apply an edited selection bar/3-dot layout live and persist. */
    fun applySelectionBarLayout(layout: com.xnotes.core.tools.SelectionBarLayout) {
        selectionBarLayout = layout
        settings = settings.copy(prefs = settings.prefs.copy(selectionBarLayout = layout))
        settingsRepo.save(settings)
        prefsVersion++
    }

    /** Apply an edited toolbar layout live and persist (used by the toolbar customiser). */
    fun applyToolbarLayout(layout: ToolbarLayout) {
        toolbarLayout = layout
        settings = settings.withToolbarLayout(ToolbarContext.NOTE, layout)
        toolbarWorkspaces = settings.effectiveToolbarWorkspaces()
        settingsRepo.save(settings)
    }

    /** The same, for the infinite canvas's bar. */
    fun applyCanvasToolbarLayout(layout: ToolbarLayout) {
        canvasToolbarLayout = layout
        infiniteOrNull?.toolbarLayout = layout
        settings = settings.withToolbarLayout(ToolbarContext.CANVAS, layout)
        toolbarWorkspaces = settings.effectiveToolbarWorkspaces()
        settingsRepo.save(settings)
    }

    /** Save the full multi-bar profile, keeping legacy primary-bar fields in sync. */
    fun applyToolbarWorkspaces(workspaces: com.xnotes.core.tools.ToolbarWorkspaces) {
        toolbarWorkspaces = workspaces
        toolbarLayout = workspaces.note.bars.first().layout
        canvasToolbarLayout = workspaces.canvas.bars.first().layout
        infiniteOrNull?.toolbarLayout = canvasToolbarLayout
        settings = settings.withToolbarWorkspaces(workspaces)
        settingsRepo.save(settings)
    }

    val toolbarWorkspacePresets: List<com.xnotes.settings.ToolbarWorkspacePreset>
        get() = settings.toolbarWorkspacePresets

    fun saveToolbarWorkspacePreset(rawName: String): Boolean {
        val name = rawName.trim().take(48)
        val presets = settings.toolbarWorkspacePresets
        if (name.isBlank() || presets.size >= 20 || presets.any { it.name.equals(name, ignoreCase = true) }) return false
        val preset = com.xnotes.settings.ToolbarWorkspacePreset(
            id = java.util.UUID.randomUUID().toString(),
            name = name,
            workspaces = toolbarWorkspaces,
            look = toolbarLook,
            colors = toolbarColors,
            colorCount = toolbarColorCount,
        )
        settings = settings.copy(toolbarWorkspacePresets = presets + preset)
        settingsRepo.save(settings)
        return true
    }

    fun deleteToolbarWorkspacePreset(id: String) {
        val remaining = settings.toolbarWorkspacePresets.filterNot { it.id == id }
        if (remaining.size == settings.toolbarWorkspacePresets.size) return
        settings = settings.copy(toolbarWorkspacePresets = remaining)
        settingsRepo.save(settings)
    }

    /** Import as saved presets only. Existing snapshots and current bars remain untouched. */
    fun importToolbarWorkspacePresets(incoming: List<com.xnotes.settings.ToolbarWorkspacePreset>): Int {
        val original = settings.toolbarWorkspacePresets
        val merged = original.toMutableList()
        for (preset in incoming) {
            if (merged.size >= 20) break
            val basename = preset.name.trim().take(48).ifBlank { "Workspace" }
            var candidate = basename
            var suffix = 2
            while (merged.any { it.name.equals(candidate, ignoreCase = true) }) {
                val addition = " ($suffix)"
                candidate = basename.take(48 - addition.length) + addition
                suffix++
            }
            merged.add(preset.copy(id = java.util.UUID.randomUUID().toString(), name = candidate))
        }
        if (merged.size == original.size) return 0
        settings = settings.copy(toolbarWorkspacePresets = merged)
        settingsRepo.save(settings)
        return merged.size - original.size
    }

    fun restoreToolbarWorkspacePreset(id: String): Boolean {
        val preset = settings.toolbarWorkspacePresets.firstOrNull { it.id == id } ?: return false
        applyToolbarWorkspacePreset(preset)
        return true
    }

    /** Applying to one editor changes only that editor's bars. The palette and general
     * look remain global preferences; restore them only when explicitly applying both. */
    fun applyToolbarWorkspacePreset(
        preset: com.xnotes.settings.ToolbarWorkspacePreset,
        targetContext: ToolbarContext? = null,
    ) {
        if (targetContext != null) {
            applyToolbarWorkspaces(applyToolbarPresetToContext(toolbarWorkspaces, preset, targetContext))
            return
        }
        toolbarColors = (preset.colors + activeSwatchDefaults().drop(preset.colors.size)).take(InkPalette.MAX_SWATCHES)
        toolbarColorCount = preset.colorCount.coerceIn(1, InkPalette.MAX_SWATCHES)
        infiniteOrNull?.toolbarColors = toolbarColors
        infiniteOrNull?.toolbarColorCount = toolbarColorCount
        pickColor(activeColorIndex.coerceIn(0, toolbarColorCount - 1))
        applyHomePreferences(settings.prefs.copy(toolbarLook = preset.look))
        applyToolbarWorkspaces(preset.workspaces)
        settings = settings.copy(
            toolbarColorsDark = if (swatchesDark) toolbarColors else otherSwatches,
            toolbarColorsLight = if (swatchesDark) otherSwatches else toolbarColors,
            toolbarColorCount = toolbarColorCount,
        )
        settingsRepo.save(settings)
    }

    /** Hold-drag any toolbar, including the docked primary, to a persisted floating anchor. */
    fun moveToolbarBar(context: ToolbarContext, id: String, anchor: ToolbarAnchor) {
        val profiles = toolbarWorkspaces
        val workspace = if (context == ToolbarContext.NOTE || profiles.shared) profiles.note else profiles.canvas
        val bar = workspace.bars.firstOrNull { it.id == id && it.geometry.movable } ?: return
        val isPrimary = workspace.bars.firstOrNull()?.id == id
        // An edge drop keeps a docked primary docked. Center/corner drops float it.
        val dockPosition = if (isPrimary && !bar.geometry.floating) when (anchor) {
            ToolbarAnchor.TOP_CENTER -> com.xnotes.settings.ToolbarPosition.TOP
            ToolbarAnchor.BOTTOM_CENTER -> com.xnotes.settings.ToolbarPosition.BOTTOM
            ToolbarAnchor.CENTER_LEFT -> com.xnotes.settings.ToolbarPosition.LEFT
            ToolbarAnchor.CENTER_RIGHT -> com.xnotes.settings.ToolbarPosition.RIGHT
            else -> null
        } else null
        val moved = bar.copy(geometry = bar.geometry.movedTo(anchor, floating = dockPosition == null))
        if (moved == bar && (bar.geometry.floating || dockPosition != null && toolbarLook.position == dockPosition)) return
        val changed = workspace.replaceBar(moved)
        if (dockPosition != null) {
            applyHomePreferences(settings.prefs.copy(toolbarLook = toolbarLook.copy(floating = false, position = dockPosition)))
        }
        applyToolbarWorkspaces(
            profiles.updateWorkspace(if (profiles.shared) ToolbarContext.NOTE else context) { changed },
        )
    }

    /** Set how many colour swatches the toolbar shows (1-15) and persist. */
    fun applyToolbarColorCount(count: Int) {
        val c = count.coerceIn(1, InkPalette.MAX_SWATCHES)
        toolbarColorCount = c
        infiniteOrNull?.toolbarColorCount = c
        if (activeColorIndex >= c) pickColor(c - 1)
        settings = settings.copy(toolbarColorCount = c)
        settingsRepo.save(settings)
    }

    /**
     * Hand the canvas the same persisted pen styles, shape style and ink the paged editor uses, so
     * a pen tuned on one surface is that pen on the other rather than a second one that happens to
     * look similar.
     */
    private fun pushToolsToCanvas() {
        val canvas = infiniteOrNull ?: return
        for (t in ToolDefaults.persistedTools) canvas.setToolConfig(t, settings.configFor(t))
        canvas.armShapeConfig(settings.shapeConfig)
        canvas.toolbarColors = toolbarColors
        canvas.recentColors = settings.recentColors
        canvas.toolbarColorCount = toolbarColorCount
        canvas.toolbarLayout = canvasToolbarLayout
        canvas.pushThicknessState(toolbarWidths, activeWidthIndex)
        canvas.followThickness = followThickness
        canvas.globalThickness = globalThickness
        canvas.followThicknessTools = followThicknessTools
        canvas.pickColor(activeColorIndex)
    }

    /** Push the follow-thickness flag and armed preset to both surfaces; the draw path reads them live. */
    private fun pushThicknessFollow() {
        controller.followThickness = followThickness
        controller.globalThickness = globalThickness
        controller.followThicknessTools = followThicknessTools
        infiniteOrNull?.let {
            it.followThickness = followThickness
            it.globalThickness = globalThickness
            it.followThicknessTools = followThicknessTools
        }
    }

    /** Arm thickness preset [index]; while following, every thickness-bearing tool draws at it. */
    fun pickWidth(index: Int) {
        if (index !in toolbarWidths.indices) return
        activeWidthIndex = index
        infiniteOrNull?.pushThicknessState(toolbarWidths, activeWidthIndex)
        pushThicknessFollow()
        settings = settings.copy(toolbarWidths = toolbarWidths, activeWidth = activeWidthIndex)
        settingsRepo.save(settings)
    }

    /** Arm a preset chosen on the canvas bar and keep the paged bar and settings in step. */
    private fun selectWidthFromCanvas(index: Int) {
        if (index !in toolbarWidths.indices) return
        activeWidthIndex = index
        pushThicknessFollow()
        settings = settings.copy(toolbarWidths = toolbarWidths, activeWidth = activeWidthIndex)
        settingsRepo.save(settings)
        toolConfigTick++
    }

    /** Live-edit preset [index]'s width (the thickness popup's slider); the active preset applies at once. */
    override fun setWidthPreset(index: Int, width: Double) {
        if (index !in toolbarWidths.indices) return
        toolbarWidths = toolbarWidths.toMutableList().also { it[index] = width }
        if (index == activeWidthIndex) {
            pushThicknessFollow()
            infiniteOrNull?.pushThicknessState(toolbarWidths, activeWidthIndex)
            infiniteOrNull?.onToolStyleChanged?.invoke()
            toolConfigTick++
        }
    }

    /** The thickness popup closed: persist the edited presets. */
    override fun commitWidthPreset() {
        settings = settings.copy(toolbarWidths = toolbarWidths, activeWidth = activeWidthIndex)
        settingsRepo.save(settings)
    }

    /** Turn following the armed thickness on/off for the following tools, and persist. */
    fun updateFollowThickness(on: Boolean) {
        followThickness = on
        pushThicknessFollow()
        settings = settings.copy(followThickness = on)
        settingsRepo.save(settings)
        toolConfigTick++
        infiniteOrNull?.onToolStyleChanged?.invoke()
    }

    /** Set which thickness-bearing tools follow the armed preset, and persist. */
    fun updateFollowThicknessTools(tools: Set<Tool>) {
        followThicknessTools = tools
        pushThicknessFollow()
        settings = settings.copy(followThicknessTools = tools)
        settingsRepo.save(settings)
        toolConfigTick++
        infiniteOrNull?.onToolStyleChanged?.invoke()
    }

    /** Snapshot live state into settings and save (call on pause/stop). Only the tab on screen
     *  writes the app-wide tool state: background tabs keep their own editor state but must not
     *  overwrite the last choices made in the visible one. */
    fun persist(includeUiState: Boolean = true) {
        // A style tuned on the canvas is the same style, so whichever surface was last used wins.
        val fromCanvas = infiniteOrNull
        if (fromCanvas != null && canvasOpen) {
            for (t in ToolDefaults.persistedTools) controller.setToolConfig(t, fromCanvas.toolConfig(t))
            controller.shapeConfig = fromCanvas.shapeConfig
            shapeConfig = fromCanvas.shapeConfig
            activeColorIndex = fromCanvas.activeColorIndex
        }
        // Both panes of a split hold their own live tool state, so only the primary snapshots it
        // back into settings; otherwise the second pane's pens would overwrite the first pane's.
        if (pane == Pane.PRIMARY && includeUiState) {
            val tools = ToolDefaults.persistedTools.associateWith { controller.configFor(it) }
            settings = settings.copy(
                tools = tools,
                shapeConfig = controller.shapeConfig,
                toolbarColorsDark = if (swatchesDark) toolbarColors else otherSwatches,
                toolbarColorsLight = if (swatchesDark) otherSwatches else toolbarColors,
                toolbarColorCount = toolbarColorCount,
                activeColor = activeColorIndex,
                toolbarWidths = toolbarWidths,
                activeWidth = activeWidthIndex,
                followThickness = followThickness,
                followThicknessTools = followThicknessTools,
                lastTool = tool,
                sidebarVisible = sidebarVisible,
                renderScale = renderScale,
            )
        }
        if (noteOpen) saveViewState() // remember this folder note's view for next time
        settingsRepo.save(settings)
        // The settings and view-state writes above queue off the UI thread; wait for
        // them here (bounded) since the process may die once pause returns.
        settingsRepo.flush()
        viewStates.flush()
        // The note + session writes are heavy for a big note; run them off the main thread so pressing
        // Home never freezes the UI. The process survives to finish them; the debounced autosave during
        // editing bounds any loss on an immediate hard kill.
        flushThen(showOverlay = false) {}
        flushCanvasAutosave()
        saveSession()
        saveCanvasSession()
        secondary?.persist() // the other pane's note has to be flushed on pause too
        if (pane == Pane.PRIMARY) {
            tabsOrNull?.persist()
            trayOrNull?.persist()
        }
    }

    /**
     * The activity that owned this editor is gone. Its background work, the save and the session
     * write from its pause among it, is handed to [RetiredEditors]: the next activity lets it run
     * to its end, closes it to anything new, and only then builds its own editor.
     */
    fun retire() {
        secondary?.retire()
        closeTranscript()
        transcriptScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        chatBooks.values.forEach { it.close() }
        chatBooks.clear()
        tabChatOpen.clear()
        activeChatDocument = null
        activeChatKey = null
        activeChatBook = null
        trayOrNull?.cast?.stop()
        com.xnotes.platform.PdfExports.forget(pdfReplaced)
        RetiredEditors.inProcess.add(background)
    }

    /** Persist the open canvas, or clear the stored one when a canvas is not what is open.
     *  A canvas from an encrypted folder is never written out: its plaintext must not reach the
     *  session file, so any previous session is overwritten and removed instead.
     *
     *  Never encodes on the calling thread: the debounced autosave above already carries dirty
     *  edits, so this only seeds a session file that was never written (opened but unedited
     *  canvas), off the main thread. */
    private fun saveCanvasSession() {
        val canvas = infiniteOrNull
        if (!canvasOpen || canvas == null || openVaultId != null) {
            // Only a vault session can hold a copy that needs overwriting; ordinary ones unlink.
            canvasSession.clear(secure = openVaultId != null)
            return
        }
        flushCanvasAutosave()
        val doc = canvas.document
        if (doc.dirty || !canvasSession.exists()) {
            val uri = canvasAutosaveUri
            canvasDebounceJob?.cancel()
            if (uri != null) startCanvasWrite(uri, doc, doc.displayName ?: doc.title)
            else autosaveScope.launch(Dispatchers.IO) {
                runCatching { canvasSession.save(doc, writeDocument = true) }
            }
        }
    }

    /** Persist the working session (open document + zoom/scroll) so the next launch
     *  reopens this note where the user left off, unsaved edits included. */
    private fun saveSession() {
        if (!sessionLoaded) return // don't overwrite the saved note before restore has applied
        // Nothing paged on top, or a note sealed in an encrypted folder: wipe rather than persist.
        if (!noteOpen || canvasOpen || openVaultId != null) {
            // Only a vault session can hold a copy that needs overwriting; ordinary ones unlink.
            session.clear(secure = openVaultId != null)
            return
        }
        val contentChanged = contentVersion != lastSessionContentVersion
        lastSessionContentVersion = contentVersion
        if (!contentChanged && session.exists()) {
            // View-only pause (pan/zoom without edits): refresh just the sidecar off-thread
            // instead of snapshotting the whole document on the UI thread.
            val zoom = state.zoom
            val sx = state.scrollX
            val sy = state.scrollY
            val locked = zoomLocked
            val vo = noteViewOverrides
            val dirty = state.document.dirty
            val path = state.document.path
            val displayName = state.document.displayName
            autosaveScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                session.saveViewState(zoom, sx, sy, locked, vo, dirty, path, displayName)
            }
            return
        }
        if (!contentChanged && session.exists()) return
        // Snapshot on the main thread, then write the session off-thread, so saving a big note's
        // session never freezes the UI. Unconditionally when the file is missing: the store
        // re-encodes whatever it is handed, and handing it the live document would put the writer
        // back on the mutating model.
        val snapshot = state.document.snapshot()
        val zoom = state.zoom
        val sx = state.scrollX
        val sy = state.scrollY
        val locked = zoomLocked
        val vo = noteViewOverrides
        autosaveScope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                session.save(snapshot, zoom, sx, sy, locked, vo, writeDocument = contentChanged)
            }
        }
    }

    /** Reopen the last session (document + view state). The heavy load runs off the
     *  main thread; the apply runs on the caller's (main) dispatcher. A no-op when
     *  there is no saved session. Drives the launch loader, so it's safe to await. */
    suspend fun restoreSession() {
        // A canvas was open last time: it takes precedence, since only one document is ever on top.
        val canvasPair = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            if (!canvasSession.exists()) null
            else canvasSession.load()?.let { doc -> doc to doc.path?.let { vaultOf(it) } }
        }
        val canvasDoc = canvasPair?.first
        val canvasVault = canvasPair?.second
        if (canvasDoc != null && canvasVault != null) {
            // The folder is locked at launch (keys live only in memory), so this plaintext snapshot
            // can never be opened. Overwrite it instead of restoring it.
            canvasSession.clear(secure = true)
        } else if (canvasDoc != null) {
            openCanvasDocument(canvasDoc, canvasDoc.path, canvasDoc.displayName, fromSession = true)
            sessionLoaded = true
            return
        }
        val snapPair = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            session.load()?.let { snap -> snap to snap.document.path?.let { vaultOf(it) } }
        }
        val snap = snapPair?.first
        val snapVault = snapPair?.second
        if (snap != null && snapVault != null) {
            // A file left by an older build (or a crash before locking) must not be shown after
            // restart, when the vault key is gone.
            session.clear(secure = true)
        } else if (snap != null) {
            state.document = snap.document
            rebuildPdfSource()
            adoptOpenPdf(snap.document) // track the restored note's temp PDF for later cleanup
            history.clear()
            controller.resetGestureState()
            state.invalidateAllCaches()
            // Prefer this note's own remembered view (folder notes); fall back to the session's
            // saved view for a non-folder/unsaved note; otherwise fit width.
            val saved = viewKey(snap.document.path)?.let { viewStates.get(it) }
            installViewOverrides(saved?.overrides ?: snap.viewOverrides)
            state.pendingInitialView = when {
                saved != null -> InitialView.Restore(saved.zoom, saved.scrollX, saved.scrollY)
                snap.zoom > 0.0 -> InitialView.Restore(snap.zoom, snap.scrollX, snap.scrollY)
                else -> InitialView.FitWidth
            }
            state.didInitialFit = false
            zoomLocked = snap.zoomLocked
            state.zoomLocked = snap.zoomLocked
            state.relayout()
            if (state.viewportW > 0) state.establishInitialView()
            // Resume autosave if the restored note is in the folder. A PDF another app has appended to
            // since is left alone: its edits stay unsaved until the user says to save over it.
            val path = state.document.path
            if (path == null || !isPdfFile(path) || inspectPdf(path) !is com.xnotes.format.XnotesPdf.Inspection.Appended) maybeBindAutosave(path)
            saveTabUiState() // seed this tab with the restored chrome (session zoom lock + launch sidebar)
            refreshContent()
            view.requestRender()
            recoverRecordings(fromSession = true)
        }
        sessionLoaded = true
    }

    private fun refreshView() {
        if (editingTable != null || tableMenu != null) tableChromeTick++
        followNotePeek()
        if (!canvasTouched) settlePdfTextMenu()
        val zp = (state.zoom * 100).roundToInt()
        if (zp != lastZoomPercentSent) {
            lastZoomPercentSent = zp
            zoomPercent = zp
        }
        // Fast path while a pinch/pan is in flight: the toolbar readout follows per frame, but
        // link warming, editor-field re-layout and the text bar wait for settle. Warming parses
        // PDF links off-thread and recomputing the text bar walks the selection per MOVE.
        if (state.zoomingInProgress) {
            pageIndex = state.currentPageIndex()
            return
        }
        pageIndex = state.currentPageIndex()
        warmVisibleLinks(pageIndex)
        if (controller.isEditingText) editingField = controller.editingField()
        refreshTextBar()
        if (viewportLock && !applyingRemoteViewport) {
            val uri = state.document.path ?: ""
            if (uri.isNotEmpty() && com.xnotes.share.companion.CompanionEditors.editors().contains(this)) {
                val key = "$uri|${state.currentPageIndex()}|${state.zoom}|${state.scrollX}|${state.scrollY}"
                if (key != lastViewportSent) {
                    lastViewportSent = key
                    val c = state.viewportToContent(state.clearCenter())
                CompanionService.sendViewport(uri, state.currentPageIndex(), state.zoom, c.x, c.y)
                }
            }
        }
    }

    /** Proactively parse the visible pages' PDF links off-thread (coalesced) so a tap lands on
     *  a warm cache and the link boxes can draw. Cheap and idempotent; the on-tap parse stays
     *  as a fallback for a page tapped before its warm lands. Skipped when the visible set
     *  hasn't changed, so pan/zoom frames don't rebuild the key list every time. */
    private var lastWarmedLinkRange: IntRange? = null
    private var lastWarmedLinkDoc: Any? = null
    private fun warmVisibleLinks(pageIndex: Int) {
        val src = pdfSource ?: return
        val visible = state.visiblePageRange() ?: (pageIndex..pageIndex)
        val doc = state.document
        if (visible == lastWarmedLinkRange && lastWarmedLinkDoc === doc) return
        lastWarmedLinkRange = visible
        lastWarmedLinkDoc = doc
        val keys = ArrayList<Int>(visible.count())
        for (i in visible) doc.pages.getOrNull(i)?.pdfKey?.let { keys += it }
        if (keys.isNotEmpty()) src.warmLinks(keys)
    }

    /** Recompute the floating text style bar's anchor + values (it follows pan/zoom/selection). */
    private fun refreshTextBar() {
        textBar = controller.computeTextBar()
    }

    /** Set the active text box's font family (and the family new boxes are created with). */
    override fun setTextFace(face: FontFace) {
        controller.setTextFace(face)
        refreshTextBar()
    }

    /** Set the active text box's point size (and the size new boxes are created with). */
    override fun setTextPointSize(size: Double) {
        controller.setTextPointSize(size)
        refreshTextBar()
    }

    /** Set the active text box's colour (and the ink new boxes are created with). */
    fun setTextColor(color: Rgba) {
        controller.pickInk(color)
        refreshTextBar()
    }

    fun toggleTextBold() { flowToggleBold(); refreshTextBar() }
    fun toggleTextItalic() { flowToggleItalic(); refreshTextBar() }
    fun toggleTextUnderline() { flowToggleUnderline(); refreshTextBar() }
    fun toggleTextStrike() { flowToggleStrike(); refreshTextBar() }
    fun cycleTextAlign() { flowCycleAlign(); refreshTextBar() }

    override fun updateEditingText(text: String) {
        controller.updateEditingText(text)
    }

    override fun commitText(text: String?) {
        controller.commitTextEdit(text, restoreTool = true)
    }

    /** A one-finger drag over the editor scrolls the page (edit stays open), not the box's own text. */
    override fun panWhileEditing(dxFinger: Float, dyFinger: Float) {
        controller.panWhileEditing(dxFinger.toDouble(), dyFinger.toDouble())
    }

    // --- page styles (paper colour + ruling): document-wide ("All Pages") and per-page ---

    /** The document-wide style override; per-page styles layer on top (see [PageStyle]). */
    val documentStyle: PageStyle get() = state.document.style

    /** The page in view, or null when there is none. */
    val currentPage: Page? get() = state.document.pages.getOrNull(state.currentPageIndex())

    /** The current page's own style override (an empty [PageStyle] when there is no page). */
    val currentPageStyle: PageStyle
        get() = currentPage?.style ?: PageStyle()

    /** The saved All Pages style stamped onto newly created notes (empty ⇒ app built-ins). */
    var newNoteStyle by mutableStateOf(settings.newNoteStyle)
        private set

    /** Save (or, passing an empty style, forget) the All Pages style new notes start with. */
    fun saveNewNoteStyle(style: PageStyle) {
        if (newNoteStyle == style) return
        // New notes copy their template from the library, so adopt one only this note carries.
        style.template?.let { if (TemplateLibrary.entry(it) == null) keepNoteTemplate(it) }
        newNoteStyle = style
        settings = settings.copy(newNoteStyle = style)
        settingsRepo.save(settings)
    }

    /** The flow defaults stamped onto newly created notes: the saved ones, else [factoryFlow]. */
    var newNoteFlow by mutableStateOf(settings.newNoteFlow ?: factoryFlow)
        private set

    /** Save (or, passing [factoryFlow], forget) the flow defaults new notes start with. */
    fun saveNewNoteFlow(defaults: FlowDefaults) {
        if (newNoteFlow == defaults) return
        newNoteFlow = defaults
        settings = settings.copy(newNoteFlow = defaults.takeIf { it != factoryFlow })
        settingsRepo.save(settings)
    }

    /** The saved background stamped onto newly created canvases (null ⇒ app built-ins). */
    var newCanvasBackground by mutableStateOf(settings.newCanvasBackground)
        private set

    /** Save (or, passing null, forget) the background new canvases start with. */
    fun saveNewCanvasBackground(background: com.xnotes.core.infinite.CanvasBackground?) {
        if (newCanvasBackground == background) return
        newCanvasBackground = background
        settings = settings.copy(newCanvasBackground = background)
        settingsRepo.save(settings)
    }

    override fun swatches(role: SwatchRole): List<Rgba> = settings.swatchesFor(role)

    /**
     * A toolbar swatch dot as it paints on the current page: lightness-inverted when the page is
     * color-inverted, so the dot previews the stroke. The armed colour itself stays raw —
     * inversion happens at paint time. Reads [contentVersion] so the dots follow style changes.
     */
    fun swatchDisplayColor(color: Rgba): Rgba {
        contentVersion
        val page = currentPage ?: return color
        return if (page.resolvedInvertColors(state.document)) color.inverted() else color
    }    /** Recolour one circle; notes keep the colours they already use. */
    override fun setSwatch(role: SwatchRole, index: Int, color: Rgba) {
        settings = settings.withSwatch(role, index, color)
        saveSettingsSoon()
    }

    /** A blank document at the user's default page size, custom dimensions included. */
    private fun blankDocument(orientation: Orientation = settings.prefs.defaultPageOrientation): Document {
        val (w, h) = settings.prefs.newPagePixels(orientation = orientation)
        return Document.blankPixels(Document.DEFAULT_NEW_PAGES, w, h).also { it.created = System.currentTimeMillis() }
    }

    /** A new note's page size in mm, for template previews. */
    fun newNotePageMm(orientation: Orientation = settings.prefs.defaultPageOrientation): Pair<Double, Double> {
        val (w, h) = settings.prefs.newPagePixels(orientation = orientation)
        val mmPerPx = 25.4 / com.xnotes.core.model.PageSize.DEFAULT_DPI
        return w * mmPerPx to h * mmPerPx
    }

    /** Stamp the saved new-note defaults (page style + flow config) onto a fresh [doc]. */
    private fun stampNewNoteDefaults(doc: Document): Document {
        doc.style = settings.newNoteStyle
        // A blanket default: new notes start inverted without touching saved styles or old notes.
        if (settings.prefs.invertColorsByDefault) doc.style = doc.style.copy(invertColors = true)
        TemplateLibrary.embed(doc, doc.style.template, imageDir)
        // A default whose template left the library falls back to the built-in ruling.
        doc.style.template?.let { key ->
            if (key != PageTemplates.NONE && !PageTemplates.isBuiltIn(key) && key !in doc.templates && key !in doc.templatePackages) {
                doc.style = doc.style.withTemplate(null, PageTemplates.NONE)
            }
        }
        (settings.newNoteFlow ?: factoryFlow).applyTo(doc.flow)
        return doc
    }

    /** Replace the document-wide ("All Pages") style override, and with it the own styles in [pages]. */
    fun setDocumentStyle(style: PageStyle, pages: Map<Page, PageStyle> = emptyMap()) {
        val prev = state.document.style
        if (prev == style && pages.isEmpty()) return
        TemplateLibrary.embed(state.document, style.template, imageDir)
        state.document.style = style
        for ((page, own) in pages) {
            page.style = own
            state.invalidateBackground(page)
        }
        applyStyleChange(prev, style, state.document.pages.toList())
        onPageStyleChanged?.invoke(
            state.document.pages.mapIndexed { i, p -> Triple<Int, PageStyle?, PageMargins?>(i, p.style, p.margins) },
            state.document.style,
            null,
        )
    }

    /** Set the All Pages template to [key]; [memory] keeps what the note and the pages following it had for the one left. */
    fun setDocumentTemplate(key: String, memory: TemplateMemory) {
        val change = memory.pickForNote(state.document, key)
        setDocumentStyle(change.style, change.pages)
    }

    /** All Pages back to Default: [memory] forgets everything, and the pages following the note lose their settings. */
    fun resetDocumentStyle(memory: TemplateMemory) {
        val change = memory.resetNote(state.document)
        setDocumentStyle(change.style, change.pages)
    }

    /** Set the current page's template to [key] (null follows All Pages); [memory] keeps what it had for the one left. */
    fun setCurrentPageTemplate(key: String?, memory: TemplateMemory) {
        val page = currentPage ?: return
        setCurrentPageStyle(memory.pickForPage(state.document, page, key))
    }

    /** Replace the current page's style override. */
    fun setCurrentPageStyle(style: PageStyle) {
        val page = currentPage ?: return
        val prev = page.style
        if (prev == style) return
        TemplateLibrary.embed(state.document, style.template, imageDir)
        page.style = style
        applyStyleChange(prev, style, listOf(page))
        onPageStyleChanged?.invoke(
            listOf(Triple<Int, PageStyle?, PageMargins?>(state.document.pages.indexOf(page), page.style, null)),
            null,
            null,
        )
    }

    // --- page margins (extra paper on any edge): document-wide ("All Pages") and per-page ---

    /** The document-wide margin override; per-page margins layer on top (see [PageMargins]). */
    val documentMargins: PageMargins get() = state.document.margins

    /** The current page's own margin override (an empty [PageMargins] when there is no page). */
    val currentPageMargins: PageMargins
        get() = state.document.pages.getOrNull(state.currentPageIndex())?.margins ?: PageMargins()

    /** Replace the document-wide ("All Pages") margin override. */
    fun setDocumentMargins(margins: PageMargins) {
        if (state.document.margins == margins) return
        state.document.margins = margins
        applyMarginChange()
        onPageStyleChanged?.invoke(
            state.document.pages.mapIndexed { i, p -> Triple<Int, PageStyle?, PageMargins?>(i, null, p.margins) },
            null,
            state.document.margins,
        )
    }

    /** Replace the current page's margin override. */
    fun setCurrentPageMargins(margins: PageMargins) {
        val page = state.document.pages.getOrNull(state.currentPageIndex()) ?: return
        if (page.margins == margins) return
        page.margins = margins
        applyMarginChange()
        onPageStyleChanged?.invoke(
            listOf(Triple<Int, PageStyle?, PageMargins?>(state.currentPageIndex(), null, page.margins)),
            null,
            null,
        )
    }

    /**
     * Apply a margin change and persist it (dirty -> autosave) — deliberately **not** onto the undo
     * stack, like a style change. A margin resizes the paper, so every cached surface is now the
     * wrong shape: they are dropped rather than repaired, and the document is laid out again.
     */
    private fun applyMarginChange() {
        state.invalidatePageGeometry()
        state.relayout()
        state.document.dirty = true
        refreshContent()
        view.requestRender()
    }

    /** The size pages added to the note take, or null when each takes the size of the page before it. */
    val newPageSize: PageSizeChoice? get() = state.document.newPageSize

    /** Replace [newPageSize]; saved with the note but, like a style change, not an undo step. */
    fun setNewPageSize(size: PageSizeChoice?) {
        if (state.document.newPageSize == size) return
        state.document.newPageSize = size
        state.document.dirty = true
        refreshContent()
    }

    /**
     * Apply a style change to the caches and persist it (dirty -> autosave) — deliberately **not**
     * onto the undo stack. The paper colour is filled live each frame, so a colour-only change just
     * repaints; a ruling change ([pages] are the pages it may affect) rebuilds their background caches.
     */
    private fun applyStyleChange(prev: PageStyle, next: PageStyle, pages: List<Page>) {
        val rulingChanged = prev.template != next.template ||
            prev.patternColor != next.patternColor ||
            prev.spacing != next.spacing ||
            prev.accentColor != next.accentColor ||
            prev.params != next.params ||
            prev.colors != next.colors
        // Inversion repaints everything the caches baked: ruling, ink and highlighter ribbons.
        // Paper fills live each frame, so it needs nothing beyond the generations these bump.
        val invertChanged = prev.invertColors != next.invertColors ||
            prev.invertImages != next.invertImages
        if (rulingChanged || invertChanged) {
            if (pages.size == 1 && !invertChanged) state.invalidateBackground(pages[0]) else state.invalidateAllBackgrounds()
            if (invertChanged) state.invalidateInk()
        } else {
            state.invalidatePaper()
        }
        state.document.dirty = true
        refreshContent()
        view.requestRender()
    }

    // --- export-time style resolution: resolved against the document being exported (which may be a
    //     closed note loaded by URI, or a page subset), not necessarily the open one ---

    private fun exportPaper(doc: Document, page: Page): Rgba {
        val paper = page.resolvedPageColor(doc, state.pageColorOverride) ?: state.palette.paper
        // Color inversion exports what the screen shows: the paper lightness-inverted with the ink.
        return if (page.resolvedInvertColors(doc)) paper.inverted() else paper
    }

    private fun paintExportRuling(doc: Document, page: Page, r: Renderer) {
        val cover = exportFootprint(doc, page)
        // [r] is already wrapped for the page's colour inversion, so raw paper and strip colours
        // go through it and invert with the ruling.
        val paper = page.resolvedPageColor(doc, state.pageColorOverride) ?: state.palette.paper
        paintPaperStrips(r, page.paperStrips(doc, paper))
        TemplateLibrary.paint(r, doc, page, cover, cover)
        com.xnotes.core.model.OmissionPaint.paint(r, doc, page)
    }

    /** Paint [page]'s margin and room colours over its paper, inverted with the page's content. */
    private fun paintPaperStripsFor(r: Renderer, doc: Document, page: Page) {
        val paper = page.resolvedPageColor(doc, state.pageColorOverride) ?: state.palette.paper
        val strips = page.paperStrips(doc, paper)
        if (strips.isEmpty()) return
        val painted = if (page.resolvedInvertColors(doc)) {
            strips.map { com.xnotes.core.model.PaperStrips(it.rects, it.color.inverted()) }
        } else strips
        paintPaperStrips(r, painted)
    }

    /** [page]'s whole paper in page space, margins included, resolved against [doc] (export/thumbnails). */
    private fun exportFootprint(doc: Document, page: Page): com.xnotes.core.geometry.Rect {
        val i = page.insets(doc)
        return com.xnotes.core.geometry.Rect(-i.left, -i.top, i.left + page.width + i.right, i.top + page.height + i.bottom)
    }

    private fun refreshContent() {
        republishFlowIfStale()
        canUndo = history.canUndo
        canRedo = history.canRedo
        pageCount = state.document.pages.size
        dirty = state.document.dirty
        title = state.document.title
        contentVersion++
        AudioPlayback.closeIfGone(this)
        refreshView()
        refreshSearch()
        if (autosaveUri != null && state.document.dirty) scheduleAutosave()
    }

    // --- side panel ---

    /** A live snapshot of the document's pages, for the side panel (recompose keyed on [contentVersion]). */
    fun pagesSnapshot(): List<Page> = state.document.pages.toList()

    fun pageAt(index: Int): Page? = state.document.pages.getOrNull(index)

    /** The side panel's tab; the panel's own button opens it on Pages. */
    var sidePanelTab by mutableStateOf(SidePanelTab.PAGES)

    /** Bumped to send focus to the search field, its tab open already or not. */
    var searchFocusTick by mutableStateOf(0)
        private set

    /** The tab the panel goes back to when search closes. */
    private var tabBeforeSearch = SidePanelTab.PAGES

    /** Whether the side panel is showing search instead of its tabs. */
    val searchOpen: Boolean get() = sidebarVisible && sidePanelTab == SidePanelTab.SEARCH

    /** Shows the side panel's search with its field focused (Ctrl+F, the toolbar's Search). */
    fun openSearch() {
        if (sidePanelTab != SidePanelTab.SEARCH) tabBeforeSearch = if (sidebarVisible) sidePanelTab else SidePanelTab.PAGES
        sidePanelTab = SidePanelTab.SEARCH
        sidebarVisible = true
        searchFocusTick++
    }

    /** Search gives the panel back to its tabs, where it was before. */
    fun closeSearch() {
        if (sidePanelTab == SidePanelTab.SEARCH) sidePanelTab = tabBeforeSearch
    }

    /** The toolbar's Search: opens search, or puts the panel away when search is what it shows. */
    fun toggleSearch() {
        if (searchOpen) {
            sidebarVisible = false
            sidePanelTab = tabBeforeSearch
        } else {
            openSearch()
        }
    }

    // --- search (the side panel's Search tab) ---

    var searchQuery by mutableStateOf("")
        private set
    var searchMatchCase by mutableStateOf(false)
        private set
    var searchWholeWords by mutableStateOf(false)
        private set

    /** The open search's matches so far; null while the tab is closed or the query empty. */
    var searchResults by mutableStateOf<SearchResults?>(null)
        private set

    /** The match prev and next step from, tinted stronger on its page. */
    var searchCurrent by mutableStateOf<SearchHit?>(null)
        private set

    private var search: SearchSession? = null

    /** The page a scan started from, which its first match is picked after. */
    private var searchFrom = 0

    /** The match to stay on when a scan reruns because the note changed. */
    private var searchKeep: SearchHit? = null
    private var searchStampSeen = 0L

    /** A fresh query's first match is brought into view once it is known (an edit's rerun stays put). */
    private var searchReveal = false

    private val searchUi = object : com.xnotes.core.search.UiThread {
        private val handler = android.os.Handler(android.os.Looper.getMainLooper())

        override fun post(r: Runnable) {
            handler.post(r)
        }

        override fun postDelayed(r: Runnable, delayMs: Long) {
            handler.postDelayed(r, delayMs)
        }

        override fun cancel(r: Runnable) {
            handler.removeCallbacks(r)
        }
    }

    /** What a search of this note reads: [src] for the PDF, the live model for the rest. */
    private fun searchCorpus(src: com.xnotes.platform.PdfSource?) = object : SearchCorpus {
        override fun pdfPages(): IntArray = state.document.pages.let { ps -> IntArray(ps.size) { ps[it].pdfKey ?: -1 } }

        override fun typedTexts(): List<TypedText> {
            republishFlowIfStale()
            return TypedTexts.of(state.document.pages, state.document.flow, publishedFlow?.frame)
        }

        override fun pdfText(index: Int): SearchText? = src?.searchText(index)
    }

    /** The Search tab came into view: a session starts, looking for the query it last had. */
    fun openSearchSession() {
        if (search != null) return
        search = SearchSession(searchCorpus(pdfSource), searchUi, searchWorker).also { it.onResults = ::onSearchResults }
        searchStampSeen = searchStamp()
        runSearch(now = true)
    }

    /** The Search tab went away: the session ends, letting go of the texts it read and its tints. */
    fun closeSearchSession() {
        search?.close()
        search = null
        searchResults = null
        searchCurrent = null
        searchKeep = null
        searchTints.show(null, null)
    }

    fun searchFor(text: String) {
        if (text == searchQuery) return
        searchQuery = text
        runSearch(now = false)
    }

    fun toggleSearchMatchCase() {
        searchMatchCase = !searchMatchCase
        runSearch(now = true)
    }

    fun toggleSearchWholeWords() {
        searchWholeWords = !searchWholeWords
        runSearch(now = true)
    }

    /** Steps to the next match, or back to the one before, round the ends. */
    fun searchStep(forward: Boolean) {
        val r = searchResults ?: return
        if (r.count == 0) return
        val i = searchCurrent?.let(r::indexOf)?.takeIf { it >= 0 }
        val next = when {
            i == null -> r.firstFrom(state.currentPageIndex())?.takeIf { it >= 0 } ?: 0
            forward -> (i + 1) % r.count
            else -> (i - 1 + r.count) % r.count
        }
        showSearchHit(r.hit(next))
    }

    /** Makes [hit] the current match and brings it into view. */
    fun showSearchHit(hit: SearchHit) {
        searchCurrent = hit
        searchReveal = false
        searchTints.show(searchResults, hit)
        searchTints.reveal(hit)
    }

    private fun runSearch(now: Boolean, keep: SearchHit? = null) {
        val s = search ?: return
        searchKeep = keep
        searchReveal = keep == null
        searchFrom = keep?.page ?: state.currentPageIndex()
        s.search(SearchQuery(searchQuery, searchMatchCase, searchWholeWords), searchFrom, now)
    }

    private fun onSearchResults(r: SearchResults?) {
        searchResults = r
        val was = searchCurrent
        if (r == null) {
            searchCurrent = null
        } else if (was == null || r.indexOf(was) < 0) {
            val keep = searchKeep
            val kept = keep?.let { k -> r.hitsOn(k.page).firstOrNull { it.target == k.target && it.sourceStart == k.sourceStart } }
            val i = if (kept != null) r.indexOf(kept) else r.firstFrom(searchFrom)
            searchCurrent = if (i != null && i >= 0) r.hit(i) else null
            if (searchCurrent != null) searchKeep = null
        }
        val current = searchCurrent
        searchTints.show(r, current)
        if (searchReveal && current != null) {
            searchReveal = false
            searchTints.reveal(current)
        }
    }

    /** Changes whenever what a search reads does: the flow, the page list, a text box. */
    private fun searchStamp(): Long {
        var stamp = flowStamp()
        for (p in state.document.pages) {
            stamp = stamp * 31 + System.identityHashCode(p) + (p.pdfKey ?: -1)
            for (item in p.items) {
                if (item is com.xnotes.core.model.TextItem) stamp = stamp * 31 + System.identityHashCode(item) + item.text.hashCode()
            }
        }
        return stamp
    }

    /** Looks again when an edit changed what the open search reads, staying on the match it was on. */
    private fun refreshSearch() {
        if (search == null) return
        val stamp = searchStamp()
        if (stamp == searchStampSeen) return
        searchStampSeen = stamp
        runSearch(now = false, keep = searchCurrent)
    }

    /**
     * A page's display height/width ratio (rotation-aware). The side panel reserves each thumbnail
     * row's height from this so rows don't grow when their bitmap finishes loading — that resizing
     * was what made the scrollbar thumb wobble while scrolling (its size is derived from the
     * visible rows' heights).
     */
    fun pageAspectRatio(page: Page): Float = (state.displayH(page) / state.displayW(page)).toFloat()

    /**
     * Renders a page to a thumbnail bitmap (paper + PDF/template background + items). [active] is
     * polled before the costly steps (PDF background, each item) so a render abandoned mid-flight —
     * the side-panel row scrolled out of view — bails out instead of burning CPU the scroll needs.
     * [lineFloor] is the template's thinnest line in output px.
     */
    fun renderThumbnail(page: Page, widthPx: Int, active: () -> Boolean = { true }, forExport: Boolean = false, lineFloor: Double = 0.0): android.graphics.Bitmap? {
        val cover = state.footprint(page)
        val scale = widthPx / cover.w
        val w = widthPx.coerceAtLeast(1)
        val h = (cover.h * scale).toInt().coerceAtLeast(1)
        val surface = com.xnotes.platform.AndroidRasterSurface.create(w, h)
        val paper = state.paperColor(page)
        surface.fill(paper)
        val r = surface.renderer()
        r.scale(scale, scale)
        r.translate(-cover.left, -cover.top)
        paintPaperStripsFor(r, state.document, page)
        if (!active()) return null
        // Paints the PDF page too, not just the ruling.
        com.xnotes.platform.PdfSource.withPriority(com.xnotes.platform.PdfPriority.THUMBNAIL) {
            paintBackground(page, r, scale, cover, lineFloor / scale)
        }
        val items = itemsSnapshot(page).filter { it.omittedBy == 0 }.let { if (forExport) it.forExport() else it }
        val under = PageLayers.underText(items)
        for (i in 0 until under) items[i].paint(r)
        state.paintFlow?.invoke(page, r, cover)
        (r as? com.xnotes.platform.AndroidRenderer)?.let { ar ->
            ar.mathPace = com.xnotes.platform.MathRendering.Pace.STILL
            state.paintMath?.invoke(page, ar, cover)
            if (ar.standIns > 0) thumbsAwaitMath = true
        }
        for (i in under until items.size) {
            if (!active()) return null
            items[i].paint(r)
        }
        // Painting built this page's ribbons, and the grid renders pages nowhere near the viewport.
        // Register it so the frame loop's sweep reclaims them like any other off-band page.
        state.noteGeometryBuilt(page)
        return surface.bitmap
    }

    /**
     * A defensive copy of a page's items: thumbnails render off the main thread, so iterating
     * [Page.items] directly can race a main-thread edit and throw [ConcurrentModificationException].
     * Retries a few times (an edit is momentary), then gives up rather than crash — a dropped frame
     * re-renders on the next [contentVersion] bump.
     */
    private fun itemsSnapshot(page: Page): List<CanvasItem> {
        val layers = state.document.layers
        val allShown = layers.isDefault
        repeat(8) {
            try {
                val items = page.items
                val out = ArrayList<CanvasItem>(items.size)
                if (allShown) {
                    out.addAll(items)
                } else {
                    for (item in items) if (layers.shows(item)) out.add(item)
                }
                return out
            } catch (_: java.util.ConcurrentModificationException) {
                // a main-thread edit landed mid-copy; retry
            }
        }
        return emptyList()
    }

    /** An already-rendered side-panel thumbnail for [page] at the current content, or null. */
    fun cachedPageThumbnail(page: Page): ImageBitmap? = synchronized(pageThumbs) {
        if (pageThumbsVersion != contentVersion) {
            pageThumbs.evictAll()
            pageThumbsVersion = contentVersion
        }
        pageThumbs.get(page)
    }

    /**
     * The side-panel thumbnail for [page], rendered off the main thread and cached so scrolling the
     * panel reuses bitmaps instead of re-rendering each page on every pass — that re-render churn
     * (heap allocation + GC) was what made the panel scroll janky. Keyed by page identity, so a
     * reorder keeps it; dropped wholesale when [contentVersion] moves (see [cachedPageThumbnail]).
     */
    suspend fun pageThumbnail(page: Page, widthPx: Int): ImageBitmap? {
        val generation = thumbnailGeneration
        val version = contentVersion
        cachedPageThumbnail(page)?.let { return it }
        return withContext(Dispatchers.Default) {
            cachedPageThumbnail(page)?.let { return@withContext it }
            // Render in page space sized so the rotated result lands at [widthPx] wide.
            val renderW = (state.outerW(page) * (widthPx / state.displayW(page))).roundToInt().coerceAtLeast(1)
            val bmp = renderThumbnail(page, renderW, active = { isActive && isCurrentThumbnail(generation) }, lineFloor = 1.0)
                ?.let { rotateForView(it) } ?: return@withContext null
            synchronized(pageThumbs) {
                if (!isActive || !isCurrentThumbnail(generation) || version != contentVersion) {
                    bmp.recycle()
                    null
                } else {
                    bmp.asImageBitmap().also { pageThumbs.put(page, it) }
                }
            }
        }
    }

    /** [page] as it is cast, [longPx] on its long side, rendered off the main thread. */
    suspend fun castPage(page: Page, longPx: Int): android.graphics.Bitmap? = withContext(Dispatchers.Default) {
        val scale = longPx / maxOf(state.outerW(page), state.outerH(page))
        renderThumbnail(page, (state.outerW(page) * scale).roundToInt().coerceAtLeast(1), active = { noteOpen })?.let { rotateForView(it) }
    }

    /** Rotate a page-space bitmap by the view rotation, for thumbnails that mirror the canvas. */
    private fun rotateForView(bmp: android.graphics.Bitmap): android.graphics.Bitmap {
        val deg = viewSettings.rotation
        if (deg == 0) return bmp
        val m = android.graphics.Matrix().apply { postRotate(deg.toFloat()) }
        return android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }

    fun addBookmark(label: String) {
        state.document.bookmarks.add(Bookmark(state.currentPageIndex(), label))
        bookmarksChanged()
    }

    /** Bookmark page [index], or take its bookmarks off, with Undo, when it has some. */
    fun toggleBookmark(index: Int) {
        val marks = state.document.bookmarks
        val taken = marks.withIndex().filter { it.value.page == index }
        if (taken.isEmpty()) {
            marks.add(Bookmark(index, appContext.getString(R.string.page_n, index + 1)))
        } else {
            for ((slot, _) in taken.asReversed()) marks.removeAt(slot)
            say(appContext.getString(R.string.bookmark_removed), appContext.getString(R.string.undo) to {
                for ((slot, mark) in taken) marks.add(slot.coerceAtMost(marks.size), mark)
                bookmarksChanged()
            })
        }
        bookmarksChanged()
    }

    private fun bookmarksChanged() {
        state.document.dirty = true
        bookmarkVersion++
        dirty = true
        view.requestRender()
    }

    fun renameBookmark(mark: Bookmark, label: String) {
        val found = state.document.bookmarks.firstOrNull { it === mark } ?: return
        if (label.isBlank() || label == found.label) return
        found.label = label
        state.document.dirty = true
        bookmarkVersion++
        dirty = true
    }

    fun removeBookmark(mark: Bookmark) {
        val i = state.document.bookmarks.indexOfFirst { it === mark }
        if (i < 0) return
        state.document.bookmarks.removeAt(i)
        bookmarksChanged()
    }

    // --- file operations (SAF streams provided by the activity) ---

    /**
     * Open the note at [uri], driving the "Opening note…" dialog via [opening]. The heavy part is
     * [DocumentCodec.read] streaming a (possibly large) embedded PDF out to a temp file; on the main
     * thread that would freeze the UI and stall the spinner, so only the read runs on IO and the
     * document swap ([replaceDocument], which only invalidates caches and requests an off-thread
     * render) stays on the caller's main thread. A newer request makes an older one stale instead
     * of ignoring it: a tab tap must always win over a slower read started earlier, or the pane
     * would swap to that older document (and its viewport) while the user is already working.
     * [cancelOpenInProgress] invalidates the current request outright.
     */
    suspend fun openAsync(uri: String, name: String? = null) {
        val request = beginOpen(uri)
        val t0 = System.nanoTime()
        var readMs = -1L
        try {
            vaultPrompt = null
            pendingVaultOpen = null
            // A tab switch commonly returns to a document decoded moments ago. Reuse its model
            // instead of re-reading and parsing the ZIP; replaceDocument still resets render caches,
            // history, gestures and applies the remembered viewport as for any normal open.
            // A locked folder must still prompt even when its document is cached in memory.
            val vaultId = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vaultOf(uri) }
            if (!isCurrentOpen(request)) return
            if (vaultId != null && !com.xnotes.crypto.VaultSession.isUnlocked(vaultId)) {
                vaultPrompt = vaultId
                pendingVaultOpen = PendingVaultOpen(uri, name, canvas = false, vaultId)
                message = appContext.getString(R.string.err_vault_locked)
                return
            }
            val cached = inactiveDocuments.remove(uri)
            if (cached != null) {
                // No suspension follows, so the check cannot become stale before the swap.
                if (!isCurrentOpen(request)) {
                    inactiveDocuments[uri] = cached
                    return
                }
                val wasCanvas = leaveCanvasForPagedNote()
                openVaultId = vaultId
                replaceDocument(cached, saveTabUi = !wasCanvas)
                maybeBindAutosave(uri)
                noteOpen = true
                indexOpenedNote(uri, cached, name)
                rememberOpened(uri, name)
                state.lastOpenReadMs = 0L
                state.lastOpenTotalMs = 0L
                return
            }
            val readStart = System.nanoTime()
            var fileBytes = -1L
            val timing = com.xnotes.format.DocumentCodec.ReadTiming()
            val doc = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                fileBytes = fileSizeOf(uri)
                readXnote(uri, timing)?.also { it.created = settleCreated(uri, it.created, vaultId) }
            }
            readMs = (System.nanoTime() - readStart) / 1_000_000
            if (!isCurrentOpen(request)) {
                // A newer tab/document has already been chosen. Release the temporaries this
                // stale read produced and leave the pane alone.
                doc?.let { discardWorkFile(it.pdfFile); deleteImageTemps(it) }
                return
            }
            state.lastOpenInflateMs = timing.inflateMs
            state.lastOpenParseMs = timing.parseMs
            state.lastOpenAssetsMs = timing.assetsMs
            state.lastOpenCompactMs = timing.compactMs
            android.util.Log.i(
                "xnotes.save",
                "open read ${readMs}ms = inflate ${timing.inflateMs} + parse ${timing.parseMs}" +
                    " + assets ${timing.assetsMs} + compact ${timing.compactMs}, $fileBytes bytes",
            )
            if (doc == null) { message = appContext.getString(R.string.err_open_that_note); return }
            doc.path = uri
            doc.displayName = name
            doc.dirty = false
            openVaultId = vaultId
            val wasCanvas = leaveCanvasForPagedNote()
            replaceDocument(doc, saveTabUi = !wasCanvas)
            state.openFileBytes = fileBytes
            state.lastSaveBytes = fileBytes // the on-disk size, until the first autosave rewrites it
            maybeBindAutosave(uri) // resume autosaving if this note lives in the granted folder
            noteOpen = true // push the editor on top of backstage (only on a successful open)
            indexOpenedNote(uri, doc, name)
            rememberOpened(uri, name)
        } catch (e: XNoteFormatException) {
            if (isCurrentOpen(request)) message = appContext.getString(R.string.err_not_xnotes)
        } catch (e: Exception) {
            if (isCurrentOpen(request)) message = appContext.getString(R.string.err_open_note)
        } finally {
            if (isCurrentOpen(request)) {
                // Record the timings for the debug overlay, so a genuinely fast open (read < 160ms,
                // no spinner) can be told apart from a bug where the spinner is wrongly skipped.
                state.lastOpenReadMs = readMs
                state.lastOpenTotalMs = (System.nanoTime() - t0) / 1_000_000
                finishOpen(request)
            }
        }
    }

    private fun beginOpen(uri: String): Int {
        openCancelled.set(false)
        pendingOpenUri = uri
        opening = true
        return openGeneration.incrementAndGet()
    }

    private fun isCurrentOpen(request: Int): Boolean = request == openGeneration.get()

    private fun finishOpen(request: Int) {
        if (!isCurrentOpen(request)) return
        opening = false
        pendingOpenUri = null
    }

    /** Aborts an in-flight open (the dialog's Cancel or a tab selection) so its note is discarded. */
    fun cancelOpenInProgress() {
        openCancelled.set(true)
        openGeneration.incrementAndGet()
        opening = false
        pendingOpenUri = null
    }

    /** Whether the last open was cancelled rather than failing. */
    val openWasCancelled: Boolean get() = openCancelled.get()

    /** A PDF another app has written to since xnotes last did; [staged] is the private copy made of it, when finding out took one. */
    private class PdfChangedElsewhere(val staged: java.io.File?) : Exception()

    /** A PDF that was changed in another app, waiting for the user to say which version to keep. */
    class PdfConflict internal constructor(val uri: String, val name: String?, internal val staged: java.io.File?)

    /** Set when an open met a PDF changed in another app; the activity asks, and answers through one of the three below. */
    var pdfConflict by mutableStateOf<PdfConflict?>(null)
        private set

    /** Cancel: back to the explorer, the file untouched. */
    fun leavePdfConflict() {
        pdfConflict?.staged?.delete()
        pdfConflict = null
    }

    /**
     * Keep editing in xnotes: the note of ours inside the PDF opens, as holding changes the file
     * does not have, so the next save writes the PDF whole and the other app's changes go with it.
     */
    suspend fun keepOurPdf() {
        val conflict = pdfConflict ?: return
        pdfConflict = null
        try {
            val doc = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val staged = conflict.staged
                // Appended to: our file is whole underneath, read from the private copy made of it.
                // Rewritten: the note is wherever that app put it, and PdfBox reads it out.
                if (staged == null) {
                    appContext.contentResolver.openInputStream(android.net.Uri.parse(conflict.uri))?.use { input ->
                        val tmp = java.io.File.createTempFile("ours", ".pdf", saveTmpDir)
                        try {
                            java.io.FileOutputStream(tmp).use { input.copyTo(it, 64 * 1024) }
                            noteCarriedBy(tmp)
                        } finally {
                            tmp.delete()
                        }
                    }?.let { note ->
                        try {
                            java.io.FileInputStream(note).use { codec.read(it, pdfDir, imageDir) }
                        } finally {
                            note.delete()
                        }
                    }
                } else {
                    val note = java.io.File.createTempFile("ours", ".xnote", saveTmpDir)
                    try {
                        if (!com.xnotes.platform.PdfNote.extract(staged, note, exportMemory())) null
                        else java.io.FileInputStream(note).use { codec.read(it, pdfDir, imageDir) }
                    } finally {
                        note.delete()
                    }
                }
            } ?: run {
                message = appContext.getString(R.string.err_open_note)
                return
            }
            doc.path = conflict.uri
            doc.displayName = conflict.name
            doc.dirty = true // holding changes the file does not have yet, so the next save writes them
            openVaultId = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vaultOf(conflict.uri) }
            replaceDocument(doc)
            maybeBindAutosave(conflict.uri)
            noteOpen = true
            rememberOpened(conflict.uri, conflict.name)
            dirty = true
            refreshContent() // starts the save, for a note that autosaves
        } finally {
            conflict.staged?.delete()
        }
    }

    /**
     * Keep the other app's changes: the PDF as it stands, without our note, becomes a plain PDF
     * again and opens as one. The ink of ours it shows is part of its pages from here on.
     */
    suspend fun keepTheirPdf() {
        val conflict = pdfConflict ?: return
        pdfConflict = null
        opening = true
        val plain = try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    com.xnotes.platform.PdfExports.locked(conflict.uri) {
                        val current = conflict.staged ?: java.io.File.createTempFile("theirs", ".pdf", saveTmpDir).also { copy ->
                            appContext.contentResolver.openInputStream(android.net.Uri.parse(conflict.uri))!!.use { input ->
                                java.io.FileOutputStream(copy).use { input.copyTo(it, 64 * 1024) }
                            }
                        }
                        val stripped = java.io.File.createTempFile("plain", ".pdf", saveTmpDir)
                        try {
                            com.xnotes.platform.PdfNote.strip(current, stripped, exportMemory())
                            val name = conflict.name ?: queryDisplayName(android.net.Uri.parse(conflict.uri)).orEmpty()
                            com.xnotes.platform.PdfExports.replace(conflict.uri, name, stripped).also {
                                if (it) com.xnotes.platform.PdfExports.fresh(conflict.uri)
                            }
                        } finally {
                            stripped.delete()
                            current.delete()
                        }
                    }
                }.getOrDefault(false)
            }
        } finally {
            opening = false
        }
        if (plain) openAsync(conflict.uri, conflict.name) else message = appContext.getString(R.string.err_open_note)
    }

    /** A note being made of a PDF changed in another app, waiting for the user to say which version; [several] in a batch. */
    class PdfVersionQuestion internal constructor(val several: Boolean, internal val reply: kotlinx.coroutines.CompletableDeferred<PdfVersion?>)

    /** Set while Make a note or Convert to note waits on that answer; the activity asks, and answers through [answerPdfVersion]. */
    var pdfVersionQuestion by mutableStateOf<PdfVersionQuestion?>(null)
        private set

    /** The user's answer; null is Cancel, which makes no note. */
    fun answerPdfVersion(version: PdfVersion?) {
        pdfVersionQuestion?.reply?.complete(version)
    }

    /**
     * The version notes are made from in one job. The user is asked the first time a PDF changed in
     * another app is met ([PdfChangedElsewhere]), and the answer stands for the rest of the job.
     */
    private inner class VersionPick(private val several: Boolean) {
        private var picked: PdfVersion? = null

        /** Runs [work] with the pick. Null when it makes nothing, or the user cancels, which cancels the job. */
        suspend fun <T> make(work: (PdfVersion?) -> T?): T? = try {
            work(picked)
        } catch (e: PdfChangedElsewhere) {
            val reply = kotlinx.coroutines.CompletableDeferred<PdfVersion?>()
            pdfVersionQuestion = PdfVersionQuestion(several, reply)
            picked = try {
                reply.await()
            } finally {
                pdfVersionQuestion = null
            }
            if (picked == null) {
                importCancelled.set(true)
                null
            } else {
                work(picked)
            }
        }
    }

    /** Serialize the live document for a companion fetch (null when it fails). */
    fun syncSnapshotBytes(): ByteArray? = try {
        synchronized(saveLock) {
            ByteArrayOutputStream().also { codec.write(state.document, it) }.toByteArray()
        }
    } catch (_: Throwable) {
        null
    }

    /** Repaint after a remote sync apply. */
    fun syncRepaint() {
        view.requestRender()
    }

    /**
     * Sync hook: fired for every explicit local image insert so the bridge can
     * send the bytes and submit a matching `add_image` op. Remote image ops
     * apply directly and never fire this.
     */
    var onImageInserted: ((pageIndex: Int, item: com.xnotes.core.model.ImageItem) -> Unit)? = null

    /**
     * Sync hook: fired for every explicit local audio insert (attached file or
     * finished recording) so the bridge can send bytes + peaks and submit a
     * matching `add_audio` op. Remote audio ops apply directly and never fire this.
     */
    var onAudioInserted: ((pageIndex: Int, item: com.xnotes.core.model.AudioItem) -> Unit)? = null

    /**
     * Sync hook: the whole file changed shape beyond ops (PDF joined, cover
     * set). The bridge pushes the full bytes; the far side reloads.
     */
    var onFileContentReplaced: (() -> Unit)? = null

    /**
     * Sync hook: one local history step (undo or redo) just applied. The
     * bridge translates content items (text/table/image/audio) into granular
     * uid-keyed ops and returns true when nothing remains for the pushFile
     * fallback. Strokes, markups and pages keep their own undo paths.
     */
    var onHistoryStepSync: ((command: Command) -> Boolean)? = null

    /**
     * Sync hook: a fresh local markup commit (add/remove/retype/note), as
     * (added page→markups, removed page→ids). Remote markup ops apply
     * directly and never fire this.
     */
    var onMarkupsChanged: ((
        added: List<Pair<Int, com.xnotes.core.model.TextMarkup>>,
        removedIds: List<Pair<Int, String>>,
    ) -> Unit)? = null

    /**
     * Sync hook: a fresh local page-style/margin commit (all-pages or
     * current page), as per-page (index, style, margins) plus the
     * document-wide defaults. Styles ride no undo stack, so unlike ops this
     * fires on every set, not on undo. Remote applies never fire this.
     */
    var onPageStyleChanged: ((
        entries: List<Triple<Int, com.xnotes.core.model.PageStyle?, com.xnotes.core.model.PageMargins?>>,
        docStyle: com.xnotes.core.model.PageStyle?,
        docMargins: com.xnotes.core.model.PageMargins?,
    ) -> Unit)? = null

    /** Open a note-link target: a local URI. */
    fun openNoteLink(targetId: String, page: Int = 0) {
        // NoteLinkItem cards carry their page; markup links open the target's first page.
        onOpenNoteLink?.invoke(targetId, page)
            ?: say(appContext.getString(R.string.note_link_cannot_open))
    }

    /** Refresh page chrome after a remote structural apply (page add/remove, room size). */
    fun syncStructureChanged() {
        refreshContent()
        view.requestRender()
    }

    /** Repaint just the remote live overlay's damage (cheap partial frame). */
    fun syncLiveRender(rect: com.xnotes.core.geometry.Rect?) {
        view.requestLiveRender(rect)
    }

    fun save(output: OutputStream, uri: String, name: String? = null) {
        try {
            synchronized(saveLock) { codec.write(state.document, output) }
            state.document.path = uri
            openVaultId = vaultOf(uri)
            if (name != null) state.document.displayName = name
            state.document.dirty = false
            maybeBindAutosave(uri) // saving into the folder makes it autosave thereafter
            refreshContent()
            invalidateThumb(uri) // content changed; re-render its tile next time it's shown
            indexLinks(uri, state.document)
            indexLlmNote(uri, state.document, state.document.displayName ?: state.document.title)
        } catch (e: Throwable) {
            // Throwable, not Exception: an OutOfMemoryError mid-encode must surface a message, not crash.
            message = appContext.getString(R.string.err_save_note)
        }
    }

    /**
     * Save the current document over its existing SAF file at [uri] via [writeNoteSafely], so a
     * failed encode never truncates the note, then run [onDone] on the main thread with whether the
     * bytes landed. A failure shows a message, and lets the caller fall back to a Save-As picker.
     *
     * The write goes out on [autosaveScope] + IO like every other save here. Doing it inline was an
     * ANR: an explicit save targets whatever the system picker handed over, and openOutputStream on
     * a cloud provider is an untimed binder call into that provider's process.
     */
    fun saveToThen(uri: String, onDone: (Boolean) -> Unit) {
        noteDebounceJob?.cancel() // this write supersedes a pending debounce
        val doc = state.document
        val startNs = System.nanoTime()
        // Pointers, on the main thread: the writer gets its own page lists over the live items.
        val snapshot = doc.snapshot()
        state.lastSaveSnapshotMs = msSince(startNs)
        // Clean from here, not once the bytes land; see [startNoteWrite] for why.
        val wasDirty = doc.dirty
        doc.dirty = false
        dirty = false
        savingNote = true
        val pending = noteWriteJob // captured, so the join below is on the previous write, not itself
        noteWriteJob = autosaveScope.launch {
            pending?.join() // a write already going out finishes first rather than racing this one
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                writeNoteSafely(uri, snapshot)
            }
            savingNote = false
            if (ok) {
                // The note may have been switched while the bytes were going out; only the document
                // this save belongs to may have its path and autosave binding touched.
                if (state.document === doc) {
                    doc.path = uri
                    // Save As can move a note into or out of a vault; keep session sealing in step.
                    openVaultId = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vaultOf(uri) }
                    maybeBindAutosave(uri)
                    refreshContent()
                }
                invalidateThumb(uri)
            } else {
                if (wasDirty && state.document === doc) { doc.dirty = true; dirty = true }
                message = appContext.getString(R.string.err_save_note)
            }
            state.lastSaveTotalMs = msSince(startNs)
            onDone(ok)
        }
    }

    // --- explorer thumbnails & document identity ---

    /**
     * Canonical identity of a document — provider authority + document id — so the same file
     * reached as a tree URI (the in-app explorer / a folder note) and as a plain document URI
     * (the system "Open…" picker) maps to one key. Shared by the per-note view state ([viewKey])
     * and the creation-time store. Falls back to the raw string for non-document URIs.
     */
    internal fun documentKey(uri: String): String = runCatching {
        val u = android.net.Uri.parse(uri)
        "${u.authority}|${android.provider.DocumentsContract.getDocumentId(u)}"
    }.getOrDefault(uri)

    /**
     * Identity of a note file for the link graph: authority + document id, so the
     * same file picked through different URI forms (tree child vs open-document)
     * still resolves to one node.
     */
    fun graphKey(uri: String): String = documentKey(uri)

    /** The storage display name for a document/tree URI (no extension stripped), or null. */
    private fun rawDisplayName(uri: android.net.Uri): String? = runCatching {
        appContext.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (i >= 0) c.getString(i) else null
            } else null
        }
    }.getOrNull()

    /**
     * A document's logical display name. Outside an encrypted folder this is the storage name;
     * for an obfuscated vault, the physical encrypted name is decrypted back to the real name
     * (with any sync-conflict suffix). Never exposes the ciphertext as an editor tab/title.
     */
    private fun queryDisplayName(uri: android.net.Uri): String? {
        val raw = rawDisplayName(uri) ?: return null
        val root = browseRoot ?: return raw
        val id = runCatching { android.provider.DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return raw
        val parent = id.substringBeforeLast('/', "")
        if (parent.isEmpty() || parent == id) return raw
        val vdir = vaultDirFor(root, parent) ?: return raw
        val key = com.xnotes.crypto.VaultSession.key(vdir.vaultId) ?: return raw
        val isDir = runCatching {
            appContext.contentResolver.getType(uri) == android.provider.DocumentsContract.Document.MIME_TYPE_DIR
        }.getOrDefault(false)
        return if (isDir) {
            com.xnotes.crypto.VaultCrypto.decryptDirName(key, vdir.dirId, raw)?.let { (name, childDirId) ->
                vaultDirCache["$root|$id"] = childDirId
                name
            }
        } else {
            com.xnotes.crypto.VaultCrypto.decryptFileName(key, vdir.dirId, raw)?.let { base ->
                com.xnotes.core.vault.VaultNames.displayName(base, raw)
            }
        }
    }

    /** The first page of a loaded document rendered to a [sidePx]×[sidePx] tile, cropped to the page
     *  top (the square surface clips the overflow). Uses [itemsSnapshot] because the close-hook renders
     *  the live document off-thread, which a main-thread edit can mutate underneath it. [filter] and
     *  [rotation] are the note's own View settings resolved against the global defaults. */
    private fun renderDocThumbnailSquare(doc: Document, sidePx: Int, filter: com.xnotes.canvas.PdfPageFilter, rotation: Int = 0): android.graphics.Bitmap? {
        val page = doc.pages.firstOrNull() ?: return null
        val side = sidePx.coerceAtLeast(1)
        val cover = exportFootprint(doc, page)
        val turned = rotation == 90 || rotation == 270
        val shownW = if (turned) cover.h else cover.w
        val shownH = if (turned) cover.w else cover.h
        // An upright page shows its top across the whole tile.
        if (!turned && shownW <= shownH) return paintDocPage(doc, 0, side, side, side.toDouble() / cover.w, rotation, filter)
        // Otherwise the page as shown spans the tile's width: centred top to bottom when it's wider than tall.
        val whole = renderDocPage(doc, 0, (side * shownH / shownW).roundToInt().coerceAtLeast(1), filter, rotation) ?: return null
        val tile = com.xnotes.platform.AndroidRasterSurface.create(side, side)
        val tilePaper = page.resolvedPageColor(doc, state.pageColorOverride) ?: state.palette.paper
        tile.fill(if (page.resolvedInvertColors(doc)) tilePaper.inverted() else tilePaper)
        android.graphics.Canvas(tile.bitmap).drawBitmap(whole, 0f, if (shownW > shownH) (side - whole.height) / 2f else 0f, null)
        whole.recycle()
        return tile.bitmap
    }

    /** Page [index] whole, [heightPx] tall once turned by [rotation], at the page's own shape. */
    private fun renderDocPage(doc: Document, index: Int, heightPx: Int, filter: com.xnotes.canvas.PdfPageFilter, rotation: Int = 0): android.graphics.Bitmap? {
        val page = doc.pages.getOrNull(index) ?: return null
        val cover = exportFootprint(doc, page)
        val turned = rotation == 90 || rotation == 270
        val scale = heightPx.coerceAtLeast(1) / (if (turned) cover.w else cover.h)
        val w = (cover.w * scale).roundToInt().coerceAtLeast(1)
        val h = (cover.h * scale).roundToInt().coerceAtLeast(1)
        return paintDocPage(doc, index, w, h, scale, rotation, filter)
    }

    /** Page [index] painted from its top-left corner at [scale] onto a [w]×[h] surface, then turned by [rotation]. */
    private fun paintDocPage(
        doc: Document, index: Int, w: Int, h: Int, scale: Double, rotation: Int, filter: com.xnotes.canvas.PdfPageFilter,
    ): android.graphics.Bitmap? {
        val page = doc.pages.getOrNull(index) ?: return null
        val cover = exportFootprint(doc, page)
        val surface = com.xnotes.platform.AndroidRasterSurface.create(w, h)
        // Resolve the paper colour against this note's own document/page style (not the open note's).
        val paper = page.resolvedPageColor(doc, state.pageColorOverride) ?: state.palette.paper
        surface.fill(if (page.resolvedInvertColors(doc)) paper.inverted() else paper)
        val r = surface.renderer().forInvertedPage(doc, page)
        r.scale(scale, scale)
        r.translate(-cover.left, -cover.top)
        paintPaperStrips(r, page.paperStrips(doc, paper))
        // A pixel per 300 px of tile, so the ruling survives the disk cache's half-size decode.
        TemplateLibrary.paint(r, doc, page, cover, cover, maxOf(1.0, maxOf(w, h) / 300.0) / scale)
        doc.pdfFile?.let { file ->
            runCatching {
                com.xnotes.platform.PdfSource.create(file)?.let { src ->
                    page.pdfKey?.let { pi ->
                        // The page as it was, before any room: drawn in bands through the room inserted since.
                        val sw = page.sourceWidth
                        val sh = page.sourceHeight
                        val pw = (sw * scale).toInt().coerceAtLeast(1)
                        val ph = (sh * scale).toInt().coerceAtLeast(1)
                        com.xnotes.platform.PdfSource.withPriority(com.xnotes.platform.PdfPriority.THUMBNAIL) {
                            src.renderPage(pi, pw, ph, filter, page.markups)
                        }?.let { bg ->
                            com.xnotes.core.model.Rooms.drawBanded(r, bg, Rect(0.0, 0.0, sw, sh), page.rooms, sw, sh)
                            bg.recycle()
                        }
                    }
                    src.close()
                }
            }
        }
        if (page.pdfPage == null) MarkupPainter.paint(r, page.markups, doc.dpi / 72.0)
        com.xnotes.core.model.OmissionPaint.paint(r, doc, page)
        // A closed note's flow is laid out locally (the published snapshot serves the open note only),
        // and only as far as this page, so a tile never sets the formulas further on.
        PageLayers.paint(itemsSnapshot(page).filter { it.omittedBy == 0 }, {
            if (!doc.flow.isEmpty) {
                val frame = themedFlowLayout(doc.flow)
                    .layout(doc.flow, doc.pages.map { PageBox(it.sourceWidth, it.sourceHeight) }, doc.dpi, throughPage = index, firstPage = flowStart(doc))
                FlowPainter.paintPage(r, frame, index, Rect(0.0, 0.0, page.width, page.height), omissions = page.flowOmissions())
            }
        }) { it.paint(r) }
        if (page.linkBorder != null) com.xnotes.core.links.LinkBorder.paint(page, r)
        val bmp = surface.bitmap
        if (rotation == 0) return bmp
        val m = android.graphics.Matrix().apply { postRotate(rotation.toFloat()) }
        return android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }

    /**
     * The square tile for an infinite canvas: its content framed with a little margin, drawn with
     * the ordinary CPU renderer rather than through GL. The items are the same [CanvasItem]s the
     * paged note holds, so they paint themselves, and doing it here keeps thumbnails off the render
     * thread entirely, with no readback and nothing that needs a live EGL context.
     */
    private fun renderCanvasThumbnailSquare(
        doc: com.xnotes.core.infinite.InfiniteDocument,
        sidePx: Int,
    ): android.graphics.Bitmap? = renderCanvasThumbnail(doc, sidePx, sidePx)

    /** A canvas's content framed with a little margin in a [wPx]×[hPx] tile. */
    private fun renderCanvasThumbnail(
        doc: com.xnotes.core.infinite.InfiniteDocument,
        wPx: Int,
        hPx: Int,
    ): android.graphics.Bitmap? {
        val w = wPx.coerceAtLeast(1)
        val h = hPx.coerceAtLeast(1)
        val surface = com.xnotes.platform.AndroidRasterSurface.create(w, h)
        val paper = doc.background.paperColor ?: state.palette.paper
        surface.fill(if (doc.background.invertColors) paper.inverted() else paper)
        val bounds = doc.contentBounds()
        if (bounds != null && bounds.w > 0.0 && bounds.h > 0.0) {
            val base = surface.renderer()
            base.invertImageContent = doc.background.invertColors && doc.background.invertImages
            val r = if (doc.background.invertColors) com.xnotes.core.pal.InvertingRenderer(base) else base
            val margin = minOf(w, h) * 0.06
            val scale = minOf((w - 2 * margin) / bounds.w, (h - 2 * margin) / bounds.h).coerceAtMost(1.0)
            // Centre the content in the tile, whichever way round it is.
            r.translate(
                margin + (w - 2 * margin - bounds.w * scale) / 2.0,
                margin + (h - 2 * margin - bounds.h * scale) / 2.0,
            )
            r.scale(scale, scale)
            r.translate(-bounds.left, -bounds.top)
            val all = doc.items.toList()
            // Sticky notes always sit in front of canvas ink, whatever the document order says.
            for (item in all) if (item !is com.xnotes.core.model.StickyNoteItem) item.paint(r)
            for (item in all) if (item is com.xnotes.core.model.StickyNoteItem) item.paint(r)
        }
        return surface.bitmap
    }

    /** Canvas tile worker: memory, then disk, then parse + render — every stage rechecks
     *  the tile's epoch so folder-hopping never spends pool time on a tile nobody shows. */
    private suspend fun canvasTile(uri: String, epoch: Long, generation: Long): ImageBitmap? =
        withContext(thumbPool) {
            ensureActive()
            if (!tileAlive(epoch, generation)) return@withContext null
            synchronized(noteThumbs) { noteThumbs.get(uri)?.let { return@withContext it } }
            val disk = sealDiskThumb(uri)
            val bmp = (if (disk) thumbCache.load(uri, generation) else null) ?: run {
                if (!tileAlive(epoch, generation)) return@withContext null
                val doc = runCatching { readXcanvas(uri) }.getOrNull() ?: return@withContext null
                if (!isVaultUri(uri)) doc.created?.let { createdStore.put(documentKey(uri), it) }
                try {
                    ensureActive()
                    if (!tileAlive(epoch, generation)) return@withContext null
                    renderCanvasThumbnailSquare(doc, tilePx)?.also { if (disk) thumbCache.store(uri, it, generation) }
                        ?: return@withContext null
                } finally {
                    deleteCanvasImageTemps(doc)
                }
            }
            publishThumbnail(uri, bmp, generation, epoch)
        }

    private fun isCurrentThumbnail(generation: Long): Boolean =
        generation == thumbnailGeneration && thumbCache.isCurrent(generation)

    private fun publishThumbnail(
        key: String,
        bitmap: android.graphics.Bitmap,
        generation: Long,
        epoch: Long = tileEpoch,
    ): ImageBitmap? =
        synchronized(noteThumbs) {
            if (!tileAlive(epoch, generation)) {
                bitmap.recycle()
                null
            } else {
                bitmap.asImageBitmap().also { noteThumbs.put(key, it) }
            }
        }

    /** The square tile for the document at [uri], whichever kind it is. Compose entry point:
     *  memory hits return on the caller; anything heavier settles a scroll-past first, then
     *  renders on the shared pool. View state is snapshotted here — tab views live on the
     *  main thread and must never be touched from pool threads. */
    suspend fun tileThumbnail(uri: String, name: String): ImageBitmap? {
        val generation = thumbnailGeneration
        val epoch = tileEpoch
        val kind = when {
            com.xnotes.core.util.ReaderKind.isReadable(name) -> TileKind.READER
            com.xnotes.core.util.DocumentKind.ofName(name) == com.xnotes.core.util.DocumentKind.CANVAS -> TileKind.CANVAS
            else -> TileKind.NOTE
        }
        if (kind == TileKind.READER && com.xnotes.core.util.ReaderKind.ofName(name) != com.xnotes.core.util.ReaderKind.PDF) return null
        val key = if (kind == TileKind.READER) "reader|$uri" else uri
        synchronized(noteThumbs) { noteThumbs.get(key)?.let { return it } }
        delay(tileSettleMs) // let a quick scroll-past cancel before any pool work is queued
        if (!tileAlive(epoch, generation)) return null
        val vs = if (kind == TileKind.NOTE) viewSettingsFor(uri) else null
        return when (kind) {
            TileKind.READER -> readerTile(uri, epoch, generation)
            TileKind.CANVAS -> canvasTile(uri, epoch, generation)
            TileKind.NOTE -> noteTile(uri, vs!!, epoch, generation)
        }
    }

    private enum class TileKind { READER, CANVAS, NOTE }

    /**
     * Disk-cached tiles for [entries] into memory in one batch, so the grid paints
     * them instead of staggering per-tile settles and renders. Disk hits only —
     * never renders or opens documents: misses stay on the tiles' own on-demand
     * path, and sealed notes (never stored on disk) just miss here. Best-effort
     * and epoch-guarded; bound the caller, cancelled with its scope.
     */
    suspend fun prefetchTiles(entries: List<BrowseEntry>, whole: Boolean) {
        val generation = thumbnailGeneration
        val epoch = tileEpoch
        if (!isCurrentThumbnail(generation)) return
        val mine = entries.asSequence()
            .filter { !it.isDir && !com.xnotes.core.util.ReaderKind.isReadable(it.name) }
            .filter { synchronized(noteThumbs) { noteThumbs.get(if (whole) pageThumbKey(it.documentUri) else it.documentUri) == null } }
            .take(PREFETCH_TILES)
            .toList()
        if (mine.isEmpty()) return
        coroutineScope {
            mine.map { e ->
                async(thumbPool) {
                    ensureActive()
                    if (!tileAlive(epoch, generation)) return@async
                    val key = if (whole) pageThumbKey(e.documentUri) else e.documentUri
                    thumbCache.load(key, generation)?.let { bmp ->
                        ensureActive()
                        publishThumbnail(key, bmp, generation, epoch)
                    }
                }
            }.awaitAll()
        }
    }

    /** A read-only PDF's first page (memory-cached only); the entry point filters other reader kinds. */
    private suspend fun readerTile(uri: String, epoch: Long, generation: Long): ImageBitmap? =
        withContext(thumbPool) {
            ensureActive()
            if (epoch != tileEpoch) return@withContext null
            val key = "reader|$uri"
            synchronized(noteThumbs) { noteThumbs.get(key)?.let { return@withContext it } }
            val bmp = com.xnotes.platform.ReaderPdf.renderFirstPage(appContext, android.net.Uri.parse(uri), pageThumbPx)
                ?.asImageBitmap() ?: return@withContext null
            synchronized(noteThumbs) {
                if (epoch != tileEpoch) null else noteThumbs.put(key, bmp).let { bmp }
            }
        }

    /** The square side (px) explorer tiles render at — fixed so rotation/column changes don't re-render. */
    private val tilePx = 600

    /** The height (px) whole-page thumbnails render at. */
    private val pageThumbPx = 600

    /** An already-loaded tile for [uri] at its current content, to seed the grid instantly. */
    fun cachedNoteTile(uri: String): ImageBitmap? = synchronized(noteThumbs) { noteThumbs.get(uri) }

    /**
     * Note tile worker: memory, then disk, then parse + render on the pool — every stage
     * rechecks the tile's epoch. The cache is authoritative: a cached tile is shown
     * unconditionally; a content change drops it ([invalidateThumb]) so it re-renders, and
     * closing a note regenerates it.
     */
    private suspend fun noteTile(
        uri: String,
        vs: com.xnotes.canvas.ViewSettings,
        epoch: Long,
        generation: Long,
    ): ImageBitmap? =
        withContext(thumbPool) {
            ensureActive()
            if (!tileAlive(epoch, generation)) return@withContext null
            synchronized(noteThumbs) { noteThumbs.get(uri)?.let { return@withContext it } }
            val disk = sealDiskThumb(uri)
            val bmp = (if (disk) thumbCache.load(uri, generation) else null) ?: run {
                if (!tileAlive(epoch, generation)) return@withContext null
                val doc = runCatching { readXnote(uri) }.getOrNull() ?: return@withContext null
                if (!isVaultUri(uri)) doc.created?.let { createdStore.put(documentKey(uri), it) }
                try {
                    ensureActive()
                    if (!tileAlive(epoch, generation)) return@withContext null
                    renderDocThumbnailSquare(doc, tilePx, pdfPageFilterFor(vs), vs.rotation)
                        ?.also { if (disk) thumbCache.store(uri, it, generation) } ?: return@withContext null
                } finally {
                    discardWorkFile(doc.pdfFile) // transient doc loaded just for a thumbnail; drop its extracts
                    deleteImageTemps(doc)
                }
            }
            publishThumbnail(uri, bmp, generation, epoch)
        }

    /** The key a document's whole-page thumbnail is cached under, beside its square tile's. */
    private fun pageThumbKey(uri: String): String = "$uri#page"

    /** An already-rendered whole-page thumbnail for [uri], to seed a tile instantly. */
    fun cachedPageThumb(uri: String): ImageBitmap? = synchronized(noteThumbs) { noteThumbs.get(pageThumbKey(uri)) }

    /**
     * The first page whole, for Gallery and the "Whole page" tiles: [pageThumbPx] tall at the page's own shape,
     * or for a canvas its content in a landscape frame of the same size. Compose entry point with
     * the same settle/cancel/view-snapshot discipline as [tileThumbnail].
     */
    suspend fun pageThumbnail(uri: String, name: String): ImageBitmap? {
        if (com.xnotes.core.util.ReaderKind.isReadable(name)) {
            if (com.xnotes.core.util.ReaderKind.ofName(name) != com.xnotes.core.util.ReaderKind.PDF) return null
            val generation = thumbnailGeneration
            val epoch = tileEpoch
            val key = "reader|$uri"
            synchronized(noteThumbs) { noteThumbs.get(key)?.let { return it } }
            delay(tileSettleMs)
            if (epoch != tileEpoch) return null
            return readerTile(uri, epoch, generation)
        }
        val generation = thumbnailGeneration
        val epoch = tileEpoch
        val key = pageThumbKey(uri)
        synchronized(noteThumbs) { noteThumbs.get(key)?.let { return it } }
        delay(tileSettleMs)
        if (!tileAlive(epoch, generation)) return null
        val canvas = DocumentKind.ofName(name) == DocumentKind.CANVAS
        val vs = if (!canvas) viewSettingsFor(uri) else null
        return withContext(thumbPool) {
            ensureActive()
            if (!tileAlive(epoch, generation)) return@withContext null
            synchronized(noteThumbs) { noteThumbs.get(key)?.let { return@withContext it } }
            val disk = sealDiskThumb(uri)
            val bmp = (if (disk) thumbCache.load(key, generation) else null) ?: run {
                if (!tileAlive(epoch, generation)) return@withContext null
                val rendered = if (canvas) {
                    val doc = runCatching { readXcanvas(uri) }.getOrNull()
                        ?: return@withContext null
                    try {
                        ensureActive()
                        if (!tileAlive(epoch, generation)) return@withContext null
                        renderCanvasThumbnail(doc, (pageThumbPx * 1.414).roundToInt(), pageThumbPx)
                    } finally {
                        deleteCanvasImageTemps(doc)
                    }
                } else {
                    val doc = runCatching { readXnote(uri) }.getOrNull()
                        ?: return@withContext null
                    try {
                        ensureActive()
                        if (!tileAlive(epoch, generation)) return@withContext null
                        renderDocPage(doc, 0, pageThumbPx, pdfPageFilterFor(vs!!), vs.rotation)
                    } finally {
                        discardWorkFile(doc.pdfFile)
                        deleteImageTemps(doc)
                    }
                } ?: return@withContext null
                if (disk) rendered.also { thumbCache.store(key, it, generation) } else rendered
            }
            publishThumbnail(key, bmp, generation, epoch)
        }
    }

    /** The first [max] pages of the note at [uri], each [heightPx] tall, for a preview's page strip; empty for a canvas. */
    suspend fun pageStrip(uri: String, name: String, max: Int, heightPx: Int): List<ImageBitmap> {
        val generation = thumbnailGeneration
        if (DocumentKind.ofName(name) == DocumentKind.CANVAS) return emptyList()
        val vs = viewSettingsFor(uri)
        val filter = pdfPageFilterFor(vs)
        val rotation = vs.rotation
        return withContext(thumbPool) {
            val doc = runCatching { readXnote(uri) }.getOrNull() ?: return@withContext emptyList()
            try {
                (0 until minOf(max, doc.pages.size)).mapNotNull { i ->
                    if (!isActive || !isCurrentThumbnail(generation)) return@withContext emptyList()
                    runCatching { renderDocPage(doc, i, heightPx, filter, rotation) }.getOrNull()?.asImageBitmap()
                }.takeIf { isActive && isCurrentThumbnail(generation) } ?: emptyList()
            } finally {
                discardWorkFile(doc.pdfFile)
                deleteImageTemps(doc)
            }
        }
    }

    /** Delete the temp image files backing a transient document (thumbnail/export/cancelled open), so
     *  they don't pile up in [imageDir] until the next launch purge. Never called on the open note. */
    private fun deleteImageTemps(doc: Document) {
        for (page in doc.pages) for (item in page.items) {
            if (item is ImageItem) runCatching { discardWorkFile(item.image.file) }
            if (item is com.xnotes.core.model.AudioItem) runCatching { discardWorkFile(item.audio.file) }
        }
        for (file in doc.templatePackages.values) runCatching { discardWorkFile(file) }
    }

    /** [deleteImageTemps] for a canvas, whose items are one flat list rather than per page. */
    private fun deleteCanvasImageTemps(doc: com.xnotes.core.infinite.InfiniteDocument) {
        for (item in doc.items) {
            if (item is ImageItem) runCatching { discardWorkFile(item.image.file) }
            if (item is com.xnotes.core.model.AudioItem) runCatching { discardWorkFile(item.audio.file) }
        }
    }

    /** Drop a note's cached tile (memory + disk) so it re-renders with fresh content next time it's shown. */
    private fun invalidateThumb(uri: String) {
        synchronized(noteThumbs) { noteThumbs.remove(uri); noteThumbs.remove(pageThumbKey(uri)) }
        thumbCache.remove(uri)
        thumbCache.remove(pageThumbKey(uri))
    }

    /**
     * Render the just-closed note's tile from the in-memory document and cache it (memory + disk), so
     * the grid shows it instantly and current. Runs on the shared thumbnail pool; identity-
     * guarded so that if the user has already opened another note (state.document changed) it bails
     * rather than caching the wrong pixels. Called from [goHome] — never during editing.
     */
    private suspend fun regenerateClosedNoteThumb(uri: String) {
        val generation = thumbnailGeneration
        val epoch = tileEpoch
        val doc = state.document
        // The closing note's own filter + rotation, captured before any swap.
        val filter = pdfPageFilter()
        val rotation = viewSettings.rotation
        withContext(thumbPool) {
            if (state.document !== doc) return@withContext // a new note was opened; don't cache stale pixels
            val bmp = runCatching { renderDocThumbnailSquare(doc, tilePx, filter, rotation) }.getOrNull() ?: return@withContext
            // A sealed note's pixels may live only in memory; the disk cache stays ciphertext-free.
            if (sealDiskThumb(uri)) thumbCache.store(uri, bmp, generation)
            // The whole-page tile is drawn again the next time it's shown.
            synchronized(noteThumbs) { noteThumbs.remove(pageThumbKey(uri)) }
            thumbCache.remove(pageThumbKey(uri))
            publishThumbnail(uri, bmp, generation, epoch)
        }
    }

    /** Whether the next launch should open the home screen (true) or the last-open note (false). */
    val startOnHome: Boolean get() = settings.startOnHome

    /** Record whether the home screen is the current surface, so relaunch returns to it. */
    fun setStartOnHome(home: Boolean) {
        if (settings.startOnHome != home) {
            settings = settings.copy(startOnHome = home)
            settingsRepo.save(settings)
        }
    }

    // --- in-app file explorer (a user-granted SAF tree) ---

    fun updateBrowseRoot(treeUri: String) {
        colorNames = emptyMap()
        runCatching { llmRagIndex.clear() }
        llmIndexBackfillAttempted = false
        settings = settings.copy(browseRoot = treeUri)
        settingsRepo.save(settings)
        browseCache.clear()
        sidecarFileCache.clear()
        sidecarMetaFileCache.clear()
        rootNameCache.clear()
        colorIndex.clear()
        keywordIndex.clear()
        folderCountStore.clear()
        folderListings.clear()
        reloadTemplateLibrary()
        com.xnotes.platform.sync.SyncEngine.rootChanged()
    }

    /** Browse the app's own private storage instead of a granted folder; no SAF grant needed. */
    fun useInternalStorage() {
        updateBrowseRoot(com.xnotes.platform.AppStorageDocumentsProvider.treeUri(appContext).toString())
    }

    /** The first-run setup guide; fresh installs start on it, existing roots skip it. */
    var onboardingOpen by mutableStateOf(!settings.onboardingDone)
        private set

    /** Re-run the setup guide without touching notes; saved as not done until finished or skipped. */
    fun restartOnboarding() {
        onboardingOpen = true
        settings = settings.copy(onboardingDone = false)
        settingsRepo.save(settings)
    }

    fun finishOnboarding() {
        onboardingOpen = false
        settings = settings.copy(onboardingDone = true)
        settingsRepo.save(settings)
        // The interactive walkthrough follows setup immediately so first-time users see where
        // notes, menus, Preferences, and the Wiki live. Skipping setup also lands here.
        startInteractiveTutorial()
    }

    /** Interactive tutorial state; the walkthrough points modal cards at real UI anchors. */
    var tutorialOpen by mutableStateOf(false)
        private set
    internal var tutorialStep by mutableStateOf(TutorialStep.WELCOME)
    var tutorialBackstageRequest by mutableStateOf<BackstageView?>(null)
    /** Note tile URI whose three-dot menu the tutorial has opened, or null. */
    internal var tutorialNoteMenuUri by mutableStateOf<String?>(null)
    /** Which anchor the walkthrough is currently focused on, scrolled into view in Preferences. */
    internal var tutorialFocusAnchor by mutableStateOf<TutorialAnchor?>(null)
    /** Preferences category and subpage driven by the tutorial. */
    internal var tutorialPrefCategory by mutableStateOf<PrefCategory?>(null)
    internal var tutorialPrefSub by mutableStateOf<PrefSub?>(null)
    internal val tutorialAnchors = androidx.compose.runtime.mutableStateMapOf<TutorialAnchor, androidx.compose.ui.geometry.Rect>()
    private var tutorialOriginalFingerDraws: Boolean? = null
    private var tutorialPracticeLive = false
    /** A temporary note created in the notes folder so Home always has a tile menu to demonstrate. */
    private var tutorialSampleNoteUri: String? = null

    /** Start the modal guided tour from Home, restoring temporary preferences when it ends. */
    fun startInteractiveTutorial() {
        if (tutorialOpen) return
        discardTutorialSampleNote()
        tutorialOriginalFingerDraws = settings.prefs.fingerDraws
        if (!settings.prefs.fingerDraws) applyPreferences(settings.prefs.copy(fingerDraws = true))
        tutorialStep = TutorialStep.WELCOME
        tutorialNoteMenuUri = null
        tutorialFocusAnchor = null
        tutorialPrefCategory = null
        tutorialPrefSub = null
        tutorialPracticeLive = false
        tutorialAnchors.clear()
        chatOpen = false
        tutorialBackstageRequest = BackstageView.HOME
        tutorialOpen = true
        if (noteOpen) goHome(preserveTutorial = true)
    }

    private fun restoreTutorialPrefs() {
        val original = tutorialOriginalFingerDraws ?: return
        tutorialOriginalFingerDraws = null
        if (original != settings.prefs.fingerDraws) {
            applyPreferences(settings.prefs.copy(fingerDraws = original))
        }
    }

    private fun clearTutorialInteractionState() {
        tutorialNoteMenuUri = null
        tutorialFocusAnchor = null
        tutorialPrefCategory = null
        tutorialPrefSub = null
        chatOpen = false
        tray.preferencesOpen = false
        dismissContextMenu()
        closeTutorialMathStudio()
    }

    /** Send the walkthrough backstage while keeping the tutorial open, closing its practice note. */
    fun tutorialGoBackstage(view: BackstageView) {
        clearTutorialInteractionState()
        tutorialPracticeLive = false
        if (noteOpen) goHome(preserveTutorial = true)
        tutorialBackstageRequest = view
    }

    /** Ensure the temporary unsaved practice note is the open paged note for note/settings steps. */
    fun ensureTutorialPracticeNote() {
        if (noteOpen && tutorialPracticeLive && !canvasOpen) return
        tutorialPracticeLive = false
        newNote()
        selectTool(Tool.PEN)
        tutorialPracticeLive = true
    }

    /** Ensure the temporary unsaved practice canvas is open for canvas steps. */
    fun ensureTutorialPracticeCanvas() {
        if (noteOpen && canvasOpen && tutorialPracticeLive) return
        tutorialPracticeLive = false
        newCanvas()
        tutorialPracticeLive = true
    }

    /** Open the real canvas long-press menu at the centre of the practice page. */
    fun openTutorialLongPressMenu() {
        if (!noteOpen || canvasOpen) return
        val x = state.viewportW / 2.0
        val y = state.viewportH / 2.0
        val content = state.viewportToContent(com.xnotes.core.geometry.Pt(x, y))
        contextMenu = ContextMenuTarget(x, y, content, null)
    }

    /** A real note/canvas file in the current folder whose three-dot menu can be demonstrated. */
    fun tutorialFindNoteMenuUri(): String? {
        val root = browseRoot ?: return null
        val id = browseRootDocId(root)
        val children = runCatching { browseChildren(root, id) }.getOrNull().orEmpty()
        fun kindOf(e: BrowseEntry) = com.xnotes.core.util.DocumentKind.ofName(e.name)
        return children.firstOrNull { !it.isDir && !it.cloud && kindOf(it) == com.xnotes.core.util.DocumentKind.NOTE }?.documentUri
            ?: children.firstOrNull { !it.isDir && !it.cloud && kindOf(it) == com.xnotes.core.util.DocumentKind.CANVAS }?.documentUri
    }

    /**
     * Finds a tile whose menu can be shown, creating a temporary note only when the current folder
     * has no note or canvas. The temporary file is removed when the tour leaves the Home steps or
     * ends, so a fresh folder never keeps a demo note.
     */
    suspend fun tutorialEnsureNoteForMenu(): String? {
        val root = browseRoot ?: return null
        val id = browseRootDocId(root)
        val existing = withContext(Dispatchers.IO) {
            val children = runCatching { browseChildren(root, id) }.getOrNull().orEmpty()
            fun kindOf(e: BrowseEntry) = com.xnotes.core.util.DocumentKind.ofName(e.name)
            children.firstOrNull { !it.isDir && !it.cloud && kindOf(it) == com.xnotes.core.util.DocumentKind.NOTE }?.documentUri
                ?: children.firstOrNull { !it.isDir && !it.cloud && kindOf(it) == com.xnotes.core.util.DocumentKind.CANVAS }?.documentUri
        }
        if (existing != null) return existing
        val name = appContext.getString(R.string.tutorial_sample_note_name)
        val uri = withContext(Dispatchers.IO) { createBlankNoteFile(root, id, name) } ?: return null
        if (!tutorialOpen) {
            withContext(Dispatchers.IO) { runCatching { deleteDocument(uri) } }
            return null
        }
        tutorialSampleNoteUri = uri
        relistTree()
        return uri
    }

    /** Deletes the temporary Home demo note, if the tour created one. */
    fun discardTutorialSampleNote() {
        val uri = tutorialSampleNoteUri ?: return
        tutorialSampleNoteUri = null
        autosaveScope.launch {
            withContext(Dispatchers.IO) { runCatching { deleteDocument(uri) } }
            relistTree()
        }
    }

    /** Places one disposable pen stroke so the erase practice step always has ink to erase. */
    fun seedTutorialInk() {
        if (!noteOpen || canvasOpen) return
        val doc = state.document
        if (doc.pages.isEmpty()) return
        val index = state.currentPageIndex().coerceIn(0, doc.pages.lastIndex)
        val page = doc.pages[index]
        if (page.items.any { it is com.xnotes.core.model.Stroke || it is com.xnotes.core.model.ShapeItem }) return
        val cover = state.footprint(page)
        val left = cover.left + (cover.right - cover.left) * 0.24
        val right = cover.left + (cover.right - cover.left) * 0.76
        val y = cover.top + (cover.bottom - cover.top) * 0.42
        val samples = listOf(
            com.xnotes.core.stroke.Sample(left, y, 0.75, 0.0),
            com.xnotes.core.stroke.Sample((left + right) / 2.0, y + (cover.bottom - cover.top) * 0.03, 0.9, 0.05),
            com.xnotes.core.stroke.Sample(right, y, 0.65, 0.1),
        )
        val config = controller.configFor(Tool.PEN).copy(
            rgba = controller.inkColor,
            baseWidth = 8.0,
        )
        val stroke = com.xnotes.core.model.Stroke(Tool.PEN, config, samples)
        addNewPageItem(page, stroke)
        state.appendToCache(page, stroke)
        history.push(AddItem(page, stroke, state.document.layers))
        doc.dirty = true
        refreshContent()
        view.requestRender()
    }

    /** End the tutorial, restore temporary preferences, and leave the unsaved practice note. */
    fun finishInteractiveTutorial() {
        if (!tutorialOpen) return
        tutorialOpen = false
        tutorialStep = TutorialStep.WELCOME
        tutorialNoteMenuUri = null
        tutorialFocusAnchor = null
        tutorialPrefCategory = null
        tutorialPrefSub = null
        tutorialPracticeLive = false
        chatOpen = false
        closeTutorialMathStudio()
        discardTutorialSampleNote()
        tray.preferencesOpen = false
        dismissContextMenu()
        restoreTutorialPrefs()
        tutorialBackstageRequest = BackstageView.HOME
        if (noteOpen) goHome()
    }

    /** The pins under the current explorer root; the rest wait for their folder to be the root again. */
    val sidebarPins: List<com.xnotes.settings.PinnedFolder>
        get() = browseRoot?.let { root -> pinnedFolders.filter { isUnderTree(it.uri, root) } }.orEmpty()

    fun isPinned(uri: String): Boolean {
        val key = documentKey(uri)
        return pinnedFolders.any { documentKey(it.uri) == key }
    }

    /**
     * Pin [uri] to the sidebar. Encrypted folders stay unpinnable: persisting their URI and
     * name to settings.json would leak them to disk. IO.
     */
    suspend fun pinFolder(uri: String, name: String): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (isPinned(uri)) return@withContext true
        if (runCatching { isVaultUri(uri) }.getOrDefault(false)) return@withContext false
        savePins(pinnedFolders + com.xnotes.settings.PinnedFolder(uri, name))
        true
    }

    fun unpinFolder(uri: String) {
        val key = documentKey(uri)
        savePins(pinnedFolders.filterNot { documentKey(it.uri) == key })
    }

    private fun savePins(pins: List<com.xnotes.settings.PinnedFolder>) {
        if (pins == pinnedFolders) return
        pinnedFolders = pins
        // Best-effort memory-only strip of known vault folders: their URIs must not reach settings.json.
        val clean = pins.filterNot { pin ->
            runCatching { vaultRootCache[browseDocId(pin.uri)] }.getOrNull() == true
        }
        settings = settings.copy(pinnedFolders = clean)
        settingsRepo.save(settings)
    }

    /** The explorer's (doc id, name) stack from [treeUri]'s root down to [folderUri], or null when it can't be reached. IO. */
    fun folderChain(treeUri: String, folderUri: String): List<Pair<String, String>>? {
        val tree = android.net.Uri.parse(treeUri)
        val rootId = browseRootDocId(treeUri)
        val path = runCatching {
            android.provider.DocumentsContract.findDocumentPath(appContext.contentResolver, android.net.Uri.parse(folderUri))?.path
        }.getOrNull()
        // A provider that can't walk the path still lets us jump straight in, one level under the root.
        val ids = path?.indexOf(rootId)?.takeIf { it >= 0 }?.let { path.drop(it + 1) } ?: listOf(browseDocId(folderUri))
        return ids.map { id ->
            val name = queryDisplayName(android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id)) ?: return null
            id to name
        }
    }

    /** On wide screens, whether the home sidebar is collapsed to its icon rail. */
    var backstageRail by mutableStateOf(settings.backstageRail)
        private set
    /** The saved rail choice without subscribing composition, for the sidebar state holder. */
    internal val backstageRailInitial: Boolean get() = settings.backstageRail

    fun showRail(rail: Boolean) {
        if (settings.backstageRail == rail) return
        backstageRail = rail
        settings = settings.copy(backstageRail = rail)
        // Written after the fold settles: serializing every setting on the tap stalled the fold's first frame.
        saveSettingsSoon()
    }

    private var settingsSaveJob: kotlinx.coroutines.Job? = null

    /** Persist [settings] a moment after the tap that changed them; changes in between share the one write. */
    private fun saveSettingsSoon() {
        settingsSaveJob?.cancel()
        settingsSaveJob = autosaveScope.launch { delay(SETTINGS_SAVE_DELAY_MS); settingsRepo.save(settings) }
    }

    /** Notes and canvases opened on this device, newest first. */
    val recentDocs: List<com.xnotes.settings.RecentDoc>
        get() = sharedRecents.value ?: settings.recentDocs.also { sharedRecents.value = it }

    private fun setRecents(list: List<com.xnotes.settings.RecentDoc>) {
        if (list == recentDocs) return
        sharedRecents.value = list
        settings = settings.copy(recentDocs = list)
        saveSettingsSoon()
    }

    /** Put [uri] at the front of Recent. Main thread. Vault notes stay out: their URIs and
     *  names must never reach the disk-backed recent list (in-memory tiles still work). */
    private fun rememberOpened(uri: String, name: String?) {
        if (openVaultId != null) return
        val key = documentKey(uri)
        val entry = com.xnotes.settings.RecentDoc(uri, name ?: uri.substringAfterLast('/'), System.currentTimeMillis())
        setRecents((listOf(entry) + recentDocs.filterNot { documentKey(it.uri) == key }).take(RECENT_MAX))
    }

    /** Forget everything in Recent. */
    fun clearRecents() = setRecents(emptyList())

    /** Drop from Recent everything at or under [docUri], a deleted or trashed document. */
    private fun dropRecentsWithin(docUri: String) {
        val key = documentKey(docUri)
        autosaveScope.launch { setRecents(recentDocs.filterNot { com.xnotes.core.util.DocKeys.within(documentKey(it.uri), key) }) }
    }

    /**
     * Recents for [treeUri], newest storage order first. What Recent shows under [treeUri]:
     * each document as it is now, when it was opened and the folder it's in. A document
     * that has gone is dropped from Recent. Every document costs several SAF queries
     * (id, stamp, name, parent, sidecar colors), so entries resolve concurrently in small
     * chunks — a serial loop made Home wait one provider round-trip per recent, which is
     * what made the start screen feel slow. Order is preserved; gone files are pruned.
     */
    suspend fun recentEntries(treeUri: String): List<RecentEntry> {
        val tree = android.net.Uri.parse(treeUri)
        val colors = HashMap<String, Map<String, Rgba>>()
        val notes = HashMap<String, Map<String, NoteMeta>>()
        val folders = HashMap<String, String?>()
        val gone = java.util.Collections.synchronizedList(ArrayList<String>())
        suspend fun entryOf(r: com.xnotes.settings.RecentDoc): RecentEntry? {
            val docId = runCatching { android.provider.DocumentsContract.getDocumentId(android.net.Uri.parse(r.uri)) }.getOrNull() ?: return null
            val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, docId)
            val stamp = stampOf(uri.toString()) ?: run { gone.add(r.uri); return null }
            val name = queryDisplayName(uri) ?: r.name
            val parent = parentDocIdOf(uri.toString())
            val color = parent?.let { p ->
                synchronized(colors) {
                    colors.getOrPut(p) { findChildDocId(tree, p, SIDECAR_DIR, dir = true)?.let { readSidecarColors(tree, it) }.orEmpty() }
                }[name]
            }
            val meta = parent?.let { p ->
                synchronized(notes) {
                    notes.getOrPut(p) { findChildDocId(tree, p, SIDECAR_DIR, dir = true)?.let { readSidecarNoteMeta(tree, it) }.orEmpty() }
                }[name]
            }
            val where = parent?.let { p ->
                synchronized(folders) {
                    folders.getOrPut(p) { queryDisplayName(android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, p)) }
                }
            }
            return RecentEntry(
                BrowseEntry(
                    name, uri.toString(), false, stamp.size.coerceAtLeast(0), stamp.modified.coerceAtLeast(0),
                    createdStore.get(documentKey(uri.toString())) ?: 0, parent.orEmpty(), color,
                    abstractText = meta?.abstractText.orEmpty(), keywords = meta?.keywords.orEmpty(),
                ),
                r.opened, where,
            )
        }
        val mine = recentDocs.filter { isUnderTree(it.uri, treeUri) }
        val out = kotlinx.coroutines.coroutineScope {
            mine.chunked(RECENT_BATCH).flatMap { chunk ->
                chunk.map { r -> async { runCatching { entryOf(r) }.getOrNull() } }.awaitAll().filterNotNull()
            }
        }
        if (gone.isNotEmpty()) autosaveScope.launch { setRecents(recentDocs.filterNot { it.uri in gone }) }
        return out.distinctBy { it.entry.documentUri }
    }

    /** The folder the explorer last showed, for Home to open on again. */
    val lastFolder: String? get() = settings.lastFolder

    fun setLastFolder(uri: String?) {
        if (uri == null) {
            if (settings.lastFolder != null) { settings = settings.copy(lastFolder = null); saveSettingsSoon() }
            return
        }
        if (settings.lastFolder == uri) return
        // A vault folder's id must never reach settings.json; resolve off-thread (cached after first visit).
        autosaveScope.launch(Dispatchers.IO) {
            if (runCatching { isVaultUri(uri) }.getOrDefault(false)) return@launch
            if (settings.lastFolder == uri) return@launch
            settings = settings.copy(lastFolder = uri)
            saveSettingsSoon()
        }
    }

    /** The key a folder's own view is kept under: the same identity [documentKey] gives its document uri. */
    fun folderKey(treeUri: String, docId: String): String = "${android.net.Uri.parse(treeUri).authority}|$docId"

    /** The view folder [key] shows in. */
    fun viewFor(key: String?): ExplorerView =
        if (settings.prefs.perFolderViews && key != null) folderViews[key] ?: explorerView else explorerView

    /** Changes folder [key]'s view, or every folder's while views are shared; a null [view] resets it. */
    fun setView(key: String?, view: ExplorerView?) {
        if (settings.prefs.perFolderViews && key != null) {
            folderViews = if (view == null) folderViews - key else folderViews + (key to view)
            // Folder views persist keyed by document id: strip vault folders so their ids stay in RAM only.
            settings = settings.copy(folderViews = folderViews.filterKeys { !isVaultFolderKey(it) })
        } else {
            explorerView = view ?: ExplorerView()
            settings = settings.copy(explorerView = explorerView)
        }
        saveSettingsSoon()
    }

    /** True when the per-folder-view [key] ("authority|docId") names a folder inside an encrypted folder. Main-thread safe (memory cache only). */
    private fun isVaultFolderKey(key: String): Boolean {
        val root = browseRoot ?: return false
        val docId = key.substringAfter('|', "").takeIf { it.isNotEmpty() } ?: return false
        return cachedVaultId(root, docId).let { (res, id) -> res == VaultResolution.RESOLVED && id != null }
    }

    /** Sets the layout every folder without a view of its own opens in (Preferences' default layout). */
    fun setDefaultLayout(layout: com.xnotes.settings.ExplorerLayout) {
        explorerView = explorerView.copy(layout = layout)
        settings = settings.copy(explorerView = explorerView)
        saveSettingsSoon()
    }

    /** Forget the granted folder: release its SAF permission and clear the root. */
    fun clearBrowseRoot() {
        browseRoot?.let { old ->
            runCatching {
                appContext.contentResolver.releasePersistableUriPermission(
                    android.net.Uri.parse(old),
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
        browseRoot?.let { old -> savePins(pinnedFolders.filterNot { isUnderTree(it.uri, old) }) }
        colorNames = emptyMap()
        runCatching { llmRagIndex.clear() }
        llmIndexBackfillAttempted = false
        settings = settings.copy(browseRoot = null)
        settingsRepo.save(settings)
        browseCache.clear()
        sidecarFileCache.clear()
        sidecarMetaFileCache.clear()
        rootNameCache.clear()
        viewStates.clear() // forget every remembered per-note view for the released folder
        createdStore.clear() // and every tracked creation time — the keys only meant anything for that folder
        docMeta.clear()
        colorIndex.clear()
        keywordIndex.clear()
        folderCountStore.clear()
        folderListings.clear()
        synchronized(noteThumbs) { noteThumbs.evictAll() }
        thumbCache.prune(emptySet()) // every cached tile belonged to the released folder
        com.xnotes.platform.sync.SyncEngine.rootChanged()
    }

    /** The granted root folder's display name (e.g. "Documents"), or null. */
    fun browseRootName(treeUri: String): String? {
        val tree = android.net.Uri.parse(treeUri)
        val root = android.provider.DocumentsContract.buildDocumentUriUsingTree(
            tree, android.provider.DocumentsContract.getTreeDocumentId(tree),
        )
        return queryDisplayName(root)?.also { rootNameCache[treeUri] = it }
    }

    /** Cached root-folder name, to seed the breadcrumb instantly before the refresh. */
    fun cachedRootName(treeUri: String): String? = rootNameCache[treeUri]

    /** Creates a subfolder [name] under [parentDocId] in tree [treeUri]; IO, call off-thread. */
    fun createFolder(treeUri: String, parentDocId: String, name: String): Boolean = newFolder(treeUri, parentDocId, name) != null

    /** Creates a subfolder [name] under [parentDocId] in tree [treeUri] and gives its uri, or null; IO, call off-thread. */
    fun newFolder(treeUri: String, parentDocId: String, name: String): String? = runCatching {
        // Writing anything (even an empty folder) into a locked vault would leave files that
        // cannot be sealed until unlock; refuse up front so the UI can explain it.
        if (isLockedFolder(treeUri, parentDocId)) return@runCatching null
        createChildUri(treeUri, parentDocId, android.provider.DocumentsContract.Document.MIME_TYPE_DIR, name, isDir = true)?.toString()
    }.getOrNull()

    /**
     * Creates an encrypted folder and unlocks it. The header holds Argon2id parameters and a wrapped
     * data key. IO — call off the main thread. The password is wiped here.
     */
    fun createEncryptedFolder(
        treeUri: String,
        parentDocId: String,
        name: String,
        password: CharArray,
        params: com.xnotes.crypto.VaultCrypto.Params,
    ): VaultCreateResult {
        var folder: android.net.Uri? = null
        var dataKey: ByteArray? = null
        var header: ByteArray? = null
        var created = false
        try {
            if (vaultCovering(treeUri, parentDocId) != null) return VaultCreateResult.NESTED
            val tree = android.net.Uri.parse(treeUri)
            val parent = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, parentDocId)
            val folderUri = android.provider.DocumentsContract.createDocument(
                appContext.contentResolver, parent, android.provider.DocumentsContract.Document.MIME_TYPE_DIR, name,
            ) ?: return VaultCreateResult.FAILED
            folder = folderUri
            val folderId = android.provider.DocumentsContract.getDocumentId(folderUri)
            val marker = android.provider.DocumentsContract.createDocument(
                appContext.contentResolver, folderUri, "application/octet-stream", com.xnotes.crypto.VaultCrypto.MARKER_NAME,
            ) ?: return VaultCreateResult.FAILED
            val vault = com.xnotes.crypto.VaultCrypto.create(password, params)
            dataKey = vault.dataKey
            val headerBytes = vault.header
            header = headerBytes
            val wrote = runCatching {
                appContext.contentResolver.openOutputStream(marker, "wt")?.use { it.write(headerBytes) } != null
            }.getOrDefault(false)
            if (!wrote) return VaultCreateResult.FAILED
            com.xnotes.crypto.VaultSession.unlock(folderId, vault.dataKey, hidesNames = true)
            vaultRootCache[folderId] = true
            vaultFormatCache[folderId] = true
            created = true
            return VaultCreateResult.CREATED
        } catch (_: Throwable) {
            // A provider may fail in many ways (disk full, revoked grant, encode error). Leaving a
            // half-created folder behind would look like a vault without a usable header.
            return VaultCreateResult.FAILED
        } finally {
            dataKey?.fill(0)
            header?.fill(0)
            password.fill('\u0000')
            if (!created) {
                folder?.let { runCatching { android.provider.DocumentsContract.deleteDocument(appContext.contentResolver, it) } }
            }
        }
    }

    /** Memory-only vault lookup. [VaultResolution.RESOLVED] carries the covering folder id
     *  (null when no vault covers it); [VaultResolution.UNKNOWN] means an ancestor was never
     *  checked, so the caller must fall back to [vaultHere] (provider IO). Main-thread safe. */
    enum class VaultResolution { UNKNOWN, RESOLVED }

    fun cachedVaultId(treeUri: String, folderDocId: String): Pair<VaultResolution, String?> {
        val rootId = runCatching { browseRootDocId(treeUri) }.getOrNull()
            ?: return VaultResolution.UNKNOWN to null
        var id = folderDocId
        while (true) {
            val cached = vaultRootCache[id] ?: return VaultResolution.UNKNOWN to null
            if (cached) return VaultResolution.RESOLVED to id
            if (id == rootId) return VaultResolution.RESOLVED to null
            val parent = id.substringBeforeLast('/', "")
            if (parent.isEmpty() || parent == id) return VaultResolution.RESOLVED to null
            id = parent
        }
    }

    /** The encrypted folder covering [folderDocId], if this folder or an ancestor is one. IO. */
    fun vaultHere(treeUri: String, folderDocId: String): String? = vaultCovering(treeUri, folderDocId)

    fun vaultUnlocked(folderId: String): Boolean = com.xnotes.crypto.VaultSession.isUnlocked(folderId)

    /** True when [folderDocId] sits inside a locked encrypted folder. IO. */
    fun isLockedFolder(treeUri: String, folderDocId: String): Boolean {
        val id = vaultCovering(treeUri, folderDocId) ?: return false
        return !com.xnotes.crypto.VaultSession.isUnlocked(id)
    }

    /** True when [folderDocId] is itself an encrypted-folder root. IO. */
    fun isVaultFolder(treeUri: String, folderDocId: String): Boolean = isVaultRoot(treeUri, folderDocId)

    /** Checks the password and keeps the data key in memory. IO. Wipes [password]. */
    fun unlockVault(treeUri: String, folderDocId: String, password: CharArray): Boolean {
        var header: ByteArray? = null
        var key: ByteArray? = null
        try {
            val id = vaultCovering(treeUri, folderDocId) ?: return false
            header = vaultHeader(treeUri, id) ?: return false
            val hidesNames = com.xnotes.crypto.VaultCrypto.isObfuscatedHeader(header)
            key = com.xnotes.crypto.VaultCrypto.open(header, password)
            vaultFormatCache[id] = hidesNames
            com.xnotes.crypto.VaultSession.unlock(id, key, hidesNames)
            keywordIndex.invalidateWarm()
            autosaveScope.launch(Dispatchers.IO) {
                runCatching { com.xnotes.tasks.TaskStore.reconcileKnownNotes() }
            }
            return true
        } catch (_: Exception) {
            return false
        } finally {
            key?.fill(0)
            header?.fill(0)
            password.fill('\u0000')
        }
    }

    /**
     * Drops the data key. If the open note lives in this folder, it is saved (still encrypted) and
     * closed first, then the in-memory working files are overwritten.
     */
    fun lockVault(folderId: String) {
        autosaveScope.launch(Dispatchers.IO) {
            runCatching { com.xnotes.tasks.TaskScheduler.refresh(appContext) }
        }
        // Both panes can show a note from the same folder; close all of them before dropping the key.
        val panes = listOfNotNull(this, secondary)
        val affected = panes.filter { it.noteOpen && it.openVaultId == folderId }
        browseRoot?.let { root ->
            autosaveScope.launch(Dispatchers.IO) { purgeVaultLinkRows(root, folderId) }
        }
        fun finish() {
            com.xnotes.crypto.VaultSession.lock(folderId)
            vaultDirCache.clear()
            com.xnotes.crypto.VaultCrypto.secureDeleteTree(vaultWorkFor(folderId))
            purgeVaultDiskRows(folderId)
            colorIndex.dropVault(folderId)
            keywordIndex.dropVault(folderId)
            for (ed in panes) {
                // A session snapshot holds the note's plaintext. Overwrite it rather than merely
                // unlinking it, then drop decoded thumbnails that the explorer could still show.
                ed.clearSessionsSecure()
                ed.clearInactiveDocuments()
                ed.openVaultId = null
                synchronized(ed.noteThumbs) { ed.noteThumbs.evictAll() }
            }
            // Legacy tab-sessions for this vault are plaintext snapshots too; overwrite/delete them.
            val root = browseRoot
            autosaveScope.launch(Dispatchers.IO) {
                val base = java.io.File(appContext.filesDir, "tab-sessions")
                base.listFiles()?.forEach { dir ->
                    val meta = runCatching {
                        org.json.JSONObject(java.io.File(dir, "session.json").readText(Charsets.UTF_8))
                    }.getOrNull()
                    val path = meta?.optString("path", "")?.ifEmpty { null }
                    val inVault = path != null && runCatching {
                        root != null && protectingVault(root, path) == folderId
                    }.getOrDefault(true)
                    if (inVault) runCatching { com.xnotes.crypto.VaultCrypto.secureDeleteTree(dir) }
                }
            }
            vaultPrompt = null
            pendingVaultOpen = null
        }
        if (affected.isEmpty()) { finish(); return }
        var remaining = affected.size
        for (ed in affected) {
            ed.goHome {
                remaining--
                if (remaining == 0) finish()
            }
        }
    }

    /**
     * Drop every disk-persisted trace of the vault [folderId] — recents, pins, views, times,
     * link rows (walked separately), audio positions — so locking leaves no names or ids behind.
     * Runs on the main thread; the link-index walk goes out on [autosaveScope] from [lockVault].
     */
    private fun purgeVaultDiskRows(folderId: String) {
        val root = browseRoot
        val auth = root?.let { runCatching { android.net.Uri.parse(it).authority }.getOrNull() }
        val vkey = if (auth != null) "$auth|$folderId" else null
        val folderUri = root?.let {
            runCatching {
                android.provider.DocumentsContract.buildDocumentUriUsingTree(android.net.Uri.parse(it), folderId).toString()
            }.getOrNull()
        }
        if (folderUri != null) {
            dropRecentsWithin(folderUri)
            dropPinsWithin(folderUri)
        }
        if (vkey != null) {
            fun matches(key: String): Boolean = key == vkey || key.startsWith("$vkey/")
            viewStates.removeMatching(::matches)
            createdStore.removeMatching(::matches)
            docMeta.removeMatching(::matches)
            if (folderViews.keys.any(::matches)) {
                folderViews = folderViews.filterKeys { !matches(it) }
                settings = settings.copy(folderViews = folderViews)
                saveSettingsSoon()
            }
            if (settings.lastFolder?.let { runCatching { documentKey(it) }.getOrNull()?.let(::matches) } == true) {
                settings = settings.copy(lastFolder = null)
                saveSettingsSoon()
            }
            if (folderUri != null) purgeAudioPositions(auth, folderId)
        } else if (folderUri != null) {
            purgeAudioPositionsForFolderUri(folderUri)
        }
    }

    /** Drop recording positions for anything under the vault (both key forms). */
    private fun purgeAudioPositionsForFolderUri(folderUri: String) {
        com.xnotes.platform.AudioPositions.removeMatching { key ->
            key.substringBeforeLast('#').startsWith(folderUri)
        }
    }

    /** Delete link-index rows for every note under the vault [folderId] (sources and targets). IO. */
    private fun purgeVaultLinkRows(treeUri: String, folderId: String) {
        val stack = ArrayDeque<String>().apply { add(folderId) }
        while (stack.isNotEmpty()) {
            val id = stack.removeLast()
            val children = runCatching { browseChildren(treeUri, id) }.getOrDefault(emptyList())
            for (e in children) {
                if (e.isDir) {
                    runCatching { browseDocId(e.documentUri) }.getOrNull()?.let { stack.add(it) }
                } else if (com.xnotes.core.util.DocumentKind.ofName(e.name) == com.xnotes.core.util.DocumentKind.NOTE) {
                    runCatching { noteLinkIndex.remove(e.documentUri) }
                    runCatching { llmRagIndex.removeNote(e.documentUri) }
                }
            }
        }
    }

    /** Folder id when [uri] is inside a locked encrypted folder; null when it can be read. */
    fun lockedVaultId(uri: String): String? =
        vaultOf(uri)?.takeIf { !com.xnotes.crypto.VaultSession.isUnlocked(it) }

    /**
     * True when [uri] is inside an encrypted folder or is one itself: its name, metadata and
     * bytes must stay encrypted on disk or in RAM only, never in a plaintext store or cache.
     * Does provider I/O; call off the main thread.
     */
    fun isVaultUri(uri: String): Boolean {
        val root = browseRoot ?: return false
        val docId = runCatching { browseDocId(uri) }.getOrNull() ?: return false
        if (isVaultRoot(root, docId)) return true
        return protectingVault(root, uri) != null
    }

    /** The encrypted folder holding [uri], or null. Does provider I/O; call off the main thread. */
    private fun vaultOf(uri: String): String? {
        val root = browseRoot ?: return null
        return protectingVault(root, uri)
    }

    /** Overwrite both session files: they may have held plaintext from an encrypted folder. */
    private fun clearSessionsSecure() {
        session.clear(secure = true)
        canvasSession.clear(secure = true)
    }

    /**
     * The stem a new note gets from the filename template, expanded against the current moment.
     * A template carrying `#` advances its number past every name in [takenLower] (lowercased,
     * with extension); one that doesn't is returned as-is, for the caller to de-duplicate.
     */
    fun newNoteStem(takenLower: Set<String>): String {
        val template = settings.prefs.newNoteNameTemplate
        val c = java.util.Calendar.getInstance()
        val stem = NameTemplate.expand(
            template,
            c.get(java.util.Calendar.YEAR),
            c.get(java.util.Calendar.MONTH) + 1,
            c.get(java.util.Calendar.DAY_OF_MONTH),
            c.get(java.util.Calendar.HOUR_OF_DAY),
            c.get(java.util.Calendar.MINUTE),
            c.get(java.util.Calendar.SECOND),
        )
        if (!NameTemplate.hasSequence(template)) return stem
        var n = 1
        while (DocumentKind.entries.any { "${NameTemplate.withSequence(stem, n).lowercase()}${it.suffix}" in takenLower }) n++
        return NameTemplate.withSequence(stem, n)
    }

    /** Resolves a document file name: blank -> the filename template; else ensures the extension
     *  for [kind] and avoids conflicts with a "_N" suffix. */
    private fun uniqueDocumentName(
        treeUri: String,
        parentDocId: String,
        raw: String,
        kind: com.xnotes.core.util.DocumentKind,
    ): String {
        val ext = kind.suffix
        val taken = browseChildren(treeUri, parentDocId).map { it.name.lowercase() }.toSet()
        val base = com.xnotes.core.util.DocumentKind.stripSuffix(raw.trim()).trim()
        if (base.isEmpty()) {
            val stem = newNoteStem(taken)
            if ("${stem.lowercase()}$ext" !in taken) return "$stem$ext"
            var n = 1
            while ("${stem.lowercase()}_$n$ext" in taken) n++
            return "${stem}_$n$ext"
        }
        if ("${base.lowercase()}$ext" !in taken) return "$base$ext"
        var n = 1
        while ("${base.lowercase()}_$n$ext" in taken) n++
        return "${base}_$n$ext"
    }

    /** Creates a new `.pnote` named [name] under [parentDocId], written by [write]; returns its URI, or null.
     *  If [write] throws (an IO error, or a cancelled import), the half-written file is deleted so a failed
     *  import never leaves an empty/partial note behind. */
    private fun createNoteFile(
        treeUri: String,
        parentDocId: String,
        name: String,
        mime: String = "application/octet-stream",
        write: (OutputStream) -> Unit,
    ): String? {
        val uri = createChildUri(treeUri, parentDocId, mime, name, isDir = false) ?: return null
        return runCatching {
            when (writeSealed(uri.toString(), write)) {
                SealedWrite.FAILED -> error("sealed")
                SealedWrite.DONE -> uri.toString()
                SealedWrite.NOT_VAULT -> {
                    appContext.contentResolver.openOutputStream(uri, "wt")?.use { write(it) }
                    uri.toString()
                }
            }
        }.getOrElse {
            runCatching { android.provider.DocumentsContract.deleteDocument(appContext.contentResolver, uri) }
            null
        }
    }

    /** Image work dir used by temporary or materialized image and paint-layer files. */
    internal val paintWorkDir: java.io.File get() = imageDir
    internal val paintScope: kotlinx.coroutines.CoroutineScope get() = autosaveScope

    /** True when [uri] is a `.pcanva` holding exactly one paint item (a standalone painting). IO. */
    internal fun looksLikePaintDocument(uri: String): Boolean =
        runCatching {
            openDocumentStream(uri)?.use { canvasCodec.looksLikePaint(it) } == true
        }.getOrDefault(false)

    /** The containing folder's SAF doc id for [uri], for creating sibling documents. */
    internal fun parentFolderIdFor(uri: String): String? = parentDocIdOf(uri)

    /** Deep-copy a painting's layers into fresh temp files so it can be embedded without sharing files. IO. */
    internal fun copyPaintingForInsert(source: com.xnotes.core.model.PaintItem): com.xnotes.core.model.PaintItem? {
        val out = ArrayList<com.xnotes.core.model.PaintLayer>(source.layers.size)
        val made = ArrayList<java.io.File>()
        try {
            for (l in source.layers.take(com.xnotes.core.model.PaintItem.MAX_LAYERS)) {
                val dst = java.io.File.createTempFile("paintinsert", ".png", imageDir)
                made.add(dst)
                l.image.file.copyTo(dst, overwrite = true)
                out.add(
                    com.xnotes.core.model.PaintLayer(
                        l.id, l.name, l.visible, l.opacity, l.blend,
                        com.xnotes.core.model.ImageData(dst, l.image.width, l.image.height),
                        l.alphaLock, l.clipped,
                    ),
                )
            }
            if (out.isEmpty()) return null
        } catch (_: Throwable) {
            for (f in made) runCatching { discardWorkFile(f) }
            return null
        }
        return com.xnotes.core.model.PaintItem(
            com.xnotes.core.geometry.Rect(source.rect.left, source.rect.top, source.rect.w, source.rect.h),
            source.width, source.height, out, source.angle,
        ).also { it.uid = java.util.UUID.randomUUID().toString() }
    }

    /** True when the active pane holds a document the paint editor can insert into. */
    internal fun canInsertPaintingIntoOpen(): Boolean = noteOpen && (canvasOpen || !controller.readOnly)

    /** Insert an already copied [item] into the open note or canvas. Main thread. */
    internal fun insertPaintingIntoOpen(item: com.xnotes.core.model.PaintItem): Boolean {
        if (!noteOpen) return false
        if (canvasOpen) return infiniteOrNull?.insertPainting(item) == true
        if (controller.readOnly) return false
        val pages = state.document.pages
        val index = state.currentPageIndex().coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        val page = pages.getOrNull(index) ?: return false
        val scale = minOf(1.0, page.width * 0.6 / item.width, page.height * 0.6 / item.height)
        val w = item.width * scale
        val h = item.height * scale
        item.rect = com.xnotes.core.geometry.Rect((page.width - w) / 2.0, (page.height - h) / 2.0, w, h)
        item.angle = 0.0
        addNewPageItem(page, item)
        state.appendToCache(page, item)
        history.push(AddItem(page, item, state.document.layers))
        state.document.dirty = true
        refreshContent()
        view.requestRender()
        return true
    }

    /** Create a fresh `.pnote`/`.pcanva` holding [item] as an editable painting. IO. */
    internal fun createPaintingDocument(
        treeUri: String,
        parentDocId: String,
        rawName: String,
        item: com.xnotes.core.model.PaintItem,
        asCanvas: Boolean,
    ): String? {
        val kind = if (asCanvas) com.xnotes.core.util.DocumentKind.CANVAS else com.xnotes.core.util.DocumentKind.NOTE
        val name = uniqueDocumentName(treeUri, parentDocId, rawName, kind)
        return createNoteFile(treeUri, parentDocId, name) { out ->
            if (asCanvas) {
                val doc = com.xnotes.core.infinite.InfiniteDocument(created = System.currentTimeMillis())
                doc.background = doc.background.copy(
                    pattern = com.xnotes.core.model.PagePattern.NONE,
                    paperColor = com.xnotes.core.model.Rgba(255, 255, 255, 255),
                )
                val scale = minOf(1.0, 1200.0 / maxOf(item.width, item.height))
                val w = item.width * scale
                val h = item.height * scale
                item.rect = com.xnotes.core.geometry.Rect(-w / 2.0, -h / 2.0, w, h)
                item.angle = 0.0
                doc.add(item)
                canvasCodec.write(doc, out)
            } else {
                val doc = blankDocument().also {
                    stampNewNoteDefaults(it)
                    if (settings.prefs.invertColorsByDefault) it.style = it.style.copy(invertColors = true)
                }
                val page = doc.pages.firstOrNull() ?: com.xnotes.core.model.Page(1000.0, 1400.0).also { doc.pages.add(it) }
                val scale = minOf(1.0, page.width * 0.6 / item.width, page.height * 0.6 / item.height)
                val w = item.width * scale
                val h = item.height * scale
                item.rect = com.xnotes.core.geometry.Rect((page.width - w) / 2.0, (page.height - h) / 2.0, w, h)
                item.angle = 0.0
                item.layer = doc.layers.landing()
                page.items.add(item)
                doc.dirty = true
                codec.write(doc, out)
            }
        }
    }

    /** Redraw the open note/canvas after the embedded painting's layers were replaced. Main thread. */
    internal fun paintingChanged(item: com.xnotes.core.model.PaintItem) {
        val canvas = infiniteOrNull
        if (canvas != null && canvas.document.holds(item)) {
            canvas.paintingChanged(item)
            return
        }
        var touched: Page? = null
        for (page in state.document.pages) {
            if (page.items.any { it === item }) { touched = page; break }
        }
        if (touched == null) return
        state.invalidatePage(touched)
        state.document.dirty = true
        refreshContent()
        view.requestRender()
    }

    /** Read a painting's `.pcanva` document with its layer PNGs materialized. IO. */
    internal fun readPaintDocument(uri: String): com.xnotes.core.infinite.InfiniteDocument? =
        runCatching {
            val (_, img) = workDirs(uri)
            openDocumentStream(uri)?.use { canvasCodec.read(it, img) }
        }.getOrNull()

    /** Write a painting back to its `.pcanva` bundle safely and refresh its explorer tile. IO. */
    internal fun savePaintDocument(uri: String, doc: com.xnotes.core.infinite.InfiniteDocument): Boolean {
        val ok = writeCanvasSafely(uri, doc)
        if (ok) invalidateThumb(uri)
        return ok
    }

    /**
     * Creates a new painting stored in our normal `.pcanva` bundle: one [PaintItem] sized to
     * [width] x [height] pixels with a white background layer and an empty transparent layer.
     * Returns its URI, or null. IO.
     */
    fun createBlankPaintFile(treeUri: String, parentDocId: String, rawName: String, width: Int, height: Int): String? {
        val w = width.coerceIn(1, com.xnotes.core.model.PaintItem.MAX_SIDE)
        val h = height.coerceIn(1, com.xnotes.core.model.PaintItem.MAX_SIDE)
        val name = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.CANVAS)
        val white = runCatching {
            java.io.File.createTempFile("paint", ".png", imageDir).apply { writeBytes(com.xnotes.paint.PaintEngine.solidPng(android.graphics.Color.WHITE)) }
        }.getOrNull() ?: return null
        val clear = runCatching {
            java.io.File.createTempFile("paint", ".png", imageDir).apply { writeBytes(com.xnotes.paint.PaintEngine.solidPng(android.graphics.Color.TRANSPARENT)) }
        }.getOrNull() ?: run { white.delete(); return null }
        val layers = mutableListOf(
            com.xnotes.core.model.PaintLayer(1, appContext.getString(R.string.paint_layer_background), true, 1.0, "normal", com.xnotes.core.model.ImageData(white, 1, 1)),
            com.xnotes.core.model.PaintLayer(2, appContext.getString(R.string.layer_n, 1), true, 1.0, "normal", com.xnotes.core.model.ImageData(clear, 1, 1)),
        )
        val item = com.xnotes.core.model.PaintItem(
            com.xnotes.core.geometry.Rect(0.0, 0.0, w.toDouble(), h.toDouble()), w, h, layers,
        ).also { it.uid = java.util.UUID.randomUUID().toString() }
        val doc = com.xnotes.core.infinite.InfiniteDocument(created = System.currentTimeMillis())
        doc.background = doc.background.copy(
            pattern = com.xnotes.core.model.PagePattern.NONE,
            paperColor = com.xnotes.core.model.Rgba(255, 255, 255, 255),
        )
        doc.add(item)
        return createNoteFile(treeUri, parentDocId, name) { canvasCodec.write(doc, it) }
    }

    /** Creates a blank `.pcanva` under [parentDocId]; returns its URI, or null. IO — call off-thread. */
    fun createBlankCanvasFile(treeUri: String, parentDocId: String, rawName: String): String? {
        val name = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.CANVAS)
        return createNoteFile(treeUri, parentDocId, name) {
            val doc = com.xnotes.core.infinite.InfiniteDocument(created = System.currentTimeMillis())
            settings.newCanvasBackground?.let { doc.background = it }
            if (settings.prefs.invertColorsByDefault) doc.background = doc.background.copy(invertColors = true)
            canvasCodec.write(doc, it)
        }
    }

    /** Creates a blank `.pnote` under [parentDocId]; returns its URI, or null. IO — call off-thread.
     *  [style] overrides the new-note default page style (template + colour) when non-null. */
    fun createBlankNoteFile(
        treeUri: String,
        parentDocId: String,
        rawName: String,
        style: PageStyle? = null,
        orientation: Orientation = settings.prefs.defaultPageOrientation,
    ): String? {
        val name = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.NOTE)
        val blank = blankDocument(orientation).also {
            stampNewNoteDefaults(it)
            if (style != null) { it.style = style; TemplateLibrary.embed(it, style.template, imageDir) }
            // The style override above replaces the stamped default: re-apply the blanket after it.
            if (settings.prefs.invertColorsByDefault) it.style = it.style.copy(invertColors = true)
        }
        return createNoteFile(treeUri, parentDocId, name) { codec.write(blank, it) }
    }

    /** What the New note screen chose: the page size in mm, every page's style, and the cover's when there is one. */
    class NewNoteSetup(val widthMm: Double, val heightMm: Double, val style: PageStyle, val cover: PageStyle?)

    /** Creates a `.pnote` under [parentDocId] as [setup] describes, a cover first when it has one; returns its URI, or null. IO. */
    fun createNoteFile(treeUri: String, parentDocId: String, rawName: String, setup: NewNoteSetup): String? {
        val name = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.NOTE)
        val dpi = PageSize.DEFAULT_DPI
        val w = PageSize.mmToPx(setup.widthMm, dpi)
        val h = PageSize.mmToPx(setup.heightMm, dpi)
        val doc = Document.blankPixels(Document.DEFAULT_NEW_PAGES, w, h, dpi).also { it.created = System.currentTimeMillis() }
        doc.style = setup.style
        if (settings.prefs.invertColorsByDefault) doc.style = doc.style.copy(invertColors = true)
        TemplateLibrary.embed(doc, setup.style.template, imageDir)
        (settings.newNoteFlow ?: factoryFlow).applyTo(doc.flow)
        setup.cover?.let { style ->
            // The cover's design runs to the paper's edge, whatever margins the pages get later.
            val cover = Page(w, h, style = style, margins = PageMargins(0.0, 0.0, 0.0, 0.0)).also { it.cover = true }
            TemplateLibrary.embed(doc, style.template, imageDir)
            doc.pages.add(0, cover)
        }
        return createNoteFile(treeUri, parentDocId, name) { codec.write(doc, it) }
    }

    /** Imports the PDF at [pdfFile] into a new `.xnote` under [parentDocId] (named after [rawName]);
     *  returns its URI, or null. The PDF is streamed straight into the bundle, never held in RAM. IO. */
    /** Imports the PDF at [pdfFile] into a new `.pnote` under [parentDocId] (named after [rawName]);
     *  returns its URI, or null. The PDF is streamed straight into the bundle, never held in RAM.
     *  [version] is as for [noteToMake], which throws for the user to be asked. IO. */
    fun createPdfNoteFile(
        treeUri: String,
        parentDocId: String,
        rawName: String,
        pdfFile: java.io.File,
        version: PdfVersion? = null,
        isCancelled: () -> Boolean = { importCancelled.get() },
    ): String? {
        val source = com.xnotes.platform.PdfSource.open(pdfFile)
        lastImportError = source.openError
        if (source.pageCount == 0) {
            source.close()
            return null
        }
        // An xnotes PDF made into a note is the note inside it, ink still editable, not its pages with the ink baked in.
        if (source.attachmentNames().any { com.xnotes.platform.PdfNote.isNote(it) }) {
            source.close()
            noteToMake(pdfFile, version)?.let { note ->
                try {
                    val name = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.NOTE)
                    return createNoteFile(treeUri, parentDocId, name) { out -> java.io.FileInputStream(note).use { it.copyTo(out, copyBuffer) } }
                } finally {
                    note.delete()
                }
            }
            // The pages are taken instead, without the note riding along inside them.
            val plain = java.io.File.createTempFile("plain", ".pdf", pdfDir)
            try {
                com.xnotes.platform.PdfNote.strip(pdfFile, plain, exportMemory())
                return createPdfNoteFile(treeUri, parentDocId, rawName, plain, version, isCancelled)
            } catch (e: Exception) {
                return null
            } finally {
                plain.delete()
            }
        }
        return try {
            val doc = com.xnotes.platform.PdfImporter.import(source, state.document.dpi) // doc.pdfFile = pdfFile
            stampNewNoteDefaults(doc)
            doc.created = System.currentTimeMillis()
            val name = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.NOTE)
            createNoteFile(treeUri, parentDocId, name) { codec.write(doc, it, isCancelled = isCancelled) }
        } finally {
            source.close()
        }
    }

    /**
     * The note to make of the PDF in [pdf], which lists a note of ours: the one it carries, as
     * [noteCarriedBy] gives it, or null when the note is to be made of its pages. That is when it
     * carries none that reads, and when another app has changed it and [version] says theirs.
     * Changed, with no [version] yet, it throws [PdfChangedElsewhere] for the user to be asked.
     */
    private fun noteToMake(pdf: java.io.File, version: PdfVersion?): java.io.File? {
        val changed = changedElsewhere(pdf)
        if (changed && version == PdfVersion.THEIRS) return null
        val note = noteCarriedBy(pdf) ?: return null
        if (changed && version == null) {
            note.delete()
            throw PdfChangedElsewhere(null)
        }
        return note
    }

    /** Whether another app has written to the PDF in [pdf], which lists a note of ours, since xnotes last did. */
    private fun changedElsewhere(pdf: java.io.File): Boolean = runCatching {
        java.io.RandomAccessFile(pdf, "r").use { raf ->
            when (com.xnotes.format.XnotesPdf.inspect(raf.channel)) {
                is com.xnotes.format.XnotesPdf.Inspection.Ours, is com.xnotes.format.XnotesPdf.Inspection.Torn -> false
                // Bytes after ours, or an end that is not ours on a file that still lists our note.
                else -> true
            }
        }
    }.getOrDefault(false)

    /**
     * The note the PDF in [pdf] carries, as a bundle in a temp file the caller deletes; null when it
     * carries none that reads as one. A PDF that is ours, or ours underneath, gives it straight from
     * its bytes; one another app wrote out whole gives it through PdfBox.
     */
    private fun noteCarriedBy(pdf: java.io.File): java.io.File? {
        val note = java.io.File.createTempFile("carried", ".xnote", saveTmpDir)
        val found = runCatching {
            val direct = java.io.RandomAccessFile(pdf, "r").use { raf ->
                val ch = raf.channel
                val inside = when (val seen = com.xnotes.format.XnotesPdf.inspect(ch)) {
                    is com.xnotes.format.XnotesPdf.Inspection.Ours -> com.xnotes.format.XnotesPdf.embedded(ch, seen)
                    is com.xnotes.format.XnotesPdf.Inspection.Appended -> com.xnotes.format.XnotesPdf.embedded(com.xnotes.format.FileWindow(ch, 0L, seen.ownLength), seen.own)
                    is com.xnotes.format.XnotesPdf.Inspection.Torn -> com.xnotes.format.XnotesPdf.embedded(com.xnotes.format.FileWindow(ch, 0L, seen.ownLength), seen.own)
                    else -> null
                } ?: return@use false
                java.io.FileOutputStream(note).use { out ->
                    var at = 0L
                    while (at < inside.size()) at += inside.transferTo(at, inside.size() - at, out.channel).also { if (it <= 0L) throw java.io.IOException("short read") }
                }
                true
            }
            (direct || com.xnotes.platform.PdfNote.extract(pdf, note, exportMemory())) &&
                java.io.FileInputStream(note).use { codec.peek(it.channel) } != null
        }.getOrDefault(false)
        if (!found) note.delete()
        return note.takeIf { found }
    }

    /**
     * Keeps the PDF in [pdfFile] as a PDF: a copy named after [rawName] under [parentDocId].
     * Returns its URI, or null, with [lastImportError] saying why when the PDF would not open.
     */
    fun createPdfCopy(treeUri: String, parentDocId: String, rawName: String, pdfFile: java.io.File): String? {
        val source = com.xnotes.platform.PdfSource.open(pdfFile)
        lastImportError = source.openError
        val opens = source.pageCount > 0
        source.close()
        if (!opens) return null
        val name = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.PDF)
        return createNoteFile(treeUri, parentDocId, name, PDF_MIME) { out ->
            java.io.FileInputStream(pdfFile).use { copyStream(it, out) { importCancelled.get() } }
        }
    }

    /** PdfBox's working memory for reading a whole PDF: a few tens of MB, then temp files. */
    private fun exportMemory(): com.tom_roush.pdfbox.io.MemoryUsageSetting =
        com.tom_roush.pdfbox.io.MemoryUsageSetting.setupMixed(32L * 1024 * 1024).setTempDir(appContext.cacheDir)

    fun createNoteFileFromFile(treeUri: String, parentDocId: String, rawName: String, file: java.io.File): String? {
        runCatching { java.io.FileInputStream(file).use { codec.read(it) } }.getOrNull() ?: return null // validate it's a real .xnote (no PDF extraction)
        val name = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.NOTE)
        return createNoteFile(treeUri, parentDocId, name) { out -> copyStream(java.io.FileInputStream(file), out) { importCancelled.get() } }
    }

    /** Imports the image at [imgFile] into a new single-page `.pnote` whose page matches the image,
     *  the image filling it edge to edge. Returns its URI, or null. IO — call off-thread. */
    fun createImageNoteFile(treeUri: String, parentDocId: String, rawName: String, imgFile: java.io.File): String? {
        val doc = imageDocument(imgFile) ?: return null
        val name = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.NOTE)
        return createNoteFile(treeUri, parentDocId, name) { codec.write(doc, it) { importCancelled.get() } }
    }

    /** A scan/photo/PDF picked for "trace into strokes" now awaits its preview + conversion. */
    fun requestTrace(uri: String, sourceName: String, mime: String, parentDocId: String? = null, file: java.io.File? = null) {
        pendingTrace = PendingTrace(uri, sourceName, mime, parentDocId, file)
    }

    /** Drop a pending trace (the picker was dismissed or the dialog closed). */
    fun clearTrace() {
        pendingTrace = null
    }

    /** A photo just taken now awaits corner adjustment in the scan capture dialog. */
    fun requestCameraScan(file: java.io.File, name: String) {
        pendingCameraScan = PendingCameraScan(file, name)
    }

    /** Drop a pending camera scan. */
    fun clearCameraScan() {
        pendingCameraScan = null
    }

    /**
     * Start a multi-page scan session from inside a note: [target] receives the
     * finished pages at [at] (null = default placement). Any previous session
     * (and its staged files) is discarded first.
     */
    fun requestScanSession(target: Editor, at: com.xnotes.core.geometry.Pt?) {
        clearScanSession()
        val dir = java.io.File(appContext.cacheDir, "scan-session").apply { mkdirs() }
        scanSession = ScanSession(target = target, at = at, dir = dir)
    }

    /** Drop the scan session, deleting every staged page photo. */
    fun clearScanSession() {
        scanSession?.clearFiles()
        scanSession = null
    }

    /**
     * Writes a new `.pnote` holding [pages] traced strokes (no scan background —
     * the source photo/PDF is discarded) under [parentDocId]; returns its URI, or
     * null. IO — call off-thread.
     */
    fun createTracedNoteFile(
        treeUri: String,
        parentDocId: String,
        rawName: String,
        pages: List<com.xnotes.scan.TraceDocument.TracedPage>,
        ink: Rgba = Rgba(35, 35, 45),
        inkWidthPx: Double = 3.0,
    ): String? {
        val (pageW, _) = settings.prefs.newPagePixels()
        val doc = com.xnotes.scan.TraceDocument.build(pages, state.document.dpi, pageW, ink, inkWidthPx)
        stampNewNoteDefaults(doc)
        val name = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.NOTE)
        return createNoteFile(treeUri, parentDocId, name) { codec.write(doc, it) { importCancelled.get() } }
    }

    /**
     * Writes a new `.pnote` holding the corrected scan image at [imgFile] (a
     * de-warped camera photo) edge to edge, without tracing it. The file is
     * copied into this editor's own dir first, so it outlives the staged copy.
     * Returns its URI, or null. IO — call off-thread.
     */
    fun createScanNoteFile(
        treeUri: String,
        parentDocId: String,
        rawName: String,
        imgFile: java.io.File,
        suffix: String,
    ): String? {
        val kept = runCatching {
            java.io.File.createTempFile("scan", suffix, imageDir).also { imgFile.copyTo(it, overwrite = true) }
        }.getOrNull() ?: return null
        val doc = imageDocument(kept) ?: run {
            kept.delete()
            return null
        }
        stampNewNoteDefaults(doc)
        val name = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.NOTE)
        return createNoteFile(treeUri, parentDocId, name) { codec.write(doc, it) { importCancelled.get() } }
    }

    fun createMarkdownNoteFile(treeUri: String, parentDocId: String, rawName: String, markdown: String): String? {
        val doc = blankDocument().also { stampNewNoteDefaults(it) }
        doc.flow.paragraphs.addAll(
            com.xnotes.core.text.MarkdownParser.parse(markdown, newTableDefaults.style, toolbarInk()),
        )
        val layout = themedFlowLayout(doc.flow)
        fun frame() = layout.layout(doc.flow, doc.pages.map { PageBox(it.sourceWidth, it.sourceHeight) }, doc.dpi, firstPage = flowStart(doc))
        frame().pages.firstOrNull()?.contentRect?.w?.let { width ->
            for (b in CellIndex(doc.flow.paragraphs).tables) b.table.widths = layout.fitColumns(doc.flow, b.table, width)
        }
        var extra = frame().extraPagesNeeded
        var passes = 0
        while (extra > 0 && passes++ < MARKDOWN_PAGE_PASSES) {
            repeat(extra) {
                val (w, h) = doc.blankPageSize(doc.pages.lastOrNull())
                doc.pages.add(Page(w, h))
            }
            extra = frame().extraPagesNeeded
        }
        val name = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.NOTE)
        return createNoteFile(treeUri, parentDocId, name) { codec.write(doc, it) { importCancelled.get() } }
    }

    /** The text of the markdown file at [uri], or null when it cannot be read or is too big to be one. IO. */
    private fun readMarkdown(uri: String): String? = runCatching {
        appContext.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_MARKDOWN_BYTES) return@use null
            }
            String(out.toByteArray(), Charsets.UTF_8).removePrefix("\uFEFF")
        }
    }.getOrNull()

    /** A page [pageW] wide as tall as the image at [imgFile] needs (within 1:4 either way), the image
     *  filling it edge to edge; null when the file is not an image. IO. */
    private fun imagePage(imgFile: java.io.File, pageW: Double): Page? {
        val size = imageCodec.probeFile(imgFile.path) ?: return null
        if (size.width <= 0 || size.height <= 0) return null
        val pageH = (pageW * size.height.toDouble() / size.width).coerceIn(pageW * 0.25, pageW * 4.0)
        val page = Page(pageW, pageH)
        page.items.add(ImageItem(ImageData(imgFile, size.width, size.height), Rect(0.0, 0.0, pageW, pageH)).also { it.paper = true; it.layer = 0 })
        return page
    }

    /** A new single-page note holding the image at [imgFile] edge to edge. IO. */
    private fun imageDocument(imgFile: java.io.File): Document? {
        val page = imagePage(imgFile, settings.prefs.newPagePixels().first) ?: return null
        val doc = Document(dpi = state.document.dpi)
        doc.pages.add(page)
        stampNewNoteDefaults(doc)
        return doc
    }

    /** Imports [file] (txt/csv/rtf/html/md/docx/xlsx/epub) as a new `.pnote` whose flow text holds the
     *  content, laid out across as many pages as it needs. Markdown is parsed into rich text (headings,
     *  bold/italic, lists, code); the other formats are extracted as plain paragraphs. Returns its URI. IO. */
    fun createTextNoteFile(treeUri: String, parentDocId: String, rawName: String, file: java.io.File, sourceName: String, mime: String): String? {
        val doc = textDocument(file, sourceName.ifEmpty { rawName }, mime)
        val docName = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.NOTE)
        return createNoteFile(treeUri, parentDocId, docName) { codec.write(doc, it) { importCancelled.get() } }
    }

    /**
     * Imports a Samsung Notes `.sdocx` file staged on disk as a new `.xnote`.
     * Strokes, images, page size/color/template, tables (with cell values),
     * sticky notes, voice memos and a single embedded PDF survive; shapes,
     * lines and text boxes import as editable content. Returns its URI. IO.
     */
    fun createSdocxNoteFile(treeUri: String, parentDocId: String, rawName: String, file: java.io.File): String? {
        val doc = sdocxDocument(file) ?: return null
        doc.created = System.currentTimeMillis()
        val docName = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.NOTE)
        return createNoteFile(treeUri, parentDocId, docName) { codec.write(doc, it) { importCancelled.get() } }
    }

    /** A new note whose flow text holds [file]'s content (named [name] for its type), paginated. IO. */
    private fun textDocument(file: java.io.File, name: String, mime: String): Document {
        val ext = name.substringAfterLast('.', "").lowercase()
        val isMarkdown = ext == "md" || ext == "markdown" || mime == "text/markdown" || mime == "text/x-markdown"
        val doc = blankDocument()
        stampNewNoteDefaults(doc)
        val paragraphs: List<com.xnotes.core.text.Paragraph> = if (isMarkdown) {
            val text = runCatching { file.readText() }.getOrDefault("")
            com.xnotes.core.text.MarkdownParser.parse(text, newTableDefaults.style)
        } else {
            com.xnotes.platform.DocImport.extract(file, name, mime)
                .map { com.xnotes.core.text.Paragraph().apply { runs.add(com.xnotes.core.text.Run(it)) } }
        }
        if (paragraphs.isNotEmpty()) {
            doc.flow.paragraphs.clear()
            doc.flow.paragraphs.addAll(paragraphs)
            paginateFlow(doc)
        }
        return doc
    }

    /** Append pages (sized like the last) until [doc]'s flow text stops overflowing past the real pages. */
    private fun paginateFlow(doc: Document) {
        if (doc.flow.isEmpty) return
        var guard = 0
        while (guard++ < 4000) {
            val frame = flowLayout.layout(doc.flow, doc.pages.map { com.xnotes.core.text.PageBox(it.width, it.height) }, doc.dpi)
            val need = frame.extraPagesNeeded
            if (need <= 0) break
            val last = doc.pages.last()
            repeat(need) { doc.pages.add(Page(last.width, last.height)) }
        }
    }

    // --- putting one note or file into another ---

    /**
     * The picked [staged] file built into a note whose files (source PDF, images) live in this
     * editor's own dirs, so they outlive the staged copy; null when it will not read. IO.
     */
    private fun buildImportedDocument(kind: ImportKind, staged: java.io.File, sourceName: String, mime: String): Document? {
        fun keep(dir: java.io.File, suffix: String) =
            java.io.File.createTempFile("imp", suffix, dir).also { staged.copyTo(it, overwrite = true) }
        return when (kind) {
            ImportKind.PDF -> {
                val file = keep(pdfDir, ".pdf")
                val source = com.xnotes.platform.PdfSource.open(file)
                lastImportError = source.openError
                if (source.pageCount == 0) {
                    source.close()
                    file.delete()
                    return null
                }
                try { com.xnotes.platform.PdfImporter.import(source, state.document.dpi) } finally { source.close() }
            }
            ImportKind.IMAGE -> imageDocument(keep(imageDir, "." + sourceName.substringAfterLast('.', "img")))
            ImportKind.TEXT -> textDocument(staged, sourceName, mime)
            ImportKind.SDOCX -> sdocxDocument(staged)
            ImportKind.OPEN -> runCatching { java.io.FileInputStream(staged).use { codec.read(it, pdfDir, imageDir) } }.getOrNull()
        }
    }

    /**
     * Build a note from a Samsung Notes `.sdocx` file staged on disk. Parses the ZIP
     * (pages, strokes, images, tables, sticky notes, voice memos, PDFs) and converts
     * it to a [Document]; null when it will not read. IO — call off-thread.
     */
    private fun sdocxDocument(staged: java.io.File): Document? {
        return try {
            val entries = HashMap<String, ByteArray>()
            // Prefer ZipFile (tolerates Samsung's bad-CRC audio entries where
            // ZipInputStream throws and would abort before the images). Fall
            // back to a per-entry tolerant ZipInputStream for odd archives.
            var filled = false
            try {
                val bounded = com.xnotes.format.BoundedZip.Reader(com.xnotes.format.BoundedZip.DOCUMENT)
                java.util.zip.ZipFile(staged).use { zf ->
                    val e = zf.entries()
                    while (e.hasMoreElements()) {
                        val entry = e.nextElement()
                        if (!entry.isDirectory) {
                            try {
                                bounded.begin(entry)
                                entries[entry.name] = bounded.readBytes(zf.getInputStream(entry), entry.size.coerceAtLeast(0L).let { if (it > 0) it else Long.MAX_VALUE })
                            } catch (_: Exception) {
                                // Skip a corrupt/oversized entry (e.g. bad CRC audio) but
                                // keep later entries such as page images.
                                continue
                            }
                        }
                    }
                }
                filled = entries.isNotEmpty()
            } catch (_: Exception) {
                filled = false
            }
            if (!filled) {
                entries.clear()
                val bounded = com.xnotes.format.BoundedZip.Reader(com.xnotes.format.BoundedZip.DOCUMENT)
                try {
                    java.util.zip.ZipInputStream(java.io.FileInputStream(staged)).use { zis ->
                        var entry = bounded.nextEntry(zis)
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                try {
                                    entries[entry.name] = bounded.readBytes(zis)
                                } catch (_: Exception) {
                                    // Skip corrupt entries without aborting: images
                                    // after a bad audio entry must still import.
                                }
                            }
                            bounded.drain(zis)
                            try {
                                zis.closeEntry()
                            } catch (_: Exception) {
                            }
                            entry = try {
                                bounded.nextEntry(zis)
                            } catch (_: Exception) {
                                break
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
            if (entries.isEmpty()) return null
            val parsed = com.xnotes.sdocx.SdocxParser.parseArchive(entries)
            com.xnotes.sdocx.SdocxImport.toDocument(parsed, state.document.dpi, imageDir, pdfDir, imageCodec, textMeasurer)
                ?.also { doc ->
                    val importedStyle = doc.style
                    stampNewNoteDefaults(doc)
                    // Samsung's own note background wins over the new-note default:
                    // stamping above would otherwise wipe the imported template.
                    if (!importedStyle.isEmpty) {
                        doc.style = importedStyle
                        com.xnotes.platform.TemplateLibrary.embed(doc, doc.style.template, imageDir)
                    }
                    // Imported typed notes carry their flow text from note.note;
                    // grow the page stack to match before the note is saved.
                    paginateFlow(doc)
                }
        } catch (_: Exception) {
            null
        }
    }

    /** Where [appendDocument] finds the source's PDF pages: [file] becomes the note's PDF (the source's,
     *  or both merged, the source's pages [offset] on). */
    private class PdfPlan(val file: java.io.File?, val offset: Int)

    /** Join [src]'s PDF onto [target]'s when both have one; when that fails, bake [src]'s PDF pages into images. IO. */
    private fun planPdf(target: java.io.File?, src: Document): PdfPlan {
        val srcPdf = src.pdfFile
        if (srcPdf == null || src.pages.none { it.pdfPage != null }) return PdfPlan(null, 0)
        if (target == null) return PdfPlan(srcPdf, 0)
        val baseSizes = pdfPageSizes(target)
        val extraSizes = pdfPageSizes(srcPdf)
        val out = java.io.File.createTempFile("merged", ".pdf", pdfDir)
        if (baseSizes == null || extraSizes == null ||
            !com.xnotes.platform.PdfJoin.append(appContext, target, srcPdf, out, baseSizes, extraSizes) { false }
        ) {
            out.delete()
            flattenForeignPdfPages(src.pages, srcPdf)
            return PdfPlan(null, 0)
        }
        return PdfPlan(out, baseSizes.size / 2)
    }

    /** Every page's size in points (width, height pairs) of the PDF at [file]; null when it will not open. IO. */
    private fun pdfPageSizes(file: java.io.File): FloatArray? {
        val source = com.xnotes.platform.PdfSource.open(file)
        return try { source.allPageSizePoints() } finally { source.close() }
    }

    /** Add the image read from [uri] (named [name]) as a page of its own before page [at], undoably. */
    suspend fun insertImagePage(uri: android.net.Uri, name: String, at: Int): Boolean {
        val doc = state.document
        val width = doc.pages.getOrNull((at - 1).coerceAtLeast(0))?.width ?: settings.prefs.newPagePixels().first
        val page = withContext(Dispatchers.IO) {
            runCatching {
                val file = java.io.File.createTempFile("page", "." + name.substringAfterLast('.', "img"), imageDir)
                appContext.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } } ?: return@runCatching null
                imagePage(file, width)
            }.getOrNull()
        } ?: return false
        if (state.document !== doc) return false
        val i = at.coerceIn(0, doc.pages.size)
        doc.pages.add(i, page)
        history.push(AddPage(doc, page, i))
        afterPageEdit()
        goToPage(i)
        return true
    }

    /** Copy the picked file at [uri] in and build it as a note; null when it will not read. IO. */
    private fun readImport(uri: String, name: String, mime: String): Document? {
        lastImportError = null
        val staged = runCatching {
            appContext.contentResolver.openInputStream(android.net.Uri.parse(uri))?.let { stageImport(it) }
        }.getOrNull() ?: return null
        return try {
            buildImportedDocument(ImportKind.classify(name, mime), staged, name, mime)
        } finally {
            staged.delete()
        }
    }

    /** Put the file at [uri] into the open note before page [at], as one undoable step. */
    suspend fun importIntoOpenNote(uri: String, name: String, mime: String, at: Int): Boolean {
        // A PDF joins the note's own source PDF, which reports its own errors.
        if (ImportKind.classify(name, mime) == ImportKind.PDF) {
            insertPdfAfter(at - 1, uri)
            return true
        }
        importCancelled.set(false)
        importing = true
        val doc = state.document
        val prepared = try {
            withContext(Dispatchers.IO) { readImport(uri, name, mime)?.let { it to planPdf(doc.pdfFile, it) } }
        } finally {
            importing = false
        }
        val (src, plan) = prepared ?: return false
        if (state.document !== doc) return false
        val pdfBefore = doc.pdfFile
        history.push(appendDocument(doc, src, at, plan) { rebuildPdfSource() })
        if (doc.pdfFile != pdfBefore) rebuildPdfSource()
        afterPageEdit()
        goToPage(at.coerceIn(0, doc.pages.lastIndex))
        return true
    }

    /** Append the file at [uri] to the end of the note at [noteUri], open or not. */
    suspend fun importIntoNoteFile(noteUri: String, uri: String, name: String, mime: String): Boolean {
        val open = state.document.path
        if (open != null && isSameDocument(open, noteUri)) return importIntoOpenNote(uri, name, mime, state.document.pages.size)
        importCancelled.set(false)
        importing = true
        return try {
            withContext(Dispatchers.IO) {
                val target = readNote(noteUri) ?: return@withContext false
                val src = readImport(uri, name, mime) ?: return@withContext false
                appendDocument(target, src, target.pages.size, planPdf(target.pdfFile, src)) {}
                writeDocument(noteUri, target)
            }
        } finally {
            importing = false
        }
    }

    /** Join the notes at [uris], in order, into a new note named [rawName] under [parentDocId]; its URI or null. */
    suspend fun mergeNotes(uris: List<String>, treeUri: String, parentDocId: String, rawName: String): String? {
        if (uris.size < 2) return null
        importCancelled.set(false)
        importing = true
        return try {
            withContext(Dispatchers.IO) {
                val docs = uris.map { readNote(it) ?: return@withContext null }
                val base = docs.first()
                for (next in docs.drop(1)) appendDocument(base, next, base.pages.size, planPdf(base.pdfFile, next)) {}
                base.path = null
                base.displayName = null
                base.created = System.currentTimeMillis()
                val name = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.NOTE)
                createNoteFile(treeUri, parentDocId, name) { codec.write(base, it) { importCancelled.get() } }
            }
        } finally {
            importing = false
        }
    }

    private val porter by lazy {
        com.xnotes.platform.NotePorter(appContext, imageCodec, textMeasurer, tempDir("port"), java.io.File(appContext.getExternalFilesDir(null) ?: appContext.filesDir, "port-backups"))
    }

    /** The notes under the browse root that still hold shapes from earlier notes versions; null without a root. */
    suspend fun scanForkShapes(): List<com.xnotes.platform.NotePorter.Found>? {
        val root = browseRoot ?: return null
        return withContext(Dispatchers.IO) { porter.scan(root) }
    }

    /** Rewrite [found] in today's shape kinds, leaving alone what [isOpen] says is open somewhere. */
    suspend fun portForkShapes(
        found: List<com.xnotes.platform.NotePorter.Found>,
        isOpen: (String) -> Boolean,
        onProgress: (Int, Int) -> Unit,
    ): com.xnotes.platform.NotePorter.Result = withContext(Dispatchers.IO) { porter.port(found, isOpen, onProgress) }

    /** True when this editor shows the note or canvas at [uri]. */
    fun hasOpen(uri: String): Boolean {
        val shown = if (canvasOpen) infiniteOrNull?.document?.path else state.document.path.takeIf { noteOpen }
        return shown != null && isSameDocument(shown, uri)
    }

    private fun readNote(uri: String): Document? = runCatching { readXnote(uri) }.getOrNull()

    /** Encode [doc] in full first, then replace the file at [uri], so a failed encode never truncates it. IO. */
    private fun writeDocument(uri: String, doc: Document): Boolean = runCatching {
        when (writeSealed(uri) { codec.write(doc, it) }) {
            SealedWrite.DONE -> return@runCatching true
            SealedWrite.FAILED -> return@runCatching false
            SealedWrite.NOT_VAULT -> Unit
        }
        val tmp = java.io.File.createTempFile("merge", ".pnote", saveTmpDir)
        try {
            java.io.FileOutputStream(tmp).use { codec.write(doc, it) }
            appContext.contentResolver.openOutputStream(android.net.Uri.parse(uri), "wt")?.use { out ->
                java.io.FileInputStream(tmp).use { it.copyTo(out) }
            } ?: return@runCatching false
            true
        } finally {
            tmp.delete()
        }
    }.getOrDefault(false)

    /**
     * Put [src]'s pages into [target] before page [at], as one undoable command (already applied).
     * A source PDF is merged into the target's so its pages stay vector; the source's flowing text
     * follows the target's and is pushed down to start on the first page put in. IO for PDF merges.
     */
    private fun appendDocument(target: Document, src: Document, at: Int, plan: PdfPlan, onPdfSwap: () -> Unit): Command {
        val cmds = ArrayList<Command>()
        val insertAt = at.coerceIn(0, target.pages.size)
        if (plan.file != null && plan.file != target.pdfFile) {
            cmds.add(com.xnotes.core.history.SetPdfFile(target, target.pdfFile, plan.file, onPdfSwap))
            target.pdfFile = plan.file
        }
        src.pages.forEachIndexed { k, p ->
            val page = p.deepCopy(textMeasurer)
            page.style = page.style.over(src.style)
            page.pdfPage = page.pdfPage?.let { it + plan.offset }
            target.pages.add(insertAt + k, page)
            cmds.add(AddPage(target, page, insertAt + k))
        }
        for (b in target.bookmarks) if (b.page >= insertAt) b.page += src.pages.size
        src.bookmarks.forEach { target.bookmarks.add(Bookmark(it.page + insertAt, it.label)) }
        target.templates = src.templates + target.templates
        if (!src.flow.isEmpty) cmds.addAll(appendFlow(target, src, insertAt))
        return CompositeCommand(cmds)
    }

    /** Follow [target]'s flowing text with [src]'s, padded with blank lines so it starts on page
     *  [firstPage], then add pages for whatever overflows. Returns the applied commands. */
    private fun appendFlow(target: Document, src: Document, firstPage: Int): List<Command> {
        val flow = target.flow
        val paras = flow.paragraphs
        val removed = if (flow.isEmpty) paras.toList() else emptyList()
        val index = paras.size - removed.size
        val incoming = src.flow.paragraphs.map { it.deepCopy() }
        // Try the text in place and add blank lines ahead of it until its first line reaches its page:
        // most of a page at a time while it is pages short, then a line at a time.
        repeat(removed.size) { paras.removeAt(index) }
        paras.addAll(index, incoming)
        flow.touch()
        val pad = ArrayList<com.xnotes.core.text.Paragraph>()
        var guard = 0
        while (guard++ < 400) {
            val frame = flowLayout.layout(flow, target.pages.map { com.xnotes.core.text.PageBox(it.width, it.height) }, target.dpi)
            val (page, caret) = frame.caretRect(FlowPos(index + pad.size, 0)) ?: break
            if (page >= firstPage) break
            val pageH = target.pages.getOrNull(page)?.height ?: break
            val lines = if (page < firstPage - 1) ((pageH / caret.h.coerceAtLeast(1.0)) * 0.9).toInt().coerceAtLeast(1) else 1
            val blanks = List(lines) { com.xnotes.core.text.Paragraph() }
            paras.addAll(index, blanks)
            pad.addAll(blanks)
            flow.touch()
        }
        // Put the flow back and apply it all as one splice, so one undo takes the padding with the text.
        repeat(pad.size + incoming.size) { paras.removeAt(index) }
        paras.addAll(index, removed)
        val splice = com.xnotes.core.history.FlowSplice(flow, index, removed, pad + incoming).also { it.redo() }
        val cmds = arrayListOf<Command>(splice)
        val before = target.pages.size
        paginateFlow(target)
        for (i in before until target.pages.size) cmds.add(AddPage(target, target.pages[i], i))
        return cmds
    }

    private fun PageStyle.over(base: PageStyle) = PageStyle(
        pageColor = pageColor ?: base.pageColor,
        template = template ?: base.template,
        patternColor = patternColor ?: base.patternColor,
        spacing = spacing ?: base.spacing,
        accentColor = accentColor ?: base.accentColor,
        params = params ?: base.params,
        colors = colors ?: base.colors,
    )

    /** Why the last PDF given to [createPdfNoteFile] or [insertPdfAfter] did not open, null when it did. */
    var lastImportError: com.xnotes.platform.PdfOpenError? = null
        private set

    /** Streams [input] to a private temp file for a pending import; returns it, or null. The caller
     *  owns the file (it's handed to [requestImport]). Copies in small buffers so a large pick never
     *  loads into RAM. IO — call off the main thread. */
    private fun stageImport(input: InputStream, isCancelled: () -> Boolean = { importCancelled.get() }): java.io.File? {
        val f = runCatching { java.io.File.createTempFile("import", ".tmp", pdfDir) }.getOrNull() ?: return null
        return runCatching {
            java.io.FileOutputStream(f).use { copyStream(input, it, isCancelled) } // closes input
            f
        }.getOrElse { f.delete(); null } // failed or cancelled mid-copy: drop the partial temp
    }

    /** Copies [input] to [out] in small buffers, polling [isCancelled] so a long copy can abort
     *  (throwing [DocumentCodec.WriteCancelled], which [createNoteFile] turns into a discarded file). */
    private fun copyStream(input: InputStream, out: OutputStream, isCancelled: () -> Boolean) {
        val buf = ByteArray(64 * 1024)
        input.use {
            while (true) {
                if (isCancelled()) throw DocumentCodec.WriteCancelled()
                val n = it.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
            }
        }
    }

    /** A picked PDF (referenced by content [uri]) now awaits a name before being saved into the
     *  folder. The file is deliberately **not** copied yet — that happens at [commitImport], under the
     *  import loader — so the name dialog can appear instantly instead of after a big copy. */
    fun requestImport(
        kind: ImportKind, defaultName: String, uri: String, sourceName: String = "", mime: String = "",
        parentDocId: String? = null, title: String? = null,
        markdown: Boolean = false,
    ) {
        pendingImport = PendingImport(kind, defaultName, uri, sourceName, mime, parentDocId, title, markdown)
    }

    suspend fun importPdfDirectly(uri: String, name: String): String? {
        val root = browseRoot ?: return null
        val parentId = parentDocIdOf(uri) ?: return null
        val rawName = com.xnotes.core.util.Paths.stem(name)

        val existingEntries = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            browseChildren(root, parentId)
        }
        val existingNote = existingEntries.find {
            !it.isDir && com.xnotes.core.util.DocumentKind.ofName(it.name) == com.xnotes.core.util.DocumentKind.NOTE &&
                com.xnotes.core.util.Paths.stem(it.name).equals(rawName, ignoreCase = true)
        }

        if (existingNote != null) return existingNote.documentUri

        importing = true
        return try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val staged = runCatching {
                    appContext.contentResolver.openInputStream(android.net.Uri.parse(uri))?.let { stageImport(it) }
                }.getOrNull()
                if (staged != null) {
                    try {
                        createPdfNoteFile(root, parentId, rawName, staged)
                    } finally {
                        staged.delete()
                    }
                } else null
            }
        } finally {
            importing = false
        }
    }

    /**
     * Silently imports every PDF under the explorer root (and its subfolders) that does not have a
     * sibling note of the same stem yet. Runs in the background without dialogs or messages: the
     * note appears next to its PDF, exactly as a manual import would. Returns how many were made.
     *
     * A folder's existing notes are the record of what was already imported, so a second scan skips
     * them and a deleted note is brought back from its PDF. Concurrent scans of the same root only
     * run once. IO — call off-thread.
     */
    suspend fun autoImportPdfs(): Int {
        val root = browseRoot ?: return 0
        if (importing || !pdfAutoImportRoots.add(root)) return 0
        return try {
            val created = kotlinx.coroutines.withContext(Dispatchers.IO) { scanAndImportPdfs(root) }
            if (created > 0) {
                browseCache.clear()
                folderCountStore.clear()
                folderListings.clear()
                keywordIndex.invalidateWarm()
                relistTree()
            }
            created
        } finally {
            pdfAutoImportRoots.remove(root)
        }
    }

    /**
     * Silently imports every Samsung Notes `.sdocx` file under the explorer root, recursively,
     * and deletes each original after its `.pnote` has been created. Opt-in via Preferences; a
     * `.sdocx` with an existing sibling note of the same stem is left alone. Returns how many
     * notes were made. Concurrent scans of the same root only run once. IO — call off-thread.
     */
    suspend fun autoImportSdocx(): Int {
        val root = browseRoot ?: return 0
        if (!preferences.autoImportSdocx || importing || !sdocxAutoImportRoots.add(root)) return 0
        return try {
            val created = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { scanAndImportSdocx(root) }
            if (created > 0) {
                browseCache.clear()
                folderCountStore.clear()
                folderListings.clear()
                keywordIndex.invalidateWarm()
                relistTree()
            }
            created
        } finally {
            sdocxAutoImportRoots.remove(root)
        }
    }

    /**
     * One walk of the browse tree. Each `.sdocx` becomes a note in the same folder; its source is
     * deleted only after the note has been written. If the provider refuses the delete, the note
     * still exists and the same-stem check skips the source on later scans. IO.
     */
    private fun scanAndImportSdocx(root: String): Int {
        val stack = ArrayDeque<String>().apply { addLast(browseRootDocId(root)) }
        val seen = HashSet<String>()
        var imported = 0
        while (stack.isNotEmpty()) {
            if (!preferences.autoImportSdocx) break
            val parentId = stack.removeLast()
            if (!seen.add(parentId)) continue // a provider with cyclic links must not loop forever
            val entries = browseChildren(root, parentId)
            val noteNames = entries.asSequence()
                .filter { !it.isDir && com.xnotes.core.util.DocumentKind.ofName(it.name) == com.xnotes.core.util.DocumentKind.NOTE }
                .mapTo(HashSet()) { it.name.lowercase() }
            for (e in entries) {
                if (e.isDir && !e.name.startsWith(".")) stack.addLast(browseDocId(e.documentUri))
            }
            for (e in entries) {
                if (!preferences.autoImportSdocx) break
                if (e.isDir || e.name.startsWith(".") || !com.xnotes.core.util.ReaderKind.isSdocx(e.name)) continue
                val stem = com.xnotes.core.util.Paths.stem(e.name)
                if (stem.isBlank()) continue
                val noteName = "${stem.lowercase()}${com.xnotes.core.util.DocumentKind.NOTE.suffix}"
                if (noteName in noteNames) continue
                val staged = runCatching {
                    openDocumentStream(e.documentUri)?.let { stageImport(it) { false } }
                }.getOrNull() ?: continue
                try {
                    // uniqueDocumentName asks the cached listing, so refresh this folder between
                    // files; duplicate stems must still receive distinct note names.
                    browseCache.remove("$root|$parentId")
                    val uri = runCatching { createSdocxNoteFile(root, parentId, stem, staged) }.getOrNull()
                    if (uri != null) {
                        noteNames.add(noteName)
                        imported++
                        deleteDocument(e.documentUri)
                        browseCache.remove("$root|$parentId")
                    }
                } finally {
                    staged.delete()
                }
            }
        }
        return imported
    }

    /** One walk of the browse tree, importing the PDFs without a same-named `.xnote` beside them. IO. */
    private fun scanAndImportPdfs(root: String): Int {
        val stack = ArrayDeque<String>().apply { addLast(browseRootDocId(root)) }
        val seen = HashSet<String>()
        var created = 0
        while (stack.isNotEmpty()) {
            val parentId = stack.removeLast()
            if (!seen.add(parentId)) continue // a provider with cyclic links must not loop forever
            val entries = browseChildren(root, parentId)
            // The names already in this folder, so an imported PDF is recognised by its note.
            val noteNames = entries.asSequence()
                .filter { !it.isDir && com.xnotes.core.util.DocumentKind.ofName(it.name) == com.xnotes.core.util.DocumentKind.NOTE }
                .mapTo(HashSet()) { it.name.lowercase() }
            for (e in entries) {
                if (e.isDir) {
                    if (!e.name.startsWith(".")) stack.addLast(browseDocId(e.documentUri))
                }
            }
            for (e in entries) {
                if (e.isDir || !e.name.endsWith(".pdf", ignoreCase = true) || e.name.startsWith(".")) continue
                val stem = com.xnotes.core.util.Paths.stem(e.name)
                if (stem.isBlank()) continue
                val noteName = "${stem.lowercase()}${com.xnotes.core.util.DocumentKind.NOTE.suffix}"
                if (noteName in noteNames) continue
                val staged = runCatching {
                    openDocumentStream(e.documentUri)?.let { stageImport(it) { false } }
                }.getOrNull() ?: continue
                try {
                    // A malformed or encrypted PDF must not abort the rest of the scan.
                    val uri = runCatching { createPdfNoteFile(root, parentId, stem, staged) { false } }.getOrNull()
                    if (uri != null) {
                        created++
                        noteNames.add(noteName)
                    }
                } finally {
                    staged.delete()
                }
            }
        }
        return created
    }

    /** Discards a pending import (the user cancelled the name prompt). Nothing was copied yet. */
    fun cancelImport() { pendingImport = null }

    /** Saves a pending import into [parentDocId] under [treeUri] as [rawName]; returns its URI, or null.
     *  Copies the picked file to a local temp first (the slow part, shown under the import loader), then
     *  builds the note and drops the temp. Clears the request on success or cancel; keeps it on a genuine
     *  failure so the user can retry the name. IO — call off-thread. */
    suspend fun commitImport(treeUri: String, parentDocId: String, rawName: String, asPdf: Boolean = false): String? {
        val pending = pendingImport ?: return null
        importCancelled.set(false)
        lastImportError = null
        if (pending.markdown) {
            val uri = readMarkdown(pending.uri)?.let { createMarkdownNoteFile(treeUri, parentDocId, rawName, it) }
            if (uri != null || importCancelled.get()) pendingImport = null
            return uri
        }
        if (asPdf && pending.kind == ImportKind.PDF && isUnderTree(pending.uri, treeUri)) {
            pendingImport = null
            return pending.uri // already a PDF in the folder: there is nothing to copy
        }
        val staged = runCatching {
            appContext.contentResolver.openInputStream(android.net.Uri.parse(pending.uri))?.let { stageImport(it) }
        }.getOrNull()
        val uri = if (staged == null) null else try {
            if (asPdf && pending.kind == ImportKind.PDF) createPdfCopy(treeUri, parentDocId, rawName, staged)
            else VersionPick(several = false).make { createImportedNoteFile(treeUri, parentDocId, rawName, staged, pending, it) }
        } finally {
            staged.delete()
        }
        if (uri != null || importCancelled.get()) {
            pendingImport = null
        }
        return uri
    }

    private fun createImportedNoteFile(
        treeUri: String,
        parentDocId: String,
        rawName: String,
        staged: java.io.File,
        item: PendingImport,
        version: PdfVersion? = null,
    ): String? =
        when (item.kind) {
            ImportKind.PDF -> createPdfNoteFile(treeUri, parentDocId, rawName, staged, version)
            ImportKind.IMAGE -> createImageNoteFile(treeUri, parentDocId, rawName, staged)
            ImportKind.TEXT -> createTextNoteFile(treeUri, parentDocId, rawName, staged, item.sourceName, item.mime)
            ImportKind.SDOCX -> createSdocxNoteFile(treeUri, parentDocId, rawName, staged)
            ImportKind.OPEN -> createNoteFileFromFile(treeUri, parentDocId, rawName, staged)
        }

    /** Commits the pending import off the main thread while driving the "Importing…" dialog via
     *  [importing]. Returns the new note's URI, or null on failure/cancel. On cancel [pendingImport]
     *  is cleared (dialog dismisses); on a genuine failure it's kept so the caller can show an error
     *  and let the user retry. */
    suspend fun commitImportAsync(treeUri: String, parentDocId: String, rawName: String, asPdf: Boolean = false): String? {
        importing = true
        return try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                commitImport(treeUri, parentDocId, rawName, asPdf)
            }
        } finally {
            importing = false
        }
    }

    /** Queues a multi-file PDF pick; the explorer commits it into whichever folder it is showing. */
    fun requestImports(items: List<PendingImport>) {
        pendingImports = items
    }

    /** Imports every queued PDF into [parentDocId] one at a time; returns how many landed. Each file
     *  is staged to its own temp, written into its `.pnote`, then dropped before the next is opened,
     *  so a batch costs the same memory as a single import however long the list is. Names come from
     *  the source files. Cancel stops after the file in flight, discarding only that one; whatever
     *  already landed stays. [importProgress] drives the dialog's count. IO — runs off-thread. */
    suspend fun commitImportsAsync(treeUri: String, parentDocId: String, asPdf: Boolean = false): Int {
        val items = pendingImports
        if (items.isEmpty() || importing) return 0 // a second tap while the first lot is landing
        importCancelled.set(false)
        importing = true
        importProgress = ImportProgress(0, items.size)
        return try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                var done = 0
                val pick = VersionPick(several = items.size > 1)
                for (item in items) {
                    if (importCancelled.get()) break
                    if (asPdf && item.kind == ImportKind.PDF && isUnderTree(item.uri, treeUri)) {
                        done++ // already a PDF in the folder: there is nothing to copy
                    } else {
                        val staged = runCatching {
                            appContext.contentResolver.openInputStream(android.net.Uri.parse(item.uri))?.let { stageImport(it) }
                        }.getOrNull()
                        if (staged != null) {
                            try {
                                val made = if (asPdf && item.kind == ImportKind.PDF) createPdfCopy(treeUri, parentDocId, item.defaultName, staged)
                                else pick.make { createImportedNoteFile(treeUri, parentDocId, item.defaultName, staged, item, it) }
                                if (made != null) done++
                            } finally {
                                staged.delete()
                            }
                        }
                    }
                    importProgress = ImportProgress(done, items.size)
                }
                done
            }
        } finally {
            pendingImports = emptyList()
            importProgress = null
            importing = false
        }
    }

    /** Aborts an in-flight import (the dialog's Cancel) so its stream-copy stops at the next buffer. */
    fun cancelImportInProgress() { importCancelled.set(true) }

    /** A converted file shows the first page it showed before: its cached tile goes with it to the new file. */
    private fun carryTileAcross(oldUri: String, newUri: String) {
        val generation = thumbnailGeneration
        val old = oldUri
        val new = newUri
        if (old == new) return
        for ((from, to) in listOf(old to new, pageThumbKey(old) to pageThumbKey(new))) {
            val bmp = runCatching { thumbCache.load(from, generation) }.getOrNull() ?: continue
            thumbCache.store(to, bmp, generation)
            publishThumbnail(to, bmp, generation, tileEpoch)
        }
    }

    /**
     * Convert the stored file at [uri] in place: a note into an xnotes PDF, or a PDF into a note.
     * The new file takes the old one's place in its folder under the other extension, and all that
     * is remembered about the old one goes with it. Runs behind the progress dialog, which can
     * cancel it until the new file is written; [onDone] gets the new file's uri, or null.
     */
    fun convertDocument(uri: String, onDone: (String?) -> Unit = {}) {
        val root = browseRoot ?: return onDone(null)
        autosaveScope.launch {
            importCancelled.set(false)
            val name = withContext(Dispatchers.IO) { queryDisplayName(android.net.Uri.parse(uri)) }.orEmpty()
            val toPdf = when (com.xnotes.core.util.DocumentKind.ofName(name)) {
                com.xnotes.core.util.DocumentKind.NOTE -> true
                com.xnotes.core.util.DocumentKind.PDF -> false
                else -> return@launch onDone(null)
            }
            noteWriteJob?.join() // a save of this very file may still be going out
            busyWith = if (toPdf) R.string.converting_to_pdf else R.string.converting_to_note
            importing = true
            val made = try {
                // The question is asked between two runs of the work, since the first holds the file's lock.
                withContext(Dispatchers.IO) { runCatching { VersionPick(several = false).make { convertFile(root, uri, name, toPdf, it) } }.getOrNull() }
            } finally {
                importing = false
                busyWith = null
            }
            if (made == null && !importCancelled.get()) message = appContext.getString(R.string.err_convert_to_note)
            onDone(made)
        }
    }

    /** [convertDocument]'s work; [version] is as for [noteToMake], which throws for the user to be asked. IO. */
    private fun convertFile(root: String, uri: String, name: String, toPdf: Boolean, version: PdfVersion?): String? {
        val parentId = parentDocIdOf(uri) ?: return null
        val kind = if (toPdf) com.xnotes.core.util.DocumentKind.PDF else com.xnotes.core.util.DocumentKind.NOTE
        val newName = uniqueDocumentName(root, parentId, com.xnotes.core.util.DocumentKind.stripSuffix(name), kind)
        val made = java.io.File.createTempFile("convert", kind.suffix, saveTmpDir)
        var newUri: String? = null
        try {
            // The new file's bytes first, in private storage: nothing in the folder changes until they are whole.
            val whole = if (toPdf) {
                val note = java.io.File.createTempFile("note", ".xnote", saveTmpDir)
                try {
                    java.io.FileOutputStream(note).use { copyFileTo(uri, it) }
                    exportNoteFile(note, newName, made, isCancelled = { importCancelled.get() })
                } finally {
                    note.delete()
                }
            } else {
                com.xnotes.platform.PdfExports.hold(uri) // no export of it while its note is read out
                com.xnotes.platform.PdfExports.locked(uri) { noteOfPdf(uri, made, version) }
            }
            if (!whole || importCancelled.get()) return null
            newUri = createNoteFile(root, parentId, newName, if (toPdf) PDF_MIME else "application/octet-stream") { out ->
                java.io.FileInputStream(made).use { it.copyTo(out, copyBuffer) }
            } ?: return null
            // All that is remembered about the file goes to the new one, and then the old one goes.
            runCatching { moveItemColor(root, parentId, name, newName) }
            runCatching { moveItemMetadata(root, parentId, name, newName) }
            carryTileAcross(uri, newUri)
            if (state.document.path == uri) {
                state.document.path = newUri
                state.document.displayName = newName
                if (autosaveUri == uri) autosaveUri = newUri
            }
            onDocumentMoved(uri, newUri, newName)
            com.xnotes.platform.PdfExports.fresh(newUri) // a new PDF's pages are level with its note; a note has none to draw
            runCatching { android.provider.DocumentsContract.deleteDocument(appContext.contentResolver, android.net.Uri.parse(uri)) }
            return newUri
        } finally {
            made.delete()
            if (!toPdf) {
                com.xnotes.platform.PdfExports.release(uri)
                newUri?.let { com.xnotes.platform.PdfExports.release(it) }
            }
        }
    }

    /**
     * Write the note the PDF at [uri] stands for into [to]: the one it carries, or for a plain PDF
     * a new one of its pages, as Make a note makes. False when the PDF cannot be read. [version]
     * is as for [noteToMake], which throws for the user to be asked.
     */
    private fun noteOfPdf(uri: String, to: java.io.File, version: PdfVersion?): Boolean {
        val staged = appContext.contentResolver.openInputStream(android.net.Uri.parse(uri))?.let { stageImport(it) } ?: return false
        var pages = staged
        try {
            val peek = com.xnotes.platform.PdfSource.open(staged)
            val carries = try {
                peek.attachmentNames().any { com.xnotes.platform.PdfNote.isNote(it) }
            } finally {
                peek.close()
            }
            if (carries) {
                noteToMake(staged, version)?.let { note ->
                    try {
                        note.copyTo(to, overwrite = true)
                    } finally {
                        note.delete()
                    }
                    return true
                }
                // The pages are taken instead, without the note riding along inside them.
                pages = java.io.File.createTempFile("plain", ".pdf", pdfDir)
                com.xnotes.platform.PdfNote.strip(staged, pages, exportMemory())
            }
            val source = com.xnotes.platform.PdfSource.open(pages)
            try {
                lastImportError = source.openError
                if (source.pageCount == 0) return false
                val doc = stampNewNoteDefaults(com.xnotes.platform.PdfImporter.import(source, state.document.dpi))
                doc.created = createdStore.get(documentKey(uri)) ?: System.currentTimeMillis()
                java.io.FileOutputStream(to).use { codec.write(doc, it) { importCancelled.get() } }
                return true
            } finally {
                source.close()
            }
        } finally {
            staged.delete()
            if (pages !== staged) pages.delete()
        }
    }

    /** Renames a document (file or folder) to [newName]; follows the open note. IO, call off-thread. */
    fun renameDocument(docUri: String, newName: String): Boolean {
        val root = browseRoot
        val source = android.net.Uri.parse(docUri)
        val docId = runCatching { android.provider.DocumentsContract.getDocumentId(source) }.getOrNull()
        val parent = docId?.substringBeforeLast('/', "")
        val treeUri = root ?: ""
        val isDir = runCatching {
            appContext.contentResolver.getType(source) == android.provider.DocumentsContract.Document.MIME_TYPE_DIR
        }.getOrDefault(false)
        val keepDirId = if (isDir) vaultDirIdOf(treeUri, docUri) else null
        val physical = if (treeUri.isNotEmpty() && parent != null && parent.isNotEmpty()) {
            vaultPhysicalName(treeUri, parent, newName, isDir, keepDirId)?.first
        } else null
        if (treeUri.isNotEmpty() && parent != null && parent.isNotEmpty() &&
            vaultCovering(treeUri, parent)?.let { vaultFormatCache[it] == true } == true && physical == null
        ) return false
        val result = runCatching {
            android.provider.DocumentsContract.renameDocument(appContext.contentResolver, source, physical ?: newName)
        }
        if (result.isFailure) return false
        val resultUri = result.getOrNull()?.toString() ?: docUri
        if (resultUri != docUri && root != null && physical != null && isDir && keepDirId != null) {
            val newId = runCatching { android.provider.DocumentsContract.getDocumentId(android.net.Uri.parse(resultUri)) }.getOrNull()
            if (newId != null) vaultDirCache["$treeUri|$newId"] = keepDirId
        }
        if (state.document.path == docUri) {
            state.document.path = resultUri
            openVaultId = vaultOf(resultUri)
            state.document.displayName = newName
            if (autosaveUri == docUri) autosaveUri = resultUri
            title = state.document.title
        }
        onDocumentMoved(docUri, resultUri, newName)
        return true
    }

    /** Carry everything keyed by a document's identity across a rename or move; [newName] is set for a rename. */
    private fun onDocumentMoved(oldUri: String, newUri: String, newName: String? = null) {
        com.xnotes.platform.sync.SyncEngine.localMoved(oldUri, newUri)
        val from = documentKey(oldUri)
        val to = documentKey(newUri)
        tabsOrNull?.moved(oldUri, newUri, newName)
        if (oldUri != newUri) repin(oldUri, newUri)
        if (oldUri != newUri) {
            createdStore.rekeyTree(from, to)
            viewStates.rekeyTree(from, to)
            docMeta.rekeyTree(from, to)
            colorIndex.moved(from, to, parentDocIdOf(newUri))
            keywordIndex.moved(oldUri, newUri, newName)
            rekeyTabUi(from, to)
            // Rows/counts keyed by the old ids are stale, and the new parents changed shape.
            dropListingCaches(from.substringBefore('|'), from.substringAfter('|'), to.substringAfter('|'))
            knownStamps.remove(oldUri)?.let { knownStamps[newUri] = it }
            knownEntries.remove(oldUri)?.let { knownEntries[newUri] = it }
            knownEnds.remove(oldUri)?.let { knownEnds[newUri] = it }
            pdfTails.remove(oldUri)?.let { pdfTails[newUri] = it }
            com.xnotes.platform.PdfExports.moved(oldUri, newUri, newName ?: queryDisplayName(android.net.Uri.parse(newUri)).orEmpty())
            invalidateThumb(oldUri)
            runCatching { noteLinkIndex.remap(oldUri, newUri, newName) }
            runCatching { llmRagIndex.remap(oldUri, newUri, newName) }
        }
        val tree = browseRoot?.let { android.net.Uri.parse(it) } ?: return
        fun follow(uri: String): String? {
            val key = com.xnotes.core.util.DocKeys.moved(documentKey(uri), from, to) ?: return null
            return android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, key.substringAfter('|')).toString()
        }
        autosaveScope.launch {
            setRecents(recentDocs.map { r -> follow(r.uri)?.let { r.copy(uri = it) } ?: r })
            val movedViews = folderViews.mapKeys { (k, _) -> com.xnotes.core.util.DocKeys.moved(k, from, to) ?: k }
            if (movedViews != folderViews) {
                folderViews = movedViews
                settings = settings.copy(folderViews = movedViews)
                saveSettingsSoon()
            }
            settings.lastFolder?.let { last -> follow(last)?.let { setLastFolder(it) } }
            savePins(pinnedFolders.map { pin ->
                val key = com.xnotes.core.util.DocKeys.moved(documentKey(pin.uri), from, to) ?: return@map pin
                val uri = if (key == documentKey(pin.uri)) pin.uri
                else android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, key.substringAfter('|')).toString()
                com.xnotes.settings.PinnedFolder(uri, if (key == to && newName != null) newName else pin.name)
            })
        }
    }

    /** The created time for a file just read: its own when it records one, else the earliest clue; cached either way. IO. */
    private fun settleCreated(uri: String, own: Long?, vaultId: String? = null): Long? {
        val key = documentKey(uri)
        val created = own ?: com.xnotes.core.util.DocKeys.inferCreated(createdStore.get(key), stampOf(uri)?.modified)
        // Vault contents keep their times in memory only (doc.created); the disk store would leak their ids.
        if (vaultId == null) created?.let { createdStore.put(key, it) }
        return created
    }

    /**
     * Renames the currently open note. With a backing file it renames the file (and
     * follows it, like [renameDocument]); with none it just sets the in-memory title
     * the next save will use. Main thread — touches Compose state; the file rename is
     * a quick provider call. Returns false on a blank name or a failed file rename.
     */
    fun renameCurrentDocument(rawName: String): Boolean {
        val name = rawName.trim()
        if (name.isEmpty()) return false
        val fileName = com.xnotes.core.util.DocumentKind.ofName(name)?.let { name }
            ?: "$name${com.xnotes.core.util.DocumentKind.NOTE.suffix}"
        val uri = currentUri
        if (uri == null) {
            state.document.displayName = fileName
            title = state.document.title
            return true
        }
        val oldName = queryDisplayName(android.net.Uri.parse(uri))
        val ok = renameDocument(uri, fileName)
        if (ok && oldName != null && oldName != fileName) {
            val rootUri = browseRoot
            val parent = parentDocIdOf(uri)
            if (rootUri != null && parent != null) {
                autosaveScope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching { moveItemColor(rootUri, parent, oldName, fileName) }
                        runCatching { moveItemMetadata(rootUri, parent, oldName, fileName) }
                    }
                    treeVersion++
                }
            }
        }
        return ok
    }

    /** Deletes a document (file or folder), then erases every trace of it. IO, call off-thread. */
    fun deleteDocument(docUri: String): Boolean = runCatching {
        val ok = android.provider.DocumentsContract.deleteDocument(appContext.contentResolver, android.net.Uri.parse(docUri))
        if (ok) purgeDeleted(docUri)
        ok
    }.getOrDefault(false)

    /**
     * Drop cached listings and counts touched by a structural change of [docIds] (deleted
     * or moved items/folders): snapshots of the subtrees themselves, which no longer exist
     * there, and of their parents, whose rows/counts changed. The next listing rewrites them.
     */
    private fun dropListingCaches(auth: String?, vararg docIds: String) {
        for (id in docIds) {
            val prefix = "$auth|$id"
            folderListings.dropMatching { com.xnotes.core.util.DocKeys.within(it, prefix) }
            folderCountStore.removeMatching { com.xnotes.core.util.DocKeys.within(it, prefix) }
            val parent = id.substringBeforeLast('/', "")
            if (parent.isNotEmpty() && parent != id) {
                folderListings.dropParent("$auth|$parent")
                folderCountStore.remove("$auth|$parent")
            }
        }
    }

    /**
     * Erase every trace of a just-deleted document — or, when it's a folder, everything beneath
     * it: discard the open note if it was the deleted file, drop matching recents, and discard
     * their cached thumbnails and remembered views. Matching is by document identity (authority +
     * id), not the raw URI string, so a file reached through more than one URI form is fully
     * purged. Discarding the open note is what stops it from coming back — via [persist] re-adding
     * it to recents, autosave rewriting its file, or the unsaved-changes guard offering to save it.
     */
    private fun purgeDeleted(docUri: String) {
        com.xnotes.platform.sync.SyncEngine.localDeleted(docUri)
        com.xnotes.platform.PdfExports.gone(docUri)
        val target = android.net.Uri.parse(docUri)
        val delId = runCatching { android.provider.DocumentsContract.getDocumentId(target) }.getOrNull() ?: return
        val auth = target.authority

        // Forget the deleted note's remembered zoom/scroll — and every note's under a deleted folder.
        // View-state and creation-time keys are document identities ("$auth|$id", see documentKey), so
        // match them by prefix. This runs whether or not the note is on screen, so a same-named file later
        // created in this folder (the local provider reuses the path-derived id) starts at fit-width
        // instead of inheriting the dead note's view.
        val keyPrefix = "$auth|$delId"
        viewStates.removeMatching { it == keyPrefix || it.startsWith("$keyPrefix/") }

        detachIfOpen(docUri)

        // Forget the deleted item's tracked creation time (and the whole subtree's, for a folder),
        // matched the same way as the view state, and drop its cached tile.
        createdStore.removeMatching { it == keyPrefix || it.startsWith("$keyPrefix/") }
        docMeta.removeMatching { com.xnotes.core.util.DocKeys.within(it, keyPrefix) }
        colorIndex.removeMatching { com.xnotes.core.util.DocKeys.within(it, keyPrefix) }
        keywordIndex.removeTree(auth.orEmpty(), delId)
        dropListingCaches(auth, delId)
        tabZoomLocked.keys.removeAll { com.xnotes.core.util.DocKeys.within(it, keyPrefix) }
        tabSidebarVisible.keys.removeAll { com.xnotes.core.util.DocKeys.within(it, keyPrefix) }
        tabSidePanelTab.keys.removeAll { com.xnotes.core.util.DocKeys.within(it, keyPrefix) }
        if (folderViews.keys.any { com.xnotes.core.util.DocKeys.within(it, keyPrefix) }) {
            folderViews = folderViews.filterKeys { !com.xnotes.core.util.DocKeys.within(it, keyPrefix) }
            settings = settings.copy(folderViews = folderViews)
            saveSettingsSoon()
        }
        purgeAudioPositions(auth, delId)
        invalidateThumb(docUri)
        dropPinsWithin(docUri)
        dropRecentsWithin(docUri)
        dropGrantsWithin(docUri)
        runCatching { noteLinkIndex.remove(docUri) }
        runCatching { llmRagIndex.removeNote(docUri) }
    }

    /** Drop recording positions for anything at or under the deleted document id. */
    private fun purgeAudioPositions(auth: String?, docId: String) {
        com.xnotes.platform.AudioPositions.removeMatching { key ->
            val base = key.substringBeforeLast('#')
            if (auth != null && base.startsWith("$auth|")) com.xnotes.core.util.DocKeys.within(base, "$auth|$docId")
            else {
                val rawId = runCatching { android.provider.DocumentsContract.getDocumentId(android.net.Uri.parse(base)) }.getOrNull()
                rawId != null && com.xnotes.core.util.DocKeys.within(rawId, docId)
            }
        }
    }

    /** Drop every pin at or under [docUri], a deleted or trashed folder. */
    private fun dropPinsWithin(docUri: String) {
        val key = documentKey(docUri)
        autosaveScope.launch { savePins(pinnedFolders.filterNot { com.xnotes.core.util.DocKeys.within(documentKey(it.uri), key) }) }
    }

    /**
     * Revoke every share grant at or under [docUri], before the delete lands:
     * grant ids are path-derived, so a same-named file recreated later would
     * otherwise inherit the dead file's shares.
     */
    private fun dropGrantsWithin(docUri: String) {
        purgeScope.launch {
            runCatching { com.xnotes.share.db.ShareStore.of(appContext).revokeSubtree(docUri) }
        }
    }

    /**
     * The note on screen was just deleted or trashed. Detach it at once (cancel autosave, drop its path, mark it
     * clean) so nothing can rewrite the file or prompt to "save" it back, then drop the document itself for a
     * fresh blank note on the main thread. The identity guard skips that reset if another note opened meanwhile.
     */
    private fun detachIfOpen(docUri: String) {
        val target = android.net.Uri.parse(docUri)
        val delId = runCatching { android.provider.DocumentsContract.getDocumentId(target) }.getOrNull() ?: return
        val auth = target.authority
        fun matches(uri: String): Boolean {
            val u = android.net.Uri.parse(uri)
            val rid = runCatching { android.provider.DocumentsContract.getDocumentId(u) }.getOrNull() ?: return false
            return u.authority == auth && (rid == delId || rid.startsWith("$delId/"))
        }
        // With tabs, every pane lets go of a deleted file, and its tab closes with nothing to save.
        tabsOrNull?.let { tabs ->
            for (pane in listOfNotNull(this, secondary)) pane.forgetFile(::matches)
            tabs.deleted(::matches)
            return
        }
        if (currentUri?.let { matches(it) } == true) {
            val deleted = state.document
            noteDebounceJob?.cancel()
            autosaveUri = null
            deleted.path = null
            deleted.dirty = false
            dirty = false
            // Only reset to a fresh page if the deleted note is actually on screen; while on backstage
            // (noteOpen == false) the detached buffer is left as-is so we don't pop into a blank editor.
            autosaveScope.launch { if (state.document === deleted && noteOpen) newNote() }
        }
    }

    /** The file the document on screen came from was deleted: it is let go of, unsaved and bound to nothing. */
    private fun forgetFile(matches: (String) -> Boolean) {
        if (canvasOpen) {
            val doc = infiniteOrNull?.document ?: return
            if (doc.path?.let(matches) != true) return
            canvasDebounceJob?.cancel()
            canvasAutosaveUri = null
            doc.path = null
            doc.dirty = false
            return
        }
        if (state.document.path?.let(matches) != true) return
        noteDebounceJob?.cancel()
        autosaveUri = null
        state.document.path = null
        state.document.dirty = false
        dirty = false
    }

    /** A file open here moved from [old] to [new], renamed [name] when it was: the document follows it. */
    internal fun followMove(old: String, new: String, name: String?) {
        if (canvasOpen) {
            val doc = infiniteOrNull?.document ?: return
            if (doc.path != old) return
            doc.path = new
            name?.let { doc.displayName = it }
            if (canvasAutosaveUri == old) canvasAutosaveUri = new
            return
        }
        if (state.document.path != old) return
        state.document.path = new
        name?.let { state.document.displayName = it }
        if (autosaveUri == old) autosaveUri = new
        title = state.document.title
    }

    /**
     * Copies [sourceUri] into the folder [targetParentDocId] within [treeUri]. On a name clash — most
     * often pasting a copy into the same folder — a file is duplicated under a free "… copy" name
     * rather than failing. (A folder can't be byte-streamed, so a folder name clash still fails.)
     * IO, call off-thread.
     */
    fun copyDocumentInto(treeUri: String, sourceUri: String, targetParentDocId: String): Boolean {
        val ok = copyDocumentAs(treeUri, sourceUri, targetParentDocId) != null
        if (ok) keywordIndex.invalidateWarm()
        return ok
    }

    /** [copyDocumentInto], returning the copy's name, or null when it failed. */
    private fun copyDocumentAs(treeUri: String, sourceUri: String, targetParentDocId: String): String? = runCatching {
        val srcVault = protectingVault(treeUri, sourceUri)
        val dstVault = vaultCovering(treeUri, targetParentDocId)
        // Same vault (or no vault): never nest an encrypted folder inside another via copy.
        val srcDocId = runCatching { android.provider.DocumentsContract.getDocumentId(android.net.Uri.parse(sourceUri)) }.getOrNull()
        if (srcDocId != null && isVaultRoot(treeUri, srcDocId) && vaultCovering(treeUri, targetParentDocId) != null) {
            return@runCatching null
        }
        // Opaque encrypted entries cannot be copied natively: their physical names depend on the
        // destination folder key and a raw copy would collide or leak. Transcode in memory.
        val srcObf = srcVault?.let { vaultFormatCache[it] == true } == true
        val dstObf = dstVault?.let { vaultFormatCache[it] == true } == true
        if (srcVault != dstVault || srcObf || dstObf) {
            return@runCatching transcodeDocument(treeUri, sourceUri, targetParentDocId)
        }
        val tree = android.net.Uri.parse(treeUri)
        val target = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, targetParentDocId)
        val src = android.net.Uri.parse(sourceUri)
        val srcName = queryDisplayName(src) ?: return@runCatching null
        // Native copy first: it succeeds outright when there's no name clash (e.g. a different folder).
        // Wrapped on its own, because providers *throw* (rather than return null) on a same-name clash —
        // we must catch that here so it falls through to making a renamed duplicate below instead of
        // failing the whole paste.
        val direct = runCatching {
            android.provider.DocumentsContract.copyDocument(appContext.contentResolver, src, target)
        }.getOrNull()
        if (direct != null) return@runCatching queryDisplayName(direct) ?: srcName
        // The clash case (usually pasting into the same folder): duplicate under a free "… copy" name.
        val isDir = appContext.contentResolver.getType(src) == android.provider.DocumentsContract.Document.MIME_TYPE_DIR
        val taken = browseChildren(treeUri, targetParentDocId).mapTo(HashSet()) { it.name.lowercase() }
        val newName = uniqueCopyName(srcName, taken, splitExtension = !isDir)
        if (isDir) {
            newName.takeIf { copyFolderAs(treeUri, src, target, newName) }
        } else {
            val newUri = android.provider.DocumentsContract.createDocument(
                appContext.contentResolver, target, "application/octet-stream", newName,
            ) ?: return@runCatching null
            val copied = runCatching {
                appContext.contentResolver.openInputStream(src)?.use { input ->
                    appContext.contentResolver.openOutputStream(newUri, "wt")?.use { output -> input.copyTo(output); true } ?: false
                } ?: false
            }.getOrDefault(false)
            if (!copied) { runCatching { android.provider.DocumentsContract.deleteDocument(appContext.contentResolver, newUri) }; return@runCatching null }
            queryDisplayName(newUri) ?: newName
        }
    }.getOrNull()

    /**
     * Copies [sourceUri] into [targetParentDocId], decrypting and encrypting when the two sides sit
     * in different encrypted folders. Plaintext exists only in the copy buffer. IO.
     */
    private fun transcodeDocument(treeUri: String, sourceUri: String, targetParentDocId: String): String? {
        val srcVault = protectingVault(treeUri, sourceUri)
        val dstVault = vaultCovering(treeUri, targetParentDocId)
        // Either side locked means no key to decrypt/encrypt with; fail without touching disk.
        if (srcVault != null && !com.xnotes.crypto.VaultSession.isUnlocked(srcVault)) return null
        if (dstVault != null && !com.xnotes.crypto.VaultSession.isUnlocked(dstVault)) return null
        val src = android.net.Uri.parse(sourceUri)
        val name = queryDisplayName(src) ?: return null
        val isDir = appContext.contentResolver.getType(src) == android.provider.DocumentsContract.Document.MIME_TYPE_DIR
        val tree = android.net.Uri.parse(treeUri)
        val parent = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, targetParentDocId)
        val taken = browseChildren(treeUri, targetParentDocId).mapTo(HashSet()) { it.name.lowercase() }
        val newName = uniqueCopyName(name, taken, splitExtension = !isDir)
        if (isDir) {
            val folder = createChildUri(treeUri, targetParentDocId, android.provider.DocumentsContract.Document.MIME_TYPE_DIR, newName, isDir = true) ?: return null
            val newId = android.provider.DocumentsContract.getDocumentId(folder)
            val children = browseChildren(treeUri, browseDocId(sourceUri))
            for (child in children) {
                if (transcodeDocument(treeUri, child.documentUri, newId) == null) return null
            }
            return newName
        }
        val newUri = createChildUri(treeUri, targetParentDocId, "application/octet-stream", newName, isDir = false) ?: return null
        val copied = runCatching {
            openDocumentStream(sourceUri)?.use { input ->
                when (writeSealed(newUri.toString()) { out -> input.copyTo(out) }) {
                    SealedWrite.FAILED -> false
                    SealedWrite.DONE -> true
                    SealedWrite.NOT_VAULT -> appContext.contentResolver.openOutputStream(newUri, "wt")?.use { out -> input.copyTo(out); true } ?: false
                }
            } ?: false
        }.getOrDefault(false)
        if (!copied) {
            runCatching { android.provider.DocumentsContract.deleteDocument(appContext.contentResolver, newUri) }
            return null
        }
        return queryDisplayName(newUri) ?: newName
    }

    /** Copies [entries] into [targetParentDocId], colour codes, abstracts and keywords included; returns how many were copied. IO. */
    fun copyEntriesInto(treeUri: String, entries: List<BrowseEntry>, targetParentDocId: String): Int {
        val colors = HashMap<String, Rgba?>()
        val metas = HashMap<String, NoteMeta?>()
        var copied = 0
        for (e in entries) {
            val name = copyDocumentAs(treeUri, e.documentUri, targetParentDocId) ?: continue
            copied++
            e.color?.let { colors[name] = it }
            val todos = readTaskTodos(e.documentUri).orEmpty()
            val meta = NoteMeta(e.abstractText, e.keywords, todos).normalized()
            if (!meta.isEmpty) metas[name] = meta
        }
        setItemColors(treeUri, targetParentDocId, colors)
        setNoteMetadataChanges(treeUri, targetParentDocId, metas)
        if (copied > 0) keywordIndex.invalidateWarm()
        return copied
    }

    /**
     * Moves [entries] into [targetParentDocId], each from the folder it was listed in, carrying their colour
     * codes from the old folder's sidecar to the new one's. A folder never moves into itself. Returns how many
     * ended up in the target. IO.
     */
    fun moveEntriesInto(treeUri: String, entries: List<BrowseEntry>, targetParentDocId: String): Int {
        val carried = HashMap<String, Rgba?>()
        val cleared = HashMap<String, HashMap<String, Rgba?>>()
        val carriedMeta = HashMap<String, NoteMeta?>()
        val clearedMeta = HashMap<String, HashMap<String, NoteMeta?>>()
        var moved = 0
        for (e in entries) {
            if (e.parentDocId == targetParentDocId) { moved++; continue }
            if (e.isDir && com.xnotes.core.util.DocKeys.within(targetParentDocId, browseDocId(e.documentUri))) continue
            val name = moveDocumentAs(treeUri, e.documentUri, e.name, e.isDir, e.parentDocId, targetParentDocId) ?: continue
            moved++
            e.color?.let {
                carried[name] = it
                cleared.getOrPut(e.parentDocId) { HashMap() }[e.name] = null
            }
            val todos = readTaskTodos(e.documentUri).orEmpty()
            val meta = NoteMeta(e.abstractText, e.keywords, todos).normalized()
            if (!meta.isEmpty) {
                carriedMeta[name] = meta
                clearedMeta.getOrPut(e.parentDocId) { HashMap() }[e.name] = null
            }
        }
        for ((parent, changes) in cleared) setItemColors(treeUri, parent, changes)
        setItemColors(treeUri, targetParentDocId, carried)
        for ((parent, changes) in clearedMeta) setNoteMetadataChanges(treeUri, parent, changes)
        setNoteMetadataChanges(treeUri, targetParentDocId, carriedMeta)
        return moved
    }

    /**
     * Duplicates folder [srcFolder] into [targetParent] under [newName]. The new folder starts empty, so
     * each child copies in with no name clash and the provider's native copy recurses into subfolders.
     * Best-effort: returns false if any child failed (a partial copy is left in place). IO, call off-thread.
     */
    private fun copyFolderAs(treeUri: String, srcFolder: android.net.Uri, targetParent: android.net.Uri, newName: String): Boolean {
        val dest = android.provider.DocumentsContract.createDocument(
            appContext.contentResolver, targetParent, android.provider.DocumentsContract.Document.MIME_TYPE_DIR, newName,
        ) ?: return false
        val srcDocId = android.provider.DocumentsContract.getDocumentId(srcFolder)
        var ok = true
        for (child in childDocumentUris(treeUri, srcDocId)) {
            val copied = runCatching {
                android.provider.DocumentsContract.copyDocument(appContext.contentResolver, child, dest)
            }.getOrNull()
            if (copied == null) ok = false
        }
        return ok
    }

    /** Every child document URI under [folderDocId] in tree [treeUri] (all kinds, not just notes/folders). */
    private fun childDocumentUris(treeUri: String, folderDocId: String): List<android.net.Uri> {
        val tree = android.net.Uri.parse(treeUri)
        val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, folderDocId)
        val out = ArrayList<android.net.Uri>()
        runCatching {
            appContext.contentResolver.query(
                childrenUri, arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    out.add(android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id))
                }
            }
        }
        return out
    }

    /** A free name for a duplicate: the original if it's free, else "<stem> copy<.ext>" then "copy 2", "copy 3", … */
    private fun uniqueCopyName(name: String, taken: Set<String>, splitExtension: Boolean): String {
        if (name.lowercase() !in taken) return name
        val dot = if (splitExtension) name.lastIndexOf('.') else -1
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var candidate = "$stem copy$ext"
        var n = 2
        while (candidate.lowercase() in taken) { candidate = "$stem copy $n$ext"; n++ }
        return candidate
    }

    /** Moves [sourceUri] from [sourceParentDocId] into [targetParentDocId] within [treeUri]; follows the open note. IO. */
    fun moveDocumentInto(treeUri: String, sourceUri: String, sourceParentDocId: String, targetParentDocId: String): Boolean {
        // Pasting a cut into the folder the items already live in is a no-op (and SAF would reject the
        // same-parent move), so report success without touching anything.
        if (sourceParentDocId == targetParentDocId) return true
        // Never nest one encrypted folder inside another via move: the inner header would no
        // longer be reachable under its own key.
        val srcDocId = runCatching { android.provider.DocumentsContract.getDocumentId(android.net.Uri.parse(sourceUri)) }.getOrNull()
        if (srcDocId != null && isVaultRoot(treeUri, srcDocId) && vaultCovering(treeUri, targetParentDocId) != null) {
            return false
        }
        val srcVault = protectingVault(treeUri, sourceUri)
        val dstVault = vaultCovering(treeUri, targetParentDocId)
        if (srcVault != dstVault) {
            // Crossing a vault boundary decrypts and re-encrypts. Either side locked, or a
            // missing key, fails here without writing plaintext anywhere.
            if (srcVault != null && !com.xnotes.crypto.VaultSession.isUnlocked(srcVault)) return false
            if (dstVault != null && !com.xnotes.crypto.VaultSession.isUnlocked(dstVault)) return false
            val copied = transcodeDocument(treeUri, sourceUri, targetParentDocId) != null
            if (!copied) return false
            return deleteDocument(sourceUri)
        }
        val src = android.net.Uri.parse(sourceUri)
        val name = queryDisplayName(src) ?: return false
        val isDir = appContext.contentResolver.getType(src) == android.provider.DocumentsContract.Document.MIME_TYPE_DIR
        return moveDocumentAs(treeUri, sourceUri, name, isDir, sourceParentDocId, targetParentDocId) != null
    }

    /** Moves [sourceUri] into [targetParentDocId], as "Name (2)" when its [name] is taken there; returns the name it landed under. IO. */
    private fun moveDocumentAs(
        treeUri: String, sourceUri: String, name: String, isDir: Boolean, sourceParentDocId: String, targetParentDocId: String,
    ): String? = runCatching {
        if (sourceParentDocId == targetParentDocId) return@runCatching name
        val tree = android.net.Uri.parse(treeUri)
        val resolver = appContext.contentResolver
        val sourceParent = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, sourceParentDocId)
        val target = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, targetParentDocId)
        val sourceDir = vaultDirFor(treeUri, sourceParentDocId)
        val targetDir = vaultDirFor(treeUri, targetParentDocId)
        val sourceSealed = vaultCovering(treeUri, sourceParentDocId)?.let { vaultFormatCache[it] == true } == true
        val targetSealed = vaultCovering(treeUri, targetParentDocId)?.let { vaultFormatCache[it] == true } == true
        if ((sourceSealed && sourceDir == null) || (targetSealed && targetDir == null)) return@runCatching null
        var uri = android.net.Uri.parse(sourceUri)
        val taken = childRows(tree, targetParentDocId).mapTo(HashSet()) { it.second.lowercase() }
        // The rename happens where the file is now, so the new name has to be free in both folders.
        val free = if (name.lowercase() in taken) {
            freeName(name, taken + childRows(tree, sourceParentDocId).map { it.second.lowercase() }, splitExtension = !isDir)
        } else {
            name
        }
        val mappedPhysical = if (targetDir != null) {
            vaultPhysicalName(treeUri, targetParentDocId, free, isDir, if (isDir) vaultDirIdOf(treeUri, sourceUri) else null)?.first
        } else null
        val oldPhysical = runCatching { android.provider.DocumentsContract.getDocumentId(uri).substringAfterLast('/') }.getOrNull()
        val needsRename = free != name || (mappedPhysical != null && mappedPhysical != oldPhysical)
        val renameTo = mappedPhysical ?: free
        if (needsRename) uri = android.provider.DocumentsContract.renameDocument(resolver, uri, renameTo) ?: return@runCatching null
        val newUri = runCatching { android.provider.DocumentsContract.moveDocument(resolver, uri, sourceParent, target) }.getOrNull()
        if (newUri == null) {
            if (needsRename) runCatching { android.provider.DocumentsContract.renameDocument(resolver, uri, oldPhysical ?: name) }
            return@runCatching null
        }
        if (targetDir != null && isDir) {
            vaultDirIdOf(treeUri, sourceUri)?.let { id ->
                runCatching { android.provider.DocumentsContract.getDocumentId(newUri) }.getOrNull()?.let { vaultDirCache["$treeUri|$it"] = id }
            }
        }
        // A provider may still have picked a name of its own, so the one it gave is the one kept.
        val landed = if (free != name) queryDisplayName(newUri) ?: free else name
        if (state.document.path == sourceUri) {
            state.document.path = newUri.toString()
            openVaultId = vaultOf(newUri.toString())
            if (autosaveUri == sourceUri) autosaveUri = newUri.toString()
            if (landed != name) { state.document.displayName = landed; title = state.document.title }
        }
        onDocumentMoved(sourceUri, newUri.toString(), landed.takeIf { it != name })
        landed
    }.getOrNull()

    // --- autosave (notes living in the granted folder write back automatically) ---

    private fun isUnderTree(fileUri: String, treeUri: String): Boolean = runCatching {
        val f = android.net.Uri.parse(fileUri)
        val t = android.net.Uri.parse(treeUri)
        if (f.authority != t.authority) return false
        val treeId = android.provider.DocumentsContract.getTreeDocumentId(t)
        val fileId = android.provider.DocumentsContract.getDocumentId(f)
        fileId == treeId || fileId.startsWith("$treeId/")
    }.getOrDefault(false)

    // --- divergence guard (something else rewrote the file underneath the open editor) ---

    // What the app knows of each file it wrote is shared by every pane: a tab's document moves from
    // pane to pane, and one file is only ever open in one tab.

    /** The stamp each file carried after xnotes last opened or wrote it, by uri. */
    private val knownStamps = FileKnowledge.stamps

    /** Each file's zip directory as xnotes last read or wrote it, by uri: what a moved stamp is checked against. */
    private val knownEntries = FileKnowledge.entries

    /** The last bytes of each PDF as xnotes last read or wrote it, by uri: a PDF's stand-in for [knownEntries]. */
    private val knownEnds = FileKnowledge.ends

    /** The tail xnotes has written into each PDF since that file was last whole, by uri: the one a save may rewrite. */
    private val pdfTails = FileKnowledge.tails

    /** Where a fork landed: the new file's uri, and the name to show the user. */
    private class Fork(val uri: String, val name: String)

    /** Where a guarded save landed; [fork] is null when it wrote the file in place as usual. */
    private class SaveResult(val uri: String, val fork: Fork?)

    /** The forks made, so a save queued before its document forked follows it into the fork. */
    private val forks = FileKnowledge.forks

    /** Size + mtime of the document at [uri], or null when the provider will not report either. */
    private fun stampOf(uri: String): FileStamp? = runCatching {
        appContext.contentResolver.query(
            android.net.Uri.parse(uri),
            arrayOf(
                android.provider.OpenableColumns.SIZE,
                android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            ),
            null, null, null,
        )?.use { c ->
            if (!c.moveToFirst()) return@use null
            val size = if (c.isNull(0)) -1L else c.getLong(0)
            val modified = if (c.isNull(1)) -1L else c.getLong(1)
            if (size < 0L && modified < 0L) null else FileStamp(size, modified)
        }
    }.getOrNull()

    /**
     * The zip directory of the document at [uri], or null when it cannot be read as one.
     *
     * The stream built on the descriptor is never closed: closing it closes that descriptor, and the
     * ParcelFileDescriptor would then close a number the system may already have handed to something
     * else. Only the descriptor itself is closed, once.
     */
    private fun entriesOf(uri: String): com.xnotes.format.ZipTail.Directory? = runCatching {
        appContext.contentResolver.openFileDescriptor(android.net.Uri.parse(uri), "r")?.use { pfd ->
            com.xnotes.format.ZipTail.read(java.io.FileInputStream(pfd.fileDescriptor).channel)
        }
    }.getOrNull()

    /** The zip directory of [temp], the file a save was just copied from, or null when it cannot be read. */
    private fun entriesIn(temp: java.io.File): com.xnotes.format.ZipTail.Directory? =
        runCatching { java.io.FileInputStream(temp).use { com.xnotes.format.ZipTail.read(it.channel) } }.getOrNull()

    /** Whether the stored file at [uri] is a `.pdf`, by its name. */
    private fun isPdfFile(uri: String): Boolean {
        val u = android.net.Uri.parse(uri)
        // The open note's own name, else a name a path-like document id ends in; the provider is only asked when neither says.
        val name = state.document.displayName?.takeIf { uri == state.document.path }
            ?: u.lastPathSegment?.takeIf { com.xnotes.core.util.DocumentKind.isDocument(it) }
            ?: queryDisplayName(u)
        return com.xnotes.core.util.DocumentKind.ofName(name.orEmpty()) == com.xnotes.core.util.DocumentKind.PDF
    }

    /** The PDF at [uri] as one channel that reads and writes, handed to [block]; null when its provider will not open it so. */
    private fun <T> withPdfFile(uri: String, block: (java.nio.channels.FileChannel) -> T): T? =
        appContext.contentResolver.openFileDescriptor(android.net.Uri.parse(uri), "rw")?.use { pfd ->
            // As in [entriesOf], the streams built on the descriptor are never closed.
            block(
                com.xnotes.format.ReadWriteChannel(
                    java.io.FileInputStream(pfd.fileDescriptor).channel,
                    java.io.FileOutputStream(pfd.fileDescriptor).channel,
                ),
            )
        }

    /** What the PDF at [uri] is as it stands, or null when it cannot be read. */
    private fun inspectPdf(uri: String): com.xnotes.format.XnotesPdf.Inspection? = runCatching {
        appContext.contentResolver.openFileDescriptor(android.net.Uri.parse(uri), "r")?.use { pfd ->
            com.xnotes.format.XnotesPdf.inspect(java.io.FileInputStream(pfd.fileDescriptor).channel)
        }
    }.getOrNull()

    /** The last bytes of the PDF at [uri], or null when they cannot be read. */
    private fun endOfPdf(uri: String): ByteArray? = runCatching {
        appContext.contentResolver.openFileDescriptor(android.net.Uri.parse(uri), "r")?.use { pfd ->
            com.xnotes.format.XnotesPdf.ending(java.io.FileInputStream(pfd.fileDescriptor).channel)
        }
    }.getOrNull()

    /**
     * Keep what [uri] holds now as the file this editor knows: the stamp its provider reports, and
     * its zip directory, which is [entries] when the caller has just written the file and is read
     * back from it otherwise. Forgets both when the provider reports no stamp.
     */
    private fun rememberStamp(uri: String, entries: com.xnotes.format.ZipTail.Directory? = null) {
        if (isPdfFile(uri)) {
            // A PDF is no zip to read a directory from: its last bytes stand in, and move with every save.
            // Inside a vault the on-disk file is an XNE1 envelope, so its raw end cannot be inspected;
            // the provider stamp alone still detects changes between saves.
            val end = if (openVaultId != null) null else endOfPdf(uri)
            val stamp = stampOf(uri)
            if (stamp != null) knownStamps[uri] = stamp else knownStamps.remove(uri)
            if (stamp != null && end != null) knownEnds[uri] = end else knownEnds.remove(uri)
            return
        }
        val dir = entries ?: entriesOf(uri)
        val stamp = stampOf(uri)
        if (stamp != null) knownStamps[uri] = stamp else knownStamps.remove(uri)
        if (stamp != null && dir != null) knownEntries[uri] = dir else knownEntries.remove(uri)
    }

    /**
     * Has something else rewritten [uri] since this editor last wrote it? A folder-sync app pulling
     * in the other device's copy does exactly that, and so does the other split pane holding the same
     * note. Writing in place would then throw away whatever they put there, with no error and no
     * conflict copy, so the caller forks instead.
     *
     * An unreadable stamp is **not** evidence. A provider that won't report size or mtime must never
     * trigger a fork: a spurious duplicate file is a worse default than the plain write. Nor is an
     * mtime that drifted under two seconds at the same size, which SD cards do on their own.
     *
     * A stamp that did move is only a reason to look. Some storage reports a modified time that
     * settles later with nobody writing, so the file counts as changed only when its zip directory
     * no longer matches the one this editor knows, or cannot be compared with it.
     */
    private fun changedUnderneath(uri: String): Boolean {
        val known = knownStamps[uri] ?: return false
        val now = stampOf(uri) ?: return false
        if (known.matches(now)) return false
        knownEnds[uri]?.let { end ->
            if (endOfPdf(uri)?.contentEquals(end) != true) return true
            knownStamps[uri] = now // the same save under a new stamp
            return false
        }
        val entries = knownEntries[uri] ?: return true
        if (entriesOf(uri)?.let { entries.sameAs(it) } != true) return true
        knownStamps[uri] = now // the same save under a new stamp; the stamp is what was wrong
        return false
    }

    /** The parent folder's document id for the file at [uri], or null when it has none. */
    private fun parentDocIdOf(uri: String): String? {
        val id = runCatching {
            android.provider.DocumentsContract.getDocumentId(android.net.Uri.parse(uri))
        }.getOrNull() ?: return null
        return id.substringBeforeLast('/', "").ifEmpty { null }
    }

    /** The name a fork numbered from [title] takes, de-duplicated the usual way (`title_1`, `title_2`, ...). */
    private fun forkName(root: String, parentId: String, title: String, kind: com.xnotes.core.util.DocumentKind): String =
        uniqueDocumentName(root, parentId, com.xnotes.core.util.DocumentKind.stripSuffix(title), kind)

    /**
     * Write [doc] to a new sibling of [uri], leaving the file that changed underneath us untouched.
     * Both versions survive and both sync onward; nothing is merged and nothing is overwritten.
     */
    private fun forkNote(uri: String, doc: Document, title: String): Fork? {
        val root = browseRoot ?: return null
        val parentId = parentDocIdOf(uri) ?: return null
        if (isPdfFile(uri)) return forkPdf(root, parentId, doc, title)
        val name = forkName(root, parentId, title, com.xnotes.core.util.DocumentKind.NOTE)
        val forked = createNoteFile(root, parentId, name) { codec.write(doc, it) } ?: return null
        rememberStamp(forked)
        return Fork(forked, name)
    }

    /** [forkNote] for an xnotes PDF. Its fork is one too, so it is written as an export with the note inside. */
    private fun forkPdf(root: String, parentId: String, doc: Document, title: String): Fork? {
        val name = forkName(root, parentId, title, com.xnotes.core.util.DocumentKind.PDF)
        val pdf = java.io.File.createTempFile("fork", ".pdf", saveTmpDir)
        try {
            if (!writeXnotesPdf(doc, name, pdf)) return null
            val forked = createNoteFile(root, parentId, name, PDF_MIME) { out ->
                java.io.FileInputStream(pdf).use { it.copyTo(out, copyBuffer) }
            } ?: return null
            rememberStamp(forked)
            return Fork(forked, name)
        } finally {
            pdf.delete()
        }
    }

    /** The canvas sibling of [forkNote]. */
    private fun forkCanvas(uri: String, doc: com.xnotes.core.infinite.InfiniteDocument, title: String): Fork? {
        val root = browseRoot ?: return null
        val parentId = parentDocIdOf(uri) ?: return null
        val name = forkName(root, parentId, title, com.xnotes.core.util.DocumentKind.CANVAS)
        val forked = createNoteFile(root, parentId, name) { canvasCodec.write(doc, it) } ?: return null
        rememberStamp(forked)
        return Fork(forked, name)
    }

    /** Autosave [owner]'s [doc] to [uri], or to the fork [owner] already moved to, forking when that file moved under us. IO. */
    private fun saveNoteGuarded(uri: String, doc: Document, title: String, owner: Document): SaveResult? = synchronized(saveLock) {
        val target = forks.target(uri, owner)
        com.xnotes.platform.sync.SavingFiles.begin(target)
        try {
            return@synchronized saveNoteGuardedTo(target, doc, title, owner)
        } finally {
            com.xnotes.platform.sync.SavingFiles.end(target)
        }
    }

    /** [saveNoteGuarded]'s work, aimed at [target]. */
    private fun saveNoteGuardedTo(target: String, doc: Document, title: String, owner: Document): SaveResult? {
        fun save(): SaveResult? {
            // A PDF whose end does not read is not one to write into either: the save goes beside it.
            if (changedUnderneath(target) || unreadablePdf(target)) {
                val base = forks.base(target, DocumentKind.stripSuffix(title))
                val fork = forkNote(target, doc, base) ?: return null
                forks.record(target, fork.uri, owner, DocumentKind.stripSuffix(fork.name), base)
                return SaveResult(fork.uri, fork)
            }
            if (!writeNoteSafely(target, doc)) return null
            return SaveResult(target, null)
        }
        // A PDF's export commits under the file's lock, so the check for a change and the write share it:
        // a commit landing between the two would look like someone else's change, and fork.
        return if (isPdfFile(target)) com.xnotes.platform.PdfExports.locked(target) { save() } else save()
    }

    /** The canvas sibling of [saveNoteGuarded]. IO. */
    private fun saveCanvasGuarded(
        uri: String,
        doc: com.xnotes.core.infinite.InfiniteDocument,
        title: String,
        owner: com.xnotes.core.infinite.InfiniteDocument,
    ): SaveResult? = synchronized(saveLock) {
        val target = forks.target(uri, owner)
        com.xnotes.platform.sync.SavingFiles.begin(target)
        try {
            return@synchronized saveCanvasGuardedTo(target, doc, title, owner)
        } finally {
            com.xnotes.platform.sync.SavingFiles.end(target)
        }
    }

    /** [saveCanvasGuarded]'s work, aimed at [target]. */
    private fun saveCanvasGuardedTo(
        target: String,
        doc: com.xnotes.core.infinite.InfiniteDocument,
        title: String,
        owner: com.xnotes.core.infinite.InfiniteDocument,
    ): SaveResult? {
        if (changedUnderneath(target)) {
            val base = forks.base(target, DocumentKind.stripSuffix(title))
            val fork = forkCanvas(target, doc, base) ?: return null
            forks.record(target, fork.uri, owner, DocumentKind.stripSuffix(fork.name), base)
            return SaveResult(fork.uri, fork)
        }
        if (!writeCanvasSafely(target, doc)) return null
        return SaveResult(target, null)
    }

    /** Point the open note at the copy it just forked into, and say so. Main thread. */
    private fun adoptNoteFork(fork: Fork) {
        saveTabUiState() // the pre-fork tab keeps its chrome
        state.document.path = fork.uri
        openVaultId = vaultOf(fork.uri)
        state.document.displayName = fork.name
        autosaveUri = fork.uri
        saveTabUiState() // the fork starts with the chrome it was looking at
        refreshContent()
        message = appContext.getString(R.string.note_forked, com.xnotes.core.util.DocumentKind.stripSuffix(fork.name))
    }

    /** The canvas sibling of [adoptNoteFork]. Main thread. */
    private fun adoptCanvasFork(fork: Fork) {
        val canvas = infiniteOrNull ?: return
        saveTabUiState() // the pre-fork tab keeps its chrome
        canvas.document.path = fork.uri
        openVaultId = vaultOf(fork.uri)
        canvas.imageDir = openVaultId?.let { vaultWorkFor(it) } ?: imageDir
        canvas.document.displayName = fork.name
        canvasAutosaveUri = fork.uri
        saveTabUiState() // the fork starts with the chrome it was looking at
        refreshContent()
        message = appContext.getString(R.string.canvas_forked, com.xnotes.core.util.DocumentKind.stripSuffix(fork.name))
    }

    private fun maybeBindAutosave(uri: String?) {
        autosaveUri = if (uri != null && browseRoot?.let { isUnderTree(uri, it) } == true) uri else null
        autosaveUri?.let { rememberStamp(it) }
    }

    /**
     * Write [doc] into its SAF file at [uri] without ever truncating a good note on a failed encode.
     * The bytes are serialized to a private temp first, so a missing embedded PDF, an OOM, or any
     * codec error aborts *before* the destination is opened; only a complete temp is copied over.
     * The old path opened the destination in "wt" (truncate) and encoded straight into it, so a
     * throw mid-encode left the note as 0 bytes. Returns true only when [uri] now holds the note.
     */
    private fun writeNoteSafely(uri: String, doc: Document): Boolean = synchronized(saveLock) {
        com.xnotes.platform.sync.SavingFiles.begin(uri)
        try {
            return@synchronized writeNoteSafelyNow(uri, doc)
        } finally {
            com.xnotes.platform.sync.SavingFiles.end(uri)
        }
    }

    /** [writeNoteSafely]'s work. */
    private fun writeNoteSafelyNow(uri: String, doc: Document): Boolean {
        // A bundle's bytes must never land in a PDF.
        if (isPdfFile(uri)) return com.xnotes.platform.PdfExports.locked(uri) { writePdf(uri, doc) }
        // A valid note always has at least one page; writing zero pages over an existing
        // file could only ever delete the user's content, so refuse outright.
        if (doc.pages.isEmpty()) return false
        when (writeSealed(uri) { codec.write(doc, it) }) {
            SealedWrite.DONE -> {
                rememberStamp(uri)
                state.lastSaveBytes = fileSizeOf(uri)
                indexLinks(uri, doc)
                indexLlmNote(uri, doc, doc.displayName ?: doc.title)
                return true
            }
            SealedWrite.FAILED -> return false
            SealedWrite.NOT_VAULT -> Unit
        }
        // Replace only the manifest when everything ahead of it is already right. A splice that
        // fails part way leaves a file that is not a valid zip, and falling through to the full
        // rewrite below is what puts it right, so this must stay ordered this way.
        if (writeNoteInPlace(uri, doc)) {
            indexLinks(uri, doc)
            indexLlmNote(uri, doc, doc.displayName ?: doc.title)
            return true
        }
        runCatching {
            val tmp = java.io.File.createTempFile("save", ".pnote", saveTmpDir)
            try {
                val encodeStart = System.nanoTime()
                val timing = com.xnotes.format.DocumentCodec.WriteTiming()
                java.io.FileOutputStream(tmp).use { codec.write(doc, it, timing = timing) }
                // The temp must read back as the note just written before the destination
                // is touched: a truncated or dropped manifest here used to overwrite the
                // good file with a blank one on the next open.
                if (!tmpNoteValidates(tmp, doc.pages.size)) return@runCatching false
                val backup = backupCurrent(uri)
                val copyStart = System.nanoTime()
                if (!copyFileToUri(tmp, uri)) {
                    restoreBackup(uri, backup)
                    backup?.delete()
                    return@runCatching false
                }
                if (!verifyNoteUri(uri, doc.pages.size)) {
                    // A flaky provider can truncate mid-copy; retry once from the temp
                    // that is still on disk before giving up and putting the old bytes back.
                    if (!copyFileToUri(tmp, uri) || !verifyNoteUri(uri, doc.pages.size)) {
                        restoreBackup(uri, backup)
                        backup?.delete()
                        return@runCatching false
                    }
                }
                backup?.delete()
                state.lastSaveEncodeMs = msBetween(encodeStart, copyStart) // all four for the debug overlay
                state.lastSaveCopyMs = msSince(copyStart)
                state.lastSaveManifestMs = timing.manifestMs
                state.lastSaveAssetsMs = timing.assetsMs
                state.lastSaveDeflateMs = timing.deflateMs
                state.lastSaveManifestBytes = timing.manifestBytes
                state.lastSaveBytes = tmp.length() // live file size for the debug overlay
                // The stamp is read back from the provider; the directory is the temp's, whose bytes the file now is.
                rememberStamp(uri, entriesIn(tmp))
                indexLinks(uri, doc)
                indexLlmNote(uri, doc, doc.displayName ?: doc.title)
                true
            } finally {
                tmp.delete()
            }
        }.getOrDefault(false).let { return it }
    }

    /** Temp files are never trusted on size alone: the bundle must parse as this note. */
    private fun tmpNoteValidates(tmp: java.io.File, expectedPages: Int): Boolean = runCatching {
        java.io.FileInputStream(tmp).use { codec.peek(it.channel)?.pages == expectedPages }
    }.getOrDefault(false)

    private fun tmpCanvasValidates(tmp: java.io.File): Boolean = runCatching {
        java.io.FileInputStream(tmp).use { canvasCodec.peek(it.channel) != null }
    }.getOrDefault(false)

    /** The note at [uri] parses and holds [expectedPages] pages; false when it cannot be read. */
    private fun verifyNoteUri(uri: String, expectedPages: Int): Boolean = runCatching {
        // Streams over a provider-owned descriptor are never closed here (see
        // [writeNoteInPlace]): only the descriptor itself is closed, once.
        appContext.contentResolver.openFileDescriptor(android.net.Uri.parse(uri), "r")?.use { pfd ->
            codec.peek(java.io.FileInputStream(pfd.fileDescriptor).channel)?.pages == expectedPages
        } ?: false
    }.getOrDefault(false)

    /** The canvas at [uri] parses; false when it cannot be read. */
    private fun verifyCanvasUri(uri: String): Boolean = runCatching {
        appContext.contentResolver.openFileDescriptor(android.net.Uri.parse(uri), "r")?.use { pfd ->
            canvasCodec.peek(java.io.FileInputStream(pfd.fileDescriptor).channel) != null
        } ?: false
    }.getOrDefault(false)

    /** Files at or under this size get a backup before a truncating copy, so a failed
     *  copy can put the old bytes back instead of leaving a truncated note behind. */
    private val BACKUP_MAX_BYTES = 128L * 1024L * 1024L

    /** A copy of [uri]'s current bytes in [saveTmpDir], or null when there is nothing worth keeping. */
    private fun backupCurrent(uri: String): java.io.File? = runCatching {
        val size = fileSizeOf(uri)
        if (size <= 0L || size > BACKUP_MAX_BYTES) return null
        val bak = java.io.File.createTempFile("prev", ".bak", saveTmpDir)
        appContext.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { input ->
            java.io.FileOutputStream(bak).use { out -> input.copyTo(out, copyBuffer) }
        } ?: run { bak.delete(); return null }
        if (bak.length() == 0L) { bak.delete(); return null }
        bak
    }.getOrNull()

    /** Best-effort put-back of [backup] over [uri] after a failed copy; the backup stays on
     *  disk for the caller to delete. */
    private fun restoreBackup(uri: String, backup: java.io.File?): Boolean {
        if (backup == null || !backup.exists() || backup.length() == 0L) return false
        return copyFileToUri(backup, uri)
    }

    /**
     * Copy a fully-written temp over [uri]. Opening the destination truncates it, so the temp is
     * opened first; a missing temp leaves the note untouched. See [com.xnotes.core.util.copyOver].
     */
    private fun copyFileToUri(file: java.io.File, uri: String): Boolean =
        com.xnotes.core.util.copyOver(file, copyBuffer) {
            appContext.contentResolver.openOutputStream(android.net.Uri.parse(uri), "wt")
        }

    /**
     * Refresh the graph index for a note when it is opened, straight from the document already
     * in memory. This self-heals the rebuildable cache after a reinstall, backup restore or
     * migrated device (note_links.db is deliberately excluded from backups) without rereading
     * the file. Vault contents stay out of the index. Best-effort, never throws.
     */
    private fun indexOpenedNote(uri: String, doc: Document, name: String? = null) {
        if (openVaultId != null) return
        runCatching {
            val display = name ?: doc.displayName ?: doc.title
            val links = com.xnotes.core.links.NoteLinkScan.of(doc).filterNot { isVaultLinkTarget(it.targetUri) }
            noteLinkIndex.setLinks(uri, display, links)
            // A clean open matches the file on disk, so the next graph pass can trust its mtime
            // instead of rereading it. A cached document with unsaved edits stays dirty for the
            // next scan/save so the index is not overwritten by the older file.
            val stamp = if (!doc.dirty) runCatching { stampOf(uri) }.getOrNull() else null
            if (stamp != null && stamp.modified >= 0) noteLinkIndex.setScanMtime(uri, stamp.modified)
            else noteLinkIndex.markDirty(uri)
        }
    }

    /**
     * Refresh the graph index for a note just saved: its outgoing links, in page
     * order. Best-effort and never throws — a stuck index must not fail a save.
     */
    private fun indexLinks(uri: String, doc: Document, nameOverride: String? = null) {
        // Vault contents stay out of the on-disk link index: names and edges would leak to note_links.db.
        if (openVaultId != null) return
        runCatching {
            val name = nameOverride ?: doc.displayName ?: doc.title
            val links = com.xnotes.core.links.NoteLinkScan.of(doc).filterNot { isVaultLinkTarget(it.targetUri) }
            noteLinkIndex.setLinks(uri, name, links)
            // The bytes just changed: drop the scan mark so the next graph pass
            // re-reads this one file instead of trusting a stale timestamp.
            noteLinkIndex.markDirty(uri)
        }
    }

    /** Immediately reindex when a link is added/removed/moved so deletion clears its graph edge without waiting for autosave. */
    private fun reindexLinksIfNeeded(cmd: Command?) {
        if (cmd == null) return
        val uri = state.document.path ?: return
        if (openVaultId != null) return
        if (!commandTouchesLinks(cmd)) return
        indexLinks(uri, state.document)
    }

    private fun commandTouchesLinks(cmd: Command): Boolean {
        if (cmd.added().any { it is NoteLinkItem }) return true
        // EraseItems etc. expose removed items via touched; try both locate strategies.
        val touchedViaCurrent = runCatching {
            cmd.touched { item -> state.document.pages.firstOrNull { p -> p.items.any { it === item } } }
        }.getOrNull()
        if (touchedViaCurrent?.any { it.second is NoteLinkItem } == true) return true
        val touchedRaw = runCatching { cmd.touched { null } }.getOrNull()
        if (touchedRaw?.any { it.second is NoteLinkItem } == true) return true
        // Page-level edits can shift sourcePage indices or remove pages that held links.
        if (cmd is AddPage || cmd is DeletePage || cmd is MovePages || cmd is ReplacePageItems || cmd is ReorderItems || cmd is MoveItems || cmd is TransferItems || cmd is TransformItems) return true
        if (cmd is CompositeCommand && cmd.commands.any { commandTouchesLinks(it) }) return true
        return false
    }

    /**
     * Best-effort memory-only vault check for a link target (safe on any thread): unknown
     * cache entries stay visible here, and the lock-time purge removes any rows that slipped in.
     */
    private fun isVaultLinkTarget(targetUri: String): Boolean {
        val root = browseRoot ?: return false
        val parent = runCatching { browseDocId(targetUri) }.getOrNull()
            ?.substringBeforeLast('/', "")?.takeIf { it.isNotEmpty() } ?: return false
        return cachedVaultId(root, parent).let { (res, id) -> res == VaultResolution.RESOLVED && id != null }
    }

    /** The graph as the stored index sees it: files and edges, no folder walk, no reads. IO. */
    suspend fun cachedLinkGraph(): LinkGraph = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val files = noteLinkIndex.allFiles().filterNot { runCatching { isVaultUri(it.uri) }.getOrDefault(false) }
        val known = files.map { it.uri }.toSet()
        // Drop edges touching vault files (pre-existing rows): neither endpoint may name them.
        val edges = noteLinkIndex.allEdges().mapNotNull { (source, list) ->
            if (source !in known) null
            else (source to list.filter { it.targetUri in known }).takeIf { it.second.isNotEmpty() }
        }.toMap()
        LinkGraph(files.map { LinkGraphFile(it.uri, it.name) }, edges)
    }

    /** Elapsed milliseconds since a [System.nanoTime] mark, for the debug overlay's save timings. */
    private fun msSince(startNs: Long): Long = msBetween(startNs, System.nanoTime())

    private fun msBetween(startNs: Long, endNs: Long): Long = (endNs - startNs) / 1_000_000L

    /**
     * Save by replacing only the tail of the note already at [uri]: its manifest, and the flow
     * entry with it. Everything ahead of them is left exactly where it lies, which for a note built
     * from a PDF is nearly the whole file. See [com.xnotes.format.ZipTail].
     *
     * Returns false, having written nothing, when this is not a bundle it can patch: a different
     * set of assets, a provider that will not hand out a writable handle, a zip with anything
     * unexpected in it, or too little ahead of the manifest for the splice to be worth its risk.
     */
    private fun writeNoteInPlace(uri: String, doc: Document): Boolean = runCatching {
        val assets = codec.imageAssets(doc)
        val audio = codec.audioAssets(doc)
        val expected = codec.storedEntries(doc, assets, audio).map { (name, file) -> name to file.length() }
        if (expected.isEmpty()) return@runCatching false

        val target = android.net.Uri.parse(uri)
        val existing = entriesOf(uri) ?: return@runCatching false

        val (keep, tailStart) = splicePoint(existing, expected) ?: return@runCatching false

        val encodeStart = System.nanoTime()
        val timing = com.xnotes.format.DocumentCodec.WriteTiming()
        val tmp = tailZip(doc, assets, audio, timing)
        try {
            val spliceStart = System.nanoTime()
            var entries: com.xnotes.format.ZipTail.Directory? = null
            val length = java.io.FileInputStream(tmp).use { tail ->
                val tailDir = com.xnotes.format.ZipTail.read(tail.channel)
                    ?: return@runCatching false
                // As in [entriesOf], the streams built on the provider's descriptor are never closed.
                appContext.contentResolver.openFileDescriptor(target, "rw")?.use { pfd ->
                    val written = com.xnotes.format.ZipTail.splice(
                        java.io.FileOutputStream(pfd.fileDescriptor).channel,
                        tailStart,
                        keep,
                        tail.channel,
                        tailDir,
                    )
                    // The directory the file now ends in, read while its descriptor is still open.
                    if (written >= 0L) entries = runCatching {
                        com.xnotes.format.ZipTail.read(java.io.FileInputStream(pfd.fileDescriptor).channel)
                    }.getOrNull()
                    written
                } ?: -1L
            }
            if (length < 0L) return@runCatching false
            // A splice that reports success but leaves an unreadable bundle must not
            // count as a save: fall through to the full rewrite below, which repairs it.
            if (!verifyNoteUri(uri, doc.pages.size)) return@runCatching false
            state.lastSaveEncodeMs = msBetween(encodeStart, spliceStart) // all six for the overlay
            state.lastSaveCopyMs = msSince(spliceStart)
            state.lastSaveManifestMs = msBetween(encodeStart, spliceStart)
            state.lastSaveAssetsMs = 0L // the whole point: nothing ahead of the manifest is touched
            state.lastSaveDeflateMs = timing.deflateMs
            state.lastSaveManifestBytes = timing.manifestBytes
            state.lastSaveBytes = length
            rememberStamp(uri, entries) // the stamp is read back from the provider, not taken from what we wrote
            true
        } finally {
            tmp.delete()
        }
    }.getOrDefault(false)

    /**
     * Where a save can splice into a bundle whose directory is [existing]: the entries it keeps,
     * and where its tail starts. Null when [expected], the assets the note holds now, are not what
     * leads the bundle, or when too little leads it for a splice to be worth its risk.
     */
    private fun splicePoint(
        existing: com.xnotes.format.ZipTail.Directory,
        expected: List<Pair<String, Long>>,
    ): Pair<List<com.xnotes.format.ZipTail.Entry>, Long>? {
        // Every asset has to still be the same file in the same place, or the manifest is not the
        // only thing that changed and the whole bundle has to be rebuilt.
        val ordered = existing.entries.sortedBy { it.localOffset }
        if (ordered.size <= expected.size) return null
        for (i in expected.indices) {
            val e = ordered[i]
            if (e.name != expected[i].first || e.size != expected[i].second) return null
            if (e.method != java.util.zip.ZipEntry.STORED) return null
        }
        val tailStart = ordered[expected.size].localOffset
        if (tailStart < MIN_SPLICE_BYTES) return null
        return ordered.subList(0, expected.size) to tailStart
    }

    /**
     * [doc]'s tail entries as an ordinary little zip of its own, in a temp file the caller deletes,
     * so java.util.zip keeps doing the deflating, the checksums and the entry headers.
     */
    private fun tailZip(
        doc: Document,
        assets: List<Pair<String, java.io.File>>,
        audio: List<Pair<String, java.io.File>>,
        timing: com.xnotes.format.DocumentCodec.WriteTiming,
    ): java.io.File {
        val tmp = java.io.File.createTempFile("tail", ".zip", saveTmpDir)
        try {
            java.io.FileOutputStream(tmp).use { out ->
                java.util.zip.ZipOutputStream(out).use { zos ->
                    zos.setLevel(java.util.zip.Deflater.BEST_SPEED)
                    codec.writeTail(zos, doc, assets, timing, audio)
                }
            }
            return tmp
        } catch (e: Throwable) {
            tmp.delete()
            throw e
        }
    }

    // --- saving into a PDF ---

    private enum class PdfSave { SAVED, FAILED, NOT_OURS }

    /**
     * Save [doc] into the PDF at [uri]. A file that is ours takes a tail: the first save since the
     * file was last whole appends one holding the whole note, and each save after that splices it
     * in place, which costs about what saving a bundle costs. A PDF that is not ours as it stands
     * has nothing to append to, so it is written whole, as an export with the note inside.
     */
    private fun writePdf(uri: String, doc: Document): Boolean = runCatching {
        val start = System.nanoTime()
        val timing = com.xnotes.format.DocumentCodec.WriteTiming()
        val vault = browseRoot?.let { root -> runCatching { protectingVault(root, uri) != null }.getOrDefault(false) } == true
        if (vault) {
            // An encrypted PDF note is an XNE1 envelope; never seek, append or rewrite it as a raw PDF.
            val pdfName = doc.displayName ?: queryDisplayName(android.net.Uri.parse(uri)) ?: return@runCatching false
            val pdf = java.io.File.createTempFile("save", ".pdf", saveTmpDir)
            try {
                if (!writeXnotesPdf(doc, pdfName, pdf)) return@runCatching false
                val ok = when (writeSealed(uri) { out -> java.io.FileInputStream(pdf).use { it.copyTo(out) } }) {
                    SealedWrite.DONE -> true
                    else -> false
                }
                if (ok) {
                    pdfTails.remove(uri)
                    rememberStamp(uri)
                    com.xnotes.platform.PdfExports.fresh(uri)
                    state.lastSaveBytes = fileSizeOf(uri)
                }
                return@runCatching ok
            } finally {
                pdf.delete()
            }
        }
        // A provider that will not open the file to be written in place still takes it whole,
        // and so does a file a failed tail left unfinished. One whose end never read is left alone.
        val tailed = runCatching { withPdfFile(uri) { ch -> writePdfTail(uri, ch, doc, timing) } }.getOrNull()
            ?: if (inspectPdf(uri) is com.xnotes.format.XnotesPdf.Inspection.Unreadable) PdfSave.FAILED else PdfSave.NOT_OURS
        val saved = when (tailed) {
            PdfSave.SAVED -> true
            PdfSave.FAILED -> false
            PdfSave.NOT_OURS -> writePdfWhole(uri, doc)
        }
        if (saved) {
            if (!settings.pdfNotificationsAsked && !askPdfNotifications) autosaveScope.launch { askPdfNotifications = true }
            state.lastSaveEncodeMs = msSince(start)
            state.lastSaveCopyMs = 0L
            state.lastSaveManifestMs = timing.manifestMs
            state.lastSaveAssetsMs = timing.assetsMs
            state.lastSaveDeflateMs = timing.deflateMs
            state.lastSaveManifestBytes = timing.manifestBytes
            state.lastSaveBytes = knownStamps[uri]?.size ?: -1L
        }
        saved
    }.getOrDefault(false)

    /** The tail half of [writePdf], on the open file [ch]. */
    private fun writePdfTail(uri: String, ch: java.nio.channels.FileChannel, doc: Document, timing: com.xnotes.format.DocumentCodec.WriteTiming): PdfSave {
        val found = com.xnotes.format.XnotesPdf.inspect(ch)
        // The tail this editor wrote may be rewritten only while it is still what the file ends in.
        val session = pdfTails.remove(uri)?.takeIf {
            found is com.xnotes.format.XnotesPdf.Inspection.Ours && found.tailStart == it.start && it.end == ch.size()
        }
        val tail = if (session != null) {
            spliceIntoTail(ch, session, doc, timing) ?: wholeNote(doc, timing) { com.xnotes.format.XnotesPdf.rewriteTail(ch, session, it) }
        } else {
            when (found) {
                is com.xnotes.format.XnotesPdf.Inspection.Ours -> wholeNote(doc, timing) { com.xnotes.format.XnotesPdf.appendTail(ch, it) }
                is com.xnotes.format.XnotesPdf.Inspection.Torn -> {
                    // A save that never finished: cut back to what is whole, then save as onto any file of ours.
                    ch.truncate(found.ownLength)
                    wholeNote(doc, timing) { com.xnotes.format.XnotesPdf.appendTail(ch, it) }
                }
                is com.xnotes.format.XnotesPdf.Inspection.Appended, com.xnotes.format.XnotesPdf.Inspection.Plain -> return PdfSave.NOT_OURS
                com.xnotes.format.XnotesPdf.Inspection.Unreadable -> return PdfSave.FAILED
            }
        } ?: return PdfSave.FAILED
        pdfTails[uri] = tail
        rememberStamp(uri)
        // The pages are behind the note from here until an export draws them again.
        com.xnotes.platform.PdfExports.stale(uri, doc.displayName ?: queryDisplayName(android.net.Uri.parse(uri)).orEmpty())
        return PdfSave.SAVED
    }

    /** The whole of [doc] as a bundle in a temp file, handed to [put] as a channel. */
    private fun wholeNote(
        doc: Document,
        timing: com.xnotes.format.DocumentCodec.WriteTiming,
        put: (java.nio.channels.FileChannel) -> com.xnotes.format.XnotesPdf.Tail?,
    ): com.xnotes.format.XnotesPdf.Tail? {
        // Encoded before the file is touched, as in [writeNoteSafely]: a failed encode leaves it be.
        val tmp = java.io.File.createTempFile("save", ".xnote", saveTmpDir)
        try {
            java.io.FileOutputStream(tmp).use { codec.write(doc, it, timing = timing) }
            return java.io.FileInputStream(tmp).use { put(it.channel) }
        } finally {
            tmp.delete()
        }
    }

    /**
     * [writeNoteInPlace] for the note in [tail]: only its manifest and flow are replaced, through a
     * window of the PDF, and the tail closed again. Null, with the file as it was or cut open for
     * [XnotesPdf.rewriteTail] to put right, when the note's assets are not the ones the tail holds.
     */
    private fun spliceIntoTail(
        ch: java.nio.channels.FileChannel,
        tail: com.xnotes.format.XnotesPdf.Tail,
        doc: Document,
        timing: com.xnotes.format.DocumentCodec.WriteTiming,
    ): com.xnotes.format.XnotesPdf.Tail? {
        val assets = codec.imageAssets(doc)
        val audio = codec.audioAssets(doc)
        val expected = codec.storedEntries(doc, assets, audio).map { (name, file) -> name to file.length() }
        if (expected.isEmpty()) return null
        val existing = com.xnotes.format.ZipTail.read(tail.window(ch)) ?: return null
        val (keep, tailStart) = splicePoint(existing, expected) ?: return null
        val tmp = tailZip(doc, assets, audio, timing)
        try {
            return java.io.FileInputStream(tmp).use { zip ->
                val tailDir = com.xnotes.format.ZipTail.read(zip.channel) ?: return null
                // From here until the tail is closed the file has no end, which is how a save cut short is told.
                val note = com.xnotes.format.XnotesPdf.openTail(ch, tail)
                val length = com.xnotes.format.ZipTail.splice(note, tailStart, keep, zip.channel, tailDir)
                if (length < 0L) null else com.xnotes.format.XnotesPdf.closeTail(ch, tail, length)
            }
        } finally {
            tmp.delete()
        }
    }

    /** Write the PDF at [uri], named [name] when the caller knows it, whole: [doc] exported with its note inside, copied over the file. */
    private fun writePdfWhole(uri: String, doc: Document, name: String? = null): Boolean {
        val pdfName = name ?: doc.displayName ?: queryDisplayName(android.net.Uri.parse(uri)) ?: return false
        val pdf = java.io.File.createTempFile("save", ".pdf", saveTmpDir)
        try {
            if (!writeXnotesPdf(doc, pdfName, pdf)) return false
            // Kept in app storage until the copy over the file is seen whole; see [PdfExports.replace].
            if (!com.xnotes.platform.PdfExports.replace(uri, pdfName, pdf)) return false
            pdfTails.remove(uri) // whole again: the next save starts a tail of its own
            rememberStamp(uri)
            com.xnotes.platform.PdfExports.fresh(uri)
            return true
        } finally {
            pdf.delete()
        }
    }

    /** [doc] as an xnotes PDF named [pdfName] in [to]. False when it could not be written, with nothing left in [to]. */
    private fun writeXnotesPdf(doc: Document, pdfName: String, to: java.io.File): Boolean {
        val note = java.io.File.createTempFile("note", ".xnote", saveTmpDir)
        try {
            java.io.FileOutputStream(note).use { codec.write(doc, it) }
            return exportNoteFile(note, pdfName, to)
        } finally {
            note.delete()
        }
    }

    /**
     * The bundle [note] as an xnotes PDF named [pdfName] in [to]: its pages drawn the way Export PDF
     * draws them, and [note] itself attached. The pages come from a private read of the bundle, so
     * a note being edited is never drawn from while it changes. False when [isCancelled] stopped it.
     */
    private fun exportNoteFile(
        note: java.io.File,
        pdfName: String,
        to: java.io.File,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
        temp: java.io.File? = null,
    ): Boolean {
        // What the bundle unpacks to goes in [temp] when the caller brings one: an export that outlives
        // this editor's activity must not sit in the dirs the next editor empties.
        val doc = java.io.FileInputStream(note).use { codec.read(it, temp ?: pdfDir, temp ?: imageDir) }
        val src = doc.pdfFile?.let { com.xnotes.platform.PdfSource.create(it) }
        try {
            val stem = com.xnotes.core.util.DocumentKind.stripSuffix(pdfName)
            return com.xnotes.platform.PdfExporter.exportWithNote(
                appContext, doc, src, to,
                com.xnotes.platform.PdfNote(note, com.xnotes.core.util.DocumentKind.withSuffix(stem, com.xnotes.core.util.DocumentKind.NOTE)),
                { exportPaper(doc, it) },
                { page, r -> paintExportRuling(doc, page, r) },
                onProgress, isCancelled,
                flow = flowExportHooks(doc),
                title = stem,
                headingBookmarks = settings.prefs.pdfHeadingBookmarks,
            )
        } finally {
            src?.close()
            doc.pdfFile?.delete()
            deleteImageTemps(doc)
        }
    }

    /** Whether [uri] is a PDF this editor has no tail in whose end does not read: one a save must not be written into. */
    private fun unreadablePdf(uri: String): Boolean =
        openVaultId == null && pdfTails[uri] == null && isPdfFile(uri) && inspectPdf(uri) is com.xnotes.format.XnotesPdf.Inspection.Unreadable

    /** Whether the open note's file is a `.pdf`. */
    val openIsPdf: Boolean get() = com.xnotes.core.util.DocumentKind.ofName(state.document.displayName.orEmpty()) == com.xnotes.core.util.DocumentKind.PDF

    /**
     * Save as, for a note whose file is a PDF: the copy at [uri], named [name], is an xnotes PDF
     * too, written whole, and the open note follows it there. [onDone] gets whether it landed.
     */
    fun savePdfAs(uri: String, name: String?, onDone: (Boolean) -> Unit = {}) {
        noteDebounceJob?.cancel()
        val doc = state.document
        val snapshot = doc.snapshot() // main thread: its own page lists over the live items
        val wasDirty = doc.dirty
        doc.dirty = false
        dirty = false
        savingNote = true
        val pending = noteWriteJob
        noteWriteJob = autosaveScope.launch {
            pending?.join()
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                synchronized(saveLock) {
                    com.xnotes.platform.PdfExports.locked(uri) { runCatching { writePdfWhole(uri, snapshot, name) }.getOrDefault(false) }
                }
            }
            savingNote = false
            if (ok) {
                if (state.document === doc) {
                    doc.path = uri
                    if (name != null) doc.displayName = name
                    maybeBindAutosave(uri)
                    refreshContent()
                }
            } else {
                if (wasDirty && state.document === doc) { doc.dirty = true; dirty = true }
                message = appContext.getString(R.string.err_save_note)
            }
            onDone(ok)
        }
    }

    /** The open note's file, when it is a PDF, is off the screen: its export may run. */
    private fun releaseOpenPdf(afterMs: Long = 0L) {
        val uri = state.document.path ?: return
        if (openIsPdf) com.xnotes.platform.PdfExports.release(uri, afterMs)
    }

    /**
     * The app has left the screen. A PDF open here may have its pages drawn again, after a moment:
     * a system picker over the app looks the same as leaving it, and is gone again in seconds.
     * Called from the activity's `onStop`, the last point at which Android lets the export's
     * service start.
     */
    fun leftApp() {
        tabsOrNull?.foreground = false
        secondary?.leftApp()
        if (pane == Pane.PRIMARY) com.xnotes.platform.sync.SyncEngine.appLeft()
        setAutoScroll(false)
        val uri = state.document.path ?: return
        if (!noteOpen || canvasOpen || !openIsPdf) return
        releaseOpenPdf(com.xnotes.platform.PdfExports.LEAVE_HOLD_MS)
        // The save the pause began may still be on its way to leaving the pages behind.
        val saving = state.document.dirty || noteWriteJob?.isActive == true
        if (saving || com.xnotes.platform.PdfExports.isWaiting(uri)) com.xnotes.platform.PdfExports.kick(expecting = true)
    }

    /** The app is back on screen, and with it the PDF open here: an export of it that is running is dropped. */
    fun returnedToApp() {
        tabsOrNull?.foreground = true
        secondary?.returnedToApp()
        if (pane == Pane.PRIMARY) com.xnotes.platform.sync.SyncEngine.appReturned()
        val uri = state.document.path ?: return
        if (noteOpen && !canvasOpen && openIsPdf) com.xnotes.platform.PdfExports.hold(uri)
    }

    /** Set once, by the first save into a PDF: the activity then asks whether saving PDFs may show a notification. */
    var askPdfNotifications by mutableStateOf(false)
        private set

    /** The question [askPdfNotifications] stands for has been put, or needed no putting. */
    fun pdfNotificationsAsked() {
        askPdfNotifications = false
        if (!settings.pdfNotificationsAsked) settings = settings.copy(pdfNotificationsAsked = true)
    }

    /**
     * Bring the pages of the PDF at [uri] level with its note, when they are behind, before the
     * file is handed to another app. True when they are level; false when the export was
     * cancelled or failed. IO.
     */
    fun freshenPdf(uri: String, onProgress: (Float) -> Unit = {}, isCancelled: () -> Boolean = { false }): Boolean {
        if (!pagesBehind(uri)) return true
        val name = queryDisplayName(android.net.Uri.parse(uri)) ?: return false
        return com.xnotes.platform.PdfExports.exportNow(uri, name, onProgress, isCancelled)
    }

    /** Whether the stored file at [uri] is a PDF whose pages are behind its note. IO. */
    fun pdfNeedsExport(uri: String): Boolean = isPdfFile(uri) && pagesBehind(uri)

    /** Whether the pages of the PDF at [uri] are behind the note inside it. IO. */
    private fun pagesBehind(uri: String): Boolean = when (val found = inspectPdf(uri)) {
        is com.xnotes.format.XnotesPdf.Inspection.Ours -> found.stale
        is com.xnotes.format.XnotesPdf.Inspection.Torn -> true
        else -> false
    }

    /** The on-disk size of the SAF document at [uri] in bytes, or -1 when the provider won't say. */
    private fun fileSizeOf(uri: String): Long = runCatching {
        appContext.contentResolver.query(
            android.net.Uri.parse(uri),
            arrayOf(android.provider.OpenableColumns.SIZE),
            null, null, null,
        )?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L } ?: -1L
    }.getOrDefault(-1L)

    private fun scheduleAutosave() {
        val uri = autosaveUri ?: return
        noteDebounceJob?.cancel()
        state.autosaveStatus = "pending" // debounce running; drives the debug overlay
        noteDebounceJob = autosaveScope.launch {
            kotlinx.coroutines.delay(1200L) // debounce: write after a short idle
            noteWriteJob?.join() // wait out a write already going out rather than racing it
            val startNs = System.nanoTime() // the debug overlay's save timings start once the debounce fires
            // Pointers, on the main thread: the writer gets its own page lists over the live items
            // (see [snapshot]), so it never iterates a list the pen is adding to.
            val snapshot = state.document.snapshot()
            state.lastSaveSnapshotMs = msSince(startNs)
            startNoteWrite(uri, snapshot, state.document.displayName ?: state.document.title, startNs)
        }
    }

    /**
     * Write [snapshot] to [uri] off the main thread and do the bookkeeping after it, tracked as
     * [noteWriteJob]. Launched into [autosaveScope] rather than as a child of the caller, so that
     * cancelling a debounce (or a flush) can never cancel a write that is already going out.
     * [startNs] is when the caller began the save, for the debug overlay's total.
     */
    private fun startNoteWrite(
        uri: String,
        snapshot: Document,
        title: String,
        startNs: Long,
        onDone: (() -> Unit)? = null,
    ) {
        val doc = state.document
        // Clean from here, not once the bytes land: [snapshot] already holds these edits, so an edit
        // arriving mid-write has to mark the document again and be carried by the next autosave.
        // Clearing the flag afterwards instead would swallow that edit until something else set it.
        val wasDirty = doc.dirty
        doc.dirty = false
        dirty = false
        state.autosaveStatus = "in progress"
        noteWriteJob = autosaveScope.launch {
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                saveNoteGuarded(uri, snapshot, title, doc)
            }
            if (res != null) {
                // The note may have been closed or switched while the bytes were going out. The write
                // still counts, but only the document it belongs to may have its flags touched.
                if (state.document === doc) res.fork?.let { adoptNoteFork(it) }
                invalidateThumb(res.uri) // file changed on disk; drop the stale tile so the grid re-renders it
                com.xnotes.platform.PdfExports.kick() // nothing to do while the note is on screen, which holds its file
                indexLinks(res.uri, snapshot)
                res.fork?.let { fork ->
                    indexLinks(fork.uri, snapshot, nameOverride = fork.name)
                    indexLlmNote(fork.uri, snapshot, fork.name)
                }
            } else if (wasDirty) {
                doc.dirty = true // nothing was written; the edits are still unsaved, on screen or set aside
                if (state.document === doc) dirty = true
            }
            state.autosaveStatus = if (res != null) "done" else "failed"
            state.lastSaveTotalMs = msSince(startNs)
            android.util.Log.i(
                "xnotes.save",
                "save ${state.lastSaveTotalMs}ms = snapshot ${state.lastSaveSnapshotMs}" +
                    " + encode ${state.lastSaveEncodeMs} (json ${state.lastSaveManifestMs}" +
                    " of which deflate ${state.lastSaveDeflateMs} over" +
                    " ${state.lastSaveManifestBytes} raw bytes, assets ${state.lastSaveAssetsMs})" +
                    " + saf ${state.lastSaveCopyMs}" +
                    ", ${state.lastSaveBytes} bytes, ${res != null}",
            )
            onDone?.invoke()
        }
    }

    /**
     * Start writing the current note to its autosave file; a no-op when not autosaving or clean.
     * Returns as soon as the snapshot is taken, so a document swap never blocks the main thread on
     * SAF; the bytes go out through [startNoteWrite]. That is safe for the swap callers because the
     * snapshot already holds every edit. Callers that must see the write *finish* use [flushThen].
     *
     * No join on a write already going out: [saveLock] serializes the two, so this one cannot land
     * before the earlier one has finished with the file.
     */
    fun flushAutosave() {
        noteDebounceJob?.cancel() // only the debounce; a write already going out is left to finish
        val uri = autosaveUri ?: return
        if (!state.document.dirty) return
        val startNs = System.nanoTime()
        val snapshot = state.document.snapshot() // main thread: its own page lists over the live items
        state.lastSaveSnapshotMs = msSince(startNs)
        startNoteWrite(uri, snapshot, state.document.displayName ?: state.document.title, startNs)
    }

    /**
     * Flush the open note to its folder file off the main thread, then run [onDone] on the main thread.
     * Shows the "Saving your notes…" overlay while it runs when [showOverlay]. Runs [onDone] at once
     * (no save) when the note isn't a folder note or isn't dirty, so the common case stays instant.
     * Off-threading the write is what stops a large note from freezing the UI (ANR) on close/pause.
     */
    private fun flushThen(showOverlay: Boolean, onDone: () -> Unit) {
        noteDebounceJob?.cancel()
        val uri = autosaveUri
        if (uri == null || !state.document.dirty) { onDone(); return }
        if (showOverlay) savingNote = true
        autosaveScope.launch {
            noteWriteJob?.join() // a write already going out finishes first; it may be all there was
            if (!state.document.dirty) { savingNote = false; onDone(); return@launch }
            val startNs = System.nanoTime()
            val snapshot = state.document.snapshot() // main thread: its own page lists over the live items
            state.lastSaveSnapshotMs = msSince(startNs)
            startNoteWrite(uri, snapshot, state.document.displayName ?: state.document.title, startNs) {
                savingNote = false
                onDone()
            }
        }
    }

    // --- per-document view state (folder notes remember their own zoom + scroll) ---

    /**
     * The view-state key for a note in the granted folder — its document identity, shared with
     * [documentKey] — or null when it isn't a folder document, so only folder notes remember a view.
     * Vault notes never get a key: their views live in [tabViews] (RAM) only, never in view_states.json.
     */
    private fun viewKey(uri: String?): String? {
        if (openVaultId != null) return null
        val u = uri ?: return null
        val root = browseRoot ?: return null
        return if (isUnderTree(u, root)) documentKey(u) else null
    }

    /**
     * Remember the current note's view (zoom + scroll). Every tab-owned document keeps it in
     * [tabViews] for the life of the process; folder notes additionally mirror it to [viewStates]
     * so they reopen in place after a relaunch.
     */
    private fun saveViewState() {
        if (!state.didInitialFit || state.viewportW <= 0) return // nothing meaningful established yet
        val uri = currentUri ?: return
        tabViews[documentKey(uri)] = com.xnotes.platform.ViewStateStore.View(
            state.zoom, state.scrollX, state.scrollY, noteViewOverrides,
        )
        viewKey(uri)?.let { viewStates.put(it, state.zoom, state.scrollX, state.scrollY, noteViewOverrides) }
    }

    /** Update the global View-menu defaults (the menu's "Default for all notes" checkbox),
     *  persist them, and re-resolve the open note — a note only follows the change where it
     *  has no override of its own. */
    fun updateViewDefaults(new: com.xnotes.canvas.ViewSettings) {
        if (viewDefaults == new) return
        viewDefaults = new
        settings = settings.withViewDefaults(viewDefaultsDark, new)
        settingsRepo.save(settings)
        for (editor in listOfNotNull(this, sibling)) {
            editor.useViewDefaultsFor(editor.viewDefaultsDark)
            editor.useThumbnailTheme()
        }
    }

    /** The theme's View defaults before the user saved any. */
    val factoryViewDefaults: com.xnotes.canvas.ViewSettings
        get() = com.xnotes.canvas.ViewSettings.factory(viewDefaultsDark)

    /** Follow the [dark] theme's View defaults and the open note's filters for it (dark and OLED share one set). */
    private fun useViewDefaultsFor(dark: Boolean) {
        viewDefaultsDark = dark
        val d = settings.viewDefaultsFor(dark)
        val o = noteViewOverrides.forTheme(dark)
        if (d == viewDefaults && o == viewOverrides) return
        viewDefaults = d
        viewOverrides = o
        applyResolvedViewSettings()
    }

    /** Update the open note's View-menu overrides in the current theme and persist them; the layout reaches both themes. */
    fun updateViewOverrides(new: com.xnotes.canvas.ViewOverrides) {
        if (viewOverrides == new) return
        viewOverrides = new
        noteViewOverrides = noteViewOverrides.with(viewDefaultsDark, new)
        applyResolvedViewSettings()
        saveViewState()
    }

    /** Install a just-opened note's View-menu overrides (no persistence — nothing changed yet). */
    private fun installViewOverrides(o: com.xnotes.canvas.NoteViewOverrides) {
        noteViewOverrides = o
        viewOverrides = o.forTheme(viewDefaultsDark)
        applyResolvedViewSettings()
    }

    /** Re-resolve the effective settings and react to whatever actually changed. */
    private fun applyResolvedViewSettings() {
        val prev = viewSettings
        val resolved = viewOverrides.resolve(viewDefaults)
        if (prev == resolved) return
        viewSettings = resolved
        onViewSettingsChanged(prev, resolved)
    }

    /** Push a settings change into the canvas/caches; each View-menu feature reacts here. */
    private fun onViewSettingsChanged(prev: com.xnotes.canvas.ViewSettings, new: com.xnotes.canvas.ViewSettings) {
        state.freeMovement = new.freeMovement
        if (prev.mode != new.mode || prev.rotation != new.rotation || prev.verticalScroll != new.verticalScroll) {
            // Re-group / re-orient / re-flow the pages, keep the reader on the same page, and
            // re-fit a fit-width view to the new row width (a Double spread is about twice as
            // wide; a 90 degree turn swaps every page's footprint).
            val cur = if (state.didInitialFit) state.currentPageIndex() else 0
            state.viewingMode = new.mode
            state.rotationDeg = new.rotation
            state.verticalScroll = new.verticalScroll
            state.flipOffsetX = 0.0
            if (new.verticalScroll) state.fitHeightActive = false // a paginated-only magnet
            state.relayout()
            if (state.didInitialFit) {
                state.currentRow = state.rowIndexOf(cur) // paginated fits read the row
                when {
                    state.fitWidthActive -> state.zoom = state.fitWidthZoom()
                    state.fitHeightActive -> state.fitHeightZoom().takeIf { it > 0.0 }?.let { state.zoom = it }
                }
                state.invalidateCachesForZoom()
                state.goToPage(cur)
                refreshView()
            }
        } else if (prev.freeMovement != new.freeMovement && !new.verticalScroll && state.didInitialFit) {
            if (new.freeMovement) {
                state.fitWidthActive = false // free pinches never hold a fit
                state.fitHeightActive = false
            }
            state.goToPage(state.currentPageIndex()) // the page lands where the new rules put it
            refreshView()
        }
        if (prev.rotation != new.rotation) {
            // Every thumbnail mirrors the canvas orientation: drop them all to re-render.
            synchronized(pageThumbs) { pageThumbs.evictAll() }
            pdfThumbTick++
            currentUri?.let { invalidateThumb(it) }
        }
        val filterChanged = prev.contrast != new.contrast || prev.invert != new.invert ||
            prev.brightness != new.brightness || prev.sepia != new.sepia ||
            prev.multiply != new.multiply || prev.screen != new.screen ||
            prev.keepImages != new.keepImages
        if (filterChanged) {
            state.invalidateAllBackgrounds()
            if (evictPdfPageThumbnails()) pdfThumbTick++
            currentUri?.let { invalidateThumb(it) } // the recents tile re-renders with the new filter
        }
        view.scrollbarEnabled = new.scrollbar
        view.requestRender()
    }

    /** The open note's PDF colour filter (its resolved View-menu settings). */
    private fun pdfPageFilter(): com.xnotes.canvas.PdfPageFilter = pdfPageFilterFor(viewSettings)

    private fun pdfPageFilterFor(vs: com.xnotes.canvas.ViewSettings): com.xnotes.canvas.PdfPageFilter =
        com.xnotes.canvas.PdfPageFilter.of(
            vs.contrast, vs.invert, vs.brightness, vs.sepia, vs.multiply, vs.screen,
            keepImages = vs.keepImages,
        )

    /** A note's resolved View-menu settings by URI: the open note's live value, a tab's remembered
     *  overrides, a folder note's persisted overrides, else the defaults themselves. */
    private fun viewSettingsFor(uri: String?): com.xnotes.canvas.ViewSettings = when {
        uri != null && uri == currentUri -> viewSettings
        else -> (
            uri?.let { tabViews[documentKey(it)]?.overrides?.forTheme(viewDefaultsDark) }
                ?: viewKey(uri)?.let { viewStates.get(it)?.overrides?.forTheme(viewDefaultsDark) }
                ?: com.xnotes.canvas.ViewOverrides()
            ).resolve(viewDefaults)
    }

    /** Drop every cached side-panel thumbnail backed by a PDF page (the filter changed). */
    private fun evictPdfPageThumbnails(): Boolean = synchronized(pageThumbs) {
        var evicted = false
        state.document.pages.forEach { if (it.pdfPage != null && pageThumbs.remove(it) != null) evicted = true }
        evicted
    }

    /**
     * Choose a just-installed document's initial view — the one remembered for its tab, a folder
     * note's persisted view, else fit-width — and apply it now if the viewport is sized, else on
     * the next layout. Setting it explicitly is what stops the previous document's zoom/scroll
     * from carrying over. The note's View-menu settings ride along.
     */
    private fun installInitialView(path: String?) {
        setAutoScroll(false)
        val saved = path?.let { tabViews[documentKey(it)] }
            ?: viewKey(path)?.let { viewStates.get(it) }
        installViewOverrides(saved?.overrides ?: com.xnotes.canvas.NoteViewOverrides())
        state.pendingInitialView =
            if (saved != null) InitialView.Restore(saved.zoom, saved.scrollX, saved.scrollY) else InitialView.FitWidth
        state.didInitialFit = false
        if (state.viewportW > 0) state.establishInitialView()
    }

    /** The document id of the explorer root, for listing its top-level children. */
    fun browseRootDocId(treeUri: String): String =
        android.provider.DocumentsContract.getTreeDocumentId(android.net.Uri.parse(treeUri))

    /** This folder, or an ancestor up to the tree root, when it is an encrypted folder. */
    private fun vaultCovering(treeUri: String, folderDocId: String): String? {
        val rootId = browseRootDocId(treeUri)
        var id = folderDocId
        while (id.isNotEmpty()) {
            if (isVaultRoot(treeUri, id)) return id
            if (id == rootId) break
            val parent = id.substringBeforeLast('/', "")
            if (parent.isEmpty() || parent == id) break
            id = parent
        }
        return null
    }

    /** The encrypted folder that seals the file at [fileUri], or null. */
    private fun protectingVault(treeUri: String, fileUri: String): String? {
        val docId = runCatching {
            android.provider.DocumentsContract.getDocumentId(android.net.Uri.parse(fileUri))
        }.getOrNull() ?: return null
        val parent = docId.substringBeforeLast('/', "")
        if (parent.isEmpty()) return null
        return vaultCovering(treeUri, parent)
    }

    private fun isVaultRoot(treeUri: String, folderId: String): Boolean {
        vaultRootCache[folderId]?.let { return it }
        val yes = vaultHeader(treeUri, folderId) != null
        vaultRootCache[folderId] = yes
        return yes
    }

    private fun vaultHeader(treeUri: String, folderId: String): ByteArray? {
        val tree = android.net.Uri.parse(treeUri)
        val fileId = rawFindChildDocId(tree, folderId, com.xnotes.crypto.VaultCrypto.MARKER_NAME, dir = false) ?: return null
        val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, fileId)
        return runCatching { appContext.contentResolver.openInputStream(uri)?.use { readAtMost(it, 16L * 1024L) } }.getOrNull()?.also { header ->
            vaultFormatCache[folderId] = runCatching { com.xnotes.crypto.VaultCrypto.isObfuscatedHeader(header) }.getOrDefault(false)
        }
    }

    // --- obfuscated vault virtual filesystem ---

    private data class VaultDir(val vaultId: String, val dirId: String)

    /** Stable child-directory ids learned while listing/creating inside a format-2 vault (not secret: ids are in physical names). */
    private val vaultDirCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Format-2 vault roots seen by this process, kept while locked too so locked paths are never treated as legacy. */
    private val vaultFormatCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    /**
     * The format-2 vault directory a physical folder belongs to, or null when it is outside a
     * vault or inside a legacy (plaintext-name) vault. Walks the provider's path-like document
     * ids from the vault root; opaque providers use the cache filled while browsing.
     */
    private fun vaultDirFor(treeUri: String, folderDocId: String): VaultDir? {
        val vaultId = vaultCovering(treeUri, folderDocId) ?: return null
        if (vaultFormatCache[vaultId] != true) return null
        val key = com.xnotes.crypto.VaultSession.key(vaultId) ?: return null
        val rootDir = com.xnotes.crypto.VaultCrypto.rootDirId(key)
        if (folderDocId == vaultId) return VaultDir(vaultId, rootDir)
        val cacheKey = "$treeUri|$folderDocId"
        vaultDirCache[cacheKey]?.let { return VaultDir(vaultId, it) }
        val prefix = "$vaultId/"
        if (!folderDocId.startsWith(prefix)) return null
        var id = rootDir
        for (seg in folderDocId.removePrefix(prefix).split('/')) {
            val parsed = com.xnotes.core.vault.VaultNames.parseDir(seg) ?: return null
            id = parsed.dirIdHex
        }
        vaultDirCache[cacheKey] = id
        return VaultDir(vaultId, id)
    }

    /** Decrypts one physical child name under [vdir]; caches a child folder's stable id. */
    private fun vaultChildName(treeUri: String, vdir: VaultDir, childDocId: String, rawName: String, isDir: Boolean): String? {
        val key = com.xnotes.crypto.VaultSession.key(vdir.vaultId) ?: return null
        return if (isDir) {
            val dec = com.xnotes.crypto.VaultCrypto.decryptDirName(key, vdir.dirId, rawName) ?: return null
            vaultDirCache["$treeUri|$childDocId"] = dec.second
            dec.first
        } else {
            val base = com.xnotes.crypto.VaultCrypto.decryptFileName(key, vdir.dirId, rawName) ?: return null
            com.xnotes.core.vault.VaultNames.displayName(base, rawName)
        }
    }

    /** Physical encrypted name for a new/renamed logical child inside an obfuscated vault. */
    private fun vaultPhysicalName(treeUri: String, parentDocId: String, logicalName: String, isDir: Boolean, keepDirId: String? = null): Pair<String, String?>? {
        val vdir = vaultDirFor(treeUri, parentDocId) ?: return null
        val key = com.xnotes.crypto.VaultSession.key(vdir.vaultId) ?: return null
        return if (isDir) {
            val childId = keepDirId ?: com.xnotes.crypto.VaultCrypto.newDirId()
            com.xnotes.crypto.VaultCrypto.encryptDirName(key, vdir.dirId, logicalName, childId) to childId
        } else {
            com.xnotes.crypto.VaultCrypto.encryptFileName(key, vdir.dirId, logicalName) to null
        }
    }

    /** Creates a file/folder with its real logical name, encrypting the physical name inside format-2 vaults. */
    private fun createChildUri(treeUri: String, parentDocId: String, mime: String, logicalName: String, isDir: Boolean): android.net.Uri? = runCatching {
        val tree = android.net.Uri.parse(treeUri)
        val parent = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, parentDocId)
        val mapped = vaultPhysicalName(treeUri, parentDocId, logicalName, isDir)
        val covering = vaultCovering(treeUri, parentDocId)
        if (mapped == null && covering != null && vaultFormatCache[covering] == true) return@runCatching null
        if (mapped != null) {
            val (physical, dirId) = mapped
            val safeMime = if (isDir) android.provider.DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream"
            val made = android.provider.DocumentsContract.createDocument(appContext.contentResolver, parent, safeMime, physical) ?: return@runCatching null
            if (dirId != null) vaultDirCache["$treeUri|${android.provider.DocumentsContract.getDocumentId(made)}"] = dirId
            made
        } else {
            android.provider.DocumentsContract.createDocument(appContext.contentResolver, parent, mime, logicalName)
        }
    }.getOrNull()

    /** True when [uri] is a physical descendant of a format-2 vault (its own root folder is not). */
    private fun isObfuscatedVaultUri(treeUri: String, uri: String): Boolean {
        val id = runCatching { android.provider.DocumentsContract.getDocumentId(android.net.Uri.parse(uri)) }.getOrNull() ?: return false
        val parent = id.substringBeforeLast('/', "")
        if (parent.isEmpty() || parent == id) return false
        return vaultDirFor(treeUri, parent) != null
    }

    /** The stable directory id carried by a physical folder inside an obfuscated vault. */
    private fun vaultDirIdOf(treeUri: String, folderUri: String): String? {
        val id = runCatching { android.provider.DocumentsContract.getDocumentId(android.net.Uri.parse(folderUri)) }.getOrNull() ?: return null
        vaultDirCache["$treeUri|$id"]?.let { return it }
        val name = id.substringAfterLast('/')
        val parsed = com.xnotes.core.vault.VaultNames.parseDir(name) ?: return null
        vaultDirCache["$treeUri|$id"] = parsed.dirIdHex
        return parsed.dirIdHex
    }

    private fun vaultWorkFor(folderId: String): java.io.File =
        java.io.File(vaultWorkRoot, folderId.hashCode().toUInt().toString(16)).apply { mkdirs() }

    /** Asset dirs for a read. Vault notes use a private dir that lock overwrites. */
    private fun workDirs(uri: String): Pair<java.io.File, java.io.File> {
        val id = browseRoot?.let { protectingVault(it, uri) }
        if (id == null) return pdfDir to imageDir
        val dir = vaultWorkFor(id)
        return dir to dir
    }

    private fun discardWorkFile(file: java.io.File?) {
        if (file == null) return
        val root = vaultWorkRoot.absolutePath + java.io.File.separator
        if (file.absolutePath.startsWith(root)) com.xnotes.crypto.VaultCrypto.secureDelete(file) else file.delete()
    }

    /**
     * Opens a note. Inside an unlocked folder the ciphertext is authenticated and decrypted in
     * memory before the stream is returned. A locked folder yields null and never touches plaintext.
     */
    private fun openDocumentStream(uri: String): java.io.InputStream? {
        val raw = appContext.contentResolver.openInputStream(android.net.Uri.parse(uri)) ?: return null
        val root = browseRoot ?: return raw
        val id = protectingVault(root, uri) ?: return raw
        val key = com.xnotes.crypto.VaultSession.key(id) ?: run { raw.close(); return null }
        return try {
            com.xnotes.crypto.VaultCrypto.decryptFile(key, raw)
        } catch (_: Exception) {
            raw.close()
            null
        }
    }

    private enum class SealedWrite { NOT_VAULT, DONE, FAILED }

    /**
     * Encrypts [produce]'s plaintext in memory and writes only ciphertext when [uri] is inside an
     * unlocked folder. [SealedWrite.NOT_VAULT] means the caller writes the normal way.
     */
    private fun writeSealed(uri: String, produce: (java.io.OutputStream) -> Unit): SealedWrite {
        val root = browseRoot ?: return SealedWrite.NOT_VAULT
        val id = protectingVault(root, uri) ?: return SealedWrite.NOT_VAULT
        val key = com.xnotes.crypto.VaultSession.key(id) ?: return SealedWrite.FAILED
        val tmp = java.io.File.createTempFile("enc", ".bin", saveTmpDir)
        return try {
            java.io.FileOutputStream(tmp).use { out -> com.xnotes.crypto.VaultCrypto.encryptFile(key, out, produce) }
            // Same truncating-copy hazard as the plain path: back the old bytes up first
            // so a failed copy can put them back instead of leaving a truncated note.
            val backup = backupCurrent(uri)
            if (!copyFileToUri(tmp, uri)) {
                restoreBackup(uri, backup)
                backup?.delete()
                return SealedWrite.FAILED
            }
            if (fileSizeOf(uri) != tmp.length()) {
                if (!copyFileToUri(tmp, uri) || fileSizeOf(uri) != tmp.length()) {
                    restoreBackup(uri, backup)
                    backup?.delete()
                    return SealedWrite.FAILED
                }
            }
            backup?.delete()
            SealedWrite.DONE
        } catch (_: Exception) {
            SealedWrite.FAILED
        } finally {
            com.xnotes.crypto.VaultCrypto.secureDelete(tmp)
        }
    }

    private fun readXnote(uri: String, timing: com.xnotes.format.DocumentCodec.ReadTiming? = null): com.xnotes.core.model.Document? {
        val (pdf, img) = workDirs(uri)
        return openDocumentStream(uri)?.use { codec.read(it, pdf, img, timing) }
    }

    private fun readXcanvas(uri: String): com.xnotes.core.infinite.InfiniteDocument? {
        val (_, img) = workDirs(uri)
        return openDocumentStream(uri)?.use { canvasCodec.read(it, img) }
    }

    /** Plaintext thumbnails of a sealed note are not written to the disk cache. */
    private fun sealDiskThumb(uri: String): Boolean =
        browseRoot?.let { protectingVault(it, uri) } == null

    /** Plaintext bytes of a note, decrypted in memory when it lives in an unlocked folder. */
    fun plainDocumentBytes(uri: String): ByteArray? = openDocumentStream(uri)?.use { it.readBytes() }

    /**
     * Saves an already-decrypted note into [parentDocId], sealing it again when that folder is encrypted.
     * [plain] is wiped by the caller.
     */
    fun importPlainNote(plain: ByteArray, treeUri: String, parentDocId: String, rawName: String): String? {
        val name = uniqueDocumentName(treeUri, parentDocId, rawName, com.xnotes.core.util.DocumentKind.NOTE)
        return createNoteFile(treeUri, parentDocId, name) { it.write(plain) }
    }

    /** The document id of a folder entry, for descending into it. */
    fun browseDocId(documentUri: String): String =
        android.provider.DocumentsContract.getDocumentId(android.net.Uri.parse(documentUri))

    private fun hiddenByDot(name: String): Boolean = name.startsWith(".") && preferences.hideDotItems

    /** Flips the dot-item filter and re-lists every open folder. */
    fun setHideDotItems(hide: Boolean) {
        if (hide == preferences.hideDotItems) return
        applyHomePreferences(preferences.copy(hideDotItems = hide))
        browseCache.clear()
        sidecarFileCache.clear()
        sidecarMetaFileCache.clear()
        folderCountStore.clear()
        folderListings.clear()
        keywordIndex.invalidateWarm()
        treeVersion++
    }

    /** Lists folders, documents and reader files under [parentDocId] within tree [treeUri]; IO, call off-thread. */
    fun browseChildren(treeUri: String, parentDocId: String): List<BrowseEntry> {
        val covering = runCatching { vaultCovering(treeUri, parentDocId) }.getOrNull()
        if (covering != null && !com.xnotes.crypto.VaultSession.isUnlocked(covering)) return emptyList()
        val tree = android.net.Uri.parse(treeUri)
        val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId)
        val out = ArrayList<BrowseEntry>()
        var sidecarDocId: String? = null
        val vdir = vaultDirFor(treeUri, parentDocId)
        if (covering != null && vaultFormatCache[covering] == true && vdir == null) return emptyList()
        runCatching {
            appContext.contentResolver.query(
                childrenUri,
                arrayOf(
                    android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                    android.provider.DocumentsContract.Document.COLUMN_SIZE,
                    android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val rawName = c.getString(0) ?: continue
                    val id = c.getString(1) ?: continue
                    val isDir = c.getString(2) == android.provider.DocumentsContract.Document.MIME_TYPE_DIR
                    val name = if (vdir != null) {
                        // Inside an obfuscated vault only decryptable entries exist; skip the plain
                        // marker at the root and anything that is not a vault entry.
                        if (rawName == com.xnotes.crypto.VaultCrypto.MARKER_NAME) continue
                        vaultChildName(treeUri, vdir, id, rawName, isDir) ?: continue
                    } else rawName
                    if (isDir) {
                        // The colour sidecar is captured (read below) but never listed, whatever the dot setting.
                        if (name == SIDECAR_DIR) { sidecarDocId = id; continue }
                        if (hiddenByDot(name)) continue
                    } else if (name == com.xnotes.crypto.VaultCrypto.MARKER_NAME) {
                        vaultRootCache[parentDocId] = true
                        continue
                    } else if (!com.xnotes.core.util.ReaderKind.isListed(name) || hiddenByDot(name)) {
                        continue
                    }
                    val docUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id).toString()
                    val size = if (!c.isNull(3)) c.getLong(3) else 0L
                    val modified = if (!c.isNull(4)) c.getLong(4) else 0L
                    out.add(BrowseEntry(name, docUri, isDir, size, modified, parentDocId = parentDocId))
                }
            }
        }
        val colors = sidecarDocId?.let { readSidecarColors(tree, it) }.orEmpty()
        val noteMeta = sidecarDocId?.let { readSidecarNoteMeta(tree, it) }.orEmpty()
        // SAF reports no creation time, so an item seen for the first time is stamped with the earlier of
        // now and its modified time: nothing was created after its last edit, and a fresh item gets now.
        // Vault contents are never stamped: created_times.json would leak their document ids.
        val now = System.currentTimeMillis()
        val coveringVault = vaultCovering(treeUri, parentDocId)
        val parentSealed = coveringVault != null
        // Vault roots among the children (checked once, reused below): locked folders show,
        // but their names must never reach plaintext disk.
        val vaultRoots = HashSet<String>()
        if (!parentSealed) {
            createdStore.stampMissing(
                out.filterNot { e ->
                    val sealed = e.isDir && runCatching {
                        isVaultRoot(treeUri, android.provider.DocumentsContract.getDocumentId(android.net.Uri.parse(e.documentUri)))
                    }.getOrDefault(false)
                    if (sealed) vaultRoots.add(e.documentUri)
                    sealed
                }.associate { documentKey(it.documentUri) to (com.xnotes.core.util.DocKeys.inferCreated(now, it.modified) ?: now) },
            )
        }
        val withCreated = out.map {
            val m = noteMeta[it.name]
            it.copy(
                created = createdStore.get(documentKey(it.documentUri)) ?: now,
                color = colors[it.name],
                abstractText = m?.abstractText.orEmpty(),
                keywords = m?.keywords.orEmpty(),
            )
        }
        val result = withCreated.sortedWith(explorerComparator(explorerView.sortKey, explorerView.descending) { it.created })
        // Keep the local LLM note catalogue's titles/tags/dates fresh whenever a plaintext folder is listed.
        if (!parentSealed) {
            runCatching {
                for (e in result) {
                    if (e.isDir) continue
                    if (e.abstractText.isBlank() && e.keywords.isEmpty()) continue
                    llmRagIndex.updateMetadata(
                        uri = e.documentUri,
                        title = com.xnotes.core.util.DocumentKind.stripSuffix(e.name),
                        keywords = e.keywords,
                        abstractText = e.abstractText,
                        modified = e.modified,
                    )
                }
            }
        }
        // Feed the colour index: every coloured entry is learned, uncoloured ones drop
        // their row, all with zero extra IO (the sidecar was just read).
        colorIndex.noteFolder(tree.authority ?: "", parentDocId, result, { e -> documentKey(e.documentUri) }, coveringVault)
        // Keep the keyword/search index in step with this folder's sidecar metadata and names.
        // Sealed vault entries go to a RAM-only half of the index, never to the on-disk database.
        runCatching {
            val sources = result.asSequence().filterNot { it.isDir }.map { e ->
                com.xnotes.platform.NoteKeywordIndex.Source(
                    documentUri = e.documentUri,
                    docId = browseDocId(e.documentUri),
                    parentDocId = e.parentDocId,
                    name = e.name,
                    size = e.size,
                    modified = e.modified,
                    created = e.created,
                    colorHex = e.color?.let { Rgba.toHex(it) },
                    abstractText = e.abstractText,
                    keywords = e.keywords,
                )
            }.toList()
            keywordIndex.syncFolder(
                authority = tree.authority ?: "",
                treeUri = treeUri,
                parentDocId = parentDocId,
                sources = sources,
                vaultId = coveringVault,
            )
        }
        browseCache["$treeUri|$parentDocId"] = result
        // Remember the listing's free metadata so the folder paints instantly on a cold
        // start; the live query above rewrites it on every visit. Sealed parents and
        // vault roots are never stored.
        if (!parentSealed) {
            val auth = tree.authority ?: ""
            folderListings.note(
                "$auth|$parentDocId",
                result.filterNot { it.documentUri in vaultRoots }.mapNotNull { e ->
                    runCatching {
                        FolderListings.Row(
                            e.name, browseDocId(e.documentUri), e.isDir, e.size, e.modified, e.created,
                            e.color?.let { Rgba.toHex(it) },
                        )
                    }.getOrNull()
                },
            )
        }
        return result
    }

    // --- per-folder colour sidecar (a hidden ".xnote/colors.json" beside the items it colours) ---

    /** Raw provider child lookup by physical display name (used by the vault marker itself). */
    private fun rawFindChildDocId(tree: android.net.Uri, parentDocId: String, name: String, dir: Boolean): String? = runCatching {
        val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId)
        appContext.contentResolver.query(
            childrenUri,
            arrayOf(
                android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
            ),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val isDir = c.getString(2) == android.provider.DocumentsContract.Document.MIME_TYPE_DIR
                if (isDir == dir && c.getString(0) == name) return@use c.getString(1)
            }
            null
        }
    }.getOrNull()

    /** Doc id of the logical child named [name] under [parentDocId] (a dir when [dir], else a file), or null. */
    private fun findChildDocId(tree: android.net.Uri, parentDocId: String, name: String, dir: Boolean): String? {
        if (name == com.xnotes.crypto.VaultCrypto.MARKER_NAME) {
            // The vault marker stays a plain hidden file at the vault root, outside name encryption.
            if (isVaultRoot(tree.toString(), parentDocId)) return rawFindChildDocId(tree, parentDocId, name, dir)
        }
        val treeUri = tree.toString()
        val vdir = vaultDirFor(treeUri, parentDocId)
        if (vdir == null) {
            val cover = vaultCovering(treeUri, parentDocId)
            if (cover != null && vaultFormatCache[cover] == true) return null
            return rawFindChildDocId(tree, parentDocId, name, dir)
        }
        val key = com.xnotes.crypto.VaultSession.key(vdir.vaultId) ?: return null
        if (!dir) {
            val physical = runCatching { com.xnotes.crypto.VaultCrypto.encryptFileName(key, vdir.dirId, name) }.getOrNull() ?: return null
            return rawFindChildDocId(tree, parentDocId, physical, false)
        }
        return runCatching {
            val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId)
            appContext.contentResolver.query(
                childrenUri,
                arrayOf(
                    android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getString(2) != android.provider.DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val raw = c.getString(0) ?: continue
                    val dec = com.xnotes.crypto.VaultCrypto.decryptDirName(key, vdir.dirId, raw) ?: continue
                    if (dec.first == name) {
                        val id = c.getString(1) ?: continue
                        vaultDirCache["$treeUri|$id"] = dec.second
                        return@use id
                    }
                }
                null
            }
        }.getOrNull()
    }

    /** colors.json file id per sidecar dir id, so relisting a folder skips a provider
     *  query. Dropped whenever the cached file no longer reads (deleted or replaced). */
    private val sidecarFileCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Reads the colour map (item name -> colour) from sidecar dir [sidecarDocId]. Forgiving. */
    private fun readSidecarColors(tree: android.net.Uri, sidecarDocId: String): Map<String, Rgba> {
        val sealed = sidecarSealed(tree, sidecarDocId)
        sidecarFileCache[sidecarDocId]?.let { fileId ->
            val hit = readColorsFile(tree, fileId, sealed)
            if (hit != null) return hit
            sidecarFileCache.remove(sidecarDocId)
        }
        val fileId = findChildDocId(tree, sidecarDocId, SIDECAR_FILE, dir = false) ?: return emptyMap()
        sidecarFileCache[sidecarDocId] = fileId
        return readColorsFile(tree, fileId, sealed) ?: emptyMap()
    }

    /**
     * True when the sidecar [sidecarDocId] lives inside an encrypted folder: its file holds
     * item names and must be read decrypted (or not at all, when locked) and written sealed.
     */
    private fun sidecarSealed(tree: android.net.Uri, sidecarDocId: String): Boolean {
        val parent = sidecarDocId.substringBeforeLast('/', "")
        if (parent.isEmpty()) return false
        return runCatching { vaultCovering(tree.toString(), parent) }.getOrNull() != null
    }

    /** The colour map in the sidecar file [fileId], or null when it cannot be read. */
    private fun readColorsFile(tree: android.net.Uri, fileId: String, sealed: Boolean): Map<String, Rgba>? {
        val fileUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, fileId)
        val text = if (!sealed) {
            runCatching {
                appContext.contentResolver.openInputStream(fileUri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull() ?: return null
        } else {
            // Decrypted in memory; null when the folder is locked.
            openDocumentStream(fileUri.toString())?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return null
        }
        return runCatching {
            val obj = org.json.JSONObject(text).optJSONObject("colors") ?: return emptyMap()
            val map = HashMap<String, Rgba>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                Rgba.fromHex(obj.optString(k))?.let { map[k] = it }
            }
            map
        }.getOrNull()
    }

    /** Overwrites sidecar dir [sidecarDocId]'s colors.json with [map], creating the file if needed. */
    private fun writeSidecarColors(tree: android.net.Uri, sidecarDocId: String, map: Map<String, Rgba>): Boolean {
        var fileId = findChildDocId(tree, sidecarDocId, SIDECAR_FILE, dir = false)
        if (fileId == null) {
            val created = createChildUri(tree.toString(), sidecarDocId, "application/octet-stream", SIDECAR_FILE, isDir = false) ?: return false
            fileId = android.provider.DocumentsContract.getDocumentId(created)
        }
        val colors = org.json.JSONObject()
        for ((k, v) in map) colors.put(k, Rgba.toHex(v))
        val obj = org.json.JSONObject().put("version", 1).put("colors", colors)
        val fileUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, fileId)
        if (sidecarSealed(tree, sidecarDocId)) {
            // Item names stay encrypted at rest; a locked folder refuses the write.
            return when (writeSealed(fileUri.toString()) { it.write(obj.toString().toByteArray(Charsets.UTF_8)) }) {
                SealedWrite.DONE -> { sidecarFileCache[sidecarDocId] = fileId; true }
                else -> false
            }
        }
        return runCatching {
            appContext.contentResolver.openOutputStream(fileUri, "wt")?.use { it.write(obj.toString().toByteArray(Charsets.UTF_8)) }
            sidecarFileCache[sidecarDocId] = fileId
            true
        }.getOrDefault(false)
    }

    /** Sets (or clears, when [color] is null) the explorer colour for [itemName] in folder [parentDocId];
     *  persisted to that folder's hidden ".xnote/colors.json". IO, call off-thread. */
    fun setItemColor(treeUri: String, parentDocId: String, itemName: String, color: Rgba?): Boolean =
        setItemColors(treeUri, parentDocId, mapOf(itemName to color))

    /** Applies [changes] (item name to colour, null clears it) to [parentDocId]'s sidecar in one read and one write. IO. */
    fun setItemColors(treeUri: String, parentDocId: String, changes: Map<String, Rgba?>): Boolean {
        val ok = runCatching {
            if (changes.isEmpty()) return@runCatching true
            val tree = android.net.Uri.parse(treeUri)
            val sidecarId = sidecarDir(tree, parentDocId, create = changes.values.any { it != null })
                ?: return@runCatching true // nothing stored, nothing to clear
            val map = readSidecarColors(tree, sidecarId).toMutableMap()
            for ((name, c) in changes) if (c == null) map.remove(name) else map[name] = c
            writeSidecarColors(tree, sidecarId, map)
        }.getOrDefault(false)
        // Re-list so the colour index (and the explorer cache) see the edit at once.
        if (ok) runCatching { browseChildren(treeUri, parentDocId) }
        return ok
    }

    /** metadata.json file id per sidecar dir id, cached like [sidecarFileCache]. */
    private val sidecarMetaFileCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Reads the user metadata map (item name -> abstract/keywords) from sidecar dir [sidecarDocId]. Forgiving. */
    private fun readSidecarNoteMeta(tree: android.net.Uri, sidecarDocId: String): Map<String, NoteMeta> {
        val sealed = sidecarSealed(tree, sidecarDocId)
        sidecarMetaFileCache[sidecarDocId]?.let { fileId ->
            val hit = readNoteMetaFile(tree, fileId, sealed)
            if (hit != null) return hit
            sidecarMetaFileCache.remove(sidecarDocId)
        }
        val fileId = findChildDocId(tree, sidecarDocId, NOTE_META_FILE, dir = false) ?: return emptyMap()
        sidecarMetaFileCache[sidecarDocId] = fileId
        return readNoteMetaFile(tree, fileId, sealed) ?: emptyMap()
    }

    /** The map in metadata.json [fileId], or null when the file cannot be read. */
    private fun readNoteMetaFile(tree: android.net.Uri, fileId: String, sealed: Boolean): Map<String, NoteMeta>? {
        val fileUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, fileId)
        val text = if (!sealed) {
            runCatching {
                appContext.contentResolver.openInputStream(fileUri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull() ?: return null
        } else {
            // Decrypted in memory; null when the folder is locked.
            openDocumentStream(fileUri.toString())?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return null
        }
        return runCatching {
            val notes = org.json.JSONObject(text).optJSONObject("notes") ?: return emptyMap()
            val out = HashMap<String, NoteMeta>()
            val keys = notes.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                val o = notes.optJSONObject(name) ?: continue
                val arr = o.optJSONArray("keywords")
                val keywords = if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { arr.optString(it).ifBlank { null } }
                val todoArr = o.optJSONArray("todos")
                val todos = if (todoArr == null) emptyList() else (0 until todoArr.length()).mapNotNull {
                    com.xnotes.core.tasks.TaskRecord.fromJson(todoArr.optJSONObject(it))
                }
                val meta = NoteMeta(o.optString("abstract"), keywords, todos).normalized()
                if (!meta.isEmpty) out[name] = meta
            }
            out
        }.getOrNull()
    }

    /** Overwrites sidecar dir [sidecarDocId]'s metadata.json with [map], creating the file if needed. */
    private fun writeSidecarNoteMeta(tree: android.net.Uri, sidecarDocId: String, map: Map<String, NoteMeta>): Boolean {
        var fileId = findChildDocId(tree, sidecarDocId, NOTE_META_FILE, dir = false)
        if (fileId == null) {
            val created = createChildUri(tree.toString(), sidecarDocId, "application/octet-stream", NOTE_META_FILE, isDir = false) ?: return false
            fileId = android.provider.DocumentsContract.getDocumentId(created)
        }
        val notes = org.json.JSONObject()
        for ((name, raw) in map) {
            val meta = raw.normalized()
            if (meta.isEmpty) continue
            val keywords = org.json.JSONArray()
            for (k in meta.keywords) keywords.put(k)
            val noteObj = org.json.JSONObject().put("abstract", meta.abstractText).put("keywords", keywords)
            if (meta.todos.isNotEmpty()) {
                val todos = org.json.JSONArray()
                for (t in meta.todos) todos.put(t.toJson())
                noteObj.put("todos", todos)
            }
            notes.put(name, noteObj)
        }
        val obj = org.json.JSONObject().put("version", 1).put("notes", notes)
        val bytes = obj.toString().toByteArray(Charsets.UTF_8)
        val fileUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, fileId)
        if (sidecarSealed(tree, sidecarDocId)) {
            // Abstracts and keywords inside an encrypted folder stay encrypted at rest; a locked folder refuses the write.
            return when (writeSealed(fileUri.toString()) { it.write(bytes) }) {
                SealedWrite.DONE -> { sidecarMetaFileCache[sidecarDocId] = fileId; true }
                else -> false
            }
        }
        return runCatching {
            appContext.contentResolver.openOutputStream(fileUri, "wt")?.use { it.write(bytes) }
            sidecarMetaFileCache[sidecarDocId] = fileId
            true
        }.getOrDefault(false)
    }

    /** Applies metadata changes (item name -> metadata, null clears it) to [parentDocId]'s sidecar in one write. IO. */
    fun setNoteMetadataChanges(treeUri: String, parentDocId: String, changes: Map<String, NoteMeta?>): Boolean {
        val clean = changes.mapValues { (_, m) -> m?.normalized() }.mapValues { (_, m) -> if (m == null || m.isEmpty) null else m }
        val ok = runCatching {
            if (clean.isEmpty()) return@runCatching true
            val tree = android.net.Uri.parse(treeUri)
            val sidecarId = sidecarDir(tree, parentDocId, create = clean.values.any { it != null })
                ?: return@runCatching clean.values.all { it == null }
            val map = readSidecarNoteMeta(tree, sidecarId).toMutableMap()
            for ((name, meta) in clean) {
                val old = map[name]
                if (meta == null) {
                    // Clearing abstract/keywords must keep attached TODO metadata alive.
                    if (old != null && old.todos.isNotEmpty()) {
                        map[name] = NoteMeta("", emptyList(), old.todos).normalized()
                    } else {
                        map.remove(name)
                    }
                } else {
                    map[name] = if (meta.todos.isEmpty() && old != null && old.todos.isNotEmpty()) meta.copy(todos = old.todos) else meta
                }
            }
            writeSidecarNoteMeta(tree, sidecarId, map)
        }.getOrDefault(false)
        if (ok) runCatching { browseChildren(treeUri, parentDocId) }
        return ok
    }

    /** Sets or clears (when [meta] is null or empty) one file's abstract and keywords. IO, call off-thread. */
    fun setNoteMetadata(treeUri: String, parentDocId: String, itemName: String, meta: NoteMeta?): Boolean =
        setNoteMetadataChanges(treeUri, parentDocId, mapOf(itemName to meta))

    // --- task metadata mirror (file-level TODOs live in hidden metadata.json) ---

    private fun taskSidecarTarget(noteId: String): Triple<android.net.Uri, String, String>? {
        val root = browseRoot ?: return null
        if (!isUnderTree(noteId, root)) return null
        val tree = android.net.Uri.parse(root)
        val parentId = parentDocIdOf(noteId) ?: return null
        val name = queryDisplayName(android.net.Uri.parse(noteId)) ?: return null
        return Triple(tree, parentId, name)
    }

    /** True when [noteId] belongs to a locked encrypted folder (metadata must not be read/written). */
    fun taskNoteLocked(noteId: String): Boolean = runCatching { lockedVaultId(noteId) != null }.getOrDefault(true)

    /** True when [noteId] belongs to any encrypted folder (fields must be encrypted in the task DB). */
    fun taskNoteIsVault(noteId: String): Boolean = runCatching { isVaultUri(noteId) }.getOrDefault(true)

    /** Reads file-level TODOs attached to [noteId]'s metadata sidecar; null when unavailable/locked. */
    fun readTaskTodos(noteId: String): List<com.xnotes.core.tasks.TaskRecord>? {
        if (taskNoteLocked(noteId)) return null
        val (tree, parentId, name) = taskSidecarTarget(noteId) ?: return null
        val sidecarId = sidecarDir(tree, parentId, create = false) ?: return emptyList()
        return readSidecarNoteMeta(tree, sidecarId)[name]?.todos.orEmpty()
    }

    /** Writes [tasks] into [noteId]'s metadata sidecar, preserving abstract/keywords; false when locked/failed. */
    fun writeTaskTodos(noteId: String, tasks: List<com.xnotes.core.tasks.TaskRecord>): Boolean {
        if (taskNoteLocked(noteId)) return false
        val (tree, parentId, name) = taskSidecarTarget(noteId) ?: return false
        val sidecarId = sidecarDir(tree, parentId, create = true) ?: return false
        val map = readSidecarNoteMeta(tree, sidecarId).toMutableMap()
        val next = (map[name] ?: NoteMeta()).copy(todos = tasks).normalized()
        if (next.isEmpty) map.remove(name) else map[name] = next
        return writeSidecarNoteMeta(tree, sidecarId, map)
    }

    /** Editor-backed note metadata adapter for the task repository. */
    val taskMirror: com.xnotes.tasks.TaskNoteMirror get() = object : com.xnotes.tasks.TaskNoteMirror {
        override fun isLocked(noteId: String): Boolean = taskNoteLocked(noteId)
        override fun isVault(noteId: String): Boolean = taskNoteIsVault(noteId)
        override fun read(noteId: String): List<com.xnotes.core.tasks.TaskRecord>? = readTaskTodos(noteId)
        override fun write(noteId: String, tasks: List<com.xnotes.core.tasks.TaskRecord>): Boolean = writeTaskTodos(noteId, tasks)
    }

    /** Carries a file's metadata across a rename: moves key [oldName] -> [newName] in [parentDocId]'s sidecar. IO. */
    fun moveItemMetadata(treeUri: String, parentDocId: String, oldName: String, newName: String): Boolean {
        val tree = android.net.Uri.parse(treeUri)
        val sidecarId = findChildDocId(tree, parentDocId, SIDECAR_DIR, dir = true) ?: return true
        val meta = readSidecarNoteMeta(tree, sidecarId)[oldName] ?: return true
        return setNoteMetadataChanges(treeUri, parentDocId, mapOf(oldName to null, newName to meta))
    }

    /** Doc id of [parentDocId]'s hidden sidecar dir, made on demand when [create]; null when absent or on failure. */
    private fun sidecarDir(tree: android.net.Uri, parentDocId: String, create: Boolean): String? {
        findChildDocId(tree, parentDocId, SIDECAR_DIR, dir = true)?.let { return it }
        if (!create) return null
        val made = createChildUri(tree.toString(), parentDocId, android.provider.DocumentsContract.Document.MIME_TYPE_DIR, SIDECAR_DIR, isDir = true) ?: return null
        return android.provider.DocumentsContract.getDocumentId(made)
    }

    // --- notes saved as reusable templates, kept in the top folder's sidecar ---

    /** The hidden note-templates folder inside the top folder's sidecar, made on demand when [create]. */
    private fun noteTemplatesDir(root: String, create: Boolean): String? {
        val tree = android.net.Uri.parse(root)
        val side = sidecarDir(tree, browseRootDocId(root), create) ?: return null
        findChildDocId(tree, side, NOTE_TEMPLATES_DIR, dir = true)?.let { return it }
        if (!create) return null
        val made = createChildUri(tree.toString(), side, android.provider.DocumentsContract.Document.MIME_TYPE_DIR, NOTE_TEMPLATES_DIR, isDir = true) ?: return null
        return android.provider.DocumentsContract.getDocumentId(made)
    }

    /** Doc id of the folder note templates are kept in, made when missing; null on failure. IO. */
    fun noteTemplatesDocId(root: String): String? = runCatching { noteTemplatesDir(root, create = true) }.getOrNull()

    /** The notes and canvases saved as templates under [root]. IO. */
    fun noteTemplateEntries(root: String): List<BrowseEntry> =
        runCatching { noteTemplatesDir(root, create = false)?.let { browseChildren(root, it) } }.getOrNull().orEmpty()

    /** Copy the note or canvas at [uri] into this notebook's templates; false when it failed. IO. */
    fun saveAsNoteTemplate(root: String, uri: String): Boolean {
        // The templates folder sits in the root sidecar in plaintext; never decrypt vault contents into it.
        if (runCatching { isVaultUri(uri) }.getOrDefault(false)) return false
        return runCatching { noteTemplatesDir(root, create = true)?.let { copyDocumentInto(root, uri, it) } }.getOrNull() == true
    }

    /** A new document under [parentDocId], copied from [template] and named by the filename template; its URI, or null. IO. */
    fun createFromNoteTemplate(root: String, parentDocId: String, template: BrowseEntry): String? {
        val kind = com.xnotes.core.util.DocumentKind.ofName(template.name) ?: return null
        val name = uniqueDocumentName(root, parentDocId, "", kind)
        return createNoteFile(root, parentDocId, name) { out ->
            openDocumentStream(template.documentUri)?.use { input ->
                input.copyTo(out, copyBuffer)
            } ?: error("template unreadable")
        }
    }

    // --- notes pinned to the top of the top folder, kept in its sidecar so they sync with the notes ---

    /** The notes pinned to the top of the explorer's top folder, as their paths under it, oldest pin first. */
    var notePins by mutableStateOf<List<String>>(emptyList())
        private set

    /** Re-reads [notePins] for the current root, which another device may have changed. IO. */
    fun loadNotePins() {
        notePins = browseRoot?.let { readNotePins(it) }.orEmpty()
    }

    private fun readNotePins(root: String): List<String> = runCatching {
        val tree = android.net.Uri.parse(root)
        val sidecarId = sidecarDir(tree, browseRootDocId(root), create = false) ?: return@runCatching emptyList()
        val fileId = findChildDocId(tree, sidecarId, PINS_FILE, dir = false) ?: return@runCatching emptyList()
        val fileUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, fileId).toString()
        val text = (if (sidecarSealed(tree, sidecarId)) {
            openDocumentStream(fileUri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        } else {
            appContext.contentResolver.openInputStream(android.net.Uri.parse(fileUri))?.use { it.readBytes().toString(Charsets.UTF_8) }
        }) ?: return@runCatching emptyList()
        val pins = org.json.JSONObject(text).optJSONArray("pins") ?: return@runCatching emptyList()
        (0 until pins.length()).mapNotNull { i -> pins.optString(i).takeIf { it.isNotBlank() } }.distinct()
    }.getOrDefault(emptyList())

    private fun writeNotePins(root: String, pins: List<String>): Boolean = runCatching {
        val tree = android.net.Uri.parse(root)
        val sidecarId = sidecarDir(tree, browseRootDocId(root), create = pins.isNotEmpty()) ?: return@runCatching pins.isEmpty()
        writeSidecarJson(tree, sidecarId, PINS_FILE, org.json.JSONObject().put("version", 1).put("pins", org.json.JSONArray(pins)))
    }.getOrDefault(false).also { if (it) notePins = pins }

    /** Where the document at [uri] lies under the top folder [root], as a pin names it; null outside it. */
    private fun pinPath(root: String, uri: String): String? = runCatching {
        val rootId = browseRootDocId(root)
        val id = browseDocId(uri)
        id.removePrefix("$rootId/").takeIf { id.startsWith("$rootId/") && it.isNotEmpty() }
    }.getOrNull()

    fun isNotePinned(uri: String): Boolean = browseRoot?.let { pinPath(it, uri) }?.let { it in notePins } == true

    /** Pin the note at [uri] to the top of the top folder, or unpin it. IO. */
    fun setNotePinned(uri: String, pin: Boolean): Boolean {
        val root = browseRoot ?: return false
        // Note pins live in the root sidecar in plaintext: vault notes stay unpinnable.
        if (pin && runCatching { isVaultUri(uri) }.getOrDefault(false)) return false
        val path = pinPath(root, uri) ?: return false
        return writeNotePins(root, readNotePins(root).filter { it != path } + listOfNotNull(path.takeIf { pin }))
    }

    /** Keep the pins on what went from [fromUri] to [toUri], a note or a folder and all in it; one moved into the sidecar (Trash) loses its pin. IO. */
    private fun repin(fromUri: String, toUri: String) {
        val root = browseRoot ?: return
        val from = pinPath(root, fromUri) ?: return
        val pins = readNotePins(root)
        if (pins.none { it == from || it.startsWith("$from/") }) return
        val to = pinPath(root, toUri)?.takeIf { !it.startsWith("$SIDECAR_DIR/") }
        val rootId = browseRootDocId(root)
        val next = pins.mapNotNull { p ->
            when {
                p == from -> to
                p.startsWith("$from/") -> to?.let { it + p.removePrefix(from) }
                else -> p
            }?.takeIf { !isVaultPinPath(root, rootId, it) }
        }.distinct()
        writeNotePins(root, next)
    }

    /**
     * True when the pin path [path] (resolved as [rootId]/[path]) lies in or is an encrypted
     * folder: persisting or following it would leak vault names to the root sidecar. IO.
     */
    private fun isVaultPinPath(treeUri: String, rootId: String, path: String): Boolean {
        if (path.isEmpty()) return false
        val fullId = "$rootId/$path"
        if (isVaultRoot(treeUri, fullId)) return true
        val parent = fullId.substringBeforeLast('/', "")
        if (parent.isEmpty()) return false
        return vaultCovering(treeUri, parent) != null
    }

    /** The pinned notes and canvases as the explorer lists them, dropping pins whose file is gone. IO. */
    /**
     * Pinned entries for [root], in pin order. One 4-column SAF query per pin, resolved
     * concurrently in chunks like recents (serial pins stalled Home the same way).
     */
    suspend fun pinnedEntries(root: String): List<BrowseEntry> {
        val pins = notePins
        if (pins.isEmpty()) return emptyList()
        val tree = android.net.Uri.parse(root)
        val rootId = browseRootDocId(root)
        val colours = HashMap<String, Map<String, Rgba>>()
        val notes = HashMap<String, Map<String, NoteMeta>>()
        val kept = java.util.Collections.synchronizedList(ArrayList<String>())
        suspend fun entryOf(path: String): Pair<String, BrowseEntry>? {
            val id = "$rootId/$path"
            // Vault pins from before the seal stay out of the UI, and are pruned from the sidecar below.
            if (isVaultPinPath(root, rootId, path)) return null
            val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id)
            val entry = runCatching {
                appContext.contentResolver.query(
                    uri,
                    arrayOf(
                        android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                        android.provider.DocumentsContract.Document.COLUMN_SIZE,
                        android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    ),
                    null, null, null,
                )?.use { c ->
                    if (!c.moveToFirst()) return@use null
                    val name = c.getString(0) ?: return@use null
                    if (c.getString(1) == android.provider.DocumentsContract.Document.MIME_TYPE_DIR || !com.xnotes.core.util.DocumentKind.isDocument(name)) return@use null
                    val parentId = id.substringBeforeLast('/')
                    val colour = synchronized(colours) {
                        colours.getOrPut(parentId) { sidecarDir(tree, parentId, create = false)?.let { readSidecarColors(tree, it) }.orEmpty() }
                    }[name]
                    val meta = synchronized(notes) {
                        notes.getOrPut(parentId) { sidecarDir(tree, parentId, create = false)?.let { readSidecarNoteMeta(tree, it) }.orEmpty() }
                    }[name]
                    val modified = if (!c.isNull(3)) c.getLong(3) else 0L
                    BrowseEntry(
                        name, uri.toString(), false, if (!c.isNull(2)) c.getLong(2) else 0L, modified,
                        created = createdStore.get(documentKey(uri.toString())) ?: modified, parentDocId = parentId, color = colour,
                        abstractText = meta?.abstractText.orEmpty(), keywords = meta?.keywords.orEmpty(),
                    )
                }
            }.getOrNull()
            if (entry == null) {
                // A pin on a note that waits on Drive, not downloaded here, stands: dropping it would drop it everywhere.
                if (com.xnotes.platform.sync.SyncEngine.onDrive(path)) kept += path
                return null
            }
            kept += path
            return path to entry
        }
        val out = kotlinx.coroutines.coroutineScope {
            pins.chunked(RECENT_BATCH).flatMap { chunk ->
                chunk.map { path -> async { runCatching { entryOf(path) }.getOrNull() } }.awaitAll().filterNotNull()
            }
        }
        if (kept.size < pins.size) writeNotePins(root, kept.toList())
        return out.map { it.second }
    }

    /** Re-reads [colorNames] for the current root, which another device may have changed. IO. */
    fun loadColorNames() {
        val root = browseRoot ?: run { colorNames = emptyMap(); return }
        val tree = android.net.Uri.parse(root)
        colorNames = runCatching {
            sidecarDir(tree, browseRootDocId(root), create = false)?.let { readColorNames(tree, it) }
        }.getOrNull().orEmpty()
    }

    /** Names [color] for the whole folder tree; a blank [name] forgets it. IO. */
    fun setColorName(color: Rgba, name: String?): Boolean = runCatching {
        val root = browseRoot ?: return@runCatching false
        val tree = android.net.Uri.parse(root)
        val clear = name.isNullOrBlank()
        val sidecarId = sidecarDir(tree, browseRootDocId(root), create = !clear) ?: return@runCatching clear
        val map = readColorNames(tree, sidecarId).toMutableMap()
        if (clear) map.remove(color) else map[color] = name!!.trim()
        writeSidecarJson(tree, sidecarId, COLOR_NAMES_FILE, org.json.JSONObject().put("version", 1).put(
            "names", org.json.JSONObject().apply { for ((c, n) in map) put(Rgba.toHex(c), n) },
        )).also { if (it) colorNames = map }
    }.getOrDefault(false)

    private fun readColorNames(tree: android.net.Uri, sidecarDocId: String): Map<Rgba, String> {
        val fileId = findChildDocId(tree, sidecarDocId, COLOR_NAMES_FILE, dir = false) ?: return emptyMap()
        val fileUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, fileId)
        val text = (if (sidecarSealed(tree, sidecarDocId)) {
            openDocumentStream(fileUri.toString())?.use { it.readBytes().toString(Charsets.UTF_8) }
        } else {
            runCatching { appContext.contentResolver.openInputStream(fileUri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
        }) ?: return emptyMap()
        return runCatching {
            val obj = org.json.JSONObject(text).optJSONObject("names") ?: return emptyMap()
            val map = HashMap<Rgba, String>()
            for (k in obj.keys()) {
                val color = Rgba.fromHex(k) ?: continue
                obj.optString(k).trim().takeIf { it.isNotEmpty() }?.let { map[color] = it }
            }
            map
        }.getOrDefault(emptyMap())
    }

    /** Overwrites [fileName] in sidecar dir [sidecarDocId] with [obj], creating the file if needed. */
    private fun writeSidecarJson(tree: android.net.Uri, sidecarDocId: String, fileName: String, obj: org.json.JSONObject): Boolean {
        val fileId = findChildDocId(tree, sidecarDocId, fileName, dir = false) ?: run {
            val made = createChildUri(tree.toString(), sidecarDocId, "application/octet-stream", fileName, isDir = false) ?: return false
            android.provider.DocumentsContract.getDocumentId(made)
        }
        val fileUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, fileId)
        val bytes = obj.toString().toByteArray(Charsets.UTF_8)
        if (sidecarSealed(tree, sidecarDocId)) {
            return when (writeSealed(fileUri.toString()) { it.write(bytes) }) {
                SealedWrite.DONE -> true
                else -> false
            }
        }
        return runCatching {
            appContext.contentResolver.openOutputStream(fileUri, "wt")?.use { it.write(bytes) }
            true
        }.getOrDefault(false)
    }

    /**
     * Every folder and note in the tree carrying [color], in the explorer's sort order. IO.
     *
     * Instant on a warm index: the parents holding this colour are known from memory
     * (learned while browsing, topped up on every colour edit), so only those folders
     * are re-listed — one bulk query each — to verify the hits are still there. A cold
     * index (first run, new root) falls back to one full walk that warms it.
     */
    fun findByColor(treeUri: String, color: Rgba): List<BrowseEntry> {
        val hex = Rgba.toHex(color)
        val tree = runCatching { android.net.Uri.parse(treeUri) }.getOrNull() ?: return emptyList()
        val auth = tree.authority ?: return emptyList()
        val rootId = runCatching { browseRootDocId(treeUri) }.getOrNull() ?: return emptyList()
        val warm = colorIndex.isWarmed(auth)
        val parents = colorIndex.parentsWith(auth, hex)
        if (warm && parents.isEmpty()) return emptyList()
        if (warm) {
            val out = ArrayList<BrowseEntry>()
            for (parent in parents) {
                for (e in runCatching { browseChildren(treeUri, parent) }.getOrDefault(emptyList())) {
                    if (e.color == color) out.add(e)
                }
            }
            return out.sortedWith(explorerComparator(explorerView.sortKey, explorerView.descending) { it.created })
        }
        // Cold: one full walk that also warms the index through browseChildren.
        val out = ArrayList<BrowseEntry>()
        val seen = HashSet<String>()
        val stack = ArrayDeque<String>().apply { addLast(rootId) }
        while (stack.isNotEmpty()) {
            val docId = stack.removeLast()
            if (!seen.add(docId)) continue // guard against any cyclic SAF links
            for (e in browseChildren(treeUri, docId)) {
                if (e.color == color) out.add(e)
                if (e.isDir) stack.addLast(browseDocId(e.documentUri))
            }
        }
        colorIndex.markWarmed(auth)
        keywordIndex.pruneFolders(auth, seen)
        keywordIndex.markWarmed(auth)
        return out.sortedWith(explorerComparator(explorerView.sortKey, explorerView.descending) { it.created })
    }

    /**
     * Learn every coloured document under the current root in the background (one
     * bulk query per folder, lowest priority), so the first colour tap is instant.
     * Single-flight: overlapping calls collapse into the running pass.
     */
    fun warmColorIndex() {
        if (colorPrewarmJob?.isActive == true) return
        colorPrewarmJob = autosaveScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val root = browseRoot ?: return@runCatching
                    val tree = android.net.Uri.parse(root)
                    val auth = tree.authority ?: return@runCatching
                    if (colorIndex.isWarmed(auth) && keywordIndex.isWarmed(auth)) return@runCatching
                    val seen = HashSet<String>()
                    val stack = ArrayDeque<String>().apply { addLast(browseRootDocId(root)) }
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_LOWEST)
                    while (stack.isNotEmpty()) {
                        if (!isActive) return@runCatching
                        val docId = stack.removeLast()
                        if (!seen.add(docId)) continue
                        for (e in browseChildren(root, docId)) {
                            if (!isActive) return@runCatching
                            if (e.isDir) stack.addLast(browseDocId(e.documentUri))
                        }
                    }
                    colorIndex.markWarmed(auth)
                    keywordIndex.pruneFolders(auth, seen)
                    keywordIndex.markWarmed(auth)
                }
            }
        }
    }

    private var colorPrewarmJob: kotlinx.coroutines.Job? = null

    /** Carries a colour across a rename: moves key [oldName] -> [newName] in [parentDocId]'s sidecar. */
    fun moveItemColor(treeUri: String, parentDocId: String, oldName: String, newName: String): Boolean {
        val ok = runCatching {
            val tree = android.net.Uri.parse(treeUri)
            val sidecarId = findChildDocId(tree, parentDocId, SIDECAR_DIR, dir = true) ?: return@runCatching true
            val map = readSidecarColors(tree, sidecarId).toMutableMap()
            val c = map.remove(oldName) ?: return@runCatching true
            map[newName] = c
            writeSidecarColors(tree, sidecarId, map)
        }.getOrDefault(false)
        // Re-list so the renamed entry keeps its colour in the index.
        if (ok) runCatching { browseChildren(treeUri, parentDocId) }
        return ok
    }

    /** The page count and PDF flag [entry]'s tile shows, if they're known for the file as it is now. Instant. */
    fun cachedMeta(entry: BrowseEntry): com.xnotes.platform.DocMetaStore.Meta? =
        docMeta.get(documentKey(entry.documentUri), entry.modified)

    /** [cachedMeta], reading the file's manifest when the cache has nothing current, and taking the created time it records; null for folders. IO. */
    fun docMetaFor(entry: BrowseEntry): com.xnotes.platform.DocMetaStore.Meta? {
        if (entry.isDir) return null
        val kind = DocumentKind.ofName(entry.name) ?: return null
        val key = documentKey(entry.documentUri)
        docMeta.get(key, entry.modified)?.let { return it }
        // Vault contents resolve metadata in RAM for this session only; doc_meta.json and
        // created_times.json must never learn their ids.
        val sealed = isVaultUri(entry.documentUri)
        val meta = if (kind == DocumentKind.CANVAS) {
            val peek = peekFile(entry.documentUri, { canvasCodec.peek(it) }, { canvasCodec.peek(it) }) ?: return null
            if (!sealed) peek.created?.let { createdStore.put(key, it) }
            // A canvas has no pages or PDF; the entry just marks it read at this modified time.
            com.xnotes.platform.DocMetaStore.Meta(0, false, entry.modified)
        } else {
            val peek = peekFile(entry.documentUri, { codec.peek(it) }, { codec.peek(it) }) ?: return null
            if (!sealed) peek.created?.let { createdStore.put(key, it) }
            com.xnotes.platform.DocMetaStore.Meta(peek.pages, peek.hasPdf, entry.modified)
        }
        return meta.also { if (!sealed) docMeta.put(key, it) }
    }

    /** [entry]'s created time as known now, which its file's own record, read after the listing, may have replaced. Instant. */
    fun createdOf(entry: BrowseEntry): Long = createdStore.get(documentKey(entry.documentUri)) ?: entry.created

    /** Whether a note annotates a PDF, from whatever was last read of it, however old. */
    fun knownPdf(entry: BrowseEntry): Boolean = docMeta.latest(documentKey(entry.documentUri))?.pdf == true

    private fun <T> peekFile(uri: String, viaChannel: (java.nio.channels.FileChannel) -> T?, viaStream: (java.io.InputStream) -> T?): T? {
        val u = android.net.Uri.parse(uri)
        val vault = browseRoot?.let { root -> runCatching { protectingVault(root, uri) != null }.getOrDefault(false) } == true
        if (vault) return runCatching { openDocumentStream(uri)?.use { viaStream(it) } }.getOrNull()
        runCatching {
            appContext.contentResolver.openFileDescriptor(u, "r")?.use { pfd -> viaChannel(java.io.FileInputStream(pfd.fileDescriptor).channel) }
        }.getOrNull()?.let { return it }
        return runCatching { appContext.contentResolver.openInputStream(u)?.use { viaStream(it) } }.getOrNull()
    }

    /** How many notes, canvases and folders [folder] holds, as the explorer would list them. IO, cached by the folder's mtime. */
    fun folderItemCount(treeUri: String, folder: BrowseEntry): Int {
        val key = documentKey(folder.documentUri)
        if (folder.modified > 0) folderCountStore.get(key, folder.modified)?.let { return it }
        val n = runCatching {
            browseChildren(treeUri, browseDocId(folder.documentUri)).count { it.isDir || com.xnotes.core.util.ReaderKind.isListed(it.name) }
        }.getOrDefault(0)
        if (folder.modified > 0) folderCountStore.put(key, folder.modified, n)
        return n
    }

    /** Counts for [folders] as known right now (memory + disk, no IO), to seed rows before the recount. */
    fun cachedFolderCounts(folders: List<BrowseEntry>): Map<String, Int> {
        if (folders.isEmpty()) return emptyMap()
        val out = HashMap<String, Int>(folders.size)
        for (f in folders) {
            if (f.modified <= 0) continue
            folderCountStore.get(documentKey(f.documentUri), f.modified)?.let { out[f.documentUri] = it }
        }
        return out
    }

    /** Last-listed children for a folder, to seed the explorer instantly before the refresh. */
    fun cachedChildren(treeUri: String, parentDocId: String): List<BrowseEntry>? {
        browseCache["$treeUri|$parentDocId"]?.let { return it }
        // Cold start: the last listing from disk paints instantly; the live query corrects it in place.
        val tree = runCatching { android.net.Uri.parse(treeUri) }.getOrNull() ?: return null
        val auth = tree.authority ?: return null
        val rows = folderListings.get("$auth|$parentDocId")?.takeIf { it.isNotEmpty() } ?: return null
        return rows.mapNotNull { r ->
            runCatching {
                val docUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, r.childDocId).toString()
                BrowseEntry(
                    name = r.name, documentUri = docUri, isDir = r.isDir,
                    size = r.size, modified = r.modified, created = r.created,
                    parentDocId = parentDocId, color = r.colorHex?.let { Rgba.fromHex(it) },
                )
            }.getOrNull()
        }.takeIf { it.isNotEmpty() }
    }

    /**
     * Finds files at or below [startDocId] in tree [treeUri] whose name (sans extension) or user
     * keywords match [query] (case-insensitive; every whitespace-separated token must match).
     *
     * Once [NoteKeywordIndex] is warm for the tree this is a posting-list intersection against
     * the local SQLite index — independent of the number of folders or notes and without SAF
     * folder walks or sidecar reads. A cold index falls back to one full walk that also warms it,
     * and normally the background prewarm has already done that.
     */
    fun searchNotes(treeUri: String, startDocId: String, query: String): List<BrowseEntry> {
        val needle = query.trim()
        if (needle.isEmpty()) return emptyList()
        val tree = runCatching { android.net.Uri.parse(treeUri) }.getOrNull() ?: return emptyList()
        val auth = tree.authority.orEmpty()
        if (auth.isNotEmpty() && keywordIndex.isWarmed(auth)) {
            val hits = runCatching { keywordIndex.search(auth, startDocId, needle) }.getOrNull()
            if (hits != null) {
                return hits.map { h ->
                    BrowseEntry(
                        name = h.name,
                        documentUri = h.documentUri,
                        isDir = false,
                        size = h.size,
                        modified = h.modified,
                        created = h.created,
                        parentDocId = h.parentDocId,
                        color = h.colorHex?.let { Rgba.fromHex(it) },
                        abstractText = h.abstractText,
                        keywords = h.keywords,
                    )
                }.sortedWith(explorerComparator(explorerView.sortKey, explorerView.descending) { it.created })
            }
        }
        // Cold: one walk both answers and fills the index (browseChildren syncs each folder).
        val out = ArrayList<BrowseEntry>()
        val seen = HashSet<String>()
        val stack = ArrayDeque<String>().apply { addLast(startDocId) }
        while (stack.isNotEmpty()) {
            val docId = stack.removeLast()
            if (!seen.add(docId)) continue // guard against any cyclic SAF links
            for (e in browseChildren(treeUri, docId)) {
                if (e.isDir) {
                    stack.addLast(browseDocId(e.documentUri))
                } else {
                    val display = com.xnotes.core.util.DocumentKind.stripSuffix(e.name)
                    if (com.xnotes.core.search.NoteSearch.matches(display, NoteMeta(e.abstractText, e.keywords), needle)) out.add(e)
                }
            }
        }
        val rootId = runCatching { browseRootDocId(treeUri) }.getOrNull()
        if (auth.isNotEmpty() && startDocId == rootId) {
            keywordIndex.pruneFolders(auth, seen)
            keywordIndex.markWarmed(auth)
        }
        return out.sortedWith(explorerComparator(explorerView.sortKey, explorerView.descending) { it.created })
    }

    // --- Trash (a hidden folder in the top folder's sidecar, so it travels with the notes) ---

    /** The Trash folder under [treeUri]'s top folder, made on demand when [create]; null when there is none. */
    private fun trashDir(treeUri: String, create: Boolean): String? {
        val tree = android.net.Uri.parse(treeUri)
        val side = sidecarDir(tree, browseRootDocId(treeUri), create) ?: return null
        findChildDocId(tree, side, TRASH_DIR, dir = true)?.let { return it }
        if (!create) return null
        val made = android.provider.DocumentsContract.createDocument(
            appContext.contentResolver, android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, side),
            android.provider.DocumentsContract.Document.MIME_TYPE_DIR, TRASH_DIR,
        ) ?: return null
        return android.provider.DocumentsContract.getDocumentId(made)
    }

    /** The folder names from the top folder down to [folderDocId], or null when the provider can't say. IO. */
    private fun namesTo(treeUri: String, folderDocId: String): List<String>? {
        if (folderDocId == browseRootDocId(treeUri)) return emptyList()
        val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(android.net.Uri.parse(treeUri), folderDocId).toString()
        return folderChain(treeUri, uri)?.map { it.second }
    }

    /** (id, logical name, is a folder) for each child of [docId]. */
    private fun childRows(tree: android.net.Uri, docId: String): List<Triple<String, String, Boolean>> {
        val out = ArrayList<Triple<String, String, Boolean>>()
        val treeUri = tree.toString()
        val vdir = vaultDirFor(treeUri, docId)
        runCatching {
            appContext.contentResolver.query(
                android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId),
                arrayOf(
                    android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val raw = c.getString(1) ?: continue
                    val isDir = c.getString(2) == android.provider.DocumentsContract.Document.MIME_TYPE_DIR
                    val name = if (vdir != null) {
                        if (raw == com.xnotes.crypto.VaultCrypto.MARKER_NAME) continue
                        vaultChildName(treeUri, vdir, id, raw, isDir) ?: continue
                    } else raw
                    out.add(Triple(id, name, isDir))
                }
            }
        }
        return out
    }

    /**
     * Moves [entries] into Trash, each into a folder of its own with a note of where it was, when and in what
     * colour. Returns what went in, for an undo, and what couldn't (a provider that can't move, say). IO.
     */
    fun trashEntries(treeUri: String, entries: List<BrowseEntry>): Pair<List<TrashItem>, List<BrowseEntry>> {
        val tree = android.net.Uri.parse(treeUri)
        val resolver = appContext.contentResolver
        val trash = runCatching { trashDir(treeUri, create = true) }.getOrNull() ?: return emptyList<TrashItem>() to entries
        val trashed = ArrayList<TrashItem>()
        val failed = ArrayList<BrowseEntry>()
        val cleared = HashMap<String, HashMap<String, Rgba?>>()
        val clearedMeta = HashMap<String, HashMap<String, NoteMeta?>>()
        for (e in entries) {
            // Vault contents are never written to trash.json (names + paths would leak to disk):
            // report them as failed so the caller offers permanent deletion instead.
            if (runCatching { isVaultUri(e.documentUri) }.getOrDefault(false)) {
                failed.add(e)
                continue
            }
            val item = runCatching {
                val now = System.currentTimeMillis()
                val wrapper = android.provider.DocumentsContract.createDocument(
                    resolver, android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, trash),
                    android.provider.DocumentsContract.Document.MIME_TYPE_DIR, "$now-${java.util.UUID.randomUUID().toString().take(6)}",
                ) ?: return@runCatching null
                val wrapperId = android.provider.DocumentsContract.getDocumentId(wrapper)
                val path = namesTo(treeUri, e.parentDocId).orEmpty()
                val trashedMeta = NoteMeta(e.abstractText, e.keywords)
                val info = org.json.JSONObject()
                    .put("version", 1)
                    .put("name", e.name)
                    .put("path", org.json.JSONArray(path))
                    .put("deleted", java.time.Instant.ofEpochMilli(now).toString())
                    .apply { e.color?.let { put("colour", Rgba.toHex(it)) } }
                    .apply {
                        if (!trashedMeta.isEmpty) {
                            put("abstract", trashedMeta.abstractText)
                            put("keywords", org.json.JSONArray(trashedMeta.keywords))
                        }
                    }
                val moved = if (writeSidecarJson(tree, wrapperId, TRASH_INFO, info)) {
                    runCatching {
                        android.provider.DocumentsContract.moveDocument(
                            resolver, android.net.Uri.parse(e.documentUri),
                            android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, e.parentDocId), wrapper,
                        )
                    }.getOrNull()
                } else null
                if (moved == null) {
                    runCatching { android.provider.DocumentsContract.deleteDocument(resolver, wrapper) }
                    return@runCatching null
                }
                // The open note stops writing to where it was; what's keyed by its identity follows it in.
                detachIfOpen(e.documentUri)
                onDocumentMoved(e.documentUri, moved.toString())
                // Trashed items live under the hidden sidecar: never colour-filterable.
                colorIndex.drop(documentKey(moved.toString()))
                keywordIndex.dropUri(moved.toString())
                dropPinsWithin(moved.toString())
                dropRecentsWithin(moved.toString())
                TrashItem(wrapperId, e.copy(documentUri = moved.toString(), parentDocId = wrapperId), path, now)
            }.getOrNull()
            if (item == null) {
                failed.add(e)
            } else {
                trashed.add(item)
                if (e.color != null) cleared.getOrPut(e.parentDocId) { HashMap() }[e.name] = null
                if (e.abstractText.isNotBlank() || e.keywords.isNotEmpty()) clearedMeta.getOrPut(e.parentDocId) { HashMap() }[e.name] = null
            }
        }
        for ((parent, changes) in cleared) setItemColors(treeUri, parent, changes)
        for ((parent, changes) in clearedMeta) setNoteMetadataChanges(treeUri, parent, changes)
        refreshTrashCount(treeUri)
        return trashed to failed
    }

    /** What waits in Trash, newest first. A wrapper whose item has gone is cleared away. IO. */
    fun listTrash(treeUri: String): List<TrashItem> {
        val tree = android.net.Uri.parse(treeUri)
        val trash = trashDir(treeUri, create = false) ?: run { trashCount = 0; return emptyList() }
        val out = ArrayList<TrashItem>()
        for ((wrapperId, wrapperName, isDir) in childRows(tree, trash)) {
            if (!isDir) continue
            val children = childRows(tree, wrapperId)
            val info = children.firstOrNull { !it.third && it.second == TRASH_INFO }?.let { (id, _, _) ->
                runCatching {
                    appContext.contentResolver.openInputStream(android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id))
                        ?.use { org.json.JSONObject(it.readBytes().toString(Charsets.UTF_8)) }
                }.getOrNull()
            }
            val (itemId, itemName, itemIsDir) = children.firstOrNull { it.third || it.second != TRASH_INFO } ?: run {
                runCatching { android.provider.DocumentsContract.deleteDocument(appContext.contentResolver, android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, wrapperId)) }
                continue
            }
            val itemUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, itemId).toString()
            val stamp = stampOf(itemUri)
            val deleted = info?.optString("deleted")?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
                ?: wrapperName.substringBefore('-').toLongOrNull() ?: 0L
            val path = info?.optJSONArray("path")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).ifEmpty { null } } }.orEmpty()
            val trashKeywords = info?.optJSONArray("keywords")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).ifBlank { null } } }.orEmpty()
            val entry = BrowseEntry(
                name = itemName, documentUri = itemUri, isDir = itemIsDir,
                size = stamp?.size?.coerceAtLeast(0) ?: 0, modified = stamp?.modified?.coerceAtLeast(0) ?: 0,
                created = createdStore.get(documentKey(itemUri)) ?: 0, parentDocId = wrapperId,
                color = info?.optString("colour")?.let { Rgba.fromHex(it) },
                abstractText = info?.optString("abstract").orEmpty(),
                keywords = trashKeywords,
            )
            out.add(TrashItem(wrapperId, entry, path, deleted))
        }
        trashCount = out.size
        return out.sortedByDescending { it.deleted }
    }

    /** Recount Trash for the sidebar. IO. */
    fun refreshTrashCount(treeUri: String) {
        val trash = trashDir(treeUri, create = false)
        trashCount = if (trash == null) 0 else childRows(android.net.Uri.parse(treeUri), trash).count { it.third }
    }

    /**
     * Puts [item] back in the folder it came from, or in the top folder when that one is gone, under a free
     * name if its own is taken there, colour code and all. IO.
     */
    fun restoreTrash(treeUri: String, item: TrashItem): Boolean = runCatching {
        val tree = android.net.Uri.parse(treeUri)
        val resolver = appContext.contentResolver
        val rootId = browseRootDocId(treeUri)
        val dest = item.path.fold<String, String?>(rootId) { at, name -> at?.let { findChildDocId(tree, it, name, dir = true) } } ?: rootId
        var uri = android.net.Uri.parse(item.entry.documentUri)
        var name = item.entry.name
        val taken = childRows(tree, dest).mapTo(HashSet()) { it.second.lowercase() }
        if (name.lowercase() in taken) {
            name = freeName(name, taken, splitExtension = !item.entry.isDir)
            uri = android.provider.DocumentsContract.renameDocument(resolver, uri, name) ?: return@runCatching false
        }
        val moved = android.provider.DocumentsContract.moveDocument(
            resolver, uri, android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, item.wrapperDocId),
            android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, dest),
        ) ?: return@runCatching false
        onDocumentMoved(item.entry.documentUri, moved.toString(), name.takeIf { it != item.entry.name })
        item.entry.color?.let { setItemColor(treeUri, dest, name, it) }
        val restoredMeta = NoteMeta(item.entry.abstractText, item.entry.keywords)
        if (!restoredMeta.isEmpty) setNoteMetadata(treeUri, dest, name, restoredMeta)
        if (restoredMeta.isEmpty && item.entry.color == null) keywordIndex.invalidateWarm()
        runCatching { android.provider.DocumentsContract.deleteDocument(resolver, android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, item.wrapperDocId)) }
        refreshTrashCount(treeUri)
        true
    }.getOrDefault(false)

    /** "Name (2).pnote": [name] made free among [taken] (lowercased). */
    private fun freeName(name: String, taken: Set<String>, splitExtension: Boolean): String {
        val dot = if (splitExtension) name.lastIndexOf('.') else -1
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var n = 2
        var candidate = "$stem ($n)$ext"
        while (candidate.lowercase() in taken) candidate = "$stem (${++n})$ext"
        return candidate
    }

    /** Takes [items] back out of Trash, off the screen that trashed them, and has the explorer list again. */
    fun undoTrash(treeUri: String, items: List<TrashItem>) {
        autosaveScope.launch {
            withContext(Dispatchers.IO) { items.forEach { restoreTrash(treeUri, it) } }
            treeVersion++
        }
    }

    /** Deletes [item] for good. IO. */
    fun deleteTrash(treeUri: String, item: TrashItem, recount: Boolean = true): Boolean = runCatching {
        val wrapper = android.provider.DocumentsContract.buildDocumentUriUsingTree(android.net.Uri.parse(treeUri), item.wrapperDocId)
        val ok = android.provider.DocumentsContract.deleteDocument(appContext.contentResolver, wrapper)
        if (ok) purgeDeleted(item.entry.documentUri)
        if (recount) refreshTrashCount(treeUri)
        ok
    }.getOrDefault(false)

    /** Deletes everything in Trash for good; returns how many items went. IO. */
    fun emptyTrash(treeUri: String): Int {
        val gone = listTrash(treeUri).count { deleteTrash(treeUri, it, recount = false) }
        refreshTrashCount(treeUri)
        return gone
    }

    /** Deletes for good whatever has waited in Trash longer than [days]; nothing when Trash keeps things until emptied. IO. */
    fun purgeExpiredTrash(treeUri: String, days: Int) {
        if (days <= 0) { refreshTrashCount(treeUri); return }
        val cutoff = System.currentTimeMillis() - days * 86_400_000L
        listTrash(treeUri).filter { it.deleted in 1 until cutoff }.forEach { deleteTrash(treeUri, it, recount = false) }
        refreshTrashCount(treeUri)
    }

    /** Every note and canvas in [startDocId], and in its subfolders too when [recursive]. One query per folder; IO. */
    fun filesUnder(treeUri: String, startDocId: String, recursive: Boolean): TreeFiles {
        val tree = android.net.Uri.parse(treeUri)
        val files = ArrayList<BrowseEntry>()
        val names = HashMap<String, String>()
        queryDisplayName(android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, startDocId))?.let { names[startDocId] = it }
        val seen = HashSet<String>()
        val stack = ArrayDeque<String>().apply { addLast(startDocId) }
        while (stack.isNotEmpty()) {
            val docId = stack.removeLast()
            if (!seen.add(docId)) continue // guard against any cyclic SAF links
            for (e in browseChildren(treeUri, docId)) {
                if (!e.isDir) files.add(e)
                else if (recursive) {
                    val id = browseDocId(e.documentUri)
                    names[id] = e.name
                    stack.addLast(id)
                }
            }
        }
        return TreeFiles(files, names)
    }

    /**
     * The file an Obsidian [[link]] points at: [target] by name (a bare name also matches "name.md"), nearest the
     * top folder first, since links name files, not paths. Null when nothing matches. IO.
     */
    fun findLinkedFile(treeUri: String, target: String): BrowseEntry? {
        val base = target.substringAfterLast('/').trim().lowercase()
        if (base.isEmpty()) return null
        val wanted = setOf(base, "$base.md")
        val seen = HashSet<String>()
        val queue = ArrayDeque<String>().apply { addLast(browseRootDocId(treeUri)) }
        while (queue.isNotEmpty()) {
            val docId = queue.removeFirst()
            if (!seen.add(docId)) continue
            val children = browseChildren(treeUri, docId)
            children.firstOrNull { !it.isDir && it.name.lowercase() in wanted }?.let { return it }
            children.filter { it.isDir }.forEach { queue.addLast(browseDocId(it.documentUri)) }
        }
        return null
    }

    /** Whether two uris name the same document, however each was reached. */
    fun isSameDocument(a: String, b: String): Boolean = documentKey(a) == documentKey(b)

    /** Whether [childUri] is [parentUri] itself or a document beneath it (a deleted folder takes its
     *  whole subtree's tabs with it). Matches by document identity (authority + id), like detachIfOpen,
     *  not the raw URI string, so every URI form of the same file is covered. */
    fun isUnderDocument(childUri: String, parentUri: String): Boolean = runCatching {
        val child = android.net.Uri.parse(childUri)
        val parent = android.net.Uri.parse(parentUri)
        if (child.authority != parent.authority) return@runCatching isSameDocument(childUri, parentUri)
        val childId = android.provider.DocumentsContract.getDocumentId(child) ?: return@runCatching false
        val parentId = android.provider.DocumentsContract.getDocumentId(parent) ?: return@runCatching false
        childId == parentId || childId.startsWith("$parentId/")
    }.getOrDefault(childUri == parentUri)

    /** Warm the backstage caches off-thread (after launch) so its first open paints instantly. */
    fun prewarmBackstage() {
        autosaveScope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    browseRoot?.let { root ->
                        browseRootName(root)
                        browseChildren(root, browseRootDocId(root))
                    }
                }
            }
        }
        prewarmLinkGraph()
        warmColorIndex()
    }

    /** For the launch placeholder: synchronously warm the first folder so the
     *  first Backstage paint already has names, vault gate and metadata. Used
     *  by MainActivity before the first real frame, so the user
     *  never sees a "Loading" flash or late metadata pop-in.
     *  Thumbnails are permissive and still load on demand. */
    suspend fun awaitInitialListing() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val root = browseRoot ?: return@withContext
            val docId = browseRootDocId(root)
            browseRootName(root)
            val children = browseChildren(root, docId)
            vaultHere(root, docId)
            // Warm metadata for the first page of documents so counts/badges
            // are already cached when Backstage's first frame paints.
            // Vault items are excluded (docMetaFor returns null for folders).
            for (e in children.take(60)) {
                if (!e.isDir && com.xnotes.core.util.DocumentKind.isDocument(e.name) && cachedMeta(e) == null) {
                    runCatching { docMetaFor(e) }
                }
            }
            // Warm folder counts for the first folders so the "N items" line
            // is already cached alongside the names.
            for (f in children.filter { it.isDir }.take(30)) {
                runCatching { folderItemCount(root, f) }
            }
        }
    }

    private var linkPrewarmJob: kotlinx.coroutines.Job? = null

    /**
     * Warm the link index in the background (list once, scan changed files only) so the first
     * Graph open paints its cached nodes and edges instantly and its silent rescan finds
     * nothing left to do. Single-flight: overlapping calls collapse into the running pass.
     */
    fun prewarmLinkGraph() {
        if (linkPrewarmJob?.isActive == true) return
        linkPrewarmJob = autosaveScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val root = browseRoot ?: return@runCatching
                    val listed = listGraphNotes() ?: return@runCatching
                    refreshLinkGraph(listed)
                }
            }
        }
    }

    // --- per-file actions in the explorer (operate on a stored note URI, not the open document) ---

    /** Streams a stored note's logical bytes to [out] (share-as-.pnote / save-a-copy), decrypting vault entries. */
    fun copyFileTo(srcUri: String, out: OutputStream) {
        openDocumentStream(srcUri)?.use { it.copyTo(out) }
    }

    /**
     * Loads the document at [srcUri] and writes it flattened to a PDF in [out] (share-as-PDF /
     * export). Dispatches on the stored file's kind, because a canvas is a different bundle read by a
     * different codec and flattened by a different exporter. The decision lives here rather than at
     * the call sites so neither of them can forget it and export a `.pcanva` as a paged note.
     */
    /** File-level TODOs attached to [uri]'s sidecar metadata (incomplete first, then by due date/priority). */
    fun attachedTodos(uri: String): List<com.xnotes.core.tasks.TaskRecord> {
        val fromDb = runCatching { com.xnotes.tasks.TaskStore.forNoteBlocking(uri) }.getOrDefault(emptyList())
        val list = fromDb.ifEmpty { readTaskTodos(uri).orEmpty() }
        return list.sortedWith(
            compareBy<com.xnotes.core.tasks.TaskRecord> { it.completed }
                .thenBy { it.dueAt ?: Long.MAX_VALUE }
                .thenBy { it.priority.rank },
        )
    }

    fun hasAttachedTodos(uri: String): Boolean = attachedTodos(uri).isNotEmpty()

    /** Markdown appendix for exports that include attached TODOs. */
    fun todoAppendixMarkdown(todos: List<com.xnotes.core.tasks.TaskRecord>): String {
        if (todos.isEmpty()) return ""
        val zone = java.time.ZoneId.systemDefault()
        val fmt = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        return buildString {
            append("\n\n## TODOs\n\n")
            for (t in todos) {
                append("- [").append(if (t.completed) "x" else " ").append("] ")
                append(t.title.ifBlank { "Untitled" })
                append(" (priority: ").append(t.priority.key)
                t.dueAt?.let { append(", due: ").append(fmt.format(java.time.Instant.ofEpochMilli(it).atZone(zone))) }
                if (t.tags.isNotEmpty()) append(", tags: ").append(t.tags.joinToString(", "))
                append(")")
                append('\n')
                if (t.bodyMarkdown.isNotBlank()) {
                    t.bodyMarkdown.lines().forEach { line -> append("  ").append(line).append('\n') }
                }
            }
        }
    }

    /** LaTeX appendix for exports that include attached TODOs. */
    fun todoAppendixLatex(todos: List<com.xnotes.core.tasks.TaskRecord>): String {
        if (todos.isEmpty()) return ""
        fun esc(raw: String): String = raw
            .replace("\\", "\\textbackslash{}")
            .replace("&", "\\&").replace("%", "\\%").replace("$", "\\$")
            .replace("#", "\\#").replace("_", "\\_").replace("{", "\\{").replace("}", "\\}")
        return buildString {
            append("\n\n\\section*{TODOs}\n\\begin{itemize}\n")
            for (t in todos) {
                append("\\item[").append(if (t.completed) "x" else " ").append("] ")
                append(esc(t.title.ifBlank { "Untitled" }))
                append(" \\textit{(").append(esc(t.priority.key)).append(")}")
                if (t.bodyMarkdown.isNotBlank()) append(": ").append(esc(t.bodyMarkdown.replace("\n", " ")))
                append('\n')
            }
            append("\\end{itemize}\n")
        }
    }

    /** Adds a `todos.json` metadata entry to an exported zip/bundle when the user chose to include TODOs. */
    private fun zipWithTodos(base: ByteArray, todos: List<com.xnotes.core.tasks.TaskRecord>): ByteArray {
        if (todos.isEmpty()) return base
        val json = org.json.JSONObject()
            .put("format", com.xnotes.core.tasks.TaskBackup.FORMAT + "-metadata")
            .put("version", 1)
            .put("tasks", org.json.JSONArray().apply { todos.forEach { put(it.toJson()) } })
            .toString(2)
            .toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { zos ->
            zos.setLevel(java.util.zip.Deflater.BEST_SPEED)
            java.util.zip.ZipInputStream(base.inputStream()).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (entry.name == "todos.json") continue
                    zos.putNextEntry(java.util.zip.ZipEntry(entry.name))
                    zis.copyTo(zos)
                    zos.closeEntry()
                }
            }
            zos.putNextEntry(java.util.zip.ZipEntry("todos.json"))
            zos.write(json)
            zos.closeEntry()
        }
        return out.toByteArray()
    }

    fun exportFileToPdf(
        srcUri: String,
        out: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
        withLinks: Boolean = false,
        includeTodos: Boolean = false,
    ) {
        val name = queryDisplayName(android.net.Uri.parse(srcUri)).orEmpty()
        val title = com.xnotes.core.util.Paths.stem(name)
        if (com.xnotes.core.util.DocumentKind.ofName(name) == com.xnotes.core.util.DocumentKind.CANVAS) {
            exportCanvasFileToPdf(srcUri, out, onProgress, isCancelled, title)
            return
        }
        val loaded = readXnote(srcUri) ?: return
        for (p in loaded.pages) p.items.removeAll { !loaded.layers.shows(it) }
        val expanded = if (withLinks) expandWithLinks(loaded) else null
        val doc = expanded?.document ?: loaded
        if (includeTodos) {
            val todos = attachedTodos(srcUri)
            if (todos.isNotEmpty()) {
                // Render the attached TODO metadata as a flow appendix at the end of the exported PDF.
                val md = todoAppendixMarkdown(todos).trimStart('\n')
                runCatching {
                    doc.flow.paragraphs.addAll(com.xnotes.core.text.MarkdownParser.parse(md, newTableDefaults.style, toolbarInk()))
                    val layout = themedFlowLayout(doc.flow)
                    fun frame() = layout.layout(
                        doc.flow,
                        doc.pages.map { com.xnotes.core.text.PageBox(it.sourceWidth, it.sourceHeight) },
                        doc.dpi,
                        firstPage = flowStart(doc),
                    )
                    var extra = frame().extraPagesNeeded
                    var passes = 0
                    while (extra > 0 && passes++ < 24) {
                        repeat(extra) {
                            val (w, h) = doc.blankPageSize(doc.pages.lastOrNull())
                            doc.pages.add(Page(w, h))
                        }
                        extra = frame().extraPagesNeeded
                    }
                }
            }
        }
        val src = doc.pdfFile?.let { com.xnotes.platform.PdfSource.create(it) }
        try {
            com.xnotes.platform.PdfExporter.export(
                appContext, doc, src, out,
                { exportPaper(doc, it) },
                { page, r -> paintExportRuling(doc, page, r) },
                onProgress, isCancelled,
                flow = flowExportHooks(doc),
                title = title.ifEmpty { doc.title },
                headingBookmarks = settings.prefs.pdfHeadingBookmarks,
            )
        } finally {
            src?.close()
            if (expanded != null) discardExpansion(expanded)
            discardWorkFile(loaded.pdfFile) // transient doc loaded just for export; drop its extracts
            deleteImageTemps(loaded)
        }
    }

    /**
     * Converts the note at [srcUri] to a plain-LaTeX `.tex` document in [out]: every page
     * is rendered as an image and read by the vision-model provider configured in Settings,
     * which returns body text, `$...$` inline maths and `\[...\]` display maths (drawings
     * are left out by the model). Blocks; call off the main thread. Throws with a
     * user-readable message on failure, so the caller can report it.
     */
    /**
     * User-facing reason a role's model cannot run right now, or null when it is configured.
     * Custom endpoints need their URL and model name; the key may be blank only where the server
     * needs none.
     */
    private fun llmConfigBlocker(model: LlmModel?, missingRoleRes: Int): String? {
        if (model == null) return appContext.getString(missingRoleRes)
        val provider = com.xnotes.platform.LatexAiProvider.ofId(model.provider)
        if (provider == com.xnotes.platform.LatexAiProvider.CUSTOM) {
            if (model.baseUrl.isBlank()) return appContext.getString(R.string.latex_ai_missing_endpoint)
            if (model.model.isBlank()) return appContext.getString(R.string.latex_ai_missing_model)
            return null
        }
        if (com.xnotes.platform.LatexAiConfig.needsApiKey(provider) &&
            com.xnotes.platform.LatexAiKeys.get(appContext, model.id).isBlank()) {
            return appContext.getString(R.string.latex_ai_missing_key)
        }
        return null
    }

    /** Blocker for handwritten-to-LaTeX/Markdown, which use the Reasoning default model. */
    fun aiExportBlocker(): String? = llmConfigBlocker(settings.prefs.reasoningLlmModel(), R.string.latex_ai_missing_reasoning_default)

    /** Blocker for "LLM to Abstract", which uses the Light default model. */
    fun llmAbstractBlocker(): String? = llmConfigBlocker(settings.prefs.lightLlmModel(), R.string.latex_ai_missing_light_default)

    /**
     * Model chosen by the user's background-task routing preference, falling back to the other
     * role's profile when the preferred role is missing or unusable (for example only Reasoning
     * was configured while the default background role is Light). This keeps background vision
     * tasks such as trace auto-tuning working across named-profile setups.
     */
    private fun backgroundLlmModel(): LlmModel? {
        val prefs = settings.prefs
        val reasoning = prefs.llmBackgroundModelRole == "reasoning"
        val preferred = if (reasoning) prefs.reasoningLlmModel() else prefs.lightLlmModel()
        val missing = if (reasoning) {
            R.string.latex_ai_missing_reasoning_default
        } else {
            R.string.latex_ai_missing_light_default
        }
        if (preferred != null && llmConfigBlocker(preferred, missing) == null) return preferred
        val other = if (reasoning) prefs.lightLlmModel() else prefs.reasoningLlmModel()
        val otherMissing = if (reasoning) {
            R.string.latex_ai_missing_light_default
        } else {
            R.string.latex_ai_missing_reasoning_default
        }
        if (other != null && other.id != preferred?.id && llmConfigBlocker(other, otherMissing) == null) return other
        return preferred
    }

    /** Blocker for lightweight background vision tasks such as trace auto-tuning. */
    fun backgroundVlmBlocker(): String? {
        val prefs = settings.prefs
        val missing = if (prefs.llmBackgroundModelRole == "reasoning") {
            R.string.latex_ai_missing_reasoning_default
        } else {
            R.string.latex_ai_missing_light_default
        }
        return llmConfigBlocker(backgroundLlmModel(), missing)
    }

    /** Build the bounded request config for [model] from the current optimization preferences. */
    private fun vlmConfigFor(model: LlmModel): com.xnotes.platform.LatexAiConfig {
        val p = settings.prefs
        return com.xnotes.platform.LatexAiConfig(
            provider = com.xnotes.platform.LatexAiProvider.ofId(model.provider),
            apiKey = com.xnotes.platform.LatexAiKeys.get(appContext, model.id),
            model = model.model,
            baseUrl = model.baseUrl,
            maxOutputTokens = p.llmMaxOutputTokens,
            maxImageDimPx = p.llmImageMaxDimPx,
            imageLowDetail = p.llmImageLowDetail,
            promptCache = p.llmPromptCaching,
        )
    }

    /**
     * The vision-model configuration for reasoning tasks ([aiExportBlocker]-gated calls,
     * including whole-note LaTeX and Markdown): the Reasoning default profile plus the user's
     * optimization limits. Call only when [aiExportBlocker] returns null.
     */
    fun vlmConfig(): com.xnotes.platform.LatexAiConfig {
        val prefs = settings.prefs
        return vlmConfigFor(prefs.reasoningLlmModel() ?: prefs.llmModels.firstOrNull() ?: LlmModel.DEFAULT)
    }

    /** The vision-model configuration for the Light default profile (LLM to Abstract). */
    fun lightVlmConfig(): com.xnotes.platform.LatexAiConfig {
        val prefs = settings.prefs
        return vlmConfigFor(prefs.lightLlmModel() ?: prefs.llmModels.firstOrNull() ?: LlmModel.DEFAULT)
    }

    /** The vision-model configuration for lightweight background tasks (trace auto-tuning). */
    fun backgroundVlmConfig(): com.xnotes.platform.LatexAiConfig {
        val prefs = settings.prefs
        return vlmConfigFor(backgroundLlmModel() ?: prefs.llmModels.firstOrNull() ?: LlmModel.DEFAULT)
    }

    /** User-facing reason the selected chat model cannot run right now, or null when configured. */
    fun chatModelBlocker(model: LlmModel?): String? =
        llmConfigBlocker(model, R.string.llm_chat_missing_model)

    /** Title of the open note/canvas, used to seed and contextualise chat names. */
    fun llmChatNoteTitle(): String = currentLlmTitle()

    /**
     * Ask the cheaper background model (when configured) or the selected chat model for a short
     * descriptive title from the chat's recent context and the open note's title. Blocks; call off
     * the main thread. Throws a user-readable error when no model can run.
     */
    fun generateLlmChatName(
        messages: List<com.xnotes.core.chat.LlmChatMessage>,
        currentName: String,
        noteTitle: String,
        selected: LlmModel?,
    ): String {
        val background = backgroundLlmModel()
        val model = if (background != null && backgroundVlmBlocker() == null) background else selected
        val blocker = chatModelBlocker(model)
        if (blocker != null) error(blocker)
        val chosen = model ?: error(appContext.getString(R.string.llm_chat_missing_model))
        val config = vlmConfigFor(chosen)
        val raw = com.xnotes.platform.VlmClient.chat(
            prompt = com.xnotes.core.chat.LlmChat.namePrompt(noteTitle, currentName, messages),
            images = emptyList(),
            pdf = null,
            config = config,
            maxTokens = config.effectiveOutputTokens(128),
            systemPrompt = com.xnotes.core.chat.LlmChat.NAMER_SYSTEM_PROMPT,
        )
        val fallback = com.xnotes.core.chat.LlmChat.cleanChatName(currentName).ifBlank { "Chat" }
        return com.xnotes.core.chat.LlmChat.parseGeneratedName(raw, fallback)
    }

    /**
     * Background-model helper for rolling chat summaries. Returns null when the background model
     * is not configured or the call fails, so the caller can fall back to a local summary.
     */
    fun summarizeLlmChat(
        previousSummary: String,
        messages: List<com.xnotes.core.chat.LlmChatMessage>,
    ): String? {
        if (!settings.prefs.llmRollingSummary || messages.isEmpty()) return null
        if (backgroundVlmBlocker() != null) return null
        return runCatching {
            val config = backgroundVlmConfig()
            val raw = com.xnotes.platform.VlmClient.chat(
                prompt = com.xnotes.core.chat.LlmChat.summaryPrompt(previousSummary, messages),
                images = emptyList(),
                pdf = null,
                config = config,
                maxTokens = config.effectiveOutputTokens(512),
                systemPrompt = com.xnotes.core.chat.LlmChat.SUMMARIZER_SYSTEM_PROMPT,
            )
            com.xnotes.core.chat.LlmChat.clampSummary(raw).takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    /**
     * The user's active paragraph/selection in the open note, or selected text items on the canvas,
     * for the "send active selection" optimisation. Bounded before leaving the editor.
     */
    fun llmActiveSelectionText(): String? {
        val cap = com.xnotes.core.chat.LlmChat.MAX_SELECTION_CHARS
        if (canvasOpen) {
            val selected = infinite.selection.items
                .mapNotNull { com.xnotes.core.text.NoteText.itemText(it) }
                .joinToString("\n")
                .trim()
            return selected.takeIf { it.isNotEmpty() }?.take(cap)
        }
        flowMathSelectionText()?.trim()?.takeIf { it.isNotEmpty() }?.let { return it.take(cap) }
        if (flowText.active) {
            val para = liveFlow.paragraphs.getOrNull(flowText.selection.normalized().start.para)
            para?.plainText()?.trim()?.takeIf { it.isNotEmpty() }?.let { return it.take(cap) }
        }
        editingField?.text?.trim()?.takeIf { it.isNotEmpty() }?.let { return it.take(cap) }
        controller.activeTextItem()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let { return it.take(cap) }
        controller.singleSelectedText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let { return it.take(cap) }
        return null
    }

    private data class ChatAttachments(
        val images: List<ByteArray>,
        val pdf: ByteArray?,
        val extractedPages: List<String>,
    )

    /**
     * Everything a chat turn needs from the tab it was asked in. Captured on the main thread at
     * send time so the reply keeps using that note/canvas even if the user switches tabs while the
     * request is still running in the background.
     */
    class LlmChatSource internal constructor(
        val canvas: Boolean,
        val document: Document?,
        val canvasDocument: com.xnotes.core.infinite.InfiniteDocument?,
        val noteId: String,
        val title: String,
        val activeSelection: String?,
        val pageCount: Int,
        val pdfFile: java.io.File?,
    ) {
        fun text(): String =
            if (canvas) canvasDocument?.let { com.xnotes.core.text.NoteText.fromInfinite(it) }.orEmpty()
            else document?.let { com.xnotes.core.text.NoteText.fromDocument(it) }.orEmpty()
    }

    internal fun captureLlmChatSource(activeSelection: String?): LlmChatSource {
        if (canvasOpen) {
            val doc = infiniteOrNull?.document
            return LlmChatSource(
                canvas = true,
                document = null,
                canvasDocument = doc,
                noteId = doc?.path ?: "current",
                title = doc?.title.orEmpty(),
                activeSelection = activeSelection,
                pageCount = 0,
                pdfFile = null,
            )
        }
        val doc = state.document
        return LlmChatSource(
            canvas = false,
            document = doc,
            canvasDocument = null,
            noteId = doc.path ?: "current",
            title = doc.title,
            activeSelection = activeSelection,
            pageCount = doc.pages.size,
            pdfFile = holdChatPdf(doc.pdfFile),
        )
    }

    private fun currentLlmTitle(): String =
        if (canvasOpen) infinite.document.title else state.document.title

    private fun liveLlmChunks(source: LlmChatSource): List<com.xnotes.core.chat.LlmRag.NoteChunk> {
        val prefs = settings.prefs
        val text = source.text()
        if (text.isBlank()) return emptyList()
        return com.xnotes.core.chat.LlmRag.chunkNote(
            noteId = source.noteId,
            title = source.title,
            text = text,
            keywords = emptyList(),
            chunkSize = prefs.llmRagChunkSize,
            dims = com.xnotes.core.chat.LlmRag.EMBED_DIMS,
        )
    }

    /** Rebuild the local RAG row for one saved note (or drop it when embedding-on-save is off). */
    private fun indexLlmNote(
        uri: String,
        doc: Document,
        title: String,
        keywords: List<String>? = null,
        abstractText: String? = null,
    ) {
        if (openVaultId != null) return
        val prefs = settings.prefs
        if (!prefs.llmEmbedOnSave) {
            runCatching { llmRagIndex.removeNote(uri) }
            return
        }
        runCatching {
            llmRagIndex.replaceNote(
                uri = uri,
                title = com.xnotes.core.util.Paths.stem(title).ifBlank { title },
                keywords = keywords,
                abstractText = abstractText,
                text = com.xnotes.core.text.NoteText.fromDocument(doc),
                chunkSize = prefs.llmRagChunkSize,
            )
        }
    }

    private fun indexLlmCanvas(uri: String, doc: com.xnotes.core.infinite.InfiniteDocument, title: String) {
        if (openVaultId != null) return
        val prefs = settings.prefs
        if (!prefs.llmEmbedOnSave) {
            runCatching { llmRagIndex.removeNote(uri) }
            return
        }
        runCatching {
            llmRagIndex.replaceNote(
                uri = uri,
                title = com.xnotes.core.util.Paths.stem(title).ifBlank { title },
                keywords = null,
                abstractText = null,
                text = com.xnotes.core.text.NoteText.fromInfinite(doc),
                chunkSize = prefs.llmRagChunkSize,
            )
        }
    }

    /** One-time bounded backfill for notebooks saved before the RAG index existed. IO. */
    private fun ensureLlmIndexBackfilled() {
        if (llmIndexBackfillAttempted) return
        val prefs = settings.prefs
        if (openVaultId != null || !prefs.llmEmbedOnSave) return
        if (!llmRagIndex.isEmpty()) return
        val root = browseRoot ?: return
        llmIndexBackfillAttempted = true
        val listed = runCatching { listNoteFiles(root) }.getOrNull() ?: return
        val deadline = System.currentTimeMillis() + 20_000L
        for (entry in listed) {
            if (System.currentTimeMillis() > deadline) break
            if (com.xnotes.core.util.DocumentKind.ofName(entry.name) != com.xnotes.core.util.DocumentKind.NOTE) continue
            if (runCatching { isVaultUri(entry.documentUri) }.getOrDefault(false)) continue
            val doc = runCatching { readXnote(entry.documentUri) }.getOrNull() ?: continue
            indexLlmNote(
                uri = entry.documentUri,
                doc = doc,
                title = com.xnotes.core.util.DocumentKind.stripSuffix(entry.name),
                keywords = entry.keywords.takeIf { it.isNotEmpty() },
                abstractText = entry.abstractText.takeIf { it.isNotBlank() },
            )
        }
    }

    /** Tool callback for lazy loading: read one note's plain text only when the model asks for it. */
    private fun readLlmNoteText(source: LlmChatSource, noteId: String): String {
        if (noteId.isBlank()) return "Missing note_id."
        val raw = if (noteId == source.noteId) {
            source.text()
        } else {
            if (runCatching { isVaultUri(noteId) }.getOrDefault(false)) {
                return "That note is inside an encrypted folder and is not indexed."
            }
            val doc = runCatching { readXnote(noteId) }.getOrNull()
            if (doc != null) com.xnotes.core.text.NoteText.fromDocument(doc)
            else runCatching { llmRagIndex.noteText(noteId) }.getOrNull().orEmpty()
        }
        if (raw.isBlank()) return "That note has no extractable text."
        val prefs = settings.prefs
        val text = if (prefs.llmTrimFormatting) {
            com.xnotes.core.text.LlmText.trimFormatting(raw)
        } else raw
        return text.take(12_000)
    }

    /**
     * Sends one chatbot turn for the open note/canvas using [model] and returns the model's raw
     * Markdown/LaTeX reply. Applies the configured token-saving optimisations: RAG retrieval,
     * lazy note tools, active selection, rolling summary, image extraction/cache, static prompt
     * caching and output caps. Call off the main thread. Throws a user-readable error.
     */
    fun generateLlmChatReply(
        source: LlmChatSource,
        prompt: String,
        history: List<com.xnotes.core.chat.LlmChatMessage>,
        summary: String,
        activeSelection: String?,
        model: LlmModel,
        pageIndices: List<Int>,
    ): String {
        val blocker = chatModelBlocker(model)
        if (blocker != null) error(blocker)
        if (prompt.isBlank()) error("empty prompt")
        val prefs = settings.prefs
        val config = vlmConfigFor(model)
        val valid = pageIndices.distinct().sorted().filter { it in 0 until source.pageCount }
        val attachments = buildChatAttachments(source, valid, config, prefs)
        val liveId = source.noteId
        val activeOnly = prefs.llmSendActiveSelection && !activeSelection.isNullOrBlank()
        // When an active paragraph/selection is being sent, do not also inject the current note's
        // other chunks: that is the point of the selection optimisation.
        val currentChunks = if (prefs.llmUseRag && !activeOnly) liveLlmChunks(source) else emptyList()
        val storedChunks = if (prefs.llmUseRag) {
            if (prefs.llmEmbedOnSave) ensureLlmIndexBackfilled()
            runCatching { llmRagIndex.allChunks() }.getOrDefault(emptyList()).filter { it.noteId != liveId }
        } else emptyList()
        val query = buildString {
            append(prompt)
            if (summary.isNotBlank()) append('\n').append(summary)
        }
        val retrieved = if (prefs.llmUseRag) {
            com.xnotes.core.chat.LlmRag.retrieve(query, storedChunks + currentChunks, prefs.llmRagTopK)
                .map { "${it.title}:\n${it.text}" }
        } else emptyList()
        val metadata = if (prefs.llmLazyNoteTools) {
            if (prefs.llmEmbedOnSave) ensureLlmIndexBackfilled()
            val stored = runCatching { llmRagIndex.metadata() }.getOrDefault(emptyList())
            val known = stored.firstOrNull { it.id == liveId }
            val current = com.xnotes.core.chat.LlmRag.NotePointer(
                id = liveId,
                title = source.title,
                keywords = known?.keywords.orEmpty(),
                modified = System.currentTimeMillis(),
                abstractText = known?.abstractText.orEmpty(),
            )
            val pointers = listOf(current) + stored.filter { it.id != liveId }
            com.xnotes.core.chat.LlmRag.metadataLines(pointers)
        } else emptyList()
        val context = com.xnotes.core.chat.PromptContext(
            summary = summary,
            activeSelection = activeSelection.orEmpty(),
            retrievedChunks = retrieved,
            noteMetadata = metadata,
            extractedPages = attachments.extractedPages,
            stripHistoryImages = prefs.llmStripHistoryImages,
        )
        val userPrompt = com.xnotes.core.chat.LlmChat.buildPrompt(
            history = history,
            prompt = prompt,
            window = prefs.llmChatWindow,
            rollingSummary = prefs.llmRollingSummary,
            trimFormatting = prefs.llmTrimFormatting,
            context = context,
        )
        val tools = buildList {
            if (prefs.llmLazyNoteTools) add(com.xnotes.platform.VlmClient.readNoteTool())
            addAll(MathStudioCatalog.vlmTools())
        }
        val mathSession = MathStudioToolSession()
        val handler: (String, org.json.JSONObject) -> String = { name, args ->
            if (name == "read_note") {
                readLlmNoteText(source, args.optString("note_id").ifBlank { args.optString("id") })
            } else if (name in com.xnotes.tasks.TaskApi.names) {
                val spec = MathStudioCatalog.find(name)
                if (spec == null) {
                    "Unknown tool: $name"
                } else if (!VlmPolicyBroker.authorize(settings.prefs, spec, args)) {
                    org.json.JSONObject()
                        .put("ok", false)
                        .put("denied", true)
                        .put("tool", name)
                        .put("error", "Denied by the user's secure VLM policy.")
                        .toString()
                } else {
                    runCatching {
                        val result = kotlinx.coroutines.runBlocking { com.xnotes.tasks.TaskApi.execute(name, args) }
                        (result ?: org.json.JSONObject().put("ok", false).put("error", "Unknown task tool")).toString().take(14_000)
                    }.getOrElse { failure ->
                        org.json.JSONObject()
                            .put("ok", false)
                            .put("tool", name)
                            .put("error", failure.message ?: failure.javaClass.simpleName)
                            .toString()
                    }
                }
            } else {
                val spec = MathStudioCatalog.find(name)
                if (spec == null) {
                    "Unknown tool: $name"
                } else if (!VlmPolicyBroker.authorize(settings.prefs, spec, args)) {
                    org.json.JSONObject()
                        .put("ok", false)
                        .put("denied", true)
                        .put("tool", name)
                        .put("error", "Denied by the user's secure VLM policy.")
                        .toString()
                } else {
                    runCatching {
                        kotlinx.coroutines.runBlocking { runMathStudioTool(name, args, mathSession) }.payload.toString().take(14_000)
                    }.getOrElse { failure ->
                        org.json.JSONObject()
                            .put("ok", false)
                            .put("tool", name)
                            .put("error", failure.message ?: failure.javaClass.simpleName)
                            .toString()
                    }
                }
            }
        }
        return try {
            com.xnotes.platform.VlmClient.chat(
                prompt = userPrompt,
                images = attachments.images,
                pdf = attachments.pdf,
                config = config,
                maxTokens = config.maxOutputTokens,
                systemPrompt = com.xnotes.core.chat.LlmChat.SYSTEM_PROMPT,
                tools = tools,
                toolHandler = handler,
            )
        } catch (failure: Throwable) {
            val message = failure.message.orEmpty().lowercase()
            val toolsUnsupported = tools.isNotEmpty() && listOf(
                "tool", "function", "schema", "unsupported", "not supported",
                "unknown name", "unknown field", "invalid",
            ).any { it in message }
            if (!toolsUnsupported) throw failure
            // A custom/older endpoint may reject tool definitions; keep the answer flow working
            // with the already bounded RAG/selection context instead of failing the chat.
            com.xnotes.platform.VlmClient.chat(
                prompt = userPrompt,
                images = attachments.images,
                pdf = attachments.pdf,
                config = config,
                maxTokens = config.maxOutputTokens,
                systemPrompt = com.xnotes.core.chat.LlmChat.SYSTEM_PROMPT,
            )
        }
    }

    /** Insert a graph/field/data image produced by a Math Studio VLM tool. */
    private fun insertMathStudioImage(bytes: ByteArray): Boolean {
        if (canvasOpen) return infinite.insertImage(bytes)
        val before = message
        insertImage(bytes)
        return message == before
    }

    /**
     * Execute one policy-approved Math Studio tool. By default a new descriptively named Math
     * Studio instance button is placed on the active note/canvas and all work is persisted in that
     * instance plus the note, exactly like user edits. Related calls in one request reuse the same
     * instance; explicit `instance_id` / `instance_name` arguments can target an existing button or
     * `note` for the note's main Math Studio. Python runs through the shared ComputeManager even
     * when Studio is closed.
     */
    private suspend fun runMathStudioTool(
        name: String,
        args: org.json.JSONObject,
        session: MathStudioToolSession = MathStudioToolSession(),
    ): MathStudioToolResult = withContext(Dispatchers.Main) {
        val spec = MathStudioCatalog.find(name)
            ?: return@withContext MathStudioToolResult(
                org.json.JSONObject().put("ok", false).put("error", "Unknown tool: $name"),
                false,
            )
        fun fail(message: String): MathStudioToolResult =
            MathStudioToolResult(org.json.JSONObject().put("ok", false).put("error", message), false)

        fun enrich(
            result: MathStudioToolResult,
            item: com.xnotes.core.model.MathStudioInstanceItem,
            created: Boolean,
        ): MathStudioToolResult {
            result.payload.put("instance_id", item.workspaceKey)
            result.payload.put("instance_name", item.name)
            if (created) result.payload.put("instance_created", true)
            return result
        }

        fun itemComputeKey(item: com.xnotes.core.model.MathStudioInstanceItem): String =
            "instance:" + (openDocumentUri ?: "unsaved") + ":" + item.workspaceKey

        fun buildContext(
            states: MathStudioStates,
            targetKey: String,
            targetTitle: String,
            initialTab: String,
            created: com.xnotes.core.model.MathStudioInstanceItem?,
        ): Pair<MathStudioApiContext, () -> String> {
            var tab = initialTab
            val callbacks = MathStudioCallbacks(
                insertImage = { bytes -> insertMathStudioImage(bytes) },
                insertMath = { latex -> if (canvasOpen) infinite.placeMathResult(latex) else placeMathResult(latex) },
                placePython = { output -> placePythonOutput(output) },
                placeMatrix = { value, fraction -> placeMatrixResult(value, fraction) },
                selectTab = { requested -> MathStudioToolRouting.tabOrNull(requested)?.let { tab = it } },
                createInstance = { _, _ -> created?.workspaceKey },
                listInstances = {
                    mathStudioInstances().map { item ->
                        MathStudioInstanceRef(item.workspaceKey, item.name, mathStudioTabOf(item.studioJson).orEmpty())
                    }
                },
            )
            val ctx = MathStudioApiContext(
                calculator = states.calculator,
                solver = states.solver,
                plot2d = states.plot2d,
                plot3d = states.plot3d,
                fields = states.fields,
                calculus = states.calculus,
                symbolic = states.symbolic,
                units = states.units,
                data = states.data,
                matrix = states.matrix,
                python = states.python,
                noteKey = targetKey,
                noteTitle = targetTitle,
                graphTheme = graphThemeFor(palette),
                tableStyle = newTableDefaults.style,
                callbacks = callbacks,
            )
            return ctx to { tab }
        }

        fun restoreStates(states: MathStudioStates, json: String?): String {
            val initial = mathStudioTabOf(json) ?: "CALCULATOR"
            if (!json.isNullOrBlank()) {
                MathStudioData.restore(
                    json, states.calculator, states.solver, states.plot2d, states.plot3d,
                    states.fields, states.calculus, states.symbolic, states.units,
                    states.data, states.matrix, states.python,
                )
            }
            return initial
        }

        fun captureStates(states: MathStudioStates, tab: String): String =
            MathStudioData.capture(
                tab, states.calculator, states.solver, states.plot2d, states.plot3d,
                states.fields, states.calculus, states.symbolic, states.units,
                states.data, states.matrix, states.python,
            )

        if (MathStudioToolRouting.isPure(name)) {
            val states = MathStudioStates()
            val noteKey = "note:" + (openDocumentUri ?: "doc-${System.identityHashCode(state.document)}")
            val (ctx, _) = buildContext(states, noteKey, openDocumentTitle, "CALCULATOR", null)
            return@withContext MathStudioApi.execute(name, args, ctx)
        }

        val instances = mathStudioInstances()
        val explicitId = MathStudioInstanceArgs.str(args, "instance_id", "workspace_id")
        val explicitName = MathStudioInstanceArgs.str(args, "instance_name", "instance_title")
        val createTool = name == "math_studio_create_instance"
        val autoCreate = MathStudioToolRouting.autoCreatesInstance(name)
        var targetNote = false
        var targetExisting: com.xnotes.core.model.MathStudioInstanceItem? = null
        var targetNewName: String? = null
        var explicitSelection = false
        var newTarget = false

        if (createTool) {
            val nm = MathStudioInstanceNaming.clean(MathStudioInstanceArgs.str(args, "name", "instance_name", "instance_title"))
                ?: return@withContext fail("Missing a descriptive name for the new Math Studio instance")
            val rawTab = MathStudioInstanceArgs.str(args, "tab")
            if (rawTab != null && MathStudioToolRouting.tabOrNull(rawTab) == null) {
                return@withContext fail("Unknown tab '$rawTab'")
            }
            targetNewName = nm
            explicitSelection = true
            newTarget = true
        } else if (explicitId != null) {
            if (MathStudioToolRouting.isNoteAlias(explicitId)) {
                targetNote = true
                explicitSelection = true
            } else {
                val found = instances.firstOrNull { it.workspaceKey == explicitId }
                    ?: return@withContext fail("Math Studio instance '$explicitId' was not found on this note/canvas")
                targetExisting = found
                explicitSelection = true
            }
        } else if (explicitName != null) {
            val found = instances.firstOrNull { it.name.trim().equals(explicitName, ignoreCase = true) }
            if (found != null) {
                targetExisting = found
                explicitSelection = true
            } else if (autoCreate) {
                targetNewName = MathStudioInstanceNaming.clean(explicitName) ?: explicitName
                explicitSelection = true
                newTarget = true
            } else {
                return@withContext fail("Math Studio instance '$explicitName' was not found on this note/canvas")
            }
        } else {
            val sessionItem = session.currentInstance?.takeIf { holdsMathInstance(it) }
            if (session.currentInstance != null && sessionItem == null) {
                session.currentInstance = null
                session.currentIsNote = false
            }
            when {
                autoCreate && sessionItem != null -> targetExisting = sessionItem
                autoCreate && session.currentIsNote -> targetNote = true
                autoCreate -> {
                    targetNewName = MathStudioInstanceNaming.defaultName(name, args, spec.title)
                    newTarget = true
                }
                sessionItem != null -> targetExisting = sessionItem
                else -> targetNote = true
            }
        }

        if (targetNote) {
            val noteKey = "note:" + (openDocumentUri ?: "doc-${System.identityHashCode(state.document)}")
            val live = MathStudioAutomation.current()?.takeIf { it.ownerKey == noteKey }
            if (live != null) {
                val result = live.execute(name, args)
                if (result.changed || name == "math_studio_open_tab") live.persist()
                if (explicitSelection) {
                    session.currentInstance = null
                    session.currentIsNote = true
                }
                return@withContext result
            }
            val states = MathStudioStates()
            val json = mathStudioJson()
            val initialTab = restoreStates(states, json)
            val (ctx, currentTab) = buildContext(states, noteKey, openDocumentTitle, initialTab, null)
            val result = MathStudioApi.execute(name, args, ctx)
            if (result.changed || currentTab() != initialTab) {
                storeMathStudioJson(captureStates(states, currentTab()))
            }
            if (name == "math_studio_open_tab") session.pendingTab = currentTab()
            if (explicitSelection) {
                session.currentInstance = null
                session.currentIsNote = true
            }
            return@withContext result
        }

        val existing = targetExisting
        if (existing != null) {
            if (!holdsMathInstance(existing)) {
                if (session.currentInstance === existing) session.currentInstance = null
                return@withContext fail("The Math Studio instance '${existing.name}' is no longer on this note/canvas")
            }
            session.currentInstance = existing
            session.currentIsNote = false
            val key = itemComputeKey(existing)
            val live = MathStudioAutomation.current()?.takeIf { it.ownerKey == key }
            if (live != null) {
                val result = live.execute(name, args)
                if (result.changed || name == "math_studio_open_tab") live.persist()
                return@withContext enrich(result, existing, false)
            }
            val states = MathStudioStates()
            val initialTab = restoreStates(states, existing.studioJson)
            val (ctx, currentTab) = buildContext(states, key, "${existing.name} · Python", initialTab, null)
            val result = MathStudioApi.execute(name, args, ctx)
            if (result.changed || currentTab() != initialTab) {
                storeMathInstanceJson(existing, captureStates(states, currentTab()))
            }
            return@withContext enrich(result, existing, false)
        }

        val nm = targetNewName?.let { MathStudioInstanceNaming.clean(it) }
            ?: MathStudioInstanceNaming.clean(MathStudioInstanceNaming.defaultName(name, args, spec.title))
            ?: "Math Studio Session"
        val paletteColors = com.xnotes.core.model.MathStudioInstanceItem.PALETTE
        val color = MathStudioInstanceNaming.colorIndex(args)?.let { paletteColors[it.coerceIn(paletteColors.indices)] }
            ?: paletteColors[instances.size % paletteColors.size]
        val item = insertMathInstance(name = nm, color = color, avoidOverlap = true)
            ?: return@withContext fail("Could not place a Math Studio instance button on the active note/canvas")
        val states = MathStudioStates()
        val initialTab = session.pendingTab ?: "CALCULATOR"
        val (ctx, currentTab) = buildContext(states, itemComputeKey(item), "${item.name} · Python", initialTab, item)
        val result = MathStudioApi.execute(name, args, ctx)
        storeMathInstanceJson(item, captureStates(states, currentTab()))
        session.currentInstance = item
        session.currentIsNote = false
        session.pendingTab = null
        enrich(result, item, newTarget)
    }

    /**
     * Builds this turn's page attachments. <=5 pages are images; >5 become one PDF. When
     * extraction-once is on, each page image is checked against the local text cache first and, on
     * first sight, converted by the cheap background vision model so future turns send text.
     */
    private fun buildChatAttachments(
        source: LlmChatSource,
        valid: List<Int>,
        config: com.xnotes.platform.LatexAiConfig,
        prefs: com.xnotes.settings.Preferences,
    ): ChatAttachments {
        if (source.canvas || valid.isEmpty()) return ChatAttachments(emptyList(), null, emptyList())
        if (com.xnotes.core.chat.LlmChat.attachmentsAsPdf(valid.size)) {
            val pdf = ByteArrayOutputStream().also { exportChatPagesToPdf(source, valid, it) }.toByteArray()
            return ChatAttachments(emptyList(), pdf, emptyList())
        }
        val pages = valid.mapNotNull { index ->
            chatPageImage(source, index, config.maxImageDimPx)?.let { index to it }
        }
        if (!prefs.llmExtractImagesOnce) {
            return ChatAttachments(pages.map { it.second }, null, emptyList())
        }
        val backgroundConfig = if (backgroundVlmBlocker() != null) null else backgroundVlmConfig()
        val owner = source.noteId
        val images = ArrayList<ByteArray>()
        val extracted = ArrayList<String>()
        for ((index, png) in pages) {
            val key = chatImageKey(png)
            val cached = runCatching { llmRagIndex.imageSummary(key) }.getOrNull()
            if (!cached.isNullOrBlank()) {
                extracted += "Page ${index + 1}:\n$cached"
                continue
            }
            if (backgroundConfig != null) {
                val summary = runCatching {
                    com.xnotes.platform.VlmClient.askRaw(
                        png,
                        com.xnotes.core.chat.LlmChat.IMAGE_EXTRACTION_PROMPT,
                        backgroundConfig,
                        maxTokens = 600,
                    )
                }.getOrNull()?.trim()?.takeIf { it.isNotBlank() }?.take(com.xnotes.core.chat.LlmChat.IMAGE_EXTRACTION_MAX_CHARS)
                if (summary != null) {
                    runCatching { llmRagIndex.putImageSummary(owner, index, key, summary) }
                    extracted += "Page ${index + 1}:\n$summary"
                    continue
                }
            }
            images += png
        }
        return ChatAttachments(images, null, extracted)
    }

    /** Content-addressed cache key for a page PNG so unchanged pages reuse extracted text. */
    private fun chatImageKey(png: ByteArray): String = runCatching {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(png)
        android.util.Base64.encodeToString(digest, android.util.Base64.NO_WRAP)
    }.getOrDefault(png.size.toString())

    /** A bounded PNG of page [index] from [source] for the chatbot's page-image attachment (no PDF wrapper). */
    private fun chatPageImage(source: LlmChatSource, index: Int, maxDim: Int): ByteArray? {
        val doc = source.document ?: return null
        if (doc !== state.document) return renderStoredNotePagePng(doc, index, maxDim)
        val page = doc.pages.getOrNull(index) ?: return null
        val cover = state.footprint(page)
        val longest = maxOf(cover.w, cover.h).coerceAtLeast(1.0)
        val width = (cover.w * (maxDim.coerceIn(256, 2048) / longest)).toInt().coerceAtLeast(1)
        val bmp = renderThumbnail(page, width, forExport = true) ?: return null
        return try {
            ByteArrayOutputStream().use { out ->
                if (!bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)) return null
                out.toByteArray()
            }
        } finally {
            bmp.recycle()
        }
    }

    /** PDF attachment for a chat turn, rendered from the source tab's document even after a tab switch. */
    private fun exportChatPagesToPdf(source: LlmChatSource, indices: List<Int>, out: OutputStream) {
        val doc = source.document ?: return
        if (!source.canvas) exportPagesToPdfFrom(doc, source.title, indices, out)
    }

    /**
     * Converts the note at [srcUri] to a plain-LaTeX `.tex` document in [out]: the whole note is
     * first written as a PDF, then every page is rendered as an image and read by the Reasoning
     * default vision model, which returns body text, `$...$` inline maths and `\[...\]` display
     * maths (drawings are left out by the model). Blocks; call off the main thread. Throws with a
     * user-readable message on failure, so the caller can report it.
     */
    fun exportFileToLatex(
        srcUri: String,
        out: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
        includeTodos: Boolean = false,
    ) = exportStoredNoteToMarkup(
        srcUri, out, com.xnotes.platform.VlmClient.VlmFormat.LATEX,
        appContext.getString(R.string.latex_export_empty),
        com.xnotes.core.text.VlmLatex::assembleDocument, onProgress, isCancelled, includeTodos,
    )

    /**
     * Converts the note at [srcUri] to a plain-Markdown `.md` document in [out]: the same
     * whole-document PDF and vision-model provider as [exportFileToLatex], but the model
     * returns headings, lists, tables and `$...$` / `\[...\]` maths instead of LaTeX.
     * Blocks; call off the main thread. Throws with a user-readable message on failure.
     */
    fun exportFileToMarkdown(
        srcUri: String,
        out: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
        includeTodos: Boolean = false,
    ) = exportStoredNoteToMarkup(
        srcUri, out, com.xnotes.platform.VlmClient.VlmFormat.MARKDOWN,
        appContext.getString(R.string.latex_export_empty),
        com.xnotes.core.text.VlmMarkdown::assembleDocument, onProgress, isCancelled, includeTodos,
    )

    /**
     * Shared file-to-markup export: reads the stored note, converts the whole note to PDF, has the
     * vision model convert each rendered page, and assembles [assemble] into [out]. [emptyMessage]
     * reports a conversion that read nothing. Throws [com.xnotes.format.DocumentCodec.WriteCancelled]
     * when [isCancelled] fires, so the caller's progress dialog can tell cancel apart.
     */
    private fun exportStoredNoteToMarkup(
        srcUri: String,
        out: OutputStream,
        format: com.xnotes.platform.VlmClient.VlmFormat,
        emptyMessage: String,
        assemble: (List<String>) -> String,
        onProgress: (Int, Int) -> Unit,
        isCancelled: () -> Boolean,
        includeTodos: Boolean = false,
    ) {
        val name = queryDisplayName(android.net.Uri.parse(srcUri)).orEmpty()
        if (com.xnotes.core.util.DocumentKind.ofName(name) == com.xnotes.core.util.DocumentKind.CANVAS) error("a canvas has no pages")
        val blocker = aiExportBlocker()
        if (blocker != null) error(blocker)
        val loaded = readXnote(srcUri) ?: error("note could not be read")
        val config = vlmConfig()
        val bodies = renderStoredNotePages(loaded, name, config, format, onProgress, isCancelled)
        var markup = assemble(bodies)
        if (markup.isBlank()) error(emptyMessage)
        if (includeTodos) {
            val todos = attachedTodos(srcUri)
            if (todos.isNotEmpty()) {
                markup += if (format == com.xnotes.platform.VlmClient.VlmFormat.MARKDOWN) todoAppendixMarkdown(todos) else todoAppendixLatex(todos)
            }
        }
        out.write(markup.toByteArray(Charsets.UTF_8))
    }

    /** Language the app UI is using, named in English for the model's output-language contract. */
    private fun interfaceLanguageForModel(): String {
        val locales = appContext.resources.configuration.locales
        val locale = if (locales.isEmpty) java.util.Locale.getDefault() else locales[0]
        val tag = locale.toLanguageTag()
        if (tag.isBlank() || tag == "und") return "English"
        val name = locale.getDisplayName(java.util.Locale.ENGLISH).ifBlank { tag }
        return "$name ($tag)"
    }

    /**
     * Generates editable metadata (abstract + keywords) for [srcUri] using the Light default
     * model. A whole book is not sent: at most [com.xnotes.core.text.VlmAbstract.MAX_SAMPLE_PAGES]
     * representative pages (opening pages plus middle/last where available) are rendered directly
     * (no whole-document PDF export) at a bounded resolution and sent together in one vision
     * request. The prompt asks for visible instructor/author names and specific topics in both the
     * abstract and keywords. The parsed result is one bounded [NoteMeta] the UI can let the user
     * edit before saving. Abstract and keywords are requested in the app interface language
     * regardless of note language. Blocks; call off the main thread.
     * Throws [com.xnotes.format.DocumentCodec.WriteCancelled] when cancelled, or a user-readable
     * message on failure.
     */
    fun generateNoteMeta(
        srcUri: String,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ): com.xnotes.core.model.NoteMeta {
        val name = queryDisplayName(android.net.Uri.parse(srcUri)).orEmpty()
        if (com.xnotes.core.util.DocumentKind.ofName(name) != com.xnotes.core.util.DocumentKind.NOTE) {
            error(appContext.getString(R.string.err_llm_abstract))
        }
        val blocker = llmAbstractBlocker()
        if (blocker != null) error(blocker)
        val loaded = readXnote(srcUri) ?: error("note could not be read")
        try {
            val config = lightVlmConfig()
            val trimFormatting = settings.prefs.llmTrimFormatting
            val outputLanguage = interfaceLanguageForModel()
            val sampled = com.xnotes.core.text.VlmAbstract.samplePages(loaded.pages.size)
            if (sampled.isEmpty()) error(appContext.getString(R.string.llm_abstract_empty))
            val maxDim = minOf(config.maxImageDimPx, com.xnotes.core.text.VlmAbstract.MAX_PAGE_DIM_PX)
            val images = ArrayList<ByteArray>(sampled.size)
            val sampledIndices = ArrayList<Int>(sampled.size)
            onProgress(0, sampled.size)
            for ((done, index) in sampled.withIndex()) {
                if (isCancelled()) throw com.xnotes.format.DocumentCodec.WriteCancelled()
                val png = runCatching { renderStoredNotePagePng(loaded, index, maxDim) }.getOrNull()
                if (png != null) {
                    images += png
                    sampledIndices += index
                }
                onProgress(done + 1, sampled.size)
            }
            if (images.isEmpty()) error(appContext.getString(R.string.llm_abstract_empty))
            val raw = com.xnotes.platform.VlmClient.chat(
                prompt = com.xnotes.core.text.VlmAbstract.promptFor(sampledIndices, loaded.pages.size, outputLanguage),
                images = images,
                pdf = null,
                config = config,
                maxTokens = com.xnotes.core.text.VlmAbstract.MAX_OUTPUT_TOKENS,
            )
            if (isCancelled()) throw com.xnotes.format.DocumentCodec.WriteCancelled()
            return com.xnotes.core.text.VlmAbstract.parsePage(raw, trimFormatting)?.toNoteMeta()
                ?: error(appContext.getString(R.string.llm_abstract_empty))
        } finally {
            discardWorkFile(loaded.pdfFile)
            deleteImageTemps(loaded)
        }
    }

    /** Renders one page of an already-read note directly to a bounded PNG for lightweight vision tasks. IO. */
    private fun renderStoredNotePagePng(
        doc: com.xnotes.core.model.Document,
        index: Int,
        maxDim: Int,
    ): ByteArray? {
        val page = doc.pages.getOrNull(index) ?: return null
        val cover = exportFootprint(doc, page)
        val longest = maxOf(cover.w, cover.h).coerceAtLeast(1.0)
        val scale = maxDim.coerceIn(256, 2048) / longest
        val w = (cover.w * scale).roundToInt().coerceAtLeast(1)
        val h = (cover.h * scale).roundToInt().coerceAtLeast(1)
        val bmp = paintDocPage(doc, index, w, h, scale, 0, com.xnotes.canvas.PdfPageFilter.NONE) ?: return null
        return try {
            java.io.ByteArrayOutputStream().use { out ->
                if (!bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)) null else out.toByteArray()
            }
        } finally {
            bmp.recycle()
        }
    }

    /**
     * Renders every page of the stored [doc] to PNG bytes and has the vision model convert each
     * one, in order. Reports PDF-rendering progress, then per-page conversion progress, through
     * [onProgress]. Blocks; call off the main thread.
     */
    private fun renderStoredNotePages(
        doc: com.xnotes.core.model.Document,
        name: String,
        config: com.xnotes.platform.LatexAiConfig,
        format: com.xnotes.platform.VlmClient.VlmFormat,
        onProgress: (Int, Int) -> Unit,
        isCancelled: () -> Boolean,
    ): List<String> {
        val bodies = ArrayList<String>()
        forStoredNotePdfPages(doc, name, config.maxImageDimPx, onProgress, isCancelled) { index, total, png ->
            bodies += if (png == null) "" else com.xnotes.platform.VlmClient.convertPage(png, index, total, config, format)
        }
        return bodies
    }

    /**
     * The shared whole-document pipeline for every vision-model feature: first export the entire
     * document to a temporary PDF, then render each page to a bounded PNG (long edge
     * [maxImageDimPx]) and hand it to [consume]. Cleans up temp PDFs and extracted work files even
     * on failure/cancel. Blocks; call off the main thread.
     */
    private fun forStoredNotePdfPages(
        doc: com.xnotes.core.model.Document,
        name: String,
        maxImageDimPx: Int,
        onProgress: (Int, Int) -> Unit,
        isCancelled: () -> Boolean,
        consume: (index: Int, total: Int, png: ByteArray?) -> Unit,
    ) {
        val dim = maxImageDimPx.coerceIn(256, 2048)
        val pdfTmp = java.io.File.createTempFile("note-vlm", ".pdf", appContext.cacheDir)
        try {
            java.io.FileOutputStream(pdfTmp).use { fos ->
                com.xnotes.platform.PdfExporter.export(
                    appContext, doc, doc.pdfFile?.let { com.xnotes.platform.PdfSource.create(it) }, fos,
                    { exportPaper(doc, it) },
                    { page, r -> paintExportRuling(doc, page, r) },
                    { done, total -> onProgress(done, (total * 2).coerceAtLeast(1)) },
                    isCancelled,
                    flow = flowExportHooks(doc),
                    title = com.xnotes.core.util.Paths.stem(name).ifEmpty { doc.title },
                    headingBookmarks = settings.prefs.pdfHeadingBookmarks,
                )
            }
            if (isCancelled()) throw com.xnotes.format.DocumentCodec.WriteCancelled()
            val src = com.xnotes.platform.PdfSource.create(pdfTmp) ?: error("note could not be read")
            try {
                val total = src.pageCount
                for (i in 0 until total) {
                    if (isCancelled()) throw com.xnotes.format.DocumentCodec.WriteCancelled()
                    val size = src.pageSizePoints(i)
                    if (size == null) {
                        consume(i, total, null)
                        onProgress(total + i + 1, total * 2)
                        continue
                    }
                    val (w, h) = com.xnotes.core.text.VlmLatex.rasterSize(size.first, size.second, dim)
                    val bmp = src.renderPage(i, w, h)?.bitmap ?: error("page ${i + 1} could not be read")
                    try {
                        val png = java.io.ByteArrayOutputStream().use { bos ->
                            if (!bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bos)) error("page ${i + 1} could not be rendered")
                            bos.toByteArray()
                        }
                        consume(i, total, png)
                    } finally {
                        bmp.recycle()
                    }
                    onProgress(total + i + 1, total * 2)
                }
            } finally {
                src.close()
            }
        } finally {
            pdfTmp.delete()
            discardWorkFile(doc.pdfFile)
            deleteImageTemps(doc)
        }
    }

    /**
     * Loads the note at [srcUri] and writes it as a Samsung Notes `.sdocx` bundle
     * in [out]. Canvases are not supported (a canvas has no pages to map onto
     * Samsung pages). IO — call off-thread.
     */
    fun exportFileToSdocx(
        srcUri: String,
        out: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
        withLinks: Boolean = false,
        includeTodos: Boolean = false,
    ) {
        val name = queryDisplayName(android.net.Uri.parse(srcUri)).orEmpty()
        if (com.xnotes.core.util.DocumentKind.ofName(name) == com.xnotes.core.util.DocumentKind.CANVAS) return
        val doc = readXnote(srcUri) ?: return
        for (p in doc.pages) p.items.removeAll { !doc.layers.shows(it) }
        val expanded = if (withLinks) expandWithLinks(doc) else null
        try {
            val final = expanded?.document ?: doc
            val total = final.pages.size.coerceAtLeast(1)
            if (isCancelled()) throw com.xnotes.format.DocumentCodec.WriteCancelled()
            onProgress(0, total)
            val todos = if (includeTodos) attachedTodos(srcUri) else emptyList()
            if (todos.isEmpty()) {
                com.xnotes.sdocx.SdocxExport.writeDocument(final, out)
            } else {
                val bos = ByteArrayOutputStream()
                com.xnotes.sdocx.SdocxExport.writeDocument(final, bos)
                out.write(zipWithTodos(bos.toByteArray(), todos))
            }
            onProgress(total, total)
        } finally {
            if (expanded != null) discardExpansion(expanded)
            discardWorkFile(doc.pdfFile)
            deleteImageTemps(doc)
        }
    }

    /**
     * Loads the note at [srcUri] and writes it as a `.pnote` bundle in [out]. With
     * [withLinks], linked pages are inlined below their link and the links rewired to
     * the appended same-file pages (a self-contained document). IO — call off-thread.
     */
    fun exportFileToXnote(
        srcUri: String,
        out: OutputStream,
        withLinks: Boolean = false,
        isCancelled: () -> Boolean = { false },
        includeTodos: Boolean = false,
    ) {
        val doc = readXnote(srcUri) ?: return
        for (p in doc.pages) p.items.removeAll { !doc.layers.shows(it) }
        val expanded = if (withLinks) expandWithLinks(doc) else null
        try {
            val todos = if (includeTodos) attachedTodos(srcUri) else emptyList()
            if (todos.isEmpty()) {
                codec.write(expanded?.document ?: doc, out, isCancelled = isCancelled)
            } else {
                val bos = ByteArrayOutputStream()
                codec.write(expanded?.document ?: doc, bos, isCancelled = isCancelled)
                out.write(zipWithTodos(bos.toByteArray(), todos))
            }
        } finally {
            if (expanded != null) discardExpansion(expanded)
            discardWorkFile(doc.pdfFile)
            deleteImageTemps(doc)
        }
    }

    /** One file the Graph screen can show: its SAF document URI and its label. */
    data class LinkGraphFile(val uri: String, val name: String)

    /** A note the Graph screen scans: its URI, label and last-modified time. */
    data class GraphNote(val uri: String, val name: String, val modified: Long)

    /** Everything the Graph screen draws: the files, their outgoing links, and whether the scan timed out partway. */
    data class LinkGraph(
        val files: List<LinkGraphFile>,
        val edges: Map<String, List<com.xnotes.platform.NoteLinkIndex.Edge>>,
        val partial: Boolean = false,
    )

    /**
     * Every note under the granted folder: URI, label and modification time, or null
     * when no folder is granted or the root cannot be listed (so callers never mistake
     * a failed listing for an empty folder and wipe the index). IO.
     */
    suspend fun listGraphNotes(): List<GraphNote>? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val root = browseRoot ?: return@withContext null
        val listed = listNoteFiles(root) ?: return@withContext null
        val out = ArrayList<GraphNote>(listed.size)
        for (e in listed) {
            kotlinx.coroutines.yield()
            out.add(
                GraphNote(
                    e.documentUri,
                    com.xnotes.core.util.DocumentKind.stripSuffix(e.name),
                    e.modified,
                ),
            )
        }
        out
    }

    /**
     * Re-read every listed file whose modification time moved (manifest only, no
     * images), trusting unchanged ones, and prune rows for files no longer listed.
     * Each file is isolated: an unreadable file is skipped, never aborting the scan.
     * Bounded by [ImportKind.SCAN_TIMEOUT_MS] overall — on timeout the indexed part so far is
     * returned with [LinkGraph.partial] set, instead of spinning forever. Suspends
     * on IO; honours cancellation.
     */
    suspend fun refreshLinkGraph(
        notes: List<GraphNote>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): LinkGraph = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
            kotlinx.coroutines.withTimeout(ImportKind.SCAN_TIMEOUT_MS) {
                for ((i, n) in notes.withIndex()) {
                    kotlinx.coroutines.yield()
                    onProgress(i, notes.size)
                    // Belt and braces: vault notes never enter the on-disk index, even if handed in directly.
                    if (isVaultUri(n.uri)) continue
                    noteLinkIndex.touchFile(n.uri, n.name)
                    if (noteLinkIndex.scanMtime(n.uri) == n.modified) continue
                    val doc = runCatching {
                        openDocumentStream(n.uri)?.use { codec.read(it, null, null) }
                    }.getOrNull()
                    if (doc != null) {
                        val links = com.xnotes.core.links.NoteLinkScan.of(doc)
                            .filterNot { runCatching { isVaultUri(it.targetUri) }.getOrDefault(false) }
                        noteLinkIndex.setLinks(n.uri, n.name, links)
                    }
                    noteLinkIndex.setScanMtime(n.uri, n.modified)
                }
                onProgress(notes.size, notes.size)
                noteLinkIndex.prune(notes.map { it.uri }.toSet())
                LinkGraph(notes.map { LinkGraphFile(it.uri, it.name) }, knownEdges(noteLinkIndex, notes.map { it.uri }.toSet()))
            }
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            val known = notes.map { it.uri }.toSet()
            LinkGraph(notes.map { LinkGraphFile(it.uri, it.name) }, knownEdges(noteLinkIndex, known), partial = true)
        }
    }

    /** Stored edges with both endpoints in [knownUris]: vault files (pre-existing rows) never reach the UI. */
    private fun knownEdges(
        index: com.xnotes.platform.NoteLinkIndex,
        knownUris: Set<String>,
    ): Map<String, List<com.xnotes.platform.NoteLinkIndex.Edge>> =
        index.allEdges().mapNotNull { (source, list) ->
            if (source !in knownUris) null
            else (source to list.filter { it.targetUri in knownUris }).takeIf { it.second.isNotEmpty() }
        }.toMap()


    /** Every note file under [treeUri], skipping dotfiles, the trash folder and encrypted
     *  folders (their names must never reach the on-disk link index). IO. */
    private fun listNoteFiles(treeUri: String): List<BrowseEntry>? {
        val out = ArrayList<BrowseEntry>()
        val trashId = runCatching { trashDir(treeUri, false) }.getOrNull()
        val rootId = runCatching { browseRootDocId(treeUri) }.getOrNull() ?: return null
        fun walk(parentDocId: String) {
            val children = runCatching { browseChildren(treeUri, parentDocId) }.getOrDefault(emptyList())
            for (e in children) {
                if (e.name.startsWith(".")) continue
                val id = runCatching { browseDocId(e.documentUri) }.getOrNull() ?: continue
                if (id == trashId) continue
                if (e.isDir) {
                    // Never descend into an encrypted folder: everything under it stays out of the index.
                    if (!isVaultRoot(treeUri, id)) walk(id)
                }
                else if (com.xnotes.core.util.DocumentKind.ofName(e.name) == com.xnotes.core.util.DocumentKind.NOTE) out.add(e)
            }
        }
        walk(rootId)
        return out
    }

    /**
     * The canvas half of [exportFileToPdf]: one page cut to the drawing. The paper is the canvas's own
     * colour where it set one, else the theme's, which is what the explorer tile and the live canvas
     * both show.
     */
    private fun exportCanvasFileToPdf(
        srcUri: String,
        out: OutputStream,
        onProgress: (Int, Int) -> Unit,
        isCancelled: () -> Boolean,
        title: String,
    ) {
        val doc = readXcanvas(srcUri) ?: return
        try {
            com.xnotes.platform.CanvasPdfExporter.export(
                appContext, doc, out,
                doc.background.paperColor ?: state.palette.paper,
                onProgress, isCancelled,
                title = title.ifEmpty { doc.title },
            )
        } finally {
            deleteCanvasImageTemps(doc) // transient doc loaded just for export; drop its extracts
        }
    }

    /**
     * Exports explorer picks under [treeUri] as PDFs into [dest], a file the user just created: a [lonePdf] as itself, else a
     * zip of every document the picks hold. A cancel, from the dialog or the caller's scope going away, discards [dest].
     */
    suspend fun exportPdfsAsync(treeUri: String, picked: List<BrowseEntry>, dest: String): com.xnotes.platform.PdfBatch.Result {
        val cancel = java.util.concurrent.atomic.AtomicBoolean(false)
        batchCancel = cancel
        batchExport = lonePdf(picked)?.let { com.xnotes.platform.PdfBatch.Progress(0, 1, it.name, 0, 0) }
            ?: com.xnotes.platform.PdfBatch.Progress.GATHERING
        try {
            return batchLock.withLock {
                withContext(Dispatchers.IO) {
                    val job = coroutineContext[kotlinx.coroutines.Job]
                    val stop = { cancel.get() || job?.isActive == false }
                    // Under the flag's lock, so a tick racing the dialog's Cancel can't bring the dialog back.
                    val batch = com.xnotes.platform.PdfBatch(batchDir, ::exportFileToPdf, stop) { p -> synchronized(cancel) { if (!cancel.get()) batchExport = p } }
                    val target = exportDestination(dest)
                    val lone = lonePdf(picked)
                    if (lone != null) {
                        batch.single(lone.documentUri, lone.name, target)
                    } else {
                        batch.zip(com.xnotes.core.util.ExportZip.plan(picked.map { exportNode(treeUri, it, stop) }), target)
                    }
                }
            }
        } finally {
            if (batchCancel === cancel) {
                batchCancel = null
                batchExport = null
            }
            // The scratch holds rendered pages — including decrypted vault pages — so overwrite it rather than merely unlinking it.
            com.xnotes.crypto.VaultCrypto.secureDeleteTree(batchDir)
        }
    }

    /** Stops the running batch export (the dialog's Cancel); it cleans up behind the dialog, which goes at once. */
    fun cancelBatchExport() {
        val cancel = batchCancel ?: run { batchExport = null; return }
        synchronized(cancel) {
            cancel.set(true)
            batchExport = null
        }
    }

    /** [e] as a batch export sees it: a folder carries everything under it, as the explorer lists it. IO. */
    private fun exportNode(treeUri: String, e: BrowseEntry, stop: () -> Boolean, seen: MutableSet<String> = HashSet()): com.xnotes.core.util.ExportZip.Node {
        val key = documentKey(e.documentUri)
        val children = if (e.isDir && seen.add(key) && !stop()) {
            runCatching { browseChildren(treeUri, browseDocId(e.documentUri)) }.getOrDefault(emptyList())
                .map { exportNode(treeUri, it, stop, seen) }
        } else {
            emptyList()
        }
        return com.xnotes.core.util.ExportZip.Node(e.name, key, e.documentUri, e.isDir, children)
    }

    /** The file a batch export was asked to fill; deleted when the export doesn't keep it, or at least emptied. IO. */
    private fun exportDestination(uri: String) = object : com.xnotes.platform.PdfBatch.Destination {
        private val u = android.net.Uri.parse(uri)
        private val resolver = appContext.contentResolver

        // The picker can hand back an existing file the user chose to overwrite; untouched, it stays as it was.
        private val existed = runCatching {
            resolver.query(u, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c -> c.moveToFirst() && c.getLong(0) > 0 }
        }.getOrNull() == true
        private var opened = false

        override fun open(): OutputStream {
            opened = true
            return resolver.openOutputStream(u) ?: throw java.io.FileNotFoundException(uri)
        }

        override fun discard() {
            if (existed && !opened) return
            val gone = runCatching { android.provider.DocumentsContract.deleteDocument(resolver, u) }.getOrDefault(false)
            if (!gone) runCatching { resolver.openOutputStream(u, "wt")?.close() }
        }
    }

    /**
     * Swap the paged document. [saveTabUi] is false when the caller just left a canvas
     * tab (its chrome is already saved): the stale paged buffer underneath must not
     * overwrite that tab's entry.
     */
    private fun replaceDocument(doc: Document, saveTabUi: Boolean = true) {
        forgetUntitledChat()
        AudioRecording.stopFor(this) // closing the note places its recording
        AudioPlayback.closeFor(this)
        saveViewState() // remember the outgoing folder note's view before switching away
        if (saveTabUi) saveTabUiState() // this tab's chrome, so the next tab starts with its own
        flowText.endSession() // flushes the typing burst so the autosave below carries it
        flushAutosave() // save the outgoing note if it was autosaving to the folder
        if (state.document.path != doc.path) rememberInactiveDocument()
        autosaveUri = null
        if (state.document.path != doc.path) releaseOpenPdf() // its export starts once that save has landed
        // File readouts belong to the outgoing note; a file-backed open re-sets them after the swap.
        state.lastOpenCompacted = doc.compactedOnLoad
        state.openFileBytes = -1L
        state.lastSaveBytes = -1L
        controller.commitTextEdit()
        controller.clearSelection()
        controller.resetGestureState() // drop the outgoing note's fling/elastic so it can't bleed in
        clearPageSelection()
        state.document = doc
        com.xnotes.share.companion.CompanionEditors.track(this, doc.path)
        rebuildPdfSource()
        adoptOpenPdf(doc) // outgoing note's PDF source is now closed; delete its temp file
        history.clear()
        state.invalidateAllCaches()
        state.relayout()
        installInitialView(doc.path) // this note's remembered view, or fit width — never the last note's
        restoreTabUiState(doc.path) // and this tab's chrome — never the last tab's
        refreshContent()
        view.requestRender()
        recoverRecordings(fromSession = false)
    }

    // --- tools & colour ---

    fun enterReader() {
        if (readerMode) return
        escape()
        controller.clearSelection()
        toolBeforeReader = tool
        selectTool(Tool.PAN)
        controller.readOnly = true
        readerMode = true
    }

    fun exitReader() {
        if (!readerMode) return
        readerMode = false
        controller.readOnly = false
        notePeek = null
        toolBeforeReader?.let { selectTool(it) }
        toolBeforeReader = null
    }

    fun selectTool(t: Tool) {
        toolConfigTick++
        // The markup tool marks a PDF's text: a note without one gets Pan, and the next with one gets it back.
        markupResting = t == Tool.MARKUP && !hasPdf
        val armed = if (markupResting) Tool.PAN else t
        controller.setTool(armed)
        tool = armed
        if (armed in Tool.SELECTIONS) lastSelection = armed
    }


    /** Run the action a two/three-finger tap or stylus double-tap is mapped to; "none" does nothing. */
    private fun dispatchTapGesture(action: String, at: Pt? = null) = when {
        action == "hide_tabs" -> {
            tabsVisible = !tabsVisible
            settings = settings.copy(tabsVisible = tabsVisible)
            tabs.toggleHidden()
        }
        action == "debug" -> if (canvasOpen) infinite.toggleDebug() else view.toggleDebug()
        // The pen's taps arrive here whichever surface is up; a canvas on top must not edit the note under it.
        canvasOpen -> infinite.dispatchTapGesture(action, at)
        readerMode -> Unit
        action == "tool_settings" -> togglePenMenu(at)
        action == "undo" -> undo()
        action == "redo" -> redo()
        action == "toggle_pan" -> toggleTool(Tool.PAN)
        action == "toggle_eraser" -> toggleTool(Tool.ERASER)
        action == "toggle_lasso" -> toggleTool(Tool.LASSO)
        action == "toggle_previous" -> toggleToPreviousTool()
        else -> Unit
    }

    /** Open the armed tool's settings at [at] (the pen, or mid-page for a gesture with no place), or close them. */
    private fun togglePenMenu(at: Pt?) {
        if (penMenu.at == null && penMenuTool == null) return
        penMenu.toggle(at ?: Pt(view.width / 2.0, view.height / 2.0))
    }

    /** Arm [target], or if it is already armed, return to the previous tool (no-op if none yet). */
    private fun toggleTool(target: Tool) {
        if (controller.tool == target) controller.previousTool?.let { selectTool(it) }
        else selectTool(target)
    }

    /** Switch to the single previous tool; no-op on a fresh launch with no previous tool. */
    private fun toggleToPreviousTool() {
        controller.previousTool?.let { selectTool(it) }
    }

    /** Show the light or the dark appearance's swatches; the armed slot stays, so the ink becomes its partner. */
    private fun useSwatchesFor(dark: Boolean) {
        if (dark == swatchesDark) return
        otherSwatches = toolbarColors.also { toolbarColors = otherSwatches }
        swatchesDark = dark
        controller.inkColor = toolbarInk()
        infiniteOrNull?.adoptSwatches(toolbarColors)
    }

    /** The factory swatches of the appearance in use, for filling a preset's tail. */
    private fun activeSwatchDefaults(): List<Rgba> = if (swatchesDark) InkPalette.dark else InkPalette.light

    /** The colour selected on the toolbar, which typed and pasted ==text== highlights in. */
    private fun toolbarInk(): Rgba = toolbarColors[activeColorIndex.coerceIn(0, toolbarColors.lastIndex)]

    /** Share future ink between panes without restyling their selected or edited content. */
    internal fun adoptSharedInk(source: ToolPopupHost, color: Rgba) {
        toolbarColors = source.hostToolbarColors
        toolbarColorCount = source.hostToolbarColorCount
        activeColorIndex = source.hostActiveColorIndex.coerceIn(0, toolbarColors.lastIndex)
        controller.inkColor = color
    }

    fun pickColor(index: Int) {
        toolConfigTick++
        activeColorIndex = index
        // pickInk also recolours the active text box (editing or selected), so the 5 toolbar
        // swatches double as the text colour control.
        controller.pickInk(toolbarColors[index.coerceIn(0, toolbarColors.lastIndex)])
        refreshTextBar()
    }

    /** Live swatch recolour while the picker is open: applies to the canvas but does *not* yet
     *  commit to recents (a spectrum drag fires this on every sample and would flood the list). */
    override fun setSwatchColor(index: Int, color: Rgba) {
        toolbarColors = toolbarColors.toMutableList().also { it[index] = color }
        pickColor(index)
    }

    /** Recolour a swatch from a fill row's picker without arming it; the ink follows when it is the active one. */
    override fun recolorSwatch(index: Int, color: Rgba) {
        if (index !in toolbarColors.indices) return
        toolbarColors = toolbarColors.toMutableList().also { it[index] = color }
        if (index == activeColorIndex) controller.inkColor = color
    }

    override val hostToolbarColorCount: Int get() = toolbarColorCount

    /** Commit the swatch's current colour to the recent-colours list — called once the picker closes. */
    override fun rememberSwatchColor(index: Int) {
        toolbarColors.getOrNull(index)?.let { settings = settings.rememberColor(it) }
    }

    // --- colour drop ---

    /** Selection bounds per page, captured when a thickness drag starts so it can restyle a selection. */
    private var dropSelection: Map<Int, Rect> = emptyMap()
    private var widthDropActive = false

    private fun captureDropSelection(): Map<Int, Rect> =
        controller.selectedByPage().mapNotNull { (page, items) ->
            val bounds = items.fold<CanvasItem, Rect?>(null) { acc, item ->
                val b = item.paintBounds(); acc?.union(b) ?: b
            } ?: return@mapNotNull null
            page to bounds
        }.toMap()

    private val colorDropper = ColorDropper(object : DropSurface {
        override fun beginDrop() {
            widthDropActive = false
            dropSelection = emptyMap()
            controller.escape()
        }

        override fun beginWidthDrop() {
            widthDropActive = true
            dropSelection = captureDropSelection()
        }

        override fun spotAt(view: Pt): DropSpot? {
            if (view.x < 0.0 || view.y < 0.0 || view.x >= state.viewportW || view.y >= state.viewportH) return null
            val content = state.viewportToContent(view)
            val pi = state.drawablePageRange().firstOrNull { state.pageRects.getOrNull(it)?.contains(content) == true } ?: return null
            val page = state.document.pages[pi]
            val grid = FillGrid.fitting(state.footprint(page), DROP_CELLS_PER_PX, DROP_CELL_BUDGET)
            return DropSpot(
                frame = pi,
                key = page,
                at = state.toPageSpace(pi, content),
                items = page.items.toList(),
                grid = grid,
                reach = DROP_REACH_DP * state.devicePxPerDp / state.zoom,
                smallHole = (dropSmallHolePx() / state.zoom * grid.scale).toInt(),
                selection = if (widthDropActive) dropSelection[pi] else null,
            )
        }

        override fun applyDrop(spot: DropSpot, action: DropAction, color: Rgba) = applyColorDrop(spot, action, color)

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
        val page = state.document.pages.getOrNull(frame) ?: return
        val pr = state.pageRects.getOrNull(frame) ?: return
        val o = state.origin()
        r.translate(o.x, o.y)
        r.scale(state.zoom, state.zoom)
        r.translate(pr.left, pr.top)
        state.applyPageTransform(r, page)
    }

    override fun isDropFrameInverted(frame: Int): Boolean =
        state.document.pages.getOrNull(frame)?.resolvedInvertColors(state.document) == true

    override fun dropDiscFrame(): Int = state.currentPageIndex()

    /** A closed bit this wide on screen, in px, fills along with the area round it. */
    private fun dropSmallHolePx(): Double = DROP_SMALL_HOLE_MM / 25.4 * appContext.resources.displayMetrics.xdpi

    /** Carry out a colour drop on page [spot]'s frame as one undo step, or say why nothing happened. */
    private fun applyColorDrop(spot: DropSpot, action: DropAction, color: Rgba) {
        val page = state.document.pages.getOrNull(spot.frame)?.takeIf { it === spot.key } ?: return
        fun onPage(item: CanvasItem) = page.items.any { it === item }
        val command: Command = when (action) {
            is DropAction.Recolour -> {
                val item = action.item.takeIf(::onPage) ?: return
                if (item is TextItem) {
                    val before = TextStyle.of(item)
                    RestyleText(item, before, before.copy(rgba = color))
                } else {
                    val before = DrawStyle.of(item) ?: return
                    RestyleItems(listOf(RestyleItems.Entry(item, before, before.copy(color = color))))
                }
            }
            is DropAction.FillShape -> RefillShapes(listOf(ColorDrop.refill(action.shape.takeIf(::onPage) ?: return, color)))
            is DropAction.Refill -> RefillShapes(listOf(ColorDrop.refill(action.fill.takeIf(::onPage) ?: return, color)))
            is DropAction.AddFill -> {
                val gone = action.replaced.filter(::onPage)
                val after = page.items.filter { item -> gone.none { it === item } }
                val at = action.above?.let { a -> after.indexOfFirst { it === a } + 1 }?.takeIf { it > 0 } ?: PageLayers.underText(after)
                val insert = InsertItem(page, action.fill, at)
                if (gone.isEmpty()) insert else CompositeCommand(listOf(EraseItems(gone.map { page to it }), insert))
            }
            DropAction.NotClosed -> {
                say(appContext.getString(R.string.colour_drop_not_closed))
                return
            }
            DropAction.None -> return
        }
        command.redo()
        history.push(command)
        afterHistory(state.document.pages, null, regions = touchedRegions(command))
    }

    /** Carry out a thickness drop on page [spot]'s frame as one undo step: restyle the line or the
     *  selection it lands on to [width]. Fills and markups are a colour's business and are ignored. */
    private fun doWidthDrop(spot: DropSpot, action: DropAction, width: Double) {
        val page = state.document.pages.getOrNull(spot.frame)?.takeIf { it === spot.key } ?: return
        fun onPage(item: CanvasItem) = page.items.any { it === item }
        val selected = controller.selectedByPage()[spot.frame].orEmpty().filter(::onPage)
        val onSelection = selected.isNotEmpty() && spot.selection?.outset(spot.reach)?.contains(spot.at) == true
        val entries = if (onSelection) {
            selected.mapNotNull { item -> DrawStyle.of(item)?.let { RestyleItems.Entry(item, it, it.copy(width = width)) } }
        } else when (action) {
            is DropAction.Recolour -> {
                val item = action.item.takeIf(::onPage) ?: return
                if (item is TextItem) return
                val before = DrawStyle.of(item) ?: return
                listOf(RestyleItems.Entry(item, before, before.copy(width = width)))
            }
            else -> return
        }
        if (entries.isEmpty()) return
        val command = RestyleItems(entries)
        command.redo()
        history.push(command)
        afterHistory(state.document.pages, null, regions = touchedRegions(command))
    }

    fun setShapeKind(kind: com.xnotes.core.shapes.ShapeKind) {
        toolConfigTick++
        shapeConfig = shapeConfig.choose(com.xnotes.core.shapes.ShapePresets.forKind(kind))
        controller.shapeConfig = shapeConfig
    }

    override fun updateShapeConfig(config: ShapeConfig) {
        toolConfigTick++
        shapeConfig = config
        controller.shapeConfig = config
    }

    /** The live config for a stroke tool (read by its config popup). */
    override fun toolConfig(tool: Tool): com.xnotes.core.tools.ToolConfig = controller.configFor(tool)

    override val hostPreferences: Preferences get() = preferences
    override fun updatePreferences(p: Preferences) = applyHomePreferences(p)

    override var snapHeldToShapes: Boolean
        get() = settings.prefs.detectShapes
        set(v) {
            // The canvas reports its own switch back here; once the prefs agree there is nothing left to do.
            if (v == settings.prefs.detectShapes) return
            settings = settings.copy(prefs = settings.prefs.copy(detectShapes = v))
            controller.detectShapes = v
            infiniteOrNull?.snapHeldToShapes = v
            settingsRepo.save(settings)
        }

    override val hostShapeConfig: ShapeConfig get() = shapeConfig
    override val hostFollowThickness: Boolean get() = followThickness
    override val hostFollowThicknessTools: Set<Tool> get() = followThicknessTools
    override val hostToolbarWidths: List<Double> get() = toolbarWidths
    override val hostToolbarColors: List<Rgba> get() = toolbarColors
    override val hostActiveColorIndex: Int get() = activeColorIndex
    override val hostRecentColors: List<Rgba> get() = recentColors
    override val hostHasPdf: Boolean get() = hasPdf
    override val hostPaperColor: Rgba
        get() {
            val page = currentPage ?: return state.palette.paper
            val paper = state.paperColor(page)
            // A PDF page shows its paper through the View menu's filter, an invert turning white dark.
            // With a page colour of its own, its white shows as that colour.
            val filter = if (page.pdfPage != null && state.effectivePageColor(page) == null) pdfPageFilter().pageMatrix else null
            return filter?.let { com.xnotes.canvas.PdfColorFilter.apply(it, paper) } ?: paper
        }
    override val hostZoom: Double get() = state.zoom
    override val hostZoomLocked: Boolean get() = zoomLocked
    override fun toggleHostZoomLock() = toggleZoomLock()
    override val hostIsPaged: Boolean get() = true

    override val hostHiddenShapes: Set<String> get() = settings.prefs.hiddenShapes

    override fun updateToolConfig(tool: Tool, config: com.xnotes.core.tools.ToolConfig) {
        toolConfigTick++
        controller.setToolConfig(tool, config.copy(rgba = controller.inkColor))
    }

    val recentColors: List<Rgba> get() = recentsWith(settings.recentColors, toolbarColors)

    // --- history ---

    fun undo() {
        flowText.flushBurst() // the open typing burst is the first thing Ctrl+Z takes back
        if (controller.isEditingLabel) controller.commitTextEdit() // and so is a label being typed
        val command = history.nextUndo
        val pagesBefore = state.document.pages.toList()
        // The snapshots + fan-out below exist only for a listening peer (companion sync);
        // without one they are pure main-thread cost, so undo stays O(touched).
        val syncing = isUndoSyncListening()
        val itemsBefore = if (syncing) pagesBefore.map { it.items.toList() } else emptyList()
        val markupsBefore = if (syncing) pagesBefore.map { it.markups.toList() } else emptyList()
        val viewed = viewedPage()
        val was = touchedRegions(command)
        history.undo()
        bakeMarkups(command)
        afterHistory(pagesBefore, viewed, regions = spanning(was, touchedRegions(command)), reshaped = command?.reshaped().orEmpty())
        if (syncing) emitUndoRedoSync(itemsBefore, markupsBefore, pagesBefore, command)
        reindexLinksIfNeeded(command)
        clearStaleMathInstanceTargets()
    }

    fun redo() {
        flowText.flushBurst()
        if (controller.isEditingLabel) controller.commitTextEdit()
        val command = history.nextRedo
        val pagesBefore = state.document.pages.toList()
        // As in undo: no listening peer, no snapshots and no fan-out.
        val syncing = isUndoSyncListening()
        val itemsBefore = if (syncing) pagesBefore.map { it.items.toList() } else emptyList()
        val markupsBefore = if (syncing) pagesBefore.map { it.markups.toList() } else emptyList()
        val viewed = viewedPage()
        val was = touchedRegions(command)
        history.redo()
        bakeMarkups(command)
        afterHistory(pagesBefore, viewed, regions = spanning(was, touchedRegions(command)), reshaped = command?.reshaped().orEmpty())
        if (syncing) emitUndoRedoSync(itemsBefore, markupsBefore, pagesBefore, command)
        reindexLinksIfNeeded(command)
        clearStaleMathInstanceTargets()
    }

    /**
     * Whether an undo/redo must fan out to a peer: true while a companion-sync session
     * holds any of the undo hooks. All of them are attached and cleared together by the
     * share layer, so a recording (or any offline editing) never pays the diff.
     */
    private fun isUndoSyncListening(): Boolean =
        controller.onStrokesReplaced != null || onHistoryStepSync != null ||
            onMarkupsChanged != null || onFileContentReplaced != null ||
            onPageInserted != null || onPageRemoved != null

    /**
     * Propagate an undo/redo to peers in real time via the existing op paths
     * (no new wire type): stroke diffs replay as erase+add replacements,
     * markup diffs as add/remove, page add/remove as page ops, and any other
     * item change (text/table/image/shape) falls back to a full-file push.
     * Remote applies bypass undo, so this is the only way an undo converges.
     */
    private fun emitUndoRedoSync(
        itemsBefore: List<List<CanvasItem>>,
        markupsBefore: List<List<com.xnotes.core.model.TextMarkup>>,
        pagesBefore: List<Page>,
        command: com.xnotes.core.history.Command?,
    ) {
        if (!isUndoSyncListening()) return // no peer: the diff below is pure cost
        val pagesNow = state.document.pages
        // Page add/remove (by identity): undo of AddPage/DeletePage, MovePages.
        if (pagesNow.size != pagesBefore.size || pagesNow != pagesBefore) {
            if (pagesNow.size < pagesBefore.size) {
                // Page(s) gone: find first missing index.
                for (i in pagesBefore.indices) {
                    if (i >= pagesNow.size || pagesNow[i] !== pagesBefore[i]) {
                        onPageRemoved?.invoke(i)
                        break
                    }
                }
            } else if (pagesNow.size > pagesBefore.size) {
                for (i in pagesNow.indices) {
                    if (i >= pagesBefore.size || pagesNow[i] !== pagesBefore[i]) {
                        val pg = pagesNow[i]
                        onPageInserted?.invoke(i, pg.width, pg.height)
                        break
                    }
                }
            } else {
                // Reorder only: peers converge via full push (order has no op).
                onFileContentReplaced?.invoke()
                return
            }
        }
        var pushedFile = false
        val common = minOf(pagesBefore.size, pagesNow.size)
        val replacements = ArrayList<com.xnotes.canvas.StrokeReplacement>()
        val addedMarkups = ArrayList<Pair<Int, com.xnotes.core.model.TextMarkup>>()
        val removedMarkupIds = ArrayList<Pair<Int, String>>()
        // Content items (text/table/image/audio) converge via granular uid-keyed
        // ops through onHistoryStepSync; strokes/markups/pages fan out below.
        // Anything else (shapes, tape, labels, sticky notes, groups) still
        // needs the full-file push.
        val contentHandled = try {
            if (command != null) onHistoryStepSync?.invoke(command) == true else false
        } catch (_: Exception) {
            false
        }
        if (!contentHandled) {
            try {
                val touched = command?.touched { null }
                if (touched != null && touched.any { it.second !is com.xnotes.core.model.Stroke }) pushedFile = true
            } catch (_: Exception) {
            }
        }
        for (pi in 0 until common) {
            val beforeItems = itemsBefore.getOrNull(pi) ?: emptyList()
            val afterItems = pagesNow[pi].items
            if (beforeItems !== afterItems) {
                // Fingerprint+config diff for strokes (catches moves/restyles that
                // mutate in place, where identity sets would miss). Non-stroke
                // changes fall back to pushFile (flagged above via command).
                val beforeStrokes = beforeItems.filterIsInstance<com.xnotes.core.model.Stroke>()
                val afterStrokes = afterItems.filterIsInstance<com.xnotes.core.model.Stroke>()
                val beforeKeys = HashMap<String, ArrayList<com.xnotes.core.model.Stroke>>()
                for (st in beforeStrokes) {
                    val k = try {
                        com.xnotes.core.stroke.StrokeFingerprint.of(st) + "|" + st.config.hashCode()
                    } catch (_: Exception) { "id:${System.identityHashCode(st)}" }
                    beforeKeys.getOrPut(k) { ArrayList() }.add(st)
                }
                val afterKeys = HashMap<String, ArrayList<com.xnotes.core.model.Stroke>>()
                for (st in afterStrokes) {
                    val k = try {
                        com.xnotes.core.stroke.StrokeFingerprint.of(st) + "|" + st.config.hashCode()
                    } catch (_: Exception) { "id:${System.identityHashCode(st)}" }
                    afterKeys.getOrPut(k) { ArrayList() }.add(st)
                }
                val removedStrokes = ArrayList<com.xnotes.core.model.Stroke>()
                val addedStrokes = ArrayList<com.xnotes.core.model.Stroke>()
                for ((k, lst) in beforeKeys) {
                    val have = afterKeys[k]?.size ?: 0
                    if (lst.size > have) repeat(lst.size - have) { removedStrokes.add(lst[0]) }
                }
                for ((k, lst) in afterKeys) {
                    val have = beforeKeys[k]?.size ?: 0
                    if (lst.size > have) repeat(lst.size - have) { addedStrokes.add(lst[0]) }
                }
                if (removedStrokes.isNotEmpty() || addedStrokes.isNotEmpty()) {
                    replacements += com.xnotes.canvas.StrokeReplacement(pi, removedStrokes, pi, addedStrokes)
                }
                // Non-stroke identity change also forces pushFile (text/table/image).
                val beforeNon = beforeItems.filter { it !is com.xnotes.core.model.Stroke }
                val afterNon = afterItems.filter { it !is com.xnotes.core.model.Stroke }
                if (beforeNon.size != afterNon.size || beforeNon.zip(afterNon).any { (a, b) -> a !== b }) {
                    pushedFile = true
                }
            }
            val beforeMk = markupsBefore.getOrNull(pi) ?: emptyList()
            val afterMk = pagesNow[pi].markups
            if (beforeMk != afterMk) {
                val beforeIds = beforeMk.map { it.id }.toSet()
                val afterIds = afterMk.map { it.id }.toSet()
                for (m in afterMk) if (m.id !in beforeIds) addedMarkups += pi to m
                // Recolor/retype reuses the id: treat a same-id content change as remove+add.
                for (m in beforeMk) {
                    if (m.id !in afterIds) removedMarkupIds += pi to m.id
                    else {
                        val now = afterMk.firstOrNull { it.id == m.id }
                        if (now !== m && now != null && (now.type != m.type || now.color != m.color || now.note != m.note || now.link != m.link)) {
                            removedMarkupIds += pi to m.id
                            addedMarkups += pi to now
                        }
                    }
                }
            }
        }
        if (replacements.isNotEmpty()) {
            controller.onStrokesReplaced?.invoke(replacements)
        }
        if (addedMarkups.isNotEmpty() || removedMarkupIds.isNotEmpty()) {
            onMarkupsChanged?.invoke(addedMarkups, removedMarkupIds)
        }
        if (pushedFile) onFileContentReplaced?.invoke()
    }

    /** Applies a markup edit (built, not yet applied) as one undo step. */
    fun applyMarkupEdit(command: Command) {
        command.redo()
        history.push(command)
        bakeMarkups(command)
        state.document.dirty = true
        refreshContent()
        view.requestRender()
        // Sync fresh local commits (undo/redo never pass through here).
        val added = ArrayList<Pair<Int, com.xnotes.core.model.TextMarkup>>()
        val removed = ArrayList<Pair<Int, String>>()
        collectMarkupDelta(command, added, removed)
        if (added.isNotEmpty() || removed.isNotEmpty()) {
            onMarkupsChanged?.invoke(added, removed)
        }
    }

    private fun collectMarkupDelta(
        command: Command,
        added: MutableList<Pair<Int, com.xnotes.core.model.TextMarkup>>,
        removed: MutableList<Pair<Int, String>>,
    ) {
        when (command) {
            is com.xnotes.core.history.AddMarkups -> {
                val page = state.document.pages.indexOf(command.page)
                if (page >= 0) for (m in command.markups) added += page to m
            }
            is com.xnotes.core.history.RemoveMarkup -> {
                val page = state.document.pages.indexOf(command.page)
                if (page >= 0) removed += page to command.markup.id
            }
            is com.xnotes.core.history.ReplaceMarkup -> {
                val page = state.document.pages.indexOf(command.page)
                if (page >= 0) {
                    removed += page to command.before.id
                    added += page to command.after
                }
            }
            is com.xnotes.core.history.CompositeCommand -> {
                for (c in command.commands) collectMarkupDelta(c, added, removed)
            }
            else -> Unit
        }
    }

    /** Paints afresh the backgrounds of the pages [command]'s markups lie on; the overlay shows new ones meanwhile. */
    private fun bakeMarkups(command: Command?) {
        val touched = command?.touchedMarkups().orEmpty()
        for (page in touched.map { it.first }.distinct()) {
            val now = page.markups
            val added = touched.filter { (p, m) -> p === page && now.any { it === m } }.map { it.second }
            state.rebakeBackground(page, added)
        }
    }

    /**
     * Where [command]'s items sit right now, page-local. Read on both sides of an undo/redo so an
     * item that moved, resized or reflowed is repaired where it was *and* where it landed; null
     * (the command can't say) asks for the old full repaint of every cached page.
     */
    private fun touchedRegions(command: Command?): List<Pair<Page, Rect>>? {
        if (command == null) return emptyList()
        return command.touched(itemPageLocator())?.map { (page, item) -> page to item.paintBounds() }
    }

    private fun spanning(
        before: List<Pair<Page, Rect>>?,
        after: List<Pair<Page, Rect>>?,
    ): List<Pair<Page, Rect>>? = if (before == null || after == null) null else before + after

    /**
     * Finds the page an item sits on, for commands that hold items but not pages. The index is built
     * on first use and only then: most commands carry their own page and never ask.
     */
    private fun itemPageLocator(): (CanvasItem) -> Page? {
        var index: HashMap<CanvasItem, Page>? = null
        return { item ->
            val built = index ?: HashMap<CanvasItem, Page>().also { map ->
                for (page in state.document.pages) for (it in page.items) map[it] = page
                index = map
            }
            built[item]
        }
    }

    private fun afterHistory(
        pagesBefore: List<Page>,
        viewed: Pair<Page, Rect>?,
        regions: List<Pair<Page, Rect>>?,
        reshaped: List<Page> = emptyList(),
    ) {
        controller.clearSelection()
        val pages = state.document.pages
        if (reshaped.isNotEmpty()) {
            for (page in reshaped) {
                state.invalidatePage(page)
                state.invalidateBackground(page)
            }
            state.invalidatePageGeometry()
            state.relayout()
            republishFlow(invalidate = true)
        }
        if (pages != pagesBefore) {
            state.relayout() // page add/remove/move shifts layout; page-keyed caches survive
            bookmarkVersion++ // bookmarks went with their pages
            // Only the order changed: the page in view stays put.
            if (pages.size == pagesBefore.size) viewed?.let { (page, was) -> state.keepPageInPlace(page, was) }
        }
        // The in-place repaint below reads the published flow snapshot: republish it first
        // so an undone/redone flow edit repaints at its post-history layout.
        republishFlowIfStale()
        // Repair the ink caches rather than dropping them — dropping blanked every visible page to
        // bare paper for a frame (the undo/redo flicker). Only the page commands change the page
        // list, so relayout (which re-renders the sharp viewport) is gated on that. A command that
        // named its regions repairs just those, here and now; one that couldn't hands every cached
        // page to the cache thread instead, because repainting them all inline is a stall long
        // enough to time out input on a dense note.
        if (regions == null) state.refreshAllInk() else state.repairInkRegions(regions)
        controller.dropTypingIfGone() // undo took the box being typed in off its page
        if (flowText.active) flowInput.reconcile() // undone/redone text must reach the IME mirror
        state.document.dirty = true
        state.clampScroll()
        refreshContent()
        view.requestRender()
    }

    // --- view ---

    private fun afterView() {
        refreshView()
        view.requestRender()
    }

    fun zoomIn() { state.zoomByStep(true); afterView() }
    fun zoomOut() { state.zoomByStep(false); afterView() }
    fun fitWidth() { state.fitWidth(); afterView() }
    fun fitHeight() { state.fitHeight(); afterView() }
    fun fitPage() { state.fitPage(); afterView() }
    fun setZoom(scale: Float) {
        if (zoomLocked) return
        state.setZoomAnchored(state.clearCenter(), scale.toDouble())
        afterView()
    }
    fun prevPage() { state.goToPage(state.prevPageIndex(state.currentPageIndex())); afterView() }
    fun nextPage() { state.goToPage(state.nextPageIndex(state.currentPageIndex())); afterView() }
    fun goToPage(index: Int) { state.goToPage(index); afterView() }

    override fun toggleZoomLock() {
        zoomLocked = !zoomLocked
        state.zoomLocked = zoomLocked
    }

    /** Saved zooms, ascending. Settings rather than note state, so every note offers the same ones. */
    val favoriteZooms: List<Float>
        get() { sharedFavoriteZooms.value; return settings.favoriteZooms }

    val showZoomBar: Boolean
        get() { prefsVersion; return preferences.showZoomBar }

    fun setShowZoomBar(on: Boolean) = applyHomePreferences(preferences.copy(showZoomBar = on))

    val automaticUpdates: Boolean
        get() { prefsVersion; return preferences.automaticUpdates }

    /** Auto-import of `.sdocx` files found under the browse root; Preferences switches it. */
    val autoImportSdocx: Boolean
        get() { prefsVersion; return preferences.autoImportSdocx }

    fun setAutomaticUpdates(on: Boolean) {
        if (on == preferences.automaticUpdates) return
        applyHomePreferences(preferences.copy(automaticUpdates = on))
        if (on) com.xnotes.platform.UpdateManager.maybeAutoCheck(appContext)
    }

    /** Save [zoom] if it is not saved yet, remove it if it is. */
    fun toggleFavoriteZoom(zoom: Float) {
        val next = settings.toggleFavoriteZoom(zoom).favoriteZooms
        settings = settings.copy(favoriteZooms = next)
        sharedFavoriteZooms.value = next
        saveSettingsSoon()
    }

    /** Saved tools, shared by every note and canvas. */
    val pencilcase: List<com.xnotes.core.tools.PencilcaseItem>
        get() { sharedPencilcase.value; return settings.pencilcase }

    val showPencilcase: Boolean
        get() { prefsVersion; return preferences.showPencilcase }

    fun setShowPencilcase(on: Boolean) = applyHomePreferences(preferences.copy(showPencilcase = on))

    val pencilcaseWidthMark: String
        get() { prefsVersion; return preferences.pencilcaseWidthMark }

    fun setPencilcaseWidthMark(mark: String) = applyHomePreferences(preferences.copy(pencilcaseWidthMark = mark))

    fun clearPencilcase() = setPencilcase(emptyList())

    /** Save [item] at the end of the pencilcase; one already in it is not saved twice. */
    fun addToPencilcase(item: com.xnotes.core.tools.PencilcaseItem) {
        if (pencilcase.none { it.copy(name = null) == item }) setPencilcase(pencilcase + item)
    }

    fun removeFromPencilcase(item: com.xnotes.core.tools.PencilcaseItem) = setPencilcase(pencilcase - item)

    fun renamePencilcaseItem(index: Int, name: String?) =
        setPencilcase(pencilcase.toMutableList().also { it[index] = it[index].copy(name = name) })

    fun updatePencilcaseItem(index: Int, item: com.xnotes.core.tools.PencilcaseItem) =
        setPencilcase(pencilcase.toMutableList().also { it[index] = item })

    fun movePencilcaseItem(from: Int, to: Int) = setPencilcase(pencilcase.toMutableList().apply { add(to, removeAt(from)) })

    private fun setPencilcase(list: List<com.xnotes.core.tools.PencilcaseItem>) {
        settings = settings.copy(pencilcase = list)
        sharedPencilcase.value = list
        saveSettingsSoon()
    }


    /** [pencilcaseSnapshot], read so the pencilcase redraws its selected item when the armed setup changes. */
    val pencilcaseArmed: com.xnotes.core.tools.PencilcaseItem?
        get() { toolConfigTick; activeColorIndex; toolbarColors; return pencilcaseSnapshot() }

    /** The armed tool as a pencilcase item, or null when it is not one the pencilcase holds. */
    fun pencilcaseSnapshot(): com.xnotes.core.tools.PencilcaseItem? = tool.takeIf { it in com.xnotes.core.tools.PencilcaseItem.TOOLS }
        ?.let { com.xnotes.core.tools.PencilcaseItem.of(
            it, controller.configFor(it), shapeConfig, controller.inkColor,
            com.xnotes.canvas.TableToolDefaults(tableToolCols, tableToolRows, tableToolLook, tableToolColor),
        ) }

    /** Arm [item]'s tool with its saved setup and ink; the ink goes through its swatch when one matches. */
    fun armPencilcase(item: com.xnotes.core.tools.PencilcaseItem) {
        toolConfigTick++
        selectTool(item.tool)
        if (item.tool == Tool.TABLE) {
            tableToolCols = item.table.cols
            tableToolRows = item.table.rows
            tableToolLook = item.table.look
            tableToolColor = item.color
            return
        }
        if (item.tool == Tool.SHAPE) updateShapeConfig(item.shape) else controller.setToolConfig(item.tool, item.config)
        if (item.tool == Tool.ERASER) return
        val swatch = toolbarColors.take(toolbarColorCount).indexOf(item.color)
        if (swatch >= 0) pickColor(swatch) else controller.inkColor = item.color
    }

    fun applyRemoteViewport(page: Int, zoom: Double, scrollX: Double, scrollY: Double) {
        if (!viewportLock) return
        applyingRemoteViewport = true
        state.goToPage(page)
        state.zoom = zoom
        state.scrollX = scrollX * zoom - state.clearCenter().x
        state.scrollY = scrollY * zoom - state.clearCenter().y
        // The remote view wins over the local fit magnets, and the paginated row clamp has to
        // run or a page that fits would be drawn left of centre.
        state.fitWidthActive = false
        state.fitHeightActive = false
        state.clampScroll()
        refreshView()
        view.requestRender()
        applyingRemoteViewport = false
    }

    fun sendViewportNow() {
        val uri = state.document.path ?: "" 
        if (uri.isEmpty()) return
        if (!com.xnotes.share.companion.CompanionEditors.editors().contains(this)) return
        val c = state.viewportToContent(state.clearCenter())
        CompanionService.sendViewport(uri, state.currentPageIndex(), state.zoom, c.x, c.y)
        lastViewportSent = "$uri|${state.currentPageIndex()}|${state.zoom}|${state.scrollX}|${state.scrollY}"
    }

    fun syncViewport() {
        if (!viewportLock || applyingRemoteViewport) return
        val uri = state.document.path ?: ""
        if (uri.isEmpty() || !com.xnotes.share.companion.CompanionEditors.editors().contains(this)) return
        val c = state.viewportToContent(state.clearCenter())
        CompanionService.sendViewport(uri, state.currentPageIndex(), state.zoom, c.x, c.y)
    }

    fun toggleRuler() {
        controller.toggleRuler()
        rulerVisible = controller.rulerVisible()
    }

    /** Show (or re-arm) the transient "lock zoom" hint after a pinch snaps to fit-to-width. */
    fun showZoomLockHint() { zoomLockHint += 1 }

    /** Dismiss the "lock zoom" hint when a pinch breaks past the fit-to-width magnet. */
    fun hideZoomLockHint() { zoomLockHintDismiss += 1 }

    fun toggleWand() {
        controller.toggleWand()
        wandEnabled = controller.wandEnabled()
    }

    override fun setAllTapePeeled(peeled: Boolean) = controller.setAllTapePeeled(peeled)

    // --- pages ---

    /** The page typed text starts on: past the cover, when the note has one. */
    private fun flowStart(doc: Document): Int = if (doc.pages.size > 1 && doc.pages[0].cover) 1 else 0

    /**
     * Insert a blank page at [index] (clamped into range), at the note's new page size or else the
     * size of the page at [refIndex]. Undoable; relayouts and refreshes. Returns the new page's
     * final index.
     */
    private fun insertBlankPageAt(index: Int, refIndex: Int, turned: Boolean = false): Int {
        val pages = state.document.pages
        val ref = pages.getOrNull(refIndex) ?: pages.getOrNull(index) ?: pages.lastOrNull()
        val (rw, rh) = state.document.blankPageSize(ref)
        val (w, h) = if (turned) rh to rw else rw to rh
        val at = index.coerceIn(0, pages.size)
        val page = Page(w, h)
        controller.clearSelection() // inserting shifts later page indices; drop any stale item selection
        history.push(AddPage(state.document, page, at).also { it.redo() })
        bookmarkVersion++
        state.document.dirty = true
        state.relayout()
        refreshContent()
        view.requestRender()
        onPageInserted?.invoke(at, w, h)
        return at
    }

    // --- the cover: always the first page, marked so, and only ever added, restyled or removed ---

    /** Whether the note starts with a cover. */
    val hasCover: Boolean get() = state.document.pages.firstOrNull()?.cover == true

    /** The cover's style, null without one. */
    val coverStyle: PageStyle? get() = state.document.pages.firstOrNull()?.takeIf { it.cover }?.style

    /** Whether the page in view is the cover. */
    val currentPageIsCover: Boolean get() = state.document.pages.getOrNull(state.currentPageIndex())?.cover == true

    /** The first page's size in mm, which a cover takes. */
    val firstPageMm: Pair<Double, Double>
        get() {
            val p = state.document.pages.firstOrNull() ?: return 210.0 to 297.0
            val k = 25.4 / state.document.dpi
            return p.width * k to p.height * k
        }

    /** Give the note a cover of [style], or restyle the one it has. Adding one is undoable like adding a page. */
    fun setCover(style: PageStyle) {
        val pages = state.document.pages
        TemplateLibrary.embed(state.document, style.template, imageDir)
        val current = pages.firstOrNull()?.takeIf { it.cover }
        if (current != null) {
            val prev = current.style
            if (prev == style) return
            current.style = style
            applyStyleChange(prev, style, listOf(current))
            return
        }
        val ref = pages.firstOrNull()
        val (w, h) = if (ref != null) ref.width to ref.height else PageSize.A4.pixels(Orientation.PORTRAIT, state.document.dpi)
        // The cover's design runs to the paper's edge, whatever margins the pages have.
        val page = Page(w, h, style = style, margins = PageMargins(0.0, 0.0, 0.0, 0.0)).also { it.cover = true }
        controller.clearSelection()
        history.push(AddPage(state.document, page, 0).also { it.redo() })
        afterPageEdit()
        goToPage(0)
        onFileContentReplaced?.invoke()
    }

    /** Take the cover away, as deleting its page would. */
    fun removeCover() {
        if (hasCover) deletePages(listOf(0))
    }

    /** Common tail for a side-panel page edit: re-layout, refresh the chrome, repaint. */
    private fun afterPageEdit() {
        controller.clearSelection()
        bookmarkVersion++
        state.document.dirty = true
        state.relayout()
        state.clampScroll()
        refreshContent()
        view.requestRender()
    }

    /**
     * Sync hook: fired for explicit local blank-page add/remove so the companion
     * bridge can submit matching ops. Remote page ops never fire these.
     */
    var onPageInserted: ((index: Int, width: Double, height: Double) -> Unit)? = null
    var onPageRemoved: ((index: Int) -> Unit)? = null

    /** Toolbar "Add page": insert a blank page right after the current one (sized from it) and go to it. */
    fun addPage() {
        val current = state.currentPageIndex()
        val at = insertBlankPageAt(current + 1, current)
        goToPage(at)
    }

    /**
     * Append a blank page at the very end — used by the pull-past-the-end gesture. Stays at the
     * current scroll position so the user is not yanked to the new page; they can scroll to it.
     */
    fun addPageAtEnd() {
        insertBlankPageAt(state.document.pages.size, state.document.pages.lastIndex)
    }

    fun deleteCurrentPage() {
        if (state.document.pages.size <= 1) {
            message = appContext.getString(R.string.err_keep_one_page)
            return
        }
        val index = state.currentPageIndex()
        val page = state.document.pages[index]
        history.push(DeletePage(state.document, page, index).also { it.redo() })
        bookmarkVersion++
        state.document.dirty = true
        state.invalidatePage(page)
        state.relayout()
        refreshContent()
        view.requestRender()
        onPageRemoved?.invoke(index)
    }

    // --- side-panel page operations (operate on explicit page indices) ---

    /** Insert a blank page right after [index] (sized from it, or its other orientation when [turned]) and reveal it. */
    fun insertPageAfter(index: Int, turned: Boolean = false) {
        goToPage(insertBlankPageAt(index + 1, index, turned))
    }

    /** A PDF joined onto the note's source: the source to keep, where its pages start in it, and their sizes. */
    private class JoinedPdf(val file: java.io.File, val first: Int, val sizes: FloatArray)

    /**
     * Insert the pages of the PDF at [uri] right after page [index], as one undoable step, behind
     * the import dialog. They join the note's source PDF, so the note still embeds a single PDF.
     */
    suspend fun insertPdfAfter(index: Int, uri: String) {
        val doc = state.document
        val base = doc.pdfFile
        val baseSource = pdfSource
        importCancelled.set(false)
        importing = true
        val joined = try {
            withContext(Dispatchers.IO) { joinPdf(uri, base, baseSource) }
        } finally {
            importing = false
        }
        if (joined == null || importCancelled.get() || state.document !== doc || doc.pdfFile != base) {
            joined?.file?.delete()
            if (joined == null && !importCancelled.get()) {
                val password = lastImportError == com.xnotes.platform.PdfOpenError.PASSWORD
                message = appContext.getString(if (password) R.string.err_pdf_password else R.string.err_insert_pdf)
            }
            return
        }
        doc.pdfFile = joined.file
        adoptOpenPdf(doc)
        rebuildPdfSource()
        val pages = com.xnotes.platform.PdfImporter.pages(joined.sizes, joined.first, doc.dpi, doc.pages.getOrNull(index))
        val at = (index + 1).coerceIn(0, doc.pages.size)
        val cmds = pages.mapIndexed { i, page -> AddPage(doc, page, at + i).also { it.redo() } }
        history.push(CompositeCommand(cmds))
        afterPageEdit()
        goToPage(at)
        onFileContentReplaced?.invoke()
    }

    /** Stage the PDF at [uri] and join it onto [base], the note's source, read by [baseSource]. IO. */
    private fun joinPdf(uri: String, base: java.io.File?, baseSource: com.xnotes.platform.PdfSource?): JoinedPdf? {
        lastImportError = null
        val staged = runCatching {
            appContext.contentResolver.openInputStream(android.net.Uri.parse(uri))?.let { stageImport(it) }
        }.getOrNull() ?: return null
        val extra = com.xnotes.platform.PdfSource.open(staged)
        val sizes = extra.allPageSizePoints()?.takeIf { it.isNotEmpty() }
        lastImportError = extra.openError
        val carries = sizes != null && extra.attachmentNames().any { com.xnotes.platform.PdfNote.isNote(it) }
        extra.close()
        if (sizes == null) {
            staged.delete()
            return null
        }
        // An xnotes PDF goes in as its pages: the note it carries would only ride along inside this one's source.
        if (carries) {
            val plain = java.io.File.createTempFile("plain", ".pdf", pdfDir)
            val stripped = runCatching { com.xnotes.platform.PdfNote.strip(staged, plain, exportMemory()) }.isSuccess
            if (stripped) plain.copyTo(staged, overwrite = true)
            plain.delete()
        }
        if (base == null) return JoinedPdf(staged, 0, sizes) // a plain note takes the PDF as it is
        try {
            return joinFile(staged, sizes, base, baseSource)
        } finally {
            staged.delete()
        }
    }

    /** Whether the page at [index] is wider than it is tall. */
    fun isLandscapePage(index: Int): Boolean = pageAt(index)?.let { it.width > it.height } == true

    /** Clear all of a page's items but keep the page (and its PDF/template background). Undoable. */
    fun erasePage(index: Int) {
        val page = pageAt(index) ?: return
        if (page.items.isEmpty()) { message = appContext.getString(R.string.page_already_empty); return }
        val removals = page.items.map { page to it }
        page.items.clear()
        history.push(EraseItems(removals))
        state.invalidatePage(page)
        afterPageEdit()
    }

    /**
     * Join [extra], whose pages measure [sizes], onto [base] as [baseSource] reads it, into a new
     * source file; with no [base], [extra] is copied to be the source. [extra] is left as it was.
     * Null when it failed or was cancelled. IO.
     */
    private fun joinFile(extra: java.io.File, sizes: FloatArray, base: java.io.File?, baseSource: com.xnotes.platform.PdfSource?): JoinedPdf? {
        val out = runCatching { java.io.File.createTempFile("source", ".pdf", pdfDir) }.getOrNull() ?: return null
        if (base == null) {
            if (runCatching { extra.copyTo(out, overwrite = true) }.isSuccess) return JoinedPdf(out, 0, sizes)
            out.delete()
            return null
        }
        val baseSizes = baseSource?.takeIf { it.file == base }?.allPageSizePoints()
        if (baseSizes != null && com.xnotes.platform.PdfJoin.append(appContext, base, extra, out, baseSizes, sizes) { importCancelled.get() }) {
            return JoinedPdf(out, baseSizes.size / 2, sizes)
        }
        out.delete()
        return null
    }

    /**
     * [cargo]'s own PDF of the PDF pages it shows, made from [source], its note's PDF, the first
     * time it is asked for. Null when it shows none or it could not be made. IO.
     */
    private fun cargoPdf(cargo: com.xnotes.core.model.PageCargo, source: java.io.File?): java.io.File? = synchronized(cargo) {
        cargo.pdf?.takeIf { it.exists() }?.let { return it }
        if (cargo.pdfIndices.isEmpty() || source == null) return null
        val out = runCatching { java.io.File.createTempFile("pages", ".pdf", pdfDir) }.getOrNull() ?: return null
        if (!com.xnotes.platform.PdfJoin.subset(appContext, source, cargo.pdfIndices, out)) {
            out.delete()
            return null
        }
        cargo.pdf = out
        out
    }

    /** Clear every item off the pages at [indices] but keep the pages and their backgrounds, as one undo step. */
    fun erasePages(indices: List<Int>) {
        val pages = indices.distinct().sorted().mapNotNull { pageAt(it) }
        val removals = pages.flatMap { page -> page.items.map { page to it } }
        if (removals.isEmpty()) {
            message = appContext.getString(if (pages.size > 1) R.string.pages_already_empty else R.string.page_already_empty)
            return
        }
        for (page in pages) {
            page.items.clear()
            state.invalidatePage(page)
        }
        history.push(EraseItems(removals))
        afterPageEdit()
    }

    /** Put copies of the pages at [indices] (note order) on the page clipboard, for a paste in any note. */
    fun copyPages(indices: List<Int>) = putPagesBy(indices, cut = false)

    /** Copy [indices] to the clipboard then delete them (kept ≥ 1 page). */
    fun cutPages(indices: List<Int>) {
        if (indices.isEmpty()) return
        if (indices.distinct().size >= state.document.pages.size) {
            message = appContext.getString(R.string.err_keep_one_page)
            return
        }
        putPagesBy(indices, cut = true)
        deletePages(indices)
    }

    private fun putPagesBy(indices: List<Int>, cut: Boolean) {
        val doc = state.document
        val cargo = com.xnotes.core.model.PageCargo.pack(doc, indices, textMeasurer)
        if (cargo.size == 0) return
        val pdf = doc.pdfFile?.takeIf { cargo.pdfIndices.isNotEmpty() }?.let { keepPdf(it) }
        PageClipboard.put(PageClipboard.Clip(cargo, java.lang.ref.WeakReference(doc), pdf, cut))
    }

    /** [file] under a second name in the PDF temp dir, else a copy, so it outlives its note; null when neither worked. */
    private fun keepPdf(file: java.io.File): java.io.File? {
        val to = runCatching { java.io.File.createTempFile("clip", ".pdf", pdfDir).also { it.delete() } }.getOrNull() ?: return null
        if (runCatching { android.system.Os.link(file.path, to.path) }.isSuccess) return to
        return runCatching { file.copyTo(to, overwrite = true) }.getOrNull() ?: run { to.delete(); null }
    }

    /**
     * Put fresh copies of the clipboard's pages right after [index], as one undo step, and reveal
     * the first. Back in their own note they paste as they were. In another note they keep their
     * look and bring their bookmarks, and PDF pages first join their PDF onto this note's, behind
     * the progress dialog.
     */
    fun pastePagesAfter(index: Int) {
        val clip = PageClipboard.clip ?: return
        val doc = state.document
        val cargo = clip.cargo
        when {
            clip.isFrom(doc) -> landPages(cargo.unpackHome(doc, textMeasurer), index, if (clip.cut) cargo.bookmarks else emptyList())
            cargo.pdfIndices.isEmpty() || clip.sourcePdf == null -> landPages(cargo.unpack(doc, null, textMeasurer), index, cargo.bookmarks)
            else -> autosaveScope.launch { pasteWithPdf(clip, index) }
        }
    }

    private suspend fun pasteWithPdf(clip: PageClipboard.Clip, index: Int) {
        val doc = state.document
        val base = doc.pdfFile
        val baseSource = pdfSource
        importCancelled.set(false)
        busyWith = R.string.pasting_pages
        importing = true
        PageClipboard.use(clip)
        val joined = try {
            withContext(Dispatchers.IO) {
                val extra = cargoPdf(clip.cargo, clip.sourcePdf) ?: return@withContext null
                val read = com.xnotes.platform.PdfSource.open(extra)
                val sizes = try { read.allPageSizePoints() } finally { read.close() } ?: return@withContext null
                joinFile(extra, sizes, base, baseSource)
            }
        } finally {
            importing = false
            busyWith = null
            PageClipboard.done(clip)
        }
        if (joined == null || importCancelled.get() || state.document !== doc || doc.pdfFile != base) {
            joined?.file?.delete()
            if (joined == null && !importCancelled.get()) message = appContext.getString(R.string.err_paste_pages)
            return
        }
        doc.pdfFile = joined.file
        adoptOpenPdf(doc)
        rebuildPdfSource()
        landPages(clip.cargo.unpack(doc, joined.first, textMeasurer), index, clip.cargo.bookmarks)
    }

    /** Put [pages] in after page [index] as one undo step, [marks] (bookmarks by place in [pages]) on them, and reveal the first. */
    private fun landPages(pages: List<Page>, index: Int, marks: List<Bookmark>) {
        if (pages.isEmpty()) return
        val doc = state.document
        var taken = doc.pages.flatMap { it.items }
        for (page in pages) {
            com.xnotes.core.model.Groups.refresh(page.items, taken)
            taken = taken + page.items
        }
        val firstAt = (index + 1).coerceIn(0, doc.pages.size)
        val cmds = pages.mapIndexed { n, page -> AddPage(doc, page, firstAt + n).also { it.redo() } }
        for (b in marks) doc.bookmarks.add(Bookmark(firstAt + b.page, b.label))
        history.push(CompositeCommand(cmds))
        afterPageEdit()
        goToPage(firstAt)
        // Shell only: pasted items are not mirrored in v1, but the page count
        // stays aligned so later stroke ops land on the right pages.
        for ((n, page) in pages.withIndex()) onPageInserted?.invoke(firstAt + n, page.width, page.height)
    }

    /**
     * Bake each of [pages] backed by [srcPdf], a PDF the current note does not share, into a background
     * image with its markups, and drop the [Page.pdfPage] link so the page stands alone. A page that
     * will not render just loses its background, leaving the copied items. IO.
     */
    private fun flattenForeignPdfPages(pages: List<Page>, srcPdf: java.io.File?) {
        val linked = pages.filter { it.pdfPage != null }
        if (linked.isEmpty()) return
        val src = srcPdf?.let { runCatching { com.xnotes.platform.PdfSource.create(it) }.getOrNull() }
        try {
            for (page in linked) {
                val pi = page.pdfPage ?: continue
                val markups = page.markups
                page.pdfPage = null
                page.markups = emptyList()
                if (src != null) bakePdfBackground(page, src, pi, markups)
            }
        } finally {
            src?.close()
        }
    }

    private fun bakePdfBackground(page: Page, src: com.xnotes.platform.PdfSource, pi: Int, markups: List<TextMarkup>) {
        val bg = runCatching {
            val w = page.width.toInt().coerceAtLeast(1)
            val h = page.height.toInt().coerceAtLeast(1)
            val surface = src.renderPage(pi, w, h, markups = markups) ?: return@runCatching null
            val bytes = java.io.ByteArrayOutputStream().use { out ->
                surface.bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
            surface.recycle()
            bytes
        }.getOrNull() ?: return
        val file = runCatching {
            java.io.File.createTempFile("pdfpg", null, imageDir).apply { writeBytes(bg) }
        }.getOrNull() ?: return
        val size = imageCodec.probeFile(file.path)
        if (size == null || size.width <= 0 || size.height <= 0) { file.delete(); return }
        val img = ImageItem(ImageData(file, size.width, size.height), Rect(0.0, 0.0, page.width, page.height)).also { it.paper = true }
        page.items.add(0, img) // behind the copied ink/items
    }

    /** What the progress dialog says while [importing] is not an import: a paste of pages, a note being made. */
    var busyWith by mutableStateOf<Int?>(null)
        private set

    /** Opens a stored note in this pane, guarded like a tap in the explorer; the screen around it installs it. */
    var openInPane: ((String) -> Unit)? = null

    /** A file this editor made: its uri and the name it got. */
    class MadeFile(val uri: String, val name: String)

    /**
     * Copy the pages at [indices] into a new note named [name], next to this one, or in the top
     * folder when this note lies outside it; with [move] they then leave this note, as one undo
     * step. This note stays open, and a message names the new one with a button to open it.
     */
    fun extractPages(indices: List<Int>, name: String, move: Boolean) {
        val root = browseRoot ?: run { message = appContext.getString(R.string.err_extract_pages); return }
        val doc = state.document
        val picked = indices.filter { it in doc.pages.indices }.distinct().sorted()
        if (picked.isEmpty()) return
        if (move && picked.size >= doc.pages.size) {
            message = appContext.getString(R.string.err_keep_one_page)
            return
        }
        val leaving = picked.map { doc.pages[it] }
        val cargo = com.xnotes.core.model.PageCargo.pack(doc, picked, textMeasurer)
        // A name of its own for the PDF, which a note switched away from meanwhile would delete.
        val sourcePdf = doc.pdfFile?.takeIf { cargo.pdfIndices.isNotEmpty() }?.let { keepPdf(it) }
        val parentId = currentUri?.takeIf { isUnderTree(it, root) }?.let { parentDocIdOf(it) } ?: browseRootDocId(root)
        autosaveScope.launch {
            importCancelled.set(false)
            busyWith = R.string.making_note
            importing = true
            val made = try {
                withContext(Dispatchers.IO) {
                    writeCargoNote(root, parentId, name, doc, cargo, sourcePdf)?.also { made ->
                        if (importCancelled.get()) {
                            runCatching { android.provider.DocumentsContract.deleteDocument(appContext.contentResolver, android.net.Uri.parse(made.uri)) }
                        }
                    }
                }
            } finally {
                importing = false
                busyWith = null
                sourcePdf?.delete()
                cargo.pdf?.delete()
            }
            if (importCancelled.get()) return@launch
            if (made == null) {
                message = appContext.getString(R.string.err_extract_pages)
                return@launch
            }
            if (move && state.document === doc) deletePages(leaving.map { p -> doc.pages.indexOfFirst { it === p } }.filter { it >= 0 })
            val folder = withContext(Dispatchers.IO) {
                queryDisplayName(android.provider.DocumentsContract.buildDocumentUriUsingTree(android.net.Uri.parse(root), parentId))
            } ?: ""
            say(
                appContext.getString(R.string.pages_now_in, com.xnotes.core.util.DocumentKind.stripSuffix(made.name), folder),
                appContext.getString(R.string.open) to { openInPane?.invoke(made.uri) },
            )
        }
    }

    /**
     * Write [cargo], pages from [from], as a new note named [rawName] under [parentId]: their pages,
     * PDF pages and bookmarks, no typed text, and [from]'s note-wide look for pages added later. IO.
     */
    private fun writeCargoNote(
        root: String, parentId: String, rawName: String, from: Document,
        cargo: com.xnotes.core.model.PageCargo, sourcePdf: java.io.File?,
    ): MadeFile? {
        val note = Document(dpi = cargo.dpi, created = System.currentTimeMillis())
        note.style = from.style
        note.margins = from.margins
        note.newPageSize = from.newPageSize
        from.style.template?.let { key ->
            from.templates[key]?.let { note.templates = note.templates + (key to it) }
            from.templatePackages[key]?.let { note.templatePackages = note.templatePackages + (key to it) }
        }
        (settings.newNoteFlow ?: factoryFlow).applyTo(note.flow)
        val pdf = cargoPdf(cargo, sourcePdf)
        if (cargo.pdfIndices.isNotEmpty() && pdf == null) return null
        note.pdfFile = pdf
        val pages = cargo.unpack(note, if (pdf != null) 0 else null, textMeasurer)
        if (cargo.cover) pages.firstOrNull()?.cover = true
        note.pages.addAll(pages)
        note.bookmarks.addAll(cargo.bookmarks.map { Bookmark(it.page, it.label) })
        val name = uniqueDocumentName(root, parentId, rawName, com.xnotes.core.util.DocumentKind.NOTE)
        val uri = createNoteFile(root, parentId, name) { codec.write(note, it) } ?: return null
        return MadeFile(uri, name)
    }

    /**
     * Merge the notes at [uris], in that order, into a new note named [rawName] beside the first:
     * the first note as it is, then each other's pages in their own look, its typed text starting on
     * its own first page. The notes picked stay as they were. Runs behind the progress dialog, which
     * can cancel it; [onDone] gets the new note, or null.
     */
    fun mergeNotes(uris: List<String>, rawName: String, onDone: (MadeFile?) -> Unit) {
        val root = browseRoot ?: return onDone(null)
        val parentId = parentDocIdOf(uris.first()) ?: browseRootDocId(root)
        autosaveScope.launch {
            importCancelled.set(false)
            busyWith = R.string.merging_notes
            importing = true
            val made = try {
                withContext(Dispatchers.IO) {
                    writeMergedNote(root, parentId, rawName, uris)?.also { made ->
                        if (importCancelled.get()) {
                            runCatching { android.provider.DocumentsContract.deleteDocument(appContext.contentResolver, android.net.Uri.parse(made.uri)) }
                        }
                    }
                }
            } finally {
                importing = false
                busyWith = null
            }
            if (importCancelled.get()) return@launch onDone(null)
            if (made == null) message = appContext.getString(R.string.err_merge_notes)
            else {
                // The merged note's view never reaches view_states.json from inside a vault.
                val sealed = cachedVaultId(root, parentId).let { (res, id) -> res == VaultResolution.RESOLVED && id != null }
                if (!sealed) viewStates.get(documentKey(uris.first()))?.let { v -> viewStates.put(documentKey(made.uri), v.zoom, v.scrollX, v.scrollY, v.overrides) }
            }
            onDone(made)
        }
    }

    /** [writeMergedNote]'s work, reading each note afresh and dropping its temp files after. IO. */
    private fun writeMergedNote(root: String, parentId: String, rawName: String, uris: List<String>): MadeFile? {
        val docs = ArrayList<Document>()
        val temps = ArrayList<java.io.File>()
        try {
            for (u in uris) {
                if (importCancelled.get()) return null
                val doc = runCatching { readXnote(u) }.getOrNull() ?: return null
                docs += doc
                doc.pdfFile?.let { temps += it }
            }
            val merged = docs.first()
            merged.path = null
            merged.displayName = null
            merged.created = System.currentTimeMillis()
            var pdf = merged.pdfFile
            var pdfPages = pdf?.let { pdfSizesOf(it) ?: return null }?.size?.div(2) ?: 0
            for (doc in docs.drop(1)) {
                if (importCancelled.get()) return null
                val cargo = com.xnotes.core.model.PageCargo.pack(doc, doc.pages.indices.toList(), textMeasurer)
                var base: Int? = null
                if (cargo.pdfIndices.isNotEmpty() && doc.pdfFile != null) {
                    val sub = cargoPdf(cargo, doc.pdfFile) ?: return null
                    temps += sub
                    val sizes = pdfSizesOf(sub) ?: return null
                    val current = pdf
                    if (current == null) {
                        pdf = sub
                    } else {
                        val out = runCatching { java.io.File.createTempFile("merge", ".pdf", pdfDir) }.getOrNull() ?: return null
                        temps += out
                        val baseSizes = pdfSizesOf(current) ?: return null
                        if (!com.xnotes.platform.PdfJoin.append(appContext, current, sub, out, baseSizes, sizes) { importCancelled.get() }) return null
                        pdf = out
                    }
                    base = pdfPages
                    pdfPages += sizes.size / 2
                }
                val offset = merged.pages.size
                merged.pages.addAll(cargo.unpack(merged, base, textMeasurer))
                for (b in cargo.bookmarks) merged.bookmarks.add(Bookmark(offset + b.page, b.label))
                com.xnotes.core.text.FlowMerge.append(merged.flow, doc.flow, offset + flowStart(doc))
            }
            merged.pdfFile = pdf
            if (importCancelled.get()) return null
            val name = uniqueDocumentName(root, parentId, rawName, com.xnotes.core.util.DocumentKind.NOTE)
            val uri = createNoteFile(root, parentId, name) { codec.write(merged, it) } ?: return null
            return MadeFile(uri, name)
        } finally {
            for (file in temps) file.delete()
            for (doc in docs) deleteImageTemps(doc)
        }
    }

    /** Every page's size in points of the PDF at [file], or null when it does not read. IO. */
    private fun pdfSizesOf(file: java.io.File): FloatArray? {
        val read = com.xnotes.platform.PdfSource.open(file)
        return try { read.allPageSizePoints() } finally { read.close() }
    }

    /** The name Extract suggests for the pages at [indices]: the note's, then which pages or how many. */
    fun extractName(indices: List<Int>): String {
        val picked = indices.distinct().sorted()
        val title = state.document.title
        val run = picked.isNotEmpty() && picked.last() - picked.first() == picked.size - 1
        return when {
            picked.size == 1 -> appContext.getString(R.string.extract_name_page, title, picked[0] + 1)
            run -> appContext.getString(R.string.extract_name_run, title, picked.first() + 1, picked.last() + 1)
            else -> appContext.getString(R.string.extract_name_count, title, picked.size)
        }
    }

    /**
     * Put copies of the pages at [indices] as one block, in order, right after the last of them,
     * as one undo step, and reveal the first copy. A copied cover becomes an ordinary page.
     */
    fun duplicatePages(indices: List<Int>) {
        val pages = state.document.pages
        val picked = indices.filter { it in pages.indices }.distinct().sorted()
        if (picked.isEmpty()) return
        val clones = picked.map { pages[it].deepCopy(textMeasurer) }
        var taken = pages.flatMap { it.items }
        for (clone in clones) {
            com.xnotes.core.model.Groups.refresh(clone.items, taken)
            taken = taken + clone.items
        }
        // Adopted together, so ink tied to a recording on another copied page follows that copy.
        com.xnotes.core.audio.RecordingIds.adopt(clones.flatMap { it.items }, pages.flatMap { it.items }, moves = true)
        val firstAt = picked.last() + 1
        val cmds = clones.mapIndexed { n, clone -> AddPage(state.document, clone, firstAt + n).also { it.redo() } }
        history.push(CompositeCommand(cmds))
        clearPageSelection()
        afterPageEdit()
        goToPage(firstAt)
    }

    /** Turn the pages at [indices] [turns] quarter turns clockwise, content and all, as one undo step. */
    fun rotatePages(indices: List<Int>, turns: Int) {
        val pages = indices.distinct().sorted().mapNotNull { pageAt(it) }
        if (pages.isEmpty()) return
        pdfText.clear()
        val before = pages.map { PageShape.of(it) }
        for (page in pages) PageTurn.turn(page, state.document, turns)
        history.push(ReshapePages(pages, before, pages.map { PageShape.of(it) }))
        afterReshape(pages)
    }

    /** Where [page] stands in the note, or -1. */
    fun pageIndexOf(page: Page): Int = state.document.pages.indexOfFirst { it === page }

    /** The size the page at [index] is, as Page size… offers it. */
    fun pageSizeChoice(index: Int): PageSizeChoice? = pageAt(index)?.let { PageSizeChoice.of(it.width, it.height, state.document.dpi) }

    /**
     * Give the plain pages at [indices] the size [choice] makes, as one undo step. Nothing on them is
     * scaled or moved: what a smaller page leaves off stays there out of sight, and comes back if the
     * page grows again. The room inserted into them becomes plain page. PDF pages keep theirs.
     */
    fun resizePages(indices: List<Int>, choice: PageSizeChoice) {
        val all = indices.distinct().sorted().mapNotNull { pageAt(it) }
        val plain = all.filter { it.pdfPage == null }
        if (plain.size < all.size) message = appContext.getString(R.string.pdf_pages_keep_size)
        val (w, h) = choice.pixels(state.document.dpi)
        val pages = plain.filter { it.width != w || it.height != h || it.rooms.isNotEmpty() }
        if (pages.isEmpty()) return
        val before = pages.map { PageShape.of(it) }
        for (page in pages) {
            while (page.rooms.any { it.isOmission }) {
                val room = page.rooms.first { it.isOmission }
                com.xnotes.core.room.OmitCut.restore(page, room)
            }
            page.width = w
            page.height = h
            page.rooms = emptyList()
        }
        history.push(ReshapePages(pages, before, pages.map { PageShape.of(it) }))
        afterReshape(pages)
    }

    /** Lay the note out again round [pages], whose shape changed, and repaint them whole. */
    private fun afterReshape(pages: List<Page>) {
        controller.clearSelection()
        for (page in pages) {
            state.invalidatePage(page)
            state.invalidateBackground(page)
        }
        state.invalidatePageGeometry()
        state.relayout()
        republishFlow(invalidate = true)
        state.clampScroll()
        state.document.dirty = true
        refreshContent()
        view.requestRender()
    }

    /** Delete [indices] as one undoable edit, refusing to empty the note. */
    fun deletePages(indices: List<Int>) {
        val pages = state.document.pages
        val targets = indices.filter { it in pages.indices }.distinct().sortedDescending()
        if (targets.isEmpty()) return
        if (targets.size >= pages.size) {
            message = appContext.getString(R.string.err_keep_one_page)
            return
        }
        val cmds = ArrayList<Command>()
        for (i in targets) { // descending, so each removeAt index stays valid and DeletePage stores the original index
            val page = pages[i]
            cmds.add(DeletePage(state.document, page, i).also { it.redo() })
            state.invalidatePage(page)
        }
        history.push(CompositeCommand(cmds))
        clearPageSelection()
        afterPageEdit()
        for (i in targets) onPageRemoved?.invoke(i)
    }

    /**
     * Move [moving] together, in their order, to just before the page at [gap] (an index into the
     * pages as they stand), as one undoable step. The cover stays first. True when the order changed.
     */
    fun movePages(moving: List<Page>, gap: Int): Boolean {
        val pages = state.document.pages
        val cover = pages.firstOrNull()?.takeIf { it.cover }
        val carried = moving.filter { p -> p !== cover && pages.any { it === p } }
        if (carried.isEmpty()) return false
        val before = pages.toList()
        val after = MovePages.order(before, carried, gap.coerceIn(if (cover != null) 1 else 0, before.size))
        if (after == before) return false
        val viewed = viewedPage()
        val cmd = MovePages(state.document, before, after)
        cmd.redo()
        history.push(cmd)
        state.relayout()
        viewed?.let { (page, was) -> state.keepPageInPlace(page, was) }
        afterPageEdit()
        return true
    }

    /** The page in view and where it lies, so a reorder can keep it there. */
    private fun viewedPage(): Pair<Page, Rect>? {
        val i = state.currentPageIndex()
        val page = state.document.pages.getOrNull(i) ?: return null
        return state.pageRects.getOrNull(i)?.let { page to it }
    }

    // --- side-panel page selection (multi-select) ---

    val canPastePages: Boolean get() = PageClipboard.clip != null
    val pageSelectionCount: Int get() = selectedPages.size
    val inPageSelectionMode: Boolean get() = selectedPages.isNotEmpty()

    fun isPageSelected(index: Int): Boolean {
        val p = pageAt(index) ?: return false
        return isPageSelected(p)
    }

    fun isPageSelected(page: Page): Boolean = selectedPages.any { it === page }

    /** Selected page indices in document order. */
    fun selectedPageIndices(): List<Int> =
        state.document.pages.mapIndexedNotNull { i, p -> if (selectedPages.any { it === p }) i else null }

    /** The selected pages in document order. */
    fun selectedPagesInOrder(): List<Page> = state.document.pages.filter { p -> selectedPages.any { it === p } }

    /** Toggle a page's membership in the selection (entering selection mode on the first add). */
    fun togglePageSelection(index: Int) {
        val p = pageAt(index) ?: return
        val at = selectedPages.indexOfFirst { it === p }
        if (at >= 0) selectedPages.removeAt(at) else selectedPages.add(p)
    }

    fun clearPageSelection() {
        if (selectedPages.isNotEmpty()) selectedPages.clear()
    }

    fun selectAllPages() {
        val pages = state.document.pages
        if (selectedPages.size == pages.size) return
        selectedPages.clear()
        selectedPages.addAll(pages)
    }

    // --- export a subset of pages (side-panel Share / Save as) ---

    /** Flatten the pages at [indices] (document order) into a PDF written to [out]. */
    fun exportPagesToPdf(
        indices: List<Int>,
        out: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ) = exportPagesToPdfFrom(state.document, title, indices, out, onProgress, isCancelled)

    /** Flatten [indices] of [doc] to PDF, independent of whichever document the pane switched to since. */
    private fun exportPagesToPdfFrom(
        doc: Document,
        docTitle: String,
        indices: List<Int>,
        out: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ) {
        val pages = indices.distinct().sorted().mapNotNull { doc.pages.getOrNull(it) }
        if (pages.isEmpty()) return
        val sub = Document(dpi = doc.dpi, pdfFile = doc.pdfFile)
        sub.pages.addAll(pages) // share the page objects; export only reads them
        sub.style = doc.style // carry the note's "all pages" style into the subset export
        sub.templates = doc.templates
        sub.templatePackages = doc.templatePackages
        // A private source per export, see [exportPdf]. The shared PDF file is read-only and owned
        // by the open document, so closing src won't delete it.
        val src = sub.pdfFile?.let { com.xnotes.platform.PdfSource.create(it) }
        try {
            com.xnotes.platform.PdfExporter.export(
                appContext, sub, src, out,
                { exportPaper(sub, it) },
                { page, r -> paintExportRuling(sub, page, r) },
                onProgress, isCancelled,
                // The subset shares the source note's page objects, so its flow lines map through.
                flow = flowExportHooks(doc),
                title = docTitle,
                headingBookmarks = settings.prefs.pdfHeadingBookmarks,
            )
        } finally {
            src?.close()
        }
    }

    /** PNG bytes for page [index], rendered at full page resolution (paper + background + items), or null. */
    fun pageImagePng(index: Int): ByteArray? {
        val page = pageAt(index) ?: return null
        val bmp = renderThumbnail(page, state.outerW(page).toInt().coerceAtLeast(1), forExport = true) ?: return null
        return java.io.ByteArrayOutputStream().use { out ->
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    }

    // --- selection edits ---

    override fun deleteSelection() {
        if (hasSelection) showToast("Deleted")
        controller.deleteSelection()
    }
    fun selectAll() = controller.selectAll()
    override fun arrange(how: com.xnotes.core.model.Arrange) = controller.arrange(how)
    override fun canGroupSelection(): Boolean = controller.canGroupSelection()
    override fun canUngroupSelection(): Boolean = controller.canUngroupSelection()
    override fun groupSelection() = controller.groupSelection()
    override fun ungroupSelection() = controller.ungroupSelection()
    override fun selectionStyles() = controller.selectionStyles()

    override fun selectionFills() = controller.selectionFills()

    override fun selectionTableLook() = controller.selectionTableLook()

    override fun selectionOnlyTables() = controller.selectionOnlyTables()

    override fun restyleSelectionTables(preview: Boolean, change: (com.xnotes.core.model.TableLook) -> com.xnotes.core.model.TableLook) =
        controller.restyleSelectionTables(preview, change)

    override fun selectionTableCells() = controller.selectionTableCells()

    override fun restyleSelectionCells(preview: Boolean, change: (com.xnotes.core.model.CellStyle) -> com.xnotes.core.model.CellStyle) =
        controller.restyleSelectionCells(preview, change)

    override fun selectionTapePattern() = controller.selectionTapePattern()

    override fun setSelectionTapePattern(pattern: com.xnotes.core.model.TapePattern) = controller.setSelectionTapePattern(pattern)

    override fun refillSelection(color: Rgba?, preview: Boolean) {
        controller.refillSelection(color, preview)
        if (!preview) color?.let { settings = settings.rememberColor(it) }
    }

    override fun selectionCount() = ShapeCount.of(controller.countedShape())

    override fun setSelectionCount(n: Int) = controller.setSelectionCount(n)

    override fun canLabelSelection() = controller.canLabelSelection()

    override fun selectionHasLabel() = controller.selectionHasLabel()

    override fun labelSelection() = controller.labelSelection()

    override fun canRerouteSelection() = controller.canRerouteSelection()

    override fun rerouteSelection() = controller.rerouteSelection()

    override fun canMirrorSelection() = controller.canMirrorSelection()

    override fun mirrorSelection(upsideDown: Boolean) = controller.mirrorSelection(upsideDown)

    override fun documentDpi(): Int = state.document.dpi

    override fun selectionSize() = controller.selectionSize()

    override fun resizeSelection(width: Double, height: Double) = controller.resizeSelection(width, height)

    override fun restyleSelection(color: Rgba?, width: Double?, preview: Boolean) {
        controller.restyleSelection(color, width, preview)
        if (!preview) color?.let { settings = settings.rememberColor(it) }
    }

    fun escape() {
        when {
            pdfText.selection != null -> pdfText.clear()
            editingTable != null -> endTableEdit()
            else -> controller.escape()
        }
    }

    fun toggleSidebar() {
        if (!sidebarVisible) sidePanelTab = SidePanelTab.PAGES
        sidebarVisible = !sidebarVisible
    }

    fun toggleChat() {
        chatOpen = !chatOpen
    }

    fun toggleTabs() {
        tabsVisible = !tabsVisible
        settings = settings.copy(tabsVisible = tabsVisible)
        settingsRepo.save(settings)
    }

    // --- keyboard shortcuts (spec 11 §2) ---

    /** File-ish actions that live in the Compose layer (SAF launchers, dialogs). */
    class KeyActions(
        val newNote: () -> Unit = {},
        val open: () -> Unit = {},
        val save: () -> Unit = {},
        val saveAs: () -> Unit = {},
        val exportPdf: () -> Unit = {},
        val preferences: () -> Unit = {},
        val fullscreen: () -> Unit = {},
    )

    var keyActions = KeyActions()

    /** A text field in the side panel has the keyboard: typing and its editing keys are its own. */
    var panelFieldFocused = false

    /** True while anything in the window holds the focus; the screen sets it, and a pane takes the keys back when it goes. */
    var focusHeld by mutableStateOf(true)

    fun handleKeyDown(e: android.view.KeyEvent): Boolean {
        // A canvas is on top: it owns the keyboard, and understands only its own shortcuts.
        if (canvasOpen) return infinite.handleKeyDown(e)
        if (panelFieldFocused && (!e.isCtrlPressed || e.keyCode in FIELD_CTRL_KEYS)) return false
        // A live flow caret session owns the keyboard first (Ctrl+B means bold here).
        if (flowText.active && handleFlowKey(e)) return true
        // While editing a text box, let the field consume keys (only Escape commits).
        if (editingField != null) {
            if (e.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE) { escape(); return true }
            return false
        }
        val ctrl = e.isCtrlPressed
        val shift = e.isShiftPressed
        // Reader mode passes on every key that edits or picks a tool; Escape clears a text selection, then leaves it.
        if (readerMode) {
            val key = e.keyCode
            if (key == android.view.KeyEvent.KEYCODE_ESCAPE) {
                if (pdfText.selection != null) pdfText.clear() else exitReader()
                return true
            }
            val edits = if (ctrl) key == android.view.KeyEvent.KEYCODE_Z || key == android.view.KeyEvent.KEYCODE_A
            else key != android.view.KeyEvent.KEYCODE_PAGE_UP && key != android.view.KeyEvent.KEYCODE_PAGE_DOWN && key != android.view.KeyEvent.KEYCODE_F11
            if (edits) return false
        }
        when {
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_Z && shift -> redo()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_Z -> undo()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_N -> keyActions.newNote()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_O -> keyActions.open()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_S && shift -> keyActions.saveAs()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_S -> keyActions.save()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_E -> keyActions.exportPdf()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_C && pdfText.selection != null -> copyPdfText()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_C -> controller.copySelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_X -> controller.cutSelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_V -> controller.pasteAtViewCentre()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_D -> controller.duplicateSelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_G -> if (shift) ungroupSelection() else groupSelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_A -> selectAll()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_B -> toggleSidebar()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_F -> openSearch()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_COMMA -> keyActions.preferences()
            ctrl && (e.keyCode == android.view.KeyEvent.KEYCODE_PLUS || e.keyCode == android.view.KeyEvent.KEYCODE_EQUALS) -> zoomIn()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_MINUS -> zoomOut()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_0 -> fitWidth()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_9 -> fitPage()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_8 -> fitHeight()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_RIGHT_BRACKET ->
                arrange(if (shift) com.xnotes.core.model.Arrange.FRONT else com.xnotes.core.model.Arrange.FORWARD)
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_LEFT_BRACKET ->
                arrange(if (shift) com.xnotes.core.model.Arrange.BACK else com.xnotes.core.model.Arrange.BACKWARD)
            ctrl -> return false
            e.keyCode == android.view.KeyEvent.KEYCODE_DEL || e.keyCode == android.view.KeyEvent.KEYCODE_FORWARD_DEL -> deleteSelection()
            e.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE -> escape()
            e.keyCode == android.view.KeyEvent.KEYCODE_PAGE_UP || e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT ||
                e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP -> prevPage()
            e.keyCode == android.view.KeyEvent.KEYCODE_PAGE_DOWN || e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT ||
                e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN -> nextPage()
            e.keyCode == android.view.KeyEvent.KEYCODE_SPACE -> if (shift) prevPage() else nextPage()
            e.keyCode == android.view.KeyEvent.KEYCODE_F11 -> keyActions.fullscreen()
            e.keyCode == android.view.KeyEvent.KEYCODE_P -> selectTool(Tool.PEN)
            e.keyCode == android.view.KeyEvent.KEYCODE_C -> selectTool(Tool.CALLIGRAPHY)
            e.keyCode == android.view.KeyEvent.KEYCODE_H -> selectTool(Tool.HIGHLIGHTER)
            e.keyCode == android.view.KeyEvent.KEYCODE_E -> selectTool(Tool.ERASER)
            e.keyCode == android.view.KeyEvent.KEYCODE_V -> selectTool(lastSelection)
            e.keyCode == android.view.KeyEvent.KEYCODE_L -> selectTool(Tool.LASSO)
            e.keyCode == android.view.KeyEvent.KEYCODE_S -> selectTool(Tool.SHAPE)
            e.keyCode == android.view.KeyEvent.KEYCODE_T -> selectTool(Tool.TEXT)
            else -> return false
        }
        return true
    }

    /**
     * The volume keys, when Preferences make them turn pages: up for the previous page, down for
     * the next, one page a press. They keep the volume while a recording plays or no note is up.
     */
    fun onVolumeKey(e: android.view.KeyEvent): Boolean {
        val up = e.keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP
        if (!up && e.keyCode != android.view.KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (!settings.prefs.volumeKeysTurnPages || !noteOpen || canvasOpen) return false
        if (AudioPlayback.session?.playing == true) return false
        if (e.action == android.view.KeyEvent.ACTION_DOWN && e.repeatCount == 0) {
            if (up) prevPage() else nextPage()
        }
        return true
    }

    /** Keys while the flow caret is live: editing, navigation and formatting shortcuts. */
    private fun handleFlowKey(e: android.view.KeyEvent): Boolean {
        val ctrl = e.isCtrlPressed
        val shift = e.isShiftPressed
        // A physical keyboard AltGr carries no flag of its own: it arrives as Alt (and often as
        // Ctrl too), and the layout has already composed what the chord stands for - AltGr+Q on a
        // QWERTZ board comes back as "@" before any rule below reads the modifiers as commands.
        // Ctrl on its own still means a shortcut, so an unbound Ctrl chord stays global.
        if (e.isAltPressed && e.unicodeChar != 0) {
            val composed = deadKeys.accept(e.unicodeChar) ?: return true // a dead key waiting for its letter
            flowText.applyReplace(flowText.selection, composed)
            return true
        }

        when {
            // Escape backs out of the slash menu first; a second one ends the session.
            e.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE ->
                when {
                    slashQuery() != null -> dismissSlashMenu()
                    emojiQuery() != null -> dismissEmojiMenu()
                    else -> flowText.endSession()
                }
            ctrl && shift && e.keyCode == android.view.KeyEvent.KEYCODE_Z -> redo()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_Z -> undo()
            ctrl && shift && e.keyCode == android.view.KeyEvent.KEYCODE_X ->
                flowToggleStyle({ it.strike }) { s, v -> s.copy(strike = v) }
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_B ->
                flowToggleStyle({ it.bold }) { s, v -> s.copy(bold = v) }
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_I ->
                flowToggleStyle({ it.italic }) { s, v -> s.copy(italic = v) }
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_U ->
                flowToggleStyle({ it.underline }) { s, v -> s.copy(underline = v) }
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_A -> flowText.selectAll()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_C -> flowCopySelection(cut = false)
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_X -> flowCopySelection(cut = true)
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_V -> pastePlainAtCaret()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT -> flowMoveWord(forward = false, extend = shift)
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> flowMoveWord(forward = true, extend = shift)
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_DEL -> flowDeleteWord(forward = false)
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_FORWARD_DEL -> flowDeleteWord(forward = true)
            ctrl && (e.keyCode == android.view.KeyEvent.KEYCODE_ENTER || e.keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER) ->
                flowInsertPageBreak()
            ctrl -> return false // other Ctrl combos (save, zoom...) stay global
            e.keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
                e.keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER ->
                flowText.applyReplace(flowText.selection, "\n")
            e.keyCode == android.view.KeyEvent.KEYCODE_DEL -> flowDeleteKey(forward = false)
            e.keyCode == android.view.KeyEvent.KEYCODE_FORWARD_DEL -> flowDeleteKey(forward = true)
            e.keyCode == android.view.KeyEvent.KEYCODE_TAB ->
                if (!flowTabCell(back = shift) && !flowTabIndent(back = shift)) {
                    flowText.applyReplace(flowText.selection, "\t")
                }
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT -> flowMoveHorizontal(-1, shift)
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> flowMoveHorizontal(1, shift)
            // With the menu open the arrows walk it; Shift still means select text.
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP ->
                if (shift || (!moveSlashSelection(-1) && !moveEmojiSelection(-1))) flowMoveVertical(-1, shift)
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN ->
                if (shift || (!moveSlashSelection(1) && !moveEmojiSelection(1))) flowMoveVertical(1, shift)
            e.keyCode == android.view.KeyEvent.KEYCODE_MOVE_HOME -> flowLineEdge(start = true, extend = shift)
            e.keyCode == android.view.KeyEvent.KEYCODE_MOVE_END -> flowLineEdge(start = false, extend = shift)
            else -> {
                val ch = e.unicodeChar
                if (ch == 0) return false
                val typed = deadKeys.accept(ch) ?: return true // a dead key waiting for its letter
                flowText.applyReplace(flowText.selection, typed)
            }
        }
        return true
    }

    // --- flow formatting (the bottom format bar + shortcuts) ---

    /**
     * The text box the format strip styles whole: one selected with the Text box tool while
     * nothing is being typed. Its every character is then what the strip reads and changes.
     */
    private fun styledBox(): TextItem? =
        if (flowText.active || tool != Tool.TEXT_BOX) null else controller.activeTextItem()

    /** True while the format strip is a text box's: one is being typed in, or selected with its tool. */
    val boxBar: Boolean get() = tool == Tool.TEXT_BOX && (boxTyping || (hasSelection && controller.activeTextItem() != null))

    /** The text the strip reads and styles, and how much of it. */
    private fun barFlow(): com.xnotes.core.text.TextFlow = styledBox()?.flow ?: liveFlow

    private fun barRange(): FlowRange =
        styledBox()?.let { FlowRange(FlowPos.START, it.flow.endPos()) } ?: flowText.selection.normalized()

    /**
     * Record [cmd], already applied to what the strip styles. In a session it is the session's
     * edit; on a selected box, which painted over [boxWas] before it, it is one step of the box's.
     */
    private fun commitBarEdit(cmd: Command?, boxWas: Rect?) {
        val box = styledBox()
        if (box == null) {
            flowText.commitEdit(cmd, null)
            return
        }
        cmd ?: return
        box.retype()
        controller.recordBoxChange(box, controller.activeTextPage(), boxWas ?: box.paintBounds(), com.xnotes.core.history.BoxEdit(box, cmd))
    }

    /**
     * Change the selected box's base colour, size or face, taking off every run the override of
     * its own that would hide the change. One undo step.
     */
    private fun rebaseBox(box: TextItem, change: (com.xnotes.core.history.BoxBase) -> com.xnotes.core.history.BoxBase) {
        val old = com.xnotes.core.history.BoxBase.of(box)
        val new = change(old)
        if (new == old) return
        val was = box.paintBounds()
        val all = FlowRange(FlowPos.START, box.flow.endPos())
        val clear = FlowEditor(box.flow).setCharStyle(all) {
            it.copy(
                color = if (new.color != old.color) null else it.color,
                sizePt = if (new.sizePt != old.sizePt) null else it.sizePt,
                face = if (new.face != old.face) null else it.face,
            )
        }
        val base = com.xnotes.core.history.RebaseBox(box, old, new).also { it.redo() }
        commitBarEdit(CompositeCommand(listOfNotNull(clear, base)), was)
        flowSelTick++
    }

    /** The style the bar reports: pending/typing style at a caret, the first char of a selection. */
    fun flowCaretStyle(): CharStyle {
        val sel = barRange()
        val editor = FlowEditor(barFlow())
        return if (sel.collapsed) {
            flowText.pendingStyle ?: editor.charStyleAt(sel.start)
        } else {
            editor.styleAtRangeStart(sel)
        }
    }

    /** The paragraph under the caret / selection start, for the bar's paragraph toggles. */
    fun flowCaretParagraph(): Paragraph? =
        barFlow().paragraphs.getOrNull(barRange().start.para)

    fun flowDefaultSizePt(): Double = barFlow().defaultSizePt
    /**
     * The flow's base text colour for the active paper: the near-white default on
     * dark/OLED paper, a near-black on light paper (where near-white would vanish).
     */
    private fun defaultTextColor(): Rgba =
        if (palette.isDark) com.xnotes.core.text.TextFlow.DEFAULT_COLOR else Rgba(28, 28, 28, 255)

    /** The effective base text colour: the flow's explicit default, else the theme auto colour. */
    fun flowDefaultColor(): Rgba = barFlow().defaultColor ?: defaultTextColor()
    fun flowDefaultFace(): FontFace = barFlow().defaultFace

    /** Rewrite character styles over the selection, or arm them for the next typed run. */
    fun flowSetChar(apply: (CharStyle) -> CharStyle) {
        styledBox()?.let { box ->
            val was = box.paintBounds()
            commitBarEdit(FlowEditor(box.flow).setCharStyle(barRange()) { apply(it) }, was)
            flowSelTick++
            return
        }
        if (!flowText.active) return
        val sel = flowText.selection.normalized()
        if (sel.collapsed) {
            flowText.pendingStyle = apply(flowCaretStyle())
            flowSelTick++
            onRender() // the caret previews the pending style (e.g. its new size)
            return
        }
        flowText.flushBurst()
        flowText.commitEdit(FlowEditor(liveFlow).setCharStyle(sel) { apply(it) }, null)
        flowSelTick++
    }

    /** Toggle a character style on the selection, or arm it for the next typed run. */
    private fun flowToggleStyle(prop: (CharStyle) -> Boolean, apply: (CharStyle, Boolean) -> CharStyle) {
        val target = !prop(flowCaretStyle())
        flowSetChar { apply(it, target) }
    }

    fun flowToggleBold() = flowToggleStyle({ it.bold }) { s, v -> s.copy(bold = v) }
    fun flowToggleItalic() = flowToggleStyle({ it.italic }) { s, v -> s.copy(italic = v) }
    fun flowToggleUnderline() = flowToggleStyle({ it.underline }) { s, v -> s.copy(underline = v) }
    fun flowToggleStrike() = flowToggleStyle({ it.strike }) { s, v -> s.copy(strike = v) }
    /** On a selected box these three change its base style, so headings and later typing follow. */
    fun flowSetCharColor(c: Rgba?) {
        styledBox()?.let { box -> return rebaseBox(box) { it.copy(color = c) } }
        flowSetChar { it.copy(color = c) }
    }

    fun flowSetCharHighlight(c: Rgba?) = flowSetChar { it.copy(highlight = c) }

    fun flowSetCharFace(f: FontFace?) {
        styledBox()?.let { box -> return if (f != null) rebaseBox(box) { it.copy(face = f) } else flowSetChar { it.copy(face = null) } }
        flowSetChar { it.copy(face = f) }
    }

    /** The size the bar shows: the caret style's own, else the one its paragraph sets text at. */
    fun flowShownSizePt(): Double =
        flowCaretStyle().sizePt ?: flowCaretParagraph()?.textSizePt(barFlow()) ?: flowDefaultSizePt()

    /** The hyperlink covering the caret / selection start, or null (drives the bar's link state). */
    fun flowCaretLink(): String? = flowCaretStyle().link

    /**
     * Set, edit or remove ([url] == null) the hyperlink on the flow text. With a selection it links
     * that span. From a bare caret it edits the whole link the caret sits on, or, with no link and a
     * given [url], inserts the url itself as new linked text.
     */
    fun flowSetCharLink(url: String?) {
        if (!flowText.active) return
        val link = url?.trim()?.ifEmpty { null }
        val sel = flowText.selection.normalized()
        if (!sel.collapsed) {
            flowSetChar { it.copy(link = link) }
            return
        }
        val existing = FlowEditor(liveFlow).linkRangeAt(sel.start)
        if (existing != null) {
            flowText.flushBurst()
            flowText.commitEdit(FlowEditor(liveFlow).setCharStyle(existing) { it.copy(link = link) }, null)
            flowSelTick++
        } else if (link != null) {
            flowText.replaceExternal(FlowRange.caret(sel.start), link, CharStyle(link = link))
            flowSelTick++
        }
    }

    /** Step the bar's shown size by [delta] and apply that one size across the selection. */
    fun flowAdjustSize(delta: Double) {
        styledBox()?.let { box ->
            val target = (box.pointSize + delta).coerceIn(6.0, 96.0)
            return rebaseBox(box) { it.copy(sizePt = target) }
        }
        val target = (flowShownSizePt() + delta).coerceIn(6.0, 96.0)
        flowSetChar { it.copy(sizePt = target) }
    }

    /** Apply a paragraph-property change over the selection as one undo step. */
    private fun flowParaOp(mutate: (Paragraph) -> Unit) {
        val box = styledBox()
        if (!flowText.active && box == null) return
        flowText.flushBurst()
        val was = box?.paintBounds()
        commitBarEdit(FlowEditor(barFlow()).setParaStyle(barRange(), mutate), was)
        flowSelTick++
    }

    /** Toggle the paragraph(s) into [kind], or back to plain text when already that kind. */
    fun flowToggleList(kind: ListKind) =
        flowSetList(if (flowCaretParagraph()?.list == kind) ListKind.NONE else kind)

    /** Put the paragraph(s) into [target] outright; the slash menu asks, it does not toggle. */
    fun flowSetList(target: ListKind) {
        flowParaOp {
            it.list = target
            if (target != ListKind.CHECK) it.checked = false
            if (target != ListKind.NONE) it.codeLang = null
        }
    }

    /**
     * Make the selected paragraph(s) heading [level], or body text at 0. The runs
     * turn bold alongside the paragraph flag and drop any size of their own, which
     * the level supplies; this is also the path that keeps headings reachable with
     * markdown shortcuts off.
     */
    fun flowSetHeading(level: Int) {
        val box = styledBox()
        if (!flowText.active && box == null) return
        val flow = barFlow()
        val sel = barRange()
        val boxWas = box?.paintBounds()
        val last = sel.end.para.coerceAtMost(flow.paragraphs.size - 1)
        if (sel.start.para > last) return
        // Read before the flag moves: only a paragraph that *was* a heading gets its
        // runs reset, so choosing Body never strips hand-applied bold from body text.
        val were = (sel.start.para..last).map { flow.paragraphs[it].headingLevel > 0 }
        if (level == 0 && were.none { it }) return
        flowText.flushBurst()
        val ed = FlowEditor(flow)
        val cmds = mutableListOf<Command>()
        ed.setParaStyle(sel) { it.headingLevel = level }?.let { cmds += it }
        for (i in sel.start.para..last) {
            val para = flow.paragraphs[i]
            if (para.length == 0 || para.table != null) continue
            if (level == 0 && !were[i - sel.start.para]) continue
            ed.setCharStyle(FlowRange(FlowPos(i, 0), FlowPos(i, para.length))) {
                it.copy(bold = level > 0, sizePt = null)
            }?.let { cmds += it }
        }
        commitBarEdit(ed.combined(cmds), boxWas)
        if (box == null && sel.collapsed) flowText.pendingStyle = if (level > 0) Paragraph.HEADING_STYLE else CharStyle.DEFAULT
        flowSelTick++
    }

    // --- the emoji completion ---

    /** The shortcode whose completion the user dismissed, so it stays shut until they move off it. */
    internal var emojiDismissed: FlowPos? = null

    /** Row the arrow keys have picked, or -1 while the top one is implied. */
    var emojiSelected by mutableStateOf(-1)
        private set

    /** The shortcode being completed, or null; read straight off the flow, like [slashQuery]. */
    fun emojiQuery(): com.xnotes.core.text.EmojiShortcodes.Query? {
        if (!markdownInput || !flowText.active) return null
        val sel = flowText.selection
        if (!sel.collapsed || slashQuery() != null) return null
        val q = com.xnotes.core.text.EmojiShortcodes.queryAt(liveFlow, sel.start) ?: return null
        val d = emojiDismissed
        if (d != null && d.para == q.para && d.offset == q.colon) return null
        return q
    }

    /** Shut the completion for the shortcode it is on, leaving the typed text alone. */
    fun dismissEmojiMenu() {
        val q = emojiQuery() ?: return
        emojiDismissed = FlowPos(q.para, q.colon)
        emojiSelected = -1
        flowSelTick++
    }

    /** Arrow the completion's highlight by [delta], wrapping; false when none is open. */
    private fun moveEmojiSelection(delta: Int): Boolean {
        val q = emojiQuery() ?: return false
        val count = com.xnotes.core.text.EmojiShortcodes.complete(q.text).size
        if (count == 0) return false
        val from = if (emojiSelected in 0 until count) emojiSelected else if (delta > 0) -1 else 0
        emojiSelected = ((from + delta) % count + count) % count
        flowSelTick++
        return true
    }

    /** Enter while the completion is open puts in its highlighted emoji, the top one until arrowed. */
    private fun commitEmojiMenu(): Boolean {
        val q = emojiQuery() ?: return false
        val list = com.xnotes.core.text.EmojiShortcodes.complete(q.text)
        val pick = list.getOrNull(emojiSelected) ?: list.firstOrNull() ?: return false
        pickEmoji(q, pick.second)
        return true
    }

    /** Put [emoji] in place of the shortcode [q] is typing, as its own undo step. */
    fun pickEmoji(q: com.xnotes.core.text.EmojiShortcodes.Query, emoji: String) {
        if (!flowText.active) return
        flowText.flushBurst()
        // The IME still holds the shortcode the edit is about to replace.
        flowText.mirrorStale = true
        val (cmd, caret) = com.xnotes.core.text.EmojiShortcodes.replace(liveFlow, q, emoji)
        flowText.commitEdit(cmd, caret)
        emojiSelected = -1
        flowSelTick++
    }

    // --- the slash command menu ---

    /** The slash whose menu the user dismissed, so it stays shut until they move off it. */
    internal var slashDismissed: FlowPos? = null

    /** Row the arrow keys have picked, or -1 while the highlight is still implicit. */
    var slashSelected by mutableStateOf(-1)
        private set

    /**
     * The open slash query, or null. Read straight off the flow during composition,
     * so the menu tracks the caret with no state to keep in step; [flowSelTick] and
     * [contentVersion] are what make the read happen again.
     */
    fun slashQuery(): SlashCommands.Query? {
        if (!slashCommands || !flowText.active) return null
        val sel = flowText.selection
        if (!sel.collapsed) return null
        val q = SlashCommands.queryAt(liveFlow, sel.start) ?: return null
        val d = slashDismissed
        if (d != null && d.para == q.para && d.offset == q.slash) return null
        return q
    }

    /** The caret's viewport rect, which the menu hangs under. */
    fun slashAnchor(): Rect? = flowText.caretViewportRect()

    /** The canvas viewport in px, so chrome anchored to a point can keep itself on screen. */
    fun viewportSize(): Pt = Pt(state.viewportW.toDouble(), state.viewportH.toDouble())

    /** The read-only state the last toolbar cover was reported in. */
    private var coverReadOnly = false

    /** What the toolbar covers of the canvas, left, top, right and bottom, in px. */
    private val barCover = DoubleArray(4)

    /** What a docked side panel covers along the canvas's left edge, in px. */
    private var panelCover = 0.0

    /**
     * What the toolbar covers of this pane's pages, in px per edge. The fits, page jumps and
     * scroll range keep clear of it, and whatever sat at the clear area's corner stays there.
     */
    fun setToolbarCover(left: Double, top: Double, right: Double, bottom: Double) {
        barCover[0] = left
        barCover[1] = top
        barCover[2] = right
        barCover[3] = bottom
        applyCover()
    }

    /** A docked side panel lies over the canvas's left edge, and the pages keep clear of it as they do of the bar. */
    fun setPanelCover(left: Double) {
        panelCover = left
        applyCover()
    }

    private fun applyCover() {
        val left = barCover[0] + panelCover
        val top = barCover[1]
        val right = barCover[2]
        val bottom = barCover[3]
        val st = state
        if (st.insetLeft == left && st.insetTop == top && st.insetRight == right && st.insetBottom == bottom) return
        val widthChanged = left + right != st.insetLeft + st.insetRight
        st.scrollX -= left - st.insetLeft
        st.scrollY -= top - st.insetTop
        st.insetLeft = left
        st.insetTop = top
        st.insetRight = right
        st.insetBottom = bottom
        if (widthChanged && st.didInitialFit) st.reflowFitWidthForResize()
        st.clampScroll()
        refreshView()
        view.requestRender()
    }

    /** Shut the menu for the slash it is on, leaving the typed text alone. */
    fun dismissSlashMenu() {
        val q = slashQuery() ?: return
        slashDismissed = FlowPos(q.para, q.slash)
        slashSelected = -1
        flowSelTick++
    }

    /**
     * The entry Enter would commit. Arrowing to a row arms it outright; until then
     * the top ready row is armed, but only once a keyword is under way, so a bare
     * "/" still breaks the line rather than running whatever happens to be first.
     */
    fun slashArmed(query: SlashCommands.Query, entries: List<SlashCommands.Entry>): SlashCommands.Entry? {
        entries.getOrNull(slashSelected)?.let { return it }
        if (query.text.isEmpty()) return null
        return entries.firstOrNull { SlashCommands.ready(query, it) }
    }

    /** Arrow the menu's highlight by [delta], wrapping; false when no menu is open. */
    private fun moveSlashSelection(delta: Int): Boolean {
        val query = slashQuery() ?: return false
        val count = SlashCommands.candidates(query).size
        if (count == 0) return false
        val from = if (slashSelected in 0 until count) slashSelected else if (delta > 0) -1 else 0
        slashSelected = ((from + delta) % count + count) % count
        flowSelTick++
        return true
    }

    /**
     * Enter while the menu is open commits its first ready entry; true when it did.
     * A bare "/" commits nothing, so ending a line on a slash still just breaks it.
     */
    private fun commitSlashMenu(): Boolean {
        val q = slashQuery() ?: return false
        val entry = slashArmed(q, SlashCommands.candidates(q)) ?: return false
        return runSlash(q, entry)
    }

    /**
     * Run [entry] against [q]: the query text is deleted first, as its own undo step,
     * then the command applies to the clean paragraph. Arguments are validated before
     * anything is deleted, so a bad one leaves the typed text where the user can fix it.
     */
    fun runSlash(q: SlashCommands.Query, entry: SlashCommands.Entry): Boolean {
        if (!flowText.active || !SlashCommands.ready(q, entry)) return false
        val arg = q.arg
        val size = if (entry.kind == SlashCommands.Kind.SIZE) arg.toDoubleOrNull() ?: return false else 0.0
        val color = if (entry.kind == SlashCommands.Kind.COLOR) SvgColors.parse(arg) ?: return false else null
        val stamp = when (entry.kind) {
            SlashCommands.Kind.DATE -> dateStamp(java.time.format.FormatStyle.MEDIUM, time = false)
            SlashCommands.Kind.TIME -> dateStamp(java.time.format.FormatStyle.SHORT, time = true)
            else -> null
        }
        flowText.flushBurst()
        // The IME still holds the query text the strip is about to remove.
        flowText.mirrorStale = true
        val flow = liveFlow
        val (cmd, caret) = if (stamp != null) {
            SlashCommands.replace(flow, q, stamp)
        } else {
            SlashCommands.strip(flow, q)
        }
        // The strip rides along with whatever the command does next, so the pair is a
        // single undo: one step puts the whole query back as the text that was typed.
        flowText.placeCaret(caret)
        flowText.pendingPrefix = cmd
        slashDismissed = null
        when (entry.kind) {
            SlashCommands.Kind.HEADING -> flowSetHeading(entry.level)
            SlashCommands.Kind.BODY -> flowSetHeading(0)
            SlashCommands.Kind.BULLET -> flowSetList(ListKind.BULLET)
            SlashCommands.Kind.ORDERED -> flowSetList(ListKind.ORDERED)
            SlashCommands.Kind.TODO -> flowSetList(ListKind.CHECK)
            SlashCommands.Kind.QUOTE -> flowStartQuote(null)
            SlashCommands.Kind.CALLOUT -> flowStartQuote(com.xnotes.core.text.CalloutKind.entries[entry.level])
            SlashCommands.Kind.CODE -> flowSetCodeLanguage(slashCodeLanguage(arg))
            SlashCommands.Kind.TABLE -> slashInsertTable(arg)
            SlashCommands.Kind.PAGE_BREAK -> flowInsertPageBreak()
            SlashCommands.Kind.SIZE -> flowSetChar { it.copy(sizePt = size.coerceIn(6.0, 96.0)) }
            SlashCommands.Kind.COLOR -> flowSetCharColor(color)
            SlashCommands.Kind.MATH -> flowInsertMath(arg)
            SlashCommands.Kind.DATE, SlashCommands.Kind.TIME -> Unit
        }
        // A command that changed nothing (already a bullet, say) leaves the strip
        // unpushed, so push it alone rather than lose the undo for it.
        flowText.pendingPrefix?.let { leftover ->
            flowText.pendingPrefix = null
            flowText.commitEdit(leftover, null)
        }
        flowSelTick++
        return true
    }

    /** Today's date or the time, in the reader's locale. */
    private fun dateStamp(style: java.time.format.FormatStyle, time: Boolean): String {
        val fmt = if (time) {
            java.time.format.DateTimeFormatter.ofLocalizedTime(style)
        } else {
            java.time.format.DateTimeFormatter.ofLocalizedDate(style)
        }
        return java.time.LocalDateTime.now().format(fmt)
    }

    /** The language "/code xyz" means: a known token, else whatever the bar last used. */
    private fun slashCodeLanguage(arg: String): String =
        codeLanguageChoices().firstOrNull { it.equals(arg, ignoreCase = true) } ?: lastCodeLanguage()

    /**
     * Put the selected paragraph(s) in one new quote, or callout of [kind]. A paragraph already
     * in one is left as it is: a callout's kind is set when it is made and never changed.
     */
    fun flowStartQuote(kind: com.xnotes.core.text.CalloutKind?) {
        if (flowText.box != null) return // a text box holds none of these
        val flow = liveFlow
        val sel = flowText.selection.normalized()
        val paras = (sel.start.para..sel.end.para).mapNotNull { flow.paragraphs.getOrNull(it) }
        if (paras.any { it.quote != null }) return
        val quote = com.xnotes.core.text.FlowQuote(kind)
        flowParaOp { if (it.table == null && it.codeLang == null && !it.rule) it.quote = quote }
    }

    /** Break the page at the caret: what follows it starts the next page. Tables cannot hold one. */
    fun flowInsertPageBreak() {
        if (flowText.box != null) return // a text box holds none of these
        if (!flowText.active) return
        val flow = liveFlow
        val sel = flowText.selection.normalized()
        if (flow.paragraphs.getOrNull(sel.start.para)?.table != null) return
        flowText.flushBurst()
        flowText.mirrorStale = true
        val ed = FlowEditor(flow)
        val (split, caret) = ed.replaceRange(sel, "\n")
        val mark = ed.setParaStyle(FlowRange.caret(caret)) { it.breakBefore = true }
        flowText.commitEdit(ed.combined(listOfNotNull(split, mark)), caret)
    }

    /** "/table 3x4" sizes the grid; anything unparsed falls back to the saved default. */
    private fun slashInsertTable(arg: String) {
        val m = Regex("^(\\d{1,2})\\s*[x×*]\\s*(\\d{1,2})$").find(arg.trim())
        val rows = m?.groupValues?.get(1)?.toIntOrNull() ?: newTableDefaults.rows
        val cols = m?.groupValues?.get(2)?.toIntOrNull() ?: newTableDefaults.cols
        flowInsertTable(rows, cols, newTableDefaults.style)
    }

    /** Toggle the paragraph(s) into code lines in the last-used language, or back to plain. */
    fun flowToggleCode() {
        if (flowText.box != null) return // a text box holds none of these
        if (flowCaretParagraph()?.codeLang != null) {
            flowParaOp { it.codeLang = null }
        } else {
            flowStartCode(lastCodeLanguage())
        }
    }

    /** Language token ("plain" or a tree-sitter id) the code toggle arms next. */
    fun lastCodeLanguage(): String =
        settings.prefs.lastCodeLanguage.ifEmpty { settings.prefs.defaultCodeLanguage }

    /** Tokens the language menu offers: plain plus every highlightable language. */
    fun codeLanguageChoices(): List<String> =
        listOf("plain") + (if (treeSitterAvailable) scmLanguages() else emptyList())

    /** Pick a code language: retarget the caret's whole code block, or start one. */
    fun flowSetCodeLanguage(token: String) {
        if (flowText.box != null) return // a text box holds none of these
        if (!flowText.active) return
        if (flowCaretParagraph()?.codeLang != null) {
            val lang = if (token == "plain") "" else token
            val flow = liveFlow
            val sel = flowText.selection.normalized()
            var first = sel.start.para
            while (first > 0 && flow.paragraphs[first - 1].codeLang != null) first--
            var last = sel.end.para.coerceAtMost(flow.paragraphs.size - 1)
            while (last + 1 < flow.paragraphs.size && flow.paragraphs[last + 1].codeLang != null) last++
            flowText.flushBurst()
            flowText.commitEdit(
                FlowEditor(flow).setParaStyle(FlowRange(FlowPos(first, 0), FlowPos(last, 0))) {
                    if (it.codeLang != null) it.codeLang = lang
                },
                null,
            )
            flowSelTick++
        } else {
            flowStartCode(token)
        }
        settings = settings.copy(prefs = settings.prefs.copy(lastCodeLanguage = token))
        settingsRepo.save(settings)
    }

    /** Make the selected paragraph(s) code lines in [token]'s language. */
    private fun flowStartCode(token: String) {
        val lang = if (token == "plain") "" else token
        flowParaOp {
            it.codeLang = lang
            it.list = ListKind.NONE
            it.checked = false
        }
    }

    fun flowCycleAlign() {
        val next = when (flowCaretParagraph()?.align ?: ParaAlign.LEFT) {
            ParaAlign.LEFT -> ParaAlign.CENTER
            ParaAlign.CENTER -> ParaAlign.RIGHT
            ParaAlign.RIGHT -> ParaAlign.JUSTIFY
            ParaAlign.JUSTIFY -> ParaAlign.LEFT
        }
        flowParaOp { it.align = next }
    }

    fun flowIndent(delta: Int) = flowParaOp { it.indent += delta }

    /** Tab inside a list item nests it (Shift un-nests) rather than typing a tab. */
    private fun flowTabIndent(back: Boolean): Boolean {
        val para = flowCaretParagraph() ?: return false
        if (para.list == ListKind.NONE) return false
        if (back && para.indent == 0) return true
        flowIndent(if (back) -1 else 1)
        return true
    }

    // --- flow tables ---

    /** The size and look new tables start from (factory values = nothing saved). */
    var newTableDefaults by mutableStateOf(settings.newTable)
        private set

    /** Save (or, passing factory values, forget) what the insert dialog starts from. */
    fun saveNewTableDefaults(d: TableDefaults) {
        if (newTableDefaults == d) return
        newTableDefaults = d
        settings = settings.copy(newTable = d)
        settingsRepo.save(settings)
    }

    /** A table's Auto rule colour: its theme separator shade. */
    fun tableRuleColor(): Rgba = palette.tableVisualLook().separator

    /** The table the caret or selection start sits in, or null. */
    fun flowCaretTable(): FlowTable? = flowCaretParagraph()?.table

    /** Insert an empty table at the caret (never inside another table) as one undo step. */
    fun flowInsertTable(rows: Int, cols: Int, style: TableStyle) {
        if (flowText.box != null) return // a text box holds none of these
        if (!flowText.active) return
        flowText.flushBurst()
        val (cmd, caret) = TableEditor(liveFlow).insertTable(
            flowText.selection.normalized().end,
            rows.coerceIn(1, TableDefaults.MAX_ROWS),
            cols.coerceIn(1, TableDefaults.MAX_COLS),
            style.clamped(),
        ) ?: return
        flowText.commitEdit(cmd, caret)
        flowText.requestIme() // the dialog took the keyboard; the new first cell wants it back
        flowSelTick++
    }

    /** The table whose style dialog is open (from its long-press menu), or null. */
    var tableStyling by mutableStateOf<FlowTable?>(null)
        private set

    fun openTableStyle(table: FlowTable) {
        dismissTableMenus()
        tableStyling = table
    }

    fun dismissTableMenu() {
        tableMenu = null
    }

    /** Both action bars go when a table action runs. */
    private fun dismissTableMenus() {
        flowContextMenu = null
        tableMenu = null
    }

    fun closeTableStyle() {
        tableStyling = null
        flowReshowIme()
    }

    /** A dialog took the keyboard from a live caret: give it back. */
    fun flowReshowIme() {
        if (flowText.active) flowText.requestIme()
    }

    /**
     * Enter structure-edit mode on [table]. The caret session ends (keyboard away,
     * cells not writable) but the flow stays lifted out of the page caches, so the
     * live previews of width and height drags repaint without re-baking a page.
     */
    fun startTableEdit(table: FlowTable) {
        dismissTableMenus()
        flowText.endSession()
        editingTable = table
        setFlowLifted(true)
        tableChromeTick++
    }

    fun endTableEdit() {
        if (editingTable == null) return
        editingTable = null
        if (!flowText.active) setFlowLifted(false)
    }

    private fun setFlowLifted(lifted: Boolean) {
        if (state.flowLifted == lifted) return
        state.flowLifted = lifted
        publishedFlow?.frame?.pagesWithLines()?.forEach { i ->
            state.document.pages.getOrNull(i)?.let(state::invalidatePage)
        }
        onRender()
    }

    /** True while [editingTable] is still in the document (undo can take it away). */
    private fun tableEditLive(): Boolean {
        val t = editingTable ?: return false
        if (CellIndex(state.document.flow.paragraphs).blockOf(t) != null) return true
        endTableEdit()
        return false
    }

    /** [table]'s page slices in the published layout (page index attached). */
    fun tableFrags(table: FlowTable): List<Pair<Int, com.xnotes.core.text.TableFrag>> =
        publishedFlow?.frame?.fragsOf(table).orEmpty()

    /** A page-local rect on page [pageIndex] in viewport px, or null when that page is not laid out. */
    fun pageRectToViewport(pageIndex: Int, r: Rect): Rect? {
        if (state.pageRects.getOrNull(pageIndex) == null) return null
        val c = state.fromPageSpaceRect(pageIndex, r)
        val tl = state.contentToViewport(Pt(c.left, c.top))
        val br = state.contentToViewport(Pt(c.right, c.bottom))
        return Rect(tl.x, tl.y, br.x - tl.x, br.y - tl.y)
    }

    /** Viewport px per content px. */
    val viewZoom: Double get() = state.zoom

    /** Apply one table edit as its own undo step; edit mode ends if the table went away. */
    private fun tableEdit(build: (TableEditor) -> Pair<Command, FlowPos?>?) {
        flowText.flushBurst()
        val (cmd, caret) = build(TableEditor(state.document.flow)) ?: return
        flowText.commitEdit(cmd, caret)
        tableEditLive()
        tableChromeTick++
        flowSelTick++
    }

    fun tableInsertRow(table: FlowTable, at: Int) = tableEdit { it.insertRow(table, at) }
    fun tableInsertCol(table: FlowTable, at: Int) = tableEdit { it.insertCol(table, at) }
    fun tableDeleteRow(table: FlowTable, row: Int) = tableEdit { it.deleteRow(table, row) }
    fun tableDeleteCol(table: FlowTable, col: Int) = tableEdit { it.deleteCol(table, col) }
    fun tableMoveRow(table: FlowTable, from: Int, to: Int) = tableEdit { ed -> ed.moveRow(table, from, to)?.let { it to null } }
    fun tableMoveCol(table: FlowTable, from: Int, to: Int) = tableEdit { ed -> ed.moveCol(table, from, to)?.let { it to null } }

    fun tableDelete(table: FlowTable) {
        dismissTableMenus()
        tableEdit { it.deleteTable(table) }
        endTableEdit()
    }

    /** Show [snapshot] on [table] without an undo step (a drag or the style popup in progress). */
    fun tablePreview(table: FlowTable, snapshot: TableSnapshot) {
        if (table.snapshot() == snapshot) return
        snapshot.applyTo(table)
        state.document.flow.touch()
        state.document.dirty = true
        republishFlow(invalidate = !state.flowLifted)
        onRender()
    }

    /** Close a preview begun at [before]: the table's current state lands as one undo step. */
    fun tableCommitPreview(table: FlowTable, before: TableSnapshot) {
        val after = table.snapshot()
        if (after == before) return
        before.applyTo(table)
        tableEdit { ed -> ed.setSnapshot(table, after)?.let { it to null } }
    }

    /** The magic wand: column widths that even out the cell heights across each row. */
    fun tableAutoFit(table: FlowTable) {
        dismissTableMenus()
        val frag = tableFrags(table).firstOrNull()?.second ?: return
        val widths = flowLayout.fitColumns(state.document.flow, table, frag.right - frag.left)
        tableEdit { ed -> ed.setSnapshot(table, table.snapshot().copy(widths = widths))?.let { it to null } }
    }

    // --- flow document config (the text tool's popup: margins + defaults; not undoable) ---

    /** The document's flow defaults as one value, for the text tool's config popup. */
    fun flowConfigValue(): FlowDefaults = FlowDefaults.of(state.document.flow)

    /** Replace the document's flow defaults (clamped), relayout, and mark it dirty. */
    fun setFlowConfig(config: FlowDefaults) {
        val next = config.copy(
            sizePt = config.sizePt.coerceIn(6.0, 96.0),
            margins = FlowMargins(
                config.margins.leftMm.coerceIn(FlowMargins.MIN_MM, FlowMargins.MAX_MM),
                config.margins.topMm.coerceIn(FlowMargins.MIN_MM, FlowMargins.MAX_MM),
                config.margins.rightMm.coerceIn(FlowMargins.MIN_MM, FlowMargins.MAX_MM),
                config.margins.bottomMm.coerceIn(FlowMargins.MIN_MM, FlowMargins.MAX_MM),
            ),
        )
        if (next == FlowDefaults.of(state.document.flow)) return
        next.applyTo(state.document.flow)
        flowConfigChanged()
    }

    private fun flowConfigChanged() {
        state.document.dirty = true
        republishFlow(invalidate = true)
        if (flowText.active) flowText.ensureCaretVisible()
        refreshContent()
        onRender()
    }

    // --- user code themes (Helix .toml) ---

    val treeSitterAvailable: Boolean get() = highlighter != null

    fun scmLanguages(): List<String> = com.xnotes.platform.TreeSitterHighlighter.SUPPORTED.sorted()

    val hasCustomCodeTheme: Boolean get() = customCodeTheme != null

    /** Adopt a Helix theme file for code colours; reports via [message]. */
    fun importCodeTheme(bytes: ByteArray, sourceName: String? = null) {
        val parsed = com.xnotes.format.HelixTheme.parse(String(bytes, Charsets.UTF_8))
        if (parsed == null) {
            message = appContext.getString(R.string.err_helix_theme)
            return
        }
        val file = java.io.File(java.io.File(appContext.filesDir, "theme").apply { mkdirs() }, "code.toml")
        runCatching { file.writeBytes(bytes) }.onFailure {
            message = appContext.getString(R.string.err_store_theme)
            return
        }
        customCodeTheme = parsed
        applyPreferences(settings.prefs.copy(codeThemePath = file.path, codeThemeName = sourceName))
        retheme()
        message = appContext.getString(R.string.code_theme_imported)
    }

    /** Write every setting (pens, colours, toolbars, preferences, sync options) and the imported
     *  fonts, templates, stickers and code theme to [out] as one zip. IO. */
    fun exportSettings(out: java.io.OutputStream) {
        // Tasks travel with the settings backup too; a missing/failed export never blocks settings.
        val tasks = runCatching {
            kotlinx.coroutines.runBlocking(Dispatchers.IO) { com.xnotes.tasks.TaskStore.exportJson() }
        }.getOrNull()
        val extra = if (tasks != null) mapOf(com.xnotes.settings.SettingsBackup.TASKS_ENTRY to tasks.toByteArray(Charsets.UTF_8)) else emptyMap()
        com.xnotes.settings.SettingsBackup.export(settings.toJson(), appContext.filesDir, out, extra)
    }

    /** Clear stored LLM keys whose profile/provider/math endpoint changed in an imported backup. */
    private fun clearKeysForChangedEndpoints(old: com.xnotes.settings.Preferences, next: com.xnotes.settings.Preferences) {
        val oldById = old.llmModels.associateBy { it.id }
        for (m in next.llmModels) {
            val prev = oldById[m.id] ?: continue
            if (prev.provider != m.provider || prev.baseUrl.trim() != m.baseUrl.trim()) {
                if (com.xnotes.platform.LatexAiKeys.get(appContext, m.id).isNotBlank()) {
                    com.xnotes.platform.LatexAiKeys.remove(appContext, m.id)
                }
            }
        }
        if (old.mathLlmUrl.trim() != next.mathLlmUrl.trim() &&
            com.xnotes.platform.MathLlm.key(appContext).isNotBlank()
        ) {
            com.xnotes.platform.MathLlm.setKey(appContext, "")
        }
    }

    /** Adopt settings from a zip written by [exportSettings], applying them live in both panes. */
    suspend fun importSettings(input: java.io.InputStream): Boolean {
        val current = settings.toJson()
        val adopted = withContext(Dispatchers.IO) {
            runCatching { com.xnotes.settings.SettingsBackup.import(input, current, appContext.filesDir) }.getOrNull()
        } ?: return false
        val imported = com.xnotes.settings.Settings.fromJson(adopted)
        // A tampered backup must not repoint an existing key at a new endpoint/provider.
        clearKeysForChangedEndpoints(settings.prefs, imported.prefs)
        settings = imported
        settingsRepo.save(settings)
        com.xnotes.platform.FontCatalog.init(appContext)
        com.xnotes.platform.TemplateLibrary.init(appContext)
        for (editor in listOfNotNull(this, sibling)) {
            editor.stickers = editor.listStickers()
            editor.customCodeTheme = settings.prefs.codeThemePath?.let { path ->
                runCatching { com.xnotes.format.HelixTheme.parse(java.io.File(path).readText()) }.getOrNull()
            }
            editor.applySettings()
        }
        applyPreferences(settings.prefs)
        for (editor in listOfNotNull(this, sibling)) editor.retheme()
        // Tasks carried in the settings backup are merged conflict-safely into the task index.
        val pendingTasks = java.io.File(appContext.filesDir, "tasks/import-pending.json")
        if (pendingTasks.isFile) {
            val raw = runCatching { pendingTasks.readText(Charsets.UTF_8) }.getOrNull()
            runCatching { pendingTasks.delete() }
            if (!raw.isNullOrBlank()) {
                runCatching { withContext(Dispatchers.IO) { com.xnotes.tasks.TaskStore.importJson(raw) } }
            }
        }
        return true
    }

    // --- settings backup: how the app is set up, as one zip to carry to another device ---

    /** A settings backup as read, waiting for the go-ahead to replace the settings with it. */
    class SettingsBackup internal constructor(
        internal val settings: org.json.JSONObject,
        internal val fonts: List<Pair<String, ByteArray>>,
        internal val codeTheme: Pair<String?, ByteArray>?,
        internal val keepsBuiltInCodeTheme: Boolean,
        internal val tasksJson: String? = null,
    )


    /** The settings backup in [input], or null when it is not one. IO. */
    fun readSettingsBackup(input: InputStream): SettingsBackup? = runCatching {
        var root: org.json.JSONObject? = null
        val fonts = ArrayList<Pair<String, ByteArray>>()
        var fontBytesTotal = 0L
        var theme: ByteArray? = null
        var tasksJson: String? = null
        val bounded = com.xnotes.format.BoundedZip.Reader(com.xnotes.format.BoundedZip.BACKUP)
        java.util.zip.ZipInputStream(input).use { zis ->
            while (true) {
                val entry = bounded.nextEntry(zis) ?: break
                val name = entry.name
                val wanted = name == "settings.json" || name == "code-theme.toml" || name == "theme/code.toml" ||
                    name == com.xnotes.settings.SettingsBackup.TASKS_ENTRY ||
                    (name.startsWith("fonts/") && name.count { it == '/' } == 1 && name.length > 6)
                if (wanted && !entry.isDirectory) {
                    val limit = if (name == com.xnotes.settings.SettingsBackup.TASKS_ENTRY) TASKS_ENTRY_MAX else SETTINGS_ENTRY_MAX
                    val bytes = bounded.readBytes(zis, limit)
                    when {
                        name == "settings.json" -> root = org.json.JSONObject(bytes.toString(Charsets.UTF_8))
                        name == "code-theme.toml" -> theme = bytes
                        name == "theme/code.toml" -> if (theme == null) theme = bytes
                        name == com.xnotes.settings.SettingsBackup.TASKS_ENTRY -> tasksJson = bytes.toString(Charsets.UTF_8)
                        else -> {
                            fontBytesTotal += bytes.size
                            if (fontBytesTotal > FONTS_TOTAL_MAX) return@runCatching null
                            fonts += name.removePrefix("fonts/") to bytes
                        }
                    }
                }
                bounded.drain(zis)
                zis.closeEntry()
            }
        }
        val r = root ?: return@runCatching null
        // The wrapped backup names its settings in a child; the plain zip this app also writes is
        // itself the settings and carries the same fields at the root.
        val wrapped = r.optString("format") == com.xnotes.settings.SettingsBackup.FORMAT
        val json = if (wrapped) r.optJSONObject("settings") ?: return@runCatching null else r
        val themeName = r.optString("code_theme_name").ifEmpty {
            json.optJSONObject("prefs")?.optString("code_theme_name").orEmpty()
        }.ifEmpty { null }
        SettingsBackup(json, fonts, theme?.let { themeName to it }, theme == null && !r.optBoolean("code_theme", false), tasksJson)
    }.getOrNull()

    /** Up to [max] bytes of [input], or null when it holds more. */
    private fun readAtMost(input: InputStream, max: Long): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > max) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** Up to [max] bytes of the zip entry [zis] stands at, or null when it holds more. */
    private fun readAtMost(zis: java.util.zip.ZipInputStream, max: Long): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = zis.read(buf)
            if (n < 0) break
            total += n
            if (total > max) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /**
     * Take on [backup]: everything it carries replaces what is set here, and what it leaves out
     * stays. Its fonts join the font list, and its code theme replaces the one in use.
     */
    fun applySettingsBackup(backup: SettingsBackup) {
        val merged = com.xnotes.settings.SettingsBackup.merged(settings.toJson(), backup.settings)
        val next = runCatching { Settings.fromJson(merged) }.getOrNull() ?: run {
            message = appContext.getString(R.string.err_import_settings)
            return
        }
        // Imported endpoint/provider changes invalidate any stored key that could leak to them.
        clearKeysForChangedEndpoints(settings.prefs, next.prefs)
        settings = next
        settingsRepo.save(next)
        for (editor in listOfNotNull(this, sibling)) {
            editor.applySettings()
            editor.explorerView = next.explorerView
            editor.markdownInput = next.prefs.markdownInput
            editor.mathInput = next.prefs.mathInput
            editor.slashCommands = next.prefs.slashCommands
            editor.translateCallouts = next.prefs.translateCallouts
            editor.infiniteOrNull?.let { c ->
                c.toolbarLayout = next.canvasToolbarLayout
                c.toolbarColorCount = next.toolbarColorCount
                c.showMinimap(next.canvasMinimap)
            }
            editor.republishFlow(invalidate = true)
            editor.state.invalidateAllCaches()
            editor.refreshView()
            editor.prefsVersion++
            editor.view.requestRender()
        }
        for ((name, bytes) in backup.fonts) com.xnotes.platform.FontCatalog.importFont(appContext, bytes, name)
        fontsChanged()
        backup.codeTheme?.let { (name, bytes) -> importCodeTheme(bytes, name) } ?: run { if (backup.keepsBuiltInCodeTheme) resetCodeTheme() }
        // Apply every restored preference live too (fullscreen, tabs, sync cadence, page setup, etc.).
        applyPreferences(settings.prefs)
        message = appContext.getString(R.string.settings_imported)
        // Task metadata carried by the settings archive is merged conflict-safely.
        backup.tasksJson?.takeIf { it.isNotBlank() }?.let { raw ->
            autosaveScope.launch {
                val imported = runCatching { kotlinx.coroutines.withContext(Dispatchers.IO) { com.xnotes.tasks.TaskStore.importJson(raw) } }.getOrNull()
                if (imported != null) {
                    val msg = appContext.getString(R.string.task_tasks_imported, imported.added, imported.updated, imported.keptLocal)
                    withContext(Dispatchers.Main) { message = msg }
                }
            }
        }
    }

    /** Back to the built-in dark/light code colours. */
    fun resetCodeTheme() {
        settings.prefs.codeThemePath?.let { runCatching { java.io.File(it).delete() } }
        customCodeTheme = null
        applyPreferences(settings.prefs.copy(codeThemePath = null, codeThemeName = null))
        retheme()
    }

    /** Colours changed, classification didn't: republish so frames rebuild with the new theme. */
    private fun retheme() {
        republishFlow(invalidate = true)
        onRender()
    }

    // --- user fonts (Preferences imports .ttf/.otf; notes reference them by name) ---

    val customFonts = mutableStateListOf<com.xnotes.platform.FontCatalog.Choice>().apply {
        addAll(com.xnotes.platform.FontCatalog.customFonts())
    }

    /** Adopt a font file for the pickers; reports via [message]. */
    fun importFont(bytes: ByteArray, sourceName: String?) {
        com.xnotes.platform.FontCatalog.importFont(appContext, bytes, sourceName)
            .onSuccess { message = appContext.getString(R.string.font_imported, it.id) }
            .onFailure { message = it.message ?: appContext.getString(R.string.err_import_font) }
        fontsChanged()
    }

    /** UI-facing selection changed, so recents/About/appearance previews refresh. */
    fun appIconChanged() { appIconsVersion++ }

    /** Adopt the template file at [uri], plain or packaged, reporting the outcome as a message. */
    fun importTemplate(uri: android.net.Uri) {
        val name = runCatching {
            appContext.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()?.let { com.xnotes.core.util.Paths.stem(it) }
        adoptTemplate {
            val tmp = java.io.File.createTempFile("imp", ".xtemplate", appContext.cacheDir)
            try {
                val input = appContext.contentResolver.openInputStream(uri)
                    ?: throw com.xnotes.format.TemplateFormatException(appContext.getString(R.string.err_read_file))
                input.use { src ->
                    java.io.FileOutputStream(tmp).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val n = src.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > com.xnotes.format.TemplatePackage.MAX_BYTES) {
                                throw com.xnotes.format.TemplateFormatException("template package is larger than 16 MiB")
                            }
                            out.write(buf, 0, n)
                        }
                    }
                }
                TemplateLibrary.import(tmp, name)
            } finally {
                tmp.delete()
            }
        }
    }

    /** Make a cover or page template from the picture at [uri] and add it to the library. */
    fun templateFromImage(uri: android.net.Uri, kind: com.xnotes.core.template.TemplateKind) {
        val name = runCatching {
            appContext.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()?.let { com.xnotes.core.util.Paths.stem(it) } ?: "Picture"
        adoptTemplate {
            val image = java.io.File.createTempFile("img", null, appContext.cacheDir)
            try {
                appContext.contentResolver.openInputStream(uri)?.use { src -> java.io.FileOutputStream(image).use { src.copyTo(it) } }
                    ?: throw com.xnotes.format.TemplateFormatException(appContext.getString(R.string.err_read_file))
                val pkg = TemplateLibrary.packageFromImage(image, kind, name)
                try {
                    TemplateLibrary.import(pkg, name)
                } finally {
                    pkg.delete()
                }
            } finally {
                image.delete()
            }
        }
    }

    /** The key of the template last added to the library, so a picker that asked for it can select it. */
    var adoptedTemplate by mutableStateOf<String?>(null)
        private set

    /** Run [work] off the main thread, then report it and refresh the pickers. */
    private fun adoptTemplate(work: () -> TemplateLibrary.Entry) {
        autosaveScope.launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching(work) }
            result
                .onSuccess {
                    message = appContext.getString(R.string.template_imported, it.template.name)
                    TemplateLibraryUi.version++
                    adoptedTemplate = it.key
                }
                .onFailure { message = appContext.getString(R.string.err_import_template, it.message ?: "") }
        }
    }

    /** Forget an imported template. Notes that use it keep drawing it from their own copy. */
    fun removeTemplate(key: String) {
        autosaveScope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { TemplateLibrary.remove(key) }
            TemplateLibraryUi.version++
        }
    }

    /** Add a template this note carries, but the library lacks, to the library. */
    fun keepNoteTemplate(key: String) {
        val pkg = state.document.templatePackages[key]
        val text = state.document.templates[key]
        when {
            pkg != null -> adoptTemplate { TemplateLibrary.import(pkg, null) }
            text != null -> adoptTemplate { TemplateLibrary.importText(text) }
        }
    }

    /** The templates of [kind] to offer: the library's, then any this note carries that the library lacks. */
    fun templateChoices(kind: com.xnotes.core.template.TemplateKind = com.xnotes.core.template.TemplateKind.PAGE): List<TemplateLibrary.Entry> {
        val lib = TemplateLibrary.all().filter { it.template.kind == kind }
        val known = TemplateLibrary.all().mapTo(HashSet()) { it.key }
        val doc = state.document
        val carried = (doc.templates.keys + doc.templatePackages.keys).mapNotNull { key ->
            if (key in known) return@mapNotNull null
            val t = TemplateLibrary.template(doc, key)?.takeIf { it.kind == kind } ?: return@mapNotNull null
            TemplateLibrary.Entry(key, t, doc.templates[key].orEmpty(), TemplateLibrary.Source.NOTE, doc.templatePackages[key])
        }
        return lib + carried.sortedBy { it.template.name.lowercase() }
    }

    /** Re-read the template library from the notes folder off the main thread, then refresh the pickers. */
    private fun reloadTemplateLibrary() {
        val root = browseRoot
        autosaveScope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                TemplateLibrary.reload(root?.let { TemplateStore(it) })
            }
            TemplateLibraryUi.version++
        }
    }

    /** The notes folder's `.xnote/templates/`, through the same SAF calls as the other sidecar files. */
    private inner class TemplateStore(private val root: String) : TemplateLibrary.Store {
        private val tree = android.net.Uri.parse(root)
        private val resolver get() = appContext.contentResolver

        private fun dir(create: Boolean): String? {
            val side = sidecarDir(tree, browseRootDocId(root), create) ?: return null
            findChildDocId(tree, side, TEMPLATES_DIR, dir = true)?.let { return it }
            if (!create) return null
            val made = createChildUri(root, side, android.provider.DocumentsContract.Document.MIME_TYPE_DIR, TEMPLATES_DIR, isDir = true) ?: return null
            return android.provider.DocumentsContract.getDocumentId(made)
        }

        override fun list(): List<TemplateLibrary.StoredFile> {
            val dirId = dir(create = false) ?: return emptyList()
            val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, dirId)
            val out = ArrayList<TemplateLibrary.StoredFile>()
            resolver.query(
                childrenUri,
                arrayOf(
                    android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getString(2) == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val id = c.getString(1)
                    val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    val sidecar = sidecarDir(tree, browseRootDocId(root), create = false)
                    val sealed = sidecar != null && (isVaultUri(uri.toString()) || sidecarSealed(tree, dirId))
                    out += TemplateLibrary.StoredFile(id, c.getString(0) ?: continue) {
                        if (sealed) openDocumentStream(uri.toString()) else resolver.openInputStream(uri)
                    }
                }
            }
            return out
        }

        override fun write(name: String, from: java.io.File): String? {
            val dirId = dir(create = true) ?: return null
            val made = createChildUri(root, dirId, "application/octet-stream", name, isDir = false) ?: return null
            val ok = when (writeSealed(made.toString()) { out -> from.inputStream().use { it.copyTo(out) } }) {
                SealedWrite.FAILED -> false
                SealedWrite.DONE -> true
                SealedWrite.NOT_VAULT -> runCatching {
                    resolver.openOutputStream(made, "wt")?.use { out -> from.inputStream().use { it.copyTo(out) } } != null
                }.getOrDefault(false)
            }
            if (!ok) { runCatching { android.provider.DocumentsContract.deleteDocument(resolver, made) }; return null }
            return android.provider.DocumentsContract.getDocumentId(made)
        }

        override fun delete(handle: String): Boolean =
            android.provider.DocumentsContract.deleteDocument(resolver, android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, handle))
    }

    fun templateFor(key: String): com.xnotes.core.template.Template? = TemplateLibrary.template(state.document, key)

    /** The note's resolution: content px per inch, for turning template mm into the style's px. */
    val documentDpi: Int get() = state.document.dpi

    /** The current page's size in mm, for template previews. */
    val currentPageMm: Pair<Double, Double>
        get() {
            val p = state.document.pages.getOrNull(state.currentPageIndex()) ?: return 210.0 to 297.0
            val k = 25.4 / state.document.dpi
            return p.width * k to p.height * k
        }

    fun removeCustomFont(face: FontFace) {
        com.xnotes.platform.FontCatalog.removeCustomFont(face)
        fontsChanged()
    }

    /**
     * The bar's equation control: selected text becomes the formula it spells.
     * Plain maths ("lim x->0 sin(x)/x") is rewritten as LaTeX first; text that
     * already is LaTeX is kept. With nothing selected there is nothing to set,
     * so it says so rather than leaving a placeholder the caret has already
     * stepped out of.
     */
    fun flowToggleMath() {
        if (mathKeyboardShown) {
            setMathKeyboard(false)
            flowSelTick++
            return
        }
        if (!flowText.active) {
            // A selected rich text box opens for typing first; with only the Text tool armed,
            // start a caret at the end of the flow so the maths keyboard has somewhere to type.
            if (styledBox() != null) {
                controller.editSelectedText()
            } else if (tool == Tool.TEXT && !controller.isEditingText) {
                startFlowMathSession()
            }
        }
        if (!flowText.active) return
        val sel = flowText.selection.normalized()
        // With nothing selected the button starts a formula at the caret, typed on the maths keyboard.
        if (sel.collapsed) {
            flowText.pendingStyle = flowCaretStyle().copy(math = true)
            setMathKeyboard(true)
            flowSelTick++
            return
        }
        val on = !flowCaretStyle().math
        flowText.flushBurst()
        if (on && sel.start.para == sel.end.para) {
            val plain = liveFlow.paragraphs[sel.start.para].plainText().substring(sel.start.offset, sel.end.offset)
            // Spaces around the selection stay outside the formula, as plain text.
            val from = sel.start.offset + (plain.length - plain.trimStart().length)
            val to = sel.end.offset - (plain.length - plain.trimEnd().length)
            if (to > from) {
                val range = FlowRange(FlowPos(sel.start.para, from), FlowPos(sel.start.para, to))
                val ed = FlowEditor(liveFlow)
                val style = ed.styleAtRangeStart(range).copy(math = true)
                val (cmd, caret) = ed.replaceRange(range, PlainMath.toLatex(plain.trim()), style)
                flowText.mirrorStale = true
                flowText.commitEdit(cmd, caret)
                flowSelTick++
                setMathKeyboard(true)
                return
            }
        }
        flowText.commitEdit(
            FlowEditor(liveFlow).setCharStyle(sel) { it.copy(math = on) },
            null,
        )
        flowSelTick++
    }

    /** Ensure the inline flow has a paragraph and a live caret to receive maths-keyboard input. */
    private fun startFlowMathSession() {
        if (flowText.active) return
        if (flowText.box != null) flowText.retarget(null)
        val flow = liveFlow
        if (flow.paragraphs.isEmpty()) {
            val cmd = FlowEditor(flow).insertParagraphs(0, listOf(Paragraph()))
            history.push(cmd)
            state.document.dirty = true
            republishFlow(invalidate = true)
            refreshContent()
        }
        flowText.startSession(FlowRange.caret(flow.endPos()))
        flowText.ensureCaretVisible()
    }

    /** Switches the formula under the caret, or the selected ones, between inline and display (a line of its own). */
    fun flowToggleMathDisplay() {
        if (!flowText.active) return
        val flow = liveFlow
        val sel = flowText.selection.normalized().let { if (it.collapsed) mathRunAt(flow, it.start) ?: return else it }
        val display = !FlowEditor(flow).styleAtRangeStart(sel).mathDisplay
        flowText.flushBurst()
        flowText.commitEdit(FlowEditor(flow).setCharStyle(sel) { if (it.math) it.copy(mathDisplay = display) else it }, null)
        flowSelTick++
    }

    private fun mathRunAt(flow: com.xnotes.core.text.TextFlow, pos: FlowPos): FlowRange? {
        val para = flow.paragraphs.getOrNull(pos.para) ?: return null
        var at = 0
        for (run in para.runs) {
            val end = at + run.text.length
            if (run.style.math && pos.offset in at..end) return FlowRange(FlowPos(pos.para, at), FlowPos(pos.para, end))
            at = end
        }
        return null
    }

    /** The maths keyboard stands in for the soft keyboard while a formula is typed into the flow. */
    var mathKeyboardShown by mutableStateOf(false)
        private set

    fun setMathKeyboard(on: Boolean) {
        if (mathKeyboardShown == on) return
        mathKeyboardShown = on
        // Text typed after the formula is plain again.
        if (!on && flowText.active) flowText.pendingStyle = flowCaretStyle().copy(math = false, mathDisplay = false)
        flowInput.imeSuppressed = on
    }

    /** Type a maths key's [template] into the formula at the caret, the cursor landing at its `#`. */
    fun flowMathKey(template: String) {
        if (!flowText.active) return
        val sel = flowText.selection.normalized()
        val para = liveFlow.paragraphs.getOrNull(sel.start.para) ?: return
        val plain = para.plainText()
        val selected = if (sel.start.para == sel.end.para) plain.substring(sel.start.offset, sel.end.offset) else ""
        val (text, cursor) = latexInsertion(plain.substring(0, sel.start.offset), selected, template)
        val style = flowCaretStyle().copy(math = true)
        flowText.mirrorStale = true
        flowText.applyReplace(sel, text, style)
        flowText.setSelection(FlowRange.caret(FlowPos(sel.start.para, sel.start.offset + cursor)))
        flowText.pendingStyle = style
        flowInput.reconcile()
        flowSelTick++
    }

    fun flowMathBackspace() {
        if (!flowText.active) return
        val sel = flowText.selection.normalized()
        val flow = liveFlow
        val range = when {
            !sel.collapsed -> sel
            sel.start.offset > 0 -> FlowRange(FlowPos(sel.start.para, sel.start.offset - 1), sel.start)
            sel.start.para > 0 -> FlowRange(FlowPos(sel.start.para - 1, flow.paragraphs[sel.start.para - 1].length), sel.start)
            else -> return
        }
        flowText.mirrorStale = true
        flowText.applyReplace(range, "")
        flowInput.reconcile()
        flowSelTick++
    }

    fun flowMathEnter() {
        if (!flowText.active) return
        flowText.mirrorStale = true
        flowText.applyReplace(flowText.selection.normalized(), "\n")
        flowInput.reconcile()
        flowSelTick++
    }

    /** Step the caret [by] characters within its paragraph (or onto the neighbouring one). */
    fun flowMathMove(by: Int) {
        if (!flowText.active) return
        val flow = liveFlow
        val at = flowText.selection.normalized().let { if (by < 0) it.start else it.end }
        val len = flow.paragraphs.getOrNull(at.para)?.length ?: return
        val next = when {
            at.offset + by in 0..len -> FlowPos(at.para, at.offset + by)
            by < 0 && at.para > 0 -> FlowPos(at.para - 1, flow.paragraphs[at.para - 1].length)
            by > 0 && at.para < flow.paragraphs.size - 1 -> FlowPos(at.para + 1, 0)
            else -> at
        }
        flowText.setSelection(FlowRange.caret(next))
        flowText.pendingStyle = flowCaretStyle().copy(math = true)
        flowSelTick++
    }

    /**
     * Put [latex] in at the caret as a formula, drawn as one straight away. The
     * caret lands against its closing edge, which is outside it, so the next key
     * types beside the equation rather than into its LaTeX. the caret
     * lands against its closing edge, which is where the source would otherwise
     * open, and the next key types beside it rather than into it.
     */
    fun flowInsertMath(latex: String) {
        if (!flowText.active) return
        val text = PlainMath.toLatex(latex)
        if (text.isEmpty() || '\n' in text) return
        flowText.flushBurst()
        flowText.mirrorStale = true
        val at = flowText.selection.normalized().start
        val (cmd, caret) = FlowEditor(liveFlow).insertText(at, text, CharStyle(math = true))
        flowText.commitEdit(cmd, caret)
        flowText.pendingStyle = CharStyle.DEFAULT
        flowSelTick++
    }

    /**
     * The formula open in the frame that is currently published, packed as
     * paragraph and offset, or -1. Set by [republishFlow] from the state it
     * actually laid out, so a caret move can tell whether what is on screen still
     * matches where the caret is.
     */
    private var revealedMath = -1L

    /** The same for the text box being typed in, which lays its own text out. */
    private var boxRevealedMath = -1L

    /**
     * The formula an arrow key stepped into at one of its edges, or -1. A formula's
     * edge offset is two places at once: beside the equation, and at the very end
     * (or start) of its LaTeX. Nothing in the position tells them apart, so which
     * one the caret is at is where it came from, and this is that memory.
     */
    private var mathHeld = -1L

    private fun packMath(para: Int, start: Int): Long = (para.toLong() shl 32) or start.toLong()

    /**
     * Which formula the caret is inside right now, as a single comparable value,
     * so a caret move can tell whether the paragraph needs shaping again. Inside
     * means strictly within it, or at an edge the caret was stepped onto.
     */
    private fun revealedMathKey(): Long {
        if (!flowText.active) return -1L
        val sel = flowText.selection.normalized()
        // Selecting over a formula is not editing it, and a drag whose end walks
        // through one would otherwise re-shape the flow on every pointer move.
        if (!sel.collapsed) return -1L
        val para = liveFlow.paragraphs.getOrNull(sel.start.para) ?: return -1L
        val held = if ((mathHeld ushr 32).toInt() == sel.start.para) (mathHeld and 0xFFFFFFFFL).toInt() else -1
        val start = MathCaret.revealed(para, sel.start.offset, held)
        return if (start < 0) -1L else packMath(sel.start.para, start)
    }

    /** The math run the caret is inside, as its char offset into [para], or -1. */
    private fun revealedMathIn(para: Paragraph): Int {
        val key = revealedMathKey()
        if (key < 0L) return -1
        if (liveFlow.paragraphs.getOrNull((key ushr 32).toInt()) !== para) return -1
        return (key and 0xFFFFFFFFL).toInt()
    }

    /** True while the caret still lies within the formula [mathHeld] names. */
    private fun heldMathHoldsCaret(): Boolean {
        if (mathHeld < 0L) return false
        val sel = flowText.selection
        if (!sel.collapsed || (mathHeld ushr 32).toInt() != sel.start.para) return false
        val para = liveFlow.paragraphs.getOrNull(sel.start.para) ?: return false
        return MathCaret.holds(para, sel.start.offset, (mathHeld and 0xFFFFFFFFL).toInt())
    }

    /**
     * Spend an arrow press stepping into the formula the caret is standing at the
     * edge of, instead of moving past it. Going left that edge is its end, going
     * right its start, so either way the press lands the caret at the near end of
     * the LaTeX with the source open. True when the press was spent doing it.
     */
    private fun stepIntoMath(delta: Int): Boolean {
        if (!flowText.active) return false
        val sel = flowText.selection
        if (!sel.collapsed) return false
        val para = liveFlow.paragraphs.getOrNull(sel.start.para) ?: return false
        val start = MathCaret.edgeAt(para, sel.start.offset, delta)
        if (start < 0) return false
        val key = packMath(sel.start.para, start)
        // Already inside: the press belongs to walking through the LaTeX.
        if (mathHeld == key) return false
        settleMathEdge(key)
        return true
    }

    /**
     * Spend an arrow press stepping back out of the formula the caret is held in,
     * when the press would otherwise carry it past the far edge. The caret stays
     * where it is and the formula is drawn again, so leaving reads the same way
     * round as arriving did. True when the press was spent doing it.
     */
    private fun stepOutOfMath(delta: Int): Boolean {
        if (mathHeld < 0L || !flowText.active) return false
        val sel = flowText.selection
        if (!sel.collapsed || (mathHeld ushr 32).toInt() != sel.start.para) return false
        val para = liveFlow.paragraphs.getOrNull(sel.start.para) ?: return false
        val held = (mathHeld and 0xFFFFFFFFL).toInt()
        if (MathCaret.exitAt(para, sel.start.offset, delta, held) < 0) return false
        settleMathEdge(-1L)
        return true
    }

    /**
     * Take up [held] and lay the paragraph out for it. Crossing a formula's edge
     * changes what the caret means as surely as moving it does, so the armed
     * style goes the way [FlowTextController.placeCaret] sends it: a caret that
     * has just stepped into a formula must type into the formula, not carry in
     * the style that was waiting for it to type beside one.
     */
    private fun settleMathEdge(held: Long) {
        mathHeld = held
        flowText.pendingStyle = null
        republishFlow(invalidate = true)
        flowSelTick++
        onRender()
    }

    /**
     * The style typing at [pos] must take, or null to let the flow decide. Only
     * the held edge needs saying: everywhere else the run under the caret already
     * answers it, and this is the one place position alone cannot.
     */
    private fun mathStyleAt(pos: FlowPos): CharStyle? {
        if (mathHeld < 0L || (mathHeld ushr 32).toInt() != pos.para) return null
        val para = liveFlow.paragraphs.getOrNull(pos.para) ?: return null
        return MathCaret.heldStyle(para, pos.offset, (mathHeld and 0xFFFFFFFFL).toInt())
    }

    /**
     * The maths renderer arrived. Until it does every formula measures as its own
     * source, so anything already on screen has to re-shape now that it will set.
     */
    fun refreshFlowMath() {
        val flowMath = state.document.flow.paragraphs.any { p -> p.runs.any { it.style.math } }
        val boxMath = state.document.pages.any { page -> page.items.any { it is TextItem && it.math } }
        if (!flowMath && !boxMath) return
        if (flowMath) state.document.flow.reshapeAll()
        for (page in state.document.pages) for (item in page.items) {
            if (item is TextItem && item.flow.paragraphs.any { p -> p.runs.any { it.style.math } }) item.reflow()
        }
        republishFlow(invalidate = true)
        state.invalidateAllCaches()
        onRender()
    }

    /** Font resolution moved under open content: re-shape, re-bake, re-list. */
    private fun fontsChanged() {
        customFonts.clear()
        customFonts.addAll(com.xnotes.platform.FontCatalog.customFonts())
        invalidateComposeFamilies()
        state.document.flow.reshapeAll()
        republishFlow(invalidate = true)
        state.invalidateAllCaches()
        refreshContent()
        onRender()
    }

    val flowHasSelection: Boolean get() = !flowText.selection.collapsed

    fun flowCut() = flowCopySelection(cut = true)

    fun flowCopy() = flowCopySelection(cut = false)

    fun flowDeleteSelection() {
        val sel = flowText.selection.normalized()
        if (!sel.collapsed) flowText.replaceExternal(sel, "")
    }

    private fun flowCopySelection(cut: Boolean) {
        val sel = flowText.selection.normalized()
        if (sel.collapsed) return
        val flow = liveFlow
        val text = CellIndex(flow.paragraphs).textOf(flow.paragraphs, sel)
        val cm = appContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as? android.content.ClipboardManager ?: return
        com.xnotes.platform.SystemClipboard.putText(cm, "xnotes text", text)
        if (cut) flowText.replaceExternal(sel, "")
    }

    /**
     * Backspace at the start of a paragraph strips one block property (an empty
     * code line, a list marker, a heading, then an indent) instead of deleting
     * anything: see [InputRules.forBackspace]. Also the only way out for an empty
     * code line at the very start of the document, where there is no preceding
     * character to merge into. At a table edge it never merges across: a cell's
     * first line stays put, and the line after a table steps into its last cell.
     * Returns true when it applied.
     */
    fun flowBackspaceSpecial(): Boolean {
        if (!flowText.active) return false
        val sel = flowText.selection.normalized()
        if (!sel.collapsed || sel.start.offset != 0) return false
        val flow = liveFlow
        if (sel.start.para !in flow.paragraphs.indices) return false
        val rule = InputRules.forBackspace(flow, sel.start)
            ?: return flowTableEdge(sel.start.para, forward = false)
        flowText.flushBurst()
        val result = InputRules.apply(flow, sel.start, rule)
        flowText.commitEdit(result.command, result.caret)
        flowText.pendingStyle = result.pending
        return true
    }

    /**
     * Forward delete at the end of a line whose NEXT line is a block (list item,
     * checkbox, code): the line is prepended into the block, which keeps its
     * paragraph properties, instead of the block being flattened into a plain
     * line. Only fires when the current line is not itself a block, so merging
     * two list items keeps the current item's state. Returns true when it applied.
     */
    fun flowForwardDeleteSpecial(): Boolean {
        if (!flowText.active) return false
        val sel = flowText.selection.normalized()
        if (!sel.collapsed) return false
        val flow = liveFlow
        val para = flow.paragraphs.getOrNull(sel.start.para) ?: return false
        if (sel.start.offset < para.length) return false
        if (flowTableEdge(sel.start.para, forward = true)) return true
        if (para.list != ListKind.NONE || para.codeLang != null) return false
        val next = flow.paragraphs.getOrNull(sel.start.para + 1) ?: return false
        if (next.list == ListKind.NONE && next.codeLang == null) return false
        flowText.flushBurst()
        val range = FlowRange(FlowPos(sel.start.para, para.length), FlowPos(sel.start.para + 1, 0))
        val (cmd, caret) = FlowEditor(flow).replaceRange(range, "", adoptEndProps = true)
        flowText.commitEdit(cmd, caret)
        return true
    }

    /**
     * A delete at the edge of paragraph [p] that would merge across a table boundary:
     * refused at a cell's own edge, turned into a step into the table from the body
     * line beside it. Returns true when the key is spent.
     */
    private fun flowTableEdge(p: Int, forward: Boolean): Boolean {
        val flow = liveFlow
        val cells = CellIndex(flow.paragraphs)
        val block = cells.blockAt(p)
        if (block != null) {
            val cell = cells.cellAt(p)
            return p == if (forward) block.cellLastPara(cell) else block.cellFirstPara(cell)
        }
        val neighbour = if (forward) p + 1 else p - 1
        if (!cells.inTable(neighbour)) return false
        flowText.placeCaret(FlowPos(neighbour, if (forward) 0 else flow.paragraphs[neighbour].length))
        return true
    }

    /**
     * Tab / Shift+Tab in a table: select the next / previous cell's text; Tab in the
     * last cell appends a row. False outside tables (the key types a tab).
     */
    private fun flowTabCell(back: Boolean): Boolean {
        val flow = liveFlow
        val cells = CellIndex(flow.paragraphs)
        val p = flowText.selection.end.para
        val block = cells.blockAt(p) ?: return false
        val target = cells.cellAt(p) + if (back) -1 else 1
        if (target < 0) return true
        flowText.flushBurst()
        if (target >= block.cellCount) {
            val (cmd, caret) = TableEditor(flow).insertRow(block.table, block.rows) ?: return true
            flowText.commitEdit(cmd, caret)
            return true
        }
        val last = block.cellLastPara(target)
        flowText.setSelection(FlowRange(FlowPos(block.cellFirstPara(target), 0), FlowPos(last, flow.paragraphs[last].length)))
        flowText.ensureCaretVisible()
        return true
    }

    private fun flowDeleteKey(forward: Boolean) {
        if (!forward && flowBackspaceSpecial()) return
        if (forward && flowForwardDeleteSpecial()) return
        val sel = flowText.selection.normalized()
        if (!sel.collapsed) {
            flowText.applyReplace(sel, "")
            return
        }
        // Deleting into a drawn formula opens it first. The key travels the same
        // way an arrow does, so it steps onto the edge the same way: otherwise it
        // would eat a character of LaTeX with nothing on screen to show for it,
        // and the equation would quietly become a different one.
        if (stepIntoMath(if (forward) 1 else -1)) return
        val flow = liveFlow
        val g = flow.globalOffset(sel.start)
        val range = if (forward) {
            if (g >= flow.globalOffset(flow.endPos())) return
            FlowRange(sel.start, flow.posAtGlobal(g + 1))
        } else {
            if (g <= 0) return
            FlowRange(flow.posAtGlobal(g - 1), sel.start)
        }
        flowText.applyReplace(range, "")
    }

    private fun flowMoveHorizontal(delta: Int, extend: Boolean) {
        // A formula's edges are stepped onto, not over: one press to come out of
        // the source, one to go in. Out is tried first, or a caret held at an edge
        // shared with the next formula would step straight from one into the other.
        if (!extend && stepOutOfMath(delta)) return
        if (!extend && stepIntoMath(delta)) return
        val flow = liveFlow
        val at = flowText.selection.end
        val text = flow.paragraphs.getOrNull(at.para)?.plainText()
        if (text != null && (if (delta > 0) at.offset < text.length else at.offset > 0)) {
            flowMoveTo(FlowPos(at.para, com.xnotes.core.text.Graphemes.step(text, at.offset, delta)), extend)
            return
        }
        val g = (flow.globalOffset(at) + delta)
            .coerceIn(0, flow.globalOffset(flow.endPos()))
        flowMoveTo(flow.posAtGlobal(g), extend)
    }

    private fun flowMoveWord(forward: Boolean, extend: Boolean) {
        val flow = liveFlow
        flowMoveTo(wordBoundary(flow, flowText.selection.end, forward), extend)
    }

    private fun flowDeleteWord(forward: Boolean) {
        val sel = flowText.selection.normalized()
        if (!sel.collapsed) {
            flowText.applyReplace(sel, "")
            return
        }
        val flow = liveFlow
        val to = wordBoundary(flow, sel.start, forward)
        if (to == sel.start) return
        val range = if (forward) FlowRange(sel.start, to) else FlowRange(to, sel.start)
        flowText.applyReplace(range, "")
    }

    private fun flowMoveVertical(dir: Int, extend: Boolean) {
        val pos = flowText.surface.frame?.moveVertical(flowText.selection.end, dir) ?: return
        flowMoveTo(pos, extend)
    }

    private fun flowLineEdge(start: Boolean, extend: Boolean) {
        val pos = flowText.surface.frame?.lineEdge(flowText.selection.end, start) ?: return
        flowMoveTo(pos, extend)
    }

    private fun flowMoveTo(pos: FlowPos, extend: Boolean) {
        if (extend) {
            flowText.setSelection(FlowRange(flowText.selection.start, pos))
        } else {
            flowText.placeCaret(pos)
        }
        flowText.ensureCaretVisible()
    }

    /** Feeder C entry point: route stylus side-button key presses (Bluetooth/USI pens) to the
     *  controller's held latch, and the vendor double-tap/click keycodes to their gesture handlers;
     *  a held key that can also be clicked goes to both. Returns true when consumed, so the host
     *  swallows the key. */
    fun onStylusButtonKey(e: android.view.KeyEvent): Boolean {
        if (e.keyCode == penDoubleTapKeycode) return onPenDoubleTapKey(e)
        if (e.keyCode in penButtonTapKeycodes) return onPenButtonTapKey(e)
        val down = when (e.action) {
            android.view.KeyEvent.ACTION_DOWN -> true
            android.view.KeyEvent.ACTION_UP -> false
            else -> return false
        }
        // A canvas is on top: the same key stream drives its pen, so a Bluetooth or USI side
        // button behaves there exactly as it does on a note. A press and release with the pen
        // over the page is also a click (see [SideButtonClicks]).
        if (canvasOpen) return infinite.onStylusButtonKey(e.keyCode, down).also { if (it) infinite.view.sideButton.onKey(e.eventTime) }
        return controller.onStylusButtonKey(e.keyCode, down).also { if (it) view.sideButton.onKey(e.eventTime) }
    }

    // Pens with no side button (e.g. Huawei M-Pencil) report a barrel double-tap as a vendor key
    // code with no standard mapping (718). One physical double-tap arrives as two quick presses, so
    // a pair within the window fires the mapped gesture once. Consumed only when the gesture is set.
    private val penDoubleTapKeycode = 718
    private val penDoubleTapMs = 600L
    private var lastPenTapMs = 0L
    private fun onPenDoubleTapKey(e: android.view.KeyEvent): Boolean {
        if (preferences.stylusDoubleTap == "none") return false
        if (e.action == android.view.KeyEvent.ACTION_DOWN) {
            val t = e.eventTime
            if (lastPenTapMs != 0L && t - lastPenTapMs <= penDoubleTapMs) {
                lastPenTapMs = 0L
                dispatchTapGesture(preferences.stylusDoubleTap)
            } else {
                lastPenTapMs = t
            }
        }
        return true
    }

    // Some pens report the side button as a momentary vendor key click, not a held state, so it can't
    // drive the hold latch; fire the mapped gesture once per click, on the down, or on the up when
    // no down came. HONOR Magic-Pencil 4s -> 333. Lenovo Tab Pen Plus has one button whose firmware
    // sends a Lenovo code per gesture (600-604), nearly always as a lone up.
    // Redmi Smart Pen sends its two buttons as the plain page keys, so 92/93 stay claimable by a
    // hardware keyboard: an unmapped button falls through and still pages the note. Its page down
    // is the second button; every other code is the first.
    private val penButtonTapKeycodes = setOf(333, 600, 601, 602, 603, 604, 92, 93)
    private var penTapDownCode = 0
    private fun onPenButtonTapKey(e: android.view.KeyEvent): Boolean {
        val action =
            if (e.keyCode == android.view.KeyEvent.KEYCODE_PAGE_DOWN) preferences.stylusButton2Tap else preferences.stylusButtonTap
        if (action == "none") return false
        when (e.action) {
            android.view.KeyEvent.ACTION_DOWN -> {
                penTapDownCode = e.keyCode
                dispatchTapGesture(action)
            }
            android.view.KeyEvent.ACTION_UP ->
                if (penTapDownCode == e.keyCode) penTapDownCode = 0 else dispatchTapGesture(action)
        }
        return true
    }

    // Held side buttons whose hardware also reports a quick click, so the user gets both (see
    // ButtonClick): a click runs the side button's tap action. OnePlus Pad Go 2 Stylo -> F21;
    // Xiaomi Focus Pen Pro, which has no button, sends its pinch -> BUTTON_7.
    private val penButtonClickKeycodes = setOf(
        android.view.KeyEvent.KEYCODE_F21,
        com.xnotes.canvas.InteractionController.FOCUS_PEN_PRO_PINCH_KEYCODE,
    )
    private fun onPenButtonClick(e: android.view.KeyEvent) {
        val clicks = StylusButtonLatch.clicks
        if (e.action == android.view.KeyEvent.ACTION_DOWN) {
            if (e.repeatCount == 0 && preferences.stylusButtonTap != "none") clicks.onPress(e.downTime)
        } else if (clicks.onRelease(e.eventTime) && !e.isCanceled) {
            dispatchTapGesture(preferences.stylusButtonTap)
        }
    }

    fun newNote() {
        cancelOpenInProgress() // a blank note replaces whatever a slower tab open was loading
        forgetUntitledChat()
        AudioRecording.stopFor(this) // closing the note places its recording
        AudioPlayback.closeFor(this)
        saveViewState()
        saveTabUiState() // the outgoing tab keeps its chrome; the blank note starts with the defaults
        flushAutosave()
        val wasSealed = openVaultId != null
        autosaveUri = null
        openVaultId = null
        vaultPrompt = null
        pendingVaultOpen = null
        if (wasSealed) clearSessionsSecure()
        state.document = blankDocument().also { stampNewNoteDefaults(it) }
        com.xnotes.share.companion.CompanionEditors.track(this, null)
        rebuildPdfSource() // close the outgoing note's PDF source (a blank note has none)
        adoptOpenPdf(state.document) // and reclaim its temp PDF file now it's released
        history.clear()
        controller.clearSelection()
        controller.resetGestureState() // drop the outgoing note's fling/elastic so it can't bleed in
        clearPageSelection()
        state.invalidateAllCaches()
        state.relayout()
        installInitialView(null) // a fresh in-memory note: fit width
        restoreTabUiState(null) // and default chrome — never the last tab's
        refreshContent()
        view.requestRender()
        noteOpen = true // push the editor on top of backstage
        nowShowing()
    }

    // --- split view ---
    //
    // A split is two editors side by side, one per open file, each with its own toolbar. The primary
    // editor owns the arrangement (the secondary is a plain second instance that knows nothing about
    // it) and also owns the app-level chrome, so the backstage underneath always talks to the
    // primary. Which panes are drawn follows straight from [noteOpen]: both open is a split, one open
    // is that pane full-screen, neither is the backstage. Closing a pane is just its own [goHome].

    /** The second pane's editor while a split is open, else null. Only ever set on the primary. */
    var secondary: Editor? by mutableStateOf(null)
        private set

    /** The other pane's editor, from either side, while a split is open. */
    var sibling: Editor? = null
        private set

    /** The divider position, as the first pane's share of the split axis. */
    var splitRatio by mutableStateOf(0.5f)

    /** The pane that keyboard shortcuts and the file/export actions act on. */
    var focusedPane by mutableStateOf(Pane.PRIMARY)

    /** True while two panes are open together. */
    val inSplit: Boolean get() = secondary?.noteOpen == true && noteOpen

    /** The editor a note-scoped action should run against: the focused pane while both are open,
     *  otherwise whichever pane still has a note. */
    val active: Editor
        get() {
            val other = secondary ?: return this
            if (focusedPane == Pane.SECONDARY && other.noteOpen) return other
            if (!noteOpen && other.noteOpen) return other
            return this
        }

    /** Every pane with a note open, first pane first. Empty on the backstage. */
    val openPanes: List<Editor>
        get() = listOfNotNull(takeIf { it.noteOpen }, secondary?.takeIf { it.noteOpen })

    /** Build the second pane on first use. It shares the temp dirs and the live settings with this
     *  one, and keeps its own document, history, canvas and session slot. */
    fun secondaryPane(): Editor = secondary ?: Editor(viewContext, Pane.SECONDARY).also {
        it.keyActions = keyActions // the shortcuts already resolve their target pane themselves
        it.onSetAside = onSetAside
        it.onShowing = onShowing
        it.sibling = this
        sibling = it
        secondaryStarted = false
        secondary = it
    }

    /** Give up on a second pane whose file never opened, so a failed split leaves no stray editor. */
    fun abandonSecondary() {
        val other = secondary ?: return
        if (other.noteOpen) return
        secondaryStarted = true // it is not coming, so let the release go through
        releaseClosedSecondary()
    }

    /** Give [pane] the keyboard and the file actions. */
    fun focusPane(pane: Pane) {
        if (focusedPane == pane) return
        val next = if (pane == Pane.PRIMARY) this else secondary
        // Opening a split requests primary focus before its asynchronous file load completes.
        if (inSplit && preferences.sharedSplitToolbars && next != null) active.transferSplitToolsTo(next)
        focusedPane = pane
        tabsOrNull?.focused(pane)
    }

    /** Set once the second pane has actually had a document pushed onto it, so it is not released in
     *  the moment between being built and its file finishing its off-thread read. */
    private var secondaryStarted = false

    /**
     * Drop the second pane once it has no note open, releasing its canvas and GL surfaces. Called by
     * the shell after a pane closes; a no-op while the split is live or still loading.
     */
    fun releaseClosedSecondary() {
        val other = secondary ?: return
        if (other.noteOpen) { secondaryStarted = true; return }
        if (!secondaryStarted) return
        secondaryStarted = false
        com.xnotes.platform.MathRendering.removeListener(other.mathLanded)
        other.sibling = null
        sibling = null
        secondary = null
        focusedPane = Pane.PRIMARY
    }

    // --- tabs ---
    //
    // A pane shows one tab's document at a time. The rest are set aside as [Parked] (the model and
    // its undo, their caches let go) or kept only by name until they are opened again.

    private var tabsOrNull: OpenTabs? = null

    /** The open files as tabs; one set for the app, held by the primary editor. */
    val tabs: OpenTabs get() = app.let { p -> p.tabsOrNull ?: OpenTabs(p).also { p.tabsOrNull = it; it.enabled = p.settings.prefs.openInTabs } }

    private var trayOrNull: Tray? = null

    /** The top bar's tray; one for the app, held by the primary editor. */
    val tray: Tray get() = app.let { p ->
        p.trayOrNull ?: Tray(
            com.xnotes.platform.JsonStore(java.io.File(p.filesDir, "tray.json")),
            com.xnotes.cast.Cast(p.view.context) { p.active },
        ).also { p.trayOrNull = it }
    }

    /** The name the provider gives the file at [uri]. */
    fun displayNameOf(uri: String): String? =
        android.net.Uri.parse(uri).let { u -> if (u.scheme == "file") u.lastPathSegment else queryDisplayName(u) }

    /** Told of the document this pane lets go when another takes its place: with tabs it is set aside, not closed. */
    var onSetAside: ((Editor, Parked) -> Unit)? = null

    /** Told whenever this pane starts showing a document. */
    var onShowing: ((Editor) -> Unit)? = null

    /** Whether the pane holds a document of its own, rather than the blank page between two. */
    private var holding = false

    private fun nowShowing() {
        holding = true
        onShowing?.invoke(this)
        shownUri?.takeIf { it.isNotBlank() }?.let { uri ->
            autosaveScope.launch(Dispatchers.IO) {
                val m = com.xnotes.tasks.TaskStore.mirror
                if (m != null && !m.isLocked(uri)) {
                    runCatching { com.xnotes.tasks.TaskStore.syncNoteFromSidecar(uri) }
                }
            }
        }
    }

    /** With tabs, the document on screen is set aside for its tab before another takes the pane. */
    private fun yieldPane() {
        val hook = onSetAside ?: return
        park()?.let { hook(this, it) }
    }

    /** The file of the document on screen, note or canvas; null for one never saved. */
    val shownUri: String? get() = if (canvasOpen) infiniteOrNull?.document?.path else state.document.path

    /** The canvas editor when one was ever built, for asking whether a recording is its own. */
    internal val infiniteOrNullForTabs: InfiniteEditor? get() = infiniteOrNull

    /** The title of the document on screen, following a rename. */
    val shownTitle: String get() = if (canvasOpen) infinite.title else title

    /** The folder holding the file at [uri], as the explorer names folders, when it lies under the explorer's root. */
    fun folderUriOf(uri: String): String? {
        val root = browseRoot ?: return null
        if (!isUnderTree(uri, root)) return null
        val parent = parentDocIdOf(uri) ?: return null
        return android.provider.DocumentsContract.buildDocumentUriUsingTree(android.net.Uri.parse(root), parent).toString()
    }

    /** The file name of the document on screen. */
    val shownName: String? get() = if (canvasOpen) infiniteOrNull?.document?.displayName else state.document.displayName

    /** Whether the document on screen has edits that only a prompt can keep: no autosave carries them. */
    val needsSaving: Boolean get() = noteOpen && !canvasOpen && holding && dirty && autosaveUri == null

    /** Whether a document at [uri] autosaves: it lives under the explorer's folder. */
    fun autosaves(uri: String?): Boolean = uri != null && browseRoot?.let { isUnderTree(uri, it) } == true

    /** Stop a recording going on here, placing it, as closing the document does. */
    fun stopRecording() {
        AudioRecording.stopFor(this)
        infiniteOrNull?.let { AudioRecording.stopFor(it) }
    }

    /** The primary editor, which outlives a second pane; messages from a tab set aside go there. */
    private val app: Editor get() = if (pane == Pane.PRIMARY) this else sibling ?: this

    private fun recorderFor(owner: RecordOwner): ParkedRecorder {
        val host = app
        return ParkedRecorder(owner.recordingDir, owner.recordingTitle, owner.recordingKey) { text, action -> host.say(text, action) }
    }

    /**
     * Sets the open document aside for its tab: written to its file when it autosaves, its undo and
     * view kept, its caches let go; a PDF file stays held for the tabs to let go. A recording going on in it keeps going. The pane is left
     * on a blank page, for the next document or to close. Null with nothing open.
     */
    fun park(): Parked? {
        if (!noteOpen || !holding) return null
        saveTabUiState() // keep this tab's chrome, including its chat panel state
        holding = false
        setAutoScroll(false)
        return if (canvasOpen) parkCanvas() else parkNote()
    }

    private fun parkNote(): ParkedNote {
        AudioPlayback.closeFor(this)
        commitText()
        flowText.endSession()
        endTableEdit()
        tableMenu = null
        flowContextMenu = null
        markupMenu = null
        dismissContextMenu()
        controller.commitTextEdit()
        controller.clearSelection()
        controller.resetGestureState()
        clearPageSelection()
        saveViewState()
        flushAutosave()
        val doc = state.document
        val recorder = recorderFor(this)
        AudioRecording.handOver(this, recorder)
        for (page in doc.pages) for (item in page.items) (item as? com.xnotes.core.model.Stroke)?.releaseGeometry()
        val parked = ParkedNote(
            doc, history.take(), state.zoom, state.scrollX, state.scrollY, zoomLocked, noteViewOverrides,
            readOnly, searchQuery, autosaveUri != null, recorder,
        )
        openPdfTemp = null // the tab keeps the file now, and holds its PDF until the tabs let it go
        autosaveUri = null
        endReadOnly()
        showBlank()
        return parked
    }

    private fun parkCanvas(): ParkedCanvas {
        val canvas = infinite
        canvas.commitText()
        AudioPlayback.closeFor(canvas)
        flushCanvasAutosave()
        val doc = canvas.document
        val recorder = recorderFor(canvas)
        AudioRecording.handOver(canvas, recorder)
        val parked = ParkedCanvas(doc, canvas.history.take(), canvas.zoomLocked, canvasAutosaveUri != null, recorder)
        canvas.replaceDocument(com.xnotes.core.infinite.InfiniteDocument()) // its GPU geometry goes with it
        canvasAutosaveUri = null
        canvasOpen = false
        return parked
    }

    /** A blank page in place of a document that left, holding nothing of it. */
    private fun showBlank() {
        controller.clearSelection()
        controller.resetGestureState()
        state.document = blankDocument()
        rebuildPdfSource()
        adoptOpenPdf(state.document)
        history.clear()
        state.invalidateAllCaches()
        state.relayout()
        refreshContent()
        view.requestRender()
    }

    /** Shows [parked] in this pane as it was set aside, in place of whatever the pane shows. */
    fun unpark(parked: Parked) {
        yieldPane()
        when (parked) {
            is ParkedNote -> unparkNote(parked)
            is ParkedCanvas -> unparkCanvas(parked)
        }
        val owner: RecordOwner = if (parked is ParkedCanvas) infinite else this
        AudioRecording.handOver(parked.recorder, owner)
        for (f in parked.recorder.finished) {
            owner.placeRecording(f.audio, f.name, f.rid)?.let { AudioRecording.settlePlaced(owner, it) }
        }
        parked.recorder.finished.clear()
        nowShowing()
    }

    private fun unparkNote(p: ParkedNote) {
        if (canvasOpen) parkCanvas()
        val doc = p.document
        replaceDocument(doc)
        history.restore(p.undo)
        installViewOverrides(p.overrides)
        state.pendingInitialView = InitialView.Restore(p.zoom, p.scrollX, p.scrollY)
        state.didInitialFit = false
        if (state.viewportW > 0) state.establishInitialView()
        zoomLocked = p.zoomLocked
        state.zoomLocked = p.zoomLocked
        val path = doc.path
        if (path == null || !isPdfFile(path) || inspectPdf(path) !is XnotesPdf.Inspection.Appended) maybeBindAutosave(path)
        if (path != null && openIsPdf) com.xnotes.platform.PdfExports.hold(path)
        if (p.searchQuery != searchQuery) searchFor(p.searchQuery)
        noteOpen = true
        if (p.readOnly) toggleReadOnly()
        refreshContent()
    }

    private fun unparkCanvas(p: ParkedCanvas) {
        openCanvasDocument(p.document, p.document.path, p.document.displayName)
        infinite.restoreUndo(p.undo, p.zoomLocked)
    }

    /**
     * A closed tab's [parked] document goes: its PDF file once the last write that streams from it
     * is out. Its pictures wait for the launch purge, as a closed note's always have.
     */
    fun dropParked(parked: Parked) {
        val pdf = (parked as? ParkedNote)?.document?.pdfFile ?: return
        val writes = listOfNotNull(noteWriteJob, secondary?.noteWriteJob, sibling?.noteWriteJob)
        autosaveScope.launch {
            writes.forEach { it.join() }
            pdf.delete()
        }
    }

    /**
     * Writes a note set aside to its file, as Save does for one on screen; [onDone] hears whether it
     * landed. For a tab the memory budget would unload, whose edits nothing else would keep.
     */
    fun saveParked(parked: ParkedNote, onDone: (Boolean) -> Unit) {
        val doc = parked.document
        val uri = doc.path ?: return onDone(false)
        val snapshot = doc.snapshot()
        val wasDirty = doc.dirty
        doc.dirty = false
        val pending = noteWriteJob
        noteWriteJob = autosaveScope.launch {
            pending?.join()
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { writeNoteSafely(uri, snapshot) }
            if (ok) invalidateThumb(uri) else {
                if (wasDirty) doc.dirty = true
                message = appContext.getString(R.string.err_save_note)
            }
            onDone(ok)
        }
    }

    // --- tab sessions: the edits a tab holds that its file does not, kept across a restart ---

    /** Where the app keeps its own files. */
    internal val filesDir: java.io.File get() = appContext.filesDir

    private fun tabSessionDir(id: Long) = java.io.File(appContext.filesDir, "tab-sessions/$id")

    /** Whether the document on screen holds edits no autosave carries, so only a session keeps them across a restart. */
    val holdsUnsaved: Boolean
        get() = noteOpen && holding && if (canvasOpen) infiniteOrNull?.document?.dirty == true && canvasAutosaveUri == null else state.document.dirty && autosaveUri == null

    /** Writes [parked], or with none the document on screen, as tab [id]'s session; the bytes go out off the main thread. */
    fun saveTabSession(id: Long, parked: Parked?) {
        val dir = tabSessionDir(id)
        val activeVault = parked == null && openVaultId != null
        val notePath = when {
            parked is ParkedNote -> parked.document.path
            parked is ParkedCanvas -> parked.document.path
            parked == null && !canvasOpen -> state.document.path
            parked == null -> infinite.document.path
            else -> null
        }
        val write: () -> Unit = when {
            parked is ParkedNote -> {
                val doc = parked.document.snapshot()
                ({ com.xnotes.platform.SessionStore(dir, codec, pdfDir, imageDir).save(doc, parked.zoom, parked.scrollX, parked.scrollY, parked.zoomLocked, parked.overrides, writeDocument = true) })
            }
            parked is ParkedCanvas -> {
                val doc = parked.document
                ({ com.xnotes.platform.CanvasSessionStore(dir, canvasCodec, imageDir).save(doc, writeDocument = true) })
            }
            canvasOpen -> {
                val doc = infinite.document
                ({ com.xnotes.platform.CanvasSessionStore(dir, canvasCodec, imageDir).save(doc, writeDocument = true) })
            }
            else -> {
                val doc = state.document.snapshot()
                val zoom = state.zoom
                val sx = state.scrollX
                val sy = state.scrollY
                val locked = zoomLocked
                val vo = noteViewOverrides
                ({ com.xnotes.platform.SessionStore(dir, codec, pdfDir, imageDir).save(doc, zoom, sx, sy, locked, vo, writeDocument = true) })
            }
        }
        autosaveScope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                // Tab sessions carry plaintext bytes: never persist one for a vault note.
                val vault = activeVault || (notePath != null && runCatching { isVaultUri(notePath) }.getOrDefault(true))
                if (vault) {
                    runCatching { com.xnotes.crypto.VaultCrypto.secureDeleteTree(dir) }
                } else {
                    write()
                }
            }
        }
    }

    /** Lets tab [id]'s session go, its edits saved or its tab closed. */
    fun dropTabSession(id: Long) {
        val dir = tabSessionDir(id)
        autosaveScope.launch { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dir.deleteRecursively() } }
    }

    /** Shows tab [id]'s session in this pane, its unsaved edits and its view as they were; false when there is none to read. */
    suspend fun openTabSession(id: Long, fromLaunch: Boolean = false): Boolean {
        val dir = tabSessionDir(id)
        opening = true
        try {
            val canvasStore = com.xnotes.platform.CanvasSessionStore(dir, canvasCodec, imageDir)
            val canvasDoc = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { if (canvasStore.exists()) canvasStore.load() else null }
            if (canvasDoc != null) {
                openCanvasDocument(canvasDoc, canvasDoc.path, canvasDoc.displayName, fromSession = true)
                return true
            }
            val snap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.xnotes.platform.SessionStore(dir, codec, pdfDir, imageDir).load()
            } ?: return false
            val doc = snap.document
            replaceDocument(doc)
            installViewOverrides(snap.viewOverrides)
            state.pendingInitialView = if (snap.zoom > 0.0) InitialView.Restore(snap.zoom, snap.scrollX, snap.scrollY) else InitialView.FitWidth
            state.didInitialFit = false
            if (state.viewportW > 0) state.establishInitialView()
            zoomLocked = snap.zoomLocked
            state.zoomLocked = snap.zoomLocked
            val path = doc.path
            if (path == null || !isPdfFile(path) || inspectPdf(path) !is XnotesPdf.Inspection.Appended) maybeBindAutosave(path)
            if (path != null && openIsPdf) com.xnotes.platform.PdfExports.hold(path)
            noteOpen = true
            nowShowing()
            refreshContent()
            if (fromLaunch) recoverRecordings(fromSession = true)
            return true
        } finally {
            opening = false
        }
    }

    /** The pane closes: what it showed has been parked or dropped already, so only the layer goes. */
    fun leavePane() {
        if (!noteOpen) return
        cancelCurrentChat()
        canvasOpen = false
        noteOpen = false
        endReadOnly()
    }

    /** Drop the second pane, its document already parked or closed, freeing its canvas and GL surfaces. */
    fun releaseSecondary() {
        val other = secondary ?: return
        com.xnotes.platform.MathRendering.removeListener(other.mathLanded)
        other.sibling = null
        sibling = null
        secondary = null
        secondaryStarted = false
        focusedPane = Pane.PRIMARY
    }

    /** Close every open pane, so the backstage is what's left. */
    fun goHomeAll() {
        secondary?.goHome()
        goHome()
    }

    /** Pop back to backstage: detach the current note (flush autosave, drop the binding) and clear
     *  [noteOpen] so the editor is removed from the stack. The document stays as an inert buffer. */
    fun goHome(preserveTutorial: Boolean = false, onLeft: (() -> Unit)? = null) {
        if (tutorialOpen && !preserveTutorial) {
            tutorialOpen = false
            tutorialStep = TutorialStep.WELCOME
            tutorialPracticeLive = false
            clearTutorialInteractionState()
            discardTutorialSampleNote()
            restoreTutorialPrefs()
        }
        cancelOpenInProgress()
        if (!noteOpen) { onLeft?.invoke(); return }
        cancelCurrentChat() // leaving the canvas/note stops its chat, while its tab keeps the conversation
        saveTabUiState() // the tab keeps its chrome for when it is reopened
        val sealed = openVaultId != null
        vaultPrompt = null
        penMenu.close()
        infiniteOrNull?.penMenu?.close()
        // Closing the note places a recording still going, before the note is saved.
        AudioRecording.stopFor(this)
        infiniteOrNull?.let { AudioRecording.stopFor(it) }
        AudioPlayback.closeFor(this)
        infiniteOrNull?.let { AudioPlayback.closeFor(it) }
        // A canvas has none of the paged note's text sessions, autosave binding or thumbnails yet,
        // so leaving one is just popping the layer.
        if (canvasOpen) {
            infinite.commitText() // an open label goes down with what was typed
            rememberCanvasView() // the tab stays open; reopening it should return here
            infinite.interaction.resetGestureState()
            flushCanvasThen(showOverlay = true) {
                canvasAutosaveUri = null
                canvasOpen = false
                noteOpen = false
                openVaultId = null
                if (sealed) clearSessionsSecure()
                onLeft?.invoke()
            }
            return
        }
        exitReader()
        commitText() // commit an open text box before leaving (also hides its keyboard)
        flowText.endSession() // end any live flow caret (flushes typing, hides the keyboard)
        saveViewState() // remember this note's view before leaving
        controller.resetGestureState() // the view detaches below; do not rewind on its cancellation
        flushThen(showOverlay = true) {
            // Regenerate this folder note's grid tile now that editing is done (off-thread, low priority);
            // a non-folder note (no autosave binding) isn't in the explorer, so there's nothing to do.
            autosaveUri?.let { uri -> autosaveScope.launch { regenerateClosedNoteThumb(uri) } }
            autosaveUri = null
            noteOpen = false
            openVaultId = null
            // Off the screen, with its last save in the file: a PDF's pages are drawn again now.
            releaseOpenPdf()
            com.xnotes.platform.PdfExports.kick()
            if (sealed) clearSessionsSecure()
            onLeft?.invoke()
        }
    }

    // --- Google Drive sync ---
    // Sync asks the primary editor for the explorer's folder, Trash, covers and the tabs; see SyncHost.

    /** The item at [uri] as the explorer lists it, colour code and all, for Trash to take. IO. */
    private fun entryAt(uri: String): BrowseEntry? {
        val root = browseRoot ?: return null
        val u = android.net.Uri.parse(uri)
        val name = queryDisplayName(u) ?: return null
        val isDir = runCatching { appContext.contentResolver.getType(u) }.getOrNull() == android.provider.DocumentsContract.Document.MIME_TYPE_DIR
        val parent = parentDocIdOf(uri) ?: return null
        val tree = android.net.Uri.parse(root)
        val sidecar = findChildDocId(tree, parent, SIDECAR_DIR, dir = true)
        val color = sidecar?.let { readSidecarColors(tree, it)[name] }
        val meta = sidecar?.let { readSidecarNoteMeta(tree, it)[name] }
        return BrowseEntry(
            name, uri, isDir, parentDocId = parent, color = color,
            abstractText = meta?.abstractText.orEmpty(), keywords = meta?.keywords.orEmpty(),
        )
    }

    /** Puts [file], a version of [name] that sync did not keep, in Trash as though it had been in [folder]. IO. */
    private fun keepVersionInTrash(file: java.io.File, name: String, folder: List<String>): Boolean = runCatching {
        val root = browseRoot ?: return@runCatching false
        val tree = android.net.Uri.parse(root)
        val resolver = appContext.contentResolver
        val trash = trashDir(root, create = true) ?: return@runCatching false
        val now = System.currentTimeMillis()
        val wrapper = android.provider.DocumentsContract.createDocument(
            resolver, android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, trash),
            android.provider.DocumentsContract.Document.MIME_TYPE_DIR, "$now-${java.util.UUID.randomUUID().toString().take(6)}",
        ) ?: return@runCatching false
        val info = org.json.JSONObject()
            .put("version", 1)
            .put("name", name)
            .put("path", org.json.JSONArray(folder))
            .put("deleted", java.time.Instant.ofEpochMilli(now).toString())
        val mime = if (DocumentKind.ofName(name) == DocumentKind.PDF) PDF_MIME else "application/octet-stream"
        val made = if (writeSidecarJson(tree, android.provider.DocumentsContract.getDocumentId(wrapper), TRASH_INFO, info)) {
            android.provider.DocumentsContract.createDocument(resolver, wrapper, mime, name)
        } else null
        val copied = made != null && com.xnotes.core.util.copyOver(file, copyBuffer) { resolver.openOutputStream(made, "wt") }
        if (!copied) {
            runCatching { android.provider.DocumentsContract.deleteDocument(resolver, wrapper) }
            return@runCatching false
        }
        refreshTrashCount(root)
        true
    }.getOrDefault(false)

    /** A small cover of the document at [uri] for Drive to show, from its explorer tile, as PNG. IO. */
    private fun syncCover(uri: String, name: String, modified: Long): ByteArray? {
        val tile = kotlinx.coroutines.runBlocking { tileThumbnail(uri, name) } ?: return null
        val bmp = tile.asAndroidBitmap()
        val small = android.graphics.Bitmap.createScaledBitmap(bmp, SYNC_COVER_PX, SYNC_COVER_PX * bmp.height / bmp.width.coerceAtLeast(1), true)
        return java.io.ByteArrayOutputStream().use { out ->
            small.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            if (small !== bmp) small.recycle()
            out.toByteArray()
        }
    }

    private val syncHost = object : com.xnotes.platform.sync.SyncHost {
        override val root: String? get() = browseRoot

        // A tab set aside holding edits its file does not have yet: sync waits for its save.
        override fun busy(uri: String): Boolean = tabsOrNull?.tabFor(uri)?.parked?.dirty == true

        override fun trash(uri: String): Boolean {
            val root = browseRoot ?: return false
            // A vault note's name may not be written to plaintext Trash metadata; sync deletions
            // remove the encrypted file/folder directly. The bytes stay ciphertext either way.
            if (runCatching { isVaultUri(uri) }.getOrDefault(false)) return deleteDocument(uri)
            val entry = entryAt(uri) ?: return false
            val (done, _) = trashEntries(root, listOf(entry))
            return done.isNotEmpty()
        }

        override fun keepInTrash(file: java.io.File, name: String, folder: List<String>): Boolean = keepVersionInTrash(file, name, folder)

        override fun replaced(uri: String) {
            invalidateThumb(uri)
            keywordIndex.invalidateWarm()
            autosaveScope.launch {
                tabsOrNull?.reload(uri)
                treeVersion++
            }
        }

        override fun moved(old: String, new: String, name: String?) {
            val shown = name?.let { runCatching { queryDisplayName(android.net.Uri.parse(new)) }.getOrNull() ?: it }
            autosaveScope.launch {
                if (state.document.path == old) {
                    state.document.path = new
                    if (autosaveUri == old) autosaveUri = new
                    shown?.let { state.document.displayName = it; title = state.document.title }
                }
                onDocumentMoved(old, new, shown)
                treeVersion++
            }
        }

        override fun changed() {
            keywordIndex.invalidateWarm()
            autosaveScope.launch {
                withContext(Dispatchers.IO) {
                    loadColorNames()
                    loadNotePins()
                }
                treeVersion++
            }
        }

        override fun templatesChanged() = reloadTemplateLibrary()

        override fun cover(uri: String, name: String, modified: Long): ByteArray? = runCatching { syncCover(uri, name, modified) }.getOrNull()
    }

    init {
        if (pane == Pane.PRIMARY) {
            com.xnotes.platform.sync.SyncEngine.init(appContext)
            com.xnotes.platform.sync.SyncEngine.host = syncHost
            settings.prefs.let { p -> com.xnotes.platform.sync.SyncEngine.configure(p.syncDownloads == "auto", p.syncInterval, p.syncWifiOnly, p.syncService) }
        }
    }

    /**
     * Compare for a note changed on two devices: the other device's version, fetched into a private
     * file, opens beside this device's in split view, for pages to be copied across before choosing.
     */
    fun compareSync(path: String) {
        com.xnotes.platform.sync.SyncEngine.compare(path) { file ->
            if (file == null) {
                say(appContext.getString(R.string.sync_compare_failed))
                return@compare
            }
            autosaveScope.launch {
                val local = withContext(Dispatchers.IO) { com.xnotes.platform.sync.SyncEngine.uriOf(path) }
                if (local == null) {
                    say(appContext.getString(R.string.sync_compare_failed))
                    return@launch
                }
                splitRatio = 0.5f
                tabs.openPair(local, android.net.Uri.fromFile(file).toString(), secondName = file.name)
            }
        }
    }
}
