package com.xnotes.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/**
 * A floating, movable, resizable reference image window drawn above the paint canvas. Touches on
 * the window are consumed so they never draw on the artwork below.
 */
@Composable
internal fun FloatingReferenceWindow(
    bitmap: Bitmap,
    xDp: Float,
    yDp: Float,
    widthDp: Float,
    heightDp: Float,
    parentSize: IntSize,
    onDrag: (Float, Float) -> Unit,
    onResizeDrag: (Float, Float) -> Unit,
    onClose: () -> Unit,
) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val densityValue = density.density
    val shape = RoundedCornerShape(12.dp)
    val parentW = with(density) { parentSize.width.toDp().value }
    val parentH = with(density) { parentSize.height.toDp().value }
    val safeWidth = widthDp.coerceIn(80f, parentW.coerceAtLeast(80f))
    val safeHeight = heightDp.coerceIn(80f, parentH.coerceAtLeast(80f))
    val safeX = xDp.coerceIn(0f, (parentW - safeWidth).coerceAtLeast(0f))
    val safeY = yDp.coerceIn(0f, (parentH - safeHeight).coerceAtLeast(0f))
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val panel = palette.panel.toComposeColor()
    val border = palette.border.toComposeColor()
    val header = palette.surface.toComposeColor()
    val text = palette.text.toComposeColor()
    val dim = palette.textDim.toComposeColor()

    Box(
        Modifier
            .offset { IntOffset(with(density) { safeX.dp.roundToPx() }, with(density) { safeY.dp.roundToPx() }) }
            .size(safeWidth.dp, safeHeight.dp)
            .shadow(8.dp, shape)
            .clip(shape)
            .background(panel)
            .border(1.dp, border, shape),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .background(header)
                    .pointerInput(densityValue) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onDrag(dragAmount.x / densityValue, dragAmount.y / densityValue)
                        }
                    }
                    .padding(start = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(XnotesIcons.grip, null, tint = dim, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    stringResource(R.string.paint_reference_window_title),
                    color = text,
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(role = Role.Button, onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(XnotesIcons.close, stringResource(R.string.paint_reference_window_close), tint = dim, modifier = Modifier.size(14.dp))
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(palette.bg.toComposeColor())
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val e = awaitPointerEvent()
                                e.changes.forEach { it.consume() }
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = image,
                    contentDescription = stringResource(R.string.paint_reference_window_title),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .size(28.dp)
                .clip(RoundedCornerShape(topStart = 8.dp))
                .background(Color.Black.copy(alpha = 0.28f))
                .pointerInput(densityValue) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onResizeDrag(dragAmount.x / densityValue, dragAmount.y / densityValue)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(XnotesIcons.resize, stringResource(R.string.paint_reference_window_resize), tint = Color.White, modifier = Modifier.size(13.dp))
        }
    }
}

