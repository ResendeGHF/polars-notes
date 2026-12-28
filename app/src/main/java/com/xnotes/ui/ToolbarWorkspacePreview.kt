package com.xnotes.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xnotes.R
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.core.geometry.Rect as ContentRect
import com.xnotes.core.infinite.CanvasBackground
import com.xnotes.core.model.PagePattern
import com.xnotes.core.model.PageStyle
import com.xnotes.core.model.PageTemplates
import com.xnotes.core.model.Rgba
import com.xnotes.core.template.Template
import com.xnotes.core.template.TemplatePage
import com.xnotes.core.template.TemplatePainter
import com.xnotes.core.template.TemplateValues
import com.xnotes.core.tools.ToolbarAnchor
import com.xnotes.core.tools.ToolbarBar
import com.xnotes.core.tools.ToolbarDistribution
import com.xnotes.core.tools.ToolbarItem
import com.xnotes.core.tools.ToolbarLayout
import com.xnotes.core.tools.ToolbarScale
import com.xnotes.core.tools.ToolbarWorkspace
import com.xnotes.platform.AndroidRenderer
import com.xnotes.platform.TemplateLibrary
import com.xnotes.settings.Preferences
import com.xnotes.settings.ToolbarLook
import com.xnotes.settings.ToolbarSize
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.Palette
import com.xnotes.ui.theme.toComposeColor

/**
 * Scale a toolbar editor preview as a miniature of the real screen, rather than
 * rendering full-size controls into an arbitrarily narrow preferences column.
 */
internal fun toolbarPreviewScale(previewWidth: Dp, screenWidth: Dp): Float {
    val available = previewWidth.value
    val reference = screenWidth.value
    if (!available.isFinite() || !reference.isFinite() || available <= 0f || reference <= 0f) return 1f
    return (available / reference).coerceIn(0.25f, 1f)
}

internal fun toolbarPreviewAspectRatio(screenWidth: Dp, screenHeight: Dp): Float {
    val width = screenWidth.value
    val height = screenHeight.value
    if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return 16f / 10f
    return width / height
}

/** The paper, ruling and colours the toolbar preview draws behind its bars. */
internal data class ToolbarPreviewSurface(
    val paper: Rgba,
    val border: Rgba? = null,
    val templateKey: String? = null,
    val template: Template? = null,
    val ink: Rgba = PageStyle.DEFAULT_PATTERN_COLOR,
    val accent: Rgba = PageStyle.DEFAULT_ACCENT_COLOR,
    val values: TemplateValues = TemplateValues(),
    val pageWidthMm: Double = 210.0,
    /** Non-null for an infinite canvas, whose background rules the whole surface. */
    val canvasPattern: PagePattern? = null,
    val canvasSpacing: Double = 0.0,
)

/** Resolve the saved new-note defaults into the page a fresh note would actually draw. */
internal fun toolbarPreviewNoteSurface(
    style: PageStyle,
    prefs: Preferences,
    palette: Palette,
    pageWidthMm: Double = 210.0,
    dpi: Int = com.xnotes.core.model.PageSize.DEFAULT_DPI,
): ToolbarPreviewSurface {
    val requestedKey = style.template ?: PageTemplates.NONE
    val template = if (requestedKey == PageTemplates.NONE) null else TemplateLibrary.entry(requestedKey)?.template
    val templateKey = if (template != null) requestedKey else null
    val invert = prefs.invertColorsByDefault || style.invertColors == true
    val basePaper = style.pageColor ?: prefs.pageColor ?: palette.paper
    val paper = if (invert) basePaper.inverted() else basePaper
    val ink = (style.patternColor ?: PageStyle.DEFAULT_PATTERN_COLOR).let { if (invert) it.inverted() else it }
    val accent = (style.accentColor ?: PageStyle.DEFAULT_ACCENT_COLOR).let { if (invert) it.inverted() else it }
    val values = template?.let { t ->
        val drawing = TemplateDrawing.of(t, style.settings, null, paper, dpi)
        val colors = if (invert) drawing.values.colors.mapValues { it.value.inverted() } else drawing.values.colors
        TemplateValues(drawing.values.numbers, colors)
    } ?: TemplateValues()
    return ToolbarPreviewSurface(
        paper = paper,
        border = if (prefs.hidePageBorders) null else palette.paperBorder,
        templateKey = templateKey,
        template = template,
        ink = ink,
        accent = accent,
        values = values,
        pageWidthMm = pageWidthMm,
    )
}

