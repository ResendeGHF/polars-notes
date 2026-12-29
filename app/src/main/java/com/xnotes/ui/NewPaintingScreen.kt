package com.xnotes.ui

import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xnotes.R
import com.xnotes.core.model.Orientation
import com.xnotes.core.model.PageSize
import com.xnotes.core.model.PaintPaperPreset
import com.xnotes.core.model.PaintPaperUnit
import com.xnotes.core.model.PaintPapers
import com.xnotes.core.model.Rgba
import com.xnotes.paint.PaintReferences
import com.xnotes.paint.RefWeight
import com.xnotes.paint.ReferenceGeometry
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlin.math.roundToInt

private val PAINT_NOTE_W = 360.dp
private val PAINT_GUTTER = 24.dp
private val PAINT_TOP_BAR = 72.dp
private const val PAINT_DPI = PaintPapers.DPI

private fun paintMmText(v: Double): String =
    if (v == Math.floor(v)) v.toInt().toString() else String.format(java.util.Locale.ROOT, "%.1f", v)

@Composable
private fun paintPaperLabel(id: String): String = when (id) {
    PaintPapers.SCREEN -> stringResource(R.string.paint_size_screen)
    PaintPapers.SQUARE -> stringResource(R.string.paint_paper_square)
    PaintPapers.LARGE_SQUARE -> stringResource(R.string.paint_paper_large_square)
    PaintPapers.FOUR_K -> stringResource(R.string.paint_paper_4k)
    PaintPapers.SCREEN_SIZE -> stringResource(R.string.paint_paper_screen_size)
    PaintPapers.A4 -> pageSizeLabel(PageSize.A4)
    PaintPapers.A5 -> pageSizeLabel(PageSize.A5)
    PaintPapers.A3 -> stringResource(R.string.paint_paper_a3)
    PaintPapers.A6 -> stringResource(R.string.paint_paper_a6)
    PaintPapers.B4 -> stringResource(R.string.paint_paper_b4)
    PaintPapers.B5 -> stringResource(R.string.paint_paper_b5)
    PaintPapers.LETTER -> pageSizeLabel(PageSize.LETTER)
    PaintPapers.LEGAL -> pageSizeLabel(PageSize.LEGAL)
    PaintPapers.TABLOID -> stringResource(R.string.paint_paper_tabloid)
    PaintPapers.EXECUTIVE -> stringResource(R.string.paint_paper_executive)
    PaintPapers.POSTCARD -> stringResource(R.string.paint_paper_postcard)
    PaintPapers.SLIDE_16_9 -> pageSizeLabel(PageSize.SLIDE_16_9)
    PaintPapers.SLIDE_4_3 -> pageSizeLabel(PageSize.SLIDE_4_3)
    PaintPapers.SAMSUNG_NOTES -> pageSizeLabel(PageSize.SAMSUNG_NOTES)
    PaintPapers.PHOTO_4X6 -> stringResource(R.string.paint_paper_photo)
    PaintPapers.PAPER -> stringResource(R.string.paint_paper_paper)
    PaintPapers.COMIC -> stringResource(R.string.paint_paper_comic)
    PaintPapers.CUSTOM -> stringResource(R.string.page_size_custom)
    else -> id
}

