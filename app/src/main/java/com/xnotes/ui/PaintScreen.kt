package com.xnotes.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.xnotes.BuildConfig
import com.xnotes.R
import com.xnotes.canvas.ResizeMath
import com.xnotes.canvas.StylusButtonLatch
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.infinite.InfiniteDocument
import com.xnotes.core.model.PAINT_BLENDS
import com.xnotes.core.model.PaintItem
import com.xnotes.core.model.PaintPalette
import com.xnotes.core.model.PaintPalettes
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.shapes.PathRole
import com.xnotes.core.stroke.ShapeRecognizer
import com.xnotes.core.tools.ShapeConfig
import com.xnotes.core.vector.PathFlattener
import com.xnotes.paint.PaintBrush
import com.xnotes.paint.PaintBrushes
import com.xnotes.paint.PaintEngine
import com.xnotes.paint.PaintExportFormat
import com.xnotes.paint.PaintExportMetadata
import com.xnotes.paint.PaintLayerInfo
import com.xnotes.paint.PaintReferences
import com.xnotes.paint.PaintSignature
import com.xnotes.paint.PaintStrokeKind
import com.xnotes.paint.RefWeight
import com.xnotes.paint.ReferenceGeometry
import com.xnotes.paint.SignaturePosition
import com.xnotes.paint.SignatureSize
import com.xnotes.platform.PaintExporter
import com.xnotes.platform.PaintPreviewRenderer
import com.xnotes.platform.PaintReferenceStore
import com.xnotes.platform.PaintPaletteStore
import com.xnotes.platform.PaintSignatureStore
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import android.graphics.BitmapFactory
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class PaintTool { BRUSH, SMUDGE, ERASER, FILL, PICK, SHAPE, SELECT, PAN }
private enum class PaintMenu { TOOL, COLOR, LAYERS, SHAPE, SELECT }
private enum class InsertMode { CURRENT, NEW_NOTE, NEW_CANVAS }
private enum class SelectionMode(val id: String) { REPLACE("replace"), ADD("add"), SUBTRACT("subtract"), INTERSECT("intersect") }
private enum class PaintTransformOp { ROTATE_LEFT, ROTATE_RIGHT, ROTATE_180, FLIP_H, FLIP_V, SCALE_UP, SCALE_DOWN }
private enum class PaintAlign { LEFT, CENTER_H, RIGHT, TOP, CENTER_V, BOTTOM }
private enum class ReferencePickMode { FLOATING, BACKGROUND }

/** What the paint editor is editing: a standalone `.pcanva` file or a frame embedded in a note/canvas. */
internal sealed class PaintTarget {
    data class File(val file: ReaderFile) : PaintTarget()
    data class Embedded(val item: PaintItem) : PaintTarget()
    /** Fresh blank painting not yet in a document; inserted into [PaintRequest.host] on exit. */
    data class Draft(val item: PaintItem) : PaintTarget() {
        /** True once the draft was inserted or explicitly handed off, so dispose must not delete it. */
        var consumed: Boolean = false
    }

    val key: String
        get() = when (this) {
            is File -> "file:" + file.uri
            is Embedded -> "item:" + System.identityHashCode(item)
            is Draft -> "draft:" + System.identityHashCode(item)
        }
}

/** An open paint-editor request, carrying the pane that owns the target document. */
internal class PaintRequest(val target: PaintTarget, val host: Editor)

/**
 * Stylus side-button state for the paint editor: every reporting route (touch buttonState, hover /
 * generic motion, and key events caught by the activity) is folded into one latched button so a
 * press toggles the eraser exactly once even on pens that report the same press through two streams.
 */
internal object PaintPenButton {
    @Volatile var onToggle: (() -> Unit)? = null

    private var motionButtons = 0
    private val heldKeys = HashSet<Int>()
    private val momentaryDown = HashSet<Int>()
    private var held = false

    private val heldKeyCodes = setOf(
        KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY,
        KeyEvent.KEYCODE_STYLUS_BUTTON_SECONDARY,
        KeyEvent.KEYCODE_STYLUS_BUTTON_TERTIARY,
        KeyEvent.KEYCODE_STYLUS_BUTTON_TAIL,
        KeyEvent.KEYCODE_F21,
        com.xnotes.canvas.InteractionController.FOCUS_PEN_PRO_PINCH_KEYCODE,
    )
    private val momentaryKeyCodes = setOf(333, 600, 601, 602, 603, 604, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN)

    fun reset() {
        motionButtons = 0
        heldKeys.clear()
        momentaryDown.clear()
        held = false
    }

    /** Feed a stylus touch/hover/generic-motion event's button state. */
    fun onMotion(e: MotionEvent) {
        if (onToggle == null || e.getToolType(0) != MotionEvent.TOOL_TYPE_STYLUS) return
        var buttons = StylusButtonLatch.buttonsIn(e.buttonState)
        when (e.actionMasked) {
            MotionEvent.ACTION_BUTTON_PRESS -> buttons = buttons or StylusButtonLatch.buttonsIn(e.actionButton)
            MotionEvent.ACTION_BUTTON_RELEASE -> buttons = buttons and StylusButtonLatch.buttonsIn(e.actionButton).inv()
        }
        if (buttons != motionButtons) {
            motionButtons = buttons
            updateHeld()
        }
    }

    /** Feed a key event from MainActivity.dispatchKeyEvent; true when it was a pen button. */
    fun handleKey(e: KeyEvent): Boolean {
        if (onToggle == null) return false
        val key = e.keyCode
        if (key in heldKeyCodes) {
            when (e.action) {
                KeyEvent.ACTION_DOWN -> if (heldKeys.add(key)) updateHeld()
                KeyEvent.ACTION_UP -> if (heldKeys.remove(key)) updateHeld()
            }
            return true
        }
        if (key in momentaryKeyCodes) {
            when (e.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (e.repeatCount == 0 && momentaryDown.add(key)) onToggle?.invoke()
                }
                KeyEvent.ACTION_UP -> {
                    // Some vendor pens send only a lone up for a click.
                    if (!momentaryDown.remove(key)) onToggle?.invoke()
                }
            }
            return true
        }
        return false
    }

    private fun updateHeld() {
        val now = motionButtons != 0 || heldKeys.isNotEmpty()
        if (now && !held) onToggle?.invoke()
        held = now
    }
}

