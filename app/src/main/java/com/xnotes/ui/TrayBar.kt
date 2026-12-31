package com.xnotes.ui

import android.content.ClipboardManager
import android.content.Intent
import android.os.BatteryManager
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import com.xnotes.python.ComputeManager
import com.xnotes.python.ComputeManagerBottomSheet
import com.xnotes.python.ComputeManagerPanel
import com.xnotes.python.KernelStatus
import com.xnotes.python.PythonEngineState
import com.xnotes.python.engineBadgeColor
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.cast.Cast
import com.xnotes.core.tray.Countdown
import com.xnotes.core.tray.MINUTE_MS
import com.xnotes.core.tray.Phase
import com.xnotes.core.tray.Pomodoro
import com.xnotes.core.tray.Run
import com.xnotes.core.tray.TrayItem
import com.xnotes.core.tray.TraySide
import com.xnotes.core.tray.TrayTime
import com.xnotes.platform.SystemClipboard
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.delay

/** A cell matches the tab capsule height, leaving the same two-pixel inset in the strip. */
private val CELL_H = TOP_BAR_SELECT_HEIGHT

/** A cell holding only its icon. */
private val ICON_CELL = 36.dp

private val DIGITS = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")

private val READOUT = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum")

private val POPOVER_W = 300.dp

/** The toolbar is put away: asked for in the tray, and only while the bar is up to bring it back. */
internal fun toolbarAway(editor: Editor): Boolean {
    val tray = editor.tray
    return tray.toolbarHidden && tray.has(TrayItem.HIDE_TOOLBAR) && (editor.noteOpen || tray.items.isNotEmpty())
}

/** Tools pinned to the left end of the tab bar, before the tabs, in their configured order. */
@Composable
internal fun TrayLeadingCells(
    editor: Editor,
    onHome: () -> Unit,
    onLeaveSideBySide: (() -> Unit)? = null,
) {
    val tray = editor.tray
    val active = editor.active
    val items = tray.items.filter {
        it.side == TraySide.LEFT && (it != TrayItem.SPLIT_VIEW || editor.inSplit)
    }
    fun selected(item: TrayItem) = item == TrayItem.SIDEBAR && active.sidebarVisible
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEach { item ->
            key(item) {
                val sel = selected(item)
                when (item) {
                    TrayItem.HOME -> Cell(
                        stringResource(R.string.toolbar_home),
                        onClick = onHome,
                    ) { CellIcon(XnotesIcons.prev) }
                    TrayItem.SIDEBAR -> Cell(
                        stringResource(R.string.side_panel),
                        lit = sel,
                        onClick = { active.toggleSidebar() },
                    ) { CellIcon(XnotesIcons.sidebar, lit = sel) }
                    TrayItem.SPLIT_VIEW -> SplitViewCell(editor, onLeaveSideBySide)
                    else -> Unit
                }
            }
        }
    }
}

