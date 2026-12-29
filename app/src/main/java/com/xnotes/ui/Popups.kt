package com.xnotes.ui

import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.hrm.latex.renderer.Latex
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.latex.renderer.model.LatexTheme
import com.xnotes.core.shapes.ShapePreset
import com.xnotes.core.shapes.ShapePresets
import com.xnotes.ui.glass.glass
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties
import com.xnotes.R
import com.xnotes.canvas.PdfColorFilter
import com.xnotes.canvas.ViewOverrides
import com.xnotes.canvas.ViewSettings
import com.xnotes.canvas.ViewingMode
import com.xnotes.core.model.FunctionSpec
import com.xnotes.core.model.Orientation
import com.xnotes.core.model.PageEdge
import com.xnotes.core.model.PageMargins
import com.xnotes.core.model.PageSize
import com.xnotes.core.model.PageSizeChoice
import com.xnotes.core.model.PagePattern
import com.xnotes.core.model.PageTemplates
import com.xnotes.core.model.PageStyle
import com.xnotes.core.model.TapeMode
import com.xnotes.core.model.TapePattern
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.TemplateMemory
import com.xnotes.core.model.TemplateSettings
import com.xnotes.core.pal.FontFace
import com.xnotes.core.tools.EraseMode
import com.xnotes.core.tools.MarkupMode
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import com.xnotes.core.tools.SelectKind
import com.xnotes.core.tools.ShapeConfig
import com.xnotes.core.shapes.ShapeKind
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolConfig
import com.xnotes.core.tools.ToolConversions
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.platform.FontCatalog
import com.xnotes.platform.TemplateLibrary
import com.xnotes.settings.Preferences
import com.xnotes.settings.SwatchRole
import com.xnotes.settings.ZOOM_MATCH_TOLERANCE
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A stroke tool's menu, in three cards: the stroke itself (preview, colour, width and the
 * highlighter's or dashed pen's controls), how it answers the hand (pressure, signature control
 * and stabilization) and how it sits on the page (neon, inverse, scale and shape snapping).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolConfigPopup(editor: ToolPopupHost, tool: Tool, onDismiss: () -> Unit) {
    val base = remember(tool) { editor.toolConfig(tool) }
    var pressure by remember(tool) { mutableStateOf(base.pressureEnabled) }
    var sensitivity by remember(tool) { mutableStateOf(ToolConversions.minFactorToSensitivity(base.pressureMinFactor).toFloat()) }
    var multiplier by remember(tool) { mutableStateOf(ToolConversions.directionStrengthToMultiplier(base.directionStrength).toFloat()) }
    var speed by remember(tool) { mutableStateOf(ToolConversions.strengthToSpeed(base.speedStrength).toFloat()) }
    var smoothing by remember(tool) { mutableStateOf(ToolConversions.blurToSmoothing(base.speedSmoothing).toFloat()) }
    var topSpeed by remember(tool) { mutableStateOf(ToolConversions.dpPerMsToTopSpeed(base.speedTop).toFloat()) }
    var taperTip by remember(tool) { mutableStateOf((base.taperMinFactor * 100).toFloat()) }
    var width by remember(tool) { mutableStateOf(ToolConversions.snapWidth(tool, base.baseWidth).toFloat()) }
    var wide by remember(tool) { mutableStateOf(base.expandRange || ToolConversions.needsExpandedRange(tool, base.baseWidth)) }
    var glow by remember(tool) { mutableStateOf(base.neon) }
    var glowIntensity by remember(tool) { mutableStateOf(ToolConversions.neonStrengthToIntensity(base.neonStrength).toFloat()) }
    var dashLen by remember(tool) { mutableStateOf(base.dashLength.toFloat()) }
    var gapLen by remember(tool) { mutableStateOf(base.dashGap.toFloat()) }
    var straight by remember(tool) { mutableStateOf(base.straightLine) }
    var scale by remember(tool) { mutableStateOf(base.scale) }
    var intensity by remember(tool) { mutableStateOf(ToolConversions.highlighterAlphaToIntensity(base.highlighterAlpha).toFloat()) }
    var inverse by remember(tool) { mutableStateOf(base.highlighterInverse) }
    var squareTip by remember(tool) { mutableStateOf(base.highlighterSquareTip) }
    var behind by remember(tool) { mutableStateOf(base.highlighterBehind) }
    var faded by remember(tool) { mutableStateOf(base.opacityEnabled) }
    var opacity by remember(tool) { mutableStateOf(ToolConversions.opacityToPercent(base.opacity).toFloat()) }
    var colorOverride by remember(tool) { mutableStateOf(base.colorOverride) }
    var snapShapes by remember(tool) { mutableStateOf(editor.snapHeldToShapes) }
    var circle by remember(tool) { mutableStateOf(editor.toolConfig(Tool.LASSO).circleLasso) }
    var steady by remember(tool) { mutableStateOf(base.stabilize) }
    var steadyStrength by remember(tool) { mutableStateOf(ToolConversions.trailToStrength(base.stabilizeTrail).toFloat()) }
    var crossover by remember(tool) { mutableStateOf(ToolConversions.dpPerSToCrossover(base.stabilizeCrossover).toFloat()) }

    fun current(): ToolConfig {
        val m = ToolConversions.sensitivityToMinFactor(sensitivity.toDouble())
        val ds = if (tool == Tool.CALLIGRAPHY) ToolConversions.multiplierToDirectionStrength(multiplier.toDouble()) else 0.0
        val sp = if (tool == Tool.SPEED) ToolConversions.speedToStrength(speed.toDouble()) else 0.0
        val blur = if (tool == Tool.SPEED) ToolConversions.smoothingToBlur(smoothing.toDouble()) else base.speedSmoothing
        val top = if (tool == Tool.SPEED) ToolConversions.topSpeedToDpPerMs(topSpeed.toDouble()) else base.speedTop
        val tmf = if (tool == Tool.TAPER) taperTip.toDouble() / 100.0 else base.taperMinFactor
        val ha = if (tool == Tool.HIGHLIGHTER) ToolConversions.intensityToHighlighterAlpha(intensity.toDouble()) else base.highlighterAlpha
        val op = if (tool != Tool.HIGHLIGHTER) ToolConversions.percentToOpacity(opacity.toDouble()) else base.opacity
        return base.copy(
            baseWidth = ToolConversions.snapWidth(tool, width.toDouble(), expanded = wide),
            pressureEnabled = pressure,
            pressureMinFactor = m,
            directionStrength = ds,
            speedStrength = sp,
            speedSmoothing = blur,
            speedTop = top,
            taperMinFactor = tmf,
            neon = glow,
            neonStrength = ToolConversions.intensityToNeonStrength(glowIntensity.toDouble()),
            dashLength = dashLen.toDouble(),
            dashGap = gapLen.toDouble(),
            straightLine = straight,
            scale = scale,
            highlighterAlpha = ha,
            highlighterInverse = inverse,
            highlighterSquareTip = squareTip,
            highlighterBehind = behind,
            colorOverride = colorOverride,
            stabilize = steady,
            stabilizeTrail = ToolConversions.strengthToTrail(steadyStrength.toDouble()),
            stabilizeCrossover = ToolConversions.crossoverToDpPerS(crossover.toDouble()),
            opacityEnabled = faded,
            opacity = op,
            expandRange = wide,
        )
    }

    fun emit() = editor.updateToolConfig(tool, current())

    val active = editor.hostToolbarColors.getOrNull(editor.hostActiveColorIndex)
    val ink = colorOverride ?: active ?: LocalPalette.current.text
    val hasPressure = tool == Tool.PEN || tool == Tool.PENCIL || tool == Tool.CALLIGRAPHY || tool == Tool.SPEED || tool == Tool.TAPER
    // Glow is offered on every stroke tool except the highlighter (translucent) and the
    // dashed pen (it draws a line, not a fillable ribbon, so a halo has nothing to hug).
    val hasGlow = tool.isStroke && tool != Tool.HIGHLIGHTER && tool != Tool.DASHED && tool != Tool.PENCIL
    val range = ToolConversions.widthRange(tool, expanded = wide)
    val followsThickness = editor.hostFollowThickness && tool in editor.hostFollowThicknessTools

    ToolMenu(stringResource(tool.labelRes), onDismiss) {
        // The stroke itself: how it comes out, its colour and its width.
        MenuCard(buildList<MenuGroup> {
            if (tool == Tool.HIGHLIGHTER) add {
                MenuSegmented(
                    listOf(stringResource(R.string.tip_round), stringResource(R.string.tip_square)),
                    if (squareTip) 1 else 0,
                ) { squareTip = it == 1; emit() }
            }
            add {
                StrokePreview(tool, current().copy(rgba = ink), editor, Modifier.padding(start = 10.dp, top = 10.dp, end = 10.dp))
                // "Default" follows the toolbar's active ink colour; a colour picked here pins the tool to it.
                MenuRow(stringResource(R.string.caption_colour)) {
                    ColorOrNone(
                        stringResource(R.string.default_choice),
                        colorOverride,
                        suggested = active ?: LocalPalette.current.text,
                        onChange = { colorOverride = it; emit() },
                    ) { d, p ->
                        ColorPickerPopup(initial = colorOverride ?: active, recents = editor.hostRecentColors, onDismiss = d, onPick = p)
                    }
                }
            }
            add {
                if (followsThickness) {
                    // A tool that follows the toolbar's thickness preset takes no width of its own.
                    MenuRow(stringResource(R.string.caption_thickness)) {
                        Text(stringResource(R.string.thickness_following), color = LocalPalette.current.textDim.toComposeColor(), fontSize = 14.sp, maxLines = 1)
                    }
                } else {
                    MenuSlider(
                        stringResource(R.string.caption_thickness), width,
                        range.start.toFloat()..range.endInclusive.toFloat(), step = ToolConversions.WIDTH_STEP.toFloat(),
                        onType = {
                            val typed = ToolConversions.snapWidth(tool, it.toDouble(), expanded = true)
                            wide = wide || ToolConversions.needsExpandedRange(tool, typed)
                            width = typed.toFloat()
                            emit()
                        },
                    ) { width = it; emit() }
                }
            }
            if (!followsThickness && (tool in Tool.PENS || tool == Tool.HIGHLIGHTER)) add {
                MenuSwitch(stringResource(R.string.expand_range), wide) {
                    wide = it
                    if (!it) width = ToolConversions.narrowWidth(tool, width.toDouble()).toFloat()
                    emit()
                }
            }
            if (tool == Tool.HIGHLIGHTER) add { MenuSlider(stringResource(R.string.caption_intensity), intensity, 10f..100f) { intensity = it; emit() } }
            if (tool == Tool.DASHED) {
                add { MenuSlider(stringResource(R.string.caption_dash), dashLen, 2f..40f) { dashLen = it; emit() } }
                add { MenuSlider(stringResource(R.string.caption_gap), gapLen, 2f..40f) { gapLen = it; emit() } }
            }
        })
        // How it answers the hand.
        MenuCard(buildList<MenuGroup> {
            if (hasPressure) add {
                MenuSwitch(stringResource(R.string.caption_pressure), pressure) { pressure = it; emit() }
                if (pressure) MenuSlider(stringResource(R.string.caption_sensitivity), sensitivity, 0f..100f, child = true) { sensitivity = it; emit() }
            }
            if (tool == Tool.CALLIGRAPHY) add { MenuSlider(stringResource(R.string.caption_multiplier), multiplier, 1f..5f) { multiplier = it; emit() } }
            if (tool == Tool.SPEED) {
                add { MenuSlider(stringResource(R.string.caption_thinning), speed, 0f..100f) { speed = it; emit() } }
                add { MenuSlider(stringResource(R.string.caption_smoothing), smoothing, 0f..100f) { smoothing = it; emit() } }
                add { MenuSlider(stringResource(R.string.caption_top_speed), topSpeed, 0f..100f) { topSpeed = it; emit() } }
            }
            if (tool == Tool.TAPER) add { MenuSlider(stringResource(R.string.caption_tip_width), taperTip, 0f..100f) { taperTip = it; emit() } }
            // A straight-segment lock, for ruling and underlining.
            if (tool == Tool.HIGHLIGHTER) add { MenuSwitch(stringResource(R.string.caption_straight_line), straight) { straight = it; emit() } }
            if (tool == Tool.HIGHLIGHTER) add { MenuSwitch(stringResource(R.string.caption_keep_behind), behind) { behind = it; emit() } }
            // STABILIZATION steadies the path while drawing; a straight line has nothing to steady.
            if (tool.isStroke && !(tool == Tool.HIGHLIGHTER && straight)) add {
                MenuSwitch(stringResource(R.string.caption_stabilization), steady) { steady = it; emit() }
                if (steady) {
                    MenuSlider(stringResource(R.string.caption_strength), steadyStrength, 0f..100f, child = true) { steadyStrength = it; emit() }
                    MenuSlider(stringResource(R.string.caption_crossover), crossover, 0f..100f, child = true) { crossover = it; emit() }
                }
            }
        })
        // How it sits on the page.
        MenuCard(buildList<MenuGroup> {
            // Neon paints at full strength whatever the opacity, so opacity hides under it.
            if (tool.isStroke && tool != Tool.HIGHLIGHTER && !(hasGlow && glow)) add {
                MenuSwitch(stringResource(R.string.caption_opacity), faded) { faded = it; emit() }
                if (faded) {
                    MenuSlider(stringResource(R.string.caption_intensity), opacity, 10f..100f, step = 1f, child = true) {
                        opacity = it
                        emit()
                    }
                }
            }
            if (hasGlow) add {
                MenuSwitch(stringResource(R.string.caption_neon), glow) { glow = it; emit() }
                if (glow) MenuSlider(stringResource(R.string.caption_glow_intensity), glowIntensity, 0f..100f, child = true) { glowIntensity = it; emit() }
            }
            // INVERSE swaps the multiply blend for a screen one, so the marker lightens the
            // page instead of darkening it. A multiply has nothing to darken on a dark page.
            if (tool == Tool.HIGHLIGHTER) add { MenuSwitch(stringResource(R.string.caption_inverse), inverse) { inverse = it; emit() } }
            // SCALE off: ink keeps a constant on-screen thickness whatever zoom you draw at.
            add { MenuSwitch(stringResource(R.string.caption_scale), scale) { scale = it; emit() } }
            // Global dwell shape detection (holding the pen still). Off for the highlighter, which never dwells.
            if (tool.isStroke && tool != Tool.HIGHLIGHTER) add {
                MenuSwitch(stringResource(R.string.caption_snap_to_shapes), snapShapes) { snapShapes = it; editor.snapHeldToShapes = it }
            }
            // A closed pen loop selects what it encircles instead of leaving ink; stored on the lasso.
            if (tool in Tool.PENS) add {
                MenuSwitch(stringResource(R.string.caption_circle_lasso), circle) {
                    circle = it
                    editor.updateToolConfig(Tool.LASSO, editor.toolConfig(Tool.LASSO).copy(circleLasso = it))
                }
            }
        })
    }
}