internal fun screenPaintSize(context: Context): Pair<Int, Int> {
    val m = context.resources.displayMetrics
    return minOf(m.widthPixels, m.heightPixels).coerceIn(256, 4096) to maxOf(m.widthPixels, m.heightPixels).coerceIn(256, 4096)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PaintSizeChips(size: Pair<Int, Int>, onPick: (Pair<Int, Int>) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val options = listOf(
        stringResource(R.string.paint_size_screen) to screenPaintSize(context),
        "2048 x 2048" to (2048 to 2048),
        "4096 x 4096" to (4096 to 4096),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
        for ((label, value) in options) ModeChip(label, size == value) { onPick(value) }
    }
}

private fun ByteArray.paintImage(): ImageBitmap? = runCatching { BitmapFactory.decodeByteArray(this, 0, size)?.asImageBitmap() }.getOrNull()

private class PaintFileHolder(
    var doc: InfiniteDocument?,
    var item: PaintItem,
    val engine: PaintEngine,
    val target: PaintTarget,
) {
    /** True when the flattened preview no longer matches the saved layers and must be rebuilt. */
    var previewStale: Boolean = false
}

/** Delete only files created by a save that raced a newer edit, never reusable prior layer files. */
internal fun deleteNewPaintFiles(layers: List<com.xnotes.core.model.PaintLayer>, previous: List<com.xnotes.core.model.PaintLayer>) {
    val old = previous.mapTo(HashSet()) { it.image.file }
    for (layer in layers) {
        val file = layer.image.file
        if (file !in old) runCatching { file.delete() }
    }
}

private class PaintUi {
    var view = FloatArray(3) // panX, panY, zoom
    var viewTick by mutableIntStateOf(0)
    var selectionActive by mutableStateOf(false)
    var selectionPath: Path? = null
    var selectionBounds: RectF? = null
    var outline: FloatArray? = null
    var moving by mutableStateOf(false)
    var movedTick by mutableIntStateOf(0)
    var lifted: Bitmap? = null
    var liftedMatrix: Matrix? = null
    var liftedBounds: RectF? = null
    var shape by mutableStateOf<ShapeItem?>(null)
    var shapeTick by mutableIntStateOf(0)
}

/** A `.pcanva` containing one [PaintItem], edited with the tiled paint engine and saved back to the same bundle. */
@Composable
internal fun PaintScreen(
    editor: Editor,
    target: PaintTarget,
    onClose: () -> Unit,
    onOpenDocument: (String) -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("paint_tools", Context.MODE_PRIVATE) }
    val ui = remember { PaintUi() }
    val saveLock = remember { Mutex() }
    val paintingTitle = when (val t = target) {
        is PaintTarget.File -> com.xnotes.core.util.DocumentKind.stripSuffix(t.file.name)
        is PaintTarget.Embedded -> context.getString(R.string.paint_title)
        is PaintTarget.Draft -> context.getString(R.string.paint_create_new)
    }

    var holder by remember { mutableStateOf<PaintFileHolder?>(null) }
    var failed by remember { mutableStateOf(false) }
    var loadingDone by remember { mutableIntStateOf(0) }
    var loadingTotal by remember { mutableIntStateOf(0) }
    var loadingPreview by remember { mutableStateOf<ImageBitmap?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var tool by remember { mutableStateOf(PaintTool.BRUSH) }
    var previousPaintTool by remember { mutableStateOf(PaintTool.BRUSH) }
    var menu by remember { mutableStateOf<PaintMenu?>(null) }
    var color by remember { mutableStateOf(Rgba(0, 0, 0, 255)) }
    val initialCustomPalettes = remember { PaintPaletteStore.loadCustom(prefs) }
    var customPalettes by remember { mutableStateOf(initialCustomPalettes) }
    var activePaletteId by remember {
        mutableStateOf(PaintPalettes.find(PaintPaletteStore.loadActiveId(prefs), initialCustomPalettes).id)
    }
    val activePalette = remember(activePaletteId, customPalettes) { PaintPalettes.find(activePaletteId, customPalettes) }
    var paletteOpen by remember { mutableStateOf(false) }
    fun selectPalette(p: PaintPalette) {
        activePaletteId = p.id
        PaintPaletteStore.saveActiveId(prefs, p.id)
    }
    fun saveCustomPalette(p: PaintPalette) {
        val next = customPalettes.filterNot { it.id == p.id } + p
        customPalettes = next
        PaintPaletteStore.saveCustom(prefs, next)
        selectPalette(p)
    }
    fun deleteCustomPalette(id: String) {
        val next = customPalettes.filterNot { it.id == id }
        customPalettes = next
        PaintPaletteStore.saveCustom(prefs, next)
        if (activePaletteId == id) selectPalette(PaintPalettes.BUILT_IN.first())
    }
    var brush by remember { mutableStateOf(PaintBrushes.of(prefs.getString("brush", null)).id) }
    var brushSize by remember { mutableFloatStateOf(prefs.getFloat("size", 12f).coerceIn(1f, 400f)) }
    var opacity by remember { mutableFloatStateOf(prefs.getFloat("opacity", 1f).coerceIn(0.01f, 1f)) }
    var stabilization by remember { mutableFloatStateOf(prefs.getFloat("stabilization", 0f).coerceIn(0f, 1f)) }
    var pressureSize by remember { mutableFloatStateOf(prefs.getFloat("pressure_size", 1f).coerceIn(0f, 1f)) }
    var pressureOpacity by remember { mutableFloatStateOf(prefs.getFloat("pressure_opacity", 1f).coerceIn(0f, 1f)) }
    var pressureSensitivity by remember { mutableFloatStateOf(prefs.getFloat("pressure_sensitivity", 0.35f).coerceIn(0f, 1f)) }
    var mirrorX by remember { mutableStateOf(prefs.getBoolean("mirror_x", false)) }
    var mirrorY by remember { mutableStateOf(prefs.getBoolean("mirror_y", false)) }
    var lasso by remember { mutableStateOf(prefs.getBoolean("lasso", false)) }
    var palmRejection by remember { mutableStateOf(prefs.getBoolean("palm_rejection", false)) }
    var selectionMode by remember {
        mutableStateOf(SelectionMode.entries.firstOrNull { it.id == prefs.getString("selection_mode", null) } ?: SelectionMode.REPLACE)
    }
    var viewRef by remember { mutableStateOf<PaintCanvasView?>(null) }
    var insertMenu by remember { mutableStateOf(false) }
    var insertBusy by remember { mutableStateOf(false) }
    var referenceVisible by remember { mutableStateOf(true) }
    var referenceMenuOpen by remember { mutableStateOf(false) }
    var pendingReferencePick by remember { mutableStateOf<ReferencePickMode?>(null) }
    var floatingReference by remember { mutableStateOf<Bitmap?>(null) }
    var floatingReferenceAvailable by remember { mutableStateOf(false) }
    var floatingReferenceShowing by remember { mutableStateOf(false) }
    var floatingReferenceX by remember { mutableFloatStateOf(prefs.getFloat("floating_ref_x", 24f)) }
    var floatingReferenceY by remember { mutableFloatStateOf(prefs.getFloat("floating_ref_y", 24f)) }
    var floatingReferenceW by remember { mutableFloatStateOf(prefs.getFloat("floating_ref_w", 0f)) }
    var floatingReferenceH by remember { mutableFloatStateOf(prefs.getFloat("floating_ref_h", 0f)) }
    var canvasAreaSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    var layerThumbs by remember { mutableStateOf<Map<Int, Bitmap>>(emptyMap()) }
    var layerThumbRevision by remember { mutableStateOf(-1L) }
    val previews = remember { mutableStateMapOf<String, ImageBitmap>() }
    var shareOpen by remember { mutableStateOf(false) }
    var shareBusy by remember { mutableStateOf(false) }
    var shareSignature by remember { mutableStateOf<PaintSignature?>(null) }
    var signatureOpen by remember { mutableStateOf(false) }
    var pendingSaveFile by remember { mutableStateOf<java.io.File?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val temp = pendingSaveFile
        pendingSaveFile = null
        if (result.resultCode == Activity.RESULT_OK && temp != null) {
            val uri = result.data?.data
            if (uri != null) {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openOutputStream(uri)?.use { out ->
                                temp.inputStream().use { input -> input.copyTo(out) }
                            } != null
                        }.getOrDefault(false)
                    }
                    editor.say(context.getString(if (ok) R.string.paint_export_saved else R.string.err_export_image))
                }
            } else {
                editor.say(context.getString(R.string.err_export_image))
            }
        }
        runCatching { temp?.delete() }
    }
    LaunchedEffect(context) { shareSignature = PaintSignatureStore.load(context) }

    fun fitFloatingReferenceSize(bitmap: Bitmap) {
        if (floatingReferenceW <= 0f || floatingReferenceH <= 0f) {
            val aspect = bitmap.width.coerceAtLeast(1).toFloat() / bitmap.height.coerceAtLeast(1).toFloat()
            val w = 220f
            val h = (w / aspect).coerceIn(100f, 360f)
            floatingReferenceW = w
            floatingReferenceH = h
        }
    }

    fun persistFloatingReferenceGeometry() {
        prefs.edit()
            .putFloat("floating_ref_x", floatingReferenceX)
            .putFloat("floating_ref_y", floatingReferenceY)
            .putFloat("floating_ref_w", floatingReferenceW)
            .putFloat("floating_ref_h", floatingReferenceH)
            .apply()
    }

    fun showFloatingReference() {
        if (floatingReferenceShowing) return
        scope.launch {
            val bmp = floatingReference ?: withContext(Dispatchers.IO) {
                PaintReferenceStore.loadFloating(context.applicationContext)
            }
            if (bmp == null) {
                floatingReferenceAvailable = false
                editor.say(context.getString(R.string.paint_reference_failed))
                return@launch
            }
            floatingReference = bmp
            floatingReferenceAvailable = true
            floatingReferenceShowing = true
            fitFloatingReferenceSize(bmp)
            prefs.edit().putBoolean("floating_ref_showing", true).apply()
        }
    }

    val referenceImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val mode = pendingReferencePick
        pendingReferencePick = null
        if (uri == null || mode == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                PaintReferenceStore.decodeImage(context.applicationContext, uri)
            }
            if (bmp == null) {
                editor.say(context.getString(R.string.paint_reference_failed))
                return@launch
            }
            when (mode) {
                ReferencePickMode.FLOATING -> {
                    val saved = withContext(Dispatchers.IO) {
                        PaintReferenceStore.saveFloating(context.applicationContext, bmp)
                    }
                    if (!saved) {
                        bmp.recycle()
                        editor.say(context.getString(R.string.paint_reference_failed))
                        return@launch
                    }
                    floatingReference = bmp
                    floatingReferenceAvailable = true
                    floatingReferenceShowing = true
                    fitFloatingReferenceSize(bmp)
                    persistFloatingReferenceGeometry()
                    prefs.edit().putBoolean("floating_ref_showing", true).apply()
                }
                ReferencePickMode.BACKGROUND -> {
                    val h = holder
                    val name = context.getString(R.string.paint_reference_layer_name)
                    val added = if (h == null) false else withContext(Dispatchers.Main) {
                        h.engine.setBackgroundReferenceImage(bmp, name) != null
                    }
                    if (!added) {
                        editor.say(context.getString(R.string.paint_reference_failed))
                    } else {
                        referenceMenuOpen = false
                        tick++
                    }
                    bmp.recycle()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        val available = withContext(Dispatchers.IO) { PaintReferenceStore.hasFloating(context.applicationContext) }
        floatingReferenceAvailable = available
        if (available && prefs.getBoolean("floating_ref_showing", true)) {
            val bmp = withContext(Dispatchers.IO) { PaintReferenceStore.loadFloating(context.applicationContext) }
            if (bmp != null) {
                floatingReference = bmp
                floatingReferenceShowing = true
                fitFloatingReferenceSize(bmp)
            } else {
                floatingReferenceAvailable = false
                floatingReferenceShowing = false
            }
        }
    }

    LaunchedEffect(canvasAreaSize, floatingReferenceShowing, floatingReferenceAvailable) {
        if (canvasAreaSize.width <= 0 || canvasAreaSize.height <= 0) return@LaunchedEffect
        if (floatingReferenceW <= 0f || floatingReferenceH <= 0f) return@LaunchedEffect
        val parentW = with(density) { canvasAreaSize.width.toDp().value }
        val parentH = with(density) { canvasAreaSize.height.toDp().value }
        if (floatingReferenceW > parentW) floatingReferenceW = parentW.coerceAtLeast(80f)
        if (floatingReferenceH > parentH) floatingReferenceH = parentH.coerceAtLeast(80f)
        floatingReferenceX = floatingReferenceX.coerceIn(0f, (parentW - floatingReferenceW).coerceAtLeast(0f))
        floatingReferenceY = floatingReferenceY.coerceIn(0f, (parentH - floatingReferenceH).coerceAtLeast(0f))
        persistFloatingReferenceGeometry()
    }

    fun startExport(req: PaintShareRequest, save: Boolean) {
        val h = holder ?: return
        if (shareBusy) return
        prefs.edit()
            .putString("share_format", req.format.id)
            .putBoolean("share_embed_metadata", req.embedMetadata)
            .putString("share_author", req.author)
            .putString("share_copyright", req.copyright)
            .putBoolean("signature_place", req.placeSignature)
            .putString("signature_position", req.position.id)
            .putString("signature_size", req.size.id)
            .apply()
        val name = req.title.ifBlank { paintingTitle }
        val meta = if (req.embedMetadata) PaintExportMetadata(
            title = name,
            author = req.author,
            copyright = req.copyright,
            description = context.getString(R.string.paint_export_description),
            software = "xnotes ${BuildConfig.VERSION_NAME}",
            createdAtMs = System.currentTimeMillis(),
        ) else null
        shareBusy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                PaintExporter.exportToShareFile(
                    context = context.applicationContext,
                    engine = h.engine,
                    format = req.format,
                    metadata = meta,
                    signature = shareSignature?.takeIf { req.placeSignature && !it.isEmpty },
                    position = req.position,
                    size = req.size,
                    title = name,
                )
            }
            shareBusy = false
            if (result == null) {
                editor.say(context.getString(R.string.err_export_image))
                return@launch
            }
            if (save) {
                pendingSaveFile = result.file
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = result.mime
                    putExtra(Intent.EXTRA_TITLE, result.file.name)
                }
                runCatching { saveLauncher.launch(intent) }.onFailure {
                    pendingSaveFile?.delete()
                    pendingSaveFile = null
                    editor.say(context.getString(R.string.err_export_image))
                }
                shareOpen = false
            } else {
                runCatching {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", result.file)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = result.mime
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, context.getString(R.string.share_named, name)))
                }.onFailure { editor.say(context.getString(R.string.err_share_image)) }
                shareOpen = false
            }
        }
    }

    fun toggleEraserFromPen() {
        if (tool == PaintTool.ERASER) {
            tool = previousPaintTool
        } else {
            previousPaintTool = tool
            tool = PaintTool.ERASER
        }
        menu = null
        viewRef?.onToolChanged()
    }
    DisposableEffect(Unit) {
        PaintPenButton.reset()
        PaintPenButton.onToggle = { toggleEraserFromPen() }
        onDispose {
            PaintPenButton.onToggle = null
            PaintPenButton.reset()
        }
    }

    /** Delete a superseded preview shortly after a swap so a render still reading it cannot fail. */
    fun retirePreviewFile(file: java.io.File?) {
        if (file == null) return
        editor.paintScope.launch {
            kotlinx.coroutines.delay(1500)
            withContext(Dispatchers.IO) { editor.discardPaintPreviewFile(file) }
        }
    }

    suspend fun saveNow(h: PaintFileHolder): Boolean = saveLock.withLock {
        val engine = h.engine
        if (!engine.isDirty() || engine.busy) return@withLock false
        val snap = withContext(Dispatchers.IO) { engine.snapshot() }
        val previousLayers = h.item.layers.toList()
        val oldPreview = h.item.preview
        val encoded = withContext(Dispatchers.IO) {
            val encodedLayers = engine.encodeSnapshot(snap, editor.paintWorkDir, previousLayers) ?: return@withContext null
            val preview = PaintPreviewRenderer.render(engine, editor.paintWorkDir)
            encodedLayers to preview
        } ?: return@withLock false
        val layers = encoded.first
        val preview = encoded.second
        val doc = h.doc
        if (doc == null) {
            // Embedded painting: swap the item's layers in place, mark the host document dirty.
            // The snapshot is a coherent checkpoint even if newer edits landed while encoding;
            // commit it and let the next autosave carry the remaining per-layer changes.
            withContext(Dispatchers.Main) {
                h.item.layers.clear()
                h.item.layers.addAll(layers)
                if (preview != null) {
                    h.item.preview = preview
                    h.previewStale = false
                } else {
                    h.previewStale = true
                }
                h.item.contentRevision++
                editor.paintingChanged(h.item)
                engine.markSaved(snap)
                engine.adoptSavedLayers(layers)
                tick++
            }
            if (preview != null && oldPreview?.file != preview.file) retirePreviewFile(oldPreview?.file)
            return@withLock true
        }
        val old: List<com.xnotes.core.model.PaintLayer> = withContext(Dispatchers.Main) {
            val previous = h.item.layers.toList()
            h.item.layers.clear()
            h.item.layers.addAll(layers)
            if (preview != null) h.item.preview = preview
            previous
        }
        val targetFile = (h.target as? PaintTarget.File)?.file
        val written = if (targetFile != null) {
            withContext(Dispatchers.IO) { editor.savePaintDocument(targetFile.uri, doc) }
        } else true
        withContext(Dispatchers.Main) {
            if (written) {
                h.previewStale = preview == null
                engine.markSaved(snap)
                engine.adoptSavedLayers(layers)
                tick++
            } else {
                h.item.layers.clear()
                h.item.layers.addAll(old)
                h.item.preview = oldPreview
            }
        }
        if (written) {
            if (preview != null && oldPreview?.file != preview.file) retirePreviewFile(oldPreview?.file)
            if (targetFile != null) {
                withContext(Dispatchers.IO) {
                    runCatching { editor.cachePaintThumbnails(targetFile.uri, engine, doc) }
                }
            }
            // Remove superseded layer temp files unless a live lazy layer or an undo/redo layer
            // still points at them (deleting a still-referenced source broke later tile loads).
            val keep = layers.map { it.image.file }.toSet()
            val retained = engine.retainedSourceFiles()
            withContext(Dispatchers.IO) {
                for (p in old) {
                    val f = p.image.file
                    if (f !in keep && f !in retained) runCatching { f.delete() }
                }
            }
        } else {
            if (preview != null && oldPreview?.file != preview.file) retirePreviewFile(preview.file)
            deleteNewPaintFiles(layers, old)
        }
        written
    }

    LaunchedEffect(target.key) {
        failed = false
        holder = null
        loadingDone = 0
        loadingTotal = 0
        layerThumbs = emptyMap()
        layerThumbRevision = -1L
        // Seed the loading screen from the explorer's memory cache so a painting appears on the
        // first frame instead of a blank spinner while its full layers are extracted/opened.
        loadingPreview = (target as? PaintTarget.File)?.file?.uri?.let {
            editor.cachedNoteTile(it) ?: editor.cachedPageThumb(it)
        }
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                when (target) {
                    is PaintTarget.File -> {
                        editor.awaitPendingPaintSave(target.file.uri)
                        val doc = editor.readPaintDocument(target.file.uri) ?: return@runCatching null
                        val item = doc.items.singleOrNull() as? PaintItem ?: return@runCatching null
                        mainHandler.post { loadingTotal = item.layers.size.coerceAtMost(PaintItem.MAX_LAYERS) }
                        val engine = PaintEngine.open(item, editor.paintWorkDir) { done, total ->
                            mainHandler.post {
                                loadingDone = done
                                loadingTotal = total
                            }
                        } ?: return@runCatching null
                        PaintFileHolder(doc, item, engine, target)
                    }
                    is PaintTarget.Embedded -> {
                        val item = target.item
                        mainHandler.post { loadingTotal = item.layers.size.coerceAtMost(PaintItem.MAX_LAYERS) }
                        val engine = PaintEngine.open(item, editor.paintWorkDir) { done, total ->
                            mainHandler.post {
                                loadingDone = done
                                loadingTotal = total
                            }
                        } ?: return@runCatching null
                        PaintFileHolder(null, item, engine, target)
                    }
                    is PaintTarget.Draft -> {
                        val item = target.item
                        mainHandler.post { loadingTotal = item.layers.size.coerceAtMost(PaintItem.MAX_LAYERS) }
                        val engine = PaintEngine.open(item, editor.paintWorkDir) { done, total ->
                            mainHandler.post {
                                loadingDone = done
                                loadingTotal = total
                            }
                        } ?: return@runCatching null
                        PaintFileHolder(null, item, engine, target)
                    }
                }
            }.getOrNull()
        }
        if (loaded == null) {
            failed = true
            loadingPreview = null
            return@LaunchedEffect
        }
        val eng = loaded.engine
        eng.onChange = { tick++ }
        eng.onDirty = { l, t, r, b, full -> viewRef?.dirtyCanvas(l, t, r, b, full) }
        eng.onTilesReady = { viewRef?.postInvalidate() }
        holder = loaded
        loadingPreview = null
        referenceVisible = loaded.item.referenceVisible
        tick++
    }

    LaunchedEffect(holder, tick) {
        val h = holder ?: return@LaunchedEffect
        if (tick == 0 || !h.engine.isDirty()) return@LaunchedEffect
        delay(2000)
        withContext(NonCancellable) { saveNow(h) }
    }

    /** Save once, then retry if edits raced the encode; used when the editor is closing. */
    suspend fun saveUntilClean(h: PaintFileHolder): Boolean {
        var saved = runCatching { saveNow(h) }.getOrDefault(false)
        var attempts = 0
        while (h.engine.isDirty() && !h.engine.busy && attempts++ < 4) {
            if (!runCatching { saveNow(h) }.getOrDefault(false)) break
            saved = true
        }
        return saved || !h.engine.isDirty()
    }

    suspend fun ensureFlattenedPreview(h: PaintFileHolder) {
        if (!h.previewStale && h.item.preview?.file?.isFile == true) return
        val old = h.item.preview
        val preview = withContext(Dispatchers.IO) {
            runCatching { PaintPreviewRenderer.render(h.engine, editor.paintWorkDir) }.getOrNull()
        } ?: return
        withContext(Dispatchers.Main) {
            h.item.preview = preview
            h.previewStale = false
            h.item.contentRevision++
            editor.paintingChanged(h.item)
        }
        if (old != null && old.file != preview.file) retirePreviewFile(old.file)
    }

    // Layer thumbnails are only rebuilt when the layer stack/pixels actually change, not on every
    // selection tick or twice from two overlapping effects.
    LaunchedEffect(menu, tick) {
        val h = holder ?: return@LaunchedEffect
        if (menu != PaintMenu.LAYERS) {
            layerThumbRevision = -1L
            return@LaunchedEffect
        }
        val revision = h.engine.revision
        if (revision == layerThumbRevision && layerThumbs.isNotEmpty()) return@LaunchedEffect
        layerThumbs = withContext(Dispatchers.Default) { h.engine.layerThumbnails(96) }
        layerThumbRevision = revision
    }

    DisposableEffect(holder) {
        val h = holder
        onDispose {
            viewRef?.abortPending()
            if (h != null) {
                val uri = (h.target as? PaintTarget.File)?.file?.uri
                val doc = h.doc
                val job = editor.paintScope.launch {
                    try {
                        // Publish the current preview first (fast) so Browse shows the new picture
                        // immediately, then persist the full bundle in the background.
                        if (uri != null && doc != null) {
                            withContext(Dispatchers.IO) {
                                runCatching { editor.cachePaintThumbnails(uri, h.engine, doc) }
                            }
                            withContext(Dispatchers.Main) { editor.notifyExplorerThumbnails() }
                        }
                        val saved = saveUntilClean(h)
                        if (!saved) {
                            withContext(Dispatchers.Main) {
                                editor.say(context.getString(R.string.paint_save_failed))
                            }
                        } else if (h.target is PaintTarget.Embedded) {
                            ensureFlattenedPreview(h)
                        }
                    } finally {
                        h.engine.close()
                        val draft = h.target as? PaintTarget.Draft
                        if (draft != null && !draft.consumed) {
                            draft.consumed = true
                            withContext(Dispatchers.Main) { editor.discardDraftPainting(draft.item) }
                        }
                    }
                }
                if (uri != null) editor.trackPendingPaintSave(uri, job)
            }
        }
    }

    fun requestClose() {
        viewRef?.abortPending()
        val h = holder
        val currentTarget = target
        if (currentTarget is PaintTarget.Draft) {
            if (h == null) {
                currentTarget.consumed = true
                editor.discardDraftPainting(currentTarget.item)
                onClose()
                return
            }
            scope.launch {
                val saved = withContext(NonCancellable) { saveUntilClean(h) }
                if (!saved) {
                    editor.say(context.getString(R.string.paint_save_failed))
                    onClose()
                    return@launch
                }
                ensureFlattenedPreview(h)
                val inserted = withContext(Dispatchers.Main) { editor.insertPaintingIntoOpen(h.item) }
                if (inserted) {
                    currentTarget.consumed = true
                    editor.say(context.getString(R.string.paint_inserted))
                } else {
                    editor.say(context.getString(R.string.paint_insert_failed))
                }
                onClose()
            }
            return
        }
        if (h == null || h.doc == null) {
            // Embedded paintings have no standalone file/thumbnail; finish the flush before
            // returning so the host note never races the swapped layer list.
            if (h == null) {
                onClose()
            } else {
                scope.launch {
                    val saved = withContext(NonCancellable) { saveUntilClean(h) }
                    if (!saved) editor.say(context.getString(R.string.paint_save_failed))
                    else ensureFlattenedPreview(h)
                    onClose()
                }
            }
        } else {
            // The file save and explorer preview continue on the long-lived paint scope.
            onClose()
        }
    }

    BackHandler { requestClose() }

    LaunchedEffect(tool, brush, brushSize, opacity, stabilization, pressureSize, pressureOpacity, pressureSensitivity, mirrorX, mirrorY, lasso, palmRejection, selectionMode) {
        prefs.edit()
            .putString("brush", brush)
            .putFloat("size", brushSize)
            .putFloat("opacity", opacity)
            .putFloat("stabilization", stabilization)
            .putFloat("pressure_size", pressureSize)
            .putFloat("pressure_opacity", pressureOpacity)
            .putFloat("pressure_sensitivity", pressureSensitivity)
            .putBoolean("mirror_x", mirrorX)
            .putBoolean("mirror_y", mirrorY)
            .putBoolean("lasso", lasso)
            .putBoolean("palm_rejection", palmRejection)
            .putString("selection_mode", selectionMode.id)
            .apply()
    }

    fun endMove(commit: Boolean) {
        val v = viewRef ?: return
        v.endMove(commit)
        tick++
    }

    fun clearSelection() {
        viewRef?.clearSelection()
        tick++
    }

    fun deselect() {
        viewRef?.deselect()
        tick++
    }

    fun doInsert(h: PaintFileHolder, mode: InsertMode) {
        if (insertBusy) return
        insertBusy = true
        insertMenu = false
        scope.launch {
            try {
                if (h.engine.isDirty()) {
                    saveNow(h)
                    if (h.engine.isDirty()) {
                        editor.say(context.getString(R.string.paint_insert_failed))
                        return@launch
                    }
                }
                ensureFlattenedPreview(h)
                if (target is PaintTarget.Draft && mode == InsertMode.CURRENT) {
                    if (editor.canInsertPaintingIntoOpen() && editor.insertPaintingIntoOpen(h.item)) {
                        target.consumed = true
                        editor.say(context.getString(R.string.paint_inserted))
                        onClose()
                    } else {
                        editor.say(context.getString(R.string.paint_no_target))
                    }
                    return@launch
                }
                val copy = withContext(Dispatchers.IO) { editor.copyPaintingForInsert(h.item) }
                if (copy == null) {
                    editor.say(context.getString(R.string.paint_insert_failed))
                    return@launch
                }
                if (mode == InsertMode.CURRENT) {
                    if (editor.canInsertPaintingIntoOpen() && editor.insertPaintingIntoOpen(copy)) {
                        editor.say(context.getString(R.string.paint_inserted))
                        onClose()
                    } else {
                        editor.say(context.getString(R.string.paint_no_target))
                    }
                    return@launch
                }
                val tree = editor.browseRoot
                val parent = when (val t = target) {
                    is PaintTarget.File -> editor.parentFolderIdFor(t.file.uri)
                    is PaintTarget.Embedded -> editor.openDocumentUri?.let { editor.parentFolderIdFor(it) }
                    is PaintTarget.Draft -> editor.openDocumentUri?.let { editor.parentFolderIdFor(it) }
                }
                if (tree == null || parent == null) {
                    editor.say(context.getString(R.string.paint_insert_failed))
                    return@launch
                }
                val rawName = when (val t = target) {
                    is PaintTarget.File -> com.xnotes.core.util.DocumentKind.stripSuffix(t.file.name)
                    is PaintTarget.Embedded -> context.getString(R.string.paint_title)
                    is PaintTarget.Draft -> context.getString(R.string.paint_create_new)
                }
                val asCanvas = mode == InsertMode.NEW_CANVAS
                val uri = withContext(Dispatchers.IO) {
                    editor.createPaintingDocument(tree, parent, rawName, copy, asCanvas)
                }
                if (uri == null) {
                    editor.say(context.getString(R.string.paint_insert_failed))
                } else {
                    if (target is PaintTarget.Draft) {
                        target.consumed = true
                        editor.discardDraftPainting(h.item)
                    }
                    onOpenDocument(uri)
                }
            } finally {
                insertBusy = false
            }
        }
    }

    @Composable
    fun PaintLoadingDetails() {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            CircularProgressIndicator(color = palette.accent.toComposeColor(), strokeWidth = 4.dp)
            Text(
                paintingTitle,
                color = palette.text.toComposeColor(),
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(R.string.paint_opening),
                color = palette.textDim.toComposeColor(),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
            if (loadingTotal > 1 && loadingDone > 0) {
                Text(
                    stringResource(R.string.paint_opening_layers, loadingDone, loadingTotal),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
    val h = holder
    if (h == null) {
        Box(
            Modifier.fillMaxSize().background(palette.desk.toComposeColor()),
            contentAlignment = Alignment.Center,
        ) {
            if (failed) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(28.dp),
                ) {
                    Text(
                        stringResource(R.string.paint_open_failed),
                        color = palette.text.toComposeColor(),
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center,
                    )
                    TextButton(onClick = { requestClose() }) { Text(stringResource(R.string.close)) }
                }
            } else {
                val preview: ImageBitmap? = loadingPreview
                if (preview != null) {
                    Box(Modifier.fillMaxSize().padding(18.dp)) {
                        Image(
                            preview,
                            null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(bottom = 138.dp),
                        )
                        Box(
                            Modifier.align(Alignment.BottomCenter)
                                .clip(RoundedCornerShape(18.dp))
                                .background(palette.panel.toComposeColor().copy(alpha = 0.94f))
                                .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(18.dp)),
                        ) { PaintLoadingDetails() }
                    }
                } else {
                    PaintLoadingDetails()
                }
            }
        }
    } else {
    Column(Modifier.fillMaxSize().background(palette.desk.toComposeColor())) {
        CompositionLocalProvider(
            LocalToolbarLook provides LocalToolbarLook.current.copy(
                position = com.xnotes.settings.ToolbarPosition.TOP,
                floating = false,
            ),
        ) {
            ToolbarFrame(
                armed = tool,
                layout = remember { com.xnotes.core.tools.ToolbarLayout(listOf(com.xnotes.core.tools.ToolbarSection(emptyList()))) },
                trailing = {
                    val engine = h?.engine
                    if (h != null) {
                        ToolbarIcon(
                            if (palmRejection) XnotesIcons.stylus else XnotesIcons.touch,
                            stringResource(if (palmRejection) R.string.paint_palm_rejection_on else R.string.paint_palm_rejection_off),
                            active = palmRejection,
                            enabled = !ui.moving,
                        ) {
                            palmRejection = !palmRejection
                            prefs.edit().putBoolean("palm_rejection", palmRejection).apply()
                            viewRef?.onInputModeChanged()
                        }
                        ToolbarIcon(
                            XnotesIcons.share,
                            stringResource(R.string.paint_share_as),
                            enabled = !ui.moving && !insertBusy,
                        ) { shareOpen = true }
                        val backgroundRef = remember(tick, h) { engine?.layerInfos()?.firstOrNull { it.reference } }
                        Box {
                            ToolbarIcon(
                                XnotesIcons.image,
                                stringResource(R.string.paint_reference_images),
                                active = referenceMenuOpen || floatingReferenceShowing || backgroundRef != null,
                                enabled = !ui.moving,
                            ) { referenceMenuOpen = !referenceMenuOpen }
                            DropdownMenu(expanded = referenceMenuOpen, onDismissRequest = { referenceMenuOpen = false }) {
                                MenuItem(
                                    stringResource(
                                        if (floatingReferenceAvailable) R.string.paint_reference_floating_replace
                                        else R.string.paint_reference_floating_open,
                                    ),
                                    XnotesIcons.image,
                                ) {
                                    referenceMenuOpen = false
                                    pendingReferencePick = ReferencePickMode.FLOATING
                                    referenceImageLauncher.launch(arrayOf("image/*"))
                                }
                                if (floatingReferenceAvailable) {
                                    if (floatingReferenceShowing) {
                                        MenuItem(stringResource(R.string.paint_reference_floating_hide), XnotesIcons.eyeOff) {
                                            referenceMenuOpen = false
                                            floatingReferenceShowing = false
                                            prefs.edit().putBoolean("floating_ref_showing", false).apply()
                                        }
                                    } else {
                                        MenuItem(stringResource(R.string.paint_reference_floating_show), XnotesIcons.eye) {
                                            referenceMenuOpen = false
                                            showFloatingReference()
                                        }
                                    }
                                    MenuItem(stringResource(R.string.paint_reference_floating_remove), XnotesIcons.trash, danger = true) {
                                        referenceMenuOpen = false
                                        floatingReferenceShowing = false
                                        floatingReference = null
                                        floatingReferenceAvailable = false
                                        PaintReferenceStore.clearFloating(context.applicationContext)
                                        prefs.edit().putBoolean("floating_ref_showing", false).apply()
                                    }
                                }
                                MenuDivider()
                                MenuItem(
                                    stringResource(
                                        if (backgroundRef != null) R.string.paint_reference_background_replace
                                        else R.string.paint_reference_background_add,
                                    ),
                                    XnotesIcons.gallery,
                                ) {
                                    referenceMenuOpen = false
                                    pendingReferencePick = ReferencePickMode.BACKGROUND
                                    referenceImageLauncher.launch(arrayOf("image/*"))
                                }
                                if (backgroundRef != null) {
                                    MenuItem(
                                        stringResource(
                                            if (backgroundRef.visible) R.string.paint_reference_background_hide
                                            else R.string.paint_reference_background_show,
                                        ),
                                        if (backgroundRef.visible) XnotesIcons.eyeOff else XnotesIcons.eye,
                                    ) {
                                        referenceMenuOpen = false
                                        if (engine?.setLayerVisible(backgroundRef.id, !backgroundRef.visible) == true) tick++
                                    }
                                    MenuItem(stringResource(R.string.paint_reference_background_remove), XnotesIcons.trash, danger = true) {
                                        referenceMenuOpen = false
                                        if (engine?.removeBackgroundReference() == true) tick++
                                    }
                                }
                            }
                        }
                        val hasReference = h.item.reference != null
                        if (hasReference) {
                            ToolbarIcon(
                                if (referenceVisible) XnotesIcons.eye else XnotesIcons.eyeOff,
                                stringResource(if (referenceVisible) R.string.paint_reference_hide else R.string.paint_reference_show),
                                active = referenceVisible,
                                enabled = !ui.moving,
                            ) {
                                val next = !referenceVisible
                                referenceVisible = next
                                h.item.referenceVisible = next
                                viewRef?.invalidate()
                                val doc = h.doc
                                if (doc == null) {
                                    editor.paintingChanged(h.item)
                                } else {
                                    editor.paintScope.launch {
                                        saveLock.withLock {
                                            withContext(NonCancellable) {
                                                withContext(Dispatchers.IO) {
                                                    editor.savePaintDocument((h.target as PaintTarget.File).file.uri, doc)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        ToolbarIcon(XnotesIcons.fit, stringResource(R.string.paint_fit_canvas), enabled = !ui.moving) {
                            viewRef?.fitCanvas()
                        }
                        Box {
                            ToolbarIcon(
                                XnotesIcons.paperclip,
                                stringResource(R.string.paint_insert),
                                active = insertMenu,
                                enabled = !ui.moving && !insertBusy,
                            ) { insertMenu = !insertMenu }
                            DropdownMenu(expanded = insertMenu, onDismissRequest = { insertMenu = false }) {
                                MenuItem(
                                    stringResource(if (editor.canvasOpen) R.string.paint_insert_current_canvas else R.string.paint_insert_current_note),
                                    XnotesIcons.check,
                                    enabled = editor.canInsertPaintingIntoOpen() && !insertBusy,
                                ) { doInsert(h, InsertMode.CURRENT) }
                                MenuItem(stringResource(R.string.paint_insert_new_note), XnotesIcons.file, enabled = !insertBusy) {
                                    doInsert(h, InsertMode.NEW_NOTE)
                                }
                                MenuItem(stringResource(R.string.paint_insert_new_canvas), XnotesIcons.canvas, enabled = !insertBusy) {
                                    doInsert(h, InsertMode.NEW_CANVAS)
                                }
                            }
                        }
                    }
                    ToolbarIcon(XnotesIcons.undo, stringResource(R.string.undo), enabled = engine?.canUndo == true && !ui.moving) {
                        engine?.undo(); tick++
                    }
                    ToolbarIcon(XnotesIcons.redo, stringResource(R.string.redo), enabled = engine?.canRedo == true && !ui.moving) {
                        engine?.redo(); tick++
                    }
                    Box {
                        ToolbarIcon(XnotesIcons.layers, stringResource(R.string.paint_layers), active = menu == PaintMenu.LAYERS) {
                            menu = if (menu == PaintMenu.LAYERS) null else PaintMenu.LAYERS
                        }
                        if (menu == PaintMenu.LAYERS && engine != null) {
                            LayersMenu(engine, tick, layerThumbs, onDismiss = { menu = null }) {
                                tick++
                            }
                        }
                    }
                    Box(Modifier.widthIn(min = 1.dp).padding(start = 4.dp))
                },
            ) {
                ToolbarIcon(XnotesIcons.close, stringResource(R.string.close), onClick = { requestClose() })
                Label(
                    when (val t = target) {
                        is PaintTarget.File -> com.xnotes.core.util.DocumentKind.stripSuffix(t.file.name)
                        is PaintTarget.Embedded -> stringResource(R.string.paint_title)
                        is PaintTarget.Draft -> stringResource(R.string.paint_create_new)
                    },
                    Modifier.widthIn(max = 150.dp),
                )
                Separator()

                @Composable
                fun ToolButton(t: PaintTool, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, popupMenu: PaintMenu?, popup: (@Composable () -> Unit)? = null) {
                    val armed = tool == t
                    Box {
                        ToolbarIcon(icon, label, active = armed) {
                            if (armed && popup != null) {
                                menu = if (menu == popupMenu) null else popupMenu
                            } else {
                                if (t != PaintTool.ERASER) previousPaintTool = t
                                if (t == PaintTool.ERASER) toggleEraserFromPen() else {
                                    tool = t
                                    menu = null
                                    viewRef?.onToolChanged()
                                }
                            }
                        }
                        if (armed && menu == popupMenu && popup != null) popup()
                    }
                }

                val brushLabel = stringResource(R.string.paint_brush)
                val smudgeLabel = stringResource(R.string.paint_smudge)
                val eraserLabel = stringResource(R.string.paint_eraser)
                @Composable
                fun brushMenu(title: String) = BrushMenu(
                    title, h?.engine, brush, color, brushSize, opacity, stabilization,
                    pressureSize, pressureOpacity, pressureSensitivity, mirrorX, mirrorY, previews,
                    onBrush = { brush = it }, onSize = { brushSize = it; viewRef?.showSizePreview() }, onOpacity = { opacity = it },
                    onStabilization = { stabilization = it }, onPressureSize = { pressureSize = it },
                    onPressureOpacity = { pressureOpacity = it }, onPressureSensitivity = { pressureSensitivity = it },
                    onMirrorX = { mirrorX = it }, onMirrorY = { mirrorY = it },
                    onDismiss = { menu = null },
                )
                ToolButton(PaintTool.BRUSH, XnotesIcons.brush, brushLabel, PaintMenu.TOOL) { brushMenu(brushLabel) }
                ToolButton(PaintTool.SMUDGE, XnotesIcons.smudge, smudgeLabel, PaintMenu.TOOL) { brushMenu(smudgeLabel) }
                ToolButton(PaintTool.ERASER, XnotesIcons.eraser, eraserLabel, PaintMenu.TOOL) { brushMenu(eraserLabel) }
                ToolbarSizeSlider(brushSize) { brushSize = it; viewRef?.showSizePreview() }
                Separator()
                ToolButton(PaintTool.FILL, XnotesIcons.bucket, stringResource(R.string.paint_fill), null)
                ToolButton(PaintTool.PICK, XnotesIcons.eyedropper, stringResource(R.string.paint_pick), null)
                ToolButton(PaintTool.PAN, XnotesIcons.pan, stringResource(R.string.tool_pan), null)
                ToolButton(PaintTool.SHAPE, XnotesIcons.shape, stringResource(R.string.tool_shape), PaintMenu.SHAPE) {
                    ShapeConfigPopup(editor) { menu = null }
                }
                ToolButton(
                    PaintTool.SELECT,
                    if (lasso) XnotesIcons.lasso else XnotesIcons.select,
                    stringResource(R.string.tool_select),
                    PaintMenu.SELECT,
                ) {
                    ToolMenu(stringResource(R.string.tool_select), onDismiss = { menu = null }) {
                        MenuCard(listOf<MenuGroup>({
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ModeChip(stringResource(R.string.paint_select_rect), !lasso) { lasso = false }
                                    ModeChip(stringResource(R.string.paint_select_lasso), lasso) { lasso = true }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ModeChip(stringResource(R.string.paint_select_new), selectionMode == SelectionMode.REPLACE) { selectionMode = SelectionMode.REPLACE }
                                    ModeChip(stringResource(R.string.paint_select_add), selectionMode == SelectionMode.ADD) { selectionMode = SelectionMode.ADD }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ModeChip(stringResource(R.string.paint_select_subtract), selectionMode == SelectionMode.SUBTRACT) { selectionMode = SelectionMode.SUBTRACT }
                                    ModeChip(stringResource(R.string.paint_select_intersect), selectionMode == SelectionMode.INTERSECT) { selectionMode = SelectionMode.INTERSECT }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ModeChip(stringResource(R.string.paint_select_all), false) { viewRef?.selectAll(); tick++ }
                                    ModeChip(stringResource(R.string.paint_select_invert), false) { viewRef?.invertSelection(); tick++ }
                                }
                            }
                        }))
                    }
                }
                Separator()
                Box {
                    Swatch(color.toComposeColor(), active = menu == PaintMenu.COLOR) {
                        menu = if (menu == PaintMenu.COLOR) null else PaintMenu.COLOR
                    }
                    if (menu == PaintMenu.COLOR) {
                        ColorPickerPopup(color, emptyList(), onDismiss = { menu = null }) { color = it; menu = null }
                    }
                }
                ToolbarIcon(
                    XnotesIcons.palette,
                    stringResource(R.string.paint_palettes_title),
                    active = paletteOpen,
                ) { paletteOpen = true }
                PaintPaletteStrip(activePalette, color, onPick = { color = it })
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().onSizeChanged { canvasAreaSize = it }) {
            when {
                failed -> Text(
                    stringResource(R.string.paint_open_failed),
                    color = palette.text.toComposeColor(),
                    modifier = Modifier.align(Alignment.Center),
                )
                h != null -> {
                    AndroidView(
                        factory = { ctx ->
                            PaintCanvasView(
                                ctx, h.engine, ui,
                                toolOf = { tool },
                                brushOf = { brush },
                                colorOf = { color },
                                sizeOf = { brushSize },
                                opacityOf = { opacity },
                                stabilizationOf = { stabilization },
                                pressureSizeOf = { pressureSize },
                                pressureOpacityOf = { pressureOpacity },
                                pressureSensitivityOf = { pressureSensitivity },
                                mirrorXOf = { mirrorX },
                                mirrorYOf = { mirrorY },
                                lassoOf = { lasso },
                                shapeOf = { editor.hostShapeConfig },
                                snapOf = { editor.snapHeldToShapes },
                                referenceOf = { h.item.reference },
                                showReferenceOf = { referenceVisible },
                                palmRejectionOf = { palmRejection },
                                selectionModeOf = { selectionMode },
                                onPicked = { color = it },
                                onEdit = { tick++ },
                            ).also { viewRef = it }
                        },
                        modifier = Modifier.fillMaxSize().clipToBounds(),
                    )
                    val refBitmap = floatingReference
                    if (floatingReferenceShowing && refBitmap != null && !refBitmap.isRecycled) {
                        FloatingReferenceWindow(
                            bitmap = refBitmap,
                            xDp = floatingReferenceX,
                            yDp = floatingReferenceY,
                            widthDp = floatingReferenceW,
                            heightDp = floatingReferenceH,
                            parentSize = canvasAreaSize,
                            onDrag = { dx, dy ->
                                val parentW = with(density) { canvasAreaSize.width.toDp().value }
                                val parentH = with(density) { canvasAreaSize.height.toDp().value }
                                val w = floatingReferenceW.coerceIn(80f, parentW.coerceAtLeast(80f))
                                val h = floatingReferenceH.coerceIn(80f, parentH.coerceAtLeast(80f))
                                floatingReferenceX = (floatingReferenceX + dx).coerceIn(0f, (parentW - w).coerceAtLeast(0f))
                                floatingReferenceY = (floatingReferenceY + dy).coerceIn(0f, (parentH - h).coerceAtLeast(0f))
                                persistFloatingReferenceGeometry()
                            },
                            onResizeDrag = { dx, dy ->
                                val aspect = refBitmap.width.coerceAtLeast(1).toFloat() / refBitmap.height.coerceAtLeast(1).toFloat()
                                val parentW = with(density) { canvasAreaSize.width.toDp().value }
                                val parentH = with(density) { canvasAreaSize.height.toDp().value }
                                val maxWByParent = (parentW - floatingReferenceX).coerceAtLeast(1f)
                                val maxHByParent = (parentH - floatingReferenceY).coerceAtLeast(1f)
                                val maxW = minOf(maxWByParent, maxHByParent * aspect).coerceAtLeast(1f)
                                val minW = minOf(100f, maxW)
                                val byWidth = floatingReferenceW + dx
                                val byHeight = (floatingReferenceH + dy) * aspect
                                val wanted = if (abs(dx) >= abs(dy * aspect)) byWidth else byHeight
                                val nextW = wanted.coerceIn(minW, maxW)
                                floatingReferenceW = nextW
                                floatingReferenceH = (nextW / aspect).coerceAtLeast(40f)
                                persistFloatingReferenceGeometry()
                            },
                            onClose = {
                                floatingReferenceShowing = false
                                prefs.edit().putBoolean("floating_ref_showing", false).apply()
                            },
                        )
                    }
                    if (ui.selectionActive || ui.moving) {
                        Box(
                            Modifier.align(Alignment.BottomCenter)
                                .padding(start = 12.dp, end = 12.dp, bottom = 24.dp)
                                .widthIn(max = 640.dp)
                                .clip(MaterialTheme.shapes.large)
                                .background(palette.panel.toComposeColor())
                                .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.large),
                        ) {
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (ui.moving) {
                                    ToolbarIcon(XnotesIcons.close, stringResource(R.string.cancel)) { endMove(false) }
                                    ToolbarIcon(XnotesIcons.check, stringResource(R.string.apply)) { endMove(true) }
                                    ToolbarIcon(XnotesIcons.rotateLeft, stringResource(R.string.paint_rotate_left)) {
                                        viewRef?.transformLifted(PaintTransformOp.ROTATE_LEFT); tick++
                                    }
                                    ToolbarIcon(XnotesIcons.rotateRight, stringResource(R.string.paint_rotate_right)) {
                                        viewRef?.transformLifted(PaintTransformOp.ROTATE_RIGHT); tick++
                                    }
                                    ToolbarIcon(XnotesIcons.rotateHalf, stringResource(R.string.paint_rotate_180)) {
                                        viewRef?.transformLifted(PaintTransformOp.ROTATE_180); tick++
                                    }
                                    ToolbarIcon(XnotesIcons.flipHorizontal, stringResource(R.string.paint_flip_h)) {
                                        viewRef?.transformLifted(PaintTransformOp.FLIP_H); tick++
                                    }
                                    ToolbarIcon(XnotesIcons.flipVertical, stringResource(R.string.paint_flip_v)) {
                                        viewRef?.transformLifted(PaintTransformOp.FLIP_V); tick++
                                    }
                                    ToolbarIcon(XnotesIcons.zoomOut, stringResource(R.string.paint_scale_down)) {
                                        viewRef?.transformLifted(PaintTransformOp.SCALE_DOWN); tick++
                                    }
                                    ToolbarIcon(XnotesIcons.zoomIn, stringResource(R.string.paint_scale_up)) {
                                        viewRef?.transformLifted(PaintTransformOp.SCALE_UP); tick++
                                    }
                                    Box {
                                        var alignOpen by remember { mutableStateOf(false) }
                                        ToolbarIcon(XnotesIcons.alignCenter, stringResource(R.string.paint_align), active = alignOpen) { alignOpen = true }
                                        DropdownMenu(expanded = alignOpen, onDismissRequest = { alignOpen = false }) {
                                            @Composable
                                            fun alignItem(label: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, mode: PaintAlign) {
                                                MenuItem(stringResource(label), icon) {
                                                    alignOpen = false
                                                    viewRef?.alignLifted(mode); tick++
                                                }
                                            }
                                            alignItem(R.string.paint_align_left, XnotesIcons.alignLeft, PaintAlign.LEFT)
                                            alignItem(R.string.paint_align_center_h, XnotesIcons.alignCenter, PaintAlign.CENTER_H)
                                            alignItem(R.string.paint_align_right, XnotesIcons.alignRight, PaintAlign.RIGHT)
                                            MenuDivider()
                                            alignItem(R.string.paint_align_top, XnotesIcons.arrowUp, PaintAlign.TOP)
                                            alignItem(R.string.paint_align_center_v, XnotesIcons.alignJustify, PaintAlign.CENTER_V)
                                            alignItem(R.string.paint_align_bottom, XnotesIcons.arrowDown, PaintAlign.BOTTOM)
                                        }
                                    }
                                } else {
                                    ToolbarIcon(XnotesIcons.pan, stringResource(R.string.paint_transform)) {
                                        viewRef?.beginMove(); tick++
                                    }
                                    ToolbarIcon(XnotesIcons.front, stringResource(R.string.paint_selection_to_front)) {
                                        if (viewRef?.selectionToNewLayer(copy = false, above = true, toBack = false, name = context.getString(R.string.paint_layer_selection)) == true) tick++
                                    }
                                    ToolbarIcon(XnotesIcons.duplicate, stringResource(R.string.paint_selection_copy_front)) {
                                        if (viewRef?.selectionToNewLayer(copy = true, above = true, toBack = false, name = context.getString(R.string.paint_layer_copy)) == true) tick++
                                    }
                                    ToolbarIcon(XnotesIcons.crop, stringResource(R.string.paint_crop_to_selection)) {
                                        if (viewRef?.cropToSelection() == true) tick++
                                    }
                                    ToolbarIcon(XnotesIcons.trash, stringResource(R.string.clear)) { clearSelection() }
                                    ToolbarIcon(XnotesIcons.close, stringResource(R.string.paint_deselect)) { deselect() }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }
    if (paletteOpen) {
        PaintPaletteDialog(
            activeId = activePaletteId,
            custom = customPalettes,
            currentColor = color,
            onSelect = { selectPalette(it) },
            onPickColor = { color = it },
            onSaveCustom = { saveCustomPalette(it) },
            onDeleteCustom = { deleteCustomPalette(it) },
            onDismiss = { paletteOpen = false },
        )
    }
    if (shareOpen && holder != null) {
        PaintShareDialog(
            initialTitle = paintingTitle,
            initialAuthor = prefs.getString("share_author", "") ?: "",
            initialCopyright = prefs.getString("share_copyright", "") ?: "",
            initialFormat = PaintExportFormat.fromId(prefs.getString("share_format", null)),
            initialEmbedMetadata = prefs.getBoolean("share_embed_metadata", true),
            signature = shareSignature,
            initialPlaceSignature = prefs.getBoolean("signature_place", true),
            initialPosition = SignaturePosition.fromId(prefs.getString("signature_position", null)),
            initialSize = SignatureSize.fromId(prefs.getString("signature_size", null)),
            busy = shareBusy,
            onDismiss = { if (!shareBusy) shareOpen = false },
            onCreateSignature = { signatureOpen = true },
            onClearSignature = {
                PaintSignatureStore.clear(context)
                shareSignature = null
                prefs.edit().putBoolean("signature_place", false).apply()
            },
            onSave = { req -> startExport(req, save = true) },
            onShare = { req -> startExport(req, save = false) },
        )
    }
    if (signatureOpen) {
        SignatureCaptureDialog(
            initial = shareSignature,
            onDismiss = { signatureOpen = false },
            onSave = { sig ->
                if (PaintSignatureStore.save(context, sig)) {
                    shareSignature = sig
                    prefs.edit().putBoolean("signature_place", true).apply()
                } else {
                    editor.say(context.getString(R.string.paint_signature_save_failed))
                }
                signatureOpen = false
            },
        )
    }
}

@Composable
private fun ToolbarSizeSlider(size: Float, onSize: (Float) -> Unit) {
    val palette = LocalPalette.current
    Row(
        Modifier.width(196.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            stringResource(R.string.paint_size),
            color = palette.textDim.toComposeColor(),
            fontSize = 11.sp,
            maxLines = 1,
        )
        CompositionLocalProvider(LocalSliderButtons provides false) {
            StepSlider(
                value = size.coerceIn(1f, 400f),
                onValueChange = { onSize(it.coerceIn(1f, 400f)) },
                valueRange = 1f..400f,
                colors = SliderDefaults.colors(),
                modifier = Modifier.weight(1f).height(26.dp),
            )
        }
        Text(
            size.roundToInt().toString(),
            color = palette.text.toComposeColor(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 24.dp),
        )
    }
}

@Composable
private fun BrushMenu(
    title: String,
    engine: PaintEngine?,
    brush: String,
    color: Rgba,
    size: Float,
    opacity: Float,
    stabilization: Float,
    pressureSize: Float,
    pressureOpacity: Float,
    pressureSensitivity: Float,
    mirrorX: Boolean,
    mirrorY: Boolean,
    previews: MutableMap<String, ImageBitmap>,
    onBrush: (String) -> Unit,
    onSize: (Float) -> Unit,
    onOpacity: (Float) -> Unit,
    onStabilization: (Float) -> Unit,
    onPressureSize: (Float) -> Unit,
    onPressureOpacity: (Float) -> Unit,
    onPressureSensitivity: (Float) -> Unit,
    onMirrorX: (Boolean) -> Unit,
    onMirrorY: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    val current = PaintBrushes.of(brush)
    var selectedSet by remember { mutableStateOf(current.set) }
    var settingsMode by remember { mutableStateOf(false) }
    val setListState = rememberLazyListState(
        initialFirstVisibleItemIndex = PaintBrushes.SETS.indexOfFirst { it.first == selectedSet }.coerceAtLeast(0),
    )
    LaunchedEffect(selectedSet) {
        val idx = PaintBrushes.SETS.indexOfFirst { it.first == selectedSet }
        if (idx >= 0) setListState.animateScrollToItem(idx)
    }
    SheetDialog(
        title = title,
        text = "${current.set} · ${current.name}",
        onDismiss = onDismiss,
        width = 360.dp,
        gap = 10.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.done), kind = ButtonKind.CONFIRM, onClick = onDismiss)
            }
        },
    ) {
        PanelSegmented(
            options = listOf(stringResource(R.string.paint_brushes), stringResource(R.string.settings)),
            selected = if (settingsMode) 1 else 0,
            onSelect = { settingsMode = it == 1 },
            height = 34.dp,
            sunken = true,
        )
        if (!settingsMode) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(XnotesIcons.brush, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(16.dp))
                    Text(
                        stringResource(R.string.paint_brush_sets),
                        color = palette.text.toComposeColor(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        PaintBrushes.SETS.size.toString(),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.sp,
                    )
                }
                LazyRow(
                    state = setListState,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                ) {
                    items(PaintBrushes.SETS, key = { it.first }) { (setName, _) ->
                        PanelChip(setName, selected = setName == selectedSet) { selectedSet = setName }
                    }
                }
                val brushes = remember(selectedSet) { PaintBrushes.brushesIn(selectedSet) }
                Row(
                    Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        selectedSet,
                        color = palette.text.toComposeColor(),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier.clip(RoundedCornerShape(8.dp))
                            .background(panelColors().raised)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            brushes.size.toString(),
                            color = palette.textDim.toComposeColor(),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                LazyColumn(
                    Modifier.fillMaxWidth().height(292.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 4.dp),
                ) {
                    items(brushes, key = { it.id }) { b ->
                        BrushLibraryRow(
                            brush = b,
                            engine = engine,
                            ink = palette.text,
                            previews = previews,
                            selected = b.id == current.id,
                        ) { onBrush(b.id) }
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PanelCard(padding = PaddingValues(8.dp)) {
                    Box(
                        Modifier.fillMaxWidth().height(64.dp).clip(MaterialTheme.shapes.small)
                            .background(panelColors().well),
                    ) {
                        LaunchedEffect(engine, current.id, palette.text) {
                            if (current.id !in previews) {
                                val bmp = withContext(Dispatchers.Default) {
                                    runCatching { engine?.brushPreview(current.id, palette.text, 520, 112) }.getOrNull()
                                }
                                if (bmp != null) {
                                    if (previews.size > 180) previews.clear()
                                    previews[current.id] = bmp.asImageBitmap()
                                }
                            }
                        }
                        BrushPreviewBox(previews[current.id], Modifier.fillMaxSize(), framed = false)
                    }
                }
                MenuCard(listOf<MenuGroup>({
                    PaintSlider(stringResource(R.string.paint_size), "${size.roundToInt()}", size, 1f..400f, onSize)
                    PaintSlider(stringResource(R.string.paint_opacity), "${(opacity * 100f).roundToInt()}%", opacity * 100f, 1f..100f) { onOpacity(it / 100f) }
                    PaintSlider(stringResource(R.string.caption_stabilization), "${(stabilization * 100f).roundToInt()}%", stabilization * 100f, 0f..100f) { onStabilization(it / 100f) }
                }))
                MenuCard(listOf<MenuGroup>({
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(XnotesIcons.sliders, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(16.dp))
                        Text(
                            stringResource(R.string.paint_pressure),
                            color = palette.text.toComposeColor(),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Box(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 2.dp)) {
                        PressureCurvePreview(
                            pressureSize, pressureOpacity, pressureSensitivity,
                            Modifier.fillMaxWidth().height(38.dp),
                        )
                    }
                    PaintSlider(stringResource(R.string.paint_pressure_size), "${(pressureSize * 100f).roundToInt()}%", pressureSize * 100f, 0f..100f) { onPressureSize(it / 100f) }
                    PaintSlider(stringResource(R.string.paint_pressure_opacity), "${(pressureOpacity * 100f).roundToInt()}%", pressureOpacity * 100f, 0f..100f) { onPressureOpacity(it / 100f) }
                    PaintSlider(stringResource(R.string.paint_pressure_sensitivity), "${(pressureSensitivity * 100f).roundToInt()}%", pressureSensitivity * 100f, 0f..100f) { onPressureSensitivity(it / 100f) }
                }))
                MenuCard(listOf<MenuGroup>({
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(XnotesIcons.mirror, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(16.dp))
                            Text(
                                stringResource(R.string.paint_symmetry),
                                color = palette.text.toComposeColor(),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PanelChip(stringResource(R.string.paint_mirror_h), selected = mirrorX) { onMirrorX(!mirrorX) }
                            PanelChip(stringResource(R.string.paint_mirror_v), selected = mirrorY) { onMirrorY(!mirrorY) }
                        }
                    }
                }))
            }
        }
    }
}

@Composable
private fun BrushLibraryRow(
    brush: PaintBrush,
    engine: PaintEngine?,
    ink: Rgba,
    previews: MutableMap<String, ImageBitmap>,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    LaunchedEffect(engine, brush.id, ink) {
        if (brush.id !in previews) {
            val bmp = withContext(Dispatchers.Default) {
                runCatching { engine?.brushPreview(brush.id, ink, 520, 112) }.getOrNull()
            }
            if (bmp != null) {
                if (previews.size > 180) previews.clear()
                previews[brush.id] = bmp.asImageBitmap()
            }
        }
    }
    val shape = MaterialTheme.shapes.medium
    val previewShape = MaterialTheme.shapes.small
    Row(
        Modifier.fillMaxWidth().height(58.dp).clip(shape)
            .background(if (selected) palette.selectionBackground.toComposeColor() else panelColors().card)
            .border(
                1.dp,
                if (selected) palette.accent.toComposeColor() else palette.border.toComposeColor().copy(alpha = 0.55f),
                shape,
            )
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(start = 8.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.weight(0.42f).height(40.dp).clip(previewShape)
                .background(panelColors().well)
                .border(1.dp, palette.border.toComposeColor().copy(alpha = 0.45f), previewShape),
        ) {
            BrushPreviewBox(previews[brush.id], Modifier.fillMaxSize(), framed = false)
        }
        Text(
            brush.name,
            color = (if (selected) palette.selectionForeground else palette.text).toComposeColor(),
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.58f),
        )
        if (selected) {
            Icon(XnotesIcons.check, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun PaintSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().height(30.dp).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            label,
            color = palette.textDim.toComposeColor(),
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(88.dp),
        )
        StepSlider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(),
            modifier = Modifier.weight(1f).height(24.dp),
        )
        Text(
            valueText,
            color = palette.text.toComposeColor(),
            fontSize = 10.5.sp,
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.width(35.dp),
        )
    }
}

/** Live diagram of how raw pen pressure turns into stroke width and opacity. */
@Composable
private fun PressureCurvePreview(sizeInfluence: Float, opacityInfluence: Float, sensitivity: Float, modifier: Modifier) {
    val palette = LocalPalette.current
    val accent = palette.accent.toComposeColor()
    val dim = palette.textDim.toComposeColor()
    Box(
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(panelColors().well)
            .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.small)
            .padding(5.dp),
    ) {
        ComposeCanvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@ComposeCanvas
            drawLine(dim.copy(alpha = 0.35f), Offset(0f, h), Offset(w, h), strokeWidth = 1f)
            drawLine(dim.copy(alpha = 0.35f), Offset(0f, 0f), Offset(0f, h), strokeWidth = 1f)
            val gamma = (2.0f - 1.5f * sensitivity.coerceIn(0f, 1f)).coerceIn(0.5f, 2.0f)
            val steps = 40
            var prevX = 0f
            var prevY = h
            for (i in 0..steps) {
                val raw = i.toFloat() / steps
                val shaped = if (raw >= 1f) 1f else Math.pow(raw.toDouble(), gamma.toDouble()).toFloat()
                val widthScale = 1f - sizeInfluence.coerceIn(0f, 1f) * (1f - shaped)
                val opacityScale = 1f - opacityInfluence.coerceIn(0f, 1f) * (1f - shaped)
                val x = raw * w
                val y = h * (1f - widthScale)
                if (i > 0) {
                    drawLine(
                        accent.copy(alpha = (0.3f + 0.7f * opacityScale).coerceIn(0f, 1f)),
                        Offset(prevX, prevY),
                        Offset(x, y),
                        strokeWidth = (1.2f + 4.5f * widthScale).coerceAtLeast(1f),
                    )
                }
                prevX = x
                prevY = y
            }
        }
    }
}

@Composable
private fun BrushPreviewBox(image: ImageBitmap?, modifier: Modifier, framed: Boolean = true) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.small
    Box(
        modifier
            .then(
                if (framed) Modifier.clip(shape).background(androidx.compose.ui.graphics.Color.White)
                    .border(1.dp, palette.border.toComposeColor(), shape)
                else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) Image(image, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun LayersMenu(
    engine: PaintEngine,
    tick: Int,
    thumbs: Map<Int, Bitmap>,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    tick
    val layers = engine.layerInfos()
    val active = engine.activeLayer
    val newName = stringResource(R.string.layer_n, layers.size)
    var renaming by remember { mutableStateOf<PaintLayerInfo?>(null) }
    ToolMenu(
        stringResource(R.string.paint_layers),
        onDismiss = onDismiss,
        width = 320.dp,
        action = {
            ToolbarIcon(XnotesIcons.plus, stringResource(R.string.paint_add_layer)) {
                engine.addLayer(newName)
                onChanged()
            }
        },
    ) {
        val top = layers.asReversed()
        MenuCard(top.mapIndexed<PaintLayerInfo, MenuGroup> { i, l ->
            {
                PaintLayerRow(
                    l,
                    thumbs[l.id]?.asImageBitmap(),
                    selected = l.id == active?.id,
                    canMergeDown = i < top.size - 1,
                    canDelete = layers.size > 1,
                    canClip = l.clipped || i < top.size - 1,
                    engine = engine,
                    onRename = { renaming = l },
                    onChanged = onChanged,
                )
            }
        })
    }
    renaming?.let { l ->
        PaintRenameDialog(
            initial = l.name,
            title = stringResource(R.string.paint_rename_layer),
            onConfirm = { name ->
                renaming = null
                if (engine.renameLayer(l.id, name)) onChanged()
            },
            onDismiss = { renaming = null },
        )
    }
}

@Composable
private fun PaintRenameDialog(initial: String, title: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(80) },
                singleLine = true,
                label = { Text(stringResource(R.string.layer_name)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun PaintLayerRow(
    l: PaintLayerInfo,
    thumb: ImageBitmap?,
    selected: Boolean,
    canMergeDown: Boolean,
    canDelete: Boolean,
    canClip: Boolean,
    engine: PaintEngine,
    onRename: () -> Unit,
    onChanged: () -> Unit,
) {
    val palette = LocalPalette.current
    var opacity by remember(l.id, l.opacity) { mutableFloatStateOf(l.opacity) }
    Column(Modifier.background(if (selected) palette.selectionBackground.toComposeColor() else androidx.compose.ui.graphics.Color.Transparent)) {
        Row(
            Modifier.fillMaxWidth().height(56.dp)
                .clickable { if (engine.selectLayer(l.id)) onChanged() }
                .padding(start = 10.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val shape = MaterialTheme.shapes.extraSmall
            Box(Modifier.size(40.dp).clip(shape).background(androidx.compose.ui.graphics.Color.White).border(1.dp, palette.border.toComposeColor(), shape)) {
                if (thumb != null) Image(thumb, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(
                    l.name.ifBlank { stringResource(R.string.layer_n, l.id) },
                    color = (if (selected) palette.selectionForeground else palette.text).toComposeColor(),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val tags = listOfNotNull(
                    stringResource(R.string.paint_reference_layer_tag).takeIf { l.reference },
                    l.blend.takeIf { it != "normal" }?.replaceFirstChar { it.uppercase() },
                    stringResource(R.string.paint_alpha_lock).takeIf { l.alphaLock },
                    stringResource(R.string.paint_clipping).takeIf { l.clipped },
                )
                if (tags.isNotEmpty()) Text(tags.joinToString(", "), color = palette.textDim.toComposeColor(), fontSize = 11.sp, maxLines = 1)
            }
            ToolbarIcon(if (l.visible) XnotesIcons.eye else XnotesIcons.eyeOff, stringResource(R.string.paint_visible)) {
                if (engine.setLayerVisible(l.id, !l.visible)) onChanged()
            }
            PaintLayerActions(l, canMergeDown, canDelete, canClip, engine, onRename, onChanged)
        }
        if (selected) {
            MenuSlider(
                stringResource(R.string.paint_opacity), opacity * 100f, 0f..100f, child = true,
                onChangeFinished = { if (engine.setLayerOpacity(l.id, opacity)) onChanged() },
            ) { opacity = it / 100f }
        }
    }
}

@Composable
private fun PaintLayerActions(
    l: PaintLayerInfo,
    canMergeDown: Boolean,
    canDelete: Boolean,
    canClip: Boolean,
    engine: PaintEngine,
    onRename: () -> Unit,
    onChanged: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var blends by remember { mutableStateOf(false) }
    Box {
        ToolbarIcon(XnotesIcons.more, stringResource(R.string.more)) { open = true; blends = false }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun act(block: () -> Boolean) {
                open = false
                if (block()) onChanged()
            }
            if (blends) {
                MenuBack(stringResource(R.string.paint_blend)) { blends = false }
                MenuDivider()
                for (b in PAINT_BLENDS) {
                    ChoiceMenuItem(selected = b == l.blend, onClick = { act { engine.setLayerBlend(l.id, b) } }) { fg ->
                        Text(b.replaceFirstChar { it.uppercase() }, color = fg)
                    }
                }
            } else {
                MenuItem(stringResource(R.string.rename), XnotesIcons.rename) { open = false; onRename() }
                MenuItem(stringResource(R.string.duplicate), XnotesIcons.duplicate) { act { engine.duplicateLayer(l.id) != null } }
                MenuItem(stringResource(R.string.paint_merge_down), XnotesIcons.arrowDown, enabled = canMergeDown) { act { engine.mergeDown(l.id) } }
                MenuItem(stringResource(R.string.paint_clear_layer), XnotesIcons.eraser) { act { engine.clearLayer(l.id) } }
                MenuDivider()
                MenuItem(stringResource(R.string.paint_flip_h), XnotesIcons.flipHorizontal) { act { engine.flipLayer(l.id, true) } }
                MenuItem(stringResource(R.string.paint_flip_v), XnotesIcons.flipVertical) { act { engine.flipLayer(l.id, false) } }
                MenuDivider()
                MenuItem(stringResource(R.string.paint_blend), XnotesIcons.contrast, more = true) { blends = true }
                MenuItem(stringResource(R.string.paint_alpha_lock), if (l.alphaLock) XnotesIcons.check else XnotesIcons.lock) {
                    act { engine.setLayerAlphaLock(l.id, !l.alphaLock) }
                }
                MenuItem(
                    stringResource(R.string.paint_clipping),
                    if (l.clipped) XnotesIcons.check else XnotesIcons.link,
                    enabled = canClip,
                ) {
                    act { engine.setLayerClipped(l.id, !l.clipped) }
                }
                MenuDivider()
                MenuItem(stringResource(R.string.paint_move_up), XnotesIcons.arrowUp) { act { engine.moveLayer(l.id, 1) } }
                MenuItem(stringResource(R.string.paint_move_down), XnotesIcons.arrowDown) { act { engine.moveLayer(l.id, -1) } }
                if (canDelete) {
                    MenuDivider()
                    MenuItem(stringResource(R.string.delete), XnotesIcons.trash, danger = true) { act { engine.deleteLayer(l.id) } }
                }
            }
        }
    }
}

/** The painting canvas view: draws tiles and overlays, handles brushes, shapes, selection and pan/zoom. */
private class PaintCanvasView(
    context: Context,
    private val engine: PaintEngine,
    private val ui: PaintUi,
    private val toolOf: () -> PaintTool,
    private val brushOf: () -> String,
    private val colorOf: () -> Rgba,
    private val sizeOf: () -> Float,
    private val opacityOf: () -> Float,
    private val stabilizationOf: () -> Float,
    private val pressureSizeOf: () -> Float,
    private val pressureOpacityOf: () -> Float,
    private val pressureSensitivityOf: () -> Float,
    private val mirrorXOf: () -> Boolean,
    private val mirrorYOf: () -> Boolean,
    private val lassoOf: () -> Boolean,
    private val shapeOf: () -> ShapeConfig,
    private val snapOf: () -> Boolean,
    private val referenceOf: () -> String?,
    private val showReferenceOf: () -> Boolean,
    private val palmRejectionOf: () -> Boolean,
    private val selectionModeOf: () -> SelectionMode,
    private val onPicked: (Rgba) -> Unit,
    private val onEdit: () -> Unit,
) : View(context) {
    private var fitted = false
    private var stroking = false
    private var pinch: FloatArray? = null
    private var anchor = Pt.ZERO
    private var drag: FloatArray? = null
    private val draft = ArrayList<Float>()
    private val strokePoints = ArrayList<Pt>()
    private var strokeBatch = FloatArray(0)
    private val slop = 4 * resources.displayMetrics.density
    private var strokeMoveX = 0f
    private var strokeMoveY = 0f
    private var panning = false
    private var panLastX = 0f
    private var panLastY = 0f

    private val dwell: Runnable = object : Runnable {
        override fun run() {
            if (stroking && snapOf() && strokePoints.size >= 8) {
                val rec = ShapeRecognizer.recognizePoints(strokePoints.toList())
                if (rec != null) {
                    engine.cancelStroke()
                    stroking = false
                    val fill = shapeOf().fillFor(rec.kind, colorOf())
                    val shape = rec.toShape(colorOf(), sizeOf().toDouble(), fill, false, 0.0, false, 0.0, 0.0)
                    drawShape(shape)
                    strokePoints.clear()
                    onEdit()
                    invalidate()
                    return
                }
            }
            if (stroking) postDelayed(this, SNAP_DWELL_MS)
        }
    }

    private val density = resources.displayMetrics.density
    private val checkerBitmap: Bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).also { bmp ->
        val c = Canvas(bmp)
        val p = Paint()
        p.color = Color.rgb(245, 245, 245)
        c.drawRect(0f, 0f, 24f, 24f, p)
        c.drawRect(24f, 24f, 48f, 48f, p)
        p.color = Color.rgb(225, 225, 225)
        c.drawRect(24f, 0f, 48f, 24f, p)
        c.drawRect(0f, 24f, 24f, 48f, p)
    }
    private val checkerShader = android.graphics.BitmapShader(checkerBitmap, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
    private val checkerPaint = Paint().apply { shader = checkerShader }
    private val checkerMatrix = Matrix()
    private val scratchPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scratchPaint2 = Paint(Paint.ANTI_ALIAS_FLAG)
    private val liftedPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
        color = Color.argb(255, 0, 140, 200)
    }
    private val outlineWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
        color = Color.WHITE
    }
    private val outlineDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = Color.BLACK
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(6 * density, 4 * density), 0f)
    }
    private val sizePreviewOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        color = Color.WHITE
    }
    private val sizePreviewInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
        color = Color.BLACK
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(5 * density, 4 * density), 0f)
    }
    private var sizePreviewVisible = false
    private val hideSizePreviewRunnable = Runnable {
        sizePreviewVisible = false
        invalidate()
    }
    private val shapePath = Path()
    private val outlinePath = Path()
    private val referencePath = Path()
    private var outlineScratch = FloatArray(0)
    private val drawClip = RectF()
    private var refCacheId: String? = null
    private var refCacheGeo: ReferenceGeometry? = null
    // Reference guides are an editor overlay only (never painted into layers or exports).
    private val refThinStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        color = Color.argb(95, 45, 105, 165)
    }
    private val refStrongStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        color = Color.argb(150, 45, 105, 165)
    }
    private val refAccentStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        color = Color.argb(180, 190, 60, 60)
    }
    private val refThinFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; color = Color.argb(120, 45, 105, 165)
    }
    private val refStrongFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; color = Color.argb(165, 45, 105, 165)
    }
    private val refAccentFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; color = Color.argb(195, 190, 60, 60)
    }

    init { isClickable = true }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!fitted && w > 0 && h > 0) {
            fitted = true
            fitCanvas()
        }
    }

    fun fitCanvas() {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val zoom = 0.92f * min(w / engine.width.toFloat(), h / engine.height.toFloat())
        ui.view[0] = (w - engine.width * zoom) / 2f
        ui.view[1] = (h - engine.height * zoom) / 2f
        ui.view[2] = zoom.coerceIn(0.01f, 64f)
        ui.viewTick++
        invalidate()
    }

    private fun cancelLiftIfMoving() {
        val bmp = ui.lifted
        if (bmp != null) {
            if (ui.moving) engine.cancelLift(bmp) else if (!bmp.isRecycled) bmp.recycle()
        }
        ui.lifted = null
        ui.liftedMatrix = null
        ui.liftedBounds = null
        ui.moving = false
    }

    fun showSizePreview() {
        removeCallbacks(hideSizePreviewRunnable)
        sizePreviewVisible = true
        postDelayed(hideSizePreviewRunnable, SIZE_PREVIEW_MS)
        invalidate()
    }

    private fun hideSizePreview() {
        if (!sizePreviewVisible) return
        removeCallbacks(hideSizePreviewRunnable)
        sizePreviewVisible = false
        invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hideSizePreviewRunnable)
        super.onDetachedFromWindow()
    }

    fun onToolChanged() {
        if (stroking) endStroke()
        removeCallbacks(dwell)
        panning = false
        ui.shape = null
        ui.outline = null
        ui.selectionActive = false
        ui.selectionPath = null
        ui.selectionBounds = null
        cancelLiftIfMoving()
        hideSizePreview()
        invalidate()
    }

    fun abortPending() {
        removeCallbacks(dwell)
        panning = false
        if (stroking) {
            engine.cancelStroke()
            stroking = false
        }
        cancelLiftIfMoving()
        ui.selectionActive = false
        ui.selectionPath = null
        ui.selectionBounds = null
        ui.outline = null
    }

    /** Input mode toggled (palm rejection on/off): drop any in-flight single-pointer gesture cleanly. */
    fun onInputModeChanged() {
        removeCallbacks(dwell)
        if (stroking) {
            engine.cancelStroke()
            stroking = false
            strokePoints.clear()
        }
        pinch = null
        drag = null
        panning = false
        ui.shape = null
        hideSizePreview()
        invalidate()
    }

    fun dirtyCanvas(l: Int, t: Int, r: Int, b: Int, full: Boolean) {
        if (full) { postInvalidate(); return }
        val z = ui.view[2]
        val px = ui.view[0]; val py = ui.view[1]
        val left = floor(l * z + px).toInt() - 2
        val top = floor(t * z + py).toInt() - 2
        val right = ceil(r * z + px).toInt() + 2
        val bottom = ceil(b * z + py).toInt() + 2
        postInvalidate(left, top, right, bottom)
    }

    private fun cx(x: Float) = (x - ui.view[0]) / ui.view[2]
    private fun cy(y: Float) = (y - ui.view[1]) / ui.view[2]

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // Never let zoomed/panned paint pixels escape the canvas bounds into the toolbar or overlays.
        canvas.clipRect(0f, 0f, width.toFloat(), height.toFloat())
        val px = ui.view[0]
        val py = ui.view[1]
        val z = ui.view[2]
        val cw = engine.width.toFloat()
        val ch = engine.height.toFloat()
        // Checkerboard under the painting so transparent pixels are visible, drawn as one tiled
        // shader rect instead of thousands of per-square draw calls.
        val viewL = max(0f, px)
        val viewT = max(0f, py)
        val viewR = min(width.toFloat(), px + cw * z)
        val viewB = min(height.toFloat(), py + ch * z)
        if (viewR > viewL && viewB > viewT) {
            canvas.save()
            canvas.clipRect(viewL, viewT, viewR, viewB)
            checkerMatrix.setTranslate(((px % 48f) + 48f) % 48f, ((py % 48f) + 48f) % 48f)
            checkerShader.setLocalMatrix(checkerMatrix)
            canvas.drawRect(viewL, viewT, viewR, viewB, checkerPaint)
            canvas.restore()
        }
        canvas.save()
        canvas.translate(px, py)
        canvas.scale(z, z)
        val clipL = floor(-px / z).coerceAtLeast(0f)
        val clipT = floor(-py / z).coerceAtLeast(0f)
        val clipR = ceil((width - px) / z).coerceAtMost(cw)
        val clipB = ceil((height - py) / z).coerceAtMost(ch)
        canvas.clipRect(0f, 0f, cw, ch)
        if (clipR > clipL && clipB > clipT) {
            drawClip.set(clipL, clipT, clipR, clipB)
            engine.drawLayers(canvas, drawClip, scale = z)
        }
        // Drawing references: an on-screen guide over the artwork, omitted from every save/export.
        val refId = referenceOf()
        if (refId != null && showReferenceOf()) {
            val geo = if (refCacheId == refId) refCacheGeo else PaintReferences.geometry(refId, cw, ch).also {
                refCacheId = refId
                refCacheGeo = it
            }
            if (geo != null && !geo.isEmpty) drawReference(canvas, geo, density / z)
        }
        // Lifted selection bitmap being moved/scaled.
        val lifted = ui.lifted
        val liftM = ui.liftedMatrix
        if (lifted != null && !lifted.isRecycled && liftM != null) {
            canvas.drawBitmap(lifted, liftM, liftedPaint)
        }
        canvas.restore()

        // Shape preview and selection outline in screen space.
        ui.shape?.let { shape ->
            for (p in shape.paths()) for (c in p.contours) {
                val pts = PathFlattener.flatten(c, 0.5 / z)
                shapePath.rewind()
                pts.forEachIndexed { i, pt ->
                    val sx = (pt.x * z + px).toFloat(); val sy = (pt.y * z + py).toFloat()
                    if (i == 0) shapePath.moveTo(sx, sy) else shapePath.lineTo(sx, sy)
                }
                if (c.closed) shapePath.close()
                canvas.drawPath(shapePath, accentPaint)
            }
        }
        val outline = ui.outline
        if (outline != null && outline.size >= 6) {
            val moving = ui.liftedMatrix?.takeIf { ui.moving }
            val pts = if (moving != null) {
                if (outlineScratch.size < outline.size) outlineScratch = FloatArray(outline.size)
                outline.copyInto(outlineScratch, 0, 0, outline.size)
                val origin = ui.liftedBounds
                if (origin != null) {
                    var i = 0
                    while (i + 1 < outline.size) {
                        outlineScratch[i] -= origin.left
                        outlineScratch[i + 1] -= origin.top
                        i += 2
                    }
                }
                val view = outlineScratch.copyOf(outline.size)
                moving.mapPoints(view)
                view
            } else outline
            outlinePath.rewind()
            for (i in pts.indices step 2) {
                val sx = (pts[i] * z + px).toFloat(); val sy = (pts[i + 1] * z + py).toFloat()
                if (i == 0) outlinePath.moveTo(sx, sy) else outlinePath.lineTo(sx, sy)
            }
            outlinePath.close()
            canvas.drawPath(outlinePath, outlineWhitePaint)
            canvas.drawPath(outlinePath, outlineDarkPaint)
        }

        // Brush-size ring, shown while the toolbar size slider (or brush settings) is adjusted.
        // Drawn in view space so its diameter matches what the brush will paint at the current zoom.
        if (sizePreviewVisible && width > 0 && height > 0) {
            val radius = (sizeOf() * z * 0.5f).coerceAtLeast(2.5f * density)
            val centerX = width * 0.5f
            val centerY = height * 0.5f
            canvas.save()
            canvas.clipRect(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawCircle(centerX, centerY, radius, sizePreviewOuterPaint)
            canvas.drawCircle(centerX, centerY, radius, sizePreviewInnerPaint)
            canvas.restore()
        }
    }

    private fun drawReference(canvas: Canvas, geo: ReferenceGeometry, unit: Float) {
        refThinStroke.strokeWidth = 1.05f * unit
        refStrongStroke.strokeWidth = 1.55f * unit
        refAccentStroke.strokeWidth = 1.95f * unit
        fun stroke(w: RefWeight) = when (w) {
            RefWeight.THIN -> refThinStroke
            RefWeight.STRONG -> refStrongStroke
            RefWeight.ACCENT -> refAccentStroke
        }
        fun fill(w: RefWeight) = when (w) {
            RefWeight.THIN -> refThinFill
            RefWeight.STRONG -> refStrongFill
            RefWeight.ACCENT -> refAccentFill
        }
        for (l in geo.lines) canvas.drawLine(l.x1, l.y1, l.x2, l.y2, stroke(l.weight))
        for (c in geo.circles) canvas.drawCircle(c.cx, c.cy, c.r, stroke(c.weight))
        for (d in geo.dots) canvas.drawCircle(d.cx, d.cy, d.r, fill(d.weight))
        for (p in geo.polylines) {
            if (p.points.size < 4) continue
            referencePath.rewind()
            var i = 0
            while (i + 1 < p.points.size) {
                if (i == 0) referencePath.moveTo(p.points[i], p.points[i + 1])
                else referencePath.lineTo(p.points[i], p.points[i + 1])
                i += 2
            }
            if (p.closed) referencePath.close()
            canvas.drawPath(referencePath, stroke(p.weight))
        }
    }

    private fun isStylusPointer(e: MotionEvent, idx: Int): Boolean {
        val t = e.getToolType(idx)
        return t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER
    }

    private fun stylusPointerIndex(e: MotionEvent): Int {
        for (i in 0 until e.pointerCount) if (isStylusPointer(e, i)) return i
        return -1
    }

    /**
     * The single-pointer [action] this pointer is responsible for. A finger going down/up beside a
     * stylus must not start or finish the stylus stroke, so other pointers map to -1.
     */
    private fun effectiveAction(e: MotionEvent, idx: Int): Int = when (e.actionMasked) {
        MotionEvent.ACTION_DOWN -> if (idx == 0) MotionEvent.ACTION_DOWN else -1
        MotionEvent.ACTION_POINTER_DOWN -> if (e.actionIndex == idx) MotionEvent.ACTION_DOWN else -1
        MotionEvent.ACTION_MOVE -> MotionEvent.ACTION_MOVE
        MotionEvent.ACTION_POINTER_UP -> if (e.actionIndex == idx) MotionEvent.ACTION_UP else -1
        MotionEvent.ACTION_UP -> if (idx == 0) MotionEvent.ACTION_UP else -1
        MotionEvent.ACTION_CANCEL -> MotionEvent.ACTION_CANCEL
        else -> -1
    }

    private fun handleToolTouch(e: MotionEvent, idx: Int, pen: Boolean): Boolean {
        if (ui.moving) return moveSelection(e, idx, allowPinch = false)
        pinch = null
        val action = effectiveAction(e, idx)
        when (toolOf()) {
            PaintTool.BRUSH, PaintTool.SMUDGE, PaintTool.ERASER -> paint(e, pen, idx)
            PaintTool.PAN -> panTouch(e, idx)
            PaintTool.SHAPE -> shapeTouch(e, idx)
            PaintTool.SELECT -> selectTouch(e, idx)
            PaintTool.FILL -> if (action == MotionEvent.ACTION_UP) {
                if (engine.fill(cx(e.getX(idx)), cy(e.getY(idx)), colorOf())) onEdit()
            }
            PaintTool.PICK -> if (action == MotionEvent.ACTION_UP) {
                engine.pick(cx(e.getX(idx)), cy(e.getY(idx)))?.let { onPicked(it.copy(a = 255)) }
            }
        }
        return true
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        PaintPenButton.onMotion(e)
        if (e.actionMasked == MotionEvent.ACTION_DOWN) hideSizePreview()
        val palmRejection = palmRejectionOf()
        if (palmRejection) {
            val stylusIdx = stylusPointerIndex(e)
            if (stylusIdx >= 0) return handleToolTouch(e, stylusIdx, pen = true)
            if (e.pointerCount >= 2 && e.getToolType(0) != MotionEvent.TOOL_TYPE_STYLUS) {
                if (ui.moving) return true
                if (stroking) endStroke()
                panning = false
                ui.shape = null
                draft.clear()
                gesture(e)
                invalidate()
                return true
            }
            // Palm rejection: a finger or palm alone never draws; only the stylus pen draws.
            return true
        }
        if (ui.moving) return moveSelection(e)
        if (e.pointerCount >= 2 && e.getToolType(0) != MotionEvent.TOOL_TYPE_STYLUS) {
            if (stroking) endStroke()
            panning = false
            ui.shape = null
            draft.clear()
            gesture(e)
            invalidate()
            return true
        }
        val pen = e.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER
        return handleToolTouch(e, 0, pen)
    }

    /** Dedicated pan tool: one-pointer drag moves the canvas and never lays down ink. */
    private fun panTouch(e: MotionEvent, idx: Int = 0) {
        val action = effectiveAction(e, idx)
        val x = e.getX(idx)
        val y = e.getY(idx)
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                panning = true
                panLastX = x
                panLastY = y
            }
            MotionEvent.ACTION_MOVE -> if (panning) {
                ui.view[0] += x - panLastX
                ui.view[1] += y - panLastY
                panLastX = x
                panLastY = y
                ui.viewTick++
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> panning = false
        }
    }

    override fun onHoverEvent(e: MotionEvent): Boolean {
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
            PaintPenButton.onMotion(e)
            return true
        }
        return super.onHoverEvent(e)
    }

    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
            PaintPenButton.onMotion(e)
            return true
        }
        return super.onGenericMotionEvent(e)
    }

    private fun pressureK(e: MotionEvent, idx: Int, pen: Boolean): Float =
        if (pen) e.getPressure(idx).coerceIn(0.05f, 1f) else 1f

    private fun historicalPressure(e: MotionEvent, idx: Int, historyIndex: Int, pen: Boolean): Float =
        if (pen) e.getHistoricalPressure(idx, historyIndex).coerceIn(0.05f, 1f) else 1f

    private fun paint(e: MotionEvent, pen: Boolean, idx: Int = 0) {
        val action = effectiveAction(e, idx)
        if (action < 0) return
        val x = e.getX(idx)
        val y = e.getY(idx)
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                val kind = when (toolOf()) {
                    PaintTool.ERASER -> PaintStrokeKind.ERASER
                    PaintTool.SMUDGE -> PaintStrokeKind.SMUDGE
                    else -> PaintStrokeKind.BRUSH
                }
                if (engine.beginStroke(
                        kind, brushOf(), colorOf(), sizeOf(), opacityOf(), stabilizationOf(),
                        pressureSizeOf(), pressureOpacityOf(), pressureSensitivityOf(),
                        mirrorXOf(), mirrorYOf(),
                    )
                ) {
                    stroking = true
                    strokePoints.clear()
                    strokePoints.add(Pt(cx(x).toDouble(), cy(y).toDouble()))
                    strokeMoveX = x; strokeMoveY = y
                    engine.strokeBegin(cx(x), cy(y), pressureK(e, idx, pen))
                    removeCallbacks(dwell)
                    if (kind == PaintStrokeKind.BRUSH && snapOf()) postDelayed(dwell, SNAP_DWELL_MS)
                }
            }
            MotionEvent.ACTION_MOVE -> if (stroking) {
                val n = e.historySize
                val total = n + 1
                if (strokeBatch.size < total * 3) strokeBatch = FloatArray(total * 3)
                for (i in 0 until n) {
                    val cxp = cx(e.getHistoricalX(idx, i))
                    val cyp = cy(e.getHistoricalY(idx, i))
                    val at = i * 3
                    strokeBatch[at] = cxp
                    strokeBatch[at + 1] = cyp
                    strokeBatch[at + 2] = historicalPressure(e, idx, i, pen)
                    strokePoints.add(Pt(cxp.toDouble(), cyp.toDouble()))
                }
                val curX = cx(x)
                val curY = cy(y)
                val at = n * 3
                strokeBatch[at] = curX
                strokeBatch[at + 1] = curY
                strokeBatch[at + 2] = pressureK(e, idx, pen)
                engine.strokeMoveBatch(strokeBatch, total)
                strokePoints.add(Pt(curX.toDouble(), curY.toDouble()))
                if (hypot(x - strokeMoveX, y - strokeMoveY) > slop) {
                    strokeMoveX = x; strokeMoveY = y
                    if (toolOf() == PaintTool.BRUSH && snapOf()) {
                        removeCallbacks(dwell)
                        postDelayed(dwell, SNAP_DWELL_MS)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (stroking) endStroke()
        }
    }

    private fun endStroke() {
        removeCallbacks(dwell)
        stroking = false
        engine.strokeEnd()
        strokePoints.clear()
        onEdit()
        invalidate()
    }

    private fun drawShape(shape: ShapeItem) {
        val path = Path()
        var bounds: RectF? = null
        val fills = ArrayList<Pair<FloatArray, Int>>()
        val strokes = ArrayList<FloatArray>()
        val outline = shape.strokeRgba.toArgb()
        for (p in shape.paths()) for (c in p.contours) {
            val flat = PathFlattener.flatten(c, 0.5)
            if (flat.size < 2) continue
            val closed = c.closed && flat.size > 2
            val ptCount = if (closed) flat.size + 1 else flat.size
            val xy = FloatArray(ptCount * 2)
            for (i in 0 until ptCount) {
                val pt = flat[if (i == flat.size) 0 else i]
                xy[i * 2] = pt.x.toFloat()
                xy[i * 2 + 1] = pt.y.toFloat()
                if (i == 0) path.moveTo(pt.x.toFloat(), pt.y.toFloat())
                else path.lineTo(pt.x.toFloat(), pt.y.toFloat())
            }
            if (closed) path.close()
            val fill = if (p.role == PathRole.HEAD_FILLED) outline else shape.fillRgba?.toArgb()
            if (p.role.fills && fill != null && c.closed) fills += xy to fill
            if (p.role.strokes) strokes += xy
            for (pt in flat) {
                val x0 = pt.x.toFloat()
                val y0 = pt.y.toFloat()
                val r = bounds
                if (r == null) bounds = RectF(x0, y0, x0, y0)
                else {
                    if (x0 < r.left) r.left = x0
                    if (y0 < r.top) r.top = y0
                    if (x0 > r.right) r.right = x0
                    if (y0 > r.bottom) r.bottom = y0
                }
            }
        }
        val b = bounds ?: return
        val fillRgba = shape.fillRgba
        val shapeOk = engine.drawShape(path, b, fillRgba, shape.strokeRgba, shape.strokeWidth.toFloat().coerceAtLeast(1f))
        if (shapeOk) onEdit()
    }

    private fun shapeTouch(e: MotionEvent, idx: Int = 0) {
        val action = effectiveAction(e, idx)
        if (action < 0) return
        val at = Pt(cx(e.getX(idx)).toDouble(), cy(e.getY(idx)).toDouble())
        val cfg = shapeOf()
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                anchor = at
                ui.shape = cfg.startShape(at, colorOf(), sizeOf().toDouble())
                ui.shapeTick++
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> ui.shape?.let { s ->
                val (start, end) = ResizeMath.drawnFrame(s, anchor, at, cfg.perfect, cfg.fromCentre)
                s.start = start
                s.end = end
                cfg.followDrag(s)
                ui.shapeTick++
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val s = ui.shape ?: return
                ui.shape = null
                if (s.start.distanceTo(s.end) * ui.view[2] < slop) { invalidate(); return }
                drawShape(s)
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { ui.shape = null; invalidate() }
        }
    }

    private fun selectTouch(e: MotionEvent, idx: Int = 0) {
        val action = effectiveAction(e, idx)
        if (action < 0) return
        val x = cx(e.getX(idx)); val y = cy(e.getY(idx))
        val mode = selectionModeOf()
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                draft.clear()
                draft += x; draft += y
                anchor = Pt(x.toDouble(), y.toDouble())
                if (mode == SelectionMode.REPLACE) {
                    ui.selectionActive = false
                    ui.selectionPath = null
                    ui.selectionBounds = null
                }
                ui.outline = null
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (lassoOf()) {
                    draft += x; draft += y
                    ui.outline = draft.toFloatArray()
                } else {
                    val ax = anchor.x.toFloat(); val ay = anchor.y.toFloat()
                    ui.outline = floatArrayOf(ax, ay, x, ay, x, y, ax, y)
                }
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val outline = ui.outline
                val tap = hypot(x - anchor.x.toFloat(), y - anchor.y.toFloat()) * ui.view[2] < slop
                if (tap) {
                    if (mode == SelectionMode.REPLACE) {
                        ui.outline = null
                        ui.selectionActive = false
                        ui.selectionPath = null
                        ui.selectionBounds = null
                    } else {
                        ui.outline = ui.selectionBounds?.let { b -> floatArrayOf(b.left, b.top, b.right, b.top, b.right, b.bottom, b.left, b.bottom) }
                    }
                    draft.clear()
                    invalidate()
                    return
                }
                if (outline == null || outline.size < 6) {
                    if (mode == SelectionMode.REPLACE) {
                        ui.selectionActive = false
                        ui.selectionPath = null
                        ui.selectionBounds = null
                    }
                } else {
                    val shape = Path()
                    if (lassoOf()) {
                        shape.moveTo(outline[0], outline[1])
                        for (i in 2 until outline.size step 2) shape.lineTo(outline[i], outline[i + 1])
                    } else {
                        val xs = outline.filterIndexed { i, _ -> i % 2 == 0 }
                        val ys = outline.filterIndexed { i, _ -> i % 2 == 1 }
                        shape.addRect(xs.min(), ys.min(), xs.max(), ys.max(), Path.Direction.CW)
                    }
                    shape.close()
                    val existing = ui.selectionPath
                    val combined: Path? = when (mode) {
                        SelectionMode.REPLACE -> shape
                        SelectionMode.ADD -> if (existing == null) shape else Path(existing).apply { op(shape, Path.Op.UNION) }
                        SelectionMode.SUBTRACT -> if (existing == null) null else Path(existing).apply { op(shape, Path.Op.DIFFERENCE) }
                        SelectionMode.INTERSECT -> if (existing == null) null else Path(existing).apply { op(shape, Path.Op.INTERSECT) }
                    }
                    if (combined == null || combined.isEmpty) {
                        ui.outline = null
                        ui.selectionActive = false
                        ui.selectionPath = null
                        ui.selectionBounds = null
                    } else {
                        val b = RectF()
                        combined.computeBounds(b, true)
                        if (b.width() <= 0f || b.height() <= 0f) {
                            ui.outline = null
                            ui.selectionActive = false
                            ui.selectionPath = null
                            ui.selectionBounds = null
                        } else {
                            ui.selectionPath = combined
                            ui.selectionBounds = b
                            ui.selectionActive = true
                            if (mode != SelectionMode.REPLACE) {
                                ui.outline = floatArrayOf(b.left, b.top, b.right, b.top, b.right, b.bottom, b.left, b.bottom)
                            }
                        }
                    }
                }
                draft.clear()
                invalidate()
            }
        }
    }

    fun selectAll() {
        val w = engine.width.toFloat()
        val h = engine.height.toFloat()
        ui.selectionPath = Path().apply { addRect(0f, 0f, w, h, Path.Direction.CW) }
        ui.selectionBounds = RectF(0f, 0f, w, h)
        ui.selectionActive = true
        ui.moving = false
        ui.outline = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
        invalidate()
    }

    fun invertSelection() {
        val current = ui.selectionPath
        if (current == null) {
            selectAll()
            return
        }
        val full = Path().apply { addRect(0f, 0f, engine.width.toFloat(), engine.height.toFloat(), Path.Direction.CW) }
        full.op(current, Path.Op.DIFFERENCE)
        if (full.isEmpty) {
            deselect()
            return
        }
        val b = RectF()
        full.computeBounds(b, true)
        if (b.width() <= 0f || b.height() <= 0f) {
            deselect()
            return
        }
        ui.selectionPath = full
        ui.selectionBounds = b
        ui.selectionActive = true
        ui.outline = floatArrayOf(b.left, b.top, b.right, b.top, b.right, b.bottom, b.left, b.bottom)
        invalidate()
    }

    private fun liftedCanvasBounds(): RectF? {
        val bmp = ui.lifted ?: return null
        val m = ui.liftedMatrix ?: return null
        val pts = floatArrayOf(
            0f, 0f,
            bmp.width.toFloat(), 0f,
            bmp.width.toFloat(), bmp.height.toFloat(),
            0f, bmp.height.toFloat(),
        )
        m.mapPoints(pts)
        var minX = pts[0]; var maxX = pts[0]; var minY = pts[1]; var maxY = pts[1]
        var i = 2
        while (i < pts.size) {
            if (pts[i] < minX) minX = pts[i]
            if (pts[i] > maxX) maxX = pts[i]
            if (pts[i + 1] < minY) minY = pts[i + 1]
            if (pts[i + 1] > maxY) maxY = pts[i + 1]
            i += 2
        }
        return RectF(minX, minY, maxX, maxY)
    }

    fun transformLifted(op: PaintTransformOp) {
        val m = ui.liftedMatrix ?: return
        val box = liftedCanvasBounds() ?: return
        val cx = box.centerX()
        val cy = box.centerY()
        val delta = Matrix()
        when (op) {
            PaintTransformOp.ROTATE_LEFT -> delta.setRotate(-90f, cx, cy)
            PaintTransformOp.ROTATE_RIGHT -> delta.setRotate(90f, cx, cy)
            PaintTransformOp.ROTATE_180 -> delta.setRotate(180f, cx, cy)
            PaintTransformOp.FLIP_H -> delta.setScale(-1f, 1f, cx, cy)
            PaintTransformOp.FLIP_V -> delta.setScale(1f, -1f, cx, cy)
            PaintTransformOp.SCALE_UP -> delta.setScale(1.1f, 1.1f, cx, cy)
            PaintTransformOp.SCALE_DOWN -> delta.setScale(1f / 1.1f, 1f / 1.1f, cx, cy)
        }
        m.postConcat(delta)
        ui.movedTick++
        invalidate()
    }

    fun alignLifted(align: PaintAlign) {
        val m = ui.liftedMatrix ?: return
        val box = liftedCanvasBounds() ?: return
        val dx = when (align) {
            PaintAlign.LEFT -> -box.left
            PaintAlign.CENTER_H -> engine.width / 2f - box.centerX()
            PaintAlign.RIGHT -> engine.width - box.right
            else -> 0f
        }
        val dy = when (align) {
            PaintAlign.TOP -> -box.top
            PaintAlign.CENTER_V -> engine.height / 2f - box.centerY()
            PaintAlign.BOTTOM -> engine.height - box.bottom
            else -> 0f
        }
        if (dx != 0f || dy != 0f) {
            val delta = Matrix().apply { setTranslate(dx, dy) }
            m.postConcat(delta)
            ui.movedTick++
            invalidate()
        }
    }

    fun selectionToNewLayer(copy: Boolean, above: Boolean, toBack: Boolean, name: String): Boolean {
        val path = ui.selectionPath ?: return false
        val bounds = ui.selectionBounds ?: return false
        val ok = engine.selectionToNewLayer(path, bounds, copy, above, toBack, name)
        if (ok) {
            ui.selectionActive = false
            ui.selectionPath = null
            ui.selectionBounds = null
            ui.outline = null
            onEdit()
            invalidate()
        }
        return ok
    }

    fun cropToSelection(): Boolean {
        val path = ui.selectionPath ?: return false
        val bounds = ui.selectionBounds ?: return false
        val ok = engine.cropLayerToSelection(path, bounds)
        if (ok) {
            ui.selectionActive = false
            ui.selectionPath = null
            ui.selectionBounds = null
            ui.outline = null
            onEdit()
            invalidate()
        }
        return ok
    }

    fun beginMove(): Boolean {
        val path = ui.selectionPath ?: return false
        val bounds = ui.selectionBounds ?: return false
        pinch = null
        drag = null
        val bmp = engine.liftSelection(path, bounds) ?: return false
        ui.lifted = bmp
        ui.liftedMatrix = Matrix().apply { setTranslate(bounds.left, bounds.top) }
        ui.liftedBounds = RectF(bounds)
        ui.moving = true
        ui.outline = polygonOf(path, bounds)
        ui.movedTick++
        invalidate()
        return true
    }

    private fun polygonOf(path: Path, bounds: RectF): FloatArray {
        // Draw the selection outline as its bounds for rectangle-like paths and the recorded loop otherwise.
        val old = ui.outline
        if (old != null && old.size >= 6) return old
        return floatArrayOf(bounds.left, bounds.top, bounds.right, bounds.top, bounds.right, bounds.bottom, bounds.left, bounds.bottom)
    }

    fun endMove(commit: Boolean) {
        val bmp = ui.lifted ?: return
        val m = ui.liftedMatrix
        if (commit && m != null) {
            engine.finishLift(bmp, m)
            ui.lifted = null
            ui.liftedMatrix = null
            ui.liftedBounds = null
            ui.moving = false
            ui.selectionActive = false
            ui.selectionPath = null
            ui.selectionBounds = null
            ui.outline = null
            onEdit()
        } else {
            engine.cancelLift(bmp)
            ui.lifted = null
            ui.liftedMatrix = null
            ui.liftedBounds = null
            ui.moving = false
        }
        invalidate()
    }

    fun clearSelection() {
        val path = ui.selectionPath ?: return
        val bounds = ui.selectionBounds ?: return
        if (engine.clearSelection(path, bounds)) onEdit()
        deselect()
    }

    fun deselect() {
        ui.selectionActive = false
        ui.selectionPath = null
        ui.selectionBounds = null
        ui.outline = null
        invalidate()
    }

    private fun moveSelection(e: MotionEvent, idx: Int = 0, allowPinch: Boolean = true): Boolean {
        val m = ui.liftedMatrix ?: return true
        val delta = Matrix()
        val action = effectiveAction(e, idx)
        if (allowPinch && e.pointerCount >= 2) {
            drag = null
            val now = floatArrayOf(cx(e.getX(0)), cy(e.getY(0)), cx(e.getX(1)), cy(e.getY(1)))
            val last = pinch
            if (last != null && e.actionMasked == MotionEvent.ACTION_MOVE) {
                val lmx = (last[0] + last[2]) / 2; val lmy = (last[1] + last[3]) / 2
                val mx = (now[0] + now[2]) / 2; val my = (now[1] + now[3]) / 2
                val scale = hypot(now[2] - now[0], now[3] - now[1]) / hypot(last[2] - last[0], last[3] - last[1]).coerceAtLeast(1e-3f)
                val turn = atan2(now[3] - now[1], now[2] - now[0]) - atan2(last[3] - last[1], last[2] - last[0])
                delta.postTranslate(-lmx, -lmy)
                delta.postScale(scale, scale)
                delta.postRotate(Math.toDegrees(turn.toDouble()).toFloat())
                delta.postTranslate(mx, my)
            }
            pinch = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) null else now
        } else {
            pinch = null
            if (action < 0) return true
            val now = floatArrayOf(cx(e.getX(idx)), cy(e.getY(idx)))
            val last = drag
            if (last != null && action == MotionEvent.ACTION_MOVE) delta.postTranslate(now[0] - last[0], now[1] - last[1])
            drag = if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) null else now
        }
        if (!delta.isIdentity) {
            m.postConcat(delta)
            ui.movedTick++
            invalidate()
        }
        return true
    }

    private fun gesture(e: MotionEvent) {
        val mx = (e.getX(0) + e.getX(1)) / 2
        val my = (e.getY(0) + e.getY(1)) / 2
        val d = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))
        val last = pinch
        if (last != null && e.actionMasked == MotionEvent.ACTION_MOVE) {
            val lmx = (last[0] + last[2]) / 2
            val lmy = (last[1] + last[3]) / 2
            val ld = hypot(last[0] - last[2], last[1] - last[3])
            val scale = (d / ld.coerceAtLeast(1f)).coerceIn(0.5f, 2f)
            val zoom = (ui.view[2] * scale).coerceIn(0.02f, 64f)
            val k = zoom / ui.view[2]
            ui.view[0] = mx - (lmx - ui.view[0]) * k
            ui.view[1] = my - (lmy - ui.view[1]) * k
            ui.view[2] = zoom
            ui.viewTick++
        }
        pinch = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) null else floatArrayOf(e.getX(0), e.getY(0), e.getX(1), e.getY(1))
    }

    private companion object {
        const val SNAP_DWELL_MS = 500L
        const val SIZE_PREVIEW_MS = 2000L
    }
}