@Composable
private fun paintReferenceLabel(id: String): String = when (id) {
    PaintReferences.NONE -> stringResource(R.string.paint_reference_none)
    PaintReferences.GRID -> stringResource(R.string.paint_reference_grid)
    PaintReferences.DOTS -> stringResource(R.string.paint_reference_dots)
    PaintReferences.GRAPH -> stringResource(R.string.paint_reference_graph)
    PaintReferences.TRIANGLES -> stringResource(R.string.paint_reference_triangles)
    PaintReferences.HEXAGONS -> stringResource(R.string.paint_reference_hexagons)
    PaintReferences.DIAMOND -> stringResource(R.string.paint_reference_diamond)
    PaintReferences.ISOMETRIC -> stringResource(R.string.paint_reference_isometric)
    PaintReferences.ISOMETRIC_DOTS -> stringResource(R.string.paint_reference_isometric_dots)
    PaintReferences.PERSPECTIVE_1 -> stringResource(R.string.paint_reference_perspective1)
    PaintReferences.PERSPECTIVE_2 -> stringResource(R.string.paint_reference_perspective2)
    PaintReferences.PERSPECTIVE_3 -> stringResource(R.string.paint_reference_perspective3)
    PaintReferences.POLAR -> stringResource(R.string.paint_reference_polar)
    PaintReferences.GOLDEN_RATIO -> stringResource(R.string.paint_reference_golden)
    PaintReferences.GOLDEN_SPIRAL -> stringResource(R.string.paint_reference_spiral)
    PaintReferences.SEMILOG -> stringResource(R.string.paint_reference_semilog)
    PaintReferences.LOGLOG -> stringResource(R.string.paint_reference_loglog)
    PaintReferences.THIRDS -> stringResource(R.string.paint_reference_thirds)
    else -> id
}

@Composable
private fun paintPaperDimsLabel(id: String, orientation: Orientation, screen: Pair<Int, Int>): String {
    if (id == PaintPapers.CUSTOM) return ""
    val preset = PaintPapers.preset(id)
    if (preset?.unit == PaintPaperUnit.MILLIMETRES) {
        val (a, b) = PaintPapers.millimetres(id, orientation) ?: return ""
        return stringResource(
            R.string.page_size_mm,
            paintMmText(a.roundToInt().toDouble()),
            paintMmText(b.roundToInt().toDouble()),
        )
    }
    val (w, h) = PaintPapers.pixels(id, orientation, screen)
    return stringResource(R.string.paint_size_px, w, h)
}