/**
 * Page-styles popup (spec 10): two tabs, "All Pages" (the document-wide override) and "Current
 * Page", each editing the paper colour and the template. Controls are tri-state: "Default"
 * leaves the field unset so it inherits the level below (page, document, then the global
 * page-colour preference or a built-in default). The All Pages template has no "Default", since
 * nothing sits below it but None. Customize opens the shown template on a page of its own, with
 * its colours and parameters, which belong to that template alone; while the popup is open each
 * level keeps them for every template it showed ([TemplateMemory]), so trying another loses
 * nothing. Like [ToolConfigPopup], the popup holds the edited style locally and pushes each
 * change to the [Editor] (which persists, but never undoes). The All Pages tab also offers making
 * its style the default stamped onto new notes, plus a Reset back to all-Default, which forgets
 * that memory too. Below both tabs sits the note's new page size, which neither tab nor Reset
 * touches.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StylesPopup(editor: Editor, onImportTemplate: () -> Unit = {}, onDismiss: () -> Unit) {
    var tab by remember { mutableStateOf(0) } // 0 = All Pages, 1 = Current Page
    var customizing by remember { mutableStateOf(false) }
    var docStyle by remember { mutableStateOf(editor.documentStyle) }
    var pageStyle by remember { mutableStateOf(editor.currentPageStyle) }
    val style = if (tab == 0) docStyle else pageStyle
    // "Default for new notes" shows once the All Pages style differs from the saved new-note
    // default, and stays for the rest of the popup session (so it doesn't vanish when checked).
    // An all-Default style hides it regardless (e.g. after Reset): there is nothing to save.
    var showNewNoteRow by remember { mutableStateOf(editor.documentStyle != editor.newNoteStyle) }
    // What each level had for the templates it showed during this visit.
    val memory = remember { TemplateMemory() }
    // Both levels are read back: a template picked for All Pages also changes the pages following it.
    fun synced() {
        docStyle = editor.documentStyle
        pageStyle = editor.currentPageStyle
        if (docStyle != editor.newNoteStyle) showNewNoteRow = true
    }
    fun apply(next: PageStyle) {
        if (tab == 0) editor.setDocumentStyle(next) else editor.setCurrentPageStyle(next)
        synced()
    }
    fun pick(key: String?) {
        if (tab == 0) editor.setDocumentTemplate(key ?: PageTemplates.NONE, memory) else editor.setCurrentPageTemplate(key, memory)
        synced()
    }

    // What this level shows with no template of its own: the document's, on the page tab.
    val inherited = if (tab == 0) PageTemplates.NONE else docStyle.template ?: PageTemplates.NONE
    val shownKey = style.template ?: inherited
    val shown = if (shownKey == PageTemplates.NONE) null else editor.templateFor(shownKey)
    // The level below whose settings show through, when it shows the same template.
    val lower = docStyle.takeIf { tab == 1 && (it.template ?: PageTemplates.NONE) == shownKey }
    val look = TemplateLook.of(style, lower, LocalPalette.current.paper, below = if (tab == 1) docStyle else null)
    // A strip tile draws its template as this tab shows it, as last set during this visit, or as it comes.
    fun drawing(e: TemplateLibrary.Entry): TemplateDrawing {
        val kept = if (tab == 0) memory.recall(null, e.key) else editor.currentPage?.let { memory.recall(it, e.key) }
        return TemplateDrawing.inStrip(e, style, shownKey, kept, docStyle.takeIf { tab == 1 }, look.paper, editor.documentDpi)
    }

    DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
        if (customizing && shown != null) {
            TemplateCustomizer(editor, shown, shownKey, tab, style, lower, look, ::apply) { customizing = false }
        } else Column(Modifier.width(286.dp).padding(horizontal = 14.dp, vertical = 8.dp)) {
            PopupTitle(stringResource(R.string.title_styles))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ModeChip(stringResource(R.string.all_pages), tab == 0) { tab = 0 }
                ModeChip(stringResource(R.string.current_page), tab == 1) { tab = 1 }
            }

            Spacer(Modifier.size(12.dp))
            StyleCaption(stringResource(R.string.caption_page_colour))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ModeChip(stringResource(R.string.default_choice), style.pageColor == null) { apply(style.copy(pageColor = null)) }
                SwatchCircles(editor, SwatchRole.PAPER, style.pageColor) { apply(style.copy(pageColor = it)) }
            }

            Spacer(Modifier.size(12.dp))
            StyleCaption(stringResource(R.string.caption_template))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // With nothing below All Pages, an unset template there already means None.
                if (tab == 1) ModeChip(stringResource(R.string.default_choice), style.template == null) { pick(null) }
                val none = style.template == PageTemplates.NONE || (tab == 0 && style.template == null)
                ModeChip(stringResource(R.string.none), none) { pick(PageTemplates.NONE) }
            }
            Spacer(Modifier.size(6.dp))
            val libraryVersion = TemplateLibraryUi.version
            // On the cover, its own tab lists cover designs instead of page templates.
            val coverPage = tab == 1 && editor.currentPageIsCover
            val choices = remember(libraryVersion, tab, coverPage) {
                editor.templateChoices(if (coverPage) com.xnotes.core.template.TemplateKind.COVER else com.xnotes.core.template.TemplateKind.PAGE)
            }
            TemplateStrip(
                entries = choices,
                selected = style.template,
                pageMm = editor.currentPageMm,
                drawing = ::drawing,
                onSelect = { pick(it) },
                onImport = onImportTemplate,
                onRemove = { editor.removeTemplate(it) },
                onKeep = { editor.keepNoteTemplate(it) },
            )
            if (shown != null) {
                Spacer(Modifier.size(6.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        shown.name,
                        color = LocalPalette.current.text.toComposeColor(),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    ModeChip(stringResource(R.string.customize), false) { customizing = true }
                }
            }

            if (tab == 0) {
                Spacer(Modifier.size(8.dp))
                // Color inversion for the whole note: paper, ruling and ink paint inverted,
                // images and PDF pages too when "invert images" is on. Pages inherit it.
                ToggleRow(stringResource(R.string.invert_colors), docStyle.invertColors == true) { on ->
                    apply(docStyle.copy(invertColors = on, invertImages = docStyle.invertImages?.takeIf { on }))
                }
                if (docStyle.invertColors == true) {
                    ToggleRow(stringResource(R.string.invert_images), docStyle.invertImages == true) { on ->
                        apply(docStyle.copy(invertImages = on))
                    }
                }
                if (showNewNoteRow && !docStyle.isEmpty) {
                    // The checkbox's 48dp touch frame insets the drawn box; pull the row back to align it.
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().offset(x = (-14).dp)) {
                        Checkbox(
                            checked = !editor.newNoteStyle.isEmpty && docStyle == editor.newNoteStyle,
                            onCheckedChange = { on ->
                                editor.saveNewNoteStyle(if (on) docStyle else PageStyle())
                            },
                        )
                        Text(
                            stringResource(R.string.default_for_new_notes),
                            color = LocalPalette.current.text.toComposeColor(),
                            fontSize = 12.sp,
                        )
                    }
                    Spacer(Modifier.size(4.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    ModeChip(stringResource(R.string.reset), false) {
                        editor.resetDocumentStyle(memory)
                        synced()
                    }
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = LocalPalette.current.border.toComposeColor())
            NewPageSizeControls(editor)
        }
    }
}

/** The size of pages added to the note: the page before's, a named size turned either way, or Custom's sides. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewPageSizeControls(editor: Editor) {
    var choice by remember { mutableStateOf(editor.newPageSize) }
    fun apply(next: PageSizeChoice?) {
        choice = next
        editor.setNewPageSize(next)
    }

    StyleCaption(stringResource(R.string.caption_new_page_size))
    Spacer(Modifier.size(6.dp))
    // A first pick starts from the Preferences size, so Custom opens on the sides typed there.
    SizeDropdown(choice?.size, stringResource(R.string.same_as_previous)) { size ->
        apply(size?.let { (choice ?: editor.preferences.defaultPageChoice).copy(size = it) })
    }
    val c = choice
    if (c != null) {
        Spacer(Modifier.size(8.dp))
        if (c.size == PageSize.CUSTOM) {
            // The fields keep the callback they were built with, so it reads the choice as it is now.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SideField(stringResource(R.string.width_mm), c.customWidthMm, Modifier.weight(1f)) { mm ->
                    choice?.let { apply(it.copy(customWidthMm = mm)) }
                }
                SideField(stringResource(R.string.height_mm), c.customHeightMm, Modifier.weight(1f)) { mm ->
                    choice?.let { apply(it.copy(customHeightMm = mm)) }                }
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ModeChip(stringResource(R.string.orientation_portrait), c.orientation == Orientation.PORTRAIT) {
                    apply(c.copy(orientation = Orientation.PORTRAIT))
                }
                ModeChip(stringResource(R.string.orientation_landscape), c.orientation == Orientation.LANDSCAPE) {
                    apply(c.copy(orientation = Orientation.LANDSCAPE))
                }
            }
        }
    }
}

/** One side of a custom page in millimetres; only a value inside the settable range reaches [onChange]. */
@Composable
internal fun SideField(label: String, mm: Double, modifier: Modifier, onChange: (Double) -> Unit) {
    Column(modifier) {
        StyleCaption(label)
        Spacer(Modifier.size(4.dp))
        FieldFrame(Modifier.fillMaxWidth()) {
            NativeField(
                value = formatMm(mm),
                onText = { raw -> parseMm(raw)?.let(onChange) },
                modifier = Modifier.weight(1f),
                decimal = true,
                maxLen = 7,
                endAlign = true,
            )
        }
    }
}