/** The tray at the right of the top bar: the items ticked in its + menu, in the configured order, then the +. */
@Composable
internal fun TrayCells(
    editor: Editor,
    fullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    onImportTemplate: () -> Unit = {},
    onLeaveSideBySide: (() -> Unit)? = null,
) {
    val tray = editor.tray
    // Each second while something on show counts or blinks, else on the minute for the clock.
    val busy = tray.busy
    LaunchedEffect(tray, busy) {
        while (true) {
            tray.tick()
            val now = tray.now
            delay(if (busy) 1000L - now % 1000L else 60_000L - now % 60_000L)
        }
    }
    var open by remember { mutableStateOf<TrayItem?>(null) }
    var adding by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    val items = tray.items.filter {
        it.side == TraySide.RIGHT && (it != TrayItem.SPLIT_VIEW || editor.inSplit)
    }
    fun selected(item: TrayItem): Boolean = when (item) {
        TrayItem.TIMER, TrayItem.POMODORO, TrayItem.STOPWATCH, TrayItem.CLOCK -> open == item
        TrayItem.CAST -> tray.cast.url != null || open == item
        TrayItem.HIDE_TOOLBAR -> tray.toolbarHidden
        TrayItem.PREFERENCES -> tray.preferencesOpen
        TrayItem.SPLIT_VIEW -> open == item
        TrayItem.SETTINGS -> settingsOpen
        TrayItem.COMPUTE -> open == item
        TrayItem.TODOS -> tray.taskContextOpen
        TrayItem.HOME, TrayItem.SIDEBAR -> false
    }
    val wide = LocalConfiguration.current.screenWidthDp >= 720
    val engine by ComputeManager.engine.collectAsState()
    val sessions by ComputeManager.sessions.collectAsState()
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEach { item ->
            key(item) {
                val sel = selected(item)
                when (item) {
                    TrayItem.TIMER -> TimerCell(tray, open == item, { open = item }, { open = null })
                    TrayItem.POMODORO -> PomodoroCell(tray, open == item, { open = item }, { open = null })
                    TrayItem.STOPWATCH -> StopwatchCell(tray, open == item, { open = item }, { open = null })
                    TrayItem.CAST -> {
                        val name = stringResource(R.string.tray_cast)
                        val on = tray.cast.url != null
                        Cell(
                            name, lit = on, held = open == item,
                            onClick = { open = item },
                            popup = { Popover(open == item, { open = null }) { CastPopover(tray.cast) } },
                        ) { CellIcon(XnotesIcons.cast, lit = on) }
                    }
                    TrayItem.CLOCK -> ClockCell(tray, open == item, { open = item }, { open = null })
                    TrayItem.HIDE_TOOLBAR -> Cell(
                        stringResource(R.string.tray_hide_toolbar),
                        lit = tray.toolbarHidden,
                        onClick = tray::toggleToolbar,
                    ) { CellIcon(XnotesIcons.toolbarHide, lit = tray.toolbarHidden) }
                    TrayItem.PREFERENCES -> Cell(
                        stringResource(R.string.preferences),
                        lit = tray.preferencesOpen,
                        onClick = { tray.preferencesOpen = true },
                    ) { CellIcon(XnotesIcons.tune, lit = tray.preferencesOpen) }
                    TrayItem.SPLIT_VIEW -> SplitViewCell(editor, onLeaveSideBySide)
                    TrayItem.SETTINGS -> TraySettingsCell(
                        editor, fullscreen, onToggleFullscreen, onImportTemplate,
                        open = settingsOpen, onOpenChange = { settingsOpen = it },
                    )
                    TrayItem.COMPUTE -> ComputeTrayCell(
                        open == item,
                        wide = wide,
                        engine = engine,
                        activeCount = sessions.count { it.status == KernelStatus.RUNNING || it.status == KernelStatus.QUEUED },
                        onOpenChange = { want -> open = if (want) item else null },
                    )
                    TrayItem.TODOS -> Cell(
                        stringResource(R.string.tray_todos),
                        lit = tray.taskContextOpen,
                        held = tray.taskContextOpen,
                        onClick = { tray.taskContextOpen = !tray.taskContextOpen },
                    ) { CellIcon(XnotesIcons.checkboxItem, lit = tray.taskContextOpen) }
                    TrayItem.HOME, TrayItem.SIDEBAR -> Unit
                }
            }
        }
        PlusCell(tray, adding, { adding = !adding }, { adding = false })
    }
    if (!wide && open == TrayItem.COMPUTE) {
        ComputeManagerBottomSheet(onDismiss = { open = null })
    }
}

/**
 * Split view settings in the tab bar, shown only while two panes are open. Its popover also offers
 * leaving side-by-side while keeping both documents open as ordinary tabs.
 */
