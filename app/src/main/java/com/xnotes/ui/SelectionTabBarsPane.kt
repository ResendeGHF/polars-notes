package com.xnotes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.tools.SelectionAction
import com.xnotes.core.tools.SelectionBarLayout
import com.xnotes.core.tray.TrayItem
import com.xnotes.core.tray.TraySide
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/** Resolve a drop slot (section, index) for a finger over chips or their cards. */
internal fun <K> chipDropTarget(
    sections: List<List<K>>,
    finger: Offset,
    chipBounds: Map<K, Rect>,
    sectionBounds: Map<Int, Rect>,
): Pair<Int, Int>? {
    var sec = sections.indices.firstOrNull { sectionBounds[it]?.contains(finger) == true } ?: -1
    if (sec < 0) {
        var best = Float.MAX_VALUE
        for (i in sections.indices) {
            val r = sectionBounds[i] ?: continue
            val dx = maxOf(r.left - finger.x, 0f, finger.x - r.right)
            val dy = maxOf(r.top - finger.y, 0f, finger.y - r.bottom)
            val d = dx * dx + dy * dy
            if (d < best) { best = d; sec = i }
        }
    }
    if (sec < 0) return null
    val entries = sections[sec]
    if (entries.isEmpty()) return sec to 0
    fun before(r: Rect): Boolean = finger.y < r.top || (finger.y <= r.bottom && finger.x < r.center.x)
    for (idx in entries.indices) {
        val r = chipBounds[entries[idx]] ?: continue
        if (before(r)) return sec to idx
    }
    return sec to entries.size
}

/** Clear the tab bar's tools and restore their default order. */
internal fun resetTabBarTools(editor: Editor) {
    val tray = editor.tray
    tray.items.toList().forEach { tray.toggle(it) }
    tray.reorder(TrayItem.entries)
    tray.persist()
}

/** Restore the selection bar/3-dot layout and the tab bar tool order/visibility. */
internal fun resetSelectionTabBars(editor: Editor) {
    editor.applySelectionBarLayout(SelectionBarLayout.DEFAULT)
    resetTabBarTools(editor)
}