/** The new-note dialog's page style: page colour, then the template and its settings ([TemplateControls]). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PageStyleControls(editor: Editor, style: PageStyle, pageMm: Pair<Double, Double>, onChange: (PageStyle) -> Unit) {
    StyleCaption(stringResource(R.string.caption_page_colour))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ModeChip(stringResource(R.string.default_choice), style.pageColor == null) { onChange(style.copy(pageColor = null)) }
        SwatchCircles(editor, SwatchRole.PAPER, style.pageColor) { onChange(style.copy(pageColor = it)) }
    }

    Spacer(Modifier.size(12.dp))
    TemplateControls(editor, style, pageMm, onChange)
}

/**
 * The Styles popup's second page: [t] (keyed [key]) on a style level ([tab] as in [StylesPopup]),
 * with a live preview, its pattern and accent colours, and every parameter it declares. Reset
 * clears just these, keeping the level's template and paper colour.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemplateCustomizer(
    editor: Editor,
    t: com.xnotes.core.template.Template,
    key: String,
    tab: Int,
    style: PageStyle,
    lower: PageStyle?,
    look: TemplateLook,
    apply: (PageStyle) -> Unit,
    onBack: () -> Unit,
) {
    val palette = LocalPalette.current
    val dpi = editor.documentDpi
    Column(Modifier.width(286.dp).padding(horizontal = 14.dp, vertical = 8.dp)) {
        PopupBackLink(stringResource(R.string.back_customize), onBack)
        Text(
            t.name,
            color = palette.text.toComposeColor(),
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
        StyleCaption(stringResource(if (tab == 0) R.string.all_pages else R.string.current_page))
        t.description?.let {
            Spacer(Modifier.size(4.dp))
            Text(it, color = palette.textDim.toComposeColor(), fontSize = 12.sp)
        }

        Spacer(Modifier.size(12.dp))
        val drawn = TemplateDrawing.of(t, style.settings, lower?.settings, look.paper, dpi)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TemplatePreview(t, key, editor.currentPageMm, drawn.look.ink, drawn.look.accent, drawn.look.paper, drawn.values, 112.dp)
        }

        if (t.usesInk) {
            Spacer(Modifier.size(12.dp))
            StyleCaption(stringResource(R.string.caption_pattern_colour))
            Spacer(Modifier.size(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ModeChip(stringResource(R.string.default_choice), style.patternColor == null) { apply(style.copy(patternColor = null)) }
                // Circles hold the hue at full strength; OPACITY sets the alpha, so a pick keeps it.
                SwatchCircles(editor, SwatchRole.LINES, style.patternColor?.copy(a = 255)) {
                    apply(style.copy(patternColor = it.copy(a = look.ink.a)))
                }
            }
            Spacer(Modifier.size(12.dp))
            val opacityPct = look.ink.a * 100f / 255f
            StyleCaption(stringResource(R.string.caption_opacity_percent, opacityPct.roundToInt()))
            Slider(
                value = opacityPct,
                onValueChange = { pct ->
                    apply(style.copy(patternColor = look.ink.copy(a = (pct / 100f * 255f).roundToInt().coerceIn(0, 255))))
                },
                valueRange = 0f..100f,
            )
        }
        if (t.usesAccent) {
            Spacer(Modifier.size(4.dp))
            StyleCaption(stringResource(R.string.caption_accent_colour))
            Spacer(Modifier.size(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ModeChip(stringResource(R.string.default_choice), style.accentColor == null) { apply(style.copy(accentColor = null)) }
                SwatchCircles(editor, SwatchRole.ACCENT, style.accentColor?.copy(a = 255)) {
                    apply(style.copy(accentColor = it.copy(a = look.accent.a)))
                }
            }
        }

        TemplateParamControls(t, style, lower, dpi, editor, apply = apply)

        Spacer(Modifier.size(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            ModeChip(stringResource(R.string.reset), false) {
                apply(style.withSettings(TemplateSettings()))
            }
        }
    }
}

/** [t]'s live preview, pattern and accent colours and every parameter it declares, as [style] sets them over [lower]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemplateSettings(
    editor: Editor,
    t: com.xnotes.core.template.Template,
    key: String,
    style: PageStyle,
    lower: PageStyle?,
    look: TemplateLook,
    pageMm: Pair<Double, Double>,
    dpi: Int,
    apply: (PageStyle) -> Unit,
) {
    Spacer(Modifier.size(12.dp))
    val numbers = HashMap<String, Double>()
    lower?.params?.let(numbers::putAll)
    style.params?.let(numbers::putAll)
    val spacing = t.spacingParam
    (style.spacing ?: lower?.spacing)?.let { px -> if (spacing != null) numbers[spacing.name] = px * 25.4 / dpi }
    val colors = (lower?.colors ?: emptyMap()) + (style.colors ?: emptyMap())
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TemplatePreview(
            t, key, pageMm, look.ink, look.accent, look.paper,
            com.xnotes.core.template.TemplateValues(numbers, colors), 112.dp,
        )
    }

    Spacer(Modifier.size(12.dp))
    StyleCaption(stringResource(R.string.caption_pattern_colour))
    Spacer(Modifier.size(4.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ModeChip(stringResource(R.string.default_choice), style.patternColor == null) { apply(style.copy(patternColor = null)) }
        ColorPickerDot(
            style.patternColor?.copy(a = 255), // show the hue at full strength; OPACITY sets the alpha
            custom = style.patternColor != null,
            onPick = { apply(style.copy(patternColor = it.copy(a = look.ink.a))) }, // keep current opacity
            dismissOnPick = false,
        ) { d, p -> PageColorGridPopup(style.patternColor?.copy(a = 255), d, p) }
    }
    Spacer(Modifier.size(12.dp))
    val opacityPct = look.ink.a * 100f / 255f
    StyleCaption(stringResource(R.string.caption_opacity_percent, opacityPct.roundToInt()))
    Slider(
        value = opacityPct,
        onValueChange = { pct ->
            apply(style.copy(patternColor = look.ink.copy(a = (pct / 100f * 255f).roundToInt().coerceIn(0, 255))))
        },
        valueRange = 0f..100f,
    )
    if (t.usesAccent) {
        Spacer(Modifier.size(4.dp))
        StyleCaption(stringResource(R.string.caption_accent_colour))
        Spacer(Modifier.size(4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ModeChip(stringResource(R.string.default_choice), style.accentColor == null) { apply(style.copy(accentColor = null)) }
            ColorPickerDot(
                style.accentColor?.copy(a = 255),
                custom = style.accentColor != null,
                onPick = { apply(style.copy(accentColor = it.copy(a = look.accent.a))) },
                dismissOnPick = false,
            ) { d, p -> PageColorGridPopup(style.accentColor?.copy(a = 255), d, p) }
        }
    }

    TemplateParamControls(t, style, lower, dpi, editor, apply = apply)
}

/**
 * The new-note template: Default, None or any library template, and under a picked one its colours
 * and parameters as the Styles popup's Customize page has them. [pageMm] sizes the previews.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TemplateControls(editor: Editor, style: PageStyle, pageMm: Pair<Double, Double>, onChange: (PageStyle) -> Unit) {
    StyleCaption(stringResource(R.string.caption_template))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ModeChip(stringResource(R.string.default_choice), style.template == null) { onChange(style.withTemplate(null, PageTemplates.NONE)) }
        ModeChip(stringResource(R.string.none), style.template == PageTemplates.NONE) { onChange(style.withTemplate(PageTemplates.NONE, PageTemplates.NONE)) }
    }
    Spacer(Modifier.size(6.dp))
    val look = TemplateLook.of(style, null, LocalPalette.current.paper)
    val libraryVersion = TemplateLibraryUi.version
    val choices = remember(libraryVersion) { com.xnotes.platform.TemplateLibrary.all() }
    val shownKey = style.template ?: PageTemplates.NONE
    TemplateStrip(
        entries = choices,
        selected = style.template,
        pageMm = pageMm,
        drawing = { e ->
            TemplateDrawing.inStrip(e, style, shownKey, null, null, look.paper, com.xnotes.core.model.PageSize.DEFAULT_DPI)
        },
        onSelect = { onChange(style.withTemplate(it, PageTemplates.NONE)) },
        onImport = null,
        onRemove = { editor.removeTemplate(it) },
        onKeep = {},
    )
    val key = style.template?.takeIf { it != PageTemplates.NONE } ?: return
    val shown = com.xnotes.platform.TemplateLibrary.entry(key)?.template ?: return
    TemplateSettings(editor, shown, key, style, null, look, pageMm, com.xnotes.core.model.PageSize.DEFAULT_DPI, onChange)
}

/**
 * Page-margins popup: two tabs — "All Pages" (the document-wide override) and "Current Page" — and
 * within each, one tab per edge with a slider for how much paper to add there, as a percentage of
 * the page's own width (left/right) or height (top/bottom). The extra space is ordinary page: it
 * takes the paper colour and the ruling, and nothing on the page moves when it grows. Like
 * [StylesPopup] the popup holds the edited value locally and pushes each change to the [Editor]
 * (which persists, but never undoes); "Default" clears an edge so it inherits the level below.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarginsPopup(editor: Editor, onDismiss: () -> Unit) {
    var tab by remember { mutableStateOf(0) } // 0 = All Pages, 1 = Current Page
    var edge by remember { mutableStateOf(PageEdge.LEFT) }
    var docMargins by remember { mutableStateOf(editor.documentMargins) }
    var pageMargins by remember { mutableStateOf(editor.currentPageMargins) }
    val margins = if (tab == 0) docMargins else pageMargins
    fun apply(next: PageMargins) {
        if (tab == 0) {
            docMargins = next; editor.setDocumentMargins(next)
        } else {
            pageMargins = next; editor.setCurrentPageMargins(next)
        }
    }

    val own = margins.edge(edge)
    // An unset edge inherits: the current page falls back to the document, the document to none.
    val inherited = if (tab == 1) docMargins.edge(edge) else null
    val percent = ((own ?: inherited ?: 0.0) * 100).toFloat().coerceIn(0f, 100f)

    DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
        Column(Modifier.width(286.dp).padding(horizontal = 14.dp, vertical = 8.dp)) {
            PopupTitle(stringResource(R.string.title_margins))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ModeChip(stringResource(R.string.all_pages), tab == 0) { tab = 0 }
                ModeChip(stringResource(R.string.current_page), tab == 1) { tab = 1 }
            }

            Spacer(Modifier.size(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PageEdge.entries.forEach { e ->
                    ModeChip(stringResource(e.labelRes), edge == e) { edge = e }
                }
            }

            Spacer(Modifier.size(12.dp))
            StyleCaption(stringResource(R.string.caption_value_percent, stringResource(edge.labelRes), percent.roundToInt()) + if (own == null) stringResource(R.string.default_suffix) else "")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeChip(stringResource(R.string.default_choice), own == null) { apply(margins.withEdge(edge, null)) }
                Slider(
                    value = percent,
                    onValueChange = { apply(margins.withEdge(edge, it.toDouble() / 100.0)) },
                    valueRange = 0f..100f,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.size(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                ModeChip(stringResource(R.string.reset), false) { apply(PageMargins()) }
            }
        }
    }
}

/**
 * Controls for [t]'s parameters on a page-style level: the spacing parameter on the classic
 * spacing slider (content px), the others as sliders or colour pickers, each with a Default chip
 * that falls back to [lower] (the level below, when its values apply) and then the template.
 * [captionGap] spaces a colour row's caption from its circles, as the host's own rows do.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TemplateParamControls(
    t: com.xnotes.core.template.Template,
    style: PageStyle,
    lower: PageStyle?,
    dpi: Int,
    store: SwatchStore,
    captionGap: Dp = 0.dp,
    apply: (PageStyle) -> Unit,
) {
    val k = dpi / 25.4
    t.spacingParam?.let { sp ->
        Spacer(Modifier.size(12.dp))
        val lo = ((sp.min ?: (sp.default / 4)) * k).toFloat()
        val hi = ((sp.max ?: (sp.default * 4)) * k).toFloat().coerceAtLeast(lo + 1f)
        val spacing = style.spacing ?: lower?.spacing ?: (sp.default * k)
        // In mm under the template's own name for it, like every other length.
        val label = sp.label ?: stringResource(R.string.caption_spacing)
        StyleCaption("$label  ${"%.1f mm".format(spacing / k)}" + if (style.spacing == null) stringResource(R.string.default_suffix) else "")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeChip(stringResource(R.string.default_choice), style.spacing == null) { apply(style.copy(spacing = null)) }
            Slider(
                value = spacing.toFloat().coerceIn(lo, hi),
                onValueChange = { apply(style.copy(spacing = it.toDouble())) },
                valueRange = lo..hi,
                modifier = Modifier.weight(1f),
            )
        }
    }
    for (p in t.params) {
        if (p === t.spacingParam) continue
        Spacer(Modifier.size(12.dp))
        val label = p.label ?: p.name.replaceFirstChar { it.uppercase() }
        if (p.type == com.xnotes.core.template.ParamType.COLOR) {
            val own = style.colors?.get(p.name)
            StyleCaption(label)
            Spacer(Modifier.size(captionGap))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ModeChip(stringResource(R.string.default_choice), own == null) {
                    apply(style.copy(colors = style.colors?.minus(p.name)?.takeIf { it.isNotEmpty() }))
                }
                SwatchCircles(store, SwatchRole.TEMPLATE, own) {
                    apply(style.copy(colors = (style.colors ?: emptyMap()) + (p.name to it)))
                }
            }
            continue
        }
        val own = style.params?.get(p.name)
        val value = p.clamp(own ?: lower?.params?.get(p.name) ?: p.default)
        val lo = p.min ?: if (p.default > 0) p.default / 4 else p.default - 10
        val hi = (p.max ?: if (p.default > 0) p.default * 4 else p.default + 10).coerceAtLeast(lo + 1e-6)
        val shown = when (p.type) {
            com.xnotes.core.template.ParamType.LENGTH -> "%.1f mm".format(value)
            com.xnotes.core.template.ParamType.INTEGER -> value.roundToInt().toString()
            else -> "%.2f".format(value).trimEnd('0').trimEnd('.', ',')
        }
        StyleCaption("$label  $shown" + if (own == null) stringResource(R.string.default_suffix) else "")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeChip(stringResource(R.string.default_choice), own == null) {
                apply(style.copy(params = style.params?.minus(p.name)?.takeIf { it.isNotEmpty() }))
            }
            val integer = p.type == com.xnotes.core.template.ParamType.INTEGER
            Slider(
                value = value.toFloat().coerceIn(lo.toFloat(), hi.toFloat()),
                onValueChange = { v -> apply(style.copy(params = (style.params ?: emptyMap()) + (p.name to p.clamp(v.toDouble())))) },
                valueRange = lo.toFloat()..hi.toFloat(),
                steps = if (integer) ((hi - lo).roundToInt() - 1).coerceIn(0, 200) else 0,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun StyleCaption(text: String) {
    Text(
        text,
        color = LocalPalette.current.textDim.toComposeColor(),
        fontSize = 12.sp,
    )
}

/** The zooms starred in [owner]'s settings. A star saves or drops the zoom in view, and a chip jumps
 * back to one with [onPick]. The optional zoom bar shows them on the page. */
