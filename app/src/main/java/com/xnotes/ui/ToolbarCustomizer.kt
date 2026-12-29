package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.DesignServices
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.tools.ToolbarDistribution
import com.xnotes.core.tools.ToolbarItem
import com.xnotes.core.tools.ToolbarRegion
import com.xnotes.core.tools.ToolbarLayout
import com.xnotes.core.tools.ToolbarSection
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/**
 * Inline toolbar editor: a single continuous layer list or Start/Center/End columns.
 * Each section is a draggable card containing one to three lanes of draggable tool rows.
 * Gesture ghosts and edge scrolling are hoisted to PreferencesPane to avoid clipping.
 */
@Composable
fun ToolbarCustomizerBody(
    layout: ToolbarLayout,
    availableItems: Set<ToolbarItem>,
    dragItem: Pair<Int, Int>?,
    selectedEntry: Pair<Int, Int>?,
    dropTarget: Triple<Int, Int, Int>?,
    dragRegionTarget: ToolbarRegion?,
    dragSection: Int?,
    sectionDropTarget: ToolbarSectionTarget?,
    chipBounds: MutableMap<Pair<Int, Int>, Rect>,
    laneBounds: MutableMap<Pair<Int, Int>, Rect>,
    sectionBounds: MutableMap<Int, Rect>,
    sectionGrabBounds: MutableMap<Int, Rect>,
    regionBounds: MutableMap<ToolbarRegion, Rect>,
    onToggle: (Int, Int) -> Unit,
    onSelect: (Int, Int) -> Unit,
    onRemoveItem: (Int, Int) -> Unit,
    onAddItem: (Int, Int, ToolbarItem) -> Unit,
    onLanesChange: (Int, Int) -> Unit,
    onRegionChange: (Int, ToolbarRegion) -> Unit,
    onDelete: (Int) -> Unit,
    onAdd: (Int, ToolbarRegion) -> Unit,
    onDragStart: (Int, Int, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: () -> Unit,
    onCancel: () -> Unit,
    onSectionDragStart: (Int, Offset) -> Unit,
    onSectionDrag: (Offset) -> Unit,
    onSectionDrop: () -> Unit,
    onSectionCancel: () -> Unit,
) {
    val palette = LocalPalette.current
    val dragging = dragItem != null
    val draggingSection = dragSection != null
    val groups: List<ToolbarRegion?> = if (layout.distribution == ToolbarDistribution.REGIONS)
        ToolbarRegion.entries else listOf(null)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Keep every layer readable on phones: scroll the three columns instead of squeezing them.
        val compactColumns = layout.distribution == ToolbarDistribution.REGIONS && maxWidth < 720.dp
        Row(Modifier.fillMaxWidth().then(if (compactColumns) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        groups.forEach { region ->
            Column(
                (if (compactColumns) Modifier.width(260.dp) else Modifier.weight(1f)).then(if (region != null)
                    Modifier.onGloballyPositioned { regionBounds[region] = it.boundsInRoot() }
                        .border(1.dp, (if (dragging && dragRegionTarget == region) palette.accent else palette.border)
                            .toComposeColor(), MaterialTheme.shapes.medium).padding(10.dp)
                    else Modifier),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
            if (region != null) {
                Text(
                    stringResource(when (region) {
                        ToolbarRegion.START -> R.string.toolbar_region_start
                        ToolbarRegion.CENTER -> R.string.toolbar_region_center
                        ToolbarRegion.END -> R.string.toolbar_region_end
                    }),
                    color = palette.text.toComposeColor(), style = MaterialTheme.typography.titleSmall,
                )
            }
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
        layout.sections.forEachIndexed { sec, section ->
            if (region != null && section.region != region) return@forEachIndexed
            if (draggingSection && sectionDropTarget == ToolbarSectionTarget(region ?: ToolbarRegion.START, sec)) SectionCaret()
            val shownCount = section.entries.count { it.visible }
            SectionCard(
                label = "Section ${sec + 1}  ·  $shownCount shown",
                canDelete = layout.sections.size > 1,
                lanes = section.lanes,
                region = section.region,
                regionsEnabled = region != null,
                onLanesChange = { onLanesChange(sec, it) },
                onRegionChange = { onRegionChange(sec, it) },
                targeted = dragging && dropTarget?.first == sec,
                dimmed = dragSection == sec,
                onDelete = { onDelete(sec) },
                onBounds = { sectionBounds[sec] = it },
                onGrabBounds = { sectionGrabBounds[sec] = it },
                onGrabDragStart = { onSectionDragStart(sec, it) },
                onGrabDrag = onSectionDrag,
                onGrabDrop = onSectionDrop,
                onGrabCancel = onSectionCancel,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    repeat(section.lanes) { lane ->
                        val cells = section.entries.withIndex().filter { it.value.lane == lane }
                        val laneShape = RoundedCornerShape(8.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { laneBounds[sec to lane] = it.boundsInRoot() }
                                .clip(laneShape)
                                .background(panelColors().well)
                                .border(
                                    1.dp,
                                    (if (dragging && dropTarget?.first == sec && dropTarget.second == lane)
                                        palette.accent else palette.border).toComposeColor(),
                                    laneShape,
                                )
                                .padding(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (section.lanes > 1) {
                                Text(
                                    "Lane ${lane + 1}",
                                    color = palette.textDim.toComposeColor(),
                                    fontSize = 10.5.sp,
                                    fontWeight = MaterialTheme.typography.labelSmall.fontWeight,
                                    modifier = Modifier.padding(start = 4.dp, top = 1.dp),
                                )
                            }
                            if (cells.isEmpty()) {
                                Text(
                                    stringResource(R.string.drop_here),
                                    color = palette.textDim.toComposeColor(),
                                    fontSize = 11.5.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                                )
                            }
                            cells.forEach { (idx, entry) ->
                                if (dragging && dropTarget == Triple(sec, lane, idx)) InsertionCaret()
                                ChipCell(
                                    item = entry.item,
                                    visible = entry.visible,
                                    layerStyle = true,
                                    dragging = dragItem == (sec to idx),
                                    selected = selectedEntry == (sec to idx),
                                    onTap = { onSelect(sec, idx) },
                                    onToggle = { onToggle(sec, idx) },
                                    onRemove = { onRemoveItem(sec, idx) },
                                    onDragStart = { local -> onDragStart(sec, idx, local) },
                                    onDrag = onDrag,
                                    onDrop = onDrop,
                                    onCancel = onCancel,
                                    onBounds = { chipBounds[sec to idx] = it },
                                )
                            }
                            if (dragging && dropTarget == Triple(sec, lane, cells.lastOrNull()?.index?.plus(1) ?: section.entries.size)) InsertionCaret()
                            AddItemPicker(
                                items = availableItems.filter { item ->
                                    item == ToolbarItem.COLORS || item == ToolbarItem.SPACER || layout.sections.none { sec ->
                                        sec.entries.any { it.item == item && it.visible }
                                    }
                                },
                                onChoose = { item -> onAddItem(sec, lane, item) },
                            )
                        }
                    }
                }
            }
        }
        if (draggingSection && sectionDropTarget == ToolbarSectionTarget(region ?: ToolbarRegion.START, null)) SectionCaret()
        if (dragging && region != null && dragRegionTarget == region && dropTarget == null) {
            Text("Drop to create a section here", color = palette.accent.toComposeColor(), fontSize = 12.sp)
        }
        AddSectionChip(onClick = { lines -> onAdd(lines, region ?: ToolbarRegion.START) })
            }
            }
        }
        }
    }
}

