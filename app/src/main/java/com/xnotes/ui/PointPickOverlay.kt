package com.xnotes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/**
 * Overlay for the two-step coordinate-link picker: a hint explaining that any page can be
 * navigated by dragging, scrolling or zooming, then a red X to cancel and a green check to
 * accept the placed marker. The marker itself is painted by the canvas overlay.
 */
@Composable
internal fun PointPickOverlay(editor: Editor) {
    if (!editor.pointPickActive) return
    BackHandler { editor.cancelPointPick() }
    val palette = LocalPalette.current
    val pending = editor.pointPickPending
    val hint = when {
        pending == null -> stringResource(if (editor.canvasOpen) R.string.point_pick_hint_canvas else R.string.point_pick_hint)
        pending.canvas -> stringResource(R.string.point_pick_selected_canvas)
        else -> stringResource(R.string.point_pick_selected, pending.page + 1)
    }
    val shape = MaterialTheme.shapes.large
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .padding(start = 16.dp, end = 16.dp, top = 72.dp)
                .widthIn(max = 440.dp)
                .clip(shape)
                .background(panelColors().sheet)
                .border(1.dp, palette.border.toComposeColor(), shape)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val cancelLabel = stringResource(R.string.point_pick_cancel)
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(palette.danger.toComposeColor())
                        .clickable(role = Role.Button, onClick = { editor.cancelPointPick() }),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(XnotesIcons.close, cancelLabel, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Text(
                    hint,
                    color = palette.text.toComposeColor(),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.weight(1f),
                )
                val confirmLabel = stringResource(R.string.point_pick_confirm)
                val ready = pending != null
                val green = Color(0xFF2E7D32)
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (ready) green else palette.border.toComposeColor())
                        .clickable(enabled = ready, role = Role.Button, onClick = { editor.confirmPointPick() }),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        XnotesIcons.check,
                        confirmLabel,
                        tint = if (ready) Color.White else palette.textDim.toComposeColor(),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