@Composable
internal fun SavedZooms(owner: Editor, zoomPercent: Int, locked: Boolean, zoomBar: Boolean = true, onPick: (Float) -> Unit) {
    val current = zoomPercent / 100f
    val favorites = owner.favoriteZooms
    val starred = favorites.any { isSameZoom(it, current) }
    Spacer(Modifier.height(8.dp))
    PanelCaption(stringResource(R.string.caption_saved_zooms)) {
        PanelChip(stringResource(R.string.zoom_save, zoomPercent), starred, XnotesIcons.bookmark) { owner.toggleFavoriteZoom(current) }
    }
    if (favorites.isNotEmpty()) SavedZoomChips(favorites, current, locked, onPick, owner::toggleFavoriteZoom)
    if (zoomBar) PanelToggle(stringResource(R.string.zoom_show_bar), owner.showZoomBar, owner::setShowZoomBar)
}

internal fun isSameZoom(a: Float, b: Float) = abs(a - b) <= ZOOM_MATCH_TOLERANCE

/** The saved zooms as chips: tap one to jump to it, its x to remove it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SavedZoomChips(favorites: List<Float>, current: Float, locked: Boolean, onPick: (Float) -> Unit, onRemove: (Float) -> Unit) {
    val palette = LocalPalette.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        favorites.forEach { zoom ->
            val pct = (zoom * 100).roundToInt()
            val selected = isSameZoom(zoom, current)
            val fg = (if (selected) palette.selectionForeground else palette.text).toComposeColor()
            Row(
                Modifier
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background((if (selected) palette.selectionBackground else palette.surface).toComposeColor())
                    .border(1.dp, (if (selected) palette.accent else palette.border).toComposeColor(), MaterialTheme.shapes.extraSmall),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "$pct%",
                    color = fg,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable(enabled = !locked) { onPick(zoom) }.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                )
                Icon(
                    XnotesIcons.close,
                    contentDescription = stringResource(R.string.zoom_remove_saved, pct),
                    tint = fg,
                    modifier = Modifier.clickable { onRemove(zoom) }.padding(6.dp).size(14.dp),
                )
            }
        }
    }
}

/**
 * The toolbar's View menu: one set of controls always showing the open note's effective
 * (resolved) view settings; a change writes that field's per-note override — stored
 * app-side like zoom/scroll, never in the file itself. Like [StylesPopup], the current
 * values can be saved as the global defaults every note without overrides follows
 * ("Default for all notes"), and Reset drops the note's overrides back onto them. The PDF colour
 * filters only show their values here; Adjust opens them on a page of their own.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ViewMenuPopup(editor: Editor, onConfigureToolbars: () -> Unit = {}, onDismiss: () -> Unit) {
    val defaults = editor.viewDefaults
    val overrides = editor.viewOverrides
    val vs = editor.viewSettings
    // Same session-sticky rule as the styles popup's "Default for new notes" row.
    var showDefaultRow by remember { mutableStateOf(editor.viewSettings != editor.viewDefaults) }
    // Unchecking "Default for all notes" goes back to the defaults this popup opened with.
    val openedDefaults = remember { editor.viewDefaults }
    var filtering by remember { mutableStateOf(false) }

    fun apply(new: ViewOverrides) {
        editor.updateViewOverrides(new)
        if (editor.viewSettings != editor.viewDefaults) showDefaultRow = true
    }
    fun setMode(v: ViewingMode) = apply(overrides.copy(mode = v))
    fun setVerticalScroll(v: Boolean) = apply(overrides.copy(verticalScroll = v))
    fun setFreeMovement(v: Boolean) = apply(overrides.copy(freeMovement = v))
    fun setContrast(v: Int) = apply(overrides.copy(contrast = v))
    fun setInvert(v: Int) = apply(overrides.copy(invert = v))
    fun setBrightness(v: Int) = apply(overrides.copy(brightness = v))
    fun setSepia(v: Int) = apply(overrides.copy(sepia = v))
    fun setMultiply(v: Rgba) = apply(overrides.copy(multiply = v))
    fun setScreen(v: Rgba) = apply(overrides.copy(screen = v))
    fun setKeepImages(v: Boolean) = apply(overrides.copy(keepImages = v))
    fun setRotation(v: Int) = apply(overrides.copy(rotation = v))
    fun setScrollbar(v: Boolean) = apply(overrides.copy(scrollbar = v))

    DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
        if (filtering) Column(Modifier.width(250.dp).padding(horizontal = 14.dp, vertical = 8.dp)) {
            PopupBackLink("\u2039  " + stringResource(R.string.caption_pdf_filters)) { filtering = false }
            Spacer(Modifier.size(8.dp))
            FilterSlider(stringResource(R.string.filter_contrast), vs.contrast, 200, ::setContrast)
            FilterSlider(stringResource(R.string.filter_invert), vs.invert, 100, ::setInvert)
            FilterSlider(stringResource(R.string.filter_brightness), vs.brightness, 200, ::setBrightness)
            FilterSlider(stringResource(R.string.filter_sepia), vs.sepia, 200, ::setSepia)
            Spacer(Modifier.size(4.dp))
            FilterColorRow(stringResource(R.string.filter_multiply), vs.multiply, PdfColorFilter.MULTIPLY_OFF) { setMultiply(it) }
            FilterColorRow(stringResource(R.string.filter_screen), vs.screen, PdfColorFilter.SCREEN_OFF) { setScreen(it) }
            ToggleRow(stringResource(R.string.caption_keep_images), vs.keepImages) { setKeepImages(it) }
        } else Column(Modifier.width(250.dp).padding(horizontal = 14.dp, vertical = 8.dp)) {
            PopupTitle(stringResource(R.string.title_view))
            StyleCaption(stringResource(R.string.caption_viewing_mode))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ModeChip(stringResource(R.string.view_single), vs.mode == ViewingMode.SINGLE) { setMode(ViewingMode.SINGLE) }
                ModeChip(stringResource(R.string.view_double), vs.mode == ViewingMode.DOUBLE) { setMode(ViewingMode.DOUBLE) }
                ModeChip(stringResource(R.string.view_cover), vs.mode == ViewingMode.COVER) { setMode(ViewingMode.COVER) }
            }

            Spacer(Modifier.size(10.dp))
            ToggleRow(stringResource(R.string.caption_vertical_scrolling), vs.verticalScroll) { setVerticalScroll(it) }
            if (!vs.verticalScroll) {
                ToggleRow(stringResource(R.string.caption_free_movement), vs.freeMovement) { setFreeMovement(it) }
            }

            Spacer(Modifier.size(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { StyleCaption(stringResource(R.string.caption_pdf_filters)) }
                ModeChip(stringResource(R.string.adjust), false) { filtering = true }
            }
            Spacer(Modifier.size(4.dp))
            val off = stringResource(R.string.off)
            FilterValueRow(stringResource(R.string.filter_contrast), "${vs.contrast}%")
            FilterValueRow(stringResource(R.string.filter_invert), "${vs.invert}%")
            FilterValueRow(stringResource(R.string.filter_brightness), "${vs.brightness}%")
            FilterValueRow(stringResource(R.string.filter_sepia), "${vs.sepia}%")
            FilterValueRow(stringResource(R.string.filter_multiply), off, vs.multiply.takeIf { it != PdfColorFilter.MULTIPLY_OFF })
            FilterValueRow(stringResource(R.string.filter_screen), off, vs.screen.takeIf { it != PdfColorFilter.SCREEN_OFF })

            Spacer(Modifier.size(10.dp))
            StyleCaption(stringResource(R.string.caption_rotate_degrees, vs.rotation))
            Slider(
                value = vs.rotation.toFloat(),
                onValueChange = { setRotation((it / 90f).roundToInt() * 90) },
                valueRange = 0f..270f,
                steps = 2,
            )

            ToggleRow(stringResource(R.string.caption_scrollbar), vs.scrollbar) { setScrollbar(it) }

            Spacer(Modifier.size(8.dp))
            if (showDefaultRow && overrides != ViewOverrides()) {
                // The checkbox's 48dp touch frame insets the drawn box; pull the row back to align it.
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().offset(x = (-14).dp)) {
                    Checkbox(
                        checked = vs == defaults,
                        onCheckedChange = { on ->
                            editor.updateViewDefaults(if (on) vs else openedDefaults.takeIf { it != vs } ?: ViewSettings())
                        },
                    )
                    Text(
                        stringResource(R.string.default_for_all_notes),
                        color = LocalPalette.current.text.toComposeColor(),
                        fontSize = 12.sp,
                    )
                }
                Spacer(Modifier.size(4.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ModeChip(stringResource(R.string.configure_toolbars), false) {
                    onDismiss()
                    onConfigureToolbars()
                }
                ModeChip(stringResource(R.string.reset), false) { apply(ViewOverrides()) }
            }
        }
    }
}

/** A PDF filter's value as the View menu shows it: [text], or a dot of [color] when it has one. */
@Composable
private fun FilterValueRow(label: String, text: String, color: Rgba? = null) {
    val palette = LocalPalette.current
    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = palette.textDim.toComposeColor(), fontSize = 13.sp, modifier = Modifier.width(84.dp))
        Box(Modifier.width(44.dp), contentAlignment = Alignment.CenterEnd) {
            if (color != null) {
                Box(
                    Modifier.size(14.dp).clip(CircleShape).background(color.toComposeColor())
                        .border(1.dp, palette.border.toComposeColor(), CircleShape),
                )
            } else {
                Text(text, color = palette.text.toComposeColor(), fontSize = 13.sp)
            }
        }
    }
}