@Composable
private fun SplitViewCell(editor: Editor, onLeaveSideBySide: (() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    editor.prefsVersion
    val preferences = remember(editor.prefsVersion) { editor.preferences }
    val mixed = editor.inSplit && editor.canvasOpen != editor.secondary?.canvasOpen
    val label = stringResource(R.string.split_settings)
    Cell(
        label,
        lit = open,
        held = open,
        onClick = { open = !open },
        popup = {
            Popover(open, { open = false }, width = 320.dp) {
                Text(label, color = LocalPalette.current.text.toComposeColor(), style = MaterialTheme.typography.titleSmall)
                SplitToolbarSettings(preferences, mixed) { editor.applyHomePreferences(it) }
                if (onLeaveSideBySide != null) {
                    TallButton(stringResource(R.string.split_leave), Modifier.fillMaxWidth()) {
                        open = false
                        onLeaveSideBySide()
                    }
                }
            }
        },
    ) { CellIcon(XnotesIcons.sliders, lit = open) }
}

/** The note or canvas settings gear, opened from the same cell-style button in the tab bar. */
@Composable
private fun TraySettingsCell(
    editor: Editor,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onImportTemplate: () -> Unit,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
) {
    val active = editor.active
    val trigger: @Composable (Boolean, () -> Unit) -> Unit = { opened, toggle ->
        Cell(
            stringResource(R.string.settings),
            lit = opened,
            held = opened,
            onClick = toggle,
        ) {
            CellIcon(XnotesIcons.settings, lit = opened)
        }
    }
    key(active) {
        if (active.canvasOpen) {
            CanvasSettingsButton(
                editor = active.infinite,
                owner = active,
                fullscreen = fullscreen,
                onToggleFullscreen = onToggleFullscreen,
                tabsVisible = editor.tabsVisible,
                onToggleTabs = editor::toggleTabs,
                trigger = trigger,
                onOpenChange = onOpenChange,
            )
        } else {
            NoteSettingsButton(
                editor = active,
                fullscreen = fullscreen,
                onToggleFullscreen = onToggleFullscreen,
                onImportTemplate = onImportTemplate,
                tabsVisible = editor.tabsVisible,
                onToggleTabs = editor::toggleTabs,
                trigger = trigger,
                onOpenChange = onOpenChange,
            )
        }
    }
}

/** Remembers the last selection colour so a deselected cell's liquid can drain in that colour. */
private class TopBarFillHolder(var color: Color? = null)

/** One cell: an icon alone, or an icon and what it reads; [lit] fills it as the current tab is. */
@Composable
private fun Cell(
    label: String,
    lit: Boolean = false,
    held: Boolean = false,
    onClick: () -> Unit,
    popup: @Composable () -> Unit = {},
    content: @Composable RowScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val fill = when {
        lit -> palette.selectionBackground.toComposeColor()
        held -> selDim()
        else -> null
    }
    val selected = fill != null
    val holder = remember { TopBarFillHolder() }
    if (fill != null) holder.color = fill
    val fillColor = holder.color ?: palette.selectionBackground.toComposeColor()
    val flow by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(durationMillis = 200, easing = TOP_BAR_SELECTION_EASE),
        label = "topBarCellFlow",
    )
    Box {
        Row(
            Modifier
                .height(CELL_H)
                .widthIn(min = ICON_CELL)
                .topBarSelection(fill = { fillColor }, progress = { flow })
                .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label }
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            content = content,
        )
        popup()
    }
}

/** The strip's paler selection, as on a pair that is on screen. */
@Composable
private fun selDim(): Color {
    val palette = LocalPalette.current
    return if (palette.isDark) palette.selectionBackground.toComposeColor().copy(alpha = 0.55f) else palette.accent.toComposeColor().copy(alpha = 0.16f)
}

@Composable
private fun CellIcon(icon: ImageVector, lit: Boolean = false, small: Boolean = false, dim: Boolean = false) {
    val palette = LocalPalette.current
    val tint = when {
        lit -> palette.selectionForeground
        dim -> palette.textDim
        else -> palette.accent
    }.toComposeColor()
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(if (small) 15.dp else 18.dp))
}

/** What a counting cell reads: bright while it runs, dim while paused, accent and blinking once it has run out. */
@Composable
private fun CellTime(text: String, run: Run, blinking: Boolean) {
    val palette = LocalPalette.current
    val color = when (run) {
        Run.RUNNING -> palette.text
        Run.DONE -> palette.accent
        else -> palette.textDim
    }.toComposeColor()
    Text(text, style = DIGITS, color = color, maxLines = 1, softWrap = false, modifier = Modifier.alpha(blink(blinking)))
}

@Composable
private fun blink(on: Boolean): Float {
    if (!on) return 1f
    val t = rememberInfiniteTransition(label = "blink")
    val a by t.animateFloat(
        initialValue = 1f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = 1000
                1f at 0
                1f at 499
                0.2f at 500
                0.2f at 1000
            },
        ),
        label = "blinkAlpha",
    )
    return a
}