/** Resolve the saved new-canvas defaults into the canvas background a fresh canvas would draw. */
internal fun toolbarPreviewCanvasSurface(
    background: CanvasBackground?,
    prefs: Preferences,
    palette: Palette,
): ToolbarPreviewSurface {
    val bg = background ?: CanvasBackground()
    val invert = prefs.invertColorsByDefault || bg.invertColors
    val basePaper = bg.paperColor ?: palette.paper
    val paper = if (invert) basePaper.inverted() else basePaper
    val ink = if (invert) bg.patternColor.inverted() else bg.patternColor
    return ToolbarPreviewSurface(
        paper = paper,
        ink = ink,
        canvasPattern = bg.pattern,
        canvasSpacing = bg.clampedSpacing,
    )
}

/**
 * A note-like preview of the actual window width. Controls use the same dp/sp sizes
 * and composables as the live ToolbarFrame, all scaled by the same viewport ratio.
 * Tool clicks select a bar and never dispatch actions to the document.
 */
@Composable
internal fun ToolbarWorkspacePreview(
    workspace: ToolbarWorkspace,
    look: ToolbarLook,
    selectedId: String,
    colors: List<Rgba>,
    activeColorIndex: Int,
    pageNumber: Int,
    pageCount: Int,
    zoomLabel: String,
    titleLabel: String,
    onSelectBar: (String) -> Unit,
    onSelectEntry: (String, Int, Int) -> Unit,
    selectedEntry: Pair<Int, Int>?,
    onMoveBar: (String, ToolbarAnchor) -> Unit,
    surface: ToolbarPreviewSurface? = null,
    modifier: Modifier = Modifier,
    heightLimit: Dp? = null,
    readOnly: Boolean = false,
) {
    val palette = LocalPalette.current
    val previewSurface = surface ?: toolbarPreviewNoteSurface(PageStyle(), Preferences(), palette)
    val configuration = LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp.dp
    val screenHeight = configuration.screenHeightDp.dp
    val screenDensity = LocalDensity.current
    var stageBounds by remember { mutableStateOf(Rect.Zero) }
    val aspect = toolbarPreviewAspectRatio(screenWidth, screenHeight)
    // Exactly the same screen-space dock plan as the real note and canvas.
    val dockPlan = toolbarDockPlan(workspace, look, screenWidth, screenHeight)
    val floatingPlan = toolbarFloatingPlan(
        workspace, look,
        screenWidth - dockPlan.leftInset.dp - dockPlan.rightInset.dp,
        screenHeight - dockPlan.topInset.dp - dockPlan.bottomInset.dp,
        colors.size,
    )
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val stageH = if (heightLimit == null) maxWidth / aspect else minOf(heightLimit, maxWidth / aspect)
        val stageW = stageH * aspect
    BoxWithConstraints(
        Modifier
            .size(stageW, stageH)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.desk.toComposeColor())
            .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(14.dp))
            .onGloballyPositioned { stageBounds = it.boundsInRoot() },
    ) {
        // Layout against the actual window width, then scale all dp/sp measurements together.
        // This preserves the bar-to-screen ratio even in a narrower settings pane.
        val scale = toolbarPreviewScale(maxWidth, screenWidth)
        val stageWidth = maxWidth / scale
        val stageHeight = maxHeight / scale
        CompositionLocalProvider(
            LocalDensity provides Density(screenDensity.density * scale, screenDensity.fontScale),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(palette.desk.toComposeColor())
                val left = dockPlan.leftInset.dp.toPx()
                val top = dockPlan.topInset.dp.toPx()
                val right = dockPlan.rightInset.dp.toPx()
                val bottom = dockPlan.bottomInset.dp.toPx()
                val paperWidth = (size.width - left - right).coerceAtLeast(0f)
                val paperHeight = (size.height - top - bottom).coerceAtLeast(0f)
                val paperOffset = Offset(left, top)
                val paperSize = Size(paperWidth, paperHeight)
                drawRect(previewSurface.paper.toComposeColor(), paperOffset, paperSize)
                if (paperWidth > 0f && paperHeight > 0f) {
                    val pattern = previewSurface.canvasPattern
                    if (pattern != null) {
                        drawPreviewPattern(
                            pattern = pattern,
                            ink = previewSurface.ink.toComposeColor(),
                            left = left,
                            top = top,
                            width = paperWidth,
                            height = paperHeight,
                            step = (previewSurface.canvasSpacing * scale).toFloat().coerceAtLeast(4f),
                        )
                    } else previewSurface.template?.let { template ->
                        // Paint the same default page template the note uses, in the preview's paper
                        // area, with the same colours and spacing. The synthetic page is the preview
                        // region's shape at the default page width so the ruling keeps its scale.
                        val canvas = drawContext.canvas.nativeCanvas
                        canvas.save()
                        canvas.clipRect(left, top, left + paperWidth, top + paperHeight)
                        canvas.translate(left, top)
                        val widthMm = previewSurface.pageWidthMm.takeIf { it.isFinite() && it > 0.0 } ?: 210.0
                        val heightMm = widthMm * (paperHeight / paperWidth).toDouble()
                        val page = TemplatePage(
                            widthMm, heightMm, ContentRect(0.0, 0.0, widthMm, heightMm),
                            previewSurface.ink, previewSurface.accent, previewSurface.values,
                        )
                        val output = TemplateLibrary.layouts.layout(template, page)
                        val pxPerMm = paperWidth.toDouble() / widthMm
                        val region = ContentRect(0.0, 0.0, paperWidth.toDouble(), paperHeight.toDouble())
                        val key = previewSurface.templateKey
                        val pictures = if (key != null) TemplateLibrary.pictures(null, key) else { _: String -> null }
                        TemplatePainter.paint(
                            AndroidRenderer(canvas), output, pxPerMm, region,
                            minLine = 1.0, picture = pictures,
                        )
                        canvas.restore()
                    }
                }
                previewSurface.border?.let { edge ->
                    drawRect(edge.toComposeColor(), paperOffset, paperSize, style = Stroke(width = 1.dp.toPx()))
                }
            }
            workspace.bars.forEachIndexed { index, bar ->
                if (!bar.visible) return@forEachIndexed
                val dockPlacement = dockPlan.placement(bar.id)
                val floating = dockPlacement == null
                val placement = dockPlacement ?: floatingPlan.placement(bar.id) ?: return@forEachIndexed
                val anchor = bar.geometry.anchor
                val vertical = placement.edge == com.xnotes.core.tools.ToolbarDockEdge.LEFT ||
                    placement.edge == com.xnotes.core.tools.ToolbarDockEdge.RIGHT
                val x = placement.x + if (floating) dockPlan.leftInset else 0f
                val y = placement.y + if (floating) dockPlan.topInset else 0f
                val positionModifier = Modifier.offset(x = x.dp, y = y.dp)
                    .width(placement.width.dp).height(placement.height.dp)
                Box(positionModifier, contentAlignment = Alignment.Center) {
                    val previewBar: @Composable () -> Unit = {
                        PreviewBar(
                            bar = bar,
                            selected = bar.id == selectedId,
                            effectiveSize = if (index == 0) look.size else when (bar.geometry.scale) {
                                ToolbarScale.COMPACT -> ToolbarSize.COMPACT
                                ToolbarScale.REGULAR -> ToolbarSize.REGULAR
                                ToolbarScale.COMFORTABLE -> ToolbarSize.COMFORTABLE
                            },
                            vertical = vertical,
                            floating = floating,
                            availableWidth = placement?.width?.dp ?: (stageWidth - 20.dp),
                            availableHeight = placement?.height?.dp ?: (stageHeight - 20.dp),
                            colors = colors,
                            activeColorIndex = activeColorIndex,
                            pageNumber = pageNumber,
                            pageCount = pageCount,
                            zoomLabel = zoomLabel,
                            titleLabel = titleLabel,
                            onSelect = { onSelectBar(bar.id) },
                            onSelectEntry = { section, entry -> onSelectEntry(bar.id, section, entry) },
                            selectedEntry = if (bar.id == selectedId) selectedEntry else null,
                        )
                    }
                    if (readOnly) previewBar()
                    else ToolbarDragSurface(
                        id = bar.id,
                        anchor = anchor,
                        movable = bar.geometry.movable,
                        paneBounds = stageBounds,
                        onMoveBar = onMoveBar,
                    ) { previewBar() }
                }
            }
        }
    }
    }
}