/** A PDF filter's percentage slider. It applies on release, since every change re-renders the PDF. */
@Composable
private fun FilterSlider(label: String, value: Int, max: Int, onSet: (Int) -> Unit) {
    var held by remember { mutableStateOf<Int?>(null) }
    SliderRow(
        label, (held ?: value).toFloat(), 0f..max.toFloat(), step = 1f, suffix = "%",
        onChangeFinished = { held?.let(onSet); held = null },
    ) { held = it.roundToInt() }
}

/**
 * A labelled colour row for the two blend filters: the shared picker dot plus an Off chip that
 * writes the blend's identity colour (white for multiply, black for screen), so "no filter" and
 * "blend with the no-op colour" are the same state and the row needs no separate enable flag.
 */
@Composable
private fun FilterColorRow(label: String, value: Rgba, off: Rgba, onChange: (Rgba) -> Unit) {
    val palette = LocalPalette.current
    val on = value != off
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = palette.textDim.toComposeColor(), fontSize = 13.sp, modifier = Modifier.width(84.dp))
        ColorPickerDot(
            current = value,
            custom = on,
            onPick = onChange,
            dismissOnPick = false,
        ) { d, p -> PageColorGridPopup(value, d, p) }
        Spacer(Modifier.size(8.dp))
        ModeChip(stringResource(R.string.off), !on) { onChange(off) }
    }
}

/** Page-nav popup: type a page number (1-based) and jump to it; Done/GO both commit. */
@Composable
fun PageJumpPopup(editor: Editor, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("${editor.pageIndex + 1}") }
    fun go() {
        val n = text.toIntOrNull() ?: return
        editor.goToPage(n - 1)
        onDismiss()
    }
    DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            PopupTitle(stringResource(R.string.title_go_to_page))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldFrame(Modifier.width(72.dp)) {
                    NativeField(
                        value = text,
                        onText = { text = it },
                        modifier = Modifier.weight(1f),
                        numeric = true,
                        maxLen = 5,
                        endAlign = true,
                        autoFocus = true,
                        onDone = { go() },
                    )
                }
                Text(
                    "/ ${editor.pageCount}",
                    color = LocalPalette.current.textDim.toComposeColor(),
                    fontSize = 13.sp,
                )
                ModeChip(stringResource(R.string.go), selected = true) { go() }
            }
        }
    }
}

/** Zoom menu: optional MIN/MAX zoom limits. While a limit is on, every zoom path (pinch,
 *  buttons, keyboard, fit) clamps to it; its spin field greys out when the toggle is off. */
@Composable
fun ZoomMenuPopup(editor: Editor, onDismiss: () -> Unit) {
    val base = remember { editor.preferences }
    var minOn by remember { mutableStateOf(base.minZoomEnabled) }
    var minPct by remember { mutableStateOf(base.minZoomPercent) }
    var maxOn by remember { mutableStateOf(base.maxZoomEnabled) }
    var maxPct by remember { mutableStateOf(base.maxZoomPercent) }

    fun emit() = editor.applyPreferences(
        editor.preferences.copy(
            minZoomEnabled = minOn, minZoomPercent = minPct,
            maxZoomEnabled = maxOn, maxZoomPercent = maxPct,
        ),
    )

    DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
        Column(Modifier.width(280.dp).padding(horizontal = 14.dp, vertical = 8.dp)) {
            PopupTitle(stringResource(R.string.title_zoom))
            ZoomLimitRow(
                stringResource(R.string.caption_min_zoom), minOn, minPct,
                onToggle = {
                    minOn = it
                    if (minOn && maxOn && minPct > maxPct) minPct = maxPct
                    emit()
                },
                onValue = {
                    minPct = it.coerceIn(Preferences.ZOOM_LIMIT_MIN_PCT, Preferences.ZOOM_LIMIT_MAX_PCT)
                        .coerceAtMost(if (maxOn) maxPct else Preferences.ZOOM_LIMIT_MAX_PCT)
                    emit()
                },
            )
            ZoomLimitRow(
                stringResource(R.string.caption_max_zoom), maxOn, maxPct,
                onToggle = {
                    maxOn = it
                    if (maxOn && minOn && maxPct < minPct) maxPct = minPct
                    emit()
                },
                onValue = {
                    maxPct = it.coerceIn(Preferences.ZOOM_LIMIT_MIN_PCT, Preferences.ZOOM_LIMIT_MAX_PCT)
                        .coerceAtLeast(if (minOn) minPct else Preferences.ZOOM_LIMIT_MIN_PCT)
                    emit()
                },
            )
        }
    }
}

/** One zoom-limit row: label, a percent spinfield (stepping by 10, greyed while off), a toggle. */
@Composable
private fun ZoomLimitRow(label: String, enabled: Boolean, value: Int, onToggle: (Boolean) -> Unit, onValue: (Int) -> Unit) {
    val palette = LocalPalette.current
    val color = (if (enabled) palette.text else palette.textDim).toComposeColor()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = color, fontSize = 12.sp, modifier = Modifier.width(76.dp))
        Box(Modifier.size(34.dp).clickable(enabled = enabled) { onValue(value - 10) }, contentAlignment = Alignment.Center) {
            Text("−", color = color, fontSize = 18.sp)
        }
        Text(
            "$value%",
            color = color,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(52.dp),
        )
        Box(Modifier.size(34.dp).clickable(enabled = enabled) { onValue(value + 10) }, contentAlignment = Alignment.Center) {
            Text("+", color = color, fontSize = 18.sp)
        }
        Spacer(Modifier.weight(1f))
        Switch(checked = enabled, onCheckedChange = onToggle)
    }
}

/** Pan configuration popup: which axes a finger pan moves along, how fast, and whether a flick glides on. */
@Composable
fun PanConfigPopup(editor: ToolPopupHost, onDismiss: () -> Unit) {
    var cfg by remember { mutableStateOf(editor.toolConfig(Tool.PAN)) }
    fun emit(next: ToolConfig) { cfg = next; editor.updateToolConfig(Tool.PAN, next) }

    fun reset() {
        val d = ToolDefaults.configFor(Tool.PAN)
        emit(cfg.copy(lockPanX = d.lockPanX, lockPanY = d.lockPanY, panSensitivity = d.panSensitivity, panGlide = d.panGlide))
    }

    ToolMenu(stringResource(R.string.tool_pan), onDismiss, action = { PanelChip(stringResource(R.string.reset), onClick = ::reset) }) {
        PanelCard(padding = PaddingValues(start = 12.dp, top = 10.dp, end = 12.dp, bottom = 12.dp)) {
            PanelCaption(stringResource(R.string.caption_pan_axes))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ModeChip(stringResource(R.string.pan_axis_x), selected = !cfg.lockPanX) { emit(cfg.copy(lockPanX = !cfg.lockPanX)) }
                ModeChip(stringResource(R.string.pan_axis_y), selected = !cfg.lockPanY) { emit(cfg.copy(lockPanY = !cfg.lockPanY)) }
                ModeChip(stringResource(R.string.pan_axis_zoom), selected = !editor.hostZoomLocked) { editor.toggleHostZoomLock() }
            }
        }
        MenuCard(buildList<MenuGroup> {
            add { MenuSlider(stringResource(R.string.caption_pan_sensitivity), cfg.panSensitivity.toFloat(), 1f..10f, step = 1f) { emit(cfg.copy(panSensitivity = it.roundToInt())) } }
            add { MenuSwitch(stringResource(R.string.caption_pan_glide), cfg.panGlide) { emit(cfg.copy(panGlide = it)) } }
        })
    }
}