/**
 * Resolve the drop slot (sectionIndex, entryIndex) for a finger position in root coordinates. The
 * section is the card the finger is inside, else the nearest card. Within it, the first chip the
 * finger sits "before" (an earlier row, or left of its centre on the same row) wins; an empty card
 * takes slot 0. Returns null only when no card has been measured yet.
 */
internal fun toolbarDropTarget(
    layout: ToolbarLayout,
    finger: Offset,
    chipBounds: Map<Pair<Int, Int>, Rect>,
    laneBounds: Map<Pair<Int, Int>, Rect>,
    sectionBounds: Map<Int, Rect>,
): Triple<Int, Int, Int>? {
    var sec = layout.sections.indices.firstOrNull { sectionBounds[it]?.contains(finger) == true } ?: -1
    if (sec < 0) {
        var best = Float.MAX_VALUE
        for (i in layout.sections.indices) {
            val r = sectionBounds[i] ?: continue
            val dx = maxOf(r.left - finger.x, 0f, finger.x - r.right)
            val dy = maxOf(r.top - finger.y, 0f, finger.y - r.bottom)
            val d = dx * dx + dy * dy
            if (d < best) { best = d; sec = i }
        }
    }
    if (sec < 0) return null
    val section = layout.sections[sec]
    val lane = if (section.lanes == 1) 0 else (0 until section.lanes).minByOrNull { row ->
        val r = laneBounds[sec to row] ?: return@minByOrNull Float.MAX_VALUE
        val dx = maxOf(r.left - finger.x, 0f, finger.x - r.right)
        val dy = maxOf(r.top - finger.y, 0f, finger.y - r.bottom)
        dx * dx + dy * dy
    } ?: 0
    val indexed = section.entries.withIndex().filter { it.value.lane == lane }
    if (indexed.isEmpty()) return Triple(sec, lane, section.entries.size)
    fun before(r: Rect): Boolean = finger.y < r.center.y
    for ((idx, _) in indexed) {
        val r = chipBounds[sec to idx] ?: continue
        if (before(r)) return Triple(sec, lane, idx)
    }
    return Triple(sec, lane, indexed.last().index + 1)
}