/** An infinite canvas background pattern at [step] preview pixels, clipped to the paper region. */
private fun DrawScope.drawPreviewPattern(
    pattern: PagePattern,
    ink: Color,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    step: Float,
) {
    if (pattern == PagePattern.NONE || ink.alpha <= 0f) return
    val line = 1f.coerceAtLeast(step / 8f)
    val right = left + width
    val bottom = top + height
    clipRect(left, top, right, bottom) {
        when (pattern) {
            PagePattern.NONE -> Unit
            PagePattern.LINES -> {
                var y = top + step
                while (y < bottom) {
                    drawLine(ink, Offset(left, y), Offset(right, y), line)
                    y += step
                }
            }
            PagePattern.GRID -> {
                var y = top + step
                while (y < bottom) {
                    drawLine(ink, Offset(left, y), Offset(right, y), line)
                    y += step
                }
                var x = left + step
                while (x < right) {
                    drawLine(ink, Offset(x, top), Offset(x, bottom), line)
                    x += step
                }
            }
            PagePattern.DOTS -> {
                var y = top + step
                while (y < bottom) {
                    var x = left + step
                    while (x < right) {
                        drawCircle(ink, line * 1.1f, Offset(x, y))
                        x += step
                    }
                    y += step
                }
            }
        }
    }
}