/** Eraser configuration popup: STROKE/AREA/LASSO mode, size, what it may take, and its behaviours. */
@Composable
fun EraserConfigPopup(editor: ToolPopupHost, onDismiss: () -> Unit) {
    val base = remember { editor.toolConfig(Tool.ERASER) }
    var mode by remember { mutableStateOf(base.eraseMode) }
    var size by remember { mutableStateOf(base.baseWidth.toFloat()) }
    var switchBack by remember { mutableStateOf(base.switchBackAfterErase) }
    var scale by remember { mutableStateOf(base.scale) }
    var markups by remember { mutableStateOf(base.eraseMarkups) }
    var scribble by remember { mutableStateOf(base.scribbleErase) }
    var dynamic by remember { mutableStateOf(base.dynamicErase) }
    var kinds by remember { mutableStateOf(base.erasableKinds) }

    fun emit() = editor.updateToolConfig(
        Tool.ERASER,
        base.copy(
            baseWidth = size.toDouble(),
            eraseMode = mode,
            switchBackAfterErase = switchBack,
            scale = scale,
            eraseMarkups = markups,
            scribbleErase = scribble,
            dynamicErase = dynamic,
            erasableKinds = kinds,
        ),
    )

    ToolMenu(stringResource(R.string.title_eraser), onDismiss) {
        MenuCard(buildList<MenuGroup> {
            add {
                val modes = listOf(EraseMode.STROKE, EraseMode.AREA, EraseMode.LASSO)
                MenuSegmented(
                    listOf(stringResource(R.string.eraser_stroke), stringResource(R.string.eraser_area), stringResource(R.string.tool_lasso)),
                    modes.indexOf(mode).coerceAtLeast(0),
                ) { mode = modes[it]; emit() }
                if (editor.hostFollowThickness && Tool.ERASER in editor.hostFollowThicknessTools) {
                    MenuRow(stringResource(R.string.caption_size)) {
                        Text(stringResource(R.string.thickness_following), color = LocalPalette.current.textDim.toComposeColor(), fontSize = 14.sp, maxLines = 1)
                    }
                } else {
                    val r = ToolConversions.widthRange(Tool.ERASER)
                    MenuSlider(
                        stringResource(R.string.caption_size), size,
                        r.start.toFloat()..r.endInclusive.toFloat(),
                        onType = {
                            size = ToolConversions.snapWidth(Tool.ERASER, it.toDouble()).toFloat()
                            emit()
                        },
                    ) { size = it; emit() }
                }
            }
        })
        PanelCard(padding = PaddingValues(start = 12.dp, top = 10.dp, end = 12.dp, bottom = 12.dp)) {
            PanelCaption(stringResource(R.string.caption_erasable_kinds))
            KindChips(kinds) { kinds = it; emit() }
        }
        MenuCard(buildList<MenuGroup> {
            // SCALE off: the eraser holds a constant on-screen size whatever zoom you are at.
            add { MenuSwitch(stringResource(R.string.caption_scale), scale) { scale = it; emit() } }
            add { MenuSwitch(stringResource(R.string.caption_dynamic_erase), dynamic) { dynamic = it; emit() } }
            // Re-arm the previous pen/highlighter once an erase lifts, so a quick fix doesn't strand
            // you in the eraser.
            add { MenuSwitch(stringResource(R.string.caption_switch_back), switchBack) { switchBack = it; emit() } }
            if (editor.hostHasPdf) add { MenuSwitch(stringResource(R.string.caption_erase_markups), markups) { markups = it; emit() } }
            // A pen scribbled over ink erases it without picking up the eraser.
            add { MenuSwitch(stringResource(R.string.caption_scribble_erase), scribble) { scribble = it; emit() } }
        })
    }
}

@Composable
private fun KindChips(kinds: Set<SelectKind>, modifier: Modifier = Modifier, onChange: (Set<SelectKind>) -> Unit) {
    val context = LocalContext.current
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (k in SelectKind.entries) {
            val on = k in kinds
            KindChip(selectKindIcon(k), stringResource(k.labelRes), on) {
                if (on && kinds.size == 1) Toast.makeText(context, R.string.toast_filter_needs_one, Toast.LENGTH_SHORT).show()
                else onChange(if (on) kinds - k else kinds + k)
            }
        }
    }
}

@Composable
private fun selectKindIcon(k: SelectKind): ImageVector = when (k) {
    SelectKind.INK -> ImageVector.vectorResource(R.drawable.ic_stroke_regular)
    SelectKind.HIGHLIGHTER -> ImageVector.vectorResource(R.drawable.ic_stroke_highlighter)
    SelectKind.SHAPES -> XnotesIcons.shape
    SelectKind.TEXT -> XnotesIcons.textBox
    SelectKind.IMAGES -> XnotesIcons.image
    SelectKind.TABLES -> XnotesIcons.table
    SelectKind.TAPE -> XnotesIcons.tape
    SelectKind.AUDIO -> XnotesIcons.mic
    SelectKind.STICKY -> XnotesIcons.note
    SelectKind.MATH -> XnotesIcons.fontFace
}

/**
 * Select/lasso configuration popup: rectangle or lasso ([onPick] switches to the other), which
 * kinds of item a selection picks up (shared by both), whether it needs items fully inside it,
 * switch-back, on a paged note snap to the text margins, and the shared Snap rotation and Step.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SelectConfigPopup(editor: ToolPopupHost, tool: Tool = Tool.DEFAULT_SELECTION, onPick: (Tool) -> Unit = {}, onDismiss: () -> Unit) {
    val base = remember(tool) { editor.toolConfig(tool) }
    var circle by remember(tool) {
        mutableStateOf(editor.toolConfig(Tool.LASSO).circleLasso)
    }
    var switchBack by remember(tool) { mutableStateOf(base.switchBackAfterSelect) }
    var whole by remember(tool) { mutableStateOf(base.selectWholeItems) }
    var snap by remember(tool) { mutableStateOf(base.snapToMargins) }
    var kinds by remember { mutableStateOf(editor.toolConfig(Tool.SELECT).selectKinds) }
    var prefs by remember { mutableStateOf(editor.hostPreferences) }
    fun setPrefs(p: Preferences) { prefs = p; editor.updatePreferences(p) }

    fun emit() {
        editor.updateToolConfig(tool, base.copy(switchBackAfterSelect = switchBack, selectWholeItems = whole, snapToMargins = snap))
        editor.updateToolConfig(Tool.SELECT, editor.toolConfig(Tool.SELECT).copy(selectKinds = kinds))
        editor.updateToolConfig(Tool.LASSO, editor.toolConfig(Tool.LASSO).copy(circleLasso = circle))
    }

    ToolMenu(stringResource(if (tool == Tool.LASSO) R.string.tool_lasso else R.string.title_select), onDismiss) {
        PanelCard(padding = PaddingValues(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                MenuTile(XnotesIcons.select, stringResource(R.string.shape_rectangle), tool == Tool.SELECT, 44.dp, outlined = true) {
                    if (tool != Tool.SELECT) onPick(Tool.SELECT)
                }
                MenuTile(XnotesIcons.lasso, stringResource(R.string.tool_lasso), tool == Tool.LASSO, 44.dp, outlined = true) {
                    if (tool != Tool.LASSO) onPick(Tool.LASSO)
                }
            }
        }
        PanelCard(padding = PaddingValues(start = 12.dp, top = 10.dp, end = 12.dp, bottom = 12.dp)) {
            PanelCaption(stringResource(R.string.caption_select_kinds))
            KindChips(kinds) { kinds = it; emit() }
        }
        MenuCard(buildList<MenuGroup> {
            add { MenuSwitch(stringResource(R.string.caption_select_whole_items), whole) { whole = it; emit() } }
            add { MenuSwitch(stringResource(R.string.caption_circle_lasso), circle) { circle = it; emit() } }
            // Re-arm the previous pen/highlighter once a selection action (move, resize, delete,
            // cut, copy, duplicate) finishes, so a quick edit doesn't strand you in select.
            add { MenuSwitch(stringResource(R.string.caption_switch_back), switchBack) { switchBack = it; emit() } }
            if (editor.hostIsPaged) add {
                MenuSwitch(stringResource(R.string.caption_snap_to_margins), snap) { snap = it; emit() }
            }
            add {
                MenuSwitch(stringResource(R.string.caption_snap_rotation), prefs.snapRotation) { setPrefs(prefs.copy(snapRotation = it)) }
                if (prefs.snapRotation) MenuRow(stringResource(R.string.caption_snap_step)) {
                    val steps = Preferences.SNAP_ROTATION_STEPS
                    ChoiceDropdown(steps.map { "$it°" }, steps.indexOf(prefs.snapRotationStep).coerceAtLeast(0)) {
                        setPrefs(prefs.copy(snapRotationStep = steps[it]))
                    }
                }
            }
        })
    }
}

/** Table tool settings: what the next table starts with. The table is drawn by dragging, like the
 * shape tool. An existing one is restyled through Change style. */
@Composable
fun TableConfigPopup(editor: Editor, onDismiss: () -> Unit) {
    var cols by remember { mutableStateOf(editor.tableToolCols) }
    var rows by remember { mutableStateOf(editor.tableToolRows) }
    var look by remember { mutableStateOf(editor.tableToolLook) }
    var color by remember { mutableStateOf(editor.tableToolColor) }
    val active = editor.hostToolbarColors.getOrNull(editor.hostActiveColorIndex) ?: LocalPalette.current.text
    val colour: MenuGroup = {
        // "Default" follows the toolbar's ink colour; a colour picked here pins the tool to it.
        MenuRow(stringResource(R.string.caption_colour)) {
            ColorOrNone(stringResource(R.string.default_choice), color, active, onChange = { color = it; editor.tableToolColor = it }) { d, p ->
                ColorPickerPopup(initial = color ?: active, recents = editor.hostRecentColors, onDismiss = d, onPick = p)
            }
        }
    }
    val counts = listOf(
        tableCount(R.string.caption_columns, cols) { cols = it; editor.tableToolCols = it },
        tableCount(R.string.caption_rows, rows) { rows = it; editor.tableToolRows = it },
    )
    ToolMenu(stringResource(R.string.title_table), onDismiss) {
        look.groups(color ?: active, editor.hostRecentColors, colour, counts) { next, _ ->
            look = next
            editor.tableToolLook = next
        }.forEach { MenuCard(it) }
    }
}

/** Tape popup: what a drag lays (Straight, Rectangle or Freehand), its colour and pattern,
 * **Thickness** and **Scale**, and **Reveal all** / **Cover all** for every tape in the note or canvas. */
@Composable
fun TapeConfigPopup(editor: ToolPopupHost, onDismiss: () -> Unit) {
    val base = remember { editor.toolConfig(Tool.TAPE) }
    var mode by remember { mutableStateOf(base.tapeMode) }
    var pattern by remember { mutableStateOf(base.tapePattern) }
    var width by remember { mutableStateOf(ToolConversions.snapWidth(Tool.TAPE, base.baseWidth).toFloat()) }
    var scale by remember { mutableStateOf(base.scale) }
    var colorOverride by remember { mutableStateOf(base.colorOverride) }

    fun emit() = editor.updateToolConfig(
        Tool.TAPE,
        base.copy(
            tapeMode = mode, tapePattern = pattern, baseWidth = ToolConversions.snapWidth(Tool.TAPE, width.toDouble()),
            scale = scale, colorOverride = colorOverride,
        ),
    )

    ToolMenu(stringResource(R.string.tool_tape), onDismiss) {
        MenuCard(buildList<MenuGroup> {
            add {
                val active = editor.hostToolbarColors.getOrNull(editor.hostActiveColorIndex)
                val preview = base.copy(
                    tapeMode = mode, tapePattern = pattern, baseWidth = ToolConversions.snapWidth(Tool.TAPE, width.toDouble()),
                    scale = scale, colorOverride = colorOverride, rgba = active ?: LocalPalette.current.text,
                )
                StrokePreview(Tool.TAPE, preview, editor, Modifier.padding(start = 10.dp, top = 10.dp, end = 10.dp))
                val modes = TapeMode.entries
                MenuSegmented(modes.map { stringResource(it.labelRes) }, modes.indexOf(mode)) { mode = modes[it]; emit() }
                MenuRow(stringResource(R.string.caption_colour)) {
                    ColorOrNone(
                        stringResource(R.string.default_choice),
                        colorOverride,
                        suggested = active ?: LocalPalette.current.text,
                        onChange = { colorOverride = it; emit() },
                    ) { d, p ->
                        ColorPickerPopup(initial = colorOverride ?: active, recents = editor.hostRecentColors, onDismiss = d, onPick = p)
                    }
                }
            }
            add {
                Column(Modifier.padding(10.dp)) {
                    PanelCaption(stringResource(R.string.caption_pattern))
                    val patterns = TapePattern.entries
                    PanelSegmented(patterns.map { stringResource(it.labelRes) }, patterns.indexOf(pattern), { pattern = patterns[it]; emit() })
                }
            }
            // A rectangle is as tall as it is dragged, so only a strip and a band take a width.
            if (mode != TapeMode.RECTANGLE) {
                add {
                    val range = ToolConversions.widthRange(Tool.TAPE)
                    MenuSlider(
                        stringResource(R.string.caption_thickness), width,
                        range.start.toFloat()..range.endInclusive.toFloat(), step = ToolConversions.WIDTH_STEP.toFloat(),
                    ) { width = it; emit() }
                }
                add { MenuSwitch(stringResource(R.string.caption_scale), scale) { scale = it; emit() } }
            }
        })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MenuAction(stringResource(R.string.tape_reveal_all), XnotesIcons.eye, Modifier.weight(1f)) { editor.setAllTapePeeled(true) }
            MenuAction(stringResource(R.string.tape_cover_all), XnotesIcons.eyeOff, Modifier.weight(1f)) { editor.setAllTapePeeled(false) }
        }
    }
}