internal data class ToolbarItemTarget(val region: ToolbarRegion?, val slot: Triple<Int, Int, Int>?)

internal fun toolbarItemDropTarget(
    layout: ToolbarLayout, finger: Offset,
    chipBounds: Map<Pair<Int, Int>, Rect>, laneBounds: Map<Pair<Int, Int>, Rect>,
    sectionBounds: Map<Int, Rect>, regionBounds: Map<ToolbarRegion, Rect>,
): ToolbarItemTarget? {
    if (layout.distribution == ToolbarDistribution.CONTINUOUS) {
        return toolbarDropTarget(layout, finger, chipBounds, laneBounds, sectionBounds)
            ?.let { ToolbarItemTarget(null, it) }
    }
    val region = nearestToolbarRegion(finger, regionBounds) ?: return null
    val withinRegion = sectionBounds.filterKeys { layout.sections.getOrNull(it)?.region == region }
    return ToolbarItemTarget(region, toolbarDropTarget(layout, finger, chipBounds, laneBounds, withinRegion))
}

private fun nearestToolbarRegion(finger: Offset, bounds: Map<ToolbarRegion, Rect>): ToolbarRegion? =
    bounds.entries.minByOrNull { (_, rect) ->
        val dx = maxOf(rect.left - finger.x, 0f, finger.x - rect.right)
        val dy = maxOf(rect.top - finger.y, 0f, finger.y - rect.bottom)
        dx * dx + dy * dy
    }?.key

/** Target column and position before a section; null means append to that column. */
data class ToolbarSectionTarget(val region: ToolbarRegion, val beforeSection: Int? = null)

internal fun toolbarSectionDropTarget(
    layout: ToolbarLayout,
    finger: Offset,
    sectionBounds: Map<Int, Rect>,
    regionBounds: Map<ToolbarRegion, Rect> = emptyMap(),
): ToolbarSectionTarget {
    if (layout.distribution == ToolbarDistribution.CONTINUOUS) {
        val before = layout.sections.indices.firstOrNull { i ->
            sectionBounds[i]?.let { r -> finger.y < r.center.y } == true
        }
        return ToolbarSectionTarget(ToolbarRegion.START, before)
    }
    // A drop can reach an empty region: use the column bounds, not the card bounds.
    val region = nearestToolbarRegion(finger, regionBounds) ?: ToolbarRegion.START
    val before = layout.sections.indices.firstOrNull { index ->
        layout.sections[index].region == region &&
            sectionBounds[index]?.let { finger.y < it.center.y } == true
    }
    return ToolbarSectionTarget(region, before)
}

/**
 * A bordered section box: a header strip (grab area for the section drag) with the delete X at its
 * right, then the tool chips. The header is sized to the chips' width by [SectionCardScaffold] so
 * the strip beside the X fills the whole top edge without forcing the card to the full pane width.
 */