@Composable
private fun PreviewBar(
    bar: ToolbarBar,
    selected: Boolean,
    effectiveSize: ToolbarSize,
    vertical: Boolean,
    floating: Boolean,
    availableWidth: Dp,
    availableHeight: Dp,
    colors: List<Rgba>,
    activeColorIndex: Int,
    pageNumber: Int,
    pageCount: Int,
    zoomLabel: String,
    titleLabel: String,
    onSelect: () -> Unit,
    onSelectEntry: (Int, Int) -> Unit,
    selectedEntry: Pair<Int, Int>?,
) {
    val palette = LocalPalette.current
    val metrics = resolvedBarMetrics(effectiveSize, bar.geometry).copy(vertical = vertical)
    val compactRegions = toolbarCompactRegions(bar.layout, floating,
        if (vertical) bar.geometry.heightDp else bar.geometry.widthDp)
    val shape = RoundedCornerShape(if (floating) 24.dp else 0.dp)
    val surface = Modifier
        .then(if (floating) Modifier.shadow(6.dp, shape) else Modifier)
        .clip(shape)
        .background(palette.panel.toComposeColor())
        .border(
            if (selected) 2.dp else if (floating) 1.dp else 0.dp,
            (if (selected) palette.accent else palette.border).toComposeColor(),
            shape,
        )
        .clickable(onClick = onSelect)

    if (vertical) {
        Column(
            surface
                .then(if (bar.geometry.heightDp != null) Modifier.height(bar.geometry.heightDp.dp)
                    else if (bar.layout.distribution == ToolbarDistribution.REGIONS) Modifier.height(availableHeight)
                    else if (floating) Modifier.heightIn(max = availableHeight) else Modifier.fillMaxHeight())
                .width(toolbarWidth(metrics, bar.layout, bar.geometry))
                .then(if (bar.layout.distribution == ToolbarDistribution.CONTINUOUS || compactRegions)
                    Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(vertical = metrics.padding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (bar.layout.distribution == ToolbarDistribution.REGIONS && !compactRegions) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    PreviewSections(bar.layout, metrics, colors, activeColorIndex, pageNumber, pageCount, zoomLabel, titleLabel, onSelectEntry, selectedEntry, vertical = true, compactRegions = compactRegions)
                }
            } else {
                PreviewSections(bar.layout, metrics, colors, activeColorIndex, pageNumber, pageCount, zoomLabel, titleLabel, onSelectEntry, selectedEntry, vertical = true, compactRegions = compactRegions)
            }
        }
    } else {
        Row(
            surface
                .then(if (bar.geometry.widthDp != null) Modifier.width(bar.geometry.widthDp.dp)
                    else if (bar.layout.distribution == ToolbarDistribution.REGIONS) Modifier.width(availableWidth)
                    else if (floating) Modifier.widthIn(max = availableWidth) else Modifier.fillMaxWidth())
                .height(toolbarHeight(metrics, bar.layout, bar.geometry))
                .then(if (bar.layout.distribution == ToolbarDistribution.CONTINUOUS || compactRegions)
                    Modifier.horizontalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = metrics.padding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (bar.layout.distribution == ToolbarDistribution.REGIONS && !compactRegions) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    PreviewSections(bar.layout, metrics, colors, activeColorIndex, pageNumber, pageCount, zoomLabel, titleLabel, onSelectEntry, selectedEntry, vertical = false, compactRegions = compactRegions)
                }
            } else {
                PreviewSections(bar.layout, metrics, colors, activeColorIndex, pageNumber, pageCount, zoomLabel, titleLabel, onSelectEntry, selectedEntry, vertical = false, compactRegions = compactRegions)
            }
        }
    }
}

