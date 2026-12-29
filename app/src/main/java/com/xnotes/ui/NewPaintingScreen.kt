package com.xnotes.ui

import android.content.Context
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
import androidx.compose.runtime.CompositionLocalProvider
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
import com.xnotes.core.model.PaintItem
import com.xnotes.core.model.PaintPaperPreset
import com.xnotes.core.model.PaintPaperUnit
import com.xnotes.core.model.PaintPapers
import com.xnotes.core.model.PaintProfileSpace
import com.xnotes.core.model.PaintProfiles
import com.xnotes.core.model.Rgba
import com.xnotes.paint.PaintReferences
import com.xnotes.settings.SwatchRole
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

private fun paintNumText(v: Double): String {
    if (!v.isFinite()) return ""
    if (v == Math.floor(v)) return v.toInt().toString()
    return String.format(java.util.Locale.ROOT, "%.2f", v).trimEnd('0').trimEnd('.')
}

@Composable
private fun paintUnitLabel(unit: PaintPaperUnit): String = when (unit) {
    PaintPaperUnit.MILLIMETRES -> stringResource(R.string.paint_unit_mm)
    PaintPaperUnit.CENTIMETRES -> stringResource(R.string.paint_unit_cm)
    PaintPaperUnit.INCHES -> stringResource(R.string.paint_unit_in)
    PaintPaperUnit.PIXELS -> stringResource(R.string.paint_unit_px)
}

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
private fun paintPaperDimsLabel(id: String, orientation: Orientation, screen: Pair<Int, Int>, dpi: Int): String {
    if (id == PaintPapers.CUSTOM) return ""
    val unit = PaintPapers.preset(id)?.unit
    if (unit != null && unit != PaintPaperUnit.PIXELS) {
        val (a, b) = PaintPapers.millimetres(id, orientation) ?: return ""
        return stringResource(
            R.string.page_size_mm,
            paintMmText(a.roundToInt().toDouble()),
            paintMmText(b.roundToInt().toDouble()),
        )
    }
    val (w, h) = PaintPapers.pixels(id, orientation, screen, dpi = dpi)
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
    checker: Boolean = false,
) {
    val inkColor = ink.toComposeColor()
    val accentColor = accent.toComposeColor()
    ComposeCanvas(modifier) {
        if (checker) {
            val cell = 12f
            var y = 0f
            var row = 0
            while (y < size.height) {
                var x = if ((row and 1) == 0) 0f else cell
                var col = 0
                while (x < size.width) {
                    drawRect(if (((row + col) and 1) == 0) Color(0xFFF5F5F5) else Color(0xFFE1E1E1), Offset(x, y), androidx.compose.ui.geometry.Size(minOf(cell, size.width - x), minOf(cell, size.height - y)))
                    x += cell
                    col++
                }
                y += cell
                row++
            }
        } else {
            drawRect(paper)
        }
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
private fun PaintNumberField(value: String, label: String, ok: Boolean, onChange: (String) -> Unit) {
    val palette = LocalPalette.current
    val panel = panelColors()
    val text = palette.text.toComposeColor()
    val accent = palette.accent.toComposeColor()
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
            .width(76.dp)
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
        val paintPrefs = remember { context.getSharedPreferences("paint_tools", Context.MODE_PRIVATE) }
        val screen = remember { screenPaintSize(context) }
        val focusManager = LocalFocusManager.current

        var name by remember { mutableStateOf(TextFieldValue(initialName, TextRange(initialName.length))) }
        var size by remember { mutableStateOf(PaintPapers.fromPageSize(prefs.defaultPageSize)) }
        var orientation by remember { mutableStateOf(prefs.defaultPageOrientation) }
        var customW by remember { mutableStateOf(paintPrefs.getString("new_width", null) ?: paintMmText(prefs.customPageWidthMm)) }
        var customH by remember { mutableStateOf(paintPrefs.getString("new_height", null) ?: paintMmText(prefs.customPageHeightMm)) }
        var customUnit by remember {
            mutableStateOf(paintPrefs.getString("new_unit", null)?.let(PaintPaperUnit::fromId) ?: PaintPaperUnit.MILLIMETRES)
        }
        var dpiText by remember { mutableStateOf(paintPrefs.getInt("new_dpi", PaintPapers.DPI).toString()) }
        var colorProfileId by remember { mutableStateOf(PaintProfiles.normalizedId(paintPrefs.getString("new_profile", null))) }
        var profileSpace by remember { mutableStateOf(PaintProfiles.profile(colorProfileId).space) }
        var background by remember { mutableStateOf(Rgba(255, 255, 255, 255)) }
        var backgroundHidden by remember { mutableStateOf(false) }
        var reference by remember { mutableStateOf(PaintReferences.NONE) }

        val custom = size == PaintPapers.CUSTOM
        val dpi = dpiText.trim().toIntOrNull()?.takeIf { it in PaintPapers.MIN_DPI..PaintPapers.MAX_DPI }
        val dpiOk = dpi != null
        val effectiveDpi = dpi ?: PaintPapers.DPI
        val cw = customW.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
        val ch = customH.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
        val customSizeOk = !custom || PaintPapers.isCustomSizeValid(cw, ch, customUnit, effectiveDpi)
        val customPortrait = (cw ?: 1.0) <= (ch ?: 1.0)
        val portrait = if (custom) customPortrait else orientation == Orientation.PORTRAIT
        val canCreate = !busy && dpiOk && customSizeOk
        val previewPx = if (custom) {
            PaintPapers.pixels(PaintPapers.CUSTOM, orientation, screen, cw ?: 100.0, ch ?: 100.0, effectiveDpi, customUnit)
        } else {
            PaintPapers.pixels(size, orientation, screen, dpi = effectiveDpi)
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

        fun switchCustomUnit(to: PaintPaperUnit) {
            if (to == customUnit) return
            cw?.let { customW = paintNumText(PaintPapers.convertUnit(it, customUnit, to, effectiveDpi)) }
            ch?.let { customH = paintNumText(PaintPapers.convertUnit(it, customUnit, to, effectiveDpi)) }
            customUnit = to
        }

        fun create() {
            if (!canCreate) return
            val useDpi = dpi ?: return
            val (w, h) = if (custom) {
                PaintPapers.pixels(PaintPapers.CUSTOM, orientation, screen, cw ?: 1.0, ch ?: 1.0, useDpi, customUnit)
            } else {
                PaintPapers.pixels(size, orientation, screen, dpi = useDpi)
            }
            paintPrefs.edit()
                .putInt("new_dpi", useDpi)
                .putString("new_profile", colorProfileId)
                .putString("new_unit", customUnit.id)
                .putString("new_width", customW)
                .putString("new_height", customH)
                .apply()
            onCreate(
                name.text,
                Editor.NewPaintingSetup(
                    width = w,
                    height = h,
                    reference = reference,
                    dpi = useDpi,
                    colorProfile = PaintProfiles.normalizedId(colorProfileId),
                    backgroundColor = background,
                    backgroundHidden = backgroundHidden,
                ),
            )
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
                                    paintPaperDimsLabel(size, orientation, screen, effectiveDpi),
                                    color = dim, fontSize = 12.sp, maxLines = 1,
                                )
                            }
                            Icon(XnotesIcons.chevronDown, null, tint = dim, modifier = Modifier.size(16.dp))
                        }
                        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            for (id in PaintPapers.ORDER) {
                                val dims = paintPaperDimsLabel(id, orientation, screen, effectiveDpi)
                                ChoiceMenuItem(id == size, onClick = {
                                    if (id == PaintPapers.CUSTOM && !custom) {
                                        val (curW, curH) = PaintPapers.pixels(size, orientation, screen, dpi = effectiveDpi)
                                        val isPx = PaintPapers.preset(size)?.unit == PaintPaperUnit.PIXELS
                                        if (isPx) {
                                            customUnit = PaintPaperUnit.PIXELS
                                            customW = curW.toString()
                                            customH = curH.toString()
                                        } else {
                                            customUnit = PaintPaperUnit.MILLIMETRES
                                            customW = paintNumText(PaintPaperUnit.MILLIMETRES.fromPixels(curW.toDouble(), effectiveDpi))
                                            customH = paintNumText(PaintPaperUnit.MILLIMETRES.fromPixels(curH.toDouble(), effectiveDpi))
                                        }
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
                        PaintNumberField(customW, stringResource(R.string.paint_width, paintUnitLabel(customUnit)), cw != null) { customW = it }
                        Text("×", color = dim, fontSize = 13.sp)
                        PaintNumberField(customH, stringResource(R.string.paint_height, paintUnitLabel(customUnit)), ch != null) { customH = it }
                        Text(paintUnitLabel(customUnit), color = dim, fontSize = 13.sp)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.widthIn(max = 312.dp),
                    ) {
                        for (unit in PaintPaperUnit.entries) {
                            ModeChip(paintUnitLabel(unit), selected = customUnit == unit) { switchCustomUnit(unit) }
                        }
                    }
                    if (!customSizeOk) {
                        Text(
                            stringResource(R.string.paint_custom_size_px_range, PaintItem.MAX_SIDE),
                            color = palette.danger.toComposeColor(), fontSize = 12.sp,
                            textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    } else {
                        Text(
                            stringResource(R.string.paint_size_px, previewPx.first, previewPx.second),
                            color = dim, fontSize = 12.sp,
                        )
                    }
                }
            }
        }

        @Composable
        fun CanvasSettings() {
            Column(
                Modifier.widthIn(max = 312.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.paint_dpi), color = text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    PaintNumberField(
                        value = dpiText,
                        label = stringResource(R.string.paint_dpi),
                        ok = dpiOk,
                        onChange = { dpiText = it.filter { c -> c.isDigit() }.take(4) },
                    )
                    Text(stringResource(R.string.paint_dpi_unit), color = dim, fontSize = 12.sp)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (presetDpi in listOf(72, 150, 300, 600)) {
                        ModeChip(presetDpi.toString(), selected = dpiText.trim() == presetDpi.toString()) { dpiText = presetDpi.toString() }
                    }
                }
                if (!dpiOk) {
                    Text(
                        stringResource(R.string.paint_dpi_range, PaintPapers.MIN_DPI, PaintPapers.MAX_DPI),
                        color = palette.danger.toComposeColor(), fontSize = 12.sp,
                    )
                } else if (!custom) {
                    Text(
                        stringResource(R.string.paint_size_px, previewPx.first, previewPx.second),
                        color = dim, fontSize = 12.sp,
                    )
                }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.paint_color_profile),
                            color = text, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Box(Modifier.width(128.dp)) {
                            PanelSegmented(
                                options = listOf(stringResource(R.string.paint_profile_rgb), stringResource(R.string.paint_profile_cmyk)),
                                selected = if (profileSpace == PaintProfileSpace.CMYK) 1 else 0,
                                onSelect = { index ->
                                    val space = if (index == 1) PaintProfileSpace.CMYK else PaintProfileSpace.RGB
                                    profileSpace = space
                                    if (PaintProfiles.profile(colorProfileId).space != space) {
                                        colorProfileId = PaintProfiles.defaultForSpace(space).id
                                    }
                                },
                                height = 30.dp,
                                sunken = false,
                            )
                        }
                    }
                    Box(Modifier.fillMaxWidth()) {
                        var open by remember { mutableStateOf(false) }
                        val currentProfile = PaintProfiles.profile(colorProfileId)
                        Row(
                            Modifier.fillMaxWidth().height(38.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(panel.card)
                                .clickable(role = Role.DropdownList) { open = true }
                                .padding(start = 12.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                currentProfile.name,
                                color = text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(XnotesIcons.chevronDown, null, tint = dim, modifier = Modifier.size(16.dp))
                        }
                        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            for (p in PaintProfiles.forSpace(profileSpace)) {
                                ChoiceMenuItem(p.id == colorProfileId, onClick = { colorProfileId = p.id; open = false }) { fg ->
                                    Text(p.name, color = fg, fontSize = 13.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
                PanelCard(padding = PaddingValues(start = 8.dp, top = 4.dp, end = 8.dp, bottom = 8.dp)) {
                    PanelSwitch(stringResource(R.string.paint_background_show), !backgroundHidden) { backgroundHidden = !it }
                    if (!backgroundHidden) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(start = 8.dp, top = 2.dp),
                        ) {
                            CompositionLocalProvider(LocalEyedropper provides false) {
                                SwatchCircles(editor, SwatchRole.PAPER, background) { background = it }
                            }
                        }
                    }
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
                ReferenceSheet(
                    reference, Modifier.fillMaxSize(),
                    paper = background.toComposeColor(), checker = backgroundHidden,
                )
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
                        ReferenceSheet(
                            id, Modifier.fillMaxSize(),
                            paper = background.toComposeColor(), checker = backgroundHidden,
                        )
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
                                CanvasSettings()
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
                                    CanvasSettings()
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