/**
 * Configures which selection actions appear on the floating bar or in its 3-dot menu, and which
 * tools appear on the tab bar in which order. The main toolbars keep their dedicated screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SelectionTabBarsPane(editor: Editor, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val palette = LocalPalette.current
    val layout = editor.selectionBarLayout
    val tray = editor.tray
    val scroll = rememberScrollState()

    var rootTopLeft by remember { mutableStateOf(Offset.Zero) }
    val actionBounds = remember { mutableMapOf<SelectionAction, Rect>() }
    val actionListBounds = remember { mutableMapOf<Int, Rect>() }
    val trayBounds = remember { mutableMapOf<TrayItem, Rect>() }
    val traySectionBounds = remember { mutableMapOf<TraySide, Rect>() }

    var action by remember { mutableStateOf<SelectionAction?>(null) }
    var actionTarget by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var actionFinger by remember { mutableStateOf(Offset.Zero) }
    var actionGrab by remember { mutableStateOf(Offset.Zero) }

    var trayItem by remember { mutableStateOf<TrayItem?>(null) }
    var trayTarget by remember { mutableStateOf<Int?>(null) }
    var trayFinger by remember { mutableStateOf(Offset.Zero) }
    var trayGrab by remember { mutableStateOf(Offset.Zero) }

    fun retargetAction() {
        actionTarget = chipDropTarget(
            editor.selectionBarLayout.sections.map { s -> s.map { it.action } },
            actionFinger, actionBounds, actionListBounds,
        )
    }
    fun retargetTray() {
        val side = trayItem?.side ?: return
        val entries = tray.ordered.filter { it.side == side }
        val rect = traySectionBounds[side] ?: Rect.Zero
        trayTarget = chipDropTarget(
            listOf(entries), trayFinger, trayBounds,
            if (rect == Rect.Zero) emptyMap() else mapOf(0 to rect),
        )?.second
    }

    Box(Modifier.fillMaxSize().onGloballyPositioned { rootTopLeft = it.boundsInRoot().topLeft }) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp).padding(bottom = 48.dp)) {
            PrefPageTitle(stringResource(R.string.pref_selection_and_tab_bar), onBack)
            Text(
                stringResource(R.string.pref_selection_and_tab_bar_help),
                color = palette.textDim.toComposeColor(),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            PanelCard {
                Text(stringResource(R.string.pref_selection_bar), color = palette.accent.toComposeColor(), fontSize = 14.sp)
                Text(
                    stringResource(R.string.pref_selection_bar_help),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((sec, title) in listOf(SelectionBarLayout.BAR to R.string.selection_bar_main, SelectionBarLayout.MORE to R.string.selection_bar_more)) {
                        val entries = layout.sections.getOrNull(sec).orEmpty()
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { actionListBounds[sec] = it.boundsInRoot() }
                                .clip(MaterialTheme.shapes.small)
                                .border(
                                    1.dp,
                                    (if (action != null && actionTarget?.first == sec) palette.accent else palette.border).toComposeColor(),
                                    MaterialTheme.shapes.small,
                                )
                                .padding(8.dp),
                        ) {
                            Text(stringResource(title), color = palette.accent.toComposeColor(), fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
                            if (entries.isEmpty()) {
                                Text(stringResource(R.string.drop_here), color = palette.textDim.toComposeColor(), fontSize = 11.sp)
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                entries.forEachIndexed { idx, e ->
                                    if (action != null && actionTarget == (sec to idx)) InsertionCaret()
                                    ConfigChip(
                                        key = e.action,
                                        icon = e.action.icon,
                                        label = stringResource(e.action.labelRes),
                                        visible = e.visible,
                                        dragging = action == e.action,
                                        onTap = { editor.applySelectionBarLayout(editor.selectionBarLayout.toggleVisible(sec, idx)) },
                                        onDragStart = { local ->
                                            action = e.action
                                            actionGrab = local
                                            actionFinger = (actionBounds[e.action]?.topLeft ?: Offset.Zero) + local
                                            retargetAction()
                                        },
                                        onDrag = { delta -> actionFinger += delta; retargetAction() },
                                        onDrop = {
                                            val target = actionTarget
                                            val moving = action
                                            if (target != null && moving != null) {
                                                val cur = editor.selectionBarLayout
                                                val fSec = cur.sections.indexOfFirst { s -> s.any { it.action == moving } }
                                                if (fSec >= 0) {
                                                    val fIdx = cur.sections[fSec].indexOfFirst { it.action == moving }
                                                    editor.applySelectionBarLayout(cur.moveItem(fSec, fIdx, target.first, target.second))
                                                }
                                            }
                                            action = null
                                            actionTarget = null
                                        },
                                        onCancel = { action = null; actionTarget = null },
                                        onBounds = { actionBounds[e.action] = it },
                                    )
                                }
                                if (action != null && actionTarget == (sec to entries.size)) InsertionCaret()
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            PanelCard {
                Text(stringResource(R.string.pref_tab_bar_tools), color = palette.accent.toComposeColor(), fontSize = 14.sp)
                Text(
                    stringResource(R.string.pref_tab_bar_tools_help),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((side, title) in listOf(
                        TraySide.LEFT to R.string.pref_tab_bar_left,
                        TraySide.RIGHT to R.string.pref_tab_bar_right,
                    )) {
                        val entries = tray.ordered.filter { it.side == side }
                        val activeSide = trayItem?.side == side
                        Text(
                            stringResource(title),
                            color = palette.textDim.toComposeColor(),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(start = 2.dp),
                        )
                        FlowRow(
                            Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { traySectionBounds[side] = it.boundsInRoot() }
                                .clip(MaterialTheme.shapes.small)
                                .border(1.dp, (if (activeSide) palette.accent else palette.border).toComposeColor(), MaterialTheme.shapes.small)
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            entries.forEachIndexed { idx, item ->
                                if (activeSide && trayTarget == idx) InsertionCaret()
                                ConfigChip(
                                    key = item,
                                    icon = trayIcon(item),
                                    label = trayLabel(item),
                                    visible = tray.has(item),
                                    dragging = trayItem == item,
                                    onTap = {
                                        tray.toggle(item)
                                        tray.persist()
                                    },
                                    onDragStart = { local ->
                                        trayItem = item
                                        trayGrab = local
                                        trayFinger = (trayBounds[item]?.topLeft ?: Offset.Zero) + local
                                        retargetTray()
                                    },
                                    onDrag = { delta -> trayFinger += delta; retargetTray() },
                                    onDrop = {
                                        val target = trayTarget
                                        val moving = trayItem
                                        if (target != null && moving != null) {
                                            val onSide = tray.ordered.filter { it.side == moving.side }
                                            val rest = onSide.toMutableList().apply { remove(moving) }
                                            val from = onSide.indexOf(moving)
                                            val to = (if (target > from) target - 1 else target).coerceIn(0, rest.size)
                                            rest.add(to, moving)
                                            val other = tray.ordered.filter { it.side != moving.side }
                                            tray.reorder(if (moving.side == TraySide.LEFT) rest + other else other + rest)
                                            tray.persist()
                                        }
                                        trayItem = null
                                        trayTarget = null
                                    },
                                    onCancel = { trayItem = null; trayTarget = null },
                                    onBounds = { trayBounds[item] = it },
                                )
                            }
                            if (activeSide && trayTarget == entries.size) InsertionCaret()
                        }
                    }
                }
            }
            PrefResetPage { resetSelectionTabBars(editor) }
        }
        val draggedAction = action
        val draggedTray = trayItem
        if (draggedAction != null) {
            val x = (actionFinger.x - actionGrab.x - rootTopLeft.x).toInt()
            val y = (actionFinger.y - actionGrab.y - rootTopLeft.y).toInt()
            Box(Modifier.offset { IntOffset(x, y) }) { ConfigChipGhost(draggedAction.icon, stringResource(draggedAction.labelRes)) }
        } else if (draggedTray != null) {
            val x = (trayFinger.x - trayGrab.x - rootTopLeft.x).toInt()
            val y = (trayFinger.y - trayGrab.y - rootTopLeft.y).toInt()
            Box(Modifier.offset { IntOffset(x, y) }) { ConfigChipGhost(trayIcon(draggedTray), trayLabel(draggedTray)) }
        }
    }
}

@Composable
private fun ConfigChip(
    key: Any,
    icon: ImageVector,
    label: String,
    visible: Boolean,
    dragging: Boolean,
    onTap: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: () -> Unit,
    onCancel: () -> Unit,
    onBounds: (Rect) -> Unit,
) {
    val tap by rememberUpdatedState(onTap)
    val dStart by rememberUpdatedState(onDragStart)
    val dMove by rememberUpdatedState(onDrag)
    val dEnd by rememberUpdatedState(onDrop)
    val dCancel by rememberUpdatedState(onCancel)
    ConfigChipFace(
        icon = icon,
        label = label,
        visible = visible,
        modifier = Modifier
            .alpha(if (dragging) 0.15f else 1f)
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .pointerInput(key) { detectTapGestures(onTap = { tap() }) }
            .pointerInput(key) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { dStart(it) },
                    onDrag = { _, delta -> dMove(delta) },
                    onDragEnd = { dEnd() },
                    onDragCancel = { dCancel() },
                )
            },
    )
}

@Composable
private fun ConfigChipFace(icon: ImageVector, label: String, visible: Boolean, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Row(
        modifier
            .alpha(if (!visible) 0.4f else 1f)
            .clip(MaterialTheme.shapes.small)
            .background(palette.surface.toComposeColor())
            .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, color = palette.text.toComposeColor(), fontSize = 12.sp)
    }
}

@Composable
private fun ConfigChipGhost(icon: ImageVector, label: String) {
    val palette = LocalPalette.current
    Row(
        Modifier
            .alpha(0.9f)
            .clip(MaterialTheme.shapes.small)
            .background(palette.surface.toComposeColor())
            .border(1.dp, palette.accent.toComposeColor(), MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, color = palette.accent.toComposeColor(), fontSize = 12.sp)
    }
}

@Composable
private fun InsertionCaret() {
    Box(Modifier.size(2.dp, 28.dp).background(LocalPalette.current.accent.toComposeColor()))
}