@Composable
private fun PreviewSections(
    layout: ToolbarLayout,
    metrics: BarMetrics,
    colors: List<Rgba>,
    activeColorIndex: Int,
    pageNumber: Int,
    pageCount: Int,
    zoomLabel: String,
    titleLabel: String,
    onSelectEntry: (Int, Int) -> Unit,
    selectedEntry: Pair<Int, Int>?,
    vertical: Boolean,
    compactRegions: Boolean,
) {
    val palette = LocalPalette.current
    // Use the same controls, swatches, labels and separators as a live toolbar.
    // Preview clicks select the edited bar; they never edit the open document.
    CompositionLocalProvider(LocalBar provides metrics, LocalCompactToolbarRegions provides compactRegions) {
        ToolbarSections(layout) { sectionIndex, section ->
            ToolbarSectionGrid(section) { entry ->
                // Reference identity distinguishes repeated Colors occurrences with equal values.
                val entryIndex = section.entries.indexOfFirst { it === entry }
                val selected = selectedEntry == (sectionIndex to entryIndex)
                Box(
                    Modifier
                        .then(if (selected) Modifier.border(
                            1.dp, palette.accent.toComposeColor(), RoundedCornerShape(5.dp),
                        ) else Modifier)
                        .clickable { onSelectEntry(sectionIndex, entryIndex) },
                ) {
                    PreviewTool(
                        entry, colors, activeColorIndex, pageNumber, pageCount,
                        zoomLabel, titleLabel,
                        { onSelectEntry(sectionIndex, entryIndex) }, vertical,
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewTool(
    entry: com.xnotes.core.tools.ToolbarEntry,
    colors: List<Rgba>,
    activeColorIndex: Int,
    pageNumber: Int,
    pageCount: Int,
    zoomLabel: String,
    titleLabel: String,
    onSelect: () -> Unit,
    vertical: Boolean,
) {
    val item = entry.item
    val controls: @Composable () -> Unit = {
        when (item) {
            ToolbarItem.SPACER -> ToolbarSpacer(entry)
            ToolbarItem.COLORS -> entry.colorIndices(colors.size).forEach { index ->
                Swatch(colors[index].toComposeColor(), active = index == activeColorIndex, onClick = onSelect)
            }
            ToolbarItem.WIDTH -> {
                ToolbarIcon(XnotesIcons.filter, stringResource(R.string.toolbar_width), onClick = onSelect)
            }
            ToolbarItem.PAGE_NAV -> {
                ToolbarIcon(XnotesIcons.prev, stringResource(R.string.previous_page), onClick = onSelect)
                PageCounter(pageNumber, pageCount, Modifier)
                ToolbarIcon(XnotesIcons.next, stringResource(R.string.next_page), onClick = onSelect)
            }
            ToolbarItem.ZOOM -> {
                ToolbarIcon(XnotesIcons.zoomOut, stringResource(R.string.zoom_out), onClick = onSelect)
                Label(zoomLabel)
                ToolbarIcon(XnotesIcons.zoomIn, stringResource(R.string.zoom_in), onClick = onSelect)
            }
            ToolbarItem.TITLE -> {
                if (!vertical) Label(titleLabel, Modifier.widthIn(max = 160.dp))
            }
            else -> {
                // The real document/canvas toolbar uses the back arrow, not the Home house icon.
                val icon = if (item == ToolbarItem.HOME) XnotesIcons.prev else toolbarItemIcon(item)
                ToolbarIcon(icon, stringResource(item.labelRes), onClick = onSelect)
            }
        }
    }
    if (item == ToolbarItem.COLORS || item == ToolbarItem.WIDTH || item == ToolbarItem.PAGE_NAV || item == ToolbarItem.ZOOM) {
        if (vertical) Column(horizontalAlignment = Alignment.CenterHorizontally) { controls() }
        else Row(verticalAlignment = Alignment.CenterVertically) { controls() }
    } else {
        controls()
    }
}