/**
 * Text markup tool popup: what a drag over PDF text does (select it, or one of the four marks) and,
 * in Highlight mode, how deep it goes. A mark takes the toolbar's active ink colour.
 */
@Composable
fun MarkupToolPopup(editor: ToolPopupHost, onDismiss: () -> Unit) {
    val base = remember { editor.toolConfig(Tool.MARKUP) }
    var mode by remember { mutableStateOf(base.markupMode) }
    var intensity by remember { mutableStateOf((base.markupIntensity * 100).toFloat()) }

    fun emit() = editor.updateToolConfig(Tool.MARKUP, base.copy(markupMode = mode, markupIntensity = intensity / 100.0))

    DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
        Column(Modifier.width(250.dp).padding(horizontal = 14.dp, vertical = 8.dp)) {
            PopupTitle(stringResource(R.string.tool_markup))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MarkupMode.entries.forEach { m ->
                    KindChip(markupIcon(m), stringResource(m.labelRes), selected = mode == m) { mode = m; emit() }
                }
            }
            if (mode == MarkupMode.HIGHLIGHT) {
                val min = (ToolConfig.MARKUP_INTENSITY_MIN * 100).toFloat()
                SliderRow(stringResource(R.string.caption_intensity), intensity, min..100f) { intensity = it; emit() }
            }
        }
    }
}

/** Shared popup for band tools: whether what the cut crosses is split, and on pages the colour the band takes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BandConfigPopup(editor: ToolPopupHost, tool: Tool, rooms: SwatchStore?, onDismiss: () -> Unit) {
    val base = remember(tool) { editor.toolConfig(tool) }
    var color by remember(tool) { mutableStateOf(base.colorOverride) }
    var split by remember(tool) { mutableStateOf(!base.insertWholeStrokes) }

    fun emit() = editor.updateToolConfig(tool, base.copy(colorOverride = color, insertWholeStrokes = !split))

    fun pick(next: Rgba?) {
        color = next
        emit()
    }

    ToolMenu(stringResource(tool.labelRes), onDismiss) {
        // A canvas has no rooms to colour, only what moves aside.
        if (rooms != null) PanelCard(padding = PaddingValues(start = 12.dp, top = 10.dp, end = 12.dp, bottom = 14.dp)) {
            PanelCaption(stringResource(R.string.caption_colour))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                PanelChip(stringResource(R.string.default_choice), color == null) { pick(null) }
                SwatchCircles(rooms, SwatchRole.PAPER, color) { pick(it) }
            }
        }
        MenuCard(listOf<MenuGroup>({ MenuSwitch(stringResource(R.string.caption_split_items), split) { split = it; emit() } }))
    }
}

/** Insert space popup: whether what the cut crosses is split, and on pages the colour new room takes ([rooms]; null on a canvas). */
@Composable
fun InsertSpaceConfigPopup(editor: ToolPopupHost, rooms: SwatchStore?, onDismiss: () -> Unit) {
    BandConfigPopup(editor, Tool.INSERT_SPACE, rooms, onDismiss)
}

/** Omit popup: whether items the omitted range crosses are split, and the colour its marker band takes. */
@Composable
fun OmitConfigPopup(editor: ToolPopupHost, rooms: SwatchStore?, onDismiss: () -> Unit) {
    BandConfigPopup(editor, Tool.OMIT, rooms, onDismiss)
}


internal fun markupIcon(mode: MarkupMode): ImageVector = when (mode) {
    MarkupMode.SELECT -> XnotesIcons.textSelect
    MarkupMode.HIGHLIGHT -> XnotesIcons.highlight
    MarkupMode.UNDERLINE -> XnotesIcons.underline
    MarkupMode.STRIKEOUT -> XnotesIcons.strikethrough
    MarkupMode.SQUIGGLY -> XnotesIcons.squiggly
}

/** Colour switcher (spec 10 §4): the toolbar swatch picker — opens the shared [ColorPickerPopup]
 *  and writes the chosen colour back to swatch [index]. Picks apply live; the final colour is
 *  remembered into recents when the popup closes. */
@Composable
fun ColorSwitcherPopup(host: ToolPopupHost, index: Int, onDismiss: () -> Unit) {
    ColorPickerPopup(
        initial = host.hostToolbarColors.getOrNull(index),
        recents = host.hostRecentColors,
        onDismiss = { host.rememberSwatchColor(index); onDismiss() },
        onPick = { host.setSwatchColor(index, it) },
    )
}

/** Thickness switcher: the toolbar preset editor — a stepped slider that writes preset [index] live
 *  and commits it when the popup closes, mirroring [ColorSwitcherPopup]. */
@Composable
fun WidthSwitcherPopup(host: ToolPopupHost, index: Int, onDismiss: () -> Unit) {
    var value by remember(index) { mutableStateOf((host.hostToolbarWidths.getOrNull(index) ?: 4.0).toFloat()) }
    val range = ToolConversions.widthRange(Tool.PEN)
    ToolMenu(stringResource(R.string.caption_thickness), onDismiss) {
        MenuCard(buildList<MenuGroup> {
            add {
                MenuSlider(
                    stringResource(R.string.caption_thickness), value,
                    range.start.toFloat()..range.endInclusive.toFloat(), step = ToolConversions.WIDTH_STEP.toFloat(),
                ) { value = it; host.setWidthPreset(index, it.toDouble()) }
            }
        })
    }
    DisposableEffect(Unit) { onDispose { host.commitWidthPreset() } }
}

/**
 * The follow-thickness control: a tap toggles whether the following tools share the armed thickness,
 * a long-press opens [FollowThicknessFilterMenu] to choose which tools follow. Shared by both bars.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FollowThicknessButton(
    follow: Boolean,
    tools: Set<Tool>,
    onToggle: () -> Unit,
    onChangeTools: (Set<Tool>) -> Unit,
) {
    val palette = LocalPalette.current
    val box = LocalBar.current.swatch
    var open by remember { mutableStateOf(false) }
    Tooltip(stringResource(R.string.tip_width_follow), hint = stringResource(R.string.caption_follow_tools)) {
        Box {
            // A hollow ring, not a filled disc: colourless (neutral) when off, accent when on, so it
            // never reads as one of the colour tool's solid swatches.
            Box(
                Modifier
                    .size(box)
                    .clip(CircleShape)
                    .border(3.dp, (if (follow) palette.accent else palette.border).toComposeColor(), CircleShape)
                    .combinedClickable(onLongClick = { open = true }, onClick = onToggle),
            )
            if (open) FollowThicknessFilterMenu(tools, onChangeTools) { open = false }
        }
    }
}

/** One chip per thickness-bearing tool group; toggling a group adds or removes its tools. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FollowThicknessFilterMenu(
    tools: Set<Tool>,
    onChange: (Set<Tool>) -> Unit,
    onDismiss: () -> Unit,
) {
    val groups = listOf(
        Triple(stringResource(R.string.tool_pen), Tool.PENS, ImageVector.vectorResource(R.drawable.ic_stroke_regular)),
        Triple(stringResource(R.string.tool_highlighter), listOf(Tool.HIGHLIGHTER), ImageVector.vectorResource(R.drawable.ic_stroke_highlighter)),
        Triple(stringResource(R.string.tool_eraser), listOf(Tool.ERASER), XnotesIcons.eraser),
        Triple(stringResource(R.string.tool_shape), listOf(Tool.SHAPE), XnotesIcons.shape),
    )
    ToolMenu(stringResource(R.string.caption_thickness), onDismiss) {
        PanelCard(padding = PaddingValues(start = 12.dp, top = 10.dp, end = 12.dp, bottom = 12.dp)) {
            PanelCaption(stringResource(R.string.caption_follow_tools))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((label, members, icon) in groups) {
                    val on = members.any { it in tools }
                    KindChip(icon, label, on) {
                        onChange(if (on) tools - members.toSet() else tools + members)
                    }
                }
            }
        }
    }
}

@Composable
internal fun PopupTitle(text: String) {
    Text(
        text,
        color = LocalPalette.current.accent.toComposeColor(),
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

/** The link at the top of a popup's nested page that leads back out of it. */
@Composable
private fun PopupBackLink(text: String, onBack: () -> Unit) {
    Text(
        text,
        color = LocalPalette.current.accent.toComposeColor(),
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        modifier = Modifier.clip(MaterialTheme.shapes.extraSmall).clickable(onClick = onBack).padding(vertical = 4.dp),
    )
}

@Composable
internal fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.width(220.dp)) {
        Text(label, color = LocalPalette.current.text.toComposeColor(), fontSize = 12.sp)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
internal fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float = 0f,
    suffix: String = "",
    enabled: Boolean = true,
    onChangeFinished: (() -> Unit)? = null,
    onChange: (Float) -> Unit,
) {
    // A stepped row lands on its stops, so its label is the value given, not a rounding of it.
    val shown = if (step > 0f) snapTo(value, range, step) else value
    val number = if (step % 1f != 0f) "%.1f".format(shown).trimEnd('0').trimEnd('.', ',') else "%.0f".format(shown)
    Column {
        Text(
            "$label  $number$suffix",
            color = (if (enabled) LocalPalette.current.text else LocalPalette.current.textDim).toComposeColor(),
            fontSize = 12.sp,
        )
        Slider(
            value = shown,
            onValueChange = { if (step > 0f) onChange(snapTo(it, range, step)) else onChange(it) },
            onValueChangeFinished = onChangeFinished,
            valueRange = range,
            steps = if (step > 0f) {
                (((range.endInclusive - range.start) / step).roundToInt() - 1).coerceAtLeast(0)
            } else {
                0
            },
            enabled = enabled,
            // Stops this fine would draw as a speckled track; the label already names each one.
            colors = if (step > 0f) NoTicks else SliderDefaults.colors(),
        )
    }
}

internal val NoTicks
    @Composable get() = SliderDefaults.colors(
        activeTickColor = Color.Transparent,
        inactiveTickColor = Color.Transparent,
        disabledActiveTickColor = Color.Transparent,
        disabledInactiveTickColor = Color.Transparent,
    )

