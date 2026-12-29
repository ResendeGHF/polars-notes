package com.xnotes.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.Rgba
import com.xnotes.core.text.VlmLatex
import com.xnotes.core.text.VlmTraceTune
import com.xnotes.core.util.Paths
import com.xnotes.platform.VlmClient
import com.xnotes.scan.InkVectorizer
import com.xnotes.scan.TraceDocument
import com.xnotes.scan.TracePreprocess
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * "Trace scan into strokes": turn a photo/scan of handwritten paper (or a PDF of
 * such pages) into an editable note of real strokes, discarding the background.
 *
 * The dialog stages the pick into a temp file, shows the page, and lets the user
 * tune geometry (page selector for PDFs, crop margins, quarter + fine rotation)
 * and filters (brightness, contrast, threshold with auto mode, invert for
 * light-on-dark sources, speckle cleanup) against a live black-on-white preview
 * of what the tracer sees. Convert vectorizes every page (PDFs, capped) with the
 * same settings and writes a new note of pen strokes via
 * [Editor.createTracedNoteFile].
 */
@Composable
fun TraceScanDialog(
    editor: Editor,
    request: PendingTrace,
    root: String,
    parentDocId: String,
    onClose: () -> Unit,
    onDone: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current

    var staged by remember { mutableStateOf<File?>(null) }
    var kind by remember { mutableStateOf<TracePreprocess.TraceKind?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var loadError by remember { mutableStateOf<String?>(null) }

    // --- tunable params ---
    var pageIndex by remember { mutableIntStateOf(0) }
    var quarterTurns by remember { mutableIntStateOf(0) }
    var fineDegrees by remember { mutableFloatStateOf(0f) }
    var cropL by remember { mutableFloatStateOf(0f) }
    var cropT by remember { mutableFloatStateOf(0f) }
    var cropR by remember { mutableFloatStateOf(0f) }
    var cropB by remember { mutableFloatStateOf(0f) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(100f) }
    var autoThreshold by remember { mutableStateOf(true) }
    var threshold by remember { mutableFloatStateOf(128f) }
    var enhance by remember { mutableStateOf(true) }
    var invert by remember { mutableStateOf(false) }
    var denoise by remember { mutableFloatStateOf(4f) }
    var removeLines by remember { mutableStateOf(true) }
    var printedText by remember { mutableStateOf(false) }
    var inkWidth by remember { mutableFloatStateOf(3f) }
    var inkIndex by remember { mutableIntStateOf(0) }
    var showBinary by remember { mutableStateOf(true) }
    var noteName by remember(request) { mutableStateOf(Paths.stem(request.sourceName).ifEmpty { "Traced notes" }) }

    // --- derived work ---
    var sourceBmp by remember { mutableStateOf<Bitmap?>(null) }
    val sourceRef = remember { AtomicReference<Bitmap?>(null) }
    var binaryBmp by remember { mutableStateOf<Bitmap?>(null) }
    var estimate by remember { mutableStateOf<TraceDocument.TracedPage?>(null) }
    var usedLevel by remember { mutableIntStateOf(128) }
    var working by remember { mutableStateOf(false) }
    var converting by remember { mutableStateOf(false) }
    var convertProgress by remember { mutableStateOf("") }
    var convertError by remember { mutableStateOf<String?>(null) }
    // Vision-model auto-tune: suggests the filter settings for this page.
    var tuning by remember { mutableStateOf(false) }
    var tuneMessage by remember { mutableStateOf<String?>(null) }
    var tuneIsError by remember { mutableStateOf(false) }
    // Per-page custom settings: page index → its full recipe. A page follows
    // the dialog sliders unless it has a recipe (stored by AI tune or by
    // switching the page to custom), so each PDF page can be tuned alone.
    val pageCustom = remember { mutableStateMapOf<Int, EffectiveTraceParams>() }

    // [sourceMutex] serializes source-bitmap replacement against geometry copies
    // so a trace never reads a bitmap the page flip just recycled. [previewMutex]
    // conflates rapid slider drags to one live mask preview at a time, and
    // [estimateMutex] does the same for the heavier stroke count.
    val sourceMutex = remember { Mutex() }
    val previewMutex = remember { Mutex() }
    val estimateMutex = remember { Mutex() }
    // Bitmaps leave composition a couple of generations late: the render thread
    // can still be mid-draw when a replacement lands, and recycling immediately
    // is a native crash. Retired generations are freed once no frame can hold them.
    val sourceRetire = remember { com.xnotes.scan.BitmapRetire<Bitmap>(2) { it.recycle() } }
    val binaryRetire = remember { com.xnotes.scan.BitmapRetire<Bitmap>(2) { it.recycle() } }
    // An OOM anywhere in the pipeline becomes this message instead of a crash.
    var outOfMemory by remember { mutableStateOf(false) }

    val inks = remember {
        listOf(
            Rgba(35, 35, 45),
            Rgba(35, 70, 170),
            Rgba(170, 40, 40),
            Rgba(30, 120, 70),
            Rgba(235, 235, 240),
        )
    }

    fun crop(): TracePreprocess.CropFrac {
        val l = (cropL / 100f).coerceIn(0f, 0.4f)
        val t = (cropT / 100f).coerceIn(0f, 0.4f)
        val r = 1f - (cropR / 100f).coerceIn(0f, 0.4f)
        val b = 1f - (cropB / 100f).coerceIn(0f, 0.4f)
        return TracePreprocess.CropFrac(l.coerceAtMost(r - 0.05f), t.coerceAtMost(b - 0.05f), r, b)
    }

    /**
     * The filter settings in force for page [p]: its custom recipe when the
     * page is switched to custom, the dialog sliders otherwise. Geometry
     * (crop, fine angle) stays global; the quarter turn rides with the recipe
     * since page orientation is genuinely per page.
     */
    fun effectiveFor(p: Int): EffectiveTraceParams {
        pageCustom[p]?.let { return it }
        return EffectiveTraceParams(
            autoThreshold = autoThreshold,
            threshold = threshold.toInt().coerceIn(1, 254),
            brightness = brightness.toInt(),
            contrast = contrast.toInt().coerceIn(50, 200),
            denoise = denoise.toInt().coerceIn(0, 60),
            removeLines = removeLines,
            printedText = printedText,
            invert = invert,
            enhance = enhance,
            quarterTurns = quarterTurns.coerceIn(0, 3),
        )
    }

    /** True when page [p] carries its own recipe instead of the globals. */
    fun isCustom(p: Int): Boolean = pageCustom.containsKey(p)

    /** Human-readable summary of the settings in force, sent along for the model. */
    fun currentSettingsSummary(): String {
        val eff = effectiveFor(pageIndex)
        val on = context.getString(R.string.trace_ai_on)
        val off = context.getString(R.string.trace_ai_off)
        return listOf(
            "${context.getString(R.string.trace_auto_threshold)} ${if (eff.autoThreshold) on else "${context.getString(R.string.trace_threshold)} ${eff.threshold}"}",
            "${context.getString(R.string.trace_brightness)} ${eff.brightness}",
            "${context.getString(R.string.trace_contrast)} ${eff.contrast}%",
            "${context.getString(R.string.trace_cleanup)} ${eff.denoise}px",
            "${context.getString(R.string.trace_remove_lines)} ${if (eff.removeLines) on else off}",
            "${context.getString(R.string.trace_content)} ${context.getString(if (eff.printedText) R.string.trace_content_print else R.string.trace_content_hand)}",
            "${context.getString(R.string.trace_invert)} ${if (eff.invert) on else off}",
            "${context.getString(R.string.trace_auto_enhance)} ${if (eff.enhance) on else off}",
            "${context.getString(R.string.trace_rotation)} ${context.getString(R.string.trace_degrees, eff.quarterTurns * 90)}",
        ).joinToString("; ")
    }

    /**
     * Build the image the model judges: the adjusted photo beside the current
     * edges preview, labelled, so it can see which ink survives and which
     * artifacts remain. Takes ownership of [photo] and [mask] (recycled).
     */
    fun labeledTuneImage(photo: Bitmap, mask: Bitmap): Bitmap {
        val labelH = (maxOf(photo.height, mask.height) / 14).coerceIn(28, 72)
        fun labeled(src: Bitmap, caption: String): Bitmap {
            val out = Bitmap.createBitmap(src.width, src.height + labelH, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(out)
            canvas.drawColor(0xFFFFFFFF.toInt())
            canvas.drawBitmap(src, 0f, labelH.toFloat(), null)
            val paint = android.graphics.Paint().apply {
                color = 0xFF000000.toInt()
                textSize = labelH * 0.55f
                isAntiAlias = true
            }
            canvas.drawText(caption, labelH * 0.35f, labelH * 0.72f, paint)
            return out
        }
        val left = labeled(photo, "PHOTO")
        val right = labeled(mask, "EDGES")
        // Same height halves keep thin strokes legible on both sides.
        val h = maxOf(left.height, right.height)
        fun fit(src: Bitmap): Bitmap {
            if (src.height == h) return src
            val w = (src.width * (h.toDouble() / src.height)).roundToInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(src, w, h, true)
            if (scaled !== src) src.recycle()
            return scaled
        }
        val l = fit(left)
        val r = fit(right)
        val out = Bitmap.createBitmap(l.width + r.width, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        canvas.drawColor(0xFFFFFFFF.toInt())
        canvas.drawBitmap(l, 0f, 0f, null)
        canvas.drawBitmap(r, l.width.toFloat(), 0f, null)
        l.recycle()
        r.recycle()
        return out
    }

    /**
     * Ask the configured vision model for this page's best filter settings and
     * apply whatever it returns. The model sees the photo beside the current
     * edges preview and must answer with explicit values (automatic modes are
     * normalized away); the full recipe is stored for this page alone, which
     * switches it to custom mode, so the preview updates at once and the
     * conversion reuses it. Globals stay untouched.
     */
    fun autoTune() {
        val src = sourceBmp ?: return
        if (tuning || converting) return
        editor.backgroundVlmBlocker()?.let {
            tuneMessage = it
            tuneIsError = true
            return
        }
        tuning = true
        tuneMessage = null
        val page = pageIndex
        val summary = currentSettingsSummary()
        val config = editor.backgroundVlmConfig()
        val snapCrop = crop()
        val snapFine = fineDegrees
        // Copy synchronously: the preview pipeline may retire this generation
        // while the model call is in flight; everything below works on the copy.
        val snap = runCatching { src.copy(src.config ?: Bitmap.Config.ARGB_8888, false) }.getOrNull()
        scope.launch {
            try {
                if (snap == null) throw IllegalStateException(context.getString(R.string.trace_ai_failed))
                val eff = effectiveFor(page)
                // Photo + edges preview with the settings in force, built fresh
                // so the model judges exactly what the tracer sees.
                val built = withContext(Dispatchers.Default) {
                    runCatching {
                        val geo = TracePreprocess.adjustGeometry(snap, snapCrop, eff.quarterTurns, snapFine)
                        val photo = TracePreprocess.adjustPhoto(geo, eff.brightness, eff.contrast)
                        if (photo !== geo) geo.recycle()
                        val raw = TracePreprocess.toLuminance(photo)
                        val lum = if (eff.enhance) InkVectorizer.autoEnhance(raw, photo.width, photo.height) else raw
                        val opts = InkVectorizer.TraceOptions(
                            threshold = if (eff.autoThreshold) null else eff.threshold,
                            adaptive = eff.autoThreshold && !eff.invert,
                            invert = eff.invert,
                            denoisePx = eff.denoise,
                            removeRulings = eff.removeLines,
                            printedText = eff.printedText,
                        )
                        val mask = InkVectorizer.inkMask(lum, photo.width, photo.height, opts)
                        val edges = TracePreprocess.maskPreview(mask, photo.width, photo.height)
                        val composed = labeledTuneImage(photo, edges)
                        photo.recycle()
                        edges.recycle()
                        snap.recycle()
                        Triple(composed, InkVectorizer.otsuThreshold(raw), opts)
                    }.getOrNull()
                } ?: throw IllegalStateException(context.getString(R.string.trace_ai_failed))
                val png = withContext(Dispatchers.Default) {
                    val bmp = built.first
                    val (tw, th) = VlmLatex.rasterSize(bmp.width.toFloat(), bmp.height.toFloat(), config.maxImageDimPx)
                    val scaled = Bitmap.createScaledBitmap(bmp, tw, th, true)
                    if (scaled !== bmp) bmp.recycle()
                    val out = ByteArrayOutputStream()
                    val ok = scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
                    scaled.recycle()
                    if (!ok) null else out.toByteArray()
                } ?: throw IllegalStateException(context.getString(R.string.trace_ai_failed))
                val raw = withContext(Dispatchers.IO) {
                    VlmClient.askRaw(png, VlmTraceTune.promptFor(summary), config)
                }
                val parsed = VlmTraceTune.parseRecommendation(raw)
                    ?: throw IllegalStateException(context.getString(R.string.trace_ai_failed))
                // No automatic modes, ever: stray `true` values fall back to an
                // explicit recipe (Otsu level for the threshold).
                val sparse = VlmTraceTune.normalizeManual(parsed, built.second)
                // Materialize the full recipe: model-set fields win, other omitted
                // fields keep following the dialog, and automatic modes are always
                // off. Stored for this page only — globals stay untouched, and the
                // page switches to custom mode.
                val full = EffectiveTraceParams(
                    autoThreshold = sparse.autoThreshold ?: false,
                    threshold = (sparse.threshold ?: eff.threshold).coerceIn(1, 254),
                    brightness = sparse.brightness ?: eff.brightness,
                    contrast = (sparse.contrast ?: eff.contrast).coerceIn(50, 200),
                    denoise = (sparse.denoise ?: eff.denoise).coerceIn(0, 60),
                    removeLines = sparse.removeLines ?: eff.removeLines,
                    printedText = sparse.printedText ?: eff.printedText,
                    invert = sparse.invert ?: eff.invert,
                    enhance = sparse.enhance ?: false,
                    quarterTurns = (sparse.quarterTurns ?: eff.quarterTurns).coerceIn(0, 3),
                )
                pageCustom[page] = full
                val on = context.getString(R.string.trace_ai_on)
                val off = context.getString(R.string.trace_ai_off)
                val changes = ArrayList<String>()
                sparse.threshold?.let { changes.add("${context.getString(R.string.trace_threshold)} $it") }
                sparse.brightness?.let { changes.add("${context.getString(R.string.trace_brightness)} $it") }
                sparse.contrast?.let { changes.add("${context.getString(R.string.trace_contrast)} $it%") }
                sparse.denoise?.let { changes.add("${context.getString(R.string.trace_cleanup)} ${it}px") }
                sparse.removeLines?.let { changes.add("${context.getString(R.string.trace_remove_lines)} ${if (it) on else off}") }
                sparse.printedText?.let {
                    changes.add("${context.getString(R.string.trace_content)} ${context.getString(if (it) R.string.trace_content_print else R.string.trace_content_hand)}")
                }
                sparse.invert?.let { changes.add("${context.getString(R.string.trace_invert)} ${if (it) on else off}") }
                sparse.quarterTurns?.let {
                    changes.add("${context.getString(R.string.trace_rotation)} ${context.getString(R.string.trace_degrees, it * 90)}")
                }
                tuneMessage = context.getString(R.string.trace_ai_applied, changes.joinToString(", "))
                tuneIsError = false
            } catch (e: Exception) {
                tuneMessage = e.message?.takeIf { it.isNotBlank() } ?: context.getString(R.string.trace_ai_failed)
                tuneIsError = true
            }
            tuning = false
        }
    }

    // Stage the pick once: copy the content URI aside, classify, count PDF pages.
    LaunchedEffect(request) {
        withContext(Dispatchers.IO) {
            val uri = android.net.Uri.parse(request.uri)
            val bytes = runCatching {
                val staged = request.file
                if (staged != null && staged.exists()) staged.readBytes()
                else context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes == null || bytes.isEmpty()) {
                loadError = context.getString(R.string.err_read_file)
                return@withContext
            }
            val k = TracePreprocess.classify(request.sourceName, request.mime)
            if (k == null) {
                loadError = context.getString(R.string.err_read_file)
                return@withContext
            }
            val suffix = when (k) {
                TracePreprocess.TraceKind.PDF -> ".pdf"
                TracePreprocess.TraceKind.IMAGE -> "." + request.sourceName.substringAfterLast('.', "img").take(4)
            }
            val file = TracePreprocess.stageBytes(bytes, suffix, context.cacheDir) ?: run {
                loadError = context.getString(R.string.err_read_file)
                return@withContext
            }
            if (k == TracePreprocess.TraceKind.PDF) {
                val n = TracePreprocess.pdfPageCount(file)
                if (n == 0) {
                    file.delete()
                    loadError = context.getString(R.string.err_read_file)
                    return@withContext
                }
                pageCount = n.coerceAtMost(MAX_TRACE_PAGES)
            } else {
                pageCount = 1
            }
            staged = file
            kind = k
            // A new document means new pages: drop any per-page recipes.
            pageCustom.clear()
        }
    }

    // Decode/render the current page at preview size.
    LaunchedEffect(staged, kind, pageIndex) {
        val file = staged ?: return@LaunchedEffect
        val k = kind ?: return@LaunchedEffect
        working = true
        val bmp = withContext(Dispatchers.IO) {
            runCatching {
                when (k) {
                    TracePreprocess.TraceKind.IMAGE -> TracePreprocess.decodeBounded(file, PREVIEW_MAX_SIDE)
                    TracePreprocess.TraceKind.PDF -> TracePreprocess.renderPdfPage(file, pageIndex, PREVIEW_MAX_SIDE)
                }
            }.getOrNull()
        }
        sourceMutex.withLock {
            val old = sourceRef.get()
            sourceBmp = bmp
            sourceRef.set(bmp)
            sourceRetire.retire(old)
        }
        if (bmp == null) loadError = context.getString(R.string.err_read_image)
        working = false
    }

    // Live re-trace of the preview page on any param change. The page's stored AI
    // recipe wins over the dialog sliders (see [effectiveFor]), so every PDF page
    // previews exactly what the conversion will trace for it. The edges preview is
    // updated immediately on every drag frame (no debounce); only the heavier
    // skeleton count waits briefly so the visible preview stays responsive.
    LaunchedEffect(
        sourceBmp, pageIndex, quarterTurns, fineDegrees, cropL, cropT, cropR, cropB,
        brightness, contrast, enhance, autoThreshold, threshold, invert, denoise, removeLines, printedText,
        pageCustom[pageIndex],
    ) {
        val src = sourceBmp ?: return@LaunchedEffect
        val cropNow = crop()
        val eff = effectiveFor(pageIndex)
        val pageFine = fineDegrees
        working = true
        outOfMemory = false
        var preparedLum: IntArray? = null
        var preparedW = 0
        var preparedH = 0
        var preparedOpts: InkVectorizer.TraceOptions? = null
        var preparedLevel = -1
        val preview = previewMutex.withLock {
            try {
                withContext(Dispatchers.Default) {
                    val geo = sourceMutex.withLock {
                        val cur = sourceRef.get()
                        if (cur === src) TracePreprocess.adjustGeometry(cur, cropNow, eff.quarterTurns, pageFine) else null
                    }
                    if (geo == null) {
                        null
                    } else {
                        try {
                            val photo = TracePreprocess.adjustPhoto(geo, eff.brightness, eff.contrast)
                            if (photo !== geo) geo.recycle()
                            try {
                                val raw = TracePreprocess.toLuminance(photo)
                                val enhanced = if (eff.enhance) InkVectorizer.autoEnhance(raw, photo.width, photo.height) else raw
                                val opts = InkVectorizer.TraceOptions(
                                    threshold = if (eff.autoThreshold) null else eff.threshold,
                                    adaptive = eff.autoThreshold && !eff.invert,
                                    invert = eff.invert,
                                    denoisePx = eff.denoise,
                                    removeRulings = eff.removeLines,
                                    printedText = eff.printedText,
                                )
                                // The cleaned mask (denoise + ruling removal + gap closing),
                                // so the preview is exactly what the tracer skeletonizes.
                                val mask = InkVectorizer.inkMask(enhanced, photo.width, photo.height, opts)
                                val previewBmp = TracePreprocess.maskPreview(mask, photo.width, photo.height)
                                preparedLum = enhanced
                                preparedW = photo.width
                                preparedH = photo.height
                                preparedOpts = opts
                                // The level the auto mode settled on (-1 for local Sauvola).
                                preparedLevel = if (!eff.autoThreshold) eff.threshold else if (eff.invert) InkVectorizer.otsuThreshold(enhanced) else -1
                                previewBmp
                            } finally {
                                photo.recycle()
                            }
                        } catch (e: Exception) {
                            null
                        }
                    }
                }
            } catch (e: OutOfMemoryError) {
                outOfMemory = true
                null
            }
        }
        if (preview != null) {
            // Publish on the main thread; the previous preview retires a generation late.
            val old = binaryBmp
            binaryBmp = preview
            usedLevel = preparedLevel
            binaryRetire.retire(old)
        } else {
            estimate = null
        }
        val lum = preparedLum
        val opts = preparedOpts
        if (preview != null && lum != null && opts != null) {
            // Only the stroke count is debounced; the preview above updates live.
            delay(150)
            val paths = estimateMutex.withLock {
                try {
                    withContext(Dispatchers.Default) {
                        try {
                            InkVectorizer.vectorize(lum, preparedW, preparedH, opts)
                        } catch (e: Exception) {
                            null
                        }
                    }
                } catch (e: OutOfMemoryError) {
                    outOfMemory = true
                    null
                }
            }
            estimate = if (paths != null) TraceDocument.TracedPage(paths, preparedW, preparedH) else null
        }
        working = false
    }

    // Temp files + bitmaps never outlive the dialog. A staged camera file handed
    // in via [PendingTrace.file] is owned from here: it goes once staged.
    // Displayed bitmaps are safe to free outright: the composition is gone too.
    DisposableEffect(Unit) {
        onDispose {
            sourceRef.set(null)
            sourceRetire.clear()
            binaryRetire.clear()
            sourceBmp?.recycle()
            binaryBmp?.recycle()
            staged?.delete()
            request.file?.takeIf { it.exists() }?.delete()
        }
    }

    fun convert() {
        val file = staged ?: return
        val k = kind ?: return
        if (converting) return
        converting = true
        convertError = null
        val snapCrop = crop()
        val snapFine = fineDegrees
        val snapBright = brightness.toInt()
        val snapContrast = contrast.toInt()
        val snapAuto = autoThreshold
        val snapLevel = threshold.toInt().coerceIn(1, 254)
        val snapEnhance = enhance
        val snapInvert = invert
        val snapDenoise = denoise.toInt()
        val snapLines = removeLines
        val snapPrint = printedText
        val snapQ = quarterTurns
        val snapInk = inks[inkIndex.coerceIn(inks.indices)]
        val snapWidth = inkWidth
        val snapName = noteName.ifBlank { Paths.stem(request.sourceName).ifEmpty { "Traced notes" } }
        // Freeze every page's recipe up front: flipping pages or dragging
        // sliders mid-run must not change what later pages trace with.
        val frozenCustom = HashMap(pageCustom)
        val globalFallback = EffectiveTraceParams(
            autoThreshold = snapAuto,
            threshold = snapLevel,
            brightness = snapBright,
            contrast = snapContrast,
            denoise = snapDenoise,
            removeLines = snapLines,
            printedText = snapPrint,
            invert = snapInvert,
            enhance = snapEnhance,
            quarterTurns = snapQ,
        )
        fun effFor(p: Int): EffectiveTraceParams = frozenCustom[p] ?: globalFallback
        scope.launch {
            // An OOM anywhere below becomes a message, never a crash: nothing has
            // been written yet at this point, so there is no partial note to clean.
            var oom = false
            val pages = try {
                withContext(Dispatchers.Default) {
                    val out = ArrayList<TraceDocument.TracedPage>()
                    val side = TracePreprocess.cappedWorkSide()
                    val n = if (k == TracePreprocess.TraceKind.PDF) pageCount else 1
                    for (p in 0 until n) {
                        convertProgress = if (n > 1) context.getString(R.string.trace_progress_pages, p + 1, n) else ""
                        val eff = effFor(p)
                        val src = withContext(Dispatchers.IO) {
                            when (k) {
                                TracePreprocess.TraceKind.IMAGE -> TracePreprocess.decodeBounded(file, side)
                                TracePreprocess.TraceKind.PDF -> TracePreprocess.renderPdfPage(file, p, side)
                            }
                        } ?: continue
                        val traced = runCatching {
                            val geo = TracePreprocess.adjustGeometry(src, snapCrop, eff.quarterTurns, snapFine)
                            val photo = TracePreprocess.adjustPhoto(geo, eff.brightness, eff.contrast)
                            if (photo !== geo) geo.recycle()
                            val raw = TracePreprocess.toLuminance(photo)
                            val lum = if (eff.enhance) InkVectorizer.autoEnhance(raw, photo.width, photo.height) else raw
                            val paths = InkVectorizer.vectorize(
                                lum, photo.width, photo.height,
                                InkVectorizer.TraceOptions(
                                    threshold = if (eff.autoThreshold) null else eff.threshold,
                                    adaptive = eff.autoThreshold && !eff.invert,
                                    invert = eff.invert,
                                    denoisePx = eff.denoise,
                                    removeRulings = eff.removeLines,
                                    printedText = eff.printedText,
                                ),
                            )
                            val page = TraceDocument.TracedPage(paths, photo.width, photo.height)
                            photo.recycle()
                            page
                        }.getOrNull()
                        src.recycle()
                        if (traced != null) out.add(traced)
                    }
                    out
                }
            } catch (e: OutOfMemoryError) {
                oom = true
                emptyList()
            }
            if (oom) {
                converting = false
                convertProgress = ""
                convertError = context.getString(R.string.trace_too_big)
                return@launch
            }
            if (pages.isEmpty() || pages.all { it.paths.isEmpty() }) {
                converting = false
                convertProgress = ""
                convertError = context.getString(R.string.trace_nothing_found)
                return@launch
            }
            val uri = withContext(Dispatchers.IO) {
                editor.createTracedNoteFile(
                    root, request.parentDocId ?: parentDocId, snapName, pages, snapInk, snapWidth.toDouble(),
                )
            }
            converting = false
            convertProgress = ""
            if (uri != null) onDone(uri) else convertError = context.getString(R.string.err_create_note)
        }
    }

    val total = estimate?.paths?.size ?: 0
    val pageSummary = if (kind == TracePreprocess.TraceKind.PDF && pageCount > 1) {
        context.getString(R.string.trace_page_of, pageIndex + 1, pageCount)
    } else ""

    ScanWorkspace(
        title = stringResource(R.string.trace_scan_title),
        subtitle = pageSummary,
        icon = XnotesIcons.traceScan,
        progress = working || converting,
        locked = converting,
        onClose = onClose,
        footer = {
            ScanButton(
                label = if (converting) {
                    convertProgress.ifEmpty { context.getString(R.string.trace_working) }
                } else {
                    context.getString(R.string.trace_convert, total)
                },
                modifier = Modifier.weight(1f),
                kind = ButtonKind.CONFIRM,
                enabled = !converting && estimate != null,
                icon = if (!converting) XnotesIcons.traceScan else null,
                loading = converting,
                onClick = ::convert,
            )
        },
    ) {
        when {
            loadError != null -> ScanMessageCard(
                text = loadError ?: "",
                modifier = Modifier.fillMaxSize(),
                danger = true,
                icon = XnotesIcons.info,
            )
            staged == null -> ScanLoadingState(text = stringResource(R.string.trace_working))
            else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                val pad = if (maxWidth >= 600.dp) 16.dp else 12.dp
                val wide = scanWide(maxWidth, maxHeight)

                @Composable
                fun PreviewCard(modifier: Modifier) {
                    val shown: Bitmap? = if (showBinary) binaryBmp ?: sourceBmp else sourceBmp
                    val strokes = estimate?.paths?.size ?: 0
                    ScanSheet(modifier, padding = PaddingValues(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (kind == TracePreprocess.TraceKind.PDF && pageCount > 1) {
                                RoundButton(
                                    XnotesIcons.prev,
                                    stringResource(R.string.previous_page),
                                    38.dp,
                                    enabled = pageIndex > 0,
                                ) { pageIndex = (pageIndex - 1).coerceAtLeast(0) }
                                Text(
                                    context.getString(R.string.trace_page_of, pageIndex + 1, pageCount),
                                    color = palette.text.toComposeColor(),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f),
                                )
                                RoundButton(
                                    XnotesIcons.next,
                                    stringResource(R.string.next_page),
                                    38.dp,
                                    enabled = pageIndex < pageCount - 1,
                                ) { pageIndex = (pageIndex + 1).coerceAtMost(pageCount - 1) }
                            } else {
                                Text(
                                    if (showBinary) context.getString(R.string.trace_strokes_found, strokes)
                                    else stringResource(R.string.trace_photo_preview),
                                    color = palette.textDim.toComposeColor(),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                                )
                            }
                        }
                        ScanPreviewFrame(Modifier.fillMaxWidth().weight(1f)) {
                            if (shown != null) {
                                Image(
                                    shown.asImageBitmap(),
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize().padding(8.dp),
                                    contentScale = ContentScale.Fit,
                                )
                            } else {
                                CircularProgressIndicator(color = palette.accent.toComposeColor())
                            }
                        }
                        PanelSegmented(
                            options = listOf(
                                stringResource(R.string.trace_photo_preview),
                                stringResource(R.string.trace_show_edges),
                            ),
                            selected = if (showBinary) 1 else 0,
                            onSelect = { showBinary = it == 1 },
                            height = 36.dp,
                        )
                    }
                }

                @Composable
                fun ParamsContent() {
                    val eff = effectiveFor(pageIndex)
                    val custom = isCustom(pageIndex)
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ScanSection(stringResource(R.string.trace_section_paper), icon = XnotesIcons.crop) {
                            if (kind == TracePreprocess.TraceKind.PDF && pageCount > 1) {
                                ScanHint(context.getString(R.string.trace_all_pages_note, pageCount))
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                ScanCaption(stringResource(R.string.trace_rotation))
                                PanelSegmented(
                                    options = (0..3).map { stringResource(R.string.trace_degrees, it * 90) },
                                    selected = eff.quarterTurns,
                                    onSelect = { q ->
                                        if (custom) pageCustom[pageIndex] = eff.copy(quarterTurns = q)
                                        else quarterTurns = q
                                    },
                                    height = 36.dp,
                                )
                            }
                            TraceSlider(stringResource(R.string.trace_fine_angle), fineDegrees, -15f, 15f, "%.0f°") { fineDegrees = it }
                            TraceSlider(stringResource(R.string.trace_margin_left), cropL, 0f, 25f, "%.0f%%") { cropL = it }
                            TraceSlider(stringResource(R.string.trace_margin_top), cropT, 0f, 25f, "%.0f%%") { cropT = it }
                            TraceSlider(stringResource(R.string.trace_margin_right), cropR, 0f, 25f, "%.0f%%") { cropR = it }
                            TraceSlider(stringResource(R.string.trace_margin_bottom), cropB, 0f, 25f, "%.0f%%") { cropB = it }
                        }
                        ScanSection(stringResource(R.string.trace_section_filters), icon = XnotesIcons.tune) {
                            ScanToggle(
                                label = stringResource(R.string.trace_apply_all),
                                checked = !custom,
                                onChange = { global ->
                                    if (global) pageCustom.remove(pageIndex)
                                    else if (!isCustom(pageIndex)) pageCustom[pageIndex] = effectiveFor(pageIndex)
                                },
                            )
                            ScanButton(
                                label = if (tuning) stringResource(R.string.trace_ai_tuning)
                                else stringResource(R.string.trace_ai_hint),
                                modifier = Modifier.fillMaxWidth(),
                                kind = ButtonKind.PLAIN,
                                enabled = !tuning && !converting && sourceBmp != null,
                                icon = XnotesIcons.magicWand,
                                loading = tuning,
                                onClick = ::autoTune,
                            )
                            if (tuneMessage != null) {
                                val color = if (tuneIsError) palette.danger.toComposeColor()
                                else palette.textDim.toComposeColor()
                                Text(
                                    tuneMessage ?: "",
                                    color = color,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                ScanCaption(stringResource(R.string.trace_content))
                                PanelSegmented(
                                    options = listOf(
                                        stringResource(R.string.trace_content_hand),
                                        stringResource(R.string.trace_content_print),
                                    ),
                                    selected = if (eff.printedText) 1 else 0,
                                    onSelect = { print ->
                                        val isPrint = print == 1
                                        if (custom) pageCustom[pageIndex] = eff.copy(printedText = isPrint)
                                        else printedText = isPrint
                                    },
                                    height = 36.dp,
                                )
                            }
                            ScanHint(stringResource(R.string.trace_content_hint))
                            ScanToggle(
                                label = stringResource(R.string.trace_auto_enhance),
                                checked = eff.enhance,
                                hint = stringResource(R.string.trace_auto_enhance_hint),
                                onChange = { if (custom) pageCustom[pageIndex] = eff.copy(enhance = it) else enhance = it },
                            )
                            TraceSlider(stringResource(R.string.trace_brightness), eff.brightness.toFloat(), -100f, 100f, "%.0f") {
                                if (custom) pageCustom[pageIndex] = eff.copy(brightness = it.toInt()) else brightness = it
                            }
                            TraceSlider(stringResource(R.string.trace_contrast), eff.contrast.toFloat(), 50f, 200f, "%.0f%%") {
                                if (custom) pageCustom[pageIndex] = eff.copy(contrast = it.toInt()) else contrast = it
                            }
                            ScanToggle(
                                label = stringResource(R.string.trace_auto_threshold),
                                checked = eff.autoThreshold,
                                onChange = { if (custom) pageCustom[pageIndex] = eff.copy(autoThreshold = it) else autoThreshold = it },
                            )
                            if (!eff.autoThreshold) {
                                TraceSlider(stringResource(R.string.trace_threshold), eff.threshold.toFloat(), 1f, 254f, "%.0f") {
                                    if (custom) pageCustom[pageIndex] = eff.copy(threshold = it.toInt()) else threshold = it
                                }
                            } else if (!eff.invert) {
                                ScanHint(stringResource(R.string.trace_auto_local))
                            } else {
                                ScanHint(context.getString(R.string.trace_auto_level, usedLevel))
                            }
                            ScanToggle(
                                label = stringResource(R.string.trace_invert),
                                checked = eff.invert,
                                hint = stringResource(R.string.trace_invert_hint),
                                onChange = { if (custom) pageCustom[pageIndex] = eff.copy(invert = it) else invert = it },
                            )
                            TraceSlider(stringResource(R.string.trace_cleanup), eff.denoise.toFloat(), 0f, 60f, "%.0f") {
                                if (custom) pageCustom[pageIndex] = eff.copy(denoise = it.toInt()) else denoise = it
                            }
                            ScanToggle(
                                label = stringResource(R.string.trace_remove_lines),
                                checked = eff.removeLines,
                                hint = stringResource(R.string.trace_remove_lines_hint),
                                onChange = { if (custom) pageCustom[pageIndex] = eff.copy(removeLines = it) else removeLines = it },
                            )
                        }
                        ScanSection(stringResource(R.string.trace_section_ink), icon = XnotesIcons.sliders) {
                            TraceSlider(stringResource(R.string.trace_stroke_width), inkWidth, 1f, 12f, "%.1f") { inkWidth = it }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                ScanCaption(stringResource(R.string.trace_ink_colour))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    for ((i, c) in inks.withIndex()) {
                                        ScanSwatch(
                                            color = c.toComposeColor(),
                                            selected = i == inkIndex,
                                            description = Rgba.toHex(c),
                                            onClick = { inkIndex = i },
                                        )
                                    }
                                }
                            }
                            DialogField(
                                value = noteName,
                                onValueChange = { noteName = it },
                                label = stringResource(R.string.trace_note_name),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (convertError != null) {
                            ScanInlineError(convertError ?: "")
                        } else if (outOfMemory) {
                            ScanInlineError(stringResource(R.string.trace_too_big))
                        }
                    }
                }

                if (wide) {
                    Box(
                        Modifier.fillMaxSize().padding(pad),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Row(
                            Modifier.widthIn(max = 1280.dp).fillMaxWidth().fillMaxHeight(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            PreviewCard(Modifier.weight(1.12f).fillMaxHeight())
                            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                                ParamsContent()
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = pad, vertical = pad),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PreviewCard(Modifier.fillMaxWidth().weight(0.95f))
                        Column(Modifier.fillMaxWidth().weight(1.15f).verticalScroll(rememberScrollState())) {
                            ParamsContent()
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * The filter settings in force for one page: plain values (no nulls), resolved
 * from a stored AI recipe over the dialog sliders by [TraceScanDialog].
 */
private data class EffectiveTraceParams(
    val autoThreshold: Boolean,
    val threshold: Int,
    val brightness: Int,
    val contrast: Int,
    val denoise: Int,
    val removeLines: Boolean,
    val printedText: Boolean,
    val invert: Boolean,
    val enhance: Boolean,
    val quarterTurns: Int,
)

/** Max PDF pages traced in one run (memory + note-size bound). */
private const val MAX_TRACE_PAGES = 30

/** Longest side of the on-screen preview + estimate (convert re-renders full-size). */
private const val PREVIEW_MAX_SIDE = 1100

@Composable
private fun TraceSlider(label: String, value: Float, min: Float, max: Float, format: String, onChange: (Float) -> Unit) {
    ScanSlider(label, value, format.format(value), min..max, onChange = onChange)
}
