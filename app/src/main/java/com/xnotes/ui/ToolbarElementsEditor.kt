package com.xnotes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.tools.InkPalette
import com.xnotes.core.tools.ToolbarDistribution
import com.xnotes.core.tools.ToolbarItem
import com.xnotes.core.tools.ToolbarLayout
import com.xnotes.core.tools.ToolbarRegion
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/** Element controls share the pane's interaction state and emit edits to its selected profile. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ToolbarElementsEditor(
    layout: ToolbarLayout,
    currentLayout: () -> ToolbarLayout,
    availableItems: Set<ToolbarItem>,
    interaction: ToolbarEditorInteractionState,
    defaultEntrySize: Int,
    colorCount: Int,
    colorControlsExpanded: Boolean,
    onToggleColorControls: () -> Unit,
    onColorCountChange: (Int) -> Unit,
    onApplyLayout: (ToolbarLayout) -> Unit,
) {
    val palette = LocalPalette.current
    var selectedEntry by interaction.selectedEntry
    var dragItem by interaction.dragItem
    var dragSection by interaction.dragSection
    var dragFinger by interaction.dragFinger
    var dragGrab by interaction.dragGrab
    var dropTarget by interaction.dropTarget
    var dragRegionTarget by interaction.dragRegionTarget
    var sectionDropTarget by interaction.sectionDropTarget
    val chipBounds = interaction.chipBounds
    val laneBounds = interaction.laneBounds
    val sectionBounds = interaction.sectionBounds
    val sectionGrabBounds = interaction.sectionGrabBounds
    val regionBounds = interaction.regionBounds
    val entryPosition = selectedEntry
    val activeEntry = entryPosition?.let { (section, index) ->
        layout.sections.getOrNull(section)?.entries?.getOrNull(index)
    }
    fun retarget() = interaction.retargetItem(currentLayout())
    fun retargetSection() = interaction.retargetSection(currentLayout())
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (activeEntry != null) {
            PanelCard(padding = PaddingValues(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(panelColors().well),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(toolbarItemIcon(activeEntry.item), null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(17.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(activeEntry.item.labelRes),
                                color = palette.text.toComposeColor(),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                toolbarItemDescription(activeEntry.item),
                                color = palette.textDim.toComposeColor(),
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            )
                        }
                        IconButton(onClick = { selectedEntry = null }, modifier = Modifier.size(32.dp)) {
                            Icon(XnotesIcons.close, stringResource(R.string.close), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(15.dp))
                        }
                    }
                    ToolbarEntrySizeControls(
                        entry = activeEntry,
                        defaultSizeDp = defaultEntrySize,
                        onChange = { size ->
                            onApplyLayout(currentLayout().setEntrySize(entryPosition.first, entryPosition.second, size))
                        },
                    )
                }
            }
        }

        PanelCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Colour palette", color = palette.accent.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "$colorCount swatch${if (colorCount == 1) "" else "es"} · distributed across ${layout.colorBlockCount.coerceAtLeast(1)} block${if (layout.colorBlockCount.coerceAtLeast(1) == 1) "" else "s"} on this toolbar.",
                            color = palette.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 16.sp,
                        )
                    }
                    PanelChip(if (colorControlsExpanded) "Done" else "Customize", selected = colorControlsExpanded) {
                        onToggleColorControls()
                    }
                }
                if (colorControlsExpanded) {
                    Text(
                        "The palette itself is shared by every toolbar. Only the number of swatches comes from the global preference.",
                        color = palette.textDim.toComposeColor(), fontSize = 11.5.sp, lineHeight = 16.sp,
                    )
                    ElementsFieldLabel(stringResource(R.string.pref_toolbar_colours_n, colorCount))
                    Slider(
                        value = colorCount.toFloat(),
                        onValueChange = {
                            val total = Math.round(it)
                            onColorCountChange(total)
                            if (currentLayout().colorBlockCount > total)
                                onApplyLayout(currentLayout().setColorBlocks(total))
                        },
                        valueRange = 1f..InkPalette.MAX_SWATCHES.toFloat(),
                        steps = InkPalette.MAX_SWATCHES - 2,
                        modifier = Modifier.width(280.dp),
                    )
                    if (layout.sections.any { section -> section.entries.any { it.item == ToolbarItem.COLORS } }) {
                        ElementsFieldLabel("Colour blocks on this toolbar: ${layout.colorBlockCount}")
                        if (colorCount > 1 && layout.colorBlockCount > 0) {
                            Slider(
                                value = layout.colorBlockCount.coerceIn(1, colorCount).toFloat(),
                                onValueChange = { onApplyLayout(currentLayout().setColorBlocks(Math.round(it))) },
                                valueRange = 1f..colorCount.toFloat(),
                                steps = (colorCount - 2).coerceAtLeast(0),
                                modifier = Modifier.width(280.dp),
                            )
                        } else {
                            Text(
                                "Add a Colours tool from Elements to place colour swatches on this toolbar.",
                                color = palette.textDim.toComposeColor(), fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }

        PanelCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Arrangement", color = palette.accent.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (layout.distribution == ToolbarDistribution.REGIONS)
                        "Regions pin sections to Start, Center and End. Use the section menu to move a section to another region."
                    else "Continuous lays every section in one scrollable run in order, without fixed region slots.",
                    color = palette.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 17.sp,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PreferenceChoiceChip(stringResource(R.string.toolbar_continuous), layout.distribution == ToolbarDistribution.CONTINUOUS) {
                        selectedEntry = null
                        onApplyLayout(currentLayout().setDistribution(ToolbarDistribution.CONTINUOUS))
                    }
                    PreferenceChoiceChip(stringResource(R.string.toolbar_regions), layout.distribution == ToolbarDistribution.REGIONS) {
                        selectedEntry = null
                        onApplyLayout(currentLayout().setDistribution(ToolbarDistribution.REGIONS))
                    }
                }
                if (layout.distribution == ToolbarDistribution.REGIONS &&
                    layout.sections.any { it.region != ToolbarRegion.START }) {
                    PanelChip("Gather sections at the start", icon = XnotesIcons.arrowUp) {
                        selectedEntry = null
                        onApplyLayout(currentLayout().gatherSectionsAtStart())
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "${layout.sections.size} section${if (layout.sections.size == 1) "" else "s"} · ${layout.sections.sumOf { it.entries.count { entry -> entry.visible } }} shown",
                    color = palette.text.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.Medium,
                )
                Text(
                    "Tap a tool to select it, tap the eye to show or hide it, or long-press to drag. Long-press a section header to move the whole section.",
                    color = palette.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 17.sp,
                )
            }
            ToolbarCustomizerBody(
                layout = layout,
                availableItems = availableItems,
                dragItem = dragItem,
                selectedEntry = selectedEntry,
                dropTarget = dropTarget,
                dragRegionTarget = dragRegionTarget,
                dragSection = dragSection,
                sectionDropTarget = sectionDropTarget,
                chipBounds = chipBounds,
                laneBounds = laneBounds,
                sectionBounds = sectionBounds,
                sectionGrabBounds = sectionGrabBounds,
                regionBounds = regionBounds,
                onToggle = { s, i -> onApplyLayout(currentLayout().toggleVisible(s, i)) },
                onSelect = { s, i -> selectedEntry = s to i },
                onRemoveItem = { s, i ->
                    onApplyLayout(currentLayout().removeItem(s, i))
                    selectedEntry = null
                },
                onAddItem = { s, lane, item -> onApplyLayout(currentLayout().addItem(s, lane, item)) },
                onLanesChange = { s, lanes -> onApplyLayout(currentLayout().setSectionLanes(s, lanes)) },
                onRegionChange = { s, region -> onApplyLayout(currentLayout().setSectionRegion(s, region)) },
                onDelete = { s -> onApplyLayout(currentLayout().removeSection(s)) },
                onAdd = { lanes, region -> onApplyLayout(currentLayout().addSection(lanes, region)) },
                onDragStart = { section, index, local ->
                    val key = section to index
                    dragItem = key
                    dragGrab = local
                    dragFinger = (chipBounds[key]?.topLeft ?: Offset.Zero) + local
                    retarget()
                },
                onDrag = { delta -> dragFinger += delta; retarget() },
                onDrop = {
                    val target = dropTarget
                    val region = dragRegionTarget
                    val moving = dragItem
                    if (moving != null) {
                        val current = currentLayout()
                        val next = when {
                            target != null -> current.moveItem(moving.first, moving.second,
                                target.first, target.third, target.second)
                            region != null -> current.moveItemToNewRegionSection(moving.first, moving.second, region)
                            else -> current
                        }
                        if (next != current) {
                            onApplyLayout(next)
                            selectedEntry = null
                        }
                    }
                    dragItem = null
                    dropTarget = null
                    dragRegionTarget = null
                },
                onCancel = {
                    dragItem = null
                    dropTarget = null
                    dragRegionTarget = null
                },
                onSectionDragStart = { sec, local ->
                    dragSection = sec
                    val grab = sectionGrabBounds[sec]?.topLeft ?: sectionBounds[sec]?.topLeft ?: Offset.Zero
                    val card = sectionBounds[sec]?.topLeft ?: Offset.Zero
                    dragFinger = grab + local
                    dragGrab = dragFinger - card
                    retargetSection()
                },
                onSectionDrag = { delta -> dragFinger += delta; retargetSection() },
                onSectionDrop = {
                    val from = dragSection
                    val target = sectionDropTarget
                    if (from != null && target != null) {
                        val cur = currentLayout()
                        if (cur.distribution == ToolbarDistribution.REGIONS) {
                            onApplyLayout(cur.moveSectionToRegion(from, target.region, target.beforeSection))
                        } else {
                            val insertAt = target.beforeSection ?: cur.sections.size
                            val to = (if (insertAt > from) insertAt - 1 else insertAt).coerceIn(0, cur.sections.lastIndex)
                            if (to != from) onApplyLayout(cur.moveSection(from, to))
                        }
                    }
                    dragSection = null
                    sectionDropTarget = null
                },
                onSectionCancel = {
                    dragSection = null
                    sectionDropTarget = null
                },
            )
        }
    }
}

@Composable
private fun ElementsFieldLabel(text: String) {
    Text(text, color = LocalPalette.current.textDim.toComposeColor(), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
}