/** [value] moved to the nearest [step] from the start of [range], held at its ends. */
internal fun snapTo(value: Float, range: ClosedFloatingPointRange<Float>, step: Float): Float {
    return (range.start + ((value - range.start) / step).roundToInt() * step)
        .coerceIn(range.start, range.endInclusive)
}

/** A chip's LaTeX: what a function chip plots, null for every other chip. */
internal fun chipLatex(p: ShapePreset): String? =
    if (!p.key.startsWith(ShapePresets.FUNCTION_PREFIX)) null
    else when (val expr = p.key.removePrefix(ShapePresets.FUNCTION_PREFIX)) {
        "x^(1/2)" -> "\\sqrt{x}"
        "ln(x)", "sin(x)", "cos(x)", "tan(x)", "cot(x)", "arcsin(x)", "arccos(x)", "arctan(x)" -> "\\" + expr.removeSuffix("(x)") + " x"
        else -> expr
    }

/** How a function chip names what it plots. */
internal fun functionLabel(expr: String): String = when (expr) {
    "x^2" -> "x\u00B2"
    "x^3" -> "x\u00B3"
    "x^(1/2)" -> "\u221Ax"
    "ln(x)" -> "ln x"
    "e^x" -> "e\u02E3"
    "sin(x)" -> "sin x"
    "cos(x)" -> "cos x"
    "tan(x)" -> "tan x"
    "cot(x)" -> "cot x"
    "arcsin(x)" -> "arcsin x"
    "arccos(x)" -> "arccos x"
    "arctan(x)" -> "arctan x"
    else -> expr
}


@Composable
internal fun KindChip(icon: ImageVector, label: String, selected: Boolean, latex: String? = null, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val tint = if (selected) palette.selectionForeground.toComposeColor() else palette.text.toComposeColor()
    Tooltip(label) {
        Box(
            Modifier
                .clip(MaterialTheme.shapes.small)
                .background(if (selected) palette.selectionBackground.toComposeColor() else palette.surface.toComposeColor())
                .border(1.dp, if (selected) palette.accent.toComposeColor() else palette.border.toComposeColor(), MaterialTheme.shapes.small)
                .clickable(onClick = onClick)
                // A LaTeX chip trades side padding for width so it stays as wide as an icon chip.
                .padding(horizontal = if (latex == null) 8.dp else 1.dp, vertical = 8.dp),
        ) {
            if (latex == null) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
            } else {
                Box(Modifier.size(34.dp, 20.dp).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                    Latex(latex, Modifier.scaleDownToFit(), LatexConfig(fontSize = 13.sp, theme = LatexTheme.light(tint, Color.Transparent)))
                }
            }
        }
    }
}

/** Measures the content at its natural size and shrinks it, centred, until it fits the space given. */
internal fun Modifier.scaleDownToFit() = layout { measurable, constraints ->
    val p = measurable.measure(Constraints())
    val s = minOf(1f, constraints.maxWidth.toFloat() / p.width.coerceAtLeast(1), constraints.maxHeight.toFloat() / p.height.coerceAtLeast(1))
    layout(constraints.maxWidth, constraints.maxHeight) {
        p.placeWithLayer((constraints.maxWidth - p.width) / 2, (constraints.maxHeight - p.height) / 2) { scaleX = s; scaleY = s }
    }
}

/**
 * The app's dropdown menu: material's, pinned to the palette menu surface and given a
 * hairline border so it reads against same-tone surfaces (the backstage, OLED black)
 * where a shadow alone vanishes. Shadows material3's composable for every same-package
 * caller that doesn't import material's directly.
 */
@Composable
internal fun DropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = LocalMenuOffset.current,
    properties: PopupProperties = PopupProperties(focusable = LocalMenuFocusable.current),
    shape: Shape = MaterialTheme.shapes.large,
    containerColor: Color = LocalPalette.current.menuBg.toComposeColor(),
    // A menu that does not take focus lets a touch outside it through, which only a popup can do.
    inWindow: Boolean = properties.focusable,
    // A pinned menu stays open while the page under it is used, until its caller closes it.
    pinned: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val opened = remember(expanded) { Eyedropper.ended }
    val ended = expanded && Eyedropper.ended != opened
    LaunchedEffect(ended) { if (ended) onDismissRequest() }
    // A menu that asks for it is drawn inside the pane's window, where glass can see the page.
    val menus = com.xnotes.ui.glass.reachableMenus()
    if (inWindow && menus != null) {
        com.xnotes.ui.glass.GlassMenu(expanded && Eyedropper.target == null && !ended, onDismissRequest, offset, menus, containerColor, pinned) {
            CompositionLocalProvider(LocalMenuOffset provides DpOffset.Zero, LocalTipSide provides TipSide.BELOW) { content() }
        }
        return
    }
    androidx.compose.material3.DropdownMenu(
        expanded = expanded && Eyedropper.target == null && !ended,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        properties = if (pinned) PopupProperties(focusable = false, dismissOnClickOutside = false) else properties,
        shape = shape,
        containerColor = containerColor,
        border = BorderStroke(1.dp, palette.border.toComposeColor()),
    ) {
        // A menu or tip opened from inside this one hangs off its own row, not beside the rail, and
        // takes focus as usual even when this one does not.
        CompositionLocalProvider(
            LocalMenuOffset provides DpOffset.Zero,
            LocalTipSide provides TipSide.BELOW,
            LocalMenuFocusable provides true,
        ) { content() }
    }
}

/** A bar's icons sit this far in from its rounded ends. */
internal val BAR_END = 4.dp

/** The frame of a bar or card floating by what it acts on: the menus' surface and corners, lifted off the page. */
@Composable
internal fun Modifier.floatingBar(shape: Shape = MaterialTheme.shapes.large): Modifier {
    val palette = LocalPalette.current
    if (com.xnotes.ui.glass.glassHere()) return glass(shape, sheet = true).clip(shape)
    return shadow(6.dp, shape)
        .background(palette.menuBg.toComposeColor(), shape)
        .border(1.dp, palette.border.toComposeColor(), shape)
        .clip(shape)
}

/** A menu's rows sit this far in from its edges, so a press or the current choice is a pill. */
private val MENU_ROW_INSET = 8.dp

/**
 * The app's dialog: material's, pinned to the palette menu surface and given the same hairline
 * border and 14dp corners the hand-rolled progress dialogs use, so a dialog reads against
 * same-tone surfaces (the backstage, OLED black) and matches the menus. Shadows material3's
 * composable for every same-package caller that doesn't import material's directly.
 */
@Composable
internal fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = MaterialTheme.shapes.large,
    containerColor: Color = LocalPalette.current.menuBg.toComposeColor(),
) {
    if (Eyedropper.target != null) return
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.border(1.dp, LocalPalette.current.border.toComposeColor(), shape),
        dismissButton = dismissButton,
        title = title,
        text = text,
        shape = shape,
        containerColor = containerColor,
    )
}

/** A text-label chip for a segmented picker (e.g. the eraser's STROKE/AREA modes). */
/** A menu row for one of several choices; the current one wears the selection container. */
@Composable
internal fun ChoiceMenuItem(
    selected: Boolean,
    onClick: () -> Unit,
    trailingIcon: (@Composable (Color) -> Unit)? = null,
    text: @Composable (Color) -> Unit,
) {
    val palette = LocalPalette.current
    val fg = (if (selected) palette.selectionForeground else palette.text).toComposeColor()
    DropdownMenuItem(
        text = { text(fg) },
        onClick = onClick,
        trailingIcon = trailingIcon?.let { icon -> { icon(fg) } },
        modifier = if (selected) Modifier.background(palette.selectionBackground.toComposeColor()) else Modifier,
    )
}

@Composable
internal fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        Modifier
            .clip(MaterialTheme.shapes.extraSmall)
            .background(if (selected) palette.selectionBackground.toComposeColor() else palette.surface.toComposeColor())
            .border(1.dp, if (selected) palette.accent.toComposeColor() else palette.border.toComposeColor(), MaterialTheme.shapes.extraSmall)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            label,
            color = if (selected) palette.selectionForeground.toComposeColor() else palette.text.toComposeColor(),
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
        )
    }
}

/**
 * The items of a font dropdown, shared by the flow format bar, the text tool
 * config popup and the text box style bar. Each entry previews in its own
 * family; [monoOnly] restricts the list to monospace families. A null pick
 * (offered when [withDefault]) means "inherit the document default".
 */
@Composable
fun FontMenuItems(
    current: FontFace?,
    monoOnly: Boolean = false,
    withDefault: Boolean = false,
    onPick: (FontFace?) -> Unit,
) {
    val palette = LocalPalette.current
    if (withDefault) {
        ChoiceMenuItem(current == null, onClick = { onPick(null) }) { fg ->
            Text(stringResource(R.string.default_choice), color = fg, fontSize = 14.sp)
        }
    }
    for (choice in FontCatalog.choices()) {
        if (monoOnly && !choice.mono) continue
        ChoiceMenuItem(choice.face == current, onClick = { onPick(choice.face) }) { fg ->
            Text(fontLabel(choice.face), color = fg, style = TextStyle(fontFamily = choice.face.toComposeFamily(), fontSize = 14.sp))
        }
    }
}

/** The app's menu row: rounded and inset from the menu's edges, its icons dim beside its label. */
@Composable
internal fun DropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    danger: Boolean = false,
) {
    val palette = LocalPalette.current
    val fg = when {
        !enabled -> palette.disabled
        selected -> palette.selectionForeground
        danger -> palette.danger
        else -> palette.text
    }.toComposeColor()
    val iconTint = if (enabled && !selected && !danger) palette.textDim.toComposeColor() else fg
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp)
            .sizeIn(minWidth = 112.dp, maxWidth = 280.dp, minHeight = 42.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) palette.selectionBackground.toComposeColor() else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(start = 12.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides iconTint) {
                Box(Modifier.padding(end = 12.dp).widthIn(min = 20.dp), contentAlignment = Alignment.Center) { leadingIcon() }
            }
        }
        CompositionLocalProvider(LocalContentColor provides fg) {
            ProvideTextStyle(TextStyle(fontSize = 14.sp, lineHeight = 20.sp)) {
                Box(Modifier.weight(1f).padding(vertical = 6.dp)) { text() }
            }
        }
        if (trailingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides iconTint) {
                Box(Modifier.padding(start = 12.dp)) { trailingIcon() }
            }
        }
    }
}

/** A menu action: its [icon] and [label]; [more] marks one that opens further rows. */
@Composable
internal fun MenuItem(
    label: String,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    danger: Boolean = false,
    more: Boolean = false,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label) },
        onClick = onClick,
        leadingIcon = icon?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(18.dp)) } },
        trailingIcon = if (more) ({ Icon(XnotesIcons.next, contentDescription = null, modifier = Modifier.size(16.dp)) }) else null,
        enabled = enabled,
        danger = danger,
    )
}

/** The first row of a menu's sub-page: its [label], and the way back to the rows it came from. */
@Composable
internal fun MenuBack(label: String, onBack: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, fontWeight = FontWeight.Medium) },
        onClick = onBack,
        leadingIcon = { Icon(XnotesIcons.prev, contentDescription = stringResource(R.string.back), modifier = Modifier.size(18.dp)) },
    )
}

/** The hairline between a menu's groups. */
@Composable
internal fun MenuDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).height(1.dp).background(LocalPalette.current.border.toComposeColor()))
}

/** A small heading over a group of a menu's rows. */
@Composable
internal fun MenuCaption(text: String) {
    Text(
        text,
        color = LocalPalette.current.textDim.toComposeColor(),
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 4.dp),
    )
}