@Composable
private fun TimerCell(tray: Tray, open: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val c = tray.timer
    val now = tray.now
    val name = stringResource(R.string.tray_timer)
    val time = TrayTime.countdown(c.span.left(now))
    val label = when (c.run) {
        Run.IDLE -> name
        Run.DONE -> stringResource(R.string.tray_went_off, name)
        else -> stringResource(R.string.tray_cell, name, time)
    }
    Cell(
        label,
        held = open,
        onClick = { if (c.run == Run.DONE) tray.resetTimer() else onOpen() },
        popup = { Popover(open, onDismiss) { TimerPopover(tray, onDismiss) } },
    ) {
        when (c.run) {
            Run.IDLE -> CellIcon(XnotesIcons.hourglass)
            Run.PAUSED -> CellIcon(XnotesIcons.pause, small = true, dim = true)
            else -> CellIcon(XnotesIcons.hourglass, small = true)
        }
        if (c.run != Run.IDLE) CellTime(time, c.run, c.span.blinking(now))
    }
}

@Composable
private fun PomodoroCell(tray: Tray, open: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val p = tray.pomodoro
    val now = tray.now
    val name = stringResource(R.string.tray_pomodoro)
    val left = TrayTime.countdown(p.span.left(now))
    val time = if (p.phase == Phase.FOCUS) left else stringResource(R.string.tray_break_time, left)
    val label = when (p.run) {
        Run.IDLE -> name
        Run.DONE -> stringResource(R.string.tray_went_off, name)
        else -> stringResource(R.string.tray_cell, name, time)
    }
    Cell(
        label,
        held = open,
        onClick = { if (p.run == Run.DONE) tray.acknowledgePomodoro() else onOpen() },
        popup = { Popover(open, onDismiss) { PomodoroPopover(tray) } },
    ) {
        when (p.run) {
            Run.IDLE -> CellIcon(XnotesIcons.pomodoro)
            Run.PAUSED -> CellIcon(XnotesIcons.pause, small = true, dim = true)
            else -> CellIcon(XnotesIcons.pomodoro, small = true)
        }
        if (p.run != Run.IDLE) CellTime(time, p.run, p.span.blinking(now))
    }
}

@Composable
private fun StopwatchCell(tray: Tray, open: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val w = tray.stopwatch
    val name = stringResource(R.string.tray_stopwatch)
    val time = TrayTime.elapsed(w.elapsed(tray.now))
    Cell(
        if (w.run == Run.IDLE) name else stringResource(R.string.tray_cell, name, time),
        held = open,
        onClick = onOpen,
        popup = { Popover(open, onDismiss) { StopwatchPopover(tray) } },
    ) {
        when (w.run) {
            Run.IDLE -> CellIcon(XnotesIcons.stopwatch)
            Run.PAUSED -> CellIcon(XnotesIcons.pause, small = true, dim = true)
            else -> CellIcon(XnotesIcons.stopwatch, small = true)
        }
        if (w.run != Run.IDLE) CellTime(time, w.run, blinking = false)
    }
}

