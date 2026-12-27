package com.xnotes.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolConversions
import com.xnotes.core.tools.ToolbarItem
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlin.math.roundToInt

/**
 * One Samsung Notes-inspired panel, shared by note and canvas; all controls update the
 * SAME ToolConfig used by the existing per-tool popup. The advanced section expands in-place
 * and adapts to the selected pen. No nested tool-settings window.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UnifiedPenDetails(
    host: ToolPopupHost,
    items: List<ToolbarItem>,
    current: ToolbarItem,
    ink: Color,
    onChoose: (ToolbarItem) -> Unit,
    onSelectColor: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    val foreground = palette.text.toComposeColor()
    val border = palette.border.toComposeColor()
    val tool = Tool.fromId(current.id) ?: Tool.PEN
    val initial = host.toolConfig(tool)
    var wide by remember(tool) { mutableStateOf(initial.expandRange || ToolConversions.needsExpandedRange(tool, initial.baseWidth)) }
    val widthRange = ToolConversions.widthRange(tool, expanded = wide)
    var width by remember(tool) { mutableFloatStateOf(initial.baseWidth.toFloat()) }
    fun setWidth(next: Float) {
        width = next
        host.updateToolConfig(tool, host.toolConfig(tool).copy(baseWidth = next.toDouble(), expandRange = wide))
    }
    var advanced by remember { mutableStateOf(false) }
    var pressure by remember(tool) { mutableStateOf(initial.pressureEnabled) }
    var sensitivity by remember(tool) {
        mutableFloatStateOf(ToolConversions.minFactorToSensitivity(initial.pressureMinFactor).toFloat())
    }
    var multiplier by remember(tool) {
        mutableFloatStateOf(ToolConversions.directionStrengthToMultiplier(initial.directionStrength).toFloat())
    }
    var speed by remember(tool) {
        mutableFloatStateOf(ToolConversions.strengthToSpeed(initial.speedStrength).toFloat())
    }
    var smoothing by remember(tool) {
        mutableFloatStateOf(ToolConversions.blurToSmoothing(initial.speedSmoothing).toFloat())
    }
    var topSpeed by remember(tool) {
        mutableFloatStateOf(ToolConversions.dpPerMsToTopSpeed(initial.speedTop).toFloat())
    }
    var steady by remember(tool) { mutableStateOf(initial.stabilize) }
    var steadyStrength by remember(tool) {
        mutableFloatStateOf(ToolConversions.trailToStrength(initial.stabilizeTrail).toFloat())
    }
    var crossover by remember(tool) {
        mutableFloatStateOf(ToolConversions.dpPerSToCrossover(initial.stabilizeCrossover).toFloat())
    }
    var tipWidth by remember(tool) { mutableFloatStateOf((initial.taperMinFactor * 100).toFloat()) }
    var dash by remember(tool) { mutableFloatStateOf(initial.dashLength.toFloat()) }
    var gap by remember(tool) { mutableFloatStateOf(initial.dashGap.toFloat()) }
    var highlighterIntensity by remember(tool) {
        mutableFloatStateOf(ToolConversions.highlighterAlphaToIntensity(initial.highlighterAlpha).toFloat())
    }
    var straight by remember(tool) { mutableStateOf(initial.straightLine) }
    var inverse by remember(tool) { mutableStateOf(initial.highlighterInverse) }
    var squareTip by remember(tool) { mutableStateOf(initial.highlighterSquareTip) }
    var behind by remember(tool) { mutableStateOf(initial.highlighterBehind) }
    var scale by remember(tool) { mutableStateOf(initial.scale) }
    var neon by remember(tool) { mutableStateOf(initial.neon) }
    var neonIntensity by remember(tool) {
        mutableFloatStateOf(ToolConversions.neonStrengthToIntensity(initial.neonStrength).toFloat())
    }
    var faded by remember(tool) { mutableStateOf(initial.opacityEnabled) }
    var opacity by remember(tool) {
        mutableFloatStateOf(ToolConversions.opacityToPercent(initial.opacity).toFloat())
    }
    var circle by remember(tool) { mutableStateOf(host.toolConfig(Tool.LASSO).circleLasso) }
    // A pane with a glass menu layer already scrolls the sheet; only the canvas popup needs its own.
    val sheetScrolls = com.xnotes.ui.glass.reachableMenus() != null
    val modalWidth = (LocalConfiguration.current.screenWidthDp - 24).coerceIn(320, 600).dp

    DropdownMenu(
        expanded = true,
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        containerColor = panelColors().sheet,
        inWindow = true,
    ) {
        ProvideTextStyle(LocalTextStyle.current.copy(lineHeight = 1.3.em)) {
            BoxWithConstraints(Modifier.width(modalWidth)) {
                // All six writing tools fit without horizontal scrolling: six across on large
                // windows, a balanced 3×2 grid on phones and narrow split panes.
                val columns = if (maxWidth >= 520.dp) 6 else 3
                Column(
                    Modifier
                        .fillMaxWidth()
                        .then(if (sheetScrolls) Modifier else Modifier.heightIn(max = 640.dp).verticalScroll(rememberScrollState()))
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 14.dp, top = 4.dp, end = 4.dp).height(32.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.toolbar_unified_pen),
                            color = foreground,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        RoundButton(XnotesIcons.close, stringResource(R.string.cancel), 32.dp, onClick = onDismiss)
                    }

                    PanelCard(padding = PaddingValues(8.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items.chunked(columns).forEach { rowItems ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    rowItems.forEach { item ->
                                        val active = item == current
                                        val shape = MaterialTheme.shapes.medium
                                        Column(
                                            Modifier
                                                .weight(1f)
                                                .height(74.dp)
                                                .clip(shape)
                                                .background(
                                                    if (active) palette.selectionBackground.toComposeColor()
                                                    else panelColors().well,
                                                )
                                                .border(
                                                    if (active) 1.5.dp else 1.dp,
                                                    if (active) palette.accent.toComposeColor() else border,
                                                    shape,
                                                )
                                                .clickable(role = Role.Button) { onChoose(item) }
                                                .padding(horizontal = 4.dp, vertical = 8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            PenSilhouette(item, ink, Modifier.size(width = 20.dp, height = 28.dp))
                                            Text(
                                                stringResource(item.labelRes),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                                maxLines = 1,
                                                softWrap = false,
                                                textAlign = TextAlign.Center,
                                                overflow = TextOverflow.Ellipsis,
                                                color = (if (active) palette.selectionForeground else palette.text).toComposeColor(),
                                            )
                                        }
                                    }
                                    repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }

                    PanelCard(padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PanelCaption(stringResource(R.string.caption_width)) {
                                CaptionValue(width.roundToInt().toString())
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                RoundButton(XnotesIcons.minus, stringResource(R.string.decrease), 32.dp) {
                                    setWidth((width - 1f).coerceAtLeast(widthRange.start.toFloat()))
                                }
                                Slider(
                                    value = width.coerceIn(widthRange.start.toFloat(), widthRange.endInclusive.toFloat()),
                                    onValueChange = { setWidth(it) },
                                    valueRange = widthRange.start.toFloat()..widthRange.endInclusive.toFloat(),
                                    modifier = Modifier.weight(1f).height(32.dp),
                                )
                                RoundButton(XnotesIcons.plus, stringResource(R.string.increase), 32.dp) {
                                    setWidth((width + 1f).coerceAtMost(widthRange.endInclusive.toFloat()))
                                }
                            }
                            Box(
                                Modifier.fillMaxWidth().height(44.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(panelColors().well),
                                contentAlignment = Alignment.Center,
                            ) {
                                Canvas(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 24.dp)) {
                                    drawLine(
                                        color = foreground,
                                        start = Offset(0f, size.height / 2),
                                        end = Offset(size.width, size.height / 2),
                                        strokeWidth = (width / widthRange.endInclusive.toFloat()).coerceAtLeast(.08f) * 10.dp.toPx(),
                                        cap = if (tool == Tool.HIGHLIGHTER && squareTip) StrokeCap.Butt else StrokeCap.Round,
                                    )
                                }
                            }
                            if (tool in Tool.PENS || tool == Tool.HIGHLIGHTER) {
                                PenDetailToggle(stringResource(R.string.expand_range), wide) {
                                    wide = it
                                    if (!it) width = ToolConversions.narrowWidth(tool, width.toDouble()).toFloat()
                                    host.updateToolConfig(tool, host.toolConfig(tool).copy(baseWidth = width.toDouble(), expandRange = wide))
                                }
                            }
                        }
                    }

                    PanelCard(padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PanelCaption(stringResource(R.string.caption_colour))
                            val panelLum = palette.panel.toComposeColor().luminance()
                            val ring = if (palette.isDark) Color.White else Color.Black
                            FlowRow(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                host.hostToolbarColors.take(host.hostToolbarColorCount).forEachIndexed { index, rgba ->
                                    val swatch = rgba.toComposeColor()
                                    val lum = swatch.luminance()
                                    val blends = (maxOf(lum, panelLum) + 0.05f) / (minOf(lum, panelLum) + 0.05f) < 1.6f
                                    // A small swatch sits inside a larger touch target for finger and stylus.
                                    Box(
                                        Modifier.size(38.dp).clip(CircleShape).clickable(role = Role.Button) { onSelectColor(index) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            Modifier.size(26.dp)
                                                .then(if (index == host.hostActiveColorIndex) Modifier.border(2.dp, ring, CircleShape) else Modifier)
                                                .padding(3.dp)
                                                .then(if (blends) Modifier.border(1.dp, palette.textDim.toComposeColor(), CircleShape) else Modifier)
                                                .clip(CircleShape)
                                                .background(swatch),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    PanelCard(padding = PaddingValues(0.dp)) {
                        Row(
                            Modifier.fillMaxWidth().height(44.dp)
                                .clickable(role = Role.Button) { advanced = !advanced }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.toolbar_pen_advanced_settings),
                                color = palette.accent.toComposeColor(),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                            androidx.compose.material3.Icon(
                                if (advanced) XnotesIcons.chevronUp else XnotesIcons.chevronDown,
                                null,
                                tint = palette.accent.toComposeColor(),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    if (advanced) {
                        // Every change keeps the tool's other fields: no default-value reset.
                        PanelCard(padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                PenDetailToggle(stringResource(R.string.caption_scale), scale) {
                                    scale = it
                                    host.updateToolConfig(tool, host.toolConfig(tool).copy(scale = it))
                                }
                                if (tool == Tool.PEN || tool == Tool.CALLIGRAPHY || tool == Tool.SPEED || tool == Tool.TAPER) {
                                    PenDetailToggle(stringResource(R.string.caption_pressure), pressure) {
                                        pressure = it
                                        host.updateToolConfig(tool, host.toolConfig(tool).copy(pressureEnabled = it))
                                    }
                                    if (pressure) {
                                        PenDetailSlider(stringResource(R.string.caption_sensitivity), sensitivity, 0f..100f) {
                                            sensitivity = it
                                            host.updateToolConfig(
                                                tool, host.toolConfig(tool).copy(
                                                    pressureMinFactor = ToolConversions.sensitivityToMinFactor(it.toDouble()),
                                                ),
                                            )
                                        }
                                    }
                                }
                                when (tool) {
                                    Tool.CALLIGRAPHY ->
                                        PenDetailSlider(stringResource(R.string.caption_multiplier), multiplier, 1f..5f) {
                                            multiplier = it
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(
                                                directionStrength = ToolConversions.multiplierToDirectionStrength(it.toDouble()),
                                            ))
                                        }
                                    Tool.SPEED -> {
                                        PenDetailSlider(stringResource(R.string.caption_thinning), speed, 0f..100f) {
                                            speed = it
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(
                                                speedStrength = ToolConversions.speedToStrength(it.toDouble()),
                                            ))
                                        }
                                        PenDetailSlider(stringResource(R.string.caption_smoothing), smoothing, 0f..100f) {
                                            smoothing = it
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(
                                                speedSmoothing = ToolConversions.smoothingToBlur(it.toDouble()),
                                            ))
                                        }
                                        PenDetailSlider(stringResource(R.string.caption_top_speed), topSpeed, 0f..100f) {
                                            topSpeed = it
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(
                                                speedTop = ToolConversions.topSpeedToDpPerMs(it.toDouble()),
                                            ))
                                        }
                                    }
                                    Tool.TAPER ->
                                        PenDetailSlider(stringResource(R.string.caption_tip_width), tipWidth, 0f..100f) {
                                            tipWidth = it
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(taperMinFactor = it.toDouble() / 100.0))
                                        }
                                    Tool.DASHED -> {
                                        PenDetailSlider(stringResource(R.string.caption_dash), dash, 2f..40f) {
                                            dash = it
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(dashLength = it.toDouble()))
                                        }
                                        PenDetailSlider(stringResource(R.string.caption_gap), gap, 2f..40f) {
                                            gap = it
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(dashGap = it.toDouble()))
                                        }
                                    }
                                    Tool.HIGHLIGHTER -> {
                                        MenuSegmented(
                                            listOf(stringResource(R.string.tip_round), stringResource(R.string.tip_square)),
                                            if (squareTip) 1 else 0,
                                        ) {
                                            squareTip = it == 1
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(highlighterSquareTip = squareTip))
                                        }
                                        PenDetailSlider(stringResource(R.string.caption_intensity), highlighterIntensity, 10f..100f) {
                                            highlighterIntensity = it
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(
                                                highlighterAlpha = ToolConversions.intensityToHighlighterAlpha(it.toDouble()),
                                            ))
                                        }
                                        PenDetailToggle(stringResource(R.string.caption_straight_line), straight) {
                                            straight = it
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(straightLine = it))
                                        }
                                        PenDetailToggle(stringResource(R.string.caption_inverse), inverse) {
                                            inverse = it
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(highlighterInverse = it))
                                        }
                                        PenDetailToggle(stringResource(R.string.caption_keep_behind), behind) {
                                            behind = it
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(highlighterBehind = it))
                                        }
                                    }
                                    else -> Unit
                                }
                                if (tool != Tool.HIGHLIGHTER || !straight) {
                                    PenDetailToggle(stringResource(R.string.caption_stabilization), steady) {
                                        steady = it
                                        host.updateToolConfig(tool, host.toolConfig(tool).copy(stabilize = it))
                                    }
                                    if (steady) {
                                        PenDetailSlider(stringResource(R.string.caption_strength), steadyStrength, 0f..100f) {
                                            steadyStrength = it
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(
                                                stabilizeTrail = ToolConversions.strengthToTrail(it.toDouble()),
                                            ))
                                        }
                                        PenDetailSlider(stringResource(R.string.caption_crossover), crossover, 0f..100f) {
                                            crossover = it
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(
                                                stabilizeCrossover = ToolConversions.dpPerSToCrossover(it.toDouble()),
                                            ))
                                        }
                                    }
                                }
                                if (tool in Tool.PENS) {
                                    PenDetailToggle(stringResource(R.string.caption_circle_lasso), circle) {
                                        circle = it
                                        host.updateToolConfig(Tool.LASSO, host.toolConfig(Tool.LASSO).copy(circleLasso = it))
                                    }
                                }
                                val hasGlow = tool != Tool.HIGHLIGHTER && tool != Tool.DASHED
                                if (tool != Tool.HIGHLIGHTER && !(hasGlow && neon)) {
                                    PenDetailToggle(stringResource(R.string.caption_opacity), faded) {
                                        faded = it
                                        host.updateToolConfig(tool, host.toolConfig(tool).copy(
                                            opacityEnabled = it,
                                            opacity = ToolConversions.percentToOpacity(opacity.toDouble()),
                                        ))
                                    }
                                    if (faded) {
                                        PenDetailSlider(stringResource(R.string.caption_intensity), opacity, 10f..100f) {
                                            opacity = it
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(
                                                opacityEnabled = faded,
                                                opacity = ToolConversions.percentToOpacity(it.toDouble()),
                                            ))
                                        }
                                    }
                                }
                                if (hasGlow) {
                                    PenDetailToggle(stringResource(R.string.caption_neon), neon) {
                                        neon = it
                                        host.updateToolConfig(tool, host.toolConfig(tool).copy(neon = it))
                                    }
                                    if (neon) {
                                        PenDetailSlider(stringResource(R.string.caption_glow_intensity), neonIntensity, 0f..100f) {
                                            neonIntensity = it
                                            host.updateToolConfig(tool, host.toolConfig(tool).copy(
                                                neonStrength = ToolConversions.intensityToNeonStrength(it.toDouble()),
                                            ))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PenDetailToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    PanelToggle(label, checked, onChange)
}

@Composable
private fun PenDetailSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    PanelSlider(
        label = label,
        value = value.roundToInt().toString(),
        position = value.coerceIn(range.start, range.endInclusive),
        range = range,
        onChange = onChange,
    )
}
