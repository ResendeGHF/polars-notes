package com.xnotes.ui

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.xnotes.R
import com.xnotes.core.geometry.Pt
import com.xnotes.scan.DocScan
import com.xnotes.scan.InkVectorizer
import com.xnotes.scan.TracePreprocess
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Filter for one scanned page: colour, grey, thresholded ink, or auto-levelled. */
const val SCAN_FILTER_ORIGINAL = 0
const val SCAN_FILTER_GREY = 1
const val SCAN_FILTER_INK = 2
const val SCAN_FILTER_ENHANCED = 3

/** One page of a multi-page scan session: its photo plus per-page adjustments. */
class ScanPage(file: java.io.File, val id: Long) {
    var file: java.io.File = file
    /** Page corners as fractions of the photo (TL,TR,BR,BL), null = whole frame. */
    var quadF by mutableStateOf<FloatArray?>(null)
    var filter by mutableIntStateOf(SCAN_FILTER_ORIGINAL)
    /** -100..100, like the trace brightness. */
    var brightness by mutableIntStateOf(0)
    /** Percent of normal contrast, like the trace contrast. */
    var contrast by mutableIntStateOf(100)
    /** Quarter turns clockwise applied after de-warping. */
    var rotation by mutableIntStateOf(0)
}

/**
 * An in-memory multi-page scan session started from inside a note. [target]
 * receives the finished pages at [at] (null = default placement); [dir] holds
 * the staged page photos, deleted with [clearFiles].
 */
class ScanSession(val target: Editor, val at: Pt?, val dir: File) {
    val pages: SnapshotStateList<ScanPage> = mutableStateListOf()
    private var nextId = 0L

    fun addPage(file: File): ScanPage {
        val page = ScanPage(file, nextId++)
        pages.add(page)
        return page
    }

    fun move(page: ScanPage, delta: Int) {
        val i = pages.indexOf(page)
        val j = (i + delta).coerceIn(0, pages.size - 1)
        if (i < 0 || i == j) return
        pages.removeAt(i)
        pages.add(j, page)
    }

    fun remove(page: ScanPage) {
        pages.remove(page)
        page.file.delete()
    }

    fun clearFiles() {
        pages.forEach { runCatching { it.file.delete() } }
        pages.clear()
    }
}

/** Longest side of a photo decoded for corner editing in the scan dialog. */
private const val SCAN_PAGE_EDIT_SIDE = 1200

/** Longest side of the on-screen result preview (the insert renders full-size). */
private const val SCAN_RESULT_PREVIEW_SIDE = 800

/** Cascade offset between consecutive inserted scans, in content px. */
private const val SCAN_INSERT_CASCADE_PX = 40.0

/**
 * De-warp [photo] with [page]'s corners and adjustments at [maxSide]; null on
 * failure. IO/heavy — call off the main thread. The caller owns the result.
 */
internal fun renderScanPage(photo: File, page: ScanPage, maxSide: Int): Bitmap? {
    val full = TracePreprocess.decodeBounded(photo, maxSide) ?: return null
    val qpx = page.quadF?.let { DocScan.Quad.fromFractions(it, full.width, full.height).toPixels(full.width, full.height) }
        ?: floatArrayOf(
            0f, 0f, full.width.toFloat(), 0f,
            full.width.toFloat(), full.height.toFloat(), 0f, full.height.toFloat(),
        )
    val (ow, oh) = DocScan.quadOutputSize(qpx, maxSide)
    val warped = DocScan.warpPerspective(full, qpx, ow, oh)
    full.recycle()
    if (warped == null) return null
    return developWarped(warped, page.filter, page.brightness, page.contrast, page.rotation)
}

/**
 * Rotate, photometrically adjust and filter an already de-warped page.
 * Takes ownership of [warped] (recycled); returns the developed bitmap.
 */
internal fun developWarped(warped: Bitmap, filter: Int, brightness: Int, contrast: Int, rotation: Int): Bitmap {
    var bmp = warped
    if (rotation % 4 != 0) {
        val m = Matrix().apply { postRotate(((rotation % 4) * 90f) % 360f) }
        val turned = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        if (turned !== bmp) bmp.recycle()
        bmp = turned
    }
    val adjusted = TracePreprocess.adjustPhoto(bmp, brightness, contrast)
    if (adjusted !== bmp) bmp.recycle()
    bmp = adjusted
    return when (filter) {
        SCAN_FILTER_GREY -> desaturatePage(bmp)
        SCAN_FILTER_INK -> binarizePage(bmp)
        SCAN_FILTER_ENHANCED -> autoLevelsPage(bmp)
        else -> bmp
    }
}