/** Draws one reference preset onto a paper sheet with Compose's canvas; used only in the creation preview. */
@Composable
internal fun ReferenceSheet(
    id: String,
    modifier: Modifier,
    ink: Rgba = Rgba(56, 104, 148, 255),
    accent: Rgba = Rgba(190, 70, 70, 255),
    paper: Color = Color.White,
) {
    val inkColor = ink.toComposeColor()
    val accentColor = accent.toComposeColor()
    ComposeCanvas(modifier.background(paper)) {
        val geo = PaintReferences.geometry(id, size.width, size.height)
        if (geo.isEmpty) return@ComposeCanvas
        val u = minOf(size.width, size.height).coerceAtLeast(1f)
        val thin = (u / 210f).coerceIn(1f, 2.6f)
        fun color(weight: RefWeight) = when (weight) {
            RefWeight.THIN -> inkColor.copy(alpha = 0.36f)
            RefWeight.STRONG -> inkColor.copy(alpha = 0.62f)
            RefWeight.ACCENT -> accentColor.copy(alpha = 0.78f)
        }
        fun width(weight: RefWeight) = when (weight) {
            RefWeight.THIN -> thin
            RefWeight.STRONG -> thin * 1.45f
            RefWeight.ACCENT -> thin * 1.9f
        }
        clipRect {
            for (l in geo.lines) {
                drawLine(color(l.weight), Offset(l.x1, l.y1), Offset(l.x2, l.y2), strokeWidth = width(l.weight))
            }
            for (c in geo.circles) {
                drawCircle(color(c.weight), c.r, Offset(c.cx, c.cy), style = Stroke(width(c.weight)))
            }
            for (d in geo.dots) {
                drawCircle(color(d.weight), d.r, Offset(d.cx, d.cy))
            }
            for (p in geo.polylines) {
                if (p.points.size < 4) continue
                val path = Path()
                var i = 0
                while (i + 1 < p.points.size) {
                    if (i == 0) path.moveTo(p.points[i], p.points[i + 1])
                    else path.lineTo(p.points[i], p.points[i + 1])
                    i += 2
                }
                if (p.closed) path.close()
                drawPath(
                    path, color(p.weight),
                    style = Stroke(width(p.weight), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

@Composable
private fun PaintMmField(value: String, label: String, range: ClosedFloatingPointRange<Double>, onChange: (String) -> Unit) {
    val palette = LocalPalette.current
    val panel = panelColors()
    val text = palette.text.toComposeColor()
    val accent = palette.accent.toComposeColor()
    val ok = value.toDoubleOrNull()?.let { it in range } == true
    var focused by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.medium
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = text, fontSize = 14.sp, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(accent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { }),
        modifier = Modifier
            .width(72.dp)
            .height(40.dp)
            .semantics { contentDescription = label }
            .onFocusChanged { focused = it.isFocused }
            .background(panel.card, shape)
            .then(
                when {
                    !ok -> Modifier.border(1.dp, palette.danger.toComposeColor(), shape)
                    focused -> Modifier.border(2.dp, accent, shape)
                    else -> Modifier
                },
            )
            .padding(vertical = 10.dp),
    )
}

/**
 * Full-screen New Painting setup, matching New note's creation screen without a cover: a single
 * paper preview, a broad paper size/shape list (note sizes plus ProCraft presets and more), a
 * Portrait/Landscape switch, and the drawing-reference gallery. References are on-screen guides
 * only; they are never baked into the painting or exported.
 */
@Composable
internal fun NewPaintingScreen(
    editor: Editor,
    folderName: String,
    initialName: String,
    error: String?,
    busy: Boolean,
    onCreate: (String, Editor.NewPaintingSetup) -> Unit,
    onClose: () -> Unit,
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        MatchActivityWindow()
        val context = LocalContext.current
        val palette = LocalPalette.current
        val panel = panelColors()
        val text = palette.text.toComposeColor()
        val dim = palette.textDim.toComposeColor()
        val accent = palette.accent.toComposeColor()
        val border = palette.border.toComposeColor()
        val selFg = palette.selectionForeground.toComposeColor()
        val prefs = editor.preferences
        val screen = remember { screenPaintSize(context) }
        val focusManager = LocalFocusManager.current

        var name by remember { mutableStateOf(TextFieldValue(initialName, TextRange(initialName.length))) }
        var size by remember { mutableStateOf(PaintPapers.fromPageSize(prefs.defaultPageSize)) }
        var orientation by remember { mutableStateOf(prefs.defaultPageOrientation) }
        var customW by remember { mutableStateOf(paintMmText(prefs.customPageWidthMm)) }
        var customH by remember { mutableStateOf(paintMmText(prefs.customPageHeightMm)) }
        var reference by remember { mutableStateOf(PaintReferences.NONE) }

        val custom = size == PaintPapers.CUSTOM
        val range = PaintPapers.CUSTOM_MIN_MM..PaintPapers.CUSTOM_MAX_MM
        val cw = customW.toDoubleOrNull()?.takeIf { it in range }
        val ch = customH.toDoubleOrNull()?.takeIf { it in range }
        val customPortrait = (cw ?: prefs.customPageWidthMm) <= (ch ?: prefs.customPageHeightMm)
        val portrait = if (custom) customPortrait else orientation == Orientation.PORTRAIT
        val sizeOk = !custom || (cw != null && ch != null)
        val canCreate = !busy && sizeOk
        val previewWmm = cw ?: prefs.customPageWidthMm
        val previewHmm = ch ?: prefs.customPageHeightMm
        val previewPx = if (custom) {
            PaintPapers.pixels(PaintPapers.CUSTOM, orientation, screen, previewWmm, previewHmm)
        } else {
            PaintPapers.pixels(size, orientation, screen)
        }
        val aspect = (previewPx.second.toFloat() / previewPx.first.toFloat().coerceAtLeast(1f)).coerceIn(0.45f, 2.2f)

        fun setOrientation(o: Orientation) {
            if (custom && (o == Orientation.PORTRAIT) != customPortrait) {
                val w = customW
                customW = customH
                customH = w
            }
            orientation = o
        }

        fun create() {
            if (!canCreate) return
            val (w, h) = if (custom) {
                PaintPapers.pixels(PaintPapers.CUSTOM, orientation, screen, cw ?: prefs.customPageWidthMm, ch ?: prefs.customPageHeightMm)
            } else {
                PaintPapers.pixels(size, orientation, screen)
            }
            onCreate(name.text, Editor.NewPaintingSetup(w, h, reference))
        }

        @Composable
        fun SizeRow() {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box {
                        var open by remember { mutableStateOf(false) }
                        Row(
                            Modifier
                                .height(40.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(panel.card)
                                .clickable(role = Role.DropdownList) { open = true }
                                .padding(start = 14.dp, end = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(paintPaperLabel(size), color = text, fontSize = 14.sp, maxLines = 1)
                            if (!custom) {
                                Text(
                                    paintPaperDimsLabel(size, orientation, screen),
                                    color = dim, fontSize = 12.sp, maxLines = 1,
                                )
                            }
                            Icon(XnotesIcons.chevronDown, null, tint = dim, modifier = Modifier.size(16.dp))
                        }
                        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            for (id in PaintPapers.ORDER) {
                                val dims = paintPaperDimsLabel(id, orientation, screen)
                                ChoiceMenuItem(id == size, onClick = {
                                    if (id == PaintPapers.CUSTOM && !custom) {
                                        val (curW, curH) = PaintPapers.pixels(size, orientation, screen)
                                        customW = paintMmText(PageSize.pxToMm(curW.toDouble(), PAINT_DPI))
                                        customH = paintMmText(PageSize.pxToMm(curH.toDouble(), PAINT_DPI))
                                    }
                                    size = id
                                    open = false
                                }) { fg ->
                                    Row(Modifier.widthIn(min = 250.dp)) {
                                        Text(paintPaperLabel(id), color = fg, maxLines = 1, modifier = Modifier.weight(1f))
                                        if (dims.isNotEmpty()) {
                                            Spacer(Modifier.width(10.dp))
                                            Text(dims, color = if (id == size) fg else dim, fontSize = 12.sp, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Box(Modifier.width(88.dp)) {
                        PanelSegmented(2, if (portrait) 0 else 1, {
                            setOrientation(if (it == 0) Orientation.PORTRAIT else Orientation.LANDSCAPE)
                        }, height = 34.dp, sunken = false) { i, on ->
                            val desc = stringResource(if (i == 0) R.string.orientation_portrait else R.string.orientation_landscape)
                            Box(
                                Modifier
                                    .size(if (i == 0) 11.dp else 15.dp, if (i == 0) 15.dp else 11.dp)
                                    .semantics { contentDescription = desc }
                                    .border(1.6.dp, if (on) selFg else dim, RoundedCornerShape(2.dp)),
                            )
                        }
                    }
                }
                if (custom) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PaintMmField(customW, stringResource(R.string.width_mm), range) { customW = it }
                        Text("×", color = dim, fontSize = 13.sp)
                        PaintMmField(customH, stringResource(R.string.height_mm), range) { customH = it }
                        Text("mm", color = dim, fontSize = 13.sp)
                    }
                }
                if (custom && (cw == null || ch == null)) {
                    Text(
                        stringResource(R.string.custom_size_range, paintMmText(range.start), paintMmText(range.endInclusive)),
                        color = palette.danger.toComposeColor(), fontSize = 12.sp,
                    )
                }
            }
        }

        @Composable
        fun PreviewSheet(maxW: Dp, maxH: Dp) {
            var w = maxW
            var h = w * aspect
            if (h > maxH) {
                h = maxH
                w = maxH / aspect
            }
            val edge = palette.paperBorder.toComposeColor().copy(alpha = 0.7f)
            Box(
                Modifier.size(w, h)
                    .clip(RoundedCornerShape(4.dp))
                    .border(1.dp, edge, RoundedCornerShape(4.dp)),
            ) {
                ReferenceSheet(reference, Modifier.fillMaxSize())
            }
        }

        @Composable
        fun ReferenceTile(id: String, selected: Boolean, onClick: () -> Unit) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.extraSmall)
                    .clickable(role = Role.Button, onClick = onClick),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.fillMaxWidth()
                        .border(2.dp, if (selected) accent else Color.Transparent, RoundedCornerShape(7.dp))
                        .padding(5.dp),
                ) {
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(1f / aspect)
                            .clip(RoundedCornerShape(3.dp))
                            .border(1.dp, border, RoundedCornerShape(3.dp)),
                    ) {
                        ReferenceSheet(id, Modifier.fillMaxSize())
                    }
                }
                Spacer(Modifier.size(4.dp))
                Text(
                    paintReferenceLabel(id),
                    color = if (selected) accent else dim,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Surface(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars),
            color = panel.sheet,
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= 720.dp
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().height(PAINT_TOP_BAR).padding(start = if (wide) 16.dp else 12.dp, end = if (wide) PAINT_GUTTER else 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (wide) 16.dp else 10.dp),
                    ) {
                        RoundButton(XnotesIcons.prev, stringResource(R.string.close_new_note), 40.dp, onClick = onClose)
                        Column(Modifier.weight(1f)) {
                            if (folderName.isNotEmpty()) {
                                Text(
                                    stringResource(R.string.new_painting_in, folderName),
                                    color = dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            val nameStyle = TextStyle(color = text, fontSize = if (wide) 22.sp else 18.sp)
                            BasicTextField(
                                value = name,
                                onValueChange = { name = it },
                                singleLine = true,
                                textStyle = nameStyle,
                                cursorBrush = SolidColor(accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                                decorationBox = { field ->
                                    Box {
                                        if (name.text.isEmpty()) {
                                            Text(initialName, style = nameStyle.copy(color = dim.copy(alpha = 0.5f)), maxLines = 1)
                                        }
                                        field()
                                    }
                                },
                                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(vertical = 4.dp),
                            )
                            if (error != null) {
                                Text(error, color = palette.danger.toComposeColor(), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                        Button(
                            onClick = { create() },
                            shape = MaterialTheme.shapes.medium,
                            enabled = canCreate,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent,
                                contentColor = palette.onAccent.toComposeColor(),
                            ),
                        ) {
                            if (busy) {
                                CircularProgressIndicator(Modifier.size(18.dp), color = palette.onAccent.toComposeColor(), strokeWidth = 2.dp)
                            } else {
                                Icon(XnotesIcons.check, null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.create), fontWeight = FontWeight.Medium)
                        }
                    }
                    if (wide) {
                        Row(
                            Modifier.weight(1f).fillMaxWidth().padding(horizontal = PAINT_GUTTER),
                            horizontalArrangement = Arrangement.spacedBy(PAINT_GUTTER),
                        ) {
                            Column(
                                Modifier.width(PAINT_NOTE_W).fillMaxHeight().verticalScroll(rememberScrollState())
                                    .padding(top = 24.dp, bottom = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                PreviewSheet(220.dp, 300.dp)
                                SizeRow()
                                Text(
                                    stringResource(R.string.paint_reference_hint),
                                    color = dim, fontSize = 12.sp, lineHeight = 17.sp,
                                    textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp),
                                )
                            }
                            Column(Modifier.weight(1f).fillMaxHeight()) {
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 24.dp, start = 4.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(XnotesIcons.eye, null, tint = accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        stringResource(R.string.paint_reference_section),
                                        color = text, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        paintReferenceLabel(reference),
                                        color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(108.dp),
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(top = 14.dp, bottom = 40.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    items(PaintReferences.PRESETS, key = { it }) { id ->
                                        ReferenceTile(id, reference == id) { reference = id }
                                    }
                                }
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(100.dp),
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Column(
                                    Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    PreviewSheet(130.dp, 190.dp)
                                    SizeRow()
                                    Text(
                                        stringResource(R.string.paint_reference_hint),
                                        color = dim, fontSize = 12.sp, lineHeight = 17.sp,
                                        textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 8.dp),
                                    )
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(XnotesIcons.eye, null, tint = accent, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            stringResource(R.string.paint_reference_section),
                                            color = text, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            paintReferenceLabel(reference),
                                            color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            items(PaintReferences.PRESETS, key = { it }) { id ->
                                ReferenceTile(id, reference == id) { reference = id }
                            }
                        }
                    }
                }
            }
        }
    }
}
