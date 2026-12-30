package com.xnotes.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import com.xnotes.core.workspace.NoteTabs
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/**
 * Independent workspace bar. It depends on tab metadata and actions, not on the page toolbar,
 * canvas, or Editor. A future customizable toolbar host can mount or replace this component.
 */
@Composable
fun NoteTabBar(
    tabs: NoteTabs,
    activeUri: String?,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    // All tabs are equal-width, so the indicator can be positioned arithmetically.
    // Avoid feeding onGloballyPositioned measurements into Compose state each animation frame.
    val highlight = palette.selectionBackground.toComposeColor()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val visibleSlots = visibleTabSlots(maxWidth.value, tabs.tabs.size)
        val tabWidth = maxWidth / visibleSlots
        val activeIndex = tabs.tabs.indexOfFirst { it.uri == activeUri }
        val density = LocalDensity.current
        val selection = tabSelectionBounds(tabWidth.value, activeIndex)
        // Only the capsule's draw position/width animate; tab layout stays fixed so switching tabs
        // never relayouts the whole strip. Fast ease, no spring overshoot.
        val selectionMotion = tween<Float>(160, easing = TOP_BAR_SELECTION_EASE)
        val highlightX by animateFloatAsState(
            with(density) { selection.x.dp.toPx() },
            selectionMotion,
            label = "tabHighlightX",
        )
        val highlightWidth by animateFloatAsState(
            with(density) { selection.width.dp.toPx() },
            selectionMotion,
            label = "tabHighlightWidth",
        )
    Row(
        Modifier.fillMaxWidth()
            // The strip is transparent so the bar's panel color shows through its gaps; every
            // selection background stays its own simple round capsule with no merging.
            .horizontalScroll(rememberScrollState())
            .height(TOP_BAR_HEIGHT)
            .drawBehind {
                if (activeIndex >= 0 && highlightWidth > 0f) {
                    val inset = TOP_BAR_INSET.toPx()
                    drawTopBarSelection(
                        left = highlightX,
                        top = inset,
                        right = highlightX + highlightWidth,
                        bottom = size.height - inset,
                        fill = highlight,
                    )
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.tabs.forEach { tab ->
            key(tab.uri) {
            val tabTint by animateColorAsState(
                targetValue = if (tab.uri == activeUri) palette.selectionForeground.toComposeColor()
                    else palette.textDim.toComposeColor(),
                animationSpec = tween(140, easing = TOP_BAR_SELECTION_EASE),
                label = "tabTint",
            )
            Row(
                Modifier.width(tabWidth)
                    .padding(horizontal = 2.dp)
                    .clip(RoundedCornerShape(8.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f).height(40.dp)
                        .clickable(
                            interactionSource = remember(tab.uri) { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelect(tab.uri) },
                        )
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val isCanvas = com.xnotes.core.util.DocumentKind.ofName(tab.uri.substringBefore('?')) == com.xnotes.core.util.DocumentKind.CANVAS ||
                        com.xnotes.core.util.DocumentKind.ofName(tab.title) == com.xnotes.core.util.DocumentKind.CANVAS
                    Icon(
                        imageVector = if (isCanvas) Icons.Outlined.Gesture else Icons.AutoMirrored.Outlined.Article,
                        contentDescription = if (isCanvas) "Canvas" else "Note",
                        tint = tabTint,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        tabTitle(tab.title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 12.sp,
                        color = tabTint,
                        modifier = Modifier.weight(1f).padding(start = 6.dp),
                    )
                }
                TextButton(onClick = { onClose(tab.uri) }, modifier = Modifier.width(36.dp)) {
                    Text("×", fontSize = 16.sp, color = tabTint)
                }
            }
            }
        }
    }
    }
}

/** A tab's title without its document extension; compiled once instead of per tab per frame. */
private val TAB_EXTENSION = Regex("(?i)\\.(pnote|pcanva|xnote|xcanvas)$")
private fun tabTitle(title: String): String = title.replace(TAB_EXTENSION, "")

/** Equal-width tabs until five fit, but never below 144 dp per visible tab. */
internal fun visibleTabSlots(widthDp: Float, tabCount: Int): Int =
    minOf(tabCount.coerceAtLeast(1), 5, (widthDp / 144f).toInt().coerceAtLeast(1))

/** Stable indicator geometry independent of animation frames and removed-tab measurements. */
internal fun tabHighlightBounds(tabWidthDp: Float, activeIndex: Int): Pair<Float, Float> =
    (activeIndex.coerceAtLeast(0) * tabWidthDp + 2f) to (tabWidthDp - 4f).coerceAtLeast(0f)

internal data class TabSelectionBounds(val x: Float, val width: Float)

/** Capsule bounds for the active tab, inset evenly inside its slot. */
internal fun tabSelectionBounds(
    tabWidthDp: Float,
    activeIndex: Int,
): TabSelectionBounds {
    val (baseX, baseWidth) = tabHighlightBounds(tabWidthDp, activeIndex)
    return TabSelectionBounds(baseX, baseWidth)
}
