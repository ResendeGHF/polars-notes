package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.Rgba
import com.xnotes.paint.PaintTextureKind
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlin.math.roundToInt

@Composable
private fun textureLabel(kind: PaintTextureKind): String = when (kind) {
    PaintTextureKind.PAPER -> stringResource(R.string.paint_texture_paper)
    PaintTextureKind.CANVAS -> stringResource(R.string.paint_texture_canvas)
    PaintTextureKind.LINEN -> stringResource(R.string.paint_texture_linen)
    PaintTextureKind.NOISE -> stringResource(R.string.paint_texture_noise)
    PaintTextureKind.DOTS -> stringResource(R.string.paint_texture_dots)
    PaintTextureKind.STRIPES -> stringResource(R.string.paint_texture_stripes)
    PaintTextureKind.CROSSHATCH -> stringResource(R.string.paint_texture_crosshatch)
    PaintTextureKind.HEX -> stringResource(R.string.paint_texture_hex)
    PaintTextureKind.GRID -> stringResource(R.string.paint_texture_grid)
}

@Composable
private fun blendLabel(blend: String): String = when (blend) {
    "normal" -> stringResource(R.string.paint_blend_normal)
    "multiply" -> stringResource(R.string.filter_multiply)
    "screen" -> stringResource(R.string.filter_screen)
    "overlay" -> stringResource(R.string.paint_blend_overlay)
    "lighten" -> stringResource(R.string.paint_blend_lighten)
    "add" -> stringResource(R.string.paint_blend_add)
    else -> blend
}

/** Places a procedural texture as a new layer (optionally inside the active selection). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PaintTextureDialog(
    color: Rgba,
    onDismiss: () -> Unit,
    onAdd: (PaintTextureKind, Float, Float, String, String) -> Unit,
) {
    val palette = LocalPalette.current
    val dim = palette.textDim.toComposeColor()
    var kind by remember { mutableStateOf(PaintTextureKind.PAPER) }
    var scale by remember { mutableFloatStateOf(1f) }
    var opacity by remember { mutableFloatStateOf(0.6f) }
    var blend by remember { mutableStateOf("overlay") }
    val layerName = stringResource(R.string.paint_texture_layer, textureLabel(kind))
    SheetDialog(
        title = stringResource(R.string.paint_texture_title),
        text = stringResource(R.string.paint_texture_hint),
        onDismiss = onDismiss,
        width = 380.dp,
        gap = 10.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), onClick = onDismiss)
                DialogButton(
                    stringResource(R.string.paint_texture_add),
                    kind = ButtonKind.CONFIRM,
                    onClick = { onAdd(kind, scale, opacity, blend, layerName) },
                )
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.paint_texture_kind), color = dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (k in PaintTextureKind.entries) {
                    ModeChip(textureLabel(k), selected = k == kind) { kind = k }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.size(20.dp).clip(RoundedCornerShape(5.dp))
                        .background(color.toComposeColor())
                        .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(5.dp)),
                )
                Text(stringResource(R.string.paint_texture_uses_colour), color = dim, fontSize = 12.sp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.paint_texture_scale), color = dim, fontSize = 12.sp, modifier = Modifier.width(64.dp))
                    StepSlider(
                        value = scale,
                        onValueChange = { scale = it.coerceIn(0.5f, 4f) },
                        valueRange = 0.5f..4f,
                        colors = SliderDefaults.colors(),
                        modifier = Modifier.weight(1f).height(28.dp),
                    )
                    Text(
                        "${(scale * 100f).roundToInt()}%",
                        color = palette.text.toComposeColor(), fontSize = 11.sp, textAlign = TextAlign.End,
                        modifier = Modifier.width(44.dp),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.paint_opacity), color = dim, fontSize = 12.sp, modifier = Modifier.width(64.dp))
                    StepSlider(
                        value = opacity * 100f,
                        onValueChange = { opacity = (it / 100f).coerceIn(0.05f, 1f) },
                        valueRange = 5f..100f,
                        colors = SliderDefaults.colors(),
                        modifier = Modifier.weight(1f).height(28.dp),
                    )
                    Text(
                        "${(opacity * 100f).roundToInt()}%",
                        color = palette.text.toComposeColor(), fontSize = 11.sp, textAlign = TextAlign.End,
                        modifier = Modifier.width(44.dp),
                    )
                }
            }
            Text(stringResource(R.string.paint_blend), color = dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (b in listOf("normal", "multiply", "screen", "overlay", "lighten", "add")) {
                    ModeChip(blendLabel(b), selected = blend == b) { blend = b }
                }
            }
            Text(
                stringResource(R.string.paint_texture_selection_hint),
                color = dim, fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            )
        }
    }
}
