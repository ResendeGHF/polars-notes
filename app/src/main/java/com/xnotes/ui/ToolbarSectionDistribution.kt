package com.xnotes.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import com.xnotes.core.tools.ToolbarDistribution
import com.xnotes.core.tools.ToolbarLayout
import com.xnotes.core.tools.ToolbarRegion
import com.xnotes.core.tools.ToolbarSection

/** The natural-size floating bar packs regions together; sized/docked bars keep physical anchors. */
internal fun toolbarCompactRegions(layout: ToolbarLayout, floating: Boolean, explicitLengthDp: Int?): Boolean =
    layout.distribution == ToolbarDistribution.REGIONS && floating && explicitLengthDp == null

internal val LocalCompactToolbarRegions = staticCompositionLocalOf { false }

/** One Start/Center/End region's measured span along the toolbar's main axis. */
internal data class ToolbarRegionBox(val offset: Int, val size: Int)

/**
 * Split [available] main-axis pixels between the present Start/Center/End regions.
 *
 * Regions that fit keep their natural size. When the total does not fit, the smaller regions keep
 * everything they need and the remaining space is divided evenly among the larger ones (max-min
 * fair allocation): a crowded center can therefore use the space left by one or two edge tools
 * instead of being capped at half the bar.
 */
internal fun allocateToolbarRegions(available: Int, desired: IntArray, present: BooleanArray): IntArray {
    val capacity = available.coerceAtLeast(0)
    val want = IntArray(desired.size) { index ->
        if (present.getOrElse(index) { false }) desired[index].coerceAtLeast(0) else 0
    }
    if (want.sum() <= capacity) return want
    val out = IntArray(desired.size)
    var remaining = capacity
    val order = want.indices.filter { want[it] > 0 }.sortedBy { want[it] }
    var at = 0
    while (at < order.size) {
        val left = order.size - at
        val share = remaining / left
        val index = order[at]
        if (want[index] <= share) {
            out[index] = want[index]
            remaining -= want[index]
            at++
        } else {
            var extra = remaining - share * left
            for (j in at until order.size) {
                val slot = order[j]
                out[slot] = share + if (extra > 0) 1 else 0
                if (extra > 0) extra--
            }
            remaining = 0
            break
        }
    }
    return out
}

/**
 * Place Start at the start, End at the end and Center at the physical midpoint, clamped only when
 * a wide edge group would collide with it. All sizes come from [allocateToolbarRegions].
 */
internal fun placeToolbarRegions(available: Int, desired: IntArray, present: BooleanArray): Array<ToolbarRegionBox> {
    val width = available.coerceAtLeast(0)
    val sizes = allocateToolbarRegions(width, desired, present)
    val boxes = Array(ToolbarRegion.entries.size) { ToolbarRegionBox(0, 0) }
    val hasStart = present.getOrElse(ToolbarRegion.START.ordinal) { false }
    val hasCenter = present.getOrElse(ToolbarRegion.CENTER.ordinal) { false }
    val hasEnd = present.getOrElse(ToolbarRegion.END.ordinal) { false }
    val startSize = sizes[ToolbarRegion.START.ordinal]
    val centerSize = sizes[ToolbarRegion.CENTER.ordinal]
    val endSize = sizes[ToolbarRegion.END.ordinal]
    if (hasStart) boxes[ToolbarRegion.START.ordinal] = ToolbarRegionBox(0, startSize)
    if (hasEnd) {
        boxes[ToolbarRegion.END.ordinal] = ToolbarRegionBox((width - endSize).coerceAtLeast(0), endSize)
    }
    if (hasCenter) {
        val lower = if (hasStart) startSize else 0
        val upperRaw = if (hasEnd) width - endSize - centerSize else width - centerSize
        val upper = upperRaw.coerceAtLeast(lower)
        val preferred = (width - centerSize) / 2
        boxes[ToolbarRegion.CENTER.ordinal] = ToolbarRegionBox(preferred.coerceIn(lower, upper), centerSize)
    }
    return boxes
}

/**
 * One section is the indivisible group: its one to three lanes stay together.
 * Automatic floating bars pack Start/Center/End groups in order without artificial gaps.
 * Sized/docked bars keep physical anchors and share the available space by content need: edge
 * groups take only what they use and the center can take the rest before any group scrolls.
 * Side toolbars use the identical algorithm on the vertical axis.
 */