@Composable
private fun SectionCard(
    label: String,
    canDelete: Boolean,
    lanes: Int,
    region: ToolbarRegion,
    regionsEnabled: Boolean,
    onLanesChange: (Int) -> Unit,
    onRegionChange: (ToolbarRegion) -> Unit,
    targeted: Boolean,
    dimmed: Boolean,
    onDelete: () -> Unit,
    onBounds: (Rect) -> Unit,
    onGrabBounds: (Rect) -> Unit,
    onGrabDragStart: (Offset) -> Unit,
    onGrabDrag: (Offset) -> Unit,
    onGrabDrop: () -> Unit,
    onGrabCancel: () -> Unit,
    content: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    var sectionMenuOpen by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.small
    SectionCardScaffold(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (dimmed) 0.35f else 1f)
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .clip(shape)
            .background(if (targeted) palette.accent.toComposeColor().copy(alpha = 0.08f) else panelColors().card)
            .border(1.dp, (if (targeted) palette.accent else palette.border).toComposeColor(), shape)
            .padding(start = 8.dp, top = 3.dp, end = 4.dp, bottom = 8.dp),
        header = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionDragStrip(
                    label = label,
                    // Explicit height: the card is measured with an unbounded max height, so
                    // fillMaxHeight would collapse the grab strip to 0px and nothing could be pressed.
                    modifier = Modifier.weight(1f).height(34.dp),
                    onBounds = onGrabBounds,
                    onDragStart = onGrabDragStart,
                    onDrag = onGrabDrag,
                    onDrop = onGrabDrop,
                    onCancel = onGrabCancel,
                )
                Box {
                    Tooltip("Section options", hint = "Change how many lanes this section has, or pin it to a region.") {
                        IconButton(onClick = { sectionMenuOpen = true }, modifier = Modifier.size(28.dp)) {
                            Icon(
                                XnotesIcons.more, "Section options",
                                tint = palette.textDim.toComposeColor(),
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                    DropdownMenu(expanded = sectionMenuOpen, onDismissRequest = { sectionMenuOpen = false }) {
                        for (count in 1..3) {
                            DropdownMenuItem(
                                text = { Text(if (count == 1) "1 lane" else "$count lanes") },
                                leadingIcon = if (lanes == count) {
                                    { Icon(XnotesIcons.check, null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                onClick = {
                                    sectionMenuOpen = false
                                    onLanesChange(count)
                                },
                            )
                        }
                        if (regionsEnabled) {
                            HorizontalDivider()
                            for (target in ToolbarRegion.entries) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(when (target) {
                                        ToolbarRegion.START -> R.string.toolbar_region_start
                                        ToolbarRegion.CENTER -> R.string.toolbar_region_center
                                        ToolbarRegion.END -> R.string.toolbar_region_end
                                    })) },
                                    leadingIcon = if (region == target) {
                                        { Icon(XnotesIcons.check, null, modifier = Modifier.size(16.dp)) }
                                    } else null,
                                    onClick = {
                                        sectionMenuOpen = false
                                        onRegionChange(target)
                                    },
                                )
                            }
                        }
                    }
                }
                Tooltip(stringResource(R.string.delete_section), hint = "Remove this section and its hidden tools.") {
                    IconButton(onClick = onDelete, enabled = canDelete, modifier = Modifier.size(28.dp)) {
                        Icon(
                            XnotesIcons.close, stringResource(R.string.delete_section),
                            tint = (if (canDelete) palette.textDim else palette.border).toComposeColor(),
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        },
        body = content,
    )
}

/** Stacks [header] above [body] and sizes the header to the body's measured width. */
@Composable
private fun SectionCardScaffold(
    modifier: Modifier,
    header: @Composable () -> Unit,
    body: @Composable () -> Unit,
) {
    Layout(contents = listOf(body, header), modifier = modifier) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val bodyPlaceable = measurables[0].first().measure(loose)
        val width = bodyPlaceable.width.coerceIn(constraints.minWidth, constraints.maxWidth)
        val headerPlaceable = measurables[1].first().measure(loose.copy(minWidth = width, maxWidth = width))
        layout(width, headerPlaceable.height + bodyPlaceable.height) {
            headerPlaceable.place(0, 0)
            bodyPlaceable.place(0, headerPlaceable.height)
        }
    }
}

/** The transparent top strip beside the X; long-press and drag it to reorder the whole section. */
@Composable
private fun SectionDragStrip(
    label: String,
    modifier: Modifier,
    onBounds: (Rect) -> Unit,
    onDragStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: () -> Unit,
    onCancel: () -> Unit,
) {
    val dStart by rememberUpdatedState(onDragStart)
    val dMove by rememberUpdatedState(onDrag)
    val dEnd by rememberUpdatedState(onDrop)
    val dCancel by rememberUpdatedState(onCancel)
    val palette = LocalPalette.current
    Row(
        modifier
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { dStart(it) },
                    onDrag = { _, delta -> dMove(delta) },
                    onDragEnd = { dEnd() },
                    onDragCancel = { dCancel() },
                )
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(XnotesIcons.grip, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
        Text(label, color = palette.text.toComposeColor(), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ChipCell(
    item: ToolbarItem,
    visible: Boolean,
    dragging: Boolean,
    selected: Boolean,
    layerStyle: Boolean = false,
    onTap: () -> Unit,
    onToggle: () -> Unit,
    onRemove: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: () -> Unit,
    onCancel: () -> Unit,
    onBounds: (Rect) -> Unit,
) {
    // The pointerInput blocks key on the stable item, so they capture the first-composition
    // lambdas; rememberUpdatedState keeps the gestures calling the latest callbacks instead.
    val tap by rememberUpdatedState(onTap)
    val dStart by rememberUpdatedState(onDragStart)
    val dMove by rememberUpdatedState(onDrag)
    val dEnd by rememberUpdatedState(onDrop)
    val dCancel by rememberUpdatedState(onCancel)
    val faceModifier = Modifier
            .alpha(if (dragging) 0.15f else 1f)
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .pointerInput(item) { detectTapGestures(onTap = { tap() }) }
            .pointerInput(item) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { dStart(it) },
                    onDrag = { _, delta -> dMove(delta) },
                    onDragEnd = { dEnd() },
                    onDragCancel = { dCancel() },
                )
            }
    if (layerStyle) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            LayerFace(item, visible, faceModifier.weight(1f), selected = selected, onToggle = onToggle)
            Tooltip(stringResource(R.string.remove), hint = "Remove this tool from the toolbar.") {
                Box(Modifier.size(32.dp).clip(MaterialTheme.shapes.small).clickable(onClick = onRemove),
                    contentAlignment = Alignment.Center) {
                    Icon(XnotesIcons.trash, stringResource(R.string.remove), tint = LocalPalette.current.textDim.toComposeColor(), modifier = Modifier.size(15.dp))
                }
            }
        }
    } else ChipFace(item, visible, faceModifier)
}

/** The visual of a tool chip (icon + label, dimmed when hidden); shared by the bar editor and the
 *  section drag ghost so a lifted section looks exactly like its card. */
@Composable
private fun ChipFace(item: ToolbarItem, visible: Boolean, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.small
    Row(
        modifier
            .alpha(if (!visible) 0.45f else 1f)
            .clip(shape)
            .background(panelColors().card)
            .border(1.dp, palette.border.toComposeColor(), shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(toolbarItemIcon(item), null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(item.labelRes), color = palette.text.toComposeColor(), style = MaterialTheme.typography.labelMedium)
    }
}

/** Compact layer row. Tap toggles visibility; hold the grip/row to reorder. */
@Composable
private fun LayerFace(item: ToolbarItem, visible: Boolean, modifier: Modifier, selected: Boolean = false, onToggle: (() -> Unit)? = null) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.small
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) palette.selectionBackground.toComposeColor().copy(alpha = 0.55f) else panelColors().card)
            .border(if (selected) 2.dp else 1.dp,
                (if (selected) palette.accent else palette.border).toComposeColor(), shape)
            .padding(start = 7.dp, end = 2.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(XnotesIcons.grip, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(14.dp))
        Box(
            Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)).background(panelColors().well),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                toolbarItemIcon(item), null,
                tint = (if (visible) palette.accent else palette.textDim).toComposeColor(),
                modifier = Modifier.size(16.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(item.labelRes),
                color = (if (visible) palette.text else palette.textDim).toComposeColor(),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!visible) {
                Text("Hidden", color = palette.textDim.toComposeColor(), fontSize = 10.5.sp, lineHeight = 12.sp)
            }
        }
        if (onToggle != null) {
            Tooltip(if (visible) "Hide tool" else "Show tool", hint = "Tap to show or hide this tool without removing it.") {
                Box(
                    Modifier.size(34.dp).clip(MaterialTheme.shapes.small).clickable(onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (visible) XnotesIcons.eye else XnotesIcons.eyeOff,
                        if (visible) "Hide tool" else "Show tool",
                        tint = (if (visible) palette.accent else palette.textDim).toComposeColor(),
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        } else {
            Icon(
                if (visible) XnotesIcons.eye else XnotesIcons.eyeOff, null,
                tint = (if (visible) palette.accent else palette.textDim).toComposeColor(),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/** A lifted copy of the actual editor row, kept at its measured width and grab point.
 * The visual reuses LayerFace so new row actions/icons stay consistent automatically. */
@Composable
fun ToolbarDragGhost(item: ToolbarItem, visible: Boolean, widthPx: Float) {
    val palette = LocalPalette.current
    val width = with(LocalDensity.current) { widthPx.toDp() }
    Box(
        Modifier
            .width(width)
            .alpha(0.94f)
            .clip(MaterialTheme.shapes.small),
    ) {
        LayerFace(item, visible, Modifier.fillMaxWidth())
        Box(
            Modifier.matchParentSize()
                .border(2.dp, palette.accent.toComposeColor(), MaterialTheme.shapes.small),
        )
    }
}

/**
 * A faithful floating copy of a whole section during a section drag, pinned to the dragged card's
 * width ([widthPx], root pixels) so its chips wrap exactly like the card and the shape never changes.
 */
@Composable
fun SectionCardGhost(section: ToolbarSection, widthPx: Float) {
    val palette = LocalPalette.current
    val width = with(LocalDensity.current) { widthPx.toDp() }
    Column(
        Modifier
            .width(width)
            .alpha(0.95f)
            .clip(MaterialTheme.shapes.small)
            .background(palette.menuBg.toComposeColor())
            .border(1.dp, palette.accent.toComposeColor(), MaterialTheme.shapes.small)
            .padding(start = 6.dp, top = 2.dp, end = 2.dp, bottom = 6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                Icon(XnotesIcons.close, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(14.dp))
            }
        }
        if (section.entries.isEmpty()) {
            Text(
                stringResource(R.string.drop_here), color = palette.textDim.toComposeColor(), fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(section.lanes) { lane ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        section.entries.filter { it.lane == lane }.forEach { e ->
                            ChipFace(e.item, e.visible)
                        }
                    }
                }
            }
        }
    }
}

/** Add a missing tool (or another Colors / Spacer block) directly to this section's chosen lane. */
@Composable
private fun AddItemPicker(items: List<ToolbarItem>, onChoose: (ToolbarItem) -> Unit) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val shape = MaterialTheme.shapes.small
    Box {
        Row(
            Modifier.fillMaxWidth().clip(shape)
                .border(1.dp, palette.border.toComposeColor(), shape)
                .background(panelColors().well.copy(alpha = 0.55f))
                .clickable(enabled = items.isNotEmpty()) { query = ""; open = true }
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(XnotesIcons.plus, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(15.dp))
            Text(stringResource(R.string.toolbar_add_element), color = palette.accent.toComposeColor(), fontSize = 12.5.sp, fontWeight = MaterialTheme.typography.labelMedium.fontWeight)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.width(340.dp),
        ) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.toolbar_search_elements)) },
                singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                val needle = query.trim()
                val filtered = items.filter { item ->
                    val label = stringResource(item.labelRes)
                    label.contains(needle, ignoreCase = true) ||
                        toolbarItemDescription(item).contains(needle, ignoreCase = true) ||
                        item.id.replace('_', ' ').contains(needle, ignoreCase = true) ||
                        toolbarItemCategory(item).label.contains(needle, ignoreCase = true)
                }
                if (filtered.isEmpty()) {
                    Text(
                        stringResource(R.string.toolbar_no_elements),
                        color = palette.textDim.toComposeColor(),
                        modifier = Modifier.padding(14.dp), fontSize = 12.5.sp,
                    )
                }
                for (category in ToolbarItemCategory.entries) {
                    val group = filtered.filter { toolbarItemCategory(it) == category }
                    if (group.isEmpty()) continue
                    Text(
                        category.label,
                        color = palette.accent.toComposeColor(),
                        fontSize = 11.sp,
                        fontWeight = MaterialTheme.typography.labelMedium.fontWeight,
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 2.dp),
                    )
                    for (item in group) {
                        DropdownMenuItem(
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(stringResource(item.labelRes), fontSize = 13.5.sp, color = palette.text.toComposeColor())
                                    Text(
                                        toolbarItemDescription(item),
                                        fontSize = 11.5.sp,
                                        lineHeight = 15.sp,
                                        color = palette.textDim.toComposeColor(),
                                        maxLines = 2,
                                    )
                                }
                            },
                            leadingIcon = {
                                Box(
                                    Modifier.size(30.dp).clip(RoundedCornerShape(7.dp)).background(panelColors().well),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(toolbarItemIcon(item), null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(16.dp))
                                }
                            },
                            onClick = { open = false; onChoose(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddSectionChip(onClick: (Int) -> Unit) {
    val palette = LocalPalette.current
    var menuOpen by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.small
    Box {
        Row(
            Modifier
                .clip(shape)
                .background(panelColors().well.copy(alpha = 0.55f))
                .border(1.dp, palette.border.toComposeColor(), shape)
                .clickable { menuOpen = true }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(XnotesIcons.plus, stringResource(R.string.add_section), tint = palette.accent.toComposeColor(), modifier = Modifier.size(15.dp))
            Text(stringResource(R.string.add_section), color = palette.accent.toComposeColor(), fontSize = 12.5.sp, fontWeight = MaterialTheme.typography.labelMedium.fontWeight)
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(text = { Text("One lane") }, onClick = {
                menuOpen = false
                onClick(1)
            })
            DropdownMenuItem(text = { Text("Two lanes") }, onClick = {
                menuOpen = false
                onClick(2)
            })
            DropdownMenuItem(text = { Text("Three lanes") }, onClick = {
                menuOpen = false
                onClick(3)
            })
        }
    }
}

@Composable
private fun InsertionCaret() {
    Box(Modifier.fillMaxWidth().height(2.dp).background(LocalPalette.current.accent.toComposeColor()))
}

/** Marker between layer-style section cards. */
@Composable
private fun SectionCaret() {
    Box(Modifier.fillMaxWidth().height(3.dp)
        .clip(RoundedCornerShape(2.dp)).background(LocalPalette.current.accent.toComposeColor()))
}

internal enum class ToolbarItemCategory(val label: String) {
    WRITING("Writing"),
    SELECTION("Selection & editing"),
    INSERT("Text, shapes & insert"),
    VIEW("View & appearance"),
    NAVIGATION("Navigation & windows"),
    HISTORY("History"),
    CANVAS("Canvas only"),
}

internal fun toolbarItemCategory(item: ToolbarItem): ToolbarItemCategory = when (item) {
    ToolbarItem.PEN, ToolbarItem.PENCIL, ToolbarItem.DASHED, ToolbarItem.CALLIGRAPHY, ToolbarItem.SPEED,
    ToolbarItem.TAPER, ToolbarItem.HIGHLIGHTER, ToolbarItem.UNIFIED_PEN, ToolbarItem.ERASER -> ToolbarItemCategory.WRITING
    ToolbarItem.PAN, ToolbarItem.SELECT, ToolbarItem.SCREENSHOT, ToolbarItem.WAND,
    ToolbarItem.MARKUP -> ToolbarItemCategory.SELECTION
    ToolbarItem.TEXT, ToolbarItem.TEXT_BOX, ToolbarItem.TABLE, ToolbarItem.SHAPE,
    ToolbarItem.IMAGE, ToolbarItem.MATH, ToolbarItem.INSERT_SPACE, ToolbarItem.OMIT,
    ToolbarItem.TAPE -> ToolbarItemCategory.INSERT
    ToolbarItem.READER, ToolbarItem.RULER, ToolbarItem.STYLES, ToolbarItem.LAYERS, ToolbarItem.MARGINS,
    ToolbarItem.VIEW, ToolbarItem.ZOOM, ToolbarItem.FIT, ToolbarItem.ZOOM_LOCK,
    ToolbarItem.FULLSCREEN, ToolbarItem.COLORS, ToolbarItem.WIDTH -> ToolbarItemCategory.VIEW
    ToolbarItem.HOME, ToolbarItem.TITLE, ToolbarItem.SIDEBAR, ToolbarItem.TABS,
    ToolbarItem.PAGE_NAV, ToolbarItem.SEARCH, ToolbarItem.CHAT, ToolbarItem.SETTINGS,
    ToolbarItem.PENCILCASE, ToolbarItem.SPACER -> ToolbarItemCategory.NAVIGATION
    ToolbarItem.UNDO, ToolbarItem.REDO -> ToolbarItemCategory.HISTORY
    ToolbarItem.WAYPOINTS, ToolbarItem.MINIMAP -> ToolbarItemCategory.CANVAS
}

internal fun toolbarItemDescription(item: ToolbarItem): String = when (item) {
    ToolbarItem.HOME -> "Open Home and the note browser."
    ToolbarItem.TITLE -> "Show the current note title; tap to rename it."
    ToolbarItem.SIDEBAR -> "Show or hide the side panel."
    ToolbarItem.TABS -> "Show or hide the open tabs strip."
    ToolbarItem.PEN -> "Write with a pressure-sensitive pen."
    ToolbarItem.PENCIL -> "Sketch with grainy graphite."
    ToolbarItem.DASHED -> "Draw dashed strokes."
    ToolbarItem.CALLIGRAPHY -> "Write with a broad calligraphy nib."
    ToolbarItem.SPEED -> "Vary stroke width with writing speed."
    ToolbarItem.TAPER -> "Draw strokes that taper toward the ends."
    ToolbarItem.HIGHLIGHTER -> "Highlight passages with translucent ink."
    ToolbarItem.UNIFIED_PEN -> "Pen group button: pick a pen and open pen settings."
    ToolbarItem.ERASER -> "Erase ink, shapes, text and other marks."
    ToolbarItem.PAN -> "Move the page without drawing."
    ToolbarItem.READER -> "Switch a note to reading view and back."
    ToolbarItem.SELECT -> "Select, move and resize items; opens the lasso too."
    ToolbarItem.SCREENSHOT -> "Capture a rectangular region as an image."
    ToolbarItem.WAND -> "Disappearing ink that fades after writing."
    ToolbarItem.TAPE -> "Lay decorative tape or attach an image strip."
    ToolbarItem.SHAPE -> "Insert shapes, lines, arrows and connectors."
    ToolbarItem.RULER -> "Show a ruler for aligned drawing."
    ToolbarItem.TEXT -> "Type text directly on the page."
    ToolbarItem.TEXT_BOX -> "Create a resizable text box."
    ToolbarItem.MARKUP -> "Highlight, underline or annotate PDF text."
    ToolbarItem.IMAGE -> "Insert an image, scan, photo, audio or note link."
    ToolbarItem.TABLE -> "Insert and edit a table."
    ToolbarItem.UNDO -> "Undo the last edit."
    ToolbarItem.REDO -> "Redo the last undone edit."
    ToolbarItem.PAGE_NAV -> "Previous page, page counter and next page."
    ToolbarItem.SEARCH -> "Search inside the note."
    ToolbarItem.CHAT -> "Open the AI chat side panel."
    ToolbarItem.STYLES -> "Change page colour, template and ruling."
    ToolbarItem.LAYERS -> "Manage ink layers: add, rename, hide, lock, reorder, duplicate, merge and move a selection."
    ToolbarItem.MARGINS -> "Adjust page margins."
    ToolbarItem.VIEW -> "Change viewing mode, rotation and PDF filters."
    ToolbarItem.SETTINGS -> "Open the note or canvas settings panel."
    ToolbarItem.ZOOM -> "Zoom out, show the zoom level and zoom in."
    ToolbarItem.FIT -> "Fit the page or width to the window."
    ToolbarItem.ZOOM_LOCK -> "Lock zoom and pan to prevent accidental changes."
    ToolbarItem.FULLSCREEN -> "Toggle full screen."
    ToolbarItem.COLORS -> "Show the active colour swatches."
    ToolbarItem.WIDTH -> "Thickness presets and a follow toggle that shares the selected thickness across tools; drag a preset onto a line to restyle it."
    ToolbarItem.PENCILCASE -> "Show or hide the floating pencilcase of saved tools."
    ToolbarItem.SPACER -> "Flexible blank space between tools."
    ToolbarItem.WAYPOINTS -> "Canvas only: saved views and bookmarks."
    ToolbarItem.MINIMAP -> "Canvas only: overview map of the canvas."
    ToolbarItem.MATH -> "Open the Math Studio workspace."
    ToolbarItem.INSERT_SPACE -> "Open or close blank space on the page."
    ToolbarItem.OMIT -> "Collapse a page range behind a marker, or reveal it again."
}

@Composable
internal fun toolbarItemIcon(item: ToolbarItem): ImageVector = when (item) {
    ToolbarItem.HOME -> XnotesIcons.home
    ToolbarItem.TITLE -> XnotesIcons.edit
    ToolbarItem.SIDEBAR -> XnotesIcons.sidebar
    ToolbarItem.TABS -> Icons.Outlined.Tab
    ToolbarItem.PEN -> ImageVector.vectorResource(R.drawable.ic_stroke_regular)
    ToolbarItem.PENCIL -> ImageVector.vectorResource(R.drawable.ic_stroke_pencil)
    ToolbarItem.DASHED -> ImageVector.vectorResource(R.drawable.ic_stroke_dashed)
    ToolbarItem.CALLIGRAPHY -> ImageVector.vectorResource(R.drawable.ic_stroke_calligraphy)
    ToolbarItem.SPEED -> ImageVector.vectorResource(R.drawable.ic_stroke_speed)
    ToolbarItem.TAPER -> ImageVector.vectorResource(R.drawable.ic_stroke_taper)
    ToolbarItem.UNIFIED_PEN -> XnotesIcons.edit
    ToolbarItem.HIGHLIGHTER -> ImageVector.vectorResource(R.drawable.ic_stroke_highlighter)
    ToolbarItem.ERASER -> XnotesIcons.eraser
    ToolbarItem.PAN -> XnotesIcons.pan
    ToolbarItem.READER -> Icons.Outlined.AutoStories
    ToolbarItem.SELECT -> XnotesIcons.select
    ToolbarItem.INSERT_SPACE -> XnotesIcons.insertSpace
    ToolbarItem.OMIT -> XnotesIcons.omit
    ToolbarItem.SCREENSHOT -> XnotesIcons.scissors
    ToolbarItem.WAND -> XnotesIcons.magicWand
    ToolbarItem.TAPE -> XnotesIcons.tape
    ToolbarItem.SHAPE -> XnotesIcons.shape
    ToolbarItem.RULER -> XnotesIcons.ruler
    ToolbarItem.TEXT -> XnotesIcons.text
    ToolbarItem.TEXT_BOX -> XnotesIcons.textBox
    ToolbarItem.MARKUP -> XnotesIcons.markup
    ToolbarItem.IMAGE -> XnotesIcons.paperclip
    ToolbarItem.TABLE -> XnotesIcons.table
    ToolbarItem.UNDO -> XnotesIcons.undo
    ToolbarItem.REDO -> XnotesIcons.redo
    ToolbarItem.PAGE_NAV -> XnotesIcons.prev
    ToolbarItem.SEARCH -> XnotesIcons.search
    ToolbarItem.CHAT -> XnotesIcons.chat
    ToolbarItem.STYLES -> XnotesIcons.sliders
    ToolbarItem.LAYERS -> XnotesIcons.layers
    ToolbarItem.MARGINS -> XnotesIcons.margins
    ToolbarItem.VIEW -> XnotesIcons.view
    ToolbarItem.SETTINGS -> XnotesIcons.settings
    ToolbarItem.ZOOM -> XnotesIcons.zoomIn
    ToolbarItem.FIT -> XnotesIcons.fit
    ToolbarItem.ZOOM_LOCK -> XnotesIcons.lock
    ToolbarItem.FULLSCREEN -> XnotesIcons.fullscreen
    ToolbarItem.COLORS -> XnotesIcons.more
    ToolbarItem.WIDTH -> XnotesIcons.filter
    ToolbarItem.PENCILCASE -> Icons.Outlined.DesignServices
    ToolbarItem.SPACER -> XnotesIcons.grip
    ToolbarItem.WAYPOINTS -> XnotesIcons.bookmark
    ToolbarItem.MINIMAP -> XnotesIcons.map
    ToolbarItem.MATH -> Icons.Outlined.Functions
}
