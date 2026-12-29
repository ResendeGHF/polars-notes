package com.xnotes.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xnotes.R
import com.xnotes.paint.PaintExportFormat
import com.xnotes.paint.PaintSignature
import com.xnotes.paint.SignatureBox
import com.xnotes.paint.SignaturePoint
import com.xnotes.paint.SignaturePosition
import com.xnotes.paint.SignatureSize
import com.xnotes.paint.SignatureStroke
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlin.math.hypot
import kotlin.math.max

/** What the Share as dialog chose; the screen turns it into the actual export file. */
internal data class PaintShareRequest(
    val title: String,
    val author: String,
    val copyright: String,
    val format: PaintExportFormat,
    val embedMetadata: Boolean,
    val placeSignature: Boolean,
    val position: SignaturePosition,
    val size: SignatureSize,
)

/** A small preview of a saved signature in ink on white paper. */
@Composable
private fun SignaturePreview(signature: PaintSignature, modifier: Modifier) {
    val palette = LocalPalette.current
    ComposeCanvas(
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(Color.White)
            .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.small),
    ) {
        val pad = 8f
        val box = SignatureBox(pad, pad, (size.width - pad * 2).coerceAtLeast(1f), (size.height - pad * 2).coerceAtLeast(1f))
        val ink = Color(0xFF161A26)
        val base = (box.height * 0.09f).coerceAtLeast(1.2f)
        for (points in signature.mappedPoints(box)) {
            if (points.isEmpty()) continue
            if (points.size == 1) {
                val p = points[0]
                drawCircle(ink, base * (0.35f + 0.55f * p.pressure), Offset(p.x, p.y))
            } else {
                for (i in 1 until points.size) {
                    val a = points[i - 1]
                    val b = points[i]
                    drawLine(
                        ink, Offset(a.x, a.y), Offset(b.x, b.y),
                        strokeWidth = (base * (0.35f + 0.65f * ((a.pressure + b.pressure) / 2f))).coerceAtLeast(1f),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

/**
 * The Share as sheet: choose any of the export formats, ask whether to embed standard metadata
 * (title, author, copyright, app, creation time), and optionally place the stored ink signature
 * in a chosen corner/size. Save writes a file with the system picker; Share opens the share sheet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PaintShareDialog(
    initialTitle: String,
    initialAuthor: String,
    initialCopyright: String,
    initialFormat: PaintExportFormat,
    initialEmbedMetadata: Boolean,
    signature: PaintSignature?,
    initialPlaceSignature: Boolean,
    initialPosition: SignaturePosition,
    initialSize: SignatureSize,
    busy: Boolean,
    onDismiss: () -> Unit,
    onCreateSignature: () -> Unit,
    onClearSignature: () -> Unit,
    onSave: (PaintShareRequest) -> Unit,
    onShare: (PaintShareRequest) -> Unit,
) {
    val palette = LocalPalette.current
    val dim = palette.textDim.toComposeColor()
    val text = palette.text.toComposeColor()
    var title by remember { mutableStateOf(TextFieldValue(initialTitle, TextRange(initialTitle.length))) }
    var author by remember { mutableStateOf(TextFieldValue(initialAuthor, TextRange(initialAuthor.length))) }
    var copyright by remember { mutableStateOf(TextFieldValue(initialCopyright, TextRange(initialCopyright.length))) }
    var format by remember { mutableStateOf(initialFormat) }
    var embed by remember { mutableStateOf(initialEmbedMetadata) }
    var place by remember { mutableStateOf(initialPlaceSignature) }
    var position by remember { mutableStateOf(initialPosition) }
    var size by remember { mutableStateOf(initialSize) }
    fun request() = PaintShareRequest(
        title = title.text.trim(),
        author = author.text.trim(),
        copyright = copyright.text.trim(),
        format = format,
        embedMetadata = embed,
        placeSignature = place && signature != null && !signature.isEmpty,
        position = position,
        size = size,
    )
    SheetDialog(
        title = stringResource(R.string.paint_share_as),
        onDismiss = { if (!busy) onDismiss() },
        width = 400.dp,
        gap = 10.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), enabled = !busy, onClick = onDismiss)
                DialogButton(stringResource(R.string.save), kind = ButtonKind.CHOICE, enabled = !busy) { onSave(request()) }
                DialogButton(stringResource(R.string.share), kind = ButtonKind.CONFIRM, enabled = !busy) { onShare(request()) }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (busy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = palette.accent.toComposeColor(), strokeWidth = 2.dp)
                    Text(stringResource(R.string.paint_exporting), color = dim, fontSize = 13.sp)
                }
            }
            Text(stringResource(R.string.paint_export_format), color = dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (f in PaintExportFormat.entries) {
                    ModeChip(paintFormatLabel(f), selected = format == f) { if (!busy) format = f }
                }
            }
            PanelCard(padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                PanelSwitch(stringResource(R.string.paint_export_embed_metadata), embed, enabled = !busy) { embed = it }
                if (embed) {
                    Text(
                        stringResource(R.string.paint_export_metadata_hint),
                        color = dim, fontSize = 12.sp, lineHeight = 17.sp,
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                    )
                    DialogField(
                        value = title,
                        onValueChange = { title = it },
                        label = stringResource(R.string.paint_export_title),
                        enabled = !busy,
                    )
                    Spacer(Modifier.height(6.dp))
                    DialogField(
                        value = author,
                        onValueChange = { author = it },
                        label = stringResource(R.string.paint_export_author),
                        enabled = !busy,
                    )
                    Spacer(Modifier.height(6.dp))
                    DialogField(
                        value = copyright,
                        onValueChange = { copyright = it },
                        label = stringResource(R.string.paint_export_copyright),
                        enabled = !busy,
                    )
                    if (!format.supportsMetadata) {
                        Text(
                            stringResource(R.string.paint_export_bmp_no_metadata),
                            color = dim, fontSize = 12.sp, lineHeight = 17.sp,
                            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
                        )
                    }
                }
            }
            PanelCard(padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                Text(
                    stringResource(R.string.paint_signature_section),
                    color = text, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
                )
                if (signature == null || signature.isEmpty) {
                    Text(
                        stringResource(R.string.paint_signature_none),
                        color = dim, fontSize = 13.sp,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 8.dp),
                    )
                    SheetButton(
                        stringResource(R.string.paint_signature_create),
                        Modifier.fillMaxWidth(), kind = ButtonKind.CHOICE, enabled = !busy,
                    ) { onCreateSignature() }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SignaturePreview(signature, Modifier.weight(1f).height(64.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SheetButton(
                                stringResource(R.string.paint_signature_edit),
                                Modifier.width(118.dp), kind = ButtonKind.PLAIN, enabled = !busy,
                            ) { onCreateSignature() }
                            SheetButton(
                                stringResource(R.string.paint_signature_remove),
                                Modifier.width(118.dp), kind = ButtonKind.PLAIN, enabled = !busy,
                            ) { onClearSignature(); place = false }
                        }
                    }
                    PanelSwitch(stringResource(R.string.paint_signature_place), place, enabled = !busy) { place = it }
                    if (place) {
                        Text(
                            stringResource(R.string.paint_signature_position),
                            color = dim, fontSize = 12.sp,
                            modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            for (p in SignaturePosition.entries) {
                                ModeChip(paintPositionLabel(p), selected = position == p) { if (!busy) position = p }
                            }
                        }
                        Text(
                            stringResource(R.string.paint_signature_size),
                            color = dim, fontSize = 12.sp,
                            modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                        ) {
                            for (s in SignatureSize.entries) {
                                ModeChip(paintSizeLabel(s), selected = size == s) { if (!busy) size = s }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun paintFormatLabel(f: PaintExportFormat): String = when (f) {
    PaintExportFormat.PNG -> stringResource(R.string.paint_format_png)
    PaintExportFormat.JPEG -> stringResource(R.string.paint_format_jpeg)
    PaintExportFormat.WEBP_LOSSLESS -> stringResource(R.string.paint_format_webp_lossless)
    PaintExportFormat.WEBP_LOSSY -> stringResource(R.string.paint_format_webp_lossy)
    PaintExportFormat.PDF -> stringResource(R.string.paint_format_pdf)
    PaintExportFormat.TIFF -> stringResource(R.string.paint_format_tiff)
    PaintExportFormat.SVG -> stringResource(R.string.paint_format_svg)
    PaintExportFormat.BMP -> stringResource(R.string.paint_format_bmp)
}

@Composable
private fun paintPositionLabel(p: SignaturePosition): String = when (p) {
    SignaturePosition.BOTTOM_RIGHT -> stringResource(R.string.paint_signature_pos_bottom_right)
    SignaturePosition.BOTTOM_LEFT -> stringResource(R.string.paint_signature_pos_bottom_left)
    SignaturePosition.TOP_RIGHT -> stringResource(R.string.paint_signature_pos_top_right)
    SignaturePosition.TOP_LEFT -> stringResource(R.string.paint_signature_pos_top_left)
    SignaturePosition.BOTTOM_CENTER -> stringResource(R.string.paint_signature_pos_bottom_center)
    SignaturePosition.CENTER -> stringResource(R.string.paint_signature_pos_center)
}

@Composable
private fun paintSizeLabel(s: SignatureSize): String = when (s) {
    SignatureSize.SMALL -> stringResource(R.string.paint_signature_size_small)
    SignatureSize.MEDIUM -> stringResource(R.string.paint_signature_size_medium)
    SignatureSize.LARGE -> stringResource(R.string.paint_signature_size_large)
}

/** Native drawing pad for a stylus or finger signature; keeps pressure for ink width. */
private class SignaturePadView(
    context: Context,
    initial: PaintSignature?,
    private val onInkChanged: (Boolean) -> Unit,
) : View(context) {
    private val strokes = ArrayList<MutableList<SignaturePoint>>()
    private var current: MutableList<SignaturePoint>? = null
    private val ink = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.STROKE
        strokeCap = AndroidPaint.Cap.ROUND
        strokeJoin = AndroidPaint.Join.ROUND
        color = AndroidColor.rgb(22, 26, 38)
    }

    init {
        isClickable = true
        if (initial != null) {
            for (s in initial.strokes) if (s.points.isNotEmpty()) strokes.add(s.points.toMutableList())
        }
    }

    fun clear() {
        strokes.clear()
        current = null
        onInkChanged(false)
        invalidate()
    }

    fun signature(): PaintSignature? {
        val clean = strokes.filter { it.isNotEmpty() }.map { SignatureStroke(it.toList()) }
        if (clean.isEmpty()) return null
        val aspect = if (height > 0) (width.toFloat() / height.toFloat()).coerceIn(0.2f, 10f) else 3f
        return PaintSignature(clean, aspect)
    }

    private fun notifyInk() = onInkChanged(strokes.any { it.isNotEmpty() })

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(AndroidColor.WHITE)
        val base = max(1.4f, height * 0.022f)
        for (stroke in strokes) {
            if (stroke.isEmpty()) continue
            if (stroke.size == 1) {
                val p = stroke[0]
                ink.style = AndroidPaint.Style.FILL
                canvas.drawCircle(p.x * width, p.y * height, base * (0.35f + 0.55f * p.pressure), ink)
                ink.style = AndroidPaint.Style.STROKE
                continue
            }
            for (i in 1 until stroke.size) {
                val a = stroke[i - 1]
                val b = stroke[i]
                ink.strokeWidth = base * (0.35f + 0.65f * ((a.pressure + b.pressure) / 2f))
                canvas.drawLine(a.x * width, a.y * height, b.x * width, b.y * height, ink)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val w = width.coerceAtLeast(1).toFloat()
        val h = height.coerceAtLeast(1).toFloat()
        val pen = event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER
        fun pressureAt(ev: MotionEvent, index: Int): Float =
            if (pen) ev.getPressure(index).coerceIn(0.15f, 1f) else 1f

        fun add(x: Float, y: Float, pressure: Float) {
            val list = current ?: return
            val nx = (x / w).coerceIn(0f, 1f)
            val ny = (y / h).coerceIn(0f, 1f)
            if (list.isNotEmpty()) {
                val last = list.last()
                if (hypot((nx - last.x) * w, (ny - last.y) * h) < 1.2f) return
            }
            if (list.size < 6000) list.add(SignaturePoint(nx, ny, pressure))
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (strokes.size >= 128) return true
                current = ArrayList<SignaturePoint>().also { strokes.add(it) }
                add(event.x, event.y, pressureAt(event, 0))
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                notifyInk()
            }
            MotionEvent.ACTION_MOVE -> {
                if (current != null) {
                    for (i in 0 until event.historySize) {
                        val p = if (pen) event.getHistoricalPressure(0, i).coerceIn(0.15f, 1f) else 1f
                        add(event.getHistoricalX(0, i), event.getHistoricalY(0, i), p)
                    }
                    add(event.x, event.y, pressureAt(event, 0))
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (current != null) {
                    add(event.x, event.y, pressureAt(event, 0))
                    current = null
                    invalidate()
                    notifyInk()
                }
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }
}

/** Full-screen-ish pad to write (or replace) the stored ink signature with a stylus or finger. */
@Composable
internal fun SignatureCaptureDialog(
    initial: PaintSignature?,
    onDismiss: () -> Unit,
    onSave: (PaintSignature) -> Unit,
) {
    var canSave by remember { mutableStateOf(initial != null && !initial.isEmpty) }
    val padRef = remember { arrayOfNulls<SignaturePadView>(1) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        MatchActivityWindow()
        val palette = LocalPalette.current
        val panel = panelColors()
        Surface(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars),
            color = panel.sheet,
        ) {
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RoundButton(XnotesIcons.close, stringResource(R.string.cancel), 40.dp, onClick = onDismiss)
                        Text(
                            stringResource(
                                if (initial == null || initial.isEmpty) R.string.paint_signature_capture_title
                                else R.string.paint_signature_edit_title,
                            ),
                            color = palette.text.toComposeColor(),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Text(
                        stringResource(R.string.paint_signature_hint),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                    Box(
                        Modifier.fillMaxWidth()
                            .aspectRatio(3f)
                            .clip(MaterialTheme.shapes.medium)
                            .background(Color.White)
                            .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.medium),
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                SignaturePadView(ctx, initial) { canSave = it }.also { padRef[0] = it }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (!canSave) {
                            Text(
                                stringResource(R.string.paint_signature_placeholder),
                                color = Color(0xFF9AA0AA),
                                fontSize = 22.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.align(Alignment.Center),
                            )
                        }
                    }
                    DialogButtons {
                        DialogButton(
                            stringResource(R.string.paint_signature_clear),
                            enabled = canSave,
                            onClick = {
                                padRef[0]?.clear()
                                canSave = false
                            },
                        )
                        DialogButton(stringResource(R.string.cancel), onClick = onDismiss)
                        DialogButton(
                            stringResource(R.string.save),
                            kind = ButtonKind.CONFIRM,
                            enabled = canSave,
                            onClick = { padRef[0]?.signature()?.let(onSave) },
                        )
                    }
                }
            }
        }
    }
}