@Composable
internal fun ToolbarSections(
    layout: ToolbarLayout,
    sectionContent: @Composable (Int, ToolbarSection) -> Unit,
) {
    val visible = layout.sections.withIndex().filter { it.value.hasVisible }
    if (layout.distribution == ToolbarDistribution.CONTINUOUS || LocalCompactToolbarRegions.current) {
        // In compact floating bars, group labels still determine order, not fixed-width slots.
        val arranged = if (layout.distribution == ToolbarDistribution.CONTINUOUS) visible
            else toolbarCompactRegionSections(layout)
        arranged.forEachIndexed { visual, indexed ->
            if (visual > 0) Separator()
            sectionContent(indexed.index, indexed.value)
        }
        return
    }
    if (visible.isEmpty()) return
    val vertical = LocalBar.current.vertical
    val groups = toolbarRegionGroups(layout)
    val regions = ToolbarRegion.entries.filter { groups.getValue(it).isNotEmpty() }
    Layout(
        modifier = if (vertical) Modifier.fillMaxHeight() else Modifier.fillMaxWidth(),
        content = {
            for (region in regions) key(region) {
                RegionContent(region, groups.getValue(region), vertical, sectionContent)
            }
        },
    ) { measurables, constraints ->
        val present = BooleanArray(ToolbarRegion.entries.size)
        val desired = IntArray(ToolbarRegion.entries.size)
        regions.forEachIndexed { index, region ->
            present[region.ordinal] = true
            val measurable = measurables[index]
            desired[region.ordinal] = if (vertical) {
                measurable.maxIntrinsicHeight(
                    if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity,
                )
            } else {
                measurable.maxIntrinsicWidth(
                    if (constraints.hasBoundedHeight) constraints.maxHeight else Constraints.Infinity,
                )
            }
        }
        val rawAvailable = if (vertical) constraints.maxHeight else constraints.maxWidth
        val bounded = rawAvailable != Constraints.Infinity
        val boxes = placeToolbarRegions(
            if (bounded) rawAvailable else desired.sum(),
            desired,
            present,
        )
        val placeables = regions.mapIndexed { index, region ->
            val box = boxes[region.ordinal]
            val childConstraints = if (vertical) {
                constraints.copy(minHeight = box.size, maxHeight = box.size, minWidth = 0)
            } else {
                constraints.copy(minWidth = box.size, maxWidth = box.size, minHeight = 0)
            }
            measurables[index].measure(childConstraints)
        }
        val contentEnd = boxes.maxOfOrNull { it.offset + it.size } ?: 0
        val layoutWidth = if (vertical) {
            (placeables.maxOfOrNull { it.width } ?: 0).coerceIn(constraints.minWidth, constraints.maxWidth)
        } else {
            if (bounded) constraints.maxWidth else contentEnd.coerceIn(constraints.minWidth, constraints.maxWidth)
        }
        val layoutHeight = if (vertical) {
            if (bounded) constraints.maxHeight else contentEnd.coerceIn(constraints.minHeight, constraints.maxHeight)
        } else {
            (placeables.maxOfOrNull { it.height } ?: 0).coerceIn(constraints.minHeight, constraints.maxHeight)
        }
        layout(layoutWidth, layoutHeight) {
            regions.forEachIndexed { index, region ->
                val box = boxes[region.ordinal]
                val placeable = placeables[index]
                if (vertical) {
                    placeable.placeRelative((layoutWidth - placeable.width) / 2, box.offset)
                } else {
                    placeable.placeRelative(box.offset, (layoutHeight - placeable.height) / 2)
                }
            }
        }
    }
}

/** One region's content, scrollable only when its allocated span is smaller than its natural size. */
@Composable
private fun RegionContent(
    region: ToolbarRegion,
    group: List<IndexedValue<ToolbarSection>>,
    vertical: Boolean,
    sectionContent: @Composable (Int, ToolbarSection) -> Unit,
) {
    if (vertical) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).clipToBounds(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            group.forEachIndexed { index, indexed ->
                if (index > 0) Separator()
                sectionContent(indexed.index, indexed.value)
            }
        }
    } else {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).clipToBounds(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            group.forEachIndexed { index, indexed ->
                if (index > 0) Separator()
                sectionContent(indexed.index, indexed.value)
            }
        }
    }
}

/** The preview and live toolbars consume the same stable, original section indices.
 * Empty and hidden sections remain editable but never claim visible toolbar space. */
internal fun toolbarCompactRegionSections(layout: ToolbarLayout): List<IndexedValue<ToolbarSection>> =
    layout.sections.withIndex().filter { it.value.hasVisible }.sortedBy { it.value.region.ordinal }

internal fun toolbarRegionGroups(layout: ToolbarLayout): Map<ToolbarRegion, List<IndexedValue<ToolbarSection>>> {
    val visible = layout.sections.withIndex().filter { it.value.hasVisible }
    return ToolbarRegion.entries.associateWith { region ->
        visible.filter { it.value.region == region }
    }
}
