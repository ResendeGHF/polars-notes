package com.xnotes.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xnotes.R
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolConversions
import com.xnotes.core.tools.ToolbarItem
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlin.math.roundToInt

/**
 * One Samsung Notes-inspired panel, shared by note and canvas; all controls update the
 * SAME ToolConfig used by the existing per-tool popup. The advanced section expands in-place
 * and adapts to the selected pen. No nested tool-settings window.
 */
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
    val surface = palette.panel.toComposeColor()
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

    DropdownMenu(expanded = true, onDismissRequest = onDismiss, containerColor = surface) {
        val onGlass = com.xnotes.ui.glass.LocalOnGlass.current
        val card = if (onGlass) panelColors().card else palette.surface.toComposeColor()
        val well = if (onGlass) panelColors().well else palette.selectionBackground.toComposeColor()
        Column(
            Modifier
                .width(360.dp)
                .then(if (sheetScrolls) Modifier else Modifier.heightIn(max = 510.dp).verticalScroll(rememberScrollState()))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.toolbar_unified_pen),
                    color = foreground,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(com.xnotes.ui.icons.XnotesIcons.close, contentDescription = stringResource(R.string.cancel))
                }
            }
            HorizontalDivider(color = border)
            Text("Pens", color = palette.textDim.toComposeColor(),
                style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items.forEach { item ->
                    val active = item == current
                    Column(
                        Modifier
                            // Wide enough for the longest pen names (Calligraphy, Highlighter,
                            // Marca-texto) to stay on one line instead of breaking mid-word.
                            .width(88.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(if (active) palette.selectionBackground.toComposeColor() else card)
                            .border(
                                if (active) 1.5.dp else 1.dp,
                                if (active) palette.accent.toComposeColor() else border,
                                MaterialTheme.shapes.medium,
                            )
                            .clickable { onChoose(item) }
                            .padding(horizontal = 4.dp, vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        PenSilhouette(item, ink, Modifier.size(width = 22.dp, height = 31.dp))
                        Text(
                            stringResource(item.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.Center,
                            overflow = TextOverflow.Ellipsis,
                            color = foreground,
                        )
                    }
                }
            }
            HorizontalDivider(color = border)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.caption_width), color = foreground,
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(width.roundToInt().toString(), color = palette.textDim.toComposeColor(),
                    style = MaterialTheme.typography.labelLarge)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    setWidth((width - 1f).coerceAtLeast(widthRange.start.toFloat()))
                }) { Text("−", style = MaterialTheme.typography.titleLarge) }
                Slider(
                    value = width.coerceIn(widthRange.start.toFloat(), widthRange.endInclusive.toFloat()),
                    onValueChange = { setWidth(it) },
                    valueRange = widthRange.start.toFloat()..widthRange.endInclusive.toFloat(),
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = {
                    setWidth((width + 1f).coerceAtMost(widthRange.endInclusive.toFloat()))
                }) { Text("+", style = MaterialTheme.typography.titleLarge) }
            }
            if (tool in Tool.PENS || tool == Tool.HIGHLIGHTER) {
                PenDetailToggle(stringResource(R.string.expand_range), wide) {
                    wide = it
                    if (!it) width = ToolConversions.narrowWidth(tool, width.toDouble()).toFloat()
                    host.updateToolConfig(tool, host.toolConfig(tool).copy(baseWidth = width.toDouble(), expandRange = wide))
                }
            }
            Box(
                Modifier.fillMaxWidth().height(44.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(well),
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
            Text(stringResource(R.string.caption_colour), color = foreground,
                style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val panelLum = palette.panel.toComposeColor().luminance()
                val ring = if (palette.isDark) Color.White else Color.Black
                host.hostToolbarColors.take(host.hostToolbarColorCount).forEachIndexed { index, rgba ->
                    val swatch = rgba.toComposeColor()
                    val lum = swatch.luminance()
                    val blends = (maxOf(lum, panelLum) + 0.05f) / (minOf(lum, panelLum) + 0.05f) < 1.6f
                    // A small swatch sits inside a larger touch target for finger and stylus.
                    Box(
                        Modifier.size(42.dp).clip(CircleShape).clickable { onSelectColor(index) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(28.dp)
                                .then(if (index == host.hostActiveColorIndex) Modifier.border(2.dp, ring, CircleShape) else Modifier)
                                .padding(3.dp)
                                .then(if (blends) Modifier.border(1.dp, palette.textDim.toComposeColor(), CircleShape) else Modifier)
                                .clip(CircleShape)
                                .background(swatch),
                        )
                    }
                }
            }
            HorizontalDivider(color = border)
            TextButton(onClick = { advanced = !advanced }) {
                Text(
                    stringResource(R.string.toolbar_pen_advanced_settings) + if (advanced) "  ▴" else "  ▾",
                    color = palette.accent.toComposeColor(),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            if (advanced) {
                // Every change keeps the tool's other fields: no default-value reset.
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

@Composable
private fun PenDetailToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, color = LocalPalette.current.text.toComposeColor(),
            style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun PenDetailSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = LocalPalette.current.text.toComposeColor(),
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(value.roundToInt().toString(), color = LocalPalette.current.textDim.toComposeColor(),
                style = MaterialTheme.typography.labelMedium)
        }
        Slider(value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange, valueRange = range, modifier = Modifier.fillMaxWidth())
    }
}