/** Greyscale version of [src]; recycles [src]. */
internal fun desaturatePage(src: Bitmap): Bitmap {
    val dst = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val m = ColorMatrix().apply { setSaturation(0f) }
    android.graphics.Canvas(dst).drawBitmap(src, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(m) })
    src.recycle()
    return dst
}

/** Black-and-white (Otsu) version of [src]; recycles [src]. */
internal fun binarizePage(src: Bitmap): Bitmap {
    val lum = TracePreprocess.toLuminance(src)
    val dst = TracePreprocess.maskPreview(InkVectorizer.binarize(lum, InkVectorizer.otsuThreshold(lum).coerceIn(1, 254), false), src.width, src.height)
    src.recycle()
    return dst
}

/**
 * Auto-levelled version of [src]: each channel stretched from its 2nd to its
 * 98th percentile, evening out dull phone photos while keeping colour.
 * Works in place and returns [src].
 */
internal fun autoLevelsPage(src: Bitmap): Bitmap {
    val w = src.width
    val h = src.height
    val px = IntArray(w * h)
    src.getPixels(px, 0, w, 0, 0, w, h)
    val histR = IntArray(256)
    val histG = IntArray(256)
    val histB = IntArray(256)
    var i = 0
    while (i < px.size) {
        val p = px[i]
        histR[(p shr 16) and 0xFF]++
        histG[(p shr 8) and 0xFF]++
        histB[p and 0xFF]++
        i += 4
    }
    fun level(hist: IntArray, total: Int): Pair<Int, Int> {
        val loTarget = (total * 0.02).toInt()
        val hiTarget = total - loTarget
        var acc = 0
        var lo = 0
        while (lo < 255) {
            acc += hist[lo]
            if (acc >= loTarget) break
            lo++
        }
        acc = 0
        var hi = 255
        while (hi > 0) {
            acc += hist[hi]
            if (acc >= total - hiTarget + 1) break
            hi--
        }
        return lo to hi
    }
    val total = (px.size + 3) / 4
    val (loR, hiR) = level(histR, total)
    val (loG, hiG) = level(histG, total)
    val (loB, hiB) = level(histB, total)
    fun stretch(v: Int, lo: Int, hi: Int): Int {
        if (hi - lo < 8) return v
        return ((v - lo) * 255.0 / (hi - lo)).roundToInt().coerceIn(0, 255)
    }
    for (k in px.indices) {
        val p = px[k]
        val a = (p shr 24) and 0xFF
        px[k] = (a shl 24) or (stretch((p shr 16) and 0xFF, loR, hiR) shl 16) or
            (stretch((p shr 8) and 0xFF, loG, hiG) shl 8) or stretch(p and 0xFF, loB, hiB)
    }
    src.setPixels(px, 0, w, 0, 0, w, h)
    return src
}

/**
 * Multi-page "Scan": as many camera photos (or imported images) as the user
 * wants, each with draggable page corners, four document filters, brightness,
 * contrast and rotation against a live result preview — then every page is
 * placed on the note's canvas (or paged note) at [ScanSession.at], cascading.
 *
 * Capture uses the dialog's own camera/gallery launchers; [onClose] (Backstage)
 * drops the session and deletes every staged photo.
 */