@Composable
private fun ClockCell(tray: Tray, open: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val is24 = remember { android.text.format.DateFormat.is24HourFormat(context) }
    val format = remember(is24) { java.time.format.DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm") }
    val time = java.time.Instant.ofEpochMilli(tray.now).atZone(java.time.ZoneId.systemDefault()).format(format)
    val level = if (tray.showBattery) batteryLevel() else null
    val dim = palette.textDim.toComposeColor()
    val label = if (level != null) stringResource(R.string.tray_cell, time, stringResource(R.string.tray_battery, level)) else time
    Cell(label, held = open, onClick = onOpen, popup = {
        Popover(open, onDismiss, width = null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tray_show_battery)) },
                onClick = tray::toggleBattery,
                trailingIcon = { RowCheck(tray.showBattery) },
            )
        }
    }) {
        Text(time, style = DIGITS, color = dim, maxLines = 1, softWrap = false)
        if (level != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                BatteryGlyph(level, dim)
                Text("$level%", style = DIGITS, color = dim, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** The battery's charge, read again every half minute. */
@Composable
private fun batteryLevel(): Int? {
    val context = LocalContext.current
    val level by produceState<Int?>(null) {
        val battery = context.getSystemService(BatteryManager::class.java)
        while (true) {
            value = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
            delay(30_000L)
        }
    }
    return level
}

@Composable
private fun BatteryGlyph(level: Int, color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val u = size.width / 24f
        drawRoundRect(color, Offset(2.5f * u, 7.5f * u), Size(16.5f * u, 9f * u), CornerRadius(2f * u), style = Stroke(1.6f * u))
        drawRoundRect(color, Offset(4.3f * u, 9.3f * u), Size(12.9f * u * level / 100f, 5.4f * u), CornerRadius(0.8f * u))
        drawLine(color, Offset(21f * u, 10.5f * u), Offset(21f * u, 13.5f * u), strokeWidth = 1.8f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

/** The +: a check per item, ticked to put it in the tray. It stays open so several can be ticked in a row. */
@Composable
private fun PlusCell(tray: Tray, open: Boolean, onToggle: () -> Unit, onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    Cell(stringResource(R.string.tray_add), held = open, onClick = onToggle, popup = {
        DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
            for (item in tray.ordered) {
                if (item == TrayItem.HIDE_TOOLBAR) MenuDivider()
                DropdownMenuItem(
                    text = { Text(trayLabel(item)) },
                    onClick = { tray.toggle(item) },
                    leadingIcon = { Icon(trayIcon(item), contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = { RowCheck(tray.has(item)) },
                )
            }
        }
    }) {
        Icon(XnotesIcons.plus, contentDescription = null, tint = (if (open) palette.text else palette.textDim).toComposeColor(), modifier = Modifier.size(16.dp))
    }
}

@Composable
internal fun trayLabel(item: TrayItem): String = stringResource(
    when (item) {
        TrayItem.HOME -> R.string.toolbar_home
        TrayItem.SIDEBAR -> R.string.side_panel
        TrayItem.TIMER -> R.string.tray_timer
        TrayItem.POMODORO -> R.string.tray_pomodoro
        TrayItem.STOPWATCH -> R.string.tray_stopwatch
        TrayItem.CLOCK -> R.string.tray_clock
        TrayItem.HIDE_TOOLBAR -> R.string.tray_hide_toolbar
        TrayItem.PREFERENCES -> R.string.preferences
        TrayItem.SPLIT_VIEW -> R.string.tray_split_view
        TrayItem.SETTINGS -> R.string.settings
        TrayItem.CAST -> R.string.tray_cast
        TrayItem.COMPUTE -> R.string.compute_title
        TrayItem.TODOS -> R.string.tray_todos
    },
)

internal fun trayIcon(item: TrayItem): ImageVector = when (item) {
    TrayItem.HOME -> XnotesIcons.prev
    TrayItem.SIDEBAR -> XnotesIcons.sidebar
    TrayItem.TIMER -> XnotesIcons.hourglass
    TrayItem.POMODORO -> XnotesIcons.pomodoro
    TrayItem.STOPWATCH -> XnotesIcons.stopwatch
    TrayItem.CLOCK -> XnotesIcons.clock
    TrayItem.HIDE_TOOLBAR -> XnotesIcons.toolbarHide
    TrayItem.PREFERENCES -> XnotesIcons.tune
    TrayItem.SPLIT_VIEW -> XnotesIcons.sliders
    TrayItem.SETTINGS -> XnotesIcons.settings
    TrayItem.CAST -> XnotesIcons.cast
    TrayItem.COMPUTE -> XnotesIcons.compute
    TrayItem.TODOS -> XnotesIcons.checkboxItem
}

// --- the popovers under the cells ---

@Composable
private fun Popover(open: Boolean, onDismiss: () -> Unit, width: androidx.compose.ui.unit.Dp? = POPOVER_W, content: @Composable () -> Unit) {
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        if (width == null) {
            content()
        } else {
            Column(
                Modifier.width(width).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { content() }
        }
    }
}

@Composable
private fun ComputeTrayCell(
    open: Boolean,
    wide: Boolean,
    engine: com.xnotes.python.PythonEngineInfo,
    activeCount: Int,
    onOpenChange: (Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    val color = engineBadgeColor(engine.state)
    val description = stringResource(R.string.compute_title)
    Cell(
        description,
        lit = open || engine.state == PythonEngineState.RUNNING,
        held = open,
        onClick = { onOpenChange(!open) },
        popup = {
            if (wide) Popover(open, { onOpenChange(false) }, width = 420.dp) { ComputeManagerPanel() }
        },
    ) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            CellIcon(XnotesIcons.compute, lit = open || engine.state == PythonEngineState.RUNNING)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(if (activeCount > 0) 12.dp else 8.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(1.dp, panelColors().sheet, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (activeCount > 0) {
                    Text(
                        activeCount.toString(),
                        color = Color.White,
                        fontSize = 7.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 8.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(text, color = LocalPalette.current.textDim.toComposeColor(), fontSize = 12.sp, maxLines = 1, modifier = modifier)
}

@Composable
private fun Readout(text: String, modifier: Modifier = Modifier) {
    Text(text, style = READOUT, color = LocalPalette.current.text.toComposeColor(), textAlign = TextAlign.Center, maxLines = 1, modifier = modifier)
}

/** A tall button: the main action, filled as a selection is, or a plain one on the card colour. */
@Composable
private fun TallButton(label: String, modifier: Modifier = Modifier, main: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val bg = if (main) palette.selectionBackground.toComposeColor() else panelColors().card
    val fg = when {
        !enabled -> palette.disabled
        main -> palette.selectionForeground
        else -> palette.text
    }.toComposeColor()
    Box(
        modifier
            .height(44.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(bg)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
}

@Composable
private fun ResetButton(onClick: () -> Unit) {
    val palette = LocalPalette.current
    val label = stringResource(R.string.reset)
    Box(
        Modifier
            .size(44.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(panelColors().card)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(XnotesIcons.restore, contentDescription = null, tint = palette.text.toComposeColor(), modifier = Modifier.size(18.dp)) }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(panelColors().card)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = palette.text.toComposeColor(), modifier = Modifier.size(18.dp)) }
}

@Composable
private fun TimerPopover(tray: Tray, onDismiss: () -> Unit) {
    val c = tray.timer
    val palette = LocalPalette.current
    if (c.run == Run.IDLE) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            RoundButton(XnotesIcons.minus, stringResource(R.string.tray_minute_less)) { tray.setTimer(c.setMs - MINUTE_MS) }
            Readout(TrayTime.countdown(c.setMs))
            RoundButton(XnotesIcons.plus, stringResource(R.string.tray_minute_more)) { tray.setTimer(c.setMs + MINUTE_MS) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            for (m in Countdown.PRESETS) {
                val on = c.setMs == m * MINUTE_MS
                Box(
                    Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(if (on) palette.selectionBackground.toComposeColor() else panelColors().card)
                        .clickable(role = Role.Button) { tray.setTimer(m * MINUTE_MS) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("$m", style = DIGITS, color = (if (on) palette.selectionForeground else palette.text).toComposeColor())
                }
            }
            Caption(stringResource(R.string.tray_min))
        }
        TallButton(stringResource(R.string.tray_start), Modifier.fillMaxWidth(), main = true) {
            tray.startTimer()
            onDismiss()
        }
    } else {
        Caption(stringResource(R.string.tray_timer_caption, (c.span.lengthMs / MINUTE_MS).toInt()))
        Readout(TrayTime.countdown(c.span.left(tray.now)), Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val running = c.run == Run.RUNNING
            TallButton(stringResource(if (running) R.string.tray_pause else R.string.tray_resume), Modifier.weight(1f), main = true, enabled = c.run != Run.DONE) { tray.toggleTimer() }
            TallButton(stringResource(R.string.tray_add_minute), enabled = c.run != Run.DONE) { tray.addMinute() }
            ResetButton {
                tray.resetTimer()
                onDismiss()
            }
        }
    }
}

@Composable
private fun PomodoroPopover(tray: Tray) {
    val p = tray.pomodoro
    val palette = LocalPalette.current
    val phase = stringResource(
        when {
            p.run == Run.IDLE -> R.string.tray_ready
            p.phase == Phase.FOCUS -> R.string.tray_focus
            p.phase == Phase.BREAK -> R.string.tray_break
            else -> R.string.tray_long_break
        },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Caption(stringResource(R.string.tray_round, phase, p.round, Pomodoro.ROUNDS))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val accent = palette.accent.toComposeColor()
            repeat(Pomodoro.ROUNDS) { i ->
                val filled = p.run != Run.IDLE && i < p.round
                Box(Modifier.size(6.dp).clip(CircleShape).background(if (filled) accent else Color.Transparent).border(1.5.dp, accent, CircleShape))
            }
        }
    }
    Readout(TrayTime.countdown(p.span.left(tray.now)), Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val main = when (p.run) {
            Run.IDLE -> R.string.tray_start
            Run.RUNNING -> R.string.tray_pause
            Run.PAUSED -> R.string.tray_resume
            Run.DONE -> R.string.tray_skip
        }
        TallButton(stringResource(main), Modifier.weight(1f), main = true) { tray.togglePomodoro() }
        TallButton(stringResource(R.string.tray_skip), enabled = p.run != Run.IDLE) { tray.skipPomodoro() }
        ResetButton { tray.resetPomodoro() }
    }
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(panelColors().card).padding(vertical = 4.dp)) {
        StepperRow(stringResource(R.string.tray_focus), p.focusMin, 5) { tray.setPomodoro(focus = it) }
        StepperRow(stringResource(R.string.tray_break), p.breakMin, 1) { tray.setPomodoro(brk = it) }
        StepperRow(stringResource(R.string.tray_long_break), p.longMin, 5) { tray.setPomodoro(long = it) }
    }
    Caption(stringResource(R.string.tray_long_after, Pomodoro.ROUNDS), Modifier.padding(horizontal = 4.dp))
}

@Composable
private fun StepperRow(label: String, minutes: Int, step: Int, onChange: (Int) -> Unit) {
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(44.dp).padding(start = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = palette.text.toComposeColor(), fontSize = 14.sp, modifier = Modifier.weight(1f))
        Row(Modifier.height(32.dp).clip(MaterialTheme.shapes.small).background(panelColors().raised), verticalAlignment = Alignment.CenterVertically) {
            StepButton(XnotesIcons.minus, stringResource(R.string.tray_shorter, label)) { onChange(minutes - step) }
            Text(
                stringResource(R.string.tray_minutes, minutes),
                style = DIGITS,
                color = palette.text.toComposeColor(),
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 52.dp),
            )
            StepButton(XnotesIcons.plus, stringResource(R.string.tray_longer, label)) { onChange(minutes + step) }
        }
    }
}

@Composable
private fun StepButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(32.dp).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = LocalPalette.current.text.toComposeColor(), modifier = Modifier.size(14.dp)) }
}

/** Start/stop the local-network cast and choose whole page vs live screen. */
@Composable
private fun CastPopover(cast: Cast) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }
    val url = cast.url
    var copied by remember(url) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600L)
            copied = false
        }
    }
    if (url != null) {
        Column(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(panelColors().card).padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Caption(stringResource(R.string.cast_watching, cast.viewers))
            SelectionContainer {
                Text(
                    url.removePrefix("http://"),
                    color = palette.text.toComposeColor(),
                    fontSize = 20.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TallButton(
                    stringResource(if (copied) R.string.cast_link_copied else R.string.cast_copy_link),
                    Modifier.weight(1f),
                    main = true,
                ) {
                    clipboard?.let { SystemClipboard.putText(it, context.getString(R.string.cast_link_label), url) }
                    copied = true
                }
                TallButton(stringResource(R.string.cast_share_link), Modifier.weight(1f)) {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, url)
                        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.cast_link_label))
                    }
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(send, context.getString(R.string.cast_share_chooser))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth()) {
        PanelSegmented(
            listOf(stringResource(R.string.caption_page), stringResource(R.string.cast_screen)),
            if (cast.wholePage) 0 else 1,
            { cast.wholePage = it == 0 },
        )
    }
    if (url == null) {
        TallButton(stringResource(R.string.tray_start), Modifier.fillMaxWidth(), main = true) { cast.start() }
    } else {
        TallButton(stringResource(R.string.recording_stop), Modifier.fillMaxWidth(), main = true) { cast.stop() }
    }
    Text(
        stringResource(if (cast.failed) R.string.cast_failed else R.string.cast_note),
        color = palette.textDim.toComposeColor(),
        fontSize = 12.sp,
        lineHeight = 16.sp,
        modifier = Modifier.padding(horizontal = 2.dp),
    )
}

@Composable
private fun StopwatchPopover(tray: Tray) {
    val w = tray.stopwatch
    // Tenths move faster than the tray's clock, so the open popover reads the time itself.
    val elapsed by produceState(w.elapsed(System.currentTimeMillis()), w) {
        while (true) {
            value = w.elapsed(System.currentTimeMillis())
            if (w.run != Run.RUNNING) break
            delay(100L)
        }
    }
    Caption(stringResource(R.string.tray_stopwatch))
    Readout(TrayTime.elapsed(elapsed, tenths = true), Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val main = when (w.run) {
            Run.RUNNING -> R.string.tray_pause
            Run.PAUSED -> R.string.tray_resume
            else -> R.string.tray_start
        }
        TallButton(stringResource(main), Modifier.weight(1f), main = true) { tray.toggleStopwatch() }
        ResetButton { tray.resetStopwatch() }
    }
}
