package com.xnotes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.tools.ToolbarGeometry
import com.xnotes.core.tools.ToolbarScale
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/** Presentation only: the caller validates placement and persists changes to the active profile. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ToolbarAppearanceSettings(
    geometry: ToolbarGeometry,
    onGeometryChange: (ToolbarGeometry) -> Unit,
    onScaleChange: (ToolbarScale) -> Unit,
) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PanelCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Size preset", color = palette.accent.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    "Sets the base button and icon size. Individual tools can still be resized in Elements.",
                    color = palette.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 17.sp,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((scale, label) in listOf(
                        ToolbarScale.COMPACT to R.string.toolbar_size_compact,
                        ToolbarScale.REGULAR to R.string.toolbar_size_regular,
                        ToolbarScale.COMFORTABLE to R.string.toolbar_size_comfortable,
                    )) {
                        PreferenceChoiceChip(stringResource(label), geometry.scale == scale) {
                            onScaleChange(scale)
                        }
                    }
                }
            }
        }
        PanelCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Dimensions & spacing", color = palette.accent.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    "Leave a control on Auto to follow the preset. Touching a slider sets an explicit size for this toolbar only.",
                    color = palette.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 17.sp,
                )
                ToolbarGeometryControls(geometry = geometry, onChange = onGeometryChange)
            }
        }
    }
}