@Composable
fun ScanSessionDialog(session: ScanSession, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current

    var selId by remember { mutableStateOf<Long?>(null) }
    var cropping by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var insertProgress by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var dragIdx by remember { mutableIntStateOf(-1) }
    var loupeAt by remember { mutableStateOf<Offset?>(null) }

    val selected = session.pages.firstOrNull { it.id == selId } ?: session.pages.firstOrNull()
    // The selection follows deletions; new pages select themselves on arrival.
    LaunchedEffect(session.pages.toList()) {
        if (session.pages.none { it.id == selId }) {
            selId = session.pages.lastOrNull()?.id
            cropping = false
        }
    }

    // --- capture: one TakePicture launcher + one gallery importer, both owned here ---
    var pendingShot by remember { mutableStateOf<File?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = pendingShot
        pendingShot = null
        if (file == null) return@rememberLauncherForActivityResult
        if (!taken || file.length() == 0L) {
            file.delete()
            return@rememberLauncherForActivityResult
        }
        session.addPage(file)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            for (uri in uris) {
                val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                if (bytes == null || bytes.isEmpty()) continue
                val ext = (context.contentResolver.getType(uri) ?: "").substringAfterLast('/', "jpg").take(4).ifEmpty { "jpg" }
                val file = runCatching {
                    File.createTempFile("page-import-", ".$ext", session.dir).also { it.writeBytes(bytes) }
                }.getOrNull() ?: continue
                withContext(Dispatchers.Main) { session.addPage(file) }
            }
        }
    }
    fun shoot() {
        if (busy) return
        error = null
        val file = runCatching { File.createTempFile("page-", ".jpg", session.dir.apply { mkdirs() }) }.getOrNull()
        if (file == null) {
            error = context.getString(R.string.err_create_note)
            return
        }
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
        if (uri == null) {
            file.delete()
            error = context.getString(R.string.err_create_note)
            return
        }
        pendingShot = file
        runCatching { cameraLauncher.launch(uri) }.onFailure {
            pendingShot = null
            file.delete()
            error = context.getString(R.string.err_no_camera)
        }
    }

    // --- page thumbnails (small, recycled with the dialog) ---
    var thumbs by remember { mutableStateOf<Map<Long, Bitmap>>(emptyMap()) }
    LaunchedEffect(session.pages.toList()) {
        val wanted = session.pages.map { it.id }.toSet()
        val gone = thumbs.keys - wanted
        if (gone.isNotEmpty()) {
            gone.forEach { thumbs[it]?.recycle() }
            thumbs = thumbs - gone
        }
        val missing = session.pages.filter { !thumbs.containsKey(it.id) }
        if (missing.isNotEmpty()) {
            val fresh = withContext(Dispatchers.IO) {
                missing.mapNotNull { p ->
                    runCatching { TracePreprocess.decodeBounded(p.file, 256)?.let { p.id to it } }.getOrNull()
                }
            }
            thumbs = thumbs + fresh
        }
    }

    // --- selected page: edit-size photo, auto corners on first sight ---
    var editBmp by remember { mutableStateOf<Bitmap?>(null) }
    val editRef = remember { AtomicReference<Bitmap?>(null) }
    val editRetire = remember { com.xnotes.scan.BitmapRetire<Bitmap>(2) { it.recycle() } }
    // [previewMutex] keeps bitmap replacement from racing the live preview and
    // conflates rapid corner/filter slider drags to one CPU pass at a time.
    val previewMutex = remember { Mutex() }
    LaunchedEffect(selected?.file) {
        val page = selected
        if (page == null) {
            previewMutex.withLock {
                val old = editRef.get()
                editBmp = null
                editRef.set(null)
                editRetire.retire(old)
            }
            return@LaunchedEffect
        }
        val bmp = withContext(Dispatchers.IO) { TracePreprocess.decodeBounded(page.file, SCAN_PAGE_EDIT_SIDE) }
        if (bmp != null && page.quadF == null) {
            page.quadF = withContext(Dispatchers.Default) {
                val lum = TracePreprocess.toLuminance(bmp)
                val q = runCatching { DocScan.detectQuad(lum, bmp.width, bmp.height) }.getOrNull()
                (q ?: DocScan.Quad.inset(bmp.width, bmp.height)).toFractions(bmp.width, bmp.height)
            }
        }
        if (bmp == null) error = context.getString(R.string.err_read_image)
        previewMutex.withLock {
            val old = editRef.get()
            editBmp = bmp
            editRef.set(bmp)
            editRetire.retire(old)
        }
        cropping = false
    }

    // --- live result preview for the selected page (no debounce) ---
    var resultBmp by remember { mutableStateOf<Bitmap?>(null) }
    val resultRetire = remember { com.xnotes.scan.BitmapRetire<Bitmap>(2) { it.recycle() } }
    val selQuad = selected?.quadF
    val selFilter = selected?.filter ?: SCAN_FILTER_ORIGINAL
    val selBright = selected?.brightness ?: 0
    val selContrast = selected?.contrast ?: 100
    val selRotation = selected?.rotation ?: 0
    LaunchedEffect(editBmp, selected?.id, selQuad, selFilter, selBright, selContrast, selRotation) {
        val bmp = editBmp ?: return@LaunchedEffect
        val out = try {
            previewMutex.withLock {
                if (editRef.get() !== bmp) {
                    null
                } else {
                    withContext(Dispatchers.Default) {
                        try {
                            val q = selQuad?.let { DocScan.Quad.fromFractions(it, bmp.width, bmp.height).toPixels(bmp.width, bmp.height) }
                                ?: floatArrayOf(
                                    0f, 0f, bmp.width.toFloat(), 0f,
                                    bmp.width.toFloat(), bmp.height.toFloat(), 0f, bmp.height.toFloat(),
                                )
                            val side = maxOf(bmp.width, bmp.height)
                            val (ow, oh) = DocScan.quadOutputSize(q, side)
                            val warped = DocScan.warpPerspective(bmp, q, ow, oh) ?: return@withContext null
                            developWarped(warped, selFilter, selBright, selContrast, selRotation)
                        } catch (e: Exception) {
                            null
                        }
                    }
                }
            }
        } catch (e: OutOfMemoryError) {
            error = context.getString(R.string.trace_too_big)
            null
        }
        if (editRef.get() === bmp) {
            val old = resultBmp
            resultBmp = out
            resultRetire.retire(old)
        } else {
            out?.recycle()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            editRef.set(null)
            editRetire.clear()
            resultRetire.clear()
            editBmp?.recycle()
            resultBmp?.recycle()
            thumbs.values.forEach { runCatching { it.recycle() } }
            pendingShot?.delete()
        }
    }

    fun moveCorner(i: Int, x: Float, y: Float) {
        val page = selected ?: return
        val q = (page.quadF ?: return).copyOf()
        q[2 * i] = x.coerceIn(0f, 1f)
        q[2 * i + 1] = y.coerceIn(0f, 1f)
        page.quadF = q
    }

    fun insertAll() {
        if (busy || session.pages.isEmpty()) return
        busy = true
        error = null
        val target = session.target
        val origin = session.at
        val pages = session.pages.toList()
        scope.launch {
            var done = 0
            for ((i, page) in pages.withIndex()) {
                insertProgress = context.getString(R.string.scan_inserting, i + 1, pages.size)
                val bytes = withContext(Dispatchers.IO) {
                    runCatching {
                        val bmp = renderScanPage(page.file, page, TracePreprocess.cappedWorkSide()) ?: return@runCatching null
                        val out = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
                        bmp.recycle()
                        out.toByteArray()
                    }.getOrNull()
                }
                if (bytes == null) continue
                val at = origin?.let { Pt(it.x + i * SCAN_INSERT_CASCADE_PX, it.y + i * SCAN_INSERT_CASCADE_PX) }
                if (target.canvasOpen) target.infinite.insertImage(bytes, at)
                else target.insertImageAt(bytes, at)
                done++
            }
            busy = false
            insertProgress = ""
            if (done == 0) {
                error = context.getString(R.string.err_create_note)
            } else {
                target.say(context.getString(R.string.scan_inserted, done))
                onClose()
            }
        }
    }

    fun autoDetect(page: ScanPage) {
        val bmp = editBmp ?: return
        scope.launch {
            busy = true
            val q = withContext(Dispatchers.Default) {
                val lum = TracePreprocess.toLuminance(bmp)
                runCatching { DocScan.detectQuad(lum, bmp.width, bmp.height) }.getOrNull()
            }
            busy = false
            if (q != null) {
                page.quadF = q.toFractions(bmp.width, bmp.height)
                error = null
            } else {
                error = context.getString(R.string.scan_no_edges)
            }
        }
    }

    fun resetCorners(page: ScanPage) {
        val bmp = editBmp ?: return
        page.quadF = DocScan.Quad.inset(bmp.width, bmp.height).toFractions(bmp.width, bmp.height)
    }

    @Composable
    fun PageStrip(tile: Dp) {
        ScanSheet(Modifier.fillMaxWidth(), padding = PaddingValues(10.dp)) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for ((i, page) in session.pages.withIndex()) {
                    val on = page.id == selected?.id
                    val shape = MaterialTheme.shapes.medium
                    Box(
                        Modifier.size(tile)
                            .clip(shape)
                            .background(panelColors().card)
                            .border(
                                if (on) 2.dp else 1.dp,
                                (if (on) palette.accent else palette.border).toComposeColor(),
                                shape,
                            )
                            .clickable { selId = page.id },
                        contentAlignment = Alignment.Center,
                    ) {
                        val tb = thumbs[page.id]
                        if (tb != null) {
                            Image(
                                tb.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Text("${i + 1}", color = palette.textDim.toComposeColor(), fontSize = 16.sp)
                        }
                        Box(
                            Modifier.align(Alignment.BottomStart).padding(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.58f))
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        ) {
                            Text("${i + 1}", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                val shape = MaterialTheme.shapes.medium
                Box(
                    Modifier.size(tile)
                        .clip(shape)
                        .background(panelColors().card)
                        .border(1.dp, palette.border.toComposeColor(), shape)
                        .clickable(enabled = !busy) { shoot() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        XnotesIcons.plus,
                        contentDescription = stringResource(R.string.scan_add_photo),
                        tint = palette.accent.toComposeColor(),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }

    val currentIndex = session.pages.indexOfFirst { it.id == selected?.id }
    ScanWorkspace(
        title = stringResource(R.string.scan_pages_title),
        subtitle = if (selected != null && currentIndex >= 0) {
            context.getString(R.string.trace_page_of, currentIndex + 1, session.pages.size)
        } else "",
        icon = XnotesIcons.traceScan,
        progress = busy,
        locked = busy,
        onClose = onClose,
        actions = {
            ScanIconButton(XnotesIcons.camera, stringResource(R.string.scan_add_photo), enabled = !busy, onClick = ::shoot)
            ScanIconButton(XnotesIcons.importDoc, stringResource(R.string.scan_import), enabled = !busy) {
                importLauncher.launch(arrayOf("image/*"))
            }
        },
        footer = {
            ScanButton(
                label = stringResource(R.string.close),
                modifier = Modifier.weight(1f),
                kind = ButtonKind.PLAIN,
                enabled = !busy,
                onClick = onClose,
            )
            ScanButton(
                label = if (busy) {
                    insertProgress.ifEmpty { stringResource(R.string.scan_inserting) }
                } else {
                    stringResource(R.string.scan_insert)
                },
                modifier = Modifier.weight(1.5f),
                kind = ButtonKind.CONFIRM,
                enabled = !busy && session.pages.isNotEmpty(),
                loading = busy,
                onClick = ::insertAll,
            )
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compact = maxHeight < 440.dp
            val tile = if (compact) 52.dp else 68.dp
            val page = selected
            val eb = editBmp
            val quad = page?.quadF
            when {
                page == null -> {
                    val pad = if (maxWidth >= 600.dp) 16.dp else 12.dp
                    Column(
                        Modifier.fillMaxSize().padding(pad),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PageStrip(tile)
                        ScanMessageCard(
                            text = stringResource(R.string.scan_empty),
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            detail = error,
                            danger = error != null,
                            icon = XnotesIcons.traceScan,
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ScanButton(
                                    label = stringResource(R.string.scan_add_photo),
                                    modifier = Modifier.weight(1f),
                                    kind = ButtonKind.CONFIRM,
                                    enabled = !busy,
                                    icon = XnotesIcons.camera,
                                    onClick = ::shoot,
                                )
                                ScanButton(
                                    label = stringResource(R.string.scan_import),
                                    modifier = Modifier.weight(1f),
                                    kind = ButtonKind.PLAIN,
                                    enabled = !busy,
                                    icon = XnotesIcons.importDoc,
                                    onClick = { importLauncher.launch(arrayOf("image/*")) },
                                )
                            }
                        }
                    }
                }
                eb == null || quad == null -> {
                    val pad = if (maxWidth >= 600.dp) 16.dp else 12.dp
                    Column(
                        Modifier.fillMaxSize().padding(pad),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PageStrip(tile)
                        ScanLoadingState(Modifier.fillMaxWidth().weight(1f))
                    }
                }
                cropping -> {
                    QuadEditorHost(
                        bmp = eb,
                        quadF = quad,
                        onMoveCorner = ::moveCorner,
                        dragIdx = dragIdx,
                        onDragIdx = { dragIdx = it },
                        loupeAt = loupeAt,
                        onLoupeAt = { loupeAt = it },
                        hint = stringResource(R.string.scan_hint),
                        modifier = Modifier.fillMaxSize(),
                        header = { PageStrip(tile) },
                    ) {
                        ScanPageControls(
                            page = page,
                            index = session.pages.indexOf(page),
                            pageCount = session.pages.size,
                            onDelete = { session.remove(page) },
                            onMove = { session.move(page, it) },
                            onAuto = { autoDetect(page) },
                            onReset = { resetCorners(page) },
                            onCropToggle = { cropping = false },
                            cropping = true,
                            error = error,
                        )
                    }
                }
                else -> {
                    val rb = resultBmp
                    ScanStageHost(
                        modifier = Modifier.fillMaxSize(),
                        header = { PageStrip(tile) },
                        preview = {
                            if (rb != null) {
                                Image(
                                    rb.asImageBitmap(),
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize().padding(8.dp),
                                    contentScale = ContentScale.Fit,
                                )
                            } else {
                                CircularProgressIndicator(color = palette.accent.toComposeColor())
                            }
                        },
                        controls = {
                            ScanPageControls(
                                page = page,
                                index = session.pages.indexOf(page),
                                pageCount = session.pages.size,
                                onDelete = { session.remove(page) },
                                onMove = { session.move(page, it) },
                                onAuto = { autoDetect(page) },
                                onReset = { resetCorners(page) },
                                onCropToggle = { cropping = true },
                                cropping = false,
                                error = error,
                            )
                        },
                    )
                }
            }
        }
    }
}

/** Filters, tune sliders, rotation, crop mode and page actions for one scan page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScanPageControls(
    page: ScanPage,
    index: Int,
    pageCount: Int,
    onDelete: () -> Unit,
    onMove: (Int) -> Unit,
    onAuto: () -> Unit,
    onReset: () -> Unit,
    onCropToggle: () -> Unit,
    cropping: Boolean,
    error: String?,
) {
    val palette = LocalPalette.current
    val text = palette.text.toComposeColor()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScanSection(stringResource(R.string.scan_title), icon = XnotesIcons.file) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RoundButton(XnotesIcons.prev, stringResource(R.string.previous_page), 40.dp, enabled = index > 0) { onMove(-1) }
                Text(
                    stringResource(R.string.trace_page_of, index + 1, pageCount),
                    color = text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                RoundButton(XnotesIcons.next, stringResource(R.string.next_page), 40.dp, enabled = index < pageCount - 1) { onMove(1) }
            }
            PanelSegmented(
                options = listOf(stringResource(R.string.scan_crop), stringResource(R.string.scan_preview)),
                selected = if (cropping) 0 else 1,
                onSelect = { if ((it == 0) != cropping) onCropToggle() },
                height = 36.dp,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScanButton(
                    label = stringResource(R.string.scan_auto),
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.PLAIN,
                    onClick = onAuto,
                )
                ScanButton(
                    label = stringResource(R.string.reset),
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.PLAIN,
                    onClick = onReset,
                )
            }
            ScanButton(
                label = stringResource(R.string.scan_delete),
                modifier = Modifier.fillMaxWidth(),
                kind = ButtonKind.DISCARD,
                icon = XnotesIcons.trash,
                onClick = onDelete,
            )
        }
        ScanSection(stringResource(R.string.scan_filter), icon = XnotesIcons.tune) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ScanChoiceChip(stringResource(R.string.scan_filter_original), page.filter == SCAN_FILTER_ORIGINAL) {
                    page.filter = SCAN_FILTER_ORIGINAL
                }
                ScanChoiceChip(stringResource(R.string.scan_filter_gray), page.filter == SCAN_FILTER_GREY) {
                    page.filter = SCAN_FILTER_GREY
                }
                ScanChoiceChip(stringResource(R.string.scan_filter_ink), page.filter == SCAN_FILTER_INK) {
                    page.filter = SCAN_FILTER_INK
                }
                ScanChoiceChip(stringResource(R.string.scan_filter_enhanced), page.filter == SCAN_FILTER_ENHANCED) {
                    page.filter = SCAN_FILTER_ENHANCED
                }
            }
            ScanHint(stringResource(R.string.scan_filter_hint))
            ScanSlider(
                label = stringResource(R.string.trace_brightness),
                value = page.brightness.toFloat(),
                valueText = "%.0f".format(page.brightness.toFloat()),
                range = -100f..100f,
            ) { page.brightness = it.toInt() }
            ScanSlider(
                label = stringResource(R.string.trace_contrast),
                value = page.contrast.toFloat(),
                valueText = "%.0f%%".format(page.contrast.toFloat()),
                range = 50f..200f,
            ) { page.contrast = it.toInt() }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ScanCaption(stringResource(R.string.trace_rotation))
                PanelSegmented(
                    options = (0..3).map { stringResource(R.string.trace_degrees, it * 90) },
                    selected = page.rotation,
                    onSelect = { page.rotation = it },
                    height = 36.dp,
                )
            }
        }
        if (error != null) ScanInlineError(error)
    }
}
