package com.xnotes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.tools.ToolbarEntry
import com.xnotes.core.tools.ToolbarGeometry
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlin.math.roundToInt

/**
 * Size controls for the selected bar only. Null leaves the bar at its natural size. Sliding any
 * control creates an explicit override; Reset returns to auto.
 */
@Composable
internal fun ToolbarGeometryControls(
    geometry: ToolbarGeometry,
    onChange: (ToolbarGeometry) -> Unit,
) {
    val screen = LocalConfiguration.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ToolbarMeasure("Width", geometry.widthDp, screen.screenWidthDp.coerceIn(48, 1200), 48, 1200) {
            onChange(geometry.copy(widthDp = it))
        }
        ToolbarMeasure("Height", geometry.heightDp, 56, 48, 800) {
            onChange(geometry.copy(heightDp = it))
        }
        ToolbarMeasure("Padding", geometry.paddingDp, 4, 0, 32) {
            onChange(geometry.copy(paddingDp = it))
        }
        ToolbarMeasure("Spacing", geometry.spacingDp, 2, 0, 32) {
            onChange(geometry.copy(spacingDp = it))
        }
        ToolbarMeasure("Button size", geometry.elementSizeDp, 42, 28, 72) {
            onChange(geometry.copy(elementSizeDp = it))
        }
    }
}

@Composable
private fun ToolbarMeasure(
    title: String,
    value: Int?,
    defaultValue: Int,
    minimum: Int,
    maximum: Int,
    onChange: (Int?) -> Unit,
) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(top = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                color = palette.text.toComposeColor(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                value?.let { "$it dp" } ?: "Auto",
                color = if (value == null) palette.textDim.toComposeColor() else palette.accent.toComposeColor(),
                fontSize = 12.5.sp,
                modifier = Modifier.padding(end = 4.dp),
            )
            TextButton(
                enabled = value != null,
                onClick = { onChange(null) },
                modifier = Modifier.padding(start = 2.dp),
            ) {
                Text("Auto", fontSize = 12.sp)
            }
        }
        Slider(
            value = (value ?: defaultValue).coerceIn(minimum, maximum).toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = minimum.toFloat()..maximum.toFloat(),
            modifier = Modifier.fillMaxWidth().padding(top = 0.dp),
        )
    }
}

/** A preview tool can have its own button size, without resizing other occurrences. */
@Composable
internal fun ToolbarEntrySizeControls(
    entry: ToolbarEntry?,
    defaultSizeDp: Int,
    onChange: (Int?) -> Unit,
) {
    if (entry == null) {
        Text(
            "Tap a tool in Elements or in the preview to select it and resize only that tool.",
            color = LocalPalette.current.textDim.toComposeColor(),
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
        )
        return
    }
    val palette = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(entry.item.labelRes),
            color = palette.text.toComposeColor(),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
        )
        Text(
            toolbarItemDescription(entry.item),
            color = palette.textDim.toComposeColor(),
            fontSize = 12.sp,
            lineHeight = 16.sp,
            modifier = Modifier.weight(1f),
        )
    }
    val isSpacer = entry.item == com.xnotes.core.tools.ToolbarItem.SPACER
    ToolbarMeasure(
        title = if (isSpacer) "Space between elements" else "Individual size",
        value = entry.sizeDp,
        defaultValue = if (isSpacer) ToolbarEntry.DEFAULT_SPACER_DP else defaultSizeDp.coerceIn(28, 72),
        minimum = if (isSpacer) 4 else 28,
        maximum = if (isSpacer) 320 else 72,
        onChange = onChange,
    )
}
